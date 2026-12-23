package com.kingtalon23.titans.body;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.ArchLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.combat.ArchStrike;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.shape.ArchShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class ArchWalker extends BipedalWalker {
    public interface Land {
        void effect(String kind, Vector3d at, double power);

        void dust(String kind, Vector3d at, double size);

        void sound(String event, Vector3d at);

        void eyes(List<Vector3d> at, boolean lit);
    }

    public Land land =
            new Land() {
                @Override
                public void effect(String kind, Vector3d at, double power) {}

                @Override
                public void dust(String kind, Vector3d at, double size) {}

                @Override
                public void sound(String event, Vector3d at) {}

                @Override
                public void eyes(List<Vector3d> at, boolean lit) {}
            };
    java.util.function.Consumer<String> said = m -> {};

    static final Map<String, Double> N = new HashMap<>();

    static double n(String k, double d) {
        return N.getOrDefault(k, d);
    }

    public static void load() {
        BipedalWalker.load();
        N.clear();
        try (InputStream in = ArchWalker.class.getResourceAsStream("/titans/moves/arch.json")) {
            if (in == null) {
                TitanEngine.log("moves/arch.json missing: the Arch Strider uses built-in numbers");
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            if (o.has("arch"))
                for (var e : o.getAsJsonObject("arch").entrySet())
                    if (e.getValue().isJsonPrimitive()
                            && e.getValue().getAsJsonPrimitive().isNumber())
                        N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/arch.json: no numbers for the arch (" + e + "); using built-in ones");
        }
    }

    public final ArchShape arch;
    public final double s, q;
    private final List<Bone> all = new ArrayList<>();
    private final Vector3d jointM;
    private boolean sleep, placed, lowering, lit = true;
    private double rise = -1;
    private double stir, time, sleepYaw, groundAt, rumble, trickle;
    private int told;
    private double handed = 1;
    private final Vector3d anchor = new Vector3d();
    @Nullable private Vector3d fromPos;
    @Nullable private Quaterniond fromRot;
    private final Map<Bone, Quaterniond> fromLocal = new HashMap<>();
    @Nullable ArchStrike strike;
    private final boolean[] down = {true, true};

    public ArchWalker(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, seed);
        arch = (ArchShape) g;
        s = g.scale;
        q = Math.sqrt(s);
        for (TitanShape.Part p : g.parts) {
            Bone b = bone.apply(p.name);
            if (b != null && p.parent != null) all.add(b);
        }
        TitanShape.V j = g.joint(g.parts.get(0));
        jointM = new Vector3d(j.x(), j.y(), j.z());
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new ArchLife(mind, this, around, seed);
    }

    Vector3d at(Bone b, TitanShape.V m) {
        TitanShape.Part p = part(b.name);
        TitanShape.V j = arch.joint(p);
        return b.rot.transform(new Vector3d(m.x() - j.x(), m.y() - j.y(), m.z() - j.z()))
                .add(b.pos);
    }

    private TitanShape.Part part(String name) {
        String n = name.substring(name.lastIndexOf('.') + 1);
        for (TitanShape.Part p : arch.parts) if (p.name.equals(n)) return p;
        throw new IllegalArgumentException(name);
    }

    public Vector3d topAt() {
        return at(root, arch.top());
    }

    public Vector3d endAt(int side) {
        return at(root, arch.end(side));
    }

    public Vector3d underAt() {
        return at(root, arch.under());
    }

    List<Vector3d> eyesAt() {
        List<Vector3d> l = new ArrayList<>();
        if (head.alive()) for (TitanShape.V e : arch.eyes()) l.add(at(head, e));
        return l;
    }

    public Vector3d feet() {
        return new Vector3d(centre().x, groundY(), centre().z);
    }

    public Vector3d frame(Vector3d p) {
        double y = yaw();
        Vector3d d = new Vector3d(p).sub(feet());
        return new Vector3d(
                d.x * Math.cos(y) - d.z * Math.sin(y), d.y, d.x * Math.sin(y) + d.z * Math.cos(y));
    }

    public Vector3d foot(int side) {
        Limb l = side > 0 ? legL : legR;
        return new Vector3d(l.at.x, groundY(), l.at.z);
    }

    @Override
    public boolean asleep() {
        return sleep || rise >= 0;
    }

    @Override
    public boolean sleeping() {
        return sleep;
    }

    @Override
    public void bedded(boolean first) {
        if (sleep) return;
        if (action != null) action.abort();
        action = null;
        strike = null;
        halt();
        sleep = true;
        lowering = false;
        placed = false;
        rise = -1;
        started = false;
    }

    public boolean settles() {
        if (asleep() || strike != null || !super.standing()) return false;
        if (action != null) action.abort();
        action = null;
        halt();
        lowering = true;
        rise = 0;
        started = false;
        placed = false;
        fromPos = new Vector3d(root.pos);
        fromRot = new Quaterniond(root.rot);
        fromLocal.clear();
        for (Bone b : all) fromLocal.put(b, new Quaterniond(b.local));
        sleepYaw = rootYaw();
        TitanEngine.log("ARCH: stands still and sinks back into the ground");
        return true;
    }

    @Override
    public void stirs(double more) {
        stir = KinematicRig.clamp(more, 0, 1);
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (at != null) {
            look.set(at);
            hasLook = true;
        }
        if (!sleep) return;
        sleep = false;
        lowering = false;
        rise = 0;
        told = 0;
        TitanEngine.log(
                "ARCH: wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + "; tears its feet out of the ground");
    }

    @Override
    public double bears(Vector3d at) {
        return n("climbWakes", 8);
    }

    @Override
    public boolean wakesAt(Vector3d at) {
        return sleep
                && Math.abs(frame(at).x) < arch.end(1).x() + 6 * s
                && Math.abs(frame(at).z) < 16 * s
                && at.y > groundAt - 2;
    }

    double sink() {
        return n("sink", 4.5) * s;
    }

    double riseSeconds() {
        return n("riseSeconds", 11) * q;
    }

    @Override
    void tick(double dt, Ground world) {
        dt = KinematicRig.clamp(dt, 1e-3, 0.1);
        time += dt;
        if (sleep) {
            sleeps(dt, world);
            return;
        }
        if (rise >= 0) {
            rises(dt, world);
            return;
        }
        sprint = false;
        for (Map.Entry<Bone, Object[]> e : walker.entrySet()) {
            Bone b = e.getKey();
            Object[] o = e.getValue();
            b.local.set((Quaterniond) o[0]);
            b.rot.set((Quaterniond) o[1]);
            b.pos.set((Vector3d) o[2]);
        }
        walker.clear();
        super.tick(dt, world);
        if (handed < 1) {
            handed = Math.min(1, handed + dt / n("handSeconds", 1.2));
            double k = 1 - KinematicRig.ease(handed);
            for (Bone x : all) {
                Quaterniond o = fromLocal.get(x);
                if (o != null) x.local.set(new Quaterniond(x.local).slerp(o, k));
            }
            follow();
            if (handed >= 1) fromLocal.clear();
        }
        if (strike != null) {
            strike.sync();
            if (strike.done) strike = null;
        }
        alive(dt);
    }

    private void place(Ground world) {
        if (placed) return;
        double g = 0;
        int n = 0;
        for (Limb l : new Limb[] {legL, legR}) {
            if (l.end == null) continue;
            Vector3d f = l.end.pos;
            double y = world.top(f.x, f.z, f.y + 4);
            if (!Double.isNaN(y)) {
                g += y;
                n++;
            }
        }
        groundAt = n > 0 ? g / n : root.pos.y - jointM.y;
        if (!lowering) sleepYaw = rootYaw();
        anchor.set(root.pos.x, 0, root.pos.z);
        placed = true;
    }

    private void sleeps(double dt, Ground world) {
        place(world);
        pose(0);
        if (lit) {
            lit = false;
            land.eyes(eyesAt(), false);
        }
        if (stir > 0.05 && (rumble -= dt) <= 0) {
            rumble = n("stirEvery", 3) * (1.3 - stir);
            land.dust("trickle", endAt(time % 2 < 1 ? 1 : -1), q);
            land.sound("SFX_Sand_Land", topAt());
        }
    }

    private final double[] lift = new double[2];

    private void pose(double u) {
        double sk = sink(), b = sk * (1 - KinematicRig.ease((u - 0.22) / 0.56));
        double fL = KinematicRig.ease((u - 0.14) / 0.2),
                fR = KinematicRig.ease((u - 0.4) / 0.2),
                clear = n("clear", 2.5) * s;
        double[] f = {fL, fR};
        double e = n("standDrop", 1.25) * s * KinematicRig.ease((u - 0.55) / 0.35);
        for (int i = 0; i < 2; i++) lift[i] = f[i] * b + clear * Math.sin(Math.PI * f[i]) + e;
        double lean = n("leanDegrees", 3.5) * (Math.sin(Math.PI * fR) - Math.sin(Math.PI * fL));
        double tremble =
                u < 0.16
                        ? KinematicRig.bump(u / 0.16) * Math.toRadians(0.6) * Math.sin(time * 19)
                        : 0;
        Quaterniond r =
                new Quaterniond().rotationY(sleepYaw).rotateZ(Math.toRadians(lean) + tremble);
        root.rot.set(r);
        root.pos.set(anchor.x, groundAt + jointM.y - b - e, anchor.z);
        for (Bone x : all) x.local.identity();
        follow();
        bend(legL, lift[0]);
        bend(legR, lift[1]);
        double tuck = 1 - KinematicRig.ease((u - 0.74) / 0.18);
        if (head.alive()) head.local.rotateX(Math.toRadians(-n("tuck", 45)) * tuck);
        follow();
        if (fromPos != null) {
            double k = 1 - KinematicRig.ease(rise / 1.5);
            if (k <= 0) {
                fromPos = null;
                fromRot = null;
                fromLocal.clear();
            } else {
                root.pos.lerp(fromPos, k);
                root.rot.set(new Quaterniond(root.rot).slerp(fromRot, k));
                for (Bone x : all) {
                    Quaterniond o = fromLocal.get(x);
                    if (o != null) x.local.set(new Quaterniond(x.local).slerp(o, k));
                }
                follow();
            }
        }
    }

    void bend(Limb l, double up) {
        if (!l.alive() || up <= 1e-4) return;
        double a = Math.acos(KinematicRig.clamp(1 - up / l.len, -1, 1));
        turn(l, root.rot.transform(new Vector3d(1, 0, 0)), -a, a);
    }

    private void turn(Limb l, Vector3d axis, double hip, double shin) {
        Bone u = l.upper, d = l.lower, f = l.end;
        Quaterniond th = new Quaterniond().rotationAxis(hip, axis.x, axis.y, axis.z).mul(u.rot);
        Quaterniond sh = new Quaterniond().rotationAxis(shin, axis.x, axis.y, axis.z).mul(d.rot);
        Quaterniond ft = f == null ? null : new Quaterniond(f.rot);
        u.local.set(new Quaterniond(u.parent.rot).conjugate().mul(th));
        if (d.alive()) d.local.set(new Quaterniond(th).conjugate().mul(sh));
        if (ft != null && f.alive()) f.local.set(new Quaterniond(sh).conjugate().mul(ft));
        u.follow();
        if (d.alive()) d.follow();
        if (f != null && f.alive()) f.follow();
    }

    private void rises(double dt, Ground world) {
        double T = riseSeconds();
        rise += dt;
        double u = lowering ? 1 - rise / T : rise / T;
        place(world);
        pose(KinematicRig.clamp(u, 0, 1));
        if (!lowering) events(u);
        else if (lit && u < 0.8) {
            lit = false;
            land.eyes(eyesAt(), false);
        }
        if (rise >= T) {
            rise = -1;
            if (lowering) {
                sleep = true;
                lowering = false;
                TitanEngine.log("ARCH: is an arch again");
                return;
            }
            started = false;
            placed = false;
            fromLocal.clear();
            for (Bone x : all) fromLocal.put(x, new Quaterniond(x.local));
            handed = 0;
            TitanEngine.log("ARCH: stands");
        }
    }

    private void events(double u) {
        double[] at = {0.0, 0.06, 0.15, 0.3, 0.41, 0.56, 0.74, 0.82, 0.95};
        while (told < at.length && u >= at[told]) {
            switch (told) {
                case 0 -> {
                    land.effect("heave", feet(), 0.7);
                    land.sound("SFX_Golem_Sand_Wake", feet());
                    say("the ground under it rumbles");
                }
                case 1 -> {
                    for (int i = -1; i <= 1; i += 2) land.dust("trickle", endAt(i), 1.4 * q);
                    land.dust("trickle", topAt(), 1.4 * q);
                    say("sand pours off its top edges");
                }
                case 2 -> {
                    tear(1);
                    say("its left foot tears out of the ground");
                }
                case 3 -> {
                    land.effect("step", foot(1), 0.6);
                    land.sound("SFX_Golem_Sand_Stomp", foot(1));
                    say("its left foot comes down on the ground");
                }
                case 4 -> {
                    tear(-1);
                    say("its right foot tears out of the ground");
                }
                case 5 -> {
                    land.effect("step", foot(-1), 0.6);
                    land.sound("SFX_Golem_Sand_Stomp", foot(-1));
                    say("its right foot comes down on the ground");
                }
                case 6 -> {
                    lit = true;
                    land.eyes(eyesAt(), true);
                    say("its eyes light under the span");
                }
                case 7 -> {
                    land.sound("SFX_Golem_Sand_Alerted", underAt());
                    say("its head drops out from under the span");
                }
                case 8 -> {
                    for (int i = -1; i <= 1; i += 2) land.dust("trickle", endAt(i), q);
                    say("the last sand runs off it");
                }
                default -> {}
            }
            told++;
        }
    }

    private void tear(int side) {
        Vector3d f = foot(side);
        f.y = groundAt;
        land.effect("erupt", f, 0.8);
        for (int i = 0; i < 4; i++) {
            double b = i * Math.PI / 2;
            land.dust(
                    "clods", new Vector3d(f).add(Math.cos(b) * 6 * s, 0.5, Math.sin(b) * 6 * s), q);
        }
        land.sound("SFX_Golem_Sand_Slam_Impact", f);
    }

    private void say(String m) {
        said.accept(m);
    }

    private void alive(double dt) {
        Limb[] ls = {legL, legR};
        for (int i = 0; i < 2; i++) {
            Limb l = ls[i];
            boolean on = !l.swinging || l.contact;
            if (on && !down[i] && l.alive()) {
                Vector3d f = new Vector3d(l.at.x, groundY(), l.at.z);
                land.effect("step", f, 0.5);
                land.sound("SFX_Golem_Sand_Stomp", f);
                land.dust("trickle", endAt(i == 0 ? 1 : -1), q);
            }
            down[i] = on;
        }
        if (speed() > 0.5 && (trickle -= dt) <= 0) {
            trickle = 1.2 + TitanEngine.rng.nextDouble();
            land.dust(
                    "trickle",
                    topAt().add((TitanEngine.rng.nextDouble() - 0.5) * 30 * s, -2 * s, 0),
                    q);
        }
        ArchStrike k = strike;
        if (k != null && !k.aborted()) {
            double up = k.lift();
            if (up > 0) {
                Limb l = k.side > 0 ? legL : legR;
                if (l.alive() && l.end != null) {
                    keep(l);
                    Vector3d ank = new Vector3d(l.at.x, l.at.y - l.soleY, l.at.z),
                            left = root.rot.transform(new Vector3d(1, 0, 0));
                    if (k.is("sweep"))
                        ank.fma(k.side * up * n("sweepOut", 10) * s, left)
                                .add(0, up * n("sweepLift", 2) * s, 0)
                                .fma(
                                        k.sweepAlong() * n("sweepArc", 12) * s,
                                        root.rot.transform(new Vector3d(0, 0, 1)));
                    else ank.add(0, up * n("stompLift", 9) * s, 0);
                    reach(l, ank);
                }
            }
            double tuck = k.tuck();
            if (tuck > 0 && head.alive()) {
                head.local.rotateX(Math.toRadians(-n("tuck", 45)) * tuck);
                head.follow();
            }
        }
    }

    private final Map<Bone, Object[]> walker = new HashMap<>();

    private void keep(Limb l) {
        for (Bone b : new Bone[] {l.upper, l.lower, l.end})
            if (b != null)
                walker.put(
                        b,
                        new Object[] {
                            new Quaterniond(b.local), new Quaterniond(b.rot), new Vector3d(b.pos)
                        });
    }

    void reach(Limb l, Vector3d ankle) {
        Bone u = l.upper, d = l.lower, f = l.end;
        Vector3d h = new Vector3d(u.pos), k0 = new Vector3d(d.pos), a0 = new Vector3d(f.pos);
        double l1 = k0.distance(h), l2 = a0.distance(k0);
        Vector3d to = new Vector3d(ankle).sub(h);
        double D = Math.max(Math.abs(l1 - l2) + 0.01, Math.min(to.length(), l1 + l2 - 0.01));
        Vector3d dir = to.normalize(new Vector3d()), side = new Vector3d(k0).sub(h);
        side.fma(-side.dot(dir), dir);
        if (side.lengthSquared() < 1e-4)
            side.set(root.rot.transform(new Vector3d(0, 0, 1)))
                    .fma(-root.rot.transform(new Vector3d(0, 0, 1)).dot(dir), dir);
        side.normalize();
        double x = (l1 * l1 - l2 * l2 + D * D) / (2 * D),
                y = Math.sqrt(Math.max(0, l1 * l1 - x * x));
        Vector3d knee = new Vector3d(h).fma(x, dir).fma(y, side), end = new Vector3d(h).fma(D, dir);
        Quaterniond th =
                new Quaterniond()
                        .rotationTo(
                                new Vector3d(k0).sub(h).normalize(),
                                new Vector3d(knee).sub(h).normalize())
                        .mul(u.rot);
        Quaterniond sh =
                new Quaterniond()
                        .rotationTo(
                                new Vector3d(a0).sub(k0).normalize(),
                                new Vector3d(end).sub(knee).normalize())
                        .mul(d.rot);
        Quaterniond ft = new Quaterniond(f.rot);
        u.local.set(new Quaterniond(u.parent.rot).conjugate().mul(th));
        u.follow();
        d.local.set(new Quaterniond(th).conjugate().mul(sh));
        d.follow();
        f.local.set(new Quaterniond(sh).conjugate().mul(ft));
        f.follow();
    }

    private void follow() {
        for (Bone b : all) if (b.parent != null) b.follow();
    }

    private double rootYaw() {
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
        return Math.atan2(f.x, f.z);
    }

    @Override
    public String cannot(MoveLibrary.Move m) {
        if (asleep()) return "it is asleep";
        String w = super.cannot(m);
        if (w != null) return w;
        return switch (m.name) {
            case "stomp", "crush", "sweep" ->
                    legL.alive() && legR.alive() ? null : "it stands on one leg";
            default -> null;
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!standing() || cannot(m) != null) return false;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(2, m.hitFrom)).add(at),
                in = frame(then);
        double up = in.y / s;
        return switch (m.name) {
            case "stomp" ->
                    up < 6
                            && Math.min(flat(then, foot(1)), flat(then, foot(-1)))
                                    < m.with("footRadius", 9) * s;
            case "crush" ->
                    up < 10 && Math.abs(in.x) < arch.apart() - 7 * s && Math.abs(in.z) < 9 * s;
            case "sweep" -> {
                double out = Math.abs(in.x) - arch.apart();
                yield up < 6
                        && out > 2 * s
                        && out < n("sweepReach", 15) * s
                        && Math.abs(in.z) < 16 * s;
            }
            case "shake" -> true;
            default -> false;
        };
    }

    private static double flat(Vector3d a, Vector3d b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d in = frame(at);
        return switch (m.name) {
            case "crush" -> Math.abs(in.x) < arch.apart() - 6 * s ? 3 : 0.1;
            case "stomp" -> 2;
            case "sweep" -> Math.abs(in.x) > arch.apart() + 2 * s ? 1.6 : 0.2;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return 16;
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        strike = new ArchStrike(this, m, at);
        return strike;
    }

    @Override
    public void carry(@Nullable Limb without, double seconds) {
        super.carry(without, Math.max(seconds, n("carrySeconds", 1.5) * q));
    }

    @Override
    public boolean ready() {
        return !asleep() && strike == null && super.ready();
    }

    @Override
    public boolean standing() {
        return !asleep() && strike == null && super.standing();
    }

    @Override
    public java.util.Set<String> madeUp() {
        return java.util.Set.of();
    }

    @Override
    public List<ImprovisedAttacks.Plan> plans(
            Vector3d target, boolean rider, Ground world, java.util.Random rng) {
        return List.of();
    }

    @Override
    public String cues() {
        return "sleep, wake";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                if (asleep()) return "is asleep already";
                if (!settles()) return "cannot settle now";
                return "stands still and sinks back into the ground";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "tears its feet out of the ground";
            default:
                return null;
        }
    }

    @Override
    public String posture() {
        return sleep
                ? "ASLEEP"
                : rise >= 0
                        ? (lowering ? "SINKING IN" : "WAKING")
                        : strike != null ? strike.move.name : super.posture();
    }

    @Override
    public String status() {
        return sleep
                ? String.format("an arch, stir %.2f", stir)
                : rise >= 0
                        ? String.format(
                                "%s, %.1f of %.1f s",
                                lowering ? "sinking back into the ground" : "tearing its feet out",
                                rise,
                                riseSeconds())
                        : super.status();
    }
}
