package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;
import static ru.eljah.ushu.RiverView.noise;

/** A flight is planned once at survey time in the river's world coordinates.
 * Sampled by elapsed time, including when the launch site itself is off screen. */
final class RavenFlight {
    static final double LENGTH=.64, SPAN=1.30;
    private static final int STEPS=80;
    private final double[] east=new double[STEPS+1],north=new double[STEPS+1],z=new double[STEPS+1];
    final double duration;
    double heading,pitch,roll;

    RavenFlight(ShoreLife.Animal bird,Flow f){
        duration=4.3+.8*noise(bird.seed+75);
        double distance=31+8*noise(bird.seed+76),height=3.4+noise(bird.seed+77);
        // Leave the perch over open water, cross the thalweg, then follow the
        // bend downstream. The coordinates use actual changes of bank heading.
        double centre=f.center(bird.s);
        double dx=bird.e-f.east(centre,bird.s),dy=bird.n-f.north(centre,bird.s);
        for(int i=0;i<=STEPS;i++){
            double t=(double)i/STEPS,s=bird.s+distance*t*(.48+.52*t);
            double turn=smooth(.17,.52,t)*(1-smooth(.52,.95,t));
            double offset=f.center(s)-bird.side*turn*.18*f.width(s);
            double drift=1-smooth(-.10,.46,t);
            drift/=1-smooth(-.10,.46,0);
            east[i]=f.east(offset,s)+dx*drift;
            north[i]=f.north(offset,s)+dy*drift;
            double rise=1-exp(-5*t);
            z[i]=bird.z+.18+rise*(height-bird.z-.18)+1.9*smooth(.64,1,t);
        }
    }
    private static double mix(double[] a,int i,double t){return a[i]+t*(a[i+1]-a[i]);}
    private double yaw(int i){return atan2(east[i+1]-east[i],north[i+1]-north[i]);}

    void sample(ShoreLife.Animal bird,double elapsed){
        double u=STEPS*min(1,max(0,elapsed/duration));
        int i=min(STEPS-1,(int)u);
        double t=u-i;
        bird.x=mix(east,i,t);bird.y=mix(north,i,t);bird.height=mix(z,i,t);
        int a=max(0,i-1),b=min(STEPS-1,i+1);
        double dx=mix(east,b,t)-mix(east,a,t),dy=mix(north,b,t)-mix(north,a,t);
        heading=atan2(dx,dy);
        pitch=atan2(mix(z,b,t)-mix(z,a,t),sqrt(dx*dx+dy*dy));
        double angle=yaw(min(STEPS-1,b+2))-yaw(max(0,a-2));
        roll=max(-.56,min(.56,2.35*atan2(sin(angle),cos(angle))));
    }
}
