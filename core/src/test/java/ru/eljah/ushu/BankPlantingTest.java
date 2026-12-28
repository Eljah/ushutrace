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
        // Look for trees that would be planted in the approach if the
        // returning bank tested only its own one-metre strip. The exact
        // sites change with the shape of the bend and JVM/GWT seeds.
        int rejected=0;
        for(int s=365;s<400;s++){
            BankPlanting localOnly=patch(river,new WaterFootprint(river,s,s+1),s,-1);
            BankPlanting actual=patch(river,water,s,-1);
            for(BankPlanting.Site tree:localOnly.sites){
                double local=river.station(tree.e,tree.n,349);
                if(local<346||local>=350||river.waterDepth(river.offset(tree.e,tree.n,local),local)<=1)continue;
                assertTrue(water.covers(tree.e,tree.n));
                for(BankPlanting.Site site:actual.sites)assertNotEquals(tree.seed,site.seed);
                rejected++;
            }
        }
        assertTrue(rejected>=3);
        // The inner shore now exists on both legs of this bend.
        for(boolean edge:patch(river,water,389,-1).edge)assertTrue(edge);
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

    @Test public void separateMeandersStillHideSubmergedShore() throws Exception {
        GeoRiver river=new GeoRiver(atlas(),73825);
        WaterFootprint water=new WaterFootprint(river,-36,660);
        // A different reach, 247 metres around the loop, covers this edge.
        for(boolean edge:patch(river,water,83,1).edge)assertFalse(edge);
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
