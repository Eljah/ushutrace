package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;
import static java.lang.Math.*;

public class IletJourneyTest {
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
    private Race river(int origin)throws Exception{
        return Race.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                Files.readAllBytes(Paths.get("src/main/resources/assets/ilet.bin")),origin,TreeGapTest.inventory(),
                Files.readAllBytes(Paths.get("src/main/resources/assets/ilet-drift.bin")));
    }
    @Test public void bothChannelsAndDryIslandAreLaunchable()throws Exception{
        Race r=river(GeoRiver.START);
        GeoRiver f=(GeoRiver)r.river;
        for(int j:new int[]{5,12,8,3,13}){
            r.startFromAtlas(crew,AtlasLaunch.parse("146995",Integer.toString(j)));
            assertTrue(r.partial());
            assertEquals(146995,f.origin()+r.station,1e-6);
            assertTrue(r.landmarks.clear(r.boat));
            assertTrue(r.boat.minDepth(-1)>.14&&r.boat.minDepth(1)>.14);
            double d=f.offset(r.boat.x,r.boat.y,r.station);
            if(j==5||j==12)assertEquals(j+1,f.atlasStrip(d,r.station));
            assertTrue(f.waterDepth(d,r.station)>0);
            assertEquals(0,r.time,0);
            assertFalse(r.done);
        }
        r.start(crew);
        assertFalse(r.partial());
        assertEquals(84,r.totalMilestones());
    }
    @Test public void missingInvalidAndUpstreamPositions()throws Exception{
        assertNull(AtlasLaunch.parse(null,"4"));
        assertNull(AtlasLaunch.parse("NaN","x"));
        assertNull(AtlasLaunch.parse("149440","x"));
        assertEquals(8,AtlasLaunch.parse("100","-1").band);
        assertEquals(8,AtlasLaunch.parse("100","17").band);
        assertEquals(16,AtlasLaunch.parse("12.2","16").band);
        assertEquals(0,AtlasLaunch.parse("0",null).origin());
        Race r=river(0);
        for(String at:new String[]{"0","70000","98705"}){
            AtlasLaunch a=AtlasLaunch.parse(at,"8");
            r.startFromAtlas(crew,a);
            assertTrue(r.partial());
            assertTrue(r.station>=0);
            if(a.at>0)assertEquals(a.at,r.station,1e-7);
            assertTrue(r.boat.minDepth(1)>.14&&r.boat.minDepth(-1)>.14);
            for(TreeGap g:r.gaps)assertFalse(g.touches(r.boat));
        }
    }
    @Test public void inletHasWaterAndNoRootsAcrossTheLeftBank()throws Exception{
        GeoRiver f=(GeoRiver)river(GeoRiver.START).river;
        double s=GeoRiver.MOUTH-f.origin()-35;
        f.locate(s);
        double e=f.east(f.left(s)-1,s),n=f.north(f.left(s)-1,s);
        assertTrue(f.depth(e,n)>1);
        assertTrue(f.vy(e,n)<-.3);
        WaterFootprint mask=new WaterFootprint(f,(int)s-90,(int)s+95);
        assertTrue(mask.covers(e,n));
        for(int i=(int)s-15;i<s+18;i++){
            BankPlanting patch=new BankPlanting(mask,new BankProfile(f,i,-1),new BankProfile(f,i+1,-1));
            for(BankPlanting.Site p:patch.sites)assertTrue(f.inlet.inset(p.e,p.n)<0);
        }
    }
    @Test public void islandPlantsOnlyRootInDryCells()throws Exception{
        GeoRiver f=(GeoRiver)river(GeoRiver.START).river;
        int at=146940-GeoRiver.START,count=0;
        WaterFootprint water=new WaterFootprint(f,at-30,at+160);
        for(int i=at;i<at+155;i++){
            BankPlanting p=new BankPlanting(water,new BankProfile(f,i,-1),new BankProfile(f,i+1,-1));
            if(p.island==null)continue;
            for(BankPlanting.Site site:p.island){
                double s=f.station(site.e,site.n,i);
                assertTrue(f.bed(f.offset(site.e,site.n,s),s)>.15);
                assertTrue(abs(s+f.origin()-IletBridge.RAIL)>4);
                count++;
            }
        }
        assertTrue(count>30);
    }
    @Test public void launchAboveSubmergedLogFindsRoomForTheLoadedTube()throws Exception{
        Race r=river(GeoRiver.START);
        r.startFromAtlas(crew,AtlasLaunch.parse("98930","15"));
        assertEquals(98930,r.station+r.river.origin(),1e-7);
        assertTrue(r.boat.minDepth(1)>.17);
        r.startFromAtlas(crew,AtlasLaunch.parse("149430","8"));
        assertEquals(149430,r.station+r.river.origin(),1e-7);
        assertFalse(r.done);
    }
    @Test public void pilotClearsIletShoalsAndPiersWithoutRescue()throws Exception{
        Race r=river(GeoRiver.START);
        r.startAt(crew,GeoRiver.MOUTH-r.river.origin()-73);
        Pilot pilot=new Pilot();
        for(int i=0;i<60*6000&&!r.done;i++){
            pilot.steer(r);
            r.step(1./60);
            if(r.boat.grounded())fail("Grounded at "+(r.station+r.river.origin()));
        }
        assertTrue("Stopped at "+(r.station+r.river.origin()),r.done);
        assertEquals(0,r.boat.contacts);
        assertEquals(0,r.rescues);
    }
    @Test public void oneClockToTheRoadBridge()throws Exception{
        Race r=river(GeoRiver.START);
        assertEquals(50724.138,r.length(),1e-7);
        r.startAt(crew,GeoRiver.MOUTH-r.river.origin()-.012);
        r.time=51;
        r.command(8,false);
        r.step(.18);
        assertTrue(r.station+r.river.origin()>GeoRiver.MOUTH);
        assertFalse(r.done);
        assertEquals(51.18,r.time,1e-6);
        assertTrue(r.boat.busy(0));
        assertEquals(69,r.milestones);
        assertEquals(2,r.landmarks.bridges.length);
        for(IletBridge b:r.landmarks.bridges){
            r.boat.reset(b.s,b.lo-r.river.center(b.s));
            assertFalse(r.landmarks.clear(r.boat));
        }
        r.startFromAtlas(crew,AtlasLaunch.parse("149434.138","8"));
        assertFalse(r.done);
        assertEquals(5,r.length()-r.station,1e-7);
        Pilot pilot=new Pilot();
        for(int i=0;i<600&&!r.done;i++){pilot.steer(r);r.step(1./60);}
        assertTrue(r.done);
        assertEquals(84,r.milestones);
    }
}
