package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

/** CPU-side frustum and world masks, without an OpenGL context. */
public class ShoreSurveyTest {
    private static GeoRiver open()throws Exception{
        return GeoRiver.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),GeoRiver.START);
    }
    private static final TreeGap[] EMPTY=new TreeGap[0];

    @Test public void woodedNeckKeepsBothOpposingReachesAndDryLandBetweenThem()throws Exception{
        GeoRiver f=open();
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        int first=103808-GeoRiver.START,second=104208-GeoRiver.START;
        assertTrue(cos(f.direction(first)-f.direction(second))<-.9);
        double x=f.east(f.right(first),first),y=f.north(f.right(first),first);
        double u=f.east(f.right(second),second),v=f.north(f.right(second),second);
        double width=hypot(x-u,y-v);
        assertTrue(width>9&&width<11);
        world.survey(f,true,103675-GeoRiver.START,life,EMPTY);
        assertEquals(0,world.neck(103675-GeoRiver.START),0);
        for(int m:new int[]{103675,103735,103760,103795,103808,103815,104180,104208,103808}){
            int s=m-GeoRiver.START;
            world.follow(f,s,life,EMPTY);
            assertTrue(world.start()<first);
            assertTrue(world.start()+SceneWindow.END-SceneWindow.START>second);
            assertTrue(world.water.covers(f.east(0,first),f.north(0,first)));
            assertTrue(world.water.covers(f.east(0,second),f.north(0,second)));
            for(int i=1;i<10;i++)assertFalse(world.water.covers(x+(u-x)*i/10,y+(v-y)*i/10));
            if(s==first||s==second)assertTrue(world.neck(s)>.9);
        }
        int trees=0;
        for(int i=-8;i<=8;i++)for(int s:new int[]{first+i,second+i}){
            BankPlanting patch=world.planting[1][s-world.from];
            assertTrue(patch.edge[0]);
            for(BankPlanting.Site site:patch.sites){
                assertFalse(world.water.covers(site.e,site.n));
                if(site.kind<=BankPlanting.ALDER&&site.dist>0&&site.dist<width)trees++;
            }
        }
        assertTrue(trees>0);
    }

    @Test public void neckFramingIsContinuousReversibleAndIndependentOfLaunch()throws Exception{
        GeoRiver f=open();
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        int start=103720-GeoRiver.START;
        world.survey(f,true,start,life,EMPTY);
        double[] framing=new double[180];
        for(int i=0;i<framing.length;i++){
            int s=start+i;
            world.follow(f,s,life,EMPTY);
            framing[i]=world.neck(s);
            if(i>0)assertTrue(abs(framing[i]-framing[i-1])<.04);
        }
        assertEquals(0,framing[0],0);
        assertEquals(0,framing[framing.length-1],0);
        for(int i=framing.length-1;i>=0;i--){
            world.follow(f,start+i,life,EMPTY);
            assertEquals(framing[i],world.neck(start+i),0);
        }
        GeoRiver upstream=GeoRiver.journey(Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin")),
                Files.readAllBytes(Paths.get("src/main/resources/assets/ilet.bin")),0);
        world.survey(upstream,true,56790,life,EMPTY);
        assertTrue(abs(world.neck(56790))>.85);
        world.survey(f,false,0,life,EMPTY);
        assertEquals(0,world.neck(300),0);
    }

    @Test public void movingWindowPreservesActiveBankAndAnimalsInBothDirections()throws Exception{
        GeoRiver f=open();
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        world.survey(f,true,590,life,EMPTY);
        ShoreLife.Animal seen=null;
        for(int i=570;i<630;i++)if(life.at(i)!=null&&life.at(i).tree==null)seen=life.at(i);
        assertNotNull(seen);
        seen.startled=19;
        BankProfile bank=world.bank[0][600-world.from];
        BankPlanting patch=world.planting[0][600-world.from];
        for(int s:new int[]{599,600,608,624,605,590}){
            world.follow(f,s,life,EMPTY);
            assertSame(bank,world.bank[0][600-world.from]);
            assertSame(patch,world.planting[0][600-world.from]);
            assertSame(seen,life.at(seen.s));
            assertEquals(19,seen.startled,0);
        }
        world.survey(f,false,600,life,EMPTY);
        assertEquals(SceneWindow.START,world.start());
        assertEquals(0,world.follow(f,604,life,EMPTY));
    }

    @Test public void everyMilestoneAndMouthHaveBothBanksAndWaterAhead()throws Exception{
        GeoRiver f=open();
        ShoreSurvey world=new ShoreSurvey();
        ShoreLife life=new ShoreLife();
        SceneWindow scene=new SceneWindow();
        world.survey(f,true,0,life,EMPTY);
        for(double s=0;;s=min(s+600,f.remaining())){
            world.follow(f,s,life,EMPTY);
            int station=(int)s;
            double e=f.east(0,s),n=f.north(0,s),yaw=RiverView.course(f,s);
            assertTrue(world.water.covers(e,n));
            for(double ratio:new double[]{.045,.071,.142}){
                double zoom=720*ratio,base=720*(.375+.105*max(0,(ratio-.09)/.052));
                double lens=RiverView.surveyLens(zoom,720-base,0);
                scene.scan(world.bank,world.from,world.start(),e,n,sin(yaw),cos(yaw),0,
                    zoom,1280,720,base,lens);
                assertTrue(scene.waterFirst<=station&&scene.waterLast>station);
                assertTrue(scene.first<=station&&scene.last>station);
                for(int side=0;side<2;side++){
                    BankProfile b=world.bank[side][station-world.from];
                    assertEquals(station,b.station);
                    assertEquals(f.east(side==0?f.left(station):f.right(station),station),b.east,0);
                    assertEquals(f.north(side==0?f.left(station):f.right(station),station),b.north,0);
                    assertNotNull(world.planting[side][scene.waterLast-world.from]);
                }
            }
            if(s==f.remaining())break;
        }
    }

    @Test public void surveyAfterAShiftMatchesFreshSurveyEvenOnAFloodedBend()throws Exception{
        GeoRiver f=open();
        ShoreSurvey view=new ShoreSurvey(),fresh=new ShoreSurvey();
        ShoreLife animals=new ShoreLife();
        view.survey(f,true,1220,animals,EMPTY);
        boolean flooded=false;
        for(int s:new int[]{1259,1240,1238,39750,39719}){
            view.follow(f,s,animals,EMPTY);
            fresh.survey(f,true,s,new ShoreLife(),EMPTY);
            assertEquals(fresh.from,view.from);
            for(int side=0;side<2;side++)for(int i=0;i<view.planting[side].length;i++){
                BankPlanting p=view.planting[side][i],q=fresh.planting[side][i];
                assertArrayEquals(q.edge,p.edge);
                assertEquals(q.sites.size(),p.sites.size());
                for(int j=0;j<p.sites.size();j++){
                    BankPlanting.Site site=p.sites.get(j);
                    assertEquals(q.sites.get(j).seed,site.seed);
                    assertEquals(site.dist<0,view.water.covers(site.e,site.n));
                    if(site.dist<0){
                        flooded=true;
                        assertTrue(view.bank[side][i].flood>0);
                        assertTrue(site.kind<=BankPlanting.ALDER);
                    }
                }
            }
        }
        assertTrue(flooded);
    }
}
