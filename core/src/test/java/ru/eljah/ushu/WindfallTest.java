package ru.eljah.ushu;

import java.util.HashSet;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static org.junit.Assert.*;

/** The same input commands used by players must release the hull, without teleporting it. */
public class WindfallTest {
    private static final class Reach implements Flow {
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 1;}
    }

    private Race approach(double offset){
        Race r=new Race(new Reach());
        TreeGap g=r.gaps[0];
        assertEquals(0,g.port.angle,0);
        r.boat.x=g.left+offset;
        r.station=r.boat.station=r.boat.y=g.s-5;
        return r;
    }

    @Test public void pushingIntoAFixedLogDoesNotPassOrRepeatThePenalty(){
        Race r=approach(-3);
        TreeGap g=r.gaps[0];
        for(int frame=0;frame<900;frame++){
            if(frame>=300)r.command(8,false);
            r.step(1./60);
            assertTrue(r.boat.y<g.s-2.2);
            if(frame==299)assertTrue(r.onWood());
        }
        assertTrue(r.onWood());
        assertEquals(0,r.next);
        assertEquals(10,r.penalty());
        double pinned=r.boat.y;
        // A boot plant, extension and recovery can still be under way
        // when reversing. Allow that cycle, then four seconds of back-paddling.
        for(int i=0;i<324;i++){r.command(8,true);r.step(1./60);}
        assertTrue(r.boat.y<pinned-.7);
        assertFalse(r.onWood());
        assertEquals(0,r.rescues);
        assertEquals(1,r.treeContacts);
    }

    @Test public void oneBowPinsAndTheOtherRotatesThenPaddlersClearTheTip(){
        Race r=approach(.45);
        for(int i=0;i<900;i++){
            if(i==300){
                assertTrue(r.onWood());
                assertTrue(r.boat.yaw<toRadians(-6));
                assertEquals(0,r.next);
            }
            if(i>300){
                if(i<408)r.command(8,true);
                else if(i<540){r.command(7,true);r.command(6,false);}
                else r.command(8,false);
            }
            r.step(1./60);
        }
        assertEquals(1,r.next);
        assertEquals(0,r.hits);
        assertFalse(r.onWood());
        assertEquals(0,r.rescues);
        assertEquals(10,r.penalty());
    }

    @Test public void submergedEndClearsTheKeelButTheSameTrunkNearItsRootBlocks(){
        Flow f=new Reach();
        TreeGap g=new TreeGap(f,21,-1.9,2,0,false,true);
        FallenTree t=g.starboard;
        assertTrue(t.tipZ+t.rad(1)<-.25);
        Boat b=new Boat(f);
        b.y=g.s;
        b.x=t.tipX-.89;
        assertFalse(g.touches(b));
        b.x=t.x(.25)-.89;
        assertTrue(g.touches(b));
    }

    @Test public void surveyIsRepeatableAndProducesBothFreshAndWeatheredTreesAndBranchJams() throws Exception {
        HashSet<Integer> seen=new HashSet<>(),unique=new HashSet<>();
        int n=0,old=0,jams=0,submerged=0;
        for(int start:new int[]{42000,98710,108960,119080,121105,139580}){
            Race r=new Race(MappedCourseTest.open(start),TreeGapTest.inventory());
            for(TreeGap g:r.gaps)for(FallenTree t:new FallenTree[]{g.port,g.starboard}){
                n++;
                FallenTree copy=new FallenTree(r.river,g.s,t.left?g.left:g.right,t.left,g.overhead());
                assertEquals(t.seed,copy.seed);
                assertEquals(t.rootX,copy.rootX,1e-6);
                assertEquals(t.rootY,copy.rootY,1e-6);
                assertEquals(t.tipZ,t.z(1),1e-7);
                unique.add(t.seed);
                seen.add(t.species);seen.add(t.end+10);seen.add(100+(int)abs(t.angle));seen.add(200+(int)t.tilt);
                if(t.old)old++;
                if(t.jam){
                    jams++;
                    assertTrue(abs(sin(r.river.direction(g.s+16)-r.river.direction(g.s-16)))>.30);
                }
                if(t.tipZ+t.rad(1)<-.20)submerged++;
                double a=r.river.direction(g.s);
                double lateral=(t.rootX-t.tipX)*cos(a)-(t.rootY-t.tipY)*sin(a);
                assertEquals(cos(toRadians(t.angle)),abs(lateral/t.length),1e-6);
                if(t.tilt>0){
                    double elevation=atan2(t.tipZ-t.rootZ,t.length);
                    assertEquals(t.tilt,toDegrees(elevation),1e-6);
                    assertTrue(t.tipZ>0);
                }
            }
        }
        assertTrue(unique.size()>.98*n);
        assertTrue(old>.55*n&&old<.86*n);
        for(int k:new int[]{0,1,2,3,4,5,10,11,12,100,130,145,230,245})assertTrue("missing variant "+k,seen.contains(k));
        assertTrue(jams>3&&submerged>3);
        System.out.println("Wood sample "+n+" trees, "+old+" weathered, "+jams+" with branch jams, "+submerged+" deeply submerged tips");
    }
}
