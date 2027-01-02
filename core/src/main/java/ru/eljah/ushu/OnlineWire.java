package ru.eljah.ushu;

import java.util.Arrays;
import ru.eljah.ushu.sim.Boat;

/** The same bytes run in GWT, on desktop, on the server and in a replay.
 * Network byte order. No Java object serialization or platform charset. */
final class OnlineWire {
    static final int VERSION=1, RULES=9, BATCH=4, MAX=49152, TOKEN=16;
    static final int JOIN=1,WELCOME=2,INPUT=3,STEPS=4,ACK=5,ERROR=6,FULL_STATE=7;
    static final int DRIFT=6,BANK=7,DUCK=8,AUTO=9;
    static final int BAD_PACKET=1,INCOMPATIBLE=2,FULL=3,DENIED=4,BUSY=5,STALE=6;

    static void check(boolean ok){
        if(!ok)throw new IllegalArgumentException("Invalid match packet");
    }
    static final class Writer {
        private byte[] data=new byte[64];
        int size;
        Writer(int type){u8(VERSION);u8(type);}
        void u8(int value){
            if(size==data.length){
                check(size<MAX);
                data=Arrays.copyOf(data,Math.min(MAX,2*size));
            }
            data[size++]=(byte)value;
        }
        void shortInt(int v){u8(v>>>8);u8(v);}
        void number(int v){shortInt(v>>>16);shortInt(v);}
        void real(double v){
            long raw=Double.doubleToLongBits(v);
            number((int)(raw>>>32));number((int)raw);
        }
        void bytes(byte[] bytes){for(byte b:bytes)u8(b);}
        byte[] finish(){return Arrays.copyOf(data,size);}
    }
    static final class Reader {
        final byte[] data;
        final int type;
        int pos;
        Reader(byte[] frame){
            check(frame!=null&&frame.length<=MAX);
            data=frame;check(u8()==VERSION);type=u8();
        }
        int u8(){check(pos<data.length);return data[pos++]&255;}
        int unsigned(){return (u8()<<8)|u8();}
        int number(){return (unsigned()<<16)|unsigned();}
        double real(){
            double v=Double.longBitsToDouble(((long)number()<<32)|(number()&0xffffffffL));
            check(Math.abs(v)<Double.POSITIVE_INFINITY);return v;
        }
        byte[] bytes(int n){
            check(n>=0&&n<=data.length-pos);
            pos+=n;return Arrays.copyOfRange(data,pos-n,pos);
        }
        void end(){check(pos==data.length);}
    }
    static boolean roomName(String room){
        if(room==null||room.length()<1||room.length()>32)return false;
        for(int i=0;i<room.length();i++){
            char c=room.charAt(i);
            if(!(c>='A'&&c<='Z'||c>='a'&&c<='z'||c>='0'&&c<='9'||c=='_'||c=='-'))return false;
        }
        return true;
    }
    static byte[] join(Fleet f,String room,byte[] token){
        check(roomName(room)&&token.length==TOKEN&&f.withEffort);
        Writer w=new Writer(JOIN);
        w.number(RULES);w.number(f.chart());w.u8(f.mode|(f.tour==null?0:128));w.u8(f.races.length);
        w.u8(room.length());
        for(int i=0;i<room.length();i++)w.u8(room.charAt(i));
        w.number(f.tick-f.tick%BATCH);w.bytes(token);
        return w.finish();
    }

    // A client has no slot field on the wire. Only the match assigns slots.
    static final class Command {
        int sequence,kind,target,count,millis;
        double[] x,y;
        boolean valid(){
            if(sequence<1||kind<0||kind>AUTO||target<0)return false;
            if(kind<=MatchOrders.BACK)return target<=8;
            if(kind==MatchOrders.PLANT)return target<6;
            if(kind==MatchOrders.RUDDER)return target==4||target==5;
            if(kind!=MatchOrders.PATH)return target==0||kind==AUTO&&target==1;
            if(target>5||count<2||count>StrokeGesture.SIZE||millis<1||millis>10000||
                    x==null||y==null||x.length<count||y.length<count)return false;
            for(int i=0;i<count;i++)if(!(Math.abs(x[i])<=16&&Math.abs(y[i])<=16))return false;
            return true;
        }
        void write(Writer w){
            check(valid());
            w.number(sequence);w.u8(kind);w.u8(target);
            if(kind!=MatchOrders.PATH)return;
            w.shortInt(millis);w.u8(count);
            for(int i=0;i<count;i++){
                w.shortInt((int)Math.round(x[i]*1000));w.shortInt((int)Math.round(y[i]*1000));
            }
        }
        static Command read(Reader r){
            Command c=new Command();
            c.sequence=r.number();c.kind=r.u8();c.target=r.u8();
            if(c.kind==MatchOrders.PATH){
                c.millis=r.unsigned();c.count=r.u8();check(c.count<=StrokeGesture.SIZE);
                c.x=new double[c.count];c.y=new double[c.count];
                for(int i=0;i<c.count;i++){
                    c.x[i]=(short)r.unsigned()*.001;c.y[i]=(short)r.unsigned()*.001;
                }
            }
            check(c.valid());return c;
        }
        boolean apply(Fleet f,int id){
            if(f.races[id].done)return false;
            MatchOrders orders=f.orders[id];
            switch(kind){
                case AUTO:return true; // Effective control travels in the tick mask.
                case BANK:f.stops[id].toggle(f,id);return true;
                case DUCK:f.duck(id);return true;
                case DRIFT:orders.drift(f.races[id].boat);return true;
                default:return orders.offer(orders.sequence+1,kind,target,x,y,count,millis*.001);
            }
        }
    }
    static int replayTick(Reader in,Fleet fleet,int[] accepted,boolean apply){
        int mask=in.u8(),n=in.u8();
        check(mask<(1<<fleet.races.length)&&n<=24);
        for(int j=0;j<n;j++){
            int id=in.u8();check(id<fleet.races.length);
            Command c=Command.read(in);
            if(apply){
                c.apply(fleet,id);
                accepted[id]=c.sequence;
            }
        }
        if(apply)fleet.stepMask(mask);
        return mask;
    }

    // The server resolves contacts, ownership and placement. Restore these
    // at keyframes to keep JS floating-point drift from accumulating.
    static void snapshot(Writer out,Fleet f){
        out.number(f.collisions);out.u8(f.finishers);
        for(int i=0;i<f.races.length;i++){
            Race r=f.races[i];
            out.real(r.station);out.u8(r.done?1:0);out.number(r.next);out.number(r.rescues);
            out.u8(f.place[i]);out.u8(f.pad[i]+1);out.u8(f.day[i]);out.u8(f.nextCamp[i]);
            for(double v:r.boat.motion())out.real(v);
        }
        for(int owner:f.owner)out.u8(owner);
    }
    static void restore(Reader in,Fleet f){
        f.collisions=in.number();f.finishers=in.u8();
        double[] state=new double[Boat.MOTION_SIZE];
        for(int i=0;i<f.races.length;i++){
            Race r=f.races[i];
            r.station=in.real();r.done=in.u8()!=0;r.next=in.number();r.rescues=in.number();
            f.place[i]=in.u8();f.pad[i]=in.u8()-1;f.day[i]=in.u8();f.nextCamp[i]=in.u8();
            for(int j=0;j<state.length;j++)state[j]=in.real();
            r.boat.restoreMotion(state);
        }
        for(int j=0;j<f.owner.length;j++)f.owner[j]=in.u8();
    }
}
