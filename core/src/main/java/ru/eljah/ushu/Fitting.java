package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import static ru.eljah.ushu.Language.t;
import static ru.eljah.ushu.Paint.*;

/** Edit a seat's three independent articles on the actual turning, paddling model. */
final class Fitting {
    static final int OPEN=-250;
    private static final int JACKET=-260,PANTS=-270,BOOTS=-280,SEAT=-290;
    boolean article(int id){return id>=BOOTS&&id<OPEN;}

    int choose(int id,int seat,Crew crew){
        if(id>=SEAT&&id<SEAT+6)return id-SEAT;
        Outfit kit=crew.outfit(seat);
        if(id>=JACKET&&id<JACKET+Outfit.JACKETS.length)kit.jacket=Outfit.JACKETS[id-JACKET];
        else if(id>=PANTS&&id<PANTS+Outfit.PANTS.length)kit.pants=Outfit.PANTS[id-PANTS];
        else if(id>=BOOTS&&id<BOOTS+Outfit.BOOTS.length)kit.boots=Outfit.BOOTS[id-BOOTS];
        else return seat;
        kit.save(crew.prefs,seat);
        crew.prefs.flush();
        return seat;
    }

    private void choices(UshuGame game,Paint p,double x,double y,double w,double z,
                         String name,Outfit.Item[] list,Outfit.Item selected,int first,int columns){
        p.text(t(name),x,y,22*z,GOLD);
        double step=(w+10)/columns;
        for(int i=0;i<list.length;i++){
            Outfit.Item item=list[i];
            double a=x+i%columns*step,b=y-(66+i/columns*56)*z;
            boolean on=selected==item;
            p.box(a,b,step-10,48*z,12,on?GOLD:0x224c50,1);
            p.oval(a+22*z,b+24*z,13*z,13*z,on?INK:MINT,1);
            p.oval(a+22*z,b+24*z,11*z,11*z,item.colour,1);
            p.line(a+16*z,b+20*z,a+27*z,b+28*z,3*z,item.trim,1);
            p.textFit(t(item.name),a+44*z,b+24*z,21*z,on?INK:IVORY,step-54*z-12);
            game.hit(first+i,a,b,step-10,48*z);
        }
    }

    void render(UshuGame game,Paint p,RiverView v,Crew crew,int seat,double angle,double t0){
        boolean tall=p.h>p.w*1.15;
        double width=Math.min(1440,p.w-64),x=(p.w-width)*.5;
        double z=tall?Math.min(1.82,(p.h-520)/710):1;
        double top=p.h-30,bottom=24;
        p.rect(0,0,p.w,p.h,0x0b272b,1);
        double pickerX=x+width-318*z;
        p.textFit(t("Одежда")+"   ·   "+t(crew.at(seat).name),x,top-25*z,35*z,IVORY,pickerX-x-16*z);
        game.button(UshuGame.RETURN,t("Назад"),x+width-155*z,top-54*z,155*z,54*z,false);
        game.languagePicker(pickerX,top-54*z,152*z,54*z);
        for(int i=0;i<6;i++){
            double step=width/(tall?3:6),a=x+i%(tall?3:6)*step,b=bottom+(tall?1-i/3:0)*76*z;
            p.box(a,b,step-9,68*z,14,i==seat?GOLD:0x20474b,1);
            p.image(p.heads[crew.seats[i]],a+9*z,b+9*z,50*z,50*z,0xffffff,1);
            p.textFit(t(crew.at(i).name),a+65*z,b+40*z,20*z,i==seat?INK:IVORY,step-71*z-13);
            Outfit kit=crew.outfit(i);
            p.rect(a+66*z,b+14*z,22*z,7*z,kit.jacket.colour,1);
            p.rect(a+91*z,b+14*z,22*z,7*z,kit.pants.colour,1);
            p.rect(a+116*z,b+14*z,22*z,7*z,kit.boots.colour,1);
            game.hit(SEAT+i,a,b,step-9,68*z);
        }
        double panel=tall?width:Math.min(540,width*.46);
        double u=x+width-panel;
        double y=tall?bottom+570*z:p.h*.5+219;
        Outfit kit=crew.outfit(seat);
        choices(game,p,u,y,panel,z,"Куртка",Outfit.JACKETS,kit.jacket,JACKET,2);
        choices(game,p,u,y-204*z,panel,z,"Брюки",Outfit.PANTS,kit.pants,PANTS,2);
        choices(game,p,u,y-355*z,panel,z,"Обувь",Outfit.BOOTS,kit.boots,BOOTS,3);
        double b=tall?y+36*z:bottom+86,sw=tall?width:width-panel-24;
        game.layers(x,b,sw,48*z);
        b+=58*z;
        double sh=top-73*z-b;
        float low=pack(0x133638,1),high=pack(0x376364,1);
        p.gradient(x,b,x+sw,b,x+sw,b+sh,x,b+sh,low,low,high,high);
        p.batch.flush();
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        double sx=Gdx.graphics.getWidth()/p.w,sy=Gdx.graphics.getHeight()/p.h;
        HdpiUtils.glScissor((int)(x*sx),(int)(b*sy),(int)(sw*sx),(int)(sh*sy));
        boolean art=v.raft.drawn;
        v.now=t0;
        v.compare(angle,seat,true,true,x+sw*.5,b+sh*.45,sw,sh-26);
        p.batch.flush();
        v.raft.solo=false;
        v.raft.drawn=art;
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        p.box(x+12,b+12,Math.min(sw-22,321*z),42*z,10,INK,.92);
        p.textFit(t("Потяни, чтобы повернуть"),x+26,b+33*z,19*z,MINT,Math.min(sw-48,294*z));
    }
}
