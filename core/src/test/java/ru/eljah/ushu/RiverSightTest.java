package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class RiverSightTest {
    // Only physics can sample the flow. Fail on any reading during navigation,
    // including directly under the boat and in the visible part of the channel.
    private static final class Channel implements Flow {
        boolean guard,headland;
        double speed=.6,drift=.01,depth=2;
        public double left(double s){return headland&&s>=4&&s<7?2:-9;}
        public double right(double s){return 9;}
        public double center(double s){return (left(s)+right(s))*.5;}
        public double width(double s){return right(s)-left(s);}
        public double distance(double s){return s;}
        public double depth(double x,double s){
            if(guard)fail("A helmsman read the hidden bed");
            return depth;
        }
        public double vx(double x,double s){
            if(guard)fail("A helmsman read cross current");
            return drift;
        }
        public double vy(double x,double s){
            if(guard)fail("A helmsman read current speed");
            return speed;
        }
    }

    @Test public void noReadingOverLandOrOutsideTheVisualRange(){
        Channel water=new Channel();
        Race r=new Race(water);
        r.boat.reset(0,0);
        water.headland=water.guard=true;
        assertFalse(RiverSight.visible(r,0,9));
        assertFalse(RiverSight.visible(r,-11,2));
        assertFalse(RiverSight.visible(r,0,43));
        assertTrue(RiverSight.look(r)<8);
        assertTrue(RiverSight.visible(r,0,2));
    }

    @Test public void onlyTheHullCanRevealSideSlip(){
        Channel water=new Channel();
        Race r=new Race(water);
        r.boat.reset(0,0);
        water.guard=true;
        water.drift=.35;
        assertEquals(0,RiverSight.cross(r),0);
        r.boat.vx=-.07;
        assertEquals(-.1,RiverSight.cross(r),0);
        r.boat.vx=.35;
        assertEquals(.1,RiverSight.cross(r),0);
    }

    @Test public void sameVisibleCuesGiveTheSameBearingButNeverFireAPaddle()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        Fleet f=new Fleet(Fleet.BENDS,1,new Crew(0),map,null,null,null,null,true);
        Channel[] water={new Channel(),new Channel()};
        f.applying=true;
        for(int i=0;i<2;i++){
            Channel w=water[i];
            w.depth=i==0?.4:3;
            w.speed=i==0?.15:2.3;
            Race r=f.races[i]=new Race(w);
            r.fleet=f;r.slot=i;r.boat.reset(0,0);
            r.gaps=new TreeGap[]{new TreeGap(w,16,1,7,0,false,true)};
            // Same hull motion, very different hidden water. Even a trained
            // skipper must not get a speed reading or use one to aim.
            r.boat.vx=0;r.boat.vy=.8;
            w.guard=true;
            Pilot pilot=new Pilot();
            for(int n=0;n<200;n++){
                pilot.book.record(n%8,.05,true);
                pilot.book.observe(r);
                pilot.steer(r);
            }
            assertTrue(f.helm(i).bearing()>0);
            assertEquals(f.helm(0).bearing(),f.helm(i).bearing(),0);
            assertEquals(0,f.orders[i].sequence);
            for(int j=0;j<6;j++)assertFalse(r.boat.stroking(j));
        }
    }

    @Test public void passingOnlyUsesVisibleWaterAndNeighbours()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        Fleet f=new Fleet(Fleet.BENDS,1,new Crew(0),map,null,null,null,null,true);
        Channel water=new Channel();
        for(int i=0;i<2;i++){
            Race r=f.races[i]=new Race(water);
            r.fleet=f;r.slot=i;r.gaps=new TreeGap[0];
            r.boat.reset(r.station=9*i,0);
        }
        Race chaser=f.races[0];
        water.guard=water.headland=true;
        Passing pass=new Passing();
        Pilot pilot=new Pilot();
        assertFalse(pass.steer(chaser,pilot));
        water.headland=false;
        assertTrue(pass.steer(chaser,pilot));
        water.headland=true;
        assertFalse(pass.steer(chaser,pilot));
    }

    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }

    @Test public void aClearReachAllowsInitiativeUntilARivalCloses()throws Exception{
        Fleet f=new Fleet(Fleet.RIVER,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),
                new String(asset("flood.json"),"UTF-8"),true);
        Race r=f.races[1],player=f.races[0];
        MatchOrders q=f.orders[1];
        int lastOrder=0;
        while(f.tick<200*60&&q.initiative.successes==0){
            int previous=q.sequence;
            f.step(false);
            if(q.sequence!=previous)lastOrder=f.tick;
        }
        assertTrue(q.initiative.attempts>0);
        assertTrue(q.initiative.successes>0);
        assertTrue(f.tick>120*60&&f.tick-lastOrder>8*60);
        assertEquals(0,r.rescues);
        assertFalse(RiverSight.sees(r,player));

        // A visible boat ends the pause on the very next helm decision.
        player.boat.reset(player.station=r.station-10,0);
        assertTrue(RiverSight.sees(r,player));
        int previous=q.sequence;
        for(int i=0;i<6;i++)f.step(false);
        assertTrue(q.sequence>previous);
    }
}
