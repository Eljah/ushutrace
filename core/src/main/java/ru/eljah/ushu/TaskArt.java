package ru.eljah.ushu;

import static java.lang.Math.*;
import static ru.eljah.ushu.BankProfile.smooth;
import static ru.eljah.ushu.CrewLife.*;
import static ru.eljah.ushu.CrewArt.Layer.*;
import static ru.eljah.ushu.Paint.mix;
import ru.eljah.ushu.RowPose.Point;

/** The flap, bundle, lunch and flask follow the same hands in the studio
 * and in a match. Reuse the boat depth buffer, including behind a rider. */
final class TaskArt {
    private static final int INK=0x212939;
    private final Raft raft;
    private final DepthInk ink;
    private final float[] quad=new float[20];
    private static final short[] FACE={0,1,2,0,2,3};
    TaskArt(Raft raft,DepthInk ink){this.raft=raft;this.ink=ink;}

    void draw(RowPose r,RiverKit gear,Outfit base,boolean distant){
        TaskPose a=r.task;
        Point h=r.out.hand;
        if(a.flap>0&&!distant)pocket(a,r.side);
        double show=a.visible;
        // The dry day jacket stays under a raincoat. Take the shell out
        // of its pouch or pack it back in, without inventing a spare set.
        if(a.changing()){
            if(!a.wet&&a.from==DAY&&a.to==RAIN)show*=1-smooth(.526,.594,a.phase);
            else if(!a.wet&&a.from==RAIN&&a.to==DAY)show*=smooth(.435,.54,a.phase);
            else{
                // Clear the new garment from the hands before showing the
                // old one. Never recolour a spread-out garment in one frame.
                show*=1-smooth(.501,.542,a.phase)+smooth(.558,.602,a.phase);
            }
        }
        if(show<=0)return;
        if(distant){
            int dye=a.action==EAT?0xffbd5c:a.action==DRINK?0x45d0f3:cloth(a,gear,base).colour;
            raft.bead(h.x,h.y,h.z+.043,.089*show,.11*show,dye);
        }else if(a.action==DRINK)bottle(r);
        else if(a.action==EAT)snack(r);
        else fabric(r,cloth(a,gear,base),show);
    }
    private static Outfit.Item cloth(TaskPose a,RiverKit gear,Outfit base){
        // Take out the new set and put away the old one. Unfastening
        // a rain shell just exposes the dry jacket already underneath.
        CrewArt.Layer layer=a.dressed()?a.from:a.to;
        if(!a.wet&&((a.from==RAIN&&a.to==DAY)||(a.from==DAY&&a.to==RAIN)))layer=RAIN;
        return layer==CrewArt.Layer.RAIN?gear.rain:layer==CrewArt.Layer.SWIM?gear.swim:base.jacket;
    }
    private void pocket(TaskPose a,double side){
        Point p=a.pocket;
        double x=p.x,y=p.y,z=p.z+.013;
        double u=x+side*.131*cos(2.21*a.flap),w=z+.145*sin(2.21*a.flap);
        raft.bead(x,y,z,.108,.048,INK);
        raft.bar(x,y+.071,z,u,y+.071,w,.045,0x4b5b50);
        raft.bar(u,y+.071,w,u,y-.069,w,.082,0x427067);
        raft.bar(u,y+.061,w+.019,u,y-.063,w+.019,.022,0xf3b85b,.03);
    }

    private void vertex(int i,double x,double y,double z,int color){
        quad[i]=(float)raft.x(x,y,z);
        quad[i+1]=(float)raft.y(x,y,z);
        quad[i+2]=Paint.pack(color,1);
        quad[i+3]=(float)DepthInk.clip(raft.depth(x,y,z));
    }
    // The rolled bundle unfolds into a draped sheet between the wrists.
    // After the collar has cleared the head it gathers at the waist again.
    private void fabric(RowPose r,Outfit.Item item,double show){
        TaskPose a=r.task;
        Point p=r.out.hand,q=r.in.hand;
        double spread=a.spread;
        double open=spread*(1-.84*a.lift)*show;
        double width=(.174+.072*spread)*show;
        double w=width*r.side;
        double drop=(.137+.157*open)*show;
        double rise=.063*show;
        double carry=smooth(.278,.343,min(a.phase,(1-a.phase)*TaskPose.FETCHED/(1-TaskPose.STOW)))*show;
        double x0=p.x+.5*w*(1-carry),x1=p.x-.5*w*(1-carry)+(q.x-p.x)*carry;
        double y1=p.y+(q.y-p.y)*carry,z1=p.z+(q.z-p.z)*carry;
        int cloth=a.action==PACK?0x3b7468:item.colour;
        if(a.wet&&a.dressed())cloth=mix(cloth,0x133655,.51);
        for(int j=0;j<12;j++){
            double u=j/12.,v=(j+1)/12.;
            int shade=mix(cloth,j%3==1?INK:0xfff4d9,j%3==1?.29:.13);
            for(int k=0;k<3;k++){
                double b=k==0?0:k==1?.78:.9,c=k==0?.78:k==1?.9:1;
                int color=k==1?item.trim:k==2?mix(shade,INK,.58):shade;
                for(int n=0;n<4;n++){
                    double t=n==0||n==3?u:v,h=n<2?b:c;
                    double drape=sin(PI*t),fold=.019*cos(PI*8*t)*show;
                    double x=x0+(x1-x0)*t+.05*h*(.5-t)*open*r.side;
                    double y=p.y+(y1-p.y)*t+.053*show+fold*(.4+h)+drape*.071*open;
                    double z=p.z+(z1-p.z)*t+rise-h*drop-.051*open*drape;
                    vertex(5*n,x,y,z,n<2?color:mix(color,INK,.22));
                }
                ink.mesh(quad,FACE);
            }
        }
    }
    private void snack(RowPose r){
        TaskPose a=r.task;
        double t=a.phase;
        Point p=r.out.hand,q=r.in.hand;
        double handoff=smooth(.286,.337,t)*(1-smooth(.718,.785,t));
        double x=p.x+(q.x-p.x)*handoff,y=p.y+(q.y-p.y)*handoff,z=p.z+(q.z-p.z)*handoff;
        double size=a.visible*(1-.41*smooth(.69,.76,t));
        // The other hand holds the sleeve open until the final mouthful.
        double opened=smooth(.31,.37,t)*(1-smooth(.69,.764,t));
        for(int j=0;j<8;j++){
            for(int edge=0;edge<2;edge++){
                for(int k=0;k<4;k++){
                    int corner=j+(k==1||k==2?1:0);
                    double u=corner*PI/4,h=edge==0?(k<2?0:.85):(k<2?.85:1);
                    double w=.072+h*(.032*opened-.012);
                    double top=.13+.016*(corner%2)-.036*opened;
                    double z0=z+size*(h*top-.01);
                    int paper=edge==0?(j%2==0?0xe78129:0xb04420):0xffefbd;
                    vertex(5*k,x+size*w*cos(u),y+size*.78*w*sin(u),z0,paper);
                }
                ink.mesh(quad,FACE);
            }
        }
        double food=a.food;
        if(food<=0)return;
        double w=.104*food;
        x=p.x-.031*r.side*food;y=p.y-.026*food;z=p.z+.057*food;
        raft.bead(x,y,z,w,.041*food,0xc46d2a);
        raft.bead(x,y,z+.025*food,w*1.08,.026*food,0x60983c);
        raft.bead(x,y,z+.038*food,w,.022*food,0x993816);
        raft.bead(x,y,z+.063*food,w,.043*food,0xffc261);
    }
    // Tapered ridged flask. Distances run along its axis from the grip.
    private static final double[] HEIGHT={-.17,-.15,-.105,-.097,.011,.019,.072,.116,.161};
    private static final double[] RADIUS={.057,.073,.073,.071,.071,.073,.069,.033,.03};
    private static final int[] COLOR={0x155074,0x1590c2,0xe0fcff,0x73dbdc,0xf3fbd4,0x1284b2,0x44c3eb,0x17689a};
    private void bottle(RowPose r){
        TaskPose a=r.task;
        Point p=r.out.hand,q=r.in.hand;
        double d=a.visible,cs=cos(a.tilt),sn=sin(a.tilt);
        for(int j=0;j<10;j++){
            double angle=j*PI*.2;
            int dye=j==2?0xffffff:INK;
            for(int h=0;h<COLOR.length;h++){
                int c=mix(COLOR[h],dye,j==2?.42:.44*(.5+.5*sin(angle)));
                for(int k=0;k<4;k++){
                    int band=h+(k>1?1:0);
                    double theta=angle+(k==1||k==2?PI*.2:0);
                    double side=RADIUS[band]*cos(theta)*d,f=RADIUS[band]*sin(theta)*d,up=HEIGHT[band]*d;
                    vertex(k*5,p.x+side,p.y+cs*f-sn*up,p.z+sn*f+cs*up,c);
                }
                ink.mesh(quad,FACE);
            }
        }
        raft.bead(p.x,p.y+.17*sn*d,p.z-.17*cs*d,.054*d,.037*d,0x165074);
        double x=p.x,y=p.y-.161*sn*d,z=p.z+.161*cs*d;
        raft.bead(x,y,z,.033*d,.025*d,0xaffafa);
        double off=a.cap;
        raft.bead(x+(q.x-x)*off,y+(q.y-y)*off,z+(q.z+.064-z)*off,.044*d,.041*d,0xffab2a);
    }
}
