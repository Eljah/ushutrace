package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Snapshot;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class CrewBalanceTest {
    private static final int[] DELAY={14,17,20,15,18,11};
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private static Fleet start()throws Exception{
        return new Fleet(Fleet.BUS,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,
                true,Weather.CLOUD,51,true,false,null);
    }
    @Test public void visualCuesAloneNeverSelectASideOrTriggerAPair(){
        for(int cues=0;cues<4;cues++){
            CrewBalance b=new CrewBalance();
            b.plan(0,0,63,DELAY,b.demand(0),cues);
            assertEquals(-1,b.pending());
            assertEquals(0,b.share(1),0);
            b.plan(0,0,63,DELAY,.2,cues);
            double before=b.share(1);
            assertTrue(before>0);
            b.evaluate(1800,1400,.1);
            b.plan(0,0,63,DELAY,.2,cues);
            assertTrue(b.share(1)>before);
            b.plan(0,0,63,DELAY,.2,cues^CrewCues.BUBBLES);
            assertEquals(before,b.share(1),0);
            b.plan(0,0,63,DELAY,.2,cues^CrewCues.BRUSH);
            assertEquals(before,b.share(1),0);
            b.plan(0,0,63,DELAY,-.2,cues^CrewCues.BRUSH);
            assertEquals(before,b.share(0),0);
        }
    }
    @Test public void aMissingDriveChangesTheRatioAndAnUnavailablePartnerIsSkipped()throws Exception{
        CrewBalance b=new CrewBalance();
        Boat boat=start().races[0].boat;
        boat.stroke(2,false);
        for(int t=0;t<55;t++){boat.step(1./60);b.watch(boat);}
        double need=b.demand(0);
        assertTrue(need>.04);
        b.plan(100,2,63^(1<<3),DELAY,need,0);
        assertEquals(5,b.pending());
        assertTrue(b.share(5)>0);
        assertTrue(b.share(2)<0);
        assertFalse(b.due(110));assertTrue(b.due(111));
        for(int t=0;t<210;t++){boat.step(1./60);b.watch(boat);}
        assertTrue(Math.abs(b.demand(0))<.04);
        b.plan(500,0,0x15,DELAY,.2,0);
        assertEquals(-1,b.pending());
    }
    @Test public void bothCrewsHaveToEarnTrimDuringOrdinaryForwardOrders()throws Exception{
        Fleet f=start();
        for(MatchOrders q:f.orders){
            CrewBalance b=q.initiative.balance;
            Boat hull=f.races[0].boat;
            b.cruise(0,0,1,.3,0);
            hull.stroke(0,false);hull.stroke(1,false);
            for(int t=0;t<90;t++){hull.step(1./60);b.watch(hull);}
            b.cruise(156,4,1,.15,0);
            assertEquals(0,q.courseShare(1),0);
            q.initiative.successes=1;
            assertTrue(q.courseShare(1)>0);
            assertEquals(-q.courseShare(1),q.courseShare(0),0);
            b.interrupt();
            assertEquals(0,q.courseShare(1),0);
        }
    }
    @Test public void twoVolunteersLearnAfterSoloSuccessAndResumeWithTheirOwnDelays()throws Exception{
        Fleet f=start();
        MatchOrders q=f.orders[0];
        CrewInitiative a=q.initiative;
        for(int i=0;i<140*60&&a.balance.pending()<0;i++)f.step(false);
        assertTrue(a.successes>=4);
        int partner=a.balance.pending();
        assertTrue(partner>=0);
        assertFalse(q.self(partner));
        String saved=save(f);
        Fleet copy=start();
        Snapshot s=new Snapshot(saved);
        copy.snapshot(s);s.end();
        int expected=q.effort(partner).delayTicks(q.life(partner).mood());
        for(int i=0;i<expected;i++){
            assertFalse(q.self(partner));
            f.step(false);copy.step(false);
        }
        assertTrue(q.self(partner));
        assertTrue(f.races[0].boat.stroking(partner));
        assertEquals(save(f),save(copy));
        for(int i=0;i<160;i++)f.step(false);
        assertTrue(a.balance.attempts>0);
        for(int i=0;i<6;i++)assertEquals(0,q.effort(i).completedOrders());
        copy=start();copy.snapshot(new Snapshot(saved));
        copy.orders[0].drift(copy.races[0].boat);
        for(int i=0;i<90;i++)copy.step(false);
        assertEquals(0,copy.orders[0].initiative.balance.attempts);
    }
    private static String save(Fleet f){Snapshot s=new Snapshot();f.snapshot(s);return s.encode();}
}
