package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.River;
import static java.lang.Math.*;

/** Extend exposed inner-bank cells onto land. Positions are in survey metres. */
final class PointBar {
    static final int ORIGIN=109590;
    static final int HIGH_DAYS=17,END_DAY=23;
    private static final int STEP=5,BANDS=WaterFootprint.BANDS;
    private static final double DRY=.0001;
    private PointBar(){}

    /** Uniform stage increment above the race atlas. The two marginal
     * strips include retreat and the first/last cross-sections have half weight. */
    static double peak(Flow f){
        double area=0,volume=0;
        for(int s=0;s<=River.LENGTH;s+=STEP)for(int j=0;j<BANDS;j++){
            double a=area(f,s,j);
            area+=a;
            volume+=a*f.waterDepth(f.stripCenter(j,s),s);
        }
        return volume/area*(.30/.70);
    }

    /** Day 0 = start of high water. The boat launches after six days of recession. */
    static double stage(double peak,double day){
        return peak*max(0,min(1,(END_DAY-day)/(END_DAY-HIGH_DAYS)));
    }

    private static double area(Flow f,int s,int j){
        // Retreat shifts the outer centres. Recover the original pitch inland.
        double width=j==0?2*(f.stripCenter(0,s)-f.left(s)):
            j==BANDS-1?2*(f.right(s)-f.stripCenter(BANDS-1,s)):
            f.stripCenter(2,s)-f.stripCenter(1,s);
        return width*(s==0||s==River.LENGTH?STEP*.5:STEP);
    }

    /** Plan area of exposed atlas cells, including detached shoals, in m².
     * Land beyond the nominal banks is deliberately excluded. */
    static double dryArea(Flow f,double day){
        double total=0,rise=stage(peak(f),day);
        for(int s=0;s<=River.LENGTH;s+=STEP)for(int j=0;j<BANDS;j++)
            if(bed(f,f.stripCenter(j,s),s)>=rise)total+=area(f,s,j);
        return total;
    }

    /** Elevation above the final waterline on the bed and both banks. */
    static double bed(Flow f,double x,double s){
        double edge=max(f.left(s),min(f.right(s),x));
        if(x!=edge){
            int i=(int)floor(s),side=x<edge?-1:1;
            double d=abs(x-edge),t=s-i;
            BankProfile a=new BankProfile(f,i,side);
            if(t==0)return a.elevation(d);
            BankProfile b=new BankProfile(f,i+1,side);
            double z=(1-t)*a.elevation(d)+t*b.elevation(d);
            // A dry cell can meet a wet one between two one-metre samples.
            // Clip the interpolated toe at the same crossing as the river mesh.
            if((a.toe>0||b.toe>0)&&f instanceof GeoRiver){
                double toe=((GeoRiver)f).bed(edge,s);
                z+=(toe-(1-t)*a.toe-t*b.toe)*max(0,1-d/min(a.ledge,b.ledge));
            }
            return z;
        }
        return f instanceof GeoRiver?((GeoRiver)f).bed(x,s):-f.waterDepth(x,s);
    }

    /** Distance from the bank to the furthest dry centre connected to it.
     * Do not count the bank vertex itself (always zero), or an offshore shoal. */
    static double exposed(Flow f,int s,int side){
        if(f instanceof GeoRiver&&((GeoRiver)f).isJourney())
            return ((GeoRiver)f).exposedWidth(side,s);
        double edge=side<0?f.left(s):f.right(s),d=0;
        for(int j=0;j<BANDS/2;j++){
            double x=f.stripCenter(side<0?j:BANDS-1-j,s);
            if(f.waterDepth(x,s)>DRY)break;
            d=abs(x-edge);
        }
        return d;
    }

    /** Shape of the dry terrace. Its downstream tail is longer than its head.
     * Sample original atlas sections, since interpolating just one metre away
     * from a dry section can already give centimetres of water. */
    static double cover(Flow f,int s,int side){
        if(f instanceof GeoRiver&&((GeoRiver)f).onIlet(s)){
            // At intermediate stage the low-water channel can cross a
            // straight flood bed. Follow the connected sand, not curvature.
            int start=s-(int)((s+f.origin())%STEP);
            return BankProfile.soften(sand(f,start-STEP,side),sand(f,start,side),
                    sand(f,start+STEP,side),sand(f,start+2*STEP,side),(s-start)/(double)STEP);
        }
        double cover=0;
        int start=s-(int)((s+f.origin())%STEP);
        for(int t=start-25;t<=s+15;t+=STEP){
            double dry=exposed(f,t,side);
            if(dry==0)continue;
            double bend=side*sin(f.direction(t+10)-f.direction(t-10));
            if(bend<=.1)continue;
            double width=f.width(t);
            double extent=s<t?min(15,.80*width):min(25,1.35*width);
            double strength=min(1,.42+4*dry/width)*BankProfile.smooth(.1,.35,bend);
            cover=max(cover,strength*(1-BankProfile.smooth(0,extent,abs(s-t))));
        }
        return cover;
    }
    private static double sand(Flow f,int s,int side){
        return BankProfile.smooth(0,min(3,.05*f.width(s)),exposed(f,s,side));
    }
}
