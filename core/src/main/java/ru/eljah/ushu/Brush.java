package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.Snapshot;
import static java.lang.Math.*;

/** Hanging, flexible foliage. It intersects a moving head, never the hull.
 * All distances are measured in the fixed frame of the surveyed cross-section. */
final class Brush {
    // Absolute metres. Negative from the left, positive from the right. Two
    // crowns meet on the narrower cross-sections marked in full().
    static final int[] AT={
        84555,-98795,99155,100340,-101525,102680,103850,-105010,106215,-107385,
        108595,-109790,110114,110945,-112185,113395,114565,-115790,116990,-118145,
        119300,-120485,121640,122805,-124010,125165,-126320,127550,128705,-129900,
        131105,-132260,133440,-134655,135810,-136965,138120,-139295
    };
    static final int TICKS=18;
    static final double CLEARANCE=1.30,HALF=.32;
    private static final int NONE=Integer.MAX_VALUE;
    private static boolean full(int m){
        switch(m){
            case 84555:case 101525:case 105010:case 107385:case 110945:
            case 114565:case 116990:case 119300:case 121640:case 131105:case 135810:return true;
            default:return false;
        }
    }
    static int next(double metre){
        int lo=0,hi=AT.length;
        while(lo<hi){
            int n=(lo+hi)>>>1;
            if(abs(AT[n])<metre)lo=n+1;else hi=n;
        }
        return lo;
    }

    // Shared by the head-contact test and the willow painter.
    static final class Zone {
        double s,left,right,e,n,sn,cs;
        int side;
        void set(Flow f,int index){
            int m=abs(AT[index]);
            side=full(m)?0:AT[index]<0?-1:1;
            s=m-f.origin();
            left=f.left(s);right=f.right(s);
            double reach=min(10.5,(right-left)*.52);
            if(side<0)right=left+reach;
            if(side>0)left=right-reach;
            e=f.east(0,s);n=f.north(0,s);
            double dir=f.direction(s);
            sn=sin(dir);cs=cos(dir);
        }
        double along(double x,double y){return (x-e)*sn+(y-n)*cs;}
        double cross(double x,double y){return (x-e)*cs-(y-n)*sn;}
        boolean visible(Race r){
            return r.lineOfSight((left+right)*.5,s)||r.lineOfSight(left+.2,s)||r.lineOfSight(right-.2,s);
        }
    }

    int site=-1,tried,passed,hit;
    final int[] due=new int[6],bend=new int[6];
    private final int[] previous=new int[6];
    private final Zone zone=new Zone();
    private final double[] x=new double[6],y=new double[6],z=new double[6];
    private double distance=Double.POSITIVE_INFINITY;
    private boolean ordered,near;
    private final BranchContact[] contacts=new BranchContact[6];
    private final double[] seatAlong=new double[6];
    Brush(){
        for(int i=0;i<6;i++)contacts[i]=new BranchContact();
        reset();
    }
    boolean blocked(int i){return holding(i)||contacts[i].blocked();}
    boolean snagged(int i){return contacts[i].snagged();}
    boolean dragged(int i){return contacts[i].dragged();}
    int remaining(int i){return contacts[i].remaining();}
    double pull(int i){return contacts[i].pull();}
    double deflection(int i){return contacts[i].deflection();}
    double touchX(int i){return contacts[i].touchX();}
    double extension(int i){return contacts[i].extension();}
    double rebound(int i){return contacts[i].rebound();}
    void reset(){
        clearZone();
        for(BranchContact c:contacts)c.reset();
    }
    private void clearZone(){
        for(BranchContact c:contacts)c.release();
        site=-1;tried=passed=hit=0;
        distance=Double.POSITIVE_INFINITY;
        near=ordered=false;
        for(int i=0;i<6;i++){due[i]=NONE;bend[i]=0;}
    }
    void snapshot(Snapshot s,Race r){snapshot(s,r,true);}
    void snapshot(Snapshot s,Race r,boolean loads){
        site=s.i(site);tried=s.i(tried);passed=s.i(passed);hit=s.i(hit);
        s.ints(due);s.ints(bend);
        for(BranchContact c:contacts){
            if(loads)c.snapshot(s);
            else if(s.reading)c.reset();
        }
        if(s.reading){
            if(site< -1||site>=AT.length||((tried|passed|hit)&~63)!=0)throw Snapshot.invalid();
            for(int i=0;i<6;i++)if(bend[i]<0||bend[i]>TICKS)throw Snapshot.invalid();
            restore(r);
        }
    }
    void restore(Race r){
        near=ordered=false;
        distance=Double.POSITIVE_INFINITY;
        if(site>=0){
            zone.set(r.river,site);
            double d=zone.s-r.station;
            if(d>=-2.45&&zone.visible(r))distance=max(0,d);
        }
    }
    double distance(){return distance;}
    int side(){return zone.side;}
    void command(){ordered=true;}
    boolean holding(int i){return bend[i]>0;}
    double down(int i){return ease(bend[i]);}
    private static double ease(double ticks){
        double p=ticks/TICKS;
        return p*p*(3-2*p);
    }
    // Top of the head in the frame of the boat. RowPose uses the same
    // arc about the hip; hair, hats and the breathing idle are decorative.
    static double forward(double t){return .075+.51*t;}
    static double height(double t){return 1.57-.52*t;}

    void before(Race r,MatchOrders q,int now,boolean automatic){
        for(BranchContact c:contacts)c.tick();
        boolean order=ordered;
        ordered=false;
        double m=r.river.origin()+r.station;
        int at=next(m-5);
        if(at==AT.length||abs(AT[at])-m>TreeGap.REACH){
            if(site>=0)clearZone();
            return;
        }
        if(site!=at){
            clearZone();site=at;
            zone.set(r.river,site);
        }
        Boat b=r.boat;
        double d=zone.s-r.station;
        // Visibility affects the warning and all decisions, not contact.
        boolean seen=zone.visible(r);
        distance=seen&&d>=-2.45?max(0,d):Double.POSITIVE_INFINITY;
        near=abs(d)<5;
        double speed=max(0,b.vx*zone.sn+b.vy*zone.cs);
        double eta=min(1.5,max(0,d)/max(.1,speed));
        double projected=zone.cross(b.x+eta*b.vx,b.y+eta*b.vy);
        boolean threat=projected>=zone.left-1.85&&projected<=zone.right+1.85;
        boolean imminent=seen&&threat&&d<2.65+1.15*speed;
        for(int i=0;i<6;i++){
            previous[i]=bend[i];
            int bit=1<<i;
            CrewLife life=q.life(i);
            double a=Boat.seatX(i),f=Boat.seatY(i);
            // Wait until the upright head is clear too. Otherwise raising the
            // head on the far edge can swing it back into the leaves.
            if(near&&zone.along(b.worldX(a,f,1.57),b.worldY(a,f,1.57))>.89)passed|=bit;
            boolean clear=((passed|hit)&bit)!=0||life.action()==CrewLife.OVERBOARD;
            if(clear||(!threat&&d<5&&zone.side!=0)){
                due[i]=NONE;
            }else if(due[i]==NONE&&seen){
                boolean respond=order||automatic&&imminent;
                if(imminent&&(tried&bit)==0){
                    tried|=bit;
                    if(!respond)respond=q.roll()<q.experience(i);
                }
                if(respond)due[i]=now+q.effort(i).delayTicks(life.mood());
            }
            if(now>=due[i]){
                if(bend[i]==0){
                    b.interrupt(i);
                    life.interrupt();
                    q.interrupt(i);
                }
                if(bend[i]<TICKS)bend[i]++;
            }else if(bend[i]>0)bend[i]--;
            if(near)sample(b,i,ease(previous[i]),false,q);
        }
    }
    void substep(Race r,MatchOrders q,int sub){
        if(!near)return;
        for(int i=0;i<6;i++)if(contacts[i].snagged()||
                ((hit&(1<<i))==0&&q.life(i).action()!=CrewLife.OVERBOARD))
            sample(r.boat,i,sub==0?ease((previous[i]+bend[i])*.5):down(i),true,q);
    }
    private void sample(Boat b,int i,double t,boolean check,MatchOrders q){
        double a=Boat.seatX(i),f=Boat.seatY(i)+forward(t),h=height(t);
        double e=b.worldX(a,f,h),n=b.worldY(a,f,h);
        double u=zone.cross(e,n),v=zone.along(e,n),w=b.worldZ(a,f,h);
        // Use a fixed point of the seat for travel. A late attempt to duck,
        // or a flinch itself, must not count as forward movement of the hull.
        double sx=b.worldX(a,Boat.seatY(i),.56),sy=b.worldY(a,Boat.seatY(i),.56);
        double along=zone.along(sx,sy);
        BranchContact contact=contacts[i];
        if(check&&!contact.snagged()){
            double at=entry(x[i],y[i],z[i],u,v,w,zone.left,zone.right);
            if(at>=0){
                hit|=1<<i;
                double speed=b.normalSpeed(e,n,w,zone.sn,zone.cs);
                contact.begin(seatAlong[i]+at*(along-seatAlong[i]),x[i]+at*(u-x[i]),
                        z[i]+at*(w-z[i]),speed,q.roll());
                b.interrupt(i);
                q.interrupt(i);
                q.life(i).struckByBranch();
                due[i]=NONE;bend[i]=0;
            }
        }
        if(check&&contact.snagged())
            contact.advance(b,i,q.life(i),zone,along,zone.cross(sx,sy));
        seatAlong[i]=along;
        x[i]=u;y[i]=v;z[i]=w;
    }
    // Segment clipped against three slabs. This also catches a lateral
    // entry under a bank-side tree and a head raised within the curtain.
    static boolean intersects(double x,double y,double z,double u,double v,double w,double left,double right){
        return entry(x,y,z,u,v,w,left,right)>=0;
    }
    private static double entry(double x,double y,double z,double u,double v,double w,double left,double right){
        if(max(y,v)<-HALF||min(y,v)>HALF||max(x,u)<left||min(x,u)>right||max(z,w)<CLEARANCE)return -1;
        double lo=0,hi=1;
        if(x!=u){
            lo=max(lo,((u>x?left:right)-x)/(u-x));
            hi=min(hi,((u>x?right:left)-x)/(u-x));
        }
        if(y!=v){
            lo=max(lo,((v>y?-HALF:HALF)-y)/(v-y));
            hi=min(hi,((v>y?HALF:-HALF)-y)/(v-y));
        }
        if(w>z)lo=max(lo,(CLEARANCE-z)/(w-z));
        if(w<z)hi=min(hi,(CLEARANCE-z)/(w-z));
        return lo<=hi?lo:-1;
    }
}
