package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static ru.eljah.ushu.Paint.*;

/** Pinhole camera over the stern side of the course. Painter's order for the two banks. */
final class RiverView {
    final Paint p;
    final Race race;
    Flow r;
    final Boat b;
    final Raft raft;
    ShaderProgram water;
    double camera,base,zoom,now,yaw;
    private double sn,cs;
    boolean close;
    private final float[] waterVertices=new float[20];
    private final double[] moteX=new double[400],moteY=new double[400];

    RiverView(Paint p,Race race,Crew crew){
        this.p=p; this.race=race; r=race.river; b=race.boat;
        raft=new Raft(this,crew);
        water=new ShaderProgram(Gdx.files.internal("assets/water.vert"),Gdx.files.internal("assets/water.frag"));
        if(!water.isCompiled()){
            Gdx.app.error("Water",water.getLog()); water.dispose(); water=null;
        }
        reset();
    }

    void reset(){
        r=race.river;
        yaw=course(race.station);
        for(int i=0;i<moteX.length;i++) resetMote(i,race.station-9+noise(i*883+7)*49);
    }
    void resetMote(int i,double y){
        moteX[i]=r.left(y)+(.035+noise(i+157)*.93)*r.width(y);
        moteY[i]=y;
    }
    static double noise(int n){
        int s=n*747796405+289133645;
        s=((s>>>((s>>>28)+4))^s)*277803737;
        return (((s>>>22)^s)&0xffffff)/16777216.;
    }
    // Rotate the world about the raft. Forward is depth in the camera plane.
    double forward(double e,double n){return (e-b.x)*sn+(n-b.y)*cs;}
    private double lateral(double e,double n){return (e-b.x)*cs-(n-b.y)*sn;}
    double k(double e,double n,double z){ return zoom/Math.max(.33,1+forward(e,n)*.061-z*.053); }
    double x(double e,double n,double z){ return p.w*.5+(lateral(e,n)-camera)*k(e,n,z); }
    double y(double e,double n,double z){ return base+(forward(e,n)*.65+z*.76)*k(e,n,z); }

    private double course(double s){
        // A circular mean stays continuous through the north/south wrap.
        double a=r.direction(s-6),c=r.direction(s),d=r.direction(s+7),e=r.direction(s+14);
        return Math.atan2(Math.sin(a)+3*Math.sin(c)+2*Math.sin(d)+Math.sin(e),
                          Math.cos(a)+3*Math.cos(c)+2*Math.cos(d)+Math.cos(e));
    }

    void draw(double time,double dt){
        now=time;
        double s=race.station;
        double delta=course(s)-yaw;
        if(dt>0) yaw+=Math.atan2(Math.sin(delta),Math.cos(delta))*(1-Math.exp(-4*dt));
        sn=Math.sin(yaw);
        cs=Math.cos(yaw);
        base=p.h*(close?.41:.38);
        zoom=p.h*(close?.128:.082);
        double c=r.center(s+5);
        double look=lateral(r.east(c,s+5),r.north(c,s+5));
        camera=.14*Math.max(-5,Math.min(5,look));
        int foot=(int)Math.floor(s)-13, top=foot+56;
        p.rect(0,0,p.w,p.h,0x537443,1);
        for(int j=foot;j<top;j++) {
            beach(j,-1); beach(j,1);
        }
        // Cover shadows and ground where normals intersect on the inside of bends.
        for (int j=foot;j<top;j++){
            for(int side=-1;side<=1;side+=2){
                double root=edge(side,j)+side*1.9;
                double e=r.east(root,j),n=r.north(root,j),z=slope(side,j)*1.9;
                double a=x(e,n,z),k=k(e,n,z);
                if(a<-k*3||a>p.w+k*3)continue;
                p.oval(a-k*.54,y(e,n,z),k*(1.2+noise(j)),k*.51,0x26382a,.20);
            }
        }
        surface(foot,top);
        motes(dt);
        for(int j=top;j>=foot-3;j--){
            for(int side=-1;side<=1;side+=2) {
                for(int depth=5;depth>=0;depth--) {
                    int seed=j*7919+side*51+depth*267;
                    double yy=j+noise(seed);
                    double dist=.18+depth*2.20+noise(seed+1)*(depth==0?.45:1.65);
                    double xx=(side<0?r.left(yy):r.right(yy))+side*dist;
                    int kind=depth==0?5+(int)(noise(seed+5)*3):(int)(noise(seed+5)*5);
                    if(depth==0 && noise(seed+14)<.28)kind=6;
                    if(depth==1 && noise(seed+8)<.46)kind=3;
                    if(depth>0 && noise(seed+2)<.35 || depth==0 && noise(seed+3)<.22) continue;
                    double hh=depth==0?.46+noise(seed+7)*1.24:3.8+noise(seed+7)*4.2;
                    if(kind==3&&depth==1)hh*=.54;
                    if(kind==4) hh*=.67;
                    tree(xx,yy,dist,hh,kind,side,seed);
                }
            }
        }
        // Keep the next gate readable through branches on a tight bend.
        for(int i=Race.STATIONS.length-1;i>=0;i--){
            int t=Race.STATIONS[i];
            if(t>top||t<foot) continue;
            double a=race.centre(i),d=race.half(i);
            buoy(a-d,t,i,true); buoy(a+d,t,i,false);
        }
        float fog=pack(0xffdaa2,.24),clear=pack(0xffdaa2,0);
        p.gradient(0,p.h*.66,p.w,p.h*.66,p.w,p.h,0,p.h,clear,clear,fog,fog);
        raft.draw();
    }

    private double edge(int side,double s){return side<0?r.left(s):r.right(s);}
    private double slope(int side,double s){
        // DEM heights represent a broad bank. Bound the gradient close to the water.
        return Math.max(.026,Math.min(.31,r.relief(side,s)/30));
    }
    private double sand(int side,double s){
        return (1.68+.58*Math.sin(s*.42)+.27*noise((int)s))*(1.13-slope(side,s)*1.8);
    }
    private void beach(int j,int side){
        double l=edge(side,j),r1=edge(side,j+1),d0=sand(side,j),d1=sand(side,j+1);
        double a=l+side*d0,b=r1+side*d1;
        double h0=slope(side,j)*d0,h1=slope(side,j+1)*d1;
        double e0=r.east(l,j),n0=r.north(l,j),e1=r.east(r1,j+1),n1=r.north(r1,j+1);
        double e2=r.east(a,j),n2=r.north(a,j),e3=r.east(b,j+1),n3=r.north(b,j+1);
        double s=x(e0,n0,0),u=y(e0,n0,0),t=x(e1,n1,0),v=y(e1,n1,0);
        double sx=x(e2,n2,h0),sy=y(e2,n2,h0),tx=x(e3,n3,h1),ty=y(e3,n3,h1);
        double scale=k(e0,n0,0);
        float sand=pack(side==1?0xffce88:0xc69456,1),grass=pack(0x537443,1);
        p.gradient(s,u,sx,sy,tx,ty,t,v,sand,grass,grass,sand);
        p.line(s,u,t,v,scale*.105,0x5d4930,.86);
        if(h0>.15){
            float clay=pack(0xd8905b,.89),ochre=pack(0xffcf8c,.95);
            p.gradient(s,u,t,v,tx,ty,sx,sy,clay,clay,ochre,ochre);
        }
        for(int i=0;i<9;i++){
            int seed=j*213+i*537+side*43;
            double f=noise(seed),w=noise(seed+1)*.68;
            double q=(s+(t-s)*f)*(1-w)+(sx+(tx-sx)*f)*w;
            double z=(u+(v-u)*f)*(1-w)+(sy+(ty-sy)*f)*w;
            p.line(q,z,q+side*noise(seed+2)*.16*scale,z+.65,1+noise(seed+3)*3,0xffeaab,.43);
        }
    }

    // Two strips of projected vertices are shared by adjacent cells.
    private final float[][] strips={new float[85],new float[85]};
    private void waterRow(float[] v,double station){
        double left=r.left(station),width=r.width(station);
        for(int i=0;i<=16;i++){
            int offset=i*5;
            double u=i/16.,wx=left+width*u;
            double e=r.east(wx,station),n=r.north(wx,station);
            v[offset]=(float)x(e,n,0);
            v[offset+1]=(float)y(e,n,0);
            v[offset+2]=Color.toFloatBits((int)(u*255),(int)Math.max(0,Math.min(255,r.waterDepth(wx,station)*145)),
                (int)Math.max(0,Math.min(255,(forward(e,n)+6)*10)),255);
            v[offset+3]=(float)wx;
            v[offset+4]=(float)station;
        }
    }
    private void surface(int foot,int top) {
        if(water!=null){
            p.batch.setShader(water);
            water.setUniformf("clock",(float)now);
        }
        waterRow(strips[foot&1],foot);
        for(int j=foot;j<top;j++) {
            float[] a=strips[j&1],b=strips[(j+1)&1];
            waterRow(b,j+1);
            if(water==null){
                p.quad(a[0],a[1],a[80],a[81],b[80],b[81],b[0],b[1],0x376768,1);
                continue;
            }
            for(int i=0;i<80;i+=5){
                System.arraycopy(a,i,waterVertices,0,10);
                System.arraycopy(b,i+5,waterVertices,10,5);
                System.arraycopy(b,i,waterVertices,15,5);
                p.batch.draw(p.white,waterVertices,0,20,p.indices,0,6);
            }
        }
        if(water!=null) p.batch.setShader(null);
    }
    private void motes(double dt){
        for(int i=0;i<moteX.length;i++){
            double yy=moteY[i],xx=moteX[i];
            if(yy<race.station-9||yy>race.station+40||xx<r.left(yy)||xx>r.right(yy)){
                double d=(yy-race.station+9)%49;
                resetMote(i,race.station-9+(d<0?d+49:d));
                continue;
            }
            double vx=r.drift(xx,yy),vy=r.speed(xx,yy);
            moteX[i]+=vx*dt; moteY[i]+=vy*dt;
            double e=r.east(xx,yy),n=r.north(xx,yy);
            double a=x(e,n,0),s=y(e,n,0),h=k(e,n,0),f=.5+.5*Math.sin(i*43+now*2.3);
            if(a<-10||a>p.w+10||s<0||s>p.h) continue;
            if(i%7==0) p.oval(a,s,h*.054,h*.025,0xffcd66,.86);
            else {
                double u=r.east(xx+vx*.34,yy+vy*.34),v=r.north(xx+vx*.34,yy+vy*.34);
                p.line(a,s,x(u,v,0),y(u,v,0),h*.024,0xe2fff1,.10+.48*f);
            }
        }
    }
    private void tree(double xx,double yy,double dist,double height,int kind,int side,int seed){
        double e=r.east(xx,yy),n=r.north(xx,yy),z=dist*slope(side,yy);
        double h=height*k(e,n,z),w=h*(kind<4?.77:1.22);
        double a=x(e,n,z),s=y(e,n,z);
        if(s>p.h||a<-w||a>p.w+w||s+h<0) return;
        double shade=Math.max(0,Math.min(1,(Math.abs(a-p.w*.5)-p.h*.16)/(p.h*.22)));
        double alpha=kind>=5?1:.11+.89*shade;
        if(s<base&&s+h>base-.22*p.h){
            double clear=(Math.abs(a-p.w*.5)-w*.42)/p.h;
            alpha*=Math.max(0,Math.min(1,(clear-.11)*5));
        }
        if(alpha<.02)return;
        double wind=Math.sin(now*.95+seed)*h*.009;
        int tint=side>0?0xffefc7:0xb3d6c3;
        p.image(p.trees[kind],a+(side>0?-.5:.5)*w+wind,s-.06*h,side*w,h,tint,alpha);
    }
    private void buoy(double wx,double station,int i,boolean left) {
        double e=r.east(wx,station),n=r.north(wx,station);
        double sc=k(e,n,0),a=x(e,n,0),s=y(e,n,0)+Math.sin(now*3+wx)*sc*.026;
        if(s>p.h-145&&Math.abs(a-p.w*.5)<200) sc=Math.min(sc,Math.max(0,(p.h-86-s)/1.8));
        if(sc<4) return;
        int c=i<race.next?0x859897:left?0xff6847:0x76e8ae;
        double d=left?-1:1;
        p.oval(a,s-.07*sc,.34*sc,.12*sc,0x09292e,.55);
        p.line(a,s,a,s+1.75*sc,.065*sc,0xfff2cd,1);
        p.oval(a,s,.25*sc,.14*sc,c,1);
        p.oval(a,s+.09*sc,.16*sc,.066*sc,0xffedca,1);
        double h=s+1.74*sc;
        p.quad(a,h,a+sc*d*.94,h+sc*(.06*Math.sin(now*4)-.25),a,h-.54*sc,a,h,c,1);
        if(i==race.next&&left&&h<p.h-117){
            p.box(a-23,h+4,46,30,13,INK,.92);
            p.mid(""+(i+1),a,h+19,20,IVORY);
        }
    }
    void dispose(){ if(water!=null) water.dispose(); }
}
