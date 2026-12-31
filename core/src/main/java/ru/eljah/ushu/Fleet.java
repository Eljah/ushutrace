package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.HullContact;
import ru.eljah.ushu.sim.StrokeLimits;
import static java.lang.Math.*;

/** One authoritative match. No graphics, wall clock, accounts or network.
 * An in-process client reads the same state a future snapshot writer would sample. */
final class Fleet {
    static final int JAM=0, BENDS=1, BOB=2, FEST=3, BUS=4, RIVER=5;
    static final String[] KEYS={"jam","bends","bob","mill","bus","river"};
    static final String[] TITLES={"Очередь в пропил","Крутые излучины","Бобровая поляна","Фестиваль за Мельницей","Места в автобусе","Весь сплав до А-295"};
    static final double DT=1./60;
    // One boat leaves the same berth just before the player arrives.
    // Later boats wait UPSTREAM so no one gets distance for waiting.
    private static final double BERTH=4.5;
    private static final int HEAD_START=5*60;
    static final int CAST_OFF_TICKS=10*60;
    final int mode,first,limit;
    final Crew[] crews;
    final MatchOrders[] orders;
    final boolean withEffort,equalCrews;
    // Local launch assistance is cancelled by the first manual change of course.
    boolean castingOff;
    void castOff(){
        castingOff=online==null&&mode==RIVER&&tick==0;
    }
    void takeHelm(){
        if(castingOff)orders[0].clearPending();
        castingOff=false;
    }
    final MatchWeather sky;
    final ShoreStop[] stops;
    private final boolean[] bumped;
    final int[] day;
    boolean applying;
    private int previousMask=-2;
    int viewer;
    HelmPractice helm(int i){return skippers[i].helm;}
    int helmSkill(int i){return helm(i).skill();}
    boolean autoHelm(int i){return (previousMask&(1<<i))!=0;}
    OnlineMatch online;
    boolean stepping;
    ThreeDays tour;
    private final byte[] mapBytes,iletBytes,driftBytes;
    private final String timber,closures;
    private int courseId;
    int chart(){
        if(courseId==0)courseId=OnlineMatch.chart(mapBytes,iletBytes,timber,driftBytes,closures);
        return courseId;
    }
    void startTour(){
        if(tick!=0||mode!=RIVER||!withEffort||tour!=null)throw new IllegalStateException("Tour requires fresh river fleet");
        tour=new ThreeDays(this,day);
    }
    boolean night(int i){return tour!=null&&tour.night(i);}
    int campOwner(int n){return owner[n]-1;}
    // Bit 0 reverses port, bit 1 starboard. Keep close to the hull
    // when backing, so the blade can still find water beside a bank.
    static final int BACK_PORT=1,BACK_STARBOARD=2,BACK_BOTH=3;
    void sprint(int id){sprint(id,0);}
    void sprint(int id,int backMask){
        if(online!=null||!active(id))return;
        Race r=races[id];
        for(int seat=0;seat<6;seat++){
            if(r.boat.stroking(seat)||r.boat.push(seat).active()||orders[id].waiting(seat))continue;
            boolean back=(backMask&(1<<(seat&1)))!=0;
            // Long drive near the forward impulse maximum. Reverse and
            // counterstrokes trade efficiency for speed against the flow.
            r.drive(seat,back,StrokeLimits.maxLength(seat),back?.35:StrokeLimits.OUTBOARD,
                    backMask==0?1.14:1.35);
        }
    }
    void duck(int id){if(withEffort&&active(id))orders[id].add(MatchOrders.DUCK,0);}
    int seatState(int seat){return orders[viewer].state(seat);}
    boolean waiting(int seat){return orders[viewer].waiting(seat);}
    final Race[] races;
    private final Skipper[] skippers;
    final int[] contacts,place,pad,approach;
    final int[] owner=new int[RouteSites.PADS.length];
    final int[] waited,depart,nextCamp;
    private final boolean[][] touching;
    private final HullContact[] patches;
    int finishers,nextRetry;
    int tick,collisions;
    final double start,finish;
    boolean landing(){return mode==BOB||mode==FEST;}
    boolean onBank(int i){return tick<depart[i];}
    private boolean active(int i){return !onBank(i)&&!races[i].done&&!stops[i].ashore()&&!night(i);}
    boolean ashore(int i){return stops[i].ashore();}
    boolean moored(int i){return pad[i]>=0||night(i);}
    boolean free(int n){return n>=first&&n<limit&&owner[n]==0;}
    boolean target(int i,int n){return n>=nextCamp[i]&&free(n)&&(tour==null||n<tour.limit(i));}
    private boolean present(int i){return !races[i].done||moored(i);}
    int rank(int i){
        if(races[i].done)return tour!=null?tour.rank(i):place[i];
        int rank=finishers+1;
        for(Race r:races)if((active(r.slot)||ashore(r.slot)||night(r.slot))&&(onBank(i)||r.station>races[i].station))rank++;
        return rank;
    }
    int goal(Race r){
        for(int n=nextCamp[r.slot];n<(tour==null?limit:tour.limit(r.slot));n++)
            if(free(n)&&RouteSites.at(n)+4>=r.station+r.river.origin())return n;
        return -1;
    }
    double distance(int i){
        Race r=races[i];
        int n=goal(r);
        return max(0,(n<0?finish:RouteSites.at(n)-r.river.origin())-r.station);
    }

    Fleet(int mode,int bots,Crew player,byte[] map,byte[] ilet,String wood,byte[] drift,String flood){
        this(mode,bots,player,map,ilet,wood,drift,flood,true);
    }
    Fleet(int mode,int bots,Crew player,byte[] map,byte[] ilet,String wood,byte[] drift,String flood,boolean withEffort){
        this(mode,bots,player,map,ilet,wood,drift,flood,withEffort,Weather.SUN,0x52f6307);
    }
    Fleet(int mode,int bots,Crew player,byte[] map,byte[] ilet,String wood,byte[] drift,String flood,
          boolean withEffort,Weather initial,int seed){
        this(mode,bots,player,map,ilet,wood,drift,flood,withEffort,initial,seed,false,false,null);
    }
    Fleet(int mode,int bots,Crew player,byte[] map,byte[] ilet,String wood,byte[] drift,String flood,
          boolean withEffort,Weather initial,int seed,boolean equalCrews,boolean swapLanes,double[][] experience){
        this.withEffort=withEffort;
        this.equalCrews=equalCrews;
        if(equalCrews&&!withEffort)throw new IllegalArgumentException("Equal crews require crew simulation");
        mapBytes=map;iletBytes=ilet;driftBytes=drift;timber=wood;closures=flood;
        sky=new MatchWeather(seed,initial);
        if(mode<0||mode>=KEYS.length||bots<1||bots>7)throw new IllegalArgumentException("Invalid match");
        this.mode=mode;
        first=mode==FEST?RouteSites.FIRST_FEST:0;
        limit=mode==BOB?RouteSites.FIRST_FEST:mode==FEST||mode==RIVER?owner.length:0;
        int count=bots+1;
        stops=new ShoreStop[count];bumped=new boolean[count];day=new int[count];
        patches=new HullContact[count*(count-1)/2];
        for(int i=0;i<patches.length;i++)patches[i]=new HullContact();
        orders=new MatchOrders[count];
        crews=new Crew[count];races=new Race[count];skippers=new Skipper[count];
        contacts=new int[count];place=new int[count];pad=new int[count];
        depart=new int[count];nextCamp=new int[count];
        waited=new int[count];approach=new int[count];touching=new boolean[count][count];
        for(int i=0;i<count;i++){
            pad[i]=approach[i]=-1;nextCamp[i]=first;
            crews[i]=i==0?player:new Crew((i+2)%Outfit.JACKETS.length);
            // The first rival keeps the default six as a reference. Other teams
            // rotate through the same nine people, with separate per-crew histories.
            if(equalCrews&&i>0)System.arraycopy(player.seats,0,crews[i].seats,0,6);
            else if(withEffort&&i>1)for(int j=0;j<6;j++)crews[i].choose(j,(i-1+j)%Crew.TEAM.length);
            // In a paired heat swap the streams with the lanes as well.
            int lane=equalCrews&&count==2&&swapLanes?1-i:i;
            skippers[i]=new Skipper(i,seed^((lane+11)*0x73f6511));
            Race r=races[i]=mode==JAM?Race.flood(map,wood,flood):mode==BENDS?
                    new Race(new GeoRiver(map,BendCourse.ORIGIN),wood):
                    Race.journey(map,ilet,GeoRiver.START,wood,drift);
            r.fleet=this;r.slot=i;orders[i]=new MatchOrders(withEffort?crews[i]:null);
            orders[i].seed(lane);
            // Set the initial skills before the first early boat leaves shore.
            if(experience!=null)for(int j=0;j<Crew.TEAM.length;j++)
                orders[i].initiative.memory(j).experience=experience[equalCrews?0:i][j];
            stops[i]=new ShoreStop();
            if(withEffort)r.boat.damage.enable();
        }
        Race r=races[0];
        // The bends start at the very first surveyed section. Leave one
        // row upstream for the overflow when the channel is too narrow.
        start=mode==BENDS&&count>5?5.95:mode==RIVER?(bots-1)*BERTH:
                mode==BOB?105655-GeoRiver.START:mode==FEST?122015-GeoRiver.START:
                mode==BUS?149195-GeoRiver.START:mode==JAM&&r.flood.closures.length>0?
                max(0,r.gaps[r.flood.closures[0].index].s-51):0;
        finish=landing()?RouteSites.at(limit-1)+6-r.river.origin():r.length();
        for(int i=0;i<count;i++){
            Race a=races[i];
            a.startAt(crews[i],a.journey()?start:0);
            if(mode==RIVER)putIn(i,bots);
            else if(!launch(i,start,false,swapLanes))throw new IllegalStateException("No start grid "+mode+"/"+i);
            a.next=0;
            while(a.next<a.gaps.length&&a.gaps[a.next].s+3.6<=a.station)a.next++;
        }
    }

    // Early crews have already used the put-in when the player arrives.
    // Run their strokes on the actual water, keeping the match clock at zero.
    private void putIn(int i,int bots){
        Race r=races[i];
        double s=i<2?start:(bots-i)*BERTH;
        if(i!=1){
            while(!atBank(i,s)){
                if(s<=-6)throw new IllegalStateException("Blocked put-in "+s);
                s-=.5;
            }
            if(i>1)depart[i]=90+120*(i-2);
            return;
        }
        r.boat.reset(s,0);
        if(!r.boat.moorLeft())throw new IllegalStateException("Blocked put-in "+s);
        r.station=s;
        // Keep simulating the launch until the ramp is clear. Charge every
        // extra tick including fatigue and preserve commands still in flight.
        int age=0;
        int interval;
        do{
            interval=equalCrews?Skipper.interval(age<CAST_OFF_TICKS):6;
            helm(i).watch(r,age);
            if(age%interval==0)skippers[i].castOff(r);
            helm(i).speak(r,age);
            applying=true;
            orders[i].drain(r,age,true);
            applying=false;
            r.boat.damage.beginTick();
            r.boat.step(DT,r);
            orders[i].finishTick(r.boat);
            orders[i].live(r.boat,sky,minutes(i),false);
            r.station=r.boat.station;
            age++;
        }while(age<HEAD_START||age<40*60&&(r.station<s+.50||!berthFree(r)));
        r.time=age*DT;
        depart[i]=-age;
        orders[i].shiftClock(-age);
        helm(i).shiftClock(-age);
        if(!berthFree(r)){
            // A stranded team re-launches from the first vacant berth.
            // Do not move a waiting boat through another hull.
            orders[i].relaunched();
            helm(i).release();
            r.rescues++;
            for(double next=-5;next<=start;next+=1)if(atBank(i,next))return;
            throw new IllegalStateException("No free launch berth");
        }
    }
    // Check actual floats against the next boat. The broad-phase
    // circle keeps a clear berth blocked through most of a turn.
    private boolean berthFree(Race departing){
        Boat a=departing.boat,b=races[0].boat;
        double dx=a.x-b.x,dy=a.y-b.y;
        return dx*dx+dy*dy>13&&!patches[0].prepare(a,b,false,true);
    }
    private boolean atBank(int i,double s){
        Race r=races[i];
        r.boat.reset(s,0);
        r.station=s;
        return r.boat.moorLeft()&&clear(i,r.boat,false);
    }

    int launchAge(int i){return tick-depart[i];}

    boolean reserveRetry(Race r){
        if(mode!=JAM||r.station>=start+56)return true;
        if(tick<nextRetry)return false;
        // All skippers decide before any orders are drained. Reserve this tick
        // now. Only a successful relaunch extends the interval to ten seconds.
        nextRetry=tick+1;
        return true;
    }
    boolean relaunch(int id){
        Race r=races[id];
        double s=r.station;
        boolean cut=mode==JAM&&s<start+56;

        double back=cut?min(s,start):max(mode==RIVER?0:landing()?start-48:start,s-19);
        if(!launch(id,back,true))return false;
        stops[id].reset();
        orders[id].relaunched();
        if(cut)nextRetry=tick+10*60;
        r.next=0;
        while(r.next<r.gaps.length&&r.gaps[r.next].s+3.6<=r.station)r.next++;
        return true;
    }
    private boolean launch(int id,double origin,boolean recovery){
        return launch(id,origin,recovery,false);
    }
    private boolean launch(int id,double origin,boolean recovery,boolean swapLanes){
        Race r=races[id];
        // Probe on an independent hull so a failed search cannot move this boat.
        Boat probe=recovery?new Boat(r.river,true):r.boat;
        if(recovery){crews[id].configure(probe);probe.damage.copyFrom(r.boat.damage);probe.surface(r.wood);}
        // Two staggered leaders, then a single file upstream of the player.
        // Pack the tail only as tightly as needed in the 48 m starting area.
        boolean campStart=landing()&&!recovery;
        double lateral=0;
        if(equalCrews&&races.length==2&&!recovery&&(campStart||mode==BUS)){
            // Aligned bows in open water. Leave the narrow training starts in file.
            lateral=((id==0)^swapLanes)?-2.5:2.5;
        }else if(campStart){
            if(id<2){
                origin-=id*3.35;
                lateral=id==1?1.90:-1.90;
            }else{
                double spacing=min(17.,34./max(1,races.length-3));
                origin-=13+(id-2)*spacing;
            }
        }
        // A widened hull can become too large to pass the mandatory cut.
        // On recovery put it back upstream, within paddling reach of the
        // previous clearing. The landing and repair still cost real race time.
        if(recovery&&mode==JAM&&origin==start&&r.boat.damage.beam()>Boat.BEAM+.11){
            int site=ShoreSites.next(r.river.origin()+origin);
            double s=abs(site)-r.river.origin()-1;
            double d=r.river.left(s)+2.75-r.river.center(s);
            if(s<r.station&&probe.tryPlace(s,d)&&clear(id,probe,true)){
                r.boat.reset(s,d);r.station=s;
                return true;
            }
        }
        for(int row=0;row<12;row++){
            // An overflow row always waits behind the first row.
            double s=origin-row*5.95;
            if(s<max(0,start-48))break;
            for(int k=0;k<=24;k++){
                if(recovery&&mode==JAM&&k>0)break;
                double d=lateral+(k%2==1?-1:1)*((k+1)/2)*.75;
                if(!probe.tryPlace(s,d)||!clear(id,probe,recovery))continue;
                if(recovery)r.boat.reset(s,d);
                r.station=s;
                return true;
            }
        }
        return false;
    }
    private boolean clear(int id,Boat b,boolean recovery){
        Race r=races[id];
        if(r.landmarks!=null&&!r.landmarks.clear(b))return false;
        if(r.islandWood!=null&&r.islandWood.resolve(b,0))return false;
        for(TreeGap g:r.gaps)if(g.first-5<=b.station&&g.last+5>=b.station&&g.touches(b))return false;
        for(int j=0;j<(recovery?races.length:id);j++)if(id!=j&&present(j)&&!separated(b,races[j].boat))return false;
        return true;
    }
    private static boolean separated(Boat a,Boat b){
        double dx=a.x-b.x,dy=a.y-b.y;
        double clearance=max(a.damage.beam(),b.damage.beam())+.48;
        return dx*dx+dy*dy>32||abs(dx*cos(a.yaw)-dy*sin(a.yaw))>clearance&&
                abs(dx*cos(b.yaw)-dy*sin(b.yaw))>clearance&&abs(sin(a.yaw-b.yaw))<.12;
    }

    boolean retryApproach(int id,double s){
        if(!launch(id,s,true))return false;
        Race r=races[id];
        stops[id].reset();orders[id].relaunched();
        r.rescues++;
        r.next=0;
        while(r.next<r.gaps.length&&r.gaps[r.next].s+3.6<=r.station)r.next++;
        return true;
    }
    boolean leaveBank(int id){
        Race r=races[id];
        if(!launch(id,r.station,true))return false;
        orders[id].ashore=false;
        for(int i=0;i<6;i++)if(orders[id].life(i).action()==CrewLife.PACK)orders[id].life(i).interrupt();
        orders[id].relaunched();
        return true;
    }
    double minutes(int id){
        if(mode!=RIVER)return 3./16360;
        return 3./(day[id]==0?RouteSites.BOB-GeoRiver.START:
                day[id]==1?RouteSites.FEST-RouteSites.BOB:GeoRiver.FINISH-RouteSites.FEST);
    }
    private boolean open(Race r){
        return !stops[r.slot].approaching()&&distance(r.slot)>20&&
                (r.next>=r.gaps.length||r.gaps[r.next].s-r.station>14||!r.visible(r.next));
    }
    private void advanceDay(int id){
        if(mode!=RIVER||day[id]>=2)return;
        if(nextCamp[id]==(day[id]==0?0:RouteSites.FIRST_FEST)&&
                races[id].station+GeoRiver.START<=RouteSites.at((day[id]==0?RouteSites.FIRST_FEST:limit)-1)+5)return;
        nextDay(id);
    }
    void nextDay(int id){
        nextCamp[id]=day[id]==0?RouteSites.FIRST_FEST:limit;
        day[id]++;
        stops[id].newDay();
        for(int i=0;i<6;i++)orders[id].life(i).newDay();
    }

    /** Commands are submitted by the human or a policy before one fixed tick.
     * Collision passes include landed hulls as immovable shore obstacles. */
    void step(boolean automatic){
        if(castingOff&&(automatic||tick>=CAST_OFF_TICKS||races[0].rescues!=0))takeHelm();
        stepMask(automatic||castingOff?-1:-2);
        if(castingOff&&tick>=CAST_OFF_TICKS)takeHelm();
    }
    // The local player's Start button is a short departure drill. The other
    // captains and a player explicitly choosing autopilot never use it.
    private void assistLaunch(Race r){
        if(tick%4!=0)return;
        Boat b=r.boat;
        double t=r.station+8;
        double error=atan2(r.river.east(r.river.center(t),t)-b.x,
                r.river.north(r.river.center(t),t)-b.y)-b.yaw;
        error=atan2(sin(error),cos(error))-.7*b.yawRate();
        for(int j=0;j<6;j++){
            int i=(tick/4+j)%6;
            if(orders[0].waiting(i)||b.stroking(i)||b.push(i).active())continue;
            double turn=(i%2==0?1:-1)*error;
            if(tick>=135&&turn<-.13&&turn>-.8)continue;
            r.voiceCommand(i,tick<135||turn<-.8,1,1.4);
            return;
        }
    }

    void stepMask(int autoMask){
        stepping=true;
        for(int i=0;i<races.length;i++){
            if(((autoMask^previousMask)&(1<<i))!=0){
                orders[i].clearPending();
                helm(i).release();
                if((autoMask&(1<<i))!=0)orders[i].enjoying=false;
            }
            if(tour!=null)tour.clock(i);
        }
        previousMask=autoMask;
        if(withEffort)sky.tick();
        for(int i=0;i<races.length;i++){
            Race r=races[i];
            bumped[i]=false;
            if(withEffort)r.boat.damage.beginTick();
            if(!active(i))continue;
            boolean auto=(autoMask&(1<<i))!=0;
            if(i==0&&castingOff)assistLaunch(r);
            else{
                if(auto)helm(i).watch(r,tick);
                if(!(withEffort&&stops[i].steer(this,i,auto))&&auto)skippers[i].steer(this);
                if(auto)helm(i).speak(r,tick);
            }
            contacts[i]=r.boat.contacts;
        }
        applying=true;
        for(int i=0;i<races.length;i++)if(active(i))orders[i].drain(races[i],tick,(autoMask&(1<<i))!=0);
        applying=false;
        if(withEffort)for(int i=0;i<races.length;i++)if(active(i))
            orders[i].prepare(races[i],tick,goal(races[i]),open(races[i]));
        for(int sub=0;sub<2;sub++){
            for(Race r:races)if(active(r.slot))r.boat.beginStep(DT/2,r);
            int size=0;
            for(int i=0;i<races.length;i++)if(present(i))
                for(int j=i+1;j<races.length;j++)if(present(j)){
                    boolean hit=patches[size].prepare(races[i].boat,races[j].boat,!active(i),!active(j));
                    if(hit){
                        size++;
                        bumped[i]=bumped[j]=true;
                        if(!touching[i][j])collisions++;
                    }
                    touching[i][j]=hit;
                }
            if(size>0)HullContact.solveAll(patches,size,DT/2);
            for(Race r:races)if(active(r.slot)){
                r.boat.endStep(DT/2);
                if(withEffort)orders[r.slot].brush.substep(r,orders[r.slot],sub);
            }
        }
        for(int i=0;i<races.length;i++){
            Race r=races[i];
            if(onBank(i)||r.done||night(i))continue;
            orders[i].finishTick(r.boat);
            if(ashore(i)){
                r.time+=DT;
                orders[i].live(r.boat,sky,minutes(i),true);
                continue;
            }
            r.complete(DT,contacts[i]);
            if(withEffort)Maneuver.checkExit(orders[i].initiative,r);
            if(tour!=null)tour.check(i);
            if(landing()||mode==RIVER&&RouteSites.near(r.station+r.river.origin()))land(i);
            if(r.done&&(!landing()||moored(i)))place[i]=++finishers;
        }
        if(withEffort)for(int i=0;i<races.length;i++){
            if(ashore(i)){stops[i].waitAtBank(this,i);continue;}
            if((races[i].done||night(i))&&orders[i].initiative.confirmed())
                orders[i].after(races[i],tick,goal(races[i]),bumped[i]||contacts[i]!=races[i].boat.contacts||races[i].boat.damage.impactSpeed()>0);
            if(!active(i))continue;
            Race r=races[i];
            orders[i].after(r,tick,goal(r),bumped[i]||contacts[i]!=r.boat.contacts||r.boat.damage.impactSpeed()>0);
            orders[i].live(r.boat,sky,minutes(i),false);
            stops[i].check(this,i,minutes(i));
            if(tour==null)advanceDay(i);
        }
        tick++;
        stepping=false;
    }
    // A short, slow contact inside the bay wins it. No remote reservations.
    private void land(int i){
        Race r=races[i];
        if(r.station>=finish){r.done=true;return;}
        Boat b=r.boat;
        int n=goal(r);
        if(n!=approach[i]){waited[i]=0;approach[i]=n;}
        if(n<0)return;
        double s=RouteSites.at(n)-r.river.origin(),edge=RouteSites.edge(r.river,n);
        if(abs(s-r.station)>4){waited[i]=0;return;}
        double x=r.river.east(edge,s)-b.x,y=r.river.north(edge,s)-b.y;
        if(x*x+y*y>3.25*3.25||b.vx*b.vx+b.vy*b.vy>6*6/12.96){waited[i]=0;return;}
        if(++waited[i]<24)return;
        if(tour!=null){
            if(!stops[i].ate())return;
            for(int j=0;j<6;j++)if(orders[i].life(j).action()==CrewLife.OVERBOARD)return;
        }
        owner[n]=i+1;
        if(withEffort)orders[i].initiative.landed(n);
        if(tour!=null){tour.moor(i,n,s,edge);return;}
        if(mode==RIVER){
            // Optional intermediate stop. A crew can take only one pitch per
            // campsite, then paddle on without a finish or a pose reset.
            nextCamp[i]=n<RouteSites.FIRST_FEST?RouteSites.FIRST_FEST:limit;
            r.say("Зачалились");
            return;
        }
        pad[i]=n;
        b.beach(s,edge,RouteSites.side(n));
        r.station=s;
        r.done=true;
    }

    void snapshot(Snapshot s){snapshot(s,true,true,true,true);}
    void snapshot(Snapshot s,boolean includeHelms,boolean includePace){
        snapshot(s,includeHelms,includePace,false);
    }
    void snapshot(Snapshot s,boolean includeHelms,boolean includePace,boolean includeBalance){
        snapshot(s,includeHelms,includePace,includeBalance,false);
    }
    void snapshot(Snapshot s,boolean includeHelms,boolean includePace,boolean includeBalance,boolean loads){
        tick=s.i(tick); collisions=s.i(collisions); finishers=s.i(finishers);
        nextRetry=s.i(nextRetry); previousMask=s.i(previousMask);
        s.ints(day);s.ints(owner);s.ints(place);s.ints(pad);s.ints(approach);
        s.ints(waited);s.ints(depart);s.ints(nextCamp);s.ints(contacts);
        for(boolean[] row:touching)s.flags(row);
        sky.snapshot(s);
        if(tour!=null)tour.snapshot(s);
        for(int j=0;j<races.length;j++){
            races[j].snapshot(s);
            orders[j].snapshot(s,races[j],loads);
            stops[j].snapshot(s);
            // Old saves have no observations. Never inherit a provisional
            // launch simulated by the constructor with a different seed.
            if(s.reading&&!includePace)skippers[j]=new Skipper(j,chart()^((j+11)*0x73f6511));
            skippers[j].snapshot(s,this);
        }
        if(includeHelms)for(Skipper skipper:skippers)skipper.helm.snapshot(s);
        if(includePace)for(Skipper skipper:skippers)skipper.helm.snapshotPace(s);
        if(withEffort)for(MatchOrders q:orders){
            if(includeBalance)q.initiative.balance.snapshot(s);
            else if(s.reading)q.initiative.balance=new CrewBalance();
        }
    }
}
