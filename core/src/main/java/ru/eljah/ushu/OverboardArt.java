package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;

/** Small depth-tested effects for the same articulated swimmer at every zoom.
 * Times are relative to leaving the saddle, so pausing also freezes droplets. */
final class OverboardArt {
    private static final int FOAM=0xe2fffb,SHADOW=0x68b2ba;
    private final Raft raft;
    private final DepthInk ink;
    OverboardArt(Raft raft,DepthInk ink){this.raft=raft;this.ink=ink;}

    private double level(double x,double y){
        Boat b=raft.boat();
        return -b.worldZ(x,y,0)/max(.5,b.worldZ(0,0,1)-b.worldZ(0,0,0));
    }
    private void drop(double a,double f,double z,double r,int c){
        double u=raft.scale(a,f,z)*r;
        ink.oval(raft.x(a,f,z),raft.y(a,f,z),raft.depth(a,f,z)-.015,u,u*1.46,c);
    }
    private void ripple(double a,double f,double life,double radius,int seed){
        if(life<0||life>=1)return;
        double r=.08+radius*life;
        for(int j=0;j<12;j++){
            if(RiverView.noise(seed+17*j)<.11+.40*life)continue;
            double u=j*.524+seed*.71;
            double x=a+r*cos(u),y=f+r*sin(u),v=a+r*cos(u+.34),w=f+r*sin(u+.34);
            double z=level(x,y)+.022,h=level(v,w)+.022;
            double size=raft.scale(x,y,z)*(.004+.011*(1-life));
            ink.line(raft.x(x,y,z),raft.y(x,y,z),raft.depth(x,y,z)-.016,
                     raft.x(v,w,h),raft.y(v,w,h),raft.depth(v,w,h)-.016,
                     size,(j&3)==0?SHADOW:FOAM);
        }
    }

    void draw(RowPose r,int seat,boolean far){
        double t=r.overboard,s=r.side,f=Boat.seatY(seat);
        if(t<.18||t>=7.45)return;
        RowPose.Point hand=r.in.hand;
        if(t<7.30){
            double pull=smooth(.18,.46,t)*(1-smooth(7.05,7.30,t));
            double x=s*1.185,y=f-.06,z=.294;
            double a=x+pull*(hand.x-x),b=y+pull*(hand.y-y),c=z+pull*(hand.z-z);
            double u=(x+a)*.5,v=(y+b)*.5,w=(z+c)*.5-.056*pull;
            raft.bar(x,y,z,u,v,w,.023,0xffbc40,.026);
            raft.bar(u,v,w,a,b,c,.023,0xffdf82,.026);
        }
        double age=t-OverboardPose.SPLASH;
        double a=s*1.82,b=f-.30;
        // A short outward fan, then reflected waves. The distant pass
        // only needs a few brilliant drops to mark the impact.
        if(age>=0&&age<.9)for(int i=0;i<(far?7:32);i++){
            double d=age-.13*RiverView.noise(13*i+4);
            if(d<0)continue;
            double h=d*(1.37+2.02*RiverView.noise(13*i+1)-4.905*d);
            if(h<=0)continue;
            double angle=i*2.4,range=.17+(.37+.59*RiverView.noise(13*i+2))*d;
            double x=a+range*cos(angle),y=b+range*sin(angle);
            drop(x,y,level(x,y)+h,.011+.021*RiverView.noise(13*i+3),i%4==0?SHADOW:FOAM);
        }
        if(far||age<0)return;
        ripple(a,b,age/1.28,.84,8);
        ripple(a,b,(age-.12)/1.05,.59,3);
        if(t<6.65){
            double cycle=age*1.15;
            ripple(r.hip.x,r.hip.y,cycle%1,.41,2);
            ripple(r.hip.x,r.hip.y,(cycle+.5)%1,.38,9);
            RowPose.Point palm=r.out.hand;
            if(palm.z-level(palm.x,palm.y)<.13)
                ripple(palm.x,palm.y,(cycle+.2)%1,.19,1);
        }
        ripple(s*1.41,f-.10,(t-6.24)/1.21,.56,5);
    }
}
