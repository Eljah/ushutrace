package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.Snapshot;
import static org.junit.Assert.*;

public class BrushTest {
    private static Race reach(final int origin){
        Flow f=new Flow(){
            public double left(double s){return -9;}
            public double right(double s){return 9;}
            public double width(double s){return 18;}
            public double center(double s){return 0;}
            public double distance(double s){return s;}
            public double depth(double x,double y){return 2;}
            public double vx(double x,double y){return 0;}
            public double vy(double x,double y){return 2;}
            public double origin(){return origin;}
        };
        return new Race(f);
    }
    private static void place(Race r,double station,double offset){
        r.station=station;
        r.boat.reset(station,offset);
    }
    @Test public void curveAndCrossingAreContinuous(){
        assertFalse(Brush.intersects(0,-1,1.05,0,1,1.05,-4,4));
        assertTrue(Brush.intersects(0,-1,1.57,0,1,1.57,-4,4));
        assertTrue(Brush.intersects(-1,0,1.57,1,0,1.57,0,4));
        assertFalse(Brush.intersects(0,-1,1.38,0,1,1.05,-4,4));
        assertFalse(Brush.intersects(0,-1,1.57,2,0,1.57,-1,1));
        assertTrue(Brush.intersects(0,-.12,1.1,0,.12,1.55,-4,4));
        RowPose pose=new RowPose();
        for(int i=0;i<6;i++)for(int step=0;step<=18;step++){
            double t=step/18.;
            pose.activity(i,CrewLife.IDLE,t,0);
            assertEquals(Brush.height(t),pose.head.z+.23,1e-9);
            assertEquals(Brush.forward(t),pose.head.y-Boat.seatY(i),1e-9);
            assertEquals(Boat.seatX(i),pose.head.x,1e-9);
        }
    }
    @Test public void commandInterruptsAfterPersonalResponseAndRepeatsDoNotRestart(){
        Race r=reach(BendCourse.ORIGIN);
        MatchOrders q=new MatchOrders(new Crew(0));
        place(r,120,0);
        assertTrue(q.add(MatchOrders.DUCK,0));
        q.drain(r,0,false);
        assertEquals(Double.POSITIVE_INFINITY,q.brush.distance(),0);
        assertEquals(Integer.MAX_VALUE,q.brush.due[0]);
        place(r,154,0);
        assertTrue(r.boat.stroke(0,false));
        q.life(1).pack();
        int delay=q.effort(0).delayTicks(q.life(0).mood());
        int latest=delay;
        for(int seat=1;seat<6;seat++)latest=Math.max(latest,q.effort(seat).delayTicks());
        for(int i=0;i<latest+18;i++){
            assertTrue(q.add(MatchOrders.DUCK,0));
            q.drain(r,i,false);
            assertEquals(11,q.brush.distance(),1e-6);
            assertEquals(0,q.brush.side());
            assertEquals(i>=delay,q.brush.holding(0));
            assertEquals(i<delay,r.boat.stroking(0));
            assertEquals(i<q.effort(1).delayTicks(.70),q.life(1).busy());
        }
        assertEquals(1,q.brush.down(0),0);
        assertEquals(0,q.experience(0),0);
        place(r,165,0);
        q.drain(r,90,false);
        q.brush.substep(r,q,0);q.brush.substep(r,q,1);
        assertEquals(0,q.brush.hit);
        assertTrue(q.brush.down(0)<q.brush.down(4));
        place(r,168,0);
        for(int i=0;i<18;i++)q.drain(r,100+i,false);
        for(int i=0;i<6;i++)assertFalse(q.brush.holding(i));
    }
    @Test public void independentAttemptIsPersonalAndStoredAcrossResume(){
        Race r=reach(BendCourse.ORIGIN);
        Crew crew=new Crew(0);
        MatchOrders q=new MatchOrders(crew);
        place(r,161,0);
        q.initiative.memory(crew.seats[2]).experience=1;
        q.drain(r,0,false);
        assertEquals(63,q.brush.tried);
        q.initiative.memory(crew.seats[0]).experience=1;
        int delay=q.effort(2).delayTicks();
        for(int i=1;i<delay;i++)q.drain(r,i,false);
        assertFalse(q.brush.holding(2));
        q.drain(r,delay,false);
        assertTrue(q.brush.holding(2));
        assertFalse(q.brush.holding(0));
        Snapshot s=new Snapshot();
        q.brush.snapshot(s,r);
        Brush other=new Brush();
        Snapshot read=new Snapshot(s.encode());
        other.snapshot(read,r);
        read.end();
        assertEquals(q.brush.tried,other.tried);
        assertArrayEquals(q.brush.due,other.due);
        assertArrayEquals(q.brush.bend,other.bend);
        other.before(r,q,delay+1,false);
        q.brush.before(r,q,delay+1,false);
        assertArrayEquals(q.brush.bend,other.bend);
        assertEquals(q.brush.distance(),other.distance(),0);
    }
    @Test public void autoUsesTheSameDelayAndOnlyRespondsOnTheThreatenedSide(){
        Race r=reach(98695);
        MatchOrders q=new MatchOrders(new Crew(0));
        place(r,96,4);
        for(int i=0;i<36;i++)q.drain(r,i,true);
        assertEquals(-1,q.brush.side());
        assertFalse(q.brush.holding(0));
        place(r,96,-3);
        q.drain(r,36,true);
        assertEquals(36+q.effort(0).delayTicks(),q.brush.due[0]);
        for(int i=37;i<74;i++)q.drain(r,i,true);
        assertEquals(1,q.brush.down(0),0);
        place(r,96,4);
        for(int i=74;i<96;i++)q.drain(r,i,true);
        assertFalse(q.brush.holding(0));
    }
    @Test public void riskAlsoAppliesToActivePaddlersAndNoSecondDrawForSameContact(){
        Race r=reach(BendCourse.ORIGIN);
        MatchOrders q=new MatchOrders(new Crew(0));
        place(r,163,0);
        Boat b=r.boat;
        b.vy=3;
        for(int i=0;i<6;i++)assertTrue(b.stroke(i,false));
        q.drain(r,0,false);
        b.y+=4.0;
        q.brush.substep(r,q,0);
        assertEquals(63,q.brush.hit);
        int count=0;
        for(int i=0;i<6;i++)if(q.life(i).action()==CrewLife.OVERBOARD){
            assertTrue(q.life(i).wet());
            assertFalse(b.busy(i));
            count++;
        }
        assertTrue(count>0);
        q.brush.substep(r,q,1);
        assertEquals(0,b.damage.impactSpeed(),0);
    }
    @Test public void aGrazingHitCancelsStrokeAndPendingOrdersEvenWhenTheTwigSlips(){
        Race r=reach(BendCourse.ORIGIN);
        MatchOrders q=new MatchOrders(new Crew(0));
        place(r,163.25,0);
        Boat b=r.boat;
        b.vy=.6;
        assertTrue(b.stroke(0,false));
        q.add(MatchOrders.FORWARD,1);
        q.drain(r,0,false);
        assertTrue(q.waiting(1));
        b.y+=.01;
        q.brush.substep(r,q,0);
        assertEquals(3,q.brush.hit);
        assertFalse(b.busy(0));
        assertFalse(q.waiting(1));
        assertTrue(q.brush.blocked(0));
        assertFalse(q.brush.blocked(2));
        assertEquals(.65,q.life(0).mood(),1e-12);
        int duration=q.brush.remaining(0);
        assertTrue(duration>=60&&duration<=240);
        b.vy=0;
        for(int i=1;i<=duration;i++){
            q.add(MatchOrders.FORWARD,0);
            q.drain(r,i,false);
            q.brush.substep(r,q,0);
            q.brush.substep(r,q,1);
            assertFalse(b.stroking(0));
            assertFalse(q.waiting(0));
            assertFalse(q.life(0).wet());
        }
        assertEquals(.65,q.life(0).mood(),1e-12);
        assertFalse(q.brush.blocked(0));
        q.add(MatchOrders.FORWARD,0);
        q.drain(r,duration+1,false);
        assertTrue(q.waiting(0));
    }
}
