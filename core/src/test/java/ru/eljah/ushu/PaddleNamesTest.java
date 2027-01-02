package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.voice.Voice;

import static org.junit.Assert.*;

public class PaddleNamesTest {
    @Test public void tabanHoldsAndReleasesInsteadOfRowingBack(){
        Race r=new Race();
        r.start(new Crew(0));
        MatchOrders q=new MatchOrders(new Crew(0));
        UshuGame.spokenPaddle(r,11,1,1);
        r.boat.rehearse(.5);
        assertEquals("Табан",CrewHud.occupation(r,q,5));
        assertTrue(r.boat.planted(5));
        assertFalse(r.boat.rudder(5));
        assertFalse(r.boat.stroking(5));
        assertTrue(r.boat.bladeZ(5)<0);
        UshuGame.spokenPaddle(r,11,1,1);
        r.boat.rehearse(.5);
        assertFalse(r.boat.planted(5));
        assertTrue(r.boat.bladeZ(5)>0);
        r.rudder(5);
        assertEquals("Руль",CrewHud.occupation(r,q,5));
    }

    @Test public void aGroupCallUnifiesMixedPositionsAndUsesOnlyTheRequestedSide(){
        Race r=new Race();
        r.start(new Crew(0));
        r.plant(0);
        r.rudder(4);
        UshuGame.spokenPaddle(r,13,1,1);
        for(int i=0;i<6;i++){
            assertEquals(i%2==0,r.boat.planted(i));
            assertFalse(r.boat.rudder(i));
        }
        UshuGame.spokenPaddle(r,17,1,1);
        for(int i=0;i<6;i++)assertTrue(r.boat.planted(i));
        UshuGame.spokenPaddle(r,17,1,1);
        for(int i=0;i<6;i++)assertFalse(r.boat.planted(i));
    }

    @Test public void steeringUsesOnlySternBladesAndRepeatLiftsBothWithoutStroking(){
        Race r=new Race();
        r.start(new Crew(0));
        r.plant(0);
        r.plant(5);
        UshuGame.spokenPaddle(r,Voice.RUDDER,1,1);
        assertTrue(r.boat.rudder(4));
        assertFalse(r.boat.rudder(5));
        assertTrue(r.boat.planted(5));
        UshuGame.spokenPaddle(r,Voice.RUDDER+2,1,1);
        for(int i=0;i<6;i++){
            assertEquals(i>=4,r.boat.rudder(i));
            assertEquals(i==0||i>=4,r.boat.planted(i));
            assertFalse(r.boat.stroking(i));
        }
        UshuGame.spokenPaddle(r,Voice.RUDDER+2,1,1);
        assertFalse(r.boat.planted(4));
        assertFalse(r.boat.planted(5));
        UshuGame.spokenPaddle(r,Voice.RUDDER+1,1,1);
        assertFalse(r.boat.rudder(4));
        assertTrue(r.boat.rudder(5));
        // Duck is sent through the separate brush order, never as a stroke.
        UshuGame.spokenPaddle(r,Voice.DUCK,1,1);
        assertTrue(r.boat.rudder(5));
        for(int i=0;i<6;i++)assertFalse(r.boat.stroking(i));
    }

    @Test public void fleetRoutesRudderThroughIndividualReactionDelays() throws Exception {
        byte[] map=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/resources/assets/yushut.bin"));
        Fleet f=new Fleet(Fleet.BENDS,1,new Crew(0),map,null,null,null,null,true);
        Race r=f.races[0];
        MatchOrders orders=f.orders[0];
        UshuGame.spokenPaddle(r,Voice.RUDDER+2,1,1);
        assertEquals(2,orders.sequence);
        f.step(false);
        assertTrue(orders.waiting(4));
        assertTrue(orders.waiting(5));
        assertFalse(r.boat.rudder(4));
        assertFalse(r.boat.rudder(5));
        boolean staggered=false;
        for(int tick=0;tick<35;tick++){
            f.step(false);
            staggered|=r.boat.rudder(4)!=r.boat.rudder(5);
        }
        assertTrue(staggered);
        assertTrue(r.boat.rudder(4));
        assertTrue(r.boat.rudder(5));
    }

    @Test public void strokesAreNamedByTheirWorkingPathIncludingDuringRecovery(){
        for(int dir:new int[]{1,-1}){
            Race r=new Race();
            r.start(new Crew(0));
            MatchOrders q=new MatchOrders(new Crew(0));
            UshuGame.spokenPaddle(r,dir>0?16:Voice.REVERSE+8,1,1);
            for(int i=0;i<6;i++){
                assertEquals(dir,r.boat.strokeDirection(i));
                assertFalse(r.boat.planted(i));
                assertEquals(dir>0?"Гребок вперёд":"Гребок назад",CrewHud.occupation(r,q,i));
            }
            r.boat.rehearse(.68);
            assertEquals(dir,r.boat.strokeDirection(2));
            r.boat.rehearse(1);
            assertEquals(0,r.boat.strokeDirection(2));
        }
    }
}
