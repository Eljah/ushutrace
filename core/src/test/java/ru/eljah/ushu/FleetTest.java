package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.HullContact;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class FleetTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private static Fleet fleet(int mode,int bots)throws Exception{
        return new Fleet(mode,bots,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),new String(asset("flood.json"),"UTF-8"));
    }
    @Test public void allStartsFitEightAndEveryRivalHasOneUniform()throws Exception{
        for(int mode=0;mode<Fleet.KEYS.length;mode++){
            Fleet f=fleet(mode,7);
            for(int i=0;i<8;i++){
                Race r=f.races[i];
                assertTrue(r.station>=f.start&&r.station-f.start<20);
                assertSame(f,r.fleet);
                for(int j=0;j<6;j++)assertSame(f.crews[i].outfit(0).jacket,f.crews[i].outfit(j).jacket);
                for(TreeGap g:r.gaps)if(g.first-5<=r.station&&g.last+5>=r.station)assertFalse(g.touches(r.boat));
            }
            for(int t=0;t<2;t++)f.step(false);
            assertEquals(0,f.collisions);
            assertTrue(f.races[0].time>0);
        }
    }
    @Test public void immutableInputsAndOneFixedTickForHumanAndRival()throws Exception{
        Fleet f=fleet(Fleet.BENDS,1);
        double[] a={1,1},b={.7,-.7};
        MatchOrders q=f.orders[0];
        assertTrue(q.offer(9,MatchOrders.PATH,0,a,b,2,.4));
        b[0]=b[1];
        assertFalse(q.offer(9,MatchOrders.PLANT,1,null,null,0,0));
        assertFalse(q.offer(10,MatchOrders.RUDDER,1,null,null,0,0));
        assertFalse(q.offer(11,MatchOrders.PATH,0,a,b,3,.2));
        assertFalse(f.races[0].boat.busy(0));
        f.step(false);
        assertTrue(f.races[0].boat.stroking(0));
        for(int i=0;i<25;i++)f.step(false);
        assertEquals(f.races[0].time,f.races[1].time,0);
        assertTrue(f.orders[1].sequence>0);
        assertEquals(26,f.tick);
    }
    @Test public void glancingBlowExchangesMomentumAndTurnsBothBoats(){
        Flow water=new Flow(){
            public double left(double s){return -20;}
            public double right(double s){return 20;}
            public double width(double s){return 40;}
            public double center(double s){return 0;}
            public double distance(double s){return s;}
            public double depth(double x,double y){return 2;}
            public double vx(double x,double y){return 0;}
            public double vy(double x,double y){return 0;}
        };
        Boat a=new Boat(water,true),b=new Boat(water,true);
        a.reset(20,0);b.reset(23.1,2.39);
        a.vx=1.7;b.vx=-.2;
        a.beginStep(1./120,null);b.beginStep(1./120,null);
        double before=a.mass()*a.vx+b.mass()*b.vx,side=a.mass()*a.vy+b.mass()*b.vy;
        double la=a.verticalMomentum(),lb=b.verticalMomentum();
        assertTrue(HullContact.solve(a,b,false,false,1./120));
        assertEquals(before,a.mass()*a.vx+b.mass()*b.vx,1e-8);
        assertEquals(side,a.mass()*a.vy+b.mass()*b.vy,1e-8);
        assertTrue(Math.abs(la-a.verticalMomentum())>1&&Math.abs(lb-b.verticalMomentum())>1);
        assertTrue(a.vx<1.6&&b.vx>0);
        b.beach(23.1,2.39,1);
        HullContact.solve(a,b,false,true,1./120);
        assertEquals(0,b.vx,0);
        assertEquals(0,b.verticalMomentum(),0);
    }
    @Test public void bothLandingRacesAwardEachSiteOnlyOnce()throws Exception{
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST}){
            Fleet f=fleet(mode,1);
            for(int t=0;t<60*160&&!both(f);t++)f.step(true);
            assertTrue("No landing in "+mode,both(f));
            assertNotEquals(f.races[0].station,f.races[1].station,5);
            assertEquals(3,f.rank(0)+f.rank(1));
            int used=0;
            for(int n=f.first;n<f.limit;n++)if(!f.free(n))used++;
            assertEquals(2,used);
        }
    }
    @Test public void fourRaftsCanUntangleAndFinishAfterTheCut()throws Exception{
        Fleet f=fleet(Fleet.JAM,3);
        for(int t=0;t<60*230;t++){
            f.step(true);
            int underway=0;
            for(Race r:f.races)if(!r.done)underway++;
            if(underway==0)break;
        }
        assertTrue(f.collisions>0);
        int places=0;
        for(int i=0;i<4;i++){
            assertTrue("Raft "+i+" stranded",f.races[i].done);
            places|=1<<f.rank(i);
        }
        assertEquals(30,places);
    }
    private boolean both(Fleet f){return f.moored(0)&&f.moored(1);}
}
