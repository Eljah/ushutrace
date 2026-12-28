package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;

/** Three independent surveyed reaches. Distances start at zero after each portage.
 * All wood here is scenario wood. CampaignCourseTest checks that the atlas has
 * no inventory entries inside these reaches. Free runs use TreeGap.layout. */
final class CampaignCourse {
    private CampaignCourse(){}
    // Keep the hand-placed first training slalom anchored to its own survey row.
    private static final int[] ORIGINS={98710,105250,119080};

    // Station, signed opening centre (+ to starboard), wet width, overhead clearance.
    // All values in metres. Zero clearance denotes open sky.
    private static final double[][][] PLAN={
        {
            { 30, 1.30,9.80,0},
            { 82,-1.40,9.60,2.20},
            {133, 1.70,8.60,0},
            {181,-1.65,8.40,0}
        },{
            { 26,-1.70,7.90,0},
            { 54, 1.80,7.80,2.10},
            { 79,-1.10,7.30,0},
            {122,-1.25,8.35,0},    // Allow for the stern's swing after the blind bend.
            {149, 1.55,7.10,2.00},
            {181,-1.40,7.10,0}
        },{
            { 22,-2.35,6.70,0},
            { 48, 1.65,7.00,0},
            { 75,-1.20,7.00,2.05},
            {102, 1.50,7.00,0},
            {127,-1.40,7.00,0},
            {154, 1.60,7.00,1.97},
            {182,-2.30,6.60,0}
        }
    };

    static int origin(int day){
        if(day<1||day>ORIGINS.length)throw new IllegalArgumentException("Expected day 1 to 3");
        return ORIGINS[day-1];
    }

    static TreeGap[] gaps(Flow f,int day,String unusedInventory){
        if(f.origin()!=origin(day))throw new IllegalArgumentException("Wrong campaign reach");
        double[][] rows=PLAN[day-1];
        TreeGap[] result=new TreeGap[rows.length];
        for(int i=0;i<rows.length;i++){
            double[] row=rows[i];
            double s=row[0],d=row[1],half=.5*row[2];
            result[i]=new TreeGap(f,s,d-half,d+half,row[3],false,d>0);
        }
        return result;
    }
}
