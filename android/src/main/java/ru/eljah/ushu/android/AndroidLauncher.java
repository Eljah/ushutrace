package ru.eljah.ushu.android;

import android.os.Bundle;
import android.view.WindowManager;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import ru.eljah.ushu.UshuGame;
import ru.eljah.ushu.NativeJournal;
import java.io.File;
import ru.eljah.ushu.voice.LocalPhraseEngine;

public final class AndroidLauncher extends AndroidApplication {
    private AndroidMic mic;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        AndroidApplicationConfiguration cfg = new AndroidApplicationConfiguration();
        cfg.useAccelerometer = cfg.useCompass = false;
        cfg.useImmersiveMode = true;
        cfg.numSamples = 4;
        mic = new AndroidMic(this);
        initialize(new UshuGame(mic).phrases(new LocalPhraseEngine())
                .network(ru.eljah.ushu.mobile.MobileSocket::new,null,null)
                .history(new NativeJournal(new File(getCacheDir(), "ushutrace"))), cfg);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (mic != null) mic.onRequestPermissionsResult(request, permissions, grants);
    }
}
