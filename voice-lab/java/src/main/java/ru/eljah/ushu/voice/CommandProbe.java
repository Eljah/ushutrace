package ru.eljah.ushu.voice;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Offline scoring of one isolated word or one complete two-word call in a WAV.
 * The caller supplies the mode, never the expected words or their time offsets. */
public final class CommandProbe {
    private static final Set<String> ADDRESSES = Set.of("ләйсән", "булат", "аня",
            "егор", "илдар", "зилә", "глеб", "аида", "гөлназ",
            "суллар", "уңнар", "барыгыз", "бергә");
    private static final Set<String> ACTIONS = Set.of("алга", "табан");
    private static final int STEP = 160;
    private final GruClassifier network;
    private final List<String> labels;

    public CommandProbe(byte[] model, List<String> labels) {
        network = new GruClassifier(model);
        this.labels = List.copyOf(labels);
        if (labels.size() != java.nio.ByteBuffer.wrap(model).order(
                java.nio.ByteOrder.LITTLE_ENDIAN).getInt(4))
            throw new IllegalArgumentException("Expected one label per output");
    }

    public record Guess(String raw, double confidence, boolean valid) {
        public String accepted(double threshold) {
            return valid && confidence >= threshold ? raw : "_reject";
        }
    }

    int indexOf(String label) {
        int index = labels.indexOf(label);
        if (index < 0) throw new IllegalArgumentException("Missing label: " + label);
        return index;
    }

    float[] wordScores(float[] audio, int center) {
        return network.scores(window(audio, center, LogMels.SAMPLES), true);
    }

    float[] wholeScores(float[] audio, int center) {
        return network.wholeScores(window(audio, center, 2 * LogMels.SAMPLES));
    }

    private static float[] window(float[] audio, int center, int length) {
        float[] frame = new float[length];
        int start = center - frame.length / 2;
        int from = Math.max(0, start), last = Math.min(audio.length, start + frame.length);
        System.arraycopy(audio, from, frame, from - start, last - from);
        return frame;
    }

    private Guess guess(float[] logits) {
        int best = 0;
        for (int i = 1; i < logits.length; i++) if (logits[i] > logits[best]) best = i;
        double sum = 0;
        for (float v : logits) sum += Math.exp(v - logits[best]);
        String name = labels.get(best);
        String[] parts = name.split(" ");
        boolean valid = parts.length == 2 ? ADDRESSES.contains(parts[0]) && ACTIONS.contains(parts[1])
                : ADDRESSES.contains(name) || ACTIONS.contains(name);
        return new Guess(name, 1 / sum, valid);
    }

    record Span(int start, int duration) {
        int at(int percent) {
            return start + (int) ((long) duration * percent / 100);
        }
    }

    static Span active(float[] mono16k) {
        // Match synth_data.centers. Relative RMS threshold trims only outer silence.
        double[] energy = new double[(mono16k.length + STEP - 1) / STEP];
        double peak = 0;
        for (int i = 0; i < mono16k.length; i++) {
            double x = mono16k[i];
            energy[i / STEP] += x * x;
            peak = Math.max(peak, energy[i / STEP]);
        }
        if (!(peak > 0) || !Double.isFinite(peak)) return null;
        int first = 0, last = energy.length - 1;
        while (energy[first] <= peak * .0025) first++;
        while (energy[last] <= peak * .0025) last--;
        return new Span(first * STEP, (last - first + 1) * STEP);
    }

    public Guess predict(float[] mono16k, String mode) {
        if (!Set.of("whole", "word", "phrase").contains(mode))
            throw new IllegalArgumentException("Expected whole, word or phrase");
        if (mode.equals("whole") != labels.contains("уңнар табан"))
            throw new IllegalArgumentException("Choose the corresponding word or whole model");
        Span span = active(mono16k);
        if (span == null) return new Guess("_silence", 0, false);
        if (mode.equals("whole"))
            return guess(wholeScores(mono16k, span.at(50)));
        if (mode.equals("word")) return guess(wordScores(mono16k, span.at(50)));
        Guess who = guess(wordScores(mono16k, span.at(26)));
        Guess what = guess(wordScores(mono16k, span.at(76)));
        return new Guess(who.raw + " " + what.raw, Math.min(who.confidence, what.confidence),
                ADDRESSES.contains(who.raw) && ACTIONS.contains(what.raw));
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4)
            throw new IllegalArgumentException("model.bin model.labels word|phrase|whole file.wav ...");
        CommandProbe probe = new CommandProbe(Files.readAllBytes(Path.of(args[0])),
                Files.readAllLines(Path.of(args[1])));
        for (int i = 3; i < args.length; i++) {
            float[] audio = GruClassifier.wav(Path.of(args[i]), 160001);
            if (audio.length > 160000) throw new IllegalArgumentException("Expected at most 10 seconds");
            Guess result = probe.predict(audio, args[2]);
            System.out.println(args[i] + "\t" + result.raw() + "\t" + result.confidence()
                    + "\t" + result.accepted(.75));
        }
    }
}
