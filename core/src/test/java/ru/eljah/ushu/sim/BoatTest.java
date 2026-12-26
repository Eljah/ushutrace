package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;

public class BoatTest {
    private static final River R = new River();

    private Boat row(int mask, boolean reverse) {
        Boat b = new Boat(R);
        for (int i = 0; i < 6; i++) if ((mask & (1 << i)) != 0) b.stroke(i, reverse);
        b.step(.88);
        return b;
    }

    @Test public void forwardBackAndDifferentialSteering() {
        Boat drift = row(0, false);
        assertTrue(row(63, false).vy > drift.vy + .45);
        assertTrue(row(63, true).vy < drift.vy - .45);
        assertTrue(row(21, false).yaw > drift.yaw + .09);
        assertTrue(row(42, false).yaw < drift.yaw - .09);
        assertTrue(row(21, true).yaw < drift.yaw - .09);
        assertTrue(row(42, true).yaw > drift.yaw + .09);
    }

    @Test public void crewMassShiftsWaterlineAndTiltAndChangesInertia() {
        Boat b = new Boat(R);
        assertEquals(548, b.mass(), 1e-10);
        assertEquals(0, b.inertia(0, 1), 1e-10);
        double previous = b.inertia(2, 2);
        b.setCrew(1, 105, 1, 1);
        b.reset();
        assertTrue(b.inertia(2, 2) > previous);
        assertTrue(b.inertia(0, 1) < -30);
        assertEquals(b.inertia(0, 1), b.inertia(1, 0), 0);
        b.step(1.7);
        assertTrue(b.roll > 0 && b.pitch < 0);
        assertTrue(b.worldZ(.89, 1.35, .14) < b.worldZ(-.89, -1.35, .14));
        assertTrue(Math.abs(b.vz) < .005);
        assertTrue(Math.abs(b.z) < .02);
    }

    @Test public void arbitraryPathAndStrokeTimeAffectMotion() {
        Boat fast = new Boat(R), slow = new Boat(R), draw = new Boat(R), sweep = new Boat(R);
        double[] along = {.83, .5, -.83};
        for (int i = 0; i < 6; i++) {
            fast.stroke(i, new double[]{.6, .6, .6}, along, 3, .27);
            slow.stroke(i, new double[]{.6, .6, .6}, along, 3, 1.4);
            if ((i & 1) == 0) continue;
            draw.stroke(i, new double[]{.6, .35, .6}, along, 3, .61);
            sweep.stroke(i, new double[]{.6, 1.05, .6}, along, 3, .61);
        }
        fast.step(1.5);
        slow.step(1.5);
        assertTrue(fast.vy > slow.vy + .30);
        draw.step(.4);
        sweep.step(.4);
        assertTrue(draw.vx > sweep.vx + .03);
        assertTrue(draw.yaw > sweep.yaw + .01);
    }

    @Test public void strokeCannotBeInterruptedAndAirReturnDoesNotCountAsAnotherStroke() {
        Boat b = new Boat(R);
        assertFalse(b.stroke(2, new double[]{.6, .6}, new double[]{0, 0}, 2, 1));
        assertTrue(b.stroke(2, false));
        assertFalse(b.stroke(2, true));
        assertTrue(b.stroke(1, true));
        b.step(.31);
        assertTrue(b.bladeZ(2) < 0);
        b.step(.42);
        assertTrue(b.busy(2));
        assertTrue(b.bladeZ(2) > 0);
        b.step(.16);
        assertFalse(b.busy(2));
        assertTrue(b.stroke(2, true));
    }

    @Test public void contactsDebouncedAndRescueKeepsScore() {
        Boat b = new Boat(R);
        b.x = R.right(0) - 1.6;
        b.vx = 2;
        b.step(.8);
        assertEquals(1, b.contacts);
        assertTrue(b.vx < 0);
        b.stroke(4, false);
        b.rescue();
        assertEquals(R.center(b.y), b.x, 1e-10);
        assertFalse(b.busy(4));
        assertEquals(1, b.contacts);
        b.reset();
        assertEquals(0, b.contacts);
    }

    @Test public void finishByLookingTenMetresAheadAndSteeringWithStrokesOnly() {
        Boat b = new Boat(R);
        for (int frame = 0; frame < 60 * 450 && b.y < River.LENGTH; frame++) {
            double desired = Math.atan((R.center(b.y + 10) - b.x) / 10);
            double delta = Math.atan2(Math.sin(desired - b.yaw), Math.cos(desired - b.yaw));
            for (int i = 0; i < 6; i++) {
                if (((i & 1) == 0 ? delta : -delta) > -.15) b.stroke(i, false);
            }
            b.step(1.0 / 60);
            assertTrue(b.x > R.left(b.y) && b.x < R.right(b.y));
            assertTrue(Math.abs(b.pitch) < .2 && Math.abs(b.roll) < .2);
        }
        assertTrue(b.y >= River.LENGTH);
        assertEquals(0, b.contacts);
    }
}
