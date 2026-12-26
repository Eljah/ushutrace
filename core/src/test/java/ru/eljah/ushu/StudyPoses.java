package ru.eljah.ushu;

import java.util.Locale;
import org.junit.Test;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import static java.lang.Math.*;
import static org.junit.Assert.*;

/** Opt-in art study, without graphics or assets. See docs/pose-study.md. */
public final class StudyPoses {
    private static final int FPS=60, BINS=1501;
    private static final double UNIT=.001;

    private enum Motion {
        REST, FORWARD, REVERSE, WIDE, CLOSE;
        void start(Boat b,int seat) {
            switch(this) {
                case REST: break;
                case FORWARD: case REVERSE: assertTrue(b.stroke(seat,this==REVERSE)); break;
                case WIDE:
                    assertTrue(b.stroke(seat,new double[]{.35,.80,1.05,.80,.35},
                        new double[]{.95,.60,0,-.60,-.95},5,.61)); break;
                case CLOSE:
                    assertTrue(b.stroke(seat,new double[]{1.05,.62,.35,.62,1.05},
                        new double[]{-.95,-.60,0,.60,.95},5,.61)); break;
            }
        }
    }

    // RiverView projection, level boat, centred orbit, zoom=1.
    private static double projected(RowPose.Point a,RowPose.Point b,double length,double sn,double cs) {
        double ya=a.y*cs-a.x*sn, yb=b.y*cs-b.x*sn;
        double da=1+.061*ya-.053*a.z, db=1+.061*yb-.053*b.z;
        double dx=(a.x*cs+a.y*sn)/da-(b.x*cs+b.y*sn)/db;
        double dy=(.65*ya+.76*a.z)/da-(.65*yb+.76*b.z)/db;
        return sqrt(dx*dx+dy*dy)*(.5*(da+db))/length;
    }

    private static void print(String format,Object... args) {
        System.out.printf(Locale.ROOT,format,args);
    }

    private static final class Distribution {
        final int[] hist=new int[BINS];
        void add(double ratio) {
            if(!Double.isFinite(ratio)||ratio<0||ratio>1.5)throw new AssertionError(ratio);
            hist[(int)round(ratio/UNIT)]++;
        }
        void report(String name,int expected) {
            // Prefix sums give constant-time squared error for any contiguous class.
            int[] n=new int[BINS+1];
            double[] s=new double[BINS+1],ss=new double[BINS+1];
            for(int i=0;i<BINS;i++) {
                double q=i*UNIT;
                n[i+1]=n[i]+hist[i];
                s[i+1]=s[i]+hist[i]*q;
                ss[i+1]=ss[i]+hist[i]*q*q;
            }
            int total=n[BINS];
            assertEquals(expected,total);
            print("%n%s n=%d%n",name,total);
            for(int p:new int[]{1,5,10,25,50,75,90,95,99}) {
                int i=0;
                while(n[i+1]*100L<total*(long)p)i++;
                print(" p%d=%.3f",p,i*UNIT);
            }
            print("%n");
            for(int i:new int[]{150,200,250,500,750,900,950,1000,1001})
                print(" <%.3f=%.3f%%",i*UNIT,100.*n[i]/total);
            print("%n");

            // Exact least-squares partition of the binned samples in one dimension.
            double[][] cost=new double[5][BINS+1];
            int[][] cut=new int[5][BINS+1];
            for(double[] row:cost)java.util.Arrays.fill(row,Double.POSITIVE_INFINITY);
            cost[0][0]=0;
            for(int k=1;k<=4;k++) {
                for(int end=1;end<=BINS;end++)for(int start=0;start<end;start++) {
                    int count=n[end]-n[start];
                    if(count==0)continue;
                    double sum=s[end]-s[start];
                    double error=cost[k-1][start]+ss[end]-ss[start]-sum*sum/count;
                    if(error<cost[k][end]) {
                        cost[k][end]=error;
                        cut[k][end]=start;
                    }
                }
                double[] centres=new double[k];
                int end=BINS;
                for(int j=k;j>0;j--) {
                    int start=cut[j][end];
                    centres[j-1]=(s[end]-s[start])/(n[end]-n[start]);
                    end=start;
                }
                if(k>1)assertTrue(cost[k][BINS]<cost[k-1][BINS]);
                double rmse=evaluate("k="+k,total,centres);
                assertEquals(sqrt(cost[k][BINS]/total),rmse,1e-9);
            }
            evaluate("shared",total,.32,.68,.94);
        }
        double evaluate(String label,int total,double... centres) {
            int k=centres.length,low=0,high=0;
            int[] sizes=new int[k];
            double ss=0;
            for(int i=0,j=0;i<BINS;i++) {
                double q=UNIT*i;
                while(j+1<k&&q>(centres[j]+centres[j+1])*.5+1e-12)j++;
                sizes[j]+=hist[i];
                double error=q-centres[j];
                ss+=hist[i]*error*error;
                if(error<-.15-1e-12)low+=hist[i];
                if(error>.15+1e-12)high+=hist[i];
            }
            double rmse=sqrt(ss/total);
            print("%s rmse=%.5f C",label,rmse);
            for(double c:centres)print(" %.4f",c);
            print(" thresholds");
            for(int j=1;j<k;j++)print(" %.4f",(centres[j-1]+centres[j])*.5);
            print(" shares");
            for(int size:sizes)print(" %.2f%%",100.*size/total);
            print(" abs error >.15 %.2f%% (-%.2f%% +%.2f%%)%n",
                100.*(low+high)/total,100.*low/total,100.*high/total);
            return rmse;
        }
    }

    @Test public void compareSleeveTemplates() {
        Distribution upper=new Distribution(),lower=new Distribution();
        Boat b=new Boat(new River());
        for(int id=0;id<Crew.TEAM.length;id++)for(int seat=0;seat<6;seat++)for(Motion motion:Motion.values()) {
            b.reset();
            RowPose pose=new RowPose();
            pose.update(b,seat,id,0);
            motion.start(b,seat);
            for(int frame=1;frame<=FPS;frame++) {
                b.rehearse(1./FPS);
                pose.update(b,seat,id,frame/(double)FPS);
                for(int i=0;i<Turn.COUNT;i++) {
                    double sn=Turn.sin(i),cs=Turn.cos(i);
                    for(int arm=0;arm<2;arm++) {
                        RowPose.Arm a=arm==0?pose.out:pose.in;
                        upper.add(projected(a.root,a.elbow,RowPose.UPPER_ARM,sn,cs));
                        lower.add(projected(a.elbow,a.hand,RowPose.FOREARM,sn,cs));
                    }
                }
            }
            assertFalse(b.busy(seat));
        }
        int expected=Crew.TEAM.length*6*Motion.values().length*FPS*Turn.COUNT*2;
        upper.report("upper arm",expected);
        lower.report("forearm",expected);
    }
}
