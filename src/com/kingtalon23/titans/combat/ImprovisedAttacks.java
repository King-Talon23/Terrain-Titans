package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.combat.MoveLibrary.Event;
import com.kingtalon23.titans.combat.MoveLibrary.Key;
import com.kingtalon23.titans.combat.MoveLibrary.Move;
import com.kingtalon23.titans.combat.MoveLibrary.Space;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class ImprovisedAttacks {
    public record Plan(String name, Move move, Limb limb, boolean stump, int dir, double weight) {}

    public static final java.util.Set<String> NAMES =
            new java.util.LinkedHashSet<>(
                    List.of(
                            "fist",
                            "swipe",
                            "stump",
                            "stomp",
                            "kick",
                            "headbutt",
                            "drop",
                            "roll",
                            "rock",
                            "buck",
                            "slap",
                            "brush",
                            "swat",
                            "shield"));

    public static double limit(String name, double d) {
        return MoveLibrary.rule("improvised", name, d);
    }

    public static List<Plan> plans(
            BipedalWalker w, Vector3d target, boolean rider, Ground world, Random rng) {
        List<Plan> out = new ArrayList<>();
        double s = w.scale;
        if (rider) {
            if (w.lying())
                out.add(new Plan("rock", rock(rng), null, false, rng.nextBoolean() ? 1 : -1, 2));
            else out.add(new Plan("buck", buck(rng), null, false, 0, 2));
            if (w.lying())
                out.add(new Plan("roll", roll(rng), null, false, rng.nextBoolean() ? 1 : -1, 1));
            return out;
        }
        for (Limb l : w.limbs()) {
            boolean leg = l.end != null, stump = !l.alive();
            if (!l.upper.alive() || !w.spare(l) || !w.room(l, target)) continue;
            if (stump) {
                add(out, w, "stump", stump(rng), l, true, target, world, 1);
                continue;
            }
            if (leg && !w.lying()) {
                add(out, w, "stomp", stomp(rng), l, false, target, world, 1.2);
                add(out, w, "kick", kick(rng, false), l, false, target, world, 1);
            } else if (leg) add(out, w, "kick", kick(rng, true), l, false, target, world, 1);
            else {
                add(out, w, "fist", fist(rng, w), l, false, target, world, 1.5);
                if (w.lying())
                    add(
                            out,
                            w,
                            "swipe",
                            swipe(rng, side(w, l, target)),
                            l,
                            false,
                            target,
                            world,
                            1.3);
            }
        }
        Vector3d d = new Vector3d(target).sub(w.middle()),
                f = new Vector3d(Math.sin(w.yaw()), 0, Math.cos(w.yaw()));
        double ahead = d.x * f.x + d.z * f.z, left = d.x * f.z - d.z * f.x;
        if (w.lying()) {
            if (w.head.alive()
                    && w.prone()
                    && new Vector3d(target).sub(w.face()).mul(1, 0, 1).length()
                            < limit("headReach", 9) * s)
                out.add(new Plan("headbutt", headbutt(rng), null, false, 0, 1));
            boolean bare = w.supports().isEmpty();
            double side = Math.abs(left);
            boolean under = side < limit("rockReach", 11) * s && Math.abs(ahead) < 18 * s;
            if (under)
                out.add(
                        new Plan(
                                "rock",
                                rock(rng),
                                null,
                                false,
                                left > 0 ? -1 : 1,
                                out.isEmpty() ? 1 : 0.3));
            if (bare
                    || under
                    || side > 3 * s
                            && side < limit("rollReach", 50) * s
                            && Math.abs(ahead) < 0.8 * side + 16 * s)
                out.add(
                        new Plan(
                                "roll", roll(rng), null, false, left > 0 ? -1 : 1, bare ? 2 : 0.8));
        } else if (w.mode == BipedalWalker.Mode.KNEEL
                && ahead > 4 * s
                && ahead < limit("dropReach", 34) * s
                && Math.abs(left) < 0.35 * ahead + 5 * s) {
            boolean free = false;
            for (Plan p : out) free |= p.limb != null;
            out.add(new Plan("drop", drop(rng), null, false, 0, free ? 0.25 : 1.5));
        }
        return out;
    }

    static double comes(BipedalWalker k, double waited) {
        return comes(comes(k), waited);
    }

    static double comes(double near, double waited) {
        return near * Math.max(0.4, Math.min(1, 1.2 - 0.2 * waited));
    }

    static double slack(double waited) {
        return waited > 1 ? 1 : 4;
    }

    public static double comes(BipedalWalker w) {
        if (w.mode == BipedalWalker.Mode.STAND && !w.armL.alive() && !w.armR.alive()) return 9;
        return w.lying()
                ? w.supports().isEmpty() ? 20 : 42
                : w.mode == BipedalWalker.Mode.KNEEL ? 20 : 25;
    }

    private static void add(
            List<Plan> out,
            BipedalWalker w,
            String name,
            Move m,
            Limb l,
            boolean stump,
            Vector3d target,
            Ground world,
            double weight) {
        KeyframedAttack probe = new KeyframedAttack(m, w, l, stump, target, world);
        double miss = Math.hypot(probe.strike.x - target.x, probe.strike.z - target.z),
                high = Math.abs(probe.strike.y - target.y),
                more = 1 + KinematicRig.clamp((w.waited - 3) / 4, 0, 1.5);
        if (miss < more * limit("miss", 2.5) * w.scale
                && probe.missed < more * limit("miss", 2.5) * w.scale
                && high < more * 7 * w.scale)
            out.add(new Plan(name, m, l, stump, 0, weight * (stump ? 0.8 : 1)));
    }

    public record Slap(Plan plan, Vector3d outward, Limb on) {}

    public static List<Slap> slaps(BipedalWalker w, Vector3d spot, String part, Random rng) {
        double s = w.scale;
        Limb on = null;
        Vector3d axis = new Vector3d();
        for (Limb l : w.limbs())
            if (l.upper.alive()
                    && (l.upper.name.equals(part)
                            || l.lower.name.equals(part)
                            || l.end != null && l.end.name.equals(part))) {
                on = l;
                axis(l, spot, axis);
            }
        Vector3d hips = w.root.rot.transform(new Vector3d(w.pelvis)).add(w.root.pos);
        if (on == null) axis.set(near(spot, hips, w.neck()));
        Vector3d ahead = w.root.rot.transform(new Vector3d(0, 0, 1)),
                out = new Vector3d(spot).sub(axis),
                in = w.root.rot.transformInverse(new Vector3d(spot).sub(w.root.pos));
        if (out.lengthSquared() < 1e-3) out.set(ahead);
        out.normalize();
        List<Slap> all = new ArrayList<>();
        if (on == null && w.root.rot.transformInverse(new Vector3d(out)).z < -0.5 && in.z < 0)
            return all;
        for (Limb l : w.limbs()) {
            if (l.end != null
                    || l == on
                    || !l.alive()
                    || !w.spare(l)
                    || w.mode == BipedalWalker.Mode.KNEEL && l.support && w.supports().size() < 3)
                continue;
            boolean held = on != null && on.end == null && on.alive() && !on.support && !w.lying();
            if (on != null && on.end == null && on.alive() && !held) continue;
            if (held
                    && new Vector3d(on.lower.pos)
                                    .sub(on.upper.pos)
                                    .dot(new Vector3d(spot).sub(on.upper.pos))
                            < 0.4 * on.upper.pos.distanceSquared(on.lower.pos)) continue;
            if (!held) {
                Vector3d
                        side =
                                w.root.rot.transform(
                                        new Vector3d(Math.signum(l.upper.offset.x), 0, 0)),
                        at = new Vector3d(spot).fma(2 * s, out);
                if (on != null
                        && out.dot(new Vector3d(l.upper.pos).fma(0.5 * l.len, ahead).sub(axis)) < 0)
                    at.set(axis).fma(6 * s, ahead);
                if (spot.distance(l.upper.pos) < 7 * s
                        || at.distance(l.upper.pos) > 0.93 * l.len
                        || w.lying() && side.y < -0.5) continue;
                boolean through = false;
                double far = at.distance(l.upper.pos);
                for (double u = 0.3; u < 1; u += 0.1) {
                    Vector3d q = new Vector3d(l.upper.pos).lerp(at, u);
                    through |=
                            (1 - u) * far > limit("slapNear", 8) * s
                                    && near(q, hips, w.neck()).distance(q)
                                            < limit("slapClear", 6.5) * s;
                }
                if (through) continue;
            }
            all.add(new Slap(new Plan("slap", slap(rng, held), l, false, 0, 2), out, on));
        }
        return all;
    }

    static double axis(Limb l, Vector3d spot, Vector3d out) {
        Vector3d a = l.upper.pos,
                b =
                        l.alive()
                                ? l.lower.pos
                                : l.upper.rot.transform(new Vector3d(l.a)).add(l.upper.pos),
                p = near(spot, a, b),
                q = l.alive() ? near(spot, b, l.joint()) : p;
        return out.set(q.distance(spot) < p.distance(spot) ? q : p).distance(spot);
    }

    private static Vector3d near(Vector3d p, Vector3d a, Vector3d b) {
        Vector3d d = new Vector3d(b).sub(a);
        return d.mul(
                        KinematicRig.clamp(
                                new Vector3d(p).sub(a).dot(d) / Math.max(1e-9, d.lengthSquared()),
                                0,
                                1))
                .add(a);
    }

    private static Move slap(Random r, boolean held) {
        double a = v(r, 0.85, 0.1), b = a + 0.1, c = b + v(r, 0.32, 0.1);
        Move m = move("slap", c + 1.35, a, b, c, 1.6, b + 0.06, c + 0.05);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(0.5 * a, MoveLibrary.PASS, Space.BODY, 0.5, -0.25, 0.6));
        m.arm.add(key(a, MoveLibrary.STOP, Space.THROUGH, 0, 13, 0));
        m.arm.add(key(b, MoveLibrary.STOP, Space.THROUGH, 0, 14, 0));
        m.arm.add(key(c, MoveLibrary.HIT, Space.THROUGH, 0, 1.5, 0));
        m.arm.add(key(c + 0.3, MoveLibrary.STOP, Space.THROUGH, 0, 1.5, 0));
        m.arm.add(key(c + 0.8, MoveLibrary.PASS, Space.BODY, 0.7, -0.1, 0.45));
        m.arm.add(key(c + 1.35, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -2, -3, -2, 0, 6));
        m.body.add(body(c, 3, 4, 2, 0, 12));
        m.body.add(body(c + 0.3, 3, 4, 2, 0, 12));
        m.body.add(body(c + 1.35, 0, 0, 0, 0, 0));
        if (held) {
            m.other.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            m.other.add(key(a, MoveLibrary.STOP, Space.BODY, -0.62, -0.24, 0.62));
            m.other.add(key(c, MoveLibrary.STOP, Space.BODY, -0.62, -0.24, 0.62));
            m.other.add(key(c + 0.35, MoveLibrary.STOP, Space.BODY, -0.55, -0.4, 0.58));
            m.other.add(key(c + 1.35, MoveLibrary.STOP, Space.START, 0, 0, 0));
        }
        m.events.add(new Event(c, "slap"));
        return m;
    }

    static Slap touch(Slap g) {
        boolean held = !g.plan.move.other.isEmpty();
        Move m = move("touch", 6.8, 1.4, 1.5, 2.2, 1, 98, 99);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(0.8, MoveLibrary.PASS, Space.BODY, 0.5, -0.35, 0.55));
        m.arm.add(key(1.5, MoveLibrary.STOP, Space.THROUGH, 0, 11, 0));
        m.arm.add(key(2.3, MoveLibrary.STOP, Space.THROUGH, 0, 5, 0));
        m.arm.add(key(3.3, MoveLibrary.STOP, Space.THROUGH, 0, 5.8, 0));
        m.arm.add(key(4.6, MoveLibrary.STOP, Space.THROUGH, 0, 5, 0));
        m.arm.add(key(5.6, MoveLibrary.PASS, Space.BODY, 0.6, -0.3, 0.45));
        m.arm.add(key(6.8, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(2.3, 6, 3, 2, 0, 14));
        m.body.add(body(4.6, 7, 3, 2, 0, 16));
        m.body.add(body(6.8, 0, 0, 0, 0, 0));
        if (held) {
            m.other.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            m.other.add(key(1.5, MoveLibrary.STOP, Space.BODY, -0.62, -0.24, 0.62));
            m.other.add(key(4.6, MoveLibrary.STOP, Space.BODY, -0.6, -0.28, 0.62));
            m.other.add(key(6.8, MoveLibrary.STOP, Space.START, 0, 0, 0));
        }
        return new Slap(new Plan("touch", m, g.plan.limb, false, 0, 1), g.outward, g.on);
    }

    static Plan pick(List<Plan> all, String last, Random rng) {
        double sum = 0;
        for (Plan p : all) sum += p.name.equals(last) ? 1e-6 : p.weight;
        double q = rng.nextDouble() * sum;
        for (Plan p : all) if ((q -= p.name.equals(last) ? 1e-6 : p.weight) <= 0) return p;
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    public static KeyframedAttack start(BipedalWalker w, Plan p, Vector3d target) {
        Limb l = p.limb;
        if (l == null) l = w.armL.alive() || !w.armR.alive() ? w.armL : w.armR;
        KeyframedAttack a = new KeyframedAttack(p.move, w, l, p.stump, target, null);
        a.dir = p.dir;
        a.body = p.limb == null;
        return a;
    }

    private static double v(Random r, double x, double by) {
        return x * (1 + by * (2 * r.nextDouble() - 1));
    }

    private static Move move(
            String name,
            double end,
            double lock,
            double from,
            double to,
            double power,
            double hitFrom,
            double hitTo) {
        Move m = new Move();
        m.name = name;
        m.made = true;
        m.end = end;
        m.lock = lock;
        m.strikeFrom = from;
        m.strikeTo = to;
        m.power = power;
        m.hitFrom = hitFrom;
        m.hitTo = hitTo;
        m.far = 99;
        m.angle = 180;
        return m;
    }

    private static Key key(double t, int how, Space s, double a, double b, double c) {
        return new Key(t, how, s, new double[] {a, b, c, 0});
    }

    private static Key body(
            double t, double pitch, double yaw, double roll, double lean, double head) {
        return new Key(
                t,
                MoveLibrary.STOP,
                Space.BODY,
                new double[] {pitch, yaw, roll, 0, 0, 0, lean, head, 0});
    }

    private static void leans(Move m) {
        m.leanPitch = 30;
        m.leanDrop = 0.36;
        m.leanAhead = 0.12;
        m.leanYaw = -8;
    }

    private static Move fist(Random r, BipedalWalker w) {
        double a = v(r, 1.05, 0.08),
                b = a + 0.12,
                c = b + v(r, 0.5, 0.08),
                up = v(r, w.lying() ? 0.82 : 0.5, 0.08);
        Move m = move("fist", c + 1.5, a, b, c, 1.5, b + 0.12, c + 0.03);
        leans(m);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(0.5 * a, MoveLibrary.PASS, Space.AIM, 0.62, w.lying() ? 0.35 : -0.05, 0.3));
        m.arm.add(key(a, MoveLibrary.STOP, Space.AIM, v(r, 0.12, 0.3), up, -0.22));
        m.arm.add(key(b, MoveLibrary.STOP, Space.AIM, 0.12, up + 0.02, -0.27));
        m.arm.add(
                key(
                        b + 0.45 * (c - b),
                        MoveLibrary.PASS,
                        Space.AIM,
                        0.08,
                        w.lying() ? 0.62 : 0.5,
                        0.5));
        m.arm.add(key(c, MoveLibrary.HIT, Space.THROUGH, 0, 0.3, 0));
        m.arm.add(key(c + 0.5, MoveLibrary.STOP, Space.THROUGH, 0, 0.3, 0));
        m.arm.add(key(c + 1.5, MoveLibrary.STOP, Space.HOME, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, w.lying() ? -3 : -6, -6, 0, 0.15, -6));
        m.body.add(body(c, 2, 5, 0, 1, 10));
        m.body.add(body(c + 0.5, 2, 5, 0, 1, 10));
        m.body.add(body(c + 1.5, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(c, "impact"));
        return m;
    }

    private static int side(BipedalWalker w, Limb l, Vector3d target) {
        Vector3d d = new Vector3d(target).sub(l.upper.pos),
                f = new Vector3d(w.middle()).sub(l.upper.pos);
        return d.x * f.z - d.z * f.x > 0 ? 1 : -1;
    }

    public static Plan dive(Random rng) {
        return new Plan("drop", drop(rng), null, false, 0, 1);
    }

    public static List<Plan> air(BipedalWalker w, String what, Vector3d at, Random rng) {
        List<Plan> all = new ArrayList<>();
        double s = w.scale;
        boolean swat = what.equals("swat");
        for (Limb l : w.limbs()) {
            if (l.end != null || !l.alive() || l.support || !w.spare(l) || w.lying()) continue;
            Vector3d d = new Vector3d(at).sub(l.upper.pos),
                    in = w.root.rot.transformInverse(new Vector3d(d));
            double far = d.length(), own = in.x * Math.signum(l.upper.offset.x);
            if (far < 5 * s
                    || far > (swat ? limit("airReach", 0.97) : 2.6) * l.len
                    || in.z < -0.3 * far
                    || own < -0.6 * far) continue;
            all.add(
                    new Plan(
                            what,
                            swat ? swat(rng, side(w, l, at)) : shield(rng),
                            l,
                            false,
                            0,
                            1 / far));
        }
        all.sort((p, q) -> Double.compare(q.weight, p.weight));
        return all;
    }

    private static Move swat(Random r, int from) {
        double a = v(r, 0.72, 0.06),
                b = a + 0.08,
                c = b + v(r, 0.26, 0.06),
                d = c + 0.2,
                far = v(r, 12, 0.1) * from;
        Move m = move("swat", d + 1.6, a, b, c, 1.6, c - 0.07, c + 0.06);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(a, MoveLibrary.STOP, Space.THROUGH, far, 2, -5));
        m.arm.add(key(b, MoveLibrary.STOP, Space.THROUGH, 1.06 * far, 2, -5.5));
        m.arm.add(key(c, MoveLibrary.PASS, Space.THROUGH, 0, 0, 0));
        m.arm.add(key(d, MoveLibrary.STOP, Space.THROUGH, -0.4 * far, 1, 3));
        m.arm.add(key(d + 0.75, MoveLibrary.PASS, Space.BODY, 0.6, -0.45, 0.75));
        m.arm.add(key(d + 1.6, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -5, 15, 5, 0.1, -5));
        m.body.add(body(b, -4, 13, 4, 0.1, -3));
        m.body.add(body(c, 2, -6, -3, 0.15, 3));
        m.body.add(body(d + 0.12, 3, -19, -6, 0.15, 5));
        m.body.add(body(d + 1.0, 1, 3, 1, 0, 2));
        m.body.add(body(d + 1.6, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(b, "whoosh"));
        return m;
    }

    private static Move shield(Random r) {
        double a = v(r, 0.55, 0.08), d = a + v(r, 1.5, 0.15);
        Move m = move("shield", d + 1.2, 9, 9, 9, 1, 98, 99);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(a, MoveLibrary.STOP, Space.THROUGH, 0, 1, 0));
        m.arm.add(key(d, MoveLibrary.STOP, Space.THROUGH, 0, 0, 0));
        m.arm.add(key(d + 1.2, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -9, -11, -4, 0, -9));
        m.body.add(body(0.5 * (a + d), -7, -8, -3, 0, -5));
        m.body.add(body(d, -8, -10, -4, 0, -4));
        m.body.add(body(d + 1.2, 0, 0, 0, 0, 0));
        return m;
    }

    static Slap brush(Slap g) {
        boolean held = !g.plan.move.other.isEmpty();
        Move m = move("brush", 4.6, 98, 1.5, 3.2, 1, 1.5, 3.3);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(0.7, MoveLibrary.PASS, Space.BODY, 0.5, -0.3, 0.55));
        m.arm.add(key(1.4, MoveLibrary.STOP, Space.THROUGH, 7, 8, 0));
        m.arm.add(key(1.9, MoveLibrary.PASS, Space.THROUGH, 0, 2.3, 0));
        m.arm.add(key(2.3, MoveLibrary.STOP, Space.THROUGH, -7, 7, 0));
        m.arm.add(key(2.8, MoveLibrary.PASS, Space.THROUGH, 0, 2.3, 0));
        m.arm.add(key(3.2, MoveLibrary.STOP, Space.THROUGH, 7, 8, 0));
        m.arm.add(key(3.9, MoveLibrary.PASS, Space.BODY, 0.6, -0.3, 0.45));
        m.arm.add(key(4.6, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(1.3, 7, 8, 4, 0.1, 18));
        m.body.add(body(2.2, 8, -6, -3, 0.1, 20));
        m.body.add(body(3.4, 7, 5, 3, 0.1, 16));
        m.body.add(body(4.6, 0, 0, 0, 0, 0));
        if (held) {
            m.other.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            m.other.add(key(1.3, MoveLibrary.STOP, Space.BODY, -0.62, -0.24, 0.62));
            m.other.add(key(3.2, MoveLibrary.STOP, Space.BODY, -0.6, -0.28, 0.62));
            m.other.add(key(4.6, MoveLibrary.STOP, Space.START, 0, 0, 0));
        }
        return new Slap(new Plan("brush", m, g.plan.limb, false, 0, 1), g.outward, g.on);
    }

    private static Move swipe(Random r, int from) {
        double a = v(r, 1.0, 0.08),
                b = a + 0.12,
                c = b + v(r, 0.42, 0.08),
                d = c + 0.26,
                far = v(r, 13, 0.15) * from;
        Move m = move("swipe", d + 1.3, a, b, d, 1.5, b + 0.1, d);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(a, MoveLibrary.STOP, Space.THROUGH, far, 6, -3));
        m.arm.add(key(b, MoveLibrary.STOP, Space.THROUGH, 1.06 * far, 6, -3.5));
        m.arm.add(key(c, MoveLibrary.PASS, Space.THROUGH, 0, 1, 0));
        m.arm.add(key(d, MoveLibrary.STOP, Space.THROUGH, -0.75 * far, 2, -3));
        m.arm.add(key(d + 1.3, MoveLibrary.STOP, Space.HOME, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, 0, 0, 3, 0, -4));
        m.body.add(body(d, 0, 0, -4, 0, 4));
        m.body.add(body(d + 1.3, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(b + 0.1, "drag"));
        return m;
    }

    private static Move stump(Random r) {
        double a = v(r, 0.95, 0.08), b = a + 0.1, c = b + v(r, 0.42, 0.08);
        Move m = move("stump", c + 1.3, a, b, c, 1.7, b + 0.06, c + 0.03);
        leans(m);
        m.arm.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.arm.add(key(0.5 * a, MoveLibrary.PASS, Space.AIM, 0.75, 0.1, 0.35));
        m.arm.add(key(a, MoveLibrary.STOP, Space.AIM, 0.3, 0.8, 0.1));
        m.arm.add(key(b, MoveLibrary.STOP, Space.AIM, 0.3, 0.82, 0.05));
        m.arm.add(key(b + 0.45 * (c - b), MoveLibrary.PASS, Space.AIM, 0.15, 0.5, 0.65));
        m.arm.add(key(c, MoveLibrary.HIT, Space.THROUGH, 0, 1, 0));
        m.arm.add(key(c + 0.35, MoveLibrary.STOP, Space.THROUGH, 0, 1, 0));
        m.arm.add(key(c + 1.3, MoveLibrary.STOP, Space.START, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -3, -5, 3, 0, -5));
        m.body.add(body(c, 2, 6, -4, 1, 6));
        m.body.add(body(c + 0.35, 2, 6, -4, 1, 6));
        m.body.add(body(c + 1.3, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(c, "impact"));
        return m;
    }

    private static Move stomp(Random r) {
        double a = v(r, 1.15, 0.06), b = a + 0.12, c = b + v(r, 0.26, 0.08);
        Move m = move("stomp", c + 1.5, a, b, c, 1.9, b + 0.06, c + 0.03);
        m.leanDrop = 0.12;
        m.leanPitch = 4;
        m.arm.add(key(0, MoveLibrary.STOP, Space.HOME, 0, 0, 0));
        m.arm.add(key(0.35, MoveLibrary.STOP, Space.HOME, 0, 0, 0));
        m.arm.add(key(a, MoveLibrary.STOP, Space.THROUGH, 0, v(r, 8, 0.1), -1));
        m.arm.add(key(b, MoveLibrary.STOP, Space.THROUGH, 0, 8.6, -1));
        m.arm.add(key(c, MoveLibrary.HIT, Space.THROUGH, 0, 0, 0));
        m.arm.add(key(c + 0.4, MoveLibrary.STOP, Space.THROUGH, 0, 0, 0));
        m.arm.add(key(c + 0.85, MoveLibrary.PASS, Space.HOME, 0, 3, 0));
        m.arm.add(key(c + 1.3, MoveLibrary.STOP, Space.HOME, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -3, 0, -2, 0.4, 12));
        m.body.add(body(c, 3, 0, 1, 1, 16));
        m.body.add(body(c + 0.4, 3, 0, 1, 1, 14));
        m.body.add(body(c + 1.4, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(c, "impact"));
        return m;
    }

    private static Move kick(Random r, boolean lying) {
        double a = v(r, 1.1, 0.06),
                b = a + 0.12,
                c = b + v(r, 0.3, 0.08),
                d = c + 0.22,
                low = lying ? 1 : 2;
        Move m = move("kick", d + 1.3, a, b, d, 1.6, b + 0.08, d);
        m.leanDrop = 0.1;
        Space home = lying ? Space.START : Space.HOME;
        m.arm.add(key(0, MoveLibrary.STOP, home, 0, 0, 0));
        if (!lying) m.arm.add(key(0.35, MoveLibrary.STOP, home, 0, 0, 0));
        m.arm.add(
                lying
                        ? key(a, MoveLibrary.STOP, Space.THROUGH, 9, 5, -2)
                        : key(a, MoveLibrary.STOP, Space.AIM, 0, -0.72, -0.48));
        m.arm.add(
                lying
                        ? key(b, MoveLibrary.STOP, Space.THROUGH, 9.5, 5, -2)
                        : key(b, MoveLibrary.STOP, Space.AIM, 0, -0.71, -0.5));
        m.arm.add(key(c, MoveLibrary.PASS, Space.THROUGH, 0, low, 0));
        m.arm.add(
                lying
                        ? key(d, MoveLibrary.STOP, Space.THROUGH, -8, 2, -2)
                        : key(d, MoveLibrary.STOP, Space.AIM, 0, -0.62, 0.68));
        if (!lying) m.arm.add(key(d + 0.7, MoveLibrary.PASS, Space.HOME, 0, 3, 0));
        m.arm.add(key(d + 1.15, MoveLibrary.STOP, home, 0, 0, 0));
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, 5, 0, 0, 0.5, 8));
        m.body.add(body(d, -5, 0, 0, 1, 10));
        m.body.add(body(d + 1.2, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        return m;
    }

    private static Move headbutt(Random r) {
        double a = v(r, 1.0, 0.08), b = a + 0.12, c = b + v(r, 0.3, 0.08);
        Move m = move("headbutt", c + 1.2, a, b, c, 1.8, b + 0.08, c + 0.03);
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -15, 0, 0, 0, -28));
        m.body.add(body(b, -16, 0, 0, 0, -30));
        m.body.add(
                new Key(c, MoveLibrary.HIT, Space.BODY, new double[] {1, 0, 0, 0, 0, 0, 0, 22, 0}));
        m.body.add(body(c + 0.45, 0, 0, 0, 0, 18));
        m.body.add(body(c + 1.2, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(c, "impact"));
        return m;
    }

    private static Move drop(Random r) {
        double a = v(r, 1.1, 0.06), b = a + 0.1;
        Move m = move("drop", b + 2.2, a, 0, 0, 1, b + 0.2, b + 1.3);
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(a, -13, 0, 0, 0, -14));
        m.body.add(body(b, -13, 0, 0, 0, -14));
        m.body.add(body(b + 0.6, 0, 0, 0, 0, -10));
        m.body.add(body(b + 2.2, 0, 0, 0, 0, 0));
        for (List<Key> k : List.of(m.arm, m.other)) {
            k.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            k.add(key(0.5 * a, MoveLibrary.PASS, Space.BODY, 0.6, 0.1, 0.55));
            k.add(key(a, MoveLibrary.STOP, Space.BODY, 0.42, 0.78, 0.25));
            k.add(key(b, MoveLibrary.STOP, Space.BODY, 0.42, 0.78, 0.25));
            k.add(key(b + 0.6, MoveLibrary.STOP, Space.BODY, 0.45, 0.82, -0.1));
            k.add(key(b + 2.2, MoveLibrary.STOP, Space.BODY, 0.45, 0.8, 0.05));
        }
        m.events.add(new Event(0.1, "tell"));
        m.events.add(new Event(b, "fall"));
        return m;
    }

    private static void tuck(Move m, double from) {
        for (List<Key> k : List.of(m.arm, m.other)) {
            k.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            k.add(key(0.85, MoveLibrary.STOP, Space.BODY, 0.03, 0.94, 0.02));
            k.add(key(from, MoveLibrary.STOP, Space.BODY, 0.03, 0.94, 0.02));
            k.add(key(from + 0.55, MoveLibrary.PASS, Space.BODY, 0.75, 0.05, 0.4));
            k.add(key(from + 1.1, MoveLibrary.STOP, Space.BODY, 0.12, -0.93, 0.05));
        }
    }

    private static Move roll(Random r) {
        Move m = move("roll", 2.4, 1, 0, 0, 1, 0, 9e9);
        m.hold = 1.05;
        tuck(m, 1.15);
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(2.4, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.05, "tell"));
        m.events.add(new Event(0.06, "roll"));
        m.events.add(new Event(1.07, "hands"));
        return m;
    }

    private static Move rock(Random r) {
        Move m = move("rock", 1.6, 0, 0, 0, 1, 0, 9e9);
        m.hold = 0.3;
        for (List<Key> k : List.of(m.arm, m.other)) {
            k.add(key(0, MoveLibrary.STOP, Space.START, 0, 0, 0));
            k.add(key(0.28, MoveLibrary.STOP, Space.BODY, 0.75, 0.42, -0.12));
            k.add(key(0.5, MoveLibrary.STOP, Space.BODY, 0.75, 0.42, -0.12));
            k.add(key(1.6, MoveLibrary.STOP, Space.START, 0, 0, 0));
        }
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(1.6, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.05, "rumble"));
        m.events.add(new Event(0.25, "rock"));
        return m;
    }

    private static Move buck(Random r) {
        Move m = move("buck", 3.4, 0, 0, 0, 1, 1.2, 2.7);
        double side = r.nextBoolean() ? 1 : -1;
        m.body.add(body(0, 0, 0, 0, 0, 0));
        m.body.add(body(1.1, 6, 0, 0, 0, 8));
        for (int i = 0; i < 4; i++)
            m.body.add(
                    body(
                            1.45 + 0.38 * i,
                            i % 2 == 0 ? -5 : 4,
                            0,
                            (i % 2 == 0 ? 7 : -7) * side * v(r, 1, 0.1),
                            0,
                            i % 2 == 0 ? -10 : 8));
        m.body.add(body(3.4, 0, 0, 0, 0, 0));
        m.events.add(new Event(0.1, "rumble"));
        m.events.add(new Event(1.2, "shake"));
        return m;
    }

    private ImprovisedAttacks() {}
}
