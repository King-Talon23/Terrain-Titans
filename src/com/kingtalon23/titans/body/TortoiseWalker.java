package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.TortoiseLife;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.combat.TortoiseStrike;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TortoiseShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class TortoiseWalker extends TitanBody {
    private static final Map<String, Double> N = new HashMap<>();

    public static void load() {
        N.clear();
        try (InputStream in =
                TortoiseWalker.class.getResourceAsStream("/titans/moves/tortoise.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("gait");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_")) N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/tortoise.json: no numbers for its walk ("
                            + e
                            + "); using built-in ones");
        }
    }

    static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    private static Quaterniond drawn(String part, int side, boolean front) {
        Quaterniond r = new Quaterniond();
        if (part.endsWith("_upper"))
            return r.rotateZ(Math.toRadians(-side * 70)).rotateX(Math.toRadians(front ? 20 : -20));
        if (part.endsWith("_lower")) return r.rotateZ(Math.toRadians(-side * 60));
        return switch (part) {
            case "neck" -> r.rotateX(Math.toRadians(62));
            case "head", "tail" -> r.rotateX(Math.toRadians(20));
            default -> r;
        };
    }

    final TortoiseShape g;
    final double s, q, hip, low;
    private final Limb[] leg = new Limb[4];
    private final Vector3d[] rest = new Vector3d[4];
    private final Quaterniond[] inU = new Quaterniond[4], inL = new Quaterniond[4];
    private final Quaterniond inNeck, inHead, inTail;
    private final Bone neck, tail;
    private final TortoiseGait gait;
    private final GroundPhysics.State phys = new GroundPhysics.State(4);
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs;
    private final Random rng;
    private final Vector3d vent, beak;
    private final List<Vector3d> vents = new ArrayList<>();
    @Nullable TortoiseStrike act;

    public final Vector3d pos = new Vector3d();
    double heading;
    private double time, v, turn, floor;
    private final Spring stand = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            headYaw = new Spring(),
            headPitch = new Spring(),
            in = new Spring();
    private boolean sleep, lame, dying;
    private double slept, stir, died, puffs = 4, nextLook, lookYaw, lookPitch;
    private final boolean[] lifted = new boolean[4], held = new boolean[4];
    private final Quaterniond[] heldU = new Quaterniond[4], heldL = new Quaterniond[4];
    private final Vector3d[] keep = {
        new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    };
    private Ground world = (x, z, near) -> Double.NaN;

    public TortoiseWalker(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (TortoiseShape) shape;
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 43 + 17);
        TitanShape.V mid = g.joint(g.parts.get(0));
        double h = 0;
        for (int i = 0; i < 4; i++) {
            String name = TortoiseShape.LEGS[i];
            TitanShape.V[] b = g.bent(name);
            int d = i % 2 == 0 ? 1 : -1;
            leg[i] =
                    new Limb(
                            bone.apply(name + "_upper"),
                            bone.apply(name + "_lower"),
                            null,
                            new Vector3d(
                                    b[2].x() - b[1].x(), b[2].y() - b[1].y(), b[2].z() - b[1].z()),
                            0,
                            0,
                            0,
                            3.5 * s);
            leg[i].support = true;
            rest[i] = new Vector3d(b[2].x() - mid.x(), b[2].y() - mid.y(), b[2].z() - mid.z());
            h -= rest[i].y / 4;
            inU[i] = drawn("_upper", d, i < 2);
            inL[i] = drawn("_lower", d, i < 2);
            heldU[i] = new Quaterniond();
            heldL[i] = new Quaterniond();
            members.add(
                    new Member(
                            (d > 0 ? "left " : "right ") + (i < 2 ? "fore" : "hind") + " leg",
                            new Bone[] {leg[i].upper, leg[i].lower},
                            leg[i],
                            d,
                            true,
                            i < 2));
        }
        hip = h;
        low = (g.rimY - 2.2) * s;
        limbs = List.of(leg);
        neck = bone.apply("neck");
        tail = bone.apply("tail");
        members.add(new Member("neck", new Bone[] {neck}, null, 0, false, true));
        members.add(new Member("tail", new Bone[] {tail}, null, 0, false, false));
        inNeck = drawn("neck", 0, false);
        inHead = drawn("head", 0, false);
        inTail = drawn("tail", 0, false);
        TitanShape.V vv = g.ventFromJoint();
        vent = new Vector3d(vv.x(), vv.y(), vv.z());
        for (TitanShape.V p : g.ventsFromJoint()) vents.add(new Vector3d(p.x(), p.y(), p.z()));
        TitanShape.V bk = g.beakFromHead();
        beak = new Vector3d(bk.x(), bk.y(), bk.z());
        gait = new TortoiseGait(leg, rest, s, rng);
        learn = new CombatLearning(this, seed);
    }

    @Override
    public double yaw() {
        return heading;
    }

    @Override
    public Vector3d centre() {
        return pos;
    }

    @Override
    public Vector3d middle() {
        return root.pos;
    }

    @Override
    public Vector3d face() {
        return beak();
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -g.L * s)).add(root.pos);
    }

    @Override
    public double groundY() {
        return pos.y - hip;
    }

    @Override
    public double speed() {
        return Math.abs(v);
    }

    @Override
    public double climbs() {
        return 3 * s;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double follows() {
        return 30 + 18 * s;
    }

    @Override
    public double followSlack() {
        return 8;
    }

    @Override
    public double sees() {
        return 220;
    }

    @Override
    public double hears() {
        return 1.2;
    }

    @Override
    public double effort() {
        return Math.abs(v) / (n("walk", 2.6) * q);
    }

    @Override
    public boolean ready() {
        return started && !lame && !asleep() && act == null && !dying && !swings();
    }

    @Override
    public String notReady() {
        return !started
                ? "not started"
                : asleep()
                        ? "asleep"
                        : lame
                                ? "on its belly"
                                : act != null ? "at a blow" : swings() ? "a foot in the air" : "-";
    }

    @Override
    public boolean standing() {
        return started && !lame && !asleep() && act == null && !dying;
    }

    @Override
    public boolean upright() {
        return !lame;
    }

    @Override
    public boolean limps() {
        return !lame && legs() == 3;
    }

    @Override
    public boolean lying() {
        return lame || slept > 0.5;
    }

    @Override
    public List<Member> members() {
        return members;
    }

    @Override
    public List<Limb> limbs() {
        return limbs;
    }

    @Override
    public List<Limb> supports() {
        List<Limb> l = new ArrayList<>();
        for (Limb b : leg) if (b.alive()) l.add(b);
        return l;
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return head.alive();
    }

    @Override
    public Fall falls(Member lost) {
        if (lost.limb() == null)
            return new Fall(
                    false,
                    false,
                    lost.what().equals("tail")
                            ? "draws its stump of a tail in"
                            : "draws its stump of a neck into its shell");
        return legs() < 3
                ? new Fall(legs() == 0, true, "sinks onto its plastron")
                : new Fall(false, false, "lists to that corner and walks on three legs");
    }

    @Override
    public double comes() {
        return 30;
    }

    @Override
    public boolean hunts() {
        return true;
    }

    @Override
    public boolean mild() {
        return false;
    }

    @Override
    public String lurking() {
        return "";
    }

    @Override
    public boolean wakesNear() {
        return false;
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new TortoiseLife(mind, this, around, seed);
    }

    @Override
    public double reels(Vector3d way, double blocks) {
        return 0;
    }

    public int legs() {
        int n = 0;
        for (Limb l : leg) if (l.alive()) n++;
        return n;
    }

    boolean front(int i) {
        return leg[i].alive();
    }

    public boolean hasHead() {
        return neck.alive() && head.alive();
    }

    private boolean swings() {
        for (Limb l : leg) if (l.alive() && l.swinging) return true;
        return false;
    }

    public double clock() {
        return time;
    }

    public Vector3d ahead() {
        return new Vector3d(Math.sin(heading), 0, Math.cos(heading));
    }

    Vector3d leftOf() {
        return new Vector3d(Math.cos(heading), 0, -Math.sin(heading));
    }

    public Vector3d frame(Vector3d p) {
        Vector3d d = new Vector3d(p).sub(pos);
        return new Vector3d(d.dot(leftOf()), d.y, d.dot(ahead()));
    }

    Vector3d local(Vector3d p) {
        return root.rot.transformInverse(new Vector3d(p).sub(root.pos));
    }

    Vector3d world(Vector3d local) {
        return root.rot.transform(new Vector3d(local)).add(root.pos);
    }

    public Vector3d vent() {
        return world(vent);
    }

    public List<Vector3d> vents() {
        List<Vector3d> o = new ArrayList<>();
        for (Vector3d p : vents) o.add(world(p));
        return o;
    }

    public Vector3d beak() {
        return head.rot.transform(new Vector3d(beak)).add(head.pos);
    }

    public Vector3d facing() {
        Vector3d f = head.rot.transform(new Vector3d(0, 0, 1));
        f.y = 0;
        return f.lengthSquared() < 1e-6 ? ahead() : f.normalize();
    }

    public boolean onBack(Vector3d p) {
        Vector3d o = local(p);
        double x = o.x / (g.W * s), z = o.z / (g.L * s);
        return x * x + z * z < 1.2 && o.y > -0.5 * s;
    }

    boolean inCrater(Vector3d p) {
        Vector3d o = local(p).sub(vent);
        return Math.hypot(o.x, o.z) < (g.craterR + 1.5) * s && o.y > -6 * s && o.y < 6 * s;
    }

    public Vector3d foreFeet() {
        Vector3d a = new Vector3d();
        int n = 0;
        for (int i = 0; i < 2; i++)
            if (leg[i].alive()) {
                a.add(lifted[i] ? keep[i] : leg[i].at);
                n++;
            }
        if (n == 0) return ahead().mul(g.L * 0.6 * s).add(pos.x, groundY(), pos.z);
        return a.div(n);
    }

    public double top(double x, double z) {
        double near = pos.y - hip, far = Math.max(80, 40 * s + 20);
        double h = find(x, z, near, far);
        if (!Double.isNaN(h)) return h;
        if (rock != null) {
            int bx = (int) Math.floor(x),
                    bz = (int) Math.floor(z),
                    from = (int) Math.floor(near + 8 * s);
            for (int y = from; y > from - far; y--) {
                int r = rock.at(bx, y, bz);
                if (r < 0) break;
                if (r == 1) return y + 1;
            }
        }
        return near;
    }

    double find(double x, double z, double near, double far) {
        double win = Math.max(4.0, Math.min(climbs() + 4, climbs() * s + 4)),
                h = world.top(x, z, near);
        if (!Double.isNaN(h) && h < near + win + 0.5) return h;
        if (!Double.isNaN(h)) {
            for (double up = near + win; up <= near + far; up += win) {
                double t = world.top(x, z, up);
                if (!Double.isNaN(t) && t < up + win + 0.5) return t;
            }
            return Double.NaN;
        }
        for (double dn = near - win; dn >= near - far; dn -= win) {
            double t = world.top(x, z, dn);
            if (!Double.isNaN(t)) return t;
        }
        return Double.NaN;
    }

    @Override
    public String posture() {
        if (dying) return "dying";
        if (sleep) return slept < 1 ? "draws itself in" : "asleep, a hill of geysers";
        if (slept > 0) return "comes out of its shell";
        if (lame)
            return Math.abs(v) > 0.2 ? "drags itself on its plastron" : "lies on its plastron";
        if (act != null) return act.move.name;
        if (legs() == 3) return Math.abs(v) > 0.2 ? "limps" : "stands on three legs";
        return Math.abs(v) > 0.2 ? "walks" : "stands";
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of 4 legs, %s, %s",
                posture(), Math.abs(v), legs(), hasHead() ? "head out" : "no head", learn.status());
    }

    @Override
    public void turnsTo(Vector3d a) {
        look.set(a).add(0, 1.4, 0);
        hasLook = true;
    }

    @Override
    public void warnsFrom(Vector3d a) {
        halt();
        look.set(a).add(0, 1.4, 0);
        hasLook = true;
        puff(vent(), 1.6);
        for (Vector3d p : vents()) puff(p, 1.1);
    }

    @Override
    public String cues() {
        return "sleep, wake, look";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                return asleep()
                        ? "is asleep already"
                        : beds()
                                ? "draws itself into its shell and is a hill again"
                                : "cannot draw itself in now";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "wakes; steam bursts from its crater";
            case "look":
                if (by == null) return "has nobody to look at";
                look.set(by);
                hasLook = true;
                return "looks at " + TitanEngine.formatVector(by);
            default:
                {
                    MoveLibrary.Move m = moves().get(what);
                    if (m == null) return null;
                    String no = cannot(m);
                    if (no != null) return "cannot " + what + " now: " + no;
                    start(m, by == null ? ahead().mul(30 * s).add(pos) : by);
                    return what;
                }
        }
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (dying) return "it is dying";
        if (asleep()) return "it is asleep";
        if (lame && !m.name.equals("withdraw") && !m.name.equals("eruption"))
            return "it cannot stand any more";
        boolean croc = shape.kind.id().equals("sewercroc");
        return switch (m.name) {
            case "bite", "steam" -> hasHead() ? null : "its head is gone";
            case "death_roll" ->
                    !croc ? "only sewer crocs death-roll" : hasHead() ? null : "its head is gone";
            case "stamp" ->
                    leg[0].alive() && leg[1].alive() && legs() == 4
                            ? null
                            : "it cannot rear without both fore legs under it";
            case "eruption", "withdraw" -> croc ? "sewer crocs have no geyser shell" : null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        return act = new TortoiseStrike(this, m, at);
    }

    @Override
    public TitanAttack start(ImprovisedAttacks.Plan p, Vector3d at) {
        throw new IllegalStateException("it makes nothing up");
    }

    @Override
    public Set<String> madeUp() {
        return Set.of();
    }

    @Override
    public List<ImprovisedAttacks.Plan> plans(
            Vector3d target, boolean rider, Ground world, Random rng) {
        return List.of();
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!started || act != null || asleep() || dying || cannot(m) != null || learn.stumbling())
            return false;
        if (m.name.equals("withdraw")) return true;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                in = frame(then);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        return off < m.angle
                && flat > m.near
                && flat < m.far
                && in.y > -hip - 10 * s
                && in.y < (m.name.equals("eruption") ? 30 : 12) * s;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        double d = Math.hypot(frame(at).x, frame(at).z) / s;
        return switch (m.name) {
            case "death_roll" -> d < 42 ? 2.8 : 0.8;
            case "bite" -> d < 40 ? 1.3 : 0.4;
            case "steam" -> d > 22 && d < 50 ? 1.4 : 0.5;
            case "stamp" -> d < 34 ? 1.1 : 0.3;
            case "eruption" -> d > 30 ? 1.5 : 0.8;
            case "withdraw" -> 1;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("eruption") ? 8 : 12;
    }

    @Override
    public double armorMultiplier(Vector3d at, boolean trunk) {
        TortoiseStrike a = act;
        if (a == null || !a.is("withdraw") || a.draw < 0.5 || inCrater(at)) return 1;
        return n("withdrawTakes", 0.2);
    }

    @Override
    public boolean asleep() {
        return sleep || slept > 0;
    }

    @Override
    public boolean sleeping() {
        return sleep;
    }

    @Override
    public void bedded(boolean first) {
        if (sleep && slept >= 1) return;
        sleep = true;
        slept = 1;
        halt();
        if (act != null) {
            act.abort();
            act = null;
        }
        started = false;
    }

    public boolean beds() {
        if (!started || sleep || dying || lame || act != null) return false;
        halt();
        sleep = true;
        log.accept("draws itself into its shell");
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
        stir = 0;
        log.accept("wakes" + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at)));
        shows.at("geyser", vent(), 1.2 * q);
        for (Vector3d p : vents()) puff(p, 1.2);
    }

    @Override
    public double bears(Vector3d at) {
        return inCrater(at) ? n("craterWakes", 3) : Double.POSITIVE_INFINITY;
    }

    private void puff(Vector3d at, double size) {
        shows.at("puff", at, size * q);
    }

    @Override
    public boolean dies() {
        if (!started) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        halt();
        dying = true;
        died = 0;
        log.accept("sinks onto its plastron and dies");
        return true;
    }

    @Override
    public boolean dead() {
        return dying && died > 4.5 * q;
    }

    @Override
    void tick(double dt, Ground ground) {
        world = ground;
        time += dt;
        if (!started) begins();
        learn.tick(dt);
        reflex.tick(dt, 1);
        if (dying) died += dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (legs() < 3 && !lame) {
            lame = true;
            if (act != null && !act.is("withdraw") && !act.is("eruption")) {
                act.abort();
            }
            log.accept("sinks onto its plastron");
            onFell.run();
        }
        if (asleep()) sleeps(dt);
        else if (!phys.falling() && !phys.stunned()) travels(dt);
        else {
            v *= Math.exp(-3 * dt);
            turn *= Math.exp(-3 * dt);
        }
        if (!asleep() && !dying && recoilTimer > 0) {
            double rf = recoilDtFactor(dt);
            if (recoilTimer > 0.05 && v > 0) v = 0;
            else v *= rf;
        }
        boolean croc = g.kind == TitanSpecies.SEWERCROC;
        double hipH = hip * (croc ? 0.66 : 1.0);
        if (!phys.falling() && !phys.tipping) {
            double stepDx = Math.sin(heading) * v * dt, stepDz = Math.cos(heading) * v * dt;
            GroundPhysics.WallResult wr =
                    GroundPhysics.resolveHorizontal(
                            pos,
                            stepDx,
                            stepDz,
                            heading,
                            8 * s,
                            14 * s,
                            GroundPhysics.wallBase(world, pos, hipH, floor),
                            3.0 * s,
                            hipH + 12 * s,
                            heavyCrusher(),
                            rock,
                            clear);
            pos.x += wr.dx();
            pos.z += wr.dz();
            if (wr.blocked()) v *= 0.25;
            heading = KinematicRig.wrap(heading + turn * dt);
        }
        if (!asleep() && !dying) drainKnockback(dt, pos);
        floor = KinematicRig.lerp(floor, ground(), 1 - Math.exp(-6 * dt));
        boolean can = !lame && !asleep() && !dying && !phys.falling() && !phys.stunned();
        double step = n("step", 1.3) * q * (croc ? 0.68 : 1.0) * (legs() < 4 ? 1.25 : 1),
                most = Math.toRadians(n("turn", 6) * (croc ? 1.6 : 1.0)) / q;
        boolean holds = act != null && act.holdsFeet();
        gait.feet(
                dt,
                holds,
                can,
                pos,
                heading,
                v,
                turn,
                most,
                step,
                hipH,
                n("lifts", 3.2) * (croc ? 0.65 : 1.0),
                world,
                clear,
                floor,
                onFootLanded);
        if (!asleep()) {
            boolean wasAir = phys.falling();
            double drop =
                    phys.step(
                            dt,
                            s,
                            pos,
                            heading,
                            hipH,
                            Math.max(2.0 * s, hipH * 0.72),
                            8 * s,
                            14 * s,
                            leg,
                            3,
                            Math.max(2.2 * s, leg[0].half),
                            world,
                            rock);
            if (wasAir && !phys.falling()) {
                floor = pos.y - hipH;
                stand.set(pos.y);
                for (int i = 0; i < 4; i++)
                    if (leg[i].alive()) {
                        Vector3d p = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                        p.y = top(p.x, p.z);
                        leg[i].at.set(p);
                        leg[i].swinging = false;
                        leg[i].contact = true;
                    }
                if (drop > 3.0)
                    onGroundImpact.accept(drop, new Vector3d(pos.x, pos.y - hipH * 0.72, pos.z));
            }
        }
        steams(dt);
        poses(dt);
    }

    private double ground() {
        double h = 0;
        for (Vector3d r : rest) {
            Vector3d p = new Vector3d(r).rotateY(heading);
            h += top(pos.x + p.x, pos.z + p.z) / 4;
        }
        return h;
    }

    private void begins() {
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
        heading = Math.atan2(f.x, f.z);
        pos.set(root.pos);
        floor = ground();
        if (asleep()) pos.y = floor + hip;
        stand.set(pos.y);
        pitch.set(0);
        roll.set(0);
        in.set(asleep() ? 1 : 0);
        for (int i = 0; i < 4; i++) {
            held[i] = asleep();
            heldU[i].identity();
            heldL[i].identity();
            Vector3d p = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
            p.y = top(p.x, p.z);
            leg[i].at.set(p);
            leg[i].footRot.rotationY(heading);
            leg[i].contact = true;
            leg[i].swinging = false;
            lifted[i] = false;
        }
        neck.read();
        tail.read();
        v = turn = 0;
        gait.reset();
        started = true;
    }

    private void travels(double dt) {
        double step = n("step", 1.3) * cadenceScale() * (legs() < 4 ? 1.25 : 1),
                most = Math.toRadians(n("turn", 6)) * inertiaScale();
        double walk =
                n("stride", 13)
                        * s
                        / (4 * step)
                        * learn.speed()
                        * (lame ? n("crawl", 0.25) : legs() < 4 ? 0.6 : 1);
        double want = 0, aim = Double.NaN;
        if (act != null) {
            if (act.turns() && Math.hypot(act.strike.x - pos.x, act.strike.z - pos.z) > 4 * s)
                aim = Math.atan2(act.strike.x - pos.x, act.strike.z - pos.z);
        } else if (hasGoal) {
            double dx = goal.x - pos.x, dz = goal.z - pos.z, d = Math.hypot(dx, dz);
            if (d <= stopAt + (moving ? 0 : slack)) {
                if (!moving || d <= stopAt) {
                    moving = false;
                    if (d <= stopAt + 1) hasGoal = false;
                }
            } else moving = true;
            aim = Math.atan2(dx, dz);
            double off = Math.abs(KinematicRig.wrap(aim - heading));
            if (moving)
                want =
                        walk
                                * KinematicRig.clamp((d - stopAt) / (8 * s), 0.35, 1)
                                * KinematicRig.ease(1.2 - off / 0.9);
        } else if (hasLook) aim = Math.atan2(look.x - pos.x, look.z - pos.z);
        if (dying) {
            want = 0;
            aim = Double.NaN;
        }
        double drive = act == null ? Double.NaN : act.drive();
        if (!Double.isNaN(drive))
            v += (drive * speedScale() - v) * (1 - Math.exp(-5 * dt * inertiaScale()));
        else v += (want * gait.beat(step) - v) * (1 - Math.exp(-1.3 * dt * inertiaScale()));
        double to = 0;
        if (!Double.isNaN(aim)) {
            double err = KinematicRig.wrap(aim - heading);
            if (!hasGoal && act == null && Math.abs(err) < Math.toRadians(faceWithin)) err = 0;
            to = KinematicRig.clamp(0.6 * err / q, -most, most);
        }
        turn += (to - turn) * (1 - Math.exp(-1.2 * dt / q));
        if (lame) turn *= 0.5;
        double nx = pos.x + Math.sin(heading) * v * dt, nz = pos.z + Math.cos(heading) * v * dt;
        if (Math.abs(v) > 0.05 && !open(nx, nz) && open(pos.x, pos.z)) {
            log.accept("does not go on: somebody lives before it");
            halt();
            v = 0;
        }
    }

    private void sleeps(double dt) {
        v *= Math.exp(-4 * dt / q);
        turn *= Math.exp(-4 * dt / q);
        moving = false;
        slept =
                KinematicRig.clamp(
                        slept + (sleep ? dt / (n("drawsIn", 4) * q) : -dt / (n("comesOut", 3) * q)),
                        0,
                        1);
        if (!sleep && slept == 0) log.accept("stands");
    }

    private void steams(double dt) {
        if (dying || (puffs -= dt) > 0) return;
        puffs =
                (asleep() ? n("puffEvery", 9) * (1 - 0.6 * stir) : n("puffEvery", 9) * 0.7)
                        * (0.6 + 0.8 * rng.nextDouble())
                        * q;
        if (vents.isEmpty() || rng.nextDouble() < 0.5) puff(vent(), 1.3 + stir);
        else puff(vents().get(rng.nextInt(vents.size())), 0.9 + 0.5 * stir);
    }

    private void poses(double dt) {
        TortoiseStrike a = act;
        double drawTo =
                Math.max(
                        KinematicRig.ease(slept),
                        Math.max(
                                dying ? KinematicRig.ease(Math.min(1, died / (3 * q))) : 0,
                                a == null ? 0 : a.draw));
        if (a != null && a.is("death_roll") && a.t >= 0.65 && a.t <= 2.35) drawTo = 1.0;
        in.to(drawTo, (a != null && (a.is("withdraw") || a.is("death_roll")) ? 12 : 2.2) / q, dt);
        in.x = KinematicRig.clamp(in.x, 0, 1);
        double drawnIn = in.x, sunk = Math.max(drawnIn, lame ? 0.75 : 0);
        double gf = 0, gb = 0, gl = 0, gr = 0;
        for (int i = 0; i < 4; i++) {
            double y =
                    leg[i].alive()
                            ? (lifted[i]
                                    ? keep[i].y
                                    : leg[i].swinging
                                            ? Math.min(leg[i].at.y, leg[i].target().y)
                                            : leg[i].at.y)
                            : floor - 2 * s;
            if (i < 2) gf += y / 2;
            else gb += y / 2;
            if (i % 2 == 0) gl += y / 2;
            else gr += y / 2;
        }
        double span = Math.max(1, rest[0].z - rest[2].z), wide = Math.max(1, rest[0].x - rest[1].x);
        double up = Math.atan2(gf - gb, span), side = Math.atan2(gl - gr, wide);
        double[] k = gait.lean(dt, q, Math.toRadians(3.2));
        double rocks = Math.toRadians(n("rocks", 2.4));
        pitch.to(
                (up * 0.8 + 0.3 * rocks * k[1] - Math.toRadians(0.5) * gait.rock) * (1 - sunk),
                2.4 / q,
                dt);
        roll.to((side * 0.7 + rocks * k[0] + (lame ? 0 : k[2])) * (1 - sunk), 2.4 / q, dt);
        boolean croc = g.kind == TitanSpecies.SEWERCROC;
        double hipH = hip * (croc ? 0.66 : 1.0);
        if (phys.falling() || phys.tipping) stand.set(pos.y);
        else {
            stand.to(Math.max(floor + hipH, phys.bellyFloorY), 1.6 / q, dt);
            pos.y = stand.x;
        }
        double breath = Math.sin(time * 0.8 / q) * (0.08 + 0.12 * stir) * s;
        double crocDrive =
                croc && !asleep() && !dying
                        ? KinematicRig.clamp(Math.abs(v) / (2.2 * q), 0, 1.3)
                        : 0;
        double crocSway = croc ? Math.sin(time * 3.8 / q) * Math.toRadians(8.5) * crocDrive : 0;
        double ap = a == null ? 0 : a.pitch,
                ay = a == null ? 0 : a.yaw,
                ar = a == null ? 0 : a.roll;
        root.rot
                .rotationY(heading + crocSway + learn.yaw + reflex.yaw + ay)
                .rotateX(-pitch.x + learn.pitch + reflex.pitch + phys.tipPitch)
                .rotateZ(roll.x + learn.roll + reflex.roll + ar + phys.tipRoll);
        Vector3d lf = leftOf(), ah = ahead();
        root.pos
                .set(
                        pos.x,
                        pos.y - low * sunk + breath + learn.up + reflex.up + (a == null ? 0 : a.up),
                        pos.z)
                .add(new Vector3d(lf).mul(learn.side + (a == null ? 0 : a.aside)))
                .add(new Vector3d(ah).mul(a == null ? 0 : a.ahead));
        if (ap > 1e-4) {
            Vector3d hp = new Vector3d(0, rest[2].y + hip * 0.9, rest[2].z),
                    hw = root.rot.transform(new Vector3d(hp)).add(root.pos);
            root.rot.rotateX(-ap);
            root.pos.set(hw).sub(root.rot.transform(new Vector3d(hp)));
        } else if (ap < -1e-4) root.rot.rotateX(-ap);
        double lift = a == null ? 0 : a.front;
        for (int i = 0; i < 4; i++) {
            Limb b = leg[i];
            if (!b.alive()) {
                if (b.upper.alive()) {
                    b.upper.local.slerp(
                            new Quaterniond(inU[i]).slerp(new Quaterniond(), 0.4),
                            1 - Math.exp(-3 * dt / q));
                    b.upper.follow();
                }
                continue;
            }
            Vector3d hw = root.rot.transform(new Vector3d(b.upper.offset)).add(root.pos);
            if (i < 2 && lift > 0.01 && !b.swinging) {
                if (!lifted[i]) {
                    lifted[i] = true;
                    keep[i].set(b.at);
                }
                Vector3d tuck =
                        root.rot
                                .transform(
                                        new Vector3d(
                                                (i == 0 ? 1 : -1) * 0.3 * b.len,
                                                -0.55 * b.len,
                                                0.45 * b.len))
                                .add(hw);
                b.at.set(keep[i]).lerp(tuck, KinematicRig.ease(lift));
            } else if (lifted[i]) {
                lifted[i] = false;
                Vector3d h =
                        new Vector3d(rest[i])
                                .rotateY(heading)
                                .add(pos.x, 0, pos.z)
                                .add(ahead().mul(1.5 * s));
                h.y = top(h.x, h.z);
                b.at.set(h);
                onFootLanded.accept(b, 1.0);
            }
            Vector3d target = b.swinging ? b.goal : b.at;
            double ox = target.x, oy = target.y, oz = target.z;
            double maxFootY = hw.y - (b.swinging || lifted[i] ? 0.28 : 0.34) * b.len;
            if (target.y > maxFootY) target.y = maxFootY;
            double dist = target.distance(hw);
            if (dist > 0.96 * b.len) target.sub(hw).normalize(0.96 * b.len).add(hw);
            if (drawnIn > 0.001 && !lifted[i]) {
                if (!held[i]) {
                    held[i] = true;
                    b.solve(root.rot, 0, dt);
                    heldU[i].set(b.upper.local);
                    heldL[i].set(b.lower.local);
                }
                target.set(ox, oy, oz);
                b.upper.local.set(heldU[i]).slerp(inU[i], drawnIn);
                b.upper.follow();
                b.lower.local.set(heldL[i]).slerp(inL[i], drawnIn);
                b.lower.follow();
                continue;
            }
            held[i] = false;
            b.solve(root.rot, 0, dt);
            target.set(ox, oy, oz);
        }
        if (time > nextLook) {
            nextLook = time + (2.5 + 4 * rng.nextDouble()) * q;
            lookYaw = (rng.nextDouble() - 0.5) * 0.7;
            lookPitch = (rng.nextDouble() - 0.4) * 0.25;
        }
        double wy = lookYaw, wp = lookPitch;
        if (hasLook) {
            Vector3d o = frame(look);
            wy = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.8, 0.8);
            wp =
                    KinematicRig.clamp(
                            -Math.atan2(o.y - 4 * s, Math.max(6 * s, Math.hypot(o.x, o.z))),
                            -0.45,
                            0.5);
        }
        if (a != null) {
            wy = KinematicRig.lerp(wy, a.headYaw, a.weight);
            wp = KinematicRig.lerp(wp, a.headPitch, a.weight);
        }
        headYaw.to(wy + reflex.headYaw, 2.6 / q, dt);
        headPitch.to(wp + reflex.headPitch, 2.6 / q, dt);
        if (neck.alive()) {
            neck.local
                    .rotationYXZ(
                            0.55 * headYaw.x - crocSway * 0.7,
                            0.5 * headPitch.x + (a == null ? 0 : a.neck),
                            0)
                    .slerp(inNeck, drawnIn);
            neck.follow();
        }
        if (head.alive()) {
            head.local
                    .rotationYXZ(0.45 * headYaw.x - crocSway * 0.3, 0.5 * headPitch.x, 0)
                    .slerp(inHead, drawnIn);
            head.follow();
        }
        double crocTail =
                croc
                        ? -Math.sin(time * 3.8 / q - 0.6)
                                * Math.toRadians(28)
                                * Math.max(0.25, crocDrive)
                        : 0.12 * Math.sin(time * 0.6 / q);
        if (tail.alive()) {
            tail.local.rotationYXZ(crocTail - 0.4 * turn * q, 0, 0).slerp(inTail, drawnIn);
            tail.follow();
        }
    }
}
