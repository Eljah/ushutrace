package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;

/** Personal, bounded observations. No reference to a hull, other seats, or the river model. */
final class PaddlerMemory {
    static final int WINDOW=156, PERIOD=39;
    static final int ALL_FORWARD=0x555; // six two-bit command fields
    static final class View {
        double speed,drift,heading,distance,lateral;
        int reach,orders,task,shape;
        void snapshot(Snapshot s){
            speed=s.d(speed);drift=s.d(drift);heading=s.d(heading);
            distance=s.d(distance);lateral=s.d(lateral);
            reach=s.i(reach);orders=s.i(orders);task=s.i(task);shape=s.i(shape);
            if(task<0||task>Maneuver.LAND)throw Snapshot.invalid();
        }
        void copy(View v){
            speed=v.speed;drift=v.drift;heading=v.heading;reach=v.reach;orders=v.orders;task=v.task;shape=v.shape;
            distance=v.distance;lateral=v.lateral;
        }
        double difference(View v,int seat){
            if(task!=v.task||shape!=v.shape||reach!=v.reach||((orders^v.orders)&~(3<<(seat*2)))!=0)return 4;
            double a=abs(speed-v.speed)/.2,b=abs(drift-v.drift)/.1,c=abs(heading-v.heading)/toRadians(5);
            if(a>1||b>1||c>1)return 4;
            if(task<Maneuver.GAP)return a+b+c;
            double d=abs(distance-v.distance)/max(.8,.2*distance),e=abs(lateral-v.lateral)/1.2;
            return d>1||e>1?4:.6*(a+b+c+d+e);
        }
    }
    private static final class Sample {
        final View start=new View();
        int side,action,speed;
        double drift;
        boolean failed;
    }
    // A long placid reach must not evict the last approach to a berth.
    private static final class History {
        final Sample[] samples=new Sample[32];
        int count,write;
    }
    private final History[] byTask=new History[4];
    private final double[] near=new double[3];
    private final Sample[] nearest=new Sample[3];
    private final double learn;
    private double fast,slow;
    double experience,ready;
    int control,choice;
    double gain;
    PaddlerMemory(int person){learn=CrewProfile.of(person).kLearn;}

    void observeDrift(double residual){
        fast+=(residual-fast)*.5;
        slow+=(residual-slow)*.125;
    }
    double bias(){return .75*fast+.25*slow;}

    // Units are mm/s. Only a completed, unsolicited manoeuvre can earn credit.
    boolean reward(int result,int best,double mood){
        if(result-best<=80)return false;
        experience+=.05*learn*(.5+.5*mood)*(1-experience);
        return true;
    }
    void record(View view,int seat,int action,int speed,double drift,boolean failed){
        // Fit the action's effect from earlier comparable windows only.
        // The captain called for equal work. Any measured imbalance is a
        // cue even when we cannot tell whether the other paddle was used.
        if(view.task==Maneuver.REACH&&(view.orders==ALL_FORWARD||action==0&&view.orders==0))
            observeDrift(drift);
        else if(view.task==Maneuver.REACH&&find(view,seat,0)==3){
            double base=averageDrift();
            if(find(view,seat,action)==3)observeDrift(drift-(averageDrift()-base));
        }
        if(byTask[view.task]==null)byTask[view.task]=new History();
        History h=byTask[view.task];
        int write=h.write;
        Sample[] samples=h.samples;
        if(samples[write]==null)samples[write]=new Sample();
        Sample s=samples[write];
        h.write=(write+1)%samples.length;
        h.count=min(h.count+1,samples.length);
        s.start.copy(view);s.side=seat&1;s.action=action;s.speed=speed;s.drift=drift;s.failed=failed;
    }
    private double averageDrift(){return (nearest[0].drift+nearest[1].drift+nearest[2].drift)/3;}
    private int median(){
        int a=nearest[0].speed,b=nearest[1].speed,c=nearest[2].speed;
        return a+b+c-min(a,min(b,c))-max(a,max(b,c));
    }
    private int find(View v,int seat,int action){
        History h=byTask[v.task];
        if(h==null)return 0;
        Sample[] samples=h.samples;
        int write=h.write,n=0;
        for(int i=0;i<h.count;i++){
            Sample s=samples[(write-1-i+samples.length)%samples.length];
            if(s.side!=(seat&1)||s.action!=action)continue;
            double d=s.start.difference(v,seat);
            if(d>3||n==3&&d>=near[2])continue;
            int k=min(n,2);
            while(k>0&&d<near[k-1]){
                nearest[k]=nearest[k-1];near[k]=near[k-1];k--;
            }
            near[k]=d;nearest[k]=s;
            n=min(3,n+1);
        }
        return n;
    }

    // Positive drift is towards starboard. Forward on starboard offsets it.
    boolean predict(View v,int seat,boolean accrue){
        choice=0;gain=0;
        if(find(v,seat,0)<3)return false;
        // Compare speed gains on the same reach. Otherwise the first,
        // fastest seconds after a captain stops rowing make later unassisted
        // strokes look useless even when the boat accelerates.
        control=Integer.MIN_VALUE;
        for(Sample sample:nearest){
            int entry=v.task==Maneuver.REACH?(int)round(1000*(v.speed-sample.start.speed)):0;
            control=max(control,sample.speed+entry);
        }
        int base=median();
        double background=averageDrift(),b=bias();
        // A turn should straighten the hull. On an approach the expected
        // sideways motion must carry us towards the visible opening or berth.
        if(v.task==Maneuver.TURN)b+=sin(v.heading)*max(.5,v.speed);
        if(v.task>=Maneuver.GAP){
            double seconds=max(1.,v.distance/max(.5,v.speed));
            b+=v.drift-v.lateral/seconds;
        }
        for(int action=1;action>=-1;action-=2){
            int side=(seat&1)==1?1:-1;
            int n=find(v,seat,action);
            if(n<3){
                // No speculative reverse strokes. Retire the prior after a failed trial.
                if(action<0||v.task>=Maneuver.GAP)continue;
                boolean failed=false;
                for(int j=0;j<n;j++)failed|=nearest[j].failed;
                if(failed)continue;
            }
            double improvement=n==3?(median()-base)/1000.:.12;
            if(abs(b)>.10){
                double effect=n==3?averageDrift()-background:-side*action*.12;
                if(abs(b+effect)>=abs(b))continue;
            }else if(action<0&&v.task!=Maneuver.LAND)continue;
            if(improvement>.08&&improvement>gain){choice=action;gain=improvement;}
        }
        if(choice==0)return false;
        if(accrue)ready=min(1,ready+.125+.75*experience);
        return ready>=1;
    }

    void snapshot(Snapshot s){
        experience=s.d(experience);ready=s.d(ready);
        fast=s.d(fast);slow=s.d(slow);
        choice=s.i(choice);control=s.i(control);gain=s.d(gain);
        for(int i=0;i<byTask.length;i++){
            if(!s.b(byTask[i]!=null)){byTask[i]=null;continue;}
            if(s.reading)byTask[i]=new History();
            History h=byTask[i];
            h.write=s.i(h.write);h.count=s.i(h.count);
            if(h.count<0||h.count>h.samples.length||h.write<0||h.write>=h.samples.length||
                    h.count<h.samples.length&&h.write!=h.count)throw Snapshot.invalid();
            for(int j=0;j<h.count;j++){
                if(s.reading)h.samples[j]=new Sample();
                Sample sample=h.samples[j];
                sample.start.snapshot(s);
                sample.side=s.i(sample.side);sample.action=s.i(sample.action);
                sample.speed=s.i(sample.speed);sample.drift=s.d(sample.drift);
                sample.failed=s.b(sample.failed);
            }
        }
    }
}
