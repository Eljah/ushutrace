package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.ShoreGrip;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.mix;

/** Curved, ribbed paddle faces. Ripples and paint use the same surface intersection. */
final class PaddleInk {
    private final Raft raft;
    private final RiverView v;
    private final DepthInk ink;
    private final Paint p;
    private final RowPose.Point top=new RowPose.Point();
    // Distance along the shaft, and half-width of each section in metres.
    private static final double[] LENGTH={-.232,-.218,-.191,-.137,.072,.145,.205,.239};
    private static final double[] WIDTH={.047,.083,.101,.104,.091,.079,.048,.023};
    private static final double[] EDGE={-1,-.82,-.17,.13,.84,1};
    private static final int[] SUN={0x583935,0xe78529,0xffe9a1,0xffbb36,0x8d4825};
    private static final int[] WET={0x473f39,0x936035,0xd7aa63,0xba7e36,0x62452e};
    private final double[] first=new double[EDGE.length*3],second=new double[EDGE.length*3];
    private final BladeTrail[] trails=new BladeTrail[6];
    private final Boat.BladeFlow[] at=new Boat.BladeFlow[6];

    PaddleInk(Raft raft,RiverView v,DepthInk ink){
        this.raft=raft;this.v=v;this.ink=ink;this.p=v.p;
        for(int i=0;i<6;i++)trails[i]=new BladeTrail();
    }
    void reset(){
        for(int i=0;i<6;i++){trails[i].clear();at[i]=null;}
    }

    private double waterline(RowPose r){
        RowPose.Point a=r.blade,d=r.axis;
        Boat b=raft.boat();
        double z=b.worldZ(a.x,a.y,a.z);
        double rise=b.worldZ(a.x+d.x,a.y+d.y,a.z+d.z)-z;
        return max(LENGTH[0],min(LENGTH[LENGTH.length-1],-z/max(.04,rise)));
    }
    void trail(Race race,RowPose pose,int seat,boolean active){
        Boat b=race.boat;
        Boat.BladeFlow f=at[seat]=active?b.bladeFlow(seat):null;
        double x=0,y=0;
        if(active){
            double u=waterline(pose);
            RowPose.Point a=pose.blade,d=pose.axis;
            x=b.worldX(a.x+u*d.x,a.y+u*d.y,a.z+u*d.z);
            y=b.worldY(a.x+u*d.x,a.y+u*d.y,a.z+u*d.z);
        }
        BladeTrail path=trails[seat];
        path.advance(v.now,f,x,y,race.river,race.wood,race.station);
        if(path.count==0&&path.tip.energy==0)return;
        // Draw each side of the diverging trail at its actual position in the river.
        for(int side=-1;side<=1;side+=2){
            int run=-1;
            double px=0,py=0;
            for(int j=-1;j<path.count;j++){
                BladeTrail.Mark m=j<0?path.tip:path.previous(j);
                if(m.energy<=0){run=-1;continue;}
                double t=m.age/BladeTrail.LIFE;
                double off=side*(m.width+(.18+.34*m.energy)*t+.018*sin(37*m.age+seat+side)*t);
                double e=m.x-m.dy*off,n=m.y+m.dx*off;
                double u=v.x(e,n,.009),w=v.y(e,n,.009);
                if(!v.waterOnScreen.covers(u,w)){run=-1;continue;}
                double k=v.k(e,n,0),alpha=sqrt(m.energy)*(1-t);
                if(m.run==run){
                    p.line(px,py,u,w,max(1.6,k*.080),0x203a3c,.42*alpha);
                    p.line(px,py,u,w,max(1.15,k*.033),0xfff9dc,.9*alpha);
                    if((j+side)%3==0){
                        double r=max(.85,k*.021);
                        p.oval(u,w,r*1.42,r*.86,0xfcf5d9,alpha*.78);
                    }
                }
                px=u;py=w;run=m.run;
            }
        }
        BladeTrail.Mark m=path.tip;
        if(m.energy==0)return;
        double k=v.k(x,y,0);
        // The displaced water piles up on the upstream lip of the cut.
        double east=x-.034*m.dx,north=y-.034*m.dy;
        double prevX=0,prevY=0;
        for(int j=-4;j<=4;j++){
            double turn=j*.39,c=.14*sin(turn),q=.083*cos(turn);
            double e=east-m.dy*c-m.dx*q,n=north+m.dx*c-m.dy*q;
            double sx=v.x(e,n,.014),sy=v.y(e,n,.014);
            if(j> -4)p.line(prevX,prevY,sx,sy,max(1,k*.035),0xfff5ce,sqrt(m.energy));
            prevX=sx;prevY=sy;
        }
        if(b.stroking(seat))for(int j=0;j<6;j++){
            double t=(v.now*3.85+seat*.372+j*.167)%1;
            double d=t*(.21+.036*j),w=(j%2==0?1:-1)*(.055+.135*t);
            double e=x+m.dx*d-m.dy*w,n=y+m.dy*d+m.dx*w,z=.025+.66*t*(1-t)*m.energy;
            p.oval(v.x(e,n,z),v.y(e,n,z),k*.027,k*.018,0xfff6d6,m.energy*(1-t));
        }
    }

    private final RowPose.Point span=new RowPose.Point();

    // Roll the face flat as the shaft comes to rest along the rail. The usual
    // horizontal force normal would be parallel to it, collapsing the blade.
    static void bladeSpan(RowPose.Point d,double nx,double ny,double stow,RowPose.Point span){
        nx*=1-stow;
        ny*=1-stow;
        span.set(ny*d.z-stow*d.y,stow*d.x-nx*d.z,nx*d.y-ny*d.x);
        span.unit();
    }
    private void section(RowPose r,double along,double w,double[] ring){
        RowPose.Point a=r.blade,d=r.axis;
        Boat b=raft.boat();
        for(int j=0;j<EDGE.length;j++){
            double off=w*EDGE[j];
            double x=a.x+along*d.x+off*span.x,y=a.y+along*d.y+off*span.y,z=a.z+along*d.z+off*span.z;
            double e=b.worldX(x,y,z),n=b.worldY(x,y,z),h=b.worldZ(x,y,z);
            // Refraction makes the submerged portion look a little shallower.
            ring[j*3]=v.x(e,n,h<0?h*.73:h);
            ring[j*3+1]=v.y(e,n,h<0?h*.73:h);
            ring[j*3+2]=raft.worldDepth(e,n,h)-.032;
        }
    }

    // The bank sprites are billboards. Give the held stem a real 3D fork
    // through the knuckles, rooted at that same willow or alder.
    private void branch(Boat b,ShoreGrip g){
        double x=g.localX(b),y=g.localY(b),z=g.localZ(b);
        double e=g.rootX(),n=g.rootY(),h=g.rootZ();
        double a=b.localX(e,n,h),f=b.localY(e,n,h),u=b.localZ(e,n,h);
        double sign=x>0?1:-1;
        double dx=(a+x)*.5+sign*(.048-.039*g.load()),dy=(f+y)*.5-.037,dz=(u+z)*.5;
        raft.bar(a,f,u,dx,dy,dz,.054,0x503729);
        raft.bar(a,f,u,dx,dy,dz,.026,0xbe995e);
        raft.bar(dx,dy,dz,x,y,z,.043,0x503729);
        raft.bar(dx,dy,dz,x,y,z,.021,0xbe995e);
        for(int fork=-1;fork<=1;fork+=2){
            double ex=x+.12*fork,ey=y+.08*sign,ez=z+.16+.048*fork;
            raft.bar(x,y,z,ex,ey,ez,.026,0x5e4730);
            raft.bead(ex,ey,ez,.023,.035,0xb9b35d);
        }
    }

    void draw(RowPose r,int seat,boolean afloat){
        RowPose.Point a=r.blade,d=r.axis;
        Boat b=raft.boat();
        ShoreGrip g=b.grip(seat);
        if(afloat&&g.branch()&&g.reach()>0)branch(b,g);
        Boat.BladeFlow f=afloat?at[seat]:null;
        double turn=b.rudderTurn(seat)*PI*.5,nx=sin(turn),ny=cos(turn);
        if(f!=null&&b.stroking(seat)&&f.wet>0){
            nx=f.nx*cos(b.yaw)-f.ny*sin(b.yaw);
            ny=f.nx*sin(b.yaw)+f.ny*cos(b.yaw);
            if(ny<0){nx=-nx;ny=-ny;}
        }
        // Cross the force normal with the shaft. A rudder turns through 90 degrees
        // even when its blade looks almost edge-on from the stern.
        bladeSpan(d,nx,ny,b.push(seat).active()?b.push(seat).stow():0,span);
        top.along(a,d,RowPose.TOP);
        double ax=a.x+d.x*.215,ay=a.y+d.y*.215,az=a.z+d.z*.215;
        raft.bar(ax,ay,az,top.x,top.y,top.z,.052,0x252938);
        raft.bar(ax,ay,az,top.x,top.y,top.z,.028,0xc5d5d4);
        raft.bar(top.x-.081*ny,top.y+.081*nx,top.z,top.x+.081*ny,top.y-.081*nx,top.z,.054,0x252938);
        raft.bar(ax,ay,az,ax+.094*d.x,ay+.094*d.y,az+.094*d.z,.056,0x373a41,.028);
        raft.bar(ax,ay,az,ax+.024*d.x,ay+.024*d.y,az+.024*d.z,.059,0xffbd3d,.036);
        // A thin spine remains visible when both sides are foreshortened.
        boolean immersed=afloat?f!=null&&f.wet>0:
                (raft.studyAction==StudyManeuver.RUDDER||raft.studyAction==StudyManeuver.BRAKE)
                &&seat==raft.focusSeat&&b.planted(seat)&&a.z<.12;
        raft.bar(ax,ay,az,a.x-.23*d.x,a.y-.23*d.y,a.z-.23*d.z,.033,0x47352d,.017);
        double cut=immersed?waterline(r):-1;
        double[] prev=first,next=second;
        section(r,LENGTH[0],WIDTH[0],prev);
        for(int j=1;j<LENGTH.length;j++){
            double low=LENGTH[j-1],high=LENGTH[j];
            section(r,high,WIDTH[j],next);
            double wet=immersed?max(0,min(1,(cut-low)/(high-low))):0;
            for(int k=0;k<SUN.length;k++)ink.panel(prev,next,k,mix(SUN[k],WET[k],wet));
            if(immersed&&cut>=low&&cut<high){
                double w=WIDTH[j-1]+(WIDTH[j]-WIDTH[j-1])*wet;
                double x=a.x+cut*d.x,y=a.y+cut*d.y,z=a.z+cut*d.z;
                double shine=.019+.005*sin(13*v.now+seat);
                raft.bar(x-w*span.x,y-w*span.y,z-w*span.z,x+w*span.x,y+w*span.y,z+w*span.z,shine,0xffedbc,.05);
            }
            double[] tmp=next;next=prev;prev=tmp;
        }
    }
}
