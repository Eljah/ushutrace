package ru.eljah.ushu.voice;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Closed-set experiment on one isolated call, mono 16 kHz. Scores combine
 * log-softmax outputs; they are not calibrated probabilities of a command.
 */
public final class PhraseTable {
    public enum Mode { MIXED, BALANCED, WHOLE, FUSED }

    public record Result(String winner, String runnerUp, double margin, double[] logits) {
        public double cost() {
            return -Arrays.stream(logits).max().orElseThrow();
        }

        /** winner() gives the forced choice. Silence and ties never trigger a command. */
        public String accepted(double minMargin) {
            return accepted(minMargin, Double.POSITIVE_INFINITY);
        }

        public String accepted(double minMargin, double maxCost) {
            if (!Double.isFinite(minMargin) || minMargin < 0)
                throw new IllegalArgumentException("Expected a finite, nonnegative margin");
            if (!(maxCost >= 0)) throw new IllegalArgumentException("Expected a nonnegative cost");
            return margin > 0 && margin >= minMargin && cost() <= maxCost ? winner : "_reject";
        }
    }

    private final List<String> phrases;
    private final CommandProbe mixed, balanced, whole;

    private static CommandProbe load(Path dir, String model) throws IOException {
        return new CommandProbe(Files.readAllBytes(dir.resolve(model + "-128.bin")),
                Files.readAllLines(dir.resolve(model + "-128.labels")));
    }

    /** The 18-call subset uses the first six names in lab/phrases.txt. */
    public PhraseTable(Path dir, Path table, Mode mode, int count) throws IOException {
        this(dir, table, mode, count, null);
    }

    /** Select six people in any seating order. The canonical phrase order is retained. */
    public PhraseTable(Path dir, Path table, Mode mode, Set<String> crew) throws IOException {
        this(dir, table, mode, 18, Set.copyOf(crew));
    }

    private PhraseTable(Path dir, Path table, Mode mode, int count, Set<String> crew) throws IOException {
        java.util.Objects.requireNonNull(mode);
        List<String> lines = Files.readAllLines(table).stream()
                .map(s -> s.strip().toLowerCase(Locale.ROOT)).toList();
        if (lines.size() != 41 || new HashSet<>(lines).size() != lines.size())
            throw new IllegalArgumentException("Expected 15 words and 26 distinct phrases");
        List<String> actors = lines.subList(0, 13);
        List<String> verbs = lines.subList(13, 15);
        List<String> pairs = lines.subList(15, 41);
        if (!pairs.equals(actors.stream().flatMap(a -> verbs.stream().map(v -> a + " " + v)).toList()))
            throw new IllegalArgumentException("Unexpected phrase order");
        Set<String> allowed = new HashSet<>(actors.subList(0, switch (count) {
            case 6 -> 0;
            case 18 -> 6;
            case 24 -> 9;
            case 26 -> 13;
            default -> throw new IllegalArgumentException("Expected 26, 24, 18 or 6 calls");
        }));
        if (crew != null) {
            allowed.clear();
            for (String member : crew) allowed.add(member.strip().toLowerCase(Locale.ROOT));
            if (allowed.size() != 6 || !actors.subList(0, 9).containsAll(allowed))
                throw new IllegalArgumentException("Expected six distinct names from the roster");
        }
        allowed.addAll(Set.of("суллар", "уңнар", "барыгыз"));
        phrases = pairs.stream().filter(p -> allowed.contains(actor(p))).toList();
        if (phrases.size() != count) throw new IllegalArgumentException("Missing group commands");

        mixed = mode == Mode.FUSED || mode == Mode.MIXED ? load(dir, "mixed") : null;
        balanced = mode == Mode.FUSED || mode == Mode.BALANCED ? load(dir, "balanced") : null;
        whole = mode == Mode.FUSED || mode == Mode.WHOLE ? load(dir, "whole") : null;
    }

    private static String actor(String phrase) {
        return phrase.substring(0, phrase.indexOf(' '));
    }

    public List<String> phrases() {
        return phrases;
    }

    // Normalize before masking. Keep competing words and _other in the denominator,
    // so a poor fit cannot become confident just by narrowing the crew list.
    private static double[] logSoftmax(float[] logits) {
        double max = Double.NEGATIVE_INFINITY;
        for (float value : logits) max = Math.max(max, value);
        double sum = 0;
        for (float value : logits) sum += Math.exp(value - max);
        double norm = Math.log(sum);
        double[] values = new double[logits.length];
        for (int i = 0; i < values.length; i++) values[i] = (logits[i] - max) - norm;
        return values;
    }

    private void addWords(double[] scores, CommandProbe model, float[] audio, CommandProbe.Span span) {
        double[] who = logSoftmax(model.wordScores(audio, span.at(26)));
        double[] what = logSoftmax(model.wordScores(audio, span.at(76)));
        for (int i = 0; i < phrases.size(); i++) {
            String phrase = phrases.get(i);
            String verb = phrase.substring(phrase.indexOf(' ') + 1);
            scores[i] += who[model.indexOf(actor(phrase))] + what[model.indexOf(verb)];
        }
    }

    public Result predict(float[] mono16k) {
        CommandProbe.Span span = CommandProbe.active(mono16k);
        double[] scores = new double[phrases.size()];
        if (span == null) {
            Arrays.fill(scores, Double.NEGATIVE_INFINITY);
            return new Result("_silence", "_silence", 0, scores);
        }
        if (mixed != null) addWords(scores, mixed, mono16k, span);
        if (balanced != null) addWords(scores, balanced, mono16k, span);
        if (mixed != null && balanced != null)
            for (int i = 0; i < scores.length; i++) scores[i] *= .5;
        if (whole != null) {
            double[] calls = logSoftmax(whole.wholeScores(mono16k, span.at(50)));
            for (int i = 0; i < scores.length; i++) scores[i] += calls[whole.indexOf(phrases.get(i))];
        }
        int first = -1, second = -1;
        for (int i = 0; i < scores.length; i++) {
            if (!Double.isFinite(scores[i])) throw new IllegalArgumentException("Nonfinite score");
            if (first < 0 || scores[i] > scores[first]) {
                second = first;
                first = i;
            } else if (second < 0 || scores[i] > scores[second]) {
                second = i;
            }
        }
        return new Result(phrases.get(first), phrases.get(second), scores[first] - scores[second], scores);
    }

    /** TSV: path, decision, forced winner, runner-up, margin, normalized logits in phrases() order. */
    public static void main(String[] args) throws Exception {
        if (args.length < 6)
            throw new IllegalArgumentException("models/ phrases.txt fused|mixed|balanced|whole 26|24|18|6 minMargin [--max-cost=N] file.wav ...");
        PhraseTable table = new PhraseTable(Path.of(args[0]), Path.of(args[1]),
                Mode.valueOf(args[2].toUpperCase(Locale.ROOT)), Integer.parseInt(args[3]));
        double threshold = Double.parseDouble(args[4]);
        int first = 5;
        double maxCost = Double.POSITIVE_INFINITY;
        if (args[first].startsWith("--max-cost=")) {
            maxCost = Double.parseDouble(args[first++].substring("--max-cost=".length()));
            if (first == args.length) throw new IllegalArgumentException("Missing input WAV");
        }
        PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        for (int i = first; i < args.length; i++) {
            float[] audio = GruClassifier.wav(Path.of(args[i]), 160001);
            if (audio.length > 160000) throw new IllegalArgumentException("Expected at most 10 seconds");
            Result r = table.predict(audio);
            StringBuilder line = new StringBuilder(args[i]).append('\t').append(r.accepted(threshold, maxCost))
                    .append('\t').append(r.winner()).append('\t').append(r.runnerUp()).append('\t').append(r.margin());
            for (double score : r.logits()) line.append('\t').append(score);
            out.println(line);
        }
    }
}
