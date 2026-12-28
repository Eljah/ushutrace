package ru.eljah.ushu;

import org.junit.Test;
import java.io.*;
import ru.eljah.ushu.sim.GeoRiver;
import static org.junit.Assert.*;

public class MappedCourseTest {
    static GeoRiver open(double start) throws IOException {
        try(InputStream in=MappedCourseTest.class.getResourceAsStream("/assets/yushut.bin");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            assertNotNull(in);
            byte[] buffer=new byte[8192];
            for(int k;(k=in.read(buffer))>0;)bytes.write(buffer,0,k);
            return new GeoRiver(bytes.toByteArray(),start);
        }
    }

    @Test public void axisAndVectorRotation() throws Exception {
        GeoRiver r=open(GeoRiver.START);
        assertEquals(98695,r.origin(),.001);
        double turn=0;
        for(int i=0;i<=600;i+=3){
            double x=r.east(0,i),y=r.north(0,i),t=r.direction(i);
            assertEquals(i,r.station(x,y,i),.0001);
            assertEquals(2,r.offset(r.east(2,i),r.north(2,i),i),.001);
            r.locate(i);
            assertTrue(r.width(i)>=4);
            assertTrue(r.depth(x,y)>.1);
            assertEquals(0,r.waterDepth(r.right(i)+1,i),0);
            assertEquals(r.speed(0,i),Math.sin(t)*r.vx(x,y)+Math.cos(t)*r.vy(x,y),.0001);
            assertEquals(r.drift(0,i),Math.cos(t)*r.vx(x,y)-Math.sin(t)*r.vy(x,y),.0001);
            turn+=Math.abs(Math.sin(t-r.direction(i+3)));
        }
        assertTrue(turn>1);
    }

    @Test public void reachAlwaysFitsTheSurvey() throws Exception {
        for(double s:new double[]{0,42000,121105,140253,Double.NaN}){
            GeoRiver r=open(s);
            assertTrue(r.origin()>=25&&r.origin()+650<140253);
            for(int i=-20;i<=645;i+=5)assertTrue(r.width(i)>=4);
        }
    }

    @Test public void mappedFinish() throws Exception {
        Race race=new Race(open(GeoRiver.START),TreeGapTest.inventory());
        Pilot pilot=new Pilot();
        for(int i=0;i<6;i++){
            Crew.Friend f=Crew.TEAM[i];
            race.boat.setCrew(i,f.kg,.01*f.power,.01*f.skill);
        }
        race.boat.reset();
        while(!race.done&&race.time<520){
            pilot.steer(race);
            race.step(1.0/60);
        }
        System.out.println("Mochalishche: "+race.station+" m, "+race.hits+" of "+race.gaps.length+" log gaps, "+race.penalty()+" penalty, "+race.time+" s");
        assertTrue(race.done);
        assertEquals(race.gaps.length,race.hits);
        assertEquals(0,race.penalty());
        assertEquals(0,race.rescues);
    }
}
