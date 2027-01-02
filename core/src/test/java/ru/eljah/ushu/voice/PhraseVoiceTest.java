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
        void packets(int count,int rms) {
            short[] pcm=new short[320]; // One 20 ms AudioWorklet message.
            for(int i=0;i<pcm.length;i++)pcm[i]=(short)((i&1)==0?rms:-rms);
            for(int i=0;i<count;i++)sink.samples(pcm,pcm.length);
        }
    }
    private static final class Engine implements PhraseEngine {
        Callback callback;
        boolean running, broken, warming;
        int loads;
        public void start() {if(!running || broken)loads++; running=true; broken=false;}
        public boolean ready() {return running && !broken && !warming;}
        public boolean failed() {return broken;}
        public void cancel() {}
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
        double[] z=new double[PhraseEngine.CLASSES];
        Arrays.fill(z,-11);
        z[id]=-1;
        return z;
    }

    private int replay(double[] z) {
        mic.say();
        assertEquals(-1,voice.update(true));
        engine.callback.scores(z);
        int id=voice.update(true);
        assertEquals(-1,voice.update(true));
        return id;
    }

    @Test public void bothDictionariesWorkWithoutEnrollmentAndOldPersonalModeMigrates() {
        for(int mode:new int[]{0,6,18}){
            voice.useEngine(engine,mode);
            voice.setNames(TEAM);
            assertEquals(mode==18?18:6,voice.mode());
            voice.listen();
            int enabled=0;
            for(int id=0;id<Voice.COUNT;id++){
                int index=0;
                while(index<PhraseEngine.CLASSES&&!PhraseEngine.phrase(index).equalsIgnoreCase(voice.label(id)))index++;
                assertTrue(voice.label(id),index<PhraseEngine.CLASSES);
                int result=replay(scores(index));
                if(mode!=18&&Voice.target(id)>=0&&Voice.target(id)<6){
                    assertNotEquals(id,result);
                    continue;
                }
                assertEquals(voice.label(id),id,result);
                assertEquals(voice.meaning(id),voice.displayStatus());
                enabled++;
            }
            assertEquals(mode==18?31:13,enabled);
        }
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
        // Excluded classes cannot win. A tie is stable in displayed command order.
        assertEquals(12,replay(scores(0)));
        assertEquals(12,replay(scores(24)));
        double[] unclear=scores(20);
        unclear[19]=-2.99;
        assertEquals(14,replay(unclear));
        assertEquals(14,voice.candidate());
        assertEquals(13,voice.runnerUp());
        assertTrue(voice.accepted());
        unclear[19]=-4;
        unclear[20]=-3.01;
        assertEquals(14,replay(unclear));
        voice.stop();
        assertTrue(engine.running);
        assertNull(mic.sink);
        assertEquals(-1,voice.candidate());
        voice.dispose();
        assertFalse(engine.running);
    }

    @Test public void preloadIsSilentAndSurvivesSwitchesAndTheFirstEarlyCall(){
        voice.useEngine(engine,6);
        voice.setNames(TEAM);
        engine.warming=true;
        voice.preload();
        assertNull(mic.sink);
        assertEquals(1,engine.loads);
        voice.listen();
        mic.say();
        assertEquals(-1,voice.update());
        assertNull(engine.callback);
        engine.warming=false;
        assertEquals(-1,voice.update());
        engine.callback.scores(scores(18));
        assertEquals(12,voice.update());
        voice.stop();
        assertNull(mic.sink);
        voice.mode(18);
        voice.listen();
        assertEquals(0,replay(scores(16)));
        assertEquals(1,engine.loads);
        voice.dispose();
        assertFalse(engine.running);
        assertNull(mic.sink);
    }

    @Test public void stalledFramesDuringSilenceKeepListeningWithoutAWarning() {
        voice.useEngine(engine,6);
        voice.listen();
        Microphone.Listener open=mic.sink;
        mic.packets(201,0);
        assertEquals(-1,voice.update());
        assertSame(open,mic.sink);
        assertEquals("Слушаю",voice.status());
        assertEquals(12,replay(scores(18)));
    }

    @Test public void delayedModelWarmupLeavesTheLoadingMessageAfterAQueueReset() {
        voice.useEngine(engine,6);
        engine.warming=true;
        voice.listen();
        mic.packets(201,0);
        assertEquals(-1,voice.update());
        assertEquals("Загружаю модель…",voice.status());
        engine.warming=false;
        assertEquals(-1,voice.update());
        assertEquals("Слушаю",voice.status());
        assertEquals(12,replay(scores(18)));
    }

    @Test public void overrunDropsOldAudioAndClippedTailThenAcceptsTheNextPhrase() {
        voice.useEngine(engine,6);
        voice.listen();
        mic.say();
        mic.packets(150,3000);
        assertEquals(-1,voice.update());
        assertTrue(voice.listening());
        assertNull(engine.callback);
        assertEquals("Звук прервался. Повтори команду",voice.status());
        mic.packets(22,3000); // Suffix of the interrupted command.
        mic.packets(70,0);
        assertEquals(-1,voice.update());
        assertNull(engine.callback);
        assertEquals("Слушаю",voice.status());
        assertEquals(14,replay(scores(20)));
    }

    @Test public void overrunCancelsTheOldAnswerEvenIfItArrivesDuringANewCall() {
        voice.useEngine(engine,6);
        voice.listen();
        mic.say();
        assertEquals(-1,voice.update());
        PhraseEngine.Callback stale=engine.callback;
        mic.packets(215,0);
        stale.scores(scores(18));
        assertEquals(-1,voice.update());
        assertTrue(voice.listening());
        mic.say();
        assertEquals(-1,voice.update());
        assertNotSame(stale,engine.callback);
        stale.scores(scores(18));
        stale.failed();
        assertEquals(-1,voice.update());
        engine.callback.scores(scores(20));
        assertEquals(14,voice.update());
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
        assertEquals(0,replay(scores(2))); // Bulat is not seated, so use the first tied seat.
        double[] z=scores(2);
        z[5]=-2;
        assertEquals(7,replay(z)); // Anya in slot four
        z[5]=Double.NaN;
        assertEquals(-1,replay(z));
        assertFalse(voice.active());
        assertEquals("Не удалось загрузить модель",voice.status());
    }

    @Test public void ignoreBriefNoiseAndDispatchSustainedCallOnce(){
        voice.useEngine(engine,6);
        voice.listen();
        assertEquals(12,replay(scores(18)));
        String previous=voice.status();
        PhraseEngine.Callback first=engine.callback;
        mic.say(3000,17);
        assertEquals(-1,voice.update());
        assertEquals(12,voice.candidate());
        assertEquals(previous,voice.status());
        mic.say(3000,277);
        assertEquals(-1,voice.update());
        assertNotSame(first,engine.callback);
        engine.callback.scores(scores(20));
        assertEquals(14,voice.update());
        assertEquals(2.77,voice.phraseSeconds(),1e-9);
        assertEquals(-1,voice.update());
        assertEquals(12,replay(scores(18)));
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

    @Test public void dynamicsBelongToDeliveredCommandEvenWithQueuedAudioAndExcludedNames() {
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
        assertEquals(20*Math.log10(150/32768.),voice.phraseDbfs(),1e-9);
        assertEquals(-1,voice.update());
        assertNotSame(first,engine.callback);
        engine.callback.scores(scores(24)); // not an active command
        assertEquals(0,voice.update());
        assertEquals(.8,voice.phraseSeconds(),1e-9);
        assertEquals(1.35,voice.strokeSpeed(),1e-9);
        assertEquals(20*Math.log10(18000/32768.),voice.phraseDbfs(),1e-9);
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
        assertEquals(0,voice.phraseDbfs(),0);
        assertEquals(1,voice.strokeSpeed(),0);
    }
}
