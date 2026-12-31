package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Painted layers use the very same projected joints and depth as the original crew. */
final class Illustration {
    private final Texture[] heads=new Texture[Crew.TEAM.length];
    private int id;
    Outfit kit;
    private int sleevePart;
    private boolean resting;
    private final Texture seams=Paint.texture("laysan-seams.png"),
        arms=Paint.texture("laysan-arms.png");
    final VestArt jacket=new VestArt();
    final LegArt legs;
    final ShaderProgram cel=new ShaderProgram(Gdx.files.internal("assets/cel.vert"),
                                                     Gdx.files.internal("assets/cel.frag"));
    private final float[] v=new float[8*5];
    private final short[] strips={0,1,3,3,2,0, 2,3,5,5,4,2, 4,5,7,7,6,4};
    private final Raft raft;
    final Paint p;
    // Atlas rectangles include a few transparent pixels for bilinear sampling.
    // Facing, sleeve gusset and underarm fold, each in three shapes.
    static final int[][] SEAMS={
        {63,58,321,298},{471,58,314,298},{873,55,318,302},
        {73,423,285,308},{478,417,293,338},{902,400,281,374},
        {52,866,339,219},{461,849,335,276},{876,821,323,332}
    };
    private static final int[][] SLEEVES={
        {62,5,226,376},{423,26,238,320},{759,60,285,286},{1145,39,254,313},
        {76,397,192,393},{436,425,208,310},{784,425,226,282},{1149,423,245,330},
        {36,805,296,253},{385,804,288,250},{739,815,299,238},{1102,816,308,237}
    };
    Illustration(Raft raft,Paint p){
        this.raft=raft; this.p=p; legs=new LegArt(raft,this);
        if(!cel.isCompiled())throw new IllegalStateException(cel.getLog());
    }
    void dispose(){
        for(Texture head:heads)if(head!=null)head.dispose();
        jacket.dispose();legs.dispose();arms.dispose();seams.dispose();cel.dispose();
    }
    int person(){return id;}
    void select(int person,boolean resting,Outfit kit){
        id=person;
        this.kit=kit;
        this.resting=resting;
        if(heads[id]==null)heads[id]=Paint.texture(HeadSheets.FILES[id]);
    }
    static void colour(ShaderProgram program,String name,int rgb){
        program.setUniformf(name,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f);
    }
    private void material(Texture sheet){
        // Signed part selects the outside of each limb. All untinted pieces
        // explicitly reset this uniform, including the footwear and grips.
        boolean sleeve=sheet==arms||sheet==seams;
        boolean cold=sheet==heads[id]&&resting;
        Outfit.Item item=sleeve?kit.jacket:legs.part!=0?kit.pants:null;
        cel.setUniformf("cut",item==null?0:item.style,sleeve?sleevePart:legs.part);
        if(item!=null)colour(cel,"trim",item.trim);
        colour(cel,"fabric",item==null?(cold?0x7395c3:0):item.colour);
        cel.setUniformf("chill",cold?1f:0f);
    }
    static double smooth(double x){
        x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);
    }
    // Full turn, using the same central views at both seams.
    static double folded(double angle,int half){
        double t=Turn.angle(angle)*2/Turn.COUNT;
        return Math.min(t,2-t)*half;
    }
    void tile(String key,Texture sheet,int left,int top,int w,int h,double mirror){
        cel.setUniformf(key,(left+.5f*w)/sheet.getWidth(),(top+.5f*h)/sheet.getHeight(),
            (float)(.5*w*mirror/sheet.getWidth()),-.5f*h/sheet.getHeight());
    }
    private void face(String key,int i,double mirror){
        int[] b=HeadSheets.RECTS[id][i];
        tile(key,heads[id],b[0],b[1],b[2],b[3],mirror);
    }
    private void part(String key,int i,double mirror){
        int[] box=SLEEVES[i];
        tile(key,arms,box[0],box[1],box[2],box[3],mirror);
    }
    private void pair(int a,int b,double f,double mirror){
        p.layer(cel);
        part("part0",a,mirror);part("part1",b,mirror);
        cel.setUniformf("weights",(float)f,0);
    }
    private void quad(Texture sheet,double x,double y,double w,double h,double cs,double sn,
                      double zLow,double zHigh){
        strip(sheet,x,y,w,h,cs,sn,zLow,zHigh,1);
    }
    void strip(Texture sheet,double x,double y,double w,double h,double cs,double sn,
                       double zLow,double zHigh,double joint){
        // Only the portion between the joints interpolates the depth.
        int rows=joint>=1?2:4;
        for(int row=0;row<rows;row++){
            double b=row==0?-1:row==rows-1?1:row==1?-joint:joint;
            for(int col=0;col<2;col++){
                int a=2*col-1,j=(row*2+col)*5;
                v[j]=(float)(x+.5*(a*w*cs-b*h*sn));
                v[j+1]=(float)(y+.5*(a*w*sn+b*h*cs));
                v[j+2]=DepthInk.packed(row>=rows/2?zHigh:zLow);
                v[j+3]=a;v[j+4]=(float)b;
            }
        }
        material(sheet);
        p.batch.draw(sheet,v,0,rows*10,strips,0,(rows-1)*6);
    }
    void head(double x,double y,double scale,double yaw,double roll,double depth){
        double f=folded(yaw,8);
        // Hold the linework of one cel. Blending independent drawings
        // produces two sets of glasses, eyes and mouths in the in-betweens.
        int i=(int)Math.floor(f+.5);
        double mirror=i==0||i==8||Math.sin(yaw)>=0?1:-1;
        p.layer(cel);
        face("part0",i,mirror);face("part1",i,mirror);
        cel.setUniformf("weights",0f,0f);
        quad(heads[id],x,y,.526*scale,.520*scale,Math.cos(roll),Math.sin(roll),depth,depth);
    }
    void badge(double x,double y,double scale,double yaw,double roll,double stretch,double depth,double slope){
        // Left chest on the front half of the turn. Foreshorten around the seam
        // and let the near sleeve and paddle cover the patch.
        double facing=-Math.cos(yaw);
        if(facing<.09||scale<38)return;
        int[] b=Paint.GEAR[id];
        double h=(id==2||id==1?.128:.104)*scale;
        double w=h*b[2]/b[3]*smooth((facing-.09)/.67);
        double dx=(.15*Math.sin(yaw)+.072*facing)*scale,dy=-.042*stretch*scale;
        double cs=Math.cos(roll),sn=Math.sin(roll);
        p.layer(cel);
        tile("part0",p.gear,b[0],b[1],b[2],b[3],1);
        tile("part1",p.gear,b[0],b[1],b[2],b[3],1);
        cel.setUniformf("weights",0f,0f);
        double z=depth-.021-slope*.106,dz=slope*.77*h/(.61*stretch*scale);
        quad(p.gear,x+cs*dx-sn*dy,y+sn*dx+cs*dy,w,h,cs,sn,z-dz,z+dz);
    }
    private double x(RowPose.Point pt){return raft.x(pt.x,pt.y,pt.z);}
    private double y(RowPose.Point pt){return raft.y(pt.x,pt.y,pt.z);}
    // Keep sleeve volume across end-on views. Only the distance between the
    // attachment marks follows foreshortening. The rounded ends overlap.
    private void sleeve(RowPose.Point a,RowPose.Point b,boolean upper,double side){
        double ax=x(a),ay=y(a),bx=x(b),by=y(b);
        double dx=bx-ax,dy=by-ay,len=Math.sqrt(dx*dx+dy*dy);
        double k=raft.scale((a.x+b.x)*.5,(a.y+b.y)*.5,(a.z+b.z)*.5);
        double q=len/((upper?RowPose.UPPER_ARM:RowPose.FOREARM)*k);
        double za=raft.depth(a),zb=raft.depth(b);
        int cell=upper?0:4;
        if(q>=.68)pair(cell+1,cell,smooth((q-.68)/.26),side);
        else pair(cell+(za<=zb?2:3),cell+1,smooth((q-.32)/.36),side);
        double radius=(upper?.096:.075)*k*kit.jacket.fit;
        double d=Math.max(.001,len);
        double sn=len<.001?0:dx/d,cs=len<.001?1:-dy/d;
        // Quads extend past the projected end points, but the depth gradient
        // stops at the end of the segment instead of overshooting the joints.
        double length=len+radius*(upper?1.52:1.28);
        double z0=za-.052,z1=zb-.052;
        if(q<.22){
            double t=smooth(q/.22),near=Math.min(z0,z1);
            z0=near+(z0-near)*t;z1=near+(z1-near)*t;
        }
        sleevePart=(upper?3:4)*(int)side;
        strip(arms,(ax+bx)*.5,(ay+by)*.5,2*radius,length,cs,sn,z1,z0,len/length);
    }
    private void cloth(int first,double position,double side){
        double t=Math.max(0,Math.min(2,position));
        int i=Math.min(1,(int)t);
        int[] a=SEAMS[first+i],b=SEAMS[first+i+1];
        p.layer(cel);
        tile("part0",seams,a[0],a[1],a[2],a[3],side);
        tile("part1",seams,b[0],b[1],b[2],b[3],side);
        cel.setUniformf("weights",(float)smooth(t-i),0);
    }
    private void join(int first,double side,double k,double ax,double ay,double za,
                      double bx,double by,double zb){
        double dx=bx-ax,dy=by-ay,d=Math.sqrt(dx*dx+dy*dy);
        double radius=k*(first==6?.076:.088)*kit.jacket.fit;
        double length=d+1.62*radius;
        // Retreat behind the cap in an end-on view. Do not extrude the
        // depth gradient beyond the two anchors into the other arm.
        if(d<.02*k)return;
        cloth(first,d/(.112*k),side);
        strip(seams,(ax+bx)*.5,(ay+by)*.5,2*radius,length,-dy/d,dx/d,zb,za,d/length);
    }
    private void shoulder(RowPose pose,RowPose.Arm arm,double side,double yaw){
        RowPose.Point n=pose.neck,h=pose.hip,s=arm.root,e=arm.elbow;
        double k=raft.scale(s.x,s.y,s.z);
        double sx=x(s),sy=y(s),sz=raft.depth(s);
        double ex=x(e),ey=y(e),ez=raft.depth(e);
        double nx=x(n),ny=y(n),nz=raft.depth(n);
        // Both cloth roots are inside the jacket. The lower fold runs
        // diagonally into the moving sleeve when the elbow is raised.
        join(6,side,k,.46*nx+.31*x(h)+.23*sx,.46*ny+.31*y(h)+.23*sy,
            .46*nz+.31*raft.depth(h)+.23*sz-.031,
            .77*sx+.23*ex,.77*sy+.23*ey,.77*sz+.23*ez-.037);
        join(3,side,k,.63*nx+.18*x(h)+.19*sx,.63*ny+.18*y(h)+.19*sy,
            .63*nz+.18*raft.depth(h)+.19*sz-.046,sx,sy,sz-.042);
        cloth(0,1+Math.cos(yaw+pose.twist),side);
        quad(seams,sx,sy,.195*k*kit.jacket.fit,.183*k,1,0,sz-.049,sz-.049);
    }
    void arm(RowPose pose,boolean top,double yaw){
        RowPose.Arm a=top?pose.in:pose.out;
        double side=top?-pose.side:pose.side;
        sleevePart=5*(int)side;
        shoulder(pose,a,side,yaw);
        // Round cloth patch under the two sleeve ends closes a sharply bent elbow.
        double bendSize=.158*kit.jacket.fit*raft.scale(a.elbow.x,a.elbow.y,a.elbow.z);
        double elbow=raft.depth(a.elbow)-.046;
        pair(2,2,0,side);
        quad(arms,x(a.elbow),y(a.elbow),bendSize,bendSize,1,0,elbow,elbow);
        sleeve(a.root,a.elbow,true,side);
        sleeve(a.elbow,a.hand,false,side);
        grip(pose,top,yaw);
    }
    void grip(RowPose pose,boolean top,double yaw){
        RowPose.Arm a=top?pose.in:pose.out;
        double side=top?-pose.side:pose.side;
        // Both grips pivot around the physical shaft centre, independently of camera angle.
        double dx=x(a.hand)-x(a.elbow),dy=y(a.hand)-y(a.elbow);
        double theta=Math.atan2(dy,dx),cs=Math.cos(theta),sn=Math.sin(theta);
        double size=raft.scale(a.hand.x,a.hand.y,a.hand.z);
        double back=smooth(.5+1.6*side*Math.sin(yaw+pose.twist));
        int i=top?10:8;
        sleevePart=6*(int)side;
        pair(i+1,i,back,1);
        double z=raft.depth(a.hand)-.091;
        quad(arms,x(a.hand)-cs*size*.018,y(a.hand)-sn*size*.018,.161*size,.13*size*side,cs,sn,z,z);
    }
}
