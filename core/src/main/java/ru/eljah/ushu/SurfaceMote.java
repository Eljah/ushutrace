package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;

/** A floating fleck in world metres. The camera only affects its projection. */
final class SurfaceMote {
    static final int COUNT=400;
    // One peak per metre, folded into the existing water mesh survey.
    // Keep the winning strip as well as its speed. A nearly flat profile
    // must not scatter bubbles across the entire channel.
    static final class Peak {
        double x,radius,fastest,slowest;
        void begin(double spacing){
            x=fastest=0;
            slowest=Double.MAX_VALUE;
            radius=Math.min(1.35,.85*spacing);
        }
        void sample(double offset,Boat.Water w){
            if(w.depth<.04)return;
            double speed2=w.u*w.u+w.v*w.v;
            slowest=Math.min(slowest,speed2);
            if(speed2>fastest||speed2==fastest&&Math.abs(offset)<Math.abs(x)){
                fastest=speed2;
                x=offset;
            }
        }
        double visibility(double offset,double speed2){
            if(fastest<=slowest||radius<=0)return 0;
            double position=1-Math.abs(offset-x)/radius;
            // Fade within the fastest 5% of the local peak speed.
            double flow=(speed2/fastest-.95*.95)*16;
            return Math.max(0,Math.min(1,Math.min(position*3,flow)));
        }
        static Peak at(Peak[] rows,double station){
            int i=(int)Math.floor(station+.5)%rows.length;
            return rows[i<0?i+rows.length:i];
        }
    }
    private final Peak[] peaks;
    SurfaceMote(){this(null);}
    SurfaceMote(Peak[] peaks){this.peaks=peaks;}
    double east,north,ve,vn,foam;
    private double station,until;
    private int seed;

    void reset(Flow r,int id,double boat){
        seed=id;
        place(r,boat-9+RiverView.noise(id*883+7)*49);
    }

    private void place(Flow r,double s){
        double x;
        if(peaks!=null){
            Peak peak=Peak.at(peaks,s);
            x=peak.x+peak.radius*.85*(RiverView.noise(seed+157)-.5);
        }else{
            // Leaves and glints also drift along the slower fringes.
            double fraction=((seed%17)+RiverView.noise(seed+157))/17;
            x=r.left(s)+(.025+.95*fraction)*r.width(s);
        }
        station=s;
        east=r.east(x,s);north=r.north(x,s);
        until=ve=vn=foam=0;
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
        double speed2=ve*ve+vn*vn;
        if(peaks!=null){
            // Drift freely instead of steering the particle back into the
            // fast lane. A bend or a log can move the peak to the other side.
            foam=Peak.at(peaks,station).visibility(x,speed2);
            if(foam<=0){
                reset(r,seed+COUNT,boat);
                return false;
            }
        }
        double speed=Math.sqrt(speed2);
        // Stagger samples, limiting travel to ~10 cm. Refresh every frame
        // over timber and shallows where the flow can change abruptly.
        until=local.timber||local.depth<.22?0:
            Math.min(.10/(speed+.001),.072+.007*(seed%11));
        return true;
    }
}
