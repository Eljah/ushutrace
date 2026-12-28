package ru.eljah.ushu;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.ShoreLife.*;
import static ru.eljah.ushu.RiverView.noise;

/** Wildlife events use the projection and visibility of the frame just painted.
 * The off-screen chorus has its own clock and never changes the gain of the river. */
final class ForestSounds implements Disposable {
    private static final float[] GAIN={.22f,.32f,.26f,.23f};
    private static final float CHORUS=.085f;
    private Music spring;
    private final Sound[] clips;
    private final Animal[] heard=new Animal[4];
    private final double[] onset=new double[4];
    private final long[] voice=new long[4];
    private Boat boat;
    private double last,scanAt,nextPhrase;
    private int phrase;
    private boolean singing,playing;
    private float volume;

    ForestSounds(Music spring,Sound squirrel,Sound beaver,Sound raven,Sound woodpecker){
        clips=new Sound[]{squirrel,beaver,raven,woodpecker};
        this.spring=spring;
        if(spring!=null)try{
            spring.setLooping(true);
            spring.setVolume(0);
        }catch(RuntimeException unavailable){
            Sounds.release(spring);
            this.spring=null;
        }
    }

    void update(Race race,Weather weather,ShoreLife life,double width){
        double now=race.time;
        if(boat!=race.boat||now<last){
            pause();
            boat=race.boat;
            for(int i=0;i<heard.length;i++)heard[i]=null;
            phrase=(int)(race.river.origin()+race.station);
            singing=false;
            nextPhrase=scanAt=last=now;
        }
        chorus(weather==Weather.SUN,now,min(.25,now-last));
        last=now;
        if(now<scanAt)return;
        scanAt=now+.04;
        int s=(int)race.station;
        for(int i=max(0,s-16);i<=min(life.at.length-1,s+24);i++){
            Animal a=life.at[i];
            if(a==null||a.painted<0||a.painted<now-.20||a.screenX<0||a.screenX>width)continue;
            int kind=a.species;
            Sound clip=clips[kind];
            if(clip==null)continue;
            boolean follow=heard[kind]==a;
            if(follow){
                if(voice[kind]<0||now-onset[kind]>2)continue;
            }else if(kind==WOODPECKER){
                // The recording contains the complete drum roll. One cue per encounter.
                if(a.pose(now)!=2)continue;
            }else{
                double event=kind==BEAVER?a.splash:a.startled;
                if(event<0||now<event||now-event>.45)continue;
            }
            double dx=a.x-boat.x,dy=a.y-boat.y,dz=a.height-1;
            double distance=sqrt(dx*dx+dy*dy+dz*dz);
            float gain=GAIN[kind]*(float)(1-BankProfile.smooth(4,24,distance));
            float pan=(float)(.86*(2*a.screenX/width-1));
            try{
                if(follow){
                    clip.setPan(voice[kind],pan,gain);
                }else if(gain>.012f){
                    float pitch=(float)(.95+.10*noise(a.seed+193));
                    long id=clip.play(gain,pitch,pan);
                    if(id>=0){
                        heard[kind]=a;
                        voice[kind]=id;
                        onset[kind]=now;
                    }
                }
            }catch(RuntimeException unavailable){
                voice[kind]=-1;
            }
        }
    }

    // Continue the same recording across quiet spells, so each sunny interval
    // starts with a different part of the forest. Timing is independent of FPS.
    private void chorus(boolean sun,double now,double dt){
        if(spring==null)return;
        if(!sun){
            singing=false;
            nextPhrase=now;
        }else if(now>=nextPhrase){
            singing=!singing;
            double variation=noise(phrase++*113+37);
            nextPhrase=now+(singing?8+7*variation:3+5*variation);
        }
        float next=(float)max(0,min(CHORUS,volume+CHORUS*dt*(singing?.83:sun?-.84:-2.5)));
        try{
            if(next!=volume){
                spring.setVolume(next);
                volume=next;
            }
            if(singing&&!playing){
                spring.play();
                playing=true;
            }else if(playing&&volume==0){
                spring.pause();
                playing=false;
            }
        }catch(RuntimeException unavailable){
            Sounds.release(spring);
            spring=null;
        }
    }

    void pause(){
        if(playing&&spring!=null)try{
            spring.pause();
            spring.setVolume(0);
        }catch(RuntimeException ignored){}
        playing=false;
        volume=0;
        for(int i=0;i<clips.length;i++){
            if(heard[i]!=null&&voice[i]>=0)try{clips[i].stop();}catch(RuntimeException ignored){}
            voice[i]=-1;
        }
    }

    @Override public void dispose(){
        pause();
        Sounds.release(spring);
        for(Sound clip:clips)Sounds.release(clip);
    }
}
