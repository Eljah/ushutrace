package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** Blade-centre coordinates and motion in boat axes. All storage is reused. */
final class Paddle {
    private static final int N=32;
    private static final double RETURN=.26, DROP=.23, LIFT=.19;
    private static final double[] OUT={.58,.69,.70,.63};
    private static final double[] PUSH={.82,.48,-.39,-.85};
    private static final double[] BACK={-.85,-.39,.48,.82};
    private final double[] xs=new double[N+1],ys=new double[N+1];
    private double[] pathX=new double[16],pathY=new double[16];
    private final double side,seatX,seatY,end,maxLength;
    final ShoreGrip grip;
    private int points;
    private double time,duration,approach,fromX,fromY,fromZ,fromTurn,peakWet,drop;
    double x,y,z,dx,dy,turn;
    boolean busy,planted,rudder;
    private boolean lifting,lowering;

    Paddle(int seat) {
        side=(seat&1)==0?-1:1;
        seatX=Boat.seatX(seat);
        seatY=Boat.seatY(seat);
        end=signum(seatY);
        maxLength=StrokeLimits.maxLength(seat);
        grip=new ShoreGrip(seat);
        rest();
    }

    void rest(){
        grip.release();
        settle();
    }
    private void settle(){
        grip.rest();
        busy=planted=lifting=lowering=rudder=false;
        turn=0;
        x=seatX+side*.58;
        y=seatY+.82;
        z=.17;
        dx=dy=0;
    }

    // Use the immersed path, including during approach and recovery. Instantaneous
    // velocity is zero in the air and changes sign when a blade is brought back.
    int strokeDirection(){
        double travel=ys[0]-ys[N];
        return abs(travel)<=StrokeLimits.DEAD_ZONE?0:travel>0?1:-1;
    }

    boolean bracing(){return planted||lifting;}

    void plant(boolean down){plant(down,false);}

    void plant(boolean down,boolean steer){
        if(steer&&end>=0)return;
        if(down==planted&&(!down||rudder==steer))return;
        grip.release();
        fromX=x;fromY=y;fromZ=z;
        fromTurn=turn;
        dx=dy=time=0;
        planted=down;rudder=down&&steer;lifting=!down;busy=true;
        lowering=false;
        peakWet=0;
    }

    // Fraction of the blade entering for the first time during this drop.
    // Ignore recovery, heave after the catch and later changes of depth.
    double newImmersion(double wet){
        if(!planted||!lowering||wet<=peakWet)return 0;
        double delta=wet-peakWet;
        peakWet=wet;
        return delta;
    }

    private static double smooth(double u){
        u=max(0,min(1,u));
        return u*u*(3-2*u);
    }

    boolean start(boolean reverse){
        return start(OUT,reverse?BACK:PUSH,4,.61);
    }

    // An end paddler can reach across the tip of the float. Route the immersed
    // blade around its corner, including sparse paths with just two samples.
    private int path(double[] outward,double[] forward,int count){
        if(pathX.length<count*2){pathX=new double[count*2];pathY=new double[count*2];}
        int n=0;
        for(int i=0;i<count;i++){
            double a=outward[i],b=forward[i];
            if(!(abs(a)<Double.POSITIVE_INFINITY && abs(b)<Double.POSITIVE_INFINITY))return 0;
            boolean outsideEnd=end*b>StrokeLimits.SIDE_REACH;
            if(outsideEnd){
                b=end*min(StrokeLimits.TIP_REACH,abs(b));
                a=min(1.23,max(-.89,a));
                if(a<.35){
                    if(abs(b)<1.08)a=.35;
                    else b=end*max(1.30,abs(b));
                }
                // The shoulder and lower grip limit diagonal reach.
                double room=sqrt(1.90*1.90-b*b);
                a=max(-room,min(room,a));
            }else{
                a=max(.35,min(1.05,a));
                b=max(-StrokeLimits.SIDE_REACH,min(StrokeLimits.SIDE_REACH,b));
            }
            double px=seatX+side*a,py=seatY+b;
            if(n>0 && end!=0){
                double prev=side*(pathX[n-1]-seatX);
                if((prev<.35-1e-9)!=(a<.35-1e-9) && min(end*(pathY[n-1]-seatY),end*b)<1.30){
                    pathX[n]=seatX+side*.35;
                    pathY[n++]=seatY+end*1.30;
                }
            }
            pathX[n]=px;pathY[n++]=py;
        }
        return n;
    }

    // The scratch polyline is separate from xs/ys, which may still be in use.
    // Clip the last segment at the arc budget, including any turn around a tip.
    double fit(double[] outward,double[] along,int count){
        points=path(outward,along,count);
        double length=0;
        for(int i=1;i<points;i++){
            double a=pathX[i]-pathX[i-1],b=pathY[i]-pathY[i-1];
            double ds=sqrt(a*a+b*b);
            if(ds>0&&length+ds>=maxLength){
                double part=(maxLength-length)/ds;
                pathX[i]=pathX[i-1]+a*part;
                pathY[i]=pathY[i-1]+b*part;
                points=i+1;
                return maxLength;
            }
            length+=ds;
        }
        return length;
    }

    boolean start(double[] outward,double[] along,int count,double seconds){
        if(!(seconds>0))return false;
        return start(outward,along,count,max(.27,seconds),1);
    }

    boolean start(double[] outward,double[] along,int count,double seconds,double intensity){
        if((busy&&!bracing()) || count<2 || outward.length<count || along.length<count || !(seconds>0))return false;
        double length=fit(outward,along,count);
        if(!(length>StrokeLimits.DEAD_ZONE))return false;
        int size=points;
        // Equal arc-length samples preserve the path even for uneven touch event rates.
        double travelled=0;
        int next=0;
        for(int i=1;i<size;i++){
            double x0=pathX[i-1],y0=pathY[i-1];
            double a=pathX[i]-x0,b=pathY[i]-y0;
            double segment=sqrt(a*a+b*b);
            if(segment==0)continue;
            while(next<N&&next*length/N<=travelled+segment){
                double s=(next*length/N-travelled)/segment;
                xs[next]=x0+s*a;
                ys[next]=y0+s*b;
                next++;
            }
            travelled+=segment;
        }
        xs[N]=pathX[size-1];ys[N]=pathY[size-1];
        // The arc limit guarantees even the longest drive fits the time and speed limits.
        duration=StrokeLimits.duration(length,seconds);
        // From a shallow skim to a fully buried face. Centre depth in the
        // hull frame is .02 / .15 / .18 m. The water column further clips it.
        double effort=max(-1,min(1,(intensity-1)/StrokeLimits.INTENSITY_SPAN));
        drop=.21+effort*(effort<0?.13:.03);
        grip.release();
        busy=true;
        fromX=x;fromY=y;fromZ=z;
        fromTurn=turn;
        planted=lifting=rudder=false;
        // Keep the gesture duration for the immersed phase only.
        double a=xs[0]-x,b=ys[0]-y;
        double reach=sqrt(a*a+b*b);
        approach=reach>.04?min(.11,.025+reach*.05):0;
        if(abs(ys[0]-seatY)>StrokeLimits.SIDE_REACH || abs(xs[0]-seatX)>1.05 || fromZ<.1)
            approach=max(approach,min(.36,.13+.075*reach));
        if(fromTurn>0)approach=max(approach,.23+.15*reach);
        time=-approach;
        move(0);
        return true;
    }

    // When passing the end, take the raised paddle around the float. A direct
    // line back from a stern sweep would cut through the seated paddler.
    private void transfer(double ax,double ay,double bx,double by,double t){
        double slide=smooth(t),swing=slide;
        boolean fromTip=side*(ax-seatX)<.35-1e-9,toTip=side*(bx-seatX)<.35-1e-9;
        if(fromTip!=toTip){
            slide=smooth((t-(fromTip?.42:0))/.58);
            swing=smooth((t-(toTip?.42:0))/.58);
        }
        x=ax+swing*(bx-ax);
        y=ay+slide*(by-ay);
    }

    // Leave room beside the hip for the inner grip. Cutting straight across
    // on the way out of a rudder aligns the elbow with its bend axis.
    private void swingOut(double t,double length,double amount){
        double u=smooth(t);
        double extra=.50*4*u*(1-u)*min(1,abs(length)/1.3)*amount;
        x+=side*min(extra,max(0,1.05-side*(x-seatX)));
    }

    // Rotate the face while the blade is clear, then immerse it behind
    // the stern. Reversing the order midway starts from the current pose.
    private void steer(double targetX,double targetY){
        double lift=LIFT*min(1,abs(.17-fromZ)/.28);
        double a=targetX-fromX,b=targetY-fromY;
        double travel=(rudder?1:1.25)*(.10+.13*sqrt(a*a+b*b));
        double t=(time-lift)/travel;
        transfer(fromX,fromY,targetX,targetY,t);
        swingOut(t,b,abs((rudder?1:0)-fromTurn));
        turn=fromTurn+((rudder?1:0)-fromTurn)*smooth(t);
        double drop=(time-lift-travel)/.16;
        lowering=planted&&drop>0&&drop<1;
        z=lift>0&&time<lift?fromZ+(.17-fromZ)*smooth(time/lift):
            .17+.025*max(0,4*t*(1-t))-(planted?.28*smooth(drop):0);
        if(lifting&&t>=1)settle();
    }

    void move(double dt){
        if(!busy)return;
        if(grip.active())return;
        grip.recover(dt);
        time+=dt;
        if(bracing()){
            if(rudder||fromTurn>0){
                steer(seatX+side*(rudder?.39:planted?.67:.58),
                      seatY+(rudder?-1.41:planted?.08:.82));
                return;
            }
            // Reposition in the air, then plant the blade. Keep it in the water
            // until the second tap, a fresh stroke or an explicit reset.
            boolean redirect=planted&&(fromZ<.11||side*(fromX-seatX)<.35-1e-9);
            double t=min(1,time/(redirect?DROP+LIFT:planted?DROP:LIFT));
            lowering=t>=(redirect?.7:.45)&&t<1;
            double slide=redirect?(t-.22)/.56:planted?t/.65:(t-.35)/.65;
            transfer(fromX,fromY,seatX+side*(planted?.67:.58),seatY+(planted?.08:.82),slide);
            if(redirect)z=fromZ+(.17-fromZ)*smooth(t/.3)-.28*smooth((t-.7)/.3);
            else z=fromZ+((planted?-.11:.17)-fromZ)*smooth(planted?(t-.45)/.55:t/.55);
            if(lifting&&t>=1)settle();
            return;
        }
        if(time<0){
            double t=1+time/approach,s=smooth(t);
            turn=fromTurn*(1-s);
            transfer(fromX,fromY,xs[0],ys[0],t);
            if(fromTurn>0)swingOut(t,ys[0]-fromY,fromTurn);
            z=fromZ+(.06-fromZ)*s+.75*t*(1-t);
            dx=dy=0;
        }else if(time<duration){
            turn=0;
            double t=time/duration;
            int i=min(N-1,(int)(t*N));
            double a=xs[i+1]-xs[i],b=ys[i+1]-ys[i];
            x=xs[i]+(t*N-i)*a;
            y=ys[i]+(t*N-i)*b;
            z=.06-drop*min(1,8*min(t,1-t));
            if(approach==0)z+=.11*max(0,1-32*t);
            dx=a*N/duration;
            dy=b*N/duration;
        }else if(time<duration+RETURN){
            double t=(time-duration)/RETURN,s=smooth(t);
            transfer(xs[N],ys[N],seatX+side*.58,seatY+.82,t);
            z=.06+.11*s+.76*t*(1-t);
            dx=dy=0;
        }else rest();
    }

    void snapshot(Snapshot s){
        time=s.d(time); duration=s.d(duration); approach=s.d(approach); fromX=s.d(fromX);
        fromY=s.d(fromY); fromZ=s.d(fromZ); fromTurn=s.d(fromTurn); peakWet=s.d(peakWet);
        drop=s.d(drop); x=s.d(x); y=s.d(y); z=s.d(z); dx=s.d(dx); dy=s.d(dy); turn=s.d(turn);
        busy=s.b(busy); planted=s.b(planted); rudder=s.b(rudder); lifting=s.b(lifting);
        lowering=s.b(lowering);
        s.doubles(xs); s.doubles(ys); grip.snapshot(s);
    }
}
