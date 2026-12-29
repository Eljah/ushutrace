package ru.eljah.ushu.voice;

import java.util.Arrays;

/** Segment a stream into short utterances using adaptive RMS hysteresis. */
final class Endpoint {
    static final int SAMPLES = 160; // 10 ms
    private static final int TEMPLATE_LEAD = 7, NETWORK_LEAD = 40, TAIL = 20;
    private static final int TEMPLATE_CAPACITY = 300;
    final short[] speech;
    private final short[] recent;
    private final boolean neural;
    private final int lead;
    private final double[] warmup = new double[8];
    private int initial, history, limit;
    private int position, above, quiet, frames, voiced;
    private double floor = 40;
    private boolean overflow;
    float level;

    Endpoint() { this(false); }

    Endpoint(boolean neural) {
        this.neural = neural;
        lead = neural ? NETWORK_LEAD : TEMPLATE_LEAD;
        recent = new short[lead*SAMPLES];
        speech = new short[(TEMPLATE_CAPACITY + lead - TEMPLATE_LEAD)*SAMPLES];
    }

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
            position = (position+1)%lead;
            if (history < lead) history++;
            if (rms < Math.max(110, 3.3*floor)) {
                above = 0;
                floor += (rms-floor) * (rms > floor ? .04 : .1);
            } else if (++above == 3) {
                above = 0;
                // The networks normalize over the surrounding audio. Retain quiet context
                // already heard, without inserting zeros at start or replaying the last call.
                frames = neural ? history : lead;
                int oldest = (position + lead - frames) % lead;
                for (int i = 0; i < frames; i++)
                    System.arraycopy(recent, (oldest+i)%lead*SAMPLES, speech, i*SAMPLES, SAMPLES);
                // Preserve the original maximum duration measured from the trigger.
                limit = TEMPLATE_CAPACITY + frames - TEMPLATE_LEAD;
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
        if (frames < limit) {
            System.arraycopy(block, 0, speech, frames*SAMPLES, SAMPLES);
            frames++;
        } else {
            overflow = true;
            // A long sentence is not a series of short commands. In neural mode,
            // wait for real silence before opening the detector to the next call.
            if (!neural) floor += .09 * (rms-floor);
        }
        if (quiet < TAIL) return 0;
        int length = neural ? frames : frames - TAIL + 2;
        int result = overflow || voiced < 18 ? -1 : length*SAMPLES;
        frames = 0;
        position = history = 0;
        Arrays.fill(recent, (short)0);
        return result;
    }

    void erase() {
        Arrays.fill(speech, (short)0);
        Arrays.fill(recent, (short)0);
    }
}
