package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class BendCourseTest {
    @Test public void alternatesBetweenShallowBarsAndDeepOuterBanks() throws Exception {
        GeoRiver river=MappedCourseTest.open(BendCourse.ORIGIN);
        assertEquals(BendCourse.ORIGIN,river.origin(),0);
        int sign=1;
        for(int s:BendCourse.APEX){
            assertTrue(sign*BendCourse.turn(river,s)>110);
            double inner=BendCourse.depth(river,s,sign>0);
            double outer=BendCourse.depth(river,s,sign<0);
            assertTrue(inner>0&&inner<.60);
            assertTrue(outer>1.9&&outer>3*inner);
            sign=-sign;
        }
        Race r=new Race(river,TreeGapTest.inventory());
        int jams=0;
        for(TreeGap g:r.gaps)if(g.port.jam||g.starboard.jam)jams++;
        assertTrue(jams>=2);
        assertEquals(19,r.gaps.length);
        BendScout.main(new String[]{"--level"});
    }
}
