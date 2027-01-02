package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;

/** Absolute-time animation, in boat metres. All joints are sampled from the
 * same clock on a local boat, a network snapshot and a paused turntable. */
final class OverboardPose {
    private OverboardPose(){}
    static final double CONTACT=.40;
    static final double SPLASH=CrewLife.WATER_ENTRY/60.;
    static final double DURATION=CrewLife.RETURN_TIME/60.;
    static boolean previewWet(double seconds){
        return seconds>=StudyManeuver.OVERBOARD_START+SPLASH;
    }
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double pulse(double t){return 4*t*(1-t);}

    static void preview(RowPose r,Boat boat,int seat,int id,double seconds,double clock){
        double t=seconds-StudyManeuver.OVERBOARD_START;
        if(t<0){
            // Lay the shaft across the knees, then raise the outside hand.
            double pull=max(0,(seconds-CONTACT)/(StudyManeuver.OVERBOARD_START-CONTACT));
            if(seconds<CONTACT){
                r.resting=true; // Start with the idle pose sampled by Raft.maneuver.
                double lift=smooth(0,CONTACT,seconds);
                park(r,seat,lift,0);
                r.in.hand.along(r.blade,r.axis,RowPose.TOP);
                r.out.hand.along(r.blade,r.axis,RowPose.LOWER);
                r.in.bend(-r.side,0);r.out.bend(r.side,0);
                r.overboard=-1;
            }else r.recoil(seat,pull);
        }else if(t<DURATION)sample(r,boat,seat,id,t,true,clock);
    }

    // The shaft lands across the bag. It stays with the boat until the
    // paddler has both legs aboard and can reach down to take it again.
    private static void park(RowPose r,int seat,double amount,double settle){
        double s=r.side;
        RowPose.Point a=r.blade,d=r.axis;
        a.set(mix(a.x,Boat.seatX(seat)+s*(1.175-.28*settle),amount),
              mix(a.y,Boat.seatY(seat)+.30,amount),
              mix(a.z,.727-.05*settle,amount)+.18*pulse(amount));
        d.set(mix(d.x,-s,amount),mix(d.y,.025,amount),mix(d.z,.04,amount));
        d.unit();
    }

    static void sample(RowPose r,Boat boat,int seat,int id,double t,boolean snag,double clock){
        // The branch flag only lasts for the 0.6 s rebound. Both entries
        // converge before that, including when the very first frame is late.
        r.reset();
        r.resting=true;
        boolean caught=snag&&t<.55;
        if(caught)r.recoil(seat,1);
        else r.solve(seat,id,clock,boat.bladeX(seat),boat.bladeY(seat),boat.bladeZ(seat),clock,0);
        r.overboard=t;
        double fall=smooth(0,.50,t),rise=smooth(5.98,7.14,t);
        double sit=smooth(6.85,7.62,t),take=smooth(7.57,DURATION,t);
        double wet=fall*(1-sit);
        double s=r.side,f=Boat.seatY(seat),beat=5.18*t+id*.73;
        double dip=smooth(.35,.53,t)*(1-smooth(.53,.94,t));
        double bob=(.033*sin(beat)+.016*sin(2.3*t+id)-.21*dip)*(1-rise);
        double gather=smooth(5.25,6.50,t),heave=smooth(6.38,7.18,t);
        double x=s*(1.81+.046*sin(.61*beat)-.32*gather-.29*heave);
        double y=f-.30-.057*cos(.77*beat)+.235*gather;
        double upright=boat.worldZ(0,0,1)-boat.worldZ(0,0,0);
        double surface=-boat.worldZ(x,y,0)/max(.5,upright);
        double z=mix(surface-.334+bob,.695,rise);
        double turn=s*(.79+.14*sin(.48*beat)+.66*gather);
        double bend=.055+.034*cos(beat)+.81*pulse(smooth(5.86,7.48,t));
        double bank=pulse(fall);
        RowPose.Point h=r.hip,n=r.neck,head=r.head;
        // Accelerate downward late in the slip. The upper body rolls
        // outboard before the hips drop, then folds over the tube to climb.
        double dx=n.x-h.x,dy=n.y-h.y,dz=n.z-h.z;
        double hx=head.x-n.x,hy=head.y-n.y,hz=head.z-n.z;
        h.set(mix(h.x,x,wet),mix(h.y,y,wet),mix(h.z,z,fall*fall*(1-sit))+.08*pulse(sit));
        double tilt=sin(bend);
        dx=mix(dx,-.49*tilt*sin(turn),wet)+s*.25*bank;
        dy=mix(dy,.49*tilt*cos(turn),wet)-.075*bank;
        dz=mix(dz,.49*cos(bend),wet)-.25*bank;
        double length=sqrt(dx*dx+dy*dy+dz*dz);
        double k=mix(1,.49/max(.01,length),min(1,wet*4));
        n.set(h.x+dx*k,h.y+dy*k,h.z+dz*k);
        head.set(n.x+mix(hx,-.072*sin(turn),wet)+s*.105*bank,
                 n.y+mix(hy,.072*cos(turn),wet)-.045*bank,
                 n.z+mix(hz,.19+.012*sin(beat),wet)-.052*bank);
        r.twist=mix(r.twist,-turn,wet);
        r.look=mix(r.look,-turn-s*(.34+.16*cos(.66*beat)),wet);
        r.roll=mix(r.roll,s*.095*sin(beat),wet)-s*.61*bank;
        double rx=s*.203*cos(r.twist),ry=-s*.203*sin(r.twist);
        r.out.root.set(n.x+rx,n.y+ry,n.z-.11*bank);
        r.in.root.set(n.x-rx,n.y-ry,n.z+.11*bank);
        double stow=smooth(0,.42,t)*(1-take);
        park(r,seat,stow,1);
        // One hand takes the perimeter line. The free arm sculls, then
        // reaches forward to brace the other side of the body on the rail.
        double hold=smooth(.02,.48,t),brace=smooth(5.30,6.28,t);
        double reach=smooth(6.2,7.12,t),release=smooth(7.13,7.66,t);
        double grip=1.29-.125*reach;
        double lineY=f-.37+.18*reach;
        double handZ=.155+.13*rise+.135*reach;
        double stroke=.5+.5*sin(beat);
        hand(r,r.in,-s,s*(grip+.092*(1-gather)),lineY,handZ,hold,release,RowPose.TOP);
        hand(r,r.out,s,mix(x+s*(.34+.19*stroke),s*1.17,brace),
             mix(y+.22+.22*cos(beat),f+.23,brace),
             mix(surface+.054+.083*sin(beat),.327+.136*reach,brace),hold,release,RowPose.LOWER);
    }

    private static void hand(RowPose r,RowPose.Arm arm,double sign,double x,double y,double z,
                             double hold,double release,double grip){
        RowPose.Point w=arm.hand,a=arm.root;
        x=mix(mix(w.x,x,hold),r.blade.x+grip*r.axis.x,release);
        y=mix(mix(w.y,y,hold),r.blade.y+grip*r.axis.y,release);
        z=mix(mix(w.z,z,hold),r.blade.z+grip*r.axis.z,release);
        // Swing the outside hand forward of the shoulder. Crossing the
        // elbow pole here would flip the forearm during the recovery stroke.
        double active=hold*(1-release);
        if(arm==r.out)y+=max(0,a.y+.20-y)*min(1,6*active);
        double dx=x-a.x,dy=y-a.y,dz=z-a.z;
        double d=sqrt(dx*dx+dy*dy+dz*dz);
        double k=min(1,(RowPose.UPPER_ARM+RowPose.FOREARM-.005)/max(.001,d));
        w.set(a.x+k*dx,a.y+k*dy,a.z+k*dz);
        arm.bend(sign,0,r.twist*active,(arm==r.out?.15:.52)*active);
    }
}
