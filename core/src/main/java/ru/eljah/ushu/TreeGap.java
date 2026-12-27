package ru.eljah.ushu;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** A cross section between the tips of two low logs, sometimes with a high log above. */
final class TreeGap {
    static final double REACH=42;
    final double s,left,right,height;
    final boolean wood,fromLeft;
    private final double x,y,ux,uy;
    // The scenario height is the underside at the centre. The
    // trunk rests in a fork on the high side and slopes down to the other bank.
    static final double OVERHEAD_RADIUS=.17;
    final double portEnd,starboardEnd;
    private final double rise,normalRadius;
    final FallenTree port,starboard;
    double first,last;
    private Flood.Piece[] deposits;

    void add(Flood.Piece p){
        int n=deposits==null?0:deposits.length;
        Flood.Piece[] updated=new Flood.Piece[n+1];
        if(n>0)System.arraycopy(deposits,0,updated,0,n);
        updated[n]=p;
        deposits=updated;
        first=min(first,p.first);last=max(last,p.last);
    }

    TreeGap(Flow f,double s,double left,double right,double height,boolean wood,boolean fromLeft){
        this(f,s,left,right,height,wood,fromLeft,null,null);
    }
    TreeGap(Flow f,double s,double left,double right,double height,boolean wood,boolean fromLeft,
            FallenTree port,FallenTree starboard){
        this.s=s;this.left=left;this.right=right;this.height=height;
        this.wood=wood;this.fromLeft=fromLeft;
        x=f.east((left+right)*.5,s);y=f.north((left+right)*.5,s);
        double dx=f.east(right,s)-x,dy=f.north(right,s)-y;
        double half=sqrt(dx*dx+dy*dy);
        ux=dx/half;uy=dy/half;
        double mid=(left+right)*.5;
        portEnd=f.left(s)-.56-mid;
        starboardEnd=f.right(s)+.56-mid;
        double lowRun=fromLeft?starboardEnd:-portEnd;
        double slope=.092+.034*noise((int)round(f.origin()+s)*157);
        rise=overhead()?(fromLeft?-1:1)*min(slope,(height-.16)/lowRun):0;
        normalRadius=OVERHEAD_RADIUS*sqrt(1+rise*rise);
        this.port=port!=null?port:new FallenTree(f,s,left,true,overhead());
        this.starboard=starboard!=null?starboard:new FallenTree(f,s,right,false,overhead());
        first=min(s,min(this.port.rootStation,this.starboard.rootStation));
        last=max(s,max(this.port.rootStation,this.starboard.rootStation));
    }
    boolean overhead(){return height>0;}
    // Signed distances from the middle of the opening along this cross-section.
    double clearance(double cross){return height+cross*rise;}
    double axisZ(double cross){return clearance(cross)+normalRadius;}
    double axisX(double cross){return x+ux*cross;}
    double axisY(double cross){return y+uy*cross;}

    boolean touches(Boat b){return resolve(b,0);}

    // Same endpoints, taper and immersion as in the renderer. With dt=0 this
    // is a read-only overlap test used by the route and clearance checks.
    boolean resolve(Boat b,double dt){
        boolean hit=false;
        for(int side=-1;side<=1;side+=2){
            hit|=port.contact(b,side,dt);
            hit|=starboard.contact(b,side,dt);
            if(deposits!=null)for(Flood.Piece p:deposits)
                if(b.station>=p.first-5&&b.station<=p.last+5)hit|=p.tree.contact(b,side,dt);
        }
        if(overhead())for(int i=0;i<6;i++){
            double a=Boat.seatX(i),d=Boat.seatY(i);
            double px=b.worldX(a,d,1.57),py=b.worldY(a,d,1.57),pz=b.worldZ(a,d,1.57);
            double dx=px-x,dy=py-y,cross=dx*ux+dy*uy,along=dy*ux-dx*uy;
            if(cross<portEnd||cross>starboardEnd||pz<clearance(cross))continue;
            // Width of the round timber at the top of this paddler's head.
            double level=max(0,(axisZ(cross)-pz)/normalRadius);
            double reach=.18+OVERHEAD_RADIUS*sqrt(max(0,1-level*level));
            if(abs(along)>=reach)continue;
            hit=true;
            double sign=along<0?-1:1;
            if(dt>0)b.block(px,py,pz,-uy*sign,ux*sign,reach-abs(along),dt);
        }
        return hit;
    }

    static boolean clearRay(Flow f,double bx,double by,double start,double offset,double end){
        // The pilot and the mini-map only scout the next 42 m.
        return abs(start-end)<=REACH&&unobstructed(f,bx,by,start,offset,end);
    }

    // The camera can see farther along a straight reach. Sample the same
    // banks at metre intervals so it still cannot see through a headland.
    static boolean unobstructed(Flow f,double bx,double by,double start,double offset,double end){
        double dx=f.east(offset,end)-bx,dy=f.north(offset,end)-by;
        int steps=(int)ceil(max(abs(start-end),sqrt(dx*dx+dy*dy)));
        for(int i=1;i<steps;i++){
            double t=(double)i/steps,px=bx+t*dx,py=by+t*dy;
            double s=f.station(px,py,start+(end-start)*t),x=f.offset(px,py,s);
            if(x<f.left(s)||x>f.right(s))return false;
        }
        return true;
    }

    private static double noise(int seed){
        // Keep the integer product inside the exact range on JS backends.
        int x=seed^(seed>>>11);
        x=x*48271+12345;x^=x>>>9;
        return (x&65535)/65536.;
    }

    // Survey wood takes precedence, then deterministic scenario gaps fill spare reaches.
    static TreeGap[] layout(Flow f,String inventory){
        TreeGap[] list=new TreeGap[36];
        int count=0,seed=(int)f.origin();
        if(inventory!=null){
            JsonValue json=new JsonReader().parse(inventory);
            int step=json.getInt("step"),across=json.getInt("across");
            for(JsonValue item=json.get("wood").child;item!=null;item=item.next){
                double local=item.getInt("i")*step-f.origin();
                if(local<8||local>592)continue;
                for(int j=0;j<=12;j++){
                    double s=local+(j%2==0?-j/2:(j+1)/2);
                    if(!room(list,count,s))continue;
                    TreeGap g=make(f,s,seed+(int)s,true,item.getInt("j")*2<across,false);
                    if(g!=null){list[count++]=g;break;}
                }
            }
        }
        for(int i=0;i<18;i++){
            int k=seed+983*(i+1),mid=17+i*33;
            TreeGap best=null;
            double score=-1;
            for(int j=-8;j<=8;j+=2){
                int s=mid+j;
                if(!room(list,count,s))continue;
                boolean hanging=i%3==(seed+i/3)%3;
                TreeGap candidate=make(f,s,k,false,noise(k+741)<.5,hanging);
                if(candidate==null)continue;
                double bend=abs(sin(f.direction(s)-f.direction(s-17)));
                double value=bend+.45*noise(k+197*j);
                if(value>score){best=candidate;score=value;}
            }
            if(best!=null)list[count++]=best;
        }
        TreeGap[] sorted=new TreeGap[count];
        for(int i=0;i<count;i++){
            int j=i;
            while(j>0&&sorted[j-1].s>list[i].s){sorted[j]=sorted[j-1];j--;}
            sorted[j]=list[i];
        }
        return sorted;
    }

    private static boolean room(TreeGap[] list,int count,double s){
        if(s<12||s>588||abs(s-200)<8||abs(s-400)<8)return false;
        for(int i=0;i<count;i++)if(abs(list[i].s-s)<19)return false;
        return true;
    }
    private static TreeGap make(Flow f,double s,int k,boolean wood,boolean fromLeft,boolean hanging){
        double w=f.width(s);
        if(w<5.7)return null;
        // On a bend leave more room for the stern to swing. The synthetic
        // channel uses horizontal sections, so account for oblique crossings.
        double bend=abs(sin(f.direction(s)-f.direction(s-15)));
        double slope=(f.center(s+1)-f.center(s-1))*.5;
        double half=min(w*.37,(2.90+.98*noise(k+12)+.9*bend)*sqrt(1+slope*slope)+.55*abs(slope));
        double offset=(fromLeft?1:-1)*(1-.50*bend)*
            min(min(w*.15,w*.5-half-.72),1.7+2.15*noise(k+319));
        // Both floats need a wet corridor from bow entry until stern exit.
        for(int d=-4;d<=4;d++){
            double t=s+d,c=f.center(t)+offset;
            if(c-1.45<f.left(t)||c+1.45>f.right(t)||
                f.waterDepth(c-.89,t)<.18||f.waterDepth(c+.89,t)<.18)return null;
        }
        double c=f.center(s)+offset;
        double h=hanging?1.72+.60*noise(k+38):0;
        return new TreeGap(f,s,c-half,c+half,h,wood,fromLeft);
    }
}
