package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** One fixed trunk, common to the painter and the contact solver. World metres,
 * root to tip. The published clear width is measured between the bark edges. */
final class FallenTree {
    final boolean left,roots,old,jam;
    final int seed,species,end;
    final double angle,length,radius,rootX,rootY,rootZ,tipX,tipY,tipZ;
    final double rootStation,upX,upY,joint,tilt;
    private final double taper,dx,dy,dz,invLen2,rise,invTip;

    FallenTree(Flow f,double s,double edge,boolean left,boolean support){
        this.left=left;
        seed=(int)round((f.origin()+s)*10)*251+(left?1171:6563)+(int)round(edge*100);
        species=(int)(6*noise(7));
        double cut=noise(11);
        end=cut<.56?0:cut<.78?1:2;
        roots=noise(19)<.53;
        old=noise(92)<.69;
        double heading=f.direction(s);
        upX=-sin(heading);upY=-cos(heading);
        double turn=sin(f.direction(s+16)-f.direction(s-16));
        // On a right bend momentum carries driftwood towards the left bank.
        boolean outer=(turn>0)==left;
        jam=abs(turn)>.30 && (outer||noise(43)<.28) && (abs(turn)>.55||noise(59)<.62);
        radius=.165+.105*noise(32);
        taper=end==0?.46+.29*noise(27):.69+.22*noise(27);
        double sign=left?-1:1;
        double d=edge+sign*radius*taper;
        tipX=f.east(d,s);
        tipY=f.north(d,s);
        // The lateral axis is not the normal to the channel in the synthetic river.
        double ax=f.east(d+1,s)-tipX,ay=f.north(d+1,s)-tipY;
        double norm=max(.0001,sqrt(ax*ax+ay*ay));
        ax/=norm;ay/=norm;
        int choice=(int)(noise(3)*6);
        double a=choice<2?0:(choice<4?30:45)*(choice%2==0?-1:1);
        double run=0,u=0,v=0,st=s;
        // Trace a straight line to the actual bank on a bend. A very long
        // diagonal can run parallel to the river. Fall back to a cross section.
        if(a!=0){
            double sin=sin(toRadians(a)),cos=cos(toRadians(a));
            u=sign*ax*cos-ay*sin;
            v=sign*ay*cos+ax*sin;
            for(run=.20;run<20;run+=.20){
                double px=tipX+u*run,py=tipY+v*run;
                st=f.station(px,py,st);
                if(abs(st-s)>7.5){a=0;break;}
                double bank=left?f.left(st):f.right(st);
                if(sign*(f.offset(px,py,st)-bank)>.30)break;
            }
            if(run>=20)a=0;
        }
        if(a==0){
            u=ax*sign;v=ay*sign;
            run=max(.55,sign*((left?f.left(s):f.right(s))-d)+.55);
            st=s;
        }
        angle=a;
        rootStation=st;
        rootX=tipX+u*run;
        rootY=tipY+v*run;
        length=run;
        // A mix of surface wood, flooded boughs and tips below the keel.
        double level=noise(23);
        rootZ=.08+.23*noise(35);
        double z=level<.18?-.43-.12*noise(41):level<.46?-.16-.07*noise(41):
            end==2?.20+.12*noise(41):.025+.12*noise(41);
        // Supporting logs of an overhead jam stay at the surface on both sides.
        if(support)z=max(.04,z);
        double depth=f.waterDepth(d,s);
        // A fork coming up from a sunken trunk exposes a saw cut. Elevation
        // and plan angle are independent. Match both pieces in the collision.
        tilt=end==2&&length>1.65&&depth>.38&&!support?(noise(73)<.5?30:45):0;
        double runUp=tilt==0?0:tilt==30?.92:.64;
        joint=1-runUp/length;
        double elbow=tilt==0?max(z,min(.08,radius*taper-depth)):max(-.27,radius-depth);
        tipZ=elbow+runUp*tan(toRadians(tilt));
        dx=tipX-rootX;dy=tipY-rootY;dz=(elbow-rootZ)/joint;
        rise=length*tan(toRadians(tilt));
        invLen2=1/(dx*dx+dy*dy+dz*dz);
        invTip=1/(dx*dx+dy*dy+rise*rise);
    }

    // The masked 24-bit products are exact both on the JVM and in GWT.
    double noise(int n){
        int a=(seed^(n*664673))&0xffffff;
        a=((a^(a>>>11))*57637+1619)&0xffffff;
        a=((a^(a>>>9))*13441+4391)&0xffffff;
        return (a^(a>>>13))/16777216.;
    }
    double x(double t){return rootX+dx*t;}
    double y(double t){return rootY+dy*t;}
    double z(double t){return t<=joint?rootZ+dz*t:tipZ+rise*(t-1);}
    double rad(double t){return radius*(1-(1-taper)*t);}

    // Two tubes and the crossbars of the frame. Overlapping round sections
    // are at most 14 cm apart. Resolve only the deepest contact per member.
    boolean contact(Boat b,double side,double dt){
        boolean hull=member(b,side*.89,0,.14,.31,0,2.09,15,dt);
        return member(b,0,side*1.84,.25,.095,.89,0,9,dt)||hull;
    }
    private boolean member(Boat b,double lateral,double along,double z0,double r,
                           double width,double span,int sections,double dt){
        double bx=b.worldX(lateral,along,z0),by=b.worldY(lateral,along,z0);
        double t0=max(0,min(1,((bx-rootX)*dx+(by-rootY)*dy)/(length*length)));
        double ex=bx-x(t0),ey=by-y(t0);
        if(ex*ex+ey*ey>2.70*2.70)return false;
        double deepest=0,px=0,py=0,pz=0,nx=0,ny=0;
        for(int i=-sections;i<=sections;i++){
            double l=lateral+i*(width/sections),f=along+i*(span/sections);
            double a=b.worldX(l,f,z0),c=b.worldY(l,f,z0),h=b.worldZ(l,f,z0);
            double alongTree=(a-rootX)*dx+(c-rootY)*dy;
            double t=max(0,min(joint,(alongTree+(h-rootZ)*dz)*invLen2));
            if(joint<1){
                double u=max(joint,min(1,1+((a-tipX)*dx+(c-tipY)*dy+(h-tipZ)*rise)*invTip));
                double distanceChange=(u-t)*((u+t)*length*length-2*alongTree)
                        +(z(u)-z(t))*(z(u)+z(t)-2*h);
                if(distanceChange<0)t=u;
            }
            double rx=a-x(t),ry=c-y(t),rz=h-z(t);
            double dist2=rx*rx+ry*ry,total=r+rad(t);
            // A sufficiently deep log is passable. A glancing contact on the
            // submerged side sees only the horizontal chord at this draft.
            if(dist2+rz*rz>=total*total)continue;
            if(dt==0)return true;
            double dist=sqrt(dist2);
            double penetration=sqrt(total*total-rz*rz)-dist;
            if(penetration<=deepest)continue;
            deepest=penetration;
            nx=rx/max(1e-8,dist);ny=ry/max(1e-8,dist);
            // Also handle a launch already overlapping the wood.
            if(dist<1e-8||penetration>.24&&nx*ex+ny*ey<0){
                double sign=dx*ey-dy*ex>=0?1:-1;
                nx=-sign*dy/length;ny=sign*dx/length;
            }
            px=a-r*nx;py=c-r*ny;pz=h-r*rz/total;
        }
        if(deepest<=0)return false;
        b.block(px,py,pz,nx,ny,deepest,dt);
        return true;
    }
}
