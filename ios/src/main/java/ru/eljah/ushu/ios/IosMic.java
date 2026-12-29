package ru.eljah.ushu.ios;

import com.badlogic.gdx.Gdx;
import org.robovm.apple.avfoundation.*;
import java.nio.FloatBuffer;
import ru.eljah.ushu.voice.Microphone;
import ru.eljah.ushu.voice.Headset;

/** Capture channel zero at the hardware rate. Never send audio to a speech service. */
public final class IosMic implements Microphone {
    @Override public boolean headphones() {
        boolean found=false;
        for(AVAudioSessionPortDescription d:AVAudioSession.getSharedInstance().getCurrentRoute().getOutputs()){
            AVAudioSessionPort type=d.getPortType();
            if(type!=AVAudioSessionPort.Headphones){
                boolean ambiguous=type==AVAudioSessionPort.BluetoothHFP||type==AVAudioSessionPort.BluetoothA2DP
                        ||type==AVAudioSessionPort.BluetoothLE||type==AVAudioSessionPort.USBAudio;
                if(!ambiguous||!Headset.named(d.getPortName()))return false;
            }
            found=true;
        }
        return found;
    }

    private AVAudioEngine engine;
    private Listener current;
    private AVAudioSessionCategory previous;
    private AVAudioSessionCategoryOptions options;
    private boolean tapped;

    @Override public void start(Listener listener) {
        stop();
        current = listener;
        AVAudioSession session = AVAudioSession.getSharedInstance();
        session.requestRecordPermission(allowed -> Gdx.app.postRunnable(() -> {
            if (current != listener) return;
            if (!allowed) {
                listener.error("Разрешите доступ к микрофону");
                return;
            }
            try {
                previous = session.getCategory();
                options = session.getCategoryOptions();
                session.setCategory(AVAudioSessionCategory.PlayAndRecord,
                        AVAudioSessionCategoryOptions.AllowBluetooth.set(
                            AVAudioSessionCategoryOptions.AllowBluetoothA2DP));
                session.setActive(true);
                engine = new AVAudioEngine();
                AVAudioInputNode input = engine.getInputNode();
                AVAudioFormat format = input.getOutputFormatForBus(0);
                if (format.getChannelCount() < 1 || format.getSampleRate() < 8000 ||
                        format.getCommonFormat() != AVAudioCommonFormat.PCMFormatFloat32)
                    throw new IllegalStateException();
                Downsampler samples = new Downsampler(listener, format.getSampleRate());
                input.installTapOnBus(0, 1024, format, (buffer, time) -> samples.accept(buffer));
                tapped = true;
                if (!engine.start()) throw new IllegalStateException();
            } catch (Exception failure) {
                stop();
                listener.error("Микрофон недоступен");
            }
        }));
    }

    @Override public void stop() {
        current = null;
        if (engine != null) {
            engine.stop();
            if (tapped) engine.getInputNode().removeTapOnBus(0);
            engine = null;
            tapped = false;
        }
        if (previous != null) {
            try {
                AVAudioSession.getSharedInstance().setCategory(previous, options);
            } catch (Exception ignored) {
                // The OS may have already changed routes.
            }
            previous = null;
        }
    }

    private static final class Downsampler {
        private final Listener listener;
        private final double sampleRate;
        private final short[] pcm = new short[320];
        private double phase, sum;
        private float previous;
        private boolean first=true;
        private int count;

        Downsampler(Listener listener, double rate) {
            this.listener = listener;
            sampleRate = rate;
        }

        void accept(AVAudioPCMBuffer buffer) {
            int n = buffer.getFrameLength(), stride = (int)buffer.getStride();
            FloatBuffer channel = buffer.getFloatChannelData().get().asFloatBuffer(n * stride);
            int written = 0;
            for (int i = 0; i < n; i++) {
                float sample=channel.get(i*stride);
                if(sampleRate<16000){
                    // Narrowband HFP routes may supply 8 kHz. Interpolate to
                    // the recognizer's PCM rate without shifting speech tempo.
                    if(first){previous=sample;first=false;}
                    while(phase<16000){
                        double x=previous+(sample-previous)*phase/16000;
                        pcm[written++]=(short)Math.max(-32768,Math.min(32767,x*32767));
                        if(written==pcm.length){listener.samples(pcm,written);written=0;}
                        phase+=sampleRate;
                    }
                    phase-=16000;
                    previous=sample;
                    continue;
                }
                sum += sample;
                count++;
                phase += 16000;
                if (phase >= sampleRate) {
                    pcm[written++] = (short)Math.max(-32768, Math.min(32767, sum * 32767 / count));
                    if (written == pcm.length) {
                        listener.samples(pcm, written);
                        written = 0;
                    }
                    phase -= sampleRate;
                    count = 0;
                    sum = 0;
                }
            }
            if (written > 0) listener.samples(pcm, written);
        }
    }
}
