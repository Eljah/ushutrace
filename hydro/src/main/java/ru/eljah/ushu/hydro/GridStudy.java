package ru.eljah.ushu.hydro;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static java.lang.Math.*;

/** Spatial sensitivity on the fixed-bank, May game scenario. No production data are overwritten. */
public final class GridStudy {
    private GridStudy() {}
    private static final int M=17, EPOCH=8, STEPS=16;
    private static final double EPS=1e-9;
    private static final String[] PHASE={"entry","apex","exit","exit_minus_entry"};

    record Bend(int start,int peak,int end,int sign) {}

    // Segment the original geometry just once, independently of the calculated velocities.
    static List<Bend> bends(double[] k,double[] width,boolean[] nearSite) {
        if(width.length!=k.length||nearSite.length!=k.length)throw new IllegalArgumentException("Axis");
        List<Bend> out=new ArrayList<>();
        for(int a=0;a<k.length;){
            if(abs(k[a])<=EPS){a++;continue;}
            int sign=k[a]>0?1:-1,b=a;
            while(b+1<k.length&&sign*k[b+1]>EPS)b++;
            boolean blocked=false;
            int peak=a;
            double angle=0;
            for(int i=a;i<=b;i++){
                blocked|=nearSite[i];
                angle+=abs(k[i])*Valley.STEP;
                if(abs(k[i])>abs(k[peak])||abs(k[i])==abs(k[peak])&&abs(2*i-a-b)<abs(2*peak-a-b))peak=i;
            }
            if(!blocked&&a>0&&b<k.length-1&&angle>=toRadians(30)&&abs(k[peak])*width[peak]>=BendMetrics.STRONG
                &&BendMetrics.stable(k,peak))out.add(new Bend(a,peak,b,sign));
            a=b+1;
        }
        return out;
    }

    // Positive = towards the outside. Fraction of the full channel width.
    static double core(double[] along,double[] cross,int start,int m,int sign) {
        if(m<1||start<0||m>min(along.length,cross.length)-start||abs(sign)!=1)
            throw new IllegalArgumentException("Core grid");
        double peak=0;
        for(int j=start;j<start+m;j++)peak=max(peak,hypot(along[j],cross[j]));
        if(!(peak>0&&Double.isFinite(peak)))throw new IllegalArgumentException("No moving water");
        double weight=0,moment=0;
        for(int j=0;j<m;j++){
            double excess=max(0,hypot(along[start+j],cross[start+j])-.9*peak);
            moment+=excess*(.5-(j+.5)/m);
            weight+=excess;
        }
        return sign*moment/weight;
    }

    // Two half-width strips carry the same total discharge as the reconstructed strip.
    static double combine(double h1,double h2,double u1,double u2){
        return h1+h2==0?0:(h1*u1+h2*u2)/(h1+h2);
    }

    private static Morph.Frame[] run(Valley v,Structures structures,int steps,List<String> checks){
        Morph.Frame[] frames=new Morph.Frame[2];
        Morph.runSteps(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,
            structures.across,EPOCH,null,structures,steps,f->{
                if(!(f.maxFluxError()<1e-6&&abs(f.residualM3())<1e-4&&f.maxHeadError()<1e-7&&f.maxFroude()<1))
                    throw new IllegalStateException("Invalid hydraulics at epoch "+f.epoch());
                checks.add(String.format(Locale.ROOT,"%d,%d,%d,%.9g,%d,%d,%d,%.9g",
                        structures.across,steps,f.epoch(),f.maxFroude(),f.dryCells(),f.clippedCrossCells(),
                        f.limitedTransfers(),f.residualM3()));
                if(f.epoch()==0||f.epoch()==EPOCH){
                    System.out.printf(Locale.ROOT,"grid=%d steps=%d epoch=%d Fr=%.6f dry=%d clipped=%d limited=%d residual=%.5g%n",
                        structures.across,steps,f.epoch(),f.maxFroude(),f.dryCells(),f.clippedCrossCells(),f.limitedTransfers(),f.residualM3());
                    frames[f.epoch()==0?0:1]=f;
                }
            });
        return frames;
    }

    private static void statistics(List<String> report,int epoch,String metric,String grid,double[] values,double deadband){
        double squares=0,sum=0;
        int positive=0,negative=0,n=values.length;
        if(n==0)throw new IllegalArgumentException("Empty sample");
        double[] a=values.clone();
        for(double x:a){
            if(!Double.isFinite(x))throw new IllegalArgumentException("Non-finite value");
            squares+=x*x;sum+=x;
            if(x>deadband)positive++;
            if(x< -deadband)negative++;
        }
        Arrays.sort(a);
        double median=.5*(a[(n-1)/2]+a[n/2]);
        for(int i=0;i<n;i++)a[i]=abs(a[i]);
        Arrays.sort(a);
        report.add(String.format(Locale.ROOT,"%d,%s,%s,%d,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g,%d,%d",
            epoch,metric,grid,n,sum/n,median,sqrt(squares/n),a[(int)ceil(.95*n)-1],a[n-1],deadband,positive,negative));
    }

    private static void fields(List<String> report,List<String> extremes,double[] s,String label,
                               Morph.Frame a,Morph.Frame b) {
        int n=a.depth().length;
        boolean sameGrid=b.depth().length==n;
        int m=n/s.length;
        double[][] difference=new double[3][n];
        for(int p=0;p<n;p++){
            int j=sameGrid?p:2*p,k=sameGrid?p:j+1;
            double left=b.depth()[j],right=b.depth()[k];
            difference[0][p]=(left+right)*.5-a.depth()[p];
            difference[1][p]=(sameGrid?b.along()[p]:combine(left,right,b.along()[j],b.along()[k]))-a.along()[p];
            difference[2][p]=(sameGrid?b.cross()[p]:combine(left,right,b.cross()[j],b.cross()[k]))-a.cross()[p];
        }
        String[] names={"depth_m","along_ms","cross_ms"};
        for(int i=0;i<names.length;i++){
            double[] d=difference[i];
            statistics(report,a.epoch(),names[i],label,d,EPS);
            int peak=0;
            for(int j=1;j<n;j++)if(abs(d[j])>abs(d[peak]))peak=j;
            extremes.add(String.format(Locale.ROOT,"%d,%s,%s,%.3f,%d,%d,%.9g",a.epoch(),names[i],label,
                s[peak/m],peak%m+1,m,d[peak]));
        }
    }

    private static void positions(List<String> report,List<String> detail,List<Bend> turns,
                                  double[] s,Morph.Frame coarse,Morph.Frame fine){
        int e=coarse.epoch();
        double[][] a=new double[4][turns.size()],b=new double[4][turns.size()];
        for(int i=0;i<turns.size();i++){
            Bend r=turns.get(i);
            int[] index={r.start,r.peak,r.end};
            for(int j=0;j<3;j++){
                int start=index[j]*M;
                a[j][i]=core(coarse.along(),coarse.cross(),start,M,r.sign);
                b[j][i]=core(fine.along(),fine.cross(),start*2,2*M,r.sign);
            }
            a[3][i]=a[2][i]-a[0][i];
            b[3][i]=b[2][i]-b[0][i];
            detail.add(String.format(Locale.ROOT,"%d,%d,%.0f,%.0f,%.0f,%.9g,%.9g,%.9g,%.9g,%.9g,%.9g",
                e,r.sign,s[r.start],s[r.peak],s[r.end],a[0][i],a[1][i],a[2][i],b[0][i],b[1][i],b[2][i]));
        }
        for(int j=0;j<4;j++){
            String name=PHASE[j]+"_width_fraction";
            double[] delta=new double[turns.size()];
            for(int i=0;i<delta.length;i++)delta[i]=b[j][i]-a[j][i];
            statistics(report,e,name,"17",a[j],.01);
            statistics(report,e,name,"34",b[j],.01);
            statistics(report,e,name,"34_minus_17",delta,.01);
        }
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("GridStudy hydro/data output");
        Path data=Path.of(args[0]),out=Files.createDirectories(Path.of(args[1]));
        Valley v=new Valley(Valley.read(data.resolve("osm.csv"),data.resolve("width.csv")),
            new Terrain(data.resolve("N56E048.hgt.gz")));
        Structures works=Structures.read(v,M,data.resolve("structures.csv"));
        boolean[] nearSite=new boolean[v.n];
        for(var site:works.sites)for(int i=0;i<v.n;i++)if(abs(site.s()-v.s[i])<=30)nearSite[i]=true;
        List<Bend> turns=bends(v.curvature,v.width,nearSite);
        System.out.println("Turns="+turns.size()+" Right="+turns.stream().filter(t->t.sign>0).count());
        List<String> checks=new ArrayList<>(),extremes=new ArrayList<>();
        checks.add("across,steps,epoch,max_froude,dry,clipped_cross,limited_transfers,residual_m3");
        extremes.add("epoch,metric,grid,station_m,strip_from_left,across,signed_difference");
        Structures fine=Structures.read(v,2*M,data.resolve("structures.csv"));
        Morph.Frame[] a=run(v,works,STEPS,checks),b=run(v,fine,STEPS,checks);
        List<String> summary=new ArrayList<>(),detail=new ArrayList<>();
        summary.add("epoch,metric,grid,count,mean,median,rms,p95_abs,max_abs,deadband,positive_n,negative_n");
        detail.add("epoch,turn_sign,entry_m,apex_m,exit_m,entry17,apex17,exit17,entry34,apex34,exit34");
        for(int i=0;i<a.length;i++){
            fields(summary,extremes,v.s,"34_to_17_minus_17",a[i],b[i]);
            positions(summary,detail,turns,v.s,a[i],b[i]);
        }
        Morph.Frame[] control=run(v,fine,STEPS*2,checks);
        fields(summary,extremes,v.s,"34x32_to_17_minus_17x16",a[1],control[1]);
        fields(summary,extremes,v.s,"34x32_minus_34x16",b[1],control[1]);
        Files.write(out.resolve("grid-checks.csv"),checks);
        Files.write(out.resolve("grid-extremes.csv"),extremes);
        Files.write(out.resolve("grid-study.csv"),summary);
        Files.write(out.resolve("grid-bends.csv"),detail);
    }
}
