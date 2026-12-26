package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class FullCourseTest {
    @Test public void demoRowsThroughLogsWithDefaultCrew() {
        Race race = new Race();
        Pilot pilot = new Pilot();
        for (int i = 0; i < 6; i++) {
            Crew.Friend f = Crew.TEAM[i];
            race.boat.setCrew(i, f.kg, .01 * f.power, .01 * f.skill);
        }
        race.boat.reset();
        while (!race.done && race.time < 450) {
            pilot.steer(race);
            race.step(1.0 / 60);
        }
        assertTrue(race.done);
        System.out.println("Synthetic "+race.hits+" of "+race.gaps.length+", "+race.penalty()+" penalty, "+race.time+" s");
        assertEquals(race.gaps.length,race.hits);
        assertEquals(0, race.penalty());
        assertEquals(0, race.rescues);
    }
}
