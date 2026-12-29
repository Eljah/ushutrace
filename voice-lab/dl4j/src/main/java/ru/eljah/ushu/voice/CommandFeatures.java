package ru.eljah.ushu.voice;

import java.nio.file.Path;
import java.util.Arrays;

/** Share the training and reference readers, including word masks and 10 ms energy steps. */
public final class CommandFeatures {
    private CommandFeatures() {}

    public static float[][] read(Path wav) throws Exception {
        return LogMels.extract(GruClassifier.wav(wav, LogMels.SAMPLES));
    }

    public static float[] audio(Path wav) throws Exception {
        return GruClassifier.wav(wav, 60*LogMels.SAMPLES);
    }

    public static int[] centers(float[] pcm) {
        double[] energy = new double[(pcm.length+159)/160];
        double peak=0;
        for(int i=0; i<pcm.length; i++) {
            energy[i/160]+=(double)pcm[i]*pcm[i];
            peak=Math.max(peak,energy[i/160]);
        }
        if(peak==0) throw new IllegalArgumentException("Silent recording");
        int left=0,right=energy.length-1;
        while(energy[left]<=peak*.0025) left++;
        while(energy[right]<=peak*.0025) right--;
        int n=(right-left+1)*160;
        return new int[]{left*160+n*26/100,left*160+n*76/100,left*160+n/2};
    }

    public static float[][] window(float[] audio,int center,boolean whole) {
        int size=(whole ? 2 : 1)*LogMels.SAMPLES;
        int start=center-size/2;
        float[] cropped=new float[size];
        int a=Math.max(0,start), b=Math.min(audio.length,start+size);
        if (b>a) System.arraycopy(audio,a,cropped,a-start,b-a);
        float[][] mel=LogMels.extract(cropped,size);
        if(!whole) for(int i=0;i<50;i++) if(i<12 || i>=37) Arrays.fill(mel[i],0);
        return mel;
    }
}
