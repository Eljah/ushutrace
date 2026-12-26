package ru.eljah.ushu;

import org.junit.Test;
import static org.junit.Assert.*;

public class DepthInkTest {
    private static double unpack(double depth){
        int bits=Float.floatToRawIntBits(DepthInk.packed(depth));
        return ((bits&255)*256+(bits>>8&255))/32767.5-1;
    }
    @Test public void spriteAndInkUseTheSameDepthScale(){
        double prev=-1;
        for(int j=-7800;j<=7800;j++){
            double d=j*.001;
            assertEquals(DepthInk.clip(d),unpack(d),1./65535);
            assertTrue(unpack(d)>prev);
            prev=unpack(d);
        }
        assertTrue(unpack(-15)>-1&&unpack(15)<1);
    }
    private double depth(RowPose.Point a,double yaw){
        return DepthInk.distance(a.y*Math.cos(yaw)-a.x*Math.sin(yaw),a.z);
    }
    @Test public void theNearShoulderChangesWithTheCameraOnBothSidesOfTheBoat(){
        RowPose pose=new RowPose();
        for(int seat=0;seat<6;seat++)for(int k=-8;k<=8;k++){
            int side=(seat&1)==0?-1:1;
            pose.solve(seat,0,k*.1,side*1.55,(1-seat/2)*1.35+.1*k,-.13);
            RowPose.Point right=side==1?pose.out.root:pose.in.root;
            RowPose.Point left=side==1?pose.in.root:pose.out.root;
            assertTrue(depth(right,.5*Math.PI)<depth(left,.5*Math.PI));
            assertTrue(depth(right,1.5*Math.PI)>depth(left,1.5*Math.PI));
        }
    }
    @Test public void packSideRecedesBehindNearShinOnBothBoards(){
        double s=Math.sqrt(.5);
        for(int side:new int[]{1,-1}){
            assertEquals(.12,HullArt.packLift(0,0,side*s,-s),1e-12);
            assertTrue(HullArt.packLift(side*.68,.40,side*s,-s)<-.35);
            assertTrue(HullArt.packLift(side*.4,.69,side*s,-s)<-.35);
            assertEquals(.12,HullArt.packLift(side*.68,.40,-side*s,s),1e-12);
        }
    }
    @Test public void changingHeightCanChangeWhichSleeveIsInFront(){
        assertTrue(DepthInk.distance(.1,1.2)<DepthInk.distance(.0,1));
        assertTrue(DepthInk.distance(.1,1.0)>DepthInk.distance(.0,1));
    }
}
