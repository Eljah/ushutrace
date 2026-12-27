package ru.eljah.ushu;

import static java.lang.Math.*;

/** One pointer, including its own snapshot of the water plane at touch-down. */
final class StrokeGesture {
    static final int SIZE=96;
    final double[] x=new double[SIZE],y=new double[SIZE];
    private final double[] across=new double[SIZE],along=new double[SIZE];
    final double[] outward=new double[SIZE],forward=new double[SIZE];
    int target=-1,n;
    double began;
    private boolean water;
    private double mid,base,zoom,camera,sn,cs,tap;
    private int head;

    // The three explicit command pads have fixed targets, even when dragged.
    void begin(int target,double a,double b,double clock){
        water=false;
        this.target=target;
        tap=14;
        n=0;
        began=clock;
        add(a,b);
    }

    void beginWater(double a,double b,double clock,double mid,double base,double zoom,
                    double camera,double angle,double[] headX,double[] headY){
        water=true;
        this.mid=mid;this.base=base;this.zoom=zoom;this.camera=camera;
        sn=sin(angle);cs=cos(angle);
        tap=max(5,min(12,.14*zoom));
        head=-1;
        double best=.16*zoom*zoom;
        for(int i=0;i<6;i++){
            double dx=headX[i]-a,dy=headY[i]-b,d=dx*dx+dy*dy;
            if(d<best){best=d;head=i;}
        }
        n=0;
        began=clock;
        add(a,b);
    }

    void add(double a,double b){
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
            double v=(b-base)/(.65*zoom);
            double scale=1/max(.25,1-.061*v);
            double forward=v*scale,right=camera+(a-mid)*scale/zoom;
            across[n]=right*cs-forward*sn;
            along[n]=forward*cs+right*sn;
        }else{
            across[n]=a/134.;
            along[n]=b/76.;
        }
        n++;
        if(water)target=pick();
    }

    // Selection follows the whole trace, including sparse touch events. A single
    // swipe down the outside of a tube can start right beside the bow paddler.
    private int pick(){
        if(n==1&&head>=0)return head;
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
        boolean local=high-low<=1.75;
        if(local&&head>=0&&abs(across[0])<1.35)return head;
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
        double length=0,minY=along[0],maxY=along[0],span=0;
        for(int i=1;i<n;i++){
            double a=x[i]-x[i-1],b=y[i]-y[i-1];
            length+=sqrt(a*a+b*b);
            minY=min(minY,along[i]);maxY=max(maxY,along[i]);
            span=max(span,abs(across[i]-across[0]));
        }
        if(length<tap)race.command(water&&head>=0?head:target,false);
        else{
            double duration=max(.01,clock-began);
            double scale=1.88/max(1.88,maxY-minY);
            double lateral=water?min(scale,.31/max(.31,span)):1;
            for(int i=0;i<n;i++)forward[i]=(along[i]-.5*(minY+maxY))*scale;
            for(int seat=0;seat<6;seat++)if(Race.includes(target,seat)){
                double side=(seat&1)==0?-1:1;
                for(int i=0;i<n;i++)outward[i]=.66+side*(across[i]-across[0])*lateral;
                race.gesture(seat,outward,forward,n,duration);
            }
        }
        target=-1;
    }
}
