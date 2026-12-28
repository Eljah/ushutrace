package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import static java.lang.Math.*;
import static ru.eljah.ushu.sim.LoadPlan.DOG;
import static ru.eljah.ushu.sim.LoadPlan.MAT;
import static ru.eljah.ushu.ShoreLife.*;

/** The dog and all river bank cels share one 1024 x 512 texture. */
final class Wildlife {
    final ShoreLife life=new ShoreLife();
    private final RiverView v;
    private final Paint p;
    private final Texture atlas;
    private final ShaderProgram shader;
    private final RavenInk raven;
    private final float[] quad=new float[20];

    Wildlife(RiverView view){
        v=view;p=view.p;raven=new RavenInk(v);
        atlas=new Texture(Gdx.files.internal("assets/wildlife.png"),true);
        atlas.setFilter(Texture.TextureFilter.MipMapLinearLinear,Texture.TextureFilter.Linear);
        shader=new ShaderProgram(Gdx.files.internal("assets/turn.vert"),Gdx.files.internal("assets/turn.frag"));
        if(!shader.isCompiled())throw new IllegalStateException(shader.getLog());
    }
    void dispose(){shader.dispose();atlas.dispose();}
    private static float u(int i){return ((i%8)+.5f)/8;}
    private static float w(int i){return ((i/8)+.5f)/4;}
    private void vertex(int i,double x,double y,float c,float u,float v){
        quad[i]=(float)x;quad[i+1]=(float)y;quad[i+2]=c;quad[i+3]=u;quad[i+4]=v;
    }

    // Silhouettes are packed tightly. Each pose shares paw or claw anchors,
    // so the beaver can raise its head without sliding across the sand.
    // Pose silhouettes, in metres. Curled tails and tilted beaks do not span
    // the entire anatomical length. Nothing depends on the viewport size.
    private static final double[] WIDTH={.26,.25,.24, 1.05,1.01,.97, .54,.55,.54, .11,.13,.16};
    private static final double[] HEIGHT={.26,.25,.28, .38,.43,.49, .41,.35,.44, .205,.19,.18};
    private static final double[] FOOT={.62,.61,.61, .61,.60,.60, .64,.62,.64, .86,.67,.63};
    static double width(int index,double k){return k*WIDTH[index];}
    static double height(int index,double k){return k*HEIGHT[index];}

    // Front foliage is drawn after the animal. Keep the branches and their
    // original order, thinning only the ones that cross a nearby silhouette.
    // The four closest encounters replace distant ones in long views.
    private final double[] cx=new double[4],cy=new double[4],radius=new double[4],weight=new double[4];
    private int seen;
    void beginShore(){seen=0;}
    double cover(double x,double y,double w,double h,double lean,boolean trunk){
        double factor=1;
        for(int i=0;i<min(4,seen);i++){
            double r=radius[i],down=cy[i]-y;
            if(down< -r||down>h+r)continue;
            double u=max(0,min(1,down/h));
            double extent=abs(w)*(trunk?.14+.34*BankProfile.smooth(.22,.59,u):.52);
            double d=abs(cx[i]-(x+.5*w+u*lean))-extent;
            if(d>=r)continue;
            double side=1-BankProfile.smooth(.18*r,r,d);
            double vertical=BankProfile.smooth(-r,.08*r,min(down,h-down));
            factor=min(factor,1-weight[i]*vertical*side);
        }
        return factor;
    }

    void shore(Animal a,double x,double y,double k,double alpha){
        if(a.flying()){
            mark(a,x,y,alpha);
            raven.draw(a,alpha);
            return;
        }
        int pose=a.pose(v.now),index=a.species*3+pose,tile=18+index;
        // On the near side of the trunk the beak points away from the river.
        boolean running=a.species==SQUIRREL&&a.startled>=0;
        double dx=width(index,k)*(a.tree==null&&!running?-a.side:a.side),dy=height(index,k);
        double wet=0;
        if(a.tree!=null)y-=.35*dy;
        else if(a.diving()){
            mark(a,x,y,alpha);
            dive(a,k,alpha);
            wet=BankProfile.smooth(.11,.98,a.age);
            if(wet>=1)return;
            dy*=1-wet;
        }
        else{
            double up=a.hop(v.now);
            if(running){
                double spring=up/.115;
                dx*=1+.43*spring;
                dy*=1-.32*spring;
            }
            p.oval(x,y,abs(dx)*(.41-up*.56),dy*.063,0x261b17,alpha*(.58-up));
            y+=up*k;
        }
        x-=dx*FOOT[index];
        mark(a,x+dx*.5,y+dy*.5,alpha);
        if(a.startled<0&&alpha>.02&&x+dx*.5>0&&x+dx*.5<p.w&&y+dy*.5>0&&y+dy*.5<p.h){
            int n=seen++&3;
            cx[n]=x+dx*.5;cy[n]=y+dy*.48;radius[n]=.81*max(abs(dx),dy);
            double edge=min(min(cx[n],p.w-cx[n]),min(cy[n],p.h-cy[n]));
            weight[n]=.91*alpha*BankProfile.smooth(.32,.62,k/v.zoom)*BankProfile.smooth(0,radius[n],edge);
        }
        // A soft contact edge keeps a dark bird readable against dappled bark.
        double rim=.035*dy;
        if(wet==0)draw(tile,x+rim,y-rim,dx,dy,Paint.pack(0x261a16,alpha*.67),0);
        draw(tile,x,y,dx,dy,Paint.pack(v.weather==Weather.SUN?0xffffff:0xe1ecf3,alpha),wet);
    }
    private void mark(Animal a,double x,double y,double alpha){
        if(alpha>.10&&x>0&&x<p.w&&y>0&&y<p.h){a.painted=v.now;a.screenX=x;}
    }
    private void dive(Animal a,double k,double alpha){
        double t=v.now-a.splash;
        if(t<-.32)return;
        double e=a.slapE(),n=a.slapN(),x=v.x(e,n,0),y=v.y(e,n,0);
        if(!v.waterOnScreen.covers(x,y))return;
        if(t<0){
            double raise=sin(-PI*t/.32);
            double u=v.x(e,n,.26*raise),w=v.y(e,n,.26*raise);
            p.line(x,y,u,w,.11*k,0x412c20,alpha);
            p.oval(u,w,.081*k,.059*k,0x563c32,alpha);
            return;
        }
        for(int ring=0;ring<2;ring++){
            double age=t-.13*ring;
            if(age<0)continue;
            double r=.09+.58*age;
            double px=x+r*k,py=y;
            for(int j=1;j<=16;j++){
                double angle=j*PI/8,u=x+k*r*cos(angle),w=y+.61*k*r*sin(angle);
                if(j%5!=0)p.line(px,py,u,w,.026*k,0xfff2d9,.85*alpha*(1-age));
                px=u;py=w;
            }
        }
        if(t<.31)for(int j=0;j<6;j++){
            double angle=2.4*j,h=(1.61-.12*(j%3))*t-4.9*t*t;
            if(h<=0)continue;
            p.oval(x+cos(angle)*t*k,y+(.6*t*sin(angle)+h)*k,.016*k,.03*k,0xfff6df,alpha);
        }
    }
    private void draw(int tile,double x,double y,double dx,double dy,float tint,double wet){
        float du=60/1024f,dv=60/512f;
        float bottom=(float)(w(tile)+dv-2*wet*dv);
        vertex(0,x,y,tint,u(tile)-du,bottom);
        vertex(5,x+dx,y,tint,u(tile)+du,bottom);
        vertex(10,x+dx,y+dy,tint,u(tile)+du,w(tile)-dv);
        vertex(15,x,y+dy,tint,u(tile)-du,w(tile)-dv);
        p.batch.draw(atlas,quad,0,20,p.indices,0,6);
    }

    void dog(Raft raft,boolean studio){
        life.update(v.r,v.b,v.now,studio);
        double yaw=v.b.yaw-v.yaw,body=yaw+life.body;
        double z=MAT.z+.5*MAT.height,s=sin(life.body),c=cos(life.body);
        double k=raft.scale(DOG.x,DOG.y,DOG.z);
        double x=raft.x(DOG.x,DOG.y,z),y=raft.y(DOG.x,DOG.y,z);
        double h=.39+.031*abs(cos(body))+.005*sin(v.now*3)+(life.focus==null?0:.034);
        double depth=raft.depth(DOG.x,DOG.y,z+.17);
        double hem=.085+.028*abs(cos(body));
        tail(raft,z,s,c);
        cel(9,body,x,y+(.5*h-hem)*k,k*(.35+.075*abs(sin(body))),k*h,0,
            depth+.013,depth-.115);
        // The white collar sits just above the lifejacket, offset toward
        // the front of the sitting body. It anchors the independent head turn.
        double nod=.009*sin(4*v.now)+(life.focus!=null&&life.focus.tree!=null?.027:0);
        double tx=x+k*.114*sin(body),ty=y+k*(h-hem+.052+nod+.018*cos(body));
        double roll=.055*sin(v.now*2.25)+.074*sin(v.now*.95)-v.b.roll;
        cel(0,yaw+life.head,tx,ty,k*.315,k*.338,roll,depth-.20,depth-.29);
    }

    private void tail(Raft raft,double z,double s,double c){
        double x=DOG.x-.12*s,y=DOG.y-.12*c,h=z+.122;
        for(int i=1;i<=7;i++){
            double t=i/7.,wave=(life.focus==null?.17:.24)*sin(life.wag-t*.82)*t;
            double aft=.12+.271*sin(t*1.65);
            double u=DOG.x-s*aft+c*wave,f=DOG.y-c*aft-s*wave;
            double l=z+.12+.145*t*t+.025*sin(life.wag+.5)*t;
            double thickness=.046+.043*sin(t*PI);
            raft.bar(x,y,h,u,f,l,thickness+.014,0x532f25,.022);
            raft.bar(x,y,h,u,f,l,thickness,i<6?0xe58a38:0xffecd1,.038);
            x=u;y=f;h=l;
        }
    }

    private void cel(int start,double angle,double x,double y,double width,double height,
                     double roll,double bottom,double top){
        double f=Illustration.folded(angle,8);
        int i=min(7,(int)f),a=start+i,b=a+1;
        float mirror=sin(angle)>=0?1:-1;
        // Short transitions on the face avoid prolonged double eyes.
        double blend=start==0?BankProfile.smooth(.36,.64,f-i):BankProfile.smooth(0,1,f-i);
        p.batch.setShader(shader);
        shader.setUniformf("basis",1f,0f,1f,0f);
        shader.setUniformf("centres",u(a),w(a),u(b),w(b));
        shader.setUniformf("scale",mirror*60/1024f,-60/512f,mirror*60/1024f,-60/512f);
        shader.setUniformf("limits",60/1024f,60/512f);
        shader.setUniformf("transition",(float)blend);
        double c=cos(roll),s=sin(roll);
        for(int j=0;j<4;j++){
            int right=j==1||j==2?1:-1,up=j<2?-1:1;
            double dx=.5*width*right,dy=.5*height*up;
            vertex(5*j,x+c*dx-s*dy,y+s*dx+c*dy,DepthInk.packed(up<0?bottom:top),right,up);
        }
        p.batch.draw(atlas,quad,0,20,p.indices,0,6);
        p.batch.setShader(null);
    }
}
