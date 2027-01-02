package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import static java.lang.Math.*;

/** One person's supplies, discomfort and voluntary pauses. Times are in fixed ticks
 * unless explicitly in meal-clock minutes. State follows the person across seats. */
final class CrewLife {
    static final int IDLE=0,EAT=1,DRINK=2,CHANGE=3,PACK=4,OVERBOARD=5;
    static final int SNACK_SECONDS=32, SHELL_SECONDS=26, OUTFIT_SECONDS=72;
    private static final int DRY_TIME=600*60, SWIM_TIME=15*60;
    // A minute of direct sunshine warms a dry jacket. A clothing request
    // still needs a different outfit (e.g. swimwear in hot weather).
    private static final double SUN_LIMIT=.20;
    static final int WATER_ENTRY=23, RETURN_TIME=8*60;
    private static final int NEVER=Integer.MAX_VALUE;
    private static final double EPS=1e-10;
    private final CrewProfile profile;
    private final int weatherDelay,wetDelay;
    private int clock,action,remaining,rest,bonuses;
    private int weatherTicks,wetTicks,swimTicks;
    private int eatAt=NEVER,drinkAt=NEVER,wetAt=NEVER,weatherAt=NEVER;
    private double mood=.7,hunger,big,thirst,satiety,temperature;
    private int snacks=3,daysLeft=2;
    private boolean hadLunch;
    // Each ordinary set retains its own drying progress. A negative index denotes swimwear.
    private final int[] damp=new int[2];
    private int worn;
    private boolean raincoat,hot,rain;

    CrewLife(int personId){
        profile=CrewProfile.of(personId);
        weatherDelay=CrewProfile.durationTicks(30,profile.kWeather);
        wetDelay=CrewProfile.durationTicks(12,profile.kWet);
    }

    private static double clamp(double f){return max(0,min(1,f));}
    boolean busy(){return action!=IDLE;}
    int action(){return action;}
    int remaining(){return remaining;}

    // The server already sends the profile, outfit, weather and remaining
    // ticks. A late join or a paused tab needs no extra animation clock.
    static int durationTicks(int personId,int kind,boolean fullChange){
        return durationTicks(CrewProfile.of(personId),kind,fullChange);
    }
    private static int durationTicks(CrewProfile p,int kind,boolean fullChange){
        switch(kind){
            case CHANGE:return CrewProfile.durationTicks(fullChange?OUTFIT_SECONDS:SHELL_SECONDS,p.kChange);
            case EAT:return CrewProfile.durationTicks(SNACK_SECONDS,p.kEat);
            case DRINK:return CrewProfile.durationTicks(3,p.kDrink);
            case PACK:return CrewProfile.durationTicks(5,p.kTask);
            case OVERBOARD:return RETURN_TIME;
            default:return 0;
        }
    }
    boolean fullChange(){return swimming()||hot||wet();}
    double progress(){
        int total=durationTicks(profile,action,fullChange());
        return total==0?0:clamp((total-remaining)/(double)total);
    }
    boolean nextSwim(){return canChange()?hot:swimming();}
    boolean nextRain(){return canChange()?rain:raincoat();}
    boolean outfitOn(){return action==CHANGE&&TaskPose.dressed(progress(),fullChange());}
    double mood(){return mood;}
    double hunger(){return hunger;}
    double mealHunger(){return big;}
    double thirst(){return thirst;}
    double satiety(){return satiety;}
    double temperature(){return temperature;}
    boolean waitingForWeatherChange(){return weatherAt!=NEVER&&request()==CHANGE&&!busy();}
    int snacks(){return snacks;}
    boolean bigHunger(){return big*profile.kHungry>=.7-EPS;}
    boolean hungry(){return hunger*profile.kHungry>=.7-EPS;}
    boolean swimming(){return worn<0;}
    boolean raincoat(){return raincoat;}
    // The fall commits the set to getting wet. Keep the fabric's previous
    // state in the snapshot until impact, including on a second fall.
    boolean clothesWet(){return worn<0?swimTicks>0:damp[worn]>0;}
    boolean wet(){return action==OVERBOARD||clothesWet();}
    double wetness(){return worn<0&&action!=OVERBOARD?swimTicks/(double)SWIM_TIME:wet()?1:0;}

    int drySets(){
        int total=0;
        for(int i=0;i<2;i++)if(i!=worn&&damp[i]==0)total++;
        return total;
    }
    boolean needsDrying(){return !hot&&drySets()==0&&(worn<0||wet());}

    /** Complete a shared shore drying stop. The wet set in use must still be changed. */
    void dry(){
        if(damp[0]>0&&damp[1]>0)damp[worn==0?1:0]=0;
    }

    /** Caller has charged the common pot and supplied CrewEffort.lunch() once. */
    void lunch(){
        if(hadLunch)return;
        hadLunch=true;
        hunger=big=satiety=0;
        eatAt=NEVER;
        if(action==EAT)interrupt();
        mood=clamp(mood+.12);
    }

    void newDay(){
        if(daysLeft>0){
            daysLeft--;
            snacks+=3;
        }
        bonuses=rest=0;
        hadLunch=false;
        hunger=big=thirst=satiety=0;
        eatAt=drinkAt=NEVER;
        if(action==EAT||action==DRINK)interrupt();
    }

    void sleep(){
        interrupt();
        action=IDLE;
        remaining=weatherTicks=wetTicks=swimTicks=0;
        damp[0]=damp[1]=0;
        temperature=0;
        wetAt=weatherAt=NEVER;
        mood=clamp(mood+.18);
    }
    void pack(){
        if(action==OVERBOARD||action==PACK)return;
        interrupt();
        start(PACK);
    }

    // Game calibration in m/s²: losing 1.2 m/s in one 1/120 s step
    // reproduces the old threshold for an abrupt full stop.
    private static final double IMPACT_LIMIT=144, IMPACT_RAMP=192;
    static double impactThreshold(boolean exhausted){return exhausted?IMPACT_LIMIT/2:IMPACT_LIMIT;}

    /** Caller supplies one roll per new impact, only for people without an active stroke. */
    void hit(double acceleration,double roll,boolean exhausted){
        double excess=acceleration-impactThreshold(exhausted);
        if(action!=OVERBOARD&&roll>=0&&roll+1e-12<.60*min(1,excess/IMPACT_RAMP))overboard();
    }

    void struckByBranch(){
        interrupt();
        rest=0;
        mood=clamp(mood-.05);
    }

    void overboard(){
        if(action==OVERBOARD)return;
        interrupt();
        if(worn>=0)mood=clamp(mood-.15);
        wetAt=NEVER;
        rest=wetTicks=0;
        action=OVERBOARD;
        remaining=RETURN_TIME;
    }

    void interrupt(){
        if(action==OVERBOARD)return;
        // Resolve the outfit that is already on the paddler, even if the
        // jacket is still being packed. Replacing a wet day set with a dry
        // spare remains payable only on completion, as before.
        if(outfitOn()&&(swimming()||hot||!wet()))change();
        cancelAction();
    }
    private void cancelAction(){
        action=IDLE;
        remaining=0;
    }

    private boolean wrongOutfit(){return hot?worn>=0:worn<0||raincoat!=rain;}
    private boolean canChange(){
        if(hot)return worn>=0;
        if(worn>=0&&!wet())return raincoat!=rain;
        return drySets()>0;
    }

    private void change(){
        if(!canChange())return;
        if(hot)worn=-1;
        else if(worn<0||wet())worn=damp[0]==0?0:1;
        raincoat=rain;
        wetTicks=weatherTicks=swimTicks=0;
        wetAt=weatherAt=NEVER;
    }

    private void clothes(Weather weather,boolean heat){
        boolean wasFull=action==CHANGE&&fullChange();
        boolean nextHot=weather==Weather.SUN&&heat,nextRain=weather==Weather.RAIN;
        // Finish a visible switch to/from swimwear using the old target.
        if((hot!=nextHot||rain!=nextRain)&&(hot||swimming())&&outfitOn())interrupt();
        hot=nextHot;
        rain=nextRain;
        int rate=rain?0:weather==Weather.SUN?2:1;
        for(int i=0;i<2;i++)if(i!=worn)damp[i]=max(0,damp[i]-rate);
        if(action==OVERBOARD)return;
        if(swimTicks>0)swimTicks--;
        // Requeue a different job if the weather changes mid-task. Never
        // finish a full change on the shorter raincoat timer or spend a
        // dry set after the need has disappeared.
        if(action==CHANGE&&(!canChange()||wasFull!=fullChange()))cancelAction();
        if(wrongOutfit()){
            temperature=min(1,temperature+1./(300*60));
            if(++weatherTicks>=weatherDelay&&weatherAt==NEVER)weatherAt=clock;
        }else{
            double target=weather==Weather.SUN&&worn>=0&&!wet()?SUN_LIMIT*profile.kWeather:0;
            temperature=temperature<target?min(target,temperature+profile.kWeather/(300*60)):
                    max(target,temperature-1./(120*60));
            weatherTicks=0;
            weatherAt=NEVER;
        }
        if(worn>=0&&wet()){
            if(++wetTicks>=wetDelay&&wetAt==NEVER)wetAt=clock;
        }else{
            wetTicks=0;
            wetAt=NEVER;
        }
    }

    private void appetite(double minutes){
        if(!hadLunch)big=min(1,big+minutes*profile.kH/60);
        thirst=min(1,thirst+minutes/20);
        hunger=min(1,hunger+minutes*profile.kH/40);
        if(satiety>0){
            double d=min(satiety,.60*profile.kSat/3600);
            hunger=max(0,hunger-d);
            satiety-=d;
            if(satiety<EPS)satiety=0;
        }
        if(hungry()&&satiety==0&&eatAt==NEVER)eatAt=clock;
        if(thirst>=.75-EPS&&drinkAt==NEVER)drinkAt=clock;
    }

    private int oldest(){
        int t=min(drinkAt,snacks>0?eatAt:NEVER);
        return canChange()?min(t,min(wetAt,weatherAt)):t;
    }

    // Equal timestamps break in favour of wet clothing, drinking, food, then weather.
    private int priority(int t){
        if(t==wetAt&&canChange())return 0;
        if(t==drinkAt)return 1;
        if(t==eatAt&&snacks>0)return 2;
        return 3;
    }

    int request(){
        int t=oldest();
        if(t==NEVER)return IDLE;
        int p=priority(t);
        return p==1?DRINK:p==2?EAT:CHANGE;
    }

    /** Select before updating any of the six clocks. The two sides are independent.
     * Seats map to person IDs. nextRow is the row after the last completed pause. */
    static int next(CrewLife[] lives,int[] seats,int side,int nextRow){
        int best=-1,time=NEVER,rank=4;
        for(int i=0;i<3;i++){
            int seat=2*((nextRow+i)%3)+side;
            CrewLife life=lives[seats[seat]];
            if(life.busy())return -1;
            int when=life.oldest();
            if(when==NEVER||when>time)continue;
            int urgency=life.priority(when);
            if(when==time&&urgency>=rank)continue;
            time=when;
            rank=urgency;
            best=seat;
        }
        return best;
    }

    private void start(int kind){
        action=kind;
        remaining=durationTicks(profile,kind,fullChange());
    }

    private double finish(CrewEffort effort){
        int done=action;
        action=IDLE;
        switch(done){
            case CHANGE:change();break;
            case EAT:
                snacks--;
                satiety=min(1,satiety+.6);
                eatAt=NEVER;
                effort.snack();
                return .04;
            case DRINK:
                thirst=0;
                drinkAt=NEVER;
                return .02;
        }
        return 0;
    }

    /** A new action occupies the following N ticks. Supplies are charged only on completion. */
    void tick(CrewEffort effort,Weather weather,boolean hot,double minutesPerTick,
              boolean canStart,boolean enjoying){
        clock++;
        appetite(minutesPerTick);
        hot=hot||weather==Weather.HOT;
        weather=weather.sky();
        clothes(weather,hot);
        double rate=weather==Weather.SUN?.02:rain?-.03:0;
        if(hungry()||bigHunger())rate-=.02;
        if(effort.fatigue()>=.8)rate-=.02;
        double change=rate/3600;
        if(!enjoying||action==OVERBOARD)rest=0;
        else if(bonuses<3&&++rest==20*60){
            bonuses++;
            rest=0;
            change+=.04;
        }
        if(busy()){
            remaining--;
            if(action==OVERBOARD&&remaining==RETURN_TIME-WATER_ENTRY){
                if(worn<0)swimTicks=SWIM_TIME;
                else damp[worn]=DRY_TIME;
            }
            if(remaining==0)change+=finish(effort);
        }else if(canStart)start(request());
        mood=clamp(mood+change);
    }

    void snapshot(Snapshot s){
        clock=s.i(clock); action=s.i(action); remaining=s.i(remaining); rest=s.i(rest);
        bonuses=s.i(bonuses); weatherTicks=s.i(weatherTicks); wetTicks=s.i(wetTicks);
        swimTicks=s.i(swimTicks); eatAt=s.i(eatAt); drinkAt=s.i(drinkAt); wetAt=s.i(wetAt);
        weatherAt=s.i(weatherAt); snacks=s.i(snacks); daysLeft=s.i(daysLeft); worn=s.i(worn);
        mood=s.d(mood); hunger=s.d(hunger); big=s.d(big); thirst=s.d(thirst); satiety=s.d(satiety);
        temperature=s.d(temperature);
        hadLunch=s.b(hadLunch); raincoat=s.b(raincoat); hot=s.b(hot); rain=s.b(rain);
        s.ints(damp);
    }
}
