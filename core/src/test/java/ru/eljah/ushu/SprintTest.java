package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import java.nio.file.Files;
import java.nio.file.Paths;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SprintTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }

    private static Race start(boolean pocket)throws Exception{
        Fleet f=new Fleet(Fleet.JAM,1,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),new String(asset("flood.json"),"UTF-8"),
                true,Weather.CLOUD,51,true,false,null);
        Race r=f.races[0];
        double s=pocket?483.55:467,x=pocket?-7.90:r.river.center(s);
        double yaw=r.river.direction(s)+toRadians(pocket?11.15:0);
        r.station=s;
        r.boat.restoreMotion(new double[]{s,r.river.east(x,s),r.river.north(x,s),0,0,0,0,
                cos(-yaw/2),0,0,sin(-yaw/2),0,0,0});
        // Settle against the trunk only in the pocket. Open water starts at rest.
        if(pocket){
            for(int i=0;i<120;i++)f.stepMask(0);
            assertTrue(r.onWood());
            assertTrue(hypot(r.boat.vx,r.boat.vy)<.01);
        }
        return r;
    }

    private static double peakSpeedOverTwoSeconds(Race r){
        double peak=0;
        for(int i=0;i<120;i++){
            r.fleet.stepMask(0);
            peak=max(peak,hypot(r.boat.vx,r.boat.vy));
        }
        return peak;
    }

    @Test public void oneShiftWBeatsThePreviousSprintInSpeedAndDistance()throws Exception{
        Race old=start(false),dash=start(false);
        old.voiceCommand(8,false,1.21,1.72);
        UshuGame.paddleKeys(dash,true,false,false,false,false,false,true);
        double oldPeak=peakSpeedOverTwoSeconds(old),newPeak=peakSpeedOverTwoSeconds(dash);
        assertTrue(newPeak>1.20*oldPeak);
        assertTrue(dash.station>old.station+.20);
    }

    @Test public void oneShiftSBacksFartherOffTheTrunkThanOrdinaryS()throws Exception{
        Race normal=start(true),dash=start(true);
        double stuck=dash.station;
        UshuGame.paddleKeys(normal,false,true,false,false,false,false,false);
        UshuGame.paddleKeys(dash,false,true,false,false,false,false,true);
        for(int i=0;i<120;i++){
            normal.fleet.stepMask(0);
            dash.fleet.stepMask(0);
        }
        assertEquals(0,dash.rescues);
        assertFalse(dash.onWood());
        assertTrue(stuck-dash.station>.25);
        assertTrue(normal.station-dash.station>.15);
    }

    @Test public void shiftWWithQOrEReversesOnlyTheSelectedSide()throws Exception{
        for(boolean port:new boolean[]{true,false}){
            Race r=start(false);
            Boat b=r.boat;
            double heading=b.yaw;
            double[] travel=new double[6],last=new double[6];
            UshuGame.paddleKeys(r,true,false,false,false,port,!port,true);
            for(int tick=0;tick<120;tick++){
                r.fleet.stepMask(0);
                for(int i=0;i<6;i++){
                    if(tick>0&&b.bladeZ(i)<0)travel[i]+=b.bladeY(i)-last[i];
                    last[i]=b.bladeY(i);
                }
            }
            for(int i=0;i<6;i++){
                // Backwater moves the immersed blade towards the bow.
                boolean back=(i%2==0)==port;
                assertTrue("blade travel at seat "+i,(back?1:-1)*travel[i]>(i/2==1?1.6:2));
            }
            assertTrue((port?-1:1)*(b.yaw-heading)>toRadians(20));
        }
    }
}
