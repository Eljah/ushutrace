package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.HullContact;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class FleetTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private static Fleet fleet(int mode,int bots)throws Exception{
        return fleet(mode,bots,true);
    }
    private static Fleet fleet(int mode,int bots,boolean effort)throws Exception{
        return new Fleet(mode,bots,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),new String(asset("flood.json"),"UTF-8"),effort);
    }
    @Test public void allStartsFitEightAndEveryRivalHasOneUniform()throws Exception{
        for(int mode=0;mode<Fleet.KEYS.length;mode++){
            Fleet f=fleet(mode,7);
            for(int i=0;i<8;i++){
                Race r=f.races[i];
                if(mode==Fleet.RIVER)assertTrue(r.station>=0&&r.station<30);
                else if(f.landing())assertTrue(r.station>=f.start-48&&r.station<=f.start);
                else assertTrue(r.station<=f.start&&f.start-r.station<20);
                assertSame(f,r.fleet);
                for(int j=0;j<6;j++)assertSame(f.crews[i].outfit(0).jacket,f.crews[i].outfit(j).jacket);
                for(TreeGap g:r.gaps)if(g.first-5<=r.station&&g.last+5>=r.station)assertFalse(g.touches(r.boat));
            }
            for(int t=0;t<2;t++)f.step(false);
            assertEquals(0,f.collisions);
            assertTrue(f.races[0].time>0);
        }
    }
    @Test public void mochalishcheCrewsReallyCastOffInWaves()throws Exception{
        for(int bots:new int[]{1,2,3,4,5,6,7}){
            Fleet f=fleet(Fleet.RIVER,bots);
            assertEquals(0,f.tick);
            assertEquals(0,f.races[0].time,0);
            int early=0,late=0;
            double[] east=new double[bots+1],north=new double[bots+1],away=new double[bots+1];
            for(int i=0;i<=bots;i++){
                Race r=f.races[i];
                Boat b=r.boat;
                east[i]=b.x;north[i]=b.y;
                double fromBank=r.river.offset(b.x,b.y,r.station)-r.river.left(r.station);
                if(i==0||f.onBank(i)){
                    assertEquals(2.5,fromBank,.22);
                    assertEquals(0,b.vx*b.vx+b.vy*b.vy,0);
                    if(i>0){
                        assertTrue(r.station<f.start);
                        assertTrue(r.station<f.races[i-1].station);
                        assertEquals(90+120*(i-2),f.depart[i]);
                        late++;
                    }
                }else{
                    early++;
                    assertTrue(r.station>f.start&&r.station-f.start<Boat.LENGTH&&fromBank>4);
                    assertEquals(f.launchAge(i)*Fleet.DT,r.time,1.e-5);
                    assertTrue(b.vx*b.vx+b.vy*b.vy>.005);
                    assertTrue(f.orders[i].sequence>0);
                    assertTrue(f.orders[i].effort(0).completedOrders()>0);
                    assertTrue(f.orders[i].effort(0).fatigue()>0);
                }
            }
            assertEquals(1,early);
            assertEquals(early+1,f.rank(0));
            if(bots==1)continue;
            assertEquals(bots-1,late);
            for(int t=0;t<26*60;t++){
                for(int i=1;i<=bots;i++)if(f.onBank(i)){
                    assertEquals(east[i],f.races[i].boat.x,0);
                    assertEquals(north[i],f.races[i].boat.y,0);
                    assertEquals(0,f.orders[i].sequence);
                    assertEquals(0,f.orders[i].effort(0).completedOrders());
                    assertEquals(1,f.orders[i].effort(0).reserve(),0);
                }
                f.step(true);
                // Once afloat, a novice can run onto the bank again.
                for(Race r:f.races){
                    double d=r.river.offset(r.boat.x,r.boat.y,r.station)-r.river.left(r.station);
                    away[r.slot]=Math.max(away[r.slot],d);
                }
                if(t==180&&bots>=3)assertTrue(!f.onBank(2)&&f.onBank(3));
            }
            for(int i=1;i<=bots;i++){
                Race r=f.races[i];
                assertFalse(f.onBank(i));
                assertTrue(f.orders[i].sequence>0);
                assertTrue("boat "+i+" did not leave shore",away[i]>4);
                assertEquals(0,r.rescues);
            }
        }
    }

    @Test public void aChaserCanPassUnderPowerForTheSamePitch()throws Exception{
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST}){
            for(boolean effort:new boolean[]{false,true})checkPass(mode,effort);
        }
    }
    private void checkPass(int mode,boolean effort)throws Exception{
        Fleet f=fleet(mode,3,effort);
        Race player=f.races[0],chaser=f.races[1];
        int pitch=f.goal(player);
        assertTrue(pitch>=0&&chaser.station<player.station-3);
        boolean alongside=false;
        for(int t=0;t<60*(effort?21:16)&&chaser.station<player.station+3;t++){
            // Give the pursuer a chance to pass a drifting human, then
            // let both novice captains compete under their own power.
            f.step(t>8*60);
            assertEquals(pitch,f.goal(chaser));
            assertEquals(pitch,f.goal(player));
            if(Math.abs(chaser.station-player.station)<.25){
                alongside=true;
                assertTrue(Math.hypot(chaser.boat.x-player.boat.x,chaser.boat.y-player.boat.y)>Boat.BEAM);
            }
        }
        assertTrue(alongside);
        assertTrue(chaser.station>=player.station+3);
        assertTrue(f.rank(1)<f.rank(0));
        assertEquals(0,chaser.rescues+player.rescues);
        assertTrue(f.free(pitch));
        if(!effort)return;
        // A novice captain paces the pass. It must cost real effort
        // but spending all the way down to the limiter is optional.
        double fatigue=0;
        for(int i=0;i<6;i++)fatigue+=f.orders[1].effort(i).fatigue();
        assertTrue(fatigue/6>.05);
        if(mode==Fleet.BOB){
            // After swapping control, allow up to a minute from the start for
            // a novice to complete the return pass (including a missed approach).
            while(f.tick<60*60&&player.station<chaser.station+3)f.stepMask(1);
            assertTrue(player.station>=chaser.station+3);
            assertEquals(0,chaser.rescues+player.rescues);
            assertTrue(f.free(pitch));
        }
    }

    @Test public void lateStarterCanCatchARestingCrewWithoutFatigue()throws Exception{
        checkLateStarter(false);
    }
    @Test public void lateStarterCanCatchTheRestingCrewOnOpenWater()throws Exception{
        checkLateStarter(true);
    }
    private void checkLateStarter(boolean effort)throws Exception{
        Fleet f=fleet(Fleet.RIVER,3,effort);
        Race player=f.races[0],late=f.races[2];
        assertTrue(f.onBank(late.slot));
        boolean behind=false,passed=false;
        for(int t=0;t<60*80&&!passed;t++){
            // A human or auto helm paddles for 30 s and then rests. A
            // later boat can pass in either mode without a starting bonus.
            if(effort&&t<60*30){
                if(t<135)player.command(8,true);
                else if(t<400){player.command(6,false);player.command(7,true);}
                else player.command(8,false);
            }
            f.step(!effort&&t<60*30);
            if(f.onBank(late.slot))continue;
            double lead=late.station-player.station;
            if(lead< -5)behind=true;
            if(behind&&lead>5)passed=true;
        }
        assertTrue(passed);
        assertEquals(0,player.rescues+late.rescues);
        assertEquals(0,f.goal(player));
        assertEquals(f.goal(player),f.goal(late));
    }

    @Test public void throughRaceVisitsBothCampsWithoutEndingTheTrip()throws Exception{
        Fleet f=fleet(Fleet.RIVER,1);
        Race r=f.races[0];
        assertFalse(f.landing());
        for(int pitch:new int[]{0,RouteSites.FIRST_FEST}){
            assertEquals(pitch,f.goal(r));
            double s=RouteSites.at(pitch)-r.river.origin();
            r.startAt(f.crews[0],s);
            assertTrue(r.boat.tryPlace(s,RouteSites.edge(r.river,pitch)+2.6-r.river.center(s)));
            for(int t=0;t<23;t++)f.step(false);
            assertTrue(f.free(pitch));
            f.step(false);
            assertFalse(f.free(pitch));
            assertFalse(f.target(0,pitch+1));
            assertTrue(f.target(1,pitch+1));
            assertFalse(r.done);
            assertFalse(f.moored(0));
        }
        assertEquals(-1,f.goal(r));
        assertEquals(f.finish-r.station,f.distance(0),.01);
        assertEquals(1,f.goal(f.races[1]));
    }

    @Test public void immutableInputsAndOneFixedTickForHumanAndRival()throws Exception{
        Fleet f=fleet(Fleet.BENDS,1);
        double[] a={1,1},b={.7,-.7};
        MatchOrders q=f.orders[0];
        assertTrue(q.offer(9,MatchOrders.PATH,0,a,b,2,.4));
        b[0]=b[1];
        assertFalse(q.offer(9,MatchOrders.PLANT,1,null,null,0,0));
        assertFalse(q.offer(10,MatchOrders.RUDDER,1,null,null,0,0));
        assertFalse(q.offer(11,MatchOrders.PATH,0,a,b,3,.2));
        assertFalse(f.races[0].boat.busy(0));
        // The ingress payload has been copied, then waits 13 ticks for the person.
        for(int i=0;i<13;i++){
            f.step(false);
            assertTrue(f.waiting(0));
            assertFalse(f.races[0].boat.busy(0));
        }
        f.step(false);
        assertTrue(f.races[0].boat.stroking(0));
        assertFalse(f.waiting(0));
        for(int i=0;i<12;i++)f.step(false);
        assertEquals(f.races[0].time,f.races[1].time,0);
        assertTrue(f.orders[1].sequence>0);
        assertEquals(26,f.tick);
    }
    @Test public void takingOverAndRelaunchingClearOnlyUnstartedOrders()throws Exception{
        Fleet f=fleet(Fleet.BOB,1);
        Race r=f.races[0];
        r.voiceCommand(8,false,1.26,1.72);
        for(int i=0;i<15;i++)f.step(false);
        assertTrue(r.boat.stroking(0));
        r.command(0,true);
        f.step(false);
        assertTrue(f.waiting(0));
        f.step(true);
        assertFalse(f.waiting(0));
        assertTrue(r.boat.stroking(0));
        for(int i=0;i<50;i++)f.step(false);
        CrewEffort person=f.orders[0].effort(0);
        assertEquals(1,person.completedOrders());
        double reserve=person.reserve();
        assertTrue(reserve<1);
        r.command(8,false);
        f.step(false);
        assertTrue(f.waiting(0));
        r.rescue();
        f.step(false);
        assertEquals(1,r.rescues);
        assertFalse(f.waiting(0));
        assertSame(person,f.orders[0].effort(0));
        assertEquals(reserve,person.reserve(),0);
        for(int i=0;i<20;i++)f.step(false);
        assertFalse(r.boat.busy(0));
        assertEquals(1,person.completedOrders());
    }

    @Test public void everyRivalUsesThePlayerPoolAndControlUsesTheOriginalSix()throws Exception{
        for(boolean effort:new boolean[]{true,false}){
            Fleet f=fleet(Fleet.BENDS,7,effort);
            int pool=0;
            for(int i=1;i<8;i++){
                int team=0;
                for(int id:f.crews[i].seats)team|=1<<id;
                assertEquals(6,Integer.bitCount(team));
                pool|=team;
            }
            assertEquals(effort?511:63,pool);
            f.races[0].command(8,false);
            f.step(false);
            assertEquals(effort,f.waiting(0));
            assertEquals(!effort,f.races[0].boat.stroking(0));
        }
    }

    @Test public void glancingBlowExchangesMomentumAndTurnsBothBoats(){
        Flow water=new Flow(){
            public double left(double s){return -20;}
            public double right(double s){return 20;}
            public double width(double s){return 40;}
            public double center(double s){return 0;}
            public double distance(double s){return s;}
            public double depth(double x,double y){return 2;}
            public double vx(double x,double y){return 0;}
            public double vy(double x,double y){return 0;}
        };
        Boat a=new Boat(water,true),b=new Boat(water,true);
        a.reset(20,0);b.reset(23.1,2.39);
        a.vx=1.7;b.vx=-.2;
        a.beginStep(1./120,null);b.beginStep(1./120,null);
        double before=a.mass()*a.vx+b.mass()*b.vx,side=a.mass()*a.vy+b.mass()*b.vy;
        double la=a.verticalMomentum(),lb=b.verticalMomentum();
        assertTrue(HullContact.solve(a,b,false,false,1./120));
        assertEquals(before,a.mass()*a.vx+b.mass()*b.vx,1e-8);
        assertEquals(side,a.mass()*a.vy+b.mass()*b.vy,1e-8);
        assertTrue(Math.abs(la-a.verticalMomentum())>1&&Math.abs(lb-b.verticalMomentum())>1);
        assertTrue(a.vx<1.6&&b.vx>0);
        b.beach(23.1,2.39,1);
        HullContact.solve(a,b,false,true,1./120);
        assertEquals(0,b.vx,0);
        assertEquals(0,b.verticalMomentum(),0);
    }
    @Test public void bothLandingRacesAwardEachSiteOnlyOnce()throws Exception{
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST}){
            Fleet f=fleet(mode,1);
            for(int t=0;t<60*160&&!both(f);t++)f.step(true);
            assertTrue("No landing in "+mode,both(f));
            assertNotEquals(f.races[0].station,f.races[1].station,5);
            assertEquals(3,f.rank(0)+f.rank(1));
            int used=0;
            for(int n=f.first;n<f.limit;n++)if(!f.free(n))used++;
            assertEquals(2,used);
        }
    }
    @Test public void fourRaftsCanUntangleAndFinishAfterTheCut()throws Exception{
        Fleet f=fleet(Fleet.JAM,3);
        for(int t=0;t<60*230;t++){
            f.step(true);
            int underway=0;
            for(Race r:f.races)if(!r.done)underway++;
            if(underway==0)break;
        }
        assertTrue(f.collisions>0);
        int places=0;
        for(int i=0;i<4;i++){
            assertTrue("Raft "+i+" stranded",f.races[i].done);
            places|=1<<f.rank(i);
        }
        assertEquals(30,places);
    }
    private boolean both(Fleet f){return f.moored(0)&&f.moored(1);}
}
