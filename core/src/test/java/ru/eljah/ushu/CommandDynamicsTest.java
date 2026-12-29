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
        for(double factor:new double[]{.65,1,1.35}) {
            // Both paths exceed 6.5 m/s * .14 s, so neither is capped by minimum drive time.
            Result jab=voice(7,false,factor,.7),pull=voice(7,false,factor,2.76);
            assertEquals(Race.voiceDuration(factor,.7),jab.wet,.01);
            assertEquals(Race.voiceDuration(factor,2.76),pull.wet,.01);
            assertTrue(pull.wet>1.6*jab.wet);
            assertTrue(pull.momentum>1.4*jab.momentum);
            assertTrue(pull.angular>1.4*jab.angular);
            assertEquals(jab.peakTorque,pull.peakTorque,.04*jab.peakTorque);
            assertEquals(StrokeLimits.FULL_LENGTH,Race.voiceLength(factor,3),1e-9);
        }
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
        double[] factors={.65,1,1.35};
        double[] speeds={1.88/1.4,2.75,6.5};
        for(int i=0;i<factors.length;i++){
            double factor=factors[i];
            assertEquals(14./76,Race.voiceLength(factor,.18),1e-9);
            assertEquals(1.34,Race.voiceLength(factor,1),1e-9);
            assertEquals(1.88,Race.voiceLength(factor,2.76),1e-9);
            double previous=0;
            for(int frames=18;frames<=276;frames++){
                double span=frames*.01;
                double length=Race.voiceLength(factor,span);
                assertTrue(length>previous);
                previous=length;
                double duration=Race.voiceDuration(factor,span);
                assertEquals(max(.14,length/speeds[i]),duration,1e-9);
                assertTrue(duration<=1.4);
            }
            for(double span:new double[]{.18,1,2.76}){
                double length=Race.voiceLength(factor,span);
                Result spoken=voice(7,false,factor,span);
                Result swiped=drag(length,length/speeds[i]);
                assertEquals(swiped.depth,spoken.depth,1e-9);
                assertEquals(swiped.wet,spoken.wet,.01);
                assertEquals(Race.voiceDuration(factor,span),spoken.wet,.01);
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
        assertTrue(fast.depth>slow.depth+.10);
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
        assertEquals(.02,-r.boat.bladeZ(2),1e-9);
        assertEquals(.18,-r.boat.bladeZ(3),1e-9);
        assertTrue(r.boat.bladeFlow(2).ny<-.95);
        assertTrue(r.boat.bladeFlow(3).ny>.95);
        r.step(.56);
        assertTrue(r.boat.stroking(2));
        assertFalse(r.boat.stroking(3));
        assertTrue(r.boat.bladeFlow(2).wet>0);
        r.step(.90);
        assertFalse(r.boat.stroking(2));
        assertTrue(r.trip.completedDelay(2)>r.trip.completedDelay(3)+.45);
    }
}
