package ru.eljah.ushu.sim;

/**
 * Steady, depth-integrated potential flow. Coordinates in metres, time in seconds.
 * The FEM grid conforms to both banks. Only the stream function is stored after
 * solving, so a query conserves flux even between grid rows.
 */
public final class River implements Flow {
    public static final double LENGTH = 600;
    public static final double DISCHARGE = 13;
    private static final int PAD = 48;
    private static final double[] STATIONS = {-48, -24, 0, 18, 76, 120, 160, 213,
            274, 316, 363, 403, 445, 518, 570, 620, 648};
    private static final double[] OFFSETS = {-9, -7, 0, 0, 22, -12, 20, -9,
            17, -16, 8, -24, 8, -18, 11, 0, -6};

    private final int cells, rows, stride;
    private final double dy;
    private final double[] banks, widths, distance, h, psi;
    private int iterations;
    private double error;

    public River() {
        this(18, 1);
    }

    // Also used by the refinement test.
    River(int cells, int rowsPerMetre) {
        this.cells = cells;
        this.stride = cells + 1;
        this.dy = 1.0 / rowsPerMetre;
        this.rows = ((int)LENGTH + 2 * PAD) * rowsPerMetre;
        banks = new double[rows + 1];
        widths = new double[rows + 1];
        distance = new double[rows + 1];
        h = new double[(rows + 1) * stride];
        psi = new double[h.length];
        makeMesh();
        solve();
    }

    private static double axis(double y) {
        int i = 0;
        while (i < STATIONS.length - 2 && y > STATIONS[i + 1]) i++;
        double t = (y - STATIONS[i]) / (STATIONS[i + 1] - STATIONS[i]);
        return OFFSETS[i] + (OFFSETS[i + 1] - OFFSETS[i]) * (0.5 - 0.5 * Math.cos(Math.PI * t));
    }

    private void makeMesh() {
        for (int j = 0; j <= rows; j++) {
            double y = j * dy - PAD;
            double slope = (axis(y + 2) - axis(y - 2)) / 4;
            double normal = 17.25 + 3.2 * Math.sin(y * .073 + .32) + 2.05 * Math.cos(y * .149);
            widths[j] = normal * Math.sqrt(1 + slope * slope);
            banks[j] = axis(y) - widths[j] * .5;
            if (j > 0) {
                double dx = axis(y) - axis(y - dy);
                distance[j] = distance[j - 1] + Math.sqrt(dx * dx + dy * dy);
            }

            // Asymmetric, shallower on the inside of the bend. No dry cells.
            double skew = (axis(y + 4) + axis(y - 4) - 2 * axis(y)) * .17;
            double thalweg = 1.18 + .20 * Math.sin(y * .05) + .10 * Math.cos(y * .17);
            int base = j * stride;
            for (int i = 0; i <= cells; i++) {
                double t = 2.0 * i / cells - 1;
                int k = base + i;
                h[k] = .32 + thalweg * (1 - t * t) * (1 - t * skew);
                if (i > 0) psi[k] = psi[k - 1] + .5 * (h[k] + h[k - 1]);
            }
            // Uniform inlet/outlet velocity. Interior rows are only an initial guess.
            for (int i = 1; i < cells; i++) psi[base + i] *= DISCHARGE / psi[base + cells];
            psi[base + cells] = DISCHARGE;
        }
    }

    // Q1 isoparametric elements. Assemble integral(grad Ni . grad Nj / h) dA
    // by 2 x 2 Gauss quadrature. Store the nine entries per row of the stencil.
    private void solve() {
        double[][] a = new double[9][psi.length];
        int[] offset = {0, 1, stride, stride + 1};
        double[] gx = new double[4], gy = new double[4];
        for (int j = 0; j < rows; j++) {
            for (int i = 0; i < cells; i++) {
                int k = j * stride + i;
                for (int n = 0; n < 4; n++) {
                    double s = .5 + ((n & 1) - .5) / Math.sqrt(3);
                    double t = .5 + ((n >> 1) - .5) / Math.sqrt(3);
                    double dx = mix(widths[j], widths[j + 1], t) / cells;
                    double shear = banks[j + 1] - banks[j] + (i + s) * (widths[j + 1] - widths[j]) / cells;
                    double weight = .25 * dx * dy / bilinear(h, k, s, t);
                    for (int p = 0; p < 4; p++) {
                        double ds = ((p & 1) == 0 ? -1 : 1) * (p < 2 ? 1 - t : t);
                        double dt = (p < 2 ? -1 : 1) * ((p & 1) == 0 ? 1 - s : s);
                        gx[p] = ds / dx;
                        gy[p] = (dt - shear * gx[p]) / dy;
                    }
                    for (int p = 0; p < 4; p++) {
                        int row = k + offset[p];
                        for (int q = 0; q < 4; q++) {
                            int entry = 4 + 3 * ((q >> 1) - (p >> 1)) + (q & 1) - (p & 1);
                            a[entry][row] += weight * (gx[p] * gx[q] + gy[p] * gy[q]);
                        }
                    }
                }
            }
        }
        // Successive over-relaxation on free nodes only.
        for (int sweep = 1; sweep <= 480; sweep++) {
            double max = 0;
            for (int j = 1; j < rows; j++) {
                int end = j * stride + cells;
                for (int k = end - cells + 1; k < end; k++) {
                    double off = a[0][k] * psi[k - stride - 1] + a[1][k] * psi[k - stride]
                            + a[2][k] * psi[k - stride + 1] + a[3][k] * psi[k - 1]
                            + a[5][k] * psi[k + 1] + a[6][k] * psi[k + stride - 1]
                            + a[7][k] * psi[k + stride] + a[8][k] * psi[k + stride + 1];
                    double change = 1.75 * (-off / a[4][k] - psi[k]);
                    psi[k] += change;
                    max = Math.max(max, Math.abs(change));
                }
            }
            iterations = sweep;
            error = max / DISCHARGE;
            if (error < 1e-7) break;
        }
    }

    public int sweeps() { return iterations; }
    public double relativeChange() { return error; }

    private static double mix(double a, double b, double t) { return a + t * (b - a); }

    private double bilinear(double[] v, int k, double s, double t) {
        return mix(mix(v[k], v[k + 1], s), mix(v[k + stride], v[k + stride + 1], s), t);
    }

    private double station(double y) {
        return Math.min(rows, Math.max(0, (y + PAD) / dy));
    }

    private double section(double[] data, double y) {
        double r = station(y);
        int j = Math.min(rows - 1, (int)r);
        return mix(data[j], data[j + 1], r - j);
    }

    public double left(double y) { return section(banks, y); }
    public double right(double y) { return left(y) + width(y); }
    public double center(double y) { return left(y) + .5 * width(y); }
    public double width(double y) { return section(widths, y); }
    public double distance(double y) { return section(distance, y) - section(distance, 0); }

    private double sample(double x, double y, int component) {
        double r = station(y);
        int j = Math.min(rows - 1, (int)r);
        double t = r - j;
        double w = mix(widths[j], widths[j + 1], t);
        double fraction = (x - mix(banks[j], banks[j + 1], t)) / w;
        if (fraction < -1e-12 || fraction > 1 + 1e-12) return 0;
        double c = cells * fraction;
        int i = Math.min(cells - 1, (int)c);
        int k = j * stride + i;
        double s = c - i;
        double depth = bilinear(h, k, s, t);
        if (component == 2) return depth;
        // hu = -d(psi)/dy, hv = d(psi)/dx. Account for skew in physical x,y.
        double qy = cells / w * mix(psi[k + 1] - psi[k], psi[k + stride + 1] - psi[k + stride], t);
        if (component == 1) return qy / depth;
        double slope = (banks[j + 1] - banks[j] + fraction * (widths[j + 1] - widths[j])) / dy;
        double d = mix(psi[k + stride] - psi[k], psi[k + stride + 1] - psi[k + 1], s) / dy;
        return (slope * qy - d) / depth;
    }

    public double vx(double x, double y) { return sample(x, y, 0); }
    public double vy(double x, double y) { return sample(x, y, 1); }
    public double depth(double x, double y) { return sample(x, y, 2); }
}
