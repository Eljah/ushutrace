package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class CrewCuesTest {
    private static class Channel implements Flow {
        int samples;
        boolean flat;
        public double left(double s){return -8.5;}
        public double right(double s){return 8.5;}
        public double center(double s){return 0;}
        public double width(double s){return 17;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){
            samples++;
            return flat||Math.abs(x-3)<.7?1:Math.abs(x+3)<.7?.99:.5;
        }
    }

    @Test public void onlyManualCrewsSeeTheLocalBubbleStrip(){
        Channel f=new Channel();
        Race r=new Race(f);
        r.wood=new WoodFlow(f,new TreeGap[0],null);
        r.boat.x=3;
        f.samples=0;
        assertEquals(0,CrewCues.observe(r,false));
        assertEquals(0,f.samples);
        assertEquals(CrewCues.BUBBLES,CrewCues.observe(r,true));
        assertTrue(f.samples<=WaterFootprint.BANDS+1);
        // The starboard tube overlaps the strip while the centre does not.
        r.boat.x=1.65;
        assertEquals(CrewCues.BUBBLES,CrewCues.observe(r,true));
        r.boat.x=-3;
        assertEquals(0,CrewCues.observe(r,true));
        f.flat=true;
        r.boat.x=0;
        assertEquals(0,CrewCues.observe(r,true));
    }

    @Test public void onlyTheCrewsOwnVisibleWarningCountsAndOnlyAhead()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        Fleet fleet=new Fleet(Fleet.BENDS,1,new Crew(0),map,null,null,null,null);
        Race r=fleet.races[1];
        MatchOrders orders=fleet.orders[1];
        r.station=160;
        r.boat.reset(r.station,0);
        assertEquals(0,CrewCues.observe(r,false));
        orders.drain(r,0,true);
        assertEquals(5,orders.brush.distance(),1e-6);
        assertEquals(CrewCues.BRUSH,CrewCues.observe(r,false));
        assertEquals(CrewCues.BRUSH,CrewCues.observe(r,true)&CrewCues.BRUSH);
        assertEquals(0,CrewCues.observe(fleet.races[0],false));
        r.station=166;
        r.boat.reset(r.station,0);
        orders.drain(r,1,true);
        assertEquals(0,CrewCues.observe(r,false));
    }
}
