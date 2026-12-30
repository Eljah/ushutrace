package ru.eljah.ushu;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.*;

/** A real independent WebSocket client, without a display or audio backend. */
public final class MatchProbe implements OnlineMatch.Link,AutoCloseable {
    private static final HttpClient HTTP=HttpClient.newHttpClient();
    final OnlineMatch game;
    final Fleet fleet;
    private final BlockingQueue<byte[]> incoming=new LinkedBlockingQueue<>();
    private WebSocket ws;
    byte[] lastInput;
    int received,fullBytes,sent;
    java.util.List<byte[]> capture;

    MatchProbe(int port,String room,int mode,int boats){
        this(port,room,mode,boats,false);
    }
    MatchProbe(int port,String room,int mode,int boats,boolean tour){
        fleet=MatchServer.world(mode,boats);
        if(tour)fleet.startTour();
        game=new OnlineMatch(fleet,room,this);
        attach(port);
    }
    void attach(int port){
        incoming.clear();
        ws=HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
            .buildAsync(URI.create("ws://127.0.0.1:"+port+"/match"),new WebSocket.Listener(){
                private final ByteArrayOutputStream frame=new ByteArrayOutputStream();
                @Override public CompletionStage<?> onBinary(WebSocket socket,ByteBuffer bytes,boolean last){
                    while(bytes.hasRemaining())frame.write(bytes.get());
                    if(last){
                        incoming.add(frame.toByteArray());frame.reset();
                    }
                    socket.request(1);return null;
                }
            }).join();
        game.connect();
    }
    @Override public void send(byte[] bytes){
        if(bytes[1]==OnlineWire.INPUT)lastInput=bytes;
        sent+=bytes.length;
        ws.sendBinary(ByteBuffer.wrap(bytes),true).join();
    }
    boolean receiveOne(){
        byte[] data=incoming.poll();
        if(data==null)return false;
        if(data[1]==OnlineWire.FULL_STATE)fullBytes+=data.length;
        if(data[1]==OnlineWire.STEPS&&capture!=null)capture.add(data);
        game.receive(data);received+=data.length;
        return true;
    }
    void poll(){
        while(receiveOne()){}
        game.tick();
    }
    void command(int kind,int target){game.order(kind,target,null,null,0,0);}
    @Override public void close(){
        ws.abort();game.disconnected();
    }

    public static void main(String[] args) throws Exception {
        int port=Integer.parseInt(args[0]),seconds=Integer.parseInt(args[2]);
        boolean tour=args.length>3&&args[3].equals("--tour");
        try(MatchProbe p=new MatchProbe(port,args[1],tour?Fleet.RIVER:Fleet.JAM,4,tour)){
            long start=System.nanoTime();
            int printed=-1,last=-60;
            while(System.nanoTime()-start<seconds*1_000_000_000L){
                p.poll();
                if(p.game.error!=null)throw new IllegalStateException(p.game.error);
                if(p.game.ready()){
                    if(p.fleet.tick-last>=60){p.command(0,8);last=p.fleet.tick;}
                    if(p.fleet.tick/60!=printed){
                        printed=p.fleet.tick/60;
                        System.out.printf("slot=%d tick=%d hits=%d ack=%d",p.game.slot,p.fleet.tick,p.fleet.collisions,p.game.acknowledged());
                        for(Race r:p.fleet.races)System.out.printf(" %.3f",r.station-p.fleet.start);
                        System.out.println();
                    }
                }
                Thread.sleep(10);
            }
        }
    }
}
