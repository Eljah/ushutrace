package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import ru.eljah.ushu.sim.Boat;

/** Slot order, facing the bow: port/starboard, repeated fore to aft. */
final class Crew {
    enum Swimwear { BIKINI, BOARD_SHORTS }

    static final class Friend {
        final Swimwear swimwear;
        final String name, role, detail;
        final int age, trips, kg, power, skill, hat;
        Friend(String name, String role, String detail, int age, int trips, int kg,
               int power, int skill, int hat, Swimwear swimwear) {
            this.name=name; this.role=role; this.detail=detail;
            this.age=age; this.trips=trips; this.kg=kg;
            this.power=power; this.skill=skill;
            this.hat=hat;this.swimwear=swimwear;
        }
    }

    static final Friend[] TEAM = {
        new Friend("Лейсан","Заводила","Спорит с картой. Задаёт чёткий ритм.",22,8,60,98,112,0xe54e31,Swimwear.BIKINI),
        new Friend("Булат","Штурман","Молчун. Умеет выправить курс за гребок.",25,14,82,111,110,0x3367a7,Swimwear.BOARD_SHORTS),
        new Friend("Аня","Фотограф","Восторженная. Налегает на весло с азартом.",20,1,58,104,83,0xffb926,Swimwear.BIKINI),
        new Friend("Егор","Механик","Педант. Одинаково точен на обоих бортах.",23,5,68,90,108,0x77914b,Swimwear.BOARD_SHORTS),
        new Friend("Ильдар","Спринтер","Не умеет ждать. Гребёт мощно и широко.",21,3,79,119,91,0xde382e,Swimwear.BOARD_SHORTS),
        new Friend("Зиля","Капитан","Невозмутима. Выверяет каждый зацеп.",26,21,65,94,120,0xc28dbc,Swimwear.BIKINI),
        new Friend("Глеб","Скалолаз","Добряк. Вытянет с мели, воду ещё изучает.",27,2,91,120,86,0x352b32,Swimwear.BOARD_SHORTS),
        new Friend("Аида","Байдарочница","Любит риск. Точно кладёт весло в дугу.",24,11,71,107,115,0x4d79af,Swimwear.BIKINI),
        new Friend("Гульназ","Краевед","Наблюдательна. Лёгкая рука, бережёт силы.",20,4,54,84,107,0xffdfad,Swimwear.BIKINI)
    };

    final int[] seats = {0,1,2,3,4,5};
    final Preferences prefs;
    private final Outfit[] outfits=new Outfit[6];
    Outfit outfit(int seat){return outfits[seat];}
    Crew(int jacket){
        prefs=null;
        for(int i=0;i<6;i++)outfits[i]=new Outfit(jacket,i);
    }
    Crew(Preferences prefs) {
        this.prefs=prefs;
        for(int i=0;i<6;i++){
            outfits[i]=new Outfit(prefs,i);
            int id=prefs.getInteger("seat"+i, i);
            if(id>=0&&id<TEAM.length) choose(i,id);
        }
    }
    Friend at(int seat){ return TEAM[seats[seat]]; }
    int index(int id){ for(int i=0;i<6;i++) if(seats[i]==id) return i; return -1; }
    void choose(int seat,int id) {
        int other=index(id);
        if(other>=0) seats[other]=seats[seat];
        seats[seat]=id;
    }
    void save(){
        for(int i=0;i<6;i++) prefs.putInteger("seat"+i,seats[i]);
        for(int i=0;i<6;i++) outfits[i].save(prefs,i);
        prefs.flush();
    }
    String[] names(){
        String[] n=new String[6];
        for(int i=0;i<6;i++) n[i]=at(i).name;
        return n;
    }
    void configure(Boat boat) {
        for(int i=0;i<6;i++){
            Friend p=at(i);
            boat.setCrew(i,p.kg,p.power*.01,p.skill*.01);
        }
        boat.reset();
    }
}
