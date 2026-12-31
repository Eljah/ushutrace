package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;

/** One caught paddler. The flexible twig and the seated person's reach compete
 * for the same travel. Only motion of the seat relative to the tree can pull
 * someone off the raft. Timers can release the twig, never dislodge a person. */
final class BranchContact {
    private static final double REACH=.50;
    private static final int RECOIL=36;
    private double start,side,span,travel,peak;
    private int direction,age,rest,stalled,rebound;
    private boolean dragged;

    void reset(){
        start=side=span=travel=peak=0;
        direction=age=rest=stalled=rebound=0;
        dragged=false;
    }
    void begin(double seat,double across,double height,double speed,double roll){
        reset();
        start=seat;
        side=across;
        direction=speed<0?-1:1;
        double normal=abs(speed);
        rest=60+(int)ceil(60*min(3,normal));
        // Draw the give of this branch once, not a new chance to fall every
        // frame. A grazing contact at the tips slips much sooner.
        double catchDepth=max(0,min(1,(height-Brush.CLEARANCE)/.18));
        double grip=.22+.38*min(1,normal/2.8);
        span=(REACH+.42*(grip-roll))*(.35+.65*catchDepth);
    }
    boolean snagged(){return direction!=0;}
    boolean blocked(){return rest>0;}
    int remaining(){return rest;}
    double extension(){return direction*travel;}
    double deflection(){return min(REACH,travel);}
    double touchX(){return side;}
    double rebound(){return rebound/(double)RECOIL;}
    boolean dragged(){return dragged&&rebound>0;}
    double pull(){
        if(dragged())return rebound();
        if(rest==0)return 0;
        double recoil=snagged()?.40+.60*travel/REACH:.16+.50*rebound();
        return min(1,(age+1)/5.)*(snagged()?1:min(1,rest/16.))*recoil;
    }
    void release(){
        if(snagged())rebound=RECOIL;
        direction=0;
    }
    void tick(){
        if(rebound>0)rebound--;
        if(rest==0)return;
        // A paddler can recover from the blow before the hull has crept
        // half a metre. Keep the seat occupied until the twig lets go.
        age=min(240,age+1);
        if(rest>1||!snagged())rest--;
    }
    void advance(Boat b,int seat,CrewLife life,Brush.Zone zone,double along,double across){
        if(!snagged())return;
        // Signed displacement from the first touch, not an integral of
        // positive speeds. Rocking back and forth cannot accumulate travel.
        double d=direction*(along-start);
        if(life.action()==CrewLife.OVERBOARD||d<peak-.035||
                across<zone.left||across>zone.right||abs(across-side)>.52){
            release();return;
        }
        travel=max(0,d);
        if(d>peak+.001){peak=d;stalled=0;}
        else if(++stalled>=60){release();return;} // half a second at 120 Hz
        double nx=direction*zone.sn,ny=direction*zone.cs;
        b.branchDrag(seat,nx,ny,min(REACH,min(span,travel)),1./120);
        if(travel>=min(span,REACH)){
            if(span>=REACH){
                life.overboard();
                dragged=true;
                rest=0;
            }
            release();
        }
    }
    void snapshot(Snapshot s){
        start=s.d(start);side=s.d(side);span=s.d(span);travel=s.d(travel);peak=s.d(peak);
        direction=s.i(direction);age=s.i(age);rest=s.i(rest);stalled=s.i(stalled);
        rebound=s.i(rebound);dragged=s.b(dragged);
        if(s.reading&&(!(abs(start)<100&&abs(side)<10000&&span>=0&&span<=1&&
                travel>=0&&travel<100&&peak>=0&&peak<100)||direction< -1||direction>1||
                age<0||age>240||rest<0||rest>240||stalled<0||stalled>60||
                rebound<0||rebound>RECOIL||snagged()&&(rest==0||span==0||dragged)))throw Snapshot.invalid();
    }
}
