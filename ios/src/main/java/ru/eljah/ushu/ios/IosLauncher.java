package ru.eljah.ushu.ios;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.backends.iosrobovm.IOSApplicationConfiguration;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.UIApplication;
import ru.eljah.ushu.UshuGame;
import ru.eljah.ushu.NativeJournal;
import java.io.File;
import ru.eljah.ushu.voice.LocalPhraseEngine;

public final class IosLauncher extends IOSApplication.Delegate {
    @Override protected IOSApplication createApplication() {
        IOSApplicationConfiguration config = new IOSApplicationConfiguration();
        config.orientationPortrait = false;
        config.useAccelerometer = config.useCompass = false;
        config.hideHomeIndicator = true;
        return new IOSApplication(new UshuGame(new IosMic()).phrases(new LocalPhraseEngine())
                .network(ru.eljah.ushu.mobile.MobileSocket::new,null,null)
                .history(new NativeJournal(new File(System.getProperty("java.io.tmpdir"), "ushutrace"))), config);
    }

    public static void main(String[] args) {
        try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
            UIApplication.main(args, null, IosLauncher.class);
        }
    }
}
