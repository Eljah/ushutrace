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
    final double rail,low,high;
    private final ArrayList<Post> posts=new ArrayList<>();
    private boolean surveyed;
    final IletBridge[] bridges;

    ReachLandmarks(GeoRiver river){
        f=river;
        rail=RAIL-river.origin();
        double l=f.left(rail)+f.floodplain(-1,rail),r=f.right(rail)-f.floodplain(1,rail);
        low=l+.21*(r-l);high=l+.78*(r-l);
        posts.add(new Post(rail,ex(low),ny(low),.325));
        posts.add(new Post(rail,ex(high),ny(high),.325));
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
                abs(bridges[0].s-b.station)>7&&abs(bridges[1].s-b.station)>7))return;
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

    // OSM way 760696351 crosses slightly obliquely. The deck is an artistic
    // reconstruction, with weathered steel girders and bare sleepers.
    private double ex(double d){return f.east(d,rail)+.26*d*sin(f.direction(rail));}
    private double ny(double d){return f.north(d,rail)+.26*d*cos(f.direction(rail));}
    private void beam(RiverView v,double a,double za,double b,double zb,double w,int rgb,double opacity){
        double x=ex(a),y=ny(a),u=ex(b),n=ny(b);
        v.p.line(v.x(x,y,za),v.y(x,y,za),v.x(u,n,zb),v.y(u,n,zb),
                w*(v.k(x,y,za)+v.k(u,n,zb))*.5,rgb,opacity);
    }

    void draw(RiverView v,boolean front){
        MillView.draw(v,mill,front);
        for(IletBridge bridge:bridges)bridge.draw(v,front);
        double ahead=rail-v.race.station;
        if(ahead>78||ahead< -13)return;
        if(ahead>20&&!TreeGap.unobstructed(f,v.b.x,v.b.y,v.race.station,0,rail))return;
        if(front!=(ahead<=2.4))return;
        double alpha=.26+.74*BankProfile.smooth(1.5,6,abs(ahead));
        for(int i=0;i<2;i++){
            double d=i==0?low:high,x=ex(d),y=ny(d),a=v.x(x,y,0),b=v.y(x,y,0),k=v.k(x,y,0);
            v.p.oval(a,b,k*.55,k*.19,0x342520,.53);
            v.p.oval(a,b-.09*k,.42*k,.09*k,0xfde9c9,.64);
            beam(v,d,0,d,2.96,.66,0x4d433a,alpha);
            beam(v,d-.11,.08,d-.11,2.96,.31,0x928576,alpha);
            beam(v,d,0,d,.42,.60,0x484339,.58*alpha);
            beam(v,d-.76,2.95,d+.76,2.95,.25,0x423b33,alpha);
        }
        double a=f.left(rail)-3,b=f.right(rail)+4;
        beam(v,a,3.25,b,3.25,.56,0x2e2927,alpha);
        beam(v,a,3.31,b,3.31,.32,0x814937,alpha);
        beam(v,a,3.56,b,3.56,.18,0x473932,alpha);
        for(double d=a;d<b;d+=.64){
            beam(v,d,3.05,d,3.54,.077,0x442e28,alpha);
            beam(v,d,3.55,d+.06,3.89,.23,0x423733,alpha);
            beam(v,d,3.6,d+.06,3.89,.14,0xab825a,.83*alpha);
        }
        beam(v,a,3.88,b,3.88,.065,0xd9b58b,alpha);
    }
}
