package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static java.lang.Math.*;

/** Deterministic, event-based transport of loose large wood. Runs before shipping.
 * Coordinates and lengths are EN metres. Seconds are used inside each release. */
public final class FloodBake {
    private static final double DT=.125, LIMIT=3600;
    private static final int BED=1, JAM=2;
    private final GeoRiver f;
    private final TreeGap[] gaps;
    private final double peak;
    private final Random random=new Random(109590);
    private final List<Log> logs=new ArrayList<>();
    private final StringBuilder pieces=new StringBuilder();
    private int released,away,saws,cleared;
    private final StringBuilder tracks=new StringBuilder();
    private double stage;
    double longest;
    private double dailyMax;
    int accumulated;

    FloodBake()throws Exception{
        f=MappedCourseTest.open(PointBar.ORIGIN);
        gaps=Flood.anchors(f,TreeGapTest.inventory());
        peak=PointBar.peak(f);
    }

    static final class Log {
        final int id;
        final double length,r,draft;
        double x,y,s,sn,cs,vx,vy,omega,travel,pivot=Double.NaN,contact;
        int stop;
        boolean stacked;
        Log(int id,double length,double radius){
            this.id=id;this.length=length;r=radius;
            draft=TimberSeat.draft(r,FallenTree.density(id));
        }
        double east(double t){return x+sn*t*length;}
        double north(double t){return y+cs*t*length;}
    }

    private static double separation2(double x,double y,double x0,double y0,double dx,double dy){
        double u=x-x0,v=y-y0,a=max(0,min(1,(u*dx+v*dy)/(dx*dx+dy*dy)));
        return (u-a*dx)*(u-a*dx)+(v-a*dy)*(v-a*dy);
    }
    private boolean meets(double x,double y,Log m,FallenTree t){
        double u=t.tipX-t.rootX,v=t.tipY-t.rootY;
        double a=max(0,min(1,((x-t.rootX)*u+(y-t.rootY)*v)/(u*u+v*v)));
        double r=t.rad(a)+m.r;
        if(t.z(a)+t.rad(a)<stage-m.draft||t.z(a)-t.rad(a)>stage+2*m.r-m.draft)return false;
        return separation2(x,y,t.rootX,t.rootY,u,v)<r*r;
    }
    // Test along the whole wood, including the ends. A snag underwater at peak
    // need not catch material that floats above it.
    private int support(Log m){
        int n=(int)ceil(m.length/.23);
        for(int i=0;i<=n;i++){
            double t=(double)i/n-.5,x=m.east(t),y=m.north(t);
            double s=f.station(x,y,m.s),d=f.offset(x,y,s);
            if(abs(t-m.pivot)*m.length<.35)continue;
            m.contact=t;
            if(stage-PointBar.bed(f,d,s)<=m.draft)return BED;
            for(TreeGap g:gaps)if(s>=g.first-1&&s<=g.last+1&&
                (meets(x,y,m,g.port)||meets(x,y,m,g.starboard)))return JAM;
            for(Log other:logs)if(abs(m.s-other.s)<m.length+other.length+1){
                double r=m.r+other.r;
                if(separation2(x,y,other.east(-.5),other.north(-.5),other.length*other.sn,other.length*other.cs)<r*r){
                    m.stacked=true;
                    return JAM;
                }
            }
        }
        return 0;
    }

    // Independent samples and heading at each end give translation and yaw.
    // Local quadratic drag on the immersed face, capped at the incident speed.
    private void advance(Log m){
        double ax=0,ay=0,torque=0;
        final int slices=7;
        for(int i=0;i<slices;i++){
            double t=(i+.5)/slices-.5,x=m.east(t),y=m.north(t),arm=t*m.length;
            double s=f.station(x,y,m.s),d=f.offset(x,y,s),theta=f.direction(s);
            double h=f.waterDepth(d,s),u=f.speed(d,s),v=f.drift(d,s);
            // Shallow cells have vanishing atlas velocity. Use the closest
            // conveying strip to estimate a wetting front's roughness.
            if(h<.12){
                double a=d;
                for(int j=0;j<16&&h<.12;j++){
                    a+=.5*signum(f.center(s)-a);
                    h=f.waterDepth(a,s);u=f.speed(a,s);v=f.drift(a,s);
                }
            }
            double depth=max(0,stage-PointBar.bed(f,d,s));
            double speed=pow(depth/max(.12,h),2./3);
            double dx=(u*sin(theta)+v*cos(theta))*speed-m.vx-m.omega*arm*m.cs;
            double dy=(u*cos(theta)-v*sin(theta))*speed-m.vy+m.omega*arm*m.sn;
            double across=dx*m.cs-dy*m.sn,along=dx*m.sn+dy*m.cs;
            double mass=PI*m.r*m.r*FallenTree.density(m.id);
            double drag=.5*1.1*m.draft/mass;
            double normal=across*min(.5/DT,drag*abs(across));
            double tangential=along*min(.5/DT,drag*abs(along)*(2*m.r/m.length+.025));
            ax+=(normal*m.cs+tangential*m.sn)/slices;
            ay+=(-normal*m.sn+tangential*m.cs)/slices;
            torque+=arm*normal/slices;
        }
        // About the centre while free, then about the point of first
        // contact. The parallel-axis term is per unit mass.
        boolean free=Double.isNaN(m.pivot);
        double arm=free?0:m.pivot*m.length;
        double px=m.x+arm*m.sn,py=m.y+arm*m.cs;
        m.omega+=DT*(torque-arm*(ax*m.cs-ay*m.sn))/(m.length*m.length/12+arm*arm);
        double angle=atan2(m.sn,m.cs)+m.omega*DT;
        m.sn=sin(angle);m.cs=cos(angle);
        if(free){
            m.vx+=ax*DT;m.vy+=ay*DT;
            m.x+=DT*m.vx;m.y+=DT*m.vy;
        }else{
            m.x=px-arm*m.sn;m.y=py-arm*m.cs;
            m.vx=-m.omega*arm*m.cs;m.vy=m.omega*arm*m.sn;
        }
        m.s=f.station(m.x,m.y,m.s);
        m.travel+=hypot(m.vx,m.vy)*DT;
    }

    private void track(Log m){
        if(tracks.length()>0)tracks.append(',');
        tracks.append(m.id).append(',').append(round(m.x*100)).append(',').append(round(m.y*100));
    }

    // Sources are stranded wood from eroding banks and material arriving from
    // upstream. Prefer fast outer toes, without placing a log in an existing jam.
    private void release(boolean upstream){
        Log m=new Log(71000+released,2.6+random.nextDouble()*7.7,.095+.124*random.nextDouble());
        for(int tries=0;tries<250;tries++){
            double s=upstream?6:29+560*random.nextDouble();
            double sign=random.nextBoolean()?1:-1;
            double bank=sign<0?f.left(s):f.right(s);
            double bend=sin(f.direction(s+15)-f.direction(s-15));
            double angle=(upstream?.08:.15+.88*random.nextDouble())*(-sign);
            if(!upstream){
                double exposure=f.speed(bank-sign*1.6,s)*(.75-.52*sign*bend);
                if(exposure<random.nextDouble()*.95)continue;
            }
            double d=upstream?f.center(s)+(.5-random.nextDouble())*.48*f.width(s):
                    bank-sign*(.35+.5*m.length*abs(sin(angle)));
            m.s=s;m.x=f.east(d,s);m.y=f.north(d,s);
            m.sn=sin(f.direction(s)+angle);m.cs=cos(f.direction(s)+angle);
            if(support(m)!=0)continue;
            m.stacked=false;
            released++;
            // Consecutive releases are hours apart. Skip the rest of a steady
            // stage after escape or the first stable contact.
            double next=1,wedged=0;
            track(m);
            for(double t=0;t<LIMIT;t+=DT){
                advance(m);
                if(m.travel>=next){track(m);next+=1;}
                longest=max(longest,m.travel);dailyMax=max(dailyMax,m.travel);
                if(m.s>600){track(m);away++;return;}
                int contact=support(m);
                if(m.stop==0){
                    if(contact==0)continue;
                    m.stop=contact;
                    m.pivot=m.contact;
                    wedged=t;
                    double arm=m.pivot*m.length,inertia=m.length*m.length/12;
                    m.omega=(inertia*m.omega-arm*(m.vx*m.cs-m.vy*m.sn))/(inertia+arm*arm);
                }else if(contact!=0||t-wedged>=90||(t-wedged>4&&abs(m.omega)<.001)){
                    if(contact==BED)m.stop=BED;
                    track(m);logs.add(m);
                    if(m.stacked)accumulated++;
                    return;
                }
            }
            throw new IllegalStateException("Unsettled wood "+m.id+" at "+m.s);
        }
        throw new IllegalStateException("No release point");
    }

    private void recordDay(StringBuilder out,int day,int arrivals){
        if(day>1)out.append(",\n");
        out.append("{\"rise\":").append(round(stage*1000)).append(",\"dry\":")
           .append(round(PointBar.dryArea(f,day)*100)).append(",\"away\":").append(away)
           .append(",\"longest\":").append(round(dailyMax*10)).append(",\"arrivals\":").append(arrivals)
           .append(",\"wood\":[");
        int count=0;
        for(Log m:logs){
            // Once wedged, a log can also settle on the emerging bed.
            for(int j=-8;j<=8;j++){
                double x=m.east(j/16.),y=m.north(j/16.),s=f.station(x,y,m.s);
                if(stage-PointBar.bed(f,f.offset(x,y,s),s)<=m.draft){m.stop=BED;break;}
            }
            if(count++>0)out.append(',');
            out.append(round(m.x*100)).append(',').append(round(m.y*100)).append(',').append(m.stop);
        }
        out.append("],\"track\":[").append(tracks).append("]}");
        tracks.setLength(0);
    }

    private void piece(Log m,double a,double b,boolean saw){
        if(round(m.east(a)*1000)==round(m.east(b)*1000)&&
           round(m.north(a)*1000)==round(m.north(b)*1000))return;
        if(saw)saws++;
        if(pieces.length()!=0)pieces.append(",\n");
        double t=(a+b)*.5,s=f.station(m.east(t),m.north(t),m.s);
        pieces.append('[').append(m.id);
        for(double v:new double[]{s,m.east(a),m.north(a),m.east(b),m.north(b),m.r})
            pieces.append(',').append(round(v*1000));
        pieces.append(saw?",1]":",0]");
    }
    // Measure the bark edge at exactly the millimetre coordinates stored
    // in the asset. A cut piece has the narrow end facing the opening.
    private boolean obstructs(Log m,double t){
        double x=round(m.east(t)*1000)*.001,y=round(m.north(t)*1000)*.001;
        double s=f.station(x,y,m.s),d=f.offset(x,y,s);
        TreeGap g=gaps[Flood.nearest(gaps,s)];
        double a=max(0,1-abs(g.s-s)/16);
        double centre=f.center(s)+a*((g.left+g.right)*.5-f.center(g.s));
        double tip=round(m.r*1000)*.001*FallenTree.driftTaper(m.id);
        return abs(d-centre)-tip<=Flood.CUT_WIDTH*.5;
    }
    // Bracket both crossings at 5 cm resolution, then keep the last
    // millimetre on the inside. Rounding outwards would widen the cut.
    private double edge(Log m,double inside,double outside){
        if(abs(outside)>.5)return inside;
        for(int i=0;i<24;i++){
            double a=(inside+outside)*.5;
            if(obstructs(m,a))inside=a;
            else outside=a;
        }
        return inside;
    }
    double[] interval(Log m){
        int n=(int)ceil(m.length/.05),lo=n+1,hi=-1;
        for(int i=0;i<=n;i++)if(obstructs(m,(double)i/n-.5)){
            lo=min(i,lo);hi=i;
        }
        if(hi<0)return null;
        return new double[]{edge(m,(double)lo/n-.5,(lo-1.)/n-.5),
                            edge(m,(double)hi/n-.5,(hi+1.)/n-.5)};
    }
    private void clear(Log m){
        double[] hit=interval(m);
        if(hit==null){piece(m,-.5,.5,false);return;}
        cleared++;
        piece(m,-.5,hit[0],true);
        piece(m,.5,hit[1],true);
    }
    String run(){
        StringBuilder out=new StringBuilder("{\"origin\":"+PointBar.ORIGIN+",\"epoch\":"+GeoRiver.EPOCH+",\"days\":[\n");
        Flood.Closure[] closures=Flood.closures(f,gaps);
        for(int day=1;day<=Flood.DAYS;day++){
            for(Flood.Closure c:closures)if(c.day==day)Flood.fell(gaps,f,c,false);
            int start=logs.size();
            dailyMax=0;
            stage=PointBar.stage(peak,day);
            if(day<=Flood.HIGH){
                release(false);
                release(day%3==0);
            }else if(day%2==0)release(false);
            recordDay(out,day,logs.size()-start);
        }
        for(Flood.Closure c:closures)Flood.fell(gaps,f,c,true);
        for(Log m:logs)clear(m);
        return out.append("],\n\"saws\":").append(saws).append(",\"cleared\":").append(cleared)
            .append(",\"pieces\":[\n").append(pieces).append("]}\n").toString();
    }
    public static void main(String[] args)throws Exception{
        FloodBake model=new FloodBake();
        String json=model.run();
        String module=Files.isRegularFile(Paths.get("core/pom.xml"))?"core":".";
        Files.write(Paths.get(module,"src/main/resources/assets/flood.json"),json.getBytes(StandardCharsets.UTF_8));
        System.out.println("peak="+model.peak+" released="+model.released+" away="+model.away+
            " stacked="+model.accumulated+" travelMax="+model.longest+" cleared="+model.cleared+" saws="+model.saws);
    }
}
