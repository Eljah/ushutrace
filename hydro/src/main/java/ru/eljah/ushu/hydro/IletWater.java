package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.Locale;
import java.util.zip.*;
import static java.lang.Math.*;
import static ru.eljah.ushu.hydro.Ilet.*;

/** Seasonal evidence for surface water, not a depth measurement. See docs/ilet-water.md. */
public final class IletWater {
    private static final int MAGIC=0x49574D31; // IWM1
    final double[] spring=new double[N*M],summer=new double[N*M];

    static IletWater read(Path file)throws IOException{
        IletWater out=new IletWater();
        try(var in=new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))){
            if(in.readInt()!=MAGIC||in.readInt()!=N||in.readInt()!=M)
                throw new IOException("Unexpected Ilet water grid: "+file);
            for(double[] values:new double[][]{out.spring,out.summer})
                for(int k=0;k<values.length;k++){
                    int b=in.readUnsignedByte();
                    values[k]=b==255?Double.NaN:b/254.;
                }
            if(in.read()!=-1)throw new IOException("Trailing Ilet water samples");
        }
        return out;
    }

    private void write(Path file)throws IOException{
        try(var out=new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))){
            out.writeInt(MAGIC);out.writeInt(N);out.writeInt(M);
            for(double[] values:new double[][]{spring,summer})
                for(double value:values)out.writeByte(Double.isFinite(value)?(int)round(value*254):255);
        }
    }

    // EPSG:32639 Sentinel-2 L2A COG chips. B03/B08 are harmonised surface
    // reflectance x 10000. SCL is upsampled from 20 m by nearest neighbour.
    private static final int W=560,H=380;
    private static double unit(double value){return max(0,min(1,value));}

    private static final class Scene {
        final float[] score=new float[W*H];
        final String name;
        private static byte[] bytes(Path folder,String key,int stride)throws IOException{
            byte[] b=Files.readAllBytes(folder.resolve(key+".raw"));
            if(b.length!=W*H*stride)throw new IOException("Unexpected scene size: "+key);
            return b;
        }
        Scene(Path folder,String id,double wetNir,double dryNir,double dryIndex,double wetIndex)throws IOException{
            name=id;
            ShortBuffer green=ByteBuffer.wrap(bytes(folder,"B03"+id,2)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            ShortBuffer nir=ByteBuffer.wrap(bytes(folder,"B08"+id,2)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            byte[] scl=bytes(folder,"SCL"+id,1);
            for(int k=0;k<score.length;k++){
                int c=scl[k];
                double g=Short.toUnsignedInt(green.get(k)),n=Short.toUnsignedInt(nir.get(k));
                // Discard invalid, saturated, cloud shadow, cloud, cirrus and snow.
                // Local dark pixels (2) and unclassified pixels (7) may be water.
                if(c<2||c==3||c>7||g==0||n==0){
                    score[k]=Float.NaN;
                }else{
                    double ndwi=(g-n)/(g+n);
                    score[k]=(float)(.75*unit((dryNir-n)/(dryNir-wetNir))
                        +.25*unit((ndwi-dryIndex)/(wetIndex-dryIndex)));
                }
            }
        }
        double sample(double east,double north){
            double x=(east-333600)/10-.5,y=(6227500-north)/10-.5;
            int i=(int)floor(x),j=(int)floor(y);
            if(i<0||i+1>=W||j<0||j+1>=H)throw new IllegalArgumentException("Ilet outside Sentinel window");
            double sum=0,weight=0;
            for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){
                double value=score[(j+dy)*W+i+dx];
                if(!Double.isFinite(value))continue;
                double w=(dx==0?1-(x-i):x-i)*(dy==0?1-(y-j):y-j);
                sum+=value*w;weight+=w;
            }
            return weight>=.6?sum/weight:Double.NaN;
        }
    }

    // Two observations must agree that a location was observable. Prefer the
    // broadest spring extent, but temper single-date artefacts with a revisit.
    private static double combine(double a,double b,double c,boolean high){
        if(!Double.isFinite(a))return .5*(b+c);
        if(!Double.isFinite(b))return .5*(a+c);
        if(!Double.isFinite(c))return .5*(a+b);
        if(high)return max(.85*a+.15*min(b,c),.70*b+.30*a);
        return a+b+c-min(a,min(b,c))-max(a,max(b,c));
    }

    private static void report(String id,Ilet river,double[] values){
        double sum=0;
        int count=0;
        for(int k=0;k<values.length;k++)if(Double.isFinite(values[k])){
            sum+=values[k]*river.width[k/M];
            count++;
        }
        System.out.printf(Locale.ROOT,"%s: %d/%d valid, equivalent width %.2f m%n",id,count,values.length,sum/count);
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=5)throw new IllegalArgumentException("IletWater data ilet-ways.csv yushut.bin raster-dir output");
        Ilet river=new Ilet(Path.of(args[0]),Path.of(args[1]),Path.of(args[2]));
        Path dir=Path.of(args[3]);
        Scene[] scenes={
            new Scene(dir,"416",170,850,-.43,.17),
            new Scene(dir,"423",420,1040,-.40,-.07),
            new Scene(dir,"503",275,1050,-.40,-.01),
            new Scene(dir,"705",500,1650,-.55,-.10),
            new Scene(dir,"829",380,1360,-.61,-.04),
            new Scene(dir,"905",380,1360,-.61,-.04)};
        IletWater water=new IletWater();
        double[][] data=new double[scenes.length][N*M];
        for(int i=0;i<N;i++)for(int j=0;j<M;j++){
            var point=river.axis[i].add(river.normal[i],river.width[i]*(j-M/2)/M);
            var p=Width.project(0,point.lat(),point.lon(),river.s[i]);
            int k=i*M+j;
            for(int t=0;t<scenes.length;t++)data[t][k]=scenes[t].sample(p.e(),p.n());
            water.spring[k]=combine(data[0][k],data[1][k],data[2][k],true);
            water.summer[k]=combine(data[3][k],data[4][k],data[5][k],false);
            // The spectrometer sees the bridge deck and cannot see water beneath it.
            for(var site:river.works.sites)if(abs(river.s[i]-site.s())<=10)
                water.spring[k]=water.summer[k]=Double.NaN;
        }
        for(int t=0;t<scenes.length;t++)report(scenes[t].name,river,data[t]);
        Path file=Path.of(args[4]);
        water.write(file);
        IletWater quantised=read(file);
        report("spring",river,quantised.spring);
        report("summer",river,quantised.summer);
    }
}
