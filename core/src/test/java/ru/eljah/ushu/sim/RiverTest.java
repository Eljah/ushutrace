package ru.eljah.ushu.sim;

import org.junit.Test;
import static org.junit.Assert.*;

public class RiverTest {
    private static final River R = new River();

    @Test public void conserveDischargeAndDoNotLeakThroughBanks() {
        assertTrue(R.relativeChange() < 1e-7);
        for (int j = 0; j < River.LENGTH; j++) {
            double y = j + .37, dx = R.width(y) / 18, flow = 0;
            for (int i = 0; i < 18; i++) {
                double x = R.left(y) + (i + .5) * dx;
                assertTrue(R.depth(x, y) > 0);
                flow += R.depth(x, y) * R.vy(x, y) * dx;
            }
            assertEquals(River.DISCHARGE, flow, 1e-9);
            double l = R.left(y), r = R.right(y);
            assertEquals((R.left(j + 1) - R.left(j)) * R.vy(l, y), R.vx(l, y), 1e-9);
            assertEquals((R.right(j + 1) - R.right(j)) * R.vy(r, y), R.vx(r, y), 1e-9);
            assertEquals(0, R.vx(l - .1, y), 0);
            assertEquals(0, R.vy(r + .1, y), 0);
        }
    }

    @Test public void compareVelocityOnTwiceFinerMesh() {
        River fine = new River(36, 2);
        assertTrue(fine.relativeChange() < 1e-7);
        double difference = 0, reference = 0;
        for (int j = 0; j <= River.LENGTH; j++) {
            double y = j + .33;
            for (int i = 0; i < 18; i++) {
                double x = R.left(y) + (i + .37) * R.width(y) / 18;
                double u = R.vx(x, y), v = R.vy(x, y);
                double du = u - fine.vx(x, y), dv = v - fine.vy(x, y);
                difference += du * du + dv * dv;
                reference += u * u + v * v;
            }
        }
        assertTrue(Math.sqrt(difference / reference) < .07);
    }

    @Test public void measureBendsByMetreAlongMapAxis() {
        double radius = Double.POSITIVE_INFINITY, leftmost = 0, rightmost = 0;
        for (int y = 0; y <= River.LENGTH; y++) {
            double prev = R.center(y - 1), mid = R.center(y), next = R.center(y + 1);
            double slope = (next - prev) / 2;
            double curvature = Math.abs(next - 2 * mid + prev) / Math.pow(1 + slope * slope, 1.5);
            if (curvature > 0) radius = Math.min(radius, 1 / curvature);
            double normalWidth = R.width(y) / Math.sqrt(1 + slope * slope);
            assertTrue(normalWidth > 11.9 && normalWidth < 23);
            leftmost = Math.min(leftmost, Math.atan(slope));
            rightmost = Math.max(rightmost, Math.atan(slope));
        }
        assertTrue(radius > 10 && radius < 11);
        assertTrue(leftmost < Math.toRadians(-50) && rightmost > Math.toRadians(50));
        assertEquals(0, R.distance(0), 0);
        assertEquals(706.43, R.distance(River.LENGTH), .01);
    }
}
