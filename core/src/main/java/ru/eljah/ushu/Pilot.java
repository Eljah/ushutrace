package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Flow;

/** Demonstration helmsman. Uses the same side commands as the player. */
final class Pilot {
    private double route(Race race,double target){
        Flow f=race.river;
        double s=race.station;
        if(Math.abs(f.origin()+s-MillTrial.CREST)<36)return target;
        if(f.origin()+s>GeoRiver.MOUTH){
            // Commit to one arm before the island, stay in it until the stern
            // clears. Respect the other arm when handed the helm mid-passage.
            double metre=f.origin()+s,d=f.offset(race.boat.x,race.boat.y,s);
            if(metre>146905&&metre<147138){
                double side=d>8&&metre>146940?1:-1;
                return side*(side<0?12:14)*ramp(metre,146965,147080);
            }
            if(metre>148895&&metre<149083){
                double side=d< -18&&metre>148938?-31:11;
                return side*ramp(metre,148955,149025);
            }
        }
        double centre=f.center(s+8);
        if(race.next<race.gaps.length&&race.visible(race.next)){
            TreeGap gap=race.gaps[race.next];
            double dist=gap.s-s;
            double offset=race.centre(race.next)-f.center(gap.s);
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
            double drift=f.drift(d,s);
            double angle=f.direction(s);
            double side=race.boat.vx*Math.cos(angle)-race.boat.vy*Math.sin(angle);
            return centre+fade*(offset+.75*(offset-d)-4*drift-(gap.overhead()?2.5*side:0));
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
    private double ramp(double s,double first,double last){
        double t=Math.max(0,Math.min(1,Math.min((s-first+60)/48,(last+58-s)/48)));
        return t*t*(3-2*t);
    }
    void steer(Race race) {
        if (race.done) return;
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
        double t=race.station+8;
        double target=race.aim(8);
        if(race.journey())target=route(race,target);
        double desired = Math.atan2(race.river.east(target,t) - b.x, race.river.north(target,t) - b.y);
        // Aim slightly upstream of the target. Approximate the sideways drift
        // over 1.6 s (roughly two strokes) at the 8 m sight distance.
        double error=desired-b.yaw;
        if(race.river instanceof GeoRiver){
            double d=race.river.offset(b.x,b.y,race.station);
            error-=race.river.drift(d,race.station)*1.6/8;
            // The loaded stern keeps swinging after the bow starts to
            // turn. Lead the local curvature by up to three degrees.
            error+=.055*Math.sin(race.river.direction(t+5)-race.river.direction(race.station));
        }
        double delta = Math.atan2(Math.sin(error), Math.cos(error));
        // In shallow bends a loaded stern keeps turning onto the bar even
        // after the bow points downstream. Ease off before the heading aligns.
        if(race.journey()&&race.river.waterDepth(0,race.station)<1.5){
            Flow f=race.river;
            delta-=.2*b.yawRate()+.02*f.offset(b.x,b.y,race.station)
                    +.22*Math.sin(f.direction(race.station+8)-f.direction(race.station));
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
        double aim=3.5*Math.atan2(cross-2.25*sideSpeed,Math.max(8,forward));
        double yaw=b.yaw-course;
        double drift=f.drift(f.offset(b.x,b.y,b.station),b.station);
        double error=aim-Math.atan2(Math.sin(yaw),Math.cos(yaw))-.5*b.yawRate()-1.3*drift;
        row(race,error,.14);
    }

    private void row(Race race,double delta,double tolerance){
        if (delta > -tolerance) race.command(6, false);
        if (delta < tolerance) race.command(7, false);
        // Counter-row on the inside if a manual turn left the bow facing upstream.
        if (delta > 1.1) race.command(7, true);
        if (delta < -1.1) race.command(6, true);
    }
}
