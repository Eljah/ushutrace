package ru.eljah.ushu.sim;

/** Full body-frame mass tensor about the centre of mass, and its inverse. */
final class Inertia {
    double mass, cx, cy, cz;
    final double[] i = new double[9];
    final double[] inverse = new double[9];

    void rebuild(double[] crew,boolean touring) {
        mass = cx = cy = cz = 0;
        for (int j = 0; j < 9; j++) i[j] = 0;
        // Two thin shells, axis along the boat.
        double r2 = Boat.PONTOON_RADIUS * Boat.PONTOON_RADIUS;
        double cross = 4.8 * 4.8 / 12 + .5 * r2;
        for (int side = -1; side <= 1; side += 2) {
            add(32, side * Boat.PONTOON_OFFSET, 0, .14, cross, r2, cross);
        }
        box(52, 0, 0, .28, 1.9, 3.6, .2);
        if(touring)for(int k=0;k<LoadPlan.count();k++){
            LoadPlan.Item item=LoadPlan.item(k);
            box(item.kg,item.x,item.y,item.z,item.w,item.length,item.height);
        }
        double riderZ=.79+(touring?LoadPlan.SEAT_RISE:0);
        for (int k = 0; k < 6; k++) {
            box(crew[k], Boat.seatX(k), Boat.seatY(k), riderZ, .48, .58, .92);
        }
        cx /= mass;
        cy /= mass;
        cz /= mass;
        // Shift the sum from the frame origin to the common centre.
        shift(-mass, cx, cy, cz);
        i[3] = i[1];
        i[6] = i[2];
        i[7] = i[5];

        double a = i[0], b = i[1], c = i[2], d = i[4], e = i[5], f = i[8];
        double adj00 = d * f - e * e, adj01 = c * e - b * f, adj02 = b * e - c * d;
        double det = a * adj00 + b * adj01 + c * adj02;
        inverse[0] = adj00 / det;
        inverse[1] = inverse[3] = adj01 / det;
        inverse[2] = inverse[6] = adj02 / det;
        inverse[4] = (a * f - c * c) / det;
        inverse[5] = inverse[7] = (c * b - a * e) / det;
        inverse[8] = (a * d - b * b) / det;
    }

    private void box(double m, double x, double y, double z, double w, double l, double h) {
        add(m, x, y, z, (l*l + h*h)/12, (w*w + h*h)/12, (w*w + l*l)/12);
    }

    private void add(double m, double x, double y, double z, double xx, double yy, double zz) {
        mass += m;
        cx += m * x;
        cy += m * y;
        cz += m * z;
        i[0] += m * xx;
        i[4] += m * yy;
        i[8] += m * zz;
        shift(m, x, y, z);
    }

    private void shift(double m, double x, double y, double z) {
        i[0] += m * (y*y + z*z);
        i[4] += m * (x*x + z*z);
        i[8] += m * (x*x + y*y);
        i[1] -= m * x * y;
        i[2] -= m * x * z;
        i[5] -= m * y * z;
    }
}
