package ru.eljah.ushu;

/** Game clearings on gently sloping banks. Signed survey metres, negative on the left.
 * Separate from the numbered overnight pitches. No change to the hydraulic mesh. */
final class ShoreSites {
    static final int[] AT={
        84420,-84560,84790,-98701,-99599,-100395,-101245,102171,102973,-103795,
        -104651,-105495,-105693,-105786,-105887,-105970,-106105,-106355,-107213,
        108061,-108917,-109771,-110049,110595,-111461,-112295,-113145,-113997,
        -114883,-115695,-116563,117395,-118251,-119095,-119945,120795,-121673,
        122067,122435,122499,-122592,123423,124195,-125045,-125895,126745,-127595,
        -128463,-129295,-130145,130995,-131853,-132701,133573,-134441,135245,
        -136095,136945,137795,138645,139495,-140449,141273,142945,-143813,
        144801,145723,-146835,-147377,148329,-148923,-149285,149306,-149405
    };
    static int next(double metre){
        int lo=0,hi=AT.length;
        while(lo<hi){
            int mid=(hi+lo)>>>1;
            if(Math.abs(AT[mid])<metre)lo=mid+1;
            else hi=mid;
        }
        return lo==AT.length?0:AT[lo];
    }
    static double cover(double metre,int side){
        int site=next(metre-11);
        if(site*side<=0)return 0;
        // Keep the upstream trees available to a crew holding a branch on approach.
        double delta=metre-Math.abs(site);
        return delta<0?BankProfile.smooth(-3,0,delta):BankProfile.smooth(0,5,11-delta);
    }
    private ShoreSites(){}
}
