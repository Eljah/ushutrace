package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** Upstream Ilet at OSM node 662561289. Local metres, east/north, with widths
 * from the inlet section in hydro. The race continues downstream only. */
public final class IletInlet {
    public final double east,north;
    IletInlet(GeoRiver f){
        double s=GeoRiver.MOUTH-f.origin();
        east=f.east(0,s);north=f.north(0,s);
    }
    public double axis(double y){
        if(y<0)return east-.50*y;
        if(y<34.66)return east+.391*y/34.66;
        if(y<157.21)return east+.391-4.735*(y-34.66)/122.55;
        return east-4.344-79.52*(y-157.21)/263.58;
    }
    public double halfWidth(double y){
        if(y<0)return 19.70+.45*y;
        if(y<34.66)return 19.70+3.56*y/34.66;
        if(y<157.21)return 23.26+2*(y-34.66)/122.55;
        return 25.26-6.715*(y-157.21)/263.58;
    }
    public double inset(double e,double n){
        double y=n-north;
        return y< -22||y>240?-1:halfWidth(y)-abs(e-axis(y));
    }
    public static double depth(double inset){return min(1.95,max(0,inset)*.36);}
    // Effective area integrates depth * min(1, depth / 1.35) across
    // the 39.4 m inlet. The other 15.5 m³/s come from the Yushut.
    private static final double AREA=2*(1.35*1.35/3+(.5*1.95*1.95-.5*1.35*1.35)
            +1.95*(.36*19.70-1.95))/.36;
    public static double speed(double depth){return (62-15.5)/AREA*min(1,max(0,depth)/1.35);}
}
