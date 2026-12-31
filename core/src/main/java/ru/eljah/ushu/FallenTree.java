package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.FootPush;
import static java.lang.Math.*;

/** One fixed trunk, common to the painter and the contact solver. World metres,
 * root to tip. The published clear width is measured between the bark edges. */
final class FallenTree implements Boat.Timber {
    static final int MAX_BOUGHS=22;
    final boolean left,roots,old,jam,drift,freshCut;
    final int seed,species,end,strand;
    final double angle,length,radius,rootX,rootY,rootZ,tipX,tipY,tipZ;
    final double rootStation,upX,upY,tilt;
    final double stumpX,stumpY,stumpZ;
    private final double taper,dx,dy,dz,invLen2;
    private final double toGapX,toGapY;
    private static final Limb[] BARE=new Limb[0];
    private Limb[] limbs;
    // Only stranded logs cache their island supports. Shadows and twig
    // ends can then be projected without sampling the bed every frame.
    double[] strandBed,twigBed;

    FallenTree(Flow f,double s,double edge,boolean left,boolean support){
        this(f,s,edge,left,support,false);
    }
    static FallenTree drift(Flow f,int seed,double s,double rootX,double rootY,
                            double tipX,double tipY,double radius,boolean saw){
        return new FallenTree(f,seed,s,rootX,rootY,tipX,tipY,radius,saw,-1);
    }
    static FallenTree stranded(Flow f,int seed,double s,double rootX,double rootY,
                               double tipX,double tipY,double radius,int flags){
        return new FallenTree(f,seed,s,rootX,rootY,tipX,tipY,radius,false,flags);
    }
    private FallenTree(Flow f,int id,double s,double x,double y,double a,double b,
                       double r,boolean saw,int flags){
        strand=flags<0?-1:flags&3;
        toGapX=toGapY=0;seed=id;freshCut=saw;old=flags<0||(flags&4)==0;roots=false;
        jam=strand>=0&&noise(19)<.52;drift=true;
        stumpX=stumpY=stumpZ=0;
        species=(int)((old?6:5)*noise(7));end=saw?2:0;
        double heading=f.direction(s);
        upX=-sin(heading);upY=-cos(heading);
        left=f.offset(x,y,s)<f.center(s);
        rootStation=f.station(x,y,s);
        rootX=x;rootY=y;tipX=a;tipY=b;
        dx=a-x;dy=b-y;
        length=sqrt(dx*dx+dy*dy);
        angle=toDegrees(asin(min(1,abs((dx*upX+dy*upY)/length))));
        radius=r;taper=driftTaper(id);
        tilt=0;
        double[] seat=TimberSeat.drift(f,this,s,old?density(seed):.57+.20*noise(41));
        rootZ=seat[0];tipZ=seat[1];
        dz=tipZ-rootZ;
        invLen2=1/(dx*dx+dy*dy+dz*dz);
    }
    FallenTree(Flow f,double s,double edge,boolean left,boolean support,boolean saw){
        this(f,s,edge,left,support,saw,0);
    }
    // Extra uncut length is measured from the future cut on a transverse
    // bank fall. Keep the same root position, seed, bark and diameter.
    FallenTree(Flow f,double s,double edge,boolean left,boolean support,boolean saw,double extra){
        this.left=left;strand=-1;drift=false;freshCut=saw;
        seed=(int)round((f.origin()+s)*10)*251+(left?1171:6563)+(int)round(edge*100);
        double cut=noise(11);
        end=saw?2:cut<.56?0:cut<.78?1:2;
        // Leave some larger, recently fallen trees in broad channels too.
        old=noise(92)<(f.width(s)>25?.62:.69);
        species=end==1?2+(int)(3*noise(7)):(int)((old?6:5)*noise(7));
        double heading=f.direction(s);
        upX=-sin(heading);upY=-cos(heading);
        double turn=sin(f.direction(s+16)-f.direction(s-16));
        // On a right bend momentum carries driftwood towards the left bank.
        boolean outer=(turn>0)==left;
        boolean pile=abs(turn)>.30 && (outer||noise(43)<.28) && (abs(turn)>.55||noise(59)<.62);
        radius=.165+.105*noise(32);
        taper=end==0?.46+.29*noise(27):.69+.22*noise(27);
        double sign=left?-1:1;
        double d=edge+sign*(radius*taper-extra);
        tipX=f.east(d,s);
        tipY=f.north(d,s);
        // The lateral axis is not the normal to the channel in the synthetic river.
        double ax=f.east(d+1,s)-tipX,ay=f.north(d+1,s)-tipY;
        double norm=max(.0001,sqrt(ax*ax+ay*ay));
        ax/=norm;ay/=norm;
        toGapX=-sign*ax;toGapY=-sign*ay;
        int choice=(int)(noise(3)*6);
        double a=choice<2?0:(choice<4?30:45)*(choice%2==0?-1:1);
        double run=0,u=0,v=0,st=s;
        // Trace a straight line to the actual bank on a bend. A very long
        // diagonal can run parallel to the river. Fall back to a cross section.
        if(a!=0){
            double sin=sin(toRadians(a)),cos=cos(toRadians(a));
            u=sign*ax*cos-ay*sin;
            v=sign*ay*cos+ax*sin;
            for(run=.20;run<20;run+=.20){
                double px=tipX+u*run,py=tipY+v*run;
                st=f.station(px,py,st);
                if(abs(st-s)>7.5){a=0;break;}
                double bank=left?f.left(st):f.right(st);
                if(sign*(f.offset(px,py,st)-bank)>.30)break;
            }
            if(run>=20)a=0;
        }
        if(a==0){
            u=ax*sign;v=ay*sign;
            run=max(.55,sign*((left?f.left(s):f.right(s))-d)+.55);
            st=s;
        }
        angle=a;
        // The sawn end of a bed snag protrudes along its entire original
        // axis. A through-cut of bank wood must leave its bank anchor.
        double lean=end==2&&!saw&&!support&&run>1.65&&f.waterDepth(d,s)>.38?
                (noise(73)<.5?30:45):0;
        double tangent=tan(toRadians(lean)),top=radius*taper+.12+.15*noise(41);
        double stake=lean==0?0:TimberSeat.snag(f,s,tipX,tipY,u,v,run,radius,top,tangent);
        if(stake*tangent>top+.10){
            tilt=lean;run=stake;
            st=f.station(tipX+u*run,tipY+v*run,s);
        }else tilt=0;
        rootStation=st;
        rootX=tipX+u*run;
        rootY=tipY+v*run;
        length=run;
        dx=tipX-rootX;dy=tipY-rootY;
        roots=tilt==0&&end!=1&&!old&&(outer||noise(19)<.68);
        jam=tilt==0&&pile;
        if(tilt>0){
            rootZ=top-length*tangent;
            tipZ=top;
            stumpX=stumpY=stumpZ=0;
        }else{
            double bank=left?f.left(st):f.right(st);
            double inland=max(0,sign*(f.offset(rootX,rootY,st)-bank));
            BankProfile profile=new BankProfile(f,(int)floor(st),(int)sign);
            // A failing root ball is supported at the eroded toe. The
            // gnawed butt slides downhill, leaving the stump on the ledge.
            double toe=min(roots?.31:.18,profile.elevation(inland)*(roots?.58:.24));
            rootZ=radius+max(PointBar.bed(f,bank,st),toe);
            if(end==1){
                double back=max(inland+.47,profile.ledge+.03);
                stumpX=f.east(bank+sign*back,st);
                stumpY=f.north(bank+sign*back,st);
                stumpZ=profile.elevation(back);
            }else stumpX=stumpY=stumpZ=0;
            double level=noise(23);
            // Only some aged trunks become waterlogged enough to sink.
            double density=old?(level<.24?1.04:.95-.34*level):.57+.20*noise(41);
            double endZ=TimberSeat.pinned(f,this,s,density);
            tipZ=support?max(.04,endZ):endZ;
        }
        dz=tipZ-rootZ;
        invLen2=1/(dx*dx+dy*dy+dz*dz);
    }

    static double driftTaper(int seed){return .82+.15*noise(seed,27);}
    /** Bulk density relative to water for a transported barkless log. */
    static double density(int seed){return .70+.26*noise(seed,26);}
    double noise(int n){return noise(seed,n);}
    // The masked 24-bit products are exact both on the JVM and in GWT.
    private static double noise(int seed,int n){
        int a=(seed^(n*664673))&0xffffff;
        a=((a^(a>>>11))*57637+1619)&0xffffff;
        a=((a^(a>>>9))*13441+4391)&0xffffff;
        return (a^(a>>>13))/16777216.;
    }
    boolean gnawedButt(){return end==1;}
    boolean sawCut(){return end==2;}
    boolean hasCrown(){return !old&&tilt==0&&!sawCut();}
    // Per-tree crown in world metres. Only trees which enter the view
    // allocate branches. A new cut removes the crown and clears side shoots.
    Limb[] branches(){
        if(old||tilt>0||freshCut)return BARE;
        if(limbs==null){
            int n=min(MAX_BOUGHS,(species<2?10:8)+(int)(length*(1.2+.62*noise(150))));
            if(sawCut())n=max(4,n/2);
            limbs=new Limb[n];
            for(int i=0;i<n;i++)limbs[i]=new Limb(this,i,n);
        }
        return limbs;
    }
    static final class Limb {
        final int id;
        final double u,x,y,z,dx,dy,dz,r,fork;
        Limb(FallenTree t,int i,int n){
            id=i;
            int seed=740+21*i;
            double base=t.gnawedButt()?.25:t.species<2?.13:.23;
            double last=t.sawCut()?.73:.95;
            u=base+(last-base)*(i+.72*t.noise(seed))/n;
            x=t.x(u);y=t.y(u);z=t.z(u);
            // Dense, tapered whorls on conifers; longer ascending forks
            // on alder, birch and willow. Some lower limbs dip under water.
            boolean pine=t.species<2;
            double crown=(u-base)/(last-base);
            double shape=pine?1-.65*crown:.50+.50*sin(PI*crown);
            double length=min(3.25,.43*t.length)*shape*(.64+.44*t.noise(seed+1));
            if(t.sawCut()||t.drift)length*=.62;
            double side=(i%2==0?1:-1)*length*(.58+.39*t.noise(seed+2));
            double reach=length*((pine?.10:.34)+.31*t.noise(seed+3));
            double ex=(t.dx*reach-t.dy*side)/t.length;
            double ey=(t.dy*reach+t.dx*side)/t.length;
            double room=t.drift?length:(t.tipX-x)*t.toGapX+(t.tipY-y)*t.toGapY;
            // Flexible branch tips must stay behind the solid end of the
            // trunk, including when a diagonal tree points into the slot.
            double excess=max(0,ex*t.toGapX+ey*t.toGapY-.72*room);
            dx=ex-t.toGapX*excess;
            dy=ey-t.toGapY*excess;
            dz=length*(!t.drift&&i%6==4?-.25:.21+.62*t.noise(seed+4));
            r=t.rad(u)*(.18+.23*t.noise(seed+5));
            fork=min(room*.45,length*(.18+.29*t.noise(seed+6)));
        }
    }
    double x(double t){return rootX+dx*t;}
    double y(double t){return rootY+dy*t;}
    double z(double t){return rootZ+dz*t;}
    @Override public void foothold(Boat boat,FootPush boots){
        boots.observeCrest(boat,rootX,rootY,rootZ,radius,tipX,tipY,tipZ,rad(1));
    }
    double rad(double t){return radius*(1-(1-taper)*t);}

    // Two tubes and the crossbars of the frame. Overlapping round sections
    // are at most 14 cm apart. Resolve only the deepest contact per member.
    boolean contact(Boat b,double side,double dt){
        int tube=side<0?0:1;
        boolean hull=member(b,b.damage.offset(tube,0),0,.14,Boat.PONTOON_RADIUS,
                2.09*b.damage.sin(tube),2.09*b.damage.cos(tube),15,dt,tube);
        return member(b,0,side*1.84,.25,.095,Boat.PONTOON_OFFSET,0,9,dt,-1)||hull;
    }
    private boolean member(Boat b,double lateral,double along,double z0,double r,
                           double width,double span,int sections,double dt,int tube){
        double bx=b.worldX(lateral,along,z0),by=b.worldY(lateral,along,z0);
        double t0=max(0,min(1,((bx-rootX)*dx+(by-rootY)*dy)/(length*length)));
        double ex=bx-x(t0),ey=by-y(t0);
        if(ex*ex+ey*ey>2.70*2.70)return false;
        double deepest=0,px=0,py=0,pz=0,nx=0,ny=0;
        for(int i=-sections;i<=sections;i++){
            double l=lateral+i*(width/sections),f=along+i*(span/sections);
            double a=b.worldX(l,f,z0),c=b.worldY(l,f,z0),h=b.worldZ(l,f,z0);
            double alongTree=(a-rootX)*dx+(c-rootY)*dy;
            double t=max(0,min(1,(alongTree+(h-rootZ)*dz)*invLen2));
            double rx=a-x(t),ry=c-y(t),rz=h-z(t);
            double dist2=rx*rx+ry*ry,total=r+rad(t);
            // A submerged crest is a shoal under the keel, not a vertical
            // wall. The pontoon solver supplies normal load and friction
            // from WoodFlow's exact local depth. Dry timber still blocks.
            if(z(t)+rad(t)<0&&rz>0)continue;
            // A sufficiently deep log is passable. A glancing contact on the
            // submerged side sees only the horizontal chord at this draft.
            if(dist2+rz*rz>=total*total)continue;
            if(dt==0)return true;
            double dist=sqrt(dist2);
            double penetration=sqrt(total*total-rz*rz)-dist;
            if(penetration<=deepest)continue;
            deepest=penetration;
            nx=rx/max(1e-8,dist);ny=ry/max(1e-8,dist);
            // Also handle a launch already overlapping the wood.
            if(dist<1e-8||penetration>.24&&nx*ex+ny*ey<0){
                double sign=dx*ey-dy*ex>=0?1:-1;
                nx=-sign*dy/length;ny=sign*dx/length;
            }
            px=a-r*nx;py=c-r*ny;pz=h-r*rz/total;
        }
        if(deepest<=0)return false;
        double share=tube>=0?tube:max(0,min(1,.5+.5*b.localX(px,py,pz)/Boat.PONTOON_OFFSET));
        b.block(px,py,pz,nx,ny,deepest,dt,this,share);
        b.woodContact(rootX,rootY,rootZ,radius,tipX,tipY,tipZ,rad(1),nx,ny);
        return true;
    }
}
