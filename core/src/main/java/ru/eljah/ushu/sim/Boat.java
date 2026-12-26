package ru.eljah.ushu.sim;

/**
 * Six-degree-of-freedom twin hull. Local axes right / bow / up. Position is
 * the frame origin. Linear velocity is that of the centre of mass.
 * Angles are radians. Positive yaw points right, positive pitch raises the bow,
 * positive roll lowers the starboard pontoon. Pass elapsed time in seconds.
 */
public final class Boat {
    private static final double G = 9.81, RHO = 1000;
    private static final int SLICES = 12;
    private static final double DL = 4.8 / SLICES;
    private final Flow river;
    private final Inertia body = new Inertia();
    private final double[] kg = new double[6], strength = new double[6], technique = new double[6];
    private final Paddle[] paddles = new Paddle[6];

    public double station, x, y, z, vx, vy, vz, yaw, pitch, roll;
    public int contacts;

    // Unit quaternion and its body-to-world rotation. Angular momentum in world axes.
    private double qw, qx, qy, qz;
    private double r00, r01, r02, r10, r11, r12, r20, r21, r22;
    private double lx, ly, lz, wx, wy, wz;
    private double cx, cy, cz, fx, fy, fz, tx, ty, tz;
    private double across, along;
    private double clearTime;
    private boolean touching;

    public Boat(Flow river) {
        this.river = river;
        for (int i = 0; i < 6; i++) {
            kg[i] = 72;
            strength[i] = technique[i] = 1;
            paddles[i] = new Paddle(i);
        }
        body.rebuild(kg);
        reset();
    }

    public static double seatX(int seat) { return (seat & 1) == 0 ? -.89 : .89; }
    public static double seatY(int seat) { return (1 - seat / 2) * 1.35; }

    public void setCrew(int seat, double weightKg, double power, double skill) {
        if (!(weightKg > 0 && power > 0 && skill > 0)) throw new IllegalArgumentException("Crew values must be positive");
        kg[seat] = weightKg;
        strength[seat] = power;
        technique[seat] = skill;
        body.rebuild(kg);
    }

    public double mass() { return body.mass; }
    public double inertia(int row, int col) { return body.i[row * 3 + col]; }

    public double worldX(double a, double b, double c) { return x + r00 * a + r01 * b + r02 * c; }
    public double worldY(double a, double b, double c) { return y + r10 * a + r11 * b + r12 * c; }
    public double worldZ(double a, double b, double c) { return z + r20 * a + r21 * b + r22 * c; }
    public double bladeX(int i) { return paddles[i].x; }
    public double bladeY(int i) { return paddles[i].y; }
    public double bladeZ(int i) { return paddles[i].z; }
    public boolean busy(int i) { return paddles[i].busy; }
    public boolean stroke(int i, boolean reverse) { return paddles[i].start(reverse); }

    /** Offset from the seat in metres, positive outboard and forward respectively. */
    public boolean stroke(int i, double[] outward, double[] forward, int count, double duration) {
        return paddles[i].start(outward, forward, count, duration);
    }

    /** Preview the same blade paths on the outfitting screen, with the hull at rest. */
    public void rehearse(double seconds){
        for(Paddle blade:paddles) blade.move(seconds);
    }

    /** Rewind a preview without moving the hull or resetting the river. */
    public void restPaddles(){
        for(Paddle p:paddles) p.rest();
    }

    public void reset() {
        contacts = 0;
        station = 0;
        x = river.east(river.center(0),0);
        y = river.north(river.center(0),0);
        rescue();
    }

    /** Re-launch along the local tangent. Keep the bank collision counter. */
    public void rescue() {
        station = Math.min(River.LENGTH, Math.max(0, river.station(x,y,station)));
        river.locate(station);
        x = river.east(river.center(station),station);
        y = river.north(river.center(station),station);
        z = 0;
        vx = river.vx(x, y);
        vy = river.vy(x, y);
        vz = lx = ly = lz = 0;
        double angle = -.5 * river.direction(station);
        qw = Math.cos(angle);
        qx = qy = 0;
        qz = Math.sin(angle);
        rotation();
        clearTime = 1;
        touching = false;
        restPaddles();
    }

    public void step(double seconds) {
        if (!(seconds > 0)) return;
        int n = (int)Math.ceil(seconds * 120);
        double dt = seconds / n;
        for (int i = 0; i < n; i++) integrate(dt);
    }

    private void integrate(double dt) {
        cx = worldX(body.cx, body.cy, body.cz);
        cy = worldY(body.cx, body.cy, body.cz);
        cz = worldZ(body.cx, body.cy, body.cz);
        omega();
        fx = fy = tx = ty = tz = 0;
        fz = -G * body.mass;
        touching = false;
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < SLICES; i++) pontoon(side * .89, (i - (SLICES - 1) * .5) * DL);
        }
        if (touching) {
            if (clearTime >= .45) contacts++;
            clearTime = 0;
        } else {
            clearTime += dt;
        }
        for (int i = 0; i < 6; i++) {
            Paddle p = paddles[i];
            if (!p.busy) continue;
            p.move(.5 * dt);
            blade(i, p);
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
        x = cx + dt * vx - (r00 * body.cx + r01 * body.cy + r02 * body.cz);
        y = cy + dt * vy - (r10 * body.cx + r11 * body.cy + r12 * body.cz);
        station = river.station(x,y,station);
        river.locate(station);
        z = cz + dt * vz - (r20 * body.cx + r21 * body.cy + r22 * body.cz);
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

    private void apply(double px, double py, double pz, double a, double b, double c) {
        fx += a;
        fy += b;
        fz += c;
        tx += (py - cy) * c - (pz - cz) * b;
        ty += (pz - cz) * a - (px - cx) * c;
        tz += (px - cx) * b - (py - cy) * a;
    }

    private void pontoon(double a, double b) {
        double px = worldX(a, b, .14), py = worldY(a, b, .14), pz = worldZ(a, b, .14);
        double taper = Math.max(0, (Math.abs(b) - 1.8) / .6);
        double radius = .31 * Math.sqrt(1 - taper * taper);
        double u = vx + wy * (pz - cz) - wz * (py - cy);
        double v = vy + wz * (px - cx) - wx * (pz - cz);
        double w = vz + wx * (py - cy) - wy * (px - cx);

        double stationHere = river.station(px,py,station);
        double lateralHere = river.offset(px,py,stationHere);
        double left = river.left(stationHere), right = river.right(stationHere);
        if (lateralHere < left + 1 || lateralHere > right - 1) {
            boolean port = lateralHere < left + 1;
            double gap = port ? lateralHere - left : right - lateralHere;
            double slope = port ? river.left(stationHere+.5) - river.left(stationHere-.5)
                                : river.right(stationHere+.5) - river.right(stationHere-.5);
            double angle = river instanceof GeoRiver ? river.direction(stationHere) : 0;
            bank(px, py, pz, gap, slope, port ? 1 : -1, radius, u, v, angle);
        }
        if (pz >= radius) return;
        double level = Math.max(-radius, pz);
        double halfChord = Math.sqrt(Math.max(0, radius * radius - level * level));
        double area = radius * radius * Math.acos(level / radius) - level * halfChord;
        double buoyancy = RHO * G * area * DL;
        double vertical = buoyancy - RHO * (1 + .4 * Math.abs(w)) * 2 * halfChord * DL * w;

        // Anisotropic water drag per slice, using local current and rigid point velocity.
        double du = river.vx(px, py) - u, dv = river.vy(px, py) - v;
        double side = across * du - along * dv;
        double bow = along * du + across * dv;
        double lateral = RHO * (radius - level) * DL * side * (.10 + .55 * Math.abs(side));
        double longitudinal = RHO * area * DL / 4.8 * bow * (.14 + .52 * Math.abs(bow));
        apply(px, py, pz, across * lateral + along * longitudinal,
                across * longitudinal - along * lateral, vertical);
    }

    private void bank(double px, double py, double pz, double gap, double slope, int side,
                      double radius, double u, double v, double angle) {
        double inv = 1 / Math.sqrt(1 + slope * slope);
        double penetration = radius - gap * inv;
        if (penetration <= 0) return;
        touching = true;
        double nx = side * inv * (Math.cos(angle) - slope * Math.sin(angle));
        double ny = side * inv * (-Math.sin(angle) - slope * Math.cos(angle));
        double normal = Math.max(0, 12000 * penetration - 900 * (nx * u + ny * v));
        double sliding = nx * v - ny * u;
        double tangent = -.26 * normal * sliding / (.18 + Math.abs(sliding));
        apply(px, py, pz, nx * normal - ny * tangent, ny * normal + nx * tangent, 0);
    }

    private void blade(int i, Paddle p) {
        if (p.dx == 0 && p.dy == 0) return;
        double px = worldX(p.x, p.y, p.z), py = worldY(p.x, p.y, p.z), pz = worldZ(p.x, p.y, p.z);
        double wet = Math.max(0, Math.min(1, (.11 - pz) / .22));
        if (wet == 0 || river.depth(px, py) == 0) return;
        double du = r00 * p.dx + r01 * p.dy, dv = r10 * p.dx + r11 * p.dy;
        double speed = Math.sqrt(du*du + dv*dv);
        if (speed < 1e-8) return;
        double nx = du / speed, ny = dv / speed;
        double u = vx + wy * (pz - cz) - wz * (py - cy) + du;
        double v = vy + wz * (px - cx) - wx * (pz - cz) + dv;
        double relative = (river.vx(px, py) - u) * nx + (river.vy(px, py) - v) * ny;
        // Paddler gives under high load. Effective area decreases with slip.
        double drag = .5 * RHO * 1.25 * .05 * wet * technique[i] * relative * Math.abs(relative);
        double effort = drag / (1 + Math.abs(relative) / (2.4 * strength[i]));
        double limit = 335 * strength[i] * wet;
        double force = Math.max(-limit, Math.min(limit, effort));
        apply(px, py, pz, nx * force, ny * force, 0);
    }
}
