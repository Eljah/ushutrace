package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class LogbookTest {
    private static final class Memory implements Logbook.Store {
        int metres,writes,ms;
        String mission;
        public int checkpoint(){return metres;}
        public void write(int m,String s,String k,int t){metres=Math.max(metres,m);mission=s;ms=t;writes++;}
        public int best(String key){return ms;}
    }
    private final Memory db=new Memory();
    private final Logbook book=new Logbook(db);
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
    private byte[] data(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets/"+name+".bin"));
    }
    private Race descent()throws Exception{
        return Race.journey(data("yushut"),data("ilet"),GeoRiver.START,TreeGapTest.inventory(),data("ilet-drift"));
    }
    @Test public void everySavedMarkerStartsOnOpenWater()throws Exception{
        Race race=descent();
        assertEquals(84,(int)((GeoRiver.FINISH-GeoRiver.START)/600));
        for(int i=1;i<=84;i++){
            db.metres=600*i;
            assertEquals(db.metres,book.available());
            race.startFromAtlas(crew,AtlasLaunch.parse(""+(GeoRiver.START+book.available()),"8"));
            assertEquals("marker "+i,db.metres,race.station,30);
            assertTrue(race.partial());
            book.depart(race,false,true);
            book.milestone(race);
        }
        assertEquals(0,db.writes);
    }
    @Test public void crossingOnceAndRestartingKeepTheFarthestMarker()throws Exception{
        Race race=descent();
        race.start(crew);
        book.depart(race,false,false);
        for(int i:new int[]{0,1,1,0,1,2,2}){race.milestones=i;book.milestone(race);}
        assertEquals(2,db.writes);assertEquals(1200,book.available());
        race.startFromAtlas(crew,AtlasLaunch.parse(""+(GeoRiver.START+1200),"8"));
        assertEquals(1200,race.station,6);
        book.depart(race,false,true);
        race.milestones=3;book.milestone(race);
        assertEquals(1800,book.available());
        race.done=true;book.finish(race,true,false,false,"finish",12);
        assertEquals("journey",db.mission);assertEquals(0,db.ms);
        race.start(crew);book.depart(race,false,false);
        int beforeReplay=db.writes;
        race.milestones=1;book.milestone(race);
        book.milestone(race);
        assertEquals(beforeReplay+1,db.writes);
        assertEquals(1800,book.available());
        race.done=true;book.finish(race,false,false,false,"finish",123.4);
        assertEquals(123400,db.ms);
    }
    @Test public void movingBackForSafeResumeDoesNotLogTheSameMarkerTwice()throws Exception{
        Race race=descent();
        db.metres=1200;
        race.startAt(crew,1195);
        book.depart(race,false,true);
        race.milestones=2;book.milestone(race);
        assertEquals(0,db.writes);
        race.milestones=3;book.milestone(race);
        assertEquals(1,db.writes);
    }
    @Test public void atlasDemosAndInvalidMarkersAreNotSaves()throws Exception{
        Race race=descent();race.startAt(crew,3300);
        book.depart(race,false,false);
        race.milestones=6;book.milestone(race);
        race.start(crew);book.depart(race,true,false);
        race.milestones=1;book.milestone(race);
        assertEquals(0,db.writes);
        for(int m:new int[]{-600,1300,51000}){db.metres=m;assertEquals(0,book.available());}
        db.metres=50400;assertEquals(50400,book.available());
    }
    @Test public void landingsFailedMillAndTrainingRemainDistinct()throws Exception{
        Race day=Race.course(data("yushut"),TreeGapTest.inventory(),1,null);
        day.trip.camp=true;book.landing(day,true);assertEquals(0,db.writes);
        book.landing(day,false);assertEquals("day1",db.mission);
        Race mill=Race.course(data("yushut"),TreeGapTest.inventory(),4,null);
        mill.done=true;
        book.finish(mill,true,false,false,"mill",60);assertEquals(1,db.writes);
        mill.mill.passed=true;
        book.finish(mill,true,false,false,"mill",60);assertEquals("practice",db.mission);
        assertEquals(0,db.ms);
    }
}
