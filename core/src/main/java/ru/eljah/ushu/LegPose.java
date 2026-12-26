package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** A seated leg, solved in boat metres without any camera or stroke state. */
final class LegPose {
    static final double THIGH=.335, SHIN=.295;
    final RowPose.Point hip=new RowPose.Point(), knee=new RowPose.Point(), ankle=new RowPose.Point();
    double toeYaw;

    // Slow departure, brief hold, slower return. Both seams have zero velocity.
    private static double shift(double t,double duration){
        double x=t/duration;
        if(x<=0 || x>=1)return 0;
        x=min(1,min(x/.39,(1-x)/.46));
        return x*x*(3-2*x);
    }

    void solve(int seat,int sign,double seconds){
        double a=Boat.seatX(seat),f=Boat.seatY(seat);
        boolean outside=sign*a>0;
        // The two feet take turns. Long rests are perfectly still, including at
        // the loop boundary. Seeking the same instant always restores the pose.
        double t=seconds%37;
        double reach=outside ? shift(t-3.9,2.05)+.58*shift(t-21.7,1.58)
                             : shift(t-11.9,1.62)+.68*shift(t-31.6,1.83);
        double lift=4*reach*(1-reach);
        // The inboard boot braces high on the tube beside the cargo rail. The
        // other hangs outside the tube and has room to stretch farther forward.
        double hx=.096,kx=outside?.222:.183,ax=outside?.358+.018*reach:.205;
        double ay=outside?.17+.243*reach:.387-.101*reach;
        double az=outside?.344+.033*lift:.516+.024*lift;
        hip.set(a+sign*hx,f,.566);
        ankle.set(a+sign*ax,f+ay,az);
        toeYaw=sign*(outside?.19-.13*reach:.038+.032*reach);

        // The knee stays in its own sagittal plane. Intersect the two circles
        // left by the fixed hip and ankle distances in that plane, knee up.
        double thigh2=THIGH*THIGH-(kx-hx)*(kx-hx);
        double shin2=SHIN*SHIN-(ax-kx)*(ax-kx);
        double dz=az-hip.z,d2=ay*ay+dz*dz;
        double along=(d2+thigh2-shin2)/(2*d2);
        double across=sqrt(max(0,thigh2/d2-along*along));
        knee.set(a+sign*kx,f+ay*along-dz*across,hip.z+dz*along+ay*across);
    }
}
