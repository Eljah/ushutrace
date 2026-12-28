package ru.eljah.ushu.sim;

import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class RudderTest {
    private static final class Pool implements Flow {
        public double depth(double x,double y){return 2;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 0;}
        public double left(double s){return -12;}
        public double right(double s){return 12;}
        public double center(double s){return 0;}
        public double width(double s){return 24;}
        public double distance(double s){return s;}
    }

    // Move just the paddles to mid-stroke, then sample the first instant
    // with the hull level and stationary. No ambient horizontal forces.
    @Test public void equalForceActsAtTheBladeAboutTheLoadedCentreOfMass(){
        double[] kg={60,82,58,68,79,65};
        Inertia body=new Inertia();
        body.rebuild(kg,true);
        double[] transverse=new double[3],forward=new double[3];
        for(int row=0;row<3;row++)for(boolean lateral:new boolean[]{false,true}){
            int seat=2*row+1;
            Boat b=new Boat(new Pool(),true);
            for(int i=0;i<6;i++)b.setCrew(i,kg[i],1,1);
            assertTrue(b.stroke(seat,new double[]{.58,lateral?.88:.58},new double[]{0,lateral?0:-.3},2,.6));
            b.rehearse(.4);
            double dt=1e-6;
            double armX=b.bladeX(seat)-body.cx,armY=b.bladeY(seat)-body.cy;
            b.step(dt);
            double fx=b.mass()*b.vx/dt,fy=b.mass()*b.vy/dt;
            assertEquals(6.46552,hypot(fx,fy),.00001);
            double moment=b.verticalMomentum()/dt;
            assertEquals(armX*fy-armY*fx,moment,1e-9);
            (lateral?transverse:forward)[row]=moment;
        }
        assertArrayEquals(new double[]{8.92443,.19598,-8.53247},transverse,.00001);
        assertArrayEquals(new double[]{9.35895,9.35895,9.35895},forward,.00001);
    }

    private static Boat spinner(boolean reverse,double ahead){
        Boat b=new Boat(new Pool(),true);
        for(int i=0;i<6;i++)assertTrue(b.stroke(i,(i%2==0)==reverse));
        b.step(.90);
        assertEquals(15.15,abs(toDegrees(b.yawRate())),.01);
        b.vx+=ahead*sin(b.yaw);
        b.vy+=ahead*cos(b.yaw);
        return b;
    }

    @Test public void eitherSternRudderDampsBothTurnsEvenWithoutHeadway(){
        for(boolean reverse:new boolean[]{false,true})for(double speed:new double[]{0,1.5}){
            Boat coast=spinner(reverse,speed);
            coast.step(2);
            double reference=abs(toDegrees(coast.yawRate()));
            assertEquals(speed==0?5.19:3.40,reference,.01);
            for(int i=4;i<6;i++){
                Boat b=spinner(reverse,speed);
                b.rudder(i,true);
                b.step(2);
                double rate=abs(toDegrees(b.yawRate()));
                assertEquals(speed==0?4.34:1.23,rate,speed==0?.02:.11);
                assertEquals(signum(coast.yawRate()),signum(b.yawRate()),0);
                assertTrue(abs(b.verticalMomentum())<abs(coast.verticalMomentum()));
                assertTrue(abs(b.yaw)<abs(coast.yaw));
            }
        }
    }

    @Test public void straightSlipLeavesAWakeWithoutYawOrFullFaceBraking(){
        for(int i=4;i<6;i++)for(double speed:new double[]{-1.5,0,1.5}){
            Boat free=new Boat(new Pool()),steered=new Boat(new Pool());
            free.vy=steered.vy=speed;
            steered.rudder(i,true);
            free.step(1);
            steered.step(1);
            assertEquals(free.vy,steered.vy,1e-10);
            assertEquals(0,steered.yawRate(),1e-10);
            Boat.BladeFlow f=steered.bladeFlow(i);
            assertTrue(f.wet>.85);
            assertEquals(1,f.nx,1e-10);
            assertEquals(0,f.ny,1e-10);
            assertEquals(0,f.slipX,1e-10);
            if(speed==0)assertEquals(0,f.slipY,1e-10);
            else assertEquals(-signum(speed),signum(f.slipY),0);
            assertEquals(1.28,abs(steered.bladeX(i)),1e-10);
            assertEquals(-2.76,steered.bladeY(i),1e-10);
        }
    }

    @Test public void surfaceAndTurningMotionAreSharedByWakeAndWaterLoad(){
        Boat b=spinner(false,1.2);
        b.rudder(4,true);
        b.step(.8);
        b.surface((x,y,s,w)->{w.u=-.12;w.v=.76;w.depth=.08;});
        Boat.BladeFlow f=b.bladeFlow(4);
        assertEquals(-.12,f.u,0);
        assertEquals(.76,f.v,0);
        assertTrue(f.wet>0&&f.wet<=.08/.22+1e-8);
        assertEquals(cos(b.yaw),f.nx,1e-10);
        assertEquals(-sin(b.yaw),f.ny,1e-10);
        double dt=1e-7,x=f.x,y=f.y,u=f.u-f.slipX,v=f.v-f.slipY;
        assertTrue(hypot(u-b.vx,v-b.vy)>.1);
        b.step(dt);
        f=b.bladeFlow(4);
        assertEquals(u,(f.x-x)/dt,1e-5);
        assertEquals(v,(f.y-y)/dt,1e-5);
        b.surface((a,d,s,w)->w.depth=0);
        assertEquals(0,b.bladeFlow(4).wet,0);
    }

    @Test public void onlySternBladesCanSteerAndTheTransferIsInAir(){
        Boat b=new Boat(new Pool());
        for(int i=0;i<4;i++){
            b.rudder(i,true);
            assertFalse(b.busy(i));
        }
        b.plant(4,true);
        b.step(.25);
        for(boolean rudder:new boolean[]{true,false,true}){
            if(rudder)b.rudder(4,true);else b.plant(4,true);
            boolean turned=false;
            for(int i=0;i<100;i++){
                b.step(.01);
                if(b.rudderTurn(4)>0&&b.rudderTurn(4)<1){
                    assertEquals(0,b.bladeFlow(4).wet,0);
                    turned=true;
                }
            }
            assertTrue(turned);
            assertEquals(rudder,b.rudder(4));
            assertEquals(rudder?1:0,b.rudderTurn(4),0);
            assertTrue(b.bladeFlow(4).wet>.8);
        }
        assertTrue(b.stroke(4,false));
        assertFalse(b.rudder(4));
        b.step(1.5);
        assertFalse(b.busy(4));
        assertEquals(0,b.rudderTurn(4),0);
        b.rudder(5,true);
        b.reset();
        assertFalse(b.busy(5));
    }
}
