package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static ru.eljah.ushu.RiverView.noise;

/** An illustrated bank section at one metre of OSM chainage. No physics or collision bodies. */
final class BankProfile {
    final int side,seed,station;
    final double meadow,flood;
    final GeoRiver geo;
    final double east,north,de,dn;
    final double steep,marsh,ledge,rise,slope,wood,light,bar,toe;
    final double[] dist,height;

    BankProfile(Flow river,int s,int side){
        this.side=side;station=s;
        double d=river.origin()+s;
        geo=river instanceof GeoRiver?(GeoRiver)river:null;
        meadow=geo==null?0:Meadows.cover(d,side);
        flood=geo==null?0:geo.floodplain(side,s);
        seed=(int)d*7919+side*51427;
        double x=side<0?river.left(s):river.right(s),angle=river.direction(s);
        east=river.east(x,s); north=river.north(x,s);
        de=side*cos(angle); dn=-side*sin(angle);
        double hill=river.relief(side,s);
        // Positive turn = right bend = cut bank on the left. Avoid discontinuities near south.
        double outer=clampSigned(-side*sin(river.direction(s+10)-river.direction(s-10))*2.1);
        double patch=patch(d,23,side*765);
        bar=PointBar.cover(river,s,side);
        toe=PointBar.exposed(river,s,side)>0?PointBar.bed(river,x,s):0;
        steep=(1-bar)*smooth(.02,.96,.16+.114*hill+.53*outer+.18*(patch-.5));
        marsh=(1-bar)*(1-steep)*smooth(.01,.84,patch(d,14,side*11)-.06*hill+.26*outer+.084);
        double beach=(.54+.91*patch+.75*max(0,-outer)+.36*patch(d,3,54*side))*(1-.84*marsh);
        ledge=.09+beach*(1-steep)+.41*steep+.12*noise(seed+408)+bar*min(6.2,.34*river.width(s));
        rise=max(toe+.05,.065+.046*ledge+steep*(.79+.96*patch(d,11,side*612)+.13*noise(seed+411)));
        slope=max(.015,min(.29,hill/42+.038+.044*steep));
        wood=smooth(0,1,.11+.42*steep+.55*patch(d,35,side*241)+.20*patch-.28*marsh);
        light=patch(d,4.2,side*19)*.42+patch*.39+.19*noise(seed+31);
        dist=new double[]{0,.145*ledge,.29*ledge,.82*ledge,ledge,ledge+.09,ledge+.42,ledge+1.2,ledge+4,ledge+11,ledge+21};
        height=new double[dist.length];
        for(int i=0;i<dist.length;i++) height[i]=elevation(dist[i]);
    }
    double elevation(double distance){
        return distance>=ledge?rise+(distance-ledge)*slope:toe+(rise-toe)*distance/ledge;
    }
    static double smooth(double l,double h,double x){
        double a=max(0,min(1,(x-l)/(h-l)));return a*a*(3-2*a);
    }
    private static double patch(double s,double size,int seed){
        double t=s/size;int k=(int)floor(t);
        double a=noise(seed+k);
        return a+smooth(0,1,t-k)*(noise(seed+k+1)-a);
    }
    private static double clampSigned(double x){return max(-1,min(1,x));}
}
