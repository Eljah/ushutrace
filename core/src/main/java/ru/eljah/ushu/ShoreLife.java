package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static ru.eljah.ushu.sim.LoadPlan.DOG;
import static ru.eljah.ushu.BankPlanting.*;
import static ru.eljah.ushu.RiverView.noise;
import static java.lang.Math.*;

/** Persistent wildlife on the same land mask as the May trees, independent of camera and zoom. */
final class ShoreLife {
    static final int SQUIRREL=0, BEAVER=1, RAVEN=2, WOODPECKER=3;
    static final class Animal {
        final int species,s,side,seed;
        final double e,n,z;
        final Site tree;

        Animal(int species,int s,BankProfile bank,double dist,Site trunk){
            this.species=species;this.s=s;side=bank.side;seed=bank.seed;
            tree=trunk;
            e=tree==null?bank.east+dist*bank.de:tree.e;
            n=tree==null?bank.north+dist*bank.dn:tree.n;
            z=tree==null?bank.elevation(dist):tree.z;
        }
        int pose(double time){
            // Each bird or animal pauses between its short bouts of activity.
            double beat=time+noise(seed+22)*8;
            switch(species){
                case BEAVER:
                    beat%=6.4;
                    return beat<1.4?0:beat>4.4&&beat<5.7?2:1;
                case SQUIRREL:
                    beat%=4.8;
                    return beat>3.6?2:beat<2.2&&beat%.54<.39?1:0;
                case RAVEN:
                    beat%=5.8;
                    return beat<.44?1:beat>3.2&&beat<4.1&&beat%.4<.22?2:0;
                default:
                    beat%=3.3;
                    return beat>1.1?0:beat%.26<.09?2:beat%.26<.18?1:0;
            }
        }
    }

    final Animal[] at=new Animal[601];
    Animal focus;
    double body,head,wag;
    private double last=Double.NaN;

    void survey(Flow river,WaterFootprint water,BankProfile[][] bank,BankPlanting[][] planting,int from){
        reset();
        int origin=(int)river.origin();
        for(int i=0;i<at.length;i++)at[i]=null;
        // Try both banks within a twelve metre window. Some dry reaches have no
        // water-level shelf, some sloughs have no tree suitable for a woodpecker.
        for(int slot=origin/18;slot*18-origin<at.length+6;slot++){
            int centre=slot*18-origin;
            int species=slot&3;
            double best=-1;
            Animal choice=null;
            for(int s=max(0,centre-6);s<=min(at.length-1,centre+6);s++){
                for(int side=0;side<2;side++){
                    BankProfile b=bank[side][s-from];
                    BankPlanting patch=planting[side][s-from];
                    if(!patch.edge[0])continue;
                    double score=1-.071*abs(s-centre)+.28*noise(b.seed+61);
                    double dist=b.ledge+.10;
                    Site trunk=null;
                    if(species==WOODPECKER){
                        for(Site t:patch.sites){
                            if(t.kind<=ALDER&&t.kind!=SPRUCE&&t.dist<3.8&&(trunk==null||t.dist<trunk.dist))trunk=t;
                        }
                        if(trunk==null)continue;
                        score+=(trunk.kind==BIRCH?.4:0)-.24*trunk.dist;
                    }else{
                        if(species==BEAVER){
                            dist=.25;
                            if(b.elevation(dist)>.25||b.toe>.09)continue;
                            score+=b.marsh-.4*b.bar;
                        }else if(species==SQUIRREL){
                            score+=.67*b.wood-.55*b.marsh;
                        }else{
                            score+=.62*b.steep+.29*b.light;
                        }
                        // Prefer an opening in the willow fringe.
                        for(Site t:patch.sites)if(t.dist<dist+.35&&t.kind<=WILLOW)score-=.26;
                        if(water.covers(b.east+dist*b.de,b.north+dist*b.dn))continue;
                    }
                    if(score>best){
                        best=score;
                        choice=new Animal(species,s,b,dist,trunk);
                    }
                }
            }
            if(choice!=null)at[choice.s]=choice;
        }
    }

    void reset(){focus=null;last=Double.NaN;body=head=wag=0;}
    private static double wrap(double a){return atan2(sin(a),cos(a));}

    private Animal nearest(Flow f,Boat b,double x,double y){
        int s=(int)b.station;
        double best=Double.MAX_VALUE;
        Animal next=null;
        for(int i=max(0,s-14);i<=min(at.length-1,s+23);i++){
            Animal a=at[i];
            if(a==null)continue;
            double dx=a.e-x,dy=a.n-y,d=dx*dx+dy*dy;
            if(d>26*26)continue;
            // Test the near waterline, not the inland paws or the trunk.
            double bank=a.side<0?f.left(i)+.20:f.right(i)-.20;
            if(!TreeGap.clearRay(f,b.x,b.y,b.station,bank,i))continue;
            // Notice an approaching animal before one that is already well
            // upstream. Hysteresis keeps the muzzle steady between two banks.
            double past=max(0,b.station-i-2.5);
            double score=(d+4*past*past)*(a==focus?.78:1);
            if(score<best){best=score;next=a;}
        }
        return next;
    }

    void update(Flow f,Boat boat,double time,boolean studio){
        if(time==last)return;
        double x=boat.worldX(DOG.x,DOG.y,DOG.z),y=boat.worldY(DOG.x,DOG.y,DOG.z);
        focus=studio?null:nearest(f,boat,x,y);
        double look=focus==null?1.36*sin(.98*time+.75)+.31*sin(2.42*time):
            wrap(atan2(focus.e-x,focus.n-y)-boat.yaw)+.044*sin(time*3);
        double dt=time-last;
        boolean cut=Double.isNaN(last)||dt<0||dt>1;
        last=time;
        // The paws turn more slowly than the muzzle. Respect neck travel when
        // a target passes astern or ownership changes to the opposite bank.
        double chest=wrap(look-.78*sin(look));
        if(cut){
            body=chest;head=look;wag=time*6;
        }else{
            body+=wrap(chest-body)*(1-exp(-3.4*dt));
            head+=wrap(look-head)*(1-exp(-9*dt));
            head=body+max(-1.24,min(1.24,wrap(head-body)));
            wag+=dt*(focus==null?5.5:10.1);
        }
    }
}
