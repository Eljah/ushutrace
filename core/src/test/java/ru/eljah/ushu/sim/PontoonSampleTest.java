package ru.eljah.ushu.sim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class PontoonSampleTest {
    private static GeoRiver bends() throws IOException {
        try(InputStream in=PontoonSampleTest.class.getResourceAsStream("/assets/yushut.bin")){
            assertNotNull(in);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            byte[] block=new byte[8192];
            for(int n;(n=in.read(block))>0;)bytes.write(block,0,n);
            return new GeoRiver(bytes.toByteArray(),84390);
        }
    }

    // Reconstruct the old two-step calculation from the public survey coordinates.
    private static void checkWater(GeoRiver river,double x,double y,double reference){
        double s=river.station(x,y,reference);
        double d=river.offset(x,y,s),angle=river.direction(s);
        double h=river.waterDepth(d,s),along=river.speed(d,s),cross=river.drift(d,s);
        assertEquals(h,river.depth(x,y),0);
        assertEquals(sin(angle)*along+cos(angle)*cross,river.vx(x,y),0);
        assertEquals(cos(angle)*along-sin(angle)*cross,river.vy(x,y),0);
    }

    @Test public void sharedProjectionMatchesIndependentLookupAcrossTheWholeCourse() throws IOException {
        GeoRiver f=bends();
        for(double s=0;s<=600;s+=.5){
            for(double hint:new double[]{s-2.2,s,s+2.2}){
                f.locate(hint);
                for(double offset:new double[]{f.left(s)-.12,f.left(s)+.12,-.89,.89,f.right(s)-.12,f.right(s)+.12}){
                    double x=f.east(offset,s),y=f.north(offset,s);
                    double section=f.station(x,y,hint);
                    assertEquals(f.offset(x,y,section),f.pontoonOffset(x,y,section,hint),0);
                    checkWater(f,x,y,hint);
                }
            }
        }
    }

    @Test public void aDifferentReachHintCannotPoisonTheWaterSample() throws IOException {
        GeoRiver f=bends();
        double x=f.east(0,375),y=f.north(0,375);
        double local=f.station(x,y,375),distant=f.station(x,y,300);
        // On this bend the two reference stations produce different projections.
        assertNotEquals(f.waterDepth(f.offset(x,y,local),local),
                        f.waterDepth(f.offset(x,y,distant),distant),.01);
        f.locate(375);
        f.pontoonOffset(x,y,local,375);
        checkWater(f,x,y,375);
        f.locate(300);
        assertEquals(f.offset(x,y,local),f.pontoonOffset(x,y,local,375),0);
        checkWater(f,x,y,300);
        f.locate(375);
        checkWater(f,x,y,375);
    }
}
