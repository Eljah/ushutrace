package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Flow;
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
}
