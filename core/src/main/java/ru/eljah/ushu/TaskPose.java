package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;
import static ru.eljah.ushu.CrewArt.Layer.*;
import static ru.eljah.ushu.CrewLife.*;
import static ru.eljah.ushu.RowPose.*;

/** A seekable break in a stroke. All targets are in metres relative to the
 * seat and mirrored on the port tube. This stores no gameplay state. */
final class TaskPose {
    static final double FETCHED=.32, STOW=.76, READY=.92;
    private static final double FETCH_SECONDS=5, STOW_SECONDS=4;
    int action;
    CrewArt.Layer from,to;
    final Point pocket=new Point(),mouth=new Point();
    double phase,flap,visible,spread,lift,bite,food,tilt,cap;
    boolean wet;
    private double x,y,side;

    boolean active(){return action!=IDLE;}
    void clear(){action=IDLE;}
    boolean changing(){return action==CHANGE;}
    boolean dressed(){return changing()&&phase>=.55;}
    boolean sleeve(boolean inner){return changing()&&phase>=(inner?.565:.49);}
    boolean leg(int sign){return changing()&&phase>=(sign==side?.658:.714);}
    double shell(){
        if(!changing()||from==to)return -1;
        if(to==RAIN)return smooth(.50,.684,phase);
        if(from==RAIN)return 1-smooth(.402,.55,phase);
        return -1;
    }
    private static double arc(double t,double a,double b,double c,double d){
        return smooth(a,b,t)*(1-smooth(c,d,t));
    }
    private static double mix(double a,double b,double f){return a+(b-a)*f;}
    // Budget five seconds to park the paddle and unpack, four to stow and
    // resume. The person's speed scales all three parts together. The extra
    // time belongs to changing clothes or eating, not to a slow arm swing.
    static double motionPhase(int kind,double progress,boolean fullChange){
        if(kind!=CHANGE&&kind!=EAT)return progress;
        double duration=kind==EAT?SNACK_SECONDS:fullChange?OUTFIT_SECONDS:SHELL_SECONDS;
        double elapsed=progress*duration,stowAt=duration-STOW_SECONDS;
        if(elapsed<FETCH_SECONDS)return FETCHED*elapsed/FETCH_SECONDS;
        if(elapsed>=stowAt)return mix(STOW,1,(elapsed-stowAt)/STOW_SECONDS);
        return mix(FETCHED,STOW,(elapsed-FETCH_SECONDS)/(stowAt-FETCH_SECONDS));
    }

    // One mouthful every 4.7 seconds. Both the reach and the portion left
    // in the hand are sampled from the same clock, including when seeking.
    private double eat(double t){
        double chew=0;
        food=smooth(.331,.37,t);
        for(int i=0;i<4;i++){
            double u=t-(.39+.09*i);
            bite+=arc(u,-.02,-.004,.004,.021);
            food-=.25*smooth(-.003,.006,u);
            chew+=arc(u,.005,.019,.059,.077);
        }
        return chew;
    }
    private void aim(Point p,double outward,double forward,double up,double f){
        p.set(mix(p.x,x+side*outward,f),mix(p.y,y+forward,f),mix(p.z,up,f));
    }

    void play(RowPose r,Boat b,int seat,int id,int kind,double progress,
              CrewArt.Layer source,CrewArt.Layer target,boolean soaked,double now){
        // Sample the actual idle grip, including the character's stature.
        // Previous frames cannot affect a seek, replay or resumed snapshot.
        r.reset();
        r.solve(seat,id,now,b.bladeX(seat),b.bladeY(seat),b.bladeZ(seat),now,0);
        r.resting=true;
        action=kind;from=source;to=target;wet=soaked;
        boolean full=soaked||from==SWIM||to==SWIM;
        double t=phase=motionPhase(kind,max(0,min(1,progress)),full);
        x=Boat.seatX(seat);y=Boat.seatY(seat);side=r.side;
        LoadPlan.Item bag=LoadPlan.bag(seat);
        pocket.set(bag.x+side*(bag.w*.5-.022),bag.y-bag.length*.5+.068,bag.z+bag.height*.5);

        // The second visit to the pocket runs the same path in reverse.
        double q=min(t,(1-t)*FETCHED/(1-STOW));
        double park=smooth(0,.091,q),free=smooth(.089,.132,q);
        double reach=arc(q,.088,.181,.225,FETCHED);
        flap=arc(q,.133,.18,.237,.295);
        visible=smooth(.196,.242,q);
        spread=arc(t,FETCHED,.423,.667,STOW);
        double up=arc(t,.394,.521,.545,.67);
        double knees=arc(t,.562,.656,.719,.78);
        bite=food=0;
        double chew=kind==EAT?eat(t):0;
        cap=kind==DRINK?arc(t,.337,.407,.674,.748):0;
        double sip=kind==DRINK?arc(t,.406,.488,.654,.732):0;
        tilt=sip*(1.54+.23*arc(t,.485,.545,.616,.656)+.046*sin(67*t));
        lift=kind==CHANGE?up:0;
        if(kind!=CHANGE||!full)knees=0;
        double open=kind==PACK?0:spread;
        double pack=kind==PACK?spread*(.5+.5*cos(37*t)):0;
        double tip=.024*sin(83*t)*sip;
        double dx=side*(.028+.126*reach+.042*knees);
        double dy=.07-.161*reach+.125*knees-.071*lift+.06*pack-.044*sip;
        double len=.489+(Crew.TEAM[id].kg-70)*.0008;
        double dz=sqrt(len*len-dx*dx-dy*dy);
        aim(r.neck,dx*side,dy,LoadPlan.PELVIS+dz,park);
        r.twist=mix(r.twist,side*(.91*reach+.135*knees-.065*open),park);
        r.look=mix(r.look,side*(1.86*reach+.10+.17*knees-.16*open+.18*chew),park);
        r.roll=mix(r.roll,side*(-.17*reach-.07*knees+.06*lift+.12*sip),park);
        r.power*=1-park;r.lag=0;
        double rx=.203*side*cos(r.twist),ry=-.203*side*sin(r.twist);
        r.in.root.set(r.neck.x-rx,r.neck.y-ry,r.neck.z+.018*r.power);
        r.out.root.set(r.neck.x+rx,r.neck.y+ry,r.neck.z-.046*r.power);
        double nod=.063*reach+.037*knees+.036*lift+.027*bite-.032*sip+tip;
        if(chew>0)nod+=.009*chew*sin(471*t);
        aim(r.head,(r.neck.x-x)*side+.053*reach,dy+.06+.04*knees-.10*sip,r.neck.z+.201-nod,park);
        mouth.set(r.head.x+.142*sin(r.look),r.head.y+.142*cos(r.look),r.head.z-.084);

        // Lower the paddle by its grip. Interpolating the blade and axis
        // independently would stretch the supporting arm in mid-swing.
        aim(r.out.hand,.273,.331,.792+.093*4*park*(1-park),park);
        r.axis.set(mix(r.axis.x,-side,park),mix(r.axis.y,-.025,park),mix(r.axis.z,.012,park));
        r.axis.unit();
        r.blade.along(r.out.hand,r.axis,-LOWER);
        r.in.hand.along(r.blade,r.axis,TOP);

        // Unclip the rear outside pocket of the pack used as this seat.
        Point hand=r.out.hand,other=r.in.hand;
        aim(hand,.434,.006,.852,free);
        double dig=arc(q,.126,.183,.209,.294);
        aim(hand,(pocket.x-x)*side,pocket.y-y,pocket.z+.062+.018*sin(q*97),dig);
        aim(other,-.252,.306,.816,free);
        double carry=smooth(.22,FETCHED,q);
        aim(hand,.07,.346,.967,carry);
        aim(other,-.076,.338,.963,carry);
        if(kind==CHANGE||kind==PACK){
            // Lift and open the bundle, pass it over the shoulders, then
            // smooth down the hem and fold away the old set.
            double high=.928+.578*lift-.125*knees-.119*pack;
            double width=.075+.237*spread+.062*lift;
            double forward=.377-.266*lift+.046*knees;
            // Pull one side at a time. Alternate the high wrist while
            // working the sleeves and reach down to adjust each trouser leg.
            double pull=kind==CHANGE?.069*spread*sin((full?241:86)*(t-FETCHED)):0;
            double outer=knees*arc(t,.60,.64,.658,.686);
            double inner=knees*arc(t,.677,.70,.714,.758);
            aim(hand,width-.09*outer,forward-.10*outer,high+.053*spread+pull-.14*outer,spread);
            aim(other,-width+.09*inner,forward-.08*inner,high-.025*spread-pull-.12*inner,spread);
        }else if(kind==EAT){
            // Lower the sandwich between mouthfuls.
            aim(other,-.143,.346,.947,open);
            aim(hand,.094,.391,1.022-.066*chew,open);
            aim(hand,side*(mouth.x-x)+.052,mouth.y-y+.079,mouth.z-.047,bite);
        }else if(kind==DRINK){
            double uncork=arc(t,.31,.345,.735,.765);
            aim(other,.039,.352,1.101,uncork);
            aim(other,-.205,.307,.947,cap);
            // The neck of the bottle pivots around the lips during a sip.
            aim(hand,side*(mouth.x-x),mouth.y-y+.161*sin(tilt),mouth.z-.161*cos(tilt),sip);
        }
        solveArm(r.out,side,r.twist,free);
        solveArm(r.in,-side,r.twist,free);
    }
    private static void solveArm(Arm arm,double sign,double yaw,double release){
        Point a=arm.root,h=arm.hand;
        double dx=h.x-a.x,dy=h.y-a.y,dz=h.z-a.z;
        double scale=min(1,(UPPER_ARM+FOREARM-.004)/max(.0001,sqrt(dx*dx+dy*dy+dz*dz)));
        if(scale<1)h.set(a.x+dx*scale,a.y+dy*scale,a.z+dz*scale);
        arm.bend(sign,0,yaw*release,0);
    }
}
