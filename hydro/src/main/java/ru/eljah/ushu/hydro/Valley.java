package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** Resample a directed OSM centreline by chainage without bridging neighbouring oxbows. */
final class Valley {
    static final int STEP=5;
    // Bed calibration and the May 1 flow are distinct. See docs/hydrology.md.
    static final double REFERENCE_MOUTH=13, MAY_MOUTH=20;
    static final double BRIDGE=98684.807, START=98695;
    static final String[] QUALITY={"MODEL","INTERPOLATED","S2_MIXED","S2_SINGLE","S2_CONFIRMED"};
    final int n;
    final double length;
    final double[] lon,lat,s,width,dem,level,left,right,heading,curvature,q,referenceQ;
    final int[] quality;
    final List<Node> nodes;
    record Node(long id,double lat,double lon,double station,double width,int quality) {}

    static List<Node> read(Path osm,Path widths) throws IOException {
        List<Node> result=new ArrayList<>();
        try(var axis=Files.newBufferedReader(osm);var survey=Files.newBufferedReader(widths)){
            if(!axis.readLine().startsWith("id,lat,lon,way,dist_m")||!survey.readLine().startsWith("id,width_m,source"))
                throw new IOException("Unexpected survey header");
            String row;
            double prev=-1;
            while((row=axis.readLine())!=null){
                String line=survey.readLine();
                if(line==null) throw new IOException("Missing widths");
                String[] a=row.split(","),w=line.split(",");
                int grade=Arrays.asList(QUALITY).indexOf(w[2]);
                Node pt=new Node(Long.parseLong(a[0]),Double.parseDouble(a[1]),Double.parseDouble(a[2]),
                    Double.parseDouble(a[4]),Double.parseDouble(w[1]),grade);
                if(grade<0||!a[0].equals(w[0])||!(pt.station>prev)||!(pt.width>0&&pt.width<200))
                    throw new IOException("Bad alignment or values: "+line+" vs "+row);
                result.add(pt);prev=pt.station;
            }
            if(survey.readLine()!=null) throw new IOException("Extra widths");
        }
        return result;
    }

    Valley(List<Node> source,Terrain tile) {
        nodes=source; length=nodes.get(nodes.size()-1).station;
        n=(int)ceil(length/STEP)+1;
        lon=new double[n];lat=new double[n];s=new double[n];width=new double[n];
        heading=new double[n];curvature=new double[n];quality=new int[n];
        left=new double[n];right=new double[n];q=new double[n];referenceQ=new double[n];dem=new double[n];
        int k=0;
        for(int i=0;i<n;i++){
            s[i]=min(length,STEP*i);
            while(k+2<nodes.size()&&nodes.get(k+1).station<s[i])k++;
            Node a=nodes.get(k),b=nodes.get(k+1);
            double f=(s[i]-a.station)/(b.station-a.station);
            lat[i]=a.lat+(b.lat-a.lat)*f;
            lon[i]=a.lon+(b.lon-a.lon)*f;
            width[i]=a.width+(b.width-a.width)*f;
            quality[i]=f<.5?a.quality:b.quality;
            dem[i]=tile.sample(lon[i],lat[i]);
            referenceQ[i]=flow(s[i],length,REFERENCE_MOUTH);
            q[i]=flow(s[i],length,MAY_MOUTH);
        }
        // Suppress isolated subpixel constrictions. Keep raw values and grades in width.csv.
        double[] original=width.clone();
        final double[] retain={.5,.5,.25,.75,1};
        for(int i=0;i<n;i++){
            double sum=0,weight=0;
            for(int j=max(0,i-8);j<=min(n-1,i+8);j++){
                double w=(9-abs(j-i))*(quality[j]>=3?3:1);
                sum+=w*original[j]; weight+=w;
            }
            width[i]=original[i]*retain[quality[i]]+(1-retain[quality[i]])*sum/weight;
        }
        smooth(width,1);
        // Centred chords damp individual corners in the line digitisation.
        for(int i=0;i<n;i++){
            int a=max(0,i-3),b=min(n-1,i+3);
            heading[i]=atan2((lon[b]-lon[a])*cos(toRadians(lat[i])),lat[b]-lat[a]);
            double c=cos(heading[i]),d=sin(heading[i]),scale=111320*cos(toRadians(lat[i]));
            for(int sign=-1;sign<=1;sign+=2){
                double acc=0;
                for(double off:new double[]{45,70,95,120}){
                    double r=(off+width[i]*.5)*sign;
                    acc+=tile.sample(lon[i]+r*c/scale,lat[i]-r*d/111320);
                }
                (sign<0?left:right)[i]=acc*.25-dem[i];
            }
        }
        smooth(left,8);smooth(right,8);
        for(int i=0;i<n;i++){
            int a=max(0,i-2),b=min(n-1,i+2);
            double turn=heading[b]-heading[a];
            curvature[i]=atan2(sin(turn),cos(turn))/(s[b]-s[a]);
        }
        smooth(curvature,2);
        level=waterProfile(dem,s);
    }

    /** Proxy for lateral inflow. Basin-area anchor at the 18 km gauge, not an observation. */
    static double flow(double s,double length,double end){
        double reference=end*1070/1200,control=length-18000;
        return s<control?.15+(reference-.15)*s/control:reference+(end-reference)*(s-control)/18000;
    }

    static void smooth(double[] a,int radius){
        double[] sum=new double[a.length+1];
        for(int i=0;i<a.length;i++)sum[i+1]=sum[i]+a[i];
        for(int i=0;i<a.length;i++){
            int l=max(0,i-radius),r=min(a.length,i+radius+1);
            a[i]=(sum[r]-sum[l])/(r-l);
        }
    }

    /** Local lower quantile of the valley surface, followed by descending isotonic regression. */
    static double[] waterProfile(double[] dem,double[] s) {
        int n=dem.length,rad=90;
        double minSlope=.00004;
        double[] v=new double[n],work=new double[2*rad+1],mean=new double[n];
        int[] count=new int[n];
        int top=0;
        for(int i=0;i<n;i++){
            int start=max(0,i-rad),len=min(n,i+rad+1)-start;
            System.arraycopy(dem,start,work,0,len);
            Arrays.sort(work,0,len);
            mean[top]=work[len/5]+minSlope*s[i];count[top++]=1;
            while(top>1&&mean[top-1]>mean[top-2]){
                int a=--top,b=a-1;
                mean[b]=(count[b]*mean[b]+count[a]*mean[a])/(count[b]+count[a]);
                count[b]+=count[a];
            }
        }
        int u=0;
        for(int j=0;j<top;j++)for(int i=0;i<count[j];i++)v[u++]=mean[j];
        smooth(v,135); smooth(v,135);
        for(int i=0;i<n;i++)v[i]-=minSlope*s[i];
        return v;
    }
}
