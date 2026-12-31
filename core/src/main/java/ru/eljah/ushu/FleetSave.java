package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import ru.eljah.ushu.sim.Snapshot;

/** Game state is stored locally. The player can keep a campaign while training. */
final class FleetSave {
    private static final int OLD=0x55530801, OLD_MATCHED=0x55530802;
    private static final int MATCHED_V4=0x55530804;
    private static final int PACE=0x55530806, BALANCE=0x55530808;
    private static final int MATCHED=0x5553080a, FORMAT=0x5553080b;
    static final String KEY="fleet.tour.1";
    private FleetSave(){}
    static String encode(Fleet f,boolean auto){
        if(f.stepping||f.tour==null)throw Snapshot.invalid();
        Snapshot out=new Snapshot();
        out.i(f.equalCrews?MATCHED:FORMAT);out.i(f.chart());out.i(f.races.length);out.b(auto);
        out.ints(f.crews[0].seats);
        out.b(f.castingOff);
        f.snapshot(out);
        return out.encode();
    }
    static final class Saved {
        final Fleet fleet;
        final boolean automatic;
        Saved(String text,Crew crew,byte[] map,byte[] ilet,String wood,byte[] drift){
            Snapshot s=new Snapshot(text);
            int format=s.i(0);
            boolean matched=(format&1)==0;
            boolean legacy=format<=OLD_MATCHED;
            if(format<OLD||format>FORMAT||s.i(0)!=OnlineMatch.chart(map,ilet,wood,drift,null))throw Snapshot.invalid();
            int n=s.i(0);
            if(n<2||n>8)throw Snapshot.invalid();
            automatic=s.b(false);
            s.ints(crew.seats);
            for(int j=0;j<6;j++)if(crew.seats[j]<0||crew.seats[j]>=Crew.TEAM.length||crew.index(crew.seats[j])!=j)
                throw Snapshot.invalid();
            fleet=new Fleet(Fleet.RIVER,n-1,crew,map,ilet,wood,drift,null,true,Weather.SUN,1,matched,false,null);
            fleet.startTour();
            fleet.castingOff=(matched||format>=MATCHED_V4)&&s.b(false);
            fleet.snapshot(s,!legacy,format>=PACE,format>=BALANCE,format>=MATCHED);
            if(fleet.castingOff&&(automatic||fleet.tick>=Fleet.CAST_OFF_TICKS))throw Snapshot.invalid();
            s.end();
        }
    }
    // Read careers once, before fitting the hulls and simulating early starts.
    // Matched crews share the initial values, never their mutable memories.
    static Fleet local(int mode,int bots,Crew player,byte[] map,byte[] ilet,String wood,byte[] drift,String flood,
                       boolean effort,Weather weather,int seed,boolean matched,Preferences prefs){
        int teams=matched?1:bots+1;
        double[][] initial=effort?new double[teams][Crew.TEAM.length]:null;
        if(effort)for(int i=0;i<teams;i++)for(int id=0;id<Crew.TEAM.length;id++){
            float value=prefs.getFloat("career."+i+"."+id,0);
            initial[i][id]=value>0?Math.min(1,value):0;
        }
        boolean duel=matched&&bots==1&&(mode==Fleet.BOB||mode==Fleet.FEST||mode==Fleet.BUS);
        String key="fleet.swap."+mode;
        boolean swap=duel&&prefs.getBoolean(key,false);
        Fleet f=new Fleet(mode,bots,player,map,ilet,wood,drift,flood,effort,weather,seed,matched,swap,initial);
        if(duel)prefs.putBoolean(key,!swap);
        return f;
    }
    static void saveCareers(Fleet f,Preferences prefs){
        if(!f.withEffort)return;
        // Matched rivals keep their own progress in this checkpoint only.
        int teams=f.equalCrews?1:f.orders.length;
        for(int i=0;i<teams;i++)for(int id=0;id<Crew.TEAM.length;id++){
            String key="career."+i+"."+id;
            PaddlerMemory m=f.orders[i].initiative.memory(id);
            if(m.experience>prefs.getFloat(key,0))prefs.putFloat(key,(float)m.experience);
        }
    }
}
