package ru.eljah.ushu;

/** An indexed fan along the rim. One submission per ellipse, no duplicate
 * vertices or degenerate triangles, even for the small bank shadows. */
final class OvalMesh {
    private static final double[] X=new double[20],Y=new double[20];
    private static final short[] TRI=new short[54];
    static {
        for(int i=0;i<20;i++){
            X[i]=Math.cos(i*.1*Math.PI);
            Y[i]=Math.sin(i*.1*Math.PI);
            if(i>=2){
                TRI[3*(i-2)+1]=(short)(i-1);
                TRI[3*(i-2)+2]=(short)i;
            }
        }
    }
    private final float[] v=new float[100];
    int fill(double x,double y,double rx,double ry,float colour,float depth){
        int step=rx<7?2:1;
        int j=0;
        for(int i=0;i<20;i+=step){
            v[j++]=(float)(x+rx*X[i]);
            v[j++]=(float)(y+ry*Y[i]);
            v[j++]=colour;
            v[j++]=depth;
            v[j++]=0;
        }
        return j;
    }
    void draw(Paint p,double x,double y,double rx,double ry,float colour,float depth){
        if(x+rx<0||x-rx>p.w||y+ry<0||y-ry>p.h)return;
        int count=fill(x,y,rx,ry,colour,depth);
        p.batch.draw(p.white,v,0,count,TRI,0,3*(count/5-2));
    }
}
