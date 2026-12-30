package ru.eljah.ushu;

import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.River;
import static java.lang.Math.*;

/** Local perturbation of the atlas field. Each surveyed or scenario trunk
 * divides the incident flux between two vertical openings and its ends. */
final class WoodFlow implements Boat.Surface {
    private final Patch[] logs;
    private final Patch[][] rows;
    private final int base;
    private final Flow river;
    private final Boat.Water chart=new Boat.Water();

    WoodFlow(Flow river,TreeGap[] gaps,Flood flood){
        this(river,gaps,flood,null);
    }
    WoodFlow(Flow river,TreeGap[] gaps,Flood flood,WoodFlow previous){
        this(river,gaps,flood,previous,null);
    }
    WoodFlow(Flow river,TreeGap[] gaps,Flood flood,WoodFlow previous,IslandWood island){
        this.river=river;
        int countWet=0;
        if(island!=null)for(FallenTree t:island.trees)if(wetted(t))countWet++;
        logs=new Patch[2*gaps.length+(flood==null?0:flood.pieces.length)+countWet];
        int i=0;
        for(TreeGap g:gaps){
            logs[i++]=reuse(previous,g.port,g.s);
            logs[i++]=reuse(previous,g.starboard,g.s);
        }
        if(flood!=null)for(Flood.Piece p:flood.pieces)logs[i++]=new Patch(river,p.tree,p.s);
        if(island!=null)for(FallenTree t:island.trees)
            if(wetted(t))logs[i++]=reuse(previous,t,t.rootStation);
        // Include the bow and blade even when queried at the centre station.
        int low=Integer.MAX_VALUE,high=-1;
        for(Patch p:logs){low=min(low,p.first);high=max(high,p.last);}
        base=logs.length==0?0:low;
        rows=new Patch[high-base+1][];
        int[] count=new int[rows.length];
        for(Patch p:logs)for(int s=p.first;s<=p.last;s++)count[s-base]++;
        for(int s=0;s<rows.length;s++)if(count[s]>0)rows[s]=new Patch[count[s]];
        for(Patch p:logs)for(int s=p.first;s<=p.last;s++)rows[s-base][--count[s-base]]=p;
    }

    private boolean wetted(FallenTree t){
        return t.rootZ<t.radius||t.tipZ<t.rad(1);
    }
    private Patch reuse(WoodFlow previous,FallenTree tree,double s){
        Patch active=previous==null?null:previous.patch(tree);
        return active==null?new Patch(river,tree,s):active;
    }

    // Both renderer and physics use the same perturbation. Coordinates and
    // velocities passed to adjust() are east/north in metres and m/s.
    @Override public void adjust(double x,double y,double station,Boat.Water water){
        int row=(int)station-base;
        if(row<0||row>=rows.length)return;
        Patch[] group=rows[row];
        if(group==null||water.depth<=0)return;
        double h=water.depth;
        for(Patch p:group)p.apply(x,y,h,water);
    }

    // Return downstream (v) and cross-channel (u) components at the
    // indicated station. Do not move GeoRiver's boat-local inversion hint
    // when surveying the water far ahead of the camera.
    Boat.Water at(double x,double s){
        chart.timber=false;
        chart.depth=river.waterDepth(x,s);
        double t=river instanceof GeoRiver?river.direction(s):0;
        double sn=sin(t),cs=cos(t),v=river.speed(x,s),u=river.drift(x,s);
        chart.u=u*cs+v*sn;
        chart.v=v*cs-u*sn;
        adjust(river.east(x,s),river.north(x,s),s,chart);
        double cross=chart.u*cs-chart.v*sn;
        chart.v=chart.u*sn+chart.v*cs;
        chart.u=cross;
        return chart;
    }

    Patch patch(FallenTree t){
        for(Patch p:logs)if(p.t==t)return p;
        return null;
    }

    /** A surface tracer integrated forward and backward from just in
     * front of the bark. Cache paths in world metres, never screen space. */
    static final class Trace {
        static final int CENTRE=12;
        static final double DT=.085;
        final double[] x=new double[32],y=new double[32];
        final double u,power;
        int first=CENTRE,last=CENTRE;
        Trace(WoodFlow flow,Patch p,int j){
            FallenTree t=p.t;
            u=(j+.5)/p.n;
            power=min(1,sqrt(p.energy[j]/p.step));
            double front=t.rad(u)+.04+.12*t.noise(3701+j);
            x[CENTRE]=t.x(u)-front*p.nx;
            y[CENTRE]=t.y(u)-front*p.ny;
            Flow f=flow.river;
            for(int sign=-1;sign<=1;sign+=2){
                double s=t.rootStation+(p.end-t.rootStation)*u;
                for(int i=CENTRE;i>=0&&i<x.length;i+=sign){
                    s=f.station(x[i],y[i],s);
                    double d=f.offset(x[i],y[i],s);
                    if(d<f.left(s)||d>f.right(s))break;
                    Boat.Water w=flow.at(d,s);
                    if(w.depth<.012||w.u*w.u+w.v*w.v<.0025)break;
                    if(sign<0)first=i;else last=i;
                    if(i+sign<0||i+sign>=x.length)break;
                    double a=f instanceof GeoRiver?f.direction(s):0;
                    x[i+sign]=x[i]+sign*DT*(w.u*cos(a)+w.v*sin(a));
                    y[i+sign]=y[i]+sign*DT*(w.v*cos(a)-w.u*sin(a));
                }
            }
        }
    }

    double noise(Boat b){
        double power=0;
        for(Patch p:logs){
            if(b.station<p.first-14||b.station>p.last+14)continue;
            for(int j=0;j<p.n;j++){
                if(p.energy[j]<=0)continue;
                double u=(j+.5)/p.n;
                double x=b.x-p.t.x(u),y=b.y-p.t.y(u);
                double fade=max(0,1-(x*x+y*y)/324);
                power+=p.energy[j]*fade*fade/(5+x*x+y*y);
            }
        }
        return power/(power+.10);
    }

    static final class Patch {
        final FallenTree t;
        final int first,last,n,pad;
        final double ux,uy,nx,ny,step,spread,end;
        private Trace[] traces;
        Trace[] traces(WoodFlow flow){
            if(traces==null){
                traces=new Trace[n];
                for(int j=0;j<n;j++)if(energy[j]>step*.001)
                    traces[j]=new Trace(flow,this,j);
            }
            return traces;
        }
        private final double taper,slope;
        // Flux per metre, integrated stream function, change of near-surface
        // velocity in the throat and local kinetic power per segment.
        final double[] flux,psi,jet,energy;

        Patch(Flow f,FallenTree t,double station){
            this.t=t;
            end=f.station(t.tipX,t.tipY,station);
            first=max(0,(int)floor(min(t.rootStation,end))-8);
            double endOfReach=f instanceof GeoRiver&&((GeoRiver)f).isJourney()
                    ?((GeoRiver)f).remaining():River.LENGTH;
            last=min((int)ceil(endOfReach),(int)ceil(max(t.rootStation,end))+8);
            n=max(4,(int)ceil(t.length/.20));
            step=t.length/n;
            spread=min(3.8,1.9+.17*t.length);
            pad=(int)ceil(2.8/step);
            ux=(t.tipX-t.rootX)/t.length;
            uy=(t.tipY-t.rootY)/t.length;
            taper=(t.rad(1)-t.radius)/t.length;
            slope=(t.tipZ-t.rootZ)/t.length;
            double sign=uy*t.upX-ux*t.upY<0?-1:1;
            nx=-uy*sign;ny=ux*sign;
            energy=new double[n];
            flux=new double[n+2*pad];
            psi=new double[flux.length+1];
            jet=new double[flux.length];
            double out=0,weight=0;
            for(int i=0;i<flux.length;i++){
                double l=(i-pad+.5)*step,u=l/t.length;
                double x=t.x(u),y=t.y(u);
                double s=f.station(x,y,t.rootStation+(end-t.rootStation)*u);
                double d=f.offset(x,y,s),h=f.waterDepth(d,s);
                if(d<=f.left(s)||d>=f.right(s)||h<.015)continue;
                double angle=f instanceof GeoRiver?f.direction(s):0;
                double v=f.speed(d,s),a=f.drift(d,s);
                double normal=max(0,(a*cos(angle)+v*sin(angle))*nx+(v*cos(angle)-a*sin(angle))*ny);
                if(u<0||u>1){
                    // Discharge may return only through wet lanes. A pinned
                    // bank end cannot leak a current through the sand.
                    if(u<0&&!t.drift&&t.tilt==0)continue;
                    double k=max(0,1-(u<0?-l:l-t.length)/(pad*step));
                    flux[i]=h*k*k;
                    weight+=flux[i];
                    continue;
                }
                double r=t.rad(u),z=t.z(u);
                if(z>=r)continue;
                double above=min(h,max(0,-z-r));
                double below=max(0,h+z-r);
                // Tangled branches held at the surface obstruct part of
                // the lower opening. A deep snag does not dam the surface.
                double mat=t.jam&&u<.73?min(.22,below*.38)*max(0,1-above/.32):0;
                double open=above+below-mat;
                double blocked=h-open;
                if(blocked<=0)continue;
                // Solve for a common throat speed for parallel openings.
                // Continuity bounds gain by h/open. Form loss limits it
                // further; the residual flux has to turn towards wet ends.
                double gain=min(.30,.64*blocked/h);
                double through=normal*(1+gain);
                double missing=max(0,h*normal-open*through);
                flux[i]=-missing;
                out+=missing;
                // At an emerged section the through-flow is *below* the
                // log. Only an overtopped section accelerates the surface.
                jet[i]=through*min(1,above/.035)-normal+missing/h;
                energy[i-pad]=step*blocked*through*through*through*exp(-4*above);
            }
            for(int i=0;i<flux.length;i++){
                if(weight==0)flux[i]=0;
                else if(i<pad||i>=pad+n)flux[i]*=out/weight;
                psi[i+1]=psi[i]+flux[i]*step;
            }
        }

        /** Top of the tapered round beam on a vertical ray. Its highest
         * point shifts along an inclined trunk. Include both rounded ends. */
        private void cover(double l,double cross,Boat.Water w){
            double k=1-taper*taper;
            double a=(l+t.radius*taper)/k;
            double r=t.radius+taper*a;
            double q=r*r-cross*cross-(a-l)*(a-l);
            if(q<=0)return;
            a=max(0,min(t.length,a+slope*sqrt(q/(k*(k+slope*slope)))));
            r=t.radius+taper*a;
            q=r*r-cross*cross-(a-l)*(a-l);
            if(q<=0)return;
            double dz=sqrt(q),z=t.rootZ+slope*a;
            if(z-dz>=0)return;
            double depth=max(0,-(z+dz));
            if(depth>=w.depth)return;
            w.depth=depth;
            w.timber=true;
            w.timberSource=t;
            w.slopeX=((l-a)*ux+cross*nx)/dz;
            w.slopeY=((l-a)*uy+cross*ny)/dz;
        }

        void apply(double x,double y,double h,Boat.Water w){
            double dx=x-t.rootX,dy=y-t.rootY;
            double cross=dx*nx+dy*ny;
            if(abs(cross)>=spread)return;
            double l=dx*ux+dy*uy;
            double c=l/step+pad;
            if(c<0||c>=flux.length)return;
            if(abs(cross)<t.radius&&l>=-t.radius&&l<=t.length+t.radius)
                cover(l,cross,w);
            int i=(int)c;
            double profile=1-cross*cross/(spread*spread);
            // q_n=dPsi/dl, q_l=-dPsi/dn. Compact support keeps both
            // velocities continuous at the upstream/downstream limits.
            double along=(psi[i]+(c-i)*flux[i]*step)*4*cross*profile/(spread*spread);
            int j=max(0,min(flux.length-2,(int)floor(c-.5)));
            double f=max(0,min(1,c-j-.5));
            double normal=(flux[j]+f*(flux[j+1]-flux[j]))*profile*profile;
            double core=max(0,1-cross*cross/(.40*.40));
            double gate=min(1,h/.30);
            // Avoid oversized jets in nearly dry cells or narrow wet slits.
            double inv=gate/max(.25,h);
            along=max(-.55,min(.55,along*inv));
            normal=max(-.75,min(.55,normal*inv))+(jet[j]+f*(jet[j+1]-jet[j]))*core*core;
            w.u+=ux*along+nx*normal;
            w.v+=uy*along+ny*normal;
        }
    }
}
