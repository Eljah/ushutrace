package ru.eljah.ushu;

import static java.lang.Math.*;
import static ru.eljah.ushu.RiverView.noise;

/** A willow leaning over one bank, or two crowns meeting over the river.
 * The main limb stays high. The curled tips trace the collision envelope. */
final class BrushArt {
    private final RiverView v;
    private final Paint p;
    private final MayBanks banks;
    final Brush.Zone zone=new Brush.Zone();
    BrushArt(RiverView view,MayBanks banks){v=view;p=view.p;this.banks=banks;}
    private double east(double u,double d){return zone.e+zone.cs*u+zone.sn*d;}
    private double north(double u,double d){return zone.n-zone.sn*u+zone.cs*d;}
    private double x(double u,double d,double z){return v.x(east(u,d),north(u,d),z);}
    private double y(double u,double d,double z){return v.y(east(u,d),north(u,d),z);}
    private double k(double u,double z){return v.k(east(u,0),north(u,0),z);}
    private void limb(double a,double h,double b,double z,double size,double fade){
        double w=max(1,k(a,h)*size);
        double x=x(a,0,h),y=y(a,0,h),u=x(b,0,z),v=y(b,0,z);
        p.line(x,y,u,v,w,0x453827,fade);
        p.line(x,y+w*.1,u,v+w*.10,w*.68,0x896d3b,fade);
        if(w>3)p.line(x,y+w*.28,u,v+w*.28,w*.15,0xe8bb6d,fade);
    }
    private static double branch(double t,int side){
        return 2.27+(.54+.14*side)*sin(t*3.22)+.09*sin(t*10.4+side);
    }
    void willow(int side,double lo,double hi){
        if(zone.side!=0&&zone.side!=side)return;
        double root=side<0?zone.left:zone.right;
        double tip=zone.side==0?(zone.left+zone.right)*.5:side<0?zone.right:zone.left;
        double distance=abs(zone.s-v.race.station);
        double alpha=.42+.58*BankProfile.smooth(1,4,distance);
        if(root>=lo&&root<=hi){
            limb(root+side*.54,.06,root+side*.27,1.71,.34,alpha);
            limb(root+side*.27,1.71,root,branch(0,side),.27,alpha);
            limb(root+side*.27,1.71,root-side*1.58,branch(.35,side),.13,alpha);
        }
        int count=(int)ceil(abs(root-tip)*3.6);
        // Group the bark and the cutouts into two batches. The willow
        // shoots use the same atlas and sun colour as the trees on shore.
        for(int pass=0;pass<=1;pass++)for(int j=0;j<count;j++){
            double t=j/(double)count,r=(j+1.)/count;
            double a=root+(tip-root)*t,b=root+(tip-root)*r;
            if(b<lo||b>hi)continue;
            double h=branch(r,side),pixels=k(b,h);
            int seed=(int)zone.s+side*j*137;
            double wind=.063*sin(v.now*1.6+b*.93);
            double stretch=Brush.CLEARANCE+.26*noise(seed+13);
            double sway=wind+.32*noise(seed+96)-.16;
            double d=.43*(noise(seed)-.5);
            double x=x(b,0,h),y=y(b,0,h);
            double tx=x(b+sway,d,stretch),ty=y(b+sway,d,stretch);
            if(pass==0){
                limb(a,branch(t,side),b,h,.246-.194*t,alpha);
                double mx=x(b+sway*.33,.5*d,(h+stretch)*.5);
                double my=y(b+sway*.33,.5*d,(h+stretch)*.5);
                p.line(x,y,mx,my,max(.7,pixels*.021),0x56432c,.95*alpha);
                p.line(mx,my,tx,ty,max(.6,pixels*.015),0x765531,.86*alpha);
                if((j&1)==0)p.oval(tx,ty,.025*pixels,.05*pixels,0xb69e57,alpha);
            }else{
                double amount=noise(seed+71);
                float tint=Paint.pack(Paint.mix(0xacc48a,0xffeca6,amount),alpha);
                banks.spray(4,x,y,tx-x,ty-y,(.54+.40*amount)*pixels,tint);
                if((j&1)==0){
                    double u=(.48+.5*amount)*pixels;
                    banks.spray(4,x,y,-side*u,(.71-noise(seed-76))*pixels,u*.87,tint);
                }
                if(pixels>22){
                    double factor=.5+.26*amount;
                    banks.spray(3,x,y,(tx-x)+.25*pixels,(ty-y)*factor,.49*pixels,tint);
                }
            }
        }
    }
}
