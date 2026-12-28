package ru.eljah.ushu.sim;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;
import static java.lang.Math.*;

public class IletRiverTest {
    private static byte[] survey(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets/"+name+".bin"));
    }

    @Test public void consecutiveFilesUseOneAxisAndOneStageCorrection()throws Exception{
        byte[] y=survey("yushut"),i=survey("ilet");
        GeoRiver r=GeoRiver.journey(y,i,0),local=GeoRiver.journey(y,i,146995);
        assertEquals(0,r.origin(),0);
        assertEquals(146995,local.origin(),0);
        assertEquals(GeoRiver.FINISH,r.remaining(),0);
        assertEquals(GeoRiver.FINISH,local.origin()+local.remaining(),1e-8);
        assertEquals(149430,GeoRiver.journey(y,i,GeoRiver.FINISH).origin(),0);
        ByteBuffer map=ByteBuffer.wrap(i).order(ByteOrder.LITTLE_ENDIAN);
        int first=20+130*((int)(local.origin()/5)-28051),island=0,sand=0;
        double[] spans=new double[18];
        double dx=map.getFloat(first),dy=map.getFloat(first+4);
        for(int k=0;k<map.getInt(4);k++){
            double s=min(140255+5*k,GeoRiver.FINISH),a=s-local.origin();
            double shift=hypot(r.east(0,s)-map.getFloat(20+130*k),
                    r.north(0,s)-map.getFloat(24+130*k));
            assertTrue(shift<.25);
            assertEquals(0,r.stageRise(s),1e-10);
            assertEquals(r.direction(s),local.direction(a),1e-10);
            assertEquals(r.east(0,s),local.east(0,a)+dx,1e-7);
            assertEquals(r.north(0,s),local.north(0,a)+dy,1e-7);
            int n=r.iletStrands(s,spans);
            assertEquals(0,n%2);
            double left=n>0&&spans[0]==0?spans[1]:0;
            double right=n>0&&spans[n-1]==1?1-spans[n-2]:0;
            assertEquals(left*r.width(s),r.exposedWidth(-1,s),1e-7);
            assertEquals(right*r.width(s),r.exposedWidth(1,s),1e-7);
            for(int z=0;z<n;z++){
                if(z>0)assertTrue(spans[z]>=spans[z-1]);
                if(spans[z]>0&&spans[z]<1)
                    assertEquals(0,r.bed(r.left(s)+spans[z]*r.width(s),s),1e-7);
            }
            for(int j=0;j<17;j++){
                int offset=20+130*k+28+6*j;
                double d=r.stripCenter(j,s),depth=.001*map.getShort(offset);
                assertEquals(max(0,depth),r.waterDepth(d,s),1e-8);
                assertEquals(depth==0,r.islandAt(d,s));
                boolean onSand=false;
                for(int z=0;z<n;z+=2)
                    onSand|=(j+.5)/17>=spans[z]&&(j+.5)/17<=spans[z+1];
                assertEquals(depth<=0,onSand);
                if(depth>0){
                    assertEquals(depth,local.waterDepth(d,a),1e-8);
                    assertEquals(.001*map.getShort(offset+2),r.speed(d,s),1e-8);
                    assertEquals(.001*map.getShort(offset+4),r.drift(d,s),1e-8);
                }else{
                    if(depth==0){
                        island++;
                        assertTrue(r.bed(d,s)>.1);
                    }else{
                        sand++;
                        assertEquals(-depth,r.bed(d,s),1e-8);
                        assertEquals(-depth,local.bed(d,a),1e-8);
                    }
                    assertEquals(0,r.speed(d,s),1e-9);
                    assertEquals(0,r.drift(d,s),1e-9);
                }
            }
        }
        assertTrue(island>0);
        assertTrue(sand>0);
        assertEquals(-.18,r.stageRise(140250),1e-10);
        double up=r.waterDepth(0,140250),down=r.waterDepth(0,140255);
        assertEquals(.5*(up+down),r.waterDepth(0,140252.5),1e-8);
        GeoRiver old=GeoRiver.journey(y,0);
        assertEquals(4080,old.origin(),0);
        assertEquals(GeoRiver.MOUTH,old.origin()+old.remaining(),1e-8);
        assertEquals(old.direction(109590-old.origin()),r.direction(109590),1e-10);
        assertEquals(old.waterDepth(0,140250-old.origin()),r.waterDepth(0,140250),1e-9);
        // The first race keeps its geometry when another survey replaces the cache.
        assertEquals(down,r.waterDepth(0,140255),1e-10);
    }

    @Test public void sandIsNotAnIslandAndTheCurrentStopsExactlyAtTheShore()throws Exception{
        byte[] ilet=survey("ilet");
        ByteBuffer map=ByteBuffer.wrap(ilet).order(ByteOrder.LITTLE_ENDIAN);
        int k=20+130*100+28;
        map.putShort(k,(short)-200);
        map.putShort(k+6,(short)100);
        map.putShort(k+8,(short)300);
        map.putShort(k+10,(short)-60);
        GeoRiver r=GeoRiver.journey(survey("yushut"),ilet,0);
        int s=140755;
        double a=r.stripCenter(0,s),b=r.stripCenter(1,s);
        double shore=a+(b-a)*2/3;
        double[] spans=new double[18];
        assertTrue(r.iletStrands(s,spans)>=2);
        assertEquals(0,spans[0],0);
        assertEquals(shore,r.left(s)+spans[1]*r.width(s),1e-8);
        assertEquals(shore-r.left(s),r.exposedWidth(-1,s),1e-8);
        assertFalse(r.islandAt(a,s));
        assertEquals(.2,r.bed(a,s),1e-8);
        assertEquals(0,r.speed(a,s),1e-8);
        assertEquals(0,r.speed(shore,s),1e-8);
        assertEquals(0,r.drift(shore,s),1e-8);
        assertEquals(.15,r.speed(.5*(b+shore),s),1e-8);
        assertEquals(.3,r.speed(b,s),1e-8);
        assertEquals(-.06,r.drift(b,s),1e-8);
    }

    @Test public void projectionAndBothFloatsCrossTheSeamAndFinish()throws Exception{
        GeoRiver r=GeoRiver.journey(survey("yushut"),survey("ilet"),GeoRiver.START);
        double end=r.remaining(),mouth=GeoRiver.MOUTH-r.origin();
        Boat b=new Boat(r,true);
        for(double s=mouth-100;s<end+4;s+=.5){
            inverse(r,s,r.left(s)+.01);
            inverse(r,s,r.right(s)-.01);
            if(s<end){
                b.reset(s,0);
                assertEquals(0,b.z,1e-8);
            }
        }
        inverse(r,end,0);
        for(double mark:new double[]{mouth,end}){
            b.reset(mark-3,0);
            for(int n=0;n<1200&&b.station<=mark+1;n++){
                double last=b.station;
                b.step(1./60);
                assertTrue(abs(b.station-last)<.1);
                assertFalse(b.grounded());
            }
            assertTrue(b.station>mark+1);
        }
    }

    private void inverse(GeoRiver r,double s,double d){
        double x=r.east(d,s),y=r.north(d,s);
        assertEquals(s,r.station(x,y,s-3),1e-6);
        assertEquals(s,r.station(x,y,s+3),1e-6);
        assertEquals(d,r.offset(x,y,s),1e-6);
    }

    @Test public void exactLaunchChecksBothFloatsAndNeverMovesOnFailure()throws Exception{
        GeoRiver r=GeoRiver.journey(survey("yushut"),survey("ilet"),GeoRiver.START);
        Boat b=new Boat(r,true);
        double s=140255-r.origin();
        assertTrue(b.tryPlace(s,4));
        assertEquals(4,r.offset(b.x,b.y,s)-r.center(s),1e-7);
        double x=b.x,y=b.y;
        assertFalse(b.tryPlace(s+10,r.left(s+10)-r.center(s+10)));
        assertEquals(x,b.x,0);
        assertEquals(y,b.y,0);
        assertEquals(s,b.station,0);
        b.reset(s,r.left(s)-r.center(s));
        double d=r.offset(b.x,b.y,s);
        assertTrue(d>r.left(s)+Boat.BEAM*.5&&d<r.center(s)-4);
        assertEquals(0,b.z,1e-8);
    }

    @Test public void islandsSupportTheHullAboveWaterAndAllowRelaunch()throws Exception{
        GeoRiver r=GeoRiver.journey(survey("yushut"),survey("ilet"),0);
        Boat b=new Boat(r,true);
        for(int s:new int[]{146995,148990}){
            double d=s==146995?1.85:-12;
            assertTrue(r.bed(d,s)>.2);
            assertFalse(b.tryPlace(s,d));
            // A tube on a dry island should rest on the elevated bed even
            // after the hull is entirely clear of the water plane.
            b.reset(s,0);
            b.x=r.east(d,s);
            b.y=r.north(d,s);
            b.vx=b.vy=0;
            b.z=r.bed(d,s)+.15;
            for(int j=0;j<120;j++)b.step(1./60);
            assertTrue(b.grounded());
            assertEquals(r.bed(d,s)+.17,b.z,.05);
            assertEquals(0,b.vz,.01);
            b.rescue();
            assertEquals(s,b.station,.1);
            assertEquals(0,b.z,1e-8);
            assertTrue(b.minDepth(-1)>.14&&b.minDepth(1)>.14);
        }
    }

    @Test public void inletAndYushutSupplyThePlayableStage(){
        double flux=0;
        for(int j=0;j<3940;j++){
            double h=IletInlet.depth(19.7-abs(.01*(j+.5)-19.7));
            flux+=h*IletInlet.speed(h)*.01;
        }
        assertEquals(62,15.5+flux,.01);
    }
}
