package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;

/** Two visible conditions for matching a paddler's past observations.
 * Neither a direction to steer nor the strength of the current is reported. */
final class CrewCues {
    static final int BUBBLES=1, BRUSH=2;
    private CrewCues(){}

    static int observe(Race r,boolean humanHelm){
        int cues=0;
        if(r.fleet!=null&&r.fleet.withEffort){
            // Brush.before has already checked line of sight for this crew.
            // The warning lingers briefly at zero while the stern passes.
            double distance=r.fleet.orders[r.slot].brush.distance();
            if(distance>0&&distance<Double.POSITIVE_INFINITY)cues|=BRUSH;
        }
        if(humanHelm&&nearBubbles(r))cues|=BUBBLES;
        return cues;
    }

    private static boolean nearBubbles(Race r){
        // Match the renderer's metre row and wet strips. Use its visibility
        // rule rather than individual particles tied to camera and frame rate.
        Flow f=r.river;
        int row=(int)Math.floor(r.station+.5);
        SurfaceMote.Peak peak=new SurfaceMote.Peak();
        peak.begin(f.stripCenter(9,row)-f.stripCenter(8,row));
        for(int i=0;i<WaterFootprint.BANDS;i++){
            double x=f.stripCenter(i,row);
            peak.sample(x,r.wood.at(x,row));
        }
        double centre=f.offset(r.boat.x,r.boat.y,r.station);
        double half=Boat.BEAM*.5;
        double x=Math.max(centre-half,Math.min(centre+half,peak.x));
        if(Math.abs(x-peak.x)>=peak.radius||x<f.left(r.station)||x>f.right(r.station))return false;
        Boat.Water w=r.wood.at(x,r.station);
        return w.depth>=.04&&peak.visibility(x,w.u*w.u+w.v*w.v)>0;
    }
}
