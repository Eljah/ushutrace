package ru.eljah.ushu.voice;

import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.PrintWriter;
import java.util.List;
import javax.sound.sampled.*;

/** Two PyTorch-compatible GRU layers, temporal mean and linear logits. No native runtime. */
public final class GruClassifier {
    private final int width, classes;
    private final Layer bottom, top;
    private final float[] weights, bias;

    private static float[] read(FloatBuffer data, int size) {
        float[] values = new float[size];
        data.get(values);
        return values;
    }

    public GruClassifier(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 8) throw new IllegalArgumentException("Missing model header");
        width = b.getInt();
        classes = b.getInt();
        long floats = 3L * width * (LogMels.BANDS + 3L * width + 4) + (width + 1L) * classes;
        if (width < 1 || width > 8192 || classes < 1 || classes > 65536 || bytes.length != 8 + 4 * floats)
            throw new IllegalArgumentException("Bad model dimensions or length");
        FloatBuffer data = b.asFloatBuffer();
        bottom = new Layer(data, LogMels.BANDS, width);
        top = new Layer(data, width, width);
        weights = read(data, width * classes);
        bias = read(data, classes);
    }

    private static void affine(float[] w, float[] b, float[] x, float[] y) {
        int offset = 0;
        for (int i = 0; i < y.length; i++) {
            float acc = b[i];
            for (float value : x) acc += value * w[offset++];
            y[i] = acc;
        }
    }

    private static float sigmoid(float v) {
        return (float) (1.0 / (1.0 + Math.exp(-v)));
    }

    private static final class Layer {
        final float[] wi, wh, bi, bh;

        Layer(FloatBuffer data, int input, int width) {
            wi = read(data, 3 * width * input);
            wh = read(data, 3 * width * width);
            bi = read(data, 3 * width);
            bh = read(data, 3 * width);
        }

        void step(float[] x, float[] h, float[] a, float[] b) {
            affine(wi, bi, x, a);
            affine(wh, bh, h, b);
            int n = h.length;
            for (int i = 0; i < n; i++) {
                // PyTorch orders gates as reset, update, new. Reset follows the recurrent affine.
                float r = sigmoid(a[i] + b[i]);
                float z = sigmoid(a[n+i] + b[n+i]);
                float candidate = (float) Math.tanh(a[2*n+i] + r * b[2*n+i]);
                h[i] = candidate + z * (h[i] - candidate);
            }
        }
    }

    /** Input mono 16 kHz in [-1, 1]. Pad or truncate on the right to one second. */
    public float[] scores(float[] samples) {
        return scores(samples, false);
    }

    /** Center model masks the first 12 and last 13 frames after normalization. */
    public float[] scores(float[] samples, boolean center) {
        return fromFrames(LogMels.extract(samples), center);
    }

    float[] wholeScores(float[] samples) {
        return fromFrames(LogMels.extract(samples, 2 * LogMels.SAMPLES), false);
    }

    private float[] fromFrames(float[][] frames, boolean center) {
        float[] h1 = new float[width], h2 = new float[width], pooled = new float[width];
        float[] a = new float[3 * width], b = new float[3 * width];
        if (center) {
            for (int i = 0; i < frames.length; i++) {
                if (i < 12 || i >= 37) java.util.Arrays.fill(frames[i], 0f);
            }
        }
        for (float[] frame : frames) {
            bottom.step(frame, h1, a, b);
            top.step(h1, h2, a, b);
            for (int i = 0; i < width; i++) pooled[i] += h2[i];
        }
        for (int i = 0; i < width; i++) pooled[i] /= frames.length;
        float[] logits = new float[classes];
        affine(weights, bias, pooled, logits);
        return logits;
    }

    static float[] wav(Path file, int limit) throws IOException, UnsupportedAudioFileException {
        try (AudioInputStream src = AudioSystem.getAudioInputStream(file.toFile())) {
            AudioFormat f = src.getFormat();
            if (f.getChannels() != 1 || f.getSampleRate() != 16000)
                throw new IOException("Expected mono 16 kHz: " + file);
            AudioFormat pcm = new AudioFormat(16000, 16, 1, true, false);
            try (AudioInputStream audio = AudioSystem.getAudioInputStream(pcm, src)) {
                byte[] bytes = audio.readNBytes(limit * 2);
                ShortBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                float[] samples = new float[data.remaining()];
                for (int i = 0; i < samples.length; i++) samples[i] = data.get() / 32768f;
                return samples;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) throw new IllegalArgumentException("model.bin model.labels file.wav [more.wav ...]");
        GruClassifier net = new GruClassifier(Files.readAllBytes(Path.of(args[0])));
        List<String> labels = Files.readAllLines(Path.of(args[1]));
        if (labels.size() != net.classes) throw new IllegalArgumentException("Wrong label count");
        PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        for (int i = 2; i < args.length; i++) {
            float[] y = net.scores(wav(Path.of(args[i]), LogMels.SAMPLES), Boolean.getBoolean("ushut.center"));
            int best = 0;
            for (int j = 1; j < y.length; j++) if (y[j] > y[best]) best = j;
            StringBuilder line = new StringBuilder(args[i]).append('\t').append(labels.get(best));
            for (float v : y) line.append('\t').append(v);
            out.println(line);
        }
    }
}
