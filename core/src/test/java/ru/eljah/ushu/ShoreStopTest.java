package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class ShoreStopTest {
    private static final int SITE=-105693;

    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }

    private static Fleet race()throws Exception{
        return new Fleet(Fleet.BOB,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null);
    }

    private static void step(Fleet f,int ticks){
        for(int i=0;i<ticks;i++)f.step(false);
    }

    private static void impact(Boat b){
        double dt=Fleet.DT/2;
        b.damage.beginTick();
        b.beginStep(dt,null);
        b.vx=3;
        b.vy=0;
        b.block(b.x,b.y,b.z,-1,0,.01,dt);
        b.endStep(dt);
        assertTrue(b.damage.repairSeconds()>50);
        assertTrue(b.damage.beam()>Boat.BEAM);
    }

    private static void dock(Fleet f){
        Race r=f.races[0];
        double station=-SITE-r.river.origin();
        assertTrue(r.boat.tryPlace(station,r.river.left(station)+2.8-r.river.center(station)));
        r.station=station;
        r.boat.vx=r.boat.vy=0;
        ShoreStop s=f.stops[0];
        assertEquals(SITE,s.nearest(r));
        s.toggle(f,0);
        assertTrue(s.approaching());
        step(f,23);
        assertFalse(f.ashore(0));
        step(f,1);
        assertTrue(f.ashore(0));
        assertFalse(f.moored(0));
        assertTrue(f.orders[0].ashore);
        assertFalse(f.orders[0].add(MatchOrders.FORWARD,8));
        assertFalse(f.orders[0].add(MatchOrders.RESCUE,0));
        assertTrue(f.free(0));
        assertEquals(station,r.station,0);
        for(int i=0;i<6;i++)assertEquals(CrewLife.PACK,f.orders[0].life(i).action());
    }

    @Test public void surveyedClearingsKeepTheSideAndAreIndependentOfOvernightPitches(){
        int last=0;
        for(int site:ShoreSites.AT){
            int at=Math.abs(site);
            assertTrue(at>last);
            assertEquals(site,ShoreSites.next(at));
            assertEquals(1,ShoreSites.cover(at,Integer.signum(site)),0);
            assertEquals(0,ShoreSites.cover(at,-Integer.signum(site)),0);
            last=at;
        }
        assertEquals(0,ShoreSites.next(last+1));
        assertEquals(SITE,ShoreSites.next(105655));
        assertEquals(-98701,ShoreSites.next(98695));
    }

    @Test public void cancelAndRescueKeepDamageAndTimeUntilAFullRepair()throws Exception{
        Fleet f=race();
        Race r=f.races[0],rival=f.races[1];
        ShoreStop s=f.stops[0];
        s.toggle(f,0);
        assertFalse(s.approaching());
        impact(r.boat);
        s.toggle(f,0);
        assertTrue(s.approaching());
        s.toggle(f,0);
        assertFalse(s.approaching());
        dock(f);
        double left=r.boat.damage.level(0),right=r.boat.damage.level(1);
        int cost=r.boat.damage.repairSeconds();
        assertEquals(cost,s.seconds());
        step(f,60);
        s.toggle(f,0);
        assertFalse(f.ashore(0));
        assertFalse(f.orders[0].ashore);
        assertEquals(left,r.boat.damage.level(0),0);
        assertEquals(right,r.boat.damage.level(1),0);
        assertEquals(84*Fleet.DT,r.time,1e-9);
        r.rescue();
        f.step(false);
        assertEquals(1,r.rescues);
        assertEquals(left,r.boat.damage.level(0),1e-10);
        assertEquals(right,r.boat.damage.level(1),1e-10);

        dock(f);
        double start=r.time,other=rival.station;
        cost=r.boat.damage.repairSeconds();
        step(f,cost*60-1);
        assertTrue(f.ashore(0));
        assertEquals(1,s.seconds());
        assertTrue(r.boat.damage.repairSeconds()>0);
        assertTrue(rival.station>other+10);
        f.step(false);
        assertFalse(f.ashore(0));
        assertEquals(start+cost,r.time,1e-8);
        assertEquals(0,r.boat.damage.repairSeconds());
        assertEquals(Boat.BEAM,r.boat.damage.beam(),1e-9);
        assertFalse(f.orders[0].ashore);
    }

    @Test public void lunchRequiresThirtySixMealMinutesAndCostsSixtySeconds()throws Exception{
        Fleet f=race();
        ShoreStop s=f.stops[0];
        // Advance the needs clock up to the threshold without rowing for 3,272 s.
        s.check(f,0,35.5);
        assertFalse(s.meal());
        s.check(f,0,.5);
        assertTrue(s.meal());
        MatchOrders q=f.orders[0];
        for(int i=0;i<6;i++)q.life(i).tick(q.effort(i),Weather.SUN,false,60,false,false);
        dock(f);
        assertTrue(s.eating());
        assertEquals(60,s.seconds());
        step(f,3599);
        assertTrue(f.ashore(0));
        assertTrue(q.life(0).bigHunger());
        f.step(false);
        assertFalse(f.ashore(0));
        assertFalse(s.meal());
        assertEquals(60.4,f.races[0].time,1e-8);
        for(int i=0;i<6;i++){
            CrewLife p=q.life(i);
            assertEquals(0,p.hunger()+p.mealHunger()+p.satiety(),0);
            assertEquals(3,p.snacks());
        }
        s.check(f,0,40);
        assertFalse(s.meal());
        f.step(false);
        assertEquals(0,q.life(0).mealHunger(),0);
        assertTrue(q.life(0).hunger()>0);
    }

    @Test public void aStalledApproachEventuallyReturnsControlToTheRoutePilot()throws Exception{
        Fleet f=race();
        Race r=f.races[0];
        ShoreStop stop=f.stops[0];
        stop.check(f,0,36);
        double s=-SITE-r.river.origin()-5;
        r.boat.reset(r.station=s,0);
        r.boat.vx=r.boat.vy=0;
        assertTrue(stop.steer(f,0,true));
        f.tick=60*10;
        assertFalse(stop.steer(f,0,true));
        assertFalse(stop.approaching());
    }

    @Test public void twoLineupsCanReachTheLastLunchAcrossTheWideIlet()throws Exception{
        for(int shift:new int[]{0,3}){
            Crew crew=new Crew(0);
            for(int seat=0;seat<6;seat++)crew.choose(seat,seat+shift);
            Fleet f=new Fleet(Fleet.RIVER,1,crew,asset("yushut.bin"),asset("ilet.bin"),
                    new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,
                    true,Weather.SUN,51+shift*7919,true,false,null);
            f.startTour();
            f.races[1].done=true;
            f.nextDay(0);
            f.nextDay(0);
            Race r=f.races[0];
            double shore=ThreeDays.LAST_MEAL[2]-r.river.origin();
            assertTrue(r.river.width(shore)>80);
            // First crew starts upstream. The second has just missed lunch.
            r.startAt(crew,shore+(shift==0?-50:5));
            f.step(true);
            if(shift!=0){
                assertEquals(1,f.tour.missed[0]);
                assertTrue(r.station<=shore-30);
            }
            while(f.tick<180*60&&!f.ashore(0))f.step(true);
            assertTrue("lineup "+shift,f.ashore(0)&&f.stops[0].eating());
            assertEquals(shore,r.station,0);
        }
    }

    @Test public void twoWetSetsCanBeDriedUnderShelterInRain()throws Exception{
        Fleet f=race();
        f.sky.set(Weather.RAIN);
        MatchOrders q=f.orders[0];
        CrewLife p=q.life(0);
        p.hit(240,0,false);
        for(int i=0;i<480+900+3600;i++)p.tick(q.effort(0),Weather.CLOUD,false,0,true,false);
        assertFalse(p.wet());
        p.hit(240,0,false);
        for(int i=0;i<480;i++)p.tick(q.effort(0),Weather.RAIN,false,0,false,false);
        assertTrue(p.needsDrying());
        dock(f);
        assertEquals(90,f.stops[0].seconds());
        step(f,5399);
        assertEquals(0,p.drySets());
        f.step(false);
        assertFalse(f.ashore(0));
        assertEquals(1,p.drySets());
        assertTrue(p.wet());
        assertFalse(p.needsDrying());
    }
}
