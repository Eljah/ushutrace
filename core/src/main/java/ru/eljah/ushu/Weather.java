package ru.eljah.ushu;

/** Art direction shared by the water, aerial perspective, course and weather selector. */
public enum Weather {
    SUN("sun","Солнце",0xffdfaa,0xfee17f),
    CLOUD("cloud","Пасмурно",0xc3d0d2,0xb5d1dd),
    RAIN("rain","Дождь",0x9dafb9,0x83cbd4),
    FOG("fog","Туман",0xdde0d3,0xd7dfcb);

    public final String id, label;
    final int horizon,icon;
    Weather(String id,String label,int horizon,int icon){
        this.id=id;this.label=label;this.horizon=horizon;this.icon=icon;
    }
    public Weather next(){return values()[(ordinal()+1)%values().length];}
    public static Weather read(String name, Weather fallback){
        for(Weather w:values())if(w.id.equals(name))return w;
        return fallback;
    }
}
