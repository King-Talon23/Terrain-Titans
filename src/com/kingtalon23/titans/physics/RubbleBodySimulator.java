package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class RubbleBodySimulator {
    static final double G = 54, DT = 1 / 30.0;
    private static final int SUB = 8, ITER = 5;
    private static final double H = DT / SUB, TOP_SPEED = 68, FRICTION = 0.65;
    static final double LONG = 1.5;

    public interface Solid {
        boolean at(int x, int y, int z);
    }

    public static final class Body {
        final String name;
        final int n;
        private final int x0, y0, z0, nx, ny, nz;
        private final int[] cell;
        private final byte[] deep;
        public final Vector3d com = new Vector3d();
        private final double[][] pts;
        final Vector3d[] volumeSamples;
        public double submerged;
        private final Matrix3d inv = new Matrix3d(), invW = new Matrix3d();
        final double radius, length, width;
        final Vector3d axis = new Vector3d();
        public final Vector3d x = new Vector3d(), v = new Vector3d(), w = new Vector3d();
        public final Quaterniond q = new Quaterniond();
        final Vector3d push = new Vector3d(1, 0, 0);
        private double standing;
        public int quiet;
        public boolean touching;
        private int loose;
        public double hit, collision;
        String hitOther;
        double landed;
        final Vector3d hitAt = new Vector3d();
        public double[] support;

        public Body(String name, List<int[]> cells, double scale) {
            this(name, cells, scale, null);
        }

        public final double mass;

        public Body(String name, List<int[]> cells, double scale, double[] masses) {
            this.name = name;
            n = cells.size();
            int[] a = {1 << 30, 1 << 30, 1 << 30}, b = {-1 << 30, -1 << 30, -1 << 30};
            double totalMass = 0;
            for (int i = 0; i < n; i++) {
                int[] c = cells.get(i);
                double weight = masses == null ? 1 : masses[i];
                totalMass += weight;
                for (int dim = 0; dim < 3; dim++) {
                    a[dim] = Math.min(a[dim], c[dim]);
                    b[dim] = Math.max(b[dim], c[dim]);
                }
                com.add(weight * (c[0] + 0.5), weight * (c[1] + 0.5), weight * (c[2] + 0.5));
            }
            mass = totalMass;
            com.div(mass);
            int sampleCount = masses == null ? 0 : Math.min(48, n);
            volumeSamples = new Vector3d[sampleCount];
            for (int i = 0; i < sampleCount; i++) {
                int[] sample = cells.get((int) ((i + 0.5) * n / sampleCount));
                volumeSamples[i] =
                        new Vector3d(sample[0] + 0.5, sample[1] + 0.5, sample[2] + 0.5).sub(com);
            }
            x0 = a[0] - 1;
            y0 = a[1] - 1;
            z0 = a[2] - 1;
            nx = b[0] - a[0] + 3;
            ny = b[1] - a[1] + 3;
            nz = b[2] - a[2] + 3;
            cell = new int[nx * ny * nz];
            deep = new byte[cell.length];
            double xx = 0, yy = 0, zz = 0, xy = 0, xz = 0, yz = 0, far = 0;
            for (int i = 0; i < n; i++) {
                int[] c = cells.get(i);
                cell[at(c[0], c[1], c[2])] = i + 1;
                double p = c[0] + 0.5 - com.x, r = c[1] + 0.5 - com.y, s = c[2] + 0.5 - com.z;
                double weight = masses == null ? 1 : masses[i];
                xx += weight * (p * p + 1 / 12.0);
                yy += weight * (r * r + 1 / 12.0);
                zz += weight * (s * s + 1 / 12.0);
                xy += weight * p * r;
                xz += weight * p * s;
                yz += weight * r * s;
                far = Math.max(far, p * p + r * r + s * s);
            }
            radius = Math.sqrt(far) + 0.9;
            new Matrix3d(yy + zz, -xy, -xz, -xy, xx + zz, -yz, -xz, -yz, xx + yy).invert(inv);
            int[] d = new int[cell.length];
            int px = 1, pz = nx, py = nx * nz;
            for (int i = 0; i < d.length; i++)
                d[i] = cell[i] == 0 ? 0 : 1 + Math.min(d[i - px], Math.min(d[i - pz], d[i - py]));
            for (int i = d.length - 1; i >= 0; i--)
                if (cell[i] != 0)
                    d[i] = Math.min(d[i], 1 + Math.min(d[i + px], Math.min(d[i + pz], d[i + py])));
            for (int i = 0; i < d.length; i++) deep[i] = (byte) Math.min(100, d[i]);
            Vector3d e1 = main(xx, yy, zz, xy, xz, yz, null), e2 = main(xx, yy, zz, xy, xz, yz, e1);
            axis.set(e1);
            double lo = 1e9, hi = -1e9, lo2 = 1e9, hi2 = -1e9;
            List<double[]> skin = new ArrayList<>();
            for (int[] c : cells) {
                double p = c[0] + 0.5 - com.x,
                        r = c[1] + 0.5 - com.y,
                        s = c[2] + 0.5 - com.z,
                        m = p * e1.x + r * e1.y + s * e1.z,
                        o = p * e2.x + r * e2.y + s * e2.z;
                lo = Math.min(lo, m);
                hi = Math.max(hi, m);
                lo2 = Math.min(lo2, o);
                hi2 = Math.max(hi2, o);
                if (deep[at(c[0], c[1], c[2])] == 1) skin.add(new double[] {p, r, s});
            }
            length = hi - lo + 1;
            width = hi2 - lo2 + 1;
            pts = spread(skin, (int) KinematicRig.clamp(70 * scale, 60, 150));
        }

        private int at(int x, int y, int z) {
            return ((y - y0) * nz + z - z0) * nx + x - x0;
        }

        int gridX0() {
            return x0;
        }

        int gridY0() {
            return y0;
        }

        int gridZ0() {
            return z0;
        }

        int gridNx() {
            return nx;
        }

        int gridNy() {
            return ny;
        }

        int gridNz() {
            return nz;
        }

        int[] gridCells() {
            return cell;
        }

        public double[][] skinPoints() {
            return pts;
        }

        private static Vector3d main(
                double xx, double yy, double zz, double xy, double xz, double yz, Vector3d not) {
            Vector3d v = not == null ? new Vector3d(0.31, 1, 0.47) : new Vector3d(0.9, -0.3, 0.6);
            for (int i = 0; i < 60; i++) {
                if (not != null) v.sub(new Vector3d(not).mul(v.dot(not)));
                v.set(
                        xx * v.x + xy * v.y + xz * v.z,
                        xy * v.x + yy * v.y + yz * v.z,
                        xz * v.x + yz * v.y + zz * v.z);
                if (v.lengthSquared() < 1e-12) v.set(1, 0, 0);
                v.normalize();
            }
            if (not != null) v.sub(new Vector3d(not).mul(v.dot(not))).normalize();
            return v;
        }

        public static double[][] spread(List<double[]> skin, int most) {
            List<double[]> out = new ArrayList<>();
            double[] near = new double[skin.size()];
            Arrays.fill(near, 1e18);
            for (int i = 0; i < Math.min(most, skin.size()); i++) {
                int best = -1;
                if (i < 26) {
                    int k = i < 13 ? i : i + 1;
                    double a = k % 3 - 1, b = k / 3 % 3 - 1, c = k / 9 - 1, top = -1e18;
                    for (int j = 0; j < near.length; j++) {
                        double[] p = skin.get(j);
                        double s = p[0] * a + p[1] * b + p[2] * c;
                        if (s > top) {
                            top = s;
                            best = j;
                        }
                    }
                } else
                    for (int j = 0; j < near.length; j++)
                        if (best < 0 || near[j] > near[best]) best = j;
                if (near[best] <= 0) continue;
                double[] p = skin.get(best);
                out.add(p);
                for (int j = 0; j < near.length; j++) {
                    double[] o = skin.get(j);
                    near[j] =
                            Math.min(
                                    near[j],
                                    (o[0] - p[0]) * (o[0] - p[0])
                                            + (o[1] - p[1]) * (o[1] - p[1])
                                            + (o[2] - p[2]) * (o[2] - p[2]));
                }
            }
            return out.toArray(new double[0][]);
        }

        public void place(Vector3d pivot, Vector3d pos, Quaterniond rot) {
            q.set(rot).normalize();
            x.set(com).sub(pivot);
            q.transform(x).add(pos);
            turn();
        }

        Vector3d world(Vector3d own) {
            return q.transform(new Vector3d(own).sub(com)).add(x);
        }

        private void turn() {
            Matrix3d r = new Matrix3d().rotation(q);
            invW.set(r).mul(inv).mul(r.transpose(new Matrix3d()));
        }

        double rise() {
            return Math.toDegrees(
                    Math.asin(Math.min(1, Math.abs(q.transform(new Vector3d(axis)).y))));
        }

        boolean isLong() {
            return length > LONG * width;
        }

        private void shove(Vector3d at, Vector3d j, double sign) {
            v.fma(sign / mass, j);
            double a = at.y * j.z - at.z * j.y,
                    b = at.z * j.x - at.x * j.z,
                    c = at.x * j.y - at.y * j.x;
            w.add(
                    sign * (invW.m00 * a + invW.m10 * b + invW.m20 * c),
                    sign * (invW.m01 * a + invW.m11 * b + invW.m21 * c),
                    sign * (invW.m02 * a + invW.m12 * b + invW.m22 * c));
        }

        private double give(Vector3d at, Vector3d d) {
            double a = at.y * d.z - at.z * d.y,
                    b = at.z * d.x - at.x * d.z,
                    c = at.x * d.y - at.y * d.x;
            return 1.0 / mass
                    + a * (invW.m00 * a + invW.m10 * b + invW.m20 * c)
                    + b * (invW.m01 * a + invW.m11 * b + invW.m21 * c)
                    + c * (invW.m02 * a + invW.m12 * b + invW.m22 * c);
        }

        private double speed(Vector3d at, Vector3d d) {
            return (v.x + w.y * at.z - w.z * at.y) * d.x
                    + (v.y + w.z * at.x - w.x * at.z) * d.y
                    + (v.z + w.x * at.y - w.y * at.x) * d.z;
        }
    }

    static final class Joint {
        final Body a, b;
        private final Vector3d pa = new Vector3d(),
                pb = new Vector3d(),
                ra = new Vector3d(),
                rb = new Vector3d(),
                bias = new Vector3d();
        private final double[] lo = new double[3],
                hi = new double[3],
                want = new double[3],
                mass = new double[3],
                sum = new double[3];
        private final int[] side = new int[3];
        private final Vector3d[] ax = {new Vector3d(), new Vector3d(), new Vector3d()};
        private final Matrix3d k = new Matrix3d();
        double hold = 1;
        boolean open;

        Joint(Body a, Body b, Vector3d at, double[] limits) {
            this.a = a;
            this.b = b;
            a.q.transformInverse(pa.set(at).sub(a.x));
            b.q.transformInverse(pb.set(at).sub(b.x));
            double[] r = bend();
            double[] l = {limits[0], -limits[2], -limits[3]}, h = {limits[1], limits[2], limits[3]};
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(r[i], Math.toRadians(l[i]));
                hi[i] = Math.max(r[i], Math.toRadians(h[i]));
            }
        }

        private double[] bend() {
            Quaterniond r = new Quaterniond(a.q).conjugate().mul(b.q);
            if (r.w < 0) r.set(-r.x, -r.y, -r.z, -r.w);
            double s = Math.sqrt(r.x * r.x + r.y * r.y + r.z * r.z),
                    t = s < 1e-9 ? 2 : 2 * Math.atan2(s, r.w) / s;
            return new double[] {r.x * t, r.y * t, r.z * t};
        }

        private void ready() {
            a.q.transform(ra.set(pa));
            b.q.transform(rb.set(pb));
            bias.set(b.x).add(rb).sub(a.x).sub(ra).mul(0.2 / H);
            if (bias.length() > 12) bias.normalize(12);
            Matrix3d sa = skew(ra), sb = skew(rb);
            k.zero();
            k.m00 = k.m11 = k.m22 = 1.0 / a.n + 1.0 / b.n;
            k.sub(sa.mul(a.invW, new Matrix3d()).mul(sa))
                    .sub(sb.mul(b.invW, new Matrix3d()).mul(sb))
                    .invert();
            double[] r = bend();
            for (int i = 0; i < 3; i++) {
                a.q.transform(ax[i].set(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0));
                mass[i] =
                        1
                                / (ax[i].dot(a.invW.transform(ax[i], new Vector3d()))
                                        + ax[i].dot(b.invW.transform(ax[i], new Vector3d())));
                side[i] = r[i] < lo[i] ? 1 : r[i] > hi[i] ? -1 : 0;
                want[i] =
                        side[i] == 0
                                ? 0
                                : KinematicRig.clamp(
                                        0.15 / H * (side[i] > 0 ? lo[i] - r[i] : hi[i] - r[i]),
                                        -4,
                                        4);
                sum[i] = 0;
            }
        }

        private static Matrix3d skew(Vector3d r) {
            return new Matrix3d(0, r.z, -r.y, -r.z, 0, r.x, r.y, -r.x, 0);
        }

        private void solve(Vector3d t) {
            double most = hold * b.n * G * rb.length() * H;
            for (int i = 0; i < 3; i++) {
                double rel = ax[i].dot(b.w.x - a.w.x, b.w.y - a.w.y, b.w.z - a.w.z),
                        j = (want[i] - rel) * mass[i],
                        old = sum[i];
                sum[i] =
                        KinematicRig.clamp(
                                old + j, side[i] < 0 ? -1e18 : -most, side[i] > 0 ? 1e18 : most);
                j = sum[i] - old;
                a.w.sub(a.invW.transform(t.set(ax[i]).mul(j)));
                b.w.add(b.invW.transform(t.set(ax[i]).mul(j)));
            }
            t.set(b.w).cross(rb).add(b.v);
            double x = a.w.y * ra.z - a.w.z * ra.y + a.v.x,
                    y = a.w.z * ra.x - a.w.x * ra.z + a.v.y,
                    z = a.w.x * ra.y - a.w.y * ra.x + a.v.z;
            t.sub(x, y, z).add(bias).negate();
            k.transform(t);
            a.shove(ra, t, -1);
            b.shove(rb, t, 1);
        }

        double gap() {
            return a.q.transform(new Vector3d(pa))
                    .add(a.x)
                    .distance(b.q.transform(new Vector3d(pb)).add(b.x));
        }
    }

    private static final class Touch {
        final Vector3d surfaceVelocity = new Vector3d();
        Body a, b;
        final Vector3d d = new Vector3d(),
                t1 = new Vector3d(),
                t2 = new Vector3d(),
                ra = new Vector3d(),
                rb = new Vector3d();
        double want, m, m1, m2, j, j1, j2;
        int supportCell;
    }

    public final List<Body> bodies = new ArrayList<>();
    final List<Joint> joints = new ArrayList<>();
    final double scale;
    public double time, limit;
    private final Set<Long> apart = new HashSet<>();
    private final List<Touch> touches = new ArrayList<>();
    private int used;
    public double calm;

    void changedSupport() {
        calm = 0;
    }

    public RubbleBodySimulator(double scale) {
        this.scale = scale;
        limit = 5 * Math.sqrt(Math.max(0.5, scale));
    }

    Joint joint(Body a, Body b) {
        for (Joint j : joints)
            if (!j.open && (j.a == a && j.b == b || j.a == b && j.b == a)) return j;
        return null;
    }

    public double gravity = G, fastest = TOP_SPEED;

    static double flight(Vector3d from, Vector3d to, double g) {
        double up = KinematicRig.clamp(0.22 * Math.hypot(to.x - from.x, to.z - from.z), 5, 30);
        return KinematicRig.clamp(
                Math.sqrt(2 * up / g) + Math.sqrt(2 * Math.max(0, up + from.y - to.y) / g), 1.5, 7);
    }

    static Vector3d aim(Vector3d from, Vector3d to, double g) {
        double t = flight(from, to, g), k = 0.1, e = (1 - Math.exp(-k * t)) / k;
        return new Vector3d(
                (to.x - from.x) / e, (to.y - from.y + g * (t - e) / k) / e, (to.z - from.z) / e);
    }

    public static Vector3d launch(Vector3d from, Vector3d to, double g, double angle) {
        double dx = to.x - from.x,
                dz = to.z - from.z,
                d = Math.hypot(dx, dz),
                dy = to.y - from.y,
                k = 0.1,
                lo = 0.05,
                hi = 15;
        if (d < 0.5) return null;
        for (int i = 0; i < 50; i++) {
            double t = (lo + hi) / 2, e = (1 - Math.exp(-k * t)) / k;
            if (Math.atan2((dy + g * (t - e) / k) / e, d / e) < angle) lo = t;
            else hi = t;
        }
        if (hi > 14.9 || lo < 0.06) return null;
        double e = (1 - Math.exp(-k * hi)) / k;
        return new Vector3d(dx / e, (dy + g * (hi - e) / k) / e, dz / e);
    }

    public static double during(Vector3d v, double d) {
        double h = Math.hypot(v.x, v.z), q = 1 - 0.1 * d / Math.max(1e-6, h);
        return q <= 0.02 ? 9 : -Math.log(q) / 0.1;
    }

    public double surface = Double.NaN, sinks = 4.5;
    public Solid liquid;

    interface MovingGround {
        void velocity(int x, int y, int z, Vector3d result);
    }

    MovingGround movingGround;

    public static final class Kinematic {
        public final Vector3d pos = new Vector3d(),
                vel = new Vector3d(),
                angVel = new Vector3d(),
                pivot = new Vector3d();
        final Quaterniond rot = new Quaterniond();
        final double radius;
        final Solid localSolid;

        public Kinematic(
                Vector3d pos,
                Quaterniond rot,
                Vector3d vel,
                Vector3d angVel,
                Vector3d pivot,
                double radius,
                Solid localSolid) {
            this.pos.set(pos);
            this.rot.set(rot).normalize();
            this.vel.set(vel);
            this.angVel.set(angVel);
            this.pivot.set(pivot);
            this.radius = radius;
            this.localSolid = localSolid;
        }
    }

    public final List<Kinematic> kinematics = new ArrayList<>();
    boolean joltStepped;

    public boolean afloat() {
        for (Body b : bodies) {
            if (b.submerged > 0 && b.mass / b.n < 1.55) {
                if (!b.touching || (!Double.isNaN(surface) && b.x.y >= surface - 1.25)) return true;
            }
        }
        return false;
    }

    private void waterImpulse(Body b) {
        if (liquid == null || b.volumeSamples.length == 0) return;
        Vector3d arm = new Vector3d(), velocity = new Vector3d(), impulse = new Vector3d();
        double volume = b.n / (double) b.volumeSamples.length, total = 0;
        b.turn();
        for (Vector3d point : b.volumeSamples) {
            b.q.transform(point, arm);
            int x = (int) Math.floor(b.x.x + arm.x), z = (int) Math.floor(b.x.z + arm.z);
            double y = b.x.y + arm.y;
            int lo = (int) Math.floor(y - 0.5), hi = lo + 1;
            double upper = y + 0.5 - hi;
            double fraction =
                    (liquid.at(x, lo, z) ? 1 - upper : 0) + (liquid.at(x, hi, z) ? upper : 0);
            if (fraction <= 0) continue;
            double displaced = volume * fraction;
            total += displaced;
            velocity.set(b.w).cross(arm).add(b.v);
            impulse.set(velocity).mul(-1.6 * displaced * DT);
            impulse.y += gravity * 1.55 * displaced * DT;
            b.shove(arm, impulse, 1);
        }
        b.submerged = total / b.n;
    }

    private boolean in(Body b) {
        return b.x.y < surface;
    }

    boolean wet() {
        return !Double.isNaN(surface);
    }

    public void tick(Solid g) {
        for (Body body : bodies) waterImpulse(body);
        for (Body b : bodies) {
            b.hit = b.collision;
            b.collision = b.landed = 0;
            b.touching = false;
        }
        for (Body b : bodies) if (b.support != null) Arrays.fill(b.support, 0);
        Vector3d t = new Vector3d();
        for (int s = 0; s < SUB; s++) {
            time += H;
            if (!wet()) topple();
            for (Body b : bodies) {
                b.v.y -= (liquid == null && in(b) ? 2 * sinks * Math.sqrt(scale) : gravity) * H;
                b.turn();
                tip(b, t);
            }
            used = 0;
            for (Body b : bodies)
                if (!spray || b.v.y < 0 || time > 0.5 * Math.sqrt(scale)) ground(b, g);
            if (!kinematics.isEmpty())
                for (Body b : bodies) for (Kinematic kp : kinematics) kinematic(b, kp);
            if (!spray)
                for (int i = 0; i < bodies.size(); i++)
                    for (int k = i + 1; k < bodies.size(); k++) pair(bodies.get(i), bodies.get(k));
            for (Joint j : joints) if (!j.open) j.ready();
            for (int i = 0; i < ITER; i++) {
                for (Joint j : joints) if (!j.open) j.solve(t);
                for (int c = 0; c < used; c++) solve(touches.get(c), t);
            }
            for (int i = 0; i < used; i++) {
                Touch c = touches.get(i);
                if (c.b == null && c.a.support != null && c.supportCell >= 0)
                    c.a.support[c.supportCell] += c.j / (G * DT);
            }
            double late = Math.max(0, time - limit) + 2.5 * Math.max(0, calm - 0.2);
            for (Body b : bodies) {
                double
                        slow =
                                1
                                        - H
                                                * Math.min(
                                                        20,
                                                        (in(b) ? 2 : 0.1)
                                                                + (b.touching ? 2 + 4 * late : 0)),
                        spin =
                                1
                                        - H
                                                * Math.min(
                                                        20,
                                                        (in(b) ? 1.1 : 0.2)
                                                                + (b.touching ? 3 + 4 * late : 0));
                b.v.mul(slow);
                b.w.mul(spin);
                if (b.v.length() > fastest) b.v.normalize(fastest);
                if (b.w.length() > 8) b.w.normalize(8);
                b.x.fma(H, b.v);
                double w = b.w.length() * H;
                if (w > 1e-9) {
                    t.set(b.w).normalize();
                    b.q.premul(new Quaterniond().rotationAxis(w, t.x, t.y, t.z)).normalize();
                }
            }
        }
        if (wet()) {
            boolean down = false;
            for (Body b : bodies) down |= b.touching;
            if (!down) limit = Math.max(limit, Math.min(90, time) + 4 * Math.sqrt(scale));
        }
        boolean slow = true;
        for (Joint j : joints) slow &= j.open;
        double ok = Math.sqrt(scale) * (1 + 2 * Math.max(0, time / limit - 0.7));
        for (Body b : bodies) b.loose = b.touching ? 0 : b.loose + 1;
        for (Body b : bodies)
            slow &=
                    b.loose < 6
                            && b.v.length() < 4 * ok
                            && b.w.length() * b.radius < 6 * ok
                            && (!b.isLong() || b.rise() < 45 || b.standing > 6 * Math.sqrt(scale));
        calm = slow ? calm + DT : Math.max(0, calm - 2 * DT);
        for (Body b : bodies)
            b.quiet =
                    b.touching && b.v.length() < 0.7 && b.w.length() * b.radius < 1.1
                            ? b.quiet + 1
                            : 0;
    }

    private void tip(Body b, Vector3d t) {
        if (b.support != null) return;
        if (!b.isLong() || !b.touching || b.rise() < 35) {
            b.standing = Math.max(0, b.standing - H);
            return;
        }
        for (Joint j : joints) if (!j.open) return;
        b.standing += H;
        b.q.transform(t.set(b.axis));
        if (t.y < 0) t.negate();
        double flat = Math.hypot(t.x, t.z);
        if (flat < 0.12) t.set(b.push);
        else t.set(t.x / flat, 0, t.z / flat);
        double f = Math.min(2.5, 0.5 * b.standing / Math.sqrt(scale)) * b.n * G * b.width / 2 * H;
        b.w.add(b.invW.transform(new Vector3d(t.z * f, 0, -t.x * f)));
    }

    void burst(Body whole, List<Body> pieces, Vector3d at, java.util.Random rng) {
        double k = Math.sqrt(scale * gravity / MoveLibrary.rule("slab", "gravity", 48)),
                along = MoveLibrary.rule("slab", "burstOn", 0.6),
                away = MoveLibrary.rule("slab", "burstOut", 11) * k,
                up = MoveLibrary.rule("slab", "burstUp", 8) * k,
                turn = MoveLibrary.rule("slab", "burstSpin", 3.2) / k;
        for (Body b : pieces) {
            Vector3d arm = new Vector3d(b.x).sub(whole.x),
                    out = new Vector3d(b.x.x - at.x, 0, b.x.z - at.z);
            if (out.lengthSquared() > 1e-4) out.normalize();
            double light =
                    KinematicRig.clamp(Math.cbrt(whole.n / 4.0 / Math.max(1, b.n)), 0.8, 1.7)
                            * (0.8 + 0.4 * rng.nextDouble());
            b.v.set(whole.w)
                    .cross(arm)
                    .add(whole.v.x, 0, whole.v.z)
                    .mul(along)
                    .fma(away * light, out);
            b.v.y = up * light * (0.7 + 0.6 * rng.nextDouble());
            b.w.set(whole.w)
                    .mul(0.5)
                    .add(out.z * turn * light, 0, -out.x * turn * light)
                    .add(
                            turn * (rng.nextDouble() - 0.5),
                            turn * (rng.nextDouble() - 0.5),
                            turn * (rng.nextDouble() - 0.5));
            b.push.set(out.lengthSquared() > 1e-4 ? out : b.push);
        }
        keep(pieces);
        time = 0;
        calm = 0;
        limit = 3 * Math.sqrt(scale);
    }

    public boolean spray;

    void spray(Vector3d v, java.util.Random rng) {
        double k = Math.sqrt(scale);
        double flat = Math.max(1e-6, Math.hypot(v.x, v.z)), sx = v.z / flat, sz = -v.x / flat;
        int i = 0, n = Math.max(1, bodies.size() - 1);
        for (Body b : bodies) {
            double
                    wide =
                            i == 0
                                    ? 0
                                    : (2.0 * ((i * 5) % n) / Math.max(1, n - 1) - 1) * 6.5 * k
                                            + 1.5 * k * (2 * rng.nextDouble() - 1),
                    fast = i == 0 ? 1 : 1 + 0.32 * (2 * rng.nextDouble() - 1),
                    high = i == 0 ? 0 : 5 * k * (2 * rng.nextDouble() - 0.8);
            i++;
            b.v.set(v).mul(fast).add(wide * sx, high, wide * sz);
            b.w.set(2 * rng.nextDouble() - 1, 2 * rng.nextDouble() - 1, 2 * rng.nextDouble() - 1)
                    .mul(3 / k);
        }
        spray = true;
    }

    void keep(List<Body> left) {
        bodies.clear();
        bodies.addAll(left);
        apart.clear();
        if (!bodies.contains(near) || !bodies.contains(far)) far = null;
    }

    private Touch touch() {
        if (used == touches.size()) touches.add(new Touch());
        return touches.get(used++);
    }

    private void ground(Body b, Solid g) {
        Matrix3d r = new Matrix3d().rotation(b.q);
        Vector3d p = new Vector3d();
        double halfY = 0.5 * (Math.abs(r.m10) + Math.abs(r.m11) + Math.abs(r.m12));
        double maxUp = 0, pushX = 0, pushZ = 0;
        for (double[] o : b.pts) {
            r.transform(p.set(o[0], o[1], o[2]));
            double wx = p.x + b.x.x, wy = p.y + b.x.y - halfY, wz = p.z + b.x.z;
            int x = (int) Math.floor(wx), y = (int) Math.floor(wy), z = (int) Math.floor(wz);
            if (!g.at(x, y, z)) continue;
            int up = 1;
            while (up < 6 && g.at(x, y + up, z)) up++;
            double depth = y + up - wy;
            Touch c = touch();
            c.d.set(0, 1, 0);
            if (up > 1) {
                double best = up == 6 ? 99 : depth;
                for (int i = 0; i < 4; i++)
                    for (int k = 1; k < 4; k++) {
                        int a = i == 0 ? k : i == 1 ? -k : 0, e = i == 2 ? k : i == 3 ? -k : 0;
                        if (g.at(x + a, y, z + e) || g.at(x + a, y + 1, z + e)) continue;
                        double q =
                                i == 0
                                        ? x + k - wx
                                        : i == 1
                                                ? wx - x - 1 + k
                                                : i == 2 ? z + k - wz : wz - z - 1 + k;
                        if (q < best) {
                            best = q;
                            c.d.set(Integer.signum(a), 0, Integer.signum(e));
                        }
                        break;
                    }
                depth = Math.min(best, 4);
            }
            if (c.d.y > 0.5) {
                if (depth > maxUp) maxUp = depth;
            } else {
                double lat = Math.min(depth, 0.45);
                if (Math.abs(c.d.x * lat) > Math.abs(pushX)) pushX = c.d.x * lat;
                if (Math.abs(c.d.z * lat) > Math.abs(pushZ)) pushZ = c.d.z * lat;
            }
            c.ra.set(p.x, p.y - halfY, p.z);
            if (b.support != null)
                c.supportCell =
                        b.cell[
                                        b.at(
                                                (int) Math.floor(o[0] + b.com.x),
                                                (int) Math.floor(o[1] + b.com.y),
                                                (int) Math.floor(o[2] + b.com.z))]
                                - 1;
            fill(c, b, null, depth, 14);
            if (movingGround != null) movingGround.velocity(x, y, z, c.surfaceVelocity);
        }
        if (maxUp > 0.02) b.x.y += Math.min(maxUp - 0.01, 0.50);
        if (Math.abs(pushX) > 0.02) b.x.x += Math.max(-0.35, Math.min(0.35, pushX));
        if (Math.abs(pushZ) > 0.02) b.x.z += Math.max(-0.35, Math.min(0.35, pushZ));
    }

    private void kinematic(Body b, Kinematic kp) {
        double reach = b.radius + kp.radius;
        if (b.x.distanceSquared(kp.pos) > reach * reach) return;
        Matrix3d rb = new Matrix3d().rotation(b.q);
        Vector3d rDeb = new Vector3d(),
                worldPt = new Vector3d(),
                local = new Vector3d(),
                rKin = new Vector3d(),
                n = new Vector3d();
        double maxPush = 0;
        Vector3d pushDir = new Vector3d();
        for (double[] o : b.pts) {
            rb.transform(rDeb.set(o[0], o[1], o[2]));
            worldPt.set(rDeb).add(b.x);
            kp.rot.transformInverse(local.set(worldPt).sub(kp.pos)).add(kp.pivot);
            int lx = (int) Math.floor(local.x),
                    ly = (int) Math.floor(local.y),
                    lz = (int) Math.floor(local.z);
            if (!kp.localSolid.at(lx, ly, lz)) continue;

            int gx =
                    (kp.localSolid.at(lx - 1, ly, lz) ? 1 : 0)
                            - (kp.localSolid.at(lx + 1, ly, lz) ? 1 : 0);
            int gy =
                    (kp.localSolid.at(lx, ly - 1, lz) ? 1 : 0)
                            - (kp.localSolid.at(lx, ly + 1, lz) ? 1 : 0);
            int gz =
                    (kp.localSolid.at(lx, ly, lz - 1) ? 1 : 0)
                            - (kp.localSolid.at(lx, ly, lz + 1) ? 1 : 0);
            if (gx != 0 || gy != 0 || gz != 0) {
                n.set(gx, gy, gz).normalize();
                kp.rot.transform(n);
            } else {
                n.set(worldPt).sub(kp.pos);
                if (n.lengthSquared() < 1e-6) n.set(0, 1, 0);
                else n.normalize();
            }

            double depth = 0.45;
            if (depth > maxPush) {
                maxPush = depth;
                pushDir.set(n);
            }
            Touch c = touch();
            c.d.set(n);
            c.ra.set(rDeb);
            fill(c, b, null, depth, 18);
            rKin.set(worldPt).sub(kp.pos);
            c.surfaceVelocity.set(kp.angVel).cross(rKin).add(kp.vel);
            b.quiet = 0;
            calm = 0;
            limit = Math.max(limit, time + 2.5);
        }
        if (maxPush > 0.05) {
            b.x.fma(Math.min(maxPush * 0.55, 0.28), pushDir);
        }
    }

    public void collide(Body a, Body b) {
        if (a.x.distanceSquared(b.x) > (a.radius + b.radius) * (a.radius + b.radius)) return;
        used = 0;
        a.turn();
        b.turn();
        a.hit = a.collision;
        b.hit = b.collision;
        into(a, b, true, true);
        into(b, a, true, true);
        Vector3d t = new Vector3d();
        for (int i = 0; i < ITER; i++) for (int j = 0; j < used; j++) solve(touches.get(j), t);
        a.collision = a.hit;
        b.collision = b.hit;
        for (int j = 0; j < used; j++) {
            touches.get(j).a = null;
            touches.get(j).b = null;
        }
        used = 0;
    }

    private void pair(Body a, Body b) {
        if (a.x.distance(b.x) > a.radius + b.radius || joint(a, b) != null) return;
        int i = bodies.indexOf(a), k = bodies.indexOf(b);
        boolean free = apart.contains((long) i << 32 | k),
                any = into(a, b, free) | into(b, a, free);
        if (!any) apart.add((long) i << 32 | k);
    }

    private boolean into(Body a, Body b, boolean free) {
        return into(a, b, free, false);
    }

    private boolean into(Body a, Body b, boolean free, boolean skin) {
        Matrix3d ra = new Matrix3d().rotation(a.q), rb = new Matrix3d().rotation(b.q).transpose();
        Vector3d p = new Vector3d(), l = new Vector3d();
        Vector3d offset = new Vector3d(b.x).sub(a.x);
        if (skin && offset.lengthSquared() > 1e-8) offset.normalize(0.49);
        else offset.zero();
        boolean any = false;
        for (double[] o : a.pts) {
            ra.transform(p.set(o[0], o[1], o[2])).add(offset);
            l.set(p).add(a.x).sub(b.x);
            if (l.lengthSquared() > b.radius * b.radius) continue;
            rb.transform(l).add(b.com);
            int x = (int) Math.floor(l.x) - b.x0,
                    y = (int) Math.floor(l.y) - b.y0,
                    z = (int) Math.floor(l.z) - b.z0;
            if (x < 2 || y < 2 || z < 2 || x >= b.nx - 2 || y >= b.ny - 2 || z >= b.nz - 2) {
                if (x < 1 || y < 1 || z < 1 || x >= b.nx - 1 || y >= b.ny - 1 || z >= b.nz - 1)
                    continue;
            }
            int at = (y * b.nz + z) * b.nx + x, d = b.deep[at];
            if (d == 0) continue;
            any = true;
            Touch c = touch();
            c.d.set(
                    b.deep[at - 1] - b.deep[at + 1],
                    b.deep[at - b.nx * b.nz] - b.deep[at + b.nx * b.nz],
                    b.deep[at - b.nx] - b.deep[at + b.nx]);
            if (c.d.lengthSquared() < 0.5) c.d.set(l).sub(b.com);
            if (c.d.lengthSquared() < 1e-8) c.d.set(0, 1, 0);
            b.q.transform(c.d.normalize());
            c.ra.set(p);
            c.rb.set(p).add(a.x).sub(b.x);
            fill(c, a, b, d - 0.5, free ? 3 : 1.6 * Math.sqrt(scale));
        }
        return any;
    }

    private void fill(Touch c, Body a, Body b, double depth, double most) {
        c.a = a;
        c.b = b;
        c.j = c.j1 = c.j2 = 0;
        c.surfaceVelocity.zero();
        if (Math.abs(c.d.y) > 0.7) c.t1.set(1, 0, 0);
        else c.t1.set(0, 1, 0);
        c.t1.cross(c.d).normalize();
        c.t2.set(c.d).cross(c.t1);
        double in = -a.speed(c.ra, c.d) + (b == null ? 0 : b.speed(c.rb, c.d));
        c.want =
                Math.max(
                        Math.min(most, 0.28 / H * Math.max(0, depth - 0.04)),
                        in > 5 ? 0.14 * in : 0);
        c.m = 1 / (a.give(c.ra, c.d) + (b == null ? 0 : b.give(c.rb, c.d)));
        c.m1 = 1 / (a.give(c.ra, c.t1) + (b == null ? 0 : b.give(c.rb, c.t1)));
        c.m2 = 1 / (a.give(c.ra, c.t2) + (b == null ? 0 : b.give(c.rb, c.t2)));
        if (in > a.hit) {
            a.hit = in;
            a.hitOther = b == null ? null : b.name;
            a.hitAt.set(c.ra).add(a.x);
        }
        if (b != null && in > b.hit) {
            b.hit = in;
            b.hitOther = a.name;
            b.hitAt.set(c.rb).add(b.x);
        }
        if (b == null) a.landed = Math.max(a.landed, in);
        a.touching = true;
        if (b != null) b.touching = true;
    }

    private static void solve(Touch c, Vector3d t) {
        double old = c.j;
        c.j = Math.max(0, old + (c.want - rel(c, c.d)) * c.m);
        knock(c, t.set(c.d).mul(c.j - old));
        double most = FRICTION * c.j, o1 = c.j1, o2 = c.j2;
        c.j1 -= rel(c, c.t1) * c.m1;
        c.j2 -= rel(c, c.t2) * c.m2;
        double l = Math.hypot(c.j1, c.j2);
        if (l > most) {
            c.j1 *= most / l;
            c.j2 *= most / l;
        }
        t.set(c.t1).mul(c.j1 - o1).fma(c.j2 - o2, c.t2);
        knock(c, t);
    }

    private static double rel(Touch c, Vector3d d) {
        return c.a.speed(c.ra, d) - (c.b == null ? c.surfaceVelocity.dot(d) : c.b.speed(c.rb, d));
    }

    private static void knock(Touch c, Vector3d j) {
        c.a.shove(c.ra, j, 1);
        if (c.b != null) c.b.shove(c.rb, j, -1);
    }

    public boolean atRest() {
        for (Joint j : joints) if (!j.open) return false;
        if (!Double.isNaN(surface) && time < 9.0) return false;
        if (time < 2.2) return false;
        if (far != null
                && stands() > 40
                && bodies.contains(near)
                && bodies.contains(far)
                && time < 2.5 * limit) return false;
        for (Body b : bodies) {
            if (!b.touching && time < 3.5) return false;
            if (b.v.length() > 0.18 || b.w.length() > 0.10) return false;
            if (b.quiet < 90 || b.isLong() && b.rise() > 50 && time < 2.5 * limit) return false;
        }
        return calm > 2.8 * Math.sqrt(scale);
    }

    boolean tooLong() {
        return time > 6 * limit;
    }

    static final class Death {
        final RubbleBodySimulator r;
        private final Body root;
        private final List<Joint> order = new ArrayList<>();
        private double down = -1;
        private int next;
        Consumer<Joint> letGo = j -> {};

        Death(RubbleBodySimulator r, Body root) {
            this.r = r;
            this.root = root;
            order.addAll(r.joints);
            order.sort(Comparator.comparingInt(j -> -depth(j.b)));
        }

        private int depth(Body b) {
            for (Joint j : r.joints) if (j.b == b) return 1 + depth(j.a);
            return 0;
        }

        void tick() {
            double t = r.time / Math.sqrt(r.scale);
            if (r.wet()) {
                sinks(t);
                return;
            }
            for (Joint j : r.joints)
                j.hold =
                        j.b.name.contains("leg")
                                ? KinematicRig.lerp(1.2, 0.02, KinematicRig.ease(t / 0.35))
                                : KinematicRig.lerp(2, 0.3, KinematicRig.ease((t - 0.2) / 0.7));
            if (down < 0
                    && (t > 1.9
                            || t > 0.6
                                    && root.touching
                                    && root.v.length() < 4 * Math.sqrt(r.scale))) down = t;
            while (down >= 0 && next < order.size() && t > down + 0.07 * next) {
                Joint j = order.get(next++);
                if (j.open) continue;
                j.open = true;
                Vector3d out = new Vector3d(j.b.x).sub(root.x);
                out.y = 0;
                if (out.lengthSquared() > 0.01) {
                    out.normalize();
                    j.b.push.set(out);
                    j.b.v.fma(2.2 * Math.sqrt(r.scale), out);
                    j.b.w.add(out.z * 0.35, 0, -out.x * 0.35);
                }
                letGo.accept(j);
            }
        }

        boolean done() {
            return next >= order.size();
        }

        private void sinks(double t) {
            for (Joint j : r.joints)
                j.hold = KinematicRig.lerp(2, 0.25, KinematicRig.ease(t / 1.2));
            if (down < 0) {
                if (root.touching) {
                    if ((lain += 1 / 30.0) > (lies ? 0.3 : 1.1) * Math.sqrt(r.scale)) down = t;
                } else if (t < 3 && !lies)
                    root.w.fma(
                            0.011 * turns / Math.sqrt(r.scale),
                            root.q.transform(new Vector3d(0, 0, 1)));
                if (t > 45) down = t;
            }
            while (down >= 0 && next < order.size() && t > down + 0.12 * next) {
                Joint j = order.get(next++);
                if (!j.open) {
                    j.open = true;
                    letGo.accept(j);
                }
            }
            if (down >= 0 && next >= order.size() && !rests) {
                rests = true;
                r.limit = r.time + 4 * Math.sqrt(r.scale);
            }
        }

        private double lain;
        boolean lies;
        private boolean rests;
        double turns = 1;
    }

    static void severed(RubbleBodySimulator r, Body top, Vector3d out) {
        Body low = top;
        Vector3d mid = new Vector3d();
        double m = 0;
        for (Body b : r.bodies) {
            mid.fma(b.n, b.x);
            m += b.n;
            if (b.x.y < low.x.y) low = b;
        }
        mid.div(m).sub(low.x);
        mid.y = 0;
        double lean = mid.length() / (r.scale * 3);
        if (low != top && lean > 0.05) {
            out = new Vector3d(out).mul(Math.max(0, 1 - lean) * 0.5).add(mid.normalize());
            if (out.lengthSquared() > 1e-6) out.normalize();
        }
        double k = Math.sqrt(r.scale);
        for (Body b : r.bodies) {
            b.push.set(out);
            b.v.fma(1.2 * k, out);
        }
        for (Body b : r.bodies)
            if (r.far == null || b.x.distanceSquared(top.x) > r.far.x.distanceSquared(top.x))
                r.far = b;
        if (r.far == top) r.far = null;
        r.near = top;
        r.way.set(out);
        for (Joint j : r.joints) j.hold = 1.5;
        if (r.far == null) top.w.add(out.z * 1.1 / k, 0, -out.x * 1.1 / k);
    }

    private Body near, far;
    private final Vector3d way = new Vector3d();
    private double standing;

    double stands() {
        return far == null
                ? 0
                : Math.toDegrees(
                        Math.atan2(
                                Math.abs(near.x.y - far.x.y),
                                Math.hypot(near.x.x - far.x.x, near.x.z - far.x.z)));
    }

    private void topple() {
        if (far == null || stands() < 22) return;
        Body low = near.x.y < far.x.y ? near : far, high = low == near ? far : near;
        boolean on = false;
        for (Body b : bodies) on |= b.touching;
        if (!on) return;
        standing += H;
        Vector3d d = new Vector3d(high.x).sub(low.x);
        d.y = 0;
        double up = high.x.y - low.x.y, flat = d.length();
        if (flat > 0.3 * up) d.div(flat);
        else d.set(way);
        double pull =
                Math.min(1.1, 0.35 + 0.5 * standing / Math.sqrt(scale))
                        * G
                        / Math.max(4 * scale, Math.hypot(up, flat));
        Vector3d r = new Vector3d(),
                w = new Vector3d(d.z, 0, -d.x).mul(pull * H),
                foot = new Vector3d(low.x).sub(0, low.width / 2, 0);
        for (Body b : bodies) {
            b.w.add(w);
            b.v.add(new Vector3d(w).cross(r.set(b.x).sub(foot)));
        }
    }

    static void letGo(RubbleBodySimulator r) {
        double t = r.time / Math.sqrt(r.scale);
        boolean open = r.far == null || t > 3.2;
        if (!open && r.stands() < 25) {
            int n = 0;
            for (Body b : r.bodies) if (b.touching) n++;
            open = n >= Math.min(2, r.bodies.size()) || t > 2;
        }
        if (open) for (Joint j : r.joints) j.open = true;
    }

    static double[] limits(String part) {
        if (part.contains("leg"))
            return part.endsWith("foot")
                    ? new double[] {-35, 35, 10, 15}
                    : part.endsWith("lower")
                            ? new double[] {-5, 140, 8, 8}
                            : new double[] {-110, 35, 20, 30};
        if (part.contains("arm"))
            return part.endsWith("lower")
                    ? new double[] {-140, 5, 20, 10}
                    : new double[] {-150, 60, 40, 70};
        return part.contains("head")
                ? new double[] {-35, 45, 45, 25}
                : new double[] {-60, 60, 60, 60};
    }

    public static final class Cell {
        public int x, y, z;
        Body b;
        int of;

        Cell(int x, int y, int z, Body b, int of) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.b = b;
            this.of = of;
        }

        long key() {
            return TitanShape.key(x, y, z);
        }
    }

    static int keep(
            List<Cell> heap,
            Body b,
            List<int[]> at,
            Set<Integer> precious,
            Map<Body, Set<Integer>> all) {
        return keep(heap, b, at, precious, all, Set.of());
    }

    static int keep(
            List<Cell> heap,
            Body b,
            List<int[]> at,
            Set<Integer> precious,
            Map<Body, Set<Integer>> all,
            Set<Long> hollow) {
        if (precious.isEmpty()) return 0;
        List<Cell> own = new ArrayList<>(), rock = new ArrayList<>(), spare = new ArrayList<>();
        Set<Integer> there = new HashSet<>();
        for (Cell c : heap)
            if (c.b == b) {
                if (!precious.contains(c.of)) own.add(c);
                else if (!there.add(c.of)) spare.add(c);
            }
        for (Cell c : spare) {
            Cell o = nearest(own, c.x, c.y, c.z);
            if (o != null) {
                c.of = o.of;
                rock.add(c);
            }
        }
        own.addAll(rock);
        int lost = 0;
        List<Cell> wall = new ArrayList<>();
        for (Cell c : own) if (faces(hollow, c.x, c.y, c.z, 1)) wall.add(c);
        for (int i : precious) {
            if (there.contains(i)) continue;
            int[] q = at.get(i);
            Vector3d v =
                    b.q.transform(new Vector3d(q[0] + 0.5, q[1] + 0.5, q[2] + 0.5).sub(b.com))
                            .add(b.x);
            Cell o =
                    faces(
                                    hollow,
                                    (int) Math.floor(v.x),
                                    (int) Math.floor(v.y),
                                    (int) Math.floor(v.z),
                                    2)
                            ? nearest(wall, v.x - 0.5, v.y - 0.5, v.z - 0.5)
                            : null;
            if (o == null) o = nearest(own, v.x - 0.5, v.y - 0.5, v.z - 0.5);
            if (o != null) {
                own.remove(o);
                wall.remove(o);
            } else {
                List<Cell> others = new ArrayList<>();
                for (Cell c : heap)
                    if (c.b != b && !all.getOrDefault(c.b, Set.of()).contains(c.of)) others.add(c);
                o = nearest(others, v.x - 0.5, v.y - 0.5, v.z - 0.5);
            }
            if (o == null) {
                lost++;
                continue;
            }
            o.b = b;
            o.of = i;
        }
        return lost;
    }

    private static boolean faces(Set<Long> hollow, int x, int y, int z, int r) {
        if (!hollow.isEmpty())
            for (int a = -r; a <= r; a++)
                for (int b = -r; b <= r; b++)
                    for (int c = -r; c <= r; c++)
                        if (Math.abs(a) + Math.abs(b) + Math.abs(c) <= r
                                && hollow.contains(TitanShape.key(x + a, y + b, z + c)))
                            return true;
        return false;
    }

    static Set<Long> hollow(List<Cell> heap, Body b, Set<Long> air, List<int[]> at) {
        Set<Long> out = where(heap, b, air, at);
        for (Cell c : heap) out.remove(c.key());
        return out;
    }

    static Set<Long> where(List<Cell> heap, Body b, Set<Long> air, List<int[]> at) {
        Vector3d v = new Vector3d();
        double down = 0;
        int n = 0;
        Set<Long> out = new HashSet<>();
        for (Cell c : heap) {
            if (c.b != b || n > 4000) continue;
            int[] q = at.get(c.of);
            b.q.transform(v.set(q[0] + 0.5, q[1] + 0.5, q[2] + 0.5).sub(b.com)).add(b.x);
            down += c.y + 0.5 - v.y;
            n++;
        }
        int drop = n == 0 ? 0 : (int) Math.round(down / n);
        for (long k : air) {
            b.q.transform(
                            v.set(
                                            TitanShape.kx(k) + 0.5,
                                            TitanShape.ky(k) + 0.5,
                                            TitanShape.kz(k) + 0.5)
                                    .sub(b.com))
                    .add(b.x);
            for (int i = 0; i < 8; i++) {
                int x = (int) Math.floor(v.x - 0.25 + 0.5 * (i & 1)),
                        y = (int) Math.floor(v.y - 0.25 + 0.5 * (i >> 1 & 1)) + drop,
                        z = (int) Math.floor(v.z - 0.25 + 0.5 * (i >> 2));
                out.add(TitanShape.key(x, y, z));
            }
        }
        return out;
    }

    static int wayOut(List<Cell> heap, Set<Long> hollow, Solid g, Set<Long> ore) {
        return wayOut(heap, hollow, g, ore, Set.of(), new ArrayList<>());
    }

    static int wayOut(
            List<Cell> heap,
            Set<Long> hollow,
            Solid g,
            Set<Long> ore,
            Set<Long> thin,
            List<Cell> stones) {
        int n = -1;
        for (int how = 0; how < 3 && n < 0; how++)
            n = wayOut(heap, hollow, g, ore, thin, stones, how);
        return n;
    }

    private static int wayOut(
            List<Cell> heap,
            Set<Long> hollow,
            Solid g,
            Set<Long> ore,
            Set<Long> thin,
            List<Cell> stones,
            int how) {
        if (hollow.isEmpty()) return 0;
        Set<Long> full = new HashSet<>();
        int[] lo = {1 << 30, 1 << 30, 1 << 30}, hi = {-1 << 30, -1 << 30, -1 << 30};
        for (Cell c : heap) {
            full.add(c.key());
            int[] v = {c.x, c.y, c.z};
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], v[i]);
                hi[i] = Math.max(hi[i], v[i]);
            }
        }
        record Step(long k, double cost) {}
        Map<Long, Double> best = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        java.util.PriorityQueue<Step> todo =
                new java.util.PriorityQueue<>(Comparator.comparingDouble(Step::cost));
        Set<Long> floor = new java.util.TreeSet<>();
        for (long k : hollow) {
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            if (!hollow.contains(TitanShape.key(x, y + 1, z))
                    || !full.contains(TitanShape.key(x, y - 1, z)) && !g.at(x, y - 1, z)) continue;
            floor.add(k);
        }
        Set<Long> most = Set.of(), seen = new HashSet<>();
        for (long k : floor) {
            if (seen.contains(k)) continue;
            Set<Long> part = new HashSet<>(Set.of(k));
            ArrayDeque<Long> walk = new ArrayDeque<>(part);
            while (!walk.isEmpty()) {
                long q = walk.poll();
                for (int i = 0; i < 4; i++)
                    for (int up = -1; up <= 1; up++) {
                        long o =
                                TitanShape.key(
                                        TitanShape.kx(q) + (i == 0 ? 1 : i == 1 ? -1 : 0),
                                        TitanShape.ky(q) + up,
                                        TitanShape.kz(q) + (i == 2 ? 1 : i == 3 ? -1 : 0));
                        if (floor.contains(o) && part.add(o)) walk.add(o);
                    }
            }
            seen.addAll(part);
            if (part.size() > most.size()) most = part;
        }
        if (most.isEmpty()) most = hollow;
        Map<Long, Integer> over = new HashMap<>();
        if (how > 0) for (Cell c : heap) over.merge(TitanShape.key(c.x, 0, c.z), c.y, Math::max);
        for (long k : most) {
            best.put(k, 0.0);
            todo.add(new Step(k, 0));
        }
        long end = Long.MIN_VALUE;
        while (!todo.isEmpty()) {
            Step s = todo.poll();
            if (s.cost > best.get(s.k) + 1e-9) continue;
            int x = TitanShape.kx(s.k), y = TitanShape.ky(s.k), z = TitanShape.kz(s.k);
            if (x < lo[0] || x > hi[0] || z < lo[2] || z > hi[2]) {
                end = s.k;
                break;
            }
            if (how > 0
                    && !hollow.contains(s.k)
                    && over.getOrDefault(TitanShape.key(x, 0, z), -1 << 20) < y) {
                boolean sky = true;
                for (int i = 0; i < 40 && sky; i++) sky = !g.at(x, y + i, z);
                if (sky) {
                    end = s.k;
                    break;
                }
            }
            long below = TitanShape.key(x, y - 1, z);
            if (!full.contains(below) && !g.at(x, y - 1, z)) {
                if (y > lo[1] - BELOW && s.cost + 0.1 < best.getOrDefault(below, 1e9)) {
                    best.put(below, s.cost + 0.1);
                    from.put(below, s.k);
                    todo.add(new Step(below, s.cost + 0.1));
                }
                continue;
            }
            for (int i = 0; i < 4; i++)
                for (int up = -1; up <= (how == 2 ? 6 : 1); up++) {
                    int a = x + (i == 0 ? 1 : i == 1 ? -1 : 0),
                            b = y + up,
                            c = z + (i == 2 ? 1 : i == 3 ? -1 : 0);
                    double cost = s.cost + 0.05;
                    boolean no = false;
                    long[] need = need(x, y, z, a, b, c, up);
                    for (long k : need) {
                        if (g.at(TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k))) no = true;
                        else if (full.contains(k))
                            cost += ore.contains(k) ? 6 : thin.contains(k) ? 0.3 : 1;
                    }
                    if (up > 1) cost += up;
                    long o = TitanShape.key(a, b, c);
                    if (no || cost >= best.getOrDefault(o, 1e9) || best.size() > 400000) continue;
                    best.put(o, cost);
                    from.put(o, s.k);
                    todo.add(new Step(o, cost));
                }
        }
        if (end == Long.MIN_VALUE) return -1;
        java.util.LinkedHashSet<Long> gone = new java.util.LinkedHashSet<>();
        for (long k = end; from.containsKey(k); k = from.get(k)) {
            long p = from.get(k);
            for (long q :
                    need(
                            TitanShape.kx(p),
                            TitanShape.ky(p),
                            TitanShape.kz(p),
                            TitanShape.kx(k),
                            TitanShape.ky(k),
                            TitanShape.kz(k),
                            TitanShape.ky(k) - TitanShape.ky(p))) if (full.contains(q)) gone.add(q);
        }
        Map<Long, Cell> out = new HashMap<>();
        heap.removeIf(c -> gone.contains(c.key()) && (out.put(c.key(), c) == null || true));
        List<Long> order = new ArrayList<>(gone);
        java.util.Collections.reverse(order);
        for (long k : order) if (out.get(k) != null) stones.add(out.get(k));
        hollow.addAll(gone);
        return gone.size();
    }

    private static long[] need(int x, int y, int z, int a, int b, int c, int up) {
        if (x == a && z == c) return new long[0];
        if (up > 1) {
            long[] n = new long[up + 2];
            n[0] = TitanShape.key(a, b, c);
            n[1] = TitanShape.key(a, b + 1, c);
            for (int i = 0; i < up; i++) n[i + 2] = TitanShape.key(x, y + 2 + i, z);
            return n;
        }
        return up == 0
                ? new long[] {TitanShape.key(a, b, c), TitanShape.key(a, b + 1, c)}
                : new long[] {
                    TitanShape.key(a, b, c),
                    TitanShape.key(a, b + 1, c),
                    up > 0 ? TitanShape.key(x, y + 2, z) : TitanShape.key(a, b + 2, c)
                };
    }

    private static Cell nearest(List<Cell> l, double x, double y, double z) {
        Cell best = null;
        double d = 1e18;
        for (Cell c : l) {
            double e = (c.x - x) * (c.x - x) + (c.y - y) * (c.y - y) + (c.z - z) * (c.z - z);
            if (e < d) {
                d = e;
                best = c;
            }
        }
        return best;
    }

    static List<Cell> cells(Body b) {
        Vector3d c = new Vector3d(),
                lo = new Vector3d(1e9),
                hi = new Vector3d(-1e9),
                own = new Vector3d();
        for (int i = 0; i < 8; i++) {
            b.q.transform(
                            c.set(
                                            ((i & 1) == 0 ? 1 : b.nx - 1) + b.x0,
                                            ((i & 2) == 0 ? 1 : b.ny - 1) + b.y0,
                                            ((i & 4) == 0 ? 1 : b.nz - 1) + b.z0)
                                    .sub(b.com))
                    .add(b.x);
            lo.min(c);
            hi.max(c);
        }
        Vector3d up = b.q.transformInverse(new Vector3d(0, 1, 0));
        List<Cell> out = new ArrayList<>(b.n + b.n / 8);
        int y0 = (int) Math.floor(lo.y), y1 = (int) Math.floor(hi.y);
        for (int x = (int) Math.floor(lo.x); x <= hi.x; x++)
            for (int z = (int) Math.floor(lo.z); z <= hi.z; z++) {
                b.q.transformInverse(own.set(x + 0.5, y0 + 0.5, z + 0.5).sub(b.x)).add(b.com);
                for (int y = y0; y <= y1; y++, own.add(up)) {
                    int i = (int) Math.floor(own.x) - b.x0,
                            j = (int) Math.floor(own.y) - b.y0,
                            k = (int) Math.floor(own.z) - b.z0;
                    if (i < 0 || j < 0 || k < 0 || i >= b.nx || j >= b.ny || k >= b.nz) continue;
                    int of = b.cell[(j * b.nz + k) * b.nx + i];
                    if (of != 0) out.add(new Cell(x, y, z, b, of - 1));
                }
            }
        return out;
    }

    public static List<Cell> debrisCells(Body b) {
        List<Cell> out = new ArrayList<>(b.n);
        Set<Long> used = new HashSet<>();
        Vector3d center = new Vector3d();
        for (int i = 0; i < b.cell.length; i++) {
            int source = b.cell[i] - 1;
            if (source < 0) continue;
            int x = b.x0 + i % b.nx, z = b.z0 + (i / b.nx) % b.nz, y = b.y0 + i / (b.nx * b.nz);
            b.q.transform(center.set(x + 0.5, y + 0.5, z + 0.5).sub(b.com)).add(b.x);
            int cx = (int) Math.floor(center.x),
                    cy = (int) Math.floor(center.y),
                    cz = (int) Math.floor(center.z);
            Cell chosen = new Cell(cx, cy, cz, b, source);
            for (int radius = 1; used.contains(chosen.key()); radius++) {
                double best = Double.POSITIVE_INFINITY;
                for (int dx = -radius; dx <= radius; dx++)
                    for (int dy = -radius; dy <= radius; dy++)
                        for (int dz = -radius; dz <= radius; dz++) {
                            if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)))
                                    != radius) continue;
                            int px = cx + dx, py = cy + dy, pz = cz + dz;
                            double d = center.distanceSquared(px + 0.5, py + 0.5, pz + 0.5);
                            if (d < best && !used.contains(TitanShape.key(px, py, pz))) {
                                best = d;
                                chosen.x = px;
                                chosen.y = py;
                                chosen.z = pz;
                            }
                        }
            }
            used.add(chosen.key());
            out.add(chosen);
        }
        return out;
    }

    static final int BELOW = 96;

    public static List<Cell> heap(List<List<Cell>> all, Solid g, int[] lost) {
        Map<Long, Cell> have = new HashMap<>();
        all = new ArrayList<>(all);
        all.sort(Comparator.comparingDouble(l -> l.isEmpty() ? 0 : l.get(0).b.x.y));
        for (List<Cell> l : all)
            for (Cell c : l) {
                if (!g.at(c.x, c.y, c.z) && have.putIfAbsent(c.key(), c) == null) continue;
                boolean placed = false;
                for (int r = 1; r <= 3 && !placed; r++) {
                    int bestX = 0, bestY = 0, bestZ = 0;
                    double bestScore = 1e18;
                    for (int dy = 0; dy <= r; dy++) {
                        for (int dx = -r; dx <= r; dx++) {
                            for (int dz = -r; dz <= r; dz++) {
                                if (Math.max(Math.abs(dx), Math.max(dy, Math.abs(dz))) != r)
                                    continue;
                                int nx = c.x + dx, ny = c.y + dy, nz = c.z + dz;
                                long nk = TitanShape.key(nx, ny, nz);
                                if (g.at(nx, ny, nz) || have.containsKey(nk)) continue;
                                double score = dx * dx + dz * dz + dy * 0.65;
                                if (score < bestScore) {
                                    bestScore = score;
                                    bestX = nx;
                                    bestY = ny;
                                    bestZ = nz;
                                    placed = true;
                                }
                            }
                        }
                    }
                    if (placed) {
                        c.x = bestX;
                        c.y = bestY;
                        c.z = bestZ;
                        have.put(c.key(), c);
                    }
                }
                if (!placed) lost[0]++;
            }
        for (int round = 0; round < 60; round++) {
            List<List<Cell>> hang = hanging(have, g);
            if (hang.isEmpty()) break;
            boolean moved = false;
            for (int turn = 0; turn <= hang.size(); turn++) {
                if (turn == hang.size() && moved) break;
                List<Cell> l = turn < hang.size() ? hang.get(turn) : new ArrayList<>();
                if (turn == hang.size()) {
                    for (List<Cell> o : hang) for (Cell c : o) if (have.get(c.key()) == c) l.add(c);
                    if (l.isEmpty()) break;
                }
                Set<Long> self = new HashSet<>();
                for (Cell c : l) self.add(c.key());
                int drop = BELOW;
                for (Cell c : l) {
                    long under = TitanShape.key(c.x, c.y - 1, c.z);
                    if (self.contains(under)) continue;
                    int d = 0;
                    while (d < drop && !g.at(c.x, c.y - 1 - d, c.z)) {
                        long k = TitanShape.key(c.x, c.y - 1 - d, c.z);
                        if (have.containsKey(k) && !self.contains(k)) break;
                        d++;
                    }
                    drop = Math.min(drop, d);
                }
                for (Cell c : l) have.remove(c.key());
                if (drop >= BELOW) {
                    lost[1] += l.size();
                    moved = true;
                    continue;
                }
                moved |= drop > 0;
                for (Cell c : l) {
                    c.y -= drop;
                    have.put(c.key(), c);
                }
            }
        }
        for (List<Cell> l : hanging(have, g))
            for (Cell c : l) {
                have.remove(c.key());
                lost[1]++;
            }
        List<Cell> out = new ArrayList<>(have.values());
        out.sort(Comparator.comparingInt(c -> c.y));
        return out;
    }

    static List<List<Cell>> hanging(Map<Long, Cell> have, Solid g) {
        Set<Long> ok = new HashSet<>(have.size() * 2);
        ArrayDeque<Long> todo = new ArrayDeque<>();
        for (Cell c : have.values())
            if (g.at(c.x, c.y - 1, c.z) && ok.add(c.key())) todo.add(c.key());
        flood(have, ok, todo, null);
        List<List<Cell>> out = new ArrayList<>();
        if (ok.size() < have.size())
            for (Cell c : have.values())
                if (ok.add(c.key())) {
                    List<Cell> l = new ArrayList<>();
                    l.add(c);
                    todo.add(c.key());
                    flood(have, ok, todo, l);
                    out.add(l);
                }
        out.sort(
                Comparator.comparingInt(l -> {
                    int y = 1 << 30;
                    for (Cell c : l) y = Math.min(y, c.y);
                    return y;
                }));
        return out;
    }

    private static void flood(
            Map<Long, Cell> have, Set<Long> seen, ArrayDeque<Long> todo, List<Cell> into) {
        while (!todo.isEmpty()) {
            long k = todo.poll();
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            int[][] dirs6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : dirs6) {
                long o = TitanShape.key(x + d[0], y + d[1], z + d[2]);
                Cell c = have.get(o);
                if (c != null && seen.add(o)) {
                    todo.add(o);
                    if (into != null) into.add(c);
                }
            }
        }
    }

    static final double NEAR = 3.5;

    @Nullable
    static int[] refuge(Solid full, Set<Long> hollow, Vector3d feet) {
        int x = (int) Math.floor(feet.x),
                y = (int) Math.floor(feet.y + 0.2),
                z = (int) Math.floor(feet.z);
        if (!full.at(x, y, z) && !full.at(x, y + 1, z)) return null;
        int[] best = null;
        double least = 1e9;
        boolean in = false;
        for (int a = -2; a <= 2 && !in; a++)
            for (int b = -2; b <= 2 && !in; b++)
                for (int c = -2; c <= 2 && !in; c++)
                    in = hollow.contains(TitanShape.key(x + a, y + b, z + c));
        for (int a = -3; a <= 3; a++)
            for (int c = -3; c <= 3; c++)
                for (int b = -3; b <= 3; b++) {
                    int i = x + a, j = y + b, k = z + c;
                    double d =
                            Math.hypot(Math.hypot(i + 0.5 - feet.x, k + 0.5 - feet.z), j - feet.y);
                    if (d > NEAR
                            || full.at(i, j, k)
                            || full.at(i, j + 1, k)
                            || !full.at(i, j - 1, k) && !full.at(i, j - 2, k)) continue;
                    if (in && !hollow.contains(TitanShape.key(i, j, k))) d += 4;
                    if (d < least) {
                        least = d;
                        best = new int[] {i, j, k};
                    }
                }
        if (best == null && in)
            for (long q : hollow) {
                int i = TitanShape.kx(q), j = TitanShape.ky(q), k = TitanShape.kz(q);
                double d = Math.hypot(Math.hypot(i - x, k - z), j - y);
                if (d < least
                        && d < 12
                        && !full.at(i, j, k)
                        && !full.at(i, j + 1, k)
                        && full.at(i, j - 1, k)) {
                    least = d;
                    best = new int[] {i, j, k};
                }
            }
        return best == null ? new int[0] : best;
    }

    static Set<Long> pocket(Solid full, int x, int y, int z, int most) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> todo = new ArrayDeque<>();
        long k0 = TitanShape.key(x, y, z);
        if (!full.at(x, y, z)) {
            seen.add(k0);
            todo.add(k0);
        }
        while (!todo.isEmpty() && seen.size() < most) {
            long k = todo.poll();
            int a = TitanShape.kx(k), b = TitanShape.ky(k), c = TitanShape.kz(k);
            for (int i = 0; i < 6; i++) {
                int d = a + (i == 0 ? 1 : i == 1 ? -1 : 0),
                        e = b + (i == 2 ? 1 : i == 3 ? -1 : 0),
                        f = c + (i == 4 ? 1 : i == 5 ? -1 : 0);
                if (!full.at(d, e, f) && seen.add(TitanShape.key(d, e, f)))
                    todo.add(TitanShape.key(d, e, f));
            }
        }
        return seen;
    }

    static boolean free(Set<Long> heap, Solid world, int x, int y, int z) {
        int[] lo = {1 << 30, 1 << 30}, hi = {-1 << 30, -1 << 30};
        boolean near = false;
        for (long c : heap) {
            int a = TitanShape.kx(c), b = TitanShape.kz(c);
            lo[0] = Math.min(lo[0], a);
            hi[0] = Math.max(hi[0], a);
            lo[1] = Math.min(lo[1], b);
            hi[1] = Math.max(hi[1], b);
            near |= Math.abs(a - x) <= 2 && Math.abs(b - z) <= 2 && TitanShape.ky(c) >= y - 1;
        }
        if (x < lo[0] || x > hi[0] || z < lo[1] || z > hi[1] || !near) return true;
        Solid full = (a, b, c) -> heap.contains(TitanShape.key(a, b, c)) || world.at(a, b, c);
        if (full.at(x, y, z) || full.at(x, y + 1, z)) return false;
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        todo.add(new int[] {x, y, z});
        while (!todo.isEmpty() && seen.size() < 3000) {
            int[] c = todo.poll();
            if (c[0] < lo[0] || c[0] > hi[0] || c[2] < lo[1] || c[2] > hi[1]) return true;
            for (int i = 0; i < 4; i++) {
                int a = c[0] + (i == 0 ? 1 : i == 1 ? -1 : 0),
                        b = c[1],
                        d = c[2] + (i == 2 ? 1 : i == 3 ? -1 : 0);
                if (full.at(a, b, d)) {
                    if (full.at(c[0], b + 2, c[2])) continue;
                    b++;
                }
                if (full.at(a, b, d) || full.at(a, b + 1, d)) continue;
                for (int k = 0; k < 40 && !full.at(a, b - 1, d); k++) b--;
                if (seen.add(TitanShape.key(a, b, d))) todo.add(new int[] {a, b, d});
            }
        }
        return seen.size() >= 3000;
    }

    static int[] beside(Set<Long> heap, Solid world, int x, int y, int z) {
        for (int r = 1; r <= 60; r++)
            for (int i = -r; i < r; i++)
                for (int s = 0; s < 4; s++) {
                    int a = x + (s == 0 ? i : s == 1 ? -i : s == 2 ? r : -r),
                            c = z + (s == 0 ? -r : s == 1 ? r : s == 2 ? i : -i);
                    boolean clear = true;
                    for (int p = -1; p <= 1 && clear; p++)
                        for (int q = -1; q <= 1 && clear; q++)
                            for (int b = y - 6; b <= y + 12 && clear; b++)
                                clear = !heap.contains(TitanShape.key(a + p, b, c + q));
                    if (!clear) continue;
                    for (int k = 0; k <= 12; k++)
                        for (int up = 0; up < 2; up++) {
                            int b = up == 0 ? y - k : y + k;
                            if (world.at(a, b - 1, c)
                                    && !world.at(a, b, c)
                                    && !world.at(a, b + 1, c)) return new int[] {a, b, c};
                        }
                }
        return null;
    }
}
