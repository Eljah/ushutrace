package ru.eljah.ushu.hydro;

import org.junit.Test;

import static org.junit.Assert.*;
import static ru.eljah.ushu.hydro.BendSeed.*;

public class BendSeedTest {
    @Test public void controlAndStraightReachReproduceTheOriginalProfileExactly() {
        for (int j = 0; j < 17; j++) {
            double t = (j-8)*2.0/17;
            for (double high : new double[]{0, .32, 1}) {
                double expected = 1 - (.80 - .25*high)*(t*t);
                assertEquals(expected, SYMMETRIC.shape(t, high, .9, 17, 1, .001), 0);
                for (var seed : values())
                    assertEquals(expected, seed.shape(t, high, 0, 17, 1, .001), 0);
            }
        }
    }

    @Test public void rightBendScoursLeftAndReflectionSwapsSides() {
        for (var seed : values()) {
            assertEquals(1, seed.shape(0, .4, .7, 17, 1, .001), 0);
            for (int j = -8; j <= 8; j++) {
                double t = 2.0*j/17;
                double h = seed.shape(t, .4, .7, 17, 1, .001);
                assertEquals(h, seed.shape(-t, .4, -.7, 17, 1, .001), 0);
            }
        }
        for (double t : new double[]{-.5, .5}) {
            double base = SYMMETRIC.shape(t, .4, .7, 17, 1, .001);
            double moderate = MODERATE.shape(t, .4, .7, 17, 1, .001);
            double strong = STRONG.shape(t, .4, .7, 17, 1, .001);
            assertTrue(t*(base-moderate) > 0);
            assertTrue(t*(moderate-strong) > 0);
        }
    }

    @Test public void tiltIncreasesWithStressAndCurvatureButStaysBounded() {
        double h = STRONG.shape(-.5, 0, .5, 18, 1, .001);
        assertTrue(h > STRONG.shape(-.5, 0, .5, 18, 1, .00012));
        assertTrue(h < STRONG.shape(-.5, 0, .9, 18, 1, .001));
        for (double width : new double[]{2, 17, 40}) {
            for (double depth : new double[]{.2, 1, 4}) {
                double outer = STRONG.shape(-1, 0, 1, width, depth, .0035);
                double inner = STRONG.shape(1, 0, 1, width, depth, .0035);
                assertTrue(inner > 0 && outer > inner);
                double tilt = Math.log(outer/inner);
                assertTrue(tilt <= 2);
                assertTrue(tilt*depth/width <= .40/1.35 + 1e-14);
            }
        }
    }
}
