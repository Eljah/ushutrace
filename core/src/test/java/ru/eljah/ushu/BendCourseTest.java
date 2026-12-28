package ru.eljah.ushu;

import org.junit.Test;
import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class BendCourseTest {
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},
        (proxy,method,args)->args[1]));

    @Test public void bendLinksKeepOriginalMapAndApproachFromPort() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        Race race=new Race(river,TreeGapTest.inventory());
        assertEquals(BendCourse.APEX.length,BendCourse.LAUNCH.length);
        for(String invalid:new String[]{null,"","0","6","349","-1"})assertEquals(0,BendCourse.index(invalid));
        for(int i=0;i<BendCourse.LAUNCH.length;i++){
            assertEquals(i,BendCourse.index(Integer.toString(i+1)));
            race.startAtBend(crew,i);
            assertEquals(i!=0,race.partial());
            assertEquals(BendCourse.LAUNCH[i],race.boat.station,0);
            assertEquals(race.station,river.station(race.boat.x,race.boat.y,race.station),1e-6);
            assertEquals(19,race.gaps.length);
            assertEquals(0,race.hits);
            assertEquals(0,race.penalty());
            for(TreeGap gap:race.gaps)assertFalse(gap.touches(race.boat));
            if(i==3){
                assertEquals(84739,river.origin()+race.station,0);
                assertEquals(river.center(349)-3,river.offset(race.boat.x,race.boat.y,349),1e-6);
                assertEquals(8,race.countedGaps());
                assertEquals(345,race.gaps[race.next-1].s,0);
                assertEquals(380,race.gaps[race.next].s,0);
            }
            Pilot pilot=new Pilot();
            double exit=min(600,BendCourse.APEX[i]+30);
            while(race.station<exit&&race.time<75){
                double before=race.station;
                pilot.steer(race);
                race.step(1./60);
                assertTrue(abs(race.station-before)<.1);
            }
            assertTrue("Failed at bend "+(i+1),race.station>=exit);
            assertEquals("Penalty at bend "+(i+1),0,race.penalty());
        }
        race.startAtBend(crew,3);
        assertEquals(349,race.station,0);
        assertEquals(0,race.time,0);
        race.startAtBend(crew,0);
        assertFalse(race.partial());
        assertEquals(19,race.countedGaps());
        assertEquals(0,race.next);
        assertEquals(0,race.boat.station,0);
    }

    @Test public void launchJustUpstreamOfSubmergedWoodAndRetryOnTheSameCourse() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        Race race=new Race(river,TreeGapTest.inventory());
        for(int i=0;i<BendCourse.LAUNCH.length;i++){
            race.startAtBend(crew,i,true);
            double start=race.station;
            assertEquals(BendCourse.logStart(i),start,0);
            if(i==0)assertEquals(241,start,0);
            assertTrue(race.partial());
            TreeGap gap=race.gaps[race.next];
            assertEquals(15,gap.s-start,.01);
            for(TreeGap g:race.gaps)assertFalse(g.touches(race.boat));
            boolean overflow=false;
            for(FallenTree tree:new FallenTree[]{gap.port,gap.starboard}){
                for(int n=1;n<=100;n++){
                    double u=n*.01,x=tree.x(u),y=tree.y(u);
                    double s=river.station(x,y,gap.s),d=river.offset(x,y,s);
                    Boat.Water w=race.wood.at(d,s);
                    if(w.timber&&w.depth>.17&&w.v>river.speed(d,s)+.01)overflow=true;
                }
            }
            assertTrue("No passable overflow near "+start,overflow);
            Pilot pilot=new Pilot();
            while(race.station<gap.s+5&&race.time<40){
                pilot.steer(race);
                race.step(1./60);
            }
            assertTrue("stuck near "+start,race.station>=gap.s+5);
            assertEquals("contact near "+start,0,race.penalty());
            race.startAtBend(crew,i,true);
            assertEquals(start,race.station,0);
            assertEquals(0,race.time,0);
        }
    }

    @Test public void alternatesBetweenShallowBarsAndDeepOuterBanks() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        assertEquals(BendCourse.ORIGIN,river.origin(),0);
        int sign=1;
        for(int s:BendCourse.APEX){
            assertTrue(sign*BendCourse.turn(river,s)>110);
            double inner=BendCourse.depth(river,s,sign>0);
            double outer=BendCourse.depth(river,s,sign<0);
            assertTrue(inner>0&&inner<.60);
            assertTrue(outer>1.9&&outer>3*inner);
            sign=-sign;
        }
        Race r=new Race(river,TreeGapTest.inventory());
        int jams=0;
        for(TreeGap g:r.gaps)if(g.port.jam||g.starboard.jam)jams++;
        assertTrue(jams>=2);
        assertEquals(19,r.gaps.length);
        BendScout.main(new String[]{"--level"});
    }

    @Test public void renderedWaterAndPhysicalBanksAgreeThroughoutTheCourse() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        WaterFootprint water=new WaterFootprint(river,-25,650);
        for(double s=.05;s<600;s+=.1)for(int side:new int[]{-1,1}){
            double bank=side<0?river.left(s):river.right(s);
            double inland=bank+side*.02;
            assertFalse("Water behind bank at "+s,water.covers(river.east(inland,s),river.north(inland,s)));
            for(double clearance:new double[]{.1,1,3,5}){
                double d=bank-side*clearance,x=river.east(d,s),y=river.north(d,s);
                assertTrue(water.covers(x,y));
                // The centre, bow and stern query the same channel from
                // slightly different reference positions, even going astern.
                assertEquals(s,river.station(x,y,s-3),1e-6);
                assertEquals(s,river.station(x,y,s+3),1e-6);
            }
        }
    }

    @Test public void enteringBothHairpinsFromPortKeepsBoatAndCameraOnCourse() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        String wood=TreeGapTest.inventory();
        for(int start:new int[]{352,548})for(int d=-6;d<=0;d++){
            int exit=start==352?401:599;
            Race race=new Race(river,wood);
            Pilot pilot=new Pilot();
            Boat boat=race.boat;
            race.station=boat.station=start;
            boat.x=river.east(0,start);boat.y=river.north(0,start);
            boat.rescue(); // initialise orientation at this section
            boat.x=river.east(d,start);boat.y=river.north(d,start);
            boat.vx=river.vx(boat.x,boat.y);boat.vy=river.vy(boat.x,boat.y);
            while(race.gaps[race.next].s<start)race.next++;
            double turn=0;
            while(race.station<exit&&race.time<60){
                double prev=race.station,heading=RiverView.course(river,prev);
                pilot.steer(race);
                race.step(1./30);
                assertTrue("Station jump at "+prev,abs(race.station-prev)<.2);
                double diff=RiverView.course(river,race.station)-heading;
                double step=toDegrees(atan2(sin(diff),cos(diff)));
                assertTrue("Camera jump at "+prev,abs(step)<1);
                turn+=step;
            }
            assertTrue("Blocked at "+race.station+" from "+d,race.station>=exit);
            assertTrue(start==352?turn< -120:turn>120);
            assertEquals(0,race.penalty());
        }
    }
}
