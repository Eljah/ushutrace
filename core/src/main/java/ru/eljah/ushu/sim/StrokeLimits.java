package ru.eljah.ushu.sim;

/** Shared drive envelope, measured in metres and seconds in the hull frame. */
public final class StrokeLimits {
    private StrokeLimits() {}

    public static final double FULL_LENGTH = 1.88;
    public static final double NORMAL_SPEED = 2.75;
    public static final double MAX_SPEED = 6.5;
    public static final double MAX_SECONDS = 1.4;
    public static final double MIN_SECONDS = .14;

    public static double duration(double length, double seconds) {
        return Math.min(MAX_SECONDS, Math.max(Math.max(MIN_SECONDS, length / MAX_SPEED), seconds));
    }

    public static double intensity(double speed) {
        return Math.max(.65, Math.min(1.35, speed / NORMAL_SPEED));
    }
}
