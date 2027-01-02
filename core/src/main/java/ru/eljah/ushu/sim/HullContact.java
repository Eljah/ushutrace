package ru.eljah.ushu.sim;

/** Horizontal contact between two catamarans. A fleet collects every patch
 * before changing any velocities. Reuse the pair and its storage across steps. */
public final class HullContact {
    private static final double R=Boat.PONTOON_RADIUS, HALF=Boat.LENGTH*.5-R;
    // Outermost transverse tubes in BakeHull.bareFrame(). The inner section
    // closes the slot between floats, leaving the two projecting ends round.
    private static final double FRAME=1.5*1.29, FRAME_R=.048, FRAME_Z=.48;
    private static final double FRICTION=.32, RESTITUTION=.15, MIN_IMPACT=.20;
    private static final int PASSES=24;

    private static final class Point {
        double x,y,z,nx,ny,depth,target,normal,tangent;
        double vn,vt,rightA,rightB,weight;
    }
    // Eight float tips, each against two opposing floats and the nearest beam.
    private final Point[] points=new Point[24];
    private int count;
    private Boat a,b;
    private boolean fixedA,fixedB;
    private HullContact group;
    private double loss,weight;

    /** Convenience for one isolated pair. The match uses prepare and solveAll. */
    public static boolean solve(Boat a,Boat b,boolean fixedA,boolean fixedB,double dt){
        HullContact pair=new HullContact();
        if(!pair.prepare(a,b,fixedA,fixedB))return false;
        solveAll(new HullContact[]{pair},1,dt);
        return true;
    }
    public boolean prepare(Boat a,Boat b,boolean fixedA,boolean fixedB){
        count=0;
        if(fixedA&&fixedB)return false;
        double dx=a.x-b.x,dy=a.y-b.y;
        if(dx*dx+dy*dy>31)return false;
        this.a=a;this.b=b;this.fixedA=fixedA;this.fixedB=fixedB;
        ends(a,b,1);
        ends(b,a,-1);
        return count>0;
    }
    private void ends(Boat tip,Boat hull,int sign){
        double tx=hull.worldX(0,1,0)-hull.x,ty=hull.worldY(0,1,0)-hull.y;
        double ux=hull.worldX(1,0,0)-hull.x,uy=hull.worldY(1,0,0)-hull.y;
        double invU=1/Math.max(.01,ux*ux+uy*uy);
        for(int side=0;side<2;side++)for(int end=-1;end<=1;end+=2){
            double u=tip.damage.offset(side,end*HALF),f=tip.damage.along(side,end*HALF);
            double x=tip.worldX(u,f,.14),y=tip.worldY(u,f,.14),z=tip.worldZ(u,f,.14);
            for(int j=0;j<2;j++){
                double v=hull.damage.offset(j,0);
                double ax=tx*hull.damage.cos(j)+ux*hull.damage.sin(j);
                double ay=ty*hull.damage.cos(j)+uy*hull.damage.sin(j);
                double invT=1/Math.max(.01,ax*ax+ay*ay);
                double dx=x-hull.worldX(v,0,.14),dy=y-hull.worldY(v,0,.14);
                double s=Math.max(-HALF,Math.min(HALF,(dx*ax+dy*ay)*invT));
                double height=hull.worldZ(hull.damage.offset(j,s),hull.damage.along(j,s),.14);
                contact(sign,x,y,z,dx-s*ax,dy-s*ay,height,R,ay,-ax,side,j);
            }
            double s=(x-hull.x)*tx+(y-hull.y)*ty>=0?FRAME:-FRAME;
            double dx=x-hull.worldX(0,s,FRAME_Z),dy=y-hull.worldY(0,s,FRAME_Z);
            double v=(dx*ux+dy*uy)*invU;
            if(Math.abs(v)<=Boat.PONTOON_OFFSET)
                contact(sign,x,y,z,dx-v*ux,dy-v*uy,hull.worldZ(v,s,FRAME_Z),FRAME_R,
                        Math.signum(s)*tx,Math.signum(s)*ty,side,.5+.5*v/Boat.PONTOON_OFFSET);
        }
    }
    private void contact(int sign,double x,double y,double z,double dx,double dy,double height,
                         double radius,double fallbackX,double fallbackY,double tipRight,double hullRight){
        double d2=dx*dx+dy*dy,reach=R+radius;
        if(d2>=reach*reach)return;
        double d=Math.sqrt(d2),depth=reach-d;
        if(d<1e-9){
            dx=fallbackX;dy=fallbackY;
            d=Math.sqrt(dx*dx+dy*dy);
            if(d<1e-9)return;
        }
        double nx=dx/d,ny=dy/d;
        // Midpoint of the opposing surfaces, not of two different-radius axes.
        x-=nx*(R-.5*depth);y-=ny*(R-.5*depth);
        nx*=sign;ny*=sign;
        for(int i=0;i<count;i++){
            Point p=points[i];
            if(Math.abs(x-p.x)+Math.abs(y-p.y)<1e-6&&nx*p.nx+ny*p.ny>.99999)return;
        }
        Point p=points[count];
        if(p==null)points[count]=p=new Point();
        count++;
        p.x=x;p.y=y;p.z=(z+height)*.5;p.nx=nx;p.ny=ny;p.depth=depth;
        p.normal=p.tangent=0;
        // Sample once, before any impulses. Soft recovery is a model setting,
        // not a function of the overlap or the number of solver iterations.
        p.vn=speed(p);
        p.vt=tangentSpeed(p);
        p.target=-p.vn>MIN_IMPACT?-RESTITUTION*p.vn:0;
        p.rightA=sign>0?tipRight:hullRight;
        p.rightB=sign>0?hullRight:tipRight;
    }
    private double speed(Point p){
        return (fixedA?0:a.pointSpeed(p.x,p.y,p.z,p.nx,p.ny))
              -(fixedB?0:b.pointSpeed(p.x,p.y,p.z,p.nx,p.ny));
    }
    private double tangentSpeed(Point p){
        return (fixedA?0:a.pointSpeed(p.x,p.y,p.z,-p.ny,p.nx))
              -(fixedB?0:b.pointSpeed(p.x,p.y,p.z,-p.ny,p.nx));
    }
    private double iterate(){
        double change=0;
        for(int i=0;i<count;i++){
            Point p=points[i];
            // Accumulate total impulses. A second point can unload the first,
            // but the combined normal can never pull the hulls together.
            double dn=a.pairImpulse(b,fixedA,fixedB,p.x,p.y,p.z,p.nx,p.ny,
                                   p.target,-p.normal,Double.MAX_VALUE);
            p.normal+=dn;
            double limit=FRICTION*p.normal;
            double dt=a.pairImpulse(b,fixedA,fixedB,p.x,p.y,p.z,-p.ny,p.nx,
                                   0,-limit-p.tangent,limit-p.tangent);
            p.tangent+=dt;
            change=Math.max(change,Math.abs(dn)+Math.abs(dt));
        }
        return change;
    }
    private void separate(double dt){
        // Remove residual numerical overlap without injecting kinetic energy.
        // Use the deepest remaining constraint only, once per pair and substep.
        double move=0,nx=0,ny=0;
        for(int i=0;i<count;i++){
            Point p=points[i];
            double gap=p.depth-.001-Math.max(0,speed(p))*dt;
            if(gap>move){move=gap;nx=p.nx;ny=p.ny;}
        }
        if(move<=0)return;
        move=Math.min(.012,.25*move);
        if(!fixedA&&!fixedB){
            // Moving the centres normally during a tangential slide would
            // change orbital angular momentum. Project onto relative velocity
            // so that delta(rA-rB) x (vA-vB) vanishes. At rest any axis works.
            double dx=a.vx-b.vx,dy=a.vy-b.vy,v2=dx*dx+dy*dy;
            if(v2>1e-20){
                double scale=(dx*nx+dy*ny)/v2;
                nx=dx*scale;ny=dy*scale;
            }
        }
        double share=fixedA?0:fixedB?1:b.mass()/(a.mass()+b.mass());
        if(!fixedA)a.translate(nx*move*share,ny*move*share);
        if(!fixedB)b.translate(-nx*move*(1-share),-ny*move*(1-share));
    }
    private HullContact root(){
        HullContact p=this;
        while(p.group!=p)p=p.group;
        return p;
    }

    // At fixed pose, ΔK = Σ J · (v_before + v_after)/2. Point speeds
    // contain both linear and angular motion. Sum signed work over the
    // connected group, then distribute its loss by dissipative work only.
    private static void damage(HullContact[] pairs,int size){
        for(int i=0;i<size;i++){
            HullContact p=pairs[i];
            p.group=p;
            p.loss=p.weight=0;
            for(int j=0;j<i;j++){
                HullContact q=pairs[j];
                if(!p.fixedA&&(p.a==q.a||p.a==q.b)||!p.fixedB&&(p.b==q.a||p.b==q.b))
                    q.root().group=p;
            }
        }
        for(int i=0;i<size;i++){
            HullContact p=pairs[i],g=p.root();
            for(int j=0;j<p.count;j++){
                Point hit=p.points[j];
                double energy=-.5*(hit.normal*(hit.vn+p.speed(hit))
                        +hit.tangent*(hit.vt+p.tangentSpeed(hit)));
                g.loss+=energy;
                hit.weight=Math.max(0,energy);
                g.weight+=hit.weight;
                p.a.damage.contact(p.b,-hit.vn);
                p.b.damage.contact(p.a,-hit.vn);
                // Final accumulated impulse, once per point after all solver passes.
                double jx=hit.nx*hit.normal-hit.ny*hit.tangent;
                double jy=hit.ny*hit.normal+hit.nx*hit.tangent;
                if(!p.fixedA)p.a.damage.impulse(p.b,jx,jy,0);
                if(!p.fixedB)p.b.damage.impulse(p.a,-jx,-jy,0);
            }
        }
        for(int i=0;i<size;i++){
            HullContact p=pairs[i],g=p.root();
            if(g.loss<=0||g.weight<=0)continue;
            double scale=.5*g.loss/g.weight;
            for(int j=0;j<p.count;j++){
                Point hit=p.points[j];
                p.a.damage.add(scale*hit.weight,hit.rightA);
                p.b.damage.add(scale*hit.weight,hit.rightB);
            }
        }
    }
    public static void solveAll(HullContact[] pairs,int size,double dt){
        for(int pass=0;pass<PASSES;pass++){
            double change=0;
            for(int i=0;i<size;i++)change=Math.max(change,pairs[i].iterate());
            if(change<.0001)break;
        }
        for(int i=0;i<size;i++)if(pairs[i].a.damage.enabled||pairs[i].b.damage.enabled){
            damage(pairs,size);
            break;
        }
        for(int i=0;i<size;i++){
            HullContact p=pairs[i];
            p.separate(dt);
            // A moored boat has no endStep to commit the new geometry.
            if(p.fixedA)p.a.damage.apply();
            if(p.fixedB)p.b.damage.apply();
        }
    }
}
