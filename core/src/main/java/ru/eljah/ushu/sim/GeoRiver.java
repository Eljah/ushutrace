package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** Window on a georeferenced, precomputed solution. Angles clockwise from north.
 *  Hydraulics use chainage and signed distance to the centreline. Dynamics use EN metres. */
public final class GeoRiver implements Flow {
    public static final int START=98710;
    public static final int EPOCH=144;
    private static final int M=17, STEP=5, PAD=5, ROWS=PAD+131, HEADER=20, RECORD=28+6*M;
    private final int origin;
    private final double[] e=new double[ROWS], n=new double[ROWS], w=new double[ROWS],
        l=new double[ROWS],r=new double[ROWS],sn=new double[ROWS],cs=new double[ROWS],
        leftToe=new double[ROWS],rightToe=new double[ROWS];
    private final double[] field=new double[3*M*ROWS];
    private double ref, lastEast=Double.NaN,lastNorth, u,v,h;

    public GeoRiver(byte[] a,double wanted){
        if(a.length<HEADER || i32(a,0)!=0x55534833 || i32(a,8)!=M || i32(a,12)!=STEP ||
            i32(a,16)!=EPOCH || i32(a,4)<ROWS+2 || a.length!=HEADER+(long)i32(a,4)*RECORD)
            throw new IllegalArgumentException("Bad Yushut survey");
        int first=choose(a,wanted);
        origin=first*STEP;
        double x=f32(a,HEADER+first*RECORD),y=f32(a,HEADER+first*RECORD+4);
        for(int i=0;i<ROWS;i++){
            int k=HEADER+(first-PAD+i)*RECORD;
            e[i]=smoothed(a,k)-x; n[i]=smoothed(a,k+4)-y;
            w[i]=f32(a,k+8);l[i]=f32(a,k+12);r[i]=f32(a,k+16);
            leftToe[i]=f32(a,k+20);rightToe[i]=f32(a,k+24);
            for(int j=0;j<3*M;j++)field[i*3*M+j]=i16(a,k+28+2*j)*.001;
            for(int j=0;j<M;j++){
                int cell=(i*M+j)*3;
                if(field[cell]==0){
                    // Preserve the sign of dry sand through interpolation.
                    field[cell]=-ExposedBed.height((first-PAD+i)*M+j);
                    field[cell+1]=field[cell+2]=0;
                }
            }
        }
        for(int i=0;i<ROWS;i++){
            int a0=max(0,i-2),a1=min(ROWS-1,i+2);
            double dx=e[a1]-e[a0],dy=n[a1]-n[a0],norm=sqrt(dx*dx+dy*dy);
            if(norm<.001)throw new IllegalArgumentException("Zero length tangent");
            sn[i]=dx/norm;cs[i]=dy/norm;
        }
        for(int i=0;i<ROWS-1;i++){
            double dx=e[i+1]-e[i],dy=n[i+1]-n[i];
            double advance=min(dx*sn[i]+dy*cs[i],dx*sn[i+1]+dy*cs[i+1]);
            if(advance<=insideSweep(i)){
                unfold();
                break;
            }
        }
    }

    // For the interpolated tangent T, the Jacobian of (station, offset)
    // changes sign if the inside edge sweeps back faster than the axis
    // advances. In unnormalised coordinates the rotation term is bounded
    // by halfWidth * |sin(turn)| / min|T| = halfWidth * |T1-T0|.
    private double insideSweep(int i){
        double ds=sn[i+1]-sn[i],dc=cs[i+1]-cs[i];
        double[] toe=sn[i+1]*cs[i]-cs[i+1]*sn[i]>0?rightToe:leftToe;
        double edge=max(.5*w[i]+toe[i],.5*w[i+1]+toe[i+1]);
        return edge*sqrt(ds*ds+dc*dc);
    }

    /** Open folded bends in the game mesh once, before placing any timber,
     * banks or boats. Atlas chainage, widths and all hydraulic cells stay fixed. */
    private void unfold(){
        // Distribute excessive turns over neighbouring rows. Use the short
        // arc through south, leaving the entry and exit bearings unchanged.
        final double limit=toRadians(24);
        for(int pass=0;pass<80;pass++){
            boolean changed=false;
            for(int i=0;i<ROWS-1;i++){
                double turn=atan2(sn[i+1]*cs[i]-cs[i+1]*sn[i],sn[i]*sn[i+1]+cs[i]*cs[i+1]);
                double share=.5*(turn-max(-limit,min(limit,turn)));
                if(abs(share)<1e-7)continue;
                double a=atan2(sn[i],cs[i])+share,b=atan2(sn[i+1],cs[i+1])-share;
                sn[i]=sin(a);cs[i]=cos(a);sn[i+1]=sin(b);cs[i+1]=cos(b);
                changed=true;
            }
            if(!changed)break;
        }
        // Keep a margin on the inner bank and limit sideways shear. The
        // two 45-degree projections require forward - |sideways| to exceed
        // the sweep even at the endpoints of the interpolated tangent.
        int count=2*(ROWS-1);
        double[] ux=new double[count],uy=new double[count],target=new double[ROWS-1],dual=new double[count];
        for(int i=0;i<ROWS-1;i++){
            double x=sn[i]+sn[i+1],y=cs[i]+cs[i+1],scale=1/sqrt(2*(x*x+y*y));
            ux[2*i]=(x+y)*scale;uy[2*i]=(y-x)*scale;
            ux[2*i+1]=(x-y)*scale;uy[2*i+1]=(y+x)*scale;
            target[i]=2*scale*(insideSweep(i)+.85);
        }
        // Dual coordinate projection. A quadratic falloff spreads each
        // correction over the adjacent banks without moving distant rows.
        final int span=15;
        for(int pass=0;pass<64;pass++){
            boolean changed=false;
            for(int k=0;k<count;k++){
                int i=k/2;
                double gap=ux[k]*(e[i+1]-e[i])+uy[k]*(n[i+1]-n[i]);
                double add=max(-dual[k],(target[i]-gap)*.5);
                if(abs(add)<1e-7)continue;
                dual[k]+=add;
                changed=true;
                for(int j=0;j<span;j++){
                    double t=1-(double)j/span,v=add*t*t;
                    int a=i-j,b=i+1+j;
                    if(a>=0){e[a]-=v*ux[k];n[a]-=v*uy[k];}
                    if(b<ROWS){e[b]+=v*ux[k];n[b]+=v*uy[k];}
                }
            }
            if(!changed)break;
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
            int k=HEADER+i*RECORD;
            if(f32(a,k+8)+f32(a,k+20)+f32(a,k+24)>=4)run++;else run=0;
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
    // The axis of the game mesh stays at d=0. Only the two outer strips take up bank retreat.
    public double center(double s){return .5*(interp(rightToe,s)-interp(leftToe,s));}
    public double width(double s){return interp(w,s)+interp(leftToe,s)+interp(rightToe,s);}
    public double left(double s){return -.5*interp(w,s)-interp(leftToe,s);}
    public double right(double s){return .5*interp(w,s)+interp(rightToe,s);}
    public double stripCenter(int band,double s){
        double x=(band-M/2)*interp(w,s)/M;
        if(band==0)return x-.5*interp(leftToe,s);
        if(band==M-1)return x+.5*interp(rightToe,s);
        return x;
    }
    /** One-based strip index used by the atlas URL. */
    public int atlasStrip(double d,double s){
        return 1+max(0,min(M-1,(int)((d/interp(w,s)+.5)*M)));
    }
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
        boolean bracketed=false;
        for(int i=max(0,k-2);i<=min(ROWS-2,k+2);i++){
            double a=x-e[i],b=y-n[i],dx=e[i+1]-e[i],dy=n[i+1]-n[i];
            // Invert the interpolated cross sections used by east()/north(). A
            // perpendicular to the polyline alone samples the wrong row on bends.
            double start=a*sn[i]+b*cs[i],end=(a-dx)*sn[i+1]+(b-dy)*cs[i+1],f;
            if((start>=0 && end<=0)||abs(start)<1e-9||abs(end)<1e-9){
                if(!bracketed){minD=Double.MAX_VALUE;bracketed=true;}
                // Along-track projection at f is start+(end-start)*f+q*f*(1-f).
                double q=dx*(sn[i+1]-sn[i])+dy*(cs[i+1]-cs[i]);
                double slope=start-end-q;
                f=abs(start)<1e-9?0:abs(end)<1e-9?1:
                    2*start/(slope+sqrt(max(0,slope*slope+4*q*start)));
                if(!(f>=0&&f<=1))f=max(0,min(1,start/(start-end)));
            }else{
                if(bracketed)continue;
                f=max(0,min(1,(a*dx+b*dy)/max(.000001,dx*dx+dy*dy)));
            }
            a-=f*dx;b-=f*dy;
            // Where neighbouring sections cross, favour continuity along this reach.
            double delta=(i+f-PAD)*STEP-reference;
            double d=bracketed?delta*delta:a*a+b*b;
            if(d<minD){minD=d;result=(i+f-PAD)*STEP;}
        }
        return result;
    }
    public void locate(double s){ref=s;lastEast=Double.NaN;}
    // The atlas stores cell centres. Coordinates -0.5 and M-0.5 are the
    // shorelines. Retreat enlarges the outer cell, including its wet margin.
    private double column(double d,double s){
        double width=interp(w,s),pitch=width/M;
        double c=M/2+d/pitch;
        if(c<1){
            double toe=interp(leftToe,s);
            double edge=(d-(-.5*width-toe))/(pitch+toe)-.5;
            return edge<0?edge:1+(c-1)*pitch/(pitch+.5*toe);
        }
        if(c>M-2){
            double toe=interp(rightToe,s);
            double edge=(.5*width+toe-d)/(pitch+toe)-.5;
            return edge<0?M-1-edge:M-2+(c-(M-2))*pitch/(pitch+.5*toe);
        }
        return c;
    }
    private double channel(double c,double t,int component){
        // Linear reconstruction to dry sand and stationary water at either
        // bank. Preserve every atlas cell centre and both velocity components.
        double scale=1;
        if(c<0){scale=1+2*c;c=0;}
        else if(c>M-1){scale=1-2*(c-(M-1));c=M-1;}
        if(scale< -1e-9)return 0;
        int i=min(ROWS-2,(int)t),j=min(M-2,(int)c),k=(i*M+j)*3+component;
        double y0=field[k]+(c-j)*(field[k+3]-field[k]);
        k+=3*M;
        double y1=field[k]+(c-j)*(field[k+3]-field[k]);
        double value=y0+(y1-y0)*(t-i);
        // A dry half-cell joins the shore at its own height. Wet cells
        // and both velocity components still approach zero at either bank.
        return component==0&&value<0?value:value*max(0,scale);
    }
    public double bed(double d,double s){return -channel(column(d,s),row(s),0);}
    public double waterDepth(double d,double s){return max(0,-bed(d,s));}
    private double current(double d,double s,int component){
        double c=column(d,s),t=row(s);
        return channel(c,t,0)>1e-9?channel(c,t,component):0;
    }
    public double speed(double d,double s){return current(d,s,1);}
    public double drift(double d,double s){return current(d,s,2);}
    private void sample(double x,double y){
        if(x==lastEast&&y==lastNorth)return;
        sampleSection(x,y,station(x,y,ref));
    }
    // A pontoon needs both bank clearance and local flow. Reuse its station
    // only when it came from the same reach hint as depth(), vx() and vy().
    double pontoonOffset(double x,double y,double s,double hint){
        return hint==ref?sampleSection(x,y,s):offset(x,y,s);
    }
    private double sampleSection(double x,double y,double s){
        lastEast=x;lastNorth=y;
        double t=direction(s),east=sin(t),north=cos(t);
        double d=(x-interp(e,s))*north-(y-interp(n,s))*east;
        double c=column(d,s),y0=row(s);
        double along=channel(c,y0,1),cross=channel(c,y0,2);
        h=max(0,channel(c,y0,0));
        u=h>1e-9?east*along+north*cross:0;
        v=h>1e-9?north*along-east*cross:0;
        return d;
    }
    public double vx(double x,double y){sample(x,y);return u;}
    public double vy(double x,double y){sample(x,y);return v;}
    public double depth(double x,double y){sample(x,y);return h;}
}
