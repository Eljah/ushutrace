package ru.eljah.ushu.web;

import com.badlogic.gdx.backends.gwt.preloader.DefaultAssetFilter;

/** The worker preloads the voice weights directly. Avoid a second GWT copy. */
public final class LaunchAssets extends DefaultAssetFilter {
    @Override public boolean accept(String file, boolean directory) {
        String path=file.replace('\\','/');
        return !path.endsWith("/assets/voice") && !path.contains("/assets/voice/")
                && super.accept(file, directory);
    }
}
