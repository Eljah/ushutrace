package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;
import static java.lang.Math.*;

/** An impact is measured relative to the drift of an untouched twin. */
public class HullContactTest {
    private static final double DT=1./120;
    private static final int[] CREW={60,82,58,68,79,65};
    private static final class Pool implements Flow {
        final double current,heading;
        Pool(double speed,double yaw){current=speed;heading=yaw;}
        public double left(double s){return -150;}
        public double right(double s){return 150;}
        public double width(double s){return 300;}
        public double center(double s){return 0;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 2;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return current;}
        public double direction(double s){return heading;}
    }
    private static Boat hull(double x,double y,double heading,double current,boolean loaded){
        Boat b=new Boat(new Pool(current,heading),loaded);
        if(loaded)for(int i=0;i<6;i++)b.setCrew(i,CREW[i],1,1);
        b.reset(y,x);
        b.beginStep(0,null);
        assertEquals(loaded?622:548,b.mass(),1e-8);
        return b;
    }
    private static Boat loaded(double x,double y){return hull(x,y,0,0,true);}

    // Centers of mass lie on the centreline of level, uniformly loaded test boats.
    private static double angular(Boat b){
        return b.verticalMomentum()+b.mass()*(b.x*b.vy-b.y*b.vx);
    }
    private static double energy(Boat b){
        // Initial pose is level and aligned with both world axes. Reconstruct
        // angular velocity from rigid point velocities for this isolated impulse.
        double[] w={b.pointSpeed(0,0,0,0,1)-b.pointSpeed(0,0,1,0,1),
                    b.pointSpeed(0,0,1,1,0)-b.pointSpeed(0,0,0,1,0),-b.yawRate()};
        double e=b.mass()*(b.vx*b.vx+b.vy*b.vy+b.vz*b.vz);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)e+=w[i]*b.inertia(i,j)*w[j];
        return e*.5;
    }
    @Test public void equalFloatsShareAnAxialImpulseWithoutYaw(){
        for(double depth:new double[]{.0005,.015,.030}){
            Boat a=hull(0,0,0,0,false),b=hull(0,Boat.LENGTH-depth,0,0,false);
            a.vy=3.6;
            double initial=energy(a);
            assertTrue(HullContact.solve(a,b,false,false,DT));
            assertEquals(3.6,a.vy+b.vy,1e-10);
            assertEquals(0,a.vx,1e-6);
            assertEquals(0,a.yawRate(),1e-6);
            assertEquals(0,b.yawRate(),1e-6);
            assertTrue(b.vy>1.5&&b.vy<2);
            assertTrue(energy(a)+energy(b)<initial);
        }
    }
    @Test public void correctionIsNotAPropulsiveImpulse(){
        Boat a=loaded(0,0),b=loaded(0,Boat.LENGTH-.015);
        assertTrue(HullContact.solve(a,b,false,false,DT));
        assertTrue(b.y-a.y>Boat.LENGTH-.015);
        assertEquals(0,energy(a)+energy(b),1e-12);
        b=loaded(0,Boat.LENGTH-.005);
        b.vy=1;
        assertTrue(HullContact.solve(a,b,false,false,DT));
        assertEquals(0,a.vy,0);
        assertEquals(1,b.vy,0);
    }
    @Test public void offCentreImpulseConservesMomentumIncludingOrbitalPart(){
        for(boolean swap:new boolean[]{false,true}){
            Boat a=hull(0,0,0,0,false),b=hull(2.39,3.1,0,0,false);
            a.vx=1.7;a.vy=3.6;
            double l=angular(a)+angular(b),initial=energy(a)+energy(b);
            assertTrue(HullContact.solve(swap?b:a,swap?a:b,false,false,DT));
            assertEquals(l,angular(a)+angular(b),1e-8);
            assertEquals(1.7,a.vx+b.vx,1e-10);
            assertEquals(3.6,a.vy+b.vy,1e-10);
            assertTrue(abs(a.yawRate())>.1&&abs(b.yawRate())>.1);
            assertTrue(energy(a)+energy(b)<initial);
        }
    }
    private static double shift(double x,double y,double angle,double approach,double drift,boolean fixed){
        Boat a=hull(0,0,0,drift,true),b=hull(x,y,angle,drift,true);
        Boat ref=hull(x,y,angle,drift,true);
        a.vy+=approach;
        HullContact[] pair={new HullContact()};
        int first=-1;
        for(int t=0;t<360;t++){
            a.beginStep(DT,null);
            if(!fixed){b.beginStep(DT,null);ref.beginStep(DT,null);}
            if(pair[0].prepare(a,b,false,fixed)){
                if(first<0)first=t;
                double u=a.vx+b.vx,v=a.vy+b.vy;
                HullContact.solveAll(pair,1,DT);
                if(!fixed){
                    assertEquals(u,a.vx+b.vx,1e-9);
                    assertEquals(v,a.vy+b.vy,1e-9);
                }
            }
            a.endStep(DT);
            if(!fixed){b.endStep(DT);ref.endStep(DT);}
            if(first>=0&&t==first+119)break;
        }
        return first<0?-1:hypot(b.x-ref.x,b.y-ref.y);
    }
    @Test public void noseCannotPassThroughDeckAtAnyOffset(){
        for(int cm=-239;cm<=239;cm++){
            double shift=shift(cm*.01,5.8,0,3.6,0,false);
            assertTrue("missed at "+cm+" cm",shift>=0);
            if(abs(cm)<=178)assertTrue("no transfer at "+cm+" cm",shift>1);
        }
        for(int cm=241;cm<=245;cm++)for(int side:new int[]{-1,1})
            assertEquals(-1,shift(side*cm*.01,5.8,0,3.6,0,false),0);
    }
    @Test public void fasterHitMovesTargetFurtherAndCommonDriftCancels(){
        double gentle=shift(.89,5.8,0,1.5,0,false);
        double hard=shift(.89,5.8,0,3.6,0,false);
        assertEquals(.607,gentle,.02);
        assertEquals(1.414,hard,.02);
        assertEquals(hard,shift(.89,5.8,0,3.6,1.2,false),1e-7);
        assertEquals(1.001,shift(0,4.6,PI/2,3.6,0,false),.02);
        assertEquals(0,shift(0,5.8,0,3.6,0,true),0);
    }
    @Test public void chainTransmitsMomentumRegardlessOfPairOrder(){
        for(boolean reverse:new boolean[]{false,true}){
            Boat a=loaded(0,0),b=loaded(0,4.7995),c=loaded(0,9.599);
            a.vy=3.6;
            double initial=energy(a);
            HullContact[] pairs={new HullContact(),new HullContact()};
            assertTrue(pairs[reverse?1:0].prepare(a,b,false,false));
            assertTrue(pairs[reverse?0:1].prepare(b,c,false,false));
            HullContact.solveAll(pairs,2,DT);
            assertEquals(3.6,a.vy+b.vy+c.vy,1e-9);
            assertEquals(0,a.vx+b.vx+c.vx,1e-9);
            assertEquals(1.133,b.vy,.002);
            assertEquals(1.133,c.vy,.002);
            assertTrue(energy(a)+energy(b)+energy(c)<initial);
        }
    }
}
