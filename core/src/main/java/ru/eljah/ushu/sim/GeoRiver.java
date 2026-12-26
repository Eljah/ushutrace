package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** Window on a georeferenced, precomputed solution. Angles clockwise from north.
 *  Hydraulics use chainage and signed distance to the centreline. Dynamics use EN metres. */
public final class GeoRiver implements Flow {
    public static final int START=98710;
    private static final int M=17, STEP=5, PAD=5, ROWS=PAD+131, RECORD=20+6*M;
    private final int origin;
    private final double[] e=new double[ROWS], n=new double[ROWS], w=new double[ROWS],
        l=new double[ROWS],r=new double[ROWS],sn=new double[ROWS],cs=new double[ROWS];
    private final double[] field=new double[3*M*ROWS];
    private double ref, lastEast=Double.NaN,lastNorth, u,v,h;

    public GeoRiver(byte[] a,double wanted){
        if(a.length<16 || i32(a,0)!=0x55534832 || i32(a,8)!=M || i32(a,12)!=STEP ||
            i32(a,4)<ROWS+2 || a.length!=16L+(long)i32(a,4)*RECORD)
            throw new IllegalArgumentException("Bad Yushut survey");
        int first=choose(a,wanted);
        origin=first*STEP;
        double x=f32(a,16+first*RECORD),y=f32(a,20+first*RECORD);
        for(int i=0;i<ROWS;i++){
            int k=16+(first-PAD+i)*RECORD;
            e[i]=smoothed(a,k)-x; n[i]=smoothed(a,k+4)-y;
            w[i]=f32(a,k+8);l[i]=f32(a,k+12);r[i]=f32(a,k+16);
            for(int j=0;j<3*M;j++)field[i*3*M+j]=i16(a,k+20+2*j)*.001;
        }
        for(int i=0;i<ROWS;i++){
            int a0=max(0,i-2),a1=min(ROWS-1,i+2);
            double dx=e[a1]-e[a0],dy=n[a1]-n[a0],norm=sqrt(dx*dx+dy*dy);
            if(norm<.001)throw new IllegalArgumentException("Zero length tangent");
            sn[i]=dx/norm;cs[i]=dy/norm;
        }
    }
    private static double smoothed(byte[] bytes,int pos){
        return (f32(bytes,pos-RECORD)+2*f32(bytes,pos)+f32(bytes,pos+RECORD))*.25;
    }
    private static int i16(byte[] a,int k){return (a[k]&255)|(a[k+1]<<8);}
    private static int i32(byte[] a,int k){return (i16(a,k)&65535)|(i16(a,k+2)<<16);}
    private static double f32(byte[] a,int k){return Float.intBitsToFloat(i32(a,k));}

    /** Nearest contiguous passable reach. O(n) also for requests near the headwaters. */
    private static int choose(byte[] a,double s){
        if(!(s>=0&&s<=1e6))s=START;
        int nearest=-1,run=0,count=i32(a,4);
        for(int i=1;i<count-1;i++){
            if(f32(a,16+i*RECORD+8)>=4)run++;else run=0;
            if(run<ROWS)continue;
            int first=i-ROWS+1+PAD;
            if(nearest<0||abs(first*STEP-s)<abs(nearest*STEP-s))nearest=first;
            if(first*STEP>=s)break;
        }
        if(nearest<0)throw new IllegalArgumentException("No navigable reach");
        return nearest;
    }
    private static double row(double s){return max(0,min(ROWS-1,s/STEP+PAD));}
    private static double interp(double[] a,double s){
        double t=row(s); int i=min(ROWS-2,(int)t);
        return a[i]+(t-i)*(a[i+1]-a[i]);
    }
    public double origin(){return origin;}
    public double distance(double s){return s;}
    public double center(double s){return 0;}
    public double width(double s){return interp(w,s);}
    public double left(double s){return -.5*width(s);}
    public double right(double s){return .5*width(s);}
    public double relief(int side,double s){return interp(side<0?l:r,s);}
    public double direction(double s){return atan2(interp(sn,s),interp(cs,s));}
    public double east(double d,double s){return interp(e,s)+d*cos(direction(s));}
    public double north(double d,double s){return interp(n,s)-d*sin(direction(s));}
    public double offset(double x,double y,double s){
        double t=direction(s);
        return (x-interp(e,s))*cos(t)-(y-interp(n,s))*sin(t);
    }
    /** Limit projection to nearby segments so a neighbouring loop cannot advance the race. */
    public double station(double x,double y,double reference){
        int k=(int)row(reference);
        double minD=Double.MAX_VALUE,result=reference;
        for(int i=max(0,k-2);i<=min(ROWS-2,k+2);i++){
            double a=x-e[i],b=y-n[i],dx=e[i+1]-e[i],dy=n[i+1]-n[i];
            double f=max(0,min(1,(a*dx+b*dy)/max(.000001,dx*dx+dy*dy)));
            a-=f*dx;b-=f*dy;
            double d=a*a+b*b;
            if(d<minD){minD=d;result=(i+f-PAD)*STEP;}
        }
        return result;
    }
    public void locate(double s){ref=s;lastEast=Double.NaN;}
    private double channel(double d,double s,int component){
        double width=width(s);
        if(abs(d)>width*.5+.00001)return 0;
        double t=row(s),c=max(0,min(M-1,(d/width+.5)*M-.5));
        int i=min(ROWS-2,(int)t),j=min(M-2,(int)c),k=(i*M+j)*3+component;
        double y0=field[k]+(c-j)*(field[k+3]-field[k]);
        k+=3*M;
        double y1=field[k]+(c-j)*(field[k+3]-field[k]);
        return y0+(y1-y0)*(t-i);
    }
    public double waterDepth(double d,double s){return channel(d,s,0);}
    public double speed(double d,double s){return channel(d,s,1);}
    public double drift(double d,double s){return channel(d,s,2);}
    private void sample(double x,double y){
        if(x==lastEast&&y==lastNorth)return;
        lastEast=x;lastNorth=y;
        double s=station(x,y,ref),d=offset(x,y,s),t=direction(s);
        double along=speed(d,s),cross=drift(d,s);
        u=sin(t)*along+cos(t)*cross;v=cos(t)*along-sin(t)*cross;h=waterDepth(d,s);
    }
    public double vx(double x,double y){sample(x,y);return u;}
    public double vy(double x,double y){sample(x,y);return v;}
    public double depth(double x,double y){sample(x,y);return h;}
}
