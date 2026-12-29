package ru.eljah.ushu.voice;

/** A playback preference only. It never opens a microphone or selects a device. */
public final class Headset {
    public static final int AUTO=0, ON=1, OFF=2;
    private int mode;
    private boolean detected;
    private double nextCheck;

    public Headset(int saved){
        mode=saved==ON||saved==OFF?saved:AUTO;
    }

    public int mode(){return mode;}

    public void cycle(){
        mode=(mode+1)%3;
        detected=false;
        nextCheck=0;
    }

    public boolean simultaneous(){
        return mode==ON||(mode==AUTO&&detected);
    }

    public boolean play(boolean sound,boolean capturing){
        return sound&&(!capturing||simultaneous());
    }

    /** Poll only during capture. Native route APIs can involve IPC, so keep them off the frame cadence. */
    public void update(Microphone mic,boolean capturing,double now){
        if(!capturing||mode!=AUTO){
            detected=false;
            nextCheck=0;
        }else if(now>=nextCheck){
            nextCheck=now+.4;
            try{detected=mic!=null&&mic.headphones();}
            catch(RuntimeException unavailable){detected=false;}
        }
    }

    /** Conservative fallback for platforms exposing only the active output label. */
    public static boolean named(String output){
        if(output==null||output.isEmpty())return false;
        String s=output.toLowerCase();
        if(s.contains("speaker")||s.contains("динамик")||s.contains("колонк")||s.contains("hdmi"))return false;
        return s.contains("headphone")||s.contains("headset")||s.contains("earphone")
            ||s.contains("earbud")||s.contains("earpod")||s.contains("airpod")
            ||s.contains("наушник")||s.contains("гарнитур")
            ||s.contains("колакчын")||s.contains("kopfhörer")||s.contains("écouteur");
    }
}
