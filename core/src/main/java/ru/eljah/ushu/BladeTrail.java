package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Foam is released at the surface, then carried by the water, not the camera or boat. */
final class BladeTrail {
    static final int N=25;
    static final double LIFE=.86,STEP=.036;
    static final class Mark {
        double x,y,u,v,dx,dy,age,energy,width,refresh;
        int run;
    }
    final Mark[] history=new Mark[N];
    final Mark tip=new Mark();
    private final Boat.Water sample=new Boat.Water();
    private int next,run;
    int count;
    private double last,phase;
    private boolean joined;
    BladeTrail(){
        for(int i=0;i<N;i++)history[i]=new Mark();
        clear();
    }
    void clear(){count=next=0;last=-1;phase=0;joined=false;tip.energy=0;}
    Mark previous(int i){return history[(next+N-1-i)%N];}

    private void drift(Mark m,double dt,Flow river,WoodFlow wood,double station){
        m.age+=dt;
        m.x+=dt*m.u;m.y+=dt*m.v;
        if(m.age<m.refresh)return;
        m.refresh+=.14;
        sample.timber=false;
        sample.depth=river.depth(m.x,m.y);
        sample.u=river.vx(m.x,m.y);
        sample.v=river.vy(m.x,m.y);
        if(wood!=null)wood.adjust(m.x,m.y,station,sample);
        if(sample.depth<=0)m.energy=0;
        m.u=sample.u;m.v=sample.v;
    }
    private static double length(double x,double y){return sqrt(x*x+y*y);}
    void advance(double now,Boat.BladeFlow blade,double x,double y,Flow river,WoodFlow wood,double station){
        double dt=now-last;
        if(dt<0||dt>.25)clear();
        if(last==now)return;
        if(last<0)dt=0;
        last=now;
        while(count>0&&previous(count-1).age+dt>=LIFE)count--;
        for(int i=0;i<count;i++)drift(previous(i),dt,river,wood,station);
        double slip=blade==null?0:length(blade.slipX,blade.slipY);
        if(slip<=.035||blade.wet<=0){
            joined=false;tip.energy=0;return;
        }
        double dx=blade.slipX/slip,dy=blade.slipY/slip;
        double incidence=abs(dx*blade.nx+dy*blade.ny);
        // A rudder running edge-on cuts a narrow seam. Broadside it sheds two bright curls.
        double energy=min(1,(slip-.035)*1.12)*sqrt(blade.wet)*(.42+.58*incidence);
        double width=.014+.074*incidence;
        if(!joined||dx*tip.dx+dy*tip.dy<.25||length(x-tip.x,y-tip.y)>.85){
            run++;phase=0;joined=true;
        }else{
            // Interpolate the release position for slow frames. Each detached
            // mark retains its own water velocity, never the paddle velocity.
            phase+=dt;
            while(phase>=STEP){
                phase-=STEP;
                double t=1-phase/dt;
                Mark m=history[next];
                next=(next+1)%N;count=min(count+1,N);
                m.u=tip.u+t*(blade.u-tip.u);m.v=tip.v+t*(blade.v-tip.v);
                m.x=tip.x+t*(x-tip.x)+m.u*phase;
                m.y=tip.y+t*(y-tip.y)+m.v*phase;
                m.dx=tip.dx+t*(dx-tip.dx);m.dy=tip.dy+t*(dy-tip.dy);
                m.age=phase;m.refresh=.14;m.run=run;
                m.width=tip.width+t*(width-tip.width);
                m.energy=tip.energy+t*(energy-tip.energy);
            }
        }
        tip.x=x;tip.y=y;tip.u=blade.u;tip.v=blade.v;tip.dx=dx;tip.dy=dy;
        tip.run=run;tip.width=width;tip.energy=energy;
    }
}
