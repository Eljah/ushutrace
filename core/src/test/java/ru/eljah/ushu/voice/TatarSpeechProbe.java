package ru.eljah.ushu.voice;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Optional, local end-to-end probe. Requires espeak-ng with the tt voice on PATH.
 * No synthesizer or fixture is bundled with the game.
 */
public final class TatarSpeechProbe implements Microphone {
    private final Voice voice = new Voice(this, null);
    private Listener receiver;
    private long computeNanos;

    @Override public void start(Listener listener) { receiver = listener; }
    @Override public void stop() { receiver = null; }

    private static short[] speak(String words, int rate, int pitch) throws Exception {
        Process child = new ProcessBuilder("espeak-ng", "-v", "tt", "-s", String.valueOf(rate),
                "-p", String.valueOf(pitch), "--stdout", words)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        AudioFormat target = new AudioFormat(16000, 16, 1, true, false);
        try (AudioInputStream wav = AudioSystem.getAudioInputStream(new BufferedInputStream(child.getInputStream()));
             AudioInputStream stream = AudioSystem.getAudioInputStream(target, wav)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] data = new byte[4096];
            int n;
            while ((n = stream.read(data)) > 0) out.write(data, 0, n);
            if (child.waitFor() != 0) throw new IllegalStateException("espeak-ng did not produce a sample");
            byte[] bytes = out.toByteArray();
            short[] pcm = new short[bytes.length/2 + 8000];
            for (int i = 0; i < bytes.length/2; i++)
                pcm[3000+i] = (short)((bytes[i*2]&255) | (bytes[i*2+1]<<8));
            return pcm;
        }
    }

    private int send(String phrase, int rate, int pitch) throws Exception {
        short[] pcm = speak(phrase, rate, pitch);
        receiver.samples(pcm, pcm.length);
        long start = System.nanoTime();
        int result = voice.update();
        computeNanos = System.nanoTime() - start;
        return result;
    }

    private void run() throws Exception {
        voice.setNames(new String[]{"Ләйсән", "Булат", "Аня", "Егор", "Илдар", "Зилә"});
        for (int i = 0; i < 18; i++) {
            voice.train(i);
            send(voice.label(i), 165, 50);
            if (!voice.trained(i)) throw new IllegalStateException(voice.label(i));
        }
        int correct = 0, wrong = 0, rejected = 0;
        long[] times = new long[72];
        voice.listen();
        for (int[] test : new int[][]{{190,58}, {132,42}, {174,72}, {171,46}}) {
            for (int i = 0; i < 18; i++) {
                int command = send(voice.label(i), test[0], test[1]);
                times[correct + wrong + rejected] = computeNanos;
                if (command == i) correct++;
                else if (command < 0) rejected++;
                else wrong++;
            }
        }
        System.out.printf("Commands: %d correct, %d wrong, %d rejected%n", correct, wrong, rejected);
        Arrays.sort(times);
        System.out.printf("Processing only, entire phrase in one update: median %.3f ms, p95 %.3f ms%n",
                (times[35]+times[36])/2e6, times[68]/1e6);
        String[] other = {"сәлам дөнья", "пойдем вперед", "нәрсә булды", "вперёд", "алга",
                "киттек", "безнең", "машина", "Нигә", "суга", "Аня", "таң", "Булат ял ит",
                "алга таба", "утырыгыз", "Ләйсән утыр", "уңнар", "уңнар тукта", "суллар тукта",
                "уңга борыл", "булмый", "камышлар", "барыгыз", "алга алга"};
        int falseActivations = 0;
        for (String phrase : other) if (send(phrase, 165, 50) >= 0) falseActivations++;
        System.out.printf("Other phrases: %d false activations of %d%n", falseActivations, other.length);
        voice.dispose();
    }

    public static void main(String[] args) throws Exception {
        new TatarSpeechProbe().run();
    }
}
