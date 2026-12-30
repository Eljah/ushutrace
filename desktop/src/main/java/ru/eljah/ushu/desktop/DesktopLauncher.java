package ru.eljah.ushu.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import ru.eljah.ushu.UshuGame;
import ru.eljah.ushu.NativeJournal;
import java.io.File;
import ru.eljah.ushu.voice.LocalPhraseEngine;

public final class DesktopLauncher {
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration cfg = new Lwjgl3ApplicationConfiguration();
        cfg.setTitle("ÜšütRace · ӰшӱтРейс");
        cfg.setWindowedMode(1280, 720);
        cfg.setWindowSizeLimits(640, 360, -1, -1);
        cfg.setBackBufferConfig(8, 8, 8, 8, 16, 0, 4);
        cfg.setForegroundFPS(60);
        cfg.useVsync(true);
        String url=System.getProperty("ushu.server");
        UshuGame game=new UshuGame(new DesktopMic()).phrases(new LocalPhraseEngine())
                .history(new NativeJournal(new File(System.getProperty("java.io.tmpdir"), "ushutrace-"+Integer.toHexString(System.getProperty("user.home","").hashCode()))));
        game.network(DesktopSocket::new,url,System.getProperty("ushu.room"));
        if(url!=null){
            game.opponents(System.getProperty("ushu.bots"));
            game.openView("fleet",System.getProperty("ushu.mode","jam"),null);
        }
        new Lwjgl3Application(game,cfg);
    }
}
