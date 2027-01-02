package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

import static java.lang.Math.*;

/** The waist follows the saddle while the shoulders turn with the paddle.
 * Swimwear follows the body. The rain shell fits over the flotation vest. */
final class SwimArt {
    private static final int SIDES=20;
    // Height along the hip-to-neck axis, half width, half thickness (metres).
    // Smooth waist-to-rib transition, then shoulder caps and neck.
    private static final double[][] RINGS={
        {-.14,.01,.01},{-.10,.125,.085},{.02,.176,.128},{.16,.171,.115},
        {.26,.152,.106},{.36,.143,.100},{.46,.148,.103},{.56,.157,.112},
        {.68,.169,.122},{.78,.173,.117},{.87,.178,.105},{.96,.201,.092},
        {1.015,.197,.081},{1.06,.131,.068},{1.10,.07,.062},{1.19,.062,.058}
    };

    // A flared hem around the saddle, air around the vest, then a folded
    // hood behind a raised storm collar. Same topology as the swim layer.
    private static final double[][] SHELL={
        {-.25,.305,.236},{-.215,.31,.24},{-.135,.299,.231},{-.02,.286,.229},
        {.13,.265,.22},{.24,.251,.205},{.385,.245,.202},{.435,.244,.204},
        {.59,.254,.202},{.75,.257,.202},{.86,.264,.188},{.965,.259,.164},
        {1.015,.235,.152},{1.065,.163,.132},{1.115,.154,.129},{1.16,.107,.097}
    };

    static final class Mesh {
        static final int ROW=SIDES+1;
        final float[] vertices=new float[RINGS.length*ROW*5];
        final short[] indices=new short[(RINGS.length-1)*SIDES*6];
        private final double[] right=new double[ROW],front=new double[ROW],fold=new double[ROW];

        Mesh(){
            for(int i=0;i<ROW;i++){
                double angle=PI*(2.*i/SIDES-1);
                right[i]=sin(angle);
                front[i]=cos(angle);
                fold[i]=.65*cos(6*angle)+.35*sin(4*angle);
            }
            int j=0;
            for(int row=1;row<RINGS.length;row++)for(int i=0;i<SIDES;i++){
                int a=(row-1)*ROW+i;
                indices[j++]=(short)a;indices[j++]=(short)(a+1);indices[j++]=(short)(a+ROW);
                indices[j++]=(short)(a+1);indices[j++]=(short)(a+ROW+1);indices[j++]=(short)(a+ROW);
            }
        }

        void pose(RowPose pose,Crew.Friend friend,double hips,boolean rain){
            pose(pose,friend,hips,rain,1);
        }
        void pose(RowPose pose,Crew.Friend friend,double hips,boolean rain,double coverage){
            RowPose.Point h=pose.hip,n=pose.neck;
            double dx=n.x-h.x,dy=n.y-h.y,dz=n.z-h.z;
            double tilt=atan2(dx*sin(pose.twist)+dy*cos(pose.twist),max(.04,dz));
            double fit=1+(friend.kg-68)*.002;
            boolean bikini=friend.gear.kind==Crew.Swimwear.BIKINI;
            int at=0;
            for(double[] ring:rain?SHELL:RINGS){
                // Gather the fabric up at the collar while the hands lift it.
                double t=1.16+(ring[0]-1.16)*coverage,turn=BankProfile.smooth(.12,.96,t);
                double yaw=hips+(pose.twist-hips)*turn;
                double cs=cos(yaw),sn=sin(yaw),lean=tilt*turn;
                double along=cos(lean),up=-sin(lean);
                double waist=rain?1:1+(bikini?-.07:.045)*(1-BankProfile.smooth(.36,.86,t));
                double width=ring[1]*fit*waist;
                double centre=max(0,t)*(t<1?.76+.24*turn:1);
                double rise=t>1?min(1,(t-1)/.19):0;
                double x=h.x+dx*centre+rise*(pose.head.x-n.x-.19*dx)*.45;
                double y=h.y+dy*centre+rise*(pose.head.y-n.y-.19*dy)*.45;
                double z=h.z+dz*t;
                double shoulder=rain?0:BankProfile.smooth(.71,.97,t)*(1-BankProfile.smooth(1.015,1.10,t));
                double slack=rain?1-BankProfile.smooth(-.25,.69,t):0;
                double hood=rain?.065*BankProfile.smooth(.63,1.07,t):0;
                for(int i=0;i<ROW;i++){
                    double a=right[i]*width,f=front[i]*ring[2]*fit,lift=0;
                    if(rain){
                        // Fabric rests on the thighs at the front, hangs free
                        // on the sides and moves slightly with each pull.
                        double crease=fold[i]+.42*right[i]*pose.side*pose.power;
                        double flare=1+(.016+.079*slack)*crease;
                        a*=flare;
                        f=f*flare+min(0,front[i])*hood;
                        lift=slack*(.134*max(0,front[i])+.024*crease);
                    }else{
                        // The pulling shoulder drops while the other rises.
                        // Follow the actual arm anchors through turns and rests.
                        RowPose.Point root=right[i]*pose.side>0?pose.out.root:pose.in.root;
                        lift=(root.z-n.z)*shoulder*abs(right[i]);
                    }
                    vertices[at++]=(float)(x+cs*a+sn*f*along);
                    vertices[at++]=(float)(y-sn*a+cs*f*along);
                    vertices[at++]=(float)(z+up*f+lift);
                    vertices[at++]=(float)(2.*i/SIDES-1);
                    vertices[at++]=(float)ring[0];
                }
            }
        }
    }

    private final Mesh mesh=new Mesh();
    private ShaderProgram swim,rain;
    private static ShaderProgram program(String fragment){
        ShaderProgram shader=new ShaderProgram(Gdx.files.internal("assets/swim.vert"),
                Gdx.files.internal("assets/"+fragment+".frag"));
        if(!shader.isCompiled())throw new IllegalStateException(shader.getLog());
        return shader;
    }
    void dispose(){
        if(swim!=null)swim.dispose();
        if(rain!=null)rain.dispose();
    }

    void draw(Paint p,Raft raft,RowPose pose,Crew.Friend friend,double hips,Outfit.Item kit,double coverage){
        boolean shell=kit.style==Outfit.RAIN;
        if(shell&&rain==null)rain=program("rain");
        if(!shell&&swim==null)swim=program("swim");
        ShaderProgram shader=shell?rain:swim;
        mesh.pose(pose,friend,hips,shell,coverage);
        float[] v=mesh.vertices;
        raft.project(v);
        p.layer(shader);
        Illustration.colour(shader,"fabric",kit.colour);
        Illustration.colour(shader,"trim",kit.trim);
        if(!shell){
            Illustration.colour(shader,"skin",Complexion.SKIN);
            shader.setUniformf("bikini",friend.gear.kind==Crew.Swimwear.BIKINI?1f:0f);
            shader.setUniformf("cut",kit.style,(float)friend.gear.hem);
        }
        p.batch.draw(p.white,v,0,v.length,mesh.indices,0,mesh.indices.length);
    }
}
