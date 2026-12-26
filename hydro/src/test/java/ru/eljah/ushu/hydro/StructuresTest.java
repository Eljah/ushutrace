package ru.eljah.ushu.hydro;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StructuresTest {
    private static final int M=17,N=61,I=30;
    private final double[] s=new double[N],b=new double[N],k=new double[N],z=new double[N],q=new double[N];
    public StructuresTest(){
        for(int i=0;i<N;i++){s[i]=5*i;b[i]=17;z[i]=120-.00065*s[i];q[i]=13;}
    }
    private Structures model(boolean mill){
        var works=new Structures(N,M);
        var site=mill?new Structures.Site("mill",1,"mill",150,I,new double[]{.8},.45,1.2,.25,.38,5,.85,.85):
            new Structures.Site("bridge",2,"bridge",150,I,new double[]{.5},.8,1.2,0,0,0,0,0);
        works.add(site,s,b);
        return works;
    }
    private List<Morph.Frame> run(Structures works,int epochs){
        List<Morph.Frame> frames=new ArrayList<>();
        Morph.runSteps(s,b,k,z,k,k,q,M,epochs,null,works,16,frames::add);
        return frames;
    }

    @Test public void checkedOsmCrossingsAreLocatedOnTheOriginalRiver()throws Exception{
        Path dir=Path.of("data");
        var valley=new Valley(Valley.read(dir.resolve("osm.csv"),dir.resolve("width.csv")),
            new Terrain(dir.resolve("N56E048.hgt.gz")));
        var works=Structures.read(valley,M,dir.resolve("structures.csv"));
        int[] stations={20360,36060,98685,99970,119355,121105,132675};
        assertEquals(stations.length,works.sites.size());
        for(int n=0;n<stations.length;n++){
            var t=works.sites.get(n);
            assertEquals(stations[n],valley.s[t.i()],0);
            assertEquals(t.s(),valley.s[t.i()],2.5);
            double blocked=0;
            for(int j=0;j<M;j++)blocked+=(1-works.open[t.i()*M+j])*valley.width[t.i()]/M;
            assertEquals(t.diameter()*t.centres().length,blocked,1e-10);
        }
        assertEquals(121106.915,works.sites.get(5).s(),.001);
        assertEquals(0,works.loss[works.sites.get(6).i()],0);
        assertThrows(IllegalArgumentException.class,()->Structures.locate(valley.nodes,1,56,48,56,48));
    }

    @Test public void highMayFlowRaisesWaterOverAnUnchangedBed(){
        double end=140252.818;
        assertEquals(13,Valley.flow(end,end,Valley.REFERENCE_MOUTH),1e-10);
        assertEquals(20,Valley.flow(end,end,Valley.MAY_MOUTH),1e-10);
        assertEquals(20*1070./1200,Valley.flow(end-18000,end,Valley.MAY_MOUTH),1e-10);
        assertEquals(17.67,Valley.flow(121105,end,Valley.MAY_MOUTH),.01);
        var works=model(true);
        var first=run(works,0).get(0);
        double[] higher=new double[N];
        Arrays.fill(higher,20);
        Morph.runSteps(s,b,k,z,k,k,higher,q,M,0,null,works,16,f->{
            assertArrayEquals(first.bed(),f.bed(),0);
            for(int i=0;i<N;i++)assertTrue(f.surface()[i]>first.surface()[i]);
            assertTrue(f.along()[8]>first.along()[8]);
            assertTrue(f.maxFluxError()<1e-10);
        });
    }

    @Test public void pierProducesHeadLossContractionAndDownstreamWake(){
        var works=model(false);
        var open=run(null,0).get(0);
        var bridge=run(works,0).get(0);
        int p=I*M+8;
        assertEquals(.2,works.open[p],1e-12);
        assertTrue(bridge.surface()[I-1]>open.surface()[I-1]);
        assertTrue(bridge.along()[p]<.3*open.along()[p]);
        assertTrue(bridge.along()[p-2]>open.along()[p-2]);
        assertTrue(bridge.along()[p+M]<open.along()[p+M]);
        assertArrayEquals(open.bed(),bridge.bed(),0);
    }

    @Test public void millOpeningStaysFasterAndRockDoesNotErode(){
        var works=model(true);
        var frames=run(works,8);
        for(var f:frames){
            assertTrue(f.along()[I*M+6]>1.5*f.along()[I*M+12]);
            assertTrue(f.surface()[I]-f.surface()[I+1]>.01);
            for(int j=(I-1)*M;j<(I+2)*M;j++)assertEquals(frames.get(0).bed()[j],f.bed()[j],0);
        }
        assertFalse(Arrays.equals(frames.get(0).bed(),frames.get(8).bed()));
    }

    @Test public void bothCasesConserveWaterAndMobileSand(){
        for(boolean mill:new boolean[]{false,true}){
            var works=model(mill);
            var frames=run(works,8);
            for(var f:frames){
                assertTrue(f.maxFluxError()<1e-10 && f.maxHeadError()<1e-9 && f.maxFroude()<1);
                assertEquals(0,f.residualM3(),1e-8);
                double delta=0;
                for(int i=0;i<N;i++){
                    double sum=0;
                    for(int j=0;j<M;j++){
                        int p=i*M+j;
                        sum+=b[i]/M*f.along()[p]*f.depth()[p];
                        double ds=i==0||i==N-1?2.5:5;
                        delta+=(f.bed()[p]-frames.get(0).bed()[p])*ds*b[i]/M*works.open[p]*(1-Morph.POROSITY);
                    }
                    assertEquals(q[i],sum,1e-10);
                }
                assertEquals(f.inM3()-f.outM3(),delta,1e-8);
            }
        }
    }

    @Test public void duplicateSitesAndOverlappingPiersAreRejected(){
        var works=model(false);
        assertThrows(IllegalArgumentException.class,()->works.add(works.sites.get(0),s,b));
        var overlap=new Structures.Site("bridge",3,"bad",200,40,new double[]{.5,.51},1,1.2,0,0,0,0,0);
        assertThrows(IllegalArgumentException.class,()->works.add(overlap,s,b));
    }
}
