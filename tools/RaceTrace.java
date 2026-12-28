package ru.eljah.ushu;
import com.badlogic.gdx.Preferences;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.GeoRiver;

/** Compile against the two core builds as for RaceProfile. Give the asset directory
 * and an output path. Compare the two binary files with cmp, using the same JVM.
 * Records fourteen doubles per step, including their exact trailing bits. */
public final class RaceTrace {
 public static void main(String[] args) throws Exception {
    if(args.length!=2)throw new IllegalArgumentException("RaceTrace assets-directory output-file");
    Crew crew=new Crew((Preferences) Proxy.newProxyInstance(Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(p,m,a)->a[1]));
    byte[] map=Files.readAllBytes(Paths.get(args[0],"yushut.bin"));
    String inventory=new String(Files.readAllBytes(Paths.get(args[0],"wood.json")),StandardCharsets.UTF_8);
    GeoRiver f=new GeoRiver(map,BendCourse.ORIGIN);
    Race r=new Race(f,inventory);
    Boat b=r.boat;
    int ticks=0;
    try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[1])))){
       for(int start=0;start<5;start++)for(int mode=0;mode<4;mode++){
           Pilot pilot=new Pilot();
           r.startAtBend(crew,start,mode==3);
           for(int i=0;i<2000&&!r.done;i++){
               if(mode==0||mode==3)pilot.steer(r);
               else if(mode==1)r.command(8,false);
               else{
                   if(i%423==0)r.command(6,false);
                   if(i%423==50)r.rudder(5);
                   if(i%423==142)r.plant(1);
                   if(i%423==250)r.command(7,true);
               }
               r.step(1./60);
               for(double x:new double[]{b.x,b.y,b.z,b.vx,b.vy,b.vz,b.yaw,b.roll,b.pitch,b.yawRate(),b.verticalMomentum(),b.station,b.contacts,r.penalty()}){
                   if(!Double.isFinite(x))throw new AssertionError();
                   out.writeLong(Double.doubleToRawLongBits(x));
               }
               ticks++;
           }
       }
    }
    System.out.println("Total steps: "+ticks);
 }
}
