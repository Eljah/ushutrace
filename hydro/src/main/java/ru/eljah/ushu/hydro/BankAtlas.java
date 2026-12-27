package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

import static java.lang.Math.*;

/** Compare complete unrounded snapshots on the original OSM chainage.
 * Bed changes are relative to the common initial bed, including in dry cells. */
public final class BankAtlas {
    private static final int M=BankStudy.M;
    private BankAtlas(){}
    record Fields(double[] z,double[] h,double[] u,double[] v,double[] toe,double[] crest){
        double stage(int i){
            for(int p=i*M;p<(i+1)*M;p++)if(h[p]>0)return z[p]+h[p];
            throw new IllegalStateException("Dry cross section "+i);
        }
        double speed(int p){return hypot(u[p],v[p]);}
    }

    private static double[] vector(DataInputStream in,int n)throws IOException{
        double[] a=new double[n];
        for(int i=0;i<n;i++){
            a[i]=in.readDouble();
            if(!Double.isFinite(a[i]))throw new IOException("Non-finite field");
        }
        return a;
    }
    static Fields read(Path folder,int epoch,int n,boolean mobile)throws IOException{
        Path file=folder.resolve((mobile?"b":"e")+epoch+".bin");
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file),1<<20))){
            if(in.readInt()!=epoch||in.readInt()!=n*M)throw new IOException("Header: "+file);
            Fields a=new Fields(vector(in,n*M),vector(in,n*M),vector(in,n*M),vector(in,n*M),
                mobile?vector(in,2*n):new double[2*n],mobile?vector(in,2*n):new double[2*n]);
            if(mobile){vector(in,2*n);vector(in,2*n);}
            if(in.read()!=-1)throw new IOException("Extra bytes: "+file);
            return a;
        }
    }
    static short mm(double metres){
        long v=round(1000*metres);
        if(v<Short.MIN_VALUE||v>Short.MAX_VALUE||!Double.isFinite(metres))
            throw new IllegalArgumentException("Value outside atlas range: "+metres);
        return (short)v;
    }
    static byte[] encode(Valley v,Fields a,Fields b,Fields start){
        ByteBuffer out=ByteBuffer.allocate(160*v.n).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<v.n;i++){
            for(int p=i*M;p<(i+1)*M;p++)out.putShort(mm(b.h[p])).putShort(mm(b.speed(p)));
            for(double[] sides:new double[][]{b.toe,b.crest})
                for(int j=i*2;j<i*2+2;j++)out.putFloat((float)sides[j]);
            out.putFloat((float)(b.stage(i)-start.stage(i))).putFloat((float)(b.stage(i)-a.stage(i)));
            for(int p=i*M;p<(i+1)*M;p++)out.putShort(mm(b.z[p]-start.z[p]));
            for(int p=i*M;p<(i+1)*M;p++)out.putShort(mm(a.z[p]-start.z[p]));
        }
        return out.array();
    }

    static void checkReference(Path web,Fields a,int epoch)throws IOException{
        byte[] file=Files.readAllBytes(web.resolve("e"+epoch+".bin"));
        ByteBuffer buf=ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        for(int p=0;p<a.h.length;p++){
            if(buf.getShort()!=mm(a.h[p])||buf.getShort()!=mm(a.speed(p)))
                throw new IOException("Incompatible fixed snapshot "+epoch+" at cell "+p);
        }
        if(buf.hasRemaining())throw new IOException("Grid size mismatch");
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=5)throw new IllegalArgumentException("BankAtlas hydro/data fixed/s16 mobile/s16 web/src/main/site/atlas epochs (e.g. 8,48,96)");
        Valley v=BankStudy.valley(Path.of(args[0]));
        Path fixed=Path.of(args[1]),mobile=Path.of(args[2]),atlas=Path.of(args[3]);
        Path target=Files.createDirectories(atlas.resolve("banks"));
        Fields start=read(fixed,0,v.n,false),initial=read(mobile,0,v.n,true);
        checkReference(atlas.resolve("bends"),start,0);
        if(!Arrays.equals(start.h,initial.h)||!Arrays.equals(start.z,initial.z)
                ||!Arrays.equals(start.u,initial.u)||!Arrays.equals(start.v,initial.v))
            throw new IOException("Initial conditions differ");
        for(String id:args[4].split(",")){
            int e=Integer.parseInt(id);
            Fields a=read(fixed,e,v.n,false),b=read(mobile,e,v.n,true);
            checkReference(atlas.resolve("bends"),a,e);
            byte[] out=encode(v,a,b,start);
            Files.write(target.resolve("b"+e+".bin"),out);
            System.out.println("Verified e"+e+" and published "+out.length+" bytes");
        }
    }
}
