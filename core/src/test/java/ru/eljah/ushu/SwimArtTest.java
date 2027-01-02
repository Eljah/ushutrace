package ru.eljah.ushu;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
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
                assertSame(Crew.TEAM[id].name,expected[id],c.at(seat).gear.kind);
                for(boolean wet:new boolean[]{false,true}){
                    Outfit kit=clothes.worn(dry,c.at(seat).gear,CrewArt.Layer.SWIM,wet);
                    assertEquals(0,kit.jacket.vest);
                    assertEquals(-1,kit.jacket.torso);
                    assertSame(Outfit.BAREFOOT,kit.boots);
                    assertTrue(clothes.worn(dry,c.at(seat).gear,CrewArt.Layer.DAY,wet).jacket.vest!=0);
                }
                assertSame(dry,clothes.worn(dry,c.at(seat).gear,CrewArt.Layer.DAY,false));
                assertSame(jacket,dry.jacket);
                assertSame(pants,dry.pants);
            }
        }
    }

    @Test public void aSeatChangeAlsoReplacesDryAndWetColoursWithoutChangingTheLayer(){
        Crew crew=new Crew(0);
        Outfit base=crew.outfit(0);
        CrewArt.Clothing clothes=new CrewArt.Clothing(0);
        for(boolean wet:new boolean[]{false,true}){
            Set<Integer> suits=new HashSet<>(),shells=new HashSet<>();
            Set<Integer> bikinis=new HashSet<>(),shorts=new HashSet<>();
            for(Crew.Friend person:Crew.TEAM){
                RiverKit gear=person.gear;
                Outfit outfit=clothes.worn(base,gear,CrewArt.Layer.SWIM,wet);
                assertTrue(suits.add(outfit.pants.colour));
                assertSame(Outfit.BAREFOOT,outfit.boots);
                if(gear.kind==BOARD_SHORTS){
                    assertTrue(gear.hem>.75&&gear.hem<1);
                    shorts.add(gear.swim.style);
                }else{
                    assertTrue(gear.hem>.15&&gear.hem<.32);
                    bikinis.add(gear.swim.style);
                }
            }
            assertTrue(bikinis.size()>=3&&shorts.size()>=3);
            for(Crew.Friend person:Crew.TEAM){
                Outfit outfit=clothes.worn(base,person.gear,CrewArt.Layer.RAIN,wet);
                assertTrue(shells.add(outfit.jacket.colour));
                assertEquals(Outfit.RAIN,outfit.jacket.style);
                assertTrue(outfit.jacket.fit>1.2);
                assertSame(base.boots,outfit.boots);
            }
        }
        for(Outfit.Item item:Outfit.BOOTS)assertNotSame(Outfit.BAREFOOT,item);
    }

    @Test public void shellLeavesRoomForTheVestAndFlaresBelowTheHips(){
        SwimArt.Mesh shell=new SwimArt.Mesh(),body=new SwimArt.Mesh();
        RowPose pose=new RowPose();
        for(int id=0;id<Crew.TEAM.length;id++){
            pose.solve(0,id,1,Boat.seatX(0)-.62,Boat.seatY(0)+.6,.08);
            shell.pose(pose,Crew.TEAM[id],0,true);
            body.pose(pose,Crew.TEAM[id],0,false);
            assertTrue(shell.vertices[2]<pose.hip.z);
            assertTrue(diameter(shell,1)>diameter(shell,7));
            for(int row=6;row<=12;row++)
                assertTrue(diameter(shell,row)>diameter(body,row)+.035);
        }
    }
    private static double diameter(SwimArt.Mesh mesh,int row){
        int n=SwimArt.Mesh.ROW;
        int right=5*(row*n+3*(n-1)/4),left=5*(row*n+(n-1)/4);
        float[] v=mesh.vertices;
        return hypot(v[right]-v[left],v[right+1]-v[left+1]);
    }

    @Test public void bareTorsoTapersSmoothlyAndMeetsBothMovingArms(){
        SwimArt.Mesh body=new SwimArt.Mesh();
        RowPose pose=new RowPose();
        for(int seat=0;seat<2;seat++)for(int id=0;id<Crew.TEAM.length;id++){
            double side=seat==0?-1:1;
            for(int phase=0;phase<12;phase++){
                double angle=phase*PI/6;
                pose.solve(seat,id,phase,Boat.seatX(seat)+side*.62,
                        Boat.seatY(seat)+.79*cos(angle),.18*sin(angle));
                body.pose(pose,Crew.TEAM[id],0,false);
                // No step at the old lower edge of the flotation panels.
                assertTrue(abs(diameter(body,6)-diameter(body,5))<.025);
                for(RowPose.Point root:new RowPose.Point[]{pose.in.root,pose.out.root}){
                    double gap=Double.POSITIVE_INFINITY;
                    float[] v=body.vertices;
                    for(int j=0;j<v.length;j+=5)
                        gap=min(gap,hypot(hypot(v[j]-root.x,v[j+1]-root.y),v[j+2]-root.z));
                    assertTrue("Gap at shoulder "+gap,gap<.025);
                }
            }
        }
    }

    @Test public void torsoAndShellStayClosedAndTurnWithTheShouldersOnBothSides(){
        SwimArt.Mesh mesh=new SwimArt.Mesh();
        for(short i:mesh.indices)assertTrue(i>=0&&i*5<mesh.vertices.length);
        RowPose pose=new RowPose();
        for(int seat=0;seat<2;seat++)for(int id=0;id<Crew.TEAM.length;id++){
            for(boolean rain:new boolean[]{false,true})for(int k=0;k<12;k++){
                double side=seat==0?-1:1;
                pose.solve(seat,id,k,Boat.seatX(seat)+side*.62,
                        Boat.seatY(seat)+.79*cos(k*PI/6),.18*sin(k*PI/6));
                mesh.pose(pose,Crew.TEAM[id],.25*side,rain);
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
