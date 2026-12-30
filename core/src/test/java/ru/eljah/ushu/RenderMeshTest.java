package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class RenderMeshTest {
    @Test public void detailCoversTheForegroundAndTwoExtraHullsAheadEvenInPanorama(){
        for(boolean previous:new boolean[]{false,true}){
            assertFalse(Raft.distant(0,previous,40,12));
            for(double ahead:new double[]{-40,-8,0,4,11,14.6})
                assertFalse(Raft.distant(7,previous,ahead,14));
        }
        assertFalse(Raft.distant(1,false,16.6,30));
        assertTrue(Raft.distant(1,false,16.61,30));
        assertTrue(Raft.distant(1,true,14.61,30));
        assertFalse(Raft.distant(1,true,30,60));
    }

    @Test public void cameraOrBoatOscillationDoesNotToggleTheModelEveryFrame(){
        for(boolean distant:new boolean[]{false,true}){
            assertEquals(distant,Raft.distant(3,distant,15.6,29));
            assertEquals(distant,Raft.distant(3,distant,20,48));
        }
        assertTrue(Raft.distant(3,false,20,43));
        assertFalse(Raft.distant(3,false,20,44));
        assertFalse(Raft.distant(3,true,20,52));
    }

    @Test public void distantSleevesKeepContrastingTrimAndDepthInOneMesh(){
        DepthInk.Sleeve mesh=new DepthInk.Sleeve();
        int cloth=0x873b70,trim=0x352439;
        mesh.fill(3,4,-1,11,4,1,2,cloth,trim);
        float[] v=mesh.vertices;
        assertEquals(12*3,DepthInk.Sleeve.FACES.length);
        for(int i=0;i<DepthInk.Sleeve.FACES.length;i++){
            int j=DepthInk.Sleeve.FACES[i]*5;
            assertEquals(Paint.pack(i<18?trim:cloth,1),v[j+2],0);
        }
        // The fabric is narrower than the outline and in front at both joints.
        assertTrue(v[1]<v[41]&&v[41]<4);
        assertTrue(v[43]<v[3]&&v[48]<v[8]);
        assertTrue(v[43]<v[48]);
        mesh.fill(3,4,-1,3,4,1,2,cloth,trim);
        for(int i=0;i<v.length;i+=5){
            assertTrue(Float.isFinite(v[i])&&Float.isFinite(v[i+1]));
        }
        assertTrue(v[2*5]>3&&v[6*5]<3);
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
