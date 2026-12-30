package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import ru.eljah.ushu.sim.Snapshot;

/** Game state is stored locally. The player can keep a campaign while training. */
final class FleetSave {
    private static final int FORMAT=0x55530801;
    static final String KEY="fleet.tour.1";
    private FleetSave(){}
    static String encode(Fleet f,boolean auto){
        if(f.stepping||f.tour==null)throw Snapshot.invalid();
        Snapshot out=new Snapshot();
        out.i(FORMAT);out.i(f.chart());out.i(f.races.length);out.b(auto);
        out.ints(f.crews[0].seats);
        f.snapshot(out);
        return out.encode();
    }
    static final class Saved {
        final Fleet fleet;
        final boolean automatic;
        Saved(String text,Crew crew,byte[] map,byte[] ilet,String wood,byte[] drift){
            Snapshot s=new Snapshot(text);
            if(s.i(0)!=FORMAT||s.i(0)!=OnlineMatch.chart(map,ilet,wood,drift,null))throw Snapshot.invalid();
            int n=s.i(0);
            if(n<2||n>8)throw Snapshot.invalid();
            automatic=s.b(false);
            s.ints(crew.seats);
            for(int j=0;j<6;j++)if(crew.seats[j]<0||crew.seats[j]>=Crew.TEAM.length||crew.index(crew.seats[j])!=j)
                throw Snapshot.invalid();
            fleet=new Fleet(Fleet.RIVER,n-1,crew,map,ilet,wood,drift,null,true);
            fleet.startTour();
            fleet.snapshot(s);
            s.end();
        }
    }
    // Experience belongs to a person on a team. A fresh start clears situational
    // compensation and physical fatigue. A checkpoint retains both.
    static void careers(Fleet f,Preferences prefs,boolean save){
        if(!f.withEffort)return;
        for(int i=0;i<f.orders.length;i++)for(int id=0;id<Crew.TEAM.length;id++){
            String key="career."+i+"."+id;
            PaddlerMemory m=f.orders[i].initiative.memory(id);
            float prev=prefs.getFloat(key,0);
            if(save){if(m.experience>prev)prefs.putFloat(key,(float)m.experience);}
            else m.experience=Math.max(0,Math.min(1,prev));
        }
    }
}
