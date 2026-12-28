package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;
import static java.lang.Math.*;

public class JourneyTest {
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
    private static Race descent()throws Exception{
        return Race.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                GeoRiver.START,TreeGapTest.inventory());
    }

    @Test public void markerDoesNotEndAStrokeOrResetTheHullOrClock()throws Exception{
        Race r=descent();
        r.startAt(crew,599.98);
        r.boat.vx+=sin(r.river.direction(r.station));
        r.boat.vy+=cos(r.river.direction(r.station));
        r.time=120;
        r.command(0,false);
        TreeGap[] same=r.gaps;
        double x=r.boat.x,y=r.boat.y;
        r.step(.06);
        assertTrue(r.station>600);
        assertEquals(1,r.milestones);
        assertEquals(69,r.totalMilestones());
        assertFalse(r.done);
        assertTrue(r.boat.busy(0));
        assertTrue(hypot(r.boat.x-x,r.boat.y-y)<.30);
        assertSame(same,r.gaps);
        assertEquals(120.06,r.time,1e-8);
        r.boat.reset(599,0);
        r.step(.02);
        assertEquals(1,r.milestones);
        r.boat.reset(601,0);
        r.step(.02);
        assertEquals(1,r.milestones);
        r.boat.reset(35000,0);
        r.step(.02);
        r.rescue();
        assertTrue(r.station>34999);
        r.startAt(crew,r.length()-.01);
        r.boat.vx=2*sin(r.river.direction(r.station));
        r.boat.vy=2*cos(r.river.direction(r.station));
        r.step(.03);
        assertTrue(r.done);
        assertEquals(69,r.milestones);
        assertTrue(r.partial());
        r.start(crew);
        assertEquals(0,r.milestones);
        assertFalse(r.done);
        assertFalse(r.partial());
    }

    @Test public void woodIsBoundedStableAndStillPerturbsWaterKilometresLater()throws Exception{
        Race r=descent();
        r.startAt(crew,7200);
        TreeGap g=r.gaps[r.next];
        WoodFlow.Patch patch=r.wood.patch(g.port);
        assertTrue(patch.first>600);
        assertSame(g.port,patch.t);
        r.boat.reset(7310,0);
        r.step(.02);
        assertSame(patch,r.wood.patch(g.port));
        r.boat.reset(10450,0);
        r.step(.02);
        assertNull(r.wood.patch(g.port));
        r.boat.reset(7200,0);
        r.step(.02);
        boolean found=false;
        for(TreeGap h:r.gaps)if(h.s==g.s){
            found=true;
            assertEquals(g.port.rootX,h.port.rootX,1e-8);
            assertEquals(g.port.tipZ,h.port.tipZ,1e-8);
        }
        assertTrue(found);
        int count=0;
        JourneyWood wood=new JourneyWood((GeoRiver)r.river,TreeGapTest.inventory());
        TreeGap[] old=null;
        double last=-1;
        for(int s=0;s<r.length();s+=100){
            TreeGap[] gaps=wood.window(s,old);
            assertTrue(gaps.length<=15);
            for(TreeGap h:gaps)if(h.s>last){
                assertTrue(h.s-last>=15);
                assertTrue(h.s<r.length());
                count++;last=h.s;
            }
            old=gaps;
        }
        assertTrue(count>200);
    }

    @Test public void pilotKeepsTheSternClearOfTheLateBarWithoutRescue()throws Exception{
        Race r=descent();
        Pilot p=new Pilot();
        r.startAt(crew,138840-r.river.origin());
        for(int i=0;i<10900&&r.station+r.river.origin()<139040;i++){
            p.steer(r);
            r.step(1./60);
        }
        assertTrue(r.station+r.river.origin()>=139040);
        assertEquals(0,r.rescues);
    }

    @Test public void satelliteMeadowIsOpenOnlyOnItsOwnBank()throws Exception{
        GeoRiver f=(GeoRiver)descent().river;
        double total=0;int reaches=0;
        for(int side:new int[]{-1,1}){
            int prev=-1;
            int[] data=side<0?MeadowData.LEFT:MeadowData.RIGHT;
            for(int j=0;j<data.length;j+=2){
                assertTrue(data[j]>prev&&data[j+1]-data[j]>=40);
                assertEquals(1,Meadows.cover((data[j]+data[j+1])*.5,side),0);
                assertEquals(0,Meadows.cover(data[j+1],side),0);
                prev=data[j+1];
                if(data[j]>=f.origin()){total+=data[j+1]-data[j];reaches++;}
            }
        }
        assertEquals(7,reaches);
        assertEquals(570,total,0);
        int s=114310-GeoRiver.START;
        WaterFootprint water=new WaterFootprint(f,s-250,s+250);
        int grass=0,trees=0;
        for(int i=s-30;i<s+30;i++)for(int side:new int[]{-1,1}){
            BankProfile a=new BankProfile(f,i,side),b=new BankProfile(f,i+1,side);
            for(BankPlanting.Site site:new BankPlanting(water,a,b).sites){
                if(side>0){
                    assertEquals(BankPlanting.SEDGE,site.kind);
                    grass++;
                }else if(site.kind<=BankPlanting.ALDER)trees++;
            }
        }
        assertTrue(grass>50&&trees>25);
    }

    @Test public void inundatedRootsAreOutsideTheNormalChannelAndNeverOnTheFairway()throws Exception{
        GeoRiver f=(GeoRiver)descent().river;
        int s=99970-GeoRiver.START;
        WaterFootprint water=new WaterFootprint(f,s-350,s+350);
        GeoRiver base=new GeoRiver(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),99800);
        for(int side:new int[]{-1,1}){
            int wet=0;
            for(int i=s-150;i<s+150;i++){
                BankProfile a=new BankProfile(f,i,side),b=new BankProfile(f,i+1,side);
                for(BankPlanting.Site tree:new BankPlanting(water,a,b).sites)if(tree.dist<0){
                    assertTrue(tree.kind<=BankPlanting.ALDER);
                    assertEquals(0,tree.z,0);
                    double u=f.station(tree.e,tree.n,i),d=f.offset(tree.e,tree.n,u);
                    assertTrue(f.waterDepth(d,u)>0);
                    assertEquals(0,base.waterDepth(d,f.origin()+u-base.origin()),1e-8);
                    wet++;
                }
            }
            assertTrue(wet>=10);
        }
    }
}
