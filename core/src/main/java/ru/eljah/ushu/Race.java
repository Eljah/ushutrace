package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.StrokeLimits;

/** One continuous reach. A portage starts a fresh local frame and carries the crew and clock. */
final class Race implements Boat.Obstacles {
    Fleet fleet;
    int slot;
    private MatchOrders input(){return fleet==null||fleet.applying?null:fleet.orders[slot];}

    // Only UI commands go to the wire. Replayed server inputs and the
    // simulated captains must never echo a command back to the server.
    private boolean send(int kind,int target,double[] x,double[] y,int n,double dt){
        if(fleet==null||fleet.stepping||fleet.online==null)return false;
        if(slot==fleet.viewer)fleet.online.order(kind,target,x,y,n,dt);
        return true;
    }

    TreeGap[] gaps;
    WoodFlow wood;
    IslandWood islandWood;
    private final JourneyWood route;
    private double launch;
    int milestones;
    boolean journey(){return route!=null;}
    int totalMilestones(){return (int)(length()/River.LENGTH);}
    double woodNoise(){return wood.noise(boat);}
    final Flood flood;
    // 0 = a continuous descent or a local training run, 1..3 = selected reaches, 4 = the mill.
    final int stage;
    final MillTrial mill;
    final ReachLandmarks landmarks;
    final MillLog log;
    final double stageStart;
    private final int previousPenalty;
    final boolean practice;
    double length(){return journey()?((GeoRiver)river).remaining():stage==0?River.LENGTH:mill==null?Expedition.LEG:MillTrial.LENGTH;}
    double practiceStation(){return stage==0?station:(stage-1)*Expedition.LEG+Math.max(0,Math.min(length(),station));}
    final Expedition trip=new Expedition();
    final Flow river;
    final Boat boat;
    double station;
    Race(){this(new River());}
    Race(Flow flow){this(flow,null);}
    Race(Flow flow,String inventory){
        this(flow,inventory,0,null,null);
    }
    static Race journey(byte[] map,double origin,String inventory){
        return new Race(GeoRiver.journey(map,origin),inventory);
    }
    static Race journey(byte[] map,byte[] ilet,double origin,String inventory){
        return new Race(GeoRiver.journey(map,ilet,origin),inventory);
    }
    static Race journey(byte[] map,byte[] ilet,double origin,String inventory,byte[] drift){
        Race r=journey(map,ilet,origin,inventory);
        r.islandWood=new IslandWood((GeoRiver)r.river,drift);
        return r;
    }
    static Race flood(byte[] map,String inventory,String data){
        GeoRiver f=new GeoRiver(map,PointBar.ORIGIN);
        return new Race(f,inventory,0,null,new Flood(f,inventory,data));
    }
    static Race course(byte[] map,String inventory,int stage,Race camp){
        if(stage<1||stage>4||camp==null&&stage!=1&&stage!=4||
                camp!=null&&(!camp.trip.camp||stage!=camp.stage+1))
            throw new IllegalArgumentException("Wrong landing");
        int origin=stage==4?MillTrial.ORIGIN:CampaignCourse.origin(stage);
        GeoRiver reach=new GeoRiver(map,origin);
        if(reach.origin()!=origin)throw new IllegalArgumentException("Missing course reach");
        return new Race(reach,inventory,stage,camp,null);
    }
    private Race(Flow flow,String inventory,int stage,Race camp,Flood flood){
        this.flood=flood;
        this.stage=stage;
        practice=stage==4&&camp==null;
        river=flow;
        boat=new Boat(flow,true);
        boat.branches(new BankBranches(flow));
        mill=stage==4?new MillTrial(flow):null;
        log=mill!=null?new MillLog():null;
        route=flow instanceof GeoRiver&&((GeoRiver)flow).isJourney()?new JourneyWood((GeoRiver)flow,inventory):null;
        landmarks=journey()?new ReachLandmarks((GeoRiver)river):null;
        gaps=journey()?route.window(0,null):flood!=null?flood.layout():mill!=null?new TreeGap[0]:stage==0?TreeGap.layout(flow,inventory):
                CampaignCourse.gaps(flow,stage,inventory);
        fouled=new boolean[gaps.length];
        wood=new WoodFlow(flow,gaps,flood);
        boat.surface(wood);
        stageStart=time=camp==null?0:camp.time;
        previousPenalty=camp==null?0:camp.penalty();
        if(camp!=null)trip.inherit(camp.trip);
    }
    // The short expedition and the first day of the campaign use the same
    // put-in on their local hydraulic grid, without the long-route stage rise.
    boolean atPutIn(){return river instanceof GeoRiver&&river.origin()==GeoRiver.START;}
    private void moor(){
        if(!atPutIn()||!boat.moorLeft())return;
        boolean clear=landmarks==null||landmarks.clear(boat);
        for(TreeGap g:gaps)if(g.first<5&&g.last> -5&&g.touches(boat))clear=false;
        if(!clear)boat.reset(station,0);
    }

    void depart(Crew crew){
        if(stage==0)throw new IllegalStateException("No campaign");
        crew.configure(boat);
        if(!practice)trip.launch(crew,boat);
        if(stage==1)moor();
        if(mill!=null){
            mill.launch(boat);
            station=boat.station;
            log.sample(this);
        }
    }
    double time,flash;
    int next,hits,rescues,treeContacts;
    private int firstGap;
    int countedGaps(){return gaps.length-firstGap;}
    private boolean atlasStart;
    boolean partial(){return atlasStart||firstGap>0||launch>0;}
    void startFromAtlas(Crew crew,AtlasLaunch point){
        // Leave a hull length to cross the finish when selecting the last row.
        double end=length()-.01;
        double wanted=point.at>=river.origin()+end?length()-5:Math.max(0,point.at-river.origin());
        startAt(crew,wanted,true);
        for(int step=0;step*5<=length()+5;step++)for(int sign=1;sign>=-1;sign-=2){
            double s=wanted+sign*step*5;
            if(s<0||s>end||step==0&&sign<0)continue;
            station=launch=s;
            refreshWindow();
            if(point.place(this)){
                milestones=(int)(station/River.LENGTH);
                next=0;
                while(next<gaps.length&&gaps[next].s+3.6<=station)next++;
                return;
            }
        }
        throw new IllegalStateException("No open water on route");
    }
    private final boolean[] fouled;
    private double woodUntil;
    private double snag;
    boolean onWood(){return woodUntil>time;}
    // Impact history includes unreachable crossbars. A prompt requires
    // boots actually in range and a rower who can execute the next order.
    int footSeats(boolean active){
        int mask=0;
        MatchOrders q=fleet!=null&&fleet.withEffort?fleet.orders[slot]:null;
        for(int i=0;i<6;i++){
            if(active){
                if(!boat.push(i).active())continue;
            }else{
                if(!boat.push(i).touching()||boat.busy(i))continue;
                if(q!=null&&(q.ashore||q.effort(i).exhausted()||q.life(i).busy()||q.brush.blocked(i)))continue;
                if(trip.absent(i))continue;
            }
            mask|=1<<i;
        }
        return mask;
    }
    String message="";
    boolean done;

    void start(Crew crew) {
        startAt(crew,0);
    }
    void startAt(Crew crew,double distance){
        startAt(crew,distance,false);
    }
    private void startAt(Crew crew,double distance,boolean fromAtlas){
        if(!journey()&&distance!=0)throw new IllegalArgumentException("Local reach");
        atlasStart=fromAtlas;
        trip.reset();
        crew.configure(boat);
        station=time=flash=0;
        firstGap=next=hits=rescues=treeContacts=0;
        woodUntil=0;
        for(int i=0;i<fouled.length;i++)fouled[i]=false;
        launch=distance>0?Math.min(distance,length()-.01):0;
        milestones=(int)(launch/River.LENGTH);
        snag=0;
        if(journey()){
            station=launch;
            route.reset();
            refreshWindow();
            boat.reset(station,0);
            if(!partial())moor();
        }
        done=false;
    }
    // Keep the same hull, crew orders, clock and momentum when loading the next trees.
    private void refreshWindow(){
        TreeGap[] nearby=route.window(station,gaps);
        if(gaps==nearby)return;
        gaps=nearby;
        if(islandWood!=null)islandWood.window(station);
        wood=new WoodFlow(river,gaps,null,wood,islandWood);
        boat.surface(wood);
        next=0;
        while(next<gaps.length&&(route.passed(gaps[next])||gaps[next].s+3.6<=launch))next++;
    }
    // Keep the original 600 m map, including the logs behind the stern.
    void startAtBend(Crew crew,int index){
        startAtBend(crew,index,false);
    }
    void startAtBend(Crew crew,int index,boolean nearLog){
        start(crew);
        if(index==0&&!nearLog)return;
        station=nearLog?BendCourse.logStart(index):BendCourse.LAUNCH[index];
        boat.reset(station,!nearLog&&index==3?-3:0);
        while(next<gaps.length&&gaps[next].s+3.6<=station)next++;
        firstGap=next;
    }
    void startTrip(Crew crew){
        start(crew);
        trip.launch(crew,boat);
        if(!journey())moor();
    }
    void resumeTrip(Crew crew){
        if(trip.camp)trip.launch(crew,boat);
    }
    double centre(int n){return (gaps[n].left+gaps[n].right)*.5;}
    double half(int n){return (gaps[n].right-gaps[n].left)*.5;}
    boolean lineOfSight(double x,double s){return TreeGap.clearRay(river,boat.x,boat.y,station,x,s);}
    boolean visible(int n){return n>=0&&n<gaps.length&&lineOfSight(centre(n),gaps[n].s);}

    // A headland can hide the passage while a broken tip already sticks out.
    // Only the centre ray unlocks the gap for navigation and the minimap.
    double exposedTip(TreeGap g,boolean left){
        double tip=left?g.left:g.right,root=left?river.left(g.s):river.right(g.s);
        if(!lineOfSight(tip,g.s))return tip;
        double edge=tip;
        for(int n=1;n<=12;n++){
            double x=tip+(root-tip)*n/12;
            if(!lineOfSight(x,g.s))break;
            edge=x;
        }
        return edge;
    }

    // Follow open water until the next gap can actually be seen from the boat.
    double aim(double look){
        if(mill!=null)return mill.aim(station,look);
        if(journey()&&Math.abs(station-landmarks.mill.s)<36)return landmarks.mill.aim(station,look);
        double c=river.center(station+look);
        if(next>=gaps.length)return c;
        double s=gaps[next].s,d=s-station;
        // Allow for two seconds of advection while the crew responds and turns.
        // Still withhold the opening's position until there is a clear line of sight.
        double approach=24;
        if(river instanceof GeoRiver)approach+=2*river.speed(river.offset(boat.x,boat.y,station),station);
        if(d>=approach||!visible(next))return c;
        double t=Math.min(1,(approach-d)/12)*Math.min(1,(d+4)/8);
        return c+(centre(next)-river.center(s))*t;
    }
    int penalty(){return previousPenalty+treeContacts*10+boat.contacts*5+rescues*20;}
    void say(String s){ message=s; flash=1.6; }
    void rescue(){
        if(fleet!=null){
            if(send(MatchOrders.RESCUE,0,null,null,0,0))return;
            if(input()!=null){input().add(MatchOrders.RESCUE,0);return;}
            if(fleet.relaunch(slot)){woodUntil=0;rescues++;say("Возврат на струю");}
            return;
        }
        trip.clearOrders();
        if(mill!=null){
            mill.fail("Возврат на струю");
            done=true;
            log.sample(this);
            return;
        }
        boolean wood=onWood();
        if(wood){
            // The penalty action restarts upstream of the obstruction.
            double s=Math.max(0,Math.min(station,snag-(journey()?22:5)));
            boat.station=s;
            boat.x=river.east(river.center(s),s);
            boat.y=river.north(river.center(s),s);
        }
        boat.rescue(); station=boat.station; woodUntil=0; rescues++;
        say(wood?"Снялись с бревна   +20 с":"Снялись с мели   +20 с");
    }
    @Override public void resolve(Boat b,double dt){
        if(journey())landmarks.resolve(b,dt);
        if(islandWood!=null&&islandWood.resolve(b,dt)){
            snag=b.station;
            woodUntil=time+.26;
        }
        // Even after passing a gap we can back into either trunk. Never disable
        // the collision after the single penalty for an encounter.
        for(int i=0;i<gaps.length;i++){
            TreeGap g=gaps[i];
            if(b.station<g.first-5||b.station>g.last+5)continue;
            if(!g.resolve(b,dt))continue;
            snag=g.first;
            woodUntil=time+.26;
            if(journey()?!route.touched(g):!fouled[i]){
                if(journey()){
                    if(route.passed(g))hits--;
                    route.touch(g);
                }else{
                    fouled[i]=true;
                    if(i>=firstGap&&i<next)hits--;
                }
                treeContacts++;
                say(fleet==null?"Упёрлись в бревно   +10 с":"Упёрлись в бревно");
            }
        }
    }
    void step(double dt){
        if(!(dt>0)||Double.isInfinite(dt))return;
        int n=(int)Math.ceil(dt*30);
        for(int i=0;i<n&&!done&&!trip.camp;i++)advance(dt/n);
    }
    private void advance(double dt){
        if(trip.active)trip.beforeStep(this);
        int contacts=boat.contacts;
        boat.step(dt,gaps.length==0&&!journey()?null:this);
        complete(dt,contacts);
    }
    void complete(double dt,int contacts){
        station=boat.station;
        time+=dt;
        if(trip.active)trip.afterStep(this);
        flash=Math.max(0,flash-dt);
        if(contacts!=boat.contacts) say(fleet==null?"Касание берега   +5 с":"Касание берега");
        if(station < -14){ rescue(); return; }
        if(mill!=null){
            mill.update(boat,station);
            log.sample(this);
            done=mill.passed||mill.failed;
            return;
        }
        if(journey()){
            refreshWindow();
            int reached=(int)(station/River.LENGTH);
            if(reached>milestones){
                milestones=reached;
                if(flash==0)say("Веха пройдена");
            }
        }
        if(next<gaps.length){
            TreeGap g=gaps[next];
            if(station>=g.s+3.6&&!g.touches(boat)){
                if(journey())route.pass(g);
                if(journey()?!route.touched(g):!fouled[next]){
                    hits++;
                    say(g.overhead()?"Прошли под стволом!":"Прошли в просвет!");
                }
                next++;
            }
        }
        if(stage==3&&station>=length()){
            // The last landing is still on day three. No new rest or practice credit.
            trip.camp=true;
            trip.clearOrders();
            boat.restPaddles();
        }
        done=stage==0&&station>=length();
    }
    static boolean includes(int target,int seat){
        return target==seat||target==8||target==6+(seat&1);
    }
    static final int LIFT=-1, PLANT=1, RUDDER=2;
    void plant(int seat){brace(seat,PLANT);}
    void rudder(int seat){if(seat==4||seat==5)brace(seat,RUDDER);}
    private void brace(int seat,int mode){
        if(done||trip.camp)return;
        if(send(mode==RUDDER?MatchOrders.RUDDER:MatchOrders.PLANT,seat,null,null,0,0))return;
        if(input()!=null){input().add(mode==RUDDER?MatchOrders.RUDDER:MatchOrders.PLANT,seat);return;}
        if(boat.planted(seat)&&boat.rudder(seat)==(mode==RUDDER))mode=LIFT;
        if(trip.active)trip.brace(this,seat,mode);
        else if(!boat.push(seat).active())applyBrace(seat,mode,time);
    }
    void applyBrace(int seat,int mode,double sent){
        if(mode==RUDDER)boat.rudder(seat,true);
        else boat.plant(seat,mode==PLANT);
        if(log!=null)log.brace(seat,mode,sent,time,station);
    }
    void voiceBrace(int target){voiceHold(target,PLANT);}
    void voiceRudder(int target){voiceHold(target,RUDDER);}
    /** Lower only the missing blades, then lift on an identical repeat.
     * Like the rudder pads, a rudder call addresses only the stern seats.
     * Each seat still uses the ordinary input queue. */
    private void voiceHold(int target,int mode){
        int seats=0,down=0;
        int first=mode==RUDDER?4:0;
        for(int i=first;i<6;i++)if(includes(target,i)){
            if(boat.push(i).active()||trip.absent(i))continue;
            if(fleet!=null&&fleet.withEffort){
                MatchOrders q=fleet.orders[slot];
                if(q.life(i).busy()||q.effort(i).exhausted()||q.brush.blocked(i))continue;
            }
            seats|=1<<i;
            if(boat.planted(i)&&boat.rudder(i)==(mode==RUDDER))down|=1<<i;
        }
        int toggle=seats==down?down:seats&~down;
        for(int i=first;i<6;i++)if((toggle&(1<<i))!=0)brace(i,mode);
    }

    void command(int target, boolean back){
        if(done)return;
        if(send(back?MatchOrders.BACK:MatchOrders.FORWARD,target,null,null,0,0))return;
        if(input()!=null){input().add(back?MatchOrders.BACK:MatchOrders.FORWARD,target);return;}
        for(int i=0;i<6;i++)if(includes(target,i)){
            if(trip.active)trip.order(this,i,back,null,null,0,0,1);
            else if(boat.stroke(i,back)&&log!=null)log.stroke(i,back,time,time,station);
        }
    }

    /** The time spent speaking controls reach independently of volume. */
    static double voiceLength(int seat,double phraseSeconds){
        double shortest=StrokeGesture.PAD_TAP/StrokeGesture.PAD_PIXELS_PER_METRE;
        if(phraseSeconds<=1)return shortest+(1.34-shortest)*Math.max(0,phraseSeconds-.18)/.82;
        return 1.34+(StrokeLimits.maxLength(seat)-1.34)*Math.min(1,(phraseSeconds-1)/1.76);
    }
    /** Time under load, excluding the aerial approach and recovery. */
    static double voiceDuration(int seat,double speedFactor,double phraseSeconds){
        double length=voiceLength(seat,phraseSeconds);
        return StrokeLimits.duration(length,length/StrokeLimits.voicePace(length,speedFactor));
    }
    private final double[] voiceOut={StrokeLimits.OUTBOARD,StrokeLimits.OUTBOARD},voiceAlong=new double[2];
    void voiceCommand(int target,boolean back,double speedFactor,double phraseSeconds){
        if(done||trip.camp||!(phraseSeconds>0)||Double.isInfinite(phraseSeconds)
                ||!(speedFactor>0)||Double.isInfinite(speedFactor))return;
        for(int seat=0;seat<6;seat++)if(includes(target,seat)){
            double length=voiceLength(seat,phraseSeconds);
            drive(seat,back,length,StrokeLimits.OUTBOARD,speedFactor);
        }
    }
    void drive(int seat,boolean back,double length,double reach,double pace){
        double half=(back?-.5:.5)*length, centre=StrokeLimits.centre(seat,length);
        voiceOut[0]=voiceOut[1]=reach;
        voiceAlong[0]=centre+half;
        voiceAlong[1]=centre-half;
        gesture(seat,voiceOut,voiceAlong,2,length/StrokeLimits.voicePace(length,pace));
    }
    void gesture(int seat,double[] outward,double[] along,int count,double seconds){
        if(done||trip.camp||count<2||count>StrokeGesture.SIZE||count>outward.length||count>along.length
                ||!(seconds>0)||Double.isInfinite(seconds))return;
        if(send(MatchOrders.PATH,seat,outward,along,count,seconds))return;
        if(input()!=null){
            input().offer(input().sequence+1,MatchOrders.PATH,seat,outward,along,count,seconds);
            return;
        }
        double length=boat.gestureLength(seat,outward,along,count);
        if(!(length>StrokeLimits.DEAD_ZONE))return;
        stroke(seat,outward,along,count,seconds,StrokeLimits.intensity(length,seconds));
    }
    private void stroke(int seat,double[] outward,double[] along,int count,double seconds,double factor){
        if(trip.active)trip.order(this,seat,false,outward,along,count,seconds,factor);
        else if(boat.stroke(seat,outward,along,count,seconds,factor)&&log!=null)
            log.stroke(seat,along[0]<along[count-1],time,time,station);
    }

    void snapshot(Snapshot s){
        milestones=s.i(milestones); hits=s.i(hits); rescues=s.i(rescues);
        treeContacts=s.i(treeContacts); firstGap=s.i(firstGap);
        station=s.d(station); time=s.d(time); launch=s.d(launch); woodUntil=s.d(woodUntil);
        snag=s.d(snag);
        done=s.b(done); atlasStart=s.b(atlasStart);
        if(route!=null){
            route.snapshot(s);
            if(s.reading)refreshWindow();
        }else s.flags(fouled);
        next=s.i(next);
        Object[] supports=new Object[4+fleet.races.length+3*gaps.length];
        int k=4;
        for(Race r:fleet.races)supports[k++]=r.boat;
        for(TreeGap g:gaps){supports[k++]=g;supports[k++]=g.port;supports[k++]=g.starboard;}
        boat.snapshot(s,supports);
    }
}
