package ru.eljah.ushu.hydro;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
/** Run "java -cp hydro/target/classes ru.eljah.ushu.hydro.RiverPack core/src/main/resources/assets/yushut.bin".
 *  No roundoff: longitudinal delta in integer space on literal raw bits, modulo 16/32.
 *  Gzip with default JDK level. Chunked mode counts the 20-byte global header once
 *  and compresses every sequence of <= 200 rows separately, without overlap.
 */
public class RiverPack {
    static final int HEADER=20, ROW=130, WIDTHS=7, COLS=17;
    static final ByteOrder LE=ByteOrder.LITTLE_ENDIAN;
    static byte[] pack(byte[] x) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(GZIPOutputStream gzip=new GZIPOutputStream(out)){gzip.write(x);}
        return out.toByteArray();
    }
    static byte[] unpack(byte[] x)throws IOException{
        try(GZIPInputStream g=new GZIPInputStream(new ByteArrayInputStream(x))){return g.readAllBytes();}
    }
    enum Mode {RAW,PLANES,DELTA,DELTA_PLANES,DELTA_XY}
    static byte[] transform(byte[] source,Mode mode,boolean decode) {
        if(mode==Mode.RAW)return source;
        ByteBuffer plain=ByteBuffer.wrap(decode?new byte[source.length]:source).order(LE);
        byte[] stream=decode?source:new byte[source.length];
        int n=source.length/ROW;
        for(int c=0,off=0;c<WIDTHS+COLS*3;c++){
            int length=c<WIDTHS?4:2;
            int prev=0;
            for(int i=0;i<n;i++){
                int p=i*ROW+off;
                int pred=prev;
                if(mode==Mode.DELTA_XY && c>=WIDTHS+3) {
                    pred+=plain.getShort(p-6)-(i==0?0:plain.getShort(p-6-ROW));
                }
                int value=0;
                if(!decode){
                    int v=(length==4?plain.getInt(p):plain.getShort(p));
                    int diff=(length==4?v-pred:(short)(v-pred));
                    value=mode==Mode.PLANES?v:(diff<<1)^(diff>>31);
                    prev=v;
                }
                for(int j=0;j<length;j++){
                    int k=mode==Mode.DELTA?p+j:n*(off+j)+i;
                    if(decode)value|=(stream[k]&255)<<(j*8);
                    else stream[k]=(byte)(value>>>(j*8));
                }
                if(decode){
                    int v=mode==Mode.PLANES?value:pred+((value>>>1)^-(value&1));
                    if(length==4)plain.putInt(p,v);else plain.putShort(p,(short)v);
                    prev=v;
                }
            }
            off+=length;
        }
        return decode?plain.array():stream;
    }
    static int roundTrip(byte[] source,Mode mode)throws Exception {
        byte[] enc=pack(transform(source,mode,false));
        if(!Arrays.equals(transform(unpack(enc),mode,true),source))throw new AssertionError("Round trip failed");
        return enc.length;
    }
    public static void main(String[] a)throws Exception{
        Locale.setDefault(Locale.ROOT);
        byte[] b=Files.readAllBytes(Path.of(a[0]));
        ByteBuffer f=ByteBuffer.wrap(b).order(LE);
        int magic=f.getInt(),rows=f.getInt(),cols=f.getInt(),step=f.getInt(),epoch=f.getInt();
        if(magic!=0x55534833||rows*ROW+HEADER!=b.length||cols!=COLS||step!=5)throw new IllegalArgumentException();
        System.out.printf("rows=%d cols=%d step=%d epoch=%d bytes=%d whole file gzip=%d%n",rows,cols,step,epoch,b.length,roundTrip(b,Mode.RAW));
        for(int start:new int[]{0,(int)Valley.START/step}){
            System.out.printf("From s=%d m, %d rows, %d bytes plus header%n",step*start,rows-start,(rows-start)*ROW);
            for(int block:new int[]{rows,200,400,1000}){
                for(Mode mode:Mode.values()){
                    long total=HEADER;
                    IntSummaryStatistics stats=new IntSummaryStatistics();
                    int tail=0,n=0;
                    for(int i=start;i<rows;i+=block) {
                        int end=Math.min(i+block,rows);
                        byte[] part=Arrays.copyOfRange(b,HEADER+i*ROW,HEADER+end*ROW);
                        int compressed=roundTrip(part,mode);
                        total+=compressed;
                        if(end-i==block)stats.accept(compressed);else tail=compressed;
                        n++;
                    }
                    System.out.printf("%6d rows %-14s %4d blocks total=%8d bytes full block mean=%7.0f min=%6d max=%6d final partial=%d%n",block,mode,n,total,stats.getAverage(),stats.getCount()>0?stats.getMin():0,stats.getCount()>0?stats.getMax():0,tail);
                }
            }
        }
        System.out.println("All bytewise roundtrips OK.");
    }
}
