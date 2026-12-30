package ru.eljah.ushu.voice;

import java.util.Arrays;

/** Segment a stream into short utterances using adaptive RMS hysteresis. */
final class Endpoint {
    static final double QUIET_DBFS = -40, NORMAL_DBFS = -26, LOUD_DBFS = -10;

    private double aboveBackground(double rms) {
        double power = Math.max(1, rms*rms - floor*floor);
        return 10 * Math.log(power / (32768.0*32768.0)) / Math.log(10);
    }

    /** Normalize the signal only after measurement. Preserve the existing reference voice. */
    static double paceFactor(double dbfs) {
        double range = dbfs < NORMAL_DBFS ? NORMAL_DBFS - QUIET_DBFS : LOUD_DBFS - NORMAL_DBFS;
        return 1 + .35 * Math.max(-1, Math.min(1, (dbfs - NORMAL_DBFS) / range));
    }

    static final int SAMPLES = 160; // 10 ms
    static final int SHORT_NOISE = -1;
    private static final int TEMPLATE_LEAD = 7, NETWORK_LEAD = 40, TAIL = 20, MIN_VOICED = 18;
    private static final int TEMPLATE_CAPACITY = 300;
    final short[] speech;
    private final short[] recent;
    private final boolean neural;
    private final int lead;
    private final double[] warmup = new double[8];
    // Measure only the frames already selected by the detector. Neither the PCM
    // sent for recognition nor the detection thresholds depend on these values.
    private final double[] activeRms = new double[1024];
    private int elapsed, span;
    double strokeSpeed = 1, phraseSeconds, phraseDbfs;
    private int initial, history, limit;
    private int position, above, quiet, frames, voiced;
    private boolean waitForQuiet;
    private double floor = 40;
    private int tailStart, tailWrite, templateStart;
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
        // The live meter spans the same decibels as the command, with a short peak hold.
        double relative = (aboveBackground(rms) - QUIET_DBFS) / (LOUD_DBFS - QUIET_DBFS);
        level = Math.max(.88f*level, (float)Math.min(1, relative));
        if (initial < warmup.length) {
            warmup[initial++] = rms;
            if (initial == warmup.length) {
                Arrays.sort(warmup);
                floor = warmup[2];
            }
            return 0;
        }
        if (waitForQuiet) {
            // A clipped action without its addressee must not move the boat.
            if (rms >= Math.max(110, 3.3*floor)) quiet = 0;
            else if (++quiet == TAIL) {
                waitForQuiet = false;
                quiet = 0;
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
                templateStart = Math.max(0,frames-TEMPLATE_LEAD)*SAMPLES;
                int oldest = (position + lead - frames) % lead;
                for (int i = 0; i < frames; i++)
                    System.arraycopy(recent, (oldest+i)%lead*SAMPLES, speech, i*SAMPLES, SAMPLES);
                // Keep the original model window. For sustained calls retain the
                // addressee at the start and the action at the end, in a ring.
                limit = TEMPLATE_CAPACITY + frames - TEMPLATE_LEAD;
                tailStart = (frames - 3 + limit - TAIL) / 2;
                tailWrite = tailStart;
                voiced = 3;
                elapsed = span = 3;
                quiet = 0;
            }
            return 0;
        }
        elapsed++;
        if (rms < Math.max(75, floor*1.9)) {
            quiet++;
        } else {
            // A single click during the trailing silence cannot extend the call.
            if (quiet == 0) span = elapsed;
            activeRms[voiced % activeRms.length] = rms;
            quiet = 0;
            voiced++;
        }
        if (frames < limit) {
            System.arraycopy(block, 0, speech, frames*SAMPLES, SAMPLES);
            frames++;
        } else {
            System.arraycopy(block, 0, speech, tailWrite*SAMPLES, SAMPLES);
            if (++tailWrite == limit) tailWrite = tailStart;
        }
        if (quiet < TAIL) return 0;
        int length = neural ? frames : frames - TAIL + 2;
        int result = voiced < MIN_VOICED ? SHORT_NOISE : length*SAMPLES;
        if (result > 0) {
            if (tailWrite != tailStart) {
                int newer = (tailWrite - tailStart)*SAMPLES;
                int older = (limit - tailWrite)*SAMPLES;
                short[] tmp = new short[newer];
                System.arraycopy(speech, tailStart*SAMPLES, tmp, 0, newer);
                System.arraycopy(speech, tailWrite*SAMPLES, speech, tailStart*SAMPLES, older);
                System.arraycopy(tmp, 0, speech, tailStart*SAMPLES + older, newer);
            }
            measure();
        }
        frames = 0;
        position = history = 0;
        Arrays.fill(recent, (short)0);
        return result;
    }

    // Use the same speech window as a locally recorded template without
    // modifying the model input or copying its longer context.
    byte[] template(Features features,int length){
        int end=neural?length-(TAIL-2)*SAMPLES:length;
        return features.extract(speech,templateStart,end-templateStart);
    }

    private void measure() {
        // Bounded median over the most recent 10.24 s of active frames.
        int count = Math.min(voiced, activeRms.length);
        Arrays.sort(activeRms, 0, count);
        double median = .5 * (activeRms[(count-1)/2] + activeRms[count/2]);
        phraseDbfs = aboveBackground(median);
        // Preserve the raw measurement even when the pace control saturates.
        strokeSpeed = paceFactor(phraseDbfs);
        phraseSeconds = span * .01;
    }

    /** Abandon the partial utterance but keep the measured noise floor. */
    boolean interrupted() {
        boolean speaking = frames != 0 && voiced >= MIN_VOICED;
        erase();
        position = history = above = quiet = frames = voiced = 0;
        level = 0;
        waitForQuiet = true;
        return speaking;
    }

    void erase() {
        Arrays.fill(speech, (short)0);
        Arrays.fill(recent, (short)0);
        Arrays.fill(activeRms, 0);
        strokeSpeed = 1;
        phraseSeconds = phraseDbfs = 0;
    }
}
