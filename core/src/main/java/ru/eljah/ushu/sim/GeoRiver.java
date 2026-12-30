package ru.eljah.ushu.sim;

import static java.lang.Math.*;

/** One shared georeferenced axis. Dynamics use metres east/north of a fixed launch.
 * Angles are clockwise from north. Only the active hydraulic rows are unpacked. */
public final class GeoRiver implements Flow {
    // First 5 m survey row with room to cast off and swing below the
    // downstream edge of the road bridge (98 684.8 m, deck half-width 4.35 m).
    public static final int START=98695;
    public static final int EPOCH=144;
    private static final int M=17, STEP=5, PAD=5, ROWS=PAD+131, HEADER=20, RECORD=28+6*M;
    // USH3 omits the final, fractional chainage. Valley clips its last sample
    // to the end of the source polyline (hydro/data/osm.csv).
    public static final double MOUTH=140252.818, FINISH=149434.138;
    // In the combined survey the last partial interval of the Yushut
    // is replaced by a full interval across the mouth. Ilet row 0 is 140255 m.
    private static final int JOIN=(int)(MOUTH/STEP)+1, LAST=(int)(FINISH/STEP)+1;

    private static final class Axis {
        private static final int SPAN=15;
        final byte[] data,ilet;
        final int size;
        final double length;
        final double[] e,n,w,l,r,sn,cs,leftToe,rightToe;
        final int[] starts;
        final int available;

        Axis(byte[] a,byte[] extension){
            data=a;
            ilet=extension;
            size=ilet==null?i32(a,4):LAST+1;
            length=ilet!=null?FINISH:size==JOIN+1?MOUTH:(size-1)*STEP;
            e=new double[size]; n=new double[size]; w=new double[size];
            l=new double[size]; r=new double[size];
            leftToe=new double[size]; rightToe=new double[size];
            sn=new double[size];cs=new double[size];
            starts=new int[size];
            int run=0,count=0;
            for(int i=0;i<size;i++){
                byte[] bytes=source(i);
                int k=record(i);
                boolean edge=i==0||i==size-1;
                e[i]=f32(bytes,k);n[i]=f32(bytes,k+4);
                w[i]=f32(bytes,k+8);l[i]=f32(bytes,k+12);r[i]=f32(bytes,k+16);
                leftToe[i]=f32(bytes,k+20);rightToe[i]=f32(bytes,k+24);
                if((ilet!=null||!edge)&&w[i]+leftToe[i]+rightToe[i]>=4)run++;else run=0;
                if(ilet==null){
                    if(run>=ROWS)starts[count++]=i-ROWS+1+PAD;
                }else if(run>=3)starts[count++]=i-1; // A launch needs the bow and stern, not a 600 m heat.
            }
            available=count;
            if(available==0)throw new IllegalArgumentException("No navigable reach");
            smooth(e);smooth(n);
            for(int i=0;i<size;i++){
                int a0=max(0,i-2),a1=min(size-1,i+2);
                double dx=e[a1]-e[a0],dy=n[a1]-n[a0],norm=sqrt(dx*dx+dy*dy);
                if(norm<.001)throw new IllegalArgumentException("Zero length tangent");
                sn[i]=dx/norm;cs[i]=dy/norm;
            }
            // Repair only neighbourhoods of actual folds. A whole-axis solve
            // would also move already valid bends subject to the extra safety
            // margins. Merge overlapping neighbourhoods before any repair.
            final int margin=5*SPAN;
            int lo=-1,hi=-1;
            for(int i=0;i<size-1;i++){
                double dx=e[i+1]-e[i],dy=n[i+1]-n[i];
                double advance=min(dx*sn[i]+dy*cs[i],dx*sn[i+1]+dy*cs[i+1]);
                if(advance>insideSweep(i))continue;
                int start=max(0,i-margin);
                if(lo<0||start>hi){
                    if(lo>=0)unfold(lo,hi);
                    lo=start;
                }
                hi=min(size-1,i+1+margin);
            }
            if(lo>=0)unfold(lo,hi);
        }

        // A single smoothing pass across both files. The last interval
        // has a non-uniform length, so leave its endpoints unchanged.
        private void smooth(double[] a){
            double previous=a[0];
            for(int i=1;i<size-2;i++){
                double v=a[i];
                a[i]=(previous+2*v+a[i+1])*.25;
                previous=v;
            }
        }
        byte[] source(int i){return ilet!=null&&i>=JOIN?ilet:data;}
        int record(int i){return HEADER+(ilet!=null&&i>=JOIN?i-JOIN:i)*RECORD;}

        int choose(double s){
            if(ilet!=null&&s==0)return 0;
            if(!(s>=0&&s<=1e6))s=START;
            int lo=0,hi=available-1;
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(starts[mid]*STEP<s)lo=mid+1;
                else hi=mid;
            }
            if(lo>0&&s-starts[lo-1]*STEP<=starts[lo]*STEP-s)lo--;
            return starts[lo];
        }

        // For the interpolated tangent T, the Jacobian of (station, offset)
        // changes sign if the inside edge sweeps back faster than the axis
        // advances. In unnormalised coordinates the rotation term is bounded
        // by halfWidth * |sin(turn)| / min|T| = halfWidth * |T1-T0|.
        private double insideSweep(int i){
            double ds=sn[i+1]-sn[i],dc=cs[i+1]-cs[i];
            double[] toe=sn[i+1]*cs[i]-cs[i+1]*sn[i]>0?rightToe:leftToe;
            double edge=max(.5*w[i]+toe[i],.5*w[i+1]+toe[i+1]);
            return edge*sqrt(ds*ds+dc*dc);
        }

        /** Open folded bends in the game mesh once, before placing any timber,
         * banks or boats. Atlas chainage, widths and all hydraulic cells stay fixed. */
        private void unfold(int lo,int hi){
            // Distribute excessive turns over neighbouring rows. Use the short
            // arc through south, leaving the entry and exit bearings unchanged.
            final double limit=toRadians(24);
            for(int pass=0;pass<80;pass++){
                boolean changed=false;
                for(int i=lo;i<hi;i++){
                    double turn=atan2(sn[i+1]*cs[i]-cs[i+1]*sn[i],sn[i]*sn[i+1]+cs[i]*cs[i+1]);
                    double share=.5*(turn-max(-limit,min(limit,turn)));
                    if(abs(share)<1e-7)continue;
                    double a=atan2(sn[i],cs[i])+share,b=atan2(sn[i+1],cs[i+1])-share;
                    sn[i]=sin(a);cs[i]=cos(a);sn[i+1]=sin(b);cs[i+1]=cos(b);
                    changed=true;
                }
                if(!changed)break;
            }
            // Keep a margin on the inner bank and limit sideways shear. The
            // two 45-degree projections require forward - |sideways| to exceed
            // the sweep even at the endpoints of the interpolated tangent.
            int count=2*(hi-lo);
            double[] ux=new double[count],uy=new double[count],target=new double[hi-lo],dual=new double[count];
            for(int i=lo;i<hi;i++){
                double x=sn[i]+sn[i+1],y=cs[i]+cs[i+1],scale=1/sqrt(2*(x*x+y*y));
                int j=i-lo;
                ux[2*j]=(x+y)*scale;uy[2*j]=(y-x)*scale;
                ux[2*j+1]=(x-y)*scale;uy[2*j+1]=(y+x)*scale;
                target[j]=2*scale*(insideSweep(i)+.85);
            }
            // Dual coordinate projection. A quadratic falloff spreads each
            // correction over the adjacent banks without moving distant rows.
            for(int pass=0;pass<64;pass++){
                boolean changed=false;
                for(int k=0;k<count;k++){
                    int i=lo+k/2;
                    double gap=ux[k]*(e[i+1]-e[i])+uy[k]*(n[i+1]-n[i]);
                    double add=max(-dual[k],(target[k/2]-gap)*.5);
                    if(abs(add)<1e-7)continue;
                    dual[k]+=add;
                    changed=true;
                    for(int j=0;j<SPAN;j++){
                        double t=1-(double)j/SPAN,v=add*t*t;
                        int a=i-j,b=i+1+j;
                        if(a>=lo){e[a]-=v*ux[k];n[a]-=v*uy[k];}
                        if(b<=hi){e[b]+=v*ux[k];n[b]+=v*uy[k];}
                    }
                }
                if(!changed)break;
            }
        }
    }

    // The game supplies the same immutable map byte array for all starts.
    // Keep just its latest axis. Each open race owns its sampling state.
    private static Axis cached;
    private static void validate(byte[] a){
        if(a==null || a.length<HEADER || i32(a,0)!=0x55534833 || i32(a,8)!=M || i32(a,12)!=STEP ||
            i32(a,16)!=EPOCH || i32(a,4)<ROWS+2 || a.length!=HEADER+(long)i32(a,4)*RECORD)
            throw new IllegalArgumentException("Bad USH3 survey");
    }
    private static synchronized Axis axis(byte[] a,byte[] ilet){
        validate(a);
        if(ilet!=null){
            validate(ilet);
            if(i32(a,4)!=JOIN+1||i32(ilet,4)!=LAST+1-JOIN)
                throw new IllegalArgumentException("Wrong USH3 confluence");
        }
        if(cached==null||cached.data!=a||cached.ilet!=ilet)cached=new Axis(a,ilet);
        return cached;
    }

    private final Axis axis;
    private final int first,origin,lo,hi;
    private final double baseE,baseN,lastStation;
    public final IletInlet inlet;
    private final boolean journey;
    private double ref,lastEast=Double.NaN,lastNorth,u,v,h,elevation;

    public GeoRiver(byte[] a,double wanted){this(a,null,wanted,false);}

    /** A continuous reach in one metric frame, including the river behind the launch. */
    public static GeoRiver journey(byte[] a,double wanted){return new GeoRiver(a,null,wanted,true);}
    /** Full survey through the confluence to the A-295 bridge. Zero retains
     * the source as the coordinate origin, even in unnavigable headwaters. */
    public static GeoRiver journey(byte[] map,byte[] ilet,double wanted){
        return new GeoRiver(map,ilet,wanted,true);
    }
    private GeoRiver(byte[] a,byte[] ilet,double wanted,boolean journey){
        axis=axis(a,ilet);
        this.journey=journey;
        first=axis.choose(wanted);
        origin=first*STEP;
        baseE=f32(axis.source(first),axis.record(first));
        baseN=f32(axis.source(first),axis.record(first)+4);
        lo=journey?0:first-PAD;
        hi=journey?axis.size-1:first-PAD+ROWS-1;
        lastStation=journey?axis.length-origin:(hi-first)*STEP;
        inlet=ilet==null?null:new IletInlet(this);
    }
    public boolean isJourney(){return journey;}
    public boolean hasIlet(){return axis.ilet!=null;}
    public boolean onIlet(double s){return hasIlet()&&origin+s>=MOUTH;}
    public double remaining(){return axis.length-origin;}

    // A distance-driven scenario, not a second hydraulic solution. The survey
    // mean here is area-weighted over the whole Mochalishche–mouth route.
    // As in PointBar, the reference depth at low water is 70% of the peak.
    private static final double MEAN=1.462, LOW=-.180, PEAK=(MEAN+LOW)/.70-MEAN;
    public static final double RAIL=99969.2;
    private static final double FALL=(START+MOUTH)*.5, RECESSION=6*1400;
    public int journeyDay(double s){
        return origin+s<FALL?1:origin+s<FALL+RECESSION?2:3;
    }
    public double stageRise(double s){
        if(!journey)return 0;
        // The Ilet survey already describes day 3. In the one mixed
        // interval only the upstream row contributes a stage correction.
        if(axis.ilet!=null&&origin+s>(JOIN-1)*STEP)
            return LOW*max(0,(JOIN*STEP-origin-s)/STEP);
        double t=(origin+s-FALL)/RECESSION;
        return t<=0?PEAK:t>=1?LOW:PEAK+(LOW-PEAK)*t;
    }
    // May high-water scenario on the straight reach. The left floodplain
    // is lower in the DEM. Run-out is measured from the old waterline, so
    // widening it cannot displace the 17 cells, bridge or navigation axis.
    public static final int FOREST_RADIUS=130;
    public double floodplain(int side,double s){
        if(!journey)return 0;
        double d=abs(origin+s-RAIL);
        if(d>=FOREST_RADIUS)return 0;
        double a=min(1,(FOREST_RADIUS-d)/(FOREST_RADIUS-14));
        return a*a*(3-2*a)*(side<0?36:22);
    }

    private static int i16(byte[] a,int k){return (a[k]&255)|(a[k+1]<<8);}
    private static int i32(byte[] a,int k){return (i16(a,k)&65535)|(i16(a,k+2)<<16);}
    private static double f32(byte[] a,int k){return Float.intBitsToFloat(i32(a,k));}

    private double row(double s){
        if(journey&&s>(hi-first-1)*STEP){
            double last=(hi-first-1)*STEP;
            return hi-1+min(1,(s-last)/(lastStation-last));
        }
        return max(lo,min(hi,first+s/STEP));
    }
    private double interp(double[] a,double s){
        double t=row(s);int i=min(hi-1,(int)t);
        return a[i]+(t-i)*(a[i+1]-a[i]);
    }
    // End caps extend the last tangent for the bow, stern and camera only.
    // Depth and current retain the values of the last surveyed profile.
    private double eastAxis(double s){
        if(journey&&s>lastStation)return axis.e[hi]-baseE+(s-lastStation)*axis.sn[hi];
        if(journey&&s< -origin)return axis.e[0]-baseE+(s+origin)*axis.sn[0];
        return interp(axis.e,s)-baseE;
    }
    private double northAxis(double s){
        if(journey&&s>lastStation)return axis.n[hi]-baseN+(s-lastStation)*axis.cs[hi];
        if(journey&&s< -origin)return axis.n[0]-baseN+(s+origin)*axis.cs[0];
        return interp(axis.n,s)-baseN;
    }
    public double origin(){return origin;}
    public double distance(double s){return s;}
    // The axis of the game mesh stays at d=0. Only the two outer strips take up bank retreat.
    public double center(double s){return .5*(interp(axis.rightToe,s)-interp(axis.leftToe,s));}
    public double width(double s){return right(s)-left(s);}
    public double left(double s){return -.5*interp(axis.w,s)-interp(axis.leftToe,s)-floodplain(-1,s);}
    public double right(double s){return .5*interp(axis.w,s)+interp(axis.rightToe,s)+floodplain(1,s);}
    public double stripCenter(int band,double s){
        double x=(band-M/2)*interp(axis.w,s)/M;
        if(band==0)return x-.5*interp(axis.leftToe,s);
        if(band==M-1)return x+.5*interp(axis.rightToe,s);
        return x;
    }
    /** One-based strip index used by the atlas URL. */
    public int atlasStrip(double d,double s){
        return 1+max(0,min(M-1,(int)((d/interp(axis.w,s)+.5)*M)));
    }
    public double relief(int side,double s){return interp(side<0?axis.l:axis.r,s);}
    public double direction(double s){return atan2(interp(axis.sn,s),interp(axis.cs,s));}
    public double east(double d,double s){return eastAxis(s)+d*cos(direction(s));}
    public double north(double d,double s){return northAxis(s)-d*sin(direction(s));}
    public double offset(double x,double y,double s){
        double t=direction(s);
        return (x-eastAxis(s))*cos(t)-(y-northAxis(s))*sin(t);
    }
    /** Limit projection to nearby segments so a neighbouring loop cannot advance the race. */
    public double station(double x,double y,double reference){
        int k=(int)row(reference);
        double[] e=axis.e,n=axis.n,sn=axis.sn,cs=axis.cs;
        if(journey&&k+2>=hi-1){
            double beyond=(x-(e[hi]-baseE))*sn[hi]+(y-(n[hi]-baseN))*cs[hi];
            if(beyond>=0)return lastStation+beyond;
        }
        if(journey&&k<=2){
            double before=(x-(e[0]-baseE))*sn[0]+(y-(n[0]-baseN))*cs[0];
            if(before<=0)return -origin+before;
        }
        double minD=Double.MAX_VALUE,result=reference;
        boolean bracketed=false;
        for(int i=max(lo,k-2);i<=min(hi-1,k+2);i++){
            double a=x-(e[i]-baseE),b=y-(n[i]-baseN),dx=e[i+1]-e[i],dy=n[i+1]-n[i];
            // Invert the interpolated cross sections used by east()/north(). A
            // perpendicular to the polyline alone samples the wrong row on bends.
            double start=a*sn[i]+b*cs[i],end=(a-dx)*sn[i+1]+(b-dy)*cs[i+1],f;
            if((start>=0 && end<=0)||abs(start)<1e-9||abs(end)<1e-9){
                if(!bracketed){minD=Double.MAX_VALUE;bracketed=true;}
                // Along-track projection at f is start+(end-start)*f+q*f*(1-f).
                double q=dx*(sn[i+1]-sn[i])+dy*(cs[i+1]-cs[i]);
                double slope=start-end-q;
                f=abs(start)<1e-9?0:abs(end)<1e-9?1:
                    2*start/(slope+sqrt(max(0,slope*slope+4*q*start)));
                if(!(f>=0&&f<=1))f=max(0,min(1,start/(start-end)));
            }else{
                if(bracketed)continue;
                f=max(0,min(1,(a*dx+b*dy)/max(.000001,dx*dx+dy*dy)));
            }
            a-=f*dx;b-=f*dy;
            // Where neighbouring sections cross, favour continuity along this reach.
            double s=(i-first)*STEP+f*(journey&&i==hi-1?lastStation-(i-first)*STEP:STEP);
            double delta=s-reference;
            double d=bracketed?delta*delta:a*a+b*b;
            if(d<minD){minD=d;result=s;}
        }
        return result;
    }
    public void locate(double s){ref=s;lastEast=Double.NaN;}
    // The atlas stores cell centres. Coordinates -0.5 and M-0.5 are the
    // shorelines. Retreat enlarges the outer cell, including its wet margin.
    private double column(double d,double s){
        double width=interp(axis.w,s),pitch=width/M;
        double c=M/2+d/pitch;
        if(c<1){
            double toe=interp(axis.leftToe,s);
            double edge=(d-(-.5*width-toe))/(pitch+toe)-.5;
            return edge<0?edge:1+(c-1)*pitch/(pitch+.5*toe);
        }
        if(c>M-2){
            double toe=interp(axis.rightToe,s);
            double edge=(.5*width+toe-d)/(pitch+toe)-.5;
            return edge<0?M-1-edge:M-2+(c-(M-2))*pitch/(pitch+.5*toe);
        }
        return c;
    }
    // A direct-mapped ring for nearby hydraulic rows, 6.4 KiB per race.
    private static final int CACHE=16, STRIDE=3*M;
    private final int[] tags=new int[CACHE];
    private final double[] field=new double[CACHE*STRIDE];
    private int cells(int row){
        int slot=row&(CACHE-1),offset=slot*STRIDE;
        if(tags[slot]!=row+1){
            byte[] bytes=axis.source(row);
            int k=axis.record(row)+28;
            for(int j=0;j<M;j++,k+=6){
                int cell=offset+j*3,depth=i16(bytes,k);
                if(depth<=0){
                    // Ilet uses signed millimetres for newly exposed sand.
                    // Exact zero is reserved for the permanent OSM islands.
                    field[cell]=depth<0?depth*.001:bytes==axis.ilet?-islandHeight(row,j):-ExposedBed.height(row*M+j);
                    field[cell+1]=field[cell+2]=0;
                }else{
                    field[cell]=depth*.001;
                    field[cell+1]=i16(bytes,k+2)*.001;
                    field[cell+2]=i16(bytes,k+4)*.001;
                }
            }
            tags[slot]=row+1;
        }
        return offset;
    }

    /** Permanent land may carry bushes. Freshly emerged sand stays bare. */
    public boolean islandAt(double d,double s){
        if(!onIlet(s))return false;
        int i=max(JOIN,(int)(row(s)+.5)),j=(int)floor(column(d,s)+.5);
        return j>=0&&j<M&&i16(axis.ilet,axis.record(i)+28+6*j)==0;
    }

    /** Dry intervals [start,end] on the Ilet mini-map, as fractions of
     * the section from port to starboard. At most M+1 entries. Intersect
     * the signed bed with the surface, preserving the narrow island arms. */
    public int iletStrands(double s,double[] spans){
        if(!onIlet(s)||s>lastStation)return 0;
        double t=row(s);
        int i=min(hi-1,(int)t),a=cells(i),b=cells(i+1),n=0;
        double prev=0;
        for(int j=0;j<M;j++,a+=3,b+=3){
            double h=field[a]+(t-i)*(field[b]-field[a]);
            if(j==0){
                if(h<=0)spans[n++]=0;
            }else if((h<=0)!=(prev<=0)){
                spans[n++]=(j-.5+prev/(prev-h))/M;
            }
            prev=h;
        }
        if(prev<=0)spans[n++]=1;
        return n;
    }

    // Dry Ilet polygons have no surveyed elevation. Give the edge a low
    // lip and raise the interior according to nearby land in the 3x3 stencil.
    private double islandHeight(int i,int j){
        int dry=0;
        for(int r=max(JOIN,i-1);r<=min(axis.size-1,i+1);r++){
            int k=axis.record(r)+28;
            for(int b=max(0,j-1);b<=min(M-1,j+1);b++)
                if(i16(axis.ilet,k+b*6)==0)dry++;
        }
        return .12+.07*(dry-1);
    }

    private double channel(double c,double t,int component){
        // Linear reconstruction to dry sand and stationary water at either
        // bank. Preserve every atlas cell centre and both velocity components.
        double scale=1;
        if(c<0){scale=1+2*c;c=0;}
        else if(c>M-1){scale=1-2*(c-(M-1));c=M-1;}
        if(scale< -1e-9)return 0;
        int i=min(hi-1,(int)t),j=min(M-2,(int)c),k=cells(i)+j*3+component;
        double y0=field[k]+(c-j)*(field[k+3]-field[k]);
        k=cells(i+1)+j*3+component;
        double y1=field[k]+(c-j)*(field[k+3]-field[k]);
        double value=y0+(y1-y0)*(t-i);
        // A dry half-cell joins the shore at its own height. Wet cells
        // and both velocity components still approach zero at either bank.
        return component==0&&value<0?value:value*max(0,scale);
    }
    /** Signed depth relative to the local stage. The extra water tapers to
     * zero against the bank, or drains across the low terrace in the woods. */
    private double depthAt(double d,double s,double c,double t){
        double base=channel(c,t,0);
        if(!journey)return base;
        double rise=stageRise(s);
        if(c>=0&&c<=M-1)return base+rise;
        int side=c<0?-1:1;
        double fringe=floodplain(side,s);
        // Taper the depth at the old bank as the flood fringe narrows.
        // Otherwise a millimetre of flooded ground opens a full-height step.
        double flooded=min(1,fringe/.60);
        if(fringe>0){
            double toEdge=side<0?d-left(s):right(s)-d;
            if(toEdge<fringe)return max(0,toEdge)*rise*flooded/fringe;
        }
        // A falling surface exposes a wedge of the existing bed. At high
        // water, outside the flooded reach, the two outer half-cells keep
        // their shorelines and steepen as the water level rises.
        double f=c<0?1+2*c:1-2*(c-(M-1));
        if(f< -1e-9)return 0;
        if(rise<=0)return base+rise;
        if(base<0)return min(0,base+rise)+max(0,base+rise)*max(0,f);
        return base+rise*(flooded+(1-flooded)*max(0,f));
    }
    /** Contiguous exposed beach, including the fraction between the last
     * dry and the first wet centre. Ignore thin margins on steep banks. */
    public double exposedWidth(int side,double s){
        if(!journey)return 0;
        double edge=side<0?left(s):right(s),z=bed(edge,s);
        if(z<=0)return 0;
        double prev=edge;
        // The low channel on the Ilet can be entirely on one side of
        // the axis. Follow the connected beach up to the first wet strip.
        int limit=onIlet(s)?M:M/2;
        for(int i=0;i<limit;i++){
            double d=stripCenter(side<0?i:M-1-i,s);
            double next=bed(d,s);
            if(next<0){
                double span=abs(prev-edge)+abs(d-prev)*z/(z-next);
                if(i==0&&(span<.25||side*sin(direction(s+15)-direction(s-15))<.10))return 0;
                return span;
            }
            prev=d;z=next;
        }
        return abs(prev-edge);
    }
    public double bed(double d,double s){return -depthAt(d,s,column(d,s),row(s));}
    public double waterDepth(double d,double s){return max(0,-bed(d,s));}
    // Positive contribution of emerged sand and islands to a mixed section.
    private double dryHeight(int i,int j,double x){
        int k=cells(i)+3*j;
        return (1-x)*max(0,-field[k])+x*max(0,-field[k+3]);
    }
    // Unlike the stage adjustment on the Yushut, the Ilet velocities are
    // already solved at the playable stage, including shallow wet cells.
    // Along a wet/dry edge the velocity must vanish at the interpolated
    // waterline, not at the dry cell centre a few metres further inland.
    private double iletVelocity(double c,double t,int component,double depth){
        double u=channel(c,t,component);
        if(u==0)return 0;
        double x=max(0,min(M-1,c));
        int i=min(hi-1,(int)t),j=min(M-2,(int)x);
        double a=dryHeight(i,j,x-j),b=dryHeight(i+1,j,x-j);
        double above=(a+(t-i)*(b-a))*max(0,1-2*abs(c-x));
        return u*depth/(depth+above);
    }
    // Shallow sheet flow on the wooded terrace, attenuated by stems and litter.
    // A streamline follows the opening/closing of the floodplain at constant
    // fractional offset. Interpolate across the original outer half-cell.
    private double velocity(double c,double t,int component,double s,double d,double depth){
        if(depth<=0)return 0;
        if(!journey)return channel(c,t,component);
        if(onIlet(s))return iletVelocity(c,t,component,depth);
        if(c<0||c>M-1){
            int side=c<0?-1:1;
            double fringe=floodplain(side,s);
            if(fringe>0){
                double shore=side<0?d-left(s):right(s)-d;
                double a=min(1,max(0,shore/fringe));
                double wet=a*.34*min(1,fringe/.60);
                double f=max(0,c<0?1+2*c:1-2*(c-(M-1)));
                int edge=side<0?0:M-1;
                double speed=channel(edge,t,component)*(wet+(1-wet)*f);
                if(component==2&&a<1){
                    double slope=.5*(floodplain(side,s+1)-floodplain(side,s-1));
                    speed+=side*(1-a)*slope*wet*channel(edge,t,1);
                }
                return speed;
            }
        }
        return channel(c,t,component)*min(1,depth/.20);
    }
    private double current(double d,double s,int component){
        double c=column(d,s),t=row(s);
        return velocity(c,t,component,s,d,depthAt(d,s,c,t));
    }
    public double speed(double d,double s){return current(d,s,1);}
    public double drift(double d,double s){return current(d,s,2);}
    private void sample(double x,double y){
        if(x==lastEast&&y==lastNorth)return;
        sampleSection(x,y,station(x,y,ref));
    }
    // A pontoon needs both bank clearance and local flow. Reuse its station
    // only when it came from the same reach hint as depth(), vx() and vy().
    double pontoonOffset(double x,double y,double s,double hint){
        return hint==ref?sampleSection(x,y,s):offset(x,y,s);
    }
    private double sampleSection(double x,double y,double s){
        lastEast=x;lastNorth=y;
        double t=direction(s),east=sin(t),north=cos(t);
        double d=(x-eastAxis(s))*north-(y-northAxis(s))*east;
        double c=column(d,s),y0=row(s);
        elevation=-depthAt(d,s,c,y0);
        h=max(0,-elevation);
        double along=velocity(c,y0,1,s,d,h),cross=velocity(c,y0,2,s,d,h);
        u=h>1e-9?east*along+north*cross:0;
        v=h>1e-9?north*along-east*cross:0;
        // Blend over the last half-cell. In the opening the nominal port
        // boundary is an inner seam, not a dry bank across the incoming flow.
        if(c<0&&inlet!=null&&abs(origin+s-MOUTH)<135){
            double depth=IletInlet.depth(inlet.inset(x,y));
            if(depth>0){
                double blend=min(1,-2*c);
                h+=(depth-h)*blend;
                elevation=-h;
                u*=1-blend;
                v+=(-IletInlet.speed(depth)-v)*blend;
            }
        }
        return d;
    }
    public double vx(double x,double y){sample(x,y);return u;}
    public double vy(double x,double y){sample(x,y);return v;}
    public double depth(double x,double y){sample(x,y);return h;}
    // Outside the water, bed contact still needs the island's elevation.
    double signedDepth(double x,double y){
        sample(x,y);
        return -elevation;
    }
}
