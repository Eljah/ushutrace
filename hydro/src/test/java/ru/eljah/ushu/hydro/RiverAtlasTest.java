package ru.eljah.ushu.hydro;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.*;

public class RiverAtlasTest {
    private static final int N=7,M=17;
    private final double[] stations=new double[N],width=new double[N],curve=new double[N];
    private final double length=140252.8;

    private Morph.MobileFrame example(double mouth) {
        double[] levels=new double[N],toe=new double[N*2];
        double[] h=new double[M*N],u=new double[M*N],v=new double[M*N],bed=new double[M*N];
        Arrays.fill(width,17);
        Arrays.fill(curve,.04);
        Arrays.fill(levels,90.25);
        Arrays.fill(h,1);
        for(int i=0;i<N;i++){
            stations[i]=100000+5*i;
            // Widening adds enough weight to turn the left bank side into the
            // shallower half even though its unweighted mean is larger.
            toe[2*i]=1.25;
            toe[2*i+1]=.375;
            h[i*M]=.5;
            h[i*M+1]=1.6;
            double area=17+.1+1.25*.5+.375;
            for(int p=i*M;p<(i+1)*M;p++){
                bed[p]=levels[i]-h[p];
                u[p]=Valley.flow(stations[i],length,mouth)/area;
                v[p]=-.137;
            }
        }
        var f=new Morph.Frame(0,0,levels,h,u,v,bed,0,0,0,0,0,0,.4,0,0,0,0);
        return new Morph.MobileFrame(f,toe,new double[2*N],new double[2*N],new double[2*N],0,0,.4,0,0);
    }

    @Test public void sixComparableSnapshotsAtMayFlow() {
        assertEquals(Set.of(0,1,6,48,96,144),RiverAtlas.KEEP);
        for(int e:RiverAtlas.KEEP)assertEquals(20,DepthStudy.mouth(e),0);
    }

    @Test public void weightedDepthChangesSidesAndFluxTracksTheHydrograph() {
        for(double q:new double[]{3,13,20}){
            var b=example(q);
            var stats=RiverAtlas.verify(b,stations,length,width,curve,q);
            assertEquals(1,stats.stable());
            assertEquals(0,stats.outer());
            assertEquals(1.6,stats.maxDepth(),1e-12);
            assertEquals(0,stats.fluxError(),1e-12);
            Arrays.fill(curve,-.04);
            assertEquals(1,RiverAtlas.verify(b,stations,length,width,curve,q).outer());
            assertThrows(IllegalStateException.class,()->RiverAtlas.verify(b,stations,length,width,curve,q+.1));
        }
    }

    @Test public void binaryLayoutUsesActualBedChangeEvenWhereDry() {
        var b=example(20);
        var f=b.field();
        double[] initial=f.bed().clone();
        f.depth()[0]=0;
        f.bed()[0]=f.surface()[0]+.25;
        f.bed()[1]-=.08;
        ByteBuffer cells=ByteBuffer.wrap(RiverAtlas.cells(f,initial)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(M*N*8,cells.capacity());
        assertEquals(0,cells.getShort());
        assertEquals(Math.round(1000*f.along()[0]),cells.getShort());
        assertEquals(-137,cells.getShort());
        assertEquals(750,cells.getShort());
        assertEquals(-80,cells.getShort(14));
        ByteBuffer z=ByteBuffer.wrap(RiverAtlas.levels(b)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(12*N,z.capacity());
        assertEquals(90.25,z.getFloat(),0);
        assertEquals(1.25,z.getFloat(),0);
        assertEquals(.375,z.getFloat(),0);
    }

    @Test public void rejectsInvalidCellsAndGeometryBeforePublishing() {
        var b=example(20);
        b.field().cross()[2]=Double.NaN;
        assertThrows(IllegalStateException.class,()->RiverAtlas.verify(b,stations,length,width,curve,20));
        b.field().cross()[2]=0;
        b.toe()[1]=-.125;
        assertThrows(IllegalStateException.class,()->RiverAtlas.verify(b,stations,length,width,curve,20));
        b.toe()[1]=.375;
        b.field().bed()[5]+=.2;
        assertThrows(IllegalStateException.class,()->RiverAtlas.verify(b,stations,length,width,curve,20));
        assertThrows(IllegalArgumentException.class,()->RiverAtlas.verify(b,new double[1],length,width,curve,20));
    }
}
