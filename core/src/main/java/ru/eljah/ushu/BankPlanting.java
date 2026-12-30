package ru.eljah.ushu;

import java.util.ArrayList;
import static java.lang.Math.*;
import static ru.eljah.ushu.RiverView.noise;

/** Root positions and exposed shoreline for one metre, independent of the camera. */
final class BankPlanting {
    static final int PINE=0,SPRUCE=1,BIRCH=2,ALDER=3,STEMS=4,WILLOW=5,SEDGE=6,ROOTS=7;
    static final int STEPS=5;
    static final class Site {
        final int seed,kind;
        final double dist,metres,e,n,z;
        // Immutable site details, shared across all camera positions.
        final float aspect,lean;
        final int direction,sunTint,cloudTint;
        Site(BankProfile bank,int seed,int kind,double dist,double metres,double e,double n,double z){
            this.seed=seed;this.kind=kind;this.dist=dist;this.metres=metres;
            this.e=e;this.n=n;this.z=z;
            aspect=(float)(kind<=ALDER?.38+.23*noise(seed+62):.79+.52*noise(seed+62));
            direction=kind==ROOTS?bank.side:kind==STEMS?-bank.side:noise(seed+6)<.5?1:-1;
            boolean supple=kind==ALDER||kind==WILLOW||kind==STEMS;
            double slope=(noise(seed+93)-.5)*(supple?.37:.125);
            if(supple)slope-=bank.side*.19*(1-BankProfile.smooth(.2,2.4,dist));
            lean=(float)slope;
            sunTint=tint(Paint.mix(0x91b9b2,0xfffce0,.19+.53*bank.light+.14*bank.side+.12*noise(seed+87)));
            cloudTint=tint(0xaebfc8);
        }
        private int tint(int colour){
            if(kind==BIRCH||kind==ALDER)colour=Paint.mix(colour,0x96bac8,.38);
            if(kind==STEMS||kind==SEDGE||kind==WILLOW)colour=Paint.mix(colour,0xffd987,.13+.37*noise(seed+73));
            return dist>5?Paint.mix(colour,0x746e6b,BankProfile.smooth(5,14,dist)*.53):colour;
        }
        // Only the visible tree needs this two-byte recipe.
        short treeCode(){return MayTree.code(seed);}
    }
    final ArrayList<Site> sites=new ArrayList<>(10);
    // Sand islands are inside the surveyed width. Their dry mesh belongs
    // to the river surface pass, so keep these plants out of the bank mask.
    ArrayList<Site> island;
    final boolean[] edge=new boolean[STEPS+1];

    BankPlanting(WaterFootprint water,BankProfile a,BankProfile b){
        // Probe two centimetres inland. A bank buried by a different
        // part of the river must leave no strip of sand in open water.
        for(int j=0;j<=STEPS;j++){
            double f=(double)j/STEPS;
            double e=a.east+(b.east-a.east)*f+.02*(a.de+(b.de-a.de)*f);
            double n=a.north+(b.north-a.north)*f+.02*(a.dn+(b.dn-a.dn)*f);
            edge[j]=!water.covers(e,n);
        }
        scatter(water,a,b);
        if(a.side<0&&a.geo!=null&&a.geo.onIlet(a.station))
            islandPlants(a);
    }

    private void islandPlants(BankProfile a){
        double m=a.geo.origin()+a.station;
        if(abs(m-IletBridge.RAIL)<5)return;
        for(int j=1;j<16;j++){
            int seed=a.seed+j*2327;
            double s=a.station+.1+.8*noise(seed+16);
            double d=a.geo.stripCenter(j,s)+1.9*(noise(seed+11)-.5);
            if(!a.geo.islandAt(d,s))continue;
            double z=a.geo.bed(d,s);
            if(z<.16||noise(seed)<.45)continue;
            // Keep a bare strand at the waterline. No tall trees on the
            // low sand spits or in the opening under the railway.
            int kind=z<.26||noise(seed+1)<.42?SEDGE:noise(seed+2)<.65?WILLOW:STEMS;
            double height=kind==SEDGE?.2+.38*noise(seed+3):.64+1.22*noise(seed+3);
            if(island==null)island=new ArrayList<>(3);
            island.add(new Site(a,seed,kind,1,height,a.geo.east(d,s),a.geo.north(d,s),z));
        }
    }

    private void scatter(WaterFootprint water,BankProfile a,BankProfile b){
        int id=a.seed;
        double soil=a.ledge;
        if(a.dune>0||b.dune>0){
            // Receding lip of an exposed dune. No brush on the loose
            // sand or along its rim. Pine roots hang over the dark cap.
            double brow=max(a.dist[8],b.dist[8]);
            for(int row=0;row<4;row++){
                int seed=id+7531+row*589;
                if(noise(seed+3)>(row==0?.32:.46))continue;
                double foot=.22+row*3.14+noise(seed+15)*(row==0?1.6:2.24);
                put(water,a,b,seed,PINE,brow+foot,9.4+6.3*noise(seed+5));
                if(row==0&&foot<1.25&&a.dune>.85)
                    put(water,a,b,seed+377,ROOTS,a.dist[8]-.08,1.18+1.1*noise(seed+6));
            }
            return;
        }
        if(a.meadow>0)for(int j=0;j<4;j++){
            int seed=id+6481+j*753;
            if(noise(seed+8)<a.meadow)
                put(water,a,b,seed,SEDGE,soil+.4+3.6*(j+noise(seed)),.19+.23*noise(seed+1));
        }
        // Keep standing alder and birch in the flooded strip, outside the ordinary channel.
        double flood=min(a.flood,b.flood);
        // Strata start at the old bank. Sparser clumps leave visible
        // stretches of open moving water between groups of trunks.
        if(flood>1.4)for(int j=0;j*3.6<flood-1.4;j++){
            int seed=id+84231+j*578;
            if(noise(seed+8)>.15+.15*noise((id/7919/8)*513+j*29))continue;
            double inland=.85+j*3.6+3*noise(seed);
            if(inland<flood-.44)put(water,a,b,seed,noise(seed+11)<.7?ALDER:BIRCH,
                    inland-flood,4.5+4.6*noise(seed+12));
        }
        // Undercut face. Long roots hang below the lip, with a pine above some of them.
        if(a.steep>.48&&noise(id+8)<a.steep*.25&&noise(id-7919+8)>.31){
            put(water,a,b,id+112,ROOTS,soil*.76,a.rise*(.67+noise(id+2)*.39));
            if(noise(id+3)<.67)put(water,a,b,id+132,PINE,soil+.27,5.5+noise(id+61)*3.9);
        }
        // Tufts and shoots are grouped in patches, leaving exposed sand on point bars.
        for(int t=0;t<4;t++){
            int seed=id+t*621;
            if(noise(seed)<.18+.55*a.steep-.14*a.marsh)continue;
            double distance=soil+noise(seed+15)*1.5;
            if(noise(seed+1)<.20+.72*a.marsh)distance*=.17+.77*noise(seed+7);
            put(water,a,b,seed+1,SEDGE,distance,.21+noise(seed+31)*(.41+.42*a.marsh));
        }
        for(int t=0;t<2;t++){
            int seed=id+193*t+539;
            if(noise(seed)>.41-.27*a.steep+.35*a.marsh)continue;
            int kind=noise(seed+10)<.68?STEMS:WILLOW;
            double distance=soil*.88+.11+noise(seed+11)*1.6;
            if(noise(seed+16)<.25*(1-a.steep)+.43*a.marsh)distance=.03+.32*noise(seed+20);
            put(water,a,b,seed,kind,distance,(.82+noise(seed+41)*1.77)*(1-.42*a.steep));
        }
        // Waterside shoots cluster along low banks, with gaps on the sandy point bars.
        double wet=.35+.30*a.marsh+.36*(1-a.light)-.08*a.steep;
        if(noise(id+317)<wet){
            int shoots=1+(int)(noise(id+1112)*3);
            double h=1.14+1.34*noise(id+3019);
            for(int t=0;t<shoots;t++){
                int seed=id+974+t*847;
                put(water,a,b,seed,noise(seed+71)<.48?WILLOW:STEMS,
                    .025+.18*noise(seed+34),h*(.62+noise(seed+15)*.44));
            }
        }
        if(noise(id+176)<wet+.23)for(int t=0;t<3;t++){
            int seed=id+1354+t*327;
            put(water,a,b,seed,SEDGE,.025+.21*noise(seed+68),.23+.52*noise(seed+14));
        }
        for(int t=0;t<6;t++){
            int seed=id+t*673+1017;
            if(noise(seed)<.43+.12*(1-a.wood))continue;
            double distance=soil+t*2.56+noise(seed+1)*2.19+.42;
            int kind;
            if(noise(seed+3)<a.wood)kind=noise(seed+7)<.52+.24*a.steep?PINE:SPRUCE;
            else kind=noise(seed+67)<.45+.25*a.marsh?ALDER:BIRCH;
            if(t==0&&noise(seed+11)<.18*(1-a.steep)+.56*a.marsh){kind=ALDER;distance=.08+noise(seed+9)*.24;}
            double height=(kind==ALDER?4.4:5.1)+5.1*noise(seed+5);
            if(t==0&&kind==SPRUCE)height*=.56;
            put(water,a,b,seed,kind,distance,height);
        }
    }

    private void put(WaterFootprint water,BankProfile a,BankProfile b,int seed,int kind,double dist,double metres){
        double f=noise(seed+23);
        if(a.geo!=null&&a.geo.hasIlet()){
            double metre=a.geo.origin()+a.station+f;
            if(abs(metre-IletBridge.RAIL)<3.8||abs(metre-ru.eljah.ushu.sim.GeoRiver.FINISH)<6)return;
        }
        if(a.geo!=null&&a.geo.isJourney()&&YushutBridge.onApproach(
                a.geo.origin()+a.station+f,a.side*dist+(a.side<0?a.geo.left(a.station+f):a.geo.right(a.station+f))))return;
        if(kind!=SEDGE&&noise(seed+551)<a.meadow+(b.meadow-a.meadow)*f)return;
        // Bare beach below the wrack line. Only last year's grass reaches
        // down the upper slope. Keep the willow fringe and trees above it.
        if(a.bar>0||b.bar>0){
            double cover=a.bar+(b.bar-a.bar)*f;
            double ledge=a.ledge+(b.ledge-a.ledge)*f;
            double limit=kind==SEDGE?.76:kind<=ALDER?1.08:.93;
            if(dist<ledge*limit*BankProfile.smooth(0,.27,cover))return;
        }
        double e=a.east+(b.east-a.east)*f+dist*(a.de+(b.de-a.de)*f);
        double n=a.north+(b.north-a.north)*f+dist*(a.dn+(b.dn-a.dn)*f);
        if(a.geo!=null&&a.geo.isJourney()&&
                RouteSites.clear(a.geo,a.geo.origin()+a.station+f,a.side,e,n))return;
        if(dist<0){
            double s=a.geo.station(e,n,a.station+f);
            double edge=a.side<0?a.geo.left(s):a.geo.right(s);
            double inset=(edge-a.geo.offset(e,n,s))*a.side;
            if(inset<=0||inset>a.geo.floodplain(a.side,s)-.5||!water.covers(e,n))return;
        }else if(water.covers(e,n))return;
        double z=max(0,a.elevation(dist)*(1-f)+b.elevation(dist)*f);
        sites.add(new Site(a,seed,kind,dist,metres,e,n,z));
    }
}
