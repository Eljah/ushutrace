package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import static ru.eljah.ushu.PaddlerMemory.*;
import static java.lang.Math.*;

/** One proposal per crew. Decisions use only visible motion and heard orders. */
final class CrewInitiative {
    private static final class Window {
        final View start=new View();
        final int[] people=new int[6];
        double station,offset;
        int from,commands;
        boolean active;
        void begin(View v,int now,Crew crew,double station,double offset){
            start.copy(v);this.station=station;this.offset=offset;
            from=now;active=true;commands=0;
            System.arraycopy(crew.seats,0,people,0,6);
        }
        void snapshot(Snapshot s){
            active=s.b(active);
            if(!active)return;
            start.snapshot(s);s.ints(people);
            station=s.d(station);offset=s.d(offset);
            from=s.i(from);commands=s.i(commands);
        }
        int result(int now,double s){
            double d=start.task>=Maneuver.GAP?start.distance:s-station;
            return (int)round(60000*d/max(1,now-from));
        }
    }
    // Four overlapping controls on a reach. At a gate or a berth the last
    // 24 sightings all end at a single, physically confirmed finish.
    private final Window[] windows=new Window[24];
    private final Window trial=new Window();
    CrewBalance balance=new CrewBalance();
    private final View view=new View();
    private final PaddlerMemory[] memories=new PaddlerMemory[Crew.TEAM.length];
    private int turn,seat=-1,person,action,due,best,ring,recent,accepted;
    private double mood;
    private boolean started,completed,confirmed;
    int successes,attempts;
    int task;
    double goal;
    CrewInitiative(){for(int i=0;i<windows.length;i++)windows[i]=new Window();}
    PaddlerMemory memory(int id){
        if(memories[id]==null)memories[id]=new PaddlerMemory(id);
        return memories[id];
    }
    int pending(){return started?-1:seat;}
    boolean acting(int i){return started&&seat==i&&!completed;}
    void objective(int type,double target,int shape,double remaining,double lateral){
        if(task!=type||goal!=target){
            int heard=accepted;
            cancel();
            accepted=heard;
            task=type;goal=target;
        }
        view.distance=remaining;view.shape=shape;view.lateral=lateral;
    }
    void landed(int pitch){if(task==Maneuver.LAND&&goal==pitch)confirmed=true;}
    void exited(){if(task==Maneuver.GAP)confirmed=true;}
    boolean confirmed(){return confirmed;}
    private void discard(){
        balance.cancel();
        seat=-1;started=completed=false;
        for(Window w:windows)w.active=false;
        ring=recent=accepted=0;
    }
    void cancel(){
        discard();
        task=Maneuver.REACH;goal=0;confirmed=false;
        view.distance=view.lateral=view.shape=0;
    }
    // A deliberate hold invalidates an independent trial, but the approach
    // before the captain's brake remains a useful commanded observation.
    void hold(){
        if(task!=Maneuver.LAND)cancel();
        else if(started)discard();
        else{seat=-1;accepted=0;}
    }
    // Listen before availability and fatigue are checked. An absent paddler
    // hears the same side command as everyone else. Actual execution is only
    // used to mark one's own action in a finished training example.
    void heard(int target,int direction){
        if(direction==0)return;
        for(int i=0;i<6;i++)if(Race.includes(target,i))
            recent|=(direction>0?1:2)<<(i*2);
    }
    void command(int i,int direction){
        if(started||i==seat||seat>=0&&direction<=0)discard();
        accepted|=1<<i;
    }
    void stroke(int i,int direction){
        if(started){discard();return;}
        if(direction==0){hold();return;}
        int code=(direction>0?1:2)<<(i*2);
        for(Window w:windows)if(w.active)w.commands|=code;
    }
    // Called after parsing all orders, including those scheduled for this tick.
    int choose(int now,Crew crew,int available,boolean safe,double speed,double drift,double heading,
               double width,double station,double offset,int[] delays){
        available&=~accepted;
        accepted=0;
        if(!safe){hold();return -1;}
        if(started||now%PERIOD!=0&&(seat<0||now<due))return -1;
        view.speed=speed;view.drift=drift;view.heading=heading;
        view.reach=width<10?0:width<18?1:2;
        view.task=task;
        if(task==Maneuver.REACH&&abs(heading)>.20)view.task=Maneuver.TURN;
        view.orders=recent;
        if(task==Maneuver.LAND&&view.distance<.75||task==Maneuver.GAP&&view.distance<3.6){
            seat=-1;return -1;
        }
        if(seat>=0&&now>=due){
            PaddlerMemory m=memory(person);
            if(crew.seats[seat]!=person||(available&(1<<seat))==0||
                    !m.predict(view,seat,false)||m.choice!=action){discard();return -1;}
            best=m.control;
            trial.begin(view,now,crew,station,offset);
            started=true;
            return seat;
        }
        if(now%PERIOD!=0)return -1;
        recent=0;
        if(seat>=0)return -1;
        Window w=windows[ring];
        ring=(ring+1)%(task>=Maneuver.GAP?windows.length:4);
        w.begin(view,now,crew,station,offset);
        double top=0;
        for(int n=0;n<6;n++){
            int i=(turn+n)%6;
            if((available&(1<<i))==0)continue;
            PaddlerMemory m=memory(crew.seats[i]);
            if(m.predict(view,i,true)&&m.gain>top){
                seat=i;person=crew.seats[i];top=m.gain;action=m.choice;due=now+delays[i];
            }
        }
        return -1;
    }
    boolean reverse(){return action<0;}
    boolean canPair(){
        return started&&action>0&&task==Maneuver.REACH&&
                (successes>=4||memory(person).experience>=.12);
    }
    void launched(boolean success,double ownMood){
        if(!success){cancel();return;}
        attempts++;
        memory(person).ready=0;turn=(seat+1)%6;mood=ownMood;
        for(Window w:windows)w.active=false;
        recent=0;
    }
    // No crossing credit merely for approaching the target. Collision, rescue,
    // a changed objective or a second command prevent a speed award.
    void finish(int now,Crew crew,double station,double offset,int moving,boolean interrupted){
        if(interrupted){cancel();return;}
        boolean terminal=task>=Maneuver.GAP;
        if(started){
            if((moving&(1<<seat))==0)completed=true;
            if(terminal&&now-trial.from>30*60){cancel();return;}
            if(terminal?!confirmed:now-trial.from<WINDOW)return;
            if(completed&&person==crew.seats[seat]){
                PaddlerMemory m=memory(person);
                int v=trial.result(now,station);
                double drift=(offset-trial.offset)*60/max(1,now-trial.from);
                int other=balance.partner();
                if(other>=0){
                    // Never count a paired result as evidence for a solo drive.
                    if(!balance.acting(other)||crew.seats[other]!=trial.people[other]||
                            (moving&(1<<other))!=0){cancel();return;}
                    int score=balance.evaluate(v,best,drift);
                    if(m.reward(score,best,mood)){
                        memory(crew.seats[other]).reward(score,best,balance.mood());
                        successes++;
                    }
                }else{
                    boolean won=m.reward(v,best,mood);
                    m.record(trial.start,seat,action,v,drift,!won);
                    if(won)successes++;
                }
            }
            cancel();return;
        }
        if(terminal&&!confirmed)return;
        for(int j=0;j<(terminal?windows.length:4);j++){
            Window w=windows[j];
            int elapsed=now-w.from;
            if(!w.active||!terminal&&elapsed<WINDOW||elapsed<PERIOD)continue;
            int v=w.result(now,station);
            double drift=(offset-w.offset)*60/elapsed;
            for(int i=0;i<6;i++){
                int code=(w.commands>>(i*2))&3;
                if(code!=3&&crew.seats[i]==w.people[i])
                    memory(crew.seats[i]).record(w.start,i,code==2?-1:code,v,drift,false);
            }
            w.active=false;
        }
        if(confirmed)cancel();
    }

    void snapshot(Snapshot s){
        turn=s.i(turn);seat=s.i(seat);person=s.i(person);action=s.i(action);due=s.i(due);
        best=s.i(best);ring=s.i(ring);recent=s.i(recent);accepted=s.i(accepted);
        mood=s.d(mood);goal=s.d(goal);task=s.i(task);
        successes=s.i(successes);attempts=s.i(attempts);
        started=s.b(started);completed=s.b(completed);confirmed=s.b(confirmed);
        if(turn<0||turn>=6||seat< -1||seat>=6||started&&seat<0||
                person<0||person>=memories.length||task<0||task>Maneuver.LAND||
                ring<0||ring>=windows.length)throw Snapshot.invalid();
        view.snapshot(s);trial.snapshot(s);
        for(Window w:windows)w.snapshot(s);
        for(int i=0;i<memories.length;i++){
            if(s.b(memories[i]!=null))memory(i).snapshot(s);
            else memories[i]=null;
        }
    }
}
