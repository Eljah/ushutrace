package ru.eljah.ushu.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class HeadsetTest {
    private static final class Route implements Microphone {
        int checks;
        boolean headphones,failed;
        public boolean headphones(){
            checks++;
            if(failed)throw new SecurityException("route unavailable");
            return headphones;
        }
        public void start(Listener l){fail("A route query must never start capture");}
        public void stop(){fail("A route query must never stop capture");}
    }

    @Test public void unknownRouteAndLostAccessRevertToEchoProtection(){
        Route mic=new Route();
        Headset h=new Headset(94);
        assertEquals(Headset.AUTO,h.mode());
        h.update(mic,false,0);
        assertEquals(0,mic.checks);
        assertTrue(h.play(true,false));
        assertFalse(h.play(true,true));
        mic.headphones=true;
        h.update(mic,true,1);
        assertTrue(h.play(true,true));
        h.update(mic,true,1.05);
        assertEquals(1,mic.checks);
        mic.headphones=false;
        h.update(mic,true,1.45);
        assertFalse(h.play(true,true));
        mic.headphones=true;
        h.update(mic,true,2);
        assertTrue(h.play(true,true));
        mic.failed=true;
        h.update(mic,true,2.5);
        assertFalse(h.play(true,true));
        assertTrue(h.play(true,false));
    }

    @Test public void bothOverridesSurviveReloadAndNeverUnmuteMasterSound(){
        Route mic=new Route();
        Headset h=new Headset(Headset.AUTO);
        h.cycle();
        h=new Headset(h.mode());
        assertEquals(Headset.ON,h.mode());
        h.update(mic,true,0);
        assertTrue(h.play(true,true));
        assertFalse(h.play(false,true));
        assertFalse(h.play(false,false));
        h.cycle();
        h=new Headset(h.mode());
        mic.headphones=true;
        h.update(mic,true,1);
        assertEquals(Headset.OFF,h.mode());
        assertFalse(h.play(true,true));
        assertTrue(h.play(true,false));
        assertEquals(0,mic.checks);
        h.cycle();
        assertEquals(Headset.AUTO,h.mode());
        h.update(mic,true,1.1);
        assertTrue(h.play(true,true));
        assertFalse(h.play(false,true));
        h.update(mic,false,1.15);
        assertFalse(h.simultaneous());
        mic.headphones=false;
        h.update(mic,true,1.16);
        assertFalse(h.play(true,true));
    }

    @Test public void bluetoothByItselfDoesNotMeanHeadphones(){
        assertTrue(Headset.named("Default - USB Headset"));
        assertTrue(Headset.named("OpenAL Soft on Наушники (Realtek)"));
        assertTrue(Headset.named("AirPods Pro"));
        assertTrue(Headset.named("Наушники с микрофоном"));
        assertFalse(Headset.named("Speakers and headphones"));
        assertFalse(Headset.named("Динамики/наушники"));
        assertFalse(Headset.named("Bluetooth A2DP"));
        assertFalse(Headset.named(null));
        assertFalse(Headset.named("Default"));
    }
}
