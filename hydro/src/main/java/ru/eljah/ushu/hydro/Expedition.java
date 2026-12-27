package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** Shared static geography, four-hour control fields and game asset. RiverAtlas provides the map fields. */
public final class Expedition {
    static final int M=17,EPOCHS=8;
    static final int MAGIC=0x55534832;
    final Valley v;
    private final Path atlas,output;
    final double[] wood;
    final Structures structures;
    private final List<String> log=new ArrayList<>(),objects=new ArrayList<>();
    private double[] finalBed;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        if(args.length!=2)throw new IllegalArgumentException("Expedition data target");
        new Expedition(Path.of(args[0]),Path.of(args[1])).build();
    }
    // Numerical surveys need the identical inventory, without shading or game output.
    Expedition(Path data)throws Exception{this(data,null);}

    Expedition(Path data,Path target)throws Exception{
        var tile=new Terrain(data.resolve("N56E048.hgt.gz"));
        v=new Valley(Valley.read(data.resolve("osm.csv"),data.resolve("width.csv")),tile);
        output=target;
        atlas=target==null?null:Files.createDirectories(output.resolve("atlas/data"));
        if(atlas!=null)tile.shade(atlas.resolve("relief.jpg"));
        structures=Structures.read(v,M,data.resolve("structures.csv"));
        wood=new double[v.n*M];
        inventory(data.resolve("wood.csv"));
    }
    private void inventory(Path observations)throws IOException {
        // Schematic partial obstructions at outer banks of strong bends, no random positions.
        for(int start=60;start<v.n-360;start+=360){
            int best=-1;
            double score=.006;
            for(int i=start;i<start+240;i++){
                if(v.width[i]<4)continue;
                double h=v.curvature[i]>0?v.left[i]:v.right[i];
                double value=abs(v.curvature[i])*(1+min(1,max(0,h/10)));
                if(value>score){score=value;best=i;}
            }
            if(best>=0) addLog(best,v.curvature[best]>0?.15:.85,min(5,v.width[best]*.30),
                .37,"model","Сценарное дерево на внешнем берегу");
        }
        List<String> rows=Files.readAllLines(observations);
        for(int k=1;k<rows.size();k++){
            String[] row=rows.get(k).split(",",5);
            int i=(int)round(Double.parseDouble(row[0])/Valley.STEP);
            addLog(i,Double.parseDouble(row[1]),Double.parseDouble(row[2]),Double.parseDouble(row[3]),"observed",row[4]);
        }
    }
    private void addLog(int i,double fraction,double span,double block,String kind,String note){
        if(i<0||i>=v.n||!(fraction>=0&&fraction<=1&&span>0&&block>0&&block<1))throw new IllegalArgumentException("Wood input");
        int j0=min(M-1,(int)(M*fraction));
        objects.add("{\"i\":"+i+",\"j\":"+j0+",\"kind\":\""+kind+"\",\"label\":\""+
                note.replace("\\","\\\\").replace("\"","\\\"").replace("<","\\u003c")+"\"}");
        for(int k=max(i-1,0);k<=min(i+1,v.n-1);k++){
            for(int j=0;j<M;j++){
                double delta=abs(j-j0)*v.width[k]/M;
                if(delta<=span*.5)wood[k*M+j]=max(wood[k*M+j],block*(i==k?1:.27));
            }
        }
    }
    private void build() throws Exception {
        System.out.printf("Axis %.3f m, %d x %d, level %.2f -> %.2f m, wood %d%n",
            v.length,v.n,M,v.level[0],v.level[v.n-1],objects.size());
        Files.writeString(atlas.resolve("meta.json"),"""
            {"n":%d,"across":%d,"epochs":%d,"snapshots":%s,"step":%d,"seconds":%d,
             "bounds":[%s,%s,%s,%s],"start":%.0f,
             "structures":[%s],
             "wood":[%s]}
            """.formatted(v.n,M,Collections.max(RiverAtlas.KEEP),new TreeSet<>(RiverAtlas.KEEP),Valley.STEP,Morph.EPOCH_SECONDS,Terrain.W,Terrain.S,Terrain.E,Terrain.NORTH,
                         Valley.START,structures.json(),String.join(",\n",objects)));
        ByteBuffer stations=le(v.n*11*4);
        for(int i=0;i<v.n;i++){
            for(double a:new double[]{v.lon[i],v.lat[i],v.width[i],v.dem[i],v.left[i],v.right[i],v.level[i],
                v.q[i],v.quality[i],v.heading[i],v.s[i]})stations.putFloat((float)a);
        }
        Files.write(atlas.resolve("river.bin"),stations.array());
        Files.createDirectories(output.resolve("control"));
        log.add("scenario,epoch,seconds,sediment_in_m3,sediment_out_m3,eroded_m3,deposited_m3,residual_m3,max_flux_error_m3s,max_Froude,max_head_error_m,limited_transfers,clipped_cross_cells,dry_cells,depth_max_m,speed_max_ms");
        for(boolean mapped:new boolean[]{true,false}){
            Morph.runSteps(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,M,EPOCHS,mapped?wood:null,structures,Morph.SUBSTEPS,
                frame->{
                    try {save(frame,mapped);} catch(IOException ex){throw new UncheckedIOException(ex);}
                });
        }
        Files.write(output.resolve("control/balances.csv"),log);
    }
    private static ByteBuffer le(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
    private static short mm(double value){
        if(!(abs(value)<=32.767))throw new IllegalArgumentException("Invalid hydraulic value: "+value);
        return (short)round(1000*value);
    }
    private void save(Morph.Frame f,boolean mapped)throws IOException {
        String kind=mapped?"atlas":"game";
        double maxDepth=0,maxSpeed=0;
        for(int k=0;k<v.n*M;k++){
            maxDepth=max(maxDepth,f.depth()[k]);maxSpeed=max(maxSpeed,hypot(f.along()[k],f.cross()[k]));
        }
        String row=String.format(Locale.ROOT,"%s,%d,%.0f,%.9f,%.9f,%.9f,%.9f,%.9g,%.9g,%.6f,%.8g,%d,%d,%d,%.4f,%.4f",
            kind,f.epoch(),f.seconds(),f.inM3(),f.outM3(),f.erodedM3(),f.depositedM3(),f.residualM3(),
            f.maxFluxError(),f.maxFroude(),f.maxHeadError(),f.limitedTransfers(),f.clippedCrossCells(),f.dryCells(),maxDepth,maxSpeed);
        log.add(row);
        System.out.println(row);
        if(!(abs(f.residualM3())<1e-4&&f.maxFluxError()<1e-6&&maxDepth>0&&maxSpeed>0))
            throw new IllegalStateException("Hydraulic balance did not close");
        if(mapped){
            ByteBuffer grid=le(v.n*M*6),water=le(v.n*4);
            for(double a:f.surface())water.putFloat((float)a);
            for(int k=0;k<v.n*M;k++)grid.putShort(mm(f.depth()[k])).putShort(mm(f.along()[k])).putShort(mm(f.cross()[k]));
            Files.write(output.resolve("control/e"+f.epoch()+".bin"),grid.array());
            Files.write(output.resolve("control/z"+f.epoch()+".bin"),water.array());
            if(f.epoch()==EPOCHS)finalBed=f.bed();
        } else if(f.epoch()==EPOCHS) {
            // Positions are metric east/north increments at the local latitude, independent of map tiles.
            ByteBuffer game=le(16+v.n*(20+6*M));
            game.putInt(MAGIC).putInt(v.n).putInt(M).putInt(Valley.STEP);
            double east=0,north=0,diff=0;
            for(int i=0;i<v.n;i++){
                if(i>0){
                    double phi=toRadians((v.lat[i]+v.lat[i-1])*.5);
                    double f0=1-.00669437999014*pow(sin(phi),2);
                    east+=toRadians(v.lon[i]-v.lon[i-1])*6378137*cos(phi)/sqrt(f0);
                    north+=toRadians(v.lat[i]-v.lat[i-1])*6335439.32729/pow(f0,1.5);
                }
                game.putFloat((float)east).putFloat((float)north).putFloat((float)v.width[i])
                    .putFloat((float)v.left[i]).putFloat((float)v.right[i]);
                for(int j=0;j<M;j++){
                    int k=i*M+j;
                    game.putShort(mm(f.depth()[k])).putShort(mm(f.along()[k])).putShort(mm(f.cross()[k]));
                    diff=max(diff,abs(f.bed()[k]-finalBed[k]));
                }
            }
            System.out.printf("Strongest bed difference between wood scenarios %.6f m%n",diff);
            Files.write(output.resolve("yushut.bin"),game.array());
        }
    }
}
