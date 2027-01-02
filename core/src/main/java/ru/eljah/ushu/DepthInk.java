package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Depth only for the boat's layered artwork. The rest of the scene is a regular 2D batch. */
final class DepthInk {
    // Same depth axis as the denominator of RiverView.k(). Smaller is nearer.
    static double distance(double forward,double z){return forward-z*(.053/.061);}
    static double clip(double d){return Math.max(-.99,Math.min(.99,d/8));}
    // A sprite already uses both UV coordinates. Use its unused red/green tint
    // for 16 bits of depth. The turn shader unpacks these BEFORE interpolating.
    static float packed(double d){
        int i=(int)Math.round(32767.5*(1+clip(d)));
        return Color.toFloatBits(i>>8,i&255,0,254);
    }

    private final Paint p;
    private final ShaderProgram ink;
    private final float[] q=new float[20];
    private final Sleeve sleeve=new Sleeve();
    DepthInk(Paint p) {
        this.p=p;
        // For solid ink the texture is a single white texel. The first UV component
        // carries the depth of that specific endpoint along a sleeve or paddle.
        ink=new ShaderProgram(
            "attribute vec4 a_position; attribute vec4 a_color; attribute vec2 a_texCoord0;\n"+
            "uniform mat4 u_projTrans; varying vec4 tint;\n"+
            "void main(){gl_Position=u_projTrans*a_position;gl_Position.z=a_texCoord0.x; tint=a_color;}",
            "#ifdef GL_ES\nprecision mediump float;\n#endif\n"+
            "varying vec4 tint; uniform sampler2D u_texture;\n"+
            "void main(){gl_FragColor=texture2D(u_texture,vec2(.5))*tint;}");
        if(!ink.isCompiled())throw new IllegalStateException(ink.getLog());
    }
    void begin(){
        p.batch.flush();
        GL20 gl=Gdx.gl;
        gl.glDepthMask(true);
        gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glEnable(GL20.GL_DEPTH_TEST);
    }
    void end(){
        p.batch.setShader(null);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthFunc(GL20.GL_LESS);
        Gdx.gl.glDepthMask(false);
    }
    void dispose(){ink.dispose();}
    private void vertex(int i,double x,double y,double z,float color){
        q[i]=(float)x;q[i+1]=(float)y;q[i+2]=color;q[i+3]=(float)clip(z);
    }
    private void emit(){
        mesh(q,p.indices);
    }
    void mesh(float[] vertices,short[] triangles){
        if(p.batch.getShader()!=ink)p.batch.setShader(ink);
        p.batch.draw(p.white,vertices,0,vertices.length,triangles,0,triangles.length);
    }
    // A zero-alpha strip still writes depth in the solid shader. The river
    // itself is already painted. Suppress only geometry below its surface.
    void water(RiverView view,double origin){
        double previous=0;
        for(int i=-10;i<=10;i++){
            double d=i*.5,f=origin+d;
            double y=view.base+f*view.pitch*view.zoom/Math.max(.33,1+f*view.lens);
            if(i>-10){
                vertex(0,0,previous,d-.5,0);
                vertex(5,p.w,previous,d-.5,0);
                vertex(10,p.w,y,d,0);
                vertex(15,0,y,d,0);
                emit();
            }
            previous=y;
        }
    }
    // Two projected sections of the same curved blade, one depth per vertex.
    void panel(double[] a,double[] b,int edge,int rgb){
        float color=Paint.pack(rgb,1);
        int i=edge*3;
        vertex(0,a[i],a[i+1],a[i+2],color);
        vertex(5,b[i],b[i+1],b[i+2],color);
        vertex(10,b[i+3],b[i+4],b[i+5],color);
        vertex(15,a[i+3],a[i+4],a[i+5],color);
        emit();
    }
    void line(double x,double y,double z,double u,double v,double d,double r,int rgb){
        float color=Paint.pack(rgb,1);
        double dx=u-x,dy=v-y;
        double s=r/Math.sqrt(dx*dx+dy*dy+1e-10);dx*=s;dy*=s;
        vertex(0,x+dy,y-dx,z,color);vertex(5,u+dy,v-dx,d,color);
        vertex(10,u-dy,v+dx,d,color);vertex(15,x-dy,y+dx,z,color);emit();
        oval(x,y,z,r,r,rgb);oval(u,v,d,r,r,rgb);
    }
    // One indexed sprite for the trim and cloth together. Clipped corners
    // overlap at the elbow without the two oval fans of a regular ink line.
    static final class Sleeve {
        final float[] vertices=new float[16*5];
        static final short[] FACES={
            0,1,4, 4,5,0, 1,2,3, 3,4,1, 5,6,7, 7,0,5,
            8,9,12, 12,13,8, 9,10,11, 11,12,9, 13,14,15, 15,8,13
        };
        void fill(double x,double y,double z,double u,double v,double d,double r,int cloth,int edge){
            double dx=u-x,dy=v-y,len=Math.sqrt(dx*dx+dy*dy);
            if(len<.001){dx=r;dy=0;}
            else{dx*=r/len;dy*=r/len;}
            for(int i=0;i<=8;i+=8){
                float color=Paint.pack(i==0?edge:cloth,1);
                // Caps retain the joint depth, even on a foreshortened arm.
                point(i,x+dy,y-dx,z,color);
                point(i+1,u+dy,v-dx,d,color);
                point(i+2,u+.8*dx+.6*dy,v+.8*dy-.6*dx,d,color);
                point(i+3,u+.8*dx-.6*dy,v+.8*dy+.6*dx,d,color);
                point(i+4,u-dy,v+dx,d,color);
                point(i+5,x-dy,y+dx,z,color);
                point(i+6,x-.8*dx-.6*dy,y-.8*dy+.6*dx,z,color);
                point(i+7,x-.8*dx+.6*dy,y-.8*dy-.6*dx,z,color);
                dx*=.63;dy*=.63;z-=.004;d-=.004;
            }
        }
        private void point(int index,double x,double y,double z,float color){
            int i=index*5;
            vertices[i]=(float)x;vertices[i+1]=(float)y;vertices[i+2]=color;vertices[i+3]=(float)clip(z);
        }
    }
    void sleeve(double x,double y,double z,double u,double v,double d,double r,int cloth,int edge){
        sleeve.fill(x,y,z,u,v,d,r,cloth,edge);
        mesh(sleeve.vertices,Sleeve.FACES);
    }
    void oval(double x,double y,double z,double rx,double ry,int rgb){
        if(p.batch.getShader()!=ink)p.batch.setShader(ink);
        p.ellipse.draw(p,x,y,rx,ry,Paint.pack(rgb,1),(float)clip(z));
    }
}
