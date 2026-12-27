package ru.eljah.ushu.sim;

/** Along-track coordinate s, chart lateral coordinate x, physical east/north in metres. */
public interface Flow {
    double left(double s);
    double right(double s);
    double center(double s);
    double width(double s);
    /** Lateral coordinate of a water strip, counted from the left bank (0..16). */
    default double stripCenter(int band,double s){return left(s)+(band+.5)*width(s)/17;}
    double distance(double s);
    double depth(double east,double north);
    double vx(double east,double north);
    double vy(double east,double north);
    default double station(double east,double north,double reference){return north;}
    default double offset(double east,double north,double station){return east;}
    default double east(double x,double s){return x;}
    default double north(double x,double s){return s;}
    default double direction(double s){return Math.atan((center(s+1)-center(s-1))*.5);}
    default double relief(int side,double s){return 0;}
    default double speed(double x,double s){return vy(x,s);}
    default double drift(double x,double s){return vx(x,s);}
    default double waterDepth(double x,double s){return depth(x,s);}
    default double origin(){return 0;}
    default void locate(double s){}
}
