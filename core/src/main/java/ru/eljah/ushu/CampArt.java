package ru.eljah.ushu;

import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.mix;
import static ru.eljah.ushu.BankProfile.smooth;

/** Shore work and the two tent pitches. The transient work area follows the
 * actual beached bow. Nothing here changes the channel mesh or mooring test. */
final class CampArt {
    private final RiverView v;
    private final MayBanks banks;
    private final Paint p;
    private BankProfile bank;
    private final CrewArt.Clothing clothes=new CrewArt.Clothing(0);
    private static final int INK=0x25352f;
    CampArt(RiverView view,MayBanks banks){v=view;p=view.p;this.banks=banks;}
    private double e(double d,double a){return bank.east+d*bank.de-a*bank.dn*bank.side;}
    private double n(double d,double a){return bank.north+d*bank.dn+a*bank.de*bank.side;}
    private double x(double d,double a,double z){return v.x(e(d,a),n(d,a),bank.elevation(d)+z);}
    private double y(double d,double a,double z){return v.y(e(d,a),n(d,a),bank.elevation(d)+z);}
    private double k(double d,double a){return v.k(e(d,a),n(d,a),bank.elevation(d));}
    private boolean bank(int s,int side){
        if(s<banks.start()||s>banks.start()+SceneWindow.END-SceneWindow.START)return false;
        bank=banks.profile(side<0?0:1,s);
        return true;
    }
    private void tent(double a,int color,double progress){
        double h=.13+1.35*progress,w=1.35,k=k(6,a);
        double x0=x(5,a-w,0),y0=y(5,a-w,0),x1=x(5,a+w,0),y1=y(5,a+w,0);
        double x2=x(8,a+w,0),y2=y(8,a+w,0),x3=x(8,a-w,0),y3=y(8,a-w,0);
        double xr=x(5,a,h),yr=y(5,a,h),xt=x(8,a,h),yt=y(8,a,h);
        p.quad(x0,y0,x1,y1,x2,y2,x3,y3,INK,.49);
        p.quad(x1,y1,x2,y2,xt,yt,xr,yr,mix(color,0xfff698,.26),1);
        p.quad(x0,y0,x3,y3,xt,yt,xr,yr,mix(color,INK,.25),1);
        p.quad(x0,y0,x1,y1,xr,yr,xr,yr,color,1);
        double left=x(5,a-.61,0),bottom=y(5,a-.61,0),right=x(5,a+.61,0),top=y(5,a+.61,0);
        p.quad(left,bottom,right,top,xr,yr,xr,yr,0x263433,1);
        p.line(x0,y0,xr,yr,.045*k,INK,.8);
        p.line(x1,y1,xr,yr,.045*k,INK,.8);
        p.line(xr,yr,xt,yt,.057*k,0xffeb9f,.96);
        p.line(xr,yr,x(4.42,a+.58,0),y(4.42,a+.58,0),.024*k,0xffe5ae,.83);
        p.line(x3,y3,x0,y0,.11*k,INK,.96);
        // Stitched panel seams, tension lines and a light fly over the ridge.
        for(int j=1;j<=3;j++){
            double t=j*.25;
            double u=xr+(xt-xr)*t,v=yr+(yt-yr)*t;
            double x=x0+(x3-x0)*t,y=y0+(y3-y0)*t;
            p.line(u,v,x,y,.023*k,INK,.46);
            p.line(u+.025*k,v,x+.025*k,y,.022*k,0xffefb7,.68);
            if(j!=2)p.line(u,v,x(5+3*t,a-w-.46,0),y(5+3*t,a-w-.46,0),.015*k,0xffeab1,.89);
        }
        p.line(x0,y0,x1,y1,.064*k,INK,.88);
        p.line(xr,yr,xt,yt,.13*k,0xffd881,.62);
    }
    void tents(Fleet f){
        for(int i=f.first;i<f.limit;i++){
            int s=RouteSites.at(i)-(int)v.r.origin();
            if(s<v.window.first-4||s>v.window.last+4)continue;
            int id=f.campOwner(i);
            if(id<0||!f.moored(id)||abs(f.races[id].station-s)>.5||!bank(s,RouteSites.side(i)))continue;
            double age=elapsed(f,id);
            tent(2.35,0xfaac38,smooth(3,5,age));
            tent(-2.35,0x1a9681,smooth(4,6,age));
        }
    }
    static double elapsed(Fleet f,int id){
        if(f.night(id))return (ThreeDays.NIGHT-f.tour.until[id]+f.tick)/60.;
        return f.ashore(id)?f.stops[id].elapsed()/60.:10;
    }
    void work(Fleet f,int id,PaddlerArt art){
        Race r=f.races[id];
        if(!bank((int)round(r.station),cos(r.boat.yaw-v.r.direction(r.station)-PI*.5)>0?1:-1))return;
        double age=elapsed(f,id);
        boolean haul=age<3,night=f.night(id);
        ShoreStop stop=f.stops[id];
        Crew crew=f.crews[id];
        // The two stern lines go taut. The forward pair shoulders the
        // baggage and carries it to the work area clear of the water.
        for(int j=5;j>=0;j--){
            int sign=(j&1)==0?-1:1;
            boolean fix=!haul&&stop.repairing()&&j<2;
            double travel=smooth(0,3,age);
            double d=1.43+.75*(j/2)+travel*(fix?.54:1.53),a=sign*(1.35-.36*travel);
            if(night){
                if(age>8+j)continue;
                d+=smooth(5,8+j,age)*(4.35-d);
                a+=sign*smooth(5,8+j,age)*(1+.34*(j/2));
            }
            double k=k(d,a),x=x(d,a,0),y=y(d,a,0);
            if(k<5)continue;
            double swing=sin(v.now*(fix?5.1:3.6)+j*1.2);
            CrewLife life=f.withEffort?f.orders[id].life(j):null;
            CrewArt.Layer layer=CrewArt.Layer.current(life);
            RiverKit gear=crew.at(j).gear;
            Outfit kit=clothes.worn(crew.outfit(j),gear,layer,life!=null&&life.clothesWet());
            boolean swim=layer==CrewArt.Layer.SWIM;
            int color=swim?Complexion.SKIN:kit.jacket.colour;
            double lean=fix?.18+.13*swing:haul?.22:0;
            double height=k*(1.1-lean),shoulder=x-bank.side*k*lean;
            p.oval(x,y,k*.32,k*.104,0x283f2a,.44);
            for(int leg=-1;leg<=1;leg+=2){
                double stride=.11+leg*(haul?.09*swing:0);
                double foot=x+leg*stride*k;
                p.line(foot,y,x,y+height*.48,.116*k,swim?Complexion.SKIN:kit.pants.colour,1);
                if(swim){
                    p.oval(foot-.041*bank.side*k,y,.10*k,.042*k,Complexion.SKIN,1);
                    double hem=gear.kind==Crew.Swimwear.BOARD_SHORTS?.5*gear.hem:.12;
                    p.line(x,y+height*.48,x+leg*stride*k*hem,y+height*.48*(1-hem),
                            .15*k,kit.pants.colour,1);
                }
            }
            double angle=-bank.side*1.65+sign*.49;
            if(layer==CrewArt.Layer.DAY){
                art.draw(p,false,kit.jacket.torso,shoulder,y+height*.65,k,angle,bank.side*lean,1,0,0);
            }else if(swim){
                p.line(x,y+height*.47,shoulder,y+height*.94,.25*k,Complexion.SKIN,1);
                p.line(x-.102*k,y+height*.48,x+.102*k,y+height*.48,.084*k,kit.pants.colour,1);
                if(gear.kind==Crew.Swimwear.BIKINI)
                    p.line(x+.45*(shoulder-x),y+height*.68,x+.71*(shoulder-x),y+height*.80,
                            .252*k,kit.jacket.colour,1);
            }else{
                double bottom=y+height*.34,top=y+height*.94;
                p.quad(x-.29*k,bottom,x+.29*k,bottom,shoulder+.21*k,top,
                        shoulder-.21*k,top,color,1);
                p.line(x-.22*k,bottom+.04*k,x+.22*k,bottom+.04*k,.024*k,kit.jacket.trim,1);
                p.oval(shoulder,top,.2*k,.092*k,mix(color,INK,.26),1);
            }
            double hx=shoulder-bank.side*.30*k,hy=y+height*.65+.09*k*swing;
            p.line(shoulder,y+height*.82,hx,hy,.14*k,color,1);
            if(haul||fix){
                p.line(hx,hy,x(1,a,.42),y(1,a,.42),k*(fix?.046:.022),fix?INK:0xe9cf96,1);
                if(fix)p.line(hx,hy,hx+.15*k,hy+.12*k,k*.07,0xded3bc,1);
            }
            if(haul&&j>=2)p.oval(shoulder+.21*k*bank.side,y+height*.65,.17*k,.26*k,0x8a6031,1);
            p.oval(hx,hy,.065*k,.068*k,Complexion.SKIN,1);
            art.draw(p,true,crew.seats[j],shoulder,y+height*1.06,k,angle+.18*swing,bank.side*lean,1,0,0);
        }
        if(!haul&&stop.eating()){
            double x=x(4,0,.18),y=y(4,0,.18),k=k(4,0);
            p.oval(x,y,.42*k,.28*k,INK,1);
            p.oval(x,y+.11*k,.38*k,.19*k,0xb3b5a7,1);
            p.oval(x,y+.13*k,.32*k,.125*k,0xc77435,1);
            for(int i=0;i<4;i++){
                double t=(v.now*.52+i*.25)%1;
                p.oval(x+.14*k*sin(9*t),y+k*(.14+.6*t),k*(.045+t*.11),k*.11,0xfff3d1,.40*(1-t));
            }
        }
    }
}
