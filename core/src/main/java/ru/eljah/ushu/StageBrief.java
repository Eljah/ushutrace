package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;

/** A chart of the actual reach, turned so downstream runs up the page.
 * Only the fixed remains of the dam are known before casting off. */
final class StageBrief {
    static final int CREW=-62,VOICE=-63,EXIT=-64,LOG_START=-231,LAUNCH=-230;
    int bendIndex;
    private static final String[] NAMES={"Мочалище","За поворотом","Связки","Мельница"};
    private static final String[][] NOTES={
        {"Отработай табан и короткий гребок.","Смотри, как течение сносит корму.",
         "Попробуй грести одним бортом.","Дай корме место для разворота."},
        {"Внутренний берег скроет часть завала.","Сначала покажется только конец дерева.",
         "До поворота оставь запас для манёвра.","Проверь, кто выбыл из экипажа."},
        {"За первым просветом будет следующий.","Начинай разворот, когда выйдет корма.",
         "Проверь время отклика на обоих бортах.","Медленным дай команду заранее."},
        {"Пройди проран обоими баллонами.","У правого берега остались три сваи.",
         "На выходе выровняй катамаран по струе.","Допустимое отклонение курса до 25°."}
    };
    private final double[] x=new double[1202],y=new double[1202];
    private double cx,cy,k,sn,cs;
    private Flow f;
    final FloodPanel flood=new FloodPanel();
    private double dx(double a,double s){return f.east(a,s)*cs-f.north(a,s)*sn;}
    private double dy(double a,double s){return f.east(a,s)*sn+f.north(a,s)*cs;}
    private double u(double a,double s){return cx+k*dx(a,s);}
    private double v(double a,double s){return cy+k*dy(a,s);}
    private static String decimal(double n){
        int t=(int)round(n*10);
        return t/10+Language.decimal()+t%10;
    }
    static String km(double m){
        int t=(int)round(m);
        return t/1000+Language.decimal()+(t%1000<100?"0":"")+(t%1000<10?"0":"")+t%1000;
    }
    private void chart(Paint p,Race r,double a,double b,double w,double h,double scale){
        int count=(int)r.length();
        f=r.river;
        double yaw=atan2(f.east(0,count)-f.east(0,0),f.north(0,count)-f.north(0,0));
        sn=sin(yaw);cs=cos(yaw);
        double west=1e9,east=-1e9,south=1e9,north=-1e9;
        for(int i=0;i<=count;i++)for(int side=0;side<2;side++){
            int j=i*2+side;
            double d=side==0?f.left(i):f.right(i);
            x[j]=dx(d,i);y[j]=dy(d,i);
            west=min(west,x[j]);east=max(east,x[j]);
            south=min(south,y[j]);north=max(north,y[j]);
        }
        k=min((w-72*scale)/(east-west),(h-88*scale)/(north-south));
        cx=a+w*.50-.5*k*(west+east);
        cy=b+h*.50-.5*k*(south+north);
        p.box(a,b,w,h,20,0x173f3b,.98);
        for(int i=1;i<12;i++)p.line(a+8,b+i*h/12,a+w-8,b+i*h/12,1,MINT,.075);
        for(int i=1;i<12;i++)p.line(a+i*w/12,b+8,a+i*w/12,b+h-8,1,MINT,.075);
        for(int i=0;i<2*count+2;i++){x[i]=cx+k*x[i];y[i]=cy+k*y[i];}
        for(int i=0;i<2*count;i++){
            p.line(x[i],y[i],x[i+2],y[i+2],12,0x38604a,.8);
            p.line(x[i],y[i],x[i+2],y[i+2],4,0xdec388,.85);
        }
        if(r.stage==0)depthChart(p,count,scale,r.flood);
        else for(int i=0;i<2*count;i+=2){
            double speed=f.speed(0,i/2);
            p.quad(x[i],y[i],x[i+1],y[i+1],x[i+3],y[i+3],x[i+2],y[i+2],
                mix(0x286767,0x68cfc9,speed/1.65),1);
        }
        if(r.stage!=0)for(int i=6;i<count-1;i+=6){
            double s=i;
            p.line(u(0,s),v(0,s),u(0,s+1),v(0,s+1),2,IVORY,.42);
        }
        if(r.mill!=null){
            MillTrial m=r.mill;
            for(int t=0;t<2;t++){
                double l=t==0?f.left(m.s):m.right,h2=t==0?m.left:f.right(m.s);
                p.line(u(l,m.s),v(l,m.s),u(h2,m.s),v(h2,m.s),6,0xc0b6a2,1);
            }
            for(double d:m.piles)p.oval(u(d,m.s),v(d,m.s),3.5,3.5,0x692f1a,1);
            double tx=u(m.left,m.s),ty=v(m.left,m.s);
            p.line(a+82,ty,tx-3,ty,1,IVORY,.64);
            p.text(t("Гряда"),a+17,ty,18,IVORY);
        }
        int start=r.stage==0&&r.flood==null?BendCourse.LAUNCH[bendIndex]:0;
        p.oval(u(0,start),v(0,start),7*scale,7*scale,GOLD,1);
        p.oval(u(0,count),v(0,count),7*scale,7*scale,MINT,1);
        if(r.flood!=null)p.text(t("Стапель"),u(0,0)+16*scale,v(0,0)-10*scale,18*scale,GOLD);
        else if(start==0)p.mid(t("Стапель"),u(0,0),v(0,0)-22*scale,18*scale,GOLD);
        if(r.stage==0){
            double x=u(0,count),tx=x+146*scale<a+w?x+16*scale:x-144*scale;
            p.textFit(t("Антистапель"),tx,v(0,count),18*scale,MINT,128*scale);
        }
        else p.mid(r.mill==null?t("Стоянка"):t("Выход"),u(0,count),v(0,count)+22,18,MINT);
        p.line(a+18,b+26*scale,a+18+k*20,b+26*scale,3*scale,IVORY,.8);
        p.text(t("20 м"),a+18,b+43*scale,15*scale,IVORY);
    }
    private static int depthColour(double h){
        return h<.75?mix(0xffcf89,0x71dfc5,h/.75):mix(0x71dfc5,0x205384,(h-.75)/1.35);
    }
    // Paint the seventeen survey bands at their actual relative widths.
    private void depthChart(Paint p,int count,double scale,Flood data){
        double rise=data==null?0:flood.day(data).rise*.001;
        for(int s=0;s<count;s+=2){
            int i=2*s,j=i+4;
            double x0=x[i],y0=y[i],x1=x[j],y1=y[j];
            for(int band=0;band<17;band++){
                double d=f.stripCenter(band,s);
                double a=band==16?1:((d+f.stripCenter(band+1,s))*.5-f.left(s))/f.width(s);
                double b=band==16?1:((f.stripCenter(band,s+2)+f.stripCenter(band+1,s+2))*.5-f.left(s+2))/f.width(s+2);
                double x2=x[i]+a*(x[i+1]-x[i]),y2=y[i]+a*(y[i+1]-y[i]);
                double x3=x[j]+b*(x[j+1]-x[j]),y3=y[j]+b*(y[j+1]-y[j]);
                double h=data==null?f.waterDepth(d,s):rise-PointBar.bed(f,d,s);
                p.quad(x0,y0,x2,y2,x3,y3,x1,y1,data!=null&&h<=0?GOLD:depthColour(h),1);
                x0=x2;y0=y2;x1=x3;y1=y3;
            }
        }
        if(data!=null){
            flood.points(p,data,cx,cy,k,cs,sn,scale);
            return;
        }
        for(int i=0;i<BendCourse.APEX.length;i++){
            double s=BendCourse.APEX[i],a=u(0,s),b=v(0,s);
            if(bendIndex>0&&bendIndex==i)p.oval(a,b,18*scale,18*scale,IVORY,1);
            p.oval(a,b,14*scale,14*scale,INK,1);
            p.oval(a,b,12*scale,12*scale,GOLD,1);
            p.mid(""+(i+1),a,b,16*scale,INK);
        }
    }
    private static String metres(double value){
        int n=(int)round(value*100);
        return n/100+Language.decimal()+(n%100<10?"0":"")+n%100+t(" м");
    }
    void bends(UshuGame g,Paint p,Race r,float best){
        boolean tall=p.h>p.w*1.26;
        // Portrait keeps the columns full width. Grow the chart and line
        // height together, within the space available for the whole brief.
        double z=tall?min(1.8,(p.h-80)/1248):1;
        double a=p.w*.5-495,top=p.h*.5+(tall?624*z:310);
        p.textFit(r.flood==null?t("Крутые излучины"):t("После половодья"),a,top-17*z,tall?47:40,IVORY,420);
        double exit=tall?190:146;
        p.textFit(km(r.river.origin())+t(" км    ·    600 м"),a+432,top-17*z,tall?28:23,MINT,382-exit);
        g.languagePicker(a+828-exit,top-45*z,152,55*z);
        g.button(EXIT,t("В меню"),a+990-exit,top-45*z,exit,55*z,false);
        double base=top-(tall?645*z:592);
        chart(p,r,a,base,tall?990:414,tall?570*z:510,z);
        double q=tall?a:a+454,w=tall?990:536,y=tall?base-55*z:top-105;
        if(r.flood!=null){
            flood.panel(g,p,r,best,q,y,w,z);
            return;
        }
        p.textFit(t("Пять поворотов   ·   ")+r.gaps.length+t(" завалов"),q,y,26*z,GOLD,w);
        p.text(t("Поворот"),q,y-54*z,18*z,MINT);
        p.mid(t("Градусы"),q+w*.47,y-54*z,18*z,MINT);
        p.mid(t("Внутри"),q+w*.70,y-54*z,18*z,MINT);
        p.mid(t("Снаружи"),q+w*.91,y-54*z,18*z,MINT);
        for(int i=0;i<BendCourse.APEX.length;i++){
            int s=BendCourse.APEX[i];
            double line=y-(95+i*42)*z,t=BendCourse.turn(f,s);
            if(bendIndex>0&&bendIndex==i)p.box(q-6,line-20*z,w+12,40*z,9,0x376158,.95);
            p.rect(q,line+20*z,w,z,MINT,.20);
            p.mid(""+(i+1),q+6*z,line,20*z,GOLD);
            p.text(s+t(" м"),q+27*z,line,19*z,IVORY);
            p.textFit(t>0?t("вправо"):t("влево"),q+.209*w,line,19*z,IVORY,w*.18);
            p.mid(""+round(abs(t)),q+w*.47,line,20*z,IVORY);
            p.mid(metres(BendCourse.depth(f,s,t>0)),q+w*.70,line,20*z,0xffcf89);
            p.mid(metres(BendCourse.depth(f,s,t<0)),q+w*.91,line,20*z,MINT);
        }
        double step=w*.82/BendCourse.LAUNCH.length;
        p.textFit(t("Стапель"),q,y-328*z,22*z,MINT,w*.16);
        for(int i=0;i<BendCourse.LAUNCH.length;i++)
            g.button(LAUNCH+i,BendCourse.LAUNCH[i]+t(" м"),q+.18*w+i*step,y-354*z,step-6,52*z,i==bendIndex);
        String note=bendIndex>0?t("Поворот")+" "+(bendIndex+1)+"   ·   "+t("ТРЕНИРОВКА")+"   ·   "+t("Вне зачёта"):
            best>0?t("Лучшее время   ")+(int)best/60+t(" мин ")+(int)best%60+t(" с"):
            t("На карте мель отмечена цветом песка.");
        p.textFit(note,q,y-389*z,21*z,bendIndex>0||best>0?GOLD:IVORY,w*.65);
        g.button(LOG_START,t("К бревну")+" · "+BendCourse.logStart(bendIndex)+t(" м"),
            q+w*.665,y-414*z,w*.335,48*z,false);
        g.button(UshuGame.DEMO,t("С рулевым"),q,y-486*z,w*.43,65*z,false);
        g.button(CREW,t("Стапель"),q+w*.46,y-486*z,w*.54,65*z,true);
    }
    void render(UshuGame g,Paint p,Race r){
        boolean tall=p.h>p.w*1.26;
        int stage=r.stage;
        double a=p.w*.5-495,top=p.h*.5+(tall?630:309);
        String banner=r.practice?t("ТРЕНИРОВКА"):stage==4?t("ФИНАЛ  /  ДЕНЬ 3"):t("ДЕНЬ ")+stage+"  /  3";
        p.textFit(banner,a,top-11,23,GOLD,298);
        p.textFit(km(r.river.origin())+t(" км   ·   ")+(int)r.length()+t(" м"),a+310,top-11,21,MINT,360);
        g.languagePicker(a+682,top-39,152,55);
        g.button(EXIT,t("В меню"),a+844,top-39,146,55,false);
        double height=tall?575:510,base=top-69-height;
        chart(p,r,a,base,tall?990:401,height,1);
        double q=tall?a:a+445,y=tall?base-60:top-87,w=tall?990:545;
        double scale=tall?1.12:1;
        for(int i=0;i<4;i++)p.box(q+i*w/4,y-4,w/4-7,6,3,i<stage-1?MINT:i==stage-1?GOLD:0x375456,1);
        p.textFit(t(NAMES[stage-1]),q,y-58*scale,49*scale,IVORY,w);
        String key=r.mill==null?r.gaps.length+(r.gaps.length==4?t(" прохода"):t(" проходов"))
                :t("Проран ")+decimal(r.mill.right-r.mill.left)+t(" м");
        p.text(key+"   ·   "+(r.mill==null?t("до порога"):t("до гряды"))+" "+
            (r.mill==null?km(MillTrial.CREST-r.river.origin())+t(" км"):(int)r.mill.s+t(" м")),q,y-109*scale,22*scale,GOLD);
        for(int i=0;i<4;i++){
            double t=y-(163+i*34+(i>1?24:0))*scale;
            if((i&1)==0)p.oval(q+5,t,4,4,GOLD,1);
            p.textFit(t(NOTES[stage-1][i]),q+22,t,22*scale,IVORY,w-25);
        }
        String note=r.practice?t("Без зачёта. Команды выполняются сразу."):
            r.mill!=null?t("Попытку можно повторить с этой стоянки."):
            stage==1?t("Три участка по 200 м, затем порог."):t("Пройдено ")+(stage-1)*200+t(" м   ·   Штраф ")+r.penalty()+t(" с");
        p.textFit(note,q,y-324*scale,20*scale,MINT,w);
        double controls=top-(tall?1240:578);
        if(r.practice){
            g.button(TripPanel.GUIDE,t("С рулевым"),q,controls+82,w*.49,59,false);
            g.button(VOICE,t("Голос"),q+w*.51,controls+82,w*.49,59,false);
        }else g.button(VOICE,t("Проверить голосовые команды"),q,controls+82,w,59,false);
        g.button(CREW,r.practice?t("К порогу"):t("Экипаж и стапель"),q,controls,w,67,true);
    }
}
