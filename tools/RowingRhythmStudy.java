package ru.eljah.ushu;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import ru.eljah.ushu.sim.Boat;

/** Headless replay. Both boats use real automatic captains and identical crews.
 * Run from the repository root, e.g. RowingRhythmStudy bus 90 51 52 53.
 * Use the JVM option -Dexperience=0.8 to give all paddlers 80% initial
 * experience with independent actions. Both captains still start untrained.
 * The near and triple counters count forward entries that follow at least
 * one and at least two other forward entries in the previous 100 ms.
 * The regular counter compares successive forward intervals for one seat,
 * excluding reversals and intervals longer than 2 seconds.
 * Each row covers a non-overlapping time window in one boat. Boat 0 starts
 * fresh in river mode and boat 1 has already paddled to clear the berth.
 */
public final class RowingRhythmStudy {
    private static final int HZ=60;
    private static final int[] BREAKS={5,15,30,60,120,240,480};
    private final Race race;
    private final int[] lastCatch=new int[6],lastPeriod=new int[6];
    private final boolean[] immersed=new boolean[6];
    private boolean finished;
    private int from,orders,catches,near,triples,periods,regular,comparisons,forward;
    private int wetFrames,parallel,busy,allMoving,still;
    private double station,speed,sumPeriod;
    private RowingRhythmStudy(Race r){
        race=r;
        Arrays.fill(lastCatch,-HZ);
        for(int i=0;i<6;i++)immersed[i]=r.boat.stroking(i)&&r.boat.bladeZ(i)<0;
        station=r.station;
        speed=speed();
        orders=r.fleet.orders[r.slot].sequence;
    }
    private double speed(){return Math.hypot(race.boat.vx,race.boat.vy);}
    private void sample(int tick){
        Boat b=race.boat;
        int wet=0,moving=0;
        for(int i=0;i<6;i++){
            // The same blade height in hull coordinates is used by the helm.
            boolean active=b.stroking(i);
            if(active)moving++;
            boolean in=active&&b.bladeZ(i)<0;
            if(in)wet++;
            if(in&&!immersed[i]){
                catches++;
                boolean ahead=b.bladeY(i)>Boat.seatY(i);
                if(ahead){
                    forward++;
                    // Count only later catches. A group of three within 100 ms
                    // contributes two near entries and one triple.
                    int group=0;
                    for(int other=0;other<6;other++)
                        if(i!=other&&tick-lastCatch[other]<=HZ/10)group++;
                    if(group>=1)near++;
                    if(group>=2)triples++;
                    int gap=tick-lastCatch[i];
                    if(lastCatch[i]>0&&gap<=2*HZ){
                        periods++;
                        sumPeriod+=gap;
                        if(lastPeriod[i]>0){
                            comparisons++;
                            if(Math.abs(gap-lastPeriod[i])<=3)regular++;
                        }
                        lastPeriod[i]=gap;
                    }else lastPeriod[i]=0;
                    lastCatch[i]=tick;
                }else{
                    lastPeriod[i]=0;
                    lastCatch[i]=-HZ;
                }
            }
            immersed[i]=in;
        }
        busy+=moving;
        if(moving==6)allMoving++;
        if(moving==0)still++;
        wetFrames+=wet;
        if(wet>=4)parallel++;
    }
    private void report(String mode,int seed,int tick){
        int elapsed=tick-from;
        if(elapsed==0)return;
        Fleet f=race.fleet;
        MatchOrders q=f.orders[race.slot];
        double fatigue=0,experience=0;
        for(int i=0;i<6;i++){
            fatigue+=q.effort(i).fatigue();
            experience+=q.experience(i);
        }
        System.out.printf(Locale.ROOT,"%s,%d,%d,%.1f,%.1f,%d,%.2f,%d,%d,%d,%d,%.0f,%d,%d,%.2f,%.1f,%.2f,%.2f,%.1f,%.2f,%.1f,%.1f,%d,%.1f,%d,%d,%d%n",
                mode,seed,race.slot,from/(double)HZ,tick/(double)HZ,f.helmSkill(race.slot),
                (q.sequence-orders)*HZ/(double)elapsed,catches,forward,near,triples,
                periods==0?Double.NaN:sumPeriod*1000/HZ/periods,regular,comparisons,
                wetFrames/(double)elapsed,100.*parallel/elapsed,(race.station-station)*HZ/elapsed,
                (speed()-speed)*HZ/elapsed,fatigue*100/6,
                busy/(double)elapsed,100.*allMoving/elapsed,100.*still/elapsed,periods,experience*100/6,
                f.helm(race.slot).notebook.paceSkill(),f.helm(race.slot).notebook.rhythmSkill(),
                f.helm(race.slot).notebook.intensity());
        from=tick;station=race.station;speed=speed();orders=q.sequence;
        catches=near=triples=periods=regular=comparisons=forward=wetFrames=parallel=0;
        busy=allMoving=still=0;
        sumPeriod=0;
    }
    private static byte[] asset(String key)throws Exception{
        return Files.readAllBytes(Paths.get("core/src/main/resources/assets/"+key));
    }
    public static void main(String[] args)throws Exception{
        String key=args.length>0?args[0]:"bus";
        int seconds=args.length>1?Integer.parseInt(args[1]):90;
        int mode=Arrays.asList(Fleet.KEYS).indexOf(key);
        if(mode<0||seconds<1||seconds>36000)throw new IllegalArgumentException("Expected course, seconds, optional seeds");
        double xp=Double.parseDouble(System.getProperty("experience","0"));
        if(!(xp>=0&&xp<=1))throw new IllegalArgumentException("Expected experience in [0,1]");
        double[][] experience=new double[1][Crew.TEAM.length];
        Arrays.fill(experience[0],xp);
        byte[] map=asset("yushut.bin"),ilet=asset("ilet.bin"),drift=asset("ilet-drift.bin");
        String wood=new String(asset("wood.json"),"UTF-8"),flood=mode==Fleet.JAM?new String(asset("flood.json"),"UTF-8"):null;
        System.out.println("mode,seed,boat,from_s,to_s,helm_pct,calls_per_s,catches,forward,near_100ms,triples_100ms,mean_period_ms,regular_50ms,period_pairs,mean_wet,at_least_4_wet_pct,progress_m_s,accel_m_s2,fatigue_pct,mean_moving,all_moving_pct,all_still_pct,periods,crew_experience_pct,pace_pct,rhythm_pct,intensity");
        for(int n=2;n<Math.max(3,args.length);n++){
            int seed=args.length>n?Integer.decode(args[n]):51;
            Fleet f=new Fleet(mode,1,new Crew(0),map,ilet,wood,drift,flood,true,Weather.SUN,seed,true,false,experience);
            RowingRhythmStudy[] boats={new RowingRhythmStudy(f.races[0]),new RowingRhythmStudy(f.races[1])};
            for(int tick=1;tick<=seconds*HZ&&f.finishers<2;tick++){
                f.step(true);
                for(RowingRhythmStudy boat:boats){
                    if(boat.finished)continue;
                    boat.sample(tick);
                    boat.finished=boat.race.done;
                    if(boat.finished||tick==seconds*HZ||tick%HZ==0&&Arrays.binarySearch(BREAKS,tick/HZ)>=0)
                        boat.report(key,seed,tick);
                }
            }
        }
    }
}
