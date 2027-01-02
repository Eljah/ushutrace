package ru.eljah.ushu.voice;

import org.junit.Test;
import static org.junit.Assert.*;

/** The built-in duck command is a complete phrase and only works near low branches. */
public class DuckVoiceTest {
    private static final class Mic implements Microphone {
        Listener sink;
        public void start(Listener l){sink=l;}
        public void stop(){sink=null;}
        void speak(int pitch,int duration,int gain){
            short[] samples=new short[8000+duration+4100];
            for(int i=0;i<duration;i++){
                double wave=Math.sin(2*Math.PI*i*pitch/16000.);
                samples[8000+i]=(short)(wave*gain*(.7-.3*Math.cos(31.*i/duration)));
            }
            sink.samples(samples,samples.length);
        }
    }
    private static final class Decoder implements PhraseEngine {
        int calls, winner=18;
        public void start(){}
        public void stop(){}
        public boolean ready(){return true;}
        public boolean failed(){return false;}
        public void cancel(){}
        public void submit(short[] pcm,int length,Callback callback){
            calls++;
            double[] scores=new double[CLASSES];
            java.util.Arrays.fill(scores,-10);
            scores[winner]=0;
            callback.scores(scores);
        }
    }
    private final Mic mic=new Mic();
    private final Voice v=new Voice(mic,null);
    private void train(int id,int pitch){
        v.train(id);
        mic.speak(pitch,9800,7000);
        assertEquals(-1,v.update(true));
        assertTrue(v.trained(id));
    }
    @Test public void onlyNearBranchesOrWhileTestingAndWithoutStealingTiedStrokes(){
        train(Voice.DUCK,480);
        assertEquals(1,v.count());
        v.listen();
        mic.speak(480,9800,7000);
        assertEquals(-1,v.update(false));
        mic.speak(2200,9800,7000);
        assertEquals(-1,v.update(true));
        mic.speak(480,9900,6300);
        assertEquals(Voice.DUCK,v.update(true));
        assertEquals(v.meaning(Voice.DUCK),v.displayStatus());
        train(14,480);
        v.listen();
        mic.speak(480,9800,7000);
        assertEquals(14,v.update(true));
        v.clear(Voice.DUCK);
        assertTrue(v.trained(14));
        assertFalse(v.trained(Voice.DUCK));
    }
    @Test public void legacyTemplateCannotInterceptTheBuiltinDecoder(){
        Decoder engine=new Decoder();
        train(Voice.DUCK,480);
        v.useEngine(engine,0);
        for(int mode:new int[]{6,18}){
            v.mode(mode);
            v.listen();
            mic.speak(480,9800,7000);
            assertEquals(-1,v.update(true));
            assertEquals(12,v.update(true));
        }
        assertEquals(2,engine.calls);
    }
    @Test public void tarakOnOpenWaterOrAfterTheBranchesDoesNotBecomeAStroke(){
        Decoder engine=new Decoder();
        engine.winner=41;
        for(int mode:new int[]{6,18}){
            Voice player=new Voice(mic,engine,mode);
            player.listen();
            for(boolean sent:new boolean[]{false,true})for(boolean received:new boolean[]{false,true}){
                mic.speak(480,9800,7000);
                assertEquals(-1,player.update(sent));
                int expected=sent&&received?Voice.DUCK:-1;
                assertEquals(expected,player.update(received));
                assertEquals(expected,player.candidate());
                assertEquals(sent&&received,player.accepted());
                assertTrue(player.listening());
                assertEquals(-1,player.update(true));
            }
            player.dispose();
        }
    }
}
