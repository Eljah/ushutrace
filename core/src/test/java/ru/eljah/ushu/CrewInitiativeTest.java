package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrewInitiativeTest {
    private final Crew crew=new Crew(0);
    private final CrewInitiative assistance=new CrewInitiative();
    private final int[] delay={13,13,13,13,13,13};

    @Test public void usefulMeansMoreThanEightyMillimetresPerSecond(){
        PaddlerMemory m=new PaddlerMemory(5);
        assertFalse(m.reward(1680,1600,.7));
        assertEquals(0,m.experience,0);
        assertTrue(m.reward(1700,1600,.7));
        assertEquals(.0595,m.experience,1e-10);
        m.experience=.25;
        m.reward(1700,1600,1);
        assertEquals(.3025,m.experience,1e-10);
        PaddlerMemory g=new PaddlerMemory(6);
        g.experience=.25;
        g.reward(1700,1600,1);
        assertEquals(.28,g.experience,1e-10);
    }

    @Test public void oldCorrectionFadesWithMeasuredDriftAfterRepair(){
        for(int sign:new int[]{1,-1}){
            PaddlerMemory m=new PaddlerMemory(1);
            for(int i=0;i<200;i++)m.observeDrift(sign*.4);
            assertEquals(sign*.4,m.bias(),1e-9);
            for(double b:new double[]{.2375,.1515625,.1044921875,.0773681640625}){
                m.observeDrift(0);
                assertEquals(sign*b,m.bias(),1e-8);
            }
            assertTrue(Math.abs(m.bias())<.10);
        }
    }

    @Test public void baselineIsLocalToTheSideAndComparableConditions(){
        PaddlerMemory m=assistance.memory(0);
        PaddlerMemory.View v=new PaddlerMemory.View();
        for(int speed:new int[]{1400,1500,1600})m.record(v,0,0,speed,0,false);
        v.speed=.21;
        for(int i=0;i<10;i++)assertFalse(m.predict(v,0,true));
        v.speed=0;
        v.orders=4;
        assertFalse(m.predict(v,0,true));
        v.orders=0;
        assertFalse(m.predict(v,1,true));
        for(int i=0;i<7;i++)assertFalse(m.predict(v,0,true));
        assertTrue(m.predict(v,0,true));
        assertEquals(1600,m.control);
        m.record(v,0,1,1650,0,true);
        assertFalse(m.predict(v,0,true));
        assertNotSame(m,new CrewInitiative().memory(0));
    }

    private int offer(int t){
        return assistance.choose(t,crew,63,true,1.5,0,0,12,t*.025,0,delay);
    }
    private int coast(){
        for(int t=0;t<650;t++){
            assertEquals(-1,offer(t));
            if(assistance.pending()>=0)return t;
            assistance.finish(t+1,crew,(t+1)*.025,0,0,false);
        }
        fail("No first trial");return -1;
    }
    @Test public void captainCanCancelOnTheDueTick(){
        int t=coast();
        assertEquals(0,assistance.pending());
        for(int i=1;i<13;i++)assertEquals(-1,offer(t+i));
        assistance.command(0,1);
        assertEquals(-1,offer(t+13));
        assertEquals(-1,assistance.pending());
        assertEquals(0,assistance.attempts);
    }
    @Test public void onlyOneAwardAfterACompletedUninterruptedTrial(){
        int t=coast()+13;
        assertEquals(0,offer(t));
        assistance.launched(true,.70);
        assertTrue(assistance.acting(0));
        for(int i=1;i<=156;i++){
            assertEquals(0,assistance.successes);
            assistance.finish(t+i,crew,t*.025+1.7*i/60,0,i<48?1:0,false);
        }
        assertEquals(1,assistance.successes);
        assistance.finish(t+157,crew,1000,0,0,false);
        assertEquals(1,assistance.successes);
        assertEquals(.05*1.15*.85,assistance.memory(0).experience,1e-10);
        assertEquals(0,assistance.memory(1).experience,0);
    }
    @Test public void aCollisionInvalidatesAnOtherwiseFastTrial(){
        int t=coast()+13;
        assertEquals(0,offer(t));
        assistance.launched(true,.70);
        assistance.finish(t+33,crew,50,0,0,true);
        assistance.finish(t+156,crew,1000,0,0,false);
        assertEquals(0,assistance.successes);
        assertEquals(0,assistance.memory(0).experience,0);
    }
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    @Test public void neutralHelmAllowsLearningButExplicitRestSuspendsIt()throws Exception{
        Fleet f=new Fleet(Fleet.BOB,1,crew,asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null);
        MatchOrders q=f.orders[0];
        for(int i=0;i<60*78;i++)f.step(false);
        assertTrue(q.initiative.attempts>0);
        assertTrue(q.initiative.successes>0);
        for(int i=0;i<6;i++)assertEquals(0,q.effort(i).completedOrders());
        int n=q.initiative.attempts;
        q.drift(f.races[0].boat);
        for(int i=0;i<60*22;i++)f.step(false);
        assertTrue(q.enjoying);
        assertEquals(n,q.initiative.attempts);
        f.races[0].command(8,false);
        assertFalse(q.enjoying);
    }
}
