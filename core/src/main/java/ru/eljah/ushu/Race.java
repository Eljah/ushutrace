package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.sim.Flow;

/** Gate positions use transverse fractions, not pixels. The centre of the frame is scored. */
final class Race {
    static final int[] STATIONS = {13,48,78,112,142,168,204,232,267,292,322,352,388,417,449,482,513,547,579,600};
    static final double[] OFFSET = {0,.11,-.09,-.14,.12,0,.08,-.16,.07,-.06,.10,-.13,.10,-.08,.11,-.14,.04,.18,-.10,0};
    final Flow river;
    final Boat boat;
    double station;
    Race(){this(new River());}
    Race(Flow flow){river=flow;boat=new Boat(flow);}
    double time,flash;
    int next,hits,rescues;
    String message="";
    boolean done;

    void start(Crew crew) {
        crew.configure(boat);
        station=time=flash=0;
        next=hits=rescues=0;
        done=false;
    }
    double centre(int n){
        double y=STATIONS[n];
        return river.center(y)+river.width(y)*OFFSET[n];
    }
    double half(int n) {
        if(n==STATIONS.length-1) return river.width(STATIONS[n])*.5;
        return Math.min(river.width(STATIONS[n])*.30, (n==0?4:3.35)*
            Math.sqrt(1+Math.pow((river.center(STATIONS[n]+1)-river.center(STATIONS[n]-1))*.5,2)));
    }
    int penalty(){ return (next-hits)*10+boat.contacts*5+rescues*20; }
    void say(String s){ message=s; flash=1.6; }
    void rescue(){ boat.rescue(); station=boat.station; rescues++; say("Снялись с мели   +20 с"); }
    void step(double dt){
        if(done) return;
        double x=river.offset(boat.x,boat.y,station),y=station;
        int contacts=boat.contacts;
        boat.step(dt);
        station=boat.station;
        time+=dt;
        flash=Math.max(0,flash-dt);
        if(contacts!=boat.contacts) say("Касание берега   +5 с");
        if(station < -14){ rescue(); return; }
        if(station>=STATIONS[next]){
            double k=(STATIONS[next]-y)/Math.max(1e-9,station-y);
            if(Math.abs(x+(river.offset(boat.x,boat.y,station)-x)*k-centre(next))<=half(next)) {
                hits++;
                say("Ворота "+(next+1)+"   ·   Чисто!");
            } else say("Мимо ворот   +10 с");
            done=++next==STATIONS.length;
        }
    }
    static boolean includes(int target,int seat){
        return target==seat||target==8||target==6+(seat&1);
    }
    void command(int target, boolean back){
        for(int i=0;i<6;i++) if(includes(target,i)) boat.stroke(i,back);
    }
}
