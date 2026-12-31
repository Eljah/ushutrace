package ru.eljah.ushu;

import static java.lang.Math.*;

/** Draw the actual portions of each trunk visible past the river banks. */
final class Windfall {
    private final FallenArt art;
    private final BrushArt brush;
    private final MayBanks banks;
    private final SceneWindow window;
    private final Sight sight=new Sight();
    private Race race;

    Windfall(RiverView v,MayBanks banks){
        this.banks=banks;
        window=v.window;
        art=new FallenArt(v,banks);
        brush=new BrushArt(v,banks);
        use(v.race);
    }
    void use(Race next){race=next;}
    void dispose(){art.dispose();}

    // Visible intervals along one trunk. Each intervening metre of shore
    // casts a wedge delimited by its two rays from the raft. Intersecting
    // the trunk with the wedge avoids popping a whole gap into view when
    // just one tip clears the headland. No sampling in screen pixels.
    static final class Sight {
        private static final int CAPACITY=1+2*(SceneWindow.END-SceneWindow.START);
        final double[] start=new double[CAPACITY],end=new double[CAPACITY];
        int count;
        private double x,y,u,v,lo,hi;
        void reset(double x,double y,double u,double v){
            this.x=x;this.y=y;this.u=u;this.v=v;
            count=1;start[0]=0;end[0]=1;
        }
        // Values of a linear half-plane test at the two ends of the log.
        private boolean clip(double a,double b){
            if(a<0&&b<0)return false;
            if(a<0)lo=max(lo,a/(a-b));
            if(b<0)hi=min(hi,a/(a-b));
            return lo<hi;
        }
        void shade(double ax,double ay,double bx,double by){
            double cross=ax*by-ay*bx;
            if(abs(cross)<1e-9)return;
            double sign=cross>0?1:-1;
            double a=(ax*y-ay*x)*sign,b=(ax*v-ay*u)*sign;
            double c=(x*by-y*bx)*sign,d=(u*by-v*bx)*sign;
            lo=0;hi=1;
            if(!clip(a,b)||!clip(c,d)||!clip(a+c-abs(cross),b+d-abs(cross)))return;
            for(int i=count-1;i>=0;i--){
                if(hi<=start[i]||lo>=end[i])continue;
                if(lo>start[i]){
                    if(hi<end[i]){start[count]=hi;end[count++]=end[i];}
                    end[i]=lo;
                }else if(hi<end[i])start[i]=hi;
                else{count--;start[i]=start[count];end[i]=end[count];}
            }
        }
    }

    private void expose(double x,double y,double u,double v,double first,double last){
        double east=race.boat.x,north=race.boat.y;
        sight.reset(x-east,y-north,u-east,v-north);
        // A cape can be beside the boat on a different arm. Clipping the
        // range at the boat's integer station would reveal entire chunks
        // of the trunk at once. Leave only the trunk's own landing exposed.
        for(int s=window.first;s<window.last&&sight.count>0;s++)for(int side=0;side<2;side++){
            if(!window.bank(side,s)||(s+1>first-1&&s<last+1))continue;
            if(banks.buried(side,s)||banks.buried(side,s+1))continue;
            BankProfile a=banks.profile(side,s),b=banks.profile(side,s+1);
            sight.shade(a.east-east,a.north-north,b.east-east,b.north-north);
        }
    }

    private void draw(FallenTree tree,double first,double last){
        if(last<window.first||first>window.last)return;
        expose(tree.rootX,tree.rootY,tree.tipX,tree.tipY,first,last);
        for(int j=0;j<sight.count;j++)art.draw(tree,sight.start[j],sight.end[j]);
    }
    void low(){
        if(race.islandWood!=null)for(int i=race.islandWood.trees.size()-1;i>=0;i--){
            FallenTree t=race.islandWood.trees.get(i);
            draw(t,t.rootStation-1,t.rootStation+6);
        }
        if(race.flood!=null)for(Flood.Piece piece:race.flood.pieces)
            draw(piece.tree,piece.first,piece.last);
        for(int i=race.gaps.length-1;i>=0;i--){
            TreeGap g=race.gaps[i];
            draw(g.port,min(g.s,g.port.rootStation),max(g.s,g.port.rootStation));
            draw(g.starboard,min(g.s,g.starboard.rootStation),max(g.s,g.starboard.rootStation));
        }
    }

    private void hanging(){
        if(race.fleet==null||!race.fleet.withEffort)return;
        double origin=race.river.origin();
        Brush.Zone zone=brush.zone;
        for(int i=Brush.next(origin+window.first);i<Brush.AT.length;i++){
            double station=abs(Brush.AT[i])-origin;
            if(station>window.last||station>race.length())break;
            zone.set(race.river,i);
            brush.contacts(race.fleet,i);
            expose(zone.e+zone.cs*zone.left,zone.n-zone.sn*zone.left,
                    zone.e+zone.cs*zone.right,zone.n-zone.sn*zone.right,zone.s,zone.s);
            for(int j=0;j<sight.count;j++){
                double low=zone.left+(zone.right-zone.left)*sight.start[j];
                double high=zone.left+(zone.right-zone.left)*sight.end[j];
                brush.willow(-1,low,high);
                brush.willow(1,low,high);
            }
        }
    }
    void high(){
        hanging();
        for(int i=race.gaps.length-1;i>=0;i--){
            TreeGap g=race.gaps[i];
            if(!g.overhead()||g.s<window.first||g.s>window.last)continue;
            double a=g.fromLeft?g.portEnd:g.starboardEnd,b=g.fromLeft?g.starboardEnd:g.portEnd;
            expose(g.axisX(a),g.axisY(a),g.axisX(b),g.axisY(b),g.s,g.s);
            for(int j=0;j<sight.count;j++)art.suspended(g,sight.start[j],sight.end[j]);
        }
    }
}
