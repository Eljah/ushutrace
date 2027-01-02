package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import static java.lang.Math.*;

/** One person's work and order practice in one crew. See docs/crew-effort.md. */
final class CrewEffort {
    private static final double CP=105, CAPACITY=2200, FAST=.5067;
    private static final double FAST_SECONDS=21.5, SLOW_SECONDS=388;
    private static final double FAST_REST=exp(-1/FAST_SECONDS),SLOW_REST=exp(-1/SLOW_SECONDS);
    private static final double LOAD_REST=exp(-1./7200);
    private static final double ABSORPTION=-expm1(-1./1200);
    // Splitting a debt of .70 can leave .3000000000000001 after subtraction.
    private static final double LIMIT=.30, EPS=1e-12;
    private final CrewProfile profile;
    private final double initialLag;
    private int ticks,orders;
    private double work,fast,slow,load,fuelDeficit,food;
    private boolean limited,exhausted;

    CrewEffort(int personId){
        profile=CrewProfile.of(personId);
        // One technique point shifts the initial response by one percentage
        // point. The previous 0.80 response is the reference at technique 112.
        initialLag=clamp((132-Crew.TEAM[personId].skill)/100.);
    }

    private static double clamp(double x){return max(0,min(1,x));}

    // State at the most recent whole second. Reserve is the fraction of W' remaining.
    private static double criticalPower(double deficit){return CP*(1-.09*deficit);}
    private static double capacity(double strain){return CAPACITY*(1-.23*strain);}
    private static double fatigue(double reserve,double strain,double deficit){
        return clamp(1-reserve*(capacity(strain)/CAPACITY)*(criticalPower(deficit)/CP));
    }
    private double absorbed(){return min(1./60,food*ABSORPTION);}
    double criticalPower(){return criticalPower(fuelDeficit);}
    double capacity(){return capacity(load);}
    double reserve(){return clamp(1-fast-slow);}
    double fatigue(){return fatigue(reserve(),load,fuelDeficit);}
    boolean limited(){return limited;}
    boolean exhausted(){return exhausted;}

    private static boolean needsRest(double reserve,double fatigue){
        return reserve<.25-EPS||fatigue>.80+EPS;
    }

    // During enforced rest the work budget is zero. Preview just the next
    // second boundary so the hands are back on station before the first
    // possible new stroke. No extra clock or state in the network snapshot.
    double restFraction(){
        if(!exhausted)return 0;
        double next=clamp(1-fast*FAST_REST-slow*SLOW_REST);
        double fatigue=fatigue(next,load*LOAD_REST,clamp(fuelDeficit-absorbed()/120));
        return needsRest(next,fatigue)?1:1-ticks/60.;
    }

    /** Joules left in the current one-second window, including its single CP allowance. */
    double availableWork(){
        return exhausted?0:max(0,criticalPower()+reserve()*capacity()-work);
    }

    double workToLimit(){
        return limited?0:max(0,criticalPower()+(reserve()-LIMIT)*capacity()-work);
    }

    /** Record actual positive work from both substeps. The blade enforces the budget. */
    void tick(double workJ){
        if(!(workJ>=0)||!Double.isFinite(workJ))throw new IllegalArgumentException("Invalid work");
        work+=workJ;
        if(++ticks<60)return;
        double power=work,threshold=criticalPower(),ratio=power/CP;
        ticks=0;
        work=0;
        if(power>threshold){
            double spend=min(reserve(),(power-threshold)/capacity());
            fast+=FAST*spend;
            slow+=(1-FAST)*spend;
        }else{
            double rest=1-power/threshold;
            fast*=exp(-rest/FAST_SECONDS);
            slow*=exp(-rest/SLOW_SECONDS);
        }
        load=clamp(load*exp(-max(0,1-2*ratio)/7200)+ratio/7200);
        double used=absorbed();
        food-=used;
        fuelDeficit=clamp(fuelDeficit+ratio/7200-used/120);

        double s=reserve(),f=fatigue();
        limited=limited?s<.60-EPS:s<=LIMIT+EPS;
        exhausted=exhausted?needsRest(s,f):s<=.05+EPS||f>=.95-EPS;
    }

    // Only completed meals supply fuel. Absorption happens over subsequent seconds.
    void sleep(){
        // Eight hours without work, dinner and breakfast at the overnight site.
        fast=slow=work=fuelDeficit=food=0;
        ticks=0;
        load*=exp(-8*3600./7200);
        limited=exhausted=false;
    }
    void snack(){food+=15;}
    void lunch(){food+=60;}

    // Executed orders improve response independently of self-directed experience.
    void completedOrder(){orders++;}
    int completedOrders(){return orders;}
    // Rehearsing the cue removes half the initial lag. Even after a long
    // stage each person keeps their own tempo. No random draws per frame.
    double response(){return 1-initialLag*(.5+.5*exp(-orders/400.));}
    int delayTicks(){return delayTicks(.70);}
    int delayTicks(double mood){
        double f=fatigue();
        double penalty=.040*f*f+.10*clamp((.70-mood)/.70);
        return (int)ceil(60*(.12+.48*(1-response())+profile.kDrop*penalty));
    }

    void snapshot(Snapshot s){
        ticks=s.i(ticks); orders=s.i(orders);
        work=s.d(work); fast=s.d(fast); slow=s.d(slow); load=s.d(load); fuelDeficit=s.d(fuelDeficit);
        food=s.d(food);
        limited=s.b(limited); exhausted=s.b(exhausted);
    }
}
