package ru.eljah.ushu;

import ru.eljah.ushu.sim.GeoRiver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static java.lang.Math.*;

/** Headless route search on the core test classpath. Pass --level to verify
 * the chosen level, or one or more launch stations in metres for a replay. */
public final class BendScout {
    private static final int STEP=5, HALF=30, LENGTH=600;
    private static final double DT=1./60;

    private static byte[] asset(String path)throws IOException{
        try(InputStream in=BendScout.class.getResourceAsStream("/assets/"+path);
            ByteArrayOutputStream dst=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("Missing "+path);
            byte[] buf=new byte[8192];
            for(int k;(k=in.read(buf))>0;)dst.write(buf,0,k);
            return dst.toByteArray();
        }
    }

    private static final class Bend {
        final int s;
        final double turn,inner,outer,score;
        Bend(GeoRiver r,int s,double degrees){
            this.s=s;
            turn=degrees;
            // Heading is clockwise from north. The right bank is inside a right turn.
            boolean right=turn>0;
            inner=BendCourse.depth(r,s,right);
            outer=BendCourse.depth(r,s,!right);
            score=abs(turn)*min(1.8,outer-inner);
        }
    }

    private static final class Reach {
        final int start;
        final List<Bend> bends=new ArrayList<>();
        double score;
        Reach(GeoRiver r){
            start=(int)r.origin();
            List<Bend> peaks=new ArrayList<>();
            for(int s=HALF;s<=LENGTH-HALF;s+=STEP){
                double angle=BendCourse.turn(r,s);
                if(abs(angle)<65)continue;
                Bend b=new Bend(r,s,angle);
                if(b.outer-b.inner>=.25&&b.outer>=1.3*b.inner)peaks.add(b);
            }
            // Do not score the same bend several times with shifted windows.
            peaks.sort(Comparator.comparingDouble((Bend b)->b.score).reversed());
            for(Bend b:peaks){
                boolean overlaps=false;
                for(Bend other:bends)if(abs(other.s-b.s)<2*HALF)overlaps=true;
                if(!overlaps)bends.add(b);
            }
            bends.sort(Comparator.comparingInt(b->b.s));
            double previous=0;
            int changes=0;
            for(Bend b:bends){
                if(previous*b.turn<0)changes++;
                previous=b.turn;
                score+=b.score;
            }
            if(changes<2)score=0;
            else score*=1+.12*changes;
        }
        void show(){
            System.out.printf(Locale.ROOT,"start=%d score=%.0f",start,score);
            for(Bend b:bends)System.out.printf(Locale.ROOT,"  %d:%+.0fdeg/%.2f:%.2fm",start+b.s,b.turn,b.inner,b.outer);
            System.out.println();
        }
    }

    private static boolean run(Reach reach,byte[] data,String inventory){
        Race r=new Race(new GeoRiver(data,reach.start),inventory);
        for(int i=0;i<6;i++){
            Crew.Friend p=Crew.TEAM[i];
            r.boat.setCrew(i,p.kg,.01*p.power,.01*p.skill);
        }
        r.boat.reset();
        Pilot pilot=new Pilot();
        double furthest=0,when=0,ground=0;
        while(!r.done&&r.time<520&&r.time-when<25){
            pilot.steer(r);
            r.step(DT);
            if(r.boat.grounded())ground+=DT;
            if(r.station>furthest+1){furthest=r.station;when=r.time;}
        }
        boolean clean=r.done&&r.penalty()==0&&r.hits==r.gaps.length&&ground==0;
        System.out.printf(Locale.ROOT,"%s at %.1f m in %.2f s, gaps=%d/%d, wood=%d, bank=%d, grounded=%.2f s  ",
                clean?"PASS":r.done?"FINISH":"STOP",r.station,r.time,r.hits,r.gaps.length,r.treeContacts,r.boat.contacts,ground);
        reach.show();
        return clean;
    }

    private static boolean nearby(List<Reach> reaches,Reach target,int separation){
        for(Reach r:reaches)if(abs(r.start-target.start)<separation)return true;
        return false;
    }

    public static void main(String[] args)throws IOException{
        byte[] data=asset("yushut.bin");
        String wood=new String(asset("wood.json"),StandardCharsets.UTF_8);
        if(args.length>0){
            for(String arg:args){
                boolean level=arg.equals("--level");
                int s=level?BendCourse.ORIGIN:Integer.parseInt(arg);
                Reach reach=new Reach(new GeoRiver(data,s));
                if(s!=reach.start)throw new IllegalArgumentException("Invalid launch station: "+s);
                boolean clean=run(reach,data,wood);
                if(level){
                    if(!clean||reach.bends.size()!=BendCourse.APEX.length)
                        throw new IllegalStateException("Check the selected reach and its bends");
                    for(int i=0;i<reach.bends.size();i++)if(reach.bends.get(i).s!=BendCourse.APEX[i])
                        throw new IllegalStateException("Bend mismatch at index "+i);
                }
            }
            return;
        }
        int n=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
        List<Reach> ranked=new ArrayList<>();
        int scanned=0;
        for(int s=25;s+LENGTH+50<n*STEP;s+=STEP){
            GeoRiver r=new GeoRiver(data,s);
            if(r.origin()!=s)continue;
            scanned++;
            Reach reach=new Reach(r);
            if(reach.score>0)ranked.add(reach);
        }
        ranked.sort(Comparator.comparingDouble((Reach r)->r.score).reversed());
        System.out.println("Surveyed "+scanned+" starts at 5 m spacing, "+ranked.size()+" with contrasting alternating bends.");
        System.out.println("Absolute station in metres, positive degrees right, depths inside:outside.");
        int tested=0;
        List<Reach> passed=new ArrayList<>();
        for(Reach r:ranked){
            if(nearby(passed,r,LENGTH))continue;
            tested++;
            if(run(r,data,wood))passed.add(r);
            if(passed.size()==8)break;
        }
        System.out.println("Clean runs "+passed.size()+"/"+tested);
    }
}
