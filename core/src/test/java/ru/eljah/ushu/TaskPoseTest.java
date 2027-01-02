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
            int ticks=durationTicks(id,kind,false);
            for(int i=0;i<6;i++)for(int step=0;step<=ticks;step++){
                pose.task.play(pose,boat,i,id,kind,step/(double)ticks,DAY,RAIN,false,0);
                double t=pose.task.phase;
                arm(pose.in);arm(pose.out);
                if(kind==CHANGE?t<.18||t>.865:t<.19||t>.86)assertEquals(0,pose.task.visible,0);
                if(t>.19&&t<.21&&kind!=CHANGE){
                    assertTrue(distance(pose.out.hand,pose.task.pocket)<.10);
                    assertEquals(1,pose.task.flap,0);
                }
                if(t>.115&&t<.915){
                    assertEquals(0,distance(pose.blade,prev.blade),1e-9);
                    assertTrue(pose.blade.z>.70);
                }
                if(step>0){
                    double handLimit=kind==CHANGE?.04:.14,elbowLimit=kind==CHANGE?.04:.15;
                    assertTrue(distance(pose.out.hand,prev.out.hand)<handLimit);
                    assertTrue(distance(pose.in.hand,prev.in.hand)<handLimit);
                    assertTrue(distance(pose.out.elbow,prev.out.elbow)<elbowLimit);
                    assertTrue(distance(pose.in.elbow,prev.in.elbow)<elbowLimit);
                }
                if(step==ticks||step==0){
                    assertEquals(RowPose.TOP,distance(pose.blade,pose.in.hand),.005);
                    assertEquals(RowPose.LOWER,distance(pose.blade,pose.out.hand),.005);
                }
                RowPose tmp=prev;prev=pose;pose=tmp;
            }
        }
    }

    @Test public void extraChangeTimeBelongsToSearchingAndRepacking(){
        for(int seconds:new int[]{26,32,72}){
            int action=seconds==32?EAT:CHANGE;
            boolean full=seconds==72;
            double fetch=action==EAT?5:full?31:10;
            double stow=action==EAT?4:fetch;
            assertEquals(TaskPose.FETCHED,TaskPose.motionPhase(action,fetch/seconds,full),1e-12);
            assertEquals(TaskPose.STOW,TaskPose.motionPhase(action,1-stow/seconds,full),1e-12);
            double last=0;
            for(int tick=1;tick<=seconds*60;tick++){
                double next=TaskPose.motionPhase(action,tick/(seconds*60.),full);
                assertTrue(next>last);
                last=next;
            }
            assertEquals(1,last,0);
        }
        assertEquals(.65,TaskPose.motionPhase(DRINK,.65,false),0);
    }

    @Test public void rummagingReachesIntoTheRealPackThenBringsTheHandsTogether(){
        RowPose r=new RowPose();
        for(int seat=0;seat<6;seat++)for(boolean full:new boolean[]{false,true}){
            Layer next=full?SWIM:RAIN;
            int duration=full?72:26;
            for(int visit=0;visit<=1;visit++){
                int grabs=0,checks=0;
                boolean near=false,high=false;
                for(int frame=3*60;frame<(full?29:8)*60;frame++){
                    double p=frame/(60.*duration);
                    r.task.play(r,boat,seat,seat,CHANGE,visit==0?p:1-p,DAY,next,false,0);
                    assertTrue(r.task.flap>.8);
                    boolean inside=distance(r.out.hand,r.task.pocket)<.1;
                    boolean raised=r.out.hand.z>r.task.pocket.z+.18&&distance(r.in.hand,r.out.hand)<.29;
                    if(!near&&inside)grabs++;
                    if(!high&&raised)checks++;
                    near=inside;high=raised;
                }
                assertTrue(grabs>=(full?5:1));
                assertTrue(checks>=(full?4:1));
            }
        }
    }

    @Test public void fourMouthfulsSeparatedByChewingAndAnUncappedBottleAtTheLips(){
        RowPose p=new RowPose();
        for(int i=0;i<6;i++){
            int bites=0,last=-1000,ticks=durationTicks(i,EAT,false);
            double portion=1;
            for(int j=0;j<=ticks;j++){
                boolean up=p.task.bite==1;
                p.task.play(p,boat,i,i,EAT,j/(double)ticks,SWIM,SWIM,false,0);
                if(!up&&p.task.bite==1){
                    assertTrue(distance(p.out.hand,p.task.mouth)<.11);
                    assertTrue(j-last>3*60);
                    last=j;
                    bites++;
                }
                if(bites>0){
                    assertTrue(p.task.food<=portion);
                    portion=p.task.food;
                    if(j==last+2*60){
                        assertEquals(0,p.task.bite,0);
                        assertTrue(distance(p.out.hand,p.task.mouth)>.26);
                        assertEquals(1-bites*.25,portion,1e-8);
                    }
                }
            }
            assertEquals(4,bites);
            assertEquals(0,portion,0);
            p.task.play(p,boat,i,i,DRINK,.55,RAIN,RAIN,false,0);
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
        boolean full=from==SWIM||target==SWIM||l.wet();
        int ticks=durationTicks(id,CHANGE,full);
        assertEquals(ticks,l.remaining());
        for(int i=0;i<ticks;i++){
            double t=i/(double)ticks;
            assertEquals(t,l.progress(),1e-12);
            assertSame(from,current(l));
            assertFalse(p.updateAboard(boat,0,id,i/60.,i%2==0,q,false));
            assertTrue(p.resting);
            TaskPose a=p.task;
            assertSame(target,a.to);
            assertSame(from,a.from);
            t=TaskPose.motionPhase(CHANGE,t,full);
            assertEquals(t,a.phase,0);
            assertEquals(t>=.55,a.dressed());
            double changeBottom=target==SWIM?.40:.68;
            assertEquals(t>=changeBottom,a.trousers());
            if(target==SWIM&&a.dressed())assertTrue(a.trousers());
            if(from==SWIM&&a.trousers())assertTrue(a.dressed());
            if(a.lift>.99){
                assertTrue(p.out.hand.z>p.head.z);
                assertEquals(p.out.hand.z,p.in.hand.z,.001);
                assertEquals(p.out.hand.y,p.in.hand.y,.001);
            }
            if((a.from==SWIM||a.to==SWIM)&&abs(t-changeBottom)<.01)assertTrue(a.feet()>.90);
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
        q.life(0).hit(360,0,false);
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
            for(int i=0;i<durationTicks(id,action,false)/2;i++)l.tick(e,Weather.CLOUD,false,0,true,false);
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
