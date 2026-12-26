package ru.eljah.ushu.hydro;

import java.util.Arrays;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * Paired outer-minus-inner diagnostics for an existing hydraulic frame.
 * Groups depend on the local axis only, never on flow, bed, or their sign.
 * See docs/bends.md for the transverse windows and treatment of ties.
 */
public final class BendMetrics {
    private BendMetrics(){}

    static final double STRONG=.1;       // B/R, i.e. R <= ten local widths
    static final int NEIGHBOURS=3;       // +/-15 m with Valley.STEP=5
    private static final double EPS=1e-9;
    private static final String[] GROUP={"all","strong","stable","transition"};
    private static final String[] METRIC={"speed_ms","edge_speed_ms","depth_m","edge_depth_m",
                                         "margin_slope_m_m","relief_m","zero_shore_slope_m_m"};

    public static String header(){
        StringJoiner h=new StringJoiner(",");
        h.add("epoch").add("seconds").add("sections").add("straight_n").add("weak_n");
        for(String g:GROUP){
            h.add(g+"_n").add(g+"_relief_n");
            for(String m:METRIC){
                String key=g+"_"+m;
                h.add(key+"_outer_gt_fraction").add(key+"_inner_gt_fraction").add(key+"_median_delta");
            }
            h.add(g+"_outer_joint_fraction").add(g+"_outer_joint_zero_shore_fraction");
        }
        return h.toString();
    }

    public static String row(Morph.Frame frame,double[] curvature,double[] width,int across){
        return row(frame,curvature,width,across,null,null);
    }

    public static String row(Morph.Frame frame,double[] curvature,double[] width,int across,
                             double[] leftRelief,double[] rightRelief){
        int n=width.length;
        long size=(long)n*across;
        if(n==0||across<3||curvature.length!=n||frame.depth().length!=size||
           frame.bed().length!=size||frame.along().length!=size||frame.cross().length!=size||
           (leftRelief==null)!=(rightRelief==null)||
           leftRelief!=null&&(leftRelief.length!=n||rightRelief.length!=n))
            throw new IllegalArgumentException("Inconsistent bend grid");
        Stats[] groups=new Stats[GROUP.length];
        for(int i=0;i<groups.length;i++)groups[i]=new Stats(n);
        double[] d=new double[METRIC.length];
        int straight=0,weak=0;
        for(int i=0;i<n;i++){
            double k=curvature[i],b=width[i];
            if(!(b>0&&Double.isFinite(b)&&Double.isFinite(k)))throw new IllegalArgumentException("Bad station "+i);
            if(Math.abs(k)<=EPS){straight++;continue;}
            pair(d,frame,i,across,b,k,leftRelief,rightRelief);
            groups[0].add(d);
            if(Math.abs(k)*b<STRONG){weak++;continue;}
            groups[1].add(d);
            groups[stable(curvature,i)?2:3].add(d);
        }
        StringJoiner line=new StringJoiner(",");
        line.add(Integer.toString(frame.epoch())).add(Double.toString(frame.seconds()))
            .add(Integer.toString(n)).add(Integer.toString(straight)).add(Integer.toString(weak));
        for(Stats group:groups)group.append(line);
        return line.toString();
    }

    static boolean stable(double[] curvature,int i){
        if(i<NEIGHBOURS||i+NEIGHBOURS>=curvature.length)return false;
        double sign=Math.signum(curvature[i]);
        for(int j=i-NEIGHBOURS;j<=i+NEIGHBOURS;j++)if(sign*curvature[j]<=EPS)return false;
        return true;
    }

    // The middle strip of an odd grid has no opposite partner. Do not count it twice.
    // Straight coordinate d is positive rightward; a right turn puts the outside on the left.
    static void pair(double[] d,Morph.Frame f,int i,int m,double width,double k,double[] left,double[] right){
        int sign=k>0?1:-1;
        int a=i*m,b=a+m-1;
        int edge=Math.max(1,(int)Math.round(m*.2)),half=m/2;
        Arrays.fill(d,0);
        for(int j=0;j<half;j++){
            int l=a+j,r=b-j;
            double dv=sign*(Math.hypot(f.along()[l],f.cross()[l])-Math.hypot(f.along()[r],f.cross()[r]));
            double dh=sign*(f.depth()[l]-f.depth()[r]);
            d[0]+=dv;d[2]+=dh;
            if(j<edge){d[1]+=dv;d[3]+=dh;}
        }
        d[0]/=half;d[1]/=edge;d[2]/=half;d[3]/=edge;
        // Signed fall of the bed towards mid-channel between cell centres.
        double[] z=f.bed();
        d[4]=sign*((z[a]-z[a+edge])-(z[b]-z[b-edge]))/(edge*width/m);
        d[5]=left==null?Double.NaN:sign*(left[i]-right[i]);
        // Sensitivity only: zero depth at the nominal bank, then a straight
        // segment to the third strip centre (last paired strip on tiny test grids).
        int j=Math.min(2,half-1);
        d[6]=sign*(f.depth()[a+j]-f.depth()[b-j])/((j+.5)*width/m);
    }

    private static final class Stats {
        private final double[][] delta;
        private int count,relief,joint,proxyJoint;
        Stats(int capacity){delta=new double[METRIC.length][capacity];}
        void add(double[] d){
            for(int m=0;m<METRIC.length;m++){
                if(m==5)continue;
                if(!Double.isFinite(d[m]))throw new IllegalArgumentException("Non-finite "+METRIC[m]);
                delta[m][count]=d[m];
            }
            if(Double.isFinite(d[5]))delta[5][relief++]=d[5];
            if(d[0]>EPS&&d[2]>EPS){
                if(d[4]>EPS)joint++;
                if(d[6]>EPS)proxyJoint++;
            }
            count++;
        }
        void append(StringJoiner line){
            line.add(Integer.toString(count)).add(Integer.toString(relief));
            for(int m=0;m<METRIC.length;m++){
                int n=m==5?relief:count;
                if(n==0){line.add("").add("").add("");continue;}
                double[] a=delta[m];
                int outer=0,inner=0;
                for(int i=0;i<n;i++){
                    if(a[i]>EPS)outer++;
                    else if(a[i]<-EPS)inner++;
                }
                Arrays.sort(a,0,n);
                double median=.5*(a[(n-1)/2]+a[n/2]);
                line.add(String.format(Locale.ROOT,"%.8f,%.8f,%.10g",outer/(double)n,inner/(double)n,median));
            }
            if(count==0)line.add("").add("");
            else line.add(String.format(Locale.ROOT,"%.8f,%.8f",joint/(double)count,proxyJoint/(double)count));
        }
    }
}
