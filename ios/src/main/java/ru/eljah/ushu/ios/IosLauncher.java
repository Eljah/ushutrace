package ru.eljah.ushu.ios;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.backends.iosrobovm.IOSApplicationConfiguration;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.UIApplication;
import ru.eljah.ushu.UshuGame;

public final class IosLauncher extends IOSApplication.Delegate {
    @Override protected IOSApplication createApplication() {
        IOSApplicationConfiguration config = new IOSApplicationConfiguration();
        config.orientationPortrait = false;
        config.useAccelerometer = config.useCompass = false;
        config.hideHomeIndicator = true;
        return new IOSApplication(new UshuGame(new IosMic()), config);
    }

    public static void main(String[] args) {
        try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
            UIApplication.main(args, null, IosLauncher.class);
        }
    }
}
