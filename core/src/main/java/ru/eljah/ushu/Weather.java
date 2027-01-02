package ru.eljah.ushu;

/** Art direction shared by the water, aerial perspective, course and weather selector. */
public enum Weather {
    SUN("sun","Солнце",0xffdfaa,0xfee17f),
    CLOUD("cloud","Пасмурно",0xc3d0d2,0xb5d1dd),
    RAIN("rain","Дождь",0x9dafb9,0x83cbd4),
    FOG("fog","Туман",0xdde0d3,0xd7dfcb),
    // Keep the four sky ordinals used by the water shader and saved games.
    HOT("hot","Жара",SUN.horizon,0xff8756);

    static final Weather[] CHOICES={SUN,HOT,CLOUD,RAIN,FOG};
    public final String id, label;
    final int horizon,icon;
    Weather(String id,String label,int horizon,int icon){
        this.id=id;this.label=label;this.horizon=horizon;this.icon=icon;
    }
    Weather sky(){return this==HOT?SUN:this;}
    public Weather next(){
        for(int i=0;i<CHOICES.length-1;i++)if(CHOICES[i]==this)return CHOICES[i+1];
        return SUN;
    }
    public static Weather read(String name, Weather fallback){
        for(Weather w:values())if(w.id.equals(name))return w;
        return fallback;
    }
}
