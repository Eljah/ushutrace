package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;

/** Demonstration helmsman. Uses the same side commands as the player. */
final class Pilot {
    void steer(Race race) {
        if (race.done) return;
        Boat b = race.boat;
        double gate = Race.STATIONS[race.next];
        double offset = race.centre(race.next) - race.river.center(gate);
        double weight = Math.max(0, Math.min(1, (23 - (gate - race.station)) / 12));
        double t = race.station + 8;
        double target = race.river.center(t) + 1.35 * offset * weight;
        double desired = Math.atan2(race.river.east(target,t) - b.x, race.river.north(target,t) - b.y);
        double delta = Math.atan2(Math.sin(desired - b.yaw), Math.cos(desired - b.yaw));
        if (delta > -.15) race.command(6, false);
        if (delta < .15) race.command(7, false);
        // Counter-row on the inside if a manual turn left the bow facing upstream.
        if (delta > 1.1) race.command(7, true);
        if (delta < -1.1) race.command(6, true);
    }
}
