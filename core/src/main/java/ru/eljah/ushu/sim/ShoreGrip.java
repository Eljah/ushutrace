package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** One tap searches once, at execution time. Anchors live in survey metres.
 * The paddle can brace against sand or the outer hand can hold a live stem.
 * Only the selected seat resists motion. No change to hull pose or mass. */
public final class ShoreGrip {
    /** Supplied by the same bank layout as the renderer, also usable headless. */
    public interface Branches {
        void nearby(Boat b,ShoreGrip grip,double station);
    }
    private final int seat;
    private final double seatX,seatY,side;
    private boolean active,branch,holding;
    private double notice;
    private double px,py,pz,rootX,rootY,rootZ,score;
    private double restX,restY,restZ,age,overload,load,reach;
    private double fromX,fromY,fromZ,fromTurn;
    private static final double TAKE=.35, WITHDRAW=.29;
    /** Contact lies near the end of the 46 cm blade, with 4 cm in the sand. */
    public static final double TOE=.19;

    ShoreGrip(int seat){
        this.seat=seat;
        seatX=Boat.seatX(seat);seatY=Boat.seatY(seat);side=signum(seatX);
    }
    public boolean active(){return active;}
    public boolean holding(){return holding;}
    public boolean branch(){return branch;}
    public boolean slipped(){return notice>0;}
    public double load(){return load;}
    public double reach(){return reach;}
    public double x(){return px;}
    public double y(){return py;}
    public double z(){return pz;}
    public double rootX(){return rootX;}
    public double rootY(){return rootY;}
    public double rootZ(){return rootZ;}
    public double localX(Boat b){return b.localX(px,py,pz);}
    public double localY(Boat b){return b.localY(px,py,pz);}
    public double localZ(Boat b){return b.localZ(px,py,pz);}

    private static double ease(double t){
        t=max(0,min(1,t));
        return t*t*(3-2*t);
    }
    void release(){
        active=holding=false;
        notice=0;
        load=0;
    }
    void tick(double dt){if(notice>0)notice-=dt;}
    void rest(){
        // Completing the automatic lift does not dismiss a slip notice.
        active=branch=holding=false;
        reach=load=0;
    }
    void recover(double dt){
        reach=max(0,reach-dt/WITHDRAW);
        if(reach==0)branch=false;
    }

    /** The caller enumerates only real, woody plants. The contact is on the
     * bank-facing arm's side, below the shoulder and clear of the pontoon. */
    public void offer(Boat b,double x,double y,double z,double rx,double ry,double rz){
        double a=side*(b.localX(x,y,z)-seatX),d=b.localY(x,y,z)-seatY,h=b.localZ(x,y,z);
        if(a<.24||h<.70||h>1.28||abs(d)>.57)return;
        double dist=a*a+d*d+(h-1)*(h-1);
        if(dist>.83*.83)return;
        // Favour stems the hand can still reach when it closes. A moving
        // crew can catch a branch in front as the boat glides past it.
        double lead=min(.48,max(-.48,.58*(b.vx*sin(b.yaw)+b.vy*cos(b.yaw))));
        double cost=dist+.95*(d-lead)*(d-lead);
        if(cost>=score)return;
        score=cost;branch=true;
        px=x;py=y;pz=z;rootX=rx;rootY=ry;rootZ=rz;
    }
    void seek(Boat b,Paddle p,Flow river,Branches shrubs){
        double e=b.worldX(seatX,seatY,.92),n=b.worldY(seatX,seatY,.92);
        double s=river.station(e,n,b.station),d=river.offset(e,n,s);
        boolean bank=min(d-river.left(s),river.right(s)-d)<2.3;
        if(!bank&&!(river instanceof GeoRiver))return;
        score=Double.POSITIVE_INFINITY;
        branch=false;
        if(shrubs!=null&&(bank||river instanceof GeoRiver&&((GeoRiver)river).onIlet(s)))shrubs.nearby(b,this,s);
        if(!branch){
            // Probe the working side. Allow a plant on an exposed point bar or
            // island even far inside the nominal flood width. Never on timber.
            for(int i=0;i<7;i++){
                double a=seatX+side*(.39+.095*i),f=seatY+.13;
                double x=b.worldX(a,f,0),y=b.worldY(a,f,0);
                double at=river.station(x,y,b.station),across=river.offset(x,y,at);
                if(across<river.left(at)||across>river.right(at))continue;
                double depth=river.depth(x,y);
                if(depth<.012||depth>.46||b.timberAt(x,y,at))continue;
                if(!bank&&river.depth(b.worldX(a+side*.55,f,0),b.worldY(a+side*.55,f,0))>.01)continue;
                double h=b.localZ(x,y,-depth);
                if(h<-.50||h>.05)continue;
                double cost=abs(.17-depth)+abs(i-2)*.025;
                if(cost>=score)continue;
                score=cost;px=x;py=y;pz=-depth;
            }
        }
        if(score==Double.POSITIVE_INFINITY)return;
        active=true;holding=false;age=overload=load=reach=0;
        fromX=p.x;fromY=p.y;fromZ=p.z;fromTurn=p.turn;
    }
    // The tip is embedded a few cm in sand. The shaft rises toward the hip.
    // The outside hand is freed on a branch, with the paddle across the lap.
    void follow(Boat b,Paddle p){
        double t=ease(age/TAKE),a=localX(b),f=localY(b),h=localZ(b);
        if(branch){
            reach=t;
            a=seatX+side*1.10;f=seatY+.39;h=.66;
        }else{
            double dx=seatX-a,dy=seatY-f,dz=1.06-h;
            double k=TOE/sqrt(dx*dx+dy*dy+dz*dz);
            a+=dx*k;f+=dy*k;h+=dz*k;
        }
        p.x=fromX+t*(a-fromX);
        p.y=fromY+t*(f-fromY);
        p.z=fromZ+t*(h-fromZ)+.57*t*(1-t);
        p.turn=fromTurn*(1-t);
    }
    private boolean possible(Boat b){
        double a=side*(localX(b)-seatX),f=localY(b)-seatY,h=localZ(b);
        if(branch)return a>.17&&h>.63&&h<1.34&&abs(f)<.69&&a*a+f*f+(h-1)*(h-1)<.93*.93;
        return a>.35&&a<1.16&&abs(f)<.85&&h>-.57&&h<.13&&a*a+f*f+(1.04-h)*(1.04-h)<1.87*1.87;
    }
    void step(Boat b,Paddle p,double dt,double strength){
        age+=dt;
        if(!possible(b)){
            slip(p);
            return;
        }
        follow(b,p);
        if(age<TAKE)return;
        if(!holding){
            // No spring preload created by movement during the reach.
            holding=true;
            restX=localX(b);restY=localY(b);restZ=localZ(b);
        }
        double limit=(branch?285:325)*strength;
        double demand=b.gripForce(seat,px,py,pz,b.worldX(restX,restY,restZ),
            b.worldY(restX,restY,restZ),b.worldZ(restX,restY,restZ),limit,dt);
        load=min(1,demand/limit);
        // Brief shocks are absorbed by the arms, sustained overload pulls
        // the blade free or opens the hand. No automatic re-grab.
        overload=max(0,overload+dt*min(3,demand/limit-1));
        if(overload>.63)slip(p);
    }
    private void slip(Paddle p){
        p.plant(false);
        notice=1.15;
    }

    void snapshot(Snapshot s){
        notice=s.d(notice); px=s.d(px); py=s.d(py); pz=s.d(pz); rootX=s.d(rootX); rootY=s.d(rootY);
        rootZ=s.d(rootZ); score=s.d(score); restX=s.d(restX); restY=s.d(restY); restZ=s.d(restZ);
        age=s.d(age); overload=s.d(overload); load=s.d(load); reach=s.d(reach); fromX=s.d(fromX);
        fromY=s.d(fromY); fromZ=s.d(fromZ); fromTurn=s.d(fromTurn);
        active=s.b(active); branch=s.b(branch); holding=s.b(holding);
    }
}
