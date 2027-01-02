package ru.eljah.ushu.voice;

import org.junit.Test;
import static org.junit.Assert.*;

/** The whole command is a local template in every mode, never a model class. */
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
        int calls;
        public void start(){}
        public void stop(){}
        public boolean ready(){return true;}
        public boolean failed(){return false;}
        public void cancel(){}
        public void submit(short[] pcm,int length,Callback callback){
            calls++;
            double[] scores=new double[26];
            java.util.Arrays.fill(scores,-10);
            scores[18]=0;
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
    @Test public void browserAndNativeDecoderReceiveOnlyRemainingCommands(){
        Decoder engine=new Decoder();
        v.useEngine(engine,0);
        train(Voice.DUCK,480);
        train(Voice.REVERSE+7,480);
        v.listen();
        mic.speak(480,9800,7000);
        assertEquals(Voice.REVERSE+7,v.update(true));
        // A personal reverse template wins a tie only in personal mode.
        // The same sound still triggers the duck action in the neural modes.
        for(int mode:new int[]{6,18}){
            v.mode(mode);
            v.listen();
            mic.speak(480,9800,7000);
            assertEquals(Voice.DUCK,v.update(true));
            assertEquals(-1,v.candidate());
            int before=engine.calls;
            mic.speak(2400,9800,7000);
            assertEquals(-1,v.update(true));
            assertEquals(before+1,engine.calls);
            assertEquals(12,v.update(true));
            mic.speak(480,9800,7000);
            assertEquals(-1,v.update(false));
            assertEquals(12,v.update(false));
        }
        assertEquals(4,engine.calls);
    }
}
