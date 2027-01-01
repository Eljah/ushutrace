package ru.eljah.ushu;

import static java.lang.Math.*;

/** Bare feet in the same boat frame as the shin and the planted sole. */
final class FootArt {
    // Ankle-relative forward distance, lateral centre, half width, bottom
    // and top above the sole. The arch rises on the big-toe side only.
    private static final double[][] FOOT={
        {-.054,    0,.016,.012,.060},
        {-.035,    0,.032,.002,.095},
        {    0,    0,.035,   0,LegPose.SOLE+.014},
        { .024, .004,.034,.005,.094},
        { .048, .005,.041,.003,.067},
        { .073,    0,.050,   0,.047},
        { .089,-.002,.049,.001,.036},
        { .097,-.007,.039,.006,.026}
    };
    // Medial to lateral: centre, half width, length lost from the longest toe.
    private static final double[][] TOES={
        {-.036,.014,0},{-.012,.0105,.002},{.008,.0095,.007},
        {.026,.009,.014},{.042,.008,.023}
    };
    private static final double[][] DISTANT={
        FOOT[0],FOOT[2],FOOT[5],{LegPose.TOE,-.016,.033,0,.028}
    };

    static final class Mesh {
        private final float[] local;
        final float[] vertices;
        final short[] indices;
        private int count,index;

        Mesh(int detail){
            double[][] body=detail==0?DISTANT:FOOT;
            int sides=detail==2?8:4;
            int toeSides=detail==2?6:4,rows=detail==2?3:2;
            int toes=detail==0?0:TOES.length;
            int size=sides*body.length+toes*toeSides*rows;
            local=new float[size*3];
            vertices=new float[size*5];
            // Each closed tube has two triangles per vertex minus four.
            indices=new short[6*(size-2*(1+toes))];
            for(double[] r:body)
                ring(sides,r[0],r[1],r[2],r[3],r[4],false);
            close(sides,body.length);
            for(int i=0;i<toes;i++){
                double[] toe=TOES[i];
                double x=toe[0],w=toe[1],tip=LegPose.TOE-toe[2];
                ring(toeSides,.080,x,w,.003,2*w+.006,true);
                if(rows==3)ring(toeSides,tip-.009,x,w,0,2*w+.004,true);
                ring(toeSides,tip,x,.62*w,0,1.55*w+.003,true);
                close(toeSides,rows);
            }
        }

        private void ring(int sides,double y,double centre,double width,double low,double high,boolean toe){
            for(int j=0;j<sides;j++){
                double angle=2*PI*j/sides,up=cos(angle),across=sin(angle);
                if(sides==6)across/=sin(PI/3);
                double arch=toe?0:.019*max(0,1-abs(y-.035)/.035)*max(0,-across);
                double z=low+(high-low)*(.5+.5*up)+arch;
                local[3*count]=(float)(centre+width*across);
                local[3*count+1]=(float)y;
                local[3*count+2]=(float)z;
                // Darker flanks separate the digits without drawing extra outlines.
                double light=up-(toe?.5:.08)*abs(across);
                int colour=light>.65?Paint.mix(Complexion.SKIN,0xffdfaf,1.4*(light-.65)):
                        Paint.mix(toe?0x783a32:0xa84f36,Complexion.SKIN,.65+.54*light);
                vertices[5*count+2]=Paint.pack(colour,1);
                count++;
            }
        }

        private void triangle(int a,int b,int c){
            indices[index++]=(short)a;indices[index++]=(short)b;indices[index++]=(short)c;
        }
        private void close(int sides,int rows){
            int start=count-sides*rows,end=count-sides;
            for(int row=start;row<end;row+=sides)for(int j=0;j<sides;j++){
                int a=row+j,b=row+(j+1)%sides;
                triangle(a,b,a+sides);
                triangle(a+sides,b,b+sides);
            }
            for(int j=1;j<sides-1;j++){
                triangle(start,start+j+1,start+j);
                triangle(end,end+j,end+j+1);
            }
        }

        void pose(LegPose leg,int sign){
            double cs=cos(leg.toeYaw),sn=sin(leg.toeYaw);
            RowPose.Point a=leg.ankle;
            // Mirror across the foot, then turn the whole foot towards the log.
            // Keep colour in slot 2 and use the depth slot for height until projection.
            for(int i=0,j=0;i<local.length;i+=3,j+=5){
                double x=local[i]*sign,y=local[i+1];
                vertices[j]=(float)(a.x+cs*x+sn*y);
                vertices[j+1]=(float)(a.y-sn*x+cs*y);
                vertices[j+3]=(float)(a.z-LegPose.SOLE+local[i+2]);
            }
        }
    }

    private final Raft raft;
    private final DepthInk ink;
    private final Mesh[] meshes={new Mesh(0),new Mesh(1),new Mesh(2)};
    FootArt(Raft raft,DepthInk ink){this.raft=raft;this.ink=ink;}

    void draw(LegPose leg,int sign,int detail){
        Mesh mesh=meshes[detail];
        mesh.pose(leg,sign);
        float[] v=mesh.vertices;
        for(int i=0;i<v.length;i+=5){
            double x=v[i],y=v[i+1],z=v[i+3];
            v[i]=(float)raft.x(x,y,z);
            v[i+1]=(float)raft.y(x,y,z);
            v[i+3]=(float)DepthInk.clip(raft.depth(x,y,z));
        }
        ink.mesh(v,mesh.indices);
    }
}
