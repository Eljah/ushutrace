package ru.eljah.ushu;

import static java.lang.Math.*;
import ru.eljah.ushu.sim.Boat;

/** Three short tracks in a local frame. Predict from observed ground
 * velocities, without advancing the world or querying future currents. */
final class TrafficForecast {
    private static final class Track {
        double lane,forward,side,lateral,pace,risk;
        void reset(double x,double vx,double vy,double aim,double target){
            lane=aim;forward=risk=0;side=x;lateral=vx;pace=vy;
            desired=target;
        }
        private double desired;
        void advance(){
            // One-second forecast steps, bounded steering and acceleration.
            lateral+=max(-.38,min(.38,.30*(lane-side)-.75*lateral));
            lateral=max(-.85,min(.85,lateral));
            side+=lateral;
            pace+=max(-.42,min(.40,.48*(desired-pace)));
            forward+=pace;
        }
        void avoid(double x,double y,double width){
            double dx=abs(side-x)/width,dy=abs(forward-y)/(Boat.LENGTH+.5);
            risk=max(risk,max(0,1.15-max(dx,dy)));
        }
    }
    private final Track port=new Track(),starboard=new Track(),wait=new Track();
    private final Track[] tracks={port,starboard,wait};
    private final double[] x0=new double[8],y0=new double[8],vx=new double[8],vy=new double[8];
    int choose(Race r,Race leader,double x,double left,double right,double portValue,double starboardValue){
        CaptainStyle style=CaptainStyle.forHelm(r.slot);
        double c=r.river.direction(r.station),cs=cos(c),sn=sin(c);
        double drive=r.boat.vx*sn+r.boat.vy*cs,drift=r.boat.vx*cs-r.boat.vy*sn;
        double cruise=max(1.6,drive),dash=cruise+.48*style.sprint;
        double ahead=leader.station-r.station;
        double follow=leader.boat.vx*sn+leader.boat.vy*cs+.2*(ahead-Boat.LENGTH-1);
        port.reset(x,drift,drive,left,dash);
        starboard.reset(x,drift,drive,right,dash);
        wait.reset(x,drift,drive,x,max(.35,min(cruise,follow)));
        // Take one simultaneous observation per visible neighbour.
        int count=0;
        for(Race other:r.fleet.races){
            if(other==r||other.done&&!r.fleet.moored(other.slot)||r.fleet.onBank(other.slot))continue;
            double gap=other.station-r.station;
            if(abs(gap)>25||!RiverSight.sees(r,other))continue;
            Boat b=other.boat;
            x0[count]=other.river.offset(b.x,b.y,other.station);
            y0[count]=gap;
            vx[count]=b.vx*cs-b.vy*sn;
            vy[count]=b.vx*sn+b.vy*cs;
            count++;
        }
        for(int t=1;t<=style.horizon;t++){
            for(Track track:tracks)track.advance();
            for(int i=0;i<count;i++){
                double dx=x0[i]+t*vx[i],dy=y0[i]+t*vy[i];
                for(Track track:tracks)track.avoid(dx,dy,Boat.BEAM+.35);
            }
        }
        return decide(style,portValue,starboardValue,port.risk,starboard.risk,wait.risk,port.forward-wait.forward);
    }
    static int decide(CaptainStyle style,double left,double right,double portRisk,double starboardRisk,
                      double followRisk,double gain){
        double penalty=style.riskCost*4;
        left+=gain-penalty*portRisk;
        right+=gain-penalty*starboardRisk;
        if(max(left,right)<=.45-penalty*followRisk)return 0;
        return right>left?1:-1;
    }
}
