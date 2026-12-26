package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;

/** One second of the real synchronized stroke, seekable in either direction. */
final class StudyStroke {
    private static final int FPS=60;

    /** Returns the same secondary-motion clock used for the body, in seconds. */
    double seek(Boat boat,Crew crew,RowPose[] poses,boolean reverse,double phase){
        boat.restPaddles();
        for(int i=0;i<6;i++){
            poses[i].reset();
            poses[i].update(boat,i,crew.seats[i],0);
        }
        // The standard stroke, including the reverse approach, ends before 1 s.
        if(phase<=0||phase>=1)return 0;
        for(int i=0;i<6;i++)boat.stroke(i,reverse);

        // Always replay the same fixed ticks before the fractional final tick.
        // Neither render rate nor the previous position of the slider enters here.
        double elapsed=0,clock=0,prior=1;
        for(int frame=1;elapsed<phase;frame++){
            double next=Math.min(phase,frame/(double)FPS);
            boat.rehearse(next-elapsed);
            // A periodic clock with zero speed at both ends for idle sway and hair.
            clock=(1-Math.cos(2*Math.PI*next))/(2*Math.PI);
            // Ease out the remaining wrist and spine lag on the final recovery.
            // A ratio keeps the fade continuous across fractional tick boundaries.
            double s=Math.min(1,(1-next)*10);
            double remaining=s*s*(3-2*s);
            for(int i=0;i<6;i++){
                poses[i].solve(i,crew.seats[i],next,boat.bladeX(i),boat.bladeY(i),
                        boat.bladeZ(i),clock,remaining/prior);
            }
            elapsed=next;
            prior=remaining;
        }
        return clock;
    }
}
