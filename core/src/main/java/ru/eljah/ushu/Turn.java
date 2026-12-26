package ru.eljah.ushu;

/** Clockwise azimuth of the boat relative to the camera. */
final class Turn {
    static final int COUNT=96;
    static double angle(double yaw){
        double t=yaw*(COUNT/(2*Math.PI));
        double r=t-COUNT*Math.floor(t/COUNT);
        return r>=COUNT?0:r;
    }
    static int frame(int i){
        int a=i%(COUNT/2);
        return Math.min(a,COUNT/2-a);
    }
    static int mirror(int i){return i%(COUNT/2)>COUNT/4?-1:1;}
    static double cos(int i){return Math.cos(i*(2*Math.PI/COUNT));}
    static double sin(int i){return Math.sin(i*(2*Math.PI/COUNT));}
}
