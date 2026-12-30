package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import ru.eljah.ushu.sim.LoadPlan;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Sprite atlas in the body coordinate system. The triangle grid follows the frame's
 * actual pose each tick, including roll and pitch. Only self-occlusion is quantised. */
final class HullArt {
    private final Texture frame=Paint.texture("hull.png"), packs=Paint.texture("packs.png"),
        seats=Paint.texture("saddles.png");
    private final ShaderProgram shader=new ShaderProgram(Gdx.files.internal("assets/turn.vert"),
                                                       Gdx.files.internal("assets/turn.frag"));
    private final float[] verts=new float[13*13*5];
    private final short[] indices=new short[12*12*6];
    private final Layer hull=new Layer(400,288,5,72,.28,1.52,2.76);
    private final Layer cargo=new Layer(128,112,16,78,.61,.87,1.01);
    private final Layer aft=new Layer(128,112,16,64,.51,1.03,1.10);
    private final Layer saddle=new Layer(84,84,24,78,.54,.55,.65);
    private static final class Layer {
        final int w,h,cols;
        final double ppm,z,a,b;
        Layer(int w,int h,int cols,double ppm,double z,double a,double b){
            this.w=w;this.h=h;this.cols=cols;this.ppm=ppm;this.z=z;this.a=a;this.b=b;
        }
    }
    HullArt(){
        if(!shader.isCompiled())Gdx.app.error("Hull",shader.getLog());
    }
    void dispose(){frame.dispose();packs.dispose();seats.dispose();shader.dispose();}
    void draw(Raft boat,Paint p,int group,double station,double angle){
        draw(boat,p,group,station,angle,false);
    }
    void draw(Raft boat,Paint p,int group,double station,double angle,boolean distant){
        boolean bare=group<0,seat=group>=3;
        double right=seat?LoadPlan.bag(group-3).x:0;
        if(seat)group-=3;
        Texture tex=bare?frame:seat?seats:packs;
        Layer l=bare?hull:seat?saddle:group==2?aft:cargo;
        double steps=Turn.angle(angle);
        int a=(int)steps,b=(a+1)%Turn.COUNT;
        int i=bare?Turn.frame(a):group*Turn.COUNT+a;
        int j=bare?Turn.frame(b):group*Turn.COUNT+b;
        double ax=i%l.cols+.5,ay=i/l.cols+.5,bx=j%l.cols+.5,by=j/l.cols+.5;
        double w=tex.getWidth(),h=tex.getHeight();
        double ux=ax*l.w/w,uy=ay*l.h/h;
        double ca=Turn.cos(a),sa=Turn.sin(a);
        double su=l.ppm/w*(bare?Turn.mirror(a):1),sv=-.65*l.ppm/h;
        boolean blended=shader.isCompiled();
        if(blended){
            p.layer(shader);
            shader.setUniformf("basis",(float)ca,(float)sa,(float)Turn.cos(b),(float)Turn.sin(b));
            shader.setUniformf("centres",(float)ux,(float)uy,(float)(bx*l.w/w),(float)(by*l.h/h));
            shader.setUniformf("scale",(float)su,(float)sv,(float)(l.ppm/w*(bare?Turn.mirror(b):1)),(float)sv);
            shader.setUniformf("limits",(float)((l.w*.5-1)/w),(float)((l.h*.5-1)/h));
            shader.setUniformf("transition",(float)(steps-a));
        }
        // The bags are flat, constant-depth planes. The cargo and its
        // depth relief retain the dense grid used for leg occlusion.
        int nx=bare?8:seat?4:12,ny=seat?4:12,n=0,k=0;
        if(distant){nx=seat?2:4;ny=bare?6:nx;}
        double sn=Math.sin(angle),cs=Math.cos(angle);
        for(int row=0;row<=ny;row++){
            double f=(row*2./ny-1)*l.b;
            for(int col=0;col<=nx;col++){
                double x=(col*2./nx-1)*l.a;
                // Only the two float regions move. Keep atlas coordinates, cargo
                // and seats in frame space, and blend the web between bindings.
                double u=x+right,v=f+station;
                if(bare){
                    int side=x<0?0:1;
                    double weight=Math.min(1,Math.abs(x)/.70);
                    double rel=x-(side==0?-1:1)*ru.eljah.ushu.sim.Boat.PONTOON_OFFSET;
                    u+=weight*(boat.frame().offset(side,f)+rel*boat.frame().cos(side)-x);
                    v+=weight*(boat.frame().along(side,f)-rel*boat.frame().sin(side)-f);
                }
                verts[n++]=(float)boat.x(u,v,l.z);
                verts[n++]=(float)boat.y(u,v,l.z);
                verts[n++]=blended?DepthInk.packed(boat.depth(u,v,l.z)-(bare?0:seat?-.048:packLift(x,f,sn,cs))):
                        com.badlogic.gdx.graphics.Color.WHITE_FLOAT_BITS;
                if(blended){
                    verts[n++]=(float)x;
                    verts[n++]=(float)f;
                }else{
                    verts[n++]=(float)(ux+clamp((x*ca+f*sa)*su,(l.w*.5-1)/w));
                    verts[n++]=(float)(uy+clamp((f*ca-x*sa)*sv,(l.h*.5-1)/h));
                }
                if(col<nx&&row<ny){
                    int m=row*(nx+1)+col;
                    indices[k++]=(short)m;indices[k++]=(short)(m+1);indices[k++]=(short)(m+nx+2);
                    indices[k++]=(short)(m+nx+2);indices[k++]=(short)(m+nx+1);indices[k++]=(short)m;
                }
            }
        }
        p.batch.draw(tex,verts,0,n,indices,0,k);
        if(blended&&bare)p.batch.setShader(null);
    }
    // The cargo artwork is projected onto a mid-height plane. Its lower
    // edges would cut holes in the near leg if assigned the lid's depth.
    // Bound the lift along the view ray by the sides of BakeHull.pack().
    static double packLift(double x,double f,double sn,double cs){
        double along=.12;
        double factor=1+(.65/.76)*(.053/.061);
        if(Math.abs(sn)>1e-6)along=Math.min(along,factor*(.51-Math.signum(sn)*x)/Math.abs(sn));
        if(Math.abs(cs)>1e-6)along=Math.min(along,factor*(.53+Math.signum(cs)*f)/Math.abs(cs));
        return Math.max(-.55,along);
    }
    private static double clamp(double x,double limit){return Math.max(-limit,Math.min(limit,x));}
}
