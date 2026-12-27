package ru.eljah.ushu.hydro;

/**
 * Initial cross-section only. Amplitudes bracket uncertainty in the sand bed
 * and are not calibrated survey values. The control retains the original
 * side-specific bank relief, so symmetry refers to the curvature correction.
 */
enum BendSeed {
    SYMMETRIC(0), MODERATE(1), STRONG(2);

    private final double amplitude;

    BendSeed(double amplitude) {
        this.amplitude = amplitude;
    }

    /**
     * t increases rightward from -1 to +1. A positive turn = tanh(B*kLag)
     * deepens the left (outside) margin. Depth is the preliminary centre
     * depth in metres. The caller normalises conveyance after applying tilt.
     */
    double shape(double t, double high, double turn, double width, double depth, double slope) {
        double t2 = t*t;
        double base = 1 - (.80 - .25*high)*t2;
        if (this == SYMMETRIC || turn == 0 || t == 0) return base;

        // Approximate hydraulic radius, using the provisional depth as a
        // rectangular proxy. Smooth mobility weight from the ratio of
        // tractive stress to the critical stress for the model's sand D50.
        double radius = width*depth/(width + 2*depth);
        double stress = 1000*9.81*radius*slope;
        double mobility = Math.sqrt(stress/(stress + SandBank.THRESHOLD));

        // Bound the additional centre slope |depth*tilt/width| before
        // renormalisation by the spiral/gravity ratio in Morph.transport.
        double limit = (.40/1.35)*width/depth;
        double tilt = limit*Math.tanh(amplitude*mobility*turn/limit);
        return base*Math.exp(-.5*t*tilt);
    }
}
