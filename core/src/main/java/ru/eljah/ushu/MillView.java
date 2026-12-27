package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Broken limestone, wet timber and streaks of aerated water on the surveyed
 * crest. Each object is projected from the same section as the collision test. */
final class MillView {
    private static final int FOAM=0xfff6dc;
    private MillView(){}

    static void draw(RiverView v,MillTrial mill,boolean front){
        double delta=mill.s-v.race.station;
        if(delta>RiverView.AHEAD||delta< -17)return;
        Flow f=mill.f;
        if(delta>TreeGap.REACH&&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,
                (mill.left+mill.right)*.5,mill.s))return;
        if(!front){
            breaker(v,mill,f.left(mill.s),mill.left,193);
            breaker(v,mill,mill.right,f.right(mill.s),317);
            rapids(v,mill);
        }
        if(delta< -12||front!=(delta<0))return;
        rubble(v,mill,f.left(mill.s),mill.left,21);
        rubble(v,mill,mill.right,f.right(mill.s),67);
        for(int j=0;j<mill.piles.length;j++)pile(v,mill,j);
    }

    private static void rubble(RiverView v,MillTrial mill,double a,double b,int seed){
        // Jitter shared rock boundaries, never the inner lip of the passage.
        int count=max(1,(int)round((b-a)/.68));
        Flow f=mill.f;
        Paint p=v.p;
        double edge=a;
        for(int i=0;i<count;i++){
            double t=seed+i;
            double next=i+1==count?b:a+(b-a)*(i+1+.15*sin(17*t))/count;
            double d=(edge+next)*.5;
            double s=mill.s+.16*sin(t*8);
            double x=f.east(d,s),y=f.north(d,s);
            double k=v.k(x,y,0),cx=v.x(x,y,0),cy=v.y(x,y,0);
            double w=(next-edge)*.5*k,h=k*(.30+.14*cos(31*t)+.10*sin(2*t));
            edge=next;
            double skew=w*.28*cos(t*5);
            int stone=Paint.mix(0x9d8370,0xb9b097,.5+.45*sin(19*t));
            stone=Paint.mix(stone,v.weather.horizon,v.weather==Weather.SUN?.04:.19);
            p.oval(cx,cy-.04*k,w*1.10,.175*k,0x211d1b,.61);
            p.quad(cx-w,cy,cx-.65*w+skew,cy+h,cx+.59*w+skew,cy+h*.88,cx+w,cy,0x382e2c,1);
            p.quad(cx-.96*w,cy,cx-.18*w+skew,cy+.47*h,cx+.94*w,cy,cx+.34*w,cy-.18*k,0x5a4b43,1);
            p.quad(cx-w,cy,cx-.61*w+skew,cy+h,cx+skew,cy+.83*h,cx-.32*w+skew,cy+.21*h,stone,1);
            p.quad(cx-.32*w+skew,cy+.21*h,cx+skew,cy+.83*h,cx+.56*w+skew,cy+h*.88,cx+w,cy,Paint.mix(stone,0x3f3333,.53),1);
            p.quad(cx-.61*w+skew,cy+h,cx+.09*w+skew,cy+h*1.13,cx+.56*w+skew,cy+.88*h,cx+skew,cy+.83*h,Paint.mix(stone,FOAM,.55),1);
            p.line(cx-.52*w,cy+.2*h,cx+skew,cy+.69*h,k*.023,0x594b42,.7);
            if(i%3==0)p.oval(cx-.32*w+skew,cy+h*.81,w*.36,h*.22,0x65673d,.78);
            p.line(cx-.82*w,cy-.06*k,cx+.12*w,cy-.11*k,.026*k,FOAM,.90);
            p.line(cx+.12*w,cy-.11*k,cx+.67*w,cy-.07*k,.021*k,FOAM,.7);
        }
    }

    private static void pile(RiverView v,MillTrial mill,int i){
        Paint p=v.p;
        double x=mill.f.east(mill.piles[i],mill.s),y=mill.f.north(mill.piles[i],mill.s);
        double k=v.k(x,y,0),r=k*mill.radius,h=i==1?.68:i==0?1.03:.84;
        double a=v.x(x,y,0),b=v.y(x,y,0),c=v.x(x,y,h),d=v.y(x,y,h);
        p.oval(a,b,r*1.55,r*.82,0x271b18,.66);
        p.quad(a-r,b,c-r,d,c+r,d,a+r,b,0x372727,1);
        p.quad(a-.77*r,b,c-.87*r,d,c+.23*r,d,a+.20*r,b,0x85583e,1);
        p.line(a-.72*r,b,c-.74*r,d,.032*k,0xd39860,.93);
        p.line(a-.12*r,b,c-.29*r,d-r*.32,.019*k,0x513629,.95);
        p.line(a+.38*r,b,c+.50*r,d,.021*k,0xa36d46,.78);
        p.oval(c,d,r,r*.56,0x3b2d24,1);
        p.oval(c,d,r*.85,r*.41,0xd7aa76,1);
        p.oval(c+.08*r,d,r*.49,r*.29,0x9d6b49,1);
        p.line(c-.81*r,d+.41*r,c+.05*r,d,k*.022,0x38251c,.94);
        p.line(a-r,b,a-.06*r,b-.51*r,k*.037,FOAM,.9);
        p.line(a-.06*r,b-.51*r,a+r,b-.18*r,k*.025,FOAM,.7);
    }

    // A broken roller forms behind the crest. The lips and the individual
    // piles shed longer streaks. Keep the open water between the lips legible.
    private static void breaker(RiverView v,MillTrial m,double a,double b,int seed){
        Paint p=v.p;
        Flow f=m.f;
        int n=(int)ceil((b-a)*6);
        for(int i=0;i<n;i++){
            double d=a+(b-a)*(i+.5)/n;
            double drop=.32+.14*sin(i*2.3)+.055*sin(v.now*3+i*.78);
            double speed=f.speed(d,m.s);
            double length=.75+.40*cos(i*.71)+.62*speed;
            for(int j=0;j<3;j++){
                double u=(v.now*max(.38,speed)*1.23/length+RiverView.noise(seed+i*109)+j/3.)%1;
                double s=m.s+drop+length*u*u;
                double here=d+u*.13*sin(seed+i+u*3);
                double x=f.east(here,s),y=f.north(here,s);
                double k=v.k(x,y,0),cx=v.x(x,y,0),cy=v.y(x,y,0);
                double w=(.107+.097*u)*k,alpha=sin(PI*u)*(1-.45*u);
                p.oval(cx,cy,w*1.50,w*.87,0xd2dacc,alpha*.43);
                p.oval(cx-w*.23,cy+.22*w,w,w*.40,FOAM,alpha*.89);
                p.oval(cx+w*.8,cy-w*.33,w*.28,w*.22,FOAM,alpha);
                if(j==0){
                    // Tiny arcs of spray, each falling back to the water line.
                    double t=(v.now*(1.30+.48*speed)+RiverView.noise(seed+i*733))%1;
                    p.oval(cx+w*.35,cy+k*.88*t*(1-t),k*.027,k*.029,FOAM,.91*sin(t*PI));
                }
            }
        }
    }

    private static void rapids(RiverView v,MillTrial m){
        Flow f=m.f;
        Paint p=v.p;
        // Downstream streaks follow a local sample of velocity. A second
        // population of short eddies gathers around the submerged rock line.
        for(int i=0;i<200;i++){
            double u=.023+.954*RiverView.noise(1709*i+926);
            double start=f.left(m.s)+u*f.width(m.s);
            boolean slot=start>m.left&&start<m.right;
            double speed=f.speed(start,m.s);
            double span=slot?12:4.4;
            double t=(RiverView.noise(997*i+1)+v.now*speed/span)%1;
            double s=m.s+t*span-(slot?5.5:.68);
            if(s-v.race.station>42||s-v.race.station< -12)continue;
            double d=f.left(s)+u*f.width(s)+.05*sin(i*8+v.now*2.7);
            double x=f.east(d,s),y=f.north(d,s);
            double k=v.k(x,y,0),cx=v.x(x,y,0),cy=v.y(x,y,0);
            double dt=(slot?.50:.34)*(.62+.38*cos(i*8.3));
            double s2=s+dt*f.speed(d,s),d2=d+dt*f.drift(d,s);
            double x2=f.east(d2,s2),y2=f.north(d2,s2);
            double alpha=sin(t*PI)*(slot?.71:.83);
            double w=k*(.016+.041*RiverView.noise(131*i+616));
            p.line(cx,cy,v.x(x2,y2,0),v.y(x2,y2,0),w,FOAM,alpha);
            if((i&1)==1)p.oval(cx,cy,w*1.42,w*.60,FOAM,alpha);
            if(slot&&s>m.s&&s<m.s+4){
                double a=sin((s-m.s)*PI*.25)*.38;
                p.oval(cx,cy,w*3.6,w*1.54,0xd0d8c8,a);
                p.oval(cx-w,cy+w*.49,w*2.6,w*.53,FOAM,a*1.8);
            }
        }
    }
}
