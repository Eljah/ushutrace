package ru.eljah.ushu;

import static ru.eljah.ushu.Paint.*;

/** Light scatter and rain streaks in camera space. UI is painted afterwards. */
final class Atmosphere {
    static void draw(Paint p,Weather weather,double now){
        double w=p.w,h=p.h;
        if(weather==Weather.SUN)return;
        if(weather==Weather.CLOUD){
            p.rect(0,0,w,h,0x375475,.115);
            return;
        }
        if(weather==Weather.FOG){
            float low=pack(0xb0c8c6,.13),high=pack(0xd9e1d9,.58);
            p.gradient(0,0,w,0,w,h,0,h,low,low,high,high);
            for(int i=0;i<5;i++){
                double t=now*.28+i*31.7;
                double y=h*(.56+i*.095+Math.cos(t)*.044);
                double r=y-h*.17,s=y+h*.17;
                double skew=Math.sin(t*.63)*h*.12;
                float none=pack(0xf8eee4,0),fog=pack(0xf8eee4,.093);
                p.gradient(0,r,w,r+skew,w,y+skew,0,y,none,none,fog,fog);
                p.gradient(0,y,w,y+skew,w,s+skew,0,s,fog,fog,none,none);
            }
            return;
        }
        p.rect(0,0,w,h,0x192d4a,.185);
        int count=(int)Math.min(420,190*w/1280*h/720);
        for(int i=0;i<count;i++){
            double depth=RiverView.noise(139*i+374);
            double lifetime=now*(1.38+depth*.52)+RiverView.noise(233*i+7);
            double progress=lifetime-Math.floor(lifetime);
            double x=(w+230)*RiverView.noise(i*391+(int)lifetime*5+409)-progress*180;
            double y=(h+40)*(1-progress);
            double length=(8+depth*21)*(h/720);
            p.line(x,y,x-length*.245,y-length,.7+depth*.8,0xe3eff5,.13+depth*.24);
        }
    }
    static void icon(Paint p,Weather weather,double x,double y,double size){
        double s=size/36;
        if(weather.sky()==Weather.SUN){
            for(int i=0;i<8;i++){
                double sn=Math.sin(i*Math.PI/4)*s,cs=Math.cos(i*Math.PI/4)*s;
                p.line(x+cs*11,y+sn*11,x+cs*16,y+sn*16,2*s,weather.icon,1);
            }
            p.oval(x,y,8*s,8*s,weather.icon,1);
            if(weather==Weather.HOT)p.oval(x,y,4*s,4*s,0xffe287,1);
        }else if(weather==Weather.FOG){
            for(int i=-1;i<=1;i++)
                p.box(x+(-14+i*3)*s,y+(i*7-2)*s,s*28,s*4,2*s,weather.icon,1);
        }else{
            double v=y+(weather==Weather.RAIN?5:0)*s;
            p.box(x-15*s,v-7*s,30*s,11*s,5*s,weather.icon,1);
            p.oval(x+2*s,v+2*s,9*s,9*s,weather.icon,1);
            p.oval(x-8*s,v,6*s,6*s,weather.icon,1);
            if(weather==Weather.RAIN)
                for(int i=-1;i<=1;i++)
                    p.line(x+(i*8+2)*s,y-5*s,x+(i*8-1)*s,y-12*s,2.5*s,weather.icon,1);
        }
    }
}
