package ru.eljah.ushu.hydro;

import org.junit.Test;
import java.util.*;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class MobileTest {
    private static final int N=51,M=17;
    private final double[] s=new double[N],width=new double[N],k=new double[N],level=new double[N],
        left=new double[N],right=new double[N],flow=new double[N];

    public MobileTest(){
        for(int i=0;i<N;i++){
            s[i]=5*i;
            width[i]=12+cos(.08*i);
            k[i]=sin(.09*i)*.028;
            level[i]=120-.0009*s[i];
            left[i]=2+sin(i);right[i]=4+cos(.3*i);flow[i]=9;
        }
    }

    @Test public void noFlowNoScourAndOnlyLossOfSupportCanCauseDryFailure(){
        SandBank b=new SandBank(5,15,.02,-1,5,0,.55,2);
        assertEquals(0,b.step(120,0,0,8),0);
        assertEquals(0,b.step(120,0,.6,.001),0);
        assertEquals(0,b.toe,0);
        assertEquals(0,b.crest,0);
        double after=b.step(120,-.10,0,0);
        assertTrue(after>-.10&&after<0);
        assertEquals(0,b.toe,0);
        assertTrue(b.crest>0&&b.fallVolume>0);
        assertEquals(-.5,b.inventory(after),2e-15);
        assertEquals(0,after+b.crest*SandBank.REPOSE,1e-13);
    }

    @Test public void aCurvedBankAccountsForItsChangingFootprintOnBothSides(){
        for(int side:new int[]{-1,1}){
            SandBank b=new SandBank(5,15,.05,side,5,4,4.55,2);
            double z=4;
            for(int iter=0;iter<600;iter++){
                z=b.step(112.5,z,.55,.9);
                assertEquals(0,b.inventory(z),1e-12);
            }
            assertTrue(b.toeVolume>0&&b.fallVolume>0&&b.crest<b.toe);
            assertFalse(b.capped);
            assertEquals((b.toe-b.crest)*SandBank.REPOSE,z-4,1e-12);
            assertEquals(5+5*b.toe*(1-.05*side*(7.5+b.toe/2)),b.area(),1e-12);
        }
    }

    @Test public void capLimitsMovementAndDoesNotCreateSand(){
        SandBank b=new SandBank(5,10,.14,1,4,0,1,0);
        double z=b.step(1e8,0,.8,4);
        assertTrue(b.capped);
        assertEquals(1.5,b.toe,0);
        assertTrue(b.area()>4);
        assertEquals(0,b.inventory(z),1e-13);
        assertEquals(z,b.step(1e8,z,.8,4),1e-13);
    }

    private List<Morph.MobileFrame> evolve(Structures works,int epochs){
        List<Morph.MobileFrame> data=new ArrayList<>();
        Morph.runMobile(s,width,k,level,left,right,flow,flow,M,epochs,works,16,data::add);
        return data;
    }

    @Test public void mobileBanksConserveFlowAndSandAndLockStructures(){
        var works=new Structures(N,M);
        works.open[M*15+3]=.7;
        works.loss[15]=.14;
        works.sillDepth[M*20+5]=.3;
        List<Morph.Frame> ref=new ArrayList<>();
        Morph.runSteps(s,width,k,level,left,right,flow,M,0,null,works,16,ref::add);
        double[] original=width.clone();
        var states=evolve(works,6);
        assertArrayEquals(original,width,0);
        assertEquals(7,states.size());
        assertArrayEquals(ref.get(0).bed(),states.get(0).field().bed(),0);
        assertArrayEquals(ref.get(0).depth(),states.get(0).field().depth(),0);
        assertArrayEquals(ref.get(0).along(),states.get(0).field().along(),0);
        assertArrayEquals(ref.get(0).cross(),states.get(0).field().cross(),0);
        for(var f:states){
            assertEquals(8,f.constrainedSides());
            assertEquals(f.field().bed()[M*20+5],ref.get(0).bed()[M*20+5],0);
            assertEquals(0,f.field().residualM3(),1e-9);
            assertEquals(f.field().inM3()-f.field().outM3(),f.field().depositedM3()-f.field().erodedM3(),1e-9);
            assertTrue(f.peakFroude()>=f.field().maxFroude());
            for(int i=0;i<N;i++){
                double q=0;
                for(int j=0;j<M;j++){
                    double w=width[i]/M;
                    if(j==0)w+=f.toe()[2*i];
                    if(j==M-1)w+=f.toe()[2*i+1];
                    q+=w*f.field().depth()[i*M+j]*f.field().along()[i*M+j];
                }
                assertEquals(flow[i],q,1e-11);
            }
            for(int i:new int[]{0,15,20,N-1})for(int j=i*2;j<=i*2+1;j++){
                assertEquals(0,f.toe()[j],0);
                assertEquals(0,f.crest()[j],0);
            }
        }
        assertEquals(0,Arrays.stream(states.get(0).toe()).sum(),0);
        assertTrue(Arrays.stream(states.get(6).toeSand()).sum()>0);
        assertTrue(Arrays.stream(states.get(6).fallSand()).sum()>0);
    }

    @Test public void mirroredChannelReversesBothFacesAndFlow(){
        var r=evolve(null,3).get(3);
        for(int i=0;i<N;i++){
            k[i]=-k[i];
            double tmp=left[i];left[i]=right[i];right[i]=tmp;
        }
        var t=evolve(null,3).get(3);
        for(int i=0;i<2*N;i++){
            assertEquals(r.toe()[i],t.toe()[i^1],1e-9);
            assertEquals(r.crest()[i],t.crest()[i^1],1e-9);
        }
        for(int i=0;i<N;i++)for(int j=0;j<M;j++){
            int p=i*M+j,other=i*M+M-1-j;
            assertEquals(r.field().depth()[p],t.field().depth()[other],1e-9);
            assertEquals(r.field().cross()[p],-t.field().cross()[other],1e-9);
        }
    }

    @Test public void supercriticalInitialSectionIsNotExported(){
        var works=new Structures(N,M);
        Arrays.fill(works.sillDepth,(N-1)*M,N*M,.03);
        IllegalStateException failure=assertThrows(IllegalStateException.class,()->Morph.runMobile(
            s,width,k,level,left,right,flow,flow,M,1,works,16,r->fail("exported invalid state")));
        assertTrue(failure.getMessage().contains("epoch 0"));
    }
}
