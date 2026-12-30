package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;

/** A floating fleck in world metres. The camera only affects its projection. */
final class SurfaceMote {
    static final int COUNT=400;
    double east,north,ve,vn,speed;
    private double station,until;
    private int seed;

    void reset(Flow r,int id,double boat){
        seed=id;
        place(r,boat-9+RiverView.noise(id*883+7)*49);
    }

    private void place(Flow r,double s){
        // Jitter across the whole width, including the slower fringes.
        double fraction=((seed%17)+RiverView.noise(seed+157))/17;
        double x=r.left(s)+(.025+.95*fraction)*r.width(s);
        station=s;
        east=r.east(x,s);north=r.north(x,s);
        until=ve=vn=0;
    }

    boolean step(Flow r,WoodFlow water,double boat,double dt){
        east+=ve*dt;north+=vn*dt;
        until-=dt;
        if(until>0)return true;
        station=r.station(east,north,station);
        if(station<boat-9||station>boat+40){
            double d=(station-boat+9)%49;
            seed+=COUNT;
            place(r,boat-9+(d<0?d+49:d));
            return false;
        }
        double x=r.offset(east,north,station);
        Boat.Water local=x<r.left(station)||x>r.right(station)?null:water.at(x,station);
        if(local==null||local.depth<.04){
            // Move to a different strip on the next frame. Reusing the same
            // seed can strand a whole group on an exposed bar.
            reset(r,seed+COUNT,boat);
            return false;
        }
        // Section spacing changes across a bend. Adding m/s to chainage
        // directly would make the outside of the bend look too fast.
        double angle=r instanceof GeoRiver?r.direction(station):0;
        double sn=Math.sin(angle),cs=Math.cos(angle);
        ve=local.u*cs+local.v*sn;
        vn=local.v*cs-local.u*sn;
        speed=Math.sqrt(ve*ve+vn*vn);
        // Stagger samples, limiting travel to ~10 cm. Refresh every frame
        // over timber and shallows where the flow can change abruptly.
        until=local.timber||local.depth<.22?0:
            Math.min(.10/(speed+.001),.072+.007*(seed%11));
        return true;
    }
}
