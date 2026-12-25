package com.kingtalon23.titans.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.PathRouter;
import com.kingtalon23.titans.behavior.SeaLife;
import com.kingtalon23.titans.behavior.TerrainChart;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.SeaStrike;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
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

public final class SwimmerBody extends TitanBody {
    private static final Map<String, Map<String, Double>> ALL = new HashMap<>();

    public static void load(String kind) {
        Map<String, Double> m = new HashMap<>();
        try (InputStream in =
                SwimmerBody.class.getResourceAsStream("/titans/moves/" + kind + ".json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("swim");
            for (Map.Entry<String, JsonElement> e : o.entrySet())
                if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                    m.put(e.getKey(), MoveLibrary.num(e.getValue()));
        } catch (Exception e) {
            TitanEngine.log(
                    "moves/"
                            + kind
                            + ".json: no numbers for its swimming ("
                            + e
                            + "); using built-in ones");
        }
        ALL.put(kind, m);
    }

    private double n(String key, double d) {
        return my.getOrDefault(key, d);
    }

    public enum Mode {
        SWIM,
        SETTLE,
        LIE,
        FALL,
        BEACHED,
        SPIRAL,
        DRAG,
        DYING
    }

    private record Strip(Bone bone, int side, int at, double reach, double len, double tipZ) {}

    private final Map<String, Double> my;
    private final double s, q, belly, back, span, longest;
    private final List<Strip> strips = new ArrayList<>();
    private final Bone[] tail;
    private final double[] link, tailR;
    private final Vector3d[] end;
    private final List<Member> members = new ArrayList<>();
    private final Random rng;

    public Mode mode = Mode.SETTLE;
    private final Vector3d pos = new Vector3d();
    private double yaw, v, vy, turn, time, taken;
    private final Spring pitch = new Spring(),
            roll = new Spring(),
            amp = new Spring(),
            beat = new Spring(),
            heave = new Spring();
    final double[] phase = new double[2];
    private final TerrainChart chart;
    private final TerrainChart wide;
    private static final int RIM = 28;
    private final double[][] outline;
    private double heading, haste = 1, low, here = -1e9, spin, spinTo, spun, boxed;
    private final Vector3d push = new Vector3d();
    public boolean bury, showy, drifts;
    public double threat;
    private double evens = Double.NaN;
    private double sunk, sinks, lain, puff, sign, peeled = -99, raised;
    private boolean soft;
    @Nullable public Vector3d gaveUp;
    int tipped;

    @Override
    public boolean hidden() {
        return sunk > 0.6;
    }

    @Override
    public double surface() {
        return surface;
    }

    public double depth(double x, double z) {
        return chart.deep(x, z);
    }

    public double bottom(double x, double z) {
        return chart.floor(x, z);
    }

    public double span() {
        return span;
    }

    public double belly() {
        return belly;
    }

    public double low() {
        return Math.max(floor, here);
    }

    public double height() {
        return belly + back;
    }

    public boolean escapes() {
        return escapes && hasGoal;
    }

    private double level = Double.NaN;
    private double floor = Double.NaN, surface = Double.NaN, headingFor, bout, stuck, best, probe;
    private boolean glides;
    private final double[] drape = new double[8], lies = new double[8];
    private double space = 9, lift;
    private double draped, slopePitch, slopeRoll, slopeY = Double.NaN, tailBed = Double.NaN;
    private double flop = 9, flopTurn, flopWait;
    private final Vector3d shore = new Vector3d();
    private boolean hasShore, escapes, landed = true;
    private int search;

    public SwimmerBody(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, g.parts.get(0).name);
        my = ALL.getOrDefault(g.kind.id(), Map.of());
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 77 + 5);
        TitanShape.V mid = g.joint(g.parts.get(0));
        int top = 0;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet())
            if (e.getValue() != TitanShape.COVER
                    && e.getValue() != TitanShape.VINE
                    && e.getValue() != TitanShape.HINT)
                top = Math.max(top, TitanShape.ky(e.getKey()) + 1);
        belly = mid.y();
        back = top - mid.y();
        List<Bone> tails = new ArrayList<>();
        List<double[]> t = new ArrayList<>();
        double wide = 0, far = 0;
        for (TitanShape.Part p : g.parts) {
            TitanShape.V j = g.joint(p);
            Bone b = bone.apply(p.name);
            if (p.name.startsWith("wing_")) {
                int d = p.name.charAt(5) == 'l' ? 1 : -1,
                        at = p.name.charAt(p.name.length() - 1) - '1';
                double r = 0, z0 = 1e9, z1 = -1e9, tip = 0;
                for (long k : p.vox.keySet()) {
                    double x = Math.abs(TitanShape.kx(k) + 0.5 - j.x()) + 0.5,
                            z = TitanShape.kz(k) + 0.5 - j.z();
                    if (x > r) {
                        r = x;
                        tip = z;
                    }
                    z0 = Math.min(z0, z);
                    z1 = Math.max(z1, z);
                }
                strips.add(new Strip(b, d, at, r, z1 - z0, tip));
                far = Math.max(far, r);
                wide = Math.max(wide, r + Math.abs(j.x()));
                members.add(
                        new Member(
                                (d > 0 ? "left" : "right") + " wing",
                                new Bone[] {b},
                                null,
                                d,
                                false,
                                true));
            } else if (p.name.startsWith("tail_")) {
                tails.add(b);
                double z0 = 0;
                for (long k : p.vox.keySet()) z0 = Math.max(z0, j.z() - TitanShape.kz(k));
                t.add(new double[] {z0, p.neckR / 0.78});
            }
        }
        span = wide;
        longest = far;
        tail = tails.toArray(new Bone[0]);
        link = new double[tail.length];
        tailR = new double[tail.length];
        end = new Vector3d[tail.length];
        for (int i = 0; i < tail.length; i++) {
            link[i] = i + 1 < tail.length ? tail[i + 1].offset.length() : t.get(i)[0];
            tailR[i] = t.get(i)[1];
            end[i] = new Vector3d();
        }
        if (tail.length > 0) members.add(new Member("tail", tail, null, 0, false, true));
        learn = new CombatLearning(this, seed);
        chart = new TerrainChart(KinematicRig.clamp(3 * s, 2, 4));
        this.wide = new TerrainChart(4);
        double[][] rim = new double[RIM][];
        for (TitanShape.Part p : g.parts)
            if (p.parent == null || p.name.startsWith("wing_"))
                for (long k : p.vox.keySet()) {
                    double x = TitanShape.kx(k) + 0.5 - mid.x(),
                            z = TitanShape.kz(k) + 0.5 - mid.z(),
                            l = Math.hypot(x, z);
                    int i =
                            Math.floorMod(
                                    (int) Math.round(Math.atan2(x, z) / (2 * Math.PI) * RIM), RIM);
                    if (rim[i] == null || l > Math.hypot(rim[i][0], rim[i][1]))
                        rim[i] = new double[] {x, z, x / Math.max(1e-6, l), z / Math.max(1e-6, l)};
                }
        for (int i = 0; i < RIM; i++) if (rim[i] == null) rim[i] = new double[4];
        List<double[]> all = new ArrayList<>(List.of(rim));
        double gap = Math.max(6, 8 * s);
        for (double x = -Math.floor(wide / gap) * gap; x <= wide; x += gap)
            for (double z = -Math.floor(wide / gap) * gap; z <= wide; z += gap) {
                int i =
                        Math.floorMod(
                                (int) Math.round(Math.atan2(x, z) / (2 * Math.PI) * RIM), RIM);
                if (Math.hypot(x, z) < Math.hypot(rim[i][0], rim[i][1]) - 0.4 * gap)
                    all.add(new double[] {x, z, 0, 0});
            }
        if (tail.length > 0)
            for (int i = 1; i <= 2; i++)
                all.add(new double[] {0, rim[RIM / 2][1] - 8 * i * s, 0, 0});
        outline = all.toArray(new double[0][]);
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        if (Math.hypot(x - goal.x, z - goal.z) > 3 * s || !hasGoal) {
            stuck = 0;
            headingFor = Math.min(headingFor, 0.05);
            if (!hasGoal || Math.hypot(x - goal.x, z - goal.z) > 15 * s) lost();
        }
        super.makesFor(x, y, z, keep, extra);
        level = y;
        escapes = false;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double nearly() {
        return 26 * s;
    }

    @Override
    public void turnsTo(Vector3d a) {}

    @Override
    public void warnsFrom(Vector3d a) {
        threat = 1;
    }

    @Override
    public void eases() {
        threat = 0;
    }

    @Override
    public boolean hunts() {
        return true;
    }

    @Override
    public double sees() {
        return n("sees", 300);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new SeaLife(mind, this, around, seed);
    }

    public static double number(String kind, String key, double d) {
        return ALL.getOrDefault(kind, Map.of()).getOrDefault(key, d);
    }

    @Override
    public void halt() {
        super.halt();
        escapes = false;
        stuck = boxed = spin = 0;
        haste = 1;
        backs.zero();
        lost();
    }

    @Override
    public double follows() {
        return n("followDistance", 22) * Math.max(1, s);
    }

    @Override
    public double followSlack() {
        return n("followSlack", 14);
    }

    @Override
    public boolean ready() {
        return started && act == null && mode != Mode.FALL && mode != Mode.SPIRAL;
    }

    @Override
    public boolean standing() {
        return ready();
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
        return root.rot.transform(new Vector3d(0, 0, 20 * s)).add(root.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -22 * s)).add(root.pos);
    }

    @Override
    public double groundY() {
        return pos.y - belly;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double climbs() {
        return 12;
    }

    @Override
    public String posture() {
        return switch (mode) {
            case SWIM ->
                    spin != 0
                            ? "turning on the spot"
                            : glides ? "gliding" : sprint ? "swimming fast" : "swimming";
            case SETTLE -> "settling";
            case LIE -> hidden() ? "lying under the sand" : "lying on the bottom";
            case FALL -> "falling";
            case BEACHED -> "out of the water";
            case SPIRAL -> "spiralling down";
            case DYING -> "dying";
            case DRAG ->
                    hasGoal
                            ? "dragging itself along the bottom"
                            : "lying on the bottom, it cannot swim";
        };
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, waves of %.1f at the edge, %.2f beats/s, %.0f over the bottom,"
                        + " %s%s",
                posture(),
                v,
                edge(),
                beat.x,
                pos.y - belly - floor,
                Double.isNaN(surface)
                        ? "no water here"
                        : String.format("%.0f under the surface", surface - pos.y - back),
                hasGoal
                        ? String.format(
                                ", %.0f blocks to go", Math.hypot(goal.x - pos.x, goal.z - pos.z))
                        : "");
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
    public boolean upright() {
        return false;
    }

    @Override
    public Fall falls(Member lost) {
        return new Fall(false, false, "lists to that side");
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
        return 14;
    }

    double edge() {
        return amp.x;
    }

    private double alive(int side) {
        double a = 0, all = 0;
        for (Strip t : strips)
            if (t.side == side) {
                all += t.reach;
                if (t.bone.alive()) a += t.reach;
            }
        return all == 0 ? 0 : a / all;
    }

    private double least() {
        return belly + back * 0.75 + 2 * s;
    }

    private static double or(double a, double other) {
        return Double.isNaN(a) ? other : a;
    }

    @Override
    void tick(double dt, Ground world) {
        if (!started) takeOver();
        time += dt;
        taken += dt;
        learn.tick(dt);
        reflex.tick(dt, 1);
        if (water == null) return;
        double f = water.floor(pos.x, pos.z, pos.y);
        boolean there = !Double.isNaN(f);
        if (there) {
            floor = f;
            surface = water.surface(pos.x, pos.z, pos.y);
        } else if (Double.isNaN(floor)) {
            pose(dt);
            return;
        }
        if (Double.isNaN(slopeY)) slopeY = floor;
        double deep = Double.isNaN(surface) ? 0 : surface - floor;
        chart.bars(ban, pos.x, pos.z, span);
        wide.bars(ban, pos.x, pos.z, span);
        if (!Double.isNaN(surface)) {
            chart.tick(water, surface, dt);
            wide.tick(water, surface, dt);
        } else if (chart.water == null) {
            chart.tick(water, pos.y, dt);
            wide.tick(water, pos.y, dt);
        }
        if (act != null) {
            act.tick(dt);
            if (act.done) act = null;
        }
        boolean
                wet =
                        !Double.isNaN(surface)
                                && surface
                                        > pos.y
                                                + (mode == Mode.FALL || mode == Mode.BEACHED
                                                                ? 3
                                                                : 0.3)
                                                        * s,
                room = deep > (mode == Mode.BEACHED ? least() : belly + 0.45 * back + s);
        Mode was = mode;
        if (died >= 0) mode = Mode.DYING;
        else if (!wet && pos.y - belly > floor + 0.6 * s && mode != Mode.BEACHED) mode = Mode.FALL;
        else if (!wet || !room) {
            if (mode != Mode.FALL) mode = Mode.BEACHED;
        } else if (lame())
            mode =
                    mode != Mode.DRAG
                                    && pos.y - belly
                                            > Math.max(floor, slopeY)
                                                    + (mode == Mode.SPIRAL ? 0.2 : 2) * s
                            ? Mode.SPIRAL
                            : Mode.DRAG;
        else if (act != null && act.steers()) mode = Mode.SWIM;
        else {
            double d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
            if (hasGoal) moving = moving ? d > stopAt + 1.5 * s : d > stopAt + slack + 2 * s;
            if (hasGoal && !moving && slack == 0 && stopAt == 0) {
                log.accept(String.format("is there, %.1f blocks off", d));
                halt();
            }
            mode = moving && hasGoal ? Mode.SWIM : mode == Mode.LIE ? Mode.LIE : Mode.SETTLE;
        }
        if (mode != was) {
            log.accept(
                    posture()
                            + String.format(
                                    ", %.0f over the bottom, %.0f deep",
                                    pos.y - belly - floor, deep));
            if (mode == Mode.SPIRAL) {
                tiltRoll = roll.x;
                downTo = alive(1) < alive(-1) ? 1 : -1;
                shows.at("bubbles", new Vector3d(pos), 1.4 * q);
            }
            if (mode == Mode.BEACHED || mode == Mode.DRAG) {
                flop = 99;
                flopWait = 0.6 * q;
                hasShore = false;
                search = 0;
            }
            bout = stuck = headingFor = probe = boxed = spin = 0;
            haste = 1;
            if (mode == Mode.SWIM) {
                heading = yaw;
                low = pos.y;
            }
            if (mode == Mode.SETTLE && was != Mode.LIE) {
                tiltRoll = roll.x;
                tiltPitch = pitch.x;
            }
            if (was == Mode.LIE && mode == Mode.SWIM) {
                peeled = time;
                if (sunk > 0.3) {
                    shows.at("peel", onBottom(new Vector3d(pos)), 1.3 * q);
                    for (int i = 0; i < RIM; i += 2) {
                        double[] o = outline[i];
                        shows.at(
                                "cloud",
                                onBottom(
                                        new Vector3d(
                                                pos.x + Math.cos(yaw) * o[0] + Math.sin(yaw) * o[1],
                                                pos.y,
                                                pos.z
                                                        - Math.sin(yaw) * o[0]
                                                        + Math.cos(yaw) * o[1])),
                                1.3 * q);
                    }
                    pours = 3.2 * q;
                    puff = 0;
                } else
                    for (Strip t : strips)
                        if (t.bone.alive() && t.at % 2 == 0)
                            shows.at("silt", onBottom(tip(t, 0.75)), 0.9 * q);
            }
            if (was == Mode.BEACHED && mode == Mode.SETTLE && hasShore) {
                go(shore.x, Double.NaN, shore.z, 0, 0);
                moving = escapes = true;
                mode = Mode.SWIM;
                heading = yaw;
                low = pos.y;
            }
        }
        switch (mode) {
            case SWIM -> {
                if (act != null && act.steers()) drive(dt);
                else swim(dt);
            }
            case SPIRAL -> spiral(dt);
            case DRAG -> drag(dt);
            case DYING -> dying(dt);
            case SETTLE, LIE -> settle(dt);
            case FALL -> fall(dt);
            case BEACHED -> beached(dt, wet);
        }
        if (there && mode != Mode.FALL && pos.y - belly < floor - 0.05) {
            pos.y = Math.min(floor + belly, pos.y + 8 * s * dt);
            vy = Math.max(vy, 0);
        }
        if (pours > 0 && mode != Mode.LIE) {
            pours -= dt;
            if ((puff -= dt) <= 0) {
                puff = 0.1;
                Strip t = strips.get(rng.nextInt(strips.size()));
                if (t.bone.alive())
                    shows.at("pour", onBottom(tip(t, 0.3 + 0.7 * rng.nextDouble())), q);
            }
        }
        if (mode != Mode.LIE) sunk = Math.max(0, sunk - 0.9 * dt / q);
        if (mode == Mode.SWIM || mode == Mode.SETTLE || mode == Mode.SPIRAL) whiskers(dt);
        waves(dt);
        pose(dt);
        signs(dt);
    }

    private void takeOver() {
        started = true;
        taken = 0;
        pos.set(root.pos);
        Vector3d a = root.rot.transform(new Vector3d(0, 0, 1));
        yaw = heading = Math.atan2(a.x, a.z);
        Vector3d e = root.rot.getEulerAnglesYXZ(new Vector3d());
        pitch.set(e.x);
        roll.set(e.z);
        heave.set(0);
        v = vy = turn = 0;
        amp.set(0.4 * s);
        beat.set(0.25 / q);
        for (Strip t : strips) t.bone.read();
        for (int i = 0; i < tail.length; i++) {
            tail[i].read();
            if (tail[i].alive()) {
                tail[i].follow();
                tail[i].rot.transform(end[i].set(0, 0, -link[i])).add(tail[i].pos);
            }
        }
    }

    private void swim(double dt) {
        double d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
        if (!way(d)) return;
        double want = Math.atan2(aim.x - pos.x, aim.z - pos.z),
                left0 = leftOf(d),
                cruise = n("cruise", 7) * speedScale();
        boolean fast = sprint && d - stopAt > 12 * s;
        if ((headingFor -= dt) <= 0) {
            headingFor = 0.2;
            plan(want, d, fast);
            if (boxed > 14 * q && tries < 2 && route == null) {
                boxed = 0;
                seeks();
            }
            if (boxed > 14 * q) {
                log.accept(String.format("is boxed in, %.0f blocks off, and gives up", d));
                gaveUp = new Vector3d(goal);
                halt();
                return;
            }
        }
        double left = alive(1),
                right = alive(-1),
                most = Math.toRadians(n(fast ? "turnFast" : "turn", 24)) / q;
        if (spin != 0 && Math.abs(KinematicRig.wrap(spinTo - yaw)) < 0.12) {
            spin = 0;
            heading = yaw;
            headingFor = 0;
        }
        double off = spin != 0 ? spin : KinematicRig.wrap(heading - yaw);
        double to =
                spin != 0
                        ? spin * Math.toRadians(n("spin", 17)) / q
                        : KinematicRig.clamp(1.1 * off / q, -most, most)
                                * (0.4 + 0.6 * Math.min(1, v / cruise));
        to += 0.22 * (right - left) * (1 + 1.4 * learn.clumsy()) / q;
        double steady = rudder();
        to +=
                (1 - steady)
                        * (0.1 * Math.sin(1.9 * time / q) + 0.07 * Math.sin(3.1 * time / q + 1))
                        / q;
        turn += (to - turn) * (1 - Math.exp(-KinematicRig.lerp(0.9, 1.9, steady) * dt / q));
        if ((bout -= dt) <= 0) {
            glides =
                    !glides
                            && !fast
                            && Math.abs(off) < 0.35
                            && d > 30 * s
                            && v > 0.8 * cruise
                            && haste == 1;
            bout = (glides ? 1.5 + 1.8 * rng.nextDouble() : 3.2 + 3.5 * rng.nextDouble()) * q;
        }
        if (fast || Math.abs(off) > 0.6 || haste < 1) glides = false;
        double near = drifts ? 1 : KinematicRig.clamp((d - stopAt) / (2.2 * v + 4 * s), 0.25, 1),
                edge = n("edge", 5.5) * s,
                usual = n("beat", 0.5) / q;
        double fits =
                Math.max(
                        2.6 * s,
                        (pos.y - belly - Math.max(floor, here) - n("clear", 2) + 1.1 * s) / 0.75);
        amp.to(
                Math.min(
                        time - peeled < 2 * q ? 1e9 : fits,
                        fast
                                ? n("edgeFast", 9) * s * KinematicRig.lerp(0.5, 1, haste)
                                : glides
                                        ? n("edgeGlide", 1.5) * s
                                        : edge * KinematicRig.lerp(0.7, 1, Math.min(near, haste))),
                2.2 / q,
                dt);
        beat.to(
                fast
                        ? n("beatFast", 1.05) / q
                        : glides ? 0.6 * usual : spin != 0 ? 1.15 * usual : usual,
                2.2 / q,
                dt);
        double power = amp.x * beat.x / (edge * usual),
                pulse = 1 + 0.3 * Math.min(1.4, power) * Math.sin(phase[0] + phase[1]);
        double top =
                spin != 0
                        ? 0
                        : cruise
                                * Math.pow(Math.max(0, power * (left + right) / 2), 0.82)
                                * pulse
                                * near
                                * haste
                                * slows(Math.abs(off), d)
                                * learn.speed();
        v += (top - v) * (1 - Math.exp(-(top > v ? 0.9 : haste < 1 ? 1.3 : 0.34) * dt / q));
        double high = high(), y = Double.isNaN(level) ? low : Math.max(low, level);
        y = low > high ? Math.min(low, brim()) : Math.min(y, high);
        rise(KinematicRig.clamp(0.85 * (y - pos.y) / q, -(0.45 * v + 1.5 * s), climb()), 2.4, dt);
        move(
                Math.sin(yaw) * v * Math.cos(pitch.x) * dt,
                Math.cos(yaw) * v * Math.cos(pitch.x) * dt,
                turn * dt);
        pos.y += vy * dt;
        double
                bank =
                        -KinematicRig.clamp(turn / most, -1.2, 1.2)
                                * Math.toRadians(n("bank", 24) * (showy ? 1.5 : 1))
                                * Math.min(1, v / cruise),
                under = pos.y - belly - here - n("clear", 2) - dip(0.75 * amp.x),
                over = surface - pos.y - amp.x + s + (showy ? 5 * s : 0);
        double cap = Math.asin(KinematicRig.clamp(Math.min(under, over) / span, 0.03, 0.75));
        roll.to(KinematicRig.clamp(bank, -cap, cap) + 0.2 * (left - right), 2.2 / q, dt);
        double nose =
                Math.asin(KinematicRig.clamp((pos.y - belly - here - 1) / (24 * s), 0.02, 0.6));
        double much = Math.min(1.6, amp.x / edge), mean = 0.5 * (phase[0] + phase[1]);
        pitch.to(
                KinematicRig.clamp(
                                -0.65
                                        * KinematicRig.clamp(
                                                Math.atan2(vy, Math.max(v, 3.5 * s)), -0.45, 0.45),
                                -nose,
                                nose)
                        - 0.2 * KinematicRig.bump((time - peeled) / (1.6 * q))
                        + Math.toRadians(n("nod", 1.4)) * much * Math.sin(mean + 0.9),
                5 / q,
                dt);
        heave.to(0.3 * s * much * Math.sin(mean - 0.6), 6 / q, dt);
        if (stuck == 0 || left0 < best - 2 * s) {
            best = left0;
            stuck = 1e-6;
        } else if ((stuck += dt) > (tries < 2 ? 9 : 20) * q && route == null && tries < 2) seeks();
        else if (stuck > 20 * q) {
            log.accept(String.format("does not get any nearer than %.0f blocks and gives up", d));
            gaveUp = new Vector3d(goal);
            halt();
        }
    }

    private final Vector3d aim = new Vector3d();
    @Nullable private PathRouter route;
    private List<double[]> via = List.of();
    private int leg, tries;
    private boolean asked, whole;
    private double check;

    private void seeks() {
        double most = brim() - tight(), good = high() - clear();
        route =
                new PathRouter(
                        wide,
                        pos.x,
                        pos.z,
                        goal.x,
                        goal.z,
                        Math.max(6, 8 * s),
                        tries == 0 ? span + 6 * s : span + s,
                        good,
                        most,
                        210);
        tries++;
        stuck = 0;
        via = List.of();
    }

    private void lost() {
        route = null;
        via = List.of();
        leg = tries = 0;
        asked = false;
    }

    private boolean way(double d) {
        if (!asked && d > 25 * s) {
            asked = true;
            PathRouter r =
                    new PathRouter(
                            wide,
                            pos.x,
                            pos.z,
                            goal.x,
                            goal.z,
                            Math.max(6, 8 * s),
                            0.8 * span,
                            0,
                            brim() - tight(),
                            1);
            if (!r.line(pos.x, pos.z, goal.x, goal.z)) seeks();
        }
        if (route != null && route.work(24)) {
            if (!route.whole && tries < 2) seeks();
            else {
                via = route.way;
                whole = route.whole;
                leg = ahead = 0;
                stuck = 0;
                check = 0;
                if (!via.isEmpty())
                    log.accept(
                            whole
                                    ? String.format(
                                            "swims round what lies between, over %d places",
                                            via.size())
                                    : String.format(
                                            "finds no way there, only to %.0f blocks off",
                                            route.misses()));
                route = null;
            }
        }
        if (via.isEmpty()) {
            aim.set(goal);
            return true;
        }
        if ((check -= 1 / 30.0) <= 0) {
            check = 0.3;
            for (int i = leg; i < Math.min(via.size(), leg + 8); i++)
                if (far(i) < far(leg)) leg = i;
            ahead = leg;
            while (ahead + 1 < via.size() && far(ahead) < 26 * s) ahead++;
            PathRouter r =
                    new PathRouter(
                            wide,
                            pos.x,
                            pos.z,
                            goal.x,
                            goal.z,
                            Math.max(6, 8 * s),
                            span + 2 * s,
                            0,
                            brim() - tight(),
                            1);
            for (int i = Math.min(via.size() - 1, ahead + 4); i > ahead; i--)
                if (r.line(pos.x, pos.z, via.get(i)[0], via.get(i)[1])) {
                    ahead = i;
                    break;
                }
        }
        double[] p = via.get(Math.min(ahead, via.size() - 1));
        if (ahead >= via.size() - 1
                && Math.hypot(p[0] - pos.x, p[1] - pos.z) < (whole ? 30 : 9) * s) {
            if (whole) {
                via = List.of();
                aim.set(goal);
                return true;
            }
            log.accept(String.format("is as near as it gets, %.0f blocks off", d));
            halt();
            return false;
        }
        aim.set(p[0], 0, p[1]);
        return true;
    }

    private double far(int i) {
        return Math.hypot(via.get(i)[0] - pos.x, via.get(i)[1] - pos.z);
    }

    private int ahead;

    private double leftOf(double d) {
        if (via.isEmpty()) return d;
        double l = Math.hypot(aim.x - pos.x, aim.z - pos.z);
        for (int i = Math.min(ahead, via.size() - 1); i + 1 < via.size(); i++)
            l += Math.hypot(via.get(i + 1)[0] - via.get(i)[0], via.get(i + 1)[1] - via.get(i)[1]);
        return l;
    }

    private double slows(double off, double d) {
        return off < 0.5
                ? 1
                : KinematicRig.lerp(1, d < 45 * s ? 0.2 : 0.55, Math.min(1, (off - 0.5) / 0.7));
    }

    private double climb() {
        return 0.5 * v + 2.2 * s;
    }

    private double dip(double down) {
        return Math.max(0, down - 1.1 * s);
    }

    public double high() {
        return surface - back - 1.5 * s;
    }

    private double brim() {
        return surface - 0.65 * back;
    }

    public double skims(double deep) {
        return surface - back - Math.max(1.6 * s, deep);
    }

    private double clear() {
        return belly
                + n("clear", 2)
                + dip(0.75 * Math.max(amp.x, (sprint ? 1.4 : 1) * n("edge", 5.5) * s));
    }

    private double tight() {
        return belly + n("clear", 2) + dip(0.75 * 3 * s);
    }

    private double worst(double x, double z, double a, double out) {
        double sn = Math.sin(a), cs = Math.cos(a), h = -1e9;
        for (double[] p : outline) {
            double px = p[0] + p[2] * out, pz = p[1] + p[3] * out;
            h = Math.max(h, chart.floor(x + cs * px + sn * pz, z - sn * px + cs * pz));
        }
        return h;
    }

    private double tops() {
        return Math.max(1.5, 2 * s)
                + (mode == Mode.SETTLE
                                || mode == Mode.LIE
                                || mode == Mode.DRAG
                                || mode == Mode.DYING
                        ? 0.32 * span
                        : 0);
    }

    private int inside(double x, double z, double a) {
        double sn = Math.sin(a), cs = Math.cos(a), most = pos.y - belly + tops();
        int c = 0;
        for (double[] p : outline)
            if (chart.floor(x + cs * p[0] + sn * p[1], z - sn * p[0] + cs * p[1]) > most) c++;
        return c;
    }

    private void move(double dx, double dz, double da) {
        int now = mode == Mode.BEACHED || mode == Mode.FALL ? 99 : inside(pos.x, pos.z, yaw);
        if (now < 99 && inside(pos.x + dx, pos.z + dz, yaw + da) > now) {
            v *= 0.85;
            if (inside(pos.x + dx, pos.z + dz, yaw) <= now) {
                da = 0;
                turn *= 0.5;
            } else if (inside(pos.x, pos.z, yaw + da) <= now) dx = dz = 0;
            else if (inside(pos.x + dx, pos.z, yaw) <= now) {
                dz = 0;
                da = 0;
                turn *= 0.5;
            } else if (inside(pos.x, pos.z + dz, yaw) <= now) {
                dx = 0;
                da = 0;
                turn *= 0.5;
            } else {
                dx = dz = da = 0;
                turn *= 0.5;
            }
        }
        pos.x += dx;
        pos.z += dz;
        yaw = KinematicRig.wrap(yaw + da);
    }

    private void whiskers(double dt) {
        double sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                most = pos.y - belly + tops(),
                px = 0,
                pz = 0,
                near = 2 + 2.5 * s;
        for (int i = 0; i < RIM; i++) {
            double[] p = outline[i];
            double ax = p[0] + p[2] * near, az = p[1] + p[3] * near;
            if (chart.floor(pos.x + cs * ax + sn * az, pos.z - sn * ax + cs * az) <= most) continue;
            px -= cs * p[2] + sn * p[3];
            pz -= -sn * p[2] + cs * p[3];
        }
        double l = Math.hypot(px, pz), a = 1 - Math.exp(-2.5 * dt / q);
        if (l > 1) {
            px /= l;
            pz /= l;
        }
        double w = mode == Mode.SWIM ? 2.2 * s : 0;
        push.x += (px * 2.6 * s + backs.x * w - push.x) * a;
        push.z += (pz * 2.6 * s + backs.z * w - push.z) * a;
        if (Math.abs(push.x) + Math.abs(push.z) > 0.02) move(push.x * dt, push.z * dt, 0);
    }

    private static final int STEPS = 12;
    private final double[] need = new double[STEPS + 1];

    private double ahead(double a, double much, double d, boolean fast, double from) {
        return ahead(a, much, d, fast, from, pos.y);
    }

    private double ahead(double a, double much, double d, boolean fast, double from, double high0) {
        double h = 0.5 * q,
                x = pos.x,
                z = pos.z,
                yw = from,
                tr = from == yaw ? turn : 0,
                w = from == yaw ? v : 0,
                cruise = n("cruise", 7) * q,
                most = Math.toRadians(n(fast ? "turnFast" : "turn", 24)) / q;
        double clear = clear(),
                tight = tight(),
                high = high(),
                brim = brim(),
                up = 0.5 * Math.max(w, 0.5 * cruise) + 2.2 * s;
        java.util.Arrays.fill(need, -1e9);
        int held = worst(x, z, yw, 1 + 0.8 * s) >= TerrainChart.WALL ? inside(x, z, yw) : -1;
        for (int i = 1; i <= STEPS; i++) {
            double off = KinematicRig.wrap(a - yw),
                    to =
                            KinematicRig.clamp(1.1 * off / q, -most, most)
                                    * (0.4 + 0.6 * Math.min(1, w / cruise));
            tr += (to - tr) * (1 - Math.exp(-1.9 * h / q));
            double top =
                    (fast ? n("fastest", 19) * speedScale() : cruise)
                            * much
                            * slows(Math.abs(off), d);
            w += (top - w) * (1 - Math.exp(-(top > w ? 0.9 : much < 1 ? 1.3 : 0.34) * h / q));
            double m = yw + tr * h / 2;
            x += Math.sin(m) * w * h;
            z += Math.cos(m) * w * h;
            yw += tr * h;
            double b = worst(x, z, yw, 1 + 0.8 * s), t = i * h, y = b + tight;
            if (held >= 0) {
                if (b < TerrainChart.WALL) held = -1;
                else if (i <= 6 && inside(x, z, yw) <= held) continue;
            }
            if (b > here + 0.5 && (y > brim || y > high0 + up * Math.max(0, t - 0.4 * q) + s)) {
                if (y <= brim) need[i] = Math.max(Math.min(b + clear, high), y);
                return (i - 1) * h;
            }
            need[i] = Math.max(Math.min(b + clear, high), Math.min(y, brim));
            if (Math.hypot(aim.x - x, aim.z - z) < 3 * s + 0.5 * w * h) break;
        }
        return STEPS * h;
    }

    private double highest() {
        double h = -1e9;
        for (int k = 1; k <= STEPS; k++)
            if (need[k] > high())
                h = Math.max(h, need[k] - 0.7 * climb() * Math.max(0, k * 0.5 * q - 0.7 * q));
        return h;
    }

    private final Vector3d backs = new Vector3d();
    private double least;
    private static final double[] MUCH = {1, 0.5, 0.2};

    private void plan(double want, double d, boolean fast) {
        here = worst(pos.x, pos.z, yaw, 0.5);
        if (here >= TerrainChart.WALL) here = floor;
        double full = STEPS * 0.5 * q, cost = 1e9, free = 0, up = climb();
        if (spin != 0) {
            low = Math.min(high(), here + clear());
            if ((spun += 0.2) > 22 * q) spin = 0;
            return;
        }
        for (int i = 0; i < 17; i++) {
            double off = Math.toRadians((i + 1) / 2 * 22.5) * (i % 2 == 0 ? 1 : -1),
                    a = want + off,
                    base =
                            Math.abs(off)
                                    + 0.35 * Math.abs(KinematicRig.wrap(a - heading))
                                    + 0.1 * Math.abs(KinematicRig.wrap(a - yaw));
            for (int g = 0; g < MUCH.length; g++) {
                double c = base + (g == 0 ? 0 : g == 1 ? 0.35 : 0.9);
                if (c >= cost) break;
                double f = ahead(a, MUCH[g], d, fast, yaw);
                if (f < full) c += 2.5 + 5 * (1 - f / full);
                if (c >= cost) continue;
                cost = c;
                free = f;
                heading = a;
                haste = MUCH[g];
                low = here + clear();
                for (int k = 1; k <= STEPS; k++)
                    low = Math.max(low, need[k] - 0.7 * up * Math.max(0, k * 0.5 * q - 0.7 * q));
                low =
                        Math.min(
                                low,
                                Math.max(
                                        high(),
                                        Math.min(brim(), Math.max(here + tight(), highest()))));
            }
        }
        if (cost > 0.8) {
            double top = Math.max(high(), brim()), was = cost;
            if (pos.y < top - 1.5 * s)
                for (int i = 0; i < 9; i++) {
                    double off = Math.toRadians((i + 1) / 2 * 22.5) * (i % 2 == 0 ? 1 : -1),
                            a = want + off,
                            c = 0.4 + Math.abs(off) + 0.1 * Math.abs(KinematicRig.wrap(a - yaw));
                    if (c >= cost || ahead(a, 0.5, d, false, yaw, top) < full) continue;
                    cost = c;
                    heading = a;
                    low = here + clear();
                    for (int k = 1; k <= STEPS; k++) low = Math.max(low, need[k]);
                    low = Math.min(low, top);
                    haste = 0.5;
                    free = full;
                }
            if (cost < was) {
                haste = Math.abs(low - pos.y) > 4 * s ? 0.25 : 0.5;
                boxed = 0;
                backs.zero();
                return;
            }
        }
        boolean crawls =
                free >= full
                        && haste < 1
                        && v < 1.8 * s
                        && (Math.abs(KinematicRig.wrap(heading - yaw)) > 0.5
                                || haste < 0.3
                                        && pos.y > low - 2 * s
                                        && Math.abs(KinematicRig.wrap(want - yaw)) > 0.5);
        if (free >= full) {
            boxed = 0;
            backs.zero();
            if (!crawls) return;
        } else haste = Math.min(haste, free > 0.6 * full ? 0.5 : free > 0.3 * full ? 0.2 : 0.05);
        if (!crawls
                        && free > 0.35 * full
                        && (v > 1.2 * s || Math.abs(KinematicRig.wrap(heading - yaw)) < 0.5)
                || v > 2.2 * s) {
            backs.zero();
            return;
        }
        double turnTo = Double.NaN;
        cost = 1e9;
        int touches = inside(pos.x, pos.z, yaw);
        for (int dir = -1; dir <= 1; dir += 2)
            for (int i = 1; i <= 12; i++) {
                double a = yaw + dir * i * Math.PI / 12;
                if (inside(pos.x, pos.z, a) > touches) break;
                double c = Math.abs(KinematicRig.wrap(a - want)) + 0.25 * i * Math.PI / 12;
                if (c >= cost) continue;
                if (ahead(a, 0.5, d, false, a) < 0.75 * full) continue;
                cost = c;
                turnTo = a;
                spin = dir;
            }
        if (Double.isNaN(turnTo)) {
            spin = 0;
            if (!crawls) boxed += 0.2;
            least = 1e9;
            for (int i = 0; i < 12; i++)
                for (int far = 1; far <= 2; far++) {
                    double a = i * Math.PI / 6,
                            x = pos.x + Math.sin(a) * 9 * s * far,
                            z = pos.z + Math.cos(a) * 9 * s * far,
                            c = far;
                    if (inside(pos.x + Math.sin(a) * 3 * s, pos.z + Math.cos(a) * 3 * s, yaw)
                            > touches) continue;
                    for (int j = 0; j < RIM; j++)
                        if (chart.floor(
                                        x + Math.sin(j * 2 * Math.PI / RIM) * (span + 3 * s),
                                        z + Math.cos(j * 2 * Math.PI / RIM) * (span + 3 * s))
                                > pos.y - belly + 2 * s) c += 3;
                    if (c < least) {
                        least = c;
                        backs.set(Math.sin(a), 0, Math.cos(a));
                    }
                }
            if (least > 1e8) backs.zero();
        } else {
            backs.zero();
            spinTo = heading = KinematicRig.wrap(turnTo);
            spun = 0;
            boxed = Math.max(0, boxed - 1);
            glides = false;
        }
    }

    private void rise(double to, double how, double dt) {
        vy += (to - vy) * (1 - Math.exp(-how * dt / q));
    }

    public boolean roomy(double x, double z, double high) {
        return roomy(x, z, high, 1);
    }

    public boolean roomy(double x, double z, double high, double wide) {
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, r = span * wide;
            if (chart.floor(x + Math.sin(a) * r, z + Math.cos(a) * r) > high
                    || chart.floor(x + Math.sin(a) * 0.5 * r, z + Math.cos(a) * 0.5 * r) > high)
                return false;
        }
        return chart.floor(x, z) <= high;
    }

    public boolean open(double x, double z, double y) {
        double d = Math.hypot(x - pos.x, z - pos.z),
                a = Math.atan2(x - pos.x, z - pos.z),
                high = y - tight();
        for (double f = 6 * s; f < d; f += 6 * s)
            for (int c = -2; c <= 2; c++)
                if (chart.floor(
                                pos.x + Math.sin(a) * f + Math.cos(a) * c * 0.5 * span,
                                pos.z + Math.cos(a) * f - Math.sin(a) * c * 0.5 * span)
                        > Math.max(high, f < span ? here : -1e9)) return false;
        return true;
    }

    private void settle(double dt) {
        if ((probe -= dt) <= 0) lies();
        double over = pos.y - belly - slopeY,
                near = KinematicRig.clamp(over / (9 * s), 0, 1),
                steep = Math.hypot(slopePitch, slopeRoll),
                arm = 0.8 * span;
        double
                lays =
                        steep < 0.01
                                ? KinematicRig.clamp(1 - over / (2 * s), 0, 1)
                                : KinematicRig.clamp(
                                        1 - Math.asin(KinematicRig.clamp(over / arm, 0, 1)) / steep,
                                        0,
                                        1),
                slow = Math.max(1, q);
        boolean down = lays > 0 && steep > 0.05;
        v += (Math.min(v, 2.5 * s * near) - v) * (1 - Math.exp(-0.7 * dt / q));
        turn *= Math.exp(-1.2 * dt / q);
        rise(
                over > 0.02
                        ? -Math.max(
                                0.2 * s,
                                Math.min(
                                        down ? arm * Math.sin(steep) / (3.6 * slow) : 3.2 * s,
                                        0.6 * over))
                        : 1.2 * -over,
                2,
                dt);
        if (over > 0 && over + vy * dt < 0) vy = -over / dt;
        pos.y += vy * dt;
        move(Math.sin(yaw) * v * dt, Math.cos(yaw) * v * dt, turn * dt);
        double rock = Math.toRadians(5) * near * Math.sin(time * 1.5 / q);
        tiltRoll = leans(tiltRoll, KinematicRig.lerp(rock, slopeRoll, lays), slow, dt);
        tiltPitch =
                leans(
                        tiltPitch,
                        KinematicRig.lerp(0.04 * near * Math.cos(time * 1.1 / q), slopePitch, lays),
                        slow,
                        dt);
        roll.to(tiltRoll, 2.2 / q, dt);
        pitch.to(tiltPitch, 2.2 / q, dt);
        heave.to(0, 3 / q, dt);
        if (mode == Mode.LIE) {
            lain += dt;
            if (!bury && act == null && sunk > 0) sunk = Math.max(0, sunk - 0.5 * dt / q);
            boolean digs = bury && sunk < 1 && soft && lain > 0.8 * q;
            if (digs) {
                if (sunk == 0)
                    sinks =
                            Math.max(
                                    0.8 * s,
                                    n("buryBlocks", 3) * s - Math.max(0, here - slopeY - 0.5));
                sunk = Math.min(1, sunk + dt / (n("burySeconds", 4) * q));
                if ((puff -= dt) <= 0) {
                    puff = 0.16;
                    Strip t = strips.get(rng.nextInt(strips.size()));
                    shows.at("dig", onBottom(tip(t, 0.6 + 0.5 * rng.nextDouble())), q);
                }
            }
            amp.to(
                    (digs ? n("edgeShake", 2) : n("edgeLie", 0.3) * (1 - 0.7 * sunk)) * s,
                    digs ? 5 : 1.2 / q,
                    dt);
            beat.to(digs ? 1.7 / q : 0.22 / q, digs ? 5 : 1.2 / q, dt);
            if (over > 3 * s) mode = Mode.SETTLE;
        } else {
            amp.to(KinematicRig.lerp(0.8, n("edgeGlide", 1.5) * 1.5, near) * s, 1.5 / q, dt);
            beat.to(0.3 / q, 1.5 / q, dt);
            if (Math.abs(over) < 0.15 * s && v < 0.5 * s) {
                mode = Mode.LIE;
                lain = 0;
                soft = water.soft(pos.x, pos.z, floor);
                log.accept("lies on the bottom" + (soft ? "" : ", which is too hard to dig in"));
                shows.at("silt", new Vector3d(pos.x, floor + s, pos.z), 1.4 * q);
            }
        }
    }

    private double tiltRoll, tiltPitch;

    private static double leans(double at, double to, double slow, double dt) {
        double most = (Math.abs(to) < Math.abs(at) ? 0.2 : 0.085) / slow * dt;
        return at + KinematicRig.clamp(to - at, -most, most);
    }

    private Vector3d tip(Strip t, double out) {
        return t.bone.rot
                .transform(new Vector3d(t.side * t.reach * out, 0, t.tipZ))
                .add(t.bone.pos);
    }

    private Vector3d onBottom(Vector3d p) {
        double f = water.floor(p.x, p.z, Math.max(p.y, pos.y) + 2 * s);
        if (!Double.isNaN(f)) p.y = Math.max(p.y, f + 0.7 * s);
        return p;
    }

    private double pours;
    private final double[] tips = new double[2];

    private void signs(double dt) {
        for (Strip t : strips)
            if (t.at == 1 && t.bone.alive() && !Double.isNaN(surface)) {
                Vector3d p = tip(t, 1);
                int i = t.side > 0 ? 0 : 1;
                double h = p.y - surface;
                if (taken > 1 && (h > 0) != (tips[i] > 0)) {
                    tipped++;
                    shows.at("splash", p.set(p.x, surface, p.z), (h > 0 ? 0.8 : 1.2) * q);
                }
                tips[i] = h;
            }
        if ((sign -= dt) > 0) return;
        if (mode == Mode.LIE && sunk > 0.6) {
            double a = rng.nextDouble() * 6.3, r = rng.nextDouble() * 0.6 * span;
            Vector3d p =
                    new Vector3d(pos.x + Math.cos(a) * r, floor + 2 * s, pos.z + Math.sin(a) * r);
            shows.at("bubbles", p, q);
            shows.at("ring", new Vector3d(p.x, surface, p.z), q);
            if (rng.nextDouble() < 0.6)
                shows.at("murk", new Vector3d(p.x, surface + 0.1, p.z), 1.2 * q);
            sign = 1.6 + 2.4 * rng.nextDouble();
        } else if (mode == Mode.SWIM && pos.y - belly - floor < 7 * s && amp.v < 0) {
            Strip t = strips.get(rng.nextInt(strips.size()));
            Vector3d p = tip(t, 0.8);
            if (water.soft(p.x, p.z, chart.floor(p.x, p.z)))
                shows.at("silt", p.set(p.x, chart.floor(p.x, p.z) + 0.5, p.z), 0.8 * q);
            sign = 1 + rng.nextDouble();
        } else sign = 0.5;
    }

    private void lies() {
        probe = 0.35;
        here = worst(pos.x, pos.z, yaw, 0.5);
        if (here >= TerrainChart.WALL) here = floor;
        double r = 12 * s, sy = Math.sin(yaw), cy = Math.cos(yaw), most = 0.3;
        double a = at(sy * r, cy * r),
                b = at(-sy * r, -cy * r),
                l = at(cy * r * 0.8, -sy * r * 0.8),
                m = at(-cy * r * 0.8, sy * r * 0.8);
        slopePitch = -KinematicRig.clamp(Math.atan2(a - b, 2 * r), -most, most);
        slopeRoll = KinematicRig.clamp(Math.atan2(l - m, 1.6 * r), -most, most);
        slopeY =
                Math.max(
                        Math.max(floor, (a + b + l + m) / 4),
                        Math.max(
                                Math.max(Math.max(a, b), Math.max(l, m)) - 3 * s,
                                Math.min(here, floor + 9 * s) - 2.5 * s));
        for (int i = 0; i < strips.size(); i++) {
            Strip t = strips.get(i);
            Vector3d j = t.bone.offset;
            double out = (Math.abs(j.x) + 0.75 * t.reach) * t.side,
                    h = at(cy * out + sy * (j.z + t.tipZ), -sy * out + cy * (j.z + t.tipZ)),
                    own = slopeY + Math.sin(slopeRoll) * out - Math.sin(slopePitch) * j.z;
            drape[i] = KinematicRig.clamp(Math.atan2(h - own, 0.75 * t.reach), -0.28, 0.4);
        }
    }

    private double at(double dx, double dz) {
        double f = water.floor(pos.x + dx, pos.z + dz, pos.y + 3 * s);
        return Double.isNaN(f) ? floor : KinematicRig.clamp(f, floor - 9 * s, floor + 9 * s);
    }

    @Nullable private SeaStrike act;

    private boolean lame() {
        return Math.min(alive(1), alive(-1)) < 0.34;
    }

    public boolean down() {
        return mode == Mode.DRAG || mode == Mode.SPIRAL;
    }

    public boolean stings() {
        return tail.length > 0 && tail[tail.length - 1].alive();
    }

    public double wing(int side) {
        return alive(side);
    }

    private double rudder() {
        if (tail.length == 0) return 1;
        int a = 0;
        for (Bone b : tail) if (b.alive()) a++;
        return (double) a / tail.length;
    }

    public double tailLength() {
        double l = 0;
        for (double x : link) l += x;
        return l;
    }

    private Vector3d tailRoot() {
        return tail[0].parent.rot.transform(tail[0].offset, new Vector3d()).add(tail[0].parent.pos);
    }

    public Vector3d sting() {
        int i = tail.length - 1;
        return tail[i].rot.transform(new Vector3d(0, 0, -link[i])).add(tail[i].pos);
    }

    public Vector3d wingTip(int side) {
        Strip best = null;
        for (Strip t : strips)
            if (t.side == side && t.bone.alive() && (best == null || t.reach > best.reach))
                best = t;
        return best == null ? new Vector3d(root.pos) : tip(best, 1);
    }

    public double beside(Vector3d at) {
        return (at.x - pos.x) * Math.cos(yaw) - (at.z - pos.z) * Math.sin(yaw);
    }

    public double fromTail(Vector3d p) {
        int i = tail.length - 1;
        return along(
                p,
                tail[i].rot.transform(new Vector3d(0, 0, -0.3 * link[i])).add(tail[i].pos),
                sting());
    }

    public double fromWing(int side, Vector3d p) {
        double d = 1e9;
        for (Strip t : strips)
            if (t.side == side && t.bone.alive())
                d = Math.min(d, along(p, tip(t, 0.45), tip(t, 1)) - 1.5 * s);
        return Math.max(0, d);
    }

    public double fromBody(Vector3d p, double wide, double front) {
        Vector3d v = root.rot.transformInverse(new Vector3d(p).sub(root.pos));
        double
                x =
                        Math.max(
                                0,
                                Math.abs(v.x)
                                        - wide
                                                * (v.z > 0
                                                        ? 1 - 0.6 * Math.min(1, v.z / front)
                                                        : 1)),
                z = Math.max(0, Math.max(v.z - front, -v.z - 14 * s)),
                y = Math.max(0, Math.max(v.y - 0.45 * back, -v.y - belly));
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double along(Vector3d p, Vector3d a, Vector3d b) {
        Vector3d d = new Vector3d(b).sub(a);
        double u =
                KinematicRig.clamp(
                        new Vector3d(p).sub(a).dot(d) / Math.max(1e-9, d.lengthSquared()), 0, 1);
        return p.distance(d.mul(u).add(a));
    }

    public void lands(Vector3d at) {
        double f = water.floor(at.x, at.z, at.y + 1);
        if (Double.isNaN(f) || f > at.y + 2 * s || at.y - f > 16 * s || tail.length == 0) return;
        if (tailRoot().distance(at.x, f - 0.8 * s, at.z) < 0.97 * tailLength()) at.y = f - 0.8 * s;
    }

    public boolean reaches(Vector3d at) {
        double f = water.floor(at.x, at.z, at.y + 1.5 * s);
        double wall = water.floor(at.x, at.z, at.y + 5 * s);
        return (!Double.isNaN(f) && at.y < f + 0.2 || !Double.isNaN(wall) && wall > at.y + 0.5)
                && sting().distance(at) < 4 * s;
    }

    public void stirs() {
        for (int i = 0; i < 4; i++) {
            Strip t = strips.get(rng.nextInt(strips.size()));
            if (t.bone.alive()) shows.at("dig", onBottom(tip(t, 0.3 + 0.8 * rng.nextDouble())), q);
        }
        shows.at("bubbles", onBottom(new Vector3d(pos)), 1.3 * q);
    }

    private boolean wet() {
        return !Double.isNaN(surface) && mode != Mode.BEACHED && mode != Mode.FALL;
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (mode == Mode.FALL || mode == Mode.SPIRAL) return "it is " + posture();
        return switch (m.name) {
            case "sting" -> stings() ? null : "the end of its tail is gone";
            case "wingbeat", "rush", "ambush", "buck", "rollover", "rub" ->
                    !wet()
                            ? "it is not in the water"
                            : lame()
                                    ? "it cannot swim any more"
                                    : (m.name.equals("rollover") || m.name.equals("rub"))
                                                    && high() - Math.max(floor, here) < span + 3 * s
                                            ? String.format(
                                                    "it needs %.0f blocks of water for that, here"
                                                            + " are %.0f",
                                                    span + 3 * s + back, surface - floor)
                                            : null;
            case "thrash" ->
                    (mode == Mode.LIE || mode == Mode.DRAG || mode == Mode.BEACHED) && !hidden()
                            ? null
                            : "it only does that when it lies there";
            default -> "it has no such move";
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!ready() || cannot(m) != null) return false;
        double tell = m.hitFrom * q, on = mode == Mode.SWIM ? 0.45 * v * tell : 0;
        Vector3d then = new Vector3d(moves).mul(0.6 * tell).add(at);
        double dx = then.x - pos.x - Math.sin(yaw) * on,
                dz = then.z - pos.z - Math.cos(yaw) * on,
                x = dx * Math.cos(yaw) - dz * Math.sin(yaw),
                z = dx * Math.sin(yaw) + dz * Math.cos(yaw),
                y = then.y - pos.y,
                flat = Math.hypot(x, z),
                d = Math.hypot(at.x - pos.x, at.z - pos.z);
        switch (m.name) {
            case "sting":
                {
                    if (hidden()) return false;
                    double behind = tail[0].offset.z - z,
                            far = Math.sqrt(x * x + behind * behind + y * y),
                            a = Math.atan2(Math.abs(x), behind);
                    return far > 0.46 * tailLength()
                            && far < 0.93 * tailLength()
                            && (a < Math.toRadians(m.angle)
                                    || y > back + 3 * s && a < Math.toRadians(m.angle + 40));
                }
            case "wingbeat":
                return mode == Mode.SWIM
                        && Math.abs(x) > m.near * s
                        && flat < m.far * s
                        && Math.abs(z) < 0.8 * Math.abs(x)
                        && Math.abs(y) < 16 * s
                        && alive(x > 0 ? 1 : -1) > 0.4
                        && Math.max(floor, here) + clear() < pos.y + 3 * s;
            case "rush":
                return mode == Mode.SWIM
                        && d > m.near * s
                        && d < m.far * s
                        && Math.abs(KinematicRig.wrap(Math.atan2(at.x - pos.x, at.z - pos.z) - yaw))
                                < Math.toRadians(m.angle)
                        && Math.abs(at.y - pos.y) < 0.4 * d
                        && inWater(at)
                        && roomy(at.x, at.z, Math.min(high(), at.y + 3 * s) - belly, 0.8)
                        && open(at.x, at.z, KinematicRig.clamp(at.y, pos.y - 6 * s, high()));
            case "ambush":
                return hidden()
                        && lain > 2 * q
                        && d < 0.75 * span
                        && at.y > pos.y
                        && at.y < pos.y + m.far * s
                        && inWater(at);
            case "thrash":
                return d < m.far * s && Math.abs(at.y - pos.y) < 13 * s;
            case "rub":
                {
                    for (int i = 1; i <= 7; i++)
                        for (int c = -1; c <= 1; c++)
                            if (Math.abs(
                                            chart.floor(
                                                            pos.x
                                                                    + Math.sin(yaw) * i * 7 * s
                                                                    + Math.cos(yaw)
                                                                            * c
                                                                            * 0.7
                                                                            * span,
                                                            pos.z
                                                                    + Math.cos(yaw) * i * 7 * s
                                                                    - Math.sin(yaw)
                                                                            * c
                                                                            * 0.7
                                                                            * span)
                                                    - floor)
                                    > 5 * s) return false;
                    return mode == Mode.SWIM;
                }
            case "rollover":
                return mode == Mode.SWIM
                        && roomy(
                                pos.x + Math.sin(yaw) * 14 * s,
                                pos.z + Math.cos(yaw) * 14 * s,
                                floor + 5 * s);
            default:
                return mode == Mode.SWIM;
        }
    }

    private boolean inWater(Vector3d at) {
        return !Double.isNaN(water.surface(at.x, at.z, at.y));
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        bury = false;
        act = new SeaStrike(this, m, at);
        heading = yaw;
        return act;
    }

    private double leant(double to) {
        if (act.with("turns", 0) > 0) return to;
        double most =
                Math.asin(
                        KinematicRig.clamp((pos.y - Math.max(floor, here) - s) / span, 0.06, 0.98));
        return KinematicRig.clamp(to, -most, most);
    }

    private double dips(double to) {
        double most =
                Math.asin(
                        KinematicRig.clamp(
                                (pos.y - belly - Math.max(floor, Math.min(here, pos.y - belly)) + s)
                                        / (24 * s),
                                0.09,
                                0.9));
        return KinematicRig.clamp(to, -most, most);
    }

    private void drive(double dt) {
        if ((headingFor -= dt) <= 0) {
            headingFor = 0.1;
            here = worst(pos.x, pos.z, yaw, 0.5);
            if (here >= TerrainChart.WALL) here = floor;
            low = here;
            haste = 1;
            for (int i = 1; i <= 3; i++) {
                double x = pos.x + Math.sin(yaw) * v * 0.45 * i * q,
                        z = pos.z + Math.cos(yaw) * v * 0.45 * i * q,
                        b = worst(x, z, yaw, 0);
                if (b >= TerrainChart.WALL || b + tight() > brim()) haste = 0;
                else low = Math.max(low, b);
            }
        }
        double want = act.ahead * q * (haste < 0.5 ? 0.15 : 1),
                most = Math.toRadians(act.with("turn", 12)) / q,
                to = 0;
        if (act.is("rush") && !act.locked)
            to =
                    KinematicRig.clamp(
                            1.6
                                    * KinematicRig.wrap(
                                            Math.atan2(act.target.x - pos.x, act.target.z - pos.z)
                                                    - yaw)
                                    / q,
                            -most,
                            most);
        turn += (to - turn) * (1 - Math.exp(-2.5 * dt / q));
        v += (want - v) * (1 - Math.exp(-act.with("pull", want > v ? 2.2 : 1.1) * dt / q));
        double top = brim(),
                y,
                tall =
                        act.is("ambush")
                                ? KinematicRig.clamp(
                                        (act.strike.y - 6 * s - act.y0) / (26 * s), 0.7, 1.6)
                                : 1,
                quick = act.with("climb", 4) * s / q * tall,
                floorLow = low + belly + (act.is("ambush") || act.is("rub") ? 0.5 : n("clear", 2));
        if (act.is("rub")) {
            double u = KinematicRig.clamp(-act.up, 0, 1);
            y = KinematicRig.lerp(Math.max(act.y0, low + span + 2 * s), low + 0.93 * back, u);
        } else if (act.is("rollover")) y = Math.max(high(), low + span + 2 * s);
        else if (act.is("rush"))
            y =
                    Math.max(
                            floorLow,
                            Math.min(top, act.locked ? pos.y + 0.6 * vy : act.target.y + 1.5 * s));
        else y = Math.max(floorLow, Math.min(top, act.y0 + act.up * tall * s));
        rise(
                KinematicRig.clamp(1.6 * (y - pos.y) / q, -quick, quick),
                act.is("ambush") ? 6 : 3,
                dt);
        move(Math.sin(yaw) * v * dt, Math.cos(yaw) * v * dt, turn * dt);
        if (act.is("ambush") && act.t < act.move.hitTo) {
            double x = act.strike.x - pos.x - Math.sin(yaw) * 9 * s,
                    z = act.strike.z - pos.z - Math.cos(yaw) * 9 * s,
                    far = Math.hypot(x, z),
                    go = Math.min(far, act.with("under", 20) * s / q * dt);
            if (far > 0.1) move(x / far * go, z / far * go, 0);
        }
        pos.y += vy * dt;
        if (act.pin != null) {
            Vector3d a = tailRoot().sub(act.pin);
            double far = a.length() - 0.95 * tailLength();
            if (far > 0) {
                a.normalize(-Math.min(far, 9 * s * dt));
                move(a.x, a.z, 0);
                pos.y = Math.max(floorLow, pos.y + a.y);
                v *= Math.exp(-4 * dt);
            }
        }
        amp.to(act.with("edge", 3) * s, 3 / q, dt);
        beat.to(act.with("beat", 0.6) / q, 3 / q, dt);
        roll.to(0, 2.5 / q, dt);
        heave.to(0, 4 / q, dt);
        pitch.to(
                act.is("rub") || act.is("rollover")
                        ? 0
                        : -0.6
                                * KinematicRig.clamp(
                                        Math.atan2(vy, Math.max(Math.abs(v), 5 * s)), -0.7, 0.7),
                4 / q,
                dt);
    }

    private int downTo = 1;

    private void spiral(double dt) {
        if ((probe -= dt) <= 0) lies();
        double over = pos.y - belly - Math.max(floor, slopeY),
                near = KinematicRig.clamp(over / (7 * s), 0, 1),
                both = alive(1) + alive(-1);
        turn +=
                (downTo * Math.toRadians(n("spiralTurn", 46)) / q * (both > 0 ? 1 : 0.3) * near
                                - turn)
                        * (1 - Math.exp(-0.9 * dt / q));
        v += ((both > 0 ? 4 : 1.5) * q * near - v) * (1 - Math.exp(-0.8 * dt / q));
        rise(-Math.min(n("spiralSinks", 3.6) * q, 0.5 * s + 0.9 * Math.max(0, over)), 1.4, dt);
        move(Math.sin(yaw) * v * dt, Math.cos(yaw) * v * dt, turn * dt);
        pos.y += vy * dt;
        double lean =
                Math.min(
                        Math.toRadians(n("spiralLean", 26)),
                        Math.asin(KinematicRig.clamp((over + s) / span, 0.02, 0.9)));
        roll.to(
                KinematicRig.lerp(
                        slopeRoll, -downTo * lean + 0.12 * Math.sin(2.3 * time / q), near),
                2 / q,
                dt);
        pitch.to(
                KinematicRig.lerp(slopePitch, 0.12 + 0.1 * Math.sin(1.7 * time / q), near),
                2 / q,
                dt);
        amp.to(n("edgeFast", 8.5) * 0.9 * s * near + 0.3 * s, 2.5 / q, dt);
        beat.to(n("beatFast", 1.05) * 1.15 / q, 2 / q, dt);
        heave.to(0, 3 / q, dt);
        if ((puff -= dt) <= 0) {
            puff = 0.5;
            shows.at(
                    "bubbles",
                    new Vector3d(
                            pos.x + (rng.nextDouble() - 0.5) * 12 * s,
                            pos.y,
                            pos.z + (rng.nextDouble() - 0.5) * 12 * s),
                    q);
        }
    }

    private int heaves, vain;
    private final Vector3d heaved = new Vector3d();

    private void drag(double dt) {
        if ((probe -= dt) <= 0) lies();
        double takes = n("flopSeconds", 2.1) * 1.15 * q,
                u0 = Math.min(1, flop / takes),
                d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
        if (hasGoal && d < stopAt + 3 * s) halt();
        flop += dt;
        double u = Math.min(1, flop / takes),
                left = alive(1),
                right = alive(-1),
                off =
                        hasGoal
                                ? KinematicRig.wrap(
                                        Math.atan2(goal.x - pos.x, goal.z - pos.z) - yaw)
                                : 0;
        if (u >= 1 && hasGoal && act == null && !learn.stumbling() && (flopWait -= dt) <= 0) {
            vain = heaved.distance(pos) < 0.2 * n("dragBlocks", 7) * s && heaves > 0 ? vain + 1 : 0;
            heaved.set(pos);
            flop = 0;
            u0 = u = 0;
            landed = false;
            boolean rests = ++heaves % 4 == 0;
            flopWait = (rests ? 2.6 + 2.4 * rng.nextDouble() : 0.4 + 0.7 * rng.nextDouble()) * q;
            flopTurn = KinematicRig.clamp(off, -0.55, 0.55) + 0.09 * Math.signum(right - left);
            if (vain >= 2) flopTurn = (vain % 4 < 2 ? 0.6 : -0.6) * (0.7 + 0.5 * rng.nextDouble());
            if (vain > 7) {
                log.accept("does not get any further that way");
                vain = 0;
                halt();
                return;
            }
            for (int i = 0; i < 2; i++) shows.at("dig", onBottom(wingTip(i == 0 ? 1 : -1)), q);
        }
        double go = KinematicRig.ease((u - 0.42) / 0.4) - KinematicRig.ease((u0 - 0.42) / 0.4),
                far =
                        go
                                * n("dragBlocks", 7)
                                * s
                                * (0.4 + 0.6 * Math.min(1, left + right))
                                * Math.max(0.7, learn.speed())
                                * (Math.abs(off) < 0.9 ? 1 : 0.45);
        v = far / dt;
        turn = vy = 0;
        move(Math.sin(yaw) * far, Math.cos(yaw) * far, go * flopTurn);
        pos.y +=
                KinematicRig.clamp(
                        Math.max(floor, slopeY) + belly - pos.y, -5 * s * dt, 5 * s * dt);
        heave.to((0.8 * KinematicRig.bump((u - 0.4) / 0.45)) * s, 10 / q, dt);
        pitch.to(slopePitch - 0.07 * KinematicRig.bump(u / 0.75), 5 / q, dt);
        roll.to(
                slopeRoll + 0.07 * KinematicRig.bump(u / 0.8) * Math.signum(left - right),
                4 / q,
                dt);
        amp.to(0.5 * s, 3 / q, dt);
        beat.to(0.3 / q, 3 / q, dt);
        if (!landed && u > 0.62) {
            landed = true;
            Vector3d p = wingTip(left >= right ? 1 : -1);
            shows.at("silt", onBottom(p), 1.3 * q);
            shows.at("cloud", onBottom(new Vector3d(p).lerp(pos, 0.35)), 1.1 * q);
            shows.at("cloud", onBottom(hips()), 0.9 * q);
        }
    }

    private double died = -1, rolls, rollTo, drop, fell0, flatFor;
    private boolean flatly, edged, landedDead;

    @Override
    public boolean dies() {
        if (!started || mode == Mode.FALL || Double.isNaN(floor)) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        halt();
        bury = showy = false;
        threat = 0;
        died = 0;
        downTo = roll.x >= 0 ? 1 : -1;
        lies();
        double over = pos.y - belly - slopeY;
        flatly = over < 3 * s;
        rolls = roll.x;
        rollTo = 1.35;
        fell0 = over;
        mode = Mode.DYING;
        log.accept(
                flatly
                        ? "dies where it lies"
                        : String.format("dies, %.0f blocks over the bottom", over));
        return true;
    }

    @Override
    public boolean dead() {
        return died > 60 || flatFor > (flatly ? 0.5 : 1.3);
    }

    private double under(double r) {
        double c = Math.cos(r);
        return Math.max(
                0.8 * span * Math.abs(Math.sin(r)), (c > 0 ? belly : 0.93 * back) * Math.abs(c));
    }

    private void dying(double dt) {
        died += dt / q;
        double t = died;
        if ((probe -= dt) <= 0) lies();
        turn *= Math.exp(-0.5 * dt / q);
        if (flatly) {
            v *= Math.exp(-2 * dt);
            turn = 0;
            sunk = Math.max(0, sunk - 0.6 * dt / q);
            pos.y +=
                    KinematicRig.clamp(
                            Math.max(floor, slopeY) + belly - pos.y, -4 * s * dt, 4 * s * dt);
            double shiver = KinematicRig.bump((t - 0.1) / 1.2);
            amp.to((0.3 + 1.3 * shiver) * s, 6 / q, dt);
            beat.to((t < 1.2 ? 3.2 : 0.1) / q, 6 / q, dt);
            drop = 0.62 * (KinematicRig.ease((t - 1.1) / 1.5) - KinematicRig.ease((t - 3.0) / 1.7));
            roll.to(slopeRoll, 3 / q, dt);
            pitch.to(slopePitch - 0.06 * KinematicRig.bump((t - 1.2) / 3), 3 / q, dt);
            heave.to(0.9 * s * KinematicRig.bump((t - 1.1) / 3.4), 4 / q, dt);
            if (!edged && t > 4.3) {
                edged = true;
                clouds(0, 1.2);
            }
            if (t > 5.2) flatFor += dt / q;
            return;
        }
        double shiver = KinematicRig.bump((t - 0.05) / 1.5),
                half = KinematicRig.bump((t - 1.5) / 1.6);
        amp.to((0.35 + 1.5 * shiver + 4.5 * half) * s, 6 / q, dt);
        beat.to((t < 1.5 ? 3 : t < 3.1 ? 0.32 : 0.06) / q, 5 / q, dt);
        double goes = KinematicRig.ease((t - 1.6) / 3),
                sinks = Math.max(2.5 * q, fell0 / 11),
                low = Math.max(floor, slopeY);
        double want = downTo * rollTo,
                room = pos.y - low,
                most = KinematicRig.lerp(0.02, 0.42, goes) / q * dt;
        if (under(rolls) + 0.4 * s >= room && !edged) {
            edged = true;
            clouds(downTo, 1.5);
        }
        double to =
                edged
                        ? KinematicRig.lerp(
                                downTo
                                        * Math.asin(
                                                KinematicRig.clamp(
                                                        (room - belly) / (0.8 * span), 0, 0.98)),
                                slopeRoll,
                                KinematicRig.clamp(1 - (room - belly) / (2 * s), 0, 1))
                        : want;
        rolls += KinematicRig.clamp(to - rolls, -most, most) * (edged ? 1.2 : 1);
        if (!edged) rolls += 0.06 * goes * Math.sin(1.1 * t) * dt / q;
        vy +=
                (-(sinks * goes)
                                        * (edged
                                                ? 1.3
                                                        * (0.35
                                                                + 0.65
                                                                        * KinematicRig.clamp(
                                                                                (room - belly)
                                                                                        / (4 * s),
                                                                                0,
                                                                                1))
                                                : 1)
                                - vy)
                        * (1 - Math.exp(-1.2 * dt / q));
        double least = low + (edged ? belly : under(rolls));
        pos.y = Math.max(least, pos.y + vy * dt);
        if (pos.y <= least + 0.01) vy = Math.max(vy, -0.5 * s);
        v +=
                ((edged ? 0 : 3.2 * q * (1 - 0.5 * goes)) - v)
                        * (1 - Math.exp(-(edged ? 1.6 : 0.35) * dt / q));
        turn += ((edged ? 0 : -downTo * 0.2 * goes / q) - turn) * (1 - Math.exp(-0.8 * dt / q));
        move(Math.sin(yaw) * v * dt, Math.cos(yaw) * v * dt, turn * dt);
        roll.set(rolls + 0.035 * shiver * Math.sin(19 * t));
        pitch.to(edged ? slopePitch : 0.16 * goes + 0.05 * Math.sin(0.9 * t), 1.2 / q, dt);
        heave.to(0, 3 / q, dt);
        drop = goes * (edged ? Math.max(0, drop - 0.35 * dt / q) : 1) * 0.3;
        if ((puff -= dt) <= 0) {
            puff = (t < 3 ? 0.2 : 0.45) * q;
            shows.at(
                    "bubbles",
                    t < 3 || rng.nextBoolean() ? face() : new Vector3d(pos),
                    (t < 3 ? 1.4 : 1) * q);
        }
        if (edged && pos.y - low < belly + 0.5 * s && Math.abs(to - rolls) < 0.06) {
            if (!landedDead) {
                landedDead = true;
                clouds(0, 1.5);
            }
            flatFor += dt / q;
        }
    }

    private void clouds(int side, double size) {
        shows.at("peel", onBottom(side == 0 ? new Vector3d(pos) : wingTip(side)), size * q);
        for (int i = 0; i < RIM; i += 2) {
            double[] o = outline[i];
            if (side != 0 && o[0] * side < 0.3 * span) continue;
            shows.at(
                    "cloud",
                    onBottom(
                            new Vector3d(
                                    pos.x + Math.cos(yaw) * o[0] + Math.sin(yaw) * o[1],
                                    pos.y,
                                    pos.z - Math.sin(yaw) * o[0] + Math.cos(yaw) * o[1])),
                    size * q);
        }
    }

    private void fall(double dt) {
        vy = Math.max(-40 * q, vy - 26 * dt);
        pos.add(Math.sin(yaw) * v * dt, vy * dt, Math.cos(yaw) * v * dt);
        v *= Math.exp(-0.2 * dt);
        turn *= Math.exp(-dt);
        amp.to(s, 2, dt);
        beat.to(0.4 / q, 2, dt);
        roll.to(0, 1.5 / q, dt);
        pitch.to(0.12, 1.5 / q, dt);
        heave.to(0, 3, dt);
        if (pos.y - belly > floor) return;
        pos.y = floor + belly;
        if (vy < -9) onFell.run();
        vy = 0;
        v *= 0.3;
        mode = Mode.BEACHED;
        flop = 99;
        flopWait = 1.4 * q;
        hasShore = false;
        search = 0;
        probe = 0;
        log.accept("lies out of the water");
    }

    private void beached(double dt, boolean wet) {
        seek();
        if ((probe -= dt) <= 0) lies();
        double takes = n("flopSeconds", 2.1) * q, u0 = Math.min(1, flop / takes);
        flop += dt;
        double u = Math.min(1, flop / takes),
                both = (alive(1) + alive(-1)) / 2,
                off =
                        hasShore
                                ? KinematicRig.wrap(
                                        Math.atan2(shore.x - pos.x, shore.z - pos.z) - yaw)
                                : 0;
        if (u >= 1 && (flopWait -= dt) <= 0) {
            flop = 0;
            u0 = u = 0;
            flopWait = (0.25 + 0.6 * rng.nextDouble()) * q * (hasShore ? 1 : 4);
            flopTurn =
                    KinematicRig.clamp(
                            hasShore ? off : 0.5 * (rng.nextDouble() - 0.5), -0.32, 0.32);
            landed = false;
        }
        double go = KinematicRig.ease((u - 0.42) / 0.4) - KinematicRig.ease((u0 - 0.42) / 0.4);
        double far =
                go
                        * n("flopBlocks", 4.2)
                        * s
                        * both
                        * (hasShore && Math.abs(off) < 0.9 ? 1 : 0.25)
                        * (wet ? 1.5 : 1);
        yaw = KinematicRig.wrap(yaw + go * flopTurn * Math.max(0.3, both));
        pos.add(Math.sin(yaw) * far, 0, Math.cos(yaw) * far);
        v = far / dt;
        vy = turn = 0;
        pos.y += KinematicRig.clamp(slopeY + belly - pos.y, -9 * s * dt, 7 * s * dt);
        heave.to(1.3 * s * KinematicRig.bump((u - 0.4) / 0.45), 14 / q, dt);
        pitch.to(slopePitch - 0.1 * KinematicRig.bump(u / 0.75), 6 / q, dt);
        roll.to(slopeRoll, 4 / q, dt);
        amp.to(0.25 * s, 3, dt);
        beat.to(0.3 / q, 3, dt);
        if (!landed && u > 0.62) {
            landed = true;
            onSlapImpact.run();
        }
    }

    private void seek() {
        if (hasShore) {
            if ((int) (time * 30) % 90 != 0 || water(shore.x, shore.z)) return;
            hasShore = false;
            search = 0;
        }
        for (int i = 0; i < 6; i++, search++) {
            int ring = 1 + search / 20, r = (int) (ring * 9 * s);
            if (r > n("seeks", 170)) {
                search = 0;
                return;
            }
            double a = yaw + (search % 20) * Math.PI / 10,
                    x = pos.x + Math.sin(a) * r,
                    z = pos.z + Math.cos(a) * r,
                    dx = Math.sin(a) * 16 * s,
                    dz = Math.cos(a) * 16 * s;
            if (!water(x, z) || !water(x + dx, z + dz)) continue;
            shore.set(
                    water(x + 2 * dx, z + 2 * dz) ? x + 2 * dx : x + dx,
                    0,
                    water(x + 2 * dx, z + 2 * dz) ? z + 2 * dz : z + dz);
            hasShore = true;
            log.accept(String.format("feels water %d blocks away", r));
            return;
        }
    }

    private boolean water(double x, double z) {
        double f = water.floor(x, z, pos.y + 6 * s),
                up = Double.isNaN(f) ? f : water.surface(x, z, f + 0.5);
        return !Double.isNaN(up) && up - f > least() + 2 * s;
    }

    private final double[] gain = {1, 1}, limp = {1, 1};

    private void waves(double dt) {
        double most = Math.toRadians(n("turn", 24)) / q,
                t = KinematicRig.clamp(turn / most, -1, 1),
                slow = n("inner", 0.4);
        for (int i = 0; i < 2; i++) {
            double gap = 1 - alive(i == 0 ? 1 : -1);
            limp[i] =
                    gap == 0 || gap == 1
                            ? 1
                            : 1
                                    - Math.min(0.75, 1.5 * gap)
                                            * (0.5 + 0.5 * Math.sin(phase[i] - 1.2));
        }
        for (int i = 0; i < 2; i++)
            gain[i] +=
                    ((spin == 0 ? 1 : (i == 0) == (spin < 0) ? 1.25 : 0.12) - gain[i])
                            * (1 - Math.exp(-2 * dt / q));
        double a = beat.x * (1 - slow * Math.max(0, t)), b = beat.x * (1 - slow * Math.max(0, -t));
        double pull = 0.12 * beat.x * Math.sin(phase[0] - phase[1]) * (1 - Math.abs(t));
        phase[0] += 2 * Math.PI * (a - pull) * limp[0] * dt;
        phase[1] += 2 * Math.PI * (b + pull) * limp[1] * dt;
    }

    private void pose(double dt) {
        boolean isLion = shape.kind == TitanSpecies.LIONFISH,
                isAngler = shape.kind == TitanSpecies.ANGLER,
                isSeal = shape.kind == TitanSpecies.SEAL;
        boolean fishTail = isLion || isAngler || isSeal;
        double meanPh = 0.5 * (phase[0] + phase[1]);
        double fishSpd = KinematicRig.clamp(v / (5.5 * q) + 0.25, 0.25, 1.4);
        double bodyYawWiggle =
                fishTail && mode == Mode.SWIM
                        ? Math.sin(meanPh * (isSeal ? 1.8 : 1.35))
                                * (isSeal ? 0.11 : 0.055)
                                * fishSpd
                        : 0;
        double sealBank = isSeal && mode == Mode.SWIM ? Math.sin(time * 0.9 / q) * 0.18 : 0;
        double
                r =
                        roll.x
                                + sealBank
                                + learn.roll
                                + reflex.roll
                                + (act == null ? 0 : leant(Math.toRadians(act.roll))),
                p =
                        pitch.x
                                + learn.pitch
                                + reflex.pitch
                                - (act == null ? 0 : dips(Math.toRadians(act.pitch))),
                firm = KinematicRig.lerp(2.5, 26, KinematicRig.ease(taken / 1.6));
        root.rot.rotationYXZ(
                yaw
                        + bodyYawWiggle
                        + learn.yaw
                        + reflex.yaw
                        + (act == null ? 0 : Math.toRadians(act.yaw)),
                p,
                r);
        double hoverBob =
                (isLion || isAngler) && mode == Mode.SWIM ? Math.sin(time * 1.4 / q) * 0.55 * s : 0;
        root.pos
                .set(pos)
                .add(
                        0,
                        heave.x + hoverBob + learn.up + reflex.up - KinematicRig.ease(sunk) * sinks,
                        0);
        double low = pos.y - belly,
                over = Math.cos(r),
                free =
                        Double.isNaN(floor)
                                ? 9 * s
                                : KinematicRig.clamp(
                                        low
                                                - (mode != Mode.SWIM
                                                        ? floor
                                                        : Math.max(floor, Math.min(here, low)))
                                                - (mode == Mode.SWIM ? n("clear", 2) : 0),
                                        0,
                                        12 * s),
                step = 2 * Math.PI * n("wave", 0.17);
        double
                lie =
                        mode == Mode.LIE
                                        || mode == Mode.BEACHED
                                        || mode == Mode.DRAG
                                        || mode == Mode.DYING && flatly
                                ? 1
                                : mode == Mode.SETTLE
                                        ? 1 - KinematicRig.clamp((low - slopeY) / (5 * s), 0, 1)
                                        : 0,
                takes = n("flopSeconds", 2.1) * q;
        draped += (lie - draped) * (1 - Math.exp(-3 * dt / q));
        space += (free - space) * (1 - Math.exp(-4 * dt / q));
        lift +=
                ((mode == Mode.BEACHED || mode == Mode.DRAG ? 1 : 0) - lift)
                        * (1 - Math.exp(-4 * dt / q));
        for (int i = 0; i < strips.size(); i++) {
            Strip t = strips.get(i);
            if (!t.bone.alive()) continue;
            lies[i] += (drape[i] - lies[i]) * (1 - Math.exp(-3 * dt / q));
            if (fishTail) {
                double finPh =
                        time * (isSeal ? 2.4 : 2.1) / q - t.at * 0.5 + (t.side < 0 ? 0.4 : 0);
                if (isLion) {
                    double fanZ = t.side * (0.14 + 0.08 * Math.sin(finPh));
                    double fanY = t.side * (-0.12 + 0.12 * Math.cos(finPh));
                    t.bone.free(0.06 * Math.sin(finPh), fanY, fanZ, firm, dt);
                } else if (isAngler) {
                    double scullY = t.side * (-0.18 + 0.24 * Math.sin(finPh));
                    double scullZ = t.side * (0.06 * Math.cos(finPh));
                    t.bone.free(0.14 * Math.cos(finPh), scullY, scullZ, firm, dt);
                } else {
                    double sweepY =
                            t.side * (-0.42 - 0.12 * fishSpd + 0.18 * Math.sin(finPh * 0.6));
                    double tiltZ = t.side * (-0.18 + 0.10 * Math.cos(finPh * 0.6));
                    t.bone.free(0, sweepY, tiltZ, firm, dt);
                }
                continue;
            }
            double ph = phase[t.side > 0 ? 0 : 1] - t.at * step, grows = 0.82 + 0.12 * t.at;
            double h =
                    amp.x * gain[t.side > 0 ? 0 : 1] / longest * grows * Math.sin(ph)
                            + Math.toRadians(n("dihedral", 3)) * (1 - draped);
            double least =
                    Math.max(-(space + 0.4 * s) / longest - 0.8 * t.side * Math.sin(r), -0.6);
            h =
                    KinematicRig.lerp(h, Math.max(h, least), 1 - draped)
                            + draped * (lies[i] - n("buryTips", 0.07) * sunk);
            if (lift > 0.01) {
                double u = (flop - 0.05 * takes * t.at) / takes;
                if (mode != Mode.BEACHED && mode != Mode.DRAG && i == 0) flop += dt;
                if (u < 1)
                    h +=
                            lift
                                            * Math.toRadians(n("flopDegrees", 27))
                                            * (KinematicRig.ease(u / 0.42)
                                                    - KinematicRig.ease((u - 0.42) / 0.17))
                                    - 0.1 * KinematicRig.bump((u - 0.45) / 0.4);
            }
            if (mode == Mode.DYING)
                h +=
                        flatly
                                ? drop * (1 - 0.1 * t.at)
                                : drop
                                        * over
                                        * (1 + 0.35 * Math.sin(1.3 * died - 0.7 * t.at + t.side));
            if (act != null) {
                double up = act.lifts(t.side, t.at);
                if (up != 0) h = up > 0 ? h + up : Math.max(h + up, Math.min(h, least - 0.12));
            }
            if (over < 0)
                h =
                        Math.min(
                                h,
                                Math.max(
                                        0.02,
                                        (pos.y - Math.max(floor, here) - 2 * s) / longest * 0.8));
            double twist =
                    -n("twist", 0.4)
                            * Math.atan(
                                    amp.x
                                            * gain[t.side > 0 ? 0 : 1]
                                            * grows
                                            * Math.cos(ph)
                                            * step
                                            / t.len)
                            * (1 - 0.8 * draped);
            t.bone.free(twist, 0, t.side * KinematicRig.clamp(h, -0.7, 0.75), firm, dt);
        }
        tail(dt);
    }

    private double aside(int i, double x, double z, double y, double up, double way) {
        double most = Math.toRadians(n("tailBend", 32)),
                want = KinematicRig.clamp(KinematicRig.wrap(way - up), -most, most),
                best = want,
                like = -1e9;
        int all = 2 * (tail.length - i);
        if (frees(i, x, z, y, up + want, most) == all) return up + want;
        most = Math.toRadians(n("tailBendMost", 44));
        for (int k = 0; k < 10; k++) {
            double a = k == 0 ? want : -most + (k - 1) * most / 4,
                    c =
                            frees(i, x, z, y, up + a, most)
                                    - 0.5 * Math.abs(a - want)
                                    - 0.4 * Math.abs(a - bent[i]);
            if (c > like) {
                like = c;
                best = a;
            }
        }
        bent[i] = best;
        return up + best;
    }

    private final double[] bent = new double[8], gave = new double[8];

    private int frees(int i, double x, double z, double y, double a, double most) {
        double ex = x - Math.sin(a) * link[i],
                ez = z - Math.cos(a) * link[i],
                limit = Math.max(y - tailR[i] + 2 * s, evens + 3 * s);
        int here =
                (chart.floor(x + (ex - x) * 0.55, z + (ez - z) * 0.55) > limit ? 0 : 1)
                        + (chart.floor(x + (ex - x) * 1.12, z + (ez - z) * 1.12) > limit ? 0 : 1);
        if (i + 1 == tail.length) return here;
        int best = 0, all = 2 * (tail.length - i - 1);
        for (int k = 0; k < 5 && best < all; k++)
            best =
                    Math.max(
                            best,
                            frees(
                                    i + 1,
                                    ex,
                                    ez,
                                    y,
                                    a
                                            + (k == 0
                                                            ? 0
                                                            : k == 1
                                                                    ? 0.5
                                                                    : k == 2
                                                                            ? -0.5
                                                                            : k == 3 ? 1 : -1)
                                                    * most,
                                    most));
        return here + best;
    }

    private void tail(double dt) {
        Vector3d d = new Vector3d(), rest = new Vector3d();
        Quaterniond in = new Quaterniond();
        if (!Double.isNaN(floor))
            evens = Double.isNaN(evens) ? floor : evens + (floor - evens) * (1 - Math.exp(-4 * dt));
        double under = Double.isNaN(floor) ? -1e9 : evens,
                mean = 0.5 * (phase[0] + phase[1]),
                firm = KinematicRig.lerp(3, 9, KinematicRig.ease(taken / 1.6)) / q;
        boolean gone = mode == Mode.DYING,
                rests =
                        gone && (flatly || edged)
                                || mode == Mode.LIE
                                || mode == Mode.SETTLE
                                || mode == Mode.DRAG,
                dry = mode == Mode.BEACHED || mode == Mode.FALL;
        int last = tail.length - 1;
        raised += (threat - raised) * (1 - Math.exp(-1.6 * dt / q));
        if (last >= 0 && water != null && tail[last].alive()) {
            double f = water.floor(end[last].x, end[last].z, Math.max(pos.y, end[last].y + 1));
            if (!Double.isNaN(f) && f < pos.y + 4 * s)
                tailBed =
                        Double.isNaN(tailBed)
                                ? f
                                : tailBed + (f - tailBed) * (1 - Math.exp(-4 * dt));
        }
        double held = 0;
        if (act != null && last >= 0 && tail[last].alive()) {
            act.curls(tailRoot(), tail[0].parent.rot, link, last + 1);
            held = act.tail;
        }
        for (int i = 0; i <= last; i++) {
            Bone b = tail[i];
            if (!b.alive()) return;
            b.parent.rot.transform(b.offset, b.pos).add(b.parent.pos);
            d.set(end[i]).sub(b.pos);
            double lifts = raised * Math.toRadians(n("threat", 25));
            b.parent.rot.transform(rest.set(0, Math.sin(lifts), -Math.cos(lifts)));
            if (d.lengthSquared() < 1e-6) d.set(rest);
            d.normalize()
                    .lerp(
                            rest,
                            1
                                    - Math.exp(
                                            -(n("tailStiff", 1.1) + 0.5 * (last - i) + 2 * raised)
                                                    * (mode == Mode.LIE ? 0.06 : gone ? 0.12 : 1)
                                                    * dt
                                                    / q));
            double lazy = gone ? 0 : n("tailSways", 0.16) * dt * Math.sin(mean - 1.1 * i) / q;
            d.x += Math.cos(yaw) * lazy;
            d.z -= Math.sin(yaw) * lazy;
            if (rests || dry) d.y -= (dry ? 1.6 : 0.35) * dt;
            d.normalize();
            if (dry) gave[i] = 0;
            else {
                Vector3d p = b.parent.rot.transform(new Vector3d(0, 0, 1));
                double up = Math.atan2(p.x, p.z),
                        was = Math.atan2(-d.x, -d.z),
                        to = aside(i, b.pos.x, b.pos.z, b.pos.y, up, was);
                double more = KinematicRig.wrap(KinematicRig.wrap(to - was) - gave[i]),
                        tall = Math.toRadians(45) / q * dt;
                gave[i] += KinematicRig.clamp(more, -tall, tall);
                to = was + gave[i];
                if (Math.abs(gave[i]) > 1e-6) {
                    double l = Math.hypot(d.x, d.z);
                    d.x = -Math.sin(to) * l;
                    d.z = -Math.cos(to) * l;
                }
            }
            double
                    ground =
                            (Double.isNaN(tailBed)
                                            ? under
                                            : under + (tailBed - under) * (i + 1) / tail.length)
                                    + 0.9 * tailR[i] * (1 - 2 * sunk),
                    least = KinematicRig.clamp((ground - b.pos.y) / link[i], -0.5, 0.5);
            if (d.y < least) {
                double h = Math.hypot(d.x, d.z),
                        k = Math.sqrt(1 - least * least) / Math.max(1e-6, h);
                d.set(d.x * k, least, d.z * k);
            }
            in.set(b.parent.rot).conjugate().transform(d);
            double most = Math.toRadians(n("tailBend", 32)),
                    wide = Math.toRadians(n("tailBendMost", 44));
            double
                    hangs =
                            KinematicRig.clamp(
                                    Math.asin(KinematicRig.clamp(d.y, -1, 1)),
                                    -0.8 * most,
                                    0.8 * most),
                    aside = KinematicRig.clamp(Math.atan2(-d.x, -d.z), -wide, wide);
            boolean fishTail =
                    shape.kind == TitanSpecies.LIONFISH
                            || shape.kind == TitanSpecies.ANGLER
                            || shape.kind == TitanSpecies.SEAL;
            if (fishTail && !gone && !dry) {
                boolean isSeal = shape.kind == TitanSpecies.SEAL;
                double spd = KinematicRig.clamp(v / (5.0 * q) + 0.3, 0.3, 1.45);
                double wavePh = mean * (isSeal ? 1.8 : 1.35) - (i + 1) * 0.85;
                double prop =
                        Math.toRadians(isSeal ? 26 : 20)
                                * spd
                                * (0.75 + 0.25 * i)
                                * Math.sin(wavePh);
                aside = KinematicRig.clamp(aside * 0.45 + prop, -wide, wide);
            }
            if (held > 0)
                b.free(
                        KinematicRig.lerp(hangs, act.tailUp[i], held),
                        KinematicRig.lerp(aside, act.tailSide[i], held),
                        0,
                        KinematicRig.lerp(
                                firm, (act.striking() ? 46 : act.missed > 0.3 ? 8 : 20) / q, held),
                        dt);
            else b.free(hangs, aside, 0, firm, dt);
            b.rot.transform(end[i].set(0, 0, -link[i])).add(b.pos);
        }
    }
}
