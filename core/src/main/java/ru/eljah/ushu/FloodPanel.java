package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import ru.eljah.ushu.sim.Flow;
import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;

/** Select a day before departure. All launches use the cleared final state. */
final class FloodPanel {
    static final int PREV=-70,NEXT=-71,PEAK=-72,END=-73,CUT=-74;
    private static final int FIRST=200,EARTH=0xd59658,WOOD=0xec7d56;
    private int selected=Flood.DAYS;
    boolean select(int id){
        if(id==PREV)selected=selected==0?Flood.DAYS:selected-1;
        else if(id==NEXT)selected=(selected+1)%(Flood.DAYS+1);
        else if(id==PEAK)selected=Flood.HIGH-1;
        else if(id==END)selected=Flood.DAYS-1;
        else if(id==CUT)selected=Flood.DAYS;
        else if(id>=FIRST&&id<FIRST+Flood.DAYS)selected=id-FIRST;
        else return false;
        return true;
    }
    Flood.Day day(Flood f){return f.days[min(selected,Flood.DAYS-1)];}

    void points(Paint p,Flood data,double cx,double cy,double k,double cs,double sn,double z){
        int[] row=day(data).wood;
        boolean cut=selected==Flood.DAYS;
        for(Flood.Closure c:data.closures)if(c.day<=selected+1){
            FallenTree t=cut?c.cut:c.full;
            double a=cx+k*(t.tipX*cs-t.tipY*sn),b=cy+k*(t.tipX*sn+t.tipY*cs);
            p.line(cx+k*(t.rootX*cs-t.rootY*sn),cy+k*(t.rootX*sn+t.rootY*cs),a,b,4*z,WOOD,1);
            p.oval(a,b,7*z,7*z,INK,1);
            p.oval(a,b,5.5*z,5.5*z,cut?GOLD:WOOD,1);
            if(cut)p.line(a-3*z,b-3*z,a+3*z,b+3*z,2*z,INK,1);
        }
        if(!cut){
            int[] track=day(data).track;
            for(int i=0;i<track.length;i+=3){
                double a=track[i+1]*.01,b=track[i+2]*.01;
                double u=cx+k*(a*cs-b*sn),v=cy+k*(a*sn+b*cs);
                if(i==0||track[i]!=track[i-3])p.oval(u,v,2*z,2*z,IVORY,1);
                else{
                    double x=track[i-2]*.01,y=track[i-1]*.01;
                    p.line(cx+k*(x*cs-y*sn),cy+k*(x*sn+y*cs),u,v,2*z,IVORY,1);
                }
            }
        }
        for(int i=0;i<(cut?data.pieces.length:row.length/3);i++){
            FallenTree t=cut?data.pieces[i].tree:null;
            double x=cut?t.x(.5):row[i*3]*.01,y=cut?t.y(.5):row[3*i+1]*.01;
            double a=cx+k*(x*cs-y*sn),b=cy+k*(x*sn+y*cs);
            boolean sawn=cut&&data.pieces[i].saw;
            double r=(sawn?6:3.7)*z;
            // The last arrivals are appended in track order. A pale rim
            // keeps a sub-pixel displacement visible at the full reach scale.
            if(!cut&&i>=row.length/3-day(data).arrivals)p.oval(a,b,r+4*z,r+4*z,IVORY,1);
            p.oval(a,b,r+1.4*z,r+1.4*z,INK,1);
            p.oval(a,b,r,r,sawn?GOLD:cut?EARTH:row[3*i+2]==1?GOLD:WOOD,1);
            if(sawn)p.line(a-r*.55,b-r*.55,a+r*.55,b+r*.55,2*z,INK,1);
        }
    }

    // Survey section over the point bar. The terrain stays put as stage falls.
    private void section(Paint p,Flow f,double rise,double q,double y,double w,double z){
        int s=15;
        double low=0;
        for(int i=0;i<17;i++)low=max(low,f.waterDepth(f.stripCenter(i,s),s));
        double k=92*z/(low+.72),base=y+6*z+low*k,water=base+rise*k;
        p.box(q-3,y-4,w+6,108*z,9*z,0x173f3b,1);
        double prev=base;
        for(int j=0;j<=128;j++){
            double x=q+w*j/128,d=f.left(s)+f.width(s)*j/128;
            double bed=base+k*PointBar.bed(f,d,s);
            if(j>0){
                double a=x-w/128;
                p.quad(a,y,x,y,x,bed,a,prev,EARTH,1);
                if(min(prev,bed)<water)p.quad(a,min(water,prev),x,min(water,bed),x,water,a,water,
                    mix(0x5dc9b7,0x227599,(water-min(prev,bed))/(98*z)),1);
                if(bed<water)p.line(a,water,x,water,2*z,MINT,1);
                p.line(a,prev,x,bed,3*z,bed>=water?GOLD:0xdcb478,1);
            }
            prev=bed;
        }
    }
    private static String tenths(int n){return n/10+Language.decimal()+n%10;}

    void panel(UshuGame g,Paint p,Race r,float best,double q,double y,double w,double z){
        Flood f=r.flood;
        Flood.Day day=day(f);
        boolean cut=selected==Flood.DAYS;
        int t=min(Flood.DAYS,selected+1);
        String title=cut?t("После пропилов"):t("День ")+t+(t<=Flood.HIGH?t("  ·  Пик"):t("  ·  Спад"));
        p.textFit(title,q,y,26*z,GOLD,w*.58);
        p.textFit(t("Спад на ")+tenths(f.days[0].rise-day.rise)+t(" см"),q+.60*w,y,21*z,MINT,w*.4);
        double step=w/Flood.DAYS;
        for(int i=0;i<Flood.DAYS;i++){
            double h=(20+.052*f.days[i].rise)*z,x=q+i*step;
            int c=i==t-1?GOLD:i<Flood.HIGH?0x468680:MINT;
            p.rect(x,y-63*z,step-3,h,c,1);
            g.hit(FIRST+i,x,y-69*z,step,50*z);
        }
        double row=y-132*z;
        g.button(PREV,"<",q,row,w*.103,54*z,false);
        g.button(PEAK,t("Пик"),q+w*.12,row,w*.18,54*z,selected==Flood.HIGH-1);
        g.button(END,t("День 23"),q+w*.317,row,w*.225,54*z,selected==Flood.DAYS-1);
        g.button(CUT,t("Пропилы"),q+w*.56,row,w*.32,54*z,cut);
        g.button(NEXT,">",q+w*.897,row,w*.103,54*z,false);
        p.text(t("Разрез на 15 м"),q,y-167*z,20*z,IVORY);
        p.textFit(t("Суша на участке   ")+tenths((day.dry+5)/10)+t(" кв. м"),q+.48*w,y-167*z,18*z,GOLD,w*.52);
        section(p,r.river,day.rise*.001,q,y-290*z,w,z);
        int n=day.wood.length/3;
        p.oval(q+6*z,y-326*z,5*z,5*z,cut?EARTH:WOOD,1);
        p.text(cut?t("Нанесло брёвен   ")+f.pieces.length:t("В завалах   ")+(n-day.grounded),
            q+20*z,y-326*z,20*z,IVORY);
        double x=q+w*(cut?.70:.51);
        p.oval(x,y-326*z,5*z,5*z,GOLD,1);
        p.textFit(cut?t("Спилы   ")+(f.saws+f.closures.length):t("На мели   ")+day.grounded,x+14*z,y-326*z,20*z,IVORY,q+w-x-14*z);
        String note=cut?t("На первом повороте держись левее косы."):day.track.length>0?
                t("Белым отмечен дрейф до ")+tenths(day.longest)+t(" м за день."):t("Сплав начнётся после расчистки проходов.");
        p.textFit(note,q,y-364*z,20*z,MINT,w);
        String footer=best>0?t("Лучшее время   ")+(int)best/60+t(" мин ")+(int)best%60+t(" с"):
                t("17 дней на пике   ·   Спад на 30% за 6 дней");
        p.textFit(footer,q,y-396*z,18*z,IVORY,w);
        g.button(UshuGame.DEMO,t("С рулевым"),q,y-486*z,w*.43,65*z,false);
        g.button(StageBrief.CREW,t("На воду"),q+w*.46,y-486*z,w*.54,65*z,true);
    }
}
