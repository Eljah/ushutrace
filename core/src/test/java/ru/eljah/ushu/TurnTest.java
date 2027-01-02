package ru.eljah.ushu;

import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import static org.junit.Assert.*;

public class TurnTest {
    @Test public void interpolationWrapsEvenWhenTurningBackwards(){
        double step=2*Math.PI/Turn.COUNT;
        for(int i=-432;i<=432;i++){
            double index=Turn.angle((i+.125)*step);
            int k=Math.floorMod(i,Turn.COUNT);
            assertEquals(k+.125,index,1e-10);
            assertTrue(Turn.frame(k)>=0&&Turn.frame(k)<=Turn.COUNT/4);
            assertEquals(Math.abs(Turn.sin(k)),Turn.sin(Turn.frame(k)),1e-12);
            assertEquals(Turn.cos(k%48),Turn.cos(Turn.frame(k))*Turn.mirror(k),1e-12);
            assertEquals(index+.875-1e-7,Turn.angle((i+1-1e-7)*step),1e-10);
        }
    }

    @Test public void everyViewHasPixelsAndAGutter() throws IOException {
        check("hull",400,288,0,Turn.COUNT/4+1);
        check("packs",128,112,0,3*Turn.COUNT);
        check("paddlers",56,56,0,9*Turn.COUNT);
        check("paddlers",40,40,1344,9*Turn.COUNT);
    }
    private void check(String name,int w,int h,int y0,int count)throws IOException{
        BufferedImage atlas=ImageIO.read(getClass().getResource("/assets/"+name+".png"));
        int cols=atlas.getWidth()/w;
        for(int i=0;i<count;i++){
            int n=0,x0=i%cols*w,top=y0+i/cols*h;
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                if((atlas.getRGB(x+x0,y+top)>>>24)==0)continue;
                if(x==0||x==w-1||y==0||y==h-1)fail(name+" leaks over tile "+i+" at "+x+", "+y);
                n++;
            }
            assertTrue(name+" empty tile "+i,n>100);
        }
    }

    @Test public void rehearsalMovesBladesButNeverMovesHull(){
        Boat b=new Boat(new River());
        double x=b.x,y=b.y,yaw=b.yaw;
        for(boolean reverse:new boolean[]{false,true}){
            double start=b.bladeY(0);
            assertTrue(b.stroke(0,reverse));
            for(int k=0;k<30;k++)b.rehearse(.01);
            assertNotEquals(start,b.bladeY(0),.01);
            for(int k=0;k<200;k++)b.rehearse(.01);
            assertFalse(b.busy(0));
            assertEquals(x,b.x,0); assertEquals(y,b.y,0); assertEquals(yaw,b.yaw,0);
        }
    }
    @Test public void weatherRoutesAndPreferences(){
        Weather w=Weather.SUN;
        for(String label:new String[]{"sun","hot","cloud","rain","fog"}){
            assertEquals(w,Weather.read(label,null));
            assertEquals(w,Weather.read(null,w));
            assertEquals(w,Weather.read("unknown",w));
            w=w.next();
        }
        assertEquals(Weather.SUN,w);
    }
}
