package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.StrokeLimits;

import static java.lang.Math.*;
import static org.junit.Assert.*;

/** Compare the same loaded hull at the same elapsed time, including free decay. */
public class CommandDynamicsTest {
    private static final class Pool implements Flow {
        double bladeDepth=1,bladeCurrent;
        public double left(double s){return -10;}
        public double right(double s){return 10;}
        public double center(double s){return 0;}
        public double width(double s){return 20;}
        public double distance(double s){return s;}
        public double depth(double x,double s){return abs(x)>1.23?bladeDepth:1;}
        public double vx(double x,double s){return 0;}
        public double vy(double x,double s){return abs(x)>1.23?bladeCurrent:0;}
    }

    private static Race afloat(double east,double north){
        Race r=new Race(new Pool());
        r.start(new Crew(0));
        // Simulate a current deflected by timber. The bare pool itself is still.
        r.boat.surface((x,y,s,w)->{w.u=.45;w.v=1.24;});
        r.boat.vx=.45+east;
        r.boat.vy=1.24+north;
        return r;
    }

    @Test public void arrowUsesRelativeVelocityAndOnlyDrivesTheOutsideOfAMovingBoat(){
        for(int turn:new int[]{-1,1})for(boolean w:new boolean[]{false,true}){
            // Forward, sideways, and a boat stationary relative to the ground.
            for(double[] velocity:new double[][]{{0,.7},{.2,0},{-.45,-1.24}}){
                Race r=afloat(velocity[0],velocity[1]);
                new UshuGame.TurnKeys().apply(r,w,false,false,false,false,false,true,turn);
                for(int i=0;i<6;i++)assertEquals((i%2==0)==(turn>0),r.boat.stroking(i));
            }
        }
    }

    @Test public void aDriftingBoatPivotsEvenWhenMovingQuicklyPastTheBank(){
        for(int turn:new int[]{-1,1}){
            Race r=afloat(0,0),reference=afloat(0,0);
            UshuGame.TurnKeys keys=new UshuGame.TurnKeys();
            assertEquals(0,r.boat.speedThroughWater(),1e-9);
            for(int t=0;t<360;t++){
                keys.apply(r,true,false,false,false,false,false,false,turn);
                reference.command(turn>0?7:6,true);
                reference.command(turn>0?6:7,false);
                r.boat.step(1./60);
                reference.boat.step(1./60);
            }
            assertTrue(turn*r.boat.yaw>1.5);
            assertEquals(reference.boat.yaw,r.boat.yaw,1e-8);
            assertEquals(reference.boat.speedThroughWater(),r.boat.speedThroughWater(),1e-8);
        }
    }

    @Test public void releaseOrReversingTheArrowRechecksTheWater(){
        for(boolean opposite:new boolean[]{true,false}){
            Race r=afloat(0,0);
            UshuGame.TurnKeys keys=new UshuGame.TurnKeys();
            keys.apply(r,false,false,false,false,false,false,false,1);
            r.boat.restPaddles();
            r.boat.vy+=1;
            if(!opposite)keys.release();
            keys.apply(r,false,false,false,false,false,false,false,opposite?-1:1);
            for(int seat=0;seat<6;seat++)assertEquals((seat%2==1)==opposite,r.boat.stroking(seat));
        }
    }

    @Test public void aRunningTurnKeepsMoreWayThanTheOldCounterstroke(){
        for(int turn:new int[]{-1,1}){
            Race moving=afloat(0,1),pivot=afloat(0,1);
            UshuGame.TurnKeys keys=new UshuGame.TurnKeys();
            for(int t=0;t<120;t++){
                keys.apply(moving,true,false,false,false,false,false,false,turn);
                pivot.command(turn>0?7:6,true);
                pivot.command(turn>0?6:7,false);
                moving.boat.step(1./60);
                pivot.boat.step(1./60);
            }
            assertTrue(turn*moving.boat.yaw>.12);
            assertTrue(moving.boat.vy>pivot.boat.vy+.4);
            assertTrue(moving.boat.speedThroughWater()>.85);
        }
    }

    private static final class Result {
        double wet,depth,peakForce,peakTorque;
        final double momentum,angular,yaw;
        Result(Race race,int hz) {
            Boat b=race.boat;
            for(int i=0;i<3*hz/2;i++) {
                boolean loaded=false;
                for(int seat=0;seat<6;seat++) {
                    if(b.bladeFlow(seat).wet>0)loaded=true;
                    depth=max(depth,-b.bladeZ(seat));
                }
                if(loaded)wet+=1./hz;
                double beforeV=b.vy,beforeL=b.verticalMomentum();
                b.step(1./hz);
                peakForce=max(peakForce,abs(b.vy-beforeV)*b.mass()*hz);
                peakTorque=max(peakTorque,abs(b.verticalMomentum()-beforeL)*hz);
            }
            momentum=b.mass()*b.vy;
            angular=b.verticalMomentum();
            yaw=b.yaw;
            assertFalse(b.grounded());
        }
    }

    private static Result voice(int target,boolean back,double intensity,double seconds) {
        Race race=new Race(new Pool());
        race.voiceCommand(target,back,intensity,seconds);
        for(int i=0;i<6;i++)assertEquals(Race.includes(target,i),race.boat.stroking(i));
        return new Result(race,240);
    }

    @Test public void drawingOutOneCallExtendsBothDriveAndAngularImpulse(){
        for(double factor:new double[]{1,1.35}) {
            Result jab=voice(3,false,factor,.7),pull=voice(3,false,factor,2.76);
            assertEquals(Race.voiceDuration(3,factor,.7),jab.wet,.01);
            assertEquals(Race.voiceDuration(3,factor,2.76),pull.wet,.01);
            assertTrue(pull.wet>1.6*jab.wet);
            assertTrue(pull.momentum>1.4*jab.momentum);
            assertTrue(pull.angular>1.4*jab.angular);
            assertEquals(jab.peakTorque,pull.peakTorque,.04*jab.peakTorque);
        }
        // The slowest possible drive always takes the full 1.40 s.
        Result quietShort=voice(3,false,.65,.7),quietLong=voice(3,false,.65,2.76);
        assertEquals(1.4,quietShort.wet,.01);
        assertEquals(1.4,quietLong.wet,.01);
        assertTrue(quietLong.angular>quietShort.angular);
        Result jab=voice(7,false,1.35,.42),normal=voice(7,false,1,1.6);
        assertTrue(jab.peakTorque>1.4*normal.peakTorque);
        assertTrue(jab.angular<.7*normal.angular);
    }

    @Test public void increasedVolumeDrivesTheBladeFasterAndDeeper(){
        Result low=voice(7,false,.65,1),medium=voice(7,false,1,1),high=voice(7,false,1.35,1);
        assertEquals(.02,low.depth,1e-9);
        assertEquals(.15,medium.depth,1e-9);
        assertEquals(.18,high.depth,1e-9);
        assertTrue(low.wet>medium.wet&&medium.wet>high.wet);
        assertTrue(medium.peakForce>2*low.peakForce);
        assertTrue(high.peakForce>1.4*medium.peakForce);
        assertTrue(high.angular>1.08*medium.angular&&medium.angular>1.5*low.angular);
        assertTrue(high.momentum>1.1*medium.momentum&&medium.momentum>1.5*low.momentum);
    }

    @Test public void portStarboardAndReverseChangeTheSignOfTheActualMoment(){
        for(boolean back:new boolean[]{false,true}){
            double sign=back?-1:1;
            Result left=voice(6,back,1,1),right=voice(7,back,1,1),all=voice(8,back,1,1);
            assertTrue(sign*left.angular < -100&&sign*right.angular > 100);
            assertTrue(sign*left.yaw>.1&&sign*right.yaw<-.1);
            assertTrue(abs(all.angular)<1);
            assertTrue(sign*all.momentum>230);
            Result one=voice(3,back,1,1);
            assertTrue(sign*one.angular>40&&sign*one.angular<.5*sign*right.angular);
        }
    }

    private static Result inWater(double depth,double current,int hz){
        Pool p=new Pool();
        p.bladeDepth=depth;p.bladeCurrent=current;
        Race r=new Race(p);
        r.voiceCommand(7,false,1,1);
        return new Result(r,hz);
    }

    @Test public void sameMotionRespondsToDepthAndWaterVelocityAtTheBlades(){
        Result dry=inWater(0,0,240),shallow=inWater(.1,0,240),deep=inWater(1,0,240);
        assertEquals(0,dry.wet,0);
        assertEquals(0,dry.angular,.01);
        assertEquals(0,dry.momentum,.05);
        assertTrue(shallow.angular>10&&shallow.angular<deep.angular*.5);
        assertTrue(inWater(1,-.8,240).angular<deep.angular*.8);
        assertTrue(inWater(1,.8,240).angular>deep.angular*1.3);
        for(int hz:new int[]{30,60,120,480}){
            Result other=inWater(1,0,hz);
            assertEquals(deep.angular,other.angular,1.8);
            assertEquals(deep.momentum,other.momentum,1.8);
        }
    }

    private static Result drag(double metres,double seconds){
        Race r=new Race(new Pool());
        StrokeGesture g=new StrokeGesture();
        g.begin(7,100,200,0);
        g.add(100,200-76*metres);
        g.release(r,seconds);
        for(int i=0;i<6;i++)assertEquals((i&1)==1,r.boat.stroking(i));
        return new Result(r,240);
    }

    @Test public void speechRangeSpansThePhysicalLimitsOfStraightSwipes(){
        for(int seat=0;seat<6;seat++){
            double limit=seat==2||seat==3?1.88:2.70;
            assertEquals(limit,StrokeLimits.maxLength(seat),1e-9);
            assertEquals(14./76,Race.voiceLength(seat,.18),1e-9);
            assertEquals(1.34,Race.voiceLength(seat,1),1e-9);
            assertEquals(limit,Race.voiceLength(seat,2.76),1e-9);
            assertEquals(limit,Race.voiceLength(seat,12),1e-9);
            double previous=0;
            for(int frames=18;frames<=276;frames++){
                double span=frames*.01;
                double length=Race.voiceLength(seat,span);
                assertTrue(length>previous);
                previous=length;
                assertEquals(1.4,Race.voiceDuration(seat,.65,span),1e-9);
                assertEquals(max(.14,length/2.75),Race.voiceDuration(seat,1,span),1e-9);
                assertEquals(max(.14,length/6.5),Race.voiceDuration(seat,1.35,span),1e-9);
                double last=Double.POSITIVE_INFINITY;
                for(int step=0;step<=30;step++){
                    double factor=.65+.70*step/30.;
                    double seconds=length/StrokeLimits.voicePace(length,factor);
                    assertEquals(factor,StrokeLimits.intensity(length,seconds),1e-9);
                    double actual=Race.voiceDuration(seat,factor,span);
                    assertTrue(actual<=last+1e-9);
                    last=actual;
                }
            }
        }
    }

    private static void sameDrive(Result swiped,Result spoken){
        assertEquals(swiped.depth,spoken.depth,1e-9);
        assertEquals(swiped.wet,spoken.wet,1e-9);
        assertEquals(swiped.peakForce,spoken.peakForce,1e-6);
        assertEquals(swiped.peakTorque,spoken.peakTorque,1e-6);
        assertEquals(swiped.momentum,spoken.momentum,1e-6);
        assertEquals(swiped.angular,spoken.angular,1e-6);
        assertEquals(swiped.yaw,spoken.yaw,1e-9);
    }

    @Test public void extremeAndNormalCallsReproduceStraightDragsInBothDirections(){
        for(int target=0;target<=8;target++)for(boolean back:new boolean[]{false,true}){
            for(double factor:new double[]{.65,1,1.35})for(double span:new double[]{.18,1,2.76}){
                // One long group swipe reaches each seat's own limit.
                double metres=(back?-1:1)*(span==2.76?2.70:span==1?1.34:14./76);
                double duration=factor<1?1.8:factor>1?.02:abs(metres)/2.75;
                if(span==2.76&&factor==1&&target>=6)continue; // shared drag time vs shared voice pace
                if(span==2.76&&factor==1&&(target==2||target==3))duration=1.88/2.75;
                Race r=new Race(new Pool());
                StrokeGesture g=new StrokeGesture();
                g.begin(target,100,200,0);
                g.add(100,200-76*metres);
                g.release(r,duration);
                sameDrive(new Result(r,240),voice(target,back,factor,span));
            }
        }
    }

    @Test public void fingerPaceChangesForceAndDrawingFurtherAtTheSamePaceAddsImpulse(){
        Result shortDraw=drag(.825,.30),longDraw=drag(1.65,.60);
        assertEquals(shortDraw.depth,longDraw.depth,1e-9);
        assertEquals(shortDraw.peakForce,longDraw.peakForce,10);
        assertEquals(2*shortDraw.wet,longDraw.wet,.01);
        assertTrue(longDraw.angular>1.55*shortDraw.angular);
        Result slow=drag(1.2,.8),fast=drag(1.2,.3);
        // Immersion now spans the full speed range attainable for a 1.2 m drive.
        assertEquals(.15-.13*(2.75-1.5)/(2.75-1.2/1.4),slow.depth,1e-9);
        assertEquals(.16,fast.depth,1e-9);
        assertTrue(drag(1.2,.18).depth-drag(1.2,1.4).depth>.15);
        assertTrue(fast.peakTorque>3*slow.peakTorque);
        assertTrue(fast.angular>1.5*slow.angular);
        assertTrue(drag(-1.2,.3).angular < -100);
    }

    @Test public void expeditionCopiesPaceDurationAndPathBeforeLaterCallsReuseTheBuffer(){
        Crew crew=new Crew((Preferences)Proxy.newProxyInstance(Preferences.class.getClassLoader(),
                new Class<?>[]{Preferences.class},(proxy,method,args)->args[1]));
        Race r=new Race(new Pool());
        r.startTrip(crew);
        r.voiceCommand(2,false,.65,1.6);
        r.voiceCommand(3,true,1.35,.6);
        assertTrue(r.trip.pending(2)&&r.trip.pending(3));
        r.step(.5);
        assertFalse(r.boat.busy(2)||r.boat.busy(3));
        r.step(.32);
        assertTrue(r.boat.stroking(2)&&r.boat.stroking(3));
        assertEquals(.18,-r.boat.bladeZ(3),1e-9);
        assertTrue(r.boat.bladeFlow(2).ny<-.95);
        assertTrue(r.boat.bladeFlow(3).ny>.95);
        // The quiet drive now takes 1.40 s, so it reaches full depth a little later.
        r.step(.04);
        assertEquals(.02,-r.boat.bladeZ(2),1e-9);
        r.step(.52);
        assertTrue(r.boat.stroking(2));
        assertFalse(r.boat.stroking(3));
        assertTrue(r.boat.bladeFlow(2).wet>0);
        r.step(1.05);
        assertFalse(r.boat.stroking(2));
        assertTrue(r.trip.completedDelay(2)>r.trip.completedDelay(3)+.45);
    }
}
