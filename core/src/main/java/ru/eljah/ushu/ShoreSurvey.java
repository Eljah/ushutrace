package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** A bounded cache of terrain and plants, indexed by metres from the launch.
 * Advance independently of the 600 m score markers. Nothing in the world,
 * including rendering seeds, is transformed when the cache moves. */
final class ShoreSurvey {
    private static final int FROM=-36, TO=660, SIZE=TO-FROM;
    private static final int STEP=16, MARGIN=32;
    final BankProfile[][] bank=new BankProfile[2][SIZE+1];
    final BankPlanting[][] planting=new BankPlanting[2][SIZE];
    private final WaterFootprint local=new WaterFootprint(SIZE);
    private final WaterFootprint journey=new WaterFootprint(SIZE+2*MARGIN);
    WaterFootprint water;
    int from,sites;
    private boolean continuous;
    private int base,block;

    int start(){return base+SceneWindow.START;}
    private static int base(Flow flow,double s){
        int centre=STEP*(int)floor(s/STEP)+STEP/2;
        // A long returning arm can be only a few metres away in plan.
        // Slide the existing cache towards that arm in advance instead
        // of adding extra geometry or changing its size on every bend.
        double e=flow.east(0,centre),n=flow.north(0,centre);

        double yaw=RiverView.course(flow,centre),sn=sin(yaw),cs=cos(yaw);
        // Penalise either boundary inside the padded view cone so the
        // water mesh does not end visibly across a neighbouring loop.
        double best=Double.MAX_VALUE;
        int shift=0;
        for(int d=0;d<=184;d+=8){
            for(int sign=-1;sign<=1;sign+=2){
                int at=centre+sign*d;
                double cost=d+max(pressure(flow,e,n,at-337,sn,cs),pressure(flow,e,n,at+338,sn,cs));
                if(cost<best){best=cost;shift=sign*d;}
            }
            if(best<=d)break;
        }
        return centre-312+shift;
    }
    private static double pressure(Flow flow,double e,double n,int s,double sn,double cs){
        double x=flow.east(0,s)-e,y=flow.north(0,s)-n;
        double front=x*sn+y*cs,side=abs(x*cs-y*sn);
        double outside=max(max(-30-front,front-104),side-36-max(0,front)*.92);
        return 8*max(0,45-outside);
    }
    void survey(Flow flow,boolean travelling,double s,ShoreLife life,TreeGap[] gaps){
        continuous=travelling;
        water=travelling?journey:local;
        block=(int)floor(s/STEP);
        load(flow,travelling?base(flow,s):0,life,gaps,true);
    }
    // Returns the number of metres moved, including when backing upstream.

    int follow(Flow flow,double s,ShoreLife life,TreeGap[] gaps){
        if(!continuous||block==(int)floor(s/STEP))return 0;
        block=(int)floor(s/STEP);
        int shift=base(flow,s)-base;
        if(shift!=0)load(flow,base+shift,life,gaps,abs(shift)>=SIZE);
        return shift;
    }
    private void load(Flow flow,int next,ShoreLife life,TreeGap[] gaps,boolean fresh){
        int shift=next-base;
        base=next;
        from=base+FROM;
        water.survey(flow,from-(continuous?MARGIN:0),fresh?SIZE+2*MARGIN+1:shift);
        int first=fresh?0:max(0,-shift),last=fresh?0:min(SIZE,SIZE-shift);
        sites=0;
        for(int side=0;side<2;side++){
            BankProfile[] b=bank[side];
            BankPlanting[] p=planting[side];
            if(!fresh){
                System.arraycopy(b,first+shift,b,first,last-first+1);
                System.arraycopy(p,first+shift,p,first,last-first);
            }
            for(int i=0;i<=SIZE;i++){
                if(fresh||i<first||i>last)b[i]=new BankProfile(flow,from+i,2*side-1);
            }
            for(int i=0;i<SIZE;i++){
                // A distant bend entering or leaving the water mask can
                // invalidate a patch on a retained arm of a hairpin.
                if(i<first||i>=last||water.changed(b[i],b[i+1]))
                    p[i]=new BankPlanting(water,b[i],b[i+1]);
                sites+=p[i].sites.size();
            }
        }
        life.survey(flow,water,bank,planting,from,base,fresh,gaps);
        for(ShoreLife.Animal a:life.at)if(a!=null&&a.tree==null)sites++;
    }
}
