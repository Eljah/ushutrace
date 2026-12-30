package ru.eljah.ushu.sim;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;
import static java.lang.Math.*;

public class ContinuousGeoRiverTest {
    private static byte[] atlas() throws Exception {
        return Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
    }

    @Test public void contiguousWindowsShareBothBanksAndHeading()throws Exception{
        byte[] map=atlas();
        ByteBuffer chart=ByteBuffer.wrap(map).order(ByteOrder.LITTLE_ENDIAN);
        GeoRiver longRun=GeoRiver.journey(map,0);
        assertEquals(4080,longRun.origin(),0);
        int start=(int)longRun.origin();
        for(int a=start;a<=139600;a+=600){
            GeoRiver run=new GeoRiver(map,a);
            assertEquals(a,run.origin(),0);
            // Each local origin is the *raw* EN of its launch, before smoothing.
            int base=20+130*(a/5),first=20+130*(start/5);
            double dx=(double)chart.getFloat(base)-chart.getFloat(first);
            double dy=(double)chart.getFloat(base+4)-chart.getFloat(first+4);
            for(int s=-25;s<=650;s+=5){
                double global=a-start+s;
                assertEquals(longRun.direction(global),run.direction(s),1e-10);
                for(double d:new double[]{run.left(s),0,run.right(s)}){
                    assertEquals(longRun.east(d,global),run.east(d,s)+dx,1e-7);
                    assertEquals(longRun.north(d,global),run.north(d,s)+dy,1e-7);
                }
            }
        }
    }

    @Test public void aSingleFrameWorksThroughBendsAndPastTheShortLastInterval()throws Exception{
        GeoRiver r=GeoRiver.journey(atlas(),GeoRiver.START);
        assertEquals(41557.818,r.remaining(),1e-8);
        for(double s=-r.origin();s<=r.remaining()+5;s+=.5){
            inverse(r,s,r.left(s)+.005);
            inverse(r,s,r.right(s)-.005);
        }
        double end=r.remaining();
        inverse(r,end,0);
        double a=end-2.818;
        double length=hypot(r.east(0,end)-r.east(0,a),r.north(0,end)-r.north(0,a));
        assertEquals(2.818,length,.01);
        Boat boat=new Boat(r,true);
        boat.reset(end-2,0);
        boat.rescue();
        assertEquals(end-2,boat.station,1e-6);
        for(int i=0;i<600&&boat.station<end;i++){
            double prev=boat.station;
            boat.step(1./60);
            assertTrue(abs(boat.station-prev)<.1);
        }
        assertTrue(boat.station>=end);
    }
    private void inverse(GeoRiver r,double s,double d){
        double x=r.east(d,s),y=r.north(d,s);
        assertEquals(s,r.station(x,y,s-3),1e-6);
        assertEquals(s,r.station(x,y,s+3),1e-6);
        assertEquals(d,r.offset(x,y,s),1e-6);
    }

    @Test public void floodplainAndRecessionFollowTheRiverNotTheLaunch()throws Exception{
        byte[] map=atlas();
        GeoRiver r=GeoRiver.journey(map,GeoRiver.START),down=GeoRiver.journey(map,125000);
        GeoRiver training=new GeoRiver(map,99970);
        double s=99970-r.origin();
        assertEquals(0,training.stageRise(0),0);
        assertEquals(0,training.floodplain(-1,0),0);
        assertEquals(36,r.floodplain(-1,s),.001);
        assertEquals(22,r.floodplain(1,s),.001);
        assertEquals(training.width(0)+58,r.width(s),.001);
        for(int side:new int[]{-1,1}){
            double edge=side<0?r.left(s):r.right(s),d=edge-side*r.floodplain(side,s)*.5;
            assertEquals(0,r.waterDepth(edge,s),1e-8);
            assertEquals(.5*r.stageRise(s),r.waterDepth(d,s),1e-8);
            assertTrue(r.speed(d,s)>.025&&r.speed(d,s)<r.speed(0,s)*.1);
            assertEquals(0,r.speed(edge,s),1e-8);
            assertEquals(0,r.floodplain(side,s+GeoRiver.FOREST_RADIUS),1e-8);
            double oldEdge=edge-side*r.floodplain(side,s);
            assertEquals(r.stageRise(s),r.waterDepth(oldEdge,s),1e-7);
            for(int j=0;j<17;j++){
                double x=r.stripCenter(j,s);
                assertEquals(training.stripCenter(j,0),x,1e-8);
                assertEquals(training.speed(x,0),r.speed(x,s),1e-7);
            }
            r.locate(s);
            assertEquals(r.waterDepth(d,s),r.depth(r.east(d,s),r.north(d,s)),1e-7);
        }
        double peak=r.stageRise(0),low=r.stageRise(r.remaining());
        assertEquals(1,r.journeyDay(0));
        assertEquals(2,r.journeyDay(r.remaining()*.5));
        assertEquals(3,r.journeyDay(r.remaining()*.5+8400));
        assertEquals(.7,(1.462+low)/(1.462+peak),1e-9);
        assertEquals(peak,r.stageRise(r.remaining()*.5),1e-12);
        assertEquals(low,r.stageRise(r.remaining()*.5+8400),1e-12);
        double last=peak;
        int dry=0;
        for(int i=GeoRiver.START;i<=140250;i+=5){
            double a=i-r.origin(),b=i-down.origin();
            assertEquals(r.stageRise(a),down.stageRise(b),1e-10);
            assertTrue(r.stageRise(a)<=last);
            last=r.stageRise(a);
            double deep=0;
            for(int j=0;j<17;j++){
                double d=r.stripCenter(j,a),depth=r.waterDepth(d,a);
                deep=max(deep,depth);
                assertEquals(depth,down.waterDepth(d,b),1e-9);
                if(depth==0){
                    if(i>=119485)dry++;
                    assertEquals(0,r.speed(d,a),0);
                    assertEquals(0,r.drift(d,a),0);
                }
            }
            assertTrue(deep>.70);
        }
        assertEquals(43,dry);
        assertTrue(r.exposedWidth(1,138460-r.origin())>1.5);
        assertTrue(r.exposedWidth(-1,138945-r.origin())>1.2);
        // A successful static launch does not prove a dynamic trajectory.
        Boat boat=new Boat(r,true);
        for(int j=0;j<=r.remaining();j++){
            boat.reset(j,0);
            assertEquals(0,boat.z,1e-8);
        }
    }
}
