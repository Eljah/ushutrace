package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

import static java.lang.Math.*;
import static java.nio.file.StandardOpenOption.*;

/** Whole-river fields at identical May discharge, including epoch one.
 * All balances are checked on the unrounded mobile geometry. */
public final class RiverAtlas {
    private static final int M=Expedition.M, LAST=3*DepthStudy.PERIOD;
    static final Set<Integer> KEEP=Set.of(0,1,6,48,96,LAST);
    private final Path out;
    private final Valley v;
    private final EmpiricalScour scour;
    private double[] initial;
    private int next;

    private RiverAtlas(Path out,Valley valley,EmpiricalScour scour)throws IOException {
        this.out=out;
        this.v=valley;
        this.scour=scour;
        Files.writeString(out.resolve("balance.csv"),
            "epoch,mouth_m3s,peak_Fr,station_m,dQ_m3s,dH_m,feed_m3,export_m3,residual_m3,dry,clipped,limited,bank_caps,outer_deeper,stable,max_depth_m,max_speed_ms\n",
            CREATE_NEW);
    }

    public static void main(String[] args)throws Exception {
        if(args.length!=2)throw new IllegalArgumentException("RiverAtlas hydro/data output");
        Path out=Files.createDirectories(Path.of(args[1]));
        Expedition exp=new Expedition(Path.of(args[0]));
        var scour=new EmpiricalScour();
        var export=new RiverAtlas(out,exp.v,scour);
        Morph.runRiver(exp,LAST,DepthStudy.STEPS,scour,export::save);
        if(export.next!=LAST+1)throw new IOException("Incomplete river series");
    }

    private void save(Morph.MobileFrame b) {
        Morph.Frame f=b.field();
        int e=f.epoch();
        if(e!=next++ || f.seconds()!=e*Morph.EPOCH_SECONDS)
            throw new IllegalStateException("Epoch "+e+" out of sequence");
        if(!(b.peakFroude()<1 && b.peakFroude()>=f.maxFroude() && f.maxFluxError()<1e-6 &&
             f.maxHeadError()<1e-7 && abs(f.residualM3())<1e-4 && f.inM3()>=0 && f.outM3()>=0 &&
             Double.isFinite(f.inM3()+f.outM3())))
            throw new IllegalStateException("Invalid hydraulic or sediment balance at "+e);
        double mouth=DepthStudy.mouth(e);
        Stats stats=verify(b,v.s,v.length,v.width,v.curvature,mouth);
        String line=String.format(Locale.ROOT,
            "%d,%.1f,%.10g,%.2f,%.9g,%.9g,%.10g,%.10g,%.10g,%d,%d,%d,%d,%d,%d,%.8f,%.8f%n",
            e,mouth,b.peakFroude(),v.s[b.peakStation()],stats.fluxError(),f.maxHeadError(),f.inM3(),
            f.outM3(),f.residualM3(),f.dryCells(),f.clippedCrossCells(),f.limitedTransfers(),b.cappedSides(),
            stats.outer(),stats.stable(),stats.maxDepth(),stats.maxSpeed());
        try {
            Files.writeString(out.resolve("balance.csv"),line,APPEND);
            if(!KEEP.contains(e))return;
            if(mouth!=Valley.MAY_MOUTH)throw new IllegalStateException("Unexpected stage "+e);
            if(e==0){
                initial=f.bed().clone();
                scour.write(out);
            }
            Files.write(out.resolve("e"+e+".bin"),cells(f,initial),CREATE_NEW);
            Files.write(out.resolve("z"+e+".bin"),levels(b),CREATE_NEW);
            System.out.print(line);
        } catch(IOException ex){throw new UncheckedIOException(ex);}
    }

    record Stats(int stable,int outer,double fluxError,double maxDepth,double maxSpeed) {}

    static Stats verify(Morph.MobileFrame b,double[] s,double length,double[] width,
                        double[] curvature,double mouth) {
        Morph.Frame f=b.field();
        int n=s.length;
        if(width.length!=n||curvature.length!=n||f.surface().length!=n||b.toe().length!=2*n||
           f.bed().length!=n*M||f.depth().length!=n*M||f.along().length!=n*M||f.cross().length!=n*M)
            throw new IllegalArgumentException("Incompatible geometry");
        int stable=0,outer=0,dry=0;
        double error=0,maxDepth=0,maxSpeed=0;
        for(int i=0;i<n;i++){
            double left=b.toe()[2*i],right=b.toe()[2*i+1],w=width[i]/M;
            if(!(left>=0&&right>=0&&w>0&&Double.isFinite(f.surface()[i]+left+right)))
                throw new IllegalStateException("Invalid geometry at "+i);
            double q=0,areaLeft=0,areaRight=0;
            for(int j=0;j<M;j++){
                int p=M*i+j;
                double h=f.depth()[p],u=f.along()[p],cross=f.cross()[p];
                if(!(h>=0&&Double.isFinite(h)&&Double.isFinite(u)&&Double.isFinite(cross)&&
                     Double.isFinite(f.bed()[p])&&abs(h-max(0,f.surface()[i]-f.bed()[p]))<1e-8))
                    throw new IllegalStateException("Invalid cell "+p+" at epoch "+f.epoch());
                if(h==0)dry++;
                double area=h*(w+(j==0?left:j==M-1?right:0));
                // The full-strip mean u already includes the open fraction at bridge piles.
                q+=area*u;
                if(j<M/2)areaLeft+=area;
                if(j>M/2)areaRight+=area;
                maxDepth=max(maxDepth,h);
                maxSpeed=max(maxSpeed,hypot(u,cross));
            }
            error=max(error,abs(q-Valley.flow(s[i],length,mouth)));
            if(!(error<1e-6))throw new IllegalStateException("Discharge at station "+i+" epoch "+f.epoch());
            if(abs(curvature[i])*width[i]>=BendMetrics.STRONG&&BendMetrics.stable(curvature,i)){
                stable++;
                double delta=areaLeft/((M/2)*w+left)-areaRight/((M/2)*w+right);
                if(signum(curvature[i])*delta>1e-9)outer++;
            }
        }
        if(dry!=f.dryCells())throw new IllegalStateException("Dry count mismatch");
        return new Stats(stable,outer,error,maxDepth,maxSpeed);
    }

    static byte[] cells(Morph.Frame f,double[] initial) {
        if(f.depth().length!=initial.length)throw new IllegalArgumentException("Initial bed shape");
        var buffer=ByteBuffer.allocate(initial.length*8).order(ByteOrder.LITTLE_ENDIAN);
        for(int p=0;p<initial.length;p++){
            buffer.putShort(BankAtlas.mm(f.depth()[p])).putShort(BankAtlas.mm(f.along()[p]))
                .putShort(BankAtlas.mm(f.cross()[p])).putShort(BankAtlas.mm(f.bed()[p]-initial[p]));
        }
        return buffer.array();
    }

    static byte[] levels(Morph.MobileFrame b) {
        double[] surface=b.field().surface();
        var buffer=ByteBuffer.allocate(surface.length*12).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<surface.length;i++){
            buffer.putFloat((float)surface[i]).putFloat((float)b.toe()[2*i]).putFloat((float)b.toe()[2*i+1]);
        }
        return buffer.array();
    }
}
