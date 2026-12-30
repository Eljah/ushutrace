package ru.eljah.ushu.sim;

import com.badlogic.gdx.utils.Base64Coder;
import java.util.Arrays;

/** Bounded little-endian save stream shared by the JVM and GWT. The checksum
 * detects truncation and accidental corruption. It is not a trust boundary. */
public final class Snapshot {
    private static final int MAX=2*1024*1024;
    public final boolean reading;
    private byte[] bytes;
    private int pos;
    public Snapshot(){
        reading=false;
        bytes=new byte[8192];
    }
    public Snapshot(String data){
        reading=true;
        if(data==null||data.length()>MAX*4/3+4)throw invalid();
        bytes=Base64Coder.decode(data);
        if(bytes.length<4||bytes.length>MAX)throw invalid();
        pos=bytes.length-4;
        if(checksum()!=i(0))throw invalid();
        pos=0;
    }
    public static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid race checkpoint");}
    private int checksum(){
        // GWT optimises plain int multiplication into a JS number. Keep
        // both halves bounded so the browser and JVM agree after overflow.
        int low=1,high=0;
        for(int j=0;j<pos;j++){
            int product=low*31+bytes[j];
            low=product&65535;
            high=(high*31+(product>>16))&65535;
        }
        return low|(high<<16);
    }
    public String encode(){
        if(reading)throw invalid();
        i(checksum());
        return new String(Base64Coder.encode(Arrays.copyOf(bytes,pos)));
    }
    public void end(){if(reading&&pos!=bytes.length-4)throw invalid();}
    private int octet(int v){
        if(reading){
            if(pos>=bytes.length)throw invalid();
            return bytes[pos++]&255;
        }
        if(pos==bytes.length){
            if(pos>=MAX)throw invalid();
            bytes=Arrays.copyOf(bytes,pos*2);
        }
        bytes[pos++]=(byte)v;return v&255;
    }
    public int i(int v){
        return octet(v)|(octet(v>>>8)<<8)|(octet(v>>>16)<<16)|(octet(v>>>24)<<24);
    }
    public double d(double v){
        long bits=Double.doubleToLongBits(v);
        int lo=i((int)bits),hi=i((int)(bits>>>32));
        return Double.longBitsToDouble(((long)hi<<32)|(lo&0xffffffffL));
    }
    public boolean b(boolean v){return octet(v?1:0)!=0;}
    public void ints(int[] a){for(int j=0;j<a.length;j++)a[j]=i(a[j]);}
    public void doubles(double[] a){for(int j=0;j<a.length;j++)a[j]=d(a[j]);}
    public void flags(boolean[] a){for(int j=0;j<a.length;j++)a[j]=b(a[j]);}
    public void bytes(byte[] a){for(int j=0;j<a.length;j++)a[j]=(byte)octet(a[j]);}
}
