package ru.eljah.ushu;

import com.badlogic.gdx.graphics.Texture;
import static java.lang.Math.*;

/** Three articulated painted pieces per leg. Opposite views share the end cels. */
final class LegArt {
    private final Texture atlas=Paint.texture("laysan-legs.png");
    private final Illustration art;
    // Keyed to Crew.TEAM, never the seat. Keep the painted folds, ink, boot
    // laces and buckles. Vary the cut, fabric and stitched panels independently.
    static final int[] FABRIC={
        0x435675,0x86714e,0x754465,0x62704f,0x293a58,0x424568,0x975342,0x20546e,0x87855a
    };
    static final int[] TRIM={
        0x51bcb2,0x554230,0xe4a068,0x323b32,0xf5dbb5,0xb08aa9,0x442e35,0x70d8e0,0x5e5938
    };
    static final double[] FIT={.96,1.08,1.02,1.04,.94,1.0,1.09,.91,1.05};
    // 1 double side stripe, 2 cargo pocket, 3 reinforced knee, 4 ankle tape.
    static final int[] STYLE={1,2,4,3,1,4,3,1,2};
    int part;
    private final Raft raft;
    // Pixel rectangles, from heel view to toe view. Allow a transparent
    // sampling margin around each drawing without touching its neighbour.
    private static final int[][] PARTS={
        {61,15,216,311},{380,14,208,314},{684,14,187,313},{957,18,218,309},{1262,14,225,312},
        {81,345,170,327},{388,345,169,325},{682,347,162,322},{982,345,168,322},{1282,346,182,323},
        {79,692,164,317},{338,712,237,286},{614,724,306,243},{961,694,244,303},{1300,688,158,323}
    };

    LegArt(Raft raft,Illustration art){
        this.raft=raft;this.art=art;
    }
    void dispose(){atlas.dispose();}

    private void tile(String uniform,int row,int col,double mirror){
        int[] b=PARTS[row*5+col];
        if(col==0||col==4)mirror=1;
        art.tile(uniform,atlas,b[0],b[1],b[2],b[3],mirror);
    }
    private void select(int row,double angle){
        double turn=Illustration.folded(angle,4);
        int col=min(3,(int)turn);
        double mirror=sin(angle)<0?-1:1;
        art.p.batch.setShader(art.cel);
        tile("part0",row,col,mirror);
        tile("part1",row,col+1,mirror);
        double band=row==2?.20:.68;
        art.cel.setUniformf("weights",(float)Illustration.smooth(.5+(turn-col-.5)/band),0);
    }

    private void cloth(RowPose.Point a,RowPose.Point b,int row,double yaw,int sign){
        select(row,yaw);
        double ax=raft.x(a.x,a.y,a.z),ay=raft.y(a.x,a.y,a.z);
        double bx=raft.x(b.x,b.y,b.z),by=raft.y(b.x,b.y,b.z);
        double dx=bx-ax,dy=by-ay,len=max(.001,sqrt(dx*dx+dy*dy));
        double scale=raft.scale((a.x+b.x)*.5,(a.y+b.y)*.5,(a.z+b.z)*.5);
        double width=(row==0?.198:.159)*scale*FIT[art.person()],height=len+.83*width;
        double radius=row==0?.066:.052;
        part=(row+1)*sign;
        art.strip(atlas,(ax+bx)*.5,(ay+by)*.5,width,height,-dy/len,dx/len,
                  raft.depth(b)-radius,raft.depth(a)-radius,len/height);
        part=0;
    }
    private void boot(RowPose.Point a,double angle){
        select(2,angle);
        double scale=raft.scale(a.x,a.y,a.z),side=sin(angle),front=cos(angle);
        double z=raft.depth(a);
        // Pivot around the collar. The toe projects farther down the image
        // when it faces the camera, with the heel under the ankle at all angles.
        double width=.142+.097*side*side;
        double height=.186+.035*front*front-.013*front;
        double x=raft.x(a.x,a.y,a.z)+.048*side*scale;
        double y=raft.y(a.x,a.y,a.z)+(.097-.5*height+.016*front)*scale;
        art.strip(atlas,x,y,width*scale,height*scale,1,0,z-.069,z-.027,1);
    }
    void draw(LegPose leg,double yaw,int sign){
        boot(leg.ankle,yaw+leg.toeYaw);
        cloth(leg.knee,leg.ankle,1,yaw+leg.turn,sign);
        cloth(leg.hip,leg.knee,0,yaw+leg.turn,sign);
    }
}
