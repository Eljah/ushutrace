package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/**
 * One pair of boots, one seat. The contact solver nominates fixed bark points
 * every substep. Commands can use them only when there is sustained pressure.
 * The planted point is then locked in world metres until extension or slip.
 */
public final class FootPush {
    // The contact and the on-screen IK share exactly the same reach limits.
    public static final double THIGH=.335, SHIN=.295, TOE=.132, SOLE=.105, HIP=LoadPlan.PELVIS+.021;
    private static final double LENGTH=THIGH+SHIN-.004;
    private static final double PLANT=.49, RELEASE=.84, END=1.40;
    private final int seat;
    private double age,held,missing,nearest;
    private double x,y,z,nx,ny;
    private double anchorX,anchorY,anchorZ,normalX,normalY,steer,effort;
    private double bearing;
    private boolean active,planted;
    private double bladeX,bladeY,bladeZ;
    private double impulse;

    FootPush(int seat){this.seat=seat;reset();}
    void reset(){
        active=planted=false;
        age=held=impulse=0;
        nearest=missing=Double.POSITIVE_INFINITY;
    }

    public boolean active(){return active;}
    public boolean touching(){return held>=.045 && missing<.07;}
    public double impulse(){return impulse;}
    public double bearing(){return bearing;}
    public double targetX(Boat b){return b.localX(anchorX,anchorY,anchorZ);}
    public double targetY(Boat b){return b.localY(anchorX,anchorY,anchorZ);}
    public double targetZ(Boat b){return b.localZ(anchorX,anchorY,anchorZ);}
    public double bladeX(){return bladeX;}
    public double bladeY(){return bladeY;}
    public double bladeZ(){return bladeZ;}
    private static double ease(double t){
        t=max(0,min(1,t));return t*t*(3-2*t);
    }
    public boolean stowing(){return age<PLANT;}
    public double stow(){return ease(age/.39)*ease((END-age)/.35);}
    public double turn(){return ease((age-.09)/.36)*ease((1.31-age)/.38);}
    public double look(){return ease(age/.31)*ease((END-age)/.44);}
    public double feet(){return ease((age-.15)/(PLANT-.15))*ease((1.28-age)/(1.28-RELEASE));}
    public double extension(){return ease((age-PLANT)/(RELEASE-PLANT))*ease((1.21-age)/.30);}

    // On the crest the contact normal is vertical (both horizontal
    // components zero). A seat can shift onto the outside lip of its tube.
    private boolean top(){return normalX==0&&normalY==0;}
    private double lower(double h,double fore,boolean crest){
        if(crest)return min(.245,max(0,.11-h));
        // A bow/stern paddler can sit lower on the tapered end to
        // reach the wet face of a log just above the waterline.
        return fore*Boat.seatY(seat)>0?min(.16,max(0,.19-h))*fore*fore:0;
    }
    public double crouch(Boat b){return active?turn()*lower(targetZ(b),cos(bearing),top()):0;}
    private double travel(double fore,boolean crest){
        // The end seats can slide onto the ends of the pontoons. A sideways
        // push must keep the hips on the tube.
        return crest?.31:.18+.28*(fore*Boat.seatY(seat)>0?abs(fore):0);
    }
    // Brace with the heel at the side so the boot and shin stay outside
    // the tube. There is room to push with the toes at the two ends.
    private double offset(double fore){return TOE*fore*fore;}
    public double soleOffset(){return offset(cos(bearing));}
    private double required(double range,double z,double fore,boolean crest){
        double dz=z+SOLE-HIP+lower(z,fore,crest);
        if(abs(dz)>=LENGTH)return Double.POSITIVE_INFINITY;
        return range-offset(fore)-sqrt(max(0,LENGTH*LENGTH-dz*dz));
    }
    public double slide(Boat b){
        double a=targetX(b)-Boat.seatX(seat),f=targetY(b)-Boat.seatY(seat);
        double d=sqrt(a*a+f*f);
        double drive=extension(),fore=cos(bearing);
        double bent=required(d,targetZ(b),fore,top())+.11*(1-drive)+.026*(1-fore*fore);
        double lip=top()?.24-.045*drive:-.11;
        return min(travel(fore,top()),max(bent,max(lip,d-.53-.18*drive)));
    }

    // Nearest bark on the particular trunk that is actually blocking the
    // float. Contact with an arch, shore or bed is not a usable foothold.
    void observe(Boat b,double ax,double ay,double az,double ar,
                 double bx,double by,double bz,double br,double fx,double fy){
        double sx=Boat.seatX(seat),sy=Boat.seatY(seat);
        double hx=b.worldX(sx,sy,LoadPlan.PELVIS),hy=b.worldY(sx,sy,LoadPlan.PELVIS);
        double dx=bx-ax,dy=by-ay;
        double t=max(0,min(1,((hx-ax)*dx+(hy-ay)*dy)/max(1e-9,dx*dx+dy*dy)));
        double px=ax+t*dx,py=ay+t*dy,pz=az+t*(bz-az),r=ar+t*(br-ar);
        double u=hx-px,v=hy-py,d=sqrt(u*u+v*v);
        if(d<r||d-r>1.13||u*fx+v*fy<.60*d)return;
        u/=d;v/=d;
        // At the bow, brace against the near face. At the side the boots
        // need to clear the tube, so put them higher on the log.
        double forward=abs(b.localY(px,py,pz)-sy)/d;
        double face=.16+.64*min(1,forward*forward);
        px+=face*r*u;py+=face*r*v;pz+=sqrt(1-face*face)*r;
        // A neighbouring log in a pile can become the nearest obstacle
        // while the boots are in flight. Do not snap to another support.
        if(active&&stowing()&&((px-anchorX)*(px-anchorX)+(py-anchorY)*(py-anchorY)
                +(pz-anchorZ)*(pz-anchorZ)>.15*.15 || u*normalX+v*normalY<.92))return;
        double a=b.localX(px,py,pz)-sx,f=b.localY(px,py,pz)-sy,h=b.localZ(px,py,pz);
        if(h<.015||h>.68||sx*a<-.15||abs(f)>.675&&f*sy<=0)return;
        double distance=sqrt(a*a+f*f);
        if(distance<.18||required(distance,h,f/distance,false)>travel(f/distance,false))return;
        double cost=distance*distance+(.48-h)*(.48-h);
        if(cost>=nearest)return;
        nearest=cost;x=px;y=py;z=pz;nx=u;ny=v;
    }

    // Project the two boots just outside the float onto this particular
    // stem. Clamping to its ends keeps the propulsive point on real wood.
    public void observeCrest(Boat b,double ax,double ay,double az,double ar,
                             double bx,double by,double bz,double br){
        double sx=Boat.seatX(seat),sy=Boat.seatY(seat),sign=signum(sx);
        double dx=bx-ax,dy=by-ay;
        double x0=b.worldX(sx+sign*.45,sy,-.10),y0=b.worldY(sx+sign*.45,sy,-.10);
        double t=max(0,min(1,((x0-ax)*dx+(y0-ay)*dy)/max(1e-9,dx*dx+dy*dy)));
        // For oblique trunks the closest point can lie under the pontoon.
        double near=b.localX(ax,ay,az+ar),far=b.localX(bx,by,bz+br);
        if(sign*(near+t*(far-near)-sx)<.39&&abs(far-near)>.001)
            t=max(0,min(1,(sx+sign*.39-near)/(far-near)));
        observeTop(b,ax+t*dx,ay+t*dy,az+ar+t*(bz+br-az-ar));
    }
    private boolean inReach(double a,double f,double h){
        double d=sqrt(a*a+f*f);
        return a*signum(Boat.seatX(seat))>=Boat.PONTOON_RADIUS+.025&&abs(f)<=.675&&h<.26
                &&required(d,h,f/d,true)<=travel(f/d,true);
    }
    void observeTop(Boat b,double px,double py,double pz){
        if(active&&stowing()&&(!top()||(px-anchorX)*(px-anchorX)+(py-anchorY)*(py-anchorY)
                +(pz-anchorZ)*(pz-anchorZ)>.15*.15))return;
        double a=b.localX(px,py,pz)-Boat.seatX(seat),f=b.localY(px,py,pz)-Boat.seatY(seat);
        double h=b.localZ(px,py,pz);
        if(!inReach(a,f,h))return;
        double cost=a*a+f*f+(.48-h)*(.48-h);
        if(cost>=nearest)return;
        nearest=cost;x=px;y=py;z=pz;nx=ny=0;
    }

    private void lock(){
        anchorX=x;anchorY=y;anchorZ=z;normalX=nx;normalY=ny;
    }

    boolean start(Boat b,Paddle blade,double right,double forward,double power){
        if(active||!touching()||blade.busy&&!blade.bracing())return false;
        lock();
        bladeX=blade.x;bladeY=blade.y;bladeZ=blade.z;
        blade.rest();
        active=true;planted=false;age=impulse=0;
        effort=max(.56,min(1.25,power));
        // An oblique kick can slide along a trunk, but cannot pull it.
        double dx=b.worldX(right,forward,0)-b.x,dy=b.worldY(right,forward,0)-b.y;
        steer=top()?atan2(dx,dy):.36*(-dx*normalY+dy*normalX)/max(.01,sqrt(dx*dx+dy*dy));
        bearing=atan2(targetX(b)-Boat.seatX(seat),targetY(b)-Boat.seatY(seat));
        return true;
    }

    void step(Boat b,double dt,double strength,double kg){
        if(nearest<Double.POSITIVE_INFINITY){
            held+=dt;missing=0;
            nearest=Double.POSITIVE_INFINITY;
        }else{
            missing+=dt;
            if(missing>.07)held=0;
        }
        if(!active)return;
        double before=age;
        age+=dt;
        if(age>=END){active=false;planted=false;return;}
        if(before<PLANT){
            if(touching())lock();
            // A bobbing tube can lose pressure while the exposed bark
            // is still within reach. The fixed point is checked below.
            if(age>=PLANT)planted=touching()||top();
        }
        double a=targetX(b)-Boat.seatX(seat),f=targetY(b)-Boat.seatY(seat);
        double direction=atan2(a,f);
        bearing+=atan2(sin(direction-bearing),cos(direction-bearing));
        if(!planted||age>=RELEASE)return;
        double h=targetZ(b),d=sqrt(a*a+f*f);
        // A sliding hull can carry a boot past the end. No air kicks.
        double dx=b.worldX(Boat.seatX(seat),Boat.seatY(seat),LoadPlan.PELVIS)-anchorX;
        double dy=b.worldY(Boat.seatX(seat),Boat.seatY(seat),LoadPlan.PELVIS)-anchorY;
        boolean lost=top() ? !inReach(a,f,h)
                : d<.18||required(d,h,f/d,false)>travel(f/d,false)
                ||h<-.02||h>.74||dx*normalX+dy*normalY<.13;
        if(lost){
            planted=false;return;
        }
        double t=(age-PLANT)/(RELEASE-PLANT);
        double force=min(1100,kg*11*strength*effort)*sin(PI*t);
        // Limited tangent component from sole friction. Use the real
        // point velocity, so an already departing hull unloads the legs.
        if(top()){
            // Part of the rower's weight goes through the boots. The
            // tangential reaction drives the boat and clears the snag.
            double away=.16/max(.1,sqrt(dx*dx+dy*dy));
            double ex=.46*sin(steer)+away*dx,ey=.46*cos(steer)+away*dy;
            double up=1/sqrt(1+ex*ex+ey*ey);
            impulse+=b.kick(seat,anchorX,anchorY,anchorZ,ex*up,ey*up,up,force*dt);
        }else{
            double ex=normalX-steer*normalY,ey=normalY+steer*normalX;
            double scale=1/sqrt(1+steer*steer);
            impulse+=b.kick(seat,anchorX,anchorY,anchorZ,ex*scale,ey*scale,force*dt);
        }
    }

    void snapshot(Snapshot s){
        age=s.d(age); held=s.d(held); missing=s.d(missing); nearest=s.d(nearest); x=s.d(x); y=s.d(y);
        z=s.d(z); nx=s.d(nx); ny=s.d(ny); anchorX=s.d(anchorX); anchorY=s.d(anchorY);
        anchorZ=s.d(anchorZ); normalX=s.d(normalX); normalY=s.d(normalY); steer=s.d(steer);
        effort=s.d(effort); bearing=s.d(bearing); bladeX=s.d(bladeX); bladeY=s.d(bladeY);
        bladeZ=s.d(bladeZ); impulse=s.d(impulse);
        active=s.b(active); planted=s.b(planted);
    }
}
