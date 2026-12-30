package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.ShoreGrip;

import static java.lang.Math.*;

/** Query the same metre seeds and exclusion tests as MayBanks. The search
 * runs only on a tap, independently of the camera, draw distance or FPS. */
final class BankBranches implements ShoreGrip.Branches {
    private final Flow river;
    private WaterFootprint mask;
    private int from;

    BankBranches(Flow river){this.river=river;}
    @Override public void nearby(Boat b,ShoreGrip grip,double station){
        int centre=(int)floor(station);
        boolean journey=river instanceof GeoRiver&&((GeoRiver)river).isJourney();
        int start=journey?centre-380:-36;
        if(mask==null){
            from=start;
            mask=new WaterFootprint(river,from,journey?from+760:660);
        }else if(abs(from-start)>24){
            mask.survey(river,start,start-from);
            from=start;
        }
        for(int side=-1;side<=1;side+=2){
            BankProfile a=new BankProfile(river,centre-2,side);
            for(int i=centre-2;i<=centre+2;i++){
                BankProfile next=new BankProfile(river,i+1,side);
                BankPlanting patch=new BankPlanting(mask,a,next);
                for(BankPlanting.Site tree:patch.sites)offer(b,grip,a,tree);
                if(patch.island!=null)for(BankPlanting.Site tree:patch.island)offer(b,grip,a,tree);
                a=next;
            }
        }
    }
    private void offer(Boat b,ShoreGrip grip,BankProfile bank,BankPlanting.Site plant){
        if(plant.kind!=BankPlanting.WILLOW&&plant.kind!=BankPlanting.STEMS&&plant.kind!=BankPlanting.ALDER)return;
        double h=min(plant.metres*.76,1.03-plant.z);
        if(h<.28)return;
        double bend=plant.lean*bank.side*h;
        grip.offer(b,plant.e+bank.de*bend,plant.n+bank.dn*bend,plant.z+h,plant.e,plant.n,plant.z);
    }
}
