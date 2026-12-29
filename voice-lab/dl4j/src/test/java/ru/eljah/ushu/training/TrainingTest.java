package ru.eljah.ushu.training;

import java.nio.file.*;
import java.util.*;
import org.junit.*;
import ru.eljah.ushu.voice.CommandFeatures;
import ru.eljah.ushu.voice.GruClassifier;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TrainingTest {
    @Rule public TemporaryFolder scratch = new TemporaryFolder();

    @Test public void finiteDifferencesCoverBothGruLayersAndBiases() {
        var net = new Gru(4,3,42);
        Random rng = new Random(11);
        float[][] x = new float[7][80];
        for (float[] frame:x) for (int i=0;i<frame.length;i++) frame[i]=rng.nextFloat()-.5f;
        int[] labels = {2,0};
        net.run(x,labels,false);
        var analytic = net.params.stream().map(p->p.g.clone()).toList();
        float step=.005f;
        for (int i=0; i<net.params.size(); i++) {
            float[] w=net.params.get(i).w;
            for (int block=0;block<3;block++) {
                int j=block*w.length/3;
                float value=w[j];
                w[j]=value+step;
                double up=net.run(x,labels,false).loss();
                w[j]=value-step;
                double down=net.run(x,labels,false).loss();
                w[j]=value;
                assertEquals("group "+i+" index "+j,(up-down)/(2*step),analytic.get(i)[j],2e-5);
            }
        }
    }

    @Test public void adamTrainsAllGroupsAndRoundTripRestoresLogits() {
        var net = new Gru(6,2,19);
        float[][] x = new float[5][80];
        for (int i=0;i<5;i++) {
            x[i][0]=1.2f;
            x[i][40]=-1.2f;
        }
        int[] y={0,1};
        double loss=net.run(x,y,false).loss();
        var old=net.params.stream().map(p->p.w.clone()).toList();
        for(int i=0;i<35;i++){
            net.run(x,y,false);
            net.step(.02);
        }
        assertTrue(net.run(x,y,false).loss()<loss*.5);
        for(int i=0;i<old.size();i++) assertFalse(Arrays.equals(old.get(i),net.params.get(i).w));
        var clone = new Gru(6,2,1);
        clone.restore(net.encode());
        assertArrayEquals(net.run(x,null,false).logits(),clone.run(x,null,false).logits(),1e-6f);
    }


    @Test public void exportedNetworkMatchesReferenceJavaDecoder() {
        var net = new Gru(128,18,73);
        var decoder = new GruClassifier(net.encode());
        float[] pcm = new float[16000];
        Random rng = new Random(44);
        for (int i=0;i<pcm.length;i++) pcm[i]=(rng.nextFloat()-.5f)*.2f;
        float[][] mel = CommandFeatures.window(pcm,8000,false);
        float[] logits = net.run(mel,null,false).logits();
        assertArrayEquals(decoder.scores(pcm,true), logits, 2e-5f);
    }

    @Test public void retrainAndEvaluateUsingOnlyCheckedInData() throws Exception {
        Path out=scratch.newFolder("trained").toPath();
        Path start=Path.of("../out/synthetic");
        Train.Run run=new Train(start,Path.of("frozen")).train(out);
        assertEquals(.4,run.selected(),0);
        assertArrayEquals(new int[]{58,1,13},run.dev().counts[0]);
        assertArrayEquals(new int[]{75,2,15},run.dev().counts[1]);
        assertArrayEquals(new int[]{31,4,35},run.dev().counts[2]);
        assertArrayEquals(new int[]{0,0,106},run.dev().counts[3]);
        assertArrayEquals(new int[]{71,5,22},run.joined().counts[1]);
        for(String name:Corpus.MODELS) {
            var original=new Corpus.Model(start,name);
            var result=new Corpus.Model(out,name);
            assertEquals(original.labels,result.labels);
            assertArrayEquals(Arrays.copyOf(original.base,original.offset),Arrays.copyOf(result.base,result.offset));
            for(int k=0;k<original.classes();k++) {
                int c=k;
                boolean target=Arrays.stream(original.learn).anyMatch(j->j==c);
                assertEquals(target,!Arrays.equals(original.head[k],result.head[k]));
            }
        }
    }
}
