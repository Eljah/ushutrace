package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;

import static org.junit.Assert.*;

public class AtlasGroundingTest {
    @Test public void dryStripsCatchOneFloatAndLeaveRoomForRescue() throws Exception {
        checkBar(108960, 11);
        checkBar(109615, 12);
    }

    private static void checkBar(int station, int atlasStrip) throws Exception {
        GeoRiver river = MappedCourseTest.open(station);
        assertEquals(station, river.origin(), 0);
        double bar = river.stripCenter(atlasStrip - 1, 0);
        assertEquals(0, river.waterDepth(bar, 0), 1e-6);
        // Place the starboard float over exposed sand, well away from both banks.
        Boat b = new Boat(river);
        double offset = bar - Boat.seatX(1);
        b.x = river.east(offset, 0);
        b.y = river.north(offset, 0);
        assertTrue(offset - 1.2 > river.left(0) && offset + 1.2 < river.right(0));
        b.step(1);
        assertTrue(b.grounded());
        assertEquals(0, b.contacts);

        double before = b.station;
        b.rescue();
        assertEquals(before, b.station, 1e-6);
        for (int frame = 0; frame < 60; frame++) {
            b.step(1. / 60);
            assertFalse(b.grounded());
        }
        assertTrue(b.station > before + .3);
        assertEquals(0, b.contacts);
    }
}
