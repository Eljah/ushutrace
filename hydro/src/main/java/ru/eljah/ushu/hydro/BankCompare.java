package ru.eljah.ushu.hydro;

import java.nio.file.*;
import java.util.*;
import ru.eljah.ushu.hydro.BankAtlas.Fields;
import static java.lang.Math.*;
import static ru.eljah.ushu.hydro.BankStudy.M;

/** Keep the original axis and bend classification for every paired comparison. */
public final class BankCompare {
    private BankCompare(){}
    private static final class ErrorStats {
        int n,index,overCm;
        double square,peak;
        void record(int p,double delta){
            square+=delta*delta;n++;
            if(abs(delta)>.01)overCm++;
            if(abs(delta)>peak){peak=abs(delta);index=p;}
        }
        String values(Valley v){
            return String.format(Locale.ROOT,",%.9g,%.9g,%.1f,%d,%d",sqrt(square/n),peak,v.s[index/M],1+index%M,overCm);
        }
    }

    // Eight strips per side, including dry strips, excluding the common centre.
    static double mean(Fields f,int i,int side,double width,boolean speed){
        double sum=0,w=0;
        for(int j=0;j<M/2;j++){
            int p=i*M+(side==0?j:M-1-j);
            double cell=width/M+(j==0?f.toe()[2*i+side]:0);
            sum+=cell*(speed?f.speed(p):f.h()[p]);w+=cell;
        }
        return sum/w;
    }

    // Strips 2..4 have the same horizontal footprint even when the edge moves.
    static double change(Fields first,Fields f,int i,int side){
        double dz=0;
        for(int j=1;j<=3;j++){
            int p=i*M+(side==0?j:M-1-j);
            dz+=f.z()[p]-first.z()[p];
        }
        return dz/3;
    }

    private static String stats(Valley v,int e,String model,Fields zero,Fields a,Fields f){
        int n=0,deeper=0,faster=0,inBar=0,outScour=0,both=0,outerToe=0,outerCrest=0,split=0;
        ErrorStats depth=new ErrorStats(),crest=new ErrorStats(),speed=new ErrorStats();
        for(int i=0;i<v.n;i++){
            int channels=0;
            for(int j=0;j<M;j++){
                int p=i*M+j;
                if(f.h()[p]>0&&(j==0||f.h()[p-1]<=0))channels++;
                depth.record(p,f.h()[p]-a.h()[p]);
                speed.record(p,f.speed(p)-a.speed(p));
            }
            if(channels>1)split++;
            for(int side=0;side<2;side++)
                crest.record(i*M+side*(M-1),f.crest()[2*i+side]-a.crest()[2*i+side]);
            if(abs(v.curvature[i])*v.width[i]<BendMetrics.STRONG||!BendMetrics.stable(v.curvature,i))continue;
            int out=v.curvature[i]>0?0:1,in=1-out;
            n++;
            double w=v.width[i];
            if(mean(f,i,out,w,false)>mean(f,i,in,w,false)+1e-9)deeper++;
            if(mean(f,i,out,w,true)>mean(f,i,in,w,true)+1e-9)faster++;
            if(f.toe()[2*i+out]-f.toe()[2*i+in]>.001)outerToe++;
            if(f.crest()[2*i+out]-f.crest()[2*i+in]>.01)outerCrest++;
            boolean bar=change(zero,f,i,in)>.01,scour=change(zero,f,i,out)<-.01;
            if(bar)inBar++;
            if(scour)outScour++;
            if(bar&&scour)both++;
        }
        return String.format(Locale.ROOT,"%d,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d",e,model,split,n,
            deeper,faster,inBar,outScour,both,outerToe,outerCrest)+depth.values(v)+speed.values(v)+crest.values(v);
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=5)throw new IllegalArgumentException("BankCompare hydro/data fixed/s16 mobile/s16 mobile/s32 epochs");
        Valley v=BankStudy.valley(Path.of(args[0]));
        Path fixed=Path.of(args[1]),mobile=Path.of(args[2]),fine=Path.of(args[3]);
        Fields zero=BankAtlas.read(fixed,0,v.n,false);
        System.out.println("epoch,model,split_sections,stable,outer_deeper,outer_faster,inner_deposit_gt_cm,outer_scour_gt_cm,both,outer_toe_lead_gt_mm,outer_crest_lead_gt_cm"
            +",depth_rms_m,depth_max_m,depth_s_m,depth_strip,depth_gt_cm,speed_rms_ms,speed_max_ms,speed_s_m,speed_strip,speed_gt_cm_s,crest_rms_m,crest_max_m,crest_s_m,crest_strip,crest_gt_cm");
        for(String part:args[4].split(",")){
            int e=Integer.parseInt(part);
            Fields a=BankAtlas.read(fixed,e,v.n,false),b=BankAtlas.read(mobile,e,v.n,true),
                c=BankAtlas.read(fine,e,v.n,true);
            System.out.println(stats(v,e,"fixed16",zero,a,a));
            System.out.println(stats(v,e,"mobile16",zero,a,b));
            System.out.println(stats(v,e,"mobile32",zero,b,c));
        }
    }
}
