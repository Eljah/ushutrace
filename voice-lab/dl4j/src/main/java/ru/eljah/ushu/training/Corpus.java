package ru.eljah.ushu.training;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;

import static java.nio.ByteOrder.LITTLE_ENDIAN;

/** One row per classified window. Fit labels are local, evaluation labels use Whole's vocabulary. */
record Corpus(float[][] x, byte[] y, boolean[] original) {
    static final int WIDTH = 128;
    static final List<String> MODELS = List.of("mixed", "balanced", "whole");

    static Corpus load(Path directory, Model model, String split) throws Exception {
        Path file = directory.resolve(model.name + "-" + split + ".gz");
        try (var input = new GZIPInputStream(Files.newInputStream(file))) {
            ByteBuffer buf = ByteBuffer.wrap(input.readNBytes(6_000_000)).order(LITTLE_ENDIAN);
            byte[] magic = new byte[8], digest = new byte[32];
            buf.get(magic).get(digest);
            if (!Arrays.equals(magic, "USHTGRU1".getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                    || !Arrays.equals(digest, MessageDigest.getInstance("SHA-256").digest(model.base)))
                throw new IOException("Wrong feature file or base weights: " + file);
            int size = buf.getInt();
            if (size < 1 || buf.getInt() != WIDTH || buf.remaining() != (2L + 4 * WIDTH) * size || input.read() != -1)
                throw new IOException("Bad feature dimensions: " + file);
            byte[] labels = new byte[size];
            boolean[] old = new boolean[size];
            buf.get(labels);
            for (int i = 0; i < size; i++) {
                if (labels[i] < 0 || labels[i] >= (split.equals("train") ? model.classes() : 44))
                    throw new IOException("Invalid class");
                int flag = buf.get();
                if (flag != 0 && flag != 1) throw new IOException("Invalid source flag");
                old[i] = flag == 1;
            }
            float[][] features = new float[size][WIDTH + 1];
            FloatBuffer f = buf.asFloatBuffer();
            for (float[] row : features) {
                f.get(row, 0, WIDTH);
                for (float value : row) if (!Float.isFinite(value)) throw new IOException("Nonfinite feature");
                row[WIDTH] = 1; // Augment the matrix to learn the bias in exactly the same way.
            }
            return new Corpus(features, labels, old);
        }
    }

    static final class Model {
        final String name;
        final byte[] base;
        final List<String> labels;
        final int[] learn;
        final float[][] head;
        final int offset;

        Model(Path directory, String name) throws IOException {
            this.name = name;
            labels = Files.readAllLines(directory.resolve(name + "-128.labels"));
            base = Files.readAllBytes(directory.resolve(name + "-128.bin"));
            ByteBuffer buf = ByteBuffer.wrap(base).order(LITTLE_ENDIAN);
            offset = 8 + 4 * 3 * WIDTH * (40 + 3 * WIDTH + 4);
            if (classes() != (name.equals("whole") ? 44 : 18)
                    || buf.getInt() != WIDTH || buf.getInt() != classes()
                    || base.length != offset + 4 * classes() * (WIDTH + 1))
                throw new IOException("Unexpected model format: " + name);
            learn = name.equals("whole")
                    ? new int[]{labels.indexOf("илдар"),labels.indexOf("илдар алга"),labels.indexOf("илдар табан")}
                    : new int[]{labels.indexOf("илдар")};
            for (int i : learn) if (i < 0) throw new IOException("Unknown name in " + name);
            buf.position(offset);
            head = new float[classes()][WIDTH + 1];
            for (float[] row : head) for (int j = 0; j < WIDTH; j++) row[j] = buf.getFloat();
            for (float[] row : head) row[WIDTH] = buf.getFloat();
        }

        int classes() { return labels.size(); }

        float[][] scores(Corpus data, float[][] delta) {
            float[][] z = new float[data.y.length][classes()];
            for (int i = 0; i < z.length; i++) {
                for (int j = 0; j < classes(); j++) z[i][j] = dot(data.x[i], head[j]);
                if (delta != null)
                    for (int j = 0; j < learn.length; j++) z[i][learn[j]] += dot(data.x[i], delta[j]);
            }
            return z;
        }

        private static float dot(float[] x, float[] w) {
            float s = 0;
            for (int i = 0; i < x.length; i++) s += x[i] * w[i];
            return s;
        }

        byte[] encode(float[][] delta) {
            byte[] output = base.clone();
            ByteBuffer buf = ByteBuffer.wrap(output).order(LITTLE_ENDIAN);
            for (int i = 0; i < learn.length; i++) {
                int c = learn[i];
                for (int k = 0; k <= WIDTH; k++) {
                    int index = k == WIDTH ? classes() * WIDTH + c : c * WIDTH + k;
                    float value = head[c][k] + delta[i][k];
                    if (!Float.isFinite(value)) throw new ArithmeticException("Nonfinite coefficient");
                    buf.putFloat(offset + 4 * index, value);
                }
            }
            return output;
        }

        void write(Path out, float[][] delta) throws IOException {
            Files.createDirectories(out);
            Files.write(out.resolve(name + "-128.bin"), encode(delta));
            Files.writeString(out.resolve(name + "-128.labels"), String.join("\n", labels) + "\n");
        }
    }
}
