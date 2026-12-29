package ru.eljah.ushu.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class EndpointTest {
    // One 10 ms block of alternating samples. RMS equals the amplitude.
    private static int feed(Endpoint detector, int amplitude, int frames) {
        short[] block = new short[Endpoint.SAMPLES];
        for (int i = 0; i < block.length; i++) block[i] = (short) ((i%2 == 0) ? amplitude : -amplitude);
        int result = 0;
        for (int i = 0; i < frames; i++) {
            assertEquals("unexpected early boundary", 0, result);
            result = detector.accept(block);
        }
        return result;
    }

    private static Endpoint warm(boolean neural) {
        Endpoint d = neural ? new Endpoint(true) : new Endpoint();
        assertEquals(0, feed(d, 0, 8));
        return d;
    }

    private static int complete(Endpoint d, int amplitude, int frames) {
        assertEquals(0, feed(d, amplitude, frames));
        return feed(d, 0, 20);
    }

    @Test public void neuralModeKeepsActualContextAndDoesNotRepeatEarlierSpeech() {
        Endpoint d = warm(true);
        assertEquals(0, feed(d, 32, 5));
        assertEquals((5+40+20)*Endpoint.SAMPLES, complete(d, 3000, 40));
        assertEquals(32, d.speech[0]);
        assertEquals(3000, d.speech[5*Endpoint.SAMPLES]);
        assertEquals((20+20)*Endpoint.SAMPLES, complete(d, 1000, 20));
        for (int i = 0; i < 40; i++)
            assertEquals(i < 20 ? 1000 : 0, d.speech[i*Endpoint.SAMPLES]);
    }

    @Test public void circularLeadIsChronologicalAndBounded() {
        Endpoint d = warm(true);
        for (int i = 1; i <= 64; i++) assertEquals(0, feed(d, i, 1));
        // A 40-frame ring includes the three trigger frames.
        assertEquals((37+20+20)*Endpoint.SAMPLES, complete(d, 4000, 20));
        for (int i = 0; i < 37; i++) assertEquals(28+i, d.speech[i*Endpoint.SAMPLES]);
    }

    @Test public void shortNoiseAndOverlongCallsAreRejectedWithoutTruncatingNextCall() {
        for (boolean neural : new boolean[]{false, true}) {
            for (int history : new int[]{0, 4, 75}) {
                Endpoint d = warm(neural);
                assertEquals(-1, complete(d, 3000, 17));
                int padding = neural ? Math.min(37, history) + 20 : 4 + 2;
                assertEquals(0, feed(d, 0, history));
                assertEquals((276+padding)*Endpoint.SAMPLES, complete(d, 3000, 276));
                assertEquals(0, feed(d, 0, history));
                assertEquals(-1, complete(d, 3000, 277));
                assertEquals(0, feed(d, 0, history));
                if (neural) {
                    assertEquals(-1, complete(d, 3000, 640));
                } else {
                    // Legacy templates can end a long rejection early as the noise floor adapts.
                    int rejections = 0;
                    for (int i = 0; i < 660; i++) {
                        int result = feed(d, i < 640 ? 3000 : 0, 1);
                        assertTrue(result <= 0);
                        if (result < 0) rejections++;
                    }
                    assertEquals(1, rejections);
                }
                assertEquals(0, feed(d, 0, 80));
                assertTrue(complete(d, 4000, 60) > 0);
            }
        }
    }

    @Test public void legacyTemplatesKeepTheirPreviousPadding() {
        Endpoint d = warm(false);
        assertEquals((4+20+2)*Endpoint.SAMPLES, complete(d, 1000, 20));
        assertEquals(0, d.speech[0]);
        assertEquals(1000, d.speech[4*Endpoint.SAMPLES]);
    }
}
