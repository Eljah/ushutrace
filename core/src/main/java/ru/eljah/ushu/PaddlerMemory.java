package ru.eljah.ushu;

import static java.lang.Math.*;

/** Personal, bounded observations. No reference to a hull, other seats, or the river model. */
final class PaddlerMemory {
    static final int WINDOW=156, PERIOD=39;
    static final class View {
        double speed,drift,heading;
        int reach,orders;
        void copy(View v){
            speed=v.speed;drift=v.drift;heading=v.heading;reach=v.reach;orders=v.orders;
        }
        double difference(View v,int seat){
            if(reach!=v.reach||((orders^v.orders)&~(3<<(seat*2)))!=0)return 4;
            double a=abs(speed-v.speed)/.2,b=abs(drift-v.drift)/.1,c=abs(heading-v.heading)/toRadians(5);
            return a>1||b>1||c>1?4:a+b+c;
        }
    }
    private static final class Sample {
        final View start=new View();
        int side,action,speed;
        double drift;
        boolean failed;
    }
    private final Sample[] samples=new Sample[32];
    private final double[] near=new double[3];
    private final Sample[] nearest=new Sample[3];
    private final double learn;
    private int count,write;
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
        if(action==0)observeDrift(drift);
        else if(find(view,seat,0)==3){
            double base=averageDrift();
            if(find(view,seat,action)==3)observeDrift(drift-(averageDrift()-base));
        }
        if(samples[write]==null)samples[write]=new Sample();
        Sample s=samples[write];
        write=(write+1)%samples.length;
        count=min(count+1,samples.length);
        s.start.copy(view);s.side=seat&1;s.action=action;s.speed=speed;s.drift=drift;s.failed=failed;
    }
    private double averageDrift(){return (nearest[0].drift+nearest[1].drift+nearest[2].drift)/3;}
    private int median(){
        int a=nearest[0].speed,b=nearest[1].speed,c=nearest[2].speed;
        return a+b+c-min(a,min(b,c))-max(a,max(b,c));
    }
    private int find(View v,int seat,int action){
        int n=0;
        for(int i=0;i<count;i++){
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
        control=max(nearest[0].speed,max(nearest[1].speed,nearest[2].speed));
        int base=median();
        double background=averageDrift(),b=bias();
        for(int action=1;action>=-1;action-=2){
            int side=(seat&1)==1?1:-1;
            int n=find(v,seat,action);
            if(n<3){
                // No speculative reverse strokes. Retire the prior after a failed trial.
                if(action<0)continue;
                boolean failed=false;
                for(int j=0;j<n;j++)failed|=nearest[j].failed;
                if(failed)continue;
            }
            double improvement=n==3?(median()-base)/1000.:.12;
            if(abs(b)>.10){
                double effect=n==3?averageDrift()-background:-side*action*.12;
                if(abs(b+effect)>=abs(b))continue;
            }else if(action<0)continue;
            if(improvement>.08&&improvement>gain){choice=action;gain=improvement;}
        }
        if(choice==0)return false;
        if(accrue)ready=min(1,ready+.125+.75*experience);
        return ready>=1;
    }
}
