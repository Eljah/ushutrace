package ru.eljah.ushu;

import static java.lang.Math.*;

/** A small articulated silhouette in metres. Both wings are projected in
 * world space, so a turn changes the visible leading edge and near wing. */
final class RavenInk {
    private final RiverView v;
    private final Paint p;
    private final double[] x=new double[12],y=new double[12];
    private double east,north,height,alpha;
    private double re,rn,rz,fe,fn,fz,ue,un,uz;

    RavenInk(RiverView view){v=view;p=view.p;}

    void draw(ShoreLife.Animal a,double opacity){
        RavenFlight f=a.flight;
        double ca=cos(f.heading),sa=sin(f.heading),cb=cos(f.pitch),sb=sin(f.pitch);
        double cr=cos(f.roll),sr=sin(f.roll);
        fe=sa*cb;fn=ca*cb;fz=sb;
        re=ca*cr+sa*sb*sr;rn=-sa*cr+ca*sb*sr;rz=-cb*sr;
        ue=ca*sr-sa*sb*cr;un=-sa*sr-ca*sb*cr;uz=cb*cr;

        east=a.x;north=a.y;alpha=opacity;
        double beat=2*PI*(3.9*a.age+.32*(1-exp(-3*a.age)));
        double flap=1-.93*BankProfile.smooth(1.55,1.96,a.age)
            *(1-BankProfile.smooth(2.52,2.96,a.age));
        height=a.height+.021*flap*cos(beat);
        double root=.13+.84*flap*cos(beat);
        double tip=.04+.94*flap*cos(beat-.72);

        // A pointed tail, with the folded coverts overlapping it.
        point(0,-.038,-.11,0);point(1,.038,-.11,0);
        point(2,.087,-.278,-.012);point(3,-.087,-.278,-.012);
        point(4,0,-RavenFlight.LENGTH*.55,-.024);
        face(0,1,2,3,0x191a24);face(3,2,4,4,0x252635);
        int far=re*sin(v.yaw)+rn*cos(v.yaw)>0?1:-1;
        wing(far,root,tip);
        point(0,-.045,-.18,0);point(1,.045,-.18,0);
        point(2,.077,.09,0);point(3,-.077,.09,0);
        point(4,0,.09,.071);point(5,0,.09,-.083);
        point(6,0,-.17,.048);point(7,0,-.17,-.049);
        face(0,1,2,3,0x191c29);
        face(7,5,4,6,0x191c29);
        int edge=far>0?3:2;
        face(6,4,edge,edge==3?0:1,0x343750);
        point(8,0,RavenFlight.LENGTH*.45,.022);
        point(9,0,.151,.085);point(10,0,.16,-.037);
        face(4,9,10,5,0x181926);
        face(9,8,10,10,0x15161f);
        double k=v.k(east,north,height);
        p.oval(x[9]*.65+x[10]*.35,y[9]*.65+y[10]*.35,.073*k,.068*k,0x121522,alpha);
        if(k>42)p.oval(x[9],y[9],.037*k,.018*k,0x494a60,alpha*.83);
        wing(-far,root,tip);
    }

    private void wing(int side,double root,double tip){
        double elbow=.29*cos(root)+.05,up=.29*sin(root);
        double reach=(RavenFlight.SPAN*.5-.34)*cos(tip),rise=(RavenFlight.SPAN*.5-.34)*sin(tip);
        point(0,side*.039,.08,.035);point(1,side*.038,-.10,.038);
        point(2,side*elbow,-.169,up);point(3,side*elbow,.157,up);
        point(4,side*(elbow+reach*.54),.098,up+rise*.54);
        point(5,side*(elbow+reach*.41),-.153,up+rise*.41);
        face(0,1,2,3,0x222433);
        face(3,2,5,4,0x181d2d);
        point(6,side*elbow,.042,up+.016);
        point(7,side*.077,-.023,.053);
        face(0,7,6,3,0x333753);
        face(3,6,4,4,side>0?0x414565:0x383b53);
        point(8,side*(.05+.58*(elbow-.05)),-.185,up*.58);
        face(1,8,2,2,0x1d2032);
        // Spread primaries in a shallow fan. The outer joint trails the elbow.
        for(int i=0;i<5;i++){
            double t=i*.25,r=1-.46*(t-.20)*(t-.20);
            double fore=.104-.049*i,back=.068-.063*i;
            point(6,side*(elbow+reach*.34),fore,up+rise*.34);
            point(7,side*(elbow+reach*.34),fore-.075,up+rise*.34);
            point(8,side*(elbow+reach*r),back-.035,up+rise*r);
            point(9,side*(elbow+reach*r),back,up+rise*r);
            face(6,7,8,9,(i&1)==0?0x171926:0x292d44);
        }
    }
    private void point(int i,double r,double f,double u){
        double e=east+r*re+f*fe+u*ue,n=north+r*rn+f*fn+u*un,z=height+r*rz+f*fz+u*uz;
        x[i]=v.x(e,n,z);y[i]=v.y(e,n,z);
    }
    private void face(int a,int b,int c,int d,int tint){
        p.quad(x[a],y[a],x[b],y[b],x[c],y[c],x[d],y[d],tint,alpha);
    }
}
