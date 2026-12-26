package ru.eljah.ushu.hydro;

import java.nio.file.Path;
import java.util.Locale;

/** Optional offline comparison, independent of normal packaging. Use the
 * same tree inventory, discharge and valley for all three atlas solutions. */
public final class StructureStudy {
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        Expedition exp=new Expedition(Path.of(args[0]),Path.of(args[1]));
        Morph.Frame base=run(exp,null,Morph.SUBSTEPS);
        Morph.Frame full=run(exp,exp.structures,Morph.SUBSTEPS);
        Morph.Frame finer=run(exp,exp.structures,2*Morph.SUBSTEPS);
        System.out.println("osm,station_m,Q,depth0_max,depth_max,V0_max,V_max,upstream_rise_m,head_drop_m");
        for(var site:exp.structures.sites){
            int i=site.i();
            System.out.printf("%d,%.0f,%.5f,%.5f,%.5f,%.5f,%.5f,%.6f,%.6f%n",
                site.osm(),exp.v.s[i],exp.v.q[i],peak(base,i,true),peak(full,i,true),
                peak(base,i,false),peak(full,i,false),full.surface()[i-1]-base.surface()[i-1],
                full.surface()[i]-full.surface()[i+1]);
        }
        compare("depth",full.depth(),finer.depth());
        compare("along",full.along(),finer.along());
        compare("cross",full.cross(),finer.cross());
    }
    private static Morph.Frame run(Expedition exp, Structures works,int steps){
        Valley v=exp.v;
        Morph.Frame[] result={null};
        Morph.runSteps(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,Expedition.M,Expedition.EPOCHS,
            exp.wood,works,steps,f->{if(f.epoch()==Expedition.EPOCHS)result[0]=f;});
        return result[0];
    }
    private static double peak(Morph.Frame f,int i,boolean depth){
        double peak=0;
        for(int j=0;j<Expedition.M;j++){
            int p=i*Expedition.M+j;
            peak=Math.max(peak,depth?f.depth()[p]:Math.hypot(f.along()[p],f.cross()[p]));
        }
        return peak;
    }
    private static void compare(String name,double[] a,double[] b){
        double sum=0,max=0;
        for(int i=0;i<a.length;i++){
            double x=Math.abs(a[i]-b[i])*1000;
            max=Math.max(x,max);
            sum+=x*x;
        }
        System.out.printf("%s × 1000: RMS %.6f, max %.6f%n",name,Math.sqrt(sum/a.length),max);
    }
}
