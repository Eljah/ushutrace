package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import static java.lang.Math.*;

/** Pack the actual published high-water snapshot for all offline game clients.
 * USH3 keeps the original width and both bank offsets; only the outer strips widen. */
final class GameField {
    private static final int MAGIC=0x55534833, M=Expedition.M;
    private GameField(){}

    private static ByteBuffer read(Path flow,String name,int size) throws IOException {
        byte[] bytes=Files.readAllBytes(flow.resolve(name));
        if(bytes.length!=size)throw new IOException("Unexpected atlas grid size: "+name);
        try {
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(bytes);
            if(!Files.readAllLines(flow.resolve("SHA256SUMS")).contains(HexFormat.of().formatHex(hash)+"  "+name))
                throw new IOException("Atlas checksum mismatch: "+name);
        } catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    static void write(Valley v,Path flow,Path output) throws IOException {
        int epoch=Collections.max(RiverAtlas.KEEP);
        ByteBuffer cells=read(flow,"e"+epoch+".bin",v.n*M*8);
        ByteBuffer levels=read(flow,"z"+epoch+".bin",v.n*12);
        ByteBuffer game=ByteBuffer.allocate(20+v.n*(28+6*M)).order(ByteOrder.LITTLE_ENDIAN);
        game.putInt(MAGIC).putInt(v.n).putInt(M).putInt(Valley.STEP).putInt(epoch);
        double east=0,north=0;
        for(int i=0;i<v.n;i++){
            // Accumulate metric displacements before rounding to float, as in USH2.
            if(i>0){
                double phi=toRadians((v.lat[i]+v.lat[i-1])*.5);
                double f0=1-.00669437999014*pow(sin(phi),2);
                east+=toRadians(v.lon[i]-v.lon[i-1])*6378137*cos(phi)/sqrt(f0);
                north+=toRadians(v.lat[i]-v.lat[i-1])*6335439.32729/pow(f0,1.5);
            }
            levels.getFloat(); // local water surface is z=0 in the dynamics
            float left=levels.getFloat(),right=levels.getFloat();
            if(!(left>=0 && right>=0 && Float.isFinite(left+right)))throw new IOException("Invalid banks at "+i);
            game.putFloat((float)east).putFloat((float)north).putFloat((float)v.width[i])
                .putFloat((float)v.left[i]).putFloat((float)v.right[i]).putFloat(left).putFloat(right);
            double q=0,tolerance=1e-5;
            for(int j=0;j<M;j++){
                short depth=cells.getShort(),along=cells.getShort(),cross=cells.getShort();
                cells.getShort(); // historical bed change is only needed by the atlas
                if(depth<0||along<0)throw new IOException("Invalid atlas cell at "+i+"/"+j);
                game.putShort(depth).putShort(along).putShort(cross);
                double w=(float)v.width[i]/(double)M+(j==0?left:j==M-1?right:0);
                q+=w*(depth*.001)*(along*.001);
                tolerance+=w*(.0000005*(depth+along)+.00000025);
            }
            if(abs(q-v.q[i])>tolerance)throw new IOException("Atlas discharge differs from survey at "+i);
        }
        Files.write(output,game.array());
        System.out.printf("Game field: atlas epoch %d, %d x %d cells%n",epoch,v.n,M);
    }
}
