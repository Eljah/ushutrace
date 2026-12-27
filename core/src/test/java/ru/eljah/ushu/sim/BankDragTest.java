package ru.eljah.ushu.sim;

import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class BankDragTest {
    @Test public void outerHalfCellsReachStillWaterAndDryLandWithoutMovingAtlasSamples() throws Exception {
        byte[] bytes=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        for(int origin:new int[]{98710,108960,109655}){
            GeoRiver f=new GeoRiver(bytes,origin);
            for(double s:new double[]{0,1.25,10})for(int side:new int[]{-1,1}){
                f.locate(s);
                double edge=side<0?f.left(s):f.right(s),mid=f.stripCenter(side<0?0:16,s);
                double h=f.waterDepth(mid,s),along=f.speed(mid,s),cross=f.drift(mid,s);
                if(origin==108960&&s==0&&side>0){
                    assertTrue(along>2);
                    assertTrue(f.speed(edge-.1,s)<.30);
                }
                for(double fraction:new double[]{-.2,0,.1,.5,.9,1}){
                    double d=edge+fraction*(mid-edge),k=max(0,fraction);
                    double east=f.east(d,s),north=f.north(d,s),t=f.direction(s);
                    assertEquals(k*h,f.waterDepth(d,s),1e-7);
                    assertEquals(k*along,f.speed(d,s),1e-7);
                    assertEquals(k*cross,f.drift(d,s),1e-7);
                    assertEquals(k*h,f.depth(east,north),1e-6);
                    assertEquals(k*(sin(t)*along+cos(t)*cross),f.vx(east,north),1e-6);
                    assertEquals(k*(cos(t)*along-sin(t)*cross),f.vy(east,north),1e-6);
                }
            }
        }
    }

    @Test public void mappedCurrentSwingsFreeFloatEvenBeforeTheHullTouchesTheBank() throws Exception {
        byte[] bytes=Files.readAllBytes(Paths.get("src/main/resources/assets/yushut.bin"));
        for(int side:new int[]{-1,1}){
            GeoRiver f=new GeoRiver(bytes,side<0?131415:107085);
            Boat b=new Boat(f);
            // In the launch section the near tube axis is 39 cm from the waterline.
            double d=(side<0?f.left(0):f.right(0))-side*(.89+.39);
            b.x=f.east(d,0);
            b.y=f.north(d,0);
            b.vx=f.vx(b.x,b.y);
            b.vy=f.vy(b.x,b.y);
            double yaw=b.yaw;
            assertTrue(b.sounding(-side).meanSpeed>b.sounding(side).meanSpeed+.5);
            for(int i=0;i<240;i++){
                b.step(1./120);
                assertFalse(b.grounded());
            }
            assertEquals(0,b.contacts);
            assertTrue(side*sin(b.yaw-yaw)>sin(toRadians(1.2)));
        }
    }

    // Straight test reach. Only the outer metre of either bank is slow.
    private static class Reach implements Flow {
        final double marginDepth,marginSpeed;
        Reach(double depth,double speed){marginDepth=depth;marginSpeed=speed;}
        public double left(double s){return 0;}
        public double right(double s){return 20;}
        public double center(double s){return 10;}
        public double width(double s){return 20;}
        public double distance(double s){return s;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return x<1||x>19?marginSpeed:1.6;}
        public double depth(double x,double y){return x<1||x>19?marginDepth:1;}
    }

    private static Boat drift(double depth,double speed,double x,double vx){
        Boat b=new Boat(new Reach(depth,speed));
        b.x=x;
        b.vx=vx;
        b.step(.8);
        return b;
    }

    @Test public void narrowClearanceMagnifiesLocalSlipButDoesNotAnchorACoMovingHull(){
        Boat same=drift(2,1.6,1.31,0);
        assertEquals(1.6,same.vy,1e-8);
        assertEquals(0,same.yaw,1e-8);
        // Both near-bank floats still see the same 0.16 m/s strip. The first
        // has only 11 cm of free space on its outside, the second has 50 cm.
        Boat near=drift(2,.16,1.31,0),wide=drift(2,.16,1.70,0);
        assertFalse(near.grounded());
        assertEquals(0,near.contacts);
        assertTrue(near.vy<wide.vy-.03);
        assertTrue(near.yaw<wide.yaw-toRadians(.3));
        Boat opposite=drift(2,.16,20-1.31,0);
        assertEquals(-near.yaw,opposite.yaw,1e-8);
        assertEquals(near.vy,opposite.vy,1e-8);
    }

    @Test public void aShoalSlowsOneFloatBeforeAndAfterTouchdown(){
        Boat deep=drift(2,.16,1.31,0);
        Boat shallow=drift(.17,.16,1.31,0);
        Boat sand=drift(.08,.16,1.31,0);
        assertFalse(shallow.grounded());
        assertTrue(shallow.vy<deep.vy-.04);
        assertTrue(shallow.yaw<deep.yaw);
        assertTrue(sand.grounded());
        assertTrue(sand.vy<.8);
        assertTrue(sand.yaw<toRadians(-5));
    }

    @Test public void bankFrictionOpposesSlidingAndReleasesOnSeparation(){
        Boat left=drift(2,1.6,1.4,-.8),right=drift(2,1.6,18.6,.8);
        assertFalse(left.grounded());
        assertEquals(1,left.contacts);
        assertTrue(left.vx>0);
        assertTrue(left.vy>0&&left.vy<1.35);
        assertEquals(left.vy,right.vy,1e-8);
        assertEquals(-left.yaw,right.yaw,1e-8);
        left.step(2);
        assertEquals(1,left.contacts);
        assertTrue(left.vy>right.vy);
    }

    @Test public void exposedSternSwingsDownstreamAroundAStuckBow(){
        Boat b=new Boat(new Reach(1,1.4){
            public double depth(double x,double y){return x<1.1&&y>1?.04:1;}
            public double vy(double x,double y){return x<1.1&&y>1?0:1.4;}
            public double vx(double x,double y){return y<0?1:0;}
        });
        b.x=1.4;
        b.vy=0;
        b.step(2);
        assertTrue(b.grounded());
        assertEquals(0,b.contacts);
        assertTrue(abs(b.worldX(0,2,.14)-1.4)<.25);
        assertTrue(b.worldX(0,-2,.14)-1.4>1.3);
        assertTrue(b.yaw<toRadians(-20));
    }
}
