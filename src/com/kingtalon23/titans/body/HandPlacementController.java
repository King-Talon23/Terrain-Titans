package com.kingtalon23.titans.body;

import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

final class HandPlacementController {
    private static final class Hand {
        final Limb l;
        double thick;
        boolean own, set, free;
        double t, takes = 0.5, look, low = 0.3;
        final Vector3d place = new Vector3d(), from = new Vector3d();
        final Quaterniond rot = new Quaterniond();

        Hand(Limb l) {
            this.l = l;
        }
    }

    private final BipedalWalker w;
    private final double s, q;
    private final List<Hand> all;

    HandPlacementController(BipedalWalker w) {
        this.w = w;
        s = w.scale;
        q = Math.sqrt(s);
        all = List.of(new Hand(w.armL), new Hand(w.armR));
        for (Hand h : all) {
            double[] d = w.around(h.l.lower, new Vector3d(h.l.b).normalize());
            h.thick = d.length == 0 ? 2 * s : d[(int) (0.7 * (d.length - 1))];
        }
    }

    private Hand of(Limb l) {
        for (Hand h : all) if (h.l == l) return h;
        return null;
    }

    boolean has(Limb l) {
        Hand h = of(l);
        return h != null && h.own;
    }

    double stretched() {
        double x = 0;
        for (Hand h : all)
            if (h.l.alive() && !h.l.busy && (h.own ? h.set : h.l.support))
                x = Math.max(x, h.l.upper.pos.distance(h.l.at) / h.l.len);
        return x;
    }

    boolean settled() {
        for (Hand h : all) if (h.own && !h.set && !h.free && h.l.support) return false;
        return true;
    }

    void clear() {
        for (Hand h : all) h.own = h.set = false;
    }

    void hold() {
        for (Hand h : all)
            if (h.l.alive()
                    && !h.l.busy
                    && !h.l.swinging
                    && (h.own ? h.set : h.l.support && !h.l.loose)) {
                h.own = h.set = true;
                h.free = false;
                h.place.set(h.l.at);
                h.rot.set(h.l.footRot);
            }
    }

    void tick(double dt, Ground world) {
        boolean down = w.lying() && (!w.rolling() || w.rollsOut());
        for (Hand h : all) {
            Limb l = h.l;
            if (!l.alive() || l.busy || !down && !w.rises()) {
                let(h);
                continue;
            }
            if (!down) {
                if (!h.own) continue;
                l.upper.follow();
                if (l.support) {
                    l.at.set(h.place);
                    l.footRot.set(h.rot);
                    l.loose = l.swinging = false;
                    l.contact = true;
                    l.groundRef = h.place.y;
                    h.own = h.set = false;
                } else if (!h.set) let(h);
                else {
                    Vector3d d = new Vector3d(h.place).sub(l.upper.pos);
                    double far = d.length(), most = 0.97 * l.len;
                    l.contact = far <= most;
                    l.at.set(d.mul(Math.min(1, most / far))).add(l.upper.pos);
                }
                continue;
            }
            if (l.swinging) {
                h.own = h.set = false;
                continue;
            }
            if (!h.own) {
                if (w.flat() && l.support && !l.loose && l.groundRef != BipedalWalker.RECHECK)
                    continue;
                boolean stood =
                        l.support
                                && !l.loose
                                && l.groundRef != BipedalWalker.RECHECK
                                && !w.flat()
                                && Math.abs(
                                                w.beyond(world).top(l.at.x, l.at.z, w.groundY())
                                                        - l.at.y)
                                        < s;
                l.took();
                h.own = true;
                h.set = stood;
                h.free = false;
                h.t = 0;
                h.takes = w.flat() ? 0.8 : 0.5;
                h.look = 0;
                h.low = 0.3;
                if (stood) {
                    h.place.set(l.at);
                    h.rot.set(l.footRot);
                }
                l.capture();
                h.from.set(w.root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos)));
            }
            h.t += dt;
            h.look -= dt;
            l.upper.follow();
            double far = l.upper.pos.distance(h.place);
            if (h.set && (far > 0.985 * l.len)) {
                h.set = false;
                h.t = 0;
                h.takes = 0.8;
                h.look = 0;
                h.from.set(w.root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos)));
            }
            if (!h.set && h.look <= 0) {
                h.look = 0.25;
                h.free = !find(h, world);
            }
            if (h.set) {
                h.place.y -= l.took();
                l.at.set(h.place);
                l.contact = true;
                l.loose = false;
                l.groundRef = h.place.y;
                if (w.flat() && l.support) {
                    h.own = h.set = false;
                    w.rests();
                }
                continue;
            }
            double e = KinematicRig.ease(h.t / (h.takes * q));
            Vector3d to = h.free ? hang(h) : new Vector3d(h.place).sub(l.upper.pos),
                    from = w.root.rot.transform(new Vector3d(h.from));
            double a = from.length(), b = Math.min(to.length(), 0.97 * l.len);
            if (a < 1e-3) from.set(0, -1, 0);
            else from.div(a);
            if (to.lengthSquared() < 1e-6) to.set(0, -1, 0);
            else to.normalize();
            Vector3d d =
                    new Quaterniond()
                            .slerp(new Quaterniond().rotationTo(from, to), e)
                            .transform(from)
                            .mul(KinematicRig.lerp(a, b, e))
                            .add(l.upper.pos);
            double g = h.free ? Double.NaN : w.beyond(world).top(d.x, d.z, h.place.y);
            if (!Double.isNaN(g) && d.y < g) d.y = g;
            l.at.set(d);
            l.loose = false;
            l.contact = false;
            l.groundRef = Double.NaN;
            if (!h.free && e >= 1 && l.upper.pos.distance(h.place) < 0.975 * l.len
                    || !h.free && d.distance(h.place) < 0.05 * s) {
                h.set = true;
                l.took();
                l.at.set(h.place);
                l.contact = true;
                w.onFootLanded.accept(l, 0.0);
            }
        }
    }

    private void let(Hand h) {
        if (h.own && !h.l.busy && h.l.alive()) {
            if (h.l.support) {
                h.l.groundRef = BipedalWalker.RECHECK;
                h.l.loose = true;
            } else h.l.away = true;
        }
        h.own = h.set = false;
    }

    private Vector3d out(Limb l) {
        Vector3d o = w.root.rot.transform(new Vector3d(Math.signum(l.upper.offset.x), 0, 0)),
                z = w.root.rot.transform(new Vector3d(0, 0, 1));
        double k = w.flat() ? Math.abs(o.y) : 0;
        if (!w.flat())
            return new Vector3d(
                    Math.signum(l.upper.offset.x) * Math.cos(w.yaw()),
                    0,
                    -Math.signum(l.upper.offset.x) * Math.sin(w.yaw()));
        o.y = 0;
        z.y = 0;
        o.mul(1 - k).add(z.mul(k));
        return o.lengthSquared() < 1e-4
                ? new Vector3d(Math.cos(w.yaw()), 0, -Math.sin(w.yaw()))
                : o.normalize();
    }

    private boolean find(Hand h, Ground world) {
        Limb l = h.l;
        Vector3d f = new Vector3d(Math.sin(w.yaw()), 0, Math.cos(w.yaw())),
                o = out(l),
                at = new Vector3d(l.upper.pos);
        double y = w.groundY() + 0.35 * l.len;
        if (!w.flat()) {
            double up = l.upper.offset.y - w.pelvis.y, side = l.upper.offset.x - w.pelvis.x;
            at.set(w.centre())
                    .add(
                            f.x * up + side * Math.cos(w.yaw()),
                            0,
                            f.z * up - side * Math.sin(w.yaw()));
        } else y = l.upper.pos.y;
        double best = 1e9;
        Ground deep = w.beyond(world);
        for (double[] k :
                new double[][] {
                    {0.5, 0.26},
                    {0.4, 0.26},
                    {0.6, 0.2},
                    {0.5, 0.45},
                    {0.3, 0.45},
                    {0.7, 0.1},
                    {0.2, 0.6},
                    {0, 0.6},
                    {0.5, 0},
                    {-0.2, 0.6}
                }) {
            double x = at.x + (f.x * k[0] + o.x * k[1]) * l.len,
                    z = at.z + (f.z * k[0] + o.z * k[1]) * l.len;
            BipedalFallRecovery.Spot p = w.footing(deep, l, x, z, w.yaw(), w.groundY());
            if (Double.isNaN(p.y)) continue;
            double up = Math.max(0, y - p.y),
                    reach =
                            Math.sqrt(up * up + (k[0] * k[0] + k[1] * k[1]) * l.len * l.len)
                                    / l.len;
            if (reach > 0.93 || p.y > y + 0.2 * l.len) continue;
            double cost =
                    p.rough / s
                            + 0.5 * Math.abs(p.y - w.groundY()) / s
                            + 6 * Math.hypot(k[0] - 0.5, k[1] - 0.26);
            if (cost < best) {
                best = cost;
                h.place.set(p.x, p.y, p.z);
                h.rot.set(p.rot);
            }
        }
        return best < 1e8;
    }

    private Vector3d hang(Hand h) {
        return new Vector3d(out(h.l))
                .mul(0.2)
                .add(0.1 * Math.sin(w.yaw()), -1, 0.1 * Math.cos(w.yaw()))
                .normalize(0.93 * h.l.len);
    }

    Vector3d rest(Limb l, Ground world) {
        Hand h = of(l);
        Vector3d hand = l.at, d = new Vector3d(hand).sub(l.upper.pos);
        double r = KinematicRig.clamp(d.length(), Math.abs(l.l1 - l.l2) + 1e-3, 0.999 * l.len);
        if (d.lengthSquared() < 1e-6) return w.elbow(l);
        d.normalize();
        Vector3d o = out(l);
        o.sub(new Vector3d(d).mul(o.dot(d)));
        if (o.lengthSquared() < 1e-3) return w.elbow(l);
        o.normalize();
        Vector3d u = new Vector3d(d).cross(o);
        if (u.y < 0) u.negate();
        double c = KinematicRig.clamp((l.l1 * l.l1 + r * r - l.l2 * l.l2) / (2 * l.l1 * r), -1, 1),
                k = Math.sqrt(1 - c * c) * l.l1,
                pick = Math.PI / 2;
        if (h.free) pick = -0.6;
        else
            for (double a = -1.0; a < 1.55; a += 0.12) {
                Vector3d e =
                        new Vector3d(l.upper.pos)
                                .add(new Vector3d(d).mul(l.l1 * c))
                                .add(new Vector3d(o).mul(k * Math.cos(a)))
                                .add(new Vector3d(u).mul(k * Math.sin(a)));
                boolean clear = true;
                for (double f : new double[] {0, 0.35, 0.7}) {
                    Vector3d p = new Vector3d(e).lerp(hand, f);
                    double g = world.top(p.x, p.z, hand.y);
                    clear &= Double.isNaN(g) || p.y - h.thick * (1 - 0.6 * f) >= g - 0.3;
                }
                if (clear) {
                    pick = a;
                    break;
                }
            }
        h.low = pick;
        return new Vector3d(o).mul(Math.cos(h.low)).add(new Vector3d(u).mul(Math.sin(h.low)));
    }
}
