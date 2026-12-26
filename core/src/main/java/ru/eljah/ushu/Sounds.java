package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;
import ru.eljah.ushu.sim.Boat;

/** Quiet, non-musical river ambience and short, spatially panned water cues. */
final class Sounds implements Disposable {
    private final Sound paddle = load("paddle");
    private final Sound splash = load("splash");
    private Music river;
    private boolean running;
    private int wetMask, lastContacts, variation;
    private double lastDip;

    Sounds() {
        try {
            river = Gdx.audio.newMusic(Gdx.files.internal("assets/river.mp3"));
            river.setLooping(true);
            river.setVolume(.20f);
        } catch (RuntimeException unavailable) {
            release(river);
            river = null;
        }
    }

    private static Sound load(String file) {
        try {
            return Gdx.audio.newSound(Gdx.files.internal("assets/" + file + ".mp3"));
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    void update(Race race, boolean enabled) {
        if (!enabled || race.done) {
            stop();
            return;
        }
        Boat boat = race.boat;
        if (!running) {
            running = true;
            lastContacts = boat.contacts;
            lastDip = -1;
            if (river != null) {
                try { river.play(); } catch (RuntimeException ignored) { }
            }
        }
        if (boat.contacts > lastContacts) play(splash, .37f, 1, 0);
        lastContacts = boat.contacts;

        int wet = 0, count = 0, balance = 0;
        for (int i = 0; i < 6; i++) {
            if (!boat.busy(i)) continue;
            double x = boat.bladeX(i), y = boat.bladeY(i), z = boat.bladeZ(i);
            if (z > .025 || boat.worldZ(x, y, z) > .08 ||
                    race.river.depth(boat.worldX(x,y,z), boat.worldY(x,y,z)) <= 0) continue;
            int bit = 1 << i;
            wet |= bit;
            if ((wetMask & bit) == 0) {
                count++;
                balance += (i & 1) == 0 ? -1 : 1;
            }
        }
        wetMask = wet;
        // Treat a coordinated stroke as one broader splash rather than six identical clips.
        if (count > 0 && race.time - lastDip > .09) {
            float pitch = .95f + (variation++ % 5)*.024f;
            play(paddle, .23f + .025f*count, pitch, .42f*balance/count);
            lastDip = race.time;
        }
    }

    private static void play(Sound sound, float level, float pitch, float pan) {
        if (sound == null) return;
        try { sound.play(level, pitch, pan); } catch (RuntimeException ignored) { }
    }

    void stop() {
        if (!running) return;
        running = false;
        wetMask = 0;
        if (river != null) try { river.pause(); } catch (RuntimeException ignored) { }
        if (paddle != null) try { paddle.stop(); } catch (RuntimeException ignored) { }
        if (splash != null) try { splash.stop(); } catch (RuntimeException ignored) { }
    }

    private static void release(Disposable clip) {
        if (clip != null) try { clip.dispose(); } catch (RuntimeException ignored) { }
    }

    @Override public void dispose() {
        stop();
        release(river);
        release(paddle);
        release(splash);
    }
}
