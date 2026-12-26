package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Painted layers use the very same projected joints and depth as the original crew. */
final class Illustration {
    private final Texture head=Paint.texture("laysan-head.png"), jacket=Paint.texture("laysan-vest.png"),
        arms=Paint.texture("laysan-arms.png");
    private final ShaderProgram cel=new ShaderProgram(Gdx.files.internal("assets/cel.vert"),
                                                     Gdx.files.internal("assets/cel.frag"));
    private final float[] v=new float[8*5];
    private final short[] strips={0,1,3,3,2,0, 2,3,5,5,4,2, 4,5,7,7,6,4};
    private final Raft raft;
    private final Paint p;
    // Atlas rectangles include a few transparent pixels for bilinear sampling.
    private static final int[] VEST_X={54,458,825,1224,1610};
    private static final int[][] SLEEVES={
        {62,5,226,376},{423,26,238,320},{759,60,285,286},{1145,39,254,313},
        {76,397,192,393},{436,425,208,310},{784,425,226,282},{1149,423,245,330},
        {36,805,296,253},{385,804,288,250},{739,815,299,238},{1102,816,308,237}
    };
    Illustration(Raft raft,Paint p){
        this.raft=raft; this.p=p;
        if(!cel.isCompiled())throw new IllegalStateException(cel.getLog());
    }
    void dispose(){head.dispose();jacket.dispose();arms.dispose();cel.dispose();}
    static double smooth(double x){
        x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);
    }
    // Full turn, using the same central views at both seams.
    static double folded(double angle,int half){
        double t=Turn.angle(angle)*2/Turn.COUNT;
        return Math.min(t,2-t)*half;
    }
    private void tile(String key,Texture sheet,int left,int top,int w,int h,double mirror){
        cel.setUniformf(key,(left+.5f*w)/sheet.getWidth(),(top+.5f*h)/sheet.getHeight(),
            (float)(.5*w*mirror/sheet.getWidth()),-.5f*h/sheet.getHeight());
    }
    private void frame(String key,boolean face,int i,boolean loaded,double mirror){
        if(face)tile(key,head,i%3*418,i/3*418,418,418,mirror);
        else tile(key,jacket,VEST_X[i],loaded?396:0,320,380,mirror);
    }
    private void part(String key,int i,double mirror){
        int[] box=SLEEVES[i];
        tile(key,arms,box[0],box[1],box[2],box[3],mirror);
    }
    private void pair(int a,int b,double f,double mirror){
        p.batch.setShader(cel);
        part("part0",a,mirror);part("part1",b,mirror);
        cel.setUniformf("weights",(float)f,0);
    }
    private void quad(Texture sheet,double x,double y,double w,double h,double cs,double sn,
                      double zLow,double zHigh){
        strip(sheet,x,y,w,h,cs,sn,zLow,zHigh,1);
    }
    private void strip(Texture sheet,double x,double y,double w,double h,double cs,double sn,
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
        p.batch.draw(sheet,v,0,rows*10,strips,0,(rows-1)*6);
        p.batch.setShader(null);
    }
    void body(boolean face,RowPose pose,double x,double y,double scale,double yaw,double roll,
              double stretch,double depth,double slope){
        int half=face?8:4;
        double f=folded(yaw,half);
        int i=Math.min(half-1,(int)f);
        double mirror=Math.sin(yaw)<0?-1:1;
        // Front and back are shared across left/right views, not flipped on the seam.
        double a=i==0?1:mirror,b=i+1==half?1:mirror;
        double mix=face?smooth((f-i-.39)/.22):smooth((f-i-.32)/.36);
        p.batch.setShader(cel);
        frame("part0",face,i,false,a);frame("part1",face,i+1,false,b);
        if(!face){
            frame("part2",false,i,true,a);frame("part3",false,i+1,true,b);
        }
        double load=face?0:smooth((pose.power-.25)*1.7);
        cel.setUniformf("weights",(float)mix,(float)load);
        double cs=Math.cos(roll),sn=Math.sin(roll);
        quad(face?head:jacket,x,y,(face?.526:.555)*scale,(face?.520:.610*stretch)*scale,
            cs,sn,depth-slope*.77,depth+slope*.77);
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
        double radius=(upper?.096:.075)*k;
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
        strip(arms,(ax+bx)*.5,(ay+by)*.5,2*radius,length,cs,sn,z1,z0,len/length);
    }
    void arm(RowPose pose,boolean top,double yaw){
        RowPose.Arm a=top?pose.in:pose.out;
        double side=top?-pose.side:pose.side;
        // Round cloth patch under the two sleeve ends closes a sharply bent elbow.
        double bendSize=.158*raft.scale(a.elbow.x,a.elbow.y,a.elbow.z);
        double elbow=raft.depth(a.elbow)-.046;
        pair(2,2,0,side);
        quad(arms,x(a.elbow),y(a.elbow),bendSize,bendSize,1,0,elbow,elbow);
        sleeve(a.root,a.elbow,true,side);
        sleeve(a.elbow,a.hand,false,side);
        // Both grips pivot around the physical shaft centre, independently of camera angle.
        double dx=x(a.hand)-x(a.elbow),dy=y(a.hand)-y(a.elbow);
        double theta=Math.atan2(dy,dx),cs=Math.cos(theta),sn=Math.sin(theta);
        double size=raft.scale(a.hand.x,a.hand.y,a.hand.z);
        double back=smooth(.5+1.6*side*Math.sin(yaw+pose.twist));
        int i=top?10:8;
        pair(i+1,i,back,1);
        double z=raft.depth(a.hand)-.091;
        quad(arms,x(a.hand)-cs*size*.018,y(a.hand)-sn*size*.018,.161*size,.13*size*side,cs,sn,z,z);
    }
}
