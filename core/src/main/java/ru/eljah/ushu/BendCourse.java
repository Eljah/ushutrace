package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** The five alternating bends selected by BendScout. Only the stations are
 * fixed. Angles and depths for the briefing come from the loaded survey. */
final class BendCourse {
    static final int ORIGIN=84390;
    static final String RECORD="bends-"+GeoRiver.EPOCH+"-"+ORIGIN;
    static final int[] APEX={30,100,270,375,570};
    // Clear water between the original obstacles, in metres from ORIGIN.
    // The fourth entry starts just downstream of the log at 345 m.
    static final int[] LAUNCH={0,70,235,349,548};
    // Practice links show both the bank and the full original obstruction 15 m ahead.
    // The general (600 m) option goes straight to the most conspicuous overflow.
    private static final int[] LOG={256,91,256,345,565};
    static int logStart(int index){return LOG[index]-15;}
    private BendCourse(){}

    static int index(String number){
        for(int i=0;i<LAUNCH.length;i++)if(Integer.toString(i+1).equals(number))return i;
        return 0;
    }

    static double turn(Flow f,int s){
        double angle=0,previous=f.direction(s-30);
        for(int a=s-25;a<=s+30;a+=5){
            double next=f.direction(a);
            angle+=atan2(sin(next-previous),cos(next-previous));
            previous=next;
        }
        return toDegrees(angle);
    }
    // The three inshore bands next to the bank cell, averaged across
    // the apex and its two neighbouring 5 m sections. Right is positive.
    static double depth(Flow f,int s,boolean right){
        double sum=0;
        for(int t=s-5;t<=s+5;t+=5)for(int j=1;j<=3;j++)
            sum+=f.waterDepth(f.stripCenter(right?16-j:j,t),t);
        return sum/9;
    }
}
