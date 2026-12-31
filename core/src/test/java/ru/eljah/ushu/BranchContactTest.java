package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public final class BranchContactTest {
    private static Fleet approach(double speed)throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        String wood=new String(Files.readAllBytes(Paths.get("src/main/resources/assets/wood.json")),"UTF-8");
        Fleet fleet=new Fleet(Fleet.BENDS,6,new Crew(0),map,null,wood,null,null,true,Weather.CLOUD,51,true,false,null);
        Race r=fleet.races[0];
        r.station=162.6;
        r.boat.reset(r.station,0);
        double yaw=r.river.direction(r.station);
        double[] motion=r.boat.motion();
        motion[4]=sin(yaw)*speed;motion[5]=cos(yaw)*speed;
        r.boat.restoreMotion(motion);
        return fleet;
    }
    private static String encode(Fleet f){
        Snapshot s=new Snapshot();f.snapshot(s);return s.encode();
    }
    @Test public void slowPullOnTheRealBendResumesMidContactAndDuckingAvoidsIt()throws Exception{
        Fleet f=approach(.70),copy=approach(.70),safe=approach(.70);
        Brush b=f.orders[0].brush;
        CrewLife life=f.orders[0].life(1);
        safe.duck(0);
        int tick=0;
        while(tick<100&&!b.snagged(1)){f.step(false);safe.step(false);tick++;}
        assertTrue(b.snagged(1));
        assertTrue(b.blocked(1));
        assertTrue(life.mood()<.66);
        assertFalse(life.wet());
        for(int i=0;i<21;i++){f.step(false);safe.step(false);}
        assertTrue(b.extension(1)>.1&&b.extension(1)<.5);
        assertTrue(b.pull(1)>.4);
        assertFalse(life.wet());
        Snapshot s=new Snapshot(encode(f));copy.snapshot(s);s.end();
        int wait=21;
        while(!b.dragged(1)&&wait<100){
            f.step(false);copy.step(false);safe.step(false);wait++;
        }
        assertTrue(wait>40&&wait<65);
        assertTrue(b.dragged(1));
        assertEquals(.5,b.deflection(1),0);
        assertEquals(CrewLife.OVERBOARD,life.action());
        assertTrue(life.wet());
        assertEquals(encode(f),encode(copy));
        assertTrue(safe.races[0].station>f.races[0].station+.05);
        assertEquals(0,safe.orders[0].brush.hit);
        assertEquals(0,f.races[0].boat.damage.impactSpeed(),0);
        for(int i=0;i<480;i++)f.step(false);
        assertNotEquals(CrewLife.OVERBOARD,life.action());
    }

    @Test public void highSpeedAloneCannotThrowAPaddlerAndRockingDoesNotAccumulate()throws Exception{
        Fleet f=approach(0);
        Brush.Zone z=new Brush.Zone();z.set(f.races[0].river,0);
        Boat b=f.races[0].boat;
        CrewLife l=f.orders[0].life(0);
        for(int mode=0;mode<4;mode++){
            BranchContact c=new BranchContact();
            c.begin(0,0,1.57,4,0);
            assertTrue(c.snagged());
            assertEquals(240,c.remaining());
            c.advance(b,0,l,z,.22,0);
            for(int i=0;i<480;i++){
                if(i%2==0)c.tick();
                double along=mode==1?.08:mode==2?.22+.01*sin(i/4.):.22;
                c.advance(b,0,l,z,along,mode==3?.80:0);
                if(i==0&&(mode==1||mode==3))assertFalse(c.snagged());
            }
            assertFalse(c.snagged());
            assertFalse(c.blocked());
            assertFalse(l.wet());
        }
        BranchContact c=new BranchContact();
        c.begin(0,0,1.57,.2,0);
        for(int i=1;i<=300;i++){
            if(i%2==0)c.tick();
            c.advance(b,0,l,z,i/600.,0);
            if(i<300)assertFalse(c.dragged());
        }
        assertTrue(c.dragged());
        assertTrue(l.wet());
    }

    @Test public void sustainedCreepCanPullPastTheRecoveryTimer()throws Exception{
        Fleet f=approach(.05);
        Brush.Zone z=new Brush.Zone();z.set(f.races[0].river,0);
        CrewLife l=f.orders[0].life(0);
        BranchContact c=new BranchContact();
        c.begin(0,0,1.57,.05,0);
        for(int i=1;i<=1200;i++){
            if(i%2==0)c.tick();
            c.advance(f.races[0].boat,0,l,z,i/2400.,0);
            if(i<1200){
                assertTrue(c.blocked());
                assertTrue(c.snagged());
                assertFalse(l.wet());
            }
        }
        assertTrue(c.dragged());
        assertEquals(CrewLife.OVERBOARD,l.action());
    }

    @Test public void oneSideBrakesAndTurnsTheHullWithoutReverseThrustOrFrameDamage()throws Exception{
        Boat b=approach(1).races[0].boat;
        double nx=sin(b.yaw),ny=cos(b.yaw);
        double v=b.vx*nx+b.vy*ny;
        b.branchDrag(0,nx,ny,.4,1./120);
        assertTrue(b.vx*nx+b.vy*ny<v);
        assertTrue(b.yawRate()<0);
        for(int i=0;i<600;i++)b.branchDrag(0,nx,ny,.4,1./120);
        double stop=b.normalSpeed(b.worldX(Boat.seatX(0),Boat.seatY(0),1.26),
                b.worldY(Boat.seatX(0),Boat.seatY(0),1.26),b.worldZ(Boat.seatX(0),Boat.seatY(0),1.26),nx,ny);
        assertEquals(0,stop,1e-7);
        assertEquals(0,b.damage.impactSpeed(),0);
    }
}
