package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.CrabLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.CrabStrike;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.CrabShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.RockSurfaceSampler;

import org.joml.Matrix3d;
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

public final class ScuttlerBody extends TitanBody {
    enum Mode {
        CRAWL,
        FALL,
        LIE
    }

    private static final Map<String, Map<String, Double>> N = new HashMap<>();
    private static final Map<String, String[]> LOOT = new HashMap<>();

    public static void load() {
        for (String id : new String[] {"crab", "wreck"}) {
            Map<String, Double> m = new HashMap<>();
            try (InputStream in =
                    ScuttlerBody.class.getResourceAsStream("/titans/moves/" + id + ".json")) {
                JsonObject
                        all =
                                JsonParser.parseReader(
                                                new InputStreamReader(in, StandardCharsets.UTF_8))
                                        .getAsJsonObject(),
                        o = all.getAsJsonObject("scuttle");
                for (Map.Entry<String, JsonElement> e : o.entrySet())
                    if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                        m.put(e.getKey(), MoveLibrary.num(e.getValue()));
                JsonObject l = all.getAsJsonObject("loot");
                if (l != null)
                    LOOT.put(
                            id,
                            new String[] {
                                l.get("block").getAsString(), l.get("droplist").getAsString()
                            });
            } catch (Exception e) {
                TitanEngine.log(
                        "moves/"
                                + id
                                + ".json: no numbers for its walk ("
                                + e
                                + "); using built-in ones");
            }
            N.put(id, m);
        }
    }

    private final Map<String, Double> nums;

    double n(String key, double d) {
        return nums.getOrDefault(key, d);
    }

    private final class Leg {
        final int pair, side, set;
        final Bone upper, lower;
        final Limb limb;
        final Member member;
        final Vector3d a, b, hinge, home;
        final double l1, l2, later;
        final Vector3d at = new Vector3d(), face = new Vector3d(0, 1, 0);
        final Vector3d from = new Vector3d(),
                to = new Vector3d(),
                aim = new Vector3d(),
                face0 = new Vector3d(),
                face1 = new Vector3d(0, 1, 0);
        final Vector3d bend = new Vector3d();
        double t, takes, lift, wait, stretch;
        boolean set2, swings, holds, own;
        final Vector3d fold = new Vector3d();
        final double folds;
        boolean got;
        final Spring ox = new Spring(), oy = new Spring(), oz = new Spring();
        int round = Integer.MIN_VALUE;

        Leg(int pair, int side, CrabShape g, Function<String, Bone> bone) {
            this.pair = pair;
            this.side = side;
            set = (pair + (side > 0 ? 0 : 1)) % 2;
            String n = CrabShape.leg(pair, side);
            upper = bone.apply(n + "_upper");
            lower = bone.apply(n + "_lower");
            TitanShape.V[] p = g.bent(n);
            TitanShape.V m = g.middle();
            a = v(p[1].sub(p[0]));
            b = v(p[2].sub(p[1]));
            l1 = a.length();
            l2 = b.length();
            Vector3d d = new Vector3d(a).add(b).normalize(), up = new Vector3d(0, 1, 0);
            hinge = up.sub(new Vector3d(d).mul(up.dot(d))).cross(d).normalize();
            home = v(p[2].sub(m));
            Vector3d hipB = v(p[0].sub(m));
            folds = pair == 0 ? -1 : 1;
            fold.set(hipB.x + folds * 0.15 * a.length(), hipB.y - 0.8 * a.length(), hipB.z * 0.8);
            later = 0.5 * set + 0.06 * (side > 0 ? pair : PAIRS - 1 - pair);
            limb = new Limb(upper, lower, null, new Vector3d(b), 0, -1.2 * s, 1.2 * s, 1.2 * s);
            limb.support = true;
            member =
                    new Member(
                            g.limb(pair, side), new Bone[] {upper, lower}, limb, side, true, false);
        }

        boolean alive() {
            return lower.alive();
        }

        double u() {
            return takes <= 0 ? 1 : Math.min(1, t / takes);
        }
    }

    private static final class Claw {
        final int side;
        final Bone arm, claw, pincer;
        final Member member;
        final Spring raise = new Spring(),
                out = new Spring(),
                down = new Spring(),
                open = new Spring(),
                swing = new Spring();
        double aim;
        final Vector3d lastAim = new Vector3d();

        Claw(int side, Function<String, Bone> bone) {
            this.side = side;
            String sd = side > 0 ? "l" : "r";
            arm = bone.apply("arm_" + sd);
            claw = bone.apply("claw_" + sd);
            pincer = bone.apply("pincer_" + sd);
            member =
                    new Member(
                            (side > 0 ? "left" : "right") + " claw",
                            new Bone[] {arm, claw, pincer},
                            null,
                            side,
                            false,
                            true);
        }
    }

    private static final int PAIRS = CrabShape.PAIRS;

    private static Vector3d v(TitanShape.V p) {
        return new Vector3d(p.x(), p.y(), p.z());
    }

    public final boolean ship;
    private final double listing;
    private final double s, q, high, low, tall;
    private final Quaterniond[] sleepArm = new Quaterniond[2], sleepClaw = new Quaterniond[2];
    private final Vector3d[] tipRest = new Vector3d[2],
            fixRest = new Vector3d[2],
            pinRest = new Vector3d[2];
    @Nullable CrabStrike act;
    private final Leg[] legs = new Leg[2 * PAIRS];
    private final Claw[] claws = new Claw[2];
    private final Bone[] eyes;
    private final Bone[] ports;
    private final int[] portSide;
    private final double[] portOpen = new double[8];
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs = new ArrayList<>();
    private final Random rng;
    @Nullable private RockSurfaceSampler rocks;

    private Mode mode = Mode.CRAWL;
    public final Vector3d pos = new Vector3d();
    private final Vector3d up = new Vector3d(0, 1, 0),
            ahead = new Vector3d(0, 0, 1),
            was = new Vector3d(),
            moves = new Vector3d(),
            falls = new Vector3d();
    private final Quaterniond body = new Quaterniond();
    private double time, v, spin, phase, heading, lead = 1;
    private final Spring pace = new Spring(),
            tucked = new Spring(),
            reared = new Spring(),
            squash = new Spring(),
            lean = new Spring(),
            list = new Spring(),
            bob = new Spring(),
            sunk = new Spring();

    @Nullable private PathTrail trail;
    private List<Vector3d> way = List.of();
    private int on;
    private double next, stuckFor, gone, tried;
    private final Vector3d planned = new Vector3d(1e9, 0, 0), mark = new Vector3d();
    private boolean runs;
    private double burst;
    private double doing, clinging, picks, nextPick = 2;
    private int picker = 1;
    boolean rests, rears;
    boolean creeps, freezes;
    public double noWay = -99;
    private boolean sleep;
    private double slept, stir;

    double clock() {
        return time;
    }

    public ScuttlerBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "body");
        CrabShape g = (CrabShape) shape;
        hull = g.ship ? g : null;
        ship = g.ship;
        nums = N.getOrDefault(g.kind.id(), Map.of());
        listing = ship ? g.lists * Math.toRadians(n("list", 14)) : 0;
        s = scale;
        q = Math.sqrt(s);
        high = g.middle().y();
        low = high - g.belly() + 0.3;
        for (int i = 0; i < PAIRS; i++)
            for (int d = 0; d < 2; d++) {
                Leg l = new Leg(i, d == 0 ? 1 : -1, g, bone);
                legs[2 * i + d] = l;
                members.add(l.member);
                limbs.add(l.limb);
            }
        for (int d = 0; d < 2; d++) {
            claws[d] = new Claw(d == 0 ? 1 : -1, bone);
            members.add(claws[d].member);
        }
        double t0 = 1e9;
        for (Leg l : legs) {
            TitanShape.V[] p = g.bent(CrabShape.leg(l.pair, l.side));
            TitanShape.V m = g.middle();
            double hx = p[0].x() - m.x(),
                    hz = p[0].z() - m.z(),
                    k = n("sleepFeet", 0.1),
                    dh = Math.hypot(hx - k * l.home.x, hz - k * l.home.z);
            t0 =
                    Math.min(
                            t0,
                            Math.sqrt(Math.max(0, Math.pow(0.86 * (l.l1 + l.l2), 2) - dh * dh))
                                    + p[0].y()
                                    - m.y());
        }
        tall = ship ? (g.middle().y() - g.belly()) - n("sink", 1.2) * s : Math.max(high, t0);
        for (int d = 0; d < 2; d++) {
            TitanShape.V[] a = g.arm(d == 0 ? "l" : "r");
            double sd = d == 0 ? 1 : -1;
            Vector3d ua = v(a[1].sub(a[0])).normalize(),
                    tipM = v(a[3]).add(v(a[4])).mul(0.5).sub(v(a[1])),
                    pa = new Vector3d(tipM.x, 0, tipM.z).normalize();
            tipRest[d] = tipM;
            fixRest[d] = v(a[3].sub(a[1]));
            pinRest[d] = v(a[4].sub(a[2]));
            sleepArm[d] =
                    new Quaterniond()
                            .rotateTo(
                                    ua,
                                    ship
                                            ? new Vector3d(sd * 0.3, -0.55, -0.78).normalize()
                                            : new Vector3d(sd * 0.1, -0.95, 0.3).normalize());
            Vector3d want =
                    ship
                            ? new Vector3d(-sd * 0.97, 0, 0.2).normalize()
                            : new Vector3d(sd * 0.62, 0, 0.78).normalize();
            sleepClaw[d] =
                    new Quaterniond(sleepArm[d])
                            .conjugate()
                            .mul(
                                    new Quaterniond()
                                            .rotationY(
                                                    Math.atan2(
                                                            pa.z * want.x - pa.x * want.z,
                                                            pa.x * want.x + pa.z * want.z)));
        }
        eyes = new Bone[] {bone.apply("eye_l"), bone.apply("eye_r")};
        ports = new Bone[ship ? g.gunCount() : 0];
        portSide = new int[ports.length];
        for (int i = 0; i < ports.length; i++) {
            ports[i] = bone.apply("port_" + i);
            portSide[i] = (int) g.guns().get(i)[3];
        }
        for (int d = 0; d < 2; d++)
            members.add(
                    new Member(
                            (d == 0 ? "left" : "right") + " eye",
                            new Bone[] {eyes[d]},
                            null,
                            d == 0 ? 1 : -1,
                            false,
                            false));
        rng = new Random(seed * 37 + 9);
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
        return root.rot.transform(new Vector3d(0, 6 * s, 13 * s)).add(root.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, -3 * s, 0)).add(root.pos);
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
        return 30;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double follows() {
        return 14 + 18 * s;
    }

    @Override
    public double followSlack() {
        return 6;
    }

    @Override
    public double sees() {
        return 220;
    }

    @Override
    public boolean aloft() {
        return up.y < 0.6 && mode == Mode.CRAWL;
    }

    @Override
    public boolean hollow() {
        return true;
    }

    @Override
    public double hears() {
        return alive() < 4 ? 1.5 : 3;
    }

    @Override
    public double off(Vector3d at) {
        return at.distance(pos);
    }

    @Override
    public double effort() {
        return v / (9 * q);
    }

    @Override
    public boolean ready() {
        return started
                && mode == Mode.CRAWL
                && still()
                && !rears
                && slept == 0
                && !sleep
                && act == null;
    }

    @Override
    public boolean standing() {
        return ready();
    }

    @Override
    public boolean upright() {
        return mode == Mode.CRAWL;
    }

    @Override
    public boolean lying() {
        return mode == Mode.LIE;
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
        return mode == Mode.CRAWL || mode == Mode.LIE ? limbs : List.of();
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return true;
    }

    @Override
    public Fall falls(Member lost) {
        return new Fall(
                false,
                false,
                alive() < least()
                        ? "cannot hold on any more"
                        : "shifts its weight to the other legs");
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (dying) return "it is dying";
        if (sleep || slept > 0) return "it is asleep";
        if (mode == Mode.FALL) return "it is falling";
        if (mode == Mode.LIE
                && !m.name.equals("pinch")
                && !m.name.equals("snap")
                && !m.name.equals("shake")) return "it cannot stand any more";
        if (!ship
                && (m.name.equals("broadside") || m.name.equals("ram") || m.name.equals("hunker")))
            return "it has no such move";
        return switch (m.name) {
            case "pinch" ->
                    pincer(1) && claw(1) || pincer(-1) && claw(-1) ? null : "it has no pincer left";
            case "snap", "sweep" -> claw(1) || claw(-1) ? null : "it has no claws left";
            case "threat" -> claw(1) && claw(-1) ? null : "it has not both claws";
            case "shake" -> null;
            case "broadside" -> {
                int n = 0;
                for (int i = 0; i < ports.length; i++) if (portSide[i] > 0) n++;
                yield n > 0 ? null : "it has no guns on that side";
            }
            case "ram" -> alive() >= 5 ? null : "it has not legs enough to run";
            case "hunker" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        calm();
        return act = new CrabStrike(this, m, at);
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
    public double comes() {
        return 16;
    }

    @Override
    public boolean hunts() {
        return true;
    }

    @Override
    public String lurking() {
        return "";
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new CrabLife(mind, this, around, seed);
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!started
                || rocks == null
                || act != null
                || cannot(m) != null
                || learn.stumbling()
                || rocks.blind) return false;
        if (m.name.equals("shake")) return true;
        if (m.name.equals("ram") || m.name.equals("hunker")) {
            Vector3d in = frame(at);
            double flat = Math.hypot(in.x, in.z) / s;
            return v < 6 * q
                    && up.y > 0.7
                    && flat > m.near
                    && flat < m.far
                    && Math.abs(in.y) < 12 * s
                    && (m.name.equals("hunker")
                            || !between(
                                    new Vector3d(up).mul(0.6 * high).add(pos),
                                    new Vector3d(at).add(0, 1.2, 0)));
        }
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                chest = new Vector3d(then).add(0, 1.2, 0),
                in = frame(then),
                eye = new Vector3d(up).mul(0.6 * high).add(pos);
        double flat = Math.hypot(in.x, in.z) / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        boolean before =
                off < m.angle
                        && flat > m.near
                        && flat < m.far
                        && in.y > -1.4 * high - 6 * s
                        && in.y < 10 * s;
        return v < 6 * q && up.y > 0.5 && before && !between(eye, chest);
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d in = frame(at);
        double d = Math.hypot(in.x, in.z) / s;
        return switch (m.name) {
            case "pinch" -> d < 30 ? 1.4 : 0.6;
            case "sweep" -> d < 26 ? 1.2 : 0.5;
            case "threat" -> d > 25 ? 1 : 0.2;
            case "broadside" -> d > 24 ? 1.6 : 0.4;
            case "ram" -> d > 22 ? 1.3 : 0.5;
            case "hunker" -> unhurtFor() < 4 ? 2.5 : 0.2;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return 10;
    }

    public boolean claw(int side) {
        Claw c = claws[side > 0 ? 0 : 1];
        return c.arm.alive() && c.claw.alive();
    }

    public boolean pincer(int side) {
        return claw(side) && claws[side > 0 ? 0 : 1].pincer.alive();
    }

    public Vector3d wrist(int side) {
        return new Vector3d(claws[side > 0 ? 0 : 1].claw.pos);
    }

    public Vector3d clawTip(int side) {
        int i = side > 0 ? 0 : 1;
        Bone b = claws[i].claw;
        return b.rot.transform(new Vector3d(tipRest[i])).add(b.pos);
    }

    public Vector3d between(int side) {
        int i = side > 0 ? 0 : 1;
        Bone b = claws[i].claw, p = claws[i].pincer;
        Vector3d f = b.rot.transform(new Vector3d(fixRest[i])).add(b.pos);
        return p.alive() ? f.add(p.rot.transform(new Vector3d(pinRest[i])).add(p.pos)).mul(0.5) : f;
    }

    public Vector3d frame(Vector3d p) {
        return body.transformInverse(new Vector3d(p).sub(pos));
    }

    public double leftness(Vector3d p) {
        return frame(p).x;
    }

    public Vector3d ahead() {
        return new Vector3d(ahead);
    }

    public Vector3d leftOf() {
        return new Vector3d(up).cross(ahead).normalize();
    }

    @Override
    public String posture() {
        return switch (mode) {
            case FALL -> dying ? "dying" : "falling";
            case LIE ->
                    dying
                            ? (ship ? "dead on its keel" : "dead on its stem")
                            : v > 0.5 ? "dragging itself" : "lying";
            default ->
                    sleep
                            ? slept < 1
                                    ? (ship
                                            ? "settles into a wreck"
                                            : "settles into a mushroom rock")
                                    : ship
                                            ? "asleep: a wreck on the sea floor"
                                            : "asleep: a mushroom rock among the others"
                            : slept > 0
                                    ? (ship
                                            ? "wakes and rises out of the sand on its legs"
                                            : "wakes and comes down on its legs")
                                    : rests
                                            ? (ship
                                                    ? "drawn in under its hull"
                                                    : "drawn in under its cap")
                                            : rears
                                                    ? "raises its claws"
                                                    : v > 0.5
                                                            ? (ship
                                                                    ? "goes bow first"
                                                                    : lead > 0
                                                                            ? "goes left side first"
                                                                            : "goes right side"
                                                                                    + " first")
                                                            : "stands";
        };
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of 6 legs on rock, on the %s, %s",
                posture(), v, holding(), side(), learn.status());
    }

    String side() {
        return up.y > 0.6 ? "floor" : up.y < -0.6 ? "roof" : "wall";
    }

    Vector3d up() {
        return new Vector3d(up);
    }

    Mode mode() {
        return mode;
    }

    boolean still() {
        return v < 0.3 && !anySwing() && trail == null;
    }

    private boolean anySwing() {
        for (Leg l : legs) if (l.alive() && l.swings) return true;
        return false;
    }

    private int holding() {
        int n = 0;
        for (Leg l : legs) if (l.alive() && (l.holds || l.swings)) n++;
        return n;
    }

    private int alive() {
        int n = 0;
        for (Leg l : legs) if (l.alive()) n++;
        return n;
    }

    private int least() {
        return up.y > 0.4 ? 0 : up.y < -0.5 ? 6 : 4;
    }

    double[][] feet() {
        double[][] o = new double[legs.length][];
        for (int i = 0; i < o.length; i++) {
            Leg l = legs[i];
            o[i] =
                    new double[] {
                        l.alive() && l.holds ? tip(i).distance(l.at) : 0,
                        l.stretch,
                        l.alive() && l.holds ? 1 : 0
                    };
        }
        return o;
    }

    Vector3d tip(int i) {
        Leg l = legs[i];
        return l.lower.rot.transform(new Vector3d(l.b)).add(l.lower.pos);
    }

    double lead() {
        return lead;
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        if (Double.isNaN(y)) {
            y = pos.y - high;
            if (rocks != null) {
                Vector3d at = new Vector3d(),
                        f = new Vector3d(),
                        from = new Vector3d(x, pos.y + 40 * Math.max(1, s), z);
                if (!rocks.solid(from)
                        && rocks.meets(
                                from, new Vector3d(x, from.y - 90 * Math.max(1, s), z), at, f))
                    y = at.y;
            }
        }
        boolean moved = !hasGoal || goal.distance(x, y, z) > 0.01;
        super.makesFor(x, y, z, keep, extra);
        if (moved) {
            rests = rears = false;
            if (planned.distance(goal) > Math.max(3, 5 * s)) {
                next = Math.min(next, 0);
                tried = 0;
            }
        }
    }

    @Override
    public void turnsTo(Vector3d a) {
        look.set(a).add(0, 1.4, 0);
        hasLook = true;
    }

    @Override
    public void warnsFrom(Vector3d a) {
        halt();
        calm();
        threatens(2.4 * q);
    }

    @Override
    public void eases() {
        if (rears) calm();
    }

    @Override
    double beside(double x, double y, double z) {
        return Double.NaN;
    }

    @Override
    public void halt() {
        super.halt();
        creeps = freezes = false;
        trail = null;
        way = List.of();
        planned.set(1e9, 0, 0);
    }

    @Override
    public void recover(boolean again) {
        super.recover(again);
        if (again) halt();
    }

    public void calm() {
        rests = rears = false;
    }

    void threatens(double seconds) {
        rests = false;
        rears = true;
        doing = seconds;
    }

    @Override
    public String cues() {
        return "rest, threat, pick, fall, run, left, right";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        sprint = false;
        switch (what) {
            case "rest":
                halt();
                calm();
                rests = true;
                return ship
                        ? "draws its legs in under its hull and keeps still"
                        : "draws its legs in under its cap and keeps still";
            case "threat":
                halt();
                calm();
                rears = true;
                doing = 6 * q;
                if (by != null) {
                    hasLook = true;
                    look.set(by);
                }
                return "raises both claws";
            case "pick":
                halt();
                calm();
                nextPick = 0;
                picks = 8 * q;
                return "picks at the ground with its claws";
            case "fall":
                if (up.y > 0.4) return "stands on the floor already";
                halt();
                calm();
                lets("lets go");
                return "lets go and drops";
            case "run":
                sprint = true;
                calm();
                if (!hasGoal) {
                    Vector3d p = somewhere(rng, 60);
                    if (p != null) {
                        go(p.x, p.y, p.z, 0, 0);
                        sprint = true;
                    }
                }
                return "runs";
            case "left":
            case "right":
                {
                    halt();
                    calm();
                    Vector3d d =
                            new Vector3d(up)
                                    .cross(ahead)
                                    .normalize()
                                    .mul((what.equals("left") ? 1 : -1) * 60 * s)
                                    .add(pos);
                    go(d.x, Double.NaN, d.z, 0, 0);
                    return "goes " + what + " side first to " + TitanEngine.formatVector(d);
                }
            default:
                return null;
        }
    }

    @Nullable
    Vector3d somewhere(Random r, double far) {
        if (rocks == null) return null;
        Vector3d best = null, at = new Vector3d(), f = new Vector3d();
        double worth = -1e9;
        for (int i = 0; i < 18; i++) {
            Vector3d d =
                    new Vector3d(r.nextGaussian(), r.nextGaussian() * 0.3 - 0.4, r.nextGaussian());
            if (d.lengthSquared() < 1e-6) continue;
            d.normalize(far * Math.max(0.7, s));
            if (!rocks.meets(pos, new Vector3d(pos).add(d), at, f)
                    || at.distance(pos) < 14 * s
                    || f.y < -0.5
                    || f.y < 0.4 && alive() < 4
                    || damp(at, f)) continue;
            double w =
                    r.nextDouble()
                            + 0.6 * KinematicRig.clamp(at.distance(pos) / (30 * s), 0, 1)
                            + 0.5 * f.y;
            if (w > worth) {
                worth = w;
                best = new Vector3d(at);
            }
        }
        return best;
    }

    public boolean inSea() {
        return rocks != null
                && rocks.sea(
                        (int) Math.floor(pos.x),
                        (int) Math.floor(pos.y - high + (n("deep", 4) - 1) * s),
                        (int) Math.floor(pos.z));
    }

    @Nullable
    public Vector3d seaward(double far) {
        if (rocks == null) return null;
        Vector3d at = new Vector3d(), f = new Vector3d();
        double deep = n("deep", 4) * s;
        for (double r = 10 * s; r <= far; r += 8 * s)
            for (int i = 0; i < 20; i++) {
                double a = i * Math.PI / 10 + r * 0.37;
                Vector3d top =
                        new Vector3d(
                                pos.x + Math.cos(a) * r, pos.y + 40 * s, pos.z + Math.sin(a) * r);
                if (rocks.solid(top)
                        || !rocks.meets(top, new Vector3d(top).sub(0, 90 * s, 0), at, f)
                        || f.y < 0.6) continue;
                if (rocks.sea(
                        (int) Math.floor(at.x),
                        (int) Math.floor(at.y + deep),
                        (int) Math.floor(at.z))) return new Vector3d(at);
            }
        return null;
    }

    private boolean damp(Vector3d at, Vector3d f) {
        return rocks.wet(new Vector3d(f).mul(0.6).add(at))
                || rocks.wet(new Vector3d(f).mul(0.7 * high).add(at));
    }

    boolean between(Vector3d a, Vector3d b) {
        return rocks == null || rocks.meets(a, b, new Vector3d(), new Vector3d());
    }

    @Override
    void tick(double dt, Ground ground) {
        if (rock == null) return;
        if (rocks == null) {
            rocks = new RockSurfaceSampler(rock, 20 * s, 2.1 * high);
            rocks.wades = ship;
        }
        time += dt;
        if (time - floor0 > 12) {
            floor0 = time;
            rocks.forget();
        }
        if (!started) begins();
        learn.tick(dt);
        reflex.tick(dt, 1);
        was.set(pos);
        if (dying) died += dt;
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (sleep || slept > 0) sleeps(dt);
        else if (mode == Mode.FALL) drops(dt);
        else {
            travels(dt);
            if (!dying && recoilTimer > 0) {
                double rf = recoilDtFactor(dt);
                if (recoilTimer > 0.05 && v > 0) {
                    v = 0;
                    if (pace.x > 0) pace.x = 0;
                } else {
                    v *= rf;
                    pace.x *= rf;
                }
            }
            crawls(dt);
            if (!dying) drainKnockback(dt, pos);
        }
        if (ship) drains(dt);
        double f = 1 - Math.exp(-10 * dt);
        moves.lerp(new Vector3d(pos).sub(was).div(dt), f);
        stands(dt);
        poses(dt);
    }

    private double floor0;

    private void begins() {
        body.set(root.rot);
        pos.set(root.pos);
        body.transform(up.set(0, 1, 0));
        body.transform(ahead.set(0, 0, 1));
        Vector3d out = new Vector3d();
        double near = rocks.height(rocks.feel(pos, up, out));
        if (near > 1.7 * high && rocks.feel(pos, null, out) > 0.01 && out.length() > 1e-4) {
            Vector3d n = new Vector3d(out).normalize();
            if (rocks.height(rocks.feel(pos, n, out)) < 1.5 * high) turnTo(n, 1);
        }
        mode = Mode.CRAWL;
        v = spin = 0;
        falls.zero();
        pace.set(0);
        if (sleep) {
            up.set(0, 1, 0);
            ahead.y = 0;
            if (ahead.lengthSquared() < 1e-6) ahead.set(0, 0, 1);
            ahead.normalize();
            Vector3d at = new Vector3d(), f = new Vector3d();
            if (rocks.meets(
                    new Vector3d(pos).add(0, high, 0),
                    new Vector3d(pos).sub(0, tall + 30 * s, 0),
                    at,
                    f)) pos.y = at.y + KinematicRig.lerp(high, tall, KinematicRig.ease(slept));
        }
        for (Leg l : legs) {
            l.swings = l.holds = l.own = false;
            if (l.alive()) {
                place(l, pos, up, ahead, 1, l.to, l.face1);
                if (l.holds = l.wait == 0) {
                    l.at.set(l.to);
                    l.face.set(l.face1);
                }
            }
        }
        started = true;
    }

    private void turnTo(Vector3d n, double share) {
        double c = KinematicRig.clamp(up.dot(n), -1, 1), a = Math.acos(c) * share;
        if (a < 1e-6) return;
        Vector3d x = new Vector3d(up).cross(n);
        if (x.lengthSquared() < 1e-9) x.set(new Vector3d(up).cross(ahead));
        x.normalize();
        up.rotateAxis(a, x.x, x.y, x.z).normalize();
        ahead.rotateAxis(a, x.x, x.y, x.z);
        ahead.sub(new Vector3d(up).mul(ahead.dot(up))).normalize();
    }

    private final Vector3d seat = new Vector3d(), seatOf = new Vector3d(1e9, 0, 0);
    private double close;

    private Vector3d seat() {
        if (stopAt > 0) {
            close = 1.5 * high;
            return goal;
        }
        if (seatOf.distance(goal) < 0.01) return seat;
        seatOf.set(goal);
        seat.set(goal);
        close = 1.5 * high;
        Vector3d n = new Vector3d();
        if (rocks.feel(goal, null, n) < 0.01 || n.length() < 1e-5) return seat;
        n.normalize();
        Vector3d p = new Vector3d(n).mul(high).add(goal);
        if (rocks.solid(p)
                || rocks.meets(
                        new Vector3d(n).mul(1.2).add(goal), p, new Vector3d(), new Vector3d()))
            return seat;
        close = Math.max(0.35 * high, 1.5 * rocks.cell);
        seat.set(p);
        return seat;
    }

    private void travels(double dt) {
        double want = 0;
        Vector3d dir = null;
        next -= dt;
        if (hasGoal) {
            double left = pos.distance(seat());
            boolean there =
                    left
                            < Math.max(
                                    stopAt + (moving ? 0 : slack),
                                    stopAt > 0 || close > high ? 1.25 * high : close);
            if (there) {
                if (moving || trail != null || stopAt <= 0) {
                    moving = false;
                    trail = null;
                    way = List.of();
                    if (stopAt <= 0) arrives();
                }
            } else {
                if (trail == null
                        && next <= 0
                        && (way.isEmpty() || planned.distance(goal) > Math.max(3, 6 * s))) {
                    trail =
                            new PathTrail(
                                    rocks,
                                    pos,
                                    seat(),
                                    Math.max(close > high ? close : 0.7 * close, stopAt),
                                    high,
                                    9000);
                    planned.set(goal);
                    next = 1.2;
                }
                moving = true;
            }
        } else {
            moving = false;
            trail = null;
            if (!way.isEmpty()) way = List.of();
        }
        if (trail != null) {
            trail.look(80, 170_000);
            if (trail.done) {
                way = trail.way();
                on = 0;
                gone = 0;
                mark.set(pos);
                stuckFor = 0;
                double left = trail.left();
                if (trail.arrives && way.size() < 3) {
                    way = List.of();
                    if (stopAt <= 0) arrives();
                } else if (close < high
                        && left < 1.8 * high
                        && (way.size() < 3 || left > pos.distance(seat()) - 1.5 * s)) {
                    way = List.of();
                    arrives();
                } else if (way.size() < 3
                        || left > pos.distance(seat()) - 2 * s && !trail.arrives) {
                    way = List.of();
                    if (++tried >= 3) {
                        noWay = time;
                        log.accept(
                                String.format(
                                        "finds no way nearer to %s than %.0f blocks (%d places"
                                                + " looked at)",
                                        TitanEngine.formatVector(goal), left, trail.looked()));
                        if (stopAt <= 0) arrives();
                        else next = 4;
                        tried = 0;
                    } else next = 0.8;
                }
                trail = null;
            }
        }
        if (moving && !way.isEmpty()) {
            for (int i = on; i < Math.min(way.size(), on + 7); i++)
                if (way.get(i).distance(pos) <= way.get(on).distance(pos)) on = i;
            int far = on;
            double along = 0;
            while (far + 1 < way.size()
                    && way.get(far).distance(pos) < 1.15 * high
                    && (along += way.get(far).distance(way.get(far + 1))) < 1.25 * high) far++;
            Vector3d d = new Vector3d(way.get(far)).sub(pos);
            double l = d.length(), rises = d.dot(up);
            d.sub(new Vector3d(up).mul(rises));
            if (l > 0.5 && Math.abs(rises) > 0.35 * l) {
                Vector3d rim = new Vector3d();
                if (rocks.feel(way.get(far), null, rim) > 0.01 && rim.length() > 1e-5) {
                    rim.normalize();
                    rim.sub(new Vector3d(up).mul(rim.dot(up)));
                    d.add(rim.mul((rises > 0 ? -1.4 : 1.4) * (Math.abs(rises) - 0.3 * l)));
                }
            }
            double level = d.length();
            if (far == way.size() - 1 && level < Math.max(1.2, 1.6 * s)) {
                way = List.of();
                double left = pos.distance(seat());
                if (left > Math.max(close > high ? 1.8 * high : 1.3 * close, stopAt + 2 * s)
                        && gone > 4 * s
                        && tried < 6) {
                    tried++;
                    next = 0;
                    planned.set(1e9, 0, 0);
                } else if (stopAt <= 0) arrives();
            } else if (level > 1e-3) {
                dir = d.div(level);
            }
            gone += v * dt;
            if ((stuckFor += dt) > 3) {
                if (mark.distance(pos) < 1.5 * s && runs && v > 1) {
                    log.accept("is stuck, looks for another way");
                    way = List.of();
                    planned.set(1e9, 0, 0);
                    next = 0.3;
                    if (++tried > 5 && stopAt <= 0) arrives();
                }
                mark.set(pos);
                stuckFor = 0;
            }
        }
        burst -= dt;
        if (burst <= 0) {
            runs = !runs;
            burst =
                    (runs
                                    ? KinematicRig.lerp(
                                            n("runFrom", 1.8), n("runTo", 4.5), rng.nextDouble())
                                    : KinematicRig.lerp(
                                            n("pauseFrom", 0.3),
                                            n("pauseTo", 1.2),
                                            rng.nextDouble() * rng.nextDouble()))
                            * q;
        }
        boolean goes =
                dir != null && (runs || sprint) && !freezes && !rocks.blind && !learn.stumbling();
        double k = alive(), able = (k >= 6 ? 1 : 0.3 + 0.7 * k / 6) * learn.speed();
        if (goes && ramming > 0)
            want =
                    KinematicRig.lerp(
                                    n("walk", 9) * speedScale(),
                                    n("ram", 19) * speedScale(),
                                    KinematicRig.ease(ramming))
                            * able;
        else if (goes)
            want =
                    mode == Mode.LIE
                            ? k < 2 ? 0 : (runs ? 2.2 : 0) * speedScale()
                            : (sprint && k >= 5
                                            ? n("run", 15)
                                            : creeps ? n("creep", 4) : n("walk", 9))
                                    * speedScale()
                                    * able;
        double turn = 0;
        Vector3d left = new Vector3d(up).cross(ahead).normalize();
        boolean forwardFirst =
                shape.kind == TitanSpecies.SCORPION || shape.kind == TitanSpecies.OREBEETLE;
        if (dir != null) {
            if (forwardFirst) {
                turn = Math.atan2(new Vector3d(ahead).cross(dir).dot(up), ahead.dot(dir));
            } else {
                double tl = Math.atan2(new Vector3d(left).cross(dir).dot(up), left.dot(dir)),
                        tr = tl > 0 ? tl - Math.PI : tl + Math.PI;
                if (!ship && Math.abs(lead > 0 ? tl : tr) > Math.abs(lead > 0 ? tr : tl) + 0.7)
                    lead = -lead;
                turn = lead > 0 ? tl : tr;
            }
            want *=
                    KinematicRig.clamp(1.2 - 0.6 * Math.abs(turn), 0.15, 1)
                            * (shape.kind == TitanSpecies.OREBEETLE ? 0.72 : 1.0);
        } else if (act != null) {
            if (!act.locked && !act.aborted()) {
                Vector3d d = frame(act.target);
                if (Math.hypot(d.x, d.z) > 3 * s)
                    turn =
                            act.is("ram")
                                    ? KinematicRig.wrap(Math.atan2(d.x, d.z) - Math.PI / 2)
                                    : Math.atan2(d.x, d.z);
            }
        } else if (hasLook && !rests && !hasGoal && mode == Mode.CRAWL) {
            Vector3d d = new Vector3d(look).sub(pos);
            d.sub(new Vector3d(up).mul(d.dot(up)));
            if (d.length() > 4 * s) {
                double a =
                        Math.atan2(new Vector3d(ahead).cross(d).dot(up), ahead.dot(d.normalize()));
                if (Math.abs(a) > (faces ? 0.08 : Math.toRadians(faceWithin))) {
                    turn = a;
                    faces = runs || Math.abs(a) > 1;
                } else faces = false;
                if (!runs && !faces) turn = 0;
            }
        }
        want *= lets();
        Vector3d want2 = dir != null ? new Vector3d(dir) : new Vector3d(left).mul(lead);
        if (drive.dot(want2) < -0.2 && v > 0.5) want = 0;
        pace.to(want, (want > pace.x ? 9 : 14) * inertiaScale(), dt);
        v = Math.max(0, pace.x);
        if (v < 0.05 && want == 0) v = 0;
        double most = n("turn", 1.5) * inertiaScale() * able;
        spinTo.to(
                (mode == Mode.LIE ? runs ? 0.3 : 0 : 1)
                        * KinematicRig.clamp(turn * 5 / q, -most, most)
                        * (dir != null && !goes ? 0.35 : 1)
                        * lets(),
                8 / q,
                dt);
        spin = spinTo.x;
        if (v < 0.5) drive.set(want2);
        else if (drive.dot(want2) >= -0.2) {
            drive.lerp(want2, 1 - Math.exp(-n("veer", 5) * dt));
            if (drive.lengthSquared() < 1e-6) drive.set(want2);
            drive.normalize();
        }
    }

    private final Spring spinTo = new Spring();
    private final Vector3d drive = new Vector3d(1, 0, 0);
    private boolean faces;

    private double lets() {
        double worst = 0;
        for (Leg l : legs)
            if (l.alive() && l.holds) {
                Vector3d d = body.transformInverse(new Vector3d(l.at).sub(pos));
                worst =
                        Math.max(
                                worst,
                                Math.hypot(d.x - l.home.x * shrink(), d.z - l.home.z * shrink()));
            }
        return KinematicRig.clamp((n("lag", 17) * s - worst) / (6 * s), 0.2, 1);
    }

    private void arrives() {
        hasGoal = false;
        moving = false;
        way = List.of();
        trail = null;
        planned.set(1e9, 0, 0);
        tried = 0;
    }

    private void crawls(double dt) {
        ahead.rotateAxis(spin * dt, up.x, up.y, up.z);
        Vector3d go = new Vector3d(drive);
        go.sub(new Vector3d(up).mul(go.dot(up)));
        if (go.lengthSquared() > 1e-6) {
            go.normalize(v * dt);
            if (up.y > 0.94 && rock != null) {
                GroundPhysics.WallResult wall =
                        GroundPhysics.resolveHorizontal(
                                pos,
                                go.x,
                                go.z,
                                Math.atan2(ahead.x, ahead.z),
                                high * 0.7,
                                high,
                                pos.y - high,
                                2.5 * s,
                                high * 1.6,
                                heavyCrusher(),
                                rock,
                                clear);
                if (!wall.blocked() || !shape.kind.clings()) {
                    go.x = wall.dx();
                    go.z = wall.dz();
                    go.y = -(go.x * up.x + go.z * up.z) / up.y;
                }
            }
            pos.add(go);
        }
        Vector3d out = new Vector3d();
        double f = rocks.feel(pos, up, out),
                h = Math.min(rocks.height(f), rocks.nearest + 0.4 * high);
        h = Math.max(h, 0.85 * rocks.below);
        if (rocks.blind) return;
        if (out.length() > 1e-5 && f > 0.004) {
            out.normalize();
            double a = Math.acos(KinematicRig.clamp(up.dot(out), -1, 1)), k = a * (4 + 0.5 * v / q);
            tips = Math.min(tips + 10 / s * dt, Math.min(k, 2.6) / q);
            if (a > 1e-4) turnTo(out, Math.min(1, tips * dt / a));
        }
        boolean bare =
                h > 1.75 * high && f < 0.02
                        || up.y >= 0.4 && holding() == 0 && rocks.below > 1.65 * high;
        boolean few = alive() < least(), none = up.y < 0.4 && holding() < 2;
        if (bare || few || none) {
            if ((clinging += dt) > (bare ? 0.15 : few ? 0.4 : 1.2)) {
                lets(bare ? "has nothing under its legs" : "has too few legs left to hold on");
                return;
            }
        } else clinging = 0;
        int left = 0, right = 0;
        for (Leg l : legs)
            if (l.alive()) {
                if (l.side > 0) left++;
                else right++;
            }
        boolean lies = dying || up.y > 0.4 && (left < 2 || right < 2);
        tilts =
                !lies || dying
                        ? 0
                        : (left < right ? -0.22 : right < left ? 0.22 : 0) * (ship ? -1 : 1);
        if (lies != (mode == Mode.LIE)) {
            mode = lies ? Mode.LIE : Mode.CRAWL;
            if (!dying)
                log.accept(
                        lies
                                ? "cannot stand on what it has left and sinks onto its stem"
                                : "is on its legs again");
            if (lies) halt();
        }
        double want =
                lies
                        ? low
                        : KinematicRig.lerp(high, low, tucked.x) + 0.1 * high * reared.x + squash.x;
        double by = KinematicRig.clamp((want - h) * 7 / q, -18 * q, 16 * q) * dt;
        pos.add(new Vector3d(up).mul(by));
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
    public boolean wakesNear() {
        return false;
    }

    @Override
    public void bedded(boolean first) {
        if (sleep && slept >= 1) return;
        sleep = true;
        slept = 1;
        halt();
        calm();
        if (act != null) {
            act.abort();
            act = null;
        }
        started = false;
    }

    public boolean beds() {
        if (!started
                || sleep
                || dying
                || mode != Mode.CRAWL
                || up.y < 0.9
                || act != null
                || alive() < 6
                || !claw(1)
                || !claw(-1)) return false;
        halt();
        calm();
        sleep = true;
        log.accept(
                ship
                        ? "settles onto the sea floor and is a wreck again"
                        : "draws itself up and is a mushroom rock again");
        return true;
    }

    @Override
    public void stirs(double more) {
        stir = KinematicRig.clamp(more, 0, 1);
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (at != null) {
            hasLook = true;
            look.set(at).add(0, 1.4, 0);
        }
        if (!sleep) return;
        sleep = false;
        stir = 0;
        log.accept("wakes" + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at)));
        shows.at("wakes", face(), 1.2 * q);
    }

    private int warmed;
    private final Vector3d warmAt = new Vector3d(1e9, 0, 0);

    private void warms(Vector3d p) {
        if (p.distance(warmAt) > rocks.cell) {
            warmAt.set(p);
            warmed = 0;
        }
        int a = rocks.cell(p.x - rocks.reach),
                b = rocks.cell(p.y - rocks.reach),
                c = rocks.cell(p.z - rocks.reach),
                n = rocks.cell(p.x + rocks.reach) - a + 1,
                all = n * n * n;
        for (int i = 0; i < 60 && warmed < all; i++, warmed++)
            rocks.at(a + warmed % n, b + warmed / n % n, c + warmed / (n * n));
    }

    private void sleeps(double dt) {
        v = 0;
        spin = 0;
        pace.set(0);
        spinTo.set(0);
        moving = false;
        trail = null;
        slept =
                KinematicRig.clamp(
                        slept + (sleep ? dt / (n("sleeps", 5) * q) : -dt / (n("wake", 2.6) * q)),
                        0,
                        1);
        if (up.y < 0.999) turnTo(new Vector3d(0, 1, 0), Math.min(1, 3 * dt));
        Vector3d at = new Vector3d(), f = new Vector3d();
        if (rocks.meets(
                new Vector3d(pos).add(0, high, 0),
                new Vector3d(pos).sub(0, tall + 30 * s, 0),
                at,
                f)) {
            double want = at.y + hh() + 0.15 * s * stir * Math.sin(1.8 * time / q);
            if (ship && !sleep) {
                Vector3d out = new Vector3d();
                double h =
                        Math.max(
                                Math.min(
                                        rocks.height(rocks.feel(pos, up, out)),
                                        rocks.nearest + 0.4 * high),
                                0.85 * rocks.below);
                if (!rocks.blind)
                    want = KinematicRig.lerp(pos.y + high - h, want, KinematicRig.ease(slept));
            }
            pos.y += KinematicRig.clamp((want - pos.y) * 6 / q, -14 * q, 12 * q) * dt;
        }
        if (ship && !sleep && slept == 0)
            for (Leg l : legs)
                if (l.alive()) {
                    if (l.got) l.at.set(l.aim);
                    l.holds = true;
                    l.got = false;
                    l.face.set(up);
                }
        if (!sleep || stir > 0) warms(new Vector3d(pos.x, pos.y - hh() + high, pos.z));
    }

    public Vector3d muzzle(int i) {
        double[] g = hull.guns().get(i);
        return root.rot.transform(new Vector3d(g[0], g[1] - high, g[2])).add(root.pos);
    }

    public int guns() {
        return ports.length;
    }

    public int gunSide(int i) {
        return portSide[i];
    }

    public boolean gunOn(int i) {
        return ports[i].alive();
    }

    public Vector3d bow(double back) {
        double y = (hull.keel(hull.hl) + 0.5 * hull.depth - hull.hips) * s;
        return root.rot.transform(new Vector3d((hull.hl - back) * s, y, 0)).add(root.pos);
    }

    public Vector3d bowWay() {
        Vector3d b = root.rot.transform(new Vector3d(1, 0, 0));
        b.y = 0;
        return b.lengthSquared() < 1e-6 ? new Vector3d(1, 0, 0) : b.normalize();
    }

    public double ramming;

    @Override
    @Nullable
    public String[] loot() {
        return LOOT.get(ship ? "wreck" : "crab");
    }

    @Override
    public double armorMultiplier(Vector3d at, boolean trunk) {
        hurtAt = time;
        if (hull == null || !trunk || act == null || !act.hunkered()) return 1;
        Vector3d m =
                root.rot.transformInverse(new Vector3d(at).sub(root.pos)).add(0, high, 0).div(s);
        double y = (m.y - hull.yShift / s);
        return hull.hole(m.x, y, m.z)
                        || hull.hole(m.x, y + 1 / s, m.z)
                        || hull.torn(m.x, y, m.z, hull.wide(m.x, y))
                ? 1
                : n("hunkerTakes", 0.25);
    }

    private double hurtAt = -99;

    double unhurtFor() {
        return time - hurtAt;
    }

    void hurt() {
        hurtAt = time;
    }

    private double drains, dripAt;
    private final @Nullable CrabShape hull;

    private void drains(double dt) {
        if (sleep) {
            drains = 0;
            return;
        }
        if (slept > 0.98) {
            drains = n("drain", 6);
            return;
        }
        if (drains <= 0) return;
        drains -= dt;
        dripAt -= dt;
        if (dripAt > 0) return;
        double k = KinematicRig.clamp(drains / n("drain", 6), 0, 1);
        dripAt = KinematicRig.lerp(0.5, 0.18, k);
        CrabShape g = hull;
        if (g == null) return;
        for (int i = 0; i < 2; i++) {
            double x = (TitanEngine.rng.nextDouble() * 1.7 - 0.85) * g.hl,
                    side = TitanEngine.rng.nextBoolean() ? 1 : -1;
            Vector3d at =
                    root.rot
                            .transform(
                                    new Vector3d(
                                            x * s,
                                            (g.gun(x) - g.hips - 1.5) * s,
                                            side * (g.beam(x) + 0.4) * s))
                            .add(root.pos);
            shows.at("drain", at, (0.5 + 0.5 * k) * q);
        }
    }

    private double tilts, tips, rights, fallStartY;

    void lets(String why) {
        if (mode == Mode.FALL) return;
        log.accept(why + " and falls from the " + side());
        mode = Mode.FALL;
        fallStartY = pos.y;
        rights = 0;
        falls.set(moves).mul(0.6);
        clinging = 0;
        rests = rears = false;
        for (Leg l : legs) {
            l.swings = l.holds = false;
            l.own = true;
            own(l);
        }
    }

    private void drops(double dt) {
        v = 0;
        falls.y = Math.max(falls.y - 30 * dt, -55);
        Vector3d step = new Vector3d(falls).mul(dt), at = new Vector3d(), f = new Vector3d();
        double lo = 0.7 * high;
        if (rocks.meets(pos, new Vector3d(pos).add(step).add(0, -lo, 0), at, f) && f.y > 0.5) {
            double hard = KinematicRig.clamp(-falls.y / 30, 0, 1.4);
            double drop = Math.max(0, fallStartY - (at.y + lo));
            pos.add(step.x, 0, step.z);
            pos.y = Math.max(at.y + lo, pos.y + step.y);
            mode = Mode.CRAWL;
            squash.x = 0;
            squash.v = 0;
            squash.set(lo - high);
            falls.zero();
            if (up.y < 0.3) turnTo(new Vector3d(0, 1, 0), 1);
            for (Leg l : legs) {
                l.own = false;
                l.holds = false;
                l.wait = 0;
            }
            log.accept(String.format("lands, %.0f blocks/s", hard * 30));
            if (hard > 0.3) onFell.run();
            if (drop > 6.0) onGroundImpact.accept(drop, new Vector3d(at));
            return;
        }
        Vector3d out = new Vector3d();
        if (rocks.feel(pos, null, out) > 0.1 && Math.hypot(out.x, out.z) > 1e-5) {
            out.y = 0;
            out.normalize();
            double more = 7 * q - falls.dot(out);
            if (more > 0) falls.add(out.mul(Math.min(more, 40 * dt)));
        }
        Vector3d side = new Vector3d(step.x, 0, step.z);
        if (side.length() > 1e-4
                && rocks.meets(
                        pos,
                        new Vector3d(pos).add(new Vector3d(side).normalize(0.6 * high)),
                        at,
                        f)) {
            falls.x = falls.z = 0;
            step.x = step.z = 0;
        }
        pos.add(step);
        Vector3d to = new Vector3d(0, 1, 0);
        double left = up.angle(to);
        rights = Math.min(rights + 16 / s * dt, Math.min(3.6 / q, 4 * left / q + 0.1));
        if (left > 1e-3) turnTo(to, Math.min(1, rights * dt / left));
        if (!rocks.known(pos)) pos.sub(step);
    }

    private boolean dying;
    private double died;

    @Override
    public boolean dies() {
        if (!started || rocks == null) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        halt();
        calm();
        dying = true;
        died = 0;
        shows.at("dies", face(), 1.3 * q);
        log.accept("dies on the " + side());
        if (up.y < 0.4 && mode != Mode.FALL) lets("lets go");
        return true;
    }

    @Override
    public boolean dead() {
        return died > 5 * q && mode == Mode.LIE && v < 0.1;
    }

    private double shrink() {
        return (1 - n("tuck", 0.42) * tucked.x)
                * (ship ? 1 : KinematicRig.lerp(1, n("sleepFeet", 0.1), KinematicRig.ease(slept)));
    }

    private double hh() {
        return KinematicRig.lerp(high, tall, KinematicRig.ease(slept));
    }

    private boolean place(
            Leg l, Vector3d p, Vector3d nn, Vector3d fwd, double wide, Vector3d to, Vector3d face) {
        Vector3d left = new Vector3d(nn).cross(fwd).normalize(),
                hip = new Vector3d(p).add(new Vector3d(nn).mul(0.15 * high));
        double reach = 0.95 * (l.l1 + l.l2);
        l.wait = 0;
        for (double h : new double[] {0.75, 1.9})
            for (double k : new double[] {1, 0.82, 0.66, 1.1}) {
                double r = wide * k * shrink();
                Vector3d out =
                        new Vector3d(left)
                                .mul(l.home.x * r)
                                .add(new Vector3d(fwd).mul(l.home.z * r));
                double hi = ship ? high : hh();
                Vector3d over = new Vector3d(p).add(out).add(new Vector3d(nn).mul(h * high)),
                        lo = new Vector3d(over).sub(new Vector3d(nn).mul(h * high + 2.15 * hi)),
                        in =
                                new Vector3d(p)
                                        .sub(new Vector3d(nn).mul(2.0 * hi))
                                        .add(new Vector3d(out).mul(0.12));
                if (rocks.meets(hip, over, to, face)
                        || rocks.meets(over, lo, to, face)
                        || rocks.meets(lo, in, to, face))
                    if (new Vector3d(to).sub(p).dot(out) > 0.42 * out.lengthSquared() / k
                            && to.distance(new Vector3d(p).add(new Vector3d(out).normalize(3 * s)))
                                    < reach) return true;
            }
        l.wait = 0.2;
        return false;
    }

    private void lifts(Leg l, double seconds, Vector3d p, Vector3d nn, Vector3d fwd) {
        if (!place(l, p, nn, fwd, 1, l.to, l.face1)) {
            if (l.holds && l.stretch < 0.85 && !under(l)) return;
            l.holds = false;
            l.own = true;
            own(l);
            l.wait = 0.25;
            return;
        }
        l.aim.set(l.to);
        l.from.set(l.at);
        l.face0.set(l.face);
        l.t = 0;
        l.takes = seconds;
        l.swings = true;
        l.holds = false;
        l.own = false;
        l.lift = n("lift", 3.4) * s + 0.1 * l.from.distance(l.to);
        for (int i = 0; i < 4; i++) {
            boolean hits = false;
            for (int j = 1; j < 6 && !hits; j++) {
                double u = j / 6.0;
                hits =
                        rocks.solid(
                                new Vector3d(l.from)
                                        .lerp(l.to, KinematicRig.ease(u))
                                        .add(new Vector3d(up).mul(l.lift * arch(u) + 0.2)));
            }
            if (!hits) break;
            l.lift += 2 * s;
        }
    }

    private static double arch(double u) {
        double k = 4 * u * (1 - u);
        return k * (1.5 - 0.5 * k);
    }

    private void own(Leg l) {
        Vector3d d = body.transformInverse(new Vector3d(l.at).sub(pos));
        l.ox.set(d.x);
        l.oy.set(d.y);
        l.oz.set(d.z);
    }

    private void stands(double dt) {
        Vector3d left = new Vector3d(up).cross(ahead).normalize();
        tucked.to(rests || dying ? 1 : 0, (rests ? 1.6 : dying ? 1.2 : 4) / q, dt);
        if (rears && (doing -= dt) <= 0 && doing > -1) rears = false;
        reared.to(rears && mode == Mode.CRAWL ? 1 : 0, (rears ? 5 : 3.5) / q, dt);
        squash.to(0, 5 / q, dt);
        if (mode == Mode.FALL) {
            sprawls(dt);
            return;
        }
        if (ship && (sleep || slept > 0)) {
            lies();
            return;
        }
        double fast = v + Math.abs(spin) * 16 * s;
        boolean walks = fast > 0.8 * q;
        double stride = n("stride", 12) * s,
                share = KinematicRig.lerp(0.4, 0.48, KinematicRig.clamp(fast / (15 * q), 0, 1)),
                cycle = Math.max(stride / Math.max(fast, 1e-3), 0.5 * q);
        if (walks) phase += dt / Math.min(cycle, 1.6 * q);
        int[] up3 = new int[2];
        int air = 0;
        for (Leg l : legs)
            if (l.alive() && l.swings) {
                up3[l.set]++;
                air++;
            }
        double takes = KinematicRig.clamp(share * Math.min(cycle, 1.6 * q), 0.24 * q, 0.4 * q);
        for (Leg l : legs) {
            if (!l.alive()) continue;
            if (l.wait > 0) l.wait -= dt;
            if (l.swings) {
                l.t += dt;
                if (l.u() < 0.6 && walks) {
                    Vector3d
                            p =
                                    new Vector3d(pos)
                                            .add(
                                                    new Vector3d(drive)
                                                            .mul(
                                                                    v
                                                                            * (l.takes
                                                                                    - l.t
                                                                                    + 0.5
                                                                                            * (1
                                                                                                    - share)
                                                                                            * cycle))),
                            nn = new Vector3d(),
                            f =
                                    new Vector3d(ahead)
                                            .rotateAxis(
                                                    KinematicRig.clamp(
                                                            spin * 0.5 * cycle, -0.5, 0.5),
                                                    up.x,
                                                    up.y,
                                                    up.z);
                    if (place(l, p, up, f, 1, nn, l.face1)) l.aim.set(nn);
                }
                l.to.lerp(l.aim, 1 - Math.exp(-18 / q * dt));
                double u = l.u(), k = KinematicRig.ease(u);
                if (u >= 1) {
                    l.swings = false;
                    l.holds = true;
                    l.at.set(l.aim);
                    l.face.set(l.face1);
                    l.limb.at.set(l.at);
                    if (time - landedAt > 0.1) {
                        landedAt = time;
                        onFootLanded.accept(l.limb, v > 11 * q ? 1.0 : 0.3);
                    }
                    learn.did("step", true);
                } else {
                    if (u > 0.75) l.to.lerp(l.aim, (u - 0.75) * 4);
                    l.at.set(l.from).lerp(l.to, k).add(new Vector3d(up).mul(l.lift * arch(u)));
                    round(l, Math.min(1, 2.5 * arch(u)));
                    l.face.set(l.face0).lerp(l.face1, k);
                    if (l.face.lengthSquared() < 1e-3) l.face.set(up);
                    l.face.normalize();
                }
            } else if (l.own) {
                if (l.wait <= 0) {
                    l.wait = 0.25;
                    lifts(l, 0.26 * q, pos, up, ahead);
                    if (!l.swings) l.own = true;
                }
                if (l.own && !l.swings) {
                    Vector3d w =
                            new Vector3d(l.home.x * 0.9, l.home.y + 0.5 * high, l.home.z * 0.9);
                    body.transform(
                                    l.at.set(
                                            l.ox.to(w.x, 9 / q, dt),
                                            l.oy.to(w.y, 9 / q, dt),
                                            l.oz.to(w.z, 9 / q, dt)))
                            .add(pos);
                    l.face.lerp(up, 1 - Math.exp(-5 * dt)).normalize();
                }
            } else {
                boolean lost = !l.holds || l.stretch > 1.0 || under(l);
                if (walks) {
                    double u = phase - l.later;
                    int r = (int) Math.floor(u);
                    boolean turn = u - r < 0.5 && r != l.round;
                    if (turn && (up3[1 - l.set] <= 1 || lost) || lost && l.wait <= 0 && air < 4) {
                        l.round = r;
                        double ahead2 = takes + 0.5 * (1 - share) * cycle;
                        Vector3d p = new Vector3d(pos).add(new Vector3d(drive).mul(v * ahead2)),
                                f =
                                        new Vector3d(ahead)
                                                .rotateAxis(
                                                        KinematicRig.clamp(
                                                                spin * ahead2, -0.6, 0.6),
                                                        up.x,
                                                        up.y,
                                                        up.z);
                        lifts(l, takes * (0.94 + 0.12 * rng.nextDouble()), p, up, f);
                        if (l.swings) {
                            up3[l.set]++;
                            air++;
                        }
                    }
                } else if (l.wait <= 0
                        && (lost
                                || air < (rests ? 1 : 2)
                                        && up3[1 - l.set] == 0
                                        && strays(l, left))) {
                    lifts(
                            l,
                            (rests ? 0.5 : 0.28) * q * (0.9 + 0.3 * rng.nextDouble()),
                            pos,
                            up,
                            ahead);
                    if (l.swings) {
                        up3[l.set]++;
                        air++;
                        for (Leg o : legs)
                            if (o != l)
                                o.wait =
                                        Math.max(
                                                o.wait,
                                                (rests ? 0.25 : 0.08)
                                                        * q
                                                        * (0.7 + 0.6 * rng.nextDouble()));
                    }
                }
            }
            l.limb.at.set(l.at);
            l.limb.swinging = l.swings || l.own;
            l.limb.contact = l.holds;
        }
        picks(dt, walks);
    }

    private double landedAt = -9;

    private void lies() {
        double e = KinematicRig.ease(slept);
        Vector3d stood = new Vector3d(up).mul(high - hh()).add(pos);
        for (Leg l : legs) {
            if (!l.alive()) continue;
            Vector3d fold = body.transform(new Vector3d(l.fold)).add(pos);
            if (sleep) l.got = false;
            else if (!l.got) {
                l.got = true;
                if (!place(l, stood, up, ahead, 1, l.aim, l.face1)) l.aim.set(fold);
            }
            l.at.set(
                    sleep
                            ? fold
                            : new Vector3d(l.aim)
                                    .lerp(fold, e)
                                    .add(new Vector3d(up).mul(2 * s * arch(1 - e))));
            l.holds = l.swings = l.own = false;
            l.wait = 0;
            l.limb.at.set(l.at);
            l.limb.swinging = !sleep;
            l.limb.contact = false;
        }
    }

    private boolean under(Leg l) {
        if (slept > 0.2) return false;
        Vector3d d = root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos));
        double r = Math.hypot(l.home.x, l.home.z);
        return (d.x * l.home.x + d.z * l.home.z) / r < 0.2 * r * shrink();
    }

    private void round(Leg l, double share) {
        Vector3d d = root.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos));
        double r = Math.hypot(l.home.x, l.home.z),
                need = 0.55 * r * shrink(),
                o = Math.hypot(d.x, d.z);
        if (o < need)
            l.at.add(
                    root.rot
                            .transform(new Vector3d(l.home.x / r, 0, l.home.z / r))
                            .mul((need - o) * share));
    }

    private boolean strays(Leg l, Vector3d left) {
        Vector3d d = new Vector3d(l.at).sub(pos);
        double x = d.dot(left),
                z = d.dot(ahead),
                r = shrink(),
                off = Math.hypot(x - l.home.x * r, z - l.home.z * r);
        if (off < (rests ? 2.6 : 3.4) * s) return false;
        Vector3d to = new Vector3d(), f = new Vector3d();
        if (!place(l, pos, up, ahead, 1, to, f)) return off > 11 * s;
        return to.distance(l.at) > 2 * s;
    }

    private void picks(double dt, boolean walks) {
        picks -= dt;
        if (walks
                || rests
                || rears
                || mode != Mode.CRAWL
                || dying
                || slept > 0
                || sleep
                || act != null) {
            nextPick = Math.max(nextPick, 0.8 * q);
            pickT = -1;
            return;
        }
        if (pickT >= 0) {
            pickT += dt / (n("pick", 1.1) * q);
            if (pickT >= 1) {
                pickT = -1;
                picker = -picker;
                nextPick =
                        (picks > 0 ? 0.15 : rng.nextDouble() < 0.7 ? 0.3 : 2 + 4 * rng.nextDouble())
                                * q;
            }
            return;
        }
        if ((nextPick -= dt) <= 0) pickT = 0;
    }

    private double pickT = -1;

    private void sprawls(double dt) {
        for (Leg l : legs)
            if (l.alive()) {
                l.own = true;
                double w = Math.sin(7 * time / q + l.pair * 1.3 + l.side);
                body.transform(
                                l.at.set(
                                        l.ox.to(l.home.x * (1.02 + 0.05 * w), 8 / q, dt),
                                        l.oy.to((2 + 1.5 * w) * s - 0.3 * high, 8 / q, dt),
                                        l.oz.to(l.home.z * 1.05, 8 / q, dt)))
                        .add(pos);
                l.face.lerp(up, 0.2).normalize();
                l.limb.at.set(l.at);
                l.limb.swinging = true;
                l.limb.contact = false;
            }
    }

    private void poses(double dt) {
        Vector3d left = new Vector3d(up).cross(ahead).normalize();
        double along = moves.dot(ahead), across = moves.dot(left), t = time / q;
        double push = (along - lastAlong) / dt, shove = (across - lastAcross) / dt;
        lastAlong = along;
        lastAcross = across;
        lean.to(KinematicRig.clamp(-push / (60 * q) * 0.1, -0.1, 0.1), 8 / q, dt);
        list.to(KinematicRig.clamp(shove / (60 * q) * 0.1 - spin * 0.04 * q, -0.1, 0.1), 7 / q, dt);
        bob.to(v > 0.8 * q ? 1 : 0, 6 / q, dt);
        double hop = bob.x * n("bob", 0.3) * q * Math.sin(4 * Math.PI * phase),
                rock = bob.x * 0.03 * Math.sin(2 * Math.PI * phase + 0.6);
        double breath = (0.35 + 0.65 * (1 - tucked.x)) * Math.sin(1.5 * t);
        body.setFromNormalized(new Matrix3d(left, up, ahead)).normalize();
        tipped.to(tilts, 3 / q, dt);
        double ay = act == null ? 0 : act.yaw,
                ap = act == null ? 0 : act.pitch,
                ar = act == null ? 0 : act.roll;
        double side = ship ? tipped.x + listing * KinematicRig.ease(slept) : 0;
        body.rotateYXZ(
                learn.yaw + reflex.yaw + ay,
                lean.x + learn.pitch + reflex.pitch - 0.12 * reared.x + ap + side,
                list.x + rock + (ship ? 0 : tipped.x) + learn.roll + reflex.roll + ar);
        double drop = hop + 0.07 * s * breath + learn.up + reflex.up + (act == null ? 0 : act.up);
        Vector3d at =
                new Vector3d(up)
                        .mul(drop)
                        .add(new Vector3d(left).mul(learn.side + (act == null ? 0 : act.aside)))
                        .add(new Vector3d(ahead).mul(act == null ? 0 : act.ahead))
                        .add(pos);
        root.rot.set(body);
        root.pos.set(at);
        Vector3d h = root.rot.transform(new Vector3d(0, 0, 1));
        if (Math.hypot(h.x, h.z) > 0.3) heading = Math.atan2(h.x, h.z);
        for (Leg l : legs) if (l.upper.alive()) bends(l, dt);
        clawsPose(dt, t);
        sunk.to(dying || mode == Mode.LIE && v < 0.3 ? 1 : 0, 2 / q, dt);
        for (int i = 0; i < 2; i++)
            if (eyes[i].alive()) {
                double d = i == 0 ? 1 : -1;
                eyes[i].local.rotationYXZ(
                        d * 0.12 * Math.sin(0.9 * t + 2 * i) + 0.18 * Math.sin(0.37 * t + i),
                        1.25 * Math.max(sunk.x, tucked.x)
                                + 2.3 * KinematicRig.ease(slept) * (1 - 0.75 * stir)
                                - 0.1 * reared.x
                                + 0.06 * Math.sin(1.3 * t + i),
                        d * 0.05);
                eyes[i].follow();
            }
        for (int i = 0; i < ports.length; i++)
            if (ports[i].alive()) {
                double want = act == null ? 0 : act.ports(portSide[i]);
                portOpen[i] +=
                        KinematicRig.clamp(want - portOpen[i], -dt / (0.6 * q), dt / (0.25 * q));
                ports[i].local.rotationYXZ(
                        0,
                        -portSide[i]
                                * Math.toRadians(n("portOpen", 105))
                                * KinematicRig.ease(portOpen[i]),
                        0);
                ports[i].follow();
            }
    }

    private final Spring tipped = new Spring();
    private double lastAlong, lastAcross;

    private void reaches(Claw c, Vector3d goal, double share) {
        Vector3d sh = new Vector3d(c.arm.pos),
                w0 = new Vector3d(c.claw.pos),
                tip = clawTip(c.side),
                g = new Vector3d(tip).lerp(goal, share);
        Vector3d a = new Vector3d(w0).sub(sh),
                b = new Vector3d(tip).sub(sh),
                n = new Vector3d(a).cross(b);
        double l1 = a.length(),
                l2 = tip.distance(w0),
                d = KinematicRig.clamp(g.distance(sh), Math.abs(l1 - l2) + 0.1, l1 + l2 - 0.1);
        if (n.lengthSquared() < 1e-6)
            n.set(root.rot.transform(new Vector3d(c.side, 0, 0))).cross(b);
        n.normalize();
        Vector3d dir = new Vector3d(g).sub(sh).normalize(),
                perp = new Vector3d(dir).cross(n).normalize();
        double c1 = KinematicRig.clamp((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d), -1, 1);
        Vector3d w1 =
                new Vector3d(dir)
                        .mul(c1)
                        .add(new Vector3d(perp).mul(Math.sqrt(1 - c1 * c1)))
                        .mul(l1);
        c.arm.local
                .set(
                        new Quaterniond(c.arm.parent.rot)
                                .conjugate()
                                .mul(
                                        new Quaterniond()
                                                .rotateTo(
                                                        a.normalize(),
                                                        new Vector3d(w1).normalize()))
                                .mul(c.arm.rot))
                .normalize();
        c.arm.follow();
        c.claw.follow();
        Vector3d t1 = clawTip(c.side).sub(c.claw.pos), want = new Vector3d(g).sub(c.claw.pos);
        c.claw.local
                .set(
                        new Quaterniond(c.arm.rot)
                                .conjugate()
                                .mul(new Quaterniond().rotateTo(t1.normalize(), want.normalize()))
                                .mul(c.claw.rot))
                .normalize();
        c.claw.follow();
        if (c.pincer.alive()) c.pincer.follow();
    }

    private void clawsPose(double dt, double t) {
        double u = pickT < 0 ? 0 : Math.sin(Math.PI * pickT), e = KinematicRig.ease(slept);
        for (Claw c : claws) {
            int i = c.side > 0 ? 0 : 1;
            double d = c.side,
                    mine = pickT >= 0 && picker == c.side ? 1 : 0,
                    low = Math.max(tucked.x, sunk.x);
            double raise = 1.15 * reared.x - 0.12 * low,
                    out = 0.45 * reared.x - 0.4 * low + 0.05 * Math.sin(0.8 * t + d),
                    down = mine * 0.75 * u + 0.12 * low,
                    open =
                            Math.max(
                                    reared.x * (0.6 + 0.4 * Math.sin(3.1 * t + d)),
                                    mine * Math.max(0, Math.sin(2 * Math.PI * pickT)) * 0.7),
                    swing = 0;
            double rate = 1;
            if (act != null && act.weight > 0) {
                double[] a = c.side == act.side ? act.arm : act.other;
                double w = act.weight;
                raise = KinematicRig.lerp(raise, a[0], w);
                out = KinematicRig.lerp(out, a[1], w);
                down = KinematicRig.lerp(down, a[2], w);
                open = KinematicRig.lerp(open, a[3], w);
                swing = a[4] * w;
                mine = 0;
                rate = 3.2;
            }
            double sway = bob.x * 0.06 * Math.sin(2 * Math.PI * phase + d);
            c.raise.to(raise + mine * 0.25 * u, 7 * rate / q, dt);
            c.out.to(out, 6 * rate / q, dt);
            c.down.to(down, 8 * rate / q, dt);
            c.open.to(open, 12 * rate / q, dt);
            c.swing.to(swing, 7 * rate / q, dt);
            if (c.arm.alive()) {
                c.arm.local.rotationYXZ(
                        d * c.out.x, -c.raise.x + 0.35 * c.down.x + sway, -d * 0.25 * c.raise.x);
                if (e > 0) c.arm.local.slerp(sleepArm[i], e);
                c.arm.follow();
            }
            if (c.claw.alive()) {
                c.claw.local.rotationYXZ(
                        -d * 0.25 * c.out.x + d * c.swing.x, 0.55 * c.down.x - 0.35 * c.raise.x, 0);
                if (e > 0) c.claw.local.slerp(sleepClaw[i], e);
                c.claw.follow();
            }
            if (c.pincer.alive()) {
                c.pincer.local.rotationY(d * 0.6 * c.open.x * (1 - e));
                c.pincer.follow();
            }
            double wantAim = act == null || c.side != act.side ? 0 : act.aims();
            if (wantAim > 0 && act != null) c.lastAim.set(act.aimAt());
            c.aim += (wantAim - c.aim) * (1 - Math.exp(-16 / q * dt));
            if (c.aim > 1e-3 && c.arm.alive() && c.claw.alive()) reaches(c, c.lastAim, c.aim);
        }
    }

    private void bends(Leg l, double dt) {
        root.rot.transform(l.upper.offset, l.upper.pos).add(root.pos);
        Vector3d hip = l.upper.pos,
                nn = root.rot.transform(new Vector3d(0, 1, 0)),
                d = new Vector3d(l.at).sub(hip);
        if (up.y > 0.6 && slept < 0.05 && mode != Mode.FALL) {
            double upComp = d.dot(nn), maxUp = mode == Mode.LIE ? 0 : -0.15 * (l.l1 + l.l2);
            if (upComp > maxUp) d.fma(maxUp - upComp, nn);
        }
        double far = d.length(),
                most = 0.96 * (l.l1 + l.l2),
                least = Math.abs(l.l1 - l.l2) * 1.05 + 0.3;
        l.stretch = far / (l.l1 + l.l2);
        Vector3d out = new Vector3d(d).sub(new Vector3d(nn).mul(d.dot(nn))),
                rest = root.rot.transform(new Vector3d(l.home.x, 0, l.home.z)).normalize();
        double o = out.length(), k = KinematicRig.clamp(o / (4 * s), 0, 1);
        out.mul(k / Math.max(1e-6, o)).add(new Vector3d(rest).mul(1.001 - k)).normalize();
        double r = KinematicRig.clamp(far, least, most);
        if (d.lengthSquared() < 1e-9) d.set(out);
        d.normalize();
        double e = KinematicRig.ease(slept);
        Vector3d pole =
                ship
                        ? new Vector3d(nn)
                                .mul(n("knee", 0.8) * (1 - e))
                                .add(new Vector3d(out).mul(0.6 * (1 - e)))
                                .add(
                                        root.rot.transform(
                                                new Vector3d(l.folds * e, 0, -0.3 * l.side * e)))
                        : new Vector3d(nn)
                                .mul(n("knee", 0.8) * (1 - e))
                                .add(new Vector3d(out).mul(KinematicRig.lerp(0.6, 0.9, e)));
        pole.sub(new Vector3d(d).mul(pole.dot(d)));
        if (l.bend.lengthSquared() > 0.1) {
            Vector3d old = root.rot.transform(new Vector3d(l.bend));
            old.sub(new Vector3d(d).mul(old.dot(d)));
            if (pole.length() < 0.35) pole.lerp(old, 1 - pole.length() / 0.35);
        }
        pole.normalize();
        if (l.bend.lengthSquared() > 0.1) {
            Vector3d old = root.rot.transform(new Vector3d(l.bend));
            old.sub(new Vector3d(d).mul(old.dot(d)));
            if (old.length() > 0.05) {
                old.normalize();
                turns(old, pole, 9 / q * dt);
                pole.set(old);
            }
        }
        l.bend.set(root.rot.transformInverse(new Vector3d(pole)));
        double c = KinematicRig.clamp((l.l1 * l.l1 + r * r - l.l2 * l.l2) / (2 * l.l1 * r), -1, 1),
                sn = Math.sqrt(1 - c * c);
        Vector3d knee = new Vector3d(d).mul(l.l1 * c).add(new Vector3d(pole).mul(l.l1 * sn)),
                shin = new Vector3d(d).mul(r).sub(knee).normalize(),
                hinge = new Vector3d(pole).cross(d).normalize();
        Quaterniond ru = turn(l.a, l.hinge, new Vector3d(knee).normalize(), hinge),
                rl = turn(l.b, l.hinge, shin, hinge);
        double most2 = (l.holds ? 20 : 13) / q * dt;
        bends(l.upper, new Quaterniond(root.rot).conjugate().mul(ru).normalize(), most2, l.set2);
        l.upper.follow();
        if (l.lower.alive()) {
            bends(
                    l.lower,
                    new Quaterniond(l.upper.rot).conjugate().mul(rl).normalize(),
                    most2,
                    l.set2);
            l.lower.follow();
        }
        l.set2 = true;
    }

    private static void turns(Vector3d d, Vector3d to, double most) {
        double a = Math.acos(KinematicRig.clamp(d.dot(to), -1, 1));
        if (a <= most) {
            d.set(to);
            return;
        }
        Vector3d x = new Vector3d(d).cross(to);
        if (x.lengthSquared() < 1e-10) x.set(d.y, d.z, d.x).cross(d);
        x.normalize();
        d.rotateAxis(most, x.x, x.y, x.z).normalize();
    }

    private static void bends(Bone b, Quaterniond to, double most, boolean known) {
        double a = 2 * Math.acos(Math.min(1, Math.abs(b.local.dot(to))));
        if (!known || a <= most) b.local.set(to);
        else b.local.slerp(to, most / a).normalize();
    }

    private static Quaterniond turn(
            Vector3d restDir, Vector3d restHinge, Vector3d dir, Vector3d hinge) {
        return new Quaterniond()
                .setFromNormalized(
                        frame(dir, hinge)
                                .mul(
                                        frame(new Vector3d(restDir).normalize(), restHinge)
                                                .transpose()));
    }

    private static Matrix3d frame(Vector3d d, Vector3d n) {
        Vector3d m = new Vector3d(n).sub(new Vector3d(d).mul(n.dot(d)));
        if (m.lengthSquared() < 1e-9)
            m.set(d.z, d.x, d.y).sub(new Vector3d(d).mul(d.x * d.z + d.x * d.y + d.y * d.z));
        m.normalize();
        return new Matrix3d(m, d, m.cross(d, new Vector3d()));
    }
}
