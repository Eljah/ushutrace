package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import static java.lang.Math.*;

/** Island strandlines. Replay the hydraulic snapshots, letting the bank
 * collect a fraction of incoming wood. Coordinates stay in survey space. */
final class IletDrift {
    private static final int M=17;
    private static final String[] IDS={"0","1","6","48","96",""};
    private final ByteBuffer[] flow=new ByteBuffer[IDS.length],level=new ByteBuffer[IDS.length];
    private final ByteBuffer geo;
    private final Random random=new Random(0x17523);
    private final ByteBuffer output;
    private static ByteBuffer read(Path path)throws IOException{
        return ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
    }
    private IletDrift(Path dir)throws IOException{
        geo=read(dir.resolve("ilet-geo.bin"));
        for(int k=0;k<IDS.length;k++){
            flow[k]=read(dir.resolve("ilet-e"+IDS[k]+".bin"));
            level[k]=read(dir.resolve("ilet-z"+IDS[k]+".bin"));
        }
        output=ByteBuffer.allocate(6+geo.capacity()/44*6*12).order(ByteOrder.LITTLE_ENDIAN);
        output.putInt(0x31574449).putShort((short)0); // IDW1, count
    }

    private boolean island(int p){return flow[5].getShort(p*8)==0;}
    // Same emergent OSM rim as GeoRiver.islandHeight, metres above day 23.
    private double ground(int p){
        if(!island(p))return -.001*flow[5].getShort(p*8);
        int neighbours=-1;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(island(p+i*M+j))neighbours++;
        return .12+.07*neighbours;
    }
    private double rise(int k,int i){
        return level[k].getFloat(i*12)-level[5].getFloat(i*12);
    }
    private double velocity(int p,int field,int a,int b,double t){
        int offset=8*p+field;
        return .001*((1-t)*flow[a].getShort(offset)+t*flow[b].getShort(offset));
    }
    private double noise(){return random.nextDouble();}
    private void offer(int i,int j,int side,int phase){
        int p=i*M+j,q=p+side;
        if(!island(p)||island(q)||ground(q)>=0)return;
        // No measured rising limb. Interpolate from the playable flow to the
        // first flood frame. Peak-day wood is trapped in the vegetation.
        int a=phase==0?5:phase==1?1:4,b=phase==0?0:phase==1?3:5;
        double t=phase==0?.36+.19*noise():phase==1?noise():.51+.49*noise();
        if(phase==1){
            if(t<.5){b=2;t*=2;}else{a=2;t=2*t-1;}
        }
        double u=velocity(q,2,a,b,t),v=velocity(q,4,a,b,t);
        double feed=velocity(q-M,2,a,b,t);
        // A strand normal to the stream intercepts more wood. A sheltered
        // pocket with slowing flow retains more of the intercepted load.
        double pitch=geo.getFloat(i*44+8)/M;
        double nose=island(p-M)?0:velocity(p-M,2,a,b,t);
        double normal=max(0,nose-side*.5*(v+velocity(q-M,4,a,b,t)));
        double trap=max(0,feed-u);
        double capture=(.22+.21*u+.68*normal+.37*trap)*(phase==1?.69:1);
        if(u<=0||noise()>min(.96,capture))return;
        double stage=(1-t)*rise(a,i)+t*rise(b,i);
        double r=.067+.113*noise(),draft=1.42*r;
        double rim=ground(p),edge=pitch*rim/(rim-ground(q));
        double seat=stage-draft,shift;
        if(seat>rim&&island(p-side)){
            double inner=ground(p-side);
            shift=-pitch*min(1,(seat-rim)/max(.08,inner-rim))*(.5+.48*noise());
        }else shift=edge*max(0,1-seat/rim);
        // During the last recession a snag may project over the wetted
        // slope. Keep the opposite end on the dry side of the strand.
        double centre=(j-8)*pitch;
        double run=1.6+3.45*noise(),turn=run*(.44*v/max(.24,u)+.55*(noise()-.5));
        double skew=max(-1.65,min(1.65,turn));
        double root=centre+side*min(edge-.16,shift-.14)-.5*skew;
        double tip=centre+side*shift+.5*skew;
        if(phase==2&&noise()<.56){
            root=centre+side*max(0,edge-.64-.48*noise());
            tip=centre+side*(edge+.52+1.03*noise());
        }
        double start=-run*.5+1.15*(noise()-.5);
        boolean fresh=noise()<(phase==0?.44:.23);
        output.putShort((short)i).putShort(cm(start)).putShort(cm(root))
            .putShort(cm(start+run)).putShort(cm(tip)).put((byte)round(1000*r))
            .put((byte)(phase+(fresh?4:0)));
    }
    private static short cm(double value){return (short)round(value*100);}
    private byte[] build(){
        for(int i=2;i<geo.capacity()/44-2;i++){
            // Leave the railway footprint clear.
            if(abs(geo.getFloat(i*44+40)-146997.443)<8)continue;
            for(int side=-1;side<=1;side+=2)for(int phase=0;phase<3;phase++){
                for(int j=1;j<M-1;j++)if(island(i*M+j)&&!island(i*M+j+side)){
                    offer(i,j,side,phase);
                    break;
                }
            }
        }
        output.putShort(4,(short)((output.position()-6)/12));
        return java.util.Arrays.copyOf(output.array(),output.position());
    }
    static void write(Path target)throws IOException{
        IletDrift model=new IletDrift(target.resolve("atlas/data"));
        Files.write(target.resolve("ilet-drift.bin"),model.build());
    }
    public static void main(String[] args)throws IOException{write(Path.of(args[0]));}
}
