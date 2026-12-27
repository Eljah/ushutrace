package ru.eljah.ushu;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** Replay of the offline wood transport calculation on the atlas reach. */
final class Flood {
    static final double CUT_WIDTH=1.10*Boat.BEAM;
    static final String RECORD="flood-"+GeoRiver.EPOCH+"-"+PointBar.ORIGIN;
    static final int HIGH=PointBar.HIGH_DAYS, DAYS=PointBar.END_DAY;
    final Day[] days=new Day[DAYS];
    final int saws,cleared;
    final Piece[] pieces;
    final Closure[] closures;
    private final TreeGap[] anchors;

    // A young, transverse fall can bridge a passage when the toe gives way.
    // A jam holds the tip near the surface. Preserve the same bank pivot
    // and seed while retreating only the edge that blocks the opening.
    static final class Closure {
        final int day,index;
        final FallenTree full,cut;
        Closure(Flow f,TreeGap g,int index,FallenTree t,int day,double extra){
            this.day=day;this.index=index;
            double d=t.left?g.left:g.right;
            full=new FallenTree(f,g.s,d,t.left,true,false,extra);
            cut=new FallenTree(f,g.s,d,t.left,true,true,g.right-g.left-CUT_WIDTH);
        }
    }
    static Closure[] closures(Flow f,TreeGap[] gaps){
        Closure[] list=new Closure[gaps.length];
        int n=0;
        for(int i=0;i<gaps.length;i++){
            TreeGap g=gaps[i];
            if(g.overhead())continue;
            for(FallenTree t:new FallenTree[]{g.port,g.starboard}){
                if(t.end!=0||t.angle!=0||t.old)continue;
                double s=g.s,side=t.left?-1:1;
                double toe=t.left?f.left(s)+1.6:f.right(s)-1.6;
                double outer=-side*sin(f.direction(s+15)-f.direction(s-15));
                double speed=f.speed(toe,s);
                double exposure=speed*speed*(.75+.52*outer);
                if(exposure<1||outer<=0)continue;
                double span=g.right-g.left;
                double extra=min(span-.3,2*t.radius*(30+12*t.noise(301))-t.length);
                if(span-extra>=CUT_WIDTH)continue;
                list[n++]=new Closure(f,g,i,t,(int)ceil(HIGH/exposure),extra);
                break;
            }
        }
        Closure[] out=new Closure[n];
        System.arraycopy(list,0,out,0,n);
        return out;
    }
    static void fell(TreeGap[] gaps,Flow f,Closure c,boolean clear){
        TreeGap g=gaps[c.index];
        FallenTree t=clear?c.cut:c.full;
        // The painter and hull contacts both include the round end cap.
        double edge=f.offset(t.tipX,t.tipY,g.s)+(t.left?1:-1)*t.rad(1);
        gaps[c.index]=new TreeGap(f,g.s,t.left?edge:g.left,t.left?g.right:edge,g.height,g.wood,g.fromLeft,
            t.left?t:g.port,t.left?g.starboard:t);
    }

    static final class Day {
        final int rise,dry,away,grounded,longest,arrivals;
        // World EN centroids (cm) and support: 1 bed, 2 wood.
        final int[] wood,track;
        Day(JsonValue row){
            rise=row.getInt("rise");dry=row.getInt("dry");away=row.getInt("away");
            longest=row.getInt("longest");arrivals=row.getInt("arrivals");
            wood=row.get("wood").asIntArray();
            track=row.get("track").asIntArray();
            int n=0;
            for(int i=2;i<wood.length;i+=3)if(wood[i]==1)n++;
            grounded=n;
        }
    }

    static final class Piece {
        final FallenTree tree;
        final double s,first,last;
        final boolean saw;
        Piece(Flow f,JsonValue row){
            int[] p=row.asIntArray();
            s=p[1]*.001;saw=p[7]!=0;
            tree=FallenTree.drift(f,p[0],s,p[2]*.001,p[3]*.001,p[4]*.001,p[5]*.001,p[6]*.001,saw);
            double tip=f.station(tree.tipX,tree.tipY,s);
            first=min(tree.rootStation,tip);last=max(tree.rootStation,tip);
        }
    }

    Flood(Flow flow,String inventory,String data){
        JsonValue root=new JsonReader().parse(data);
        if(root.getInt("origin")!=flow.origin()||root.getInt("epoch")!=GeoRiver.EPOCH||
           root.get("days").size!=DAYS)throw new IllegalArgumentException("Flood reach mismatch");
        for(int i=0;i<DAYS;i++)days[i]=new Day(root.get("days").get(i));
        anchors=anchors(flow,inventory);
        closures=closures(flow,anchors);
        for(Closure c:closures)fell(anchors,flow,c,true);
        saws=root.getInt("saws");cleared=root.getInt("cleared");
        pieces=new Piece[root.get("pieces").size];
        for(int i=0;i<pieces.length;i++){
            Piece p=pieces[i]=new Piece(flow,root.get("pieces").get(i));
            anchors[nearest(anchors,p.s)].add(p);
        }
    }

    static TreeGap[] anchors(Flow f,String inventory){
        TreeGap[] gaps=TreeGap.layout(f,inventory);
        // Keep the inside of the first bend open to see the exposed sand.
        if(gaps.length==0||gaps[0].s>25)return gaps;
        TreeGap[] result=new TreeGap[gaps.length-1];
        System.arraycopy(gaps,1,result,0,result.length);
        return result;
    }

    static int nearest(TreeGap[] gaps,double s){
        int best=0;
        for(int i=1;i<gaps.length;i++)if(abs(gaps[i].s-s)<abs(gaps[best].s-s))best=i;
        return best;
    }

    TreeGap[] layout(){return anchors;}
}
