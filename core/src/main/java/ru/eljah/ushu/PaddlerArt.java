package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Disposable;

/** Counterpart of tools/BakePaddlers.java. One complete turn in steps of 3.75 degrees. */
final class PaddlerArt implements Disposable {
    static final int COUNT=Turn.COUNT;
    static final double STEP=2*Math.PI/COUNT;
    private final Texture atlas=Paint.texture("paddlers.png");
    private final ShaderProgram shader=new ShaderProgram(Gdx.files.internal("assets/turn.vert"),
                                                       Gdx.files.internal("assets/turn.frag"));
    private final float[] vertices=new float[20];
    private final short[] indices={0,1,2,2,3,0};

    PaddlerArt(){
        if(!shader.isCompiled())Gdx.app.error("PaddlerArt",shader.getLog());
    }
    static int index(double yaw){
        int i=(int)Math.floor(yaw/STEP+.5);
        return (i%COUNT+COUNT)%COUNT;
    }
    void draw(Paint p,boolean head,int id,double x,double y,double k,double yaw,double roll,double stretch,
              double depth,double slope){
        sprite(p,head,id,x,y,k,yaw,roll,stretch,depth,slope,false);
    }
    // Each small figure selects a tile with its own vertex UVs. Keep the
    // existing alpha cutoff and depth encoding, with no per-person uniforms.
    void beginDistant(Paint p){
        if(!shader.isCompiled()){p.batch.setShader(null);return;}
        p.layer(shader);
        shader.setUniformf("basis",1,0,1,0);
        shader.setUniformf("centres",0,0,0,0);
        shader.setUniformf("scale",1,1,1,1);
        shader.setUniformf("limits",1,1);
        shader.setUniformf("transition",0);
    }
    void distant(Paint p,boolean head,int id,double x,double y,double k,double yaw,double roll,
                 double depth,double slope){
        sprite(p,head,id,x,y,k,yaw,roll,1,depth,slope,true);
    }
    private void sprite(Paint p,boolean head,int id,double x,double y,double k,double yaw,double roll,double stretch,
                        double depth,double slope,boolean distant){
        int tile=head?56:40,cols=head?36:51,top=head?0:1344;
        double step=Turn.angle(yaw);
        int a=(int)step,b=(a+1)%COUNT;
        boolean blend=!distant&&shader.isCompiled();
        int i=id*COUNT+(blend?a:index(yaw)),j=id*COUNT+b;
        float t=(float)(step-a);
        float ux=((i%cols+.5f)*tile)/atlas.getWidth(),uy=((i/cols+.5f)*tile+top)/atlas.getHeight();
        float sx=tile*.5f/atlas.getWidth(),sy=tile*.5f/atlas.getHeight();
        if(blend){
            p.batch.setShader(shader);
            // Rotate each source towards the exact joint angle before blending.
            double da=-.60*t*STEP,db=.60*(1-t)*STEP;
            shader.setUniformf("basis",(float)Math.cos(da),(float)Math.sin(da),
                (float)Math.cos(db),(float)Math.sin(db));
            shader.setUniformf("centres",ux,uy,((j%cols+.5f)*tile)/atlas.getWidth(),
                ((j/cols+.5f)*tile+top)/atlas.getHeight());
            shader.setUniformf("scale",sx,-sy,sx,-sy);
            shader.setUniformf("limits",sx,sy);
            shader.setUniformf("transition",t);
        }else roll-=.60*STEP*(t-Math.floor(t+.5));
        double w=k*(head?.37:.43),h=w*stretch;
        double cs=Math.cos(roll),sn=Math.sin(roll);
        for(int v=0;v<4;v++){
            int u=v==1||v==2?1:-1,m=v>=2?1:-1;
            int q=v*5;
            vertices[q]=(float)(x+u*w*cs-m*h*sn);
            vertices[q+1]=(float)(y+u*w*sn+m*h*cs);
            vertices[q+2]=shader.isCompiled()?DepthInk.packed(depth+m*slope):Color.WHITE_FLOAT_BITS;
            vertices[q+3]=blend?u:ux+u*sx;
            vertices[q+4]=blend?m:uy-m*sy;
        }
        p.batch.draw(atlas,vertices,0,vertices.length,indices,0,indices.length);
        if(blend)p.batch.setShader(null);
    }
    @Override public void dispose(){atlas.dispose();shader.dispose();}
}
