package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;
import ru.eljah.ushu.CrewArt.Layer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import static ru.eljah.ushu.Paint.*;
import static com.badlogic.gdx.Input.Keys.*;

/** One physical pose, two renderers. No saved seats or recordings are changed here. */
final class Comparison {
    static final int OPEN=-1,BACK_TO_GAME=-2;
    private static final int BOTH=-3,ORIGINAL=-4,PAINTED=-5,FRAMING=-6,FLIP=-7,
        PLAY=-8,FORWARD=-9,REVERSE=-10,SPIN=-11,SEAT=-12,PREV=-14,NEXT=-15,
        CHANGE=-22,EAT=-23,DRINK=-24,FROM=-25,TO=-26,SWAP=-27,
        HELM=-28,STOP=-29,KICK=-30,CYCLE=-31,TABAN=-32,EXHAUSTED=-33,OVERBOARD=-34;
    private final Clip clip=new Clip();
    private Layer preparedSource;
    /** Rehearsal is independent of the live person's supplies and timers.
     * A clip uses their actual speed and briefly holds its completed pose. */
    static final class Clip {
        // Interleave all six directed wardrobe changes with the crew's other actions.
        // The first three changes go around the wardrobe one way, the next three back.
        private static final int[] REEL={CHANGE,EAT,DRINK,HELM,STOP,KICK,CHANGE,FORWARD,TABAN,
                EXHAUSTED,CHANGE,OVERBOARD,CHANGE,REVERSE,CHANGE,CHANGE};
        int task;
        int step=-1;
        private int changes;
        boolean reverse;
        double phase=.25;
        private double hold;
        private Layer target;

        void configure(String move,String stage){
            boolean changing="change".equals(move)||"change-day".equals(move)
                    ||"change-rain".equals(move)||"change-swim".equals(move);
            select(changing?CHANGE:"eat".equals(move)?EAT:"drink".equals(move)?DRINK:
                    "taban".equals(move)||"plant".equals(move)?TABAN:
                    "rudder".equals(move)?HELM:"brake".equals(move)?STOP:"push".equals(move)?KICK:
                    "exhausted".equals(move)?EXHAUSTED:"overboard".equals(move)?OVERBOARD:"cycle".equals(move)?CYCLE:
                    "reverse".equals(move)?REVERSE:FORWARD);
            target=changing&&move.startsWith("change-")?Layer.read(move.substring(7)):null;
            seek(number(stage,task==CrewLife.IDLE?.25:0));
        }
        void select(int id){
            changes=0;
            step=id==CYCLE?0:-1;
            setAction(step<0?id:REEL[step]);
        }
        private void setAction(int id){
            task=id==CHANGE?CrewLife.CHANGE:id==EAT?CrewLife.EAT:id==DRINK?CrewLife.DRINK:
                    id==TABAN?StudyManeuver.PLANT:id==HELM?StudyManeuver.RUDDER:id==STOP?StudyManeuver.BRAKE:
                    id==KICK?StudyManeuver.PUSH:id==EXHAUSTED?StudyManeuver.EXHAUSTED:
                    id==OVERBOARD?StudyManeuver.OVERBOARD:CrewLife.IDLE;
            reverse=id==REVERSE;
        }
        boolean cycling(){return step>=0;}
        boolean maneuver(){
            return task==StudyManeuver.PLANT||task==StudyManeuver.RUDDER||task==StudyManeuver.BRAKE
                    ||task==StudyManeuver.PUSH||task==StudyManeuver.EXHAUSTED||task==StudyManeuver.OVERBOARD;
        }
        Layer source(Layer base){
            for(int i=0;i<changes;i++)base=i<3?next(base):next(next(base));
            return base;
        }
        void pin(Layer from){
            target=destination(from);
            step=-1;
            changes=0;
        }
        String count(){return cycling()?(step+1)+" / "+REEL.length:"";}
        void seek(double value){
            phase=Math.max(0,Math.min(1,value));
            hold=0;
        }
        double seconds(int id,Layer base){
            if(maneuver())return StudyManeuver.seconds(task);
            if(task==CrewLife.IDLE)return 1/.48;
            Layer from=source(base);
            boolean full=task==CrewLife.CHANGE&&(from==Layer.SWIM||destination(from)==Layer.SWIM);
            return CrewLife.durationTicks(id,task,full)/60.;
        }
        void advance(int id,Layer base,double dt){
            double length=seconds(id,base);
            double elapsed=phase*length+hold+dt;
            double end=length+(task==CrewLife.IDLE?0:.4);
            if(!cycling())elapsed%=end;
            else while(elapsed>=end){
                elapsed-=end;
                if(task==CrewLife.CHANGE)changes++;
                step=(step+1)%REEL.length;
                if(step==0)changes=0;
                setAction(REEL[step]);
                length=seconds(id,base);
                end=length+(task==CrewLife.IDLE?0:.4);
            }
            phase=Math.min(1,elapsed/length);
            hold=Math.max(0,elapsed-length);
        }
        // A link such as ?move=change-day must still show a change when
        // no starting outfit is specified and the studio defaults to DAY.
        Layer initialSource(Layer selected){
            if(!cycling()&&task==CrewLife.CHANGE&&selected==target)return selected==Layer.DAY?Layer.RAIN:Layer.DAY;
            return selected;
        }
        Layer destination(Layer from){
            if(task!=CrewLife.CHANGE)return from;
            if(cycling())return changes<3?next(from):next(next(from));
            if(target==null||target==from)target=from==Layer.DAY?Layer.RAIN:Layer.DAY;
            return target;
        }
        static Layer next(Layer current){
            return current==Layer.DAY?Layer.RAIN:current==Layer.RAIN?Layer.SWIM:Layer.DAY;
        }
        void nextTarget(Layer from){
            target=next(destination(from));
            if(target==from)target=next(target);
        }
        Layer swap(Layer from){
            Layer to=destination(from);
            target=from;
            return to;
        }
    }

    private int layout=BOTH,seat=1,slider=-1,orbit=-1,hero;
    private boolean boat,viaBoat,requestedHero,boatFocus;
    private int boatLayout;
    private final int[] original=new int[6];
    void selectHero(String s){
        requestedHero=s!=null;
        hero=(int)Math.max(0,Math.min(Crew.TEAM.length-1,number(s,0)));
    }
    private double angle=Math.PI*.77,lastX,t,legTime;
    private boolean focus=true,playing=true,spinning=true,prepared,previousStyle;
    private double left,right,sliderY;
    private Crew cast;

    private static double number(String s,double fallback){
        if(s==null)return fallback;
        try{
            double n=Double.parseDouble(s);
            return Double.isInfinite(n)||Double.isNaN(n)?fallback:n;
        }catch(NumberFormatException ex){return fallback;}
    }
    void configure(String degrees,String stage,String motion,String mode,String zoom,String side,String seconds){
        seat=1;
        if("left".equals(side)||"right".equals(side))degrees="left".equals(side)?"270":"90";
        spinning=degrees==null&&stage==null;
        angle=Math.toRadians(number(degrees,138)%360);
        clip.configure(motion,stage);
        if(clip.maneuver()||clip.cycling())seat="port".equals(side)?4:5;
        playing=stage==null;
        legTime=Math.max(0,Math.min(86400,number(seconds,0)));
        layout="game".equals(mode)?ORIGINAL:"art".equals(mode)?PAINTED:BOTH;
        focus=!"boat".equals(zoom);
    }
    void inspect(String degrees,String stage,String motion,String zoom,String side){
        configure(degrees,stage,motion,"art","close".equals(zoom)?zoom:"boat",side,null);
        boat=true;
        seat="port".equals(side)?4:5;
        if(degrees==null&&!"left".equals(side)&&!"right".equals(side))angle=1.18;
    }
    boolean backToBoat(){
        if(!viaBoat)return false;
        viaBoat=false;
        boat=true;
        layout=boatLayout;
        focus=boatFocus;
        return true;
    }
    void enter(RiverView v,Crew temp){
        if(boat){
            if(!requestedHero)hero=temp.seats[seat];
            layout=v.raft.drawn?PAINTED:ORIGINAL;
        }
        previousStyle=v.raft.drawn;cast=temp;
        v.raft.comparison=cast;
        v.raft.preview=clip.initialSource(v.raft.preview);
        System.arraycopy(cast.seats,0,original,0,6);
        arrange(v);
    }
    private void arrange(RiverView v){
        System.arraycopy(original,0,cast.seats,0,6);
        cast.choose(seat,hero);
        cast.configure(v.b);
        prepared=false;
    }
    void leave(RiverView v,Crew original){
        boat=viaBoat=false;
        v.raft.leaveStudy();
        v.raft.drawn=previousStyle;
        original.configure(v.b);
        v.reset();
        slider=orbit=-1;
    }
    void copySeats(Crew crew){
        System.arraycopy(cast.seats,0,crew.seats,0,crew.seats.length);
    }
    boolean drawn(){return layout!=ORIGINAL;}
    void pin(RiverView v){
        if(clip.cycling()){
            v.raft.preview=clip.source(v.raft.preview);
            clip.pin(v.raft.preview);
            prepared=false;
        }
    }
    void action(int id,RiverView v){
        switch(id){
            case BOTH:
                if(boat){
                    boatFocus=focus;boatLayout=layout;
                    viaBoat=true;boat=false;focus=true;
                }
                layout=BOTH;break;
            case ORIGINAL: case PAINTED:layout=id;break;
            case FRAMING:focus=!focus;break;
            case FLIP:spinning=false;angle+=Math.PI;break;
            case PLAY:playing=!playing;break;
            case FORWARD: case REVERSE: case CHANGE: case EAT: case DRINK:
            case TABAN: case HELM: case STOP: case KICK: case EXHAUSTED: case OVERBOARD: case CYCLE:
                pin(v);
                clip.select(id);
                if((clip.cycling()||clip.maneuver())&&seat<4){seat+=4;arrange(v);}
                if(id==CYCLE)playing=true;
                if(playing)clip.seek(0);
                else if(id==EXHAUSTED||id==OVERBOARD)clip.seek(.5);
                prepared=false;break;
            case FROM:pin(v);v.raft.preview=Clip.next(v.raft.preview);prepared=false;break;
            case TO:pin(v);clip.nextTarget(v.raft.preview);prepared=false;break;
            case SWAP:pin(v);v.raft.preview=clip.swap(v.raft.preview);prepared=false;break;
            case SPIN:spinning=!spinning;break;
            case SEAT:seat^=1;arrange(v);break;
            case PREV:case NEXT:
                hero=(hero+(id==NEXT?1:Crew.TEAM.length-1))%Crew.TEAM.length;
                arrange(v);break;
        }
    }
    void key(int key,RiverView v){
        if(key==SPACE)action(PLAY,v);
        if(key==COMMA||key==PERIOD)action(key==COMMA?PREV:NEXT,v);
        if(key==Z)action(FRAMING,v);
        if(key==B)action(layout==PAINTED?ORIGINAL:PAINTED,v);
        if(key==NUM_1)action(ORIGINAL,v);
        if(key==NUM_2)action(PAINTED,v);
        if(key==NUM_3)action(BOTH,v);
        if(key==NUM_4)action(CHANGE,v);
        if(key==NUM_5)action(EAT,v);
        if(key==NUM_6)action(DRINK,v);
        if(key==T)action(TABAN,v);
        if(key==NUM_7)action(HELM,v);
        if(key==NUM_8)action(STOP,v);
        if(key==NUM_9)action(KICK,v);
        if(key==E)action(EXHAUSTED,v);
        if(key==O)action(OVERBOARD,v);
        if(key==NUM_0)action(CYCLE,v);
        if(key==LEFT||key==RIGHT)spinning=false;
        if(key==UP||key==DOWN)action(key==UP?FORWARD:REVERSE,v);
    }
    void press(double x,double y,int finger){
        if(Math.abs(y-sliderY)<(sliderY>200?48:24)&&x>left-22&&x<right+22){
            slider=finger; playing=spinning=false;
            drag(x,finger,1);
        }else{
            spinning=false;orbit=finger;lastX=x;
        }
    }
    void drag(double x,int finger,double width){
        if(slider==finger){
            clip.seek((x-left)/(right-left));prepared=false;
        }else if(orbit==finger){
            angle+=(x-lastX)*2*Math.PI/width;lastX=x;
        }
    }
    void release(int finger){
        if(finger==slider)slider=-1;
        if(finger==orbit)orbit=-1;
    }
    void tick(double dt,Layer base){
        if(spinning)angle+=dt*.39;
        if(Gdx.input.isKeyPressed(LEFT))angle-=dt*1.2;
        if(Gdx.input.isKeyPressed(RIGHT))angle+=dt*1.2;
        if(playing){legTime+=dt;clip.advance(hero,base,dt);prepared=false;}
    }
    private void pane(Paint p,RiverView v,double x,double y,double w,double h,boolean art){
        double u=x+w*.5,mid=y+h*.48;
        float bottom=pack(0x102f35,1),top=pack(0x305b5b,1);
        p.gradient(x,y,x+w,y,x+w,y+h,x,y+h,bottom,bottom,top,top);
        p.batch.flush();
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        double sx=Gdx.graphics.getWidth()/p.w,sy=Gdx.graphics.getHeight()/p.h;
        HdpiUtils.glScissor((int)Math.round(x*sx),(int)Math.round(y*sy),
            (int)Math.round(w*sx),(int)Math.round(h*sy));
        for(int j=0;j<2;j++){
            double r=Math.min(w*.447,h*.62)*(1+j*.068);
            for(int i=0;i<96;i++){
                double a=i*Math.PI/48,b=a+Math.PI/48;
                p.line(u+r*Math.sin(a),mid+.65*r*Math.cos(a),u+r*Math.sin(b),
                    mid+.65*r*Math.cos(b),1.4,MINT,j==0?.26:.09);
            }
        }
        v.compare(angle,seat,focus,art,u,mid,w,h-35);
        if(!focus){
            double hx=v.raft.headX[seat],hy=v.raft.headY[seat]+Math.min(w/6.36,h/4.92)*.33;
            p.line(hx-7,hy+7,hx,hy,6,INK,1);
            p.line(hx+7,hy+7,hx,hy,6,INK,1);
            p.line(hx-7,hy+7,hx,hy,3,GOLD,1);
            p.line(hx+7,hy+7,hx,hy,3,GOLD,1);
        }
        p.batch.flush();
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        double labelWidth=art?158:136;
        p.box(x+14,y+h-50,labelWidth,37,13,INK,.94);
        p.mid(art?t("Рисунок"):t("Эскиз"),x+14+labelWidth*.5,y+h-31,21,art?GOLD:IVORY);
        if(clip.maneuver()&&clip.task!=StudyManeuver.EXHAUSTED&&clip.task!=StudyManeuver.OVERBOARD){
            boolean push=clip.task==StudyManeuver.PUSH;
            boolean turned=!push&&v.b.rudderTurn(seat)>.5;
            String hint=push?t("Толчок ногами")+"  0.5x":turned?t("Лопасть вдоль лодки"):
                    v.b.planted(seat)&&v.b.bladeZ(seat)<.12?t("Лопасть поперёк"):t("Весло над водой");
            double size=Math.min(267,w-labelWidth-52);
            p.box(x+w-14-size,y+h-50,size,37,13,INK,.94);
            boolean mark=!push&&v.b.planted(seat)&&v.b.bladeZ(seat)<.12;
            if(mark)p.bladeMark(x+w-size+5,y+h-31,turned);
            p.midFit(hint,x+w-14-size*.5+(mark?12:0),y+h-31,21,turned?GOLD:MINT,size-(mark?42:18));
        }
    }
    private static String label(Layer layer){
        return t(layer==Layer.DAY?"Куртка":layer==Layer.RAIN?"Дождевик":"Купальный костюм");
    }
    private void outfits(UshuGame g,Paint p,Layer source,double x,double y,double w,double h){
        if(clip.task!=CrewLife.CHANGE){
            g.layers(x,y,w,h,source);
            return;
        }
        double width=(w-h*1.34)*.5,c=x+w*.5,m=y+h*.5;
        g.button(FROM,label(source),x,y,width,h,false);
        g.button(TO,label(clip.destination(source)),x+w-width,y,width,h,true);
        g.hit(SWAP,c-h*.58,y,h*1.16,h);
        p.box(c-h*.5,y,h,h,h*.3,0x204547,1);
        p.line(c-h*.26,m,c+h*.24,m,h*.075,IVORY,1);
        p.line(c+h*.25,m,c+h*.06,m+h*.18,h*.075,IVORY,1);
        p.line(c+h*.25,m,c+h*.06,m-h*.18,h*.075,IVORY,1);
    }
    private void paddles(UshuGame g,double x,double y,double w,double h){
        double gap=h*.14,span=w-gap*4;
        boolean rowing=clip.task==CrewLife.IDLE;
        g.button(FORWARD,t("Гребок вперёд"),x,y,span*.244,h,rowing&&!clip.reverse);
        g.button(REVERSE,t("Гребок назад"),x+span*.244+gap,y,span*.223,h,rowing&&clip.reverse);
        g.button(TABAN,t("Табан"),x+span*.467+gap*2,y,span*.128,h,clip.task==StudyManeuver.PLANT);
        g.button(HELM,t("Руль"),x+span*.595+gap*3,y,span*.114,h,clip.task==StudyManeuver.RUDDER);
        g.button(STOP,t("Остановка рулём"),x+span*.709+gap*4,y,span*.291,h,clip.task==StudyManeuver.BRAKE);
    }
    private void breaks(UshuGame g,double x,double y,double w,double h){
        double gap=h*.14,span=w-5*gap;
        g.button(CHANGE,t("Переодевание"),x,y,span*.223,h,clip.task==CrewLife.CHANGE);
        g.button(EAT,t("Перекус"),x+span*.223+gap,y,span*.145,h,clip.task==CrewLife.EAT);
        g.button(DRINK,t("Питьё"),x+span*.368+2*gap,y,span*.106,h,clip.task==CrewLife.DRINK);
        g.button(KICK,t("Толчок ногами"),x+span*.474+3*gap,y,span*.224,h,clip.task==StudyManeuver.PUSH);
        g.button(OVERBOARD,t("За бортом"),x+span*.698+4*gap,y,span*.17,h,clip.task==StudyManeuver.OVERBOARD);
        g.button(EXHAUSTED,t("Без сил"),x+span*.868+5*gap,y,span*.132,h,clip.task==StudyManeuver.EXHAUSTED);
    }
    private String cycleLabel(){
        return clip.cycling()?t("По кругу")+"   "+clip.count():t("По кругу");
    }
    void render(UshuGame g,Paint p,RiverView v){
        double phase=clip.phase;
        Layer source=clip.source(v.raft.preview);
        if(!prepared||preparedSource!=source){
            v.raft.studyLayer=source;
            if(clip.maneuver()){
                t=v.raft.maneuver(seat,clip.task,phase);
            }else{
                // Only the selected paddler pauses. The others keep their normal cadence.
                double stroke=clip.task==CrewLife.IDLE?phase:(phase*clip.seconds(hero,v.raft.preview)*.48)%1;
                t=v.raft.pose(stroke,clip.reverse);
                v.raft.previewTask(seat,clip.task,clip.destination(source),phase);
            }
            preparedSource=source;
            prepared=true;
        }
        v.now=t;
        // Unlike the looped paddle phase, this clock spans many strokes.
        v.raft.studyTime=legTime;
        double w=p.w,h=p.h,c=w*.5,top=h-72,pad=22,bottom=192;
        boolean tall=h>w*1.16,stacked=tall&&layout==BOTH;
        p.rect(0,0,w,h,0x0f282d,1);
        if(tall){
            bottom=530;
            g.button(PREV,"<",22,h-136,73,110,false);
            p.mid(t(Crew.TEAM[hero].name),190,h-80,36,IVORY);
            g.button(NEXT,">",283,h-136,71,110,false);
            g.button(FRAMING,focus?t("Весь катамаран"):t("Крупный план"),w-709,h-136,409,110,false);
            g.button(UshuGame.RETURN,t("Назад"),w-280,h-136,258,110,false);
            double width=(w-2*pad-32)/3;
            g.button(BOTH,boat?t("Сравнить"):t("Рядом"),pad,h-256,width,100,layout==BOTH);
            g.button(ORIGINAL,t("Эскиз"),pad+width+16,h-256,width,100,layout==ORIGINAL);
            g.button(PAINTED,t("Рисунок"),pad+2*width+32,h-256,width,100,layout==PAINTED);
        }else{
            g.button(PREV,"<",pad,top-1,43,53,false);
            p.mid(t(Crew.TEAM[hero].name),pad+105,top+27,26,IVORY);
            g.button(NEXT,">",pad+166,top-1,43,53,false);
            g.button(BOTH,boat?t("Сравнить"):t("Рядом"),c-297,top-1,110,53,layout==BOTH);
            g.button(ORIGINAL,t("Эскиз"),c-179,top-1,114,53,layout==ORIGINAL);
            g.button(PAINTED,t("Рисунок"),c-57,top-1,134,53,layout==PAINTED);
            g.button(FRAMING,focus?t("Весь катамаран"):t("Крупный план"),c+95,top-1,217,53,false);
            g.button(UshuGame.RETURN,t("Назад"),w-166,top-1,142,53,false);
        }
        if(tall)outfits(g,p,source,pad,h-364,w-2*pad,92);
        double H=h-bottom-(tall?384:92);
        if(layout==BOTH){
            double W=stacked?w-2*pad:c-pad-4,L=stacked?(H-8)*.5:H;
            pane(p,v,pad,stacked?bottom+L+8:bottom,W,L,false);
            pane(p,v,stacked?pad:c+4,bottom,W,L,true);
        }else pane(p,v,pad,bottom,w-2*pad,H,layout==PAINTED);
        int deg=(int)Math.round(Turn.angle(angle)*360/Turn.COUNT)%360;
        boolean timed=clip.task!=CrewLife.IDLE&&!clip.maneuver();
        double duration=clip.seconds(hero,v.raft.preview);
        String readout=timed?(int)Math.round(phase*duration)+" / "+(int)Math.round(duration)+t(" с"):
                (tall?"":t("Фаза "))+(int)Math.round(phase*100)+" %";
        if(tall){
            left=232;right=w-42;sliderY=474;
            p.midFit(readout,112,sliderY,36,IVORY,178);
            paddles(g,pad,334,w-2*pad,91);
            breaks(g,pad,228,w-2*pad,91);
            g.button(PLAY,playing?t("Пауза"):t("Пуск"),22,122,220,91,true);
            g.button(CYCLE,cycleLabel(),257,122,410,91,clip.cycling());
            g.button(SPIN,spinning?t("Стоп поворот"):t("Вращать"),682,122,w-704,91,false);
            g.button(SEAT,(seat&1)==1?t("Сесть слева"):t("Сесть справа"),22,16,390,91,false);
            g.button(FLIP,t("Угол ")+deg+"  +180",427,16,345,91,false);
            g.button(BACK_TO_GAME,t("На реку"),787,16,w-809,91,false);
        }else{
            g.button(FLIP,t("Угол ")+deg+"  +180",w-218,137,194,43,false);
            outfits(g,p,source,w-714,137,480,43);
            p.midFit(readout,89,158,21,IVORY,133);
            left=171;right=w-744;sliderY=158;
            double span=Math.min(1420,w-2*pad),x=c-span*.5;
            paddles(g,x,76,span*.525,49);
            breaks(g,x+span*.525+8,76,span*.475-8,49);
            span-=40;
            g.button(PLAY,playing?t("Пауза"):t("Пуск"),x,15,span*.135,49,true);
            g.button(CYCLE,cycleLabel(),x+span*.135+10,15,span*.245,49,clip.cycling());
            g.button(SPIN,spinning?t("Стоп поворот"):t("Вращать"),x+span*.38+20,15,span*.23,49,false);
            g.button(SEAT,(seat&1)==1?t("Сесть слева"):t("Сесть справа"),x+span*.61+30,15,span*.23,49,false);
            g.button(BACK_TO_GAME,t("На реку"),x+span*.84+40,15,span*.16,49,false);
        }
        double sx=left+(right-left)*phase,r=tall?23:12;
        p.line(left,sliderY,right,sliderY,r*.5,0x477376,1);
        p.line(left,sliderY,sx,sliderY,r*.5,GOLD,1);
        p.oval(sx,sliderY,r,r,GOLD,1);p.oval(sx,sliderY,r*.4,r*.4,INK,1);
    }
}
