package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

public class JamRetryTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private static Fleet jam(int bots)throws Exception{
        return new Fleet(Fleet.JAM,bots,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),
                new String(asset("flood.json"),"UTF-8"),true,Weather.CLOUD,3,true,false,null);
    }
    private static void pin(Race r,double station,double offset){
        r.boat.reset(station,offset);
        r.station=station;
    }

    @Test public void sixSimultaneousRequestsUseOneRestartSlotAtATime()throws Exception{
        Fleet f=jam(6);
        int last=-1,count=0;
        // Hold all seven abreast so all six captains time out on the same
        // tick. Exercise the actual decision, command queue and drain order.
        while(f.tick<25*60){
            for(Race r:f.races)if(r.rescues==0)
                pin(r,f.start,(r.slot%2==1?-3:3)*((r.slot+1)/2));
            f.step(false);
            int total=0;
            for(Race r:f.races)total+=r.rescues;
            if(total==count)continue;
            assertEquals(count+1,total);
            if(last>=0)assertTrue(f.tick-last>=10*60);
            last=f.tick;
            count=total;
        }
        assertEquals(2,count);
        assertEquals(0,f.races[0].rescues);
    }

    @Test public void intentionalWaitIsNotTimeSpentStranded()throws Exception{
        Fleet f=jam(1);
        Race following=f.races[1];
        while(f.tick<20*60&&following.rescues==0){
            pin(f.races[0],f.start+24,0);
            pin(following,f.start+18,0);
            f.step(false);
        }
        // About 5.4 seconds yielding, then a full 13 seconds of failed attempts.
        assertEquals(1,following.rescues);
        assertTrue(f.tick>=18*60);
    }

    @Test public void manualRescueIsAvailableDuringCooldownAndCannotGainGround()throws Exception{
        Fleet f=jam(1);
        Race r=f.races[0];
        double upstream=f.start-12;
        pin(r,upstream,0);
        f.nextRetry=f.tick+10*60;
        r.rescue();
        f.step(false);
        assertEquals(1,r.rescues);
        assertTrue(r.station<upstream+.1); // allow a single tick of current
    }
}
