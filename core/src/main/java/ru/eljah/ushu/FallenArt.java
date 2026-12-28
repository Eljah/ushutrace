package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;
import static ru.eljah.ushu.BankProfile.smooth;

/** Project a physical tree into the frame. Decoration is stable in tree space,
 * not camera space. All dimensions except the last projection are in metres. */
final class FallenArt {
    private static final int[] ROW={0,0,1,2,3,2};
    private static final int[] AXIS={120,310,489,648};
    private static final int[] BARK={39,36,42,31};
    private static final int[] CROWN={0xbbcf87,0x9dc694,0xc5d19e,0xb5c591,0xcfdd87};
    private final Texture wood=Paint.texture("windfall.png");
    private ShaderProgram wear;
    private final float[] vertices=new float[20];
    private final RiverView v;
    private final Paint p;
    private final MayBanks banks;
    private int tint;
    private double ux,uy;
    private final Bough[] boughs=new Bough[FallenTree.MAX_BOUGHS];
    private int count;

    FallenArt(RiverView v,MayBanks banks){
        this.v=v;this.banks=banks;p=v.p;
        for(int i=0;i<boughs.length;i++)boughs[i]=new Bough();
        wear=new ShaderProgram(Gdx.files.internal("assets/banks.vert"),Gdx.files.internal("assets/windfall.frag"));
        if(!wear.isCompiled()){
            Gdx.app.error("FallenArt",wear.getLog());
            wear.dispose();wear=null;
        }
    }
    void dispose(){wood.dispose();if(wear!=null)wear.dispose();}

    private void vertex(int i,double x,double y,float colour,double u,double t){
        vertices[i]=(float)x;vertices[i+1]=(float)y;vertices[i+2]=colour;
        vertices[i+3]=(float)u;vertices[i+4]=(float)t;
    }

    private int dry(FallenTree t){
        int colour=mix(0xe9d7b5,0xfffdf1,t.noise(101));
        if(t.old)colour=mix(0xcfd8dd,0xfffef2,t.noise(102));
        if(t.strand==0)colour=mix(colour,0xe3d0b7,.29);
        if(t.strand==2)colour=mix(colour,0x947253,.38);
        if(v.weather!=Weather.SUN)colour=mix(colour,0xb8c5d2,.57);
        return colour;
    }

    // A submerged section takes the colour of tea-brown water. Split
    // the textured strip along the actual waterline so that a long trunk
    // does not simply fade uniformly across its width.
    private float underwater(double z,double radius){
        double depth=smooth(0,.54,radius-z);
        return pack(mix(tint,0x836745,.47+.4*depth),.66*(1-depth)+.035);
    }
    private double waterline(double z,double radius,double vertical){
        // The front of the round section occludes part of the waterline.
        double h=max(-1,min(1,z/radius));
        return max(-1,min(1,h+.34*vertical*sqrt(1-h*h)));
    }
    private void strip(int row,double x,double y,double z,double r,double s,
                       double a,double b,double c,double q,double t){
        double x0=v.x(x,y,z),y0=v.y(x,y,z),x1=v.x(a,b,c),y1=v.y(a,b,c);
        double dx=x1-x0,dy=y1-y0;
        double inv=(dx<0?-1:1)/sqrt(dx*dx+dy*dy+.00001);
        double nx=dy*inv,ny=-dx*inv;
        double bound=row==0?83:row==1?76:row==2?80:68;
        double k=r*v.k(x,y,z),l=q*v.k(a,b,c);
        double left=k*bound/BARK[row],right=l*bound/BARK[row];
        double top=(AXIS[row]-bound)/wood.getHeight(),bottom=(AXIS[row]+bound)/wood.getHeight();
        double u=z>=r?left:z<=-r?-left:k*waterline(z,r,-ny);
        double w=c>=q?right:c<=-q?-right:l*waterline(c,q,-ny);
        double tu=(AXIS[row]+u/k*BARK[row])/wood.getHeight();
        double tw=(AXIS[row]+w/l*BARK[row])/wood.getHeight();
        if(z<r||c<q){
            float ca=underwater(z,r),cb=underwater(c,q);
            vertex(0,x0+nx*left,y0+ny*left,ca,s,bottom);
            vertex(5,x1+nx*right,y1+ny*right,cb,t,bottom);
            vertex(10,x1+nx*w,y1+ny*w,cb,t,tw);
            vertex(15,x0+nx*u,y0+ny*u,ca,s,tu);
            p.batch.draw(wood,vertices,0,20,p.indices,0,6);
        }
        if(z> -r||c> -q){
            float ca=pack(tint,1);
            vertex(0,x0+nx*u,y0+ny*u,ca,s,tu);
            vertex(5,x1+nx*w,y1+ny*w,ca,t,tw);
            vertex(10,x1-nx*right,y1-ny*right,ca,t,top);
            vertex(15,x0-nx*left,y0-ny*left,ca,s,top);
            p.batch.draw(wood,vertices,0,20,p.indices,0,6);
        }
    }
    private void weathered(FallenTree t){
        if(!t.old||wear==null)return;
        p.batch.setShader(wear);
        int row=ROW[t.species];
        wear.setUniformf("wear",(float)(7*t.noise(313)),(float)t.noise(211));
        wear.setUniformf("section",(float)AXIS[row]/wood.getHeight(),(float)wood.getHeight()/BARK[row]);
    }

    // A single sloping trunk. Both forks and both ends use the same
    // axis as the six head contacts. Never mark its highest point.
    void suspended(TreeGap g,double start,double stop){
        double near=g.fromLeft?g.portEnd:g.starboardEnd;
        double far=g.fromLeft?g.starboardEnd:g.portEnd;
        FallenTree t=g.fromLeft?g.port:g.starboard;
        tint=dry(t);
        if(start==0)fork(g,t,near,true);
        if(stop==1)fork(g,t,far,false);
        double span=far-near;
        far=near+span*stop;
        near+=span*start;
        weathered(t);
        strip(ROW[t.species],g.axisX(near),g.axisY(near),g.axisZ(near),TreeGap.OVERHEAD_RADIUS,.08+.915*start,
            g.axisX(far),g.axisY(far),g.axisZ(far),TreeGap.OVERHEAD_RADIUS,.08+.915*stop);
        if(t.old&&wear!=null)p.batch.setShader(null);
    }
    private void fork(TreeGap g,FallenTree t,double d,boolean high){
        double e=g.axisX(d),n=g.axisY(d),z=g.axisZ(d);
        double back=(d<0?-1:1)*(high?1.37:.59),ledge=d+back;
        double x=g.axisX(ledge),y=g.axisY(ledge);
        double run=high?.87:.44;
        int row=ROW[t.species];
        strip(row,x,y,.13,.28,.003,e,n,z-.06,.14,.56);
        // A splintered projecting fork cradles the stem above the bank.
        double u=g.axisX(d+back*.32),h=g.axisY(d+back*.32);
        strip(row,u,h,.68*z,.123,.36,g.axisX(d+back*.13),g.axisY(d+back*.13),z+run,.067,.99);
    }

    void draw(FallenTree t,double start,double limit){
        if(start>=limit)return;
        double x=v.x(t.x(start),t.y(start),t.z(start)),y=v.y(t.x(start),t.y(start),t.z(start));
        double a=v.x(t.x(limit),t.y(limit),t.z(limit)),b=v.y(t.x(limit),t.y(limit),t.z(limit));
        double pad=(t.hasCrown()?4.3:2.6)*max(v.k(t.x(start),t.y(start),t.z(start)),v.k(t.x(limit),t.y(limit),t.z(limit)));
        if(min(x,a)>p.w+pad||max(x,a)<-pad||min(y,b)>p.h+pad||max(y,b)<-pad)return;
        ux=(t.tipX-t.rootX)/t.length;
        uy=(t.tipY-t.rootY)/t.length;
        tint=dry(t);
        if(t.gnawedButt()&&start==0)stump(t);
        // The saw removes the crown. Project the end grain up to the
        // outer edge of the rounded collision cap, not its centre.
        double width=t.sawCut()?sawWidth(t):0;
        // Opposite a cut, the intact pointed crown reaches its own cap.
        double stop=(t.sawCut()||t.hasCrown())?1+(1-width)*t.rad(1)/t.length:1;
        double butt=t.gnawedButt()?min(.22,2.35*t.radius/t.length):0;
        int row=ROW[t.species];
        double end=t.hasCrown()?(t.gnawedButt()?.93:.995):.84+.08*t.noise(129);
        double begin=t.roots?.004:max(.174,end-t.length/(43*t.radius));
        if(!t.roots&&t.end!=0)begin=min(begin,end-.19);
        shadow(t,start,limit);
        if(t.strand>=0){
            if(t.jam)strand(t,start,limit);
        }else if(t.jam)driftwood(t,start,limit);
        branches(t,max(start,butt),limit);
        drawBranches(t,false);
        weathered(t);
        // Keep all projected pieces collinear while the bark disappears
        // progressively below the water. UVs follow the full rigid axis.
        int pieces=min(40,max(8,(int)ceil(t.length/.27)));
        for(int i=0;i<pieces;i++){
            double u=max(max(start,butt),stop*i/pieces),w=stop*(i+1)/pieces;
            if(limit<1)w=min(w,limit);
            if(w<=u)continue;
            strip(row,t.x(u),t.y(u),t.z(u),t.rad(u),begin+(end-begin)*u/stop,
                t.x(w),t.y(w),t.z(w),t.rad(w),begin+(end-begin)*w/stop);
        }
        if(t.old&&wear!=null)p.batch.setShader(null);
        if(t.roots&&start==0)roots(t);
        if(butt>0&&start==0){
            double e=t.x(butt),n=t.y(butt),z=t.z(butt);
            gnaw(t,v.x(e,n,z),v.y(e,n,z),x,y,t.rad(butt)*v.k(e,n,z),1);
        }
        drawBranches(t,true);
        if(limit==1){
            if(t.sawCut())cutFace(t,stop,width);
            else if(t.old)broken(t,1,1);
        }
        if(start==0&&t.drift)broken(t,0,-1);
        ripples(t,start,limit);
    }

    // Sand, unlike the water surface, rises up the island. Project the
    // contact shadow onto that slope and snare small twigs at bark height.
    private double support(FallenTree t,double u){
        if(t.strandBed==null)return 0;
        double q=u*(t.strandBed.length-1);
        int i=min((int)q,t.strandBed.length-2);
        return t.strandBed[i]+(q-i)*(t.strandBed[i+1]-t.strandBed[i]);
    }
    private void strand(FallenTree t,double start,double limit){
        int pieces=6+(int)(2.8*t.length);
        if(t.twigBed==null)t.twigBed=new double[pieces];
        for(int i=0;i<pieces;i++){
            int seed=2345+i*7;
            double u=.06+.88*t.noise(seed);
            if(u<start||u>limit||t.z(u)<-.02)continue;
            double a=max(0,u-(.15+.52*t.noise(seed+1))/t.length);
            double b=min(1,u+(.12+.45*t.noise(seed+2))/t.length);
            double q=(.65+t.noise(seed+3))*t.rad(u)*(i%4==0?-1:1);
            double dx=uy*q,dy=-ux*q;
            double x=t.x(a)+dx*.37,y=t.y(a)+dy*.37;
            double e=t.x(b)+1.6*dx,n=t.y(b)+1.6*dy;
            double z=max(0,t.z(a)+t.rad(a)*.45);
            if(t.twigBed[i]==0)t.twigBed[i]=max(0,-TimberSeat.depth(v.race.river,e,n,t.rootStation))+.012;
            double h=t.twigBed[i];
            double px=v.x(x,y,z),py=v.y(x,y,z),tx=v.x(e,n,h),ty=v.y(e,n,h);
            double r=(.013+.026*t.noise(seed+4))*v.k(x,y,z);
            int c=mix(0x624530,0xd3ad77,t.noise(seed+5));
            wood(px,py,tx,ty,r,.24*r,c,1);
            if((i&3)==0)wood(.6*px+.4*tx,.6*py+.4*ty,v.x(e-dx,n-dy,h+.05),
                    v.y(e-dx,n-dy,h+.05),.74*r,.16*r,c,1);
        }
    }
    private void shadow(FallenTree t,double start,double limit){
        double x=v.x(t.x(start),t.y(start),0),y=v.y(t.x(start),t.y(start),0);
        double a=v.x(t.x(limit),t.y(limit),0),b=v.y(t.x(limit),t.y(limit),0);
        double r=t.rad(start)*v.k(t.x(start),t.y(start),0);
        double q=t.rad(limit)*v.k(t.x(limit),t.y(limit),0);
        double nx=b-y,ny=x-a,n=sqrt(nx*nx+ny*ny+.0001);nx/=n;ny/=n;
        float clear=pack(0x182123,0);
        int pieces=min(10,max(3,(int)ceil(t.length)));
        for(int i=0;i<pieces;i++){
            double u=start+(limit-start)*i/pieces,w=start+(limit-start)*(i+1)/pieces;
            double z=support(t,u),h=support(t,w);
            double ax=v.x(t.x(u),t.y(u),z),ay=v.y(t.x(u),t.y(u),z);
            double bx=v.x(t.x(w),t.y(w),h),by=v.y(t.x(w),t.y(w),h);
            double ra=2.22*(r+(q-r)*i/pieces),rb=2.22*(r+(q-r)*(i+1)/pieces);
            float ca=i==0?clear:pack(0x182123,.68*smooth(-.37,.02,t.z(u)));
            float cb=i==pieces-1?clear:pack(0x182123,.68*smooth(-.37,.02,t.z(w)));
            for(int sign=-1;sign<=1;sign+=2){
                p.gradient(ax,ay,bx,by,bx+sign*nx*rb,by+sign*ny*rb,
                    ax+sign*nx*ra,ay+sign*ny*ra,ca,cb,clear,clear);
            }
        }
    }
    /** Interlocked armfuls of twigs collected against the upstream face.
     * Thin debris never extends the blocking geometry into the passage. */
    private void driftwood(FallenTree t,double start,double limit){
        int n=min(66,16+(int)(t.length*6));
        for(int i=0;i<n;i++){
            int id=1200+i*11;
            double u=.065+.63*t.noise(id);
            if(u<start||u>limit||t.z(u)<-.30)continue;
            double room=(1-u)*t.length*.59;
            double len=min(room*.76,.29+1.64*t.noise(id+1));
            double sweep=min(room*.30,.69)*(.6+t.noise(id+2));
            double z=t.noise(id+3)*.13;
            double x=t.x(u)+t.upX*sweep,y=t.y(u)+t.upY*sweep;
            double f=t.noise(id+4)-.5;
            double l=len*(.45+t.noise(id+5)*.52);
            double dx=ux*l+t.upX*f*len,dy=uy*l+t.upY*f*len;
            double ax=v.x(x-dx*.51,y-dy*.51,z),ay=v.y(x-dx*.51,y-dy*.51,z);
            double bx=v.x(x+dx*.49,y+dy*.49,z),by=v.y(x+dx*.49,y+dy*.49,z);
            double cx=v.x(x,y,z+.13),cy=v.y(x,y,z+.13),k=v.k(x,y,0);
            double w=k*(.016+.051*t.noise(id+6));
            int c=mix(0x6d422f,0xd7b684,t.noise(id+7));
            p.line(ax,ay-w,bx,by-w,w*2.9,0x201b1c,.55);
            wood(ax,ay,cx,cy,w*1.28,w*.85,c,1);
            wood(cx,cy,bx,by,w*.92,w*.26,c,1);
            if(i%3==0)wood(cx,cy,bx*.33+cx*.67,by+k*.13,w*.62,.10*w,c,1);
            if(i%4==0)p.line(ax-w,ay-2*w,ax+3*w,ay-2.4*w,w*.45,0xffecc4,.67);
        }
    }

    // Bright threads follow the same surface field as the paddle blades.
    // The interrupted foam line gathers on the upstream face of a jam.
    private void ripples(FallenTree t,double start,double limit){
        WoodFlow field=v.race.wood;
        WoodFlow.Patch patch=field.patch(t);
        if(patch==null)return;
        WoodFlow.Trace[] traces=patch.traces(field);
        int centre=WoodFlow.Trace.CENTRE;
        for(int i=0;i<traces.length;i++){
            WoodFlow.Trace a=traces[i];
            if(a==null||a.u<start||a.u>limit||a.last-a.first<2)continue;
            double k=v.k(a.x[centre],a.y[centre],0);
            double x=v.x(a.x[centre],a.y[centre],0),y=v.y(a.x[centre],a.y[centre],0);
            double reach=3*k;
            if(x< -reach||x>p.w+reach||y< -reach||y>p.h+reach)continue;
            double seed=t.noise(i+540);
            double phase=(seed+v.now/((a.last-a.first)*WoodFlow.Trace.DT))%1;
            double pos=a.first+(a.last-a.first)*phase;
            double bright=(.15+.63*a.power)*sin(PI*phase);
            // Taper the tail and smoothly interpolate between samples.
            double px=0,py=0;
            for(int j=0;j<=4&&pos>=a.first;j++,pos--){
                int m=min(a.last-1,(int)pos);
                double u=a.x[m]+(a.x[m+1]-a.x[m])*(pos-m);
                double w=a.y[m]+(a.y[m+1]-a.y[m])*(pos-m);
                double sx=v.x(u,w,0),sy=v.y(u,w,0);
                if(j>0)p.line(px,py,sx,sy,max(.6,k*(.034-.005*j)),0xfff5d9,bright*(1.1-.2*j));
                px=sx;py=sy;
            }
            // Long pale eddies break into beads where the current dives.
            double pulse=.5+.5*sin(v.now*3.4+seed*9);
            double froth=a.power*(t.jam?1.55:1)*(.66+.28*pulse);
            if(froth<.11||a.first==centre)continue;
            double size=(.043+.052*seed+.053*pulse)*k;
            double dx=v.x(a.x[centre]+patch.ux*.1,a.y[centre]+patch.uy*.1,0)-x;
            double dy=v.y(a.x[centre]+patch.ux*.1,a.y[centre]+patch.uy*.1,0)-y;
            p.line(x-dx,y-dy,x+dx,y+dy,size*.72,0xc9bc94,.45*froth);
            p.line(x-.77*dx,y-.77*dy,x+dx*.86,y+dy*.86,size*.38,0xfff7d9,min(.92,froth));
            if(froth>.23){
                double q=centre-1-(centre-1-a.first)*phase*.45;
                int m=(int)q;
                double u=a.x[m]+(a.x[m+1]-a.x[m])*(q-m);
                double w=a.y[m]+(a.y[m+1]-a.y[m])*(q-m);
                p.oval(v.x(u,w,0),v.y(u,w,0),.35*size,.24*size,0xfff8de,min(.95,froth)*sin(PI*phase));
            }
        }
    }

    // Temporary projections. The same limb stays attached to the same
    // place on the trunk as the camera moves or a bank hides the butt.
    private static final class Bough {
        FallenTree.Limb limb;
        double x0,y0,x1,y1,z1,x2,y2,z2,k,r,fx,fy,fz;
        boolean front;
    }
    private void branches(FallenTree t,double start,double limit){
        count=0;
        for(FallenTree.Limb l:t.branches()){
            if(l.u<start||l.u>limit||max(l.z,l.z+l.dz)<-.22)continue;
            Bough b=boughs[count++];
            b.limb=l;
            b.x0=v.x(l.x,l.y,l.z);b.y0=v.y(l.x,l.y,l.z);
            b.z1=l.z+l.dz*.37;b.z2=l.z+l.dz;
            b.x1=v.x(l.x+l.dx*.52,l.y+l.dy*.52,b.z1);
            b.y1=v.y(l.x+l.dx*.52,l.y+l.dy*.52,b.z1);
            b.x2=v.x(l.x+l.dx,l.y+l.dy,b.z2);
            b.y2=v.y(l.x+l.dx,l.y+l.dy,b.z2);
            double x=l.x+.62*l.dx-ux*l.fork,y=l.y+.62*l.dy-uy*l.fork;
            b.fz=l.z+.78*l.dz+.57*l.fork;
            b.fx=v.x(x,y,b.fz);b.fy=v.y(x,y,b.fz);
            b.k=v.k(l.x,l.y,l.z);b.r=b.k*l.r;
            b.front=v.forward(l.x+l.dx,l.y+l.dy)<v.forward(l.x,l.y);
        }
    }

    // Polygonal silhouette, a lit upper edge and a fork on the thinner end.
    private void wood(double x,double y,double a,double b,double r,double q,int tint,double alpha){
        double nx=b-y,ny=x-a;
        double n=(ny<0?-1:1)/sqrt(nx*nx+ny*ny+.001);
        nx*=n;ny*=n;
        float top=pack(tint,alpha),shade=pack(mix(tint,0x221920,.80),alpha);
        p.gradient(x+nx*r,y+ny*r,a+nx*q,b+ny*q,a-nx*q,b-ny*q,x-nx*r,y-ny*r,top,top,shade,shade);
    }

    private void twig(double x,double y,double z,double a,double b,double h,double r,double q,int colour){
        if(z*h<0){
            double f=z/(z-h),u=x+(a-x)*f,w=y+(b-y)*f,k=r+(q-r)*f;
            twig(x,y,z,u,w,0,r,k,colour);
            twig(u,w,0,a,b,h,k,q,colour);
        }else if(z+h<0){
            wood(x,y,a,b,r,q,mix(colour,0x564030,.59),.54*smooth(-.38,0,(z+h)*.5));
        }else wood(x,y,a,b,r,q,colour,1);
    }
    private void drawBranches(FallenTree t,boolean front){
        int tone=t.species==2?0xe3c594:0xb5784a;
        for(int i=0;i<count;i++){
            Bough b=boughs[i];
            if(b.front!=front)continue;
            FallenTree.Limb l=b.limb;
            twig(b.x0,b.y0,l.z,b.x1,b.y1,b.z1,b.r,b.r*.65,tone);
            twig(b.x1,b.y1,b.z1,b.x2,b.y2,b.z2,b.r*.76,b.r*.16,tone);
            twig(b.x1,b.y1,b.z1,b.fx,b.fy,b.fz,b.r*.51,b.r*.06,tone);
            if(t.species<2)needles(t,b);
            else{
                // Catkins and just-opening buds on the dry tips.
                double size=.042*b.k;
                if(b.fz>0){
                    p.oval(b.fx,b.fy,size*.77,size*1.37,0x694127,1);
                    p.oval(b.fx-size*.14,b.fy+size*.29,size*.5,size*.85,0xc9b858,1);
                }
                if(b.z2>0)p.oval(b.x2,b.y2,size*.75,size,0xd4ae54,1);
            }
        }
        // Batch all the canopy sprites together. Sprays grow on the main
        // limb and its back fork; their roots stop at the water surface.
        for(int i=0;i<count;i++){
            Bough b=boughs[i];
            if(b.front!=front)continue;
            int id=b.limb.id;
            int c=mix(CROWN[t.species],0xf5de91,.07+.28*t.noise(156+id));
            double width=(t.species<2?.93:.76)+.28*t.noise(231+id);
            spray(t,b.x0,b.y0,b.limb.z,b.x2,b.y2,b.z2,width,c);
            spray(t,b.x1,b.y1,b.z1,b.fx,b.fy,b.fz,1.21*width,mix(c,0xe4ed96,.31));
            spray(t,b.x0,b.y0,b.limb.z,b.x1,b.y1,b.z1,1.38*width,mix(c,0x698c50,.31));
        }
    }
    private void spray(FallenTree t,double x,double y,double z,double a,double b,double h,double w,int c){
        if(h<=0)return;
        double f=z<0?z/(z-h):.13;
        double dx=(a-x)*(1-f),dy=(b-y)*(1-f);
        double span=sqrt(dx*dx+dy*dy);
        if(span<1.5)return;
        banks.spray(t.species,a-dx,b-dy,dx*1.05,dy*1.05,w*span,pack(c,.99));
    }

    // Paired green shoots on the lit side of a fresh bough. Project the
    // tips in world space so they turn with the trunk when the camera turns.
    private void needles(FallenTree t,Bough b){
        FallenTree.Limb l=b.limb;
        double span=min(l.fork,min(.42,sqrt(l.dx*l.dx+l.dy*l.dy)*.32));
        int dark=t.species==0?0x26533c:0x204e42;
        for(int j=0;j<10;j++){
            double f=.21+.063*j;
            double z=l.z+l.dz*f;
            if(z<-.04)continue;
            double x=l.x+l.dx*f,y=l.y+l.dy*f;
            double q=t.noise(1400+l.id*10+j);
            double d=(j%2==0?1:-1)*span*(1.18-f)*(.62+.51*q);
            double a=x+.17*l.dx+ux*d,h=y+.17*l.dy+uy*d,k=z+.17*l.dz+.09*q;
            double r=b.k*span*.20;
            wood(v.x(x,y,z),v.y(x,y,z),v.x(a,h,k),v.y(a,h,k),r,r*.22,
                mix(dark,0xabc65c,.13+.49*q),smooth(-.04,.08,z));
        }
    }

    private void roots(FallenTree t){
        // Crooked dirt-covered roots hanging over the undercut, with fine
        // secondary rootlets and a few reaching back into the water.
        double base=min(.24,.43/t.length);
        double x=t.x(base),y=t.y(base),z=t.z(base);
        double a=v.x(x,y,z),b=v.y(x,y,z),k=v.k(x,y,z);
        double size=min(.36*t.length,t.radius*(3.7+t.noise(238)));
        int n=12+(int)(7*t.noise(80));
        for(int i=0;i<n;i++){
            double angle=(i+t.noise(i+340)*.6)*2*PI/n;
            double m=size*(.6+.66*t.noise(i+237));
            double across=cos(angle)*m,dz=sin(angle)*m+.12;
            double reach=m*(t.noise(i+581)-.49);
            double dx=ux*reach-uy*across,dy=uy*reach+ux*across;
            double u=v.x(x+dx*.64,y+dy*.64,max(-.07,z+dz*.82));
            double w=v.y(x+dx*.64,y+dy*.64,max(-.07,z+dz*.82));
            double end=max(-.08,z+dz-.23*m);
            double c=v.x(x+dx,y+dy,end),d=v.y(x+dx,y+dy,end);
            int colour=mix(0x70482b,0xe0a25d,t.noise(i+375));
            wood(a,b,u,w,k*size*.19,k*size*.065,colour,1);
            wood(u,w,c,d,k*size*.073,k*size*.014,colour,1);
            wood(u,w,c+(a-u)*.4,d+k*m*.17,k*size*.052,k*size*.009,colour,1);
            wood(c,d,c+(u-c)*.37,d-k*m*.19,k*size*.021,k*size*.006,colour,.84);
        }
    }


    // On a folded bend the nominal bank can itself be covered by another
    // arm. Find the closest dry ledge along this bank, once per affected tree.
    private FallenTree relocated;
    private double[] drySeat;
    static double[] dryLedge(Flow f,WaterFootprint water,FallenTree t){
        int side=t.left?-1:1;
        double best=Double.MAX_VALUE,x=0,y=0,back=0;
        int section=0;
        for(int j=-8;j<=8;j++){
            int s=(int)round(t.rootStation)+j;
            double bank=t.left?f.left(s):f.right(s);
            for(double offset=.36;offset<3;offset+=.25){
                double e=f.east(bank+side*offset,s),n=f.north(bank+side*offset,s);
                double dx=e-t.rootX,dy=n-t.rootY,d2=dx*dx+dy*dy;
                if(d2<best&&!water.covers(e,n)){
                    best=d2;section=s;back=offset;x=e;y=n;
                }
            }
        }
        if(best==Double.MAX_VALUE)return null;
        return new double[]{x,y,new BankProfile(f,section,side).elevation(back)};
    }

    /** Stump and cut limb use the same faceted bite and chip pattern. */
    private void stump(FallenTree t){
        double e=t.stumpX,n=t.stumpY,z=t.stumpZ;
        if(banks.water.covers(e,n)){
            if(relocated!=t){
                drySeat=dryLedge(v.r,banks.water,t);
                relocated=t;
            }
            if(drySeat==null)return;
            e=drySeat[0];n=drySeat[1];z=drySeat[2];
        }
        double x=v.x(e,n,z),y=v.y(e,n,z);
        // Do not let the base of a high shore project into another arm.
        while(v.waterOnScreen.covers(x,y)&&z>.001){
            z=max(0,z-.08);
            x=v.x(e,n,z);y=v.y(e,n,z);
        }
        if(v.waterOnScreen.covers(x,y))return;
        double radius=t.radius,k=v.k(e,n,z),r=radius*k;
        double shoulder=z+.34+.19*t.noise(432),peak=shoulder+radius*1.85;
        p.oval(x-r*.12,y,r*1.85,r*.62,0x30201d,.62);
        for(int i=0;i<6;i++){
            double a=2*PI*i/6+t.noise(211+i)*.45;
            double dx=r*cos(a),dy=r*sin(a);
            wood(x,y+r*.32,x+1.58*dx,y+.58*dy,r*.44,r*.09,0x89583d,1);
            for(int j=0;j<2;j++){
                double a0=x+dx*(1.5+.83*t.noise(21*i+j)),b0=y+dy*(.71+.82*t.noise(17*i+j));
                wood(a0,b0,a0+.30*dy,b0-.22*dx,.11*r,.046*r,j==0?0xe3ac61:0xc78c50,.93);
            }
        }
        strip(ROW[t.species],e,n,z,radius*1.06,.27,e,n,shoulder,radius,.36);
        gnaw(t,v.x(e,n,shoulder),v.y(e,n,shoulder),v.x(e,n,peak),v.y(e,n,peak),
             radius*v.k(e,n,shoulder),1);
    }

    private void gnaw(FallenTree t,double a,double b,double x,double y,double radius,double alpha){
        double scale=1/sqrt((x-a)*(x-a)+(y-b)*(y-b)+.001);
        double dx=(x-a)*scale,dy=(y-b)*scale;
        double px=a+radius*dy,py=b-radius*dx;
        for(int i=1;i<=8;i++){
            double u=.25*i-1,q=radius*(.05+.53*t.noise(i+53));
            double l=a-u*radius*dy-dx*q,h=b+u*radius*dx-dy*q;
            double r=.12*radius;
            int colour=mix(0x864321,0xffe09c,.25+.32*(.5+.5*u)+.39*t.noise(i+42));
            double tx=x-u*r*dy,ty=y+u*r*dx;
            p.quad(px,py,l,h,tx,ty,x-(u-.25)*r*dy,y+(u-.25)*r*dx,colour,alpha);
            p.line(l,h,.48*l+.52*tx,.48*h+.52*ty,.034*radius,0x643822,.67*alpha);
            px=l;py=h;
        }
    }

    // A snag or transported pole has worn, split ends rather than bright saw rings.
    private void broken(FallenTree t,double u,int sign){
        double x=v.x(t.x(u),t.y(u),t.z(u)),y=v.y(t.x(u),t.y(u),t.z(u));
        double w=u-sign*.1;
        double dx=x-v.x(t.x(w),t.y(w),t.z(w)),dy=y-v.y(t.x(w),t.y(w),t.z(w));
        double inv=1/sqrt(dx*dx+dy*dy+.0001);
        dx*=inv;dy*=inv;
        double r=t.rad(u)*v.k(t.x(u),t.y(u),t.z(u));
        double alpha=smooth(-.58,.12,t.z(u));
        ring(x,y,dx,dy,r,.22+.59*abs(dy),0x56463b,alpha);
        for(int j=-2;j<=2;j++){
            double a=x-dy*r*j*.36,b=y+dx*r*j*.36;
            double l=r*(.15+.55*t.noise(2031+j+11*sign));
            wood(a-dx*r*.23,b-dy*r*.23,a+l*dx,b+l*dy,r*.21,r*.044,0xbaab94,.82*alpha);
        }
    }

    // Cut end grain is foreshortened in the screen-space direction of the log.
    private void ring(double x,double y,double dx,double dy,double r,double width,int c,double alpha){
        double px=x+r*dx*width,py=y+r*dy*width;
        for(int i=1;i<=12;i++){
            double angle=i*PI/6,cs=cos(angle)*width,sn=sin(angle);
            double a=x+r*(dx*cs-dy*sn),b=y+r*(dy*cs+dx*sn);
            p.quad(x,y,px,py,a,b,x,y,c,alpha);
            px=a;py=b;
        }
    }
    private double sawWidth(FallenTree t){
        double dx=v.x(t.tipX,t.tipY,t.tipZ)-v.x(t.x(.87),t.y(.87),t.z(.87));
        double dy=v.y(t.tipX,t.tipY,t.tipZ)-v.y(t.x(.87),t.y(.87),t.z(.87));
        return min(.99,.18+.47*abs(dy)/sqrt(dx*dx+dy*dy+.0001)+.44*t.tilt/45);
    }
    private void cutFace(FallenTree t,double stop,double width){
        double a=v.x(t.x(stop),t.y(stop),t.z(stop)),b=v.y(t.x(stop),t.y(stop),t.z(stop));
        double dx=a-v.x(t.x(.87),t.y(.87),t.z(.87));
        double dy=b-v.y(t.x(.87),t.y(.87),t.z(.87));
        double inv=1/sqrt(dx*dx+dy*dy+.0001);
        dx*=inv;dy*=inv;
        double radius=t.rad(1)*v.k(t.x(stop),t.y(stop),t.z(stop));
        double alpha=.04+.96*smooth(-.28,.09,t.tipZ);
        ring(a,b,dx,dy,radius,width,0x492f24,alpha);
        ring(a,b,dx,dy,radius*.92,width,t.freshCut?0xffe3ac:0xb99d7b,alpha);
        ring(a,b,dx,dy,radius*.72,width,t.freshCut?0xb77848:0x79624d,alpha);
        ring(a,b,dx,dy,radius*.57,width,t.freshCut?0xefba75:0xad926f,alpha);
        ring(a,b,dx,dy,radius*.22,width,t.freshCut?0x98592c:0x6e5140,alpha);
        p.line(a-dy*radius,b+dx*radius,a+.22*dx*radius,b+.22*dy*radius,
            .084*radius,0x734029,alpha);
    }
}
