package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;
import java.util.ArrayList;
import static java.lang.Math.*;

/** Fixed places in the continuous route. Cross sections and pile sizes follow
 * hydro/data/structures.csv. A contact here never finishes the trip. */
final class ReachLandmarks {
    static final double RAIL=GeoRiver.RAIL;
    private final GeoRiver f;
    final MillTrial mill;
    final double rail;
    final YushutBridge[] crossings=new YushutBridge[YushutBridge.SITES.length];
    private final ArrayList<Post> posts=new ArrayList<>();
    private boolean surveyed;
    final IletBridge[] bridges;

    ReachLandmarks(GeoRiver river){
        f=river;
        rail=RAIL-river.origin();
        for(int i=0;i<crossings.length;i++){
            YushutBridge bridge=new YushutBridge(f,YushutBridge.SITES[i]);
            crossings[i]=bridge;
            if(bridge.site.radius>0)for(double d:new double[]{bridge.lo,bridge.hi})
                posts.add(new Post(bridge.s,bridge.east(d),bridge.north(d),bridge.site.radius));
        }
        bridges=f.hasIlet()?new IletBridge[]{new IletBridge(f,false),new IletBridge(f,true)}:new IletBridge[0];
        for(IletBridge b:bridges)for(double d:new double[]{b.lo,b.hi})
            posts.add(new Post(b.s,f.east(d,b.s),f.north(d,b.s),b.radius));
        mill=new MillTrial(river,true);
        for(double d:mill.piles)
            posts.add(new Post(mill.s,f.east(d,mill.s),f.north(d,mill.s),mill.radius));
    }

    // Re-use the same root positions as the renderer. Only the inundated
    // stretch needs this list. Do not create colliders for ordinary scenery.
    private void floodTrees(){
        int begin=(int)floor(rail)-131,end=begin+264;
        WaterFootprint water=new WaterFootprint(f,begin-80,end+80);
        for(int side=-1;side<=1;side+=2){
            BankProfile a=new BankProfile(f,begin,side);
            for(int i=begin;i<end;i++){
                BankProfile b=new BankProfile(f,i+1,side);
                if(min(a.flood,b.flood)>1.4)
                    for(BankPlanting.Site site:new BankPlanting(water,a,b).sites)
                        if(site.dist<0)posts.add(new Post(i,site.e,site.n,.12));
                a=b;
            }
        }
        surveyed=true;
    }
    boolean clear(Boat b){
        if(!surveyed&&abs(b.station-rail)<140)floodTrees();
        for(Post post:posts)if(abs(post.s-b.station)<7){
            double dx=post.x-b.x,dy=post.y-b.y;
            if(abs(dx*cos(b.yaw)-dy*sin(b.yaw))<1.25+post.r&&
                    abs(dx*sin(b.yaw)+dy*cos(b.yaw))<2.54+post.r)return false;
        }
        return true;
    }
    void resolve(Boat b,double dt){
        boolean forest=abs(rail-b.station)<140;
        if(!forest&&abs(mill.s-b.station)>7&&(bridges.length==0||
                abs(bridges[0].s-b.station)>7&&abs(bridges[1].s-b.station)>7)){
            boolean near=false;
            for(YushutBridge bridge:crossings)if(abs(bridge.s-b.station)<7){near=true;break;}
            if(!near)return;
        }
        if(forest&&!surveyed)floodTrees();
        for(Post post:posts)if(abs(post.s-b.station)<7)post.resolve(b,dt);
    }

    private static final class Post {
        final double s,x,y,r;
        Post(double s,double x,double y,double r){this.s=s;this.x=x;this.y=y;this.r=r;}
        void resolve(Boat b,double dt){
            if(abs(x-b.x)>3.5||abs(y-b.y)>3.5)return;
            double u=b.worldX(0,1,0)-b.x,v=b.worldY(0,1,0)-b.y;
            for(int side=-1;side<=1;side+=2){
                double a=side*Boat.PONTOON_OFFSET;
                double dx=b.worldX(a,0,.14)-x,dy=b.worldY(a,0,.14)-y;
                double t=max(-2.09,min(2.09,-(u*dx+v*dy)/max(1e-10,u*u+v*v)));
                dx+=u*t;dy+=v*t;
                double d=sqrt(dx*dx+dy*dy),depth=r+Boat.PONTOON_RADIUS-d;
                if(depth<=0||d<1e-8)continue;
                b.block(x+r*dx/d,y+r*dy/d,b.worldZ(a,t,.14),dx/d,dy/d,depth,dt);
            }
        }
    }

    void draw(RiverView v,boolean front){
        MillView.draw(v,mill,front);
        for(IletBridge bridge:bridges)bridge.draw(v,front);
        for(YushutBridge bridge:crossings)bridge.draw(v,front);
    }
}
