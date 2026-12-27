package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import static org.junit.Assert.*;

public class AtlasFieldTest {
    private static ByteBuffer file(String path)throws IOException{
        return ByteBuffer.wrap(Files.readAllBytes(Paths.get(path))).order(ByteOrder.LITTLE_ENDIAN);
    }
    @Test public void offlineAssetMatchesEveryPublishedCell()throws Exception{
        String folder="../web/src/main/site/atlas/flow/";
        ByteBuffer e=file(folder+"e144.bin"),z=file(folder+"z144.bin");
        ByteBuffer a=file("src/main/resources/assets/yushut.bin");
        assertEquals(0x55534833,a.getInt());
        int n=a.getInt();
        assertEquals(28052,n);
        assertEquals(17,a.getInt());assertEquals(5,a.getInt());
        assertEquals(GeoRiver.EPOCH,a.getInt());
        for(int i=0;i<n;i++){
            a.position(a.position()+20);
            z.getFloat();
            assertEquals(z.getFloat(),a.getFloat(),0);
            assertEquals(z.getFloat(),a.getFloat(),0);
            for(int j=0;j<17;j++){
                for(int k=0;k<3;k++)assertEquals(e.getShort(),a.getShort());
                e.getShort();
            }
        }
        assertEquals(0,a.remaining());assertEquals(0,e.remaining());assertEquals(0,z.remaining());
    }

    @Test public void actualStripCentresAndCurrentInWorldSpace()throws Exception{
        String folder="../web/src/main/site/atlas/flow/";
        ByteBuffer e=file(folder+"e144.bin"),z=file(folder+"z144.bin");
        ByteBuffer a=file("src/main/resources/assets/yushut.bin");
        for(int origin:new int[]{98710,108960,109615,119080,121040,135690}){
            GeoRiver r=new GeoRiver(a.array(),origin);
            assertEquals(origin,r.origin(),0);
            for(int s=0;s<=100;s+=5){
                int i=(origin+s)/5;
                double w=a.getFloat(20+130*i+8),l=z.getFloat(i*12+4),h=z.getFloat(i*12+8);
                assertEquals(-w/2-l,r.left(s),1e-7);
                assertEquals(w/2+h,r.right(s),1e-7);
                assertEquals(w+l+h,r.width(s),1e-7);
                r.locate(s);
                for(int j=0;j<17;j++){
                    double left=w*(j/17.-.5)-(j==0?l:0),right=w*((j+1)/17.-.5)+(j==16?h:0);
                    double d=.5*(left+right),x=r.east(d,s),y=r.north(d,s);
                    assertEquals(d,r.stripCenter(j,s),1e-7);
                    assertEquals(j+1,r.atlasStrip(d,s));
                    int k=(17*i+j)*8;
                    double depth=e.getShort(k)*.001,along=e.getShort(k+2)*.001,cross=e.getShort(k+4)*.001;
                    assertEquals(depth,r.waterDepth(d,s),1e-7);
                    assertEquals(along,r.speed(d,s),1e-7);
                    assertEquals(cross,r.drift(d,s),1e-7);
                    assertEquals(depth,r.depth(x,y),1e-6);
                    double t=r.direction(s);
                    assertEquals(along,Math.sin(t)*r.vx(x,y)+Math.cos(t)*r.vy(x,y),1e-6);
                    assertEquals(cross,Math.cos(t)*r.vx(x,y)-Math.sin(t)*r.vy(x,y),1e-6);
                }
                assertEquals(0,r.waterDepth(r.left(s)-.001,s),0);
                assertEquals(0,r.speed(r.right(s)+.001,s),0);
            }
        }
    }
}
