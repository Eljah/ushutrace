package ru.eljah.ushu.voice;

import com.badlogic.gdx.Files;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;

/** Native LibGDX port of the Fused decoder and adapted action head. No audio files, platform codecs or network. */
final class LocalPhraseScorer {
    private static final int WORDS = 18, CALLS = 26, WIDTH = 128;
    private static final int STEP = 160;
    static final int INPUTS = 6 * WIDTH + 12*8 + 1, ACTIONS = 7;
    private final Model mixed, balanced, whole;
    private final float[] actionWeights, actionBias;
    private final int[] actors = new int[CALLS], actions = new int[CALLS];

    LocalPhraseScorer(Files files) {
        this(files, files.internal("assets/voice/actions.bin").readBytes());
    }

    // The offline trainer uses the same feature extractor with a new output layer.
    LocalPhraseScorer(Files files, byte[] head) {
        ByteBuffer data = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        if (data.remaining() != 8 + (INPUTS+1)*ACTIONS*4 || data.getInt() != INPUTS || data.getInt() != ACTIONS)
            throw new IllegalArgumentException("Invalid action model");
        FloatBuffer layer = data.asFloatBuffer();
        actionWeights = read(layer, INPUTS*ACTIONS);
        actionBias = read(layer, ACTIONS);
        mixed = new Model(files, "mixed", WORDS);
        balanced = new Model(files, "balanced", WORDS);
        whole = new Model(files, "whole", WORDS + CALLS);
        if (!mixed.labels.equals(balanced.labels))
            throw new IllegalArgumentException("Missing or inconsistent word labels");
        for (int i = 0; i < CALLS; i++) {
            String phrase = PhraseEngine.phrase(i);
            int split = phrase.indexOf(' ');
            actors[i] = mixed.labels.indexOf(phrase.substring(0, split));
            actions[i] = mixed.labels.indexOf(phrase.substring(split + 1));
            if (actors[i] < 0 || actions[i] < 0 || !whole.labels.get(WORDS+i).equals(phrase))
                throw new IllegalArgumentException("Invalid class mapping for " + phrase);
        }
    }

    /** Mono PCM16 at 16 kHz. Keep every class in the normalization before applying a crew mask. */
    double[] scores(short[] pcm) {
        return scores(pcm, new float[INPUTS]);
    }

    double[] scores(short[] pcm, float[] embedding) {
        double[] values = new double[PhraseEngine.CLASSES];
        double[] energy = new double[(pcm.length + STEP - 1) / STEP];
        double peak = 0;
        for (int i = 0; i < pcm.length; i++) {
            double x = pcm[i];
            energy[i / STEP] += x * x;
            peak = Math.max(peak, energy[i / STEP]);
        }
        if (peak == 0) {
            Arrays.fill(values, -1e9);
            return values;
        }
        int first = 0, last = energy.length - 1;
        while (energy[first] <= peak * .0025) first++;
        while (energy[last] <= peak * .0025) last--;
        int start = first * STEP, length = (last - first + 1) * STEP;
        // Both word models use identical features. Mask edges only after normalization.
        float[][] who = word(pcm, start + length * 26 / 100);
        float[][] what = word(pcm, start + length * 76 / 100);
        addWords(values, mixed, who, what, embedding, 0);
        addWords(values, balanced, who, what, embedding, WIDTH);
        float[][] full = LocalLogMels.window(pcm, start + length / 2, 2 * LocalLogMels.SAMPLES);
        double[] calls = whole.predict(full, embedding, 2 * WIDTH, length);
        // A coarse 12 x 8 spectrum of the ending helps separate «алга» from «артка».
        for (int j=0; j<12; j++) {
            int t = Math.min(full.length-1, full.length/2 + (2*j+1)*length/(96*STEP));
            for (int b=0; b<LocalLogMels.BANDS; b++)
                embedding[6*WIDTH+j*8+b/5] += full[t][b]*.2f;
        }
        for (int i = 0; i < CALLS; i++) values[i] = values[i] * .5 + calls[WORDS+i];

        // A reverse stroke has the same addressee as the corresponding original pair.
        // The word models see the address without its unfamiliar ending.
        for (int i = 0; i < 12; i++) values[CALLS+i] += .5 * Math.max(calls[WORDS+2*i], calls[WORDS+2*i+1]);
        embedding[INPUTS-1] = length / (float) LocalLogMels.SAMPLES;
        float[] logits = new float[ACTIONS];
        affine(actionWeights, actionBias, embedding, logits);
        double[] action = logSoftmax(logits);
        // Keep all previous rankings inside the original family. Score a standalone
        // call once, without fabricating a missing addressee for «руль» or «тарак».
        normalize(values, 0, CALLS, Math.max(action[0],action[1]));
        normalize(values, CALLS, 38, action[2]);
        System.arraycopy(action, 3, values, 38, 4);
        for (double score : values)
            if (!Double.isFinite(score)) throw new IllegalStateException("Invalid phrase score");
        return values;
    }

    private static void normalize(double[] values, int from, int end, double weight) {
        double max = Double.NEGATIVE_INFINITY;
        for (int i = from; i < end; i++) max = Math.max(max, values[i]);
        for (int i = from; i < end; i++) values[i] = values[i] - max + weight;
    }

    private static double[] logSoftmax(float[] logits) {
        double max = Double.NEGATIVE_INFINITY, sum = 0;
        for (float x : logits) max = Math.max(max, x);
        for (float x : logits) sum += Math.exp(x - max);
        double norm = Math.log(sum);
        double[] out = new double[logits.length];
        for (int i = 0; i < out.length; i++) out[i] = (logits[i] - max) - norm;
        return out;
    }

    private static float[][] word(short[] pcm, int center) {
        float[][] x = LocalLogMels.window(pcm, center, LocalLogMels.SAMPLES);
        for (int i = 0; i < x.length; i++)
            if (i < 12 || i >= 37) Arrays.fill(x[i], 0f);
        return x;
    }

    private void addWords(double[] values, Model model, float[][] who, float[][] what, float[] embedding, int offset) {
        double[] a = model.predict(who, null, 0, 0), b = model.predict(what, embedding, offset, 0);
        for (int i = 0; i < 12; i++) values[CALLS+i] += .5 * a[actors[2*i]];
        for (int i = 0; i < CALLS; i++) values[i] += a[actors[i]] + b[actions[i]];
    }

    /** Two GRU layers, mean pooling and a log-softmax output. Parameters in PyTorch order. */
    private static final class Model {
        final List<String> labels;
        final Layer lower, upper;
        final float[] weights, bias;

        Model(Files files, String name, int classes) {
            String path = "assets/voice/" + name + "-128";
            labels = Arrays.asList(files.internal(path + ".labels").readString("UTF-8").trim().split("\\r?\\n"));
            ByteBuffer bytes = ByteBuffer.wrap(files.internal(path + ".bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN);
            int floats = 3 * WIDTH * (LocalLogMels.BANDS + 3 * WIDTH + 4) + (WIDTH + 1) * classes;
            if (labels.size() != classes || bytes.remaining() != 8 + floats * 4
                    || bytes.getInt() != WIDTH || bytes.getInt() != classes)
                throw new IllegalArgumentException("Invalid model " + name);
            FloatBuffer data = bytes.asFloatBuffer();
            lower = new Layer(data, LocalLogMels.BANDS);
            upper = new Layer(data, WIDTH);
            weights = read(data, WIDTH * classes);
            bias = read(data, classes);
        }

        double[] predict(float[][] frames, float[] embedding, int offset, int length) {
            float[] h1 = new float[WIDTH], h2 = new float[WIDTH], pooled = new float[WIDTH];
            float[] a = new float[3 * WIDTH], b = new float[3 * WIDTH];
            // Pool the lower whole-phrase layer over the first half and last two
            // quarters of active speech. These bins retain the sound of the suffix.
            int[] counts = new int[3];
            for (int t = 0; t < frames.length; t++) {
                float[] frame = frames[t];
                if (Thread.currentThread().isInterrupted()) throw new CancellationException();
                lower.step(frame, h1, a, b);
                upper.step(h1, h2, a, b);
                if (length > 0) {
                    int pos = (2*t + 1 - frames.length)*STEP;
                    if (2*pos >= -length && 2*pos < length) {
                        int part = pos < 0 ? 0 : 4*pos < length ? 1 : 2;
                        counts[part]++;
                        for (int i = 0; i < WIDTH; i++) embedding[(3+part)*WIDTH+i] += h1[i];
                    }
                }
                for (int i = 0; i < WIDTH; i++) pooled[i] += h2[i];
            }
            for (int i = 0; i < WIDTH; i++) pooled[i] /= frames.length;
            if (embedding != null) System.arraycopy(pooled, 0, embedding, offset, WIDTH);
            for (int j = 0; j < 3; j++) if (counts[j] != 0)
                for (int i = 0; i < WIDTH; i++) embedding[(3+j)*WIDTH+i] /= counts[j];
            float[] logits = new float[bias.length];
            affine(weights, bias, pooled, logits);
            return logSoftmax(logits);
        }
    }

    private static float[] read(FloatBuffer data, int count) {
        float[] x = new float[count];
        data.get(x);
        return x;
    }

    private static void affine(float[] weights, float[] bias, float[] x, float[] out) {
        int offset = 0;
        for (int i = 0; i < out.length; i++) {
            float sum = bias[i];
            for (float v : x) sum += v * weights[offset++];
            out[i] = sum;
        }
    }

    private static float sigmoid(float x) {
        return (float) (1.0 / (1.0 + Math.exp(-x)));
    }

    private static final class Layer {
        final float[] wi, wh, bi, bh;

        Layer(FloatBuffer data, int input) {
            wi = read(data, 3 * WIDTH * input);
            wh = read(data, 3 * WIDTH * WIDTH);
            bi = read(data, 3 * WIDTH);
            bh = read(data, 3 * WIDTH);
        }

        void step(float[] x, float[] h, float[] a, float[] b) {
            affine(wi, bi, x, a);
            affine(wh, bh, h, b);
            for (int i = 0; i < WIDTH; i++) {
                float reset = sigmoid(a[i] + b[i]);
                float update = sigmoid(a[WIDTH+i] + b[WIDTH+i]);
                float candidate = (float) Math.tanh(a[2*WIDTH+i] + reset * b[2*WIDTH+i]);
                h[i] = candidate + update * (h[i] - candidate);
            }
        }
    }
}
