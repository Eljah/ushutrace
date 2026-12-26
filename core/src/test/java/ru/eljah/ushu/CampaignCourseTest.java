package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import org.junit.Test;
import ru.eljah.ushu.sim.Flow;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.Locale;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class CampaignCourseTest {
    private final String inventory=TreeGapTest.inventory();

    private byte[] survey() throws IOException {
        try(InputStream input=getClass().getResourceAsStream("/assets/yushut.bin");
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            assertNotNull(input);
            byte[] buf=new byte[8192];
            for(int n;(n=input.read(buf))>0;)out.write(buf,0,n);
            return out.toByteArray();
        }
    }

    private static boolean seen(Flow f,double from,double target,double s){
        return TreeGap.clearRay(f,f.east(0,from),f.north(0,from),from,target,s);
    }

    @Test public void blindTurnAndWetOpeningsFitTheSurvey() throws IOException {
        JsonValue list=new JsonReader().parse(inventory);
        double mean=0;
        for(int day=1;day<=3;day++){
            int origin=CampaignCourse.origin(day);
            Flow f=MappedCourseTest.open(origin);
            assertEquals(origin,f.origin(),0);
            for(JsonValue j=list.get("wood").child;j!=null;j=j.next){
                int pos=j.getInt("i")*list.getInt("step")-origin;
                assertTrue("Check revised wood against the scenario",pos<0||pos>Expedition.LEG);
            }
            double total=0;
            for(int s=0;s<Expedition.LEG;s++)total+=f.speed(0,s);
            assertTrue("Faster water each day",total/Expedition.LEG>mean);
            mean=total/Expedition.LEG;
            System.out.printf(Locale.ROOT,"Day %d centreline mean %.3f m/s%n",day,mean);
            TreeGap[] gaps=CampaignCourse.gaps(f,day,inventory);
            assertEquals(new int[]{4,6,7}[day-1],gaps.length);
            double previous=-10,side=0;
            for(TreeGap g:gaps){
                double s=g.s,centre=.5*(g.left+g.right);
                assertTrue(s>=12&&s<=188&&s-previous>=19);
                assertTrue(g.left>f.left(s)&&g.right<f.right(s)&&g.right-g.left>2.4);
                for(int j=-4;j<=4;j++)for(int k=-1;k<=1;k+=2)
                    assertTrue("Depth under float",f.waterDepth(centre+k*.89,s+j)>=.18);
                if(day==1)assertTrue(seen(f,max(0,s-42),centre,s));
                if(day==3&&previous>0){
                    assertTrue(s-previous<=28);
                    assertTrue(centre*side<0);
                }
                side=centre;
                previous=s;
            }
            if(day==2){
                TreeGap bend=gaps[3];
                double centre=.5*(bend.left+bend.right);
                assertTrue(seen(f,bend.s-40,bend.left,bend.s));
                assertFalse(seen(f,bend.s-40,centre,bend.s));
                assertTrue(seen(f,bend.s-30,centre,bend.s));
                assertFalse(seen(f,bend.s-30,bend.right,bend.s));
                assertTrue(seen(f,bend.s-23,bend.right,bend.s));
            }
        }
    }

    @Test public void aTrunkTipIsVisibleBeforeTheRouteIsKnown() throws IOException {
        Race r=new Race(MappedCourseTest.open(CampaignCourse.origin(2)));
        Flow f=r.river;
        TreeGap g=CampaignCourse.gaps(f,2,inventory)[3];
        r.station=g.s-40;
        r.boat.x=f.east(0,r.station);
        r.boat.y=f.north(0,r.station);
        assertTrue(r.exposedTip(g,true)<g.left);
        assertEquals(g.right,r.exposedTip(g,false),0);
        assertFalse(r.lineOfSight((g.left+g.right)*.5,g.s));
    }

    private static Crew crew(){
        return new Crew((Preferences) Proxy.newProxyInstance(Preferences.class.getClassLoader(),
            new Class<?>[]{Preferences.class},(proxy,method,args)->args[1]));
    }

    @Test public void aWrongFirstStrokeCanBeCorrected() throws IOException {
        Race r=Race.course(survey(),inventory,1,null);
        r.depart(crew());
        // Aim the wrong way with the starboard side. Let the crew finish
        // the first imperfect novice stroke before handing over to Pilot.
        r.command(7,false);
        Pilot pilot=new Pilot();
        for(int frame=0;frame<60*60&&r.next==0;frame++){
            if(frame>=100)pilot.steer(r);
            r.step(1./60);
        }
        assertEquals(1,r.hits);
        assertEquals(0,r.penalty());
    }

    @Test public void ordinaryCommandsCanClearAllThreeReaches() throws IOException {
        byte[] map=survey();
        run(map,false,"012345","012345","012345");
        run(map,true, "012345","068375","063874");
        run(map,true, "083765","083765","083765");
        run(map,false,"412365","672385","678345");
        run(map,false,"058376","058376","058376");
    }

    @Test public void aFailedFinalCanBeReplayedFromAnUnchangedLanding() throws IOException {
        byte[] map=survey();
        Crew crew=crew();
        Race camp=run(map,false,"012345","012345","012345");
        Race first=Race.course(map,inventory,4,camp);
        first.depart(crew);
        double delay=first.trip.lastDelay(0),accuracy=first.trip.response(0);
        first.command(7,false);
        for(int i=0;i<200;i++)first.step(1./60);
        first.rescue();
        assertTrue(first.done&&first.mill.failed);
        Race retry=Race.course(map,inventory,4,camp);
        retry.depart(crew);
        assertEquals(camp.time,retry.time,0);
        assertEquals(camp.penalty(),retry.penalty());
        assertEquals(delay,retry.trip.lastDelay(0),0);
        assertEquals(accuracy,retry.trip.response(0),0);
        assertEquals(600,retry.trip.progress(),0);
        assertFalse(retry.trip.pending(0));
        assertFalse(retry.mill.failed);
        Pilot pilot=new Pilot();
        for(int i=0;i<180*60&&!retry.done;i++){
            pilot.steer(retry);
            retry.step(1./60);
        }
        assertTrue(retry.mill.passed);
    }

    private Race run(byte[] map,boolean clean,String... plan){
        Crew crew=crew();
        Pilot pilot=new Pilot();
        Race camp=null;
        for(int day=1;day<=3;day++){
            for(int i=0;i<6;i++)crew.choose(i,plan[day-1].charAt(i)-'0');
            Race r=Race.course(map,inventory,day,camp);
            r.trip.preview(crew);
            r.depart(crew);
            assertEquals(camp==null?0:camp.time,r.time,0);
            assertEquals(camp==null?0:camp.penalty(),r.penalty());
            double elapsed=r.time,maxDelay=0;
            int count=0;
            double[] decision=new double[r.gaps.length],sight=new double[r.gaps.length];
            double[] first=new double[r.gaps.length];
            for(int frame=0;frame<60*240&&!r.trip.camp;frame++){
                for(int i=count;i<r.gaps.length&&r.gaps[i].s-r.station<=TreeGap.REACH;i++)
                    if(first[i]==0&&r.visible(i))first[i]=r.gaps[i].s-r.station;
                if(r.next<r.gaps.length&&sight[r.next]==0&&r.visible(r.next)){
                    sight[r.next]=r.gaps[r.next].s-r.station;
                    decision[r.next]=r.time;
                }
                pilot.steer(r);
                r.step(1./60);
                for(int id:crew.seats)maxDelay=max(maxDelay,r.trip.lastDelay(id));
                if(count>=r.gaps.length||r.station<r.gaps[count].s)continue;
                TreeGap g=r.gaps[count];
                double yaw=r.river.direction(g.s)-r.river.direction(g.s-30);
                assertTrue("Room for at least one order and recovery",sight[count]>0&&r.time-decision[count]>maxDelay+1.4);
                if(plan[2].equals("063874"))System.out.printf(Locale.ROOT,
                    "Leg %d s=%.0f first=%.1f sight=%.1f width=%.2f bend=%+.0f entry=%.2f m/s interval=%.2f s budget=%.2f s%n",
                    day,g.s,first[count],sight[count],g.right-g.left,toDegrees(atan2(sin(yaw),cos(yaw))),
                    hypot(r.boat.vx,r.boat.vy),r.time-elapsed,r.time-decision[count]);
                elapsed=r.time;
                count++;
            }
            System.out.printf(Locale.ROOT,"Campaign %s day %d %.2f s %d/%d clean %d bank max delay %.2f s total %.2f s%n",
                String.join("/",plan),day,r.time-r.stageStart,r.hits,r.gaps.length,r.boat.contacts,maxDelay,r.time+r.penalty());
            assertTrue(r.trip.camp);
            assertEquals(day*Expedition.LEG,r.trip.progress(),0);
            assertEquals(r.gaps.length,r.hits+r.treeContacts);
            if(day==1||clean)assertEquals(0,r.penalty());
            camp=r;
        }
        return camp;
    }
}
