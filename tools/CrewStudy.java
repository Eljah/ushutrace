import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import javax.tools.ToolProvider;

/** Isolated design calculations. See docs/crew-effort.md. No game code is modified. */
public final class CrewStudy {
    static final double CP=105, CAP=2200, FAST=.5067;
    static double clamp(double x){return Math.max(0,Math.min(1,x));}
    static final class Person {
        // Normalized fast/slow debts, accumulated load and fuel debt. Food is in game units.
        double fast,slow,load,debt,food;
        double reserve(){return clamp(1-fast-slow);}
        double cp(){return CP*(1-.09*debt);}
        double cap(){return CAP*(1-.23*load);}
        double fatigue(){return clamp(1-reserve()*(cap()/CAP)*(cp()/CP));}
        void eat(double units){food+=units;}
        void step(double power,double dt){
            double threshold=cp(), ratio=power/CP;
            if(power>threshold){
                double spend=Math.min(reserve(),(power-threshold)*dt/cap());
                fast+=FAST*spend;
                slow+=(1-FAST)*spend;
            }else{
                double rest=dt*(1-power/threshold);
                fast*=Math.exp(-rest/21.5);
                slow*=Math.exp(-rest/388);
            }
            load=clamp(load*Math.exp(-Math.max(0,1-2*ratio)*dt/7200)+ratio*dt/7200);
            double used=Math.min(dt/60,food*(-Math.expm1(-dt/1200)));
            food-=used;
            debt=clamp(debt+ratio*dt/7200-used/120);
        }
        void run(double power,int seconds){
            for(int s=0;s<seconds;s++)step(power,1);
        }
        double delay(double readiness,double mood){
            return .12+.48*(1-readiness)+.040*Math.pow(fatigue(),2)+.10*clamp((.70-mood)/.70);
        }
    }
    static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    static void examples(){
        System.out.println("Power W | ideal fresh limit s | time to 30% reserve s (1 s samples)");
        for(double power:new double[]{71,128,172,350}){
            Person p=new Person();
            int t=0;
            while(p.reserve()>.30&&t<600){p.step(power,1); t++;}
            System.out.printf("%5.0f  %9.2f  %s%n",power,
                    power<=CP?Double.POSITIVE_INFINITY:CAP/(power-CP),t<600?Integer.toString(t):">=600");
        }
        System.out.println("Sprint 350 W, 6 s. Drift s | reserve % | fatigue % | delay ms at R=.8 M=.7");
        Person p=new Person();
        p.run(350,6);
        check(p.reserve()>.32&&p.reserve()<.34,"sprint");
        int last=0;
        for(int t:new int[]{0,10,30,60,300,600}){
            double old=p.reserve();
            p.run(0,t-last);
            check(p.reserve()>=old&&p.reserve()<=1,"recovery");
            System.out.printf("%5d %8.2f %8.2f %8.2f%n",t,100*p.reserve(),100*p.fatigue(),1000*p.delay(.8,.7));
            last=t;
        }
        System.out.println("90 W | minutes | portion | threshold W | capacity J | fatigue %");
        for(int ration:new int[]{0,15,60}){
            p=new Person();
            p.run(90,3600);
            double before=p.fatigue();
            p.eat(ration);
            check(before==p.fatigue(),"instant replenishment");
            for(int t:new int[]{60,80,100,120}){
                if(t!=60)p.run(90,1200);
                System.out.printf("%3d %4d %8.2f %8.2f %8.2f%n",t,ration,p.cp(),p.cap(),100*p.fatigue());
            }
            check(p.reserve()==1&&p.delay(.8,.2)>p.delay(.8,.7),"moderate effort or mood");
        }
        p=new Person();
        p.run(350,10);
        check(p.reserve()<1e-9,"excess power must be curtailed by the game");
        check(p.delay(.8,.7)>0.2559,"fatigue cost");
        p.run(0,60);
        check(p.reserve()>.54&&p.reserve()<.56,"two recovery components");
        for(int k=0;k<36000;k++){
            p.step(k%38<6?350:71,1);
            check(p.fatigue()>=0&&p.fatigue()<=1&&p.reserve()>=0&&p.reserve()<=1,"limits");
        }
        System.out.println("Checks passed");
    }
    private static void trace(Path file) throws Exception {
        Person[] crew=new Person[6];
        int[] first=new int[6];
        for(int i=0;i<6;i++)crew[i]=new Person();
        int sec=0;
        for(String row:Files.readAllLines(file)){
            sec++;
            String[] work=row.trim().split(" +");
            check(work.length==6,"missing seats");
            for(int i=0;i<6;i++){
                Person p=crew[i];
                p.step(Double.parseDouble(work[i]),1);
                if(p.reserve()<=.30&&first[i]==0)first[i]=sec-12;
            }
            if(sec==12||sec==18){
                System.out.print("Pass t="+(sec-12)+"s, reserve % by seat");
                for(Person p:crew)System.out.printf(" %6.2f",100*p.reserve());
                System.out.println();
            }
        }
        check(sec==24,"trace duration");
        for(int t:first)check(t>0,"missing reserve threshold");
        System.out.println("Pass t at or below 30% (s) "+java.util.Arrays.toString(first));
    }
    // Only the study classpath uses the extra work counter. The probe sees actual
    // signed force after immersion, technique, strength and force limiting.
    static void measure() throws Exception {
        Path compiled=Path.of("core/target/classes");
        Path source=Path.of("core/src/main/java/ru/eljah/ushu/sim/Boat.java");
        String code=Files.readString(source);
        String type="public final class Boat {";
        String apply="apply(f.x, f.y, f.z, f.nx * force, f.ny * force, 0);";
        for(String key:new String[]{type,apply})
            check(code.indexOf(key)>=0&&code.indexOf(key)==code.lastIndexOf(key),"Recheck Boat.blade metering point");
        check(Files.isDirectory(compiled),"Run mvn -pl core -am compile first");
        Path temp=Files.createTempDirectory("ushu-work-");
        try{
            Path instrumented=temp.resolve("Boat.java");
            Files.writeString(instrumented,code.replace(type,type+"\n    public final double[] driveWork=new double[6];")
                    .replace(apply,"driveWork[i]+=Math.max(0,-force*f.driveSpeed)*dt;\n        "+apply));
            int rc=ToolProvider.getSystemJavaCompiler().run(null,null,null,"-proc:none","-encoding","UTF-8",
                    "-cp",compiled.toString(),"-d",temp.toString(),instrumented.toString(),"tools/PaddleWorkStudy.java");
            check(rc==0,"probe compile");
            String java=Path.of(System.getProperty("java.home"),"bin","java").toString();
            Path file=temp.resolve("power.txt");
            rc=new ProcessBuilder(java,"-cp",temp+File.pathSeparator+compiled,
                    "ru.eljah.ushu.PaddleWorkStudy",file.toString())
                    .inheritIO().start().waitFor();
            check(rc==0,"probe run");
            trace(file);
        }finally{
            try(var files=Files.walk(temp)){
                for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        examples();
        if(args.length==1&&args[0].equals("--boat"))measure();
    }
}
