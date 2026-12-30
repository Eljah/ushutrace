package ru.eljah.ushu;

import static java.lang.Math.*;

/** Conservative frustum test on the surveyed one-metre strips.
 * A reach behind the boat in chainage can be directly ahead in the camera. */
final class SceneWindow {
    static final int START=-25,END=650;
    private final boolean[][] ground=new boolean[2][END-START];
    int first,last,waterFirst,waterLast;
    private int start=START;

    boolean bank(int side,int s){return ground[side][s-start];}

    // Four screen edges, with padding for tree crowns and dangling roots.
    // At z>=0 the widest horizontal section of the frustum is at water level.
    private static int outside(double x,double y,double sn,double cs,double camera,
                               double half,double lens,double near,double far){
        double d=x*sn+y*cs,l=x*cs-y*sn-camera;
        double side=half*max(.33,1+d*lens)+7;
        return (d>far?1:0)|(d<near?2:0)|(l>side?4:0)|(l< -side?8:0);
    }

    void scan(BankProfile[][] banks,int from,double east,double north,double sn,double cs,
              double camera,double zoom,double width,double height,double base,double lens){
        scan(banks,from,START,east,north,sn,cs,camera,zoom,width,height,base,lens,.65);
    }

    void scan(BankProfile[][] banks,int from,int start,double east,double north,double sn,double cs,
              double camera,double zoom,double width,double height,double base,double lens){
        scan(banks,from,start,east,north,sn,cs,camera,zoom,width,height,base,lens,.65);
    }

    void scan(BankProfile[][] banks,int from,int start,double east,double north,double sn,double cs,
              double camera,double zoom,double width,double height,double base,double lens,double pitch){
        this.start=start;
        int end=start+END-START;
        double half=width*.5/zoom,rise=height-base;
        // A shallow viewing angle can put the horizon inside the frame.
        // In this case retain everything up to the survey boundary.
        double far=rise/max(.0001,pitch*zoom-rise*lens)+6;
        first=waterFirst=end;last=waterLast=start;
        int prevLeft=0,prevRight=0,prevWater=0;
        for(int s=start;s<=end;s++){
            BankProfile a=banks[0][s-from],b=banks[1][s-from];
            int outer=a.dist.length-1;
            double ax=a.east-east,ay=a.north-north,bx=b.east-east,by=b.north-north;
            double high=max(a.height[outer],b.height[outer]);
            double near=-max(11,(base/zoom+high)/pitch);
            int l=outside(ax,ay,sn,cs,camera,half,lens,near,far);
            int r=outside(bx,by,sn,cs,camera,half,lens,near,far);
            int left=l&outside(ax+a.de*a.dist[outer],ay+a.dn*a.dist[outer],sn,cs,camera,half,lens,near,far);
            int right=r&outside(bx+b.de*b.dist[outer],by+b.dn*b.dist[outer],sn,cs,camera,half,lens,near,far);
            // A flooded strip has standing trees between the old waterline
            // and the outer edge. A visible trunk can lie tens of metres
            // closer to the camera than both ends of the dry bank mesh.
            if(a.flood>0)left&=outside(ax-a.de*a.flood,ay-a.dn*a.flood,sn,cs,camera,half,lens,near,far);
            if(b.flood>0)right&=outside(bx-b.de*b.flood,by-b.dn*b.flood,sn,cs,camera,half,lens,near,far);
            // Adjacent sections can straddle a corner even when neither
            // has an endpoint on screen. Reject only on a common plane.
            if(s>start){
                int i=s-1-start;
                ground[0][i]=(left&prevLeft)==0;
                ground[1][i]=(right&prevRight)==0;
                boolean water=(l&r&prevWater)==0;
                if(water){waterFirst=min(waterFirst,s-1);waterLast=s;}
                if(water||ground[0][i]||ground[1][i]){first=min(first,s-1);last=s;}
            }
            prevLeft=left;prevRight=right;prevWater=l&r;
        }
        if(last<first)first=last=start;
        if(waterLast<waterFirst)waterFirst=waterLast=start;
    }
}
