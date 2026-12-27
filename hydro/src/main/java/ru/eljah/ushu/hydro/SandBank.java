package ru.eljah.ushu.hydro;

import static java.lang.Math.*;

/**
 * Two mobile layers on one side of a section. The lower face is scoured by flow,
 * the upper sand falls when it loses support. Each layer is represented by a
 * slab of equal volume. Retreat is measured outwards from the original margin.
 * No measured bank material parameters are available for this reach.
 */
final class SandBank {
    static final double KD=2e-7;             // m/(Pa s), scenario
    static final double THRESHOLD=.045*(2650-1000)*9.81*Morph.D50;
    static final double REPOSE=tan(toRadians(33));
    private static final double SKIN_N=.022;
    private final double length, metric, signedK, base, split, upper, limit;
    final double startArea;
    double toe, crest, toeVolume, fallVolume;
    boolean capped;

    SandBank(double length,double width,double curvature,int side,double area,
             double initialBed,double water,double relief){
        this.length=length;
        signedK=side*curvature;
        metric=1-signedK*.5*width;
        // Keep the extended metric positive also at the tightest admissible bend.
        limit=.15*width;
        startArea=area;
        base=initialBed;
        double freeboard=.4+.08*(Double.isFinite(relief)?max(0,min(8,relief)):0);
        double height=max(.25,water+freeboard-base);
        split=base+min(.30,.45*height);
        upper=height-(split-base);
    }

    // Integral of the curvilinear area factor between two outward offsets.
    private double swept(double from,double to){
        return length*(to-from)*(metric-.5*signedK*(to+from));
    }

    double area(){return startArea+swept(0,toe);}

    /** Net change of sediment in bed + bank since epoch zero, before porosity.
     * Independent of both accumulated release counters. The moving reference
     * column between old and new toe used to contain soil up to the split. */
    double inventory(double bed){
        return (bed-base)*startArea + (bed-split)*swept(0,toe) - upper*swept(0,crest);
    }

    static double stress(double depth,double speed){
        if(depth<=Morph.D50*1.6)return 0;
        return 1000*9.81*SKIN_N*SKIN_N*speed*speed/cbrt(depth);
    }

    /** Return new bed elevation after mixing both releases into the edge strip.
     * The next flow/transport solve can export this sand or deposit it downstream. */
    double step(double dt,double bed,double depth,double speed){
        double dz=0;
        if(bed<split && depth>Morph.D50*1.6){
            double next=toe+dt*KD*max(0,stress(depth,speed)-THRESHOLD);
            if(next>limit){next=limit;capped=true;}
            if(next>toe){
                double release=swept(toe,next)*(split-bed);
                toe=next;
                toeVolume+=release;
                dz=release/area();
            }
        }
        // At equilibrium crest - toe = (initial bed - final bed)/tan(phi).
        // Use the final bed including the fall deposit, not the pre-collapse toe.
        double unsupported=REPOSE*(toe-crest)+(base-bed)-dz;
        if(unsupported>1e-13){
            double a=area(), scale=upper*length/a;
            double linear=REPOSE+scale*(metric-signedK*crest);
            // Positive small root of the integrated balance in a curved section.
            double radical=linear*linear-2*scale*signedK*unsupported;
            double advance=radical<=0?limit:2*unsupported/(linear+sqrt(radical));
            if(advance>limit-crest||radical<=0){advance=limit-crest;capped=true;}
            double release=swept(crest,crest+advance)*upper;
            crest+=advance;
            fallVolume+=release;
            dz+=release/a;
        }
        return bed+dz;
    }
}
