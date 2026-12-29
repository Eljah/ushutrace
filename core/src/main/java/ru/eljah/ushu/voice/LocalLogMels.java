package ru.eljah.ushu.voice;

import java.util.Arrays;

/** Matches the offline training features. Two 10 ms hops per GRU step. */
final class LocalLogMels {
    static final int SAMPLES = 16_000, BANDS = 40;
    private static final int FFT = 512, WINDOW = 400, HOP = 160;
    private static final double[] HANN = new double[WINDOW];
    private static final double[][] BANK = new double[FFT / 2 + 1][BANDS];
    private static final double[] COS = new double[FFT / 2], SIN = new double[FFT / 2];

    static {
        for (int i = 0; i < WINDOW; i++) HANN[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / WINDOW);
        for (int i = 0; i < FFT / 2; i++) {
            COS[i] = Math.cos(-2 * Math.PI * i / FFT);
            SIN[i] = Math.sin(-2 * Math.PI * i / FFT);
        }
        double low = Math.log1p(50.0 / 700), high = Math.log1p(7600.0 / 700);
        double[] edges = new double[BANDS + 2];
        for (int i = 0; i < edges.length; i++)
            edges[i] = 700 * Math.expm1(low + i * (high - low) / (BANDS + 1));
        for (int k = 0; k < BANK.length; k++) {
            double hz = (double) k * SAMPLES / FFT;
            for (int j = 0; j < BANDS; j++) {
                double up = (hz - edges[j]) / (edges[j+1] - edges[j]);
                double down = (edges[j+2] - hz) / (edges[j+2] - edges[j+1]);
                BANK[k][j] = Math.max(0, Math.min(up, down));
            }
        }
    }

    private static void fft(double[] re, double[] im) {
        for (int i = 0; i < FFT; i++) {
            int j = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(FFT));
            if (i < j) {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
            }
        }
        for (int half = 1; half < FFT; half <<= 1) {
            int stride = FFT / (2 * half);
            for (int base = 0; base < FFT; base += 2 * half) {
                for (int j = 0; j < half; j++) {
                    int a = base + j, b = a + half, w = j * stride;
                    double x = re[b] * COS[w] - im[b] * SIN[w];
                    double y = re[b] * SIN[w] + im[b] * COS[w];
                    re[b] = re[a] - x;
                    im[b] = im[a] - y;
                    re[a] += x;
                    im[a] += y;
                }
            }
        }
    }

    /** Extract a zero-padded window around center without retaining the caller's PCM. */
    static float[][] window(short[] samples, int center, int size) {
        int frames = 1 + size / HOP;
        float[] signal = new float[size];
        int start = center - size / 2;
        int end = Math.min(samples.length, start + size);
        for (int i = Math.max(0, start); i < end; i++) signal[i - start] = samples[i] / 32768f;
        double sum = 0;
        for (float x : signal) sum += x;
        float mean = (float) (sum / size);
        for (int i = size - 1; i > 0; i--)
            signal[i] = signal[i] - mean - 0.97f * (signal[i-1] - mean);
        signal[0] -= mean;

        double[] re = new double[FFT], im = new double[FFT];
        double[][] mel = new double[frames][BANDS];
        double peak = 0;
        for (int t = 0; t < frames; t++) {
            Arrays.fill(re, 0);
            Arrays.fill(im, 0);
            for (int i = 0; i < WINDOW; i++) {
                int pos = t * HOP - WINDOW / 2 + i;
                if (pos >= 0 && pos < size)
                    re[(FFT - WINDOW)/2 + i] = signal[pos] * HANN[i];
            }
            fft(re, im);
            for (int k = 0; k < BANK.length; k++) {
                double power = re[k]*re[k] + im[k]*im[k];
                for (int j = 0; j < BANDS; j++) mel[t][j] += BANK[k][j] * power;
            }
            for (double v : mel[t]) peak = Math.max(peak, v);
        }

        Arrays.fill(signal, 0f);

        // Include the final frame in normalization, then only pool the preceding frames.
        double floor = peak * 1e-7 + 1e-12;
        sum = 0;
        for (double[] frame : mel)
            for (int j = 0; j < BANDS; j++) {
                frame[j] = Math.log(Math.max(floor, frame[j]));
                sum += frame[j];
            }
        double avg = sum / (frames * BANDS), variance = 0;
        for (double[] frame : mel)
            for (double v : frame) variance += (v - avg) * (v - avg);
        double scale = Math.sqrt(variance / (frames * BANDS)) + 0.001;
        float[][] out = new float[frames/2][BANDS];
        for (int t = 0; t < out.length; t++)
            for (int j = 0; j < BANDS; j++)
                out[t][j] = (float) ((0.5 * (mel[2*t][j] + mel[2*t+1][j]) - avg) / scale);
        return out;
    }
}
