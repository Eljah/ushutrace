package ru.eljah.ushu.hydro;

import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/**
 * Single receding-water field from the Yushut confluence to the A-295 bridge.
 * The OSM axis sets chainage. External banks set the transverse envelope and
 * inner rings split the wet section. Bed elevation is inferred, not surveyed.
 */
public final class Ilet {
    static final double MOUTH=140252.818, END=149434.138, Q=75;
    static final int FIRST=28051,N=1837,M=Expedition.M,STEP=Valley.STEP;
    private static final double X0=48.4034013,Y0=56.1581573;
    private static double eastScale(double lat){
        double t=toRadians(lat);
        return toRadians(6378137*cos(t)/sqrt(1-.00669437999014*pow(sin(t),2)));
    }
    private static double northScale(double lat){
        return toRadians(6335439.32729/pow(1-.00669437999014*pow(sin(toRadians(lat)),2),1.5));
    }
    private static final double EX=eastScale(Y0),NY=northScale(Y0);
    record P(double x,double y){
        static P at(double lon,double lat){return new P((lon-X0)*EX,(lat-Y0)*NY);}
        double lon(){return X0+x/EX;}
        double lat(){return Y0+y/NY;}
        P add(P p,double t){return new P(x+t*p.x,y+t*p.y);}
        P sub(P p){return new P(x-p.x,y-p.y);}
        double cross(P p){return x*p.y-y*p.x;}
        double norm(){return hypot(x,y);}
        P right(){double d=norm();return new P(y/d,-x/d);}
        double distance(P p){
            double lat=(lat()+p.lat())*.5;
            return hypot((lon()-p.lon())*eastScale(lat),(lat()-p.lat())*northScale(lat));
        }
    }
    private record Cut(double left,double right){
        double width(){return right-left;}
        double middle(){return .5*(left+right);}
    }
    private final List<P> outer=new ArrayList<>(),inlet=new ArrayList<>();
    private final List<List<P>> islands=List.of(new ArrayList<>(),new ArrayList<>());
    private final List<Valley.Node> nodes=new ArrayList<>();
    private final Map<Long,List<P>> bridges=new HashMap<>();
    final P[] axis=new P[N],normal=new P[N];
    final double[] s=new double[N],width=new double[N],heading=new double[N],dem=new double[N],
        left=new double[N],right=new double[N],level=new double[N],q=new double[N],curvature=new double[N];
    final double[] h=new double[N*M],u=new double[N*M],v=new double[N*M];
    private final double[] fraction=new double[N*M];
    final Structures works=new Structures(N+1,M); // one ghost row beyond the road crossing
    private final ByteBuffer join;
    private final int joinPos=20+FIRST*(28+6*M);

    private void read(Path file,Path banks)throws IOException{
        List<List<P>> paths=List.of(outer,islands.get(0),islands.get(1),inlet);
        for(String line:Files.readAllLines(banks).stream().skip(1).toList()){
            String[] a=line.split(",");
            paths.get(Integer.parseInt(a[0])).add(P.at(Double.parseDouble(a[1]),Double.parseDouble(a[2])));
        }
        for(int k=0;k<3;k++){
            List<P> ring=paths.get(k);
            if(ring.size()<4||!ring.get(0).equals(ring.get(ring.size()-1)))throw new IOException("Unclosed bank ring");
        }
        P previous=null;
        double station=MOUTH;
        for(String line:Files.readAllLines(file).stream().skip(1).toList()){
            String[] a=line.split(",");
            long way=Long.parseLong(a[0]),id=Long.parseLong(a[2]);
            double lat=Double.parseDouble(a[3]),lon=Double.parseDouble(a[4]);
            P p=P.at(lon,lat);
            if(way==345277203||way==345277200){
                if(previous==null){
                    if(id!=662561289||p.norm()>1e-5)throw new IOException("Unexpected confluence");
                }else if(a[1].equals("0")){
                    if(!previous.equals(p))throw new IOException("Disconnected Ilet ways");
                    continue;
                }else station+=previous.distance(p);
                nodes.add(new Valley.Node(id,lat,lon,station,0,0));
                previous=p;
            }else bridges.computeIfAbsent(way,k->new ArrayList<>()).add(p);
        }
    }
    private double crossing(long osm){
        List<P> p=bridges.get(osm);
        return Structures.locate(nodes,osm,p.get(0).lat(),p.get(0).lon(),p.get(1).lat(),p.get(1).lon());
    }
    private P point(double station){
        int i=1;
        while(nodes.get(i).station()<station)i++;
        var a=nodes.get(i-1);var b=nodes.get(i);
        double t=(station-a.station())/(b.station()-a.station());
        return P.at(a.lon()+(b.lon()-a.lon())*t,a.lat()+(b.lat()-a.lat())*t);
    }
    // Only the first hit on each side counts. Summing the intersections of
    // neighbouring meanders would combine multiple unrelated lengths of water.
    private Cut cut(P p,P d){
        double left=-Double.MAX_VALUE,right=Double.MAX_VALUE;
        for(int j=1;j<outer.size();j++){
            P a=outer.get(j-1),edge=outer.get(j).sub(a),r=a.sub(p);
            double det=d.cross(edge);
            if(abs(det)<1e-10)continue;
            double f=r.cross(d)/det;
            if(f>=0&&f<1){
                double t=r.cross(edge)/det;
                if(t>0)right=min(right,t);else left=max(left,t);
            }
        }
        if(left< -500||right>500)throw new IllegalStateException("Unbounded transect at "+p);
        return new Cut(left,right);
    }
    private static boolean inside(P p,List<P> ring){
        boolean in=false;
        for(int j=1;j<ring.size();j++){
            P a=ring.get(j-1),b=ring.get(j);
            if((a.y>p.y)!=(b.y>p.y)&&p.x<a.x+(b.x-a.x)*(p.y-a.y)/(b.y-a.y))in=!in;
        }
        return in;
    }
    private static double smooth(double t){t=max(0,min(1,t));return t*t*(3-2*t);}
    private static double blend(double a,double b,double t){return a+(b-a)*t;}
    private void geometry(Terrain tile){
        double finish=crossing(57017909);
        if(abs(finish-END)>.002)throw new IllegalStateException("A-295 moved: "+finish);
        double[] x=new double[N],y=new double[N],w=new double[N];
        for(int i=0;i<N;i++){
            s[i]=min(END,(FIRST+i)*STEP);
            P a=point(s[i]),d=point(s[i]+22).sub(point(max(MOUTH,s[i]-22))).right();
            Cut b=cut(a,d);
            // Re-centre between the two outer banks, including both island channels.
            P centre=a.add(d,b.middle());
            x[i]=centre.x;y[i]=centre.y;w[i]=b.width();
        }
        // Remove oblique spikes at digitised corners. Smooth midpoints before
        // calculating bank normals so the inside of a turn stays oriented.
        for(int i=0;i<N;i++){
            double[] local=Arrays.copyOfRange(w,max(0,i-6),min(N,i+7));
            Arrays.sort(local);
            width[i]=local[local.length/2];
        }
        Valley.smooth(width,3);
        for(int j=0;j<3;j++){Valley.smooth(x,7);Valley.smooth(y,7);}
        P start=new P(join.getFloat(joinPos)-join.getFloat(joinPos-130),
            join.getFloat(joinPos+4)-join.getFloat(joinPos-126));
        double startWidth=join.getFloat(joinPos+8);
        for(int i=0;i<N;i++){
            double run=s[i]-MOUTH,entry=smooth(run/65),exit=smooth((END-s[i])/90);
            P ray=new P(0,0).add(start,run/start.norm()),mid=new P(x[i],y[i]);
            P end=point(END),last=end.sub(point(END-30));
            P approach=end.add(last,(s[i]-END)/last.norm());
            axis[i]=ray.add(mid.sub(ray),entry);
            axis[i]=approach.add(axis[i].sub(approach),exit);
            width[i]=blend(startWidth,width[i],entry);
        }
        for(int i=0;i<N;i++){
            P p=axis[i],d=axis[min(N-1,i+2)].sub(axis[max(0,i-2)]);
            normal[i]=d.right();
            heading[i]=atan2(d.x,d.y);
            dem[i]=tile.sample(p.lon(),p.lat());
            for(int side:new int[]{-1,1}){
                double dz=0;
                for(double off:new double[]{45,70,95,120}){
                    P bank=p.add(normal[i],side*(off+.5*width[i]));
                    dz+=tile.sample(bank.lon(),bank.lat())-dem[i];
                }
                (side<0?left:right)[i]=dz/4;
            }
        }
        Valley.smooth(left,8);Valley.smooth(right,8);
        for(int i=0;i<N;i++){
            int a=max(0,i-4),b=min(N-1,i+4);
            double r=heading[b]-heading[a];
            curvature[i]=atan2(sin(r),cos(r))/(s[b]-s[a]);
            double t=smooth((s[i]-MOUTH)/65);
            left[i]=blend(join.getFloat(joinPos+12),left[i],t);
            right[i]=blend(join.getFloat(joinPos+16),right[i],t);
        }
    }
    private void bridge(long osm,String name,double offset,double diameter){
        double d=min(END,round(crossing(osm)*1000)*.001);
        int i=(int)round(d/STEP)-FIRST;
        double[] stations=Arrays.copyOf(s,N+1);
        stations[N]=END+STEP;
        works.add(new Structures.Site("bridge",osm,name,d,i,new double[]{offset,1-offset},
            diameter,1.2,0,0,0,0,0),stations,Arrays.copyOf(width,N+1));
    }
    private boolean[] dryCells(){
        boolean[] dry=new boolean[N*M];
        for(int i=0;i<N;i++)for(int j=0;j<M;j++){
            P cell=axis[i].add(normal[i],width[i]*(j-M/2)/M);
            dry[i*M+j]=inside(cell,islands.get(0))||inside(cell,islands.get(1));
        }
        // A tip narrower than the pitch can jump to the adjacent strip.
        // Close single-row raster gaps within an island, never merge channels.
        for(int i=1;i<N-1;i++){
            int before=-1,after=-1;
            boolean clear=true;
            for(int j=0;j<M;j++){
                if(dry[(i-1)*M+j])before=j;
                if(dry[(i+1)*M+j])after=j;
                if(dry[i*M+j])clear=false;
            }
            if(clear&&before>=0&&after>=0&&abs(after-before)<=1)dry[i*M+(before+after)/2]=true;
        }
        return dry;
    }
    // Receding stage in GeoRiver at the exit of the Yushut. Water entering
    // from the left adds the remaining flow over approximately one river width.
    private static final double LOW=-.18;
    private void flow(double datum){
        double entrance=0;
        for(int j=0;j<M;j++){
            int at=joinPos+28+6*j;
            entrance+=(.001*join.getShort(at)+LOW)*.001*join.getShort(at+2)*join.getFloat(joinPos+8)/M;
        }
        // Effective friction slope from the lower-quantile valley trend.
        double[] trend=Valley.waterProfile(dem,s);
        double slope=max(.00010,min(.0004,(trend[0]-trend[N-1])/(END-MOUTH)));
        double bend=0;
        boolean[] dry=dryCells();
        for(int i=0;i<N;i++){
            double run=s[i]-MOUTH,mix=smooth(run/65),jet=mix*exp(-run/110);
            q[i]=blend(entrance,Q,mix);
            bend+=min(1,STEP/(width[i]*.6))*(curvature[i]-bend);
            double b=width[i]/M,turn=tanh(bend*width[i]);
            double ref=pow(q[i]*.034/width[i]/sqrt(slope),.6);
            double capacity=0;
            for(int j=0;j<M;j++){
                int p=i*M+j;
                if(dry[p])continue;
                double t=2.*(j-M/2)/M,high=max(0,min(1,(t<0?left:right)[i]/12));
                h[p]=BendSeed.STRONG.shape(t,high,turn,width[i],ref,slope);
                // Taper each channel towards the shoreline of the island.
                if((j>0&&dry[p-1])||(j<M-1&&dry[p+1]))h[p]*=.56;
                else if((j>1&&dry[p-2])||(j<M-2&&dry[p+2]))h[p]*=.88;
                u[p]=(1-.28*turn*t-.36*jet*t)*works.open[p]/works.resistance[p]/(.034+.011*pow(t,4));
                capacity+=b*pow(h[p],5./3)*u[p];
            }
            double scale=pow(q[i]/(sqrt(slope)*capacity),.6),flux=0,area=0;
            for(int j=0;j<M;j++){
                int p=i*M+j,at=joinPos+28+6*j;
                h[p]=blend(join.getShort(at)*.001+LOW,h[p]*scale,mix);
                u[p]=blend(join.getShort(at+2)*.001,u[p]*cbrt(h[p]*h[p])*sqrt(slope),mix);
                area+=b*h[p]*works.open[p];
                flux+=b*h[p]*u[p];
            }
            double sum=0;
            for(int j=0;j<M;j++){
                int p=i*M+j;
                u[p]*=q[i]/flux;
                double dq=b*h[p]*u[p];
                fraction[p]=(sum+.5*dq)/q[i];
                sum+=dq;
            }
            if(!(abs(sum-q[i])<1e-7))throw new IllegalStateException("Continuity at "+s[i]);
            level[i]=(i==0?datum:level[i-1])-slope*(s[i]-(i==0?MOUTH:s[i-1]))
                -works.loss[i]*pow(q[i]/area,2)/(2*9.81);
        }
        for(int i=0;i<N;i++){
            int a=max(0,i-1),c=min(N-1,i+1);
            double dx=s[c]-s[a],dw=(width[c]-width[a])/dx;
            for(int j=0;j<M;j++){
                int p=i*M+j;
                if(h[p]<=0)continue;
                double t=(double)(j-M/2)/M,jac=max(.2,1-curvature[i]*width[i]*t);
                // Difference in cumulative flux, with a left-side source at the
                // confluence. Limit unresolved lateral jets around small islands.
                double df=((1-fraction[c*M+j])*q[c]-(1-fraction[a*M+j])*q[a])/dx;
                double lateral=t*dw*u[p]+df/(h[p]*jac);
                v[p]=blend(join.getShort(joinPos+32+6*j)*.001,max(-.65*u[p],min(.65*u[p],lateral)),
                    smooth((s[i]-MOUTH)/35));
            }
        }
        System.out.printf(Locale.ROOT,"Ilet: %.3f + %.3f = %.3f m3/s, slope %.7f%n",entrance,Q-entrance,Q,slope);
    }

    Ilet(Path data,Path ways,Path game,Path z)throws Exception{
        join=ByteBuffer.wrap(Files.readAllBytes(game)).order(ByteOrder.LITTLE_ENDIAN);
        if(join.getInt(0)!=0x55534833||join.getInt(4)!=FIRST+1||join.getInt(8)!=M||join.getInt(12)!=STEP
            ||join.getInt(16)!=144)throw new IOException("Unexpected Yushut field");
        ByteBuffer levels=ByteBuffer.wrap(Files.readAllBytes(z)).order(ByteOrder.LITTLE_ENDIAN);
        read(ways,data.resolve("ilet-banks.csv"));
        geometry(new Terrain(data.resolve("N56E048.hgt.gz")));
        bridge(195670640,"Железнодорожный мост через Илеть",.20,1);
        bridge(57017909,"Автомост А-295 через Илеть",.22,1.2);
        flow(levels.getFloat(FIRST*12)+LOW);
    }
    private String inlet(boolean local){
        List<String> parts=new ArrayList<>();
        for(int i=0;i<inlet.size();i++){
            P p=inlet.get(i),d=inlet.get(min(i+1,inlet.size()-1)).sub(inlet.get(max(0,i-1))).right();
            double w=cut(p,d).width();
            parts.add(String.format(Locale.ROOT,"[%.7f,%.7f,%.2f]",local?p.x:p.lon(),local?p.y:p.lat(),w));
        }
        return "["+String.join(",",parts)+"]";
    }
    private static ByteBuffer buffer(int bytes){return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);}
    private static short mm(double t){
        if(!(abs(t)<32.767))throw new IllegalStateException("Invalid hydraulic field");
        return (short)round(1000*t);
    }
    void write(Path target)throws IOException{
        Path atlas=Files.createDirectories(target.resolve("atlas/data"));
        ByteBuffer geo=buffer(N*44),cells=buffer(N*M*8),levels=buffer(N*12),game=buffer(20+N*(28+6*M));
        game.putInt(0x55534833).putInt(N).putInt(M).putInt(STEP).putInt(144);
        double e=join.getFloat(joinPos),n=join.getFloat(joinPos+4);
        P prev=new P(0,0);
        for(int i=0;i<N;i++){
            P p=axis[i];
            double phi=(prev.lat()+p.lat())*.5;
            e+=(p.lon()-prev.lon())*eastScale(phi);
            n+=(p.lat()-prev.lat())*northScale(phi);
            prev=p;
            for(double a:new double[]{p.lon(),p.lat(),width[i],dem[i],left[i],right[i],level[i],q[i],5,heading[i],s[i]})
                geo.putFloat((float)a);
            levels.putFloat((float)level[i]).putFloat(0).putFloat(0);
            for(double a:new double[]{e,n,width[i],left[i],right[i],0,0})game.putFloat((float)a);
            for(int j=0;j<M;j++){
                int k=i*M+j;
                short depth=mm(h[k]),along=mm(u[k]),cross=mm(v[k]);
                cells.putShort(depth).putShort(along).putShort(cross).putShort((short)0);
                game.putShort(depth).putShort(along).putShort(cross);
            }
        }
        Files.write(target.resolve("ilet.bin"),game.array());
        Files.write(atlas.resolve("ilet-geo.bin"),geo.array());
        Files.write(atlas.resolve("ilet-e.bin"),cells.array());
        Files.write(atlas.resolve("ilet-z.bin"),levels.array());
        Files.writeString(atlas.resolve("ilet-meta.json"),String.format(Locale.ROOT,
            "{\"n\":%d,\"mouth\":%.3f,\"length\":%.3f,\"discharge\":%.1f,\"structures\":[%s],\"inlet\":%s,\"localInlet\":%s}\n",
            N,MOUTH,END-MOUTH,Q,works.json(FIRST),inlet(false),inlet(true)));
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=4)throw new IllegalArgumentException("Ilet data ilet-ways.csv target z144.bin");
        Path target=Path.of(args[2]);
        new Ilet(Path.of(args[0]),Path.of(args[1]),target.resolve("yushut.bin"),Path.of(args[3])).write(target);
    }
}
