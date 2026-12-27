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
    Race race;
    Flow r;
    Boat b;
    final Raft raft;
    private final MayBanks banks;
    private final Windfall logs;
    ShaderProgram water;
    double camera,base,zoom,now,yaw;
    static final double NORMAL_LENS=.061;
    double lens=NORMAL_LENS;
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
        surveyWater();
        logs=new Windfall(this,banks);
        water=new ShaderProgram(Gdx.files.internal("assets/water.vert"),Gdx.files.internal("assets/water.frag"));
        if(!water.isCompiled()){
            Gdx.app.error("Water",water.getLog()); water.dispose(); water=null;
        }
        reset();
    }

    // Change reaches at a landing without reloading textures or recompiling shaders.
    void use(Race next){
        if(race==next)return;
        race=next;
        b=race.boat;
        r=race.river;
        raft.use(b);
        banks.survey();
        surveyWater();
        logs.use(race);
        zoomRatio=0;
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
    double k(double e,double n,double z){ return zoom/Math.max(.33,1+forward(e,n)*lens-z*.053); }
    double x(double e,double n,double z){ return p.w*.5+offsetX+(lateral(e,n)-camera)*k(e,n,z); }
    double y(double e,double n,double z){ return base+(forward(e,n)*.65+z*.76)*k(e,n,z); }

    // Free orbit in the outfitting screen. Race starts with fresh momentum and camera.
    void orbit(double t,double angle){
        now=t;
        lens=NORMAL_LENS;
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
        lens=NORMAL_LENS;
        yaw=b.yaw-angle;
        sn=Math.sin(yaw);cs=Math.cos(yaw);
        camera=offsetX=base=0;
        zoom=focus?Math.min(width/2.38,height/1.98):Math.min(width/6.36,height/4.92);
        double a=focus?Boat.seatX(seat):0,f=focus?Boat.seatY(seat):0;
        double cx=raft.x(a,f,focus?.74:.53),cy=raft.y(a,f,focus?.74:.53);
        offsetX=midX-cx;base=midY-cy;
        raft.focusSeat=seat;raft.solo=focus;raft.drawn=illustrated;
        raft.draw(true);
        offsetX=0;
    }
    private double course(double s){
        // A circular mean stays continuous through the north/south wrap.
        double a=r.direction(s-6),c=r.direction(s),d=r.direction(s+7),e=r.direction(s+14);
        return Math.atan2(Math.sin(a)+3*Math.sin(c)+2*Math.sin(d)+Math.sin(e),
                          Math.cos(a)+3*Math.cos(c)+2*Math.cos(d)+Math.cos(e));
    }

    // The straight reach must continue through the top of the frame even
    // on a narrow screen. Solve the pinhole projection for the farthest
    // visible point. Keep the near scale and the close-up lens unchanged.
    static double surveyLens(double zoom,double rise,double station){
        double limit=Math.max(36,Math.min(92,.8*(END-station)));
        return Math.min(NORMAL_LENS,.65*zoom/rise-1/limit);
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
        lens=surveyLens(zoom,p.h-base,s);
        double c=r.center(s+5);
        double look=lateral(r.east(c,s+5),r.north(c,s+5));
        camera=.14*Math.max(-5,Math.min(5,look));
        int at=Math.max(START,Math.min(END,(int)Math.floor(s)));
        int foot=Math.max(START,at-BEHIND),top=Math.min(END,at+AHEAD);
        // At a hairpin the end of the usual viewing window can still be
        // beside the raft. Include scenery beyond the buried inner bank.
        int first=foot,last=top;
        for(int j=foot;j<=top;j++)if(banks.buried(0,j)||banks.buried(1,j)){
            first=Math.max(START,Math.min(first,j-EXTRA));
            last=Math.min(END,Math.max(last,j+EXTRA));
        }
        int size=last-first,centre=at-first;
        for(int j=0;j<=size;j++)waterRow(strips[j],first+j);
        waterOnScreen.project(strips,size);
        banks.ground(first,last);
        surface(first,size,centre);
        motes(dt);
        banks.shoreline();
        if(race.mill!=null)MillView.draw(this,race.mill,false);
        else logs.low(first,last);
        raft.draw(false);
        if(race.mill!=null)MillView.draw(this,race.mill,true);
        else logs.high(first,last);
        // Bank trees are nearest the camera, even when the boat is pinned.
        banks.canopy();
        float fog=pack(weather.horizon,weather==Weather.FOG?.76:weather==Weather.RAIN?.38:.20),clear=pack(weather.horizon,0);
        p.gradient(0,p.h*.66,p.w,p.h*.66,p.w,p.h,0,p.h,clear,clear,fog,fog);
        Atmosphere.draw(p,weather,now);
        if(race.mill==null)logs.clearance();
    }

    // The hydraulic grid is cell-centred. Include both actual banks and all 17 centres.
    static final int AHEAD=120, EXTRA=26;
    private static final int START=-25, END=650, BEHIND=13, SPAN=BEHIND+AHEAD;
    private static final int BANDS=WaterFootprint.BANDS, LAST=(BANDS+1)*5;
    private final float[][] strips=new float[SPAN+2*EXTRA+1][LAST+5];
    final WaterFootprint waterOnScreen=new WaterFootprint(SPAN+2*EXTRA);
    private static int waterByte(double v){return (int)Math.max(0,Math.min(255,v+.5));}
    // Flow is immutable for a reach. Store the surveyed east, north,
    // elevation, packed flow and lateral offset once per cell. Only the
    // projection and the overlap test depend on the camera.
    private final float[][] surveyed=new float[END-START+1][LAST+5];
    private void surveyWater(){
        for(int s=START;s<=END;s++)sample(surveyed[s-START],s);
    }
    private void sample(float[] v,int station){
        double left=r.left(station),width=r.width(station);
        for(int i=0;i<=BANDS+1;i++){
            int offset=i*5;
            // Bank retreat widens only the two outer strips, not the whole cross-section.
            double wx=WaterFootprint.column(r,i,station);
            double u=(wx-left)/width;
            double e=r.east(wx,station),n=r.north(wx,station);
            double depth=r.waterDepth(wx,station);
            double z=i==0?banks.toe(0,station):i==BANDS+1?banks.toe(1,station):
                depth<=.0001?PointBar.bed(r,wx,station):0;
            v[offset]=(float)e;
            v[offset+1]=(float)n;
            v[offset+2]=(float)z;
            // SpriteBatch uses an ABGR float with its low alpha bit cleared.
            // Code 80 is the waterline. Preserve the sign through the mesh so
            // that the dry contour cuts across a face, not along a strip.
            int bed=waterByte(80+(z>0?-72*Math.sqrt(z):87.5*Math.sqrt(depth)));
            // -1.23..4 m, 0..2.55 m/s downstream, -0.64..0.63 m/s across. See water.vert.
            int across=2*waterByte(64+r.drift(wx,station)*100);
            v[offset+3]=Color.toFloatBits(waterByte(u*255),bed,
                waterByte(r.speed(wx,station)*100),Math.min(254,across));
            v[offset+4]=(float)wx;
        }
    }
    private void waterRow(float[] v,int station){
        float[] q=surveyed[station-START];
        for(int i=0;i<=LAST;i+=5){
            double e=q[i],n=q[i+1],z=q[i+2];
            v[i]=(float)x(e,n,z);v[i+1]=(float)y(e,n,z);
            v[i+2]=q[i+3];v[i+3]=q[i+4];v[i+4]=station;
        }
    }
    private void surface(int first,int size,int centre) {
        if(water!=null){
            // Rows are at integer metres. The fractional bits carry the
            // blend weight only where the opposite arm actually overlaps.
            for(int j=0;j<=size;j++)for(int side=0;side<2;side++){
                if(!banks.buried(side,first+j))continue;
                float[] row=strips[j];
                for(int k=0;k<4;k++){
                    int i=side==0?k*5:LAST-k*5;
                    if(!waterOnScreen.behind(row[i],row[i+1],centre,Math.abs(j-centre)+1))break;
                    row[i+4]+=(4-k)/16f;
                }
            }
            p.batch.setShader(water);
            water.setUniformf("clock",(float)now);
            water.setUniformf("weather",(float)weather.ordinal());
            water.setUniformf("lens",(float)lens);
            water.setUniformf("camera",(float)base,(float)zoom,(float)(.5*p.w),
                (float)Math.sin(yaw+.65));
        }
        // Where the river doubles back, the visible window must not cut
        // across the raft with the far leg's edge. Paint its local strip last.
        int lo=0,hi=size-1;
        while(lo<=hi){
            int j=centre-lo>hi-centre?lo++:hi--;
            if(!waterOnScreen.inFrame(j,p.w,p.h))continue;
            float[] a=strips[j],b=strips[j+1];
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
            // No moving glints or floating leaves on a dry point bar.
            if(vy<.1 && r.waterDepth(xx,yy)<.01)continue;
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
    void dispose(){ logs.dispose(); banks.dispose(); raft.dispose(); if(water!=null) water.dispose(); }
}
