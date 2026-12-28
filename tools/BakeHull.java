import java.awt.image.BufferedImage;
import ru.eljah.ushu.sim.LoadPlan;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/**
 * Offline turntable for the inflatable catamaran. Built by the Maven art profile with the shared LoadPlan.
 * Boat coordinates in metres. The painter draws into a 2x depth buffer before inking.
 * Port/starboard and bow/stern of the bare frame are identical, cargo is asymmetric.
 */
public class BakeHull {
    static final int STEPS=96, AA=2;
    static final int BLACK=0x293040, RUBBER=0x3b3743, CORD=0xf4a73b,
        STEEL=0xb9cecf, LIGHT=0xffeec6, SHADOW=0x14222d;
    record V(double x,double y,double z){
        V plus(V v){return new V(x+v.x,y+v.y,z+v.z);}
        V sub(V v){return new V(x-v.x,y-v.y,z-v.z);}
        V mul(double k){return new V(x*k,y*k,z*k);}
        V cross(V v){return new V(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
        double len(){return sqrt(x*x+y*y+z*z);}
        V unit(){return mul(1/max(1e-8,len()));}
    }
    record Face(V a,V b,V c,int rgb) {}
    final List<Face> mesh=new ArrayList<>();
    static V v(double x,double y,double z){return new V(x,y,z);}
    static int tint(int a,int b,double t){
        t=min(1,max(0,t));int c=0;
        for(int i=0;i<=16;i+=8)c|=(int)round((a>>i&255)*(1-t)+(b>>i&255)*t)<<i;
        return c;
    }
    void face(V a,V b,V c,V d,int color){
        V n=b.sub(a).cross(c.sub(a)).unit();
        V center=a.plus(b).plus(c).plus(d).mul(.25);
        // The reflected light from the skin and ropes is warm, the undersides cool.
        double up=n.z;
        int rgb=tint(color,0x171a32,.07+.44*max(0,1-up)+.08*(up<.18?1:0));
        rgb=tint(rgb,0xffe8b0,max(0,up-.77)*.63);
        if(center.z<.055)rgb=tint(rgb,0x291f2b,.32);
        mesh.add(new Face(a,b,c,rgb));
        mesh.add(new Face(a,c,d,rgb));
    }
    void pipe(V a,V b,double radius,int color,int sides){
        V d=b.sub(a).unit();
        V u=d.cross(abs(d.z)>.95?v(0,1,0):v(0,0,1)).unit().mul(radius);
        V f=d.cross(u);
        V last=u;
        for(int i=1;i<=sides;i++){
            double alpha=2*PI*i/sides;
            V next=u.mul(cos(alpha)).plus(f.mul(sin(alpha)));
            V p=a.plus(last),q=a.plus(next),r=b.plus(next),s=b.plus(last);
            face(p,q,r,s,color);
            mesh.add(new Face(a,q,p,tint(color,BLACK,.22)));
            mesh.add(new Face(b,s,r,tint(color,LIGHT,.13)));
            last=next;
        }
    }
    void pipe(double ax,double ay,double az,double bx,double by,double bz,double radius,int color){
        pipe(v(ax,ay,az),v(bx,by,bz),radius,color,10);
    }
    static double signedPow(double d,double e){return copySign(pow(abs(d),e),d);}
    static V softPoint(V c,V size,double round,double lon,double lat){
        double q=signedPow(cos(lat),round);
        return c.plus(v(size.x*q*signedPow(cos(lon),round),
            size.y*q*signedPow(sin(lon),round), size.z*signedPow(sin(lat),round)));
    }
    void soft(double x,double y,double z,double w,double h,double depth,double round,int color){
        V c=v(x,y,z),rad=v(w*.5,h*.5,depth*.5);
        int m=w+h>.45?24:12,n=m/2;
        for(int j=0;j<n;j++){
            double g=PI*(j/(double)n-.5),k=g+PI/n;
            for(int i=0;i<m;i++){
                double t=(i+.5)*2*PI/m,b=t+2*PI/m;
                face(softPoint(c,rad,round,t,g),softPoint(c,rad,round,b,g),
                     softPoint(c,rad,round,b,k),softPoint(c,rad,round,t,k),color);
            }
        }
    }
    // Angular seams, rubbing strip and canvas saddle are part of the skin.
    static V tube(double x,double f,double angle,double extra){
        double tip=max(0,(abs(f)-1.8)/.60);
        double r=.31*sqrt(max(.001,1-tip*tip))+extra;
        return v(x+r*sin(angle),f,.14+.076*tip*tip+r*cos(angle));
    }
    void band(double x,double f,double width,double extra,int color){
        for(int j=-15;j<15;j++){
            double a=j*.14,b=a+.14;
            face(tube(x,f-width*.5,a,extra),tube(x,f-width*.5,b,extra),
                 tube(x,f+width*.5,b,extra),tube(x,f+width*.5,a,extra),color);
        }
    }
    void bareFrame(){
        for(int side:new int[]{-1,1}){
            double x=.89*side;
            for(int i=-60;i<60;i++){
                double f=i*.04,g=f+.04,u=abs(f+.02);
                for(int j=-25;j<25;j++){
                    double a=j*.088,b=a+.088,t=abs(a+.044);
                    int color=t<.70&&u<1.985?0xffdda3:t<.8&&u<2.00?0x353144:
                        t<.99?0xff7136:t<1.16?0xff9741:t<1.65?0xf34b27:0xbf2930;
                    if(t<.42&&u<1.985)color=0xffefcb;
                    if(t>.95&&t<1.10&&u>1.54)color=0xffd47d;
                    if(u>2.34)color=0x852533;
                    if(u<1.93&&abs(f+.02-1.29*rint((f+.02)/1.29))<.24&&t<.64)
                        color=tint(color,0x735040,.57);
                    face(tube(x,f,a,0),tube(x,f,b,0),tube(x,g,b,0),tube(x,g,a,0),color);
                }
            }
            for(int end:new int[]{-1,1}){
                band(x,end*2.00,.054,.009,RUBBER);
                band(x,end*1.962,.018,.01,0xfcb248);
                // End loop and inflate valve.
                soft(x,2.16*end,.415,.12,.11,.046,.77,BLACK);
                soft(x,2.16*end,.438,.065,.068,.023,.7,STEEL);
                pipe(x-.09,2.26*end,.34,x-.07,2.42*end,.264,.022,BLACK);
                pipe(x+.09,2.26*end,.34,x+.07,2.42*end,.264,.022,BLACK);
                pipe(x-.08,2.42*end,.264,x+.08,2.42*end,.264,.022,CORD);
            }
            for(int k=-1;k<=1;k++){
                double f=k*1.29;
                for(int sign:new int[]{-1,1}){
                    band(x,f+.37*sign,.032,.008,0xc63e24);
                    band(x,f+.33*sign,.018,.008,0xf58d43);
                }
                soft(x,f,.441,.49,.59,.042,.38,0x53333b);
                // Flexible climbing line on the outboard side.
                double u=x+side*.302;
                pipe(u,f-.64,.30,u,f,.21,.016,LIGHT);
                pipe(u,f,.21,u,f+.64,.30,.016,LIGHT);
            }
            pipe(.586*side,-1.97,.403,.586*side,1.97,.403,.044,STEEL);
            pipe(.616*side,-1.9,.429,.616*side,1.9,.429,.012,LIGHT);
        }
        soft(0,0,.302,1.10,3.75,.061,.14,0x264557);
        for(int j=-11;j<=11;j++){
            double f=j*.152;
            pipe(-.52,f,.34,.52,f,.34,.007,0x4d6b72);
            for(int s:new int[]{-1,1}){
                pipe(s*.51,f-.08,.34,s*.587,f,.45,.012,CORD);
                pipe(s*.587,f,.45,s*.51,f+.08,.34,.012,CORD);
            }
        }
        for(int i=0;i<4;i++){
            double f=(i-1.5)*1.29;
            pipe(-1.067,f,.48,1.067,f,.48,.048,BLACK);
            pipe(-1.045,f,.493,1.045,f,.493,.043,STEEL);
            pipe(-1.032,f,.53,1.032,f,.53,.010,LIGHT);
            for(int s:new int[]{-1,1}){
                double x=s*.89;
                band(x,f,.079,.014,BLACK);
                band(x,f,.025,.021,0x886956);
                soft(s*.59,f,.484,.138,.14,.128,.4,RUBBER);
                soft(s*.59,f,.55,.067,.067,.022,.56,LIGHT);
                for(int u:new int[]{-1,1})
                    pipe(x+.047*u,f-.126,.444,x-.047*u,f+.126,.444,.022,CORD);
                soft(x,f,.529,.091,.105,.045,.32,RUBBER);
                pipe(s*1.03,f,.483,s*1.084,f,.483,.049,BLACK);
            }
        }
    }
    static final int WEB=0x2a3040, BRASS=0xffbb52;
    void strap(double x,double y,double z,double height,double wide,int c){
        soft(x,y,z,wide,height,.019,.26,c);
        soft(x,y-height*.18,z+.012,wide*1.32,.054,.015,.26,STEEL);
        soft(x,y-height*.18,z+.020,wide*.85,.028,.008,.26,BLACK);
    }
    void grip(double x,double y,double z,double span,double rise,int c){
        pipe(x-span,y,z,x-span*.75,y,z+rise,.013,c);
        pipe(x-span*.75,y,z+rise,x+span*.75,y,z+rise,.016,c);
        pipe(x+span*.75,y,z+rise,x+span,y,z,.013,c);
    }
    // The load-bearing transverse lashings follow each compressed pack down
    // to the D-rings on the tube and the inboard aluminium rail.
    void seat(int id){
        LoadPlan.Item pack=LoadPlan.bag(id);
        double w=pack.w*.5,l=pack.length*.5,z=pack.z,top=z+pack.height*.5;
        int shell=new int[]{0x437368,0x2357a0,0x88854c,0xe88828,0xbf3231,0x986341}[id];
        int piping=new int[]{0xf0a23e,0xf3ead2,0x544732,0x2a5268,0x243c5d,0x512f2b}[id];
        int dark=tint(shell,BLACK,.50),bright=tint(shell,LIGHT,.38);
        soft(0,0,.455,2*w,2*l,.045,.40,SHADOW);
        soft(0,0,z-.022,2*w,2*l,.16,id==1?.62:.36,dark);
        soft(0,0,z+.01,2*w-.016,2*l-.012,.16,id==1?.60:.37,shell);
        if(id==0){
            // Two curved stays, a high top flap and a bedroll on a steel frame.
            for(int s:new int[]{-1,1}){
                pipe(s*.212,-l-.03,.505,s*.212,l,.492,.016,STEEL);
                pipe(s*.212,-l-.03,.505,s*.212,-l-.07,.648,.016,STEEL);
            }
            pipe(-.21,-l-.07,.648,.21,-l-.07,.648,.016,STEEL);
            pipe(-.227,-.273,.66,.227,-.273,.66,.099,piping);
            for(int s:new int[]{-1,1}){
                pipe(s*.11-.017,-.273,.66,s*.11+.017,-.273,.66,.104,WEB);
                pipe(s*.227,-.273,.66,s*.236,-.273,.66,.064,0xa04f2b);
                pipe(s*.236,-.273,.66,s*.24,-.273,.66,.032,0xfee68a);
            }
        }else if(id==1){
            // Gym duffel with a contrasting zipper, white wraparound handles and piping.
            for(int s:new int[]{-1,1}){
                soft(0,s*.254,.545,.416,.127,.196,.65,piping);
                soft(0,s*.271,.545,.417,.12,.175,.65,shell);
                soft(s*.208,0,.542,.03,.432,.055,.3,piping);
                pipe(s*.142,-.12,.632,s*.229,-.02,.651,.014,piping);
                pipe(s*.229,-.02,.651,s*.14,.141,.632,.014,piping);
            }
            pipe(0,-.286,.616,0,.281,.617,.014,WEB);
            soft(.017,-.262,.632,.049,.026,.018,.4,STEEL);
        }else if(id==3){
            // Roll-top dry bag and the doubled seam at the mouth.
            for(int k=0;k<3;k++)pipe(-.184,-.308+.038*k,.622,.184,-.308+.038*k,.622,.036,k==1?bright:piping);
            for(int s:new int[]{-1,1})pipe(s*.18,-.32,.61,s*.219,-.138,.53,.02,WEB);
            soft(0,.265,top,.19,.058,.025,.34,LIGHT);
        }else{
            // Rugged cargo pockets, haul loop, leather flap, webbing or a bungee.
            grip(0,-l,.54,.102,.11,piping);
            soft(0,-l+.108,top-.002,.374,.198,.08,.45,dark);
            soft(0,-l+.097,top+.02,.358,.157,.065,.42,bright);
            for(int s:new int[]{-1,1}){
                strap(s*.102,-l+.11,top+.055,.167,.035,piping);
                soft(s*w,-.071,.545,.096,.294,.143,.49,dark);
                soft(s*w,-.133,.606,.096,.133,.044,.41,shell);
                if(id==2)soft(s*.09,.212,.622,.148,.164,.044,.4,piping);
                if(id==4)pipe(.134*s,.16,.638,-.133*s,.284,.628,.009,LIGHT);
                if(id==5)soft(s*.211,.091,.57,.071,.103,.115,.25,BRASS);
            }
        }
        // A slightly dished sitting panel and two real cinch straps.
        soft(0,.069,top-.013,.345,.282,.039,.38,dark);
        for(int s:new int[]{-1,1}){
            double y=s<0?-.135:.216;
            int cord=(id==1||id==2||id==4)?BRASS:0xffdf99;
            for(int j:new int[]{-1,1}){
                pipe(j*.168,y,top+.011,j*.225,y,.583,.014,cord);
                pipe(j*.225,y,.583,j*.28,y,.315,.014,cord);
                soft(j*.275,y,.33,.046,.08,.058,.44,WEB);
                soft(j*.216,y,.58,.045,.072,.042,.35,STEEL);
            }
            pipe(-.168,y,top+.011,.168,y,top+.011,.014,cord);
        }
    }
    void tent(LoadPlan.Item m,double y0,int color,int trim){
        double l=m.w*.5,r=m.height*.5,z=m.z,y=m.y-y0;
        pipe(v(-l,y,z),v(l,y,z),r,color,24);
        for(int s:new int[]{-1,1}){
            pipe(s*l,y,z,s*(l+.008),y,z,.83*r,trim);
            pipe(s*(l+.008),y,z,s*(l+.019),y,z,.58*r,color);
            pipe(s*(l+.019),y,z,s*(l+.029),y,z,.23*r,WEB);
            pipe(s*l*.68-.022,y,z,s*l*.68+.022,y,z,r+.008,WEB);
            soft(s*l*.68,y,z+r+.008,.064,.082,.023,.28,STEEL);
            soft(s*l*.68,y,z+r+.022,.039,.042,.008,.33,BLACK);
        }
        pipe(-l+.033,y-.115,z+r*.54,l-.033,y-.115,z+r*.54,.009,trim);
        soft(0,y,z+r,.218,.084,.016,.25,LIGHT);
        for(int s:new int[]{-1,1})pipe(s*.052,y-.027,z+r+.014,0,y+.025,z+r+.014,.011,trim);
    }
    void pot(LoadPlan.Item m,double y0,boolean tea){
        double x=m.x,y=m.y-y0,z=m.z,r=m.w*.5,h=m.height*.5;
        int enamel=tea?0x2c9aa1:0x9faeb0;
        for(int i=0;i<4;i++){
            double t=(i-2)*h*.5;
            pipe(v(x,y,z+t),v(x,y,z+t+.5*h),r+(i%2)*.004,
                i==0?WEB:i==2?tint(enamel,BLACK,.31):enamel,32);
        }
        for(int i=0;i<4;i++){
            double u=z+h+i*.009;
            pipe(v(x,y,u),v(x,y,u+.009),r*(1.06-.094*i),
                i==0?WEB:i==1?LIGHT:i==2?enamel:tint(enamel,LIGHT,.55),32);
        }
        if(tea)pipe(x+r-.02,y,z,x+r+.092,y,z+h,.041,enamel);
        grip(x,y,z+h+.037,.052,.028,BLACK);
        for(int sign:new int[]{-1,1})pipe(x+sign*r,y,z+.05,x+sign*.116,y-.094,z+h+.05,.01,STEEL);
        pipe(x-.116,y-.094,z+h+.05,x+.116,y-.094,z+h+.05,.011,WEB);
    }
    // Flexible woven polypropylene. Warp and weft share a continuous coordinate
    // on the rounded faces, even around the corners.
    void provisions(LoadPlan.Item m,boolean check){
        int main=check?0xf6ebd6:0x2066bb,handles=check?0x963648:0xffc033;
        V c=v(m.x,m.y,m.z),r=v(m.w*.5,m.length*.5,m.height*.5);
        int nx=check?88:36,ny=check?48:18;
        for(int j=0;j<ny;j++)for(int i=0;i<nx;i++){
            V[] corners=new V[4];
            for(int k=0;k<4;k++){
                double t=(i+(k==1||k==2?1:0))*2*PI/nx;
                double b=((j+(k>=2?1:0))/(double)ny-.5)*PI;
                V a=softPoint(c,r,.31,t,b);
                double fold=sin(33*a.y+4*a.z)+.68*sin(47*a.x-18*a.z);
                corners[k]=a.plus(v(.005*fold,0,.01*fold-.024*exp(-300*pow(a.x-m.x,2))));
            }
            V a=corners[0].plus(corners[2]).mul(.5);
            int col=main;
            if(check){
                double u=abs(a.x-c.x)/r.x,v=abs(a.y)/r.y,w=abs(a.z-c.z)/r.z;
                double q=u>v&&u>w?a.z:a.x, t=v>u&&v>w?a.z:a.y;
                for(double coord:new double[]{q,t}){
                    double stripe=abs(coord/.161-rint(coord/.161));
                    if(stripe<.13)col=tint(col,0xb43140,.72);
                    else if(stripe>.402)col=tint(col,0x345685,.74);
                }
            }
            face(corners[0],corners[1],corners[2],corners[3],col);
        }
        double x=m.x,z=m.z+m.height*.5;
        pipe(x,-m.length*.43,z,x,m.length*.43,z,.012,WEB);
        for(int side:new int[]{-1,1}){
            double a=x+side*.208;
            for(int s:new int[]{-1,1}){
                pipe(a,s*.18,.405,a,s*.18,z-.032,.024,handles);
                pipe(a,s*.18,z-.032,x+side*.126,s*.18,z+.036,.022,handles);
                pipe(x+side*.126,s*.18,z+.036,x+side*.056,s*.095,z+.084,.018,handles);
                soft(a,s*.18,.64,.059,.062,.06,.35,handles);
            }
            pipe(x+side*.056,-.095,z+.084,x+side*.056,.095,z+.084,.022,handles);
        }
        soft(x-.02,-.29,z,.061,.037,.029,.3,STEEL);
    }
    void guitar(LoadPlan.Item m,double y0){
        double x=m.x,y=m.y-y0,z=m.z;
        // Six-string travel guitar on a lined case. Soundboard, pin bridge,
        // tortoiseshell guard, concentric rosette and six tuning machines.
        for(int layer=0;layer<3;layer++){
            double u=layer==0?.046:layer==1?.016:0,h=z+(layer==0?-.044:layer==1?.005:.063);
            int paint=layer==0?0x372a32:layer==1?0x8b3927:0xf69c3d;
            soft(x,y-.305,h,.393+u,.378+u,.103,.99,paint);
            soft(x,y-.08,h,.303+u,.267+u,.101,.96,paint);
            soft(x,y-.191,h-.002,.26+u,.217,.101,.61,paint);
        }
        double top=z+.119;
        for(int i=0;i<4;i++)pipe(v(x,y-.142,top+i*.004),v(x,y-.142,top+.004*i+.004),
            .073-.008*i,new int[]{0x723025,LIGHT,0xa13e23,0x261a22}[i],28);
        soft(x+.075,y-.212,top,.086,.152,.018,.91,0x862e22);
        soft(x,y-.346,top,.19,.043,.021,.35,0x4e2523);
        soft(x,y+.202,z+.072,.086,.54,.108,.23,0x542931);
        soft(x,y+.172,top+.009,.077,.50,.022,.15,0x392b32);
        soft(x,y+.432,top+.008,.113,.146,.04,.3,0x843920);
        for(int i=0;i<10;i++)pipe(x-.038,y+.029+i*.036,top+.021,x+.038,y+.029+i*.036,top+.021,.004,0xe5bc82);
        for(int k=0;k<6;k++){
            double s=k<3?-1:1;
            pipe(x+(k-2.5)*.012,y-.341,top+.024,x+(k-2.5)*.009,y+.465,top+.029,.0026,0xffe8b8);
            soft(x+s*.064,y+.394+k%3*.036,top+.018,.039,.023,.041,.4,STEEL);
        }
    }
    void saw(LoadPlan.Item m,double y0){
        double x=m.x,y=m.y-y0,z=m.z;
        // Saw with its bar sheathed. Orange powerhead, recoil grille, front
        // loop handle, chain brake guard and the open rear throttle grip.
        soft(x,y+.178,z,.113,.53,.128,.41,0x9e331c);
        soft(x,y+.18,z+.024,.104,.518,.119,.48,0xf36b20);
        for(int i=0;i<6;i++)pipe(x-.049,y+.122+i*.047,z+.082,x+.049,y+.122+i*.047,z+.082,.007,BRASS);
        for(int s:new int[]{-1,1}){
            pipe(x+s*.079,y-.203,z,x+s*.056,y-.41,z+.017,.022,WEB);
            pipe(x+s*.162,y-.079,z,x+s*.136,y-.079,z+.236,.022,BLACK);
        }
        pipe(x-.056,y-.41,z+.017,x+.056,y-.41,z+.017,.027,WEB);
        soft(x,y-.144,z,.372,.32,.236,.37,0xf4dfbf);
        soft(x,y-.156,z+.091,.298,.251,.156,.35,0xf66417);
        soft(x+.071,y-.214,z+.167,.108,.080,.043,.6,BLACK);
        for(int i=0;i<4;i++)pipe(x-.122,y-.22+i*.027,z+.166,x-.012,y-.22+i*.027,z+.166,.009,WEB);
        soft(x,y+.035,z+.099,.272,.056,.215,.3,WEB);
        pipe(x-.136,y-.079,z+.236,x+.136,y-.079,z+.236,.023,WEB);
    }
    void pack(int index){
        double y0=LoadPlan.bayY(index);
        if(index==0){
            tent(LoadPlan.TENT_A,y0,0xe4562b,0x7d2932);
            tent(LoadPlan.TENT_B,y0,0x57a877,0x205265);
            pot(LoadPlan.POTS,y0,false);pot(LoadPlan.KETTLE,y0,true);
        }else if(index==1){
            provisions(LoadPlan.PLAID,true);provisions(LoadPlan.BLUE,false);
        }else{
            guitar(LoadPlan.GUITAR,y0);saw(LoadPlan.SAW,y0);
            LoadPlan.Item m=LoadPlan.MAT;
            soft(0,m.y-y0,m.z,m.w,m.length,m.height,.24,0x386f75);
            for(int j=-3;j<=3;j++)pipe(-.31,m.y-y0+.072*j,.432,.31,m.y-y0+.072*j,.432,.009,0x6da89c);
            for(int s:new int[]{-1,1})for(int t:new int[]{-1,1})
                pipe(s*.304,m.y-y0+.202*t,.417,s*.59,m.y-y0+.104*t,.425,.017,BRASS);
        }
        for(int s:new int[]{-1,1}){
            double f=index==0?(s>0?.22:-.372):index==1?.301*s:.305+s*.312;
            double z=index==0?(s>0?.668:.703):index==1?.81:.641;
            int rope=index==1?0x193843:0xffca69;
            pipe(-.393,f,z,.393,f,z,.015,rope);
            for(int side:new int[]{-1,1}){
                pipe(side*.393,f,z,side*.49,f,z-.07,.015,rope);
                pipe(side*.49,f,z-.07,side*.584,f,.442,.015,rope);
                soft(side*.574,f,.447,.068,.081,.056,.47,WEB);
            }
            soft(.034,f,z+.012,.078,.05,.032,.4,STEEL);
            soft(.034,f,z+.027,.043,.023,.016,.38,WEB);
        }
    }
    int width,height;
    double scale,sn,cs,z0;
    double[] depth;
    int[] color;
    V project(V p){
        double f=p.y*cs-p.x*sn;
        return v(width*.5+scale*(p.x*cs+p.y*sn),
            height*.5-scale*(f*.65+(p.z-z0)*.76),p.z*.65-f*.76);
    }
    void triangle(V a,V b,V c,int rgb) {
        double bx=b.x-a.x,by=b.y-a.y,cx=c.x-a.x,cy=c.y-a.y;
        double det=bx*cy-by*cx;
        if(abs(det)<.000001)return;
        int l=(int)floor(min(a.x,min(b.x,c.x))),r=(int)ceil(max(a.x,max(b.x,c.x)));
        int t=(int)floor(min(a.y,min(b.y,c.y))),h=(int)ceil(max(a.y,max(b.y,c.y)));
        if(l<2||t<2||r>=width-2||h>=height-2)throw new IllegalStateException("Texture clipped: "+l+" "+r+" "+t+" "+h);
        for(int y=t;y<h;y++)for(int x=l;x<r;x++){
            double u=((x+.5-a.x)*cy-(y+.5-a.y)*cx)/det;
            double v=(bx*(y+.5-a.y)-by*(x+.5-a.x))/det;
            if(u<0||v<0||u+v>1) continue;
            int i=y*width+x;
            double z=a.z+u*(b.z-a.z)+v*(c.z-a.z);
            if(z>depth[i]){depth[i]=z;color[i]=rgb;}
        }
    }
    void paint(BufferedImage image,int x0,int y0,double angle){
        sn=sin(angle);cs=cos(angle);
        Arrays.fill(depth,-99);
        for(Face f:mesh)triangle(project(f.a),project(f.b),project(f.c),f.rgb);
        for(int j=0;j<height;j+=AA)for(int i=0;i<width;i+=AA){
            int red=0,green=0,blue=0,n=0;
            for(int t=0;t<AA;t++)for(int u=0;u<AA;u++){
                int k=(j+t)*width+i+u;
                if(depth[k]<-90)continue;
                double diff=depth[k]-min(min(depth[k-1],depth[k+1]),min(depth[k-width],depth[k+width]));
                int rgb=diff>.19?BLACK:diff>.082?tint(color[k],BLACK,.56):color[k];
                red+=rgb>>16;green+=rgb>>8&255;blue+=rgb&255;n++;
            }
            // Dark transparent border avoids black bilinear halos.
            int val=n==0?BLACK:((255*n/(AA*AA))<<24)|((red/n)<<16)|((green/n)<<8)|blue/n;
            image.setRGB(x0+i/AA,y0+j/AA,val);
        }
    }
    void bake(String name,int w,int h,int cols,int rows,int groups) throws Exception {
        width=w*AA;height=h*AA;
        depth=new double[width*height];color=new int[width*height];
        BufferedImage png=new BufferedImage(w*cols,h*rows,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<groups;i++){
            mesh.clear();
            if(groups==1){scale=AA*72;z0=.28;bareFrame();}
            else if(groups==3){scale=AA*(i==2?64:78);z0=i==2?.51:.61;pack(i);}
            else{scale=AA*78;z0=.54;seat(i);}
            for(int a=0;a<(groups==1?STEPS/4+1:STEPS);a++){
                int cell=a+i*STEPS;
                try{paint(png,(cell%cols)*w,(cell/cols)*h,2*PI*a/STEPS);}
                catch(IllegalStateException e){throw new IllegalStateException(name+" "+i+" pose "+a,e);}
            }
        }
        File file=new File("core/src/main/resources/assets/"+name+".png");
        ImageIO.write(png,"png",file);
        System.out.println(file+"  "+png.getWidth()+" × "+png.getHeight()+"  "+file.length());
    }
    public static void main(String[] args) throws Exception {
        BakeHull model=new BakeHull();
        model.bake("packs",128,112,16,18,3);
        model.bake("saddles",84,84,24,24,6);
        model.bake("hull",400,288,5,5,1);
    }
}
