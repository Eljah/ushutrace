package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;

public class BoatWorkTest {
    private static final double DT=1./120;
    private static final Flow POOL=new Flow(){
        public double left(double s){return -5;}
        public double right(double s){return 5;}
        public double width(double s){return 10;}
        public double center(double s){return 0;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return x>4.3?.24:2;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 0;}
    };

    // A fully immersed straight drive at 4 m/s, with enough grip to reach
    // the 335 N strength cap. Previewing the motion alone is free.
    private static Boat driving(boolean reverse){
        Boat b=new Boat(POOL);
        b.setCrew(2,72,1,10);
        double[] path=reverse?new double[]{-.78,.82}:new double[]{.82,-.78};
        assertTrue(b.stroke(2,new double[]{.58,.58},path,2,.4));
        b.rehearse(.24);
        assertEquals(0,b.takeWork(2),0);
        return b;
    }

    @Test public void capsAppliedForceAndTorqueWithinTheLastPaidSubstep(){
        for(boolean reverse:new boolean[]{false,true}){
            Boat full=driving(reverse),half=driving(reverse),empty=driving(reverse);
            double cost=335*4*DT;
            half.workLimit(2,cost/2);
            empty.workLimit(2,0);
            full.step(DT);
            half.step(DT);
            empty.step(DT);
            assertEquals(cost,full.takeWork(2),1e-10);
            assertEquals(cost/2,half.takeWork(2),0);
            assertEquals(0,empty.takeWork(2),0);
            assertEquals((reverse?-335:335)*DT,full.vy*full.mass(),1e-10);
            assertEquals(full.vy/2,half.vy,1e-12);
            assertEquals(full.verticalMomentum()/2,half.verticalMomentum(),1e-12);
            assertEquals(0,empty.vy,0);
            assertEquals(0,empty.verticalMomentum(),0);
        }
    }

    @Test public void workIsPerSeatAndReadingDoesNotRefillTheAllowance(){
        Boat b=driving(false);
        b.workLimit(2,13);
        assertTrue(b.stroke(3,false));
        b.step(2*DT);
        assertEquals(13,b.takeWork(2),1e-12);
        assertEquals(0,b.takeWork(2),0);
        b.step(.03);
        assertEquals(0,b.takeWork(2),0);
        assertTrue(b.takeWork(3)>0);
        b.workLimit(2,1);
        b.step(DT);
        b.workLimit(2,2);
        b.step(DT);
        assertEquals(3,b.takeWork(2),0);
        b.step(.04);
        b.reset();
        assertEquals(0,b.takeWork(3),0);
        b.stroke(2,false);
        b.step(.5);
        assertTrue(b.takeWork(2)>13);
    }

    @Test public void waterDrivingTheBladeDoesNotConsumeOrReplenishWork(){
        Boat b=driving(false);
        b.workLimit(2,2);
        b.vy=5;
        b.step(DT);
        assertEquals(0,b.takeWork(2),0);
        b.vy=0;
        b.step(DT);
        assertEquals(2,b.takeWork(2),0);
    }

    @Test public void plantedBladeAndRudderCostOnlyTheirLoadedImpulse(){
        for(boolean rudder:new boolean[]{false,true}){
            Boat free=new Boat(POOL),held=new Boat(POOL);
            if(rudder)held.rudder(5,true);
            else held.plant(5,true);
            held.rehearse(1);
            held.step(DT);
            free.step(DT);
            assertEquals(0,held.takeWork(5),0);
            if(rudder)free.vx=held.vx=2;
            else free.vy=held.vy=2;
            held.workLimit(5,.05);
            held.step(DT);
            free.step(DT);
            assertEquals(.05,held.takeWork(5),0);
            double braking=rudder?free.vx-held.vx:free.vy-held.vy;
            assertEquals(.05/.08,braking*held.mass(),1e-9);
        }
    }

    @Test public void fixedSupportAndLegsShareTheSeatAllowance(){
        Boat b=new Boat(POOL);
        b.reset(100,3.4);
        b.vy=.38;
        b.plant(3,true);
        b.workLimit(3,.2);
        b.step(.5);
        assertTrue(b.grip(3).holding());
        assertEquals(.2,b.takeWork(3),1e-12);
        assertEquals(0,b.kick(3,b.x,b.y,b.z,0,1,100),0);
        b.workLimit(3,1);
        assertEquals(5,b.kick(3,b.x,b.y,b.z,0,1,100),1e-12);
        assertEquals(1,b.takeWork(3),0);
        b.workLimit(3,100);
        b.vy=2;
        assertEquals(0,b.kick(3,b.x,b.y,b.z,0,1,100),0);
        assertEquals(0,b.takeWork(3),0);
    }

    @Test public void castOffIsPaidByTheBowPair(){
        Boat b=new Boat(POOL);
        assertTrue(b.moorLeft());
        b.workLimit(0,1);
        b.step(.5);
        assertEquals(1,b.takeWork(0),1e-12);
        assertEquals(.20*340*.48,b.takeWork(1),1e-10);
        for(int i=2;i<6;i++)assertEquals(0,b.takeWork(i),0);
    }

    @Test public void unrestrictedStrokesKeepTheOriginalPowerAndSpeed(){
        // Same ordinary-stroke trial as tools/PaddleWorkStudy.java.
        Boat b=new Boat(POOL,true);
        for(int i=0;i<6;i++)b.setCrew(i,69,1,1);
        b.reset();
        double origin=0;
        for(int tick=0;tick<16*60;tick++){
            if(tick==8*60){
                origin=b.y;
                for(int i=0;i<6;i++)b.takeWork(i);
            }
            if(tick%6==0)for(int i=0;i<6;i++)b.stroke(i,false);
            b.step(1./60);
        }
        double total=0;
        for(int i=0;i<6;i++)total+=b.takeWork(i);
        assertEquals(1.352,(b.y-origin)/8,.001);
        assertEquals(70.7,total/48,.1);
    }
}
