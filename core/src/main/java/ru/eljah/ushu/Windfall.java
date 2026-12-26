package ru.eljah.ushu;

import com.badlogic.gdx.graphics.Texture;
import ru.eljah.ushu.sim.Flow;

/** World-space trunk endpoints share the exact cross-section used by TreeGap.
 * Root ends extend beyond the waterline. No branch touches the free interval. */
final class Windfall {
    private final Texture wood=Paint.texture("windfall.png");
    private static final int[] AXIS={120,310,489,648};
    private final RiverView view;
    private final Paint p;
    private Race race;
    private Flow river;
    private final float[] vertices=new float[20];
    Windfall(RiverView v){
        view=v;p=v.p;use(v.race);
    }
    void use(Race next){race=next;river=next.river;}
    void dispose(){wood.dispose();}
    private double x(double d,double s,double h){return view.x(river.east(d,s),river.north(d,s),h);}
    private double y(double d,double s,double h){return view.y(river.east(d,s),river.north(d,s),h);}
    private double scale(double d,double s,double h){return view.k(river.east(d,s),river.north(d,s),h);}
    private void vertex(int i,double x,double y,float tint,float u,float v){
        vertices[i]=(float)x;vertices[i+1]=(float)y;vertices[i+2]=tint;vertices[i+3]=u;vertices[i+4]=v;
    }
    private void trunk(double root,double bank,double tip,double s,double z,int row,boolean high){
        trunk(root,bank,tip,s,z,row,high,root);
    }
    private void trunk(double root,double bank,double tip,double s,double z,int row,boolean high,double edge){
        double length=Math.abs(root-tip);
        double fraction=Math.abs(edge-tip)/length;
        if(Math.abs(edge-tip)<.08)return;
        if(length<.15)return;
        double from=s+(root<tip?-1:1)*Math.min(1.1,length*.096)*Math.sin(s*2.3);
        double a=x(root,from,bank),b=y(root,from,bank),c=x(tip,s,z),d=y(tip,s,z);
        double dx=c-a,dy=d-b,len=Math.max(.01,Math.sqrt(dx*dx+dy*dy));
        double k=scale(root,from,bank),q=scale(tip,s,z);
        double radius=Math.min(.57,.26+length*.031);
        double rx=dy/len*radius,ry=-dx/len*radius;
        float colour=Paint.pack(0xffffff,1);
        double bounds=row==0?84:row==1?76:row==2?82:68;
        float top=(float)((AXIS[row]-bounds)/wood.getHeight()),bottom=(float)((AXIS[row]+bounds)/wood.getHeight());
        float start=high?.105f:.004f,end=high?.95f:.995f;
        if(fraction<1){
            start=(float)(end+(start-end)*fraction);
            a=c+(a-c)*fraction; b=d+(b-d)*fraction;
            k=q+(k-q)*fraction;
        }
        // Mirror the texture, keeping the sunlit edge above the wet edge.
        if(dx<0){rx=-rx;ry=-ry;}
        vertex(0,a+rx*k,b+ry*k,colour,start,bottom);
        vertex(5,c+rx*q,d+ry*q,colour,end,bottom);
        vertex(10,c-rx*q,d-ry*q,colour,end,top);
        vertex(15,a-rx*k,b-ry*k,colour,start,top);
        p.batch.draw(wood,vertices,0,20,p.indices,0,6);
    }
    private void water(double root,double tip,double s,boolean high){
        double k=scale(tip,s,0);
        double a=x(root,s,0),b=y(root,s,0),c=x(tip,s,0),d=y(tip,s,0);
        // Fade towards the broken tips and soften the outer shadow.
        for(int i=0;i<4;i++){
            double t=.016*i;
            p.line(a,b,c+(a-c)*t,d+(b-d)*t,k*(.65-.13*i),0x0d2023,high?.055:.145);
        }
        if(high)return;
        for(int i=0;i<8;i++){
            double t=(i*.37+view.now*.41)%1;
            double side=(root-tip)*(.5+.5*Math.sin(i*76+s));
            double h=tip+side*.73;
            double u=x(h,s+.12+.55*t,0),v=y(h,s+.12+.55*t,0);
            p.oval(u,v,k*(.042+.06*t),k*.022,0xffecd0,(1-t)*.78);
        }
    }
    void draw(double low,double top,boolean foreground){
        for(int i=race.gaps.length-1;i>=0;i--){
            TreeGap g=race.gaps[i];
            double s=g.s,delta=s-race.station;
            if(s<low||s>top)continue;
            double l=river.left(s),r=river.right(s);
            int kind=(int)(s*3.17)&3;
            // A gap centre can be visible before its far tip clears the headland.
            if(delta>0&&(!race.visible(i)||race.stage>0&&!g.overhead()&&
                    (!race.lineOfSight(g.left,s)||!race.lineOfSight(g.right,s)))){
                if(!foreground&&race.stage>0&&delta<=TreeGap.REACH){
                    trunk(l-.66,.43,g.left,s,.13,kind,false,race.exposedTip(g,true));
                    trunk(r+.66,.39,g.right,s,.13,(kind+1)&3,false,race.exposedTip(g,false));
                }
                continue;
            }
            if(!foreground){
                water(l,g.left,s,false);
                water(r,g.right,s,false);
                if(g.overhead())water(g.left,g.right,s,true);
            }
            if(foreground==(delta<-.9)){
                trunk(l-.66,.43,g.left,s,.13,kind,false);
                trunk(r+.66,.39,g.right,s,.13,(kind+1)&3,false);
            }
            // A suspended trunk and its forked supports occupy the foreground
            // while the raft passes beneath. The shadow remains on the water.
            if(g.overhead()&&foreground==(delta<3.2)){
                double z=g.height+.19;
                boolean left=g.fromLeft;
                double base=left?l-.8:r+.8,tip=left?g.right+.4:g.left-.4;
                double far=left?r+.35:l-.35;
                trunk(far,.42,tip,s,z,(kind+3)&3,false);
                trunk(base,z+.11,tip,s,z,(kind+2)&3,true);
                if(i==race.next&&delta>2){
                    double m=(g.left+g.right)*.5,a=x(m,s,z),b=y(m,s,z)+27;
                    if(b<p.h-108){
                        p.box(a-72,b-15,144,30,12,Paint.INK,.87);
                        p.mid("Просвет "+Math.round(g.height*100)+" см",a,b,15,Paint.IVORY);
                    }
                }
            }
        }
    }
}
