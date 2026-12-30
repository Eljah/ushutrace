package ru.eljah.ushu;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

public class IletDetourTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }

    @Test public void bothEqualHelmsCanClearTheIslandAndTheNextBar()throws Exception{
        Fleet f=new Fleet(Fleet.RIVER,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),StandardCharsets.UTF_8),asset("ilet-drift.bin"),null,
                true,Weather.SUN,0x52f6307,true,false,null);
        for(Race r:f.races){
            int i=r.slot;
            r.startAt(f.crews[i],48228-18*i);
            f.orders[i]=new MatchOrders(f.crews[i]);
            f.orders[i].seed(i);
            f.depart[i]=-600;
            f.day[i]=2;
            f.nextCamp[i]=f.limit;
        }
        while(f.tick<420*60&&(!f.races[0].done||!f.races[1].done)){
            f.step(true);
            for(Race r:f.races)if(r.station>=48552)r.done=true;
        }
        for(Race r:f.races)assertTrue("Held up at "+r.station,r.station>=48552);
        assertTrue("Repeated groundings",f.races[0].rescues+f.races[1].rescues<=3);
    }
}
