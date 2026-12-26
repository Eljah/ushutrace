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
    private final MayBanks banks;
    ShaderProgram water;
    double camera,base,zoom,now,yaw;
    private double sn,cs,offsetX;
    Weather weather=Weather.SUN;
    boolean close;
    private int framing=0;
    private double zoomRatio;
    void closeUp(){framing=2;close=true;zoomRatio=0;}
    void changeZoom(){
        framing=(framing+1)%3;
        close=framing==2;
    }
    String zoomLabel(){return framing==2?"–":"+";}
    private final float[] waterVertices=new float[20];
    private final double[] moteX=new double[400],moteY=new double[400];

    RiverView(Paint p,Race race,Crew crew){
        this.p=p; this.race=race; r=race.river; b=race.boat;
        raft=new Raft(this,crew);
        banks=new MayBanks(this);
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
    double x(double e,double n,double z){ return p.w*.5+offsetX+(lateral(e,n)-camera)*k(e,n,z); }
    double y(double e,double n,double z){ return base+(forward(e,n)*.65+z*.76)*k(e,n,z); }

    // Free orbit in the outfitting screen. Race starts with fresh momentum and camera.
    void orbit(double t,double angle){
        now=t;
        yaw=b.yaw-angle;
        sn=Math.sin(yaw); cs=Math.cos(yaw);
        base=p.h*.46;
        camera=0;
        zoom=Math.min(p.w/7.7,p.h/6.95);
        raft.draw(true);
    }
    // Same lens, depth axis and boat as orbit(). Pan the projected image to the
    // seat after projection, leaving perspective unchanged between the two panels.
    void compare(double angle,int seat,boolean focus,boolean illustrated,
                 double midX,double midY,double width,double height){
        yaw=b.yaw-angle;
        sn=Math.sin(yaw);cs=Math.cos(yaw);
        camera=offsetX=base=0;
        zoom=focus?Math.min(width/2.38,height/1.98):Math.min(width/6.36,height/4.92);
        double a=focus?Boat.seatX(seat):0,f=focus?Boat.seatY(seat):0;
        double cx=raft.x(a,f,focus?.74:.53),cy=raft.y(a,f,focus?.74:.53);
        offsetX=midX-cx;base=midY-cy;
        raft.solo=focus;raft.drawn=illustrated;
        raft.draw(true);
        offsetX=0;
    }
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
        double survey=Math.min(.071,Math.max(.045,p.w/p.h/(r.width(s)+7)));
        double ratio=close?.142:framing==1?.093:survey;
        if(zoomRatio<=0||dt==0)zoomRatio=ratio;
        else zoomRatio+=(ratio-zoomRatio)*(1-Math.exp(-9*dt));
        base=p.h*(.375+.053*Math.max(0,(zoomRatio-.09)/.052));
        zoom=p.h*zoomRatio;
        double c=r.center(s+5);
        double look=lateral(r.east(c,s+5),r.north(c,s+5));
        camera=.14*Math.max(-5,Math.min(5,look));
        int foot=(int)Math.floor(s)-13, top=foot+56;
        banks.ground(foot,top);
        surface(foot,top);
        motes(dt);
        banks.canopy();
        // Keep the next gate readable through branches on a tight bend.
        for(int i=Race.STATIONS.length-1;i>=0;i--){
            int t=Race.STATIONS[i];
            if(t>top||t<foot) continue;
            double a=race.centre(i),d=race.half(i);
            buoy(a-d,t,i,true); buoy(a+d,t,i,false);
        }
        float fog=pack(weather.horizon,weather==Weather.FOG?.76:weather==Weather.RAIN?.38:.20),clear=pack(weather.horizon,0);
        p.gradient(0,p.h*.66,p.w,p.h*.66,p.w,p.h,0,p.h,clear,clear,fog,fog);
        raft.draw(false);
        Atmosphere.draw(p,weather,now);
    }

    // The hydraulic grid is cell-centred. Include both actual banks and all 17 centres.
    private static final int BANDS=17, LAST=(BANDS+1)*5;
    private final float[][] strips={new float[LAST+5],new float[LAST+5]};
    private static int waterByte(double v){return (int)Math.max(0,Math.min(255,v+.5));}
    private void waterRow(float[] v,double station){
        double left=r.left(station),width=r.width(station);
        for(int i=0;i<=BANDS+1;i++){
            int offset=i*5;
            double u=i==0?0:i==BANDS+1?1:(i-.5)/BANDS,wx=left+width*u;
            double e=r.east(wx,station),n=r.north(wx,station);
            v[offset]=(float)x(e,n,0);
            v[offset+1]=(float)y(e,n,0);
            // SpriteBatch uses an ABGR float with its low alpha bit cleared.
            // 4 m, 2 m/s downstream, ±0.25 m/s across. No quantisation in the physics.
            int across=2*waterByte(64+r.drift(wx,station)*256);
            v[offset+2]=Color.toFloatBits(waterByte(u*255),waterByte(r.waterDepth(wx,station)*63.75),
                waterByte(r.speed(wx,station)*127.5),Math.min(254,across));
            v[offset+3]=(float)wx;
            v[offset+4]=(float)station;
        }
    }
    private void surface(int foot,int top) {
        if(water!=null){
            p.batch.setShader(water);
            water.setUniformf("clock",(float)now);
            water.setUniformf("weather",(float)weather.ordinal());
            water.setUniformf("camera",(float)base,(float)zoom,(float)(.5*p.w),
                (float)Math.sin(yaw+.65));
        }
        waterRow(strips[foot&1],foot);
        for(int j=foot;j<top;j++) {
            float[] a=strips[j&1],b=strips[(j+1)&1];
            waterRow(b,j+1);
            if(water==null){
                int c=weather==Weather.SUN?0x70543c:weather==Weather.FOG?0x858986:
                    weather==Weather.RAIN?0x424e54:0x605950;
                p.quad(a[0],a[1],a[LAST],a[LAST+1],b[LAST],b[LAST+1],b[0],b[1],c,1);
                continue;
            }
            for(int i=0;i<LAST;i+=5){
                System.arraycopy(a,i,waterVertices,0,10);
                System.arraycopy(b,i+5,waterVertices,10,5);
                System.arraycopy(b,i,waterVertices,15,5);
                p.batch.draw(p.white,waterVertices,0,20,p.indices,0,6);
            }
        }
        if(water!=null) p.batch.setShader(null);
    }
    private void motes(double dt){
        double glow=weather==Weather.SUN?1:weather==Weather.CLOUD?.61:weather==Weather.RAIN?.44:.31;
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
            if(i%7==0){
                int colour=i%2==0?0xd6a862:0xbc8045;
                p.oval(a,s-1,h*.054,h*.025,0x342523,.36);
                p.oval(a,s,h*.049,h*.021,colour,.5+glow*.28);
            }else {
                double u=r.east(xx+vx*.37,yy+vy*.37),v=r.north(xx+vx*.37,yy+vy*.37);
                p.line(a,s,x(u,v,0),y(u,v,0),h*.022,0xfffae9,(.07+.34*f)*glow);
            }
        }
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
    void dispose(){ banks.dispose(); raft.dispose(); if(water!=null) water.dispose(); }
}
