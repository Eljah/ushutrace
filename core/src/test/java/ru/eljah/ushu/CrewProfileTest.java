package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrewProfileTest {
    @Test public void everyTraitMatchesTheVersionedRoster() throws Exception {
        List<String> lines=Files.readAllLines(Paths.get("../docs/data/crew-profiles-v"+CrewProfile.VERSION+".csv"));
        assertEquals("id,name,kLearn,kDrop,kHungry,kWeather,kWet,kH,kSat,kEat,kDrink,kChange,kTask",lines.get(0));
        assertEquals(9,Crew.TEAM.length);
        assertEquals(Crew.TEAM.length+1,lines.size());
        for(int id=0;id<Crew.TEAM.length;id++){
            String[] row=lines.get(id+1).split(",",-1);
            assertEquals(id,Integer.parseInt(row[0]));
            assertEquals(Crew.TEAM[id].name,row[1]);
            CrewProfile p=CrewProfile.of(id);
            assertSame(p,CrewProfile.of(id));
            double[] values={p.kLearn,p.kDrop,p.kHungry,p.kWeather,p.kWet,p.kH,p.kSat,
                p.kEat,p.kDrink,p.kChange,p.kTask};
            assertEquals(values.length+2,row.length);
            for(int i=0;i<values.length;i++){
                assertEquals(row[1]+" trait "+i,Double.parseDouble(row[i+2]),values[i],0);
                assertTrue(values[i]>=.70&&values[i]<=1.40);
            }
        }
        assertThrows(IllegalArgumentException.class,()->CrewProfile.of(-1));
        assertThrows(IllegalArgumentException.class,()->CrewProfile.of(Crew.TEAM.length));
    }

    @Test public void durationsRoundUpOnlyOnceAtSixtyHertz(){
        assertEquals(1440,CrewProfile.durationTicks(30,CrewProfile.of(0).kWeather));
        assertEquals(576,CrewProfile.durationTicks(12,CrewProfile.of(1).kWet));
        assertEquals(4500,CrewProfile.durationTicks(60,CrewProfile.of(4).kSat));
        assertEquals(1486,CrewProfile.durationTicks(26,CrewProfile.of(5).kChange));
        assertEquals(4115,CrewProfile.durationTicks(72,CrewProfile.of(5).kChange));
        assertEquals(2134,CrewProfile.durationTicks(32,CrewProfile.of(5).kEat));
        for(int speed=70;speed<=140;speed++)for(int seconds:new int[]{0,3,4,5,6,12,26,30,32,60,72,400000}){
            long scaled=6000L*seconds;
            long ticks=CrewProfile.durationTicks(seconds,speed/100.);
            assertTrue((ticks-1)*speed<scaled&&scaled<=ticks*speed);
        }
        assertThrows(IllegalArgumentException.class,()->CrewProfile.durationTicks(Integer.MAX_VALUE,1));
        assertThrows(IllegalArgumentException.class,()->CrewProfile.durationTicks(-1,1));
        assertThrows(IllegalArgumentException.class,()->CrewProfile.durationTicks(1,0));
    }
}
