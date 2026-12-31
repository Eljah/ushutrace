package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

import static java.lang.Math.*;

/** A sleeveless buoyancy aid on a moving torso. The waist follows the saddle
 * while the shoulder straps turn with the paddle. All dimensions in metres. */
final class SwimArt {
    static final double SHORTS_HEM=.82;
    private static final int SIDES=20;
    // Height along the hip-to-neck axis, half width, half thickness.
    // The abrupt widening above the waist is the bottom of the foam panels.
    private static final double[][] RINGS={
        {-.14,.01,.01},{-.10,.125,.085},{.02,.176,.128},{.16,.171,.115},
        {.26,.143,.106},{.36,.143,.104},{.385,.182,.142},{.435,.19,.151},
        {.59,.207,.164},{.75,.213,.168},{.86,.21,.151},{.965,.212,.122},
        {1.015,.185,.095},{1.06,.13,.074},{1.10,.07,.062},{1.19,.062,.058}
    };

    static final class Mesh {
        static final int ROW=SIDES+1;
        final float[] vertices=new float[RINGS.length*ROW*5];
        final short[] indices=new short[(RINGS.length-1)*SIDES*6];
        private final double[] right=new double[ROW],front=new double[ROW],armhole=new double[ROW];

        Mesh(){
            for(int i=0;i<ROW;i++){
                double angle=PI*(2.*i/SIDES-1);
                right[i]=sin(angle);
                front[i]=cos(angle);
                armhole[i]=pow(right[i],8);
            }
            int j=0;
            for(int row=1;row<RINGS.length;row++)for(int i=0;i<SIDES;i++){
                int a=(row-1)*ROW+i;
                indices[j++]=(short)a;indices[j++]=(short)(a+1);indices[j++]=(short)(a+ROW);
                indices[j++]=(short)(a+1);indices[j++]=(short)(a+ROW+1);indices[j++]=(short)(a+ROW);
            }
        }

        void pose(RowPose pose,Crew.Friend friend,double hips){
            RowPose.Point h=pose.hip,n=pose.neck;
            double dx=n.x-h.x,dy=n.y-h.y,dz=n.z-h.z;
            double tilt=atan2(dx*sin(pose.twist)+dy*cos(pose.twist),max(.04,dz));
            double fit=1+(friend.kg-68)*.002;
            boolean bikini=friend.swimwear==Crew.Swimwear.BIKINI;
            int at=0;
            for(double[] ring:RINGS){
                double t=ring[0],turn=BankProfile.smooth(.12,.96,t);
                double yaw=hips+(pose.twist-hips)*turn;
                double cs=cos(yaw),sn=sin(yaw),lean=tilt*turn;
                double along=cos(lean),up=-sin(lean);
                double waist=bikini?.93:1.045;
                double width=ring[1]*fit*(t<=.36?waist:1);
                double centre=max(0,t)*(t<1?.76+.24*turn:1);
                double rise=t>1?min(1,(t-1)/.19):0;
                double x=h.x+dx*centre+rise*(pose.head.x-n.x-.19*dx)*.45;
                double y=h.y+dy*centre+rise*(pose.head.y-n.y-.19*dy)*.45;
                double z=h.z+dz*t;
                double aperture=t>.60&&t<1?.26*max(0,1-abs(t-.84)*4.4):0;
                for(int i=0;i<ROW;i++){
                    double a=right[i]*width*(1-aperture*armhole[i]),f=front[i]*ring[2]*fit;
                    vertices[at++]=(float)(x+cs*a+sn*f*along);
                    vertices[at++]=(float)(y-sn*a+cs*f*along);
                    vertices[at++]=(float)(z+up*f);
                    vertices[at++]=(float)(2.*i/SIDES-1);
                    vertices[at++]=(float)t;
                }
            }
        }
    }

    private final Mesh mesh=new Mesh();
    private final ShaderProgram shader=new ShaderProgram(Gdx.files.internal("assets/swim.vert"),
            Gdx.files.internal("assets/swim.frag"));
    SwimArt(){
        if(!shader.isCompiled())throw new IllegalStateException(shader.getLog());
    }
    void dispose(){shader.dispose();}

    void draw(Paint p,Raft raft,RowPose pose,Crew.Friend friend,double hips,Outfit.Item kit){
        mesh.pose(pose,friend,hips);
        float[] v=mesh.vertices;
        raft.project(v);
        p.layer(shader);
        Illustration.colour(shader,"skin",Complexion.SKIN);
        Illustration.colour(shader,"fabric",kit.colour);
        Illustration.colour(shader,"foam",kit.vest);
        shader.setUniformf("bikini",friend.swimwear==Crew.Swimwear.BIKINI?1f:0f);
        p.batch.draw(p.white,v,0,v.length,mesh.indices,0,mesh.indices.length);
    }
}
