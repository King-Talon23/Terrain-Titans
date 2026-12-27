package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.KrakenLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.KrakenStrike;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.shape.KrakenShape;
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

public final class KrakenBody extends TitanBody {
    public enum Mode {
        SLEEP,
        WAKE,
        AWAKE,
        SETTLE,
        DYING
    }

    private static final Map<String, Double> N = new HashMap<>();
    public static String inkFog = "Cave_Deep";

    public static void load() {
        N.clear();
        try (InputStream in = KrakenBody.class.getResourceAsStream("/titans/moves/kraken.json")) {
            JsonObject
                    all =
                            JsonParser.parseReader(
                                            new InputStreamReader(in, StandardCharsets.UTF_8))
                                    .getAsJsonObject(),
                    o = all.getAsJsonObject("swim");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                    N.put(e.getKey(), MoveLibrary.num(e.getValue()));
            if (all.has("inkFog")) inkFog = all.get("inkFog").getAsString();
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/kraken.json: no numbers for its swim (" + e + "); using built-in ones");
        }
    }

    public static double n(String key, double d) {
        return N.getOrDefault(key, d);
    }

    public interface Waters {
        default void eyes(double open) {}

        default void ink(Vector3d at, double r, double seconds) {}

        default void whirl(Vector3d at, double r, double push, double seconds, double turn) {}

        default int reef(Vector3d at, double r, int most) {
            return 0;
        }

        default void drags(Vector3d grip, Vector3d moves) {}

        default void shows(String what, Vector3d at, double size) {}
    }

    public Waters waters = new Waters() {};

    public final class Chain {
        public final String name;
        final Bone[] b;
        public final int n;
        final Vector3d[] rest;
        final double[] len;
        public final Vector3d root;
        public final double thick, angle;
        public final Vector3d[] p, idle;
        public final boolean club;

        Chain(String name, KrakenShape g, Function<String, Bone> bone, TitanShape.V hj) {
            this.name = name;
            club = name.startsWith("club");
            TitanShape.V[] c = g.chain(name);
            n = c.length - 1;
            b = new Bone[n];
            rest = new Vector3d[n];
            len = new double[n];
            p = new Vector3d[n + 1];
            idle = new Vector3d[n + 1];
            for (int j = 0; j < n; j++) {
                b[j] = bone.apply(name + "_" + (j + 1));
                rest[j] =
                        new Vector3d(
                                c[j + 1].x() - c[j].x(),
                                c[j + 1].y() - c[j].y(),
                                c[j + 1].z() - c[j].z());
                len[j] = rest[j].length();
                rest[j].normalize();
            }
            root = new Vector3d(c[0].x() - hj.x(), c[0].y() - hj.y(), c[0].z() - hj.z());
            for (int j = 0; j <= n; j++) {
                p[j] = new Vector3d(c[j].x() - hj.x(), c[j].y() - hj.y(), c[j].z() - hj.z());
                idle[j] = new Vector3d(p[j]);
            }
            thick = g.thick(name + "_1");
            angle = Math.atan2(root.x, root.z);
        }

        boolean alive(int j) {
            return b[j].alive();
        }

        public int left() {
            int k = 0;
            while (k < n && b[k].alive()) k++;
            return k;
        }

        boolean whole() {
            return left() == n;
        }

        public double length() {
            double l = 0;
            for (double x : len) l += x;
            return l;
        }

        public Vector3d tip() {
            return world(p[left()]);
        }

        public double reach(Vector3d at, int from) {
            double best = 1e9;
            int k = left();
            for (int j = from; j < k; j++)
                best =
                        Math.min(
                                best,
                                CombatMoveSelector.toSegment(at, world(p[j]), world(p[j + 1]))
                                        - thick
                                                * (club && j == n - 1 ? 0.9 : 0.55)
                                                * (1 - 0.5 * j / n));
            return best;
        }
    }

    public final KrakenShape g;
    final double s, q;
    final Chain[] arms = new Chain[KrakenShape.ARMS], clubs = new Chain[2];
    final List<Chain> chains = new ArrayList<>();
    private final Bone[] webs = new Bone[KrakenShape.ARMS];
    private final double[] webAt = new double[KrakenShape.ARMS];
    private final Bone mantle;
    @Nullable private final Bone beak;
    private final Vector3d mantleWay;
    private final List<Member> members = new ArrayList<>();
    private final Random rng;
    @Nullable public KrakenStrike act;

    public Mode mode = Mode.SLEEP;
    public final Vector3d pos = new Vector3d();
    double heading;
    public double line = Double.NaN;
    private double base;
    double time, v, spin, waking;
    private double died, calm, stir, eyeOpen = -1, poured;
    private final Spring bob = new Spring(),
            pitch = new Spring(),
            roll = new Spring(),
            rise = new Spring();
    private final Vector3d poked = new Vector3d();
    private double pokedAt = -99, lagoonAt = -99;
    private boolean shallow;
    private Ground ground = (x, z, near) -> Double.NaN;

    public KrakenBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (KrakenShape) shape;
        s = scale;
        q = Math.sqrt(s);
        TitanShape.V hj = g.joint(g.parts.get(0));
        for (int i = 0; i < KrakenShape.ARMS; i++) {
            arms[i] = new Chain("arm" + (i + 1), g, bone, hj);
            chains.add(arms[i]);
        }
        for (int d = 0; d < 2; d++) {
            clubs[d] = new Chain(d == 0 ? "club_l" : "club_r", g, bone, hj);
            chains.add(clubs[d]);
        }
        for (int i = 0; i < KrakenShape.ARMS; i++) {
            TitanShape.Part w = null;
            for (TitanShape.Part p : g.parts) if (p.name.equals("web" + (i + 1))) w = p;
            if (w != null) {
                webs[i] = bone.apply("web" + (i + 1));
                TitanShape.V j = g.joint(w);
                webAt[i] = Math.atan2(j.x() - hj.x(), j.z() - hj.z());
            }
        }
        mantle = bone.apply("mantle");
        Bone bk = null;
        for (TitanShape.Part p : g.parts) if (p.name.equals("beak")) bk = bone.apply("beak");
        beak = bk;
        TitanShape.V mj = null;
        for (TitanShape.Part p : g.parts) if (p.name.equals("mantle")) mj = g.joint(p);
        mantleWay = new Vector3d(mj.x() - hj.x(), 0, mj.z() - hj.z()).normalize();
        for (int i = 0; i < KrakenShape.ARMS; i++)
            members.add(new Member("arm " + (i + 1), arms[i].b.clone(), null, 0, false, true));
        members.add(new Member("left hunting arm", clubs[0].b.clone(), null, 1, false, true));
        members.add(new Member("right hunting arm", clubs[1].b.clone(), null, -1, false, true));
        for (int i = 0; i < KrakenShape.ARMS; i++)
            if (webs[i] != null)
                members.add(
                        new Member("web " + (i + 1), new Bone[] {webs[i]}, null, 0, false, false));
        members.add(new Member("mantle", new Bone[] {mantle}, null, 0, false, false));
        if (beak != null) members.add(new Member("beak", new Bone[] {beak}, null, 0, false, false));
        rng = new Random(seed * 53 + 17);
        learn = new CombatLearning(this, seed);
    }

    double front() {
        return heading + g.front();
    }

    @Override
    public double yaw() {
        return front();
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
        return world(eyesAt());
    }

    private Vector3d eyesAt() {
        TitanShape.V a = g.eye(0), b = g.eye(1), hj = g.joint(g.parts.get(0));
        return new Vector3d(
                (a.x() + b.x()) / 2 - hj.x(),
                (a.y() + b.y()) / 2 - hj.y() + 2 * s,
                (a.z() + b.z()) / 2 - hj.z());
    }

    @Override
    public Vector3d hips() {
        return mantle.rot.transform(new Vector3d(mantleWay).mul(18 * s)).add(mantle.pos);
    }

    @Override
    public double groundY() {
        return Double.isNaN(line) ? pos.y : line;
    }

    @Override
    public double surface() {
        return Double.isNaN(line) ? Double.NaN : line;
    }

    @Override
    public double low(Vector3d at) {
        double f = water == null ? Double.NaN : water.floor(at.x, at.z, groundY() - 10);
        return Double.isNaN(f) ? groundY() - 40 * s : f;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double climbs() {
        return 0;
    }

    @Override
    public double follows() {
        return 40 + 30 * s;
    }

    @Override
    public double followSlack() {
        return 10;
    }

    @Override
    public double sees() {
        return 220;
    }

    @Override
    public double hears() {
        return 1.6;
    }

    @Override
    public double effort() {
        return v / (n("cruise", 3.5) * q);
    }

    @Override
    public boolean ready() {
        return started && mode == Mode.AWAKE && act == null;
    }

    @Override
    public String notReady() {
        return !started
                ? "not started"
                : mode != Mode.AWAKE ? mode.name().toLowerCase() : act != null ? "at a blow" : "-";
    }

    @Override
    public boolean standing() {
        return started && mode == Mode.AWAKE;
    }

    @Override
    public boolean upright() {
        return mode == Mode.AWAKE;
    }

    @Override
    public boolean lying() {
        return mode == Mode.SLEEP;
    }

    @Override
    public List<Member> members() {
        return members;
    }

    @Override
    public List<Limb> limbs() {
        return List.of();
    }

    @Override
    public List<Limb> supports() {
        return List.of();
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return true;
    }

    @Override
    public Fall falls(Member lost) {
        if (lost.what().startsWith("arm") || lost.what().contains("hunting"))
            return new Fall(
                    false,
                    false,
                    "the cut arm sinks, a ridge of coral; "
                            + armsLeft()
                            + " arms left"
                            + (armsLeft() <= 4 ? ": it can grab nobody any more" : "")
                            + (!hasClub() ? ", and no hunting arm to strike with" : ""));
        return new Fall(false, false, "it shudders; the water round it clouds");
    }

    @Override
    public double comes() {
        return 60;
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
        return new KrakenLife(mind, this, around, seed);
    }

    @Override
    public double reels(Vector3d way, double blocks) {
        return 0;
    }

    @Override
    public String posture() {
        return switch (mode) {
            case SLEEP -> stir > 0 ? "an atoll; the lagoon trembles" : "an atoll, asleep";
            case WAKE -> "wakes: its ring uncoils";
            case SETTLE -> "settles back into an atoll";
            case DYING -> "dies: it sinks back into its ring";
            default -> act != null ? act.move.name : v > 0.3 ? "swims" : "lies spread on the water";
        };
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of %d arms, %d hunting arms, %s",
                posture(),
                v,
                armsLeft(),
                KrakenShape.ARMS,
                (clubs[0].whole() ? 1 : 0) + (clubs[1].whole() ? 1 : 0),
                learn.status());
    }

    public int armsLeft() {
        int k = 0;
        for (Chain c : arms) if (c.left() > c.n / 2) k++;
        return k;
    }

    public boolean hasClub() {
        return clubs[0].left() >= Math.max(1, clubs[0].n - 1)
                || clubs[1].left() >= Math.max(1, clubs[1].n - 1);
    }

    Vector3d world(Vector3d b) {
        return root.rot.transform(new Vector3d(b)).add(root.pos);
    }

    public Vector3d body(Vector3d w) {
        return root.rot.transformInverse(new Vector3d(w).sub(root.pos));
    }

    @Nullable
    public Chain armToward(Vector3d at, @Nullable Chain not) {
        Vector3d b = body(at);
        double a = Math.atan2(b.x, b.z), best = 1e9;
        Chain c = null;
        for (Chain x : arms)
            if (x != not && x.left() > x.n * 0.7) {
                double d = Math.abs(KinematicRig.wrap(x.angle - a));
                if (d < best) {
                    best = d;
                    c = x;
                }
            }
        return c;
    }

    @Nullable
    public Chain clubToward(Vector3d at) {
        Vector3d b = body(at);
        double a = Math.atan2(b.x, b.z);
        Chain c = null;
        double best = 1e9;
        for (Chain x : clubs)
            if (x.left() >= Math.max(1, x.n - 1)) {
                double d = Math.abs(KinematicRig.wrap(gap(x) - a));
                if (d < best) {
                    best = d;
                    c = x;
                }
            }
        return c;
    }

    public double gap(Chain club) {
        Chain o = over(club);
        return o.angle
                + Math.signum(KinematicRig.wrap(club.angle - o.angle))
                        * (Math.PI / KrakenShape.ARMS)
                        * 0.8;
    }

    public Chain beside(Chain club) {
        Chain o = over(club);
        int i = java.util.Arrays.asList(arms).indexOf(o);
        return arms[
                Math.floorMod(
                        i
                                + (int) Math.signum(KinematicRig.wrap(club.angle - o.angle))
                                        * (int)
                                                Math.signum(
                                                        KinematicRig.wrap(
                                                                arms[(i + 1) % arms.length].angle
                                                                        - o.angle)),
                        arms.length)];
    }

    public double aimWith = Double.NaN;

    double aims() {
        return Double.isNaN(aimWith) ? g.front() : aimWith;
    }

    boolean spread() {
        return mode == Mode.AWAKE;
    }

    @Nullable
    public Chain grabber(Vector3d at) {
        Chain c = spread() ? clubToward(at) : null;
        return c != null ? c : armToward(at, null);
    }

    public double aimFor(String move, Vector3d at) {
        Chain c =
                switch (move) {
                    case "slam" -> armToward(at, null);
                    case "grab" -> grabber(at);
                    case "smash" -> clubToward(at);
                    default -> null;
                };
        return c == null ? Double.NaN : c.club ? gap(c) : c.angle;
    }

    public Chain over(Chain club) {
        return club == clubs[0] ? arms[0] : arms[1];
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
    public String cues() {
        return "sleep, wake, look";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        switch (what) {
            case "sleep":
                return mode == Mode.SLEEP
                        ? "is asleep already"
                        : settles() ? "settles back into an atoll" : "cannot settle now";
            case "wake":
                if (mode != Mode.SLEEP) return "is awake already";
                rouse(by);
                return "wakes: its ring uncoils";
            case "look":
                if (by == null) return "has nobody to look at";
                look.set(by);
                hasLook = true;
                return "looks at " + TitanEngine.formatVector(by);
            default:
                return null;
        }
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (mode == Mode.DYING) return "it is dying";
        if (mode != Mode.AWAKE) return "it is not awake";
        if (moves().get(m.name) != m) return "it has no such move";
        return switch (m.name) {
            case "slam" ->
                    !hasClub()
                            ? "both its hunting arms are gone: it cannot slam"
                            : armsLeft() >= 1 ? null : "it has no arm left to slam with";
            case "grab" ->
                    armsLeft() > KrakenShape.ARMS / 2
                            ? null
                            : "it has only " + armsLeft() + " arms: it cannot grab";
            case "smash" -> hasClub() ? null : "both its hunting arms are gone: it cannot smash";
            case "reef" -> armsLeft() >= 2 ? null : "it has too few arms";
            case "ink", "whirl" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        return act = new KrakenStrike(this, m, at);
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
        if (!ready() || cannot(m) != null) return false;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at);
        double d = Math.hypot(then.x - pos.x, then.z - pos.z) / s,
                off =
                        Math.toDegrees(
                                Math.abs(
                                        KinematicRig.wrap(
                                                Math.atan2(then.x - pos.x, then.z - pos.z)
                                                        - front())));
        boolean wet = then.y < line + 3 && then.y > line - 12 * s;
        return switch (m.name) {
            case "ink" -> d < m.far;
            case "whirl" -> d < m.far && wet;
            case "reef" ->
                    d > m.near && d < m.far && off < m.angle && then.y >= line - 1 && dry(then);
            case "grab" -> d > m.near && d < m.far && wet && grabber(then) != null;
            case "smash" -> {
                Chain c = clubToward(then);
                yield c != null
                        && d > m.near
                        && d < m.far
                        && then.y > line + 0.2
                        && Math.toDegrees(
                                        Math.abs(
                                                KinematicRig.wrap(
                                                        Math.atan2(then.x - pos.x, then.z - pos.z)
                                                                - heading
                                                                - gap(c))))
                                < m.angle;
            }
            default -> {
                Chain c = armToward(then, null);
                double o2 =
                        c == null || c.left() < c.n - 1
                                ? 180
                                : Math.toDegrees(
                                        Math.abs(
                                                KinematicRig.wrap(
                                                        Math.atan2(then.x - pos.x, then.z - pos.z)
                                                                - heading
                                                                - c.angle)));
                yield d > m.near && d < m.far && o2 < m.angle && then.y < line + 14 * s;
            }
        };
    }

    private boolean dry(Vector3d at) {
        double t = ground.top(at.x, at.z, at.y + 2);
        return !Double.isNaN(t) && t >= line - 0.5 && Math.abs(t - at.y) < 2.5;
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        double d = Math.hypot(at.x - pos.x, at.z - pos.z) / s;
        return switch (m.name) {
            case "slam" -> d < 30 ? 1.4 : 0.5;
            case "smash" -> 1.0;
            case "grab" -> d > 25 ? 1.3 : 0.7;
            case "reef" -> 1.2;
            case "whirl" -> d > 20 ? 1.0 : 0.4;
            case "ink" -> 0.6;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return 14;
    }

    @Override
    public boolean asleep() {
        return mode == Mode.SLEEP || mode == Mode.WAKE && waking < 1.5 * q;
    }

    @Override
    public boolean sleeping() {
        return mode == Mode.SLEEP;
    }

    @Override
    public void bedded(boolean first) {
        if (mode == Mode.SLEEP) return;
        mode = Mode.SLEEP;
        waking = 0;
        halt();
        if (act != null) {
            act.abort();
            act = null;
        }
        started = false;
    }

    public boolean settles() {
        if (!started || mode != Mode.AWAKE || act != null) return false;
        if (shallow) {
            log.accept("would settle, but the water is too shallow here");
            return false;
        }
        halt();
        mode = Mode.SETTLE;
        log.accept("settles back into an atoll");
        return true;
    }

    @Override
    public void stirs(double more) {}

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (at != null) {
            look.set(at);
            hasLook = true;
        }
        if (mode != Mode.SLEEP && mode != Mode.SETTLE) return;
        mode = Mode.WAKE;
        stir = 0;
        log.accept(
                "wakes"
                        + (at == null ? "" : ", somebody at " + TitanEngine.formatVector(at))
                        + ": its ring uncoils");
        waters.shows("wakes", world(eyesAt()), 1.4 * q);
    }

    @Override
    public double bears(Vector3d at) {
        return Double.POSITIVE_INFINITY;
    }

    @Override
    public void touched(Vector3d at) {
        poked.set(at);
        pokedAt = time;
    }

    @Override
    @Nullable
    public String wakesAt(Vector3d at, boolean on) {
        if (mode != Mode.SLEEP || !started) return null;
        if (time - pokedAt < 3 && at.distance(poked) < n("poke", 12) * q + 4)
            return "dug at or built on its reef";
        for (int i = 0; i < 2; i++) {
            Vector3d e = world(eyeAt(i));
            if (at.y < line - 2.5
                    && Math.hypot(at.x - e.x, at.z - e.z) < n("eye", 9) * s
                    && at.y < e.y + 7 * s) return "dived down to its eye";
        }
        if (!on
                && Math.hypot(at.x - pos.x, at.z - pos.z) < n("lagoon", 26) * s
                && Math.abs(at.y - line) < 2.5) lagoonAt = time;
        return null;
    }

    private Vector3d eyeAt(int i) {
        TitanShape.V e = g.eye(i), hj = g.joint(g.parts.get(0));
        return new Vector3d(e.x() - hj.x(), e.y() - hj.y(), e.z() - hj.z());
    }

    @Override
    public boolean dies() {
        if (!started) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        halt();
        mode = Mode.DYING;
        died = 0;
        log.accept("dies: it sinks back into its ring");
        return true;
    }

    @Override
    public boolean dead() {
        return mode == Mode.DYING
                && waking <= 0
                && died > 4
                && Math.abs(pitch.x) < 1e-3
                && Math.abs(roll.x) < 1e-3;
    }

    @Override
    public boolean floatsDead() {
        return true;
    }

    @Override
    void tick(double dt, Ground world) {
        ground = world;
        time += dt;
        if (!started) begins();
        learn.tick(dt);
        reflex.tick(dt, 1);
        double wake = n("wake", 9) * q, settle = n("sleep", 11) * q;
        switch (mode) {
            case SLEEP -> {
                waking = 0;
                sleeps(dt);
            }
            case WAKE -> {
                waking += dt;
                if (waking >= wake) {
                    waking = wake;
                    mode = Mode.AWAKE;
                    log.accept("is awake: it lies spread on the water");
                }
            }
            case SETTLE -> {
                waking -= dt * wake / settle;
                if (waking <= 0) {
                    waking = 0;
                    mode = Mode.SLEEP;
                    log.accept("is an atoll again");
                }
            }
            case DYING -> {
                died += dt;
                waking = Math.max(0, waking - dt * wake / (14 * q));
            }
            default -> {}
        }
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        if (mode == Mode.AWAKE) swims(dt);
        else {
            v = Math.max(0, v - 2 * dt);
            spin *= Math.exp(-2 * dt);
        }
        poses(dt);
        double open =
                mode == Mode.SLEEP
                        ? 0
                        : mode == Mode.WAKE
                                ? KinematicRig.clamp((waking - 4.0 * q) / (1.8 * q), 0, 1)
                                : mode == Mode.AWAKE
                                        ? 1
                                        : KinematicRig.clamp((waking - 1.0 * q) / (1.6 * q), 0, 1);
        double stepped = Math.floor(open * 3) / 3;
        if (stepped != eyeOpen) {
            if (eyeOpen >= 0 || stepped > 0) waters.eyes(stepped);
            eyeOpen = stepped;
        }
    }

    private void begins() {
        Vector3d f = root.rot.transform(new Vector3d(0, 0, 1));
        heading = Math.atan2(f.x, f.z);
        pos.set(root.pos);
        double rs = mode == Mode.SLEEP ? 0 : n("rise", 4) * s;
        double near = pos.y + (KrakenShape.WATER - g.hubY) * s,
                w = Double.NaN,
                bot = water == null ? Double.NaN : water.floor(pos.x, pos.z, near + 6);
        if (water != null)
            for (double y = near + 6;
                    y > (Double.isNaN(bot) ? near - 150 : bot - 2) && Double.isNaN(w);
                    y -= 5) w = water.surface(pos.x, pos.z, y);
        if (!Double.isNaN(w)) line = w;
        else if (!Double.isNaN(bot) && water != null) {
            line = bot + (KrakenShape.WATER - g.hubY + 14) * s;
            log.accept(String.format("no water under it: it lies on the land at %.0f", bot));
        } else line = near - rs;
        base = line - (KrakenShape.WATER - g.hubY) * s;
        rise.set(rs);
        bob.set(0);
        pitch.set(0);
        roll.set(0);
        if (mode != Mode.SLEEP) {
            mode = Mode.AWAKE;
            waking = n("wake", 9) * q;
        }
        v = 0;
        started = true;
    }

    private void sleeps(double dt) {
        boolean over = time - lagoonAt < 1.2;
        stir = KinematicRig.clamp(stir + (over ? dt / (2 * q) : -dt / (4 * q)), 0, 1);
        if (stir > 0 && (poured -= dt) <= 0) {
            poured = 0.7 + rng.nextDouble();
            double a = rng.nextDouble() * 6.28, r = (8 + rng.nextDouble() * 14) * s;
            waters.shows(
                    "bubbles",
                    new Vector3d(pos.x + Math.sin(a) * r, line - 0.5, pos.z + Math.cos(a) * r),
                    1.2 * q);
            if (rng.nextDouble() < 0.3) waters.shows("tremor", new Vector3d(pos.x, line, pos.z), q);
        }
    }

    private void swims(double dt) {
        double cruise = n("cruise", 3.5) * speedScale(),
                fast = n("fast", 6.5) * speedScale(),
                turn = n("turn", 0.35) * inertiaScale(),
                want = 0,
                aim = Double.NaN;
        cruise *= learn.speed();
        fast *= learn.speed();
        if (act != null) {
            if (act.turns() && Math.hypot(act.strike.x - pos.x, act.strike.z - pos.z) > 4 * s)
                aim = Math.atan2(act.strike.x - pos.x, act.strike.z - pos.z);
            if (act.spins() != 0) {
                heading = KinematicRig.wrap(heading + act.spins() * dt);
                aim = Double.NaN;
            }
        } else if (hasGoal) {
            double dx = goal.x - pos.x, dz = goal.z - pos.z, d = Math.hypot(dx, dz);
            if (d <= stopAt + (moving ? 0 : slack)) {
                if (!moving || d <= stopAt) {
                    moving = false;
                    if (d <= stopAt + 1) hasGoal = false;
                }
            } else moving = true;
            aim = Math.atan2(dx, dz);
            if (moving)
                want =
                        (sprint && d > 40 * s ? fast : cruise)
                                * KinematicRig.clamp(
                                        Math.cos(KinematicRig.wrap(aim - front())) * 1.4 - 0.4,
                                        0.2,
                                        1)
                                * KinematicRig.clamp((d - stopAt) / (10 * s) + 0.2, 0, 1);
        } else if (hasLook) aim = Math.atan2(look.x - pos.x, look.z - pos.z);
        if (!Double.isNaN(aim)) {
            double err = KinematicRig.wrap(aim - heading - (act != null ? act.aims() : aims()));
            if (!hasGoal && act == null && Math.abs(err) < Math.toRadians(faceWithin)) err = 0;
            spin +=
                    KinematicRig.clamp(
                            KinematicRig.clamp(err * 0.8, -turn, turn) - spin, -0.3 * dt, 0.3 * dt);
        } else spin += KinematicRig.clamp(-spin, -0.3 * dt, 0.3 * dt);
        heading = KinematicRig.wrap(heading + spin * dt);
        v += KinematicRig.clamp(want - v, -1.2 * q * dt, 0.8 * q * dt);
        double a = front(), nx = pos.x + Math.sin(a) * v * dt, nz = pos.z + Math.cos(a) * v * dt;
        shallow = !deep(pos.x, pos.z);
        if (v > 0.05 && !deep(nx + Math.sin(a) * 30 * s, nz + Math.cos(a) * 30 * s)) {
            if (!shallow) {
                v = 0;
                if (hasGoal) {
                    log.accept("will not go on: the water ahead is too shallow for it");
                    halt();
                }
            }
        } else if (open(nx, nz) || !open(pos.x, pos.z)) {
            pos.x = nx;
            pos.z = nz;
        } else {
            v = 0;
            halt();
        }
    }

    private boolean deep(double x, double z) {
        if (water == null) return true;
        double f = water.floor(x, z, line - 10);
        return Double.isNaN(f) || line - f > (KrakenShape.WATER - g.hubY + 18 + n("clear", 4)) * s;
    }

    private void poses(double dt) {
        double wake = n("wake", 9) * q, T = waking / q;
        double up =
                mode == Mode.SLEEP
                        ? 0
                        : (n("rise", 4) + 16.0)
                                * s
                                * KinematicRig.ease(KinematicRig.clamp((T - 1.2) / 3.6, 0, 1));
        double b = 0, pi = 0, ro = 0, au = 0;
        if (mode == Mode.AWAKE || mode == Mode.WAKE && T > 6) {
            b = 0.25 * s * Math.sin(0.7 * time / q);
            pi = 0.012 * Math.sin(0.45 * time / q + 1);
            ro = 0.01 * Math.sin(0.37 * time / q);
        }
        if (mode == Mode.SLEEP && stir > 0) b = 0.18 * s * stir * Math.sin(2.6 * time);
        if (act != null) {
            pi += act.pitch;
            ro += act.roll;
            au += act.up;
        }
        bob.to(b + au, 3, dt);
        pitch.to(pi, 2.5, dt);
        roll.to(ro, 2.5, dt);
        rise.set(up);
        if (mode == Mode.DYING && waking <= 0) {
            pitch.to(0, 3, dt);
            roll.to(0, 3, dt);
            if (Math.abs(pitch.x) < 2e-3) pitch.set(0);
            if (Math.abs(roll.x) < 2e-3) roll.set(0);
        }
        root.pos.set(pos.x, base + rise.x + bob.x, pos.z);
        root.rot.rotationY(heading).rotateX(pitch.x).rotateZ(roll.x);
        double breathe = mode == Mode.SLEEP ? 0 : 0.04 * Math.sin(0.5 * time / q);
        double lift =
                KinematicRig.ease(KinematicRig.clamp((T - 1.5) / 3.5, 0, 1)) * Math.toRadians(52)
                        + breathe
                        + (act != null ? act.squeeze : 0);
        Vector3d mt = new Vector3d(mantleWay.z, 0, -mantleWay.x);
        mantle.local.rotationAxis(-lift, mt.x, mt.y, mt.z);
        if (mantle.alive()) mantle.follow();
        if (beak != null) {
            beak.local.identity();
            if (beak.alive()) beak.follow();
        }
        double fold =
                n("fold", 1.05) * KinematicRig.ease(KinematicRig.clamp((T - 1.6) / 3.4, 0, 1));
        for (int i = 0; i < webs.length; i++) {
            if (webs[i] == null) continue;
            double a = webAt[i];
            webs[i].local.rotationAxis(
                    (fold * (1 + 0.04 * Math.sin(0.6 * time / q + i)))
                            * (mode == Mode.SLEEP ? 0 : 1),
                    Math.cos(a),
                    0,
                    -Math.sin(a));
            if (webs[i].alive()) webs[i].follow();
        }
        for (int i = 0; i < arms.length; i++) {
            Chain c = arms[i];
            double u = KinematicRig.clamp((T - 2.5) / 4.2, 0, 1);
            awake(c, i, T);
            for (int j = 0; j < c.n; j++) {
                double w =
                        KinematicRig.ease(KinematicRig.clamp(u * 1.7 - 0.7 * j / (c.n - 1), 0, 1));
                dirs[j] =
                        new Vector3d(c.rest[j]).lerp(dir(c.idle[j], c.idle[j + 1]), w).normalize();
            }
            place(c, dirs);
        }
        for (int d = 0; d < 2; d++) {
            Chain c = clubs[d];
            double u = KinematicRig.ease(KinematicRig.clamp((T - 3) / 4.5, 0, 1));
            hang(c, d, T);
            for (int j = 0; j < c.n; j++)
                dirs[j] =
                        new Vector3d(c.rest[j]).lerp(dir(c.idle[j], c.idle[j + 1]), u).normalize();
            place(c, dirs);
        }
        if (act != null) act.poses(dt);
        for (Chain c : chains) set(c);
        if (mode == Mode.WAKE && T > 2.5 && T < 7.5 && (poured -= dt) <= 0) {
            poured = 0.25;
            Chain c = arms[rng.nextInt(arms.length)];
            int j = 2 + rng.nextInt(c.n - 2);
            if (c.alive(j)) waters.shows("pour", world(c.p[j]).add(0, c.thick * 0.6, 0), 1.3 * q);
        }
    }

    private final Vector3d[] dirs = new Vector3d[12];

    private static Vector3d dir(Vector3d a, Vector3d b) {
        return new Vector3d(b).sub(a).normalize();
    }

    void awake(Chain c, int i, double T) {
        double wave = n("wave", 0.11), hz = n("waveHz", 0.18), curl = n("curl", 0.85), t = time / q;
        double sweep = act == null ? 0 : act.sweep(i), part = act == null ? 0 : act.parts(c);
        c.idle[0].set(c.root);
        for (int j = 0; j < c.n; j++) {
            double u = j / (double) Math.max(1, c.n - 1);
            double own = Math.atan2(c.rest[j].x, c.rest[j].z),
                    az =
                            (j == 0
                                            ? own
                                            : own
                                                    + KinematicRig.wrap(c.angle - own)
                                                            * Math.min(1, u * 1.4))
                                    + (sweep + part) * (0.15 + 0.85 * u)
                                    + wave * u * Math.sin(2 * Math.PI * hz * t + 0.8 * i - 2.2 * u);
            double el =
                    j == 0
                            ? 0.52 + 0.08 * Math.sin(2 * Math.PI * hz * t + i)
                            : j == c.n - 1
                                    ? curl * 0.95 + 0.16 * Math.sin(2 * Math.PI * hz * 1.3 * t + i)
                                    : (i % 2 == 0 ? 0.28 : 0.16)
                                            + 0.14
                                                    * Math.sin(
                                                            2 * Math.PI * hz * 1.4 * t
                                                                    + i * 0.9
                                                                    - 1.8 * u);
            c.idle[j + 1]
                    .set(Math.sin(az) * Math.cos(el), Math.sin(el), Math.cos(az) * Math.cos(el))
                    .mul(c.len[j])
                    .add(c.idle[j]);
        }
    }

    void hang(Chain c, int d, double T) {
        double t = time / q;
        c.idle[0].set(c.root);
        for (int j = 0; j < c.n; j++) {
            double u = j / (double) (c.n - 1);
            Vector3d r = new Vector3d(c.rest[j]).rotateY(0.035 * u * Math.sin(0.4 * t + 2 * d + u));
            r.y += -0.1 + 0.025 * u * Math.sin(0.5 * t + d - 1.3 * u);
            c.idle[j + 1].set(r.normalize()).mul(c.len[j]).add(c.idle[j]);
        }
    }

    public void lay(Chain c, Vector3d[] d) {
        place(c, d);
    }

    private void place(Chain c, Vector3d[] d) {
        c.p[0].set(c.root);
        for (int j = 0; j < c.n; j++) c.p[j + 1].set(d[j]).mul(c.len[j]).add(c.p[j]);
    }

    private void set(Chain c) {
        Quaterniond parent = new Quaterniond(root.rot);
        for (int j = 0; j < c.n; j++) {
            Vector3d to = new Vector3d(c.p[j + 1]).sub(c.p[j]).normalize();
            Quaterniond r =
                    new Quaterniond(root.rot).mul(new Quaterniond().rotationTo(c.rest[j], to));
            c.b[j].local.set(new Quaterniond(parent).conjugate().mul(r));
            parent = r;
            if (c.b[j].alive()) c.b[j].follow();
        }
    }

    public void reach(Chain c, Vector3d to, double w) {
        if (w <= 0) return;
        int n = c.left();
        if (n == 0) return;
        Vector3d goal = new Vector3d(c.p[n]).lerp(to, KinematicRig.clamp(w, 0, 1));
        Vector3d[] p = new Vector3d[n + 1];
        for (int j = 0; j <= n; j++) p[j] = new Vector3d(c.p[j]);
        double all = 0;
        for (int j = 0; j < n; j++) all += c.len[j];
        if (goal.distance(p[0]) >= all) {
            Vector3d d = dir(p[0], goal);
            for (int j = 0; j < n; j++) {
                Vector3d bend =
                        new Vector3d(p[j + 1]).sub(p[j]).normalize().lerp(d, 0.85).normalize();
                p[j + 1].set(bend).mul(c.len[j]).add(p[j]);
            }
        } else
            for (int round = 0; round < 12; round++) {
                p[n].set(goal);
                for (int j = n - 1; j >= 0; j--)
                    p[j].set(dir(p[j + 1], p[j]).mul(c.len[j]).add(p[j + 1]));
                p[0].set(c.root);
                for (int j = 0; j < n; j++)
                    p[j + 1].set(dir(p[j], p[j + 1]).mul(c.len[j]).add(p[j]));
                if (p[n].distance(goal) < 0.05 * s) break;
            }
        for (int j = 0; j <= n; j++) c.p[j].set(p[j]);
        for (int j = n; j < c.n; j++)
            c.p[j + 1].set(c.p[j]).add(new Vector3d(c.rest[j]).mul(c.len[j]));
    }
}
