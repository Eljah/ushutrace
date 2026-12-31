package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.sim.Boat;

import static java.lang.Math.*;
import static org.junit.Assert.*;
import static ru.eljah.ushu.Crew.Swimwear.*;

public class SwimArtTest {
    @Test public void suitFollowsThePaddlerAcrossSeatsAndLeavesTheDryOutfitAlone(){
        Crew.Swimwear[] expected={BIKINI,BOARD_SHORTS,BIKINI,BOARD_SHORTS,BOARD_SHORTS,
                BIKINI,BOARD_SHORTS,BIKINI,BIKINI};
        assertEquals(Crew.TEAM.length,expected.length);
        Crew c=new Crew(0);
        for(int seat=0;seat<6;seat++){
            CrewArt.Clothing clothes=new CrewArt.Clothing(seat);
            Outfit dry=c.outfit(seat);
            Outfit.Item jacket=dry.jacket,pants=dry.pants;
            for(int id=0;id<expected.length;id++){
                c.choose(seat,id);
                assertSame(Crew.TEAM[id].name,expected[id],c.at(seat).swimwear);
                for(boolean wet:new boolean[]{false,true}){
                    Outfit kit=clothes.worn(dry,CrewArt.Layer.SWIM,wet);
                    assertTrue(kit.jacket.vest!=0);
                    assertSame(Outfit.BOOTS[Outfit.SNEAKERS],kit.boots);
                }
                assertSame(dry,clothes.worn(dry,CrewArt.Layer.DAY,false));
                assertSame(jacket,dry.jacket);
                assertSame(pants,dry.pants);
            }
        }
        assertTrue(SwimArt.SHORTS_HEM>.75&&SwimArt.SHORTS_HEM<1);
    }

    @Test public void theVestStaysClosedAndTurnsWithTheShouldersOnBothSides(){
        SwimArt.Mesh mesh=new SwimArt.Mesh();
        for(short i:mesh.indices)assertTrue(i>=0&&i*5<mesh.vertices.length);
        RowPose pose=new RowPose();
        for(int seat=0;seat<2;seat++)for(int id=0;id<Crew.TEAM.length;id++){
            for(int k=0;k<12;k++){
                double side=seat==0?-1:1;
                pose.solve(seat,id,k,Boat.seatX(seat)+side*.62,
                        Boat.seatY(seat)+.79*cos(k*PI/6),.18*sin(k*PI/6));
                mesh.pose(pose,Crew.TEAM[id],.25*side);
                float[] v=mesh.vertices;
                int stride=SwimArt.Mesh.ROW*5;
                for(float coord:v)assertTrue(Float.isFinite(coord));
                for(int row=0;row<v.length;row+=stride){
                    int last=row+stride-5;
                    for(int d=0;d<3;d++)assertEquals(v[row+d],v[last+d],.00001);
                    assertEquals(-1,v[row+3],0);
                    assertEquals(1,v[last+3],0);
                    if(row>0)assertTrue(v[row+4]>v[row-stride+4]);
                }
                int front=v.length-stride+5*(SwimArt.Mesh.ROW/2);
                // The top ring should point in the same direction as the chest.
                double x=v[front]-v[v.length-stride],y=v[front+1]-v[v.length-stride+1];
                assertTrue(x*sin(pose.twist)+y*cos(pose.twist)>0);
            }
        }
    }
}
