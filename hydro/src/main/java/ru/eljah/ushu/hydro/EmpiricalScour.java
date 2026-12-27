package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** Apply a reach maximum once per bend to a preliminary May hydraulic solution.
 * Neither empirical equation specifies the transverse or longitudinal shape.
 * See docs/river-atlas.md for the redistribution assumptions and bounds.
 */
final class EmpiricalScour {
    static final int M=Expedition.M;
    static final int BACKGROUND=0, MAYNORD=1, ALTUNIN=2, LIMITED=3, STRUCTURE=4;
    private static final double[] BR={.16,.20,.25,.33,.50}, EPS={1.48,1.84,2.20,2.57,3};
    record Estimate(int method,double maximum) {}
    private ByteBuffer info;
    private final List<String> log=new ArrayList<>();

    // Maynord (FHWA HEC-23, eq. 4.5) in its observed range, otherwise
    // Altunin (1962), table 9, epsilon only. Do not extrapolate missing cells.
    static Estimate estimate(double radius,double width,double h) {
        if(!(width>0 && h>0 && radius>0 && Double.isFinite(radius+width+h)))
            throw new IllegalArgumentException("Invalid dimensions");
        double ratio=radius/width, aspect=width/h, k=width/radius;
        if(ratio>=1.5&&ratio<=10&&aspect>=20&&aspect<=125)
            return new Estimate(MAYNORD,h*(1.8-.051*ratio+.0084*aspect));
        if(k>=BR[0]&&k<=BR[BR.length-1]){
            int i=1;
            while(k>BR[i])i++;
            return new Estimate(ALTUNIN,h*(EPS[i-1]+(EPS[i]-EPS[i-1])*(k-BR[i-1])/(BR[i]-BR[i-1])));
        }
        // FHWA recommends lower-bound substitution for tighter/deeper channels.
        if(ratio<=10&&aspect<=125)
            return new Estimate(LIMITED,h*(1.8-.051*max(1.5,ratio)+.0084*max(20,aspect)));
        return new Estimate(BACKGROUND,0);
    }

    // Strip depths (m) and positive effective 1/n values. Scale the trial shape
    // back to its original wet conveyance so the whole reach retains the same Q.
    private static double capacity(double[] h,double[] factor) {
        double k=0;
        for(int j=0;j<h.length;j++) k+=factor[j]*h[j]*cbrt(h[j]*h[j]);
        return k;
    }

    static double redistribute(double[] h,double[] factor,double width,int sign,double target) {
        double base=0,k=capacity(h,factor);
        for(double v:h)base=max(base,v);
        if(target<=base||k<=0)return base;
        double[] lobe=new double[h.length],trial=new double[h.length],result=h.clone();
        double slope=SandBank.REPOSE*width/h.length;
        for(int j=0;j<h.length;j++){
            double outside=sign*(1-2*(j+.5)/h.length);
            double x=(outside-.66)/.28;
            lobe[j]=base*exp(-.5*x*x);
        }
        // Keep a background channel even if the target would require a very
        // narrow jet. Never steepen a face past repose or its initial gradient.
        double lo=0,hi=.8,achieved=base;
        for(int step=0;step<32;step++){
            double a=.5*(lo+hi),peak=0;
            for(int j=0;j<h.length;j++)trial[j]=(1-a)*h[j]+a*lobe[j];
            double rescale=pow(k/capacity(trial,factor),.6);
            boolean safe=true;
            for(int j=0;j<h.length;j++){
                trial[j]*=rescale;
                peak=max(peak,trial[j]);
                if(j>0&&abs(trial[j]-trial[j-1])>max(slope,abs(h[j]-h[j-1]))+1e-10)safe=false;
            }
            if(!safe||peak>target)hi=a;
            else {
                lo=a;
                if(peak>achieved){
                    achieved=peak;
                    System.arraycopy(trial,0,result,0,h.length);
                }
            }
        }
        System.arraycopy(result,0,h,0,h.length);
        return achieved;
    }

    private static double smooth(double t) {return t*t*(3-2*t);}

    void apply(Valley v,Structures works,double[] bend,double[] factor,double[] surface,double[] depth,double[] bed) {
        if(info!=null)throw new IllegalStateException("Scour already applied");
        info=ByteBuffer.allocate(v.n*7*4).order(ByteOrder.LITTLE_ENDIAN);
        log.add("start_m,end_m,sign,reference_m,radius_m,width_m,mean_m,method,bend_target_m,anchor_m,base_max_at_anchor_m,seed_max_at_anchor_m,changed_sections");
        boolean[] blocked=new boolean[v.n];
        for(int i=0;i<v.n;i++){
            blocked[i]=works.loss[i]!=0;
            for(int j=i*M;j<(i+1)*M;j++)
                if(works.open[j]!=1||works.resistance[j]!=1||Double.isFinite(works.sillDepth[j]))blocked[i]=true;
            info.putFloat(i*28,(float)v.curvature[i]).putFloat(i*28+4,blocked[i]?STRUCTURE:BACKGROUND);
        }
        for(var arc:GridStudy.bends(v.curvature,v.width,blocked)){
            int a=arc.start(),b=arc.end(),anchor=a,ref=a;
            // Lowest curvature at or just above the entry, within one local width.
            for(int i=a-1;i>=0 && v.s[a]-v.s[i]<=v.width[a] && !blocked[i];i--)
                if(abs(v.curvature[i])<abs(v.curvature[ref]))ref=i;
            double angle=0,H=0,W=v.width[ref];
            for(int j=0;j<M;j++)H+=depth[ref*M+j]/M;
            for(int i=a;i<=b;i++){
                angle+=abs(v.curvature[i])*Valley.STEP;
                if(arc.sign()*bend[i]>arc.sign()*bend[anchor])anchor=i;
            }
            if(arc.sign()*bend[anchor]<=0)continue;
            double R=(v.s[b]-v.s[a]+Valley.STEP)/angle;
            Estimate estimate=estimate(R,W,H);
            if(estimate.method()==BACKGROUND)continue;
            int changed=0;
            double initialPeak=0,actualPeak=0;
            for(int i=a;i<=b;i++){
                info.position(i*28+4);
                info.putFloat(estimate.method()).putFloat((float)estimate.maximum()).putFloat((float)R)
                    .putFloat((float)W).putFloat((float)H).putFloat((float)v.s[anchor]);
                // Taper to zero at half-cell boundaries. Do not deepen the
                // opposite side of an S bend before the flow changes direction.
                double phase=i<=anchor?(i-a+.5)/(anchor-a+.5):(b-i+.5)/(b-anchor+.5);
                double weight=smooth(phase)*max(0,bend[i]/bend[anchor]);
                double[] h=Arrays.copyOfRange(depth,i*M,(i+1)*M);
                double peak=0;
                for(double d:h)peak=max(peak,d);
                double goal=peak+(estimate.maximum()-peak)*weight;
                double achieved=redistribute(h,Arrays.copyOfRange(factor,i*M,(i+1)*M),v.width[i],arc.sign(),goal);
                if(achieved>peak+1e-8){
                    for(int j=0;j<M;j++)bed[i*M+j]=surface[i]-h[j];
                    changed++;
                }
                if(i==anchor){initialPeak=peak;actualPeak=achieved;}
            }
            log.add(String.format(Locale.ROOT,"%.1f,%.1f,%d,%.1f,%.4f,%.4f,%.4f,%d,%.5f,%.1f,%.5f,%.5f,%d",
                v.s[a],v.s[b],arc.sign(),v.s[ref],R,W,H,estimate.method(),estimate.maximum(),v.s[anchor],
                initialPeak,actualPeak,changed));
        }
    }

    void write(Path out)throws IOException {
        Files.write(out.resolve("scour.bin"),info.array());
        Files.write(out.resolve("bends.csv"),log);
    }
}
