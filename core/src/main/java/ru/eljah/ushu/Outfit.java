package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;

/** Wearable pieces are equipment. A crew member may use any combination.
 * The defaults describe the six kits on this raft, never anyone's identity. */
final class Outfit {
    static final int SPORT=1,FIELD=2,WORK=3,WALK=4,RAIN=5;
    static final int SNEAKERS=0,RUBBER=1,WADERS=2;

    static final class Item {
        final String name;
        final int style,colour,trim;
        final double fit;
        // Associated torso in the low-resolution sketch atlas and its PFD colour.
        final int torso,vest;
        Item(String name,int style,int colour,int trim,double fit){
            this(name,style,colour,trim,fit,-1,0);
        }
        Item(String name,int style,int colour,int trim,double fit,int torso,int vest){
            this.name=name;this.style=style;this.colour=colour;this.trim=trim;
            this.fit=fit;this.torso=torso;this.vest=vest;
        }
    }
    // Temporary swim state. Never added to the list of selectable shoes.
    static final Item BAREFOOT=new Item("Босиком",-1,Complexion.SKIN,Complexion.SKIN,1);
    // Append new articles at the end to preserve saved gear choices.
    static final Item[] JACKETS={
        new Item("Спортивная",SPORT,0x009ba7,0xb6f241,.97,0,0xffc43c),
        new Item("Камуфляж",FIELD,0x84904b,0x343e25,1.13,3,0x2cb9bd),
        new Item("Спецовка",WORK,0x355c9b,0xffae41,1.08,1,0xff8036),
        new Item("В клетку",WALK,0xb3403d,0x532837,1.03,4,0xffc126),
        new Item("Анорак",SPORT,0xe44375,0x61e9ed,.97,5,0xff8531),
        new Item("Фланель",WALK,0xefaf42,0x87321e,1.03,6,0xef4e33)
    };
    static final Item[] PANTS={
        new Item("С лампасами",SPORT,0x334878,0x73ebe5,.96),
        new Item("Карго",FIELD,0x88915e,0x454a30,1.12),
        new Item("Рабочие",WORK,0x435268,0x242d3f,1.08),
        new Item("Джинсы",WALK,0x477fa8,0xf2b875,1.02)
    };
    static final Item[] BOOTS={
        new Item("Кроссовки",SNEAKERS,0x3c78b9,0xfff2ce,1.0),
        new Item("Резиновые",RUBBER,0x68713b,0xc0b577,1.06),
        new Item("Забродные",WADERS,0x35585d,0xffb546,1.1)
    };
    private static final int[][] INITIAL={
        {0,0,0},{1,1,2},{3,3,1},{2,2,1},{5,1,2},{4,0,0}
    };
    Item jacket,pants,boots;

    Outfit(int uniform,int seat){
        jacket=JACKETS[uniform];
        pants=PANTS[INITIAL[seat][1]];
        boots=BOOTS[INITIAL[seat][2]];
    }
    Outfit(Preferences prefs,int seat){
        int[] kit=INITIAL[seat];
        jacket=read(prefs,"jacket"+seat,JACKETS,kit[0]);
        pants=read(prefs,"pants"+seat,PANTS,kit[1]);
        boots=read(prefs,"boots"+seat,BOOTS,kit[2]);
    }
    private static Item read(Preferences prefs,String key,Item[] list,int fallback){
        int index=prefs.getInteger(key,fallback);
        return list[index>=0&&index<list.length?index:fallback];
    }
    private static int index(Item[] list,Item item){
        for(int i=0;i<list.length;i++)if(list[i]==item)return i;
        throw new IllegalArgumentException("Wrong equipment slot");
    }
    void cycleJacket(){jacket=JACKETS[(index(JACKETS,jacket)+1)%JACKETS.length];}
    void cyclePants(){pants=PANTS[(index(PANTS,pants)+1)%PANTS.length];}
    void cycleBoots(){boots=BOOTS[(index(BOOTS,boots)+1)%BOOTS.length];}
    void save(Preferences prefs,int seat){
        prefs.putInteger("jacket"+seat,index(JACKETS,jacket));
        prefs.putInteger("pants"+seat,index(PANTS,pants));
        prefs.putInteger("boots"+seat,index(BOOTS,boots));
    }
}
