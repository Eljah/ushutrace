package ru.eljah.ushu.hydro;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Steady backwater, strip conveyance and mass-conservative sand redistribution.
 * Coordinates: downstream, rightward, upward. Inputs are SI except roughness and fractions.
 * See docs/morph.md for assumptions, equation sources and numerical limits.
 */
public final class Morph {
    public static final int EPOCH_SECONDS = 1800;
    public static final double POROSITY = .40;
    public static final double D50 = .00045;
    private static final double G = 9.81, R = 1.65;
    private static final double MANNING = .034, SETTLING = .06, GRAVITY_FACTOR = 1.35;
    private static final double D90 = 1.6*D50;
    private static final double THRESHOLD = .19*Math.pow(D50,.1), SCALE = Math.sqrt(R*G*D50);
    static final int SUBSTEPS = 16;

    /**
     * Arrays are new at every epoch. Depth, velocities and bed use i * across + j
     * with j=0 at the left bank. Volumes exclude pores and are cumulative.
     */
    public record Frame(int epoch, double seconds, double[] surface, double[] depth,
                        double[] along, double[] cross, double[] bed, double inM3, double outM3,
                        double erodedM3, double depositedM3, double residualM3,
                        double maxFluxError, double maxFroude, double maxHeadError,
                        long limitedTransfers, int clippedCrossCells, int dryCells) { }

    public static void run(double[] s, double[] width, double[] curvature, double[] level,
                           double[] leftRelief, double[] rightRelief, double[] discharge,
                           int across, int epochs, Consumer<Frame> sink) {
        run(s, width, curvature, level, leftRelief, rightRelief, discharge, across, epochs, null, sink);
    }

    /**
     * s increases downstream. Right bends have positive curvature.
     * level is an estimated water-surface trend, relief is the bank excess elevation
     * above it (NaN means unknown). Optional wood[i * across + j] in [0,1] adds drag.
     */
    public static void run(double[] s, double[] width, double[] curvature, double[] level,
                           double[] leftRelief, double[] rightRelief, double[] discharge,
                           int across, int epochs, double[] wood, Consumer<Frame> sink) {
        runSteps(s, width, curvature, level, leftRelief, rightRelief, discharge,
                across, epochs, wood, SUBSTEPS, sink);
    }

    static void runSteps(double[] s, double[] width, double[] curvature, double[] level,
                         double[] leftRelief, double[] rightRelief, double[] discharge,
                         int across, int epochs, double[] wood, int steps, Consumer<Frame> sink) {
        runSteps(s,width,curvature,level,leftRelief,rightRelief,discharge,across,epochs,wood,null,steps,sink);
    }

    static void runSteps(double[] s, double[] width, double[] curvature, double[] level,
                         double[] leftRelief, double[] rightRelief, double[] discharge,
                         int across, int epochs, double[] wood, Structures works, int steps, Consumer<Frame> sink) {
        Objects.requireNonNull(sink);
        runSteps(s,width,curvature,level,leftRelief,rightRelief,discharge,discharge,
                across,epochs,wood,works,steps,sink);
    }

    // referenceQ generates a common initial bed. Seasonal discharge changes
    // the stage and transport without excavating the river before epoch zero.
    static void runSteps(double[] s, double[] width, double[] curvature, double[] level,
                         double[] leftRelief, double[] rightRelief, double[] discharge, double[] referenceQ,
                         int across, int epochs, double[] wood, Structures works, int steps, Consumer<Frame> sink) {
        if (epochs < 0 || steps < 1) throw new IllegalArgumentException("Incorrect epoch or subdivision count");
        Morph model = new Morph(s, width, curvature, level, leftRelief, rightRelief, discharge, referenceQ, across, wood, works);
        model.hydraulics();
        sink.accept(model.snapshot(0));
        for (int epoch = 1; epoch <= epochs; epoch++) {
            for (int j = 0; j < steps; j++) {
                model.transport((double) EPOCH_SECONDS / steps);
                model.hydraulics();
            }
            sink.accept(model.snapshot(epoch));
        }
    }

    /** Experimental channel. Adjacent pairs are left and right, positive outwards.
     * Bank volumes are cumulative solid m³. Geometry is detached at each epoch. */
    record MobileFrame(Frame field,double[] toe,double[] crest,double[] toeSand,double[] fallSand,
                       int constrainedSides,int cappedSides,double peakFroude,int peakStation,int peakStep){}

    static void runMobile(double[] s,double[] width,double[] curvature,double[] level,
                          double[] left,double[] right,double[] discharge,double[] referenceQ,
                          int across,int epochs,Structures works,int steps,Consumer<MobileFrame> sink){
        runMobile(s,width,curvature,level,left,right,discharge,referenceQ,across,epochs,works,steps,
                BendSeed.SYMMETRIC,e->discharge,sink);
    }

    /** Epoch zero uses discharge. A hydrograph supplies the steady discharge field for
     * each successive transport interval. Keep the same bed, banks and sediment inventory. */
    static void runMobile(double[] s,double[] width,double[] curvature,double[] level,
                          double[] left,double[] right,double[] discharge,double[] referenceQ,
                          int across,int epochs,Structures works,int steps,BendSeed seed,
                          java.util.function.IntFunction<double[]> hydrograph,Consumer<MobileFrame> sink){
        if(epochs<0||steps<1)throw new IllegalArgumentException("Invalid study interval");
        Morph model=new Morph(s,width,curvature,level,left,right,discharge,referenceQ,across,null,works,seed);
        model.hydraulics();
        evolve(model,left,right,works,epochs,steps,hydrograph,sink);
    }

    /** Initialise the river once at the May stage, then evolve it without
     * forcing the empirical maximum again at any later transport step. */
    static void runRiver(Expedition exp,int epochs,int steps,EmpiricalScour scour,Consumer<MobileFrame> sink){
        if(epochs<0||steps<1)throw new IllegalArgumentException("Invalid river interval");
        Valley v=exp.v;
        Morph model=new Morph(v.s,v.width,v.curvature,v.level,v.left,v.right,v.q,v.referenceQ,
                Expedition.M,exp.wood,exp.structures,BendSeed.MODERATE);
        model.hydraulics();
        model.checkMobileFlow(0,0);
        scour.apply(v,exp.structures,model.bend,model.inverseN,model.surface,model.depth,model.bed);
        System.arraycopy(model.bed,0,model.initial,0,model.bed.length);
        model.hydraulics();
        double[] low=new double[v.n];
        for(int i=0;i<v.n;i++)low[i]=Valley.flow(v.s[i],v.length,DepthStudy.LOW);
        evolve(model,v.left,v.right,exp.structures,epochs,steps,
            e->DepthStudy.mouth(e)==DepthStudy.LOW?low:DepthStudy.mouth(e)==Valley.MAY_MOUTH?v.q:v.referenceQ,sink);
    }

    private static void evolve(Morph model,double[] left,double[] right,Structures works,int epochs,int steps,
                               java.util.function.IntFunction<double[]> hydrograph,Consumer<MobileFrame> sink){
        model.checkMobileFlow(0,0);
        model.enableBanks(left,right,works);
        sink.accept(model.mobileSnapshot(0,model.maxFroude,model.peakIndex,0));
        double dt=(double)EPOCH_SECONDS/steps;
        for(int e=1;e<=epochs;e++){
            double[] rates=hydrograph.apply(e);
            if(!Arrays.equals(rates,model.q)){
                if(rates.length!=model.n)throw new IllegalArgumentException("Hydrograph size");
                for(double rate:rates)if(!(rate>0&&Double.isFinite(rate)))
                    throw new IllegalArgumentException("Invalid discharge");
                System.arraycopy(rates,0,model.q,0,model.n);
                model.tailWater=model.normalStage(model.outletSlope,model.initial);
                model.hydraulics();
                model.checkMobileFlow(e,0);
            }
            double peak=model.maxFroude;
            int at=model.peakIndex,sub=0;
            for(int j=1;j<=steps;j++){
                model.transport(dt);
                model.moveBanks(dt);
                model.hydraulics();
                if(model.maxFroude>peak){peak=model.maxFroude;at=model.peakIndex;sub=j;}
                model.checkMobileFlow(e,j);
            }
            sink.accept(model.mobileSnapshot(e,peak,at,sub));
        }
    }

    private void checkMobileFlow(int epoch,int step){
        if(!(maxFroude<1 && maxFluxError<1e-6 && maxHeadError<1e-7))
            throw new IllegalStateException("Hydraulic limit, epoch "+epoch+" step "+step+
                " station "+s[peakIndex]+" Fr="+maxFroude+" dQ="+maxFluxError+" dH="+maxHeadError);
    }

    private SandBank[] banks; // null leaves production geometry and time stepping unchanged
    private double[] cellWidth,centreMetric,centreGradient;
    private int peakIndex;
    private final int n, m;
    private final double[] s, b, q, ds, dn, curvature, bend, widthGradient, x;
    private final double[] surface, bed, initial, depth, u, v, area, inverseN, capacity;
    private final double[] fraction, upstream, rhs, edge, diagonal;
    private double tailWater;
    private final double outletSlope;
    private final double[] open, loss;
    private final boolean[] fixed;
    private double feed, export, eroded, deposited;
    private double maxFluxError, maxHeadError, maxFroude;
    private int clipped, dry;
    private long limited;

    private Morph(double[] s, double[] width, double[] k, double[] level,
                  double[] left, double[] right, double[] discharge, double[] referenceQ, int strips, double[] wood, Structures works) {
        this(s,width,k,level,left,right,discharge,referenceQ,strips,wood,works,BendSeed.SYMMETRIC);
    }

    private Morph(double[] s, double[] width, double[] k, double[] level,
                  double[] left, double[] right, double[] discharge, double[] referenceQ, int strips,
                  double[] wood, Structures works, BendSeed seed) {
        this.n = s.length;
        this.m = strips;
        if (n < 2 || m < 3 || (long) n*m > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Expected at least two sections and three strips");
        for (double[] a : new double[][]{width, k, level, left, right, discharge, referenceQ})
            if (a.length != n) throw new IllegalArgumentException("Station count mismatch");
        int cells = n*m;
        if (wood != null && wood.length != cells)
            throw new IllegalArgumentException("Expected one blockage fraction per cell");
        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(s[i]) || (i > 0 && s[i] <= s[i-1]) ||
                !Double.isFinite(k[i]) || !Double.isFinite(level[i]) ||
                !Double.isFinite(width[i]) || width[i] <= 0 ||
                !Double.isFinite(discharge[i]) || discharge[i] <= 0 ||
                !Double.isFinite(referenceQ[i]) || referenceQ[i] <= 0 ||
                Double.isInfinite(left[i]) || Double.isInfinite(right[i]))
                throw new IllegalArgumentException("Invalid input for station " + i);
        }
        this.s = s;
        this.b = width;
        this.q = discharge.clone();
        double outletSlope = 0;
        ds = new double[n];
        dn = new double[n];
        curvature = new double[n];
        bend = new double[n];
        widthGradient = new double[n];
        x = new double[m];
        bed = new double[cells];
        depth = new double[cells];
        u = new double[cells];
        v = new double[cells];
        area = new double[cells];
        inverseN = new double[cells];
        capacity = new double[cells];
        fraction = new double[cells];
        upstream = new double[m];
        rhs = new double[m];
        edge = new double[m+1];
        diagonal = new double[m];
        surface = level.clone();
        for (int j = 0; j < m; j++) x[j] = (j+.5)/m-.5;
        int low = 0, high = 0;
        for (int i = 0; i < n; i++) {
            int a = Math.max(i-1, 0), c = Math.min(i+1, n-1);
            ds[i] = .5*(s[c]-s[a]);
            dn[i] = b[i]/m;
            widthGradient[i] = (b[c]-b[a])/(s[c]-s[a]);
            // The strip metric must not reverse even for a noisy OSM corner.
            curvature[i] = clamp(k[i], -1.4/b[i], 1.4/b[i]);
            double lag = i == 0 ? 0 : Math.exp(-(s[i]-s[i-1]) / (.65*b[i]));
            bend[i] = i == 0 ? curvature[i] : lag*bend[i-1]+(1-lag)*curvature[i];
            // SRTM supplies a reach-scale energy gradient, not individual bed elevations.
            while (low < i-1 && s[low] < s[i]-500) low++;
            while (high < n-1 && s[high] < s[i]+500) high++;
            double slope = clamp((level[low]-level[high])/(s[high]-s[low]), .00012, .0035);
            seedSection(i, level[i], slope, referenceQ[i], left[i], right[i], wood, seed);
            if(i==n-1)outletSlope=slope;
        }
        this.outletSlope=outletSlope;
        tailWater = q[n-1]==referenceQ[n-1] ? level[n-1] : normalStage(outletSlope,bed);
        if(works==null)works=new Structures(n,m);
        if(works.across!=m || works.loss.length!=n)throw new IllegalArgumentException("Structure grid");
        open=works.open;
        loss=works.loss;
        fixed=new boolean[cells];
        for(int p=0;p<cells;p++){
            // Keep velocities as full-strip averages so that the public grid
            // still satisfies sum(B/m * depth * along) = Q with sub-cell piers.
            inverseN[p]*=open[p]/works.resistance[p];
            if(Double.isFinite(works.sillDepth[p])){
                bed[p]=Math.max(bed[p],level[p/m]-works.sillDepth[p]);
                fixed[p]=true;
            }
            if(open[p]<=1e-8)fixed[p]=true;
            if(!fixed[p])area[p]*=open[p];
        }
        initial = bed.clone();
    }

    /** Normal-depth outflow boundary on the unchanged reference profile.
     * A simultaneous water level in the Ilet is not known. */
    private double normalStage(double slope,double[] referenceBed){
        int start=(n-1)*m;
        double lo=referenceBed[start],hi=surface[n-1]+1;
        for(int p=start;p<referenceBed.length;p++)lo=Math.min(lo,referenceBed[p]);
        double target=q[n-1]/Math.sqrt(slope);
        // Increase upper bound before bisecting so the method works for
        // rising as well as falling water on the same bed.
        boolean bracket=false;
        for(int trial=0;trial<100;trial++){
            double z=bracket?(lo+hi)*.5:hi, k=0;
            for(int p=start;p<referenceBed.length;p++){
                double h=Math.max(0,z-referenceBed[p]);
                k+=dn[n-1]*h*Math.cbrt(h*h)*inverseN[p];
            }
            if(k>=target){hi=z;bracket=true;}
            else if(bracket)lo=z;
            else hi+=hi-lo;
            if(bracket && hi-lo<1e-11)return (hi+lo)*.5;
        }
        throw new ArithmeticException("Cannot bracket outlet level");
    }

    private void seedSection(int i, double level, double slope, double referenceQ, double left, double right, double[] wood, BendSeed seed) {
        double total = 0;
        double turn = Math.tanh(bend[i]*b[i]);
        for (int j = 0; j < m; j++) {
            int p = i*m+j;
            area[p] = ds[i]*dn[i]*metric(i, x[j]);
            double t = x[j]*2, t2 = t*t;
            double relief = t <= 0 ? left : right;
            double high = Double.isNaN(relief) ? 0 : clamp(relief/12, 0, 1);
            // Higher banks get a steeper submerged margin. The initial bed is independent of wood.
            double shape = BendSeed.SYMMETRIC.shape(t,high,turn,b[i],0,slope);
            double roughness = MANNING + .011*t2*t2;
            double factor = (1-.28*turn*t) / roughness;
            total += dn[i]*shape*Math.cbrt(shape*shape)*factor;
            double blockage = wood == null ? 0 : wood[p];
            if (!(blockage >= 0 && blockage <= 1)) throw new IllegalArgumentException("Bad blockage at " + p);
            inverseN[p] = factor / (1+4*blockage);
            bed[p] = shape;
        }
        double h = Math.pow(referenceQ/(Math.sqrt(slope)*total), .6);
        if(seed!=BendSeed.SYMMETRIC){
            // Estimate mobility at the provisional centre depth, then restore
            // the reference discharge using the tilted strip conveyances.
            total=0;
            for(int j=0;j<m;j++){
                int p=i*m+j;
                double t=2*x[j],t2=t*t;
                double relief=t<=0?left:right;
                double high=Double.isNaN(relief)?0:clamp(relief/12,0,1);
                double shape=seed.shape(t,high,turn,b[i],h,slope);
                double factor=(1-.28*turn*t)/(MANNING+.011*t2*t2);
                total+=dn[i]*shape*Math.cbrt(shape*shape)*factor;
                bed[p]=shape;
            }
            h=Math.pow(referenceQ/(Math.sqrt(slope)*total),.6);
        }
        for (int j = i*m; j < (i+1)*m; j++) bed[j] = level-h*bed[j];
    }

    private double metric(int i, double fraction) { return 1-curvature[i]*b[i]*fraction; }

    private void enableBanks(double[] left,double[] right,Structures works){
        banks=new SandBank[2*n];
        cellWidth=new double[n*m];centreGradient=new double[n*m];centreMetric=new double[n*m];
        for(int i=0;i<n;i++){
            // Do not move the boundary conditions or a structure and its wake.
            boolean lock=i==0||i==n-1||loss[i]!=0;
            for(int j=0;j<m;j++){
                int p=i*m+j;
                cellWidth[p]=dn[i];
                centreMetric[p]=metric(i,x[j]);
                centreGradient[p]=x[j]*widthGradient[i];
                if(fixed[p]||open[p]!=1||works!=null&&works.resistance[p]!=1)lock=true;
            }
            if(lock)continue;
            for(int side=0;side<2;side++){
                int p=i*m+side*(m-1);
                banks[2*i+side]=new SandBank(ds[i],b[i],curvature[i],side*2-1,
                    area[p],bed[p],surface[i],side==0?left[i]:right[i]);
            }
        }
    }

    private void moveBanks(double dt){
        for(int k=0;k<banks.length;k++){
            SandBank bank=banks[k];
            if(bank==null)continue;
            int i=k/2,side=k%2,p=i*m+side*(m-1);
            double before=bank.toeVolume+bank.fallVolume;
            bed[p]=bank.step(dt,bed[p],depth[p],Math.sqrt(u[p]*u[p]+v[p]*v[p]));
            double release=(bank.toeVolume+bank.fallVolume-before)*(1-POROSITY);
            eroded+=release;deposited+=release;
            area[p]=bank.area();
            cellWidth[p]=dn[i]+bank.toe;
            centreMetric[p]=metric(i,x[side*(m-1)])-curvature[i]*(side-.5)*bank.toe;
        }
        for(int i=0;i<n;i++){
            int a=Math.max(0,i-1),c=Math.min(n-1,i+1);
            for(int side=0;side<2;side++){
                int j=side*(m-1);
                double da=cellWidth[a*m+j]-dn[a],dc=cellWidth[c*m+j]-dn[c];
                centreGradient[i*m+j]=x[j]*widthGradient[i]+(side-.5)*(dc-da)/(s[c]-s[a]);
            }
        }
    }

    private MobileFrame mobileSnapshot(int epoch,double peak,int at,int sub){
        double[] toe=new double[2*n],crest=new double[2*n],scour=new double[2*n],falls=new double[2*n];
        int constrained=0,capped=0;
        for(int k=0;k<banks.length;k++){
            SandBank bank=banks[k];
            if(bank==null){constrained++;continue;}
            toe[k]=bank.toe;crest[k]=bank.crest;
            scour[k]=bank.toeVolume*(1-POROSITY);falls[k]=bank.fallVolume*(1-POROSITY);
            if(bank.capped)capped++;
        }
        Frame f=snapshot(epoch);
        if(!(Math.abs(f.residualM3())<1e-4))
            throw new IllegalStateException("Sediment balance at epoch "+epoch+": "+f.residualM3());
        return new MobileFrame(f,toe,crest,scour,falls,constrained,capped,peak,at,sub);
    }

    private double width(int i,int p){return banks==null?dn[i]:cellWidth[p];}

    private void hydraulics() {
        maxFluxError = maxHeadError = maxFroude = 0;
        dry = clipped = 0;
        for (int i = n-1; i >= 0; i--) {
            int start = i*m, end = start+m;
            surface[i] = i == n-1 ? tailWater : solveStage(i);
            double k = 0, areaWet = 0, breadth = 0;
            for (int p = start; p < end; p++) {
                double h = depth[p] = Math.max(0, surface[i]-bed[p]);
                if (h > 0) breadth += width(i,p)*open[p]; else dry++;
                u[p] = Math.cbrt(h*h)*inverseN[p];
                areaWet += width(i,p)*h*open[p];
                k += width(i,p)*h*u[p];
            }
            if (!(k > 0 && Double.isFinite(k))) throw new ArithmeticException("No wet conveyance at " + i);
            double rate = q[i]/k;
            double fr = q[i]/areaWet/Math.sqrt(G*areaWet/breadth);
            if(fr>maxFroude)peakIndex=i;
            maxFroude = Math.max(maxFroude, fr);
            if (i < n-1) {
                double imbalance = surface[i]-surface[i+1]-(s[i+1]-s[i])*rate*rate
                    - minorLoss(i,areaWet);
                maxHeadError = Math.max(maxHeadError, Math.abs(imbalance));
            }
            double sum = 0;
            for (int p = start; p < end; p++) {
                u[p] *= rate;
                double flux = width(i,p)*depth[p]*u[p];
                fraction[p] = (sum+.5*flux)/q[i];
                sum += flux;
            }
            maxFluxError = Math.max(maxFluxError, Math.abs(sum-q[i]));
        }
        for (int i = 0; i < n; i++) {
            int a = Math.max(i-1, 0), c = Math.min(i+1, n-1);
            for (int j = 0; j < m; j++) {
                int p = i*m+j;
                if (depth[p] <= 0) { v[p] = capacity[p] = 0; continue; }
                // Continuity in normalised width coordinates. Side inflow joins proportionally.
                double df = (fraction[c*m+j]-fraction[a*m+j])/(s[c]-s[a]);
                // The upstream Ilet enters on the left. Use the discharge
                // to the right of this strip through the mixing reach.
                if(island!=null && q[a]!=q[c])
                    df=((1-fraction[a*m+j])*q[a]-(1-fraction[c*m+j])*q[c])/(q[i]*(s[c]-s[a]));
                double slope=banks==null?x[j]*widthGradient[i]:centreGradient[p];
                double jac=banks==null?metric(i,x[j]):centreMetric[p];
                double cross = slope*u[p] - q[i]*df/(depth[p]*jac);
                v[p] = clamp(cross, -.65*u[p], .65*u[p]);
                if (cross != v[p]) clipped++;
                capacity[p] = fixed[p] ? 0 : open[p]*bedLoad(depth[p],
                        Math.sqrt(u[p]*u[p]+v[p]*v[p])/open[p]);
            }
        }
    }

    /** Van Rijn bed load, single sand class. Volume of solids per unit width and second. */
    private static double bedLoad(double h, double speed) {
        if (h <= D90) return 0;
        double critical = THRESHOLD*Math.log10(4*h/D90);
        if (speed <= critical) return 0;
        double excess = (speed-critical)/SCALE;
        return .015*speed*D50*Math.pow(D50/h,.2)*excess*Math.sqrt(excess);
    }

    private double minorLoss(int i,double wetArea){
        if(loss[i]==0)return 0;
        double velocity=q[i]/wetArea;
        return loss[i]*velocity*velocity/(2*G);
    }

    /** Solve eta_i - eta_(i+1) = ds (Q / K)^2 + zeta (Q / A_open)^2 / (2g). */
    private double solveStage(int i) {
        int start = i*m, end = start+m;
        double downstream = surface[i+1], distance = s[i+1]-s[i];
        double lo = downstream, hi = Double.POSITIVE_INFINITY;
        double z = Math.max(downstream, surface[i]);
        for (int iteration = 0; iteration < 64; iteration++) {
            double k = 0, dk = 0, wetArea = 0, breadth = 0;
            for (int p = start; p < end; p++) {
                double h = z-bed[p];
                if (h > 0) {
                    if(loss[i]>0){
                        double w=width(i,p)*open[p];
                        wetArea+=w*h;
                        breadth+=w;
                    }
                    double f = Math.cbrt(h*h)*inverseN[p]*width(i,p);
                    k += h*f;
                    dk += (5.0/3)*f;
                }
            }
            if (k <= 1e-14) {
                lo = z;
                z = Math.min(z+.05, (lo+hi)*.5);
                continue;
            }
            double loss = distance*(q[i]/k)*(q[i]/k);
            double local = minorLoss(i,wetArea);
            double residual = z-downstream-loss-local;
            if (Math.abs(residual) < 1e-10) return z;
            if (residual > 0) hi = z; else lo = z;
            double derivative = 1 + 2*loss*dk/k + (local>0 ? 2*local*breadth/wetArea : 0);
            double target = z - residual/derivative;
            z = (target > lo && target < hi) ? target
                    : (Double.isFinite(hi) ? .5*(lo+hi) : lo+.05);
        }
        throw new ArithmeticException("Stage did not converge at station " + i);
    }

    /** Fixed planform, mobile bed. The supplied cross-sections describe a
     * reference stage. Once initialised we never re-impose the observed shape.
     * A masked cell is land for all stages, including the upstream faces of
     * the islands. Its sand flux is diverted to the two adjacent channels. */
    static Frame[] seasonal(double[] s,double[] width,double[] curvature,double[] level,
            double[] left,double[] right,double[] referenceQ,int m,Structures works,
            double[] signedDepth,boolean[] land,int[] days,int steps,
            java.util.function.BiConsumer<Double,double[]> hydrograph){
        int n=s.length;
        Morph model=new Morph(s,width,curvature,level,left,right,referenceQ,referenceQ,m,null,works);
        model.island=land;
        for(int p=0;p<n*m;p++){
            model.bed[p]=model.initial[p]=level[p/m]-signedDepth[p];
            if(land[p]){
                model.fixed[p]=true;
                model.inverseN[p]=0;
            }
        }
        int perDay=86400/EPOCH_SECONDS*steps;
        double dt=86400./perDay;
        Frame[] frames=new Frame[days.length];
        for(int k=0,next=0;k<=days[days.length-1]*perDay;k++){
            double day=(double)k/perDay;
            double previous=model.q[n-1];
            hydrograph.accept(day,model.q);
            if(model.q[n-1]!=previous)
                model.tailWater=model.normalStage(model.outletSlope,model.initial);
            if(k>0)model.transport(dt);
            model.hydraulics();
            model.checkMobileFlow(k/steps,k%steps);
            if(k==days[next]*perDay){
                Frame f=model.snapshot(k/steps);
                if(Math.abs(f.residualM3())>1e-5)throw new ArithmeticException("Sediment budget at "+day);
                frames[next++]=f;
            }
        }
        return frames;
    }

    private boolean[] island;
    private static final double ACTIVE_LAYER=.50;
    private static double mobility(double room){
        double t=clamp(room/ACTIVE_LAYER,0,1);
        return t*t;
    }
    private void divertSand(int start){
        for(int a=0;a<m;a++){
            if(depth[start+a]>0)continue;
            int b=a;
            while(b+1<m&&depth[start+b+1]<=0)b++;
            if(a==0&&b==m-1)throw new IllegalStateException("No wet channel");
            for(int j=a;j<=b;j++){
                double right=a==0?1:b==m-1?0:(j-a+1.)/(b-a+2);
                if(a>0)upstream[a-1]+=(1-right)*upstream[j];
                if(b+1<m)upstream[b+1]+=right*upstream[j];
                upstream[j]=0;
            }
            a=b;
        }
    }

    private void transport(double dt) {
        Arrays.fill(upstream, 0);
        for (int i = 0; i < n; i++) {
            int start = i*m;
            if(island!=null)divertSand(start);
            // Flux is continuous through each internal face, including across width changes.
            for (int j = 0; j < m; j++) {
                int p = start+j;
                double width = width(i,p);
                double solidArea = (1-POROSITY)*area[p];
                double incoming = i == 0 ? capacity[p]*width : upstream[j];
                double length = Math.max(3, u[p]*depth[p]/SETTLING);
                double target = capacity[p]*width;
                // Immutable crest cells pass the incoming solids to the next
                // mobile cell without lending or absorbing bed material.
                double change = fixed[p] ? 0 : (target-incoming)*(-Math.expm1(-ds[i]/length));
                if(island!=null){
                    // Do not build a dry wall by continuing to deposit the
                    // upstream flux in an already emerged strip. The excess
                    // stays in transit. Limit scour to the mobile sand layer.
                    double room=change>0?bed[p]-initial[p]+ACTIVE_LAYER:Math.min(depth[p],initial[p]+ACTIVE_LAYER-bed[p]);
                    change*=mobility(room);
                }
                double maxChange = solidArea*(.003+.035*depth[p])/dt;
                if (Math.abs(change) > maxChange) {
                    limited++;
                    change = Math.copySign(maxChange, change);
                }
                upstream[j] = incoming+change;
                if (i == 0) feed += dt*incoming;
                if (i == n-1) export += dt*upstream[j];
                rhs[j] = -dt*change;
                diagonal[j] = solidArea;
            }
            // Relative transverse drift + inward near-bed spiral transport.
            for (int j = 1; j < m; j++) {
                int p = start+j;
                if(fixed[p-1] || fixed[p]){edge[j]=0; continue;}
                double face = ds[i]*metric(i, (double)j/m-.5);
                if(island!=null){
                    // No suspended delivery across a dry edge or a fixed
                    // substrate. Use the same mobility on the shared face.
                    double room=Math.min(depth[p],depth[p-1]);
                    room=Math.min(room,ACTIVE_LAYER-Math.max(Math.abs(bed[p]-initial[p]),Math.abs(bed[p-1]-initial[p-1])));
                    face*=mobility(room);
                }
                double h = .5*(depth[p-1]+depth[p]);
                double tilt = .5*(drift(i,j-1)+drift(i,j)) + clamp(7*h*bend[i], -.40, .40);
                double transfer = dt*face*tilt*(tilt > 0 ? capacity[p-1] : capacity[p]);
                double budget = (1-POROSITY)*Math.min(area[p-1],area[p])*(.003+.035*h);
                if (Math.abs(transfer) > budget) {
                    limited++;
                    transfer = Math.copySign(budget, transfer);
                }
                rhs[j-1] -= transfer;
                rhs[j] += transfer;
                // Gravity-driven transport down the transverse bed slope, implicit in bed level.
                double width = banks==null?dn[i]:.5*(cellWidth[p]+cellWidth[p-1]);
                double d = dt*face*GRAVITY_FACTOR*.5*(capacity[p]+capacity[p-1])/width;
                edge[j] = d;
                diagonal[j-1] += d;
                diagonal[j] += d;
                double gravity = d*(bed[p]-bed[p-1]);
                rhs[j-1] += gravity;
                rhs[j] -= gravity;
            }
            // Zero sediment flux through both banks. Solve for dz, not absolute elevation.
            for (int j = 1; j < m; j++) {
                double ratio = edge[j]/diagonal[j-1];
                diagonal[j] -= ratio*edge[j];
                rhs[j] += ratio*rhs[j-1];
            }
            double next = 0;
            for (int j = m-1; j >= 0; j--) {
                int p = start+j;
                double dz = (rhs[j]+edge[j+1]*next)/diagonal[j];
                bed[p] += dz;
                double solid = area[p]*(1-POROSITY)*dz;
                if (solid < 0) eroded -= solid; else deposited += solid;
                next = dz;
            }
        }
    }

    private double drift(int i, int j) {
        int p = i*m+j;
        return u[p] > 0 ? clamp(v[p]/u[p]-(banks==null?x[j]*widthGradient[i]:centreGradient[p]), -.55, .55) : 0;
    }

    private Frame snapshot(int epoch) {
        double difference = 0;
        for(int p=0;p<area.length;p++){
            SandBank bank=null;
            if(banks!=null&&(p%m==0||p%m==m-1))bank=banks[2*(p/m)+(p%m==0?0:1)];
            double change=bank==null?(bed[p]-initial[p])*area[p]:bank.inventory(bed[p]);
            difference+=change*(1-POROSITY);
        }
        return new Frame(epoch, (double)epoch*EPOCH_SECONDS, surface.clone(), depth.clone(), u.clone(), v.clone(),
                bed.clone(), feed, export, eroded, deposited, difference-(feed-export),
                maxFluxError, maxFroude, maxHeadError, limited, clipped, dry);
    }

    private static double clamp(double value, double lo, double hi) {
        return Math.min(hi, Math.max(lo, value));
    }
}
