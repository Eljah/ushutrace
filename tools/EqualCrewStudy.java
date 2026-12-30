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
        if(manual&&equal)f.castOff();
        double headStart=f.races[1].station;
        for(int i=0;i<60*30;i++){
            if(manual&&!f.castingOff)f.races[0].command(8,false);
            f.step(!manual);
        }
        System.out.printf(Locale.ROOT,"launch %s %s at 30 s: %.2f, %.2f m; first rival at %.2f s: %.2f m%n",
            equal?"equal":"mixed",manual?"W":"auto",f.races[0].station,f.races[1].station,-f.depart[1]/60.,headStart);
    }
    public static void main(String[] args)throws Exception{
        EqualCrewStudy demo=new EqualCrewStudy();
        for(boolean equal:new boolean[]{false,true})for(boolean manual:new boolean[]{true,false})demo.putIn(equal,manual);
        System.out.println("race,playerLane,crew,initialGap,playerSeconds,rivalSeconds,playerPlace,rivalPlace,leadChanges,contacts,rescues");
        for(int mode:new int[]{Fleet.BOB,Fleet.FEST,Fleet.BUS}){
            demo.leg(mode,false,false,false);
            for(boolean alt:new boolean[]{false,true})for(boolean swap:new boolean[]{false,true})demo.leg(mode,true,swap,alt);
        }
    }
}
