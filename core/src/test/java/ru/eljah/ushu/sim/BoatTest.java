package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;

public class BoatTest {
    private static final River R = new River();

    // A straight, still reach isolates sand contact from bank and current forces.
    private static class Basin implements Flow {
        public double left(double s) { return -6; }
        public double right(double s) { return 6; }
        public double center(double s) { return 0; }
        public double width(double s) { return 12; }
        public double distance(double s) { return s; }
        public double vx(double x, double y) { return 0; }
        public double vy(double x, double y) { return 0; }
        public double depth(double x, double y) { return 1; }
    }

    @Test public void shallowSandSupportsAndStopsTheFloatsWithoutABankPenalty() {
        Boat deep = new Boat(new Basin());
        deep.vy = 1.5;
        deep.step(2);
        assertTrue(deep.vy > 1);
        assertFalse(deep.grounded());
        for (final double h : new double[]{0, .06, .1}) {
            Boat shallow = new Boat(new Basin() {
                public double depth(double x, double y) { return h; }
            });
            shallow.vy = 1.5;
            shallow.step(2);
            assertTrue(shallow.grounded());
            assertEquals(0, shallow.contacts);
            assertEquals(0, shallow.vy, .001);
            // The bottom of the float rests within 15 mm of the soft bed.
            assertEquals(-h, shallow.worldZ(.89, 0, .14) - .31, .015);
            shallow.step(10);
            assertTrue(shallow.grounded());
            assertEquals(0, shallow.vz, .001);
            assertEquals(0, shallow.roll, .001);
        }
    }

    @Test public void groundingOneFloatTurnsTheBoatAndRescueFindsDeeperWater() {
        Flow bar = new Basin() {
            public double depth(double x, double y) { return x < 0 ? .08 : 1; }
        };
        Boat boat = new Boat(bar);
        assertTrue(boat.x > .89);
        boat.x = 0; // Deliberately put the port pontoon on the bar.
        boat.vy = 1.25;
        boat.step(.9);
        assertTrue(boat.grounded());
        assertTrue(boat.yaw < -.05);
        assertTrue(boat.roll > .02);
        assertEquals(0, boat.contacts);
        double s = boat.station;
        boat.rescue();
        assertEquals(s, boat.station, 1e-9);
        assertTrue(boat.x > .89);
        boat.step(1);
        assertFalse(boat.grounded());
        assertEquals(0, boat.roll, .001);
    }

    @Test public void rowingCanFreeBothFloatsFromAShallowBarWithoutRescue() {
        Boat boat = new Boat(new Basin() {
            public double depth(double x, double y) {
                return .15 + Math.max(0, (y - 2.5) * .3);
            }
        });
        boat.step(1);
        assertTrue(boat.grounded());
        for (int stroke = 0; stroke < 12; stroke++) {
            for (int i = 0; i < 6; i++) boat.stroke(i, false);
            boat.step(.9);
        }
        assertTrue(boat.y > 5);
        assertFalse(boat.grounded());
        assertEquals(0, boat.contacts);
    }

    private static double paddleSpeed(final double depthAtBlades) {
        Boat boat = new Boat(new Basin() {
            public double depth(double x, double y) {
                return Math.abs(x) > 1.25 ? depthAtBlades : 1;
            }
        });
        for (int i = 0; i < 6; i++) boat.stroke(i, false);
        boat.step(.9);
        assertFalse(boat.grounded());
        return boat.vy;
    }

    @Test public void shallowsUnderThePaddlesReduceThrustEvenWithClearFloats() {
        double deep = paddleSpeed(1), partial = paddleSpeed(.10);
        assertTrue(deep > .45);
        assertTrue(partial > .1 && partial < .6 * deep);
        assertEquals(0, paddleSpeed(0), .001);
    }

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
