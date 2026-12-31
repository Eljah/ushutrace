package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import static ru.eljah.ushu.Paint.*;
import static com.badlogic.gdx.Input.Keys.*;

/** One physical pose, two renderers. No saved seats or recordings are changed here. */
final class Comparison {
    static final int OPEN=-1,BACK_TO_GAME=-2;
    private static final int BOTH=-3,ORIGINAL=-4,PAINTED=-5,FRAMING=-6,FLIP=-7,
        PLAY=-8,FORWARD=-9,REVERSE=-10,SPIN=-11,SEAT=-12,PREV=-14,NEXT=-15;
    private int layout=BOTH,seat=1,slider=-1,orbit=-1,hero;
    private final int[] original=new int[6];
    void selectHero(String s){
        hero=(int)Math.max(0,Math.min(Crew.TEAM.length-1,number(s,0)));
    }
    private double phase=.25,angle=Math.PI*.77,lastX,t,legTime;
    private boolean reverse,focus=true,playing=true,spinning=true,prepared,previousStyle;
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
        if("left".equals(side)||"right".equals(side))degrees="left".equals(side)?"270":"90";
        spinning=degrees==null&&stage==null;
        angle=Math.toRadians(number(degrees,138)%360);
        phase=Math.max(0,Math.min(1,number(stage,.25)));
        playing=stage==null;
        legTime=Math.max(0,Math.min(86400,number(seconds,0)));
        reverse="reverse".equals(motion);
        layout="game".equals(mode)?ORIGINAL:"art".equals(mode)?PAINTED:BOTH;
        focus=!"boat".equals(zoom);
    }
    void enter(RiverView v,Crew temp){
        previousStyle=v.raft.drawn;cast=temp;
        v.raft.comparison=cast;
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
    void action(int id,RiverView v){
        switch(id){
            case BOTH: case ORIGINAL: case PAINTED:layout=id;break;
            case FRAMING:focus=!focus;break;
            case FLIP:spinning=false;angle+=Math.PI;break;
            case PLAY:playing=!playing;break;
            case FORWARD: case REVERSE:reverse=id==REVERSE;prepared=false;break;
            case SPIN:spinning=!spinning;break;
            case SEAT:seat=1-seat;arrange(v);break;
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
            phase=Math.max(0,Math.min(1,(x-left)/(right-left)));prepared=false;
        }else if(orbit==finger){
            angle+=(x-lastX)*2*Math.PI/width;lastX=x;
        }
    }
    void release(int finger){
        if(finger==slider)slider=-1;
        if(finger==orbit)orbit=-1;
    }
    void tick(double dt){
        if(spinning)angle+=dt*.39;
        if(Gdx.input.isKeyPressed(LEFT))angle-=dt*1.2;
        if(Gdx.input.isKeyPressed(RIGHT))angle+=dt*1.2;
        if(playing){legTime+=dt;phase=(phase+dt*.48)%1;prepared=false;}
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
    }
    void render(UshuGame g,Paint p,RiverView v){
        if(!prepared){t=v.raft.pose(phase,reverse);prepared=true;}
        v.now=t;
        // Unlike the looped paddle phase, this clock spans many strokes.
        v.raft.studyTime=legTime;
        double w=p.w,h=p.h,c=w*.5,top=h-72,pad=22,bottom=142;
        boolean tall=h>w*1.16,stacked=tall&&layout==BOTH;
        p.rect(0,0,w,h,0x0f282d,1);
        if(tall){
            bottom=320;
            g.button(PREV,"<",22,h-136,73,110,false);
            p.mid(t(Crew.TEAM[hero].name),190,h-80,36,IVORY);
            g.button(NEXT,">",283,h-136,71,110,false);
            g.button(FRAMING,focus?t("Весь катамаран"):t("Крупный план"),w-709,h-136,409,110,false);
            g.button(UshuGame.RETURN,t("Назад"),w-280,h-136,258,110,false);
            double width=(w-2*pad-32)/3;
            g.button(BOTH,t("Рядом"),pad,h-256,width,100,layout==BOTH);
            g.button(ORIGINAL,t("Эскиз"),pad+width+16,h-256,width,100,layout==ORIGINAL);
            g.button(PAINTED,t("Рисунок"),pad+2*width+32,h-256,width,100,layout==PAINTED);
        }else{
            g.button(PREV,"<",pad,top-1,43,53,false);
            p.mid(t(Crew.TEAM[hero].name),pad+105,top+27,26,IVORY);
            g.button(NEXT,">",pad+166,top-1,43,53,false);
            g.button(BOTH,t("Рядом"),c-297,top-1,110,53,layout==BOTH);
            g.button(ORIGINAL,t("Эскиз"),c-179,top-1,114,53,layout==ORIGINAL);
            g.button(PAINTED,t("Рисунок"),c-57,top-1,134,53,layout==PAINTED);
            g.button(FRAMING,focus?t("Весь катамаран"):t("Крупный план"),c+95,top-1,217,53,false);
            g.button(UshuGame.RETURN,t("Назад"),w-166,top-1,142,53,false);
        }
        if(tall)g.layers(pad,h-364,w-2*pad,92);
        double H=h-bottom-(tall?384:92);
        if(layout==BOTH){
            double W=stacked?w-2*pad:c-pad-4,L=stacked?(H-8)*.5:H;
            pane(p,v,pad,stacked?bottom+L+8:bottom,W,L,false);
            pane(p,v,stacked?pad:c+4,bottom,W,L,true);
        }else pane(p,v,pad,bottom,w-2*pad,H,layout==PAINTED);
        int deg=(int)Math.round(Turn.angle(angle)*360/Turn.COUNT)%360;
        if(tall){
            left=202;right=w-42;sliderY=262;
            p.text((int)Math.round(phase*100)+" %",36,sliderY,36,IVORY);
            g.button(PLAY,playing?t("Пауза"):t("Пуск"),22,122,253,91,true);
            g.button(FORWARD,t("Гребок"),290,122,253,91,!reverse);
            g.button(REVERSE,t("Табан"),558,122,210,91,reverse);
            g.button(BACK_TO_GAME,t("На реку"),783,122,w-805,91,false);
            g.button(SPIN,spinning?t("Стоп поворот"):t("Вращать"),22,16,326,91,false);
            g.button(FLIP,t("Угол ")+deg+"  +180",363,16,321,91,false);
            g.button(SEAT,seat==1?t("Сесть слева"):t("Сесть справа"),699,16,w-721,91,false);
        }else{
            g.button(FLIP,t("Угол ")+deg+"  +180",w-218,89,194,43,false);
            g.layers(w-714,89,480,43);
            p.text(t("Фаза ")+(int)Math.round(phase*100)+" %",pad+5,110,21,IVORY);
            left=171;right=w-744;sliderY=110;
            double x=c-515;
            g.button(PLAY,playing?t("Пауза"):t("Пуск"),x,19,127,55,true);
            g.button(FORWARD,t("Гребок"),x+137,19,127,55,!reverse);
            g.button(REVERSE,t("Табан"),x+272,19,116,55,reverse);
            g.button(SPIN,spinning?t("Стоп поворот"):t("Вращать"),x+405,19,205,55,false);
            g.button(SEAT,seat==1?t("Сесть слева"):t("Сесть справа"),x+619,19,215,55,false);
            g.button(BACK_TO_GAME,t("На реку"),x+856,19,174,55,false);
        }
        double sx=left+(right-left)*phase,r=tall?23:12;
        p.line(left,sliderY,right,sliderY,r*.5,0x477376,1);
        p.line(left,sliderY,sx,sliderY,r*.5,GOLD,1);
        p.oval(sx,sliderY,r,r,GOLD,1);p.oval(sx,sliderY,r*.4,r*.4,INK,1);
    }
}
