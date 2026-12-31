package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Flow;

/** Navigation by sight. In a race only the captain turns bearings into orders. */
final class Pilot {
    final PassageBook book=new PassageBook();
    private double route(Race race,double target,double look,boolean limited){
        Flow f=race.river;
        double s=race.station;
        if(Math.abs(f.origin()+s-MillTrial.CREST)<36)return target;
        double centre=f.center(s+look);
        if(race.next<race.gaps.length&&race.visible(race.next)){
            TreeGap gap=race.gaps[race.next];
            double dist=gap.s-s;
            double offset=race.centre(race.next)-f.center(gap.s);
            if(limited)offset+=book.aim(race,race.next);
            // Pass under the high end with room for both the crew and the floats.
            if(gap.overhead()){
                double slope=gap.clearance(1)-gap.height;
                if(Math.abs(slope)>.01){
                    double limit=.95+(1.64-gap.height)/Math.abs(slope);
                    offset+=Math.signum(slope)*Math.max(0,.5*(race.half(race.next)-1.3+limit));
                }
            }
            double fade=Math.min(1,(TreeGap.REACH-dist)/15)*Math.min(1,(dist+4)/6);
            double d=f.offset(race.boat.x,race.boat.y,s);
            double drift=limited?RiverSight.cross(race):f.drift(d,s);
            double angle=f.direction(s);
            double side=race.boat.vx*Math.cos(angle)-race.boat.vy*Math.sin(angle);
            return centre+fade*(offset+.75*(offset-d)-4*drift-(gap.overhead()?2.5*side:0));
        }
        if(limited){
            if(f.origin()+s>=GeoRiver.MOUTH&&!detour(race))
                return visibleArm(race,look);
            return centre;
        }
        // Shoals can reach the centreline after the flood recedes. Seek
        // sufficient depth without steering all the way to the far bank.
        double position=f.offset(race.boat.x,race.boat.y,s);
        for(double t=s+6;t<s+30;t+=3){
            // Check the projected float tracks as well as mid-channel.
            if(f.waterDepth(f.center(t),t)>.31&&f.waterDepth(position-.89,t)>.26&&
                    f.waterDepth(position+.89,t)>.26)continue;
            double value=0,side=0;
            for(double d=f.left(t)+2;d<f.right(t)-2;d+=.75){
                double quality=Math.min(.65,f.waterDepth(d,t))-.02*Math.abs(d);
                if(quality>value){value=quality;side=d;}
            }
            return centre+side*Math.min(1,(s+30-t)/10);
        }
        return target;
    }
    // Look for the outline of a visible island. Keep an arm already entered.
    // Near the centre prefer port so small oscillations don't switch sides.
    private double visibleArm(Race r,double look){
        Flow f=r.river;
        double t=r.station+look,centre=f.center(t);
        if(!(f instanceof GeoRiver))return centre;
        GeoRiver geo=(GeoRiver)f;
        double scout=r.station+36;
        if(!island(r,geo,f.center(scout),scout)){
            scout=t;
            if(!island(r,geo,centre,t))return centre;
        }
        double here=f.offset(r.boat.x,r.boat.y,r.station);
        double pitch=Math.min(18,.26*f.width(scout)),entry=Math.min(18,.26*f.width(t));
        int side=here>centre+3?1:-1;
        for(int j=0;j<2;j++,side=-side){
            double far=f.center(scout)+side*pitch,close=centre+side*entry;
            if(!RiverSight.visible(r,far,scout)||geo.islandAt(far,scout)||
                    !RiverSight.visible(r,close,t)||geo.islandAt(close,t))continue;
            double lane=Math.max(here-6,Math.min(here+6,close));
            for(IletBridge b:r.landmarks.bridges)if(Math.abs(b.s-t)<15)
                lane=Math.max(b.lo+4,Math.min(b.hi-4,lane));
            if(RiverSight.visible(r,lane,t)&&!geo.islandAt(lane,t))return lane;
        }
        return centre;
    }
    private static boolean island(Race r,GeoRiver geo,double x,double s){
        return RiverSight.visible(r,x,s)&&geo.islandAt(x,s);
    }

    // Choose a continuous track through the wide Ilet at the actual stage.
    // Test the entire width of the raft and both pier lines. The hard cost
    // of stranding dominates the preference for a deeper, faster channel.
    private static final int ROWS=32, LANES=85;
    private static final double STEP=5, PITCH=1.5;
    private final double[] cost=new double[LANES],prev=new double[LANES],track=new double[ROWS];
    private final int[] parent=new int[ROWS*LANES];
    private Flow reach;
    private double origin;
    private static double lane(int j){return (j-LANES/2)*PITCH;}
    private double laneCost(Race race,double d,double s){
        Flow f=race.river;
        if(d<f.left(s)+2||d>f.right(s)-2)return 1e5;
        for(IletBridge b:race.landmarks.bridges)if(Math.abs(b.s-s)<8){
            double gap=Math.min(Math.abs(b.lo-d),Math.abs(b.hi-d))-b.radius;
            if(gap<4)return 1e5;
        }
        double depth=Math.min(f.waterDepth(d,s),Math.min(f.waterDepth(d-1.4,s),f.waterDepth(d+1.4,s)));
        if(depth<.21)return 1e4;
        double shore=Math.min(f.waterDepth(d-3,s),f.waterDepth(d+3,s));
        return 3-Math.min(2,depth)-.7*Math.min(1.2,f.speed(d,s))
                +150*Math.max(0,.32-depth)+4*Math.max(0,.7-shore)+.004*Math.abs(d);
    }
    private void planIlet(Race race,double offset){
        reach=race.river;
        origin=STEP*Math.floor(race.station/STEP);
        for(int i=0;i<ROWS;i++){
            double s=origin+i*STEP;
            for(int j=0;j<LANES;j++){
                double d=lane(j),diff=d-offset;
                double score;
                // A new plan must start in this arm of the river, even if
                // the other arm is deeper throughout its length.
                if(i==0)score=Math.abs(diff)>3?1e8:.8*diff*diff;
                else{
                    score=Double.MAX_VALUE;
                    for(int k=Math.max(0,j-2);k<=Math.min(LANES-1,j+2);k++){
                        double v=prev[k]+.4*(k-j)*(k-j);
                        if(v<score){score=v;parent[i*LANES+j]=k;}
                    }
                }
                cost[j]=score+laneCost(race,d,s);
            }
            System.arraycopy(cost,0,prev,0,LANES);
        }
        int best=0;
        for(int j=1;j<LANES;j++)if(cost[j]<cost[best])best=j;
        for(int i=ROWS-1;i>=0;i--){
            track[i]=lane(best);best=parent[i*LANES+best];
        }
    }
    private double way(double s){
        double t=Math.max(0,Math.min(ROWS-1,(s-origin)/STEP));
        int i=Math.min(ROWS-2,(int)t);
        return track[i]+(track[i+1]-track[i])*(t-i);
    }
    private void ilet(Race race){
        double s=race.station;
        Boat b=race.boat;
        Flow f=race.river;
        double d=f.offset(b.x,b.y,s);
        if(race.time==0||reach!=f||s<origin||s>=origin+20||Math.abs(d-way(s))>7&&s>origin+5)
            planIlet(race,d);
        double t=s+11;
        double target=.25*way(t-5)+.5*way(t)+.25*way(t+5);
        double course=Math.atan2(f.east(target,t)-b.x,f.north(target,t)-b.y);
        double error=course-b.yaw;
        double delta=Math.atan2(Math.sin(error),Math.cos(error));
        delta-=.43*b.yawRate()+.35*f.drift(d,s);
        row(race,delta,.10);
    }
    // The legacy atlas pilot and the visual pilot never run together.
    // Reuse the saved track as a short detour around a remembered grounding.
    void stranded(Race r){
        if(!RiverSight.limited(r)||!r.journey()||r.river.origin()+r.station<GeoRiver.MOUTH)return;
        double here=r.river.offset(r.boat.x,r.boat.y,r.station)-r.river.center(r.station);
        boolean repeat=reach==r.river&&Math.abs(r.station-origin)<36;
        double previous=repeat?track[0]:0;
        // A loaded float confirms a shoal even when the sand is submerged.
        // On the next run try the opposite quarter of this broad reach.
        // A traffic delay alone still requires a repeat before we detour.
        double lane=r.boat.grounded()?(here>0?-16:16):0;
        if(repeat){
            if(previous==0)lane=here>0?-8:8;
            else lane=previous>0?-previous:8-previous;
            if(Math.abs(lane)>32)lane=8;
        }
        reach=r.river;
        origin=r.station;
        for(int j=0;j<ROWS;j++)track[j]=lane;
    }
    boolean detour(Race r){
        return RiverSight.limited(r)&&reach==r.river&&track[0]!=0&&
                r.station>origin-55&&r.station<origin+25;
    }
    private double detourAim(Race r,double t,double fallback){
        if(!detour(r))return fallback;
        Flow f=r.river;
        double lo=f.left(t)+3,hi=f.right(t)-3;
        if(lo>hi)return fallback;
        double lane=Math.max(lo,Math.min(hi,f.center(t)+track[0]));
        for(IletBridge bridge:r.landmarks.bridges)if(Math.abs(bridge.s-t)<15){
            double loPier=bridge.lo+3,hiPier=bridge.hi-3;
            if(loPier<=hiPier)lane=Math.max(loPier,Math.min(hiPier,lane));
        }
        return RiverSight.visible(r,lane,t)?lane:fallback;
    }

    void steer(Race race) {
        if (race.done) return;
        boolean limited=RiverSight.limited(race);
        if(!limited&&race.journey()&&race.river.origin()+race.station>=GeoRiver.MOUTH&&race.landmarks.bridges.length>0){
            ilet(race);
            return;
        }
        Boat b = race.boat;
        // The cut may already be visible through a wide natural opening.
        // Start aligning at that point, never while it is hidden by the bank.
        if(race.flood!=null)for(Flood.Closure cut:race.flood.closures){
            int i=cut.index;
            if((i==race.next||i==race.next+1&&race.visible(race.next))&&race.visible(i)){
                lineUp(race,i);
                return;
            }
        }
        // Race.aim and the long-range atlas planner use exact hydraulics.
        // Neither supplies targets to a crew navigating by sight.
        double look=limited?RiverSight.look(race):8;
        double t=race.station+look;
        double target=limited?RiverSight.aim(race,look):race.aim(look);
        if(race.journey())target=route(race,target,look,limited);
        else if(limited&&race.visible(race.next))target+=book.aim(race,race.next);
        target=detourAim(race,t,target);
        double desired = Math.atan2(race.river.east(target,t) - b.x, race.river.north(target,t) - b.y);
        // Aim slightly upstream of the target. Approximate the sideways drift
        // over 1.6 s (roughly two strokes) at the 8 m sight distance.
        double error=desired-b.yaw;
        if(race.river instanceof GeoRiver){
            double d=race.river.offset(b.x,b.y,race.station);
            error-=(limited?RiverSight.cross(race):race.river.drift(d,race.station))*1.6/8;
            // The loaded stern keeps swinging after the bow starts to
            // turn. Lead the local curvature by up to three degrees.
            if(!limited||race.lineOfSight(race.river.center(t+5),t+5))
                error+=.055*Math.sin(race.river.direction(t+5)-race.river.direction(race.station));
        }
        double delta = Math.atan2(Math.sin(error), Math.cos(error));
        // In shallow bends a loaded stern keeps turning onto the bar even
        // after the bow points downstream. Ease off before the heading aligns.
        if(!limited&&race.journey()&&race.river.waterDepth(0,race.station)<1.5){
            Flow f=race.river;
            delta-=.2*b.yawRate()+.02*f.offset(b.x,b.y,race.station)
                    +.22*Math.sin(f.direction(race.station+8)-f.direction(race.station));
        }
        if(limited&&Math.abs(delta)<.085&&race.journey()&&!race.fleet.stops[race.slot].approaching()){
            // Spend less on the approach to a constriction. Leave the
            // ordinary steering strokes available once alignment matters.
            if(race.visible(race.next)){
                double distance=race.gaps[race.next].s-race.station;
                if(distance>24&&race.half(race.next)<2.5){
                    pace(race,delta,.90,1.0);
                    return;
                }
            }else{
                double distance=race.fleet.distance(race.slot);
                if(distance>21&&distance<36&&race.fleet.goal(race)>=0){
                    pace(race,delta,CaptainStyle.forRace(race).sprint,1.55);
                    return;
                }
            }
        }
        row(race,delta,.13);
    }

    // Aiming at a point is insufficient when each float has 12 cm to spare.
    // Work in the frame of the cut. Project sideways travel for two strokes
    // and damp the ongoing turn so the stern also clears the sawn face.
    private void lineUp(Race race,int i){
        Boat b=race.boat;
        Flow f=race.river;
        double s=race.gaps[i].s,course=f.direction(s),sn=Math.sin(course),cs=Math.cos(course);
        double x=f.east(race.centre(i),s)-b.x,y=f.north(race.centre(i),s)-b.y;
        double cross=x*cs-y*sn,forward=x*sn+y*cs,sideSpeed=b.vx*cs-b.vy*sn;
        if(RiverSight.limited(race))cross+=book.aim(race,i);
        double aim=3.5*Math.atan2(cross-2.25*sideSpeed,Math.max(8,forward));
        double yaw=b.yaw-course;
        boolean delayed=RiverSight.limited(race);
        // For a racing crew the measured sideSpeed above already accounts
        // for sideways motion. Anticipate the stern's swing during the delay.
        double error=aim-Math.atan2(Math.sin(yaw),Math.cos(yaw))-(delayed?1.30:.5)*b.yawRate();
        if(delayed)race.fleet.helm(race.slot).aim(error,1,1.35,true);
        else row(race,error-1.3*f.drift(f.offset(b.x,b.y,b.station),b.station),.14);
    }

    void pace(Race race,double angle,double factor,double reach){
        race.fleet.helm(race.slot).aim(angle,factor,reach,false);
    }
    void slow(Race race){
        race.fleet.helm(race.slot).check();
    }
    void row(Race race,double delta,double tolerance){
        if(race.fleet!=null){
            race.fleet.helm(race.slot).aim(delta,1,1.35,tolerance<.12);
            return;
        }
        // Solo demonstration, outside the competing fleet.
        if (delta > -tolerance) race.command(6, false);
        if (delta < tolerance) race.command(7, false);
        // Counter-row on the inside if a manual turn left the bow facing upstream.
        if (delta > 1.1) race.command(7, true);
        if (delta < -1.1) race.command(6, true);
    }

    void snapshot(Snapshot s,Flow river){
        book.snapshot(s);
        // The visual pilot stores its last grounding and detour in the same slots.
        if(s.b(reach!=null)){
            reach=river;origin=s.d(origin);s.doubles(track);
        }else reach=null;
    }
}
