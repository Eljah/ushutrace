package ru.eljah.ushu.voice;

/** Convert canonical model classes into the actual seated crew's command IDs. */
final class PhraseChoice {
    static final int GROUPS = 6, CREW = 18;
    private final int[] index = new int[18];
    private final double[] cost = new double[18];
    int best = -1, second = -1;
    boolean accepted;

    void clear() {
        best = second = -1;
        accepted = false;
    }

    void map(Voice voice) {
        clear();
        for (int i=0; i<18; i++) {
            index[i] = -1;
            String label = voice.label(i).toLowerCase();
            for (int j=0; j<24; j++)
                if (label.equals(PhraseEngine.phrase(j))) { index[i]=j; break; }
        }
    }

    double cost(int id) { return cost[id]; }

    /** Keep the original normalization. A poor match must not win by exclusion. */
    int choose(double[] scores, int mode) {
        clear();
        if (scores == null || scores.length != 26) return -1;
        for (double s : scores)
            if (Double.isNaN(s) || Double.isInfinite(s) || s > 0) return -1;
        for (int i=18-mode; i<18; i++) {
            cost[i] = index[i] < 0 ? Double.POSITIVE_INFINITY : -scores[index[i]];
            if (index[i] < 0) continue;
            if (best < 0 || cost[i] < cost[best]) {
                second=best;
                best=i;
            } else if (second < 0 || cost[i] < cost[second]) second=i;
        }
        accepted = second >= 0 && cost[best] <= 3 && cost[second]-cost[best] >= (mode==GROUPS ? 2 : 1);
        return accepted ? best : -1;
    }
}
