package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class ExpeditionTest {
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},
        (proxy,method,args)->args[1]));
    private static final class Straight implements Flow {
        public double left(double s){return -10;}
        public double right(double s){return 10;}
        public double center(double s){return 0;}
        public double width(double s){return 20;}
        public double distance(double s){return s;}
        public double depth(double x,double s){return 1;}
        public double vx(double x,double s){return 0;}
        public double vy(double x,double s){return 1;}
    }
    private final Race race=new Race(new Straight());
    private final Expedition t=race.trip;
    private void at(double station){
        race.boat.y=race.boat.station=race.station=station;
        t.afterStep(race);
    }
    private void ticks(int count){
        for(int i=0;i<count;i++)race.step(.01);
    }

    @Test public void forecastBeforeDepartureAccountsForTheNeighbour(){
        t.preview(crew);
        assertFalse(t.active);
        assertEquals(.60*.82,t.delay(1),1e-7);
        crew.choose(0,8);
        t.preview(crew);
        assertEquals(.60,t.delay(1),1e-7);
        double forecast=t.delay(1);
        race.startTrip(crew);
        assertEquals(forecast,t.delay(1),1e-7);
    }

    @Test public void zeroStartDelayedSideCommandAndInstantClassic(){
        race.startTrip(crew);
        for(int id=0;id<9;id++){
            assertEquals(0,t.experience(id),0);
            assertEquals(0,t.response(id),0);
            assertEquals(-1,t.lastDelay(id),0);
        }
        double delay=t.delay(0);
        for(int i=0;i<60;i++){
            race.command(6,false);
            ticks(1);
            assertFalse(race.boat.busy(0));
        }
        for(int seat=0;seat<6;seat++)assertEquals(seat%2==0,t.pending(seat));
        ticks(1);
        assertEquals(delay,t.lastDelay(0),1e-9);
        assertTrue(race.boat.busy(0));
        assertEquals(-1,t.completedDelay(0),0);
        ticks(105);
        assertTrue(t.completedDelay(0)>1.4);
        assertFalse(race.boat.busy(0));
        race.start(crew);
        race.command(8,true);
        assertFalse(t.active);
        for(int seat=0;seat<6;seat++)assertTrue(race.boat.busy(seat));
        assertEquals(0,t.experience(0),0);
    }

    @Test public void handingOverTheHelmPreservesActiveStrokesButDropsUnstartedOrders(){
        race.startTrip(crew);
        race.command(0,false);
        ticks(65);
        assertTrue(race.boat.stroking(0));
        race.plant(2);
        race.command(3,true);
        assertTrue(t.pending(2)&&t.pending(3));
        double when=race.time,station=race.station,experience=t.experience(0);
        t.cancelPending();
        assertEquals(when,race.time,0);
        assertEquals(station,race.station,0);
        assertEquals(experience,t.experience(0),0);
        assertTrue(race.boat.stroking(0));
        for(int i=0;i<6;i++)assertFalse(t.pending(i));
        ticks(120);
        assertTrue(t.completedDelay(0)>1);
        assertFalse(race.boat.planted(2));
        assertEquals(-1,t.lastDelay(3),0);
        race.command(3,false);
        assertTrue(t.pending(3));
    }

    @Test public void plantingRespectsResponseDelayCanBeCancelledAndYieldsToANewStroke(){
        race.startTrip(crew);
        race.plant(0);
        assertTrue(t.pending(0));
        ticks(15);
        race.plant(0);
        assertFalse(t.pending(0));
        ticks(60);
        assertFalse(race.boat.busy(0));
        double wait=t.delay(0);
        race.plant(0);
        ticks(30);
        assertFalse(race.boat.planted(0));
        ticks(150);
        assertTrue(race.boat.planted(0));
        assertEquals(wait,t.lastDelay(0),.011);
        race.command(0,false);
        assertTrue(t.pending(0));
        ticks(70);
        assertTrue(race.boat.stroking(0));
        assertFalse(race.boat.planted(0));
        ticks(110);
        assertFalse(race.boat.busy(0));
        race.plant(0);
        ticks(90);
        assertTrue(race.boat.planted(0));
        race.rescue();
        assertFalse(race.boat.busy(0));
        assertFalse(race.boat.planted(0));
        at(200);
        race.plant(0);
        assertFalse(t.pending(0));
        t.launch(crew,race.boat);
        assertTrue(t.out(1));
        race.plant(1);
        assertFalse(t.pending(1));
    }

    @Test public void deferredGestureHasOwnSamplesAndMeasuredCompletion(){
        race.startTrip(crew);
        StrokeGesture g=new StrokeGesture();
        g.begin(7,100,300,0);
        g.add(150,235);
        g.add(100,170);
        g.release(race,.62);
        for(int i=0;i<g.n;i++){g.outward[i]=0;g.forward[i]=0;}
        assertTrue(t.pending(1));
        assertFalse(t.pending(0));
        ticks(85);
        assertTrue(race.boat.bladeX(1)>.89+.80);
        assertTrue(t.lastDelay(1)<t.lastDelay(3));
        g.begin(1,200,200,1);g.add(200,320);g.release(race,1.4);
        assertTrue(t.pending(1));
        ticks(65);
        assertTrue(t.completedDelay(1)>1.36);
        ticks(10);
        assertEquals(t.completedDelay(1)-.85,t.lastDelay(1),.011);
        assertTrue(race.boat.bladeY(1)<1.35);
        race.rescue();
        for(int seat=0;seat<6;seat++){
            assertFalse(t.pending(seat));
            assertFalse(race.boat.busy(seat));
        }
    }

    @Test public void sternOrdersUseTheSameDelayAndOnlyIdenticalTapsCancel(){
        race.startTrip(crew);
        race.rudder(5);
        assertTrue(t.pending(5));
        ticks(10);
        race.rudder(5);
        assertFalse(t.pending(5));
        race.plant(5);
        race.rudder(5);
        double wait=t.delay(5);
        ticks(10);
        assertTrue(t.pending(5));
        assertFalse(race.boat.rudder(5));
        ticks(120);
        assertTrue(race.boat.rudder(5));
        assertEquals(wait,t.lastDelay(5),.011);
        race.plant(5);
        ticks(120);
        assertTrue(race.boat.planted(5));
        assertFalse(race.boat.rudder(5));
        race.rudder(5);
        race.command(5,false);
        ticks(80);
        assertTrue(race.boat.stroking(5));
        assertFalse(race.boat.rudder(5));
    }

    @Test public void exactResponsesCopyTheWholeCurveAndOtherStrokesAreShorter(){
        race.startTrip(crew);
        at(190);
        double[] outward={.58,1.03,.63},forward={.82,.23,-.79};
        double expected=0;
        int exact=0;
        for(int i=0;i<14;i++){
            expected+=t.response(3);
            race.gesture(3,outward,forward,3,.74);
            race.time+=.65;t.beforeStep(race);
            assertTrue(race.boat.busy(3));
            race.boat.rehearse(.31);
            if(race.boat.bladeX(3)>.89+.98){
                exact++;
                race.boat.rehearse(.43-.0001);
                assertEquals(-.79,race.boat.bladeY(3),.002);
            }else{
                // There can be a brief reach from the resting position on a short stroke.
                race.boat.rehearse(.18);
                assertTrue(race.boat.bladeY(3)<.71);
            }
            race.boat.rehearse(1.1);
            race.time+=1.1;t.afterStep(race);
        }
        assertEquals((int)expected,exact);
        assertTrue(exact>0&&exact<14);
    }

    @Test public void campPausesMotionSwappingPreservesHullAndBenchDoesNotLevel(){
        race.startTrip(crew);
        at(50);
        assertTrue(t.experience(1)>=.50);
        at(30);at(50);
        assertEquals(.51,t.experience(1),1e-9);
        race.command(8,false);
        at(200);
        assertTrue(t.camp);
        assertEquals(2,t.day);
        double now=race.time,y=race.boat.y,vy=race.boat.vy;
        ticks(100);
        assertEquals(now,race.time,0);
        assertTrue(t.out(1));
        assertEquals(0,t.experience(1),0);
        assertEquals(0,t.response(1),0);
        assertEquals(-1,t.delay(1),0);
        double saved=t.experience(3);
        crew.choose(1,8);crew.choose(5,3);
        t.preview(crew);
        race.resumeTrip(crew);
        assertFalse(t.camp);
        assertEquals(y,race.boat.y,0);
        assertEquals(vy,race.boat.vy,0);
        assertEquals(saved,t.experience(3),0);
        assertEquals(0,t.experience(8),0);
        assertEquals(0,t.response(8),0);
        for(int seat=0;seat<6;seat++)assertFalse(t.pending(seat));
        at(400);
        assertEquals(3,t.day);
        assertTrue(t.camp);
        race.resumeTrip(crew);
        at(425);
        assertFalse(t.out(1));
        assertTrue(t.experience(1)>0&&t.experience(1)<.3);
    }

    @Test public void unattendedBankRiskUsesCorrectSideExceptWhenOut(){
        race.startTrip(crew);
        at(200);
        race.resumeTrip(crew);
        race.boat.x=8.5;
        for(int i=0;i<12;i++){
            race.command(1,false);
            race.time+=.7;t.beforeStep(race);
        }
        assertFalse(t.pending(1));
        assertFalse(t.independent(1));
        assertFalse(race.boat.busy(1));
        assertTrue(t.independent(3)||t.independent(5));
        for(int seat=0;seat<6;seat+=2)assertFalse(race.boat.busy(seat));
        assertEquals(-1,t.lastDelay(3),0);
    }

    @Test public void switchingRolesAndRestAffectIndividualOutcomes(){
        race.startTrip(crew);
        at(200);
        double sick=t.response(2);
        crew.choose(3,8);
        t.preview(crew);
        assertTrue(t.response(2)>sick);
        crew.choose(4,3);
        race.resumeTrip(crew);
        at(400);
        double sore=t.response(3);
        crew.choose(5,3);
        t.preview(crew);
        assertTrue(t.response(3)>sore);
        assertEquals("Отдохнул",t.condition(4));
        assertTrue(t.response(4)>0);
    }

    @Test public void consecutiveShiftsCostTimeAndAWholeRestClearsThePenalty(){
        race.startTrip(crew);
        at(200);
        assertTrue(t.delay(3)>.12+.48*(1-t.response(3)));
        crew.choose(3,7);
        race.resumeTrip(crew);
        at(400);
        assertTrue(t.exhausted(4));
        crew.choose(3,3);
        t.preview(crew);
        assertEquals(.12+.48*(1-t.response(3)),t.delay(3),1e-9);
        assertEquals(.52,t.delay(0)-.12-.48*(1-t.response(0)),1e-9);
    }

    @Test public void threeDayMappedCourseWithSubstitution() throws Exception {
        byte[] geometry;
        try(InputStream in=getClass().getResourceAsStream("/assets/yushut.bin");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];
            for(int n;(n=in.read(buffer))>0;)bytes.write(buffer,0,n);
            geometry=bytes.toByteArray();
        }
        runPlan(geometry,false,"012345","012345","012345");
        runPlan(geometry,true,"012345","068375","063874");
        runPlan(geometry,false,"083765","083765","083765");
        runPlan(geometry,false,"412365","672385","678345");
    }

    private void runPlan(byte[] geometry,boolean all,String... plan){
        seat(plan[0]);
        Race game=new Race(new GeoRiver(geometry,GeoRiver.START),TreeGapTest.inventory());
        Pilot pilot=new Pilot();
        int breaks=0;
        double[] split=new double[3];
        game.startTrip(crew);
        while(!game.done&&game.time<850){
            if(game.trip.camp){
                split[breaks]=game.time;
                seat(plan[++breaks]);
                game.resumeTrip(crew);
            }
            pilot.steer(game);
            game.step(1./60);
        }
        System.out.println("Trip "+String.join("/",plan)+" "+game.station+" m, "+game.hits+" of "+game.gaps.length+" log gaps, "+game.penalty()+" penalty, "+game.time+" s");
        System.out.println("Days "+split[0]+" "+(split[1]-split[0])+" "+(game.time-split[1]));
        assertTrue(game.done);
        assertEquals(2,breaks);
        assertEquals(600,game.trip.progress(),0);
        if(all)for(int id=0;id<9;id++){
            assertTrue(game.trip.experience(id)>0&&game.trip.experience(id)<=1);
            assertTrue(game.trip.response(id)>0&&game.trip.response(id)<=1);
            assertTrue(game.trip.lastDelay(id)>0);
        }
    }

    private void seat(String plan){
        for(int seat=0;seat<6;seat++)crew.choose(seat,plan.charAt(seat)-'0');
    }
}
