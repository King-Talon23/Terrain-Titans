package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.SkyLife;
import com.kingtalon23.titans.behavior.TerritoryScout;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.SkyStrike;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.DragonShape;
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

public final class FlyingBody extends TitanBody {
    private static final Map<String, Map<String, Double>> ALL = new HashMap<>();

    public static void load(String kind) {
        Map<String, Double> m = new HashMap<>();
        try (InputStream in =
                FlyingBody.class.getResourceAsStream("/titans/moves/" + kind + ".json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("fly");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                    m.put(e.getKey(), MoveLibrary.num(e.getValue()));
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/"
                            + kind
                            + ".json: no numbers for its flight ("
                            + e
                            + "); using built-in ones");
        }
        ALL.put(kind, m);
    }

    public double n(String key, double d) {
        return my.getOrDefault(key, d);
    }

    public static double lives(String kind, double scale) {
        return number(kind, "lives", 500) * Math.max(1, scale);
    }

    public static double number(String kind, String key, double d) {
        return ALL.getOrDefault(kind, Map.of()).getOrDefault(key, d);
    }

    private double rad(String key, double d) {
        return Math.toRadians(n(key, d));
    }

    public enum Mode {
        GROUND,
        LEAP,
        AIR,
        LAND,
        FALL,
        DYING
    }

    public enum Busy {
        NONE,
        PREEN,
        SUN,
        SHAKE,
        HOP,
        SLEEP
    }

    private final Map<String, Double> my;
    public final double s, q, stand, span;
    private final Bone[] neck;
    private final Bone[][] wing = new Bone[2][];
    private final double[] plate;
    @Nullable private final Bone tail;
    private final Limb[] legs = new Limb[2];
    private final Vector3d[] home = new Vector3d[2];
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> limbs = new ArrayList<>();
    private final Random rng;
    public final FlyingPerchController.Land land = new FlyingPerchController.Land();
    public final TerritoryScout scout;
    public final boolean cones;
    public final boolean rocks;

    public boolean stills() {
        return cones || rocks;
    }

    private double perchLow, perched;
    private double lieP, lieR;
    private boolean sloped;

    private boolean slope() {
        double d = n("perchSlope", 0) * s,
                fx = Math.sin(yaw),
                fz = Math.cos(yaw),
                lx = Math.cos(yaw),
                lz = -Math.sin(yaw),
                y = groundY(),
                most = rad("perchSlopeMost", 30);
        double f = land.top(pos.x + fx * d, pos.z + fz * d, y),
                b = land.top(pos.x - fx * d, pos.z - fz * d, y),
                l = land.top(pos.x + lx * d, pos.z + lz * d, y),
                r = land.top(pos.x - lx * d, pos.z - lz * d, y);
        if (Double.isNaN(f) || Double.isNaN(b) || Double.isNaN(l) || Double.isNaN(r)) return false;
        lieP = KinematicRig.clamp(Math.atan2(f - b, 2 * d), -most, most);
        lieR = KinematicRig.clamp(Math.atan2(l - r, 2 * d), -most, most);
        log.accept(
                String.format(
                        "lies along the slope: %.0f degrees nose up, %.0f its left side up",
                        Math.toDegrees(lieP), Math.toDegrees(lieR)));
        return true;
    }

    private boolean settled(double after) {
        return perched > after && (sloped || n("perchSlope", 0) <= 0 || perched > after + 20);
    }

    @Nullable private final Bone jaw, tail2;
    private final List<Bone> order = new ArrayList<>();
    private final Map<Bone, Quaterniond> coneRot = new HashMap<>();
    private final Vector3d crater = new Vector3d();
    private double coneDrop, coned, smokes, roars, stir, craterR;
    private boolean coneSleep, crusted;
    private final Map<String, Bone> bones = new HashMap<>();
    @Nullable public java.util.function.Consumer<List<int[]>> crusts;
    @Nullable public Runnable uncrusts;
    @Nullable public Runnable paints, unpaints;
    private boolean painted;

    public Mode mode = Mode.GROUND;
    public Busy busy = Busy.NONE;
    public final Vector3d pos = new Vector3d();
    private double yaw, v, vy, turn, time, inMode, floor = Double.NaN;
    private final Spring pitch = new Spring(),
            roll = new Spring(),
            crouch = new Spring(),
            power = new Spring(),
            fold = new Spring(),
            brace = new Spring(),
            spread = new Spring(),
            fan = new Spring();
    private final Spring[] dip = {new Spring(), new Spring()};
    private double phase, lastBeat;
    double bodyYawFor;
    @Nullable public Vector3d round;
    double radius = 50, level = Double.NaN;
    int side = 1;
    private double bout, beats, ahead;
    private boolean beating;
    @Nullable Vector3d place;
    private final Vector3d gate = new Vector3d();
    private boolean gated, flares;
    private double tries;
    private double busyFor, busyAt, pause, stepWait, sway, hopped, hopTakes, hopUp, walkTo;
    private final Vector3d hopFrom = new Vector3d(), hopOver = new Vector3d();
    private int last = 1, preens = 1;
    private boolean leaves;
    private final Vector3d gaze = new Vector3d();
    private double headYaw, headPitch, gazeFor, tilt, tiltTo, nod;

    public FlyingBody(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, "head");
        my = ALL.getOrDefault(g.kind.id(), Map.of());
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 53 + 3);
        stand = g.joint(g.parts.get(0)).y();
        List<Bone> necks = new ArrayList<>();
        List<List<Bone>> w = List.of(new ArrayList<>(), new ArrayList<>());
        List<Double> long0 = new ArrayList<>();
        Bone fanned = null;
        double wide = 0;
        for (TitanShape.Part p : g.parts) {
            Bone b = bone.apply(p.name);
            if (p.name.startsWith("neck_")) necks.add(b);
            else if (p.name.equals("tail")) fanned = b;
            else if (p.name.startsWith("wing_")) {
                int i = p.name.charAt(5) == 'l' ? 0 : 1;
                w.get(i).add(b);
                double r = 0;
                for (long k : p.vox.keySet()) {
                    r = Math.max(r, Math.abs(TitanShape.kx(k) + 0.5 - g.joint(p).x()));
                    wide = Math.max(wide, Math.abs(TitanShape.kx(k) + 0.5));
                }
                if (i == 0) long0.add(r);
            }
        }
        span = wide;
        tail = fanned;
        neck = necks.toArray(new Bone[0]);
        plate = long0.stream().mapToDouble(x -> x).toArray();
        for (int i = 0; i < 2; i++) wing[i] = w.get(i).toArray(new Bone[0]);
        for (int i = 0; i < 2; i++) {
            String d = i == 0 ? "l" : "r";
            TitanShape.Part foot = part(g, "leg_" + d + "_foot");
            TitanShape.V j = g.joint(foot);
            double back = 0, front = 0, half = 0;
            for (long k : foot.vox.keySet()) {
                double z = TitanShape.kz(k) + 0.5 - j.z();
                back = Math.min(back, z);
                front = Math.max(front, z);
                half = Math.max(half, Math.abs(TitanShape.kx(k) + 0.5 - j.x()));
            }
            legs[i] =
                    new Limb(
                            bone.apply("leg_" + d + "_upper"),
                            bone.apply("leg_" + d + "_lower"),
                            bone.apply("leg_" + d + "_foot"),
                            null,
                            -j.y(),
                            back,
                            front,
                            half);
            home[i] = new Vector3d(j.x(), 0, j.z());
            limbs.add(legs[i]);
            members.add(
                    new Member(
                            (i == 0 ? "left" : "right") + " leg",
                            new Bone[] {legs[i].upper, legs[i].lower, legs[i].end},
                            legs[i],
                            i == 0 ? 1 : -1,
                            true,
                            false));
        }
        for (int i = 0; i < 2; i++)
            members.add(
                    new Member(
                            (i == 0 ? "left" : "right") + " wing",
                            wing[i],
                            null,
                            i == 0 ? 1 : -1,
                            false,
                            true));
        if (tail != null) members.add(new Member("tail", new Bone[] {tail}, null, 0, false, false));
        for (TitanShape.Part p : g.parts) {
            TitanShape.V j = g.joint(p);
            int[] b = TitanShape.bounds(p);
            boxes.put(
                    bone.apply(p.name),
                    new double[] {
                        b[0] - j.x(),
                        b[1] - j.y(),
                        b[2] - j.z(),
                        b[3] + 1 - j.x(),
                        b[4] + 1 - j.y(),
                        b[5] + 1 - j.z()
                    });
        }
        beakEnd.set(0, 0.5 * s, 0.94 * boxes.get(head)[5]);
        learn = new CombatLearning(this, seed);
        scout = new TerritoryScout(this, seed);
        cones = g.kind.cones();
        rocks = g.kind.perches();
        jaw = has(g, "jaw") ? bone.apply("jaw") : null;
        tail2 = has(g, "tail_2") ? bone.apply("tail_2") : null;
        if (g instanceof DragonShape d) {
            chains = new ArrayList<>();
            for (int i = 0; i < 2; i++) chains.add(wing[i]);
            if (tail != null)
                chains.add(tail2 != null ? new Bone[] {tail, tail2} : new Bone[] {tail});
            List<Bone> nk = new ArrayList<>(List.of(neck));
            nk.add(head);
            if (has(g, "jaw")) nk.add(bone.apply("jaw"));
            chains.add(nk.toArray(new Bone[0]));
            for (Bone[] c : chains) {
                double far = 0, along = 0;
                for (int k = 0; k < c.length; k++) {
                    if (k > 0) along += c[k].offset.length();
                    double[] l = d.lows.get(own(c[k]));
                    if (l != null)
                        for (int i = 0; i < l.length; i += 3)
                            far =
                                    Math.max(
                                            far,
                                            along
                                                    + Math.sqrt(
                                                            l[i] * l[i]
                                                                    + l[i + 1] * l[i + 1]
                                                                    + l[i + 2] * l[i + 2]));
                }
                chainReach.put(c[0], far);
            }
        }
        Bone last = tail2 != null ? tail2 : tail;
        if (last != null) {
            double[] c = boxes.get(last);
            int i = 0;
            for (int a = 1; a < 3; a++)
                if (Math.max(-c[a], c[a + 3]) > Math.max(-c[i], c[i + 3])) i = a;
            double[] e = {(c[0] + c[3]) / 2, (c[1] + c[4]) / 2, (c[2] + c[5]) / 2};
            e[i] = -c[i] > c[i + 3] ? c[i] : c[i + 3];
            tailEnd.set(e[0], e[1], e[2]);
        }
        if (rocks) perch(g, bone);
        if (cones && g instanceof DragonShape d) {
            TitanShape.V rj = g.joint(g.parts.get(0)), c = d.crater();
            crater.set(c.x() - rj.x(), c.y() - rj.y(), c.z() - rj.z());
            craterR = d.craterRadius();
            coneDrop = d.coneDrop();
            double[] nk = d.coneNeck();
            for (TitanShape.Part p : g.parts) {
                if (p.parent == null) continue;
                Bone b = bone.apply(p.name);
                order.add(b);
                bones.put(p.name, b);
                String nm = p.name;
                Quaterniond r = new Quaterniond();
                if (nm.equals("neck_1")) r.rotateX(Math.toRadians(nk[0]));
                else if (nm.equals("neck_2")) r.rotateX(Math.toRadians(nk[1]));
                else if (nm.equals("head")) r.rotateX(Math.toRadians(nk[2]));
                else if (nm.startsWith("wing_")) {
                    int side = nm.charAt(5) == 'l' ? 1 : -1, i = nm.charAt(7) - '0';
                    r.rotateY(side * rad("coneWing" + i + "Yaw", 0))
                            .rotateZ(-side * rad("coneWing" + i + "Roll", 0))
                            .rotateX(rad("coneWing" + i + "Pitch", 0));
                } else if (nm.endsWith("_upper")) r.rotateX(rad("coneThigh", -60));
                else if (nm.endsWith("_lower")) r.rotateX(rad("coneShin", 100));
                else if (nm.equals("tail"))
                    r.rotateX(rad("coneTailDown", -6)).rotateY(rad("coneTailRound", 14));
                coneRot.put(b, r);
            }
        }
    }

    private void perch(TitanShape g, java.util.function.Function<String, Bone> bone) {
        double up = rad("perchUp", 78);
        TitanShape.Part body = g.parts.get(0);
        TitanShape.V rj = g.joint(body);
        Quaterniond tilt = new Quaterniond().rotateX(-up);
        Vector3d p = new Vector3d();
        double low = 1e9;
        for (long k : body.vox.keySet()) {
            tilt.transform(
                    p.set(
                            TitanShape.kx(k) + 0.5 - rj.x(),
                            TitanShape.ky(k) + 0.5 - rj.y(),
                            TitanShape.kz(k) + 0.5 - rj.z()));
            low = Math.min(low, p.y);
        }
        perchLow = low;
        for (TitanShape.Part q : g.parts) {
            if (q.parent == null) continue;
            Bone b = bone.apply(q.name);
            order.add(b);
            bones.put(q.name, b);
            String nm = q.name;
            Quaterniond c = new Quaterniond();
            if (nm.equals("neck_1")) c.rotateX(rad("perchNeck1", 110));
            else if (nm.equals("neck_2")) c.rotateX(rad("perchNeck2", 90));
            else if (nm.equals("head")) c.rotateX(rad("perchHead", 40));
            else if (nm.endsWith("_upper")) c.rotateX(up + rad("perchThigh", 10));
            else if (nm.endsWith("_lower")) c.rotateX(rad("perchShin", -20));
            else if (nm.endsWith("_foot")) c.rotateX(rad("perchFoot", 0));
            else if (nm.equals("tail")) c.rotateX(rad("perchTail", -50));
            else if (nm.startsWith("antenna_"))
                c.rotateY((nm.endsWith("_l") ? 1 : -1) * rad("perchAntennaYaw", 0))
                        .rotateX(rad("perchAntenna", 0));
            else if (nm.startsWith("hindwing_"))
                c.rotateY((nm.endsWith("_l") ? 1 : -1) * rad("perchHind", 0));
            else continue;
            coneRot.put(b, c);
        }
    }

    static String own(Bone b) {
        return b.name.substring(b.name.lastIndexOf('.') + 1);
    }

    private static boolean has(TitanShape g, String n) {
        for (TitanShape.Part p : g.parts) if (p.name.equals(n)) return true;
        return false;
    }

    private static TitanShape.Part part(TitanShape g, String n) {
        for (TitanShape.Part p : g.parts) if (p.name.equals(n)) return p;
        throw new IllegalArgumentException("no part " + n);
    }

    @Override
    public double yaw() {
        return yaw;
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
        return head.alive()
                ? new Vector3d(head.pos)
                : root.rot.transform(new Vector3d(0, 6 * s, 16 * s)).add(root.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -14 * s)).add(root.pos);
    }

    @Override
    public double groundY() {
        return pos.y - stand;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double climbs() {
        return Math.max(50, 64 / s);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new SkyLife(mind, this, around, seed);
    }

    @Override
    public double sees() {
        return busy == Busy.SLEEP || coned > 0 ? 0 : n("sees", 320);
    }

    @Override
    public boolean asleep() {
        return stills() && (coneSleep || coned > 0);
    }

    @Override
    public boolean sleeping() {
        return stills() && coneSleep;
    }

    @Override
    public boolean wakesNear() {
        return !stills();
    }

    @Override
    public void stirs(double more) {
        stir = KinematicRig.clamp(more, 0, 1);
    }

    @Override
    public double bears(Vector3d at) {
        if (rocks) return n("perchBears", 6);
        Vector3d c = vent();
        return Math.hypot(at.x - c.x, at.z - c.z) < (craterR + 2.5) * s && at.y > c.y - 8 * s
                ? n("craterWakes", 1.5)
                : n("bears", 25);
    }

    @Override
    public void bedded(boolean first) {
        if (!stills()) return;
        coneSleep = true;
        coned = 1;
        perched = 0;
        does(Busy.SLEEP);
        halt();
        if (rocks) {
            fold.set(1);
            sits.set(1);
        }
    }

    public boolean folds() {
        if (!stills() || mode != Mode.GROUND || act != null || coneSleep) return false;
        halt();
        does(Busy.SLEEP);
        coneSleep = true;
        perched = 0;
        log.accept(
                rocks
                        ? "shuts its wings tight and sits up on its edge, its head on its chest: a"
                                + " spire of rock"
                        : "folds itself into a cone, its head down in the crater");
        return true;
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (!coneSleep) return;
        if (rocks) {
            coneSleep = false;
            busy = Busy.NONE;
            stir = 0;
            sloped = false;
            if (painted) {
                painted = false;
                if (unpaints != null) unpaints.run();
            }
            log.accept(
                    "wakes"
                            + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                            + ": the spire of rock stirs, lifts its head and opens its wings");
            return;
        }
        coneSleep = false;
        busy = Busy.NONE;
        stir = 0;
        roars = n("roars", 2.5) * q;
        if (crusted && uncrusts != null) uncrusts.run();
        crusted = false;
        Vector3d c = vent();
        shows.at("erupt", c, 1.3 * q);
        for (int i = 0; i < 3; i++)
            shows.at(
                    "vent",
                    new Vector3d(c)
                            .add(
                                    (rng.nextDouble() - 0.5) * 4 * s,
                                    i * 2 * s,
                                    (rng.nextDouble() - 0.5) * 4 * s),
                    1.4 * q);
        log.accept(
                "wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + ": its crater erupts and it unfolds");
    }

    Vector3d vent() {
        return root.rot.transform(new Vector3d(crater)).add(root.pos);
    }

    @Override
    public double farsighted() {
        return mode == Mode.GROUND ? n("sharp", 1.6) : n("sharpUp", 2.4);
    }

    @Override
    public String mood(TitanMind.Want w) {
        boolean up = mode != Mode.GROUND;
        return switch (w) {
            case WANDER -> up ? "soar" : "go up";
            case REST -> up ? "come down to an edge" : "sit";
            case FUSS -> up ? "play in the wind" : "see to its feathers";
            case LOOK -> up ? "look down at somebody" : "watch somebody from its edge";
            case SEARCH -> up ? "search from above" : "listen";
            case WARN -> up ? "come low over them" : "spread itself against them";
            case OFF -> up ? "throw them off in steep turns" : "shake them off";
            case HURT -> "drive them away";
            case FLEE -> up ? "get up out of their reach" : "go up and away";
        };
    }

    @Override
    public String idles() {
        return mode == Mode.GROUND ? "has sat here" : "has been over one place";
    }

    @Override
    public boolean aloft() {
        return (mode == Mode.AIR || mode == Mode.LAND) && pos.y - stand - floor > 12 * s;
    }

    @Override
    public boolean hollow() {
        return time > heavy;
    }

    private double heavy;

    @Override
    public double effort() {
        return mode == Mode.GROUND ? super.effort() : beating || mode == Mode.LEAP ? 1 : 0.4;
    }

    @Override
    public double off(Vector3d at) {
        double d = Math.hypot(at.x - pos.x, at.z - pos.z);
        return mode == Mode.GROUND ? d : Math.hypot(d, Math.max(0, pos.y - 0.5 * stand - at.y));
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double follows() {
        return 25;
    }

    @Override
    public double followSlack() {
        return 10;
    }

    @Override
    public boolean ready() {
        return started
                && act == null
                && !down()
                && (mode == Mode.GROUND
                        ? busy == Busy.NONE && !leaves && standsStill()
                        : mode == Mode.AIR);
    }

    @Override
    public boolean standing() {
        return ready() && mode == Mode.GROUND;
    }

    @Override
    public boolean upright() {
        return mode == Mode.GROUND;
    }

    @Override
    public boolean lying() {
        return false;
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
        return mode == Mode.GROUND ? limbs : List.of();
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return head.alive();
    }

    @Override
    public Fall falls(Member lost) {
        boolean other = lost.limb() == legs[0] ? claw(1) : claw(0);
        return new Fall(
                !other,
                false,
                mode != Mode.GROUND
                        ? "lists in the air"
                        : other ? "stands on the other leg" : "sinks on to its breast");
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
        return 20;
    }

    public boolean flies() {
        return mode == Mode.AIR || mode == Mode.LAND || mode == Mode.LEAP;
    }

    public boolean standsStill() {
        return !legs[0].swinging && !legs[1].swinging;
    }

    @Override
    public String posture() {
        return switch (mode) {
            case GROUND ->
                    switch (busy) {
                        case PREEN -> "preening";
                        case SUN -> "spreading its wings in the sun";
                        case SHAKE -> "shaking its feathers";
                        case HOP -> "hopping";
                        case SLEEP -> "sleeping";
                        default -> down() ? "struggling up" : moving ? "walking" : "standing";
                    };
            case LEAP -> "taking off";
            case AIR ->
                    round != null
                            ? beating ? "circling, beating its wings" : "circling"
                            : beating ? "flying, beating its wings" : "gliding";
            case LAND -> flares ? "touching down" : "coming down to land";
            case FALL -> "falling";
            case DYING -> "dying";
        };
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %.0f over the ground, leaning %.0f degrees, knows %d places to"
                        + " sit%s",
                posture(),
                v,
                Double.isNaN(floor) ? 0 : pos.y - stand - floor,
                -Math.toDegrees(roll.x),
                scout.spots.size(),
                hasGoal
                        ? String.format(
                                ", %.0f blocks to go", Math.hypot(goal.x - pos.x, goal.z - pos.z))
                        : "");
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        if (keep > 0) {
            wish = null;
            super.makesFor(x, 0, z, keep, extra);
            double h = y + n("height", 48) * 0.7 * s;
            if (mode == Mode.GROUND) {
                if (leaves || Math.hypot(x - pos.x, z - pos.z) < keep + n("walksTo", 45) * s)
                    return;
                circle(x, h, z, n("circle", 50) * s, 0);
            } else if (round == null) circle(x, h, z, n("circle", 50) * s, 0);
            else round.set(x, h, z);
            return;
        }
        boolean same = hasGoal && Math.hypot(x - goal.x, z - goal.z) < 4 * s;
        super.makesFor(x, Double.isNaN(y) ? 0 : y, z, keep, extra);
        if (same && mode != Mode.GROUND) {
            if (wish != null || place != null) return;
            if (round != null) {
                round.x = x;
                round.z = z;
            }
            return;
        }
        wish = null;
        double d = Math.hypot(x - pos.x, z - pos.z);
        if (!Double.isNaN(y)) {
            circle(x, y, z, n("circle", 50) * s, 0);
            return;
        }
        if (mode == Mode.GROUND && d < n("walksTo", 45) * s) {
            moving = true;
            return;
        }
        if (wet(x, land.top(x, z, pos.y), z)) {
            circle(x, land.top(x, z, pos.y) + n("height", 48) * 0.6 * s, z, n("circle", 50) * s, 0);
            log.accept("there is water; it circles over that");
            return;
        }
        circle(x, scout.high(x, z, 50 * s) + stand + 30 * s, z, n("circle", 50) * 0.8 * s, 0);
        wish = new Vector3d(x, 0, z);
        wished = 0;
        refused = 0;
        scout.hunts();
    }

    @Nullable private Vector3d wish;
    private double wished;

    private void seeks(double dt) {
        double far = n("seeks", 70) * s + 12;
        for (int i = 0; i < 12; i++) {
            double a = rng.nextDouble() * 6.3, r = (far + 0.9 * span) * Math.sqrt(rng.nextDouble());
            land.top(wish.x + Math.sin(a) * r, wish.z + Math.cos(a) * r, pos.y);
        }
        if (Math.hypot(pos.x - wish.x, pos.z - wish.z) > 2 * radius + 60 * s) return;
        double was = wished;
        wished += dt;
        if (was == 0)
            log.accept(
                    String.format(
                            "looks the land over round %.0f, %.0f for a place to come down",
                            wish.x, wish.z));
        if (Math.floor(was) != Math.floor(wished))
            round.y = scout.high(wish.x, wish.z, radius) + stand + 30 * s;
        if (wished < 2.5 || !scout.hunting() && Math.floor(was) == Math.floor(wished)) return;
        TerritoryScout.Spot p = scout.hunt(wish.x, wish.z, far);
        if (p != null) {
            log.accept(
                    String.format(
                            "lands at %.0f, %.0f, %.0f blocks from where it was sent",
                            p.x(), p.z(), Math.hypot(p.x() - wish.x, p.z() - wish.z)));
            land(p.x(), p.z());
            return;
        }
        if (wished < 45 || scout.hunting()) return;
        p = scout.best(wish.x, wish.z, 4 * far, 1.5, x -> true);
        log.accept(
                String.format(
                        "gives up on %.0f, %.0f: no place within %.0f blocks will do (%s); %s",
                        wish.x,
                        wish.z,
                        far,
                        scout.why(),
                        p == null
                                ? "circles there"
                                : String.format(
                                        "lands at %.0f, %.0f instead, %.0f blocks off",
                                        p.x(), p.z(), Math.hypot(p.x() - wish.x, p.z() - wish.z))));
        if (p != null) {
            land(p.x(), p.z());
            return;
        }
        wish = null;
        super.halt();
    }

    @Override
    public void halt() {
        super.halt();
        busyFor = 0;
    }

    public void soar() {
        double r = n("circle", 50) * s;
        circle(pos.x, scout.high(pos.x, pos.z, r) + stand + n("height", 48) * s, pos.z, r, 0);
    }

    @Override
    public String cue(String what, Vector3d by) {
        threat = false;
        wish = null;
        if (busy == Busy.SLEEP && !(stills() && coneSleep)) wakes();
        if (act != null) act.abort();
        switch (what) {
            case "fly", "soar" -> {
                soar();
                return "goes up and circles";
            }
            case "pass" -> {
                Vector3d l = light();
                over(
                        by,
                        l == null ? Math.atan2(by.x - pos.x, by.z - pos.z) : Math.atan2(l.x, l.z),
                        n("passes", 4) * s,
                        95 * s,
                        85 * s,
                        1.15);
                return leaves ? "goes up and then comes over you" : "comes round and then over you";
            }
            case "swoop" -> {
                if (mode != Mode.AIR) return "it must be in the air for that";
                over(
                        new Vector3d(
                                pos.x + Math.sin(yaw) * 75 * s, 0, pos.z + Math.cos(yaw) * 75 * s),
                        yaw,
                        12 * s,
                        75 * s,
                        80 * s,
                        1.25);
                return "drops down and pulls up again";
            }
            case "threat" -> {
                if (mode != Mode.GROUND) return "it must stand for that";
                halt();
                faces(to(by));
                threat = true;
                foe.set(by);
                shows.at("cry", face(), q);
                return "spreads its wings against you";
            }
            case "sleep" -> {
                if (stills())
                    return folds()
                            ? rocks
                                    ? "sits up on its edge, a spire of rock"
                                    : "folds itself into a cone"
                            : "it must stand for that";
                return acts(Busy.SLEEP);
            }
            case "wake" -> {
                if (!stills() || !coneSleep) return "is awake already";
                rouse(by);
                return rocks ? "wakes and opens its wings" : "erupts and unfolds";
            }
            case "land" -> {
                if (!flies()) return "it stands already";
                TerritoryScout.Spot p = scout.best(pos.x, pos.z, 200 * s + 60, 0.12, x -> true);
                if (p != null) land(p.x(), p.z());
                return p == null
                        ? "knows no clear, level place near here yet; let it circle a little longer"
                        : String.format("comes down at %.0f, %.0f", place.x, place.z);
            }
            case "preen" -> {
                return acts(Busy.PREEN);
            }
            case "sun" -> {
                return acts(Busy.SUN);
            }
            case "shake" -> {
                return acts(Busy.SHAKE);
            }
            case "hop" -> {
                if (mode != Mode.GROUND) return "it must stand for that";
                halt();
                return hop(yaw, n("hopFar", 9) * s) ? "hops" : "has no room to hop there";
            }
            default -> {
                return null;
            }
        }
    }

    @Override
    public String cues() {
        return cones
                ? "fly, pass, swoop, land, hop, threat, sleep, wake"
                : "fly, pass, swoop, land, hop, preen, sun, shake, threat, sleep";
    }

    private String acts(Busy b) {
        if (mode != Mode.GROUND) return "it must stand for that";
        halt();
        does(b);
        return posture();
    }

    public void does(Busy b) {
        busy = b;
        busyAt = 0;
        moving = false;
        busyFor =
                switch (b) {
                    case PREEN -> (5 + 4 * rng.nextDouble()) * q;
                    case SUN -> (11 + 8 * rng.nextDouble()) * q;
                    case SHAKE -> 1.6 * q;
                    case SLEEP -> 1e9;
                    default -> 0;
                };
        if (b == Busy.PREEN) preens = rng.nextBoolean() ? 1 : -1;
    }

    public void wakes() {
        if (busy == Busy.SLEEP) busy = Busy.NONE;
    }

    public void faces(double way) {
        faceYaw = way;
    }

    public double to(Vector3d at) {
        return Math.atan2(at.x - pos.x, at.z - pos.z);
    }

    public boolean leaving() {
        return leaves || mode == Mode.LEAP;
    }

    public boolean passing() {
        return pass != null;
    }

    public boolean lined() {
        return pass != null && lined;
    }

    public void passMoves(double x, double z) {
        if (pass != null) {
            pass.x = x;
            pass.z = z;
        }
    }

    double passWay() {
        return passYaw;
    }

    public boolean close() {
        return mode == Mode.LAND && gated;
    }

    public boolean mayFly() {
        return !lame() && head.alive() && !down();
    }

    public boolean lame() {
        return Math.min(lift(0), lift(1)) < 0.5;
    }

    public boolean night() {
        return sky != null && sky.night();
    }

    @Nullable
    public Vector3d light() {
        return sky == null ? null : sky.light();
    }

    public boolean stares, threat;
    public double wild;
    private double faceYaw = Double.NaN;
    private final Spring rears = new Spring(), sits = new Spring();
    private final Vector3d foe = new Vector3d(), stood = new Vector3d();
    private double menace, dartAt, dartNext, treadNext, comesNext, comesFor;

    private boolean menaces(double dt) {
        if (!threat || busy != Busy.NONE || leaves) {
            menace = 0;
            return false;
        }
        if (menace == 0) {
            stood.set(pos);
            dartAt = -9;
            dartNext = 0.9 * q;
            treadNext = 0.7 * q;
            comesNext = 2 * q;
            comesFor = 0;
        }
        if (hasLook) foe.set(look);
        menace += dt;
        comesFor -= dt;
        if (menace > dartNext) {
            dartAt = menace;
            dartNext = menace + (0.9 + 1.5 * rng.nextDouble()) * q;
            tiltTo = (rng.nextDouble() - 0.5) * 0.9;
            if (rng.nextDouble() < 0.4) shows.at("cry", face(), 0.5 * q);
        }
        double way = to(foe), far = Math.hypot(foe.x - pos.x, foe.z - pos.z);
        if (!moving && Math.abs(KinematicRig.wrap(way - yaw)) > 0.3) faceYaw = way;
        if (menace > comesNext) {
            comesNext = menace + (2.2 + 2 * rng.nextDouble()) * q;
            comesFor = (0.9 + 0.8 * rng.nextDouble()) * q;
        }
        if (comesFor <= 0
                || far < n("threatNear", 15) * s
                || Math.hypot(pos.x - stood.x, pos.z - stood.z) > n("threatFar", 18) * s
                || Math.abs(KinematicRig.wrap(way - yaw)) > 0.6) return false;
        for (double d : new double[] {6, 11}) {
            double f =
                    land.top(
                            pos.x + Math.sin(way) * d * s,
                            pos.z + Math.cos(way) * d * s,
                            pos.y - stand);
            if (Double.isNaN(f) || Math.abs(f - (pos.y - stand)) > 4 * s) {
                comesFor = 0;
                return false;
            }
        }
        return true;
    }

    private double darts() {
        double t = (menace - dartAt) / q;
        return menace == 0 || t < 0
                ? 0
                : t < 0.16
                        ? KinematicRig.ease(t / 0.16)
                        : t < 0.3 ? 1 : 1 - KinematicRig.ease((t - 0.3) / 0.5);
    }

    @Nullable private Vector3d pass;
    private double passYaw, passHigh, passFrom, passTo, passFast;
    private boolean lined;

    public void over(
            Vector3d at, double way, double high, double before, double after, double fast) {
        pass = new Vector3d(at);
        passYaw = way;
        passHigh = high;
        passFrom = before;
        passTo = after;
        passFast = fast;
        lined = direct = turning = false;
        tries = 0;
        round = null;
        place = null;
        gated = false;
        if (mode == Mode.LAND) to(Mode.AIR);
        up();
    }

    private boolean direct, turning;

    public void comes(Vector3d at, double high, double after, double fast) {
        over(at, to(at), high, 60 * s, after, fast);
        direct = true;
    }

    private void passes(double dt) {
        double sn = Math.sin(passYaw),
                cs = Math.cos(passYaw),
                dx = pos.x - pass.x,
                dz = pos.z - pass.z,
                along = dx * sn + dz * cs,
                beside = dx * cs - dz * sn,
                f = land.top(pass.x, pass.z, pos.y),
                low = (Double.isNaN(f) ? floor : f) + stand + passHigh,
                cruise = n("speed", 17) * q;
        if (!lined && direct) {
            double d = Math.hypot(dx, dz),
                    way = Math.atan2(-dx, -dz),
                    off = KinematicRig.wrap(way - yaw);
            if (Math.abs(off) < 0.25 && d > 40 * s) {
                passYaw = way;
                lined = true;
                return;
            }
            if ((tries += dt) > 45 * q) {
                pass = null;
                soar();
                return;
            }
            double out = Math.max(80 * s, 1.25 * (pos.y - low) + 45 * s);
            turning =
                    turning
                            ? d > 34 * s || Math.abs(off) < 0.5
                            : d > out || Math.abs(off) < 0.6 && d > 45 * s;
            fly(
                    dt,
                    turning ? way : Math.abs(off) > 1.8 ? way + Math.PI : yaw,
                    Math.max(low + 26 * s, Math.min(pos.y, low + 40 * s)),
                    cruise * passFast,
                    false);
            return;
        }
        if (!lined) {
            double off = KinematicRig.wrap(passYaw - yaw), r = 1.25 * n("tightest", 34) * s;
            if (along < -0.6 * passFrom
                    && Math.abs(beside) < 10 * s + 0.15 * -along
                    && Math.abs(off) < 0.7) {
                lined = true;
                return;
            }
            if ((tries += dt) > 60 * q) {
                pass = null;
                soar();
                return;
            }
            double way = beside >= 0 ? 1 : -1,
                    mx = pass.x - sn * passFrom + cs * way * r,
                    mz = pass.z - cs * passFrom - sn * way * r,
                    ox = pos.x - mx,
                    oz = pos.z - mz,
                    d = Math.hypot(ox, oz),
                    out = Math.atan2(ox, oz),
                    in = KinematicRig.clamp((d - r) / (0.6 * r), -1, 1),
                    turns = way;
            double want =
                    d > 1.8 * r
                            ? Math.atan2(-ox, -oz) - turns * Math.asin(Math.min(1, r / d))
                            : out + turns * (Math.PI / 2 + in * 1.1);
            fly(dt, want, Math.max(low + 26 * s, Math.min(pos.y, low + 40 * s)), cruise, false);
            return;
        }
        boolean by = along > 12 * s;
        fly(
                dt,
                passYaw - Math.atan2(beside, 26 * s),
                by
                        ? low + 34 * s
                        : low
                                + Math.max(0, -along - (direct ? 30 * s + 1.1 * q * v : 22 * s))
                                        * 0.32,
                cruise * passFast,
                false);
        if (along > passTo) {
            pass = null;
            level = pos.y + 12 * s;
        }
    }

    public void circle(double x, double y, double z, double r, int way) {
        round = new Vector3d(x, y, z);
        radius = r;
        level = y;
        if (way != 0) side = way;
        else side = KinematicRig.wrap(Math.atan2(x - pos.x, z - pos.z) - yaw) >= 0 ? 1 : -1;
        place = null;
        gated = false;
        pass = null;
        if (mode == Mode.LAND) to(Mode.AIR);
        up();
    }

    public void land(double x, double z) {
        double y = land.top(x, z, pos.y);
        place = new Vector3d(x, Double.isNaN(y) ? pos.y - stand : y, z);
        round = null;
        pass = null;
        gated = false;
        tries = 0;
        probed = 0;
        approach();
        up();
    }

    public void strolls(double x, double z) {
        super.makesFor(x, 0, z, 0, 0);
        moving = true;
    }

    public boolean wet(double x, double y, double z) {
        return water != null && !Double.isNaN(water.surface(x, z, y + 1));
    }

    private double leaveYaw, wets, calls = 6;

    private void up() {
        if (mode != Mode.GROUND) return;
        if (Math.min(lift(0), lift(1)) < 0.5 || !head.alive() || down()) {
            round = null;
            place = null;
            pass = null;
            if (!down() && time > refusedUp) {
                refusedUp = time + 10;
                log.accept(
                        head.alive() ? "cannot fly any more" : "does not fly where it cannot see");
            }
            return;
        }
        if (act != null) act.abort();
        if (!leaves || busy == Busy.NONE) {
            leaves = true;
            leaveYaw = yaw;
            double best = 1e9;
            double to =
                    round != null
                            ? Math.atan2(round.x - pos.x, round.z - pos.z)
                            : place != null ? Math.atan2(place.x - pos.x, place.z - pos.z) : yaw;
            for (int i = 0; i < 12; i++) {
                double a = yaw + i * Math.PI / 6,
                        bad =
                                over(Math.sin(a), Math.cos(a)) / s
                                        + 5 * Math.abs(KinematicRig.wrap(a - yaw))
                                        + 3 * Math.abs(KinematicRig.wrap(a - to));
                if (bad < best) {
                    best = bad;
                    leaveYaw = a;
                }
            }
        }
        busy = Busy.NONE;
        threat = false;
        faceYaw = Double.NaN;
        super.halt();
    }

    private int probed;
    private double refusedUp;

    private boolean probes() {
        if (sky == null
                || probed >= TerritoryScout.FEELS
                || probed == 0 && scout.sure(place.x, place.z)) return true;
        for (int i = 0; i < 10; i++, probed++) {
            String no = scout.bars(place.x, place.y, place.z, probed);
            if (no == null || no.isEmpty()) continue;
            log.accept(
                    String.format("no room for its wings at %.0f, %.0f: %s", place.x, place.z, no));
            double px = place.x, pz = place.z;
            scout.refuse(px, pz, 900);
            if (wish != null) {
                place = null;
                gated = false;
                to(Mode.AIR);
                circle(
                        wish.x,
                        scout.high(wish.x, wish.z, 50 * s) + stand + 30 * s,
                        wish.z,
                        n("circle", 50) * 0.8 * s,
                        0);
                return false;
            }
            TerritoryScout.Spot p = scout.near(px, pz, 70 * s + 10);
            if (p == null) p = scout.best(px, pz, 200 * s + 60, 0.15, q -> true);
            if (p != null && refused++ < 6) land(p.x(), p.z());
            else {
                refused = 0;
                place = null;
                gated = false;
                to(Mode.AIR);
                soar();
                log.accept("finds no clear place to land, and circles");
            }
            return false;
        }
        return true;
    }

    private int refused;

    @Override
    void tick(double dt, Ground land0) {
        land.sky = sky;
        Ground world =
                (x, z, near) -> {
                    double f = land0.top(x, z, near);
                    return Double.isNaN(f) ? land0.top(x, z, near - 60) : f;
                };
        land.tick(world, pos, dt);
        if (!started) takeOver(world);
        time += dt;
        inMode += dt;
        unlift();
        if (cones && coneSleep && coned >= 1 && crusted) {
            smoke(dt);
            return;
        }
        if (rocks && coneSleep && coned >= 1 && settled(3)) return;
        learn.tick(dt);
        reflex.tick(dt, 1);
        double f = land.top(pos.x, pos.z, pos.y - stand);
        if (!Double.isNaN(f)) floor = f;
        if (Double.isNaN(floor)) {
            pose(dt);
            return;
        }
        if (mode == Mode.DYING) {
            dying(dt);
            pose(dt);
            return;
        }
        if (act != null) {
            act.tick(dt);
            if (act.done) ends();
        }
        if (mode != Mode.FALL && mode != Mode.GROUND && Math.min(lift(0), lift(1)) < 0.5)
            to(Mode.FALL);
        if (mode == Mode.AIR && !head.alive()) blindly(dt);
        if (mode == Mode.GROUND && !leaves && inMode > 2 && (wets += dt) > 2) {
            wets = 0;
            if (wet(pos.x, pos.y - stand, pos.z)) {
                log.accept("stands in water");
                soar();
            }
        }
        if (mode != Mode.GROUND && (calls -= dt) < 0) {
            calls = 25 + 45 * rng.nextDouble();
            shows.at("cry", face(), q);
        }
        switch (mode) {
            case GROUND -> ground(dt, world);
            case LEAP -> leap(dt);
            case AIR -> air(dt);
            case LAND -> landing(dt, world);
            case FALL -> fall(dt, world);
            default -> {}
        }
        wild = 0;
        pose(dt);
    }

    private void to(Mode m) {
        if (m == mode) return;
        mode = m;
        inMode = 0;
        log.accept(posture() + String.format(", %.0f over the ground", pos.y - stand - floor));
    }

    private double lift(int i) {
        double a = 0, all = 0;
        for (int k = 0; k < wing[i].length; k++) {
            all += plate[k];
            if (wing[i][k].alive()) a += plate[k];
        }
        return all == 0 ? 0 : a / all;
    }

    private void takeOver(Ground world) {
        started = true;
        pos.set(root.pos);
        if (scout.home.lengthSquared() == 0) scout.home.set(pos);
        Vector3d a = root.rot.transform(new Vector3d(0, 0, 1));
        yaw = Math.atan2(a.x, a.z);
        Vector3d e = root.rot.getEulerAnglesYXZ(new Vector3d());
        pitch.set(e.x);
        roll.set(e.z);
        v = vy = turn = 0;
        spread.set(1);
        double f = land.top(pos.x, pos.z, pos.y - stand);
        floor = Double.isNaN(f) ? pos.y - stand : f;
        boolean high = pos.y - stand - floor > 5 * s;
        mode = high ? Mode.AIR : Mode.GROUND;
        fold.set(0);
        brace.set(high ? 1 : 0);
        if (high) {
            v = n("speed", 17) * q;
            level = pos.y;
            soar();
        }
        for (Bone[] w : wing) for (Bone b : w) b.read();
        for (Bone b : neck) b.read();
        head.read();
        if (tail != null) tail.read();
        root.rot.rotationYXZ(yaw, pitch.x, roll.x);
        for (Limb l : legs)
            if (l.alive()) {
                l.upper.follow();
                l.lower.follow();
                l.end.follow();
                l.capture();
                l.upper.read();
                l.lower.read();
                l.end.read();
            }
        headYaw = yaw;
        gaze.set(face()).add(Math.sin(yaw) * 60, 0, Math.cos(yaw) * 60);
    }

    private double over(double dirX, double dirZ) {
        double top = floor;
        for (int i = 0; i <= 8; i++)
            for (int k = -1; k <= 1; k++) {
                double a = i * 0.8 * Math.max(v, 6 * q),
                        b = k * 0.75 * span,
                        f =
                                land.up(
                                        pos.x + dirX * a + dirZ * b,
                                        pos.z + dirZ * a - dirX * b,
                                        pos.y);
                if (!Double.isNaN(f)) top = Math.max(top, f);
            }
        return top
                + stand
                + (lined && pass != null
                        ? Math.min(passHigh, n("clear", 12) * s)
                        : n("clear", 12) * s);
    }

    private double room = 1.2;

    private double wings(double tilt) {
        double lo = -1.2, hi = 1.2, free = 1.2;
        for (int side = -1; side <= 1; side += 2)
            for (int i = 0; i < 3; i++)
                for (int j = 2; j <= 4; j++) {
                    double a = i * 0.7 * q * v,
                            b = side * j * 0.26 * span,
                            x = Math.sin(yaw + turn * i * 0.35 * q),
                            z = Math.cos(yaw + turn * i * 0.35 * q),
                            f = land.up(pos.x + x * a + z * b, pos.z + z * a - x * b, pos.y);
                    if (Double.isNaN(f)) continue;
                    double up =
                            Math.asin(
                                    KinematicRig.clamp(
                                            (f + 3 * s + 1 - pos.y) / Math.abs(b), -0.95, 0.6));
                    if (side > 0) lo = Math.max(lo, up);
                    else hi = Math.min(hi, -up);
                    if (i < 2) free = Math.min(free, -up);
                }
        room += (free - room) * 0.15;
        return lo > hi ? 0.5 * (lo + hi) : KinematicRig.clamp(tilt, lo, hi);
    }

    private double steep(double way, double fast) {
        double x = Math.sin(way), z = Math.cos(way), most = -1e9;
        for (int i = 0; i <= 7; i++)
            for (int k = -1; k <= 1; k++) {
                double a = i * 0.8 * Math.max(fast, 6 * q),
                        b = k * 0.7 * span,
                        f = land.up(pos.x + x * a + z * b, pos.z + z * a - x * b, pos.y);
                if (!Double.isNaN(f))
                    most =
                            Math.max(
                                    most,
                                    (f
                                                    + (pass != null && lined ? 0.55 : 0.8) * stand
                                                    + 4 * s
                                                    - pos.y)
                                            / Math.max(0.5 * q, 0.8 * i * q - 0.4 * q));
            }
        return most;
    }

    private double veer;

    private double clear(double want, double fast) {
        double can = 0.75 * n("climbs", 5.5) * q;
        if (steep(want, fast) < can && steep(yaw, fast) < 1.4 * can) {
            veer = 0;
            return want;
        }
        double best = 1e9, to = want;
        for (int i = -6; i <= 6; i++) {
            double a = yaw + i * 0.45,
                    bad =
                            2.2 * Math.max(0, steep(a, fast) - can) / q
                                    + Math.abs(KinematicRig.wrap(a - want))
                                    + 0.5 * Math.abs(i * 0.45)
                                    + (veer != 0 && i * veer < 0 ? 2 : 0);
            if (bad < best) {
                best = bad;
                to = a;
            }
        }
        double side = KinematicRig.wrap(to - yaw);
        if (Math.abs(side) > 0.2) veer = Math.signum(side);
        return to;
    }

    @Nullable private Vector3d watcher;
    private double reach = 1e9;

    public void seen(@Nullable Vector3d by, double far) {
        watcher = by == null ? null : new Vector3d(by);
        reach = far;
    }

    private double turnsAt() {
        return reach - 100 * s - 25;
    }

    public boolean within(double x, double z, double r) {
        return watcher == null
                || Math.hypot(x - watcher.x, z - watcher.z) + r < turnsAt()
                || Math.hypot(watcher.x - scout.home.x, watcher.z - scout.home.z)
                        > turnsAt() + n("home", 250);
    }

    private void turnsBack() {
        if (watcher == null || pos.distance(watcher) < turnsAt()) return;
        if (pass == null
                && round != null
                && Math.hypot(round.x - watcher.x, round.z - watcher.z) + radius < turnsAt())
            return;
        double r = n("circle", 50) * s,
                d = Math.max(1, Math.hypot(pos.x - watcher.x, pos.z - watcher.z)),
                far = Math.max(0, Math.min(d, turnsAt()) - 2.2 * r - 10),
                x = watcher.x + (pos.x - watcher.x) / d * far,
                z = watcher.z + (pos.z - watcher.z) / d * far;
        if (Math.hypot(x - scout.home.x, z - scout.home.z) > n("home", 250) + 60) return;
        log.accept(
                String.format(
                        "turns back: whoever is nearest is %.0f blocks off",
                        pos.distance(watcher)));
        if (hasGoal) super.halt();
        wish = null;
        circle(
                x,
                Math.max(Double.isNaN(level) ? pos.y : level, scout.high(x, z, r) + stand + 30 * s),
                z,
                r,
                0);
    }

    public Vector3d ahead(double seconds) {
        return new Vector3d(
                pos.x + Math.sin(yaw) * v * seconds,
                pos.y + vy * seconds,
                pos.z + Math.cos(yaw) * v * seconds);
    }

    private final int[] past = {0};

    @Override
    public void stays() {
        if (mode == Mode.GROUND) halt();
        else if (round == null || Math.hypot(pos.x - round.x, pos.z - round.z) > 2 * radius) soar();
    }

    @Override
    public double nearly() {
        return mode == Mode.GROUND ? 8 * s : 1.7 * n("circle", 50) * s;
    }

    @Override
    public boolean going() {
        return mode != Mode.GROUND || hasGoal;
    }

    @Override
    public void nears(Vector3d a) {
        double[] e = ban == null ? null : ban.edge(pos.x, pos.z, a.x, a.z, ban.round);
        if (e == null
                || mode == Mode.GROUND
                        && Math.hypot(e[0] - pos.x, e[1] - pos.z) < n("walksTo", 45) * s) return;
        double r = n("circle", 50) * 0.8 * s;
        circle(e[0], scout.high(e[0], e[1], r) + stand + 34 * s, e[1], r, 0);
    }

    @Override
    public void leavesFor(Vector3d p) {
        go(p.x, Double.NaN, p.z, 0, 0);
    }

    @Override
    public void turnsTo(Vector3d a) {
        if (mode == Mode.GROUND) {
            faces(to(a));
            foe.set(a);
        }
    }

    @Override
    public void warnsFrom(Vector3d a) {
        if (mode == Mode.GROUND) {
            foe.set(a);
            threat = true;
        }
        shows.at("cry", face(), 1.4 * q);
    }

    @Override
    public void eases() {
        threat = false;
    }

    @Override
    double beside(double x, double y, double z) {
        return Double.isNaN(y) ? y : scout.high(x, z, 50 * s) + stand + n("height", 48) * 0.7 * s;
    }

    @Override
    public boolean steers() {
        return true;
    }

    private void air(double dt) {
        if (ban != null && !ban.none()) {
            if (round != null && ban.far(round.x, round.z) < radius) {
                double[] o = ban.out(round.x, round.z, radius + 2);
                round.x = o[0];
                round.z = o[1];
                if (wish != null) wish.set(o[0], 0, o[1]);
            }
            if (pass != null && ban.far(pass.x, pass.z) < 0) {
                pass = null;
                soar();
            }
            if (place != null && ban.far(place.x, place.z) < 0) {
                place = null;
                soar();
            }
        }
        if (act != null && act.flies && !act.aborted()) {
            if (act.is("embers")) {
                hovers(dt);
                return;
            }
            if (act.is("tumble"))
                fly(
                        dt,
                        yaw,
                        Math.max(Double.isNaN(level) ? pos.y : level, pos.y),
                        n("speed", 17) * 1.15 * q,
                        false);
            else stoops(dt);
            return;
        }
        turnsBack();
        if (pass != null) {
            passes(dt);
            return;
        }
        if (wish != null && place == null && round != null) {
            if (Math.hypot(round.x - wish.x, round.z - wish.z) > 1) wish = null;
            else seeks(dt);
            if (place != null) return;
        } else if (hasGoal && inMode > 95 && round != null && !Double.isNaN(goal.x)) super.halt();
        double cruise = n("speed", 17) * speedScale(), want, high = level;
        if (round != null) {
            double dx = pos.x - round.x,
                    dz = pos.z - round.z,
                    d = Math.hypot(dx, dz),
                    out = Math.atan2(dx, dz),
                    off = KinematicRig.clamp((d - radius) / (0.55 * radius), -1, 1);
            want =
                    d > 2.2 * radius
                            ? Math.atan2(-dx, -dz) - side * 0.35
                            : out + side * (Math.PI / 2 + off * 1.1);
            high = round.y;
        } else if (place != null) {
            to(Mode.LAND);
            return;
        } else want = yaw;
        fly(
                dt,
                want,
                high,
                cruise,
                round != null && Math.hypot(pos.x - round.x, pos.z - round.z) < 1.5 * radius);
    }

    private void fly(double dt, double want, double high, double fast, boolean rises) {
        double dirX = Math.sin(yaw),
                dirZ = Math.cos(yaw),
                least = over(dirX, dirZ),
                must = Math.max(high, least);
        boolean steers = tail == null || tail.alive();
        double most = (steers ? 1 : 0.65) * (1 + 0.7 * wild) * fast / (n("tightest", 34) * s),
                off = KinematicRig.wrap(want - yaw);
        boolean wall = steep(yaw, v) > 0.75 * n("climbs", 5.5) * q;
        if (ban != null && !ban.none())
            want =
                    ban.keep(
                            pos.x,
                            pos.z,
                            yaw,
                            ban.turn(pos.x, pos.z, want, Math.max(110 * s, 5 * v), past),
                            62 * s);
        off = KinematicRig.wrap(clear(want, v) - yaw);
        if (wall) {
            most *= 1.8;
            fast *= 0.7;
        }
        double to = KinematicRig.clamp(0.75 * off / q, -most, most);
        to += 0.15 * (lift(1) - lift(0));
        turn += (to - turn) * (1 - Math.exp(-(1 + wild) * n("leans", 1.1) * dt / q));
        yaw = KinematicRig.wrap(yaw + turn * dt);
        v += (fast * (1 + 0.1 * power.x) - v) * (1 - Math.exp(-0.5 * dt / q));
        double need = must - pos.y, up = rises ? n("rises", 1.5) * q : -n("sinks", 1.1) * q;
        if (beating) {
            if ((beats -= dt) <= 0 && (need < 3 * s || rises && least < pos.y)) {
                beating = false;
                bout = (n("rests", 14) * (0.6 + 0.9 * rng.nextDouble())) * q;
            }
        } else if ((bout -= dt) <= 0
                || need > (rises ? 45 : 9) * s
                || least > pos.y - 3 * s && need > 0) {
            beating = true;
            beats = (2 + rng.nextInt(2)) / n("beat", 0.42) * q;
        }
        power.to(beating ? need > 14 * s ? 1 : 0.72 : 0, 2.2 / q, dt);
        boolean swoops = pass != null && lined && direct;
        double climb =
                KinematicRig.clamp(
                        need * (swoops ? 0.8 : 0.35) / q,
                        -(pass != null ? 1.9 : 1) * n("dives", 5) * q,
                        up + n("climbs", 5.5) * q * power.x);
        if (need > 0 && !beating) climb = Math.min(climb, up);
        else if (need < -4 * s && rises) climb = Math.min(climb, 0);
        vy += (climb - vy) * (1 - Math.exp(-(swoops ? 1.8 : 0.9) * dt / q));
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        pos.y += vy * dt;
        double least0 = (pass != null && lined ? -9 : 1.5) * s;
        if (pos.y - stand < floor + least0) {
            pos.y = Math.min(floor + stand + least0, pos.y + 14 * q * dt);
            vy = Math.max(vy, 0);
        }
        double lean =
                KinematicRig.clamp(
                        Math.atan(v * turn / (9.8 * n("heavy", 1))),
                        -rad("lean", 42) - 0.4 * wild,
                        rad("lean", 42) + 0.4 * wild);
        lean = -wings(-lean);
        roll.to(
                -lean
                        + (steers ? 0 : 0.09 * Math.sin(time * 1.4 / q))
                        + 0.02 * Math.sin(time * 0.9 / q)
                        + 0.012 * Math.sin(time * 2.3 / q),
                2.4 / q,
                dt);
        pitch.to(
                KinematicRig.clamp(-0.9 * vy / Math.max(6, v), -0.4, 0.35)
                        - 0.06
                        + 0.015 * Math.sin(time * 0.7 / q + 1),
                1.8 / q,
                dt);
        fold.to(0, 2.4 / q, dt);
        brace.to(0, 2 / q, dt);
        spread.to(1, 2 / q, dt);
        crouch.to(0, 3 / q, dt);
        fan.to(0.5 * Math.abs(lean), 2 / q, dt);
    }

    private void leap(double dt) {
        double t = inMode / q, down = 0.55;
        if (t < down) {
            crouch.to(0.34, 7 / q, dt);
            fold.to(0, 5 / q, dt);
            power.to(0.15, 4 / q, dt);
            pitch.to(-0.15, 4 / q, dt);
            roll.to(0, 4 / q, dt);
            phase = Math.PI / 2;
            spread.to(1, 5 / q, dt);
            return;
        }
        if (vy == 0) {
            vy = n("leaps", 13) * q;
            v = Math.max(v, 4 * q);
            shows.at("touch", new Vector3d(pos.x, floor + 0.5, pos.z), 1.1 * q);
            for (Limb l : legs) l.sunk();
        }
        double yawTo =
                round != null
                        ? Math.atan2(round.x - pos.x, round.z - pos.z)
                        : place != null ? Math.atan2(gate.x - pos.x, gate.z - pos.z) : yaw;
        double least = over(Math.sin(yaw), Math.cos(yaw)) - 4 * s;
        crouch.to(0, 9 / q, dt);
        power.to(1.25, 6 / q, dt);
        fold.to(0, 5 / q, dt);
        spread.to(1, 5 / q, dt);
        brace.to(0, 2.2 / q, dt);
        fan.to(0.6, 3 / q, dt);
        vy += (n("climbs", 5.5) * 1.5 * q - vy) * (1 - Math.exp(-1.3 * dt / q));
        double steep = steep(yaw, 8 * q), can = n("climbs", 5.5) * q;
        yawTo = clear(yawTo, 8 * q);
        v +=
                (n("speed", 17) * 0.8 * q * (steep > 1.5 * can ? 0.06 : least > pos.y ? 0.45 : 1)
                                - v)
                        * (1 - Math.exp(-0.8 * dt / q));
        turn +=
                (KinematicRig.clamp(0.7 * KinematicRig.wrap(yawTo - yaw), -0.45, 0.45)
                                        / q
                                        * KinematicRig.ease((t - 1.2) / 1.5)
                                - turn)
                        * (1 - Math.exp(-1.2 * dt / q));
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        pos.y += vy * dt;
        pos.y = Math.max(pos.y, floor + stand);
        roll.to(-Math.atan(v * turn / 9.8), 2.4 / q, dt);
        pitch.to(-0.42, 3.2 / q, dt);
        if (pos.y - stand - floor > 16 * s && t > 2.5) {
            beating = true;
            beats = 4 * q;
            bout = 0;
            to(Mode.AIR);
        }
    }

    private void approach() {
        double far = n("approach", 85) * s,
                best = 1e9,
                from = Math.atan2(pos.x - place.x, pos.z - place.z);
        for (int i = 0; i < 12; i++) {
            double a = from + i * Math.PI / 6, high = 0;
            for (int k = 1; k <= 4; k++) {
                double f =
                        land.up(
                                place.x + Math.sin(a) * far * k / 4,
                                place.z + Math.cos(a) * far * k / 4,
                                place.y);
                if (!Double.isNaN(f)) high = Math.max(high, f - place.y - k * 4 * s);
                for (int b = -1; b <= 1; b += 2) {
                    double g =
                            land.up(
                                    place.x + Math.sin(a) * far * k / 4 + b * Math.cos(a) * span,
                                    place.z + Math.cos(a) * far * k / 4 - b * Math.sin(a) * span,
                                    place.y);
                    if (!Double.isNaN(g)) high = Math.max(high, g - place.y - k * 4 * s);
                }
            }
            double bad =
                    3 * high / s
                            + 9 * Math.abs(KinematicRig.wrap(a - from))
                            + (ban == null
                                            || ban.free(
                                                    place.x,
                                                    place.z,
                                                    place.x + Math.sin(a) * far,
                                                    place.z + Math.cos(a) * far,
                                                    0)
                                    ? 0
                                    : 60);
            if (bad < best) {
                best = bad;
                gate.set(
                        place.x + Math.sin(a) * far,
                        place.y + stand + 0.42 * far,
                        place.z + Math.cos(a) * far);
            }
        }
        gated =
                Math.hypot(pos.x - place.x, pos.z - place.z) < 1.3 * far
                        && Math.hypot(pos.x - place.x, pos.z - place.z) > 0.7 * far
                        && Math.abs(
                                        KinematicRig.wrap(
                                                Math.atan2(place.x - pos.x, place.z - pos.z) - yaw))
                                < 0.35
                        && pos.y < gate.y + 14 * s;
    }

    private void landing(double dt, Ground world) {
        if (place == null) {
            to(Mode.AIR);
            return;
        }
        if (!flares) {
            for (int i = 0; i < 6; i++) {
                double a = rng.nextDouble() * 6.3, r = 1.2 * span * rng.nextDouble();
                land.top(place.x + Math.sin(a) * r, place.z + Math.cos(a) * r, place.y);
            }
            if (!probes()) return;
        }
        double dx = place.x - pos.x,
                dz = place.z - pos.z,
                d = Math.hypot(dx, dz),
                cruise = n("speed", 17) * q;
        if (!gated) {
            flares = false;
            double gx = gate.x - pos.x, gz = gate.z - pos.z, g = Math.hypot(gx, gz);
            if (g < 14 * s + 0.5 * v) gated = true;
            else if ((tries += dt) > 70 * q) {
                log.accept(
                        String.format(
                                "does not get down to %.0f, %.0f: no way in", place.x, place.z));
                scout.refuse(place.x, place.z, 600);
                place = null;
                gated = false;
                soar();
                return;
            }
            fly(dt, Math.atan2(gx, gz), gate.y, cruise * 0.9, false);
            return;
        }
        double exact = land.exact(world, place.x, place.z, place.y);
        if (!Double.isNaN(exact)) place.y = exact;
        double off = KinematicRig.wrap(Math.atan2(dx, dz) - yaw), flare = n("flare", 20) * s;
        if (!flares && d > flare) {
            if (Math.abs(off) > 1.4 && d < 1.2 * n("tightest", 34) * s) {
                gated = false;
                approach();
                return;
            }
            fly(
                    dt,
                    Math.atan2(dx, dz),
                    place.y + stand + Math.max(0, d - flare) * 0.42 + 3.5 * s,
                    KinematicRig.lerp(
                            cruise * 0.62, cruise * 0.9, KinematicRig.clamp(d / (70 * s), 0, 1)),
                    false);
            brace.to(KinematicRig.clamp(1 - (d - flare) / (28 * s), 0, 1), 2 / q, dt);
            return;
        }
        if (!flares) {
            flares = true;
            log.accept(String.format("flares, %.0f blocks off at %.1f blocks/s", d, v));
        }
        double over = pos.y - stand - place.y,
                want = Math.max(1.6 * q, Math.sqrt(2 * 0.5 * cruise * cruise * 0.5 / flare * d));
        v += (Math.min(v, d < 0.4 ? 0 : want) - v) * (1 - Math.exp(-4 * dt / q));
        turn = KinematicRig.clamp(1.6 * off, -0.8, 0.8) / q * Math.min(1, d / (3 * s));
        yaw = KinematicRig.wrap(yaw + turn * dt);
        double step = Math.min(d, v * dt);
        if (d > 1e-6) {
            pos.x += dx / d * step;
            pos.z += dz / d * step;
        }
        double sinkTo = Math.max(0, d - 1.5 * s) * 0.17,
                fallsAt = KinematicRig.clamp(1.1 * (sinkTo - over) / q, -5.5 * q, 2 * q);
        if (over < 2.2 * s) fallsAt = Math.max(fallsAt, -2.2 * q - 0.8 * over);
        vy += (fallsAt - 0.3 - vy) * (1 - Math.exp(-3 * dt / q));
        pos.y = Math.max(place.y + stand * 0.9, pos.y + vy * dt);
        double u = KinematicRig.clamp(1 - d / flare, 0, 1);
        pitch.to(
                -rad("flareUp", 44)
                        * KinematicRig.ease(u * 2.2)
                        * KinematicRig.clamp(0.35 + over / (3 * s), 0.35, 1),
                2.6 / q,
                dt);
        roll.to(0, 2.5 / q, dt);
        power.to(0.85, 3 / q, dt);
        spread.to(1.0, 3 / q, dt);
        brace.to(1, 4 / q, dt);
        fan.to(1, 3 / q, dt);
        fold.to(0, 3 / q, dt);
        if (over < 0.25 * s && d < 2.5 * s || inMode > 200) touch(world);
    }

    private void touch(Ground world) {
        for (int i = 0; i < 2; i++)
            if (legs[i].alive()) {
                legs[i].capture();
                legs[i].loose = true;
                step(i, 0, 0.42 * q, world, 0.6 * s);
            }
        double hard = KinematicRig.clamp(-vy / (8 * q), 0.2, 1);
        if (hard > 0.85) heavy = time + 1.5 * q;
        crouch.v = 2.6 * hard / q;
        shows.at("touch", new Vector3d(pos.x, floor + 0.5, pos.z), 1.1 * q);
        wish = null;
        place = null;
        gated = flares = false;
        leaves = false;
        vy = 0;
        turn = 0;
        moving = false;
        super.halt();
        pause = 0.8 * q;
        walkTo = v;
        v = 0;
        level = Double.NaN;
        to(Mode.GROUND);
    }

    private void fall(double dt, Ground world) {
        double l = lift(0), r = lift(1), one = Math.max(l, r);
        vy += (-(one < 0.4 ? 30 : 13) * q - vy) * (1 - Math.exp(-0.9 * dt / q));
        v *= Math.exp(-0.25 * dt / q);
        turn +=
                (Math.signum(r - l) * (one < 0.4 ? 0.4 : 2.2) / q - turn)
                        * (1 - Math.exp(-0.8 * dt / q));
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        pos.y += vy * dt;
        roll.to(Math.signum(l - r) * 0.7, 1.6 / q, dt);
        pitch.to(0.35, 1.2 / q, dt);
        power.to(0.8, 2 / q, dt);
        fold.to(0.1, 2 / q, dt);
        brace.to(0.5, 1 / q, dt);
        if (pos.y - belly() <= floor) crashes(world);
    }

    private void ground(double dt, Ground world) {
        busyAt += dt;
        pause -= dt;
        stepWait -= dt;
        power.to(inMode < 1.3 * q ? 0.35 : 0, 2.2 / q, dt);
        boolean acts = act != null && !act.aborted(), one = legs[0].alive() != legs[1].alive();
        boolean open = busy == Busy.SUN && busyAt > 0.4 * q && busyAt < busyFor - 1.2 * q;
        double away =
                down()
                        ? 0.45
                        : leaves
                                ? 0.75
                                : one && !threat
                                        ? 0.72 + 0.1 * Math.sin(time * 2.2 / q)
                                        : threat && busy == Busy.NONE
                                                ? 0.22
                                                : inMode < 1.1 * q ? 0 : open ? 0 : 1;
        fold.to(away, (open ? 1.4 : threat ? 3 : 2.1) / q, dt);
        rears.to(threat && busy == Busy.NONE && !leaves ? 1 : 0, 3 / q, dt);
        sits.to(busy == Busy.SLEEP ? 1 : 0, 1.1 / q, dt);
        spread.to(open ? n("sunSpread", 0.8) : 1, 2 / q, dt);
        brace.to(1, 5 / q, dt);
        fan.to(open ? 0.8 : 0, 2 / q, dt);
        if (busy != Busy.NONE && busy != Busy.HOP && busyAt > busyFor) busy = Busy.NONE;
        if (busy == Busy.HOP) {
            hopping(dt, world);
            return;
        }
        if (acts) {
            super.halt();
            pause = Math.max(pause, 0.1);
        }
        if (down()) {
            downFor -= dt;
            super.halt();
            leaves = false;
            pause = 0.4 * q;
            faceYaw = Double.NaN;
        }
        if (leaves
                && standsStill()
                && busy == Busy.NONE
                && inMode > 1.5 * q
                && Math.abs(KinematicRig.wrap(leaveYaw - yaw)) < 0.25) {
            leaves = false;
            vy = 0;
            to(Mode.LEAP);
            return;
        }
        double go = 0, want = yaw, d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
        boolean walks = legs[0].alive() && legs[1].alive();
        if (hasGoal && one && !leaves && pause <= 0 && standsStill()) {
            if (d <= stopAt + 2 * s) {
                log.accept(String.format("is there, %.1f blocks off", d));
                halt();
            } else if (hop(Math.atan2(goal.x - pos.x, goal.z - pos.z), Math.min(7 * s, d))) {
                pause = 0.3 * q;
                return;
            } else {
                log.accept("cannot hop on there");
                halt();
            }
        }
        if (hasGoal && !walks && !one) halt();
        if (hasGoal && !one && !leaves && pause <= 0) {
            if (d <= stopAt + 1.2 * s) {
                log.accept(String.format("is there, %.1f blocks off", d));
                halt();
            } else {
                want = Math.atan2(goal.x - pos.x, goal.z - pos.z);
                moving = true;
                busy = Busy.NONE;
                double off = Math.abs(KinematicRig.wrap(want - yaw));
                go =
                        n("walk", 4.6)
                                * q
                                * KinematicRig.clamp(1.25 - off / 0.9, 0, 1)
                                * KinematicRig.clamp((d - stopAt) / (3 * s), 0.35, 1)
                                * learn.speed();
            }
        } else moving = false;
        if (menaces(dt) && walks && !hasGoal) {
            want = to(foe);
            moving = true;
            go = 0.6 * n("walk", 4.6) * q;
        }
        if (leaves) want = leaveYaw;
        else if (acts) {
            if (!act.locked && act.with("turn", 0) > 0) want = to(act.strike);
        } else if (!moving && !Double.isNaN(faceYaw)) {
            want = faceYaw;
            if (Math.abs(KinematicRig.wrap(faceYaw - yaw)) < 0.1) faceYaw = Double.NaN;
        }
        if (moving) faceYaw = Double.NaN;
        v += (go - v) * (1 - Math.exp(-2.2 * dt / q));
        double off = KinematicRig.wrap(want - yaw);
        double quick = acts ? Math.toRadians(act.with("turn", 40)) : 0.7;
        turn +=
                (KinematicRig.clamp(1.2 * off, -quick, quick) / q - turn)
                        * (1 - Math.exp(-3 * dt / q));
        if (!moving && Double.isNaN(faceYaw) && standsStill()) turn *= Math.exp(-6 * dt);
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        for (Limb l : legs) {
            boolean up = l.swinging && !l.contact;
            l.advance(dt);
            if (up && l.contact) onFootLanded.accept(l, 0.0);
        }
        if (legs[0].alive() && legs[1].alive() && standsStill() && stepWait <= 0) {
            double a = strays(0), b = strays(1), takes = n("step", 0.62) * q;
            int next = moving && v > 0.5 * q ? 1 - last : a >= b ? 0 : 1;
            if (Math.max(a, b) > (moving ? 1.1 : 1.6) * s) {
                if (step(next, v, takes, world, n("stepHigh", 2.6) * s)) {
                    last = next;
                    stepWait = moving ? 0.04 * q : 0.15 * q;
                } else if (moving) {
                    if (menace > 0) comesFor = 0;
                    else if (!hop(yaw, 8 * s)) {
                        log.accept("cannot step on there");
                        halt();
                    }
                }
            } else if (menace > treadNext
                    && !moving
                    && step(1 - last, 0, 0.8 * takes, world, 4.2 * s)) {
                last = 1 - last;
                treadNext = menace + (0.9 + 0.9 * rng.nextDouble()) * q;
            }
        }
        heights(dt, world);
        double rocks = 0;
        for (int i = 0; i < 2; i++)
            if (legs[i].swinging) rocks = (i == 0 ? -1 : 1) * KinematicRig.bump(legs[i].u());
        sway += (rocks - sway) * (1 - Math.exp(-7 * dt / q));
        double shiver =
                busy == Busy.SHAKE
                        ? KinematicRig.bump(busyAt / busyFor) * Math.sin(busyAt * 24 / q)
                        : 0;
        double more = rears.x * (menace > 0 ? 1 : 0);
        roll.to((0.075 + 0.07 * more) * sway + 0.05 * more * Math.sin(menace * 2.1 / q), 8 / q, dt);
        roll.x += 0.0;
        double breath = (1 + sits.x) * 0.012 * Math.sin(time * (1.3 - 0.6 * sits.x) / q);
        pitch.to(
                -rad("stands", 24)
                        + (moving ? 0.12 : 0)
                        + (open ? -0.1 : 0)
                        + (leaves ? 0.1 : 0)
                        + 0.2 * rears.x
                        + more * (0.06 * Math.sin(menace * 2.7 / q) + 0.2 * darts())
                        + 0.16 * sits.x
                        + breath,
                3 / q,
                dt);
        crouch.to(
                (down() ? 0.5 : moving ? 0.05 : 0.02)
                        + (leaves ? 0.16 : 0)
                        + 0.02 * Math.abs(sway)
                        + 0.006 * Math.sin(time * 1.3 / q)
                        + 0.06 * rears.x
                        + 0.03 * more * Math.sin(menace * 2.7 / q + 1)
                        + 0.4 * sits.x,
                (sits.x < 0.02 && crouch.x > 0.12 ? 2.2 : 4.5) / q,
                dt);
        tremble = shiver;
    }

    private double tremble;

    private double strays(int i) {
        Vector3d h = under(i, yaw);
        double tw =
                Math.abs(
                        KinematicRig.wrap(
                                Math.atan2(
                                                2 * (legs[i].footRot.w * legs[i].footRot.y),
                                                1 - 2 * legs[i].footRot.y * legs[i].footRot.y)
                                        - yaw));
        return Math.hypot(legs[i].at.x - h.x, legs[i].at.z - h.z) + 6 * s * Math.max(0, tw - 0.15);
    }

    private Vector3d under(int i, double yaw) {
        double c = Math.cos(yaw), n = Math.sin(yaw), x = home[i].x, z = home[i].z;
        return new Vector3d(pos.x + c * x + n * z, 0, pos.z - n * x + c * z);
    }

    private boolean step(int i, double speed, double takes, Ground world, double high) {
        Limb l = legs[i];
        if (!l.alive()) return false;
        double yawThen = yaw + turn * takes, lead = speed * takes * (1 + 0.5);
        Vector3d h = under(i, yawThen).add(Math.sin(yaw) * lead, 0, Math.cos(yaw) * lead);
        double y = world.top(h.x, h.z, pos.y - stand);
        if (Double.isNaN(y) || Math.abs(y - (pos.y - stand)) > n("stepMost", 6.5) * s) {
            if (high < s) y = Double.isNaN(floor) ? pos.y - stand : floor;
            else return false;
        }
        for (int k = 0; k < 4; k++) {
            double a = yawThen + k * Math.PI / 2,
                    f =
                            world.top(
                                    h.x + Math.sin(a) * (k % 2 == 0 ? 5 : 3) * s,
                                    h.z + Math.cos(a) * (k % 2 == 0 ? 5 : 3) * s,
                                    pos.y - stand);
            if (f > y && f < y + 3.5 * s + 1) y = f;
        }
        Quaterniond r = new Quaterniond().rotationY(yawThen + (i == 0 ? 1 : -1) * 0.1);
        l.swing(
                new Vector3d(h.x, y, h.z),
                r,
                Math.max(l.at.y, y) + high,
                takes,
                0.18 * takes,
                Math.toRadians(6),
                0,
                0);
        l.groundRef = y;
        return true;
    }

    private void heights(double dt, Ground world) {
        double y = 0;
        int n = 0;
        for (Limb l : legs)
            if (l.alive()) {
                y +=
                        l.swinging
                                ? KinematicRig.lerp(
                                        l.at.y < l.target().y ? l.at.y : l.target().y,
                                        l.target().y,
                                        KinematicRig.ease(l.u()))
                                : l.at.y;
                n++;
            }
        double to = (n == 0 ? floor - 0.55 * stand : n == 1 ? y - 0.12 * stand : y / 2) + stand;
        if (legs[0].alive() && legs[1].alive())
            to =
                    Math.min(
                            to,
                            Math.min(
                                            legs[0].swinging ? 1e9 : legs[0].at.y,
                                            legs[1].swinging ? 1e9 : legs[1].at.y)
                                    + stand * 1.08);
        double k = 1 - Math.exp(-6 * dt / q);
        pos.y += (to - pos.y) * k;
    }

    public boolean hop(double way, double far) {
        if (mode != Mode.GROUND
                || busy == Busy.HOP
                || !standsStill()
                || !legs[0].alive() && !legs[1].alive()) return false;
        double x = pos.x + Math.sin(way) * far,
                z = pos.z + Math.cos(way) * far,
                y = land.top(x, z, pos.y - stand);
        if (Double.isNaN(y)
                || Math.abs(y - (pos.y - stand)) > n("hopMost", 10) * s
                || ban != null && ban.far(x, z) < Math.min(0, ban.far(pos.x, pos.z))) return false;
        busy = Busy.HOP;
        busyAt = 0;
        hopped = 0;
        hopFrom.set(pos);
        hopOver.set(x, y + stand, z);
        walkTo = way;
        v = 0;
        hopTakes = (0.5 + 0.018 * far / s) * q;
        hopUp = Math.max(0, hopOver.y - hopFrom.y) + n("hopHigh", 4.5) * s;
        return true;
    }

    public void pounces(Vector3d at, double takes, double high) {
        int i = claw(0) && (!claw(1) || beside(at) >= 0) ? 0 : 1;
        Vector3d p = new Vector3d(at), was = new Vector3d(pos);
        double way = to(at);
        pos.set(0, 0, 0);
        Vector3d h = under(i, way);
        pos.set(was);
        p.sub(h.x, 0, h.z).sub(Math.sin(way) * 2 * s, 0, Math.cos(way) * 2 * s);
        double d = Math.hypot(p.x - pos.x, p.z - pos.z), a = Math.atan2(p.x - pos.x, p.z - pos.z);
        if (!hop(a, KinematicRig.clamp(d, 3 * s, 36 * s))) {
            log.accept("has no room to jump at them");
            if (act != null) act.abort();
            return;
        }
        walkTo = way;
        hopTakes = takes;
        hopUp = Math.max(0, hopOver.y - hopFrom.y) + high;
    }

    private void hopping(double dt, Ground world) {
        double get = 0.36 * q, t = busyAt - get;
        yaw =
                KinematicRig.wrap(
                        yaw
                                + KinematicRig.clamp(
                                        KinematicRig.wrap(walkTo - yaw),
                                        -1.5 * dt / q,
                                        1.5 * dt / q));
        if (t < 0) {
            crouch.to(0.26, 9 / q, dt);
            pitch.to(-0.22, 5 / q, dt);
            fold.to(0.75, 4 / q, dt);
            return;
        }
        if (hopped == 0) {
            hopped = 1;
            Quaterniond r = new Quaterniond().rotationY(walkTo);
            for (int i = 0; i < 2; i++) {
                if (!legs[i].alive()) continue;
                Vector3d p = new Vector3d(pos);
                pos.set(hopOver);
                Vector3d h = under(i, walkTo);
                pos.set(p);
                double y = world.top(h.x, h.z, hopOver.y - stand);
                if (Double.isNaN(y) || Math.abs(y - hopOver.y + stand) > 5 * s)
                    y = hopOver.y - stand;
                legs[i].swing(
                        new Vector3d(h.x, y, h.z),
                        r,
                        Math.max(legs[i].at.y, y) + 0.8 * hopUp,
                        hopTakes,
                        0.12 * q,
                        0,
                        0,
                        0);
                legs[i].groundRef = y;
            }
        }
        double u = Math.min(1, t / hopTakes),
                a = hopFrom.y,
                b = hopOver.y,
                up = 4 * u * (1 - u) * (hopUp - Math.max(0, b - a) * 0.5);
        pos.set(
                KinematicRig.lerp(hopFrom.x, hopOver.x, u),
                KinematicRig.lerp(a, b, u) + up,
                KinematicRig.lerp(hopFrom.z, hopOver.z, u));
        crouch.to(0, 12 / q, dt);
        fold.to(u < 0.8 ? 0.35 : 0.8, 6 / q, dt);
        power.to(0.5, 5 / q, dt);
        pitch.to(KinematicRig.lerp(-0.2, -0.45, u), 4 / q, dt);
        roll.to(0, 4 / q, dt);
        for (Limb l : legs) {
            if (!l.alive()) continue;
            boolean was = l.swinging && !l.contact;
            l.advance(dt);
            if (was && l.contact) onFootLanded.accept(l, 0.3);
        }
        if (u >= 1 && hopped == 1) {
            hopped = 2;
            crouch.v = 1.9 / q;
        }
        if (u >= 1 && standsStill()) {
            busy = Busy.NONE;
            pause = 0.25 * q;
        }
    }

    private void pose(double dt) {
        unlift();
        double beat = n("beat", 0.42) / q, was = phase;
        boolean hard = mode == Mode.LEAP || flares || mode == Mode.FALL;
        if (!(mode == Mode.LEAP && inMode / q < 0.55))
            phase +=
                    2
                            * Math.PI
                            * beat
                            * (hard ? n("beatHard", 1.7) : 1)
                            * KinematicRig.clamp(0.35 + power.x, 0, 1.3)
                            * dt;
        double w = Math.sin(phase), down = -Math.cos(phase);
        double p = Math.max(0, power.x),
                bob = mode == Mode.GROUND ? 0 : 0.9 * s * p * Math.sin(phase + Math.PI * 0.5 + 0.5);
        SkyStrike a = act;
        root.rot.rotationYXZ(
                yaw + learn.yaw + reflex.yaw + (a == null ? 0 : a.yaw),
                pitch.x + learn.pitch + reflex.pitch - 0.035 * p * down + (a == null ? 0 : a.pitch),
                roll.x + learn.roll + reflex.roll + 0.03 * tremble + (a == null ? 0 : a.roll));
        double lower = crouch.x * stand * (mode == Mode.GROUND || mode == Mode.LEAP ? 1 : 0);
        root.pos.set(pos).add(0, bob - lower + learn.up + reflex.up, 0);
        if (a != null)
            root.pos.add(
                    Math.sin(yaw) * a.ahead,
                    Math.max(a.up, -0.25 * stand),
                    Math.cos(yaw) * a.ahead);
        if (p > 0.3
                && Math.floor((phase - Math.PI) / (2 * Math.PI))
                        != Math.floor((was - Math.PI) / (2 * Math.PI))
                && !Double.isNaN(floor)) {
            double high = pos.y - stand - floor;
            if (high < 16 * s)
                for (int i = 0; i < 2; i++)
                    shows.at(
                            "draft",
                            new Vector3d(
                                    pos.x + Math.cos(yaw) * (i == 0 ? 1 : -1) * 0.5 * span,
                                    floor + 0.5,
                                    pos.z - Math.sin(yaw) * (i == 0 ? 1 : -1) * 0.5 * span),
                            (1 - 0.5 * high / (16 * s)) * q);
            shows.at("beat", new Vector3d(root.pos), q);
        }
        wings(dt, p);
        double lash = a == null ? 0 : a.lash;
        if (tail != null && tail.alive()) {
            double up =
                    -0.08
                            - 0.45 * fan.x * (flares ? 1 : 0.2)
                            + (mode == Mode.GROUND ? 0.22 : 0.05 * Math.sin(time * 0.8 / q))
                            + 0.06 * p * w
                            - (tail2 != null && a != null ? 0.9 * a.pitch : 0);
            tailLift = 0;
            if (tail2 != null && (mode == Mode.GROUND || mode == Mode.LEAP)) {
                Vector3d tp = tailTip();
                double g = land.known(tp.x, tp.z);
                if (Double.isNaN(g)) g = floor;
                if (!Double.isNaN(g)) {
                    double e =
                            (g + (a != null ? 12 : 3.2) * s - tp.y)
                                    / Math.max(4, tp.distance(tail.pos));
                    tailLift =
                            Math.max(
                                    0,
                                    Math.min(
                                                    tail.pitch.x + KinematicRig.clamp(e, -0.3, 0.5),
                                                    up + 1.2)
                                            - up);
                }
            }
            tail.free(
                    up + tailLift,
                    0.25 * KinematicRig.clamp(turn * q, -0.6, 0.6) + 0.05 * tremble + lash,
                    0.5 * KinematicRig.clamp(roll.x, -0.5, 0.5),
                    (tail2 != null ? 12 : 5) / q,
                    dt);
        }
        legs(dt);
        head(dt);
        if (jaw != null && jaw.alive()) {
            double open =
                    (roars -= dt) > 0
                            ? n("jawRoar", 34)
                                    * Math.sin(
                                            Math.PI
                                                    * KinematicRig.clamp(
                                                            roars / (n("roars", 2.5) * q), 0, 1))
                            : flies() ? n("jawAir", 6) : threat ? n("jawThreat", 20) : 0;
            if (a != null) open = Math.max(open, a.gape * n("jawBreath", 38));
            jaw.free(Math.toRadians(open), 0, 0, 6 / q, dt);
        }
        if (tail2 != null && tail2.alive())
            tail2.free(
                    0.05 * Math.sin(time * 0.7 / q + 1) + (mode == Mode.GROUND ? 0.08 : 0),
                    0.3 * KinematicRig.clamp(turn * q, -0.6, 0.6)
                            + 0.06 * Math.sin(time * 0.5 / q)
                            + 0.8 * lash,
                    0,
                    10 / q,
                    dt);
        cone(dt);
        if (cones && coned <= 0) aboveGround();
        else {
            aimRot.clear();
            aimPos.clear();
        }
    }

    private void aboveGround() {
        if (!(shape instanceof DragonShape d) || chains == null) return;
        Vector3d p = new Vector3d();
        aimRot.clear();
        aimPos.clear();
        for (Bone[] c : chains) {
            Bone r = c[0];
            if (!r.alive()) continue;
            double under = ground(r.pos.x, r.pos.z);
            if (Double.isNaN(under) || r.pos.y - under > chainReach.get(r) + 1) continue;
            double ox = r.pos.x - root.pos.x, oz = r.pos.z - root.pos.z, oh = Math.hypot(ox, oz);
            if (oh < 0.5) continue;
            Vector3d u = new Vector3d(ox / oh, 0, oz / oh), v = new Vector3d();
            for (int round = 0; round < 3; round++) {
                double turn = 0;
                for (Bone b : c) {
                    double[] l = d.lows.get(own(b));
                    if (l == null || !b.alive()) continue;
                    for (int i = 0; i < l.length; i += 3) {
                        b.rot.transform(p.set(l[i], l[i + 1], l[i + 2])).add(b.pos);
                        double g = ground(p.x, p.z);
                        if (Double.isNaN(g) || p.y > g + 1) continue;
                        v.set(p).sub(r.pos);
                        double h = v.x * u.x + v.z * u.z, R = Math.hypot(h, v.y);
                        if (R < 0.5) continue;
                        double need =
                                Math.asin(KinematicRig.clamp((g + 1 - r.pos.y) / R, -1, 1))
                                        - Math.atan2(v.y, h);
                        turn = Math.max(turn, need);
                    }
                }
                if (turn <= 1e-4) break;
                turn = Math.min(turn, 1.5);
                Vector3d to = new Vector3d(u).mul(Math.cos(turn)).add(0, Math.sin(turn), 0);
                Quaterniond q = new Quaterniond().rotationTo(u, to), pr = r.parent.rot;
                lifted.putIfAbsent(r, new Quaterniond(r.local));
                if (round == 0)
                    for (Bone b : c) {
                        aimRot.put(b, new Quaterniond(b.rot));
                        aimPos.put(b, new Vector3d(b.pos));
                    }
                r.local.premul(new Quaterniond(pr).conjugate().mul(q).mul(pr));
                if (c[0] == neck[0] && head.alive()) {
                    Quaterniond was = new Quaterniond(head.rot);
                    for (Bone b : c) {
                        if (b == head) break;
                        b.follow();
                    }
                    lifted.putIfAbsent(head, new Quaterniond(head.local));
                    head.local.set(new Quaterniond(head.parent.rot).conjugate().mul(was));
                }
                for (Bone b : c) b.follow();
            }
        }
    }

    private double ground(double x, double z) {
        double g = land.known(x, z);
        return Double.isNaN(g) ? floor : g;
    }

    private final Map<Bone, Quaterniond> lifted = new HashMap<>();
    private final Map<Bone, Quaterniond> aimRot = new HashMap<>();
    private final Map<Bone, Vector3d> aimPos = new HashMap<>();

    private Quaterniond rotOf(Bone b) {
        Quaterniond r = aimRot.get(b);
        return r != null ? r : b.rot;
    }

    private Vector3d posOf(Bone b) {
        Vector3d p = aimPos.get(b);
        return p != null ? p : b.pos;
    }

    private void unlift() {
        if (lifted.isEmpty()) return;
        for (Map.Entry<Bone, Quaterniond> e : lifted.entrySet()) e.getKey().local.set(e.getValue());
        lifted.clear();
        for (Bone b : order) b.follow();
    }

    @Nullable private List<Bone[]> chains;
    private final Map<Bone, Double> chainReach = new HashMap<>();

    private void smoke(double dt) {
        if ((smokes -= dt) > 0 || !head.alive()) return;
        boolean up = mode != Mode.GROUND;
        smokes =
                (up
                                ? n("smokesAir", 0.6)
                                : coneSleep
                                        ? n("smokesAsleep", 7) * (1 - 0.7 * stir)
                                        : n("smokes", 3))
                        * (0.7 + 0.6 * rng.nextDouble())
                        * q;
        shows.at("vent", vent(), (up ? 1.2 : 0.8 + 0.6 * stir) * q);
    }

    private void cone(double dt) {
        if (!stills()) return;
        if (cones) smoke(dt);
        double was = coned;
        coned =
                KinematicRig.clamp(
                        coned
                                + (coneSleep
                                        ? dt / (n("folds", 6) * q)
                                        : -dt / (n("unfolds", 3.5) * q)),
                        0,
                        1);
        perched = coneSleep && coned >= 1 ? perched + dt : 0;
        if (coned <= 0) {
            if (was > 0) {
                for (Limb l : legs)
                    if (l.alive()) {
                        l.upper.follow();
                        l.lower.follow();
                        l.end.follow();
                        l.capture();
                        l.upper.read();
                        l.lower.read();
                        l.end.read();
                    }
                for (Bone[] w : wing) for (Bone b : w) b.read();
                for (Bone b : neck) b.read();
                log.accept("stands, unfolded");
            }
            return;
        }
        double u = KinematicRig.ease(coned);
        if (rocks) {
            if (coneSleep && !sloped && n("perchSlope", 0) > 0) sloped = slope();
            root.rot.slerp(
                    new Quaterniond()
                            .rotationY(yaw)
                            .rotateX(-rad("perchUp", 78) - lieP)
                            .rotateZ(lieR),
                    u);
            root.pos.y =
                    KinematicRig.lerp(
                            root.pos.y, groundY() - perchLow - 1 - n("perchSink", 0) * s, u);
            if (coneSleep && coned >= 1 && settled(2) && !painted) {
                painted = true;
                if (paints != null) paints.run();
            }
        } else {
            root.rot.slerp(new Quaterniond().rotationY(yaw), u);
            root.pos.y -= coneDrop * u;
        }
        for (Bone b : order) {
            if (!b.alive()) continue;
            Quaterniond c = coneRot.get(b);
            if (c != null) b.local.slerp(c, u);
            b.follow();
        }
        if (cones && coneSleep && coned >= 1 && !crusted && head.alive()) {
            crusted = true;
            if (crusts != null) crusts.accept(crust());
        }
    }

    private List<int[]> crust() {
        java.util.Set<Long> own = new java.util.HashSet<>();
        List<long[]> heads = new ArrayList<>();
        double floorY = vent().y - 3 * s;
        TitanShape.V rj = shape.joint(shape.parts.get(0));
        Vector3d p = new Vector3d();
        for (TitanShape.Part part : shape.parts) {
            boolean hd = part.name.equals("head") || part.name.equals("jaw");
            if (!hd && part.parent != null) continue;
            Bone b = part.parent == null ? root : bones.get(part.name);
            if (b == null || !b.alive()) continue;
            TitanShape.V j = shape.joint(part);
            long[] cells =
                    hd || !(shape instanceof DragonShape d)
                            ? part.vox.keySet().stream().mapToLong(Long::longValue).toArray()
                            : d.crustBody;
            for (long k : cells) {
                b.rot.transform(
                                p.set(
                                        TitanShape.kx(k) + 0.5 - j.x(),
                                        TitanShape.ky(k) + 0.5 - j.y(),
                                        TitanShape.kz(k) + 0.5 - j.z()))
                        .add(b.pos);
                int x = (int) Math.floor(p.x), y = (int) Math.floor(p.y), z = (int) Math.floor(p.z);
                own.add(TitanShape.key(x, y, z));
                if (hd && p.y >= floorY) heads.add(new long[] {x, y, z});
            }
        }
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<int[]> out = new ArrayList<>();
        for (long[] c : heads) {
            long up = TitanShape.key((int) c[0], (int) c[1] + 1, (int) c[2]);
            if (!own.contains(up) && seen.add(up))
                out.add(new int[] {(int) c[0], (int) c[1] + 1, (int) c[2]});
        }
        out.sort((a, b) -> Integer.compare(a[1], b[1]));
        return out;
    }

    private double headSide() {
        return KinematicRig.wrap(headYaw - yaw);
    }

    private static double window(double u, double from, double to) {
        return KinematicRig.ease((u - from) / (to - from));
    }

    private void wings(double dt, double p) {
        double lean = KinematicRig.clamp(roll.x, -0.6, 0.6);
        for (int i = 0; i < 2; i++) {
            int d = i == 0 ? 1 : -1;
            Bone[] b = wing[i];
            if (b.length < 3) continue;
            boolean geode = shape.kind == TitanSpecies.GEODEDRIFTER;
            if (geode && mode != Mode.DYING) {
                double hPh = time * 1.65 / q + i * Math.PI;
                double fanZ = d * (0.14 + 0.08 * Math.sin(hPh));
                double shimmerX = 0.22 * Math.cos(hPh);
                double sweepY = d * (-0.08 + 0.14 * Math.sin(hPh * 0.7));
                double gf = 10 / q;
                b[0].free(shimmerX, sweepY, fanZ, gf, dt);
                b[1].free(-shimmerX * 0.7, sweepY * 0.6, d * (0.06 + 0.09 * Math.cos(hPh)), gf, dt);
                b[2].free(shimmerX * 0.9, -sweepY * 0.5, d * (0.12 - 0.08 * Math.sin(hPh)), gf, dt);
                if (b.length > 3) b[3].free(0, 0, d * (0.08 * Math.cos(hPh)), gf, dt);
                continue;
            }
            boolean acts = act != null, near = acts && act.side == d;
            double
                    f =
                            KinematicRig.clamp(fold.x, 0, 1)
                                    * (acts ? 1 - (near ? act.open : act.other) : 1),
                    air = 1 - window(f, 0, 0.7),
                    firm =
                            (mode == Mode.DYING
                                            ? 6
                                            : acts && !act.aborted()
                                                    ? 22
                                                    : mode == Mode.GROUND ? 9 : 14)
                                    / q;
            double tips = window(f, 0.0, 0.75),
                    shut = window(f, 0.12, 0.95),
                    in = window(f, 0.2, 1);
            double ph = phase,
                    minRoom = (mode == Mode.AIR && p >= 0.85) ? 0.45 : 0.14,
                    a0 =
                            Math.min(
                                            rad("beatWide", 34),
                                            mode == Mode.AIR || mode == Mode.LAND && !flares
                                                    ? Math.max(minRoom, 0.8 * room)
                                                    : mode == Mode.GROUND ? 0.34 : 9)
                                    * p,
                    up = Math.sin(ph),
                    mid = Math.sin(ph - 0.75),
                    end = Math.sin(ph - 1.45),
                    rising = Math.max(0, Math.cos(ph));
            dip[i].to(-d * lean * 0.1, 2 / q, dt);
            double soar = rad("holds", 7),
                    tremor =
                            0.012 * Math.sin(time * 3.1 / q + i * 1.7)
                                    + 0.02 * Math.sin(time * 0.83 / q + i);
            double sunny = mode == Mode.GROUND ? 1 - f : 0;
            double r0 = soar + a0 * (up + 0.12) + dip[i].x + tremor - 0.12 * sunny,
                    r1 = -0.03 + 0.62 * a0 * mid - 0.5 * a0 * rising + 0.6 * tremor,
                    r2 = rad("tipsUp", 8) + 0.7 * a0 * end - 0.35 * a0 * rising + 0.5 * tremor;
            double tw0 = 0.22 * a0 * Math.cos(ph) + (flares ? -0.28 : 0),
                    sweep = flares ? 0.16 : -0.02 - 0.16 * a0 * rising;
            double shake = 0.12 * tremble * d;
            double g0 = -rad("foldShoulder", 98) + shake, g1 = rad("foldElbow", 168);
            double back = rad("foldBack", 10),
                    tuck = rad("foldTuck", 17),
                    wrist = rad("foldWrist", 108),
                    over = rad("foldOver", 6),
                    flare = 0.12 * Math.abs(tremble);
            double open =
                    busy == Busy.PREEN && d == preens
                            ? 0.16 * KinematicRig.bump(Math.min(1, busyAt / busyFor * 1.1))
                            : 0;
            if (d == preens) open += 0.2 * KinematicRig.clamp(sits.x, 0, 1);
            g0 += flare + open * 1.6;
            g1 -= open;
            r0 += 0.62 * rears.x;
            r1 -= 0.2 * rears.x;
            r2 -= 0.3 * rears.x;
            tw0 -= 0.35 * rears.x;
            if (menace > 0) {
                double c = menace * 4.2 / q,
                        m = rears.x,
                        tr = 0.028 * Math.sin(menace * 23 / q + i * 2);
                r0 += m * (0.2 * Math.sin(c) + tr);
                r1 += m * (0.17 * Math.sin(c - 0.9) + tr);
                r2 += m * (0.24 * Math.sin(c - 1.7) + 1.4 * tr);
                tw0 -= 0.12 * m * Math.cos(c);
            }
            if (busy == Busy.SUN) {
                double c = time * 1.15 / q, m = sunny;
                r0 += m * 0.06 * Math.sin(c);
                r1 += m * 0.05 * Math.sin(c - 0.8);
                r2 += m * 0.09 * Math.sin(c - 1.6);
                tw0 += m * 0.07 * Math.sin(c * 0.6 + i);
            }
            double y0 = 0, y1 = 0, y2 = 0, y3 = 0;
            if (acts) {
                double l = near ? act.near : act.far, w = act.sweep, t = act.tuck;
                r0 += 0.72 * l;
                r1 += 0.14 * l;
                r2 += 0.26 * l;
                y0 = -w - 0.1 * t;
                y1 = -0.25 * w + 0.5 * t;
                y2 = -0.2 * w + 0.85 * t;
                y3 = 0.3 * t;
                tw0 -= 0.25 * l;
                if (near && act.slap > 0) {
                    Vector3d to = new Vector3d(act.strike).add(0, 1 + 0.6 * s, 0).sub(b[0].pos);
                    double far = to.length() / s,
                            lies =
                                    Math.asin(
                                            KinematicRig.clamp(
                                                    to.y / Math.max(1, to.length()), -1, 1)),
                            u = act.slap;
                    Vector3d at = root.rot.transformInverse(to).normalize();
                    double w1 = KinematicRig.clamp((20 - far) / 8, 0, 1),
                            w2 = KinematicRig.clamp((38 - far) / 8, 0, 1) * (1 - w1);
                    double flat = -0.95 * root.rot.getEulerAnglesYXZ(new Vector3d()).x + 0.1,
                            dips =
                                    KinematicRig.clamp(
                                            Math.asin(
                                                    KinematicRig.clamp(
                                                            at.y / Math.cos(flat), -1, 1)),
                                            -1.3,
                                            0.9);
                    r0 = KinematicRig.lerp(r0, dips, u);
                    r1 = KinematicRig.lerp(r1, -lies * w1, u);
                    r2 = KinematicRig.lerp(r2, -lies * w2 + 0.05, u);
                    tw0 = KinematicRig.lerp(tw0, flat, u);
                    y0 +=
                            KinematicRig.clamp(
                                            Math.atan2(-at.z, at.x * d)
                                                    - Math.atan2(
                                                            -Math.sin(dips) * Math.sin(flat),
                                                            Math.cos(dips)),
                                            -1.1,
                                            1.1)
                                    * u;
                }
            }
            if (mode == Mode.DYING) {
                double[] h = hangs(i);
                r0 = KinematicRig.lerp(r0, h[0], h[3]);
                r1 = KinematicRig.lerp(r1, h[1], h[3]);
                r2 = KinematicRig.lerp(r2, h[2], h[3]);
            }
            b[0].free(
                    air * tw0 + back * in,
                    d * (air * (y0 - sweep * 0.6) + tuck * in),
                    d * KinematicRig.lerp(r0, g0, in),
                    firm,
                    dt);
            b[1].free(0, d * air * (y1 - sweep), d * KinematicRig.lerp(r1, g1, shut), firm, dt);
            b[2].free(
                    -over * shut,
                    d * (air * (y2 - sweep * 1.4) + wrist * tips),
                    d * KinematicRig.lerp(r2, 0, tips),
                    firm,
                    dt);
            if (b.length > 3)
                b[3].free(
                        0,
                        d * (air * y3 - rad("foldFan", 40) * tips),
                        d * (0.35 * r2 * (1 - tips) + rad("foldUnder", 5) * tips),
                        firm,
                        dt);
        }
    }

    private void legs(double dt) {
        boolean stands = mode == Mode.GROUND || mode == Mode.LEAP && inMode / q < 0.55;
        Quaterniond face = new Quaterniond().rotationY(yaw);
        for (int i = 0; i < 2; i++) {
            Limb l = legs[i];
            if (!l.upper.alive()) continue;
            if (stands && l.alive()) {
                if (mode == Mode.LEAP) l.advance(dt);
                l.solve(face, 0, dt);
                l.upper.read();
                l.lower.read();
                l.end.read();
                continue;
            }
            double k = KinematicRig.clamp(Math.max(brace.x, act == null ? 0 : act.claws), 0, 1),
                    firm = (act != null || mode == Mode.DYING ? 12 : 4.5) / q,
                    kick = mode == Mode.FALL ? 0.25 * Math.sin(time * 5 / q + i * Math.PI) : 0,
                    hang = 0.03 * Math.sin(time * 1.1 / q + i);
            if ((mode == Mode.DYING || mode == Mode.FALL) && !Double.isNaN(floor))
                k *= KinematicRig.ease((pos.y - floor - 1.1 * belly()) / (0.9 * stand));
            double nose = flares || act != null ? -pitch.x : 0;
            l.upper.free(
                    KinematicRig.lerp(rad("tuckThigh", 48), -0.62, k) + kick + hang,
                    0,
                    (i == 0 ? -1 : 1) * k * rad("clawsIn", 0),
                    firm,
                    dt);
            l.lower.free(KinematicRig.lerp(rad("tuckShank", 62), 0.42, k) - kick, 0, 0, firm, dt);
            l.end.free(
                    KinematicRig.lerp(rad("tuckFoot", 40), 0.15 + 0.6 * nose, k), 0, 0, firm, dt);
        }
    }

    private void head(double dt) {
        if (neck.length == 0 || !neck[0].alive()) return;
        boolean fliesNow = flies();
        double wantYaw = yaw, wantPitch = fliesNow ? 0.16 : 0.1, quick = 5;
        if ((gazeFor -= dt) <= 0) {
            gazeFor = (fliesNow ? 2.5 + 4 * rng.nextDouble() : 0.9 + 2.6 * rng.nextDouble()) * q;
            double a = yaw + (rng.nextDouble() - 0.5) * (fliesNow ? 1.6 : 2.5),
                    r = (40 + 60 * rng.nextDouble()) * s;
            if (hasLook && rng.nextDouble() < 0.55) gaze.set(look);
            else
                gaze.set(
                        pos.x + Math.sin(a) * r,
                        (Double.isNaN(floor) ? pos.y : floor)
                                + (fliesNow ? 0 : rng.nextDouble() * 26 * s),
                        pos.z + Math.cos(a) * r);
            tiltTo = rng.nextDouble() < 0.3 ? (rng.nextDouble() - 0.5) * 0.7 : 0;
        }
        if (act != null && !act.aborted()) {
            gaze.set(act.strike).add(0, 1.2, 0);
            gazeFor = 0.8 * q;
            tiltTo = 0;
        } else if (menace > 0) {
            gaze.set(foe).add(0, 1.2, 0);
            gazeFor = 1.2 * q;
        } else if (stares && hasLook && busy != Busy.SLEEP) {
            gaze.set(look);
            gazeFor = 1.2 * q;
            tiltTo = 0;
        }
        Vector3d from = head.alive() ? head.pos : root.pos;
        double gx = gaze.x - from.x, gy = gaze.y - from.y, gz = gaze.z - from.z;
        double n1p, n1y = 0, n2p, n2y = 0;
        if (flares || mode == Mode.LAND && place != null) {
            gx = place == null ? Math.sin(yaw) : place.x - from.x;
            gy = place == null ? -0.5 : place.y - from.y;
            gz = place == null ? Math.cos(yaw) : place.z - from.z;
        }
        if (busy != Busy.SUN || true) {
            double nx = gx + from.x - neck[0].pos.x,
                    nz = gz + from.z - neck[0].pos.z,
                    u = KinematicRig.ease((Math.hypot(nx, nz) / s - 35) / 25);
            wantYaw = Math.atan2(KinematicRig.lerp(nx, gx, u), KinematicRig.lerp(nz, gz, u));
            wantPitch = -Math.atan2(gy, Math.max(2 * s, Math.hypot(gx, gz)));
        }
        double side = KinematicRig.clamp(KinematicRig.wrap(wantYaw - yaw), -1.9, 1.9);
        wantPitch = KinematicRig.clamp(wantPitch, -0.6, 0.85);
        if (fliesNow)
            side =
                    KinematicRig.clamp(side, -0.9, 0.9)
                            * (1
                                    - KinematicRig.ease(
                                            (Math.abs(KinematicRig.wrap(wantYaw - yaw)) - 1.8)
                                                    / 0.9));
        double stretch =
                moving
                        ? 0.1
                                * Math.sin(
                                        legs[0].swinging
                                                ? legs[0].u() * Math.PI
                                                : legs[1].swinging ? legs[1].u() * Math.PI : 0)
                        : 0;
        if (fliesNow) {
            n1p = n("neckAir1", 14);
            n2p = n("neckAir2", 12);
            if (flares) {
                n1p = -6;
                n2p = 30;
            }
        } else {
            n1p = n("neckStand1", -12);
            n2p = n("neckStand2", 4);
        }
        n1p = Math.toRadians(n1p) + stretch;
        n2p = Math.toRadians(n2p) + stretch;
        double tiltNow = tiltTo;
        if (busy == Busy.PREEN) {
            double
                    u =
                            KinematicRig.ease(busyAt / (0.9 * q))
                                    * (1
                                            - KinematicRig.ease(
                                                    (busyAt - busyFor + 0.9 * q) / (0.9 * q))),
                    spot = Math.floor(busyAt / (1.5 * q)),
                    hop = Math.sin(spot * 2.4 + preens);
            double nibble =
                    0.07 * Math.sin(busyAt * 15 / q) * (Math.sin(busyAt * 2.1 / q) > -0.3 ? 1 : 0);
            n1y = preens * u * 0.85;
            n2y = preens * u * 0.95;
            n1p += u * (0.25 + 0.12 * hop);
            n2p += u * (0.45 + 0.2 * hop);
            side = KinematicRig.lerp(side, preens * (2.45 + 0.12 * hop), u);
            wantPitch = KinematicRig.lerp(wantPitch, 0.75 + 0.25 * hop + nibble, u);
            tiltNow = KinematicRig.lerp(tiltNow, -preens * 0.35, u);
            quick = 9;
        } else {
            n1y = 0.28 * side;
            n2y = 0.34 * side;
        }
        if (sits.x > 0.01) {
            double u = KinematicRig.ease(sits.x);
            n1y = KinematicRig.lerp(n1y, preens * 1.45, u);
            n2y = KinematicRig.lerp(n2y, preens * 1.35, u);
            n1p += 0.1 * u;
            n2p += 0.75 * u;
            side = KinematicRig.lerp(side, preens * 2.6, u);
            wantPitch = KinematicRig.lerp(wantPitch, 1.0, u);
            tiltNow = KinematicRig.lerp(tiltNow, -preens * 0.5, u);
            quick = 2.5;
        }
        if (menace > 0) {
            double u = darts(), c = menace * 2.1 / q;
            n1p += rears.x * (0.34 * u - 0.1 + 0.07 * Math.sin(c * 1.6));
            n2p += rears.x * (0.12 - 0.3 * u);
            n1y += rears.x * 0.2 * Math.sin(c) * (1 - u);
            n2y -= rears.x * 0.24 * Math.sin(c - 0.6) * (1 - u);
            quick = 9;
        }
        n1p += 0.55 * rears.x;
        n2p -= 0.1 * rears.x;
        if (busy == Busy.SHAKE) {
            n1y += 0.16 * tremble;
            n2y -= 0.22 * tremble;
        }
        double
                most =
                        busy == Busy.PREEN || sits.x > 0.01 || Math.abs(headSide()) > 1.95
                                ? 2.7
                                : 1.95,
                rel = KinematicRig.clamp(headSide(), -most, most);
        headYaw =
                KinematicRig.wrap(
                        yaw
                                + rel
                                + KinematicRig.clamp(
                                        (side - rel) * (1 - Math.exp(-quick * dt / q)),
                                        -7 * dt / q,
                                        7 * dt / q));
        headPitch += (wantPitch - headPitch) * (1 - Math.exp(-quick * dt / q));
        tilt += (tiltNow - tilt) * (1 - Math.exp(-5 * dt / q));
        double soft = (busy == Busy.PREEN ? 4.5 : 5.5) / q,
                level = fliesNow ? -0.75 * root.rot.getEulerAnglesYXZ(new Vector3d()).x : 0;
        double goes = 0;
        if (mode == Mode.DYING) {
            double u = KinematicRig.ease(died / 1.2);
            n1p = KinematicRig.lerp(n1p, 0.35 + 0.1 * Math.sin(died * 2.3), u);
            n2p = KinematicRig.lerp(n2p, 0.4, u);
            n1y *= 1 - u;
            n2y *= 1 - u;
            level = 0;
            soft = 3 / q;
        }
        if (act != null) {
            n1p += act.bend1;
            n2p += act.bend2;
            wantPitch += act.nods;
            if (act.aside != 0) {
                n1y = act.aside * 0.5;
                n2y = act.aside * 0.5;
            }
            goes = act.beak;
            soft = (act.aborted() ? 8 : goes > 0 ? 26 : 12) / q;
            if (goes <= 0) warm = false;
            else {
                pecksAt(clear(act.strike));
                n1p = KinematicRig.lerp(n1p, ik[0], goes);
                n1y = KinematicRig.lerp(n1y, ik[1], goes);
                n2p = KinematicRig.lerp(n2p, ik[2], goes);
                n2y = KinematicRig.lerp(n2y, ik[3], goes);
                level *= 1 - goes;
            }
        }
        neck[0].free(
                n1p + 0.5 * level + reflex.headPitch,
                n1y + reflex.headYaw * 0.5,
                -0.4 * roll.x,
                soft,
                dt);
        if (neck.length > 1) {
            if (!neck[1].alive()) return;
            neck[1].free(n2p + 0.5 * level, n2y + reflex.headYaw * 0.5, -0.3 * roll.x, soft, dt);
        }
        if (!head.alive()) return;
        if (mode == Mode.DYING || act != null && act.is("tumble")) {
            head.local.slerp(
                    new Quaterniond().rotationYXZ(0, mode == Mode.DYING ? 0.25 : 0, 0),
                    1 - Math.exp(-4 * dt / q));
            settles = time + 1.2 * q;
            head.follow();
            return;
        }
        Quaterniond want =
                new Quaterniond(head.parent.rot)
                        .conjugate()
                        .mul(
                                new Quaterniond()
                                        .rotationYXZ(
                                                headYaw,
                                                headPitch
                                                        + (busy == Busy.SHAKE ? 0.1 * tremble : 0),
                                                tilt + 0.5 * tremble));
        Vector3d e = want.getEulerAnglesYXZ(new Vector3d());
        Quaterniond turns =
                new Quaterniond()
                        .rotationYXZ(
                                KinematicRig.clamp(e.y, -1.35, 1.35),
                                KinematicRig.clamp(e.x, -1.1, 1.35),
                                KinematicRig.clamp(e.z, -0.9, 0.9));
        if (goes > 0) turns.slerp(new Quaterniond().rotationYXZ(ik[5], ik[4], 0), goes);
        if (act != null) settles = time + 1.2 * q;
        if (time < settles) head.local.slerp(turns, 1 - Math.exp(-22 * dt / q));
        else head.local.set(turns);
        head.follow();
    }

    private Vector3d clear(Vector3d to) {
        if (!(shape instanceof DragonShape d) || !head.alive()) return to;
        Vector3d tip = beakTip(), p = new Vector3d();
        double low = tip.y;
        for (Bone b : new Bone[] {head, jaw}) {
            if (b == null || !b.alive()) continue;
            double[] l = d.lows.get(own(b));
            if (l == null) continue;
            for (int i = 0; i < l.length; i += 3)
                low = Math.min(low, b.rot.transform(p.set(l[i], l[i + 1], l[i + 2])).add(b.pos).y);
        }
        double g = ground(to.x, to.z), y = g + 1.5 + (tip.y - low);
        return to.y >= y ? to : new Vector3d(to.x, y, to.z);
    }

    private double settles;
    private final double[] ik = new double[6];
    private boolean warm;

    private void pecksAt(Vector3d to) {
        if (neck.length < 2 || !neck[1].alive() || !head.alive()) return;
        Bone[] b = {neck[0], neck[1], head};
        if (!warm) {
            warm = true;
            for (int i = 0; i < 3; i++) {
                Vector3d e = b[i].local.getEulerAnglesYXZ(new Vector3d());
                ik[2 * i] = e.x;
                ik[2 * i + 1] = e.y;
            }
        }
        Vector3d[] p = new Vector3d[4];
        Quaterniond[] r = new Quaterniond[4];
        Vector3d[] off = {neck[1].offset, head.offset, beakEnd},
                u = {new Vector3d(), new Vector3d()};
        double[] down = {1.5, 1.3, 1.2}, round = {1.5, 1.4, 1.2};
        p[0] = root.rot.transform(new Vector3d(neck[0].offset)).add(root.pos);
        r[0] = root.rot;
        for (int k = 0; k < 4; k++)
            for (int i = 2; i >= 0; i--) {
                for (int j = 0; j < 3; j++) {
                    r[j + 1] =
                            new Quaterniond(r[j])
                                    .mul(
                                            new Quaterniond()
                                                    .rotationYXZ(ik[2 * j + 1], ik[2 * j], 0));
                    p[j + 1] = r[j + 1].transform(new Vector3d(off[j])).add(p[j]);
                }
                if (p[3].distanceSquared(to) < 0.1 * s * s) return;
                Vector3d a = r[i].transformInverse(u[0].set(p[3]).sub(p[i])),
                        c = r[i].transformInverse(u[1].set(to).sub(p[i]));
                if (a.lengthSquared() < 1e-4 || c.lengthSquared() < 1e-4) continue;
                double flatA = Math.hypot(a.x, a.z), flatC = Math.hypot(c.x, c.z);
                ik[2 * i] =
                        KinematicRig.clamp(
                                ik[2 * i] - 0.7 * (Math.atan2(c.y, flatC) - Math.atan2(a.y, flatA)),
                                -1.1,
                                down[i]);
                if (flatC > 0.2 * c.length())
                    ik[2 * i + 1] =
                            KinematicRig.clamp(
                                    ik[2 * i + 1]
                                            + 0.7
                                                    * KinematicRig.clamp(
                                                            KinematicRig.wrap(
                                                                    Math.atan2(c.x, c.z)
                                                                            - Math.atan2(a.x, a.z)),
                                                            -1.2,
                                                            1.2),
                                    -round[i],
                                    round[i]);
            }
    }

    @Nullable private SkyStrike act;
    private double downFor;
    private final Map<Bone, double[]> boxes = new HashMap<>();
    private final Vector3d beakEnd = new Vector3d(), tailEnd = new Vector3d();
    private double tailLift;

    private double belly() {
        return n("belly", 11.5) * s;
    }

    private boolean down() {
        return downFor > 0;
    }

    public boolean falls() {
        return mode == Mode.FALL || mode == Mode.DYING;
    }

    public double floor() {
        return floor;
    }

    public double beside(Vector3d at) {
        return (at.x - pos.x) * Math.cos(yaw) - (at.z - pos.z) * Math.sin(yaw);
    }

    public double wing(int side) {
        return lift(side > 0 ? 0 : 1);
    }

    public boolean claw(int i) {
        return legs[i].alive();
    }

    private double from(Bone b, Vector3d p) {
        double[] c = boxes.get(b);
        Vector3d l = rotOf(b).transformInverse(new Vector3d(p).sub(posOf(b)));
        return Math.sqrt(sq(l.x, c[0], c[3]) + sq(l.y, c[1], c[4]) + sq(l.z, c[2], c[5]));
    }

    private static double sq(double v, double lo, double hi) {
        double d = v < lo ? lo - v : v > hi ? v - hi : 0;
        return d * d;
    }

    public double fromBeak(Vector3d p) {
        return head.alive() ? from(head, p) : 1e9;
    }

    public double fromWing(int side, Vector3d p) {
        double d = 1e9;
        for (Bone b : wing[side > 0 ? 0 : 1]) if (b.alive()) d = Math.min(d, from(b, p));
        return d;
    }

    public double fromClaws(Vector3d p) {
        double d = 1e9;
        for (Limb l : legs) if (l.alive()) d = Math.min(d, from(l.end, p));
        return d;
    }

    public Vector3d beakTip() {
        return rotOf(head).transform(new Vector3d(beakEnd)).add(posOf(head));
    }

    public Vector3d mouthWay() {
        return rotOf(head).transform(new Vector3d(0, -0.12, 1)).normalize();
    }

    public boolean lashes() {
        return tail != null && tail.alive();
    }

    public Vector3d tailTip() {
        Bone b = tail2 != null && tail2.alive() ? tail2 : tail;
        return b == null
                ? new Vector3d(root.pos)
                : rotOf(b).transform(
                                new Vector3d(
                                        b == tail2 ? tailEnd : new Vector3d(0, 0, boxes.get(b)[2])))
                        .add(posOf(b));
    }

    public double fromTail(Vector3d p) {
        double d = 1e9;
        for (Bone b : new Bone[] {tail, tail2})
            if (b != null && b.alive()) d = Math.min(d, from(b, p));
        return d;
    }

    @Override
    @Nullable
    public Vector3d erupts() {
        return cones ? vent() : null;
    }

    public Vector3d wingAt(int side, double share) {
        Bone[] b = wing[side > 0 ? 0 : 1];
        double all = 0, at = 0;
        int n = Math.min(3, plate.length);
        for (int i = 0; i < n; i++) all += plate[i];
        for (int i = 0; i < n; i++) {
            if (share * all <= at + plate[i] || i == n - 1)
                return rotOf(b[i])
                        .transform(new Vector3d(side * (share * all - at), 0, 0))
                        .add(posOf(b[i]));
            at += plate[i];
        }
        return new Vector3d(root.pos);
    }

    public Vector3d claws() {
        Vector3d m = new Vector3d();
        int n = 0;
        for (Limb l : legs)
            if (l.alive()) {
                m.add(l.end.rot.transform(new Vector3d(0, -2.5 * s, 2 * s)).add(l.end.pos));
                n++;
            }
        return n == 0 ? m.set(root.pos).sub(0, belly(), 0) : m.div(n);
    }

    private double lowest() {
        double y = 1e9;
        Vector3d p = new Vector3d();
        for (Limb l : legs)
            if (l.alive()) {
                double[] c = boxes.get(l.end);
                for (int i = 0; i < 8; i++)
                    y =
                            Math.min(
                                    y,
                                    l.end.rot.transform(
                                                            p.set(
                                                                    c[(i & 1) * 3],
                                                                    c[1 + (i >> 1 & 1) * 3],
                                                                    c[2 + (i >> 2) * 3]))
                                                    .y
                                            + l.end.pos.y);
            }
        return y > 1e8 ? pos.y - belly() : y;
    }

    private static final Set<String> STANDING =
            Set.of(
                    "peck",
                    "wingslap",
                    "gust",
                    "pounce",
                    "ruffle",
                    "pick",
                    "firebreath",
                    "fireball",
                    "taillash");

    public boolean stands(String move) {
        return STANDING.contains(SkyStrike.base(move));
    }

    @Override
    public boolean hunts() {
        return true;
    }

    private boolean strikes() {
        return head.alive() || Math.max(lift(0), lift(1)) > 0.4 || claw(0) || claw(1);
    }

    @Override
    public int rider(MoveLibrary.Move m) {
        return SkyStrike.base(m.name).equals("ruffle") && !strikes() ? 2 : super.rider(m);
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.with("flies", 0) > 0 ? 45 : mode == Mode.GROUND ? 9 : 26;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        boolean up = mode != Mode.GROUND, flies = m.with("flies", 0) > 0;
        double d = Math.hypot(at.x - pos.x, at.z - pos.z) / s;
        if (mode == Mode.LAND) return flies ? 0.01 : 1;
        if (up) return flies ? 1 : 0.12;
        if (flies)
            return d > 75
                    ? 1
                    : (d > 45 ? 0.6 : 0.16)
                            * KinematicRig.clamp((inMode - 4 * q) / (14 * q), 0.03, 1);
        double w = d < m.near ? 0.5 : d < m.far + 12 ? 1 : 0.35;
        String b = SkyStrike.base(m.name);
        if (b.equals("wingslap")) w *= Math.abs(beside(at)) > 0.6 * d * s ? 2 : 0.4;
        if (b.equals("gust")) w *= d < 20 ? 0.5 : 1.2;
        if (b.equals("fireball")) w *= d > 45 ? 1.6 : 0.3;
        if (b.equals("firebreath")) w *= d < 32 ? 1.4 : 0.6;
        return w;
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (falls()) return "it is " + posture();
        boolean legsGone = !claw(0) && !claw(1), flies = m.with("flies", 0) > 0;
        if (flies && Math.min(lift(0), lift(1)) < 0.5) return "it cannot fly any more";
        if (flies && !head.alive()) return "it does not fly where it cannot see";
        return switch (SkyStrike.base(m.name)) {
            case "firebreath", "fireball", "firestrafe" -> !head.alive() ? "it has no head" : null;
            case "taillash" ->
                    !lashes()
                            ? "it has no tail"
                            : mode != Mode.GROUND ? "it must stand for that" : null;
            case "peck" -> !head.alive() ? "it has no beak" : null;
            case "pick" ->
                    !head.alive()
                            ? "it has no beak"
                            : mode != Mode.GROUND ? "it must stand for that" : null;
            case "wingslap" -> Math.max(lift(0), lift(1)) < 0.4 ? "it has no wing for that" : null;
            case "gust" -> lift(0) + lift(1) < 1 ? "it has not enough wing for that" : null;
            case "pounce", "stoop", "snatch" -> legsGone ? "it has no claws" : null;
            case "ruffle" -> mode != Mode.GROUND ? "it must stand for that" : null;
            case "tumble" -> null;
            case "embers" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!ready() || cannot(m) != null) return false;
        boolean flies = m.with("flies", 0) > 0, up = mode != Mode.GROUND;
        if (flies != up) return false;
        double tell = flies ? 0 : Math.min(1.5, m.hitFrom * q);
        Vector3d then = new Vector3d(moves).mul(0.5 * tell).add(at);
        double d = Math.hypot(then.x - pos.x, then.z - pos.z),
                off = Math.abs(KinematicRig.wrap(to(then) - yaw)),
                y = then.y - (pos.y - stand);
        boolean there = d > m.near * s && d < m.far * s && off < Math.toRadians(m.angle);
        switch (SkyStrike.base(m.name)) {
            case "firebreath":
                return there && y > -14 * s && y < 20 * s;
            case "fireball":
                return there && y > -40 * s && y < 40 * s;
            case "taillash":
                {
                    Vector3d l = root.rot.transformInverse(new Vector3d(then).sub(root.pos)).div(s);
                    return l.z < 0
                            && Math.abs(l.x) < 0.9 * -l.z + 25
                            && d < m.far * s
                            && Math.abs(y) < 12 * s;
                }
            case "peck":
                return there && y > -8 * s && y < 24 * s;
            case "wingslap":
                {
                    double x = beside(then);
                    return Math.abs(x) > m.near * s
                            && d < m.far * s * lift(x > 0 ? 0 : 1)
                            && Math.abs(x) > 0.72 * d
                            && y > -9 * s
                            && y < 30 * s
                            && wing(x > 0 ? 1 : -1) > 0.4;
                }
            case "gust":
                return there && y > -12 * s && y < 24 * s;
            case "pounce":
                {
                    if (!there || Math.abs(y) > 9 * s) return false;
                    double f = land.top(then.x, then.z, pos.y - stand);
                    return !Double.isNaN(f)
                            && Math.abs(f - (pos.y - stand)) < n("hopMost", 10) * s
                            && Math.abs(then.y - f) < 5 * s;
                }
            case "pick":
                {
                    Vector3d l = root.rot.transformInverse(new Vector3d(at).sub(root.pos)).div(s);
                    return l.length() > 45 || Math.hypot(l.x, l.z - 14) < 25 && l.y > -3;
                }
            case "ruffle":
                return rider(m) == 1 || d < 18 * s;
            case "tumble":
                return pos.y - stand - floor > 1.05 * span && room > 0.9;
            case "embers":
                return d < m.far * s && pos.y - stand - then.y > 8 * s && room > 0.6;
            default:
                {
                    double h = pos.y - stand - then.y;
                    return there
                            && h > 16 * s
                            && h < 0.95 * d
                            && Math.abs(roll.x) < 0.35
                            && lane(at.x, at.y, at.z, yaw, d, h);
                }
        }
    }

    boolean lane(double x, double y, double z, double way, double far, double high) {
        double sn = Math.sin(way), cs = Math.cos(way);
        int blind = 0;
        for (int i = 0; i <= 13; i++) {
            double on = i < 8 ? -far * (1 - i / 8.0) : (i - 8) * 13 * s,
                    u = i / 8.0,
                    least =
                            y
                                    + (i < 8
                                            ? high * (1 - u * u * (3 - 2 * u))
                                            : Math.max(0, on - 8 * s) * 0.42)
                                    - (i == 8 ? 1.5 : 0.5) * s;
            for (int k = -1; k <= 1; k++) {
                double b = k * (i >= 7 ? 0.6 : 0.45) * span,
                        f = land.up(x + sn * on + cs * b, z + cs * on - sn * b, y + 35 * s);
                if (Double.isNaN(f)) {
                    blind++;
                    continue;
                }
                if (f
                        > least
                                + (k == 0 ? 0 : 0.6 * stand)
                                + (i >= 7 && i <= 9 ? 2.5 + 1.5 * s : i == 6 || i == 10 ? 1.5 : 0))
                    return false;
            }
        }
        return blind < 8;
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        super.halt();
        wish = null;
        threat = false;
        if (mode == Mode.LEAP && m.with("flies", 0) > 0) to(Mode.AIR);
        if (mode == Mode.AIR) {
            round = null;
            place = null;
            pass = null;
            gated = lined = false;
            level = pos.y;
        } else {
            faceYaw = Double.NaN;
            leaves = false;
        }
        warm = false;
        return act = new SkyStrike(this, m, at);
    }

    private void ends() {
        boolean flew = act.flies;
        act = null;
        if (mode == Mode.GROUND) {
            pause = Math.max(pause, 0.2 * q);
            return;
        }
        if (flew && mode == Mode.AIR) {
            level = pos.y + 8 * s;
            beating = true;
            beats = 4 * q;
        }
    }

    private void stoops(double dt) {
        SkyStrike a = act;
        double cruise = n("speed", 17) * q,
                left = a.meets(),
                dx = a.strike.x - pos.x,
                dz = a.strike.z - pos.z;
        Vector3d c = claws().sub(pos);
        double horizDist = Math.hypot(dx, dz);
        double along = dx * Math.sin(yaw) + dz * Math.cos(yaw);
        boolean pullOut =
                left <= 0.05 * q
                        || (!a.is("snatch")
                                && (along <= 0.0 && horizDist <= 18.0 * s || along <= -4.0 * s)
                                && a.t >= 0.45);
        if (!pullOut) {
            double ahead =
                    a.is("snatch")
                            ? KinematicRig.lerp(
                                    11 * s,
                                    c.x * Math.sin(yaw) + c.z * Math.cos(yaw),
                                    KinematicRig.ease((a.claws - 0.9) / 0.1))
                            : -4.0 * s;
            double off = KinematicRig.wrap(Math.atan2(dx, dz) - yaw),
                    most = (a.locked ? 0.1 : left > 0.35 * q ? 1.8 : 0.7) / q;
            turn +=
                    (KinematicRig.clamp(2.4 * off / q, -most, most)
                                            * KinematicRig.clamp(left / (0.5 * q), 0, 1)
                                    - turn)
                            * (1 - Math.exp(-4.5 * dt / q));
            double rem = horizDist - ahead;
            double minDiveSpeed = a.is("snatch") ? 0.5 * cruise : 1.65 * cruise;
            v =
                    KinematicRig.clamp(
                            v
                                    + KinematicRig.clamp(
                                                    2 * (rem - v * left) / (left * left), -25, 45)
                                            * dt,
                            minDiveSpeed,
                            n("stoops", 3.3) * cruise);
            double
                    y =
                            a.strike.y
                                    - 2.6 * s
                                    + a.with("over", 0) * s
                                    - KinematicRig.lerp(
                                            c.y * 0.55,
                                            c.y,
                                            KinematicRig.ease((a.claws - 0.5) / 0.5)),
                    pull = 6 * (y - pos.y) / (left * left) - 4 * vy / left;
            vy += KinematicRig.clamp(pull * KinematicRig.ease(a.t / 0.25), -70, 70) * dt;
        } else {
            turn *= Math.exp(-2 * dt / q);
            double up = Math.min(0.28 * v, (a.is("snatch") ? 0.85 : 0.82) * 9.0 * q);
            if (a.has()) up = Math.max(up, a.with("climb", 10.5) * q);
            double least = over(Math.sin(yaw), Math.cos(yaw)) - 4 * s;
            if (pos.y < least) up = Math.max(up, Math.min(12 * q, 0.9 * (least - pos.y) / q));
            vy += (up - vy) * (1 - Math.exp(-2.8 * dt / q));
            v += (1.55 * cruise - v) * (1 - Math.exp(-1.1 * dt / q));
            if (!a.has() && a.is("stoop") && along <= -55.0 * s) {
                a.abort();
                beating = true;
                beats = 6 * q;
                bout = 0;
                level = pos.y + 8 * s;
                double fwdX = pos.x + Math.sin(yaw) * 185 * s,
                        fwdZ = pos.z + Math.cos(yaw) * 185 * s;
                circle(fwdX, level, fwdZ, n("circle", 50) * s, 0);
            }
        }
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        pos.y += vy * dt;
        double wx = Math.cos(yaw) * 0.62 * span, wz = -Math.sin(yaw) * 0.62 * span;
        double gL = ground(pos.x + wx, pos.z + wz), gR = ground(pos.x - wx, pos.z - wz);
        double baseFloor = Double.isNaN(floor) ? a.strike.y : floor;
        double wingFloor =
                Math.max(
                        baseFloor,
                        Math.max(
                                Double.isNaN(gL) ? -1e9 : gL - 1.5 * s,
                                Double.isNaN(gR) ? -1e9 : gR - 1.5 * s));
        double clearH = Math.max(13.4 * s, 0.86 * stand);
        double least = wingFloor + clearH;
        if (pos.y < least) {
            pos.y = least;
            vy = Math.max(vy, 0);
        }
        double lean = KinematicRig.clamp(Math.atan(v * turn / 9.8), -0.6, 0.6);
        lean = -wings(-lean);
        roll.to(-lean, 4 / q, dt);
        pitch.to(
                KinematicRig.clamp(-0.85 * Math.atan2(vy, Math.max(6, v)), -0.75, 0.95)
                        - 0.4 * a.claws,
                5 / q,
                dt);
        power.to(a.has() || pullOut ? 1.15 : 0, (pullOut ? 6 : 3) / q, dt);
        fold.to(0, 4 / q, dt);
        brace.to(0, 3 / q, dt);
        spread.to(1, 2 / q, dt);
        crouch.to(0, 3 / q, dt);
        fan.to(a.claws, 5 / q, dt);
        level = pos.y;
    }

    private void hovers(double dt) {
        SkyStrike a = act;
        double cruise = n("speed", 17) * q,
                dx = a.strike.x - pos.x,
                dz = a.strike.z - pos.z,
                d = Math.hypot(dx, dz),
                off = KinematicRig.wrap(Math.atan2(dx, dz) - yaw);
        if (d < 4 * s) off = 0;
        turn +=
                (KinematicRig.clamp(1.6 * off / q, -0.7 / q, 0.7 / q) - turn)
                        * (1 - Math.exp(-2.5 * dt / q));
        yaw = KinematicRig.wrap(yaw + turn * dt);
        double want = KinematicRig.clamp(0.55 * d / q, 0, cruise) * Math.max(0, Math.cos(off));
        v += (want - v) * (1 - Math.exp(-1.4 * dt / q));
        double y =
                Math.max(
                                a.strike.y,
                                over(Math.sin(yaw), Math.cos(yaw)) - stand - n("clear", 12) * s)
                        + stand
                        + a.with("hover", 22) * s;
        vy +=
                (KinematicRig.clamp(0.9 * (y - pos.y) / q, -7 * q, 7 * q) - vy)
                        * (1 - Math.exp(-1.8 * dt / q));
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        pos.y += vy * dt;
        double least = floor + Math.max(stand, pos.y - lowest() + 2 * s);
        if (pos.y < least) {
            pos.y = least;
            vy = Math.max(vy, 0);
        }
        roll.to(-KinematicRig.clamp(Math.atan(v * turn / 9.8), -0.4, 0.4), 3 / q, dt);
        pitch.to(rad("hoverPitch", 24) - 0.012 * v, 2.5 / q, dt);
        power.to(1, 3 / q, dt);
        fold.to(0, 4 / q, dt);
        brace.to(0, 3 / q, dt);
        spread.to(1, 2 / q, dt);
        crouch.to(0, 3 / q, dt);
        fan.to(0, 3 / q, dt);
        level = pos.y;
    }

    private void blindly(double dt) {
        if (place != null) return;
        pass = null;
        wish = null;
        if (round == null) circle(pos.x, pos.y, pos.z, n("circle", 50) * 0.7 * s, 0);
        TerritoryScout.Spot p =
                inMode % 3 < dt ? scout.best(pos.x, pos.z, 240 * s + 60, 0.4, x -> true) : null;
        if (p != null) {
            log.accept("comes down where it remembers a place");
            land(p.x(), p.z());
            return;
        }
        round.y =
                Math.max(
                        round.y - 3 * q * dt,
                        scout.high(round.x, round.z, radius) + stand + 14 * s);
    }

    private void crashes(Ground world) {
        pos.y = floor + stand;
        crouch.set(1 - belly() / stand);
        downFor = (1.7 + KinematicRig.clamp(-vy / (20 * q), 0, 1.5)) * q;
        heavy = time + 1.5 * q;
        onFell.run();
        place = wish = null;
        pass = round = null;
        gated = flares = leaves = false;
        vy = 0;
        turn = 0;
        moving = false;
        super.halt();
        pause = 0.6 * q;
        level = Double.NaN;
        busy = Busy.NONE;
        v *= 0.3;
        for (Limb l : legs)
            if (l.alive()) {
                l.capture();
                l.loose = true;
            }
        for (int i = 0; i < 2; i++) step(i, 0, 0.5 * q, world, 0.6 * s);
        to(Mode.GROUND);
    }

    private double died = -1, restFor, tips = 1, fellAt, high0, slopePitch, slopeRoll, dusts;
    private boolean stood0, crashed;

    @Override
    public boolean dies() {
        if (!started || Double.isNaN(floor)) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        super.halt();
        threat = false;
        busy = Busy.NONE;
        pass = round = null;
        place = wish = null;
        flares = leaves = gated = lined = false;
        stood0 = mode == Mode.GROUND;
        died = 0;
        tips = roll.x >= 0 ? 1 : -1;
        crashed = false;
        if (stood0) {
            pos.y -= crouch.x * stand;
            crouch.set(0);
        }
        high0 = pos.y;
        vy = stood0 ? 0 : vy;
        shows.at("cry", face(), 1.4 * q);
        mode = Mode.DYING;
        inMode = 0;
        log.accept(
                stood0
                        ? "dies where it stands"
                        : String.format(
                                "dies in the air, %.0f blocks over the ground",
                                pos.y - stand - floor));
        return true;
    }

    @Override
    public boolean dead() {
        return died > 40 || restFor > 1.1;
    }

    private double lies() {
        double f = land.top(pos.x, pos.z, pos.y - belly()),
                sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                a = 11 * s,
                b = 8 * s;
        if (!Double.isNaN(f)) floor = f;
        double n = land.top(pos.x + sn * a, pos.z + cs * a, pos.y),
                t = land.top(pos.x - sn * a, pos.z - cs * a, pos.y),
                l = land.top(pos.x + cs * b, pos.z - sn * b, pos.y),
                r = land.top(pos.x - cs * b, pos.z + sn * b, pos.y);
        if (!Double.isNaN(n + t)) lieP = KinematicRig.clamp(Math.atan2(t - n, 2 * a), -0.5, 0.5);
        if (!Double.isNaN(l + r)) lieR = KinematicRig.clamp(Math.atan2(l - r, 2 * b), -0.45, 0.45);
        return Math.max(floor, Double.isNaN(n + t) ? floor : (n + t) / 2 - s);
    }

    private void dying(double dt) {
        died += dt / q;
        double t = died, low = lies() + belly();
        fold.to(crashed ? 0.05 : stood0 ? 0 : 0.2, (stood0 ? 3 : 2) / q, dt);
        brace.to(stood0 && t < 1.4 ? 1 : 0.2, 2 / q, dt);
        spread.to(1, 2 / q, dt);
        fan.to(0.2, 2 / q, dt);
        rears.to(0, 3 / q, dt);
        sits.to(0, 3 / q, dt);
        menace = 0;
        tremble = 0.4 * KinematicRig.bump(t / 1.2) * Math.sin(time * 21 / q);
        if (!crashed && stood0) {
            double u = KinematicRig.clamp((t - 1.35) / 0.95, 0, 1);
            power.to(t < 1.2 ? 0.7 : 0, 5 / q, dt);
            pitch.to(t < 1.3 ? -0.95 : 0.16, (t < 1.3 ? 3 : 4.5) / q, dt);
            roll.to(t < 1.3 ? 0.1 * Math.sin(5 * t) : 0.16 * tips, 3 / q, dt);
            v += ((u > 0 && u < 1 ? 7 * q : 0) - v) * (1 - Math.exp(-4 * dt / q));
            pos.y =
                    Math.max(
                            low,
                            KinematicRig.lerp(
                                    high0 + 2 * s * KinematicRig.bump(t / 1.6), low, u * u));
            if (u >= 1) lands();
        } else if (!crashed) {
            power.to(t < 0.6 ? 0.8 : 0, 4 / q, dt);
            crouch.to(0, 4 / q, dt);
            if (t > 0.35) vy = Math.max(vy - 24 * dt * KinematicRig.ease(t / 1.2), -38 * q);
            v += (0.5 * n("speed", 17) * q - v) * (1 - Math.exp(-0.3 * dt / q));
            turn +=
                    (-tips * 0.75 / q * KinematicRig.ease(t / 1.5) - turn)
                            * (1 - Math.exp(-1.2 * dt / q));
            roll.to(
                    tips * 1.15 * KinematicRig.ease((t - 0.2) / 1.6) + 0.1 * Math.sin(3.1 * t),
                    2.4 / q,
                    dt);
            pitch.to(KinematicRig.lerp(-0.25, 0.8, KinematicRig.ease((t - 0.4) / 1.4)), 2 / q, dt);
            pos.y += vy * dt;
            if (pos.y <= low) {
                pos.y = low;
                v = Math.min(22 * q, v + 0.35 * -vy);
                lands();
            }
        } else {
            power.to(0, 4 / q, dt);
            v *= Math.exp(-(stood0 ? 3.5 : 1.5) * dt / q);
            turn *= Math.exp(-2 * dt / q);
            pos.y += (low - pos.y) * (1 - Math.exp(-7 * dt / q));
            pitch.to(slopePitch, 5 / q, dt);
            roll.to(slopeRoll + 0.05 * tips, 4 / q, dt);
            if (v > 3 * q && (dusts -= dt) < 0) {
                dusts = 0.14 * q;
                shows.at(
                        "touch",
                        new Vector3d(
                                pos.x + Math.sin(yaw) * 10 * s,
                                floor + 0.5,
                                pos.z + Math.cos(yaw) * 10 * s),
                        0.9 * q);
            }
            if (v < 1.5 * q) restFor += dt / q;
        }
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
    }

    private void lands() {
        crashed = true;
        fellAt = died;
        vy = 0;
        onFell.run();
        if (!stood0) shows.at("cloud", new Vector3d(pos.x, floor + 0.5, pos.z), 1.6 * q);
        log.accept("comes down on its breast");
    }

    private double[] hangs(int i) {
        int d = i == 0 ? 1 : -1;
        double flaps = 0.12 * Math.sin(died * 7 + i * 1.9);
        if (!crashed)
            return stood0
                    ? new double[] {0.55 + flaps, 0.1, 0.1, 0.7 * KinematicRig.ease(died / 0.7)}
                    : new double[] {
                        0.5 + flaps + (d * tips > 0 ? 0.15 : -0.1),
                        0.35 + flaps,
                        0.45 - flaps,
                        KinematicRig.ease((died - 0.3) / 0.9)
                    };
        double x = d * 0.62 * span,
                g = land.top(pos.x + Math.cos(yaw) * x, pos.z - Math.sin(yaw) * x, pos.y),
                down = Double.isNaN(g) ? floor : g,
                a =
                        Math.asin(
                                        KinematicRig.clamp(
                                                (down + 2.2 * s - wing[i][0].pos.y) / (0.6 * span),
                                                -0.75,
                                                0.6))
                                - d * roll.x;
        double drop = KinematicRig.ease((died - fellAt) / 0.7),
                b = KinematicRig.bump((died - fellAt - 0.3) / 1.1);
        return new double[] {
            KinematicRig.lerp(0.5, a, drop) + 0.1 * b,
            KinematicRig.lerp(0.3, -0.25 * a, drop),
            KinematicRig.lerp(0.35, -0.75 * a, drop) + 0.12 * b,
            1
        };
    }
}
