package ru.eljah.ushu;

import java.util.ArrayDeque;
import ru.eljah.ushu.sim.Snapshot;
import static ru.eljah.ushu.OnlineWire.*;

/** A client of the authoritative tick stream. Callbacks run on the game thread. */
public final class OnlineMatch {
    public interface Link {void send(byte[] data);}
    public interface Socket extends Link {void open(OnlineMatch match);void close();}
    final Fleet fleet;
    public int slot=-1;
    public String error;
    private final Link link;
    private final String room;
    private byte[] token=new byte[TOKEN];
    private final ArrayDeque<byte[]> packets=new ArrayDeque<byte[]>();
    private final int[] confirmed=new int[8];
    private final int[] repeats=new int[18];
    private final int[] sent=new int[6],sentAt=new int[6];
    private Reader current;
    private char[] state;
    private int offset;
    private boolean connected,joined;
    private int sequence,tail,head,start,retry,waiting,allowance=12,mask;
    public OnlineMatch(Fleet fleet,String room,Link link){
        this.fleet=fleet;this.room=room;this.link=link;
        if(!roomName(room))error="room";
    }
    public void connect(){
        if(error!=null)return;
        connected=true;waiting=retry=0;
        link.send(join(fleet,room,token));
    }
    public void disconnected(){
        connected=joined=false;
        current=null;packets.clear();state=null;offset=0;
        for(int seat=0;seat<6;seat++)sent[seat]=0;
        if(error==null)retry=120;
    }
    public boolean ready(){
        return joined&&error==null&&fleet.tick>=start&&tail-fleet.tick<24;
    }
    public boolean automatic(){return slot>=0&&(mask&(1<<slot))!=0;}
    boolean awaiting(int seat){
        return ready()&&sent[seat]>acknowledged()&&fleet.tick-sentAt[seat]<180;
    }
    public int acknowledged(){return slot<0?0:confirmed[slot];}
    public void receive(byte[] frame){
        if(!connected||error!=null)return;
        try{
            Reader in=new Reader(frame);
            if(in.type==ERROR){
                error="server-"+in.u8();
                return;
            }
            if(in.type==WELCOME){
                int id=in.u8();check(id<fleet.races.length);
                int base=in.number();check(base>=fleet.tick-fleet.tick%BATCH&&base%BATCH==0);
                int accepted=in.number();byte[] key=in.bytes(TOKEN);in.end();
                if(joined){
                    // Same connection, new snapshot after a long stall. Preserve
                    // input numbers already sent but not yet processed.
                    check(id==slot&&base>=tail&&java.util.Arrays.equals(key,token)&&state==null);
                    current=null;packets.clear();offset=0;
                    for(int seat=0;seat<6;seat++)sent[seat]=0;
                }
                slot=id;start=base;token=key;
                sequence=joined?Math.max(sequence,accepted):accepted;
                confirmed[slot]=accepted;
                tail=fleet.tick-fleet.tick%BATCH;
                joined=true;waiting=0;
                return;
            }
            if(joined&&in.type==FULL_STATE){
                int tick=in.number(),length=in.number(),at=in.number();
                check(tick==start&&length>0&&length<=2800000&&at==offset);
                if(state==null)state=new char[length];
                check(length==state.length&&length-offset>=frame.length-in.pos);
                while(in.pos<frame.length)state[offset++]=(char)in.u8();
                waiting=0;
                if(offset==length){
                    Snapshot snapshot=new Snapshot(new String(state));
                    fleet.snapshot(snapshot);snapshot.end();
                    check(fleet.tick==start);
                    state=null;offset=0;tail=fleet.tick;
                    // The WELCOME carried the actual server acknowledgement.
                }
                return;
            }
            check(joined&&in.type==STEPS&&state==null);
            int t=in.number();
            if(t<tail)return;
            check(t==tail&&packets.size()<128);
            packets.add(frame);tail+=BATCH;waiting=0;
            // All transports deliver on the game thread. Under a slow renderer
            // return credit while receiving a burst, without waiting for the
            // next frame or advancing any unconfirmed time. Keep two batches
            // for smooth play. A packet duplicate cannot run this path.
            if(tail-fleet.tick>3*BATCH)advance(tail-fleet.tick-2*BATCH);
        }catch(IllegalArgumentException bad){error="packet";}
    }
    /** One local 60 Hz call. A credit window lets a suspended tab catch up
     * without an unbounded WebSocket backlog. */
    public void tick(){
        if(error!=null)return;
        if(!connected){
            if(retry>0&&--retry==0&&link instanceof Socket)((Socket)link).open(this);
            return;
        }
        if(++waiting>600&&link instanceof Socket){
            ((Socket)link).close();disconnected();return;
        }
        if(!joined)return;
        allowance=Math.min(12,allowance+1);
        advance(tail-fleet.tick>2*BATCH?2:1);
    }
    private void advance(int steps){
        try{
            while(steps-->0&&fleet.tick<tail){
                if(current==null){
                    current=new Reader(packets.remove());
                    head=current.number();
                    check(head<=fleet.tick&&fleet.tick-head<BATCH);
                    for(int i=head;i<fleet.tick;i++)replayTick(current,fleet,confirmed,false);
                }
                mask=replayTick(current,fleet,confirmed,true);
                if(fleet.tick==head+BATCH){
                    if(current.u8()!=0)restore(current,fleet);
                    current.end();current=null;
                    if(fleet.tick%16==0){
                        Writer ack=new Writer(ACK);ack.number(fleet.tick);link.send(ack.finish());
                    }
                }
            }
        }catch(IllegalArgumentException bad){error="packet";}
    }
    public void order(int kind,int target,double[] across,double[] along,int count,double seconds){
        if(!ready()||allowance<2)return;
        Command c=new Command();
        c.kind=kind;c.target=target;c.sequence=sequence+1;
        if(kind==MatchOrders.PATH){
            if(!(seconds>0&&seconds<=10))return;
            c.count=count;c.x=across;c.y=along;c.millis=Math.max(1,(int)Math.round(1000*seconds));
        }
        if(!c.valid())return;
        if(kind<=MatchOrders.BACK){
            int key=kind*9+target;
            if(repeats[key]>fleet.tick)return;
            repeats[key]=fleet.tick+6;
        }
        sequence=c.sequence;allowance-=2;
        // Echo the local order immediately. Only a confirmed command
        // starts the fatigue-dependent physical response on the shared boat.
        if(kind<=MatchOrders.PATH)for(int i=0;i<6;i++)if(Race.includes(target,i)){
            sent[i]=sequence;sentAt[i]=fleet.tick;
        }
        Writer out=new Writer(INPUT);out.number(fleet.tick);c.write(out);
        link.send(out.finish());
    }

    // CRC32 over fixed-order, length-prefixed bytes and UTF-16 code units.
    // This identifies a chart revision. The room token is independent.
    private static final int[] CRC=new int[256];
    static {
        for(int i=0;i<256;i++){
            int v=i;
            for(int k=0;k<8;k++)v=(v>>>1)^((v&1)==0?0:0xedb88320);
            CRC[i]=v;
        }
    }
    private static int update(int sum,int b){return CRC[(sum^b)&255]^(sum>>>8);}
    private static int length(int sum,int n){
        for(int j=0;j<32;j+=8)sum=update(sum,n>>>j);
        return sum;
    }
    public static int chart(byte[] map,byte[] ilet,String timber,byte[] drift,String flood){
        int sum=-1;
        for(byte[] bytes:new byte[][]{map,ilet,drift}){
            sum=length(sum,bytes==null?-1:bytes.length);
            if(bytes!=null)for(byte b:bytes)sum=update(sum,b);
        }
        for(String text:new String[]{timber,flood}){
            sum=length(sum,text==null?-1:text.length());
            if(text!=null)for(int j=0;j<text.length();j++){
                int c=text.charAt(j);sum=update(update(sum,c),c>>>8);
            }
        }
        return ~sum;
    }
}
