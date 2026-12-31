package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;

/**
 * One captain learns how observed paddle travel changes THIS boat's motion.
 * The navigator supplies a bearing, never a choice of paddler or stroke.
 * No access to forces, hull damage, hydraulic data or personal reserves.
 */
final class HelmPractice {
    // Fit the change in speed (or yaw rate) over a fifth of a second
    // to immersed travel and initial speed. Forget older conditions gradually.
    static final class Response {
        private double xx,xv,vv,xy,vy;
        void learn(double travel,double before,double after){
            double dv=after-before;
            xx=.994*xx+travel*travel;
            xv=.994*xv+travel*before;
            vv=.994*vv+before*before;
            xy=.994*xy+travel*dv;
            vy=.994*vy+before*dv;
        }
        double gain(){
            return (xy-xv*vy/(vv+.01))/(xx+.01-xv*xv/(vv+.01));
        }
        double persistence(){
            double loss=(xv*gain()-vy)/(vv+.01);
            return .2/max(.14,min(.55,loss));
        }
        void snapshot(Snapshot s){
            xx=s.d(xx);xv=s.d(xv);vv=s.d(vv);xy=s.d(xy);vy=s.d(vy);
        }
    }
    private final Response turn=new Response(),drive=new Response();
    private final double[] lastY=new double[6];
    private final int[] expected=new int[6];
    private int random,observations,elapsed,previous,callAt,contacts,rescues,trees;
    private double differential,total,rotation,speed;
    private boolean observing;
    private static final int QUIET=0,GO=1,CHECK=2,BRACE=3;
    private int purpose;
    private double angle,pace,reach;
    private boolean narrow;

    final PacePractice notebook;
    HelmPractice(int seed){notebook=new PacePractice(seed);random=seed==0?0x6e2534ba:seed;}
    private int pick(int bound){
        random^=random<<13;
        random^=random>>>17;
        random^=random<<5;
        return (random>>>1)%bound;
    }
    private double noise(){return pick(2001)*.001-1;}
    private static int side(int i){return (i&1)==0?1:-1;}
    int skill(){return (int)(100*confidence());}
    private double confidence(){return observations/(observations+165.);}
    double bearing(){return angle;}
    double turnGain(){return turn.gain();}
    boolean exploring(){return observations<14||abs(turn.gain())<.001||abs(drive.gain())<.001;}
    void quiet(){purpose=QUIET;}
    void check(){purpose=CHECK;}
    void brace(){purpose=BRACE;}
    void aim(double bearing,double factor,double length,boolean tight){
        purpose=GO; angle=bearing;pace=factor;reach=length;narrow=tight;
    }

    // Only visible blade travel through water counts. An unheard order,
    // a paddle in the air, an idle boat or a collision teaches no steering.
    void watch(Race r,int now){
        Boat b=r.boat;
        if(!observing||now!=previous+1||b.contacts!=contacts||trees!=r.treeContacts||
                rescues!=r.rescues||b.grounded()||r.onWood()){
            notebook.reset();
            elapsed=0;
            differential=total=0;
            for(int i=0;i<6;i++){lastY[i]=b.bladeY(i);expected[i]=0;}
            if(!observing||now!=previous+1)callAt=now;
            observing=true;
        }else{
            int moving=0;
            for(int i=0;i<6;i++){
                if(b.stroking(i))moving|=1<<i;
                double y=b.bladeY(i);
                if(b.stroking(i)&&b.bladeZ(i)<0){
                    double travel=lastY[i]-y;
                    differential+=side(i)*travel;
                    total+=travel;
                }
                lastY[i]=y;
            }
            notebook.observe(moving,cruising,r.station-lastStation);
            if(++elapsed==12){
                double spin=b.yawRate(),along=b.vx*sin(b.yaw)+b.vy*cos(b.yaw);
                if(abs(differential)+abs(total)>.08&&abs(spin-rotation)<.65&&abs(along-speed)<1.8){
                    turn.learn(differential,rotation,spin);
                    drive.learn(total,speed,along);
                    if(abs(differential)>.06)observations++;
                }
                differential=total=0;
                elapsed=0;
            }
        }
        if(elapsed==0){
            rotation=b.yawRate();
            speed=b.vx*sin(b.yaw)+b.vy*cos(b.yaw);
        }
        lastStation=r.station;
        contacts=b.contacts;trees=r.treeContacts;rescues=r.rescues;previous=now;
    }

    void shiftClock(int offset){
        callAt+=offset;
        previous+=offset;
    }

    void release(){
        observing=cruising=false;
        notebook.reset();
        quiet();
    }

    private boolean cruising;
    private double lastStation;
    void snapshotPace(Snapshot s){
        notebook.snapshot(s);
        cruising=s.b(cruising);lastStation=s.d(lastStation);
    }

    // One addressed call at a time, followed by the recipient's own delay.
    void speak(Race r,int now){
        // The short saw-cut course stays in close-quarters control throughout.
        cruising=purpose==GO&&!narrow&&r.flood==null&&
                (r.fleet.mode!=Fleet.RIVER||r.fleet.launchAge(r.slot)>=Fleet.CAST_OFF_TICKS)&&
                !r.fleet.stops[r.slot].approaching()&&r.fleet.distance(r.slot)>19&&
                abs(angle)<.65;
        if(purpose==QUIET||now<callAt||r.done)return;
        Boat b=r.boat;
        int free=0,upcoming=0;
        for(int i=0;i<6;i++){
            if(notebook.expecting(i)||b.stroking(i)||b.push(i).active()){
                if(notebook.expecting(i)||b.bladeZ(i)<0)upcoming+=side(i)*expected[i];
                continue;
            }
            if(cruising&&notebook.hesitating(i))continue;
            if(purpose!=BRACE||!b.busy(i))free|=1<<i;
        }
        if(free==0)return;
        double uncertainty=1-confidence();
        boolean trial=exploring()||pick(1000)<(int)(290*uncertainty*uncertainty);
        if(cruising&&notebook.confused())trial=true;
        callAt=now+(cruising?notebook.interval():5+pick(5+(int)(6*uncertainty)));
        int first=pick(6),seat=-1,direction=0;
        double force=1,length=1.35;
        if(trial){
            // Try opposite directions and varying strengths even when the
            // aim is dead ahead. There is no initial table of turning angles.
            for(int n=0;n<6;n++)if((free&(1<<((first+n)%6)))!=0){seat=(first+n)%6;break;}
            direction=pick(2)==0?1:-1;
            force=1+.12*noise(); length=1.28+.58*noise();
        }else if(purpose==BRACE){
            for(int n=0;n<6;n++)if((free&(1<<((first+n)%6)))!=0){seat=(first+n)%6;break;}
            expected[seat]=0;r.plant(seat);return;
        }else{
            double carry=turn.persistence();
            double effect=turn.gain()*carry*1.55;
            double desired=purpose==GO?angle:0;
            double residual=desired-b.yawRate()*(narrow?.20:carry+.24)-.85*upcoming*effect
                    +.23*uncertainty*uncertainty*noise();
            int straight=(drive.gain()>0?1:-1)*(purpose==GO?1:-1);
            double best=Double.POSITIVE_INFINITY;
            for(int n=0;n<6;n++){
                int i=(first+n)%6;
                if((free&(1<<i))==0)continue;
                for(int d=-1;d<=1;d+=2){
                    double predicted=effect*d*side(i);
                    double cost=abs(residual-predicted);
                    if(d!=straight)cost+=abs(effect)*(narrow?1.1:1.7);
                    if(cost<best){best=cost;direction=d;seat=i;}
                }
            }
            if(direction!=straight&&abs(residual)<(narrow?.30:.65)){
                // Wait for the useful paddle. Do not spend an opposite stroke
                // on a tiny correction or keep the captain busy with silence.
                callAt=now+2;
                return;
            }
            if(purpose==GO){
                force=pace;
                length=reach;
                double miss=abs(residual)/max(.005,abs(effect));
                if(miss>3){force=max(force,1.08);length=1.4;}
                else if(miss<1&&narrow)length=.74+.56*miss;
            }
            force+=.06*uncertainty*noise();
            if(cruising){force=notebook.force(force);length=notebook.reach(seat,length);}
            else if(purpose==GO&&r.flood==null){
                // Close manoeuvres have priority but still vary between calls.
                double error=1-notebook.rhythmSkill()*.01;
                force+=.06*error*noise();length+=.27*error*noise();
                callAt+=(int)(error*pick(6));
            }
            length+=.22*uncertainty*noise();
        }
        notebook.called(seat,cruising);
        expected[seat]=direction;
        if(cruising&&!trial&&direction>0&&r.fleet.withEffort){
            double share=r.fleet.orders[r.slot].courseShare(seat);
            force+=.15*share;
            length+=.45*share;
        }
        r.voiceCommand(seat,direction<0,min(1.35,force),length);
    }

    void snapshot(Snapshot s){
        turn.snapshot(s);drive.snapshot(s);s.doubles(lastY);s.ints(expected);
        random=s.i(random);observations=s.i(observations);elapsed=s.i(elapsed);
        previous=s.i(previous);callAt=s.i(callAt);contacts=s.i(contacts);rescues=s.i(rescues);trees=s.i(trees);
        differential=s.d(differential);total=s.d(total);rotation=s.d(rotation);speed=s.d(speed);
        observing=s.b(observing);purpose=s.i(purpose);angle=s.d(angle);pace=s.d(pace);reach=s.d(reach);narrow=s.b(narrow);
        if(random==0||observations<0||elapsed<0||elapsed>=12||purpose<QUIET||purpose>BRACE)
            throw Snapshot.invalid();
    }
}
