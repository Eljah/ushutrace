package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import static org.junit.Assert.*;

public class StudyStrokeTest {
    private final Boat boat=new Boat(new River());
    private final StudyStroke study=new StudyStroke();
    private final Crew crew=new Crew((Preferences)Proxy.newProxyInstance(
            Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},
            (proxy,method,args)->args[1])); // choose the default seat allocation
    private final RowPose[] poses=new RowPose[6];

    public StudyStrokeTest(){
        for(int i=0;i<poses.length;i++)poses[i]=new RowPose();
    }

    @Test public void allBladesMatchTheOrdinaryStrokeFromRest(){
        Boat reference=new Boat(new River());
        boat.station=156;
        boat.contacts=3;
        boat.vx=.63;
        for(boolean reverse:new boolean[]{false,true}){
            reference.reset();
            for(int i=0;i<6;i++)reference.stroke(i,reverse);
            double previous=0;
            for(double phase:new double[]{.023,.089,.247,.38,.5267,.663,.764,.89,.949,.992}){
                reference.rehearse(phase-previous);
                previous=phase;
                study.seek(boat,crew,poses,reverse,phase);
                for(int i=0;i<6;i++){
                    assertEquals(reference.busy(i),boat.busy(i));
                    assertEquals(reference.bladeX(i),poses[i].blade.x,1e-12);
                    assertEquals(reference.bladeY(i),poses[i].blade.y,1e-12);
                    assertEquals(reference.bladeZ(i),poses[i].blade.z,1e-12);
                    assertEquals(boat.bladeX(i),poses[i].blade.x,0);
                    assertEquals(boat.bladeY(i),poses[i].blade.y,0);
                    assertEquals(boat.bladeZ(i),poses[i].blade.z,0);
                }
            }
        }
        assertEquals(156,boat.station,0);
        assertEquals(3,boat.contacts);
        assertEquals(.63,boat.vx,0);
    }

    private double[] sample(boolean reverse,double phase){
        double[] state=new double[1+6*38];
        state[0]=study.seek(boat,crew,poses,reverse,phase);
        int n=1;
        for(RowPose r:poses){
            for(RowPose.Point p:new RowPose.Point[]{r.blade,r.axis,r.hip,r.neck,r.head,
                    r.in.root,r.in.elbow,r.in.hand,r.out.root,r.out.elbow,r.out.hand}){
                state[n++]=p.x;state[n++]=p.y;state[n++]=p.z;
            }
            state[n++]=r.twist;state[n++]=r.look;state[n++]=r.roll;
            state[n++]=r.power;state[n++]=r.lag;
        }
        return state;
    }

    @Test public void replayKeepsInertiaButDoesNotDependOnSliderHistory(){
        for(boolean reverse:new boolean[]{false,true}){
            double[] expected=sample(reverse,.4137);
            assertTrue(Math.abs(poses[0].lag)>.01);
            sample(reverse,.98);
            sample(!reverse,.45);
            sample(reverse,.12);
            assertArrayEquals(expected,sample(reverse,.4137),0);
            double look=poses[0].look;
            crew.choose(0,8);
            sample(reverse,.4137);
            assertNotEquals(look,poses[0].look,1e-8);
            crew.choose(0,0);
            assertArrayEquals(expected,sample(reverse,.4137),0);
        }
    }

    @Test public void exactLoopEndpointsAndContinuousFractionalFrames(){
        double[] rest=sample(false,0);
        for(boolean reverse:new boolean[]{false,true}){
            assertArrayEquals(rest,sample(reverse,1),0);
            for(int i=0;i<6;i++)assertFalse(boat.busy(i));
            assertArrayEquals(rest,sample(reverse,1-1e-7),1e-7);
            for(int frame=1;frame<60;frame++){
                double t=frame/60.;
                assertArrayEquals(sample(reverse,t-1e-9),sample(reverse,t+1e-9),1e-6);
            }
        }
    }
}
