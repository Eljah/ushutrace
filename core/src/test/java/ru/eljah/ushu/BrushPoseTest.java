package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class BrushPoseTest {
    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }

    @Test public void theSpineYieldsBeforeTheSeatSlidesAndTheInsideFootBraces(){
        for(int seat=0;seat<6;seat++){
            RowPose r=new RowPose();
            r.resting=true;
            LegPose leg=new LegPose();
            double x=Boat.seatX(seat),y=Boat.seatY(seat),side=signum(x);
            double previous=y+1;
            for(int step=0;step<=100;step++){
                r.recoil(seat,step*.01);
                assertTrue(r.head.y<previous);
                previous=r.head.y;
                assertEquals(.49,distance(r.hip,r.neck),1e-7);
                assertEquals(.21,distance(r.head,r.neck),1e-7);
                assertEquals(1,r.axis.norm(),1e-7);
                assertEquals(RowPose.TOP,distance(r.blade,r.in.hand),1e-7);
                if(step<=38)assertEquals(y,r.hip.y,1e-7);
                if(step>=48)assertTrue(r.out.hand.z>r.head.z);
                for(int sign=-1;sign<=1;sign+=2){
                    RowPose.Arm arm=sign==side?r.out:r.in;
                    assertEquals(RowPose.UPPER_ARM,distance(arm.root,arm.elbow),1e-7);
                    assertEquals(RowPose.FOREARM,distance(arm.hand,arm.elbow),1e-7);
                    leg.solve(seat,sign,4.8,r);
                    assertEquals(r.hip.y,leg.hip.y,1e-7);
                    assertEquals(LegPose.THIGH,distance(leg.hip,leg.knee),1e-7);
                    assertEquals(LegPose.SHIN,distance(leg.knee,leg.ankle),1e-7);
                    if(sign!=side)assertTrue(leg.ankle.y>y+.3);
                }
            }
            assertTrue(r.head.y<y-.55);
            assertTrue((r.head.x-x)*side>Boat.PONTOON_RADIUS);
        }
    }

    @Test public void shootsSpringPastRestAndSettleAfterRelease(){
        assertEquals(1,BrushArt.spring(1),1e-7);
        assertTrue(BrushArt.spring(.75)<-.45);
        assertTrue(BrushArt.spring(.5)>0);
        assertEquals(0,BrushArt.spring(0),1e-7);
    }
}
