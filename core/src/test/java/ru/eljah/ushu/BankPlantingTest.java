package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class BankPlantingTest {
    private static byte[] atlas() throws Exception {
        return Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
    }

    @Test public void returningBankCannotPlantAcrossTheBoatAt349m() throws Exception {
        GeoRiver river=new GeoRiver(atlas(),BendCourse.ORIGIN);
        WaterFootprint water=new WaterFootprint(river,-36,660);
        // Two birches and a shrub from the web frame. Interpolate their
        // original anchors rather than relying on identical JVM/GWT seeds.
        for(double[] sample:new double[][]{{369.19,12.12},{369.46,10.10},{391.18,1.31}}){
            int s=(int)sample[0];
            BankProfile a=new BankProfile(river,s,-1),b=new BankProfile(river,s+1,-1);
            double t=sample[0]-s,d=sample[1];
            double e=(a.east+d*a.de)*(1-t)+(b.east+d*b.de)*t;
            double n=(a.north+d*a.dn)*(1-t)+(b.north+d*b.dn)*t;
            // They look dry from the downstream leg alone.
            assertFalse(new WaterFootprint(river,s,s+1).covers(e,n));
            double local=river.station(e,n,349);
            assertTrue(local>=346&&local<349);
            assertTrue(river.waterDepth(river.offset(e,n,local),local)>1);
            assertTrue(water.covers(e,n));
        }
        // The hidden shore should leave neither a line of sand nor reeds.
        BankPlanting hidden=patch(river,water,389,-1);
        for(boolean edge:hidden.edge)assertFalse(edge);
        BankPlanting right=patch(river,water,349,1);
        for(boolean edge:right.edge)assertTrue(edge);
        assertFalse(right.sites.isEmpty());
        for(int s=336;s<392;s++)for(int side:new int[]{-1,1}){
            for(BankPlanting.Site site:patch(river,water,s,side).sites){
                double local=river.station(site.e,site.n,349);
                if(local<340||local>356)continue;
                double d=river.offset(site.e,site.n,local);
                assertTrue("Standing plant in the approach at "+local,
                    d<=river.left(local)+.01||d>=river.right(local)-.01);
            }
        }
    }

    private static BankPlanting patch(GeoRiver river,WaterFootprint water,int s,int side){
        return new BankPlanting(water,new BankProfile(river,s,side),new BankProfile(river,s+1,side));
    }

    @Test public void projectedWaterFollowsTheCameraAndBothMeshWindings(){
        WaterFootprint frame=new WaterFootprint(2);
        float[][] rows=new float[3][(WaterFootprint.BANDS+2)*5];
        for(int i=0;i<=WaterFootprint.BANDS+1;i++){
            rows[0][5*i]=rows[1][5*i]=i;
            rows[1][5*i+1]=10;
            rows[2][5*i]=i+9;
            rows[2][5*i+1]=5;
        }
        frame.project(rows,2);
        assertTrue(frame.covers(2.5,2));
        assertTrue(frame.covers(22,6));
        assertFalse(frame.covers(22,2));
        assertTrue(frame.behind(12,6,0,0));
        assertFalse(frame.behind(12,6,0,1));
        frame.project(rows,1);
        assertFalse(frame.covers(22,6));
        for(float[] row:rows)for(int i=0;i<row.length;i+=5)row[i]+=100;
        frame.project(rows,2);
        assertFalse(frame.covers(2.5,2));
        assertTrue(frame.covers(102.5,2));
    }

    @Test public void treesAndUnderstoreyRemainOnLandAcrossReaches() throws Exception {
        byte[] bytes=atlas();
        for(int origin:new int[]{BendCourse.ORIGIN,GeoRiver.START,CampaignCourse.origin(2),
                                   CampaignCourse.origin(3),MillTrial.ORIGIN}){
            GeoRiver river=new GeoRiver(bytes,origin);
            WaterFootprint water=new WaterFootprint(river,-36,660);
            int trees=0,other=0;
            for(int side:new int[]{-1,1})for(int s=0;s<600;s++){
                for(BankPlanting.Site site:patch(river,water,s,side).sites){
                    assertFalse(water.covers(site.e,site.n));
                    if(site.kind<=BankPlanting.ALDER)trees++;else other++;
                }
                // Check every band, including the inner edge of folded sections.
                double d=river.stripCenter(s%17,s),d1=river.stripCenter(s%17,s+1);
                double e=.5*(river.east(d,s)+river.east(d1,s+1));
                double n=.5*(river.north(d,s)+river.north(d1,s+1));
                assertTrue(water.covers(e,n));
            }
            assertTrue(trees>1000&&other>1000);
        }
    }
}
