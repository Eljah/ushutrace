package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.ShoreGrip;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class ShoreGripTest {
    private static class Canal implements Flow {
        double depth=.24,flow=.38;
        public double left(double s){return -5;}
        public double right(double s){return 5;}
        public double center(double s){return 0;}
        public double width(double s){return 10;}
        public double distance(double s){return s;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return flow;}
        public double depth(double x,double y){return abs(x)>4.3?depth:1;}
    }
    private static Boat near(Canal f,int seat){
        Boat b=new Boat(f,true);
        b.reset(150,signum(Boat.seatX(seat))*3.40);
        return b;
    }
    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }
    private static void checkArm(RowPose.Arm arm){
        assertEquals(RowPose.UPPER_ARM,distance(arm.root,arm.elbow),1e-6);
        assertEquals(RowPose.FOREARM,distance(arm.elbow,arm.hand),1e-6);
    }

    @Test public void onlyTheSeatOnTheShallowSideCanHoldAndTurnTheBoat(){
        Canal f=new Canal();
        for(int seat=0;seat<6;seat++){
            Boat b=near(f,seat);
            b.plant(seat,true);
            b.plant(seat^1,true);
            b.step(.24);
            assertFalse(b.grip(seat).holding());
            assertEquals(f.flow,b.vy,.002);
            b.step(.55);
            ShoreGrip g=b.grip(seat);
            assertTrue(g.holding());
            assertFalse(g.branch());
            assertFalse(b.grip(seat^1).holding());
            assertTrue(b.planted(seat^1));
            assertTrue(b.vy<f.flow-.07);
            assertTrue(b.yawRate()*signum(Boat.seatX(seat))>.03);
            assertTrue(g.load()>0&&g.load()<=1);
            assertEquals(-f.depth,g.z(),1e-8);
            assertEquals(0,b.contacts);
        }
    }

    @Test public void fastApproachBreaksFreeWithoutTeleportingOrRepeatedGrabs(){
        Canal f=new Canal();
        f.flow=1.7;
        Boat b=near(f,3);
        b.plant(3,true);
        b.step(.38);
        assertTrue(b.grip(3).holding());
        double speed=b.vy;
        for(int i=0;i<60&&!b.grip(3).slipped();i++)b.step(1./120);
        assertTrue(b.grip(3).slipped());
        assertFalse(b.grip(3).holding());
        assertTrue(b.vy>speed-.26);
        b.step(.50);
        assertFalse(b.planted(3));
        assertTrue(b.grip(3).slipped());
        b.step(2);
        assertFalse(b.grip(3).slipped());
        assertFalse(b.busy(3));
    }

    @Test public void plantedTipPivotsInSandWhileTheBoatMovesAndTheWristsStayOnTheShaft(){
        Canal f=new Canal();
        for(int seat=0;seat<6;seat++)for(double depth:new double[]{.07,.24,.45}){
            f.depth=depth;
            Boat b=near(f,seat);
            b.plant(seat,true);
            ShoreGrip g=b.grip(seat);
            RowPose pose=new RowPose();
            double start=b.y;
            for(int j=0;j<116;j++){
                b.step(1./120);
                pose.update(b,seat,seat,j/120.);
                checkArm(pose.out);checkArm(pose.in);
                assertEquals(RowPose.TOP,distance(pose.blade,pose.in.hand),1e-6);
                assertEquals(RowPose.LOWER,distance(pose.blade,pose.out.hand),1e-6);
                if(j<45)continue;
                assertTrue(g.holding());
                RowPose.Point toe=new RowPose.Point();
                toe.along(pose.blade,pose.axis,-ShoreGrip.TOE);
                assertEquals(g.x(),b.worldX(toe.x,toe.y,toe.z),.0001);
                assertEquals(g.y(),b.worldY(toe.x,toe.y,toe.z),.0001);
                assertEquals(g.z(),b.worldZ(toe.x,toe.y,toe.z),.0001);
            }
            assertTrue(b.y>start+.20);
        }
    }

    @Test public void atlasPutInAtTheCutUsesTheMappedDepthAndTheVisiblePlants()throws Exception{
        Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
        Race race=Race.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
            Files.readAllBytes(Paths.get("src/main/resources/assets/ilet.bin")),GeoRiver.START,
            new String(Files.readAllBytes(Paths.get("src/main/resources/assets/wood.json")),"UTF-8"));
        for(int pos:new int[]{110044,110050}){
            race.startFromAtlas(crew,AtlasLaunch.parse(Integer.toString(pos),"0"));
            race.plant(2);
            for(int i=0;i<90;i++)race.step(1./60);
            ShoreGrip g=race.boat.grip(2);
            assertTrue(g.holding());
            assertEquals(pos==110044,g.branch());
            if(!g.branch())assertEquals(-race.river.depth(g.x(),g.y()),g.z(),1e-6);
        }
    }

    @Test public void deepBraceRudderAndTrueReverseRemainDistinct(){
        Canal f=new Canal();
        f.depth=1;
        Boat b=near(f,5);
        b.plant(5,true);b.step(.6);
        assertTrue(b.planted(5));
        assertFalse(b.grip(5).active());
        assertEquals(f.flow,b.vy,.002);
        f.depth=.23;
        b.rudder(5,true);b.step(.6);
        assertTrue(b.rudder(5));
        assertFalse(b.grip(5).active());
        b.plant(5,true);b.step(.45);
        assertTrue(b.grip(5).holding());
        assertTrue(b.stroke(5,true));
        assertFalse(b.grip(5).active());
        assertTrue(b.stroking(5));
        b.restPaddles();
        b.plant(5,true);b.step(.45);
        assertTrue(b.grip(5).holding());
        b.plant(5,false);
        assertFalse(b.grip(5).holding());
        b.step(.35);
        assertFalse(b.busy(5));
        b.plant(5,true);b.step(.45);
        b.rescue();
        assertFalse(b.grip(5).active());
        assertFalse(b.planted(5));
    }

    @Test public void wristFollowsAnActualShorelineShrubAndTheOtherHandHoldsThePaddle(){
        Canal f=new Canal();
        f.depth=1;f.flow=.11;
        Race r=new Race(f);
        Boat b=r.boat;
        int n=0;
        for(int seat=0;seat<6;seat++){
            int side=(seat%2==0?-1:1);
            for(int pos=10;pos<45;pos++){
                b.reset(pos,side*3.55);
                r.station=pos;
                r.plant(seat);
                ShoreGrip g=b.grip(seat);
                if(!g.branch())continue;
                n++;
                boolean found=false;
                WaterFootprint mask=new WaterFootprint(f,-36,660);
                for(int row=pos-4;row<=pos+4;row++){
                    BankPlanting patch=new BankPlanting(mask,new BankProfile(f,row,side),new BankProfile(f,row+1,side));
                    for(BankPlanting.Site site:patch.sites){
                        if(site.e==g.rootX()&&site.n==g.rootY()&&site.z==g.rootZ()){
                            assertTrue(site.kind==BankPlanting.STEMS||site.kind==BankPlanting.WILLOW||site.kind==BankPlanting.ALDER);
                            found=true;
                        }
                    }
                }
                assertTrue(found);
                RowPose pose=new RowPose();
                for(int j=0;j<119;j++){
                    if(j==76)r.plant(seat);
                    pose.update(b,seat,seat,j/120.);
                    checkArm(pose.out);checkArm(pose.in);
                    assertEquals(RowPose.TOP,distance(pose.blade,pose.in.hand),1e-6);
                    if(j>45&&j<76){
                        assertTrue(g.holding());
                        assertEquals(0,b.bladeFlow(seat).wet,0);
                        RowPose.Point w=pose.out.hand;
                        assertEquals(g.x(),b.worldX(w.x,w.y,w.z),.001);
                        assertEquals(g.y(),b.worldY(w.x,w.y,w.z),.001);
                        assertEquals(g.z(),b.worldZ(w.x,w.y,w.z),.001);
                    }
                    b.step(1./120);
                }
                assertFalse(b.busy(seat));
                break;
            }
        }
        assertEquals(6,n);
    }
}
