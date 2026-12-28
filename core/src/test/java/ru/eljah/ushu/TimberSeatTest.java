package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class TimberSeatTest {
    private static class Pool implements Flow {
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1.6;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 1;}
    }

    @Test public void freeWoodDisplacesItsWeightAlongItsWholeTaper(){
        assertEquals(.2,TimberSeat.draft(.2,.5),1e-5);
        assertEquals(0,TimberSeat.draft(.2,0),0);
        assertEquals(.4,TimberSeat.draft(.2,1),0);
        FallenTree log=FallenTree.drift(new Pool(),71234,10,-2,10,4,10,.17,false);
        assertTrue(log.old&&!log.roots&&log.drift);
        for(int j=0;j<=10;j++){
            double u=j*.1;
            assertEquals(FallenTree.density(log.seed),TimberSeat.submerged(log.z(u)/log.rad(u)),2e-5);
        }
    }

    @Test public void shallowRidgeUnderTheMiddleTiltsBothAnchoredAndDriftingWood(){
        Flow deep=new Pool(),shoal=new Pool(){
            public double depth(double x,double y){return min(1.6,.055+max(0,abs(x-5.1)-.31)*.8);}
        };
        FallenTree sunk=new FallenTree(deep,21,2,false,false);
        FallenTree lifted=new FallenTree(shoal,21,2,false,false);
        assertTrue(lifted.tipZ>sunk.tipZ+.3);
        assertEquals(sunk.rootX,lifted.rootX,0);
        assertEquals(sunk.tipY,lifted.tipY,0);
        FallenTree drift=FallenTree.drift(shoal,70218,21,2,21,7,21,.16,true);
        assertEquals(2,drift.end);
        assertTrue(drift.z(.64)>0);
        for(FallenTree t:new FallenTree[]{lifted,drift}){
            double clearance=Double.MAX_VALUE;
            for(int j=0;j<=100;j++){
                double u=.01*j,h=shoal.depth(t.x(u),t.y(u));
                clearance=min(clearance,h+t.z(u)-t.rad(u));
            }
            assertEquals(0,clearance,.003);
        }
    }

    @Test public void slopingSawCutsRunInAStraightLineIntoTheBed()throws Exception{
        GeoRiver river=MappedCourseTest.open(86075);
        TreeGap gap=TreeGap.layout(river,TreeGapTest.inventory())[0];
        for(FallenTree t:new FallenTree[]{gap.port,gap.starboard}){
            assertEquals(2,t.end);
            assertEquals(t.left?30:45,t.tilt,0);
            assertTrue(t.rootZ<0&&t.tipZ>0);
            double h=TimberSeat.depth(river,t.rootX,t.rootY,t.rootStation);
            assertEquals(-h,t.rootZ-t.radius,.001);
            for(int i=0;i<=20;i++){
                double u=i*.05;
                assertEquals(t.rootZ+u*t.length*tan(toRadians(t.tilt)),t.z(u),1e-6);
            }
        }
        FallenTree cut=new FallenTree(river,gap.s,gap.left,true,false,true);
        assertEquals(2,cut.end);
        assertEquals(0,cut.tilt,0);
        assertTrue(cut.length>gap.port.length);
    }

    @Test public void stumpOfGnawedTreeLiesOnTheDryBankBesideItsButt()throws Exception{
        GeoRiver river=MappedCourseTest.open(84260);
        FallenTree beaver=TreeGap.layout(river,TreeGapTest.inventory())[0].port;
        assertEquals(1,beaver.end);
        assertTrue(beaver.species>=2&&!beaver.roots);
        assertTrue(beaver.stumpZ>0);
        assertFalse(new WaterFootprint(river,-36,660).covers(beaver.stumpX,beaver.stumpY));
        assertTrue(hypot(beaver.stumpX-beaver.rootX,beaver.stumpY-beaver.rootY)<3);
    }

    @Test public void stumpOnOverlappingBendFindsDryGroundAlongItsBank()throws Exception{
        // Neighbouring arms overlap here even with locally unfolded banks.
        for(int start:new int[]{73585,73620}){
            GeoRiver river=MappedCourseTest.open(start);
            WaterFootprint water=new WaterFootprint(river,-36,660);
            int corrected=0;
            for(TreeGap g:TreeGap.layout(river,null)){
                for(FallenTree t:new FallenTree[]{g.port,g.starboard}){
                    if(t.end!=1||!water.covers(t.stumpX,t.stumpY))continue;
                    double[] p=FallenArt.dryLedge(river,water,t);
                    assertNotNull(p);
                    assertFalse(water.covers(p[0],p[1]));
                    assertTrue(p[2]>0);
                    assertTrue(hypot(p[0]-t.rootX,p[1]-t.rootY)<5);
                    corrected++;
                }
            }
            assertEquals(1,corrected);
        }
    }
}
