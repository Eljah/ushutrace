package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.mix;

/** Day clothes stay in the saved wardrobe. Only this boat's temporary
 * layers follow its rain, swimming and wetness state. */
final class CrewArt {
    private static final int INK=0x252938;
    private static final String[] NUMBERS={"1","2","3","4","5","6","7","8"};
    private static final Outfit.Item SHELL=new Outfit.Item("Дождевик",Outfit.SPORT,
            0xe9a32c,0xfff19e,1.12,6,0xe9562b);
    private static final Outfit.Item SWIM=new Outfit.Item("Купальный костюм",Outfit.SPORT,
            0x0eabae,0x91e7e2,.94,0,0xff772b);
    static final class Clothing {
        private final Outfit outfit;
        private Outfit.Item coat,pants;
        private int state;
        Clothing(int seat){outfit=new Outfit(0,seat);}
        private static Outfit.Item damp(Outfit.Item item){
            return new Outfit.Item(item.name,item.style,mix(item.colour,0x133655,.51),
                mix(item.trim,0x16385f,.35),item.fit,item.torso,item.vest);
        }
        Outfit worn(Outfit base,CrewLife life){
            if(life==null||!life.swimming()&&!life.raincoat()&&!life.wet())return base;
            int next=(life.wet()?1:0)+(life.raincoat()?2:0)+(life.swimming()?4:0);
            if(state!=next||base.jacket!=coat||base.pants!=pants){
                state=next;coat=base.jacket;pants=base.pants;
                Outfit.Item top=life.swimming()?SWIM:life.raincoat()?SHELL:coat;
                outfit.jacket=life.wet()?damp(top):top;
                outfit.pants=life.wet()?damp(pants):pants;
            }
            outfit.boots=base.boots;
            return outfit;
        }
    }

    private final Raft raft;
    private final RiverView view;
    private final Paint p;
    CrewArt(Raft raft,RiverView view){this.raft=raft;this.view=view;p=view.p;}

    void prop(RowPose pose,int action){
        RowPose.Point hand=pose.out.hand,other=pose.in.hand;
        double x=hand.x,y=hand.y,z=hand.z,s=pose.side;
        if(action==CrewLife.EAT){
            raft.bead(other.x,other.y,other.z+.055,.114,.070,INK);
            raft.bead(other.x,other.y,other.z+.06,.098,.058,0xf0cb82);
            raft.bead(other.x,other.y,other.z+.09,.093,.026,0x904726);
            raft.bead(x,y,z+.064,.082,.057,0xb0712c);
            raft.bead(x,y,z+.078,.071,.046,0xffdc7e);
        }else if(action==CrewLife.DRINK){
            double tilt=min(1,max(0,(z-.96)/.25));
            double tx=x+s*.045*(1-tilt),ty=y-.036-.068*tilt;
            raft.bar(x+.045*s,y+.073,z-.13,tx,ty,z+.10,.128,INK,.08);
            raft.bar(x+.045*s,y+.073,z-.13,tx,ty,z+.10,.11,0x2dbfee,.10);
            raft.bar(x+.038*s,y+.041,z-.05,x+.04*s,y,z+.015,.119,0xbaf3f3,.11);
            raft.bead(tx,ty,z+.10,.046,.032,0xf3fdff);
        }else if(action==CrewLife.CHANGE||action==CrewLife.PACK){
            int fabric=action==CrewLife.CHANGE?0xfec456:0x357570;
            double u=other.x,v=other.y,w=other.z;
            raft.bar(x,y,z,u,v,w,.17,INK);
            raft.bar(x,y,z,u,v,w,.143,fabric,.035);
            raft.bar(x,y,z+.027,u,v,w+.027,.028,0xfff3c2,.1);
        }
    }

    void swimLeg(LegPose leg,int colour,int skin){
        RowPose.Point h=leg.hip,k=leg.knee,a=leg.ankle;
        double x=h.x*.43+k.x*.57,y=h.y*.43+k.y*.57,z=h.z*.43+k.z*.57;
        raft.bar(h.x,h.y,h.z,x,y,z,.172,colour);
        raft.bar(x,y,z,k.x,k.y,k.z,.131,skin);
        raft.bar(k.x,k.y,k.z,a.x,a.y,a.z,.112,skin);
        raft.bar(a.x,a.y,a.z,a.x,a.y+.15,a.z,.095,INK);
    }

    // A swimmer splashes alongside, catches the perimeter line and pulls
    // back across the tube in the last second. The seat remains empty.
    void swimmer(int i,int id,CrewLife life,boolean distant){
        double time=life.remaining()/60.,s=(i&1)==0?-1:1;
        double back=1-BankProfile.smooth(.03,1.23,time),away=BankProfile.smooth(0,.45,8-time)*(1-back);
        double phase=view.now*6+i,rock=.023*sin(phase);
        double a=s*(.89+away*(.98+.08*cos(phase*.41))),f=Boat.seatY(i)-away*.32;
        double z=.10+rock+1.06*(1-away);
        double x=raft.x(a,f,z),y=raft.y(a,f,z),k=raft.scale(a,f,z);
        if(raft.boat()==view.b){
            raft.headX[i]=x;
            raft.headY[i]=y+.107*k;
        }
        if(!distant){
            double u=raft.x(s*1.21,Boat.seatY(i),.28),v=raft.y(s*1.21,Boat.seatY(i),.28);
            p.line(x,y,u,v,.024*k,0xffcd69,.96);
            for(int d=-1;d<=1;d+=2){
                double handX=x+d*.34*k,handY=y+.09*k*sin(phase+d*1.4);
                p.line(x,y,handX,handY,.085*k,0xe6965a,1);
                p.oval(handX,handY,.10*k,.039*k,0xcff7ed,.61);
            }
            for(int j=0;j<3;j++){
                double t=(view.now*1.3+j/3.)%1;
                p.oval(x,y-.09*k,.47*k*t,.17*k*t,0xc5f1e6,.25*(1-t)*away);
            }
        }
        p.oval(x,y,.233*k,.127*k,INK,1);
        p.oval(x,y,.21*k,.116*k,0xef7831,1);
        p.line(x-.16*k,y,x+.16*k,y,.031*k,0xffd68c,1);
        p.oval(x,y+.107*k,.132*k,.134*k,0x553937,1);
        p.oval(x,y+.107*k,.114*k,.119*k,0xf7ae74,1);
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
