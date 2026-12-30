package ru.eljah.ushu;

import ru.eljah.ushu.sim.Snapshot;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import ru.eljah.ushu.sim.GeoRiver;
import java.util.ArrayList;
import static java.lang.Math.*;

/** A sparse itinerary of obstacles. Only the nearby trees have a pose and a flow field.
 * The ID is a survey metre, independent of the camera, launch or achievement counter. */
final class JourneyWood {
    private static final int CELL=100,RADIUS=7;
    private final GeoRiver river;
    private final ArrayList<Site> sites=new ArrayList<>();
    private int current=Integer.MIN_VALUE;
    private final byte[] state;
    private static final int PASSED=1,TOUCHED=2;

    private static final class Site {
        final int metre;
        final boolean left;
        Site(int metre,boolean left){this.metre=metre;this.left=left;}
    }
    JourneyWood(GeoRiver river,String inventory){
        this.river=river;
        state=new byte[1+(int)((river.origin()+river.remaining())/CELL)];
        if(inventory==null)return;
        JsonValue json=new JsonReader().parse(inventory);
        int step=json.getInt("step"),across=json.getInt("across");
        for(JsonValue item=json.get("wood").child;item!=null;item=item.next)
            sites.add(new Site(item.getInt("i")*step,item.getInt("j")*2<across));
    }
    private int cell(double s){return (int)floor((river.origin()+s)/CELL);}
    void reset(){
        for(int i=0;i<state.length;i++)state[i]=0;
        current=Integer.MIN_VALUE;
    }
    boolean touched(TreeGap g){return (state[cell(g.s)]&TOUCHED)!=0;}
    boolean passed(TreeGap g){return (state[cell(g.s)]&PASSED)!=0;}
    void touch(TreeGap g){state[cell(g.s)]|=TOUCHED;}
    void pass(TreeGap g){state[cell(g.s)]|=PASSED;}

    TreeGap[] window(double station,TreeGap[] old){
        int centre=cell(station);
        if(centre==current)return old;
        TreeGap[] visible=new TreeGap[2*RADIUS+1];
        int size=0;
        for(int i=max(0,centre-RADIUS);i<=min(state.length-1,centre+RADIUS);i++){
            TreeGap g=null;
            if(current!=Integer.MIN_VALUE&&abs(i-current)<=RADIUS&&old!=null){
                for(TreeGap candidate:old)if(cell(candidate.s)==i){g=candidate;break;}
            }else g=make(i);
            if(g!=null)visible[size++]=g;
        }
        current=centre;
        TreeGap[] result=new TreeGap[size];
        System.arraycopy(visible,0,result,0,size);
        return result;
    }
    private TreeGap make(int id){
        int start=id*CELL;
        // Paired blowdowns are specific to the narrow Yushut. Do not grow a
        // fictitious 60 m barrier across the confluence or an Ilet island.
        if(river.hasIlet()&&start+CELL>GeoRiver.MOUTH-50)return null;
        for(Site item:sites)if(item.metre>=start&&item.metre<start+CELL){
            TreeGap g=place(max(start+10,min(start+90,item.metre)),true,item.left,false);
            if(g!=null)return g;
        }
        // Open reaches alternate with timber. Never grow two anchor trees across a meadow.
        int seed=id*683;
        if(RiverView.noise(seed)<.21)return null;
        int metre=start+15+(int)(70*RiverView.noise(seed+73));
        return place(metre,false,RiverView.noise(seed+41)<.5,RiverView.noise(seed+17)<.14);
    }
    private TreeGap place(int metre,boolean wood,boolean left,boolean hanging){
        double s=metre-river.origin();
        if(s<14||s>river.remaining()-14||abs(metre-MillTrial.CREST)<70)return null;
        if(!wood&&(Meadows.cover(metre,-1)>.1||Meadows.cover(metre,1)>.1||
                river.floodplain(-1,s)+river.floodplain(1,s)>1))return null;
        return TreeGap.make(river,s,metre,wood,left,hanging);
    }

    void snapshot(Snapshot s){
        s.bytes(state);
    }
}
