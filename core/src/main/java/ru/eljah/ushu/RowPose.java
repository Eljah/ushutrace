package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import ru.eljah.ushu.sim.FootPush;
import ru.eljah.ushu.sim.ShoreGrip;
import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;

/** Articulated character in boat coordinates. The simulation drives the blade,
 * then the spine, rigid paddle, wrists and finally elbows are constrained here. */
final class RowPose {
    static final double TOP=1.49, LOWER=.905, UPPER_ARM=.346, FOREARM=.339;
    static final class Point {
        double x,y,z;
        void set(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        void along(Point a,Point d,double t){set(a.x+d.x*t,a.y+d.y*t,a.z+d.z*t);}
        double norm(){return sqrt(x*x+y*y+z*z);}
        void unit(){
            double length=norm();
            if(length<1e-8)set(0,0,1);
            else set(x/length,y/length,z/length);
        }
    }
    static final class Arm {
        final Point root=new Point(),elbow=new Point(),hand=new Point();
        // Solve two circles in the reach plane. A low, outboard pole keeps the
        // bend on the correct side in both forward and reverse strokes.
        void bend(double sign,double power){ bend(sign,power,0,0); }
        void bend(double sign,double power,double yaw,double brace){
            double dx=hand.x-root.x,dy=hand.y-root.y,dz=hand.z-root.z;
            double d=max(.001,sqrt(dx*dx+dy*dy+dz*dz));
            dx/=d;dy/=d;dz/=d;
            // Tuck the elbow behind the ribs while the hand passes the hip.
            // Otherwise the wrist and pole can align and flip the elbow.
            double tuck=4*brace*(1-brace),side=(.66-.58*tuck)*sign,back=.54+.45*tuck;
            double x=side*cos(yaw)-back*sin(yaw),y=-back*cos(yaw)-side*sin(yaw),z=-.88+.22*power+.66*brace;
            double proj=dx*x+dy*y+dz*z;
            x-=dx*proj;y-=dy*proj;z-=dz*proj;
            double m=(d*d+UPPER_ARM*UPPER_ARM-FOREARM*FOREARM)/(2*d);
            double scale=sqrt(max(0,UPPER_ARM*UPPER_ARM-m*m)/max(.000001,x*x+y*y+z*z));
            elbow.set(root.x+m*dx+x*scale,root.y+m*dy+y*scale,root.z+m*dz+z*scale);
        }
    }

    final Point blade=new Point(),axis=new Point(),hip=new Point(),neck=new Point(),head=new Point();
    final Arm out=new Arm(),in=new Arm();
    double twist,look,power,lag,roll,side;
    final TaskPose task=new TaskPose();
    boolean resting;
    private double lastTime=-1,filtered,restSince=-1;
    private static final double SETTLE_SECONDS=1.55;
    double reclined,overboard=-1;

    /** The next sample starts from rest, ignoring grip and spine history. */
    void reset(){lastTime=restSince=-1;reclined=0;overboard=-1;task.clear();}

    /** The ray from the blade must hit each wrist's sphere of reach at the
     * corresponding grip distance. Project to the closest feasible direction. */
    private boolean constrain(Point shoulder,double grip){
        double x=shoulder.x-blade.x,y=shoulder.y-blade.y,z=shoulder.z-blade.z;
        double d=sqrt(x*x+y*y+z*z);
        x/=d;y/=d;z/=d;
        double limit=UPPER_ARM+FOREARM-.014;
        double required=min(1,(d*d+grip*grip-limit*limit)/(2*grip*d));
        double dot=x*axis.x+y*axis.y+z*axis.z;
        if(dot>=required-1e-8)return false;
        double fac=sqrt((1-required*required)/max(1e-10,1-dot*dot));
        axis.set(required*x+fac*(axis.x-x*dot), required*y+fac*(axis.y-y*dot), required*z+fac*(axis.z-z*dot));
        axis.unit();
        return true;
    }
    // Draw the blade in across the thighs before lowering the shoulders.
    // In reverse, sit up first. Keep the saddle fixed, curve the spine
    // around it and resolve both elbows on the same rigid shaft.
    void previewRest(int id,double seconds){
        restSince=0;
        recline(id,seconds,min(seconds/SETTLE_SECONDS,StudyManeuver.seconds(StudyManeuver.EXHAUSTED)-seconds));
    }
    void recline(int id,double now,double progress){
        resting=true;
        double s=side,park=smooth(0,.72,progress);
        double lean=reclined=smooth(.18,1,progress);
        if(park==0)return;
        double beat=now*(2.94+.07*id)+id*2.19;
        double breath=sin(beat)+.18*sin(beat*2);
        double x=hip.x,y=hip.y,z=hip.z;
        double nod=smooth(.27,1,progress);
        double pitch=1.11-.04*breath;
        double spine=.489+.0008*(Crew.TEAM[id].kg-70);
        double dx=neck.x-x,dy=neck.y-y,dz=neck.z-z;
        double length=sqrt(dx*dx+dy*dy+dz*dz);
        double hx=head.x-neck.x,hy=head.y-neck.y,hz=head.z-neck.z;
        dx+=(-s*.036-dx)*lean;
        dy+=(-spine*sin(pitch)-dy)*lean;
        dz+=(spine*cos(pitch)-dz)*lean;
        double scale=(length+(spine-length)*lean)/sqrt(dx*dx+dy*dy+dz*dz);
        neck.set(x+dx*scale,y+dy*scale,z+dz*scale);
        head.set(neck.x+hx+(-s*.036-hx)*nod,neck.y+hy+(-.171-hy)*nod,
                 neck.z+hz+(.105+.008*sin(beat-.42)-hz)*nod);
        twist+=(s*.08-twist)*lean;
        look+=(-s*(.24+.05*sin(beat*.5))-look)*nod;
        roll+=(-s*(.145+.032*breath)-roll)*nod;
        power*=1-park;lag*=1-park;
        double rx=s*.203*cos(twist),ry=-s*.203*sin(twist);
        out.root.set(neck.x+rx,neck.y+ry,neck.z-.026*lean);
        in.root.set(neck.x-rx,neck.y-ry,neck.z+.007*lean);
        blade.set(blade.x+(x+s*1.15-blade.x)*park,blade.y+(y+.16-blade.y)*park,
                  blade.z+(z+.106-blade.z)*park+.54*park*(1-park));
        axis.set(axis.x+(-s-axis.x)*park,axis.y+(-.067-axis.y)*park,axis.z+(.070-axis.z)*park);
        axis.unit();
        for(int i=0;i<6;i++){
            boolean changed=constrain(out.root,LOWER);
            if(!constrain(in.root,TOP)&&!changed)break;
        }
        out.hand.along(blade,axis,LOWER);in.hand.along(blade,axis,TOP);
        out.bend(s,0);in.bend(-s,0);
    }

    boolean reclining(){return restSince>=0;}

    // Only the component of the head tilt visible in profile rotates its cel.
    double headRoll(double cameraAngle){
        return roll+.65*reclined*sin(cameraAngle);
    }

    // The face atlas is flat. From the bow a reclined chin is closer to
    // the camera than the back of the head, level with the raised collar.
    double faceDepth(double cameraAngle){
        return .105+.215*reclined*max(0,-cos(cameraAngle));
    }

    /** Fold towards the knees under a low branch. */
    void activity(int seat,int action,double down,double now){
        double x=Boat.seatX(seat),y=Boat.seatY(seat),s=side=x>0?1:-1;
        hip.set(x,y,LoadPlan.PELVIS);
        power=lag=twist=0;
        look=s*.20;roll=-s*(.06+.18*down);
        neck.set(x,y+.04+.38*down,1.125-.255*down);
        head.set(x,y+Brush.forward(down),Brush.height(down)-.23);
        out.root.set(x+.203*s,neck.y,neck.z);
        in.root.set(x-.203*s,neck.y,neck.z);
        blade.set(x+1.175*s,y+.30,.727);
        axis.set(-s,.025,.04);axis.unit();
        in.hand.along(blade,axis,TOP);
        out.hand.along(blade,axis,LOWER);
        out.bend(s,0);
        in.bend(-s,0);
        reset();
    }

    // The upper body yields first. Only a sustained load drags the pelvis
    // aft and over the outer edge of the bag. One hand shields the face, the
    // other keeps the shaft across the knees until the bough slips clear.
    void recoil(int seat,double pull){
        resting=true;
        double s=side=(seat&1)==0?-1:1;
        double slide=BankProfile.smooth(.38,1,pull);
        double guard=BankProfile.smooth(0,.48,pull);
        double x=Boat.seatX(seat),y=Boat.seatY(seat);
        hip.set(x+s*.17*slide,y-.165*slide,LoadPlan.PELVIS-.05*slide);
        double pitch=.97*pull-.08,bank=.36*slide;
        double reach=.49*cos(bank);
        neck.set(hip.x+s*.49*sin(bank),hip.y-reach*sin(pitch),hip.z+reach*cos(pitch));
        head.set(neck.x+s*.21*sin(bank),neck.y-.21*cos(bank)*sin(pitch-.14),neck.z+.21*cos(bank)*cos(pitch-.14));
        power=lag=0;
        twist=-s*.32*pull;
        look=-s*.64*pull;
        roll=-s*(.16*guard+bank);
        double rx=s*.203*cos(twist),ry=-s*.203*sin(twist);
        out.root.set(neck.x+rx,neck.y+ry,neck.z);
        in.root.set(neck.x-rx,neck.y-ry,neck.z);
        axis.set(-s,.025-.24*pull,.04-.07*pull);axis.unit();
        in.hand.set(x-s*.30+.14*s*slide,y+.335-.31*pull-.11*slide,.79+.104*guard);
        blade.along(in.hand,axis,-TOP);
        out.hand.along(blade,axis,LOWER);
        out.hand.set(out.hand.x+guard*(head.x+s*.145-out.hand.x),
            out.hand.y+guard*(head.y+.19-out.hand.y),
            out.hand.z+guard*(head.z+.14-out.hand.z));
        out.bend(s,0);
        in.bend(-s,0,twist,0);
        reset();
    }

    // Distant blades still follow the simulation. The upper grip and both
    // elbows use a single approximation without the iterative wrist solve.
    void distant(Boat boat,int seat){
        double x=Boat.seatX(seat),y=Boat.seatY(seat),s=side=x>0?1:-1;
        blade.set(boat.bladeX(seat),boat.bladeY(seat),boat.bladeZ(seat));
        double lean=.17*(blade.y-y);
        hip.set(x,y,LoadPlan.PELVIS);
        neck.set(x+s*.06,y+lean,1.12);
        head.set(neck.x,neck.y+.055,1.325);
        power=lag=0;twist=-s*lean;look=twist*.3;roll=-s*.04;
        out.root.set(neck.x+s*.2,neck.y,neck.z);
        in.root.set(neck.x-s*.2,neck.y,neck.z);
        axis.set(x-s*.22-blade.x,neck.y+.28-blade.y,1.19-blade.z);
        axis.unit();
        simpleArm(out,LOWER);simpleArm(in,TOP);
        reset();
    }
    private void simpleArm(Arm arm,double grip){
        arm.hand.along(blade,axis,grip);
        arm.elbow.set((arm.hand.x+arm.root.x)*.5,(arm.hand.y+arm.root.y)*.5-.08,
                (arm.hand.z+arm.root.z)*.5-.12);
    }

    void expression(int id,int day,double now,boolean exhausted){
        // Move the head alone, leaving the computed paddle path unchanged.
        double fatigue=(id==2&&day==2)||exhausted?1:
            (id==4&&day==2)||(id==0&&day==3)?.48:0;
        double nod=.5+.5*sin(now*(id==4?3.9:1.56)+id);
        head.z-=fatigue*(.045+.028*nod);
        head.y+=fatigue*.044;
        roll+=side*fatigue*(.11+.10*nod);
        if(id==5||id==7||id==8)look+=.18*sin(now*1.36+id);
        if(id==6&&day==3)head.z+=.016;
    }

    // Finish an accepted kick before showing a new off-duty action or its
    // hand prop. Return whether this paddle can leave a wake.
    boolean updateAboard(Boat boat,int seat,int id,double now,boolean distant,MatchOrders orders,boolean outOfAction){
        task.clear();
        overboard=-1;
        if(orders!=null&&orders.life(seat).action()==CrewLife.OVERBOARD){
            double t=(CrewLife.RETURN_TIME-orders.life(seat).remaining())/60.;
            OverboardPose.sample(this,boat,seat,id,t,orders.brush.dragged(seat),now);
            return false;
        }
        boolean pushing=boat.push(seat).active();
        boolean busy=orders!=null&&(orders.life(seat).busy()||orders.brush.blocked(seat));
        boolean spent=orders!=null&&orders.effort(seat).exhausted()&&!boat.busy(seat);
        reclined=0;
        resting=!pushing&&(busy||outOfAction||spent);
        if(!resting||busy)restSince=-1;
        if(resting&&busy){
            double pull=orders.brush.pull(seat);
            CrewLife life=orders.life(seat);
            if(pull>0)recoil(seat,pull);
            else if(orders.brush.blocked(seat)||!life.busy())
                activity(seat,CrewLife.IDLE,orders.brush.down(seat),now);
            else{
                task.play(this,boat,seat,id,life.action(),life.progress(),
                    CrewArt.Layer.current(life),CrewArt.Layer.target(life),life.wet(),now);
            }
        }else if(resting){
            // Finish an underway stroke or brace before folding the paddle.
            // Compute from the current idle grip, never from last frame's lap.
            if(restSince<0||now<restSince)restSince=now;
            double progress=outOfAction?1:min((now-restSince)/SETTLE_SECONDS,orders.effort(seat).restFraction());
            solve(seat,id,now,boat.bladeX(seat),boat.bladeY(seat),boat.bladeZ(seat),now,0);
            recline(id,now,progress);
        }else if(distant&&!pushing&&!boat.planted(seat))distant(boat,seat);
        else update(boat,seat,id,now);
        return !pushing&&!resting;
    }

    void update(Boat boat,int seat,int id,double now) {
        overboard=-1;
        task.clear();
        FootPush push=boat.push(seat);
        if(!push.active()){
            solve(seat,id,now,boat.bladeX(seat),boat.bladeY(seat),boat.bladeZ(seat));
            ShoreGrip grip=boat.grip(seat);
            if(grip.branch()&&grip.reach()>0)reachBranch(boat,grip);
            else if(grip.holding())braceBed(boat,grip);
            return;
        }
        double lift=push.stow(),initial=1-lift;
        // During a change from a planted blade, lift out of the water before
        // sweeping inboard. The paddle returns from the rail to the idle pose.
        double u=boat.bladeX(seat),v=boat.bladeY(seat),z=boat.bladeZ(seat);
        if(push.stowing()){
            u+=initial*(push.bladeX()-u);v+=initial*(push.bladeY()-v);z+=initial*(push.bladeZ()-z);
        }
        solve(seat,id,now,u,v,z,now,1-lift);
        pushOff(boat,seat,push);
    }

    // Pivot the shaft about the embedded end rather than the blade centre.
    // The wrists can follow the boat while the toe stays fixed in the sand.
    private void braceBed(Boat boat,ShoreGrip grip){
        double toe=ShoreGrip.TOE;
        blade.set(grip.localX(boat),grip.localY(boat),grip.localZ(boat));
        for(int i=0;i<6;i++){
            boolean changed=constrain(out.root,LOWER+toe);
            if(!constrain(in.root,TOP+toe)&&!changed)break;
        }
        blade.along(blade,axis,toe);
        in.hand.along(blade,axis,TOP);
        out.hand.along(blade,axis,LOWER);
        in.bend(-side,power);
        out.bend(side,power);
    }

    // Keep the paddle in the inboard hand and reach for the chosen twig
    // with the other. The contact is specified in world space, so neither
    // a turn of the hull nor a turn of the camera moves the wrist off it.
    private void reachBranch(Boat boat,ShoreGrip grip){
        double t=grip.reach(),mix=t*t*(3-2*t);
        double x=grip.localX(boat),y=grip.localY(boat),z=grip.localZ(boat);
        double yaw=atan2(x-hip.x,y-hip.y);
        look+=(yaw-look)*mix;
        twist+=(.48*yaw-twist)*mix;
        double dx=.31*(x-hip.x),dy=.31*(y-hip.y);
        double h=hip.z+sqrt(max(.02,.49*.49-dx*dx-dy*dy));
        neck.set(neck.x+(hip.x+dx-neck.x)*mix,neck.y+(hip.y+dy-neck.y)*mix,neck.z+(h-neck.z)*mix);
        head.set(head.x+(neck.x+.08*sin(yaw)-head.x)*mix,head.y+(neck.y+.08*cos(yaw)-head.y)*mix,
            head.z+(neck.z+.175-head.z)*mix);
        double rx=side*.203*cos(twist),ry=-side*.203*sin(twist);
        out.root.set(neck.x+rx,neck.y+ry,neck.z-.04*mix);
        in.root.set(neck.x-rx,neck.y-ry,neck.z);
        // Across the knees, with the blade clear of the surface.
        axis.set(axis.x+(-side-axis.x)*mix,axis.y+(-.09-axis.y)*mix,axis.z+(.15-axis.z)*mix);
        axis.unit();
        constrain(in.root,TOP);
        in.hand.along(blade,axis,TOP);
        in.bend(-side,power,twist,mix);
        out.hand.along(blade,axis,LOWER);
        out.hand.set(out.hand.x+(x-out.hand.x)*t,out.hand.y+(y-out.hand.y)*t,
            out.hand.z+(z-out.hand.z)*t+.28*t*(1-t));
        double a=out.hand.x-out.root.x,b=out.hand.y-out.root.y,c=out.hand.z-out.root.z;
        double limit=(UPPER_ARM+FOREARM-.005)/sqrt(max(1e-9,a*a+b*b+c*c));
        if(limit<1)out.hand.set(out.root.x+a*limit,out.root.y+b*limit,out.root.z+c*limit);
        out.bend(side,grip.load(),twist,mix);
    }

    // The hips slide along the saddle towards the catch, the palms brace on
    // the frame, then the chest leans away as the two legs straighten.
    private void pushOff(Boat b,int seat,FootPush p){
        double a=Boat.seatX(seat),f=Boat.seatY(seat),angle=p.bearing();
        double turn=p.turn(),drive=p.extension(),stow=p.stow(),lookAt=p.look();
        double sn=sin(angle),cs=cos(angle);
        double slide=p.slide(b);
        hip.set(a+sn*slide*turn,f+cs*slide*turn,LoadPlan.PELVIS-p.crouch(b));
        twist+=(angle-twist)*turn;
        look+=(angle-look)*lookAt;
        roll*=1-lookAt;
        lag*=1-turn;
        double lean=.048-.212*drive;
        double dx=(neck.x-a)*(1-turn)+sn*lean*turn;
        double dy=(neck.y-f)*(1-turn)+cs*lean*turn;
        double height=sqrt(max(.06,.49*.49-dx*dx-dy*dy));
        neck.set(hip.x+dx,hip.y+dy,neck.z+(hip.z+height-neck.z)*turn);
        head.set(head.x+(neck.x+.119*sn-head.x)*lookAt,
            head.y+(neck.y+.119*cs-head.y)*lookAt,head.z+(neck.z+.153-head.z)*lookAt);
        double right=cos(twist),bow=sin(twist);
        double rx=side*.203*right,ry=-side*.203*bow;
        out.root.set(neck.x+rx,neck.y+ry,neck.z-.046*power*(1-turn));
        in.root.set(neck.x-rx,neck.y-ry,neck.z+.018*power*(1-turn));
        // Rigid 1.49 m shaft laid along the inner rail, not attached to a
        // wrist during the push. Keep the blade out of the knees' path.
        blade.set(blade.x+(a-side*.29-blade.x)*stow,blade.y+(f+.68-blade.y)*stow,
            blade.z+(.501-blade.z)*stow+1.42*stow*(1-stow));
        axis.set(axis.x*(1-stow),axis.y*(1-stow)-stow,axis.z*(1-stow));axis.unit();
        brace(out,LOWER,side,right,bow,stow,turn*angle);
        brace(in,TOP,-side,right,bow,stow,turn*angle);
    }

    private void brace(Arm arm,double grip,double sign,double right,double bow,double release,double yaw){
        Point wrist=arm.hand,shoulder=arm.root;
        // The upper hand lets go first. Guide the shaft to the rail with
        // the lower hand while reaching back for a solid brace.
        double follow=(grip==LOWER?1:.4)*(1-release);
        wrist.set(wrist.x+follow*(blade.x+axis.x*grip-wrist.x),
            wrist.y+follow*(blade.y+axis.y*grip-wrist.y),
            wrist.z+follow*(blade.z+axis.z*grip-wrist.z));
        wrist.set(wrist.x+(hip.x+sign*.251*right-.128*bow-wrist.x)*release,
            wrist.y+(hip.y-sign*.251*bow-.128*right-wrist.y)*release,
            wrist.z+(LoadPlan.PELVIS+.02-wrist.z)*release);
        // Sweep the upper grip forward around the raised knee. Passing straight
        // through the shoulder would reverse the elbow's bend plane.
        if(grip==TOP){
            double arc=.19*4*release*(1-release);
            wrist.x+=arc*bow;
            wrist.y+=arc*right;
        }
        double dx=wrist.x-shoulder.x,dy=wrist.y-shoulder.y,dz=wrist.z-shoulder.z;
        double reach=(UPPER_ARM+FOREARM-.008)/sqrt(max(.00001,dx*dx+dy*dy+dz*dz));
        if(reach<1)wrist.set(shoulder.x+dx*reach,shoulder.y+dy*reach,shoulder.z+dz*reach);
        arm.bend(sign,power*(1-release),yaw,release);
    }

    void solve(int seat,int id,double now,double u,double v,double z){
        solve(seat,id,now,u,v,z,now,1);
    }

    // In the comparison view the breathing clock loops, but the time used for
    // inertia always runs forward. Normal gameplay uses one clock throughout.
    void solve(int seat,int id,double elapsed,double u,double v,double z,double now,double memory){
        double a=Boat.seatX(seat),f=Boat.seatY(seat);
        side=a>0?1:-1;
        double forward=v-f,offset=abs(u-a);
        blade.set(u,v,z);
        double breath=sin(now*(2.35+.028*id)+id*2.19);
        double rest=min(1,max(0,(forward-.39)/.43))*min(1,max(0,(z+.10)/.27));
        rest*=rest*(3-2*rest);
        double shift=rest*sin(now*(1.07+.04*id)+id*2.41);
        power=min(1,max(0,(.17-z)/.30));
        power*=power*(3-2*power);
        // Rotate the pulling shoulder towards the catch. Keep a nearly constant
        // length from pelvis to collar, including at full reach.
        double dx=side*(.041+.075*power+.145*(offset-.58));
        double dy=forward*(.127+.17*power)+.045+.012*breath-.093*rest+.032*shift;
        hip.set(a,f,LoadPlan.PELVIS);
        double height=.489+.007*breath+(Crew.TEAM[id].kg-70)*.0008;
        twist=-side*forward*(.26+.39*power-.16*rest+.075*shift);
        // Beyond the ends, lean and turn the working shoulder towards the
        // catch, including a blade crossing in front of the float. Blend back
        // to the normal pose during the return without changing the shaft.
        double radius=sqrt(offset*offset+forward*forward);
        double reach=min(1,max(0,max((abs(forward)-.95)/.55,(radius-1.36)/.42)));
        if(reach>0){
            reach*=reach*(3-2*reach);
            double lean=min(height-.025,.32+.13*max(0,(radius-1.45)/.45));
            dx+=reach*((u-a)*lean/radius-dx);
            dy+=reach*(forward*lean/radius-dy);
            double angle=atan2(-side*forward,side*(u-a));
            twist+=reach*(max(-1.78,min(1.78,angle))-twist);
        }
        neck.set(a+dx,f+dy,hip.z+sqrt(max(.015,height*height-dx*dx-dy*dy)));
        double rx=side*.203*cos(twist),ry=-side*.203*sin(twist);
        out.root.set(neck.x+rx,neck.y+ry,neck.z-.046*power);
        in.root.set(neck.x-rx,neck.y-ry,neck.z+.018*power);
        // At rest the whole shaft lies diagonally across the lap. Sweep
        // it towards the pulling shoulder as the blade enters the water.
        axis.set(neck.x-(.10+.56*rest+.048*shift)*side-u,
                 neck.y+.37+.085*forward-.167*rest-.031*shift-v,
                 neck.z+.15-.245*rest+.039*shift-z);
        axis.unit();
        // Damp the high grip in boat space, not the blade. Re-project onto
        // the rigid shaft and the reachable set before solving the elbows.
        double dt=elapsed-lastTime;
        if(lastTime>=0&&dt>=0&&dt<=.15){
            double inertia=memory*exp(-dt*16.0);
            double t=(1-inertia)*TOP;
            axis.set(axis.x*t+(in.hand.x-u)*inertia,
                     axis.y*t+(in.hand.y-v)*inertia,
                     axis.z*t+(in.hand.z-z)*inertia);
            axis.unit();
        }
        for(int k=0;k<6;k++){
            boolean changed=constrain(out.root,LOWER);
            if(!constrain(in.root,TOP)&&!changed)break;
        }
        in.hand.along(blade,axis,TOP);
        out.hand.along(blade,axis,LOWER);
        in.bend(-side,power);out.bend(side,power);

        // Secondary motion is time based. Reset after a pause or restart.

        if(lastTime<0||dt<0||dt>.35||memory==0)filtered=dy;
        else filtered+=(dy-filtered)*(1-memory*exp(-dt*10.5));
        lastTime=elapsed;
        lag=filtered-dy;
        look=.32*twist+side*(.10+.18*power)+.11*sin(now*1.13+id*2.77);
        roll=.045*breath-.37*dx;
        head.set(neck.x+.26*dx,neck.y+.046+.18*dy+.22*lag,neck.z+.205-.020*power);
    }
}
