package ru.eljah.ushu.voice;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real endpoint on fake PCM. Old callbacks must never produce a stroke. */
public class PhraseVoiceTest {
    private static final String[] TEAM = {"Гөлназ", "Зилә", "Глеб", "Аня", "Аида", "Ләйсән"};
    private static final class Mic implements Microphone {
        Listener sink;
        public void start(Listener l) { sink=l; }
        public void stop() { sink=null; }
        void say() {
            short[] data=new short[24000];
            for(int i=3200;i<18000;i++) data[i]=(short)(5000*Math.sin(i*.13));
            sink.samples(data,data.length);
        }
        void say(int rms, int frames) {
            short[] data=new short[160*(50+frames+24)];
            for(int i=160*50;i<160*(50+frames);i++) data[i]=(short)((i&1)==0?rms:-rms);
            sink.samples(data,data.length);
        }
    }
    private static final class Engine implements PhraseEngine {
        Callback callback;
        boolean running, broken;
        public void start() {running=true;}
        public boolean ready() {return running && !broken;}
        public boolean failed() {return broken;}
        public void stop() {running=false;}
        public void submit(short[] pcm,int length,Callback done) {
            assertTrue(running);
            assertTrue(length>10000 && length<=pcm.length);
            callback=done;
        }
    }
    private final Mic mic = new Mic();
    private final Engine engine = new Engine();
    private final Voice voice = new Voice(mic,null);
    private static double[] scores(int id) {
        double[] z=new double[26];
        Arrays.fill(z,-11);
        z[id]=-1;
        return z;
    }

    private int replay(double[] z) {
        mic.say();
        assertEquals(-1,voice.update());
        engine.callback.scores(z);
        int id=voice.update();
        assertEquals(-1,voice.update());
        return id;
    }

    @Test public void freshInstallNoEnrollment() {
        voice.useEngine(engine,6);
        voice.setNames(TEAM);
        assertFalse(engine.running);
        assertNull(mic.sink);
        assertEquals(0,voice.count());
        voice.listen();
        assertTrue(voice.listening());
        for(int canonical=18;canonical<24;canonical++)
            assertEquals(canonical-6,replay(scores(canonical)));
        assertEquals(-1,replay(scores(0)));
        assertEquals(-1,replay(scores(24)));
        double[] unclear=scores(20);
        unclear[19]=-2.99;
        assertEquals(-1,replay(unclear));
        assertEquals(14,voice.candidate());
        assertEquals(13,voice.runnerUp());
        assertFalse(voice.accepted());
        unclear[19]=-4;
        unclear[20]=-3.01;
        assertEquals(-1,replay(unclear));
        voice.stop();
        assertFalse(engine.running);
        assertNull(mic.sink);
        assertEquals(-1,voice.candidate());
    }

    @Test public void useOnlySeatedCrew() {
        voice.useEngine(engine,18);
        voice.setNames(TEAM);
        voice.listen();
        for(int i=0;i<18;i++){
            String label=voice.label(i).toLowerCase(java.util.Locale.ROOT);
            int pos=0;
            while(pos<24 && !PhraseEngine.phrase(pos).equals(label)) pos++;
            assertTrue(pos<24);
            assertEquals(i,replay(scores(pos)));
        }
        assertEquals(-1,replay(scores(2))); // Bulat is not seated.
        double[] z=scores(2);
        z[5]=-2;
        assertEquals(7,replay(z)); // Anya in slot four
        z[5]=Double.NaN;
        assertEquals(-1,replay(z));
    }

    @Test public void permissionFailureAndCancellation() {
        voice.useEngine(engine,6);
        voice.listen();
        mic.sink.error("denied");
        assertEquals(-1,voice.update());
        assertEquals("denied",voice.status());
        assertNull(mic.sink);
        voice.listen();
        mic.say();
        assertEquals(-1,voice.update());
        PhraseEngine.Callback stale=engine.callback;
        voice.mode(18);
        assertFalse(voice.active());
        voice.listen();
        mic.say();
        assertEquals(-1,voice.update());
        stale.scores(scores(20));
        assertEquals(-1,voice.update());
        engine.callback.scores(scores(18));
        assertEquals(12,voice.update());
        engine.broken=true;
        assertEquals(-1,voice.update());
        assertNull(mic.sink);
        assertFalse(engine.running);
        voice.mode(0);
        voice.listen();
        assertNull(mic.sink);
        voice.train(0);
        assertFalse(engine.running);
        assertNotNull(mic.sink);
        voice.stop();
    }

    @Test public void dynamicsBelongToDeliveredCommandEvenWithQueuedAudioAndRejections() {
        voice.useEngine(engine,18);
        voice.setNames(TEAM);
        voice.listen();
        assertEquals(0,voice.phraseSeconds(),0);
        assertEquals(1,voice.strokeSpeed(),0);
        mic.say(150,50);
        assertEquals(-1,voice.update());
        PhraseEngine.Callback first=engine.callback;
        mic.say(18000,80); // queued before the first recognition completes
        assertEquals(-1,voice.update());
        assertEquals(0,voice.phraseSeconds(),0);
        first.scores(scores(20));
        assertEquals(14,voice.update());
        assertEquals(.5,voice.phraseSeconds(),1e-9);
        assertEquals(.65,voice.strokeSpeed(),1e-9);
        assertEquals(-1,voice.update());
        assertNotSame(first,engine.callback);
        engine.callback.scores(scores(24)); // not an active command
        assertEquals(-1,voice.update());
        assertEquals(.5,voice.phraseSeconds(),1e-9);
        assertEquals(.65,voice.strokeSpeed(),1e-9);
        mic.say(18000,80);
        assertEquals(-1,voice.update());
        engine.callback.scores(scores(19));
        assertEquals(13,voice.update());
        assertEquals(.8,voice.phraseSeconds(),1e-9);
        assertEquals(1.35,voice.strokeSpeed(),1e-9);
        mic.say(500,50);
        assertEquals(-1,voice.update());
        voice.stop();
        engine.callback.scores(scores(19));
        assertEquals(-1,voice.update());
        assertEquals(0,voice.phraseSeconds(),0);
        assertEquals(1,voice.strokeSpeed(),0);
    }
}
