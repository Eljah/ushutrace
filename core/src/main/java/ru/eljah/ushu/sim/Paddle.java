package ru.eljah.ushu.sim;

/** Blade-centre coordinates and motion in boat axes. All storage is reused. */
final class Paddle {
    private static final int N = 32;
    private static final double RETURN = .26;
    private static final double[] OUT = {.58, .69, .70, .63};
    private static final double[] PUSH = {.82, .48, -.39, -.85};
    private static final double[] BACK = {-.85, -.39, .48, .82};
    private final double[] xs = new double[N + 1], ys = new double[N + 1];
    private final double side, seatX, seatY;
    private double time, duration, approach;
    double x, y, z, dx, dy;
    boolean busy;

    Paddle(int seat) {
        side = (seat & 1) == 0 ? -1 : 1;
        seatX = Boat.seatX(seat);
        seatY = Boat.seatY(seat);
        rest();
    }

    void rest() {
        busy = false;
        x = seatX + side * .58;
        y = seatY + .82;
        z = .17;
        dx = dy = 0;
    }

    boolean start(boolean reverse) {
        return start(OUT, reverse ? BACK : PUSH, 4, .61);
    }

    private double horizontal(double v) {
        return seatX + side * Math.max(.35, Math.min(1.05, v));
    }

    private double forward(double v) {
        return seatY + Math.max(-.95, Math.min(.95, v));
    }

    boolean start(double[] outward, double[] along, int count, double seconds) {
        if (busy || count < 2 || outward.length < count || along.length < count || !(seconds > 0)) return false;
        // Equal arc-length samples preserve the path even for uneven touch event rates.
        double length = 0;
        for (int i = 1; i < count; i++) {
            double a = horizontal(outward[i]) - horizontal(outward[i - 1]);
            double b = forward(along[i]) - forward(along[i - 1]);
            length += Math.sqrt(a * a + b * b);
        }
        if (!(length > .035)) return false;
        double travelled = 0;
        int next = 0;
        for (int i = 1; i < count; i++) {
            double x0 = horizontal(outward[i - 1]), y0 = forward(along[i - 1]);
            double a = horizontal(outward[i]) - x0, b = forward(along[i]) - y0;
            double segment = Math.sqrt(a * a + b * b);
            if (segment == 0) continue;
            while (next < N && next * length / N <= travelled + segment) {
                double s = (next * length / N - travelled) / segment;
                xs[next] = x0 + s * a;
                ys[next] = y0 + s * b;
                next++;
            }
            travelled += segment;
        }
        xs[N] = horizontal(outward[count - 1]);
        ys[N] = forward(along[count - 1]);
        duration = Math.max(.27, Math.min(1.4, seconds));
        busy = true;
        // Reverse strokes and off-centre catches begin with an airborne reach.
        // Keep gesture duration for the immersed phase only.
        double a = xs[0] - x, b = ys[0] - y;
        double reach = Math.sqrt(a*a + b*b);
        approach = reach > .04 ? Math.min(.11, .025 + reach*.05) : 0;
        time = -approach;
        move(0);
        return true;
    }

    void move(double dt) {
        if (!busy) return;
        time += dt;
        if (time < 0) {
            double t = 1 + time / approach;
            double s = t*t*(3-2*t);
            x = seatX + side*.58 + s * (xs[0]-seatX-side*.58);
            y = seatY + .82 + s * (ys[0]-seatY-.82);
            z = .17 - .11*s + .75*t*(1-t);
            dx = dy = 0;
        } else if (time < duration) {
            double t = time / duration;
            int i = Math.min(N - 1, (int)(t * N));
            double a = xs[i + 1] - xs[i], b = ys[i + 1] - ys[i];
            x = xs[i] + (t * N - i) * a;
            y = ys[i] + (t * N - i) * b;
            z = .06 - .21 * Math.min(1, 8 * Math.min(t, 1 - t));
            if (approach == 0) z += .11 * Math.max(0, 1 - 32*t);
            dx = a * N / duration;
            dy = b * N / duration;
        } else if (time < duration + RETURN) {
            double t = (time - duration) / RETURN;
            double s = t * t * (3 - 2 * t);
            x = xs[N] + s * (seatX + side * .58 - xs[N]);
            y = ys[N] + s * (seatY + .82 - ys[N]);
            z = .06 + .11 * s + .76 * t * (1 - t);
            dx = dy = 0;
        } else {
            rest();
        }
    }
}
