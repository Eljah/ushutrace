package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.HullContact;
import static java.lang.Math.*;

/** One authoritative match. No graphics, wall clock, accounts or network.
 * An in-process client reads the same state a future snapshot writer would sample. */
final class Fleet {
    static final int JAM=0, BENDS=1, BOB=2, FEST=3, BUS=4, RIVER=5;
    static final String[] KEYS={"jam","bends","bob","mill","bus","river"};
    static final String[] TITLES={"Очередь в пропил","Крутые излучины","Бобровая поляна","Фестиваль за Мельницей","Места в автобусе","Весь сплав до А-295"};
    static final double DT=1./60;
    private static final int HEAD_START=17*60;
    final int mode,first,limit;
    final Crew[] crews;
    final MatchOrders[] orders;
    final boolean withEffort;
    boolean applying;
    private boolean wasAutomatic;
    int seatState(int seat){return orders[0].state(seat);}
    boolean waiting(int seat){return orders[0].waiting(seat);}
    final Race[] races;
    private final Skipper[] skippers;
    private final int[] contacts,place,pad,approach;
    private final int[] owner=new int[RouteSites.PADS.length];
    private final int[] waited,depart,nextCamp;
    private final boolean[][] touching;
    private final HullContact[] patches;
    private int finishers,nextRetry;
    int tick,collisions;
    final double start,finish;
    boolean landing(){return mode==BOB||mode==FEST;}
    boolean onBank(int i){return tick<depart[i];}
    private boolean active(int i){return !onBank(i)&&!races[i].done;}
    boolean moored(int i){return pad[i]>=0;}
    boolean free(int n){return n>=first&&n<limit&&owner[n]==0;}
    boolean target(int i,int n){return n>=nextCamp[i]&&free(n);}
    private boolean present(int i){return !races[i].done||moored(i);}
    int rank(int i){
        if(races[i].done)return place[i];
        int rank=finishers+1;
        for(Race r:races)if(active(r.slot)&&(onBank(i)||r.station>races[i].station))rank++;
        return rank;
    }
    int goal(Race r){
        for(int n=nextCamp[r.slot];n<limit;n++)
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
        this.withEffort=withEffort;
        if(mode<0||mode>=KEYS.length||bots<1||bots>7)throw new IllegalArgumentException("Invalid match");
        this.mode=mode;
        first=mode==FEST?RouteSites.FIRST_FEST:0;
        limit=mode==BOB?RouteSites.FIRST_FEST:mode==FEST||mode==RIVER?owner.length:0;
        int count=bots+1;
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
            if(withEffort&&i>1)for(int j=0;j<6;j++)crews[i].choose(j,(i-1+j)%Crew.TEAM.length);
            skippers[i]=new Skipper(i);
            Race r=races[i]=mode==JAM?Race.flood(map,wood,flood):mode==BENDS?
                    new Race(new GeoRiver(map,BendCourse.ORIGIN),wood):
                    Race.journey(map,ilet,GeoRiver.START,wood,drift);
            r.fleet=this;r.slot=i;orders[i]=new MatchOrders(withEffort?crews[i]:null);
        }
        Race r=races[0];
        start=mode==BOB?105655-GeoRiver.START:mode==FEST?122015-GeoRiver.START:
                mode==BUS?149195-GeoRiver.START:mode==JAM&&r.flood.closures.length>0?
                max(0,r.gaps[r.flood.closures[0].index].s-51):0;
        finish=landing()?RouteSites.at(limit-1)+6-r.river.origin():r.length();
        for(int i=0;i<count;i++){
            Race a=races[i];
            a.startAt(crews[i],a.journey()?start:0);
            if(mode==RIVER)putIn(i,bots);
            else if(!launch(i,start,false))throw new IllegalStateException("No start grid "+mode+"/"+i);
            a.next=0;
            while(a.next<a.gaps.length&&a.gaps[a.next].s+3.6<=a.station)a.next++;
        }
    }

    // Early crews have already used the put-in when the player arrives.
    // Run their strokes on the actual water, keeping the match clock at zero.
    private void putIn(int i,int bots){
        Race r=races[i];
        int early=bots>=6?2:1;
        boolean ahead=i>0&&i<=early;
        double s=ahead?(i-1)*7.5:i==0?0:7.5+(i-early-1)*4.85;
        r.boat.reset(s,0);
        if(!r.boat.moorLeft())throw new IllegalStateException("Blocked put-in "+s);
        r.station=s;
        if(ahead){
            depart[i]=-HEAD_START;
            for(int t=0;t<HEAD_START;t++){
                if(t%6==0)skippers[i].castOff(r,t);
                applying=true;
                orders[i].drain(r,t-HEAD_START,true);
                applying=false;
                r.boat.step(DT,r);
                orders[i].finishTick(r.boat);
                r.station=r.boat.station;
            }
        }else if(i>0){
            // Clear the downstream end first so that each crew can turn.
            // The closest crew also needs to let the player swing out.
            depart[i]=90+225*(bots-i+(i==early+1?1:0));
        }
        if(!clear(i,r.boat,false))throw new IllegalStateException("Occupied put-in "+s);
    }

    int launchAge(int i){return tick-depart[i];}

    boolean canRetry(Race r){
        return mode!=JAM||r.station>=start+56||tick>=nextRetry;
    }
    boolean relaunch(int id){
        Race r=races[id];
        double s=r.station;
        boolean cut=mode==JAM&&s<start+56;

        double back=cut?start:max(landing()?start-48:start,s-19);
        if(!launch(id,back,true))return false;
        orders[id].relaunched();
        if(cut)nextRetry=tick+10*60;
        r.next=0;
        while(r.next<r.gaps.length&&r.gaps[r.next].s+3.6<=r.station)r.next++;
        return true;
    }
    private boolean launch(int id,double origin,boolean recovery){
        Race r=races[id];
        // Probe on an independent hull so a failed search cannot move this boat.
        Boat probe=recovery?new Boat(r.river,true):r.boat;
        if(recovery){crews[id].configure(probe);probe.surface(r.wood);}
        // Two staggered leaders, then a single file upstream of the player.
        // Pack the tail only as tightly as needed in the 48 m starting area.
        boolean campStart=landing()&&!recovery;
        double lateral=0;
        if(campStart){
            if(id<2){
                origin-=id*3.35;
                lateral=id==1?1.90:-1.90;
            }else{
                double spacing=min(17.,34./max(1,races.length-3));
                origin-=13+(id-2)*spacing;
            }
        }
        for(int row=0;row<12;row++){
            double s=origin+(recovery?-1:1)*row*5.95;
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
        return dx*dx+dy*dy>32||abs(dx*cos(a.yaw)-dy*sin(a.yaw))>Boat.BEAM+.48&&
                abs(dx*cos(b.yaw)-dy*sin(b.yaw))>Boat.BEAM+.48&&abs(sin(a.yaw-b.yaw))<.12;
    }

    /** Commands are submitted by the human or a policy before one fixed tick.
     * Collision passes include landed hulls as immovable shore obstacles. */
    void step(boolean automatic){
        if(automatic!=wasAutomatic){
            orders[0].clearPending();
            wasAutomatic=automatic;
        }
        for(int i=0;i<races.length;i++)if(active(i)){
            if(i>0||automatic)skippers[i].steer(this);
            contacts[i]=races[i].boat.contacts;
        }
        applying=true;
        for(int i=0;i<races.length;i++)if(active(i))orders[i].drain(races[i],tick,i>0||automatic);
        applying=false;
        for(int sub=0;sub<2;sub++){
            for(Race r:races)if(active(r.slot))r.boat.beginStep(DT/2,r);
            int size=0;
            for(int i=0;i<races.length;i++)if(present(i))
                for(int j=i+1;j<races.length;j++)if(present(j)){
                    boolean hit=patches[size].prepare(races[i].boat,races[j].boat,!active(i),!active(j));
                    if(hit){
                        size++;
                        if(!touching[i][j])collisions++;
                    }
                    touching[i][j]=hit;
                }
            if(size>0)HullContact.solveAll(patches,size,DT/2);
            for(Race r:races)if(active(r.slot))r.boat.endStep(DT/2);
        }
        for(int i=0;i<races.length;i++)if(active(i)){
            Race r=races[i];
            orders[i].finishTick(r.boat);
            r.complete(DT,contacts[i]);
            if(landing()||mode==RIVER&&RouteSites.near(r.station+r.river.origin()))land(i);
            if(r.done&&(!landing()||moored(i)))place[i]=++finishers;
        }
        tick++;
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
        owner[n]=i+1;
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
}
