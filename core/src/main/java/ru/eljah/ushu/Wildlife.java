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
    private final float[] quad=new float[20];

    Wildlife(RiverView view){
        v=view;p=view.p;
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
    private static final double[] WIDTH={.51,.46,.46, .95,.99,.97, .67,.67,.69, .26,.33,.39};
    private static final double[] HEIGHT={.53,.53,.58, .60,.61,.70, .60,.50,.63, .50,.46,.46};
    private static final double[] FOOT={.62,.61,.61, .61,.60,.60, .64,.62,.64, .86,.67,.63};
    private static final double[] SCALE={1.67,1.33,1.50,1.78};
    private static final double[] BASE={.55,.63,.58,.47};
    // Let the painted animals stay recognisable on a phone. Use a single
    // magnification for all three poses so the feet do not pump with each nod.
    static double shoreScale(int species,double k,double zoom,double w,double h){
        double detail=min(.049*w,.069*h)*(1-BankProfile.smooth(.40,.85,1-k/zoom));
        return max(k*SCALE[species],detail/BASE[species]);
    }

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
        int pose=a.pose(v.now),index=a.species*3+pose,tile=18+index;
        double scale=shoreScale(a.species,k,v.zoom,p.w,p.h);
        // On the near side of the trunk the beak points away from the river.
        double dx=WIDTH[index]*scale*(a.tree==null?-a.side:a.side),dy=HEIGHT[index]*scale;
        if(a.tree!=null)y-=.35*dy;
        else{
            double up=a.hop(v.now);
            p.oval(x,y,abs(dx)*(.41-up*.56),scale*.05,0x261b17,alpha*(.58-up));
            y+=up*k;
        }
        x-=dx*FOOT[index];
        if(alpha>.02&&x+dx*.5>0&&x+dx*.5<p.w&&y+dy*.5>0&&y+dy*.5<p.h){
            int n=seen++&3;
            cx[n]=x+dx*.5;cy[n]=y+dy*.48;radius[n]=.81*max(abs(dx),dy);
            double edge=min(min(cx[n],p.w-cx[n]),min(cy[n],p.h-cy[n]));
            weight[n]=.91*alpha*BankProfile.smooth(.32,.62,k/v.zoom)*BankProfile.smooth(0,radius[n],edge);
        }
        // A soft contact edge keeps a dark bird readable against dappled bark.
        double rim=max(1,.035*dy);
        draw(tile,x+rim,y-rim,dx,dy,Paint.pack(0x261a16,alpha*.67));
        draw(tile,x,y,dx,dy,Paint.pack(v.weather==Weather.SUN?0xffffff:0xe1ecf3,alpha));
    }
    private void draw(int tile,double x,double y,double dx,double dy,float tint){
        float du=60/1024f,dv=60/512f;
        vertex(0,x,y,tint,u(tile)-du,w(tile)+dv);
        vertex(5,x+dx,y,tint,u(tile)+du,w(tile)+dv);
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
