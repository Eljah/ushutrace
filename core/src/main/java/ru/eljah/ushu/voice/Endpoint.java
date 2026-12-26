package ru.eljah.ushu.voice;

import java.util.Arrays;

/** Segment a stream into short utterances using adaptive RMS hysteresis. */
final class Endpoint {
    static final int SAMPLES = 160; // 10 ms
    private static final int LEAD = 7, TAIL = 20;
    final short[] speech = new short[SAMPLES*300];
    private final short[] recent = new short[LEAD*SAMPLES];
    private final double[] warmup = new double[8];
    private int initial;
    private int position, above, quiet, frames, voiced;
    private double floor = 40;
    private boolean overflow;
    float level;

    /** Positive means a completed phrase, negative a rejected one, zero no event. */
    int accept(short[] block) {
        double sum = 0, square = 0;
        for (int i = 0; i < SAMPLES; i++) {
            double v = block[i];
            sum += v;
            square += v*v;
        }
        double rms = Math.sqrt(Math.max(0, square/SAMPLES - sum*sum/(SAMPLES*SAMPLES)));
        level = Math.max(.88f*level, (float)Math.min(1, rms/3500));
        if (initial < warmup.length) {
            warmup[initial++] = rms;
            if (initial == warmup.length) {
                Arrays.sort(warmup);
                floor = warmup[2];
            }
            return 0;
        }
        if (frames == 0) {
            System.arraycopy(block, 0, recent, position*SAMPLES, SAMPLES);
            position = (position+1)%LEAD;
            if (rms < Math.max(110, 3.3*floor)) {
                above = 0;
                floor += (rms-floor) * (rms > floor ? .04 : .1);
            } else if (++above == 3) {
                above = 0;
                for (int i = 0; i < LEAD; i++)
                    System.arraycopy(recent, (position+i)%LEAD*SAMPLES, speech, i*SAMPLES, SAMPLES);
                frames = LEAD;
                voiced = 3;
                quiet = 0;
                overflow = false;
            }
            return 0;
        }
        if (rms < Math.max(75, floor*1.9)) {
            quiet++;
        } else {
            quiet = 0;
            voiced++;
        }
        if (frames < speech.length/SAMPLES) {
            System.arraycopy(block, 0, speech, frames*SAMPLES, SAMPLES);
            frames++;
        } else {
            overflow = true;
            floor += .09 * (rms-floor);
        }
        if (quiet < TAIL) return 0;
        int result = overflow || voiced < 18 ? -1 : (frames-TAIL+2)*SAMPLES;
        frames = 0;
        position = 0;
        Arrays.fill(recent, (short)0);
        return result;
    }

    void erase() {
        Arrays.fill(speech, (short)0);
        Arrays.fill(recent, (short)0);
    }
}
