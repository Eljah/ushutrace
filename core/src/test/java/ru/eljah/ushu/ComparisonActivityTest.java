package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.CrewArt.Layer;
import static org.junit.Assert.*;

public class ComparisonActivityTest {
    @Test public void changeLinksCanBeReversedAndBothOtherOutfitsAreReachable(){
        Comparison.Clip clip=new Comparison.Clip();
        String[] links={"change-day","change-rain","change-swim"};
        for(Layer from:Layer.values())for(Layer to:Layer.values()){
            clip.configure(links[to.ordinal()],"1");
            Layer start=clip.initialSource(from);
            if(from!=to)assertSame(from,start);
            assertNotSame(start,to);
            assertSame(to,clip.destination(start));
            assertEquals(CrewLife.CHANGE,clip.task);
            assertEquals(1,clip.phase,0);
            assertSame(to,clip.swap(start));
            assertSame(start,clip.destination(to));
            clip.nextTarget(to);
            assertNotSame(to,clip.destination(to));
            assertNotSame(start,clip.destination(to));
            clip.nextTarget(to);
            assertSame(start,clip.destination(to));
        }
    }

    @Test public void previewTracksEachPaddlerClockAndHoldsTheLastPose(){
        Comparison.Clip clip=new Comparison.Clip();
        String[] links={"eat","drink","change"};
        int[] actions={CrewLife.EAT,CrewLife.DRINK,CrewLife.CHANGE};
        for(int i=0;i<links.length;i++)for(int id=0;id<Crew.TEAM.length;id++){
            clip.configure(links[i],null);
            assertEquals(actions[i],clip.task);
            assertEquals(0,clip.phase,0);
            double duration=CrewLife.durationTicks(id,actions[i],false)/60.;
            clip.advance(id,Layer.DAY,duration*.5);
            assertEquals(.5,clip.phase,1e-9);
            clip.advance(id,Layer.DAY,duration*.5+.25);
            assertEquals(1,clip.phase,0);
            clip.advance(id,Layer.DAY,.2);
            assertEquals(.05/duration,clip.phase,1e-9);
            clip.seek(1);
            clip.seek(0);
            assertEquals(0,clip.phase,0);
        }
    }

    @Test public void strokesRetainTheirOwnClockAndNeverChangeTheSelectedOutfit(){
        Comparison.Clip clip=new Comparison.Clip();
        for(String move:new String[]{null,"forward","reverse","unknown"}){
            clip.configure(move,null);
            assertEquals(CrewLife.IDLE,clip.task);
            assertEquals("reverse".equals(move),clip.reverse);
            assertSame(Layer.SWIM,clip.destination(Layer.SWIM));
            assertEquals(.25,clip.phase,0);
            clip.advance(2,Layer.DAY,1);
            assertEquals(.73,clip.phase,1e-9);
        }
    }

    @Test public void autoPlayLoopsAllWardrobeDirectionsWithoutJumpingBackBetweenClips(){
        for(int hero=0;hero<Crew.TEAM.length;hero++)for(Layer outfit:Layer.values()){
            Comparison.Clip clip=new Comparison.Clip();
            clip.configure("cycle",null);
            for(int loop=0;loop<2;loop++){
                Layer worn=outfit;
                boolean[][] changed=new boolean[3][3];
                int seen=0;
                for(int step=0;step<16;step++){
                    assertEquals(step,clip.step);
                    assertSame(worn,clip.source(outfit));
                    Layer next=clip.destination(worn);
                    if(clip.task==CrewLife.CHANGE){
                        assertNotSame(worn,next);
                        assertFalse(changed[worn.ordinal()][next.ordinal()]);
                        boolean full=worn==Layer.SWIM||next==Layer.SWIM;
                        int ticks=CrewLife.durationTicks(hero,CrewLife.CHANGE,full);
                        assertEquals(ticks/60.,clip.seconds(hero,outfit),1e-9);
                        changed[worn.ordinal()][next.ordinal()]=true;
                        worn=next;
                    }else{
                        assertSame(worn,next);
                        switch(clip.task){
                            case CrewLife.EAT: seen|=1;break;
                            case CrewLife.DRINK: seen|=2;break;
                            case StudyManeuver.RUDDER: seen|=4;break;
                            case StudyManeuver.BRAKE: seen|=8;break;
                            case StudyManeuver.PUSH: seen|=16;break;
                            case StudyManeuver.PLANT: seen|=128;break;
                            case StudyManeuver.EXHAUSTED: seen|=256;break;
                            case StudyManeuver.OVERBOARD: seen|=512;break;
                            case CrewLife.IDLE: seen|=clip.reverse?32:64;break;
                            default:fail("Unexpected action");
                        }
                    }
                    clip.advance(hero,outfit,clip.seconds(hero,outfit)+(clip.task==CrewLife.IDLE?0:.4)+1e-8);
                }
                assertEquals(1023,seen);
                assertEquals(0,clip.step);
                assertSame(outfit,worn);
                assertTrue(clip.phase<.000001);
                for(int a=0;a<3;a++)for(int b=0;b<3;b++)assertEquals(a!=b,changed[a][b]);
            }
        }
    }

    @Test public void directManeuverLinksSeekAndRepeatJustTheirOwnClip(){
        Comparison.Clip clip=new Comparison.Clip();
        String[] links={"rudder","brake","push","taban","plant","exhausted","overboard"};
        int[] tasks={StudyManeuver.RUDDER,StudyManeuver.BRAKE,StudyManeuver.PUSH,StudyManeuver.PLANT,
                StudyManeuver.PLANT,StudyManeuver.EXHAUSTED,StudyManeuver.OVERBOARD};
        for(int i=0;i<links.length;i++){
            clip.configure(links[i],".56");
            assertTrue(clip.maneuver());
            assertFalse(clip.cycling());
            assertEquals(tasks[i],clip.task);
            clip.advance(2,Layer.DAY,2*(StudyManeuver.seconds(tasks[i])+.4));
            assertEquals(.56,clip.phase,1e-9);
            assertEquals(tasks[i],clip.task);
        }
    }

    @Test public void pinningAChangeRetainsItsEndpointsAndScrubPosition(){
        Comparison.Clip clip=new Comparison.Clip();
        clip.configure("cycle",null);
        for(int i=0;i<6;i++)clip.advance(3,Layer.DAY,clip.seconds(3,Layer.DAY)+.40001);
        Layer from=clip.source(Layer.DAY);
        assertSame(Layer.RAIN,from);
        clip.seek(.62);
        clip.pin(from);
        assertFalse(clip.cycling());
        assertSame(Layer.SWIM,clip.destination(from));
        assertEquals(.62,clip.phase,0);
    }
}
