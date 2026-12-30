package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** Bot driver. Never writes poses or velocities. All manoeuvres use Race orders. */
final class Skipper {
    private final Pilot pilot=new Pilot();
    private final int id;
    private int waiting,stuck,resumed;
    private double best=-1,retryTime;
    Skipper(int id){this.id=id;}
    void steer(Fleet fleet){
        Race r=fleet.races[id];
        if(fleet.tick<id*7)return;
        int elapsed=r.rescues>0&&r.flood!=null?5:5+id%4;
        if((fleet.tick-resumed)%elapsed!=0)return;
        Boat b=r.boat;
        if(r.rescues>0&&r.time<retryTime){
            // Leave room for the turn at the end of the preceding opening.
            pilot.steer(r);
            return;
        }
        if(r.station>best+.65){best=r.station;stuck=0;}
        else stuck+=elapsed;
        if(stuck>60*(r.flood==null?28:13+id)){
            if(!fleet.canRetry(r))return;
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
        boolean squeeze=r.next<r.gaps.length&&r.gaps[r.next].s-r.station<22&&
                r.half(r.next)<4&&r.visible(r.next);
        boolean blocked=false;
        for(Race other:fleet.races)if(!other.done&&other!=r){
            double lead=other.station-r.station;
            if(lead<=.05||lead>10)continue;
            double x=other.boat.x-b.x,y=other.boat.y-b.y;
            if(x*x+y*y>108)continue;
            if(squeeze||abs(x*cos(b.yaw)-y*sin(b.yaw))<2.55&&lead<6.5){blocked=true;break;}
        }
        if(blocked&&waiting<320){
            waiting+=elapsed;
            if(b.vx*b.vx+b.vy*b.vy>.64)r.command(8,true);
            return;
        }
        if(!blocked)waiting=0;
        pilot.steer(r);
    }
}
