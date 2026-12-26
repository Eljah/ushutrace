package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import static ru.eljah.ushu.Paint.*;

/** Pinhole camera over the stern side of the course. Painter's order for the two banks. */
final class RiverView {
    final Paint p;
    final Race race;
    final River r;
    final Boat b;
    final Raft raft;
    ShaderProgram water;
    double camera,base,zoom,now;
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
        for(int i=0;i<moteX.length;i++) resetMote(i,b.y-6+noise(i*883+7)*40);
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
    double k(double y,double z){ return zoom/Math.max(.33,1+(y-b.y)*.061-z*.053); }
    double x(double x,double y,double z){ return p.w*.5+(x-camera)*k(y,z); }
    double y(double y,double z){ return base+((y-b.y)*.65+z*.76)*k(y,z); }

    void draw(double time,double dt){
        now=time;
        base=p.h*(close?.41:.38);
        zoom=p.h*(close?.128:.089);
        camera=b.x+.14*Math.max(-5,Math.min(5,r.center(b.y+4)-b.x));
        int foot=(int)Math.floor(b.y)-6, top=foot+46;
        p.rect(0,0,p.w,p.h,0x537443,1);
        for(int j=foot;j<top;j++) {
            beach(j,-1); beach(j,1);
        }
        surface(foot,top);
        motes(dt);
        for(int i=Race.STATIONS.length-1;i>=0;i--){
            int t=Race.STATIONS[i];
            if(t>top||t<foot) continue;
            double a=race.centre(i),d=race.half(i);
            buoy(a-d,t,i,true); buoy(a+d,t,i,false);
        }
        // Ground shadows follow the same roots as the billboard trees.
        for (int j=foot;j<top;j++){
            for(int side=-1;side<=1;side+=2){
                double wx=(side<0?r.left(j):r.right(j)),k=k(j,0);
                double a=x(wx+side*1.9,j,0);
                if(a<-k*3||a>p.w+k*3)continue;
                p.oval(a-k*.54,y(j,0),k*(1.2+noise(j)),k*.51,0x26382a,.20);
            }
        }
        for(int j=top;j>=foot-3;j--){
            for(int side=-1;side<=1;side+=2) {
                for(int depth=5;depth>=0;depth--) {
                    int seed=j*7919+side*51+depth*267;
                    double yy=j+noise(seed);
                    double dist=.18+depth*2.20+noise(seed+1)*(depth==0?.45:1.65);
                    double xx=(side<0?r.left(yy):r.right(yy))+side*dist;
                    int kind=depth==0?5+(int)(noise(seed+5)*3.37):(int)(noise(seed+5)*5);
                    if(depth==0 && noise(seed+14)<.28)kind=6;
                    if(depth==1 && noise(seed+8)<.46)kind=3;
                    if(depth>0 && noise(seed+2)<.35 || depth==0 && noise(seed+3)<.22) continue;
                    double hh=depth==0?.46+noise(seed+7)*1.24:3.8+noise(seed+7)*4.2;
                    if(kind==3&&depth==1)hh*=.54;
                    if(kind==4) hh*=.67;
                    tree(xx,yy,hh,kind,side,seed);
                }
            }
        }
        float fog=pack(0xffdaa2,.24),clear=pack(0xffdaa2,0);
        p.gradient(0,p.h*.66,p.w,p.h*.66,p.w,p.h,0,p.h,clear,clear,fog,fog);
        raft.draw();
    }

    private void beach(int j,int side){
        double x0=side<0?r.left(j):r.right(j),x1=side<0?r.left(j+1):r.right(j+1);
        double s=x(x0,j,0),t=x(x1,j+1,0),u=y(j,0),v=y(j+1,0);
        double dx=side*k(j,0)*(1.72+.8*Math.sin(j*.42)+.36*noise(j)),
               dy=side*k(j+1,0)*(1.72+.8*Math.sin((j+1)*.42)+.36*noise(j+1));
        float sand=pack(side==1?0xffce88:0xc69456,1),grass=pack(0x537443,1);
        p.gradient(s,u,s+dx,u,t+dy,v,t,v,sand,grass,grass,sand);
        p.line(s,u,t,v,k(j,0)*.105,0x5d4930,.86);
        double high=Math.max(0,Math.sin(j*.082+side*1.8));
        if(high>0){
            float clay=pack(0xd8905b,.89),ochre=pack(0xffcf8c,.95);
            p.gradient(s+dx*.18,u,t+dy*.18,v,t+dy*.8,v+Math.max(0,Math.sin((j+1)*.082+side*1.8))*k(j+1,0)*.48,
                s+dx*.8,u+high*k(j,0)*.48,clay,clay,ochre,ochre);
        }
        for(int i=0;i<12;i++){
            int seed=j*213+i*537+side*43;
            double f=noise(seed),a=noise(seed+1)*.68;
            double q=s+(t-s)*f+a*dx,l=u+(v-u)*f;
            p.line(q,l,q+side*noise(seed+2)*.16*k(j,0),l+.65,1+noise(seed+3)*3,0xffeaab,.43);
        }
    }

    private void waterVertex(int offset,double u,double station){
        double wx=r.left(station)+r.width(station)*u;
        float[] v=waterVertices;
        v[offset]=(float)x(wx,station,0);
        v[offset+1]=(float)y(station,0);
        v[offset+2]=Color.toFloatBits((int)(u*255),(int)Math.min(255,r.depth(wx,station)*145),
            (int)Math.max(0,Math.min(255,(station-b.y+6)*10)),255);
        v[offset+3]=(float)wx;
        v[offset+4]=(float)station;
    }
    private void surface(int foot,int top) {
        if(water!=null){
            p.batch.setShader(water);
            water.setUniformf("clock",(float)now);
        }
        for(int j=foot;j<top;j++) {
            if(water==null){
                p.quad(x(r.left(j),j,0),y(j,0),x(r.right(j),j,0),y(j,0),
                    x(r.right(j+1),j+1,0),y(j+1,0),x(r.left(j+1),j+1,0),y(j+1,0),0x376768,1);
                continue;
            }
            for(int i=0;i<16;i++){
                waterVertex(0,i/16.,j);waterVertex(5,(i+1)/16.,j);
                waterVertex(10,(i+1)/16.,j+1);waterVertex(15,i/16.,j+1);
                p.batch.draw(p.white,waterVertices,0,20,p.indices,0,6);
            }
        }
        if(water!=null) p.batch.setShader(null);
    }
    private void motes(double dt){
        for(int i=0;i<moteX.length;i++){
            double yy=moteY[i],xx=moteX[i];
            if(yy<b.y-6||yy>b.y+34||xx<r.left(yy)||xx>r.right(yy)){
                resetMote(i,b.y-6+(yy-b.y+46)%40);
                continue;
            }
            double vx=r.vx(xx,yy),vy=r.vy(xx,yy);
            moteX[i]+=vx*dt; moteY[i]+=vy*dt;
            double a=x(xx,yy,0),s=y(yy,0),h=k(yy,0),f=.5+.5*Math.sin(i*43+now*2.3);
            if(a<-10||a>p.w+10) continue;
            if(i%7==0) p.oval(a,s,h*.054,h*.025,0xffcd66,.86);
            else p.line(a,s,x(xx+vx*.34,yy+vy*.34,0),y(yy+vy*.34,0),h*.024,0xe2fff1,.10+.48*f);
        }
    }
    private void tree(double xx,double yy,double height,int kind,int side,int seed){
        double h=height*k(yy,0),w=h*(kind<4?.77:1.22);
        double a=x(xx,yy,0),s=y(yy,0);
        if(s>p.h||a<-w||a>p.w+w||s+h<0) return;
        double shade=Math.max(0,Math.min(1,(Math.abs(a-p.w*.5)-p.h*.16)/(p.h*.22)));
        double alpha=kind>=5?1:.26+.74*shade;
        double wind=Math.sin(now*.95+seed)*h*.009;
        int tint=side>0?0xffefc7:0xb3d6c3;
        p.image(p.trees[kind],a+(side>0?-.5:.5)*w+wind,s-.06*h,side*w,h,tint,alpha);
    }
    private void buoy(double wx,double station,int i,boolean left) {
        double sc=k(station,0),a=x(wx,station,0),s=y(station,0)+Math.sin(now*3+wx)*sc*.026;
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
