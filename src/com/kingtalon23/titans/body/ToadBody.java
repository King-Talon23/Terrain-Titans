package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.ToadLife;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.combat.ToadStrike;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.ToadShape;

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

public final class ToadBody extends TitanBody {
    public interface Land {
        void effect(String kind, Vector3d at, double power);

        void dust(String kind, Vector3d at, double size);

        void splash(Vector3d at, double size);

        void sound(String event, Vector3d at);

        void eyes(boolean lit);

        void tongue(@Nullable Vector3d from, @Nullable Vector3d to, double thick);
    }

    public Land land =
            new Land() {
                public void effect(String kind, Vector3d at, double power) {}

                public void dust(String kind, Vector3d at, double size) {}

                public void splash(Vector3d at, double size) {}

                public void sound(String event, Vector3d at) {}

                public void eyes(boolean lit) {}

                public void tongue(@Nullable Vector3d from, @Nullable Vector3d to, double thick) {}
            };

    static final Map<String, Double> N = new HashMap<>();

    public static void load() {
        N.clear();
        try (InputStream in = ToadBody.class.getResourceAsStream("/titans/moves/toad.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("gait");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_")) N.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/toad.json: no numbers for its crawl (" + e + "); using built-in ones");
        }
    }

    static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    public static String part(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    public final ToadShape g;
    final double s, q, hip, low;
    private final Limb[] leg = new Limb[4];
    private final Vector3d[] rest = new Vector3d[4];
    private final Quaterniond[] inU = new Quaterniond[4], inL = new Quaterniond[4];
    private final Quaterniond inHead = new Quaterniond().rotateX(Math.toRadians(n("sleepHead", 4)));
    private final Bone jaw, throat;
    private final TortoiseGait gait;
    private final GroundPhysics.State phys = new GroundPhysics.State(4);
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs;
    private final Random rng;
    private final double headUp;
    private final Vector3d mouth, sac;
    private final List<Vector3d> eyes = new ArrayList<>(), balls = new ArrayList<>();
    @Nullable ToadStrike act;

    final Vector3d pos = new Vector3d();
    double heading;
    private double time, v, turn, floor;
    private final Spring stand = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            headYaw = new Spring(),
            headPitch = new Spring(),
            in = new Spring(),
            jawOpen = new Spring(),
            swell = new Spring();
    private boolean sleep, lame, dying, lit = true;
    private double slept, stir, died, nextLook, lookYaw, lookPitch, croaks = 8, risen, sloshed;
    private final boolean[] lifted = new boolean[4], held = new boolean[4];
    private final Quaterniond[] heldU = new Quaterniond[4], heldL = new Quaterniond[4];
    private final Vector3d[] keep = {
        new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    };
    private Ground world = (x, z, near) -> Double.NaN;

    public double leapT = -1;
    private double leapCrouch, leapFly, leapLand, leapHigh, leapCooldown;
    private final Vector3d leapV = new Vector3d();
    private final Vector3d leapFrom = new Vector3d(), leapTo = new Vector3d();
    private boolean leapLanded, pounce;
    private double leapYaw;
    int leaps;

    public ToadBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (ToadShape) shape;
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 53 + 31);
        TitanShape.V mid = g.joint(g.parts.get(0));
        double h = 0;
        for (int i = 0; i < 4; i++) {
            String name = ToadShape.LEGS[i];
            TitanShape.V[] b = g.bent(name);
            int d = i % 2 == 0 ? 1 : -1;
            boolean fore = i < 2;
            leg[i] =
                    new Limb(
                            bone.apply(name + "_upper"),
                            bone.apply(name + "_lower"),
                            bone.apply(name + "_foot"),
                            new Vector3d(),
                            -ToadShape.ANKLE * s,
                            -2 * s,
                            (fore ? 8 : 16) * s,
                            4.4 * s);
            leg[i].support = true;
            rest[i] = new Vector3d(b[2].x() - mid.x(), b[2].y() - mid.y(), b[2].z() - mid.z());
            h -= rest[i].y / 4;
            inU[i] =
                    new Quaterniond()
                            .rotateZ(Math.toRadians(d * (i < 2 ? 18 : 10)))
                            .rotateY(Math.toRadians(d * (i < 2 ? -20 : 15)));
            inL[i] = new Quaterniond().rotateX(Math.toRadians(i < 2 ? -25 : 30));
            heldU[i] = new Quaterniond();
            heldL[i] = new Quaterniond();
            members.add(
                    new Member(
                            (d > 0 ? "left " : "right ") + (i < 2 ? "fore" : "hind") + " leg",
                            new Bone[] {leg[i].upper, leg[i].lower, leg[i].end},
                            leg[i],
                            d,
                            true,
                            i < 2));
        }
        hip = h;
        low = g.back() - 3.5 * s;
        limbs = List.of(leg);
        jaw = bone.apply("jaw");
        throat = bone.apply("throat");
        members.add(new Member("jaw", new Bone[] {jaw}, null, 0, false, true));
        members.add(new Member("throat", new Bone[] {throat}, null, 0, false, true));
        TitanShape.V hj = null, tj = null;
        for (TitanShape.Part p : g.parts) {
            if (p.name.equals("head")) hj = g.joint(p);
            if (p.name.equals("throat")) tj = g.joint(p);
        }
        mouth = rel(g.mouth(), hj);
        sac = rel(g.throat(), tj);
        for (TitanShape.V e : g.eyes()) eyes.add(rel(e, hj));
        for (TitanShape.V e : g.eyeBalls()) balls.add(rel(e, hj));
        headUp = hj.y() - mid.y();
        gait = new TortoiseGait(leg, rest, s, rng);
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
        return mouth();
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -18 * s)).add(root.pos);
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
        return 40 + 20 * s;
    }

    @Override
    public double followSlack() {
        return 10;
    }

    @Override
    public double sees() {
        return 200;
    }

    @Override
    public double hears() {
        return 1.2;
    }

    @Override
    public double effort() {
        return Math.abs(v) / (n("walk", 3.2) * q);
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
        return head.alive();
    }

    @Override
    public Fall falls(Member lost) {
        if (lost.limb() == null)
            return new Fall(
                    false,
                    false,
                    lost.what().equals("throat")
                            ? "its throat tears away; it croaks no more"
                            : "its jaw falls as rock");
        return legs() < 3
                ? new Fall(legs() == 0, true, "slumps onto its belly")
                : new Fall(false, false, "lurches and crawls on three legs");
    }

    @Override
    public double comes() {
        return 35;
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
        return new ToadLife(mind, this, around, seed);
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
        return head.alive();
    }

    public boolean jaws() {
        return head.alive() && jaw.alive();
    }

    public boolean sacs() {
        return jaws() && throat.alive();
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

    public Vector3d mouth() {
        return onHead(mouth)
                .add(
                        head.rot.transform(
                                new Vector3d(
                                        0,
                                        -1.2 * s * KinematicRig.clamp(jawOpen.x / 0.3, 0, 1),
                                        0)));
    }

    public Vector3d throatAt() {
        return throat.alive() ? throat.rot.transform(new Vector3d(sac)).add(throat.pos) : mouth();
    }

    List<Vector3d> eyes() {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d e : eyes) l.add(onHead(e));
        return l;
    }

    public double asleepBodyUp(Vector3d fromJoint) {
        return hip - low + fromJoint.y;
    }

    public double asleepUp(Vector3d fromJoint) {
        return hip - low + headUp + inHead.transform(new Vector3d(fromJoint)).y;
    }

    public List<Vector3d> eyeBalls() {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d e : balls) l.add(onHead(e));
        return l;
    }

    boolean onBack(Vector3d p) {
        Vector3d o = local(p);
        double x = o.x / g.halfWide(), z = o.z / g.halfLong();
        return x * x + z * z < 1.2 && o.y > 5 * s;
    }

    public double under(Vector3d p) {
        Vector3d o = frame(p);
        double x = o.x / (g.halfWide() + 4 * s), z = (o.z - 4 * s) / (g.halfLong() + 6 * s);
        return (Math.sqrt(x * x + z * z) - 1) * (g.halfWide() + 4 * s);
    }

    double top(double x, double z) {
        double h = find(x, z, pos.y - hip, 40 * s + 10);
        return Double.isNaN(h) ? pos.y - hip : h;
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
        if (sleep) return slept < 1 ? "settles into the sand" : "asleep, an oasis";
        if (slept > 0) return "heaves itself up out of the sand";
        if (lame) return "lies on its belly";
        if (leapT >= 0) return "leaps";
        if (act != null) return act.move.name;
        if (legs() == 3) return Math.abs(v) > 0.2 ? "crawls on three legs" : "squats on three legs";
        return Math.abs(v) > 0.2 ? "crawls" : "squats";
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of 4 legs, %d leaps, %s",
                posture(), Math.abs(v), legs(), leaps, learn.status());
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
        puff = 1.6;
        land.sound("SFX_Frog_Croak", throatAt());
        land.sound("SFX_Toad_Rhino_Alerted", mouth());
    }

    private double puff;

    @Override
    public String cues() {
        return "sleep, wake, look, tongue, croak, leap, flop, shake, hop";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                return asleep()
                        ? "is asleep already"
                        : beds() ? "settles into the sand" : "cannot lie down now";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "wakes; it heaves itself up out of the sand, the water sloshing off its"
                        + " back";
            case "look":
                if (by == null) return "has nobody to look at";
                look.set(by);
                hasLook = true;
                return "looks at " + TitanEngine.formatVector(by);
            case "hop":
                {
                    if (by == null) return "has nowhere to hop to";
                    String no = leapTo(by, false);
                    return no == null
                            ? "hops to " + TitanEngine.formatVector(leapTo)
                            : "cannot hop: " + no;
                }
            default:
                {
                    MoveLibrary.Move m = moves().get(what);
                    if (m == null) return null;
                    String no = cannot(m);
                    if (no != null) return "cannot " + what + " now: " + no;
                    start(m, by == null ? ahead().mul(40 * s).add(pos) : by);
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
        if (lame) return "it cannot rise any more";
        return switch (m.name) {
            case "tongue" -> jaws() ? null : "its jaw is gone";
            case "croak" -> sacs() ? null : "its throat is gone";
            case "leap" -> legs() == 4 ? null : "it cannot leap on three legs";
            case "flop" -> legs() >= 3 ? null : "it cannot rise on its legs";
            case "shake" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        return act = new ToadStrike(this, m, at);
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
        if (m.name.equals("shake")) return true;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                in = frame(then);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        if (m.name.equals("flop")) return under(then) < m.far * s && Math.abs(in.y) < 12 * s;
        if (m.name.equals("leap")) {
            double t = find(then.x, then.z, then.y, 30 * s);
            return off < m.angle
                    && flat > m.near
                    && flat < m.far
                    && !Double.isNaN(t)
                    && Math.abs(t - groundY()) < n("leapUp", 18) * s;
        }
        return off < m.angle
                && flat > m.near
                && flat < m.far
                && in.y > -hip - 10 * s
                && in.y < 24 * s;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d f = frame(at);
        double d = Math.hypot(f.x, f.z) / s;
        return switch (m.name) {
            case "tongue" -> d > 28 && d < 64 ? 1.5 : 0.5;
            case "leap" -> d > 40 ? 1.4 : 0.4;
            case "croak" -> d < 34 ? 1.2 : 0.4;
            case "flop" -> under(at) < 6 * s ? 1.6 : 0.2;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("leap") ? 14 : 10;
    }

    @Override
    public double armorMultiplier(Vector3d at, boolean trunk) {
        return 1;
    }

    @Nullable
    String leapTo(Vector3d at, boolean attack) {
        return leapTo(at, attack, n("leapCrouch", 0.9) * q, Double.NaN);
    }

    @Nullable
    public String leapTo(Vector3d at, boolean attack, double crouch, double fly) {
        if (!started || asleep() || lame || dying || (act != null && !attack) || leapT >= 0)
            return "busy";
        if (legs() < 4) return "it has not four legs";
        double here = pos.y - hip;
        double dx = at.x - pos.x,
                dz = at.z - pos.z,
                d = Math.hypot(dx, dz),
                far = n(attack ? "pounceFar" : "leapFar", attack ? 60 : 100) * s;
        if (d > far) {
            if (!attack) return "too far";
            dx *= far / d;
            dz *= far / d;
            d = far;
        }
        double there = find(pos.x + dx, pos.z + dz, attack ? here : at.y, 50 * s);
        if (Double.isNaN(there)) return "no ground there";
        double dy = there - here;
        if (dy > n("leapUp", 18) * s) return "too high";
        if (dy < -n("leapDown", 40) * s) return "too deep";
        leapYaw = Math.atan2(dx, dz);
        leapFrom.set(pos);
        leapTo.set(pos.x + dx, there + hip, pos.z + dz);
        leapCrouch = crouch;
        double up = Math.max(0, dy) + n(attack ? "pounceClear" : "leapClear", attack ? 13 : 8) * s;
        leapHigh = up;
        leapFly =
                !Double.isNaN(fly)
                        ? fly
                        : KinematicRig.clamp(
                                        Math.sqrt(2 * up / 9.0) + Math.sqrt(2 * (up - dy) / 9.0),
                                        1.0,
                                        3.4)
                                * Math.max(1, q * 0.85);
        leapLand = n("leapLand", 0.9) * q;
        leapV.set(Math.sin(yaw()), 0, Math.cos(yaw())).mul(Math.max(0, v));
        for (Limb l : leg) if (l.alive() && l.swinging) l.capture();
        leapT = 0;
        leapLanded = false;
        pounce = attack;
        v = 0;
        moving = false;
        land.sound("SFX_Toad_Rhino_Run", pos);
        log.accept(
                String.format(
                        "%s %.0f blocks %s %.0f",
                        attack ? "leaps at them" : "hops",
                        d,
                        dy >= 0 ? "up" : "down",
                        Math.abs(dy)));
        return null;
    }

    double landsIn() {
        return leapT < 0 ? 0 : Math.max(0, leapCrouch + leapFly - leapT);
    }

    public Vector3d leapEnd() {
        return new Vector3d(leapTo.x, leapTo.y - hip, leapTo.z);
    }

    @Nullable
    private Vector3d leapAhead() {
        if (!hasGoal || leapCooldown > 0 || legs() < 4) return null;
        double here = pos.y - hip,
                step = climbs(),
                dx = goal.x - pos.x,
                dz = goal.z - pos.z,
                togo = Math.hypot(dx, dz),
                far = n("leapFar", 100) * s,
                foot = n("hopClear", 38) * s,
                sees = n("hopSees", 50) * s;
        if (togo < 14 * s) return null;
        Vector3d a = new Vector3d(dx / togo, 0, dz / togo);
        double last = here, edgeAt = -1;
        Vector3d low = null;
        for (double d = 2; d <= far + foot; d += 1.5) {
            double t = find(pos.x + a.x * d, pos.z + a.z * d, last, 60 * s);
            if (Double.isNaN(t)) t = last - 60;
            if (edgeAt < 0) {
                if (Math.abs(t - last) > step && d > 8 * s) {
                    edgeAt = d;
                    last = t;
                    continue;
                }
                if (d > sees) return null;
                last = t;
                continue;
            }
            if (Math.abs(t - last) > step) {
                last = t;
                continue;
            }
            double at = d + foot;
            if (at - foot > togo + 4 * s) break;
            boolean steady = true;
            for (double e = 3; e <= 1.6 * foot && steady; e += 3) {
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
        turn +=
                (KinematicRig.clamp(1.2 * KinematicRig.wrap(leapYaw - heading), -0.6 / q, 0.6 / q)
                                - turn)
                        * (1 - Math.exp(-2.5 * dt / q));
        heading = KinematicRig.wrap(heading + turn * dt);
        double c = leapCrouch,
                f = leapFly,
                l = leapLand,
                crouch = n("leapCrouchDeep", 0.8) * s,
                end = c + f + l;
        double u = KinematicRig.clamp((leapT - c) / f, 0, 1),
                e = KinematicRig.ease(u),
                arc = Math.sin(Math.PI * u);
        double dip =
                crouch
                        * (KinematicRig.bump(leapT / (2 * c))
                                + (pounce ? 1.6 : 1)
                                        * KinematicRig.bump((leapT - c - f + l) / (2 * l)));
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
        stand.set(pos.y);
        if (leapT >= end) {
            leapT = -1;
            leaps++;
            leapCooldown = n("leapEvery", 4) * q;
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
        land.effect("step", f, (pounce ? 1.2 : 0.8) * q);
        land.dust("step", f, 1.4 * q);
        land.sound("SFX_Golem_Earth_Stomp_Impact", f);
        for (int i = 0; i < 4; i++) {
            leg[i].footRot.rotationY(leapYaw);
            onFootLanded.accept(leg[i], 1.0);
        }
        slosh(0.8);
        gait.reset();
    }

    public void slosh(double how) {
        Vector3d p =
                root.rot
                        .transform(
                                new Vector3d(g.pond().x(), g.pond().y(), g.pond().z())
                                        .sub(
                                                g.joint(g.parts.get(0)).x(),
                                                g.joint(g.parts.get(0)).y(),
                                                g.joint(g.parts.get(0)).z()))
                        .add(root.pos);
        int n = (int) Math.round(3 + 5 * how);
        for (int i = 0; i < n; i++) {
            double b = rng.nextDouble() * 2 * Math.PI, r = (0.6 + 0.4 * rng.nextDouble()) * 14 * s;
            land.splash(new Vector3d(p).add(Math.sin(b) * r, 0.5, Math.cos(b) * r), (1 + how) * q);
        }
        land.sound("SFX_Water_MoveOut", p);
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
        log.accept("settles into the sand");
        land.sound("SFX_Frog_Idle", throatAt());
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
        sloshed = 0;
        log.accept(
                "wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + "; heaves itself up out of the sand");
        eyesLit(true);
        land.effect("heave", new Vector3d(pos.x, groundY(), pos.z), 1.4 * q);
        land.sound("SFX_Golem_Earth_Wake", pos);
        land.sound("SFX_Toad_Rhino_Alerted", mouth());
    }

    private void eyesLit(boolean on) {
        if (lit != on) {
            lit = on;
            land.eyes(on);
        }
    }

    @Override
    public double bears(Vector3d at) {
        for (Vector3d e : eyeBalls()) if (e.distance(at) < g.eyeSize() + 1.5) return 0.5;
        return onBack(at) ? n("backWakes", 10) : Double.POSITIVE_INFINITY;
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
        land.tongue(null, null, 0);
        log.accept("slumps onto its belly and dies");
        land.sound("SFX_Toad_Rhino_Death", mouth());
        return true;
    }

    @Override
    public boolean dead() {
        return dying && died > 4.5 * q;
    }

    private double physLog;

    @Override
    void tick(double dt, Ground ground) {
        world = ground;
        time += dt;
        if (!started) begins();
        learn.tick(dt);
        reflex.tick(dt, 1);
        if (dying) died += dt;
        leapCooldown -= dt;
        puff -= dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) {
                act = null;
                land.tongue(null, null, 0);
            }
        }
        if (legs() < 3 && !lame) {
            lame = true;
            leapT = -1;
            if (act != null) act.abort();
            log.accept("slumps onto its belly");
            onFell.run();
        }
        if (leapT >= 0) flies(dt);
        else {
            if (asleep()) sleeps(dt);
            else if (!phys.falling() && !phys.stunned()) travels(dt);
            else {
                v *= Math.exp(-3 * dt);
                turn *= Math.exp(-3 * dt);
            }
            if (!phys.falling() && !phys.tipping) {
                double stepDx = Math.sin(heading) * v * dt, stepDz = Math.cos(heading) * v * dt;
                GroundPhysics.WallResult wr =
                        GroundPhysics.resolveHorizontal(
                                pos,
                                stepDx,
                                stepDz,
                                heading,
                                g.halfWide() * 0.8,
                                16 * s,
                                GroundPhysics.wallBase(world, pos, hip, floor),
                                3.0 * s,
                                hip + 14 * s,
                                heavyCrusher(),
                                rock,
                                clear);
                pos.x += wr.dx();
                pos.z += wr.dz();
                if (wr.blocked()) v *= 0.25;
                heading = KinematicRig.wrap(heading + turn * dt);
            }
            floor = KinematicRig.lerp(floor, ground(), 1 - Math.exp(-6 * dt));
            boolean can = !lame && !asleep() && !dying && !phys.falling() && !phys.stunned();
            double step = stepSeconds(), most = Math.toRadians(n("turn", 7)) / q;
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
                    hip,
                    n("lifts", 3),
                    world,
                    clear,
                    floor,
                    onFootLanded);
            if (!asleep()) {
                double drop =
                        phys.step(
                                dt,
                                s,
                                pos,
                                heading,
                                hip,
                                Math.max(2.5 * s, hip * 0.72),
                                g.halfWide() * 0.8,
                                16 * s,
                                leg,
                                3,
                                Math.max(2.5 * s, leg[0].half),
                                world,
                                rock);
                if ((physLog -= dt) <= 0) {
                    physLog = 1;
                    log.accept(
                            phys.debug()
                                    + String.format(
                                            " v=%.2f hasGoal=%b moving=%b", v, hasGoal, moving));
                }
                if (drop > 3.0) {
                    floor = pos.y - hip;
                    stand.set(pos.y);
                    onGroundImpact.accept(drop, new Vector3d(pos.x, pos.y - hip * 0.72, pos.z));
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
            if (!asleep()
                    && !phys.falling()
                    && !phys.tipping
                    && !phys.stunned()
                    && leapT < 0
                    && act == null
                    && !dying) {
                Vector3d to = leapAhead();
                if (to != null) leapTo(to, false);
            }
        }
        sounds(dt);
        poses(dt);
    }

    private double stepSeconds() {
        return n("step", 1.4) * q * (legs() < 4 ? 1.3 : 1);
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
        double step = stepSeconds(), most = Math.toRadians(n("turn", 7)) / q;
        double walk = n("walk", 3.2) * q * learn.speed() * (lame ? 0.2 : legs() < 4 ? 0.6 : 1);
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
                                * KinematicRig.clamp((d - stopAt) / (10 * s), 0.35, 1)
                                * KinematicRig.ease(1.2 - off / 0.9);
        } else if (hasLook) aim = Math.atan2(look.x - pos.x, look.z - pos.z);
        if (dying) {
            want = 0;
            aim = Double.NaN;
            drive = Double.NaN;
        }
        if (!Double.isNaN(drive)) v += (drive * q - v) * (1 - Math.exp(-3 * dt / q));
        else v += (want * gait.beat(step) - v) * (1 - Math.exp(-1.4 * dt / q));
        double to = 0;
        if (!Double.isNaN(aim)) {
            double err = KinematicRig.wrap(aim - heading);
            if (!hasGoal && act == null && Math.abs(err) < Math.toRadians(faceWithin)) err = 0;
            to = KinematicRig.clamp(0.7 * err / q, -most, most);
        }
        turn += (to - turn) * (1 - Math.exp(-1.2 * dt / q));
        double nx = pos.x + Math.sin(heading) * v * dt, nz = pos.z + Math.cos(heading) * v * dt;
        if (Math.abs(v) > 0.05 && !open(nx, nz) && open(pos.x, pos.z)) {
            log.accept("does not go on: somebody lives before it");
            halt();
            v = 0;
            if (act != null) act.abort();
        }
    }

    private void sleeps(double dt) {
        v *= Math.exp(-4 * dt / q);
        turn *= Math.exp(-4 * dt / q);
        moving = false;
        double was = slept;
        slept =
                KinematicRig.clamp(
                        slept + (sleep ? dt / (n("liesDown", 6) * q) : -dt / (n("rises", 7) * q)),
                        0,
                        1);
        if (sleep && was < 1 && slept >= 1) eyesLit(false);
        if (!sleep && slept < 1) {
            risen += dt;
            sloshed += dt;
            if (risen > 0.5 * q) {
                risen = 0;
                land.dust(
                        rng.nextBoolean() ? "clods" : "pour",
                        root.rot
                                .transform(
                                        new Vector3d(
                                                (rng.nextBoolean() ? 1 : -1) * g.halfWide() * 0.9,
                                                4 * s,
                                                (rng.nextDouble() - 0.5) * 40 * s))
                                .add(root.pos),
                        q);
            }
            if (sloshed > 0.9 * q && slept < 0.85) {
                sloshed = 0;
                slosh(slept);
            }
        }
        if (!sleep && slept == 0) {
            log.accept("squats on the sand");
            land.sound("SFX_Frog_Croak", throatAt());
        }
    }

    private void sounds(double dt) {
        if (dying || asleep() || (croaks -= dt) > 0) return;
        croaks = (10 + 10 * rng.nextDouble()) * q;
        if (act == null) land.sound("SFX_Frog_Idle", throatAt());
    }

    private void poses(double dt) {
        ToadStrike a = act;
        double lieTo =
                Math.max(
                        KinematicRig.ease(slept),
                        dying ? KinematicRig.ease(Math.min(1, died / (3 * q))) : 0);
        in.to(lieTo, 2.0 / q, dt);
        in.x = KinematicRig.clamp(in.x, 0, 1);
        double lain = in.x, sunk = Math.max(lain, lame ? 0.25 : 0);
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
        double[] k = gait.lean(dt, q, Math.toRadians(2.5));
        double sway = Math.toRadians(n("sway", 1.0));
        boolean air = leapT >= 0;
        double leapPitch = 0;
        if (air) {
            double c = leapCrouch, f = leapFly, u = (leapT - c) / f;
            leapPitch =
                    leapT < c
                            ? -Math.toRadians(1.5) * Math.sin(Math.PI * leapT / c)
                            : leapT < c + f
                                    ? Math.toRadians(6)
                                            * Math.sin(2 * Math.PI * KinematicRig.clamp(u, 0, 1))
                                    : 0;
        }
        pitch.to((air ? leapPitch : up * 0.85 + 0.3 * sway * k[1]) * (1 - sunk), 2.5 / q, dt);
        roll.to((air ? 0 : side * 0.7 + sway * k[0] + (lame ? 0 : k[2])) * (1 - sunk), 2.5 / q, dt);
        boolean freeFall = phys.falling() || phys.tipping;
        if (air || freeFall) stand.set(pos.y);
        else {
            stand.to(Math.max(floor + hip, phys.bellyFloorY), 1.6 / q, dt);
            pos.y = stand.x;
        }
        double breath = Math.sin(time * 0.7 / q) * (0.1 + 0.15 * stir) * s;
        double ap = a == null ? 0 : a.pitch,
                ay = a == null ? 0 : a.yaw,
                ar = a == null ? 0 : a.roll;
        root.rot
                .rotationY(heading + learn.yaw + reflex.yaw + ay)
                .rotateX(-pitch.x + learn.pitch + reflex.pitch - ap + phys.tipPitch)
                .rotateZ(roll.x + learn.roll + reflex.roll + ar + phys.tipRoll);
        Vector3d lf = leftOf(), ah = ahead();
        root.pos
                .set(
                        pos.x,
                        pos.y - low * sunk + breath + learn.up + reflex.up + (a == null ? 0 : a.up),
                        pos.z)
                .add(new Vector3d(lf).mul(learn.side + (a == null ? 0 : a.aside)))
                .add(new Vector3d(ah).mul(a == null ? 0 : a.ahead));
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
                    if (b.lower.alive()) b.lower.follow();
                }
                continue;
            }
            double raise = air ? KinematicRig.ease(ft) : 0;
            if (air && !lifted[i]) {
                lifted[i] = true;
                keep[i].set(b.at);
            }
            if (air && lifted[i] && !b.swinging) {
                Vector3d hw = root.rot.transform(new Vector3d(b.upper.offset)).add(root.pos);
                boolean front = i < 2;
                Vector3d tuck =
                        root.rot
                                .transform(
                                        new Vector3d(
                                                (i % 2 == 0 ? 1 : -1)
                                                        * (front ? 0.35 : 0.3)
                                                        * b.len,
                                                (front ? -0.35 : -0.18) * b.len,
                                                (front ? 0.5 : -0.75) * b.len))
                                .add(hw);
                b.at.set(leapT < leapCrouch + 0.5 * leapFly ? keep[i] : landing(i))
                        .lerp(tuck, KinematicRig.ease(raise));
            } else if (lifted[i] && !air) {
                lifted[i] = false;
                Vector3d h = new Vector3d(rest[i]).rotateY(heading).add(pos.x, 0, pos.z);
                h.y = top(h.x, h.z);
                b.at.set(h);
                onFootLanded.accept(b, 1.0);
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
                b.end.follow();
                continue;
            }
            held[i] = false;
            b.solve(root.rot, 0, dt);
        }
        if (time > nextLook) {
            nextLook = time + (3 + 5 * rng.nextDouble()) * q;
            lookYaw = (rng.nextDouble() - 0.5) * 0.3;
            lookPitch = (rng.nextDouble() - 0.4) * 0.12;
        }
        double wy = lookYaw, wp = lookPitch;
        if (hasLook) {
            Vector3d o = frame(look);
            wy = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.35, 0.35);
            wp =
                    KinematicRig.clamp(
                            -Math.atan2(o.y - 14 * s, Math.max(8 * s, Math.hypot(o.x, o.z))),
                            -0.15,
                            0.25);
        }
        if (a != null) {
            wy = KinematicRig.lerp(wy, a.headYaw, a.weight);
            wp = KinematicRig.lerp(wp, a.headPitch, a.weight);
        }
        headYaw.to(wy + reflex.headYaw, 2.2 / q, dt);
        headPitch.to(wp + reflex.headPitch, 2.2 / q, dt);
        if (head.alive()) {
            head.local
                    .rotationYXZ(headYaw.x, headPitch.x, a == null ? 0 : a.headRoll)
                    .slerp(inHead, lain);
            head.follow();
        }
        double jo = a == null ? 0 : a.jaw,
                sw =
                        Math.max(
                                        a == null ? 0 : a.sac,
                                        puff > 0 ? 0.6 * KinematicRig.bump(1 - puff / 1.6) : 0)
                                + 0.06 * Math.max(0, Math.sin(time * 0.7 / q));
        jawOpen.to(jo * (1 - lain), (a != null && a.snaps() ? 9 : 4) / q, dt);
        swell.to(sw * (1 - lain), 4 / q, dt);
        if (jaw.alive()) {
            jaw.local.identity().rotateX(Math.max(0, jawOpen.x));
            jaw.follow();
        }
        if (throat.alive()) {
            throat.local.identity().rotateX(Math.toRadians(n("sacDrop", 26)) * swell.x);
            throat.follow();
        }
    }
}
