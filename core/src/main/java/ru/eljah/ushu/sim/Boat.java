package ru.eljah.ushu.sim;

/**
 * Six-degree-of-freedom twin hull. Local axes right / bow / up. Position is
 * the frame origin. Linear velocity is that of the centre of mass.
 * Angles are radians. Positive yaw points right, positive pitch raises the bow,
 * positive roll lowers the starboard pontoon. Pass elapsed time in seconds.
 */
public final class Boat {
    public static final double LENGTH=4.8;
    public static final double PONTOON_OFFSET=LoadPlan.TUBE, PONTOON_RADIUS=.31, BEAM=2*(PONTOON_OFFSET+PONTOON_RADIUS);
    private static final double G = 9.81, RHO = 1000;
    // Full-face braking and working-stroke effective area. See docs/paddle-brake.md.
    private static final double FACE_AREA = .0768, FACE_CD = 1.50, DRIVE_CDA = .05 * 1.25;
    private static final double ENTRY_MASS = Math.PI / 4 * RHO * FACE_AREA * .18;
    // Equivalent speeds in m/s for loaded holds and pushes. These are
    // gameplay costs, not blade motion or metabolic energy estimates.
    private static final double HOLD_SPEED = .08, PUSH_SPEED = .20;
    private static final int SLICES = 12;
    private static final double DL = LENGTH / SLICES;
    private final Flow river;
    private final Inertia body = new Inertia();
    public final RaftDamage damage = new RaftDamage(this);
    private final boolean touring;
    private final double[] kg = new double[6], strength = new double[6], technique = new double[6];
    private final double[] work = new double[6], remaining = new double[6];
    private final Paddle[] paddles = new Paddle[6];
    private final BladeFlow[] flows = new BladeFlow[6];
    private final FootPush[] feet = new FootPush[6];

    public double station, x, y, z, vx, vy, vz, yaw, pitch, roll;
    public int contacts;

    // Unit quaternion and its body-to-world rotation. Angular momentum in world axes.
    private double qw, qx, qy, qz;
    private double r00, r01, r02, r10, r11, r12, r20, r21, r22;
    private double lx, ly, lz, wx, wy, wz;
    private double cx, cy, cz, fx, fy, fz, tx, ty, tz;
    private double across, along;
    private double clearTime, pushOff;
    private boolean touching, grounded;
    private double timberLoad;

    public Boat(Flow river) {this(river,false);}

    /** Bare boat for controlled trials or a fully loaded expedition. */
    public Boat(Flow river,boolean touring) {
        this.touring=touring;
        this.river = river;
        for (int i = 0; i < 6; i++) {
            kg[i] = 72;
            strength[i] = technique[i] = 1;
            paddles[i] = new Paddle(i);
            flows[i] = new BladeFlow();
            feet[i] = new FootPush(i);
        }
        rebuildShells();
        reset();
    }

    public static double seatX(int seat) { return LoadPlan.seatX(seat); }
    public static double seatY(int seat) { return LoadPlan.seatY(seat); }

    public void setCrew(int seat, double weightKg, double power, double skill) {
        if (!(weightKg > 0 && power > 0 && skill > 0)) throw new IllegalArgumentException("Crew values must be positive");
        kg[seat] = weightKg;
        strength[seat] = power;
        technique[seat] = skill;
        rebuildShells();
    }

    /** Collect positive blade work plus equivalent hold and push costs in J.
     * Reading one seat does not replenish its allowance. */
    public double takeWork(int seat) {
        double joules = work[seat];
        work[seat] = 0;
        return joules;
    }

    /** Replace this seat's remaining allowance in J. Unlimited after reset. */
    public void workLimit(int seat, double joules) {
        if (!(joules >= 0)) throw new IllegalArgumentException("Invalid work allowance");
        remaining[seat] = joules;
    }

    // At the prescribed blade speed, work is linear in force. Scale only
    // this paddler's load, including a final fraction of a substep.
    private double effortFraction(int seat, double joules) {
        if (joules <= 0) return 1;
        double paid = Math.min(joules, remaining[seat]);
        work[seat] += paid;
        remaining[seat] -= paid;
        return paid < joules ? paid / joules : 1;
    }

    void rebuildShells(){body.rebuild(kg,touring,damage);}
    public double mass() { return body.mass; }
    /** At least one slice is supported by the bed. This is independent of a bank hit. */
    public boolean grounded() { return grounded; }
    /** A reach may narrow the surface water column without changing its
     * permanent bed, for example where wood rests across a deep pool. */
    public interface Surface {
        void adjust(double x,double y,double station,Water sample);
    }
    /** Vertical support at the tubes, in N, before any push by the crew. */
    public double timberLoad(){return timberLoad;}
    public interface Timber {
        void foothold(Boat boat,FootPush boots);
    }
    public static final class Water {
        public double depth,u,v;
        public boolean timber;
        public Object timberSource;
        public double slopeX,slopeY;
    }
    private final Water water=new Water();
    private Surface surface;
    private ShoreGrip.Branches branches;
    public void branches(ShoreGrip.Branches source){branches=source;}
    public void surface(Surface value){surface=value;}
    private void sample(double px,double py,double s){
        water.timber=false;
        water.timberSource=null;
        water.depth=river.depth(px,py);
        water.u=river.vx(px,py);
        water.v=river.vy(px,py);
        if(surface!=null)surface.adjust(px,py,s,water);
    }
    /** Horizontal speed relative to the current at the frame centre, m/s.
     * Use the same sample as launch, including any local deflection by wood. */
    public double speedThroughWater(){
        sample(x,y,station);
        double du=vx-water.u,dv=vy-water.v;
        return Math.sqrt(du*du+dv*dv);
    }
    public static final class Sounding {
        public double minDepth, meanSpeed;
    }
    private final Sounding port = new Sounding(), starboard = new Sounding();
    /** Display only, reused per float. Forces always use individual slice velocities. */
    public Sounding sounding(int side) {
        Sounding reading = side < 0 ? port : starboard;
        double min = Double.MAX_VALUE, sum = 0;
        int j=side<0?0:1;
        for (int i = 0; i < SLICES; i++) {
            double s = (i - (SLICES - 1) * .5) * DL;
            double a=damage.offset(j,s),b=damage.along(j,s);
            double px = worldX(a,b,.14), py = worldY(a,b,.14);
            sample(px,py,station);
            min = Math.min(min,water.depth);
            sum += Math.sqrt(water.u*water.u + water.v*water.v);
        }
        reading.minDepth = min;
        reading.meanSpeed = sum / SLICES;
        return reading;
    }
    public double minDepth(int side) { return sounding(side).minDepth; }
    public double inertia(int row, int col) { return body.i[row * 3 + col]; }
    /** World vertical angular momentum, positive counterclockwise, kg m²/s. */
    public double verticalMomentum() { return lz; }
    /** Derivative of atan2(r01,r11) in radians/s, positive to starboard. */
    public double yawRate() {
        omega();
        return -wz + r21 * (wx*r01 + wy*r11) / Math.max(1e-9, r01*r01 + r11*r11);
    }

    public double worldX(double a, double b, double c) { return x + r00 * a + r01 * b + r02 * c; }
    public double worldY(double a, double b, double c) { return y + r10 * a + r11 * b + r12 * c; }
    public double worldZ(double a, double b, double c) { return z + r20 * a + r21 * b + r22 * c; }
    public double localX(double a,double b,double c){return r00*(a-x)+r10*(b-y)+r20*(c-z);}
    public double localY(double a,double b,double c){return r01*(a-x)+r11*(b-y)+r21*(c-z);}
    public double localZ(double a,double b,double c){return r02*(a-x)+r12*(b-y)+r22*(c-z);}
    public FootPush push(int seat){return feet[seat];}
    public double bladeX(int i) { return paddles[i].x; }
    public double bladeY(int i) { return paddles[i].y; }
    public double bladeZ(int i) { return paddles[i].z; }
    public boolean busy(int i) { return paddles[i].busy || feet[i].active(); }
    public boolean planted(int i) { return paddles[i].planted; }
    public ShoreGrip grip(int i){return paddles[i].grip;}
    public void plant(int i,boolean down) {
        if(feet[i].active())return;
        Paddle p=paddles[i];
        boolean seek=down&&(!p.planted||p.rudder);
        p.plant(down);
        if(seek)p.grip.seek(this,p,river,branches);
    }
    public boolean rudder(int i) { return paddles[i].rudder; }
    /** Quarter turns of the face, zero for a brace, one for a stern rudder. */
    public double rudderTurn(int i) { return paddles[i].turn; }
    public void rudder(int i,boolean down) { if(!feet[i].active())paddles[i].plant(down,true); }
    /** Visible forward stroke, excluding the aerial return and backwater. */
    public boolean driving(int i){return stroking(i)&&paddles[i].z<0&&paddles[i].dy<-.10;}
    public boolean stroking(int i) { return paddles[i].busy && !paddles[i].bracing(); }
    /** +1 forward, -1 reverse, 0 for a transverse path or no active stroke. */
    public int strokeDirection(int i){return stroking(i)?paddles[i].strokeDirection():0;}
    public boolean stroke(int i, boolean reverse) {
        if(feet[i].active())return false;
        return feet[i].start(this,paddles[i],0,reverse?-1:1,1)||paddles[i].start(reverse);
    }

    /** Measure a proposed gesture without disturbing an in-progress stroke. */
    public double gestureLength(int i,double[] outward,double[] forward,int count) {
        if(count<2 || count>outward.length || count>forward.length)return 0;
        return paddles[i].fit(outward,forward,count);
    }

    /** Offset from the seat in metres, positive outboard and forward respectively. */
    public boolean stroke(int i, double[] outward, double[] forward, int count, double duration) {
        if(!(duration>0))return false;
        return stroke(i,outward,forward,count,Math.max(.27,duration),1);
    }

    /** Intensity sets immersion. Thrust follows actual velocity relative to water at the blade. */
    public boolean stroke(int i, double[] outward, double[] forward, int count, double duration, double intensity) {
        if(!(intensity>0)||Double.isInfinite(intensity))return false;
        if(feet[i].active())return false;
        if(feet[i].touching()&&count>=2&&count<=outward.length&&count<=forward.length&&duration>0){
            double right=(outward[0]-outward[count-1])*Math.signum(seatX(i));
            double bow=forward[0]-forward[count-1];
            double distance=Math.sqrt(right*right+bow*bow);
            if(distance>.035&&distance<Double.POSITIVE_INFINITY&&feet[i].start(this,paddles[i],right,bow,
                    .55+.18*distance/duration))return true;
        }
        return paddles[i].start(outward, forward, count, duration, intensity);
    }

    /** Preview the same blade paths on the outfitting screen, with the hull at rest. */
    public void rehearse(double seconds){
        for(Paddle blade:paddles) blade.move(seconds);
    }

    /** Preview a full-face hold without searching the current race for a
     * branch or a shallow river bed. */
    public void rehearseBrace(int seat){paddles[seat].plant(true);}

    /** Sample the normal contact and leg animation against a longitudinal
     * studio log. Its coordinates already include separation from the hull.
     * Zero strength keeps the preview out of the momentum and work budgets. */
    public void rehearsePush(int seat,double age,double a,double from,double to,double h,double radius){
        FootPush boots=feet[seat];
        double side=Math.signum(a);
        for(int i=0;i<2;i++){
            boots.observe(this,worldX(a,from,h),worldY(a,from,h),worldZ(a,from,h),radius,
                    worldX(a,to,h),worldY(a,to,h),worldZ(a,to,h),radius,-side*r00,-side*r10);
            boots.step(this,i==0?.05:age,0,kg[seat]);
            if(i==0&&!boots.start(this,paddles[seat],0,1,1))return;
        }
    }

    /** A single paddler lets go of the blade and any shore support. */
    public void interrupt(int seat){
        paddles[seat].rest();
        feet[seat].reset();
    }

    /** At the end of a substep the cached centre still belongs to the
     * velocity solve. Translate the sample back to that centre. */
    public double normalSpeed(double e,double n,double h,double nx,double ny){
        return pointSpeed(cx+e-worldX(body.cx,body.cy,body.cz),
                cy+n-worldY(body.cx,body.cy,body.cz),cz+h-worldZ(body.cx,body.cy,body.cz),nx,ny);
    }

    /** Bending willow transmitted through the paddler at shoulder level.
     * One-sided spring and damper, limited by the stopping impulse at this
     * point. No reverse thrust, bed contact or damage to the frame. */
    public void branchDrag(int seat,double nx,double ny,double stretch,double dt){
        double a=seatX(seat),f=seatY(seat),h=1.26;
        double x=worldX(a,f,h),y=worldY(a,f,h),z=worldZ(a,f,h);
        double speed=normalSpeed(x,y,z,nx,ny);
        if(speed<=0)return;
        double force=Math.min(260,360*stretch+40*speed);
        impulse(x-worldX(body.cx,body.cy,body.cz),y-worldY(body.cx,body.cy,body.cz),
                z-worldZ(body.cx,body.cy,body.cz),nx,ny,0,-force*dt,0,-1);
    }

    /** Rewind a preview without moving the hull or resetting the river. */
    public void restPaddles(){
        for(Paddle p:paddles) p.rest();
        for(FootPush p:feet)p.reset();
    }

    public void reset() {
        reset(0,0);
    }

    /** Launch at a surveyed station with a preferred offset from mid-channel. */
    public void reset(double start, double offset) {
        for (int i = 0; i < 6; i++) {
            work[i] = 0;
            remaining[i] = Double.POSITIVE_INFINITY;
        }
        contacts = 0;
        station = start;
        launch(offset);
    }

    /** Test the exact requested launch relative to mid-channel. On success
     * reset here, otherwise leave the boat where it was. Race checks wood. */
    public boolean tryPlace(double distance,double offset) {
        if(!(Math.abs(distance)<Double.POSITIVE_INFINITY&&Math.abs(offset)<Double.POSITIVE_INFINITY))return false;
        if(river instanceof GeoRiver&&(distance<0||distance>((GeoRiver)river).remaining()))return false;
        double a=river.direction(distance);
        river.locate(distance);
        double free=launchClearance(distance,river.center(distance)+offset,Math.cos(a),Math.sin(a),true);
        if(!(free>=.01)){
            river.locate(station);
            return false;
        }
        reset(distance,offset);
        return true;
    }

    /** Re-launch along the local tangent. Keep the bank collision counter. */
    public void rescue() {
        double limit = river instanceof GeoRiver && ((GeoRiver)river).isJourney()
                ? ((GeoRiver)river).remaining() : River.LENGTH;
        station = Math.min(limit, Math.max(0, river.station(x,y,station)));
        launch(0);
    }

    private void launch(double offset) {
        orient(river.direction(station));
        place(offset);
        sample(x,y,station);
        vx = water.u;
        vy = water.v;
    }

    /** Inactive raft with the bow hauled up over the waterline. */
    public void beach(double s,double edge,int side){
        station=s;
        orient(river.direction(s)+side*Math.PI/2);
        x=river.east(edge,s);
        y=river.north(edge,s);
        z=.10;
        centreAndOmega();
    }
    private void orient(double heading) {
        river.locate(station);
        pushOff = 0;
        vx = vy = vz = lx = ly = lz = wx = wy = wz = 0;
        double angle = -.5 * heading;
        qw = Math.cos(angle);
        qx = qy = 0;
        qz = Math.sin(angle);
        rotation();
        clearTime = 1;
        touching = grounded = false;
        timberLoad = 0;
        restPaddles();
    }

    /** Start at rest, bows at the left waterline. Use the actual bank
     * tangent so that both bow tips meet the shore as the channel widens. */
    public boolean moorLeft() {
        double a=station-PONTOON_OFFSET,b=station+PONTOON_OFFSET;
        double de=river.east(river.left(b),b)-river.east(river.left(a),a);
        double dn=river.north(river.left(b),b)-river.north(river.left(a),a);
        double heading=Math.atan2(de,dn)-Math.PI/2;
        double cs=Math.cos(heading),sn=Math.sin(heading);
        double edge=river.left(station);
        // Search only the bow's reach along the cross-section. The
        // clearance check samples all 24 slices including submerged wood.
        double half=.5*SLICES*DL;
        for(int i=0;i<=30;i++){
            double d=edge+half+.01*i;
            if(launchClearance(station,d,cs,sn,true)<.01)continue;
            contacts=0;
            orient(heading);
            x=river.east(d,station);
            y=river.north(d,station);
            z=0;
            pushOff=.48;
            return true;
        }
        return false;
    }

    // A point bar can cover the centreline. Try the nearest offset with room
    // for both floats, without giving the boat any downstream progress.
    private void place(double preferred) {
        double mid = river.center(station), best = mid+preferred;
        boolean nearest=river instanceof GeoRiver&&((GeoRiver)river).hasIlet();
        double left=river.left(station),right=river.right(station);
        if(nearest)best=Math.max(left,Math.min(right,best));
        double clearance = launchClearance(station,best,across,along);
        if(!nearest&&preferred!=0 && clearance<.01){
            best=mid;
            clearance=launchClearance(station,mid,across,along);
        }
        // An atlas click on sand or an island should send us to the closest
        // open water, even if that is a different arm from the centreline.
        double start=nearest?best:mid,step=nearest?.10:.25;
        double span=nearest?Math.max(start-left,right-start):river.width(station)*.5;
        for (double d = step; clearance < .01 && d < span; d += step) {
            for (int side = -1; side <= 1; side += 2) {
                double offset = start + side * d;
                if(offset<left||offset>right)continue;
                double candidate = launchClearance(station,offset,across,along);
                if (candidate > clearance) {
                    best = offset;
                    clearance = candidate;
                }
            }
        }
        x = river.east(best,station);
        y = river.north(best,station);
        // Avoid an artificial spring impulse when the whole channel is shallow.
        z = Math.max(0, -clearance);
    }

    private double launchClearance(double station,double offset,double cs,double sn) {
        return launchClearance(station,offset,cs,sn,false);
    }
    private double launchClearance(double station,double offset,double cs,double sn,boolean checkTimber) {
        double x = river.east(offset,station);
        double y = river.north(offset,station);
        double clearance = Double.MAX_VALUE;
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < SLICES; i++) {
                double b = (i - (SLICES - 1) * .5) * DL;
                int j=side<0?0:1;
                double a=damage.offset(j,b),f=damage.along(j,b);
                double px = x + cs * a + sn * f;
                double py = y - sn * a + cs * f;
                double s = river.station(px,py,station), d = river.offset(px,py,s);
                double radius = radius(b);
                if (d < river.left(s) + radius || d > river.right(s) - radius) return -.17;
                // A submerged trunk can support the hull without intersecting
                // the exposed part of the log. Test the actual water column.
                double depth;
                if(checkTimber&&surface!=null){
                    sample(px,py,s);
                    depth=water.depth;
                }else depth=river.depth(px,py);
                clearance = Math.min(clearance, depth + .14 - radius);
            }
        }
        return clearance;
    }

    /** Called after external forces and before advancing the pose, at most 1/120 s apart. */
    public interface Obstacles {
        void resolve(Boat boat, double dt);
    }

    public void step(double seconds) { step(seconds, null); }

    public void step(double seconds, Obstacles obstacles) {
        if (!(seconds > 0)) return;
        int n = (int)Math.ceil(seconds * 120);
        double dt = seconds / n;
        for (int i = 0; i < n; i++) integrate(dt, obstacles);
    }

    private void centreAndOmega() {
        cx = worldX(body.cx, body.cy, body.cz);
        cy = worldY(body.cx, body.cy, body.cz);
        cz = worldZ(body.cx, body.cy, body.cz);
        omega();
    }

    private void integrate(double dt, Obstacles obstacles) {
        beginStep(dt,obstacles);
        endStep(dt);
    }
    /** Split at the velocity solve so all boats share the same contact instant. */
    public void beginStep(double dt,Obstacles obstacles){
        centreAndOmega();
        fx = fy = tx = ty = tz = 0;
        fz = -G * body.mass;
        if(pushOff>0 && dt>0){
            // Both bow paddlers push against the shore until arm extension.
            // Combined force at the bow enters the normal rigid-body solver.
            double cost=PUSH_SPEED*340*Math.min(pushOff,dt);
            double thrust=2*340*Math.min(pushOff,dt)/dt;
            thrust*=.5*(effortFraction(0,cost)+effortFraction(1,cost));
            apply(worldX(0,2.35,.35),worldY(0,2.35,.35),worldZ(0,2.35,.35),
                    -r01*thrust,-r11*thrust,0);
            pushOff=Math.max(0,pushOff-dt);
        }
        touching = grounded = false;
        timberLoad = 0;
        for (int j=0;j<2;j++) {
            double cs=across*damage.cos(j)-along*damage.sin(j);
            double sn=along*damage.cos(j)+across*damage.sin(j);
            for (int i=0;i<SLICES;i++) pontoon(j,(i-(SLICES-1)*.5)*DL,cs,sn,dt);
        }
        if (touching) {
            if (clearTime >= .45) contacts++;
            clearTime = 0;
        } else {
            clearTime += dt;
        }
        for (int i = 0; i < 6; i++) {
            Paddle p = paddles[i];
            p.grip.tick(dt);
            if (!p.busy) continue;
            p.move(.5 * dt);
            blade(i, p, dt);
            p.move(.5 * dt);
        }
        // Symplectic Euler for linear and angular momenta.
        vx += dt * fx / body.mass;
        vy += dt * fy / body.mass;
        vz += dt * fz / body.mass;
        lx += dt * tx;
        ly += dt * ty;
        lz += dt * tz;
        omega();
        if (obstacles != null) obstacles.resolve(this,dt);
        if(damage.enabled)damage.finishSupports();
        for(int i=0;i<6;i++)feet[i].step(this,dt,strength[i],kg[i]);
    }
    public void endStep(double dt){
        if(damage.enabled)damage.finishImpact(dt);
        double a = qw - .5 * dt * (wx * qx + wy * qy + wz * qz);
        double b = qx + .5 * dt * (wx * qw + wy * qz - wz * qy);
        double c = qy + .5 * dt * (wy * qw + wz * qx - wx * qz);
        double d = qz + .5 * dt * (wz * qw + wx * qy - wy * qx);
        double scale = 1 / Math.sqrt(a*a + b*b + c*c + d*d);
        qw = a * scale;
        qx = b * scale;
        qy = c * scale;
        qz = d * scale;
        rotation();
        // An internal shift moves the frame about the integrated centre of mass.
        damage.apply();
        x = cx + dt * vx - (r00 * body.cx + r01 * body.cy + r02 * body.cz);
        y = cy + dt * vy - (r10 * body.cx + r11 * body.cy + r12 * body.cz);
        station = river.station(x,y,station);
        river.locate(station);
        z = cz + dt * vz - (r20 * body.cx + r21 * body.cy + r22 * body.cz);
        for(Paddle p:paddles)if(p.grip.active())p.grip.follow(this,p);
    }

    /** Rigid-body keyframe at a completed tick, in world coordinates.
     * Paddle phase, contacts and crew state advance through the ordered inputs. */
    public static final int MOTION_SIZE=14;
    public double[] motion(){
        return new double[]{station,x,y,z,vx,vy,vz,qw,qx,qy,qz,lx,ly,lz};
    }
    public void restoreMotion(double[] values){
        if(values.length!=MOTION_SIZE)throw new IllegalArgumentException("Invalid motion");
        station=values[0];x=values[1];y=values[2];z=values[3];
        vx=values[4];vy=values[5];vz=values[6];
        qw=values[7];qx=values[8];qy=values[9];qz=values[10];
        lx=values[11];ly=values[12];lz=values[13];
        rotation();
        centreAndOmega();
        river.locate(station);
    }

    private void rotation() {
        r00 = 1 - 2 * (qy*qy + qz*qz);
        r01 = 2 * (qx*qy - qw*qz);
        r02 = 2 * (qx*qz + qw*qy);
        r10 = 2 * (qx*qy + qw*qz);
        r11 = 1 - 2 * (qx*qx + qz*qz);
        r12 = 2 * (qy*qz - qw*qx);
        r20 = 2 * (qx*qz - qw*qy);
        r21 = 2 * (qy*qz + qw*qx);
        r22 = 1 - 2 * (qx*qx + qy*qy);
        yaw = Math.atan2(r01, r11);
        pitch = Math.asin(Math.max(-1, Math.min(1, r21)));
        roll = Math.atan2(-r20, r22);
        across = Math.cos(yaw);
        along = Math.sin(yaw);
    }

    private void omega() {
        // omega = R I^-1 R^T L, retaining gyroscopic coupling without Euler angles.
        double a = r00 * lx + r10 * ly + r20 * lz;
        double b = r01 * lx + r11 * ly + r21 * lz;
        double c = r02 * lx + r12 * ly + r22 * lz;
        double[] j = body.inverse;
        double u = j[0] * a + j[1] * b + j[2] * c;
        double v = j[3] * a + j[4] * b + j[5] * c;
        double w = j[6] * a + j[7] * b + j[8] * c;
        wx = r00 * u + r01 * v + r02 * w;
        wy = r10 * u + r11 * v + r12 * w;
        wz = r20 * u + r21 * v + r22 * w;
    }

    /** Unilateral contact with fixed wood. Only cancel motion into the surface.
     * Water and strokes can rotate the boat around the contact and pull it free. */
    public void block(double px,double py,double pz,double nx,double ny,double depth,double dt) {
        block(px,py,pz,nx,ny,depth,dt,this);
    }
    public void block(double px,double py,double pz,double nx,double ny,double depth,double dt,Object key) {
        double x=localX(px,py,pz);
        double share=Math.max(0,Math.min(1,.5+.5*x/PONTOON_OFFSET));
        block(px,py,pz,nx,ny,depth,dt,key,share);
    }

    /** The support identity separates first impacts from sustained rubbing.
     * Share is one on a starboard float, zero on port, linear on a beam. */
    public void block(double px,double py,double pz,double nx,double ny,double depth,double dt,
                      Object support,double share) {
        if(!(dt>0))return;
        double a=px-cx,b=py-cy,c=pz-cz;
        double bias=Math.min(.45,.16*Math.max(0,depth-.002)/dt);
        double closing=damage.enabled?-pointSpeed(px,py,pz,nx,ny):0;
        double slide=closing>0?pointSpeed(px,py,pz,-ny,nx):0;
        double normal=impulse(a,b,c,nx,ny,bias,0,Double.MAX_VALUE,-1);
        if(damage.enabled){
            damage.contact(support,closing);
            if(closing>0&&normal>0){
                // Remove the separation bias from both the normal impulse
                // and its contribution to the tangential point velocity.
                double fraction=closing/(closing+bias),load=normal*fraction;
                double vt=slide+fraction*(pointSpeed(px,py,pz,-ny,nx)-slide);
                double inverse=inverseMass(-c*nx,-c*ny,a*nx+b*ny);
                double friction=Math.min(.42*load,Math.abs(vt)/inverse);
                double shear=-Math.signum(vt)*friction;
                damage.impulse(support,nx*load-ny*shear,ny*load+nx*shear,0);
                damage.hardContact(support,share);
                damage.add(.5*closing*load+friction*(Math.abs(vt)-.5*inverse*friction),share);
            }
        }
        if(normal>0)impulse(a,b,c,-ny,nx,0,-.42*normal,.42*normal,-1);
    }

    /** Report only the fixed trunks that generated a lower-hull contact. */
    public void woodContact(double ax,double ay,double az,double ar,double bx,double by,double bz,double br,
                            double nx,double ny) {
        for(FootPush p:feet)p.observe(this,ax,ay,az,ar,bx,by,bz,br,nx,ny);
    }

    double kick(int seat,double px,double py,double pz,double nx,double ny,double limit) {
        return kick(seat,px,py,pz,nx,ny,0,limit);
    }
    double kick(int seat,double px,double py,double pz,double nx,double ny,double nz,double limit) {
        return impulse(px-cx,py-cy,pz-cz,nx,ny,nz,1.20,0,limit,seat);
    }

    // Inverse contact mass = 1/m + (r x n)^T I_world^-1 (r x n).
    private double impulse(double a,double b,double c,double nx,double ny,
                           double target,double lo,double hi,int pushingSeat) {
        return impulse(a,b,c,nx,ny,0,target,lo,hi,pushingSeat);
    }
    private double impulse(double a,double b,double c,double nx,double ny,double nz,
                           double target,double lo,double hi,int pushingSeat) {
        double u=b*nz-c*ny,v=c*nx-a*nz,w=a*ny-b*nx;
        double speed=nx*vx+ny*vy+nz*vz+u*wx+v*wy+w*wz;
        double inv=inverseMass(u,v,w);
        double load=Math.min(hi,Math.max(lo,(target-speed)/inv));
        if(pushingSeat>=0)load*=effortFraction(pushingSeat,PUSH_SPEED*load);
        if(load!=0){
            vz+=load*nz/body.mass;
            transmitImpulse(nx,ny,u,v,w,load);
        }
        return load;
    }
    private double inverseMass(double u,double v,double w){
        double i=r00*u+r10*v+r20*w,j=r01*u+r11*v+r21*w,k=r02*u+r12*v+r22*w;
        double[] m=body.inverse;
        return 1/body.mass+i*(m[0]*i+m[1]*j+m[2]*k)
                +j*(m[3]*i+m[4]*j+m[5]*k)+k*(m[6]*i+m[7]*j+m[8]*k);
    }
    private void transmitImpulse(double nx,double ny,double u,double v,double w,double load){
        vx+=load*nx/body.mass; vy+=load*ny/body.mass;
        lx+=load*u; ly+=load*v; lz+=load*w;
        omega();
    }
    double pointSpeed(double x,double y,double z,double nx,double ny){
        return nx*vx+ny*vy+(z-cz)*(nx*wy-ny*wx)+((x-cx)*ny-(y-cy)*nx)*wz;
    }
    // Split position correction. endStep integrates from the cached mass centre.
    void translate(double dx,double dy){
        x+=dx;y+=dy;cx+=dx;cy+=dy;
    }
    double pairImpulse(Boat other,boolean fixed,boolean fixedOther,
                       double px,double py,double pz,double nx,double ny,double target,double lo,double hi){
        double u=-(pz-cz)*ny,v=(pz-cz)*nx,w=(px-cx)*ny-(py-cy)*nx;
        double i=-(pz-other.cz)*ny,j=(pz-other.cz)*nx,k=(px-other.cx)*ny-(py-other.cy)*nx;
        double speed=(fixed?0:nx*vx+ny*vy+u*wx+v*wy+w*wz)
                   -(fixedOther?0:nx*other.vx+ny*other.vy+i*other.wx+j*other.wy+k*other.wz);
        double inv=(fixed?0:inverseMass(u,v,w))+(fixedOther?0:other.inverseMass(i,j,k));
        double load=Math.min(hi,Math.max(lo,(target-speed)/inv));
        if(!fixed)transmitImpulse(nx,ny,u,v,w,load);
        if(!fixedOther)other.transmitImpulse(nx,ny,i,j,k,-load);
        return load;
    }

    private void apply(double px, double py, double pz, double a, double b, double c) {
        fx += a;
        fy += b;
        fz += c;
        tx += (py - cy) * c - (pz - cz) * b;
        ty += (pz - cz) * a - (px - cx) * c;
        tz += (px - cx) * b - (py - cy) * a;
    }

    private static double radius(double b) {
        double taper = Math.max(0, (Math.abs(b) - 1.8) / .6);
        return PONTOON_RADIUS * Math.sqrt(1 - taper * taper);
    }

    private void pontoon(int tube,double s,double cs,double sn,double dt) {
        double a=damage.offset(tube,s),b=damage.along(tube,s);
        double px = worldX(a, b, .14), py = worldY(a, b, .14), pz = worldZ(a, b, .14);
        double radius = radius(s);
        double u = vx + wy * (pz - cz) - wz * (py - cy);
        double v = vy + wz * (px - cx) - wx * (pz - cz);
        double w = vz + wx * (py - cy) - wy * (px - cx);

        double stationHere = river.station(px,py,station);
        double lateralHere = river instanceof GeoRiver
                ? ((GeoRiver) river).pontoonOffset(px,py,stationHere,station)
                : river.offset(px,py,stationHere);
        double left = river.left(stationHere), right = river.right(stationHere);
        double wallClearance = Double.MAX_VALUE;
        if (lateralHere < left + 1 || lateralHere > right - 1) {
            boolean port = lateralHere < left + 1;
            double gap = port ? lateralHere - left : right - lateralHere;
            double slope = port ? river.left(stationHere+.5) - river.left(stationHere-.5)
                                : river.right(stationHere+.5) - river.right(stationHere-.5);
            IletInlet inlet=river instanceof GeoRiver?((GeoRiver)river).inlet:null;
            if(port&&inlet!=null&&Math.abs(stationHere+river.origin()-GeoRiver.MOUTH)<135){
                double inset=inlet.inset(px,py);
                if(inset>gap){gap=inset;slope=0;}
            }
            double angle = river instanceof GeoRiver ? river.direction(stationHere) : 0;
            wallClearance = bank(tube, dt, px, py, pz, gap, slope, port ? 1 : -1, radius, u, v, angle);
        }
        // A dry Ilet island can support the tube above the water plane.
        // Do not feed negative water depths to the submerged segment formula.
        if(river instanceof GeoRiver&&((GeoRiver)river).onIlet(stationHere)){
            double ground=-((GeoRiver)river).signedDepth(px,py);
            if(ground>0){
                if(pz-radius<ground){
                    water.timber=false;
                    bed(tube,dt,px,py,pz-radius,u-wy*radius,v+wx*radius,w,-ground);
                }
                return;
            }
        }
        if (pz >= radius) return;
        double level = Math.max(-radius, pz);
        double halfChord = Math.sqrt(Math.max(0, radius * radius - level * level));
        double area = radius * radius * Math.acos(level / radius) - level * halfChord;
        double wetHeight = radius - level;
        sample(px,py,stationHere);
        double depth = water.depth;
        if (pz + depth < radius) {
            // Subtract the part of the circular segment buried in sand.
            double bottom = Math.max(-radius, pz + depth);
            double buried = radius * radius * Math.acos(bottom / radius)
                    - bottom * Math.sqrt(Math.max(0, radius * radius - bottom * bottom));
            area = Math.max(0, area - buried);
            wetHeight = bottom - level;
            halfChord *= wetHeight / (radius - level);
            bed(tube, dt, px, py, pz - radius, u - wy * radius, v + wx * radius, w, depth);
            if (wetHeight <= 0) return;
        }
        double buoyancy = RHO * G * area * DL;
        double vertical = buoyancy - RHO * (1 + .4 * Math.abs(w)) * 2 * halfChord * DL * w;

        // Anisotropic water drag per slice, using local current and rigid point velocity.
        double du = water.u - u, dv = water.v - v;
        double side = cs * du - sn * dv;
        double bow = sn * du + cs * dv;
        double lateral = RHO * wetHeight * DL * side * (.10 + .55 * Math.abs(side));
        double longitudinal = RHO * area * DL / 4.8 * bow * (.14 + .52 * Math.abs(bow));
        // Reduced bypass under the keel or beside the tube. Bounded local
        // pressure drag, vanishing at one draft / one radius of free space.
        double bottomClearance = depth - (radius - level);
        double free = Math.min(bottomClearance / wetHeight, wallClearance / radius);
        double confined = 1 - Math.max(0, Math.min(1, free));
        longitudinal *= 1 + 2 * confined * confined;
        apply(px, py, pz, cs * lateral + sn * longitudinal,
                cs * longitudinal - sn * lateral, vertical);
    }

    // Use the wood's own normal on a submerged beam. Else sample the
    // sand slope and bound it at the repose angle to avoid a second wall.
    private static final Object BED=new Object(),TIMBER=new Object(),LEFT=new Object(),RIGHT=new Object();
    private void bed(int tube,double dt,double px, double py, double pz, double u, double v, double w, double depth) {
        double dx = water.timber?water.slopeX:(bedDepth(px + .25, py) - bedDepth(px - .25, py)) * 2;
        double dy = water.timber?water.slopeY:(bedDepth(px, py + .25) - bedDepth(px, py - .25)) * 2;
        double scale = Math.max(1, Math.sqrt(dx*dx + dy*dy) / (water.timber?1.4:.65));
        double inv = 1 / Math.sqrt(dx*dx + dy*dy + scale*scale);
        double nx = dx * inv, ny = dy * inv, nz = scale * inv;
        double speed = nx * u + ny * v + nz * w;
        // Spring and damping per metre of float, no adhesion on release.
        double support = DL * (50000 * (-pz - depth) * nz - 2500 * speed);
        if (support <= 0) return;
        grounded = true;
        if(water.timber){
            timberLoad+=support*nz;
            // The hull may be resting on a drowned crest with no side impact.
            // Only the loaded tube and nearby seats can use this support.
            if(water.timberSource instanceof Timber){
                double along=localY(px,py,pz);
                for(int i=tube;i<6;i+=2)if(Math.abs(along-seatY(i))<.94)
                    ((Timber)water.timberSource).foothold(this,feet[i]);
            }
        }
        double a = u - nx * speed, b = v - ny * speed, c = w - nz * speed;
        double friction = -.32 * support / (.06 + Math.sqrt(a*a + b*b + c*c));
        if(damage.enabled&&dt>0){
            double closing=Math.max(0,-speed);
            double work=dt*(2500*DL*closing*closing-friction*(a*a+b*b+c*c));
            Object key=water.timber?(water.timberSource!=null?water.timberSource:TIMBER):BED;
            if(water.timber)damage.timber(key,tube,closing,work);
            else{
                damage.contact(BED,closing);
                damage.add(work,tube);
            }
            if(closing>0)damage.impulse(key,dt*(nx*support+a*friction),
                    dt*(ny*support+b*friction),dt*(nz*support+c*friction));
        }
        apply(px, py, pz, nx * support + a * friction,
                ny * support + b * friction, nz * support + c * friction);
    }

    private double bedDepth(double px,double py){
        if(river instanceof GeoRiver&&((GeoRiver)river).onIlet(station))
            return ((GeoRiver)river).signedDepth(px,py);
        return river.depth(px,py);
    }

    private double bank(int tube,double dt,double px, double py, double pz, double gap, double slope, int side,
                        double radius, double u, double v, double angle) {
        double inv = 1 / Math.sqrt(1 + slope * slope);
        double penetration = radius - gap * inv;
        if (penetration <= 0) return -penetration;
        touching = true;
        double nx = side * inv * (Math.cos(angle) - slope * Math.sin(angle));
        double ny = side * inv * (-Math.sin(angle) - slope * Math.cos(angle));
        double normal = Math.max(0, 15000 * penetration - 1500 * (nx * u + ny * v));
        // Sliding velocity and force arm belong at the wet rim touching
        // the bank. Only the loaded side rubs, and it can break free.
        double sliding = nx * v - ny * u - wz * radius;
        double tangent = -.55 * normal * sliding / (.08 + Math.abs(sliding));
        if(damage.enabled&&normal>0&&dt>0){
            double closing=Math.max(0,-(nx*u+ny*v));
            Object key=side>0?LEFT:RIGHT;
            damage.contact(key,closing);
            if(closing>0)damage.impulse(key,dt*(nx*normal-ny*tangent),dt*(ny*normal+nx*tangent),0);
            damage.add(dt*(1500*closing*closing-tangent*sliding),tube);
        }
        apply(px - nx * radius, py - ny * radius, pz,
                nx * normal - ny * tangent, ny * normal + nx * tangent, 0);
        return 0;
    }

    /** Reused per seat. Position in world metres, current and slip in m/s.
     * Slip is water minus blade velocity, i.e. the direction of the trailing wake.
     * (nx,ny) is the unit normal to the working blade face. */
    public static final class BladeFlow {
        public double x,y,z,wet,u,v,slipX,slipY,nx,ny;
        private double driveSpeed;
    }
    public BladeFlow bladeFlow(int i){
        centreAndOmega();
        return bladeFlow(paddles[i],flows[i]);
    }
    private BladeFlow bladeFlow(Paddle p,BladeFlow f){
        f.x=worldX(p.x,p.y,p.z);
        f.y=worldY(p.x,p.y,p.z);
        f.z=worldZ(p.x,p.y,p.z);
        sample(f.x,f.y,station);
        f.u=water.u;f.v=water.v;
        double du = r00 * p.dx + r01 * p.dy, dv = r10 * p.dx + r11 * p.dy;
        f.driveSpeed=Math.sqrt(du*du+dv*dv);
        if(f.driveSpeed>=1e-8){
            f.nx=du/f.driveSpeed;f.ny=dv/f.driveSpeed;
        }else if(p.turn==1){
            f.nx=across;f.ny=-along;
        }else if(p.turn==0){
            f.nx=along;f.ny=across;
        }else{
            double a=yaw+p.turn*Math.PI*.5;
            f.nx=Math.sin(a);f.ny=Math.cos(a);
        }
        f.slipX=f.u-(vx+wy*(f.z-cz)-wz*(f.y-cy)+du);
        f.slipY=f.v-(vy+wz*(f.x-cx)-wx*(f.z-cz)+dv);
        // Only the intersection of the 22 cm blade and the water column grips water.
        double wet=Math.min(1,(.11-f.z)/.22)-Math.max(0,.11-f.z-water.depth)/.22;
        f.wet=p.bracing()||f.driveSpeed>=1e-8?Math.max(0,wet):0;
        if(p.grip.active()){
            if(p.grip.branch())f.wet=0;
            if(p.grip.holding()){f.slipX=f.u;f.slipY=f.v;}
        }
        return f;
    }

    private void blade(int i, Paddle p, double dt) {
        if (dt <= 0) return;
        if(p.grip.active()){
            p.grip.step(this,p,dt,strength[i]);
            return;
        }
        if (!p.bracing() && p.dx == 0 && p.dy == 0) return;
        BladeFlow f=bladeFlow(p,flows[i]);
        double wet=f.wet;
        if(wet<=0)return;
        double relative=f.slipX*f.nx+f.slipY*f.ny;
        // Only the part of slip generated by the paddler's own motion
        // gets the working-stroke reduction. A held blade, or the excess
        // slip when back-paddling against a moving hull, uses its full face.
        // Blend C_D*A by speed shares, keeping a single signed water load.
        double slip = Math.abs(relative);
        double drive = Math.min(f.driveSpeed, Math.max(0, -relative));
        double brake = slip - drive;
        // Rudder flat-plate approximation: Cn = Cd * sin(incidence).
        // Through-speed increases lateral grip, straight travel adds no yaw.
        // At zero through-speed this reduces to pure cross-flow drag.
        if(p.turn==1)brake=Math.sqrt(f.slipX*f.slipX+f.slipY*f.slipY);
        double resistance = DRIVE_CDA * drive / (1 + slip / (2.4 * strength[i]))
                          + FACE_CD * FACE_AREA * brake;
        // Accelerating newly entrained water gives a finite impulse only
        // during the commanded drop. A stationary hold cannot repeat it.
        double entry = ENTRY_MASS * p.newImmersion(wet) / dt;
        double effort = technique[i] * relative * (.5 * RHO * wet * resistance + entry);
        double limit = 335 * strength[i] * wet;
        double force = Math.max(-limit, Math.min(limit, effort));
        // The drive direction is the blade normal. Water accelerating a
        // moving blade costs no positive work and cannot recharge the seat.
        double power = p.bracing() ? HOLD_SPEED * Math.abs(force) : Math.max(0, -force * f.driveSpeed);
        force *= effortFraction(i, power * dt);
        apply(f.x, f.y, f.z, f.nx * force, f.ny * force, 0);
    }

    boolean timberAt(double px,double py,double s){
        if(surface==null)return false;
        sample(px,py,s);
        return water.timber;
    }

    // Elastic grip of a fixed support. The arm damper senses the velocity
    // of the point on the moving frame, including heel and yaw.
    double gripForce(int seat,double px,double py,double pz,double sx,double sy,double sz,double limit,double dt){
        double u=vx+wy*(sz-cz)-wz*(sy-cy),v=vy+wz*(sx-cx)-wx*(sz-cz);
        double a=1550*(px-sx)-630*u,b=1550*(py-sy)-630*v;
        double force=Math.sqrt(a*a+b*b);
        double scale=force>limit?limit/force:1;
        scale*=effortFraction(seat,HOLD_SPEED*Math.min(force,limit)*dt);
        apply(px,py,pz,a*scale,b*scale,0);
        return force;
    }

    public void snapshot(Snapshot s,Object[] supports){
        contacts=s.i(contacts);
        station=s.d(station); x=s.d(x); y=s.d(y); z=s.d(z); vx=s.d(vx); vy=s.d(vy); vz=s.d(vz);
        yaw=s.d(yaw); pitch=s.d(pitch); roll=s.d(roll); qw=s.d(qw); qx=s.d(qx); qy=s.d(qy);
        qz=s.d(qz); r00=s.d(r00); r01=s.d(r01); r02=s.d(r02); r10=s.d(r10); r11=s.d(r11);
        r12=s.d(r12); r20=s.d(r20); r21=s.d(r21); r22=s.d(r22); lx=s.d(lx); ly=s.d(ly); lz=s.d(lz);
        wx=s.d(wx); wy=s.d(wy); wz=s.d(wz); cx=s.d(cx); cy=s.d(cy); cz=s.d(cz);
        clearTime=s.d(clearTime); pushOff=s.d(pushOff);
        touching=s.b(touching); grounded=s.b(grounded);
        s.doubles(work); s.doubles(remaining);
        for(int j=0;j<6;j++){paddles[j].snapshot(s);feet[j].snapshot(s);}
        supports[0]=BED;supports[1]=TIMBER;supports[2]=LEFT;supports[3]=RIGHT;
        damage.snapshot(s,supports);
        if(s.reading){
            timberLoad=0; // Transient display value, recalculated by bed().
            // The next pontoon solve uses the cached horizontal axes before
            // endStep has a chance to update the rotation again.
            across=Math.cos(yaw);along=Math.sin(yaw);
            river.locate(station);
        }
    }
}
