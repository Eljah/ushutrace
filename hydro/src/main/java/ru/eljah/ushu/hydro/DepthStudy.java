package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

import static java.lang.Math.*;

/** Same hydrograph and geometry, three different initial beds. See docs/depth.md. */
public final class DepthStudy {
    private DepthStudy() {}
    static final int M=Expedition.M, PERIOD=48;
    static final String[] STAGES={"start","cycle1","cycle2","final"};
    static final double LOW=3;
    static final int STEPS=16;

    static double mouth(int epoch) {
        if(epoch==0)return Valley.MAY_MOUTH;
        int p=(epoch-1)%PERIOD;
        if(p<6||p>=42)return Valley.MAY_MOUTH;
        return p<14||p>=34?Valley.REFERENCE_MOUTH:LOW;
    }

    private static boolean stable(Valley v,int i) {
        return abs(v.curvature[i])*v.width[i]>=BendMetrics.STRONG && BendMetrics.stable(v.curvature,i);
    }

    private static double half(Valley v,Morph.MobileFrame b,int i,int side) {
        double volume=0,width=0;
        for(int j=0;j<M/2;j++){
            double w=v.width[i]/M+(j==0?b.toe()[2*i+side]:0);
            volume+=w*b.field().depth()[i*M+(side==0?j:M-1-j)];
            width+=w;
        }
        return volume/width;
    }

    public static void main(String[] args)throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("DepthStudy hydro/data output 0|1|2|compare");
        Path data=Path.of(args[0]),out=Files.createDirectories(Path.of(args[1]));
        Valley v=BankStudy.valley(data);
        if(args[2].equals("compare")){compare(v,out);return;}
        int seed=Integer.parseInt(args[2]);
        var works=Structures.read(v,M,data.resolve("structures.csv"));
        double[] low=new double[v.n];
        for(int i=0;i<v.n;i++)low[i]=Valley.flow(v.s[i],v.length,LOW);
        Path csv=out.resolve(seed+"-balance.csv");
        Files.writeString(csv,"epoch,mouth_m3s,peak_Fr,station_m,dQ_m3s,dH_m,feed_m3,export_m3,residual_m3,dry,clipped,limited,bank_caps,outer_deeper,stable\n",StandardOpenOption.CREATE_NEW);
        Morph.runMobile(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,M,
            PERIOD*(STAGES.length-1),works,STEPS,BendSeed.values()[seed],
            e->mouth(e)==LOW?low:mouth(e)==Valley.MAY_MOUTH?v.q:v.referenceQ,b->{
                Morph.Frame f=b.field();
                int e=f.epoch(),outer=0,n=0;
                for(int i=0;i<v.n;i++)if(stable(v,i)){
                    n++;
                    int side=v.curvature[i]>0?0:1;
                    if(half(v,b,i,side)>half(v,b,i,1-side)+1e-9)outer++;
                }
                String line=String.format(Locale.ROOT,"%d,%.1f,%.10g,%.2f,%.9g,%.9g,%.10g,%.10g,%.10g,%d,%d,%d,%d,%d,%d%n",
                    e,mouth(e),b.peakFroude(),v.s[b.peakStation()],f.maxFluxError(),f.maxHeadError(),f.inM3(),
                    f.outM3(),f.residualM3(),f.dryCells(),f.clippedCrossCells(),f.limitedTransfers(),b.cappedSides(),outer,n);
                try {
                    Files.writeString(csv,line,StandardOpenOption.APPEND);
                    if(e%PERIOD==0){
                        System.out.print(seed+" "+line);
                        String key=seed+"-"+STAGES[e/PERIOD];
                        Files.write(out.resolve(key+".bin"),BendAtlas.grid(f));
                        var buf=ByteBuffer.allocate(2*v.n*4).order(ByteOrder.LITTLE_ENDIAN);
                        for(double d:b.toe()){
                            if(!(d>=0&&d<Float.MAX_VALUE))throw new IllegalStateException("Bank displacement");
                            buf.putFloat((float)d);
                        }
                        Files.write(out.resolve(key+".toe"),buf.array());
                        // Keep doubles until cross-run comparison, even for exposed bed.
                        try(var stream=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                                out.resolve(key+".raw")),1<<20))){
                            stream.writeInt(outer);
                            for(double d:f.depth())stream.writeDouble(d);
                            for(double z:f.bed())stream.writeDouble(z);
                        }
                    }
                } catch(IOException ex){throw new UncheckedIOException(ex);}
            });
    }

    private static double[] differences(double[][] x) {
        double[] rms=new double[3];
        int k=0;
        for(int a=0;a<2;a++)for(int b=a+1;b<3;b++){
            double sum=0;
            for(int i=0;i<x[a].length;i++){
                double delta=x[a][i]-x[b][i];
                sum+=delta*delta;
            }
            double cm=100*sqrt(sum/x[a].length);
            if(!Double.isFinite(cm))throw new IllegalStateException("Invalid field");
            rms[k++]=cm;
        }
        return rms;
    }

    private static void compare(Valley v,Path out)throws IOException {
        int n=0;
        for(int i=0;i<v.n;i++)if(stable(v,i))n++;
        StringJoiner rows=new StringJoiner(",\n");
        for(int t=0;t<STAGES.length;t++){
            double[][] depth=new double[3][v.n*M],bed=new double[3][v.n*M];
            double[] pct=new double[3];
            for(int seed=0;seed<3;seed++){
                String key=seed+"-"+STAGES[t];
                if(Files.size(out.resolve(key+".bin"))!=v.n*M*4L||Files.size(out.resolve(key+".toe"))!=v.n*8L)
                    throw new IOException("Incomplete "+key);
                try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(out.resolve(key+".raw")),1<<20))){
                    pct[seed]=in.readInt()*100.0/n;
                    for(int i=0;i<v.n*M;i++)depth[seed][i]=in.readDouble();
                    for(int i=0;i<v.n*M;i++)bed[seed][i]=in.readDouble();
                    if(in.read()!=-1)throw new IOException("Grid size");
                }
            }
            rows.add("\""+STAGES[t]+"\":{\"hours\":"+t*PERIOD/2+",\"outerPercent\":"+Arrays.toString(pct)
                +",\"rmsCm\":"+Arrays.toString(differences(depth))+",\"bedRmsCm\":"+Arrays.toString(differences(bed))+"}");
        }
        String json="{\"steps\":"+STEPS+",\"hoursPerCycle\":"+PERIOD/2+",\"sections\":"+v.n+
            ",\"stable\":"+n+",\"stages\":{\n"+rows+"}}\n";
        Files.writeString(out.resolve("comparison.json"),json);
        System.out.println(json);
    }
}
