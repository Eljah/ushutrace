package ru.eljah.ushu.voice;

import com.badlogic.gdx.Files;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;

/** Native LibGDX port of the frozen Fused decoder. No audio files, platform codecs or network. */
final class LocalPhraseScorer {
    private static final int WORDS = 18, CALLS = 26, WIDTH = 128;
    private static final int STEP = 160;
    private final Model mixed, balanced, whole;
    private final int[] actors = new int[CALLS], actions = new int[CALLS];

    LocalPhraseScorer(Files files) {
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
        double[] values = new double[CALLS];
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
        addWords(values, mixed, who, what);
        addWords(values, balanced, who, what);
        double[] calls = whole.predict(LocalLogMels.window(pcm, start + length / 2, 2 * LocalLogMels.SAMPLES));
        for (int i = 0; i < CALLS; i++) {
            values[i] = values[i] * .5 + calls[WORDS+i];
            if (!Double.isFinite(values[i])) throw new IllegalStateException("Invalid phrase score");
        }
        return values;
    }

    private static float[][] word(short[] pcm, int center) {
        float[][] x = LocalLogMels.window(pcm, center, LocalLogMels.SAMPLES);
        for (int i = 0; i < x.length; i++)
            if (i < 12 || i >= 37) Arrays.fill(x[i], 0f);
        return x;
    }

    private void addWords(double[] values, Model model, float[][] who, float[][] what) {
        double[] a = model.predict(who), b = model.predict(what);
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

        double[] predict(float[][] frames) {
            float[] h1 = new float[WIDTH], h2 = new float[WIDTH], pooled = new float[WIDTH];
            float[] a = new float[3 * WIDTH], b = new float[3 * WIDTH];
            for (float[] frame : frames) {
                if (Thread.currentThread().isInterrupted()) throw new CancellationException();
                lower.step(frame, h1, a, b);
                upper.step(h1, h2, a, b);
                for (int i = 0; i < WIDTH; i++) pooled[i] += h2[i];
            }
            for (int i = 0; i < WIDTH; i++) pooled[i] /= frames.length;
            float[] logits = new float[bias.length];
            affine(weights, bias, pooled, logits);
            double max = Double.NEGATIVE_INFINITY, sum = 0;
            for (float x : logits) max = Math.max(max, x);
            for (float x : logits) sum += Math.exp(x - max);
            double norm = Math.log(sum);
            double[] out = new double[logits.length];
            for (int i = 0; i < out.length; i++) out[i] = (logits[i] - max) - norm;
            return out;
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
