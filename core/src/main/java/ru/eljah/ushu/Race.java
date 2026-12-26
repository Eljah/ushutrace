package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.sim.Flow;

/** A 600 m reach with passable log gaps and a finish independent of the last log. */
final class Race {
    final TreeGap[] gaps;
    final Expedition trip=new Expedition();
    final Flow river;
    final Boat boat;
    double station;
    Race(){this(new River());}
    Race(Flow flow){this(flow,null);}
    Race(Flow flow,String inventory){
        river=flow;boat=new Boat(flow);gaps=TreeGap.layout(flow,inventory);
    }
    double time,flash;
    int next,hits,rescues,treeContacts;
    private boolean touched;
    String message="";
    boolean done;

    void start(Crew crew) {
        trip.reset();
        crew.configure(boat);
        station=time=flash=0;
        next=hits=rescues=treeContacts=0;
        touched=false;
        done=false;
    }
    void startTrip(Crew crew){
        start(crew);
        trip.launch(crew,boat);
    }
    void resumeTrip(Crew crew){
        if(trip.camp)trip.launch(crew,boat);
    }
    double centre(int n){return (gaps[n].left+gaps[n].right)*.5;}
    double half(int n){return (gaps[n].right-gaps[n].left)*.5;}
    boolean lineOfSight(double x,double s){return TreeGap.clearRay(river,boat.x,boat.y,station,x,s);}
    boolean visible(int n){return n>=0&&n<gaps.length&&lineOfSight(centre(n),gaps[n].s);}

    // Follow open water until the next gap can actually be seen from the boat.
    double aim(double look){
        double c=river.center(station+look);
        if(next>=gaps.length)return c;
        double s=gaps[next].s,d=s-station;
        if(d>=24||!visible(next))return c;
        double t=Math.min(1,(24-d)/12)*Math.min(1,(d+4)/8);
        return c+(centre(next)-river.center(s))*t;
    }
    int penalty(){return treeContacts*10+boat.contacts*5+rescues*20;}
    void say(String s){ message=s; flash=1.6; }
    void rescue(){ trip.clearOrders(); boat.rescue(); station=boat.station; rescues++; say("Снялись с мели   +20 с"); }
    void step(double dt){
        if(!(dt>0)||Double.isInfinite(dt))return;
        int n=(int)Math.ceil(dt*30);
        for(int i=0;i<n&&!done&&!trip.camp;i++)advance(dt/n);
    }
    private void advance(double dt){
        if(trip.active)trip.beforeStep(this);
        int contacts=boat.contacts;
        boat.step(dt);
        station=boat.station;
        time+=dt;
        if(trip.active)trip.afterStep(this);
        flash=Math.max(0,flash-dt);
        if(contacts!=boat.contacts) say("Касание берега   +5 с");
        if(station < -14){ rescue(); return; }
        if(next<gaps.length){
            TreeGap g=gaps[next];
            if(!touched&&Math.abs(station-g.s)<7&&g.touches(boat)){
                touched=true;
                treeContacts++;
                boat.vx*=.38;boat.vy*=.38;
                say("Задели ствол   +10 с");
            }
            if(station>=g.s+3.6){
                if(!touched){
                    hits++;
                    say(g.overhead()?"Прошли под стволом!":"Прошли между деревьями!");
                }
                next++;
                touched=false;
            }
        }
        done=station>=River.LENGTH;
    }
    static boolean includes(int target,int seat){
        return target==seat||target==8||target==6+(seat&1);
    }
    void command(int target, boolean back){
        if(done)return;
        for(int i=0;i<6;i++)if(includes(target,i)){
            if(trip.active)trip.order(this,i,back,null,null,0,0);
            else boat.stroke(i,back);
        }
    }
    void gesture(int seat,double[] outward,double[] along,int count,double seconds){
        if(done)return;
        if(trip.active)trip.order(this,seat,false,outward,along,count,seconds);
        else boat.stroke(seat,outward,along,count,seconds);
    }
}
