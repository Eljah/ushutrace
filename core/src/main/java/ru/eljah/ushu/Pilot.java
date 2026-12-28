package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Flow;

/** Demonstration helmsman. Uses the same side commands as the player. */
final class Pilot {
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
