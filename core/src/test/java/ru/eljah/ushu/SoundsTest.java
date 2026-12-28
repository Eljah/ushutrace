package ru.eljah.ushu;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import java.lang.reflect.Proxy;
import org.junit.Test;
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
        assertEquals(1,play[0]);assertEquals(0,play[1]);assertTrue(play[2]>0);
        assertTrue(gain[1]>.46&&gain[1]<.70);
        // Close to a trunk, the river layer rises independently of strokes.
        race.boat.reset(345,-4.2);race.station=345;
        for(int k=0;k<60;k++){race.time+=1./60;sound.update(race,true);}
        assertTrue(gain[0]>.09&&gain[0]<.25);
        sound.update(race,false);sound.update(race,false);
        assertEquals(1,play[1]);
        sound.dispose();
    }
}
