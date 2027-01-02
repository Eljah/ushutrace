package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.CrewLife.*;
import static ru.eljah.ushu.CrewArt.Layer.*;

public final class BranchOutfitTest {
    private static Fleet bends(byte[] map,String wood){
        Crew crew=new Crew(0);
        crew.choose(1,3); // Laysan and Egor, both in the front row.
        return new Fleet(Fleet.BENDS,1,crew,map,null,wood,null,null,true,Weather.HOT,51,true,false,null);
    }

    private static void repacking(Fleet f,int seat){
        MatchOrders q=f.orders[0];
        CrewLife life=q.life(seat);
        for(int t=0;t<6000&&life.progress()<.70;t++)
            life.tick(q.effort(seat),f.sky.weather(),f.sky.hot(),0,true,false);
        assertEquals(CHANGE,life.action());
        RowPose pose=new RowPose();
        pose.updateAboard(f.races[0].boat,seat,f.crews[0].seats[seat],0,false,q,false);
        assertTrue(pose.task.phase>=TaskPose.STOW&&pose.task.phase<TaskPose.READY);
        assertSame(SWIM,pose.task.to);
        assertTrue(pose.task.dressed()&&pose.task.trousers());
    }

    private static void checkOutfits(MatchOrders q){
        for(int seat=0;seat<2;seat++){
            CrewLife life=q.life(seat);
            assertSame(SWIM,current(life));
            assertEquals(2,life.drySets());
            assertNotEquals(CHANGE,life.action());
            assertNotEquals(CHANGE,life.request());
        }
        assertFalse(q.life(1).wet());
        assertNotEquals(OVERBOARD,q.life(1).action());
    }

    @Test public void willowPullsLaysanOffButLetsEgorGoWhileBothStowTheirJackets()throws Exception{
        byte[] map=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        String wood=new String(Files.readAllBytes(Paths.get("src/main/resources/assets/wood.json")),"UTF-8");
        Fleet f=bends(map,wood);
        Race r=f.races[0];
        r.station=162.6;
        r.boat.reset(r.station,0);
        double yaw=r.river.direction(r.station);
        double[] motion=r.boat.motion();
        motion[4]=.70*sin(yaw);motion[5]=.70*cos(yaw);
        r.boat.restoreMotion(motion);
        repacking(f,0);
        repacking(f,1);

        Brush brush=f.orders[0].brush;
        while(f.tick<100&&(brush.hit&3)!=3)f.step(false);
        assertTrue(brush.snagged(0)&&brush.snagged(1));
        checkOutfits(f.orders[0]);
        assertFalse(f.orders[0].life(0).wet());

        // A peer joining while the branches are bent must see the same outfits.
        Snapshot save=new Snapshot();
        f.snapshot(save);
        Fleet resumed=bends(map,wood);
        Snapshot load=new Snapshot(save.encode());
        resumed.snapshot(load);
        load.end();
        MatchOrders q=resumed.orders[0];
        CrewLife laysan=q.life(0);
        checkOutfits(q);
        while(resumed.tick<200&&!q.brush.dragged(0)){
            resumed.step(false);
            checkOutfits(q);
        }
        assertTrue(q.brush.dragged(0));
        assertFalse(q.brush.snagged(1));
        assertEquals(OVERBOARD,laysan.action());
        while(laysan.action()==OVERBOARD&&resumed.tick<200+RETURN_TIME){
            resumed.step(false);
            checkOutfits(q);
        }
        assertEquals(IDLE,laysan.action());
        for(int t=0;t<15*60;t++){
            assertTrue(laysan.wet());
            resumed.step(false);
            checkOutfits(q);
        }
        assertFalse(laysan.wet());
    }
}
