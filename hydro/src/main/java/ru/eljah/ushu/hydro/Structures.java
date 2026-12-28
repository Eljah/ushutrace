package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;

/** Reach intersections are measured on the archived axis. Only the sites are
 * mapped. The individual pier layouts and the mill sill are explicit scenarios. */
final class Structures {
    record Site(String type, long osm, String name, double s, int i, double[] centres, double diameter,
                double cd, double crest, double slot, double slotWidth, double slotDepth, double loss) {}
    final List<Site> sites=new ArrayList<>();
    final double[] open, resistance, sillDepth, loss;
    final int across;

    Structures(int n,int across){
        this.across=across;
        open=new double[n*across];
        resistance=new double[open.length];
        sillDepth=new double[open.length];
        loss=new double[n];
        Arrays.fill(open,1);
        Arrays.fill(resistance,1);
        Arrays.fill(sillDepth,Double.POSITIVE_INFINITY);
    }

    static Structures read(Valley v,int m,Path file) throws IOException {
        var model=new Structures(v.n,m);
        var lines=Files.readAllLines(file);
        if(!lines.get(0).startsWith("type,osm,lat1,lon1,lat2,lon2,"))throw new IOException("Structure header");
        for(String line:lines.subList(1,lines.size())){
            String[] a=line.split(",",15);
            if(a.length!=15)throw new IOException("Structure row: "+line);
            long osm=Long.parseLong(a[1]);
            double s=locate(v.nodes,osm,num(a,2),num(a,3),num(a,4),num(a,5));
            double[] centres=a[6].isEmpty()?new double[0]:
                Arrays.stream(a[6].split("\\|")).mapToDouble(Double::parseDouble).toArray();
            var site=new Site(a[0],osm,a[14],s,(int)round(s/Valley.STEP),centres,num(a,7),num(a,8),
                num(a,9),num(a,10),num(a,11),num(a,12),num(a,13));
            model.add(site,v.s,v.width);
        }
        return model;
    }
    private static double num(String[] a,int i){
        double f=Double.parseDouble(a[i]);
        if(!Double.isFinite(f))throw new IllegalArgumentException("Non-finite structure value");
        return f;
    }

    // Intersect the OSM bridge centreline with a segment of the unsmoothed
    // river in lon/lat, then interpolate WGS84 distance on that segment.
    static double locate(List<Valley.Node> nodes,long id,double y,double x,double y2,double x2){
        double dx=x2-x,dy=y2-y;
        if(dx==0 && dy==0){
            for(var a:nodes)if(a.id()==id && a.lon()==x && a.lat()==y)return a.station();
        }else{
            double match=Double.NaN;
            for(int i=1;i<nodes.size();i++){
                var a=nodes.get(i-1);
                var b=nodes.get(i);
                double bx=b.lon()-a.lon(),by=b.lat()-a.lat();
                double det=bx*dy-by*dx;
                if(abs(det)<1e-18)continue;
                double t=((x-a.lon())*dy-(y-a.lat())*dx)/det;
                double u=((x-a.lon())*by-(y-a.lat())*bx)/det;
                if(t>=0 && t<=1 && u>=0 && u<=1){
                    double s=a.station()+t*(b.station()-a.station());
                    if(Double.isFinite(match) && abs(match-s)>.01)throw new IllegalArgumentException("Ambiguous OSM crossing "+id);
                    match=s;
                }
            }
            if(Double.isFinite(match))return match;
        }
        throw new IllegalArgumentException("No river crossing for OSM "+id);
    }

    void add(Site site,double[] s,double[] width){
        int i=site.i;
        if(i<1||i>=s.length||i==s.length-1&&!"bridge".equals(site.type)||sites.stream().anyMatch(t->t.i==i||t.osm==site.osm))
            throw new IllegalArgumentException("Duplicate or boundary crossing "+site.osm);
        boolean mill="mill".equals(site.type),pontoon="pontoon".equals(site.type);
        if((!mill && !pontoon && !"bridge".equals(site.type)) || site.loss<0 ||
           (pontoon ? site.centres.length!=0 : site.centres.length==0 || !(site.diameter>0 && site.cd>0)) ||
           (mill && !(site.crest>0 && site.slotDepth>site.crest && site.slotWidth>0 &&
             site.slotWidth<width[i] && site.slot>0 && site.slot<1)))
            throw new IllegalArgumentException("Invalid structure "+site.osm);
        sites.add(site);
        if(pontoon)return; // No fixed piers assumed at a floating crossing.
        double b=width[i],cell=b/across,last=0,blocked=0;
        for(double centre:site.centres){
            double lo=b*centre-site.diameter/2,hi=lo+site.diameter;
            if(!(lo>=last && hi<=b))throw new IllegalArgumentException("Overlapping or misplaced piles");
            last=hi;
            for(int j=0;j<across;j++){
                double overlap=max(0,min(hi,(j+1)*cell)-max(lo,j*cell));
                open[i*across+j]=max(0,open[i*across+j]-overlap/cell);
                blocked+=overlap;
            }
            // A sub-grid downstream wake reduces conveyance, not the open area.
            for(int k=i+1;k<s.length && s[k]-s[i]<=30*site.diameter;k++){
                double d=s[k]-s[i],radius=.55*site.diameter+.085*d;
                for(int j=0;j<across;j++){
                    double r=width[k]*((j+.5)/across-centre)/radius;
                    resistance[k*across+j]+=1.3*exp(-d/(11*site.diameter)-.5*r*r);
                }
            }
        }
        if(!(blocked<b))throw new IllegalArgumentException("Crossing closes entire section");
        loss[i]=site.loss+site.cd*blocked/b;
        if(mill){
            // A non-erodible rock crest with a lower passage. The depths are
            // measured below the valley trend, not the evolving water level.
            for(int k=i-1;k<=i+1;k++){
                double d=s[k]-s[i];
                double apron=abs(d)*(d<0?.14:.085);
                for(int j=0;j<across;j++){
                    double r=width[k]*((j+.5)/across-site.slot)/(.5*site.slotWidth+.10*abs(d));
                    double slot=exp(-r*r*r*r);
                    sillDepth[k*across+j]=site.crest+(site.slotDepth-site.crest)*slot+apron;
                    resistance[k*across+j]*=1+.6*(1-slot);
                }
            }
        }
    }

    String json(){return json(0);}

    String json(int rowOffset){
        List<String> rows=new ArrayList<>();
        for(Site z:sites){
            rows.add("{\"i\":"+(z.i+rowOffset)+",\"s\":"+z.s+",\"osm\":"+z.osm+",\"type\":\""+z.type+
                "\",\"label\":\""+z.name.replace("\\","\\\\").replace("\"","\\\"")+"\",\"centres\":"+
                Arrays.toString(z.centres)+",\"diameter\":"+z.diameter+",\"slot\":"+z.slot+
                ",\"slotWidth\":"+z.slotWidth+",\"loss\":"+loss[z.i]+"}");
        }
        return String.join(",\n",rows);
    }
}
