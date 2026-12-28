package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Bounded, per-attempt telemetry. All timestamps use the race clock. */
final class MillLog {
    static final int CAPACITY=2048;
    private final Order[] orders=new Order[CAPACITY];
    private int total;
    private final Order[] pending=new Order[6];

    static final class Order {
        final int seat;
        final boolean back;
        int brace;
        final double sent,station;
        double start=Double.NaN,startStation;
        Order(int seat,boolean back,double sent,double station){
            this.seat=seat;this.back=back;this.sent=sent;this.station=station;
        }
        boolean started(){return !Double.isNaN(start);}
    }

    int size(){return min(CAPACITY,total);}
    int skipped(){return total-size();}
    Order order(int i){
        if(i<0||i>=size())throw new IndexOutOfBoundsException();
        return orders[(skipped()+i)%CAPACITY];
    }
    void sent(int seat,boolean back,double sent,double station){
        Order o=new Order(seat,back,sent,station);
        orders[total++%CAPACITY]=pending[seat]=o;
    }
    void stroke(int seat,boolean back,double sent,double started,double station){
        // An immediate training stroke has no preceding queue entry.
        if(pending[seat]==null||pending[seat].sent!=sent)sent(seat,back,sent,station);
        Order o=pending[seat];
        o.start=started;o.startStation=station;
        pending[seat]=null;
    }
    void brace(int seat,boolean down,double sent,double started,double station){
        brace(seat,down?Race.PLANT:Race.LIFT,sent,started,station);
    }
    void brace(int seat,int mode,double sent,double started,double station){
        if(Double.isNaN(started)||pending[seat]==null||pending[seat].sent!=sent){
            sent(seat,false,sent,station);
            pending[seat].brace=mode;
        }
        if(!Double.isNaN(started))stroke(seat,false,sent,started,station);
    }

    /** Distances in metres in the same cross-section system as the crest. */
    static final class Point {
        final double s,d;
        Point(double s,double d){this.s=s;this.d=d;}
        static Point project(Flow f,Boat b,double along){
            double x=b.worldX(0,along,.14),y=b.worldY(0,along,.14);
            double s=f.station(x,y,b.station);
            return new Point(s,f.offset(x,y,s));
        }
    }
    static final class Frame {
        final Point bow,stern;
        final double time;
        Frame(Flow f,Boat b,double time){
            this.time=time;
            bow=Point.project(f,b,2.4);
            stern=Point.project(f,b,-2.4);
        }
    }

    // When a long attempt fills the buffer, keep every second frame and the start.
    final Frame[] path=new Frame[1024];
    int count;
    Point bank,impact,lost;
    double bankTime,impactTime,lostTime;
    private double interval=.12;

    void sample(Race r){
        sample(r.river,r.boat,r.mill,r.time);
    }

    void sample(Flow f,Boat b,MillTrial m,double t){
        if(bank==null&&b.contacts>0){
            bank=nearestBank(f,b);
            bankTime=t;
        }
        if(impact==null&&!Double.isNaN(m.contact)){
            impact=new Point(m.s,m.contact);
            impactTime=t;
        }
        if(lost==null&&m.cleared){
            double a=f.direction(b.station);
            if(cos(b.yaw-a)<cos(MillTrial.MAX_YAW)||b.vx*sin(a)+b.vy*cos(a)<=0){
                lost=new Point(b.station,f.offset(b.x,b.y,b.station));
                lostTime=t;
            }
        }
        if(count>0&&t-path[count-1].time<interval&&!m.passed&&!m.failed)return;
        if(count==path.length){
            count/=2;
            for(int i=1;i<count;i++)path[i]=path[2*i];
            interval*=2;
        }
        path[count++]=new Frame(f,b,t);
    }

    // The simulator exposes a bank counter, so estimate the contact point
    // from the closest of the same 24 hull sections at the next sample.
    private Point nearestBank(Flow f,Boat b){
        double best=Double.MAX_VALUE,d=0,s=0;
        for(int side=-1;side<=1;side+=2)for(int i=0;i<12;i++){
            double a=.89*side,h=(i-5.5)*.4;
            double x=b.worldX(a,h,.14),y=b.worldY(a,h,.14);
            double local=f.station(x,y,b.station),off=f.offset(x,y,local);
            double left=off-f.left(local),right=f.right(local)-off;
            double taper=max(0,(abs(h)-1.8)/.6);
            double gap=min(left,right)-.31*sqrt(1-taper*taper);
            if(gap<best){
                best=gap;s=local;d=left<right?f.left(s):f.right(s);
            }
        }
        return new Point(s,d);
    }

    /** Index of the most recent frame at or before an order. */
    Frame at(double t){
        int lo=0,hi=count;
        while(lo+1<hi){
            int i=(lo+hi)/2;
            if(path[i].time<=t)lo=i;else hi=i;
        }
        return path[lo];
    }
}
