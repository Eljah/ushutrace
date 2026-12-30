package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;
import ru.eljah.ushu.sim.Boat;

/** Quiet river ambience, spring birds and spatially panned water and shore cues. */
final class Sounds implements Disposable {
    private static final float OPEN_WATER=.08f;
    private static final double HEARING=24, GROUP_TIME=.12;
    private final Sound paddle,splash;
    private final ForestSounds forest;
    private Music river;
    private Boat listener;
    private final int[] wetMask=new int[8];
    private int lastContacts,variation,remoteVariation;
    private double lastDip,lastRemote,lastTime;
    private double remotePower,remoteMoment;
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
        if (listener!=boat||race.time<lastTime) stop();
        boolean starting=listener==null;
        if (starting) {
            listener=boat;
            lastContacts = boat.contacts;
            lastDip=lastRemote=-1;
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

        if(paddle!=null){
            int dips=entries(boat,race.slot);
            // On resume, seed the masks without striking again with immersed blades.
            if(!starting&&dips!=0&&race.time-lastDip>=GROUP_TIME){
                int count=Integer.bitCount(dips);
                int balance=2*Integer.bitCount(dips&0x2a)-count;
                float pitch=.975f+(variation++%5)*.031f;
                play(paddle,gain(count),pitch,.52f*balance/count);
                lastDip=race.time;
            }
            if(race.fleet!=null)neighbors(race,view,starting);
        }
        if(forest!=null&&view!=null)forest.update(race,view.weather,view.wildlife.life,view.p.w);
    }

    private static float gain(int count){return .47f+.036f*count;}

    // Latch each entry until the recovery. Roll, shoals or a planted paddle
    // skimming the waterline must not keep restarting the loud attack.
    private int entries(Boat boat,int slot){
        int wet=0,previous=wetMask[slot];
        for (int i = 0; i < 6; i++) {
            if(!boat.busy(i)||boat.push(i).active())continue;
            int bit=1<<i;
            double z=boat.bladeZ(i);
            if((previous&bit)!=0 ? z<.06 : z<=.025&&boat.bladeFlow(i).wet>.12)wet|=bit;
        }
        wetMask[slot]=wet;
        return wet&~previous;
    }

    // One bounded group for the whole fleet. Sum energy, not identical
    // waveforms, and place the resulting splash at the weighted bearing.
    private void neighbors(Race race,RiverView view,boolean starting){
        for(Race other:race.fleet.races){
            if(other==race||other.done||race.fleet.onBank(other.slot))continue;
            Boat b=other.boat;
            int dips=entries(b,other.slot);
            if(starting||dips==0)continue;
            double dx=b.x-listener.x,dy=b.y-listener.y;
            double distance=Math.sqrt(dx*dx+dy*dy);
            if(distance>=HEARING)continue;
            double side=view!=null?view.lateral(b.x,b.y):
                    dx*Math.cos(listener.yaw)-dy*Math.sin(listener.yaw);
            double pan=.86*side/Math.max(1,distance);
            double level=.44*gain(Integer.bitCount(dips))*(1-distance/HEARING);
            remotePower+=level*level;
            remoteMoment+=pan*level*level;
        }
        if(remotePower>0&&race.time-lastRemote>=GROUP_TIME){
            float pitch=.90f+(remoteVariation++%4)*.02f;
            play(paddle,(float)Math.min(.34,Math.sqrt(remotePower)),pitch,(float)(remoteMoment/remotePower));
            lastRemote=race.time;
            remotePower=remoteMoment=0;
        }
    }

    private static void play(Sound sound, float level, float pitch, float pan) {
        if (sound == null) return;
        try { sound.play(level, pitch, pan); } catch (RuntimeException ignored) { }
    }

    void stop() {
        if(listener==null)return;
        listener=null;
        remotePower=remoteMoment=0;
        for(int i=0;i<wetMask.length;i++)wetMask[i]=0;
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
