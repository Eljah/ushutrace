package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static ru.eljah.ushu.OnlineWire.*;

public final class MatchServerTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    static void until(BooleanSupplier done,MatchProbe... peers) throws Exception {
        long deadline=System.nanoTime()+40_000_000_000L;
        while(!done.getAsBoolean()){
            if(System.nanoTime()>deadline)fail("No network progress");
            for(MatchProbe p:peers){
                p.poll();
                assertNull(p.game.error);
            }
            Thread.sleep(4);
        }
    }
    private static void same(MatchProbe a,MatchProbe b) throws Exception {
        int goal=Math.max(a.fleet.tick,b.fleet.tick)+40;
        long deadline=System.nanoTime()+25_000_000_000L;
        while(a.fleet.tick<goal||a.fleet.tick!=b.fleet.tick){
            if(System.nanoTime()>deadline)fail("Clients did not converge");
            if(a.fleet.tick<=b.fleet.tick)a.poll();
            if(b.fleet.tick<=a.fleet.tick)b.poll();
            assertNull(a.game.error);assertNull(b.game.error);
            Thread.sleep(3);
        }
        assertEquals(a.fleet.collisions,b.fleet.collisions);
        assertArrayEquals(a.fleet.owner,b.fleet.owner);
        for(int i=0;i<a.fleet.races.length;i++)
            assertArrayEquals(a.fleet.races[i].boat.motion(),b.fleet.races[i].boat.motion(),1e-9);
    }

    @Test public void twoRoomsDisconnectCatchUpAndReplayAfterRestart() throws Exception {
        Path folder=temp.newFolder().toPath();
        MatchProbe first;
        try(MatchServer server=new MatchServer("127.0.0.1",0,folder,2)){
            int port=server.port();
            first=new MatchProbe(port,"jam",Fleet.JAM,8);
            try(MatchProbe p=first; MatchProbe q=new MatchProbe(port,"jam",Fleet.JAM,8);
                MatchProbe lake=new MatchProbe(port,"lake",Fleet.BOB,8)){
                until(()->p.game.ready()&&q.game.ready()&&lake.game.ready(),p,q,lake);
                assertNotEquals(p.game.slot,q.game.slot);assertEquals(0,lake.game.slot);
                p.command(0,8);q.command(DRIFT,0);q.send(q.lastInput);lake.command(AUTO,1);
                until(()->p.game.acknowledged()==1&&q.game.acknowledged()==1&&lake.game.automatic(),p,q,lake);
                assertTrue(q.fleet.orders[q.game.slot].enjoying);
                until(()->p.fleet.races[p.game.slot].boat.stroking(2),p,q,lake);
                int id=p.game.slot,t=p.fleet.tick;
                p.close();
                MatchRoom jam=server.rooms.get("jam");
                until(()->q.fleet.tick>t+140&&(jam.auto&(1<<id))!=0,q,lake);
                p.attach(port);
                until(()->p.game.ready()&&p.fleet.tick>t+120,p,q,lake);
                assertEquals(id,p.game.slot);assertTrue(p.received>24576);
                same(p,q);
                assertEquals(0,jam.auto&(1<<id));
                System.out.println("JAM "+jam.stats+" BOB "+server.rooms.get("lake").stats);
            }
        }
        // A torn final length prefix must not replay a partial packet.
        Files.write(folder.resolve("jam.race"),new byte[]{0,0},java.nio.file.StandardOpenOption.APPEND);
        try(MatchServer restarted=new MatchServer("127.0.0.1",0,folder,2);MatchProbe p=first){
            int old=p.fleet.tick,id=p.game.slot;
            p.attach(restarted.port());
            until(()->p.game.ready()&&p.fleet.tick>old+8,p);
            assertEquals(id,p.game.slot);
            p.command(DRIFT,0);
            until(()->p.game.acknowledged()==2,p);
            assertTrue(p.fleet.orders[id].enjoying);
        }
    }

    @Test public void tourSnapshotAndSuffixRestoreExactly() throws Exception {
        Path file=temp.newFolder().toPath().resolve("tour.race");
        Fleet f=MatchServer.world(Fleet.RIVER,2);f.startTour();
        int[] accepted={9,4};
        try(MatchJournal log=new MatchJournal(file,f,new byte[2][],accepted)){
            for(int j=0;j<5;j++){
                Writer w=new Writer(STEPS);w.number(f.tick);
                for(int k=0;k<BATCH;k++){w.u8(3);w.u8(0);f.stepMask(3);}
                w.u8(0);log.commit(w.finish());
                if(j==2)log.checkpoint(f,accepted);
            }
        }
        Fleet g=MatchServer.world(Fleet.RIVER,2);g.startTour();
        int[] recovered=new int[2];
        try(MatchJournal log=new MatchJournal(file,g,new byte[2][],recovered)){
            assertEquals(f.tick,log.tick());assertArrayEquals(accepted,recovered);
            assertArrayEquals(f.tour.elapsed,g.tour.elapsed);
            assertArrayEquals(f.races[0].boat.motion(),g.races[0].boat.motion(),1e-10);
        }
    }

    @Test public void aTourAndSingleLegCannotShareOneRoom() throws Exception {
        try(MatchServer server=new MatchServer("127.0.0.1",0,temp.newFolder().toPath(),1);
            MatchProbe tour=new MatchProbe(server.port(),"river",Fleet.RIVER,2,true)){
            until(()->tour.game.ready(),tour);
            try(MatchProbe single=new MatchProbe(server.port(),"river",Fleet.RIVER,2)){
                for(int i=0;i<3000&&single.game.error==null;i++){single.poll();Thread.sleep(2);}
                assertEquals("server-"+INCOMPATIBLE,single.game.error);
            }
        }
    }

    @Test public void goldenPacketAndGestureLimits(){
        Writer w=new Writer(INPUT);w.number(120);
        Command c=new Command();c.sequence=2;c.target=8;
        c.write(w);
        assertArrayEquals(new byte[]{1,3,0,0,0,120,0,0,0,2,0,8},w.finish());
        Reader r=new Reader(w.finish());
        assertEquals(INPUT,r.type);assertEquals(120,r.number());assertEquals(2,Command.read(r).sequence);r.end();
        c.kind=4;c.target=3;c.count=2;c.millis=740;
        c.x=new double[]{.4,.5};c.y=new double[]{.7,-.8};
        Writer path=new Writer(INPUT);c.write(path);
        assertArrayEquals(c.y,Command.read(new Reader(path.finish())).y,1e-12);
        c.x[0]=Double.NaN;assertFalse(c.valid());
        assertFalse(roomName("../x"));
        assertThrows(IllegalArgumentException.class,()->new Reader(new byte[]{2,3}));
        assertThrows(IllegalArgumentException.class,()->new Reader(new byte[MAX+1]));
        assertThrows(IllegalArgumentException.class,()->Command.read(new Reader(Arrays.copyOf(path.finish(),5))));
    }
}
