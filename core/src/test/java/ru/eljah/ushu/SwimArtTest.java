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

    @Test public void profilesDifferInProportionAndChestShapeEvenAtFullRecline(){
        SwimArt.Mesh body=new SwimArt.Mesh();
        RowPose pose=new RowPose();
        int n=SwimArt.Mesh.ROW;
        for(Crew.Friend person:Crew.TEAM)for(int turn=0;turn<8;turn++)for(double pitch:new double[]{-1.2,0,.73}){
            double yaw=pose.twist=turn*PI/4;
            double x=.49*sin(pitch)*sin(yaw),y=.49*sin(pitch)*cos(yaw),z=.49*cos(pitch);
            pose.neck.set(x,y,z);
            pose.head.set(1.4*x,1.4*y,1.4*z);
            pose.side=1;
            pose.out.root.set(x+.203*cos(yaw),y-.203*sin(yaw),z);
            pose.in.root.set(x-.203*cos(yaw),y+.203*sin(yaw),z);
            body.pose(pose,person,yaw,false);

            double hips=diameter(body,2),waist=diameter(body,5),chest=diameter(body,10);
            // Compare the front and back at the same distance from the
            // midline. The contour should turn upwards with the rib cage.
            int row=10*n,front=(row+n/2+2)*5,back=(row+2)*5;
            int left=(row+(n-1)/4)*5,right=(row+3*(n-1)/4)*5;
            float[] v=body.vertices;
            double[] offset=new double[3];
            for(int d=0;d<3;d++)offset[d]=v[front+d]+v[back+d]-v[left+d]-v[right+d];
            double forward=offset[0]*sin(yaw)+offset[1]*cos(yaw);
            assertTrue(forward>0);
            assertEquals(0,offset[0]*cos(yaw)-offset[1]*sin(yaw),1e-6);
            if(pitch<0){
                assertTrue(offset[2]>forward);
                // A reclined pelvis still has depth, with the waistband
                // on the front higher than the back of the same ring.
                assertTrue(v[(2*n+n/2)*5+2]-v[2*n*5+2]>.10);
            }
            if(pitch>0)assertTrue(offset[2]<0);
            double projection=hypot(forward,offset[2]);
            if(person.gear.kind==BIKINI){
                assertTrue(waist<.80*hips&&chest<hips);
                assertTrue(projection>.045&&projection<.063);
            }else{
                assertTrue(waist>.80*hips&&chest>hips);
                assertTrue(projection>.012&&projection<.024);
            }
        }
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
