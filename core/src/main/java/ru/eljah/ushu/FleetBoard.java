package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;
import static ru.eljah.ushu.Paint.*;
import static java.lang.Math.*;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.Boat;

/** The full course is sampled once. The table and the heading arrows are live. */
final class FleetBoard {
    private Fleet match;
    private final double[] x=new double[521],y=new double[x.length];
    private double cx,cy,scale;
    private void chart(Fleet f){
        match=f;
        Flow r=f.races[0].river;
        double west=Double.MAX_VALUE,south=west,east=-west,north=-west;
        for(int j=0;j<x.length;j++){
            double s=f.start+(f.finish-f.start)*j/(x.length-1),d=r.center(s);
            x[j]=r.east(d,s);y[j]=r.north(d,s);
            west=min(west,x[j]);east=max(east,x[j]);south=min(south,y[j]);north=max(north,y[j]);
        }
        cx=(west+east)*.5;cy=(south+north)*.5;
        scale=min(264/max(1,east-west),375/max(1,north-south));
    }
    private static String state(Fleet f,int i){
        if(f.night(i))return "Ночёвка";
        if(f.moored(i))return "Зачалились";
        if(f.races[i].done)return f.rank(i)==0?"Все стоянки позади":"Финиш";
        if(f.onBank(i))return "Стапель";
        ShoreStop stop=f.stops[i];
        if(stop.ashore())return stop.repairing()?"Ремонт":stop.eating()?"Обед":"Сушка";
        if(stop.approaching())return "К берегу";
        if(f.orders[i].enjoying)return "Дрейф";
        return "На воде";
    }
    void draw(Paint p,Fleet f,double w,double h){
        if(match!=f)chart(f);
        double a=w*.5-490,b=h*.5,mx=a+157;
        p.rect(0,0,w,h,0x041615,.69);
        p.box(a-18,b-309,1016,618,25,INK,.99);
        p.textFit(t("Карта гонки")+"  ·  "+t(f.tour==null?Fleet.TITLES[f.mode]:"Три дня на Юшуте")+
                (f.equalCrews?"  ·  "+t("Равные экипажи"):""),a+10,b+262,29,IVORY,760);
        p.box(a,b-209,314,423,20,0x123d42,1);
        for(int j=1;j<x.length;j++)p.line(mx+(x[j-1]-cx)*scale,b+(y[j-1]-cy)*scale,
                mx+(x[j]-cx)*scale,b+(y[j]-cy)*scale,4,0x63bebe,.88);
        for(int j=0;j<2;j++){
            int k=j*(x.length-1);
            p.oval(mx+(x[k]-cx)*scale,b+(y[k]-cy)*scale,6,6,j==0?MINT:GOLD,1);
        }
        String[] heads={"Место","Лодка","В пути","Состояние","Повороты","Темп","Ритм","Время"};
        int[] col={356,420,499,607,718,795,856,938};
        for(int j=0;j<heads.length;j++)p.midFit(t(heads[j]),a+col[j],b+207,17,MINT,j<2||j==5||j==6?59:90);
        for(int n=0;n<f.races.length;n++){
            int i=(n+f.viewer+1)%f.races.length;
            Race r=f.races[i];Boat q=r.boat;
            int color=i==f.viewer?GOLD:f.crews[i].outfit(0).jacket.colour;
            double px=mx+(q.x-cx)*scale,py=b+(q.y-cy)*scale;
            double ux=sin(q.yaw),uy=cos(q.yaw);
            p.line(px,py,px+20*ux,py+20*uy,4,color,1);
            p.oval(px,py,11,11,color,1);
            p.oval(px,py,8,8,INK,1);
            p.mid(""+(i+1),px,py,14,IVORY);
            double v=b+159-i*48;
            if(i==f.viewer)p.box(a+325,v-20,660,41,9,0x30554e,1);
            int rank=f.rank(i);
            p.mid(rank==0?"–":""+rank,a+col[0],v,20,GOLD);
            p.oval(a+col[1]-19,v,8,8,color,1);
            p.mid("#"+(i+1),a+col[1]+10,v,20,IVORY);
            double d=max(0,r.station-f.start);
            p.midFit(d<1000?(int)d+t(" м"):StageBrief.km(d)+t(" км"),a+col[2],v,17,IVORY,91);
            p.midFit(t(state(f,i)),a+col[3],v,17,MINT,112);
            boolean auto=f.autoHelm(i)&&!f.onBank(i);
            PacePractice log=f.helm(i).notebook;
            p.mid(auto?f.helmSkill(i)+"%":"–",a+col[4],v,18,IVORY);
            p.mid(auto?log.paceSkill()+"%":"–",a+col[5],v,18,IVORY);
            p.mid(auto?log.rhythmSkill()+"%":"–",a+col[6],v,18,IVORY);
            double secs=f.tour==null?r.time:f.tour.score(i)/60.;
            p.midFit(UshuGame.time(secs),a+col[7],v,18,IVORY,93);
        }
        if(f.tour!=null){
            int id=f.viewer;
            String line=t("День ")+(f.day[id]+1)+"   ·   "+t("Вехи ")+f.races[id].milestones+
                    " / "+f.races[id].totalMilestones()+"   ·   "+t("Обед")+" "+f.tour.meals[id]+" / 3";
            for(int j=0;j<3;j++)if(f.tour.times[id][j]>0)line+="     "+(j+1)+"   "+UshuGame.time(f.tour.times[id][j]/60.);
            p.midFit(line,a+490,b-236,21,MINT,956);
            p.midFit(t("Старт раздельный. Итоговое место зависит от времени каждой лодки в пути."),a+490,b-278,19,IVORY,956);
        }else p.midFit(t("Лодка")+"  #"+(f.viewer+1)+"    ·    "+t("Соперники")+"  "+(f.races.length-1),a+490,b-256,21,MINT,950);
    }
}
