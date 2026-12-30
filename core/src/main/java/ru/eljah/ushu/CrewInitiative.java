package ru.eljah.ushu;

import static ru.eljah.ushu.PaddlerMemory.*;
import static java.lang.Math.*;

/** One proposal per crew. Decisions use only the visible course and heard orders.
 * The four overlapping control windows have independent start observations. */
final class CrewInitiative {
    private static final class Window {
        final View start=new View();
        double station,offset;
        int until,commands;
        void begin(View v,int now,double station,double offset){
            start.copy(v);this.station=station;this.offset=offset;
            until=now+WINDOW;commands=0;
        }
    }
    private final Window[] windows={new Window(),new Window(),new Window(),new Window()};
    private final Window trial=new Window();
    private final View view=new View();
    private final PaddlerMemory[] memories=new PaddlerMemory[Crew.TEAM.length];
    private int turn,seat=-1,person,action,due,best,ring,recent,accepted;
    private double mood;
    private boolean started,completed;
    int successes,attempts;
    PaddlerMemory memory(int id){
        if(memories[id]==null)memories[id]=new PaddlerMemory(id);
        return memories[id];
    }
    int pending(){return started?-1:seat;}
    boolean acting(int i){return started&&seat==i&&!completed;}
    void cancel(){
        seat=-1;started=completed=false;
        for(Window w:windows)w.until=0;
        recent=accepted=0;
    }
    void command(int i,int direction){
        // A new captain manoeuvre could independently explain a speed gain.
        if(started||i==seat||seat>=0&&direction<=0)cancel();
        accepted|=1<<i;
    }
    void stroke(int i,int direction){
        if(started||direction==0){cancel();return;}
        int code=(direction>0?1:2)<<(i*2);
        recent|=code;
        for(Window w:windows)if(w.until!=0)w.commands|=code;
    }
    // Called after parsing all orders, including those scheduled for this tick.
    int choose(int now,Crew crew,int available,boolean safe,double speed,double drift,double heading,
               double width,double station,double offset,int[] delays){
        available&=~accepted;
        accepted=0;
        if(!safe){cancel();return -1;}
        if(started||now%PERIOD!=0&&(seat<0||now<due))return -1;
        view.speed=speed;view.drift=drift;view.heading=heading;
        view.reach=width<10?0:width<18?1:2;
        view.orders=recent;
        if(seat>=0&&now>=due){
            PaddlerMemory m=memory(person);
            if(crew.seats[seat]!=person||(available&(1<<seat))==0||
                    !m.predict(view,seat,false)||m.choice!=action){cancel();return -1;}
            best=m.control;
            trial.begin(view,now,station,offset);
            started=true;
            return seat;
        }
        if(now%PERIOD!=0)return -1;
        recent=0;
        if(seat>=0)return -1;
        Window w=windows[ring];
        ring=(ring+1)%windows.length;
        w.begin(view,now,station,offset);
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
    void launched(boolean success,double ownMood){
        if(!success){cancel();return;}
        attempts++;
        memory(person).ready=0;turn=(seat+1)%6;mood=ownMood;
        for(Window w:windows)w.until=0;
        recent=0;
    }
    private static int result(Window w,double s){return (int)round(60000*(s-w.station)/WINDOW);}
    // An interrupted sample never turns into a reward or an idle comparison.
    void finish(int now,Crew crew,double station,double offset,int moving,boolean interrupted){
        if(interrupted){cancel();return;}
        if(started){
            if((moving&(1<<seat))==0)completed=true;
            if(now<trial.until)return;
            if(completed&&person==crew.seats[seat]){
                PaddlerMemory m=memory(person);
                int v=result(trial,station);
                boolean won=m.reward(v,best,mood);
                m.record(trial.start,seat,action,v,(offset-trial.offset)*60/WINDOW,!won);
                if(won)successes++;
            }
            cancel();return;
        }
        for(Window w:windows)if(w.until!=0&&now>=w.until){
            int v=result(w,station);
            double drift=(offset-w.offset)*60/WINDOW;
            for(int i=0;i<6;i++){
                int code=(w.commands>>(i*2))&3;
                if(code!=3)memory(crew.seats[i]).record(w.start,i,code==2?-1:code,v,drift,false);
            }
            w.until=0;
        }
    }
}
