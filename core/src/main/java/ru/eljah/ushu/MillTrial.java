package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;

/** The last 100 m. Steering uses the ordinary paddles, current and local drift.
 * No scripted impulse is applied at the sill. Distances are in metres. */
final class MillTrial {
    // Snapshot of the mill row in the hydro atlas. MillTrialTest checks the CSV
    // parameters and the chainage of the snapped cell against the generated atlas.
    static final int CREST=121105, ORIGIN=CREST-65, LENGTH=100;
    static final double SLOT=.42, WIDTH=5.5, DIAMETER=.33;
    static final double MAX_YAW=25*Math.PI/180;
    final double s,left,right,radius=DIAMETER*.5;
    final double[] piles=new double[3];
    final Flow f;
    private final double east,north,cosine,sine;
    private final double[] across=new double[4],along=new double[4];
    boolean passed,failed,cleared;
    String reason="";
    double contact=Double.NaN;

    MillTrial(Flow f){this(f,false);}
    MillTrial(Flow f,boolean continuous){
        this.f=f;
        if(!continuous&&f.origin()!=ORIGIN)throw new IllegalArgumentException("Wrong mill reach");
        s=CREST-f.origin();
        double bank=f.left(s),w=f.width(s);
        left=bank+w*SLOT-.5*WIDTH;
        right=left+WIDTH;
        piles[0]=bank+.74*w;piles[1]=bank+.81*w;piles[2]=bank+.89*w;
        east=f.east(0,s);north=f.north(0,s);
        cosine=cos(f.direction(s));sine=sin(f.direction(s));
    }

    // Depart from the starboard side. Drifting passively from midstream would
    // otherwise carry both floats through the slot on the current survey.
    void launch(Boat b){
        double d=.27*f.width(0)+f.center(0);
        b.x=f.east(d,0);b.y=f.north(d,0);
        f.locate(0);
        b.vx=f.vx(b.x,b.y);b.vy=f.vy(b.x,b.y);
    }

    double aim(double station,double look){
        double centre=f.center(station+look);
        double ahead=s-station;
        if(ahead>=36||ahead<=-5)return centre;
        double t=min(1,min((36-ahead)/15,(ahead+5)/7));
        return centre+t*((left+right)*.5-f.center(s));
    }

    void fail(String message){
        if(!passed&&!failed){
            failed=true;
            reason=message;
        }
    }

    // Clip the four sides of the rolled/pitched 4.8 x 2.4 m frame against
    // the crest strip. Test the protruding cylindrical piles first.
    private void collide(Boat b){
        for(int i=0;i<4;i++){
            double a=i<2?-1.2:1.2,d=i==0||i==3?-2.4:2.4;
            double x=b.worldX(a,d,.14)-east,y=b.worldY(a,d,.14)-north;
            across[i]=x*cosine-y*sine;
            along[i]=x*sine+y*cosine;
        }
        for(double pile:piles){
            boolean inside=true;
            for(int i=0;i<4;i++){
                int j=(i+1)%4;
                double x=across[i]-pile,y=along[i],dx=across[j]-across[i],dy=along[j]-along[i];
                if(x*dy-y*dx>0)inside=false;
                double u=min(1,max(0,-(x*dx+y*dy)/max(.000001,dx*dx+dy*dy)));
                x+=u*dx;y+=u*dy;
                if(x*x+y*y<=radius*radius){
                    contact=pile;
                    fail("Задели сваю");
                    return;
                }
            }
            if(inside){contact=pile;fail("Задели сваю");return;}
        }
        for(int i=0;i<4;i++){
            int j=(i+1)%4;
            if(abs(along[i])<=.13&&rock(across[i]))return;
            for(int sign=-1;sign<=1;sign+=2){
                double a=along[i]-sign*.13,b1=along[j]-sign*.13;
                if(a*b1<0&&rock(across[i]+(across[j]-across[i])*a/(a-b1)))return;
            }
        }
    }

    private boolean rock(double d){
        if(d>left&&d<right)return false;
        contact=d;
        fail(d<=left?"Касание левого края гряды":"Касание правого края гряды");
        return true;
    }

    void update(Boat b,double station){
        if(failed||passed)return;
        if(abs(station-s)<6)collide(b);
        if(failed)return;
        cleared=station>s+3.2;
        if(station<LENGTH)return;
        double dir=f.direction(station);
        if(cleared&&cos(b.yaw-dir)>=cos(MAX_YAW)&&b.vx*sin(dir)+b.vy*cos(dir)>0){
            passed=true;
            reason="Оба баллона прошли порог";
        }else if(station>=LENGTH+10)fail("Не выровняли курс после слива");
    }
}
