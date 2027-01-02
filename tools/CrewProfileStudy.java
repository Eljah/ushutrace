import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validate the proposed roster without linking to the game. Run from the project root with JDK 17. */
public final class CrewProfileStudy {
    private static final String HEADER="id,name,kLearn,kDrop,kHungry,kWeather,kWet,kH,kSat,kEat,kDrink,kChange,kTask";
    // Hundredths avoid drift at exact tick boundaries. Profiles have no mutable fields.
    record Traits(int id,String name,int learn,int drop,int hungry,int weather,int wet,
                  int hunger,int satiety,int eat,int drink,int change,int task) {
        static Traits read(String line) {
            String[] r=line.split(",",-1);
            if(r.length!=13)throw new IllegalArgumentException(line);
            int[] v=new int[11];
            for(int i=0;i<v.length;i++){
                v[i]=new BigDecimal(r[i+2]).movePointRight(2).intValueExact();
                if(v[i]<70||v[i]>140)throw new IllegalArgumentException(line);
            }
            return new Traits(Integer.parseInt(r[0]),r[1],v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10]);
        }
        int ticks(int base,int speed){return (base*6000+speed-1)/speed;}
        double seconds(int base,int speed){return ticks(base,speed)/60.;}
        double firstSnack(){return 280000./(hunger*hungry);}
        double learn(double experience,double mood){return experience+.05*learn/100*(.5+.5*mood)*(1-experience);}
        double latency(double response,double fatigue,double mood) {
            double low=Math.min(1,Math.max(0,(.70-mood)/.70));
            return .12+.48*(1-response)+drop/100.*(.040*fatigue*fatigue+.10*low);
        }
        void report(int skill){
            double start=response(skill,0),trained=response(skill,400);
            double tired=latency(start,.8,.35);
            System.out.printf(Locale.ROOT,"%s %.4f %d %d %.1f %d %.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f%n",name,
                    learn(.25,1),(int)Math.ceil(60*latency(start,0,.7)),(int)Math.ceil(60*latency(trained,0,.7)),
                    1000*tired,(int)Math.ceil(60*tired),
                    firstSnack(),seconds(30,weather),seconds(12,wet),seconds(60,satiety),
                    seconds(32,eat),seconds(3,drink),seconds(72,change),seconds(5,task),seconds(26,change));
        }
    }
    static double response(int skill,int orders){
        double lag=Math.min(1,Math.max(0,(132-skill)/100.));
        return 1-lag*(.5+.5*Math.exp(-orders/400.));
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        var rows=Files.readAllLines(Path.of("docs/data/crew-profiles-v1.csv"));
        check(HEADER.equals(rows.get(0)),"profile schema");
        List<Traits> crew=rows.stream().skip(1).map(Traits::read).toList();
        var source=Files.readString(Path.of("core/src/main/java/ru/eljah/ushu/Crew.java"));
        var friends=Pattern.compile("new Friend\\(\"([^\"]+)\",\\s*\"[^\"]*\",\\s*\"[^\"]*\",(?:\\s*\\d+,){4}\\s*(\\d+),").matcher(source);
        check(crew.size()==9,"expected nine profiles");
        System.out.println("name E fresh_ticks practiced_ticks tired_ms tired_ticks H_min weather_s wet_s satiety_s eat_s drink_s change_s task_s rain_s");
        for(int id=0;id<crew.size();id++){
            var p=crew.get(id);
            check(friends.find()&&p.id==id&&p.name.equals(friends.group(1)),"Crew.TEAM row "+id);
            check(p.learn(.25,1)>p.learn(.25,0)&&p.learn(1,1)==1,"learning");
            int skill=Integer.parseInt(friends.group(2));
            double start=response(skill,0);
            check(p.latency(start,.8,.7)>p.latency(start,0,.7),"fatigue");
            check(response(skill,400)>start,"practice");
            check(p.firstSnack()>0&&p.firstSnack()<90,"hunger");
            check(p.ticks(32,p.eat)>0&&p.ticks(3,p.drink)>0&&p.ticks(26,p.change)>0
                    &&p.ticks(72,p.change)>p.ticks(26,p.change)&&p.ticks(5,p.task)>0,"durations");
            p.report(skill);
        }
        check(!friends.find(),"unmapped friends");
        var a=crew.get(0);
        var b=crew.get(1);
        check(a.ticks(30,a.weather)<b.ticks(30,b.weather)&&a.ticks(12,a.wet)>b.ticks(12,b.wet),"independent preferences");
        check(Math.abs(crew.get(5).learn(.25,1)-.3025)<1e-9,"Zilya practice");
        check(Math.abs(crew.get(6).learn(.25,1)-.28)<1e-9,"Gleb practice");
        check(crew.get(4).firstSnack()<18&&crew.get(5).firstSnack()>41,"appetite");
        check(crew.get(4).ticks(60,crew.get(4).satiety)==4500,"satiety timing");
        check(a.ticks(30,a.weather)==1440&&b.ticks(12,b.wet)==576,"tick conversion");
    }
}
