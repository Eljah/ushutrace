package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;

/** Demonstration helmsman. Uses the same side commands as the player. */
final class Pilot {
    void steer(Race race) {
        if (race.done) return;
        Boat b = race.boat;
        double t=race.station+8;
        double target=race.aim(8);
        double desired = Math.atan2(race.river.east(target,t) - b.x, race.river.north(target,t) - b.y);
        // Aim slightly upstream of the target. Approximate the sideways drift
        // over 1.6 s (roughly two strokes) at the 8 m sight distance.
        double error=desired-b.yaw;
        if(race.river instanceof GeoRiver){
            double d=race.river.offset(b.x,b.y,race.station);
            error-=race.river.drift(d,race.station)*1.6/8;
        }
        double delta = Math.atan2(Math.sin(error), Math.cos(error));
        if (delta > -.13) race.command(6, false);
        if (delta < .13) race.command(7, false);
        // Counter-row on the inside if a manual turn left the bow facing upstream.
        if (delta > 1.1) race.command(7, true);
        if (delta < -1.1) race.command(6, true);
    }
}
