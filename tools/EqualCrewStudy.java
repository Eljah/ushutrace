package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;

/** Replay both lanes on real water. A captain's number should not decide the result. */
public final class EqualCrewStudy {
    private static byte[] asset(String key)throws Exception{
        return Files.readAllBytes(Paths.get("core/src/main/resources/assets/"+key));
    }
    private final byte[] map=asset("yushut.bin"),ilet=asset("ilet.bin"),drift=asset("ilet-drift.bin");
    private final String wood=new String(asset("wood.json"),"UTF-8");
    private EqualCrewStudy()throws Exception{}
    private Fleet start(int mode,boolean equal,boolean swap,boolean alternate){
        Crew crew=new Crew(0);
        if(alternate)for(int i=0;i<6;i++)crew.choose(i,(i+3)%9);
        return new Fleet(mode,1,crew,map,ilet,wood,drift,null,true,Weather.SUN,51,equal,swap,null);
    }
    private void leg(int mode,boolean equal,boolean swap,boolean alternate){
        Fleet f=start(mode,equal,swap,alternate);
        Race a=f.races[0],b=f.races[1];
        double gap=b.station-a.station;
        int lead=0,changes=0;
        for(int i=0;i<300*60&&!(a.done&&b.done);i++){
            f.step(true);
            if(a.done||b.done)continue;
            if(Math.abs(a.station-b.station)>2){
                int next=a.station>b.station?1:2;
                if(lead!=0&&lead!=next)changes++;
                lead=next;
            }
        }
        System.out.printf(Locale.ROOT,"%s,%s,%s,%.2f,%.2f,%.2f,%d,%d,%d,%d,%d%n",Fleet.KEYS[mode],
            !equal?"mixed":swap?"right":"left",alternate?"alt":"default",gap,a.time,b.time,
            f.rank(0),f.rank(1),changes,f.collisions,a.rescues+b.rescues);
        if(!a.done||!b.done)throw new AssertionError("Did not finish "+Fleet.KEYS[mode]);
    }
    private void putIn(boolean equal,boolean manual){
        Fleet f=start(Fleet.RIVER,equal,false,false);
        f.startTour();
        if(manual)f.castOff();
        double headStart=f.races[1].station;
        for(int i=0;i<60*30;i++){
            if(manual&&!f.castingOff)f.races[0].command(8,false);
            f.step(!manual);
        }
        System.out.printf(Locale.ROOT,"launch %s %s at 30 s: %.2f, %.2f m; first rival at %.2f s: %.2f m%n",
            equal?"equal":"mixed",manual?"W":"auto",f.races[0].station,f.races[1].station,-f.depart[1]/60.,headStart);
    }
    // Fixed steering exercise. Reconsider the heading twice a second,
    // using just one side on a bend and backwatering for a hard turn.
    private void sevenBoats(){
        Fleet f=new Fleet(Fleet.RIVER,6,new Crew(0),map,ilet,wood,drift,null,true,Weather.SUN,51,true,false,null);
        f.startTour();
        f.castOff();
        Race r=f.races[0];
        int key=0;
        for(int tick=0;tick<120*60;tick++){
            if(!f.castingOff){
                if(tick%30==0){
                    double s=r.station+10,d=r.river.center(s);
                    double e=Math.atan2(r.river.east(d,s)-r.boat.x,r.river.north(d,s)-r.boat.y)-r.boat.yaw;
                    e=Math.atan2(Math.sin(e),Math.cos(e))-1.1*r.boat.yawRate();
                    key=Math.abs(e)<.18?0:(e>0?1:-1)*(Math.abs(e)<.8?1:2);
                }
                if(Math.abs(key)==2)r.command(key>0?7:6,true);
                r.command(key==0?8:key>0?6:7,false);
            }
            f.step(false);
            if(f.tick%1800==0){
                double lead=-Double.MAX_VALUE;
                for(int i=1;i<f.races.length;i++)lead=Math.max(lead,f.races[i].station-r.station);
                System.out.printf(Locale.ROOT,"Seven boats, %d s: player %.2f m, best rival gap %+.2f m%n",
                        f.tick/60,r.station-f.start,lead);
            }
        }
    }
    public static void main(String[] args)throws Exception{
        EqualCrewStudy demo=new EqualCrewStudy();
        demo.sevenBoats();
        if(args.length==1&&args[0].equals("start"))return;
        for(boolean equal:new boolean[]{false,true})for(boolean manual:new boolean[]{true,false})demo.putIn(equal,manual);
        System.out.println("race,playerLane,crew,initialGap,playerSeconds,rivalSeconds,playerPlace,rivalPlace,leadChanges,contacts,rescues");
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST,Fleet.BUS}){
            demo.leg(mode,false,false,false);
            for(boolean alt:new boolean[]{false,true})for(boolean swap:new boolean[]{false,true})demo.leg(mode,true,swap,alt);
        }
    }
}
