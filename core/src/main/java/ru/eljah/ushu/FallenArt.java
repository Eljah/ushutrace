package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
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
    private double ux,uy,bendX,bendY;
    private final Bough[] boughs=new Bough[14];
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
        if(v.weather!=Weather.SUN)colour=mix(colour,0xb8c5d2,.57);
        return colour;
    }

    // The wet limit follows the crown of the trunk. Underwater the ochre
    // reflections of the surface become visible through the bark.
    private float bark(double z,double radius){
        double wet=1-smooth(-radius,radius,z);
        double deep=smooth(-.04,.54,-z);
        return pack(mix(tint,0x719ba3,.50*wet+.40*deep),1-.26*wet-.54*deep);
    }

    private void strip(int row,double x,double y,double z,double r,double s,
                       double a,double b,double c,double q,double t,int bend){
        double x0=v.x(x,y,z),y0=v.y(x,y,z),x1=v.x(a,b,c),y1=v.y(a,b,c);
        double dx=x1-x0,dy=y1-y0;
        double inv=(dx<0?-1:1)/sqrt(dx*dx+dy*dy+.00001);
        double nx=dy*inv,ny=-dx*inv;
        double nx0=bend<0?bendX:nx,ny0=bend<0?bendY:ny;
        double nx1=bend>0?bendX:nx,ny1=bend>0?bendY:ny;
        double bound=row==0?83:row==1?76:row==2?80:68;
        double left=r*v.k(x,y,z)*bound/BARK[row],right=q*v.k(a,b,c)*bound/BARK[row];
        double top=(AXIS[row]-bound)/wood.getHeight(),bottom=(AXIS[row]+bound)/wood.getHeight();
        float ca=bark(z,r),cb=bark(c,q);
        vertex(0,x0+nx0*left,y0+ny0*left,ca,s,bottom);
        vertex(5,x1+nx1*right,y1+ny1*right,cb,t,bottom);
        vertex(10,x1-nx1*right,y1-ny1*right,cb,t,top);
        vertex(15,x0-nx0*left,y0-ny0*left,ca,s,top);
        p.batch.draw(wood,vertices,0,20,p.indices,0,6);
    }
    private void weathered(FallenTree t){
        if(!t.old||wear==null)return;
        p.batch.setShader(wear);
        wear.setUniformf("wear",(float)(7*t.noise(313)),(float)(.24+.22*t.noise(211)));
    }

    void suspended(double x,double y,double z,double a,double b,double c,FallenTree t,boolean support){
        tint=dry(t);
        weathered(t);
        strip(ROW[t.species],x,y,z,support?.22:.19,support?.004:.13,a,b,c,.16,.995,0);
        if(t.old&&wear!=null)p.batch.setShader(null);
    }

    void draw(FallenTree t,double start){
        if(start>=1)return;
        double x=v.x(t.x(start),t.y(start),t.z(start)),y=v.y(t.x(start),t.y(start),t.z(start));
        double a=v.x(t.tipX,t.tipY,t.tipZ),b=v.y(t.tipX,t.tipY,t.tipZ);
        double pad=2.6*max(v.k(t.x(start),t.y(start),t.z(start)),v.k(t.tipX,t.tipY,t.tipZ));
        if(min(x,a)>p.w+pad||max(x,a)<-pad||min(y,b)>p.h+pad||max(y,b)<-pad)return;
        ux=(t.tipX-t.rootX)/t.length;
        uy=(t.tipY-t.rootY)/t.length;
        tint=dry(t);
        double cut=t.end==1?min(.24,2.35*t.rad(1)/t.length):0;
        double stop=1-cut;
        int row=ROW[t.species];
        double end=t.end==0?.995:.84+.08*t.noise(129);
        double begin=t.roots?.004:max(.174,end-t.length/(43*t.radius));
        if(!t.roots&&t.end!=0)begin=min(begin,end-.19);
        shadow(t,start);
        if(t.jam)driftwood(t,start);
        branches(t,start,stop);
        drawBranches(t,false);
        weathered(t);
        double stem=min(stop,t.joint);
        if(t.joint<1){
            // Shared normal on both sides of the upturned fork. Otherwise
            // a triangular hole opens in the bark at the waterline.
            double u=2*t.joint-1;
            double dx=a-v.x(t.x(u),t.y(u),t.z(u)),dy=b-v.y(t.x(u),t.y(u),t.z(u));
            double k=(dx<0?-1:1)/sqrt(dx*dx+dy*dy+.001);
            bendX=dy*k;bendY=-dx*k;
        }
        // Interpolated colour changes smoothly as the tapered cylinder sinks.
        int pieces=min(16,max(4,(int)ceil(t.length)));
        for(int i=0;i<=pieces;i++){
            double u=max(start,stem*i/pieces),w=i==pieces?stop:stem*(i+1)/pieces;
            if(w<=u)continue;
            int bend=t.joint==1?0:i==pieces?-1:i==pieces-1?1:0;
            strip(row,t.x(u),t.y(u),t.z(u),t.rad(u),begin+(end-begin)*u/stop,
                t.x(w),t.y(w),t.z(w),t.rad(w),begin+(end-begin)*w/stop,bend);
        }
        if(t.old&&wear!=null)p.batch.setShader(null);
        if(t.roots&&start<.10)roots(t);
        drawBranches(t,true);
        if(t.end!=0)cutFace(t,stop);
        ripples(t,start);
    }

    private void shadow(FallenTree t,double start){
        double x=v.x(t.x(start),t.y(start),0),y=v.y(t.x(start),t.y(start),0);
        double a=v.x(t.tipX,t.tipY,0),b=v.y(t.tipX,t.tipY,0);
        double r=t.rad(start)*v.k(t.x(start),t.y(start),0);
        double q=t.rad(1)*v.k(t.tipX,t.tipY,0);
        double nx=b-y,ny=x-a,n=sqrt(nx*nx+ny*ny+.0001);nx/=n;ny/=n;
        float clear=pack(0x182123,0);
        int pieces=min(10,max(3,(int)ceil(t.length)));
        for(int i=0;i<pieces;i++){
            double u=start+(1-start)*i/pieces,w=start+(1-start)*(i+1)/pieces;
            double ax=v.x(t.x(u),t.y(u),0),ay=v.y(t.x(u),t.y(u),0);
            double bx=v.x(t.x(w),t.y(w),0),by=v.y(t.x(w),t.y(w),0);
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
    private void driftwood(FallenTree t,double start){
        int n=min(66,16+(int)(t.length*6));
        for(int i=0;i<n;i++){
            int id=1200+i*11;
            double u=.065+.63*t.noise(id);
            if(u<start||t.z(u)<-.30)continue;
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

    private void ripples(FallenTree t,double start){
        int n=min(26,3+(int)(2*t.length));
        for(int i=0;i<n;i++){
            double u=(i+t.noise(i+450))/n;
            if(u<start||t.z(u)>1.38*t.rad(u))continue;
            double x=t.x(u),y=t.y(u),k=v.k(x,y,0);
            double speedX=v.r.vx(x,y),speedY=v.r.vy(x,y);
            double flow=min(1.45,sqrt(speedX*speedX+speedY*speedY));
            double wave=(t.noise(i+560)+v.now*(.35+.35*flow))%1;
            double dist=t.rad(u)*.87+wave*.40;
            double offset=dist/max(.2,flow);
            double cx=v.x(x+speedX*offset,y+speedY*offset,0);
            double cy=v.y(x+speedX*offset,y+speedY*offset,0);
            double w=(.075+.18*t.noise(i+284))*k;
            // Foam hugs exposed timber. The deep part gets only glints.
            double wet=smooth(-.4,.01,t.z(u));
            double light=(.22+.61*wet)*(1-wave*wave);
            p.line(cx-w,cy,cx+.45*w,cy+k*.018,k*.026,0xffefcb,light);
            if(wet>.44)p.line(cx+.7*w,cy-k*.014,cx+1.15*w,cy-k*.035,k*.022,0xfff5dd,.68*light);
        }
    }

    // World-space branches. Keep the whole spray inside the tree's half of
    // the reach, even on a 45 degree diagonal or a short stump.
    private static final class Bough {
        double x,y,z,dx,dy,dz,x0,y0,x1,y1,x2,y2,k,r;
        boolean front,leaves;
    }
    private void branches(FallenTree t,double start,double stop){
        count=0;
        int n=min(boughs.length,1+(int)(t.length*(.55+1.12*t.noise(150))));
        if(t.end==2)n=n/2;
        double vigor=t.old?.35+.39*t.noise(78):.78+.22*t.noise(78);
        if(!t.old&&t.species<5)n=max(5,n);
        boolean evergreen=!t.old&&t.species<2;
        if(evergreen)n=min(boughs.length,max(n,4+(int)(1.6*t.length)));
        for(int i=0;i<n;i++){
            int id=740+i*21;
            double u=.14+(stop-.23)*(i+t.noise(id))/n;
            if(u<start||t.z(u)<-.28)continue;
            double length=min((1-u)*t.length*.48,((evergreen?.96:.47)+1.54*t.noise(id+1))*vigor);
            if(length<.27)continue;
            double side=(i%2==0?1:-1)*length*(.6+.29*t.noise(id+2));
            double reach=length*(.17+.38*t.noise(id+3));
            Bough b=boughs[count++];
            b.x=t.x(u);b.y=t.y(u);b.z=t.z(u);
            b.dx=ux*reach-uy*side;b.dy=uy*reach+ux*side;
            b.dz=length*(.08+.55*t.noise(id+4));
            b.x0=v.x(b.x,b.y,b.z);b.y0=v.y(b.x,b.y,b.z);
            b.x1=v.x(b.x+b.dx*.52,b.y+b.dy*.52,b.z+b.dz*.32);
            b.y1=v.y(b.x+b.dx*.52,b.y+b.dy*.52,b.z+b.dz*.32);
            b.x2=v.x(b.x+b.dx,b.y+b.dy,b.z+b.dz);b.y2=v.y(b.x+b.dx,b.y+b.dy,b.z+b.dz);
            b.k=v.k(b.x,b.y,b.z);
            b.r=b.k*t.rad(u)*(.16+.24*t.noise(id+5));
            b.front=v.forward(b.x+b.dx,b.y+b.dy)<v.forward(b.x,b.y);
            b.leaves=!t.old&&t.species!=5&&(evergreen||t.noise(id+6)<vigor)&&b.z+b.dz>-.07;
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

    private void drawBranches(FallenTree t,boolean front){
        int tone=t.old?0xb7a189:t.species==2?0xe3c594:0xb5784a;
        for(int i=0;i<count;i++){
            Bough b=boughs[i];
            if(b.front!=front)continue;
            double alpha=.42+.58*smooth(-.24,0,b.z);
            wood(b.x0,b.y0,b.x1,b.y1,b.r,b.r*.65,tone,alpha);
            wood(b.x1,b.y1,b.x2,b.y2,b.r*.76,b.r*.16,tone,alpha);
            double x=v.x(b.x+b.dx*.59+ux*b.dz*.6,b.y+b.dy*.59+uy*b.dz*.6,b.z+b.dz*1.16);
            double y=v.y(b.x+b.dx*.59+ux*b.dz*.6,b.y+b.dy*.59+uy*b.dz*.6,b.z+b.dz*1.16);
            wood(b.x1,b.y1,x,y,b.r*.49,b.r*.06,tone,alpha);
            // Catkins and just-opening buds, large enough to read at close zoom.
            if(!t.old&&t.species>=2&&t.species<5&&b.z+b.dz>0){
                double size=.042*b.k;
                p.oval(x,y,size*.77,size*1.37,0x694127,1);
                p.oval(x-size*.14,y+size*.29,size*.5,size*.85,0xc9b858,1);
                p.oval(b.x2,b.y2,size*.75,size,0xd4ae54,1);
            }
        }
        for(int i=0;i<count;i++){
            Bough b=boughs[i];
            if(b.front!=front||!b.leaves)continue;
            double dx=b.x2-b.x0,dy=b.y2-b.y0;
            double w=sqrt(dx*dx+dy*dy);
            if(w<2)continue;
            if(t.species<2)needles(t,b,i);
            int c=mix(CROWN[t.species],0xf5de91,.07+.28*t.noise(156+i));
            banks.spray(t.species,b.x0+.27*dx,b.y0+.27*dy,.81*dx,.81*dy,
                w*(.63+.28*t.noise(231+i)),pack(c,.98));
        }
    }

    // Paired green shoots on the lit side of a fresh bough. Project the
    // tips in world space so they turn with the trunk when the camera turns.
    private void needles(FallenTree t,Bough b,int i){
        double span=min(.42,sqrt(b.dx*b.dx+b.dy*b.dy)*.32);
        int dark=t.species==0?0x26533c:0x204e42;
        for(int j=0;j<10;j++){
            double f=.21+.063*j;
            double z=b.z+b.dz*f;
            if(z<-.04)continue;
            double x=b.x+b.dx*f,y=b.y+b.dy*f;
            double q=t.noise(1400+i*10+j);
            double d=(j%2==0?1:-1)*span*(1.18-f)*(.62+.51*q);
            double a=x+.20*b.dx+ux*d,h=y+.20*b.dy+uy*d,k=z+.19*b.dz+.09*q;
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
    private void cutFace(FallenTree t,double stop){
        double a=v.x(t.x(stop),t.y(stop),t.z(stop)),b=v.y(t.x(stop),t.y(stop),t.z(stop));
        double back=t.joint<1?t.joint:stop-.13;
        double dx=a-v.x(t.x(back),t.y(back),t.z(back));
        double dy=b-v.y(t.x(back),t.y(back),t.z(back));
        double inv=1/sqrt(dx*dx+dy*dy+.0001);
        dx*=inv;dy*=inv;
        double radius=t.rad(stop)*v.k(t.x(stop),t.y(stop),t.z(stop));
        double wet=smooth(-.39,.09,t.tipZ);
        if(t.end==1){
            double x=v.x(t.tipX,t.tipY,t.tipZ),y=v.y(t.tipX,t.tipY,t.tipZ);
            // Uneven facets carved by teeth along a tapered cone.
            double px=a+radius*dy,py=b-radius*dx;
            for(int i=1;i<=8;i++){
                double u=.25*i-1,q=radius*(.05+.60*t.noise(i+53));
                double left=a-u*radius*dy-dx*q,right=b+u*radius*dx-dy*q;
                double r=.17*radius;
                double v=u-.25;
                int colour=mix(0x99562d,0xffde96,.2+.43*(.5+.5*u)+.30*t.noise(i+42));
                p.quad(px,py,left,right,x-u*r*dy,y+u*r*dx,x-v*r*dy,y+v*r*dx,colour,.11+.88*wet);
                px=left;py=right;
            }
        }else{
            double width=.47+.35*abs(dy)+.10*t.tilt/45;
            double alpha=.10+.90*wet;
            ring(a,b,dx,dy,radius*1.14,width,0x492f24,alpha);
            ring(a,b,dx,dy,radius*.96,width,0xffdb98,alpha);
            ring(a,b,dx,dy,radius*.72,width,0xb77848,alpha);
            ring(a,b,dx,dy,radius*.57,width,0xefba75,alpha);
            ring(a,b,dx,dy,radius*.22,width,0x98592c,alpha);
            p.line(a-dy*radius,b+dx*radius,a+.22*dx*radius,b+.22*dy*radius,
                .084*radius,0x734029,alpha);
        }
    }
}
