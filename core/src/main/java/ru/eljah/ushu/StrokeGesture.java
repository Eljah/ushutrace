package ru.eljah.ushu;

/** A pull towards the player moves the blade aft. Lateral motion follows screen left/right. */
final class StrokeGesture {
    private static final int SIZE=96;
    final double[] x=new double[SIZE],y=new double[SIZE];
    final double[] outward=new double[SIZE],forward=new double[SIZE];
    int target=-1,n;
    double began;
    void begin(int target,double a,double b,double clock){
        this.target=target;
        n=0;
        began=clock;
        add(a,b);
    }
    void add(double a,double b){
        if(n>0 && Math.abs(x[n-1]-a)+Math.abs(y[n-1]-b)<2) return;
        if(n==SIZE){
            for(int i=1;i<SIZE/2;i++){ x[i]=x[2*i]; y[i]=y[2*i]; }
            n=SIZE/2;
        }
        x[n]=a;y[n]=b;n++;
    }
    void release(Race race,double clock){
        if(target<0) return;
        double length=0,minY=y[0],maxY=y[0];
        for(int i=1;i<n;i++){
            double a=x[i]-x[i-1],b=y[i]-y[i-1];
            length+=Math.sqrt(a*a+b*b);minY=Math.min(minY,y[i]);maxY=Math.max(maxY,y[i]);
        }
        if(length<14) race.command(target,false);
        else {
            double duration=clock-began;
            double scale=Math.min(1./76.,1.88/Math.max(1,maxY-minY));
            for(int i=0;i<n;i++) forward[i]=(y[i]-.5*(minY+maxY))*scale;
            for(int seat=0;seat<6;seat++) if(Race.includes(target,seat)){
                for(int i=0;i<n;i++){
                    double side=(seat&1)==0?-1:1;
                    outward[i]=.66+side*(x[i]-x[0])/134.;
                }
                race.boat.stroke(seat,outward,forward,n,Math.max(.01,duration));
            }
        }
        target=-1;
    }
}
