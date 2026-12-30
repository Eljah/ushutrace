package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class RiverSightTest {
    // World creation can sound the channel. Once navigation starts, any depth
    // query or velocity sample behind a headland fails the test.
    private static final class Channel implements Flow {
        boolean guard,headland;
        int samples;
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
            if(guard&&s!=0)fail("Cross current away from the boat");
            return drift;
        }
        public double vy(double x,double s){
            if(guard){
                if(headland&&s>=7||s>42||x<left(s)||x>right(s))fail("Invisible current");
                samples++;
            }
            return speed;
        }
    }

    @Test public void noReadingOverLandOrOutsideTheVisualRange(){
        Channel water=new Channel();
        Race r=new Race(water);
        r.boat.reset(0,0);
        water.headland=water.guard=true;
        assertEquals(RiverSight.UNKNOWN,RiverSight.foam(r,0,9));
        assertEquals(RiverSight.UNKNOWN,RiverSight.foam(r,-11,2));
        assertEquals(RiverSight.UNKNOWN,RiverSight.foam(r,0,43));
        assertEquals(0,water.samples);
        assertTrue(RiverSight.look(r)<8);
        assertEquals(RiverSight.MEDIUM,RiverSight.foam(r,0,2));
        assertEquals(1,water.samples);
    }

    @Test public void onlyThreeSurfaceSpeedsAndThreeLocalDirections(){
        Channel water=new Channel();
        Race r=new Race(water);
        r.boat.reset(0,0);
        water.guard=true;
        for(double v:new double[]{.45,.5,.84}){
            water.speed=v;
            assertEquals(RiverSight.MEDIUM,RiverSight.foam(r,0,9));
        }
        water.speed=.44;
        assertEquals(RiverSight.SLOW,RiverSight.foam(r,0,9));
        water.speed=.85;
        assertEquals(RiverSight.FAST,RiverSight.foam(r,0,9));
        assertEquals(0,RiverSight.cross(r),0);
        water.drift=-.07;
        assertEquals(-.1,RiverSight.cross(r),0);
        water.drift=.35;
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
            w.speed=i==0?.46:.82;
            Race r=f.races[i]=new Race(w);
            r.fleet=f;r.slot=i;r.boat.reset(0,0);
            r.gaps=new TreeGap[]{new TreeGap(w,16,1,7,0,false,true)};
            w.guard=true;
            new Pilot().steer(r);
            assertTrue(f.helm(i).bearing()>0);
            assertEquals(f.helm(0).bearing(),f.helm(i).bearing(),0);
            assertEquals(0,f.orders[i].sequence);
            for(int j=0;j<6;j++)assertFalse(r.boat.stroking(j));
            assertEquals(1,w.samples);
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
        assertEquals(0,water.samples);
        water.headland=false;
        assertTrue(pass.steer(chaser,pilot));
        assertEquals(2,water.samples);
        water.headland=true;
        assertFalse(pass.steer(chaser,pilot));
        assertEquals(2,water.samples);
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
