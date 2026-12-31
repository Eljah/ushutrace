package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;

/** A second paddler may join a proven voluntary drive on an open reach.
 * Positive error means travelling too far right: load the starboard blade.
 * No access to crew reserves, damage or the velocity of the water. */
final class CrewBalance {
    private final double[] adjustment=new double[8];
    private final double[] practice=new double[8];
    private double imbalance,split,initialError,partnerMood;
    private int from=-1,sides,condition;
    private double start,entry,miss,trim;
    private int context,partner=-1,due;
    private boolean joined;
    int attempts,successes;

    // Missing work is visible as an imbalance of actual submerged drives.
    // A pause and a missed stroke fade naturally as new strokes are observed.
    void watch(Boat b){
        double excess=0;
        for(int i=0;i<6;i++)if(b.driving(i)){
            excess+=(i&1)==0?1:-1;
            sides|=1<<(i&1);
        }
        imbalance+=(excess-imbalance)/54;
    }
    // Captains can give orders so frequently that there is no quiet window
    // for a solo trial. Learn small changes of effort during ordinary drives
    // too, without awarding personal experience for following an order.
    void interrupt(){from=-1;trim=imbalance=0;sides=0;}
    private int condition(int cues){return cues+(abs(imbalance)>.16?4:0);}
    void cruise(int now,double station,double speed,double error,int cues){
        if(from>=0&&now-from>=PaddlerMemory.WINDOW){
            if(sides==3){
                double gain=(station-start)*60/(now-from)-entry;
                boolean better=gain>.08&&abs(error)<abs(miss);
                if(better)practice[condition]+=.015*(1-practice[condition]);
                else if(gain<-.08)practice[condition]*=.992;
                if(abs(miss)>.04)learn(condition,miss,error,better,.18);
            }
            from=-1;
        }
        int key=condition(cues);
        if(from<0){
            from=now;start=station;entry=speed;miss=error;condition=key;sides=0;
        }
        double demand=demand(error);
        trim=abs(demand)<.04?0:max(-.55,min(.55,demand*(1.05+adjustment[key])))*practice[key];
    }
    double commandShare(int seat){return (seat&1)==0?-trim:trim;}
    void cancel(){partner=-1;joined=false;split=0;}
    int pending(){return joined?-1:partner;}
    boolean acting(int i){return joined&&partner==i;}
    boolean due(int now){return pending()>=0&&now>=due;}
    void join(double mood){partnerMood=mood;joined=true;attempts++;}
    int partner(){return partner;}

    // Conditions select a correction learned from previous outcomes. They
    // cannot supply a direction, create a proposal or change a command.
    static double error(double heading,double yawRate,double speed,double drift,double offset,double width){
        return heading+.65*yawRate+.52*atan2(drift,max(.75,speed))+.55*offset/max(6,width);
    }
    double demand(double course){
        return course+.45*max(-1,min(1,imbalance));
    }
    void plan(int now,int lead,int available,int[] delays,double demand,int cues){
        cancel();
        if(abs(demand)<.04)return;
        for(int j=0;j<3;j++){
            int seat=((lead^1)+2*j)%6;
            if((available&(1<<seat))!=0){partner=seat;break;}
        }
        if(partner<0)return;
        context=condition(cues);
        due=now+delays[partner];
        initialError=demand;
        split=max(-.74,min(.74,demand*(1.05+adjustment[context])));
    }
    double share(int i){return (i&1)==0?-split:split;}

    // Compare progress to the strongest matched control. Sideways error costs
    // progress. Learn less correction after overshoot, more after undershoot.
    int evaluate(int result,int control,double residual){
        int score=result-(int)round(300*abs(residual));
        boolean improved=score>control+80;
        learn(context,initialError,residual,improved,1);
        if(improved)successes++;
        return score;
    }
    private void learn(int key,double error,double residual,boolean improved,double rate){
        double relative=signum(error)*residual;
        double step=relative<-.04?-.08:relative>.04?.06:0;
        if(!improved&&step>=0)step=-.035;
        adjustment[key]=max(-.6,min(.8,adjustment[key]+rate*step));
    }
    void snapshot(Snapshot s){
        s.doubles(adjustment);s.doubles(practice);
        from=s.i(from);sides=s.i(sides);condition=s.i(condition);
        start=s.d(start);entry=s.d(entry);miss=s.d(miss);trim=s.d(trim);
        imbalance=s.d(imbalance);split=s.d(split);initialError=s.d(initialError);partnerMood=s.d(partnerMood);
        context=s.i(context);partner=s.i(partner);due=s.i(due);joined=s.b(joined);
        attempts=s.i(attempts);successes=s.i(successes);
        if(partner< -1||partner>=6||joined&&partner<0||context<0||context>=adjustment.length
                ||condition<0||condition>=practice.length)
            throw Snapshot.invalid();
    }
    double mood(){return partnerMood;}
}
