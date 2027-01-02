package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import static ru.eljah.ushu.Paint.mix;

/** A projected frame, twin tubes and jointed crew. All coordinates are in boat metres. */
final class Raft {
    private final Paint p;
    private Boat b;
    ru.eljah.ushu.sim.RaftDamage frame(){return b.damage;}
    private final CrewArt activities;
    private final TaskArt tasks;
    private final OverboardArt rescue;
    private double studySeconds;
    private MatchOrders orders(){
        return race.fleet!=null&&race.fleet.withEffort?race.fleet.orders[race.slot]:null;
    }
    private Outfit kit(int i){
        Outfit base=cast.outfit(i);
        if(orders()==null)return base;
        CrewLife life=orders().life(i);
        TaskPose task=motion.poses[i].task;
        if(task.dressed())return motion.change[i].worn(base,cast.at(i).gear,task.to,false);
        return motion.clothing[i].worn(base,cast.at(i).gear,CrewArt.Layer.current(life),life.wet());
    }
    private final RiverView view;
    private final Crew crew;
    private Race race;
    private Crew cast;
    private final PaddlerArt art=new PaddlerArt();
    private final LegPose leg=new LegPose();
    private final HullArt hull=new HullArt();
    private final DepthInk ink;
    final LimbArt limbs;
    final FootArt feet;
    private SwimArt swimArt;
    private Illustration painting;
    // Only the temporally filtered joints and wake belong to an individual
    // craft. All textures, shaders and scratch geometry belong to this view.
    private final class Motion {
        final RowPose[] poses=new RowPose[6];
        final PaddleInk paddles=new PaddleInk(Raft.this,view,ink);
        double wake;
        boolean distant;
        final CrewArt.Clothing[] clothing=new CrewArt.Clothing[6],change=new CrewArt.Clothing[6];
        Motion(){
            for(int i=0;i<poses.length;i++){
                poses[i]=new RowPose();
                clothing[i]=new CrewArt.Clothing(i);
                change[i]=new CrewArt.Clothing(i);
            }
        }
        void reset(){
            for(RowPose pose:poses)pose.reset();
            paddles.reset();
            wake=0;
        }
    }
    private final Motion player;
    private Motion motion;
    private Fleet active;
    private Motion[] fleetMotion;
    private int[] visible;
    private double[] distances;
    private double origin;
    double studyTime;
    CrewArt.Layer studyLayer;
    private final StudyManeuver maneuver=new StudyManeuver();
    int studyAction;
    double maneuver(int seat,int action,double phase){
        studyAction=action;
        studySeconds=StudyManeuver.seconds(action)*phase;
        double clock=maneuver.pose(b,seat,action,phase);
        for(int i=0;i<6;i++){
            RowPose r=player.poses[i];
            r.reset();
            r.resting=false;
            r.update(b,i,comparison.seats[i],clock);
            if(i==seat&&action==StudyManeuver.EXHAUSTED)
                r.previewRest(comparison.seats[i],studySeconds);
            if(i==seat&&action==StudyManeuver.OVERBOARD)
                OverboardPose.preview(r,b,seat,comparison.seats[i],studySeconds,clock);
        }
        return clock;
    }
    CrewArt.Layer preview=CrewArt.Layer.DAY;
    boolean drawn=true,solo;
    int focusSeat;
    private boolean underway;
    Crew comparison;
    final StudyStroke stroke=new StudyStroke();
    double pose(double phase,boolean reverse){
        studyAction=0;
        for(RowPose r:player.poses)r.resting=false;
        return stroke.seek(b,comparison,player.poses,reverse,phase);
    }
    void previewTask(int seat,int action,CrewArt.Layer target,double phase){
        if(action==CrewLife.IDLE)return;
        studyAction=action;
        RowPose r=player.poses[seat];
        b.restPaddles(); // The other five poses have already been sampled.
        r.task.play(r,b,seat,comparison.seats[seat],action,phase,studyLayer,target,false,0);
    }
    void use(Boat boat){
        b=boat;
        race=view.race;
        clearTrails();
        leaveStudy();
    }
    void clearTrails(){
        player.reset();
        active=null;
        fleetMotion=null;
    }
    void leaveStudy(){
        comparison=null;solo=false;studyAction=0;studyLayer=null;
        for(RowPose pose:player.poses)pose.reset();
    }
    void dispose(){
        art.dispose();hull.dispose();ink.dispose();
        if(painting!=null)painting.dispose();
        if(swimArt!=null)swimArt.dispose();
    }
    double scale(double x,double y,double z){
        return view.k(b.worldX(x,y,z),b.worldY(x,y,z),b.worldZ(x,y,z));
    }
    final double[] headX=new double[6],headY=new double[6];
    private final int[] order=new int[9];
    private static final int OUTLINE=0x252938;

    Raft(RiverView view,Crew crew){
        this.view=view; this.crew=crew; p=view.p; b=view.b; ink=new DepthInk(p);
        race=view.race; cast=crew;activities=new CrewArt(this,view);
        tasks=new TaskArt(this,ink);
        rescue=new OverboardArt(this,ink);
        limbs=new LimbArt(this,ink);
        feet=new FootArt(this,ink);
        motion=player=new Motion();
    }
    Boat boat(){return b;}
    double x(double a,double f,double z){
        return view.x(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    double y(double a,double f,double z){
        return view.y(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    double depth(double a,double f,double z){
        return worldDepth(b.worldX(a,f,z),b.worldY(a,f,z),b.worldZ(a,f,z));
    }
    // The local depth buffer spans only +/-8 m. World positions are still
    // projected about the camera boat, but each hull has its own depth zero.
    double worldDepth(double e,double n,double h){return DepthInk.distance(view.forward(e,n)-origin,h);}
    void project(float[] vertices){
        for(int i=0;i<vertices.length;i+=5){
            double x=vertices[i],y=vertices[i+1],z=vertices[i+2];
            double e=b.worldX(x,y,z),n=b.worldY(x,y,z),h=b.worldZ(x,y,z);
            vertices[i]=(float)view.x(e,n,h);
            vertices[i+1]=(float)view.y(e,n,h);
            vertices[i+2]=DepthInk.packed(worldDepth(e,n,h));
        }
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
    private void ripples(){
        // Contact strip follows the two curved waterlines. Its strength follows
        // velocity relative to the current, so a drifting boat leaves no foam.
        double dx=b.vx-race.river.vx(b.x,b.y),dy=b.vy-race.river.vy(b.x,b.y);
        double speed=Math.sqrt(dx*dx+dy*dy);
        double wake=motion.wake=Math.min(1,speed*.8),pixels=view.k(b.x,b.y,0);
        double slip=dx*Math.cos(b.yaw)-dy*Math.sin(b.yaw);
        double direction=(dx*Math.sin(b.yaw)+dy*Math.cos(b.yaw))<-.05?-1:1;
        for(int side=-1;side<=1;side+=2){
            int tube=side<0?0:1;
            double a=b.damage.offset(tube,0);
            for(int j=0;j<24;j++){
                double f=j*.20-2.4,g=f+.20;
                double r=.40*Math.sqrt(Math.max(0,1-Math.pow(f/2.4,8)));
                double q=.40*Math.sqrt(Math.max(0,1-Math.pow(g/2.4,8)));
                double start=b.damage.offset(tube,f),end=b.damage.offset(tube,g);
                p.quad(x(start-r,f,0),y(start-r,f,0),x(start+r,f,0),y(start+r,f,0),
                    x(end+q,g,0),y(end+q,g,0),x(end-q,g,0),y(end-q,g,0),0x10272c,.46);
            }
            for(int i=0;i<48;i+=pixels<12?4:1){
                double t=(view.now*.48+i*.618033+1+side*.155)%1;
                double d=RiverView.noise(17*i+side*593);
                double s=a+side*(.30+t*t*(.4+.58*d)+.033*Math.sin(i*13+view.now*7))-slip*t*t*.41;
                double v=direction*(2.05-6.9*t),scale=pixels*(.013+.021*d);
                double fade=(1-t)*(.18+.8*d)*wake;
                p.line(x(s,v,0),y(s,v,0),x(s+.07*t*side,v-direction*(.06+d*.14),0),
                    y(s+.07*t*side,v-direction*(.06+d*.14),0),scale,0xfff8de,fade);
                if(i%2==0)p.oval(x(s,v,0),y(s,v,0),scale*1.7,scale*.86,0xfff8de,fade*.71);
            }
        }
    }
    private boolean update(int i,RowPose pose){
        int id=cast.seats[i];
        return pose.updateAboard(b,i,id,view.now,motion.distant,orders(),race.trip.active&&race.trip.out(id));
    }
    private void water(){
        ripples();
        for(int i=0;i<6;i++){
            RowPose pose=motion.poses[i];
            boolean active=update(i,pose);
            motion.paddles.trail(race,pose,i,active&&b.busy(i));
        }
    }
    private void select(Race selected,Crew occupants,Motion state){
        race=selected;b=selected.boat;cast=occupants;motion=state;
        origin=view.forward(b.x,b.y);
    }
    private boolean inFrame(Race other){
        // Compare actual projected positions even on adjacent meanders.
        if(other.station<view.window.first-5||other.station>view.window.last+5)return false;
        Boat q=other.boat;
        double x=view.x(q.x,q.y,.65),y=view.y(q.x,q.y,.65);
        double pad=5*view.k(q.x,q.y,2);
        return x>=-pad&&x<=p.w+pad&&y>=-pad&&y<=p.h+pad;
    }
    // Signed metres along the camera, not chainage or radial distance. Keep
    // the whole foreground and two extra hull lengths beyond the passing zone.
    private static final double EXTRA_DETAIL=2*Boat.LENGTH;
    static boolean distant(int slot,boolean previous,double forward,double scale){
        if(slot==0)return false;
        return previous?forward>5+EXTRA_DETAIL&&scale<52:forward>7+EXTRA_DETAIL&&scale<44;
    }
    void fleet(Fleet group){
        if(group==null){draw(false);return;}
        int count=group.races.length,local=view.race.slot;
        if(active!=group||fleetMotion[local]!=player){
            active=group;
            fleetMotion=new Motion[count];fleetMotion[local]=player;
            visible=new int[count];distances=new double[count];
        }
        int size=0;
        for(int i=0;i<count;i++){
            Race member=group.races[i];
            if(i!=local&&((member.done&&!group.moored(i))||!inFrame(member)))continue;
            if(fleetMotion[i]==null)fleetMotion[i]=new Motion();
            Boat q=member.boat;
            Motion state=fleetMotion[i];
            double forward=view.forward(q.x,q.y);
            boolean far=distant(i-local,state.distant,forward,view.k(q.x,q.y,.65));
            if(state.distant!=far){
                state.distant=far;
                // Keep the joint filters continuous, but never join a stale
                // ribbon of foam to the blade when the boat comes back.
                state.paddles.reset();
            }
            double depth=distances[i]=DepthInk.distance(forward,q.z);
            int j=size++;
            while(j>0&&distances[visible[j-1]]<depth){visible[j]=visible[j-1];j--;}
            visible[j]=i;
        }
        // All paddle trails belong below every hull. Draw all hulls back to
        // front, then restore the camera crew for input picking and the HUD.
        underway=true;
        for(int pass=0;pass<2;pass++)for(int j=0;j<size;j++){
            int i=visible[j];
            select(group.races[i],group.crews[i],fleetMotion[i]);
            boolean moored=group.moored(i)||group.ashore(i);
            if(motion.distant){
                if(pass==0){if(!moored)distantWater(group.onBank(i));}
                else distantBody(moored);
            }else if(pass==0){if(!moored)water();}
            else body(false,moored);
            if(pass==1){
                if(moored)view.camp.work(group,i,art);
                activities.number(race);
            }
        }
        select(view.race,group.crews[local],player);
    }
    private void distantWater(boolean waiting){
        double k=view.k(b.x,b.y,0);
        for(int side=-1;side<=1;side+=2){
            double a=b.damage.offset(side<0?0:1,-2.2),z=b.damage.offset(side<0?0:1,2.2);
            p.line(x(a,-2.2,0),y(a,-2.2,0),x(z,2.2,0),y(z,2.2,0),.68*k,0x10272c,.42);
        }
        // Same blade and pose each frame. Only the little surface glint
        // remains at this distance, with no wake particles or trail simulation.
        for(int i=0;i<6;i++){
            RowPose pose=motion.poses[i];
            if(!update(i,pose)||waiting||!b.stroking(i))continue;
            RowPose.Point t=pose.blade;
            double height=b.worldZ(t.x,t.y,t.z);
            if(height>.06)continue;
            double e=b.worldX(t.x,t.y,t.z),n=b.worldY(t.x,t.y,t.z);
            double u=view.x(e,n,0),v=view.y(e,n,0);
            if(view.waterOnScreen.covers(u,v))p.oval(u,v,.16*k,.055*k,0xfff8de,.56);
        }
    }
    private boolean packed(boolean moored){
        return !moored||CampArt.elapsed(race.fleet,race.slot)<2;
    }
    private void distantBody(boolean moored){
        double angle=b.yaw-view.yaw;
        hull.draw(this,p,-1,0,angle,true);
        ink.begin();
        if(packed(moored)){
            for(int i=0;i<6;i++)hull.draw(this,p,3+i,LoadPlan.bag(i).y,angle,true);
            for(int i=0;i<3;i++)hull.draw(this,p,i,LoadPlan.bayY(i),angle,true);
        }
        if(!moored){
            // The entire crew shares one solid-ink batch and one atlas batch.
            // Per-vertex depth still orders sleeves, blades, baggage and faces.
            boolean swimming=waterMask();
            for(int i=0;i<6;i++)distantLimbs(i);
            art.beginDistant(p);
            for(int i=0;i<6;i++){
                RowPose pose=motion.poses[i];
                RowPose.Point hip=pose.hip,neck=pose.neck,h=pose.head;
                double a=(hip.x+neck.x)*.5,f=(hip.y+neck.y)*.5,z=(hip.z+neck.z)*.5;
                if(kit(i).jacket.torso>=0){
                    double roll=pose.roll-b.roll;
                    if(pose.reclined>0||pose.overboard>=0){
                        double right=x(neck.x,neck.y,neck.z)-x(hip.x,hip.y,hip.z);
                        double up=y(neck.x,neck.y,neck.z)-y(hip.x,hip.y,hip.z);
                        roll=-Math.atan2(right,Math.max(up,.19*scale(a,f,z)));
                    }
                    art.distant(p,false,kit(i).jacket.torso,x(a,f,z),y(a,f,z),scale(a,f,z),
                        angle+pose.twist,roll,depth(a,f,z)-.075,(depth(neck)-depth(hip))*.65);
                }
                art.distant(p,true,cast.seats[i],x(h.x,h.y,h.z),y(h.x,h.y,h.z),scale(h.x,h.y,h.z),
                    angle+pose.look,pose.headRoll(angle)-b.roll,depth(h)-pose.faceDepth(angle),0);
            }
            if(swimming)for(int i=0;i<6;i++)rescue.draw(motion.poses[i],i,true);
        }
        ink.end();
    }
    // COAT from tools/BakePaddlers.java, indexed by the torso tile, not by
    // the paddler. The painted jacket and the small atlas use different dyes.
    private static final int[] COAT={0x15858a,0x354d79,0x853a53,0x647043,0xbf3931,
        0x873b70,0xe8a12a,0x265990,0x6f8541};
    private void distantLimbs(int i){
        RowPose pose=motion.poses[i];
        Outfit kit=kit(i);
        boolean swim=kit.boots==Outfit.BAREFOOT;
        int skin=Complexion.SKIN;
        boolean rain=kit.jacket.style==Outfit.RAIN;
        if(swim){
            // The swimsuit stays in the solid ink batch at a distance.
            RowPose.Point h=pose.hip,n=pose.neck;
            segment(h,n,.26,skin);
            segment(pose.in.root,pose.out.root,.126,skin);
            bead(h.x,h.y,h.z+.026,.162,.085,kit.pants.colour);
            if(cast.at(i).gear.kind==Crew.Swimwear.BIKINI)
                bead(h.x*.32+n.x*.68,h.y*.32+n.y*.68,h.z*.32+n.z*.68,.155,.071,kit.jacket.colour);
        }else if(rain){
            // One solid outer silhouette. Never draw the atlas vest on top.
            RowPose.Point h=pose.hip,n=pose.neck;
            int shell=kit.jacket.colour;
            bar(h.x,h.y,h.z+.045,n.x,n.y,n.z-.11,.47,shell,.125);
            bead(h.x,h.y,h.z,.286,.141,shell);
            bead(n.x,n.y,n.z-.04,.197,.114,mix(shell,kit.jacket.trim,.37));
        }
        int cloth=swim?skin:rain?kit.jacket.colour:COAT[kit.jacket.torso];
        int edge=mix(OUTLINE,kit.jacket.trim,.25);
        for(int sign=-1;sign<=1;sign+=2){
            leg.solve(i,sign,view.now+cast.seats[i]*4.17,pose);
            if(pose.overboard<0)leg.push(b,pose,i,sign);
            if(swim)activities.swimLeg(leg,sign,cast.at(i).gear,kit.pants,true);
            else{
                segment(leg.hip,leg.knee,.17,kit.pants.colour);
                segment(leg.knee,leg.ankle,.14,kit.boots.colour);
                if(b.push(i).active())simpleFoot(leg,kit.boots.colour);
            }
            RowPose.Arm arm=sign<0?pose.in:pose.out;
            sleeve(arm.root,arm.elbow,.086*kit.jacket.fit,cloth,edge);
            sleeve(arm.elbow,arm.hand,.070*kit.jacket.fit,cloth,edge);
        }
        if(pose.task.active())tasks.draw(pose,cast.at(i).gear,cast.outfit(i),true);
        RowPose.Point t=pose.blade,d=pose.axis;
        double top=RowPose.TOP;
        bar(t.x,t.y,t.z,t.x+top*d.x,t.y+top*d.y,t.z+top*d.z,.052,0x403233);
        bar(t.x-.22*d.x,t.y-.22*d.y,t.z-.22*d.z,t.x+.20*d.x,t.y+.20*d.y,t.z+.20*d.z,
            .153,b.worldZ(t.x,t.y,t.z)<0?0xb98944:0xffbc4a,.025);
    }
    private void sleeve(RowPose.Point a,RowPose.Point b,double radius,int cloth,int edge){
        ink.sleeve(x(a.x,a.y,a.z),y(a.x,a.y,a.z),depth(a)-.04,
                   x(b.x,b.y,b.z),y(b.x,b.y,b.z),depth(b)-.04,
                   scale(a.x,a.y,a.z)*radius,cloth,edge);
    }
    private void segment(RowPose.Point a,RowPose.Point b,double width,int colour){
        bar(a.x,a.y,a.z,b.x,b.y,b.z,width,colour);
    }
    void draw(boolean studio){
        select(view.race,crew,player);
        underway=!studio;
        if(!studio)water();
        body(studio,false);
    }
    private boolean waterMask(){
        for(RowPose pose:motion.poses)if(pose.overboard>=0){
            ink.water(view,origin);
            return true;
        }
        return false;
    }
    private void body(boolean studio,boolean moored){
        double angle=b.yaw-view.yaw;
        hull.draw(this,p,-1,0,angle);
        if(!studio&&!moored&&(race.fleet==null||!race.fleet.onBank(race.slot))){
            double pixels=view.k(b.x,b.y,0);
            for(int side=-1;side<=1;side+=2){
                double u=b.damage.offset(side<0?0:1,-2.29);
                for(int i=0;i<10;i++){
                    double offset=(i-4.5)*.044;
                    double f=-2.29+.064*Math.cos(i+view.now*3)+.15*Math.abs(offset);
                    p.oval(x(u+offset,f,0),y(u+offset,f,0),pixels*.05,pixels*.023,
                        0xf5edca,(.12+.42*motion.wake)*(.6+.4*Math.cos(i*31+view.now*5)));
                }
            }
        }
        // Coarse back-to-front order keeps translucent edges smooth. The depth
        // test resolves overlaps between different limbs and different paddlers.
        ink.begin();
        if(studio&&studyAction==StudyManeuver.PUSH)StudyLog.draw(this,ink,maneuver);
        boolean loaded=packed(moored);
        if(loaded)for(int i=0;i<6;i++)hull.draw(this,p,3+i,LoadPlan.bag(i).y,angle);
        for(int i=0;i<order.length;i++){
            int j=i;
            while(j>0&&depth(order[j-1])<depth(i)){order[j]=order[j-1];j--;}
            order[j]=i;
        }
        for(int i:order) {
            if(i<6){if(!moored&&motion.poses[i].overboard<0)paddler(i);}
            else if(loaded)hull.draw(this,p,i-6,LoadPlan.bayY(i-6),angle);
        }
        if(!solo&&!moored&&motion==player)view.wildlife.dog(this,studio);
        // Keep the submerged blades of seated paddlers visible. Only the
        // people in the water need the depth cut at the river surface.
        if(!moored&&waterMask())for(int i=0;i<6;i++){
            RowPose pose=motion.poses[i];
            if(pose.overboard<0||solo&&i!=focusSeat)continue;
            paddler(i);
            rescue.draw(pose,i,false);
        }
        if(studio&&studyAction==StudyManeuver.OVERBOARD)
            StudyBough.draw(this,ink,focusSeat,player.poses[focusSeat],studySeconds);
        ink.end();
    }
    double depth(int i){
        double a=i<6?Boat.seatX(i):0,f=i<6?Boat.seatY(i):LoadPlan.bayY(i-6);
        return view.forward(b.worldX(a,f,.65),b.worldY(a,f,.65));
    }

    void paddler(int i){
        Crew occupants=comparison==null?cast:comparison;
        int id=occupants.seats[i];
        if(solo&&i!=focusSeat)return;
        Crew.Friend person=occupants.at(i);
        CrewLife life=underway&&orders()!=null?orders().life(i):null;
        RowPose r=motion.poses[i];
        if(!underway&&comparison==null)r.update(b,i,id,view.now);
        TaskPose task=r.task;
        CrewArt.Layer layer=underway?CrewArt.Layer.current(life):preview;
        if(!underway&&comparison!=null&&i==focusSeat)layer=studyLayer;
        boolean wet=life!=null?life.wet():studyAction==StudyManeuver.OVERBOARD
                &&i==focusSeat&&studySeconds>=StudyManeuver.OVERBOARD_START;
        Outfit base=occupants.outfit(i);
        Outfit before=motion.clothing[i].worn(base,person.gear,layer,wet);
        Outfit after=task.changing()?motion.change[i].worn(base,person.gear,task.to,false):before;
        boolean painted=drawn;
        if(painted&&painting==null)painting=new Illustration(this,p);
        Expedition days=race.trip;
        boolean onTrip=underway&&days.active;
        boolean resting=task.active()||r.resting&&(underway||studyAction==StudyManeuver.EXHAUSTED||studyAction==StudyManeuver.OVERBOARD);
        if(!resting&&onTrip&&!b.push(i).active())r.expression(id,days.day,view.now,days.exhausted(id));
        double yaw=b.yaw-view.yaw,clock=comparison==null?view.now:studyTime;
        double shell=task.shell();
        boolean sliding=shell>0&&shell<1;
        Outfit kit=task.dressed()?after:before;
        if(sliding)kit=task.from==CrewArt.Layer.RAIN?after:before;
        if(painted)painting.select(id,wet&&!task.dressed(),kit);
        if(studyAction==StudyManeuver.EXHAUSTED&&!underway&&i==focusSeat)clock=view.now;
        for(int sign=-1;sign<=1;sign+=2){
            Outfit lower=task.trousers()?after:before;
            if(painted)painting.kit=lower;
            leg.solve(i,sign,clock+id*4.17,resting?r:null);
            if(!resting&&(underway||studyAction==StudyManeuver.PUSH))leg.push(b,r,i,sign);
            if(lower.boots==Outfit.BAREFOOT){
                if(painted)painting.legs.swim(leg,yaw,sign,person.gear);
                else activities.swimLeg(leg,sign,person.gear,lower.pants,false);
            }else if(painted)painting.legs.draw(leg,yaw,sign);
            else sketchLeg(lower);
        }
        // Both sleeves travel with the same top. A partially gathered
        // shell still reveals the layer beneath its moving hem.
        if(!painted&&kit.jacket.torso>=0)torso(r,kit.jacket.torso,yaw);
        motion.paddles.draw(r,i,underway&&r.overboard<0);
        Outfit sleeves=task.dressed()?after:before;
        arm(r,true,sleeves,yaw);
        arm(r,false,sleeves,yaw);
        if(painted)painting.kit=kit;
        if(kit.jacket.torso>=0){
            if(painted)torso(r,id,yaw);
        }else waterLayer(r,person,kit.jacket,1);
        if(sliding)waterLayer(r,person,(task.from==CrewArt.Layer.RAIN?before:after).jacket,shell);
        if(task.active())tasks.draw(r,person.gear,base,false);

        RowPose.Point h=r.head;
        double scale=view.k(b.worldX(h.x,h.y,h.z),b.worldY(h.x,h.y,h.z),b.worldZ(h.x,h.y,h.z));
        double angle=yaw+r.look;
        double hx=x(h.x,h.y,h.z),hy=y(h.x,h.y,h.z);
        if(motion==player){headX[i]=hx;headY[i]=hy;}
        if(painted){
            painting.head(hx,hy,scale,angle,r.headRoll(yaw)-b.roll,depth(h)-r.faceDepth(yaw));
            return;
        }
        if(Math.cos(angle)<0)hair(id,r);
        art.draw(p,true,id,hx,hy,scale,angle,r.headRoll(yaw)-b.roll,1,depth(h)-r.faceDepth(yaw),0);
        if(Math.cos(angle)>=0)hair(id,r);
    }

    private void waterLayer(RowPose r,Crew.Friend person,Outfit.Item jacket,double coverage){
        if(swimArt==null)swimArt=new SwimArt();
        swimArt.draw(p,this,r,person,leg.turn,jacket,coverage);
    }
    private void arm(RowPose r,boolean inner,Outfit kit,double yaw){
        RowPose.Arm a=inner?r.in:r.out;
        if(drawn){
            painting.kit=kit;
            if(kit.boots==Outfit.BAREFOOT){
                limbs.arm(a);
                painting.grip(r,inner,yaw);
            }else painting.arm(r,inner,yaw);
        }else if(kit.boots==Outfit.BAREFOOT)bareArm(a,Complexion.SKIN);
        else arm(a,kit.jacket,Complexion.SKIN);
    }

    void simpleFoot(LegPose pose,int colour){
        RowPose.Point a=pose.ankle;
        double z=a.z-LegPose.SOLE+.056;
        bar(a.x,a.y,z,pose.toeX(),pose.toeY(),z,.112,colour);
    }
    private void sketchLeg(Outfit kit){
        RowPose.Point h=leg.hip,k=leg.knee,a=leg.ankle;
        double fit=kit.pants.fit,x=leg.toeX(),y=leg.toeY();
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

    private void bareArm(RowPose.Arm a,int skin){
        sleeve(a.root,a.elbow,.061,skin,OUTLINE);
        sleeve(a.elbow,a.hand,.051,mix(skin,0xffe8a2,.13),OUTLINE);
        glove(a.hand,skin);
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
        if(jacket.style==Outfit.SPORT||jacket.style==Outfit.RAIN)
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
