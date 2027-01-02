package ru.eljah.ushu;

import com.badlogic.gdx.graphics.Texture;
import static java.lang.Math.*;

/** Articulated trousers and separately fitted boots. Angles run heel to toe
 * along five views of the same piece. Both sides reuse the two end views. */
final class LegArt {
    private final Texture atlas=Paint.texture("laysan-legs.png"),
        feet=Paint.texture("footwear.png"),shafts=Paint.texture("gaiters.png");
    private final Illustration art;
    private final Raft raft;
    int part;
    // Crops include a transparent bilinear margin. The shafts and feet are
    // registered separately because ankle and toe need different yaw angles.
    static final int[][] PARTS={
        {61,15,216,311},{380,14,208,314},{684,14,187,313},{957,18,218,309},{1262,14,225,312},
        {81,345,170,327},{388,345,169,325},{682,347,162,322},{982,345,168,322},{1282,346,182,323}
    };
    static final int[][] FEET={
        {61,20,175,308},{317,37,256,283},{599,55,340,232},{953,30,259,285},{1297,21,172,307},
        {64,356,166,305},{316,367,257,291},{596,391,338,239},{952,361,260,295},{1296,356,177,306},
        {63,694,172,311},{309,707,261,298},{591,728,336,252},{950,699,263,303},{1295,696,176,312}
    };
    static final int[][] SHAFTS={
        {76,9,165,319},{364,8,175,320},{658,13,200,315},{994,8,165,320},{1293,9,169,319},
        {78,349,160,311},{372,348,169,312},{665,349,182,311},{998,346,159,314},{1299,348,158,314},
        {46,681,214,326},{333,682,233,325},{639,683,241,324},{957,681,222,326},{1268,681,222,328}
    };

    LegArt(Raft raft,Illustration art){this.raft=raft;this.art=art;}
    void dispose(){atlas.dispose();feet.dispose();shafts.dispose();}

    private void tile(String uniform,Texture sheet,int row,int col,double mirror){
        int[][] rects=sheet==feet?FEET:sheet==shafts?SHAFTS:PARTS;
        int[] b=rects[row*5+col];
        if(col==0||col==4)mirror=1;
        art.tile(uniform,sheet,b[0],b[1],b[2],b[3],mirror);
    }
    private void select(Texture sheet,int row,double angle){
        double turn=Illustration.folded(angle,4);
        int col=min(3,(int)turn);
        double mirror=sin(angle)<0?-1:1;
        art.p.layer(art.cel);
        tile("part0",sheet,row,col,mirror);
        tile("part1",sheet,row,col+1,mirror);
        double band=sheet==feet?.20:.68;
        art.cel.setUniformf("weights",(float)Illustration.smooth(.5+(turn-col-.5)/band),0);
    }

    // Each layer spans a fixed fraction of a bone, including when the leg
    // reaches out to push off a trunk. Depth interpolates only between joints.
    private void layer(RowPose.Point a,RowPose.Point b,Texture sheet,int row,double yaw,
                       int sign,double from,double to,double size,double radius){
        select(sheet,row,yaw);
        double x=raft.x(a.x,a.y,a.z),y=raft.y(a.x,a.y,a.z),z=raft.depth(a)-radius;
        double dx=raft.x(b.x,b.y,b.z)-x,dy=raft.y(b.x,b.y,b.z)-y,dz=raft.depth(b)-raft.depth(a);
        double len=sqrt(dx*dx+dy*dy),mid=.5*(from+to);
        double scale=raft.scale((a.x+b.x)*.5,(a.y+b.y)*.5,(a.z+b.z)*.5);
        double width=size*scale,height=len*(to-from)+.83*width;
        part=sheet==atlas?(row+1)*sign:0;
        // The hem extends past its nominal endpoint. In a head-on view the
        // kneecap can be nearer than that endpoint, showing through the cloth.
        double end=art.kit.boots==Outfit.BAREFOOT?min(to*dz,dz):to*dz;
        art.strip(sheet,x+mid*dx,y+mid*dy,width,height,len<.001?1:-dy/len,len<.001?0:dx/len,
            z+end,z+from*dz,len*(to-from)/height);
        part=0;
    }
    private void boot(RowPose.Point a,double angle,Outfit.Item boot){
        select(feet,boot.style,angle);
        double scale=raft.scale(a.x,a.y,a.z),side=sin(angle),front=cos(angle);
        double z=raft.depth(a);
        // The ankle stays in the opening as the toe swings across the camera.
        double width=(.135+.117*side*side)*boot.fit;
        double height=(.165+.048*front*front-.012*front)*boot.fit;
        double x=raft.x(a.x,a.y,a.z)+.058*side*scale;
        double y=raft.y(a.x,a.y,a.z)+(.058-.5*height+.022*front)*scale;
        art.strip(feet,x,y,width*scale,height*scale,1,0,z-.078,z-.023,1);
    }
    void swim(LegPose leg,double yaw,int sign,RiverKit gear){
        raft.feet.draw(leg,sign,2);
        raft.limbs.leg(leg);
        if(gear.kind==Crew.Swimwear.BOARD_SHORTS)
            layer(leg.hip,leg.knee,atlas,0,yaw+leg.turn,sign,0,gear.hem,.192,.086);
    }
    void draw(LegPose leg,double yaw,int sign){
        Outfit.Item boots=art.kit.boots;
        double angle=yaw+leg.turn,fit=art.kit.pants.fit;
        boolean high=boots.style==Outfit.WADERS,low=boots.style==Outfit.SNEAKERS;
        boot(leg.ankle,yaw+leg.toeYaw,boots);
        layer(leg.hip,leg.knee,atlas,0,angle,sign,0,high?.44:1,.198*fit,.066);
        if(!high)layer(leg.knee,leg.ankle,atlas,1,angle,sign,0,low?1:.28,.159*fit,.052);
        if(high)layer(leg.hip,leg.knee,shafts,2,angle,sign,.36,1,.221,.078);
        if(!low)layer(leg.knee,leg.ankle,shafts,high?1:0,angle,sign,high?0:.22,1,.185,high?.086:.063);
    }
}
