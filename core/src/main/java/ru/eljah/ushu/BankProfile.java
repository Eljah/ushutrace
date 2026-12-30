package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;
import static ru.eljah.ushu.RiverView.noise;

/** An illustrated bank section at one metre of OSM chainage. No physics or collision bodies. */
final class BankProfile {
    final int side,seed,station;
    final double meadow,flood,cliff,crest,dune;
    final GeoRiver geo;
    final double east,north,de,dn;
    final double steep,marsh,ledge,rise,slope,wood,light,bar,toe;
    final double[] dist,height;

    BankProfile(Flow river,int s,int side){
        this.side=side;station=s;
        double d=river.origin()+s;
        geo=river instanceof GeoRiver?(GeoRiver)river:null;
        meadow=geo==null?0:max(Meadows.cover(d,side),ShoreSites.cover(d,side));
        flood=geo==null?0:geo.floodplain(side,s);
        seed=(int)d*7919+side*51427;
        double x=side<0?river.left(s):river.right(s),angle=river.direction(s);
        east=river.east(x,s); north=river.north(x,s);
        de=side*cos(angle); dn=-side*sin(angle);
        double hill=river.relief(side,s);
        cliff=geo!=null&&geo.isJourney()?RouteSites.hill(d,side,0):0;
        crest=geo!=null&&geo.isJourney()?RouteSites.hill(d,side,1):0;
        dune=smooth(1,3.5,cliff);
        // Positive turn = right bend = cut bank on the left. Avoid discontinuities near south.
        double outer=clampSigned(-side*sin(river.direction(s+10)-river.direction(s-10))*2.1);
        double patch=patch(d,23,side*765);
        bar=PointBar.cover(river,s,side);
        toe=PointBar.exposed(river,s,side)>0?PointBar.bed(river,x,s):0;
        // On the broad Ilet a high valley side 45–120 m away does not
        // imply an eroded face at the waterline. Bring the two profiles
        // together smoothly in the confluence instead of flipping at a row.
        double ilet=geo!=null&&geo.hasIlet()?smooth(GeoRiver.MOUTH-20,GeoRiver.MOUTH,d):0;
        double face=smooth(.02,.96,.16+.114*hill+.53*outer+.18*(patch-.5));
        if(ilet>0)face+=ilet*(cutBank(river,s,side)-face);
        steep=max(smooth(1,5,cliff),(1-bar)*face);
        marsh=(1-bar)*(1-steep)*smooth(.01,.84,patch(d,14,side*11)-.06*hill+.26*outer+.084);
        double beach=(.54+.91*patch+.75*max(0,-outer)+.36*patch(d,3,54*side))*(1-.84*marsh);
        // Most of the emerging Ilet bar is already inside the hydraulic
        // mesh. Add only a short backshore before last year's vegetation.
        ledge=.09+(beach+ilet*.85)*(1-steep)+.41*steep+.12*noise(seed+408)
                +bar*min(6.2-4*ilet,.34*river.width(s));
        double ordinary=max(toe+.05,.065+.046*ledge+steep*(.79+.96*patch(d,11,side*612)+.13*noise(seed+411)
                +ilet*.45*smooth(0,10,hill)));
        // The DEM compares opposite banks. It cannot resolve an undercut
        // at the waterline. Keep a short wet apron and let the sand run out.
        rise=ordinary+dune*(toe+ledge*(.21+.17*patch(d,6,821))-ordinary);
        slope=max(.015,min(.29,hill/(42+40*ilet)+.038+.044*steep));
        wood=smooth(0,1,.11+.42*steep+.55*patch(d,35,side*241)+.20*patch-.28*marsh);
        light=patch(d,4.2,side*19)*.42+patch*.39+.19*noise(seed+31);
        dist=new double[]{0,.145*ledge,.29*ledge,.82*ledge,ledge,ledge+.09,ledge+.42,ledge+1.2,ledge+4,ledge+11,ledge+21};
        height=new double[dist.length];
        for(int i=0;i<dist.length;i++)
            height[i]=i<4?toe+(rise-toe)*dist[i]/ledge:rise+(dist[i]-ledge)*slope;
        if(dune>0){
            // Dry sand falls at 30–34 degrees. Only the thin root-bound
            // cap can hang steeply over the fan. Preserve total relief.
            double grade=tan(toRadians(30+4*patch(d,8,6983)));
            double lip=.38+.86*patch(d,3.7,415)+.15*noise(seed+8);
            double run=max(.4,(crest-lip-rise)/grade);
            double brow=ledge+run+.36*lip;
            for(int i=5;i<=10;i++){
                double u=i==5?.28:i==6?.67:1;
                double inland=i<=7?ledge+run*u:brow+(i==8?0:i==9?2:12);
                double z=i<=7?rise+run*grade*u:rise+run*grade+lip+.026*(inland-brow);
                dist[i]+=dune*(inland-dist[i]);
                height[i]+=dune*(z-height[i]);
            }
        }
    }
    double elevation(double distance){
        if(distance<ledge)return toe+(rise-toe)*distance/ledge;
        if(dune==0)return rise+(distance-ledge)*slope;
        // Ground the vegetation on exactly the same triangles as the sand.
        for(int i=5;i<dist.length;i++)if(distance<=dist[i]){
            double t=(distance-dist[i-1])/(dist[i]-dist[i-1]);
            return height[i-1]+t*(height[i]-height[i-1]);
        }
        return height[10];
    }
    // Fraction of the backshore painted as bare sand in MayBanks and the atlas.
    double sandCover(){return smooth(.08,.78,bar);}
    // Visual proxy for erosion, not an extra force on the boat. Compare
    // depth-integrated momentum per unit width (rho cancels). The outer
    // three hydraulic strips contribute with decreasing weight towards
    // midstream. A sheltered shoal breaks contact with the bank.
    private static double marginFlow(Flow f,int s,int side){
        double m=0,contact=1;
        for(int j=0;j<3;j++){
            double d=f.stripCenter(side<0?j:WaterFootprint.BANDS-1-j,s);
            double h=f.waterDepth(d,s);
            if(h<=0)break;
            double u=f.speed(d,s),v=f.drift(d,s);
            m+=contact*(j==0?.55:j==1?.30:.15)*h*(u*u+v*v);
            contact*=smooth(0,.25,h);
        }
        return m;
    }
    private static double cut(Flow f,int s,int side){
        double near=marginFlow(f,s,side),far=marginFlow(f,s,-side);
        // Nearly equal forces or two slow margins give two low banks.
        // Keep the sign while filtering so the opposing flows cancel
        // where the channel switches side instead of raising two faces.
        double contrast=(near-far)/max(.01,near+far);
        return signum(contrast)*smooth(.08,.48,max(near,far))*smooth(.05,.61,abs(contrast));
    }
    private static double cutBank(Flow f,int s,int side){
        int from=s-((int)f.origin()+s)%5;
        return max(0,soften(cut(f,from-5,side),cut(f,from,side),
                cut(f,from+5,side),cut(f,from+10,side),(s-from)*.2));
    }
    // Cubic B-spline on 5 m sections. A wet/dry cell changing state must
    // not flip an entire cliff in one metre. Use only for the backshore,
    // keeping the signed hydraulic bed at the water's edge untouched.
    static double soften(double a,double b,double c,double d,double t){
        double u=1-t;
        return (a*u*u*u+b*(4+t*t*(3*t-6))+c*(4+u*u*(3*u-6))+d*t*t*t)/6;
    }
    static double smooth(double l,double h,double x){
        double a=max(0,min(1,(x-l)/(h-l)));return a*a*(3-2*a);
    }
    private static double patch(double s,double size,int seed){
        double t=s/size;int k=(int)floor(t);
        double a=noise(seed+k);
        return a+smooth(0,1,t-k)*(noise(seed+k+1)-a);
    }
    private static double clampSigned(double x){return max(-1,min(1,x));}
}
