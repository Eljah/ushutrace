package ru.eljah.ushu.training;

import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.nn.workspace.LayerWorkspaceMgr;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.factory.Nd4j;

import static ru.eljah.ushu.training.Corpus.WIDTH;

/** Full-batch head adaptation. Unchanged logits are folded into one constant per window. */
final class Residual {
    private static final int NEW_TARGET = 0, OLD_TARGET = 1, KEEP = 2, CONTRAST = 3;
    private static final double[] CE = {1, .18, .08, .85};
    private final int n, k;
    private final int[] counts = new int[4];
    private final int[] category;
    private final boolean[] near;
    private final int[] targets;
    private final double[] fixed;
    private final double[][] shifted;
    private int competitors;

    Residual(float[][] scores, int[] selected, byte[] labels, boolean[] original) {
        n = scores.length;
        k = selected.length;
        category = new int[n];
        targets = new int[n];
        near = new boolean[n];
        fixed = new double[n];
        shifted = new double[n][k];
        int[] map = new int[scores[0].length];
        java.util.Arrays.fill(map, -1);
        for (int j = 0; j < k; j++) map[selected[j]] = j;
        for (int i = 0; i < n; i++) {
            targets[i] = map[labels[i]];
            boolean target = targets[i] >= 0;
            category[i] = target ? (original[i] ? OLD_TARGET : NEW_TARGET) : (original[i] ? KEEP : CONTRAST);
            counts[category[i]]++;
            float max = Float.NEGATIVE_INFINITY, chosen = Float.NEGATIVE_INFINITY;
            for (float score : scores[i]) max = Math.max(max, score);
            for (int j = 0; j < map.length; j++) {
                double v = scores[i][j] - max;
                if (map[j] < 0) fixed[i] += Math.exp(v);
                else {
                    shifted[i][map[j]] = v;
                    chosen = Math.max(chosen, scores[i][j]);
                }
            }
            near[i] = !target && chosen - max > -4;
            if (near[i]) competitors++;
        }
        for (int c : counts) if (c == 0) throw new IllegalArgumentException("Empty training stratum");
    }

    /** Derivative of the weighted cross entropy and false-activation penalties w.r.t. the residual logits. */
    float[] gradient(float[] change, double lambda) {
        float[] g = new float[n * k];
        double[] p = new double[k];
        for (int i = 0; i < n; i++) {
            int c = category[i];
            double total = fixed[i];
            for (int j = 0; j < k; j++) total += p[j] = Math.exp(shifted[i][j] + change[j*n+i]);
            for (int j = 0; j < k; j++) {
                double d = change[j*n+i], up = Math.max(0, d);
                double v = CE[c] / counts[c] * (p[j] / total - (j == targets[i] ? 1 : 0));
                if (c == KEEP) v += 2 * (lambda * up + .012 * d) / (k * counts[c]);
                if (c == CONTRAST) v += 2 * lambda * .85 * up / (k * counts[c]);
                if (near[i]) v += 2 * .12 * up / (k * competitors);
                g[j*n+i] = (float) v;
            }
        }
        return g;
    }

    private static float[] columnMajor(INDArray matrix) {
        if(matrix.ordering()=='f' && !matrix.isView() && matrix.data().length()==matrix.length())
            return matrix.data().asFloat();
        try (var copy = matrix.dup('f')) { return copy.data().asFloat(); }
    }

    float[][] fit(float[][] features, double lambda) {
        var config = new NeuralNetConfiguration.Builder().seed(728).list()
                .layer(new DenseLayer.Builder().nIn(WIDTH+1).nOut(k).hasBias(false)
                        .weightInit(WeightInit.ZERO).activation(Activation.IDENTITY).build()).build();
        var workspace = LayerWorkspaceMgr.noWorkspaces();
        float[][] first = new float[k][WIDTH+1], second = new float[k][WIDTH+1], delta = new float[k][WIDTH+1];
        var net = new MultiLayerNetwork(config);
        try (var input = Nd4j.create(features)) {
            net.init();
            var layer = net.getLayer(0);
            layer.setBackpropGradientsViewArray(Nd4j.zeros(1, layer.numParams()));
            INDArray weight = layer.getParam("W");
            for (int step = 1; step <= 170; step++) {
                try (var prediction = layer.activate(input, true, workspace);
                     var epsilon = Nd4j.create(gradient(columnMajor(prediction), lambda), new long[]{n,k}, 'f')) {
                    var back = layer.backpropGradient(epsilon, workspace);
                    try (var dx = back.getSecond()) {
                        float[][] dw = back.getFirst().getGradientFor("W").transpose().toFloatMatrix();
                        adam(delta, dw, first, second, step, lambda);
                    }
                }
                try (var update = Nd4j.create(delta)) { weight.assign(update.transpose()); }
            }
        }
        finally { net.close(); }
        return delta;
    }

    // Bias correction precedes epsilon, matching the ordering used by the historical Adam optimizer.
    private static void adam(float[][] delta, float[][] g, float[][] m, float[][] v, int step, double lambda) {
        double alpha = .025 / (1 - Math.pow(.9, step));
        double scale = Math.sqrt(1 - Math.pow(.999, step));
        for (int j = 0; j < delta.length; j++) for (int i = 0; i <= WIDTH; i++) {
            float grad = (float) (g[j][i] + .07 * lambda * delta[j][i]);
            m[j][i] += .1f * (grad - m[j][i]);
            v[j][i] = .999f * v[j][i] + .001f * grad * grad;
            delta[j][i] -= (float)(alpha * m[j][i] / (Math.sqrt(v[j][i]) / scale + 1e-8));
        }
    }
}
