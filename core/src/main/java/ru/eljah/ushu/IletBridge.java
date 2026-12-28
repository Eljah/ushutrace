package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** The railway truss and final road deck share their piers with the hydraulic
 * grid and the hull collision solver. Span details are illustrative. */
final class IletBridge {
    static final double RAIL=146997.443;
    final double s,lo,hi,radius;
    private final double l,r,e,n,sn,cs;
    private final boolean road;
    private final GeoRiver f;

    IletBridge(GeoRiver river,boolean road){
        f=river;
        this.road=road;
        s=(road?GeoRiver.FINISH:RAIL)-f.origin();
        l=f.left(s)-4;r=f.right(s)+4;
        sn=sin(f.direction(s));cs=cos(f.direction(s));
        e=f.east(0,s);n=f.north(0,s);
        double inset=f.width(s)*(road?.22:.20);
        lo=f.left(s)+inset;hi=f.right(s)-inset;
        radius=road?.60:.50;
    }

    private double x(RiverView v,double d,double a,double z){return v.x(e+d*cs+a*sn,n-d*sn+a*cs,z);}
    private double y(RiverView v,double d,double a,double z){return v.y(e+d*cs+a*sn,n-d*sn+a*cs,z);}
    private void bar(RiverView v,double d,double z,double u,double h,double along,double w,int rgb,double alpha){
        double k=v.k(e+d*cs+along*sn,n-d*sn+along*cs,z);
        double k2=v.k(e+u*cs+along*sn,n-u*sn+along*cs,h);
        v.p.line(x(v,d,along,z),y(v,d,along,z),x(v,u,along,h),y(v,u,along,h),
                max(.6,w*(k+k2)*.5),rgb,alpha);
    }
    private void deck(RiverView v,double a,double b,double width,double z,int color,double alpha){
        v.p.quad(x(v,a,-width,z),y(v,a,-width,z),x(v,b,-width,z),y(v,b,-width,z),
            x(v,b,width,z),y(v,b,width,z),x(v,a,width,z),y(v,a,width,z),color,alpha);
    }
    void draw(RiverView v,boolean front){
        double ahead=s-v.race.station,half=road?4.35:2.15;
        if(ahead>95||ahead< -19||front!=(ahead<=half+2))return;
        if(ahead>32&&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,lo,s)
                &&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,hi,s))return;
        double alpha=(.23+.77*BankProfile.smooth(half,half+6,abs(ahead)))*
                (1-BankProfile.smooth(78,95,ahead));
        double z=road?5.7:4.75;
        deck(v,l,r,half,0,0x232822,.27*alpha);
        for(int i=0;i<2;i++){
            double d=i==0?lo:hi,k=v.k(f.east(d,s),f.north(d,s),0);
            v.p.oval(x(v,d,0,0),y(v,d,0,0),k*(radius+.31),k*.30,0xffedcd,.67*alpha);
            bar(v,d,0,d,z-.56,0,radius*2,0x464745,alpha);
            bar(v,d-.28*radius,.4,d-.28*radius,z-.8,0,1.2*radius,0xaca695,alpha);
            bar(v,d-1.3,z-.83,d+1.3,z-.83,0,.47,0x726e63,alpha);
            bar(v,d-1.4,z-.72,d+1.4,z-.72,0,.18,0xbab4a6,alpha);
        }
        for(int side=1;side>=-1;side-=2){
            double a=side*half;
            if(side<0){
                deck(v,l,r,half,z,road?0x636468:0x59453c,alpha);
                if(road){
                    for(double d=l;d<r-2;d+=5)bar(v,d,z+.02,d+2.8,z+.02,0,.14,0xfff1cb,alpha);
                }else{
                    for(int j=-1;j<=1;j+=2)bar(v,l,z+.1,r,z+.1,j*.76,.12,0xd1c0ac,alpha);
                }
            }
            bar(v,l,z-.36,r,z-.36,a,.74,0x33393a,alpha);
            bar(v,l,z-.15,r,z-.15,a,.41,road?0xa7a596:0x657171,alpha);
            bar(v,l,z+.06,r,z+.06,a,.12,0xdfcfb4,alpha);
            if(road){
                for(double d=l;d<r;d+=2.35)bar(v,d,z,d,z+.88,a,.08,0x4a4b4c,alpha);
                bar(v,l,z+.74,r,z+.74,a,.23,0xc9c5b7,alpha);
                bar(v,l,z+.9,r,z+.9,a,.05,0xfff4d8,alpha);
            }else for(int span=0;span<3;span++){
                double left=span==0?l:span==1?lo:hi,right=span==0?lo:span==1?hi:r;
                int steps=2*(int)ceil((right-left)/7);
                double pitch=(right-left)/steps,h=z+3.2;
                for(int j=0;j<steps;j++){
                    double d=left+j*pitch;
                    bar(v,d,j%2==0?z:h,d+pitch,j%2==0?h:z,a,.23,0x354443,alpha);
                    if(j%2!=0)bar(v,d,z,d,h,a,.135,0x758582,alpha);
                }
                bar(v,left+pitch,h,right-pitch,h,a,.32,0x435451,alpha);
                bar(v,left+pitch,h+.15,right-pitch,h+.15,a,.09,0xb4b6a6,alpha);
            }
        }
    }
}
