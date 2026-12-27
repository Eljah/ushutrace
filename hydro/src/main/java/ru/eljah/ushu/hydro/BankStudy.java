package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.file.*;
import java.util.*;

import static java.lang.Math.*;

/** Reproducible mobile bank experiment. No output goes into assets or the game. */
public final class BankStudy {
    private BankStudy(){}
    static final int M=17;
    static final int[] KEEP={0,8,48,96,336,480,576,672};
    static Valley valley(Path data)throws Exception{
        return new Valley(Valley.read(data.resolve("osm.csv"),data.resolve("width.csv")),
            new Terrain(data.resolve("N56E048.hgt.gz")));
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=4)throw new IllegalArgumentException("BankStudy hydro/data output steps epochs");
        var data=Path.of(args[0]);
        int steps=Integer.parseInt(args[2]),epochs=Integer.parseInt(args[3]);
        if(steps<1||steps>128||epochs<1||epochs>10000)throw new IllegalArgumentException("interval");
        var out=Files.createDirectories(Path.of(args[1]).resolve("s"+steps));
        var v=valley(data);
        var works=Structures.read(v,M,data.resolve("structures.csv"));
        Path csv=out.resolve("banks.csv");
        if(Files.exists(csv))throw new IOException("Use a fresh output directory: "+out);
        Files.writeString(csv,"epoch,steps,seconds,n_locked,n_capped,n_toe,n_crest,avg_toe_m,max_toe_m,avg_crest_m,max_crest_m,scour_m3,slump_m3,feed_m3,export_m3,residual_m3,peak_Fr,peak_station_m,peak_substep,flux_error,head_error,dry,clipped,limited\n",StandardOpenOption.CREATE_NEW);
        Path watch=out.resolve("watch.csv");
        Files.writeString(watch,"epoch,kind,station_m,Fr_at_end,water_m,wet_width_m,area_m2,wet_groups,left_toe_m,right_toe_m,left_crest_m,right_crest_m,depths_mm_left_to_right\n");
        try{
            Morph.runMobile(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,
                M,epochs,works,steps,state->{
                    try{
                        var f=state.field();
                        double toe=0,crest=0,scour=0,slump=0,maxToe=0,maxCrest=0;
                        int nt=0,nc=0;
                        for(int j=0;j<state.toe().length;j++){
                            double t=state.toe()[j],c=state.crest()[j];
                            toe+=t;crest+=c;
                            if(t>1e-9)nt++;
                            if(c>1e-9)nc++;
                            maxToe=max(maxToe,t);maxCrest=max(maxCrest,c);
                            scour+=state.toeSand()[j];
                            slump+=state.fallSand()[j];
                        }
                        int count=2*v.n-state.constrainedSides();
                        int e=f.epoch();
                        String row=String.format(Locale.ROOT,
                            "%d,%d,%.0f,%d,%d,%d,%d,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%.1f,%d,%.9g,%.9g,%d,%d,%d%n",
                            e,steps,f.seconds(),state.constrainedSides(),state.cappedSides(),nt,nc,
                            toe/count,maxToe,crest/count,maxCrest,scour,slump,f.inM3(),f.outM3(),f.residualM3(),
                            state.peakFroude(),v.s[state.peakStation()],state.peakStep(),f.maxFluxError(),
                            f.maxHeadError(),f.dryCells(),f.clippedCrossCells(),f.limitedTransfers());
                        Files.writeString(csv,row,StandardOpenOption.APPEND);
                        observe(watch,v,works,state);
                        if(Arrays.binarySearch(KEEP,e)>=0||e==epochs){
                            try(var stream=new DataOutputStream(new BufferedOutputStream(
                                    Files.newOutputStream(out.resolve("b"+e+".bin")),1<<20))){
                                stream.writeInt(e);
                                stream.writeInt(f.depth().length);
                                for(double[] a:new double[][]{f.bed(),f.depth(),f.along(),f.cross(),
                                        state.toe(),state.crest(),state.toeSand(),state.fallSand()})
                                    for(double x:a)stream.writeDouble(x);
                            }
                            System.out.print(row);
                        }
                    }catch(IOException ex){throw new UncheckedIOException(ex);}
                });
        }catch(IllegalStateException | ArithmeticException ex){
            Files.writeString(out.resolve("status.txt"),"STOP "+ex.getMessage()+"\n");
            throw ex;
        }
        Files.writeString(out.resolve("status.txt"),"COMPLETE epochs="+epochs+" steps="+steps+"\n");
    }

    // Keep a compact trace even if hydraulic validity is lost between checkpoints.
    private static void observe(Path path,Valley v,Structures works,Morph.MobileFrame b)throws IOException{
        Morph.Frame f=b.field();
        StringBuilder out=new StringBuilder();
        for(int i:new int[]{b.peakStation(),108960/Valley.STEP,57830/Valley.STEP,
                            109615/Valley.STEP,111670/Valley.STEP,119355/Valley.STEP}){
            if(i>=v.n)continue;
            double wet=0,area=0;
            int groups=0;
            boolean active=false;
            StringJoiner profile=new StringJoiner("|");
            for(int j=0;j<M;j++){
                int p=i*M+j;
                double h=f.depth()[p];
                profile.add(Long.toString(round(h*1000)));
                if(h>0&&works.open[p]>0){
                    double width=(v.width[i]/M+(j==0?b.toe()[2*i]:j==M-1?b.toe()[2*i+1]:0))*works.open[p];
                    wet+=width;
                    area+=width*h;
                    if(!active)groups++;
                    active=true;
                }else active=false;
            }
            double fr=v.q[i]/area/sqrt(9.81*area/wet);
            out.append(String.format(Locale.ROOT,"%d,%s,%.1f,%.9g,%.6f,%.6f,%.6f,%d,%.6f,%.6f,%.6f,%.6f,%s%n",
                f.epoch(),out.length()==0?"peak_location":"watch",v.s[i],fr,f.surface()[i],wet,area,groups,
                b.toe()[2*i],b.toe()[2*i+1],b.crest()[2*i],b.crest()[2*i+1],profile));
        }
        Files.writeString(path,out.toString(),StandardOpenOption.APPEND);
    }
}
