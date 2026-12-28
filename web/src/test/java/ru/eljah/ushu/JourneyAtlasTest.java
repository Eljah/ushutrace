package ru.eljah.ushu;

import org.junit.BeforeClass;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class JourneyAtlasTest {
    private static GeoRiver river;
    private static ShortBuffer values;
    private static int first,count;

    @BeforeClass public static void export()throws IOException{
        Path assets=Paths.get("../core/src/main/resources/assets");
        river=GeoRiver.journey(Files.readAllBytes(assets.resolve("yushut.bin")),
                Files.readAllBytes(assets.resolve("ilet.bin")),GeoRiver.START);
        values=ByteBuffer.wrap(JourneyAtlas.export(river)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        first=values.get(2);
        count=values.get(3);
    }
    private static int get(int i,int field){return values.get(12+(i-first)*28+field);}

    @Test public void alignedWithTheJoinedAtlasThroughTheFractionalFinish(){
        assertEquals(0x524a,values.get(0));
        assertEquals(1,values.get(1));
        assertEquals(GeoRiver.START,first*5+values.get(8)/10.,0);
        assertEquals(ceil(GeoRiver.FINISH/5),first+count-1,0);
        assertEquals(5,values.get(4));
        assertEquals(17,values.get(5));
        assertEquals(28,values.get(6));
        assertEquals(480,values.get(7));
        assertEquals(12+count*28,values.capacity());
        assertTrue(get(99970/5,27)>0);
        assertEquals(-180,get(140250/5,27));
        assertEquals(0,get(140255/5,27));
        assertEquals(0,get(first+count-1,27));
    }

    @Test public void signedCellsMatchBothRiversAndKeepIslandsSeparate(){
        int islands=0,yushutBars=0,iletBars=0,shallows=0;
        for(int i=first;i<first+count;i++){
            double s=min(i*5,GeoRiver.FINISH)-river.origin();
            assertEquals(river.stageRise(s),get(i,27)*.001,.00051);
            for(int j=0;j<17;j++){
                int mm=get(i,j);
                double d=river.stripCenter(j,s),bed=river.bed(d,s);
                if(river.islandAt(d,s)){
                    assertEquals(0,mm);
                    assertTrue(bed>0);
                    islands++;
                }else{
                    assertNotEquals(0,mm);
                    assertEquals(-bed,mm*.001,.001);
                    assertEquals(bed<0,mm>0);
                    if(mm<0){
                        if(river.onIlet(s))iletBars++;
                        else yushutBars++;
                    }else if(mm<values.get(7))shallows++;
                }
            }
        }
        assertTrue(islands>0&&yushutBars>0&&iletBars>0&&shallows>0);
        assertEquals(0,get(146995/5,8));
    }

    @Test public void shorelinesAndMeadowsMatchTheGameWithoutMixingBanks(){
        for(int i=first;i<first+count;i++){
            double s=min(i*5,GeoRiver.FINISH)-river.origin();
            assertEquals(-river.left(s),get(i,17)*.01,.0051);
            assertEquals(river.right(s),get(i,18)*.01,.0051);
            for(int k=0;k<2;k++){
                int side=k==0?-1:1;
                BankProfile bank=new BankProfile(river,(int)floor(s),side);
                double sand=get(i,21+k)*.001;
                assertEquals(bank.sandCover(),sand,.00051);
                assertEquals(sand>0?bank.ledge:0,get(i,19+k)*.01,.0051);
                assertEquals(bank.meadow,get(i,23+k)*.001,.00051);
                assertEquals(river.exposedWidth(side,s),get(i,25+k)*.01,.0051);
            }
        }
        assertEquals(1000,get(first,23));
        assertEquals(0,get(first,24));
        assertEquals(0,get(98725/5,23));
        assertEquals(0,get(114310/5,23));
        assertEquals(1000,get(114310/5,24));
        assertEquals(1000,get(120010/5,23));
        assertEquals(1000,get(120010/5,24));
        assertTrue(get(140500/5,26)>get(140500/5,18));
        assertTrue(get(141705/5,25)>3000);
        assertEquals(0,get(141705/5,26));
    }
}
