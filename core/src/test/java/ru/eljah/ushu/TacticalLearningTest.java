package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.Snapshot;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class TacticalLearningTest {
    private final int[] delays={13,13,13,13,13,13};
    private final Crew crew=new Crew(0);

    @Test public void sameTrafficOffersThreeDifferentDecisions(){
        CaptainStyle slow=CaptainStyle.CAUTIOUS,fast=CaptainStyle.DARING;
        assertTrue(slow.horizon>fast.horizon);
        assertEquals(0,TrafficForecast.decide(slow,1,.4,.45,.8,0,.9));
        assertEquals(-1,TrafficForecast.decide(fast,1,.4,.45,.8,0,.9));
        assertEquals(1,TrafficForecast.decide(fast,1,.4,.85,.1,0,.9));
        assertEquals(0,TrafficForecast.decide(fast,Double.NEGATIVE_INFINITY,
                Double.NEGATIVE_INFINITY,0,0,1,4));
    }

    @Test public void repairDependsOnRemainingDistanceAndRisk(){
        double widened=Boat.BEAM+.16;
        assertFalse(CaptainStyle.CAUTIOUS.repair(widened,400,false));
        assertTrue(CaptainStyle.CAUTIOUS.repair(widened,3000,false));
        assertFalse(CaptainStyle.DARING.repair(widened,3000,false));
        assertTrue(CaptainStyle.DARING.repair(widened,100,true));
        assertFalse(CaptainStyle.DARING.repair(Boat.BEAM,40000,true));
    }

    @Test public void aFouledLineMovesTheAimAwayAndACleanPassRefinesIt(){
        PassageBook book=new PassageBook();
        book.record(1,.36,false);
        assertEquals(-.18,book.learned(1,1),1e-8);
        assertEquals(0,book.learned(2,1),0);
        assertEquals(-.035,book.learned(1,.1),1e-8);
        book.record(1,-.10,true);
        assertEquals(-.16,book.learned(1,1),1e-8);
        Snapshot snap=new Snapshot();
        book.snapshot(snap);
        PassageBook restored=new PassageBook();
        Snapshot input=new Snapshot(snap.encode());
        restored.snapshot(input);input.end();
        assertEquals(book.learned(1,1),restored.learned(1,1),0);
    }

    private void sight(CrewInitiative a,int kind){
        a.objective(kind,9,1,6,0);
    }
    // Repeated six-metre approaches. The first three runs give a baseline of
    // 1 m/s. A commanded stroke in the next three gives 1.2 m/s.
    private int learn(CrewInitiative a,int kind){
        for(int i=0;i<6;i++){
            int t=i*390;
            sight(a,kind);
            assertEquals(-1,a.choose(t,crew,0,true,1,0,0,12,0,0,delays));
            if(i>=3)a.stroke(0,1);
            if(kind==Maneuver.GAP)a.exited();else a.landed(9);
            a.finish(t+(i<3?360:300),crew,6,0,0,false);
        }
        assertEquals(0,a.successes);
        assertEquals(0,a.memory(0).experience,0);
        int time=6*390;
        for(int i=0;i<8;i++){
            sight(a,kind);
            assertEquals(-1,a.choose(time,crew,1,true,1,0,0,12,0,0,delays));
            if(a.pending()==0)return time;
            time+=39;
        }
        fail("No proposal despite six comparable approaches");return -1;
    }
    private void launch(CrewInitiative a,int when){
        assertEquals(0,a.choose(when,crew,1,true,1,0,0,12,0,0,delays));
        a.launched(true,.7);
        a.finish(when+156,crew,5,0,0,false);
        assertEquals(0,a.successes);
    }
    private CrewInitiative restore(CrewInitiative a){
        Snapshot snap=new Snapshot();a.snapshot(snap);
        CrewInitiative copy=new CrewInitiative();
        Snapshot input=new Snapshot(snap.encode());
        copy.snapshot(input);input.end();
        return copy;
    }
    @Test public void pendingProposalAndConfirmedFinishSurviveCheckpoint(){
        for(int kind:new int[]{Maneuver.GAP,Maneuver.LAND}){
            CrewInitiative a=new CrewInitiative();
            int launch=learn(a,kind)+13;
            a=restore(a);
            launch(a,launch);
            a=restore(a);
            if(kind==Maneuver.GAP)a.exited();else a.landed(9);
            a.finish(launch+300,crew,6,0,0,false);
            assertEquals(1,a.successes);
            assertTrue(a.memory(0).experience>0);
            assertFalse(a.confirmed());
        }
    }
    @Test public void missedBerthAndInterruptedPassNeverGiveExperience(){
        for(int kind:new int[]{Maneuver.GAP,Maneuver.LAND}){
            CrewInitiative a=new CrewInitiative();
            int launch=learn(a,kind)+13;
            launch(a,launch);
            if(kind==Maneuver.GAP)a.exited();else a.landed(10);
            a.finish(launch+210,crew,7,0,0,true);
            assertEquals(0,a.successes);
            assertEquals(0,a.memory(0).experience,0);
        }
    }
    @Test public void swappingPaddlersInvalidatesAProposalAndPreservesTheirOwnPractice(){
        CrewInitiative a=new CrewInitiative();
        int launch=learn(a,Maneuver.GAP)+13;
        PaddlerMemory person=a.memory(0);
        crew.choose(0,1);
        assertEquals(-1,a.choose(launch,crew,1,true,1,0,0,12,0,0,delays));
        assertEquals(-1,a.pending());
        assertSame(person,a.memory(crew.seats[1]));
        assertNotSame(person,a.memory(crew.seats[0]));
        assertNotSame(person,new CrewInitiative().memory(0));
        assertEquals(0,a.attempts);
    }

    @Test public void observedDriftTriggersCorrectionThenFadesWhenTheOtherPaddleReturns(){
        for(int side=0;side<2;side++){
            PaddlerMemory m=new PaddlerMemory(side);
            PaddlerMemory.View v=new PaddlerMemory.View();
            double drift=side==0?.4:-.4;
            for(int i=0;i<40;i++)m.record(v,side,0,1200,drift,false);
            m.ready=1;
            assertFalse(m.predict(v,side,false));
            for(int i=0;i<3;i++){
                m.record(v,side,0,1200,0,false);
                assertFalse(m.predict(v,side,false));
            }
            m.record(v,side,0,1200,0,false);
            assertTrue(m.predict(v,side,false));
        }
    }
    @Test public void aTurnSelectsThePaddleThatStraightensTheBow(){
        for(int seat=0;seat<2;seat++){
            PaddlerMemory m=new PaddlerMemory(seat);
            PaddlerMemory.View v=new PaddlerMemory.View();
            v.task=Maneuver.TURN;v.speed=1;v.heading=.32;
            for(int i=0;i<3;i++)m.record(v,seat,0,1100,0,false);
            m.ready=1;
            assertEquals(seat==1,m.predict(v,seat,false));
        }
    }
    private static double measuredDrift(Boat boat,boolean missing){
        // Repeat from the same pose. Reset keeps the actual shape of the tubes.
        boat.reset(0,0);
        boat.vy=1.5;
        double start=0;
        for(int tick=0;tick<300+PaddlerMemory.WINDOW;tick++){
            if(tick==300)start=boat.x;
            if(tick%65==0)for(int i=0;i<6;i++)if(!missing||i!=1)boat.stroke(i,false);
            boat.step(Fleet.DT,null);
        }
        return (boat.x-start)*60/PaddlerMemory.WINDOW;
    }
    @Test public void newStrokeObservationsReplaceBiasAfterRepairOrACrewMemberReturns(){
        Flow straight=new Flow(){
            public double center(double s){return 0;}
            public double left(double s){return -20;}
            public double right(double s){return 20;}
            public double width(double s){return 40;}
            public double distance(double s){return s;}
            public double depth(double east,double north){return 5;}
            public double vx(double east,double north){return 0;}
            public double vy(double east,double north){return .5;}
        };
        for(boolean missing:new boolean[]{true,false}){
            Boat b=new Boat(straight,true);
            b.damage.enable();
            if(!missing){
                // A physical impact on the starboard tube.
                double dt=Fleet.DT/2;
                b.damage.beginTick();
                b.beginStep(dt,null);
                b.vx=5;b.vy=0;
                b.block(b.worldX(.92,1,.1),b.worldY(.92,1,.1),b.z,-1,0,.01,dt);
                b.endStep(dt);
                assertTrue(b.damage.beam()>Boat.BEAM);
            }
            PaddlerMemory memory=new PaddlerMemory(0);
            PaddlerMemory.View v=new PaddlerMemory.View();
            v.orders=PaddlerMemory.ALL_FORWARD;
            double before=measuredDrift(b,missing);
            for(int i=0;i<20;i++)memory.record(v,0,1,1500,before,false);
            double learned=memory.bias();
            if(!missing)b.damage.repair();
            double after=measuredDrift(b,false);
            assertTrue(before>after+.003);
            assertEquals(learned,memory.bias(),0);
            for(int i=0;i<6;i++)memory.record(v,0,1,1500,after,false);
            assertTrue(Math.abs(memory.bias()-after)<.2*Math.abs(learned-after));
        }
    }

    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    @Test public void repeatedGroundingKeepsDetourOnlyAroundTheSameShoal()throws Exception{
        Fleet f=new Fleet(Fleet.RIVER,1,crew,asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,true);
        Race r=f.races[1];
        r.startAt(f.crews[1],48490);
        Pilot pilot=new Pilot();
        pilot.stranded(r);
        assertFalse(pilot.detour(r));
        r.station+=2;
        pilot.stranded(r);
        r.station-=19; // Relaunch upstream of the same shoal.
        assertTrue(pilot.detour(r));
        Snapshot save=new Snapshot();
        pilot.snapshot(save,r.river);
        Pilot restored=new Pilot();
        Snapshot input=new Snapshot(save.encode());
        restored.snapshot(input,r.river);input.end();
        r.station=48516;
        assertTrue(restored.detour(r));
        r.station=48517;
        assertFalse(restored.detour(r));
        r.startAt(f.crews[1],48600);
        restored.stranded(r);
        assertFalse(restored.detour(r));
    }
    @Test public void twoCrewsExchangeStartingSlotsAndCanStillCompleteTheRace()throws Exception{
        for(boolean swap:new boolean[]{false,true}){
            Fleet f=new Fleet(Fleet.BOB,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                    new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,true);
            int n=swap?0:1;
            Crew alt=f.crews[n];
            for(int seat=0;seat<6;seat++){
                alt.choose(seat,seat+2);
                Crew.Friend p=alt.at(seat);
                f.races[n].boat.setCrew(seat,p.kg,.01*p.power,.01*p.skill);
            }
            assertNotEquals(f.crews[0].seats[0],f.crews[1].seats[0]);
            for(int i=0;i<240*60&&(!f.moored(0)||!f.moored(1));i++)f.step(true);
            assertTrue(f.moored(0)&&f.moored(1));
            assertEquals(3,f.rank(0)+f.rank(1));
        }
    }
}
