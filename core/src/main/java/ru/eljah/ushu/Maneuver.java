package ru.eljah.ushu;

import static java.lang.Math.*;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;

/** Convert a visible objective into numbers a paddler can estimate. No race
 * or boat reference is kept in the decision or experience buffers. */
final class Maneuver {
    static final int REACH=0,TURN=1,GAP=2,LAND=3;
    private Maneuver(){}

    static boolean observe(CrewInitiative a,Race r,int now,int goal,boolean open){
        if(open){
            a.objective(REACH,0,0,0,0);
            return true;
        }
        if(r.fleet.stops[r.slot].approaching())return false;
        // Only inspect the shoreline on a scheduled observation. Continue
        // checking the same objective at launch, after the reaction delay.
        if(now%PaddlerMemory.PERIOD!=0&&a.pending()<0)return true;
        Flow f=r.river;
        double s=r.station;
        Boat b=r.boat;
        if(r.next<r.gaps.length&&r.gaps[r.next].s-s<=14&&r.visible(r.next)){
            TreeGap g=r.gaps[r.next];
            double distance=g.s+3.6-s;
            double lateral=r.centre(r.next)-f.offset(b.x,b.y,s);
            int shape=g.overhead()?3:r.half(r.next)<2?1:2;
            a.objective(GAP,g.s,shape,distance,lateral);
            return true;
        }
        if(goal<0)return false;
        double t=RouteSites.at(goal)-f.origin(),edge=RouteSites.edge(f,goal);
        if(!RiverSight.visible(r,edge,t))return false;
        double x=f.east(edge,t)-b.x,y=f.north(edge,t)-b.y;
        double range=max(0,sqrt(x*x+y*y)-3.25);
        a.objective(LAND,goal,RouteSites.side(goal),range,edge-f.offset(b.x,b.y,s));
        return true;
    }

    // Race.complete advances next only when the whole hull has cleared the wood.
    static void checkExit(CrewInitiative a,Race r){
        if(a.task==GAP&&r.station>=a.goal+3.6&&
                (r.next>=r.gaps.length||r.gaps[r.next].s>a.goal))a.exited();
    }
}
