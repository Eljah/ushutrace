package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;
import static ru.eljah.ushu.CrewLife.*;

public class CrewLifeTest {
    private final CrewEffort effort=new CrewEffort(0);

    private void run(CrewLife life,int ticks,Weather weather,boolean hot,boolean start){
        for(int i=0;i<ticks;i++)life.tick(effort,weather,hot,0,start,false);
    }

    @Test public void dryJacketsWarmInSunshineWithoutBorrowingTimeFromTheHeatRequest(){
        for(int id=0;id<Crew.TEAM.length;id++){
            CrewLife life=new CrewLife(id);
            double sensitivity=CrewProfile.of(id).kWeather;
            run(life,30*60,Weather.SUN,false,true);
            assertEquals(.10*sensitivity,life.temperature(),1e-10);
            run(life,300*60,Weather.SUN,false,true);
            assertEquals(.20*sensitivity,life.temperature(),1e-10);
            assertEquals(IDLE,life.request());
            assertEquals(IDLE,life.action());
            int delay=CrewProfile.durationTicks(30,sensitivity);
            run(life,delay-1,Weather.SUN,true,true);
            assertEquals(IDLE,life.request());
            run(life,1,Weather.SUN,true,true);
            assertEquals(CHANGE,life.action());
            assertTrue(life.nextSwim());
            run(life,life.remaining(),Weather.SUN,true,true);
            assertTrue(life.swimming());
            run(life,120*60,Weather.SUN,true,true);
            assertEquals(0,life.temperature(),0);
            run(life,delay,Weather.SUN,false,true);
            assertEquals(CHANGE,life.action());
            assertFalse(life.nextSwim());
        }
    }

    @Test public void shadeAndWetFabricRelieveMildSunDiscomfort(){
        CrewLife life=new CrewLife(0);
        run(life,3600,Weather.SUN,false,true);
        assertEquals(.25,life.temperature(),1e-10);
        run(life,600,Weather.CLOUD,false,true);
        assertTrue(life.temperature()>0&&life.temperature()<.25);
        run(life,1800,Weather.FOG,false,true);
        assertEquals(0,life.temperature(),0);
        life.hit(3,0);
        run(life,RETURN_TIME+3600,Weather.SUN,false,false);
        assertTrue(life.wet());
        assertEquals(0,life.temperature(),0);
        assertEquals(CHANGE,life.request());
        assertFalse(life.nextSwim());
    }

    @Test public void hungerToleranceAndAppetiteDetermineTheFirstSnack(){
        for(int id:new int[]{0,1,4,5,8}){
            CrewLife life=new CrewLife(id);
            CrewProfile p=CrewProfile.of(id);
            int threshold=(int)Math.ceil(28*3600/(p.kHungry*p.kH));
            for(int t=1;t<threshold;t++){
                life.tick(effort,Weather.CLOUD,false,1./3600,false,false);
                assertFalse(life.hungry());
            }
            life.tick(effort,Weather.CLOUD,false,1./3600,false,false);
            assertTrue(life.hungry());
            assertFalse(life.bigHunger());
        }
    }

    @Test public void takingABreakUsesTheActionSpeedAndCompletionConsumesTheSnack(){
        for(int id=0;id<Crew.TEAM.length;id++){
            CrewLife life=new CrewLife(id);
            CrewProfile p=CrewProfile.of(id);
            life.tick(effort,Weather.CLOUD,false,90,true,false);
            assertTrue(life.bigHunger());
            assertEquals(DRINK,life.action());
            int drink=(int)Math.ceil(180/p.kDrink);
            run(life,drink-1,Weather.CLOUD,false,true);
            assertEquals(1,life.thirst(),0);
            run(life,1,Weather.CLOUD,false,true);
            assertEquals(IDLE,life.action());
            assertEquals(0,life.thirst(),0);
            run(life,1,Weather.CLOUD,false,true);
            assertEquals(EAT,life.action());
            run(life,(int)Math.ceil(32*60/p.kEat)-1,Weather.CLOUD,false,true);
            assertEquals(3,life.snacks());
            assertEquals(0,life.satiety(),0);
            run(life,1,Weather.CLOUD,false,true);
            assertEquals(2,life.snacks());
            assertEquals(.6,life.satiety(),0);
            assertTrue(life.bigHunger());
            run(life,1800,Weather.CLOUD,false,true);
            assertEquals(.6-.3*p.kSat,life.satiety(),1e-12);
            assertEquals(2,life.snacks());
            life.lunch();
            double mood=life.mood();
            assertEquals(0,life.satiety()+life.hunger()+life.mealHunger(),0);
            life.lunch();
            assertEquals(mood,life.mood(),0);
            life.tick(effort,Weather.CLOUD,false,90,false,false);
            assertFalse(life.bigHunger());
            assertTrue(life.hungry());
            life.newDay();
            assertEquals(5,life.snacks());
            assertEquals(0,life.hunger()+life.mealHunger()+life.thirst(),0);
        }
    }

    @Test public void aFallOnTheLastTickCancelsFoodAndPreservesTheRequest(){
        CrewLife life=new CrewLife(0);
        life.tick(effort,Weather.CLOUD,false,60,true,false);
        run(life,181,Weather.CLOUD,false,true);
        assertEquals(EAT,life.action());
        int snack=durationTicks(0,EAT,false);
        run(life,snack-1,Weather.CLOUD,false,false);
        assertEquals(1,life.remaining());
        life.hit(1.2,0);
        life.hit(2,.30);
        life.hit(6,.60);
        assertEquals(EAT,life.action());
        double mood=life.mood();
        life.hit(2,.2);
        assertEquals(mood-.15,life.mood(),1e-12);
        assertTrue(life.wet());
        run(life,479,Weather.CLOUD,false,true);
        assertEquals(OVERBOARD,life.action());
        life.hit(3,0);
        run(life,1,Weather.CLOUD,false,true);
        assertEquals(3,life.snacks());
        assertEquals(0,life.satiety(),0);
        assertEquals(IDLE,life.action());
        assertEquals(EAT,life.request());
        run(life,snack+1,Weather.CLOUD,false,true);
        assertEquals(2,life.snacks());
    }

    @Test public void eachWeatherAndWetToleranceUsesThePersonNotTheSeat(){
        for(int id:new int[]{0,1,2,3,4,5,6,7,8}){
            CrewLife life=new CrewLife(id);
            CrewProfile p=CrewProfile.of(id);
            run(life,(int)Math.ceil(1800/p.kWeather)-1,Weather.RAIN,false,false);
            assertEquals(IDLE,life.request());
            run(life,1,Weather.RAIN,false,true);
            assertEquals(CHANGE,life.action());
            assertFalse(life.raincoat());
            assertEquals((int)Math.ceil(26*60/p.kChange),life.remaining());
            run(life,life.remaining(),Weather.RAIN,false,true);
            assertTrue(life.raincoat());
            life.hit(3,0);
            run(life,480+(int)Math.ceil(720/p.kWet)-1,Weather.RAIN,false,false);
            assertEquals(IDLE,life.request());
            run(life,1,Weather.RAIN,false,true);
            assertEquals(CHANGE,life.action());
            assertEquals(1,life.drySets());
            assertEquals((int)Math.ceil(72*60/p.kChange),life.remaining());
            run(life,life.remaining()-1,Weather.RAIN,false,true);
            assertTrue(life.wet());
            run(life,1,Weather.RAIN,false,true);
            assertFalse(life.wet());
            assertEquals(0,life.drySets());
            assertTrue(life.raincoat());
            life.pack();
            run(life,(int)Math.ceil(300/p.kTask)-1,Weather.RAIN,false,false);
            assertEquals(PACK,life.action());
            run(life,1,Weather.RAIN,false,false);
            assertFalse(life.busy());
        }
    }

    @Test public void dryingProgressFollowsWeatherAndNeverDriesTheSetInUse(){
        CrewLife life=new CrewLife(0);
        life.hit(2,0);
        run(life,480+900+3600,Weather.CLOUD,false,true);
        assertFalse(life.wet());
        assertEquals(0,life.drySets());
        run(life,150*60,Weather.SUN,false,false);
        run(life,60*60,Weather.RAIN,false,false);
        run(life,300*60-1,Weather.FOG,false,false);
        assertEquals(0,life.drySets());
        run(life,1,Weather.FOG,false,false);
        assertEquals(1,life.drySets());
        life.hit(2,0);
        run(life,11*60*60,Weather.SUN,false,false);
        assertTrue(life.wet());
        assertEquals(CHANGE,life.request());
    }

    @Test public void exhaustedWardrobeAllowsSwimmingButNeedsShoreAfterRain(){
        CrewLife life=new CrewLife(0);
        life.hit(3,0);
        run(life,480+900+3600,Weather.CLOUD,false,true);
        life.hit(3,0);
        run(life,480+1800,Weather.RAIN,false,true);
        assertFalse(life.raincoat());
        assertTrue(life.needsDrying());
        assertEquals(IDLE,life.request());
        run(life,3601,Weather.SUN,true,true);
        assertTrue(life.swimming());
        assertFalse(life.needsDrying());
        assertEquals(0,life.drySets());
        double mood=life.mood();
        life.hit(2,0);
        assertEquals(mood,life.mood(),0);
        run(life,480+899,Weather.SUN,true,true);
        assertTrue(life.wet());
        run(life,1,Weather.SUN,true,true);
        assertFalse(life.wet());
        run(life,1500,Weather.RAIN,false,true);
        assertTrue(life.needsDrying());
        assertTrue(life.swimming());
        life.dry();
        run(life,3601,Weather.RAIN,false,true);
        assertFalse(life.swimming());
        assertFalse(life.wet());
        assertTrue(life.raincoat());
        assertEquals(0,life.drySets());
    }

    @Test public void aNewWeatherTaskCannotInheritTheLastTickOfARaincoat(){
        CrewLife life=new CrewLife(0);
        run(life,1440,Weather.RAIN,false,true);
        assertEquals(CHANGE,life.action());
        run(life,life.remaining()-1,Weather.RAIN,false,true);
        run(life,1,Weather.SUN,true,true);
        assertEquals(CHANGE,life.action());
        assertEquals(3600,life.remaining());
        assertEquals(0,life.progress(),0);
        assertFalse(life.swimming());
        assertFalse(life.raincoat());
        run(life,1800,Weather.SUN,true,true);
        assertEquals(.5,life.progress(),0);
        // The original clothing suits the weather again.
        run(life,1,Weather.CLOUD,false,true);
        assertEquals(IDLE,life.action());
        assertFalse(life.swimming());
        assertFalse(life.raincoat());
        assertEquals(1,life.drySets());
    }

    @Test public void rainHungerAndFatigueStackButBothTypesOfHungerCountOnce(){
        CrewLife life=new CrewLife(0);
        effort.tick(effort.availableWork());
        for(int i=0;i<59;i++)effort.tick(0);
        for(int i=0;i<3600;i++)life.tick(effort,Weather.RAIN,false,i==0?90:0,false,false);
        assertEquals(.63,life.mood(),1e-10);
        assertEquals(.2,life.temperature(),1e-10);
        assertEquals(DRINK,life.request());
        assertEquals(1,life.thirst(),0);
    }

    @Test public void driftRequiresContinuousRestAndHasADailyCap(){
        CrewLife life=new CrewLife(0);
        for(int i=0;i<1199;i++)life.tick(effort,Weather.FOG,false,0,false,true);
        run(life,1,Weather.FOG,false,false);
        life.tick(effort,Weather.FOG,false,0,false,true);
        assertEquals(.7,life.mood(),0);
        for(int i=0;i<5*1200;i++)life.tick(effort,Weather.FOG,false,0,false,true);
        assertEquals(.82,life.mood(),1e-9);
    }

    @Test public void requestsAreOrderedPerSideByTimeThenUrgencyThenRow(){
        CrewLife[] people=new CrewLife[9];
        int[] seats={8,2,3,0,1,4};
        for(int i=0;i<people.length;i++)people[i]=new CrewLife(i);
        for(int i=0;i<6;i++)people[seats[i]].tick(effort,Weather.CLOUD,false,i<4?16:0,false,false);
        assertEquals(0,CrewLife.next(people,seats,0,0));
        assertEquals(2,CrewLife.next(people,seats,0,1));
        assertEquals(1,CrewLife.next(people,seats,1,0));
        people[8].tick(effort,Weather.CLOUD,false,0,true,false);
        assertEquals(-1,CrewLife.next(people,seats,0,0));
        assertEquals(1,CrewLife.next(people,seats,1,0));
        people[8].interrupt();
        people[1].tick(effort,Weather.CLOUD,false,16,false,false);
        assertEquals(0,CrewLife.next(people,seats,0,2));
        CrewLife wet=new CrewLife(0);
        wet.hit(2,0);
        run(wet,480+899,Weather.CLOUD,false,false);
        wet.tick(effort,Weather.CLOUD,false,60,false,false);
        assertEquals(CHANGE,wet.request());
    }
}
