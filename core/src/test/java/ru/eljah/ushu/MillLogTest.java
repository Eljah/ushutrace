package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static org.junit.Assert.*;

public class MillLogTest {
    @Test public void logDistinguishesPlantedBladeLiftAndActiveReverse(){
        MillLog log=new MillLog();
        log.brace(0,true,7,Double.NaN,3);
        log.brace(0,true,7,7.4,4);
        log.brace(0,false,8,8,5);
        log.stroke(0,true,9,9,6);
        assertEquals(3,log.size());
        assertEquals(1,log.order(0).brace);
        assertEquals(7.4,log.order(0).start,0);
        assertEquals(-1,log.order(1).brace);
        assertEquals(0,log.order(2).brace);
        assertTrue(log.order(2).back);
        log.brace(5,Race.RUDDER,10,Double.NaN,6);
        log.brace(5,Race.RUDDER,10,10.5,7);
        assertEquals(4,log.size());
        assertEquals(Race.RUDDER,log.order(3).brace);
        assertEquals(10.5,log.order(3).start,0);
    }

    @Test public void recordsIssueOrderEvenIfAnotherSeatMovesFirst(){
        MillLog log=new MillLog();
        log.sent(0,false,411,26);
        log.sent(5,true,411.1,26.2);
        log.sent(3,true,411.2,26.4);
        log.stroke(5,true,411.1,411.5,26.9);
        log.stroke(0,false,411,411.8,27.5);
        log.stroke(1,false,412.3,412.3,28); // immediate practice command
        assertEquals(4,log.size());
        assertEquals(0,log.order(0).seat);
        assertEquals(26,log.order(0).station,0);
        assertEquals(27.5,log.order(0).startStation,0);
        assertEquals(.8,log.order(0).start-log.order(0).sent,1e-9);
        assertTrue(log.order(1).back);
        assertEquals(.4,log.order(1).start-log.order(1).sent,1e-9);
        assertFalse(log.order(2).started());
        assertTrue(log.order(3).started());
        assertEquals(412.3,log.order(3).start,1e-9);
    }

    @Test public void boundedHistoryRetainsRecentCommandsAndKeepsBothTrackEndpoints() throws Exception {
        MillLog log=new MillLog();
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        Boat b=new Boat(f);
        MillTrial m=new MillTrial(f);
        m.launch(b);
        for(int i=0;i<MillLog.CAPACITY+20;i++){
            log.stroke(2,true,i,i+.1,b.station);
            log.sample(f,b,m,i);
        }
        assertEquals(MillLog.CAPACITY,log.size());
        assertEquals(20,log.skipped());
        assertEquals(20.,log.order(0).sent,0);
        assertEquals(MillLog.CAPACITY+19,log.order(log.size()-1).sent,0);
        assertEquals(0,log.at(0).time,0);
        assertTrue(log.at(14.1).time<=14.1);
        assertEquals(MillLog.CAPACITY+19,log.at(1e9).time,0);
    }

    @Test public void realHullCoordinatesAndFirstContactSurviveStopInsideSampleInterval() throws Exception {
        MillLog log=new MillLog();
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        Boat b=new Boat(f);
        MillTrial m=new MillTrial(f);
        m.launch(b);
        log.sample(f,b,m,340);
        MillLog.Frame frame=log.path[0];
        assertTrue(frame.bow.s>frame.stern.s);
        assertTrue(frame.bow.d>0);
        assertEquals(b.worldX(0,2.4,.14),f.east(frame.bow.d,frame.bow.s),.12);
        assertEquals(b.worldY(0,-2.4,.14),f.north(frame.stern.d,frame.stern.s),.12);
        b.contacts++;
        log.sample(f,b,m,340.01);
        b.contacts++;
        m.contact=m.piles[0];m.failed=true;
        log.sample(f,b,m,340.02);
        assertEquals(340.01,log.bankTime,0);
        assertEquals(m.s,log.impact.s,0);
        assertEquals(m.piles[0],log.impact.d,0);
        assertEquals(2,log.count);
        assertEquals(340.02,log.path[1].time,0);
        assertNull(log.lost);
    }

    @Test public void firstLossOfControlIsMeasuredRelativeToTheCurrentReach() throws Exception {
        MillLog log=new MillLog();
        Flow f=MappedCourseTest.open(MillTrial.ORIGIN);
        Boat b=new Boat(f);
        MillTrial m=new MillTrial(f);
        b.station=m.s+5;
        b.x=f.east(0,b.station);b.y=f.north(0,b.station);
        b.yaw=f.direction(b.station)+Math.PI*2;
        b.vx=Math.sin(b.yaw);b.vy=Math.cos(b.yaw);
        m.cleared=true;
        log.sample(f,b,m,450);
        assertNull(log.lost);
        b.yaw+=MillTrial.MAX_YAW+.01;
        log.sample(f,b,m,450.01);
        log.sample(f,b,m,450.05);
        assertEquals(450.01,log.lostTime,0);
        assertEquals(b.station,log.lost.s,0);
    }

    @Test public void reportHandlesEmptyPartialAndFullPages(){
        MillReport r=new MillReport();
        r.reset();
        assertEquals(-1,r.select(0));
        r.action(MillReport.PREV);
        assertEquals(11,r.select(12));
        r.action(MillReport.PREV);
        assertEquals(9,r.select(12));
        r.action(MillReport.NEXT);
        assertEquals(10,r.select(12));
        r.action(MillReport.NEXT);
        assertEquals(11,r.select(12));
        r.reset();
        assertEquals(2,r.select(3));
        r.action(MillReport.PREV);
        assertEquals(0,r.select(3));
    }
}
