package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.FootPush;

import static java.lang.Math.*;
import static org.junit.Assert.*;

/** A real lower-hull collision with a short drift log in a transverse current. */
public class FootPushTest {
    private static final class Snag implements Flow,Boat.Obstacles {
        final int side;
        final FallenTree tree;
        final Boat boat;
        Snag(int seat){
            side=(seat&1)==0?-1:1;
            double x=side*1.50,y=10+Boat.seatY(seat);
            tree=FallenTree.drift(this,3,y,x,y-.30,x,y+.30,.22,true);
            boat=new Boat(this);
            boat.station=boat.y=10;
            boat.step(1.60,this);
        }
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1;}
        public double vx(double x,double y){return side*.28;}
        public double vy(double x,double y){return 0;}
        public void resolve(Boat b,double dt){tree.contact(b,side,dt);}
    }

    @Test public void onlyAnAdjacentSeatSubstitutesAPushForTheNextStroke(){
        for(int i=0;i<6;i++){
            Snag s=new Snag(i);
            Boat b=s.boat;
            for(int j=0;j<6;j++){
                assertEquals(i==j,b.push(j).touching());
                assertTrue(b.stroke(j,false));
                assertEquals(i==j,b.push(j).active());
                assertEquals(i!=j,b.stroking(j));
                assertTrue(b.busy(j));
            }
            assertFalse(b.stroke(i,true));
            b.plant(i,true);
            assertFalse(b.planted(i));
            b.rescue();
            assertFalse(b.busy(i));
            assertFalse(b.push(i).touching());
            assertTrue(b.stroke(i,true));
            assertTrue(b.stroking(i));
        }
    }

    @Test public void gestureSteersTheKickButCannotPullTheBoatTowardsTheLog(){
        for(int i=2;i<4;i++)for(int direction:new int[]{-1,1}){
            Snag s=new Snag(i);
            Boat b=s.boat;
            b.plant(i,true);
            b.step(.26,s);
            assertTrue(b.planted(i));
            assertTrue(b.stroke(i,new double[]{.5,.5},new double[]{direction*.8,-direction*.8},2,.53));
            assertFalse(b.planted(i));
            b.step(.48,s);
            assertEquals(0,b.push(i).impulse(),0);
            b.step(.38,s);
            assertTrue(b.push(i).impulse()>140);
            assertTrue(b.vx*s.side<-.09);
            assertTrue(b.vy*direction>.04);
            assertTrue(b.yawRate()*direction*s.side<-.01);
            b.step(.6,s);
            assertFalse(b.busy(i));
        }
    }

    @Test public void driftingFreeBeforePlantGivesNoImpulse(){
        Snag s=new Snag(0);
        Boat b=s.boat;
        assertTrue(b.stroke(0,false));
        b.step(.12,s);
        b.vx=1.2;
        b.step(.8,s);
        assertFalse(b.push(0).touching());
        assertEquals(0,b.push(0).impulse(),0);
    }

    @Test public void aKickCanInterruptTheRudderButCannotBeInterruptedByIt(){
        for(int seat=4;seat<6;seat++){
            Snag s=new Snag(seat);
            Boat b=s.boat;
            b.rudder(seat,true);
            b.step(.7,s);
            assertTrue(b.rudder(seat));
            assertTrue(b.stroke(seat,false));
            assertTrue(b.push(seat).active());
            b.rudder(seat,true);
            assertFalse(b.rudder(seat));
            assertEquals(0,b.bladeFlow(seat).wet,0);
        }
    }

    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }

    @Test public void liftingABracedBladeAndTurningDoesNotFlipEitherElbow(){
        for(int seat=0;seat<6;seat++){
            Snag s=new Snag(seat);
            Boat b=s.boat;
            RowPose pose=new RowPose();
            RowPose.Point inner=new RowPose.Point(),outer=new RowPose.Point();
            b.plant(seat,true);
            b.step(.3,s);
            assertTrue(b.stroke(seat,true));
            for(int k=0;k<=85;k++){
                pose.update(b,seat,seat,k/60.);
                if(k>0){
                    assertTrue(distance(inner,pose.in.elbow)<.18);
                    assertTrue(distance(outer,pose.out.elbow)<.18);
                }
                inner.set(pose.in.elbow.x,pose.in.elbow.y,pose.in.elbow.z);
                outer.set(pose.out.elbow.x,pose.out.elbow.y,pose.out.elbow.z);
                b.step(1./60,s);
            }
        }
    }

    @Test public void solesLockToTheBarkWhileTheHipsAndBoatMoveAway(){
        Snag s=new Snag(3);
        Boat b=s.boat;
        FootPush p=b.push(3);
        RowPose pose=new RowPose();
        LegPose leg=new LegPose();
        double x=0,y=0,z=0,initialLength=0;
        assertTrue(b.stroke(3,false));
        for(int k=0;k<=170;k++){
            double time=k/120.;
            pose.update(b,3,3,time);
            double ax=0,ay=0,az=0;
            for(int sign=-1;sign<=1;sign+=2){
                leg.solve(3,sign,time);
                leg.push(b,pose,3,sign);
                assertEquals(LegPose.THIGH,distance(leg.hip,leg.knee),1e-8);
                assertEquals(LegPose.SHIN,distance(leg.knee,leg.ankle),1e-8);
                ax+=.5*(leg.ankle.x+p.soleOffset()*sin(leg.toeYaw));
                ay+=.5*(leg.ankle.y+p.soleOffset()*cos(leg.toeYaw));
                az+=.5*(leg.ankle.z-LegPose.SOLE);
            }
            if(k>=60&&k<=100){
                assertEquals(p.bearing(),pose.twist,1e-6);
                assertEquals(p.bearing(),pose.look,1e-6);
                assertTrue(pose.look>1.3);
                assertEquals(-1,pose.axis.y,1e-6);
                assertTrue(distance(pose.blade,pose.in.hand)<RowPose.TOP-.25);
                if(k==60){
                    x=b.worldX(ax,ay,az);y=b.worldY(ax,ay,az);z=b.worldZ(ax,ay,az);
                    initialLength=distance(leg.hip,leg.ankle);
                }
                assertEquals(x,b.worldX(ax,ay,az),.001);
                assertEquals(y,b.worldY(ax,ay,az),.001);
                assertEquals(z,b.worldZ(ax,ay,az),.001);
                if(k==100)assertTrue(distance(leg.hip,leg.ankle)>initialLength+.02);
            }
            b.step(1./120,s);
        }
        assertEquals(RowPose.TOP,distance(pose.blade,pose.in.hand),1e-6);
        assertFalse(p.active());
    }
}
