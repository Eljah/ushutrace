package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class RouteSitesTest {
    private static GeoRiver route(int origin)throws Exception{
        return GeoRiver.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),origin);
    }

    @Test public void rightBankAboveFestivalKeepsReliefWithoutAnArtificialWall()throws Exception{
        // N56°13.11' E48°20.05', snapped to the survey axis.
        for(int origin:new int[]{GeoRiver.START,121695}){
            GeoRiver r=route(origin);
            int s=121695-(int)r.origin();
            BankProfile right=new BankProfile(r,s,1),left=new BankProfile(r,s,-1);
            assertEquals(11.4,right.cliff,1e-6);
            assertEquals(19.1,right.crest,1e-6);
            assertTrue(right.dist[8]>27&&right.dist[8]<34);
            assertEquals(19.1,right.elevation(right.dist[8]),1e-6);
            assertTrue(right.elevation(10)>5&&right.elevation(10)<7);
            assertTrue(right.rise<.32);
            assertEquals(0,left.cliff,0);
            assertTrue(left.elevation(30)<right.crest);
        }
    }

    @Test public void drySandRunsOutToTheWaterBelowPinesOnAllDunes()throws Exception{
        GeoRiver r=route(GeoRiver.START);
        for(int[] reach:RouteSites.HEIGHT){
            int first=reach[0]-(int)r.origin(),last=first+5*((reach.length-1)/2-1);
            WaterFootprint water=new WaterFootprint(r,first-100,last+100);
            int fans=0,pines=0;
            BankProfile a=new BankProfile(r,first,1);
            for(int s=first;s<last;s++){
                BankProfile b=new BankProfile(r,s+1,1);
                for(int i=1;i<a.dist.length;i++){
                    assertTrue(a.dist[i]>a.dist[i-1]);
                    assertTrue(a.height[i]>=a.height[i-1]);
                    assertEquals(a.height[i],a.elevation(a.dist[i]),1e-6);
                }
                if(a.dune==1){
                    fans++;
                    for(int j=5;j<=7;j++){
                        double angle=toDegrees(atan2(a.height[j]-a.height[j-1],a.dist[j]-a.dist[j-1]));
                        assertTrue("slope "+angle,angle>=30&&angle<=34);
                    }
                    assertEquals(a.crest,a.height[8],1e-6);
                    assertTrue(a.height[8]-a.height[7]<1.4);
                    assertEquals(1,RiverView.duneView(r.origin()+s),1e-6);
                }
                if(a.dune>0||b.dune>0)for(BankPlanting.Site site:new BankPlanting(water,a,b).sites){
                    if(site.kind==BankPlanting.ROOTS)continue;
                    assertEquals(BankPlanting.PINE,site.kind);
                    assertTrue(site.dist>=a.dist[8]&&site.dist>=b.dist[8]);
                    assertFalse(water.covers(site.e,site.n));
                    pines++;
                }
                a=b;
            }
            assertTrue(fans>10&&pines>10);
            assertEquals(0,RiverView.duneView(reach[0]-50),0);
            assertEquals(0,RiverView.duneView(last+r.origin()+25),0);
        }
    }

    @Test public void sampledCliffsBlendIntoTheOrdinaryBankAtBothEnds(){
        for(int[] reach:RouteSites.HEIGHT){
            int first=reach[0],last=first+5*((reach.length-1)/2-1);
            assertEquals(0,RouteSites.hill(first,1,0),0);
            assertEquals(0,RouteSites.hill(last,1,1),0);
            for(int m=first+1;m<last;m++){
                double h=RouteSites.hill(m,1,0);
                assertTrue("Missing slope at "+m,h>0);
                assertTrue(RouteSites.hill(m,1,1)>h);
                assertTrue(abs(h-RouteSites.hill(m-1,1,0))<1);
            }
        }
    }

    @Test public void eachLandingHasRoomForTheBoatAndTwoDryTents()throws Exception{
        GeoRiver r=route(GeoRiver.START);
        assertEquals(12,RouteSites.FIRST_FEST);
        assertEquals(18,RouteSites.PADS.length-RouteSites.FIRST_FEST);
        assertEquals(MillTrial.CREST+1000,RouteSites.at(RouteSites.FIRST_FEST));
        assertEquals(RouteSites.FEST,RouteSites.at(RouteSites.FIRST_FEST));
        assertTrue(abs(RouteSites.at(0)-RouteSites.BOB)<10);
        for(int i=0;i<RouteSites.PADS.length;i++){
            int m=RouteSites.at(i),s=m-(int)r.origin(),side=RouteSites.side(i);
            if(i>0)assertTrue(m-RouteSites.at(i-1)>=10);
            BankProfile a=new BankProfile(r,s,side);
            WaterFootprint water=new WaterFootprint(r,s-150,s+150);
            double d=RouteSites.edge(r,i);
            assertEquals(a.east,r.east(d,s),1e-6);
            assertEquals(a.north,r.north(d,s),1e-6);
            // Project from the actual bank normal, not a straightened river.
            for(int sign:new int[]{-1,1}){
                for(double inland:new double[]{.25,5.05})
                    check(a,water,m,inland,sign*Boat.BEAM*.5,false);
                for(double inland=4.25;inland<=8.25;inland+=1)
                    for(double along=.5;along<=4.5;along+=1)
                        check(a,water,m,inland,sign*along,true);
            }
            assertFalse(RouteSites.clear(r,m,-side,a.east,a.north));
            assertFalse(RouteSites.clear(r,m,side,a.east+10*a.de,a.north+10*a.dn));
        }
    }

    private static void check(BankProfile a,WaterFootprint water,int m,double inland,double along,boolean dry){
        double e=a.east+inland*a.de-along*a.dn,n=a.north+inland*a.dn+along*a.de;
        assertTrue("Missing landing at "+m,RouteSites.clear(a.geo,m,a.side,e,n));
        if(dry)assertFalse("Wet tent at "+m,water.covers(e,n));
    }

    @Test public void plantedRootsStayOutOfLandingsAndTentPadsButTreesRemainNearby()throws Exception{
        GeoRiver r=route(MillTrial.ORIGIN);
        for(int i=0;i<RouteSites.PADS.length;i++){
            int m=RouteSites.at(i),s=m-(int)r.origin(),side=RouteSites.side(i);
            BankProfile pad=new BankProfile(r,s,side);
            WaterFootprint water=new WaterFootprint(r,s-150,s+150);
            int trees=0;
            BankProfile a=new BankProfile(r,s-42,side);
            for(int j=s-41;j<=s+42;j++){
                BankProfile b=new BankProfile(r,j,side);
                for(BankPlanting.Site site:new BankPlanting(water,a,b).sites){
                    double dx=site.e-pad.east,dy=site.n-pad.north;
                    double inland=dx*pad.de+dy*pad.dn,along=abs(dx*pad.dn-dy*pad.de);
                    assertFalse("Blocked haul-out at "+m,inland>=-.45&&inland<5.5&&along<1.8);
                    assertFalse("Plant on tent pad at "+m,inland>=4&&inland<9&&along<4.75);
                    if(site.kind<=BankPlanting.ALDER&&dx*dx+dy*dy<20*20)trees++;
                }
                a=b;
            }
            if(i>=RouteSites.FIRST_FEST)assertTrue("No shade at "+m,trees>0);
        }
    }
}
