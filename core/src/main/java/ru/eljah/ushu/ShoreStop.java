package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** A voluntary shore stop. The clock, opponents and crew recovery keep running.
 * Until the work finishes, casting off leaves the original frame and stores intact. */
final class ShoreStop {
    private static final int REPAIR=1,LUNCH=2,DRY=4;
    private int site,hold,remaining,initial,work,cooldown,provisions=3;
    private boolean requested,ate,last;
    boolean ate(){return ate;}
    private double minutes;
    boolean ashore(){return remaining>0;}
    boolean approaching(){return requested&&!ashore();}
    boolean repairing(){return (work&REPAIR)!=0;}
    boolean drying(){return (work&DRY)!=0;}
    boolean eating(){return (work&LUNCH)!=0;}
    int elapsed(){return remaining>0?initial-remaining:0;}
    int seconds(){return (remaining+59)/60;}
    void newDay(){minutes=0;ate=last=false;}
    void reset(){remaining=hold=site=work=0;requested=false;}
    int nearest(Race r){
        int p=ShoreSites.next(r.station+r.river.origin()-3.2);
        return abs(p)>r.fleet.finish+r.river.origin()?0:p;
    }
    private static int needs(MatchOrders q,boolean meal){
        int work=meal?LUNCH:0;
        for(int i=0;i<6;i++)if(q.life(i).needsDrying())work|=DRY;
        return work;
    }
    boolean meal(){return !ate&&provisions>0&&(minutes>=36||last);}
    boolean available(Race r){
        return r.boat.damage.repairSeconds()>0||needs(r.fleet.orders[r.slot],meal())!=0;
    }
    double distance(Race r){return abs(nearest(r))-r.river.origin()-r.station;}
    void toggle(Fleet f,int id){
        Race r=f.races[id];
        if(ashore()){
            if(f.leaveBank(id)){reset();cooldown=f.tick+180;}
            return;
        }
        if(requested){reset();cooldown=f.tick+180;return;}
        if(!f.withEffort||!available(r)||nearest(r)==0)return;
        requested=true;
        f.orders[id].enjoying=false;
        f.orders[id].clearPending();
    }
    private static boolean repairWorthwhile(Fleet f,Race r){
        boolean narrow=r.rescues>0||r.visible(r.next)&&2*r.half(r.next)<Boat.BEAM+.7;
        return CaptainStyle.forHelm(r.slot).repair(r.boat.damage.beam(),f.distance(r.slot),narrow);
    }
    boolean steer(Fleet f,int id,boolean auto){
        Race r=f.races[id];
        Boat b=r.boat;
        if(f.tour!=null)last=f.tour.lastMeal(r);
        if(!requested&&auto&&f.tick>=cooldown&&(f.tick%30==0||r.rescues>0&&f.mode==Fleet.JAM)&&
                (repairWorthwhile(f,r)||needs(f.orders[id],meal())!=0)&&
                nearest(r)!=0&&distance(r)<25)toggle(f,id);
        if(!requested)return false;
        int p=nearest(r);
        if(p==0||site!=0&&p!=site){reset();return false;}
        site=p;
        double s=abs(p)-r.river.origin();
        if(!auto||s-r.station>23)return false;
        double d=p<0?r.river.left(s):r.river.right(s);
        double x=r.river.east(d,s)-b.x,y=r.river.north(d,s)-b.y;
        // A missed approach can pin the bow against branches downstream.
        // Release the helm so the route pilot can turn out or request a rescue.
        if(r.station>s+2&&x*x+y*y>3.25*3.25&&b.vx*b.vx+b.vy*b.vy<.25*.25&&
                (r.onWood()||b.grounded())){
            reset();
            cooldown=f.tick+60*60;
            return false;
        }
        if(!r.lineOfSight(d,s)&&x*x+y*y>49)return false;
        if(f.tick%6!=0)return true;
        if(x*x+y*y<10.5){
            for(int seat=0;seat<6;seat++)if(!b.busy(seat))r.plant(seat);
        }else{
            double a=atan2(x-.95*b.vx,y-.95*b.vy)-b.yaw;
            double turn=atan2(sin(a),cos(a))-.65*b.yawRate();
            if(x*x+y*y<22&&b.vx*b.vx+b.vy*b.vy>3.4)r.command(8,true);
            else{
                if(turn>-.17)r.command(6,false);
                if(turn<.17)r.command(7,false);
                if(abs(turn)>.9)r.command(turn>0?7:6,true);
            }
        }
        return true;
    }
    void check(Fleet f,int id,double dt){
        minutes+=dt;
        if(!requested||site==0)return;
        Race r=f.races[id];
        Boat b=r.boat;
        double s=abs(site)-r.river.origin(),edge=site<0?r.river.left(s):r.river.right(s);
        if(abs(s-r.station)>4){hold=0;return;}
        double x=r.river.east(edge,s)-b.x,y=r.river.north(edge,s)-b.y;
        if(x*x+y*y>3.25*3.25||b.vx*b.vx+b.vy*b.vy>36/12.96){hold=0;return;}
        for(ShoreStop other:f.stops)if(other!=this&&other.ashore()&&other.site==site){hold=0;return;}
        MatchOrders q=f.orders[id];
        for(int i=0;i<6;i++)if(q.life(i).action()==CrewLife.OVERBOARD){hold=0;return;}
        if(++hold<24)return;
        int cost=b.damage.repairSeconds();
        work=needs(q,meal())|(cost>0?REPAIR:0);
        if(work==0){reset();return;}
        initial=remaining=60*(cost+(eating()?60:0)+((work&DRY)!=0?90:0));
        b.beach(s,edge,site<0?-1:1);
        r.station=s;
        q.relaunched();
        q.ashore=true;
        for(int i=0;i<6;i++){
            q.life(i).interrupt();
            q.life(i).pack();
        }
    }
    void waitAtBank(Fleet f,int id){
        minutes+=f.minutes(id);
        if(remaining>1){remaining--;return;}
        MatchOrders q=f.orders[id];
        if(repairing())f.races[id].boat.damage.repair();
        if(eating()){ate=true;provisions--;if(f.tour!=null)f.tour.meal(id);}
        for(int i=0;i<6;i++){
            if(eating()){q.life(i).lunch();q.effort(i).lunch();}
            if(drying())q.life(i).dry();
        }
        work=0;
        if(f.leaveBank(id)){reset();cooldown=f.tick+180;}
    }

    void snapshot(Snapshot s){
        site=s.i(site); hold=s.i(hold); remaining=s.i(remaining); initial=s.i(initial);
        work=s.i(work); cooldown=s.i(cooldown); provisions=s.i(provisions);
        minutes=s.d(minutes);
        requested=s.b(requested); ate=s.b(ate); last=s.b(last);
    }
}
