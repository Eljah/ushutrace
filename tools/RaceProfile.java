package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;

/**
 * Headless CPU comparison on the 600 m bends course, starting at river metre 84,390.
 * Use the same copy of this file and the same JDK for every checkout.
 * Launch a fresh JVM in each clean checkout. Example for Bash with JDK 17+ and Maven:
 *
 *   tool="$PWD/tools/RaceProfile.java"    # set before changing to the checkout to measure
 *   mvn -q -f core/pom.xml compile dependency:build-classpath -Dmdep.outputFile="$PWD/core/target/profile.cp"
 *   cp="core/target/classes:$(cat core/target/profile.cp)"
 *   javac -encoding UTF-8 -cp "$cp" -d core/target/profile "$tool"
 *   java -Xbatch -XX:ActiveProcessorCount=2 -Xms96m -Xmx256m -cp "$cp:core/target/profile" \
 *       ru.eljah.ushu.RaceProfile core/src/main/resources/assets 11
 *
 * The timer measures CPU time on the calling thread. The default report is the median
 * and quartiles of 11 batches after six warmups. Each timed simulation tick advances
 * 1/60 s with two 1/120 s physics substeps. The two autopilot runs last 30 s and 20 s.
 * Drift and all-six-forward use four starts of 2 s each to avoid hitting the bank.
 * Check the final stations and penalties before comparing revisions. Changes to the
 * boat load or current may also change the path. The optional no-flow trial still
 * has the mapped river and solid logs. It disables only the local flow around wood.
 *
 * Setup uses an in-memory atlas and inventory. Bank generation covers the same rows
 * as MayBanks.survey without wildlife. File reads, sound, rendering, GWT, GPU work
 * and downloads are outside the measurement. These timings do not predict frame rate.
 */
public final class RaceProfile {
    private static final ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
    private static final int FROM=-36, TO=660, WARMUPS=6;
    private static final Crew CREW=new Crew((Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},
        (proxy,method,args)->args[1])); // always use the default selection
    private static volatile double distance;
    private static volatile BankPlanting[][] vegetation;

    private enum Task {
        MAP("GeoRiver decode (ms)"),
        RACE("Race with log gaps (ms)"),
        BANKS("Bank profiles, water mask and plants (ms)"),
        TURN("349 m: pilot and Race.step (us/tick)"),
        LOG("235 m: pilot and Race.step (us/tick)"),
        DRIFT("349 m: drift (us/tick)"),
        ROW("349 m: six rowers (us/tick)"),
        TURN_NO_WOOD_FLOW("349 m: pilot without log flow (us/tick)"),
        LOG_NO_WOOD_FLOW("235 m: pilot without log flow (us/tick)");

        final String label;
        Task(String label){this.label=label;}
    }

    private final byte[] map;
    private final String inventory;
    private final int rounds;
    private final double[][] samples;
    private Race race;

    private RaceProfile(String path,int rounds) throws Exception {
        map=Files.readAllBytes(Paths.get(path,"yushut.bin"));
        inventory=new String(Files.readAllBytes(Paths.get(path,"wood.json")),StandardCharsets.UTF_8);
        this.rounds=rounds;
        samples=new double[Task.values().length][rounds];
    }

    private static long now(){return CPU.getCurrentThreadCpuTime();}

    private void setupTime(Task task,int round,long start){
        long nanos=now()-start;
        if(round>=0)samples[task.ordinal()][round]=nanos/1e6;
    }

    private void survey(int round){
        long start=now();
        GeoRiver river=new GeoRiver(map,BendCourse.ORIGIN);
        setupTime(Task.MAP,round,start);
        start=now();
        race=new Race(river,inventory);
        setupTime(Task.RACE,round,start);
        start=now();
        BankProfile[][] banks=new BankProfile[2][TO-FROM+1];
        BankPlanting[][] plants=new BankPlanting[2][TO-FROM];
        for(int i=FROM;i<=TO;i++)for(int j=0;j<2;j++)
            banks[j][i-FROM]=new BankProfile(river,i,2*j-1);
        WaterFootprint water=new WaterFootprint(river,FROM,TO);
        for(int j=0;j<2;j++)for(int i=0;i<TO-FROM;i++)
            plants[j][i]=new BankPlanting(water,banks[j][i],banks[j][i+1]);
        vegetation=plants;
        setupTime(Task.BANKS,round,start);
    }

    private void trial(Task task,int round,int bend,int ticks,int repeats){
        double mark=0;
        long total=0;
        for(int j=0;j<repeats;j++){
            race.startAtBend(CREW,bend);
            Pilot pilot=new Pilot();
            long start=now();
            for(int i=0;i<ticks;i++){
                if(task==Task.ROW)race.command(8,false);
                else if(task!=Task.DRIFT)pilot.steer(race);
                race.step(1./60);
            }
            total+=now()-start;
            if(race.done||race.station<0||!Double.isFinite(race.station))throw new AssertionError(task);
            mark+=race.station;
        }
        distance=mark;
        if(round>=0)samples[task.ordinal()][round]=total/(1e3*ticks*repeats);
        if(round==0)System.out.printf(Locale.ROOT,"%s -> %.3f m, penalty %d%n",
            task.label,race.station,race.penalty());
    }

    private void run() throws Exception {
        // Older revisions have neither Boat.Surface nor WoodFlow. Look up the
        // setter once, outside the measurement, so those checkouts also compile.
        Method surface=null;
        for(Method m:Boat.class.getMethods())
            if(m.getName().equals("surface")&&m.getParameterCount()==1)surface=m;
        for(int round=-WARMUPS;round<rounds;round++){
            survey(round);
            trial(Task.TURN,round,3,1800,1);
            trial(Task.LOG,round,2,1200,1);
            trial(Task.DRIFT,round,3,120,4);
            trial(Task.ROW,round,3,120,4);
            if(surface!=null){
                surface.invoke(race.boat,(Object)null);
                trial(Task.TURN_NO_WOOD_FLOW,round,3,1800,1);
                trial(Task.LOG_NO_WOOD_FLOW,round,2,1200,1);
            }
        }
        for(Task task:Task.values()){
            double[] a=samples[task.ordinal()];
            if(a[0]==0)continue;
            Arrays.sort(a);
            System.out.printf(Locale.ROOT,"%-45s %8.3f (p25 %8.3f, p75 %8.3f)%n",
                task.label,a[rounds/2],a[rounds/4],a[rounds*3/4]);
        }
    }

    public static void main(String[] args) throws Exception {
        if(!CPU.isCurrentThreadCpuTimeSupported())throw new UnsupportedOperationException("JVM CPU timer");
        if(!CPU.isThreadCpuTimeEnabled())CPU.setThreadCpuTimeEnabled(true);
        int rounds=args.length>1?Integer.parseInt(args[1]):11;
        if(rounds<3||rounds%2==0)throw new IllegalArgumentException("Use an odd round count of at least 3");
        String path=args.length>0?args[0]:"core/src/main/resources/assets";
        System.out.printf(Locale.ROOT,"Java %s, %d warmups, %d measured rounds%n",
            System.getProperty("java.version"),WARMUPS,rounds);
        new RaceProfile(path,rounds).run();
    }
}
