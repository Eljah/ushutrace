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
    // Per-metre buckets keep a boat's collision search local even with
    // hundreds of inundated trees. Reuse those exact stems for bow waves.
    private static final int RADIUS=GeoRiver.FOREST_RADIUS;
    private final int firstTree;
    private Post[] forest;
    final IletBridge[] bridges;

    ReachLandmarks(GeoRiver river){
        f=river;
        rail=RAIL-river.origin();
        firstTree=(int)floor(rail)-RADIUS-1;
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
        if(forest!=null)return;
        forest=new Post[2*RADIUS+3];
        int end=firstTree+forest.length;
        WaterFootprint water=new WaterFootprint(f,firstTree-80,end+80);
        for(int side=-1;side<=1;side+=2){
            BankProfile a=new BankProfile(f,firstTree,side);
            for(int i=firstTree;i<end;i++){
                BankProfile b=new BankProfile(f,i+1,side);
                if(min(a.flood,b.flood)>1.4)
                    for(BankPlanting.Site site:new BankPlanting(water,a,b).sites)
                        if(site.dist<0){
                            int k=i-firstTree;
                            Post stem=new Post(i,site.e,site.n,.12);
                            stem.next=forest[k];
                            forest[k]=stem;
                        }
                a=b;
            }
        }
    }
    boolean clear(Boat b){
        for(Post post:posts)if(abs(post.s-b.station)<7&&post.blocks(b))return false;
        if(abs(b.station-rail)<RADIUS+7){
            floodTrees();
            int k=(int)floor(b.station)-firstTree;
            for(int i=max(0,k-5);i<=min(forest.length-1,k+5);i++)
                for(Post p=forest[i];p!=null;p=p.next)if(p.blocks(b))return false;
        }
        return true;
    }
    void resolve(Boat b,double dt){
        boolean woods=abs(rail-b.station)<RADIUS+7;
        if(!woods&&abs(mill.s-b.station)>7&&(bridges.length==0||
                abs(bridges[0].s-b.station)>7&&abs(bridges[1].s-b.station)>7)){
            boolean near=false;
            for(YushutBridge bridge:crossings)if(abs(bridge.s-b.station)<7){near=true;break;}
            if(!near)return;
        }
        for(Post post:posts)if(abs(post.s-b.station)<7)post.resolve(b,dt);
        if(woods){
            floodTrees();
            int k=(int)floor(b.station)-firstTree;
            for(int i=max(0,k-5);i<=min(forest.length-1,k+5);i++)
                for(Post p=forest[i];p!=null;p=p.next)p.resolve(b,dt);
        }
    }

    private static final class Post {
        final double s,x,y,r;
        Post next;
        boolean blocks(Boat b){
            double dx=x-b.x,dy=y-b.y;
            double across=dx*cos(b.yaw)-dy*sin(b.yaw);
            double edge=abs(b.damage.offset(across<0?0:1,2.09))+Boat.PONTOON_RADIUS+.05;
            return abs(across)<edge+r&&abs(dx*sin(b.yaw)+dy*cos(b.yaw))<2.54+r;
        }
        Post(double s,double x,double y,double r){this.s=s;this.x=x;this.y=y;this.r=r;}
        void resolve(Boat b,double dt){
            if(abs(x-b.x)>3.5||abs(y-b.y)>3.5)return;
            for(int j=0;j<2;j++){
                double u=b.worldX(b.damage.sin(j),b.damage.cos(j),0)-b.x;
                double v=b.worldY(b.damage.sin(j),b.damage.cos(j),0)-b.y;
                double a=b.damage.offset(j,0);
                double dx=b.worldX(a,0,.14)-x,dy=b.worldY(a,0,.14)-y;
                double t=max(-2.09,min(2.09,-(u*dx+v*dy)/max(1e-10,u*u+v*v)));
                dx+=u*t;dy+=v*t;
                double d=sqrt(dx*dx+dy*dy),depth=r+Boat.PONTOON_RADIUS-d;
                if(depth<=0||d<1e-8)continue;
                b.block(x+r*dx/d,y+r*dy/d,b.worldZ(b.damage.offset(j,t),b.damage.along(j,t),.14),dx/d,dy/d,depth,dt,this,j);
            }
        }
    }

    private void wakes(RiverView v){
        if(abs(rail-v.race.station)>=RADIUS+46)return;
        floodTrees();
        int k=(int)floor(v.race.station)-firstTree;
        for(int i=max(0,k-10);i<=min(forest.length-1,k+46);i++){
            if(forest[i]==null)continue;
            double angle=f.direction(firstTree+i),sn=sin(angle),cs=cos(angle);
            for(Post t=forest[i];t!=null;t=t.next){
                double x=v.x(t.x,t.y,0),y=v.y(t.x,t.y,0),scale=v.k(t.x,t.y,0);
                if(x<0||x>v.p.w||y<0||y>v.p.h||scale<5)continue;
                double flow=f.speed(f.offset(t.x,t.y,t.s),t.s);
                double strength=min(1,flow*22);
                if(strength<.06)continue;
                double phase=.5+.5*sin(2.5*v.now+t.x);
                double length=.28+.48*strength+.15*phase;
                for(int side=-1;side<=1;side+=2){
                    double e=t.x+t.r*side*cs,n=t.y-t.r*side*sn;
                    double u=e+length*sn+.14*side*cs,w=n+length*cs-.14*side*sn;
                    v.p.line(v.x(e,n,0),v.y(e,n,0),v.x(u,w,0),v.y(u,w,0),
                            max(.6,scale*.032),0xffefd4,strength*(.28+.22*phase));
                }
            }
        }
    }

    void draw(RiverView v,boolean front){
        if(!front)wakes(v);
        MillView.draw(v,mill,front);
        for(IletBridge bridge:bridges)bridge.draw(v,front);
        for(YushutBridge bridge:crossings)bridge.draw(v,front);
    }
}
