package ru.eljah.ushu.sim;

import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;

/** A planted blade grips the water moving past that particular point of the boat. */
public class PlantTest {
    private static final int PORT = 2, STARBOARD = 3;

    // Only the blade reaches the outer strip. Both pontoons remain in the main stream.
    private static Flow reach(final int side, final double main, final double outer, final double depth) {
        return new Flow() {
            public double left(double s) { return -12; }
            public double right(double s) { return 12; }
            public double center(double s) { return 0; }
            public double width(double s) { return 24; }
            public double distance(double s) { return s; }
            public double vx(double x, double y) { return 0; }
            public double vy(double x, double y) { return side * x > 1.3 ? outer : main; }
            public double depth(double x, double y) { return side * x > 1.3 ? depth : 2; }
        };
    }

    private static Boat hold(Flow flow, int seat) {
        Boat b = new Boat(flow);
        b.plant(seat, true);
        b.step(1);
        assertTrue(b.planted(seat));
        assertFalse(b.stroking(seat));
        assertFalse(b.grounded());
        assertEquals(0, b.contacts);
        return b;
    }

    @Test public void fastWaterOnlyAtTheRightBladePullsForwardAndTurnsTheBowToPort() {
        Flow jet = reach(1, 0, 2, 2);
        Boat free = new Boat(jet), other = hold(jet, PORT), right = hold(jet, STARBOARD);
        free.step(1);
        for (Boat b : new Boat[]{free, other}) {
            assertEquals(0, b.vy, 1e-9);
            assertEquals(0, b.yawRate(), 1e-9);
        }
        assertTrue(right.y > 0 && right.vy > .06);
        assertTrue(right.yaw < toRadians(-1));
        assertTrue(right.yawRate() < 0 && right.verticalMomentum() > 0);
        Boat left = hold(reach(-1, 0, 2, 2), PORT);
        assertEquals(right.vy, left.vy, 1e-9);
        assertEquals(-right.yaw, left.yaw, 1e-9);
        assertEquals(-right.yawRate(), left.yawRate(), 1e-9);
    }

    @Test public void gripDependsOnRelativeVelocityIncludingWhenDriftingWithTheWater() {
        for (double current : new double[]{0, 1}) {
            Boat b = hold(reach(1, current, current, 2), STARBOARD);
            assertEquals(current, b.vy, 1e-9);
            assertEquals(0, b.yawRate(), 1e-9);
        }
        Boat a = hold(reach(1, 0, 2, 2), STARBOARD);
        Boat b = hold(reach(1, 1, 3, 2), STARBOARD);
        assertEquals(a.vy + 1, b.vy, 1e-9);
        assertEquals(a.yawRate(), b.yawRate(), 1e-9);
    }

    @Test public void overtakingTheWaterBrakesThePlantedSide() {
        Flow stream = reach(1, 1, 1, 2);
        Boat free = new Boat(stream), right = new Boat(stream);
        free.vy = right.vy = 2.5;
        right.plant(STARBOARD, true);
        free.step(1);
        right.step(1);
        assertTrue(right.vy > 1 && right.vy < free.vy - .02);
        assertEquals(0, free.yaw, 1e-9);
        assertTrue(right.yaw > toRadians(.5));
        assertTrue(right.verticalMomentum() < 0);
    }

    @Test public void shallowWaterAtTheBladeReducesGripWithoutGroundingThePontoons() {
        Boat deep = hold(reach(1, 0, 2, 2), STARBOARD);
        Boat shallow = hold(reach(1, 0, 2, .11), STARBOARD);
        Boat dry = hold(reach(1, 0, 2, 0), STARBOARD);
        assertEquals(2, shallow.minDepth(1), 1e-9);
        assertTrue(shallow.vy > .3 * deep.vy && shallow.vy < .8 * deep.vy);
        assertTrue(shallow.yawRate() < 0 && shallow.yawRate() > deep.yawRate());
        assertEquals(0, dry.vy, 1e-9);
        assertEquals(0, dry.yawRate(), 1e-9);
    }

    private static Boat turn(boolean counterRow) {
        Boat b = new Boat(reach(1, 0, 0, 2));
        for (int i = 0; i < 6; i += 2) {
            assertTrue(b.stroke(i, false));
            if (counterRow) assertTrue(b.stroke(i + 1, true));
        }
        b.step(1);
        assertTrue(b.yawRate() > 0);
        return b;
    }

    @Test public void evenWithAlmostNoTranslationRotationMovesBothBladesThroughWater() {
        Boat free = turn(true), left = turn(true), right = turn(true);
        assertTrue(hypot(free.vx, free.vy) < .01);
        left.plant(PORT, true);
        right.plant(STARBOARD, true);
        free.step(1);
        for (Boat b : new Boat[]{left, right}) {
            b.step(1);
            assertTrue(b.yawRate() > 0 && b.yawRate() < free.yawRate() - toRadians(.05));
            assertTrue(abs(b.verticalMomentum()) < abs(free.verticalMomentum()));
        }
    }

    @Test public void plantingOnTheSideThatOverRowedDampsTheTurn() {
        Boat free = turn(false), one = turn(false), three = turn(false);
        one.plant(PORT, true);
        for (int i = 0; i < 6; i += 2) three.plant(i, true);
        for (Boat b : new Boat[]{free, one, three}) b.step(1);
        assertTrue(three.yawRate() > 0 && three.yawRate() < one.yawRate());
        assertTrue(one.yawRate() < free.yawRate());
        assertTrue(three.yaw < one.yaw && one.yaw < free.yaw);
    }

    @Test public void measuredBrakeLoadUsesTheBladeArmAndHasAFiniteLimit() {
        // Set the speed after the drop. Subtract the unladen control on
        // the very next step, cancelling the identical hull resistance.
        for (int seat : new int[]{PORT, STARBOARD}) for (double speed : new double[]{-.5, 1, 2, 4}) {
            Flow reach = reach(1, 0, 0, 2);
            Boat free = new Boat(reach), held = new Boat(reach);
            held.plant(seat, true);
            free.step(.4);
            held.step(.4);
            double lever = held.bladeX(seat);
            double z = held.worldZ(lever, held.bladeY(seat), held.bladeZ(seat));
            double wet = min(1, (.11 - z) / .22);
            double force = -copySign(min(335, .5 * 1000 * .0768 * 1.5 * speed * speed), speed) * wet;
            assertEquals(1.56, abs(lever), 1e-9);
            double dt = 1e-5;
            free.vy = held.vy = speed;
            held.step(dt);
            free.step(dt);
            assertEquals(force, (held.vy - free.vy) * held.mass() / dt, 1e-6);
            assertEquals(lever * force, (held.verticalMomentum() - free.verticalMomentum()) / dt, 1e-6);
        }
    }

    @Test public void entryImpulseOccursOnlyDuringTheDrop() {
        Paddle blade = new Paddle(PORT);
        blade.plant(true);
        blade.move(.18);
        assertEquals(.2, blade.newImmersion(.2), 1e-9);
        assertEquals(0, blade.newImmersion(.1), 0);
        assertEquals(.4, blade.newImmersion(.6), 1e-9);
        blade.move(.2);
        assertEquals(0, blade.newImmersion(1), 0);
        blade.plant(false);
        blade.move(.2);
        blade.plant(true);
        blade.move(.18);
        assertEquals(.4, blade.newImmersion(.4), 1e-9);
    }

    private static Boat afterStroke() {
        Boat b = new Boat(reach(1, 0, 0, 2));
        for (int i = 0; i < 6; i += 2) assertTrue(b.stroke(i, false));
        b.step(.9);
        assertEquals(9.09, toDegrees(b.yawRate()), .02);
        return b;
    }

    @Test public void reversingOnePaddleCanArrestTheTurnWhileAFullSideReversesIt() {
        Boat free = afterStroke(), one = afterStroke(), three = afterStroke();
        Boat singleBack = afterStroke(), fullBack = afterStroke(), swipe = afterStroke();
        one.plant(PORT, true);
        assertTrue(singleBack.stroke(PORT, true));
        for (int i = 0; i < 6; i += 2) {
            three.plant(i, true);
            assertTrue(fullBack.stroke(i, true));
            assertTrue(swipe.stroke(i, new double[]{.58,.69,.70,.63},
                    new double[]{-.85,-.39,.48,.82}, 4, .61));
        }
        int stopped = 0;
        for (int i = 1; i <= 120; i++) {
            fullBack.step(1./120);
            if (fullBack.yawRate() <= 0 && stopped == 0) stopped = i;
        }
        for (Boat b : new Boat[]{free,one,three,singleBack,swipe}) b.step(1);
        assertEquals(5.55, toDegrees(free.yawRate()), .03);
        assertEquals(4.87, toDegrees(one.yawRate()), .04);
        assertEquals(3.84, toDegrees(three.yawRate()), .05);
        assertTrue(abs(toDegrees(singleBack.yawRate())) < .15);
        assertEquals(.342, stopped / 120., .01);
        assertTrue(toDegrees(fullBack.yawRate()) < -6);
        assertEquals(swipe.verticalMomentum(), fullBack.verticalMomentum(), 1e-7);
    }

    @Test public void holdingDoesNotAccumulateExtraImpulseAtHigherFrameRates() {
        for (int fps : new int[]{30, 60, 90, 120, 240, 480}) {
            Boat b = afterStroke();
            for (int i = 0; i < 6; i += 2) b.plant(i, true);
            for (int n = 0; n < fps; n++) b.step(1. / fps);
            assertEquals(3.85, toDegrees(b.yawRate()), .04);
        }
    }
}
