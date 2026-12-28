package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;
import ru.eljah.ushu.sim.Boat;

/** Quiet river ambience, spring birds and spatially panned water and shore cues. */
final class Sounds implements Disposable {
    private static final float OPEN_WATER=.08f;
    private final Sound paddle,splash;
    private final ForestSounds forest;
    private Music river;
    private boolean running;
    private int wetMask, lastContacts, variation;
    private double lastDip, lastTime;
    private float level;

    Sounds() {
        this(ambient("river"),load("paddle"),load("splash"),
            new ForestSounds(ambient("spring"),load("squirrel"),load("beaver"),load("raven"),load("woodpecker")));
    }

    private static Music ambient(String name){
        try {return Gdx.audio.newMusic(Gdx.files.internal("assets/"+name+".mp3"));}
        catch(RuntimeException unavailable){return null;}
    }

    Sounds(Music loop, Sound stroke, Sound contact) {
        this(loop,stroke,contact,null);
    }

    Sounds(Music loop,Sound stroke,Sound contact,ForestSounds forest) {
        this.forest=forest;
        river=loop;paddle=stroke;splash=contact;
        try {
            if(river==null)return;
            river.setLooping(true);
            river.setVolume(level=OPEN_WATER);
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
        update(race,enabled,null);
    }

    void update(Race race,boolean enabled,RiverView view) {
        if (!enabled || race.done) {
            stop();
            return;
        }
        Boat boat = race.boat;
        if (!running) {
            running = true;
            lastContacts = boat.contacts;
            lastDip = -1;
            lastTime = race.time;
            if (river != null) {
                try { river.play(); } catch (RuntimeException ignored) { }
            }
        }
        // Only local turbulence sets the loop gain. Blade entries have their
        // own voices and cannot duck, restart or pause the water channel.
        double dt=Math.min(.25,Math.max(0,race.time-lastTime));
        lastTime=race.time;
        double target=OPEN_WATER+.164*Math.sqrt(race.woodNoise());
        float next=(float)(level+(target-level)*(1-Math.exp(-dt/(target>level?.22:.52))));
        if(river!=null&&Math.abs(next-level)>.00002f){
            level=next;
            try{river.setVolume(level);}catch(RuntimeException ignored){}
        }
        if (boat.contacts > lastContacts) play(splash, .42f, 1, 0);
        lastContacts = boat.contacts;

        int wet = 0, count = 0, balance = 0;
        for (int i = 0; i < 6; i++) {
            if (!boat.busy(i)||boat.push(i).active()) continue;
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
        if (count > 0 && race.time - lastDip > .052) {
            float pitch = .975f + (variation++ % 5)*.031f;
            play(paddle, .47f + .036f*count, pitch, .52f*balance/count);
            lastDip = race.time;
        }
        if(forest!=null&&view!=null)forest.update(race,view.weather,view.wildlife.life,view.p.w);
    }

    private static void play(Sound sound, float level, float pitch, float pan) {
        if (sound == null) return;
        try { sound.play(level, pitch, pan); } catch (RuntimeException ignored) { }
    }

    void stop() {
        if (!running) return;
        running = false;
        wetMask = 0;
        if (river != null) try { river.pause(); river.setVolume(level=OPEN_WATER); } catch (RuntimeException ignored) { }
        if (paddle != null) try { paddle.stop(); } catch (RuntimeException ignored) { }
        if (splash != null) try { splash.stop(); } catch (RuntimeException ignored) { }
        if (forest != null) forest.pause();
    }

    static void release(Disposable clip) {
        if (clip != null) try { clip.dispose(); } catch (RuntimeException ignored) { }
    }

    @Override public void dispose() {
        stop();
        release(river);
        release(paddle);
        release(splash);
        release(forest);
    }
}
