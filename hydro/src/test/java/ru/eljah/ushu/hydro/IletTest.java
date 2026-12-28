package ru.eljah.ushu.hydro;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.hydro.Ilet.*;

public class IletTest {
    private static final Path ASSETS=Path.of("../core/src/main/resources/assets");
    private static Ilet r;

    @BeforeClass public static void survey()throws Exception{
        r=new Ilet(Path.of("data"),Path.of("../docs/data/ilet-ways.csv"),
            ASSETS.resolve("yushut.bin"),Path.of("../web/src/main/site/atlas/flow/z144.bin"));
    }

    @Test public void twoMappedCrossingsAndFinalFraction(){
        assertEquals(1837,r.s.length);
        assertEquals(140255,r.s[0],0);
        assertEquals(149434.138,r.s[N-1],1e-6);
        assertEquals(4.138,r.s[N-1]-r.s[N-2],1e-6);
        assertEquals(48.329739357,r.axis[N-1].lon(),1e-7);
        assertEquals(56.133529035,r.axis[N-1].lat(),1e-7);
        assertEquals(2,r.works.sites.size());
        assertEquals(146997.443,r.works.sites.get(0).s(),.002);
        assertEquals(195670640,r.works.sites.get(0).osm());
        assertEquals(57017909,r.works.sites.get(1).osm());
        assertEquals(END,r.works.sites.get(1).s(),0);
        for(var site:r.works.sites){
            assertTrue(r.works.loss[site.i()]>0);
            for(double c:site.centres()){
                int p=site.i()*M+(int)(c*M);
                assertTrue(r.works.open[p]<1&&r.works.open[p]>0);
                assertTrue(r.h[p]>0);
            }
        }
    }

    @Test public void innerBanksNeverFoldAndAdjacentMeandersDoNotInflateWidth(){
        for(int i=1;i<N;i++){
            P delta=r.axis[i].sub(r.axis[i-1]);
            double advance=min(r.normal[i].cross(delta),r.normal[i-1].cross(delta));
            double sweep=.5*max(r.width[i],r.width[i-1])*r.normal[i].sub(r.normal[i-1]).norm();
            assertTrue("Fold at "+r.s[i],advance>sweep);
            assertTrue(r.width[i]>25&&r.width[i]<100);
            assertTrue(abs(r.width[i]-r.width[i-1])<5);
        }
    }

    @Test public void twoContinuousIslandsWithOpenChannelsAndConservedFlow(){
        int islands=0;
        boolean previous=false;
        assertEquals(15.5,r.q[0],.25);
        for(int i=0;i<N;i++){
            if(r.s[i]-MOUTH>=65)assertEquals(Q,r.q[i],1e-9);
            if(i>0)assertTrue(r.q[i]>=r.q[i-1]&&r.level[i]<r.level[i-1]);
            boolean dry=false;
            double flux=0;
            for(int j=0;j<M;j++){
                int k=i*M+j;
                assertTrue(Double.isFinite(r.h[k])&&r.u[k]>=0&&Double.isFinite(r.v[k]));
                if(r.h[k]<=0){
                    assertEquals(0,r.u[k],0);
                    assertEquals(0,r.v[k],0);
                    dry|=r.h[k]==0;
                }
                flux+=r.h[k]*r.u[k]*r.width[i]/M;
            }
            if(dry){
                double left=0,right=0;
                for(int j=0;j<M&&r.h[i*M+j]!=0;j++)left=max(left,r.h[i*M+j]);
                for(int j=M-1;j>=0&&r.h[i*M+j]!=0;j--)right=max(right,r.h[i*M+j]);
                assertTrue(left>.3&&right>.3);
                if(!previous)islands++;
            }
            previous=dry;
            assertEquals(r.q[i],flux,1e-8);
        }
        assertEquals(2,islands);
    }

    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private static ByteBuffer load(Path file)throws Exception{
        return ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
    }
    @Test public void samePhysicalCellsInAtlasAndGameAndContinuousEntry()throws Exception{
        Path output=tmp.getRoot().toPath(),data=output.resolve("atlas/data");
        r.write(output);
        assertEquals(-1L,Files.mismatch(ASSETS.resolve("ilet-drift.bin"),output.resolve("ilet-drift.bin")));
        ByteBuffer game=load(output.resolve("ilet.bin")),geo=load(data.resolve("ilet-geo.bin")),
            z=load(data.resolve("ilet-z.bin")),cells=load(data.resolve("ilet-e.bin"));
        for(int word:new int[]{0x55534833,N,M,STEP,144})assertEquals(word,game.getInt());
        ByteBuffer up=load(ASSETS.resolve("yushut.bin"));
        int prev=20+(FIRST-1)*130;
        assertEquals(5,hypot(game.getFloat(20)-up.getFloat(prev),game.getFloat(24)-up.getFloat(prev+4)),.25);
        assertEquals(up.getFloat(prev+8),game.getFloat(28),.6);
        for(int j=0;j<M;j++){
            assertEquals(up.getShort(prev+28+j*6)-180,game.getShort(48+j*6),15);
            assertEquals(up.getShort(prev+30+j*6),game.getShort(50+j*6),25);
        }
        for(int i=0;i<N;i++){
            assertEquals((float)r.s[i],geo.getFloat(i*44+40),0);
            assertEquals(geo.getFloat(i*44+24),z.getFloat(i*12),0);
            assertEquals(geo.getFloat(i*44+8),game.getFloat(28+130*i),0);
            for(int j=0;j<M;j++)for(int k=0;k<6;k+=2)
                assertEquals(cells.getShort((i*M+j)*8+k),game.getShort(48+130*i+6*j+k));
        }
        assertEquals(N*44,geo.capacity());
        assertEquals(N*12,z.capacity());
        assertEquals(N*M*8,cells.capacity());
        assertEquals(20+N*130,game.capacity());
    }

    @Test public void sedimentAndRiverDischargeAcrossPeakAndRecession(){
        assertArrayEquals(new int[]{0,1,5,17,20,23},DAYS);
        double[] wet=new double[DAYS.length];
        for(int t=0;t<DAYS.length;t++){
            var frame=r.frames[t];
            assertEquals(0,frame.residualM3(),1e-5);
            assertTrue(frame.maxFroude()<1);
            for(int i=0;i<N;i++){
                double flux=0;
                for(int j=0;j<M;j++){
                    int p=i*M+j;
                    double h=frame.depth()[p];
                    if(!r.island[p])assertEquals(h,frame.surface()[i]-frame.bed()[p],1e-9);
                    if(h>0){
                        flux+=h*frame.along()[p]*r.width[i]/M;
                        wet[t]+=r.width[i]/M/N;
                    }else{
                        assertEquals(0,frame.along()[p],0);
                        assertEquals(0,frame.cross()[p],0);
                    }
                }
                if(r.s[i]>=MOUTH+65)assertEquals(discharge(DAYS[t]),flux,1e-8);
            }
        }
        assertTrue(r.frames[3].depositedM3()>1000&&r.frames[3].erodedM3()>1000);
        assertTrue(wet[3]>wet[4]&&wet[4]>wet[5]);
        assertTrue(wet[5]>31&&wet[5]<48);
        assertTrue(r.frames[3].surface()[0]-r.frames[5].surface()[0]>.5);
    }

    @Test public void persistentWaterCarriesMoreFlowAndSwitchesBanks(){
        double deep=0,shallow=0,fast=0,slow=0;
        int summer=0,spring=0;
        for(int p=0;p<N*M;p++){
            if(r.island[p]||r.h[p]<=0)continue;
            if(r.water.summer[p]>.8){
                deep+=r.h[p];fast+=r.u[p];summer++;
            }else if(r.water.summer[p]<.2&&r.water.spring[p]>.65){
                shallow+=r.h[p];slow+=r.u[p];spring++;
            }
        }
        assertTrue(summer>5000&&spring>500);
        assertTrue(deep/summer>shallow/spring+.5&&fast/summer>slow/spring+.20);
        int a=(141705-140255)/STEP*M,b=(143215-140255)/STEP*M;
        assertTrue(r.h[a+14]>2&&r.u[a+14]>1&&r.h[a]<0);
        assertTrue(r.h[b+2]>2&&r.u[b+2]>1&&r.h[b+16]<0);
    }
}
