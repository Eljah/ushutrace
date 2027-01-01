package ru.eljah.ushu;

import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.mix;

/** A single depth-tested trunk in the same local frame as the planted feet. */
final class StudyLog {
    // From the heart of either cut to its bark. Close pairs are growth rings.
    private static final double[] RADII={0,.13,.26,.29,.34,.52,.55,.60,.74,.77,.83,.89};
    private static final int SIDES=36, LENGTHS=12, RIM=RADII.length;
    private static final int LAST=2*RIM+LENGTHS, SIZE=(LAST+1)*SIDES;
    private static final double[] local=new double[SIZE*3];
    private static final float[] vertices=new float[SIZE*5];
    private static final short[] indices=new short[(LAST-1)*SIDES*6];

    // Bake the relief, lighting and shared edges once. The cut faces and
    // longitudinal flutes meet on the same rim, even viewed end-on.
    static {
        int index=0;
        for(int row=0;row<=LAST;row++){
            int ring=min(row,LAST-row);
            double along=max(0,min(1,(row-RIM)/(double)LENGTHS));
            for(int j=0;j<SIDES;j++){
                double a=j*(2*PI/SIDES)+.038*sin(along*11+j*.7);
                double x=sin(a),z=cos(a),grain=RiverView.noise(41*j+3);
                double radius;
                int rgb;
                if(ring<RIM){
                    radius=RADII[ring]*(1+.035*sin(3*a)+.017*cos(5*a));
                    rgb=ring%3==0?0x975732:mix(0xd7a26a,0xffdc96,.55+.3*z);
                }else{
                    // Keep the crown at the solver's radius under both soles.
                    radius=1-.048*(1-grain)*abs(x);
                    double light=.27+.36*z-.09*x+.35*(grain-.5)+.14*RiverView.noise(row*37+j);
                    rgb=mix(0x36232a,0xd39a61,light);
                }
                int i=row*SIDES+j;
                local[i*3]=StudyManeuver.LOG_RADIUS*radius*x;
                local[i*3+1]=along;
                local[i*3+2]=StudyManeuver.LOG_RADIUS*radius*z;
                vertices[i*5+2]=Paint.pack(rgb,1);
                if(row==LAST)continue;
                int next=row*SIDES+(j+1)%SIDES;
                if(row>0){
                    indices[index++]=(short)i;indices[index++]=(short)next;indices[index++]=(short)(i+SIDES);
                }
                if(row<LAST-1){
                    indices[index++]=(short)(i+SIDES);indices[index++]=(short)next;indices[index++]=(short)(next+SIDES);
                }
            }
        }
    }

    static void draw(Raft raft,DepthInk ink,StudyManeuver m){
        for(int i=0,j=0;i<local.length;i+=3,j+=5){
            double x=m.logX+local[i],y=m.logStart+(m.logEnd-m.logStart)*local[i+1],z=m.logZ+local[i+2];
            vertices[j]=(float)raft.x(x,y,z);
            vertices[j+1]=(float)raft.y(x,y,z);
            vertices[j+3]=(float)DepthInk.clip(raft.depth(x,y,z));
        }
        ink.mesh(vertices,indices);
        // Broken branch on the outboard flank, aft of the two boots.
        double side=signum(m.logX),x=m.logX+.13*side,y=m.logStart+.54,z=m.logZ+.09;
        raft.bar(x,y,z,x+.17*side,y-.12,z+.16,.106,0x553725);
        raft.bar(x,y,z+.02,x+.17*side,y-.12,z+.18,.056,0x99613b);
        raft.bead(x+.17*side,y-.12,z+.17,.042,.037,0xeab570);
    }
}
