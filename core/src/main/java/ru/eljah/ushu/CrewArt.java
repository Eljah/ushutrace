package ru.eljah.ushu;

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
    private final Paint p;
    CrewArt(Raft raft,RiverView view){this.raft=raft;p=view.p;}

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
