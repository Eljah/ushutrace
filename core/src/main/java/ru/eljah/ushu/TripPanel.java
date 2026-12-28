package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import static ru.eljah.ushu.Paint.*;

/** The same manifest is editable before departure and at the two landings.
 * On the water it is a read-only log. Seat numbers are never person IDs. */
final class TripPanel {
    static final int PLAN=-16, GO=-17, GUIDE=-18, LOG=-19, ASSIGN=-20, CLOSE=-21;
    int seat,hero;

    void chooseSeat(Crew crew,int place){
        seat=place;
        hero=crew.seats[seat];
    }
    private static String pct(double v){return Math.round(100*v)+"%";}
    private static String ms(double t){return t<0?"—":Math.round(t*1000)+t(" мс");}
    private static String pair(Crew c,int seat,Expedition trip){
        int a=c.seats[seat],b=c.seats[seat^1];
        if(trip.out(a)||trip.out(b))return t("Одно весло в паре не работает");
        int lo=Math.min(a,b),hi=Math.max(a,b);
        if(lo==0&&trip.day<3)return t("Лейсан ускоряет ответ напарника");
        if(lo==2&&hi==8)return t("Гульназ поможет Ане на второй день");
        if(lo==3&&hi==7)return t("С Егором Аида лучше слушается");
        if(lo==4&&hi==6)return t("Гонка силовиков снижает точность");
        return t("Напарник   ·   ")+t(c.at(seat^1).name);
    }

    private void card(UshuGame g,Paint p,Crew c,Expedition t,int i,boolean seats,
                      double x,double y,double w,double h){
        int id=seats?c.seats[i]:i;
        int place=c.index(id);
        boolean selected=seats?i==seat:id==hero;
        int tone=selected?INK:t.out(id)?0xff9785:IVORY,sub=selected?INK:MINT;
        p.box(x,y,w,h,13,selected?GOLD:t.out(id)?0x543941:place<0?0x1b373c:0x285355,.99);
        double dim=Math.min(w*.38,h*.78),u=x+dim+16,k=Math.min(w/180,h/79);
        p.image(p.heads[id],x+8,y+(h-dim)*.5,dim,dim,0xffffff,1);
        p.textFit((seats?(i+1)+"  ":"")+t(Crew.TEAM[id].name),u,y+h*.72,(seats?18:20)*k,tone,x+w-u-5);
        if(seats){
            p.textFit(t.out(id)?t("Нет ответа"):pct(t.experience(id))+" / "+pct(t.response(id)),u,y+h*.44,16*k,sub,x+w-u-5);
            p.textFit(t.active?t(t.condition(id)):i<2?t("Нос"):i<4?t("Центр"):t("Корма"),u,y+h*.20,13*k,tone,x+w-u-5);
        }else{
            p.text(place<0?t("Запас"):t("Место ")+(place+1),u,y+h*.43,16*k,sub);
            p.textFit(t.out(id)?t("Не гребёт"):t(Crew.TEAM[id].role),u,y+h*.21,13*k,tone,x+w-u-5);
        }
        g.hit((seats?30:50)+i,x,y,w,h);
    }
    void render(UshuGame g,Paint p,Crew crew,Race race,boolean log,boolean guided){
        Expedition trip=race.trip;
        boolean tall=p.h>p.w*1.32;
        double x=p.w*.5-508,cy=p.h*.5;
        double y=cy+(tall?656:318);
        String label=log?t("Журнал"):trip.camp?t("Привал"):t("Три дня");
        p.textFit(race.mill!=null?label+t("  /  Мельница"):label+t("   /   День ")+trip.day,x,y-6,tall?47:36,IVORY,452);
        p.textFit(log?t("Время остановлено"):race.stage>0?StageBrief.km(race.river.origin())+t(" км   ·   ")+(int)race.length()+t(" м"):trip.camp?t("Можно сменить состав"):t("Два привала   ·   200 и 400 м"),x+469,y-7,21,MINT,204);
        g.languagePicker(x+683,y-(tall?48:32),152,tall?83:55);
        g.button(CLOSE,log?t("На реку"):race.stage!=0?t("К карте"):trip.camp?t("В меню"):t("Назад"),x+845,y-(tall?48:32),171,tall?83:55,false);
        y-=tall?108:69;
        p.text(log?t("Экипаж"):t("1   Выбери место"),x,y,tall?32:23,GOLD);
        double sh=tall?117:82,sw=tall?499:198;
        double listY=tall?y-451:y;
        p.text(log?t("Выбери гребца"):t("2   Кого посадить"),x+(tall?0:437),listY,tall?32:23,GOLD);
        p.textFit(t("Левый  /  правый"),x+(tall?619:253),y,tall?24:16,MINT,tall?380:176);
        for(int i=0;i<6;i++){
            card(g,p,crew,trip,i,true,x+(i%2)*(sw+10),y-25-sh-(i/2)*(sh+8),sw,sh);
        }
        double ch=tall?111:82,cw=tall?332:187;
        for(int i=0;i<9;i++){
            card(g,p,crew,trip,i,false,x+(tall?0:437)+(i%3)*(cw+9),
                    listY-25-ch-(i/3)*(ch+8),cw,ch);
        }
        double v=listY-3*ch-56;
        p.box(x,v-(tall?286:188),1016,tall?286:188,17,0x112f35,.97);
        Crew.Friend person=Crew.TEAM[hero];
        int place=crew.index(hero);
        double top=v-(tall?42:26);
        double bh=tall?64:41;
        int[] box=Paint.GEAR[hero];
        double bw=bh*box[2]/box[3];
        p.image(p.badges[hero],x+40-bw*.5,top-bh*.5,bw,bh,0xffffff,1);
        p.textFit(t(person.name)+"  ·  "+t(person.role),x+80,top,tall?31:24,GOLD,345);
        p.textFit(t("Опыт ")+pct(trip.experience(hero)),x+435,top,tall?26:21,IVORY,168);
        p.textFit(t("Отклик ")+pct(trip.response(hero)),x+612,top,tall?26:21,IVORY,201);
        p.textFit(trip.out(hero)?t("Не гребёт"):place<0?t("Запас"):t("Задержка")+" "+ms(trip.delay(hero)),x+823,top,tall?22:18,trip.out(hero)?0xff9981:MINT,182);
        double note=top-(tall?59:37);
        if(!trip.active){
            p.textFit(t("Опыт помогает выбрать манёвр. Отклик даёт точный гребок по команде."),x+19,note,tall?23:19,MINT,966);
        }else{
            p.textFit(t(trip.condition(hero)),x+19,note,tall?25:19,trip.out(hero)?0xff9981:MINT,218);
            p.textFit(t("Последние замеры"),x+247,note,tall?23:19,MINT,216);
            p.text(t("до начала  ")+ms(trip.lastDelay(hero)),x+476,note,tall?21:18,IVORY);
            p.text(t("до возврата  ")+ms(trip.completedDelay(hero)),x+746,note,tall?21:18,IVORY);
        }
        for(int i=1;i<=3;i++){
            double u=x+18+(i-1)*332,r=note-(tall?59:34);
            p.text(t("День ")+i,u,r,tall?25:18,i==trip.day?GOLD:MINT);
            String f=t(Expedition.forecast(hero,i));
            p.textFit(f,u,r-(tall?38:28),Math.min(tall?22:18,515./f.length()),IVORY,317);
        }
        double footer=v-(tall?248:162);
        p.text(place<0?t("В запасе   ·   На привале можно выйти на смену"):
            pair(crew,place,trip),x+18,footer,tall?23:18,GOLD);
        p.textFit(t("На местах — опыт / отклик"),x+601,footer,tall?20:17,MINT,400);
        double base=v-(tall?412:264),h=tall?102:61;
        if(log){
            p.text(t("Поменять гребцов можно на привале"),x,base+h*.5,tall?29:22,MINT);
            g.button(CLOSE,t("Продолжить"),x+650,base,366,h,true);
        }else{
            g.button(ASSIGN,place==seat?t("На месте ")+(seat+1):t("На место ")+(seat+1),x,base,285,h,place!=seat);
            if(!trip.camp)g.button(GUIDE,t("С рулевым"),x+302,base,284,h,false);
            else p.mid(guided?t("Рулевой ведёт"):t("Ты за рулём"),x+438,base+h*.5,22,MINT);
            g.button(GO,race.mill!=null?t("К порогу"):trip.camp?t("В путь   ·   День ")+trip.day:t("Начать сплав"),x+602,base,414,h,true);
        }
    }
}
