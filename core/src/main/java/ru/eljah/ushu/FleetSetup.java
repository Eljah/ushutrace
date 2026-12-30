package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;

/** Local race menu. The URL counts opponents, the selector counts all boats. */
final class FleetSetup {
    private static final String COUNT="fleet.bots", LINEUP="fleet.lineup", EFFORT="fleet.effort";
    static final int MAX_BOTS=7;
    int bots=3;
    boolean effort=true;
    private Boolean matched;

    boolean equal(){return effort&&(matched==null?bots==1:matched);}
    void toggleLineup(){
        matched=!equal();
        if(matched)effort=true;
    }
    void copy(Fleet f){
        bots=f.races.length-1;
        matched=f.equalCrews;
        effort=f.withEffort;
    }
    // Direct race links stay reproducible. Only the menu uses local defaults,
    // and its explicit URL choices always win over the last race.
    void init(Preferences prefs,boolean menu,String count,String lineup){
        if(menu){
            int saved=prefs.getInteger(COUNT,3);
            if(saved>=1&&saved<=MAX_BOTS)bots=saved;
            effort=prefs.getBoolean(EFFORT,true);
            if(lineup==null)lineup=prefs.getString(LINEUP,"");
        }
        if(count!=null&&count.length()==1){
            int n=count.charAt(0)-'0';
            if(n>=1&&n<=MAX_BOTS)bots=n;
        }
        if("mixed".equals(lineup))matched=false;
        if("equal".equals(lineup)){matched=true;effort=true;}
    }
    void save(Preferences prefs){
        prefs.putInteger(COUNT,bots);
        prefs.putBoolean(EFFORT,effort);
        prefs.putString(LINEUP,matched==null?"":equal()?"equal":"mixed");
        prefs.flush();
    }
}
