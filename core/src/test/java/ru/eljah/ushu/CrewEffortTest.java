package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CrewEffortTest {
    private static void run(CrewEffort person,double watts,int seconds){
        for(int i=0;i<60*seconds;i++)person.tick(watts/60);
    }

    @Test public void onePowerAllowanceForSixtyTicksAndBothSubsteps(){
        CrewEffort person=new CrewEffort(0);
        assertEquals(2305,person.availableWork(),1e-10);
        assertEquals(1645,person.workToLimit(),1e-10);
        person.tick(60+45);
        assertEquals(2200,person.availableWork(),1e-10);
        assertEquals(1540,person.workToLimit(),1e-10);
        for(int i=0;i<58;i++)person.tick(0);
        assertEquals(1,person.reserve(),0);
        assertEquals(0,person.fatigue(),0);
        person.tick(person.workToLimit());
        assertEquals(.30,person.reserve(),1e-12);
        assertTrue(person.limited());
        assertEquals(0,person.workToLimit(),0);
        assertFalse(person.exhausted());
        assertEquals(person.criticalPower()+.30*person.capacity(),person.availableWork(),1e-10);
        run(person,0,1);
        assertTrue(person.reserve()>.30&&person.limited());
        run(person,0,60);
        assertTrue(person.reserve()>.60&&!person.limited());
    }

    @Test public void spentBudgetStaysAtZeroUntilRestoresEnoughReserve(){
        CrewEffort person=new CrewEffort(0);
        person.tick(person.availableWork());
        assertEquals(0,person.availableWork(),0);
        for(int i=0;i<59;i++)person.tick(0);
        assertEquals(0,person.reserve(),1e-12);
        assertTrue(person.exhausted());
        run(person,0,10);
        assertTrue(person.reserve()>.05&&person.exhausted());
        assertEquals(0,person.availableWork(),0);
        run(person,0,20);
        assertFalse(person.exhausted());
        assertTrue(person.limited());
        assertTrue(person.availableWork()>0);
    }

    @Test public void fatigueCanStopAndKeepStoppingSomeoneAboveTheReserveThreshold(){
        CrewEffort person=new CrewEffort(2);
        run(person,90,8000);
        run(person,person.criticalPower()+.935*person.capacity(),1);
        assertEquals(.065,person.reserve(),1e-12);
        assertTrue(person.fatigue()>.95&&person.exhausted());
        for(int i=0;i<60&&person.reserve()<.25;i++)run(person,0,1);
        assertTrue(person.reserve()>=.25&&person.fatigue()>.80);
        assertTrue(person.exhausted());
        run(person,0,10);
        assertTrue(person.fatigue()<=.80&&!person.exhausted());
    }

    @Test public void sprintAndDriftMatchBothRecoveryTimesInTheStudy(){
        CrewEffort person=new CrewEffort(5);
        run(person,350,6);
        int[] seconds={0,10,30,60,300,600};
        double[] reserves={.3316,.4660,.6109,.6967,.8478,.9298};
        double[] fatigue={.6687,.5344,.3896,.3039,.1529,.0710};
        int elapsed=0;
        for(int i=0;i<seconds.length;i++){
            while(elapsed<seconds[i]){
                double s=person.reserve(),f=person.fatigue(),w=person.capacity(),cp=person.criticalPower();
                run(person,0,1);
                assertTrue(person.reserve()>=s&&person.fatigue()<=f);
                assertTrue(person.capacity()>=w);
                assertEquals(cp,person.criticalPower(),0);
                elapsed++;
            }
            assertEquals(reserves[i],person.reserve(),.00005);
            assertEquals(fatigue[i],person.fatigue(),.00005);
        }
    }

    @Test public void onlyGradualFuelAbsorptionSeparatesTheThreeTwoHourRuns(){
        double[] cp80={99.60,100.35,101.17},cp120={96.90,98.02,101.05};
        double[] fatigue={.2591,.2505,.2274};
        for(int i=0;i<3;i++){
            CrewEffort person=new CrewEffort(1);
            run(person,90,3600);
            if(i==1)person.snack();
            if(i==2)person.lunch();
            assertEquals(100.95,person.criticalPower(),1e-9);
            run(person,90,1200);
            assertEquals(cp80[i],person.criticalPower(),.005);
            run(person,90,2400);
            assertEquals(cp120[i],person.criticalPower(),.005);
            assertEquals(fatigue[i],person.fatigue(),.00005);
            assertEquals(1,person.reserve(),0);
            assertEquals(2200*(1-.23*90/105),person.capacity(),1e-8);
        }
    }

    @Test public void ordersTrainResponsePerPersonAndDropOnlyAffectsAddedDelay(){
        CrewEffort zilya=new CrewEffort(5),ildar=new CrewEffort(4),otherCrew=new CrewEffort(5);
        assertEquals(11,zilya.delayTicks());
        assertEquals(20,ildar.delayTicks());
        run(zilya,1865,1);
        run(ildar,1865,1);
        assertEquals(zilya.fatigue(),ildar.fatigue(),0);
        assertEquals(15,zilya.delayTicks(.35));
        assertEquals(26,ildar.delayTicks(.35));
        assertEquals(zilya.delayTicks(),zilya.delayTicks(1));
        assertEquals(0,zilya.completedOrders());
        for(int i=0;i<400;i++)zilya.completedOrder();
        assertEquals(400,zilya.completedOrders());
        assertEquals(1-.06*(1+1/Math.E),zilya.response(),1e-12);
        assertTrue(zilya.delayTicks(.35)<15);
        assertEquals(0,otherCrew.completedOrders());
        assertEquals(.88,otherCrew.response(),0);
        assertEquals(1,otherCrew.reserve(),0);
    }

    @Test public void practiceSpeedsUpEveryoneWithoutErasingIndividualTiming(){
        int[] fresh={13,14,22,15,20,11,21,13,15};
        int fastest=Integer.MAX_VALUE,slowest=0;
        for(int i=0;i<Crew.TEAM.length;i++){
            CrewEffort p=new CrewEffort(i);
            assertEquals(Crew.TEAM[i].name,fresh[i],p.delayTicks());
            for(int n=0;n<8000;n++)p.completedOrder();
            assertTrue(p.delayTicks()<fresh[i]);
            fastest=Math.min(fastest,p.delayTicks());
            slowest=Math.max(slowest,p.delayTicks());
        }
        assertTrue(slowest-fastest>=5);
    }
}
