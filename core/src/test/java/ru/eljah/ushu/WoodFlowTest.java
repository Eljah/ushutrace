package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class WoodFlowTest {
    private static class Pool implements Flow {
        public double left(double s){return -8;}
        public double right(double s){return 8;}
        public double center(double s){return 0;}
        public double width(double s){return 16;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 1.6;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 1;}
    }
    private final Flow f=new Pool();
    // At this station the starboard trunk slopes across the waterline.
    private static TreeGap gap(Flow f){return new TreeGap(f,13,-2,2,0,false,false);}
    private final TreeGap g=gap(f);
    private final WoodFlow flow=new WoodFlow(f,new TreeGap[]{g},null);

    @Test public void onlyTheShallowSubmergedPartSupportsTheFloat(){
        Boat boat=new Boat(f);
        boat.surface(flow);
        // Place one station of the right tube above each part.
        for(double x:new double[]{2.5,4,6}){
            boat.reset(12.8,x-Boat.PONTOON_OFFSET);
            double h=boat.minDepth(1);
            assertEquals(flow.at(x,13).depth,h,1e-8);
            assertEquals(1.6,f.depth(x,13),0); // original bed is unchanged
            if(x==2.5)assertTrue(h>.30&&h<.35);
            if(x==4)assertTrue(h>.10&&h<.13);
            if(x==6)assertEquals(0,h,0);
            boat.step(.002);
            assertEquals(x!=2.5,boat.grounded());
            assertEquals(x==6,g.touches(boat));
            assertEquals(0,boat.contacts);
        }
    }

    @Test public void jetsBypassTheEndAndOvertopSubmergedBark(){
        WoodFlow.Patch p=flow.patch(g.starboard);
        // The flux lost along the beam returns through its open ends.
        assertEquals(0,p.psi[p.psi.length-1],1e-10);
        assertTrue(flow.at(3,12).u<-.05);
        assertTrue(flow.at(3,14).u>.05);
        assertTrue(flow.at(3,12).v<1);
        assertTrue(flow.at(2,13).v>1.15);
        double crest=flow.at(3,13).v;
        assertTrue(crest>1.05&&crest<1.3);
        assertEquals(0,flow.at(6,13).v,.005);
        assertEquals(0,flow.at(3,8).u,0);
        assertEquals(1,flow.at(3,8).v,0);
        assertEquals(1.6,flow.at(3,8).depth,0);
    }

    @Test public void quietWaterAndDistantWoodGenerateNoSurf(){
        Boat b=new Boat(f);
        b.reset(13,3);
        assertTrue(flow.noise(b)>.3&&flow.noise(b)<1);
        b.reset(40,3);
        assertEquals(0,flow.noise(b),0);
        Flow still=new Pool(){public double vy(double x,double y){return 0;}};
        WoodFlow quiet=new WoodFlow(still,new TreeGap[]{gap(still)},null);
        b.reset(13,3);
        assertEquals(0,quiet.noise(b),0);
        assertEquals(0,quiet.at(2,13).u,0);
        assertEquals(0,quiet.at(2,13).v,0);
    }

    @Test public void cameraAndBoatSampleTheSameLocalCurrentOnABend()throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        Race race=new Race(river,TreeGapTest.inventory());
        int submerged=0,streams=0;
        for(TreeGap gap:race.gaps)for(FallenTree t:new FallenTree[]{gap.port,gap.starboard}){
            WoodFlow.Patch p=race.wood.patch(t);
            for(WoodFlow.Trace trace:p.traces(race.wood)){
                if(trace==null||trace.last==trace.first)continue;
                streams++;
                for(int i=trace.first;i<=trace.last;i++){
                    double x=trace.x[i],y=trace.y[i],s=river.station(x,y,t.rootStation+(p.end-t.rootStation)*trace.u);
                    assertTrue(river.waterDepth(river.offset(x,y,s),s)>0);
                }
            }
            for(double u=.15;u<.99;u+=.1){
                double x=t.x(u),y=t.y(u),s=river.station(x,y,t.rootStation+(p.end-t.rootStation)*u);
                river.locate(s);
                Boat.Water world=new Boat.Water();
                world.depth=river.depth(x,y);
                world.u=river.vx(x,y);world.v=river.vy(x,y);
                race.wood.adjust(x,y,s,world);
                Boat.Water local=race.wood.at(river.offset(x,y,s),s);
                double a=river.direction(s);
                assertEquals(local.depth,world.depth,1e-6);
                assertEquals(local.u,world.u*cos(a)-world.v*sin(a),1e-6);
                assertEquals(local.v,world.u*sin(a)+world.v*cos(a),1e-6);
                if(world.depth>.01&&world.depth<river.depth(x,y))submerged++;
            }
        }
        assertTrue(submerged>0&&streams>20);
    }
}
