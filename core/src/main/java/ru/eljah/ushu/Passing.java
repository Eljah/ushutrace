package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Choose a side before reaching the stern. Keep it until our own stern is clear. */
final class Passing {
    private static final double MARGIN=Boat.BEAM/2+.36, SPACE=Boat.BEAM+1.13;
    private final TrafficForecast forecast=new TrafficForecast();
    private Race leader;
    private int side;
    private double lane;

    void reset(){leader=null;}

    // When a boat draws alongside, hold a parallel course until there is
    // space to turn back towards the centre. The player can always steer manually.
    boolean alongside(Race r,Pilot pilot){
        if(leader!=null)return false;
        double s=r.station;
        if(r.next<r.gaps.length&&r.gaps[r.next].s-s<15&&(!RiverSight.limited(r)||r.visible(r.next)))return false;
        for(Race other:r.fleet.races){
            if(other==r||other.done||r.fleet.onBank(other.slot)||abs(other.station-s)>4.2||!RiverSight.sees(r,other))continue;
            double d=offset(r),diff=d-offset(other);
            if(abs(diff)<1.8||abs(diff)>4.8||abs(d)>3.1)continue;
            double t=s+8;
            Flow f=r.river;
            double course=f.direction(s);
            double drift=r.boat.vx*cos(course)-r.boat.vy*sin(course);
            double lane=max(f.left(t)+MARGIN,min(f.right(t)-MARGIN,
                    f.center(t)+signum(diff)*SPACE*.5-1.3*drift));
            if(RiverSight.limited(r)?!RiverSight.visible(r,lane,t):f.waterDepth(lane,t)<.5)return false;
            double angle=atan2(f.east(lane,t)-r.boat.x,f.north(lane,t)-r.boat.y)-r.boat.yaw;
            pilot.row(r,atan2(sin(angle),cos(angle))-.55*r.boat.yawRate(),.13);
            return true;
        }
        return false;
    }

    // Keep the route pilot in control near piers, flooded trees and the mill.
    static boolean clearReach(Race r){
        if(r.flood!=null)return false;
        double s=r.station;
        if(r.landmarks!=null){
            if(abs(s-r.landmarks.mill.s)<40||abs(s-r.landmarks.rail)<155)return false;
            for(YushutBridge bridge:r.landmarks.crossings)if(abs(bridge.s-s)<26)return false;
            for(IletBridge bridge:r.landmarks.bridges)if(abs(bridge.s-s)<26)return false;
        }
        if(r.islandWood!=null)for(int i=0;i<r.islandWood.trees.size();i++)
            if(abs(r.islandWood.trees.get(i).rootStation-s)<36)return false;
        return true;
    }

    boolean steer(Race r,Pilot pilot){
        Fleet f=r.fleet;
        double s=r.station;
        if(leader!=null&&(leader.done||leader.station<s-6||leader.station>s+18||!RiverSight.sees(r,leader)))reset();
        Race target=leader;
        if(target==null){
            for(Race other:f.races){
                double ahead=other.station-s;
                if(other==r||other.done||f.onBank(other.slot)||ahead<.05||ahead>15||!RiverSight.sees(r,other))continue;
                if(ahead<3&&abs(offset(other)-offset(r))>SPACE)continue;
                if(target==null||other.station<target.station)target=other;
            }
        }
        if(target==null)return false;
        Flow water=r.river;
        Boat b=r.boat;
        double here=water.offset(b.x,b.y,s),there=offset(target);
        double lead=target.station-s;
        if(leader==null&&(abs(here-there)>6||!r.lineOfSight(there,target.station)))return false;
        double left=water.left(s)+MARGIN,right=water.right(s)-MARGIN;
        for(int j=3;j<=18;j+=3){
            if(RiverSight.limited(r)&&j==18&&!r.lineOfSight(water.center(s+j),s+j))return false;
            left=max(left,water.left(s+j)+MARGIN);
            right=min(right,water.right(s+j)-MARGIN);
        }
        for(int i=r.next;i<r.gaps.length&&r.gaps[i].s<=s+15;i++){
            TreeGap g=r.gaps[i];
            boolean seen=r.visible(i);
            if(RiverSight.limited(r)&&!seen)continue;
            if(!seen||g.overhead()||g.right-g.left<2*MARGIN+SPACE||lead< -2){
                reset();
                return false;
            }
            left=max(left,g.left+MARGIN);
            right=min(right,g.right-MARGIN);
        }
        if(right<left)return false;
        if(leader==null){
            double port=quality(r,target,-1,here,there,left,right);
            double starboard=quality(r,target,1,here,there,left,right);
            if(max(port,starboard)==Double.NEGATIVE_INFINITY)return false;
            if(RiverSight.limited(r)){
                side=forecast.choose(r,target,here,lane(there,-1,left,right),lane(there,1,left,right),port,starboard);
                if(side==0){
                    // Hold station rather than committing to an unsafe side.
                    if(lead<7&&b.vx*b.vx+b.vy*b.vy>2.5)r.command(8,true);
                    return true;
                }
            }else side=starboard>port?1:-1;
            leader=target;
            lane=lane(there,side,left,right);
        }
        double d=lane(there,side,left,right);
        if(side*(d-there)<Boat.BEAM+.22||!open(r,target,here,d)){
            reset();
            return false;
        }
        // Avoid chasing every sideways oscillation of the other crew.
        lane=max(left,min(right,lane+.18*(d-lane)));
        double heading=water.direction(s);
        double lateral=b.vx*cos(heading)-b.vy*sin(heading);
        double aim=lane-1.5*lateral;
        double angle=atan2(water.east(aim,s+7)-b.x,water.north(aim,s+7)-b.y)-b.yaw;
        double turn=atan2(sin(angle),cos(angle))-.62*b.yawRate();
        if(lead>3&&lead<5.8&&abs(here-there)<Boat.BEAM+.2){
            // Don't accelerate straight into the stern during the lane change.
            pilot.row(r,turn,.03);
        }else if(abs(turn)<.34){
            // A quicker, longer legal paddle path, through the same queue as a swipe.
            double pace=RiverSight.limited(r)?CaptainStyle.forHelm(r.slot).sprint:1.26;
            r.voiceCommand(6,false,pace+min(.08,.52*turn),1.72);
            r.voiceCommand(7,false,pace+min(.08,-.52*turn),1.72);
        }else pilot.row(r,turn,.12);
        return true;
    }

    private static double lane(double there,int side,double left,double right){
        return max(left,min(right,side*max(SPACE*.54,side*there+SPACE)));
    }
    private static double offset(Race r){
        return r.river.offset(r.boat.x,r.boat.y,r.station);
    }
    private static double quality(Race r,Race target,int side,double here,double there,double left,double right){
        double d=lane(there,side,left,right);
        if(side*(d-there)<Boat.BEAM+.22||side*(here-there)<-1.2||!open(r,target,here,d))
            return Double.NEGATIVE_INFINITY;
        double speed;
        if(RiverSight.limited(r)){
            int foam=RiverSight.foam(r,d,r.station+9);
            if(foam==RiverSight.UNKNOWN)return Double.NEGATIVE_INFINITY;
            speed=.30+.35*foam;
        }else speed=r.river.speed(d,r.station+9);
        return speed-.25*abs(here-d)+.2*min(d-left,right-d);
    }

    private static boolean open(Race r,Race target,double here,double d){
        for(Race other:r.fleet.races){
            if(other==target||other==r||other.done&&!r.fleet.moored(other.slot))continue;
            double lead=other.station-r.station;
            if(lead< -5||lead>max(7,target.station-r.station+5.5)||!RiverSight.sees(r,other))continue;
            double x=offset(other);
            if(abs(d-x)<Boat.BEAM+.3||lead>0&&(d-x)*(here-x)<0)return false;
        }
        for(int j=3;j<=18;j+=3){
            double x=here+(d-here)*min(1,j/8.);
            if(RiverSight.limited(r)){
                if((j==9||j==18)&&!RiverSight.visible(r,x,r.station+j))return false;
            }else if(min(r.river.waterDepth(x-Boat.PONTOON_OFFSET,r.station+j),
                   r.river.waterDepth(x+Boat.PONTOON_OFFSET,r.station+j))<.35)return false;
        }
        return true;
    }

    void snapshot(Snapshot s,Fleet fleet){
        int id=s.i(leader==null?-1:leader.slot);
        if(id< -1||id>=fleet.races.length)throw Snapshot.invalid();
        leader=id<0?null:fleet.races[id];
        side=s.i(side);lane=s.d(lane);
    }
}
