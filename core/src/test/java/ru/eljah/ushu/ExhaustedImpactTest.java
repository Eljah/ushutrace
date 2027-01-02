package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.HullContact;
import static org.junit.Assert.*;

public final class ExhaustedImpactTest {
    private static double impact(boolean headOn,double closing,boolean recovered,boolean falls){
        Crew crew=new Crew(0);
        Race race=new Race();
        race.start(crew);
        MatchOrders q=new MatchOrders(crew);
        CrewEffort first=q.effort(0);
        first.tick(first.availableWork());
        for(int i=1;i<60;i++)first.tick(0);
        assertTrue(first.exhausted());
        if(recovered){
            for(int i=0;i<30*60;i++)first.tick(0);
            assertTrue(first.limited()&&!first.exhausted());
        }
        assertFalse(q.effort(1).exhausted());

        Boat b=race.boat;
        b.damage.enable();
        b.damage.beginTick();
        double dt=Fleet.DT/2,speed=headOn?closing/2:closing;
        // Level bows on the same axis, facing north and south respectively.
        b.restoreMotion(new double[]{0,0,0,0,0,speed,0,1,0,0,0,0,0,0});
        b.beginStep(0,null);
        if(headOn){
            Boat rival=new Boat(race.river,true);
            crew.configure(rival);
            rival.restoreMotion(new double[]{0,0,Boat.LENGTH-.0005,0,0,-speed,0,0,0,0,1,0,0,0});
            rival.beginStep(0,null);
            assertTrue(HullContact.solve(b,rival,false,false,dt));
            rival.endStep(dt);
        }else b.block(b.x,b.y+Boat.LENGTH/2,b.z,0,-1,.0005,dt);
        b.endStep(dt);
        assertEquals(closing,b.damage.impactSpeed(),1e-9);
        double acceleration=b.damage.impactAcceleration();
        assertEquals(Math.hypot(b.vx,b.vy-speed)/dt,acceleration,1e-7);
        assertTrue(acceleration<144);

        // Hold the first draw constant across both obstacles and recovery states.
        q.seed(5);
        double firstRoll=q.roll(),secondRoll=q.roll();
        assertTrue(firstRoll<.075);
        q.seed(5);
        q.after(race,0,0,true);
        assertEquals(falls?CrewLife.OVERBOARD:CrewLife.IDLE,q.life(0).action());
        for(int i=1;i<6;i++)assertEquals(CrewLife.IDLE,q.life(i).action());
        assertEquals(!recovered&&acceleration>72?secondRoll:firstRoll,q.roll(),0);
        return acceleration;
    }

    @Test public void exhaustionHalvesOnlyTheThresholdAndKeepsTheCap(){
        CrewLife life=new CrewLife(0);
        life.hit(72,0,true);
        life.hit(144,0,false);
        life.hit(168,.30,true);
        life.hit(480,.60,true);
        assertEquals(CrewLife.IDLE,life.action());
        life.hit(72.12,0,true);
        assertEquals(CrewLife.OVERBOARD,life.action());
        life=new CrewLife(0);
        life.hit(168,.299,true);
        assertEquals(CrewLife.OVERBOARD,life.action());
    }

    @Test public void sameClosingSpeedGivesLessDecelerationWhenTwoBoatsShareTheImpact(){
        double trunk=impact(false,1.1,false,true);
        double rival=impact(true,1.1,false,false);
        assertTrue(trunk>96&&rival<72);
        impact(false,1.1,true,false);
    }

    @Test public void hardHeadOnImpactOnlyDislodgesTheExhaustedPaddler(){
        assertTrue(impact(true,1.86,false,true)>100);
        impact(true,1.86,true,false);
    }
}
