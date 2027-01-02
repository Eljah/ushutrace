package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.FootPush;
import static java.lang.Math.*;

/** A seated leg, solved in boat metres without any camera or stroke state. */
final class LegPose {
    static final double THIGH=FootPush.THIGH, SHIN=FootPush.SHIN;
    final RowPose.Point hip=new RowPose.Point(), knee=new RowPose.Point(), ankle=new RowPose.Point();
    static final double TOE=FootPush.TOE, SOLE=FootPush.SOLE;
    double toeYaw,turn;
    double toeX(){return ankle.x+TOE*sin(toeYaw);}
    double toeY(){return ankle.y+TOE*cos(toeYaw);}

    // Slow departure, brief hold, slower return. Both seams have zero velocity.
    private static double shift(double t,double duration){
        double x=t/duration;
        if(x<=0 || x>=1)return 0;
        x=min(1,min(x/.39,(1-x)/.46));
        return x*x*(3-2*x);
    }

    void solve(int seat,int sign,double seconds){
        solve(seat,sign,seconds,null);
    }
    void solve(int seat,int sign,double seconds,RowPose rider){
        turn=0;
        double a=Boat.seatX(seat),f=Boat.seatY(seat);
        boolean outside=sign*a>0;
        // The two feet take turns. Long rests are perfectly still, including at
        // the loop boundary. Seeking the same instant always restores the pose.
        boolean braced=rider!=null&&rider.resting&&!rider.task.active()&&!rider.reclining();
        double t=seconds%37;
        double reach=outside ? shift(t-3.9,2.05)+.58*shift(t-21.7,1.58)
                             : shift(t-11.9,1.62)+.68*shift(t-31.6,1.83);
        if(braced){
            // Return the foot to its current idle position as the shaft
            // comes back into the hands, regardless of the idle clock.
            double brace=1-BankProfile.smooth(7.25,OverboardPose.DURATION,rider.overboard);
            reach+=((outside?1:0)-reach)*brace;
        }
        double dressing=0;
        if(rider!=null&&rider.task.active()){
            TaskPose task=rider.task;
            // Blend out the idle leg stretch as the paddle comes to rest.
            reach*=1-BankProfile.smooth(0,.1,min(task.phase,1-task.phase));
            dressing=task.feet();
            reach+=.35*dressing;
        }
        // As the shoulders sink back, let the outboard foot stretch forward.
        if(rider!=null&&rider.reclined>0)reach+=((outside?1:0)-reach)*rider.reclined;
        double lift=4*reach*(1-reach);
        // The inboard boot braces high on the tube beside the cargo rail. The
        // other hangs outside the tube and has room to stretch farther forward.
        double hx=.096,kx=outside?.222:.183,ax=outside?.358+.018*reach:.205;
        double ay=outside?.17+.243*reach:.387-.101*reach;
        double az=outside?.344+.033*lift:.516+.024*lift;
        az+=.085*dressing;
        hip.set(a+sign*hx,f,FootPush.HIP);
        ankle.set(a+sign*ax,f+ay,az);
        // A caught rider slips along the saddle. The dangling leg follows
        // almost freely, while the inside boot pushes against the tube.
        if(rider!=null&&rider.resting){
            double dx=sign*(rider.hip.x-a),dy=rider.hip.y-f;
            double slip=outside?.86:.26;
            hx+=dx;kx+=dx*(1+slip)*.5;ax+=dx*slip;
            hip.set(a+sign*hx,rider.hip.y,rider.hip.z+.021);
            ankle.set(a+sign*ax,f+ay+dy*slip,az);
            ay=ankle.y-hip.y;
        }
        toeYaw=sign*(outside?.19-.13*reach:.038+.032*reach);

        if(rider!=null&&rider.overboard>=0){
            recover(rider,sign,outside);
            return;
        }
        // The knee stays in its own sagittal plane. Intersect the two circles
        // left by the fixed hip and ankle distances in that plane, knee up.
        double thigh2=THIGH*THIGH-(kx-hx)*(kx-hx);
        double shin2=SHIN*SHIN-(ax-kx)*(ax-kx);
        double dz=az-hip.z,d2=ay*ay+dz*dz;
        double along=(d2+thigh2-shin2)/(2*d2);
        double across=sqrt(max(0,thigh2/d2-along*along));
        knee.set(a+sign*kx,hip.y+ay*along-dz*across,hip.z+dz*along+ay*across);
    }

    // Let the outer foot slip off first. On the way back the inside
    // knee hooks over the tube before the other foot leaves the water.
    private void recover(RowPose r,int sign,boolean outside){
        double t=r.overboard;
        double slip=BankProfile.smooth(outside?.03:.13,.50,t);
        double hook=outside?0:BankProfile.smooth(6.25,7.05,t);
        double climb=BankProfile.smooth(outside?6.85:6.45,outside?7.59:7.25,t);
        double free=slip*(1-climb);
        turn=r.twist*.8*free;
        double sn=sin(turn),cs=cos(turn);
        hip.set(r.hip.x+sign*.096*cs,r.hip.y-sign*.096*sn,r.hip.z+.021);
        double kick=sin(6.9*t+sign*1.57);
        double along=-.07+.13*kick;
        double dx=(ankle.x-hip.x)*(1-free)+free*(along*sn+sign*.075*cs)-r.side*.135*hook*(1-climb);
        double dy=(ankle.y-hip.y)*(1-free)+free*(along*cs-sign*.075*sn);
        double dz=(ankle.z-hip.z)*(1-free)-free*(.536+.041*kick)+.37*hook*(1-climb);
        double d=max(.001,sqrt(dx*dx+dy*dy+dz*dz));
        dx/=d;dy/=d;dz/=d;
        d=max(.115,min(THIGH+SHIN-.004,d));
        ankle.set(hip.x+dx*d,hip.y+dy*d,hip.z+dz*d);
        toeYaw+=turn;
        double x=sn+.14*sign*cs,y=cs-.14*sign*sn,z=.82;
        double dot=dx*x+dy*y+dz*z;
        x-=dx*dot;y-=dy*dot;z-=dz*dot;
        double m=(d*d+THIGH*THIGH-SHIN*SHIN)/(2*d);
        double k=sqrt(max(0,THIGH*THIGH-m*m)/max(1e-9,x*x+y*y+z*z));
        knee.set(hip.x+dx*m+x*k,hip.y+dy*m+y*k,hip.z+dz*m+z*k);
    }

    /** Lift both feet clear of the tube, swing with the pelvis, then hold
     * their combined sole midpoint on a fixed point of bark as the raft moves. */
    void push(Boat b,RowPose pose,int seat,int sign){
        FootPush p=b.push(seat);
        if(!p.active())return;
        double t=p.feet(),angle=p.bearing();
        turn=p.turn()*angle;
        double cs=cos(turn),sn=sin(turn);
        double idleX=ankle.x-hip.x,idleY=ankle.y-hip.y;
        double bendX=knee.x-hip.x,bendY=knee.y-hip.y,bendZ=knee.z-hip.z;
        hip.set(pose.hip.x+sign*.096*cs,pose.hip.y-sign*.096*sn,pose.hip.z+.021);
        double ax=hip.x+idleX*cs+idleY*sn,ay=hip.y-idleX*sn+idleY*cs;
        double ankleX=p.targetX(b)-p.soleOffset()*sin(angle)+sign*.096*cos(angle);
        double ankleY=p.targetY(b)-p.soleOffset()*cos(angle)-sign*.096*sin(angle);
        double dx=ax+t*(ankleX-ax)-hip.x,dy=ay+t*(ankleY-ay)-hip.y;
        double dz=ankle.z+t*(p.targetZ(b)+SOLE-ankle.z)+.72*t*(1-t)-hip.z;
        double d=max(.0001,sqrt(dx*dx+dy*dy+dz*dz));
        dx/=d;dy/=d;dz/=d;
        d=max(.11,min(THIGH+SHIN-.002,d));
        ankle.set(hip.x+dx*d,hip.y+dy*d,hip.z+dz*d);
        toeYaw=turn+toeYaw*(1-t);

        // Two-link IK with an upward knee pole. Blend from the original
        // knee so that an idle leg adjustment never pops at the transition.
        double x=(bendX*cs+bendY*sn)*(1-t)+t*(.15*sn+.046*sign*cs);
        double y=(bendY*cs-bendX*sn)*(1-t)+t*(.15*cs-.046*sign*sn);
        double z=bendZ*(1-t)+.39*t;
        double proj=x*dx+y*dy+z*dz;
        x-=proj*dx;y-=proj*dy;z-=proj*dz;
        double m=(d*d+THIGH*THIGH-SHIN*SHIN)/(2*d);
        double scale=sqrt(max(0,THIGH*THIGH-m*m)/max(1e-12,x*x+y*y+z*z));
        knee.set(hip.x+dx*m+x*scale,hip.y+dy*m+y*scale,hip.z+dz*m+z*scale);
    }
}
