package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.StrokeLimits;

/** Per-boat ingress, then one independent pending command per seat.
 * No positions, client clocks, fatigue values or microphone data cross this boundary. */
final class MatchOrders {
    static final int FORWARD=0,BACK=1,PLANT=2,RUDDER=3,PATH=4,RESCUE=5;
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

    private final Order[] buffer=new Order[CAPACITY];
    private final Order[] pending=new Order[6];
    private final int[] due=new int[6];
    private final boolean[] executing=new boolean[6];
    private final CrewEffort[] people;
    private final Crew crew;
    private int size;
    int sequence;

    MatchOrders(Crew crew){
        this.crew=crew;
        people=crew==null?null:new CrewEffort[Crew.TEAM.length];
        if(crew!=null){
            for(int i=0;i<people.length;i++)people[i]=new CrewEffort(i);
            for(int i=0;i<6;i++)pending[i]=new Order();
            clearPending();
        }
    }
    CrewEffort effort(int seat){return people[crew.seats[seat]];}
    boolean waiting(int seat){return crew!=null&&due[seat]!=Integer.MAX_VALUE;}
    int state(int seat){
        if(crew==null)return 0;
        CrewEffort p=effort(seat);
        return p.exhausted()?3:p.limited()?2:waiting(seat)?1:0;
    }
    // Switching helms keeps physical strokes, work and practice.
    void clearPending(){
        for(int i=0;i<6;i++)due[i]=Integer.MAX_VALUE;
    }
    void relaunched(){
        clearPending();
        for(int i=0;i<6;i++)executing[i]=false;
    }
    boolean add(int kind,int target){
        return offer(sequence+1,kind,target,null,null,0,0);
    }
    boolean offer(int seq,int kind,int target,double[] across,double[] along,int count,double seconds){
        if(seq<=sequence||size==CAPACITY||kind<0||kind>RESCUE||target<0||target>8||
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
        return true;
    }
    private void accept(Boat boat,Order o,int seat,int now,boolean automatic){
        // Re-evaluate continuous steering when the paddle is free. An individual
        // gesture or tap can still be given during the previous stroke.
        if((automatic||o.target>=6)&&(boat.stroking(seat)||boat.push(seat).active()))return;
        CrewEffort p=effort(seat);
        if(p.exhausted())return;
        if(waiting(seat)){
            // Repeating a key cannot delay the first stroke or enqueue a backlog.
            // Explicit blade placement takes priority over a pending drive.
            if(o.kind!=PLANT&&o.kind!=RUDDER||o.kind==pending[seat].kind)return;
        }
        pending[seat].set(o.kind,seat,o.across,o.along,o.count,o.seconds);
        due[seat]=now+p.delayTicks();
    }
    void drain(Race race,int now,boolean automatic){
        for(int i=0;i<size;i++){
            Order o=buffer[i];
            if(o.kind==RESCUE){
                race.rescue();
                break;
            }
            if(crew==null)o.apply(race,false);
            else for(int seat=0;seat<6;seat++)if(Race.includes(o.target,seat))accept(race.boat,o,seat,now,automatic);
        }
        size=0;
        if(crew==null)return;
        Boat boat=race.boat;
        for(int seat=0;seat<6;seat++){
            CrewEffort p=effort(seat);
            boat.workLimit(seat,p.availableWork());
            if(p.exhausted()){
                due[seat]=Integer.MAX_VALUE;
                if(boat.planted(seat))boat.plant(seat,false);
                continue;
            }
            if(now<due[seat]||boat.stroking(seat)||boat.push(seat).active())continue;
            pending[seat].apply(race,p.limited());
            due[seat]=Integer.MAX_VALUE;
            executing[seat]=boat.stroking(seat)||boat.push(seat).active();
        }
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
}
