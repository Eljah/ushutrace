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
    private double look0,look1;
    boolean splitBank;
    private static final int SAMPLE=8, SEARCH=480, RADIUS=(SEARCH+160)/SAMPLE;
    private final double[] axisE=new double[2*RADIUS+1],axisN=new double[axisE.length],
            span=new double[axisE.length];

    // The sign is the bank across which the return runs. Samples belong
    // to fixed stations, so a cache shift, a restart or backing up gives
    // exactly the same camera, even between the 16 m survey updates.
    double neck(double station){
        return look0+(look1-look0)*(station/STEP-block);
    }

    int start(){return base+SceneWindow.START;}
    private int base(Flow flow,double s){
        int centre=STEP*(int)floor(s/STEP)+STEP/2;
        int shift=returningArm(flow,centre);
        if(shift!=0)return centre-312+shift;
        // A long returning arm can be only a few metres away in plan.
        // Slide the existing cache towards that arm in advance instead
        // of adding extra geometry or changing its size on every bend.
        double e=flow.east(0,centre),n=flow.north(0,centre);

        double yaw=RiverView.course(flow,centre),sn=sin(yaw),cs=cos(yaw);
        // Penalise either boundary inside the padded view cone so the
        // water mesh does not end visibly across a neighbouring loop.
        double best=Double.MAX_VALUE;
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

    // A narrow isthmus is two opposite reaches with dry land in between.
    // Compare the facing waterlines, not just the distance between axes.
    // Search past the current cache ends: its middle can be on a straight
    // while a neighbouring loop first enters the frame around the next bend.
    private int returningArm(Flow f,int centre){
        look0=look1=0;
        // Cache the coarse axis once per 16 m block, outside the frame loop.
        for(int i=0;i<axisE.length;i++){
            int s=centre+(i-RADIUS)*SAMPLE;
            axisE[i]=f.east(0,s);axisN[i]=f.north(0,s);span[i]=f.width(s);
        }
        int lo=centre,hi=centre;
        for(int i=RADIUS-112/SAMPLE;i<=RADIUS+160/SAMPLE;i++){
            int s=centre+(i-RADIUS)*SAMPLE;
            double angle=f.direction(s),sn=sin(angle),cs=cos(angle);
            double best=Double.MAX_VALUE;
            int partner=0,side=0;
            for(int j=i-SEARCH/SAMPLE;j<=i+SEARCH/SAMPLE;j++){
                if(abs(j-i)<112/SAMPLE)continue;
                double dx=axisE[j]-axisE[i],dy=axisN[j]-axisN[i];
                double distance=dx*dx+dy*dy;
                if(distance>=best)continue;
                double reach=.5*(span[i]+span[j])+24;
                int t=centre+(j-RADIUS)*SAMPLE;
                if(distance>reach*reach||cos(angle-f.direction(t))>-.55)continue;
                double across=dx*cs-dy*sn;
                if(across*across<.75*distance)continue;
                best=distance;partner=t;side=across>0?1:-1;
            }
            if(side==0)continue;
            double a=side<0?f.left(s):f.right(s),b=side<0?f.left(partner):f.right(partner);
            double dx=f.east(b,partner)-f.east(a,s),dy=f.north(b,partner)-f.north(a,s);
            // Don't promote an overlap of the two surveyed water meshes
            // to a second navigable lane, or turn a broad valley into a neck.
            double gap=sqrt(dx*dx+dy*dy);
            if(gap>=24||side*(dx*cs-dy*sn)<2)continue;
            lo=min(lo,partner);hi=max(hi,partner);
            double weight=side*(1-BankProfile.smooth(12,24,gap));
            double v=weight*(1-BankProfile.smooth(8,52,abs(s-centre+8)));
            if(abs(v)>abs(look0))look0=v;
            v=weight*(1-BankProfile.smooth(8,52,abs(s-centre-8)));
            if(abs(v)>abs(look1))look1=v;
        }
        // Keep a full camera range past the entrance AND both sides of
        // the neck. Reserve 113 m around the boat for the local approach.
        splitBank=lo<centre||hi>centre;
        if(hi-centre>225||centre-lo>225)return max(-224,min(224,(hi+lo)/2-centre));
        return 0;
    }
    private static double pressure(Flow flow,double e,double n,int s,double sn,double cs){
        double x=flow.east(0,s)-e,y=flow.north(0,s)-n;
        double front=x*sn+y*cs,side=abs(x*cs-y*sn);
        double outside=max(max(-30-front,front-104),side-36-max(0,front)*.92);
        return 8*max(0,45-outside);
    }
    void survey(Flow flow,boolean travelling,double s,ShoreLife life,TreeGap[] gaps){
        continuous=travelling;
        splitBank=false;
        look0=look1=0;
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
