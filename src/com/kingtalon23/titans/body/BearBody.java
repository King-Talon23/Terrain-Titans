package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.BearLife;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.BearStrike;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.BearShape;
import com.kingtalon23.titans.shape.QuadrupedShape;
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
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class BearBody extends TitanBody {
    public interface Land {
        void effect(String kind, Vector3d at, double power);

        void dust(String kind, Vector3d at, double size);

        void sound(String event, Vector3d at);

        void eyes(List<Vector3d> at, boolean lit);
    }

    public Land land =
            new Land() {
                public void effect(String kind, Vector3d at, double power) {}

                public void dust(String kind, Vector3d at, double size) {}

                public void sound(String event, Vector3d at) {}

                public void eyes(List<Vector3d> at, boolean lit) {}
            };

    static final Map<String, Double> N = new HashMap<>();

    public static void load() {
        N.clear();
        try (InputStream in = BearBody.class.getResourceAsStream("/titans/moves/bear.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("gait");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_")) N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/bear.json: no numbers for its walk (" + e + "); using built-in ones");
        }
    }

    public static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    public static String as(String move) {
        return move;
    }

    private static Quaterniond folded(boolean front, boolean upper) {
        return new Quaterniond();
    }

    public static String part(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    final QuadrupedShape g;
    public final BearShape bs;
    public final double s, q, hip, low;
    private final Limb[] leg = new Limb[4];
    private final Vector3d[] rest = new Vector3d[4];
    private final Quaterniond[] inU = new Quaterniond[4], inL = new Quaterniond[4];
    private final Quaterniond inHead = new Quaterniond().rotateX(Math.toRadians(n("sleepHead", 0))),
            inNeck = new Quaterniond().rotateX(Math.toRadians(n("sleepNeck", 110)));
    private final Bone hornL, hornR;
    private final List<Vector3d> tipsL = new ArrayList<>(), tipsR = new ArrayList<>();
    private final TortoiseGait gait;
    private final GroundPhysics.State phys = new GroundPhysics.State(4);
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs;
    private final Random rng;
    private final Vector3d muzzle, frontL, frontR, midL, midR;
    private final List<Vector3d> eyes = new ArrayList<>();
    @Nullable BearStrike act;

    public final Vector3d pos = new Vector3d();
    double heading;
    private double time, v, turn, floor;
    private final Spring stand = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            headYaw = new Spring(),
            headPitch = new Spring(),
            in = new Spring();
    private boolean sleep, lame, dying, lit = true;
    private double slept, stir, died, nextLook, lookYaw, lookPitch, bleat = 6, risen;
    private final boolean[] lifted = new boolean[4], held = new boolean[4];
    private final double[] rising = new double[4];
    private final Quaterniond[] heldU = new Quaterniond[4], heldL = new Quaterniond[4];
    private final Vector3d[] keep = {
        new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    };
    private Ground world = (x, z, near) -> Double.NaN;

    double leapT = -1;
    private double leapCrouch, leapFly, leapLand, leapHigh, leapCooldown;
    private final Vector3d leapV = new Vector3d();
    private final Vector3d leapFrom = new Vector3d(), leapTo = new Vector3d();
    private final Vector3d[] leapFoot = {
        new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    };
    private boolean leapLanded;
    int leaps;
    private final Bone neck, jaw;
    private double gallop, gaitPhase, jawOpen;
    private boolean climbing;
    private double climbT;
    private final Vector3d climbBase = new Vector3d();
    private static final Quaterniond IDENT = new Quaterniond();
    private static final double SPLIT = 0.6;

    public BearBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (QuadrupedShape) shape;
        bs = shape instanceof BearShape b ? b : null;
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 47 + 29);
        TitanShape sh = shape;
        TitanShape.V mid = sh.joint(sh.parts.get(0));
        double h = 0;
        for (int i = 0; i < 4; i++) {
            String name = QuadrupedShape.LEGS[i];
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
                            1.6 * s);
            leg[i].support = true;
            rest[i] = new Vector3d(b[2].x() - mid.x(), b[2].y() - mid.y(), b[2].z() - mid.z());
            h -= rest[i].y / 4;
            inU[i] = folded(i < 2, true);
            inL[i] = folded(i < 2, false);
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
        low = bs != null ? bs.sleepDrop() : 3.2 * s;
        limbs = List.of(leg);
        neck = bone.apply("neck");
        jaw = bone.apply("jaw");
        members.add(new Member("neck", new Bone[] {neck}, null, 0, false, true));
        hornL = bone.apply(g.hornPart(1));
        hornR = bone.apply(g.hornPart(-1));
        TitanShape.V hj = null;
        for (TitanShape.Part p : sh.parts) if (p.name.equals("head")) hj = sh.joint(p);
        muzzle = rel(g.muzzle(), hj);
        frontL = rel(g.hornFront(1), hj);
        frontR = rel(g.hornFront(-1), hj);
        midL = rel(g.hornMid(1), hj);
        midR = rel(g.hornMid(-1), hj);
        for (TitanShape.V e : g.eyes()) eyes.add(rel(e, hj));
        for (TitanShape.V t : g.tips(1)) tipsL.add(rel(t, hj));
        for (TitanShape.V t : g.tips(-1)) tipsR.add(rel(t, hj));
        gait = new TortoiseGait(leg, rest, s, rng);
        gait.pace = TortoiseGait.Pace.BEAR;
        learn = new CombatLearning(this, seed);
    }

    private static Vector3d rel(TitanShape.V p, TitanShape.V o) {
        return new Vector3d(p.x() - o.x(), p.y() - o.y(), p.z() - o.z());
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
        return muzzle();
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -15 * s)).add(root.pos);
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
        return n("climbs", 4) * s;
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
        return 240;
    }

    @Override
    public double hears() {
        return 1.3;
    }

    @Override
    public double effort() {
        return Math.abs(v) / (n("walk", 4.5) * q);
    }

    @Override
    public boolean ready() {
        return started && !lame && !asleep() && act == null && !dying && !swings() && leapT < 0;
    }

    @Override
    public String notReady() {
        return !started
                ? "not started"
                : asleep()
                        ? "asleep"
                        : lame
                                ? "down"
                                : act != null
                                        ? "at a blow"
                                        : leapT >= 0
                                                ? "leaping"
                                                : swings() ? "a foot in the air" : "-";
    }

    @Override
    public boolean standing() {
        return started && !lame && !asleep() && act == null && !dying && leapT < 0;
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
        return head.alive() && neck.alive();
    }

    @Override
    public Fall falls(Member lost) {
        if (lost.limb() == null)
            return new Fall(false, false, "shakes its head; the bark falls as wood");
        return legs() < 3
                ? new Fall(legs() == 0, true, "goes down on its chest")
                : new Fall(false, false, "stumbles and goes on three legs");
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
        return new BearLife(mind, this, around, seed);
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

    public boolean hasHead() {
        return head.alive() && neck.alive();
    }

    public boolean horns() {
        return leg[0].alive() || leg[1].alive();
    }

    public boolean paw(int side) {
        return leg[side > 0 ? 0 : 1].alive();
    }

    public Vector3d pawAt(int side) {
        return new Vector3d(leg[side > 0 ? 0 : 1].at);
    }

    public Vector3d forePaws() {
        return new Vector3d(leg[0].at).add(leg[1].at).mul(0.5);
    }

    public Vector3d chest() {
        return root.rot.transform(new Vector3d(0, -1.5 * s, g.halfL() * 0.55 * s)).add(root.pos);
    }

    private boolean swings() {
        for (Limb l : leg) if (l.alive() && l.swinging) return true;
        return false;
    }

    double clock() {
        return time;
    }

    public Vector3d ahead() {
        return new Vector3d(Math.sin(heading), 0, Math.cos(heading));
    }

    public Vector3d leftOf() {
        return new Vector3d(Math.cos(heading), 0, -Math.sin(heading));
    }

    public Vector3d frame(Vector3d p) {
        Vector3d d = new Vector3d(p).sub(pos);
        return new Vector3d(d.dot(leftOf()), d.y, d.dot(ahead()));
    }

    Vector3d local(Vector3d p) {
        return root.rot.transformInverse(new Vector3d(p).sub(root.pos));
    }

    private Vector3d onHead(Vector3d o) {
        return head.rot.transform(new Vector3d(o)).add(head.pos);
    }

    public Vector3d muzzle() {
        return onHead(muzzle);
    }

    public Quaterniond headRot() {
        return new Quaterniond(head.rot);
    }

    Vector3d brow() {
        if (hornL.alive() && hornR.alive()) return onHead(frontL).add(onHead(frontR)).mul(0.5);
        return onHead(hornL.alive() ? frontL : hornR.alive() ? frontR : muzzle);
    }

    Vector3d curl(int side) {
        return onHead(side > 0 ? midL : midR);
    }

    boolean curl(int side, boolean alive) {
        return (side > 0 ? hornL : hornR).alive() == alive;
    }

    List<Vector3d> eyes() {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d e : eyes) l.add(onHead(e));
        return l;
    }

    Vector3d facing() {
        Vector3d f = head.rot.transform(new Vector3d(0, 0, 1));
        f.y = 0;
        return f.lengthSquared() < 1e-6 ? ahead() : f.normalize();
    }

    boolean onBack(Vector3d p) {
        Vector3d o = local(p);
        double x = o.x / (g.halfW() * s), z = o.z / (g.halfL() * s);
        return x * x + z * z < 1.2 && o.y > 1.5 * s;
    }

    Vector3d foreFeet() {
        Vector3d a = new Vector3d();
        int n = 0;
        for (int i = 0; i < 2; i++)
            if (leg[i].alive()) {
                a.add(lifted[i] ? keep[i] : leg[i].at);
                n++;
            }
        if (n == 0) return ahead().mul(16 * s).add(pos.x, groundY(), pos.z);
        return a.div(n);
    }

    double top(double x, double z) {
        double h = find(x, z, pos.y - hip, Math.max(80, 64 * s + 48));
        return Double.isNaN(h) ? pos.y - hip : h;
    }

    double find(double x, double z, double near, double far) {
        double win = Math.max(4, Math.min(climbs(), climbs() * s) + 4), h = world.top(x, z, near);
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
        if (sleep)
            return slept < 1
                    ? "lies down and sinks into the ground"
                    : "asleep, a fallen hollow log";
        if (slept > 0) return "heaves itself up out of the ground";
        if (lame) return "lies on its chest";
        if (leapT >= 0) return "leaps";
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
                "%s, %.1f blocks/s, %d of 4 legs, %s",
                posture(), Math.abs(v), legs(), learn.status());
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
        land.sound("SFX_Bear_Voidtaken_Growl", muzzle());
        land.sound("SFX_Bear_Voidtaken_Stomp_Impact", foreFeet());
        land.dust("step", foreFeet(), q);
    }

    @Override
    public String cues() {
        return shape.kind == TitanSpecies.SLOTH ? "sleep, wake, look, climb" : "sleep, wake, look";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "climb":
                if (shape.kind != TitanSpecies.SLOTH) return "only sloths climb trees";
                if (act != null) {
                    act.abort();
                    act = null;
                }
                halt();
                climbing = true;
                climbT = 0;
                climbBase.set(pos);
                log.accept("wraps its long arms around the tree trunk and climbs slowly up");
                return "climbs the tree";
            case "sleep":
                return asleep()
                        ? "is asleep already"
                        : beds()
                                ? "lies down and sinks into the ground, a fallen log"
                                : "cannot lie down now";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "wakes; its head comes up out of the ground, then the log heaves up";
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
        if (leapT >= 0) return "it is in the air";
        if (lame) return "it cannot stand any more";
        return switch (m.name) {
            case "roar" ->
                    leg[2].alive() && leg[3].alive()
                            ? null
                            : "it cannot stand up without both hind legs";
            case "swipe" -> horns() ? null : "its fore legs are gone";
            case "hug" ->
                    leg[0].alive() && leg[1].alive() && leg[2].alive() && leg[3].alive()
                            ? null
                            : "it cannot rear and hold on fewer than four legs";
            case "lunge" ->
                    !hasHead()
                            ? "its head is gone"
                            : legs() < 4 ? "it cannot lunge on three legs" : null;
            case "treethrow" ->
                    !shape.kind.id().equals("bear") && !shape.kind.id().equals("frostbear")
                            ? "this species does not throw trees"
                            : !hasHead()
                                    ? "its head is gone"
                                    : legs() < 3 ? "it cannot stand" : null;
            case "spiny_roll" ->
                    !shape.kind.id().equals("hedgehog") ? "only cactus hedgehogs curl-roll" : null;
            case "burrow_ambush" ->
                    !shape.kind.id().equals("sandmole")
                            ? "only sandstone moles burrow-ambush"
                            : null;
            case "quill_barrage" ->
                    !shape.kind.id().equals("porcupine")
                            ? "only icicle porcupines fire quill barrages"
                            : null;
            case "shake" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        return act = new BearStrike(this, m, at);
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
        if (!started
                || act != null
                || asleep()
                || dying
                || leapT >= 0
                || cannot(m) != null
                || learn.stumbling()) return false;
        if (as(m.name).equals("shake")) return true;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                in = frame(then);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        return off < m.angle
                && flat > m.near
                && flat < m.far
                && in.y > -hip - 8 * s
                && in.y < 14 * s;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d f = frame(at);
        double d = Math.hypot(f.x, f.z) / s;
        return switch (m.name) {
            case "spiny_roll" -> d > 8 ? 2.8 : 1.0;
            case "burrow_ambush" -> d > 12 ? 2.8 : 0.8;
            case "quill_barrage" -> d < 28 ? 2.8 : 0.6;
            case "lunge" -> d > 28 ? 1.5 : 0.5;
            case "swipe" -> d < 30 ? 1.3 : 0.3;
            case "hug" -> d < 30 ? 1.1 : 0.2;
            case "roar" -> d < 24 ? 1.0 : 0.4;
            case "treethrow" -> d > 30 ? 1.4 : 0.5;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("lunge") || m.name.equals("treethrow") ? 14 : 10;
    }

    @Override
    public double armorMultiplier(Vector3d at, boolean trunk) {
        return 1;
    }

    @Nullable
    Vector3d edge() {
        double here = pos.y - hip, below = n("edgeDrop", 8) * s;
        for (double d = 14 * s; d <= 30 * s; d += 2) {
            Vector3d p = ahead().mul(d).add(pos.x, 0, pos.z);
            double t = find(p.x, p.z, here, 50 * s);
            if (Double.isNaN(t) || t < here - below)
                return new Vector3d(ahead().mul(d - 2).add(pos.x, 0, pos.z)).add(0, here, 0);
        }
        return null;
    }

    @Nullable
    String leapTo(Vector3d at) {
        if (!started || asleep() || lame || dying || act != null || leapT >= 0) return "busy";
        if (legs() < 4) return "it has not four legs";
        double here = pos.y - hip, there = find(at.x, at.z, at.y, 50 * s);
        if (Double.isNaN(there)) return "no ground there";
        double dx = at.x - pos.x, dz = at.z - pos.z, d = Math.hypot(dx, dz), dy = there - here;
        if (d > n("leapFar", 54) * s) return "too far";
        if (dy > n("leapUp", 22) * s) return "too high";
        if (dy < -n("leapDown", 40) * s) return "too deep";
        heading = Math.atan2(dx, dz);
        leapFrom.set(pos);
        leapTo.set(at.x, there + hip, at.z);
        leapCrouch = n("leapCrouch", 0.7) * q;
        double up = Math.max(0, dy) + n("leapClear", 5) * s;
        leapHigh = up;
        leapFly =
                KinematicRig.clamp(
                                Math.sqrt(2 * up / 9.0) + Math.sqrt(2 * (up - dy) / 9.0), 0.9, 3.2)
                        * Math.max(1, q * 0.85);
        leapLand = leapCrouch;
        leapV.set(Math.sin(yaw()), 0, Math.cos(yaw())).mul(Math.max(0, v));
        for (int i = 0; i < 4; i++) {
            if (leg[i].alive() && leg[i].swinging) leg[i].capture();
            leapFoot[i].set(landing(i));
        }
        leapT = 0;
        leapLanded = false;
        v = 0;
        turn = 0;
        moving = false;
        land.sound("SFX_Bear_Grizzly_Run", pos);
        log.accept(
                String.format(
                        "leaps %.0f blocks %s %.0f", d, dy >= 0 ? "up" : "down", Math.abs(dy)));
        return null;
    }

    @Nullable
    private Vector3d leapAhead() {
        if (!hasGoal || leapCooldown > 0 || legs() < 4) return null;
        double here = pos.y - hip,
                step = climbs(),
                dx = goal.x - pos.x,
                dz = goal.z - pos.z,
                togo = Math.hypot(dx, dz),
                far = n("leapFar", 54) * s,
                foot = 18 * s;
        if (togo < 10 * s) return null;
        Vector3d a = new Vector3d(dx / togo, 0, dz / togo);
        double last = here, edgeAt = -1;
        Vector3d low = null;
        for (double d = 2; d <= far + foot; d += 1.5) {
            double t = find(pos.x + a.x * d, pos.z + a.z * d, last, 60 * s);
            if (Double.isNaN(t)) t = last - 60;
            if (edgeAt < 0) {
                if (Math.abs(t - last) > step && d > 6 * s) {
                    edgeAt = d;
                    last = t;
                    continue;
                }
                if (d > 26 * s) return null;
                last = t;
                continue;
            }
            if (Math.abs(t - last) > step) {
                last = t;
                continue;
            }
            double at = d + (t < here - step ? 1.5 * foot : foot);
            if (at - foot > togo + 4 * s) break;
            boolean steady = true;
            for (double e = 3; e <= 2 * foot && steady; e += 3) {
                double t2 = find(pos.x + a.x * (d + e), pos.z + a.z * (d + e), t, 60 * s);
                steady = !Double.isNaN(t2) && Math.abs(t2 - t) <= step;
            }
            if (steady) {
                Vector3d land = new Vector3d(pos.x + a.x * at, t, pos.z + a.z * at);
                if (Math.abs(t - here) <= step || low != null && at > far)
                    return at <= far ? land : low;
                if (low == null) low = land;
            }
            last = t;
        }
        return low != null && low.distance(pos.x, low.y, pos.z) <= far ? low : null;
    }

    private void flies(double dt) {
        leapT += dt;
        double c = leapCrouch,
                f = leapFly,
                l = leapLand,
                crouch = n("leapCrouchDeep", 3.5) * s,
                end = c + f + l;
        double u = KinematicRig.clamp((leapT - c) / f, 0, 1);
        double hx = KinematicRig.lerp(u, KinematicRig.ease(u), 0.18);
        double parabola = 4.0 * u * (1.0 - u);
        double crouchDip =
                leapT < c ? crouch * Math.sin(Math.PI * KinematicRig.clamp(leapT / c, 0, 1)) : 0;
        double landDip =
                leapT > c + f
                        ? crouch
                                * 1.15
                                * Math.sin(Math.PI * KinematicRig.clamp((leapT - c - f) / l, 0, 1))
                        : 0;
        double dip = crouchDip + landDip;
        if (!leapLanded && leapT >= c + f) {
            leapLanded = true;
            lands();
        }
        double ey =
                leapTo.y >= leapFrom.y
                        ? KinematicRig.ease(KinematicRig.clamp(u / 0.55, 0, 1))
                        : KinematicRig.ease(KinematicRig.clamp((u - 0.45) / 0.55, 0, 1));
        double tc = Math.min(leapT, c), carry = tc - tc * tc / (2 * c);
        double fx = leapFrom.x + leapV.x * carry, fz = leapFrom.z + leapV.z * carry;
        pos.set(
                KinematicRig.lerp(fx, leapTo.x, hx),
                KinematicRig.lerp(leapFrom.y, leapTo.y, ey) + leapHigh * parabola - dip,
                KinematicRig.lerp(fz, leapTo.z, hx));
        stand.set(pos.y);
        if (leapT >= end) {
            leapT = -1;
            leaps++;
            leapCooldown = n("leapEvery", 2.5) * q;
            pos.set(leapTo);
            floor = ground();
            stand.set(pos.y);
            for (int i = 0; i < 4; i++) lifted[i] = false;
        }
    }

    private Vector3d landing(int i) {
        double yaw = Math.atan2(leapTo.x - leapFrom.x, leapTo.z - leapFrom.z);
        Vector3d p = new Vector3d(rest[i]).rotateY(yaw).add(leapTo.x, 0, leapTo.z);
        p.y = top(p.x, p.z);
        return p;
    }

    private void lands() {
        Vector3d f = new Vector3d(pos.x, leapTo.y - hip, pos.z);
        land.effect("step", f, 0.8 * q);
        land.dust("step", f, 1.2 * q);
        land.sound("SFX_Golem_Earth_Stomp_Impact", f);
        heading = Math.atan2(leapTo.x - leapFrom.x, leapTo.z - leapFrom.z);
        for (int i = 0; i < 4; i++) {
            leg[i].footRot.rotationY(heading);
            onFootLanded.accept(leg[i], 1.0);
        }
        gait.reset();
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
        eyesLit(false);
    }

    public boolean beds() {
        if (!started || sleep || dying || lame || act != null || leapT >= 0) return false;
        halt();
        sleep = true;
        log.accept("lies down and sinks into the ground, a fallen log");
        land.sound("SFX_Bear_Grizzly_Sleep", muzzle());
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
        risen = 0;
        log.accept(
                "wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + "; its head comes up out of the ground, then the log heaves up");
        eyesLit(true);
        land.effect("heave", new Vector3d(pos.x, groundY(), pos.z), 1.2 * q);
        land.sound("SFX_Golem_Earth_Wake", pos);
    }

    private void eyesLit(boolean on) {
        if (lit != on) {
            lit = on;
            land.eyes(eyes(), on);
        }
    }

    @Override
    public double bears(Vector3d at) {
        return onBack(at) ? n("backWakes", 4) : Double.POSITIVE_INFINITY;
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
        leapT = -1;
        log.accept("goes down on its chest and dies");
        land.sound("SFX_Bear_Grizzly_Death", muzzle());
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
        leapCooldown -= dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (legs() < 3 && !lame) {
            lame = true;
            leapT = -1;
            if (act != null) act.abort();
            log.accept("goes down on its chest");
            onFell.run();
        }
        if (climbing) {
            climbT += dt;
            double ramp = KinematicRig.ease(KinematicRig.clamp(climbT / 2.2, 0, 1));
            double climbH = Math.min(13.5 * s, Math.max(0, (climbT - 1.2) * 1.45 * s));
            pos.set(
                    climbBase.x + Math.sin(heading) * 3.5 * s * ramp,
                    climbBase.y + climbH,
                    climbBase.z + Math.cos(heading) * 3.5 * s * ramp);
            stand.set(pos.y);
            double crawlCycle = climbT < 10.5 ? climbT * 1.4 : 10.5 * 1.4;
            double climbRoll = Math.sin(crawlCycle) * Math.toRadians(6.5) * ramp;
            root.rot.rotationY(heading).rotateX(-Math.toRadians(74) * ramp).rotateZ(climbRoll);
            root.pos.set(pos);
            for (int i = 0; i < 4; i++) {
                Limb b = leg[i];
                if (!b.alive()) continue;
                boolean front = i < 2;
                int ls = i % 2 == 0 ? 1 : -1;
                double ph = crawlCycle + (i == 0 ? 0 : i == 1 ? Math.PI : i == 2 ? Math.PI : 0);
                double reachZ = (front ? 10.5 + 3.2 * Math.sin(ph) : -4.8 + 2.2 * Math.sin(ph)) * s;
                double hugX = ls * (front ? 4.4 : 4.0) * s;
                double hugY = (front ? -4.2 : -4.6) * s;
                Vector3d hw = root.rot.transform(new Vector3d(b.upper.offset)).add(root.pos);
                Vector3d climbAt =
                        root.rot.transform(new Vector3d(hugX, hugY, reachZ)).add(root.pos);
                b.at.lerp(climbAt, 1 - Math.exp(-10.0 * dt));
                double dist = b.at.distance(hw);
                if (dist > 0.96 * b.len) b.at.sub(hw).normalize(0.96 * b.len).add(hw);
                b.solve(root.rot, 0, dt);
            }
            double lookSide = Math.sin(climbT * 0.55) * 0.55;
            if (neck.alive()) {
                neck.local.rotationYXZ(lookSide * 0.5, Math.toRadians(22) * ramp, 0);
                neck.follow();
            }
            if (head.alive()) {
                head.local.rotationYXZ(
                        lookSide * 0.6,
                        Math.toRadians(36) * ramp,
                        Math.sin(climbT * 0.7) * Math.toRadians(12));
                head.follow();
            }
            if (jaw != null && jaw.alive()) {
                jaw.local.identity();
                jaw.follow();
            }
            return;
        }
        if (leapT >= 0) flies(dt);
        else {
            if (asleep()) sleeps(dt);
            else if (!phys.falling() && !phys.stunned()) travels(dt);
            else {
                v *= Math.exp(-3 * dt);
                turn *= Math.exp(-3 * dt);
            }
            if (!asleep() && !dying && recoilTimer > 0) {
                if (knockVel.lengthSquared() > 0.25 && recoilTimer > 0.05 && v > 0) v = 0;
                else v *= 0.88;
            }
            boolean isSloth = shape.kind == TitanSpecies.SLOTH;
            double hipH =
                    (shape.kind == TitanSpecies.HEDGEHOG || shape.kind == TitanSpecies.PORCUPINE)
                            ? hip * 0.90
                            : hip;
            if (!phys.falling() && !phys.tipping) {
                double slothMul = isSloth ? 0.24 : 1.0;
                double stepDx = Math.sin(heading) * v * slothMul * dt,
                        stepDz = Math.cos(heading) * v * slothMul * dt;
                double wallHalfL =
                        (shape.kind == TitanSpecies.SANDMOLE && v > 0) ? 37.0 * s : 12 * s;
                GroundPhysics.WallResult wr =
                        GroundPhysics.resolveHorizontal(
                                pos,
                                stepDx,
                                stepDz,
                                heading,
                                7 * s,
                                wallHalfL,
                                GroundPhysics.wallBase(world, pos, hipH, floor),
                                3.0 * s,
                                hipH + 10 * s,
                                !isSloth && structureCrusher(),
                                rock,
                                isSloth ? null : clear);
                pos.x += wr.dx();
                pos.z += wr.dz();
                if (wr.blocked()) v *= 0.25;
                heading = KinematicRig.wrap(heading + turn * (isSloth ? 0.35 : 1.0) * dt);
            }
            if (!asleep() && !dying) {
                double px0 = pos.x, pz0 = pos.z;
                if (drainKnockback(dt, pos)) {
                    double kdx = (pos.x - px0) * 0.45, kdz = (pos.z - pz0) * 0.45;
                    for (int i = 0; i < 4; i++)
                        if (leg[i] != null && leg[i].alive() && !leg[i].swinging) {
                            leg[i].at.x += kdx;
                            leg[i].at.z += kdz;
                            leg[i].at.y = top(leg[i].at.x, leg[i].at.z);
                        }
                }
            }
            floor = KinematicRig.lerp(floor, ground(), 1 - Math.exp(-6 * dt));
            boolean can = !lame && !asleep() && !dying && !phys.falling() && !phys.stunned();
            double stepMul = (knockVel.lengthSquared() > 0.25) ? 0.50 : 1.0;
            double
                    step =
                            stepSeconds()
                                    * stepMul
                                    * (isSloth
                                            ? 2.55
                                            : (shape.kind == TitanSpecies.HEDGEHOG
                                                            || shape.kind == TitanSpecies.PORCUPINE
                                                            || shape.kind == TitanSpecies.SANDMOLE
                                                    ? 0.60
                                                    : 1.0)),
                    most = Math.toRadians(n("turn", 9)) / q;
            boolean anySwinging = false;
            for (int i = 0; i < 4; i++)
                if (leg[i] != null && leg[i].alive() && leg[i].swinging) {
                    anySwinging = true;
                    break;
                }
            boolean holds = act != null && act.holdsFeet() && !anySwinging;
            if (gallop < 0.5)
                gait.feet(
                        dt,
                        holds,
                        can,
                        pos,
                        heading,
                        v * (isSloth ? 0.24 : 1.0),
                        turn,
                        most,
                        step,
                        hipH,
                        n("lifts", 2.6)
                                * (shape.kind == TitanSpecies.SANDMOLE
                                        ? 0.35
                                        : isSloth ? 0.35 : 1.0),
                        world,
                        isSloth ? null : clear,
                        floor,
                        onFootLanded);
            if (!asleep()) {
                double drop =
                        phys.step(
                                dt,
                                s,
                                pos,
                                heading,
                                hipH,
                                Math.max(2.2 * s, hipH * 0.72),
                                7 * s,
                                12 * s,
                                leg,
                                3,
                                Math.max(2.2 * s, leg[0].half),
                                world,
                                rock);
                if (phys.falling() || phys.tipping) floor = pos.y - hipH;
                if (drop > 0) {
                    floor = pos.y - hipH;
                    stand.set(pos.y);
                    if (drop > 3.0)
                        onGroundImpact.accept(
                                drop, new Vector3d(pos.x, pos.y - hipH * 0.72, pos.z));
                    if (drop > 1.0) {
                        for (int i = 0; i < 4; i++)
                            if (leg[i].alive()) {
                                Vector3d p =
                                        new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                                p.y = top(p.x, p.z);
                                leg[i].at.set(p);
                                leg[i].swinging = false;
                                leg[i].contact = true;
                            }
                    }
                }
            }
        }
        sounds(dt);
        poses(dt);
    }

    private double stepSeconds() {
        double base = n("step", 0.9) * cadenceScale() * (legs() < 4 ? 1.25 : 1),
                walk = n("walk", 4.5) * speedScale();
        return base * KinematicRig.clamp(Math.sqrt(walk / Math.max(walk, Math.abs(v))), 0.45, 1);
    }

    private double ground() {
        double h = 0, far = Math.max(80, 64 * s + 48);
        int n = 0;
        for (Vector3d r : rest) {
            Vector3d p = new Vector3d(r).rotateY(heading);
            double t = find(pos.x + p.x, pos.z + p.z, pos.y - hip, far);
            if (!Double.isNaN(t)) {
                h += t;
                n++;
            }
        }
        return n > 0 ? h / n : pos.y - hip;
    }

    private void begins() {
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
        f.y = 0;
        heading = f.lengthSquared() < 1e-6 ? 0 : Math.atan2(f.x, f.z);
        pos.set(root.pos);
        double t = ground();
        floor = Double.isNaN(t) ? pos.y - hip : t;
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
        }
        v = turn = 0;
        gait.reset();
        started = true;
        if (asleep()) eyesLit(false);
    }

    private void travels(double dt) {
        double step = stepSeconds(), most = Math.toRadians(n("turn", 9)) * inertiaScale();
        double walk =
                n("walk", 4.5) * speedScale() * learn.speed() * (lame ? 0.2 : legs() < 4 ? 0.6 : 1);
        double want = 0, aim = Double.NaN, drive = act == null ? Double.NaN : act.drive();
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
            drive = Double.NaN;
        }
        if (!Double.isNaN(drive))
            v +=
                    (drive * speedScale() - v)
                            * (1 - Math.exp(-n("charges", 4) * dt * inertiaScale()));
        else v += (want * gait.beat(step) - v) * (1 - Math.exp(-1.6 * dt * inertiaScale()));
        double to = 0;
        if (!Double.isNaN(aim)) {
            double err = KinematicRig.wrap(aim - heading);
            if (!hasGoal && act == null && Math.abs(err) < Math.toRadians(faceWithin)) err = 0;
            to = KinematicRig.clamp(0.7 * err / q, -most, most);
        }
        turn += (to - turn) * (1 - Math.exp(-1.4 * dt / q));
        double nx = pos.x + Math.sin(heading) * v * dt, nz = pos.z + Math.cos(heading) * v * dt;
        if (Math.abs(v) > 0.05 && !open(nx, nz) && open(pos.x, pos.z)) {
            log.accept("does not go on: somebody lives before it");
            halt();
            v = 0;
            if (act != null) act.abort();
        }
    }

    private static double soft(double t) {
        return t * t * t * (t * (6 * t - 15) + 10);
    }

    private void sleeps(double dt) {
        v *= Math.exp(-4 * dt / q);
        turn *= Math.exp(-4 * dt / q);
        moving = false;
        double was = slept;
        slept =
                KinematicRig.clamp(
                        slept + (sleep ? dt / (n("liesDown", 5) * q) : -dt / (n("rises", 5.5) * q)),
                        0,
                        1);
        if (sleep && was < 1 && slept >= 1) eyesLit(false);
        if (!sleep && slept < 1) {
            risen += dt;
            if (risen > 0.5 * q) {
                risen = 0;
                land.dust(
                        "clods",
                        slept > SPLIT
                                ? muzzle()
                                : root.rot
                                        .transform(
                                                new Vector3d(
                                                        (rng.nextDouble() - 0.5) * 10 * s,
                                                        5 * s,
                                                        (rng.nextDouble() - 0.5) * 30 * s))
                                        .add(root.pos),
                        q);
            }
        }
        if (!sleep && slept == 0) {
            log.accept("stands");
            land.sound("SFX_Bear_Grizzly_Alerted", muzzle());
        }
    }

    private void sounds(double dt) {
        if (dying || asleep() || (bleat -= dt) > 0) return;
        bleat = (9 + 8 * rng.nextDouble()) * q;
        if (Math.abs(v) > 0.5 * n("walk", 4.5) * q) land.sound("SFX_Bear_Walk", pos);
    }

    private void poses(double dt) {
        BearStrike a = act;
        double lieTo =
                Math.max(
                        KinematicRig.ease(slept),
                        dying ? KinematicRig.ease(Math.min(1, died / (3 * q))) : 0);
        in.to(lieTo, 2.2 / q, dt);
        in.x = KinematicRig.clamp(in.x, 0, 1);
        double lain = in.x,
                sunk =
                        Math.max(
                                !dying ? soft(KinematicRig.clamp(lain / SPLIT, 0, 1)) : lain,
                                lame ? 0.6 : 0);
        double fold = !dying ? soft(KinematicRig.clamp((lain - SPLIT) / (1 - SPLIT), 0, 1)) : 0;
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
        double[] k = gait.lean(dt, q, Math.toRadians(2.0));
        double sway = Math.toRadians(n("sway", 1.2));
        boolean air = leapT >= 0;
        double leapPitch = 0, leapHeadPitch = 0;
        if (air) {
            double c = leapCrouch, f = leapFly, l = leapLand;
            if (leapT < c) {
                double cu = KinematicRig.clamp(leapT / c, 0, 1);
                leapPitch = -Math.toRadians(7) * Math.sin(Math.PI * cu);
                leapHeadPitch = 0.25 * Math.sin(Math.PI * cu);
            } else if (leapT < c + f) {
                double u = KinematicRig.clamp((leapT - c) / f, 0, 1);
                leapPitch = Math.toRadians(u < 0.5 ? 16 : 13) * Math.sin(2.0 * Math.PI * u);
                leapHeadPitch =
                        u < 0.45
                                ? -0.20 * Math.sin(Math.PI * u / 0.45)
                                : 0.24 * Math.sin(Math.PI * (u - 0.45) / 0.55);
            } else {
                double lu = KinematicRig.clamp((leapT - c - f) / l, 0, 1);
                leapPitch = -Math.toRadians(6) * Math.sin(Math.PI * lu);
                leapHeadPitch = 0.20 * Math.sin(Math.PI * lu);
            }
        }
        boolean isMole = shape.kind == TitanSpecies.SANDMOLE,
                isSpiny =
                        shape.kind == TitanSpecies.HEDGEHOG || shape.kind == TitanSpecies.PORCUPINE,
                isSloth = shape.kind == TitanSpecies.SLOTH;
        double hipH = isSpiny ? hip * 0.90 : hip;
        double scurryDrive =
                (isMole || isSpiny) && !asleep() && !dying && !air
                        ? KinematicRig.clamp(Math.abs(v) / (2.5 * q), 0, 1.3)
                        : 0;
        double slothCrawl =
                isSloth && !asleep() && !dying && !air
                        ? KinematicRig.clamp(Math.abs(v) / (2.0 * q), 0, 1.0)
                        : 0;
        double waddleRoll =
                isSpiny
                        ? Math.sin(time * 6.2 / q) * Math.toRadians(7.0) * scurryDrive
                        : isMole
                                ? Math.sin(time * 5.0 / q) * Math.toRadians(4.5) * scurryDrive
                                : isSloth
                                        ? Math.sin(time * 1.1 / q)
                                                * Math.toRadians(7.5)
                                                * slothCrawl
                                        : 0;
        double molePitch = isMole ? -Math.toRadians(2.5) * (1 - sunk) : 0;
        pitch.to(
                (air ? leapPitch : up * (isSloth ? 0.42 : 0.85) + 0.3 * sway * k[1] + molePitch)
                        * (1 - sunk),
                (air ? 6 : 3) / q,
                dt);
        roll.to(
                (air ? 0 : side * 0.7 + sway * k[0] + waddleRoll + (lame ? 0 : k[2])) * (1 - sunk),
                3 / q,
                dt);
        boolean freeFall = phys.falling() || phys.tipping;
        if (air || freeFall) stand.set(pos.y);
        else {
            stand.to(Math.max(floor + hipH, phys.bellyFloorY), 1.8 / q, dt);
            pos.y = stand.x;
        }
        double breath = Math.sin(time * 0.9 / q) * (0.08 + 0.12 * stir) * s;
        double ap = a == null ? 0 : a.pitch,
                ay = a == null ? 0 : a.yaw,
                ar = a == null ? 0 : a.roll;
        root.rot
                .rotationY(heading + learn.yaw + reflex.yaw + ay)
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
        boolean centerSpin = a != null && (a.is("spiny_roll") || a.is("burrow_ambush"));
        if (centerSpin) {
            root.rot.rotateX(-ap);
        } else if (ap > 1e-4) {
            Vector3d hp = new Vector3d(0, rest[2].y + hip * 0.9, rest[2].z),
                    hw = root.rot.transform(new Vector3d(hp)).add(root.pos);
            root.rot.rotateX(-ap);
            root.pos.set(hw).sub(root.rot.transform(new Vector3d(hp)));
        } else if (ap < -1e-4) {
            Vector3d fp = new Vector3d(0, rest[0].y + hip * 0.9, rest[0].z),
                    fw = root.rot.transform(new Vector3d(fp)).add(root.pos);
            root.rot.rotateX(-ap);
            root.pos.set(fw).sub(root.rot.transform(new Vector3d(fp)));
        }
        double lift = a == null ? 0 : a.front,
                paw = a == null ? 0 : a.paw,
                across = a == null ? 0 : a.across;
        int pawLeg = a == null ? 0 : a.side > 0 ? 0 : 1;
        boolean tuckAll =
                a != null
                        && ((a.is("spiny_roll") && a.t >= 0.35 && a.t <= 2.65)
                                || (a.is("burrow_ambush") && a.t >= 0.45 && a.t <= 2.15));
        boolean runs = !air && lain < 0.01 && Math.abs(v) > 1.8 * n("walk", 4.5) * q && legs() == 4;
        double gw = gallop;
        gallop = KinematicRig.clamp(gallop + (runs ? dt / (0.3 * q) : -dt / (0.35 * q)), 0, 1);
        if (gallop > 0) gaitPhase += Math.abs(v) * dt / (n("stride", 26) * s);
        if (gw > 0 && gallop == 0) {
            for (Limb l : leg) if (l.alive()) l.capture();
            gait.reset();
        }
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
            boolean front = i < 2;
            double ls = i % 2 == 0 ? 1 : -1;
            if (air && !b.swinging) {
                if (!lifted[i]) {
                    lifted[i] = true;
                    keep[i].set(b.at);
                    leapFoot[i].set(landing(i));
                }
                Vector3d liveLand = landing(i);
                liveLand.y = Math.min(liveLand.y, leapTo.y - hip + 2.5 * s);
                leapFoot[i].lerp(liveLand, 1 - Math.exp(-12.0 * dt));
                double c = leapCrouch, f = leapFly;
                double stag = (i % 2 == 0 ? 0.0 : 0.045);
                double sideX = ls * 0.14 * b.len;
                double uLeg = KinematicRig.clamp((leapT - c) / f - stag, 0, 1);
                if (leapT < c * 0.85) {
                    b.at.set(keep[i]);
                } else if (leapT < c + f) {
                    double airBlend =
                            KinematicRig.ease(
                                    KinematicRig.clamp(
                                            Math.min(
                                                    (leapT - c * 0.85) / (0.22 * q),
                                                    (c + f - leapT) / (0.22 * q)),
                                            0,
                                            1));
                    double ly, lz;
                    if (front) {
                        if (uLeg < 0.40) {
                            double k2 = KinematicRig.ease(uLeg / 0.40);
                            ly = KinematicRig.lerp(-0.72, -0.40, k2);
                            lz = KinematicRig.lerp(0.10, 0.36, k2);
                        } else {
                            double k2 = KinematicRig.ease((uLeg - 0.40) / 0.60);
                            ly = KinematicRig.lerp(-0.40, -0.82, k2);
                            lz = KinematicRig.lerp(0.36, 0.54, k2);
                        }
                    } else {
                        if (uLeg < 0.28) {
                            double k2 = KinematicRig.ease(uLeg / 0.28);
                            ly = KinematicRig.lerp(-0.78, -0.74, k2);
                            lz = KinematicRig.lerp(-0.15, -0.64, k2);
                        } else if (uLeg < 0.72) {
                            double k2 = KinematicRig.ease((uLeg - 0.28) / 0.44);
                            ly = KinematicRig.lerp(-0.74, -0.46, k2);
                            lz = KinematicRig.lerp(-0.64, -0.10, k2);
                        } else {
                            double k2 = KinematicRig.ease((uLeg - 0.72) / 0.28);
                            ly = KinematicRig.lerp(-0.46, -0.84, k2);
                            lz = KinematicRig.lerp(-0.10, -0.24, k2);
                        }
                    }
                    Vector3d airPos =
                            root.rot.transform(new Vector3d(sideX, ly * b.len, lz * b.len)).add(hw);
                    Vector3d base = leapT < c + 0.5 * f ? keep[i] : leapFoot[i];
                    b.at.set(base).lerp(airPos, airBlend);
                } else {
                    b.at.lerp(leapFoot[i], 1 - Math.exp(-16.0 * dt));
                }
            } else {
                double raise = tuckAll ? 1.0 : front ? Math.max(lift, i == pawLeg ? paw : 0) : 0;
                if ((raise > 0.01 || (lifted[i] && rising[i] > 0.01)) && !b.swinging) {
                    if (!lifted[i]) {
                        lifted[i] = true;
                        keep[i].set(b.at);
                        rising[i] = 0;
                    }
                    double rate = raise > rising[i] ? dt / (0.4 * q) : dt / (0.28 * q);
                    rising[i] =
                            raise > rising[i]
                                    ? Math.min(raise, rising[i] + rate)
                                    : Math.max(raise, rising[i] - rate);
                    if (rising[i] > 0.35) {
                        Vector3d home = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                        home.y = top(home.x, home.z);
                        keep[i].lerp(home, 1 - Math.exp(-8.0 * dt));
                    }
                    double sw = front && i == pawLeg ? paw : 0,
                            out = front ? lift * (a == null ? 0 : a.reachOut) : 0;
                    Vector3d tuck =
                            root.rot
                                    .transform(
                                            new Vector3d(
                                                    ls * b.len * (0.2 - 0.5 * sw * across),
                                                    -0.55 * b.len
                                                            + sw * 0.25 * b.len
                                                            + out * 0.2 * b.len,
                                                    (front ? 0.45 + 0.35 * sw + 0.2 * out : -0.4)
                                                            * b.len))
                                    .add(hw);
                    b.at.set(keep[i]).lerp(tuck, KinematicRig.ease(rising[i]));
                } else if (lifted[i]) {
                    lifted[i] = false;
                    rising[i] = 0;
                    Vector3d h = new Vector3d(b.at);
                    h.y = top(h.x, h.z);
                    b.at.set(h);
                    onFootLanded.accept(b, 1.0);
                }
            }
            if (lain > 0.001 && !lifted[i]) {
                if (!held[i]) {
                    held[i] = true;
                    b.solve(root.rot, 0, dt);
                    heldU[i].set(b.upper.local);
                    heldL[i].set(b.lower.local);
                }
                b.upper.local.set(heldU[i]).slerp(inU[i], lain);
                b.upper.follow();
                b.lower.local.set(heldL[i]).slerp(inL[i], lain);
                b.lower.follow();
                continue;
            }
            held[i] = false;
            if (gallop > 0 && !lifted[i] && !b.swinging) {
                double ph = 2 * Math.PI * (gaitPhase + (i < 2 ? 0 : 0.5) + (i % 2 == 0 ? 0 : 0.08)),
                        gWeight = KinematicRig.ease(gallop);
                Vector3d f = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                double amp = runs ? 1 : gallop * gallop,
                        reach = 0.42 * b.len * amp,
                        gLift = Math.max(0, Math.cos(ph)) * 0.35 * b.len * amp;
                f.add(
                        Math.sin(heading) * reach * Math.sin(ph),
                        0,
                        Math.cos(heading) * reach * Math.sin(ph));
                f.y = top(f.x, f.z) + gLift;
                if (f.distance(hw) > 0.98 * b.len) f.sub(hw).normalize(0.98 * b.len).add(hw);
                b.at.lerp(f, gWeight);
            }
            if (!lifted[i] && !b.swinging && !air) {
                double liveG = top(b.at.x, b.at.z);
                if (!Double.isNaN(liveG) && liveG < b.at.y - 0.04 && b.at.y - liveG <= 3.5 * s) {
                    b.at.y = KinematicRig.lerp(b.at.y, liveG, 1 - Math.exp(-18 * dt));
                }
            }
            double ox = b.at.x, oy = b.at.y, oz = b.at.z;
            if (!lifted[i] || air) {
                double maxFootY = hw.y - (air ? 0.34 : 0.45) * b.len;
                if (b.at.y > maxFootY) b.at.y = maxFootY;
            }
            double dist = b.at.distance(hw);
            double maxReach = (b.swinging || air ? 0.96 : 0.995) * b.len;
            if (dist > maxReach) b.at.sub(hw).normalize(maxReach).add(hw);
            b.solve(root.rot, 0, dt);
            b.at.set(ox, oy, oz);
        }
        if (time > nextLook) {
            nextLook = time + (2.5 + 4 * rng.nextDouble()) * q;
            lookYaw = (rng.nextDouble() - 0.5) * 0.8;
            lookPitch = (rng.nextDouble() - 0.3) * 0.3;
        }
        double wy = lookYaw,
                wp = lookPitch > 1 && (Math.abs(v) > 0.2 || a != null || lying()) ? 0.1 : lookPitch;
        if (hasLook) {
            Vector3d o = frame(look);
            wy = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.8, 0.8);
            wp =
                    KinematicRig.clamp(
                            -Math.atan2(o.y - 8 * s, Math.max(6 * s, Math.hypot(o.x, o.z))),
                            -0.4,
                            0.55);
        }
        if (a != null) {
            wy = KinematicRig.lerp(wy, a.headYaw, a.weight);
            wp = KinematicRig.lerp(wp, a.headPitch, a.weight);
        }
        if (air) {
            wy = 0;
            wp = leapHeadPitch;
        }
        headYaw.to(wy + reflex.headYaw, (a != null && a.whips() ? 7 : air ? 6 : 2.8) / q, dt);
        headPitch.to(wp + reflex.headPitch, (a != null && a.whips() ? 7 : air ? 6 : 2.8) / q, dt);
        double np = headPitch.x > 0 ? 0.85 * headPitch.x : 0.3 * headPitch.x,
                hp = headPitch.x > 0 ? 0.35 * headPitch.x : 0.7 * headPitch.x;
        double slothHeadRoll =
                isSloth && !asleep() && !dying && a == null
                        ? Math.sin(time * 0.75 / q) * Math.toRadians(10.0)
                        : 0;
        if (neck.alive()) {
            neck.local
                    .rotationYXZ(0.45 * headYaw.x, np, 0)
                    .slerp(IDENT, Math.min(sunk, 1 - fold))
                    .slerp(inNeck, fold);
            neck.follow();
        }
        if (head.alive()) {
            head.local
                    .rotationYXZ(0.45 * headYaw.x, hp, (a == null ? slothHeadRoll : a.headRoll))
                    .slerp(inHead, sunk);
            head.follow();
        }
        if (jaw != null && jaw.alive()) {
            jawOpen += ((a == null ? 0 : a.jaw) - jawOpen) * (1 - Math.exp(-12 * dt / q));
            jaw.local.identity().rotateX(Math.toRadians(n("jawOpens", 32)) * jawOpen);
            jaw.follow();
        }
    }
}
