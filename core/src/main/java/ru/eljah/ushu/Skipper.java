package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** Bot driver. Never writes poses or velocities. All manoeuvres use Race orders. */
final class Skipper {
    private final Pilot pilot=new Pilot();
    private final Passing passing=new Passing();
    private final int id;
    private int waiting,stuck,resumed;
    private double best=-1,retryTime;
    Skipper(int id){this.id=id;}
    void castOff(Race r,int ticks){
        if(ticks<135)r.command(8,true);
        else pilot.steer(r);
    }
    void steer(Fleet fleet){
        Race r=fleet.races[id];
        if(fleet.mode!=Fleet.RIVER&&fleet.tick<id*7)return;
        int elapsed=r.rescues>0&&r.flood!=null?5:5+id%4;
        if((fleet.tick-resumed)%elapsed!=0)return;
        Boat b=r.boat;
        if(fleet.mode==Fleet.RIVER&&fleet.launchAge(id)<10*60&&r.rescues==0&&r.station<35){
            castOff(r,fleet.launchAge(id));
            return;
        }
        if(r.rescues>0&&r.time<retryTime){
            // Leave room for the turn at the end of the preceding opening.
            pilot.steer(r);
            return;
        }
        if(r.station>best+.65){best=r.station;stuck=0;}
        else stuck+=elapsed;
        if(stuck>60*(r.flood==null?28:13+id)){
            if(!fleet.canRetry(r))return;
            passing.reset();
            r.rescue();
            if(r.flood!=null){retryTime=r.time+34;resumed=fleet.tick+1;}
            best=-1;stuck=waiting=0;
            return;
        }
        if(stuck>60*7&&stuck%390<115){
            r.command(8,true);
            return;
        }
        int n=fleet.goal(r);
        if(n>=0&&fleet.distance(id)<19){
            passing.reset();
            if(!approachClear(fleet,r,n)){
                if(b.vx*b.vx+b.vy*b.vy>2.8&&fleet.distance(id)<13)r.command(8,true);
                else pilot.steer(r);
                return;
            }
            double s=RouteSites.at(n)-r.river.origin();
            double edge=RouteSites.edge(r.river,n);
            double x=r.river.east(edge,s)-b.x,y=r.river.north(edge,s)-b.y;
            if(x*x+y*y<10){
                for(int seat=0;seat<6;seat++)if(!b.busy(seat))r.plant(seat);
                if(b.vx*b.vx+b.vy*b.vy>2.6)r.command(8,true);
                return;
            }
            double turn=atan2(x-b.vx*.9,y-b.vy*.9)-b.yaw;
            pilot.row(r,atan2(sin(turn),cos(turn))-.5*b.yawRate(),.16);
            return;
        }
        if(Passing.clearReach(r)&&((id>0||fleet.withEffort)&&passing.steer(r,pilot)||passing.alongside(r,pilot))){
            waiting=0;
            return;
        }
        boolean squeeze=r.flood!=null&&r.next<r.gaps.length&&r.gaps[r.next].s-r.station<22&&
                r.half(r.next)<4&&r.visible(r.next);
        boolean blocked=false;
        for(Race other:fleet.races)if(!other.done&&other!=r&&!fleet.onBank(other.slot)){
            double lead=other.station-r.station;
            if(lead<=.05||lead>10)continue;
            double x=other.boat.x-b.x,y=other.boat.y-b.y;
            if(x*x+y*y>108)continue;
            if(squeeze||lead<6.5&&abs(x*cos(b.yaw)-y*sin(b.yaw))<(r.flood==null?2.65:2.55)){
                blocked=true;break;
            }
        }
        if(blocked&&waiting<320){
            waiting+=elapsed;
            if(b.vx*b.vx+b.vy*b.vy>(r.flood==null?3.7:.64))r.command(8,true);
            return;
        }
        if(!blocked)waiting=0;
        pilot.steer(r);
    }

    // Avoid turning across the stern of a crew already hauling out. They
    // still have to earn the site, so recheck on every steering decision.
    private boolean approachClear(Fleet fleet,Race r,int n){
        for(Race other:fleet.races){
            if(other==r||fleet.onBank(other.slot))continue;
            double lead=other.station-r.station;
            if(fleet.moored(other.slot)){
                if(lead>=-1&&lead<8)return false;
            }else if(!other.done&&lead>2.8&&fleet.goal(other)==n&&fleet.distance(other.slot)<11){
                return false;
            }
        }
        return true;
    }
}
