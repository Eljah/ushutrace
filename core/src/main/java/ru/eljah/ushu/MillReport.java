package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import ru.eljah.ushu.sim.Flow;

import static java.lang.Math.*;
import static ru.eljah.ushu.Paint.*;

/** An interactive, post-run river chart. No target line is shown during play. */
final class MillReport {
    static final int RETRY=-85,HOME=-86,PREV=-87,NEXT=-88;
    private static final int ROW=-89,FIRST=-94,LAST=-95,ROWS=5;
    private static final int PANEL=0x113337,WATER=0x265f64,WAKE=0x5eede0,
        CORAL=0xff8773,PURPLE=0xe2acff;
    private int index=-1,first,count;
    double record;

    void reset(){record=0;index=-1;first=count=0;}

    void action(int id){
        if(count==0)return;
        if(id==PREV)index=max(0,first-1);
        else if(id==NEXT)index=first+ROWS;
        else if(id==FIRST)index=0;
        else if(id==LAST)index=count-1;
        else if(id<=ROW&&id>ROW-ROWS)index=first+(ROW-id);
        else return;
        select(count);
    }

    int select(int n){
        count=n;
        index=index<0||index>=n?n-1:index;
        first=max(0,index/ROWS*ROWS);
        return index;
    }

    private static String time(double t){
        int tenths=(int)round(10*max(0,t)),seconds=tenths/10%60;
        return (tenths/600)+":"+(seconds<10?"0":"")+seconds+Language.decimal()+(tenths%10);
    }
    private static String metres(double d){
        int v=(int)round(abs(d)*10);
        return (d<0?"-":"")+v/10+Language.decimal()+v%10+t(" м");
    }

    void render(UshuGame g,Paint p,Race r,Crew crew,boolean assisted){
        MillLog l=r.log;
        MillTrial m=r.mill;
        select(l.size());
        double k=min(1.3,max(0,(p.h-720)/820)),x=(p.w-1016)*.5,top=p.h*.5+345+410*k;
        double y=top-84-83*k;
        p.rect(0,0,p.w,p.h,0x081e22,.81);
        p.textFit(m.passed?t(r.practice?"Мельница пройдена":"Антистапель · Мельница"):t("Мельница"),x+1,top-21-k*15,36+5*k,IVORY,444);
        p.text(t(m.reason),x+2,top-60-37*k,20+2*k,m.passed?MINT:CORAL);
        double label=top-14-k*9,value=top-51-k*23;
        p.mid(t("На пороге"),x+540,label,17+6*k,MINT);
        p.mid(time(r.time-r.stageStart),x+540,value,28+7*k,IVORY);
        p.mid(t("Штрафы"),x+707,label,17+6*k,MINT);
        p.mid("+"+r.penalty()+t(" с"),x+707,value,28+7*k,IVORY);
        p.mid(assisted?t("Вне зачёта"):m.passed?t("Итог"):t("Всего"),x+905,label,18+6*k,MINT);
        p.mid(time(r.time+r.penalty()),x+905,value,35+8*k,GOLD);

        chart(p,r,x,y,265+210*k,k);
        y-=279+226*k;
        table(g,p,r,crew,x,y,246+431*k,k);
        y-=327+511*k;
        g.button(HOME,t("В меню"),x,y,235,65+50*k,false);
        if(record>0&&!assisted)p.mid(t("Рекорд   ")+time(record),x+441,y+33+25*k,22+6*k,MINT);
        else if(count>0)p.midFit(t("Выбери команду в журнале"),x+441,y+33+25*k,19+5*k,MINT,385);
        g.button(RETRY,r.practice?t("Ещё попытка"):t("С последнего привала"),x+641,y,375,65+50*k,true);
    }

    private double ox,oy,sx,sy;
    private double x(double s){return ox+s*sx;}
    private double y(double d){return oy-d*sy;}
    private void trace(Paint p,MillLog.Point a,MillLog.Point b,int colour,double width){
        p.line(x(a.s),y(a.d),x(b.s),y(b.d),width,colour,1);
    }
    private void cross(Paint p,MillLog.Point a,int colour){
        double x=x(a.s),y=y(a.d);
        p.oval(x,y,10,10,0x10242a,.97);
        p.line(x-5,y-5,x+5,y+5,3.5,colour,1);
        p.line(x-5,y+5,x+5,y-5,3.5,colour,1);
    }

    private void chart(Paint p,Race r,double x,double top,double height,double k){
        Flow f=r.river;
        MillTrial m=r.mill;
        MillLog l=r.log;
        double h=height-86-38*k,a=top-54-24*k,b=a-h;
        double lo=-5,hi=105;
        for(int i=0;i<l.count;i++){
            MillLog.Frame t=l.path[i];
            lo=min(lo,min(t.bow.s,t.stern.s)-1);
            hi=max(hi,max(t.bow.s,t.stern.s)+1);
        }
        double extent=1;
        for(int s=(int)floor(lo);s<=ceil(hi);s++)extent=max(extent,max(-f.left(s),f.right(s)));
        sx=960/(hi-lo);sy=h/(2*extent);
        ox=x+28-sx*lo;oy=(a+b)*.5;
        p.box(x,top-height,1016,height,18,PANEL,.97);
        double label=top-24-10*k,font=18+5*k;
        p.textFit(t("След катамарана"),x+21,label,22+6*k,IVORY,184);
        p.line(x+216,label,x+243,label,4,GOLD,1);
        p.text(t("Нос"),x+254,label,font,IVORY);
        p.line(x+333,label,x+360,label,4,WAKE,1);
        p.text(t("Корма"),x+371,label,font,IVORY);
        if(l.impact!=null||l.bank!=null){
            double t=l.bank!=null?l.bankTime:l.impactTime;
            p.text(t("Касание  ")+time(t-r.stageStart),x+505,label,font,CORAL);
        }
        if(l.lost!=null)p.text(t("Срыв курса  ")+time(l.lostTime-r.stageStart),x+750,label,font,PURPLE);
        for(double s=lo;s<hi;s+=1){
            double end=min(s+1,hi);
            p.quad(x(s),y(f.left(s)),x(s),y(f.right(s)),x(end),y(f.right(end)),x(end),y(f.left(end)),WATER,1);
            p.line(x(s),y(f.left(s)),x(end),y(f.left(end)),2,MINT,.56);
            p.line(x(s),y(f.right(s)),x(end),y(f.right(end)),2,MINT,.56);
        }
        for(int s=0;s<=100;s+=25){
            p.line(x(s),a,x(s),b,1.5,IVORY,.20);
            p.mid(s+t(" м"),x(s),b-12-5*k,16+5*k,MINT);
        }
        p.line(x(m.s),y(f.left(m.s)),x(m.s),y(m.left),10,0xb6a48b,1);
        p.line(x(m.s),y(f.right(m.s)),x(m.s),y(m.right),10,0xb6a48b,1);
        for(double d:m.piles){
            p.oval(x(m.s),y(d),5,5,0x452c24,1);
            p.oval(x(m.s),y(d),max(2,sx*m.radius),max(2,sy*m.radius),0xffcd91,1);
        }
        p.mid(t("Гряда"),x(m.s),b-12-5*k,16+5*k,IVORY);
        // On straight reaches the two paths overlap. Keep the wider wake visible.
        for(int i=1;i<l.count;i++)trace(p,l.path[i-1].stern,l.path[i].stern,WAKE,6+2*k);
        for(int i=1;i<l.count;i++)trace(p,l.path[i-1].bow,l.path[i].bow,GOLD,2.5+k);
        if(index>=0&&l.count>0){
            MillLog.Order o=l.order(index);
            MillLog.Frame t=l.at(o.sent);
            p.line(x(o.station),a,x(o.station),b,2,IVORY,.6);
            trace(p,t.bow,t.stern,IVORY,3);
            p.oval(x(t.bow.s),y(t.bow.d),6,6,GOLD,1);
            p.oval(x(t.stern.s),y(t.stern.d),6,6,WAKE,1);
        }
        if(l.lost!=null)cross(p,l.lost,PURPLE);
        if(l.bank!=null)cross(p,l.bank,CORAL);
        if(l.impact!=null)cross(p,l.impact,CORAL);
    }

    private void table(UshuGame g,Paint p,Race r,Crew crew,double x,double top,double h,double k){
        MillLog l=r.log;
        p.box(x,top-h,1016,h,18,PANEL,.98);
        double header=top-26-24*k;
        p.text(t("Команды"),x+20,header,24+k*9,IVORY);
        if(count==0){
            p.mid(t("До конца попытки команд не было"),x+508,top-h*.52,24+6*k,MINT);
            return;
        }
        int skip=l.skipped();
        p.text((skip+first+1)+"–"+(skip+min(first+ROWS,count))+t(" из ")+(skip+count),x+205,header,19+6*k,MINT);
        double nav=38+k*42;
        g.button(FIRST,"<<",x+595,header-nav*.5,90,nav,false);
        g.button(PREV,"<",x+698,header-nav*.5,90,nav,false);
        g.button(NEXT,">",x+801,header-nav*.5,90,nav,false);
        g.button(LAST,">>",x+904,header-nav*.5,90,nav,false);
        double font=16+8*k,cap=top-64-72*k;
        p.text(t("Команда"),x+24,cap,font,MINT);
        p.text(t("Гребец"),x+156,cap,font,MINT);
        p.text(t("Ход"),x+363,cap,font,MINT);
        p.text(t("Задержка"),x+507,cap,font,MINT);
        p.text(t("Начало"),x+678,cap,font,MINT);
        p.text(t("Позиция"),x+843,cap,font,MINT);
        double rows=cap-14-12*k,dy=(h-(top-rows)-8)/ROWS;
        for(int i=0;i<ROWS&&first+i<count;i++){
            double y=rows-(i+.5)*dy;
            MillLog.Order o=l.order(first+i);
            boolean selected=index==first+i;
            int colour=selected?INK:IVORY;
            p.box(x+9,y-dy*.47,998,dy*.94,8,selected?GOLD:0x20484c,selected?1:i%2==0?.83:.35);
            double size=18+10*k;
            p.text(time(o.sent-r.stageStart),x+24,y,size,colour);
            p.text((o.seat+1)+"   "+t(crew.at(o.seat).name),x+156,y,size,colour);
            p.textFit(t(o.brace==Race.RUDDER?"Руль":o.brace==Race.PLANT?"Табан":
                o.brace==Race.LIFT?"Поднять":o.back?"Гребок назад":"Гребок вперёд"),x+363,y,size,colour,136);
            p.text(o.started()?round(1000*(o.start-o.sent))+t(" мс"):"—",x+507,y,size,colour);
            p.text(o.started()?time(o.start-r.stageStart):t("Нет"),x+678,y,size,colour);
            p.text(metres(o.station),x+843,y,size,colour);
            g.hit(ROW-i,x+9,y-dy*.5,998,dy);
        }
    }
}
