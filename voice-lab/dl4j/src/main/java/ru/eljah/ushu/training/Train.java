package ru.eljah.ushu.training;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static ru.eljah.ushu.training.Corpus.*;

/** Fit all candidates from the same baseline. No access to held-out rows during model selection. */
public final class Train {
    private static final double[] PENALTY = {0, .035, .08, .18, .4, .8};
    private final Model[] models = new Model[3];
    private final Path baseline, frozen;
    private boolean recompute;

    private Corpus rows(Model model,String part) throws Exception {
        return recompute ? Sequences.features(frozen,model,part) : Corpus.load(frozen,model,part);
    }

    Train(Path root, Path frozen) throws IOException {
        this.baseline = root;
        this.frozen = frozen;
        for (int i = 0; i < models.length; i++) models[i] = new Model(root, MODELS.get(i));
        if (!models[0].labels.equals(models[1].labels)
                || !models[0].labels.equals(models[2].labels.subList(0, 18)))
            throw new IOException("Inconsistent class vocabularies");
    }

    static final class Result {
        final int[][] counts = new int[4][3];
        int score() {
            int[] weights = {2, 1, 2, 3};
            int s = 0;
            for (int i = 0; i < 4; i++) s += weights[i] * (counts[i][0] - 4 * counts[i][1]);
            return s;
        }
        public String toString() { return Arrays.deepToString(counts); }
    }

    private static double[] logSoftmax(float[] z) {
        double max = Double.NEGATIVE_INFINITY;
        for (float f : z) max = Math.max(max, f);
        double sum = 0;
        for (float f : z) sum += Math.exp(f - max);
        double[] out = new double[z.length];
        for (int j=0; j<z.length; j++) out[j] = z[j] - max - Math.log(sum);
        return out;
    }

    private static boolean active(int label) {
        return (label >= 18 && label < 30) || (label >= 36 && label < 42);
    }

    private Result measure(Corpus[] data, float[][][] changes) {
        float[][][] scores = new float[3][][];
        for (int m = 0; m < 3; m++) scores[m] = models[m].scores(data[m], changes[m]);
        Result result = new Result();
        for (int i = 0; i < scores[2].length; i++) {
            int target = data[2].y()[i];
            if (target >= 18 && !active(target)) continue;
            double[] combined = logSoftmax(scores[2][i]);
            for (int m = 0; m < 2; m++) {
                double[] who = logSoftmax(scores[m][2*i]), what = logSoftmax(scores[m][2*i+1]);
                for (int c = 18; c < 44; c++) {
                    String[] pair = models[2].labels.get(c).split(" ");
                    combined[c] += .5 * (who[models[m].labels.indexOf(pair[0])]
                            + what[models[m].labels.indexOf(pair[1])]);
                }
            }
            int winner = -1;
            double first = Double.NEGATIVE_INFINITY, second = first;
            for (int c = 18; c < 44; c++) if (active(c)) {
                if (combined[c] > first) {
                    second = first;
                    first = combined[c];
                    winner = c;
                } else second = Math.max(second, combined[c]);
            }
            int group = target < 18 ? 3 : data[2].original()[i] ? 0 : (target==26 || target==27) ? 1 : 2;
            int outcome = first < -3 || first - second < 1 ? 2 : winner == target ? 0 : 1;
            result.counts[group][outcome]++;
        }
        return result;
    }

    private Corpus[] evaluation(String part) throws Exception {
        Corpus[] rows = new Corpus[3];
        for (int m = 0; m < 3; m++) rows[m] = rows(models[m], part);
        for (int m = 0; m < 2; m++) {
            if (rows[m].y().length != rows[2].y().length * 2) throw new IOException("Invalid evaluation lengths");
            for (int i=0; i<rows[m].y().length; i++) {
                if (rows[m].y()[i]!=rows[2].y()[i/2] || rows[m].original()[i]!=rows[2].original()[i/2])
                    throw new IOException("Misaligned evaluation rows");
            }
        }
        return rows;
    }

    record Run(double selected, Result dev, Result joined) {}

    Run train(Path out) throws Exception {
        if (Files.exists(out) && Files.isSameFile(baseline,out))
            throw new IOException("The baseline cannot be used as an output directory");
        if (Files.exists(out) && !Files.isRegularFile(out.resolve("metrics.txt"))) {
            for (Model model:models) if(Files.exists(out.resolve(model.name+"-128.bin")))
                throw new IOException("Choose an empty output directory: "+out);
        }
        float[][][][] delta = new float[PENALTY.length][3][][];
        for (int m=0; m<3; m++) {
            Model model = models[m];
            Corpus fit = rows(model, "train");
            var objective = new Residual(model.scores(fit,null), model.learn, fit.y(), fit.original());
            for (int a=1; a<PENALTY.length; a++) {
                delta[a][m] = objective.fit(fit.x(), PENALTY[a]);
                System.out.printf(Locale.ROOT, "fit %s n=%d penalty=%s%n",model.name,fit.y().length,PENALTY[a]);
            }
        }
        Corpus[] dev = evaluation("dev");
        Result[] metrics = new Result[PENALTY.length];
        int best=0;
        StringBuilder report=new StringBuilder("dev: original, joined, other, isolated [correct, wrong, skipped]\n");
        for (int a=0; a<PENALTY.length; a++) {
            metrics[a]=measure(dev, delta[a]);
            report.append(PENALTY[a]).append(" ").append(metrics[a]).append("\n");
            if (metrics[a].score()>=metrics[best].score()) best=a;
        }
        if (metrics[best].score()<=metrics[0].score()) {
            best=0;
            for(int i=0;i<3;i++) delta[0][i]=new float[models[i].learn.length][WIDTH+1];
        }
        report.append("selected ").append(PENALTY[best]).append("\n");
        Corpus[] joined = evaluation("joined");
        Result test=measure(joined,delta[best]);
        report.append("joined (pre-cut, no VAD), before ").append(Arrays.toString(measure(joined,delta[0]).counts[1]))
                .append(" after ").append(Arrays.toString(test.counts[1])).append("\n");
        for (int m=0; m<3; m++) models[m].write(out, delta[best][m]);
        Files.writeString(out.resolve("metrics.txt"),report);
        System.out.print(report);
        return new Run(PENALTY[best],metrics[best],test);
    }

    public static void main(String[] args) throws Exception {
        if (args.length==4 && args[0].equals("adapt")) {
            Train run=new Train(Path.of(args[2]),Path.of(args[1]));
            run.recompute=true;
            run.train(Path.of(args[3]));
            return;
        }
        if (args.length==5 && args[0].equals("transfer")) {
            Transfer.train(Path.of(args[1]),Path.of(args[2]),args[3],Integer.parseInt(args[4]));
            return;
        }
        if (args.length==4 && args[0].equals("commands")) {
            Pretrain.train(Path.of(args[1]),Path.of(args[2]),Integer.parseInt(args[3]));
            return;
        }
        if (args.length!=0 && args.length!=3)
            throw new IllegalArgumentException("Expected [baseline-directory features-directory destination]");
        Path root = Path.of(System.getProperty("training.root", ".")).toAbsolutePath().normalize();
        Path start = args.length==0 ? root.resolve("../out/synthetic") : Path.of(args[0]);
        Path data = args.length==0 ? root.resolve("frozen") : Path.of(args[1]);
        Path out = args.length==0 ? root.resolve("target/ildar") : Path.of(args[2]);

        new Train(start,data).train(out);
    }
}
