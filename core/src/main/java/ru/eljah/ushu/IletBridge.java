package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** The two Ilet crossings. For sources and modelled dimensions see docs/ilet-bridges.md. */
final class IletBridge {
    static final double RAIL=146997.443;
    final double s,lo,hi,radius;
    private final double l,r,e,n,sn,cs,half,z;
    private final boolean road;
    private final GeoRiver f;

    IletBridge(GeoRiver river,boolean road){
        f=river;
        this.road=road;
        s=(road?GeoRiver.FINISH:RAIL)-f.origin();
        l=f.left(s)-6;r=f.right(s)+6;
        sn=sin(f.direction(s));cs=cos(f.direction(s));
        e=f.east(0,s);n=f.north(0,s);
        // Same centres and collision radii as the hydraulic and game grids.
        double inset=f.width(s)*(road?.22:.20);
        lo=f.left(s)+inset;hi=f.right(s)-inset;
        radius=road?.60:.50;
        half=road?5.65:2.48;
        z=road?5.7:4.75;
    }

    private double x(RiverView v,double d,double a,double h){return v.x(e+d*cs+a*sn,n-d*sn+a*cs,h);}
    private double y(RiverView v,double d,double a,double h){return v.y(e+d*cs+a*sn,n-d*sn+a*cs,h);}
    private void bar(RiverView v,double d,double z,double u,double h,double along,double w,int rgb,double alpha){
        double k=v.k(e+d*cs+along*sn,n-d*sn+along*cs,z);
        double k2=v.k(e+u*cs+along*sn,n-u*sn+along*cs,h);
        v.p.line(x(v,d,along,z),y(v,d,along,z),x(v,u,along,h),y(v,u,along,h),
                max(.55,w*(k+k2)*.5),rgb,alpha);
    }
    // Horizontal surfaces and vertical webs use projected corners so even a
    // long girder stays attached to the deck when seen at an oblique angle.
    private void slab(RiverView v,double a,double b,double back,double front,double h,int color,double alpha){
        v.p.quad(x(v,a,back,h),y(v,a,back,h),x(v,b,back,h),y(v,b,back,h),
            x(v,b,front,h),y(v,b,front,h),x(v,a,front,h),y(v,a,front,h),color,alpha);
    }
    private void face(RiverView v,double a,double b,double d,double low,double high,int color,double alpha){
        v.p.quad(x(v,a,d,low),y(v,a,d,low),x(v,b,d,low),y(v,b,d,low),
            x(v,b,d,high),y(v,b,d,high),x(v,a,d,high),y(v,a,d,high),color,alpha);
    }
    private void pier(RiverView v,double d,double alpha){
        double k=v.k(f.east(d,s),f.north(d,s),0),w=radius,h=z-(road?1.18:1.46);
        v.p.oval(x(v,d,0,0),y(v,d,0,0),k*(w+.26),k*.34,0x292723,.65*alpha);
        v.p.oval(x(v,d,-w*.55,0),y(v,d,-w*.55,0),k*(w+.18),k*.16,0xf2e9d4,.58*alpha);
        face(v,d-w,d+w,0,0,h,road?0x868277:0xb5a697,alpha);
        face(v,d-w,d-.3*w,0,.16,h-.32,road?0xbab7a9:0xe4d7bb,.95*alpha);
        face(v,d+.45*w,d+w,0,0,h,0x484641,.78*alpha);
        if(!road){
            for(int row=1;row<7;row++){
                double top=row*.44,u=d+((row&1)==1?.21:-.17);
                bar(v,d-w,top,d+w,top,0,.035,0x413532,.6*alpha);
                bar(v,u,top-.44,u,top,0,.024,0x544439,.55*alpha);
            }
        }
        face(v,d-w,d+w,0,0,.33,0x443a31,.78*alpha);
        face(v,d-w,d+w,0,h-.4,h,0x292c2b,.6*alpha);
        face(v,d-1.12,d+1.12,-.12,h,h+.26,0x524f46,alpha);
        bar(v,d-1.12,h+.2,d+1.12,h+.2,-.12,.1,0xb1ad9f,alpha);
    }

    private void railSide(RiverView v,double side,double alpha){
        double a=side*half,web=side*1.42;
        if(side<0){
            // Rust-red plate girders under the track. The refuge platforms
            // above the piers break the continuous line of the handrail.
            face(v,l,r,web,z-1.25,z-.19,0xad5741,alpha);
            bar(v,l,z-1.25,r,z-1.25,web,.095,0x452820,alpha);
            bar(v,l,z-1.18,r,z-1.18,web,.058,0xe3946b,alpha);
            for(int span=0;span<3;span++){
                double from=span==0?l:span==1?lo:hi,to=span==0?lo:span==1?hi:r;
                int count=(int)ceil((to-from)/1.85);
                for(int j=0;j<count;j++){
                    double d=from+j*(to-from)/count;
                    face(v,d,d+.09,web,z-1.19,z-.23,0x6f332b,alpha);
                    bar(v,d+.1,z-1.16,d+.1,z-.25,web,.04,0xf3a477,.87*alpha);
                    bar(v,d,z-.62,d+.32,z-.22,web,.075,0x633227,alpha);
                }
            }
            face(v,l,r,web,z-.52,z-.2,0x51241f,.63*alpha);
            face(v,l,r,a,z-.24,z,0x522f27,alpha);
        }
        for(double d=l;d<r;d+=1.85)bar(v,d,z,d,z+.88,a,.054,0x5d5147,alpha);
        bar(v,l,z+.42,r,z+.42,a,.05,0xbdafa1,alpha);
        bar(v,l,z+.86,r,z+.86,a,.075,0xe1cfaa,alpha);
        bar(v,l,z+.04,r,z+.04,a,.08,0x9e5640,alpha);
        for(int i=0;i<2;i++){
            double d=i==0?lo:hi,u=a+side*.72;
            slab(v,d-.92,d+.92,a,u,z,0x715648,alpha);
            face(v,d-.92,d+.92,u,z-.17,z,0x482e28,alpha);
            for(int j=-1;j<=1;j++)bar(v,d+j*.88,z,d+j*.88,z+.91,u,.06,0x7f6151,alpha);
            bar(v,d-.92,z+.88,d+.92,z+.88,u,.075,0xe6d5b5,alpha);
            face(v,d-.8,d-.28,u,z+.09,z+.79,0xb02f29,alpha);
            bar(v,d-.77,z+.57,d-.31,z+.57,u,.06,0xe6ae82,alpha);
        }
    }
    private void track(RiverView v,double alpha){
        slab(v,l,r,-half,half,z,0x3b302b,alpha);
        for(double d=l;d<r-.28;d+=.59)
            slab(v,d,d+.27,-1.41,1.41,z+.025,0x89614c,alpha);
        for(int sign=-1;sign<=1;sign+=2){
            // One track. Gauge is measured between the inside edges.
            double rail=sign*.795;
            bar(v,l,z+.08,r,z+.08,rail,.17,0x382d2a,alpha);
            bar(v,l,z+.15,r,z+.15,rail,.07,0xebdace,alpha);
            slab(v,l,r,sign*1.49,sign*2.32,z+.045,0x806d5d,alpha);
            bar(v,l,z+.08,r,z+.08,sign*1.67,.065,0xc69e7e,.7*alpha);
        }
    }

    private void roadSide(RiverView v,double side,double alpha){
        double a=side*half;
        if(side<0){
            face(v,l,r,a+.8,z-1.01,z-.27,0x625f57,alpha);
            bar(v,l,z-1.03,r,z-1.03,a+.8,.1,0x3f403c,alpha);
            face(v,l,r,a,z-.37,z+.13,0xb3b1a3,alpha);
            bar(v,l,z-.36,r,z-.36,a,.06,0x827e72,alpha);
            for(int i=0;i<2;i++){
                double d=i==0?lo:hi;
                face(v,d-.06,d+.06,a,z-.37,z+.13,0x565655,alpha);
            }
        }
        for(double d=l;d<r;d+=2.08){
            bar(v,d,z+.14,d,z+1.04,a,.07,0x575e5b,alpha);
            bar(v,d,z,d,z+.66,a*.79,.11,0x474c4b,alpha);
        }
        bar(v,l,z+.52,r,z+.52,a,.055,0x8d9792,alpha);
        bar(v,l,z+1.02,r,z+1.02,a,.10,0xd4cec0,alpha);
        face(v,l,r,a*.79,z+.36,z+.68,0x939895,alpha);
        bar(v,l,z+.66,r,z+.66,a*.79,.07,0xe3dfd0,alpha);
    }
    private void asphalt(RiverView v,double alpha){
        slab(v,l,r,-half,half,z,0x565657,alpha);
        for(int side=-1;side<=1;side+=2){
            double a=side*half;
            slab(v,l,r,a*.79,a,z+.14,0xa9a696,alpha);
            bar(v,l,z+.01,r,z+.01,side*3.68,.14,0xe8e5d9,alpha);
            for(int wheel=-1;wheel<=1;wheel+=2)
                slab(v,l,r,side*1.86+wheel*.8-.24,side*1.86+wheel*.8+.24,z+.01,0x31363c,.17*alpha);
        }
        bar(v,l,z+.02,r,z+.02,0,.13,0xe8e5d9,alpha);
    }

    void draw(RiverView v,boolean front){
        double ahead=s-v.race.station;
        if(ahead>95||ahead< -19||front!=(ahead<=half+2))return;
        if(ahead>32&&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,lo,s)
                &&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,hi,s))return;
        double alpha=1-BankProfile.smooth(78,95,ahead);
        // Keep the cockpit visible under the span. Avoid stacking many
        // translucent sleepers and shadows over the crew in the front pass.
        double detail=BankProfile.smooth(half,half+6,abs(ahead));
        if(!front)slab(v,l,r,-half,half,0,0x232822,.27*alpha);
        pier(v,lo,alpha);pier(v,hi,alpha);
        alpha*=.115+.885*detail;
        if(road){
            roadSide(v,1,alpha);
            asphalt(v,alpha);
            roadSide(v,-1,alpha);
        }else{
            railSide(v,1,alpha);
            track(v,alpha);
            railSide(v,-1,alpha);
        }
    }
}
