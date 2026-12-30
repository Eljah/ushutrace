package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.Snapshot;

public class ThreeDaysTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private Fleet start()throws Exception{
        Crew c=new Crew(0);c.choose(3,8);
        Fleet f=new Fleet(Fleet.RIVER,1,c,asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),null,true,Weather.RAIN,51);
        f.startTour();
        return f;
    }
    private Fleet resume(String text)throws Exception{
        FleetSave.Saved restored=new FleetSave.Saved(text,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"));
        assertTrue(restored.automatic);
        return restored.fleet;
    }
    private void same(Fleet f,Fleet other){
        assertEquals(f.tick,other.tick);
        assertEquals(f.collisions,other.collisions);
        for(int i=0;i<f.races.length;i++){
            assertArrayEquals(f.crews[i].seats,other.crews[i].seats);
            Race r=f.races[i],t=other.races[i];
            assertEquals(r.station,t.station,1e-9);
            assertEquals(r.boat.yaw,t.boat.yaw,1e-10);
            assertEquals(r.boat.damage.beam(),t.boat.damage.beam(),1e-9);
            assertEquals(f.tour.score(i),other.tour.score(i));
            for(int j=0;j<6;j++){
                assertEquals(f.orders[i].life(j).action(),other.orders[i].life(j).action());
                assertEquals(f.orders[i].life(j).remaining(),other.orders[i].life(j).remaining());
                assertEquals(f.orders[i].experience(j),other.orders[i].experience(j),0);
            }
        }
    }
    @Test public void snapshotOfRealStrokesWeatherAndWaitingGestureContinuesExactly()throws Exception{
        Fleet f=start();
        for(int j=0;j<34*60+7;j++)f.step(true);
        f.races[0].gesture(3,new double[]{.7,.9,.8},new double[]{.6,0,-.8},3,.8);
        f.duck(0);
        String text=FleetSave.encode(f,true);
        Fleet g=resume(text);
        same(f,g);
        assertEquals(text.length(),FleetSave.encode(g,true).length());
        for(int j=0;j<720;j++){
            f.step(true);g.step(true);
            if(j%30==0)same(f,g);
        }
        same(f,g);
        try{resume(text.substring(0,text.length()-16));fail("truncated");}catch(IllegalArgumentException expected){}
        try{new Snapshot(text.substring(0,40)+"!!"+text.substring(42));fail("corrupt");}catch(IllegalArgumentException expected){}
    }

    @Test public void lastLunchAndBothNightsPreserveTheShipAndCrew()throws Exception{
        Fleet f=start();
        for(int d=0;d<3;d++){
            Race r=f.races[0];
            int at=ThreeDays.LAST_MEAL[d];
            r.boat.reset(r.station=at-GeoRiver.START+6,0);
            f.step(false);
            assertEquals(1+d,f.tour.missed[0]);
            assertTrue(r.station<at-GeoRiver.START);
            int site=ShoreSites.next(at);
            assertEquals(at,Math.abs(site));
            double s=at-GeoRiver.START;
            double coast=site<0?r.river.left(s)+2.7:r.river.right(s)-2.7;
            r.boat.reset(r.station=s,coast-r.river.center(s));
            r.boat.vx=r.boat.vy=0;
            f.step(false);
            assertTrue(f.stops[0].meal());
            f.stops[0].toggle(f,0);
            for(int t=0;t<27&&!f.ashore(0);t++)f.step(false);
            assertTrue("lunch day "+d,f.ashore(0));
            assertTrue(f.stops[0].eating());
            for(int t=0;t<45;t++)f.step(false);
            f=resume(FleetSave.encode(f,true));r=f.races[0];
            int score=f.tour.score(0);
            int seconds=f.stops[0].seconds();
            for(int t=0;t<=seconds*60&&f.ashore(0);t++)f.step(false);
            assertTrue(f.stops[0].ate());
            assertEquals(d+1,f.tour.meals[0]);
            assertEquals(f.tour.elapsed[0]-(d+1)*3600,f.tour.score(0));
            assertTrue(f.tour.score(0)>=score-45);
            if(d==2)break;
            int n=d==0?0:RouteSites.FIRST_FEST;
            s=RouteSites.at(n)-GeoRiver.START;
            r.boat.reset(r.station=s,RouteSites.edge(r.river,n)+2.7-r.river.center(s));
            r.boat.vx=r.boat.vy=0;
            for(int t=0;t<27&&!f.night(0);t++)f.step(false);
            assertTrue("night "+d,f.night(0));
            assertEquals(0,f.campOwner(n));
            assertEquals(RouteSites.PADS[n],f.tour.berth[0][d]);
            int points=f.tour.score(0);
            f=resume(FleetSave.encode(f,true));
            assertTrue(f.night(0));
            for(int t=0;t<ThreeDays.NIGHT-1;t++)f.step(false);
            assertEquals(points,f.tour.score(0));
            f.step(false);
            assertEquals(d+1,f.day[0]);
            assertEquals(points+1,f.tour.score(0));
            assertFalse(f.stops[0].ate());
            assertFalse(f.night(0));
            assertEquals(1,f.orders[0].effort(0).reserve(),1e-9);
        }
    }
    @Test public void lateStarterCanTakeTheLeadWhileTheResultIsPending()throws Exception{
        Fleet f=start();
        f.tour.elapsed[0]=40000; f.tour.elapsed[1]=39800;
        f.tour.meals[0]=f.tour.meals[1]=3;
        f.races[0].done=true;
        assertFalse(f.tour.settled(0));
        f.tour.elapsed[1]=40001;
        assertTrue(f.tour.settled(0));
        f.tour.elapsed[1]=39999;
        f.races[1].done=true;
        assertTrue(f.tour.settled(0));
        assertEquals(2,f.rank(0));
    }
    @Test public void elapsedTimeBreaksFinishOrderAndCannotRewardSkippedFood()throws Exception{
        Fleet f=start();
        assertTrue(f.launchAge(1)>=17*60);
        assertEquals(f.launchAge(1),f.tour.elapsed[1]);
        f.tour.elapsed[0]=19200;f.tour.elapsed[1]=19100;
        f.races[0].done=f.races[1].done=true;
        assertEquals(2,f.rank(0));assertEquals(1,f.rank(1));
        f.tour.meal(0);f.tour.meal(0);
        assertEquals(1,f.tour.meals[0]);
        assertEquals(15600,f.tour.score(0));
    }
}
