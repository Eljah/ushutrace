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
    @Test public void everyShoulderInsertHasAnOpaqueBridge() throws IOException{
        BufferedImage a=ImageIO.read(getClass().getResource("/assets/laysan-seams.png"));
        assertEquals(9,Illustration.SEAMS.length);
        for(int[] b:Illustration.SEAMS){
            assertTrue(b[0]>=0 && b[1]>=0 && b[0]+b[2]<=a.getWidth() && b[1]+b[3]<=a.getHeight());
            for(int x=44;x<=56;x+=2)for(int y=18;y<=82;y+=2){
                int alpha=a.getRGB(b[0]+b[2]*x/100,b[1]+b[3]*y/100)>>>24;
                assertTrue("transparent seam core",alpha>220);
            }
        }
    }

    @Test public void vestRegistrationKeepsItsWindingAndAContinuousCentre(){
        assertEquals(10,VestArt.MARKS.length);
        for(int frame=0;frame<10;frame++){
            int[] m=VestArt.MARKS[frame];
            assertEquals(28,m.length);
            for(int j=0;j<m.length;j+=4){
                assertTrue(m[j]>=0 && m[j]<396 && (j==0||m[j-4]<m[j]));
                assertTrue(m[j+1]<m[j+2] && m[j+2]<m[j+3]);
                assertTrue(m[j+1]>=frame%5*396 && m[j+3]<(frame%5+1)*396);
            }
        }
        for(int r=0;r<7;r++)for(int degree=0;degree<=360;degree++){
            double s=Math.sin(Math.toRadians(degree)),next=Math.sin(Math.toRadians(degree+1));
            double left=VestArt.offset(r,0,s),right=VestArt.offset(r,2,s),seam=VestArt.offset(r,1,s);
            assertEquals(0,left+right,1e-10);
            assertTrue(left<seam && seam<right);
            assertTrue(Math.abs(VestArt.offset(r,1,next)-seam)<.0035);
            assertEquals(-seam,VestArt.offset(r,1,-s),1e-10);
        }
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
