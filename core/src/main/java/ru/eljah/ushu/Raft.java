package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static ru.eljah.ushu.Paint.mix;

/** A projected frame, twin tubes and jointed crew. All coordinates are in boat metres. */
final class Raft {
    private final Paint p;
    private final Boat b;
    private final RiverView view;
    private final Crew crew;
    final double[] headX=new double[6],headY=new double[6];
    private final int[] order=new int[6];
    private static final int OUTLINE=0x252938,SKIN=0xf6a465;

    Raft(RiverView view,Crew crew){
        this.view=view; this.crew=crew; p=view.p; b=view.b;
    }
    double x(double a,double f,double z){
        return view.x(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    double y(double a,double f,double z){
        return view.y(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    void bar(double a,double f,double z,double u,double v,double w,double width,int c) {
        double h=view.k(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z))*width;
        double x1=x(a,f,z),y1=y(a,f,z),x2=x(u,v,w),y2=y(u,v,w);
        p.line(x1,y1,x2,y2,h,c,1);
        p.oval(x1,y1,h*.5,h*.5,c,1);
        p.oval(x2,y2,h*.5,h*.5,c,1);
    }
    void bead(double a,double f,double z,double w,double h,int c) {
        double k=view.k(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
        p.oval(x(a,f,z),y(a,f,z),w*k,h*k,c,1);
    }
    void ball(double a,double f,double z,double w,double h,int c) {
        bead(a,f,z,w+.014,h+.014,OUTLINE);
        bead(a,f,z,w,h,mix(c,0x44152a,.33));
        bead(a+.014,f+.015,z+h*.22,w*.91,h*.83,c);
        bead(a+w*.34,f+h*.29,z+h*.47,w*.38,h*.21,mix(c,0xffffc2,.46));
    }
    void draw(){
        for(int side=-1;side<=1;side+=2) {
            double a=side*.89;
            p.line(x(a,1.98,0),y(a,1.98,0),x(a,-2.10,0),y(a,-2.10,0),view.zoom*.79,0x112e33,.56);
            for(int i=0;i<26;i++) {
                double t=(view.now*.85+i/26.)%1;
                double s=a+side*(.29+t*.76+.073*Math.sin(i*27)),v=1.98-6.5*t;
                if(i%3==0){
                    double a1=x(s,v,0),b1=y(s,v,0);
                    p.oval(a1,b1,view.zoom*.049,view.zoom*.024,0xffeed0,(1-t)*.32);
                }
                p.line(x(s,v,0),y(s,v,0),x(s+.042*side,v-.24,0),y(s+.042*side,v-.24,0),
                    view.zoom*(.019+.028*t),0xfffee5,(1-t)*Math.min(1,.11+Math.sqrt(b.vx*b.vx+b.vy*b.vy)*.39));
            }
            tube(a);
        }
        p.quad(x(-.66,1.9,.27),y(-.66,1.9,.27),x(.66,1.9,.27),y(.66,1.9,.27),
            x(.66,-1.88,.27),y(.66,-1.88,.27),x(-.66,-1.88,.27),y(-.66,-1.88,.27),0x253a45,.94);
        for(int side=-1;side<=1;side+=2) {
            double a=.61*side;
            bar(a,-1.9,.39,a,1.93,.39,.078,0x91a9aa);
            bar(a,-1.9,.42,a,1.93,.42,.027,0xf6eed0);
        }
        for(int j=0;j<=3;j++) {
            double f=1.93-j*1.29;
            bar(-.98,f,.46,.98,f,.46,.095,OUTLINE);
            bar(-.98,f,.485,.98,f,.485,.069,0xa4babe);
            bar(-.98,f,.503,.98,f,.503,.027,0xffebc3);
            for(int side=-1;side<=1;side+=2) bead(.88*side,f,.5,.082,.046,OUTLINE);
        }
        for(int i=0;i<3;i++){
            double v=1.29-i*1.29;
            int c=i==1?0x227c85:0x3868ab;
            bar(0,v+.25,.56,0,v-.25,.56,.84,0x162d46);
            bar(0,v+.25,.61,0,v-.25,.61,.75,c);
            bar(.13,v+.28,.81,.13,v-.33,.81,.15,mix(c,0xffedbc,.24));
            for(int side=-1;side<=1;side+=2) {
                bar(-.33,v+side*.23,.76,0,v+side*.23,.94,.047,0xf8b556);
                bar(0,v+side*.23,.94,.33,v+side*.23,.76,.047,0xf8b556);
            }
        }
        // Sort by projected depth: turning broadside also changes which row occludes the others.
        for(int i=0;i<6;i++){
            int j=i;
            while(j>0&&depth(order[j-1])<depth(i)){ order[j]=order[j-1]; j--; }
            order[j]=i;
        }
        for(int i:order) paddler(i);
    }
    double depth(int i){
        double a=Boat.seatX(i),f=Boat.seatY(i);
        return view.forward(b.worldX(a,f,.65),b.worldY(a,f,.65));
    }
    void tube(double a) {
        // Tapered ends, reinforced belt and a narrow strip catching the sun.
        for(int j=0;j<24;j++){
            int id=Math.cos(b.yaw-view.yaw)>0?23-j:j;
            double f=(id-12)*.2,g=f+.2;
            double r1=radius(f),r2=radius(g);
            for(int i=0;i<12;i++) {
                double t=-1.74+i*.29,u=t+.29;
                double s1=a+Math.sin(t)*r1,s2=a+Math.sin(t)*r2;
                double s3=a+Math.sin(u)*r2,s4=a+Math.sin(u)*r1;
                double h1=.14+r1*Math.cos(t),h2=.14+r2*Math.cos(t);
                double h3=.14+r2*Math.cos(u),h4=.14+r1*Math.cos(u);
                double light=.5+.50*Math.cos(t-.33);
                int c=mix(0x7a202d,0xff6229,light);
                if(i==7)c=0xffae53;
                if(i==0||i==11||id==0||id==23)c=OUTLINE;
                if(id==2||id==21)c=mix(c,OUTLINE,.76);
                p.quad(x(s1,f,h1),y(s1,f,h1),x(s2,g,h2),y(s2,g,h2),
                    x(s3,g,h3),y(s3,g,h3),x(s4,f,h4),y(s4,f,h4),c,1);
            }
        }
        bar(a,-2.39,.24,a,-2.36,.25,.096,0xffcf65);
    }
    static double radius(double f){ return .31*Math.sqrt(Math.max(.048,1-Math.pow(f/2.4,8))); }

    void paddler(int i){
        Crew.Friend friend=crew.at(i);
        int id=crew.seats[i];
        double a=Boat.seatX(i),f=Boat.seatY(i),side=a<0?-1:1;
        double u=b.bladeX(i),v=b.bladeY(i),z=b.bladeZ(i);
        double lean=(v-f)*(b.busy(i)?.29:.10);
        double chest=a+side*(b.busy(i)?.105:.048),forward=f+lean;
        double shoulder=.99+.013*Math.sin(view.now*2+i);
        int skin=id==7?0xbd6b48:SKIN;
        for(int sign=-1;sign<=1;sign+=2){
            bar(a+sign*.1,f,.53,a+sign*.17,f+.34,.58,.19,OUTLINE);
            bar(a+sign*.17,f+.34,.58,a+sign*.225,f+.13,.31,.15,0x384454);
        }
        bar(a,f,.64,chest,forward,shoulder,.49,OUTLINE);
        bar(a,f,.66,chest,forward,shoulder,.43,friend.vest);
        bar(a-.21,f-.10,.72,a+.21,f-.10,.72,.052,OUTLINE);
        bar(chest-.2,forward-.14,.92,chest+.2,forward-.14,.92,.047,OUTLINE);
        // Use exactly the same immersed blade centre as the force calculation.
        double topX=chest-side*.14,topY=forward+.23,topZ=1.21;
        // Constrain both grips to the rigid shaft, including during recovery.
        double vx=topX-u,vy=topY-v,vz=topZ-z;
        double norm=Math.sqrt(vx*vx+vy*vy+vz*vz);
        vx/=norm;vy/=norm;vz/=norm;
        topX=u+vx*1.49; topY=v+vy*1.49; topZ=z+vz*1.49;
        double handX=u+vx*.89,handY=v+vy*.89,handZ=z+vz*.89;
        double dx=vx*.255,dy=vy*.255,dz=vz*.255;
        bar(u,v,z,topX,topY,topZ,.064,OUTLINE);
        bar(u,v,z,topX,topY,topZ,.032,0xe0d8bc);
        bar(topX-.066,topY,topZ,topX+.066,topY,topZ,.051,OUTLINE);
        boolean wet=b.worldZ(u,v,z)<0;
        bar(u+dx,v+dy,z+dz,u-dx,v-dy,z-dz,.193,0x563939);
        bar(u+dx,v+dy,z+dz,u-dx,v-dy,z-dz,.151,wet?0xe09b36:0xffcb45);
        if(wet) {
            for(int q=0;q<8;q++){
                double t=(view.now*3+q*.125)%1;
                p.oval(x(u+side*t*.22,v+.25*t,.02),y(u+side*t*.22,v+.25*t,.02),
                    view.zoom*(.16*t+.021),view.zoom*.032,0xfff5dc,(1-t)*.9);
            }
        }
        arm(chest+side*.215,forward,shoulder,handX,handY,handZ,side,friend.coat,skin);
        arm(chest-side*.215,forward,shoulder,topX,topY,topZ,-side,friend.coat,skin);
        double hx=chest+.035*side,hf=forward+.055,hz=shoulder+.265;
        ball(hx,hf,hz,.202,.206,skin);
        int hair=(id==2||id==3||id==6)?0x993d25:0x362331;
        if(Math.cos(b.yaw-view.yaw)>.27){
            bead(hx,hf-.10,hz,.191,.145,hair);
            for(int j=-1;j<=1;j++)bead(hx+.112*j,hf-.138,hz-.048,.066,.079,hair);
        }
        if(id==0||id==2||id==7||id==8){
            double length=id==0?.35:.23;
            bar(hx-side*.05,hf-.08,hz,hx-side*.17,hf-.23,hz-length,.125,id==2?0xa54a27:0x42262b);
        }
        if(id==1||id==2||id==8) bead(hx,hf+.20,hz+.076,.189,.11,friend.hat);
        if(id==5) bead(hx,hf,hz+.06,.29,.20,friend.hat);
        ball(hx,hf,hz+.115,.214,.162,friend.hat);
        if(id==4||id==7) {
            bead(hx,hf,hz+.22,.185,.128,0x472927);
            for(int j=-1;j<=1;j++)bead(hx+.093*j,hf,hz+.28,.073,.077,0x583123);
        }
        if(id==0||id==3||id==6) {
            bead(hx,hf-.084,hz+.075,.216,.065,mix(friend.hat,0x44152a,.19));
            bead(hx,hf-.10,hz+.094,.21,.04,friend.hat);
        }
        if(id==1||id==8)bead(hx,hf,hz+.267,.031,.025,OUTLINE);
        if(Math.cos(b.yaw-view.yaw)<-.34) {
            for(int q=-1;q<=1;q+=2) bead(hx+.078*q,hf+.165,hz-.024,.022,.025,OUTLINE);
        }
        headX[i]=x(hx,hf,hz); headY[i]=y(hx,hf,hz);
    }
    void arm(double a,double f,double h,double u,double v,double z,double side,int coat,int skin) {
        double e=(a+u)*.5+side*.117,g=(f+v)*.5-.10,l=(h+z)*.5-.085;
        bar(a,f,h,e,g,l,.181,OUTLINE);bar(e,g,l,u,v,z,.132,OUTLINE);
        bar(a,f,h,e,g,l,.146,coat);bar(e,g,l,u,v,z,.106,mix(coat,0xffffda,.19));
        bead(u,v,z,.072,.073,skin);
    }
}
