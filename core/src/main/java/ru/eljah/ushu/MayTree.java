package ru.eljah.ushu;

import com.badlogic.gdx.utils.NumberUtils;

import static java.lang.Math.*;
import static ru.eljah.ushu.BankPlanting.*;
import static ru.eljah.ushu.BankProfile.smooth;

/** A May tree is a trunk and two chains of bough, fork and spray.
 *  Rebuild directly in a single, shared PolygonSpriteBatch scratch mesh. */
final class MayTree {
    // Preserve the whole 16-bit variation even on the web. The 16-bit
    // multiply stays below 2^32 and is exact in GWT's number representation.
    static short code(int seed){
        int n=(seed^(seed>>>16))&65535;
        n=(n*40503)&65535;
        n=((n^(n>>>8))*25793)&65535;
        return (short)(n^(n>>>7));
    }

    // Socket heights measured up from the foot of the 246 x 498 tile.
    // The first 30% is upright; a woodpecker may grip the trunk there.
    private static final double[] ROW={0,.30,.50,.68,.84,1};
    private static final int BASE=18;
    static final int DISTANT=56;
    // Source socket x positions in the May sheet, for the low or high limb.
    // Each fork of the birch and alder has its own attachment.
    private static final int[][] SOCKET={
        {127,129,127,130},{382,387,381,386},{610,666,605,677},{865,909,865,923}
    };
    // Two original fans per species. Each quadrilateral runs from the
    // two sides of the branch collar to the outer corners of its silhouette.
    private static final int[][] FAN={
        {119,202,113,219,29,269,15,174}, {127,92,113,103,38,132,62,31},
        {387,158,382,185,443,260,476,219},{382,249,377,273,320,346,289,266},
        {605,267,604,278,538,302,525,224},{684,164,690,172,751,168,738,86},
        {937,262,940,274,1011,293,995,215},{861,158,863,166,813,130,844,73}
    };
    // The red pine extends in broad horizontal tiers. Spruce branches
    // droop, birches carry bent tips, alder shoots reach up.
    private static final double[] SLOPE={.012,-.102,.033,.089};
    private static final double[] TIP={.031,-.054,-.069,.029};
    private static final double[] REACH={.36,.31,.28,.27};
    private static final double[] WIDTH={.199,.172,.133,.135};
    private static final int BRANCH_QUADS=12;
    final float[] vertices=new float[(BASE+4*BRANCH_QUADS)*5];
    // Draw daughter shoots first. The parent covers their cut ends.
    final short[] indices=new short[6*BRANCH_QUADS+60];
    private int size;
    private double x,y,w,h,lean;
    private float tint;

    MayTree(){
        int k=0;
        for(int f=BRANCH_QUADS-1;f>=0;f--)k=quad(k,BASE+f*4,2);
        for(int row=0;row<5;row++)for(int col=0;col<2;col++)k=quad(k,3*row+col,4);
    }
    private int quad(int k,int i,int top){
        indices[k++]=(short)i;indices[k++]=(short)(i+1);indices[k++]=(short)(i+top);
        indices[k++]=(short)(i+top);indices[k++]=(short)(i+3);indices[k++]=(short)i;
        return k;
    }
    int vertexFloats(){return size*5;}
    int firstIndex(){return (BRANCH_QUADS-(size-BASE)/4)*6;}
    private static float fade(int abgr,double alpha){
        return NumberUtils.intToFloatColor((abgr&0xffffff)|((int)(255*alpha)<<24));
    }

    private void point(double u,double v,double tx,double ty){
        int j=5*size++;
        vertices[j]=(float)(x+u*w+lean*v);
        vertices[j+1]=(float)(y+v*h);
        vertices[j+2]=tint;
        vertices[j+3]=(float)(tx/1024.);
        vertices[j+4]=(float)(ty/1024.);
    }

    /** No per-tree arrays, skeleton objects, random stream, or camera-dependent seed. */
    void build(int kind,short code,double x,double y,double w,double h,double lean,float color){
        this.x=x;this.y=y;this.w=w;this.h=h;this.lean=lean;tint=color;size=0;
        int root=code&15,bough=(code>>>4)&15,fork=(code>>>8)&15,spray=(code>>>12)&15;
        int tile=kind*256+5;
        double pivot=kind>=BIRCH?.45:.5;
        double pixels=abs(h);
        // Converge to the one-quad silhouette before changing topology.
        double detail=smooth(DISTANT,96,pixels);
        double girth=1+detail*(-.18+.115*(root&3));
        double bend=detail*((root>>>2)-1.5)*(kind==SPRUCE?.033:.056);
        for(int i=0;i<ROW.length;i++){
            double v=ROW[i],u=pivot+bend*max(0,v-.3)/.7;
            int bits=i<=2?bough:i==3?fork:spray;
            double left=i<2?girth:1+detail*(-.21+.135*(bits&3));
            double right=i<2?girth:1+detail*(-.21+.135*(bits>>>2));
            // Move the whole insertion row, not the cut edges of its parts.
            double level=v+(i<2||i==5?0:detail*((bits&3)+(bits>>>2)-3)*.012);
            point(u-pivot*left,level,tile,505-v*498);
            point(u,level,tile+pivot*246,505-v*498);
            point(u+(1-pivot)*right,level,tile+246,505-v*498);
        }
        int abgr=NumberUtils.floatToIntColor(color);
        double opacity=(abgr>>>24)/255.;
        // Do not re-darken a tree fading in front of the boat. Subpixel
        // tips fade out before the larger boughs; the parent silhouette stays.
        if(pixels<=96||opacity<=.18)return;
        double strength=opacity*smooth(.18,.92,opacity);
        for(int side=0;side<2;side++){
            // Interleave left and right fans by level. The mesh for any
            // smaller scale is always a prefix of the close-up mesh.
            size=BASE+side*8;
            int shift=side*2;
            int a=(bough>>>shift)&3,b=(fork>>>shift)&3,c=(spray>>>shift)&3;
            double sign=side==0?-1:1;
            int high=(a&1)^side;
            int bits=high==0?bough:fork;
            double base=ROW[2+high];
            double v=base+((bits&3)+(bits>>>2)-3)*.012,u=pivot+bend*(base-.3)/.7;
            double socket=(SOCKET[kind][high*2+side]-tile)/246.-pivot;
            u+=socket*(.79+.135*(socket<0?bits&3:bits>>>2));
            double dx=sign*REACH[kind]*(.71+.102*a);
            double dy=SLOPE[kind]+.028*(a-1.5);
            int art=kind*2;
            tint=fade(abgr,strength*smooth(96,155,pixels));
            fan(art,u,v,dx,dy,WIDTH[kind]);
            if(pixels<=160)continue;
            // A lateral fork grows from the first bough, and the last
            // spray inherits both angles and its parent attachment.
            u+=dx*.61;v+=dy*.61;
            dx*=.38+.106*b;
            dy=kind==SPRUCE?dy*.49-.079+.03*b:dy*.45+(b<2?-.053:.06);
            tint=fade(abgr,strength*smooth(160,205,pixels));
            size+=8;
            fan(art+1,u,v,dx,dy,WIDTH[kind]*.70);
            if(pixels<=206)continue;
            u+=dx*.69;v+=dy*.69;
            dx=sign*(.069+.024*c);dy=dy*.28+TIP[kind]+.02*(c-1.5);
            tint=fade(abgr,strength*smooth(206,268,pixels));
            size+=8;
            fan(art+(c&1),u,v,dx,dy,WIDTH[kind]*.49);
        }
    }

    private void fan(int art,double u,double v,double du,double dv,double width){
        int[] uv=FAN[art];
        // Work in half-width tree units before the billboard transform.
        double k=width/sqrt(du*du+4*dv*dv);
        double nx=-2*dv*k,ny=.5*du*k;
        if(du<0){nx=-nx;ny=-ny;}
        point(u+nx*.14,v+ny*.14,uv[0],uv[1]);
        point(u-nx*.14,v-ny*.14,uv[2],uv[3]);
        point(u+du-nx,v+dv-ny,uv[4],uv[5]);
        point(u+du+nx,v+dv+ny,uv[6],uv[7]);
        // Continue the actual wood under the open fan to the next joint.
        // A narrow tapered strip from the shaded bark covers any transparent
        // crotch without filling in the sky between twigs.
        double t=art<4?.057:.032;
        point(u+nx*t,v+ny*t,121,441);
        point(u-nx*t,v-ny*t,125,441);
        point(u+du*.81-nx*t*.26,v+dv*.81-ny*t*.26,125,375);
        point(u+du*.81+nx*t*.26,v+dv*.81+ny*t*.26,121,375);
    }
}
