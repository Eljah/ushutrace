package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import static java.lang.Math.*;

/** Straight crossings over the curved survey. Chainages and pile fractions
 * from structures.csv, skew = downstream shift per metre across the river.
 * The deck, bank clearings and collision solver share the same pier centres. */
final class YushutBridge {
    enum Site {
        UPPER(20360,.20,.80,.32,.268,4.4,3.55),
        WOOD(36060,.25,.75,.30,.344,1.95,2.39),
        MOCHALISHCHE(98684.8,.23,.77,.85,-.013,4.35,4.1),
        RAIL(GeoRiver.RAIL,.21,.78,.65,.26,1.76,2.26),
        PAMASHTUR(119355,.20,.80,.55,-.018,5.15,4.55),
        PONTOON(132675,0,0,0,.311,.88,.36);

        final double at,left,right,radius,skew,half,z;
        Site(double at,double left,double right,double diameter,double skew,double half,double z){
            this.at=at;this.left=left;this.right=right;this.radius=diameter/2;
            this.skew=skew;this.half=half;this.z=z;
        }
    }
    static final Site[] SITES=Site.values();

    // Keep the embankment clear, including the submerged approach in May.
    static boolean onApproach(double metre,double across){
        for(Site site:SITES)if(abs(metre-site.at)<23&&
                abs(metre-site.at-site.skew*across)<site.half+.62)return true;
        return false;
    }

    // The low crossing predates the flood. Do not stretch its beams
    // as the wet edge migrates out into the alder woods on either side.
    static final double RAIL_BEAM=.56;
    final Site site;
    final double s,lo,hi;
    private final GeoRiver f;
    final double l,r;
    private final double e,n,de,dn,sn,cs,z,h;

    YushutBridge(GeoRiver river,Site site){
        f=river;this.site=site;s=site.at-f.origin();z=site.z;h=site.half;
        sn=sin(f.direction(s));cs=cos(f.direction(s));
        de=cs+site.skew*sn;dn=-sn+site.skew*cs;
        e=f.east(0,s);n=f.north(0,s);
        double a=f.left(s)+f.floodplain(-1,s),b=f.right(s)-f.floodplain(1,s);
        lo=a+site.left*(b-a);hi=a+site.right*(b-a);
        l=a-10;r=b+10;
    }
    double east(double d){return e+d*de;}
    double north(double d){return n+d*dn;}
    private double x(RiverView v,double d,double a,double z){return v.x(east(d)+a*sn,north(d)+a*cs,z);}
    private double y(RiverView v,double d,double a,double z){return v.y(east(d)+a*sn,north(d)+a*cs,z);}
    private double scale(RiverView v,double d,double a,double z){return v.k(east(d)+a*sn,north(d)+a*cs,z);}
    private void beam(RiverView v,double a,double d,double top,double u,double end,double w,int rgb,double opacity){
        double k=(scale(v,d,a,top)+scale(v,u,a,end))*.5;
        v.p.line(x(v,d,a,top),y(v,d,a,top),x(v,u,a,end),y(v,u,a,end),max(.55,k*w),rgb,opacity);
    }
    private void plane(RiverView v,double d,double u,double a,double b,double z,int rgb,double opacity){
        v.p.quad(x(v,d,a,z),y(v,d,a,z),x(v,u,a,z),y(v,u,a,z),
            x(v,u,b,z),y(v,u,b,z),x(v,d,b,z),y(v,d,b,z),rgb,opacity);
    }
    private void face(RiverView v,double a,double d,double u,double bottom,double top,int rgb,double opacity){
        v.p.quad(x(v,d,a,bottom),y(v,d,a,bottom),x(v,u,a,bottom),y(v,u,a,bottom),
            x(v,u,a,top),y(v,u,a,top),x(v,d,a,top),y(v,d,a,top),rgb,opacity);
    }
    private void pier(RiverView v,double d,double alpha){
        double k=scale(v,d,0,0),w=site.radius;
        int shadow=site==Site.WOOD?0x412b21:0x514c48;
        int light=site==Site.WOOD?0x996c47:site==Site.PAMASHTUR?0xe5dfce:0xaea28d;
        double top=z-(site==Site.RAIL?RAIL_BEAM:site==Site.WOOD?.42:.76);
        v.p.oval(x(v,d,0,0),y(v,d,0,0),k*(w+.21),k*(w+.1)*.54,0x231f1b,.56*alpha);
        v.p.oval(x(v,d,-w,0),y(v,d,-w,0),k*(w+.09),.08*k,0xffefcf,.68*alpha);
        face(v,0,d-w,d+w,0,top,shadow,alpha);
        face(v,0,d-.92*w,d+.27*w,.16,top,light,alpha);
        face(v,0,d-.75*w,d-.50*w,.26,top,0xffefce,.42*alpha);
        face(v,0,d-w,d+w,0,.31,0x493729,.60*alpha);
        double cap=w+.48;
        face(v,0,d-cap,d+cap,top-.31,top,shadow,alpha);
        face(v,0,d-cap,d+cap,top-.25,top-.04,light,alpha);
        if(site==Site.WOOD){
            beam(v,0,d-w,top-.84,d-cap,top-.13,.13,shadow,alpha);
            beam(v,0,d+w,top-.84,d+cap,top-.13,.13,shadow,alpha);
        }
    }

    private void road(RiverView v,double alpha){
        boolean newDeck=site==Site.PAMASHTUR;
        int fascia=newDeck?0xebe8dd:0xb2aa99,rail=newDeck?0xf1efe1:0x9ba8a4;
        for(int side=1;side>=-1;side-=2){
            double a=side*h;
            if(side<0){
                plane(v,l,r,-h,h,z,newDeck?0x585853:0x807b6e,alpha);
                plane(v,l,r,-h*.61,h*.61,z,newDeck?0x676764:0x918b7e,alpha);
                if(newDeck)for(double d=l+.7;d<r-2;d+=5.4)plane(v,d,d+2,-.069,.069,z+.01,0xffefcf,alpha);
                for(int j=-1;j<=1;j+=2){
                    if(newDeck)beam(v,j*(h-1.24),l,z,r,z,.11,0xfff6dc,alpha);
                    plane(v,l,r,j*(h-.98),j*h,z+.08,fascia,alpha);
                }
                face(v,a,l,r,z-.77,z-.26,0x524d45,alpha);
                face(v,a,l,r,z-.44,z+.08,fascia,alpha);
                beam(v,a,l,z+.08,r,z+.08,.065,0xfffce5,alpha);
                for(double d=l+3.1;d<r;d+=3.1)
                    beam(v,a,d,z-.42,d,z,.035,0x514940,.56*alpha);
            }
            // Outside pedestrian railing and separate corrugated crash barrier.
            if(site!=Site.UPPER)for(double d=l;d<r;d+=2.4){
                beam(v,a,d,z,d,z+1.07,.097,rail,alpha);
                for(int i=1;i<=5&&d+i*.4<r;i++)
                    beam(v,a,d+i*.4,z+.18,d+i*.4,z+1.04,.032,rail,.82*alpha);
            }
            if(site!=Site.UPPER){
                beam(v,a,l,z+1.07,r,z+1.07,.085,rail,alpha);
                beam(v,a,l,z+.18,r,z+.18,.052,rail,alpha);
            }
            double guard=a-side*.94;
            face(v,guard,l,r,z+.42,z+.72,0x767d7a,alpha);
            beam(v,guard,l,z+.70,r,z+.70,.13,0xd5d8cd,alpha);
            for(double d=l;d<r;d+=3.6){
                beam(v,guard,d,z,d,z+.69,.11,rail,alpha);
                beam(v,guard,d,z+.58,d+.13,z+.58,.12,0xb74832,alpha);
            }
        }
    }

    private void timber(RiverView v,double alpha){
        for(int side=1;side>=-1;side-=2){
            double a=h*side*.76;
            if(side<0){
                plane(v,l,r,-h,h,z-.09,0x40332a,alpha);
                double pitch=.27;
                for(double d=l;d<r;d+=pitch){
                    double q=RiverView.noise((int)(d*91));
                    double extent=h+.09*(q-.5);
                    plane(v,d,d+pitch*.94,-extent,extent,z,
                            Paint.mix(0x6d5139,0xad8861,q),alpha);
                    face(v,-extent,d,d+pitch*.94,z-.14,z,0x4a3024,alpha);
                }
                plane(v,l,r,-h,h,z+.01,0xc09b73,.51*alpha);
                for(int j=-1;j<=1;j+=2)plane(v,l,r,j*.55,j*.99,z+.02,0x594936,.29*alpha);
            }
            beam(v,a,l,z-.28,r,z-.28,.31,0x513627,alpha);
            for(double d=l;d<r;d+=2.3)beam(v,a,d,z,d,z+.72,.10,0x815d42,alpha);
            beam(v,a,l,z+.71,r,z+.71,.13,0xb78c5b,alpha);
        }
    }

    // Three bare precast spans. The slab joints are above the supports.
    // Darken the recessed web, light the overhang and weather the concrete.
    private void concreteSpan(RiverView v,double left,double right,int seed,double alpha){
        double a=left+.025,b=right-.025;
        double foot=z-RAIL_BEAM;
        face(v,-h+.24,a,b,foot,z-.13,0x5c5b52,alpha);
        face(v,-h+.24,a+.05,b-.05,foot+.045,z-.25,0x979383,alpha);
        face(v,-h+.14,a,b,foot,foot+.095,0x767464,alpha);
        face(v,-h,a,b,z-.24,z,0xb0ab9e,alpha);
        beam(v,-h,a,z-.225,b,z-.225,.035,0x56534c,.75*alpha);
        for(int k=0;k<18;k++){
            int id=seed+97*k;
            double u=a+.18+(b-a-.4)*RiverView.noise(id);
            double t=RiverView.noise(id+5);
            face(v,-h,u,u+.024+.14*t,z-.025-.17*t,z,0x494432,.29*alpha);
        }
        for(int k=0;k<4;k++){
            double off=h*(.5*k-1);
            int stone=Paint.mix(0xaaa699,0xd7d0ba,RiverView.noise(seed+903*k));
            plane(v,a,b,off,off+h*.5,z,stone,alpha);
            beam(v,off,a,z,b,z,.028,0x59594c,.66*alpha);
        }
        for(int k=0;k<34;k++){
            int id=seed+277*k;
            double u=a+.1+(b-a-.6)*RiverView.noise(id);
            double t=2*(h-.17)*(RiverView.noise(id+4)-.5);
            plane(v,u,u+.05+.42*RiverView.noise(id+7),t,t+.025+.12*RiverView.noise(id+9),
                    z+.004,0x756e58,.28*alpha);
        }
        beam(v,-h,a,z,b,z,.055,0xf0e4c8,.92*alpha);
        beam(v,h,a,z,b,z,.045,0xe8dcc0,.83*alpha);
    }

    private void concrete(RiverView v,double alpha){
        // Gravel approaches continue through the flooded woods. A narrow
        // sloping apron meets each end, not another row of floating spans.
        for(int side=-1;side<=1;side+=2){
            double a=side<0?l:r;
            double b=(side<0?f.left(s):f.right(s))+side*11;
            face(v,-h,a,b,0,z,0x675e4f,alpha);
            face(v,-h,a,b,.41,z,0x998266,alpha);
            plane(v,a,b,-h,h,z,0xa7987e,alpha);
            face(v,-h,a-side*.16,a+side*.3,0,z,0x777469,alpha);
        }
        concreteSpan(v,l,lo,113,alpha);
        concreteSpan(v,lo,hi,379,alpha);
        concreteSpan(v,hi,r,717,alpha);
    }

    // Open for the spring run. No fictional stationary piles in the water.
    private void pontoon(RiverView v,double alpha){
        for(int side=-1;side<=1;side+=2){
            double bank=side<0?f.left(s):f.right(s);
            for(int i=0;i<5;i++){
                double d=bank+side*(i*1.05-.18),u=d+side;
                face(v,-h,d,u,0,z,0x495549,alpha);
                plane(v,d,u,-h,h,z,0xb58c62,alpha);
                beam(v,h,d,z,u,z,.09,0xd9bb8d,alpha);
                beam(v,-h,d,z,d,z+.69,.09,0x624836,alpha);
                beam(v,-h,d,z+.69,u,z+.69,.053,0x644634,alpha);
            }
        }
    }

    // A high parapet on the near edge projects across the hull even
    // after the stern has cleared the deck. Switch passes while the deck
    // is still faded, before the left-bank launch below Mochalishche.
    boolean foreground(double station){
        double ahead=s-station;
        return ahead<h+1.8&&ahead> -h-3;
    }

    void draw(RiverView v,boolean front){
        double ahead=s-v.race.station;
        if(ahead>85||ahead< -18||front!=foreground(v.race.station))return;
        if(ahead>24&&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,0,s))return;
        double fade=1-BankProfile.smooth(65,85,ahead);
        if(site==Site.PONTOON){pontoon(v,fade);return;}
        // Keep the two feet readable during transit and fade the deck over the crew.
        double alpha=fade*(.19+.81*BankProfile.smooth(h+.6,h+6.6,abs(ahead)));
        plane(v,f.left(s),f.right(s),-h,h,0,0x211d20,.32*fade);
        pier(v,lo,fade);pier(v,hi,fade);
        if(site==Site.RAIL)concrete(v,alpha);
        else if(site==Site.WOOD)timber(v,alpha);
        else road(v,alpha);
    }
}
