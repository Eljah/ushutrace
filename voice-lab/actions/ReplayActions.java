package ru.eljah.ushu.voice;

import java.nio.file.*;
import java.util.*;
import static ru.eljah.ushu.voice.TrainActions.*;

/** Pass each WAV through the game endpoint. Score only one utterance per file.
 * Ignore the two experimental «бергә» classes and apply the default crew mask. */
public final class ReplayActions {
    static boolean enabled(int id, boolean groups) {
        if (id<26) return id<24 && id>=(groups?18:0) && (id<12 || id>=18);
        return id>=(groups?35:26) && (id<32 || id>=35);
    }

    static String replay(Path file, LocalPhraseScorer model) {
        short[] pcm=load(file);
        short[] chunk=new short[160];
        var vad=new Endpoint(true);
        int count=0;
        double[] scores=null;
        for(int i=-8000;i<pcm.length+8000;i+=160) {
            Arrays.fill(chunk,(short)0);
            if(i>=0 && i<pcm.length) System.arraycopy(pcm,i,chunk,0,Math.min(160,pcm.length-i));
            int length=vad.accept(chunk);
            if(length>0) {
                count++;
                scores=model.scores(Arrays.copyOf(vad.speech,length));
            }
        }
        int expected=index(file);
        StringBuilder result=new StringBuilder();
        for(boolean groups:new boolean[]{true,false}) if(enabled(expected,groups)) {
            int best=-1;
            if(count==1) for(int i=0;i<scores.length;i++)
                if(enabled(i,groups) && (best<0 || scores[i]>scores[best])) best=i;
            result.append((groups?13:31)+"\t"+file+"\t"+expected+"\t"+best+"\t"+count+"\n");
        }
        return result.toString();
    }

    public static void main(String[] args) throws Exception {
        var model=new LocalPhraseScorer(FILES,Files.readAllBytes(Path.of(args[0])));
        var paths=corpus(Path.of(args[1]));
        if (args.length==3 && args[2].equals("--parity")) {
            for(Path p:paths) {
                System.out.print(p+"\t-\t-\t-\t-");
                for(double x:model.scores(load(p))) System.out.print("\t"+x);
                System.out.println();
            }
        } else paths.parallelStream().map(p -> replay(p,model)).forEachOrdered(System.out::print);
    }
}
