package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.LoadPlan;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public final class OverboardPoseTest {
    private static double distance(RowPose.Point a,RowPose.Point b){
        return sqrt(pow(a.x-b.x,2)+pow(a.y-b.y,2)+pow(a.z-b.z,2));
    }
    private static void arm(RowPose.Arm a){
        assertEquals(RowPose.UPPER_ARM,distance(a.root,a.elbow),1e-6);
        assertEquals(RowPose.FOREARM,distance(a.hand,a.elbow),1e-6);
    }
    private static void near(RowPose a,RowPose b,double limit){
        assertTrue(distance(a.hip,b.hip)<=limit);
        assertTrue(distance(a.neck,b.neck)<=limit);
        assertTrue(distance(a.head,b.head)<=limit);
        assertTrue(distance(a.in.hand,b.in.hand)<=limit);
        assertTrue(distance(a.out.hand,b.out.hand)<=limit);
    }

    @Test public void eitherSideAndCauseKeepTheSameJointsUntilBackInTheSeat(){
        Boat b=new Boat(new River());
        RowPose r=new RowPose(),previous=new RowPose();
        LegPose leg=new LegPose();
        for(boolean caught:new boolean[]{true,false})for(int id=0;id<Crew.TEAM.length;id++)
            for(int seat=0;seat<6;seat++){
                for(int tick=0;tick<=CrewLife.RETURN_TIME;tick++){
                    double t=tick/60.;
                    OverboardPose.sample(r,b,seat,id,t,caught&&t<.60,t);
                    assertTrue(r.resting);
                    assertFalse(r.task.active());
                    assertEquals(1,r.axis.norm(),1e-7);
                    arm(r.in);arm(r.out);
                    for(int sign=-1;sign<=1;sign+=2){
                        leg.solve(seat,sign,t,r);
                        assertEquals(LegPose.THIGH,distance(leg.hip,leg.knee),1e-6);
                        assertEquals(LegPose.SHIN,distance(leg.knee,leg.ankle),1e-6);
                    }
                    if(tick>0){
                        near(r,previous,.13);
                        assertTrue(distance(r.in.elbow,previous.in.elbow)<.20);
                        assertTrue(distance(r.out.elbow,previous.out.elbow)<.20);
                    }
                    if(t>=1&&t<=5){
                        assertTrue(signum(Boat.seatX(seat))*r.hip.x>Boat.BEAM/2);
                        assertTrue(b.worldZ(r.hip.x,r.hip.y,r.hip.z)<0);
                        assertTrue(b.worldZ(r.head.x,r.head.y,r.head.z)>.15);
                    }
                    RowPose swap=previous;previous=r;r=swap;
                }
                assertEquals(Boat.seatX(seat),previous.hip.x,1e-7);
                assertEquals(Boat.seatY(seat),previous.hip.y,1e-7);
                assertEquals(LoadPlan.PELVIS,previous.hip.z,1e-7);
                assertEquals(RowPose.TOP,distance(previous.in.hand,previous.blade),1e-6);
                assertEquals(RowPose.LOWER,distance(previous.out.hand,previous.blade),1e-6);
            }
    }

    @Test public void turntableCanSeekBackThroughTheSplashOnEitherSide(){
        Boat b=new Boat(new River());
        RowPose preview=new RowPose(),live=new RowPose();
        for(int seat:new int[]{4,5})for(double t:new double[]{6.55,.32,7.81,.60,1.7,0,.32}){
            double seconds=StudyManeuver.OVERBOARD_START+t;
            OverboardPose.preview(preview,b,seat,1,seconds,seconds);
            OverboardPose.sample(live,b,seat,1,t,t<.6,seconds);
            near(preview,live,1e-8);
            assertEquals(t,preview.overboard,1e-8);
            assertEquals(live.look,preview.look,1e-8);
            assertEquals(live.twist,preview.twist,1e-8);
            assertEquals(0,distance(live.blade,preview.blade),1e-8);
        }
        RowPose recoil=new RowPose();
        recoil.recoil(5,1);
        OverboardPose.preview(preview,b,5,1,StudyManeuver.OVERBOARD_START,0);
        near(recoil,preview,1e-7);
    }

    @Test public void fabricChangesAtTheSplashEvenOnSeekAndAfterReboarding(){
        double start=StudyManeuver.OVERBOARD_START,impact=start+OverboardPose.SPLASH;
        assertFalse(OverboardPose.previewWet(start));
        assertFalse(OverboardPose.previewWet(impact-.001));
        assertTrue(OverboardPose.previewWet(impact));
        assertTrue(OverboardPose.previewWet(start+OverboardPose.DURATION+.2));
        assertFalse(OverboardPose.previewWet(start+.2));
        Boat boat=new Boat(new River());
        RowPose pose=new RowPose();
        for(int id=0;id<Crew.TEAM.length;id++)for(int seat=0;seat<6;seat++){
            for(boolean snag:new boolean[]{true,false}){
                OverboardPose.sample(pose,boat,seat,id,OverboardPose.SPLASH,snag,0);
                assertTrue(boat.worldZ(pose.hip.x,pose.hip.y,pose.hip.z)<=0);
                assertTrue(boat.worldZ(pose.neck.x,pose.neck.y,pose.neck.z)>0);
            }
        }
    }

    @Test public void snapshotInMidairPreservesDryAndAlreadyWetClothes(){
        CrewEffort effort=new CrewEffort(1);
        for(Weather weather:new Weather[]{Weather.CLOUD,Weather.RAIN,Weather.SUN}){
            CrewLife life=new CrewLife(1);
            boolean heat=weather==Weather.SUN;
            for(int i=0;i<10000;i++)life.tick(effort,weather,heat,0,true,false);
            assertEquals(heat,life.swimming());
            assertEquals(weather==Weather.RAIN,life.raincoat());
            for(int fall=0;fall<2;fall++){
                life.hit(360,0,false);
                assertEquals(CrewLife.OVERBOARD,life.action());
                for(int tick=0;tick<=CrewLife.RETURN_TIME;tick++){
                    if(tick==CrewLife.WATER_ENTRY-1){
                        Snapshot save=new Snapshot();
                        life.snapshot(save);
                        Snapshot load=new Snapshot(save.encode());
                        life=new CrewLife(1);
                        life.snapshot(load);
                        load.end();
                    }
                    boolean soaked=fall>0||OverboardPose.previewWet(StudyManeuver.OVERBOARD_START+tick/60.);
                    assertEquals(soaked,life.clothesWet());
                    if(tick<CrewLife.RETURN_TIME)life.tick(effort,weather,heat,0,false,false);
                }
            }
        }
    }

    private static String snapshot(Fleet f){
        Snapshot s=new Snapshot();
        f.snapshot(s);
        return s.encode();
    }

    @Test public void realWillowDrivesBothDetailLevelsWithoutChangingTheRace()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        String wood=new String(Files.readAllBytes(Paths.get("src/main/resources/assets/wood.json")),"UTF-8");
        Fleet f=new Fleet(Fleet.BENDS,1,new Crew(0),map,null,wood,null,null,true,Weather.CLOUD,51,true,false,null);
        Race race=f.races[0];
        Boat b=race.boat;
        race.station=160.2;
        b.reset(race.station,0);
        double[] motion=b.motion();
        double yaw=race.river.direction(race.station);
        motion[4]=.70*sin(yaw);motion[5]=.70*cos(yaw);
        b.restoreMotion(motion);
        MatchOrders q=f.orders[0];
        RowPose close=new RowPose(),far=new RowPose();
        int wet=0;
        for(int i=0;i<840;i++){
            f.step(false);
            if(q.life(1).action()==CrewLife.OVERBOARD){
                if(wet++==0)assertTrue(q.brush.dragged(1));
                String before=wet%60==1?snapshot(f):null;
                assertFalse(close.updateAboard(b,1,1,race.time,false,q,false));
                assertFalse(far.updateAboard(b,1,1,race.time,true,q,false));
                near(close,far,1e-8);
                assertEquals((CrewLife.RETURN_TIME-q.life(1).remaining())/60.,close.overboard,1e-8);
                assertEquals(close.overboard>=OverboardPose.SPLASH,q.life(1).clothesWet());
                if(before!=null)assertEquals(before,snapshot(f));
            }else if(wet>0){
                close.updateAboard(b,1,1,race.time,false,q,false);
                assertTrue(close.overboard<0);
                assertEquals(Boat.seatX(1),close.hip.x,1e-7);
                assertTrue(q.life(1).wet());
                assertTrue(wet>=CrewLife.RETURN_TIME-1);
                return;
            }
        }
        fail("No complete overboard cycle on the first bend");
    }
}
