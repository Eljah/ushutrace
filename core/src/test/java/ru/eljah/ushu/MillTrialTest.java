package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static org.junit.Assert.*;

public class MillTrialTest {
    @Test public void crestUsesTheHydroLayoutAndFinalCurrent() throws Exception {
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        MillTrial m=new MillTrial(f);
        double w=f.width(m.s),a=f.left(m.s);
        Path csv=Paths.get("../hydro/data/structures.csv");
        if(Files.isRegularFile(csv)){
            String[] row=Files.readAllLines(csv,StandardCharsets.UTF_8).stream()
                .filter(l->l.startsWith("mill,663405191,")).findFirst().get().split(",");
            assertEquals(Double.parseDouble(row[10]),((m.left+m.right)/2-a)/w,1e-10);
            assertEquals(Double.parseDouble(row[11]),m.right-m.left,1e-10);
            assertEquals(Double.parseDouble(row[7]),2*m.radius,0);
            String[] centres=row[6].split("[|]");
            assertEquals(centres.length,m.piles.length);
            for(int i=0;i<m.piles.length;i++)assertEquals(Double.parseDouble(centres[i]),(m.piles[i]-a)/w,1e-10);
        }
        // Available during a reactor build after hydro:prepare-package.
        Path meta=Paths.get("../hydro/target/atlas/data/meta.json");
        if(Files.isRegularFile(meta)){
            JsonValue data=new JsonReader().parse(new String(Files.readAllBytes(meta),StandardCharsets.UTF_8));
            JsonValue site=data.get("structures").child;
            while(site!=null&&!site.getString("type").equals("mill"))site=site.next;
            assertNotNull(site);
            assertEquals(663405191,site.getInt("osm"));
            assertEquals(site.getInt("i")*data.getInt("step"),m.s+f.origin(),0);
        }
        double d=(m.left+m.right)*.5;
        assertTrue(f.speed(d,m.s)>1.7);
        assertTrue(f.speed(d,m.s)>2*f.speed(d,m.s-20));
        assertTrue(f.speed(d,m.s)>2*f.speed(d,m.s+20));
        assertTrue(f.waterDepth(d,m.s)>f.waterDepth(m.left-1,m.s));
    }

    private static void at(Boat b,Flow f,double d,double s){
        b.x=f.east(d,s);
        b.y=f.north(d,s);
        b.station=s;
    }

    @Test public void firstContactDistinguishesPilesAndEitherRockLip()throws Exception{
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        Boat b=new Boat(f);
        MillTrial layout=new MillTrial(f);
        for(double d:new double[]{layout.left+.98,layout.right-.98,layout.piles[0],layout.piles[1],layout.piles[2]}){
            MillTrial trial=new MillTrial(f);
            // Only the bow reaches the crest.
            at(b,f,d,trial.s-2.35);
            trial.update(b,b.station);
            assertTrue(trial.failed);
            assertFalse(trial.passed);
            assertFalse(Double.isNaN(trial.contact));
            if(d>layout.right)assertEquals("Задели сваю",trial.reason);
            else assertTrue(trial.reason.contains(d<0?"левого":"правого"));
            String reason=trial.reason;
            trial.fail("new attempt");
            trial.update(b,MillTrial.LENGTH);
            assertEquals(reason,trial.reason);
            assertFalse(trial.passed);
        }
    }

    @Test public void bowAloneIsNotEnoughAndThereIsRoomToRecoverHeading()throws Exception{
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        for(boolean recover:new boolean[]{false,true}){
            MillTrial t=new MillTrial(f);
            Boat b=new Boat(f);
            double d=.5*(t.left+t.right);
            for(double u=-4;u<=4;u+=.25){
                at(b,f,d,t.s+u);
                t.update(b,b.station);
                assertFalse(t.passed||t.failed);
                if(u<=2.4)assertFalse(t.cleared);
            }
            assertTrue(t.cleared);
            at(b,f,0,MillTrial.LENGTH);
            b.yaw=f.direction(b.station)+Math.toRadians(40);
            t.update(b,b.station);
            assertFalse(t.passed||t.failed);
            int end=MillTrial.LENGTH+(recover?6:10);
            at(b,f,0,end);
            b.yaw=f.direction(end);
            double sign=recover?1:-1;
            b.vx=sign*Math.sin(b.yaw);
            b.vy=sign*Math.cos(b.yaw);
            t.update(b,end);
            assertEquals(recover,t.passed);
            assertEquals(!recover,t.failed);
        }
    }

    @Test public void practiceNeedsSteeringAndDifferentCrewsCanFinish()throws Exception{
        byte[] data=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        Crew crew=new Crew((Preferences)Proxy.newProxyInstance(Preferences.class.getClassLoader(),
            new Class<?>[]{Preferences.class},(proxy,method,args)->args[1]));
        Pilot pilot=new Pilot();
        for(String plan:new String[]{"drift","012345","083765"}){
            Race r=Race.course(data,null,4,null);
            if(plan.length()==6)for(int i=0;i<6;i++)crew.seats[i]=plan.charAt(i)-'0';
            r.depart(crew);
            assertEquals(0,r.gaps.length);
            boolean drive=!plan.equals("drift");
            assertTrue(r.river.offset(r.boat.x,r.boat.y,0)>r.mill.right);
            while(!r.done&&r.time<180){
                if(drive)pilot.steer(r);
                r.step(1./60);
            }
            assertTrue(r.done);
            assertEquals(drive,r.mill.passed);
            assertEquals(!drive,r.mill.failed);
            if(!drive)assertTrue(r.station<r.mill.s);
        }
    }
}
