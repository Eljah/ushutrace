package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;
import static ru.eljah.ushu.BankPlanting.*;
import static ru.eljah.ushu.RiverView.noise;
import static ru.eljah.ushu.BankProfile.smooth;

/** Spring scenery anchored in bank metres. The boat, water and collision solver never see it. */
final class MayBanks {
    private final RiverView v;
    private final Paint p;
    private final ShoreSurvey survey=new ShoreSurvey();
    private final BankProfile[][] bank=survey.bank;
    private final BankPlanting[][] planting=survey.planting;
    WaterFootprint water;
    private final Texture sheet;
    private final TextureRegion[] sprite=new TextureRegion[8];
    private final float[][] row={new float[55],new float[55]};
    private final float[] strip=new float[20];
    private final int[] ramp=new int[11];
    private ShaderProgram soil;
    private boolean sunny;
    private double highWater;
    // A single translucent batch in depth order, binned in quarter-metre intervals.
    private static final class Plant {
        int kind,tint,link;
        short treeCode;
        ShoreLife.Animal animal;
        double x,y,w,h,alpha,lean,shade;
    }
    private final MayTree treeMesh=new MayTree();
    private Plant[] plants=new Plant[3200];
    private final int[] list=new int[4*(RiverView.AHEAD+40)];
    private int count,first,last;

    MayBanks(RiverView view){
        v=view;p=view.p;
        sheet=new Texture(Gdx.files.internal("assets/may-banks.png"),true);
        sheet.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
        for(int i=0;i<8;i++)sprite[i]=new TextureRegion(sheet,i%4*256+5,i/4*512+7,246,498);
        for(int i=0;i<plants.length;i++)plants[i]=new Plant();
        survey();
        soil=new ShaderProgram(Gdx.files.internal("assets/banks.vert"),Gdx.files.internal("assets/banks.frag"));
        if(!soil.isCompiled()){
            Gdx.app.error("MayBanks",soil.getLog());soil.dispose();soil=null;
        }
    }
    void survey(){
        highWater=PointBar.peak(v.r);
        survey.survey(v.r,v.race.journey(),v.race.station,v.wildlife.life,v.race.gaps);
        water=survey.water;
        reserve();
    }
    int start(){return survey.start();}
    double neck(double s){return survey.neck(s);}
    int follow(double s){
        int shift=survey.follow(v.r,s,v.wildlife.life,v.race.gaps);
        if(shift!=0)reserve();
        return shift;
    }
    private void reserve(){
        if(survey.sites+512>plants.length){
            Plant[] pool=new Plant[survey.sites+1024];
            System.arraycopy(plants,0,pool,0,plants.length);
            plants=pool;
        }
    }
    void dispose(){sheet.dispose();if(soil!=null)soil.dispose();}

    void frame(double sn,double cs){
        v.window.scan(bank,survey.from,start(),v.b.x,v.b.y,sn,cs,v.camera,v.zoom,p.w,p.h,v.base,v.lens,v.pitch);
    }
    BankProfile profile(int side,int station){return bank[side][station-survey.from];}

    boolean buried(int side,int station){
        return !planting[side][station-survey.from].edge[0];
    }

    double toe(int side,int station){
        return profile(side,station).toe;
    }

    /** Distant backdrop. All terrain and water are painted over it. */
    private void horizon(){
        double horizon=v.base+v.zoom*8.2;
        horizon+=(p.h*.73-horizon)*v.panorama;
        int fog=v.weather.horizon;
        p.rect(0,0,p.w,p.h,mix(0x66513d,0x494632,v.panorama),1);
        if(horizon>p.h+3*v.zoom)return;
        int sky=sunny?0xa2c7d9:mix(fog,0x687f90,.43);
        float air=pack(fog,1),blue=pack(sky,1);
        p.gradient(0,horizon,p.w,horizon,p.w,p.h,0,p.h,air,air,blue,blue);
        double left=openSky(0),right=openSky(1);
        for(int row=0;row<3;row++){
            int rings=132-row*16;
            double width=v.zoom*(.75+row*.16);
            double offset=v.yaw*rings/(2*Math.PI);
            int extent=(int)ceil(p.w*.5/width)+3;
            for(int j=-extent;j<=extent;j++){
                int cell=(int)floor(offset)+j;
                int seed=((cell%rings+rings)%rings)*629+row*113;
                int kind=noise(seed)<.57?PINE:SPRUCE;
                double h=v.zoom*(2.6+1.90*noise(seed+2)+.33*row);
                double x=p.w*.5+(cell-offset+noise(seed+4)*.42)*width;
                double meadow=left+(right-left)*smooth(.37,.63,x/p.w);
                h*=1-meadow*(.35+.27*row);
                double y=horizon+v.zoom*(.51-row*.86+.37*noise(seed+3));
                p.image(sprite[kind],x-h*.34,y,h*.68,h,0x989b88,(.69+.15*row)*(1-meadow*.65));
            }
            if(row<2){
                float low=pack(fog,row==0?.61:.39),high=pack(fog,0);
                p.gradient(0,horizon-1.45*v.zoom,p.w,horizon-1.45*v.zoom,p.w,p.h,0,p.h,low,low,high,high);
            }
        }
        if(v.panorama>0)distantForest(horizon);
    }

    // In the wide view a straight reach can expose the end of the
    // 21 m forest skirt. Continue it behind the surveyed ground and water.
    private void distantForest(double horizon){
        double y=horizon,h=v.zoom*6;
        for(int row=0;y+h>0&&row<16;row++){
            double step=h*.26,offset=v.yaw*180/(2*PI);
            int count=(int)ceil(.5*p.w/step)+2;
            for(int j=-count;j<=count;j++){
                int cell=(int)floor(offset)+j;
                int id=(cell%180+180)%180*5687+row*911;
                int kind=noise(id)<.57?PINE:noise(id+1)<.62?SPRUCE:BIRCH;
                double x=.5*p.w+(cell-offset+.7*noise(id+8))*step;
                double size=h*(.72+.54*noise(id+4));
                int tint=mix(sunny?0x9ba58b:0x809098,0x635c4d,smooth(0,7,row));
                p.image(sprite[kind],x-.26*size,y-h*(.48+.27*noise(id+7)),size*.54,size,tint,v.panorama);
            }
            y-=h*.38;h*=1.24;
        }
    }

    private double openSky(int side){
        double open=0;
        for(int s=8;s<=88;s+=8)open+=profile(side,min(start()+SceneWindow.END-SceneWindow.START,(int)v.race.station+s)).meadow;
        return open/11;
    }

    void ground(int foot,int top){
        sunny=v.weather==Weather.SUN;
        first=foot-survey.from;
        last=top-survey.from;
        horizon();
        count=0;
        for(int i=0;i<list.length;i++)list[i]=-1;
        if(soil!=null)p.batch.setShader(soil);
        // Where the two 21 m forest skirts overlap, lay down distant
        // soil first. Both waterlines must keep their own wet margin.
        int passes=survey.splitBank?2:1;
        for(int pass=0;pass<passes;pass++)for(int index=0;index<2;index++){
            int begin=passes==2&&pass==0?40:0,end=pass==0?50:40;
            BankProfile[] side=bank[index];
            boolean connected=false;
            for(int s=foot;s<top;s++){
                if(!v.window.bank(index,s)){connected=false;continue;}
                int t=(s-foot)&1;
                float[] a=row[t],b=row[1-t];
                if(!connected)project(a,side[s-survey.from],s);
                project(b,side[s+1-survey.from],s+1);
                connected=true;
                for(int i=begin;i<end;i+=5){
                    if((a[i]<0&&a[i+5]<0&&b[i]<0&&b[i+5]<0)||
                        (a[i]>p.w&&a[i+5]>p.w&&b[i]>p.w&&b[i+5]>p.w)||
                        (a[i+1]<0&&a[i+6]<0&&b[i+1]<0&&b[i+6]<0)||
                        (a[i+1]>p.h&&a[i+6]>p.h&&b[i+1]>p.h&&b[i+6]>p.h))continue;
                    System.arraycopy(a,i,strip,0,10);
                    System.arraycopy(b,i+5,strip,10,5);
                    System.arraycopy(b,i,strip,15,5);
                    p.batch.draw(p.white,strip,0,20,p.indices,0,6);
                }
            }
        }
        if(soil!=null)p.batch.setShader(null);
        for(int i=first;i<last;i++){
            BankProfile a=bank[1][i];
            if(a.dune>.8&&v.window.bank(1,a.station))scarp(a);
        }
        ShoreLife life=v.wildlife.life;
        life.advance(v.r,v.b,v.now);
        // A flying raven can stay in the frustum after its launch site has gone.
        int s0=(int)v.b.station;
        for(int s=s0-43;s<=s0+43;s++){
            ShoreLife.Animal a=life.at(s);
            if(a!=null&&a.tree==null&&a.opacity>0)putAnimal(a);
        }
        for(int i=first;i<last;i++)for(int side=0;side<2;side++){
            BankPlanting patch=planting[side][i];
            if(patch.island!=null)for(Site site:patch.island)put(bank[side][i],site,null,true);
            if(!v.window.bank(side,i+survey.from))continue;
            int station=i+survey.from;
            ShoreLife.Animal a=life.at(station);
            if(a!=null&&(a.tree==null||a.side!=bank[side][i].side||!a.inSight(v.r,v.b)))a=null;
            for(int j=0;j<patch.sites.size();j++)put(bank[side][i],patch.sites.get(j),a,false);
        }
    }

    private void project(float[] q,BankProfile a,int s){
        double light=sunny?.27+.57*a.light+.08*a.side:.24+.24*a.light;
        int sand=mix(0x705240,0xecbe81,light);
        int cap=mix(0x443b31,0x867447,light);
        int leaf=mix(0x5b4b37,0xb79855,light);
        ramp[0]=0x423327;
        ramp[1]=mix(0x695343,0xb38358,light);
        ramp[2]=mix(ramp[1],sand,.59);
        ramp[3]=mix(sand,0xa66030,.45*a.steep);
        ramp[4]=mix(sand,0xa76131,.18*a.steep);
        ramp[5]=mix(ramp[4],0x412d23,.11+.81*a.steep);
        ramp[6]=mix(leaf,cap,.72*a.steep);
        ramp[7]=mix(leaf,0x6b653c,.43*a.marsh);
        ramp[8]=mix(0x564434,leaf,.39);
        ramp[9]=mix(0x4b4134,0x384034,a.wood);
        ramp[10]=0x66513d;
        if(a.meadow>0){
            int dryGrass=mix(0x91805a,0xd2b674,light);
            for(int i=5;i<=10;i++)
                ramp[i]=mix(ramp[i],dryGrass,a.meadow*(i<7?.46:.88));
        }
        // A low ochre fringe, damp apricot sand, then a pale backshore.
        // Keep the canopy's dappled lighting out of this open patch.
        double bar=a.sandCover()*(1-a.dune);
        if(bar>0){
            double sky=sunny?.83+.17*a.light:v.weather==Weather.RAIN?0:.35;
            int wet=mix(0x89684d,0xd5ad76,sky),dry=mix(0xa08b72,0xf6dfb8,sky);
            ramp[0]=mix(ramp[0],wet,bar);
            ramp[1]=mix(ramp[1],mix(wet,dry,.49),bar);
            ramp[2]=mix(ramp[2],mix(wet,dry,.89),bar);
            ramp[3]=mix(ramp[3],dry,bar);
            ramp[4]=mix(ramp[4],mix(dry,leaf,.27),bar);
            ramp[5]=mix(ramp[5],mix(dry,leaf,.43),bar);
        }
        if(a.dune>0){
            double sky=sunny?.55+.42*light:v.weather==Weather.RAIN?.10:.30;
            int dry=mix(0x95836f,0xfae5b9,sky),wet=mix(0x665140,0xc3976b,sky);
            for(int i=1;i<=4;i++)ramp[i]=mix(ramp[i],mix(wet,dry,i*.11),a.dune);
            ramp[5]=mix(ramp[5],dry,a.dune);
            ramp[6]=mix(ramp[6],mix(dry,0xb18d61,.16),a.dune);
            ramp[7]=mix(ramp[7],mix(dry,0x684431,.46-.34*a.light),a.dune);
            ramp[8]=mix(ramp[8],0x38251e,a.dune);
            ramp[9]=mix(ramp[9],mix(0x494034,0x797040,light),a.dune);
        }
        for(int i=0;i<11;i++){
            double d=a.dist[i],z=a.height[i],e=a.east+a.de*d,n=a.north+a.dn*d;
            int k=i*5;
            q[k]=(float)v.x(e,n,z);q[k+1]=(float)v.y(e,n,z);
            // The soil shader draws opaque geometry and reads the unused alpha
            // channel as a material weight. Keep the no-shader fallback opaque.
            boolean slip=soil!=null&&i<=8&&a.dune>0;
            double material=slip?min(1,(a.dist[8]-d)/32):i<=5?1-bar:1;
            q[k+2]=pack(ramp[i],soil!=null?material:1);
            // Only right banks have dune sections. The vertex shader
            // decodes the tag before interpolation across the rim.
            q[k+3]=(float)(d*a.side+(slip?100:0));
            q[k+4]=s;
        }
    }

    // Roots and a few bleached stems on the dry slope. Both ends rest
    // on the sampled profile, well above the navigable part of the river.
    private void scarp(BankProfile a){
        int seed=a.seed+417;
        boolean trunk=noise(seed)<.074;
        if(!trunk&&noise(seed)>.48)return;
        double back=a.dist[8]-.1;
        double e=a.east+a.de*back,n=a.north+a.dn*back,z=a.elevation(back);
        double x=v.x(e,n,z),y=v.y(e,n,z),k=v.k(e,n,z);
        double length=trunk?min(back*.68,3.1+6.9*noise(seed+53)):.4+1.86*noise(seed+94);
        if(y< -length*k||x< -length*k||x>p.w+length*k||y>p.h+length*k)return;
        double drift=(noise(seed+70)-.5)*.85;
        double fade=smooth(.80,1,a.dune);
        for(int i=1;i<=4;i++){
            double f=i*.25,along=length*f*(drift+.076*(noise(seed+i)-.5));
            double d=back-length*f;
            e=a.east+a.de*d-a.dn*along;
            n=a.north+a.dn*d+a.de*along;
            z=a.elevation(d);
            double u=v.x(e,n,z),w=v.y(e,n,z);
            double width=k*(trunk?.32-.16*f:.113-.07*f);
            p.line(x+.14*k,y-.08*k,u+.14*k,w-.08*k,width*1.6,0x392717,.28*fade);
            p.line(x,y,u,w,width,trunk?0x4d392f:0x30251d,.91*fade);
            if(trunk)p.line(x,y+.04*k,u,w+.04*k,width*.52,0xb3a08a,.94*fade);
            if(i<4&&noise(seed+19*i)<(trunk?.28:.6)){
                double dx=u-x,dy=w-y,side=noise(seed-i)<.5?-1:1;
                p.line(u,w,u+.38*dx-side*.24*dy,w+.38*dy+side*.24*dx,width*.46,0x443328,.77*fade);
            }
            x=u;y=w;
        }
    }

    // A raised bank can project over another arm of the river. Use the same
    // dry footing for roots and paws, keeping the surveyed position intact.
    private double dryFoot(double e,double n,double z){
        double low=0,high=z;
        for(int i=0;i<7;i++){
            double mid=(low+high)*.5;
            if(v.waterOnScreen.covers(v.x(e,n,mid),v.y(e,n,mid)))high=mid;
            else low=mid;
        }
        return low;
    }
    private void putAnimal(ShoreLife.Animal a){
        double depth=v.forward(a.x,a.y);
        if(depth< -10||depth>34)return;
        double k=v.k(a.x,a.y,a.height),x=v.x(a.x,a.y,a.height),y=v.y(a.x,a.y,a.height);
        if(k<6||x< -k||x>p.w+k||y< -k||y>p.h+k||!a.inSight(v.r,v.b))return;
        if(!a.flying()&&!a.diving()&&v.waterOnScreen.covers(x,y)){
            double dry=dryFoot(a.x,a.y,a.height);
            x=v.x(a.x,a.y,dry);y=v.y(a.x,a.y,dry);k=v.k(a.x,a.y,dry);
            if(v.waterOnScreen.covers(x,y))return;
        }
        if(plants[count]==null)plants[count]=new Plant();
        Plant t=plants[count];
        t.animal=a;t.x=x;t.y=y;t.h=k;t.shade=0;
        t.alpha=a.opacity*smooth(-10,-8,depth)*(1-smooth(24,34,depth));
        int slot=max(0,min(list.length-1,(int)(depth*4)+64));
        t.link=list[slot];list[slot]=count++;
    }

    private void put(BankProfile a,Site site,ShoreLife.Animal animal,boolean island){
        int seed=site.seed,kind=site.kind;
        double e=site.e,n=site.n,z=site.z,dist=site.dist,metres=site.metres;
        double depth=v.forward(e,n);
        boolean tree=kind<=ALDER;
        double behind=11+v.panorama*(a.dune>0?23:2);
        if(depth< -behind||!tree&&depth>68)return;
        double k=v.k(e,n,z),h=k*metres;
        double y=v.y(e,n,z),w=h*site.aspect;
        if(y+h<0||h<2||kind!=ROOTS&&y>p.h)return;
        double x=p.w*.5+(v.lateral(e,n)-v.camera)*k;
        if(kind==ROOTS){
            y-=.73*h;w*=1.04;
            x-=a.side*w*.24;
        }
        if(x+w<0||x-w>p.w||y+h<0||y>p.h||h<2)return;
        // Only the apparent foot height is shortened.
        // Only validated trees on the inundated flood fringe may stand
        // in the water. All other plant roots must still project onto land.
        boolean flooded=tree&&dist<0&&a.flood>0;
        if(!island&&!flooded&&x>=0&&x<=p.w&&y>=0&&v.waterOnScreen.covers(x,y)){
            if(z<=0)return;
            double dry=dryFoot(e,n,z);
            x=v.x(e,n,dry);y=v.y(e,n,dry);
            if(v.waterOnScreen.covers(x,y))return;
        }
        double alpha=tree?1:1-smooth(43,68,depth);
        if(tree){
            double gap=(abs(x-p.w*.5+v.panorama*v.camera*v.zoom)-w*.33)/p.h;
            // The canopy stays in front. Thin only the trees across the line of sight.
            alpha=.17+.83*smooth(.045,.285,gap+max(0,depth-7)*.008);
            double across=(1-smooth(-.04,.04,(y-v.base)/p.h))*smooth(-.25,-.17,(y+h-v.base)/p.h);
            alpha*=1-.38*across*(1-smooth(.06,.24,gap));
            if(animal!=null&&animal.tree==site)alpha=max(.66,alpha);
        }
        Fleet fleet=v.race.fleet;
        if(fleet!=null&&(fleet.ashore(v.race.slot)||fleet.moored(v.race.slot))&&depth<5){
            double inland=v.lateral(e,n)*sin(v.b.yaw-v.yaw);
            if(inland>-.45&&inland<12)alpha*=.12+.88*smooth(4,8,-depth);
        }
        alpha*=smooth(-behind,3-behind,depth);
        if(alpha<.01)return;
        if(kind!=ROOTS){
            double shade=tree?.21:.11;
            if(y>0&&x>=0&&x<=p.w){
                p.oval(x-w*.08,y,w*shade,w*shade*.39,0x2b211d,.42*alpha);
                if(tree&&sunny)p.line(x,y,x-w*.52,y-h*.095,w*.096,0x282122,.24*alpha);
            }
        }
        if(plants[count]==null)plants[count]=new Plant();
        Plant obj=plants[count];obj.kind=kind;
        if(tree)obj.treeCode=site.treeCode();
        obj.animal=animal!=null&&animal.tree==site?animal:null;
        int direction=site.direction;
        // Anchor at the opaque foot in the 246 x 498 crop. The trunks
        // in the birch and alder tiles are left of the tile midpoint.
        double pivot=kind==BIRCH||kind==ALDER?.45:kind==STEMS?.225:kind==WILLOW?.41:.5;
        double foot=tree?2./498:kind==ROOTS?0:.035;
        obj.x=x-direction*w*pivot;obj.y=y-h*foot;
        obj.w=w*direction;obj.h=h;obj.alpha=alpha;obj.tint=sunny?site.sunTint:site.cloudTint;
        obj.lean=kind==ROOTS?0:h*(site.lean+sin(v.now*1.1+seed)*.007);
        obj.x-=obj.lean*foot;
        obj.shade=dist<.37&&kind!=ROOTS?-a.side:0;
        int slot=max(0,min(list.length-1,(int)(depth*4)+64));
        obj.link=list[slot];list[slot]=count++;
    }

    /** Small scallops of wet sand and mud break up the surveyed waterline.
     *  Subdivide the same one-metre segments as the water, in their local normals. */
    private void fringe(int index){
        BankProfile[] side=bank[index];
        BankPlanting[] patches=planting[index];
        int line=0;
        boolean connected=false;
        for(int s=first;s<last;s++){
            BankProfile a=side[s],b=side[s+1];
            // Keep the one-metre terrain mesh in the distance. Subpixel
            // mud scallops and individual grains only add shimmer there.
            if(!v.window.bank(index,s+survey.from)||v.forward(a.east,a.north)>56){connected=false;continue;}
            if(a.bar>.26){
                if(a.geo!=null&&a.geo.onIlet(a.station)){
                    // Strand reeds on the emerged backshore, independent
                    // of the Yushut stage or where the player launched.
                    double toe=.5*(a.toe+b.toe),rise=.5*(a.rise+b.rise)-toe;
                    wrack(a,b,patches[s],toe+.83*rise,a.seed+1701);
                    wrack(a,b,patches[s],toe+.43*rise,a.seed+3503);
                }else{
                    wrack(a,b,patches[s],highWater,a.seed+1701);
                    wrack(a,b,patches[s],PointBar.stage(highWater,20),a.seed+3503);
                }
            }
            for(int j=0;j<(s==last-1?STEPS+1:STEPS);j++){
                if(!patches[s].edge[j]){connected=false;continue;}
                int seed=a.seed+j*193;
                double f=(double)j/STEPS;
                double e=a.east+(b.east-a.east)*f,n=a.north+(b.north-a.north)*f;
                double de=a.de+(b.de-a.de)*f,dn=a.dn+(b.dn-a.dn)*f;
                double notch=noise(seed+3738);
                double fade=1-smooth(.12,.69,a.bar+(b.bar-a.bar)*f);
                if(a.toe>0||b.toe>0)fade*=1-smooth(0,.035,a.toe+(b.toe-a.toe)*f);
                // Do not run the old mud rim across the exposed sand cells.
                if(fade==0){connected=false;continue;}
                double d=(.05+.25*notch)*fade;
                double x=v.x(e-de*d,n-dn*d,0),y=v.y(e-de*d,n-dn*d,0);
                double light=(sunny?.27+.36*a.light+.08*a.side:.24)+.34*noise(seed+3774);
                int clay=mix(0x413227,0xb78c60,light-.23*a.marsh);
                float[] q=row[line],r=row[1-line];
                double shadow=d+.13+noise(seed+235)*.26;
                q[0]=(float)v.x(e-de*shadow,n-dn*shadow,0);
                q[1]=(float)v.y(e-de*shadow,n-dn*shadow,0);
                q[2]=pack(0x1b1b1a,0);
                q[3]=(float)x;q[4]=(float)y;q[5]=pack(0x271f1d,.8*fade);
                double z=(.016+.054*noise(seed+211))*fade;
                q[6]=(float)v.x(e-de*d*.72,n-dn*d*.72,z);
                q[7]=(float)v.y(e-de*d*.72,n-dn*d*.72,z);
                q[8]=pack(clay,.99*fade);
                double apron=.09+.17*noise(seed+821);
                z=a.elevation(apron)*(1-f)+b.elevation(apron)*f;
                q[9]=(float)v.x(e+de*apron,n+dn*apron,z);
                q[10]=(float)v.y(e+de*apron,n+dn*apron,z);
                q[11]=pack(clay,0);
                line=1-line;
                if(!connected){connected=true;continue;}
                if(max(x,r[3])< -22||min(x,r[3])>p.w+22||max(y,r[4])< -16)continue;
                for(int i=0;i<9;i+=3)p.gradient(
                    r[i],r[i+1],q[i],q[i+1],q[i+3],q[i+4],r[i+3],r[i+4],
                    r[i+2],q[i+2],q[i+5],r[i+5]);
                if(notch<.6||fade<.5)continue;
                double k=v.k(e,n,0),w=k*(.046+.091*noise(seed+64)),h=w*(.39+.48*noise(seed+78));
                p.quad(x-w,y,x+w,y-h*.22,x+.64*w,y+h,x-w*.62,y+h*.79,0x301f16,.87);
                p.quad(x-w*.62,y+h*.79,x+.64*w,y+h,x+w*.28,y+1.42*h,x-w*.48,y+1.26*h,clay,.94);
                if(notch>.919){
                    double dx=-a.side*k*(.18+.28*noise(seed+31)),dy=k*(.09+.17*noise(seed+47));
                    p.line(x,y+h,x+dx,y+h+dy,k*.028,0x452f1e,.94);
                    p.line(x+dx*.61,y+h+dy*.61,x+dx*.89,y+h+dy*1.6,k*.019,0xa37649,.87);
                }
            }
        }
    }

    /** A broken windrow of bleached reed, twigs and old leaves left at two
     * stages of the recession. Locate it by height on the actual sand slope. */
    private void wrack(BankProfile a,BankProfile b,BankPlanting patch,double level,int id){
        if(noise(id)<.21)return;
        for(int j=0;j<STEPS;j++){
            int seed=id+359*j;
            if(!patch.edge[j]||noise(seed+5)<.28)continue;
            double t=(j+noise(seed+2))/STEPS;
            double ledge=a.ledge+t*(b.ledge-a.ledge),toe=a.toe+t*(b.toe-a.toe);
            double top=a.rise+t*(b.rise-a.rise);
            double d=ledge*(level-toe)/(top-toe)+.41*(noise(seed+9)-.5);
            if(d<.22||d>ledge)continue;
            double de=a.de+t*(b.de-a.de),dn=a.dn+t*(b.dn-a.dn);
            double e=a.east+t*(b.east-a.east)+de*d;
            double n=a.north+t*(b.north-a.north)+dn*d;
            double z=(1-t)*a.elevation(d)+t*b.elevation(d);
            double x=v.x(e,n,z),y=v.y(e,n,z),k=v.k(e,n,z);
            if(x< -k||x>p.w+k||y< -k||y>p.h+k||v.waterOnScreen.covers(x,y))continue;
            double opacity=smooth(.26,.62,a.bar)*smooth(9,24,k);
            if(opacity<=0)continue;
            double length=.08+.51*pow(noise(seed+1),2),across=.23*(noise(seed+3)-.5);
            double u=v.x(e-a.side*dn*length+de*across,n+a.side*de*length+dn*across,z);
            double w=v.y(e-a.side*dn*length+de*across,n+a.side*de*length+dn*across,z);
            p.line(x,y,u,w,k*.054,0x583924,.76*opacity);
            p.line(x,y+k*.019,u,w+k*.019,k*.023,noise(seed+7)<.4?0xf0c588:0x946037,opacity);
            if(length>.43)p.line((x+u)*.5,(y+w)*.5,u-k*.06,w+k*.07,k*.024,0x6c432b,opacity);
            p.oval(x+k*.067,y-k*.034,k*.049,k*.021,0x6b3a23,.67*opacity);
            p.oval(x-k*.11,y+k*.07,k*.031,k*.019,0xb26a39,.85*opacity);
        }
    }

    void shoreline(){
        for(int i=0;i<2;i++)fringe(i);
        // Flatten the translucent silhouettes at the foot of the plants onto the water.
        for(int i=0;i<count;i++){
            Plant t=plants[i];
            if(t.shade==0)continue;
            double reach=min(t.h*.64,v.zoom*.98);
            billboard(t,t.y,-reach*.45,reach*t.shade*.73,pack(0x231e1c,t.alpha*(sunny?.55:.34)));
        }
    }
    void canopy(){
        v.wildlife.beginShore();
        for(int bucket=list.length-1;bucket>=0;bucket--)for(int i=list[bucket];i>=0;i=plants[i].link){
            Plant t=plants[i];
            if(t.animal!=null&&t.animal.tree==null){
                v.wildlife.shore(t.animal,t.x,t.y,t.h,t.alpha);
                continue;
            }
            double alpha=t.alpha*v.wildlife.cover(t.x,t.y,t.w,t.h,t.lean,t.kind<=ALDER);
            billboard(t,t.y,t.h,t.lean,pack(t.tint,alpha));
            if(t.animal!=null){
                // The bird's claws follow the parent trunk, including its sway.
                double height=t.animal.perch(v.now),k=v.k(t.animal.x,t.animal.y,t.animal.height);
                double pivot=t.kind==BIRCH||t.kind==ALDER?.45:.5;
                double depth=v.forward(t.animal.e,t.animal.n);
                if(k>6&&depth<34)v.wildlife.shore(t.animal,t.x+t.w*pivot+t.lean*height,
                    t.y+t.h*height,k,smooth(-10,-8,depth)*(1-smooth(24,34,depth)));
            }
            // Fine twigs become subpixel at survey zoom. Retain their coverage as they recede.
            if(t.h<148&&(t.kind==WILLOW||t.kind==STEMS)){
                billboard(t,t.y,t.h,t.lean,pack(t.tint,alpha*.89*(1-smooth(60,148,t.h))));
            }
        }
    }
    // Four-point UV crops from the May sheet: base of a single twig, tip,
    // then its opposite edge. Avoid repeating a miniature upright tree.
    private static final int[][] SPRAY={
        {140,84,155,145,248,113,237,36},   // Pine fan
        {375,144,380,184,295,292,285,206}, // Hanging spruce bough
        {634,98,670,157,763,98,726,5},     // Birch shoots
        {886,79,921,138,1022,70,965,3},    // Alder buds
        {389,658,439,712,507,635,445,536}  // Willow
    };
    void spray(int species,double x,double y,double dx,double dy,double width,float tint){
        int[] uv=SPRAY[species];
        double norm=width*.5/sqrt(dx*dx+dy*dy+1e-8);
        double nx=dy*norm,ny=-dx*norm;
        corner(0,x-nx*.31,y-ny*.31,tint,uv[0]/1024f,uv[1]/1024f);
        corner(5,x+nx*.31,y+ny*.31,tint,uv[2]/1024f,uv[3]/1024f);
        corner(10,x+dx+nx,y+dy+ny,tint,uv[4]/1024f,uv[5]/1024f);
        corner(15,x+dx-nx,y+dy-ny,tint,uv[6]/1024f,uv[7]/1024f);
        p.batch.draw(sheet,strip,0,20,p.indices,0,6);
    }
    private void billboard(Plant t,double y,double h,double lean,float c){
        if(t.kind<=ALDER&&h>MayTree.DISTANT){
            treeMesh.build(t.kind,t.treeCode,t.x,y,t.w,h,lean,c);
            int first=treeMesh.firstIndex();
            p.batch.draw(sheet,treeMesh.vertices,0,treeMesh.vertexFloats(),
                treeMesh.indices,first,treeMesh.indices.length-first);
            return;
        }
        TextureRegion tile=sprite[t.kind];
        corner(0,t.x,y,c,tile.getU(),tile.getV2());
        corner(5,t.x+t.w,y,c,tile.getU2(),tile.getV2());
        corner(10,t.x+t.w+lean,y+h,c,tile.getU2(),tile.getV());
        corner(15,t.x+lean,y+h,c,tile.getU(),tile.getV());
        p.batch.draw(sheet,strip,0,20,p.indices,0,6);
    }
    private void corner(int i,double x,double y,float color,float u,float v){
        strip[i]=(float)x;strip[i+1]=(float)y;strip[i+2]=color;strip[i+3]=u;strip[i+4]=v;
    }
}
