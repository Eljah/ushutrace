package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;

/** Demonstration helmsman. Uses the same side commands as the player. */
final class Pilot {
    void steer(Race race) {
        if (race.done) return;
        Boat b = race.boat;
        double t=race.station+8;
        double target=race.aim(8);
        double desired = Math.atan2(race.river.east(target,t) - b.x, race.river.north(target,t) - b.y);
        double delta = Math.atan2(Math.sin(desired - b.yaw), Math.cos(desired - b.yaw));
        if (delta > -.13) race.command(6, false);
        if (delta < .13) race.command(7, false);
        // Counter-row on the inside if a manual turn left the bow facing upstream.
        if (delta > 1.1) race.command(7, true);
        if (delta < -1.1) race.command(6, true);
    }
}
