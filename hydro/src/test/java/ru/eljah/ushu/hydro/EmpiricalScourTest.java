package ru.eljah.ushu.hydro;

import java.util.Arrays;
import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.hydro.EmpiricalScour.*;

public class EmpiricalScourTest {
    @Test public void tabulatedOuterDepthNotActiveMean() {
        double[] ratio={.16,.20,.25,.33,.50}, epsilon={1.48,1.84,2.20,2.57,3};
        for(int i=0;i<ratio.length;i++){
            Estimate e=estimate(10/ratio[i],10,1);
            assertEquals(ALTUNIN,e.method());
            assertEquals(epsilon[i],e.maximum(),1e-12);
        }
        assertEquals(2.02,estimate(10/.225,10,1).maximum(),1e-12);
    }

    @Test public void maynordCrossingDimensionsAndLimits() {
        Estimate m=estimate(80,20,.8);
        assertEquals(MAYNORD,m.method());
        assertEquals(.8*(1.8-.051*4+.0084*25),m.maximum(),1e-12);
        assertEquals(LIMITED,estimate(12,12,1).method());
        assertEquals(1.8-.051*1.5+.0084*20,estimate(12,12,1).maximum(),1e-12);
        assertEquals(BACKGROUND,estimate(240,20,.8).method());
        assertThrows(IllegalArgumentException.class,()->estimate(80,0,1));
    }

    private static double flow(double[] h,double[] n) {
        double s=0;
        for(int i=0;i<h.length;i++)s+=n[i]*pow(h[i],5.0/3);
        return s;
    }

    @Test public void reversingCurvatureFlipsThePoolAtConstantConveyance() {
        double[] left=new double[M],friction=new double[M];
        for(int j=0;j<M;j++){
            left[j]=1-.006*(j-8)*(j-8);
            friction[j]=28-.08*(j-8)*(j-8);
        }
        double[] right=left.clone();
        double q=flow(left,friction);
        assertEquals(1.35,redistribute(left,friction,18,1,1.35),1e-8);
        assertEquals(1.35,redistribute(right,friction,18,-1,1.35),1e-8);
        for(int j=0;j<M;j++){
            assertEquals(left[j],right[M-1-j],1e-10);
            assertTrue(left[j]>0);
        }
        assertEquals(q,flow(left,friction),1e-9);
        assertTrue(left[3]>left[8]&&left[8]>left[13]);
    }

    @Test public void noFillingExistingHolesOrExcavatingUnboundedTrenches() {
        double[] h=new double[M],factor=new double[M];
        Arrays.fill(h,1);
        Arrays.fill(factor,20);
        assertEquals(1,redistribute(h,factor,6,1,.8),0);
        double q=flow(h,factor);
        double max=redistribute(h,factor,6,1,8);
        assertTrue(max>1 && max<8);
        for(int j=1;j<M;j++)assertTrue(abs(h[j]-h[j-1])<=6*SandBank.REPOSE/M+1e-9);
        assertEquals(q,flow(h,factor),1e-9);
    }
}
