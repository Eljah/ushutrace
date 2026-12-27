package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class FallenCrownTest {
    private static final class Reach implements Flow {
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1.6;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 1;}
    }

    @Test public void sameOpeningPassesOnHighSideAndCatchesAHeadOnLowSide(){
        Reach f=new Reach();
        Boat b=new Boat(f);
        b.y=10;
        for(boolean left:new boolean[]{true,false}){
            TreeGap g=new TreeGap(f,10,-3.4,3.4,1.72,false,left);
            double sign=left?1:-1;
            assertTrue(g.axisZ(-3*sign)>g.axisZ(3*sign)+.5);
            assertEquals(g.height,g.clearance(0),0);
            assertTrue(min(g.clearance(g.portEnd),g.clearance(g.starboardEnd))>.15);
            b.x=-1.55*sign;
            assertFalse(g.touches(b));
            b.x=1.55*sign;
            assertTrue(g.touches(b));
            assertFalse(new TreeGap(f,10,-3.4,3.4,0,false,left).touches(b));
        }
    }

    @Test public void beaverConeStartsBesideItsStumpAndTheCrownFacesTheWater() throws Exception {
        Flow f=MappedCourseTest.open(84260);
        TreeGap g=new Race(f,TreeGapTest.inventory()).gaps[0];
        FallenTree t=g.port;
        assertTrue(t.gnawedButt()&&t.hasCrown()&&!t.sawCut());
        assertTrue(f.offset(t.stumpX,t.stumpY,t.rootStation)<f.left(t.rootStation));
        assertTrue(hypot(t.stumpX-t.rootX,t.stumpY-t.rootY)<hypot(t.stumpX-t.tipX,t.stumpY-t.tipY));
        assertTrue(t.rootZ>t.radius&&t.tipZ< -t.rad(1));
        assertTrue(t.branches().length>=8);
        // The other end of the opening has a single upward-pointing snag.
        assertTrue(g.starboard.rootZ<0&&g.starboard.tipZ>0&&g.starboard.tilt>0);
        assertEquals(0,g.starboard.branches().length);
    }

    @Test public void liveCrownsRiseFromWaterAndStayInsideTheirOwnHalfOfTheReach() throws Exception {
        int pine=0,deciduous=0,lifted=0;
        for(int start:new int[]{98710,84390}){
            Flow f=MappedCourseTest.open(start);
            Race race=new Race(f,TreeGapTest.inventory());
            FallenTree first=start==98710?race.gaps[0].starboard:race.gaps[0].port;
            assertTrue(first.hasCrown()&&first.branches().length>=14);
            TreeGap g0=race.gaps[0];
            FallenTree cut=new FallenTree(f,g0.s,first.left?g0.left:g0.right,first.left,true,true);
            assertTrue(cut.freshCut&&cut.sawCut()&&!cut.hasCrown());
            assertEquals(0,cut.branches().length);
            for(TreeGap g:race.gaps)for(FallenTree t:new FallenTree[]{g.port,g.starboard}){
                if(t.old||t.tilt>0){assertEquals(0,t.branches().length);continue;}
                if(!t.hasCrown())continue;
                if(t.species<2)pine++;else deciduous++;
                FallenTree twin=new FallenTree(f,g.s,t.left?g.left:g.right,t.left,g.overhead());
                for(FallenTree.Limb l:t.branches()){
                    assertEquals(t.z(l.u),l.z,0);
                    assertEquals(l.dz,twin.branches()[l.id].dz,0);
                    double edge=f.offset(l.x+l.dx,l.y+l.dy,g.s);
                    assertTrue(t.left?edge<g.left:edge>g.right);
                    if(l.z<0&&l.z+l.dz>.18)lifted++;
                }
            }
        }
        assertTrue(pine>0&&deciduous>0&&lifted>10);
    }
}
