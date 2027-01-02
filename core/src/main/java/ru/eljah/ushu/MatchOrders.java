package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.StrokeLimits;

/** Per-boat ingress, then one independent pending command per seat.
 * No positions, client clocks, fatigue values or microphone data cross this boundary. */
final class MatchOrders {
    static final int FORWARD=0,BACK=1,PLANT=2,RUDDER=3,PATH=4,RESCUE=5,DUCK=8;
    private static final int CAPACITY=32;
    private static final class Order {
        int kind,target,count;
        double[] across,along;
        double seconds;

        void set(int kind,int target,double[] across,double[] along,int count,double seconds){
            this.kind=kind;
            this.target=target;
            if(kind!=PATH)return;
            if(this.across==null){
                this.across=new double[StrokeGesture.SIZE];
                this.along=new double[StrokeGesture.SIZE];
            }
            this.seconds=seconds;
            this.count=count;
            System.arraycopy(across,0,this.across,0,count);
            System.arraycopy(along,0,this.along,0,count);
        }
        void apply(Race race,boolean limited){
            switch(kind){
                case PATH:
                    double duration=seconds;
                    if(limited){
                        double length=race.boat.gestureLength(target,across,along,count);
                        duration=Math.max(duration,length/StrokeLimits.NORMAL_SPEED);
                    }
                    race.gesture(target,across,along,count,duration);
                    break;
                case PLANT:race.plant(target);break;
                case RUDDER:race.rudder(target);break;
                default:race.command(target,kind==BACK);
            }
        }
    }

    private static final double[] OUT={StrokeLimits.OUTBOARD,StrokeLimits.OUTBOARD};
    private static final double[] DRIVE={StrokeLimits.CENTRE_LENGTH/2,-StrokeLimits.CENTRE_LENGTH/2};
    private static final double[] BACKWATER={DRIVE[1],DRIVE[0]};
    private final Order[] buffer=new Order[CAPACITY];
    private final Order[] pending=new Order[6];
    private final int[] due=new int[6];
    private final boolean[] executing=new boolean[6];
    private final CrewEffort[] people;
    private final Crew crew;
    private final CrewLife[] lives;
    private final int[] nextRow=new int[2],delays=new int[6];
    final CrewInitiative initiative;
    final Brush brush;
    private int activeMask,objective,rollSeed;
    boolean enjoying,ashore;
    private static int moving(Boat boat){
        int mask=0;
        for(int i=0;i<6;i++)if(boat.stroking(i)||boat.push(i).active())mask|=1<<i;
        return mask;
    }
    CrewLife life(int seat){return lives[crew.seats[seat]];}
    boolean pendingSelf(int i){return initiative.pending()==i||initiative.balance.pending()==i;}
    boolean self(int i){return initiative.acting(i)||initiative.balance.acting(i);}
    double courseShare(int i){
        // Until the first proven independent correction a new crew only
        // watches. Returning paddlers keep their own experience.
        return initiative.successes==0&&experience(i)<.04?0:initiative.balance.commandShare(i);
    }
    double experience(int i){return initiative.memory(crew.seats[i]).experience;}
    void seed(int slot){rollSeed=0x4cc9b629^(slot+13)*1865489;}
    double roll(){
        rollSeed^=rollSeed<<13;
        rollSeed^=rollSeed>>>17;
        rollSeed^=rollSeed<<5;
        return (rollSeed>>>1)/2147483648.;
    }
    void interrupt(int i){executing[i]=false;due[i]=Integer.MAX_VALUE;initiative.cancel();}
    void drift(Boat b){
        if(crew==null)return;
        enjoying=!enjoying;
        size=0;
        clearPending();
        for(int i=0;i<6;i++)if(b.planted(i))b.plant(i,false);
    }
    private int size;
    int sequence;

    MatchOrders(Crew crew){
        this.crew=crew;
        lives=crew==null?null:new CrewLife[Crew.TEAM.length];
        brush=crew==null?null:new Brush();
        initiative=crew==null?null:new CrewInitiative();
        seed(0);
        people=crew==null?null:new CrewEffort[Crew.TEAM.length];
        if(crew!=null){
            for(int i=0;i<people.length;i++){
                people[i]=new CrewEffort(i);
                lives[i]=new CrewLife(i);
            }
            for(int i=0;i<6;i++)pending[i]=new Order();
            clearPending();
        }
    }
    CrewEffort effort(int seat){return people[crew.seats[seat]];}
    void shiftClock(int offset){
        for(int i=0;i<6;i++)if(waiting(i))due[i]+=offset;
    }
    boolean waiting(int seat){return crew!=null&&due[seat]!=Integer.MAX_VALUE;}
    // A ready order can still be waiting for the previous stroke to finish.
    int remainingTicks(int seat,int now){return waiting(seat)?Math.max(0,due[seat]-now):0;}
    int state(int seat){
        if(crew==null)return 0;
        CrewEffort p=effort(seat);
        return p.exhausted()?3:p.limited()?2:waiting(seat)?1:0;
    }
    // Switching helms keeps physical strokes, work and practice.
    void clearPending(){
        if(initiative!=null){initiative.cancel();initiative.balance.interrupt();}
        for(int i=0;i<6;i++)due[i]=Integer.MAX_VALUE;
    }
    void relaunched(){
        if(brush!=null)brush.reset();
        if(initiative!=null&&initiative.confirmed()){
            for(int i=0;i<6;i++)due[i]=Integer.MAX_VALUE;
        }else clearPending();
        for(int i=0;i<6;i++)executing[i]=false;
    }
    boolean add(int kind,int target){
        return offer(sequence+1,kind,target,null,null,0,0);
    }
    boolean offer(int seq,int kind,int target,double[] across,double[] along,int count,double seconds){
        if(ashore||seq<=sequence||size==CAPACITY||kind<0||(kind>RESCUE&&(kind!=DUCK||brush==null||target!=0))||target<0||target>8||
                kind>=PLANT&&target>5||kind==RUDDER&&target<4)return false;
        if(kind==PATH){
            if(!(seconds>0&&seconds<Double.POSITIVE_INFINITY)||count<2||count>StrokeGesture.SIZE||
                    across==null||along==null||count>across.length||count>along.length)return false;
            for(int j=0;j<count;j++)
                if(!(Math.abs(across[j])<1e4&&Math.abs(along[j])<1e4))return false;
        }
        if(buffer[size]==null)buffer[size]=new Order();
        buffer[size++].set(kind,target,across,along,count,seconds);
        sequence=seq;
        enjoying=false;
        return true;
    }
    private void accept(Boat boat,Order o,int seat,int now,boolean automatic){
        // Re-evaluate continuous steering when the paddle is free. An individual
        // gesture or tap can still be given during the previous stroke.
        if((automatic||o.target>=6)&&(boat.stroking(seat)||boat.push(seat).active()))return;
        CrewEffort p=effort(seat);
        if(p.exhausted()||life(seat).busy()||brush.blocked(seat))return;
        initiative.command(seat,direction(o));
        if(waiting(seat)){
            // Repeating a key cannot delay the first stroke or enqueue a backlog.
            // Explicit blade placement takes priority over a pending drive.
            if(o.kind!=PLANT&&o.kind!=RUDDER||o.kind==pending[seat].kind)return;
        }
        double share=o.kind==FORWARD&&o.target==8?courseShare(seat):0;
        if(share==0)pending[seat].set(o.kind,seat,o.across,o.along,o.count,o.seconds);
        else{
            // Keep manually traced paths, one-side steering, sprint and
            // backwater literal. Only trim an ordinary all-forward call.
            double length=1.67+.35*share;
            shortDrive[0]=length*.5;shortDrive[1]=-shortDrive[0];
            pending[seat].set(PATH,seat,OUT,shortDrive,2,length/StrokeLimits.voicePace(length,1+.15*share));
        }
        due[seat]=now+p.delayTicks(life(seat).mood());
    }
    private static int direction(Order o){
        if(o.kind==PATH)return (int)Math.signum(o.along[0]-o.along[o.count-1]);
        return o.kind==FORWARD?1:o.kind==BACK?-1:0;
    }
    void drain(Race race,int now,boolean automatic){
        for(int i=0;i<size;i++){
            Order o=buffer[i];
            if(o.kind==DUCK){brush.command();continue;}
            if(o.kind==RESCUE){
                race.rescue();
                break;
            }
            if(crew!=null)initiative.heard(o.target,direction(o));
            if(crew==null)o.apply(race,false);
            else for(int seat=0;seat<6;seat++)if(Race.includes(o.target,seat))accept(race.boat,o,seat,now,automatic);
        }
        size=0;
        if(crew==null)return;
        brush.before(race,this,now,automatic);
        Boat boat=race.boat;
        for(int seat=0;seat<6;seat++){
            CrewEffort p=effort(seat);
            boolean away=life(seat).busy()||brush.blocked(seat);
            if(brush.blocked(seat))executing[seat]=false;
            boat.workLimit(seat,away?0:p.availableWork());
            if(p.exhausted()||away){
                due[seat]=Integer.MAX_VALUE;
                if(boat.planted(seat))boat.plant(seat,false);
                continue;
            }
            if(now<due[seat]||boat.stroking(seat)||boat.push(seat).active())continue;
            pending[seat].apply(race,p.limited());
            initiative.stroke(seat,direction(pending[seat]));
            due[seat]=Integer.MAX_VALUE;
            executing[seat]=boat.stroking(seat)||boat.push(seat).active();
        }
    }
    // Take the observation at fixed tick boundaries. Only the visible surface
    // and velocity relative to land are used. No flow, depth or damage values.
    void prepare(Race r,int now,int goal,boolean room){
        if(crew==null)return;
        Boat b=r.boat;
        activeMask=moving(b);
        if(goal!=objective){initiative.cancel();objective=goal;}
        CrewBalance balance=initiative.balance;
        if(enjoying||b.grounded()||r.onWood()||!Maneuver.observe(initiative,r,now,goal,room)){
            balance.interrupt();initiative.cancel();return;
        }
        if(!room||brush.distance()<5)balance.interrupt();
        else balance.watch(b);
        if(now%PaddlerMemory.PERIOD!=0&&initiative.pending()<0&&!balance.due(now))return;
        int available=0;
        for(int i=0;i<6;i++){
            if(b.push(i).active()){balance.interrupt();initiative.cancel();return;}
            if(b.planted(i)){balance.interrupt();initiative.hold();return;}
            if(b.busy(i)||life(i).busy()||brush.blocked(i)||waiting(i)||effort(i).exhausted())continue;
            available|=1<<i;
            delays[i]=effort(i).delayTicks(life(i).mood());
        }
        double s=r.station,c=r.river.direction(s),angle=b.yaw-c;
        double x=r.river.offset(b.x,b.y,s),drift=b.vx*Math.cos(c)-b.vy*Math.sin(c);
        double speed=b.vx*Math.sin(c)+b.vy*Math.cos(c);
        double heading=Math.atan2(Math.sin(angle),Math.cos(angle));
        boolean safe=Math.abs(heading)<.60&&Math.abs(b.yawRate())<.30&&
                Math.min(x-r.river.left(s),r.river.right(s)-x)>2.6;
        boolean open=safe&&room&&brush.distance()>=5;
        double error=CrewBalance.error(heading,b.yawRate(),speed,drift,x-r.river.center(s),r.river.width(s));
        int cues=open?CrewCues.observe(r,!r.fleet.autoHelm(r.slot)):0;
        if(!open)balance.interrupt();
        else if(now%PaddlerMemory.PERIOD==0)balance.cruise(now,s,speed,error,cues);
        if(balance.due(now)){
            int other=balance.pending();
            if(!open||(available&(1<<other))==0||
                    !volunteer(b,other,false,balance.share(other))){
                initiative.cancel();return;
            }
            balance.join(life(other).mood());
            activeMask|=1<<other;
            return;
        }
        int id=initiative.choose(now,crew,available,safe,speed,drift,heading,
                r.river.width(s),s,x-r.river.center(s),delays);
        if(id>=0){
            if(open&&initiative.canPair())balance.plan(now,id,available,delays,balance.demand(error),cues);
            boolean ok=volunteer(b,id,initiative.reverse(),balance.share(id));
            initiative.launched(ok,life(id).mood());
            if(ok)activeMask|=1<<id;
        }
    }
    private final double[] shortDrive=new double[2];
    private boolean volunteer(Boat b,int seat,boolean reverse,double share){
        // A shorter pull on the light side and a faster catch on the loaded
        // side, both inside the same gesture, work and fatigue limits.
        double strength=1.04+share*(share>0?.12:.25);
        if(effort(seat).limited())strength=Math.min(1,strength);
        double length=StrokeLimits.CENTRE_LENGTH*(1+.60*Math.min(0,share));
        double[] path=reverse?BACKWATER:DRIVE;
        if(share<0){
            shortDrive[0]=length*.5;shortDrive[1]=-shortDrive[0];path=shortDrive;
        }
        double duration=length/StrokeLimits.voicePace(length,strength);
        return b.stroke(seat,OUT,path,2,duration,strength);
    }
    void finishTick(Boat boat){
        if(crew==null)return;
        for(int i=0;i<6;i++){
            CrewEffort p=effort(i);
            p.tick(boat.takeWork(i));
            if(executing[i]&&!boat.stroking(i)&&!boat.push(i).active()){
                executing[i]=false;
                p.completedOrder();
            }
        }
    }

    void after(Race r,int now,int goal,boolean collided){
        if(crew==null)return;
        Boat b=r.boat;
        int moving=moving(b);
        if(collided||r.onWood()||b.grounded())initiative.balance.interrupt();
        initiative.finish(now+1,crew,r.station,r.river.offset(b.x,b.y,r.station)-r.river.center(r.station),
                moving,collided||r.onWood()||b.grounded()||(r.done||goal!=objective)&&!initiative.confirmed());
        double impact=b.damage.impactAcceleration();
        if(impact<=CrewLife.impactThreshold(true))return;
        for(int i=0;i<6;i++){
            if(((activeMask|moving)&(1<<i))!=0||life(i).action()==CrewLife.OVERBOARD)continue;
            boolean exhausted=effort(i).exhausted();
            // An ineligible seat must not consume the next paddler's roll.
            if(impact<=CrewLife.impactThreshold(exhausted))continue;
            life(i).hit(impact,roll(),exhausted);
            if(life(i).action()==CrewLife.OVERBOARD){
                due[i]=Integer.MAX_VALUE;
                if(b.planted(i))b.plant(i,false);
            }
        }
    }
    void live(Boat boat,MatchWeather sky,double minutes,boolean ashore){
        if(crew==null)return;
        int left=CrewLife.next(lives,crew.seats,0,nextRow[0]);
        int right=CrewLife.next(lives,crew.seats,1,nextRow[1]);
        boolean resting=enjoying&&moving(boat)==0;
        for(int i=0;i<6;i++){
            CrewLife life=life(i);
            boolean busy=life.busy();
            boolean start=!ashore&&!brush.blocked(i)&&(i==left||i==right)&&!boat.busy(i);
            life.tick(effort(i),sky.weather(),sky.hot(),minutes,start,resting);
            if(busy&&!life.busy())nextRow[i&1]=(i/2+1)%3;
            if(!busy&&life.busy()){
                due[i]=Integer.MAX_VALUE;
                if(pendingSelf(i))initiative.cancel();
            }
        }
    }

    void snapshot(Snapshot s,Race r,boolean loads){
        sequence=s.i(sequence); size=s.i(size); activeMask=s.i(activeMask); objective=s.i(objective);
        rollSeed=s.i(rollSeed);
        enjoying=s.b(enjoying); ashore=s.b(ashore);
        if(size<0||size>CAPACITY)throw Snapshot.invalid();
        s.ints(nextRow); s.ints(due); s.ints(delays); s.flags(executing);
        for(int j=0;j<size;j++){
            if(buffer[j]==null)buffer[j]=new Order();
            sync(s,buffer[j]);
        }
        for(int j=0;j<6;j++)if(waiting(j))sync(s,pending[j]);
        for(int j=0;j<lives.length;j++){
            lives[j].snapshot(s);
            people[j].snapshot(s);
        }
        brush.snapshot(s,r,loads);
        initiative.snapshot(s);
    }
    private static void sync(Snapshot s,Order o){
        o.kind=s.i(o.kind);o.target=s.i(o.target);
        if(o.kind!=PATH)return;
        o.count=s.i(o.count);o.seconds=s.d(o.seconds);
        if(o.count<2||o.count>StrokeGesture.SIZE)throw Snapshot.invalid();
        if(o.across==null){o.across=new double[StrokeGesture.SIZE];o.along=new double[StrokeGesture.SIZE];}
        for(int k=0;k<o.count;k++){
            o.across[k]=s.d(o.across[k]);o.along[k]=s.d(o.along[k]);
        }
    }
}
