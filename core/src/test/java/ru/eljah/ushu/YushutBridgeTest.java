package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

public class YushutBridgeTest {
    @Test public void deckAndCollisionCentresAgreeAndThereIsARouteThrough()throws Exception{
        Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
        Race race=Race.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                Files.readAllBytes(Paths.get("src/main/resources/assets/ilet.bin")),0,TreeGapTest.inventory());
        assertEquals(6,race.landmarks.crossings.length);
        for(YushutBridge b:race.landmarks.crossings){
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
            }
            assertTrue(b.site.name()+" at "+race.station,race.station>=b.s+6);
            assertEquals(b.site.name(),0,race.boat.contacts);
            assertEquals(0,race.rescues);
        }
    }
}
