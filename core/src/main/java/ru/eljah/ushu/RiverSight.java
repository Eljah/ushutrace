package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Fleet helms see banks, openings and other hulls. Surface markers,
 * depth and water velocity are never observations for steering or practice. */
final class RiverSight {
    private RiverSight(){}
    static boolean limited(Race r){return r.fleet!=null;}

    // A headland can hide another raft even within the range of the mini-map.
    static boolean visible(Race r,double x,double s){
        return abs(s-r.station)<=TreeGap.REACH&&x>=r.river.left(s)&&x<=r.river.right(s)&&r.lineOfSight(x,s);
    }
    static boolean sees(Race r,Race other){
        return !limited(r)||visible(r,other.river.offset(other.boat.x,other.boat.y,other.station),other.station);
    }
    // Estimate side slip against stationary landmarks. Discard forward
    // travel along the hull, including its contribution during a turn.
    static double cross(Race r){
        double yaw=r.boat.yaw;
        double slip=r.boat.vx*cos(yaw)-r.boat.vy*sin(yaw);
        double across=slip*cos(yaw-r.river.direction(r.station));
        return abs(across)<.045?0:signum(across)*.10;
    }

    static double look(Race r){
        double ahead=8;
        while(ahead>2&&!r.lineOfSight(r.river.center(r.station+ahead),r.station+ahead))ahead-=2;
        return ahead;
    }
    static double aim(Race r,double look){
        Flow f=r.river;
        double s=r.station,centre=f.center(s+look);
        if(r.journey()){
            MillTrial mill=r.landmarks.mill;
            if(abs(mill.s-s)<36&&r.lineOfSight((mill.left+mill.right)*.5,mill.s))return mill.aim(s,look);
            return centre; // Pilot.route handles visible openings on long trips.
        }
        if(!r.visible(r.next))return centre;
        double gap=r.gaps[r.next].s,dist=gap-s;
        double approach=25;
        if(dist>=approach)return centre;
        return centre+(r.centre(r.next)-f.center(gap))*min(1,(approach-dist)/12)*min(1,(dist+4)/8);
    }
}
