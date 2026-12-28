package ru.eljah.ushu;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static ru.eljah.ushu.BankPlanting.*;

public class MayTreeTest {
    private static final float DAY=Paint.pack(0xd6cfbc,1);

    @Test public void allCodesKeepTheRootAndBirdFixedAndMakeValidMeshes(){
        MayTree m=new MayTree();
        boolean[] seen=new boolean[65536];
        for(int seed=0;seed<65536;seed++){
            short code=MayTree.code(seed);
            assertFalse(seen[code&65535]);
            seen[code&65535]=true;
            for(int kind=PINE;kind<=ALDER;kind++){
                m.build(kind,code,0,0,200,400,20,DAY);
                float[] a=m.vertices;
                double pivot=kind>=BIRCH?90:100;
                assertEquals(pivot,a[5],.0001);
                assertEquals(0,a[6],.0001);
                assertEquals(pivot+6,a[20],.0001);
                assertEquals(120,a[21],.0001);
                // Every row must go from left to right and each new row
                // must be above its predecessor, even at maximum camber.
                for(int j=0;j<18*5;j+=15){
                    assertTrue(a[j]<a[j+5]&&a[j+5]<a[j+10]);
                    if(j>0)assertTrue(a[j+1]>a[j-14]);
                }
                for(int j=0;j<m.vertexFloats();j+=5){
                    if(!(a[j]>-100&&a[j]<300&&a[j+1]>=0&&a[j+1]<=420
                        &&a[j+3]>=0&&a[j+3]<=1&&a[j+4]>=0&&a[j+4]<=.5f)){
                        fail("invalid position or UV "+kind+" / "+code+" at "+j/5);
                    }
                }
            }
        }
    }

    @Test public void eachFourBitFieldIndependentlyChangesTheDrawing(){
        MayTree m=new MayTree();
        for(int kind=PINE;kind<=ALDER;kind++)for(int layer=0;layer<4;layer++){
            Set<Integer> shapes=new HashSet<>();
            for(int nibble=0;nibble<16;nibble++){
                short recipe=(short)(nibble<<(4*layer));
                m.build(kind,recipe,0,0,230,445,-30,DAY);
                shapes.add(java.util.Arrays.hashCode(m.vertices));
            }
            assertEquals(16,shapes.size());
        }
    }

    @Test public void lowerDetailRetainsTheSameSkeletonAndOnlyUsesLiveIndices(){
        MayTree m=new MayTree();
        short code=MayTree.code(-478288);
        m.build(PINE,code,0,0,244,488,0,DAY);
        float[] full=m.vertices.clone();
        int[] heights={488,191,125,96,-96};
        int[] sizes={66,50,34,18,18};
        for(int i=0;i<heights.length;i++){
            double scale=heights[i]/488.;
            m.build(PINE,code,0,0,244*scale,488*scale,0,DAY);
            assertEquals(sizes[i]*5,m.vertexFloats());
            for(int j=0;j<m.vertexFloats();j+=5){
                assertEquals(full[j]*scale,m.vertices[j],.0001);
                assertEquals(full[j+1]*scale,m.vertices[j+1],.0001);
            }
            for(int j=m.firstIndex();j<m.indices.length;j++)assertTrue(m.indices[j]>=0&&m.indices[j]<sizes[i]);
        }
        m.build(PINE,code,0,0,244,488,0,DAY);
        assertArrayEquals(full,m.vertices,0);
    }

    @Test public void farTreeMeetsTheFlatSpriteWithTheSameFootAndUvs(){
        MayTree m=new MayTree();
        for(int kind=PINE;kind<=ALDER;kind++){
            m.build(kind,(short)0xffff,0,0,246,MayTree.DISTANT,9,DAY);
            for(int j=0;j<18;j++){
                int k=5*j;
                double y=m.vertices[k+1]/MayTree.DISTANT;
                assertEquals(kind*256+5+m.vertices[k]-9*y,1024*m.vertices[k+3],.001);
                assertEquals(505-498*y,1024*m.vertices[k+4],.001);
            }
        }
    }
}
