package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import java.nio.file.Files;
import java.nio.file.Paths;

import static java.lang.Math.*;
import static org.junit.Assert.*;

/** The submerged port end of the real 485 m tree in the seven-crew jam. */
public class TimberPushTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }

    @Test public void bowOnObliqueTrunkBracesWithPortBowSeat()throws Exception{
        checkPush(483.84,-5.525,34,.53,15,0);
    }

    @Test public void trunkDirectlyUnderFloatBracesWithPortMiddleSeat()throws Exception{
        checkPush(485,-4.5,0,.4,10,2);
    }

    @Test public void middleSeatUnloadsTheFloatAndAdvancesPastAnIdleCrew()throws Exception{
        // A little farther upstream the middle slice stays loaded through the
        // response delay. Both crews drift until the first boot impulse.
        Fleet pushing=onTrunk(484.8,-4.55,0,.4,10);
        Fleet idle=onTrunk(484.8,-4.55,0,.4,10);
        Boat a=pushing.races[0].boat,b=idle.races[0].boat;
        pushing.races[0].command(2,false);
        double pushedLoad=0,idleLoad=0;
        int samples=0;
        for(int tick=0;tick<150&&samples<60;tick++){
            pushing.step(false);
            idle.step(false);
            for(int i=0;i<6;i++){
                assertFalse(a.stroking(i));
                assertFalse(b.busy(i));
                if(i!=2)assertFalse(a.busy(i));
            }
            if(samples==0&&a.push(2).impulse()==0)continue;
            // Vertical reaction on the hull integrated for one second, in N·s.
            pushedLoad+=a.timberLoad()*Fleet.DT;
            idleLoad+=b.timberLoad()*Fleet.DT;
            samples++;
        }
        assertEquals("a real kick must start the measurement",60,samples);
        assertTrue("control float must bear weight on the trunk",idleLoad>0);
        assertTrue("boots must relieve the float",pushedLoad<.95*idleLoad);
        assertTrue("the kick must help downstream progress",a.station>b.station+.01);
    }

    private static Fleet at(double s,double x,double degrees,double speed,int settle)throws Exception{
        Fleet fleet=new Fleet(Fleet.JAM,6,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),"UTF-8"),asset("ilet-drift.bin"),new String(asset("flood.json"),"UTF-8"),
                true,Weather.CLOUD,51,true,false,null);
        Race r=fleet.races[0];
        Boat b=r.boat;
        double yaw=r.river.direction(s)+toRadians(degrees);
        r.station=s;
        b.restoreMotion(new double[]{s,r.river.east(x,s),r.river.north(x,s),0,
                speed*sin(yaw),speed*cos(yaw),0,cos(-yaw/2),0,0,sin(-yaw/2),0,0,0});
        for(int i=0;i<settle;i++)fleet.step(false);
        return fleet;
    }
    private static Fleet onTrunk(double s,double x,double degrees,double speed,int settle)throws Exception{
        Fleet fleet=at(s,x,degrees,speed,settle);
        Boat b=fleet.races[0].boat;
        assertTrue(b.grounded());
        assertTrue(b.minDepth(-1)<.15);
        assertTrue(b.minDepth(1)>1);
        return fleet;
    }

    private static void checkPush(double s,double x,double degrees,double speed,int settle,int nearest)throws Exception{
        Fleet fleet=onTrunk(s,x,degrees,speed,settle);
        Race r=fleet.races[0];
        Boat b=r.boat;
        // Orders arrive at different ticks. Observe each seat over one command.
        r.command(8,false);
        boolean[] pushed=new boolean[6],paddled=new boolean[6];
        double impulse=0;
        for(int tick=0;tick<90;tick++){
            fleet.step(false);
            for(int i=0;i<6;i++){
                pushed[i]|=b.push(i).active();
                paddled[i]|=b.stroking(i);
            }
            impulse=max(impulse,b.push(nearest).impulse());
        }
        for(int i=0;i<6;i++){
            assertEquals("push at seat "+i,i==nearest,pushed[i]);
            assertEquals("paddle at seat "+i,i!=nearest,paddled[i]);
        }
        assertTrue("boot must transfer force to the hull",impulse>0);
    }

    @Test public void aLowBowContactNeedsTheStarboardPaddlerEvenBesideTheLeftBank()throws Exception{
        Fleet f=at(483.55,-7.90,11.15,0,120);
        Race r=f.races[0];
        assertFalse(r.boat.grounded());
        assertTrue(r.onWood());
        assertEquals(.58,r.boat.minDepth(-1),.005);
        assertEquals(1.30,r.boat.minDepth(1),.005);
        assertEquals(1<<1,r.footSeats(false));
        r.command(8,false);
        for(int i=0;i<49;i++)f.step(false);
        assertEquals(1<<1,r.footSeats(true));
        assertFalse(r.boat.stroking(1));
        assertTrue(r.boat.push(1).impulse()>0);
    }

    @Test public void portBackwaterAndStarboardDriveClearThePocketWithoutRescue()throws Exception{
        for(boolean tired:new boolean[]{false,true}){
            Fleet f=at(483.55,-7.90,11.15,0,120);
            Race r=f.races[0];
            if(tired){
                // Four limited paddlers. Two have recovered to 66% fatigue
                // but have not cleared the 60% reserve recovery threshold.
                double[] debt={.72,.74,.24,.72,.36,.74};
                for(int i=0;i<6;i++){
                    CrewEffort p=f.orders[0].effort(i);
                    for(int k=0;k<60;k++)p.tick((105+2200*debt[i])/60);
                    if(debt[i]==.72)for(int k=0;k<240;k++)p.tick(0);
                    assertEquals(debt[i]>.70,p.limited());
                }
            }
            for(int tick=0;tick<18*60;tick++){
                UshuGame.paddleKeys(r,true,false,false,false,true,false,true);
                f.step(false);
            }
            assertTrue(r.river.offset(r.boat.x,r.boat.y,r.station)>-5);
            assertEquals(0,r.rescues);
            assertTrue("stern cleared the 485 m trunk",r.station>485+Boat.LENGTH/2);
        }
    }
}
