package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import java.util.ArrayList;
import static java.lang.Math.*;

/** Reconstruct only the island in the current journey window. The exported
 * plan fixes the horizontal pose. Gravity, taper and buoyancy fix the ends. */
final class IslandWood {
    private static final int HEADER=6,RECORD=12;
    private final GeoRiver river;
    private final byte[] data;
    private int section=Integer.MIN_VALUE,first=-1,limit=-1;
    final ArrayList<FallenTree> trees=new ArrayList<>();
    IslandWood(GeoRiver river,byte[] data){
        this.river=river;
        this.data=data;
        if(data.length<HEADER||word(0)!=0x4449||word(2)!=0x3157||
                data.length!=HEADER+RECORD*word(4))throw new IllegalArgumentException("IDW1");
    }
    private int word(int p){return (data[p]&255)+(data[p+1]<<8);}
    private int metres(int p){return 140255+word(p)*5;}
    void window(double s){
        int cell=(int)floor((s+river.origin())/100);
        if(cell==section)return;
        section=cell;
        if(!river.onIlet(s+700)){trees.clear();first=limit=-1;return;}
        // Keep complete islands together so a window boundary cannot
        // change the overlap decision for a trunk already in sight.
        int begin=HEADER,end=HEADER;
        while(begin<data.length&&metres(begin)<cell*100-700)begin+=RECORD;
        if(begin<data.length){
            while(begin>HEADER&&metres(begin)-metres(begin-RECORD)<60)begin-=RECORD;
            end=begin;
            while(end<data.length&&metres(end)<cell*100+800)end+=RECORD;
            while(end<data.length&&end>begin&&metres(end)-metres(end-RECORD)<60)end+=RECORD;
        }else end=begin;
        if(begin==first&&end==limit)return;
        first=begin;
        limit=end;
        trees.clear();
        for(int p=first;p<limit;p+=RECORD){
            double centre=metres(p);
            double a=centre+.01*word(p+2)-river.origin(),x=.01*word(p+4);
            double b=centre+.01*word(p+6)-river.origin(),y=.01*word(p+8);
            int flags=data[p+11];
            FallenTree t=FallenTree.stranded(river,5687*p,a,river.east(x,a),river.north(x,a),
                river.east(y,b),river.north(y,b),.001*(data[p+10]&255),flags);
            if(supported(t)&&!overlap(t))trees.add(t);
        }
    }

    // A rigid log can pivot at an end, but some wood must actually rest
    // on the island. Reject drift that would float off or bridge a hollow.
    private boolean supported(FallenTree t){
        double gap=Double.MAX_VALUE;
        t.strandBed=new double[25];
        for(int k=0;k<=24;k++){
            double u=k/24.;
            double z=-TimberSeat.depth(river,t.x(u),t.y(u),t.rootStation);
            t.strandBed[k]=max(0,z);
            if(t.z(u)-t.rad(u)-t.strandBed[k]>.22)return false;
            if(z>0)gap=min(gap,t.z(u)-t.rad(u)-z);
        }
        return gap<.025;
    }
    private boolean overlap(FallenTree t){
        for(FallenTree a:trees){
            if(abs(a.rootStation-t.rootStation)>11)continue;
            double dx=a.tipX-a.rootX,dy=a.tipY-a.rootY;
            int slices=(int)ceil(t.length/.1);
            for(int i=0;i<=slices;i++){
                double u=(double)i/slices,x=t.x(u),y=t.y(u);
                double w=max(0,min(1,((x-a.rootX)*dx+(y-a.rootY)*dy)/(a.length*a.length)));
                double ex=x-a.x(w),ey=y-a.y(w),r=t.rad(u)+a.rad(w);
                if(ex*ex+ey*ey<r*r)return true;
            }
        }
        return false;
    }
    boolean resolve(Boat b,double dt){
        boolean hit=false;
        for(int i=0;i<trees.size();i++){
            FallenTree t=trees.get(i);
            if(abs(t.rootStation-b.station)>11)continue;
            if(t.contact(b,-1,dt)|t.contact(b,1,dt))hit=true;
        }
        return hit;
    }
}
