package ru.eljah.ushu.sim;

/** Two rounded floats per raft, horizontal contact at the wet belt.
 * Test endpoints against the opposite keel in both directions. At a fixed
 * 120 Hz the first touching feature is an end or parallel sides. */
public final class HullContact {
    private static final double R=Boat.PONTOON_RADIUS, HALF=2.4-R;
    private HullContact(){}
    public static boolean solve(Boat a,Boat b,boolean fixedA,boolean fixedB,double dt){
        if(fixedA&&fixedB)return false;
        double dx=a.x-b.x,dy=a.y-b.y;
        if(dx*dx+dy*dy>31)return false;
        boolean hit=false;
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
            hit|=ends(a,b,i,j,fixedA,fixedB,dt);
            hit|=ends(b,a,j,i,fixedB,fixedA,dt);
        }
        return hit;
    }
    private static boolean ends(Boat a,Boat b,int i,int j,boolean fixedA,boolean fixedB,double dt){
        double u=i*Boat.PONTOON_OFFSET,v=j*Boat.PONTOON_OFFSET;
        double bx=b.worldX(v,0,.14),by=b.worldY(v,0,.14);
        double tx=b.worldX(0,1,0)-b.x,ty=b.worldY(0,1,0)-b.y;
        boolean hit=false;
        for(int end=-1;end<=1;end+=2){
            double x=a.worldX(u,end*HALF,.14),y=a.worldY(u,end*HALF,.14);
            double s=Math.max(-HALF,Math.min(HALF,((x-bx)*tx+(y-by)*ty)/Math.max(.01,tx*tx+ty*ty)));
            double dx=x-bx-s*tx,dy=y-by-s*ty,d2=dx*dx+dy*dy;
            if(d2>=4*R*R)continue;
            hit=true;
            double d=Math.sqrt(d2),nx=d>1e-8?dx/d:ty,ny=d>1e-8?dy/d:-tx;
            double px=x-dx*.5,py=y-dy*.5,pz=.5*(a.worldZ(u,end*HALF,.14)+b.worldZ(v,s,.14));
            double separate=Math.min(.55,.17*Math.max(0,2*R-d-.001)/dt);
            double load=a.pairImpulse(b,fixedA,fixedB,px,py,pz,nx,ny,separate,0,Double.MAX_VALUE);
            if(load>0)a.pairImpulse(b,fixedA,fixedB,px,py,pz,-ny,nx,0,-.32*load,.32*load);
        }
        return hit;
    }
}
