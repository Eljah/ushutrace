package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class MatchOrdersTest {
    private final Race r=new Race();
    private final Crew crew=new Crew(0);
    private final MatchOrders q=new MatchOrders(crew);
    private int tick;

    private void step(boolean automatic){
        q.drain(r,tick++,automatic);
        r.boat.step(Fleet.DT);
        q.finishTick(r.boat);
    }

    @Test public void repeatDoesNotPostponeOrBankAnExtraStroke(){
        for(boolean auto:new boolean[]{true,false}){
            int delay=q.effort(0).delayTicks();
            int before=q.effort(0).completedOrders();
            for(int t=0;t<=delay+6;t++){
                assertTrue(q.add(MatchOrders.FORWARD,6));
                step(auto);
                assertEquals(t<delay,q.waiting(0));
                assertEquals(t>=delay,r.boat.stroking(0));
                assertFalse(r.boat.busy(1));
            }
            for(int t=0;t<120;t++)step(auto);
            for(int i=0;i<6;i+=2){
                assertEquals(before+1,q.effort(i).completedOrders());
                assertEquals(0,q.effort(i+1).completedOrders());
                assertFalse(q.waiting(i));
            }
        }
    }

    @Test public void aSingleTappingOrderCanWaitForThePreviousBlade(){
        q.add(MatchOrders.FORWARD,0);
        for(int i=0;i<15;i++)step(false);
        assertTrue(r.boat.stroking(0));
        q.add(MatchOrders.BACK,0);
        for(int i=0;i<20;i++)step(false);
        assertTrue(q.waiting(0));
        assertEquals(0,q.effort(0).completedOrders());
        for(int i=0;i<160;i++)step(false);
        assertFalse(q.waiting(0));
        assertEquals(2,q.effort(0).completedOrders());
    }

    @Test public void aLimitedPaddlerTakesLongerToFollowTheSamePath(){
        CrewEffort p=q.effort(0);
        p.tick(p.workToLimit());
        for(int i=1;i<60;i++)p.tick(0);
        assertEquals(2,q.state(0));
        double[] x={.66,.66},y={1.5,-.80};
        for(int i=0;i<2;i++)assertTrue(q.offer(i+1,MatchOrders.PATH,i,x,y,2,.2));
        step(false);
        // Reuse buffer slot zero with an unrelated, zero-length gesture.
        y[0]=y[1];
        assertTrue(q.offer(3,MatchOrders.PATH,2,x,y,2,.2));
        int[] start={-1,-1},end={-1,-1};
        for(int t=1;t<110;t++){
            step(false);
            for(int i=0;i<2;i++){
                if(r.boat.stroking(i)&&start[i]<0)start[i]=t;
                if(q.effort(i).completedOrders()>0&&end[i]<0)end[i]=t;
            }
        }
        assertEquals(14,start[1]);
        assertTrue(start[0]>start[1]);
        assertTrue(end[1]>start[1]);
        assertTrue(end[0]-start[0]>end[1]-start[1]+20);
        assertEquals(0,q.effort(2).completedOrders());
    }

    @Test public void restDoesNotReplayCommandsMissedWhileExhausted(){
        CrewEffort p=q.effort(0);
        p.tick(p.availableWork());
        for(int i=1;i<60;i++)p.tick(0);
        assertEquals(3,q.state(0));
        q.add(MatchOrders.FORWARD,8);
        for(int t=0;t<60*30;t++)step(false);
        assertFalse(r.boat.busy(0));
        assertFalse(q.waiting(0));
        assertEquals(0,p.completedOrders());
        assertEquals(1,q.effort(1).completedOrders());
        assertEquals(2,q.state(0));
        q.add(MatchOrders.FORWARD,0);
        for(int i=0;i<20;i++)step(false);
        assertTrue(r.boat.stroking(0));
    }

    @Test public void practiceAndRemainingReserveArePersonal(){
        CrewEffort p=q.effort(0);
        p.completedOrder();
        p.tick(700);
        for(int i=1;i<60;i++)p.tick(0);
        crew.choose(3,0);
        assertSame(p,q.effort(3));
        assertEquals(1,q.effort(3).completedOrders());
        assertEquals(0,q.effort(0).completedOrders());
        assertTrue(q.effort(3).reserve()<q.effort(0).reserve());
        assertEquals(1,new MatchOrders(crew).effort(3).reserve(),0);
    }

    @Test public void rudderSupersedesDriveAndLiftsAfterOneMoreOrder(){
        q.add(MatchOrders.FORWARD,8);
        q.add(MatchOrders.RUDDER,4);
        int delay=q.effort(4).delayTicks();
        for(int i=0;i<delay;i++)step(false);
        assertFalse(r.boat.rudder(4));
        step(false);
        assertTrue(r.boat.rudder(4));
        assertTrue(r.boat.stroking(5));
        q.add(MatchOrders.RUDDER,4);
        for(int i=0;i<delay;i++)step(false);
        assertTrue(r.boat.rudder(4));
        step(false);
        assertFalse(r.boat.planted(4));
    }

    @Test public void holdingForwardAndRepeatingSingleCallsMoveRealBladesAtDifferentTimes(){
        for(boolean captain:new boolean[]{false,true}){
            Race race=new Race();
            MatchOrders orders=new MatchOrders(crew);
            int[] delay={13,14,22,15,20,11};
            int[][] starts=new int[3][6];
            double slow=race.boat.bladeY(2),fast=race.boat.bladeY(5);
            boolean[] rowing=new boolean[6];
            int[] count=new int[6];
            for(int t=0;t<200;t++){
                if(!captain)assertTrue(orders.add(MatchOrders.FORWARD,8));
                else if(t%12==0)for(int i=0;i<6;i++)assertTrue(orders.add(MatchOrders.FORWARD,i));
                orders.drain(race,t,captain);
                race.boat.step(Fleet.DT);
                orders.finishTick(race.boat);
                if(t==delay[2]-1){
                    // Both the detailed and distant poses read these blade positions.
                    assertEquals(slow,race.boat.bladeY(2),0);
                    assertTrue(fast-race.boat.bladeY(5)>.30);
                }
                for(int i=0;i<6;i++){
                    if(t<=delay[i]){
                        assertEquals(delay[i]-t,orders.remainingTicks(i,t));
                        assertEquals(t<delay[i],orders.waiting(i));
                    }
                    if(!rowing[i]&&race.boat.stroking(i))starts[count[i]++][i]=t;
                    rowing[i]=race.boat.stroking(i);
                }
            }
            assertArrayEquals(delay,starts[0]);
            for(int i=0;i<6;i++)assertEquals(3,count[i]);
            for(int[] row:starts)assertTrue(row[2]-row[5]>=10);
        }
    }
}
