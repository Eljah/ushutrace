package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;
import ru.eljah.ushu.sim.Boat;
import static java.lang.Math.*;

/** Local helm memory. Group openings by tightness and high side, compare
 * the line actually sailed with prior clean and fouled runs of that kind. */
final class PassageBook {
    private final double[] correction=new double[8];
    private final int[] good=new int[8],bad=new int[8];
    private int kind=-1,contacts,rescues;
    private double target,lastOffset,entryTime;

    void observe(Race r){
        if(kind>=0){
            if(r.rescues!=rescues||r.treeContacts!=contacts||r.time-entryTime>18){
                record(kind,lastOffset,false);
                kind=-1;
            }else if(r.station>=target+3.6&&(r.next>=r.gaps.length||r.gaps[r.next].s>target)){
                record(kind,lastOffset,true);
                kind=-1;
            }else if(r.next<r.gaps.length&&r.gaps[r.next].s==target&&r.visible(r.next)){
                if(r.station<=target)lastOffset=offset(r);
                return;
            }else kind=-1;
        }
        if(r.next>=r.gaps.length||r.gaps[r.next].s-r.station>12||!r.visible(r.next))return;
        TreeGap g=r.gaps[r.next];
        if(g.s<=r.station)return;
        kind=type(g,r.half(r.next));
        target=g.s;contacts=r.treeContacts;rescues=r.rescues;
        entryTime=r.time;
        lastOffset=offset(r);
    }
    private static double offset(Race r){
        return r.river.offset(r.boat.x,r.boat.y,r.station)-r.centre(r.next);
    }
    private static int type(TreeGap g,double half){
        return (g.overhead()?4:0)+(g.fromLeft?2:0)+(half<2.5?1:0);
    }
    void record(int i,double offset,boolean success){
        double observed=max(-.45,min(.45,offset));
        if(success){
            good[i]++;
            correction[i]=.75*correction[i]+.25*observed;
        }else{
            bad[i]++;
            correction[i]=.5*(correction[i]-observed);
        }
    }
    double learned(int i,double clearance){
        double bound=min(.45,max(0,clearance)*.35);
        return max(-bound,min(bound,correction[i]));
    }
    double aim(Race r,int index){
        double half=r.half(index);
        return learned(type(r.gaps[index],half),half-Boat.BEAM*.5);
    }

    void snapshot(Snapshot s){
        s.doubles(correction);s.ints(good);s.ints(bad);
        kind=s.i(kind);contacts=s.i(contacts);rescues=s.i(rescues);
        target=s.d(target);lastOffset=s.d(lastOffset);entryTime=s.d(entryTime);
        if(kind< -1||kind>=correction.length)throw Snapshot.invalid();
    }
}
