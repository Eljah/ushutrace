package ru.eljah.ushu.hydro;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.StringJoiner;

/**
 * Inspect individual sections of an uncompressed BendStudy snapshot.
 * No interpolation from rounded game/atlas files and no rerun of Morph.
 * All rows are emitted, including straight rows without an outer bank.
 */
public final class BendSections {
    private BendSections(){}

    static Morph.Frame load(Path file,int n) throws IOException {
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file),1<<20))){
            int epoch=in.readInt(),size=in.readInt();
            if(epoch<0||size!=n*Expedition.M)throw new IOException("Incompatible snapshot: "+file);
            double[][] grid=new double[4][size];
            for(double[] values:grid)for(int i=0;i<size;i++){
                values[i]=in.readDouble();
                if(!Double.isFinite(values[i]))throw new IOException("Non-finite value in "+file);
            }
            if(in.read()!=-1)throw new IOException("Trailing bytes in "+file);
            // Only the four saved transverse fields are used by BendMetrics.pair.
            return new Morph.Frame(epoch,(double)epoch*Morph.EPOCH_SECONDS,null,grid[1],grid[2],grid[3],grid[0],
                Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Double.NaN,-1,-1,-1);
        }
    }

    private static String side(String prefix){
        return prefix+"_speed_ms,"+prefix+"_edge_speed_ms,"+prefix+"_depth_m,"+prefix+"_edge_depth_m,"+
                prefix+"_margin_slope_m_m,"+prefix+"_relief_m,"+prefix+"_zero_shore_slope_m_m";
    }

    private static void bank(StringJoiner out,Morph.Frame f,int i,boolean left,Valley v){
        int m=Expedition.M,half=m/2,edge=(int)Math.round(m*.2),step=left?1:-1;
        int a=i*m+(left?0:m-1);
        double speed=0,depth=0,edgeSpeed=0,edgeDepth=0;
        for(int j=0;j<half;j++){
            int p=a+j*step;
            double u=Math.hypot(f.along()[p],f.cross()[p]);
            speed+=u;
            depth+=f.depth()[p];
            if(j<edge){edgeSpeed+=u;edgeDepth+=f.depth()[p];}
        }
        double margin=(f.bed()[a]-f.bed()[a+step*edge])/(edge*v.width[i]/m);
        double zero=f.depth()[a+2*step]/(2.5*v.width[i]/m);
        for(double value:new double[]{speed/half,edgeSpeed/edge,depth/half,edgeDepth/edge,margin,
                left?v.left[i]:v.right[i],zero})out.add(Double.toString(value));
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("BendSections data snapshot.bin > sections.csv");
        Path data=Path.of(args[0]);
        Valley v=new Valley(Valley.read(data.resolve("osm.csv"),data.resolve("width.csv")),
                            new Terrain(data.resolve("N56E048.hgt.gz")));
        Morph.Frame f=load(Path.of(args[1]),v.n);
        double[] delta=new double[7];
        StringBuilder buffer=new StringBuilder();
        System.out.println("epoch,station_m,lon,lat,width_m,curvature_m_inv,group,outer_bank,"+
                           side("left")+","+side("right")+","+side("delta"));
        for(int i=0;i<v.n;i++){
            double k=v.curvature[i];
            boolean straight=Math.abs(k)<=1e-9;
            String group=straight?"straight":Math.abs(k)*v.width[i]<BendMetrics.STRONG?"weak":
                BendMetrics.stable(v.curvature,i)?"stable":"transition";
            StringJoiner line=new StringJoiner(",");
            line.add(Integer.toString(f.epoch())).add(Double.toString(v.s[i])).add(Double.toString(v.lon[i]))
                .add(Double.toString(v.lat[i])).add(Double.toString(v.width[i])).add(Double.toString(k))
                .add(group).add(straight?"":k>0?"left":"right");
            bank(line,f,i,true,v);
            bank(line,f,i,false,v);
            if(!straight)BendMetrics.pair(delta,f,i,Expedition.M,v.width[i],k,v.left,v.right);
            for(double d:delta)line.add(straight?"":Double.toString(d));
            buffer.append(line).append('\n');
            if(buffer.length()>65536){System.out.print(buffer);buffer.setLength(0);}
        }
        System.out.print(buffer);
        if(System.out.checkError())throw new IOException("Failed to write section table");
    }
}
