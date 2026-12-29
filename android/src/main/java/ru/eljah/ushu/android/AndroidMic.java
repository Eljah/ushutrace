package ru.eljah.ushu.android;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import ru.eljah.ushu.voice.Microphone;
import ru.eljah.ushu.voice.Headset;

public final class AndroidMic implements Microphone {
    @Override public boolean headphones() {
        if(Build.VERSION.SDK_INT<33)return false;
        AudioManager audio=(AudioManager)activity.getSystemService(Activity.AUDIO_SERVICE);
        // LibGDX uses USAGE_GAME for both streamed music and SoundPool effects.
        return audio!=null&&privateRoute(audio,AudioAttributes.CONTENT_TYPE_MUSIC)
                &&privateRoute(audio,AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @android.annotation.TargetApi(33)
    private static boolean privateRoute(AudioManager audio,int content) {
        AudioAttributes usage=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(content).build();
        java.util.List<AudioDeviceInfo> outputs=audio.getAudioDevicesForAttributes(usage);
        if(outputs.isEmpty())return false;
        for(AudioDeviceInfo d:outputs){
            switch(d.getType()){
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_HEARING_AID:
                    break;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                    // These profiles also include speakers and cars.
                    if(!Headset.named(String.valueOf(d.getProductName())))return false;
                    break;
                default:return false;
            }
        }
        return true;
    }

    private static final int REQUEST = 2431;
    private final Activity activity;
    private volatile Listener current;
    private boolean requesting;
    private AudioRecord recorder;

    public AndroidMic(Activity activity) { this.activity = activity; }

    @Override public synchronized void start(Listener listener) {
        stop();
        current = listener;
        if (Build.VERSION.SDK_INT >= 23 &&
            activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (!requesting) {
                requesting = true;
                activity.runOnUiThread(() ->
                    activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST));
            }
        } else {
            open(listener);
        }
    }

    public synchronized void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        if (request != REQUEST || !requesting) return;
        requesting = false;
        if (current == null || recorder != null) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) open(current);
        else current.error("Разрешите доступ к микрофону");
    }

    private void open(Listener listener) {
        try {
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(8192, min * 2));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException();
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                throw new IllegalStateException();
            final AudioRecord source = recorder;
            new Thread(() -> {
                short[] data = new short[320];
                try {
                    while (current == listener) {
                        int n = source.read(data, 0, data.length);
                        if (n <= 0) break;
                        listener.samples(data, n);
                    }
                } catch (RuntimeException ignored) {
                    // The UI may have released the input during read().
                }
                if (current == listener) listener.error("Микрофон отключён");
            }, "Ushut-PCM").start();
        } catch (RuntimeException e) {
            stop();
            listener.error("Нет доступа к микрофону");
        }
    }

    @Override public synchronized void stop() {
        current = null;
        if (recorder != null) {
            AudioRecord source = recorder;
            recorder = null;
            try {
                if (source.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING)
                    source.stop();
            } finally {
                source.release();
            }
        }
    }
}
