package com.kingtalon23.titans.body;

import com.kingtalon23.titans.physics.FootContactSolver;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.function.BooleanSupplier;

public final class KinematicRig {
    public interface Ground {
        double top(double x, double z, double near);
    }

    public static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * u * (u * (u * 6 - 15) + 10);
    }

    public static double bump(double u) {
        if (u <= 0 || u >= 1) return 0;
        double k = 4 * u * (1 - u);
        return k * k * k;
    }

    public static double lerp(double a, double b, double u) {
        return a + (b - a) * u;
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static double wrap(double a) {
        a %= Math.PI * 2;
        return a > Math.PI ? a - Math.PI * 2 : a < -Math.PI ? a + Math.PI * 2 : a;
    }

    static final class Spring {
        double x, v;

        void set(double value) {
            x = value;
            v = 0;
        }

        double to(double target, double omega, double dt) {
            double d = x - target, e = Math.exp(-omega * dt), t = (v + omega * d) * dt;
            x = target + (d + t) * e;
            v = (v - omega * t) * e;
            return x;
        }
    }

    static final class Curve {
        private double c0, c1, c2, c3, c4, c5, T = 1, t;

        void set(double x) {
            c0 = x;
            c1 = c2 = c3 = c4 = c5 = 0;
            T = 1;
            t = 1;
        }

        void plan(double target, double seconds) {
            double x = at(), v = vel(), a = acc(), h = target - x;
            T = Math.max(0.05, seconds);
            t = 0;
            c0 = x;
            c1 = v;
            c2 = a / 2;
            c3 = (20 * h - 12 * v * T - 3 * a * T * T) / (2 * T * T * T);
            c4 = (-30 * h + 16 * v * T + 3 * a * T * T) / (2 * T * T * T * T);
            c5 = (12 * h - 6 * v * T - a * T * T) / (2 * T * T * T * T * T);
        }

        double step(double dt) {
            t = Math.min(T, t + dt);
            return at();
        }

        double at() {
            return c0 + t * (c1 + t * (c2 + t * (c3 + t * (c4 + t * c5))));
        }

        double vel() {
            return t >= T ? 0 : c1 + t * (2 * c2 + t * (3 * c3 + t * (4 * c4 + t * 5 * c5)));
        }

        double acc() {
            return t >= T ? 0 : 2 * c2 + t * (6 * c3 + t * (12 * c4 + t * 20 * c5));
        }
    }

    public static final class Bone {
        public FootContactSolver sole;
        public final String name;
        public final Bone parent;
        public final Vector3d offset;
        public final Quaterniond local;
        final BooleanSupplier attached;
        public final Vector3d pos = new Vector3d();
        public final Quaterniond rot = new Quaterniond();
        final Spring pitch = new Spring(), yaw = new Spring(), roll = new Spring();

        public Bone(
                String name,
                Bone parent,
                Vector3d offset,
                Quaterniond local,
                BooleanSupplier attached) {
            this.name = name;
            this.parent = parent;
            this.offset = offset;
            this.local = local;
            this.attached = attached;
        }

        public boolean alive() {
            return attached.getAsBoolean() && (parent == null || parent.alive());
        }

        public void follow() {
            rot.set(parent.rot).mul(local);
            parent.rot.transform(offset, pos).add(parent.pos);
        }

        void read() {
            Vector3d e = local.getEulerAnglesYXZ(new Vector3d());
            pitch.set(e.x);
            yaw.set(e.y);
            roll.set(e.z);
        }

        void free(double p, double y, double r, double omega, double dt) {
            local.rotationYXZ(yaw.to(y, omega, dt), pitch.to(p, omega, dt), roll.to(r, omega, dt));
            follow();
        }
    }

    public static final class Limb {
        public final Bone upper, lower, end;
        public final Vector3d a, b;
        public final double l1, l2, len;
        final Vector3d hinge;
        boolean forwardKnee;
        final Vector3d restPole;
        private final double hingeSign;
        public final double soleY, heel, toe, half;
        public final Vector3d at = new Vector3d();
        public final Quaterniond footRot = new Quaterniond();
        public boolean loose;
        public boolean reaching;
        private final Quaterniond[] from = {
            new Quaterniond(), new Quaterniond(), new Quaterniond()
        };
        double maxForward = 60, maxBack = 60;
        public boolean busy;
        boolean away;
        public Vector3d pole;
        double quick;
        public boolean swinging, contact, support;
        int lost;
        double seen = Double.NaN;
        public double groundRef = Double.NaN, stretch;
        final Vector3d goal = new Vector3d();
        private boolean fresh;
        private double twistU, twistL, swivel;
        private final Vector3d restDir;
        private final Vector3d bend = new Vector3d();
        private final Vector3d heel0 = new Vector3d(), heel1 = new Vector3d(), to = new Vector3d();
        private final Quaterniond rot0 = new Quaterniond(), rot1 = new Quaterniond();
        private double t, dur, settle, apex, toeUp, outX, outZ;

        Limb(
                Bone upper,
                Bone lower,
                Bone end,
                Vector3d tip,
                double soleY,
                double heel,
                double toe,
                double half) {
            this.upper = upper;
            this.lower = lower;
            this.end = end;
            this.a = lower.offset;
            this.b = end != null ? end.offset : tip;
            this.soleY = soleY;
            this.heel = heel;
            this.toe = toe;
            this.half = half;
            l1 = a.length();
            l2 = b.length();
            len = l1 + l2;
            hinge = a.cross(b, new Vector3d());
            if (hinge.x < 0) hinge.negate();
            hinge.normalize();
            Vector3d d = a.add(b, new Vector3d()).normalize();
            restDir = d;
            restPole = new Vector3d(a).sub(new Vector3d(d).mul(a.dot(d))).normalize();
            hingeSign = Math.signum(new Vector3d(restPole).cross(d).dot(hinge));
        }

        public boolean alive() {
            return lower.alive() && (end == null || end.alive());
        }

        double u() {
            return dur == 0 ? 1 : Math.min(1, t / dur);
        }

        public void capture() {
            Bone e = end != null ? end : lower;
            footRot.set(e.rot);
            if (end != null) e.rot.transform(new Vector3d(0, soleY, 0), at).add(e.pos);
            else e.rot.transform(b, at).add(e.pos);
            swinging = false;
            contact = true;
            loose = reaching = false;
            groundRef = Double.NaN;
            fresh = true;
        }

        public Vector3d joint() {
            return new Vector3d(goal());
        }

        private Vector3d goal() {
            if (!swinging) {
                if (end == null) goal.set(at);
                else footRot.transform(new Vector3d(0, -soleY, 0), goal).add(at);
            }
            return goal;
        }

        void swing(
                Vector3d place,
                Quaterniond rot,
                double apexY,
                double seconds,
                double settleSeconds,
                double toesUp,
                double ox,
                double oz) {
            goal();
            to.set(place);
            rot0.set(footRot);
            rot1.set(rot);
            rot0.transform(new Vector3d(0, 0, heel), heel0).add(at);
            rot1.transform(new Vector3d(0, 0, heel), heel1).add(place);
            apex = Math.max(apexY, Math.max(heel0.y, heel1.y) + 0.2);
            t = 0;
            dur = seconds;
            settle = settleSeconds;
            toeUp = toesUp;
            outX = ox;
            outZ = oz;
            swinging = true;
            contact = false;
            reaching = loose;
            loose = false;
            if (reaching) {
                from[0].set(upper.local);
                from[1].set(lower.local);
                if (end != null) from[2].set(end.local);
                swivel = twistU = twistL = 0;
                fresh = false;
            }
        }

        void advance(double dt) {
            if (!swinging) return;
            t += dt;
            double u = u(),
                    k = clamp((heel1.y - heel0.y) / (0.15 * len), -1, 1),
                    climb = Math.max(0, k),
                    drop = Math.max(0, -k),
                    from = (0.05 + 0.13 * climb) * (1 - quick),
                    until = 0.95 - 0.13 * drop + 0.05 * quick;
            double h = ease((u - from) / (until - from)),
                    side = bump(u),
                    up = lerp(0.48 - 0.06 * climb, 0.27, quick),
                    down = lerp(0.54 + 0.06 * drop, 0.62, quick);
            double y =
                    u < 0.51
                            ? lerp(heel0.y, apex, ease(u / up))
                            : lerp(apex, heel1.y, ease((u - down) / (1 - down)));
            Vector3d heelAt =
                    new Vector3d(
                            lerp(heel0.x, heel1.x, h) + outX * side,
                            y,
                            lerp(heel0.z, heel1.z, h) + outZ * side);
            double tilt = 0;
            if (reaching) heelAt.set(heel1).add(0, 0.12 * len * (1 - ease(u)), 0);
            else if (end != null) {
                double lift = Math.max(0, y - heel0.y) / Math.max(1e-6, toe - heel);
                tilt = Math.asin(0.3 * Math.tanh(0.6 * lift / 0.3)) * (1 - ease(u / 0.55));
                tilt -= toeUp * (u < 1 ? ease((u - 0.5) / 0.45) : 1 - ease((t - dur) / settle));
            }
            Quaterniond q =
                    rot0.slerp(rot1, reaching ? 1 : ease(u), new Quaterniond()).rotateX(tilt);
            footRot.set(q);
            if (end == null) goal.set(heelAt);
            else q.transform(new Vector3d(0, -soleY, -heel), goal).add(heelAt);
            if (t >= dur) contact = true;
            if (t >= dur + settle) {
                swinging = reaching = false;
                at.set(to);
                footRot.set(rot1);
            } else q.transform(new Vector3d(0, 0, -heel), at).add(heelAt);
        }

        public Vector3d target() {
            return to;
        }

        public Quaterniond lands() {
            return new Quaterniond(rot1);
        }

        private double give;

        boolean sinking() {
            return give > 0;
        }

        public void gives(double blocks) {
            if (!(blocks > 0) || groundRef == BipedalWalker.RECHECK) return;
            give = blocks;
            groundRef -= blocks;
            if (!Double.isNaN(seen)) seen -= blocks;
        }

        public void sink(double by) {
            if (give <= 0 || swinging && !contact) return;
            by = Math.min(by, give);
            give -= by;
            at.y -= by;
            to.y -= by;
            heel1.y -= by;
            went += by;
        }

        private double went;

        double took() {
            double d = went;
            went = 0;
            return d;
        }

        public void sunk() {
            give = 0;
        }

        double reachUp(double d, double k) {
            double r = k * len;
            return d >= r ? 0 : Math.sqrt(r * r - d * d);
        }

        public void solve(Quaterniond face, double wantSwivel, double dt) {
            if (loose) {
                upper.follow();
                lower.follow();
                if (end != null) {
                    end.follow();
                    footRot.set(end.rot);
                    end.rot.transform(new Vector3d(0, soleY, 0), at).add(end.pos);
                } else lower.rot.transform(b, at).add(lower.pos);
                return;
            }
            upper.parent.rot.transform(upper.offset, upper.pos).add(upper.parent.pos);
            goal();
            if (swinging && !contact && quick > 0.05) {
                double h = Math.hypot(goal.x - upper.pos.x, goal.z - upper.pos.z),
                        least = 0.5 * len * quick,
                        top = upper.pos.y - (h >= least ? 0 : Math.sqrt(least * least - h * h)),
                        k = 0.12 * len;
                double m = clamp(0.5 + 0.5 * (goal.y - top) / k, 0, 1),
                        low = lerp(goal.y, top, m) - k * m * (1 - m);
                goal.y = lerp(goal.y, low, ease(Math.min(1, 4 * Math.min(u(), 1 - u()))));
            }
            Bone foot = end != null ? end : lower;
            double original = goal.y;
            solvePose(wantSwivel, dt, face, false);
            if (foot.sole != null) {
                double maxSoleY = Math.min(original + len * 0.42, upper.pos.y - 0.42 * len);
                double first = foot.sole.lift(foot.pos, foot.rot), lift = first;
                for (int pass = 0; pass < 8 && lift > 0 && goal.y < maxSoleY; pass++) {
                    double by = pass == 0 ? lift + 0.025 : Math.max(0.10, 1.3 * lift);
                    goal.y = Math.min(maxSoleY, goal.y + by);
                    solvePose(wantSwivel, 0, face, true);
                    lift = foot.sole.lift(foot.pos, foot.rot);
                }
                if (lift > 0.12 && !swinging) {
                    double gx = goal.x, gz = goal.z, gy = goal.y;
                    double bx = gx, bz = gz, by = gy, best = lift;
                    double dx = upper.pos.x - gx, dz = upper.pos.z - gz;
                    double dist = Math.hypot(dx, dz);
                    if (dist > 0.01) {
                        dx /= dist;
                        dz /= dist;
                    } else {
                        dx = 1;
                        dz = 0;
                    }
                    double initialSwivel = swivel;
                    Vector3d initialBend = new Vector3d(bend);
                    for (int i = 0; i < 8 && best > 0.001; i++) {
                        double angle = (i % 4) * Math.PI / 2;
                        double radius = len * (0.06 + 0.07 * (i / 4));
                        double forward = radius * Math.cos(angle), side = radius * Math.sin(angle);
                        goal.set(gx + forward * dx - side * dz, gy, gz + forward * dz + side * dx);
                        swivel = initialSwivel;
                        bend.set(initialBend);
                        solvePose(wantSwivel, 0, face, true);
                        double h = foot.sole.lift(foot.pos, foot.rot);
                        if (h < best) {
                            bx = goal.x;
                            bz = goal.z;
                            best = h;
                        }
                    }
                    goal.set(bx, by, bz);
                    swivel = initialSwivel;
                    bend.set(initialBend);
                    solvePose(wantSwivel, 0, face, true);
                    goal.x = gx;
                    goal.z = gz;
                }
                foot.sole.request(first);
                goal.y = original;
            }
        }

        private void solvePose(double wantSwivel, double dt, Quaterniond face, boolean correcting) {
            Vector3d d = goal.sub(upper.pos, new Vector3d());
            double dist = d.length();
            stretch = dist / len;
            if (dist < 1e-6) d.set(0, -1, 0);
            else d.div(dist);
            double bent = 0.93 * len, over = dist - bent;
            if (over > 0 && swinging && !contact && quick > 0.05)
                dist =
                        lerp(
                                dist,
                                bent + 0.06 * len * Math.tanh(over / (0.06 * len)),
                                bump(0.5 * Math.min(1, 4 * Math.min(u(), 1 - u()))));
            double r = clamp(dist, Math.abs(l1 - l2) * 1.001 + 1e-3, len * 0.999999);
            Vector3d p = face.transform(new Vector3d(restPole));
            new Quaterniond().rotationTo(face.transform(new Vector3d(restDir)), d).transform(p);
            if (fresh) {
                Vector3d now = new Vector3d(lower.pos).sub(upper.pos);
                now.sub(new Vector3d(d).mul(now.dot(d)));
                if (now.length() < 0.04 * len)
                    now.set(d).cross(upper.rot.transform(new Vector3d(hinge))).mul(hingeSign);
                swivel =
                        now.length() < 1e-6
                                ? 0
                                : Math.atan2(new Vector3d(p).cross(now).dot(d), p.dot(now));
            } else if (pole != null) {
                Vector3d o = new Vector3d(pole).sub(new Vector3d(d).mul(pole.dot(d)));
                Vector3d q = new Vector3d(bend).sub(new Vector3d(d).mul(bend.dot(d)));
                if (q.lengthSquared() < 1e-4) q.set(p);
                double by =
                        o.lengthSquared() < 0.02
                                ? 0
                                : Math.atan2(new Vector3d(q).cross(o).dot(d), q.dot(o))
                                        * (1 - Math.exp(-8 * dt));
                by = clamp(by, -0.3, 0.3);
                q.rotateAxis(by, d.x, d.y, d.z);
                swivel = Math.atan2(new Vector3d(p).cross(q).dot(d), p.dot(q));
            } else swivel = wantSwivel + (swivel - wantSwivel) * Math.exp(-2.5 * dt);
            if (forwardKnee) {
                swivel = clamp(swivel, -0.22, 0.22);
                face.transform(p.set(0, 0, 1));
                p.fma(-p.dot(d), d);
                if (p.lengthSquared() < 1e-6) face.transform(p.set(0, 1, 0));
                p.normalize();
            }
            p.rotateAxis(swivel, d.x, d.y, d.z);
            p.sub(new Vector3d(d).mul(p.dot(d))).normalize();
            bend.set(p);
            double c = clamp((l1 * l1 + r * r - l2 * l2) / (2 * l1 * r), -1, 1),
                    s = Math.sqrt(1 - c * c);
            Vector3d mid = new Vector3d(d).mul(l1 * c).add(new Vector3d(p).mul(l1 * s));
            Vector3d tail = new Vector3d(d).mul(r).sub(mid).normalize();
            Vector3d n = new Vector3d(p).cross(d).mul(hingeSign).normalize();
            Quaterniond ru = turn(a, hinge, new Vector3d(mid).normalize(), n),
                    rl = turn(b, hinge, tail, n);
            Vector3d au = new Vector3d(a).normalize(), al = new Vector3d(b).normalize();
            if (fresh) {
                fresh = false;
                twistU = around(ru, upper.rot, au);
                twistL = around(rl, lower.rot, al);
            }
            double fade = Math.exp(-2.5 * dt);
            twistU *= fade;
            twistL *= fade;
            ru.rotateAxis(twistU, au);
            rl.rotateAxis(twistL, al);
            double w = reaching && !correcting ? ease(u() / 0.95) : 1;
            settleTo(
                    upper,
                    upper.local.set(upper.parent.rot).conjugate().mul(ru).normalize(),
                    from[0],
                    w);
            Quaterniond qu = new Quaterniond(ru);
            settleTo(lower, lower.local.set(qu).conjugate().mul(rl).normalize(), from[1], w);
            if (end != null)
                settleTo(end, end.local.set(rl).conjugate().mul(footRot).normalize(), from[2], w);
        }

        private static void settleTo(Bone bone, Quaterniond solved, Quaterniond old, double w) {
            if (w < 1) bone.local.set(old.slerp(new Quaterniond(solved), w, new Quaterniond()));
            bone.follow();
        }

        private static double around(Quaterniond solved, Quaterniond now, Vector3d axis) {
            Quaterniond d = new Quaterniond(solved).conjugate().mul(now);
            return wrap(2 * Math.atan2(d.x * axis.x + d.y * axis.y + d.z * axis.z, d.w));
        }

        private static Quaterniond turn(
                Vector3d restDir, Vector3d restHinge, Vector3d dir, Vector3d n) {
            return new Quaterniond()
                    .setFromNormalized(
                            frame(dir, n)
                                    .mul(
                                            frame(new Vector3d(restDir).normalize(), restHinge)
                                                    .transpose()));
        }

        private static Matrix3d frame(Vector3d d, Vector3d n) {
            return new Matrix3d(n, d, n.cross(d, new Vector3d()));
        }
    }

    private KinematicRig() {}
}
