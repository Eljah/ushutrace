package ru.eljah.ushu;

import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class LegPoseTest {
    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }

    @Test public void kneeBendsWithFixedLengthsAndBootClearsTheTube(){
        LegPose leg=new LegPose();
        for(int seat=0;seat<6;seat++)for(int side=-1;side<=1;side+=2){
            double centre=Boat.seatX(seat);
            for(int tick=0;tick<=37*60;tick++){
                leg.solve(seat,side,tick/60.);
                assertEquals(LegPose.THIGH,distance(leg.hip,leg.knee),1e-9);
                assertEquals(LegPose.SHIN,distance(leg.knee,leg.ankle),1e-9);
                assertTrue(leg.knee.y>leg.hip.y);
                assertTrue(leg.knee.z>leg.ankle.z);
                // The straight part of BakeHull.tube has centre height .14
                // and radius .31. Check the boot's lower inside corner.
                double edge=side*(leg.ankle.x-centre)-.06;
                double sole=leg.ankle.z-.09;
                assertTrue(hypot(edge,sole-.14)>.31);
            }
        }
    }

    @Test public void shiftsAreSparseContinuousAndAlternateAcrossTheLoop(){
        LegPose rest=new LegPose(),current=new LegPose(),previous=new LegPose();
        int moving=0;
        for(int tick=0;tick<38*60;tick++){
            int active=0;
            for(int side=-1;side<=1;side+=2){
                rest.solve(1,side,0);
                previous.solve(1,side,tick/60.);
                current.solve(1,side,(tick+1)/60.);
                assertTrue(distance(previous.ankle,current.ankle)<.012);
                assertTrue(distance(previous.knee,current.knee)<.012);
                if(distance(rest.ankle,current.ankle)>0)active++;
            }
            assertTrue(active<=1);
            moving+=active;
        }
        assertTrue(moving>3*60 && moving<9*60);
        for(int seat=0;seat<6;seat++){
            int outside=Boat.seatX(seat)>0?1:-1;
            rest.solve(seat,outside,0);
            current.solve(seat,outside,4.8);
            assertTrue(current.ankle.y-rest.ankle.y>.20);
            rest.solve(seat,-outside,0);
            current.solve(seat,-outside,12.6);
            assertTrue(rest.ankle.y-current.ankle.y>.08);
            previous.solve(seat,-outside,4.8);
            previous.solve(seat,-outside,12.6);
            assertEquals(0,distance(current.knee,previous.knee),0);
        }
    }

    @Test public void everyTrouserAndBootViewHasPaintAndTransparency()throws IOException{
        BufferedImage image=ImageIO.read(getClass().getResource("/assets/laysan-legs.png"));
        assertEquals(1536,image.getWidth());
        assertEquals(1024,image.getHeight());
        for(int row=0;row<3;row++)for(int col=0;col<5;col++){
            int coverage=0;
            for(int y=0;y<341;y+=3)for(int x=0;x<307;x+=3)
                if((image.getRGB(col*307+x,row*341+y)>>>24)>70)coverage++;
            assertTrue(coverage>2000 && coverage<8500);
        }
    }
}
