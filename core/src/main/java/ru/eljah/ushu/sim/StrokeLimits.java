package ru.eljah.ushu.sim;

/** Drive envelope in hull coordinates. Both input methods use these limits. */
public final class StrokeLimits {
    private StrokeLimits() {}

    public static final double SIDE_REACH = .95, TIP_REACH = 1.75;
    public static final double CENTRE_LENGTH = 1.88;
    public static final double END_LENGTH = SIDE_REACH + TIP_REACH;
    public static final double OUTBOARD = .66;
    public static final double NORMAL_SPEED = 2.75, MAX_SPEED = 6.5;
    public static final double MAX_SECONDS = 1.40, MIN_SECONDS = .14;
    static final double INTENSITY_SPAN = .35;
    public static final double DEAD_ZONE = .035;

    /** Limit the whole wetted arc, not just its end-to-end displacement. */
    public static double maxLength(int seat) {
        return LoadPlan.seatY(seat) == 0 ? CENTRE_LENGTH : END_LENGTH;
    }

    /** Extend a long axial stroke towards the open end of the pontoon. */
    public static double centre(int seat, double length) {
        return Math.signum(LoadPlan.seatY(seat)) * Math.max(0, .5 * length - SIDE_REACH);
    }

    public static double duration(double length, double seconds) {
        return Math.min(MAX_SECONDS, Math.max(Math.max(MIN_SECONDS, length / MAX_SPEED), seconds));
    }

    /** Quiet, ordinary and loud map to the slowest legal drive for this
     * distance, the familiar cruising pace and the fastest finger swipe. */
    public static double voicePace(double length, double factor) {
        double u = Math.max(-1, Math.min(1, (factor - 1) / INTENSITY_SPAN));
        return NORMAL_SPEED + u * (u < 0 ? NORMAL_SPEED - length / MAX_SECONDS : MAX_SPEED - NORMAL_SPEED);
    }

    /** Inverse of voicePace. Very short jabs keep the requested immersion
     * even when the 140 ms minimum limits the actual blade speed. */
    public static double intensity(double length, double seconds) {
        double delta = length / seconds - NORMAL_SPEED;
        double range = delta < 0 ? NORMAL_SPEED - length / MAX_SECONDS : MAX_SPEED - NORMAL_SPEED;
        return 1 + INTENSITY_SPAN * Math.max(-1, Math.min(1, delta / range));
    }
}
