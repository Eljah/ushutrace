package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Surface cues shared by the player's automatic helm and all other crews.
 * The hydraulic solver keeps the depth and the precise velocity vector. */
final class RiverSight {
    private RiverSight(){}
    static final int UNKNOWN=-1,SLOW=0,MEDIUM=1,FAST=2;
    static boolean limited(Race r){return r.fleet!=null&&r.fleet.withEffort;}

    // Banks can hide the current even within the range of the mini-map.
    // Probe only after the ray is clear. No depth, even for the near field.
    static boolean visible(Race r,double x,double s){
        return abs(s-r.station)<=TreeGap.REACH&&x>=r.river.left(s)&&x<=r.river.right(s)&&r.lineOfSight(x,s);
    }
    static boolean sees(Race r,Race other){
        return !limited(r)||visible(r,other.river.offset(other.boat.x,other.boat.y,other.station),other.station);
    }
    static int foam(Race r,double x,double s){
        if(!visible(r,x,s))return UNKNOWN;
        double speed=r.river.speed(x,s);
        return speed<.45?SLOW:speed<.85?MEDIUM:FAST;
    }
    // The direction of the foam next to the raft, not a map of downstream eddies.
    static double cross(Race r){
        Flow f=r.river;
        double d=f.offset(r.boat.x,r.boat.y,r.station);
        if(!visible(r,d,r.station))return 0;
        double drift=f.drift(d,r.station);
        return abs(drift)<.045?0:signum(drift)*.10;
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
        int grade=foam(r,f.offset(r.boat.x,r.boat.y,s),s);
        double approach=grade==UNKNOWN?24:24+2*(.30+.35*grade);
        if(dist>=approach)return centre;
        return centre+(r.centre(r.next)-f.center(gap))*min(1,(approach-dist)/12)*min(1,(dist+4)/8);
    }

    // When foam in mid-channel barely moves, compare only two visible
    // alternatives, favouring a nearby line. No sounding along the route.
    static double channel(Race r,double look){
        Flow f=r.river;
        double t=r.station+look,centre=f.center(t);
        if(foam(r,centre,t)!=SLOW)return centre;
        double pitch=min(6,.22*f.width(t)),here=f.offset(r.boat.x,r.boat.y,r.station);
        if(pitch<2)return centre;
        double best=centre,score=0;
        for(int side=-1;side<=1;side+=2){
            double d=centre+side*pitch;
            if(d<f.left(t)+2||d>f.right(t)-2)continue;
            int grade=foam(r,d,t);
            if(grade<=SLOW)continue;
            double value=grade-.08*abs(here-d);
            if(value>score){score=value;best=d;}
        }
        return best;
    }
}
