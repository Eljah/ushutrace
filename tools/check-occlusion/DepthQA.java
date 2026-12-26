package ru.eljah.ushu;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.River;
import static java.lang.Math.*;

/** Replay the exact 40ms browser ticks on the JVM, project shoulder positions
 * independently of Raft and test for the correct sleeves in the actual WebGL pixels. */
public class DepthQA {
    record P(double x, double y, double depth) {}
    record Segment(P a,P b) {
        double at(double x, double y) {
            double dx=b.x-a.x, dy=b.y-a.y;
            double t=((x-a.x)*dx+(y-a.y)*dy)/max(.0001,dx*dx+dy*dy);
            if (t<.04 || t>.94 || hypot(a.x+dx*t-x,a.y+dy*t-y)>4.0) return -99;
            return a.depth+(b.depth-a.depth)*t;
        }
    }
    static P project(RowPose.Point p,int deg){
        double sn=sin(toRadians(deg)),cs=cos(toRadians(deg));
        double f=cs*p.y-sn*p.x, k=(900/6.95)/(1+f*.061-p.z*.053);
        return new P(800+(cs*p.x+sn*p.y)*k,486-(.65*f+.76*p.z)*k,-f+.85*p.z);
    }
    static int id(BufferedImage im,int x,int y){
        int rgb=im.getRGB(x,y),r=rgb>>16&255,g=rgb>>8&255,b=rgb&255;
        return (r>220&&g<30&&b>220)?1:(r<30&&g>220&&b>220)?-1:0;
    }
    static RowPose[] replay(int ms,boolean reverse){
        RowPose[] poses=new RowPose[6];
        Boat b=new Boat(new River());
        double t=0;
        for(int i=0;i<6;i++){
            poses[i]=new RowPose();
            poses[i].update(b,i,i,t);
        }
        for(int j=0;j<ms;j+=40) {
            double step=(min(40,ms-j)/1000f)*.68; t+=step;
            for(int i=0;i<6;i++)if (t>.041*i)b.stroke(i,reverse);
            b.rehearse(step);
            for(int i=0;i<6;i++)poses[i].update(b,i,i,t);
        }
        return poses;
    }
    static int shoulder(BufferedImage im,RowPose.Arm a,int d,int side){
        P p=project(a.root,d),q=project(a.elbow,d);
        int hits=0;
        for(int k=0;k<7;k++) {
            int x=(int)round(p.x+(q.x-p.x)*k*.08);
            int y=(int)round(p.y+(q.y-p.y)*k*.08-1);
            for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++) if(id(im,x+dx,y+dy)==side)hits++;
        }
        return hits;
    }
    static Segment[] arm(RowPose.Arm a,int d){
        P root=project(a.root,d),elbow=project(a.elbow,d),hand=project(a.hand,d);
        return new Segment[]{new Segment(root,elbow),new Segment(elbow,hand)};
    }
    public static void main(String... args) throws Exception {
        RowPose[] poses=replay(Integer.parseInt(args[1]),args.length>2);
        int seen=0,good=0,bad=0;
        for (int d:new int[]{90,270,135,225}) {
            File file=new File(args[0], "view-"+d+".png");

            BufferedImage im=ImageIO.read(file);
            int side=d==90?1:-1;
            int[] hits=new int[6];
            int ok=0,wrong=0;
            for (int i=0;i<6;i++) {
                RowPose r=poses[i];
                RowPose.Arm left=r.side<0?r.out:r.in,right=r.side>0?r.out:r.in;
                if (d==90 || d==270) {
                    hits[i]=shoulder(im,d==90?right:left,d,side);
                    if (hits[i]>=35)seen++;
                }
                P p=project(r.neck,d);
                Segment[] a=arm(left,d),b=arm(right,d);
                for(int y=(int)p.y-100;y<p.y+100;y++)for(int x=(int)p.x-120;x<p.x+120;x++){
                    int sleeve=id(im,x,y);
                    if (sleeve==0)continue;
                    double l=max(a[0].at(x,y),a[1].at(x,y)),rr=max(b[0].at(x,y),b[1].at(x,y));
                    if (min(l,rr)<-90 || abs(rr-l)<.15)continue;
                    if(sleeve==signum(rr-l))ok++;else wrong++;
                }
            }
            if(d==90 || d==270) System.out.println(d+"° shoulder samples by seat (175 max): "+java.util.Arrays.toString(hits));
            System.out.println(d+"° crossed sleeve pixels near/far: "+ok+"/"+wrong);
            good+=ok;bad+=wrong;
        }
        System.out.println("Visible shoulders "+seen+"/12, correct sleeve intersections "+(good+bad==0?"none sampled":good+"/"+(good+bad)));
        if (Integer.parseInt(args[1])>0 && good==0) throw new AssertionError("No overlapping sleeves measured");
        if (bad!=0) throw new AssertionError("A sleeve incorrectly covered a nearer one");
        if (seen<12) throw new AssertionError("At least one shoulder was obscured");
    }
}
