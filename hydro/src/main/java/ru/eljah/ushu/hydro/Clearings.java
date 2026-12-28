package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import ru.eljah.ushu.hydro.Width.Point;
import static java.lang.Math.*;

/**
 * Offline survey of open grassy banks. Run from the repository root after
 * bash hydro/download-clearings.sh and mvn -pl hydro compile:
 * java -cp hydro/target/classes ru.eljah.ushu.hydro.Clearings
 * This estimates vegetation cover only. Wetness, slope and access need separate checks.
 */
public final class Clearings {
    private static final int COLS=3600, ROWS=7500, STEP=10;
    private final ByteBuffer cover,mayMask,augMask,mayRGB,augRGB,red,nir;

    private static ByteBuffer layer(Path dir,String band,int bytes) throws IOException {
        Path file=dir.resolve(band+".raw");
        try(var channel=FileChannel.open(file)){
            if(channel.size()!=COLS*ROWS*bytes)throw new IOException("Unexpected raster size: "+file);
            return channel.map(FileChannel.MapMode.READ_ONLY,0,channel.size()).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
    private Clearings(Path dir) throws IOException {
        cover=layer(dir,"wc",1);
        mayMask=layer(dir,"MSCL",1);
        augMask=layer(dir,"SCL",1);
        mayRGB=layer(dir,"MTCI",3);
        augRGB=layer(dir,"TCI",3);
        red=layer(dir,"B04",2);
        nir=layer(dir,"B08",2);
    }
    private static int pixel(double e,double n){
        int x=(int)floor((e-332000)/10), y=(int)floor((6295000-n)/10);
        if(x<0||x>=COLS||y<0||y>=ROWS)throw new IllegalArgumentException("Outside satellite coverage");
        return y*COLS+x;
    }
    private static boolean clearLand(int scl){return scl==4||scl==5;}
    private boolean grass(int p){
        if(cover.get(p)!=30||!clearLand(mayMask.get(p))||!clearLand(augMask.get(p)))return false;
        // Local thresholds for the two pinned 39VUC scenes. Sunlit grass is brighter
        // than conifers in both images. August NDVI rejects exposed sand and water.
        int r=Short.toUnsignedInt(red.getShort(2*p)), n=Short.toUnsignedInt(nir.getShort(2*p));
        return r>=230&&n>=1300&&(n-r)>.45*(n+r)
            &&Byte.toUnsignedInt(mayRGB.get(3*p))>=38&&Byte.toUnsignedInt(augRGB.get(3*p+1))>=28;
    }

    private boolean section(Point centre,double de,double dn,double halfWidth){
        // Six samples 5..55 m inland. A clearing behind a riparian tree strip does
        // not reach the bank. Exclude narrow beaches and count distinct pixels only.
        int count=0,last=-1;
        for(int j=0;j<6;j++){
            double offset=halfWidth+5+10*j;
            int p=pixel(centre.e()+de*offset,centre.n()+dn*offset);
            int wc=cover.get(p);
            if(j<2&&(wc==10||wc==50))return false;
            if(p!=last&&grass(p))count++;
            if(j==1&&count==0)return false;
            last=p;
        }
        return count>=3;
    }

    private record Reach(String bank,int start,int end,Point centre){}
    private List<Reach> survey(Point[] axis,double[] widths,int side){
        List<Reach> reaches=new ArrayList<>();
        double length=axis[axis.length-1].dist();
        int start=-1,i=0;
        for(int s=0;s<=length;s+=STEP){
            double d=s+STEP*.5;
            while(i+2<axis.length&&axis[i+1].dist()<d)i++;
            Point a=Width.axis(axis,i,d-14),b=Width.axis(axis,i,d+14);
            double dx=b.e()-a.e(),dy=b.n()-a.n(),len=hypot(dx,dy);
            double f=(d-axis[i].dist())/(axis[i+1].dist()-axis[i].dist());
            double w=widths[i]+f*(widths[i+1]-widths[i]);
            boolean open=s+STEP<=length&&len>=7&&section(Width.axis(axis,i,d),side*dy/len,-side*dx/len,w*.5);
            if(open){
                if(start<0)start=s;
            }else if(start>=0){
                // Require four consecutive independent transects. Never bridge
                // unobserved stretches, even if both sides of a gap are grassy.
                if(s-start>=40)reaches.add(new Reach(side<0?"LEFT":"RIGHT",start,s,Width.axis(axis,i,(start+s)*.5)));
                start=-1;
            }
        }
        return reaches;
    }
    private static double[] widths(Path file,Point[] axis)throws IOException{
        double[] widths=new double[axis.length];
        try(var in=Files.newBufferedReader(file)){
            if(!in.readLine().startsWith("id,width_m,"))throw new IOException("Expected width.csv header");
            for(int i=0;i<axis.length;i++){
                String line=in.readLine();
                if(line==null)throw new IOException("Truncated widths");
                String[] f=line.split(",",3);
                widths[i]=Double.parseDouble(f[1]);
                if(Long.parseLong(f[0])!=axis[i].id()||!(widths[i]>0&&widths[i]<100))
                    throw new IOException("Invalid width or node mismatch at "+axis[i].id());
            }
        }
        return widths;
    }
    private static void save(Path csv,Path java,List<Reach> reaches)throws IOException{
        reaches.sort(Comparator.comparingInt(Reach::start));
        StringBuilder rows=new StringBuilder("bank,start_m,end_exclusive_m,length_m,axis_mid_e_32639,axis_mid_n_32639\n");
        for(Reach r:reaches)rows.append(String.format(Locale.ROOT,"%s,%d,%d,%d,%.1f,%.1f\n",
            r.bank,r.start,r.end,r.end-r.start,r.centre.e(),r.centre.n()));
        Files.writeString(csv,rows);
        var src=new StringBuilder("package ru.eljah.ushu;\n\n")
            .append("/** Generated by hydro.Clearings. Half-open intervals in metres downstream from the source. */\n")
            .append("final class MeadowData {\n");
        for(String bank:List.of("LEFT","RIGHT")){
            src.append("    static final int[] ").append(bank).append("={");
            int n=0,length=0;
            for(Reach r:reaches)if(r.bank.equals(bank)){
                if(n++%6==0)src.append("\n        ");
                src.append(r.start).append(',').append(r.end).append(',');
                length+=r.end-r.start;
            }
            src.append("\n    };\n");
            System.out.println(bank+" "+n+" reaches, "+length+" m");
        }
        Files.writeString(java,src.append("}\n"));
    }
    public static void main(String[] args)throws IOException{
        if(args.length>1)throw new IllegalArgumentException("Clearings [satellite-directory]");
        Path data=Path.of("hydro/data");
        Point[] axis=Width.readAxis(data.resolve("osm.csv"));
        double[] widths=widths(data.resolve("width.csv"),axis);
        var images=new Clearings(Path.of(args.length==0?"hydro/target/clearings":args[0]));
        var reaches=images.survey(axis,widths,-1);
        reaches.addAll(images.survey(axis,widths,1));
        save(Path.of("docs/data/clearings.csv"),Path.of("core/src/main/java/ru/eljah/ushu/MeadowData.java"),reaches);
    }
}
