package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.*;

public class FleetSetupTest {
    private final Map<String,Object> values=new HashMap<>();
    private final Preferences prefs=(Preferences)Proxy.newProxyInstance(Preferences.class.getClassLoader(),
            new Class<?>[]{Preferences.class},(p,m,a)->{
                if(m.getName().startsWith("put")){values.put((String)a[0],a[1]);return p;}
                if(m.getName().startsWith("get"))return values.getOrDefault(a[0],a[1]);
                return null;
            });

    private FleetSetup open(boolean menu,String bots,String lineup){
        FleetSetup s=new FleetSetup();
        s.init(prefs,menu,bots,lineup);
        return s;
    }
    @Test public void countIsOpponentsPlusOneAndInvalidNumbersAreIgnored(){
        for(int total=2;total<=8;total++)assertEquals(total,1+open(false,""+(total-1),null).bots);
        for(String n:new String[]{null,"","0","8","-2","many","2147483648"})assertEquals(3,open(false,n,null).bots);
    }
    @Test public void directDuelAndExplicitMenuLinksDoNotOverwriteTheSevenTeamPreset(){
        FleetSetup saved=open(true,"6","mixed");
        saved.effort=false;
        saved.save(prefs);
        FleetSetup duel=open(false,"1",null);
        assertTrue(duel.equal());
        assertEquals(1,duel.bots);
        FleetSetup link=open(true,"7","equal");
        assertTrue(link.equal());
        assertTrue(link.effort);
        assertEquals(7,link.bots);
        FleetSetup again=open(true,null,null);
        assertEquals(6,again.bots);
        assertFalse(again.effort);
        again.toggleLineup();
        again.save(prefs);
        assertTrue(open(true,null,null).equal());
    }

    private Fleet match(boolean effort)throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        return new Fleet(Fleet.BENDS,1,new Crew(0),map,null,null,null,null,effort);
    }
    @Test public void heldForwardNeverFillsTheIdleSideOfASteeringCommand()throws Exception{
        for(boolean port:new boolean[]{true,false})for(boolean sprint:new boolean[]{true,false}){
            Fleet f=match(true);
            UshuGame.paddleKeys(f.races[0],true,false,port,!port,false,false,sprint);
            f.step(false);
            for(int i=0;i<6;i++)assertEquals((i%2==0)==port,f.orders[0].waiting(i));
        }
    }
    @Test public void turnArrowsUseTheOrdinaryFleetDelayAndLeaveTheInsideFree()throws Exception{
        for(int turn:new int[]{-1,1})for(boolean moving:new boolean[]{true,false}){
            Fleet f=match(true);
            Race r=f.races[0];
            if(moving)r.boat.vy+=.8;
            new UshuGame.TurnKeys().apply(r,true,false,false,false,false,false,true,turn);
            f.step(false);
            for(int i=0;i<6;i++){
                assertFalse(r.boat.stroking(i));
                assertEquals(!moving||(i%2==0)==(turn>0),f.orders[0].waiting(i));
            }
        }
    }
    @Test public void explicitBackwaterPlusForwardStillUsesOppositeDirections()throws Exception{
        for(boolean port:new boolean[]{true,false}){
            Fleet f=match(false);
            Race r=f.races[0];
            UshuGame.paddleKeys(r,true,false,false,false,port,!port,false);
            double[] travel=new double[6],last=new double[6];
            for(int tick=0;tick<60;tick++){
                f.step(false);
                for(int i=0;i<6;i++){
                    if(tick>0&&r.boat.bladeZ(i)<0)travel[i]+=r.boat.bladeY(i)-last[i];
                    last[i]=r.boat.bladeY(i);
                }
            }
            for(int i=0;i<6;i++)assertTrue(((i%2==0)==port?1:-1)*travel[i]>.15);
        }
    }
}
