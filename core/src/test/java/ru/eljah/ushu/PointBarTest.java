package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class PointBarTest {
    @Test public void firstRightTurnHasConnectedSandAndDetachedShoals()throws Exception{
        GeoRiver f=MappedCourseTest.open(PointBar.ORIGIN);
        assertEquals(PointBar.ORIGIN,f.origin(),0);
        assertTrue(BendCourse.turn(f,15)>30);
        assertTrue(BendCourse.depth(f,50,true)<.25);
        assertTrue(BendCourse.depth(f,50,false)>1);
        assertEquals(.529,PointBar.exposed(f,10,1),.002);
        assertEquals(2.714,PointBar.exposed(f,15,1),.002);
        assertEquals(0,PointBar.exposed(f,15,-1),0);
        assertEquals(.604,PointBar.bed(f,f.stripCenter(15,15),15),1e-7);
        assertEquals(0,PointBar.exposed(f,20,1),0);
        assertEquals(.311,PointBar.bed(f,f.stripCenter(12,20),20),1e-7);
        // Translate the launch by 100 m and compare the same physical site.
        GeoRiver upstream=MappedCourseTest.open(PointBar.ORIGIN-100);
        BankProfile a=new BankProfile(f,15,1),b=new BankProfile(upstream,115,1);
        assertArrayEquals(a.height,b.height,1e-9);
        assertTrue(a.ledge>7&&a.bar>.99);
        assertEquals(0,new BankProfile(f,15,-1).bar,0);
    }

    @Test public void signedInterpolationJoinsTheBankAndStopsTheFlow()throws Exception{
        GeoRiver f=MappedCourseTest.open(PointBar.ORIGIN);
        int dry=0;
        for(double s=8;s<=25;s+=.125){
            double d=f.right(s);
            assertEquals(PointBar.bed(f,d-.000001,s),PointBar.bed(f,d+.000001,s),1e-5);
        }
        for(int i=8;i<=25;i++){
            BankProfile a=new BankProfile(f,i,1);
            assertEquals(a.height[0],PointBar.bed(f,f.right(i),i),1e-7);
            assertEquals(a.height[0],PointBar.bed(f,f.right(i)+.000001,i),1e-5);
            assertEquals(a.rise,PointBar.bed(f,f.right(i)+a.ledge,i),1e-7);
            assertEquals(a.height[0],PointBar.bed(f,f.right(i)-.000001,i),1e-5);
        }
        for(int i=0;i<100;i++){
            double s=10.01+.1*i;
            f.locate(s);
            for(int j=0;j<=60;j++){
                double x=f.right(s)-j*.1;
                if(PointBar.bed(f,x,s)<.001)continue;
                dry++;
                assertEquals(0,f.waterDepth(x,s),0);
                assertEquals(0,f.speed(x,s),0);
                assertEquals(0,f.drift(x,s),0);
                double e=f.east(x,s),n=f.north(x,s);
                assertEquals(0,f.vx(e,n),0);
                assertEquals(0,f.vy(e,n),0);
            }
        }
        assertTrue(dry>1000);
    }

    @Test public void dryCrestSurvivesPeakAndShoreReturnsAfterSixDays()throws Exception{
        GeoRiver f=MappedCourseTest.open(PointBar.ORIGIN);
        double peak=PointBar.peak(f);
        assertEquals(.365,peak,.001);
        assertEquals(peak,PointBar.stage(peak,17),0);
        assertEquals(peak*.5,PointBar.stage(peak,20),1e-9);
        assertEquals(0,PointBar.stage(peak,23),0);
        double previous=PointBar.dryArea(f,17);
        assertEquals(10.785,previous,.01);
        for(int day=18;day<=23;day++){
            double current=PointBar.dryArea(f,day);
            assertTrue(current>=previous);
            previous=current;
        }
        assertEquals(71.864,previous,.01);
    }

    @Test public void plantsStayAboveTheWrackLine()throws Exception{
        GeoRiver f=MappedCourseTest.open(PointBar.ORIGIN);
        WaterFootprint water=new WaterFootprint(f,-36,660);
        int grass=0,trees=0;
        for(int i=6;i<30;i++){
            BankProfile a=new BankProfile(f,i,1),b=new BankProfile(f,i+1,1);
            BankPlanting plants=new BankPlanting(water,a,b);
            for(BankPlanting.Site site:plants.sites){
                assertFalse(water.covers(site.e,site.n));
                assertTrue(site.dist>.75*Math.min(a.ledge,b.ledge));
                if(site.kind==BankPlanting.SEDGE)grass++;
                if(site.kind<=BankPlanting.ALDER){
                    assertTrue(site.dist>Math.min(a.ledge,b.ledge));
                    trees++;
                }
            }
        }
        assertTrue(grass>0&&trees>0);
    }
}
