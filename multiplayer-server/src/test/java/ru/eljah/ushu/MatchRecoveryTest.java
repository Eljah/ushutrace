package ru.eljah.ushu;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static ru.eljah.ushu.MatchServerTest.until;
import static ru.eljah.ushu.OnlineWire.*;

public final class MatchRecoveryTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final int LAST=RouteSites.FIRST_FEST-1;

    private static void move(Race r,double s,double offset,double speed){
        r.boat.reset(r.station=s,offset);
        double heading=r.river.direction(s);
        r.boat.vx=Math.sin(heading)*speed;r.boat.vy=Math.cos(heading)*speed;
    }

    // Prepare a third-day fixture. Exercise actual lunch completion, but skip
    // the preceding legs and the real-time wait at shore.
    private static void lunch(Fleet f,int id,int time){
        Race r=f.races[id];
        if(time==0){
            int at=ThreeDays.LAST_MEAL[2],site=ShoreSites.next(at);
            double s=at-r.river.origin();
            double edge=site<0?r.river.left(s)+2.7:r.river.right(s)-2.7;
            f.depart[id]=0;f.day[id]=2;f.nextCamp[id]=f.limit;f.tour.meals[id]=2;
            move(r,s,edge-r.river.center(s),0);
        }
        if(time==1)f.stops[id].toggle(f,id);
        if(time==30){
            ShoreStop stop=f.stops[id];
            assertTrue(stop.eating());
            // Moving to day three preserves any damage from the real launch.
            // Skip exactly the combined stay, including a possible repair.
            int repair=r.boat.damage.repairSeconds();
            assertEquals(repair>0,stop.repairing());
            int remaining=60*(60+repair+(stop.drying()?90:0))-stop.elapsed();
            assertTrue(remaining>0);
            for(int j=1;j<remaining;j++)stop.waitAtBank(f,id);
            assertFalse(stop.ate());
            assertTrue(f.ashore(id));
            stop.waitAtBank(f,id);
            assertTrue(stop.ate());
            assertFalse(f.ashore(id));
            assertEquals(0,r.boat.damage.repairSeconds());
            assertEquals(3,f.tour.meals[id]);
            move(r,f.finish-40-id*12,0,0);
        }
    }
    private Path seed(boolean tour) throws Exception {
        Path dir=temp.newFolder().toPath();
        Fleet f=MatchServer.world(tour?Fleet.RIVER:Fleet.BOB,2);
        if(tour)f.startTour();
        int[] accepted=new int[2];
        try(MatchJournal log=new MatchJournal(dir.resolve("edge.race"),f,new byte[2][],accepted)){
            // A snapshot above the short-replay threshold. Put the leading
            // boat exactly one step from the event, then stop the simulation.
            while(f.tick<124){
                Writer w=new Writer(STEPS);w.number(f.tick);
                for(int i=0;i<BATCH;i++){
                    if(tour){
                        lunch(f,0,f.tick);lunch(f,1,f.tick-32);
                    }else if(f.tick==101){
                        Race r=f.races[0];
                        double s=RouteSites.at(LAST)-r.river.origin();
                        move(f.races[1],s-8,0,0);
                        move(r,s,RouteSites.edge(r.river,LAST)+2.7-r.river.center(s),0);
                    }
                    w.u8(0);w.u8(0);f.stepMask(0);
                }
                w.u8(0);log.commit(w.finish());
            }
            if(tour){
                move(f.races[0],f.finish-.005,0,2.2);
                move(f.races[1],f.finish-8,0,2.2);
                f.tour.elapsed[0]=20000;f.tour.elapsed[1]=18500;
            }else assertEquals(23,f.waited[0]);
            assertEquals(0,f.finishers);
            log.checkpoint(f,accepted);
        }
        return dir;
    }
    private static void snapshotOnly(MatchProbe p) throws Exception {
        long deadline=System.nanoTime()+20_000_000_000L;
        while(!p.game.ready()){
            if(System.nanoTime()>deadline)fail("No full snapshot");
            if(!p.receiveOne())Thread.sleep(2);
            assertNull(p.game.error);
        }
        assertTrue(p.fullBytes>0);
    }

    @Test public void suspendedTabReceivesFreshStateAndKeepsItsBoat() throws Exception {
        try(MatchServer server=new MatchServer("127.0.0.1",0,temp.newFolder().toPath(),1);
            MatchProbe p=new MatchProbe(server.port(),"stalled",Fleet.JAM,2)){
            until(p.game::ready,p);
            int slot=p.game.slot,bytes=p.fullBytes;
            p.command(DRIFT,0);
            until(()->p.game.acknowledged()==1,p);
            // The WebSocket stays open while the tab stops consuming events,
            // long enough for the substitute captain to take over.
            MatchRoom room=server.rooms.get("stalled");
            int resume=p.fleet.tick+416;
            until(()->room.published>=resume);
            assertTrue((room.auto&(1<<slot))!=0);
            // Allow only the first new credit. A fast loopback can otherwise
            // drain the whole backlog between server checks and legitimately
            // catch up without a snapshot.
            int firstCredit=(p.fleet.tick/16+1)*16;
            until(()->{
                if(p.fleet.tick>=firstCredit)return true;
                p.receiveOne();
                p.game.tick();
                assertNull(p.game.error);
                return false;
            });
            until(()->(room.auto&(1<<slot))==0);
            until(()->p.fullBytes>bytes&&p.fleet.tick>=resume&&p.game.ready(),p);
            assertEquals(slot,p.game.slot);
            assertEquals(1,p.game.acknowledged());
            p.command(DUCK,0);
            until(()->p.game.acknowledged()==2,p);
        }
    }

    @Test public void aSlowRenderLoopDoesNotStarveCommandsOrCredit(){
        Fleet client=MatchServer.world(Fleet.JAM,4);
        Fleet host=MatchServer.world(Fleet.JAM,4);
        ArrayList<byte[]> sent=new ArrayList<>();
        OnlineMatch link=new OnlineMatch(client,"slow",sent::add);
        link.connect();
        Writer join=new Writer(WELCOME);
        join.u8(1);join.number(0);join.number(0);join.bytes(new byte[TOKEN]);
        link.receive(join.finish());
        // Six seconds of packets, even if the renderer can only present
        // two frames. The player must still be able to duck in between.
        for(int n=0;n<90;n++){
            Writer w=new Writer(STEPS);w.number(host.tick);
            for(int i=0;i<BATCH;i++){
                w.u8(13);w.u8(0);host.stepMask(13);
            }
            w.u8(0);
            byte[] data=w.finish();link.receive(data);link.receive(data);
            if(n%45==0)link.tick();
            assertTrue(link.ready());
            assertTrue(host.tick-client.tick<=3*BATCH);
        }
        link.order(DUCK,0,null,null,0,0);
        assertEquals(INPUT,sent.get(sent.size()-1)[1]);
        assertTrue(sent.size()>20);
        for(int t=0;t<12;t++)link.tick();
        assertEquals(host.tick,client.tick);
        Writer a=new Writer(STEPS),b=new Writer(STEPS);
        snapshot(a,host);snapshot(b,client);
        assertArrayEquals(a.finish(),b.finish());
    }

    @Test public void disconnectOneTickFromBerthAndJoinAfterClaim() throws Exception {
        try(MatchServer server=new MatchServer("127.0.0.1",0,seed(false),1);
            MatchProbe p=new MatchProbe(server.port(),"edge",Fleet.BOB,2)){
            snapshotOnly(p);
            assertEquals(23,p.fleet.waited[0]);assertTrue(p.fleet.free(LAST));
            p.close();
            try(MatchProbe q=new MatchProbe(server.port(),"edge",Fleet.BOB,2)){
                snapshotOnly(q);
                assertEquals(1,q.game.slot);assertEquals(0,q.fleet.campOwner(LAST));
                p.attach(server.port());
                until(()->p.game.ready()&&p.fleet.moored(0),p,q);
                assertEquals(0,p.game.slot);
                for(Fleet f:new Fleet[]{p.fleet,q.fleet}){
                    assertEquals(0,f.campOwner(LAST));assertEquals(LAST,f.pad[0]);
                    assertEquals(-1,f.goal(f.races[1]));assertEquals(1,f.finishers);
                    assertEquals(1,f.rank(0));
                }
            }
        }
    }

    @Test public void disconnectAtTourFinishAndLaterStarterWins() throws Exception {
        try(MatchServer server=new MatchServer("127.0.0.1",0,seed(true),1);
            MatchProbe p=new MatchProbe(server.port(),"edge",Fleet.RIVER,2,true)){
            snapshotOnly(p);
            assertFalse(p.fleet.races[0].done);
            p.close();p.attach(server.port());
            Fleet f=p.fleet;
            until(()->p.game.ready()&&f.races[0].done,p);
            assertEquals(0,p.game.slot);assertEquals(1,f.finishers);
            assertEquals(1,f.rank(0));assertFalse(f.tour.settled(0));
            int first=f.tour.score(0);
            until(()->f.races[1].done,p);
            assertEquals(first,f.tour.score(0));
            assertEquals(2,f.finishers);assertTrue(f.tour.settled(0));
            assertEquals(2,f.rank(0));assertEquals(1,f.rank(1));
            try(MatchProbe q=new MatchProbe(server.port(),"edge",Fleet.RIVER,2,true)){
                snapshotOnly(q);
                assertEquals(1,q.game.slot);assertEquals(2,q.fleet.finishers);
                assertArrayEquals(f.tour.elapsed,q.fleet.tour.elapsed);
                assertEquals(1,q.fleet.rank(1));
                System.out.printf("Tour tick=%d scores=%d/%d late snapshot=%dB%n",
                    f.tick,first,f.tour.score(1),q.fullBytes);
            }
        }
    }

    @Test public void unevenDeliveryAndOfflineReplayWithoutCorrections() throws Exception {
        compare(Fleet.JAM);
        compare(Fleet.BENDS);
    }

    private void compare(int mode) throws Exception {
        try(MatchServer server=new MatchServer("127.0.0.1",0,temp.newFolder().toPath(),1);
            MatchProbe p=new MatchProbe(server.port(),"jitter",mode,8)){
            p.capture=new ArrayList<>();
            int baseline=p.sent;
            until(p.game::ready,p);
            int[] delays={0,20,60,130};
            long[] latency=new long[12];
            for(int i=0;i<latency.length;i++){
                int seq=i+1;
                until(()->p.game.ready()&&p.fleet.tick>=6*(seq-1),p);
                int sent=p.sent;
                long now=System.nanoTime();
                p.command(0,i%6);
                assertEquals(sent+12,p.sent);
                Thread.sleep(delays[i%delays.length]);
                until(()->p.game.acknowledged()==seq,p);
                latency[i]=System.nanoTime()-now;
            }
            until(()->p.fleet.tick>=180&&p.fleet.tick%BATCH==0,p);
            Fleet local=MatchServer.world(mode,8);
            int[] accepted=new int[8];
            int bytes=0,frames=0,keys=0;
            for(byte[] packet:p.capture){
                if(local.tick==p.fleet.tick)break;
                Reader in=new Reader(packet);
                assertEquals(local.tick,in.number());
                for(int j=0;j<BATCH;j++)replayTick(in,local,accepted,true);
                if(in.u8()!=0){
                    Writer expected=new Writer(STEPS);
                    snapshot(expected,local);keys++;
                    assertArrayEquals(Arrays.copyOfRange(expected.finish(),2,expected.size),
                        Arrays.copyOfRange(packet,in.pos,packet.length));
                }else in.end();
                frames++;bytes+=packet.length;
            }
            assertTrue(keys>=3);assertEquals(local.tick,p.fleet.tick);
            assertEquals(latency.length,accepted[0]);
            assertEquals(local.collisions,p.fleet.collisions);
            for(int i=0;i<8;i++)
                assertArrayEquals(local.races[i].boat.motion(),p.fleet.races[i].boat.motion(),0);
            Arrays.sort(latency);
            System.out.printf(Locale.ROOT,
                "%s 8 boats %d ticks %d packets %d keys %dB down %.1fB/s %dB up %.1fB/s ack median=%.1fms max=%.1fms%n",
                Fleet.KEYS[mode],local.tick,frames,keys,bytes,bytes*60.0/local.tick,p.sent-baseline,(p.sent-baseline)*60.0/local.tick,
                (latency[5]+latency[6])*5e-7,latency[11]*1e-6);
        }
    }
}
