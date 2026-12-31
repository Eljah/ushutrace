package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import ru.eljah.ushu.sim.River;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class RowPoseTest {
    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }
    private static void check(RowPose r){
        assertEquals(1,r.axis.norm(),1e-7);
        assertEquals(RowPose.TOP,distance(r.blade,r.in.hand),1e-7);
        assertEquals(RowPose.LOWER,distance(r.blade,r.out.hand),1e-7);
        assertEquals(RowPose.TOP-RowPose.LOWER,distance(r.in.hand,r.out.hand),1e-7);
        checkArm(r.out);
        checkArm(r.in);
    }
    private static void checkArm(RowPose.Arm a){
        assertEquals(RowPose.UPPER_ARM,distance(a.root,a.elbow),1e-6);
        assertEquals(RowPose.FOREARM,distance(a.elbow,a.hand),1e-6);
    }

    @Test public void bothWristsKeepTheirGripAtTheLimitsOfTheGesture(){
        RowPose pose=new RowPose();
        for(int id=0;id<9;id++)for(int i=0;i<6;i++){
            for(double side=.35;side<1.051;side+=.175){
                for(double y=-.95;y<.951;y+=.095)for(double z=-.15;z<.311;z+=.05){
                    pose.solve(i,id,y+z,Boat.seatX(i)+(i%2==0?-side:side),Boat.seatY(i)+y,z);
                    check(pose);
                }
            }
        }
    }

    @Test public void endSweepsReachAcrossTheTipWithoutStretchingEitherArm(){
        Boat b=new Boat(new River());
        for(int i:new int[]{0,1,4,5})for(int id=0;id<Crew.TEAM.length;id++){
            double end=signum(Boat.seatY(i));
            for(int dir:new int[]{-1,1})for(double extent=1.10;extent<1.76;extent+=.05){
                RowPose pose=new RowPose();
                b.restPaddles();
                double[] xs=dir>0?new double[]{-.89,1.23,.45}:new double[]{.45,1.23,-.89};
                double[] ys={end*extent,end*extent,end*extent};
                assertTrue(b.stroke(i,xs,ys,3,.60));
                for(int j=0;j<165;j++){
                    b.rehearse(1./120);
                    pose.update(b,i,id,j/120.);
                    check(pose);
                }
            }
        }
    }

    @Test public void reverseApproachesOverWaterAndEndsAtRest(){
        Boat b=new Boat(new River());
        RowPose pose=new RowPose();
        double initial=b.bladeY(2);
        assertTrue(b.stroke(2,true));
        assertEquals(initial,b.bladeY(2),1e-9);
        double last=initial;
        boolean wet=false;
        for(int i=0;i<150;i++){
            b.step(1./120);
            pose.update(b,2,3,i/120.);
            check(pose);
            assertTrue(abs(last-pose.blade.y)<.21);
            if(i<11)assertTrue(pose.blade.z>0);
            wet|=pose.blade.z<0;
            last=pose.blade.y;
        }
        assertTrue(wet);
        assertFalse(b.busy(2));
        assertEquals(initial,last,1e-9);
    }

    @Test public void handsRestBelowTheFaceAndRemainOnTheShaftDuringTheCatch(){
        Boat b=new Boat(new River());
        for(int id=0;id<9;id++){
            b.reset();
            int seat=id%6;
            RowPose pose=new RowPose();
            for(int i=0;i<120;i++){
                pose.update(b,seat,id,i/30.);
                assertTrue(pose.in.hand.z<pose.head.z-.10);
                assertTrue(pose.out.hand.z<pose.head.z-.10);
                check(pose);
            }
            b.stroke(seat,false);
            for(int i=0;i<60;i++){
                b.step(1./60);
                pose.update(b,seat,id,4+i/60.);
                check(pose);
            }
        }
    }

    @Test public void completeAtlasWrapsAndSelectsEveryView(){
        for(int i=-PaddlerArt.COUNT;i<2*PaddlerArt.COUNT;i++)
            assertEquals((i+PaddlerArt.COUNT)%PaddlerArt.COUNT,PaddlerArt.index(i*PaddlerArt.STEP));
        assertEquals(PaddlerArt.index(-.002),PaddlerArt.index(2*PI+.002));
    }

    @Test public void moveBetweenSternRudderBraceAndStrokeWithoutLosingTheGrips(){
        Boat b=new Boat(new River());
        for(int i=4;i<6;i++)for(int id=0;id<Crew.TEAM.length;id++){
            b.restPaddles();
            RowPose pose=new RowPose();
            RowPose.Point previous=new RowPose.Point(),inner=new RowPose.Point(),outer=new RowPose.Point();
            for(int j=0;j<440;j++){
                if(j==1||j==180||j==276)b.rudder(i,true);
                if(j==102)b.plant(i,true);
                if(j==230)b.rudder(i,false);
                if(j==335)assertTrue(b.stroke(i,false));
                b.rehearse(1./60);
                pose.update(b,i,id,j/60.);
                check(pose);
                if(j>0){
                    assertTrue(distance(pose.blade,previous)<.20);
                    assertTrue(distance(pose.in.elbow,inner)<.20);
                    assertTrue(distance(pose.out.elbow,outer)<.20);
                }
                previous.set(pose.blade.x,pose.blade.y,pose.blade.z);
                inner.set(pose.in.elbow.x,pose.in.elbow.y,pose.in.elbow.z);
                outer.set(pose.out.elbow.x,pose.out.elbow.y,pose.out.elbow.z);
            }
        }
    }

    @Test public void logKickStowsTheBladeAndTurnsBothFeetInEitherView(){
        Boat b=new Boat(new River());
        double x=b.x-1.42,y=b.y;
        Boat.Obstacles log=(boat,dt)->boat.push(2).observeCrest(boat,x,y-2,-.24,.18,x,y+2,-.24,.18);
        b.step(.10,log);
        assertTrue(b.stroke(2,false));
        b.step(.56,log);
        assertTrue(b.push(2).active());
        MatchOrders orders=new MatchOrders(new Crew(0));
        orders.life(2).tick(orders.effort(2),Weather.CLOUD,false,90,true,false);
        assertEquals(CrewLife.DRINK,orders.life(2).action());
        RowPose pose=new RowPose();
        LegPose leg=new LegPose();
        RowPose.Point span=new RowPose.Point();
        for(boolean distant:new boolean[]{false,true}){
            // A newly requested drink or rest must not replace a kick in progress.
            assertFalse(pose.updateAboard(b,2,2,.56,distant,orders,false));
            assertFalse(pose.resting);
            assertFalse(pose.updateAboard(b,2,2,.56,distant,null,true));
            assertFalse(pose.resting);
            assertTrue(pose.hip.z<LoadPlan.PELVIS);
            assertEquals(LoadPlan.PELVIS-b.push(2).crouch(b),pose.hip.z,1e-8);
            assertEquals(-1,pose.axis.y,1e-8);
            assertTrue(pose.blade.z>.45);
            assertTrue(distance(pose.in.hand,pose.blade)<RowPose.TOP-.25);
            PaddleInk.bladeSpan(pose.axis,0,1,b.push(2).stow(),span);
            assertEquals(1,span.x,1e-8);
            checkArm(pose.out);
            checkArm(pose.in);
            for(int sign:new int[]{-1,1}){
                leg.solve(2,sign,.56);
                leg.push(b,pose,2,sign);
                assertTrue(leg.toeX()<leg.ankle.x-.11);
                assertEquals(LegPose.TOE,hypot(leg.toeX()-leg.ankle.x,leg.toeY()-leg.ankle.y),1e-8);
                assertEquals(b.push(2).targetZ(b),leg.ankle.z-LegPose.SOLE,.001);
            }
        }
        b.step(.95,log);
        assertFalse(pose.updateAboard(b,2,2,1.51,false,orders,false));
        assertTrue(pose.resting);
        assertTrue(pose.updateAboard(b,2,2,1.51,false,null,false));
        check(pose);
    }

    @Test public void recliningAndFatigueRespectBothGripsOnEverySeat(){
        RowPose pose=new RowPose();
        for(int i=0;i<6;i++){
            for(int id=0;id<Crew.TEAM.length;id++)for(int day=1;day<=3;day++){
                for(int frame=0;frame<24;frame++){
                    double t=frame*.25;
                    pose.solve(i,id,t,Boat.seatX(i)+(i%2==0?-.54:.54),Boat.seatY(i)+.18,-.07);
                    double x=pose.blade.x,y=pose.blade.y,z=pose.blade.z;
                    pose.expression(id,day,t,day==3);
                    check(pose);
                    assertEquals(x,pose.blade.x,0);
                    assertEquals(y,pose.blade.y,0);
                    assertEquals(z,pose.blade.z,0);
                    if(id==1&&day==2){
                        pose.recline(t);
                        check(pose);
                        assertTrue(pose.head.z<1&&pose.head.y<pose.hip.y);
                        assertTrue(pose.blade.z>0);
                    }
                }
            }
        }
    }
}
