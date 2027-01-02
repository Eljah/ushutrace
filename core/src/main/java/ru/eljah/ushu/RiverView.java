package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.IletInlet;
import static ru.eljah.ushu.Paint.*;
import static ru.eljah.ushu.SceneWindow.*;

/** Pinhole camera over the stern side of the course. Painter's order for the two banks. */
final class RiverView {
    final Paint p;
    Race race;
    Flow r;
    Boat b;
    final Raft raft;
    final Wildlife wildlife;
    private final MayBanks banks;
    final CampArt camp;
    private YushutBridge putInBridge;
    private final Windfall logs;
    ShaderProgram water;
    double camera,base,zoom,now,yaw;
    static final double NORMAL_LENS=.061;
    double lens=NORMAL_LENS;
    // Sine and cosine of the downward viewing angle (normal view ~40°).
    double pitch=.65,lift=.76;
    static double launchView(Race race){
        if(!race.atPutIn())return 0;
        return 1-BankProfile.smooth(2,13,race.station);
    }
    private void tilt(double launch){
        pitch=.65+.14*launch;
        lift=launch==0?.76:Math.sqrt(1-pitch*pitch);
    }
    private double sn,cs,offsetX;
    Weather weather=Weather.SUN;
    boolean close;
    private int framing=0;
    private double zoomRatio,neckPan;
    double panorama;
    double heightLens=.053;
    void closeUp(){framing=2;close=true;zoomRatio=0;}
    void changeZoom(){
        framing=(framing+1)%3;
        close=framing==2;
    }
    String zoomLabel(){return framing==2?"–":"+";}
    private final float[] waterVertices=new float[2*(LAST+5)];
    private final short[] waterFaces=faces(BANDS+1);
    // One pair of rows replaces 18 independent four-vertex copies. The
    // diagonals and back-to-front order still match WaterFootprint.
    static short[] faces(int cells){
        short[] indices=new short[6*cells];
        for(int i=0;i<cells;i++){
            int j=6*i;
            indices[j]=(short)i;indices[j+1]=(short)(i+1);
            indices[j+2]=indices[j+3]=(short)(i+cells+2);
            indices[j+4]=(short)(i+cells+1);indices[j+5]=(short)i;
        }
        return indices;
    }
    private final SurfaceMote[] motes=new SurfaceMote[SurfaceMote.COUNT];

    RiverView(Paint p,Race race,Crew crew){
        this.p=p; this.race=race; r=race.river; b=race.boat;
        raft=new Raft(this,crew);
        wildlife=new Wildlife(this);
        banks=new MayBanks(this);
        camp=new CampArt(this,banks);
        for(int i=0;i<peaks.length;i++)peaks[i]=new SurfaceMote.Peak();
        surveyWater(surveyed.length);
        logs=new Windfall(this,banks);
        water=new ShaderProgram(Gdx.files.internal("assets/water.vert"),Gdx.files.internal("assets/water.frag"));
        if(!water.isCompiled()){
            Gdx.app.error("Water",water.getLog()); water.dispose(); water=null;
        }
        for(int i=0;i<motes.length;i++)motes[i]=new SurfaceMote(i%8==2?peaks:null);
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
        surveyWater(surveyed.length);
        logs.use(race);
        zoomRatio=0;
        reset();
    }

    void reset(){
        r=race.river;
        putInBridge=race.atPutIn()&&!race.journey()?
            new YushutBridge((GeoRiver)r,YushutBridge.Site.MOCHALISHCHE):null;
        wildlife.life.reset();
        raft.clearTrails();
        yaw=course(r,race.station);
        for(int i=0;i<motes.length;i++)motes[i].reset(r,i,race.station);
    }
    // GWT's double-precision product can lose low bits of the planting seed.
    // Both half-word products are exact on JS and preserve Java's low 32 bits.
    private static int product(int n,int k){
        return (n&65535)*k+(((n>>>16)*(k&65535))<<16);
    }
    static double noise(int n){
        int s=product(n,747796405)+289133645;
        s=product((s>>>((s>>>28)+4))^s,277803737);
        return (((s>>>22)^s)&0xffffff)/16777216.;
    }
    // Rotate the world about the raft. Forward is depth in the camera plane.
    double forward(double e,double n){return (e-b.x)*sn+(n-b.y)*cs;}
    double lateral(double e,double n){return (e-b.x)*cs-(n-b.y)*sn;}
    // Prevent a 15–20 m escarpment from crossing the near plane of the low camera.
    private double projectedHeight(double z){return z<=3?z:3+(z-3)/(1+.145*(1-panorama)*(z-3));}
    double k(double e,double n,double z){ return zoom/Math.max(.33,1+forward(e,n)*lens-projectedHeight(z)*heightLens); }
    double x(double e,double n,double z){ return p.w*.5+offsetX+(lateral(e,n)-camera)*k(e,n,z); }
    double y(double e,double n,double z){ return base+(forward(e,n)*pitch+projectedHeight(z)*lift)*k(e,n,z); }

    // Pan after perspective projection, keeping an identical lens in both panels.
    void compare(double angle,int seat,boolean focus,boolean illustrated,
                 double midX,double midY,double width,double height){
        lens=NORMAL_LENS;heightLens=.053;panorama=0;tilt(0);
        yaw=b.yaw-angle;
        sn=Math.sin(yaw);cs=Math.cos(yaw);
        camera=offsetX=base=0;
        // Leave space behind the stern for the extended rudder and below the
        // waterline for its tip. Keep the framing fixed throughout each clip.
        boolean helm=raft.studyAction==StudyManeuver.RUDDER||raft.studyAction==StudyManeuver.BRAKE;
        boolean push=raft.studyAction==StudyManeuver.PUSH;
        boolean rest=raft.studyAction==StudyManeuver.EXHAUSTED;
        boolean overboard=raft.studyAction==StudyManeuver.OVERBOARD;
        boolean paddle=raft.studyAction==CrewLife.IDLE||raft.studyAction==StudyManeuver.PLANT;
        // Frame the empty seat and the swimmer together throughout the roll,
        // including the near-side view with the outstretched hand at water level.
        if(overboard)zoom=focus?Math.min(width/3.23,height/3.10):Math.min(width/6.86,height/6.02);
        else zoom=focus?Math.min(width/(helm?3.99:paddle?3.16:rest?2.78:2.38),
                            height/(helm?3.34:paddle?2.76:push?2.43:rest?2.14:1.98))
                :Math.min(width/6.36,height/(helm?5.54:4.92));
        double a=focus?Boat.seatX(seat):0,f=focus?Boat.seatY(seat):0;
        if(focus&&helm)f-=.33;
        if(focus&&(push||paddle||rest))a+=Math.signum(a)*.24;
        double z=focus?(helm||paddle?.56:rest?.64:.74):.53;
        if(focus&&overboard){a+=Math.signum(a)*.52;f-=.07;z=.60;}
        double cx=raft.x(a,f,z),cy=raft.y(a,f,z);
        if(helm){
            // Perspective brings the tip closer when looking straight at the stern.
            // Fit both the blade and its waterline, even while it is raised.
            double x=Boat.seatX(seat)+Math.signum(Boat.seatX(seat))*.39;
            double y=Boat.seatY(seat)-1.41;
            double margin=.33*raft.scale(x,y,-.11);
            cy=Math.min(cy,raft.y(x,y,-.11)+height*.5-margin);
        }
        if(paddle){
            // Include both ends of the working stroke and the tip below the
            // surface. Never track the moving blade with the camera.
            double x=Boat.seatX(seat)+Math.signum(Boat.seatX(seat))*.70;
            for(int sign=-1;sign<=1;sign+=2){
                double y=Boat.seatY(seat)+sign*.85;
                cy=Math.min(cy,raft.y(x,y,-.15)+height*.5-.30*raft.scale(x,y,-.15));
            }
        }
        offsetX=midX-cx;base=midY-cy;
        raft.focusSeat=seat;raft.solo=focus;raft.drawn=illustrated;
        raft.draw(true);
        offsetX=0;
    }
    static double course(Flow r,double s){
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

    // The widest view pulls back before the first fan and stays open
    // until its pine line has passed astern. Use absolute route metres.
    static double duneView(double m){
        double amount=0;
        for(int[] reach:RouteSites.HEIGHT){
            double first=reach[0],last=first+5*((reach.length-1)/2-1);
            if(m<first-48)break;
            if(m<last+24)amount=Math.max(amount,BankProfile.smooth(first-48,first+5,m)*
                    (1-BankProfile.smooth(last-5,last+24,m)));
        }
        return amount;
    }

    void draw(double time,double dt){
        now=time;
        double s=race.station;
        int shift=banks.follow(s);
        if(shift!=0)surveyWater(shift);
        double delta=course(r,s)-yaw;
        if(dt>0) yaw+=Math.atan2(Math.sin(delta),Math.cos(delta))*(1-Math.exp(-4*dt));
        sn=Math.sin(yaw);
        cs=Math.cos(yaw);
        double survey=Math.min(.071,Math.max(.045,p.w/p.h/(r.width(s)+7)));
        // Expose the opposite current through the trees of a narrow neck.
        // Keep both closer views under manual control and the boat in view.
        double neck=framing==0?banks.neck(s):0;
        double wide=Math.max(.032,Math.min(.041,p.w/p.h/52.));
        survey+=(wide-survey)*Math.abs(neck);
        // Open up the approach to the two Ilet bridges, so a high deck
        // stays below the instruments. Manual zoom always takes precedence.
        if(race.landmarks!=null)for(IletBridge bridge:race.landmarks.bridges){
            double ahead=bridge.s-s;
            double blend=BankProfile.smooth(-25,2,ahead)*(1-BankProfile.smooth(34,73,ahead));
            survey+=(.032-survey)*blend;
        }
        if(race.landmarks!=null)for(YushutBridge bridge:race.landmarks.crossings){
            double ahead=bridge.s-s;
            double blend=BankProfile.smooth(-19,0,ahead)*(1-BankProfile.smooth(24,55,ahead));
            if(bridge.site==YushutBridge.Site.RAIL){
                // Show the floodplain as well as the central fairway.
                double flood=1-BankProfile.smooth(46,113,Math.abs(ahead-9));
                survey+=(.030-survey)*flood;
            }else survey+=(.042-survey)*blend;
        }
        // Look down past the downstream parapet at the put-in. Relax to
        // the normal angle over the next few metres, not at the first stroke.
        double launch=launchView(race);
        tilt(launch);
        survey+=(.052-survey)*launch;
        double dune=framing==0&&race.journey()?duneView(r.origin()+s):0;
        double aspect=p.w/p.h;
        survey+=(Math.min(.020,Math.max(.014,aspect/79))-survey)*dune;
        boolean beached=race.fleet!=null&&(race.fleet.moored(race.slot)||race.fleet.ashore(race.slot));
        double ratio=close?.142:framing==1?.093:survey;
        if(beached)ratio=Math.min(ratio,.072);
        double blend=zoomRatio<=0||dt==0?1:1-Math.exp(-9*dt);
        panorama+=(dune-panorama)*blend;
        if(panorama<.001)panorama=0;
        heightLens=.053-.047*panorama;
        pitch-=.21*panorama;
        if(panorama>0)lift=Math.sqrt(1-pitch*pitch);
        zoomRatio+=(ratio-zoomRatio)*blend;
        neckPan+=(neck-neckPan)*blend;
        base=p.h*(.375+.055*launch-.045*panorama+.105*Math.max(0,(zoomRatio-.09)/.052));
        zoom=p.h*zoomRatio;
        // The journey has a permanent forward margin, including the mouth.
        // Keep the lens independent of both the window and score milestones.
        lens=surveyLens(zoom,p.h-base,race.journey()?0:s);
        if(zoomRatio<.045)lens+=.007*BankProfile.smooth(.032,.045,.077-zoomRatio)*(1-Math.abs(neckPan));
        lens+=(.020-lens)*panorama;
        double c=r.center(s+5);
        double look=lateral(r.east(c,s+5),r.north(c,s+5));
        camera=.14*Math.max(-5,Math.min(5,look))+2*neckPan+panorama*.16*p.w/zoom;
        if(beached)camera=2.6*Math.sin(b.yaw-yaw);
        banks.frame(sn,cs);
        int first=window.waterFirst,size=window.waterLast-first;
        for(int j=0;j<=size;j++)waterRow(strips[j],first+j);
        waterOnScreen.project(strips,size);
        banks.ground(window.first,window.last);
        surface(first,size);
        motes(dt);
        banks.shoreline();
        if(race.fleet!=null){landings(race.fleet);camp.tents(race.fleet);}
        if(race.mill!=null)MillView.draw(this,race.mill,false);
        else logs.low();
        if(race.landmarks!=null)race.landmarks.draw(this,false);
        if(putInBridge!=null)putInBridge.draw(this,false);
        raft.fleet(race.fleet);
        if(race.mill!=null)MillView.draw(this,race.mill,true);
        else logs.high();
        if(race.landmarks!=null)race.landmarks.draw(this,true);
        // Bank trees are nearest the camera, even when the boat is pinned.
        banks.canopy();
        float fog=pack(weather.horizon,weather==Weather.FOG?.76:weather==Weather.RAIN?.38:.20),clear=pack(weather.horizon,0);
        p.gradient(0,p.h*.66,p.w,p.h*.66,p.w,p.h,0,p.h,clear,clear,fog,fog);
        Atmosphere.draw(p,weather,now);
    }

    // Trace a short stretch of the actual waterline. Its reflection stays
    // below logs, hulls and trees, and disappears as soon as the crew lands.
    private void landings(Fleet fleet){
        for(int i=0;i<RouteSites.PADS.length;i++){
            double s=RouteSites.at(i)-r.origin();
            if(s<window.waterFirst-2||s>window.waterLast+2||!fleet.target(race.slot,i))continue;
            int side=RouteSites.side(i);
            double lastX=0,lastY=0,lastFade=0;
            for(int j=-6;j<=6;j++){
                double t=s+j*.30;
                double d=(j==0?RouteSites.edge(r,i):side<0?r.left(t):r.right(t))-.18*side;
                double e=r.east(d,t),n=r.north(d,t),x=x(e,n,.01),y=y(e,n,.01);
                double fade=(1-j*j/36.)*(.8+.16*Math.sin(now*3+j*.34));
                if(j> -6){
                    double k=k(e,n,0),a=.5*(fade+lastFade);
                    p.line(lastX,lastY,x,y,Math.max(6,.42*k),GOLD,.45*a);
                    p.line(lastX,lastY,x,y,Math.max(2,.12*k),0xffed9b,a);
                }
                lastX=x;lastY=y;lastFade=fade;
            }
        }
    }

    // The hydraulic grid is cell-centred. Include both actual banks and all 17 centres.
    static final int AHEAD=120;
    final SceneWindow window=new SceneWindow();
    private static final int BANDS=WaterFootprint.BANDS, LAST=(BANDS+1)*5;
    private final float[][] strips=new float[END-START+1][LAST+5];
    // Only the former railway reach needs more vertices. Preserve the
    // 17 surveyed centres, adding two forest samples and the old margin
    // either side, within the same flat footprint. No per-frame arrays.
    private static final int EXTRA=3, EXTENDED=LAST+5+2*EXTRA*5;
    private final float[] floodVertices=new float[2*EXTENDED];
    private final short[] floodFaces=faces(BANDS+1+2*EXTRA);
    private final double[][] floodRows=new double[2*GeoRiver.FOREST_RADIUS+3][2*EXTRA*5];
    private final float[] floodRow=new float[2*EXTRA*5];
    final WaterFootprint waterOnScreen=new WaterFootprint(END-START);
    private static int waterByte(double v){return (int)Math.max(0,Math.min(255,v+.5));}
    // Flow is immutable for a reach. Store the surveyed east, north,
    // elevation, packed flow and lateral offset once per cell. Only the
    // projection and the overlap test depend on the camera.
    private final double[][] surveyed=new double[END-START+1][LAST+5];
    private final SurfaceMote.Peak[] peaks=new SurfaceMote.Peak[surveyed.length];
    private double[] cached(int s){
        int i=s%surveyed.length;
        return surveyed[i<0?i+surveyed.length:i];
    }
    private void surveyWater(int shift){
        int start=banks.start(),end=start+surveyed.length;
        int lo=shift<0?start:Math.max(start,end-shift);
        int hi=shift<0?Math.min(end,start-shift):end;
        for(int s=lo;s<hi;s++)sample(cached(s),s);
    }
    private void sample(double[] v,int station){
        double left=r.left(station),width=r.width(station);
        SurfaceMote.Peak peak=SurfaceMote.Peak.at(peaks,station);
        peak.begin(r.stripCenter(9,station)-r.stripCenter(8,station));
        boolean forest=floodIndex(station)>=0;
        double[] extended=forest?floodRows[floodIndex(station)]:null;
        for(int i=0;i<=BANDS+1+(forest?2*EXTRA:0);i++){
            boolean extra=i>BANDS+1;
            int j=extra?i-BANDS-2:i,offset=j*5;
            double[] target=extra?extended:v;
            double wx;
            if(extra){
                GeoRiver river=(GeoRiver)r;
                int side=j<EXTRA?-1:1;
                double distance=(side<0?j+1:2*EXTRA-j)*river.floodplain(side,station)/EXTRA;
                wx=(side<0?left:r.right(station))-side*distance;
            }else wx=WaterFootprint.column(r,i,station);
            double u=(wx-left)/width;
            double e=r.east(wx,station),n=r.north(wx,station);
            double depth=r.waterDepth(wx,station);
            double z=i==0?banks.toe(0,station):i==BANDS+1?banks.toe(1,station):
                depth<=.0001?PointBar.bed(r,wx,station):0;
            // Subtract the boat's long-distance coordinates in double
            // precision before converting projected positions to pixels.
            target[offset]=e;
            target[offset+1]=n;
            target[offset+2]=(float)z;
            // SpriteBatch uses an ABGR float with its low alpha bit cleared.
            // Code 80 is the waterline. Preserve the sign through the mesh so
            // that the dry contour cuts across a face, not along a strip.
            int bed=waterByte(80+(z>0?-72*Math.sqrt(z):87.5*Math.sqrt(depth)));
            // -1.23..4 m, 0..2.55 m/s downstream, -0.64..0.63 m/s across. See water.vert.
            // Shading still reads the sand bed. A log changes the velocity
            // field and hull clearance, not the colour of the river bottom.
            Boat.Water local=race.wood.at(wx,station);
            if(i>0&&i<=BANDS)peak.sample(wx,local);
            int across=2*waterByte(64+local.u*100);
            target[offset+3]=Color.toFloatBits(waterByte(u*255),bed,
                waterByte(local.v*100),Math.min(254,across));
            target[offset+4]=(float)wx;
        }
    }
    // Include the first dry row above and below the flooded mesh.
    private int floodIndex(int station){
        if(race.landmarks==null)return -1;
        int j=station-(int)Math.floor(race.landmarks.rail)+GeoRiver.FOREST_RADIUS+1;
        return j>=0&&j<floodRows.length?j:-1;
    }
    private void floodRow(int dst,float[] row,int station){
        double[] q=floodRows[floodIndex(station)];
        for(int i=0;i<floodRow.length;i+=5){
            floodRow[i]=(float)x(q[i],q[i+1],0);
            floodRow[i+1]=(float)y(q[i],q[i+1],0);
            floodRow[i+2]=(float)q[i+3];
            floodRow[i+3]=(float)q[i+4];
            floodRow[i+4]=station+.5f;
        }
        System.arraycopy(row,0,floodVertices,dst,5);
        System.arraycopy(floodRow,0,floodVertices,dst+5,5*EXTRA);
        System.arraycopy(row,5,floodVertices,dst+5*(1+EXTRA),5*BANDS);
        System.arraycopy(floodRow,5*EXTRA,floodVertices,dst+5*(1+EXTRA+BANDS),5*EXTRA);
        System.arraycopy(row,LAST,floodVertices,dst+EXTENDED-5,5);
        floodVertices[dst+4]+=.5f;
        floodVertices[dst+EXTENDED-1]+=.5f;
    }
    private void waterRow(float[] v,int station){
        double[] q=cached(station);
        for(int i=0;i<=LAST;i+=5){
            double e=q[i],n=q[i+1],z=q[i+2];
            double d=forward(e,n),k=zoom/Math.max(.33,1+d*lens-z*heightLens);
            v[i]=(float)(p.w*.5+offsetX+(lateral(e,n)-camera)*k);
            v[i+1]=(float)(base+(d*pitch+z*lift)*k);
            v[i+2]=(float)q[i+3];v[i+3]=(float)q[i+4];v[i+4]=station;
        }
    }
    // The incoming arm shares the water shader, projection and land mask.
    // Draw from upstream to the overlap, then feather the main river onto it.
    private void incoming(IletInlet inlet){
        int stride=LAST+5;
        for(int y=240;y>=-22;y-=2){
            double e=inlet.axis(y),n=inlet.north+y,w=inlet.halfWidth(y);
            for(int j=0;j<=BANDS+1;j++){
                double u=(double)j/(BANDS+1),d=w*(1-2*u);
                int i=stride+5*j;
                waterVertices[i]=(float)x(e+d,n,0);waterVertices[i+1]=(float)this.y(e+d,n,0);
                double depth=IletInlet.depth(w-Math.abs(d));
                waterVertices[i+2]=Color.toFloatBits(waterByte(255*u),waterByte(80+87.5*Math.sqrt(depth)),
                        waterByte(IletInlet.speed(depth)*100),128);
                waterVertices[i+3]=(float)-d;waterVertices[i+4]=-y;
            }
            if(y<240){
                if(water!=null)p.batch.draw(p.white,waterVertices,0,waterVertices.length,waterFaces,0,waterFaces.length);
                else p.quad(waterVertices[0],waterVertices[1],waterVertices[LAST],waterVertices[LAST+1],
                        waterVertices[stride+LAST],waterVertices[stride+LAST+1],waterVertices[stride],waterVertices[stride+1],0x70543c,1);
            }
            System.arraycopy(waterVertices,stride,waterVertices,0,stride);
        }
    }
    private void surface(int first,int size) {
        IletInlet inlet=r instanceof GeoRiver&&Math.abs(r.origin()+race.station-GeoRiver.MOUTH)<350?
                ((GeoRiver)r).inlet:null;
        if(water!=null){
            // Rows are at integer metres. The fractional bits carry the
            // blend weight only where the opposite arm actually overlaps.
            for(int j=0;j<=size;j++)for(int side=0;side<2;side++){
                if(!banks.buried(side,first+j))continue;
                float[] row=strips[j];
                for(int k=0;k<4;k++){
                    int i=side==0?k*5:LAST-k*5;
                    double[] q=cached(first+j);
                    if((inlet==null||inlet.inset(q[i],q[i+1])<0)&&!waterOnScreen.behind(row[i],row[i+1],0,j+1))break;
                    row[i+4]+=(4-k)/16f;
                }
            }
            p.batch.setShader(water);
            water.setUniformf("clock",(float)now);
            water.setUniformf("weather",(float)weather.ordinal());
            water.setUniformf("planeSlope",(float)(lens/pitch));
            water.setUniformf("camera",(float)base,(float)zoom,(float)(.5*p.w),
                (float)Math.sin(yaw+.65));
        }
        if(inlet!=null)incoming(inlet);
        // Keep the overlap order fixed in survey space. Re-sorting around
        // floor(station) swapped entire patches of water as the boat moved.
        for(int j=size-1;j>=0;j--){
            if(!waterOnScreen.inFrame(j,p.w,p.h))continue;
            float[] a=strips[j],b=strips[j+1];
            if(water==null){
                int c=weather==Weather.SUN?0x70543c:weather==Weather.FOG?0x858986:
                    weather==Weather.RAIN?0x424e54:0x605950;
                p.quad(a[0],a[1],a[LAST],a[LAST+1],b[LAST],b[LAST+1],b[0],b[1],c,1);
                continue;
            }
            if(floodIndex(first+j)>=0&&floodIndex(first+j+1)>=0){
                floodRow(0,a,first+j);
                floodRow(EXTENDED,b,first+j+1);
                p.batch.draw(p.white,floodVertices,0,floodVertices.length,floodFaces,0,floodFaces.length);
                continue;
            }
            System.arraycopy(a,0,waterVertices,0,a.length);
            System.arraycopy(b,0,waterVertices,a.length,b.length);
            p.batch.draw(p.white,waterVertices,0,waterVertices.length,waterFaces,0,waterFaces.length);
        }
        if(water!=null) p.batch.setShader(null);
    }
    // A two-pixel glint needs only two triangles at survey zoom.
    private void fleck(double x,double y,double radius,int colour,double alpha){
        if(radius>=2)p.oval(x,y,radius,.78*radius,colour,alpha);
        else p.quad(x-radius,y,x,y+.87*radius,x+radius,y,x,y-.87*radius,colour,alpha);
    }
    private void motes(double dt){
        double glow=weather==Weather.SUN?1:weather==Weather.CLOUD?.61:weather==Weather.RAIN?.44:.31;
        for(int i=0;i<motes.length;i++){
            SurfaceMote m=motes[i];
            if(!m.step(r,race.wood,race.station,dt))continue;
            double e=m.east,n=m.north,h=k(e,n,0);
            double a=x(e,n,0),s=y(e,n,0);
            if(a< -10||a>p.w+10||s<0||s>p.h)continue;
            // Keep a speck visible at survey zoom, then fade it into distant water.
            double fade=Math.min(1,h/19);
            double size=Math.max(1.15,.037*h);
            int kind=i%8;
            if(kind<2){
                // A curled leaf, one pointed quad with a darker underside.
                double l=(kind==0?2.1:1.6)*size,t=(i%16<2?.72:-.54)*size;
                float edge=pack(0x492d1b,.62*fade),face=pack(i%3==0?0xb6aa60:0xe3aa55,(.46+.36*glow)*fade);
                p.gradient(a-l,s-t,a-.22*l,s+size,a+l,s+t,a+.18*l,s-size,face,face,face,edge);
            }else{
                // The distance between the flecks represents the same time
                // everywhere. Both endpoints follow the world-space current.
                double u=e-.29*m.ve,v=n-.29*m.vn;
                double tx=x(u,v,0),ty=y(u,v,0);
                double glint=.5+.5*Math.sin(i*43+now*2.3);
                double light=fade*(.35+.65*glow)*(.76+.24*glint);
                if(m.foam>0){
                    // The dark rim keeps the pearl visible in pale reflections.
                    double radius=Math.max(2.2,1.32*size),alpha=fade*m.foam;
                    fleck(a,s,radius*1.24,0x1d4247,.66*alpha);
                    fleck(a,s,radius,0xf6ffff,.93*alpha);
                    fleck(a+.12*radius,s-.14*radius,.60*radius,0x5798ab,.83*alpha);
                    fleck(tx,ty,.74*radius,0xf1ffff,.87*alpha);
                }else{
                    p.line(a,s,tx,ty,Math.max(.84,h*.022),0xfffae9,(.11+.15*glint)*light);
                }
            }
        }
    }
    void dispose(){ logs.dispose(); banks.dispose(); wildlife.dispose(); raft.dispose(); if(water!=null) water.dispose(); }
}
