package ru.eljah.ushu;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class TreeGapTest {
    static String inventory(){
        try(BufferedReader br=new BufferedReader(new InputStreamReader(
                TreeGapTest.class.getResourceAsStream("/assets/wood.json"),StandardCharsets.UTF_8))){
            StringBuilder json=new StringBuilder();
            for(String s;(s=br.readLine())!=null;)json.append(s);
            return json.toString();
        }catch(IOException ex){throw new AssertionError(ex);}
    }

    private static class Channel implements Flow {
        public double left(double s){return center(s)-.5*width(s);}
        public double right(double s){return center(s)+.5*width(s);}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double s){return 1;}
        public double vx(double x,double s){return 0;}
        public double vy(double x,double s){return 1;}
    }

    @Test public void atlasAndPlayableWoodUseTheSamePoints() throws Exception {
        JsonValue game=new JsonReader().parse(inventory());
        assertTrue(game.get("wood").size>0);
        // The full reactor produces metadata before the core tests. Core also builds alone.
        Path meta=Paths.get("../hydro/target/atlas/data/meta.json");
        if(Files.exists(meta)){
            JsonValue data=new JsonReader().parse(new String(Files.readAllBytes(meta),StandardCharsets.UTF_8));
            assertEquals(data.getInt("across"),game.getInt("across"));
            assertEquals(data.getInt("step"),game.getInt("step"));
            assertEquals(data.get("wood").toString(),game.get("wood").toString());
        }
        Race r=new Race(MappedCourseTest.open(99300),inventory());
        boolean located=false;
        for(TreeGap g:r.gaps)if(g.wood&&g.s==255&&g.fromLeft)located=true;
        assertTrue("atlas row 19911 on the left bank",located);
    }

    @Test public void repeatedReachesMatchAndOpeningsFitTheBoat()throws Exception{
        int high=0,bends=0;
        for(double start:new double[]{42000,GeoRiver.START,99300,121105,139580}){
            Flow f=MappedCourseTest.open(start);
            Race r=new Race(f,inventory()),repeat=new Race(f,inventory());
            assertTrue(r.gaps.length>0);
            assertEquals(r.gaps.length,repeat.gaps.length);
            for(int i=0;i<r.gaps.length;i++){
                TreeGap g=r.gaps[i];
                assertEquals(g.s,repeat.gaps[i].s,0);
                assertEquals(g.left,repeat.gaps[i].left,0);
                assertEquals(g.right,repeat.gaps[i].right,0);
                assertEquals(g.height,repeat.gaps[i].height,0);
                if(i>0)assertTrue(g.s-r.gaps[i-1].s>=19);
                assertTrue(f.left(g.s)<g.left&&g.left<g.right&&g.right<f.right(g.s));
                assertTrue(r.half(i)>1.20);
                assertTrue(f.waterDepth(r.centre(i)-.89,g.s)>=.18);
                assertTrue(f.waterDepth(r.centre(i)+.89,g.s)>=.18);
                if(g.overhead()){assertTrue(g.height>=1.72);high++;}
                if(Math.abs(Math.sin(f.direction(g.s)-f.direction(g.s-17)))>.35)bends++;
            }
        }
        assertTrue(high>0&&bends>0);
    }

    @Test public void noConstrictionInANarrowChannelAndFinishAlwaysAt600(){
        Race r=new Race(new Channel(){public double width(double s){return 4.5;}});
        assertEquals(0,r.gaps.length);
        assertFalse(r.visible(0));
        r.boat.y=599.8;r.step(.1);
        assertFalse(r.done);
        r.step(.3);assertTrue(r.done);
    }

    @Test public void theNextOpeningIsHiddenByLandAndCannotSteerThePilot(){
        Channel f=new Channel(){
            public double center(double s){return 20*Math.pow(Math.sin(s*Math.PI/20),2);}
        };
        Race r=new Race(f);
        assertTrue(r.lineOfSight(f.center(2),2));
        assertFalse(r.lineOfSight(0,20));
        assertFalse(r.lineOfSight(0,43));
        r.gaps[0]=new TreeGap(f,20,-1,5,0,false,true);
        assertFalse(r.visible(0));
        assertEquals(f.center(8),r.aim(8),0);
        r.station=r.boat.y=18;
        r.boat.x=f.center(18);
        assertTrue(r.visible(0));
        assertTrue(r.aim(8)>f.center(26));
    }

    @Test public void cameraSeesDownTheStraightWithoutExtendingThePilotRange(){
        Channel f=new Channel();
        assertTrue(TreeGap.unobstructed(f,0,0,0,4,85));
        assertFalse(TreeGap.clearRay(f,0,0,0,4,85));
        assertTrue(TreeGap.clearRay(f,0,0,0,4,42));
    }

    @Test public void aMappedBendHidesThenRevealsOverheadTimber() throws Exception {
        Flow f=MappedCourseTest.open(42000);
        Race r=new Race(f,inventory());
        boolean hidden=false;
        for(int i=0;i<r.gaps.length;i++){
            TreeGap g=r.gaps[i];
            if(!g.overhead()||g.s<42)continue;
            r.station=g.s-42;
            r.boat.x=f.east(0,r.station);r.boat.y=f.north(0,r.station);
            if(r.visible(i))continue;
            hidden=true;
            r.station=g.s-10;
            r.boat.x=f.east(0,r.station);r.boat.y=f.north(0,r.station);
            assertTrue(r.visible(i));
        }
        assertTrue(hidden);
    }

    @Test public void beamYawAndHeadroomChangeTheSamePassage(){
        Channel f=new Channel();
        Boat straight=new Boat(f);
        TreeGap g=new TreeGap(f,0,-1.7,1.7,1.72,false,true);
        assertFalse(g.touches(straight));
        straight.z=.24;
        assertTrue("top of crew hits the log",g.touches(straight));
        assertFalse(new TreeGap(f,0,-1.7,1.7,0,false,true).touches(straight));
        Boat crosswise=new Boat(new Channel(){public double direction(double s){return Math.PI/2;}});
        assertTrue("a 4.8 m side cannot fit a 3.4 m slot",g.touches(crosswise));
        straight.z=0;
        straight.x=1.0;
        assertTrue(straight.x<g.right&&g.touches(straight));
    }

    @Test public void logContactSlowsTheHullAndCostsOnlyOnce(){
        Race r=new Race(new Channel());
        TreeGap g=r.gaps[0];
        r.boat.x=g.left+.45;
        r.boat.y=g.s-1.9;
        r.step(.01);
        assertTrue(r.station<g.s);
        assertEquals(1,r.treeContacts);
        assertEquals(10,r.penalty());
        assertTrue(r.boat.vy<.5);
        r.step(.5);
        assertEquals(1,r.treeContacts);
        r.boat.y=g.s+4;
        r.step(.01);
        assertEquals(1,r.next);
        assertEquals(0,r.hits);
        assertEquals(10,r.penalty());
        assertEquals(0,r.boat.contacts);
    }
}
