package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class WaterGestureTest {
    // Project known positions on the water through the in-game camera.
    private static class Lens {
        final double yaw,zoom,lens,pitch,lift,heightLens,pan;
        final double[] hx=new double[6],hy=new double[6];
        Lens(double a,double z){
            this(a,z,RiverView.NORMAL_LENS);
        }
        Lens(double a,double z,double lens){
            this(a,z,lens,.65);
        }
        Lens(double a,double z,double lens,double pitch){
            this(a,z,lens,pitch,.053,.42);
        }
        Lens(double a,double z,double lens,double pitch,double heightLens,double pan){
            this.heightLens=heightLens;this.pan=pan;
            yaw=a;zoom=z;this.lens=lens;this.pitch=pitch;lift=sqrt(1-pitch*pitch);
            for(int i=0;i<6;i++){
                hx[i]=x(Boat.seatX(i),Boat.seatY(i),1.35);
                hy[i]=y(Boat.seatX(i),Boat.seatY(i),1.35);
            }
        }
        double f(double d,double s){return s*cos(yaw)-d*sin(yaw);}
        double x(double d,double s,double h){
            return 619+(d*cos(yaw)+s*sin(yaw)-pan)*zoom/(1+lens*f(d,s)-heightLens*h);
        }
        double y(double d,double s,double h){
            return 302+(pitch*f(d,s)+lift*h)*zoom/(1+lens*f(d,s)-heightLens*h);
        }
        StrokeGesture begin(double x,double y){
            StrokeGesture g=new StrokeGesture();
            g.beginWater(x,y,1,619,302,zoom,pan,yaw,lens,pitch,lift,heightLens,hx,hy);
            return g;
        }
        StrokeGesture sweep(int seat,double reach,double finish,boolean reverse){
            double end=signum(Boat.seatY(seat)),side=signum(Boat.seatX(seat));
            double a=reverse?side*1.65:0,b=reverse?0:side*1.65;
            double f=end*(reverse?finish:reach),t=end*(reverse?reach:finish);
            StrokeGesture g=begin(x(a,f,0),y(a,f,0));
            g.add(x(side*1.28,end*2.76,0),y(side*1.28,end*2.76,0));
            g.add(x(b,t,0),y(b,t,0));
            return g;
        }
        StrokeGesture swipe(double d,double s,double end,double curve){
            StrokeGesture g=begin(x(d,s,0),y(d,s,0));
            g.add(x(d+curve,(s+end)/2,0),y(d+curve,(s+end)/2,0));
            g.add(x(d,end,0),y(d,end,0));
            return g;
        }
    }

    @Test public void dunePanKeepsTheSixSeatTapsAndSideGestures(){
        for(double yaw:new double[]{0,.53,PI/2,-1.63,PI}){
            Lens l=new Lens(yaw,14.4,.020,.44,.006,12.64);
            for(int i=0;i<6;i++)assertEquals(i,l.begin(l.hx[i],l.hy[i]).target);
            for(int side:new int[]{-1,1})assertEquals(side<0?6:7,l.swipe(side*1.6,1.8,-1.8,.14).target);
            assertEquals(8,l.swipe(0,2,-2,.21).target);
        }
    }

    @Test public void wideLensKeepsSurveyEndOffScreenAndTapsOnTheirSeats(){
        for(double ratio:new double[]{.045,.055,.065,.071,.093,.142}){
            double zoom=720*ratio;
            for(int station:new int[]{0,9,349,560,599,600}){
                double lens=RiverView.surveyLens(zoom,450,station);
                double end=min(RiverView.AHEAD,650-station);
                assertTrue(lens>0&&lens<=RiverView.NORMAL_LENS);
                assertTrue(.65*end*zoom/(1+lens*end)>450);
                Lens l=new Lens(.38,zoom,lens);
                for(int i=0;i<6;i++){
                    assertEquals(i,l.begin(l.hx[i],l.hy[i]).target);
                    double y=Boat.seatY(i);
                    assertEquals(i,l.swipe((i%2==0?-1:1)*1.6,y+.5,y-.5,.12).target);
                }
            }
        }
    }

    @Test public void seatsSidesAndCentralLaneFollowTheRotatedBoat(){
        for(double angle:new double[]{0,.49,PI/2,PI,-1.13,-2.65}){
            for(double zoom:new double[]{33,68,109}){
                Lens l=new Lens(angle,zoom);
                assertEquals(8,l.swipe(0,2,-2,.3).target);
                assertEquals(8,l.swipe(.20,-1.7,1.8,-.25).target);
                for(int i=0;i<6;i++){
                    double f=Boat.seatY(i);
                    double d=(i%2==0?-1:1)*1.6;
                    assertEquals(i,l.swipe(d,f+.51,f-.51,.18).target);
                    assertEquals(i,l.swipe(d,f-.53,f+.53,.18).target);
                    assertEquals(6+i%2,l.swipe(d,1.8,-1.8,.24).target);
                    assertEquals(6+i%2,l.swipe(d,-1.8,1.8,.24).target);
                }
            }
        }
    }

    @Test public void extendingFromOnePaddlerSelectsTheWholeSide(){
        Lens l=new Lens(.22,80);
        StrokeGesture g=l.begin(l.hx[0],l.hy[0]);
        assertEquals(0,g.target);
        g.add(l.x(-1.4,-1.6,0),l.y(-1.4,-1.6,0));
        assertEquals(6,g.target);
        Race r=new Race();
        g.release(r,1.57);
        for(int i=0;i<6;i++)assertEquals(i%2==0,r.boat.busy(i));
    }

    @Test public void bankLaunchKeepsGesturesInTheBoatFrame(){
        for(double pitch:new double[]{.65,.72,.79}){
            Lens l=new Lens(-PI/2,38,.047,pitch);
            for(int seat=0;seat<6;seat++){
                assertEquals(seat,l.begin(l.hx[seat],l.hy[seat]).target);
                double f=Boat.seatY(seat),d=signum(Boat.seatX(seat))*1.62;
                assertEquals(seat,l.swipe(d,f-.52,f+.52,.1).target);
            }
            assertEquals(8,l.swipe(0,2.5,-2.5,.1).target);
        }
    }

    @Test public void reachingBeyondAnEndDoesNotSummonTheWholeSide(){
        for(double angle:new double[]{0,PI/2,PI,-1.13,-2.65}){
            for(double zoom:new double[]{33,68,109}){
                Lens l=new Lens(angle,zoom);
                for(int seat:new int[]{0,1,4,5}){
                    double end=signum(Boat.seatY(seat)),side=signum(Boat.seatX(seat));
                    for(boolean reverse:new boolean[]{true,false}){
                        assertEquals(seat,l.sweep(seat,2.9,1.35,reverse).target);
                        assertEquals(seat,l.sweep(seat,5,.7,reverse).target);
                    }
                    StrokeGesture g=l.swipe(1.58*side,4.4*end,.8*end,.03);
                    assertEquals(seat,g.target);
                    g.add(l.x(1.58*side,-1.5*end,0),l.y(1.58*side,-1.5*end,0));
                    assertEquals(6+seat%2,g.target);
                    StrokeGesture h=l.begin(l.hx[seat],l.hy[seat]);
                    h.add(l.x(1.58*side,4.4*end,0),l.y(1.58*side,4.4*end,0));
                    assertEquals(seat,h.target);
                    Race r=new Race();
                    h.release(r,1.6);
                    assertEquals(1.75*end,h.forward[h.n-1],1e-6);
                    for(int i=0;i<6;i++)assertEquals(i==seat,r.boat.busy(i));
                }
                assertEquals(8,l.swipe(0,3.4,-3.4,.1).target);
            }
        }
    }

    @Test public void crosswiseCatchBeyondTheHullProducesOppositeTurnsAtBowAndStern()throws Exception{
        Lens l=new Lens(.36,65);
        Race drifting=new Race(MappedCourseTest.open(98710));
        double yaw=drifting.boat.yaw;
        drifting.step(.68);
        for(int seat:new int[]{0,1,4,5}){
            double end=signum(Boat.seatY(seat)),side=signum(Boat.seatX(seat));
            Race r=new Race(MappedCourseTest.open(98710));
            StrokeGesture g=l.sweep(seat,2.9,2.68,false);
            g.release(r,1.6);
            for(int i=0;i<6;i++)assertEquals(seat==i,r.boat.busy(i));
            assertEquals(-.89,g.outward[0],1e-6);
            assertEquals(1.55*end,g.forward[0],1e-6);
            assertEquals(.76,g.outward[g.n-1],1e-6);
            r.step(.4);
            assertTrue(end*r.boat.bladeY(seat)>2.4);
            assertTrue(abs(r.boat.bladeX(seat))<.89);
            r.step(.28);
            double lateral=cos(yaw)*(r.boat.vx-drifting.boat.vx)-sin(yaw)*(r.boat.vy-drifting.boat.vy);
            assertTrue(side*lateral<-.005);
            assertTrue(side*end*sin(r.boat.yaw-drifting.boat.yaw)<-.005);
        }
    }

    @Test public void aTapOnTheHeadOrLifeVestPlantsOnlyThatPaddle(){
        Lens l=new Lens(0,80);
        Race r=new Race();
        for(int seat=0;seat<6;seat++){
            l.begin(l.hx[seat],l.hy[seat]).release(r,1.1);
            r.step(.4);
            for(int i=0;i<6;i++)assertEquals(i==seat,r.boat.planted(i));
            double d=Boat.seatX(seat),s=Boat.seatY(seat);
            l.begin(l.x(d,s,.78),l.y(d,s,.78)).release(r,1.1);
            r.step(.4);
            assertFalse(r.boat.planted(seat));
        }
    }

    @Test public void strokesKeepTheirPathAndTimingWhenTheViewTurns(){
        Race a=new Race(),b=new Race();
        new Lens(0,34).swipe(1.6,.6,-.6,.25).release(a,1.48);
        new Lens(2.3,106).swipe(1.6,.6,-.6,.25).release(b,1.48);
        for(int i=0;i<6;i++){
            assertEquals(i==3,a.boat.busy(i));
            assertEquals(i==3,b.boat.busy(i));
        }
        for(int k=0;k<23;k++){
            a.step(.02);b.step(.02);
            assertEquals(a.boat.bladeX(3),b.boat.bladeX(3),1e-8);
            assertEquals(a.boat.bladeY(3),b.boat.bladeY(3),1e-8);
        }
    }

    @Test public void tapBehindEitherSternSeatSteersButDraggingFromThereStillSweeps(){
        for(double angle:new double[]{0,.43,PI/2,PI,-1.13})for(double zoom:new double[]{33,96}){
            Lens l=new Lens(angle,zoom);
            for(int i=4;i<6;i++){
                Race r=new Race();
                double d=signum(Boat.seatX(i))*1.76;
                double x=l.x(d,-2.93,0),y=l.y(d,-2.93,0);
                StrokeGesture tap=l.begin(x,y);
                tap.add(x+1,y-1);
                tap.release(r,1.1);
                assertTrue("angle "+angle+" seat "+i,r.boat.rudder(i));
                r.step(.7);
                for(int j=0;j<6;j++)assertEquals(i==j,r.boat.busy(j));
                l.begin(x,y).release(r,1.2);
                r.step(.7);
                assertFalse(r.boat.busy(i));
                l.begin(x,y).release(r,1.3);
                l.begin(l.hx[i],l.hy[i]).release(r,1.4);
                assertFalse(r.boat.rudder(i));
                assertTrue(r.boat.planted(i));
                StrokeGesture drag=l.begin(x,y);
                drag.add(l.x(.3*d,-2.95,0),l.y(.3*d,-2.95,0));
                drag.release(r,1.55);
                assertTrue(r.boat.stroking(i));
                assertFalse(r.boat.rudder(i));
                assertFalse(r.boat.planted(i));
            }
        }
    }

    @Test public void sternTapsTolerateFingerJitterBehindEachSeatAndBeyondTheTube(){
        for(double zoom:new double[]{23,34.6,51,67,102}){
            Lens l=new Lens(0,zoom);
            for(int i=4;i<6;i++){
                double d=Boat.seatX(i);
                for(double aft:new double[]{1.52,1.78,2.76,4.06}){
                    double x=l.x(d,-aft,0),y=l.y(d,-aft,0);
                    StrokeGesture g=l.begin(x,y);
                    for(int j=0;j<10;j++)g.add(x+(j%2==0?7:-3),y+2);
                    assertTrue(g.rudderTap());
                    assertEquals(i,g.target);
                    Race r=new Race();
                    g.release(r,1.2);
                    assertTrue(r.boat.rudder(i));
                    assertFalse(r.boat.busy(i==4?5:4));
                    l.begin(x,y).release(r,1.4);
                    assertFalse(r.boat.rudder(i));
                }
            }
            assertFalse(l.begin(l.x(0,-1.78,0),l.y(0,-1.78,0)).rudderTap());
            assertFalse(l.begin(l.x(1.7,-1,0),l.y(1.7,-1,0)).rudderTap());
        }
    }

    @Test public void directSternHitsAndDeliberateSwipesTakePriorityOverTheWaterPatch(){
        for(double angle:new double[]{0,.5,PI/2,PI,-2.7}){
            Lens l=new Lens(angle,35);
            for(int seat=4;seat<6;seat++){
                Race r=new Race();
                StrokeGesture head=l.begin(l.hx[seat],l.hy[seat]);
                head.add(l.hx[seat]+4,l.hy[seat]-2);
                head.release(r,1.15);
                assertTrue(r.boat.planted(seat));
                assertFalse(r.boat.rudder(seat));
                double d=signum(Boat.seatX(seat))*1.8;
                StrokeGesture g=l.swipe(d,-4.06,-2.35,0);
                g.add(g.x[0],g.y[0]);
                assertFalse(g.rudderTap());
                assertEquals("angle "+angle+" seat "+seat,seat,g.target);
                g.release(r,1.6);
                assertTrue("angle "+angle+" seat "+seat+" swipe",r.boat.stroking(seat));
            }
        }
    }

    @Test public void aFullLengthWaterGestureReachesOneSeatInEitherDirection(){
        for(double angle:new double[]{0,.41,PI}){
            Lens l=new Lens(angle,78);
            for(int seat=0;seat<6;seat++)for(int direction:new int[]{-1,1}){
                double end=signum(Boat.seatY(seat)),centre=Boat.seatY(seat)+.4*end;
                double half=direction*(end==0?.94:1.35);
                StrokeGesture g=l.swipe(signum(Boat.seatX(seat))*1.55,centre+half,centre-half,0);
                assertEquals(seat,g.target);
                Race finger=new Race(),spoken=new Race();
                g.release(finger,1.03);
                spoken.voiceCommand(seat,direction<0,1.35,2.76);
                for(int tick=0;tick<120;tick++){
                    finger.boat.rehearse(.01);
                    spoken.boat.rehearse(.01);
                    assertEquals(spoken.boat.bladeX(seat),finger.boat.bladeX(seat),1e-8);
                    assertEquals(spoken.boat.bladeY(seat),finger.boat.bladeY(seat),1e-8);
                    assertEquals(spoken.boat.bladeZ(seat),finger.boat.bladeZ(seat),1e-8);
                }
            }
        }
    }

    @Test public void aCentreStrokeReachesSixAndOutsideStrokesStayOnOneSide(){
        Lens l=new Lens(-PI/2,80);
        Race r=new Race(),reverse=new Race();
        l.swipe(0,1.75,-1.75,.08).release(r,1.62);
        l.swipe(0,-1.75,1.75,.08).release(reverse,1.62);
        for(int i=0;i<6;i++){assertTrue(r.boat.busy(i));assertTrue(reverse.boat.busy(i));}
        r.step(.7);reverse.step(.7);
        assertTrue(r.boat.vy>reverse.boat.vy);
        assertEquals(6,l.swipe(-3,1,0,.12).target);
        assertEquals(7,l.swipe(3,0,1,.12).target);
        assertNotEquals(8,l.swipe(.25,4,6,.05).target);
    }
}
