package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class ShoreLaunchTest {
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
    private static byte[] map(String id)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets/"+id+".bin"));
    }
    private Race descent()throws Exception{
        Race r=Race.journey(map("yushut"),map("ilet"),GeoRiver.START,TreeGapTest.inventory(),map("ilet-drift"));
        r.start(crew);
        return r;
    }
    private static double gap(Race r,int side,double y){
        double x=r.boat.worldX(side*Boat.PONTOON_OFFSET,y,.14);
        double n=r.boat.worldY(side*Boat.PONTOON_OFFSET,y,.14);
        Flow f=r.river;
        double s=f.station(x,n,r.station);
        return f.offset(x,n,s)-f.left(s);
    }
    private static double yaw(Race r){
        double a=r.boat.yaw-r.river.direction(r.station);
        return toDegrees(atan2(sin(a),cos(a)));
    }

    @Test public void bothBowsAreOnTheOpenBankAndSternClearsTheDeck()throws Exception{
        Race r=descent();
        assertFalse(r.partial());
        assertEquals(0,r.station,0);
        assertEquals(0,hypot(r.boat.vx,r.boat.vy),0);
        assertEquals(-90,yaw(r),5);
        assertTrue(r.landmarks.clear(r.boat));
        assertEquals(1,Meadows.cover(GeoRiver.START,-1),0);
        assertEquals(0,Meadows.cover(GeoRiver.START,1),0);
        YushutBridge bridge=null;
        for(YushutBridge b:r.landmarks.crossings)if(b.site==YushutBridge.Site.MOCHALISHCHE)bridge=b;
        assertNotNull(bridge);
        double room=-bridge.s-bridge.site.half;
        assertTrue(room>3&&room<6);
        assertFalse(bridge.foreground(r.station));
        assertTrue(bridge.foreground(bridge.s));
        for(int side:new int[]{-1,1}){
            double bow=gap(r,side,2.4);
            assertTrue(bow>=0&&bow<.08);
            assertTrue(gap(r,side,-2.4)>4.7);
            assertTrue(r.river.depth(r.boat.worldX(side*Boat.PONTOON_OFFSET,-2.4,.14),
                    r.boat.worldY(side*Boat.PONTOON_OFFSET,-2.4,.14))>1.5);
        }
    }
    @Test public void campaignAndLocalTripUseTheSameShoreOnlyOnDeparture()throws Exception{
        Race first=Race.course(map("yushut"),TreeGapTest.inventory(),1,null);
        first.depart(crew);
        Race local=new Race(MappedCourseTest.open(GeoRiver.START),TreeGapTest.inventory());
        local.startTrip(crew);
        for(Race r:new Race[]{first,local}){
            assertTrue(r.atPutIn());
            assertEquals(1,RiverView.launchView(r),0);
            assertEquals(-90,yaw(r),5);
            for(int side:new int[]{-1,1}){
                assertTrue(gap(r,side,2.4)<.1);
                assertTrue(gap(r,side,-2.4)>4.7);
            }
            r.station=14;
            assertEquals(0,RiverView.launchView(r),0);
        }
    }

    @Test public void releaseOnlyOnceThenTurnWithPaddles()throws Exception{
        Race r=descent();
        for(int i=0;i<300;i++)r.step(1./60);
        for(int side:new int[]{-1,1})assertTrue(gap(r,side,2.4)>1.8);
        assertEquals(0,r.penalty());
        r.start(crew);
        for(int i=0;i<7*60;i++){
            if(i<3*60){r.command(6,false);r.command(7,true);}
            r.step(1./60);
            assertFalse(r.boat.grounded());
        }
        assertEquals(0,yaw(r),12);
        assertEquals(0,r.penalty());
    }
    @Test public void autopilotLaunchesWithoutDraggingEitherPontoon()throws Exception{
        Race r=descent();
        Pilot p=new Pilot();
        for(int i=0;i<75*60&&r.station<90;i++){
            p.steer(r);
            r.step(1./60);
            assertFalse(r.boat.grounded());
        }
        assertTrue(r.station>=90);
        assertEquals(0,r.penalty());
    }
    @Test public void atlasAndResumeDoNotInheritThePushOrHeading()throws Exception{
        Race r=descent();
        r.startFromAtlas(crew,AtlasLaunch.parse(Integer.toString(GeoRiver.START),"8"));
        assertTrue(r.partial());
        assertEquals(0,r.station,0);
        assertEquals(0,yaw(r),.01);
        assertTrue(gap(r,-1,2.4)>10);
        r.startAt(crew,21);
        assertTrue(r.partial());
        assertEquals(21,r.station,0);
        assertEquals(0,yaw(r),.01);
        r.step(.6);
        assertEquals(0,r.river.offset(r.boat.x,r.boat.y,r.station),.08);
    }
}
