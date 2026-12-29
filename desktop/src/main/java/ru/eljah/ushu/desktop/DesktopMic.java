package ru.eljah.ushu.desktop;

import ru.eljah.ushu.voice.Microphone;
import ru.eljah.ushu.voice.Headset;
import javax.sound.sampled.*;
import static org.lwjgl.openal.ALC11.*;

/** Independent of the playback device. Opening a line can block on OS consent. */
public final class DesktopMic implements Microphone {
    @Override public boolean headphones() {
        // Query the actual LibGDX OpenAL playback context on the rendering thread.
        // Java Sound enumerates the capture devices independently.
        try {
            long context=alcGetCurrentContext();
            if(context==0)return false;
            long device=alcGetContextsDevice(context);
            if(device==0)return false;
            int type=alcIsExtensionPresent(device,"ALC_ENUMERATE_ALL_EXT")
                    ?ALC_ALL_DEVICES_SPECIFIER:ALC_DEVICE_SPECIFIER;
            return Headset.named(alcGetString(device,type));
        } catch(LinkageError unavailable){
            return false;
        }
    }

    private volatile Listener current;
    private TargetDataLine recording;

    @Override public synchronized void start(Listener listener) {
        stop();
        current = listener;
        Thread reader = new Thread(() -> capture(listener), "Ushut-PCM");
        reader.setDaemon(true);
        reader.start();
    }

    private void capture(Listener listener) {
        AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
        TargetDataLine line = null;
        try {
            line = AudioSystem.getTargetDataLine(format);
            line.open(format, 8192);
            synchronized (this) {
                if (current != listener) return;
                recording = line;
                line.start();
            }
            byte[] bytes = new byte[640];
            short[] pcm = new short[320];
            while (current == listener) {
                int n = line.read(bytes, 0, bytes.length);
                if (n <= 0) break;
                for (int i = 0; i < n/2; i++)
                    pcm[i] = (short)((bytes[2*i] & 255) | (bytes[2*i+1] << 8));
                listener.samples(pcm, n/2);
            }
            if (current == listener) listener.error("Микрофон отключён");
        } catch (LineUnavailableException | RuntimeException e) {
            if (current == listener) listener.error("Нет доступа к микрофону");
        } finally {
            if (line != null) line.close();
        }
    }

    @Override public synchronized void stop() {
        current = null;
        if (recording != null) {
            recording.close();
            recording = null;
        }
    }
}
