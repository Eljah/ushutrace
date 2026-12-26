package ru.eljah.ushu;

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
    private static String ms(double t){return t<0?"—":Math.round(t*1000)+" мс";}
    private static String pair(Crew c,int seat,Expedition trip){
        int a=c.seats[seat],b=c.seats[seat^1];
        if(trip.out(a)||trip.out(b))return "Одно весло в паре не работает";
        int lo=Math.min(a,b),hi=Math.max(a,b);
        if(lo==0&&trip.day<3)return "Ләйсән ускоряет ответ напарника";
        if(lo==2&&hi==8)return "Гөлназ поможет Ане на второй день";
        if(lo==3&&hi==7)return "С Егором Аида лучше слушается";
        if(lo==4&&hi==6)return "Гонка силовиков снижает точность";
        return "Напарник   ·   "+c.at(seat^1).name;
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
        p.text((seats?(i+1)+"  ":"")+Crew.TEAM[id].name,u,y+h*.72,(seats?18:20)*k,tone);
        if(seats){
            p.text(t.out(id)?"Нет ответа":pct(t.experience(id))+" / "+pct(t.response(id)),u,y+h*.44,16*k,sub);
            p.text(t.active?t.condition(id):i<2?"Нос":i<4?"Центр":"Корма",u,y+h*.20,13*k,tone);
        }else{
            p.text(place<0?"Запас":"Место "+(place+1),u,y+h*.43,16*k,sub);
            p.text(t.out(id)?"Не гребёт":Crew.TEAM[id].role,u,y+h*.21,13*k,tone);
        }
        g.hit((seats?30:50)+i,x,y,w,h);
    }
    void render(UshuGame g,Paint p,Crew crew,Race race,boolean log,boolean guided){
        Expedition trip=race.trip;
        boolean tall=p.h>p.w*1.32;
        double x=p.w*.5-508,cy=p.h*.5;
        double y=cy+(tall?656:318);
        String label=log?"Журнал":trip.camp?"Привал":"Три дня";
        p.text(race.mill!=null?label+"  /  Мельница":label+"   /   День "+trip.day,x,y-6,tall?47:36,IVORY);
        p.text(log?"Время остановлено":race.stage>0?StageBrief.km(race.river.origin())+" км   ·   "+(int)race.length()+" м":trip.camp?"Можно сменить состав":"Два привала   ·   200 и 400 м",x+469,y-7,21,MINT);
        g.button(CLOSE,log?"На реку":race.stage!=0?"К карте":trip.camp?"В меню":"Назад",x+845,y-(tall?48:32),171,tall?83:55,false);
        y-=tall?108:69;
        p.text(log?"Экипаж":"1   Выбери место",x,y,tall?32:23,GOLD);
        double sh=tall?117:82,sw=tall?499:198;
        double listY=tall?y-451:y;
        p.text(log?"Выбери гребца":"2   Кого посадить",x+(tall?0:437),listY,tall?32:23,GOLD);
        p.text("Левый  /  правый",x+(tall?619:253),y,tall?24:16,MINT);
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
        p.text(person.name+"  ·  "+person.role,x+80,top,tall?31:24,GOLD);
        p.text("Опыт "+pct(trip.experience(hero)),x+435,top,tall?26:21,IVORY);
        p.text("Отклик "+pct(trip.response(hero)),x+612,top,tall?26:21,IVORY);
        p.text(trip.out(hero)?"Не гребёт":place<0?"Запас":"Старт "+ms(trip.delay(hero)),x+823,top,tall?22:18,trip.out(hero)?0xff9981:MINT);
        double note=top-(tall?59:37);
        if(!trip.active){
            p.text("Опыт помогает выбрать манёвр. Отклик даёт точный гребок по команде.",x+19,note,tall?23:19,MINT);
        }else{
            p.text(trip.condition(hero),x+19,note,tall?25:19,trip.out(hero)?0xff9981:MINT);
            p.text("Последние замеры",x+247,note,tall?23:19,MINT);
            p.text("до начала  "+ms(trip.lastDelay(hero)),x+476,note,tall?21:18,IVORY);
            p.text("до возврата  "+ms(trip.completedDelay(hero)),x+746,note,tall?21:18,IVORY);
        }
        for(int i=1;i<=3;i++){
            double u=x+18+(i-1)*332,r=note-(tall?59:34);
            p.text("День "+i,u,r,tall?25:18,i==trip.day?GOLD:MINT);
            String f=Expedition.forecast(hero,i);
            p.text(f,u,r-(tall?38:28),Math.min(tall?22:18,515./f.length()),IVORY);
        }
        double footer=v-(tall?248:162);
        p.text(place<0?"В запасе   ·   На привале можно выйти на смену":
            pair(crew,place,trip),x+18,footer,tall?23:18,GOLD);
        p.text("На местах — опыт / отклик",x+601,footer,tall?20:17,MINT);
        double base=v-(tall?412:264),h=tall?102:61;
        if(log){
            p.text("Поменять гребцов можно на привале",x,base+h*.5,tall?29:22,MINT);
            g.button(CLOSE,"Продолжить",x+650,base,366,h,true);
        }else{
            g.button(ASSIGN,place==seat?"На месте "+(seat+1):"На место "+(seat+1),x,base,285,h,place!=seat);
            if(!trip.camp)g.button(GUIDE,"С рулевым",x+302,base,284,h,false);
            else p.mid(guided?"Рулевой ведёт":"Ты за рулём",x+438,base+h*.5,22,MINT);
            g.button(GO,race.mill!=null?"К порогу":trip.camp?"В путь   ·   День "+trip.day:"Начать сплав",x+602,base,414,h,true);
        }
    }
}
