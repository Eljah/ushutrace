package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class StrokeGestureTest {
    private Race swipe(int target,double midX,double dy,double time) {
        Race race=new Race();
        StrokeGesture g=new StrokeGesture();
        g.begin(target,100,300,1);
        g.add(midX,300+.5*dy);g.add(100,300+dy);
        g.release(race,1+time);
        assertEquals(-1,g.target);
        return race;
    }
    @Test public void oneSeatAndBothSideGestures() {
        for(int t=0;t<9;t++){
            Race race=swipe(t,100,-130,.57);
            for(int i=0;i<6;i++)
                assertEquals(t==8||t==i||t==6&&i%2==0||t==7&&i%2==1,race.boat.busy(i));
        }
    }
    @Test public void gestureDirectionCurveAndDurationAffectTheBlade() {
        Race fast=swipe(8,100,-130,.31),slow=swipe(8,100,-130,1.2),back=swipe(8,100,130,.56);
        Race straight=swipe(7,100,-130,.54),arc=swipe(7,149,-130,.54);
        straight.step(.27);arc.step(.27);
        assertTrue(arc.boat.bladeX(1)>straight.boat.bladeX(1)+.28);
        fast.step(1);slow.step(1);back.step(1);
        assertTrue(fast.boat.vy>slow.boat.vy+.3);
        assertTrue(back.boat.vy<slow.boat.vy-.4);
    }
    @Test public void twoFingersCanTurnTheBoatAtTheSameTime() {
        Race race=new Race();
        StrokeGesture a=new StrokeGesture(),b=new StrokeGesture();
        a.begin(6,10,210,4);b.begin(7,1000,80,4);
        a.add(10,80);b.add(1000,210);
        a.release(race,4.6);b.release(race,4.6);
        race.step(.95);
        assertTrue(race.boat.yaw>.18);
    }
    @Test public void tapAndLongDrawStayBounded(){
        Race r=swipe(1,100,0,.2);
        assertTrue(r.boat.busy(1));
        StrokeGesture g=new StrokeGesture();
        g.begin(4,400,200,2);
        for(int i=0;i<2000;i++) g.add(400+i%9,200-i);
        g.release(r,3.3);
        assertTrue(r.boat.busy(4));
    }
}
