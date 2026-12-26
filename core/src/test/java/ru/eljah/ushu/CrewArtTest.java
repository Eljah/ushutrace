package ru.eljah.ushu;

import org.junit.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class CrewArtTest {
    private BufferedImage read(String file) throws Exception {
        try(InputStream src=getClass().getResourceAsStream("/assets/"+file)){
            assertNotNull(file,src);
            BufferedImage sheet=ImageIO.read(src);
            assertTrue(file,sheet.getColorModel().hasAlpha());
            return sheet;
        }
    }
    private void check(BufferedImage sheet,int[] rect,String label){
        BufferedImage image=sheet.getSubimage(rect[0],rect[1],rect[2],rect[3]);
        int opaque=0,transparent=0;
        for(int x=0;x<rect[2];x+=3)for(int y=0;y<rect[3];y+=3){
            int alpha=image.getRGB(x,y)>>>24;
            if(alpha>180)opaque++;
            if(alpha<10)transparent++;
        }
        int area=rect[2]*rect[3]/9;
        assertTrue(label+" lacks paint",opaque>area/12);
        assertTrue(label+" lacks cutout",transparent>area/12);
    }
    @Test public void allNineFriendsHaveDistinctSheetsNineAnglesAndAnAccessory() throws Exception {
        Set<String> files=new HashSet<>();
        BufferedImage gear=read("gear.png");
        assertEquals(Crew.TEAM.length,HeadSheets.FILES.length);
        for(int id=0;id<Crew.TEAM.length;id++){
            String file=HeadSheets.FILES[id];
            assertTrue(file,files.add(file));
            BufferedImage sheet=read(file);
            assertEquals(9,HeadSheets.RECTS[id].length);
            for(int i=0;i<9;i++)check(sheet,HeadSheets.RECTS[id][i],file+" / "+i);
            check(gear,Paint.GEAR[id],Crew.TEAM[id].name);
        }
    }
}
