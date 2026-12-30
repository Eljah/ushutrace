package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.*;

/** Local browser/desktop entry point: no room, socket, logbook or server fixtures. */
public class LocalFleetTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private final Map<String,Object> preferences=new HashMap<>();
    private final Preferences prefs=(Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(obj,m,args)->{
                if(m.getName().startsWith("get"))return preferences.getOrDefault(args[0],args[1]);
                if(m.getName().startsWith("put")){preferences.put((String)args[0],args[1]);return obj;}
                throw new AssertionError(m.getName());
            });

    private Fleet start(int mode,int rivals,boolean equal,boolean custom)throws Exception{
        Crew player=new Crew(0);
        if(custom){
            int[] lineup={7,6,2,3,8,4};
            for(int seat=0;seat<6;seat++)player.choose(seat,lineup[seat]);
        }
        Fleet f=FleetSave.local(mode,rivals,player,asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,
                true,Weather.SUN,51,equal,prefs);
        if(mode==Fleet.RIVER)f.startTour();
        return f;
    }
    private Fleet resume(String save)throws Exception{
        return new FleetSave.Saved(save,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin")).fleet;
    }
    @Test public void matchedCrewsInheritSkillsOnceAndCompeteIndependently()throws Exception{
        for(int id=0;id<Crew.TEAM.length;id++){
            prefs.putFloat("career.0."+id,.05f*id);
            prefs.putFloat("career.1."+id,.84f);
        }
        Fleet f=start(Fleet.BOB,7,true,true);
        assertNull(f.online);
        for(int id=1;id<8;id++){
            assertNotSame(f.crews[0].seats,f.crews[id].seats);
            assertArrayEquals(f.crews[0].seats,f.crews[id].seats);
            assertSame(CaptainStyle.forRace(f.races[0]),CaptainStyle.forRace(f.races[id]));
            for(int seat=0;seat<6;seat++){
                MatchOrders a=f.orders[0],b=f.orders[id];
                assertNotSame(a.life(seat),b.life(seat));
                assertNotSame(a.effort(seat),b.effort(seat));
                assertEquals(a.effort(seat).delayTicks(),b.effort(seat).delayTicks());
                assertEquals(.05f*f.crews[0].seats[seat],b.experience(seat),0);
            }
        }
        f.orders[1].initiative.memory(7).experience=.97;
        assertEquals(.05f*7,f.orders[0].experience(0),0);
        f.orders[0].initiative.memory(7).experience=.42;
        FleetSave.saveCareers(f,prefs);
        assertEquals(.84f,prefs.getFloat("career.1.7",0),0);
        assertEquals(.42f,prefs.getFloat("career.0.7",0),0);
        Fleet next=start(Fleet.RIVER,1,true,true);
        assertEquals(.42f,next.orders[1].experience(0),0);
        assertTrue(next.orders[1].effort(0).fatigue()>0);
        assertTrue(next.launchAge(1)>=5*60);
        assertEquals(next.launchAge(1),next.tour.score(1));
        assertEquals(0,next.tour.score(0));
    }
    @Test public void saveDuringLaunchKeepsDifferentLearningAndHelpUntilHandover()throws Exception{
        Fleet f=start(Fleet.RIVER,1,true,true);
        f.castOff();
        for(int k=0;k<125;k++)f.step(false);
        f.orders[1].initiative.memory(7).experience=.65;
        f.orders[0].initiative.memory(7).experience=.23;
        String text=FleetSave.encode(f,false);
        prefs.putFloat("career.0.7",.99f);
        Fleet g=resume(text);
        assertTrue(g.castingOff);
        assertTrue(g.equalCrews);
        assertArrayEquals(f.crews[0].seats,g.crews[1].seats);
        assertEquals(text,FleetSave.encode(g,false));
        for(int k=f.tick;k<600;k++){f.step(false);g.step(false);}
        assertFalse(g.castingOff);
        assertEquals(FleetSave.encode(f,false),FleetSave.encode(g,false));
        Fleet manual=resume(text);
        manual.takeHelm();
        assertFalse(manual.castingOff);
        int seq=manual.orders[0].sequence;
        manual.races[0].command(6,false);
        manual.step(false);
        assertEquals(seq+1,manual.orders[0].sequence);
    }
    @Test public void sevenTeamsHaveTheSameDepartureAndSprintControlsWithEitherLineup()throws Exception{
        for(boolean equal:new boolean[]{false,true}){
            Fleet f=start(Fleet.RIVER,6,equal,false);
            f.castOff();
            assertTrue(f.castingOff);
            for(int t=0;t<120;t++)f.step(false);
            Fleet saved=resume(FleetSave.encode(f,false));
            assertEquals(7,saved.races.length);
            assertEquals(equal,saved.equalCrews);
            assertTrue(saved.castingOff);
            for(int t=120;t<1800;t++){
                if(!saved.castingOff)saved.races[0].command(8,false);
                saved.step(false);
            }
            assertTrue(saved.races[0].station>saved.start+18);
            assertEquals(0,saved.races[0].rescues);
            Fleet sprint=start(Fleet.BUS,6,equal,false);
            sprint.sprint(0);
            sprint.step(false);
            for(int j=0;j<6;j++)assertTrue(sprint.orders[0].waiting(j));
        }
    }
    @Test public void originalCheckpointDoesNotAdoptNewRules()throws Exception{
        Fleet f=start(Fleet.RIVER,1,false,true);
        assertNotEquals(f.crews[0].seats[0],f.crews[1].seats[0]);
        for(int k=0;k<15;k++)f.step(true);
        String text=FleetSave.encode(f,true);
        Fleet g=resume(text);
        assertFalse(g.equalCrews);
        assertArrayEquals(f.crews[1].seats,g.crews[1].seats);
        assertEquals(text,FleetSave.encode(g,true));
    }
    @Test public void sprintSpendsRealWorkAndObeysReactionDelay()throws Exception{
        Fleet f=start(Fleet.BUS,1,true,false);
        f.sprint(0);
        f.step(false);
        assertTrue(f.orders[0].waiting(0));
        assertFalse(f.races[0].boat.stroking(0));
        for(int t=1;t<420;t++){
            f.sprint(0);
            f.races[1].command(8,false);
            f.stepMask(0);
        }
        double fast=0,slow=0;
        for(int j=0;j<6;j++){
            fast+=f.orders[0].effort(j).fatigue();
            slow+=f.orders[1].effort(j).fatigue();
        }
        assertTrue(fast>slow);
    }
    @Test public void laneExchangeReversesResultsInsteadOfFavouringOneSlot()throws Exception{
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST,Fleet.BUS}){
            Fleet a=start(mode,1,true,false),b=start(mode,1,true,false);
            assertEquals(a.races[0].station,a.races[1].station,0);
            assertEquals(a.races[0].boat.x,b.races[1].boat.x,0);
            assertEquals(a.races[0].boat.y,b.races[1].boat.y,0);
            for(Fleet f:new Fleet[]{a,b}){
                for(int j=0;j<60*190&&f.finishers<2;j++)f.step(true);
                assertEquals(2,f.finishers);
                assertEquals(0,f.races[0].rescues+f.races[1].rescues);
            }
            assertEquals(a.rank(0),b.rank(1));
            assertEquals(a.rank(1),b.rank(0));
            assertEquals(a.races[0].time,b.races[1].time,1./60);
            assertEquals(a.races[1].time,b.races[0].time,1./60);
        }
    }
}
