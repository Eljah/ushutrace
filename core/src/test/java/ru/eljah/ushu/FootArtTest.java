package ru.eljah.ushu;

import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class FootArtTest {
    @Test public void bareSolesKeepTheHeelAndToeContactWhenTurningToPush(){
        LegPose leg=new LegPose();
        for(int detail=0;detail<=2;detail++){
            FootArt.Mesh mesh=new FootArt.Mesh(detail);
            for(int sign:new int[]{-1,1})for(double yaw:new double[]{0,-PI/2,PI/2,PI,.73}){
                leg.solve(0,sign,0);
                leg.toeYaw=yaw;
                mesh.pose(leg,sign);
                float[] v=mesh.vertices;
                boolean heel=false,tip=false,ankle=false;
                double medial=0;
                for(int i=0;i<v.length;i+=5){
                    double x=v[i]-leg.ankle.x,y=v[i+1]-leg.ankle.y;
                    double forward=x*sin(yaw)+y*cos(yaw);
                    double across=x*cos(yaw)-y*sin(yaw);
                    double up=v[i+3]-leg.ankle.z+LegPose.SOLE;
                    assertTrue(up>=-1e-6 && forward<=LegPose.TOE+1e-6);
                    if(abs(forward)<1e-6 && abs(across)<1e-6){
                        heel|=abs(up)<1e-6;
                        ankle|=up>=LegPose.SOLE;
                    }
                    if(abs(forward-LegPose.TOE)<1e-6){
                        tip|=abs(up)<1e-6;
                        medial-=sign*across;
                    }
                }
                assertTrue(heel && tip && ankle);
                assertTrue("Longest toe should face the other foot",medial>0);
            }
        }
    }

    @Test public void bothFeetHaveClosedSurfacesAtEveryDistance(){
        for(int detail=0;detail<=2;detail++){
            FootArt.Mesh mesh=new FootArt.Mesh(detail);
            int n=mesh.vertices.length/5;
            if(detail==0)assertTrue(n<=16);
            int[][] edges=new int[n][n];
            for(int i=0;i<mesh.indices.length;i+=3)for(int j=0;j<3;j++){
                int a=mesh.indices[i+j],b=mesh.indices[i+(j+1)%3];
                assertNotEquals(a,b);
                assertEquals(1,++edges[a][b]);
            }
            for(int i=0;i<n;i++)for(int j=0;j<i;j++)assertEquals(edges[i][j],edges[j][i]);
        }
    }
}
