package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.MammothLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MammothStrike;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.MammothShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.MammothBed;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class MammothWalker extends TitanBody {
    enum Mode {
        STAND,
        LIE
    }

    private static final Map<String, Double> N = new HashMap<>();

    public static void load() {
        N.clear();
        try (InputStream in =
                MammothWalker.class.getResourceAsStream("/titans/moves/mammoth.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("gait");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                    N.put(e.getKey(), MoveLibrary.num(e.getValue()));
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/mammoth.json: no numbers for its walk (" + e + "); using built-in ones");
        }
    }

    static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    public interface Land {
        default void lies(
                Set<Long> body,
                Set<Long> face,
                Set<Long> clear,
                double scale,
                long seed,
                boolean fresh) {}

        default void rises() {}

        default void avalanche(Vector3d from, double yaw, double size, boolean hurts) {}
    }

    public Land land = new Land() {};

    private final class Leg {
        long cycle = Long.MIN_VALUE;
        final String name;
        final boolean front;
        final int side;
        final Bone upper, lower;
        final Limb limb;
        final Member member;
        final Vector3d home;
        final Quaterniond sleepU, sleepL;
        final Vector3d keep = new Vector3d();
        boolean lifted, was;

        Leg(int i, Function<String, Bone> bone, MammothShape g) {
            name = MammothShape.LEGS[i];
            front = i < 2;
            side = i % 2 == 0 ? 1 : -1;
            upper = bone.apply(name + "_upper");
            lower = bone.apply(name + "_lower");
            TitanShape.V[] p = g.bent(name);
            TitanShape.V j = g.joint(g.parts.get(0));
            home = new Vector3d(p[2].x() - j.x(), p[2].y() - j.y(), p[2].z() - j.z());
            limb =
                    new Limb(
                            upper,
                            lower,
                            null,
                            new Vector3d(
                                    p[2].x() - p[1].x(), p[2].y() - p[1].y(), p[2].z() - p[1].z()),
                            0,
                            -3.4 * g.scale,
                            3.4 * g.scale,
                            3.3 * g.scale);
            limb.support = true;
            limb.forwardKnee = front;
            member =
                    new Member(
                            (side > 0 ? "left " : "right ") + (front ? "fore" : "hind") + " leg",
                            new Bone[] {upper, lower},
                            limb,
                            side,
                            true,
                            false);
            sleepU = MammothBed.turn(MammothBed.POSE.get(name + "_upper"));
            sleepL = MammothBed.turn(MammothBed.POSE.get(name + "_lower"));
        }

        boolean alive() {
            return limb.alive();
        }
    }

    final MammothShape g;
    final double s, q, high, lieHigh;
    private final Leg[] legs = new Leg[4];
    private final Bone[] trunk = new Bone[MammothShape.TRUNK.length];
    private final Bone tuskL, tuskR;
    private final Map<String, Bone> bones = new LinkedHashMap<>();
    private final Vector3d[] trunkRest = new Vector3d[MammothShape.TRUNK.length];
    private final Vector3d trunkTip, tuskTipL, tuskTipR;
    private final Map<String, Quaterniond> sleepPose = new HashMap<>();
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs = new ArrayList<>();
    private final Random rng;
    @Nullable MammothStrike act;

    private Mode mode = Mode.STAND;
    public final Vector3d pos = new Vector3d();
    private final Vector3d was = new Vector3d(), moves = new Vector3d();
    double heading;
    private double time, v, phase, spin, ground0;
    private final Spring height = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            bob = new Spring(),
            headYaw = new Spring(),
            headPitch = new Spring(),
            tuskLift = new Spring(),
            lame = new Spring(),
            level = new Spring(),
            curlUp = new Spring(),
            down = new Spring();
    private boolean sleep, bedded, laid, fresh = true;
    private double slept, stir;
    private boolean dying;
    private double died;
    private double nextLook, lookYaw, lookPitch;
    private Ground world = (x, z, near) -> Double.NaN;
    private final GroundPhysics.State phys = new GroundPhysics.State(4);
    private boolean lastObstructed;
    private double lastContactLog = -10;

    public MammothWalker(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (MammothShape) shape;
        s = scale;
        q = Math.sqrt(s);
        for (TitanShape.Part p : g.parts) bones.put(p.name, bone.apply(p.name));
        for (int i = 0; i < 4; i++) {
            legs[i] = new Leg(i, bone, g);
            members.add(legs[i].member);
            limbs.add(legs[i].limb);
        }
        double h = 0;
        for (Leg l : legs) h -= l.home.y;
        high = h / 4;
        lieHigh = (g.bodyY - g.belly - MammothBed.SINK) * s;
        List<TitanShape.V> t = g.trunk();
        for (int i = 0; i < trunk.length; i++) {
            trunk[i] = bone.apply(MammothShape.TRUNK[i]);
            trunkRest[i] =
                    new Vector3d(
                            t.get(i + 1).x() - t.get(i).x(),
                            t.get(i + 1).y() - t.get(i).y(),
                            t.get(i + 1).z() - t.get(i).z());
        }
        trunkTip = new Vector3d(trunkRest[trunk.length - 1]);
        members.add(new Member("trunk", trunk.clone(), null, 0, false, true));
        tuskL = bone.apply("tusk_l");
        tuskR = bone.apply("tusk_r");
        TitanShape.V[] a = g.tusk("l"), b = g.tusk("r");
        tuskTipL =
                new Vector3d(
                        a[a.length - 1].x() - a[0].x(),
                        a[a.length - 1].y() - a[0].y(),
                        a[a.length - 1].z() - a[0].z());
        tuskTipR =
                new Vector3d(
                        b[b.length - 1].x() - b[0].x(),
                        b[b.length - 1].y() - b[0].y(),
                        b[b.length - 1].z() - b[0].z());
        members.add(new Member("left tusk", new Bone[] {tuskL}, null, 1, false, true));
        members.add(new Member("right tusk", new Bone[] {tuskR}, null, -1, false, true));
        for (var e : MammothBed.POSE.entrySet())
            sleepPose.put(e.getKey(), MammothBed.turn(e.getValue()));
        rng = new Random(seed * 41 + 5);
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
        return head.rot.transform(new Vector3d(0, 2 * s, 6 * s)).add(head.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -14 * s)).add(root.pos);
    }

    @Override
    public double groundY() {
        return pos.y - high;
    }

    @Override
    public double speed() {
        return v;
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
        return 30 + 20 * s;
    }

    @Override
    public double followSlack() {
        return 8;
    }

    @Override
    public double sees() {
        return 200;
    }

    @Override
    public double hears() {
        return 1.4;
    }

    @Override
    public double effort() {
        return v / (n("walk", 5) * q);
    }

    @Override
    public boolean ready() {
        return started && mode == Mode.STAND && !asleep() && act == null && !dying && !swings();
    }

    @Override
    public String notReady() {
        return !started
                ? "not started"
                : asleep()
                        ? "asleep"
                        : mode == Mode.LIE
                                ? "lying"
                                : act != null ? "at a blow" : swings() ? "a foot in the air" : "-";
    }

    @Override
    public boolean standing() {
        return started && mode == Mode.STAND && !asleep() && act == null && !dying;
    }

    @Override
    public boolean upright() {
        return mode == Mode.STAND;
    }

    @Override
    public boolean limps() {
        return mode == Mode.STAND && standingLegs() == 3;
    }

    @Override
    public boolean lying() {
        return mode == Mode.LIE || slept > 0.5;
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
        for (Leg g : legs) if (g.alive()) l.add(g.limb);
        return l;
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return true;
    }

    @Override
    public Fall falls(Member lost) {
        if (lost.limb() == null)
            return new Fall(
                    false,
                    false,
                    lost.what().contains("tusk")
                            ? "shakes its head; the tusk falls as ice"
                            : "lifts its stump of a trunk and trumpets");
        return standingLegs() < 3
                ? new Fall(standingLegs() == 0, true, "goes down on its belly")
                : new Fall(false, false, "stumbles and takes its weight on three legs");
    }

    @Override
    public double comes() {
        return 22;
    }

    @Override
    public boolean hunts() {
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
        return new MammothLife(mind, this, around, seed);
    }

    @Override
    public double reels(Vector3d way, double blocks) {
        return 0;
    }

    public int standingLegs() {
        int n = 0;
        for (Leg l : legs) if (l.alive()) n++;
        return n;
    }

    public boolean hasTrunk() {
        return trunk[0].alive();
    }

    public boolean hasTrunkTip() {
        return trunk[trunk.length - 1].alive();
    }

    boolean tusk(int side) {
        return (side > 0 ? tuskL : tuskR).alive();
    }

    private boolean swings() {
        for (Leg l : legs) if (l.alive() && l.limb.swinging) return true;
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

    public Vector3d trunkTip() {
        Bone b = trunk[trunk.length - 1];
        return b.rot.transform(new Vector3d(trunkTip)).add(b.pos);
    }

    Vector3d trunkRoot() {
        return new Vector3d(trunk[0].pos);
    }

    public Vector3d tuskTip(int side) {
        Bone b = side > 0 ? tuskL : tuskR;
        return b.rot.transform(new Vector3d(side > 0 ? tuskTipL : tuskTipR)).add(b.pos);
    }

    Vector3d tuskRoot(int side) {
        return new Vector3d((side > 0 ? tuskL : tuskR).pos);
    }

    public Vector3d foreFeet() {
        Vector3d a = new Vector3d();
        int n = 0;
        for (Leg l : legs)
            if (l.front && l.alive()) {
                a.add(l.lifted ? l.keep : l.limb.at);
                n++;
            }
        if (n == 0) return ahead().mul(14 * s).add(pos.x, groundY(), pos.z);
        return a.div(n);
    }

    public double trunkReach(Vector3d p) {
        double best = 1e9;
        for (int i = 0; i < trunk.length; i++)
            if (trunk[i].alive()) {
                Vector3d a = trunk[i].pos,
                        b =
                                i + 1 < trunk.length && trunk[i + 1].alive()
                                        ? trunk[i + 1].pos
                                        : trunk[i].rot
                                                .transform(new Vector3d(trunkRest[i]))
                                                .add(trunk[i].pos);
                best = Math.min(best, CombatMoveSelector.toSegment(p, a, b) - (2.4 - 0.5 * i) * s);
            }
        return best;
    }

    public double ramReach(Vector3d p) {
        double best = p.distance(head.pos) - 7 * s;
        for (int d = 1; d >= -1; d -= 2)
            if (tusk(d))
                best =
                        Math.min(
                                best,
                                CombatMoveSelector.toSegment(p, tuskRoot(d), tuskTip(d)) - 1.5 * s);
        best =
                Math.min(
                        best,
                        CombatMoveSelector.toSegment(
                                        p,
                                        root.rot
                                                .transform(new Vector3d(0, -2 * s, 8 * s))
                                                .add(root.pos),
                                        root.rot
                                                .transform(new Vector3d(0, -6 * s, 14 * s))
                                                .add(root.pos))
                                - 7 * s);
        for (Leg l : legs)
            if (l.alive())
                best =
                        Math.min(
                                best,
                                CombatMoveSelector.toSegment(p, l.lower.pos, l.limb.at) - 2.6 * s);
        return best;
    }

    @Override
    public String posture() {
        if (dying) return "dying";
        if (sleep) return slept < 1 ? "lies down" : "asleep under the snow";
        if (slept > 0) return "gets up out of its bed";
        if (mode == Mode.LIE) return v > 0.3 ? "drags itself on its belly" : "lies on its belly";
        if (act != null) return act.move.name;
        if (standingLegs() == 3) return v > 0.3 ? "limps" : "stands on three legs";
        return v > n("walk", 5) * q * 1.3 ? "runs" : v > 0.3 ? "walks" : "stands";
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of 4 legs, trunk %s, tusks %s, %s",
                posture(),
                v,
                standingLegs(),
                hasTrunkTip() ? "whole" : hasTrunk() ? "cut short" : "gone",
                (tusk(1) ? 1 : 0) + (tusk(-1) ? 1 : 0),
                learn.status());
    }

    @Override
    public void turnsTo(Vector3d a) {
        look.set(a);
        hasLook = true;
    }

    @Override
    public void warnsFrom(Vector3d a) {
        look.set(a);
        hasLook = true;
    }

    @Override
    public void halt() {
        super.halt();
    }

    @Override
    public String cues() {
        return "sleep, wake, trumpet, look";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                return asleep()
                        ? "is asleep already"
                        : beds()
                                ? "lies down in the snow and is a hill again"
                                : "cannot lie down now";
            case "wake":
                if (!sleeping()) return "is awake already";
                rouse(by);
                return "wakes and gets up out of its bed";
            case "look":
                if (by == null) return "has nobody to look at";
                look.set(by);
                hasLook = true;
                return "looks at " + TitanEngine.formatVector(by);
            case "trumpet":
                {
                    MoveLibrary.Move m = moves().get("trumpet");
                    if (m == null || cannot(m) != null) return "cannot trumpet now";
                    start(m, by == null ? ahead().mul(30 * s).add(pos) : by);
                    return "trumpets";
                }
            default:
                return null;
        }
    }

    @Nullable
    private MoveLibrary.Move own(MoveLibrary.Move m) {
        Map<String, MoveLibrary.Move> mine = moves();
        if (mine.get(m.name) == m) return m;
        return switch (m.name) {
            case "rise" -> mine.get("trumpet");
            case "shrug" -> mine.get("shake");
            default -> null;
        };
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (dying) return "it is dying";
        if (asleep()) return "it is asleep";
        if (mode == Mode.LIE) return "it cannot stand any more";
        MoveLibrary.Move o = own(m);
        if (o == null) return "it has no such move";
        return switch (o.name) {
            case "sweep" -> hasTrunk() ? null : "its trunk is gone";
            case "grab" -> hasTrunkTip() ? null : "its trunk is cut short: it cannot grab";
            case "charge" -> standingLegs() == 4 ? null : "it cannot run on three legs";
            case "stamp" -> standingLegs() == 4 ? null : "it cannot rear on three legs";
            case "shake", "trumpet" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        MoveLibrary.Move o = own(m);
        halt();
        return act = new MammothStrike(this, o == null ? m : o, at, o != m);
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
        if (!standing() || cannot(m) != null || learn.stumbling()) return false;
        MoveLibrary.Move o = own(m);
        if (o.name.equals("shake") || o.name.equals("trumpet")) return true;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, o.hitFrom * q)).add(at),
                in = frame(then);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        return off < o.angle
                && flat > o.near
                && flat < o.far
                && in.y > -high - 8 * s
                && in.y < (o.name.equals("grab") ? 14 : 6) * s
                && v < n("walk", 5) * q * 1.2;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        double d = Math.hypot(frame(at).x, frame(at).z) / s;
        return switch (m.name) {
            case "grab" -> d < 34 ? 1.3 : 0.5;
            case "sweep" -> d < 32 ? 1.2 : 0.5;
            case "charge" -> d > 45 ? 1.5 : 0.3;
            case "stamp" -> d < 26 ? 1.1 : 0.4;
            case "shake" -> 0.7;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("charge") ? 6 : 12;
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
        bedded = true;
        laid = false;
        fresh = first;
        halt();
        if (act != null) {
            act.abort();
            act = null;
        }
        started = false;
    }

    public boolean beds() {
        if (!started || sleep || dying || mode != Mode.STAND || act != null || standingLegs() < 4)
            return false;
        halt();
        sleep = true;
        laid = false;
        log.accept("lies down in the snow");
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
        if (laid) {
            laid = false;
            land.rises();
        }
        log.accept("wakes" + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at)));
        shows.at("wakes", face(), 1.2 * q);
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
        log.accept("sinks down and dies");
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
        was.set(pos);
        if (dying) died += dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (standingLegs() < 3 && mode == Mode.STAND) {
            mode = Mode.LIE;
            if (act != null) {
                act.abort();
                act = null;
            }
            log.accept("goes down on its belly");
            onFell.run();
        }
        if (sleep || slept > 0) sleeps(dt);
        else {
            travels(dt);
            if (!dying) drainKnockback(dt, pos);
        }
        moves.lerp(new Vector3d(pos).sub(was).div(dt), 1 - Math.exp(-10 * dt));
        gait(dt);
        poses(dt);
        if (sleep && slept >= 1 && !laid) {
            laid = true;
            bedded = false;
            Set<Long>[] c = cells();
            land.lies(c[0], c[1], c[2], s, g.seed, fresh);
            fresh = true;
        }
    }

    double top(double x, double z) {
        double near = pos.y - high, far = Math.max(80, 40 * s + 20);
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
            if (!started) {
                for (double up = near + win; up <= near + far; up += win) {
                    double t = world.top(x, z, up);
                    if (!Double.isNaN(t) && t < up + win + 0.5) return t;
                }
            }
            return Double.NaN;
        }
        for (double dn = near - win; dn >= near - far; dn -= win) {
            double t = world.top(x, z, dn);
            if (!Double.isNaN(t)) return t;
        }
        return Double.NaN;
    }

    private void begins() {
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
        heading = Math.atan2(f.x, f.z);
        pos.set(root.pos);
        if (legs.length == 0) {
            ground0 = top(pos.x, pos.z);
        } else {
            double sum = 0;
            for (Leg l : legs) sum += homeAt(l).y;
            ground0 = sum / legs.length;
        }
        pos.y = ground0 + high;
        height.set(asleep() ? KinematicRig.lerp(high, lieHigh, KinematicRig.ease(slept)) : high);
        pitch.set(0);
        roll.set(0);
        level.set(ground0);
        for (Leg l : legs) {
            Vector3d h = homeAt(l);
            l.limb.at.set(h);
            l.limb.footRot.rotationY(heading);
            l.limb.contact = true;
            l.lifted = false;
        }
        v = 0;
        started = true;
    }

    private Vector3d homeAt(Leg l) {
        Vector3d a = ahead(), lf = leftOf();
        double x = pos.x + lf.x * l.home.x + a.x * l.home.z,
                z = pos.z + lf.z * l.home.x + a.z * l.home.z;
        return new Vector3d(x, top(x, z), z);
    }

    private void travels(double dt) {
        double walk = n("walk", 5) * speedScale(),
                run = n("run", 13) * speedScale(),
                want = 0,
                turn = n("turn", 0.55) * inertiaScale();
        if (mode == Mode.LIE) {
            walk = run = n("crawl", 0.8) * speedScale();
            turn *= 0.4;
        } else if (standingLegs() == 3) {
            walk *= n("limp", 0.5);
            run = walk;
        }
        walk *= learn.speed();
        run *= learn.speed();
        double aim = Double.NaN;
        if (act != null && act.drives()) {
            Vector3d t = act.strike;
            aim = Math.atan2(t.x - pos.x, t.z - pos.z);
            want = act.speed();
            turn *= 1.6;
        } else if (act != null) {
            if (act.turns() && act.strike.distance(pos) > 3 * s)
                aim = Math.atan2(act.strike.x - pos.x, act.strike.z - pos.z);
            want = 0;
        } else if (hasGoal) {
            double dx = goal.x - pos.x, dz = goal.z - pos.z, d = Math.hypot(dx, dz);
            if (d <= stopAt + (moving ? 0 : slack)) {
                if (!moving || d <= stopAt) {
                    moving = false;
                    if (d <= stopAt + 1) hasGoal = false;
                }
            } else moving = true;
            aim = Math.atan2(dx, dz);
            double err = Math.abs(KinematicRig.wrap(aim - heading));
            if (d > stopAt + 1 && err > Math.toRadians(faceWithin) * (moving ? 3 : 1) && !moving)
                moving = true;
            if (moving)
                want =
                        (sprint && d > 12 * s ? run : walk)
                                * KinematicRig.clamp(Math.cos(err) * 1.3 - 0.3, 0.15, 1)
                                * KinematicRig.clamp((d - stopAt) / (8 * s) + 0.25, 0, 1);
        } else if (hasLook) aim = Math.atan2(look.x - pos.x, look.z - pos.z);
        if (!Double.isNaN(aim)) {
            double err = KinematicRig.wrap(aim - heading);
            if (!hasGoal && act == null && Math.abs(err) < Math.toRadians(faceWithin)) err = 0;
            double most =
                    turn * (v < 1 ? 1 : KinematicRig.clamp(walk / Math.max(v, 1e-3), 0.35, 1));
            spin +=
                    KinematicRig.clamp(
                            KinematicRig.clamp(err * 1.2, -most, most) - spin, -1.2 * dt, 1.2 * dt);
        } else spin += KinematicRig.clamp(-spin, -1.2 * dt, 1.2 * dt);
        heading = KinematicRig.wrap(heading + spin * dt);
        double acc = want > v ? n("accel", 2.4) * q : n("brake", 4) * q;
        if (act != null && act.skids()) acc = n("skid", 9) * q;
        if (act != null && act.drives()) acc = act.with("accel", 8) * q;
        if (phys.airborne || phys.tipping || phys.stunned()) {
            want = 0;
            v = Math.max(0, v - 12 * dt);
        }
        v += KinematicRig.clamp(want - v, -acc * dt, acc * dt);
        if (!dying && recoilTimer > 0) {
            double rf = recoilDtFactor(dt);
            if (knockVel.lengthSquared() > 0.25 && recoilTimer > 0.05 && v > 0) v = 0;
            else v = Math.min(v, Math.max(v * 0.94, want * Math.max(0.72, rf)));
        }
        Vector3d a = ahead();
        double dx = a.x * v * dt, dz = a.z * v * dt;
        lastObstructed = false;
        if (!phys.airborne && rock != null) {
            GroundPhysics.WallResult mv =
                    GroundPhysics.resolveHorizontal(
                            pos,
                            dx,
                            dz,
                            heading,
                            6.5 * s,
                            9.0 * s,
                            pos.y - high,
                            3.0 * s,
                            14.0 * s,
                            structureCrusher(),
                            rock,
                            clear);
            dx = mv.dx();
            dz = mv.dz();
            lastObstructed = mv.blocked();
            if (mv.blocked()) v *= Math.exp(-3.5 * dt);
        }
        double nx = pos.x + dx, nz = pos.z + dz;
        if (act != null && act.drives() && !open(nx, nz)) {
            act.stops("it would run into somebody's home");
            v = Math.min(v, 2 * q);
        }
        pos.x = nx;
        pos.z = nz;
    }

    private static final double[] WALK = {0.25, 0.75, 0.0, 0.5};

    private void gait(double dt) {
        double walk = n("walk", 5) * q,
                run = n("run", 13) * q,
                stride = n("stride", 15) * s,
                runs = KinematicRig.clamp((v - walk) / Math.max(1e-3, run - walk), 0, 1);
        double duty = KinematicRig.lerp(n("duty", 0.7), n("dutyRun", 0.45), runs);
        stride *= KinematicRig.lerp(0.79, 1.08, runs);
        double[] off = WALK;
        duty = Math.max(0.56, duty);
        boolean moves =
                v > 0.25 * q && mode == Mode.STAND && !asleep() && !phys.airborne && !phys.tipping;
        if (moves) phase += v * dt / stride * learn.rhythm(true);
        int flying = 0;
        for (Leg l : legs) if (l.alive() && l.limb.swinging) flying++;
        if (mode == Mode.STAND && !asleep() && !phys.airborne) {
            Limb[] larr = {legs[0].limb, legs[1].limb, legs[2].limb, legs[3].limb};
            GroundPhysics.ContactFeedback fb =
                    GroundPhysics.probeStance(
                            world, larr, pos.y - high, heading, 14.0 * s, lastObstructed);
            if (fb.anyLostSupport()) {
                int caughtIdx = -1;
                for (int i = 0; i < legs.length; i++) {
                    GroundPhysics.FootContact fc = fb.feet()[i];
                    if (!fc.lostSupport()) continue;
                    legs[i].limb.at.y =
                            Math.max(
                                    fc.supportY(),
                                    legs[i].limb.at.y - GroundPhysics.GRAVITY * dt * 0.65);
                    if (flying == 0 && caughtIdx < 0 && fc.drop() >= 0.75) {
                        step(legs[i], 0.38 * q, 0, 0.35);
                        flying++;
                        caughtIdx = i;
                    }
                }
                if (time - lastContactLog >= 0.5) {
                    lastContactLog = time;
                    log.accept(
                            String.format(
                                    "CONTACT FEEDBACK mammoth support=%d/4 drop=%.2f load=%.2f"
                                            + " grip=%.2f catch=%d",
                                    fb.supportedCount(),
                                    fb.maxDrop(),
                                    fb.loadPerFoot(),
                                    fb.avgGrip(),
                                    caughtIdx));
                }
            }
            if (fb.avgGrip() > 0 && fb.avgGrip() < 0.85)
                v *= (1.0 - (0.85 - fb.avgGrip()) * dt * 2.5);
        }
        Leg worst = null;
        double wErr = 0;
        for (Leg l : legs) {
            if (!l.alive() || l.lifted) continue;
            Limb b = l.limb;
            if (moves && !b.swinging) {
                double u = phase - off[legs[0] == l ? 0 : legs[1] == l ? 1 : legs[2] == l ? 2 : 3];
                long cycle = (long) Math.floor(u);
                u -= cycle;
                if (u >= duty && flying < 2 && l.cycle != cycle) {
                    l.cycle = cycle;
                    step(
                            l,
                            KinematicRig.clamp(
                                    (1 - u) * stride / Math.max(v, 0.5), 0.23 * q, 0.74 * q),
                            duty * stride * 0.5,
                            runs);
                    flying++;
                }
            } else if (!moves && !b.swinging && !asleep() && mode == Mode.STAND) {
                double e = Math.hypot(b.at.x - homeAt(l).x, b.at.z - homeAt(l).z);
                if (e > wErr) {
                    wErr = e;
                    worst = l;
                }
            }
        }
        if (worst != null && flying == 0 && wErr > n("settle", 1.6) * s) step(worst, 0.6 * q, 0, 0);
        for (Leg l : legs) {
            if (!l.alive()) continue;
            boolean c0 = l.limb.contact;
            l.limb.advance(dt);
            if (!c0 && l.limb.contact) {
                onFootLanded.accept(l.limb, runs);
                if (clear != null) {
                    GroundPhysics.FootSample sf =
                            GroundPhysics.sampleFoot(
                                    world,
                                    l.limb.at.x,
                                    l.limb.at.z,
                                    pos.y - high,
                                    heading,
                                    l.limb,
                                    14.0 * s);
                    if (sf.grounded() && sf.needsCrush())
                        clear.at(
                                l.limb.at.x,
                                l.limb.at.z,
                                Math.max(1.4, l.limb.half * 0.85),
                                sf.y() + 0.5);
                }
            }
        }
    }

    private void step(Leg l, double seconds, double lead, double runs) {
        Vector3d a = ahead(), h = homeAt(l);
        double x = h.x + a.x * (v * seconds + lead), z = h.z + a.z * (v * seconds + lead);
        GroundPhysics.FootSample sf =
                GroundPhysics.sampleFoot(world, x, z, pos.y - high, heading, l.limb, 14.0 * s);
        double y = sf.grounded() ? sf.y() : pos.y - high - 10.0 * s;
        Vector3d to = new Vector3d(x, y, z);
        Quaterniond frot =
                sf.grounded()
                        ? GroundPhysics.footRot(heading, sf.pitch(), sf.roll())
                        : new Quaterniond().rotationY(heading);
        double peak =
                GroundPhysics.arcPeak(
                        world,
                        l.limb.at,
                        to,
                        pos.y - high,
                        n("lift", 2.2) * s * (l.front ? 0.46 + 0.42 * runs : 0.6 + 0.4 * runs));
        l.limb.quick = runs;
        l.limb.swing(to, frot, peak, seconds, 0.06 * q, 0, 0, 0);
    }

    private void sleeps(double dt) {
        v = 0;
        spin = 0;
        moving = false;
        slept =
                KinematicRig.clamp(
                        slept
                                + (sleep
                                        ? dt / (n("liesDown", 6) * q)
                                        : -dt / (n("getsUp", 4.5) * q)),
                        0,
                        1);
        if (!sleep && slept == 0) {
            for (Leg l : legs) if (l.alive()) l.limb.at.set(homeAt(l));
            log.accept("stands");
        }
    }

    private void poses(double dt) {
        double t = time;
        double gf = 0, gb = 0, gl = 0, gr = 0;
        int nf = 0, nb = 0, nl = 0, nr = 0;
        for (Leg l : legs) {
            double y =
                    !l.alive()
                            ? homeAt(l).y - 2.5 * s
                            : l.lifted
                                    ? l.keep.y
                                    : l.limb.swinging
                                            ? Math.min(l.limb.at.y, l.limb.target().y)
                                            : l.limb.at.y;
            if (l.front) {
                gf += y;
                nf++;
            } else {
                gb += y;
                nb++;
            }
            if (l.side > 0) {
                gl += y;
                nl++;
            } else {
                gr += y;
                nr++;
            }
        }
        gf /= nf;
        gb /= nb;
        gl /= nl;
        gr /= nr;
        double zf = legs[0].home.z, zb = -legs[2].home.z, span = 2 * Math.abs(legs[0].home.x);
        double up = Math.atan2(gf - gb, zf + zb), side = Math.atan2(gl - gr, span);
        double e = KinematicRig.ease(slept), die = KinematicRig.ease(Math.min(1, died / (3.5 * q)));
        down.to(Math.max(die, mode == Mode.LIE ? 1 : 0), 1.6 / q, dt);
        down.x = KinematicRig.clamp(down.x, 0, 1);
        double low = Math.max(e, down.x), sunkIn = e;
        lame.to(standingLegs() == 3 && mode == Mode.STAND ? 1 : 0, 3 / q, dt);
        double lameP = 0, lameR = 0;
        if (lame.x > 0.01)
            for (Leg l : legs)
                if (!l.alive()) {
                    lameP += (l.front ? -1 : 1) * Math.toRadians(5);
                    lameR += (l.side > 0 ? -1 : 1) * Math.toRadians(5);
                }
        pitch.to(
                KinematicRig.clamp(
                                up * (up < 0 ? 1.0 : 0.88), -Math.toRadians(26), Math.toRadians(26))
                        * (1 - low),
                6 / q,
                dt);
        roll.to(
                KinematicRig.clamp(side * 0.7, -Math.toRadians(20), Math.toRadians(20)) * (1 - low),
                5 / q,
                dt);
        height.to(
                KinematicRig.lerp(
                        high - 1.2 * s * lame.x, lieHigh + MammothBed.SINK * s * (1 - sunkIn), low),
                (sleep || slept > 0 ? 2.5 : 6) / q,
                dt);
        bob.to(v > 0.3 * q && mode == Mode.STAND ? 1 : 0, 4 / q, dt);
        double breath = Math.sin(t * 1.1 / q) * (0.12 + 0.1 * stir) * s;
        double walkBob = bob.x * n("bob", 0.35) * q * Math.cos(4 * Math.PI * phase),
                sway = bob.x * 0.025 * Math.sin(2 * Math.PI * phase);
        double gm;
        if (phys.airborne || phys.tipping) {
            gm = pos.y - high;
            level.set(gm);
        } else {
            if (Math.abs(level.x - (gf + gb) / 2) > 6 * s) level.set((gf + gb) / 2);
            level.to((gf + gb) / 2, 5 / q, dt);
            gm = level.x;
            pos.y = Math.max(gm + high, Math.min(phys.bellyFloorY, gm + high + 0.8 * s));
        }
        if (!asleep() && !dying && mode == Mode.STAND) {
            boolean wasAir = phys.airborne;
            Limb[] larr = {legs[0].limb, legs[1].limb, legs[2].limb, legs[3].limb};
            double drop =
                    phys.step(
                            dt,
                            s,
                            pos,
                            heading,
                            high,
                            high * 0.42,
                            6.5 * s,
                            9.0 * s,
                            larr,
                            3,
                            2.2 * s,
                            world,
                            rock);
            if (wasAir && !phys.airborne) {
                level.set(pos.y - high);
                for (Leg l : legs)
                    if (l.alive()) {
                        Vector3d h = homeAt(l);
                        l.limb.at.set(h);
                        l.limb.swinging = false;
                        l.limb.contact = true;
                        l.lifted = false;
                    }
                if (drop > 4.0) {
                    onFell.run();
                    onGroundImpact.accept(drop, new Vector3d(pos.x, pos.y - high, pos.z));
                }
            }
            gm = pos.y - high;
            if (phys.airborne || phys.tipping) level.set(gm);
        }
        MammothStrike a = act;
        double ap = a == null ? 0 : a.pitch,
                ay = a == null ? 0 : a.yaw,
                ar = a == null ? 0 : a.roll;
        double bodyPitch =
                -pitch.x
                        + Math.toRadians(MammothBed.POSE.get("body")[0]) * low
                        + lameP * lame.x
                        + phys.tipPitch;
        if (!phys.airborne)
            bodyPitch = KinematicRig.clamp(bodyPitch, -Math.toRadians(40), Math.toRadians(40));
        root.rot
                .rotationY(heading + learn.yaw + reflex.yaw + ay)
                .rotateX(bodyPitch + learn.pitch + reflex.pitch)
                .rotateZ(
                        roll.x
                                + sway
                                + lameR * lame.x
                                + learn.roll
                                + reflex.roll
                                + ar
                                + phys.tipRoll);
        Vector3d lf = leftOf(), ah = ahead();
        root.pos
                .set(
                        pos.x,
                        gm
                                + height.x
                                + walkBob * (1 - low)
                                + breath
                                + learn.up
                                + reflex.up
                                + (a == null ? 0 : a.up),
                        pos.z)
                .add(new Vector3d(lf).mul(learn.side + (a == null ? 0 : a.aside)))
                .add(new Vector3d(ah).mul(a == null ? 0 : a.ahead));
        if (ap > 1e-4) {
            Vector3d hip = new Vector3d(0, legs[2].home.y + high * 0.95, -zb),
                    hw = root.rot.transform(new Vector3d(hip)).add(root.pos);
            root.rot.rotateX(-ap);
            root.pos.set(hw).sub(root.rot.transform(new Vector3d(hip)));
        } else if (ap < -1e-4) root.rot.rotateX(-ap);
        if (!phys.airborne && low < 0.01 && ap < 0.05) {
            double dropNeed = 0;
            for (Leg l : legs) {
                if (!l.alive() || l.lifted || l.limb.swinging) continue;
                Limb b = l.limb;
                double liveG = top(b.at.x, b.at.z);
                if (!Double.isNaN(liveG)
                        && liveG < b.at.y - 0.04
                        && b.at.y - liveG <= Math.max(8.5, 9.0 * s)) {
                    b.at.y = KinematicRig.lerp(b.at.y, liveG, 1 - Math.exp(-18 * dt));
                }
                Vector3d hw = root.rot.transform(new Vector3d(l.upper.offset)).add(root.pos);
                double horiz = Math.hypot(b.at.x - hw.x, b.at.z - hw.z);
                double maxR = 0.975 * b.len;
                if (horiz < maxR) {
                    double maxHipY = b.at.y + Math.sqrt(maxR * maxR - horiz * horiz);
                    if (hw.y > maxHipY) dropNeed = Math.max(dropNeed, hw.y - maxHipY);
                }
            }
            if (dropNeed > 0) root.pos.y -= Math.min(dropNeed, 2.5 * s);
        }
        double lift = a == null ? 0 : a.front;
        for (Leg l : legs) {
            if (!l.alive()) {
                if (l.upper.alive()) {
                    l.upper.local.slerp(
                            new Quaterniond(l.sleepU).slerp(new Quaterniond(), 0.4),
                            1 - Math.exp(-3 * dt / q));
                    l.upper.follow();
                }
                continue;
            }
            Limb b = l.limb;
            Vector3d hipW = root.rot.transform(new Vector3d(l.upper.offset)).add(root.pos);
            if (l.front && lift > 0.01 && !b.swinging) {
                if (!l.lifted) {
                    l.lifted = true;
                    l.keep.set(b.at);
                }
                Vector3d tuck =
                        root.rot
                                .transform(
                                        new Vector3d(0.2 * s * l.side, -0.5 * b.len, 0.35 * b.len))
                                .add(hipW);
                b.at.set(l.keep).lerp(tuck, KinematicRig.ease(lift));
            } else if (l.lifted) {
                l.lifted = false;
                Vector3d h = homeAt(l);
                h.add(ahead().mul(1.5 * s));
                b.at.set(h);
                onFootLanded.accept(b, 1.0);
                if (a != null) a.landed(h);
            }
            if (!b.swinging && !l.lifted && !phys.airborne) {
                double liveG = top(b.at.x, b.at.z);
                if (!Double.isNaN(liveG)
                        && liveG < b.at.y - 0.04
                        && b.at.y - liveG <= Math.max(8.5, 9.0 * s)) {
                    b.at.y = KinematicRig.lerp(b.at.y, liveG, 1 - Math.exp(-18 * dt));
                }
            }
            Vector3d target = b.swinging ? b.goal : b.at;
            double ox = target.x, oy = target.y, oz = target.z;
            double maxFootY = hipW.y - (b.swinging ? 0.30 : l.lifted ? 0.34 : 0.45) * b.len;
            if (target.y > maxFootY) target.y = maxFootY;
            double dist = target.distance(hipW);
            double maxReach = (b.swinging || l.lifted ? 0.96 : 0.995) * b.len;
            if (dist > maxReach) target.sub(hipW).normalize(maxReach).add(hipW);
            b.solve(root.rot, l.side * -0.15, dt);
            target.set(ox, oy, oz);
            if (low > 0.001) {
                l.upper.local.slerp(l.sleepU, low);
                l.upper.follow();
                l.lower.local.slerp(l.sleepL, low);
                l.lower.follow();
                if (b.end != null) {
                    b.end.local.slerp(new Quaterniond(), low);
                    b.end.follow();
                }
            }
        }
        if (time > nextLook) {
            nextLook = time + (2 + 4 * rng.nextDouble()) * q;
            lookYaw = (rng.nextDouble() - 0.5) * 0.5;
            lookPitch = (rng.nextDouble() - 0.3) * 0.2;
        }
        double wy = lookYaw, wp = lookPitch;
        if (hasLook) {
            Vector3d in = frame(look);
            wy = KinematicRig.clamp(Math.atan2(in.x, in.z), -0.55, 0.55);
            wp =
                    KinematicRig.clamp(
                            -Math.atan2(in.y - 6 * s, Math.max(4 * s, Math.hypot(in.x, in.z))),
                            -0.35,
                            0.45);
        }
        if (a != null) {
            wy = KinematicRig.lerp(wy, a.headYaw, a.weight);
            wp = KinematicRig.lerp(wp, a.headPitch, a.weight);
        }
        headYaw.to(wy + reflex.headYaw, 3 / q, dt);
        headPitch.to(wp + reflex.headPitch, 3 / q, dt);
        if (head.alive()) {
            head.local
                    .rotationYXZ(headYaw.x * (1 - low), (headPitch.x - tuskLift.x) * (1 - low), 0)
                    .slerp(sleepPose.get("head"), low);
            head.follow();
        }
        for (Bone b : new Bone[] {tuskL, tuskR})
            if (b.alive()) {
                b.local.identity().slerp(sleepPose.get(b == tuskL ? "tusk_l" : "tusk_r"), low);
                b.follow();
            }
        boolean wadingWater =
                rock != null
                        && (rock.wet(
                                        (int) Math.floor(pos.x),
                                        (int) Math.floor(pos.y - high + 1.5),
                                        (int) Math.floor(pos.z))
                                || rock.wet(
                                        (int) Math.floor(pos.x),
                                        (int) Math.floor(pos.y - high + 3.5),
                                        (int) Math.floor(pos.z)));
        if (head.alive()
                && !asleep()
                && low < 0.15
                && !wadingWater
                && (a == null || !a.ploughs())) {
            head.local.rotationYXZ(headYaw.x * (1 - low), headPitch.x * (1 - low), 0);
            head.follow();
            double needLift = 0.0;
            Vector3d probe = new Vector3d();
            for (int sideSign : new int[] {1, -1}) {
                Bone tb = sideSign > 0 ? tuskL : tuskR;
                if (!tb.alive()) continue;
                tb.local.identity();
                tb.follow();
                Vector3d tipOff = sideSign > 0 ? tuskTipL : tuskTipR;
                for (double frac : new double[] {0.38, 0.68, 1.0}) {
                    double bellyDip = frac < 0.9 ? -2.2 * s : 0.0;
                    tb.rot
                            .transform(
                                    probe.set(
                                            tipOff.x * frac,
                                            tipOff.y * frac + bellyDip,
                                            tipOff.z * frac))
                            .add(tb.pos);
                    double gy = top(probe.x, probe.z);
                    if (!Double.isNaN(gy)) {
                        double minClearY = gy + 0.65 * s;
                        if (probe.y < minClearY) {
                            double arm =
                                    Math.max(
                                            4.5 * s,
                                            Math.hypot(probe.x - head.pos.x, probe.z - head.pos.z));
                            needLift =
                                    Math.max(
                                            needLift,
                                            Math.min(
                                                    0.62,
                                                    Math.atan2(minClearY - probe.y, arm) * 1.15));
                        }
                    }
                }
            }
            tuskLift.to(needLift, (needLift >= tuskLift.x ? 18.0 : 4.0) / q, dt);
            head.local
                    .rotationYXZ(headYaw.x * (1 - low), (headPitch.x - tuskLift.x) * (1 - low), 0)
                    .slerp(sleepPose.get("head"), low);
            head.follow();
            for (Bone b : new Bone[] {tuskL, tuskR})
                if (b.alive()) {
                    b.local.identity().slerp(sleepPose.get(b == tuskL ? "tusk_l" : "tusk_r"), low);
                    b.follow();
                }
        } else {
            tuskLift.to(0.0, 4.0 / q, dt);
        }
        double sw = 0.045 * Math.sin(0.9 * t / q) + 0.03 * Math.sin(2.3 * t / q + 1), k0 = 0;
        double runCarry =
                KinematicRig.clamp(
                                (v - n("walk", 5) * q)
                                        / Math.max(1.0, n("run", 13) * q - n("walk", 5) * q),
                                0,
                                1)
                        * 0.85;
        double effCurl = Math.max(0.28, Math.max(curlUp.x, runCarry));
        double wallTuck = KinematicRig.clamp((effCurl - 0.35) / 0.85, 0, 1);
        for (int i = 0; i < trunk.length; i++) {
            Bone b = trunk[i];
            if (!b.alive()) continue;
            double baseDeg =
                    (i == 0 ? 48 : 52) * Math.min(effCurl, 0.35) + (i == 0 ? 78 : 74) * wallTuck;
            double curl =
                    Math.toRadians(8 + 14 * i) * (0.55 + 0.45 * Math.sin(0.8 * t / q + i * 1.1))
                            + (a == null ? 0 : a.trunk[i]) * (a == null ? 0 : a.weight)
                            + Math.toRadians(baseDeg) * (1 - low);
            Quaterniond r = new Quaterniond();
            if (i > 0 && a != null) curl *= 1 - 0.85 * KinematicRig.clamp(a.trunkAim, 0, 1);
            if (i == 1 && a != null) r.rotationZ(a.trunkSide * a.weight * (1 - 0.6 * k0));
            if (i == 0) {
                double wt = a == null ? 0 : a.weight, sd = a == null ? 0 : a.trunkSide * wt;
                k0 = Math.sin(KinematicRig.clamp(curl, 0, Math.PI / 2));
                r.rotationY(sw * (1 - wt) + 0.6 * sd * k0);
                if (a != null && a.trunkAim > 0.001) {
                    Vector3d
                            d =
                                    head.rot
                                            .transformInverse(new Vector3d(a.reachFor()).sub(b.pos))
                                            .normalize(),
                            rest = new Vector3d(trunkRest[0]).normalize();
                    r.slerp(
                            new Quaterniond().rotationTo(rest, d),
                            KinematicRig.clamp(a.trunkAim, 0, 1));
                }
            }
            r.rotateX(-curl);
            b.local.set(r).slerp(sleepPose.get(MammothShape.TRUNK[i]), low);
            b.follow();
        }
        if (trunk[trunk.length - 1].alive()) {
            Vector3d tip = trunkTip();
            double baseGround = pos.y - high;
            double tipG = top(tip.x, tip.z);
            double fwdX = Math.sin(yaw()), fwdZ = Math.cos(yaw());
            double wallTop = baseGround;
            if (!Double.isNaN(tipG))
                wallTop = Math.max(wallTop, Math.min(tipG, baseGround + 18.0 * s));
            if (rock != null) {
                int by0 = (int) Math.ceil(baseGround + 2.0 * s),
                        by1 = (int) Math.ceil(baseGround + 17.0 * s);
                for (double distAhead :
                        new double[] {
                            2.0 * s, 4.5 * s, 7.5 * s, 11.5 * s, 16.5 * s, 22.5 * s, 29.0 * s
                        }) {
                    int bx = (int) Math.floor(head.pos.x + fwdX * distAhead),
                            bz = (int) Math.floor(head.pos.z + fwdZ * distAhead);
                    for (int by = by1; by >= by0; by--) {
                        if (rock.obstacle(bx, by, bz)) {
                            wallTop = Math.max(wallTop, by + 1.0);
                            break;
                        }
                    }
                }
            }
            double need =
                    wallTop > baseGround + 2.5 * s
                            ? KinematicRig.clamp((wallTop - baseGround) / (8.0 * s), 1.12, 1.35)
                            : (!Double.isNaN(tipG)
                                    ? KinematicRig.clamp(
                                            (tipG + 2.6 * s - tip.y) / (5.0 * s), 0.0, 0.72)
                                    : 0.0);
            curlUp.to(KinematicRig.clamp(need, 0, 1.35), (need >= curlUp.x ? 20.0 : 1.6) / q, dt);
        }
    }

    @SuppressWarnings("unchecked")
    Set<Long>[] cells() {
        Set<Long> all = new HashSet<>(), face = new HashSet<>(), clear = new HashSet<>();
        Vector3d p = new Vector3d();
        for (TitanShape.Part q : g.parts) {
            Bone b = bones.get(q.name);
            if (b == null || !b.alive()) continue;
            TitanShape.V j = g.joint(q);
            for (long k : q.blocks.keySet()) {
                b.rot.transform(
                                p.set(
                                        TitanShape.kx(k) + 0.5 - j.x(),
                                        TitanShape.ky(k) + 0.5 - j.y(),
                                        TitanShape.kz(k) + 0.5 - j.z()))
                        .add(b.pos);
                long w =
                        TitanShape.key(
                                (int) Math.floor(p.x),
                                (int) Math.floor(p.y),
                                (int) Math.floor(p.z));
                all.add(w);
                if (q.name.equals("head")) face.add(w);
                if (q.name.startsWith("tusk")) clear.add(w);
            }
        }
        return new Set[] {all, face, clear};
    }
}
