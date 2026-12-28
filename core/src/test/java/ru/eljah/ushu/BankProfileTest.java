package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public class BankProfileTest {
    private static final class Reach implements Flow {
        double origin,turn,hill;
        public double left(double s){return -6;}
        public double right(double s){return 6;}
        public double center(double s){return 0;}
        public double width(double s){return 12;}
        public double distance(double s){return s;}
        public double depth(double e,double n){return 1;}
        public double vx(double e,double n){return 0;}
        public double vy(double e,double n){return 1;}
        public double direction(double s){return Math.PI+turn*(s+origin);}
        public double origin(){return origin;}
        public double relief(int side,double s){return hill;}
    }
    @Test public void sceneryIsAnchoredInRiverMetres(){
        Reach r=new Reach();
        r.origin=98710;
        for(int side:new int[]{-1,1}){
            BankProfile a=new BankProfile(r,110,side);
            r.origin+=100;
            BankProfile b=new BankProfile(r,10,side);
            assertEquals(a.seed,b.seed);
            assertEquals(a.marsh,b.marsh,0);
            assertArrayEquals(a.height,b.height,0);
        }
    }
    @Test public void cutBankAlternatesWithBendsAndRespondsToRelief(){
        Reach r=new Reach();
        for(int side:new int[]{-1,1}){
            r.turn=-side*.03;
            BankProfile outer=new BankProfile(r,0,side);
            r.turn=-r.turn;
            BankProfile inner=new BankProfile(r,0,side);
            assertTrue(outer.steep>inner.steep);
            assertTrue(outer.rise>inner.rise);
            assertTrue(outer.wood>=inner.wood);
            r.hill=9;
            BankProfile high=new BankProfile(r,0,side);
            assertTrue(high.slope>inner.slope);
            assertTrue(high.steep>inner.steep);
            r.hill=0;
        }
    }
    @Test public void shorelineStaysAtWaterLevelAcrossExtremeBends(){
        Reach r=new Reach();
        for(int i=-20;i<640;i++){
            r.turn=Math.cos(i*.03)*.06;
            r.hill=Math.sin(i*.02)*12;
            BankProfile b=new BankProfile(r,i,(i&1)==0?1:-1);
            assertEquals(0,b.height[0],0);
            for(int j=1;j<b.dist.length;j++){
                assertTrue(b.dist[j]>b.dist[j-1]);
                assertTrue(b.height[j]>=b.height[j-1]);
            }
        }
    }

    private static byte[] survey(String name)throws Exception{
        return Files.readAllBytes(Paths.get("src/main/resources/assets/"+name+".bin"));
    }

    @Test public void iletCutFollowsTheCurrentEvenWhenBothValleySidesAreHigh()throws Exception{
        byte[] y=survey("yushut");
        // Identical planform and two high valley sides. Swap the deep jet
        // and newly emerged bar, then leave only gently flowing water.
        for(int jet:new int[]{-1,1,0}){
            byte[] i=survey("ilet");
            ByteBuffer data=ByteBuffer.wrap(i).order(ByteOrder.LITTLE_ENDIAN);
            for(int row=98;row<=102;row++){
                int k=20+row*130;
                data.putFloat(k+12,10);
                data.putFloat(k+16,10);
                for(int j=0;j<17;j++){
                    int cell=k+28+j*6;
                    int side=j<8?-1:1;
                    boolean fast=side==jet,sand=side==-jet&&(j<2||j>14);
                    data.putShort(cell,(short)(fast?1800:sand?-170:450));
                    data.putShort(cell+2,(short)(fast?950:sand?0:160));
                    data.putShort(cell+4,(short)0);
                }
            }
            GeoRiver r=GeoRiver.journey(y,i,140755);
            for(int side:new int[]{-1,1}){
                BankProfile bank=new BankProfile(r,0,side);
                if(side==jet){
                    assertTrue(bank.steep>.8);
                    assertTrue(bank.rise>1);
                    assertEquals(0,bank.bar,0);
                }else{
                    assertTrue(bank.steep<.2);
                    assertTrue(bank.rise<.5);
                    if(side==-jet){
                        assertEquals(.17,bank.toe,1e-8);
                        assertTrue(bank.bar>.9);
                    }
                }
            }
        }
    }

    @Test public void iletBanksAlternateAndMatchTheExposedProfile()throws Exception{
        GeoRiver r=GeoRiver.journey(survey("yushut"),survey("ilet"),0);
        int left=0,right=0,flat=0,bar=0;
        for(int s=140255;s<GeoRiver.FINISH;s++){
            BankProfile a=new BankProfile(r,s,-1),b=new BankProfile(r,s,1);
            assertFalse("two cut banks at "+s,a.steep>.48&&b.steep>.48);
            if(a.steep>.48)left++;
            else if(b.steep>.48)right++;
            else flat++;
            assertEquals(r.bed(r.left(s),s),a.height[0],1e-8);
            assertEquals(r.bed(r.right(s),s),b.height[0],1e-8);
            if(a.bar>.5||b.bar>.5)bar++;
        }
        assertTrue(left>0&&right>0&&flat>0&&bar>0);
    }
}
