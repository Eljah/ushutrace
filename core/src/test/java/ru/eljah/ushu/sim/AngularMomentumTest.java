package ru.eljah.ushu.sim;

import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

/** Separate physical yaw in world coordinates from the camera tracking the channel. */
public class AngularMomentumTest {
    // Same current under the frame centre in all cases. The two tubes sample
    // different streams at x = +/-0.89 when shear is nonzero.
    private static final class Reach implements Flow {
        final double current, shear;
        Reach(double current, double shear) { this.current = current; this.shear = shear; }
        public double left(double s) { return -12; }
        public double right(double s) { return 12; }
        public double center(double s) { return 0; }
        public double width(double s) { return 24; }
        public double distance(double s) { return s; }
        public double depth(double x, double y) { return 2; }
        public double vx(double x, double y) { return 0; }
        public double vy(double x, double y) { return current + shear * max(-1, min(1, x / .89)); }
    }

    private static void row(Boat b, int side, boolean reverse) {
        for (int seat = side; seat < 6; seat += 2) assertTrue(b.stroke(seat, reverse));
    }

    private static Boat afterPortStroke() {
        Boat b = new Boat(new Reach(0, 0));
        row(b, 0, false);
        b.step(.90);
        for (int i = 0; i < 6; i++) assertFalse(b.busy(i));
        return b;
    }

    @Test public void spinPersistsAfterTheBladesLeaveTheWaterAndDecaysUnderDrag() {
        Boat b = afterPortStroke();
        double yaw = b.yaw, rate = b.yawRate(), momentum = b.verticalMomentum();
        assertTrue(rate > toRadians(7));
        assertTrue(momentum < -140); // yaw is clockwise, world Z is positive counterclockwise
        for (int i = 0; i < 8; i++) {
            b.step(.25);
            assertTrue(b.yawRate() > 0 && b.yawRate() < rate);
            assertTrue(b.verticalMomentum() < 0 && b.verticalMomentum() > momentum);
            rate = b.yawRate();
            momentum = b.verticalMomentum();
        }
        assertTrue(b.yaw - yaw > toRadians(9));
        assertTrue(rate > toRadians(2));
        assertFalse(b.grounded());
        assertEquals(0, b.contacts);
    }

    @Test public void counterStrokeCanStopAndReverseAnExistingTurn() {
        Boat free = afterPortStroke(), starboard = afterPortStroke(), back = afterPortStroke();
        row(starboard, 1, false);
        row(back, 0, true);
        for (Boat b : new Boat[]{free, starboard, back}) b.step(1);
        assertTrue(free.yawRate() > 0);
        for (Boat b : new Boat[]{starboard, back}) {
            assertTrue(b.yaw < free.yaw);
            assertTrue(b.yawRate() < 0);
            assertTrue(b.verticalMomentum() > 0);
        }
    }

    @Test public void theFasterStreamUnderJustOneTubeTurnsTheBoatWithoutPaddling() {
        Boat uniform = new Boat(new Reach(1, 0));
        Boat left = new Boat(new Reach(1, -.6)), right = new Boat(new Reach(1, .6));
        assertEquals(1.6, left.sounding(-1).meanSpeed, 1e-10);
        assertEquals(.4, left.sounding(1).meanSpeed, 1e-10);
        assertEquals(.4, right.sounding(-1).meanSpeed, 1e-10);
        assertEquals(1.6, right.sounding(1).meanSpeed, 1e-10);
        for (Boat b : new Boat[]{uniform, left, right}) {
            assertEquals(1, b.vy, 1e-10);
            b.step(1);
            assertFalse(b.grounded());
            assertEquals(0, b.contacts);
        }
        assertEquals(0, uniform.yawRate(), 1e-10);
        assertTrue(left.yawRate() > .01);
        assertTrue(left.verticalMomentum() < 0);
        assertEquals(-left.yawRate(), right.yawRate(), 1e-9);
        assertEquals(-left.verticalMomentum(), right.verticalMomentum(), 1e-8);
    }

    private static double[][] axes(Boat b) {
        double[][] r = new double[3][3];
        for (int i = 0; i < 3; i++) {
            double x = i == 0 ? 1 : 0, y = i == 1 ? 1 : 0, z = i == 2 ? 1 : 0;
            r[0][i] = b.worldX(x,y,z) - b.x;
            r[1][i] = b.worldY(x,y,z) - b.y;
            r[2][i] = b.worldZ(x,y,z) - b.z;
        }
        return r;
    }

    @Test public void asymmetricLoadingCouplesAllAxesAndMatchesWorldMomentum() {
        Boat b = new Boat(new Reach(0, 0));
        assertEquals(781.847, b.inertia(0,0), .001);
        assertEquals(485.711, b.inertia(1,1), .001);
        assertEquals(1135.925, b.inertia(2,2), .001);
        b.setCrew(1, 105, 1, 1);
        b.reset();
        for (int i = 0; i < 3; i++) for (int j = 0; j < i; j++) {
            assertEquals(b.inertia(i,j), b.inertia(j,i), 1e-12);
            assertTrue(abs(b.inertia(i,j)) > 1);
        }
        row(b, 0, false);
        b.step(.45);
        double dt = 1e-6, yaw = b.yaw;
        double[][] r = axes(b);
        b.step(dt);
        double[][] next = axes(b);
        // Extract body angular velocity independently from R^T * dR/dt.
        double[] omega = new double[3];
        for (int i = 0; i < 3; i++) {
            int a = (i + 2) % 3, c = (i + 1) % 3;
            for (int k = 0; k < 3; k++) omega[i] += r[k][a] * (next[k][c] - r[k][c]) / dt;
        }
        double worldZ = 0;
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++)
            worldZ += r[2][i] * b.inertia(i,j) * omega[j];
        assertEquals(worldZ, b.verticalMomentum(), .001);
        assertEquals((b.yaw - yaw) / dt, b.yawRate(), 1e-6);
    }
}
