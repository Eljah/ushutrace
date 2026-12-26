import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/**
 * Offline turntable for the inflatable catamaran. Pure JDK 17, run from the repo root.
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
                soft(x,f,.45,.49,.48,.092,.38,0x53333b);
                soft(x,f,.486,.466,.45,.065,.44,0xba5233);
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
    void pack(int index){
        // Backpacks lie flat. The bases of the tie-downs return to the two side rails.
        int body=new int[]{0x497bb9,0x20887a,0xb55432}[index];
        int trim=new int[]{0x274977,0x194758,0x703235}[index];
        int panel=new int[]{0x85b2db,0x56ba99,0xe28b4a}[index];
        int roll=new int[]{0xffba39,0xb5cbb8,0x72aeb1}[index];
        soft(0,-.03,.415,.98,1.025,.15,.34,SHADOW);
        soft(0,-.055,.551,.74,.92,.383,.37,trim);
        soft(0,-.048,.623,.728,.908,.357,.39,body);
        for(int side:new int[]{-1,1}){
            double x=.373*side;
            soft(x,-.092,.54,.22,.601,.27,.5,trim);
            soft(x,-.073,.6,.206,.539,.199,.49,body);
            soft(x,.082,.655,.195,.212,.103,.52,panel);
            soft(x,-.195,.683,.217,.04,.029,.38,BLACK);
        }
        soft(0,-.115,.768,.52,.544,.176,.42,trim);
        soft(0,-.118,.794,.492,.512,.166,.49,body);
        soft(0,.079,.856,.48,.144,.081,.37,panel);
        soft(0,-.373,.755,.56,.173,.114,.4,panel);
        // A waterproof roll, with separate foam and shell layers visible at each end.
        pipe(-.492,.322,.752,.492,.322,.752,.142,trim);
        pipe(-.489,.322,.752,.489,.322,.752,.156,roll);
        for(int i:new int[]{-1,1}){
            for(int j=0;j<5;j++){
                double u=.492+j*.004;
                pipe(i*u,.322,.752,i*(u+.004),.322,.752,.138-.026*j,
                    j%2==0?roll:tint(roll,BLACK,.62));
            }
        }
        // Sewn top straps and webbing, including buckles and adjustment tabs.
        for(int s:new int[]{-1,1}){
            double x=s*.16;
            soft(x,-.175,.868,.047,.467,.033,.3,BLACK);
            soft(x,-.126,.89,.076,.076,.027,.26,LIGHT);
            soft(x,-.126,.908,.048,.039,.018,.2,BLACK);
            soft(x,-.23,.884,.038,.112,.014,.38,trim);
            double u=s*.283;
            pipe(u-.026,.322,.752,u+.026,.322,.752,.164,BLACK);
            pipe(u-.006,.322,.752,u+.006,.322,.752,.166,0xd3a956);
        }
        soft(0,-.007,.881,.116,.092,.022,.26,0xffd186);
        pipe(-.03,-.018,.899,0,.019,.899,.01,trim);
        pipe(.03,-.018,.899,0,.019,.899,.01,trim);
        // Lashings pulled over both shoulders of the load, not hovering above it.
        for(int s:new int[]{-1,1}){
            double y=s*.238,z=s>0?.914:.886;
            int rope=s>0?0xffbb47:0xf7cf88;
            pipe(-.296,y,z,.296,y,z,.016,rope);
            for(int k:new int[]{-1,1}){
                pipe(k*.296,y,z,k*.462,y,.713,.016,rope);
                pipe(k*.462,y,.713,k*.58,y,.443,.016,rope);
                soft(k*.573,y,.442,.069,.085,.066,.45,RUBBER);
            }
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
    void bake(boolean cargo) throws Exception {
        int w=cargo?128:400,h=cargo?112:288,cols=cargo?16:5,rows=cargo?18:5;
        width=w*AA;height=h*AA;scale=AA*(cargo?78:72);z0=cargo?.64:.28;
        depth=new double[width*height]; color=new int[width*height];
        BufferedImage png=new BufferedImage(w*cols,h*rows,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<(cargo?3:1);i++){
            mesh.clear();
            if(cargo)pack(i);else bareFrame();
            for(int a=0;a<(cargo?STEPS:STEPS/4+1);a++){
                int cell=a+i*STEPS;
                paint(png,(cell%cols)*w,(cell/cols)*h,2*PI*a/STEPS);
            }
        }
        File file=new File("core/src/main/resources/assets/"+(cargo?"packs":"hull")+".png");
        ImageIO.write(png,"png",file);
        System.out.println(file+"  "+png.getWidth()+" × "+png.getHeight()+"  "+file.length());
    }
    public static void main(String[] args) throws Exception {
        BakeHull model=new BakeHull(); model.bake(false);model.bake(true);
    }
}
