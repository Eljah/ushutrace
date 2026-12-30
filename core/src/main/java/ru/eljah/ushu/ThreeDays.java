package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import static java.lang.Math.*;

/** Linked race, measured in 60 Hz ticks from each boat's own departure.
 * A night is compressed. Queueing, missed approaches and repairs still count. */
final class ThreeDays {
    static final int[] LAST_MEAL={105495,121673,148923};
    static final int NIGHT=22*60;
    final int[] day,until,elapsed,legStart,meals,missed;
    final int[][] times,berth;
    private final Fleet f;
    ThreeDays(Fleet f,int[] day){
        this.f=f; this.day=day;
        int n=day.length;
        until=new int[n];elapsed=new int[n];meals=new int[n];legStart=new int[n];missed=new int[n];
        times=new int[n][3];berth=new int[n][2];
        for(int i=0;i<n;i++)elapsed[i]=max(0,f.launchAge(i));
    }
    boolean night(int i){return until[i]!=0;}
    int remaining(int i){return max(0,(until[i]-f.tick+59)/60);}
    int score(int i){return max(0,elapsed[i]-meals[i]*3600);}
    int rank(int i){
        int place=1;
        for(int j=0;j<day.length;j++)if(j!=i&&f.races[j].done&&
                (score(j)<score(i)||score(j)==score(i)&&j<i))place++;
        return place;
    }
    // A later starter can still beat an early finisher. Bound the best time
    // of each unfinished boat even if every remaining lunch is credited.
    boolean settled(int i){
        if(!f.races[i].done)return false;
        int time=score(i);
        for(int j=0;j<day.length;j++)if(!f.races[j].done){
            int best=max(0,elapsed[j]-3*3600);
            if(best<time||best==time&&j<i)return false;
        }
        return true;
    }
    boolean lastMeal(Race r){
        return !f.stops[r.slot].ate()&&r.river.origin()+r.station>=LAST_MEAL[day[r.slot]]-45;
    }
    int first(int i){return day[i]==0?0:day[i]==1?RouteSites.FIRST_FEST:f.limit;}
    int limit(int i){return day[i]==0?RouteSites.FIRST_FEST:f.limit;}
    void meal(int i){if(meals[i]<=day[i])meals[i]++;}
    void clock(int i){
        if(f.onBank(i)||f.races[i].done)return;
        if(!night(i)){elapsed[i]++;return;}
        if(f.tick<until[i])return;
        if(!f.leaveBank(i)){elapsed[i]++;return;}
        until[i]=0;
        elapsed[i]++;
        f.nextDay(i);
        for(int seat=0;seat<6;seat++){
            MatchOrders q=f.orders[i];
            q.effort(seat).sleep();
            q.life(seat).sleep();
        }
    }
    void moor(int i,int n,double station,double edge){
        Race r=f.races[i];
        int d=day[i];
        times[i][d]=score(i)-legStart[i];
        legStart[i]=score(i);
        berth[i][d]=RouteSites.PADS[n];
        until[i]=f.tick+NIGHT;
        r.boat.beach(station,edge,RouteSites.side(n));
        r.station=station;
        f.stops[i].reset();
        MatchOrders q=f.orders[i];
        q.relaunched();q.ashore=true;q.enjoying=false;
        for(int j=0;j<6;j++)q.life(j).interrupt();
        r.say("Зачалились");
    }
    void check(int i){
        Race r=f.races[i];
        if(r.done){times[i][2]=score(i)-legStart[i];return;}
        if(!f.stops[i].ate()&&r.station+r.river.origin()>LAST_MEAL[day[i]]+3.2){
            retry(i,LAST_MEAL[day[i]]);
        }else if(day[i]<2&&r.station+r.river.origin()>RouteSites.at(limit(i)-1)+4){
            int n=first(i);
            while(n<limit(i)&&!f.free(n))n++;
            if(n<limit(i))retry(i,RouteSites.at(n));
        }
    }
    private void retry(int i,int at){
        // Only move upstream, retaining all accumulated damage and time.
        double station=at-f.races[i].river.origin();
        // A wide crossing needs more upstream room. On repeated misses
        // vary the run-up so the boat does not replay the same failed path.
        double runway=min(ShoreStop.APPROACH,max(13+4.*missed[i],.45*f.races[i].river.width(station)));
        if(f.retryApproach(i,station-runway)){
            missed[i]++;
            f.races[i].say("Повторный заход");
        }
    }

    void snapshot(Snapshot s){
        s.ints(until); s.ints(elapsed); s.ints(legStart); s.ints(meals); s.ints(missed);
        for(int[] a:times)s.ints(a);
        for(int[] a:berth)s.ints(a);
    }
}
