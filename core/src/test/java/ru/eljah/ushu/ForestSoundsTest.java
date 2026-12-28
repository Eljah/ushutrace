package ru.eljah.ushu;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;
import static ru.eljah.ushu.ShoreLife.*;

public class ForestSoundsTest {
    private static final class Track {
        int starts,pauses,stops,disposed;
        float gain,pan;
        boolean looping;
        <T> T clip(Class<T> type){
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(o,m,args)->{
                switch(m.getName()){
                    case "play":
                        starts++;
                        if(type==Sound.class){
                            gain=(float)args[0];
                            pan=(float)args[2];
                            return 9L;
                        }
                        break;
                    case "setPan":
                        assertEquals(9L,args[0]);
                        pan=(float)args[1];
                        gain=(float)args[2];
                        break;
                    case "setVolume": gain=(float)args[0];break;
                    case "setLooping": looping=(boolean)args[0];break;
                    case "pause": pauses++;break;
                    case "stop": stops++;break;
                    case "dispose": disposed++;break;
                }
                return null;
            }));
        }
    }

    private final ShoreLife life=new ShoreLife();
    private final Race race=new Race();
    private final Track song=new Track(),squirrel=new Track(),beaver=new Track(),raven=new Track(),drum=new Track();
    private final ForestSounds forest=new ForestSounds(song.clip(Music.class),squirrel.clip(Sound.class),
        beaver.clip(Sound.class),raven.clip(Sound.class),drum.clip(Sound.class));

    private Animal at(int species,int metre,double screenX){
        Animal a=new Animal(species,metre,new BankProfile(race.river,metre,1),.25,null);
        a.x=race.boat.x+4;a.y=race.boat.y;a.height=1;
        a.screenX=screenX;
        return life.at[metre]=a;
    }
    private void frame(double time,Weather weather,Animal... painted){
        race.time=time;
        for(Animal a:painted)a.painted=time;
        forest.update(race,weather,life,1000);
    }

    @Test public void offScreenSongHasGapsAndFadesOutWithSunshine(){
        for(Weather weather:new Weather[]{Weather.FOG,Weather.RAIN,Weather.CLOUD})
            frame(race.time+.3,weather);
        assertEquals(0,song.starts);
        assertTrue(song.looping);
        for(int i=0;i<300;i++){
            float before=song.gain;
            frame(1+.1*i,Weather.SUN);
            assertTrue(Math.abs(song.gain-before)<.009);
            assertTrue(song.gain>=0&&song.gain<.1);
            if(i==15)assertTrue(song.gain>.05);
            if(song.starts==2&&song.gain>.08)break;
        }
        assertEquals(2,song.starts);
        assertEquals(1,song.pauses);
        float before=song.gain;
        frame(race.time+.1,Weather.CLOUD);
        assertTrue(song.gain>0&&song.gain<before);
        for(int i=0;i<12;i++)frame(race.time+.1,Weather.RAIN);
        assertEquals(0,song.gain,0);
        assertEquals(2,song.pauses);
    }

    @Test public void callFollowsScreenAndDistanceAndDoesNotRepeatOnPause(){
        Animal bird=at(RAVEN,1,100);
        bird.startled=0;
        frame(0,Weather.SUN,bird);
        assertEquals(1,raven.starts);
        assertTrue(raven.pan<-.5);
        float near=raven.gain;
        bird.x+=14;
        bird.screenX=900;
        frame(.1,Weather.SUN,bird);
        assertTrue(raven.pan>.5);
        assertTrue(raven.gain<near*.4);
        forest.pause();
        forest.pause();
        assertEquals(1,raven.stops);
        assertEquals(1,song.pauses);
        frame(.2,Weather.SUN,bird);
        assertEquals(1,raven.starts);
        assertEquals(2,song.starts);
        frame(0,Weather.SUN,bird);
        assertEquals(2,raven.starts);
        forest.dispose();
        assertEquals(1,song.disposed);
        assertEquals(1,raven.disposed);
    }

    @Test public void departureDrummingAndTailSlapAreTiedToVisibleActions(){
        Animal red=at(SQUIRREL,1,500),diver=at(BEAVER,2,750),bird=at(WOODPECKER,3,220);
        red.startled=diver.startled=.2;
        diver.splash=1.05;
        frame(.1,Weather.FOG,red,diver);
        assertEquals(0,squirrel.starts);
        frame(.22,Weather.FOG,red,diver);
        assertEquals(1,squirrel.starts);
        assertEquals(0,squirrel.pan,0);
        assertEquals(0,beaver.starts);
        frame(1,Weather.FOG,diver);
        assertEquals(0,beaver.starts);
        // The tail disappears below the surface on the frame of contact.
        frame(1.07,Weather.FOG);
        assertEquals(1,beaver.starts);
        assertTrue(beaver.pan>0);
        for(int i=0;i<500;i++){
            int before=drum.starts;
            frame(1.1+i*.02,Weather.FOG,red,diver,bird);
            if(drum.starts>before)assertEquals(2,bird.pose(race.time));
        }
        assertEquals(1,drum.starts);
        assertEquals(1,squirrel.starts);
        assertEquals(1,beaver.starts);
        assertEquals(0,song.starts);
    }

    @Test public void silentOrMissedEncountersStaySilent(){
        Animal hidden=at(SQUIRREL,1,600),far=at(RAVEN,2,100),offscreen=at(BEAVER,3,1200);
        hidden.startled=far.startled=offscreen.splash=0;
        far.x=race.boat.x+26;
        frame(0,Weather.CLOUD,far,offscreen);
        frame(1,Weather.CLOUD,hidden,far,offscreen);
        assertEquals(0,squirrel.starts+beaver.starts+raven.starts);
        ForestSounds unavailable=new ForestSounds(null,null,null,null,null);
        unavailable.update(race,Weather.SUN,life,1000);
        unavailable.dispose();
    }
}
