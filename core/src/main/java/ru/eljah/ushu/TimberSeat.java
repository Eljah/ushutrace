package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;

import static java.lang.Math.*;

/** Quasi-static vertical equilibrium of a straight tapered log. All heights
 * are relative to the local water surface. The horizontal pose comes from
 * either the anchored fall or the transport model. Runs at layout time. */
final class TimberSeat {
    private TimberSeat(){}

    /** Fraction of a circular section below the waterline. */
    static double submerged(double zOverR){
        if(zOverR>=1)return 0;
        if(zOverR<=-1)return 1;
        return (acos(zOverR)-zOverR*sqrt(1-zOverR*zOverR))/PI;
    }

    /** Depth in metres of the lowest point of a freely floating section. */
    static double draft(double radius,double density){
        if(density>=1)return 2*radius;
        if(density<=0)return 0;
        double lo=-1,hi=1;
        for(int step=0;step<16;step++){
            double q=(lo+hi)*.5;
            if(submerged(q)>density)lo=q;else hi=q;
        }
        return radius*(1-.5*(lo+hi));
    }

    static double depth(Flow f,double x,double y,double station){
        double s=f.station(x,y,station),d=f.offset(x,y,s);
        // The bank end of a falling tree may be partly buried in the
        // broken bank. Its wet side rests on the sand, including dry bars.
        if(d<f.left(s)||d>f.right(s))return 0;
        return -PointBar.bed(f,d,s);
    }

    // The butt is pinned to the bank. Rotate about it until the buoyancy
    // moment balances the weight moment or the trunk first touches bottom.
    static double pinned(Flow f,FallenTree t,double station,double density){
        int n=max(12,(int)ceil(t.length/.045));
        double floor=-Double.MAX_VALUE;
        for(int j=1;j<=n;j++){
            double u=(double)j/n;
            double s=t.rootStation+(station-t.rootStation)*u;
            double bed=t.rad(u)-depth(f,t.x(u),t.y(u),s);
            floor=max(floor,t.rootZ+(bed-t.rootZ)/u);
        }
        if(density>=1)return floor;
        double lo=floor,hi=max(lo,t.rad(1));
        for(int step=0;step<14;step++){
            double z=.5*(lo+hi),moment=0;
            // Midpoint quadrature. pi, gravity, water density and the
            // section spacing cancel in the equation of moments.
            for(int j=0;j<16;j++){
                double u=(j+.5)/16,r=t.rad(u);
                double wet=submerged((t.rootZ+(z-t.rootZ)*u)/r);
                moment+=(wet-density)*r*r*u;
            }
            if(moment>0)lo=z;else hi=z;
        }
        return hi;
    }

    // A free beam of uniform density floats with the same submerged
    // fraction at every slice. If it grounds, solve for heave and pitch
    // with reaction at the foremost limiting bed contact.
    static double[] drift(Flow f,FallenTree t,double s,double density){
        int n=max(8,(int)ceil(t.length/.045));
        double end=f.station(t.tipX,t.tipY,s);
        double[] bed=new double[n+1];
        for(int j=0;j<=n;j++){
            double u=(double)j/n;
            double station=f.station(t.x(u),t.y(u),t.rootStation+(end-t.rootStation)*u);
            bed[j]=t.rad(u)+PointBar.bed(f,f.offset(t.x(u),t.y(u),station),station);
        }
        double height=1-draft(1,density);
        double a=height*t.radius,b=height*t.rad(1);
        boolean free=density<1;
        for(int j=0;j<=n;j++)if(a+(b-a)*j/n<bed[j])free=false;
        if(free)return new double[]{a,b};

        double lo=-t.length,hi=t.length;
        for(int step=0;step<17;step++){
            double dz=.5*(lo+hi),z=-Double.MAX_VALUE,pivot=0;
            for(int j=0;j<=n;j++){
                double u=(double)j/n,q=bed[j]-dz*u;
                if(q>z){z=q;pivot=u;}
            }
            // If the bed would push the log downwards, lift it free.
            double bottom=z,top=max(bottom,t.radius+max(0,-dz));
            double moment=0;
            for(int k=0;k<13;k++){
                double load=0;
                moment=0;
                for(int j=0;j<16;j++){
                    double u=(j+.5)/16,r=t.rad(u);
                    double lift=(submerged((z+dz*u)/r)-density)*r*r;
                    load+=lift;
                    moment+=lift*(u-pivot);
                }
                if(k==0&&load<=0||k==12)break;
                if(load>0)bottom=z;else top=z;
                z=(bottom+top)*.5;
            }
            a=z;b=z+dz;
            if(moment>0)lo=dz;else hi=dz;
        }
        return new double[]{a,b};
    }

    // An inclined snag starts at the exposed end. Find the first bottom
    // support along that same line; there is no hinge at the waterline.
    static double snag(Flow f,double s,double x,double y,double ux,double uy,
                       double run,double radius,double z,double tangent){
        double lo=0;
        for(double hi=.08;hi<=run+.08;hi+=.08){
            hi=min(run,hi);
            if(z-hi*tangent+depth(f,x+hi*ux,y+hi*uy,s)<=radius){
                for(int i=0;i<13;i++){
                    double u=.5*(lo+hi);
                    if(z-u*tangent+depth(f,x+u*ux,y+u*uy,s)>radius)lo=u;
                    else hi=u;
                }
                return lo;
            }
            if(hi==run)break;
            lo=hi;
        }
        return 0;
    }
}
