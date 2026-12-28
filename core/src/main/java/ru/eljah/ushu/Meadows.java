package ru.eljah.ushu;

/** Survey metres from the head of the OSM axis, independently for each bank. */
final class Meadows {
    private Meadows(){}
    static double cover(double metre,int side){
        int[] ranges=side<0?MeadowData.LEFT:MeadowData.RIGHT;
        int lo=0,hi=ranges.length/2;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(ranges[mid*2+1]<=metre)lo=mid+1;
            else hi=mid;
        }
        if(lo*2==ranges.length)return 0;
        double inside=Math.min(metre-ranges[2*lo],ranges[2*lo+1]-metre);
        return BankProfile.smooth(0,6,inside);
    }
}
