package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;

import static org.junit.Assert.*;

public class BladeTrailTest {
    private static final Flow CHANNEL=new Flow(){
        public double left(double s){return -10;}
        public double right(double s){return 10;}
        public double center(double s){return 0;}
        public double width(double s){return 20;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return Math.abs(x)<10?2:0;}
        public double vx(double x,double y){return .4;}
        public double vy(double x,double y){return 1;}
    };
    private static Boat.BladeFlow held(double vx,double vy){
        Boat.BladeFlow f=new Boat.BladeFlow();
        f.u=.4;f.v=1;f.slipX=f.u-vx;f.slipY=f.v-vy;f.wet=1;f.ny=1;
        return f;
    }
    @Test public void oldWaterMovesWithCurrentOnBothSidesOfDriftSpeed(){
        for(double forward:new double[]{-1,0,1,2})for(int fps:new int[]{12,30,60,120}){
            BladeTrail path=new BladeTrail();
            Boat.BladeFlow f=held(.4,forward);
            for(int i=0;i<=fps;i++){
                double t=i/(double)fps;
                path.advance(t,f,.4*t,10+forward*t,CHANNEL,null,10);
            }
            if(forward==1){
                assertEquals(0,path.count);assertEquals(0,path.tip.energy,0);continue;
            }
            assertTrue(path.count>18);
            for(int i=0;i<path.count;i++){
                BladeTrail.Mark m=path.previous(i);
                assertEquals(.4,m.x,1e-9);
                assertEquals((1-forward)*m.age,m.y-path.tip.y,1e-9);
                assertEquals(Math.signum(1-forward),m.dy,1e-9);
            }
            BladeTrail.Mark m=path.previous(2);
            double y=m.y;
            path.advance(1,null,0,0,CHANNEL,null,10);
            assertEquals(y,m.y,0);
            path.advance(1.1,null,0,0,CHANNEL,null,10);
            assertEquals(y+.10,m.y,1e-9);
            assertEquals(0,path.tip.energy,0);
            for(int i=2;i<=11;i++)path.advance(1+.1*i,null,0,0,CHANNEL,null,10);
            assertEquals(0,path.count);
        }
    }
    @Test public void runningEdgeOnCutsFinerAndReversingOrRestartingBreaksTheTrail(){
        BladeTrail path=new BladeTrail();
        Boat.BladeFlow f=held(.4,2);
        path.advance(0,f,0,0,CHANNEL,null,0);
        double broad=path.tip.width,energy=path.tip.energy;
        f.nx=1;f.ny=0;
        path.advance(.1,f,.04,.2,CHANNEL,null,0);
        assertTrue(path.tip.width<broad);
        assertTrue(path.tip.energy<energy&&path.tip.energy>0);
        int pass=path.tip.run;
        f.slipY=1;
        path.advance(.2,f,.08,.2,CHANNEL,null,0);
        assertNotEquals(pass,path.tip.run);
        path.advance(0,f,0,0,CHANNEL,null,0);
        assertEquals(0,path.count);
        f.wet=0;
        path.advance(.1,f,0,0,CHANNEL,null,0);
        assertEquals(0,path.tip.energy,0);
    }
}
