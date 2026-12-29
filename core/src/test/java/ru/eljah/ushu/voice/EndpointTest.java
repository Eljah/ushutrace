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

    @Test public void sustainedCallsKeepBothWordsAndEndOnceAfterSilence() {
        for (boolean neural : new boolean[]{false, true}) {
            for (int history : new int[]{0, 4, 75}) {
                Endpoint d = warm(neural);
                assertEquals(Endpoint.SHORT_NOISE, complete(d, 3000, 17));
                int prefix = neural ? Math.min(37, history) : 4;
                int padding = prefix + (neural ? 20 : 2);
                for (int frames : new int[]{276, 277, 434, 640, 1200}) {
                    assertEquals(0, feed(d, 0, history));
                    for (int i = 0; i < frames; i++)
                        assertEquals(0, feed(d, 1000+i, 1));
                    assertEquals((276+padding)*Endpoint.SAMPLES, feed(d, 0, 20));
                    assertEquals(frames*.01, d.phraseSeconds, 1e-9);
                    double median = 1000 + frames - (Math.min(1024, frames)+1)*.5;
                    assertEquals(20*Math.log10(median/32768), d.phraseDbfs, 1e-8);
                    for (int i = 0; i < 276; i++) {
                        int expected = 1000 + i + (i < 138 ? 0 : frames-276);
                        assertEquals(expected, d.speech[(prefix+i)*Endpoint.SAMPLES]);
                    }
                    assertEquals(0, feed(d, 0, 80));
                    assertTrue(complete(d, 4000, 60) > 0);
                    assertEquals(.60, d.phraseSeconds, 1e-9);
                }
            }
        }
    }

    @Test public void legacyTemplatesKeepTheirPreviousPadding() {
        Endpoint d = warm(false);
        assertEquals((4+20+2)*Endpoint.SAMPLES, complete(d, 1000, 20));
        assertEquals(0, d.speech[0]);
        assertEquals(1000, d.speech[4*Endpoint.SAMPLES]);
    }

    @Test public void durationKeepsInternalSilenceButExcludesHistoryTailAndIsolatedClicks() {
        for (boolean neural : new boolean[]{false, true}) {
            Endpoint d = warm(neural);
            assertEquals(0, feed(d, 0, 75));
            assertEquals(0, feed(d, 32767, 1));
            assertEquals(0, feed(d, 0, 5));
            assertEquals(0, feed(d, 1642, 20));
            assertEquals(0, feed(d, 0, 13));
            assertEquals(0, feed(d, 1642, 23));
            assertEquals(0, feed(d, 32767, 1));
            assertEquals(0, feed(d, 1642, 18));
            assertEquals(0, feed(d, 0, 9));
            assertEquals(0, feed(d, 32767, 1));
            assertTrue(feed(d, 0, 20)>0);
            assertEquals(.75, d.phraseSeconds, 1e-9);
            assertEquals(1, d.strokeSpeed, .001);
        }
    }

    @Test public void microphoneBarUsesTheSameDecibelScale(){
        Endpoint d=warm(true);
        assertEquals(0,feed(d,327,5));
        assertEquals(0,d.level,1e-6);
        assertEquals(0,feed(d,1843,5));
        assertEquals(.50,d.level,.001);
        assertEquals(0,feed(d,10363,5));
        assertEquals(1,d.level,.001);
    }

    @Test public void measuredLevelSaturatesOnlyOutsideTheCalibratedRange() {
        assertEquals(.65,Endpoint.paceFactor(-60),1e-12);
        assertEquals(.65,Endpoint.paceFactor(-40),1e-12);
        assertEquals(.825,Endpoint.paceFactor(-33),1e-12);
        assertEquals(1,Endpoint.paceFactor(-26),1e-12);
        assertEquals(1.175,Endpoint.paceFactor(-18),1e-12);
        assertEquals(1.35,Endpoint.paceFactor(-10),1e-12);
        assertEquals(1.35,Endpoint.paceFactor(-1),1e-12);
        for(boolean neural:new boolean[]{true,false}){
            Endpoint d=warm(neural);
            for(int db=-44;db<=-6;db++){
                int rms=(int)Math.round(32768*Math.pow(10,db/20.));
                assertTrue(complete(d,rms,100)>0);
                assertEquals(db,d.phraseDbfs,.025);
                assertEquals(Endpoint.paceFactor(db),d.strokeSpeed,.001);
                assertEquals(1,d.phraseSeconds,1e-12);
            }
        }
    }

    @Test public void activeRmsIsMonotoneBoundedAndDiscountsMeasuredBackground() {
        for (boolean neural : new boolean[]{false, true}) {
            Endpoint d = warm(neural);
            double last = 0;
            for (int amplitude : new int[]{150,400,820,1642,3284,6600,12000}) {
                assertTrue(complete(d, amplitude, 45)>0);
                assertTrue(d.strokeSpeed > last);
                if (amplitude==150) assertEquals(.65, d.strokeSpeed, 1e-9);
                if (amplitude==1642) assertEquals(1, d.strokeSpeed, .001);
                if (amplitude==12000) assertEquals(1.35, d.strokeSpeed, 1e-9);
                last = d.strokeSpeed;
            }
            // An observed RMS of 2500 with 700 RMS of
            // background leaves the same net power as 2400 RMS in silence.
            Endpoint noisy = new Endpoint(neural);
            assertEquals(0, feed(noisy, 700, 36));
            assertEquals(0, feed(noisy, 2500, 45));
            assertTrue(feed(noisy, 700, 20)>0);
            assertTrue(complete(d, 2400, 45)>0);
            assertEquals(d.strokeSpeed, noisy.strokeSpeed, 1e-9);
            assertEquals(.45, noisy.phraseSeconds, 1e-9);
        }
    }
}
