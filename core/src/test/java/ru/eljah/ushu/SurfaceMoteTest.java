package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class SurfaceMoteTest {
    private static final class Channel implements Flow {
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
}
