package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class BendCourseTest {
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
