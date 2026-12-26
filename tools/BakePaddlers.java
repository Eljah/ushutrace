import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/**
 * Offline cel renderer for the nine hikers. Run "java tools/BakePaddlers.java"
 * from the repository root with a JDK 17. All surfaces below are in metres.
 * The full turn is baked, so the lighting never flips when looking straight ahead.
 */
public class BakePaddlers {
    static final int COUNT=96, AA=3, N=56*AA, INK=0x28202e;
    static final int[] HAIR={0x462933,0x322633,0xbf5422,0xbd632e,0x3b2530,0x39272f,0xd69549,0x612e21,0x442b2c};
    static final int[] HAT={0xeb4934,0x385eab,0xffb728,0x71914d,0xf73c2c,0xd698cf,0x49374a,0x5175b0,0xffddaa};
    static final int[] COAT={0x15858a,0x354d79,0x853a53,0x647043,0xbf3931,0x873b70,0xe8a12a,0x265990,0x6f8541};
    static final int[] VEST={0xffc43c,0xff8036,0xff8a43,0x2cb9bd,0xffc126,0xff8531,0xef4e33,0xffc135,0xf8703d};
    static final int[] SKIN={0xf6ad74,0xe38a56,0xffbe90,0xfab684,0xe08146,0xf2a26b,0xfab47d,0xd9794c,0xffb97d};
    static final double K=.643,H=sqrt(1-K*K);
    final double[] depth=new double[N*N];
    final int[] pixel=new int[N*N];
    final BufferedImage atlas=new BufferedImage(2048,2048,BufferedImage.TYPE_INT_ARGB);
    final int PLAIN=0, BELTS=1, KNIT=2, CAP=3, BAND=4;
    int size,n;
    double scale, c,s, cp,sp,ax,ay,az,bx,by,bz,cx,cy,cz;
    int id,hat,hair,coat,vest,skin;

    static int mix(int a,int b,double f) {
        return (int)((a>>16)*(1-f)+(b>>16)*f)<<16 |
            (int)(((a>>8)&255)*(1-f)+((b>>8)&255)*f)<<8 |
            (int)((a&255)*(1-f)+(b&255)*f);
    }
    static int hi(int a){return mix(a,0xffedad,.37);}
    static int shade(int a){return mix(a,0x240f2c,.41);}

    void begin(int person,int angle,boolean face){
        Arrays.fill(depth,-5);
        id=person;hat=HAT[id];hair=HAIR[id];coat=COAT[id];vest=VEST[id];skin=SKIN[id];
        size=face?56:40;n=size*AA;
        scale=n/(face?.74:.86);
        double theta=angle*2*PI/COUNT,pitch=face?.31:0;
        c=cos(theta);s=sin(theta);
        cp=cos(pitch);sp=sin(pitch);
        // Inverse camera: world point = A*pixelX + B*pixelY + C*distance.
        ax=c; ay=s*cp; az=-s*sp;
        bx=-K*s; by=K*c*cp+H*sp; bz=-K*c*sp+H*cp;
        cx=H*s; cy=-H*c*cp+K*sp; cz=H*c*sp+K*cp;
    }
    void ell(double x,double y,double z,double a,double b,double d,int rgb){
        surface(x,y,z,a,b,d,rgb,PLAIN);
    }
    /** Solve the quadratic ray/ellipsoid intersection, retaining the nearest layer.
     * Texture coordinates remain fixed in model space, including the side buckles. */
    void surface(double x,double y,double z,double a,double b,double d,int rgb,int material){
        double u=(ax*x+ay*y+az*z)*scale+n*.5;
        double v=n*.5-(bx*x+by*y+bz*z)*scale;
        double halfW=scale*sqrt(ax*ax*a*a+ay*ay*b*b+az*az*d*d);
        double halfH=scale*sqrt(bx*bx*a*a+by*by*b*b+bz*bz*d*d);
        double ix=1/(a*a),iy=1/(b*b),iz=1/(d*d);
        double A=cx*cx*ix+cy*cy*iy+cz*cz*iz;
        for(int j=max(0,(int)(v-halfH));j<min(n,v+halfH+1);j++){
            double sy=(n*.5-j-.5)/scale;
            for(int i=max(0,(int)(u-halfW));i<min(n,u+halfW+1);i++){
                double sx=(i+.5-n*.5)/scale;
                double px=ax*sx+bx*sy-x, py=ay*sx+by*sy-y, pz=az*sx+bz*sy-z;
                double B=px*cx*ix+py*cy*iy+pz*cz*iz,C=px*px*ix+py*py*iy+pz*pz*iz-1;
                double disc=B*B-A*C;
                if(disc<0)continue;
                double r=(sqrt(disc)-B)/A;
                int index=j*n+i;
                if(r<=depth[index])continue;
                depth[index]=r;
                px+=r*cx;py+=r*cy;pz+=r*cz;
                double nx=px*ix,ny=py*iy,nz=pz*iz;
                double light=(-.49*(ax*nx+ay*ny+az*nz)+.80*(bx*nx+by*ny+bz*nz)+.35*(cx*nx+cy*ny+cz*nz))
                        /sqrt(nx*nx+ny*ny+nz*nz);
                int color=rgb;
                double lateral=abs(px), h=pz;
                if(material==BELTS){
                    boolean horizontal=abs(h+.083)<.023 || abs(h-.036)<.015;
                    boolean vertical=abs(lateral-.139-.035*h)<.020;
                    if(vertical||horizontal){
                        color=vertical?0x3a3040:INK;
                        if(horizontal&&py>0&&lateral<.043)color=abs(h+.083)<.010?0x697485:0x27283d;
                        if(vertical&&abs(h-.125)<.026)color=0xffedbe;
                    }else if(py>0&&lateral<.010)color=INK;
                    else if(py<0&&h>.057&&h<.095&&lateral<.074)color=0xfff1bd;
                    else if(lateral>.191)color=shade(vest);
                    else if(h<-.127)color=shade(vest);
                    else if(h>.118)color=hi(vest);
                } else if(material==KNIT){
                    if(h<-.025)color=shade(hat);
                    else if(h<.002)color=hi(hat);
                    else if(h<.054&&sin(atan2(px,py)*30)>.03)color=mix(color,INK,.17);
                    if(h>.07&&py>0&&lateral<.023&&h<.101)color=0xffefc8;
                } else if(material==CAP){
                    if(h<-.005)color=shade(hat);
                    else if(abs(sin(atan2(px,py)*3))<.074)color=mix(hat,INK,.28);
                    else if(lateral<.039&&h>.022&&h<.055&&py>0)color=0xfff0bd;
                } else if(material==BAND&&abs(cos(atan2(px,py)*11))<.30)color=0xffdb9b;
                color=light<-.32?mix(color,INK,.50):light<.018?shade(color):light<.28?mix(color,INK,.14):
                    light>.94?hi(color):light>.66?mix(color,0xffebaa,.13):color;
                pixel[index]=color;
            }
        }
    }

    void head(){
        int hairDark=shade(hair);
        boolean curls=id==2||id==4||id==7;
        // Scalp, nape and the anime chin. Upturned gaze keeps the eyes readable from above.
        ell(0,-.045,.018,.184,.164,.19,hairDark);
        ell(0,.022,.006,.163,.161,.177,skin);
        ell(0,.068,-.078,.131,.112,.102,skin);
        if(id==6){
            ell(0,.080,-.119,.126,.102,.078,shade(hair));
            ell(0,.102,-.135,.101,.086,.059,hair);
        }
        for(int side:new int[]{-1,1}){
            ell(.154*side,.028,-.036,.032,.043,.052,skin);
            if(id==0||id==5||id==7||id==8)ell(.168*side,.035,-.099,.015,.015,.021,0xffd065);
            double x=.066*side;
            // Raised brow, ink lash, iris, catchlight and blush.
            ell(x,.156,.045,.050,.015,.013,hairDark);
            ell(x,.165,-.010,.045,.020,.036,INK);
            ell(x,.169,-.016,.037,.021,.032,0xfff4db);
            ell(x,.181,-.010,.023,.015,.032,id==2?0x3a5949:0x4b2930);
            ell(x-.006,.196,.002,.010,.007,.011,0xfff8e5);
            ell(.093*side,.146,-.059,.031,.014,.015,0xed7657);
            if(id==3||id==8){
                for(int q=0;q<32;q++){
                    double t=q*PI/16;
                    ell(x+.058*cos(t),.199,-.007+.046*sin(t),.008,.006,.008,INK);
                }
                ell(.14*side,.125,.005,.010,.08,.008,INK);
                ell(0,.202,-.006,.014,.007,.006,INK);
            }
        }
        ell(0,.184,-.045,.013,.012,.010,hi(skin));
        if(id==4||id==7){
            ell(0,.18,-.094,.049,.015,.033,0x712c32);
            ell(0,.194,-.080,.038,.007,.012,0xffeed8);
        } else {
            for(int q=-4;q<=4;q++)
                ell(.010*q,.181,-.097+(id==5?0:.00075*q*q),.011,.013,.007,0x8d3836);
        }
        // Separate locks follow the skull. Leave an opening toward the face.
        for(int q=-6;q<=6;q++){
            double t=q*.325,r=.149+sin(q*3.51)*.008;
            double h=id==5||id==2?.139:.092;
            ell(r*sin(t),-r*cos(t)-.024,-.019+.018*cos(q*2.1),.052,.048,h,q%2==0?hair:hairDark);
        }
        for(int q=-5;q<=5;q++){
            double t=q*.25;
            ell(.154*sin(t),.135*cos(t),.102+.017*cos(2*q),.041,.026,.046,q%3==0?hair:hairDark);
        }
        if(curls){
            for(int i=0;i<30;i++){
                double t=i*2.4,a=i*.051;
                ell(.151*sin(t)*sin(a),.145*cos(t)*sin(a)-.048,.10+.126*cos(a),
                    .061,.058,.060,i%3==0?hi(hair):hair);
            }
            if(id==7)ell(0,-.118,.221,.115,.105,.085,hair);
        }
        if(id==1||id==8){
            surface(0,-.02,.116,.197,.199,.129,hat,CAP);
            ell(0,.169,.104,.176,.146,.024,shade(hat));
            ell(0,.17,.113,.172,.142,.024,hat);
            ell(0,-.022,.243,.024,.024,.013,hi(hat));
        } else if(id==5){
            ell(0,-.019,.083,.271,.254,.043,shade(hat));
            ell(0,-.019,.101,.272,.254,.048,hat);
            ell(0,-.032,.15,.195,.193,.095,shade(hat));
            ell(0,-.033,.184,.186,.186,.078,hat);
            ell(0,-.031,.215,.17,.17,.053,hi(hat));
        } else if(id==2){
            ell(0,-.013,.088,.211,.202,.046,hat);
            ell(0,.181,.104,.168,.138,.023,hat);
            ell(0,.192,.123,.14,.09,.009,hi(hat));
        } else if(id==4||id==7) {
            surface(0,-.028,.085,.213,.214,.050,hat,BAND);
            if(id==7){
                ell(.185,-.015,.137,.065,.034,.037,hat);
                ell(.217,-.035,.17,.044,.026,.030,hi(hat));
            }
        } else {
            ell(0,-.049,.138,.192,.19,.144,hat);
            surface(0,-.027,.093,.207,.213,.092,hat,KNIT);
            ell(0,-.039,.029,.202,.200,.025,shade(hat));
        }
    }

    void torso(){
        ell(0,0,-.098,.218,.169,.186,coat);
        ell(0,0,.074,.263,.175,.163,coat);
        surface(0,0,-.014,.264,.201,.262,vest,BELTS);
        // Split hood shaded inside. Padded shoulder bands and tape catches.
        ell(0,-.122,.142,.212,.137,.087,shade(coat));
        ell(0,-.121,.158,.202,.129,.084,coat);
        ell(0,-.086,.185,.157,.114,.070,shade(coat));
        for(int side:new int[]{-1,1}){
            ell(side*.143,.006,.159,.033,.152,.068,INK);
            ell(side*.144,.052,.182,.027,.052,.048,0xffedb5);
            ell(side*.143,-.092,.168,.024,.046,.051,0xfdedbe);
        }
        ell(0,.006,.207,.101,.102,.068,shade(SKIN[id]));
    }

    void write(int tile){
        boolean head=tile<9*COUNT;
        tile%=9*COUNT;
        int cols=head?36:51, ox=(tile%cols)*size,oy=(head?0:1344)+(tile/cols)*size;
        for(int y=1;y<size-1;y++)for(int x=1;x<size-1;x++){
            int r=0,g=0,b=0,a=0;
            for(int j=0;j<AA;j++)for(int i=0;i<AA;i++){
                int idx=(y*AA+j)*n+x*AA+i;
                if(depth[idx]<-1)continue;
                double neighbour=min(min(depth[idx-3],depth[idx+3]),min(depth[idx-3*n],depth[idx+3*n]));
                int color=neighbour< -1?INK:depth[idx]-neighbour>.077?mix(pixel[idx],INK,.63):pixel[idx];
                r+=color>>16;g+=(color>>8)&255;b+=color&255;a++;
            }
            if(a>0)atlas.setRGB(ox+x,oy+y,(a*255/(AA*AA))<<24|(r/a)<<16|(g/a)<<8|b/a);
        }
    }
    public static void main(String[] args)throws Exception{
        BakePaddlers bake=new BakePaddlers();
        for(int id=0;id<9;id++)for(int a=0;a<COUNT;a++){
            bake.begin(id,a,true); bake.head();bake.write(id*COUNT+a);
            bake.begin(id,a,false);bake.torso();bake.write((9+id)*COUNT+a);
        }
        ImageIO.write(bake.atlas,"png",new File("core/src/main/resources/assets/paddlers.png"));
    }
}
