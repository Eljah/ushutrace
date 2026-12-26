package ru.eljah.ushu;

import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class IllustrationTest {
    @Test public void atlasSelectionTravelsAroundBothSidesWithSharedEndViews(){
        for(int half:new int[]{4,8}){
            for(int n=-3*Turn.COUNT;n<=3*Turn.COUNT;n++){
                double a=n*(2*Math.PI/Turn.COUNT);
                double t=Illustration.folded(a,half);
                assertTrue(t>=0 && t<=half);
                assertEquals(t,Illustration.folded(-a,half),1e-11);
                assertEquals(t,Illustration.folded(a+2*Math.PI,half),1e-11);
                assertTrue(Math.abs(t-Illustration.folded(a+1e-5,half))<.0001);
            }
            assertEquals(0,Illustration.folded(0,half),0);
            assertEquals(half,Illustration.folded(Math.PI,half),1e-12);
        }
    }
    @Test public void illustrationsFitTheAtlasAndContainAllLayers()throws IOException{
        verify("head",1254,1254,3,3);
        verify("vest",1983,793,5,2);
        verify("arms",1448,1086,4,3);
    }
    private void verify(String name,int w,int h,int columns,int rows)throws IOException{
        BufferedImage image=ImageIO.read(getClass().getResource("/assets/laysan-"+name+".png"));
        assertEquals(w,image.getWidth());assertEquals(h,image.getHeight());
        assertTrue(image.getColorModel().hasAlpha());
        for(int i=0;i<rows;i++)for(int j=0;j<columns;j++){
            int n=0;
            for(int y=i*h/rows;y<(i+1)*h/rows;y+=3)
                for(int x=j*w/columns;x<(j+1)*w/columns;x+=3)
                    if((image.getRGB(x,y)>>>24)>80)n++;
            assertTrue(name+" has empty cell "+i+","+j,n>1000);
        }
    }
}
