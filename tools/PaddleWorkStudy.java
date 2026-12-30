package ru.eljah.ushu;

import java.util.Arrays;
import java.io.PrintWriter;
import java.util.Locale;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.StrokeLimits;

/** Paired with a metered copy of Boat. Run java tools/CrewStudy.java --boat. */
public final class PaddleWorkStudy {
    private static final class Pool implements Flow {
        public double left(double s){return -150;}
        public double right(double s){return 150;}
        public double width(double s){return 300;}
        public double center(double s){return 0;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return 2;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 0;}
        public double direction(double s){return 0;}
    }
    private static void command(Boat b,int seat,double factor) {
        if(factor==0){
            b.stroke(seat,false);
            return;
        }
        double length=Race.voiceLength(seat,1.72);
        double center=StrokeLimits.centre(seat,length);
        double[] x={StrokeLimits.OUTBOARD,StrokeLimits.OUTBOARD};
        double[] y={center+length/2,center-length/2};
        double seconds=length/StrokeLimits.voicePace(length,factor);
        b.stroke(seat,x,y,2,seconds,StrokeLimits.intensity(b.gestureLength(seat,x,y,2),seconds));
    }
    private static double run(double factor) {
        Boat b=new Boat(new Pool(),true);
        for(int i=0;i<6;i++)b.setCrew(i,69,1,1);
        b.reset(0,0);
        double origin=0;
        for(int k=0;k<960;k++){
            if(k==480){
                origin=b.y;
                Arrays.fill(b.driveWork,0);
            }
            if(k%6==0)for(int i=0;i<6;i++)command(b,i,factor);
            for(int j=0;j<2;j++){
                b.beginStep(1./120,null);
                b.endStep(1./120);
            }
        }
        System.out.printf(Locale.ROOT,"%.2f  %.3f ",factor,(b.y-origin)/8);
        double mean=0;
        for(double work:b.driveWork){
            System.out.printf(Locale.ROOT," %6.1f",work/8);
            mean+=work/48;
        }
        System.out.printf(Locale.ROOT," %8.3f%n",mean);
        return mean;
    }
    // No idle blade gets a free stroke when the captain changes pace.
    private static void trace(PrintWriter output) {
        Boat b=new Boat(new Pool(),true);
        for(int i=0;i<6;i++)b.setCrew(i,69,1,1);
        b.reset(0,0);
        for(int k=0;k<60*24;k++){
            if(k%6==0)for(int i=0;i<6;i++)command(b,i,k<720?0:1.26);
            for(int j=0;j<2;j++){
                b.beginStep(1./120,null);
                b.endStep(1./120);
            }
            if((k+1)%60==0){
                for(double w:b.driveWork)output.print(w+" ");
                output.println();
                Arrays.fill(b.driveWork,0);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        System.out.println("factor  m/s      W0     W1     W2     W3     W4     W5  mean(W)");
        try(PrintWriter out=new PrintWriter(args[0],"UTF-8")){trace(out);}
        double normal=run(0),easy=run(1),pass=run(1.08),brisk=run(1.12),fast=run(1.26);
        if(!(easy>0&&easy<normal&&normal<pass&&pass<brisk&&brisk<fast))
            throw new AssertionError("Revisit the power calibration in docs/crew-effort.md");
    }
}
