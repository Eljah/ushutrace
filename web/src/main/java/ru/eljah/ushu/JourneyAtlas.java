package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import static java.lang.Math.*;

/**
 * Maven-time export for the route overlay. Sample the actual sailing stage,
 * not the atlas epoch chosen by the viewer. Keep this JVM tool out of GWT.
 *
 * All words are little-endian signed shorts. The header holds magic, version,
 * first global row, count, step (m), bands, words per row, visible sand depth
 * (mm), launch offset from the first row (dm) and three reserved words.
 * Rows follow the joined atlas including the fractional row at A-295.
 */
public final class JourneyAtlas {
    private static final int HEADER=12, STEP=5, BANDS=WaterFootprint.BANDS, WORDS=BANDS+11;
    // water.frag adds stationary ripples and a wet sand edge below 0.48 m.
    private static final int SHALLOW_MM=480;
    private JourneyAtlas(){}

    private static short word(double value){
        long rounded=round(value);
        if(!Double.isFinite(value)||rounded<Short.MIN_VALUE||rounded>Short.MAX_VALUE)
            throw new IllegalArgumentException("Invalid route sample "+value);
        return (short)rounded;
    }
    private static short signedDepth(GeoRiver river,int j,double s){
        double d=river.stripCenter(j,s);
        if(river.islandAt(d,s))return 0;
        // Keep the sign even within half a millimetre of the waterline.
        double h=-river.bed(d,s);
        return word(h>0?max(1,h*1000):min(-1,h*1000));
    }
    static byte[] export(GeoRiver river){
        if(!river.isJourney()||!river.hasIlet()||river.origin()!=GeoRiver.START)
            throw new IllegalArgumentException("Expected the whole Mochalishche to A-295 route");
        int first=GeoRiver.START/STEP,last=(int)ceil(GeoRiver.FINISH/STEP);
        int count=last-first+1;
        ByteBuffer out=ByteBuffer.allocate((HEADER+count*WORDS)*2).order(ByteOrder.LITTLE_ENDIAN);
        for(int value:new int[]{0x524a,1,first,count,STEP,BANDS,WORDS,SHALLOW_MM,
                (GeoRiver.START-first*STEP)*10,0,0,0})out.putShort(word(value));
        for(int i=first;i<=last;i++){
            double s=min(i*STEP,GeoRiver.FINISH)-river.origin();
            // 0..16 signed depth in mm. Positive water, negative bare sand,
            // exactly zero reserved for a mapped island on the Ilet.
            for(int j=0;j<BANDS;j++)out.putShort(signedDepth(river,j,s));
            // 17..18 axis to outer edge in cm, including the flooded forest.
            out.putShort(word(-river.left(s)*100)).putShort(word(river.right(s)*100));
            // The banks in the renderer are sampled at whole metres.
            int station=(int)floor(s);
            BankProfile left=new BankProfile(river,station,-1),right=new BankProfile(river,station,1);
            short l=word(left.sandCover()*1000),r=word(right.sandCover()*1000);
            // 19..24 cm of sandy backshore beyond the edge, sand strength
            // and meadow cover (both per mille). Left first in each pair.
            out.putShort(word(l==0?0:100*left.ledge)).putShort(word(r==0?0:100*right.ledge));
            out.putShort(l).putShort(r);
            out.putShort(word(left.meadow*1000)).putShort(word(right.meadow*1000));
            // 25..26 attached emergent beach in cm, *inside* the two edges.
            // 27 difference in mm from the final hydraulic snapshot.
            out.putShort(word(100*river.exposedWidth(-1,s))).putShort(word(100*river.exposedWidth(1,s)));
            out.putShort(word(1000*river.stageRise(s)));
        }
        if(out.hasRemaining())throw new IllegalStateException("Incomplete journey overlay");
        return out.array();
    }
    public static void main(String[] args)throws IOException{
        Path assets=Paths.get(args[0]),target=Paths.get(args[1]).toAbsolutePath();
        GeoRiver river=GeoRiver.journey(Files.readAllBytes(assets.resolve("yushut.bin")),
                Files.readAllBytes(assets.resolve("ilet.bin")),GeoRiver.START);
        Files.createDirectories(target.getParent());
        Files.write(target,export(river));
    }
}
