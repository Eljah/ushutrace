package ru.eljah.ushu.voice;

import com.badlogic.gdx.utils.Base64Coder;
import java.util.Arrays;

/** Fixed-size working buffers for short, speaker-dependent command templates. */
final class Features {
    private static final int WINDOW = 400, STEP = 240, FFT = 512, BANDS = 26, COEFF = 13;
    private final double[] window = new double[WINDOW], real = new double[FFT], imag = new double[FFT];
    private final double[] sin = new double[FFT / 2], cos = new double[FFT / 2];
    private final int[] edge = new int[BANDS+2], reversed = new int[FFT];
    private final double[] energy = new double[BANDS];
    private final double[][] dct = new double[COEFF][BANDS];
    private final double[] prev = new double[256], next = new double[256];

    Features() {
        for (int i = 0; i < WINDOW; i++) window[i] = .54 - .46 * Math.cos(2*Math.PI*i/(WINDOW-1));
        for (int i = 0; i < FFT/2; i++) {
            sin[i] = Math.sin(-2*Math.PI*i/FFT);
            cos[i] = Math.cos(-2*Math.PI*i/FFT);
        }
        for (int i = 0; i < FFT; i++) {
            int n = i;
            for (int j = 1; j < FFT; j <<= 1) {
                reversed[i] = 2 * reversed[i] + (n & 1);
                n >>= 1;
            }
        }
        // Equidistant on the mel scale between 100 and 7500 Hz.
        for (int i = 0; i < edge.length; i++)
            edge[i] = (int)Math.round((800 * Math.pow(8200./800, i/(BANDS+1.)) - 700)*FFT/16000.);
        for (int i = 0; i < COEFF; i++)
            for (int j = 0; j < BANDS; j++)
                dct[i][j] = Math.sqrt(2./BANDS) * Math.cos(Math.PI*(j+.5)*(i+1)/BANDS);
    }

    /** One frame = 13 quantized mel cepstra (without c0). 15 ms stride. */
    byte[] extract(short[] pcm,int length){return extract(pcm,0,length);}
    byte[] extract(short[] pcm,int offset,int length) {
        int frames = 1 + (length - WINDOW)/STEP;
        if (frames < 12 || frames >= prev.length) return null;
        double[] mean = new double[COEFF];
        double[] features = new double[frames * COEFF];
        for (int f = 0; f < frames; f++) {
            spectrum(pcm,offset,f*STEP);
            for (int j = 0; j < BANDS; j++) {
                double sum = 0;
                int a = edge[j], b = edge[j+1], c = edge[j+2];
                for (int k = a; k < b; k++) sum += real[k]*(k-a)/(b-a);
                for (int k = b; k < c; k++) sum += real[k]*(c-k)/(c-b);
                energy[j] = Math.log(1+sum);
            }
            for (int i = 0; i < COEFF; i++) {
                double x = 0;
                for (int j = 0; j < BANDS; j++) x += dct[i][j] * energy[j];
                features[f*COEFF+i] = x;
                mean[i] += x/frames;
            }
        }
        // Partial mean removal preserves some information about similar-sounding names.
        byte[] out = new byte[features.length];
        for (int i = 0; i < features.length; i++) {
            double x = features[i] - .7 * mean[i % COEFF];
            out[i] = (byte)Math.round(Math.max(-127, Math.min(127, 6*x)));
        }
        return out;
    }

    private void spectrum(short[] pcm,int offset,int start) {
        Arrays.fill(imag, 0);
        Arrays.fill(real, 0);
        double previous = start == 0 ? 0 : pcm[offset+start-1];
        for (int i = 0; i < WINDOW; i++) {
            int x = pcm[offset+start+i];
            real[reversed[i]] = (x - .97*previous)*window[i];
            previous = x;
        }
        for (int width = 2; width <= FFT; width <<= 1) {
            int half = width/2;
            for (int base = 0; base < FFT; base += width) {
                for (int i = 0; i < half; i++) {
                    int p = base+i, q = p+half, k = i*FFT/width;
                    double r = real[q]*cos[k] - imag[q]*sin[k];
                    double t = real[q]*sin[k] + imag[q]*cos[k];
                    real[q] = real[p]-r;
                    imag[q] = imag[p]-t;
                    real[p] += r;
                    imag[p] += t;
                }
            }
        }
        for (int i = 0; i <= FFT/2; i++) real[i] = real[i]*real[i] + imag[i]*imag[i];
    }

    /** Time-normalized DTW with a diagonal band and symmetric step weights. */
    double distance(byte[] a, byte[] b) {
        int n = a.length/COEFF, m = b.length/COEFF;
        double[] old = prev, row = next;
        Arrays.fill(old, Double.POSITIVE_INFINITY);
        old[0] = 0;
        int previousHi = 0;
        for (int i = 1; i <= n; i++) {
            int center = (i*m+n/2)/n;
            int lo = Math.max(1, center-m/5-2), hi = Math.min(m, center+m/5+2);
            // A very short call can advance over several template frames at once.
            if (hi > previousHi) Arrays.fill(old, previousHi+1, hi+1, Double.POSITIVE_INFINITY);
            previousHi = hi;
            row[lo-1] = Double.POSITIVE_INFINITY;
            for (int j = lo; j <= hi; j++) {
                int error = 0;
                for (int k = 0; k < COEFF; k++) {
                    int d = a[(i-1)*COEFF+k] - b[(j-1)*COEFF+k];
                    error += d*d;
                }
                double cost = error/(36.0*COEFF);
                row[j] = Math.min(old[j-1]+cost, Math.min(old[j], row[j-1])+.4)+cost;
            }
            double[] tmp = row;
            row = old;
            old = tmp;
        }
        return old[m]/(n+m);
    }

    static String encode(byte[] template) { return new String(Base64Coder.encode(template)); }

    static byte[] decode(String text) {
        if (text == null || text.isEmpty() || text.length() > 4500) return null;
        try {
            byte[] data = Base64Coder.decode(text);
            int frames = data.length/COEFF;
            if (data.length % COEFF == 0 && frames >= 12 && frames < 256) return data;
        } catch (RuntimeException ignored) {
            // A malformed local entry must not prevent starting the game.
        }
        return null;
    }
}
