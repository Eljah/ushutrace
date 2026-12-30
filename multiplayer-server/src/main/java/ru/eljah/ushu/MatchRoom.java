package ru.eljah.ushu;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import static ru.eljah.ushu.OnlineWire.*;
import static ru.eljah.ushu.MatchServer.*;

/** Single owner of a Fleet. No Netty callback runs physics, or vice versa. */
final class MatchRoom implements AutoCloseable {
    private final ScheduledExecutorService timer;
    private final ArrayBlockingQueue<Peer> arrivals=new ArrayBlockingQueue<>(16);
    private final SecureRandom random=new SecureRandom();
    private final Peer[] clients;
    private final int[] accepted;
    private final byte[][] tokens;
    private final Join config;
    private final Path path;
    private MatchJournal journal;
    private Fleet fleet;
    private Writer frame;
    private volatile boolean failed;
    private final Command[] commands=new Command[24];
    private final int[] ids=new int[24];
    final Stats stats=new Stats();
    volatile int published;
    volatile long lastActive=System.nanoTime();
    volatile int auto;
    volatile int count;

    MatchRoom(Join config,Path path){
        this.config=config;this.path=path;
        clients=new Peer[config.boats()];accepted=new int[clients.length];tokens=new byte[clients.length][];
        timer=Executors.newSingleThreadScheduledExecutor(r->new Thread(r,"race-"+config.room()));
        timer.execute(this::run);
    }
    void offer(Peer peer){
        if(config.tour()!=peer.join.tour()||config.mode()!=peer.join.mode()||config.boats()!=peer.join.boats())peer.reject(INCOMPATIBLE);
        else if(failed||!arrivals.offer(peer))peer.reject(BUSY);
    }
    private void join(Peer p) throws IOException {
        Join j=p.join;
        int id=-1;
        boolean fresh=Arrays.equals(j.token(),new byte[TOKEN]);
        for(int i=0;i<clients.length;i++){
            if(fresh?tokens[i]==null:Arrays.equals(tokens[i],j.token())){id=i;break;}
        }
        if(id<0){p.reject(fresh?FULL:DENIED);return;}
        if(j.from()>journal.tick()||fresh&&j.from()!=0){p.reject(STALE);return;}
        if(fresh){
            tokens[id]=new byte[TOKEN];random.nextBytes(tokens[id]);
            journal.lease(id,tokens[id]);
        }
        if(clients[id]!=null)clients[id].reject(DENIED);
        clients[id]=p;
        boolean full=journal.tick()-j.from()>120;
        p.cursor=p.ack=full?journal.tick():j.from();
        p.lastCredit=p.ack;
        welcome(p,id,full);
    }
    private void welcome(Peer p,int id,boolean full){
        Writer response=new Writer(WELCOME);
        response.u8(id);response.number(journal.tick());response.number(accepted[id]);response.bytes(tokens[id]);
        p.send(response.finish());
        if(full){
            byte[] data=MatchJournal.state(fleet);
            for(int at=0;at<data.length;at+=24576){
                Writer fragment=new Writer(FULL_STATE);
                fragment.number(fleet.tick);fragment.number(data.length);fragment.number(at);
                fragment.bytes(Arrays.copyOfRange(data,at,Math.min(at+24576,data.length)));
                p.send(fragment.finish());
            }
        }
    }
    private int collect(){
        int n=0,mask=0,online=0;
        for(int id=0;id<clients.length;id++){
            Peer p=clients[id];
            if(p==null||!p.active()){
                clients[id]=null;mask|=1<<id;continue;
            }
            online++;
            // A paused client stops steering after its credit runs out.
            if(fleet.tick-p.ack>384){mask|=1<<id;continue;}
            for(int k=0;k<3;k++){
                Input input=p.queue.poll();
                if(input==null)break;
                Command c=input.command();
                if(c.sequence<=accepted[id]||input.tick()<fleet.tick-180||input.tick()>fleet.tick+6)continue;
                if(c.kind==MatchOrders.RESCUE&&fleet.tick-p.lastRescue<120)continue;
                if(!c.apply(fleet,id))continue;
                if(c.kind==MatchOrders.RESCUE)p.lastRescue=fleet.tick;
                p.automatic=c.kind==AUTO&&c.target==1;
                accepted[id]=c.sequence;
                ids[n]=id;commands[n++]=c;
            }
            if(p.automatic)mask|=1<<id;
        }
        auto=mask;count=online;
        return n;
    }
    private void run(){
        if(failed)return;
        try{
            if(fleet==null){
                fleet=world(config.mode(),clients.length);
                if(config.tour())fleet.startTour();
                journal=new MatchJournal(path,fleet,tokens,accepted);
                published=fleet.tick;
                // Loading terrain and restoring a journal are outside match time.
                // A fixed-rate timer started earlier would fast-forward the fleet
                // immediately after WELCOME, even before a captain could steer.
                if(!timer.isShutdown())
                    timer.scheduleAtFixedRate(this::run,0,1_000_000_000/60,TimeUnit.NANOSECONDS);
                return;
            }
            for(int j=0;frame==null&&j<16;j++){
                Peer p=arrivals.poll();
                if(p==null)break;
                if(p.active())join(p);
            }
            long start=System.nanoTime();
            int n=collect();
            if(count>0)lastActive=System.nanoTime();
            // If everyone left, finish an already opened packet, then pause.
            if(count==0&&frame==null)return;
            if(frame==null){
                frame=new Writer(STEPS);frame.number(fleet.tick);
            }
            frame.u8(auto);frame.u8(n);
            for(int j=0;j<n;j++){frame.u8(ids[j]);commands[j].write(frame);}
            fleet.stepMask(auto);
            if(fleet.tick%BATCH==0){
                boolean keyframe=fleet.tick%60==0;
                frame.u8(keyframe?1:0);
                if(keyframe)snapshot(frame,fleet);
                journal.commit(frame.finish());frame=null;
                published=fleet.tick;
                if(fleet.tick%3600==0)journal.checkpoint(fleet,accepted);
                // A tab may be suspended while the room continues. The first
                // returning credit after a long gap allows a bounded resync.
                // Never stream large snapshots to a client that is not reading.
                for(int id=0;id<clients.length;id++){
                    Peer p=clients[id];
                    if(p==null||!p.writable())continue;
                    int ack=p.ack;
                    if(ack<=p.lastCredit)continue;
                    p.lastCredit=ack;
                    if(fleet.tick-ack<120||fleet.tick<p.nextSnapshot)continue;
                    p.nextSnapshot=fleet.tick+480;
                    p.rebase(fleet.tick);
                    welcome(p,id,true);
                }
            }
            int bytes=0;
            for(Peer p:clients)if(p!=null){
                // Credit is returned only by the game thread, not TCP.
                for(int j=0;j<8&&p.cursor<published&&p.cursor-p.ack<256&&p.writable();j++){
                    byte[] packet=journal.at(p.cursor);
                    p.cursor+=BATCH;
                    p.send(packet);bytes+=packet.length;
                }
            }
            stats.record(System.nanoTime()-start,bytes);
        }catch(IOException|RuntimeException ex){
            failed=true;
            System.err.println("Room "+config.room()+" stopped: "+ex);
            for(Peer p:clients)if(p!=null)p.reject(BUSY);
            Peer p;while((p=arrivals.poll())!=null)p.reject(BUSY);
        }
    }
    public void close(){
        timer.shutdown();
        try{
            if(!timer.awaitTermination(20,TimeUnit.SECONDS))timer.shutdownNow();
            if(journal!=null)journal.close();
        }catch(IOException e){throw new IllegalStateException(e);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }

    static final class Stats {
        private final long[] times=new long[3600];
        private int ticks,late;
        private long bytes;
        synchronized void record(long nanos,int size){
            times[ticks++%times.length]=nanos;
            if(nanos>1_000_000_000/60)late++;
            bytes+=size;
        }
        @Override public synchronized String toString(){
            if(ticks==0)return "idle";
            long[] values=Arrays.copyOf(times,Math.min(times.length,ticks));
            Arrays.sort(values);
            int n=values.length;
            return String.format(java.util.Locale.ROOT,
                "ticks=%d p50=%.3fms p95=%.3fms p99=%.3fms late=%d out=%dB",
                ticks,values[n/2]*1e-6,values[n*95/100]*1e-6,values[n*99/100]*1e-6,late,bytes);
        }
    }
}
