package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.CrewArt.Layer;
import ru.eljah.ushu.RowPose.Point;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.CrewArt.Layer.*;
import static ru.eljah.ushu.CrewLife.*;

public class TaskPoseTest {
    private final Boat boat=new Boat(new River());

    private static double distance(Point a,Point b){
        double x=a.x-b.x,y=a.y-b.y,z=a.z-b.z;
        return sqrt(x*x+y*y+z*z);
    }
    private static void arm(RowPose.Arm a){
        assertEquals(RowPose.UPPER_ARM,distance(a.root,a.elbow),1e-6);
        assertEquals(RowPose.FOREARM,distance(a.elbow,a.hand),1e-6);
    }
    @Test public void bothSidesReachThePackAndTakeBackTheSamePaddle(){
        RowPose pose=new RowPose(),prev=new RowPose();
        for(int kind:new int[]{EAT,DRINK,CHANGE,PACK})for(int id=0;id<Crew.TEAM.length;id++){
            int ticks=durationTicks(id,kind);
            for(int i=0;i<6;i++)for(int step=0;step<=ticks;step++){
                double t=step/(double)ticks;
                pose.task.play(pose,boat,i,id,kind,t,DAY,RAIN,0);
                arm(pose.in);arm(pose.out);
                if(t<.19||t>.86)assertEquals(0,pose.task.visible,0);
                if(t>.19&&t<.21){
                    assertTrue(distance(pose.out.hand,pose.task.pocket)<.10);
                    assertEquals(1,pose.task.flap,0);
                }
                if(t>.115&&t<.915){
                    assertEquals(0,distance(pose.blade,prev.blade),1e-9);
                    assertTrue(pose.blade.z>.70);
                }
                if(step>0){
                    assertTrue(distance(pose.out.hand,prev.out.hand)<.14);
                    assertTrue(distance(pose.in.hand,prev.in.hand)<.14);
                    assertTrue(distance(pose.out.elbow,prev.out.elbow)<.15);
                    assertTrue(distance(pose.in.elbow,prev.in.elbow)<.15);
                }
                if(step==ticks||step==0){
                    assertEquals(RowPose.TOP,distance(pose.blade,pose.in.hand),.005);
                    assertEquals(RowPose.LOWER,distance(pose.blade,pose.out.hand),.005);
                }
                RowPose tmp=prev;prev=pose;pose=tmp;
            }
        }
    }

    @Test public void twoBitesAndAnUncappedBottleAtTheLips(){
        RowPose p=new RowPose();
        for(int i=0;i<6;i++){
            for(double t:new double[]{.5,.67}){
                p.task.play(p,boat,i,i,EAT,t,SWIM,SWIM,0);
                assertEquals(1,p.task.bite,0);
                assertTrue(distance(p.out.hand,p.task.mouth)<.11);
            }
            p.task.play(p,boat,i,i,EAT,.585,SWIM,SWIM,0);
            assertEquals(0,p.task.bite,0);
            p.task.play(p,boat,i,i,DRINK,.55,RAIN,RAIN,0);
            assertEquals(1,p.task.cap,0);
            Point h=p.out.hand,m=p.task.mouth;
            assertEquals(m.x,h.x,1e-9);
            assertEquals(m.y,h.y-.161*sin(p.task.tilt),1e-9);
            assertEquals(m.z,h.z+.161*cos(p.task.tilt),1e-9);
        }
    }

    private void change(MatchOrders q,RowPose p,int id,Layer target){
        CrewLife l=q.life(0);
        Layer from=current(l);
        Weather sky=target==RAIN?Weather.RAIN:target==SWIM?Weather.SUN:Weather.CLOUD;
        CrewEffort effort=new CrewEffort(id);
        for(int i=0;i<3600&&l.action()!=CHANGE;i++)l.tick(effort,sky,sky==Weather.SUN,0,true,false);
        assertEquals(CHANGE,l.action());
        int ticks=durationTicks(id,CHANGE);
        for(int i=0;i<ticks;i++){
            double t=i/(double)ticks;
            assertEquals(t,l.progress(),1e-12);
            assertSame(from,current(l));
            assertFalse(p.updateAboard(boat,0,id,i/60.,i%2==0,q,false));
            assertTrue(p.resting);
            TaskPose a=p.task;
            assertSame(target,a.to);
            assertSame(from,a.from);
            assertEquals(t>=.49,a.sleeve(false));
            assertEquals(t>=.565,a.sleeve(true));
            assertEquals(t>=.55,a.dressed());
            assertEquals(t>=.658,a.leg((int)p.side));
            assertEquals(t>=.714,a.leg((int)-p.side));
            if(i==ticks/2)restore(l,id);
            l.tick(effort,sky,sky==Weather.SUN,0,true,false);
        }
        assertSame(target,current(l));
        assertTrue(p.updateAboard(boat,0,id,ticks/60.,false,q,false));
        assertFalse(p.task.active());
    }
    private static void restore(CrewLife l,int id){
        Snapshot out=new Snapshot();l.snapshot(out);
        Snapshot in=new Snapshot(out.encode());
        CrewLife copy=new CrewLife(id);
        copy.snapshot(in);in.end();
        assertEquals(l.action(),copy.action());
        assertEquals(l.progress(),copy.progress(),0);
        assertSame(current(l),current(copy));
        assertSame(target(l),target(copy));
    }
    @Test public void allSixWeatherTransitionsAndAWetChangeFollowRealTimers(){
        Crew crew=new Crew(0);
        MatchOrders q=new MatchOrders(crew);
        int id=crew.seats[0];
        RowPose p=new RowPose();
        for(Layer target:new Layer[]{RAIN,SWIM,RAIN,DAY,SWIM,DAY})change(q,p,id,target);
        q.life(0).hit(3,0);
        assertTrue(q.life(0).wet());
        change(q,p,id,DAY);
        assertFalse(q.life(0).wet());
    }

    @Test public void interruptionRemovesThePropWithoutConsumingFood(){
        Crew crew=new Crew(0);
        MatchOrders q=new MatchOrders(crew);
        int id=crew.seats[0];
        RowPose p=new RowPose();
        CrewLife l=q.life(0);
        CrewEffort e=new CrewEffort(id);
        l.tick(e,Weather.CLOUD,false,90,true,false);
        for(int action:new int[]{DRINK,EAT}){
            assertEquals(action,l.action());
            for(int i=0;i<durationTicks(id,action)/2;i++)l.tick(e,Weather.CLOUD,false,0,true,false);
            restore(l,id);
            assertFalse(p.updateAboard(boat,0,id,1,false,q,false));
            assertEquals(1,p.task.visible,0);
            if(action==DRINK){
                while(l.action()==DRINK)l.tick(e,Weather.CLOUD,false,0,true,false);
                l.tick(e,Weather.CLOUD,false,0,true,false);
            }
        }
        l.interrupt();
        assertTrue(p.updateAboard(boat,0,id,2,false,q,false));
        assertFalse(p.task.active());
        assertEquals(3,l.snacks());
        assertEquals(IDLE,q.life(1).action());
    }
}
