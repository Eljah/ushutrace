package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class RenderMeshTest {
    @Test public void playerAndNearbyRivalsKeepTheirDetailEvenInPanorama(){
        assertFalse(Raft.distant(0,false,40*40,12));
        assertFalse(Raft.distant(0,true,40*40,12));
        assertFalse(Raft.distant(1,false,4*4,14));
        assertFalse(Raft.distant(7,true,5*5,14));
        assertTrue(Raft.distant(1,false,11*11,30));
        assertFalse(Raft.distant(1,true,11*11,60));
    }

    @Test public void cameraOrBoatOscillationDoesNotToggleTheModelEveryFrame(){
        for(boolean distant:new boolean[]{false,true}){
            assertEquals(distant,Raft.distant(3,distant,6*6,29));
            assertEquals(distant,Raft.distant(3,distant,12*12,48));
        }
        assertTrue(Raft.distant(3,false,7.5*7.5,43));
        assertFalse(Raft.distant(3,true,7.5*7.5,52));
    }

    @Test public void indexedWaterMatchesBothTrianglesAndTheFootprintAtFolds(){
        int cells=WaterFootprint.BANDS+1, width=cells+1;
        short[] indices=RiverView.faces(cells);
        assertEquals(cells*6,indices.length);
        WaterFootprint footprint=new WaterFootprint(1);
        float[][] rows=new float[2][width*5];
        // Cross the rows at the inner bank. This reverses winding in a single strip.
        for(int i=0;i<width;i++){
            rows[0][5*i]=rows[1][5*i]=i;
            rows[0][5*i+1]=i-6.25f;
            rows[1][5*i+1]=6.25f-i;
        }
        footprint.project(rows,1);
        for(int i=0;i<cells;i++){
            int[] quad={i,i+1,width+i+1,width+i+1,width+i,i};
            for(int t=0;t<6;t+=3){
                double x=0,y=0;
                for(int j=t;j<t+3;j++){
                    int id=indices[6*i+j];
                    assertEquals(quad[j],id);
                    x+=rows[id/width][5*(id%width)];
                    y+=rows[id/width][5*(id%width)+1];
                }
                assertTrue(footprint.covers(x/3,y/3));
                assertFalse(footprint.behind(x/3,y/3,0,0));
            }
            assertFalse(footprint.covers(i+.5,Math.abs(i-6.25)+2));
        }
        footprint.project(rows,0);
        assertFalse(footprint.covers(0,0));
    }

    @Test public void shadowFanUsesOneVertexPerRimPoint(){
        OvalMesh mesh=new OvalMesh();
        assertEquals(20*5,mesh.fill(25,15,7,5,1,.3f));
        assertEquals(10*5,mesh.fill(25,15,6.9,5,1,.3f));
    }
}
