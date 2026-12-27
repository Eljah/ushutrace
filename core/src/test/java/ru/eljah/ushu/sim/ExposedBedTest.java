package ru.eljah.ushu.sim;

import java.nio.*;
import java.nio.file.*;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExposedBedTest {
    private static ByteBuffer read(String name)throws IOException{
        Path path=Paths.get("../web/src/main/site/atlas/flow",name+".bin");
        return ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Test public void dryCentresMatchThePublishedBedChange()throws Exception{
        ByteBuffer initial=read("e0"),before=read("z0");
        ByteBuffer cells=read("e"+GeoRiver.EPOCH),after=read("z"+GeoRiver.EPOCH);
        int count=0;
        for(int id=0;id<cells.capacity()/8;id++){
            if(cells.getShort(8*id)!=0)continue;
            int section=12*(id/17);
            double surfaceDrop=(double)before.getFloat(section)-after.getFloat(section);
            long height=Math.round(1000*surfaceDrop)+cells.getShort(id*8+6)-initial.getShort(id*8);
            assertTrue("Rounding the atlas to mm at "+id,height>=-1);
            assertEquals("Dry strip "+id,Math.max(0,height)*.001,ExposedBed.height(id),1e-9);
            count++;
        }
        assertEquals(115,count);
    }
}
