package ru.eljah.ushu.sim;

import java.util.Locale;
import static java.lang.Math.*;

/**
 * Standalone experiment, not linked into the game. See docs/raft-damage.md.
 * SI units. X to starboard, Y forward, positive yaw clockwise.
 */
public final class RaftDamageStudy {
    private static final double[] CREW={60,82,58,68,79,65};
    private static final double H=1./120, SPEED=2, DL=Boat.LENGTH/12, RHO=1000;
    private static final Flow POOL=new Flow(){
        public double left(double s){return -100;}
        public double right(double s){return 100;}
        public double center(double s){return 0;}
        public double width(double s){return 200;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 2;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 0;}
    };

    private static double radius(double s){
        double t=max(0,(abs(s)-1.8)/.6);
        return Boat.PONTOON_RADIUS*sqrt(1-t*t);
    }
    private static double area(double r,double h){
        return h>=r?0:r*r*acos(h/r)-h*sqrt(r*r-h*h);
    }
    private static double axisHeight(double mass){
        double lo=0,hi=Boat.PONTOON_RADIUS;
        for(int k=0;k<60;k++){
            double h=(lo+hi)*.5,displaced=0;
            for(int i=0;i<12;i++)displaced+=2*RHO*DL*area(radius((i-5.5)*DL),h);
            if(displaced>mass)lo=h;
            else hi=h;
        }
        return (lo+hi)*.5;
    }

    private static final class Load {
        double x,y,m;
    }

    // Keep the deck, riders and bags fixed. Only the two 32 kg shells move.
    private static final class Hull {
        final double[] angle,x,y;
        final double mass,cx,cy,izz,h;
        Hull(boolean loaded,double left,double right,double dxLeft,double dxRight,double dyRight){
            angle=new double[]{toRadians(left),toRadians(right)};
            x=new double[]{-Boat.PONTOON_OFFSET+dxLeft,Boat.PONTOON_OFFSET+dxRight};
            y=new double[]{0,dyRight};
            Inertia base=new Inertia();
            base.rebuild(loaded?CREW:new double[]{72,72,72,72,72,72},loaded);
            mass=base.mass;
            cx=base.cx+32*(dxLeft+dxRight)/mass;
            cy=base.cy+32*dyRight/mass;
            double shift=32*(x[0]*x[0]+x[1]*x[1]+dyRight*dyRight-2*Boat.PONTOON_OFFSET*Boat.PONTOON_OFFSET);
            izz=base.i[8]+shift+mass*(base.cx*base.cx+base.cy*base.cy-cx*cx-cy*cy);
            h=axisHeight(mass);
        }
        // Same end-centre spacing and rounded tips as HullContact.
        double breadth(){
            double half=Boat.LENGTH*.5-Boat.PONTOON_RADIUS;
            return x[1]-x[0]+half*(abs(sin(angle[0]))+abs(sin(angle[1])))+2*Boat.PONTOON_RADIUS;
        }
        Load water(double u,double v,double yawRate){
            Load f=new Load();
            for(int j=0;j<2;j++){
                double sn=sin(angle[j]),cs=cos(angle[j]);
                for(int i=0;i<12;i++){
                    double s=(i-5.5)*DL,r=radius(s);
                    if(h>=r)continue;
                    double a=x[j]+s*sn-cx,b=y[j]+s*cs-cy;
                    double du=-u-yawRate*b,dv=-v+yawRate*a;
                    double side=du*cs-dv*sn,bow=du*sn+dv*cs;
                    double lateral=RHO*(r-h)*DL*side*(.10+.55*abs(side));
                    double forward=RHO*area(r,h)*DL/Boat.LENGTH*bow*(.14+.52*abs(bow));
                    double fx=cs*lateral+sn*forward,fy=cs*forward-sn*lateral;
                    f.x+=fx;f.y+=fy;f.m+=b*fx-a*fy;
                }
            }
            return f;
        }
        Track run(double thrust,int hz){
            Track t=new Track();
            double dt=1./hz;
            for(int i=0;i<10*hz;i++){
                double c=cos(t.heading),s=sin(t.heading);
                Load f=water(t.vx*c-t.vy*s,t.vx*s+t.vy*c,t.rate);
                f.y+=thrust;
                f.m+=cx*thrust;
                if(i==0)t.initial=f;
                t.vx+=(f.x*c+f.y*s)*dt/mass;
                t.vy+=(f.y*c-f.x*s)*dt/mass;
                t.rate+=f.m*dt/izz;
                t.heading+=t.rate*dt;
                t.x+=t.vx*dt;t.y+=t.vy*dt;
            }
            return t;
        }
    }
    private static final class Track {
        double x,y,heading,rate,vx,vy=SPEED;
        Load initial;
    }
    private static void check(String name,double a,double b,double tolerance){
        if(!(abs(a-b)<=tolerance))throw new AssertionError(name+"  "+a+" vs "+b);
    }
    private static Boat loaded(double x,double y){
        Boat b=new Boat(POOL,true);
        for(int i=0;i<6;i++)b.setCrew(i,CREW[i],1,1);
        b.reset(y,x);
        return b;
    }
    private static void verify(Hull straight){
        // Compare a single level substep to the actual 6-DOF solver before pose integration.
        for(double u:new double[]{-.35,0,.35}){
            Boat b=loaded(0,0);
            b.z=straight.h-.14;b.vx=u;b.vy=SPEED;
            b.beginStep(H,null);
            Load f=straight.water(u,SPEED,0);
            check("Fx",f.x,(b.vx-u)*b.mass()/H,1e-8);
            check("Fy",f.y,(b.vy-SPEED)*b.mass()/H,1e-8);
            check("clockwise",f.m,-b.verticalMomentum()/H,1e-8);
            check("buoyancy",b.vz,0,1e-10);
        }
        double controlThrust=-new Hull(false,0,0,0,0,0).water(0,SPEED,0).y;
        Track a=new Hull(false,0,3,0,0,0).run(controlThrust,120);
        Track b=new Hull(false,-3,0,0,0,0).run(controlThrust,120);
        check("mirror sway",a.x,-b.x,1e-9);
        check("mirror yaw",a.heading,-b.heading,1e-9);
        check("mirror advance",a.y,b.y,1e-9);
        check("symmetric yaw",new Hull(false,-3,3,0,0,0).run(controlThrust,120).heading,0,1e-9);
        if(!(a.x>0&&a.heading>0))throw new AssertionError("Starboard sign");
        Hull shifted=new Hull(true,0,0,0,.06,0);
        check("shell CoM",shifted.cx-straight.cx,32*.06/622,1e-12);
        check("undeformed width",straight.breadth(),Boat.BEAM,1e-12);
        check("shift torque",shifted.run(thrust,120).initial.m,.03*thrust,1e-9);
    }

    // Level, aligned bodies. Recover all rotational energy as in HullContactTest.
    private static double energy(Boat b){
        double[] w={b.pointSpeed(0,0,0,0,1)-b.pointSpeed(0,0,1,0,1),
                    b.pointSpeed(0,0,1,1,0)-b.pointSpeed(0,0,0,1,0),-b.yawRate()};
        double e=b.mass()*(b.vx*b.vx+b.vy*b.vy+b.vz*b.vz);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)e+=w[i]*b.inertia(i,j)*w[j];
        return e*.5;
    }
    private static double impact(double speed,boolean fixed){
        // A's right float meets B's left float, 0.5 mm contact overlap.
        Boat a=loaded(0,0),b=loaded(2*Boat.PONTOON_OFFSET,Boat.LENGTH-.0005);
        a.vy=speed;
        a.beginStep(0,null);b.beginStep(0,null);
        double before=energy(a)+energy(b);
        if(!HullContact.solve(a,b,false,fixed,H))throw new AssertionError("No contact");
        double loss=before-energy(a)-energy(b);
        if(loss<0)throw new AssertionError("Energy gain");
        return loss;
    }
    private static double timber(double speed){
        Boat b=loaded(0,0);
        b.vy=speed;
        b.beginStep(0,null);
        double before=energy(b);
        b.block(Boat.PONTOON_OFFSET,.5*Boat.LENGTH,.14,0,-1,.0005,H);
        return before-energy(b);
    }

    // Retain the original study for comparison. --game follows the active calibration.
    private static double limit=2000;
    private static final class Damage {
        double left,right;
        void add(double joules,double rightFraction){
            left=min(1,left+joules*(1-rightFraction)/limit);
            right=min(1,right+joules*rightFraction/limit);
        }
        int repairSeconds(){return left+right==0?0:50+(int)ceil(90*(left+right));}
        void straightened(){left=right=0;}
        Hull hull(){return new Hull(true,-4*left,4*right,-.06*left,.06*right,0);}
        double efficiency(){return 1-.075*(left+right);}
    }
    private static double thrust;
    private static Track show(String name,Hull hull,double factor){
        Track t=hull.run(thrust*factor,120),fine=hull.run(thrust*factor,240);
        check("step x",t.x,fine.x,.005);
        check("step heading",toDegrees(t.heading),toDegrees(fine.heading),.02);
        System.out.printf("%-14s %9.4f %9.4f %10.5f %9.4f %9.4f %9.4f%n",name,t.initial.x,
                thrust*factor-t.initial.y,t.initial.m,t.x,t.y,toDegrees(t.heading));
        return t;
    }
    public static void main(String[] args){
        Locale.setDefault(Locale.ROOT);
        if(args.length==1&&"--game".equals(args[0]))limit=RaftDamage.LIMIT;
        else if(args.length!=0)throw new IllegalArgumentException("Expected --game or no arguments");
        System.out.printf("Loss per float at saturation: %.0f J%n",limit);
        Hull straight=new Hull(true,0,0,0,0,0);
        thrust=-straight.water(0,SPEED,0).y;
        verify(straight);
        System.out.printf("mass %.1f kg  Izz %.4f  h %.6f m  drive %.4f N%n",
                straight.mass,straight.izz,straight.h,thrust);
        System.out.println("case               Fx[N]   drag[N] CW_M[Nm]      x[m]      y[m]  yaw[deg]");
        show("baseline",straight,1);
        show("out 3/3",new Hull(true,-3,3,0,0,0),1);
        show("in 3/3",new Hull(true,3,-3,0,0,0),1);
        show("right 3",new Hull(true,0,3,0,0,0),1);
        show("left -3",new Hull(true,-3,0,0,0,0),1);
        show("right -3",new Hull(true,0,-3,0,0,0),1);
        show("parallel 3",new Hull(true,3,3,0,0,0),1);
        show("right dx .06",new Hull(true,0,0,0,.06,0),1);
        show("right dy .06",new Hull(true,0,0,0,0,.06),1);
        Damage damage=new Damage();
        double low=impact(1.5,false),high=impact(3,false);
        check("double speed",high,4*low,1e-4);
        for(double speed:new double[]{1.5,3,3}){
            double loss=impact(speed,false);
            damage.add(loss*.5,1);
            System.out.printf("v %.1f  loss %.3f J  assigned %.3f J  right %.3f%%  repair %d s%n",
                    speed,loss,loss*.5,100*damage.right,damage.repairSeconds());
            show("geometry only",damage.hull(),1);
            show("cumulative",damage.hull(),damage.efficiency());
        }
        System.out.printf("3 m/s  fixed raft %.3f J  timber %.3f J%n",impact(3,true),timber(3));
        check("fixed wood",timber(3),4*timber(1.5),1e-6);
        damage.straightened();
        check("repair",show("repaired",damage.hull(),damage.efficiency()).x,0,1e-9);
        damage.add(2*limit,.5);
        check("saturation",damage.left+damage.right,2,0);
        System.out.printf("maximum breadth %.4f m%n",damage.hull().breadth());
        for(int pct=1;pct<=100;pct++){
            Damage d=new Damage();
            d.add(2*limit*pct/100,.5);
            if(d.hull().breadth()>2.64){
                System.out.printf("broader than 2.64 m at %d%% on both sides%n",pct);
                break;
            }
        }
    }
}
