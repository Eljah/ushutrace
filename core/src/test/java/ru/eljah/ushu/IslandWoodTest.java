package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class IslandWoodTest {
    private static byte[] read(String id)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets/"+id+".bin"));
    }
    private static Race route()throws Exception{
        return Race.journey(read("yushut"),read("ilet"),GeoRiver.START,null,read("ilet-drift"));
    }
    private static Crew crew(){
        return new Crew((Preferences)Proxy.newProxyInstance(Preferences.class.getClassLoader(),
                new Class<?>[]{Preferences.class},(o,m,a)->a[1]));
    }
    private static final int[] CENTRES={147025,148990};

    @Test public void strandedOnBothIslandsAtDistinctLevels()throws Exception{
        Race r=route();
        IslandWood w=r.islandWood;
        assertTrue(w.trees.isEmpty());
        Crew crew=crew();
        for(int centre:CENTRES){
            r.startAt(crew,centre-r.river.origin());
            assertTrue(w.trees.size()>=20);
            int[] counts=new int[3];
            double[] sum=new double[3];
            int fresh=0,wet=0,twigs=0;
            for(FallenTree t:w.trees){
                counts[t.strand]++;
                sum[t.strand]+=.5*(t.rootZ-t.radius+t.tipZ-t.rad(1));
                if(!t.old){
                    assertTrue(t.branches().length>0);
                    fresh++;
                }
                if(t.jam)twigs++;
                boolean immersed=t.rootZ<t.radius||t.tipZ<t.rad(1);
                assertEquals(immersed,r.wood.patch(t)!=null);
                if(immersed)wet++;
                double support=1;
                for(int j=0;j<=100;j++){
                    double u=j*.01;
                    double z=-TimberSeat.depth(r.river,t.x(u),t.y(u),t.rootStation);
                    double base=t.z(u)-t.rad(u);
                    assertTrue("buried trunk",base-z>-.018);
                    assertTrue("floating end",base-max(z,0)<.24);
                    if(z>0)support=min(support,base-z);
                }
                assertTrue("no support on the island",support<.026);
            }
            assertTrue(fresh>2&&fresh<w.trees.size()-3&&wet>3&&twigs>3);
            for(int n:counts)assertTrue(n>=3);
            assertTrue(sum[1]/counts[1]>sum[0]/counts[0]+.10);
            assertTrue(sum[0]/counts[0]>sum[2]/counts[2]+.10);
        }
        r.start(crew);
        assertTrue(w.trees.isEmpty());
    }

    @Test public void bothBranchesRemainNavigableAndLaunchAvoidsLogs()throws Exception{
        Race r=route();
        GeoRiver f=(GeoRiver)r.river;
        Crew crew=crew();
        int rows=0;
        for(int centre:CENTRES){
            for(int metre=centre-65;metre<=centre+65;metre+=5){
                double s=metre-f.origin();
                int first=17,last=-1;
                for(int j=0;j<17;j++)if(f.islandAt(f.stripCenter(j,s),s)){
                    first=min(first,j);
                    last=max(last,j);
                }
                if(last<0)continue;
                rows++;
                for(int target:new int[]{first-1,last+1}){
                    r.startFromAtlas(crew,AtlasLaunch.parse(Integer.toString(metre),Integer.toString(target)));
                    assertEquals(metre,r.station+f.origin(),.001);
                    assertTrue(r.landmarks.clear(r.boat));
                    assertFalse(r.islandWood.resolve(r.boat,0));
                    double d=f.offset(r.boat.x,r.boat.y,s);
                    assertTrue(target<first?d<f.stripCenter(first,s):d>f.stripCenter(last,s));
                }
            }
        }
        assertTrue(rows>=35);
    }

    @Test public void exposedEndsBlockTheHullAndAllowRescue()throws Exception{
        Race r=route();
        GeoRiver f=(GeoRiver)r.river;
        Crew crew=crew();
        for(int centre:CENTRES){
            r.startAt(crew,centre-f.origin());
            boolean touched=false;
            // Approach a sloping end from clear water. Exclude dry starts.
            outer:for(FallenTree t:r.islandWood.trees){
                if(r.wood.patch(t)==null)continue;
                for(int u=0;u<=1;u++){
                    double s=f.station(t.x(u),t.y(u),t.rootStation);
                    double d=f.offset(t.x(u),t.y(u),s);
                    for(int a=-2;a<=2;a+=2)for(int n=-7;n<=7;n++){
                        if(!r.boat.tryPlace(s+a,d+.2*n-f.center(s+a)))continue;
                        if(!r.islandWood.resolve(r.boat,0))continue;
                        r.station=r.boat.station;
                        r.resolve(r.boat,1./120);
                        touched=true;
                        break outer;
                    }
                }
            }
            assertTrue(touched&&r.onWood());
            r.rescue();
            assertFalse(r.onWood());
            assertTrue(r.boat.minDepth(-1)>.14&&r.boat.minDepth(1)>.14);
            assertFalse(r.islandWood.resolve(r.boat,0));
        }
    }
}
