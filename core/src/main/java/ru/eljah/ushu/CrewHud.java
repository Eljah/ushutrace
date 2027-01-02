package ru.eljah.ushu;

import static java.lang.Math.*;
import static ru.eljah.ushu.Language.t;
import static ru.eljah.ushu.Paint.*;

/** Read-only instruments for this boat. Opening a row neither pauses the
 * match nor sends a stroke. The board uses the same clock online and offline. */
final class CrewHud {
    private static final int ROW=-370, STATUS=-371, TRAITS=-372, PANEL=-373;
    static final int LIST=-374;
    private static final int BLUE=0x79dfff, ALERT=0xff947c, TRACK=0x41635f;
    private boolean open=true,traits;
    private int selected=-1;
    boolean open(){return open;}
    boolean detail(){return selected>=0;}
    void reset(){selected=-1;traits=false;open=true;}
    void toggle(){selected=-1;open=!open;}
    boolean act(int id){
        if(id>=ROW&&id<ROW+6){selected=id-ROW;open=true;traits=false;}
        else if(id==LIST)selected=-1;
        else if(id==STATUS||id==TRAITS)traits=id==TRAITS;
        else if(id!=PANEL)return false;
        return true;
    }
    private static String pct(double v){return (int)round(100*v)+"%";}
    private static String ms(int ticks){return (ticks*1000+30)/60+t(" мс");}
    private static String taskName(int action,double progress){
        if(progress>=TaskPose.READY)return "Берёт весло";
        if(progress>=TaskPose.STOW){
            if(action==CrewLife.DRINK)return "Убирает флягу";
            return action==CrewLife.EAT?"Убирает обёртку":"Убирает вещи";
        }
        boolean fetch=progress<TaskPose.FETCHED;
        if(action==CrewLife.CHANGE)return fetch?"Достаёт одежду":"Переодевается";
        if(action==CrewLife.EAT)return fetch?"Достаёт еду":"Ест";
        return fetch?"Достаёт воду":"Пьёт";
    }
    private static boolean hasTask(CrewLife l){
        int a=l.action();
        return a==CrewLife.CHANGE||a==CrewLife.EAT||a==CrewLife.DRINK;
    }
    private static void taskBar(Paint p,Race race,MatchOrders q,int i,double x,double y,double w){
        CrewLife l=q.life(i);
        if(!hasTask(l)||q.brush.blocked(i)||race.boat.push(i).active())return;
        p.rect(x,y,w,2,TRACK,1);
        p.rect(x,y,w*l.progress(),2,MINT,1);
    }
    static String occupation(Race race,MatchOrders q,int i){
        CrewLife life=q.life(i);
        if(life.action()==CrewLife.OVERBOARD)return "За бортом";
        if(q.brush.holding(i))return "Пригнулся";
        if(q.brush.snagged(i)&&abs(q.brush.extension(i))>.10)return "Тянет за борт";
        if(q.brush.blocked(i))return "Задело веткой";
        if(race.boat.push(i).active())return race.boat.push(i).impulse()>0?"Толчок":"Упор";
        if(hasTask(life))return taskName(life.action(),TaskPose.motionPhase(life.action(),life.progress(),life.fullChange()));
        if(life.action()==CrewLife.PACK)return "Укладка";
        if(q.effort(i).exhausted())return "Выдохся";
        if(q.ashore)return "Привал";
        if(q.enjoying)return "Дрейф";
        if(q.pendingSelf(i))return "Ждёт";
        if(q.self(i)&&race.boat.stroking(i)){
            double share=q.initiative.balance.share(i);
            if(share!=0)return share>0?"Гребёт сильнее":"Гребёт слабее";
            return "Своя инициатива";
        }
        if(q.waiting(i))return "Ждёт";
        if(life.needsDrying())return "Сушка";
        if(life.wet())return "Сырость";
        if(life.bigHunger())return "Большой голод";
        if(life.hungry())return "Голод";
        if(q.effort(i).limited())return "Сбавил темп";
        if(race.boat.rudder(i))return "Руль";
        if(race.boat.stroking(i)){
            int direction=race.boat.strokeDirection(i);
            return direction>0?"Гребок вперёд":direction<0?"Гребок назад":"Гребок вбок";
        }
        if(race.boat.planted(i))return race.boat.grip(i).holding()?"Упор":"Табан";
        if(life.waitingForWeatherChange())return "Не по погоде";
        return "Готов";
    }
    private static int alert(Race race,MatchOrders q){
        int urgent=-1,obstacle=-1;
        for(int i=0;i<6;i++){
            if(q.life(i).action()==CrewLife.OVERBOARD)return i;
            if(q.brush.blocked(i)||race.boat.push(i).active())obstacle=i;
            else if(q.life(i).busy()||q.effort(i).exhausted()||q.brush.remaining(i)>0)urgent=i;
            else if(urgent<0&&(q.self(i)||q.life(i).bigHunger()))urgent=i;
        }
        return obstacle>=0?obstacle:urgent;
    }

    void draw(UshuGame g,Paint p,Race race,double top){
        MatchOrders q=race.fleet.orders[race.slot];
        Crew crew=race.fleet.crews[race.slot];
        // Even with the microphone, headset and grounding warning visible
        // leave the bottom clear for sprint, voice feedback and steering.
        double room=top-152;
        double x=p.w-306;
        if(!open){
            int i=alert(race,q);
            if(i>=0){
                g.hit(ROW+i,x,top-46,285,46);
                p.box(x,top-46,285,46,12,INK,.93);
                taskBar(p,race,q,i,x+137,top-39,135);
                p.image(p.heads[crew.seats[i]],x+8,top-40,34,34,0xffffff,1);
                p.textFit(t(crew.at(i).name),x+51,top-23,19,IVORY,82);
                p.textFit(t(occupation(race,q,i)),x+137,top-23,18,GOLD,139);
            }
        }else if(detail()){
            double width=min(385,p.w*.5-217);
            person(g,p,race,q,crew,p.w-width-21,top,width,min(362,room));
        }else{
            overview(g,p,race,q,crew,x,top,min(335,room));
        }
    }

    private void overview(UshuGame g,Paint p,Race race,MatchOrders q,Crew crew,double x,double y,double h){
        double hint=h>=300?30:0,step=(h-34-hint)/6;
        boolean two=step>=40,taskRoom=step>=30;
        double d=min(35,step-4);
        p.box(x,y-h,285,h,13,INK,.91);
        g.hit(PANEL,x,y-h,285,h);
        p.textFit(t("Экипаж"),x+12,y-17,19,MINT,103);
        p.midFit(t("Усталость"),x+158,y-17,17,MINT,85);
        p.midFit(t("Отклик "),x+240,y-17,17,MINT,78);
        y-=32;
        // Group white geometry and portraits to avoid six extra batch breaks.
        for(int i=0;i<6;i++){
            CrewLife l=q.life(i);
            CrewEffort e=q.effort(i);
            double cy=y-step*(i+.5);
            g.hit(ROW+i,x,cy-step*.5,285,step);
            p.rect(x+9,cy+step*.5,267,1,MINT,i%2==0?.36:.11);
            // Keep the task meter under its label, separate from the reaction timer.
            taskBar(p,race,q,i,x+(taskRoom?14+d:118),cy-step*.5+1,taskRoom?172-d:80);
            boolean waiting=q.waiting(i);
            boolean moving=race.boat.stroking(i)||race.boat.push(i).active();
            if(moving||waiting){
                int c=waiting?GOLD:BLUE;
                p.rect(x+3,cy-step*.5+1,279,step-1,c,.075);
                // This is the remaining reaction delay, never a new countdown
                // for every frame a key is held. A previous stroke can outlast it.
                int lag=e.delayTicks(l.mood());
                double f=waiting?min(1,q.remainingTicks(i,race.fleet.tick)/(double)lag):1;
                p.rect(x+208,cy-11,63*f,3,c,1);
            }
            double length=e.fatigue();
            if(two){
                // Give the task description the full second line in every language.
                double bar=cy-(hasTask(l)?2:10);
                p.rect(x+131,bar,55,4,TRACK,1);
                p.rect(x+131,bar,55*length,4,length>.7?ALERT:GOLD,1);
            }
            if(l.bigHunger()){
                p.box(x+8,cy-8,18,15,3,GOLD,1);
                p.line(x+6,cy+9,x+28,cy+9,3,GOLD,1);
            }
        }
        for(int i=0;i<6;i++)if(!q.life(i).bigHunger())
            p.image(p.heads[crew.seats[i]],x+8,y-step*(i+.5)-d*.5,d,d,0xffffff,1);
        for(int i=0;i<6;i++){
            CrewLife l=q.life(i);
            CrewEffort e=q.effort(i);
            double cy=y-step*(i+.5),name=x+14+d;
            int accent=l.busy()||e.exhausted()||q.brush.remaining(i)>0?ALERT:q.waiting(i)||l.bigHunger()?GOLD:
                    race.boat.stroking(i)?BLUE:MINT;
            boolean task=hasTask(l),paired=two||task&&taskRoom;
            int size=paired&&!two?16:19;
            p.textFit(t(crew.at(i).name),name,cy+(paired?8:0),size,IVORY,118-(name-x));
            if(paired)p.textFit(t(occupation(race,q,i)),name,cy-(two?9:6),two?15:13,accent,(task?192:125)-(name-x));
            if(!paired&&(l.busy()||l.bigHunger()||e.exhausted()||q.brush.blocked(i)||race.boat.push(i).active()))
                p.midFit(t(occupation(race,q,i)),x+158,cy,16,accent,85);
            else p.midFit(pct(e.fatigue()),x+158,cy+(paired?(task?9:5):0),size,
                    e.limited()||e.exhausted()?ALERT:IVORY,66);
            p.midFit(ms(e.delayTicks(l.mood())),x+240,cy,19,accent,75);
        }
        if(hint>0)p.midFit(t("Выбери гребца")+"  ·  "+t("Свойства"),x+143,y-step*6-13,16,MINT,268);
    }

    private void person(UshuGame g,Paint p,Race race,MatchOrders q,Crew crew,
                        double x,double top,double w,double h){
        int i=selected;
        Crew.Friend c=crew.at(i);
        CrewLife l=q.life(i);
        CrewEffort e=q.effort(i);
        double head=h>=290?60:43,tab=h>=290?41:33,step=(h-head-tab-10)/6;
        double dim=head-10;
        g.hit(PANEL,x,top-h,w,h);
        p.box(x,top-h,w,h,14,INK,.97);
        if(!traits)taskBar(p,race,q,i,x+dim+15,top-head+1,w-dim-107);
        p.image(p.heads[crew.seats[i]],x+8,top-head+5,dim,dim,0xffffff,1);
        String seat=t(i<2?"Нос":i<4?"Центр":"Корма")+" · "+t(i%2==0?"Слева":"Справа");
        p.textFit(t(c.name)+" · "+(traits?c.kg+t(" кг"):seat),
                x+dim+15,top-head*.31,21,IVORY,w-dim-107);
        String detail=t(occupation(race,q,i));
        boolean blocked=q.brush.blocked(i)||race.boat.push(i).active();
        if(l.action()==CrewLife.OVERBOARD||l.busy()&&!blocked)detail+="  "+((l.remaining()+59)/60)+t(" с");
        else if(q.brush.remaining(i)>0&&!q.brush.snagged(i))detail+="  "+((q.brush.remaining(i)+59)/60)+t(" с");
        else if(!blocked&&q.remainingTicks(i,race.fleet.tick)>0)
            detail=t("Задержка")+"  "+ms(q.remainingTicks(i,race.fleet.tick));
        if(traits)detail=t("Сила")+" "+c.power+"% · "+t("Техника")+" "+c.skill+"%";
        p.textFit(detail,x+dim+15,top-head*.73,17,MINT,w-dim-107);
        g.button(LIST,t("Назад"),x+w-84,top-head+4,76,head-8,false);
        double y=top-head-tab;
        g.button(STATUS,t("Состояние"),x+7,y,w*.5-10,tab-3,!traits);
        g.button(TRAITS,t("Свойства"),x+w*.5+3,y,w*.5-10,tab-3,traits);
        y-=step*.5+6;
        double half=w*.5;
        for(int row=1;row<6;row++)
            p.rect(x+12,y-step*(row-.5),w-24,1,MINT,.15);
        p.rect(x+half,y-step*5,1,step*5,MINT,.25);
        if(traits){
            CrewProfile a=CrewProfile.of(crew.seats[i]);
            coefficient(p,x,y,half,"Обучение",a.kLearn);
            coefficient(p,x+half,y,half,"Замедление",a.kDrop);
            coefficient(p,x,y-step,half,"Аппетит",a.kH);
            coefficient(p,x+half,y-step,half,"Насыщение",a.kSat);
            coefficient(p,x,y-step*2,half,"К голоду",a.kHungry);
            coefficient(p,x+half,y-step*2,half,"К сырости",a.kWet);
            coefficient(p,x,y-step*3,half,"К погоде",a.kWeather);
            coefficient(p,x+half,y-step*3,half,"Переодевание",a.kChange);
            coefficient(p,x,y-step*4,half,"Еда",a.kEat);
            coefficient(p,x+half,y-step*4,half,"Питьё",a.kDrink);
            coefficient(p,x,y-step*5,half,"Укладка",a.kTask);
            p.midFit(t("Норма")+"  "+UshuGame.hundredths(1),x+half*1.5,y-step*5,17,MINT,half-12);
        }else{
            cell(p,x,y,half,"Опыт ",pct(q.experience(i)),BLUE);
            cell(p,x+half,y,half,"Отклик ",ms(e.delayTicks(l.mood())),GOLD);
            cell(p,x,y-step,half,"Усталость",pct(e.fatigue()),e.limited()||e.exhausted()?ALERT:IVORY);
            cell(p,x+half,y-step,half,"Настроение",pct(l.mood()),l.mood()<.4?ALERT:IVORY);
            cell(p,x,y-step*2,half,"Голод",pct(l.hunger()),l.hungry()?ALERT:IVORY);
            cell(p,x+half,y-step*2,half,"Большой голод",pct(l.mealHunger()),l.bigHunger()?ALERT:IVORY);
            cell(p,x,y-step*3,half,"Жажда",pct(l.thirst()),l.thirst()>=.75?ALERT:IVORY);
            cell(p,x+half,y-step*3,half,"Сырость",pct(l.wetness()),l.wet()?ALERT:IVORY);
            cell(p,x,y-step*4,half,"Перекусы",""+l.snacks(),l.snacks()==0?GOLD:IVORY);
            cell(p,x+half,y-step*4,half,"Сухие смены",""+l.drySets(),l.drySets()==0?GOLD:IVORY);
            double heat=l.temperature();
            cell(p,x,y-step*5,half,"Не по погоде",heat>0&&heat<.005?"<1%":pct(heat),heat>0?GOLD:IVORY);
            CrewArt.Layer outfit=l.outfitOn()?CrewArt.Layer.target(l):CrewArt.Layer.current(l);
            p.midFit(t(outfit==CrewArt.Layer.RAIN?"Дождевик":outfit==CrewArt.Layer.SWIM?"Купальный костюм":"Куртка"),
                    x+half*1.5,y-step*5,17,MINT,half-12);
        }
    }
    private static void coefficient(Paint p,double x,double y,double w,String label,double k){
        cell(p,x,y,w,label,UshuGame.hundredths(k),GOLD);
    }
    private static void cell(Paint p,double x,double y,double w,String label,String value,int color){
        double reserve=value.length()>5?68:value.length()<4?35:42;
        p.textFit(t(label),x+8,y,18,MINT,w-reserve-14);
        p.midFit(value,x+w-5-reserve*.5,y,18,color,reserve);
    }
}
