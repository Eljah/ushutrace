package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** Decision weights only. No bonuses to the crew, hull or sight distance. */
enum CaptainStyle {
    CAUTIOUS(6,1.6,1.14,1.35),
    AGGRESSIVE(3,.85,1.26,.85),
    ANALYTICAL(5,1.15,1.21,1.0),
    DARING(4,.55,1.30,.70);

    final int horizon;
    final double riskCost,sprint,repairWeight;
    CaptainStyle(int seconds,double riskCost,double sprint,double repairWeight){
        horizon=seconds;this.riskCost=riskCost;this.sprint=sprint;this.repairWeight=repairWeight;
    }
    static CaptainStyle forRace(Race r){
        return r.fleet!=null&&r.fleet.equalCrews?ANALYTICAL:forHelm(r.slot);
    }
    static CaptainStyle forHelm(int id){
        switch(id%4){
            case 0:return ANALYTICAL;
            case 1:return AGGRESSIVE;
            case 2:return CAUTIOUS;
            default:return DARING;
        }
    }

    // Estimate lost progress from visible divergence, in five-centimetre
    // bands. No access to damage energy or the actual repair timer.
    boolean repair(double beam,double remaining,boolean bottleneck){
        double wider=beam-Boat.BEAM;
        if(wider<.05)return false;
        if(bottleneck&&wider>.11)return true;
        int bands=(int)floor(wider/.05);
        double lostSeconds=remaining/1.5*min(.28,.018*bands)*repairWeight;
        return lostSeconds>65+20*bands;
    }
}
