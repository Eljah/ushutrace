package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Export the game scenario for the browser's bend comparison. Run from the repository root:
 * java -cp hydro/target/classes ru.eljah.ushu.hydro.BendAtlas hydro/data web/src/main/site/atlas/bends
 * The double-precision diagnostics must match before any rounded grids are published. */
public final class BendAtlas {
    private static final int M=Expedition.M, STEPS=16;
    private static final List<Integer> EPOCHS=List.of(0,8,48,96);
    private BendAtlas(){}

    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("BendAtlas hydro/data web/src/main/site/atlas/bends");
        Path data=Path.of(args[0]).toAbsolutePath().normalize(),out=Path.of(args[1]);
        Path csv=data.resolve("../../docs/data/bend-game.csv").normalize();
        List<String> reference=Files.readAllLines(csv);
        if(reference.isEmpty()||!BendMetrics.header().equals(reference.get(0)))
            throw new IOException("Unexpected bend reference header: "+csv);
        var tile=new Terrain(data.resolve("N56E048.hgt.gz"));
        var v=new Valley(Valley.read(data.resolve("osm.csv"),data.resolve("width.csv")),tile);
        if(v.n!=28052||M!=17||v.q[v.n-1]!=20)throw new IllegalArgumentException("Unexpected grid or May flow");
        var structures=Structures.read(v,M,data.resolve("structures.csv"));
        Map<String,byte[]> files=new LinkedHashMap<>();
        files.put("axis.bin",axis(v));
        Morph.runSteps(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,M,96,
            null,structures,STEPS,f->{
                if(!EPOCHS.contains(f.epoch()))return;
                // Recompute on the original arrays. Comparisons of mm-quantized values would introduce ties.
                String row=BendMetrics.row(f,v.curvature,v.width,M,v.left,v.right);
                if(!reference.contains(row))throw new IllegalStateException("Mismatch with "+csv+" at epoch "+f.epoch());
                files.put("e"+f.epoch()+".bin",grid(f));
            });
        if(files.size()!=EPOCHS.size()+1)throw new IOException("Incomplete bend series");
        Files.createDirectories(out);
        for(var file:files.entrySet())Files.write(out.resolve(file.getKey()),file.getValue());
    }

    // Headerless little-endian float32 records, including both end sections.
    private static byte[] axis(Valley v){
        ByteBuffer buf=ByteBuffer.allocate(v.n*4*Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        int stable=0;
        for(int i=0;i<v.n;i++){
            float s=(float)v.s[i],w=(float)v.width[i],k=(float)v.curvature[i];
            if(!Float.isFinite(s)||!Float.isFinite(w)||!Float.isFinite(k)||w<=0)
                throw new IllegalArgumentException("Bad cross-section "+i);
            boolean keep=Math.abs(v.curvature[i])*v.width[i]>=BendMetrics.STRONG&&BendMetrics.stable(v.curvature,i);
            buf.putFloat(s).putFloat(w).putFloat(k).putFloat(keep?1f:0f);
            if(keep)stable++;
        }
        System.out.println("Sections "+v.n+", stable strong bends "+stable+", cells "+v.n*M);
        return buf.array();
    }

    // Each station contains M consecutive pairs from the left bank to the right.
    private static byte[] grid(Morph.Frame f){
        ByteBuffer buf=ByteBuffer.allocate(f.depth().length*2*Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        double maxDepth=0,maxSpeed=0;
        for(int i=0;i<f.depth().length;i++){
            double depth=f.depth()[i],speed=Math.hypot(f.along()[i],f.cross()[i]);
            buf.putShort(mm(depth,i)).putShort(mm(speed,i));
            maxDepth=Math.max(maxDepth,depth);
            maxSpeed=Math.max(maxSpeed,speed);
        }
        System.out.printf(Locale.ROOT,"Epoch %d matches CSV. Max depth %.6f m, max speed %.6f m/s%n",
                          f.epoch(),maxDepth,maxSpeed);
        return buf.array();
    }

    private static short mm(double x,int cell){
        if(!(x>=0&&x<=Short.MAX_VALUE*.001))
            throw new IllegalArgumentException("Invalid hydraulic value "+x+" in cell "+cell);
        return (short)Math.round(x*1000);
    }
}
