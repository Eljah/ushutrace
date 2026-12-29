package ru.eljah.ushu.voice;

import java.util.Arrays;

/** Segment a stream into short utterances using adaptive RMS hysteresis. */
final class Endpoint {
    static final int SAMPLES = 160; // 10 ms
    static final int SHORT_NOISE = -1, TOO_LONG = -2;
    private static final int TEMPLATE_LEAD = 7, NETWORK_LEAD = 40, TAIL = 20;
    private static final int TEMPLATE_CAPACITY = 300;
    final short[] speech;
    private final short[] recent;
    private final boolean neural;
    private final int lead;
    private final double[] warmup = new double[8];
    // Measure only the frames already selected by the detector. Neither the PCM
    // sent for recognition nor the detection thresholds depend on these values.
    private final double[] activeRms = new double[TEMPLATE_CAPACITY];
    private int elapsed, span;
    double strokeSpeed = 1, phraseSeconds, phraseDbfs;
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
            } else {
                activeRms[above] = rms;
                if (++above < 3) return 0;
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
                elapsed = span = 3;
                quiet = 0;
                overflow = false;
            }
            return 0;
        }
        elapsed++;
        if (rms < Math.max(75, floor*1.9)) {
            quiet++;
        } else {
            // A single click during the trailing silence cannot extend the call.
            if (quiet == 0) span = elapsed;
            if (voiced < activeRms.length) activeRms[voiced] = rms;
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
        int result = overflow ? TOO_LONG : voiced < 18 ? SHORT_NOISE : length*SAMPLES;
        if (result > 0) measure();
        frames = 0;
        position = history = 0;
        Arrays.fill(recent, (short)0);
        return result;
    }

    private void measure() {
        // A valid phrase fits 3 trigger frames and at most 293 following frames.
        // Median across active 10 ms windows ignores pauses and short peaks.
        Arrays.sort(activeRms, 0, voiced);
        double median = .5 * (activeRms[(voiced-1)/2] + activeRms[voiced/2]);
        double power = Math.max(1, median*median - floor*floor);
        phraseDbfs = 10 * Math.log(power / (32768.0*32768.0)) / Math.log(10);
        // Preserve the raw measurement even when the pace control saturates.
        strokeSpeed = 1 + .35 * Math.max(-1, Math.min(1, (phraseDbfs + 26) / 16));
        phraseSeconds = span * .01;
    }

    void erase() {
        Arrays.fill(speech, (short)0);
        Arrays.fill(recent, (short)0);
        Arrays.fill(activeRms, 0);
        strokeSpeed = 1;
        phraseSeconds = phraseDbfs = 0;
    }
}
