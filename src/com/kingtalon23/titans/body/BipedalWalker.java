package com.kingtalon23.titans.body;

import static com.kingtalon23.titans.body.BipedalFallRecovery.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.KeyframedAttack;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.physics.RubbleBodySimulator;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

import javax.annotation.Nullable;

public class BipedalWalker extends TitanBody {
    static final class Nums implements Cloneable {
        double stride = 11,
                stepSeconds = 2.2,
                maxStride = 0.65,
                stepHeight = 5.25,
                maxStepUp = 4,
                turnPerStep = 24,
                sway = 4,
                drop = 1.6,
                twistDeg = 5,
                armForward = 23,
                armBack = 15,
                elbowFold = 28,
                armUneven = 0.12,
                followDistance = 25,
                followSlack = 5,
                sprintStride = 15,
                sprintStepSeconds = 1.25,
                airSeconds = 0.08,
                sprintStepHeight = 5.6,
                sprintTurn = 15,
                sprintLean = 9,
                sprintArmForward = 20,
                sprintArmBack = 36,
                sprintElbow = 30,
                hop = 0.75,
                sprintHead = 12,
                sprintSeconds = 8,
                tiredSeconds = 5,
                sprintGap = 40;

        Nums copy() {
            try {
                return (Nums) clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    static final Nums GOLEM = new Nums();
    private static final Map<String, Nums> KINDS = new java.util.concurrent.ConcurrentHashMap<>();
    double stride,
            stepSeconds,
            maxStride,
            stepHeight,
            maxStepUp,
            turnPerStep,
            sway,
            drop,
            twistDeg,
            armForward,
            armBack,
            elbowFold,
            armUneven,
            followDistance,
            followSlack,
            sprintStride,
            sprintStepSeconds,
            airSeconds,
            sprintStepHeight,
            sprintTurn,
            sprintLean,
            sprintArmForward,
            sprintArmBack,
            sprintElbow,
            hop,
            sprintHead,
            sprintSeconds,
            tiredSeconds,
            sprintGap;

    private void use(Nums n) {
        stride = n.stride;
        stepSeconds = n.stepSeconds;
        maxStride = n.maxStride;
        stepHeight = n.stepHeight;
        maxStepUp = n.maxStepUp;
        turnPerStep = n.turnPerStep;
        sway = n.sway;
        drop = n.drop;
        twistDeg = n.twistDeg;
        armForward = n.armForward;
        armBack = n.armBack;
        elbowFold = n.elbowFold;
        armUneven = n.armUneven;
        followDistance = n.followDistance;
        followSlack = n.followSlack;
        sprintStride = n.sprintStride;
        sprintStepSeconds = n.sprintStepSeconds;
        airSeconds = n.airSeconds;
        sprintStepHeight = n.sprintStepHeight;
        sprintTurn = n.sprintTurn;
        sprintLean = n.sprintLean;
        sprintArmForward = n.sprintArmForward;
        sprintArmBack = n.sprintArmBack;
        sprintElbow = n.sprintElbow;
        hop = n.hop;
        sprintHead = n.sprintHead;
        sprintSeconds = n.sprintSeconds;
        tiredSeconds = n.tiredSeconds;
        sprintGap = n.sprintGap;
    }

    private static final double LEG = 18.6;
    private static final double FALL = 36;
    public static final double RECHECK = 999;

    public enum Mode {
        STAND,
        KNEEL,
        CRAWL
    }

    private enum Phase {
        IDLE,
        SHIFT,
        SWING
    }

    public final double legLen;
    final boolean hasArms;
    public final Limb legL, legR, armL, armR;
    private final Limb[] legs, arms;
    public final Vector3d pelvis;
    public final double restHeight;
    private final Random rng;
    private final double pace;
    private final double phase0, uneven;
    private static final double ARM_GAIN = 0.95;

    double run;
    double tired;
    @Nullable public KeyframedAttack action;
    public int act;
    public double actT, actSway, actEmit;
    int actCount;
    boolean actJumpLaunched, pendingStomp2;

    private double jumpDur() {
        return 1.65 * Math.sqrt(scale);
    }

    public Mode mode = Mode.STAND;
    private final List<Limb> supports = new ArrayList<>();
    private final Vector3d c = new Vector3d();
    private double yaw, time, sinceContact = 99, wantV, wantTurn;
    private final Spring level = new Spring(),
            rests = new Spring(),
            gaze = new Spring(),
            leans = new Spring();
    private final Spring v = new Spring(),
            turn = new Spring(),
            height = new Spring(),
            ground = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            twist = new Spring(),
            calm = new Spring(),
            throttle = new Spring(),
            reachOut = new Spring();
    private final Spring puff = new Spring();
    private double panting;
    private final KinematicRig.Curve side = new KinematicRig.Curve();
    private Phase phase = Phase.IDLE;
    private Limb stepping, last;
    @Nullable private Limb landing;
    private double air, stance = 1, ran;
    private double t, shiftTime, swingTime, nextShift, wait, sinceCheck;
    private boolean planned, first = true, hurry, unchecked;
    private int stuck, roundSteps;
    private double round, stuckAt;

    public static void load() {
        try (InputStream in = BipedalWalker.class.getResourceAsStream("/titans/gait.json")) {
            if (in == null) {
                TitanEngine.log("gait.json missing from the jar; using built-in numbers");
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            KINDS.clear();
            read(o, GOLEM);
            TitanEngine.log(
                    "gait: stride "
                            + GOLEM.stride
                            + " blocks, "
                            + GOLEM.stepSeconds
                            + " s per step at scale 1, follow stops at "
                            + GOLEM.followDistance);
        } catch (Exception e) {
            TitanEngine.log("gait.json failed to load (" + e + "); using built-in numbers");
        }
    }

    static void read(JsonObject o, Nums n) {
        n.stride = num(o, "stride", n.stride);
        n.stepSeconds = Math.max(0.3, num(o, "stepSeconds", n.stepSeconds));
        n.maxStride = KinematicRig.clamp(num(o, "maxStride", n.maxStride), 0.05, 0.75);
        n.stepHeight = num(o, "stepHeight", n.stepHeight);
        n.maxStepUp = num(o, "maxStepUp", n.maxStepUp);
        n.turnPerStep = KinematicRig.clamp(num(o, "turnPerStepDegrees", n.turnPerStep), 2, 40);
        n.sway = num(o, "sway", n.sway);
        n.drop = num(o, "drop", n.drop);
        n.twistDeg = KinematicRig.clamp(num(o, "twistDegrees", n.twistDeg), 0, 12);
        n.armForward = num(o, "armForwardDegrees", n.armForward);
        n.armBack = num(o, "armBackDegrees", n.armBack);
        n.elbowFold = num(o, "elbowFoldDegrees", n.elbowFold);
        n.armUneven = num(o, "armUneven", n.armUneven);
        n.followDistance = num(o, "followDistance", n.followDistance);
        n.followSlack = num(o, "followSlack", n.followSlack);
        if (o.has("sprint")) {
            JsonObject q = o.getAsJsonObject("sprint");
            n.sprintStride = num(q, "stride", n.sprintStride);
            n.sprintStepSeconds = Math.max(0.3, num(q, "stepSeconds", n.sprintStepSeconds));
            n.airSeconds =
                    KinematicRig.clamp(
                            num(q, "airSeconds", n.airSeconds), 0, 0.12 * n.sprintStepSeconds);
            n.sprintStepHeight = num(q, "stepHeight", n.sprintStepHeight);
            n.sprintTurn = KinematicRig.clamp(num(q, "turnPerStepDegrees", n.sprintTurn), 2, 40);
            n.sprintLean = KinematicRig.clamp(num(q, "leanDegrees", n.sprintLean), 0, 25);
            n.hop = Math.min(0.95, num(q, "hopBlocks", n.hop));
            n.sprintHead = num(q, "headDegrees", n.sprintHead);
            n.sprintArmForward = Math.min(22, num(q, "armForwardDegrees", n.sprintArmForward));
            n.sprintArmBack = num(q, "armBackDegrees", n.sprintArmBack);
            n.sprintElbow = Math.min(34, num(q, "elbowDegrees", n.sprintElbow));
            n.sprintSeconds = num(q, "seconds", n.sprintSeconds);
            n.tiredSeconds = num(q, "tiredSeconds", n.tiredSeconds);
            n.sprintGap = num(q, "fromBlocks", n.sprintGap);
        }
    }

    static Nums nums(TitanSpecies k) {
        if (k == TitanSpecies.GOLEM) return GOLEM;
        return KINDS.computeIfAbsent(
                k.id(),
                id -> {
                    Nums n = GOLEM.copy();
                    try (InputStream in =
                            BipedalWalker.class.getResourceAsStream(
                                    "/titans/moves/" + id + ".json")) {
                        if (in != null) {
                            JsonObject o =
                                    JsonParser.parseReader(
                                                    new InputStreamReader(
                                                            in, StandardCharsets.UTF_8))
                                            .getAsJsonObject();
                            if (o.has("gait")) {
                                read(o.getAsJsonObject("gait"), n);
                                TitanEngine.log(
                                        "gait of "
                                                + id
                                                + ": stride "
                                                + n.stride
                                                + " blocks, "
                                                + n.stepSeconds
                                                + " s per step at scale 1");
                            }
                        }
                    } catch (Exception e) {
                        TitanEngine.log(
                                "moves/"
                                        + id
                                        + ".json: its gait failed to load ("
                                        + e
                                        + "); it walks as the Golem does");
                    }
                    return n;
                });
    }

    private static double num(JsonObject o, String k, double d) {
        return MoveLibrary.num(o, k, d);
    }

    @Override
    public void hurries() {
        hurry = true;
    }

    private final Vector3d reel = new Vector3d();
    private double reelAt = 1, reelFor = 1;

    @Override
    public double reels(Vector3d way, double blocks) {
        if (!started
                || mode != Mode.STAND
                || learn.missing()
                || learn.stumbling()
                || action != null
                || bow > 0) return 0;
        run = Math.min(run, 0.05);
        reel.set(way).mul(blocks);
        reelAt = 0;
        reelFor = 1.25 * Math.sqrt(scale);
        Vector3d w = new Vector3d(way).normalize();
        reflex.thrown(
                new Vector3d(
                        w.x * Math.cos(yaw) - w.z * Math.sin(yaw),
                        0,
                        w.x * Math.sin(yaw) + w.z * Math.cos(yaw)),
                reelFor);
        reelSteps = 0;
        wait = 0;
        hurry = true;
        return reelFor;
    }

    private int reelSteps = 2;

    @Nullable
    private Limb catches(@Nullable Limb just) {
        if (reelAt >= reelFor || reelSteps >= 2 || mode != Mode.STAND || supports.size() < 2)
            return null;
        Limb a = supports.get(0), b = supports.get(1);
        if (reelSteps > 0 && just != null) return a == just ? b : a;
        double left = reel.x * Math.cos(yaw) - reel.z * Math.sin(yaw);
        return left > 0 == a.upper.offset.x > 0 ? a : b;
    }

    private static double given(double u) {
        return KinematicRig.ease(Math.pow(u, 0.65));
    }

    private void reel(double dt) {
        if (reelAt >= reelFor) return;
        double was = given(reelAt / reelFor);
        reelAt = Math.min(reelFor, reelAt + dt);
        c.fma(given(reelAt / reelFor) - was, reel);
        hurry = true;
    }

    @Override
    public boolean flat() {
        return flat;
    }

    @Override
    public double speed() {
        return v.x;
    }

    public BipedalWalker(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, "head");
        use(nums(g.kind));
        hasArms = partOrNull(g, "arm_l_upper") != null && partOrNull(g, "arm_r_upper") != null;
        legL = leg(g, bone, "l");
        legR = leg(g, bone, "r");
        armL = arm(g, bone, "l", root);
        armR = arm(g, bone, "r", root);
        legs = new Limb[] {legL, legR};
        arms = new Limb[] {armL, armR};
        legLen = (legL.len + legR.len) / 2;
        pelvis = new Vector3d(legL.upper.offset).add(legR.upper.offset).mul(0.5);
        TitanShape.Part torso = g.parts.get(0);
        TitanShape.V t = g.joint(torso);
        restHeight = t.y() + pelvis.y;
        pace = stepSeconds * Math.pow(Math.max(0.1, legLen / LEG), 0.70);
        rng = new Random(seed);
        phase0 = rng.nextDouble() * 100;
        uneven = rng.nextBoolean() ? 1 : -1;
        armRoom(g, armL, "l");
        armRoom(g, armR, "r");
        learn = new CombatLearning(this, seed);
        hands = new HandPlacementController(this);
    }

    private static TitanShape.Part part(TitanShape g, String name) {
        for (TitanShape.Part q : g.parts) if (q.name.equals(name)) return q;
        throw new IllegalArgumentException(name);
    }

    private static @Nullable TitanShape.Part partOrNull(TitanShape g, String name) {
        for (TitanShape.Part q : g.parts) if (q.name.equals(name)) return q;
        return null;
    }

    private static Limb leg(TitanShape g, Function<String, Bone> bone, String sd) {
        TitanShape.Part f = part(g, "leg_" + sd + "_foot");
        TitanShape.V j = g.joint(f);
        double lo = 99, hi = -99, w = 0;
        for (long k : f.vox.keySet())
            if (TitanShape.ky(k) <= g.scale) {
                lo = Math.min(lo, TitanShape.kz(k) - j.z());
                hi = Math.max(hi, TitanShape.kz(k) + 1 - j.z());
                w = Math.max(w, Math.abs(TitanShape.kx(k) + 0.5 - j.x()));
            }
        return new Limb(
                bone.apply("leg_" + sd + "_upper"),
                bone.apply("leg_" + sd + "_lower"),
                bone.apply("leg_" + sd + "_foot"),
                null,
                -j.y(),
                lo,
                hi,
                w);
    }

    private static Limb arm(TitanShape g, Function<String, Bone> bone, String sd, Bone root) {
        TitanShape.Part f = partOrNull(g, "arm_" + sd + "_lower");
        if (f == null) {
            Bone u =
                    new Bone(
                            "arm_" + sd + "_upper",
                            root,
                            new Vector3d(sd.equals("l") ? 1 : -1, 0, 0),
                            new Quaterniond(),
                            () -> false);
            Bone l =
                    new Bone(
                            "arm_" + sd + "_lower",
                            u,
                            new Vector3d(0, -1, 0.2),
                            new Quaterniond(),
                            () -> false);
            return new Limb(u, l, null, new Vector3d(0, -1, -0.2), 0, 0, 0, 1);
        }
        TitanShape.V j = g.joint(f);
        int lo = TitanShape.bounds(f)[1];
        double x = 0, z = 0, n = 0;
        for (long k : f.vox.keySet())
            if (TitanShape.ky(k) <= lo + 2 * g.scale) {
                x += TitanShape.kx(k) + 0.5;
                z += TitanShape.kz(k) + 0.5;
                n++;
            }
        return new Limb(
                bone.apply("arm_" + sd + "_upper"),
                bone.apply("arm_" + sd + "_lower"),
                null,
                new Vector3d(x / n - j.x(), lo + 0.3 * g.scale - j.y(), z / n - j.z()),
                0,
                0,
                0,
                2 * g.scale);
    }

    private static void armRoom(TitanShape g, Limb l, String sd) {
        TitanShape.Part ua = partOrNull(g, "arm_" + sd + "_upper"),
                fa = partOrNull(g, "arm_" + sd + "_lower");
        if (ua == null || fa == null) return;
        TitanShape.Part torso = g.parts.get(0);
        int rest = cuts(g, torso, ua, fa, 0);
        l.maxForward = l.maxBack = 60;
        for (int a = 3; a <= 60 && l.maxForward == 60; a += 3)
            if (cuts(g, torso, ua, fa, -a) > rest + 6 * g.scale * g.scale)
                l.maxForward = Math.max(20, a - 3);
        for (int a = 3; a <= 60 && l.maxBack == 60; a += 3)
            if (cuts(g, torso, ua, fa, a) > rest + 6 * g.scale * g.scale)
                l.maxBack = Math.max(20, a - 3);
    }

    private static int cuts(
            TitanShape g,
            TitanShape.Part torso,
            TitanShape.Part ua,
            TitanShape.Part fa,
            double degrees) {
        TitanShape.V j = g.joint(ua);
        Quaterniond q = new Quaterniond().rotateX(Math.toRadians(degrees));
        Vector3d v = new Vector3d();
        double near = 9 * g.scale;
        int n = 0;
        for (TitanShape.Part p : new TitanShape.Part[] {ua, fa})
            for (long k : p.vox.keySet()) {
                q.transform(
                        v.set(
                                TitanShape.kx(k) + 0.5 - j.x(),
                                TitanShape.ky(k) + 0.5 - j.y(),
                                TitanShape.kz(k) + 0.5 - j.z()));
                if (v.length() > near
                        && torso.vox.containsKey(
                                TitanShape.key(
                                        (int) Math.floor(v.x + j.x()),
                                        (int) Math.floor(v.y + j.y()),
                                        (int) Math.floor(v.z + j.z())))) n++;
            }
        return n;
    }

    private List<Member> members;

    @Override
    public List<Member> members() {
        if (members == null)
            members =
                    hasArms
                            ? List.of(
                                    member("left leg", legL),
                                    member("right leg", legR),
                                    member("left arm", armL),
                                    member("right arm", armR))
                            : List.of(member("left leg", legL), member("right leg", legR));
        return members;
    }

    private static Member member(String what, Limb l) {
        return new Member(
                what,
                l.end != null
                        ? new Bone[] {l.upper, l.lower, l.end}
                        : new Bone[] {l.upper, l.lower},
                l,
                Math.signum(l.upper.offset.x),
                l.end != null,
                l.end == null);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(pelvis)).add(root.pos);
    }

    @Override
    public String posture() {
        return mode.toString();
    }

    @Override
    public boolean upright() {
        return mode == Mode.STAND;
    }

    @Override
    public boolean limps() {
        return mode == Mode.KNEEL;
    }

    @Override
    public boolean whole() {
        return mode == Mode.STAND
                && legL.alive()
                && legR.alive()
                && (!hasArms || armL.alive() || armR.alive());
    }

    @Override
    public double follows() {
        return followDistance;
    }

    @Override
    public double followSlack() {
        return followSlack;
    }

    @Override
    public Fall falls(Member lost) {
        Limb l = lost.limb();
        boolean bare = !(l == legL ? legR : legL).alive();
        Limb hand =
                bare ? null : l == legL ? armL.alive() ? armL : armR : armR.alive() ? armR : armL;
        boolean flat = bare || !hand.alive();
        return new Fall(
                bare,
                flat,
                flat
                        ? "falls flat on its front"
                        : "catches itself on its "
                                + (hand == armL ? "left" : "right")
                                + " hand and the knee");
    }

    @Override
    public String cannot(MoveLibrary.Move m) {
        if (!legL.alive() || !legR.alive() || mode != Mode.STAND)
            return "that needs both legs; without them it makes up its own ("
                    + ImprovisedAttacks.NAMES
                    + ")";
        if (m.usesArm() && !armL.alive() && !armR.alive()) return "it has no arm left";
        if (m.toss != null && m.toss.two && (!armL.alive() || !armR.alive()))
            return "it needs both hands for that";
        return null;
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        double a = KinematicRig.wrap(Math.atan2(at.x - c.x, at.z - c.z) - yaw);
        return new KeyframedAttack(m, this, a > 0 ? armL.alive() : !armR.alive(), at);
    }

    @Override
    public java.util.Set<String> madeUp() {
        return ImprovisedAttacks.NAMES;
    }

    @Override
    public List<ImprovisedAttacks.Plan> plans(
            Vector3d target, boolean rider, Ground world, Random rng) {
        return ImprovisedAttacks.plans(this, target, rider, world, rng);
    }

    @Override
    public List<ImprovisedAttacks.Slap> slaps(Vector3d spot, String part, Random rng) {
        return ImprovisedAttacks.slaps(this, spot, part, rng);
    }

    @Override
    public TitanAttack start(ImprovisedAttacks.Plan p, Vector3d at) {
        return ImprovisedAttacks.start(this, p, at);
    }

    @Override
    public List<ImprovisedAttacks.Plan> air(String what, Vector3d at, java.util.Random rng) {
        return ImprovisedAttacks.air(this, what, at, rng);
    }

    @Override
    @javax.annotation.Nullable
    public ImprovisedAttacks.Plan dive(java.util.Random rng) {
        return mode == Mode.CRAWL || lying() ? null : ImprovisedAttacks.dive(rng);
    }

    @Override
    public void lies(double seconds) {
        if (down > 0 && mode == Mode.CRAWL) down = seconds;
    }

    @Override
    public double comes() {
        return ImprovisedAttacks.comes(this);
    }

    @Override
    public boolean ready() {
        return started
                && !learn.stumbling()
                && phase == Phase.IDLE
                && !moving
                && run < 0.02
                && Math.abs(turn.x) < 0.03
                && (mode != Mode.CRAWL || flat && rolling == null && push <= 0)
                && bow <= 0
                && hands.settled()
                && noneSwings();
    }

    private boolean noneSwings() {
        for (Limb l : supports) if (l.swinging || l.loose || l.groundRef == RECHECK) return false;
        return true;
    }

    @Override
    public boolean standing() {
        return started
                && !learn.stumbling()
                && phase == Phase.IDLE
                && !moving
                && mode == Mode.STAND
                && bow <= 0
                && run < 0.02
                && Math.abs(turn.x) < 0.02
                && !legL.swinging
                && !legR.swinging;
    }

    public boolean readyToStrike() {
        if (!started || learn.stumbling() || moving || mode != Mode.STAND || bow > 0) return false;
        if (!legL.swinging && !legR.swinging && run < 0.42 && Math.abs(turn.x) < 0.38) {
            if (phase != Phase.IDLE) {
                phase = Phase.IDLE;
                stepping = null;
                first = true;
                side.plan(0, 0.35 * stepPace());
            }
            return true;
        }
        return false;
    }

    @Override
    public void plant() {
        planting = 0.3;
    }

    private double planting;
    private int shuffles;

    @Override
    public String stance() {
        return mode
                + " "
                + phase
                + (stepping == null ? "" : ", " + stepping.upper.name + " in the air")
                + String.format(
                        ", run %.2f, turn %.2f, %d steps on the spot", run, turn.x, shuffles)
                + (learn.stumbling() ? ", stumbling" : "");
    }

    @Override
    public double yaw() {
        return yaw;
    }

    @Override
    public Vector3d centre() {
        return c;
    }

    @Override
    public double groundY() {
        return ground.x;
    }

    public double hipHeight() {
        return height.x;
    }

    void start() {
        started = true;
        for (Bone b :
                new Bone[] {
                    head,
                    legL.upper,
                    legL.lower,
                    legL.end,
                    legR.upper,
                    legR.lower,
                    legR.end,
                    armL.upper,
                    armL.lower,
                    armR.upper,
                    armR.lower
                }) {
            b.follow();
            b.read();
        }
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1)),
                p = root.rot.transform(new Vector3d(pelvis)).add(root.pos);
        Vector3d up = root.rot.transform(new Vector3d(0, 1, 0));
        flat = up.y < 0.6;
        yaw = flat ? Math.atan2(up.x, up.z) : Math.atan2(f.x, f.z);
        c.set(p.x, 0, p.z);
        spin = spinV = 0;
        rolling = null;
        push = bow = 0;
        hands.clear();
        if (flat) {
            lieGoal = Math.atan2(Math.hypot(up.x, up.z), up.y);
            pitch.set(lieGoal);
            roll.set(0);
            twist.set(0);
            Vector3d z =
                    new Quaterniond()
                            .rotateX(-lieGoal)
                            .rotateY(-yaw)
                            .mul(root.rot)
                            .transform(new Vector3d(0, 0, 1));
            spin = Math.atan2(z.x, z.z);
            mode = Mode.CRAWL;
        } else {
            Vector3d e =
                    new Quaterniond()
                            .rotationY(-yaw)
                            .mul(root.rot)
                            .getEulerAnglesYXZ(new Vector3d());
            pitch.set(e.x);
            roll.set(e.z);
            twist.set(e.y);
        }
        v.set(0);
        turn.set(0);
        side.set(0);
        calm.set(0);
        throttle.set(1);
        reachOut.set(0);
        height.set(p.y);
        double g = 0;
        for (Limb l : legs) {
            l.capture();
            g += l.at.y / 2;
        }
        for (Limb l : arms) l.capture();
        ground.set(g);
        unchecked = true;
        for (Limb l : supports) l.support = false;
        phase = Phase.IDLE;
        stepping = last = landing = null;
        first = true;
        hurry = false;
        sinceContact = 99;
        run = air = 0;
        supports.clear();
    }

    @Override
    public String cues() {
        return "stomp2, relief, finish, lookdown";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "stomp2" -> {
                if (action != null) {
                    pendingStomp2 = true;
                    halt();
                    return "queues stomp2 after current swing";
                }
                act = 1;
                actT = 0;
                actCount = 0;
                actJumpLaunched = false;
                pendingStomp2 = false;
                halt();
                for (Limb l : legs) if (l.alive() && l.swinging) l.capture();
                return "leaps and stomps with both feet twice";
            }
            case "relief" -> {
                act = 2;
                actT = 0;
                actCount = 0;
                actSway = 0;
                actEmit = 0;
                halt();
                for (Limb l : arms) if (l.upper.alive()) l.capture();
                return "takes a wide relief stance";
            }
            case "finish" -> {
                act = 3;
                actT = 0;
                actCount = 0;
                return "shivers and finishes";
            }
            case "lookdown" -> {
                act = 5;
                actT = 0;
                actCount = 0;
                halt();
                return "peers down at its feet";
            }
            case "live" -> {
                act = 0;
                actT = 0;
                actCount = 0;
                actSway = 0;
                return "back to normal";
            }
            default -> {
                return null;
            }
        }
    }

    @Override
    void tick(double dt, Ground world) {
        world = beyond(world);
        if (!started) start();
        dt = KinematicRig.clamp(dt, 1e-3, 0.1);
        time += dt;
        sinceContact += dt;
        wait -= dt;
        sinceCheck += dt;
        down -= dt;
        planting -= dt;
        learn.tick(dt);
        choose(dt);
        if (action != null) action.tick(dt, world);
        if (act != 0) tickAct(dt, world);
        steer(dt, world);
        backOff(dt);
        reel(dt);
        double kbX = c.x, kbZ = c.z;
        if (drainKnockback(dt, c)) {
            double sdx = c.x - kbX, sdz = c.z - kbZ;
            for (Limb l : supports)
                if (l.alive() && !l.swinging) {
                    l.at.x += sdx * 0.30;
                    l.at.z += sdz * 0.30;
                    double gy = world.top(l.at.x, l.at.z, ground.x);
                    if (!Double.isNaN(gy)) l.at.y = gy;
                }
            hurry = true;
        }
        if (pendingStomp2 && action == null && act == 0) {
            pendingStomp2 = false;
            act = 1;
            actT = 0;
            actCount = 0;
            actJumpLaunched = false;
            halt();
            for (Limb l : legs) if (l.alive() && l.swinging) l.capture();
        }
        if (act == 0) step(dt, world);
        if (mode == Mode.STAND && !phys.airborne && !phys.tipping) {
            for (Limb l : supports) {
                if (l.alive() && !l.swinging && l.contact && !l.loose && !l.busy) {
                    double liveG = world.top(l.at.x, l.at.z, l.at.y);
                    if (!Double.isNaN(liveG)
                            && liveG < l.at.y - 0.04
                            && l.at.y - liveG <= Math.max(8.5, 9.0 * scale)) {
                        l.at.y = KinematicRig.lerp(l.at.y, liveG, 1 - Math.exp(-18 * dt));
                        l.groundRef = l.at.y;
                    }
                }
            }
        }
        body(dt, world);
        hands.tick(dt, world);
        limbs(dt, world);
    }

    private void tickAct(double dt, Ground world) {
        if (act == 1) {
            double jd = jumpDur(), airDur = 0.50 * jd, hopFwd = 3.0 * scale;
            if (!actJumpLaunched
                    && actT >= 0.24 * jd
                    && mode == Mode.STAND
                    && legL.alive()
                    && legR.alive()) {
                actJumpLaunched = true;
                double landX = c.x + Math.sin(yaw) * hopFwd, landZ = c.z + Math.cos(yaw) * hopFwd;
                for (Limb f : legs) {
                    Vector3d to = home(f, landX, landZ, yaw, 0);
                    double gy = world.top(to.x, to.z, ground.x);
                    to.y = Double.isNaN(gy) ? f.at.y : gy;
                    f.quick = 0;
                    f.swing(
                            to,
                            new Quaterniond().rotationY(yaw),
                            Math.max(f.at.y, to.y) + 14.0 * scale,
                            airDur,
                            0.06,
                            Math.toRadians(8),
                            0,
                            0);
                }
            }
            if (actJumpLaunched && actT < 0.74 * jd) {
                double step = (hopFwd / airDur) * dt;
                c.x += Math.sin(yaw) * step;
                c.z += Math.cos(yaw) * step;
            }
            for (Limb l : legs) {
                boolean was = l.swinging && !l.contact;
                l.advance(dt);
                if (was && l.contact) {
                    sinceContact = 0;
                    if (onFootLanded != null) onFootLanded.accept(l, 3.5);
                }
            }
            actT += dt;
            if (actT >= jd) {
                actT = 0;
                actJumpLaunched = false;
                if (++actCount >= 2) act = 0;
            }
        } else if (act == 2) {
            if (mode == Mode.STAND && legL.alive() && legR.alive()) {
                if (actCount == 0) {
                    actCount = 1;
                    plantWide(legL, world);
                } else if (actCount == 1 && actT >= 0.44) {
                    actCount = 2;
                    plantWide(legR, world);
                }
            }
            for (Limb l : legs) {
                boolean was = l.swinging && !l.contact;
                l.advance(dt);
                if (was && l.contact) {
                    sinceContact = 0;
                    if (onFootLanded != null) onFootLanded.accept(l, 0.6);
                }
            }
            actT += dt;
            double sw = Math.max(0, actT - 1.15);
            actSway =
                    Math.toRadians(22)
                            * KinematicRig.ease(Math.min(1, sw / 0.45))
                            * Math.sin(sw * 2.05);
        } else if (act == 3) {
            for (Limb l : legs) l.advance(dt);
            actT += dt;
            actSway *= Math.exp(-5.5 * dt);
            if (actT >= 1.55) {
                act = 4;
                actT = 0;
                actSway = 0;
            }
        } else if (act == 4) {
            if (hasGoal) act = 0;
        } else if (act == 5) {
            for (Limb l : legs) l.advance(dt);
            actT += dt;
            if (actT >= 3.4) act = 0;
        }
    }

    private void plantWide(Limb l, Ground world) {
        Vector3d to = home(l, c.x, c.z, yaw, 0);
        double side = Math.signum(l.upper.offset.x) * 3.8 * scale;
        to.x += side * Math.cos(yaw);
        to.z -= side * Math.sin(yaw);
        double gy = world.top(to.x, to.z, ground.x);
        to.y = Double.isNaN(gy) ? l.at.y : gy;
        l.swing(
                to,
                new Quaterniond()
                        .rotationY(yaw + Math.signum(l.upper.offset.x) * Math.toRadians(12)),
                Math.max(l.at.y, to.y) + stepHeight * 0.7 * scale,
                0.42,
                0.05,
                Math.toRadians(10),
                0,
                0);
    }

    private void choose(double dt) {
        List<Limb> now = new ArrayList<>();
        if (down <= 0 || mode != Mode.CRAWL && !dropped)
            for (Limb l : legs) if (l.alive()) now.add(l);
        boolean rises = false;
        if (mode == Mode.CRAWL) {
            boolean can = now.size() == 2 || now.size() == 1 && (armL.alive() || armR.alive());
            if (can && !prone() && flat && rolling == null && action == null) turnOver();
            if (push > 0
                    ? !can || !flat || !prone()
                    : !can
                            || !flat
                            || !prone()
                            || action != null
                            || !hands.settled()
                            || stepping != null
                            || learn.still()
                            || armL.swinging
                            || armR.swinging) push = Math.max(0, push - 2 * dt / Math.sqrt(scale));
            else {
                if (push <= 0) chestMost = Math.toRadians(armL.alive() || armR.alive() ? 34 : 8);
                else if (hands.stretched() > 0.95)
                    chestMost =
                            Math.min(
                                    chestMost,
                                    chest()
                                            / Math.max(
                                                    0.05,
                                                    KinematicRig.ease(
                                                            Math.min(
                                                                    1,
                                                                    push
                                                                            + dt
                                                                                    / Math.sqrt(
                                                                                            scale)))));
                push += dt / ((armL.alive() || armR.alive() ? 1.5 : 0.5) * Math.sqrt(scale));
            }
            if (push < 1) now.clear();
            else {
                hands.hold();
                pitch.x -= chest();
                push = 0;
                rises = true;
            }
        } else if (push > 0) push = 0;
        dropped = false;
        Mode m = now.size() == 2 ? Mode.STAND : Mode.CRAWL;
        if (now.size() == 1) {
            Limb far = now.get(0) == legL ? armR : armL, near = now.get(0) == legL ? armL : armR;
            Limb hand = far.alive() ? far : near.alive() ? near : null;
            if (hand != null) {
                now.add(hand);
                m = Mode.KNEEL;
            } else now.clear();
        }
        if (now.isEmpty() && (mode != Mode.CRAWL || prone()))
            for (Limb l : arms) if (l.alive()) now.add(l);
        if (rises) bow = 6 * pace;
        boolean was = !supports.isEmpty() || mode != Mode.STAND;
        if (!now.equals(supports)) {
            for (Limb l : now)
                if (!supports.contains(l)) {
                    if (was && !hands.has(l)) l.capture();
                    l.support = true;
                    if (was && !hands.has(l)) {
                        l.groundRef = RECHECK;
                        l.loose = l.end == null;
                    }
                }
            for (Limb l : supports)
                if (!now.contains(l)) {
                    l.support = false;
                    l.swinging = false;
                    for (Bone b : new Bone[] {l.upper, l.lower, l.end}) if (b != null) b.read();
                }
            supports.clear();
            supports.addAll(now);
            if (stepping != null && !now.contains(stepping)) {
                stepping = null;
                phase = Phase.IDLE;
                first = true;
            }
            if (last != null && !now.contains(last)) last = null;
            landing = null;
        }
        if (m != mode) {
            if (was) log.accept("now " + m + " on " + names(now));
            mode = m;
            hurry = was;
            if (m == Mode.CRAWL) {
                stepping = landing = null;
                phase = Phase.IDLE;
                first = true;
                for (Limb l : supports)
                    if (l.swinging) {
                        l.capture();
                        l.groundRef = RECHECK;
                        l.loose = true;
                    }
                Vector3d p = root.rot.transform(new Vector3d(pelvis)).add(root.pos);
                c.set(p.x, 0, p.z);
                height.x = p.y;
                flat = false;
                if (learn.stumbling()) toppling = 4.2;
                lieGoal = Math.toRadians(88);
            } else toppling = 3.4;
        }
    }

    private double chestMost;
    private double push, bow;
    final HandPlacementController hands;

    private double chest() {
        return KinematicRig.ease(push) * chestMost;
    }

    void rests() {
        shuffles = 9;
    }

    @Override
    public boolean rights() {
        return push > 0 || bow > 0 || mode == Mode.CRAWL && !flat;
    }

    boolean rises() {
        return bow > 0;
    }

    double[] around(Bone bone, Vector3d axis) {
        hull(new ArrayList<>());
        for (Hull h : hulls)
            if (h.bone() == bone) {
                double[] d = new double[h.pts().length];
                for (int i = 0; i < d.length; i++) {
                    Vector3d p = new Vector3d(h.pts()[i][0], h.pts()[i][1], h.pts()[i][2]);
                    d[i] = p.sub(new Vector3d(axis).mul(p.dot(axis))).length();
                }
                Arrays.sort(d);
                return d;
            }
        return new double[0];
    }

    private static String names(List<Limb> l) {
        StringBuilder b = new StringBuilder();
        for (Limb x : l)
            b.append(b.isEmpty() ? "" : ", ").append((x.end != null ? x.end : x.lower).name);
        return b.isEmpty() ? "its belly" : b.toString();
    }

    private double stepPace() {
        return pace
                * (mode == Mode.STAND
                        ? KinematicRig.lerp(1, sprintStepSeconds / stepSeconds, run)
                        : mode == Mode.KNEEL ? 1.1 : 1.25);
    }

    private double gap() {
        return mode == Mode.STAND
                ? KinematicRig.lerp(
                        0.35 * stepPace(),
                        -airSeconds * Math.sqrt(legLen / LEG),
                        KinematicRig.ease(run))
                : 0.35 * stepPace();
    }

    private double sprintSpeed() {
        return sprintStride * legLen / LEG / (pace * sprintStepSeconds / stepSeconds);
    }

    private double topSpeed() {
        return KinematicRig.lerp(walkSpeed(), sprintSpeed(), mode == Mode.STAND ? run : 0)
                * (1 - 0.3 * puff.x);
    }

    private double learning = 1;

    private double walkSpeed() {
        if (supports.isEmpty()) return 0;
        return Math.min(stride * legLen / LEG, maxStride * legLen)
                / pace
                * (mode == Mode.STAND
                        ? 1
                        : mode == Mode.KNEEL ? 0.45 : supports.size() == 2 ? 0.35 : 0.2);
    }

    private double fast() {
        double s = topSpeed();
        return s > 0 ? KinematicRig.clamp(v.x / s, 0, 1) : 0;
    }

    private double brake() {
        return topSpeed() / (KinematicRig.lerp(1.6, hasGoal ? 2.6 : 1.7, run) * stepPace());
    }

    private double toGoal() {
        return Math.hypot(goal.x - c.x, goal.z - c.z);
    }

    double goalAngle() {
        return hasGoal && toGoal() > 1e-3
                ? KinematicRig.wrap(Math.atan2(goal.x - c.x, goal.z - c.z) + round - yaw)
                : 0;
    }

    private final GroundPhysics.State phys = new GroundPhysics.State(4);
    private double smooth = 1, sinceLook = 9;

    private double smooth(Ground world) {
        double sn = Math.sin(yaw + 0.5 * turn.x),
                k = Math.cos(yaw + 0.5 * turn.x),
                reach = 1.6 * legLen + 2.2 * pace * v.x,
                part = 0.3 * legLen,
                worst = 0;
        double[] last = {Double.NaN, Double.NaN, Double.NaN};
        for (double d = -part; d < reach; d += part)
            for (int e = -1; e <= 1; e++) {
                double side = e * 0.35 * legLen,
                        y = world.top(c.x + sn * d + side * k, c.z + k * d - side * sn, ground.x);
                if (Double.isNaN(y)) {
                    if (d < 1.6 * legLen) worst = 9;
                    continue;
                }
                if (!Double.isNaN(last[e + 1]))
                    worst = Math.max(worst, Math.abs(y - last[e + 1]) / scale);
                last[e + 1] = y;
            }
        return 1 - KinematicRig.ease((worst - runsOver) / runsOver);
    }

    static double runsOver = 1.7;

    private void gait(double dt, double dist, double err) {
        tired -= dt;
        double want = 0, fast = sprintSpeed(), slow = walkSpeed();
        if (sprint
                && learn.runs()
                && moving
                && mode == Mode.STAND
                && tired <= 0
                && action == null
                && fast > slow) {
            double v =
                    Math.min(fast, Math.sqrt(2 * fast / (2.6 * pace) * Math.max(0, dist)))
                            * KinematicRig.ease((Math.cos(err) - 0.35) / 0.5);
            want = Math.min(smooth, KinematicRig.clamp((v - slow) / (fast - slow), 0, 1));
        }
        if (mode != Mode.STAND) run = 0;
        run +=
                KinematicRig.clamp(
                        want - run,
                        -dt / ((hasGoal ? 2 : 1.1) * pace),
                        dt / (2.6 * pace * (carries ? 1.8 : 1)));
        ran = Math.max(0, ran + dt * (run > 0.85 ? 1 : run > 0.4 ? 0 : -0.5));
        if (ran > sprintSeconds) {
            ran = 0;
            tired = tiredSeconds + 2 * pace;
            log.accept("out of breath");
        }
    }

    private void steer(double dt, Ground world) {
        learning += (Math.max(0.02, learn.speed()) - learning) * Math.min(1, 3 * dt / pace);
        double dist = toGoal() - stopAt;
        if (mode == Mode.CRAWL && (rolling != null || !flat || push > 0) || bow > 0) moving = false;
        else if (mode == Mode.CRAWL
                && hasGoal
                && action == null
                && !prone()
                && dist > Math.max(0.8 * scale, slack)) turnOver();
        if (!hasGoal) moving = false;
        else if (!moving && dist > Math.max(0.8 * scale, slack)) moving = true;
        else if (moving && dist < 0.3 * scale) {
            moving = false;
            if (stopAt == 0) {
                hasGoal = false;
                log.accept("arrived");
            }
        }
        double err = moving || stopAt > 0 ? goalAngle() : 0;
        if (!moving && phase == Phase.IDLE && Math.abs(err) < Math.toRadians(faceWithin)
                || action != null) err = 0;
        if (sprint && mode == Mode.STAND && (sinceLook += dt) > 0.25) {
            sinceLook = 0;
            smooth = smooth(world);
        }
        gait(dt, dist, err);
        double T = stepPace(),
                maxTurn =
                        Math.toRadians(
                                        KinematicRig.lerp(
                                                turnPerStep * (mode == Mode.STAND ? brisk : 1),
                                                sprintTurn,
                                                run))
                                / T;
        boolean go = phase != Phase.IDLE && !(first && phase == Phase.SHIFT);
        double newTurn =
                supports.isEmpty() ? 0 : KinematicRig.clamp(err * 1.5 / T, -maxTurn, maxTurn);
        double newV =
                moving && action == null
                        ? Math.min(
                                        topSpeed() * learning,
                                        Math.sqrt(2 * brake() * Math.max(0, dist)))
                                * KinematicRig.ease((Math.cos(err) - 0.35) / 0.5)
                        : 0;
        if (run > 0.02 && mode == Mode.STAND) {
            double most = 1.25 * sprintSpeed() / (2.6 * pace * (carries ? 1.8 : 1)) * dt,
                    round = Math.toRadians(sprintTurn) / (pace * pace) * 1.5 * dt;
            newV = KinematicRig.clamp(newV, wantV - (hasGoal ? 1 : 1.7) * most, wantV + 2 * most);
            newTurn = KinematicRig.clamp(newTurn, wantTurn - round, wantTurn + round);
        }
        wantV = newV;
        wantTurn = newTurn;
        double far = 0;
        for (Limb l : supports)
            if (!l.swinging)
                far =
                        Math.max(
                                far,
                                Math.hypot(l.at.x - l.upper.pos.x, l.at.z - l.upper.pos.z) / l.len
                                        - (mode == Mode.STAND ? 0 : 0.25));
        if (stuck > 0) far += 0.3 * v.x * T / legLen;
        throttle.to(1 - KinematicRig.ease((far - 0.54) / 0.12), 8 / T, dt);
        v.to(
                go ? wantV * throttle.x : 0,
                (go ? far > 0.66 && run < 0.02 && mode == Mode.STAND ? 12 : 3.4 : 6) / T,
                dt);
        turn.to(go ? wantTurn * throttle.x : 0, 5 * inertiaScale() / stepSeconds, dt);
        reachOut.to(phase == Phase.SWING ? 1 : 0, 7 / T, dt);
        double k =
                mode == Mode.CRAWL
                        ? 1.6 - 1.4 * reachOut.x
                        : 1
                                + (1 - run)
                                        * (0.16
                                                        * (phase == Phase.SWING
                                                                ? KinematicRig.bump(stepping.u())
                                                                : 0)
                                                - 0.06);
        yaw = KinematicRig.wrap(yaw + turn.x * dt);
        if (phys.airborne || phys.tipping || phys.stunned()) {
            v.x *= Math.exp(-8 * dt);
        }
        if (recoilTimer > 0) {
            double rf = recoilDtFactor(dt);
            if (knockVel.lengthSquared() > 0.25 && recoilTimer > 0.05 && v.x > 0) v.x = 0;
            else v.x = Math.min(v.x, Math.max(v.x * 0.94, wantV * Math.max(0.68, rf)));
        }
        double dx = Math.sin(yaw) * v.x * k * dt;
        double dz = Math.cos(yaw) * v.x * k * dt;
        if (!phys.airborne && rock != null) {
            double hw = Math.max(3.0, 0.35 * legLen);
            GroundPhysics.WallResult mv =
                    GroundPhysics.resolveHorizontal(
                            c,
                            dx,
                            dz,
                            yaw,
                            hw,
                            hw,
                            ground.x,
                            Math.max(2.0, climbs() * scale),
                            Math.max(10.0, restHeight * 1.4),
                            structureCrusher(),
                            rock,
                            clear);
            dx = mv.dx();
            dz = mv.dz();
            if (mv.blocked()) v.x *= Math.exp(-3.5 * dt);
        }
        c.x += dx;
        c.z += dz;
    }

    private Vector3d home(Limb l, double bx, double bz, double yw, double ahead) {
        double x, z;
        if (l.end == null && mode == Mode.CRAWL) {
            Vector3d o =
                    new Quaterniond()
                            .rotationY(-yaw)
                            .mul(root.rot)
                            .transform(new Vector3d(l.upper.offset).sub(pelvis));
            x = o.x + Math.signum(l.upper.offset.x) * 3 * scale;
            z = o.z + 0.42 * l.len;
        } else if (l.end != null) {
            x = l.upper.offset.x + l.a.x + l.b.x - pelvis.x;
            z = l.upper.offset.z + l.a.z + l.b.z - pelvis.z;
        } else {
            x = l.upper.offset.x - pelvis.x + Math.signum(l.upper.offset.x) * 2 * scale;
            z = l.upper.offset.z - pelvis.z + (mode == Mode.CRAWL ? 0.42 : 0.2) * l.len;
        }
        z += ahead;
        double s = Math.sin(yw), k = Math.cos(yw);
        return new Vector3d(bx + x * k + z * s, 0, bz - x * s + z * k);
    }

    private double off(Limb l) {
        if (l.busy) return 0;
        if (l.groundRef == RECHECK) return 99;
        Vector3d h = home(l, c.x, c.z, yaw, 0);
        double e = Math.hypot(h.x - l.at.x, h.z - l.at.z) / ((l.end == null ? 3 : 0.9) * scale);
        if (l.end != null) {
            Vector3d f = l.footRot.transform(new Vector3d(0, 0, 1));
            e =
                    Math.max(
                            e,
                            Math.abs(KinematicRig.wrap(Math.atan2(f.x, f.z) - yaw))
                                    / Math.toRadians(8));
        }
        return e;
    }

    private boolean turning() {
        return hasGoal
                && stopAt > 0
                && action == null
                && Math.abs(goalAngle())
                        > Math.toRadians(
                                phase == Phase.IDLE ? faceWithin : Math.min(8, faceWithin * 0.6));
    }

    private Limb next(Limb just) {
        if (supports.isEmpty()
                || dropped
                || mode == Mode.CRAWL && (!flat || learn.still() || push > 0)) return null;
        for (Limb l : supports)
            if (l.groundRef == RECHECK
                    && (l != just || phase == Phase.IDLE)
                    && !l.busy
                    && !hands.has(l)) return l;
        Limb save = catches(just);
        if (save != null) return save;
        if (moving || v.x > 0.12 * topSpeed() || turning()) {
            if (supports.size() == 1) return supports.get(0);
            Limb a = supports.get(0), b = supports.get(1);
            if (just != null) return a == just ? b : a;
            double s = Math.sin(yaw),
                    k = Math.cos(yaw),
                    za = a.at.x * s + a.at.z * k,
                    zb = b.at.x * s + b.at.z * k;
            if (Math.abs(za - zb) > 0.5 * scale) return za < zb ? a : b;
            return goalAngle() > 0 ? a : b;
        }
        if (shuffles >= (planting > 0 ? 1 : 4)) return null;
        double near = planting > 0 ? 2.5 : 1;
        Limb worst = null;
        for (Limb l : supports)
            if (l != just && off(l) > near && (worst == null || off(l) > off(worst))) worst = l;
        return worst != null ? worst : just != null && off(just) > 1.6 * near ? just : null;
    }

    private double vary(double k) {
        return 1 + k * (2 * rng.nextDouble() - 1);
    }

    private void begin(Limb l) {
        stepping = l;
        phase = Phase.SHIFT;
        t = 0;
        planned = false;
        double T = stepPace();
        for (Limb o : supports) hurry |= o.loose;
        hurry |= planting > 0 && learn.missing() && !moving;
        shiftTime = hurry ? 0.12 * T : first ? 0.5 * T : nextShift;
        swingTime =
                (T - Math.max(0, gap()))
                        * vary(0.06)
                        * (hurry ? learn.stumbling() ? 0.45 : 0.75 : 1)
                        * learn.rhythm(l == supports.get(0));
        if (catches(reelSteps == 0 ? null : last) == l) {
            reelSteps++;
            caught = l;
            shiftTime = 0.03 * T;
            swingTime = 0.42 * reelFor;
            side.plan(0, 0.3 * reelFor);
            return;
        }
        caught = null;
        if (first) lean(l, shiftTime);
    }

    @Nullable private Limb caught;

    private double weightShift() {
        return KinematicRig.clamp(
                sway * scale / Math.abs(legL.upper.offset.x + legL.a.x + legL.b.x - pelvis.x),
                0,
                0.8);
    }

    private void lean(Limb l, double seconds) {
        double x = 0;
        int n = 0;
        for (Limb o : supports)
            if (o != l) {
                Vector3d p = o.swinging ? o.target() : o.at;
                x += (p.x - c.x) * Math.cos(yaw) - (p.z - c.z) * Math.sin(yaw);
                n++;
            }
        side.plan(
                n == 0
                        ? 0
                        : weightShift()
                                * (1 - 0.55 * run)
                                * (mode == Mode.STAND ? 1 : mode == Mode.KNEEL ? 0.6 : 0)
                                * x
                                / n,
                seconds);
    }

    private void step(double dt, Ground world) {
        for (Limb l : supports) {
            boolean up = l.swinging && !l.contact;
            l.advance(dt);
            if (up && l.contact) {
                onFootLanded.accept(l, run);
                if (clear != null && l.end != null) {
                    GroundPhysics.FootSample sf =
                            GroundPhysics.sampleFoot(
                                    world, l.at.x, l.at.z, ground.x, yaw, l, 12.0 * scale);
                    if (sf.grounded() && sf.needsCrush())
                        clear.at(l.at.x, l.at.z, Math.max(1.3, l.half * 0.85), sf.y() + 0.5);
                }
            }
        }
        if (landing != null && landing.contact) {
            sinceContact = 0;
            last = landing;
            landing = null;
            double left = swingTime * (1 - stepping.u());
            air = KinematicRig.clamp(-gap(), 0, 0.8 * left);
            stance = Math.max(0.1, left - air);
        }
        if (learn.missing() && mode != Mode.STAND && (mode != Mode.CRAWL || flat && !learn.still()))
            for (Limb l : supports)
                if (l.end == null
                        && l.loose
                        && !l.swinging
                        && !l.busy
                        && l != stepping
                        && mode != Mode.CRAWL) {
                    double was = swingTime;
                    swingTime = 0.45 * stepPace() * vary(0.06);
                    lift(l, world);
                    swingTime = was;
                }
        if (phys.airborne) return;
        if (phase == Phase.IDLE) {
            if (wait > 0) return;
            if (!supports.isEmpty() && !phys.airborne) {
                Limb[] larr = supports.toArray(new Limb[0]);
                GroundPhysics.ContactFeedback fb =
                        GroundPhysics.probeStance(world, larr, ground.x, yaw, legLen * 0.95, false);
                if (fb.anyLostSupport()) {
                    for (int i = 0; i < larr.length; i++) {
                        GroundPhysics.FootContact fc = fb.feet()[i];
                        if (!fc.lostSupport()) continue;
                        larr[i].at.y =
                                Math.max(
                                        fc.supportY(),
                                        larr[i].at.y - GroundPhysics.GRAVITY * dt * 0.65);
                        larr[i].loose = true;
                        unchecked = true;
                    }
                    if (sinceCheck > 0.45) {
                        sinceCheck = 0;
                        log.accept(
                                String.format(
                                        "CONTACT FEEDBACK biped support=%d/%d drop=%.2f load=%.2f"
                                                + " grip=%.2f",
                                        fb.supportedCount(),
                                        larr.length,
                                        fb.maxDrop(),
                                        fb.loadPerFoot(),
                                        fb.avgGrip()));
                    }
                }
            }
            if (sinceCheck > 1 || unchecked) {
                sinceCheck = 0;
                for (Limb l : supports) {
                    if (l.groundRef == RECHECK || l.busy || l.sinking()) continue;
                    double g = footing(world, l, l.at.x, l.at.z, heading(l), l.at.y).y;
                    if (Double.isNaN(g)
                            || Math.abs(
                                            g
                                                    - (!Double.isNaN(l.seen)
                                                            ? l.seen
                                                            : Double.isNaN(l.groundRef)
                                                                    ? l.at.y
                                                                    : l.groundRef))
                                    <= 0.75) continue;
                    if (Double.isNaN(l.seen)
                            && shuffles > 2
                            && Math.abs(g - l.at.y) < climbs() * scale) {
                        l.seen = g;
                        continue;
                    }
                    {
                        l.groundRef = RECHECK;
                        if (unchecked && l.at.y - g > 1.5 * scale) l.loose = hurry = true;
                    }
                }
                unchecked = false;
            }
            Limb l = next(last);
            if (l != null && action != null && l.groundRef != RECHECK) l = null;
            if (l != null) {
                first = true;
                begin(l);
            }
            return;
        }
        t += dt;
        if (phase == Phase.SHIFT) {
            if (t < shiftTime || stepping.swinging) return;
            if (!lift(stepping, world)) {
                phase = Phase.IDLE;
                first = true;
                wait = 1;
                side.plan(0, stepPace());
                if (stepping.groundRef == RECHECK && noHold(stepping, world)) return;
                if (hasGoal) around(world);
                return;
            }
            if (round != 0 && --roundSteps <= 0) {
                round = 0;
            }
            if (stuck > 0 && round == 0 && toGoal() < stuckAt - 4 * scale) stuck = 0;
            phase = Phase.SWING;
            first = false;
            hurry = false;
            return;
        }
        if (!planned && stepping.u() > 0.5) {
            planned = true;
            nextShift = Math.max(0, gap()) * vary(0.1);
            Limb n = next(stepping);
            double left = swingTime * (1 - stepping.u());
            if (n != null && catches(stepping) == null) lean(n, left + nextShift);
            else side.plan(0, left + 0.8 * stepPace());
        }
        double early = air > 0 ? air : -gap(), left0 = swingTime * (1 - stepping.u());
        if (early > 0
                && landing == null
                && mode == Mode.STAND
                && stepping.swinging
                && !stepping.contact
                && left0 <= early) {
            Limb n = next(stepping), before = stepping;
            if (n != null && n != stepping && !n.swinging && n.groundRef != RECHECK) {
                double was = swingTime;
                swingTime = (left0 + stepPace()) * vary(0.03);
                if (lift(n, world)) {
                    if (air <= 0) {
                        air = left0;
                        stance = sinceContact;
                    }
                    landing = before;
                    stepping = n;
                    planned = false;
                } else swingTime = was;
            }
        }
        if (stepping.contact) {
            sinceContact = 0;
            last = stepping;
            air = 0;
            learn.did(mode == Mode.CRAWL ? "pull" : "step", true);
            if (moving || turning()) shuffles = 0;
            else shuffles++;
            double stop = run > 0.1 || planting > 0 ? 0 : learn.pause();
            if (stop > 0) {
                wait = stop;
                phase = Phase.IDLE;
                first = true;
                stepping = null;
                side.plan(0, 0.6 * stepPace());
                return;
            }
            Limb n = next(last);
            if (n != null) begin(n);
            else {
                phase = Phase.IDLE;
                first = true;
                stepping = null;
                side.plan(0, 0.8 * stepPace());
            }
        }
    }

    private boolean noHold(Limb l, Ground world) {
        Vector3d h = home(l, c.x, c.z, yaw, 0);
        if (++l.lost <= 3
                && clear.at(
                        h.x,
                        h.z,
                        (l.end != null ? 8 : 5) * scale,
                        ground.x + 0.6 * climbs() * scale)) {
            wait = 0.35 * stepPace();
            unchecked = true;
            return true;
        }
        if (l.lost < 2) return !hasGoal;
        anyHold = true;
        boolean found = lift(l, beyond(world));
        anyHold = false;
        if (found) {
            log.accept(
                    String.format(
                            "no good hold for its %s, takes one %.1f blocks higher or lower",
                            (l.end != null ? l.end : l.lower).name,
                            Math.abs(l.groundRef - ground.x)));
            phase = Phase.SWING;
            first = false;
            hurry = false;
            return true;
        }
        log.accept(
                "no hold at all for its "
                        + (l.end != null ? l.end : l.lower).name
                        + ", leaves it where it is");
        l.groundRef = l.at.y;
        l.loose = false;
        l.lost = 0;
        return true;
    }

    private boolean anyHold;

    @Override
    public String notReady() {
        StringBuilder b = new StringBuilder();
        if (!started) b.append("not started, ");
        if (learn.stumbling()) b.append("stumbling, ");
        if (push > 0 || bow > 0) b.append("getting up, ");
        if (!hands.settled()) b.append("a hand still reaches for the ground, ");
        if (phase != Phase.IDLE)
            b.append(phase)
                    .append(stepping == null ? "" : " of " + stepping.upper.name)
                    .append(", ");
        if (moving) b.append(String.format("moving, %.1f blocks to go, ", toGoal() - stopAt));
        if (run >= 0.02) b.append("running, ");
        if (Math.abs(turn.x) >= 0.03) b.append(String.format("turning %.2f, ", turn.x));
        if (mode == Mode.CRAWL && !flat)
            b.append(
                    String.format(
                            "not down yet (pitch %.0f of %.0f deg, %.1f over the ground), ",
                            Math.toDegrees(pitch.x), Math.toDegrees(lieGoal), height.x - ground.x));
        if (rolling != null) b.append("rolling (phase ").append(rolling.phase).append("), ");
        for (Limb l : supports)
            if (l.swinging || l.loose || l.groundRef == RECHECK)
                b.append(l.upper.name)
                        .append(l.swinging ? " swings" : "")
                        .append(l.loose ? " has no hold" : "")
                        .append(l.groundRef == RECHECK ? " looks for ground" : "")
                        .append(String.format(" (at %.1f, ground %.1f), ", l.at.y, ground.x));
        return mode + ": " + (b.isEmpty() ? "ready after all" : b.substring(0, b.length() - 2));
    }

    @Override
    public void recover(boolean again) {
        if (again) {
            started = false;
            return;
        }
        for (Limb l : supports)
            if (!l.swinging && (l.loose || l.groundRef == RECHECK)) {
                l.groundRef = l.at.y;
                l.loose = false;
                l.lost = 0;
            }
        if (phase == Phase.SHIFT) {
            phase = Phase.IDLE;
            stepping = null;
            first = true;
        }
        halt();
        wait = 0;
        stuck = 0;
        round = 0;
        shuffles = 9;
    }

    private double knee() {
        return Math.min(0.42 * legLen, climbs() * scale + 3.6);
    }

    private void around(Ground world) {
        if (stuck++ == 0) stuckAt = toGoal();
        learn.did(mode == Mode.CRAWL ? "pull" : "step", false);
        if ((mode != Mode.STAND || stuck > 3) && stuck < 9 && crush.getAsBoolean()) {
            stuck = Math.min(stuck, 5);
            unchecked = true;
            wait = 0.6 * stepPace();
            return;
        }
        if (stuck > 9) {
            log.accept("no footing ahead, stopping");
            halt();
            stuck = 0;
            round = 0;
            return;
        }
        if (stepping != null && toGoal() - stopAt < 1.6 * legLen) {
            Vector3d h = home(stepping, c.x, c.z, yaw, 0.35 * legLen);
            if (clear.at(h.x, h.z, 9 * scale, ground.x + 0.6 * climbs() * scale)) {
                wait = 0.35 * stepPace();
                unchecked = true;
                return;
            }
        }
        if (run > 0.25) {
            stuck = Math.min(stuck, 4);
            round = 0;
            roundSteps = 0;
            unchecked = true;
            wait = 0.15 * stepPace();
            return;
        }
        double straight = Math.atan2(goal.x - c.x, goal.z - c.z), best = 1e9, pick = 0;
        int maxRings = run > 0.25 ? 1 : 2;
        for (int i = 1; i <= maxRings; i++)
            for (int s = -1; s <= 1; s += 2) {
                double a = s * Math.toRadians(35 * i), bad = 0;
                for (int d = 1; d <= 6; d++)
                    for (int e = -1; e <= 1; e++) {
                        double far = d * 0.35 * legLen,
                                sn = Math.sin(straight + a),
                                k = Math.cos(straight + a),
                                g =
                                        world.top(
                                                c.x + sn * far + e * 0.45 * legLen * k,
                                                c.z + k * far - e * 0.45 * legLen * sn,
                                                ground.x);
                        double maxUp =
                                mode == Mode.STAND
                                        ? Math.max(knee(), climbs() * scale)
                                        : climbs() * scale;
                        double maxDown =
                                Math.max(
                                        maxUp,
                                        (mode == Mode.CRAWL ? 0.85 : (run > 0.25 ? 1.15 : 0.72))
                                                * legLen);
                        if (Double.isNaN(g) || g - ground.x > maxUp || ground.x - g > maxDown)
                            bad += 2.0 / d;
                    }
                double cost =
                        bad
                                + 0.5 * i
                                + (round != 0 && Math.signum(round) != s ? 1 : 0)
                                + 0.4 * rng.nextDouble();
                if (cost < best) {
                    best = cost;
                    pick = a;
                }
            }
        round = pick;
        roundSteps = 3 + stuck;
        if (stuck == 1)
            log.accept(
                    String.format(
                            "something in the way, going round it (%.0f deg)",
                            Math.toDegrees(round)));
    }

    @Override
    public boolean lying() {
        return mode == Mode.CRAWL;
    }

    private double spin, spinV;
    private double lieGoal = Math.PI / 2, toppling = 3.4, down, deep = 6, calmFor;
    private boolean flat, dropped;
    @Nullable private Roll rolling;
    private List<Hull> hulls;
    private Vector3d com;
    private double needs, front, rear, touchY;
    private int sleepy;

    @Override
    public List<Limb> limbs() {
        return List.of(armL, armR, legL, legR);
    }

    public boolean spare(Limb l) {
        return mode == Mode.CRAWL
                || !l.support
                || mode == Mode.STAND && legL.alive() && legR.alive();
    }

    public boolean prone() {
        return rolling == null && Math.abs(KinematicRig.wrap(spin)) < Math.toRadians(40);
    }

    public boolean rolling() {
        return rolling != null;
    }

    public boolean rollsOut() {
        return rolling != null
                && rolling.phase == 2
                && !rolling.rocks
                && rolls() < 5 * Math.sqrt(scale);
    }

    public double rolls() {
        return rolling == null || rolling.phase == 0 ? 0 : Math.abs(spinV) * deep;
    }

    double turned() {
        return KinematicRig.wrap(spin);
    }

    public double tilt() {
        return pitch.x;
    }

    @Override
    public Vector3d middle() {
        com();
        return root.rot.transform(new Vector3d(com)).add(root.pos);
    }

    public Vector3d neck() {
        return head.parent.rot.transform(new Vector3d(head.offset)).add(head.parent.pos);
    }

    @Override
    public Vector3d face() {
        if (!head.alive()) return root.rot.transform(new Vector3d(0, 3 * scale, 0)).add(neck());
        return head.rot.transform(new Vector3d(0, 5 * scale, 2 * scale)).add(head.pos);
    }

    private void com() {
        if (com != null) return;
        TitanShape.Part t = shape.parts.get(0);
        TitanShape.V j = shape.joint(t);
        com = new Vector3d();
        for (long k : t.vox.keySet())
            com.add(
                    TitanShape.kx(k) + 0.5 - j.x(),
                    TitanShape.ky(k) + 0.5 - j.y(),
                    TitanShape.kz(k) + 0.5 - j.z());
        com.div(t.vox.size());
    }

    public Vector3d elbow(Limb l) {
        Vector3d out = root.rot.transform(new Vector3d(Math.signum(l.upper.offset.x), 0, 0));
        out.y = 0;
        return out.mul(0.7).add(0, 1, 0);
    }

    public boolean room(Limb l, Vector3d target) {
        if (mode != Mode.CRAWL) return true;
        Vector3d out = root.rot.transform(new Vector3d(Math.signum(l.upper.offset.x), 0, 0)),
                d = new Vector3d(target).sub(l.upper.pos),
                f = new Vector3d(Math.sin(yaw), 0, Math.cos(yaw));
        if (out.y < -0.5) return false;
        if (out.y > 0.6) return true;
        out.y = d.y = 0;
        if (d.length() < 3 * scale) return false;
        if (l.end == null && d.dot(f) > 9 * scale) return true;
        d.normalize();
        out.normalize();
        return d.dot(out)
                > (l.end == null ? d.dot(f) > 0.5 ? -0.45 : 0.1 : d.dot(f) < -0.5 ? -0.45 : 0.1);
    }

    public void carry(@Nullable Limb without, double seconds) {
        double x = 0;
        int n = 0;
        if (without != null && mode != Mode.CRAWL)
            for (Limb o : supports)
                if (o != without) {
                    x += (o.at.x - c.x) * Math.cos(yaw) - (o.at.z - c.z) * Math.sin(yaw);
                    n++;
                }
        side.plan(n == 0 ? 0 : 0.8 * x / n, seconds);
    }

    public void fall(double seconds) {
        down = seconds;
        dropped = true;
        toppling = 6.5;
    }

    public void roll(int dir, @Nullable Vector3d at, boolean rocks) {
        if (mode != Mode.CRAWL || rolling != null) return;
        rolling = new Roll();
        rolling.dir = dir == 0 ? 1 : dir;
        rolling.start = spin;
        rolling.rocks = rocks;
        rolling.at = at;
        double far = at == null ? 0 : Math.hypot(at.x - middle().x, at.z - middle().z);
        rolling.total =
                KinematicRig.clamp(
                        far / Math.max(4 * scale, deep) + 1.2,
                        1.6,
                        2 * Math.PI * ImprovisedAttacks.limit("rollTurns", 1.5));
        halt();
    }

    private static final double BRAKE = 3;

    private void turnOver() {
        if (rolling != null) return;
        rolling = new Roll();
        double now = KinematicRig.wrap(spin), least = 1e9;
        rolling.start = spin;
        rolling.home = true;
        rolling.phase = 1;
        for (int d = -1; d <= 1; d += 2) {
            double
                    turn =
                            Math.floorMod(
                                            (long) Math.round(-d * now * 1e6),
                                            Math.round(2e6 * Math.PI))
                                    / 1e6,
                    go = yaw - d * Math.PI / 2,
                    x = c.x + Math.sin(go) * deep * turn,
                    z = c.z + Math.cos(go) * deep * turn;
            double cost =
                    8 * scale * turn
                            + (hasGoal
                                    ? Math.max(0, Math.hypot(goal.x - x, goal.z - z) - stopAt)
                                    : 0);
            if (cost < least) {
                least = cost;
                rolling.dir = d;
                rolling.total = turn;
            }
        }
    }

    private void hull(List<Vector3d> out) {
        if (hulls == null) {
            hulls = new ArrayList<>();
            for (TitanShape.Part q : shape.parts) {
                Bone b = q == shape.parts.get(0) ? root : q.name.equals("head") ? head : null;
                Limb limb = null;
                for (Limb l : limbs())
                    for (Bone x : new Bone[] {l.upper, l.lower, l.end})
                        if (x != null && x.name.endsWith(q.name)) {
                            b = x;
                            limb = l;
                        }
                if (b == null) continue;
                TitanShape.V j = shape.joint(q);
                List<double[]> skin = new ArrayList<>();
                for (Map.Entry<Long, Byte> e : q.vox.entrySet()) {
                    long k = e.getKey();
                    int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                    if (e.getValue() == TitanShape.COVER) continue;
                    if (q.vox.containsKey(TitanShape.key(x + 1, y, z))
                            && q.vox.containsKey(TitanShape.key(x - 1, y, z))
                            && q.vox.containsKey(TitanShape.key(x, y, z + 1))
                            && q.vox.containsKey(TitanShape.key(x, y, z - 1))
                            && q.vox.containsKey(TitanShape.key(x, y + 1, z))
                            && q.vox.containsKey(TitanShape.key(x, y - 1, z))) continue;
                    skin.add(new double[] {x + 0.5 - j.x(), y + 0.5 - j.y(), z + 0.5 - j.z()});
                }
                hulls.add(
                        new Hull(
                                b,
                                RubbleBodySimulator.Body.spread(skin, b == root ? 110 : 40),
                                limb));
            }
        }
        Quaterniond back = new Quaterniond(root.rot).conjugate();
        for (Hull h : hulls) {
            if (!h.bone().alive()
                    || h.limb() != null
                            && (h.limb().support
                                    || h.bone() != h.limb().upper
                                            && (rolling != null && rolling.rocks
                                                    || hands != null && hands.has(h.limb()))
                                    || h.limb().busy && rolling == null)) continue;
            Quaterniond q = new Quaterniond(back).mul(h.bone().rot);
            Vector3d o = back.transform(new Vector3d(h.bone().pos).sub(root.pos)).sub(pelvis);
            double most =
                    h.limb() != null && h.limb().end == null && hands != null && hands.has(h.limb())
                            ? 0.4 * h.limb().l1
                            : 1e9;
            for (double[] p : h.pts())
                if (p[0] * p[0] + p[1] * p[1] + p[2] * p[2] < most * most)
                    out.add(q.transform(new Vector3d(p[0], p[1], p[2])).add(o));
        }
    }

    private double need(Ground world, List<Vector3d> pts, Quaterniond q, double x, double z) {
        double low = 1e9, sn = Math.sin(yaw), k = Math.cos(yaw);
        Vector3d[] v = new Vector3d[pts.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = q.transform(new Vector3d(pts.get(i)));
            low = Math.min(low, v[i].y);
        }
        Vector3d m = q.transform(new Vector3d(com).sub(pelvis));
        double mid = m.x * sn + m.z * k;
        needs = front = rear = -1e9;
        for (Vector3d p : v) {
            if (p.y > low + 6 * scale + 3) continue;
            double g = world.top(x + p.x, z + p.z, ground.x);
            if (Double.isNaN(g)) continue;
            double h = g - p.y + 0.5, at = p.x * sn + p.z * k - mid;
            if (h > needs) {
                needs = h;
                touchY = g;
            }
            if (at > 0) front = Math.max(front, h);
            else rear = Math.max(rear, h);
        }
        if (needs < -1e8) {
            needs = front = rear = ground.x - low;
            touchY = ground.x;
        }
        return needs -= 0.5 * scale;
    }

    private Quaterniond turned(double yaw, double spin, KeyframedAttack a) {
        return new Quaterniond()
                .rotationY(yaw + twist.x + (a == null ? 0 : a.yaw))
                .rotateX(pitch.x - chest() + learn.pitch + (a == null ? 0 : a.pitch))
                .rotateZ(roll.x)
                .rotateY(spin + (a == null ? 0 : a.roll));
    }

    private void lie(double dt, Ground world) {
        double q = Math.sqrt(scale);
        com();
        KeyframedAttack a = action;
        List<Vector3d> pts = new ArrayList<>();
        hull(pts);
        roll.to(0, 4 / q, dt);
        twist.to(0, 4 / q, dt);
        side.step(dt);
        pitch.to(lieGoal, (flat ? 6 : toppling) / q, dt);
        Vector3d rel = new Vector3d(com).sub(pelvis);
        Quaterniond now = turned(yaw, spin, a);
        double yaw0 = yaw, spin0 = spin;
        Vector3d m0 = now.transform(new Vector3d(rel));
        boolean held = flat && rolling == null && !supports.isEmpty() || !flat;
        if (held) {
            double e = KinematicRig.wrap(spin), to = tips();
            spinV = 0;
            spin = to + (e - to) * Math.exp(-3 * dt / q);
        } else if (rolling != null || sleepy++ % 10 == 0 || Math.abs(spinV) > 0.02)
            turn(dt, world, pts, rel, q);
        Quaterniond r = turned(yaw, spin, a);
        Vector3d m1 = r.transform(new Vector3d(rel));
        double over = held ? 0 : -deep * (spin - spin0);
        c.add(m0.x - m1.x + over * Math.cos(yaw0), 0, m0.z - m1.z - over * Math.sin(yaw0));
        need(world, pts, r, c.x, c.z);
        double want = needs, hf = front, hr = rear;
        deep = KinematicRig.clamp(want + m1.y - touchY, 3 * scale, 30 * scale);
        ground.to(touchY, 5 / q, dt);
        if (flat && push <= 0 && (a == null || Math.abs(a.pitch) < 0.01)) {
            double span = 14 * scale;
            lieGoal =
                    KinematicRig.clamp(
                            lieGoal
                                    - KinematicRig.clamp((hf - hr) / span, -0.4, 0.4)
                                            * 2.2
                                            / q
                                            * dt,
                            Math.toRadians(60),
                            Math.toRadians(118));
        }
        double was = height.x,
                y = height.to(want, (want > height.x ? 16 : flat ? 9 : 5.5) / q, dt),
                most = (flat ? 9 : 32) * q * dt;
        if (y < want - scale) {
            y = Math.min(want - scale, was + most);
            height.x = y;
            height.v = Math.max(0, height.v);
        }
        if (y > was + most) {
            y = was + most;
            height.x = y;
            height.v = 9 * q;
        }
        if (!flat && Math.abs(pitch.x - lieGoal) < 0.16 && y < want + 2 * scale) {
            flat = true;
            toppling = 3.4;
            unchecked = true;
            onFell.run();
        }
        root.rot.set(r);
        root.pos.set(c.x, y, c.z).sub(r.transform(new Vector3d(pelvis)));
    }

    private double tips() {
        boolean l = armL.alive(), r = armR.alive();
        return l == r
                ? l || flat ? 0 : Math.toRadians(uneven < 0 ? -15 : 15)
                : Math.toRadians(l ? 9 : -9);
    }

    private void turn(double dt, Ground world, List<Vector3d> pts, Vector3d rel, double q) {
        double by = Math.toRadians(8), inertia = 60 * scale * scale + deep * deep;
        double[] e = new double[3];
        Vector3d m0 = turned(yaw, spin, action).transform(new Vector3d(rel));
        for (int i = -1; i <= 1; i++) {
            Quaterniond r = turned(yaw, spin + i * by, action);
            Vector3d m = r.transform(new Vector3d(rel));
            double over = -deep * i * by;
            e[i + 1] =
                    need(
                                    world,
                                    pts,
                                    r,
                                    c.x + m0.x - m.x + over * Math.cos(yaw),
                                    c.z + m0.z - m.z - over * Math.sin(yaw))
                            + m.y;
        }
        double pull = -FALL * (e[2] - e[0]) / (2 * by) / inertia;
        Roll o = rolling;
        if (o == null) {
            boolean stays =
                    Math.abs(spinV) < 0.06
                            && (Math.abs(pull) < 0.7 / q
                                    || e[0] >= e[1] - 0.3 && e[2] >= e[1] - 0.3);
            spinV = stays ? 0 : (spinV + pull * dt) * Math.exp(-2.5 / q * dt);
            spin += spinV * dt;
            return;
        }
        o.t += dt;
        double speed = ImprovisedAttacks.limit("rollSpeed", 15) * q / deep;
        if (o.rocks) {
            double beat = 0.8 * q,
                    n = o.t / beat,
                    goal =
                            o.start
                                    + (n >= 5
                                            ? 0
                                            : o.dir
                                                    * Math.sin(Math.PI * n)
                                                    * Math.toRadians(
                                                            ImprovisedAttacks.limit(
                                                                    "rockDegrees", 24))
                                                    * Math.min(1, 0.5 + n / 4)),
                    was = spin;
            spin += (goal - spin) * (1 - Math.exp(-9 / q * dt));
            spinV = (spin - was) / dt;
            o.phase = 1;
            if (n > 5.6) {
                rolling = null;
                spinV = 0;
            }
            return;
        }
        switch (o.phase) {
            case 0 -> {
                double
                        goal =
                                o.start
                                        - o.dir
                                                * Math.toRadians(
                                                        ImprovisedAttacks.limit("rockBack", 14))
                                                * KinematicRig.ease(o.t / (0.8 * q)),
                        was = spin;
                spin += (goal - spin) * (1 - Math.exp(-7 / q * dt));
                spinV = (spin - was) / dt;
                steerRoll(o, 0.75 / q, dt);
                if (o.t > 1.05 * q) {
                    o.phase = 1;
                    o.t = 0;
                }
            }
            case 1 -> {
                double want = o.dir * (o.home ? 0.6 * speed : speed), min = 0.4 * Math.abs(want);
                if (e[1 + o.dir] - e[1] > 5 * scale) {
                    spinV *= -0.2;
                    o.phase = 2;
                    o.t = 0;
                    onBumped.run();
                    break;
                }
                spinV +=
                        KinematicRig.clamp(
                                        want - spinV, -2.2 * speed / q * dt, 2.2 * speed / q * dt)
                                + 0.3 * pull * dt;
                if (o.t > 0.6 * q && spinV * o.dir < min)
                    spinV = o.dir * Math.min(min, spinV * o.dir + 3 * speed / q * dt);
                if (Math.abs(spinV) > 1.5 * Math.abs(want))
                    spinV = Math.copySign(1.5 * Math.abs(want), spinV);
                spin += spinV * dt;
                if (!o.home) steerRoll(o, 0.4 * Math.abs(spinV), dt);
                double gone = Math.abs(spin - o.start);
                boolean there =
                        o.at != null
                                && gone > 1.2
                                && left(o) < Math.abs(spinV) * deep * q / BRAKE - 5 * scale;
                if (there || gone > o.total - (o.home ? 0.3 : 0)) {
                    o.phase = 2;
                    o.t = 0;
                }
            }
            default -> {
                double late = Math.max(0, o.t - 3 * q);
                spinV =
                        (spinV
                                        + (o.home && Math.abs(KinematicRig.wrap(spin)) < 0.7
                                                        ? -6 * KinematicRig.wrap(spin) / q
                                                        : pull)
                                                * dt)
                                * Math.exp(-((o.at == null ? 1.7 : BRAKE) + 1.5 * late) / q * dt);
                spin += spinV * dt;
                boolean stable =
                        e[0] >= e[1] - 0.3 && e[2] >= e[1] - 0.3
                                || Math.abs(pull) < 0.8 / q
                                || o.t > 7 * q;
                o.still = Math.abs(spinV) < 0.12 && stable ? o.still + dt : 0;
                if (o.still > 0.35 * q) {
                    rolling = null;
                    spinV = 0;
                    unchecked = true;
                }
            }
        }
    }

    private void steerRoll(Roll o, double most, double dt) {
        if (o.at == null) return;
        Vector3d m = middle();
        double go = yaw - o.dir * Math.PI / 2,
                err = KinematicRig.wrap(Math.atan2(o.at.x - m.x, o.at.z - m.z) - go);
        if (Math.hypot(o.at.x - m.x, o.at.z - m.z) < 5 * scale || Math.abs(err) > 2.4) err = 0;
        yawRoll += (KinematicRig.clamp(1.5 * err, -most, most) - yawRoll) * Math.min(1, 6 * dt);
        yaw = KinematicRig.wrap(yaw + yawRoll * dt);
    }

    private double yawRoll;

    private double left(Roll o) {
        Vector3d m = middle();
        double go = yaw - o.dir * Math.PI / 2;
        return (o.at.x - m.x) * Math.sin(go) + (o.at.z - m.z) * Math.cos(go);
    }

    private Vector3d between() {
        Vector3d m = new Vector3d();
        for (Limb l : supports) {
            Vector3d h = home(l, 0, 0, yaw, 0);
            m.add(l.at.x - h.x, 0, l.at.z - h.z);
        }
        return supports.isEmpty() ? m.set(c) : m.div(supports.size());
    }

    private void backOff(double dt) {
        boolean back = round != 0 && Math.abs(goalAngle()) > Math.toRadians(20);
        Vector3d d = back ? between().sub(c.x, 0, c.z) : new Vector3d();
        d.y = 0;
        double most = 0.3 * walkSpeed();
        if (d.length() > most) d.normalize(most);
        away.lerp(d, Math.min(1, 3 * dt / stepPace()));
        c.add(away.x * dt, 0, away.z * dt);
    }

    private final Vector3d away = new Vector3d();

    @Override
    public double climbs() {
        return maxStepUp * (mode == Mode.CRAWL ? 2.4 : 1);
    }

    private double heading(Limb l) {
        if (l.end == null) return yaw;
        Vector3d f = l.footRot.transform(new Vector3d(0, 0, 1));
        return Math.atan2(f.x, f.z);
    }

    public Spot footing(Ground world, Limb l, double x, double z, double yw, double near) {
        Spot s = new Spot();
        s.x = x;
        s.z = z;
        double w = l.half * 0.65,
                sn = Math.sin(yw),
                k = Math.cos(yw),
                back = l.heel * 0.75,
                size = l.toe * 0.8 - back;
        double[] xs = {-w, 0, w},
                zs =
                        l.end == null
                                ? xs
                                : new double[] {
                                    back,
                                    back + size * 0.25,
                                    back + size * 0.5,
                                    back + size * 0.75,
                                    back + size
                                };
        double[][] y = new double[xs.length][zs.length];
        double sum = 0, mz = 0, sxx = 0, szz = 0, sxy = 0, szy = 0;
        for (double b : zs) mz += b / zs.length;
        for (int i = 0; i < xs.length; i++)
            for (int j = 0; j < zs.length; j++) {
                double g = world.top(x + xs[i] * k + zs[j] * sn, z - xs[i] * sn + zs[j] * k, near);
                if (Double.isNaN(g)) return s;
                y[i][j] = g;
                sum += g;
            }
        int n = xs.length * zs.length;
        double mean = sum / n;
        for (int i = 0; i < xs.length; i++)
            for (int j = 0; j < zs.length; j++) {
                sxx += xs[i] * xs[i];
                szz += (zs[j] - mz) * (zs[j] - mz);
                sxy += xs[i] * (y[i][j] - mean);
                szy += (zs[j] - mz) * (y[i][j] - mean);
            }
        double lim = Math.tan(Math.toRadians(15)),
                bx = KinematicRig.clamp(sxy / sxx, -lim, lim),
                bz = KinematicRig.clamp(szy / szz, -lim, lim);
        double[] res = new double[n];
        int q = 0;
        for (int i = 0; i < xs.length; i++)
            for (int j = 0; j < zs.length; j++)
                res[q++] = y[i][j] - mean - bx * xs[i] - bz * (zs[j] - mz);
        Arrays.sort(res);
        s.rough = res[n - 1] - res[0];
        boolean wetUnderFoot =
                rock != null
                        && (rock.wet(
                                        (int) Math.floor(x),
                                        (int) Math.floor(mean),
                                        (int) Math.floor(z))
                                || rock.wet(
                                        (int) Math.floor(x),
                                        (int) Math.floor(mean + 1),
                                        (int) Math.floor(z)));
        s.y = mean - bz * mz + (wetUnderFoot ? res[Math.min(1, n - 1)] : res[n - 2]);
        s.rot =
                new Quaterniond()
                        .rotationY(yw)
                        .mul(
                                new Quaterniond()
                                        .rotationTo(
                                                new Vector3d(0, 1, 0),
                                                new Vector3d(-bx, 1, -bz).normalize()));
        return s;
    }

    private boolean lift(Limb l, Ground world) {
        double T = stepPace();
        boolean moving = this.moving || run > 0.02 && wantV > 0.1 * topSpeed();
        double dist =
                this.moving
                        ? Math.max(0, toGoal() - stopAt)
                        : moving ? v.x * v.x / (2 * brake()) : 0;
        double travel =
                moving ? Math.min(0.5 * (v.x + wantV) * swingTime, dist) : v.x * swingTime * 0.4;
        double after =
                moving ? Math.min(wantV, Math.sqrt(2 * brake() * Math.max(0, dist - travel))) : 0;
        double yw = yaw + (turn.x + wantTurn) * 0.5 * swingTime,
                mid = (yaw + yw) / 2,
                lead =
                        after
                                * (mode == Mode.CRAWL ? 0.9 * T : 0.49 * (T + gap()))
                                * vary(0.05)
                                * learn.reach();
        boolean turnsAway = round != 0 && Math.abs(goalAngle()) > Math.toRadians(20);
        Vector3d b = turnsAway ? between() : c,
                h =
                        home(
                                l,
                                b.x + (turnsAway ? 0 : Math.sin(mid) * travel),
                                b.z + (turnsAway ? 0 : Math.cos(mid) * travel),
                                yw,
                                turnsAway ? 0 : lead);
        if (caught == l) h.fma(1 - KinematicRig.ease(reelAt / reelFor), reel);
        double refY = 0;
        int n = 0;
        for (Limb o : supports)
            if (o != l && o.groundRef != RECHECK) {
                refY += o.at.y;
                n++;
            }
        refY =
                mode != Mode.STAND
                        ? ground.x
                        : n > 0 ? refY / n : l.groundRef == RECHECK ? under(world) : l.at.y;
        double[][] tries = {
            {0, 0},
            {0, -0.12},
            {0, 0.1},
            {0.06, 0},
            {-0.06, 0},
            {0, -0.25},
            {0.06, -0.15},
            {-0.06, -0.15},
            {0, -0.4}
        };
        if (mode != Mode.STAND || stuck > 0) {
            double[][] more = new double[tries.length + 21][];
            System.arraycopy(tries, 0, more, 0, tries.length);
            int m = tries.length;
            for (int i = -3; i <= 3; i++)
                for (double o : new double[] {0.15, -0.3, -0.5})
                    more[m++] = new double[] {i * 0.11, o};
            tries = more;
        }
        double sn = Math.sin(yw),
                k = Math.cos(yw),
                best = 1e9,
                up = anyHold ? 0.6 * l.len : climbs() * scale + 0.5,
                foot = yw + (moving ? Math.toRadians(2.5) * (vary(1) - 1) : 0);
        Spot spot = null;
        for (int pass = 0; pass < 2; pass++) {
            if (pass > 0) {
                if (mode != Mode.STAND
                        || anyHold
                        || !hasGoal
                        || !this.moving
                        || l.groundRef == RECHECK
                        || knee() <= up) break;
                up = knee();
            }
            for (double[] o : tries) {
                double ox = o[0] * legLen, oz = o[1] * legLen;
                double px = h.x + ox * k + oz * sn, pz = h.z - ox * sn + oz * k;
                Spot p = footing(world, l, px, pz, foot, refY);
                boolean wetStep =
                        rock != null
                                && (rock.wet(
                                                (int) Math.floor(px),
                                                (int) Math.floor(refY - 1),
                                                (int) Math.floor(pz))
                                        || rock.wet(
                                                (int) Math.floor(px),
                                                (int) Math.floor(refY - 2),
                                                (int) Math.floor(pz)));
                double maxDown =
                        Math.max(
                                up,
                                (wetStep ? 1.15 : (mode == Mode.CRAWL || stuck > 0 ? 0.85 : 0.72))
                                        * l.len);
                if (Double.isNaN(p.y) || p.y - refY > up || refY - p.y > maxDown) continue;
                double cost =
                        (Math.hypot(ox, oz) * 0.5 + p.rough * 0.8 + Math.abs(p.y - refY) * 0.15)
                                / scale;
                if (cost < best) {
                    best = cost;
                    spot = p;
                }
            }
            if (spot != null) break;
        }
        if (spot == null) return false;
        double top = Math.max(l.at.y, spot.y);
        for (int i = 0; i <= 10; i++)
            for (int e = -1; e <= 1; e++) {
                double f = i / 10.0,
                        g =
                                world.top(
                                        KinematicRig.lerp(
                                                        l.at.x + l.heel * sn,
                                                        spot.x + l.toe * sn,
                                                        f)
                                                + e * l.half * 0.7 * k,
                                        KinematicRig.lerp(
                                                        l.at.z + l.heel * k, spot.z + l.toe * k, f)
                                                - e * l.half * 0.7 * sn,
                                        refY);
                if (!Double.isNaN(g)) top = Math.max(top, Math.min(g, refY + up));
            }
        double far = Math.hypot(spot.x - l.at.x, spot.z - l.at.z),
                clear =
                        KinematicRig.lerp(stepHeight, sprintStepHeight, run)
                                * scale
                                * vary(0.15)
                                * (0.6 + 0.4 * Math.min(1, far / (0.3 * legLen)));
        double wide = 0.4 * scale;
        if (mode == Mode.CRAWL) {
            double px = l.upper.pos.x - l.at.x,
                    pz = l.upper.pos.z - l.at.z,
                    wx = spot.x - l.at.x,
                    wz = spot.z - l.at.z,
                    f =
                            KinematicRig.clamp(
                                    (px * wx + pz * wz) / Math.max(1e-6, wx * wx + wz * wz), 0, 1);
            double out =
                    ((l.at.x + wx * f - l.upper.pos.x) * Math.cos(yaw)
                                    - (l.at.z + wz * f - l.upper.pos.z) * Math.sin(yaw))
                            * Math.signum(l.upper.offset.x);
            wide = Math.max(wide, (0.5 * l.len - out) * KinematicRig.bump(f) * 1.1);
        }
        double bow = wide * Math.signum(l.upper.offset.x);
        l.groundRef = spot.y;
        l.quick = run;
        l.lost = 0;
        l.seen = Double.NaN;
        l.swing(
                new Vector3d(spot.x, spot.y, spot.z),
                spot.rot,
                top + clear,
                swingTime,
                0.16 * T,
                Math.toRadians(moving ? 7 * vary(0.2) : 2),
                bow * Math.cos(yaw),
                -bow * Math.sin(yaw));
        return true;
    }

    private double scissor() {
        if (!legL.support || !legR.support) return 0;
        return KinematicRig.clamp(
                ((legL.at.x - legR.at.x) * Math.sin(yaw) + (legL.at.z - legR.at.z) * Math.cos(yaw))
                        / Math.min(stride * legLen / LEG, maxStride * legLen),
                -1.2,
                1.2);
    }

    private double under(Ground world) {
        double y =
                beyond(world).top(c.x, c.z, mode == Mode.STAND ? height.x - restHeight : ground.x);
        return Double.isNaN(y) ? ground.x : y;
    }

    private void body(double dt, Ground world) {
        if (mode == Mode.CRAWL) {
            lie(dt, world);
            return;
        }
        spin *= Math.exp(-3 * dt);
        spinV = 0;
        double T = stepPace(),
                w = 2 * Math.PI,
                clock = (time + phase0) / Math.sqrt(scale),
                fast = fast();
        double quiet = calm.to(phase == Phase.IDLE ? 1 : 0.25, 2.5 / T, dt);
        puff.to(tired > 0 ? 1 : 0, 2.5 / pace, dt);
        panting += dt * w / (1.5 * Math.sqrt(scale));
        double breath = Math.sin(w * clock / 4.7) * (1 - puff.x) + 3.2 * puff.x * Math.sin(panting),
                slow = 0.6 * Math.sin(w * clock / 11.3) + 0.4 * Math.sin(w * clock / 7.1 + 1.3);
        double even = 1 - 0.92 * level.to(carries ? 1 : 0, 3 / Math.sqrt(scale), dt);
        double
                p =
                        mode == Mode.STAND
                                ? (1.8 * fast + sprintLean * run + 5 * puff.x) * even
                                : learn.kneelPitch(),
                r;
        if (mode == Mode.KNEEL) r = legL.support ? 5 : -5;
        else
            r =
                    -0.9 * side.at() / Math.max(0.1, weightShift() * Math.abs(legL.upper.offset.x))
                            + (armL.alive() ? 0 : 1.2)
                            - (armR.alive() ? 0 : 1.2);
        r += learn.leans();
        double om = (mode == Mode.STAND ? 6 : 4.5) / T;
        if (bow > 0) {
            bow -= dt;
            boolean under = true;
            for (Limb l : legs)
                under &= !l.alive() || l.support && !l.swinging && l.groundRef != RECHECK;
            if (under && bow > 0.9 * pace) bow = 0.9 * pace;
            p =
                    KinematicRig.lerp(
                            p,
                            armL.alive() || armR.alive() ? 46 : 58,
                            KinematicRig.ease(bow / (0.9 * pace)));
            om *= 0.75;
        }
        pitch.to(Math.toRadians(p + (quiet * 0.5 + puff.x * 0.4) * breath), om, dt);
        roll.to(Math.toRadians(r + quiet * 0.5 * slow), om, dt);
        twist.to(
                Math.toRadians(even * twistDeg * 1.25 * scissor() * Math.min(1, fast * 2)),
                1.5 * om,
                dt);
        KeyframedAttack a = action;
        boolean still = mode == Mode.STAND && phase == Phase.IDLE && a == null;
        rests.to(still && !hasGoal ? low : 0, 1.6 / Math.sqrt(scale), dt);
        leans.to(still ? leanIn : 0, 2 / Math.sqrt(scale), dt);
        double beside =
                hasLook && still && head.alive()
                        ? KinematicRig.wrap(Math.atan2(look.x - c.x, look.z - c.z) - yaw)
                        : 0;
        gaze.to(
                Math.abs(beside) > Math.toRadians(150)
                        ? 0
                        : Math.toRadians(KinematicRig.clamp(0.45 * Math.toDegrees(beside), -22, 22))
                                * even,
                1.5 / Math.sqrt(scale),
                dt);
        reflex.tick(dt, carries ? TitanMind.n("flinch", "carried", 0.15) : 1);
        double more = Math.toRadians(leans.x + 7 * rests.x);
        double aYaw = 0, aPitch = 0, aRoll = 0, aDrop = 0;
        if (act == 1) {
            double u = KinematicRig.clamp(actT / jumpDur(), 0, 1);
            if (u <= 0.24) {
                double cu = KinematicRig.ease(u / 0.24);
                aDrop = -0.24 * restHeight * cu;
                aPitch = Math.toRadians(18) * cu;
            } else if (u < 0.74) {
                double s = (u - 0.24) / 0.50;
                double base =
                        KinematicRig.lerp(
                                -0.24 * restHeight,
                                -0.06 * restHeight,
                                KinematicRig.ease(Math.min(1, s / 0.28)));
                aDrop = base + 15.0 * scale * (4 * s * (1 - s));
                aPitch =
                        Math.toRadians(
                                s < 0.5
                                        ? KinematicRig.lerp(18, -8, KinematicRig.ease(s / 0.5))
                                        : KinematicRig.lerp(
                                                -8, 14, KinematicRig.ease((s - 0.5) / 0.5)));
            } else {
                double lu = (u - 0.74) / 0.26;
                aDrop =
                        KinematicRig.lerp(-0.06 * restHeight, 0, lu)
                                - 0.20 * restHeight * Math.sin(Math.PI * lu);
                aPitch =
                        Math.toRadians(
                                14 * (1 - KinematicRig.ease(lu)) + 8 * Math.sin(Math.PI * lu));
            }
        } else if (act == 2) {
            double k = KinematicRig.ease(Math.min(1, actT / 0.6));
            aYaw = actSway;
            aPitch = Math.toRadians(-7) * k;
            aRoll = 0.16 * actSway;
            aDrop = -0.05 * restHeight * k;
        } else if (act == 3) {
            if (actT < 0.65) {
                double fp = actT / 0.65;
                double bob = Math.sin(fp * Math.PI * 4.0) * (1.0 - 0.35 * fp);
                aYaw = actSway + Math.toRadians(2.4) * Math.sin(fp * Math.PI * 2.0);
                aPitch = Math.toRadians(-6.0) + Math.toRadians(2.2) * bob;
                aRoll = Math.toRadians(1.8) * Math.sin(fp * Math.PI * 4.0);
                aDrop = -0.05 * restHeight - 0.015 * restHeight * Math.max(0, bob);
            } else if (actT < 1.12) {
                double u = (actT - 0.65) / 0.47;
                double env = Math.sin(Math.PI * u) * (1.0 - 0.35 * u);
                double sh = Math.sin(u * Math.PI * 6.0) * env;
                aYaw = Math.toRadians(3.8) * sh;
                aRoll = Math.toRadians(3.4) * Math.sin(u * Math.PI * 6.0 + 0.7) * env;
                aPitch = Math.toRadians(-5.0 * (1 - u) + 3.5 * env);
                aDrop = -0.045 * restHeight * (1 - 0.3 * u);
            } else {
                double u = Math.min(1, (actT - 1.12) / 0.43);
                double sigh = Math.sin(Math.PI * u);
                aPitch = Math.toRadians(-2.5 * sigh);
                aDrop = -0.03 * restHeight * (1 - KinematicRig.ease(u)) - 0.018 * restHeight * sigh;
            }
        } else if (act == 5) {
            double k = KinematicRig.ease(actT / 0.55) * (1 - KinematicRig.ease((actT - 2.7) / 0.7));
            aPitch = Math.toRadians(14) * k;
            aDrop = -0.05 * restHeight * k;
        }
        root.rot
                .rotationY(
                        yaw
                                + twist.x
                                + gaze.x
                                + reflex.yaw
                                + learn.yaw
                                + aYaw
                                + (a == null ? 0 : a.yaw))
                .rotateX(
                        pitch.x
                                + more
                                + reflex.pitch
                                + learn.pitch
                                + aPitch
                                + (a == null ? 0 : a.pitch))
                .rotateZ(roll.x + reflex.roll + learn.roll + aRoll + (a == null ? 0 : a.roll))
                .rotateY(spin);

        double
                e =
                        side.step(dt)
                                + quiet * 0.7 * scale * slow
                                + learn.side
                                + (a == null ? 0 : a.side),
                o = a == null ? 0 : a.ahead;
        Vector3d
                mid =
                        new Vector3d(
                                c.x + e * Math.cos(yaw) + o * Math.sin(yaw),
                                0,
                                c.z - e * Math.sin(yaw) + o * Math.cos(yaw)),
                arm = root.rot.transform(new Vector3d(pelvis));
        double floor;
        double want;
        boolean footGaveWay = false;
        boolean anyWetPlungedFoot = false;
        {
            double lo = 1e9, hi = -1e9;
            for (Limb l : supports) {
                if (l.busy) continue;
                if (l.contact) {
                    double liveFoot = world.top(l.at.x, l.at.z, l.at.y + 1.5);
                    if (!Double.isNaN(liveFoot) && liveFoot < l.at.y - 0.75) {
                        l.at.y = Math.max(liveFoot, l.at.y - 22.0 * dt);
                        l.groundRef = l.at.y;
                        footGaveWay = true;
                    }
                } else if (l.swinging) {
                    Vector3d tgt = l.target();
                    double liveTgt = world.top(tgt.x, tgt.z, tgt.y + 1.5);
                    if (!Double.isNaN(liveTgt)
                            && liveTgt < tgt.y - 0.75
                            && tgt.y - liveTgt <= Math.max(8.5, 9.0 * scale)) {
                        l.dropTargetY(liveTgt);
                        footGaveWay = true;
                    }
                }
                double y =
                        l.groundRef == RECHECK
                                ? under(world)
                                : l.contact ? l.at.y : Math.min(l.at.y, l.target().y);
                if (rock != null
                        && (rock.wet(
                                        (int) Math.floor(l.at.x),
                                        (int) Math.floor(y + 0.5),
                                        (int) Math.floor(l.at.z))
                                || (l.swinging
                                        && rock.wet(
                                                (int) Math.floor(l.target().x),
                                                (int) Math.floor(l.target().y + 0.5),
                                                (int) Math.floor(l.target().z))))) {
                    anyWetPlungedFoot = true;
                }
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
            }
            floor =
                    lo > 1e8
                            ? ground.x
                            : lo + ((footGaveWay || anyWetPlungedFoot) ? 0.15 : 0.35) * (hi - lo);
            want =
                    restHeight * (mode == Mode.KNEEL ? learn.kneelHeight() : 1)
                            + quiet * 0.16 * scale * breath
                            - 0.015 * legLen * fast
                            - TitanMind.n("rest", "low", 0.17) * legLen * rests.x;
        }
        boolean plungingWet = anyWetPlungedFoot;
        if (act == 0
                && mode == Mode.STAND
                && (phys.airborne || phys.tipping || !airborne())
                && !supports.isEmpty()) {
            double probeFloor = phys.airborne || phys.tipping ? ground.x : floor;
            GroundPhysics.BellySample belly =
                    GroundPhysics.sampleBelly(
                            world,
                            c.x,
                            c.z,
                            probeFloor + 4 * scale,
                            yaw,
                            0.3 * legLen,
                            0.3 * legLen);
            double centerUnder = world.top(c.x, c.z, probeFloor + 4 * scale);
            boolean wetBelow =
                    rock != null
                            && (rock.wet(
                                            (int) Math.floor(c.x),
                                            (int) Math.floor(probeFloor - 1),
                                            (int) Math.floor(c.z))
                                    || rock.wet(
                                            (int) Math.floor(c.x),
                                            (int) Math.floor(probeFloor - 2),
                                            (int) Math.floor(c.z))
                                    || rock.wet(
                                            (int) Math.floor(c.x),
                                            (int) Math.floor(probeFloor),
                                            (int) Math.floor(c.z)));
            boolean overCliff =
                    phys.airborne
                            || phys.tipping
                            || (!wetBelow
                                    && (!belly.hasGround() || belly.maxY() < floor - 3.5 * scale));
            if ((wetBelow || footGaveWay)
                    && !Double.isNaN(centerUnder)
                    && centerUnder < floor - 0.6 * scale) {
                floor = Math.max(centerUnder, ground.x - 16.0 * dt);
                phys.airborne = false;
                phys.tipping = false;
                plungingWet = true;
            }
            if (overCliff) {
                boolean wasAir = phys.airborne;
                Limb[] larr = new Limb[Math.min(4, supports.size())];
                for (int i = 0; i < larr.length; i++) larr[i] = supports.get(i);
                Vector3d hipPos = new Vector3d(c.x, height.x, c.z);
                double dropF =
                        phys.step(
                                dt,
                                scale,
                                hipPos,
                                yaw,
                                restHeight,
                                restHeight * 0.72,
                                0.3 * legLen,
                                0.3 * legLen,
                                larr,
                                1,
                                legLen * 0.48,
                                world,
                                rock);
                c.x = hipPos.x;
                c.z = hipPos.z;
                if (dropF > 5.0) {
                    onFell.run();
                    onGroundImpact.accept(
                            dropF, new Vector3d(c.x, hipPos.y - restHeight * 0.72, c.z));
                }
                if (phys.airborne || phys.tipping) {
                    floor = hipPos.y - restHeight;
                    ground.set(floor);
                    if (phys.airborne) {
                        height.set(hipPos.y);
                        for (Limb l : supports) {
                            l.loose = true;
                            l.swinging = false;
                            l.contact = false;
                        }
                        phase = Phase.IDLE;
                        stepping = landing = null;
                        first = true;
                    }
                } else if (wasAir) {
                    floor = hipPos.y - restHeight * 0.72;
                    ground.to(floor, 10 / T, dt);
                    height.to(hipPos.y, 12 / T, dt);
                    for (Limb l : supports) {
                        l.capture();
                        l.groundRef = RECHECK;
                        l.loose = true;
                    }
                    unchecked = true;
                }
            } else {
                phys.tipPitch *= Math.exp(-3.0 * dt);
                phys.tipRoll *= Math.exp(-3.0 * dt);
                if (!plungingWet && !wetBelow && !footGaveWay && belly.hasGround()) {
                    double minFloor = belly.maxY() - restHeight * 0.28;
                    if (minFloor > floor) floor = minFloor;
                }
            }
            if (Math.abs(phys.tipPitch) > 1e-4 || Math.abs(phys.tipRoll) > 1e-4) {
                root.rot.rotateX(phys.tipPitch).rotateZ(phys.tipRoll);
            }
        }
        ground.to(floor, (plungingWet || footGaveWay ? 14 : 5) / T, dt);
        double limit = 1e9, hard = 1e9;
        for (Limb l : supports) {
            if (l.loose || l.busy) continue;
            Vector3d hip = root.rot.transform(new Vector3d(l.upper.offset)).sub(arm).add(mid);
            if (l.swinging && !l.contact && act != 1) {
                Vector3d to = l.target();
                limit =
                        soft(
                                limit,
                                to.y
                                        - l.soleY
                                        + l.reachUp(Math.hypot(to.x - hip.x, to.z - hip.z), 0.965)
                                        - hip.y
                                        + (1 - KinematicRig.ease(l.u() / 0.9))
                                                * KinematicRig.lerp(5 * scale, legLen, l.quick));
            }
            Vector3d j = l.joint();
            double d = Math.hypot(j.x - hip.x, j.z - hip.z),
                    free =
                            l.reaching
                                    ? (1 - KinematicRig.ease(l.u() / 0.9)) * l.len
                                    : l.swinging && !l.contact
                                            ? l.quick
                                                    * KinematicRig.bump(l.u() * 1.15)
                                                    * 0.35
                                                    * l.len
                                            : 0;
            if (act != 1) limit = soft(limit, j.y + l.reachUp(d, 0.965) - hip.y + free);
            hard = soft(hard, j.y + l.reachUp(d, 0.985) - hip.y + free);
        }
        double dip =
                mode == Mode.STAND
                        ? drop
                                * scale
                                * KinematicRig.bump(sinceContact / (0.6 * T))
                                * Math.min(1, fast * 1.5)
                                * (1 - run)
                        : 0;
        double y =
                height.to(Math.min(ground.x + want, limit), 7 / T, dt)
                        - dip
                        + bounce() * even
                        + learn.up
                        + reflex.up
                        + aDrop
                        + (a == null ? 0 : a.up);
        if (run > 0.02) y = -soft(-y, -(ground.x + KinematicRig.lerp(0.3, 0.64, run) * restHeight));
        if (mode == Mode.STAND && !phys.airborne && !phys.tipping) {
            y = Math.max(y, ground.x + 0.42 * restHeight);
        }
        root.pos.set(mid.x, soft(y, hard), mid.z).sub(arm);
    }

    private double bounce() {
        if (air <= 0 || mode != Mode.STAND) return 0;
        double full = airSeconds * Math.sqrt(legLen / LEG),
                g = 8 * hop * scale / (full * full),
                v0 = g * air / 2,
                x = sinceContact - stance;
        return x < 0
                ? -v0 * stance / Math.PI * Math.sin(Math.PI * sinceContact / stance)
                : x < air ? v0 * x - g * x * x / 2 : 0;
    }

    boolean airborne() {
        return mode == Mode.STAND
                && legL.swinging
                && !legL.contact
                && legR.swinging
                && !legR.contact;
    }

    private static double soft(double a, double b) {
        if (a > 1e8) return b;
        double k = 0.8, h = KinematicRig.clamp(0.5 + 0.5 * (b - a) / k, 0, 1);
        return KinematicRig.lerp(b, a, h) - k * h * (1 - h);
    }

    private final Map<Bone, Double> folds = new java.util.HashMap<>();

    private double fold(Limb l, boolean thigh, double dt, Ground world) {
        Bone of = thigh ? l.upper : l.lower;
        double x = folds.getOrDefault(of, 0.0);
        if (mode == Mode.CRAWL || !learn.missing() && x == 0 || !of.alive()) {
            folds.remove(of);
            return 0;
        }
        if (hulls == null) hull(new ArrayList<>());
        double gap = 1e9;
        Vector3d p = new Vector3d();
        for (Hull h : hulls)
            if (h.limb() == l && h.bone().alive() && h.bone() == l.upper == thigh)
                for (double[] o : h.pts()) {
                    h.bone().rot.transform(p.set(o[0], o[1], o[2])).add(h.bone().pos);
                    double g = world.top(p.x, p.z, ground.x);
                    if (!Double.isNaN(g)) gap = Math.min(gap, p.y - g);
                }
        x =
                KinematicRig.clamp(
                        x
                                + KinematicRig.clamp(
                                                (2 * scale - gap) / (thigh ? l.l1 : l.l2), -0.05, 1)
                                        * 1800
                                        * dt
                                        / Math.sqrt(scale),
                        0,
                        100);
        folds.put(of, x);
        return x;
    }

    private void solveClamped(Limb l, Quaterniond face, double wantSwivel, double dt) {
        if (l.loose) {
            l.solve(face, wantSwivel, dt);
            return;
        }
        Vector3d hip =
                l.upper.parent.rot.transform(new Vector3d(l.upper.offset)).add(l.upper.parent.pos);
        boolean leg = l.end != null && mode != Mode.CRAWL;
        double maxR = (l.swinging ? 0.96 : 0.995) * l.len;
        if (l.swinging) {
            double ox = l.goal.x, oy = l.goal.y, oz = l.goal.z;
            if (leg) {
                double maxY = hip.y - 0.32 * l.len;
                if (l.goal.y > maxY) l.goal.y = maxY;
            }
            Vector3d d = new Vector3d(l.goal).sub(hip);
            if (d.lengthSquared() > maxR * maxR) l.goal.set(d.normalize(maxR).add(hip));
            l.solve(face, wantSwivel, dt);
            l.goal.set(ox, oy, oz);
        } else {
            double ox = l.at.x, oy = l.at.y, oz = l.at.z;
            Vector3d g =
                    l.end == null
                            ? new Vector3d(l.at)
                            : l.footRot.transform(new Vector3d(0, -l.soleY, 0)).add(l.at);
            Vector3d origG = new Vector3d(g);
            Vector3d d = new Vector3d(g).sub(hip);
            if (d.lengthSquared() > maxR * maxR) g.set(d.normalize(maxR).add(hip));
            if (g.distanceSquared(origG) > 1e-9)
                l.at.add(g.x - origG.x, g.y - origG.y, g.z - origG.z);
            l.solve(face, wantSwivel, dt);
            l.at.set(ox, oy, oz);
        }
    }

    private void limbs(double dt, Ground world) {
        double T = stepPace(),
                om = 5 / T,
                clock = 2 * Math.PI * (time + phase0) / Math.sqrt(scale),
                fast = fast(),
                deg = Math.PI / 180;
        Quaterniond face = new Quaterniond().rotationY(yaw);
        for (Limb l : supports) {
            if (l.busy && action != null) {
                action.arm(l, dt);
                continue;
            }
            l.pole =
                    mode == Mode.CRAWL
                            ? l.end == null && (!flat || !moving && !l.swinging)
                                    ? hands.rest(l, world)
                                    : elbow(l)
                            : null;
            solveClamped(
                    l,
                    face,
                    l.end != null
                            ? (act >= 2 ? Math.signum(l.upper.offset.x) * Math.toRadians(18) : 0)
                            : Math.signum(l.upper.offset.x) * Math.toRadians(25),
                    dt);
            l.pole = null;
        }
        for (Limb l : arms) {
            if (l.support || !l.upper.alive()) continue;
            if (hands.has(l)) {
                l.pole = mode == Mode.CRAWL ? hands.rest(l, world) : null;
                solveClamped(l, face, Math.signum(l.upper.offset.x) * Math.toRadians(25), dt);
                l.pole = null;
                l.away = true;
                continue;
            }
            double s = l == armL ? 1 : -1,
                    w =
                            KinematicRig.clamp(scissor() * s, -1, 1)
                                    * Math.min(1, fast * 1.6)
                                    * (1 + s * armUneven * uneven);
            double swing =
                    (w > 0
                                    ? Math.min(
                                            KinematicRig.lerp(armBack, sprintArmBack, run),
                                            l.maxBack)
                                    : Math.min(
                                            KinematicRig.lerp(armForward, sprintArmForward, run),
                                            l.maxForward))
                            * KinematicRig.lerp(ARM_GAIN, 1.15, run)
                            * w;
            double idle = 1.3 * Math.sin(clock / 6.1 + (s > 0 ? 0 : 2.1)),
                    hang = mode == Mode.CRAWL ? prone() ? -20 : -6 : -0.7 * pitch.x / deg;
            if (l.busy) {
                l.away = true;
                l.upper.follow();
                l.lower.follow();
                if (action != null) action.arm(l, dt);
                continue;
            }
            if (act == 2 || (act == 3 && actT < 0.72)) {
                double flick =
                        act == 3
                                ? Math.sin((actT / 0.65) * Math.PI * 4.0)
                                        * Math.max(0, 1 - actT / 0.72)
                                : 0;
                Vector3d groin =
                        root.rot
                                .transform(
                                        new Vector3d(pelvis)
                                                .add(
                                                        (s * 4.2 + 0.9 * flick) * scale,
                                                        (-1.8 + 0.85 * flick) * scale,
                                                        (8.2 + 0.6 * flick) * scale))
                                .add(root.pos);
                l.at.lerp(groin, Math.min(1, 9.5 * dt));
                l.swinging = false;
                l.loose = false;
                l.reaching = false;
                l.pole = root.rot.transform(new Vector3d(s * 1.0, -0.1, -0.25));
                solveClamped(l, face, s * Math.toRadians(45), dt);
                l.pole = null;
                l.away = true;
                continue;
            }
            if (l.away) {
                l.away = false;
                l.upper.follow();
                l.upper.read();
                l.lower.follow();
                l.lower.read();
            }
            if (act == 1) {
                double u = KinematicRig.clamp(actT / jumpDur(), 0, 1);
                double upPitch, outRoll, elb;
                if (u <= 0.24) {
                    double cu = KinematicRig.ease(u / 0.24);
                    upPitch = 34 * cu;
                    outRoll = 18 * cu;
                    elb = -52 * cu;
                } else if (u < 0.62) {
                    double au = KinematicRig.ease((u - 0.24) / 0.38);
                    upPitch = KinematicRig.lerp(34, -84, au);
                    outRoll = KinematicRig.lerp(18, 28, au);
                    elb = KinematicRig.lerp(-52, -34, au);
                } else if (u < 0.80) {
                    double su = KinematicRig.ease((u - 0.62) / 0.18);
                    upPitch = KinematicRig.lerp(-84, 26, su);
                    outRoll = KinematicRig.lerp(28, 18, su);
                    elb = KinematicRig.lerp(-34, -64, su);
                } else {
                    double ru = KinematicRig.ease((u - 0.80) / 0.20);
                    upPitch = KinematicRig.lerp(26, 0, ru);
                    outRoll = KinematicRig.lerp(18, 8, ru);
                    elb = KinematicRig.lerp(-64, -18, ru);
                }
                l.upper.free(upPitch * deg, 0, s * outRoll * deg, 6.5 / T, dt);
                if (l.lower.alive()) l.lower.free(elb * deg, 0, 0, 6.5 / T, dt);
                continue;
            }
            if (act == 5) {
                double k =
                        KinematicRig.ease(actT / 0.55)
                                * (1 - KinematicRig.ease((actT - 2.7) / 0.7));
                l.upper.free((10 * k) * deg, 0, s * (14 * k) * deg, 3.2 / T, dt);
                if (l.lower.alive()) l.lower.free((-24 * k) * deg, 0, 0, 3.2 / T, dt);
                continue;
            }
            boolean wading =
                    phys.airborne
                            || (rock != null
                                    && rock.wet(
                                            (int) Math.floor(c.x),
                                            (int) Math.floor(ground.x + 2.0 * scale),
                                            (int) Math.floor(c.z)));
            double wadePitch = wading ? -2.0 : 0.0;
            double wadeOut = wading ? 3.5 : 0.0;
            double wadeElbow = wading ? -5.0 : 0.0;
            l.upper.free(
                    (swing + idle + hang + wadePitch - 75 * learn.phantom(l)) * deg
                            + reflex.arm(l == armL ? 0 : 1),
                    0,
                    s * (learn.armsOut() + 14.0 + wadeOut + 0.8 * Math.sin(clock / 8.3)) * deg,
                    1.8 * om,
                    dt);
            double up = l.upper.pitch.x / deg,
                    ahead = KinematicRig.ease((6 - up) / (6 + Math.max(1, armForward))),
                    bend =
                            -(16 * fast + 12)
                                    + wadeElbow
                                    - KinematicRig.lerp(
                                            elbowFold * fast * ahead,
                                            sprintElbow - 10 + 10 * ahead,
                                            run)
                                    - 0.05 * T * l.upper.pitch.v / deg;
            if (l.lower.alive()) {
                double f = fold(l, false, dt, world);
                l.lower.free((bend - f) * deg, 0, 0, (f > 0 ? 5 : 1.3) * om, dt);
            }
        }
        for (Limb l : legs) {
            if (l.support || !l.upper.alive()) continue;
            if (l.busy) {
                l.away = true;
                l.upper.follow();
                l.lower.follow();
                if (action != null) action.arm(l, dt);
                continue;
            }
            if (l.away) {
                l.away = false;
                for (Bone b : new Bone[] {l.upper, l.lower, l.end})
                    if (b != null) {
                        b.follow();
                        b.read();
                    }
            }
            double drop = KinematicRig.clamp((height.x - ground.x - 4.5 * scale) / l.l1, 0.15, 1),
                    back =
                            Math.min(
                                    mode == Mode.CRAWL ? 96 : 80,
                                    Math.acos(drop) / deg + (mode == Mode.CRAWL ? 18 : 8));
            back = Math.min(125, back + 0.7 * fold(l, true, dt, world));
            double lean = Math.atan2(l.a.z, -l.a.y) / deg;
            l.upper.free(
                    (back
                                    + lean
                                    - (pitch.x - (mode == Mode.CRAWL ? chest() : 0)) / deg
                                    + 2 * Math.sin(clock / 5)
                                    - 55 * learn.phantom(l))
                            * deg,
                    0,
                    0,
                    om,
                    dt);
            if (l.lower.alive()) {
                double f = fold(l, false, dt, world);
                l.lower.free((70 - back * 0.5 + f) * deg, 0, 0, (f > 0 ? 5 : 1) * om, dt);
            }
            if (l.end != null && l.end.alive()) l.end.free(30 * deg, 0, 0, om, dt);
        }
        if (!head.alive()) return;
        if (mode == Mode.CRAWL && !prone()) {
            head.free((action == null ? 0 : action.headPitch) * deg, 0, 0, 3.2 / T, dt);
            return;
        }
        double ay = action == null ? 0 : action.headYaw, ap = action == null ? 0 : action.headPitch;
        double y = 0, p = 0;
        Vector3d glance = learn.looksAt() != null ? learn.looksAt() : reflex.looksAt();
        if (hasLook || hasGoal || glance != null) {
            head.follow();
            Vector3d d =
                    root.rot.transformInverse(
                            new Vector3d(glance != null ? glance : hasLook ? look : goal)
                                    .sub(head.pos));
            y = Math.atan2(d.x, d.z) / deg;
            p = -Math.atan2(d.y, Math.hypot(d.x, d.z)) / deg;
            double near = 1 - KinematicRig.ease((Math.abs(y) - 100) / 50);
            y = near * KinematicRig.clamp(y, -48, 48);
            p = near * KinematicRig.clamp(p, mode == Mode.CRAWL ? -50 : -25, 32);
        }
        if (act == 1) {
            double u = KinematicRig.clamp(actT / jumpDur(), 0, 1);
            double hp =
                    u <= 0.24
                            ? 18 * KinematicRig.ease(u / 0.24)
                            : u < 0.62
                                    ? KinematicRig.lerp(
                                            18, -14, KinematicRig.ease((u - 0.24) / 0.38))
                                    : KinematicRig.lerp(
                                            -14,
                                            24,
                                            KinematicRig.ease(Math.min(1, (u - 0.62) / 0.20)));
            head.free(hp * deg, 0, -0.5 * roll.x, 5.0 / T, dt);
            return;
        }
        if (act == 2) {
            head.free(-14 * deg, 0.25 * actSway, -0.5 * roll.x, 3.2 / T, dt);
            return;
        }
        if (act == 3) {
            if (actT < 0.65)
                head.free(
                        (-12 + 2.5 * Math.sin((actT / 0.65) * Math.PI * 4.0)) * deg,
                        0.15 * actSway,
                        0,
                        5.0 / T,
                        dt);
            else if (actT < 1.12) {
                double u = (actT - 0.65) / 0.47, env = Math.sin(Math.PI * u);
                head.free(
                        (-8 * (1 - u) + 6 * env) * deg,
                        Math.sin(u * Math.PI * 6.0) * 9 * env * deg,
                        Math.sin(u * Math.PI * 6.0 + 0.6) * 5 * env * deg,
                        9.0 / T,
                        dt);
            } else {
                double u = Math.min(1, (actT - 1.12) / 0.43);
                head.free((-4 * Math.sin(Math.PI * u)) * deg, 0, 0, 3.2 / T, dt);
            }
            return;
        }
        if (act == 5) {
            double k = KinematicRig.ease(actT / 0.5) * (1 - KinematicRig.ease((actT - 2.7) / 0.7));
            head.free(
                    (30 * k) * deg,
                    Math.sin(Math.max(0, actT - 0.55) * 2.6) * 10 * k * deg,
                    (6 * k) * deg,
                    4.0 / T,
                    dt);
            return;
        }
        head.free(
                (p + ap + sprintHead * run + 1.5 * Math.sin(clock / 5.3 + 0.8)) * deg
                        + reflex.headPitch,
                (y + ay + 3 * Math.sin(clock / 12.7)) * deg - 0.6 * twist.x + reflex.headYaw,
                -0.8 * roll.x,
                3.2 / T * (1 + 1.6 * reflex.alarm()),
                dt);
    }

    @Override
    public String status() {
        return String.format(
                "%s, %s, %.1f blocks/s, facing %.0f deg%s",
                mode,
                action != null
                        ? action.move.name
                        : tired > 0
                                ? "out of breath"
                                : run > 0.3
                                        ? "sprinting"
                                        : phase == Phase.IDLE ? "standing" : "stepping",
                v.x,
                Math.toDegrees(yaw),
                hasGoal
                        ? String.format(", goal %.0f,%.0f (%.0f away)", goal.x, goal.z, toGoal())
                        : "");
    }

    Ground beyond(Ground world) {
        return world instanceof Beyond
                ? world
                : new Beyond(world, climbs() * scale + 4, () -> started);
    }

    @Override
    public List<Limb> supports() {
        return supports;
    }
}
