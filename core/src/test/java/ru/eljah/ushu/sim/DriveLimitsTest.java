package ru.eljah.ushu.sim;

import org.junit.Test;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class DriveLimitsTest {
    private static double measure(Paddle p) {
        double distance=0;
        for(int i=0;i<2500&&p.busy;i++){
            p.move(.001);
            double speed=hypot(p.dx,p.dy);
            assertTrue(speed<=6.5+1e-9);
            distance+=speed*.001;
        }
        assertFalse(p.busy);
        return distance;
    }

    @Test public void fullDriveAttainsTheSeatLimitWithoutExceedingTopSpeed(){
        for(int seat=0;seat<6;seat++){
            Paddle p=new Paddle(seat);
            double end=signum(Boat.seatY(seat)),limit=end==0?1.88:2.70;
            double[] out={.66,.66},along={.4*end+limit/2,.4*end-limit/2};
            assertEquals(limit,p.fit(out,along,2),1e-9);
            assertTrue(p.start(out,along,2,.01,1.35));
            // Start timing at the catch, after the (seat-specific) aerial transfer.
            for(int i=0;i<400&&p.dy==0;i++)p.move(.001);
            assertTrue(p.dy<0);
            p.move(.5*limit/6.5);
            assertEquals(6.5,hypot(p.dx,p.dy),1e-9);
            assertEquals(.18,-p.z,1e-9);
            p.rest();
            assertTrue(p.start(out,along,2,.01,1.35));
            assertEquals(limit,measure(p),.007);
        }
    }

    @Test public void loopsAreTrimmedAlongTheArcEvenIfTheFingerComesBack(){
        double[] out=new double[95],along=new double[95];
        for(int i=0;i<95;i++){
            along[i]=(i%2==0?.83:-.83);
            out[i]=(i%2==0?.46:.79);
        }
        for(int seat=0;seat<6;seat++){
            Paddle p=new Paddle(seat);
            double limit=seat==2||seat==3?1.88:2.70;
            assertEquals(limit,p.fit(out,along,95),1e-9);
            assertTrue(p.start(out,along,95,.01,1.35));
            double distance=measure(p);
            // A turn between two of the 32 samples can shorten the path by one sample.
            assertTrue(distance>limit-limit/32-.007&&distance<=limit+.007);
        }
    }
}
