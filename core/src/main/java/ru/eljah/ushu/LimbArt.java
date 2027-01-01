package ru.eljah.ushu;

import static java.lang.Math.*;

/** Tapered skin sections, projected between the same joints as the sleeves.
 * The two rounded ends share the radius and depth of their common joint. */
final class LimbArt {
    // Radius in metres at the root, muscle belly, joint and wrist or ankle.
    private static final double[] UPPER={.054,.059,.052,.050,.044,.039};
    private static final double[] FORE ={.039,.044,.042,.036,.030,.027};
    private static final double[] THIGH={.079,.081,.076,.068,.058,.052};
    private static final double[] SHIN ={.052,.055,.054,.045,.035,.032};
    private static final double[] ALONG={0,.17,.34,.55,.78,1};
    private static final double[] ACROSS={-1,-.89,-.82,-.50,0,.50,.82,.89,1};
    private static final int COLS=ACROSS.length,ROWS=ALONG.length+4;
    private static final double[] ROUND=new double[COLS];
    private static final short[] FACES=new short[(ROWS-1)*(COLS-1)*6];
    private static final float OUTLINE=Paint.pack(0x492c2c,1);
    private static final float[] TONE=new float[33];
    static {
        for(int c=0;c<COLS;c++)ROUND[c]=sqrt(1-ACROSS[c]*ACROSS[c]);
        int i=0;
        for(int r=0;r<ROWS-1;r++)for(int c=0;c<COLS-1;c++){
            short a=(short)(r*COLS+c),b=(short)(a+COLS);
            FACES[i++]=a;FACES[i++]=b;FACES[i++]=(short)(a+1);
            FACES[i++]=(short)(a+1);FACES[i++]=b;FACES[i++]=(short)(b+1);
        }
        for(int t=0;t<TONE.length;t++){
            int tint=t<19?Paint.mix(0xa84f36,Complexion.SKIN,t/19.):
                Paint.mix(Complexion.SKIN,0xffdfaf,(t-19)/16.);
            TONE[t]=Paint.pack(tint,1);
        }
    }

    private final Raft raft;
    private final DepthInk ink;
    private final float[] vertices=new float[ROWS*COLS*5];
    LimbArt(Raft raft,DepthInk ink){this.raft=raft;this.ink=ink;}
    void arm(RowPose.Arm arm){
        section(arm.root,arm.elbow,UPPER);
        section(arm.elbow,arm.hand,FORE);
    }
    void leg(LegPose leg){
        section(leg.hip,leg.knee,THIGH);
        section(leg.knee,leg.ankle,SHIN);
    }
    private void section(RowPose.Point a,RowPose.Point b,double[] radii){
        double x=raft.x(a.x,a.y,a.z),y=raft.y(a.x,a.y,a.z);
        double dx=raft.x(b.x,b.y,b.z)-x,dy=raft.y(b.x,b.y,b.z)-y;
        double len=sqrt(dx*dx+dy*dy);
        double cs=len<.001?1:dx/len,sn=len<.001?0:dy/len;
        double ka=raft.scale(a.x,a.y,a.z),kb=raft.scale(b.x,b.y,b.z);
        double za=raft.depth(a),zb=raft.depth(b);
        // Keep the light at the upper left of the screen through a turn.
        double along=-.34*cs+.54*sn,across=.34*sn+.54*cs;
        int i=0;
        for(int r=0;r<ROWS;r++){
            int k=max(0,min(ALONG.length-1,r-2));
            double t=ALONG[k],radius=radii[k],pixels=radius*(ka+t*(kb-ka));
            double cap=r==0?-1:r==1?-.87:r==ROWS-2?.87:r==ROWS-1?1:0;
            double px=x+t*dx,py=y+t*dy,pz=za+t*(zb-za);
            boolean joint=(r<2&&(radii==SHIN||radii==FORE))||
                    (r>=ROWS-2&&(radii==THIGH||radii==UPPER));
            for(int c=0;c<COLS;c++){
                double u=ACROSS[c],v=ROUND[c]*cap;
                double facing=ROUND[c]*(cap==0?1:.49);
                double light=across*u+along*v+.76*facing;
                boolean rim=c==0||c==COLS-1||r==0||r==ROWS-1;
                // Recess the ink at the silhouette. The other bone can cover
                // the joining seam without painting a ring around the joint.
                double z=pz-radius*(rim?-.28:facing*.84);
                vertices[i++]=(float)(px+pixels*(cs*v-sn*u));
                vertices[i++]=(float)(py+pixels*(sn*v+cs*u));
                // Ease the shin into the instep instead of drawing a cuff.
                if(radii==SHIN&&r>=ROWS-3){
                    double blend=(r-(ROWS-3))*.5;
                    light+=(.70-light)*blend;
                    if(r>ROWS-3)rim=false;
                }
                vertices[i++]=rim?(joint?TONE[12]:OUTLINE):TONE[max(0,min(32,(int)(6+24*light)))];
                vertices[i++]=(float)DepthInk.clip(z);
                vertices[i++]=0;
            }
        }
        ink.mesh(vertices,FACES);
    }
}
