package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.file.*;
import java.util.*;

import static java.lang.Math.*;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** Offline convergence test. Independent runs use the same initial bed, valley, Q and structures.
 * No artefact from this experiment is used as a release asset. */
public final class BendStudy {
    private static final int M=Expedition.M;
    private static final int[] KEEP={0,8,48,96,336,672,1440,2880,5760,11520,23040};
    private final Valley v;
    private final Path out;
    private final int epochs,steps;
    private final long end;
    private double[] previous;
    private static final class End extends RuntimeException { }

    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        if(args.length==2&&args[0].equals("compare")){
            compare(Path.of(args[1]));
            return;
        }
        if(args.length!=5)throw new IllegalArgumentException("data output steps epochs minutes");
        new BendStudy(Path.of(args[0]),Path.of(args[1]),Integer.parseInt(args[2]),
                Integer.parseInt(args[3]),Integer.parseInt(args[4]));
    }
    private BendStudy(Path data,Path output,int steps,int epochs,int minutes)throws Exception{
        if(steps<1||steps>256||epochs<1||epochs>100000||minutes<1||minutes>350)
            throw new IllegalArgumentException("Check experiment limits");
        this.epochs=epochs;this.steps=steps;
        end=System.nanoTime()+60_000_000_000L*minutes;
        out=Files.createDirectories(output.resolve("s"+steps));
        var exp=new Expedition(data,out);
        v=exp.v;
        Files.writeString(out.resolve("bends.csv"),BendMetrics.header()+"\n");
        Files.writeString(out.resolve("checks.csv"),"epoch,seconds,dt_s,rms_bed_change_per_epoch_m,max_bed_change_per_epoch_m,residual_m3,flux_error_m3s,head_error_m,max_froude,dry_cells,clipped_cross_cells,limited_transfers,erosion_m3,deposition_m3,min_bed_m,max_depth_m,max_speed_ms\n");
        try{
            Morph.runSteps(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,M,epochs,
                null,exp.structures,steps,f->{
                    try{observe(f);}catch(IOException ex){throw new UncheckedIOException(ex);}
                });
        }catch(End normalStop){
            // We have written the last complete epoch, including the stop condition.
        }
    }
    private void append(String file,String line)throws IOException{
        Files.writeString(out.resolve(file),line+"\n",StandardOpenOption.APPEND);
    }
    private void observe(Morph.Frame f)throws IOException{
        int e=f.epoch();
        double dz=0,biggest=0,low=Double.POSITIVE_INFINITY,deep=0,fast=0;
        for(int p=0;p<f.depth().length;p++){
            double d=previous==null?0:abs(f.bed()[p]-previous[p]);
            dz+=d*d;biggest=max(biggest,d);low=min(low,f.bed()[p]);
            deep=max(deep,f.depth()[p]);fast=max(fast,hypot(f.along()[p],f.cross()[p]));
        }
        previous=f.bed();
        double rms=sqrt(dz/f.depth().length);
        String check=String.format(Locale.ROOT,"%d,%.0f,%.7f,%.10g,%.10g,%.9g,%.9g,%.9g,%.6f,%d,%d,%d,%.5f,%.5f,%.6f,%.6f,%.6f",
            e,f.seconds(),(double)Morph.EPOCH_SECONDS/steps,rms,biggest,f.residualM3(),f.maxFluxError(),f.maxHeadError(),
            f.maxFroude(),f.dryCells(),f.clippedCrossCells(),f.limitedTransfers(),f.erodedM3(),f.depositedM3(),low,deep,fast);
        append("checks.csv",check);
        if(!(Double.isFinite(rms+low+deep+fast)&&abs(f.residualM3())<1e-4&&f.maxFluxError()<1e-6&&
             f.maxHeadError()<1e-7&&f.maxFroude()<1)){
            Files.writeString(out.resolve("status.txt"),"INVALID AT EPOCH "+e+"\n"+check);
            throw new IllegalStateException("Hydraulic validity check failed "+check);
        }
        boolean finished=e>=epochs||System.nanoTime()>=end;
        boolean keep=Arrays.binarySearch(KEEP,e)>=0;
        if(keep||finished||e%48==0||e==1||e==16||e==24){
            String row=BendMetrics.row(f,v.curvature,v.width,M,v.left,v.right);
            append("bends.csv",row);
            System.out.println("steps="+steps+" "+check);
            // Small, replaceable snapshots, never an unbounded series of full grids.
            if(keep||finished||e%240==0){
                Path tmp=out.resolve("writing.tmp"),latest=out.resolve("latest.bin");
                try(var stream=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp),1<<20))){
                    stream.writeInt(e);
                    stream.writeInt(f.depth().length);
                    for(double[] field:new double[][]{f.bed(),f.depth(),f.along(),f.cross()})
                        for(double value:field)stream.writeDouble(value);
                }
                Files.move(tmp,latest,REPLACE_EXISTING);
                if(keep)Files.copy(latest,out.resolve("e"+e+".bin"),REPLACE_EXISTING);
            }
        }
        if(finished){
            String summary=(e>=epochs?"EPOCH LIMIT":"WALL TIME LIMIT")+"\nsteps="+steps+"\nepoch="+e+
                "\nseconds="+f.seconds()+"\nupdates="+((long)e*steps)+"\n";
            Files.writeString(out.resolve("status.txt"),summary);
            System.out.print(summary);
            throw new End();
        }
    }

    /** Compare complete, unrounded fields at common times only. */
    static void compare(Path root)throws IOException{
        int matches=0;
        try(var csv=Files.newBufferedWriter(root.resolve("convergence.csv"))){
            csv.write("epoch,steps_a,steps_b,field,rms,max_abs\n");
            for(int e:KEEP)for(int a:new int[]{16,32}){
                Path pa=root.resolve("s"+a+"/e"+e+".bin"),pb=root.resolve("s"+(2*a)+"/e"+e+".bin");
                if(!Files.isRegularFile(pa)||!Files.isRegularFile(pb))continue;
                try(var f=reader(pa);var g=reader(pb)){
                    if(f.readInt()!=e||g.readInt()!=e)throw new IOException("Mismatched time");
                    int n=f.readInt();
                    if(n<1||n!=g.readInt())throw new IOException("Mismatched grid");
                    for(String name:new String[]{"bed_m","depth_m","along_ms","cross_ms"}){
                        double square=0,highest=0;
                        for(int i=0;i<n;i++){
                            double d=f.readDouble()-g.readDouble();
                            square+=d*d;highest=max(highest,abs(d));
                        }
                        if(!Double.isFinite(square))throw new IOException("Nonfinite field");
                        String line=e+","+a+","+(a*2)+","+name+","+sqrt(square/n)+","+highest;
                        System.out.println(line);csv.write(line+"\n");
                    }
                    if(f.read()!=-1||g.read()!=-1)throw new IOException("Damaged frame");
                    if(e>0)matches++;
                }
            }
        }
        if(matches==0)throw new IOException("No matching epochs after initialization");
    }
    private static DataInputStream reader(Path p)throws IOException{
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(p),1<<20));
    }
}
