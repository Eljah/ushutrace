package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import static ru.eljah.ushu.Paint.mix;

/** A projected frame, twin tubes and jointed crew. All coordinates are in boat metres. */
final class Raft {
    private final Paint p;
    private Boat b;
    private final RiverView view;
    private final Crew crew;
    private final PaddlerArt art=new PaddlerArt();
    private final LegPose leg=new LegPose();
    private final RowPose.Point handle=new RowPose.Point();
    private final HullArt hull=new HullArt();
    private final DepthInk ink;
    private Illustration painting;
    double studyTime;
    boolean drawn=true,solo;
    int focusSeat;
    private boolean underway;
    Crew comparison;
    final StudyStroke stroke=new StudyStroke();
    double pose(double phase,boolean reverse){
        return stroke.seek(b,comparison,art.poses,reverse,phase);
    }
    void use(Boat boat){
        b=boat;
        wake=0;
        leaveStudy();
    }
    void leaveStudy(){
        comparison=null;solo=false;
        for(RowPose pose:art.poses)pose.reset();
    }
    void dispose(){
        art.dispose();hull.dispose();ink.dispose();
        if(painting!=null)painting.dispose();
    }
    double scale(double x,double y,double z){
        return view.k(b.worldX(x,y,z),b.worldY(x,y,z),b.worldZ(x,y,z));
    }
    final double[] headX=new double[6],headY=new double[6];
    private final int[] order=new int[9];
    private static final int OUTLINE=0x252938;

    Raft(RiverView view,Crew crew){
        this.view=view; this.crew=crew; p=view.p; b=view.b; ink=new DepthInk(p);
    }
    double x(double a,double f,double z){
        return view.x(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    double y(double a,double f,double z){
        return view.y(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    double depth(double a,double f,double z){
        return DepthInk.distance(view.forward(b.worldX(a,f,z),b.worldY(a,f,z)),b.worldZ(a,f,z));
    }
    double depth(RowPose.Point q){return depth(q.x,q.y,q.z);}
    void bar(double a,double f,double z,double u,double v,double w,double width,int c) {
        bar(a,f,z,u,v,w,width,c,c==OUTLINE?0:.012);
    }
    // Separate nested ink, fill and highlight surfaces to avoid depth fighting.
    void bar(double a,double f,double z,double u,double v,double w,double width,int c,double lift){
        double h=view.k(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z))*width;
        double x1=x(a,f,z),y1=y(a,f,z),x2=x(u,v,w),y2=y(u,v,w);
        ink.line(x1,y1,depth(a,f,z)-lift,x2,y2,depth(u,v,w)-lift,h*.5,c);
    }
    void bead(double a,double f,double z,double w,double h,int c) {
        double k=view.k(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
        ink.oval(x(a,f,z),y(a,f,z),depth(a,f,z)-(c==OUTLINE?.074:.093),w*k,h*k,c);
    }
    private double wake;
    private void ripples(){
        // Contact strip follows the two curved waterlines. Its strength follows
        // velocity relative to the current, so a drifting boat leaves no foam.
        double dx=b.vx-view.r.vx(b.x,b.y),dy=b.vy-view.r.vy(b.x,b.y);
        double speed=Math.sqrt(dx*dx+dy*dy);
        wake=Math.min(1,speed*.8);
        double slip=dx*Math.cos(b.yaw)-dy*Math.sin(b.yaw);
        double direction=(dx*Math.sin(b.yaw)+dy*Math.cos(b.yaw))<-.05?-1:1;
        for(int side=-1;side<=1;side+=2){
            double a=side*.89;
            for(int j=0;j<24;j++){
                double f=j*.20-2.4,g=f+.20;
                double r=.40*Math.sqrt(Math.max(0,1-Math.pow(f/2.4,8)));
                double q=.40*Math.sqrt(Math.max(0,1-Math.pow(g/2.4,8)));
                p.quad(x(a-r,f,0),y(a-r,f,0),x(a+r,f,0),y(a+r,f,0),
                    x(a+q,g,0),y(a+q,g,0),x(a-q,g,0),y(a-q,g,0),0x10272c,.46);
            }
            for(int i=0;i<48;i++){
                double t=(view.now*.48+i*.618033+1+side*.155)%1;
                double d=RiverView.noise(17*i+side*593);
                double s=a+side*(.30+t*t*(.4+.58*d)+.033*Math.sin(i*13+view.now*7))-slip*t*t*.41;
                double v=direction*(2.05-6.9*t),scale=view.zoom*(.013+.021*d);
                double fade=(1-t)*(.18+.8*d)*wake;
                p.line(x(s,v,0),y(s,v,0),x(s+.07*t*side,v-direction*(.06+d*.14),0),
                    y(s+.07*t*side,v-direction*(.06+d*.14),0),scale,0xfff8de,fade);
                if(i%2==0)p.oval(x(s,v,0),y(s,v,0),scale*1.7,scale*.86,0xfff8de,fade*.71);
            }
        }
    }
    void draw(boolean studio){
        underway=!studio;
        if(!studio){
            ripples();
            for(int i=0;i<6;i++)if(b.busy(i)&&!b.push(i).active())splash(i);
        }
        double angle=b.yaw-view.yaw;
        hull.draw(this,p,-1,0,angle);
        if(!studio){
            for(int side=-1;side<=1;side+=2){
                double u=side*Boat.PONTOON_OFFSET;
                for(int i=0;i<10;i++){
                    double offset=(i-4.5)*.044;
                    double f=-2.29+.064*Math.cos(i+view.now*3)+.15*Math.abs(offset);
                    p.oval(x(u+offset,f,0),y(u+offset,f,0),view.zoom*.05,view.zoom*.023,
                        0xf5edca,(.12+.42*wake)*(.6+.4*Math.cos(i*31+view.now*5)));
                }
            }
        }
        // Coarse back-to-front order keeps translucent edges smooth. The depth
        // test resolves overlaps between different limbs and different paddlers.
        ink.begin();
        for(int i=0;i<6;i++)hull.draw(this,p,3+i,LoadPlan.bag(i).y,angle);
        for(int i=0;i<order.length;i++){
            int j=i;
            while(j>0&&depth(order[j-1])<depth(i)){order[j]=order[j-1];j--;}
            order[j]=i;
        }
        for(int i:order) {
            if(i<6)paddler(i);
            else hull.draw(this,p,i-6,LoadPlan.bayY(i-6),angle);
        }
        if(!solo)view.wildlife.dog(this,studio);
        ink.end();
    }
    double depth(int i){
        double a=i<6?Boat.seatX(i):0,f=i<6?Boat.seatY(i):LoadPlan.bayY(i-6);
        return view.forward(b.worldX(a,f,.65),b.worldY(a,f,.65));
    }

    private static final int[] COMPLEXION={
        0xf6ad74,0xe38a56,0xffbe90,0xfab684,0xe08146,0xf2a26b,0xfab47d,0xd9794c,0xffb97d
    };

    void paddler(int i){
        Crew cast=comparison==null?crew:comparison;
        int id=cast.seats[i];
        if(solo&&i!=focusSeat)return;
        int skin=COMPLEXION[id];
        Outfit kit=cast.outfit(i);
        boolean painted=drawn;
        if(painted&&painting==null)painting=new Illustration(this,p);
        RowPose r=art.poses[i];
        if(comparison==null)r.update(b,i,id,view.now);
        Expedition days=view.race.trip;
        boolean onTrip=underway&&days.active;
        boolean resting=onTrip&&days.out(id);
        if(resting)r.recline(view.now);
        else if(onTrip&&!b.push(i).active())r.expression(id,days.day,view.now,days.exhausted(id));
        double yaw=b.yaw-view.yaw,clock=comparison==null?view.now:studyTime;
        if(painted)painting.select(id,resting,kit);
        for(int sign=-1;sign<=1;sign+=2){
            leg.solve(i,sign,resting?4.8:clock+id*4.17);
            if(underway&&!resting)leg.push(b,r,i,sign);
            if(painted)painting.legs.draw(leg,yaw,sign);
            else sketchLeg(kit);
        }
        if(painted){
            oar(r,i);
            paintedTorso(r,yaw);
        }else{
            torso(r,kit.jacket.torso,yaw);
            oar(r,i);
            arm(r.in,kit.jacket,skin);
            arm(r.out,kit.jacket,skin);
        }

        RowPose.Point h=r.head;
        double scale=view.k(b.worldX(h.x,h.y,h.z),b.worldY(h.x,h.y,h.z),b.worldZ(h.x,h.y,h.z));
        double angle=yaw+r.look;
        headX[i]=x(h.x,h.y,h.z);headY[i]=y(h.x,h.y,h.z);
        if(painted){
            painting.head(headX[i],headY[i],scale,angle,r.roll-b.roll,depth(h)-.105);
            return;
        }
        if(Math.cos(angle)<0)hair(id,r);
        art.draw(p,true,id,headX[i],headY[i],scale,angle,r.roll-b.roll,1,depth(h)-.105,0);
        if(Math.cos(angle)>=0)hair(id,r);
    }

    private void sketchLeg(Outfit kit){
        RowPose.Point h=leg.hip,k=leg.knee,a=leg.ankle;
        double fit=kit.pants.fit,x=a.x+LegPose.TOE*Math.sin(leg.toeYaw),y=a.y+LegPose.TOE*Math.cos(leg.toeYaw);
        int cloth=kit.pants.colour,style=kit.pants.style,trim=kit.pants.trim;
        Outfit.Item boot=kit.boots;
        bar(h.x,h.y,h.z,k.x,k.y,k.z,.183*fit,OUTLINE);
        bar(h.x,h.y,h.z,k.x,k.y,k.z,.15*fit,cloth,.014);
        if(style==1)bar(h.x*.75+k.x*.25,h.y*.75+k.y*.25,h.z*.75+k.z*.25+.055,
            k.x,k.y,k.z+.055,.035,trim,.032);
        bar(k.x,k.y,k.z,a.x,a.y,a.z,.143*fit,OUTLINE);
        bar(k.x,k.y,k.z,a.x,a.y,a.z,.110*fit,mix(OUTLINE,cloth,.77),.014);
        if(style==2)bar(h.x*.6+k.x*.4,h.y*.6+k.y*.4,h.z*.6+k.z*.4+.06,
            h.x*.38+k.x*.62,h.y*.38+k.y*.62,h.z*.38+k.z*.62+.06,.095,trim,.044);
        if(style==3)bead(k.x,k.y,k.z+.01,.089,.074,trim);
        if(style==4)bead(k.x*.2+a.x*.8,k.y*.2+a.y*.8,k.z*.2+a.z*.8,.068,.027,trim);
        if(boot.style!=Outfit.SNEAKERS){
            double t=boot.style==Outfit.WADERS?0:.23;
            double mx=k.x+t*(a.x-k.x),my=k.y+t*(a.y-k.y),mz=k.z+t*(a.z-k.z);
            bar(mx,my,mz,a.x,a.y,a.z,.16,OUTLINE,.047);
            bar(mx,my,mz,a.x,a.y,a.z,.137,boot.colour,.057);
            bead(mx,my,mz,.082,.04,boot.trim);
            if(boot.style==Outfit.WADERS){
                bar(.65*h.x+.35*k.x,.65*h.y+.35*k.y,.65*h.z+.35*k.z,k.x,k.y,k.z,.202,boot.colour,.08);
                bead(k.x,k.y,k.z,.106,.095,OUTLINE);
            }
        }
        bar(a.x,a.y,a.z-.035,x,y,a.z-.035,.123*boot.fit,OUTLINE);
        bar(a.x,a.y,a.z-.015,x,y,a.z-.015,.094*boot.fit,boot.colour,.014);
        bead((a.x+x)*.5,(a.y+y)*.5,a.z+.035,.043,.016,boot.trim);
    }

    void paintedTorso(RowPose r,double yaw){
        // Underpaint both sleeves before the jacket writes the depth of its
        // translucent fringe. The depth test still protects the nearer arm.
        painting.arm(r,true,yaw);
        painting.arm(r,false,yaw);
        torso(r,painting.person(),yaw);
    }

    void torso(RowPose r,int id,double yaw){
        RowPose.Point n=r.neck,a=r.hip;
        double u=(n.x+a.x)*.5,v=(n.y+a.y)*.5,w=(n.z+a.z)*.5;
        double scale=view.k(b.worldX(u,v,w),b.worldY(u,v,w),b.worldZ(u,v,w));
        double right=x(n.x,n.y,n.z)-x(a.x,a.y,a.z);
        double up=y(n.x,n.y,n.z)-y(a.x,a.y,a.z);
        double roll=-Math.atan2(right,Math.max(up,.19*scale));
        double stretch=.57+.43*Math.min(1.52,Math.sqrt(right*right+up*up)/(.36*scale));
        if(drawn){
            // Smooth the point at which a nearly end-on spine used to hit
            // the hard pitch limit. Keep the anchor at the hip/neck midpoint.
            double gap=up-.19*scale;
            roll=-Math.atan2(right,.5*(up+.19*scale+Math.sqrt(gap*gap+.0016*scale*scale)));
            double base=depth(u,v,w)-.075,slope=(depth(n)-depth(a))*.65;
            double cx=x(u,v,w),cy=y(u,v,w);
            double fit=scale*(1+(Crew.TEAM[id].kg-60)*.002);
            painting.jacket.draw(p,r,painting.kit.jacket,cx,cy,fit,yaw+r.twist,roll,stretch,base,slope);
            painting.badge(cx,cy,fit,yaw+r.twist,roll,stretch,base,slope);
            return;
        }
        art.draw(p,false,id,x(u,v,w),y(u,v,w),scale,yaw+r.twist,roll,stretch,
            depth(u,v,w)-.075,(depth(n)-depth(a))*.65);
    }

    void arm(RowPose.Arm a,Outfit.Item jacket,int skin){
        RowPose.Point root=a.root,e=a.elbow,h=a.hand;
        int coat=jacket.colour;
        int shade=mix(OUTLINE,coat,.55),light=mix(coat,0xffe1a5,.24);
        double fit=jacket.fit;
        bar(root.x,root.y,root.z,e.x,e.y,e.z,.161*fit,OUTLINE);
        bar(e.x,e.y,e.z,h.x,h.y,h.z,.136*fit,OUTLINE);
        bar(root.x,root.y,root.z,e.x,e.y,e.z,.131*fit,shade);
        bar(root.x,root.y,root.z+.017,e.x,e.y,e.z+.018,.105*fit,coat,.027);
        bar(e.x,e.y,e.z,h.x,h.y,h.z,.110*fit,shade);
        bar(e.x,e.y,e.z+.018,h.x,h.y,h.z+.015,.082*fit,light,.027);
        if(jacket.style==Outfit.SPORT)
            bar(root.x,root.y,root.z+.06,e.x,e.y,e.z+.06,.029,jacket.trim,.04);
        else {
            int bands=jacket.style==Outfit.WALK?3:1;
            for(int j=0;j<bands;j++){
                double u=.24+j*.24;
                bead(e.x+u*(root.x-e.x),e.y+u*(root.y-e.y),e.z+u*(root.z-e.z),.063,
                    jacket.style==Outfit.FIELD?.052:.02,jacket.trim);
            }
        }
        bead(h.x*.79+e.x*.21,h.y*.79+e.y*.21,h.z*.79+e.z*.21,.069,.064,OUTLINE);
        glove(h,skin);
    }
    void glove(RowPose.Point h,int skin){
        bead(h.x,h.y,h.z,.071,.066,OUTLINE);
        bead(h.x,h.y,h.z+.007,.056,.052,skin);
        bead(h.x+.021,h.y,h.z+.033,.021,.016,mix(skin,0xffffcd,.53));
    }

    // Derive the handle from the rigid shaft, even after both hands let go.
    void oar(RowPose r,int i){
        RowPose.Point l=r.blade,top=handle,d=r.axis;
        top.along(l,d,RowPose.TOP);
        double ax=l.x+d.x*.225,ay=l.y+d.y*.225,az=l.z+d.z*.225;
        bar(ax,ay,az,top.x,top.y,top.z,.052,OUTLINE);
        bar(ax,ay,az,top.x,top.y,top.z,.027,0xc5d5d4);
        bar(top.x-.085,top.y,top.z,top.x+.085,top.y,top.z,.053,OUTLINE);
        double dx=d.x*.233,dy=d.y*.233,dz=d.z*.233;
        double wet=Math.min(1,Math.max(0,(.11-b.worldZ(l.x,l.y,l.z))/.22));
        int c=mix(0xffbe39,0x986335,wet);
        bar(l.x+dx,l.y+dy,l.z+dz,l.x-dx,l.y-dy,l.z-dz,.17,0x5a3a37,.022);
        bar(l.x+dx,l.y+dy,l.z+dz,l.x-dx,l.y-dy,l.z-dz,.139,c,.038);
        bar(l.x+dx,l.y+dy,l.z+dz,l.x-dx,l.y-dy,l.z-dz,.036,mix(c,0xfff6d0,.45),.053);
    }

    void splash(int i){
        double lx=b.bladeX(i),ly=b.bladeY(i),lz=b.bladeZ(i);
        double wet=Math.min(1,Math.max(0,(.11-b.worldZ(lx,ly,lz))/.22));
        if(wet>0){
            for(int j=0;b.stroking(i)&&j<7;j++){
                double t=(view.now*3.5+i*.372+j*.142857)%1;
                double u=lx+((i&1)==0?-1:1)*t*(.12+.048*j),v=ly+t*.046*(j-2);
                double z=.03+.70*t*(1-t)*wet;
                p.oval(x(u,v,z),y(u,v,z),view.zoom*.035,view.zoom*.023,0xffefcc,(1-t)*wet);
            }
            p.oval(x(lx,ly,.028),y(lx,ly,.028),view.zoom*.168,view.zoom*.036,0xfff4d7,.60*wet);
        }
    }

    void hair(int id,RowPose r){
        if(id!=0&&id!=8)return;
        RowPose.Point h=r.head;
        double sn=Math.sin(r.look),cs=Math.cos(r.look);
        int color=id==0?0x4e2e31:0x4a2d33;
        for(int side=id==0?-1:1;side<=1;side+=2){
            double off=id==0?side*.113:0;
            double hx=h.x+off*cs-.148*sn,hy=h.y-off*sn-.148*cs,hz=h.z+.01;
            double sway=.05*Math.sin(view.now*4+id)+.16*r.lag;
            for(int n=0;n<5;n++){
                double k=(n+1)*.2;
                double tx=h.x+off*cs-(.15+k*.122)*sn+k*sway+.013*side*(n%2);
                double ty=h.y-off*sn-(.15+k*.122)*cs+k*.43*r.lag;
                double tz=h.z-k*(id==0?.345:.239)+.015*Math.sin(view.now*4-k);
                double width=(id==0?.093:.158)*(1-.40*k);
                bar(hx,hy,hz,tx,ty,tz,width+.023,OUTLINE);
                bar(hx,hy,hz,tx,ty,tz,width,n%2==0?color:mix(color,0xffaa68,.17));
                hx=tx;hy=ty;hz=tz;
            }
            bead(hx,hy,hz,.044,.041,id==0?0xed6541:0xffc444);
        }
    }
}
