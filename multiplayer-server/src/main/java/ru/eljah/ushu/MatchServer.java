package ru.eljah.ushu;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.codec.http.websocketx.*;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.*;
import static ru.eljah.ushu.OnlineWire.*;

/** WebSocket endpoint for guest captains. Terminate TLS at the reverse proxy. */
public final class MatchServer implements AutoCloseable {
    private static byte[] asset(String name){
        try(InputStream in=MatchServer.class.getResourceAsStream("/assets/"+name)){
            if(in==null)throw new IOException("Missing asset "+name);
            return in.readAllBytes();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private static final byte[] MAP=asset("yushut.bin"),ILET=asset("ilet.bin"),DRIFT_MAP=asset("ilet-drift.bin");
    private static final String WOOD=new String(asset("wood.json"),StandardCharsets.UTF_8);
    private static final String FLOOD=new String(asset("flood.json"),StandardCharsets.UTF_8);
    private static final int NORMAL=OnlineMatch.chart(MAP,ILET,WOOD,DRIFT_MAP,null);
    private static final int JAM=OnlineMatch.chart(MAP,ILET,WOOD,DRIFT_MAP,FLOOD);
    static Fleet world(int mode,int boats){
        return new Fleet(mode,boats-1,new Crew(0),MAP,ILET,WOOD,DRIFT_MAP,mode==Fleet.JAM?FLOOD:null,true);
    }

    private final EventLoopGroup boss=new NioEventLoopGroup(1),workers=new NioEventLoopGroup(2);
    private final Channel listener;
    private final Path data;
    final Map<String,MatchRoom> rooms=new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleanup=Executors.newSingleThreadScheduledExecutor();
    private final int limit;
    private boolean closed;

    public MatchServer(String host,int port,Path data,int limit) throws IOException {
        this.data=Files.createDirectories(data);this.limit=limit;
        try{
            listener=new ServerBootstrap().group(boss,workers).channel(NioServerSocketChannel.class)
                .childOption(ChannelOption.TCP_NODELAY,true)
                .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK,new WriteBufferWaterMark(65536,131072))
                .childHandler(new ChannelInitializer<SocketChannel>(){
                    @Override protected void initChannel(SocketChannel ch){
                        ch.pipeline().addLast(new ReadTimeoutHandler(30),new HttpServerCodec(),
                            new HttpObjectAggregator(8192),new WebSocketServerProtocolHandler("/match",null,false,1024),
                            new WebSocketFrameAggregator(1024),new Peer(MatchServer.this));
                    }
                }).bind(host,port).syncUninterruptibly().channel();
        }catch(RuntimeException e){
            boss.shutdownGracefully();workers.shutdownGracefully();throw e;
        }
        cleanup.scheduleWithFixedDelay(this::retire,30,30,TimeUnit.SECONDS);
    }
    public int port(){return ((InetSocketAddress)listener.localAddress()).getPort();}
    private synchronized void admit(Peer peer){
        if(Boolean.getBoolean("ushu.tourOnly")&&!peer.join.tour){peer.reject(INCOMPATIBLE);return;}
        String name=peer.join.room;
        if(closed||rooms.size()>=limit&&!rooms.containsKey(name)){peer.reject(BUSY);return;}
        rooms.computeIfAbsent(name,k->new MatchRoom(peer.join,data.resolve(k+".race"))).offer(peer);
    }
    private synchronized void retire(){
        for(var e:rooms.entrySet()){
            MatchRoom r=e.getValue();
            System.out.println(e.getKey()+" "+r.stats);
            if(r.count==0&&System.nanoTime()-r.lastActive>TimeUnit.MINUTES.toNanos(2)){
                rooms.remove(e.getKey());r.close();
            }
        }
    }
    @Override public void close(){
        synchronized(this){
            if(closed)return;
            closed=true;
        }
        cleanup.shutdownNow();
        listener.close().syncUninterruptibly();
        for(MatchRoom r:rooms.values())r.close();
        workers.shutdownGracefully(0,2,TimeUnit.SECONDS).syncUninterruptibly();
        boss.shutdownGracefully(0,2,TimeUnit.SECONDS).syncUninterruptibly();
    }

    record Join(String room,int mode,int boats,boolean tour,int from,byte[] token){}
    record Input(int tick,Command command){}
    static final class Peer extends SimpleChannelInboundHandler<WebSocketFrame> {
        private final MatchServer server;
        private Channel channel;
        private volatile boolean rejected;
        Join join;
        final ArrayBlockingQueue<Input> queue=new ArrayBlockingQueue<>(24);
        volatile int cursor,ack;
        int lastCredit,nextSnapshot;
        private int floor;
        synchronized void rebase(int tick){
            cursor=ack=lastCredit=floor=tick;
        }
        private synchronized void credit(int tick){
            check(tick>=0&&tick%BATCH==0&&tick<=cursor);
            if(tick<floor)return; // Acknowledges a packet already superseded on the wire.
            check(tick>=ack);
            ack=tick;
        }
        int lastRescue=-120;
        boolean automatic;
        private long window;
        private int packets;
        Peer(MatchServer server){this.server=server;}
        boolean active(){return !rejected&&channel.isActive();}
        boolean writable(){return active()&&channel.isWritable();}
        void send(byte[] frame){
            channel.writeAndFlush(new BinaryWebSocketFrame(Unpooled.wrappedBuffer(frame)));
        }
        void reject(int reason){
            if(!active())return;
            rejected=true;
            channel.writeAndFlush(new BinaryWebSocketFrame(Unpooled.wrappedBuffer(
                new byte[]{VERSION,ERROR,(byte)reason}))).addListener(ChannelFutureListener.CLOSE);
        }
        @Override protected void channelRead0(ChannelHandlerContext ctx,WebSocketFrame message){
            channel=ctx.channel();
            if(!active())return;
            long now=System.nanoTime();
            if(now-window>=1_000_000_000L){window=now;packets=0;}
            if(++packets>160){reject(BUSY);return;}
            if(!(message instanceof BinaryWebSocketFrame)){reject(BAD_PACKET);return;}
            byte[] data=new byte[message.content().readableBytes()];
            message.content().readBytes(data);
            if(data.length==0||data[0]!=VERSION){reject(INCOMPATIBLE);return;}
            try{
                Reader in=new Reader(data);
                if(join==null){
                    check(in.type==JOIN);
                    int rules=in.number(),chart=in.number(),mode=in.u8(),boats=in.u8();
                    boolean tour=(mode&128)!=0;mode&=127;
                    check(mode<Fleet.KEYS.length&&boats>=2&&boats<=8&&(!tour||mode==Fleet.RIVER));
                    if(rules!=RULES||chart!=(mode==Fleet.JAM?JAM:NORMAL)){reject(INCOMPATIBLE);return;}
                    String name=new String(in.bytes(in.u8()),StandardCharsets.US_ASCII);
                    int from=in.number();
                    check(roomName(name)&&from>=0&&from%BATCH==0);
                    join=new Join(name,mode,boats,tour,from,in.bytes(TOKEN));in.end();
                    server.admit(this);
                }else if(in.type==ACK){
                    int tick=in.number();in.end();
                    credit(tick);
                }else{
                    check(in.type==INPUT);
                    int tick=in.number();check(tick>=0);
                    Command c=Command.read(in);in.end();
                    if(!queue.offer(new Input(tick,c)))reject(BUSY);
                }
            }catch(IllegalArgumentException invalid){reject(BAD_PACKET);}
        }
        @Override public void exceptionCaught(ChannelHandlerContext ctx,Throwable cause){ctx.close();}
    }

    public static void main(String[] args) throws Exception {
        if(args.length>2&&args[2].equals("--tour"))System.setProperty("ushu.tourOnly","true");
        String host=System.getProperty("ushu.bind","127.0.0.1");
        int port=args.length>0?Integer.parseInt(args[0]):8765;
        Path path=Path.of(args.length>1?args[1]:"matches");
        MatchServer server=new MatchServer(host,port,path,Integer.getInteger("ushu.rooms",8));
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        System.out.println("Listening on ws://"+host+":"+server.port()+"/match");
        server.listener.closeFuture().sync();
    }
}
