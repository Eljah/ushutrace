package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;

public class LoadPlanTest {
    @Test public void theSeatedLoadChangesAllThreeAxesAndAllCrossTerms(){
        double[] kg={60,82,58,68,79,65};
        Inertia body=new Inertia();
        body.rebuild(kg,true);
        assertEquals(94,LoadPlan.mass(),1e-8);
        assertEquals(622,body.mass,1e-8);
        assertEquals(.02248,body.cx,1e-5);
        assertEquals(-.03031,body.cy,1e-5);
        assertEquals(.70347,body.cz,1e-5);
        assertArrayEquals(new double[]{909.69765,-37.91009,-3.12304,-37.91009,516.20930,.45815,
            -3.12304,.45815,1269.62436},body.i,1e-5);
        for(int r=0;r<3;r++)for(int c=0;c<3;c++){
            double sum=0;
            for(int k=0;k<3;k++)sum+=body.i[3*r+k]*body.inverse[3*k+c];
            assertEquals(r==c?1:0,sum,1e-10);
        }
    }
    @Test public void noDoubleCountingAndAHeavierBoatSitsDeeper(){
        Boat light=new Boat(new River());
        Boat loaded=new Boat(new River(),true);
        assertEquals(light.mass()+94,loaded.mass(),1e-8);
        for(int i=0;i<6;i++){
            LoadPlan.Item bag=LoadPlan.bag(i);
            assertEquals(Boat.seatX(i),bag.x,0);
            assertEquals(Boat.seatY(i),bag.y,.12);
            assertEquals(LoadPlan.PELVIS,bag.z+bag.height*.5,.015);
            loaded.setCrew(i,72,1,1);
        }
        assertEquals(642,loaded.mass(),1e-8);
        assertEquals(1290.529,loaded.inertia(2,2),.001);
        loaded.step(3);light.step(3);
        assertTrue(loaded.z<light.z-.008);
    }
}
