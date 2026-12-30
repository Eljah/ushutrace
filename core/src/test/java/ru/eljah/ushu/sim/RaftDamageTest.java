package ru.eljah.ushu.sim;

import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class RaftDamageTest {
    private static final double H=1./120;
    private static final double[] CREW={60,82,58,68,79,65};
    private static final class Pool implements Flow {
        double depth=2,right=100;
        public double left(double s){return -100;}
        public double right(double s){return right;}
        public double center(double s){return 0;}
        public double width(double s){return 100+right;}
        public double distance(double s){return s;}
        public double depth(double x,double y){return depth;}
        public double vx(double x,double y){return 0;}
        public double vy(double x,double y){return 0;}
    }
    private static Boat loaded(double x,double s,double v){
        Boat b=new Boat(new Pool(),true);
        for(int i=0;i<6;i++)b.setCrew(i,CREW[i],1,1);
        b.reset(s,x);
        b.vy=v;
        b.damage.enable();
        b.beginStep(0,null);
        return b;
    }
    private static double joules(Boat b){
        return RaftDamage.LIMIT*(b.damage.level(0)+b.damage.level(1));
    }
    @Test public void impactUsesRelativePointSpeedsAndSharesLostEnergy(){
        for(boolean swap:new boolean[]{false,true})for(double drift:new double[]{0,2.7}){
            for(double speed:new double[]{1.5,3}){
                Boat a=loaded(0,0,speed+drift),b=loaded(1.78,4.7995,drift);
                assertTrue(HullContact.solve(swap?b:a,swap?a:b,false,false,H));
                assertEquals(speed,a.damage.impactSpeed(),1e-10);
                assertEquals(speed,b.damage.impactSpeed(),1e-10);
                assertEquals(speed==3?511.283:127.821,joules(a),.001);
                assertEquals(joules(a),joules(b),1e-8);
                assertEquals(0,a.damage.level(0),0);
                assertEquals(0,b.damage.level(1),0);
            }
        }
    }

    // Energy before changing geometry. Reconstruct ω from velocities at three points.
    private static double energy(Boat b){
        double[] w={b.pointSpeed(0,0,0,0,1)-b.pointSpeed(0,0,1,0,1),
                b.pointSpeed(0,0,1,1,0)-b.pointSpeed(0,0,0,1,0),-b.yawRate()};
        double e=b.mass()*(b.vx*b.vx+b.vy*b.vy+b.vz*b.vz);
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)e+=w[i]*b.inertia(i,j)*w[j];
        return e*.5;
    }
    @Test public void multiBodyLossIsNotCountedTwice(){
        Boat a=loaded(0,0,3.6),b=loaded(0,4.7995,0),c=loaded(0,9.599,0);
        a.vx=.8;
        double before=energy(a)+energy(b)+energy(c);
        HullContact[] pairs={new HullContact(),new HullContact()};
        assertTrue(pairs[0].prepare(a,b,false,false));
        assertTrue(pairs[1].prepare(b,c,false,false));
        HullContact.solveAll(pairs,2,H);
        assertEquals(before-energy(a)-energy(b)-energy(c),joules(a)+joules(b)+joules(c),1e-7);
        assertEquals(joules(a)+joules(c),joules(b),1e-8);
    }
    @Test public void blockExcludesOverlapCorrectionAndIntegratesDistinctImpacts(){
        Boat b=loaded(0,0,3);
        b.block(.89,2.4,.14,0,-1,.0005,H);
        assertEquals(2049.168,joules(b),.001);
        assertEquals(3,b.damage.impactSpeed(),0);
        b.damage.beginTick();
        b.reset(0,0);
        b.vy=1.5;
        b.beginStep(0,null);
        b.block(.89,2.4,.14,0,-1,.02,H);
        assertEquals(0,b.damage.impactSpeed(),0);
        assertEquals(2049.168*1.25,joules(b),.002);
        assertEquals(0,b.damage.level(0),0);
        for(int i=0;i<61;i++)b.damage.beginTick();
        b.reset(0,0);
        b.vy=1.5;
        b.beginStep(0,null);
        b.block(.89,2.4,.14,0,-1,.02,H);
        assertEquals(1.5,b.damage.impactSpeed(),0);
        b.damage.repair();
        b.reset(0,0);
        b.beginStep(0,null);
        b.block(.89,2.4,.14,0,-1,.02,H);
        assertEquals(0,joules(b),0);
        Boat control=new Boat(new Pool());
        control.vy=3;
        control.beginStep(0,null);
        control.block(.89,2.4,.14,0,-1,.02,H);
        assertEquals(0,joules(control),0);
    }
    @Test public void symmetricSplayDoesNotSteerButEitherSideChangesSwayAndMoment(){
        for(int side=0;side<2;side++){
            Boat b=new Boat(new Pool());
            b.damage.enable();
            b.damage.add(RaftDamage.LIMIT*.75,side);
            b.damage.apply();
            b.vy=2;
            b.beginStep(H,null);
            assertTrue((2*side-1)*b.vx>0);
            assertTrue((2*side-1)*b.yawRate()>0);
            b.damage.add(RaftDamage.LIMIT*.75,1-side);
            b.damage.apply();
            b.reset();
            b.vy=2;
            b.beginStep(H,null);
            assertEquals(0,b.vx,1e-10);
            assertEquals(0,b.yawRate(),1e-10);
        }
    }
    @Test public void movementOfOnlyTheShellChangesInertiaAndLaunchClearance(){
        Pool water=new Pool();
        Boat b=new Boat(water,true);
        for(int i=0;i<6;i++)b.setCrew(i,CREW[i],1,1);
        b.damage.enable();
        double inertia=b.inertia(2,2);
        water.right=1.26;
        assertTrue(b.tryPlace(0,0));
        b.damage.add(RaftDamage.LIMIT*2,1);
        b.damage.apply();
        b.reset();
        assertEquals(1,b.damage.level(1),0);
        assertEquals(140,b.damage.repairSeconds());
        assertEquals(.95,b.damage.offset(1,0),1e-12);
        assertFalse(b.tryPlace(0,0));
        Inertia normal=new Inertia(),deformed=new Inertia();
        normal.rebuild(CREW,true);deformed.rebuild(CREW,true,b.damage);
        assertEquals(32*.06/622,deformed.cx-normal.cx,1e-12);
        assertEquals(inertia+32*(.95*.95-.89*.89)+622*(normal.cx*normal.cx-deformed.cx*deformed.cx),
                b.inertia(2,2),1e-9);
        b.damage.add(RaftDamage.LIMIT,0);
        b.damage.apply();
        assertEquals(2.8116,b.damage.beam(),.0001);
        assertEquals(230,b.damage.repairSeconds());
        Boat other=new Boat(water);
        other.damage.copyFrom(b.damage);
        assertFalse(other.tryPlace(0,0));
        b.damage.repair();
        assertEquals(0,b.damage.repairSeconds());
        assertEquals(Boat.BEAM,b.damage.beam(),1e-12);
        assertEquals(inertia,b.inertia(2,2),1e-12);
        assertTrue(b.tryPlace(0,0));
        assertEquals(230,other.damage.repairSeconds());
    }

    @Test public void overtoppedWoodCostsOncePerTubeAndSubstep(){
        RaftDamage d=loaded(0,0,0).damage;
        Object tree=new Object(),next=new Object();
        d.timber(tree,0,.5,10);
        d.timber(tree,1,.7,20);
        d.timber(next,1,.3,5);
        d.hardContact(tree,1);
        d.add(40,1);
        d.finishSupports();
        d.finishSupports();
        assertEquals(10,RaftDamage.LIMIT*d.level(0),1e-10);
        assertEquals(45,RaftDamage.LIMIT*d.level(1),1e-10);
    }
    @Test public void bankAndBedDissipateSlidingWorkButElasticSupportIsFree(){
        for(boolean bed:new boolean[]{true,false}){
            Pool water=new Pool();
            Boat b=new Boat(water);
            b.damage.enable();
            if(bed)water.depth=.1;
            else water.right=1.12;
            b.beginStep(H,null);
            assertEquals(0,joules(b),0);
            b.vy=2;
            b.beginStep(H,null);
            assertTrue(joules(b)>0);
            if(bed)assertEquals(b.damage.level(0),b.damage.level(1),1e-10);
            else assertEquals(0,b.damage.level(0),0);
        }
    }
}
