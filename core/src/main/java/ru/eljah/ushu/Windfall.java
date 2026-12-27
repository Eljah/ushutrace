package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;

import static java.lang.Math.*;

/** Render the two physical snags separately from an optional suspended trunk. */
final class Windfall {
    private final FallenArt art;
    private Race race;
    private Flow river;
    private boolean[] highVisible;

    Windfall(RiverView v,MayBanks banks){
        art=new FallenArt(v,banks);
        use(v.race);
    }
    void use(Race next){
        race=next;river=next.river;
        highVisible=new boolean[race.gaps.length];
    }
    void dispose(){art.dispose();}

    private boolean visible(double offset,double station){
        return TreeGap.unobstructed(river,race.boat.x,race.boat.y,race.station,offset,station);
    }

    // A point of land can hide the root, leaving a broken tip in plain sight.
    // Follow the actual diagonal trunk back from that tip, in world metres.
    private double exposed(FallenTree t,double s){
        int steps=max(2,min(22,(int)ceil(t.length/.65)));
        for(int i=steps;i>0;i--){
            double u=(double)i/steps,x=t.x(u),y=t.y(u);
            double local=river.station(x,y,s);
            if(!visible(river.offset(x,y,local),local))return (i+1.)/steps;
        }
        return 0;
    }
    void low(double bottom,double top){
        if(race.flood!=null)for(Flood.Piece piece:race.flood.pieces){
            if(piece.last<bottom||piece.first>top)continue;
            art.draw(piece.tree,piece.first<=race.station+3.2?0:exposed(piece.tree,piece.s));
        }
        for(int i=race.gaps.length-1;i>=0;i--){
            TreeGap g=race.gaps[i];
            double s=g.s;
            highVisible[i]=false;
            if(s<bottom||s>top)continue;
            boolean near=s<=race.station+3.2;
            boolean open=near||visible(race.centre(i),s);
            // Keep the training course's reveal rule. In the campaign one
            // broken tip may already be visible before the passage opens.
            if(!open&&race.stage==0)continue;
            highVisible[i]=g.overhead()&&open;
            boolean clip=!near&&race.stage>0;
            art.draw(g.port,clip?exposed(g.port,s):0);
            art.draw(g.starboard,clip?exposed(g.starboard,s):0);
        }
    }

    void high(double bottom,double top){
        for(int i=highVisible.length-1;i>=0;i--)if(highVisible[i]){
            TreeGap g=race.gaps[i];
            double s=g.s;
            if(s<bottom||s>top)continue;
            art.suspended(g);
        }
    }
}
