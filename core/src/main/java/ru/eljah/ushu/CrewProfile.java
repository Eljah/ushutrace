package ru.eljah.ushu;

/** Immutable by person. The same profile is shared by all crews and captains. */
final class CrewProfile {
    static final int VERSION=1;
    // Hundredths in Crew.TEAM order. CrewProfileTest checks docs/data/crew-profiles-v1.csv.
    private static final CrewProfile[] PROFILES={
        new CrewProfile(115, 95, 95,125, 80,105,110,110,100,120,105),
        new CrewProfile(130,115, 85, 75,125,115, 90,125,120, 90,110),
        new CrewProfile( 85,120,115,130, 85, 95,125, 85,110,115, 80),
        new CrewProfile(100, 80,110, 90,130,100,100, 95,105,110,135),
        new CrewProfile( 90,135,120, 80,115,130, 80,130,125,100,115),
        new CrewProfile(140, 75, 80,110, 75, 85,105, 90, 95,105,125),
        new CrewProfile( 80, 90,105, 85,120,125, 85,115,115, 80,120),
        new CrewProfile(120,105,100,120, 90,110, 95,105, 85,130, 95),
        new CrewProfile(105, 85, 90,115, 70, 80,115, 80, 90, 95,100)
    };

    final double kLearn,kDrop,kHungry,kWeather,kWet,kH,kSat,kEat,kDrink,kChange,kTask;

    private CrewProfile(int learn,int drop,int hungry,int weather,int wet,int hunger,
                        int satiety,int eat,int drink,int change,int task){
        kLearn=learn/100.;kDrop=drop/100.;kHungry=hungry/100.;
        kWeather=weather/100.;kWet=wet/100.;kH=hunger/100.;kSat=satiety/100.;
        kEat=eat/100.;kDrink=drink/100.;kChange=change/100.;kTask=task/100.;
    }

    static CrewProfile of(int id){
        if(id<0||id>=PROFILES.length)throw new IllegalArgumentException("Unknown person "+id);
        return PROFILES[id];
    }

    /** Round up once at 60 Hz. Integer division keeps exact tick boundaries on JS too. */
    static int durationTicks(int baseSeconds,double k){
        int speed=(int)(100*k+.5);
        if(baseSeconds<0||speed<70||speed>140||k!=speed/100.)
            throw new IllegalArgumentException("Invalid duration or profile speed");
        long ticks=(6000L*baseSeconds+speed-1)/speed;
        if(ticks>Integer.MAX_VALUE)throw new IllegalArgumentException("Duration too long");
        return (int)ticks;
    }
}
