package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CrewHudTest {
    private final Race race=new Race();
    private final MatchOrders orders=new MatchOrders(new Crew(0));

    @Test public void heatQueuesOneChangePerSideAndTheOthersCanSeeWhyTheyWait(){
        MatchWeather sky=new MatchWeather(7,Weather.SUN);
        for(int t=0;t<3600;t++)orders.live(race.boat,sky,0,false);
        for(int i=0;i<6;i++){
            assertTrue(orders.life(i).temperature()>0);
            assertEquals("Готов",CrewHud.occupation(race,orders,i));
        }
        sky.set(Weather.HOT);
        for(int t=0;t<41*60;t++)orders.live(race.boat,sky,0,false);
        int[] changing=new int[2];
        for(int i=0;i<6;i++){
            CrewLife life=orders.life(i);
            if(life.action()==CrewLife.CHANGE){
                changing[i%2]++;
                assertTrue(life.nextSwim());
            }else assertEquals("Не по погоде",CrewHud.occupation(race,orders,i));
        }
        assertArrayEquals(new int[]{1,1},changing);
        sky.set(Weather.CLOUD);
        orders.live(race.boat,sky,0,false);
        for(int i=0;i<6;i++)assertEquals("Готов",CrewHud.occupation(race,orders,i));
    }

    private void phase(int seat,double progress,Weather weather,String expected){
        CrewLife life=orders.life(seat);
        while(life.busy()&&TaskPose.motionPhase(life.action(),life.progress(),life.fullChange())<progress)
            life.tick(orders.effort(seat),weather,false,0,false,false);
        assertEquals(expected,CrewHud.occupation(race,orders,seat));
    }

    @Test public void labelsFollowTheSameProgressAsTheHands(){
        for(int i:new int[]{0,3,4}){
            CrewLife life=orders.life(i);
            life.tick(orders.effort(i),Weather.CLOUD,false,90,true,false);
            phase(i,0,Weather.CLOUD,"Достаёт воду");
            phase(i,TaskPose.FETCHED,Weather.CLOUD,"Пьёт");
            phase(i,TaskPose.STOW,Weather.CLOUD,"Убирает флягу");
            phase(i,TaskPose.READY,Weather.CLOUD,"Берёт весло");
            while(life.busy())life.tick(orders.effort(i),Weather.CLOUD,false,0,false,false);
            life.tick(orders.effort(i),Weather.CLOUD,false,0,true,false);
            phase(i,0,Weather.CLOUD,"Достаёт еду");
            phase(i,TaskPose.FETCHED,Weather.CLOUD,"Ест");
            phase(i,TaskPose.STOW,Weather.CLOUD,"Убирает обёртку");
            phase(i,TaskPose.READY,Weather.CLOUD,"Берёт весло");
        }
    }

    @Test public void anObstacleOrAFallTakesPrecedenceOverChangingClothes(){
        CrewLife life=orders.life(1);
        for(int t=0;t<3600&&!life.busy();t++)
            life.tick(orders.effort(1),Weather.RAIN,false,0,true,false);
        phase(1,0,Weather.RAIN,"Достаёт одежду");
        phase(1,TaskPose.FETCHED,Weather.RAIN,"Переодевается");
        phase(1,TaskPose.STOW,Weather.RAIN,"Убирает вещи");
        orders.brush.bend[1]=1;
        assertEquals("Пригнулся",CrewHud.occupation(race,orders,1));
        life.overboard();
        assertEquals("За бортом",CrewHud.occupation(race,orders,1));
    }
}
