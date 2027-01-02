package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;

/** Seekable paddle, foot and recovery movements on the turntable. All distances are in hull metres. */
final class StudyManeuver {
    static final int RUDDER=101,BRAKE=102,PUSH=103,PLANT=104,EXHAUSTED=105,OVERBOARD=106;
    // Lead-in includes the moment when the branch catches the shoulders.
    static final double OVERBOARD_START=1.25;
    static final double LOG_RADIUS=.20;
    double logX,logStart,logEnd,logZ;

    static double seconds(int action){
        return action==EXHAUSTED||action==OVERBOARD?10:action==PUSH?2.8:action==BRAKE?3.2:2.5;
    }

    /** Each seek starts with raised blades. No prior slider position, river
     * currents, or shore grips should affect the pose. */
    double pose(Boat b,int seat,int action,double phase){
        b.restPaddles();
        double duration=seconds(action);
        double t=Math.max(0,Math.min(1,phase))*duration;
        if(action==PUSH){
            // Half speed. As the legs extend, show the raft clearing the
            // trunk by 15 cm in the camera's hull-fixed frame.
            double age=.5*t,side=Math.signum(Boat.seatX(seat));
            double clearance=.15*BankProfile.smooth(.49,.84,age);
            logX=Boat.seatX(seat)+side*(Boat.PONTOON_RADIUS+LOG_RADIUS+clearance);
            logStart=Boat.seatY(seat)-1.45;
            logEnd=Boat.seatY(seat)+.46;
            logZ=.14;
            if(t>0&&t<duration)
                b.rehearsePush(seat,age,logX,logStart,logEnd,logZ,LOG_RADIUS);
        }else if(action!=EXHAUSTED&&action!=OVERBOARD&&t>0&&t<duration){
            // The regular brace starts beside the seat, without a stern sweep.
            if(action==PLANT)b.rehearseBrace(seat);
            else b.rudder(seat,true);
            if(action==BRAKE&&t>.8){
                // Switch from the longitudinal stern rudder to the full
                // transverse face alongside the paddler, then recover.
                b.rehearse(.8);
                b.rehearseBrace(seat);
                t-=.8;
            }
            double hold=action==BRAKE?2.08:1.70;
            b.rehearse(Math.min(t,hold));
            if(t>hold){
                b.plant(seat,false);
                b.rehearse(t-hold);
            }
        }
        // Loop the secondary movement without snapping at either end.
        return (1-Math.cos(2*Math.PI*phase))*duration/(2*Math.PI);
    }
}
