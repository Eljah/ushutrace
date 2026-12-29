package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.River;

/** Milestones are distances from the put-in, never absolute atlas coordinates.
 * Starting from a link or watching a demo cannot advance a player's journey. */
public final class Logbook {
    /** Native event cache, newest first. Persistent achievements stay in Preferences. */
    public interface History {
        void append(int metres,String mission,int millis);
        int size();
        String date(int index);
        int metres(int index);
        String mission(int index);
        int millis(int index);
    }
    public interface Store {
        int checkpoint();
        void write(int metres,String mission,String key,int millis);
        int best(String key);
    }
    private static final int STEP=(int)River.LENGTH;
    private static final String MARK="journey.marker.v1";
    private int last;
    private boolean eligible,resumed;
    private final Store store;

    Logbook(Store store){this.store=store;}

    static Store local(Preferences prefs,History history){
        return new Store(){
            public int checkpoint(){return prefs.getInteger(MARK,0);}
            public int best(String key){return Math.round(1000*prefs.getFloat(key,0));}
            public void write(int metres,String mission,String key,int millis){
                if(metres>checkpoint())prefs.putInteger(MARK,metres);
                if(!mission.isEmpty())prefs.putBoolean("completed."+mission,true);
                if(millis>0&&(best(key)==0||millis<best(key)))prefs.putFloat(key,millis/1000f);
                prefs.flush();
                if(history!=null)history.append(metres,mission,millis);
            }
        };
    }
    double best(String key){return store.best(key)/1000.;}
    int available(){
        int m=store.checkpoint();
        return m>0&&m%STEP==0&&m<GeoRiver.FINISH-GeoRiver.START?m:0;
    }
    void depart(Race r,boolean demo,boolean restored){
        resumed=restored;
        eligible=r.journey()&&r.atPutIn()&&!demo&&(!r.partial()||restored);
        last=restored?Math.max(r.milestones,available()/STEP):r.milestones;
    }
    void milestone(Race r){
        if(!eligible||!r.journey()||r.milestones<=last)return;
        last=r.milestones;
        int metres=last*STEP;
        // A repeat passage belongs in the diary. Stores keep the farthest resume point.
        if(metres>0&&metres<GeoRiver.FINISH-GeoRiver.START)store.write(metres,"","",0);
    }
    void landing(Race r,boolean assisted){
        if(r.trip.camp&&!assisted&&r.stage>=1&&r.stage<=3)store.write(0,"day"+r.stage,"",0);
    }
    void finish(Race r,boolean assisted,boolean guided,boolean bends,String key,double seconds){
        if(!r.done||guided||(r.mill!=null&&!r.mill.passed))return;
        if(r.journey()&&!eligible)return;
        if(assisted&&!(r.journey()&&resumed)&&!r.practice)return;
        String mission=r.journey()?"journey":r.mill!=null?(r.practice?"practice":"mill"):
                r.flood!=null?"flood":bends?"bends":"local";
        // A restart from a saved marker completes the route, never a full-distance record.
        int millis=assisted||r.partial()?0:(int)Math.min(Integer.MAX_VALUE,Math.max(1,Math.round(seconds*1000)));
        store.write(0,mission,key,millis);
    }
}
