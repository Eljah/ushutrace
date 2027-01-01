package ru.eljah.ushu.web;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.backends.gwt.GwtApplication;
import com.badlogic.gdx.backends.gwt.GwtApplicationConfiguration;
import com.badlogic.gdx.backends.gwt.GwtFileHandle;
import com.badlogic.gdx.backends.gwt.GwtFiles;
import com.badlogic.gdx.backends.gwt.preloader.Blob;
import com.badlogic.gdx.backends.gwt.preloader.Preloader.PreloaderCallback;
import com.badlogic.gdx.backends.gwt.preloader.Preloader.PreloaderState;
import com.badlogic.gdx.files.FileHandle;
import com.google.gwt.user.client.Window;
import com.google.gwt.user.client.ui.Label;
import com.google.gwt.user.client.ui.Widget;
import ru.eljah.ushu.UshuGame;

public final class WebLauncher extends GwtApplication {
    @Override public GwtApplicationConfiguration getConfig() {
        GwtApplicationConfiguration cfg = new GwtApplicationConfiguration(true);
        cfg.padHorizontal = cfg.padVertical = 0;
        cfg.useAccelerometer = false;
        cfg.antialiasing = true;
        return cfg;
    }
    private static native String language() /*-{ return $wnd.ushut.lang; }-*/;
    private static native void changeLanguage(String code) /*-{ $wnd.ushut.select(code); }-*/;
    private static native String translate(String text) /*-{ return $wnd.ushut.t(text); }-*/;

    // The album can remain open after GWT has already created the game.
    private static native void bindLauncher(UshuGame game) /*-{
        if ($wnd.ushutTrip) $wnd.ushutTrip.setGameLanguage = $entry(function (code) {
            game.@ru.eljah.ushu.UshuGame::launcherLanguage(Ljava/lang/String;)(code);
        });
    }-*/;

    @Override public ApplicationListener createApplicationListener() {
        String param=Window.Location.getParameter("s");
        double station=ru.eljah.ushu.sim.GeoRiver.START;
        if(param!=null){
            try{station=Double.parseDouble(param);}
            catch(NumberFormatException ignored){ /* use default */ }
        }
        UshuGame game=new UshuGame(new BrowserMic(),station,Window.Location.getParameter("weather"),
            "boat".equals(Window.Location.getParameter("view")));
        game.previewOutfit(Window.Location.getParameter("outfit"));
        if("boat".equals(Window.Location.getParameter("view"))){
            String move=Window.Location.getParameter("move");
            // Existing wardrobe links keep their fixed outfit.
            if(move==null&&Window.Location.getParameter("outfit")==null)move="cycle";
            game.inspectAt(Window.Location.getParameter("angle"),Window.Location.getParameter("phase"),
                move,Window.Location.getParameter("zoom"),Window.Location.getParameter("side"));
        }else if("compare".equals(Window.Location.getParameter("view"))){
            game.compareAt(Window.Location.getParameter("angle"),Window.Location.getParameter("phase"),
                Window.Location.getParameter("move"),Window.Location.getParameter("mode"),
                Window.Location.getParameter("zoom"),Window.Location.getParameter("side"),
                Window.Location.getParameter("seconds"));
        }
        // Start fetching weights alongside GWT assets, while the bus is on screen.
        // Voice.preload() reuses this worker. No microphone permission is requested here.
        BrowserPhraseEngine phrases=new BrowserPhraseEngine();
        phrases.start();
        game.phrases(phrases);
        game.profile(new BrowserLogbook());
        game.language(language(),WebLauncher::changeLanguage);
        bindLauncher(game);
        game.network(BrowserSocket::new,Window.Location.getParameter("server"),Window.Location.getParameter("room"));
        game.opponents(Window.Location.getParameter("bots"));
        game.lineups(Window.Location.getParameter("crews"));
        game.riverOffset(Window.Location.getParameter("from"));
        game.atlasLaunch(Window.Location.getParameter("at"),Window.Location.getParameter("j"));
        return game.openView(Window.Location.getParameter("view"),Window.Location.getParameter("mode"),
            Window.Location.getParameter("hero"),Window.Location.getParameter("bend"));
    }

    /** GWT normally opens the MP3 URL again for playback, even after preloading it. */
    @Override protected Files createFiles() {
        return new GwtFiles(getPreloader()) {
            @Override public FileHandle internal(String path) {
                Blob clip = preloader.audio.get(path);
                if (clip == null || !path.endsWith(".mp3")) return super.internal(path);
                final String url = "data:audio/mpeg;base64," + clip.toBase64();
                return new GwtFileHandle(preloader, path, FileType.Internal) {
                    @Override public String getAssetUrl() { return url; }
                };
            }
        };
    }

    // The web shell owns the album. It can stay open across the first game frame.
    private static native void journey(double progress, boolean done) /*-{
        if ($wnd.ushutTrip) $wnd.ushutTrip.update(progress, done);
    }-*/;

    private static native void reportError(String message) /*-{
        if ($wnd.ushutTrip) $wnd.ushutTrip.error(message);
    }-*/;

    @Override public Widget getNoWebGLSupportWidget() {
        String message = "Игра требует WebGL. Включите аппаратное ускорение в настройках браузера.";
        reportError(message);
        return new Label(translate(message));
    }

    @Override public PreloaderCallback getPreloaderCallback() {
        return new PreloaderCallback() {
            @Override public void error(String file) {
                reportError("Не удалось загрузить игру. Обновите страницу.");
            }
            @Override public void update(PreloaderState state) {
                journey(state.getProgress(), state.hasEnded());
            }
        };
    }
}
