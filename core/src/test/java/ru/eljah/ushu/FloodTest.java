package ru.eljah.ushu;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;
import static java.lang.Math.*;

public class FloodTest {
    private static byte[] asset(String name)throws Exception{
        try(InputStream in=FloodTest.class.getResourceAsStream("/assets/"+name);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            assertNotNull(name,in);
            byte[] buffer=new byte[8192];
            for(int n;(n=in.read(buffer))>0;)bytes.write(buffer,0,n);
            return bytes.toByteArray();
        }
    }
    private static String data()throws Exception{return new String(asset("flood.json"),StandardCharsets.UTF_8);}
    private static Race race()throws Exception{return Race.flood(asset("yushut.bin"),TreeGapTest.inventory(),data());}

    @Test public void floodBendAtNineMetresShowsDriftwoodButHidesTheNextGap()throws Exception{
        Race race=race();
        for(int i=0;i<900&&race.station<9.05;i++)race.step(.02);
        assertEquals(9.1,race.station,.1);
        assertEquals(44,race.gaps[0].s,0);
        assertEquals(75,race.gaps[1].s,0);
        assertTrue(race.visible(0));
        assertFalse(TreeGap.unobstructed(race.river,race.boat.x,race.boat.y,
            race.station,race.centre(1),race.gaps[1].s));
        int seen=0;
        for(Flood.Piece p:race.flood.pieces){
            if(p.s<51||p.s>58)continue;
            double s=race.river.station(p.tree.tipX,p.tree.tipY,p.s);
            double x=race.river.offset(p.tree.tipX,p.tree.tipY,s);
            assertTrue(TreeGap.unobstructed(race.river,race.boat.x,race.boat.y,race.station,x,s));
            if(s-race.station>TreeGap.REACH)seen++;
        }
        assertTrue(seen>0);
    }

    @Test public void reproduceEveryDayFromAtlas()throws Exception{
        Race r=race();
        FloodBake model=new FloodBake();
        assertEquals(data(),model.run());
        assertTrue(model.accumulated>0);
        assertTrue(model.longest>25);
        Flood f=r.flood;
        Flood.Day peak=f.days[16],last=f.days[22];
        assertTrue(last.dry>peak.dry);
        assertEquals(0,last.rise);
        assertTrue(last.grounded>peak.grounded);
        for(int i=0;i<23;i++){
            Flood.Day d=f.days[i];
            assertEquals(d.wood.length/3-(i==0?0:f.days[i-1].wood.length/3),d.arrivals);
            assertTrue(d.longest>=0&&d.longest<=round(model.longest*10));
            if(i<17)assertEquals(peak.rise,d.rise);
            else assertEquals(peak.rise*(22-i)/6.,d.rise,1);
            if(i>0)assertTrue(d.dry>=f.days[i-1].dry);
            assertEquals(2*min(17,i+1)+(int)ceil(max(0,i-16)/2.),d.away+d.wood.length/3,0);
        }
        assertTrue(f.closures.length>0);
        for(Flood.Closure c:f.closures){
            assertTrue(c.day>0&&c.day<=17);
            assertEquals(c.full.rootX,c.cut.rootX,.001);
            assertEquals(c.full.rootY,c.cut.rootY,.001);
            assertTrue(c.full.length>c.cut.length+3);
            assertEquals(2,c.cut.end);
            assertEquals(0,c.cut.tilt,0);
        }
        assertTrue(f.cleared>0);
        int cuts=0;
        for(Flood.Piece p:f.pieces){
            assertTrue(p.tree.length>=.799);
            assertTrue(p.tree.drift&&p.tree.old);
            if(p.saw){cuts++;assertEquals(2,p.tree.end);}
        }
        assertEquals(f.saws,cuts);assertTrue(cuts>0);
        assertEquals(f.pieces.length,last.wood.length/3+cuts-f.cleared);
    }

    @Test public void reviewBeforeLaunching()throws Exception{
        Flood f=race().flood;
        FloodPanel panel=new FloodPanel();
        assertSame(f.days[22],panel.day(f));
        assertTrue(panel.select(FloodPanel.PEAK));
        assertSame(f.days[16],panel.day(f));
        for(int n=17;n<23;n++){
            assertTrue(panel.select(FloodPanel.NEXT));assertSame(f.days[n],panel.day(f));
        }
        assertFalse(panel.select(StageBrief.CREW));
        assertFalse(panel.select(UshuGame.DEMO));
    }

    @Test public void anchoredSpillAndTransportedWoodBothBlockTheBoat()throws Exception{
        Race r=race();
        Flood.Closure c=r.flood.closures[0];
        TreeGap g=r.gaps[c.index];
        r.boat.station=g.s;
        r.boat.x=r.river.east((g.left+g.right)*.5,g.s);
        r.boat.y=r.river.north((g.left+g.right)*.5,g.s);
        r.boat.rescue();
        assertFalse(g.touches(r.boat));
        assertTrue(c.full.contact(r.boat,-1,0)||c.full.contact(r.boat,1,0));
        for(Flood.Piece p:r.flood.pieces)if(p.saw){
            FallenTree log=p.tree;
            r.boat.station=p.s;
            r.boat.x=log.x(.5);r.boat.y=log.y(.5);
            r.boat.rescue();
            // Put the centre of the right pontoon exactly over this piece.
            r.boat.x+=log.x(.5)-r.boat.worldX(.89,0,.14);
            r.boat.y+=log.y(.5)-r.boat.worldY(.89,0,.14);
            assertTrue(log.contact(r.boat,1,0));
            assertTrue(r.gaps[Flood.nearest(r.gaps,p.s)].touches(r.boat));
            r.resolve(r.boat,0);
            assertTrue(r.onWood());
        }
    }

    @Test public void physicalPassageWithoutPortage()throws Exception{
        Race r=race();
        for(int i=0;i<6;i++){
            Crew.Friend p=Crew.TEAM[i];
            r.boat.setCrew(i,p.kg,.01*p.power,.01*p.skill);
        }
        r.boat.reset();
        Pilot pilot=new Pilot();
        double furthest=0,when=0;
        while(!r.done&&r.time<520&&r.time-when<25){
            pilot.steer(r);
            r.step(1./60);
            if(r.station>furthest+1){furthest=r.station;when=r.time;}
        }
        System.out.println("After flood at "+r.station+" m in "+r.time+" s, gaps="+r.hits+"/"+r.gaps.length+
            ", wood="+r.treeContacts+", bank="+r.boat.contacts+", rescues="+r.rescues);
        assertTrue(r.done);
        assertEquals(0,r.rescues);
        assertEquals(r.gaps.length,r.next);
    }
}
