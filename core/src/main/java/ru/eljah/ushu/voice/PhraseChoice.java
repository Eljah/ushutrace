package ru.eljah.ushu.voice;

/** Convert canonical model classes into the actual seated crew's command IDs. */
final class PhraseChoice {
    static final int GROUPS = 6, CREW = 18;
    private final int[] index = new int[Voice.COUNT];
    private final double[] cost = new double[Voice.COUNT];
    int best = -1, second = -1;
    boolean accepted;

    void clear() {
        best = second = -1;
        accepted = false;
    }

    void map(Voice voice) {
        clear();
        for (int i=0; i<Voice.COUNT; i++) {
            index[i] = -1;
            String label = voice.label(i).toLowerCase();
            for (int j=0; j<PhraseEngine.CLASSES; j++)
                if (label.equals(PhraseEngine.phrase(j))) { index[i]=j; break; }
        }
    }

    double cost(int id) { return cost[id]; }

    /** Always return the best available action for a completed utterance, even on a tie. */
    int choose(double[] scores, int mode) {
        clear();
        if (scores == null || scores.length != PhraseEngine.CLASSES) return -1;
        for (double s : scores)
            if (Double.isNaN(s) || Double.isInfinite(s) || s > 0) return -1;
        for (int i=0; i<Voice.COUNT; i++) {
            int target = Voice.target(i);
            if (mode == GROUPS && target >= 0 && target < 6) {
                cost[i] = Double.POSITIVE_INFINITY;
                continue;
            }
            cost[i] = index[i] < 0 ? Double.POSITIVE_INFINITY : -scores[index[i]];
            if (index[i] < 0) continue;
            if (best < 0 || cost[i] < cost[best]) {
                second=best;
                best=i;
            } else if (second < 0 || cost[i] < cost[second]) second=i;
        }
        accepted = best >= 0;
        return best;
    }
}
