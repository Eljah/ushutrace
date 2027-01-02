package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;
import static ru.eljah.ushu.OverboardPose.CONTACT;
import static ru.eljah.ushu.StudyManeuver.OVERBOARD_START;

/** One trailing willow shoot in the turntable's boat-fixed frame. */
final class StudyBough {
    private static final double SPEED=1.2;
    private static final float[] quad=new float[20];
    private static final short[] faces={0,1,2,2,3,0};
    // The slider can jump straight to rebound. Sample the release pose
    // independently of whatever frame the viewer happened to see last.
    private static final RowPose released=new RowPose();
    static {released.recoil(1,1);}

    static void draw(Raft raft,DepthInk ink,int seat,RowPose pose,double seconds){
        if(seconds<=0||seconds>=2.1)return;
        double alpha=smooth(0,.16,seconds)*(1-smooth(1.52,2.1,seconds));
        double x=Boat.seatX(seat),y=Boat.seatY(seat),s=signum(x);
        double f=y+Brush.forward(0)-SPEED*(seconds-CONTACT);
        double dx=.095*s,dy=0,z=Brush.height(0);
        if(seconds>=CONTACT&&seconds<=OVERBOARD_START){
            double catchUp=smooth(CONTACT,CONTACT+.08,seconds);
            dx+=(pose.head.x-x)*catchUp;
            dy=(pose.head.y-f)*catchUp;
            z+=(pose.head.z+.216-z)*catchUp;
        }else if(seconds>OVERBOARD_START){
            double swing=BrushArt.spring(max(0,1-(seconds-OVERBOARD_START)/.60));
            dx+=s*(released.head.x-Boat.seatX(1))*swing;
            dy=(released.head.y-Boat.seatY(1)-Brush.forward(0)+SPEED*(OVERBOARD_START-CONTACT))*swing;
            z+=(released.head.z+.216-z)*swing;
        }
        // The stiff part advances aft. Only the innermost tip snags the hat.
        double ax=x+s*1.23,az=2.13;
        for(int j=2;j>=0;j--){
            double bx=x+s*(.24+.31*j),bz=1.97+.08*j;
            strip(raft,ink,ax,f,az,bx,f,bz,.014+.009*j,0x674b2d,alpha,false);
            ax=bx;az=bz;
            double tx=j==0?x+dx:bx+s*(.09+.038*sin(seconds*4+j));
            double ty=j==0?f+dy:f+.07*j;
            double tz=j==0?z:1.52+.14*j;
            double px=bx,py=f,pz=bz;
            for(int i=1;i<=7;i++){
                double t=i/7.,bend=t*t;
                double u=bx+(tx-bx)*bend-.08*s*t*(1-t),v=f+(ty-f)*bend,w=bz+(tz-bz)*t;
                strip(raft,ink,px,py,pz,u,v,w,.012-.006*t,0x765531,alpha,false);
                // Alternate the lance-shaped leaves around the shoot. Keep
                // the end bare so the contact point and face stay readable.
                if(j!=0||i<6){
                    double a=i*2.4+j+.19*sin(5*seconds+i);
                    int leaf=Paint.mix(0x87a357,0xeace73,RiverView.noise(j*97+i*23));
                    strip(raft,ink,u,v,w,u+s*.102*cos(a),v+.09*sin(a),w-.123,.023,leaf,alpha,true);
                }
                px=u;py=v;pz=w;
            }
            if(j==0)strip(raft,ink,tx,ty,tz,tx-s*.053,ty+.025,tz-.067,.007,0x765531,alpha,false);
        }
    }

    private static void strip(Raft r,DepthInk ink,double a,double b,double c,double x,double y,double z,
                              double radius,int rgb,double alpha,boolean leaf){
        double u=r.x(a,b,c),v=r.y(a,b,c),d=r.depth(a,b,c);
        double dx=r.x(x,y,z)-u,dy=r.y(x,y,z)-v,dz=r.depth(x,y,z)-d;
        double k=radius*r.scale(a,b,c)/sqrt(dx*dx+dy*dy+1e-8);
        float shade=Paint.pack(rgb,alpha),light=Paint.pack(Paint.mix(rgb,0xffeca6,.46),alpha);
        if(leaf){
            point(0,u,v,d,shade);
            point(5,u+dx*.42-dy*k,v+dy*.42+dx*k,d+dz*.42,light);
            point(10,u+dx,v+dy,d+dz,light);
            point(15,u+dx*.42+dy*k,v+dy*.42-dx*k,d+dz*.42,shade);
        }else{
            point(0,u+dy*k,v-dx*k,d,shade);
            point(5,u-dy*k,v+dx*k,d,light);
            point(10,u+dx-dy*k,v+dy+dx*k,d+dz,light);
            point(15,u+dx+dy*k,v+dy-dx*k,d+dz,shade);
        }
        ink.mesh(quad,faces);
    }

    private static void point(int i,double x,double y,double d,float tint){
        quad[i]=(float)x;quad[i+1]=(float)y;quad[i+2]=tint;quad[i+3]=(float)DepthInk.clip(d);
    }
}
