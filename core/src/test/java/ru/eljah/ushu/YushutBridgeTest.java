package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class YushutBridgeTest {
    @Test public void deckAndCollisionCentresAgreeAndThereIsARouteThrough()throws Exception{
        Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
        Race race=Race.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                Files.readAllBytes(Paths.get("src/main/resources/assets/ilet.bin")),0,TreeGapTest.inventory());
        assertEquals(6,race.landmarks.crossings.length);
        for(YushutBridge b:race.landmarks.crossings){
            if(b.site==YushutBridge.Site.RAIL){
                assertEquals(1.70,b.site.z-YushutBridge.RAIL_BEAM,1e-8);
                assertTrue("Deck over the channel only",b.r-b.l<race.river.width(b.s)-30);
            }
            for(double d:new double[]{b.lo,b.hi}){
                if(b.site.radius==0)continue;
                race.boat.reset(b.s,0);
                race.boat.x=b.east(d);
                race.boat.y=b.north(d);
                assertFalse(b.site.name(),race.landmarks.clear(race.boat));
            }
            for(int side:new int[]{-1,1}){
                double d=side*(race.river.width(b.s)/2+3);
                assertTrue(YushutBridge.onApproach(b.s+d*b.site.skew,d));
            }
            race.startFromAtlas(crew,AtlasLaunch.parse(Double.toString(b.s-13),"8"));
            assertEquals(b.site.name(),b.s-13,race.station,.01);
            Pilot pilot=new Pilot();
            for(int i=0;i<60*50&&race.station<b.s+6;i++){
                pilot.steer(race);
                race.step(1./60);
                if(b.site==YushutBridge.Site.RAIL&&abs(race.station-b.s)<3)
                    for(int j=0;j<6;j++)assertTrue("Seated crew must clear low concrete",
                        race.boat.worldZ(Boat.seatX(j),Boat.seatY(j),1.57)<b.site.z-YushutBridge.RAIL_BEAM);
            }
            assertTrue(b.site.name()+" at "+race.station,race.station>=b.s+6);
            assertEquals(b.site.name(),0,race.boat.contacts);
            assertEquals(0,race.rescues);
        }
    }

    @Test public void closeCameraKeepsTheFloodedAldersAndContactUsesThoseSameRoots()throws Exception{
        GeoRiver river=GeoRiver.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),GeoRiver.START);
        ReachLandmarks sites=new ReachLandmarks(river);
        Boat boat=new Boat(river,true);
        int s=(int)round(sites.rail)-25;
        int count=SceneWindow.END-SceneWindow.START;
        BankProfile[][] banks=new BankProfile[2][count+1];
        for(int i=0;i<=count;i++)for(int j=0;j<2;j++)
            banks[j][i]=new BankProfile(river,s+SceneWindow.START+i,j*2-1);
        SceneWindow scene=new SceneWindow();
        double d=river.direction(s);
        scene.scan(banks,s+SceneWindow.START,s+SceneWindow.START,river.east(0,s),river.north(0,s),
                sin(d),cos(d),0,48,1280,720,270,.04);
        WaterFootprint water=new WaterFootprint(river,s-80,s+80);
        for(int j=0;j<2;j++){
            assertTrue("Inner treeline visible with outer bank offscreen",scene.bank(j,s));
            int far=0;
            for(int i=0;i<32;i++){
                BankProfile a=banks[j][i],b=banks[j][i+1];
                for(BankPlanting.Site t:new BankPlanting(water,a,b).sites){
                    if(t.dist>=0||a.flood+t.dist<13)continue;
                    far++;
                    boat.reset(a.station,0);
                    boat.x=t.e;
                    boat.y=t.n;
                    assertFalse("Tree drawn in overbank water must physically block",sites.clear(boat));
                }
            }
            assertTrue("Expected trees deep into the flooded forest",far>=4);
        }
    }
}
