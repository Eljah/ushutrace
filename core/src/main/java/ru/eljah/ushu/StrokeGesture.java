package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.StrokeLimits;
import ru.eljah.ushu.sim.LoadPlan;
import static java.lang.Math.*;

/** One pointer, including its own snapshot of the water plane at touch-down. */
final class StrokeGesture {
    static final int SIZE=96;
    static final double PAD_TAP=14, PAD_PIXELS_PER_METRE=76;
    final double[] x=new double[SIZE],y=new double[SIZE];
    private final double[] across=new double[SIZE],along=new double[SIZE];
    final double[] outward=new double[SIZE],forward=new double[SIZE];
    int target=-1,n;
    double began;
    private boolean water,dragged;
    private double mid,base,zoom,camera,lens,pitch,sn,cs,tap;
    private int person,stern;

    // The three explicit command pads have fixed targets, even when dragged.
    void begin(int target,double a,double b,double clock){
        water=false;
        dragged=false;
        this.target=target;
        tap=PAD_TAP;
        n=0;
        began=clock;
        add(a,b);
    }

    void beginWater(double a,double b,double clock,double mid,double base,double zoom,
                    double camera,double angle,double lens,double pitch,double lift,double heightLens,
                    double[] headX,double[] headY){
        water=true;
        dragged=false;
        this.lens=lens;this.pitch=pitch;
        this.mid=mid;this.base=base;this.zoom=zoom;this.camera=camera;
        sn=sin(angle);cs=cos(angle);
        tap=max(5,min(12,.14*zoom));
        person=-1;
        // A tap on the life vest belongs to the same paddler as a tap on the head.
        // Use a capsule from the animated head to the projected seat. Give a direct
        // hit on the head priority when two paddlers overlap in the view.
        double best=1;
        for(int i=0;i<6;i++){
            double d=Boat.seatX(i),s=Boat.seatY(i),f=s*cs-d*sn;
            double k=zoom/(1+lens*f-heightLens*LoadPlan.PELVIS);
            double hx=headX[i],hy=headY[i],dx=a-hx,dy=b-hy;
            double u=mid+(d*cs+s*sn-camera)*k-hx,v=base+(pitch*f+lift*LoadPlan.PELVIS)*k-hy;
            double t=max(0,min(1,(dx*u+dy*v)/max(1,u*u+v*v)));
            double score=(dx*dx+dy*dy)/(.16*zoom*zoom);
            dx-=u*t;dy-=v*t;
            score=min(score,.15+.85*(dx*dx+dy*dy)/(.0625*k*k));
            if(score<best){best=score;person=i;}
        }
        n=0;
        began=clock;
        add(a,b);
    }

    void add(double a,double b){
        // Record the largest excursion, not cumulative finger jitter. Once a
        // swipe starts it stays a swipe even if it loops back to the origin.
        if(n>0&&!dragged){
            double dx=a-x[0],dy=b-y[0];
            dragged=dx*dx+dy*dy>=tap*tap;
        }
        if(n>0 && abs(x[n-1]-a)+abs(y[n-1]-b)<2)return;
        if(n==SIZE){
            for(int i=1;i<SIZE/2;i++){
                x[i]=x[2*i];y[i]=y[2*i];across[i]=across[2*i];along[i]=along[2*i];
            }
            n=SIZE/2;
        }
        x[n]=a;y[n]=b;
        if(water){
            // Inverse of RiverView.x/y at z=0, then rotate into the boat frame.
            // Freeze the lens so panning/turning during a stroke adds no blade velocity.
            double v=(b-base)/(pitch*zoom);
            double scale=1/max(.25,1-lens*v);
            double forward=v*scale,right=camera+(a-mid)*scale/zoom;
            across[n]=right*cs-forward*sn;
            along[n]=forward*cs+right*sn;
            if(n==0){
                stern=person<0?sternSeat():-1;
                if(stern>=0||person>=0)tap=max(10,min(14,.16*zoom));
            }
        }else{
            across[n]=a/134.;
            along[n]=b/PAD_PIXELS_PER_METRE;
        }
        n++;
        if(water)target=pick();
    }

    // Extending away from one end of the boat is a reach by the end paddler.
    // Crossing the middle pair is a different gesture, even with the same length.
    private static boolean endReach(double low,double high){
        return (high>2.10 && low>=.35)||(low< -2.10 && high<=-.35);
    }

    private boolean reachFromPerson(double low,double high){
        // In an end-on view a paddler's head can project onto the water beside
        // the middle pair. Keep that paddler if the drag exits past their own tip.
        if(person<0||n<2||across[n-1]*Boat.seatX(person)<=0)return false;
        double end=signum(Boat.seatY(person));
        return end*along[n-1]>2.4&&(end>0?low>=-.5:high<=.5);
    }

    // Only a tap can turn that water patch into a rudder command. Keep
    // the centre aisle clear and use the boat axes frozen at touch-down.
    private int sternSeat(){
        double x=abs(across[0]),behind=Boat.seatY(4)-along[0];
        if(behind<0||behind>3.4||x>2.35)return -1;
        if(x<(behind<1.05?.58:.25))return -1;
        return across[0]<0?4:5;
    }

    boolean plantTap(){return water&&!dragged&&person>=0;}
    boolean rudderTap(){return water&&!dragged&&stern>=0;}

    // Selection follows the whole trace, including sparse touch events. A single
    // swipe down the outside of a tube can start right beside the bow paddler.
    private int pick(){
        if(!dragged&&person>=0)return person;
        if(rudderTap())return stern;
        double low=along[0],high=low,loX=across[0],hiX=loX,length=0,sum=0;
        for(int i=1;i<n;i++){
            double dx=across[i]-across[i-1],dy=along[i]-along[i-1];
            double ds=sqrt(dx*dx+dy*dy);
            length+=ds;sum+=ds*.5*(across[i-1]+across[i]);
            low=min(low,along[i]);high=max(high,along[i]);
            loX=min(loX,across[i]);hiX=max(hiX,across[i]);
        }
        double lateral=length==0?across[0]:sum/length;
        boolean inside=low<=2.4&&high>=-2.4&&loX>=-.58&&hiX<=.58;
        if(inside)return 8;
        if(reachFromPerson(low,high))return person;
        if(endReach(low,high)&&loX<=2.55&&hiX>=-2.55){
            // A sweep can begin exactly on the axis in front of the bow.
            // Select by the side it reaches, regardless of sampling density.
            // A straight fore-aft drag may have loX == hiX on the port side.
            int side=loX+hiX<0?0:1;
            return (low>0?0:4)+side;
        }
        boolean local=high-low<=StrokeLimits.CENTRE_LENGTH+1e-9;
        if(local&&person>=0&&abs(across[0])<1.35)return person;
        int side=lateral<0?0:1;
        // A short trace in the water beside a seat, including the blade path.
        double centre=(low+high)*.5;
        if(local&&abs(lateral)<=2.55&&abs(centre)<=2.10){
            int row=centre>.675?0:centre<-.675?2:1;
            return row*2+side;
        }
        return 6+side;
    }

    void release(Race race,double clock){
        if(target<0)return;
        if(!dragged){
            if(plantTap())race.plant(person);
            else if(rudderTap())race.rudder(stern);
            else race.command(target,false);
            target=-1;
            return;
        }
        // All selected seats share elapsed time, even if their paths are mirrored.
        double duration=max(.01,clock-began);
        double minY=along[0],maxY=along[0],span=0;
        for(int i=1;i<n;i++){
            minY=min(minY,along[i]);maxY=max(maxY,along[i]);
            span=max(span,abs(across[i]-across[0]));
        }
        if(water&&target<6&&(endReach(minY,maxY)||reachFromPerson(minY,maxY))){
            // Unlike a command repeated by several seats, a sweep has an actual
            // catch point beyond the hull. Retain it in metres relative to the
            // selected seat. Compress only the part drawn beyond arm's reach.
            double side=(target&1)==0?-1:1,seat=Boat.seatY(target);
            double scale=StrokeLimits.TIP_REACH/max(StrokeLimits.TIP_REACH,max(abs(maxY-seat),abs(minY-seat)));
            for(int i=0;i<n;i++){
                forward[i]=(along[i]-seat)*scale;
                outward[i]=side*(across[i]-Boat.seatX(target));
            }
            race.gesture(target,outward,forward,n,duration);
        }
        else{
            double extent=maxY-minY;
            for(int seat=0;seat<6;seat++)if(Race.includes(target,seat)){
                double limit=StrokeLimits.maxLength(seat);
                double scale=limit/max(limit,extent);
                double centre=StrokeLimits.centre(seat,extent*scale);
                double lateral=water?min(scale,.31/max(.31,span)):1;
                double side=(seat&1)==0?-1:1;
                for(int i=0;i<n;i++){
                    forward[i]=centre+(along[i]-.5*(minY+maxY))*scale;
                    outward[i]=StrokeLimits.OUTBOARD+side*(across[i]-across[0])*lateral;
                }
                race.gesture(seat,outward,forward,n,duration);
            }
        }
        target=-1;
    }
}
