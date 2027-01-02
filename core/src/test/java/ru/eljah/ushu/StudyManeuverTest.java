package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.FootPush;
import ru.eljah.ushu.sim.River;
import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.StudyManeuver.*;

public class StudyManeuverTest {
    private final Boat boat=new Boat(new River());
    private final StudyManeuver study=new StudyManeuver();

    @Test public void restingAndOverboardLoopsReleaseBothRuddersAndPushesAndNeverStartAnotherStroke(){
        for(int action:new int[]{EXHAUSTED,OVERBOARD})for(int seat=4;seat<=5;seat++){
            assertEquals(10,seconds(action),0);
            double clock=study.pose(boat,seat,action,0);
            for(int previous:new int[]{PUSH,RUDDER,PLANT,BRAKE}){
                study.pose(boat,seat,previous,.5);
                assertTrue(boat.busy(seat));
                for(double phase:new double[]{.5,.1,.8,.3,1}){
                    double now=study.pose(boat,seat,action,phase);
                    if(phase==1)assertEquals(clock,now,1e-9);
                    else assertTrue(now>clock);
                    for(int i=0;i<6;i++){
                        assertFalse(boat.busy(i));
                        assertFalse(boat.rudder(i));
                        assertFalse(boat.planted(i));
                        assertTrue(boat.bladeZ(i)>0);
                        assertEquals(0,boat.takeWork(i),0);
                    }
                }
            }
        }
    }

    @Test public void tabanHoldsABladeBesideTheSeatWithoutDrawingItOrSettingARudder(){
        for(int seat=0;seat<6;seat++){
            study.pose(boat,seat,PLANT,.2);
            double y=boat.bladeY(seat);
            assertEquals(Boat.seatY(seat),y,.1);
            for(double phase:new double[]{.30,.5,.65,.4}){
                study.pose(boat,seat,PLANT,phase);
                assertTrue(boat.planted(seat));
                assertFalse(boat.rudder(seat));
                assertFalse(boat.stroking(seat));
                assertEquals(y,boat.bladeY(seat),1e-12);
                assertEquals(0,boat.rudderTurn(seat),0);
                assertTrue(boat.bladeZ(seat)<0);
            }
            study.pose(boat,seat,PLANT,.97);
            assertFalse(boat.busy(seat));
            assertTrue(boat.bladeZ(seat)>0);
        }
    }

    @Test public void rudderAndBrakePresentDifferentFacesOnBothSides(){
        for(int seat=4;seat<=5;seat++){
            study.pose(boat,seat,RUDDER,.5);
            assertTrue(boat.rudder(seat));
            assertEquals(1,boat.rudderTurn(seat),0);
            assertTrue(boat.bladeY(seat)<-Boat.LENGTH/2);
            assertTrue(boat.bladeZ(seat)<0);

            study.pose(boat,seat,BRAKE,.20);
            assertTrue(boat.rudder(seat));
            study.pose(boat,seat,BRAKE,.36);
            assertTrue(boat.bladeZ(seat)>0);
            assertTrue(boat.rudderTurn(seat)>0&&boat.rudderTurn(seat)<1);
            study.pose(boat,seat,BRAKE,.50);
            assertTrue(boat.planted(seat));
            assertFalse(boat.rudder(seat));
            assertEquals(0,boat.rudderTurn(seat),0);
            assertTrue(abs(boat.bladeY(seat)-Boat.seatY(seat))<.1);
            assertTrue(boat.bladeZ(seat)<0);
        }
    }

    @Test public void bothSolesStayOnTheVisibleTrunkThroughoutExtension(){
        // The stem is specified in boat metres even when the race starts
        // at a bend well away from the world origin.
        boat.reset(140,0);
        for(int seat=4;seat<=5;seat++){
            double first=0,last=0,length=0;
            for(int i=0;i<=35;i++){
                double now=study.pose(boat,seat,PUSH,(.49+.01*i)/1.40);
                FootPush push=boat.push(seat);
                assertTrue(push.active());
                assertEquals(1,push.feet(),1e-10);
                assertEquals(1,push.stow(),1e-10);
                assertEquals(0,push.impulse(),0);
                assertEquals(signum(Boat.seatX(seat)),signum(study.logX),0);
                RowPose row=new RowPose();
                row.update(boat,seat,seat,now);
                for(int sign=-1;sign<=1;sign+=2){
                    LegPose leg=new LegPose();
                    leg.solve(seat,sign,now);
                    leg.push(boat,row,seat,sign);
                    assertTrue(leg.ankle.y>study.logStart&&leg.ankle.y<study.logEnd);
                    assertEquals(LOG_RADIUS,hypot(leg.ankle.x-study.logX,
                            leg.ankle.z-LegPose.SOLE-study.logZ),1e-9);
                    double reach=hypot(leg.ankle.x-leg.hip.x,leg.ankle.z-leg.hip.z);
                    if(i==0)length=reach;
                    if(i==35)assertTrue(reach>length+.07);
                }
                if(i==0)first=abs(study.logX);
                last=abs(study.logX);
            }
            assertEquals(.15,last-first,1e-10);
        }
    }

    @Test public void seekingAcrossActionsLeavesNoStalePushOrRaceImpulse(){
        boat.vx=.58;
        double[] before=boat.motion();
        study.pose(boat,5,PUSH,.45);
        double x=boat.push(5).targetX(boat);
        for(int action:new int[]{BRAKE,RUDDER,PUSH,PLANT}){
            for(double phase:new double[]{.91,.25,.73,.12,.50,.99,0,1}){
                study.pose(boat,4,action,phase);
                for(int seat=0;seat<6;seat++){
                    if(seat!=4||phase==0||phase==1)assertFalse(boat.busy(seat));
                    assertEquals(0,boat.takeWork(seat),0);
                }
                assertArrayEquals(before,boat.motion(),0);
            }
        }
        study.pose(boat,5,PUSH,.45);
        assertTrue(boat.push(5).active());
        assertEquals(x,boat.push(5).targetX(boat),0);
    }
}
