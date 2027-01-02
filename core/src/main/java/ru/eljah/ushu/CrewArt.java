package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.mix;

/** Day clothes stay in the saved wardrobe. Only this boat's temporary
 * layers follow its rain, swimming and wetness state. */
final class CrewArt {
    private static final int INK=0x252938;
    private static final String[] NUMBERS={"1","2","3","4","5","6","7","8"};
    /** Shared dry layers for the studio and the river. A preview never needs a simulated change. */
    enum Layer {
        DAY, RAIN, SWIM;
        static Layer read(String outfit){
            return "rain".equals(outfit)?RAIN:"swim".equals(outfit)?SWIM:DAY;
        }
        static Layer target(CrewLife life){
            return life.nextSwim()?SWIM:life.nextRain()?RAIN:DAY;
        }
        static Layer current(CrewLife life){
            return life==null?DAY:life.swimming()?SWIM:life.raincoat()?RAIN:DAY;
        }
    }
    static final class Clothing {
        private final Outfit outfit;
        private Outfit.Item coat,pants;
        private int state;
        Clothing(int seat){outfit=new Outfit(0,seat);}
        private static Outfit.Item damp(Outfit.Item item){
            return new Outfit.Item(item.name,item.style,mix(item.colour,0x133655,.51),
                mix(item.trim,0x16385f,.35),item.fit,item.torso,item.vest);
        }
        Outfit worn(Outfit base,RiverKit gear,Layer layer,boolean wet){
            if(layer==Layer.DAY&&!wet)return base;
            int next=(wet?1:0)+layer.ordinal()*2;
            Outfit.Item top=layer==Layer.SWIM?gear.swim:layer==Layer.RAIN?gear.rain:base.jacket;
            if(state!=next||top!=coat||base.pants!=pants){
                state=next;coat=top;pants=base.pants;
                outfit.jacket=wet?damp(top):top;
                outfit.pants=layer==Layer.SWIM?outfit.jacket:wet?damp(pants):pants;
            }
            outfit.boots=layer==Layer.SWIM?Outfit.BAREFOOT:base.boots;
            return outfit;
        }
    }

    private final Raft raft;
    private final RiverView view;
    private final Paint p;
    CrewArt(Raft raft,RiverView view){this.raft=raft;this.view=view;p=view.p;}

    void swimLeg(LegPose leg,int sign,RiverKit gear,Outfit.Item suit,boolean distant){
        RowPose.Point h=leg.hip,k=leg.knee,a=leg.ankle;
        if(gear.kind==Crew.Swimwear.BOARD_SHORTS){
            double t=gear.hem;
            double x=h.x+t*(k.x-h.x),y=h.y+t*(k.y-h.y),z=h.z+t*(k.z-h.z);
            raft.bar(h.x,h.y,h.z,x,y,z,.172,suit.colour,.066);
            if(!distant){
                // A narrow side stripe. A full-width round cap hides the
                // short hem when the knee points towards the viewer.
                double dx=sign*.046*cos(leg.turn),dy=-sign*.046*sin(leg.turn);
                raft.bar(h.x+dx,h.y+dy,h.z,x+dx,y+dy,z,.021,suit.trim,.075);
            }
            raft.bar(x,y,z,k.x,k.y,k.z,.119,Complexion.SKIN);
        }else raft.bar(h.x,h.y,h.z,k.x,k.y,k.z,.136,Complexion.SKIN);
        raft.bar(k.x,k.y,k.z,a.x,a.y,a.z,.10,Complexion.SKIN);
        raft.feet.draw(leg,sign,distant?0:1);
    }

    // A swimmer splashes alongside, catches the perimeter line and pulls
    // back across the tube in the last second. The seat remains empty.
    void swimmer(int i,int id,CrewLife life,boolean distant,boolean dragged){
        double time=life.remaining()/60.,s=(i&1)==0?-1:1;
        double back=1-BankProfile.smooth(.03,1.23,time),away=BankProfile.smooth(0,.45,8-time)*(1-back);
        double phase=view.now*6+i,rock=.023*sin(phase);
        double a=s*(.89+away*(.98+.08*cos(phase*.41))),f=Boat.seatY(i)-away*.32;
        double z=.10+rock+1.06*(1-away);
        // Continue from the tipped-back pose instead of reappearing upright
        // at the seat for the first few frames of a fall under the willows.
        if(dragged){
            double slip=1-BankProfile.smooth(0,.45,8-time);
            a+=s*.42*slip;f-=.65*slip;z-=.28*slip;
        }
        double x=raft.x(a,f,z),y=raft.y(a,f,z),k=raft.scale(a,f,z);
        if(raft.boat()==view.b){
            raft.headX[i]=x;
            raft.headY[i]=y+.107*k;
        }
        RiverKit gear=Crew.TEAM[id].gear;
        Outfit.Item shell=life.raincoat()?gear.rain:null;
        if(!distant){
            double u=raft.x(s*1.21,Boat.seatY(i),.28),v=raft.y(s*1.21,Boat.seatY(i),.28);
            p.line(x,y,u,v,.024*k,0xffcd69,.96);
            for(int d=-1;d<=1;d+=2){
                double handX=x+d*.34*k,handY=y+.09*k*sin(phase+d*1.4);
                p.line(x,y,handX,handY,.085*k,shell==null?Complexion.SKIN:shell.colour,1);
                p.oval(handX,handY,.10*k,.039*k,0xcff7ed,.61);
            }
            for(int j=0;j<3;j++){
                double t=(view.now*1.3+j/3.)%1;
                p.oval(x,y-.09*k,.47*k*t,.17*k*t,0xc5f1e6,.25*(1-t)*away);
            }
        }
        p.oval(x,y,.233*k,.127*k,INK,1);
        if(life.swimming()){
            p.oval(x,y,.21*k,.116*k,Complexion.SKIN,1);
            if(gear.kind==Crew.Swimwear.BIKINI)
                p.line(x-.134*k,y-.048*k,x+.134*k,y-.048*k,.075*k,gear.swim.colour,1);
        }else{
            p.oval(x,y,.21*k,.116*k,shell==null?0xef7831:shell.colour,1);
            p.line(x-.16*k,y,x+.16*k,y,.031*k,shell==null?0xffd68c:shell.trim,1);
        }
        p.oval(x,y+.107*k,.132*k,.134*k,0x553937,1);
        p.oval(x,y+.107*k,.114*k,.119*k,Complexion.SKIN,1);
        p.oval(x,y+.153*k,.128*k,.089*k,Crew.TEAM[id].hat,1);
        if(!distant){
            p.oval(x-.041*k,y+.173*k,.043*k,.021*k,0xffefb5,.65);
            p.oval(x,y-.086*k,.24*k,.029*k,0xc9f7ef,.83*away);
        }
    }

    void number(Race r){
        double k=raft.scale(0,-2.18,.44);
        if(k<12)return;
        double x=raft.x(0,-2.18,.44),y=raft.y(0,-2.18,.44);
        double radius=min(16,max(5.5,.151*k));
        p.oval(x,y,radius*1.18,radius*1.18,INK,.97);
        p.oval(x,y,radius,radius,r.fleet.viewer==r.slot?0xffbf4a:0xffefcf,1);
        p.mid(NUMBERS[r.slot],x,y+.02*radius,1.66*radius,0x163640);
    }
}
