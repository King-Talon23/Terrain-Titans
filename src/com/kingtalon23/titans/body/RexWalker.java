package com.kingtalon23.titans.body;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.RexLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.RexStrike;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.RexShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class RexWalker extends BipedalWalker {
    public interface Land {
        void effect(String kind, Vector3d at, double power);

        void dust(String kind, Vector3d at, double size);

        void sound(String event, Vector3d at);

        void shed(Vector3d at, double r);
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
                public void shed(Vector3d at, double r) {}
            };
    java.util.function.Consumer<String> said = m -> {};

    static final Map<String, Double> N = new HashMap<>();

    static double n(String k, double d) {
        return N.getOrDefault(k, d);
    }

    public static void load() {
        BipedalWalker.load();
        N.clear();
        try (InputStream in = RexWalker.class.getResourceAsStream("/titans/moves/rex.json")) {
            if (in == null) {
                TitanEngine.log("moves/rex.json missing: the Bone Field Rex uses built-in numbers");
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            if (o.has("rex"))
                for (var e : o.getAsJsonObject("rex").entrySet())
                    if (e.getValue().isJsonPrimitive()
                            && e.getValue().getAsJsonPrimitive().isNumber())
                        N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/rex.json: no numbers for the rex (" + e + "); using built-in ones");
        }
    }

    static Quaterniond lay(String part) {
        int d = part.contains("_l_") ? 1 : -1;
        double[] a =
                switch (part.replaceAll("_[lr]_", "_")) {
                    case "leg_upper" -> new double[] {0.3, 0, 1, d * 84};
                    case "leg_lower" -> new double[] {1, 0, 0, -70};
                    case "leg_foot" -> new double[] {1, 0, 0, 40};
                    case "arm_upper" -> new double[] {0, 0, 1, d * 70};
                    case "tail1", "tail2", "tail3", "tail4" -> new double[] {0.25, 1, 0, 26};
                    case "head" -> new double[] {0, 0.25, 1, 180};
                    case "jaw" -> new double[] {1, 0, 0, 22};
                    default -> null;
                };
        return a == null
                ? new Quaterniond()
                : new Quaterniond()
                        .rotateAxis(
                                Math.toRadians(a[3]), new Vector3d(a[0], a[1], a[2]).normalize());
    }

    static Quaterniond crouch(String part) {
        double a =
                switch (part.replaceAll("_[lr]_", "_")) {
                    case "leg_upper" -> -78;
                    case "leg_lower" -> 128;
                    case "leg_foot" -> -48;
                    default -> 0;
                };
        return new Quaterniond().rotateX(Math.toRadians(a));
    }

    final RexShape rex;
    private final double s, q;
    final Bone jaw;
    final Bone[] tail = new Bone[RexShape.TAIL.length];
    private final Map<Bone, Quaterniond> layOf = new LinkedHashMap<>(), crouchOf = new HashMap<>();
    private final List<Bone> all = new ArrayList<>();
    private final Vector3d heartM, jointM;
    private boolean sleep, placed, lowering;
    private double rise = -1;
    private double stir, time, sleepYaw, groundAt, rumble;
    private int unfound;
    private int told;
    private boolean opened;
    @Nullable RexStrike strike;

    public RexWalker(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, seed);
        rex = (RexShape) g;
        s = g.scale;
        q = Math.sqrt(s);
        jaw = bone.apply("jaw");
        for (int i = 0; i < tail.length; i++) tail[i] = bone.apply(RexShape.TAIL[i]);
        for (TitanShape.Part p : g.parts) {
            Bone b = bone.apply(p.name);
            if (b == null || p.parent == null) continue;
            all.add(b);
            layOf.put(b, lay(p.name));
            crouchOf.put(b, crouch(p.name));
        }
        TitanShape.V h = rex.heart(), j = g.joint(g.parts.get(0));
        heartM = new Vector3d(h.x(), h.y(), h.z());
        jointM = new Vector3d(j.x(), j.y(), j.z());
    }

    private double lift, lastDt = 1 / 30.0;

    @Override
    public boolean listens() {
        return true;
    }

    @Override
    public double hears() {
        return n("hears", 1.6);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new RexLife(mind, this, around, seed);
    }

    @Override
    public Vector3d face() {
        return head.alive() ? at(head, rex.snout()) : super.face();
    }

    Vector3d at(Bone b, TitanShape.V m) {
        TitanShape.Part p = part(b.name);
        TitanShape.V j = rex.joint(p);
        return b.rot.transform(new Vector3d(m.x() - j.x(), m.y() - j.y(), m.z() - j.z()))
                .add(b.pos);
    }

    private TitanShape.Part part(String name) {
        String n = name.substring(name.lastIndexOf('.') + 1);
        for (TitanShape.Part p : rex.parts) if (p.name.equals(n)) return p;
        throw new IllegalArgumentException(name);
    }

    public Vector3d snout() {
        return at(head, rex.snout());
    }

    public Vector3d chin() {
        return at(jaw, rex.chin());
    }

    public Vector3d tailTip() {
        return at(tail[tail.length - 1], rex.tailTip());
    }

    public Vector3d heartAt() {
        return root.rot.transform(new Vector3d(heartM).sub(jointM)).add(root.pos);
    }

    public List<Vector3d> tailLine() {
        List<Vector3d> l = new ArrayList<>();
        for (Bone b : tail) if (b.alive()) l.add(new Vector3d(b.pos));
        if (tail[tail.length - 1].alive()) l.add(tailTip());
        return l;
    }

    public Vector3d frame(Vector3d p) {
        double y = yaw();
        Vector3d d = new Vector3d(p).sub(centre());
        return new Vector3d(
                d.x * Math.cos(y) - d.z * Math.sin(y), d.y, d.x * Math.sin(y) + d.z * Math.cos(y));
    }

    public boolean hasTail() {
        return tail[0].alive();
    }

    public boolean jaws() {
        return head.alive() && jaw.alive();
    }

    @Override
    public double armorMultiplier(Vector3d at, boolean trunk) {
        if (!trunk || opened) return 1;
        return at.distance(heartAt()) < rex.fleshDepth() + 1.2 ? 0 : 1;
    }

    @Override
    public void onPartStruck(
            TitanPart p,
            Vector3i at,
            String block,
            String weapon,
            boolean broke,
            @Nullable
                    com.hypixel.hytale.component.Ref<
                                    com.hypixel.hytale.server.core.universe.world.storage
                                            .EntityStore>
                            by) {
        if (opened || !broke || !block.startsWith("Deco_Bone") || p.walker == null) return;
        Vector3d w =
                p.rot.transform(new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5).sub(p.pivot))
                        .add(p.pos);
        double d = w.distance(heartAt());
        if (d > rex.fleshDepth() + 1 && d < n("cage", 11) * s) {
            opened = true;
            TitanEngine.log("REX: a rib is broken, its heart lies open");
            land.effect("shake", w, 0.5);
        }
    }

    boolean opened() {
        return opened;
    }

    @Override
    public boolean heartShut() {
        return !opened;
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
        placed2 = false;
        rise = -1;
        started = false;
    }

    public boolean digsIn() {
        if (asleep() || strike != null || !super.standing()) return false;
        if (action != null) action.abort();
        action = null;
        halt();
        lowering = true;
        rise = 0;
        started = false;
        placed = false;
        placed2 = false;
        fromPos = new Vector3d(root.pos);
        fromRot = new Quaterniond(root.rot);
        fromLocal.clear();
        for (Bone b : all) fromLocal.put(b, new Quaterniond(b.local));
        sleepYaw = rootYaw();
        TitanEngine.log("REX: lies down and digs itself into the dirt");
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
                "REX: wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + "; pulls itself out of the earth");
    }

    @Override
    public double bears(Vector3d at) {
        return n("climbWakes", 3);
    }

    @Override
    public boolean wakesAt(Vector3d at) {
        return sleep
                && Math.hypot(at.x - root.pos.x, at.z - root.pos.z) < n("grave", 16) * s
                && Math.abs(at.y - groundAt) < 6 * s;
    }

    double riseSeconds() {
        return n("riseSeconds", 9) * q;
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
        super.tick(dt, world);
        if (strike != null) {
            strike.sync();
            if (strike.done) strike = null;
        }
        alive(dt);
    }

    private void lie(Ground world, double u) {
        Vector3d h = heartAt();
        if (!placed) {
            double g = Double.NaN;
            for (int i = 0; i < 16 && Double.isNaN(g); i++)
                g = world.top(h.x, h.z, h.y + 4 - i * 8);
            boolean upright = root.rot.transform(new Vector3d(0, 1, 0)).y > 0;
            if (!Double.isNaN(g)) {
                groundAt = g;
                placed = true;
                unfound = 0;
            } else {
                groundAt = upright ? h.y - heartM.y : h.y + 1 + rex.fleshDepth() + n("sink", 0) * s;
                placed = ++unfound > 90;
                if (unfound == 1 || placed)
                    TitanEngine.log(
                            "REX: no ground under it"
                                    + (placed ? ", lies at " : " yet, takes ")
                                    + TitanEngine.formatVector(new Vector3d(h.x, groundAt, h.z)));
            }
        }
        Quaterniond up = new Quaterniond().rotationY(sleepYaw),
                on = new Quaterniond(up).rotateZ(Math.PI);
        double lying = groundAt - 1 - rex.fleshDepth() - n("sink", 0) * s;
        double standing = groundAt + restHeight - pelvis.y + (heartM.y - jointM.y);
        pose(u, on, up, lying, standing, world);
    }

    private void sleeps(double dt, Ground world) {
        if (!placed) sleepYaw = rootYaw();
        lie(world, 0);
        if (stir > 0.05) {
            for (Bone b : tail) b.local.rotateY(Math.toRadians(1.5 * stir * Math.sin(time * 9)));
            follow();
            if ((rumble -= dt) <= 0) {
                rumble = n("stirEvery", 3) * (1.3 - stir);
                land.dust("trickle", new Vector3d(heartAt()).add(0, 8 * s, 0), q);
                land.sound("SFX_Bone_Hit", heartAt());
            }
        }
    }

    private void pose(
            double u, Quaterniond on, Quaterniond up, double lying, double standing, Ground world) {
        double roll = KinematicRig.ease((u - n("rollFrom", 0.16)) / n("rollFor", 0.3));
        Quaterniond r = new Quaterniond(on).slerp(up, roll);
        double crouchY = groundAt + 0.45 * (standing - groundAt), hy;
        if (u < 0.55) hy = KinematicRig.lerp(lying, crouchY, KinematicRig.ease((u - 0.25) / 0.3));
        else hy = KinematicRig.lerp(crouchY, standing, KinematicRig.ease((u - 0.58) / 0.3));
        double tremble =
                u < 0.18
                        ? KinematicRig.bump(u / 0.18) * Math.toRadians(2.5) * Math.sin(time * 23)
                        : 0;
        r.rotateZ(tremble).rotateX(Math.toRadians(14) * KinematicRig.bump((u - 0.45) / 0.45));
        root.rot.set(r);
        Vector3d hOff = r.transform(new Vector3d(heartM).sub(jointM));
        if (!placed2) {
            anchor.set(heartAt());
            placed2 = true;
        }
        root.pos.set(anchor.x - hOff.x, hy - hOff.y, anchor.z - hOff.z);
        for (Bone b : all) {
            String n = b.name.substring(b.name.lastIndexOf('.') + 1);
            double a, c;
            if (n.startsWith("tail")) {
                int i = n.charAt(4) - '1';
                a = 0;
                c = KinematicRig.ease((u - 0.3 - 0.05 * i) / 0.2);
            } else if (n.startsWith("arm")) {
                a = 0;
                c = KinematicRig.ease((u - 0.22) / 0.2);
            } else if (n.startsWith("leg_l")) {
                a = KinematicRig.ease((u - 0.28) / 0.18);
                c = KinematicRig.ease((u - 0.5) / 0.2);
            } else if (n.startsWith("leg_r")) {
                a = KinematicRig.ease((u - 0.34) / 0.18);
                c = KinematicRig.ease((u - 0.62) / 0.2);
            } else if (n.equals("head")) {
                a = 0;
                c = KinematicRig.ease((u - 0.62) / 0.24);
            } else if (n.equals("jaw")) {
                a = 0;
                c = KinematicRig.ease((u - 0.62) / 0.2);
            } else {
                a = 0;
                c = u >= 1 ? 1 : 0;
            }
            Quaterniond qa = new Quaterniond(layOf.get(b)).slerp(crouchOf.get(b), a);
            b.local.set(qa.slerp(new Quaterniond(), c));
        }
        double roar = KinematicRig.bump((u - 0.86) / 0.14);
        if (roar > 0) {
            head.local.rotateX(Math.toRadians(-28 * roar));
            jaw.local.rotateX(Math.toRadians(34 * roar));
        }
        follow();
        double low = 1e9;
        if (u > 0.4)
            for (Limb l : new Limb[] {legL, legR})
                if (l.alive() && l.end != null)
                    low =
                            Math.min(
                                    low,
                                    l.end.rot
                                            .transform(new Vector3d(0, l.soleY, 0))
                                            .add(l.end.pos)
                                            .y);
        double k = n("soleSoft", 1.5),
                need = low > 1e8 ? 0 : k * Math.log1p(Math.exp(Math.min(40, (groundAt - low) / k)));
        lift = need * KinematicRig.ease((u - 0.4) / 0.15);
        if (lift > 1e-3) {
            root.pos.y += lift;
            follow();
        }
        if (fromPos != null) {
            double f = 1 - KinematicRig.ease(rise / 1.2);
            if (f <= 0) {
                fromPos = null;
                fromRot = null;
                fromLocal.clear();
            } else {
                root.pos.lerp(fromPos, f);
                root.rot.set(new Quaterniond(root.rot).slerp(fromRot, f));
                for (Bone b : all) {
                    Quaterniond o = fromLocal.get(b);
                    if (o != null) b.local.set(new Quaterniond(b.local).slerp(o, f));
                }
                follow();
            }
        }
    }

    private final Vector3d anchor = new Vector3d();
    @Nullable private Vector3d fromPos;
    @Nullable private Quaterniond fromRot;
    private final Map<Bone, Quaterniond> fromLocal = new HashMap<>();
    private boolean placed2;

    private void rises(double dt, Ground world) {
        double T = riseSeconds();
        lastDt = dt;
        rise += dt;
        double u = lowering ? 1 - rise / T : rise / T;
        lie(world, KinematicRig.clamp(u, 0, 1));
        if (!lowering) events(u);
        if (rise >= T) {
            rise = -1;
            if (lowering) {
                sleep = true;
                lowering = false;
                TitanEngine.log("REX: is a fossil again");
                return;
            }
            for (Bone b : all) b.local.identity();
            root.rot.set(new Quaterniond().rotationY(sleepYaw));
            follow();
            started = false;
            placed = false;
            placed2 = false;
            TitanEngine.log("REX: stands");
        }
    }

    private void events(double u) {
        double[] at = {0.0, 0.12, 0.2, 0.32, 0.5, 0.62, 0.7, 0.86, 0.9};
        while (told < at.length && u >= at[told]) {
            Vector3d h = heartAt(), g = new Vector3d(h.x, groundAt, h.z);
            switch (told) {
                case 0 -> {
                    land.effect("heave", g, 0.6);
                    land.sound("SFX_Bone_Hit", g);
                    say("the dirt over it heaves");
                }
                case 1 -> {
                    for (int i = 0; i < 4; i++)
                        land.dust("clods", new Vector3d(g).add((i - 1.5) * 4 * s, 0.5, 0), q);
                    land.sound("SFX_Bone_Break", g);
                    say("its ribs break out of the dirt");
                }
                case 2 -> {
                    land.effect("erupt", g, 0.8);
                    say("it rolls over in its grave");
                }
                case 3 -> {
                    if (tail[tail.length - 1].alive())
                        land.effect("erupt", new Vector3d(tailTip().x, groundAt, tailTip().z), 0.4);
                    say("its tail tears free");
                }
                case 4 -> {
                    land.effect("step", new Vector3d(legL.at.x, groundAt, legL.at.z), 0.6);
                    say("its left foot comes down");
                }
                case 5 -> {
                    land.effect("step", new Vector3d(legR.at.x, groundAt, legR.at.z), 0.6);
                    say("its right foot comes down");
                }
                case 6 -> {
                    if (head.alive())
                        land.effect("erupt", new Vector3d(snout().x, groundAt, snout().z), 0.5);
                    say("its skull comes out of the dirt");
                }
                case 7 -> {
                    land.sound("SFX_Rex_Alerted", snout());
                    land.effect("roar", snout(), 0.8);
                    say("it roars");
                }
                case 8 -> {
                    land.shed(heartAt(), 9 * s);
                    land.dust("trickle", new Vector3d(h).add(0, 6 * s, 0), 1.4 * q);
                    say("the dirt falls off its bones");
                }
                default -> {}
            }
            told++;
        }
    }

    private void say(String m) {
        said.accept(m);
    }

    private double tailSway, jawOpen, tailSide, headShake, stompLift;
    private final double[] tailUp = new double[RexShape.TAIL.length];
    private int stompSide = 1;

    private void alive(double dt) {
        RexStrike k = strike;
        double wantOpen = 0.06 + 0.04 * Math.sin(time * 1.3),
                wantSide = 0,
                wantShake = 0,
                wantLift = 0;
        double[] wantUp = new double[tail.length];
        if (k != null && !k.aborted()) {
            wantOpen = Math.max(wantOpen, k.jaws());
            double[] t = k.tail();
            if (t != null) {
                if (tail.length == 2) {
                    wantUp[0] = t[0] + 0.6 * t[1];
                    wantUp[1] = t[2] + t[3];
                } else System.arraycopy(t, 0, wantUp, 0, tail.length);
                wantSide = t[4];
            }
            wantShake = k.shake();
            wantLift = k.lift();
            if (wantLift > 0) stompSide = k.side;
        }
        double blend = 1 - Math.exp(-16 / q * dt);
        double fastBlend = 1 - Math.exp(-24 / q * dt);
        jawOpen += (wantOpen - jawOpen) * fastBlend;
        tailSide += (wantSide - tailSide) * blend;
        headShake += (wantShake - headShake) * fastBlend;
        stompLift += (wantLift - stompLift) * fastBlend;
        for (int i = 0; i < tail.length; i++) tailUp[i] += (wantUp[i] - tailUp[i]) * blend;
        tailSway += dt * (1.3 + speed() * 0.12);
        double walk = Math.min(1, speed() / 4);
        for (int i = 0; i < tail.length; i++) {
            if (!tail[i].alive()) continue;
            double w = Math.toRadians((3 + 4.5 * walk) * Math.sin(tailSway * 2 - i * 1.1));
            tail[i].local
                    .identity()
                    .rotateY(w - Math.toRadians(tailSide) / tail.length)
                    .rotateX(Math.toRadians(tailUp[i]) + Math.toRadians(5) * walk);
        }
        if (Math.abs(headShake) > 1e-4) head.local.rotateY(headShake);
        if (jaw.alive()) jaw.local.identity().rotateX(Math.toRadians(36) * jawOpen);
        if (stompLift > 1e-3) {
            Limb l = stompSide > 0 ? legL : legR;
            if (l.alive()) {
                l.upper.local.rotateX(Math.toRadians(-52 * stompLift));
                l.lower.local.rotateX(Math.toRadians(74 * stompLift));
                if (l.end != null) l.end.local.rotateX(Math.toRadians(-24 * stompLift));
            }
        }
        follow();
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
            case "bite" -> jaws() ? null : "it has no jaws left";
            case "tailsweep" -> hasTail() ? null : "it has no tail left";
            case "roar" -> head.alive() ? null : "it has no head";
            default -> null;
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!standing() || cannot(m) != null) return false;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                in = frame(then);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        if (speed() > 5 * q * 1.2
                || in.y < -8 * s
                || in.y > 24 * s
                || flat < m.near
                || flat > m.far) return false;
        return m.name.equals("tailsweep") ? off > 100 : off < m.angle;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d in = frame(at);
        double d = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        return switch (m.name) {
            case "bite" -> d > 26 && off < 60 ? 1.4 : 0.5;
            case "tailsweep" -> off > 90 ? 1.6 : 0.4;
            case "stomp" -> d < 18 ? 2 : 0.2;
            case "roar" -> 0.6;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return 12;
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        strike = new RexStrike(this, m, at);
        return strike;
    }

    @Override
    public boolean ready() {
        return !asleep() && strike == null && super.ready();
    }

    @Override
    public boolean readyToStrike() {
        return !asleep() && strike == null && super.readyToStrike();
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
                if (!digsIn()) return "cannot lie down now";
                return "lies down and digs itself into the dirt";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "pulls itself out of the earth, bone by bone";
            default:
                return null;
        }
    }

    @Override
    public String posture() {
        return sleep
                ? "ASLEEP"
                : rise >= 0
                        ? (lowering ? "DIGGING IN" : "RISING")
                        : strike != null ? strike.move.name : super.posture();
    }

    @Override
    public String status() {
        return sleep
                ? String.format("a fossil in the dirt, stir %.2f", stir)
                : rise >= 0
                        ? String.format(
                                "%s, %.1f of %.1f s",
                                lowering ? "digging itself in" : "pulling itself out",
                                rise,
                                riseSeconds())
                        : super.status();
    }
}
