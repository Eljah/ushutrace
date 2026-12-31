package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import ru.eljah.ushu.sim.Snapshot;

import static org.junit.Assert.*;

public class HelmPracticeTest {
    private static byte[] asset(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets",name));
    }
    private static Fleet bend(int seed)throws Exception{
        return new Fleet(Fleet.BENDS,1,new Crew(0),asset("yushut.bin"),null,null,null,null,
                true,Weather.SUN,seed,true,false,null);
    }
    @Test public void measuredTurningEffectCanLearnEitherSignAndAdapt(){
        HelmPractice.Response response=new HelmPractice.Response();
        assertEquals(0,response.gain(),0);
        for(int i=0;i<60;i++)response.learn(1,0,-.04);
        assertEquals(-.04,response.gain(),.001);
        // Same stroke, different measured outcome. Old observations fade.
        for(int i=0;i<600;i++)response.learn(1,0,.10);
        assertEquals(.10,response.gain(),.003);
    }
    @Test public void idleOrUnexecutedCommandsDoNotTrainTheCaptain()throws Exception{
        Fleet f=bend(81);
        HelmPractice h=f.helm(1);
        for(int i=0;i<900;i++){
            h.aim(.7,1,1.4,false);
            h.watch(f.races[1],i);
        }
        assertEquals(0,h.skill());
        assertEquals(0,h.turnGain(),0);
        assertTrue(h.exploring());
    }
    @Test public void novicesCallIndividualPaddlersThenLearnFromRealStrokes()throws Exception{
        Fleet f=bend(51),g=bend(52);
        MatchOrders q=f.orders[1];
        int heard=0,back=0,forward=0;
        boolean different=false;
        double[] previous=new double[6];
        for(int tick=0;tick<60*24;tick++){
            int before=q.sequence;
            f.step(false);g.step(false);
            assertTrue(q.sequence-before<=1);
            int waiting=0;
            for(int j=0;j<6;j++){
                if(q.waiting(j)){waiting++;heard|=1<<j;}
                if(tick<120&&g.orders[1].waiting(j)!=q.waiting(j))different=true;
                if(tick<180&&f.races[1].boat.stroking(j)&&f.races[1].boat.bladeZ(j)<0){
                    double travel=previous[j]-f.races[1].boat.bladeY(j);
                    if(travel>.01)forward++;
                    if(travel<-.01)back++;
                }
                previous[j]=f.races[1].boat.bladeY(j);
            }
            if(tick==0)assertEquals(1,waiting);
            if(tick<5)assertTrue(waiting<=1);
        }
        assertTrue(different);
        assertEquals(63,heard);
        assertTrue(forward>0&&back>0);
        assertTrue(f.helmSkill(1)>0);
        assertTrue(f.helm(1).turnGain()>0);
        assertFalse(f.helm(1).exploring());
        assertEquals(0,f.helmSkill(0));
        assertTrue(f.autoHelm(1));
        assertFalse(f.autoHelm(0));
    }
    @Test public void aLateExitIsChargedAndNeverOverlapsTheNextLaunch()throws Exception{
        for(int n:new int[]{1,3,7}){
            Fleet f=new Fleet(Fleet.RIVER,n,new Crew(0),asset("yushut.bin"),asset("ilet.bin"),
                new String(asset("wood.json"),StandardCharsets.UTF_8),asset("ilet-drift.bin"),
                null,true,Weather.SUN,23808,true,false,null);
            f.startTour();
            assertEquals(f.launchAge(1),f.tour.score(1));
            assertTrue(f.launchAge(1)>=5*60);
            f.step(false);
            assertEquals(0,f.collisions);
        }
    }
    @Test public void previousTourFormatsCanResumeWithoutInventingCaptainSkills()throws Exception{
        byte[] map=asset("yushut.bin"),ilet=asset("ilet.bin"),drift=asset("ilet-drift.bin");
        String wood=new String(asset("wood.json"),StandardCharsets.UTF_8);
        for(int version=1;version<=9;version++){
            boolean equal=(version&1)==0;
            Fleet f=new Fleet(Fleet.RIVER,1,new Crew(0),map,ilet,wood,drift,null,true,Weather.SUN,51,equal,false,null);
            f.startTour();
            for(int i=0;i<30;i++)f.step(false);
            Snapshot old=new Snapshot();
            old.i(0x55530800+version);old.i(f.chart());old.i(2);old.b(false);
            old.ints(f.crews[0].seats);
            if(equal||version>=5)old.b(false);
            f.snapshot(old,version>=3,version>=6,version>=8);
            Fleet restored=new FleetSave.Saved(old.encode(),new Crew(0),map,ilet,wood,drift).fleet;
            assertEquals(equal,restored.equalCrews);
            assertEquals(version>=3?f.helmSkill(1):0,restored.helmSkill(1));
            assertEquals(version>=6?f.helm(1).notebook.paceSkill():0,restored.helm(1).notebook.paceSkill());
            assertEquals(version>=6?f.helm(1).notebook.rhythmSkill():0,restored.helm(1).notebook.rhythmSkill());
            assertEquals(f.races[1].station,restored.races[1].station,0);
            String again=FleetSave.encode(restored,false);
            Fleet copy=new FleetSave.Saved(again,new Crew(0),map,ilet,wood,drift).fleet;
            for(int i=0;i<425;i++){restored.step(false);copy.step(false);}
            assertTrue(restored.helmSkill(1)>0);
            assertEquals(FleetSave.encode(restored,false),FleetSave.encode(copy,false));
        }
    }
}
