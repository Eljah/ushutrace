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
            double duration=CrewLife.durationTicks(id,actions[i])/60.;
            clip.advance(id,duration*.5);
            assertEquals(.5,clip.phase,1e-9);
            clip.advance(id,duration*.5+.25);
            assertEquals(1,clip.phase,0);
            clip.advance(id,.2);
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
            clip.advance(2,1);
            assertEquals(.73,clip.phase,1e-9);
        }
    }
}
