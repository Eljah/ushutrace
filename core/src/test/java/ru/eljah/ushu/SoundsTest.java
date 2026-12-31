package ru.eljah.ushu;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import static org.junit.Assert.*;

public class SoundsTest {
    @Test public void actualStrokeLayersAboveLoopWithoutInterruptingIt() throws Exception{
        final int[] play={0,0,0};
        final float[] gain=new float[2];
        Music loop=(Music)Proxy.newProxyInstance(Music.class.getClassLoader(),new Class<?>[]{Music.class},(o,m,a)->{
            if("play".equals(m.getName()))play[0]++;
            if("pause".equals(m.getName())||"stop".equals(m.getName()))play[1]++;
            if("setVolume".equals(m.getName()))gain[0]=(float)a[0];
            return null;
        });
        Sound hit=(Sound)Proxy.newProxyInstance(Sound.class.getClassLoader(),new Class<?>[]{Sound.class},(o,m,a)->{
            if("play".equals(m.getName())){play[2]++;gain[1]=(float)a[0];}
            return 1L;
        });
        Race race=new Race(MappedCourseTest.open(BendCourse.ORIGIN),TreeGapTest.inventory());
        Sounds sound=new Sounds(loop,hit,null);
        sound.update(race,true);
        assertEquals(.08,gain[0],1e-6);
        float previous=gain[0];
        race.command(8,false);
        for(int k=0;k<60;k++){
            race.step(1./60);
            sound.update(race,true);
            assertTrue(gain[0]>=previous-.001);
            previous=gain[0];
        }
        assertEquals(1,play[0]);assertEquals(0,play[1]);assertEquals(1,play[2]);
        assertTrue(gain[1]>.46&&gain[1]<.70);
        // Close to a trunk, the river layer rises independently of strokes.
        race.boat.reset(345,-4.2);race.station=345;
        for(int k=0;k<60;k++){race.time+=1./60;sound.update(race,true);}
        assertTrue(gain[0]>.09&&gain[0]<.25);
        sound.update(race,false);sound.update(race,false);
        assertEquals(1,play[1]);
        sound.dispose();
    }

    private static final class Track {
        int starts,stops;
        float gain,pan;
        final Sound clip=(Sound)Proxy.newProxyInstance(Sound.class.getClassLoader(),
                new Class<?>[]{Sound.class},(o,m,args)->{
            if("stop".equals(m.getName()))stops++;
            if("play".equals(m.getName())){
                gain=(float)args[0];pan=(float)args[2];
                return (long)++starts;
            }
            return null;
        });
    }
    private static Fleet fleet(int bots)throws Exception{
        return new Fleet(Fleet.BENDS,bots,new Crew(0),
                Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                null,TreeGapTest.inventory(),null,null);
    }

    @Test public void brushesOnlySoundOnFreshContactAndNeverRepeatWhilePinned()throws Exception{
        Fleet f=fleet(1);
        Race r=f.races[0];
        Brush brush=f.orders[0].brush;
        Track branches=new Track(),shore=new Track();
        Sounds mixer=new Sounds(null,null,shore.clip,null,branches.clip);
        mixer.update(r,true);
        brush.site=0;
        r.time=.2;
        mixer.update(r,true);
        assertEquals(0,branches.starts);
        brush.hit=1;
        r.time=.5;
        mixer.update(r,true);
        assertEquals(1,branches.starts);
        assertTrue(branches.pan<0);
        brush.hit|=2;
        for(int i=0;i<240;i++){
            r.time+=1./60;
            mixer.update(r,true);
        }
        assertEquals(1,branches.starts);
        brush.hit|=8;
        mixer.update(r,true);
        assertEquals(2,branches.starts);
        assertTrue(branches.pan>0);
        mixer.update(r,false);
        assertEquals(1,branches.stops);
        brush.hit=63;
        r.time+=3;
        mixer.update(r,true);
        mixer.update(r,true);
        assertEquals(2,branches.starts);
        // Slow frame: all six are already in the next curtain.
        brush.site=1;
        r.time+=30;
        mixer.update(r,true);
        assertEquals(3,branches.starts);
        assertEquals(0,branches.pan,1e-6);
        assertEquals(0,shore.starts);
        mixer.dispose();
    }

    @Test public void nearbyBranchHitsFadeAndStayBoundedInAFullFleet()throws Exception{
        Fleet f=fleet(7);
        Race r=f.races[0];
        Boat b=f.races[1].boat;
        Track branches=new Track();
        Sounds mixer=new Sounds(null,null,null,null,branches.clip);
        mixer.update(r,true);
        for(int i=0;i<3;i++){
            double d=new double[]{-6,18,26}[i];
            b.x=r.boat.x+d*Math.cos(r.boat.yaw);
            b.y=r.boat.y-d*Math.sin(r.boat.yaw);
            f.orders[1].brush.site=0;
            f.orders[1].brush.hit|=1<<i;
            r.time+=.5;
            mixer.update(r,true);
            if(i<2){
                assertEquals(.44*.37*(1-Math.abs(d)/24),branches.gain,.0001);
                assertEquals(.86*Math.signum(d),branches.pan,.0001);
            }
        }
        assertEquals(2,branches.starts);
        for(Race crew:f.races){
            crew.boat.x=r.boat.x;
            crew.boat.y=r.boat.y;
            f.orders[crew.slot].brush.site=1;
            f.orders[crew.slot].brush.hit=63;
        }
        r.time+=.5;
        mixer.update(r,true);
        assertEquals(4,branches.starts);
        assertEquals(.22,branches.gain,.0001);
        mixer.dispose();
    }
    // Fixed, deep water lets us vary only the distance and bearing of an actual drive.
    private static void dip(Boat listener,Boat b,double side){
        b.x=listener.x+side*Math.cos(listener.yaw);
        b.y=listener.y-side*Math.sin(listener.yaw);
        b.surface((x,y,s,w)->w.depth=2);
        for(int seat=0;seat<6;seat++)assertTrue(b.stroke(seat,false));
        b.rehearse(.15);
    }

    @Test public void sameStrokeFadesLinearlyAndTracksTheOtherCrew()throws Exception{
        Fleet f=fleet(1);
        Race r=f.races[0];
        Boat b=f.races[1].boat;
        Track strokes=new Track();
        Sounds mixer=new Sounds(null,strokes.clip,null);
        mixer.update(r,true);
        for(int i=0;i<3;i++){
            double d=new double[]{-6,18,26}[i];
            dip(r.boat,b,d);
            r.time+=.15;
            mixer.update(r,true);
            if(i<2){
                assertEquals(.44*.686*(1-Math.abs(d)/24),strokes.gain,.0001);
                assertEquals(.86*Math.signum(d),strokes.pan,.0001);
            }
            b.rehearse(1);
            r.time+=1;
            mixer.update(r,true);
        }
        assertEquals(2,strokes.starts);
        f.races[1].done=true;
        dip(r.boat,b,-6);
        mixer.update(r,true);
        assertEquals(2,strokes.starts);
    }

    @Test public void eightCrewsMixAsTwoVoicesAndNeverReplayAfterPause()throws Exception{
        Fleet f=fleet(7);
        Race r=f.races[0];
        Track strokes=new Track(),shore=new Track();
        Sounds mixer=new Sounds(null,strokes.clip,shore.clip);
        mixer.update(r,true);
        for(Race team:f.races)dip(r.boat,team.boat,team.slot*2.9);
        r.time=.15;
        mixer.update(r,true);
        assertEquals(2,strokes.starts);
        assertEquals(.34,strokes.gain,.0001);
        // Several close contacts and sliding along a bank are separate from rowing.
        f.collisions=10;
        f.races[1].boat.contacts++;
        mixer.update(r,true);
        assertEquals(0,shore.starts);
        r.boat.contacts++;
        for(int t=0;t<15;t++){r.time+=1./60;mixer.update(r,true);}
        assertEquals(1,shore.starts);
        assertEquals(2,strokes.starts);
        mixer.update(r,false);
        mixer.update(r,false);
        assertEquals(1,strokes.stops);
        assertEquals(1,shore.stops);
        mixer.update(r,true);
        r.time+=.25;
        mixer.update(r,true);
        assertEquals(2,strokes.starts);
        assertEquals(1,shore.starts);
    }

    @Test public void rollingOverAShoalDoesNotRetriggerTheSameDrive(){
        Race r=new Race();
        Track strokes=new Track();
        Sounds mixer=new Sounds(null,strokes.clip,null);
        mixer.update(r,true);
        dip(r.boat,r.boat,0);
        for(int i=0;i<3;i++){
            r.boat.z=i==1?.5:0;
            r.time+=.15;
            mixer.update(r,true);
        }
        assertEquals(1,strokes.starts);
        r.boat.rehearse(1);
        r.time+=1;
        mixer.update(r,true);
        dip(r.boat,r.boat,0);
        mixer.update(r,true);
        assertEquals(2,strokes.starts);
    }
}
