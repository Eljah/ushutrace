package ru.eljah.ushu;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/** Headless eight-boat tour, replay and bitwise checkpoint comparison. See docs/fleet.md. */
public final class FleetTourStudy {
    private static final int HZ=60, LAST=80000*HZ;
    private final byte[] map,ilet,drift;
    private final String wood;

    private FleetTourStudy()throws IOException{
        Path assets=Paths.get("core","src","main","resources","assets");
        map=Files.readAllBytes(assets.resolve("yushut.bin"));
        ilet=Files.readAllBytes(assets.resolve("ilet.bin"));
        drift=Files.readAllBytes(assets.resolve("ilet-drift.bin"));
        wood=read(assets.resolve("wood.json"));
    }
    private static String read(Path path)throws IOException{
        return new String(Files.readAllBytes(path),StandardCharsets.UTF_8);
    }
    private Fleet start(){
        Fleet f=new Fleet(Fleet.RIVER,7,new Crew(0),map,ilet,wood,drift,null,true);
        f.startTour();
        return f;
    }
    private Fleet load(String data){
        FleetSave.Saved saved=new FleetSave.Saved(data,new Crew(0),map,ilet,wood,drift);
        if(!saved.automatic||saved.fleet.races.length!=8)
            throw new IllegalArgumentException("Expected an automatic eight-boat tour");
        if(!FleetSave.encode(saved.fleet,true).equals(data))
            throw new IllegalStateException("A checkpoint field changed while loading");
        return saved.fleet;
    }
    private static void report(Fleet f){
        System.out.printf("t=%.2fs contacts=%d",f.tick/(double)HZ,f.collisions);
        for(Race r:f.races){
            int i=r.slot;
            char state=r.done?'*':f.night(i)?'N':f.ashore(i)?'B':' ';
            System.out.printf(" %d%c%.1f/%d/%d/%d",i,state,r.station,f.day[i]+1,r.rescues,f.tour.missed[i]);
        }
        System.out.println();
    }
    private static void summary(Fleet f){
        System.out.println("crew,done,station_m,day,berth1,berth2,meals,rescues,missed,attempts,successes,score_s");
        for(Race r:f.races){
            int i=r.slot;
            CrewInitiative a=f.orders[i].initiative;
            System.out.printf("%d,%b,%.2f,%d,%d,%d,%d,%d,%d,%d,%d,%.3f%n",
                    i,r.done,r.station,f.day[i]+1,f.tour.berth[i][0],f.tour.berth[i][1],
                    f.tour.meals[i],r.rescues,f.tour.missed[i],a.attempts,a.successes,
                    f.tour.score(i)/(double)HZ);
        }
    }
    private static void write(Fleet f,Path dir)throws IOException{
        String name=f.tick%HZ==0?f.tick/HZ+".b64":"tick-"+f.tick+".b64";
        Files.write(dir.resolve(name),FleetSave.encode(f,true).getBytes(StandardCharsets.US_ASCII),
                StandardOpenOption.CREATE_NEW);
    }
    private static void run(Fleet f,Path dir,int until)throws IOException{
        Files.createDirectories(dir);
        if(until<=f.tick)throw new IllegalArgumentException("Stop time must follow start");
        report(f);
        while(f.tick<until&&f.finishers<f.races.length){
            f.step(true);
            if(f.tick%(100*HZ)==0)report(f);
            if(f.tick%(500*HZ)==0)write(f,dir);
        }
        if(f.tick%(500*HZ)!=0)write(f,dir);
        summary(f);
        if(f.tick==LAST&&f.finishers<f.races.length)
            throw new IllegalStateException("Unfinished tour at the simulation limit");
    }
    private void verify(Path from,Path to)throws IOException{
        Fleet f=load(read(from));
        String expected=read(to);
        int tick=load(expected).tick;
        if(tick<=f.tick)throw new IllegalArgumentException("Checkpoints out of order");
        while(f.tick<tick)f.step(true);
        if(!FleetSave.encode(f,true).equals(expected)){
            report(f);
            throw new IllegalStateException("Replay diverged at tick "+tick);
        }
        System.out.println("Identical checkpoint at tick "+tick);
    }
    public static void main(String[] args)throws IOException{
        Locale.setDefault(Locale.ROOT);
        FleetTourStudy study=new FleetTourStudy();
        if(args.length==3&&args[0].equals("verify")){
            study.verify(Paths.get(args[1]),Paths.get(args[2]));return;
        }
        boolean resume=args.length>0&&args[0].equals("resume");
        int idx=resume?2:1;
        if(args.length<=idx||args.length>idx+2||!resume&&!args[0].equals("run"))
            throw new IllegalArgumentException("run DIR [until_s] | resume SAVE DIR [until_s] | verify SAVE1 SAVE2");
        Fleet f=resume?study.load(read(Paths.get(args[1]))):study.start();
        int seconds=args.length==idx+2?Integer.parseInt(args[idx+1]):LAST/HZ;
        if(seconds<=0||seconds>LAST/HZ)throw new IllegalArgumentException("Invalid stop time");
        run(f,Paths.get(args[idx]),seconds*HZ);
    }
}
