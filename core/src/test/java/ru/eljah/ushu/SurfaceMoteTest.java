package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class SurfaceMoteTest {
    private static class Channel implements Flow {
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double s){return Math.abs(x)<1?0:1;}
        public double vx(double x,double s){return 0;}
        public double vy(double x,double s){return x<0?.43:.92;}
    }

    @Test public void bothSidesMoveAtLocalSpeedAndDrySeedsAreRecycled(){
        Flow r=new Channel();
        WoodFlow flow=new WoodFlow(r,new TreeGap[0],null);
        SurfaceMote m=new SurfaceMote();
        int left=0,right=0,dry=0;
        for(int i=0;i<SurfaceMote.COUNT;i++){
            m.reset(r,i,0);
            double x=m.east,y=m.north;
            if(r.depth(x,y)==0){
                dry++;
                assertFalse(m.step(r,flow,0,0));
                assertNotEquals(x,m.east,0);
            }else if(y<39){
                if(x<0)left++;else right++;
                assertTrue(m.step(r,flow,0,0));
                for(int frame=0;frame<30;frame++)assertTrue(m.step(r,flow,0,1./30));
                assertEquals(x,m.east,1e-8);
                assertEquals(r.vy(x,y),m.north-y,1e-8);
            }
        }
        assertTrue(left>100&&right>100&&dry>0);
    }

    @Test public void worldVelocityMatchesTheSurveyOnBendsAndInFloodedForest()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        GeoRiver r=GeoRiver.journey(map,GeoRiver.START);
        WoodFlow flow=new WoodFlow(r,new TreeGap[0],null);
        SurfaceMote m=new SurfaceMote();
        int wet=0,trees=0;
        for(double boat:new double[]{BendCourse.ORIGIN-r.origin(),GeoRiver.RAIL-r.origin()-15}){
            for(int i=0;i<SurfaceMote.COUNT;i++){
                m.reset(r,i,boat);
                if(!m.step(r,flow,boat,0))continue;
                // Walk the local inversion hint into the mote's section.
                double s=boat;
                for(int j=0;j<5;j++)s=r.station(m.east,m.north,s);
                r.locate(s);
                assertEquals(r.vx(m.east,m.north),m.ve,1e-7);
                assertEquals(r.vy(m.east,m.north),m.vn,1e-7);
                double d=r.offset(m.east,m.north,s);
                if(d<r.left(s)+r.floodplain(-1,s)||d>r.right(s)-r.floodplain(1,s))trees++;
                wet++;
            }
        }
        assertTrue(wet>500&&trees>80);
    }

    private static SurfaceMote.Peak survey(Flow r,WoodFlow water,int station){
        SurfaceMote.Peak peak=new SurfaceMote.Peak();
        peak.begin(r.stripCenter(9,station)-r.stripCenter(8,station));
        for(int i=0;i<WaterFootprint.BANDS;i++){
            double x=r.stripCenter(i,station);
            peak.sample(x,water.at(x,station));
        }
        return peak;
    }

    @Test public void onlyTheFastestWetStripGetsBubblesEvenWithTwoSimilarJets(){
        SurfaceMote.Peak peak=new SurfaceMote.Peak();
        Boat.Water w=new Boat.Water();
        peak.begin(1);
        w.depth=.01;w.v=3;
        peak.sample(0,w);
        w.depth=.7;w.v=.99;
        peak.sample(-3,w);
        w.u=.6;w.v=.8;
        peak.sample(2,w);
        assertEquals(2,peak.x,0);
        assertEquals(1,peak.visibility(2,1),0);
        assertEquals(0,peak.visibility(-3,.99*.99),0);
        assertEquals(0,peak.visibility(2,.94*.94),0);
        // A flat or still surface has no distinct fast strip.
        peak.begin(1);
        peak.sample(0,w);
        assertEquals(0,peak.visibility(0,1),0);
    }

    @Test public void aLogCanCreateALocalPeakInAnOtherwiseUniformReach(){
        Flow r=new Channel(){
            public double depth(double x,double s){return 1.6;}
            public double vy(double x,double s){return 1;}
        };
        TreeGap gap=new TreeGap(r,13,-2,2,0,false,false);
        WoodFlow flow=new WoodFlow(r,new TreeGap[]{gap},null);
        SurfaceMote.Peak calm=survey(r,flow,8),jet=survey(r,flow,13);
        assertEquals(0,calm.visibility(0,1),0);
        assertTrue(jet.fastest>1.15*1.15);
        assertEquals(1,jet.visibility(jet.x,jet.fastest),0);
        assertEquals(0,jet.visibility(6,0),0);
    }

    @Test public void bubblesSwitchSidesWithTheStreamOnTheActualBends()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        String wood=new String(Files.readAllBytes(Paths.get("src/main/resources/assets/wood.json")),"UTF-8");
        Race race=Race.journey(map,GeoRiver.START,wood);
        Flow r=race.river;
        SurfaceMote.Peak[] peaks=new SurfaceMote.Peak[64];
        SurfaceMote bubble=new SurfaceMote(peaks);
        for(int start:new int[]{10255,10460}){
            race.startAt(new Crew(0),start);
            WoodFlow flow=race.wood;
            for(int s=start-10;s<=start+41;s++)peaks[s%peaks.length]=survey(r,flow,s);
            int seen=0;
            for(int i=2;i<SurfaceMote.COUNT;i+=8){
                bubble.reset(r,i,start);
                for(int j=0;j<30;j++){
                    if(!bubble.step(r,flow,start,1./30))continue;
                    double station=start;
                    for(int n=0;n<4;n++)station=r.station(bubble.east,bubble.north,station);
                    if(station<start||station>start+14)continue;
                    double x=r.offset(bubble.east,bubble.north,station);
                    assertTrue(start==10255?x>0:x<0);
                    assertTrue(bubble.foam>0);
                    seen++;
                }
            }
            assertTrue("Visible foam in the first fourteen metres",seen>80);
        }
    }
}
