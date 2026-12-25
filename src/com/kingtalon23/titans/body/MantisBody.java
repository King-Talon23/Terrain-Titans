package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.MantisLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MantisStrike;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.MantisShape;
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

public final class MantisBody extends TitanBody {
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
        try (InputStream in = MantisBody.class.getResourceAsStream("/titans/moves/mantis.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("gait");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_")) N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/mantis.json: no numbers for its walk (" + e + "); using built-in ones");
        }
    }

    static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    static String as(String move) {
        return move;
    }

    private static Quaterniond folded(int d, boolean upper) {
        return new Quaterniond()
                .rotateZ(
                        Math.toRadians(
                                d * (upper ? n("sleepLegUpper", -30) : n("sleepLegLower", 100))));
    }

    public static String part(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    final QuadrupedShape g;
    public final MantisShape bs;
    final double s, q, hip, low;
    private final Limb[] leg = new Limb[4];
    private final Vector3d[] rest = new Vector3d[4];
    private final Quaterniond[] inU = new Quaterniond[4], inL = new Quaterniond[4];
    private final Quaterniond
            inHead = new Quaterniond().rotateX(Math.toRadians(n("sleepHead", 65))),
            inNeck = new Quaterniond().rotateX(Math.toRadians(n("sleepNeck", -8)));
    private final Bone hornL, hornR;
    private final List<Vector3d> tipsL = new ArrayList<>(), tipsR = new ArrayList<>();
    private final TortoiseGait gait;
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs;
    private final Random rng;
    private final Vector3d muzzle, frontL, frontR, midL, midR;
    private final List<Vector3d> eyes = new ArrayList<>();
    @Nullable MantisStrike act;
    private final Bone[] armU = new Bone[2],
            armM = new Bone[2],
            armL = new Bone[2],
            wing = new Bone[2];
    private final Vector3d[][] blade = new Vector3d[2][];
    private final Vector3d[] femTip = new Vector3d[2];
    private final Quaterniond[][] raiseP = new Quaterniond[2][],
            cockP = new Quaterniond[2][],
            strikeP = new Quaterniond[2][],
            reachP = new Quaterniond[2][],
            holdP = new Quaterniond[2][],
            sleepP = new Quaterniond[2][];
    private final Quaterniond[] tibOpen = new Quaterniond[2], wingUp = new Quaterniond[2];
    private double warnT = -1, warnShow;
    private double leapYaw, leapTurn;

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

    public double leapT = -1;
    private double leapCrouch, leapFly, leapLand, leapHigh, leapCooldown;
    private final Vector3d leapV = new Vector3d();
    private final Vector3d leapFrom = new Vector3d(), leapTo = new Vector3d();
    private boolean leapLanded;
    int leaps;
    private final Bone neck, jaw;
    private double gallop, gaitPhase, jawOpen;
    private static final Quaterniond IDENT = new Quaterniond();
    private static final double SPLIT = 0.6;

    public MantisBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (QuadrupedShape) shape;
        bs = (MantisShape) shape;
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
            inU[i] = folded(d, true);
            inL[i] = folded(d, false);
            heldU[i] = new Quaterniond();
            heldL[i] = new Quaterniond();
            members.add(
                    new Member(
                            (d > 0 ? "left " : "right ") + (i < 2 ? "fore" : "hind") + " leg",
                            new Bone[] {leg[i].upper, leg[i].lower},
                            leg[i],
                            d,
                            true,
                            false));
        }
        hip = h;
        low = bs.sleepDrop();
        limbs = List.of(leg);
        neck = bone.apply("neck");
        jaw = null;
        members.add(new Member("neck", new Bone[] {neck}, null, 0, false, true));
        for (int i = 0; i < 2; i++) {
            int d = i == 0 ? 1 : -1;
            String sd = d > 0 ? "l" : "r";
            armU[i] = bone.apply("arm_" + sd + "_upper");
            armM[i] = bone.apply("arm_" + sd + "_mid");
            armL[i] = bone.apply("arm_" + sd + "_lower");
            wing[i] = bone.apply("wing_" + sd);
            members.add(
                    new Member(
                            (d > 0 ? "left" : "right") + " scythe",
                            new Bone[] {armU[i], armM[i], armL[i]},
                            null,
                            d,
                            false,
                            true));
            TitanShape.V lj = null, mj = null;
            for (TitanShape.Part p : sh.parts) {
                if (p.name.equals("arm_" + sd + "_lower")) lj = sh.joint(p);
                if (p.name.equals("arm_" + sd + "_mid")) mj = sh.joint(p);
            }
            TitanShape.V[] sc = bs.scythe(d);
            blade[i] = new Vector3d[] {rel(sc[0], lj), rel(sc[1], lj), rel(sc[2], lj)};
            femTip[i] = rel(sc[4], mj);
            TitanShape.V cox = bs.cox, fem = bs.fem, tib = bs.tib;
            raiseP[i] =
                    new Quaterniond[] {
                        to(cox, dir("raise", d, 0.62, 0.72, 0.3), d),
                        to(fem, cox, d),
                        open(tib, fem, d, n("raiseOpen", 0.55))
                    };
            cockP[i] =
                    new Quaterniond[] {
                        to(cox, dir("cock", d, 0.35, 0.9, -0.25), d),
                        to(fem, cox, d),
                        open(tib, fem, d, n("cockOpen", 0.9))
                    };
            strikeP[i] =
                    new Quaterniond[] {
                        to(cox, dir("strike", d, 0.16, -0.32, 1), d),
                        to(fem, cox, d),
                        open(tib, fem, d, n("strikeOpen", 0.8))
                    };
            reachP[i] =
                    new Quaterniond[] {
                        to(cox, dir("reach", d, 0.14, 0.05, 1), d),
                        to(fem, cox, d),
                        open(tib, fem, d, n("reachOpen", 0.95))
                    };
            holdP[i] =
                    new Quaterniond[] {
                        to(cox, dir("hold", d, 0.2, 0.55, 0.8), d),
                        new Quaterniond(),
                        new Quaterniond()
                    };
            sleepP[i] =
                    new Quaterniond[] {
                        to(cox, dir("sleep", d, 0.5, 1, -0.1), d),
                        to(fem, cox, d),
                        new Quaterniond().rotateX(Math.toRadians(n("sleepTibia", 8)))
                    };
            tibOpen[i] = to(tib, fem, d);
            wingUp[i] =
                    new Quaterniond()
                            .rotationTo(new Vector3d(0, 0, -1), dir("wings", d, 0.7, 0.75, -0.35));
        }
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
        learn = new CombatLearning(this, seed);
    }

    private static Vector3d rel(TitanShape.V p, TitanShape.V o) {
        return new Vector3d(p.x() - o.x(), p.y() - o.y(), p.z() - o.z());
    }

    private static Vector3d dir(String name, int d, double x, double y, double z) {
        return new Vector3d(d * n(name + "X", x), n(name + "Y", y), n(name + "Z", z)).normalize();
    }

    private static Quaterniond to(TitanShape.V a, Vector3d b, int d) {
        return new Quaterniond().rotationTo(new Vector3d(d * a.x(), a.y(), a.z()).normalize(), b);
    }

    private static Quaterniond to(TitanShape.V a, TitanShape.V b, int d) {
        return to(a, new Vector3d(d * b.x(), b.y(), b.z()).normalize(), d);
    }

    private static Quaterniond open(TitanShape.V tib, TitanShape.V fem, int d, double o) {
        return new Quaterniond().slerp(to(tib, fem, d), o);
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
        return root.rot.transform(new Vector3d(0, 0, -22 * s)).add(root.pos);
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
                                                ? "hopping"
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
            return new Fall(
                    false,
                    false,
                    lost.what().endsWith("scythe")
                            ? "loses a scythe; the wood falls"
                            : "shakes its head; the bark falls as wood");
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
        return new MantisLife(mind, this, around, seed);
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

    boolean hasHead() {
        return head.alive() && neck.alive();
    }

    public boolean horns() {
        return arm(1) || arm(-1);
    }

    public boolean arm(int side) {
        int i = side > 0 ? 0 : 1;
        return armU[i].alive() && armM[i].alive() && armL[i].alive();
    }

    boolean paw(int side) {
        return arm(side);
    }

    public Vector3d pawAt(int side) {
        return onArm(side, 2);
    }

    public Vector3d onArm(int side, int which) {
        int i = side > 0 ? 0 : 1;
        return armL[i].rot.transform(new Vector3d(blade[i][which])).add(armL[i].pos);
    }

    public Vector3d knee(int side) {
        int i = side > 0 ? 0 : 1;
        return armM[i].rot.transform(new Vector3d(femTip[i])).add(armM[i].pos);
    }

    public Vector3d forePaws() {
        if (arm(1) && arm(-1)) return pawAt(1).add(pawAt(-1)).mul(0.5);
        return arm(1) ? pawAt(1) : arm(-1) ? pawAt(-1) : muzzle();
    }

    public Vector3d caught() {
        if (arm(1) && arm(-1)) return onArm(1, 1).add(onArm(-1, 1)).mul(0.5);
        return arm(1) ? onArm(1, 1) : arm(-1) ? onArm(-1, 1) : muzzle();
    }

    Vector3d chest() {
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

    private Vector3d onHead(Vector3d o) {
        return head.rot.transform(new Vector3d(o)).add(head.pos);
    }

    public Vector3d muzzle() {
        return onHead(muzzle);
    }

    Quaterniond headRot() {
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
        return o.z > -48 * s && o.z < 9 * s && Math.abs(o.x) < 13 * s && o.y > 1.5 * s;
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

    public double top(double x, double z) {
        double h = find(x, z, pos.y - hip, 40 * s + 10);
        return Double.isNaN(h) ? pos.y - hip : h;
    }

    private double deepTop(double x, double z, double near) {
        return find(x, z, near, 40 * s + 10);
    }

    double find(double x, double z, double near, double far) {
        double win = climbs() + 4, h = world.top(x, z, near);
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
                    ? "lies down and sinks into the thorns"
                    : "asleep, dead wood among the ghostwood";
        if (slept > 0) return "heaves itself up out of the ground";
        if (lame) return "lies on its chest";
        if (leapT >= 0) return "hops";
        if (act != null) return act.move.name;
        if (warnT >= 0) return "rears up, its scythes wide";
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
        if (act == null && !asleep() && !lame && !dying) warnT = 0;
        land.sound("SFX_Scarak_Fighter_Alerted", muzzle());
        land.sound("SFX_Wood_Hit", pos);
    }

    @Override
    public String cues() {
        return "sleep, wake, look, scythe, grab, hop, threat";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                return asleep()
                        ? "is asleep already"
                        : beds() ? "lies down and sinks into the thorns" : "cannot lie down now";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "wakes; it heaves itself up out of the ground, its head comes up last";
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
            case "scythe" -> horns() ? null : "its scythes are gone";
            case "grab" -> arm(1) && arm(-1) ? null : "it cannot catch anybody with one scythe";
            case "hop" -> legs() < 4 ? "it cannot hop on three legs" : null;
            case "threat" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        warnT = -1;
        return act = new MantisStrike(this, m, at);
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
        if (as(m.name).equals("threat")) return true;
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
            case "scythe" -> d < 34 ? 1.4 : 0.4;
            case "grab" -> d < 30 ? 1.1 : 0.3;
            case "hop" -> d < 18 ? 1.3 : 0.3;
            case "threat" -> 0.4;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return 10;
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
        double face = Math.atan2(dx, dz);
        return springs(
                at,
                there,
                dy,
                face,
                n("leapClear", 5) * s,
                String.format(
                        "leaps %.0f blocks %s %.0f", d, dy >= 0 ? "up" : "down", Math.abs(dy)));
    }

    @Nullable
    public String hopTo(int side, double far, Vector3d them) {
        if (!started || asleep() || lame || dying || leapT >= 0) return "busy";
        if (legs() < 4) return "it has not four legs";
        String why = "no ground either side";
        for (int k = 0; k < 2; k++, side = -side) {
            Vector3d at = new Vector3d(leftOf()).mul(side * far).add(pos.x, 0, pos.z);
            double here = pos.y - hip, there = find(at.x, at.z, here, 50 * s);
            if (Double.isNaN(there)) continue;
            double dy = there - here;
            if (dy > n("leapUp", 22) * s || dy < -n("leapDown", 40) * s) {
                why = "the ground there is too far up or down";
                continue;
            }
            if (!open(at.x, at.z)) {
                why = "somebody lives there";
                continue;
            }
            double face =
                    Math.hypot(them.x - at.x, them.z - at.z) > 4 * s
                            ? Math.atan2(them.x - at.x, them.z - at.z)
                            : heading;
            return springs(
                    at,
                    there,
                    dy,
                    face,
                    n("hopClear", 6) * s,
                    String.format("hops %.0f blocks to its %s", far, side > 0 ? "left" : "right"));
        }
        return why;
    }

    private String springs(
            Vector3d at, double there, double dy, double face, double clear, String says) {
        leapFrom.set(pos);
        leapTo.set(at.x, there + hip, at.z);
        leapYaw = face;
        leapTurn = KinematicRig.wrap(face - heading);
        leapCrouch = n("leapCrouch", 0.7) * q;
        double up = Math.max(0, dy) + clear;
        leapHigh = up;
        leapFly =
                KinematicRig.clamp(
                                Math.sqrt(2 * up / 9.0) + Math.sqrt(2 * (up - dy) / 9.0), 0.9, 3.2)
                        * Math.max(1, q * 0.85);
        leapLand = leapCrouch;
        leapV.set(Math.sin(yaw()), 0, Math.cos(yaw())).mul(Math.max(0, v));
        for (Limb l : leg) if (l.alive() && l.swinging) l.capture();
        leapT = 0;
        leapLanded = false;
        v = 0;
        turn = 0;
        moving = false;
        land.sound("SFX_Skeleton_Elite_Leap", pos);
        log.accept(says);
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
        double u = KinematicRig.clamp((leapT - c) / f, 0, 1),
                e = KinematicRig.ease(u),
                arc = Math.sin(Math.PI * u);
        double dip =
                crouch
                        * (KinematicRig.bump(leapT / (2 * c))
                                + KinematicRig.bump((leapT - c - f + l) / (2 * l)));
        if (!leapLanded && leapT >= c + f) {
            leapLanded = true;
            lands();
        }
        double ey =
                leapTo.y >= leapFrom.y
                        ? KinematicRig.ease(KinematicRig.clamp(u / 0.6, 0, 1))
                        : KinematicRig.ease(KinematicRig.clamp((u - 0.5) / 0.5, 0, 1));
        double tc = Math.min(leapT, c), carry = tc - tc * tc / (2 * c);
        double fx = leapFrom.x + leapV.x * carry, fz = leapFrom.z + leapV.z * carry;
        pos.set(
                KinematicRig.lerp(fx, leapTo.x, e),
                KinematicRig.lerp(leapFrom.y, leapTo.y, ey) + leapHigh * arc * arc - dip,
                KinematicRig.lerp(fz, leapTo.z, e));
        heading = KinematicRig.wrap(leapYaw - leapTurn * (1 - e));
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
        double yaw = leapYaw;
        Vector3d p = new Vector3d(rest[i]).rotateY(yaw).add(leapTo.x, 0, leapTo.z);
        p.y = top(p.x, p.z);
        return p;
    }

    private void lands() {
        Vector3d f = new Vector3d(pos.x, leapTo.y - hip, pos.z);
        land.effect("step", f, 0.8 * q);
        land.dust("step", f, 1.2 * q);
        land.sound("SFX_Golem_Earth_Stomp_Impact", f);
        heading = leapYaw;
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
        warnT = -1;
        log.accept("lies down and sinks into the thorns, its scythes up as two dead trunks");
        land.sound("SFX_Golem_Earth_Laydown", pos);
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
                        + "; it heaves itself up out of the ground, its head comes up last");
        eyesLit(true);
        land.effect("heave", new Vector3d(pos.x, groundY(), pos.z), 1.2 * q);
        land.sound("SFX_Golem_Earth_Wake", pos);
        land.sound("SFX_Wood_Break", muzzle());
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
        log.accept("goes down on its belly and dies, its scythes folding");
        land.sound("SFX_Scarak_Fighter_Death", muzzle());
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
        if (warnT >= 0
                && ((warnT += dt) > n("warnFor", 3.2) * q
                        || act != null
                        || asleep()
                        || lame
                        || dying)) warnT = -1;
        leapCooldown -= dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (legs() < 3 && !lame) {
            lame = true;
            leapT = -1;
            if (act != null) act.abort();
            log.accept("goes down on its belly");
            onFell.run();
        }
        if (leapT >= 0) flies(dt);
        else {
            if (asleep()) sleeps(dt);
            else travels(dt);
            if (phys.airborne || phys.tipping || phys.stunned()) v *= Math.exp(-10 * dt);
            if (!asleep() && !dying && recoilTimer > 0) {
                double rf = recoilDtFactor(dt);
                if (recoilTimer > 0.05 && v > 0) v = 0;
                else v *= rf;
            }
            double dx = Math.sin(heading) * v * dt, dz = Math.cos(heading) * v * dt;
            if (!phys.airborne && rock != null) {
                GroundPhysics.WallResult mv =
                        GroundPhysics.resolveHorizontal(
                                pos,
                                dx,
                                dz,
                                heading,
                                4.5 * s,
                                6.5 * s,
                                GroundPhysics.wallBase(world, pos, hip, floor),
                                2.5 * s,
                                10.0 * s,
                                heavyCrusher(),
                                rock,
                                clear);
                dx = mv.dx();
                dz = mv.dz();
                if (mv.blocked()) v *= 0.35;
            }
            pos.x += dx;
            pos.z += dz;
            heading = KinematicRig.wrap(heading + turn * dt);
            if (!asleep() && !dying) drainKnockback(dt, pos);
            floor = KinematicRig.lerp(floor, ground(), 1 - Math.exp(-6 * dt));
            boolean can = !lame && !asleep() && !dying && !phys.airborne;
            double step = stepSeconds(), most = Math.toRadians(n("turn", 9)) / q;
            boolean holds = act != null && act.holdsFeet();
            if (gallop == 0)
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
                        hip,
                        n("lifts", 2.6),
                        this::deepTop,
                        clear,
                        floor,
                        onFootLanded);
            else for (Limb l : leg) if (l.alive() && l.swinging) l.advance(dt);
        }
        sounds(dt);
        poses(dt);
    }

    private double stepSeconds() {
        double base = n("step", 0.9) * cadenceScale() * (legs() < 4 ? 1.25 : 1),
                walk = n("walk", 4.5) * speedScale();
        return base * KinematicRig.clamp(Math.sqrt(walk / Math.max(walk, Math.abs(v))), 0.45, 1);
    }

    private final GroundPhysics.State phys = new GroundPhysics.State(4);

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
        f.y = 0;
        heading = f.lengthSquared() < 1e-6 ? 0 : Math.atan2(f.x, f.z);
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
            land.sound("SFX_Scarak_Fighter_Alerted", muzzle());
        }
    }

    private void sounds(double dt) {
        if (dying || asleep() || (bleat -= dt) > 0) return;
        bleat = (9 + 8 * rng.nextDouble()) * q;
        if (Math.abs(v) > 0.5 * n("walk", 4.5) * q) land.sound("SFX_Spider_Run", pos);
    }

    private void solveClamped(Limb b, double dt) {
        if (b.loose) {
            b.solve(root.rot, 0, dt);
            return;
        }
        Vector3d hipPos =
                b.upper.parent.rot.transform(new Vector3d(b.upper.offset)).add(b.upper.parent.pos);
        double maxY = hipPos.y - 0.22 * b.len, maxR = 0.96 * b.len;
        if (b.swinging) {
            double ox = b.goal.x, oy = b.goal.y, oz = b.goal.z;
            if (b.goal.y > maxY) b.goal.y = maxY;
            Vector3d d = new Vector3d(b.goal).sub(hipPos);
            if (d.lengthSquared() > maxR * maxR) b.goal.set(d.normalize(maxR).add(hipPos));
            b.solve(root.rot, 0, dt);
            b.goal.set(ox, oy, oz);
        } else {
            double ox = b.at.x, oy = b.at.y, oz = b.at.z;
            if (b.at.y > maxY) b.at.y = maxY;
            Vector3d d = new Vector3d(b.at).sub(hipPos);
            if (d.lengthSquared() > maxR * maxR) b.at.set(d.normalize(maxR).add(hipPos));
            b.solve(root.rot, 0, dt);
            b.at.set(ox, oy, oz);
        }
    }

    private void poses(double dt) {
        MantisStrike a = act;
        double wf = n("warnFor", 3.2) * q,
                wantShow =
                        warnT < 0
                                ? 0
                                : KinematicRig.ease(
                                        Math.min(warnT / (0.6 * q), (wf - warnT) / (0.8 * q)));
        warnShow += (wantShow - warnShow) * (1 - Math.exp(-10 / q * dt));
        double show = warnShow;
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
        double leapPitch = 0;
        if (air) {
            double c = leapCrouch, f = leapFly, u = (leapT - c) / f;
            leapPitch =
                    leapT < c
                            ? -Math.toRadians(4) * KinematicRig.ease(leapT / c)
                            : leapT < c + f
                                    ? Math.toRadians(14)
                                            * Math.sin(Math.PI * KinematicRig.clamp(u, 0, 1) - 0.0)
                                            * (u < 0.5 ? 1 : -0.8)
                                    : 0;
        }
        pitch.to(
                (air ? leapPitch : up * 0.85 + 0.3 * sway * k[1]) * (1 - sunk),
                (air ? 6 : 3) / q,
                dt);
        roll.to((air ? 0 : side * 0.7 + sway * k[0] + (lame ? 0 : k[2])) * (1 - sunk), 3 / q, dt);
        if (air) {
            stand.set(pos.y);
            phys.airborne = false;
            phys.tipping = false;
            phys.vy = 0;
        } else {
            double targetFloor = floor;
            if (!asleep() && !dying && !lame) {
                boolean wasAir = phys.airborne;
                double drop =
                        phys.step(
                                dt,
                                s,
                                pos,
                                heading,
                                hip,
                                hip * 0.72,
                                4.5 * s,
                                6.5 * s,
                                leg,
                                3,
                                1.8 * s,
                                this::deepTop,
                                rock);
                if (drop > 4.0) {
                    onFell.run();
                    onGroundImpact.accept(drop, new Vector3d(pos.x, pos.y - hip * 0.72, pos.z));
                }
                if (phys.airborne || phys.tipping) {
                    targetFloor = pos.y - hip;
                    stand.set(pos.y);
                    if (phys.airborne) {
                        for (Limb l : leg)
                            if (l.alive()) {
                                l.swinging = false;
                                l.contact = false;
                                l.loose = true;
                            }
                    }
                } else if (wasAir) {
                    floor = pos.y - hip * 0.72;
                    targetFloor = floor;
                    stand.set(pos.y);
                    gait.reset();
                    for (Limb l : leg)
                        if (l.alive()) {
                            l.capture();
                            l.loose = true;
                        }
                } else if (phys.bellyFloorY > -1e8) {
                    targetFloor = Math.max(targetFloor, phys.bellyFloorY - hip);
                }
            }
            stand.to(targetFloor + hip, 1.8 / q, dt);
        }
        if (!air) pos.y = stand.x;
        double breath = Math.sin(time * 0.9 / q) * (0.08 + 0.12 * stir) * s;
        double ap = (a == null ? 0 : a.pitch) + show * Math.toRadians(n("threatPitch", 7)),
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
                        pos.y
                                - low * sunk
                                + breath
                                + learn.up
                                + reflex.up
                                + (a == null ? 0 : a.up)
                                + show * n("threatUp", 2) * s,
                        pos.z)
                .add(new Vector3d(lf).mul(learn.side + (a == null ? 0 : a.aside)))
                .add(new Vector3d(ah).mul(a == null ? 0 : a.ahead));
        if (ap > 1e-4) {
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
        double lift = 0, paw = 0, across = 0;
        int pawLeg = 0;

        boolean runs = !air && lain < 0.01 && Math.abs(v) > 1.8 * n("walk", 4.5) * q && legs() == 4;
        double gw = gallop;
        gallop = KinematicRig.clamp(gallop + (runs ? dt / (0.3 * q) : -dt / (0.35 * q)), 0, 1);
        if (gallop > 0) gaitPhase += Math.abs(v) * dt / (n("stride", 26) * s);
        if (gw > 0 && gallop == 0) {
            for (Limb l : leg) if (l.alive()) l.capture();
            gait.reset();
        }
        double ft =
                air
                        ? KinematicRig.clamp(
                                Math.min(
                                        (leapT - leapCrouch * 0.7) / (0.5 * q),
                                        (leapCrouch + leapFly - leapT) / (0.6 * q)),
                                0,
                                1)
                        : 0;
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
            double raise =
                    air ? KinematicRig.ease(ft) : i < 2 ? Math.max(lift, i == pawLeg ? paw : 0) : 0;
            if (air && !lifted[i]) {
                lifted[i] = true;
                keep[i].set(b.at);
            }
            if ((raise > 0.01 || air && lifted[i]) && !b.swinging) {
                if (!lifted[i]) {
                    lifted[i] = true;
                    keep[i].set(b.at);
                    rising[i] = 0;
                }
                rising[i] = Math.min(raise, rising[i] + dt / (0.4 * q));
                Vector3d hw = root.rot.transform(new Vector3d(b.upper.offset)).add(root.pos);
                boolean front = i < 2;
                double sw = 0, out = 0;
                double ls = i % 2 == 0 ? 1 : -1;
                Vector3d tuck =
                        root.rot
                                .transform(
                                        new Vector3d(rest[i]).add(0, n("hopLegs", 0.35) * hip, 0))
                                .add(root.pos);
                if (air)
                    b.at.set(leapT < leapCrouch + 0.5 * leapFly ? keep[i] : landing(i))
                            .lerp(tuck, KinematicRig.ease(raise));
                else b.at.set(keep[i]).lerp(tuck, KinematicRig.ease(rising[i]));
            } else if (lifted[i] && !air) {
                lifted[i] = false;
                Vector3d h = new Vector3d(b.at);
                h.y = top(h.x, h.z);
                if (Math.abs(b.at.y - h.y) > 0.5 * s)
                    b.swing(
                            h,
                            new Quaterniond(b.footRot),
                            Math.max(b.at.y, h.y) + 0.2,
                            0.16 * q,
                            0.05,
                            0,
                            0,
                            0);
                else {
                    b.at.set(h);
                    onFootLanded.accept(b, 1.0);
                }
            }
            if (lain > 0.001 && !lifted[i]) {
                if (!held[i]) {
                    held[i] = true;
                    solveClamped(b, dt);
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
                Vector3d hw = root.rot.transform(new Vector3d(b.upper.offset)).add(root.pos),
                        f = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                double amp = runs ? 1 : gallop * gallop,
                        reach = 0.42 * b.len * amp,
                        gLift = Math.max(0, Math.cos(ph)) * 0.35 * b.len * amp;
                f.add(
                        Math.sin(heading) * reach * Math.sin(ph),
                        0,
                        Math.cos(heading) * reach * Math.sin(ph));
                f.y = top(f.x, f.z) + gLift;
                if (f.distance(hw) > 0.96 * b.len) f.sub(hw).normalize(0.96 * b.len).add(hw);
                b.at.lerp(f, gWeight);
            }
            solveClamped(b, dt);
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
        wp -= show * Math.toRadians(n("threatHead", 26));
        headYaw.to(wy + reflex.headYaw, (a != null && a.whips() ? 7 : 2.8) / q, dt);
        headPitch.to(wp + reflex.headPitch, (a != null && a.whips() ? 7 : 2.8) / q, dt);
        double np = headPitch.x > 0 ? 0.85 * headPitch.x : 0.3 * headPitch.x,
                hp = headPitch.x > 0 ? 0.35 * headPitch.x : 0.7 * headPitch.x;
        if (neck.alive()) {
            neck.local
                    .rotationYXZ(0.45 * headYaw.x, np, 0)
                    .slerp(IDENT, Math.min(sunk, 1 - fold))
                    .slerp(inNeck, fold);
            neck.follow();
        }
        if (head.alive()) {
            head.local
                    .rotationYXZ(0.45 * headYaw.x, hp, a == null ? 0 : a.headRoll)
                    .slerp(inHead, sunk);
            head.follow();
        }
        double rw = Math.max(a == null ? 0 : a.raise, show),
                cw = a == null ? 0 : a.cock,
                kw = a == null ? 0 : a.snap,
                rch = a == null ? 0 : a.reach,
                hw = a == null ? 0 : a.hold,
                lw = soft(lain);
        double armBlend = 1 - Math.exp(-18 / q * dt);
        Quaterniond armGoal = new Quaterniond();
        for (int i = 0; i < 2; i++) {
            Bone[] b = {armU[i], armM[i], armL[i]};
            for (int j = 0; j < 3; j++) {
                if (b[j] == null || !b[j].alive()) continue;
                armGoal.identity()
                        .slerp(raiseP[i][j], rw)
                        .slerp(cockP[i][j], cw)
                        .slerp(strikeP[i][j], kw)
                        .slerp(reachP[i][j], rch)
                        .slerp(holdP[i][j], hw)
                        .slerp(sleepP[i][j], lw);
                b[j].local.slerp(armGoal, armBlend).normalize();
                b[j].follow();
            }
            if (wing[i] != null && wing[i].alive()) {
                armGoal.identity()
                        .slerp(wingUp[i], Math.max(rw, air ? n("hopWings", 0.35) : 0) * (1 - lw));
                wing[i].local.slerp(armGoal, armBlend).normalize();
                wing[i].follow();
            }
        }
    }
}
