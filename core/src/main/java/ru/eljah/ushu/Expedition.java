package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** A short three-day campaign. Learning belongs to a person, a pending blade to a seat.
 * All clocks use simulation seconds, all learning distances use new chainage only. */
final class Expedition {
    static final int LEG=200;
    private static final int N=Crew.TEAM.length;
    private static final int LAYSAN=0,BULAT=1,ANYA=2,EGOR=3,ILDAR=4,ZILA=5,GLEB=6,AIDA=7,GULNAZ=8;

    // Potential at 50, 200, 400, 600 practice metres. Everyone starts at zero.
    private static final int[][] INITIATIVE={
        {24,54,74,84},{51,73,86,92},{ 8,36,59,73},
        {11,38,67,80},{18,46,59,65},{25,61,83,97},
        { 5,24,56,79},{27,63,85,94},{ 8,32,68,91}
    };
    private static final int[][] PRECISION={
        {32,78,93,98},{22,57,72,80},{27,67,84,93},
        {38,86,96,99},{42,88,94,96},{28,62,77,86},
        {16,51,82,95},{15,49,61,71},{12,48,82,99}
    };
    private static final String[][] STORY={
        {"Задаёт ритм соседу","Ведёт пару в такт","Охрипла, сбивается с ритма"},
        {"Быстро читает повороты","После водки не гребёт","Приходит в себя с 425 м"},
        {"Учится за камерой","Отравилась, мало сил","Снова берётся за весло"},
        {"Запоминает движения","Безошибочно держит темп","Мозоль, лучше сменить борт"},
        {"Рвётся вперёд","Начинает выдыхаться","Нужна смена или отдых"},
        {"Учит команду читать воду","Берёт курс на себя","Оспаривает команды"},
        {"Привыкает к веслу","Набирает силу","Тянет за двоих"},
        {"Чувствует прижим","Увлекается манёврами","Егор помогает слушать"},
        {"Экономит силы","Поддержит Аню в паре","Берегла силы на последний переход"}
    };
    private static final String[][] STATUS={
        {"Задаёт ритм","Держит темп","Охрипла"},
        {"Читает воду","Выпил, лежит","В себя пришёл"},
        {"Увлечена","Отравилась","Окрепла"},
        {"Вникает","Точен","Мозоль"},
        {"Рывок","Запыхался","Выдохся"},
        {"Наблюдает","Рулит сама","Спорит"},
        {"Осваивается","Окреп","Накачался"},
        {"Ищет струю","Увлеклась","Рискует"},
        {"Бережёт силы","Внимательна","Второе дыхание"}
    };
    static String forecast(int id,int day){return STORY[id][day-1];}

    boolean active,camp;
    int day=1;
    private double highWater,nextDecision;
    private final double[] metres=new double[N],last=new double[N],completed=new double[N],
        accuracyCredit=new double[N],decisionCredit=new double[N];
    private final int[] shifts=new int[N],orders=new int[N],partner=new int[N],previousSeat=new int[N],at=new int[N];
    private final int[] roster=new int[6];
    private final Order[] queue=new Order[6];

    private static final class Order {
        final double[] out=new double[StrokeGesture.SIZE],along=new double[StrokeGesture.SIZE];
        boolean waiting,independent,executing;
        double sent,due,duration,intensity,executingSent;
        int size,brace; // 0 ordinary stroke, otherwise Race.PLANT, RUDDER or LIFT
        void clear(){waiting=independent=executing=false;brace=0;}
    }

    Expedition(){
        for(int i=0;i<queue.length;i++)queue[i]=new Order();
        reset();
    }

    void reset(){
        active=camp=false;
        day=1;
        highWater=nextDecision=0;
        for(int id=0;id<N;id++){
            metres[id]=decisionCredit[id]=accuracyCredit[id]=0;
            orders[id]=shifts[id]=0;
            partner[id]=previousSeat[id]=at[id]=-1;
            last[id]=completed[id]=-1;
        }
        clearOrders();
    }
    /** Take a copy at a landing. No strokes, reservations or transient input cross the shore. */
    void inherit(Expedition campState){
        if(!campState.camp)throw new IllegalStateException("Not at a landing");
        reset();
        active=camp=true;
        day=campState.day;
        highWater=campState.highWater;
        nextDecision=campState.nextDecision;
        for(int i=0;i<N;i++){
            metres[i]=campState.metres[i];
            shifts[i]=campState.shifts[i];
            orders[i]=campState.orders[i];
            previousSeat[i]=campState.previousSeat[i];
            accuracyCredit[i]=campState.accuracyCredit[i];
            last[i]=campState.last[i];
            completed[i]=campState.completed[i];
        }
    }
    void clearOrders(){
        for(Order o:queue)o.clear();
        for(int i=0;i<N;i++)decisionCredit[i]=0;
    }
    // Handing over the helm cancels only orders that have not started.
    // A stroke in progress must finish and earn its usual response credit.
    void cancelPending(){
        for(Order o:queue){o.waiting=false;o.brace=0;}
    }
    double progress(){return highWater;}
    boolean absent(int seat){return out(roster[seat]);}
    boolean pending(int seat){return queue[seat].waiting;}
    boolean independent(int seat){return queue[seat].independent;}
    double lastDelay(int id){return last[id];}
    double completedDelay(int id){return completed[id];}
    boolean out(int id){return active&&id==BULAT&&day>=2&&highWater<425;}
    boolean exhausted(int id){return day==3&&id==ILDAR&&previousSeat[id]>=0;}

    String condition(int id){
        if(day==3){
            if(out(id))return "Отсыпается";
            if(id==ILDAR&&previousSeat[id]<0)return "Отдохнул";
            if(id==EGOR&&sparedHand())return "Сменил хват";
        }
        if(id==GLEB&&metres[id]<100)return STATUS[id][0];
        if(id==BULAT&&highWater>=500)return "Трезвый";
        return STATUS[id][day-1];
    }

    private boolean sparedHand(){
        return previousSeat[EGOR]<0||at[EGOR]>=0&&(previousSeat[EGOR]&1)!=(at[EGOR]&1);
    }

    private static double learned(int[] profile,double m){
        if(m<50)return .01*profile[0]*m/50;
        int k=min(2,(int)(m/200));
        double start=k==0?50:200*k;
        return .01*(profile[k]+(profile[k+1]-profile[k])*(m-start)/(200*(k+1)-start));
    }
    double experience(int id){
        if(out(id))return 0;
        double e=learned(INITIATIVE[id],metres[id]);
        if(day==2&&id==ANYA)e*=partner[id]==GULNAZ?.58:.30;
        if(day==3){
            if(id==BULAT)e*=.30+.50*(highWater-425)/175;
            if(id==LAYSAN)e*=.79;
            if(id==ANYA)e*=.85;
        }
        if(id==ILDAR&&day>1)e*=day==2?.73:previousSeat[id]<0?.84:.38;
        return e;
    }

    double response(int id){
        if(out(id))return 0;
        // Watching from the boat teaches part of a stroke. To reproduce the
        // full gesture the paddler must also have finished actual orders.
        double r=learned(PRECISION[id],min(metres[id],.40*metres[id]+4*orders[id]));
        if(day==2){
            if(id==ANYA)r*=partner[id]==GULNAZ?.55:.25;
            if(id==ILDAR)r*=.65;
            if(id==ZILA)r*=.80;
        }
        if(day==3){
            if(id==LAYSAN)r*=.48;
            if(id==BULAT)r*=.22+.42*(highWater-425)/175;
            if(id==ANYA)r*=.82;
            if(id==EGOR)r*=sparedHand()?.88:.49;
            if(id==ILDAR)r*=previousSeat[id]<0?.82:.23;
            if(id==ZILA)r*=.39;
        }
        if(id==AIDA&&day>1)r*=partner[id]==EGOR?1:day==2?.65:.36;
        if(id==GLEB&&partner[id]==ILDAR||id==ILDAR&&partner[id]==GLEB)r*=.78;
        return r;
    }

    double delay(int id){
        if(out(id))return -1;
        double t=.12+.48*(1-response(id));
        // Carry-over applies only for consecutive shifts. Gulnaz paces herself,
        // Gleb adapts to the load, and a whole day off clears the extra latency.
        if(shifts[id]>0&&at[id]>=0&&id!=GULNAZ){
            double fatigue=day==2?.20:shifts[id]==2?.52:.26;
            t+=fatigue*(id==GLEB?.5:1);
        }
        if(day<3&&partner[id]==LAYSAN)t*=.82;
        if(day==2&&id==ANYA)t+=.38;
        if(day==3&&id==BULAT)t+=.31;
        if(exhausted(id))t+=.42;
        return t;
    }

    private double effort(int id){
        if(id==GLEB)return 1+.20*min(1,metres[id]/400);
        if(day==2&&id==ANYA)return partner[id]==GULNAZ?.58:.38;
        if(day==3){
            if(id==EGOR&&!sparedHand())return .62;
            if(exhausted(id))return .49;
            if(id==BULAT)return .61;
        }
        return 1;
    }

    private void assign(Crew crew){
        for(int i=0;i<N;i++)partner[i]=at[i]=-1;
        for(int seat=0;seat<6;seat++){
            int id=crew.seats[seat];
            if(id<0||id>=N||at[id]!=-1)throw new IllegalArgumentException("Invalid crew");
            at[id]=seat;
            partner[id]=crew.seats[seat^1];
        }
    }
    void preview(Crew crew){if(!active||camp)assign(crew);}

    void launch(Crew crew,Boat boat){
        assign(crew);
        for(int seat=0;seat<6;seat++){
            int id=roster[seat]=crew.seats[seat];
            Crew.Friend f=Crew.TEAM[id];
            boat.setCrew(seat,f.kg,.01*f.power*effort(id),.01*f.skill);
        }
        boat.restPaddles();
        clearOrders();
        active=true;
        camp=false;
    }

    void brace(Race race,int seat,int mode){
        int id=roster[seat];
        if(camp||out(id))return;
        Order o=queue[seat];
        if(o.waiting&&o.brace==mode){
            // Tapping the same control again cancels a pending change.
            o.waiting=false;o.brace=0;
            return;
        }
        o.brace=mode;
        o.sent=race.time;
        o.due=o.sent+delay(id);
        o.waiting=true;
        if(race.log!=null)race.log.brace(seat,o.brace,o.sent,Double.NaN,race.station);
    }

    // A single slot per seat retains a custom path even after the pointer is reused.
    // Held keys cannot keep postponing the first order or replay an entire backlog.
    void order(Race race,int seat,boolean back,double[] xs,double[] ys,int count,double duration,double intensity){
        int id=roster[seat];
        Order o=queue[seat];
        if(camp||out(id)||o.waiting&&o.brace==0)return;
        if((race.boat.stroking(seat)||race.boat.push(seat).active())&&!o.independent&&count==0)return;
        o.brace=0;
        if(count==0){
            count=4;
            o.out[0]=.58;o.out[1]=.69;o.out[2]=.70;o.out[3]=.63;
            o.along[0]=back?-.85:.82;o.along[1]=back?-.39:.48;
            o.along[2]=back?.48:-.39;o.along[3]=back?.82:-.85;
            duration=.61;
        }else{
            System.arraycopy(xs,0,o.out,0,count);
            System.arraycopy(ys,0,o.along,0,count);
        }
        // Deterministic error diffusion. R=0 still permits a short imitation.
        // Successful exact reproductions preserve duration AND every control point.
        accuracyCredit[id]+=response(id);
        if(accuracyCredit[id]>=1)accuracyCredit[id]-=1;
        else{
            double scale=.68+.27*response(id);
            for(int i=0;i<count;i++){
                o.out[i]=.58+(o.out[i]-.58)*scale;
                o.along[i]*=scale;
            }
        }
        o.size=count;
        o.duration=duration;
        o.intensity=intensity;
        o.sent=race.time;
        o.due=o.sent+delay(id);
        o.waiting=true;
        if(race.log!=null)race.log.sent(seat,o.along[0]<o.along[count-1],o.sent,race.station);
    }

    // Correct the heading toward the visible gap, or channel centre if too far
    // away. Near a bank, aim inboard first. One free paddle intervenes per check.
    private void decide(Race race){
        if(race.done)return;
        Boat b=race.boat;
        Flow f=race.river;
        double s=race.station,d=f.offset(b.x,b.y,s);
        double clearance=min(f.right(s)-d,d-f.left(s));
        double goal=s+8,x=race.aim(8);
        if(clearance<2.6){
            goal=s+5;
            x=f.center(goal);
        }
        double desired=atan2(f.east(x,goal)-b.x,f.north(x,goal)-b.y);
        double delta=atan2(sin(desired-b.yaw),cos(desired-b.yaw));
        if(abs(delta)<(clearance<2.6?.14:.24))return;
        int side=delta>0?0:1;
        int best=-1;
        double highest=0;
        for(int i=0;i<6;i++){
            int id=roster[i];
            if(b.busy(i)||pending(i)||out(id)||((i&1)!=side&&abs(delta)<1.15))continue;
            // At most one intervention can be owed, even in a prolonged bend.
            decisionCredit[id]=min(1,decisionCredit[id])+experience(id);
            if(decisionCredit[id]>=1&&decisionCredit[id]>highest){
                best=i; highest=decisionCredit[id];
            }
        }
        if(best>=0&&b.stroke(best,(best&1)!=side)){
            decisionCredit[roster[best]]-=1;
            queue[best].independent=true;
        }
    }

    void beforeStep(Race race){
        Boat b=race.boat;
        for(int i=0;i<6;i++){
            Order o=queue[i];
            if(!o.waiting||race.time+1e-9<o.due)continue;
            if(b.push(i).active())continue;
            if(o.brace!=0){
                if(!out(roster[i])){
                    race.applyBrace(i,o.brace,o.sent);
                    last[roster[i]]=race.time-o.sent;
                }
                o.clear();
                continue;
            }
            if(b.stroking(i))continue;
            o.waiting=false;
            if(!out(roster[i])&&b.stroke(i,o.out,o.along,o.size,o.duration,o.intensity)){
                o.independent=false;
                o.executing=true;
                o.executingSent=o.sent;
                last[roster[i]]=race.time-o.sent;
                if(race.log!=null)race.log.stroke(i,o.along[0]<o.along[o.size-1],o.sent,race.time,race.station);
            }
        }
        if(race.time>=nextDecision){
            nextDecision=race.time+.65;
            decide(race);
        }
    }

    void afterStep(Race race){
        double advance=min(3*LEG,max(highWater,race.practiceStation()))-highWater;
        highWater+=advance;
        for(int i=0;i<6;i++){
            int id=roster[i];
            if(!out(id))metres[id]=min(3*LEG,metres[id]+advance);
            if(race.boat.busy(i))continue;
            Order o=queue[i];
            if(o.executing){
                completed[id]=race.time-o.executingSent;
                orders[id]++;
            }
            o.independent=o.executing=false;
        }
        if(day<3&&highWater>=day*LEG){
            for(int id=0;id<N;id++)shifts[id]=at[id]<0||out(id)?0:shifts[id]+1;
            System.arraycopy(at,0,previousSeat,0,N);
            day++;
            camp=true;
            clearOrders();
            race.boat.restPaddles();
        }
    }
}
