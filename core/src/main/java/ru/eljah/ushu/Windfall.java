package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;

import static java.lang.Math.*;

/** Render the two physical snags separately from an optional suspended trunk. */
final class Windfall {
    private final RiverView view;
    private final Paint p;
    private final FallenArt art;
    private Race race;
    private Flow river;
    private boolean[] highVisible;
    private double labelX,labelY;
    private String label;

    Windfall(RiverView v,MayBanks banks){
        view=v;p=v.p;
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
        label=null;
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
            if(g.overhead()&&open){
                highVisible[i]=true;
                double x=river.east(g.left,s),y=river.north(g.left,s);
                double a=river.east(g.right,s),b=river.north(g.right,s);
                p.line(view.x(x,y,0),view.y(x,y,0),view.x(a,b,0),view.y(a,b,0),
                    .45*view.k(x,y,0),0x0c2424,.20);
            }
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
            double base=g.fromLeft?river.left(s)-.8:river.right(s)+.8;
            double tip=g.fromLeft?g.right+.4:g.left-.4;
            double far=g.fromLeft?river.right(s)+.35:river.left(s)-.35;
            double z=g.height+.19;
            double tx=river.east(tip,s),ty=river.north(tip,s);
            art.suspended(river.east(far,s),river.north(far,s),.42,tx,ty,z,g.starboard,true);
            art.suspended(river.east(base,s),river.north(base,s),z+.11,tx,ty,z,g.port,false);
            if(i==race.next&&s>race.station+2&&s-race.station<=TreeGap.REACH){
                double m=(g.left+g.right)*.5,x=river.east(m,s),y=river.north(m,s);
                labelX=view.x(x,y,z);
                labelY=view.y(x,y,z)+27;
                if(labelY<p.h-108&&(labelX<p.w-378||labelY<p.h-216))label="Просвет "+round(g.height*100)+" см";
            }
        }
    }

    void clearance(){
        if(label==null)return;
        p.box(labelX-72,labelY-15,144,30,12,Paint.INK,.87);
        p.mid(label,labelX,labelY,15,Paint.IVORY);
    }
}
