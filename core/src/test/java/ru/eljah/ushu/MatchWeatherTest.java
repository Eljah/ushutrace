package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Snapshot;
import static org.junit.Assert.*;

public class MatchWeatherTest {
    @Test public void heatSelectionUsesSunlightAndKeepsTheSavedWeatherFormat(){
        MatchWeather sky=new MatchWeather(1234,Weather.read("hot",null));
        assertEquals(Weather.SUN,sky.weather());
        assertTrue(sky.hot());
        Snapshot saved=new Snapshot();
        sky.snapshot(saved);
        MatchWeather restored=new MatchWeather(5,Weather.FOG);
        Snapshot input=new Snapshot(saved.encode());
        restored.snapshot(input);
        input.end();
        assertEquals(Weather.HOT,restored.choice());
        for(int tick=1;tick<12*3600;tick++)restored.tick();
        assertEquals(Weather.HOT,restored.choice());
        restored.set(restored.choice().next());
        assertEquals(Weather.CLOUD,restored.weather());
        assertFalse(restored.hot());
        restored.set(Weather.SUN.next());
        assertTrue(restored.hot());
        restored.set(Weather.SUN);
        assertFalse(restored.hot());
        assertEquals(Weather.SUN,restored.choice());
    }

    @Test public void replayAndDurationAreIndependentOfHowManyPeopleAct(){
        MatchWeather a=new MatchWeather(77),b=new MatchWeather(77);
        int changes=0,since=0,seen=0;
        for(int i=0;i<5_000_000;i++){
            Weather prev=a.weather();
            boolean hot=a.hot();
            a.tick();
            b.tick();
            assertSame(a.weather(),b.weather());
            assertEquals(a.hot(),b.hot());
            since++;
            seen|=a.hot()?16:1<<a.weather().ordinal();
            if(prev==a.weather()&&hot==a.hot())continue;
            assertTrue(since>=12*3600);
            assertEquals(0,since%(3*3600));
            assertFalse(a.hot()&&a.weather()!=Weather.SUN);
            if(hot||prev==Weather.SUN)assertTrue(a.weather()==Weather.SUN||a.weather()==Weather.CLOUD);
            if(prev==Weather.RAIN||prev==Weather.FOG)assertNotEquals(Weather.SUN,a.weather());
            if(prev==Weather.CLOUD)assertFalse(a.hot());
            changes++;
            since=0;
        }
        assertEquals(31,seen);
        assertTrue(changes>=20);
    }

    @Test public void manualChangeStartsAnotherDwell(){
        MatchWeather weather=new MatchWeather(1234,Weather.SUN);
        for(int i=0;i<11*3600;i++)weather.tick();
        weather.set(Weather.RAIN);
        for(int i=1;i<12*3600;i++){
            weather.tick();
            assertSame(Weather.RAIN,weather.weather());
            assertFalse(weather.hot());
        }
    }
}
