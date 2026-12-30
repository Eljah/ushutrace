package ru.eljah.ushu;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Local automatic crews, two shoals around the Ilet railway bridge.
 * Run from the repository root with core and gdx on the classpath.
 * Pass "swap" to repeat the two-boat run with the starting order reversed. */
public final class IletDetourStudy {
    private static byte[] asset(String name)throws IOException{
        return Files.readAllBytes(Paths.get("core/src/main/resources/assets",name));
    }
    private static Fleet trial(int boats,int lead,int spacing,boolean reverse)throws IOException{
        Fleet f=new Fleet(Fleet.RIVER,boats-1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),StandardCharsets.UTF_8),asset("ilet-drift.bin"),null,
                true,Weather.SUN,0x52f6307,true,false,null);
        for(Race r:f.races){
            int i=r.slot;
            r.startAt(f.crews[i],lead-(reverse?boats-1-i:i)*spacing);
            // Clear the early starter's queued strokes and previous effort.
            f.orders[i]=new MatchOrders(f.crews[i]);
            f.orders[i].seed(i);
            f.depart[i]=-600;
            f.day[i]=2;
            f.nextCamp[i]=f.limit;
        }
        int finished=0;
        while(finished<boats&&f.tick<980*60){
            f.step(true);
            for(Race r:f.races)if(!r.done&&r.station>=48552){
                r.done=true;
                finished++;
            }
        }
        if(finished!=boats)throw new AssertionError("Only "+finished+" of "+boats+" finished");
        return f;
    }
    private static void report(int boats)throws IOException{
        int lead=boats==8?48219:48228,spacing=boats==8?12:18;
        Fleet f=trial(boats,lead,spacing,false);
        int rescues=0;
        for(Race r:f.races)rescues+=r.rescues;
        System.out.printf(Locale.ROOT,"%d,%d,%d,%d,%d,%d,%.2f%n",
                boats,lead,spacing,boats,rescues,f.collisions,f.tick/60.);
    }
    public static void main(String[] args)throws IOException{
        if(args.length==1&&args[0].equals("swap")){
            System.out.println("player_first,slot,seconds,rescues");
            for(boolean reverse:new boolean[]{false,true})
                for(Race r:trial(2,48228,18,reverse).races)
                    System.out.printf(Locale.ROOT,"%b,%d,%.2f,%d%n",!reverse,r.slot,r.time,r.rescues);
            return;
        }
        System.out.println("boats,lead_m,spacing_m,finished,rescues,contacts,seconds");
        report(2);
        report(4);
        report(8);
    }
}
