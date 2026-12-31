package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** Bot driver. Never writes poses or velocities. All manoeuvres use Race orders. */
final class Skipper {
    final HelmPractice helm;
    private final Pilot pilot;
    private final Passing passing=new Passing();
    private final int id;
    private int waiting,stuck,resumed;
    private int rowing,lastHelm,coastUntil;
    private boolean finishing;
    private double best=-1,retryTime;
    Skipper(int id,int seed){
        this.id=id;
        helm=new HelmPractice(seed);
        pilot=new Pilot();
    }
    void castOff(Race r){
        double fromBank=r.river.offset(r.boat.x,r.boat.y,r.station)-r.river.left(r.station);
        if(fromBank<4.6&&sin(r.boat.yaw-r.river.direction(r.station))<-.7)helm.check();
        else pilot.steer(r);
    }
    static int interval(boolean closeQuarters){return closeQuarters?6:12;}
    void steer(Fleet fleet){
        Race r=fleet.races[id];
        if(!fleet.equalCrews&&fleet.mode!=Fleet.RIVER&&fleet.tick<id*7)return;
        boolean launch=fleet.mode==Fleet.RIVER&&fleet.launchAge(id)<Fleet.CAST_OFF_TICKS&&r.rescues==0;
        // Equal helms reassess the course five times per second. Keep the
        // finer cadence for the narrow cut and the turn away from shore.
        int elapsed=fleet.equalCrews?interval(launch||r.flood!=null):
                r.rescues>0&&r.flood!=null?5:5+id%4;
        if((fleet.tick-resumed)%elapsed!=0)return;
        helm.quiet();
        Boat b=r.boat;
        if(launch&&r.station<35){
            castOff(r);
            return;
        }
        if(fleet.withEffort)pilot.book.observe(r);
        if(fleet.withEffort&&fleet.mode==Fleet.RIVER&&!pilot.detour(r)&&pause(fleet,r,elapsed))return;
        if(r.rescues>0&&r.time<retryTime){
            // Leave room for the turn at the end of the preceding opening.
            pilot.steer(r);
            return;
        }
        boolean advanced=r.station>best+.65;
        if(advanced){best=r.station;stuck=0;}
        // Waiting for another raft to enter the cut is intentional. Count
        // only time spent trying to move, even if the queue stops completely.
        if(fleet.mode==Fleet.JAM&&yieldToTraffic(fleet,r,elapsed))return;
        if(!advanced)stuck+=elapsed;
        if(stuck>60*(r.flood==null?28:13+(fleet.equalCrews?0:id))&&fleet.reserveRetry(r)){
            passing.reset();
            pilot.stranded(r);
            r.rescue();
            if(r.flood!=null){retryTime=r.time+34;resumed=fleet.tick+1;}
            best=-1;stuck=waiting=0;
            return;
        }
        if(stuck>60*7&&stuck%390<115){
            helm.check();
            return;
        }
        int n=fleet.goal(r);
        if(n>=0&&fleet.distance(id)<19){
            passing.reset();
            if(!approachClear(fleet,r,n)){
                if(b.vx*b.vx+b.vy*b.vy>2.8&&fleet.distance(id)<13)helm.check();
                else pilot.steer(r);
                return;
            }
            double s=RouteSites.at(n)-r.river.origin();
            double edge=RouteSites.edge(r.river,n);
            double x=r.river.east(edge,s)-b.x,y=r.river.north(edge,s)-b.y;
            if(x*x+y*y<10){
                if(b.vx*b.vx+b.vy*b.vy>2.6)helm.check();
                else helm.brace();
                return;
            }
            if(fleet.withEffort){
                double distance=Math.sqrt(x*x+y*y);
                double closing=(x*b.vx+y*b.vy)/distance;
                if(distance<8&&closing>1.55){
                    helm.check();
                    return;
                }
            }
            double axis=r.river.direction(s);
            double sideways=abs(x*cos(axis)-y*sin(axis));
            // Leave room for downstream drift while crossing the reach.
            double lead=min(8,.75*max(0,sideways-2.5));
            double turn=atan2(x-b.vx*.8-lead*sin(axis),y-b.vy*.8-lead*cos(axis))-b.yaw;
            pilot.row(r,atan2(sin(turn),cos(turn))-.45*b.yawRate(),.16);
            return;
        }
        if(!pilot.detour(r)&&Passing.clearReach(r)&&((id>0||fleet.withEffort)&&passing.steer(r,pilot)||passing.alongside(r,pilot))){
            waiting=0;
            return;
        }
        if(fleet.mode!=Fleet.JAM&&yieldToTraffic(fleet,r,elapsed))return;
        pilot.steer(r);
    }

    private boolean yieldToTraffic(Fleet fleet,Race r,int elapsed){
        Boat b=r.boat;
        boolean squeeze=r.flood!=null&&r.next<r.gaps.length&&r.gaps[r.next].s-r.station<22&&
                r.half(r.next)<4&&r.visible(r.next);
        boolean blocked=false;
        for(Race other:fleet.races)if(!other.done&&other!=r&&!fleet.onBank(other.slot)){
            double lead=other.station-r.station;
            if(lead<=.05||lead>10||!RiverSight.sees(r,other))continue;
            double x=other.boat.x-b.x,y=other.boat.y-b.y;
            if(x*x+y*y>108)continue;
            if(squeeze||lead<6.5&&abs(x*cos(b.yaw)-y*sin(b.yaw))<(r.flood==null?2.65:2.55)){
                blocked=true;break;
            }
        }
        if(blocked&&waiting<320){
            waiting+=elapsed;
            if(b.vx*b.vx+b.vy*b.vy>(r.flood==null?3.7:.64))helm.check();
            return true;
        }
        if(!blocked)waiting=0;
        return false;
    }

    // Count observed strokes, not the crew's hidden reserve. Silence on a
    // clear straight leaves room for initiative, unlike an explicit rest order.
    private boolean pause(Fleet fleet,Race r,int elapsed){
        if(fleet.tick-lastHelm>elapsed)coastUntil=0;
        lastHelm=fleet.tick;
        boolean drifting=fleet.tick<coastUntil;
        Boat b=r.boat;
        boolean working=false;
        for(int i=0;i<6;i++)if(b.stroking(i)){working=true;break;}
        if(!drifting){
            if(working)rowing+=elapsed;
            if(rowing<helm.notebook.workTicks())return false;
        }
        if(!clearToDrift(fleet,r,drifting)){
            coastUntil=0;
            return false;
        }
        if(!drifting){
            rowing=waiting=stuck=0;
            passing.reset();
            finishing=true;
        }
        if(finishing){
            // Let the last drive finish, then check excess way once before
            // leaving the helm quiet. The backstroke uses normal crew orders.
            coastUntil=fleet.tick+helm.notebook.restTicks();
            if(!working){
                finishing=false;
                helm.notebook.planRest();
                if(b.vx*b.vx+b.vy*b.vy>1.5*1.5)helm.check();
            }
        }
        return true;
    }

    private boolean clearToDrift(Fleet fleet,Race r,boolean drifting){
        Boat b=r.boat;
        if(fleet.stops[id].approaching()||fleet.distance(id)<TreeGap.REACH||
                !Passing.clearReach(r)||b.grounded()||r.onWood())return false;
        double s=r.station;
        if(r.visible(r.next)&&(!drifting||r.gaps[r.next].s-s<24))return false;
        for(Race other:fleet.races)if(other!=r&&(!other.done||fleet.moored(other.slot))&&
                abs(other.station-s)<=14&&RiverSight.sees(r,other))return false;
        double d=r.river.offset(b.x,b.y,s),heading=r.river.direction(s);
        double lateral=b.vx*cos(heading)-b.vy*sin(heading);
        if(cos(b.yaw-heading)<(drifting?.91:.99)||abs(b.yawRate())>(drifting?.25:.05)||
                abs(lateral)>(drifting?.32:.16))return false;
        double ahead=s+12;
        return min(d-r.river.left(s),r.river.right(s)-d)>3.5&&
                r.lineOfSight(r.river.center(ahead),ahead)&&
                cos(r.river.direction(ahead)-heading)>.99;
    }

    // Avoid turning across the stern of a crew already hauling out. They
    // still have to earn the site, so recheck on every steering decision.
    private boolean approachClear(Fleet fleet,Race r,int n){
        for(Race other:fleet.races){
            if(other==r||fleet.onBank(other.slot)||!RiverSight.sees(r,other))continue;
            double lead=other.station-r.station;
            if(fleet.moored(other.slot)){
                if(lead>=-1&&lead<8)return false;
            }else if(!other.done&&lead>2.8&&fleet.goal(other)==n&&fleet.distance(other.slot)<11){
                return false;
            }
        }
        return true;
    }

    void snapshot(Snapshot s,Fleet fleet){
        waiting=s.i(waiting);stuck=s.i(stuck);resumed=s.i(resumed);
        rowing=s.i(rowing);lastHelm=s.i(lastHelm);coastUntil=s.i(coastUntil);
        finishing=s.b(finishing);best=s.d(best);retryTime=s.d(retryTime);
        passing.snapshot(s,fleet);pilot.snapshot(s,fleet.races[id].river);
    }
}
