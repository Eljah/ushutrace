package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** Union of the water triangles, in survey metres or in the current frame.
 * At a hairpin a point can belong to several sections. The local station
 * used for navigation intentionally picks just one of them. */
final class WaterFootprint {
    static final int BANDS=17;
    private static final int STRIDE=BANDS+2, BLOCK=16;
    private final double[] xs,ys;
    private final Bounds[] strips,blocks;
    private int count;

    static double column(Flow river,int i,double s){
        return i==0?river.left(s):i==BANDS+1?river.right(s):river.stripCenter(i-1,s);
    }

    private static final class Bounds {
        double left,right,bottom,top;
        void reset(){
            left=bottom=Double.POSITIVE_INFINITY;
            right=top=Double.NEGATIVE_INFINITY;
        }
        void include(double x,double y){
            left=min(left,x);right=max(right,x);
            bottom=min(bottom,y);top=max(top,y);
        }
        boolean contains(double x,double y){return x>=left&&x<=right&&y>=bottom&&y<=top;}
    }

    WaterFootprint(int size){
        xs=new double[(size+1)*STRIDE];ys=new double[xs.length];
        strips=new Bounds[size];
        blocks=new Bounds[(size+BLOCK-1)/BLOCK];
        for(int i=0;i<strips.length;i++)strips[i]=new Bounds();
        for(int i=0;i<blocks.length;i++)blocks[i]=new Bounds();
    }

    WaterFootprint(Flow river,int from,int to){
        this(to-from);
        for(int i=0;i<=strips.length;i++){
            int s=from+i;
            for(int j=0;j<STRIDE;j++){
                double d=column(river,j,s);
                xs[i*STRIDE+j]=river.east(d,s);
                ys[i*STRIDE+j]=river.north(d,s);
            }
        }
        index(strips.length);
    }

    // Reuse the exact vertex positions sent to the GPU. No allocation per frame.
    void project(float[][] rows,int size){
        for(int i=0;i<=size;i++)for(int j=0;j<STRIDE;j++){
            xs[i*STRIDE+j]=rows[i][5*j];ys[i*STRIDE+j]=rows[i][5*j+1];
        }
        index(size);
    }

    private void index(int size){
        count=size;
        for(Bounds group:blocks)group.reset();
        for(int i=0;i<size;i++){
            Bounds box=strips[i],group=blocks[i/BLOCK];
            box.reset();
            for(int k=i*STRIDE;k<(i+2)*STRIDE;k++)box.include(xs[k],ys[k]);
            group.include(box.left,box.bottom);
            group.include(box.right,box.top);
        }
    }

    boolean inFrame(int strip,double width,double height){
        Bounds box=strips[strip];
        return box.left<=width&&box.right>=0&&box.bottom<=height&&box.top>=0;
    }

    boolean covers(double x,double y){return behind(x,y,0,-1);}

    // Only count strips already painted farther along the course than
    // the two faces incident on this vertex. Never fade onto bare ground.
    boolean behind(double x,double y,int centre,int radius){
        for(int g=0;g*BLOCK<count;g++){
            if(!blocks[g].contains(x,y))continue;
            int end=min(count,(g+1)*BLOCK);
            for(int i=g*BLOCK;i<end;i++){
                if(abs(i-centre)<=radius)continue;
                if(!strips[i].contains(x,y))continue;
                // Match RiverView.surface and Paint.indices even where the
                // inner edge folds back and the two windings differ.
                for(int j=0;j<STRIDE-1;j++){
                    int a=i*STRIDE+j,b=a+STRIDE;
                    if(inside(x,y,a,a+1,b+1)||inside(x,y,b+1,b,a))return true;
                }
            }
        }
        return false;
    }

    private double cross(int a,int b,double x,double y){
        return (xs[b]-xs[a])*(y-ys[a])-(ys[b]-ys[a])*(x-xs[a]);
    }
    private boolean inside(double x,double y,int a,int b,int c){
        double d=cross(a,b,x,y),e=cross(b,c,x,y),f=cross(c,a,x,y);
        return (d>=0&&e>=0&&f>=0||d<=0&&e<=0&&f<=0)&&abs(d+e+f)>1e-10;
    }
}
