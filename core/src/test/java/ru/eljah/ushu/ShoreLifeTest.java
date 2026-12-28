package ru.eljah.ushu;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import static ru.eljah.ushu.sim.LoadPlan.DOG;
import static ru.eljah.ushu.ShoreLife.*;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class ShoreLifeTest {
    @Test public void allPosesArePresentAndHaveTransparentGutters() throws Exception {
        BufferedImage atlas=ImageIO.read(new File("src/main/resources/assets/wildlife.png"));
        assertEquals(1024,atlas.getWidth());assertEquals(512,atlas.getHeight());
        for(int i=0;i<30;i++){
            int opaque=0;
            for(int y=0;y<128;y++)for(int x=0;x<128;x++){
                int alpha=atlas.getRGB(i%8*128+x,i/8*128+y)>>>24;
                if(x<3||y<3||x>124||y>124)assertEquals(0,alpha);
                if(alpha>180)opaque++;
            }
            assertTrue("empty or opaque rectangle "+i,opaque>2500&&opaque<13600);
        }
    }

    @Test public void animalsHaveValidSitesAndTheDogFollowsThemAcrossTheHairpin() throws Exception {
        GeoRiver f=MappedCourseTest.open(BendCourse.ORIGIN);
        int from=-36,to=660;
        BankProfile[][] bank=new BankProfile[2][to-from+1];
        BankPlanting[][] planting=new BankPlanting[2][to-from];
        WaterFootprint water=new WaterFootprint(f,from,to);
        for(int side=0;side<2;side++)for(int i=0;i<=to-from;i++){
            bank[side][i]=new BankProfile(f,i+from,side*2-1);
            if(i>0)planting[side][i-1]=new BankPlanting(water,bank[side][i-1],bank[side][i]);
        }
        ShoreLife life=new ShoreLife();
        life.survey(f,water,bank,planting,from,new Race(f,TreeGapTest.inventory()).gaps);
        int[] counts=new int[4];
        for(Animal a:life.at)if(a!=null){
            counts[a.species]++;
            assertFalse(water.covers(a.e,a.n));
            if(a.species==BEAVER)assertTrue(a.z<=.25);
            if(a.species==WOODPECKER){
                assertNotNull(a.tree);
                assertTrue(planting[a.side<0?0:1][a.s-from].sites.contains(a.tree));
            }else assertNull(a.tree);
            int poses=0;
            for(int i=0;i<800;i++)poses|=1<<a.pose(i*.01);
            assertEquals(7,poses);
        }
        for(int count:counts)assertTrue(count>=5);
        Boat b=new Boat(f);
        b.reset(241,0);
        assertEquals(RAVEN,life.at[243].species);
        assertEquals(-1,life.at[243].side);
        assertEquals(BEAVER,life.at[254].species);
        assertEquals(1,life.at[254].side);
        assertTrue(life.at[243].inSight(f,b));
        assertTrue(life.at[254].inSight(f,b));
        life.update(f,b,0,false);
        assertSame(life.at[243],life.focus);
        b.reset(249,0);
        life.update(f,b,1.1,false);
        assertSame(life.at[254],life.focus);
        assertTrue(life.head>0);
        b.reset(548,0);
        assertEquals(WOODPECKER,life.at[550].species);
        assertTrue(life.at[550].inSight(f,b));
        life.reset();
        b.reset(349,-3);
        life.update(f,b,0,false);
        assertNotNull(life.focus);
        assertEquals(SQUIRREL,life.focus.species);
        assertEquals(1,life.focus.side);
        assertTrue(life.head>0);
        double still=life.wag;
        life.update(f,b,0,false);
        assertEquals(still,life.wag,0);
        b.reset(375,0);
        for(int i=1;i<=90;i++){
            life.update(f,b,i/60.,false);
            assertTrue(abs(life.head-life.body)<=1.241);
        }
        assertTrue(life.wag>still);
        assertNotNull(life.focus);
        assertEquals(BEAVER,life.focus.species);
        assertEquals(-1,life.focus.side);
        double angle=atan2(life.focus.e-b.worldX(DOG.x,DOG.y,DOG.z),
            life.focus.n-b.worldY(DOG.x,DOG.y,DOG.z));
        assertTrue(cos(angle-b.yaw-life.head)>.99);
        life.reset();
        life.update(f,b,0,true);
        assertNull(life.focus);
    }

    @Test public void recognisableAtNormalZoomAndSmallerAsTheBoatMovesAway(){
        double[] heights={.55,.63,.58,.47};
        for(int species=0;species<4;species++){
            double normal=Wildlife.shoreScale(species,24,38,960,540)*heights[species];
            double far=Wildlife.shoreScale(species,13,38,960,540)*heights[species];
            double near=Wildlife.shoreScale(species,60,38,960,540)*heights[species];
            assertTrue(normal>=34&&normal<=44);
            assertTrue(far<normal*.68);
            assertTrue(near>normal);
        }
    }
}
