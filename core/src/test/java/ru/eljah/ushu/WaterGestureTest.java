package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class WaterGestureTest {
    // Project known positions on the water through the in-game camera.
    private static class Lens {
        final double yaw,zoom;
        final double[] hx=new double[6],hy=new double[6];
        Lens(double a,double z){
            yaw=a;zoom=z;
            for(int i=0;i<6;i++){
                hx[i]=x(Boat.seatX(i),Boat.seatY(i),1.35);
                hy[i]=y(Boat.seatX(i),Boat.seatY(i),1.35);
            }
        }
        double f(double d,double s){return s*cos(yaw)-d*sin(yaw);}
        double x(double d,double s,double h){
            return 619+(d*cos(yaw)+s*sin(yaw)-.42)*zoom/(1+.061*f(d,s)-.053*h);
        }
        double y(double d,double s,double h){
            return 302+(.65*f(d,s)+.76*h)*zoom/(1+.061*f(d,s)-.053*h);
        }
        StrokeGesture begin(double x,double y){
            StrokeGesture g=new StrokeGesture();
            g.beginWater(x,y,1,619,302,zoom,.42,yaw,hx,hy);
            return g;
        }
        StrokeGesture swipe(double d,double s,double end,double curve){
            StrokeGesture g=begin(x(d,s,0),y(d,s,0));
            g.add(x(d+curve,(s+end)/2,0),y(d+curve,(s+end)/2,0));
            g.add(x(d,end,0),y(d,end,0));
            return g;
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
