package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

/** Shared 60 Hz weather clock. Uses its own deterministic stream, independent of collisions. */
final class MatchWeather {
    private static final int DWELL=12*60*60, RETRY=3*60*60;
    private int state,remaining;
    private Weather weather;
    private boolean hot;

    MatchWeather(int seed){
        this(seed,Weather.SUN);
        int start=draw(5);
        if(start==4)hot=true;
        else weather=Weather.values()[start];
    }

    MatchWeather(int seed,Weather initial){
        state=seed==0?0x62a91f09:seed;
        set(initial);
    }

    void set(Weather value){
        weather=value.sky();
        hot=value==Weather.HOT;
        remaining=DWELL;
    }

    Weather weather(){return weather;}
    Weather choice(){return hot?Weather.HOT:weather;}
    boolean hot(){return hot;}

    private int draw(int n){
        state^=state<<13;
        state^=state>>>17;
        state^=state<<5;
        return (state>>>1)%n;
    }

    void tick(){
        if(--remaining!=0)return;
        if(draw(5)!=0){
            remaining=RETRY;
            return;
        }
        remaining=DWELL;
        if(hot){
            hot=false;
            if(draw(2)==1)weather=Weather.CLOUD;
        }else if(weather==Weather.SUN){
            if(draw(2)==1)hot=true;
            else weather=Weather.CLOUD;
        }else if(weather==Weather.CLOUD){
            int choice=draw(3);
            weather=choice==0?Weather.SUN:choice==1?Weather.RAIN:Weather.FOG;
        }else if(weather==Weather.FOG){
            weather=draw(2)==0?Weather.CLOUD:Weather.RAIN;
        }else weather=draw(2)==0?Weather.CLOUD:Weather.FOG;
    }

    void snapshot(Snapshot s){
        state=s.i(state); remaining=s.i(remaining);
        hot=s.b(hot);
        weather=Weather.values()[s.i(weather.ordinal())];
    }
}
