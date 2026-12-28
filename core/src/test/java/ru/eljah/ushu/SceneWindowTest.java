package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.SceneWindow.*;

public class SceneWindowTest {
    private static final double HEIGHT=960;
    private double east,north,sn,cs,zoom,lens,base,width,camera;

    private boolean inFrame(double e,double n,double z){
        double d=(e-east)*sn+(n-north)*cs,l=(e-east)*cs-(n-north)*sn-camera;
        double k=zoom/max(.33,1+d*lens-z*.053);
        double y=base+(d*.65+z*.76)*k;
        return abs(l*k)<=width*.5&&y>=0&&y<=HEIGHT;
    }

    @Test public void visibleReturningArmSurvivesTheTurnAtBothZoomExtremes() throws Exception {
        GeoRiver r=MappedCourseTest.open(BendCourse.ORIGIN);
        BankProfile[][] banks=new BankProfile[2][END-START+1];
        for(int s=START;s<=END;s++)for(int j=0;j<2;j++)
            banks[j][s-START]=new BankProfile(r,s,j*2-1);
        SceneWindow view=new SceneWindow();
        boolean returning=false,culled=false;
        for(double ratio:new double[]{.045,.071,.142})for(int station=340;station<=420;station+=2){
            double off=r.left(station)+2;
            east=r.east(off,station);north=r.north(off,station);
            double yaw=RiverView.course(r,station);
            sn=sin(yaw);cs=cos(yaw);
            width=ratio==.045?540:1920;
            zoom=HEIGHT*ratio;
            base=HEIGHT*(.375+.053*max(0,(ratio-.09)/.052));
            lens=RiverView.surveyLens(zoom,HEIGHT-base,station);
            double c=r.center(station+5);
            camera=.14*max(-5,min(5,(r.east(c,station+5)-east)*cs-(r.north(c,station+5)-north)*sn));
            view.scan(banks,START,east,north,sn,cs,camera,zoom,width,HEIGHT,base,lens);
            int active=0;
            for(int s=START;s<END;s++){
                for(int j=0;j<2;j++){
                    BankProfile a=banks[j][s-START];
                    if(view.bank(j,s))active++;
                    for(int i=0;i<a.dist.length;i++){
                        if(!inFrame(a.east+a.de*a.dist[i],a.north+a.dn*a.dist[i],a.height[i]))continue;
                        assertTrue(view.bank(j,s));
                        assertTrue(view.first<=s&&view.last>s);
                    }
                }
                for(int i=0;i<=WaterFootprint.BANDS+1;i++){
                    double d=WaterFootprint.column(r,i,s);
                    if(!inFrame(r.east(d,s),r.north(d,s),0))continue;
                    assertTrue(view.waterFirst<=s&&view.waterLast>s);
                    if(s<station-39)returning=true;
                }
            }
            if(active<END-START)culled=true;
        }
        assertTrue("The camera sees the approach beyond the old 13+26 m cutoff",returning);
        assertTrue("Off-screen bank strips should still be culled",culled);
    }

    @Test public void landRevealsEachEndOfALogContinuously(){
        Windfall.Sight sight=new Windfall.Sight();
        // Looking north. A cape five metres away obscures the port end
        // of a ten-metre trunk twice as far away, in either winding.
        for(int i=1;i<100;i++){
            double edge=-2.5+i*.05;
            sight.reset(-5,10,5,10);
            sight.shade(-4,5,edge,5);
            assertEquals(1,sight.count);
            assertEquals(i/100.,sight.start[0],1e-10);
            assertEquals(1,sight.end[0],0);
            sight.reset(5,10,-5,10);
            sight.shade(edge,5,-4,5);
            assertEquals(1,sight.count);
            assertEquals(0,sight.start[0],0);
            assertEquals(1-i/100.,sight.end[0],1e-10);
        }
    }

    @Test public void nearerWoodIsVisibleAndAnInterveningBankCanMaskOnlyTheMiddle(){
        Windfall.Sight sight=new Windfall.Sight();
        sight.reset(-5,10,5,10);
        sight.shade(-10,11,10,11);
        assertEquals(1,sight.count);
        sight.shade(-1,5,1,5);
        assertEquals(2,sight.count);
        assertEquals(0,sight.start[0],0);
        assertEquals(.3,sight.end[0],1e-10);
        assertEquals(.7,sight.start[1],1e-10);
        assertEquals(1,sight.end[1],0);
        sight.shade(6,5,-6,5);
        assertEquals(0,sight.count);
    }
}
