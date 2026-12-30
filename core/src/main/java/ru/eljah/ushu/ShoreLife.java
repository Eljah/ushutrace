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
        double x,y,height,screenX,painted=-1,startled=-1,splash=-1;
        RavenFlight flight;
        double duration,alert,age,opacity=1;
        private double destinationE,destinationN,destinationZ;
        private double eyeX,eyeY;
        private boolean visible;

        Animal(int species,int s,BankProfile bank,double dist,Site trunk){
            this.species=species;this.s=s;side=bank.side;seed=bank.seed;
            tree=trunk;
            e=tree==null?bank.east+dist*bank.de:tree.e;
            n=tree==null?bank.north+dist*bank.dn:tree.n;
            z=tree==null?bank.elevation(dist):tree.z;
            x=e;y=n;height=z;
        }
        void plan(Flow f,BankProfile bank,WaterFootprint water){
            reset();
            if(species==WOODPECKER)return;
            double variation=noise(seed+39);
            alert=min(15,.5*f.width(s)+1.25+variation+(species==RAVEN?4:species==SQUIRREL?1.45:0));
            if(species==RAVEN){
                flight=new RavenFlight(this,f);
                duration=flight.duration;
                return;
            }
            if(species==BEAVER){
                // Dive normal to this particular waterline. Keep the splash
                // on the near side even where neighbouring bends overlap.
                double into=min(1.46,.18*f.width(s));
                destinationE=bank.east-into*bank.de;
                destinationN=bank.north-into*bank.dn;
                duration=1.68;
                return;
            }
            // Six short bounds up the dry bank. Stop at the cover on this
            // side of a neck, never race across the adjacent arm of water.
            double metres=3.55+variation;
            for(double d=.10;d<metres+.10;d+=.10){
                if(water.covers(e+d*bank.de,n+d*bank.dn)){metres=max(0,d-.10);break;}
            }
            destinationE=e+metres*bank.de;
            destinationN=n+metres*bank.dn;
            destinationZ=z+metres*bank.slope;
            duration=1.58+.3*noise(seed+41);
        }
        void reset(){
            x=e;y=n;height=z;painted=startled=splash=-1;
            opacity=1;age=0;eyeX=Double.POSITIVE_INFINITY;
        }
        boolean flying(){return species==RAVEN&&startled>=0;}
        boolean diving(){return species==BEAVER&&startled>=0;}
        double slapE(){return e+.45*(destinationE-e);}
        double slapN(){return n+.45*(destinationN-n);}
        void advance(Flow f,Boat boat,double time){
            if(species==WOODPECKER){
                height=z+tree.metres*perch(time);
                return;
            }
            if(opacity==0)return;
            if(startled<0){
                double dx=e-boat.x,dy=n-boat.y;
                if(time<.3||dx*dx+dy*dy>alert*alert||!inSight(f,boat))return;
                startled=time;
                if(species==BEAVER)splash=time+.85;
            }
            age=time-startled;
            double phase=min(1,age/duration);
            opacity=1-BankProfile.smooth(.76,1,phase);
            if(species==RAVEN){
                flight.sample(this,age);
            }else{
                double t=species==BEAVER?min(1,age/1.08):phase;
                x=e+t*(destinationE-e);y=n+t*(destinationN-n);
                height=species==BEAVER?z*(1-BankProfile.smooth(.01,.18,age)):z+t*(destinationZ-z);
            }
        }
        int pose(double time){
            // Each bird or animal pauses between its short bouts of activity.
            double beat=time+noise(seed+22)*8;
            switch(species){
                case BEAVER:
                    if(diving())return age<.18?1:0;
                    beat%=6.4;
                    return beat<1.4?0:beat>4.4&&beat<5.7?2:1;
                case SQUIRREL:
                    if(startled>=0)return (age/duration*6)%1<.18?1:0;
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
        // Feet touch the profile between bounds. The shadow stays on the ground.
        double hop(double time){
            if(species!=SQUIRREL&&species!=RAVEN)return 0;
            if(startled>=0){
                if(species==RAVEN)return 0;
                double t=min(1,(age/duration*6)%1/.88);
                return 4*t*(1-t)*.115;
            }
            double t=(time+noise(seed+22)*8)%(species==SQUIRREL?4.8:5.8);
            if(t>.93)return 0;
            double part=min(1,t%.49/.37);
            return 4*part*(1-part)*(species==SQUIRREL?.035:.053);
        }
        double perch(double time){
            // Move up the same trunk in two short steps between tapping bouts.
            double beat=(time+noise(seed+22)*8)%6.6;
            return .19+.048*noise(seed+39)+.028*(BankProfile.smooth(1.3,1.5,beat)
                +BankProfile.smooth(1.8,2,beat)-2*BankProfile.smooth(4.8,5.4,beat));
        }
        boolean inSight(Flow f,Boat b){
            if(opacity==0)return false;
            if(flying())return true;
            if(abs(s-b.station)>TreeGap.REACH)return false;
            // The dog and renderer share a bank ray. Only resample after a
            // small real displacement, independent of turns and changes of zoom.
            double dx=b.x-eyeX,dy=b.y-eyeY;
            if(dx*dx+dy*dy<.0064)return visible;
            eyeX=b.x;eyeY=b.y;
            double bank=side<0?f.left(s)+.20:f.right(s)-.20;
            return visible=TreeGap.clearRay(f,b.x,b.y,b.station,bank,s);
        }
    }

    final Animal[] at=new Animal[601];
    private final Animal[] previous=new Animal[at.length];
    private int base;
    Animal at(int s){
        int i=s-base;
        return i<0||i>=at.length?null:at[i];
    }
    Animal focus;
    double body,head,wag;
    private double last=Double.NaN,clock=Double.NaN;

    void survey(Flow river,WaterFootprint water,BankProfile[][] bank,BankPlanting[][] planting,int from,TreeGap... gaps){
        survey(river,water,bank,planting,from,0,true,gaps);
    }

    void survey(Flow river,WaterFootprint water,BankProfile[][] bank,BankPlanting[][] planting,
                int from,int next,boolean fresh,TreeGap[] gaps){
        if(fresh)reset();
        else System.arraycopy(at,0,previous,0,at.length);
        int old=base;
        base=next;
        int end=base+at.length-1;
        int origin=(int)river.origin();
        for(int i=0;i<at.length;i++)at[i]=null;
        // Try both banks within a twelve metre window. Some dry reaches have no
        // water-level shelf, some sloughs have no tree suitable for a woodpecker.
        for(int slot=(origin+base)/18;slot*18-origin<=end+6;slot++){
            int centre=slot*18-origin;
            int species=slot&3;
            double best=-1;
            Animal choice=null;
            for(int s=max(base,centre-6);s<=min(end,centre+6);s++){
                for(int side=0;side<2;side++){
                    BankProfile b=bank[side][s-from];
                    BankPlanting patch=planting[side][s-from];
                    if(!habitat(bank[side],s-from,patch))continue;
                    double score=1-.071*abs(s-centre)+.28*noise(b.seed+61);
                    double dist=b.ledge+.10;
                    Site trunk=null;
                    if(species==WOODPECKER){
                        for(Site t:patch.sites){
                            if(t.kind<=ALDER&&t.kind!=SPRUCE&&t.dist>=0&&t.dist<3.8&&(trunk==null||t.dist<trunk.dist))trunk=t;
                        }
                        if(trunk==null)continue;
                        score+=(trunk.kind==BIRCH?.4:0)-.24*trunk.dist;
                    }else{
                        if(species==BEAVER){
                            dist=.25;
                            if(b.elevation(dist)>.25||b.toe>.09)continue;
                            score+=b.marsh-.4*b.bar;
                        }else if(species==SQUIRREL){
                            score+=.67*b.wood-.55*b.marsh+.11*min(3,s-centre);
                        }else{
                            score+=.62*b.steep+.29*b.light;
                        }
                        double e=b.east+dist*b.de,n=b.north+dist*b.dn;
                        if(water.covers(e,n))continue;
                        // A willow from the adjacent metre can cover the entire
                        // animal. Check the actual footprints of nearby plants.
                        score-=clutter(planting[side],s-from,e,n);
                    }
                    if(score>best){
                        best=score;
                        choice=new Animal(species,s,b,dist,trunk);
                    }
                }
            }
            if(choice!=null)at[choice.s-base]=choice;
        }
        // A low shelf beside snagged branches is a feeding site. Use the
        // actual obstacle positions, leaving the crossing and the cut open.
        for(TreeGap gap:gaps){
            int start=(int)round(gap.s);
            Animal visitor=null;
            double best=0;
            for(int s=max(base,start-5);s<=min(start-2,end);s++){
                for(int side=0;side<2;side++){
                    BankProfile b=bank[side][s-from];
                    if(!room(s,b.side)||!habitat(bank[side],s-from,planting[side][s-from])
                            ||b.toe>.09||b.elevation(.21)>.18)continue;
                    double e=b.east+.21*b.de,n=b.north+.21*b.dn;
                    if(water.covers(e,n))continue;
                    double score=.6+b.marsh-.5*b.steep-.08*abs(s-start+3)-.5*clutter(planting[side],s-from,e,n);
                    if(score>best){
                        visitor=new Animal(BEAVER,s,b,.21,null);
                        best=score;
                    }
                }
            }
            if(visitor!=null)at[visitor.s-base]=visitor;
        }
        for(int i=0;i<at.length;i++){
            Animal a=at[i];
            if(a==null)continue;
            int j=a.s-old;
            Animal keep=fresh||j<0||j>=at.length?null:previous[j];
            // Keep the animal object, its flight, audio onset, and the dog's
            // target when the same perch is still inside the new window.
            if(keep!=null&&keep.species==a.species&&keep.side==a.side&&keep.tree==a.tree)
                at[i]=keep;
            else a.plan(river,bank[a.side<0?0:1][a.s-from],water);
        }
    }

    // A squirrel runs along the whole bank normal. Exclude surveyed cliffs
    // through their tapered ends and both strips touching the launch point.
    // Ordinary sand bars and meadows remain eligible on either bank.
    private static boolean habitat(BankProfile[] bank,int i,BankPlanting patch){
        return patch.edge[0]&&bank[i].cliff==0&&(i==0||bank[i-1].cliff==0)&&bank[i+1].cliff==0;
    }

    private boolean room(int s,int side){
        s-=base;
        for(int i=max(0,s-19);i<=min(at.length-1,s+19);i++){
            if(at[i]!=null&&(at[i].species==BEAVER||abs(i-s)<(at[i].side==side?14:8)))return false;
        }
        return true;
    }
    private static double clutter(BankPlanting[] patches,int index,double e,double n){
        double cost=0;
        for(int j=max(0,index-2);j<=min(patches.length-1,index+1);j++){
            for(Site t:patches[j].sites){
                if(t.kind>WILLOW)continue;
                double x=t.e-e,y=t.n-n;
                cost+=max(0,1-(x*x+y*y)/.68)*(t.kind<=ALDER?.86:.28);
            }
        }
        return min(.95,cost);
    }
    void reset(){
        focus=null;last=clock=Double.NaN;body=head=wag=0;
        for(Animal a:at)if(a!=null)a.reset();
    }
    void advance(Flow f,Boat b,double time){
        if(time==clock)return;
        if(time<clock)reset();
        clock=time;
        int s=(int)b.station-base;
        for(int i=max(0,s-43);i<=min(at.length-1,s+43);i++){
            if(at[i]!=null)at[i].advance(f,b,time);
        }
    }
    private static double wrap(double a){return atan2(sin(a),cos(a));}

    private Animal nearest(Flow f,Boat b,double x,double y){
        int s=(int)b.station-base;
        double best=Double.MAX_VALUE;
        Animal next=null;
        for(int i=max(0,s-14);i<=min(at.length-1,s+23);i++){
            Animal a=at[i];
            if(a==null)continue;
            double dx=a.x-x,dy=a.y-y,d=dx*dx+dy*dy;
            if(d>26*26)continue;
            // Test the near waterline, not the inland paws or the trunk.
            if(!a.inSight(f,b))continue;
            // Notice an approaching animal before one that is already well
            // upstream. Hysteresis keeps the muzzle steady between two banks.
            double past=a.flying()?max(0,(b.x-a.x)*sin(b.yaw)+(b.y-a.y)*cos(b.yaw)-1):max(0,b.station-a.s-1);
            double score=(d+7*past*past)*(a==focus?.78:1);
            if(score<best){best=score;next=a;}
        }
        return next;
    }

    void update(Flow f,Boat boat,double time,boolean studio){
        if(time==last)return;
        if(!studio)advance(f,boat,time);
        double x=boat.worldX(DOG.x,DOG.y,DOG.z),y=boat.worldY(DOG.x,DOG.y,DOG.z);
        focus=studio?null:nearest(f,boat,x,y);
        double look=focus==null?1.36*sin(.98*time+.75)+.31*sin(2.42*time):
            wrap(atan2(focus.x-x,focus.y-y)-boat.yaw)+.044*sin(time*3);
        double dt=time-last;
        boolean cut=Double.isNaN(last)||dt<0||dt>1;
        last=time;
        // The paws turn more slowly than the muzzle. Respect neck travel when
        // a target passes astern or ownership changes to the opposite bank.
        double chest=wrap(look-(focus==null?.78:.52)*sin(look));
        if(cut){
            body=chest;head=look;wag=time*6;
        }else{
            body+=wrap(chest-body)*(1-exp(-3.4*dt));
            head+=wrap(look-head)*(1-exp(-9*dt));
            head=body+max(-1.24,min(1.24,wrap(head-body)));
            wag+=dt*(focus==null?5.5:11.0);
        }
    }
}
