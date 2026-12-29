package ru.eljah.ushu.voice;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import static ru.eljah.ushu.voice.PhraseTable.Mode.*;

/** Dependency-free self-check; requires the three exported models and one non-silent WAV. */
public final class PhraseTableCheck {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("models/ phrases.txt sample.wav");
        Path dir = Path.of(args[0]), table = Path.of(args[1]);
        float[] audio = GruClassifier.wav(Path.of(args[2]), 160001);

        float[] edges = new float[5 * 160 + 1];
        edges[0] = .01f; // below relative energy threshold
        edges[160] = edges[800] = 1;
        CommandProbe.Span span = CommandProbe.active(edges);
        check(span.at(26) == 368 && span.at(76) == 768 && span.at(50) == 560, "Window centers");

        PhraseTable fused = new PhraseTable(dir, table, FUSED, 26);
        check(fused.predict(new float[16000]).accepted(0).equals("_reject"), "Silence");
        check(fused.predict(new float[0]).accepted(0).equals("_reject"), "Empty input");
        check(new PhraseTable.Result("a", "b", 0, new double[2]).accepted(0).equals("_reject"), "Tie");

        PhraseTable.Result result = fused.predict(audio);
        check(result.margin() > 0 && result.accepted(0).equals(result.winner()), "Forced choice");
        check(result.accepted(Math.nextUp(result.margin())).equals("_reject"), "Small margin");
        check(result.accepted(result.margin()).equals(result.winner()), "Inclusive threshold");
        double[] ordered = result.logits().clone();
        Arrays.sort(ordered);
        check(result.cost() == -ordered[25] && result.cost() > 0, "Absolute cost");
        check(result.accepted(0, Math.nextDown(result.cost())).equals("_reject"), "Over cost limit");
        check(result.accepted(0, result.cost()).equals(result.winner()), "Inclusive cost limit");
        List<String> names = fused.phrases();
        check(result.logits()[names.indexOf(result.winner())] == ordered[25], "Winner");
        check(result.logits()[names.indexOf(result.runnerUp())] == ordered[24], "Runner-up");
        check(result.margin() == ordered[25] - ordered[24], "Margin");

        double[] mixed = new PhraseTable(dir, table, MIXED, 26).predict(audio).logits();
        double[] balanced = new PhraseTable(dir, table, BALANCED, 26).predict(audio).logits();
        double[] whole = new PhraseTable(dir, table, WHOLE, 26).predict(audio).logits();
        for (int i = 0; i < 26; i++)
            check(result.logits()[i] == (mixed[i] + balanced[i]) / 2 + whole[i], "Fusion " + i);

        for (int n : new int[] {24, 18, 6}) {
            PhraseTable subset = new PhraseTable(dir, table, FUSED, n);
            double[] scores = subset.predict(audio).logits();
            check(scores.length == n && subset.phrases().size() == n, "Table width");
            for (int i = 0; i < n; i++) {
                int full = n == 6 ? i + 18 : (n == 18 && i >= 12) ? i + 6 : i;
                check(names.get(full).equals(subset.phrases().get(i)), "Order " + i);
                check(scores[i] == result.logits()[full], "Subset logits " + i);
            }
        }
        PhraseTable otherCrew = new PhraseTable(dir, table, FUSED,
                Set.of("Ләйсән", "Егор", "Илдар", "Зилә", "Гөлназ", "Аида"));
        check(otherCrew.phrases().size() == 18 && otherCrew.phrases().contains("аида табан")
                && !otherCrew.phrases().contains("аня табан"), "Active crew only");
        double[] changed = otherCrew.predict(audio).logits();
        for (int i = 0; i < changed.length; i++)
            check(changed[i] == result.logits()[names.indexOf(otherCrew.phrases().get(i))], "Crew mask " + i);
        try {
            new PhraseTable(dir, table, FUSED, Set.of("Ләйсән", "Егор", "Илдар", "Зилә", "Гөлназ", "суллар"));
            throw new AssertionError("Accepted a group as a crew member");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("six distinct"), "Unexpected rejection");
        }
        System.out.println("PhraseTable self-check OK");
    }
}
