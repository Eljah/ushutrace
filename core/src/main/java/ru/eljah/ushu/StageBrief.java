package ru.eljah.ushu;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;

/** A chart of the actual reach, turned so downstream runs up the page.
 * Only the fixed remains of the dam are known before casting off. */
final class StageBrief {
    static final int CREW=-62,VOICE=-63,EXIT=-64;
    private static final String[] NAMES={"Мочалище","За поворотом","Связки","Мельница"};
    private static final String[][] NOTES={
        {"Отработай табан и короткий гребок.","Смотри, как течение сносит корму.",
         "У второго завала есть верхний ствол.","Проведи под ним оба баллона."},
        {"Внутренний берег скроет часть завала.","Сначала покажется только конец дерева.",
         "До поворота оставь запас для манёвра.","Проверь, кто выбыл из экипажа."},
        {"За первым просветом будет следующий.","Начинай разворот, когда выйдет корма.",
         "Проверь время отклика на обоих бортах.","Медленным дай команду заранее."},
        {"Пройди разрыв между камнями всей рамой.","У правого берега остались три сваи.",
         "На выходе выровняй лодку по течению.","Допустимое отклонение курса до 25°."}
    };
    private final double[] x=new double[402],y=new double[402];
    private double cx,cy,k,sn,cs;
    private Flow f;
    private double dx(double a,double s){return f.east(a,s)*cs-f.north(a,s)*sn;}
    private double dy(double a,double s){return f.east(a,s)*sn+f.north(a,s)*cs;}
    private double u(double a,double s){return cx+k*dx(a,s);}
    private double v(double a,double s){return cy+k*dy(a,s);}
    private static String decimal(double n){
        int t=(int)round(n*10);
        return t/10+","+t%10;
    }
    static String km(double m){
        int t=(int)round(m);
        return t/1000+","+(t%1000<100?"0":"")+(t%1000<10?"0":"")+t%1000;
    }
    private void chart(Paint p,Race r,double a,double b,double w,double h){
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
        k=min((w-72)/(east-west),(h-88)/(north-south));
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
        for(int i=0;i<2*count;i+=2){
            double speed=f.speed(0,i/2);
            p.quad(x[i],y[i],x[i+1],y[i+1],x[i+3],y[i+3],x[i+2],y[i+2],
                mix(0x286767,0x68cfc9,speed/1.65),1);
        }
        for(int i=6;i<count-1;i+=6){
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
            p.text("Гряда",a+17,ty,18,IVORY);
        }
        p.oval(u(0,0),v(0,0),7,7,GOLD,1);
        p.oval(u(0,count),v(0,count),7,7,MINT,1);
        p.mid("Старт",u(0,0),v(0,0)-22,18,GOLD);
        p.mid(r.mill==null?"Стоянка":"Выход",u(0,count),v(0,count)+22,18,MINT);
        p.line(a+18,b+26,a+18+k*20,b+26,3,IVORY,.8);
        p.text("20 м",a+18,b+43,15,IVORY);
    }
    void render(UshuGame g,Paint p,Race r){
        boolean tall=p.h>p.w*1.26;
        int stage=r.stage;
        double a=p.w*.5-495,top=p.h*.5+(tall?630:309);
        String banner=r.practice?"ТРЕНИРОВКА":stage==4?"ФИНАЛ  /  ДЕНЬ 3":"ДЕНЬ "+stage+"  /  3";
        p.text(banner,a,top-11,23,GOLD);
        p.text(km(r.river.origin())+" км   ·   "+(int)r.length()+" м",a+310,top-11,21,MINT);
        g.button(EXIT,"В меню",a+844,top-39,146,55,false);
        double height=tall?575:510,base=top-69-height;
        chart(p,r,a,base,tall?990:401,height);
        double q=tall?a:a+445,y=tall?base-60:top-87,w=tall?990:545;
        double scale=tall?1.12:1;
        for(int i=0;i<4;i++)p.box(q+i*w/4,y-4,w/4-7,6,3,i<stage-1?MINT:i==stage-1?GOLD:0x375456,1);
        p.text(NAMES[stage-1],q,y-58*scale,49*scale,IVORY);
        String key=r.mill==null?r.gaps.length+(r.gaps.length==4?" прохода":" проходов")
                :"Проран "+decimal(r.mill.right-r.mill.left)+" м";
        p.text(key+"   ·   "+(r.mill==null?"до порога":"до гряды")+" "+
            (r.mill==null?km(MillTrial.CREST-r.river.origin())+" км":(int)r.mill.s+" м"),q,y-109*scale,22*scale,GOLD);
        for(int i=0;i<4;i++){
            double t=y-(163+i*34+(i>1?24:0))*scale;
            if((i&1)==0)p.oval(q+5,t,4,4,GOLD,1);
            p.text(NOTES[stage-1][i],q+22,t,22*scale,IVORY);
        }
        String note=r.practice?"Без зачёта. Команды выполняются сразу.":
            r.mill!=null?"Попытку можно повторить с этой стоянки.":
            stage==1?"Три участка по 200 м, затем порог.":"Пройдено "+(stage-1)*200+" м   ·   Штраф "+r.penalty()+" с";
        p.text(note,q,y-324*scale,20*scale,MINT);
        double controls=top-(tall?1240:578);
        if(r.practice){
            g.button(TripPanel.GUIDE,"С рулевым",q,controls+82,w*.49,59,false);
            g.button(VOICE,"Голос",q+w*.51,controls+82,w*.49,59,false);
        }else g.button(VOICE,"Проверить голосовые команды",q,controls+82,w,59,false);
        g.button(CREW,r.practice?"К порогу":"Экипаж и старт",q,controls,w,67,true);
    }
}
