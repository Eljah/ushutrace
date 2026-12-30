package ru.eljah.ushu;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import javax.imageio.ImageIO;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import static ru.eljah.ushu.sim.LoadPlan.DOG;
import static ru.eljah.ushu.ShoreLife.*;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class ShoreLifeTest {
    @Test public void duneFacesStayEmptyWhileAnimalsUseTheOppositeBank()throws Exception{
        GeoRiver f=GeoRiver.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),GeoRiver.START);
        JourneyWood wood=new JourneyWood(f,TreeGapTest.inventory());
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        Boat boat=new Boat(f);
        TreeGap[] gaps=null;
        int runs=0;
        for(int[] reach:RouteSites.HEIGHT){
            int first=reach[0]-GeoRiver.START,last=first+5*((reach.length-1)/2-1);
            int centre=(first+last)/2;
            gaps=wood.window(centre,gaps);
            world.survey(f,true,centre,life,gaps);
            int opposite=0;
            for(int s=first;s<=last;s++){
                Animal a=life.at(s);
                if(a==null)continue;
                assertEquals("Sandy cliff at "+(s+GeoRiver.START),-1,a.side);
                opposite++;
                if(a.species!=SQUIRREL)continue;
                runs++;
                BankProfile bank=world.bank[0][s-world.from];
                a.startled=1;
                for(int i=0;i<=60;i++){
                    a.advance(f,boat,1+a.duration*i/60);
                    double inland=(a.x-bank.east)*bank.de+(a.y-bank.north)*bank.dn;
                    assertEquals(bank.elevation(inland),a.height,1e-6);
                    assertFalse(world.water.covers(a.x,a.y));
                }
            }
            assertTrue("Empty opposite bank at "+reach[0],opposite>0);
        }
        assertTrue(runs>0);
    }

    @Test public void meadowsAndLowSandBarsRemainAvailable()throws Exception{
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        boolean meadow=false,bar=false;
        for(int origin:new int[]{GeoRiver.START,PointBar.ORIGIN}){
            world.survey(MappedCourseTest.open(origin),false,0,life,new TreeGap[0]);
            for(Animal a:life.at)if(a!=null){
                BankProfile b=world.bank[a.side<0?0:1][a.s-world.from];
                meadow|=b.meadow>.5;
                bar|=b.sandCover()>.5&&b.steep<.1;
            }
        }
        assertTrue(meadow);
        assertTrue(bar);
    }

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
        for(int i=1;i<=52;i++){
            life.update(f,b,i/60.,false);
            assertTrue(abs(life.head-life.body)<=1.241);
        }
        assertTrue(life.wag>still);
        assertNotNull(life.focus);
        assertEquals(BEAVER,life.focus.species);
        assertEquals(-1,life.focus.side);
        double angle=atan2(life.focus.x-b.worldX(DOG.x,DOG.y,DOG.z),
            life.focus.y-b.worldY(DOG.x,DOG.y,DOG.z));
        assertTrue(cos(angle-b.yaw-life.head)>.99);
        Animal diving=life.focus;
        life.update(f,b,2.2,false);
        assertNotSame(diving,life.focus);
        life.reset();
        life.update(f,b,0,true);
        assertNull(life.focus);
    }

    @Test public void animalSizeInMetresUsesOnlyTheLocalProjection(){
        assertEquals(.26,Wildlife.width(0,1),.001);
        assertEquals(1.05,Wildlife.width(3,1),.001);
        assertEquals(.54,Wildlife.width(6,1),.001);
        assertEquals(.205,Wildlife.height(9,1),.001);
        assertEquals(1.30,RavenFlight.SPAN,.001);
        for(int i=0;i<12;i++){
            assertEquals(4*Wildlife.width(i,6),Wildlife.width(i,24),1e-8);
            assertEquals(4*Wildlife.height(i,6),Wildlife.height(i,24),1e-8);
        }
    }

    @Test public void flightsArePrecomputedAndCanBeSampledAtAnyFrameRate() throws Exception {
        GeoRiver f=MappedCourseTest.open(BendCourse.ORIGIN);
        WaterFootprint water=new WaterFootprint(f,-36,660);
        BankProfile bank=new BankProfile(f,243,-1);
        Animal bird=new Animal(RAVEN,243,bank,bank.ledge+.1,null);
        bird.plan(f,bank,water);
        RavenFlight path=bird.flight;
        assertNotNull(path);
        ShoreLife life=new ShoreLife();
        life.at[bird.s]=bird;
        Boat boat=new Boat(f);
        boat.reset(241,0);
        life.advance(f,boat,0);
        assertFalse(bird.flying());
        life.advance(f,boat,.3);
        assertTrue(bird.flying());
        assertEquals(bird.e,bird.x,1e-6);
        assertEquals(bird.n,bird.y,1e-6);
        for(int i=1;i<=120;i++)life.advance(f,boat,.3+i/60.);
        double e=bird.x,n=bird.y,z=bird.height,heading=path.heading;
        assertTrue(water.covers(e,n));
        assertTrue(z>bank.rise+1);
        assertTrue(hypot(e-bird.e,n-bird.n)>6);
        assertTrue(abs(path.roll)<=.56);
        life.advance(f,boat,bird.duration+1);
        assertEquals(0,bird.opacity,0);
        life.reset();
        assertSame(path,bird.flight);
        assertEquals(-1,bird.startled,0);
        life.advance(f,boat,.3);
        life.advance(f,boat,2.3);
        assertEquals(e,bird.x,1e-8);
        assertEquals(n,bird.y,1e-8);
        assertEquals(z,bird.height,1e-8);
        assertEquals(heading,path.heading,1e-8);
    }

    @Test public void approachSendsTheSquirrelInlandAndTheBeaverIntoWater() throws Exception {
        GeoRiver f=MappedCourseTest.open(BendCourse.ORIGIN);
        WaterFootprint water=new WaterFootprint(f,-36,660);
        Boat boat=new Boat(f);
        for(int kind:new int[]{BEAVER,SQUIRREL}){
            int s=kind==BEAVER?254:283;
            BankProfile bank=new BankProfile(f,s,kind==BEAVER?1:-1);
            Animal a=new Animal(kind,s,bank,kind==BEAVER?.21:bank.ledge+.10,null);
            a.plan(f,bank,water);
            boat.reset(s-23,0);
            a.advance(f,boat,1);
            assertEquals(-1,a.startled,0);
            boat.reset(s-2,0);
            a.advance(f,boat,2);
            assertEquals(2,a.startled,0);
            if(kind==BEAVER){
                assertEquals(2.85,a.splash,1e-8);
                a.advance(f,boat,a.splash);
                assertTrue(water.covers(a.x,a.y));
                assertTrue(water.covers(a.slapE(),a.slapN()));
                assertEquals(0,a.height,1e-8);
            }else{
                for(int i=1;i<=60;i++){
                    a.advance(f,boat,2+a.duration*i/60);
                    assertFalse(water.covers(a.x,a.y));
                    assertEquals(bank.elevation(bank.ledge+.1+hypot(a.x-a.e,a.y-a.n)),a.height,1e-6);
                }
                assertTrue(hypot(a.x-a.e,a.y-a.n)>3);
            }
            a.advance(f,boat,7);
            assertEquals(0,a.opacity,0);
            a.reset();
            assertEquals(a.e,a.x,0);
            assertEquals(a.n,a.y,0);
            assertEquals(-1,a.splash,0);
            assertEquals(1,a.opacity,0);
        }
    }
}
