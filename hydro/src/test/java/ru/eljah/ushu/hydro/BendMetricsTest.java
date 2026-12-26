package ru.eljah.ushu.hydro;

import org.junit.Test;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class BendMetricsTest {
    private static Morph.Frame frame(double[] h,double[] u,double[] v){
        double[] z=Arrays.stream(h).map(x->10-x).toArray();
        return new Morph.Frame(48,86400,new double[]{10},h,u,v,z,0,0,0,0,0,0,0,0,0,0,0);
    }

    private static Map<String,Double> read(String line){
        String[] names=BendMetrics.header().split(",",-1),values=line.split(",",-1);
        assertEquals(names.length,values.length);
        Map<String,Double> map=new HashMap<>();
        for(int i=0;i<names.length;i++){
            assertFalse(map.containsKey(names[i]));
            map.put(names[i],values[i].isEmpty()?Double.NaN:Double.parseDouble(values[i]));
        }
        return map;
    }

    private static Map<String,Double> section(boolean mirror,boolean rightTurn){
        double[] h=new double[17],u=new double[17],v=new double[17];
        for(int j=0;j<17;j++){
            int p=mirror?16-j:j;
            h[p]=j<8?Math.min(j+1,4):1;
            u[p]=j<8?3:2;
            v[p]=j<8?4:0;
        }
        h[8]=u[8]=v[8]=999;  // an unpaired centreline cannot favour either bank
        return read(BendMetrics.row(frame(h,u,v),new double[]{rightTurn?.02:-.02},
            new double[]{17},17,new double[]{mirror?1:6},new double[]{mirror?6:1}));
    }

    @Test public void reflectedAxisAndMirroredFlowGiveTheSamePairs(){
        Map<String,Double> d=section(false,true);
        assertEquals(d,section(true,false));
        assertEquals(105,d.size());
        assertEquals(3,d.get("all_speed_ms_median_delta"),1e-12);
        assertEquals(3,d.get("all_edge_speed_ms_median_delta"),1e-12);
        assertEquals(2.25,d.get("all_depth_m_median_delta"),1e-12);
        assertEquals(1,d.get("all_edge_depth_m_median_delta"),1e-12);
        assertEquals(1,d.get("all_margin_slope_m_m_median_delta"),1e-12);
        assertEquals(.8,d.get("all_zero_shore_slope_m_m_median_delta"),1e-12);
        assertEquals(5,d.get("all_relief_m_median_delta"),1e-12);
        assertEquals(1,d.get("all_outer_joint_fraction"),0);
        d=section(false,false);
        assertEquals(-3,d.get("all_speed_ms_median_delta"),0);
        assertEquals(-2.25,d.get("all_depth_m_median_delta"),0);
        assertEquals(1,d.get("all_speed_ms_inner_gt_fraction"),0);
        assertEquals(0,d.get("all_outer_joint_fraction"),0);
    }

    @Test public void deeperEdgeAndGentlerWetMarginCanCoexist(){
        double[] h={4,4,4,4,4,3,2,1},u={3,3,3,3,2,2,2,2};
        var d=read(BendMetrics.row(frame(h,u,new double[8]),new double[]{.1},new double[]{8},8));
        assertEquals(1.5,d.get("all_depth_m_median_delta"),0);
        assertEquals(-1,d.get("all_margin_slope_m_m_median_delta"),0);
        assertEquals(.4,d.get("all_zero_shore_slope_m_m_median_delta"),1e-12);
        assertEquals(0,d.get("all_outer_joint_fraction"),0);
        assertEquals(1,d.get("all_outer_joint_zero_shore_fraction"),0);
        assertEquals(0,d.get("all_relief_n"),0);
        assertTrue(d.get("all_relief_m_median_delta").isNaN());
    }

    @Test public void signReversalsAndNearlyStraightRowsDoNotBecomeStableBends(){
        double[] k={0,.01,.01,.01,.01,.01,.01,.01,-.01,.001,1e-11};
        int n=k.length;
        double[] width=new double[n],left=new double[n],right=new double[n];
        Arrays.fill(width,10);
        left[1]=Double.NaN;
        var d=read(BendMetrics.row(frame(new double[3*n],new double[3*n],new double[3*n]),k,width,3,left,right));
        assertEquals(2,d.get("straight_n"),0);
        assertEquals(1,d.get("weak_n"),0);
        assertEquals(9,d.get("all_n"),0);
        assertEquals(8,d.get("strong_n"),0);
        assertEquals(7,d.get("transition_n"),0);
        assertEquals(1,d.get("stable_n"),0);
        assertEquals(8,d.get("all_relief_n"),0);
        assertEquals(0,d.get("stable_depth_m_inner_gt_fraction"),0);
        assertEquals(0,d.get("stable_depth_m_outer_gt_fraction"),0);
        assertEquals(0,d.get("all_outer_joint_fraction"),0);
    }

    @Test public void medianUsesPairedDifferencesAndKeepsBothSigns(){
        double[] u={1,1,2,3,8,1,1,2};
        var d=read(BendMetrics.row(frame(new double[8],u,new double[8]),new double[]{.01,.01},
            new double[]{4,4},4));
        // Pair deltas are -1.5 and +3.0. The median of two is their midpoint.
        assertEquals(.75,d.get("all_speed_ms_median_delta"),0);
        assertEquals(0,d.get("strong_n"),0);
        assertTrue(d.get("strong_outer_joint_fraction").isNaN());
    }

    @Test public void incorrectGeometryFailsBeforeReportingFractions(){
        Morph.Frame f=frame(new double[8],new double[8],new double[8]);
        assertThrows(IllegalArgumentException.class,
            ()->BendMetrics.row(f,new double[]{.01},new double[]{4},17));
        assertThrows(IllegalArgumentException.class,
            ()->BendMetrics.row(f,new double[]{.01},new double[]{0},8));
    }

    @Test public void sectionAuditReadsOnlyCompleteMatchingStudySnapshots() throws IOException {
        var file=Files.createTempFile("bend-study-", ".bin");
        try{
            try(var out=new DataOutputStream(Files.newOutputStream(file))){
                out.writeInt(8);
                out.writeInt(Expedition.M);
                for(int f=1;f<=4;f++)for(int j=0;j<Expedition.M;j++)out.writeDouble(f+j*.01);
            }
            var frame=BendSections.load(file,1);
            assertEquals(8,frame.epoch());
            assertEquals(1,frame.bed()[0],0);
            assertEquals(2.01,frame.depth()[1],1e-12);
            assertEquals(3.02,frame.along()[2],1e-12);
            assertEquals(4.03,frame.cross()[3],1e-12);
            assertThrows(IOException.class,()->BendSections.load(file,2));
            Files.write(file,new byte[]{0});
            assertThrows(IOException.class,()->BendSections.load(file,1));
        }finally{
            Files.deleteIfExists(file);
        }
    }
}
