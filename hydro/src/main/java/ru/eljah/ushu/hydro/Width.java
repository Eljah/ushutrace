package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** Cross-sections through the river axis on four Sentinel-2 images. Standalone Java 17. */
public final class Width {
    record Point(long id,double e,double n,double dist) {}
    private record Fit(double width,double offset,double peak,double spectral,boolean masked) {
        boolean likely(){return !masked&&width>=4&&width<=48&&peak>.32&&spectral>.025&&abs(offset)<=14;}
        boolean distinct(){return likely()&&peak>=.58&&width>=10&&spectral>.055;}
    }
    private static final int L=52;
    private static final Fit INVALID=new Fit(0,0,0,0,true);
    private static double sq(double x){ return x*x; }

    // WGS84 to EPSG:32639. Truncated transverse Mercator series around 51 degrees east.
    static Point project(long id,double lat,double lon,double dist){
        if(lon<48||lon>49||lat<56||lat>57) throw new IllegalArgumentException("Outside the Yushut basin");
        double phi=toRadians(lat),r=6378137,k=.9996,e=0.0066943799901413165,ep=e/(1-e);
        double s=sin(phi),c=cos(phi),t=tan(phi),a=c*toRadians(lon-51);
        double n=r/sqrt(1-e*s*s),C=ep*c*c,T=t*t;
        double m=r*((1-e/4-3*e*e/64-5*e*e*e/256)*phi
            -(3*e/8+3*e*e/32+45*e*e*e/1024)*sin(2*phi)
            +(15*e*e/256+45*e*e*e/1024)*sin(4*phi)-35*e*e*e/3072*sin(6*phi));
        double x=500000+k*n*(a+(1-T+C)*pow(a,3)/6+(5-18*T+T*T+72*C-58*ep)*pow(a,5)/120);
        double y=k*(m+n*t*(a*a/2+(5-T+9*C+4*C*C)*pow(a,4)/24+(61-58*T+T*T+600*C-330*ep)*pow(a,6)/720));
        return new Point(id,x,y,dist);
    }

    static Point axis(Point[] p,int i,double d){
        while(i>0 && p[i].dist>d)i--;
        while(i+1<p.length && p[i+1].dist<d)i++;
        if(i==p.length-1||d<=p[i].dist)return p[i];
        Point a=p[i],b=p[i+1];
        double u=(d-a.dist)/(b.dist-a.dist);
        return new Point(0,a.e+u*(b.e-a.e),a.n+u*(b.n-a.n),d);
    }
    private static double median(double[] a,int from,int to){
        double[] b=Arrays.copyOfRange(a,from,to);
        Arrays.sort(b);
        return (b[b.length/2]+b[(b.length-1)/2])*.5;
    }

    private static Fit fit(WidthScene image,Point[] nodes,int i)throws IOException{
        Point centre=nodes[i],before=axis(nodes,i,centre.dist-17),after=axis(nodes,i,centre.dist+17);
        double dx=after.e-before.e,dy=after.n-before.n,len=hypot(dx,dy);
        if(len<7)return INVALID;
        dx/=len;dy/=len;
        double[] nir=new double[2*L+1],green=new double[2*L+1],signal=new double[2*L+1];
        // Positive transverse distance points right when facing downstream.
        for(int t=-L;t<=L;t++) {
            for(int j=-1;j<=1;j++) {
                double x=centre.e+dx*j*6+dy*t,y=centre.n+dy*j*6-dx*t;
                int scl=image.sceneClass(x,y);
                if(scl<2||scl==3||scl>=8)return INVALID;
                double w=j==0?.5:.25;
                green[t+L]+=image.green(x,y)*w;
                nir[t+L]+=image.nir(x,y)*w;
            }
        }
        // Local end-members reduce sensitivity to leaf-out, bank type and acquisition date.
        double n1=median(nir,1,25),n2=median(nir,2*L-24,2*L);
        double g1=median(green,1,25),g2=median(green,2*L-24,2*L);
        if(min(n1,n2)<560||min(g1,g2)<130)return INVALID;
        int peak=L;
        double best=-1;
        for(int j=0;j<=2*L;j++){
            double f=max(0,min(1,.5+(j-L)/60.0));
            double local=n1*(1-f)+n2*f;
            signal[j]=max(0,min(1,(local-nir[j])/(local-150)));
            double score=signal[j]-.00064*sq(j-L);
            if(abs(j-L)<=16 && score>best){best=score;peak=j;}
        }
        int lo=peak,hi=peak;
        while(lo>0&&signal[lo-1]>.14)lo--;
        while(hi<2*L&&signal[hi+1]>.14)hi++;
        if(lo==0||hi==2*L)return INVALID;
        double width=0,weighted=0;
        for(int j=lo;j<=hi;j++){
            width+=signal[j]; weighted+=(j-L)*signal[j];
        }
        double contrast=green[peak]/max(1,nir[peak])-.5*(g1/n1+g2/n2);
        return new Fit(width,width==0?0:weighted/width,signal[peak],contrast,false);
    }
    private static Fit[] analyse(Path cache,int date,Point[] points)throws Exception{
        Fit[] profile=new Fit[points.length];
        try(WidthScene image=new WidthScene(cache,date)){
            for(int i=0;i<points.length;i++)profile[i]=fit(image,points,i);
        }
        return profile;
    }
    private static String fmt(double value){return String.format(Locale.ROOT,"%.2f",value);}
    private static String field(Fit fit,double value){return fit.masked?"":fmt(value);}

    // Relative Q is only a scale for missing data and a headwater sanity check.
    private static double expected(double s){
        double q=.15+11.44*min(1,s/(140252.8-18000))+1.41*max(0,(s-122252.8)/18000);
        return sqrt(q);
    }
    private static boolean agree(Fit a,Fit b){
        return a.likely()&&b.likely()&&abs(a.offset-b.offset)<=8&&abs(a.width-b.width)<=max(6,.35*max(a.width,b.width));
    }
    private record Result(double width,String source,String used) {}
    private static Result select(Fit[] f){
        Fit a=f[0],b=f[1];
        // Coincident orbits are the best comparison: stage changes little over ten minutes.
        if(a.distinct()&&b.distinct()&&agree(a,b))
            return new Result((a.width+b.width)/2,"S2_CONFIRMED","03B+03A");
        String[] ids={"03B","03A","06B","18C"};
        for(int i=0;i<4;i++)if(f[i].distinct()){
            int support=0;
            for(int j=0;j<4;j++)if(i!=j&&agree(f[i],f[j]))support++;
            if(support>0 || (f[i].peak>=.72 && f[i].spectral>.10))
                return new Result(f[i].width,"S2_SINGLE",ids[i]);
        }
        for(int i=0;i<3;i++)for(int j=i+1;j<4;j++){
            if(!agree(f[i],f[j]))continue;
            if(i==0&&j==1)return new Result((a.width+b.width)/2,"S2_MIXED","03B+03A");
            return new Result(f[i].width,"S2_MIXED",ids[i]);
        }
        return null;
    }
    private static Result[] calculate(Point[] p,Fit[][] images){
        int n=p.length;
        Result[] results=new Result[n];
        double[] reliable=new double[n];
        int count=0;
        for(int i=0;i<n;i++){
            Result r=select(new Fit[]{images[0][i],images[1][i],images[2][i],images[3][i]});
            results[i]=r;
            if(p[i].id>=0&&r!=null&&r.source.equals("S2_CONFIRMED")&&p[i].dist>=70000&&p[i].dist<=135000)
                reliable[count++]=r.width/expected(p[i].dist);
        }
        if(count<20)throw new IllegalArgumentException("Expected the full Yushut axis with usable cross-sections");
        double k=median(reliable,0,count);
        System.out.printf(Locale.ROOT,"Model %.4f sqrt(Q), anchors: %d%n",k,count);
        // Isolated large signals at the source are often shadows and ponds. Keep the
        // raw fits, but do not treat an anomalous mixed pixel as two detected banks.
        for(int i=0;i<n;i++){
            Result r=results[i];
            if(r!=null&&!r.source.equals("S2_CONFIRMED")&&r.width>2.5*k*expected(p[i].dist))results[i]=null;
        }
        int prev=-1;
        for(int i=0;i<n;i++){
            if(results[i]!=null){prev=i;continue;}
            int next=i+1;
            while(next<n&&results[next]==null)next++;
            if(prev>=0 && next<n && p[next].dist-p[prev].dist<=500){
                double u=(p[i].dist-p[prev].dist)/(p[next].dist-p[prev].dist);
                double w=results[prev].width*(1-u)+results[next].width*u;
                results[i]=new Result(w,"INTERPOLATED","-");
            } else results[i]=new Result(k*expected(p[i].dist),"MODEL","-");
        }
        return results;
    }
    private static final String[] SCENES={"03B","03A","06B","18C"};
    private static void save(Path file,Point[] p, Fit[][] images,Result[] result,boolean dense)throws IOException{
        try(var out=Files.newBufferedWriter(file)){
            out.write((dense?"dist_m":"id")+",width_m,source,used");
            for(String id:SCENES)out.write(",fit"+id+"_m,offset"+id+"_m,peak"+id+",ratio"+id);
            out.write("\n");
            for(int i=0;i<p.length;i++){
                if((p[i].id<0)!=dense)continue;
                Result r=result[i];
                out.write((dense?fmt(p[i].dist):Long.toString(p[i].id))+","+fmt(r.width)+","+r.source+","+r.used);
                for(Fit[] profile:images){
                    Fit a=profile[i];
                    out.write(","+field(a,a.width)+","+field(a,a.offset)+","+field(a,a.peak)+","+field(a,a.spectral));
                }
                out.write("\n");
            }
        }
    }

    static Point[] readAxis(Path file) throws IOException {
        var points=new ArrayList<Point>();
        try(var reader=Files.newBufferedReader(file)){
            if(!reader.readLine().startsWith("id,lat,lon,way,dist_m"))throw new IOException("Expected osm.csv header");
            for(String line;(line=reader.readLine())!=null;){
                var f=line.split(",");
                Point pt=project(Long.parseLong(f[0]),Double.parseDouble(f[1]),
                    Double.parseDouble(f[2]),Double.parseDouble(f[4]));
                if(!points.isEmpty() && points.get(points.size()-1).dist>=pt.dist)
                    throw new IllegalArgumentException("Chainage not increasing at "+pt.id);
                points.add(pt);
            }
        }
        Point[] p=points.toArray(Point[]::new);
        if(p.length<2)throw new IOException("River requires at least two points");
        return p;
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=3)throw new IllegalArgumentException("Width osm.csv width.csv cache-directory");
        Point[] p=readAxis(Path.of(args[0]));
        Path cache=Path.of(args[2]);
        var samples=new ArrayList<>(Arrays.asList(p));
        for(int d=98685;d<=99685;d+=10){
            Point v=axis(p,0,d);
            samples.add(new Point(-1,v.e,v.n,d));
        }
        samples.sort(Comparator.comparingDouble(Point::dist));
        var all=samples.toArray(Point[]::new);
        Fit[][] images=new Fit[4][];
        for(int day=0;day<images.length;day++)images[day]=analyse(cache,day,all);
        Result[] result=calculate(all,images);
        Path output=Path.of(args[1]);
        save(output,all,images,result,false);
        save(output.resolveSibling("width-start.csv"),all,images,result,true);
        Map<String,Integer> totals=new TreeMap<>();
        for(int i=0;i<all.length;i++)if(all[i].id>=0)totals.merge(result[i].source,1,Integer::sum);
        System.out.println(totals);
    }
}
