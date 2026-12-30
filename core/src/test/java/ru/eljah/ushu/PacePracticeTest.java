package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Snapshot;
import static org.junit.Assert.*;

public class PacePracticeTest {
    // Each cycle is one second. A visible response comes 12 ticks after
    // speaking. No parametric model of the crew is passed to the skipper.
    private static void run(PacePractice p,int seconds,double speed,int reply){
        for(int t=0;t<seconds*60;t++){
            int seat=(t/60)%6;
            if(t%60==0)p.called(seat,true);
            p.observe(t%60>=reply&&t%60<reply+20?1<<seat:0,true,speed/60);
        }
    }

    @Test public void driftingAndUnansweredCallsTeachNothing(){
        PacePractice p=new PacePractice(42);
        for(int t=0;t<7200;t++)p.observe(0,true,.05);
        run(p,120,3,100);
        assertEquals(0,p.paceSkill());
        assertEquals(0,p.rhythmSkill());
        for(int t=0;t<80;t++)p.observe(0,true,.05);
        for(int i=0;i<6;i++)assertFalse(p.expecting(i));
    }

    @Test public void independentSkillsNeedLongPracticeAndRememberInterruptions(){
        PacePractice p=new PacePractice(43);
        run(p,120,1,12);
        assertEquals(4,p.paceSkill());
        assertEquals(1,p.rhythmSkill());
        run(p,28,2,12);
        p.reset();
        run(p,2,1,12);
        assertEquals(4,p.paceSkill());
        for(int t=0;t<3600;t++)p.observe(0,false,2);
        assertEquals(4,p.paceSkill());
        run(p,86*30-2,1,12);
        assertEquals(50,p.paceSkill());
        assertTrue(p.rhythmSkill()<21);
    }

    @Test public void observedResultsCanTeachOppositePreferences(){
        for(int best:new int[]{0,2}){
            PacePractice p=new PacePractice(319);
            int early=0,late=0;
            for(int n=0;n<600;n++){
                boolean good=p.intensity()==best;
                if(good&&n<60)early++;
                if(good&&n>=540)late++;
                run(p,30,good?1.6:1,good?10:26);
            }
            assertTrue(early<40);
            assertTrue(late>42);
            assertTrue(late<60);
        }
    }

    @Test public void restPlansAndCadencesVaryEvenForNewCrews(){
        int shortest=99999,longest=0,early=99999,late=0,min=99,max=0;
        for(int seed=1;seed<=60;seed++){
            PacePractice p=new PacePractice(seed);
            shortest=Math.min(shortest,p.restTicks());longest=Math.max(longest,p.restTicks());
            early=Math.min(early,p.workTicks());late=Math.max(late,p.workTicks());
            for(int t=0;t<12;t++){
                int gap=p.interval();
                min=Math.min(min,gap);max=Math.max(max,gap);
            }
        }
        assertTrue(longest-shortest>=15*60);
        assertTrue(late-early>=60*60);
        assertTrue(min>0&&max-min>20);
    }

    @Test public void snapshotIncludesTheUnfinishedTrialAndOutstandingCall(){
        PacePractice p=new PacePractice(13),q=new PacePractice(15);
        run(p,97,1.6,14);
        p.called(5,true);
        Snapshot out=new Snapshot();
        p.snapshot(out);
        Snapshot in=new Snapshot(out.encode());
        q.snapshot(in);in.end();
        assertTrue(q.expecting(5));
        for(PacePractice k:new PacePractice[]{p,q}){
            k.observe(32,true,.02);
            run(k,160,1.3,23);
            k.planRest();
        }
        Snapshot a=new Snapshot(),b=new Snapshot();
        p.snapshot(a);q.snapshot(b);
        assertEquals(a.encode(),b.encode());
    }
}
