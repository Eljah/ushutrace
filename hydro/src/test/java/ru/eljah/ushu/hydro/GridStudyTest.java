package ru.eljah.ushu.hydro;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class GridStudyTest {
    @Test public void groupedStripsPreserveDischargeAndHandleDryCells(){
        double h1=.8,h2=1.2,u1=2,u2=.4;
        assertEquals(h1*u1+h2*u2,(h1+h2)*GridStudy.combine(h1,h2,u1,u2),1e-12);
        assertEquals(-2,GridStudy.combine(0,1,4,-2),0);
        assertEquals(0,GridStudy.combine(0,0,4,-2),0);
    }

    @Test public void coreMirrorsAndDoesNotChooseAnArbitraryTiedPeak(){
        double[] a={2,1,1,0},b={0,1,1,2},l={0,0,0,3},r={3,0,0,0};
        assertEquals(.375,GridStudy.core(a,new double[4],0,4,1),0);
        assertEquals(.375,GridStudy.core(b,new double[4],0,4,-1),0);
        assertEquals(-.375,GridStudy.core(a,l,0,4,1),1e-12);
        assertEquals(-.375,GridStudy.core(b,r,0,4,-1),1e-12);
        assertEquals(0,GridStudy.core(new double[]{9,1,1,1,1},new double[5],1,4,1),1e-12);
        assertEquals(0,GridStudy.core(new double[]{2,1,2},new double[3],0,3,1),1e-12);
    }

    @Test public void doublingIdenticalStripsDoesNotShiftTheCore(){
        double pos=GridStudy.core(new double[]{1,.8,.92},new double[3],0,3,1);
        assertTrue(pos>0);
        assertEquals(pos,GridStudy.core(new double[]{1,1,.8,.8,.92,.92},new double[6],0,6,1),1e-12);
        assertThrows(IllegalArgumentException.class,()->GridStudy.core(new double[3],new double[3],0,3,1));
        assertThrows(IllegalArgumentException.class,()->GridStudy.core(new double[]{Double.NaN,1},new double[2],0,2,1));
    }

    @Test public void directionChangeStartsAnotherBendAndSiteExcludesTheWholeRun(){
        double[] k=new double[16],width=new double[16];
        Arrays.fill(width,8);
        Arrays.fill(k,1,8,.02);
        Arrays.fill(k,8,15,-.02);
        k[15]=1e-11;
        boolean[] site=new boolean[16];
        var first=new GridStudy.Bend(1,4,7,1);
        var second=new GridStudy.Bend(8,11,14,-1);
        assertEquals(List.of(first,second),GridStudy.bends(k,width,site));
        site[1]=true;
        assertEquals(List.of(second),GridStudy.bends(k,width,site));
        k[15]=-.02;
        assertTrue(GridStudy.bends(k,width,site).isEmpty());
    }

    @Test public void aWeakShortOrOffCentrePeakIsExcluded(){
        double[] k=new double[11],width=new double[11];
        boolean[] site=new boolean[11];
        Arrays.fill(k,1,10,.02);
        Arrays.fill(width,4);
        assertTrue(GridStudy.bends(k,width,site).isEmpty());
        Arrays.fill(width,10);
        k[2]=.03;
        assertTrue(GridStudy.bends(k,width,site).isEmpty());
        Arrays.fill(k,1,10,.011);
        assertTrue(GridStudy.bends(k,width,site).isEmpty());
    }
}
