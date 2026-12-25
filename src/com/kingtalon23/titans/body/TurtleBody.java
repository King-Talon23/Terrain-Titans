package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.PathRouter;
import com.kingtalon23.titans.behavior.TerrainChart;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.TurtleLife;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.combat.TurtleStrike;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TurtleShape;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class TurtleBody extends TitanBody {
    enum Mode {
        SWIM,
        WALK,
        FALL,
        DYING
    }

    public static final String[] FOUR = {"front_l", "front_r", "rear_l", "rear_r"};

    private final double s, q, hip, keel, line, back, half, wide;
    private final Limb[] leg = new Limb[4];
    private final Vector3d[] rest = new Vector3d[4], mount = new Vector3d[4];
    private final double[] span = new double[4];
    private final Bone[] neck;
    private final Bone jaw, tail;
    private final List<Member> members = new ArrayList<>();
    private final List<Limb> all;
    private final Random rng;
    private final TerrainChart chart;
    private final TortoiseGait gait;
    private final List<Vector3d> tops = new ArrayList<>();
    private final double stretch;

    Mode mode = Mode.SWIM;
    private final Vector3d pos = new Vector3d();
    private double yaw, v, turn, time, taken, sea = Double.NaN, floor = Double.NaN, vy;
    private final Spring pitch = new Spring(),
            roll = new Spring(),
            stand = new Spring(),
            sag = new Spring(),
            up = new Spring(),
            gape = new Spring(),
            lookYaw = new Spring(),
            lookPitch = new Spring(),
            force = new Spring();
    private double phase, glide, kick, uneven = 1;
    public boolean peers;
    public boolean under;
    public boolean lands;
    public boolean lies;
    @Nullable public Vector3d gaveUp;
    private double sunk, breath, breathes = 20;
    @Nullable private double[] way;

    public TurtleBody(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, "head");
        TurtleShape t = (TurtleShape) g;
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 61 + 9);
        TitanShape.V mid = g.joint(g.parts.get(0));
        hip = mid.y() - t.keel();
        keel = t.keel();
        line = t.line();
        half = t.halfLong();
        wide = t.halfWide();
        int top = 0;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet())
            if (e.getValue() != TitanShape.COVER && e.getValue() != TitanShape.HINT)
                top = Math.max(top, TitanShape.ky(e.getKey()) + 1);
        back = top - keel;
        Map<Long, Integer> high = new HashMap<>();
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet())
            if (e.getValue() != TitanShape.COVER
                    && e.getValue() != TitanShape.HINT
                    && TitanShape.kx(e.getKey()) % 5 == 0
                    && TitanShape.kz(e.getKey()) % 5 == 0)
                high.merge(
                        TitanShape.key(TitanShape.kx(e.getKey()), 0, TitanShape.kz(e.getKey())),
                        TitanShape.ky(e.getKey()) + 1,
                        Math::max);
        for (Map.Entry<Long, Integer> e : new java.util.TreeMap<>(high).entrySet())
            if (e.getValue() - keel > line + s)
                tops.add(
                        new Vector3d(
                                TitanShape.kx(e.getKey()) + 0.5 - mid.x(),
                                e.getValue() + 0.3 - mid.y(),
                                TitanShape.kz(e.getKey()) + 0.5 - mid.z()));
        for (int i = 0; i < 4; i++) {
            TitanShape.V[] b = t.bent(FOUR[i]);
            int d = i % 2 == 0 ? 1 : -1;
            Vector3d tip =
                    new Vector3d(b[2].x() - b[1].x(), b[2].y() - b[1].y(), b[2].z() - b[1].z());
            leg[i] =
                    new Limb(
                            bone.apply(FOUR[i] + "_upper"),
                            bone.apply(FOUR[i] + "_lower"),
                            null,
                            tip,
                            0,
                            0,
                            0,
                            (i < 2 ? 5 : 4) * s);
            mount[i] = new Vector3d(leg[i].upper.offset);
            span[i] = leg[i].len;
            double out = i < 2 ? 0.72 : 0.74, a = i < 2 ? 1.36 : 2.25;
            rest[i] =
                    new Vector3d(mount[i])
                            .add(d * Math.sin(a) * out * span[i], 0, Math.cos(a) * out * span[i]);
            members.add(
                    new Member(
                            (d > 0 ? "left" : "right")
                                    + (i < 2 ? " front flipper" : " back flipper"),
                            new Bone[] {leg[i].upper, leg[i].lower},
                            leg[i],
                            d,
                            true,
                            i < 2));
        }
        all = List.of(leg);
        neck = new Bone[] {bone.apply("neck_1"), bone.apply("neck_2"), bone.apply("head")};
        stretch = neck[1].offset.length() + neck[2].offset.length() + 8 * s;
        jaw = bone.apply("jaw");
        tail = bone.apply("tail");
        members.add(new Member("tail", new Bone[] {tail}, null, 0, false, false));
        learn = new CombatLearning(this, seed);
        chart = new TerrainChart(4);
        gait = new TortoiseGait(leg, rest, s, rng);
        phase = rng.nextDouble();
    }

    private double n(String key, double d) {
        return SwimmerBody.number("turtle", key, d);
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        if (!hasGoal || Math.hypot(x - goal.x, z - goal.z) > 4 * s) {
            via = null;
            route = null;
            seeks = 0;
            stuck = 0;
            best = 1e9;
            asked = -9;
        }
        super.makesFor(x, y, z, keep, extra);
    }

    @Override
    public void halt() {
        super.halt();
        via = null;
        route = null;
        stuck = 0;
        best = 1e9;
    }

    @Override
    public void stops() {
        super.stops();
        under = peers = lands = false;
        if (act != null) act.abort();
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
    public void turnsTo(Vector3d a) {
        under = false;
        peers = true;
        hasLook = true;
        look.set(a).add(0, 1.4, 0);
    }

    @Override
    public void eases() {
        peers = false;
    }

    @Override
    public boolean hunts() {
        return true;
    }

    @Override
    public boolean mild() {
        return true;
    }

    @Override
    public String lurking() {
        return "";
    }

    @Override
    public double sees() {
        return n("sees", 320);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new TurtleLife(mind, this, around, seed);
    }

    @Override
    public double follows() {
        return half + 25 * s;
    }

    @Override
    public double followSlack() {
        return 20;
    }

    @Override
    public boolean ready() {
        return started && mode != Mode.FALL && mode != Mode.DYING;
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
        return head.alive()
                ? new Vector3d(head.pos)
                : root.rot.transform(new Vector3d(0, 0, half)).add(root.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 0, -half)).add(root.pos);
    }

    @Override
    public double groundY() {
        return pos.y - hip - keel;
    }

    @Override
    public double low(Vector3d at) {
        return Double.isNaN(floor) ? groundY() : floor;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double effort() {
        return v / (3 * q);
    }

    @Override
    public double climbs() {
        return 12;
    }

    @Override
    public double surface() {
        return mode == Mode.WALK && !wades() ? Double.NaN : sea;
    }

    @Override
    public boolean upright() {
        return mode == Mode.WALK && carrying() >= 3;
    }

    @Override
    public boolean limps() {
        return mode == Mode.WALK && carrying() == 3;
    }

    @Override
    public boolean lying() {
        return mode == Mode.WALK && (lies || lame());
    }

    @Override
    public String posture() {
        return switch (mode) {
            case SWIM ->
                    sunk > 0.5 * s
                            ? under ? moving ? "swimming under water" : "under water" : "coming up"
                            : under
                                    ? "going down"
                                    : lame()
                                            ? "adrift, it cannot swim"
                                            : !moving
                                                    ? "lying at the surface like an island"
                                                    : glide > 0 ? "gliding" : "swimming";
            case WALK ->
                    act != null && act.is("stamp")
                            ? "rearing up"
                            : lame()
                                    ? "stranded on its belly"
                                    : lies && !moving
                                            ? "resting ashore"
                                            : moving
                                                    ? wades() ? "wading" : "walking"
                                                    : wades()
                                                            ? "standing in the shallows"
                                                            : "standing ashore";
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
        double land = pos.y - hip + back - sea;
        return String.format(
                "%s, %.1f blocks/s, %.0f blocks over the ground, %s, tilt %.1f degrees%s",
                posture(),
                v,
                pos.y - hip - bed,
                Double.isNaN(sea)
                        ? "no water here"
                        : String.format(
                                "its land %.0f %s the water",
                                Math.abs(land), land > 0 ? "over" : "under"),
                Math.toDegrees(Math.hypot(pitch.x, roll.x)),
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
        return mode == Mode.WALK ? all : List.of();
    }

    @Override
    public List<Limb> supports() {
        return limbs();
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
                mode == Mode.WALK ? "sinks down on that corner" : "lists to that side");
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
        return 60;
    }

    private int carrying() {
        int c = 0;
        for (Limb l : leg) if (l.alive()) c++;
        return c;
    }

    public boolean lame() {
        return !leg[0].alive() && !leg[1].alive() || carrying() < 2;
    }

    public boolean afloat() {
        return mode == Mode.SWIM && sunk < s;
    }

    public boolean ashore() {
        return mode == Mode.WALK;
    }

    private boolean wades() {
        return !Double.isNaN(sea) && sea > pos.y - hip + 2 * s;
    }

    public double depth(double x, double z) {
        return chart.deep(x, z);
    }

    public double half() {
        return half;
    }

    double draws() {
        return line + n("clear", 2.5) * s;
    }

    public boolean down() {
        return under && sunk > 0.9 * deepest;
    }

    private double deepest;

    @Override
    void tick(double dt, Ground world) {
        if (!started) takeOver();
        if (under && isHomed.getAsBoolean()) {
            under = false;
            log.accept("stays up: somebody lives on its back");
        }
        time += dt;
        taken += dt;
        learn.tick(dt);
        reflex.tick(dt, 1);
        if (water == null) return;
        senses(dt);
        if (Double.isNaN(bed) || held) {
            if (held) {
                v = 0;
                turn = 0;
            }
            pose(dt);
            return;
        }
        double belly = pos.y - hip,
                lift =
                        lame()
                                ? 0
                                : KinematicRig.lerp(
                                        n("stands", 2.2) * s,
                                        0.15 * s,
                                        sag.to(lies && !moving || lame() ? 1 : 0, 0.8 / q, dt)),
                on = bed + lift,
                float0 = sea - line;
        boolean wet = !Double.isNaN(sea);
        double rests = Math.max(on, wet ? float0 : -1e9);
        Mode was = mode;
        if (died >= 0) mode = Mode.DYING;
        else if (belly > rests + (mode == Mode.FALL ? 0.1 : 4) * s) mode = Mode.FALL;
        else if (wet && float0 > bed + n("stands", 2.2) * s + (mode == Mode.WALK ? 0.6 * s : 0))
            mode = Mode.SWIM;
        else mode = Mode.WALK;
        if (mode != was) turns(was);
        if (act != null) {
            if ((mode == Mode.FALL || mode == Mode.DYING) && !act.aborted()) act.abort();
            act.tick(dt);
            if (act.done) {
                if (stamping) {
                    Limb l = leg[act.limb];
                    stamping = false;
                    if (l.alive()) {
                        l.capture();
                        l.loose = true;
                    }
                }
                act = null;
            }
        }
        if (hasGoal) {
            double d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
            moving = moving ? d > stopAt + s : d > stopAt + slack + 2 * s;
            if (!moving && slack == 0) {
                log.accept(String.format("is there, %.1f blocks off", d));
                super.halt();
            }
        }
        switch (mode) {
            case SWIM -> swim(dt, float0);
            case WALK -> walk(dt, on);
            case FALL -> {
                vy = Math.max(-40 * q, vy - 26 * dt);
                v *= Math.exp(-0.3 * dt);
                turn *= Math.exp(-dt);
                pos.y = Math.max(rests + hip, pos.y + vy * dt);
                pitch.to(0, 1 / q, dt);
                roll.to(0, 1 / q, dt);
                if (pos.y - hip <= rests + 0.01) {
                    if (vy < -9) {
                        if (wet && float0 > on) {
                            for (int i = 0; i < 8; i++)
                                shows.at("splash", rim(i * Math.PI / 4, sea), 2.2 * q);
                        } else onFell.run();
                    }
                    vy = 0;
                }
            }
            case DYING -> dying(dt);
        }
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pose(dt);
        sings(dt);
        signs(dt);
    }

    private void takeOver() {
        started = true;
        taken = fromPark ? 4 : 0;
        pos.set(root.pos);
        Vector3d a = root.rot.transform(new Vector3d(0, 0, 1)),
                e = root.rot.getEulerAnglesYXZ(new Vector3d());
        yaw = Math.atan2(a.x, a.z);
        pitch.set(e.x);
        roll.set(e.z);
        v = vy = turn = 0;
        force.set(0.3);
        stand.set(pos.y);
        sag.set(0);
        for (Limb l : leg) {
            l.upper.read();
            l.lower.read();
        }
        for (Bone b : neck) b.read();
        jaw.read();
        tail.read();
        breathes = (12 + 20 * rng.nextDouble()) * q;
        mode = Mode.SWIM;
        bed = Double.NaN;
    }

    private void turns(Mode was) {
        log.accept(
                posture()
                        + String.format(
                                ", %.1f over the ground, %s",
                                pos.y - hip - bed,
                                Double.isNaN(sea)
                                        ? "dry"
                                        : String.format("%.0f blocks of water", sea - bed)));
        if (mode == Mode.WALK) {
            for (Limb l : leg)
                if (l.alive()) {
                    l.upper.follow();
                    l.lower.follow();
                    l.capture();
                    l.loose = true;
                }
            gait.reset();
            under = false;
            stand.x = pos.y;
            stand.v = 0;
            if (was == Mode.SWIM && taken > 3) {
                way = new double[] {pos.x, pos.z, yaw};
                for (int i = 0; i < 5; i++) shows.at("cloud", low0(rim(i * 1.2566, bed)), 1.6 * q);
            }
        } else if (was == Mode.WALK) {
            for (Limb l : leg) {
                l.upper.read();
                l.lower.read();
                l.swinging = false;
            }
            taken = 0.4;
            glide = 0;
        }
        if (mode == Mode.SWIM) sunk = Math.max(0, sea - line - (pos.y - hip));
    }

    private record Spot(double h, double when) {}

    private final Map<Long, Spot> land = new HashMap<>();
    private int looked;

    double land(double x, double z) {
        long cx = (long) Math.floor(x / 3),
                cz = (long) Math.floor(z / 3),
                k = cx << 32 ^ cz & 0xffffffffL;
        Spot c = land.get(k);
        if (c != null && (time - c.when < 12 || looked > 50)) return c.h;
        if (looked > 160) return Double.NaN;
        looked++;
        double h =
                water.floor(
                        cx * 3 + 1.5,
                        cz * 3 + 1.5,
                        Math.max(pos.y, Double.isNaN(sea) ? -1e9 : sea) + 14 * s);
        if (land.size() > 9000) land.clear();
        land.put(k, new Spot(h, time + (cx * 5 + cz * 11 & 3)));
        return h;
    }

    private double bed = Double.NaN, slopePitch, slopeRoll, probe;
    private static final double[] AT = {-0.85, -0.5, 0, 0.5, 0.85};

    private void senses(double dt) {
        looked = 0;
        if ((probe -= dt) > 0 && !Double.isNaN(bed)) return;
        probe = 0.1;
        double up = Double.NaN,
                near = Double.isNaN(sea) ? pos.y + line - hip - 1 : sea - 1.5,
                sy = Math.sin(yaw),
                cy = Math.cos(yaw);
        for (int i = 0; i < 9 && Double.isNaN(up); i++) {
            double a = i * Math.PI / 4, r = i == 0 ? 0 : 0.8 * half;
            up = water.surface(pos.x + Math.sin(a) * r, pos.z + Math.cos(a) * r, near);
            if (Double.isNaN(up) && i == 0) up = water.surface(pos.x, pos.z, pos.y);
        }
        sea = up;
        chart.bars(ban, pos.x, pos.z, half);
        if (!Double.isNaN(sea)) chart.tick(water, sea, 0.1);
        double f = land(pos.x, pos.z);
        if (!Double.isNaN(f)) floor = f;
        double n = 0, h = 0, xx = 0, zz = 0, xh = 0, zh = 0;
        double[][] p = new double[25][];
        for (int i = 0; i < 25; i++) {
            double x = AT[i % 5] * wide * 0.9,
                    z = AT[i / 5] * half * 0.9,
                    r = Math.hypot(x / wide, z / half);
            if (r > 1) continue;
            double g = land(pos.x + cy * x + sy * z, pos.z - sy * x + cy * z);
            if (Double.isNaN(g)) continue;
            g -= 9.6 * s * Math.pow(r, 3.4);
            p[i] = new double[] {x, z, g};
            n++;
            h += g;
            xx += x * x;
            zz += z * z;
        }
        if (n < 5) return;
        h /= n;
        for (double[] a : p)
            if (a != null) {
                xh += a[0] * (a[2] - h);
                zh += a[1] * (a[2] - h);
            }
        double gx = KinematicRig.clamp(xh / Math.max(1, xx), -0.16, 0.16),
                gz = KinematicRig.clamp(zh / Math.max(1, zz), -0.16, 0.16),
                over = 0,
                steep = Math.hypot(gx, gz),
                most = n("slopes", 0.11);
        if (steep > most) {
            gx *= most / steep;
            gz *= most / steep;
        }
        for (double[] a : p) if (a != null) over = Math.max(over, a[2] - h - gx * a[0] - gz * a[1]);
        slopeRoll = Math.atan(gx);
        slopePitch = -Math.atan(gz);
        bed = h + Math.min(over, 5 * s);
    }

    private Vector3d rim(double a, double y) {
        double x = Math.sin(a) * wide, z = Math.cos(a) * half;
        return new Vector3d(
                pos.x + Math.cos(yaw) * x + Math.sin(yaw) * z,
                y,
                pos.z - Math.sin(yaw) * x + Math.cos(yaw) * z);
    }

    private Vector3d low0(Vector3d p) {
        double f = land(p.x, p.z);
        if (!Double.isNaN(f)) p.y = f + 0.6;
        return p;
    }

    private double worst(double x, double z, double a, double more) {
        double h = chart.floor(x, z), sn = Math.sin(a), cs = Math.cos(a);
        for (int i = 0; i < 16; i++) {
            double b = i * Math.PI / 8,
                    px = Math.sin(b) * wide * more,
                    pz = Math.cos(b) * half * more;
            h = Math.max(h, chart.floor(x + cs * px + sn * pz, z - sn * px + cs * pz));
            if (i % 2 == 0)
                h =
                        Math.max(
                                h,
                                chart.floor(
                                        x + 0.5 * (cs * px + sn * pz),
                                        z + 0.5 * (cs * pz - sn * px)));
        }
        return h;
    }

    public boolean roomy(double x, double z) {
        double most = sea - draws() - 1;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, r = half * 1.1;
            if (chart.floor(x + Math.sin(a) * r, z + Math.cos(a) * r) > most
                    || i % 2 == 0
                            && chart.floor(x + Math.sin(a) * 0.5 * r, z + Math.cos(a) * 0.5 * r)
                                    > most) return false;
        }
        return chart.floor(x, z) <= most;
    }

    private final Vector3d aim = new Vector3d();
    @Nullable private PathRouter route;
    @Nullable private List<double[]> via;
    private int leg0, seeks;
    private double stuck, best = 1e9, asked = -9;

    private boolean steers(double d) {
        aim.set(goal);
        if (lands) return true;
        if (route != null) {
            if (!route.work(24)) return true;
            via = route.way;
            leg0 = 0;
            if (!route.whole)
                log.accept(
                        String.format(
                                "finds no way there, only to %.0f blocks off", route.misses()));
            else if (via.size() > 2)
                log.accept(
                        String.format("swims round what lies between, over %d places", via.size()));
            route = null;
        } else if (via == null && time - asked > 3 * q && d > 12 * s) {
            asked = time;
            double most = sea - draws() - 1;
            if (!line(pos.x, pos.z, goal.x, goal.z, most) && seeks++ < 3)
                route =
                        new PathRouter(
                                chart,
                                pos.x,
                                pos.z,
                                goal.x,
                                goal.z,
                                12,
                                half * 1.08,
                                most - 4 * s,
                                most,
                                210);
        }
        if (via == null || via.isEmpty()) return true;
        while (leg0 < via.size() - 1
                && Math.hypot(via.get(leg0)[0] - pos.x, via.get(leg0)[1] - pos.z) < 24 * s) leg0++;
        double[] p = via.get(leg0);
        if (leg0 == via.size() - 1 && Math.hypot(p[0] - pos.x, p[1] - pos.z) < 14 * s) {
            if (d < 20 * s) {
                via = null;
                return true;
            }
            return false;
        }
        aim.set(p[0], 0, p[1]);
        return true;
    }

    private boolean line(double x, double z, double tx, double tz, double most) {
        double d = Math.hypot(tx - x, tz - z),
                sx = (tx - x) / Math.max(1, d),
                sz = (tz - z) / Math.max(1, d);
        for (double f = Math.min(d, 0.6 * half); f <= d + 0.5 * half; f += 10)
            for (int c = -2; c <= 2; c++)
                if (chart.floor(
                                x + sx * f + sz * c * 0.52 * wide,
                                z + sz * f - sx * c * 0.52 * wide)
                        > most) return false;
        return true;
    }

    private double alive(int i) {
        return !leg[i].upper.alive() ? 0 : leg[i].lower.alive() ? 1 : 0.35;
    }

    private void swim(double dt, double float0) {
        double d = Math.hypot(goal.x - pos.x, goal.z - pos.z),
                left = alive(0),
                right = alive(1),
                off = 0,
                cruise = n("cruise", 3) * q,
                want = 0,
                most = Math.toRadians(n(sprint ? "turnFast" : "turn", 4)) / q;
        if (moving && !lame()) {
            if (!steers(d)) {
                log.accept(String.format("is as near as it gets, %.0f blocks off", d));
                gaveUp = new Vector3d(goal);
                halt();
            } else {
                off = KinematicRig.wrap(Math.atan2(aim.x - pos.x, aim.z - pos.z) - yaw);
                want =
                        (sprint ? n("cruiseFast", 5.5) * q : cruise)
                                * KinematicRig.clamp((d - stopAt) / (12 * s), 0.3, 1)
                                * (0.18 + 0.82 * KinematicRig.ease(1.25 - Math.abs(off) / 1.1));
                if (lands) want = Math.min(want, 1.15 * cruise);
                else {
                    double run = v * 7 + 6 * s,
                            high =
                                    worst(
                                            pos.x + Math.sin(yaw) * run,
                                            pos.z + Math.cos(yaw) * run,
                                            yaw,
                                            0.92),
                            here = worst(pos.x, pos.z, yaw, 0.92);
                    if (high > sea - draws() && high > here + 0.5) {
                        want = Math.min(want, 0.12 * cruise);
                        if (Math.abs(off) < 0.2) stuck += dt;
                    }
                }
                if (d < best - 2 * s) {
                    best = d;
                    stuck = 0;
                } else if ((stuck += dt) > n("gives", 60) * q) {
                    log.accept(
                            String.format(
                                    "does not get any nearer than %.0f blocks and gives up", d));
                    gaveUp = new Vector3d(goal);
                    halt();
                }
            }
        }
        double needs = want > 0.1 || Math.abs(off) > 0.1 ? 1 : 0.22;
        if (under && sunk < deepest - s || !under && sunk > 2 * s) needs = Math.max(needs, 0.9);
        force.to(needs, 0.9 / q, dt);
        double period = n("stroke", 4.4) * q * (sprint ? 0.72 : 1) / (0.55 + 0.45 * force.x);
        if (glide > 0) glide -= dt;
        else phase += dt / period;
        if (phase >= 1) {
            phase -= 1;
            uneven = 0.9 + 0.2 * rng.nextDouble();
            if (!sprint && Math.abs(off) < 0.3)
                glide = (v > 0.75 * cruise || needs < 0.5 ? 0.5 + 1.6 * rng.nextDouble() : 0) * q;
        }
        kick = glide > 0 ? 0 : KinematicRig.bump((phase - 0.58) / 0.42);
        double push = lame() ? 0.12 : 0.5 * (left + right),
                top = want * push * (0.82 + 0.42 * kick) * learn.speed();
        v += (top - v) * (1 - Math.exp(-(top > v ? 0.5 : 0.28) * dt / q));
        if (act != null
                && act.ahead > 0
                && !lame()
                && worst(pos.x + Math.sin(yaw) * 8 * s, pos.z + Math.cos(yaw) * 8 * s, yaw, 0.92)
                        <= sea - draws())
            v += (act.ahead * q * push - v) * (1 - Math.exp(-4 * dt / q));
        double to =
                KinematicRig.clamp(0.7 * off / q, -most, most)
                        * (0.5 + 0.25 * (alive(2) + alive(3)));
        double pulls =
                (right - left) * Math.toRadians(n("circles", 5)) / q * (1 - 0.55 * learn.skill());
        if (pulls != 0) to = 0.45 * to + pulls * Math.max(0.4, Math.min(1, v / cruise + 0.3));
        turn += (to - turn) * (1 - Math.exp(-0.6 * dt / q));
        double room =
                Math.max(
                        0,
                        float0
                                - ((under || sunk > s ? Math.max(bed, deepFloor()) : bed)
                                        + n("clear", 2.5) * s));
        deepest = Math.min(back - line + n("under", 16) * s, room);
        if (under && lame()) under = false;
        double aims = under ? deepest : 0,
                rate = n("sinks", 2.6) * q,
                sinks = KinematicRig.clamp(0.45 * (aims - sunk) / q, -rate, rate),
                old = sunk;
        vy += (sinks - vy) * (1 - Math.exp(-0.8 * dt / q));
        sunk = Math.max(0, Math.min(Math.max(room, sunk - 3 * s * dt), sunk + vy * dt));
        if (sunk == 0 && vy < 0) vy = 0;
        double bob = sunk > s ? 0 : n("bob", 0.25) * s * Math.sin(0.55 * time / q) * (1 - sunk / s),
                y = float0 + hip - sunk + bob;
        pos.y += (y - pos.y) * (1 - Math.exp(-(taken < 3 ? 1 : 3) * dt / q));
        double
                tips =
                        KinematicRig.clamp((sunk - old) / dt / Math.max(v, 4 * q), -1, 1)
                                * Math.toRadians(n("dives", 9)),
                list =
                        lame()
                                ? 0
                                : Math.toRadians(2.2) * (left - right) * (1 - 0.6 * learn.skill());
        pitch.to(
                tips
                        + Math.toRadians(0.3) * Math.sin(0.4 * time / q + 1)
                        - Math.toRadians(0.5) * kick * force.x,
                0.9 / q,
                dt);
        roll.to(
                Math.toRadians(0.4) * Math.sin(0.31 * time / q)
                        - KinematicRig.clamp(turn / most, -1, 1) * Math.toRadians(n("leans", 0.8))
                        + list,
                0.9 / q,
                dt);
        stand.x = pos.y;
        stand.v = 0;
    }

    private double deepFloor, deepAt = -9;

    private double deepFloor() {
        if (time - deepAt > 0.5) {
            deepAt = time;
            double a = worst(pos.x, pos.z, yaw, 1),
                    b = worst(pos.x + Math.sin(yaw) * v * 8, pos.z + Math.cos(yaw) * v * 8, yaw, 1);
            deepFloor = a >= TerrainChart.WALL ? bed : b >= TerrainChart.WALL ? a : Math.max(a, b);
        }
        return deepFloor;
    }

    private void walk(double dt, double on) {
        double d = Math.hypot(goal.x - pos.x, goal.z - pos.z),
                off =
                        moving
                                ? KinematicRig.wrap(
                                        Math.atan2(goal.x - pos.x, goal.z - pos.z) - yaw)
                                : 0,
                most = Math.toRadians(n("turnLand", 2.6)) / q,
                step = n("step", 1.15) * q * (carrying() < 4 ? 1.25 : 1);
        boolean can = !lame(), goes = moving && can;
        double want =
                goes
                        ? n("stride", 15)
                                * s
                                / (4 * step)
                                * KinematicRig.clamp((d - stopAt) / (8 * s), 0.35, 1)
                                * KinematicRig.ease(1.2 - Math.abs(off) / 0.9)
                                * learn.speed()
                                * (carrying() < 4 ? 0.6 : 1)
                        : 0;
        if (goes && blocked(dt) || sag.x > 0.3) want = 0;
        double beat = gait.beat(step);
        v += (want * beat - v) * (1 - Math.exp(-1.3 * dt / q));
        double to = goes && sag.x < 0.3 ? KinematicRig.clamp(0.6 * off / q, -most, most) : 0;
        turn += (to - turn) * (1 - Math.exp(-1.2 * dt / q));
        stand.to(on + hip, 1.6 / q, dt);
        pos.y = stand.x;
        gait.feet(
                dt,
                act != null,
                can,
                pos,
                yaw,
                v,
                turn,
                most,
                step,
                hip,
                n("lifts", 4.5),
                (x, z) -> water.floor(x, z, pos.y + 6 * s),
                bed,
                onFootLanded);
        double[] k = gait.lean(dt, q, Math.toRadians(3.2));
        double rocks = Math.toRadians(n("rocks", 2.4));
        roll.to(slopeRoll + rocks * k[0] + (lame() ? 0 : k[2]), 2.4 / q, dt);
        pitch.to(slopePitch - 0.3 * rocks * k[1] + Math.toRadians(0.5) * gait.rock, 2.4 / q, dt);
    }

    private double checks;

    private boolean blocked(double dt) {
        if ((checks -= dt) > 0) return false;
        checks = 0.5;
        String why = null;
        for (int c = -3; c <= 3 && why == null; c++) {
            double last = Double.NaN;
            for (double f = 1.0; f < 1.5 && why == null; f += 0.12) {
                double x0 = c / 3.0 * (wide + 12 * s),
                        z0 = half * f,
                        x = pos.x + Math.cos(yaw) * x0 + Math.sin(yaw) * z0,
                        z = pos.z - Math.sin(yaw) * x0 + Math.cos(yaw) * z0,
                        h = land(x, z);
                if (Double.isNaN(h)) continue;
                if (!open(x, z) && open(pos.x, pos.z)) why = "a place where somebody lives";
                else if (Math.abs(c) < 3
                        && (h - last > 0.12 * half || h > pos.y - hip + (16 + 30 * (f - 1)) * s))
                    why = "a step too high for it";
                last = h;
            }
        }
        if (why == null) return false;
        log.accept("does not go on: " + why + " lies before it");
        gaveUp = new Vector3d(goal);
        halt();
        return true;
    }

    private int turned;
    private double from;
    private boolean looks;
    @Nullable public double[] beach;

    public boolean scouts(double most) {
        if (!looks) {
            looks = true;
            turned = 0;
            from = yaw;
            beach = null;
        }
        if (Double.isNaN(sea)) {
            looks = false;
            return true;
        }
        double a = from + (turned % 2 == 0 ? 1 : -1) * ((turned + 1) / 2) * Math.PI / 14,
                shore = Double.NaN,
                sn = Math.sin(a),
                cs = Math.cos(a);
        for (double r = half; r < most; r += 9) {
            double h = land(pos.x + sn * r, pos.z + cs * r);
            if (Double.isNaN(h)) {
                if (looked > 150) return false;
                break;
            }
            if (h > sea - 1) {
                shore = r;
                break;
            }
        }
        if (!Double.isNaN(shore)) {
            double to = shore + half * n("inland", 0.35);
            int ok = gentle(a, to);
            if (ok == 0) ok = gentle(a, to = shore - 0.1 * half);
            if (ok < 0) return false;
            if (ok > 0 && !open(pos.x + sn * to, pos.z + cs * to)) ok = 0;
            if (ok > 0) {
                beach = new double[] {pos.x + sn * to, pos.z + cs * to};
                looks = false;
                return true;
            }
        }
        if (++turned >= 28) {
            looks = false;
            return true;
        }
        return false;
    }

    private int gentle(double a, double to) {
        double sn = Math.sin(a), cs = Math.cos(a), was = -1e9, end = to + half;
        boolean touches = false;
        for (double f = half; f <= end; f += 8) {
            double mean = 0;
            for (int c = -2; c <= 2; c++) {
                double side = c * 0.5 * (wide + 10 * s),
                        x = pos.x + sn * f + cs * side,
                        z = pos.z + cs * f - sn * side,
                        h = land(x, z);
                if (Double.isNaN(h)) return looked > 150 ? -1 : 0;
                if (h > sea + n("highest", 9) * s) return 0;
                mean += h / 5;
            }
            if (mean > sea - draws()) touches = true;
            if (touches && was > -1e8 && Math.abs(mean - was) > 3.2 * Math.max(1, 0.8 * s))
                return 0;
            if (touches && mean < sea - draws() - 4 * s && f < to) return 0;
            was = mean;
        }
        return 1;
    }

    @Nullable
    public double[] out() {
        if (way != null)
            return new double[] {
                way[0] - Math.sin(way[2]) * half * 1.5, way[1] - Math.cos(way[2]) * half * 1.5
            };
        for (double r = half; r < 260; r += 12)
            for (int i = 0; i < 16; i++) {
                double a = yaw + i * Math.PI / 8,
                        x = pos.x + Math.sin(a) * r,
                        z = pos.z + Math.cos(a) * r,
                        f = water.floor(x, z, pos.y + 6 * s),
                        up = Double.isNaN(f) ? f : water.surface(x, z, f + 0.5);
                if (!Double.isNaN(up) && up - f > draws() + 2 * s)
                    return new double[] {x + Math.sin(a) * half, z + Math.cos(a) * half};
            }
        return null;
    }

    private double died = -1, still;
    private int lean = 1;

    @Override
    public boolean dies() {
        if (!started || mode == Mode.FALL || Double.isNaN(bed)) return false;
        halt();
        under = peers = false;
        died = 0;
        lean = roll.x >= 0 ? 1 : -1;
        floats = mode == Mode.SWIM && n("floatsDead", 1) != 0;
        afloat = pos.y;
        settles = Double.NaN;
        log.accept(
                mode == Mode.SWIM
                        ? String.format("dies, %.0f blocks over the bottom", pos.y - hip - bed)
                        : "dies where it stands");
        return true;
    }

    @Override
    public boolean dead() {
        return floats
                ? died > 19 && Math.abs(roll.x) < 0.01 && Math.abs(pitch.x) < 0.01
                : died > 60 || still > 1.4;
    }

    @Override
    public boolean floatsDead() {
        return floats;
    }

    private boolean floats;
    private double afloat, settles, yaw6;

    private void floating(double dt) {
        died += dt / q;
        double t = died, calm = KinematicRig.ease((t - 6) / 9);
        v *= Math.exp(-0.5 * dt / q);
        turn *= Math.exp(-0.8 * dt / q);
        vy = 0;
        if (t > 6 && Double.isNaN(settles)) {
            settles = Math.round(yaw / (Math.PI / 2)) * (Math.PI / 2);
            yaw6 = yaw;
            turn = 0;
        }
        if (!Double.isNaN(settles)) {
            v = 0;
            yaw =
                    KinematicRig.wrap(
                            yaw6
                                    + KinematicRig.wrap(settles - yaw6)
                                            * KinematicRig.ease((t - 7) / 9));
        }
        double rock = (1 - calm) * Math.sin(t * 0.9);
        pos.y =
                afloat
                        - 0.25 * s * KinematicRig.ease(t / 3) * (1 - calm)
                        + 0.3 * s * rock * KinematicRig.ease(t / 2);
        roll.to(
                t > 18
                        ? 0
                        : lean * Math.toRadians(11) * KinematicRig.ease(t / 3) * (1 - calm)
                                + Math.toRadians(3) * rock,
                0.7 / q,
                dt);
        pitch.to(
                t > 18 ? 0 : Math.toRadians(4) * KinematicRig.ease(t / 2) * (1 - calm),
                0.9 / q,
                dt);
        if (t > 18) {
            roll.x *= Math.exp(-3 * dt);
            pitch.x *= Math.exp(-3 * dt);
        }
        if ((breath -= dt) <= 0 && !Double.isNaN(sea) && t < 8) {
            breath = 0.5;
            shows.at("bubbles", face(), 1.4 * q);
        }
    }

    private void dying(double dt) {
        if (floats) {
            floating(dt);
            return;
        }
        died += dt / q;
        double belly = pos.y - hip, low = bed + 0.1 * s, goes = KinematicRig.ease((died - 1.2) / 4);
        v *= Math.exp(-0.4 * dt / q);
        turn *= Math.exp(-0.5 * dt / q);
        vy += (-n("sinksDead", 3.4) * q * goes - vy) * (1 - Math.exp(-dt / q));
        double near = KinematicRig.clamp((belly - low) / (12 * s), 0, 1);
        pos.y = Math.max(low + hip, pos.y + vy * (0.3 + 0.7 * near) * dt);
        roll.to(KinematicRig.lerp(slopeRoll, lean * Math.toRadians(13), near * goes), 0.7 / q, dt);
        pitch.to(KinematicRig.lerp(slopePitch, Math.toRadians(7), near * goes), 0.7 / q, dt);
        if (belly - low < 0.3 * s && died > 3) {
            if (still == 0)
                for (int i = 0; i < 10; i++) shows.at("cloud", low0(rim(i * 0.6283, bed)), 2 * q);
            still += dt / q;
        }
        if ((breath -= dt) <= 0 && !Double.isNaN(sea)) {
            breath = 0.35;
            shows.at(
                    "bubbles",
                    rng.nextBoolean() ? face() : rim(rng.nextDouble() * 6.28, pos.y),
                    1.6 * q);
        }
    }

    private double reaches;

    private void goesFor(int i, double[] j) {
        Limb l = leg[i];
        int d = i % 2 == 0 ? 1 : -1;
        Vector3d to = new Vector3d(act.target).sub(level(mount[i])),
                plain = new Vector3d(l.a).add(l.b);
        double x = Math.max(0.1, d * (to.x * Math.cos(yaw) - to.z * Math.sin(yaw))),
                z = to.x * Math.sin(yaw) + to.z * Math.cos(yaw);
        if (!act.locked)
            reaches =
                    KinematicRig.clamp(
                            KinematicRig.wrap(
                                    Math.atan2(x, z) - Math.atan2(Math.abs(plain.x), plain.z)),
                            deg(-38),
                            deg(52));
        j[1] += Math.toDegrees(reaches) * KinematicRig.ease(act.t / 1.2);
    }

    private final double[] stood = new double[6];
    private boolean stamping;

    private void stamps(int i, double dt) {
        Limb l = leg[i];
        int d = i % 2 == 0 ? 1 : -1;
        if (!stamping) {
            stamping = true;
            l.upper.read();
            l.lower.read();
            stood[0] = l.upper.pitch.x;
            stood[1] = l.upper.yaw.x;
            stood[2] = l.upper.roll.x;
            stood[3] = l.lower.pitch.x;
            stood[4] = l.lower.yaw.x;
            stood[5] = l.lower.roll.x;
            l.swinging = false;
        }
        double[] j = act.joints;
        goesFor(i, j);
        Vector3d m = root.rot.transform(new Vector3d(mount[i])).add(root.pos), e = tipOf(i);
        double g = water.floor(e.x, e.z, pos.y + 6 * s),
                down =
                        Math.asin(
                                KinematicRig.clamp(
                                        (m.y - 1.2 * s - (Double.isNaN(g) ? bed : g))
                                                / (0.98 * span[i]),
                                        -0.3,
                                        0.8)),
                u = act.arm,
                tilt = d * (roll.x + actRoll);
        double[] to = {
            deg(j[0]),
            d * deg(j[1]),
            d * (deg(j[2]) - down - tilt),
            deg(j[3]),
            d * deg(j[4]),
            d * deg(j[5])
        };
        for (int k = 0; k < 6; k++) to[k] = KinematicRig.lerp(stood[k], to[k], u);
        double w = 22 / q;
        l.upper.free(to[0], to[1], to[2], w, dt);
        l.lower.free(to[3], to[4], to[5], w, dt);
    }

    private final double[] flap = new double[4], folds = new double[4];

    private void pose(double dt) {
        double
                most =
                        mode == Mode.WALK
                                ? Math.toRadians(11)
                                : Double.isNaN(bed)
                                        ? 0.5
                                        : Math.asin(
                                                KinematicRig.clamp(
                                                        (pos.y - hip - bed + 7 * s) / wide,
                                                        0.06,
                                                        0.9)),
                quick = 1 - Math.exp(-16 * dt / q);
        actRoll +=
                (KinematicRig.clamp(act == null ? 0 : deg(act.roll), -most, most) - actRoll)
                        * quick;
        actPitch += ((act == null ? 0 : deg(act.pitch)) - actPitch) * quick;
        actUp += ((act == null ? 0 : act.up) - actUp) * quick;
        if (act == null) stir += ((stirs ? 1 : 0) - stir) * (1 - Math.exp(-0.55 * dt / q));
        lifted.to(rises ? 1 : 0, 0.75 / q, dt);
        double shiver = stir * (mode == Mode.DYING ? 0 : 1);
        root.rot.rotationYXZ(
                yaw + reflex.yaw,
                pitch.x
                        + actPitch
                        + 0.4 * learn.pitch
                        + 0.3 * reflex.pitch
                        + shiver * deg(0.55) * Math.sin(1.4 * time / q),
                roll.x
                        + actRoll
                        + 0.4 * learn.roll
                        + 0.3 * reflex.roll
                        + shiver * deg(0.75) * Math.sin(1.1 * time / q + 0.9));
        root.pos
                .set(pos)
                .add(
                        0,
                        0.4 * learn.up
                                + actUp * s
                                + n("rises", 1.7) * s * lifted.x
                                + shiver * 0.22 * s * Math.sin(1.6 * time / q),
                        0);
        double firm = KinematicRig.lerp(1.4, 9, KinematicRig.ease(taken / 2.5)) / q;
        if (mode == Mode.WALK) {
            for (Limb l : leg)
                if (l.upper.alive()) {
                    if (act != null && act.is("stamp") && leg[act.limb] == l) stamps(act.limb, dt);
                    else if (l.alive()) l.solve(root.rot, 0, dt);
                    else l.upper.free(0.2, 0, (l.upper.offset.x > 0 ? 1 : -1) * -0.15, 2 / q, dt);
                }
        } else flippers(dt, firm);
        neck(dt, firm);
    }

    private static double deg(double d) {
        return Math.toRadians(d);
    }

    private void flippers(double dt, double firm) {
        boolean dead = mode == Mode.DYING;
        double
                th =
                        2
                                * Math.PI
                                * (phase < 0.58
                                        ? 0.5 + 0.5 * KinematicRig.ease(phase / 0.58)
                                        : KinematicRig.lerp(
                                                1, 1.5, KinematicRig.ease((phase - 0.58) / 0.42))),
                f = dead ? 0 : force.x * uneven;
        double most = Math.toRadians(n("turn", 4)) * inertiaScale(),
                t = KinematicRig.clamp(turn / most, -1.2, 1.2);
        for (int i = 0; i < 4; i++) {
            Limb l = leg[i];
            if (!l.upper.alive()) continue;
            int d = i % 2 == 0 ? 1 : -1;
            double lifts, sweep, feather, lifts2, sweep2, feather2;
            Vector3d m = new Vector3d(mount[i]).rotateY(yaw).add(pos),
                    e = new Vector3d(rest[i]).rotateY(yaw).add(pos);
            double g = chart.water == null ? Double.NaN : chart.floor(e.x, e.z),
                    free =
                            Double.isNaN(g)
                                    ? 40 * s
                                    : g >= TerrainChart.WALL ? 0 : m.y - g - 2.5 * s;
            flap[i] +=
                    (Math.toDegrees(Math.asin(KinematicRig.clamp(free / (0.8 * span[i]), 0, 0.7)))
                                    - flap[i])
                            * (1 - Math.exp(-dt / q));
            folds[i] += ((free < 2 * s ? 1 : 0) - folds[i]) * (1 - Math.exp(-0.8 * dt / q));
            if (i < 2) {
                double a = f * (1 - 0.45 * Math.max(0, t * d)),
                        c = Math.cos(th),
                        b = Math.cos(th - 0.5),
                        h = Math.cos(th - 0.9);
                lifts = -9 + 14 * a * c;
                sweep = 6 - 17 * a * b;
                feather = 15 * a * Math.sin(th);
                lifts2 = -4 + 7 * a * h;
                sweep2 = -10 * a * h;
                feather2 = 12 * a * Math.sin(th - 0.4);
                if (sunk > 8 * s) lifts += 5 * a * c;
            } else {
                double a = 0.5 + 0.5 * f, w = 1.1 * time / q + i * 2.4;
                lifts = -8 + 4 * a * Math.sin(w);
                sweep = 4 - 16 * t * d + 5 * a * Math.cos(w);
                feather = 6 * a * Math.cos(w - 0.6);
                lifts2 = -3 + 4 * a * Math.sin(w - 0.7);
                sweep2 = -10 * t * d;
                feather2 = 0;
            }
            if (dead) {
                boolean falls = vy < -0.5;
                lifts = falls ? 16 * KinematicRig.ease(died / 4) - 8 : -8;
                sweep = 12;
                sweep2 = 14;
                lifts2 = falls ? 14 : -6;
                feather = feather2 = 0;
            }
            double hard = firm;
            if (act != null && act.limb == i && act.arm > 0) {
                double u = act.arm;
                double[] j = act.joints;
                goesFor(i, j);
                feather = KinematicRig.lerp(feather, j[0], u);
                sweep = KinematicRig.lerp(sweep, j[1], u);
                lifts = KinematicRig.lerp(lifts, j[2], u);
                feather2 = KinematicRig.lerp(feather2, j[3], u);
                sweep2 = KinematicRig.lerp(sweep2, j[4], u);
                lifts2 = KinematicRig.lerp(lifts2, j[5], u);
                hard = KinematicRig.lerp(firm, 22 / q, u);
            }
            lifts = Math.max(lifts, -flap[i]);
            lifts2 = Math.max(lifts2, -flap[i] - lifts);
            sweep += 40 * folds[i];
            sweep2 += 22 * folds[i];
            if (fold[i] > 0) {
                double k = fold[i];
                lifts = KinematicRig.lerp(lifts, -4, k);
                sweep = KinematicRig.lerp(sweep, 35, k);
                sweep2 = KinematicRig.lerp(sweep2, 30, k);
                feather = KinematicRig.lerp(feather, 0, k);
            }
            l.upper.free(deg(feather), d * deg(sweep), d * deg(lifts), hard, dt);
            if (l.lower.alive())
                l.lower.free(deg(feather2), d * deg(sweep2), d * deg(lifts2), hard, dt);
        }
    }

    private boolean headOut;
    private double tuck;
    private final double[] fold = {1, 1, 1, 1, 1};
    private boolean tucked, fromPark;

    @Override
    public boolean parks() {
        return !isHomed.getAsBoolean()
                && tucked
                && tuck > 0.97
                && java.util.Arrays.stream(fold).allMatch(f -> f > 0.97)
                && Math.abs(
                                KinematicRig.wrap(
                                        Math.round(yaw / (Math.PI / 2)) * (Math.PI / 2) - yaw))
                        < 0.02;
    }

    @Override
    public void released() {
        super.released();
        land.clear();
        chart.forget();
        floor = bed = Double.NaN;
        probe = 0;
    }

    @Override
    public void unparks() {
        fromPark = held = true;
        tuck = 1;
        tucked = true;
        java.util.Arrays.fill(fold, 1);
        folded();
    }

    private Vector3d[] home;

    private boolean tucks() {
        return mode == Mode.SWIM
                && !moving
                && !under
                && sunk < s
                && act == null
                && !peers
                && !lame()
                && taken > 3;
    }

    private void tuckIn(double dt) {
        boolean t = tucks();
        if (t != tucked) {
            tucked = t;
            log.accept(
                    t
                            ? "draws its head and flippers into its shell"
                            : String.format(
                                    "comes out of its shell (moving %b, under %b, sunk %.1f, act"
                                            + " %b, peers %b, stirs %b, rises %b)",
                                    moving, under, sunk, act != null, peers, stirs, rises));
        }
        if (t && tuck > 0.5) {
            double qy = Math.round(yaw / (Math.PI / 2)) * (Math.PI / 2),
                    d = KinematicRig.wrap(qy - yaw);
            yaw += Math.copySign(Math.min(Math.abs(d), n("parkTurn", 0.06) * dt), d);
            turn = 0;
        }
        tuck =
                KinematicRig.clamp(
                        tuck + (t ? 1 / (n("tucks", 3) * q) : -1 / (n("untucks", 8) * q)) * dt,
                        0,
                        1);
        double u = 1 - tuck;
        double[] aim = new double[5];
        if (t) {
            aim[4] = KinematicRig.ease(KinematicRig.clamp(tuck / 0.45, 0, 1));
            for (int i = 0; i < 4; i++)
                aim[i] =
                        KinematicRig.ease(
                                KinematicRig.clamp(
                                        (tuck - (i < 2 ? 0.2 : 0.35) - 0.05 * (i % 2)) / 0.55,
                                        0,
                                        1));
        } else {
            aim[4] =
                    1
                            - 0.18 * KinematicRig.ease(KinematicRig.clamp(u / 0.22, 0, 1))
                            - 0.82 * KinematicRig.ease(KinematicRig.clamp((u - 0.36) / 0.4, 0, 1));
            for (int i = 0; i < 4; i++)
                aim[i] =
                        1
                                - KinematicRig.ease(
                                        KinematicRig.clamp(
                                                (u - (i < 2 ? 0.22 : 0.5) - 0.07 * (i % 2)) / 0.34,
                                                0,
                                                1));
        }
        double most = 1.6 / q * dt;
        for (int i = 0; i < 5; i++) fold[i] += KinematicRig.clamp(aim[i] - fold[i], -most, most);
        folded();
    }

    private void folded() {
        if (home == null) {
            home = new Vector3d[5];
            home[4] = new Vector3d(neck[0].offset);
            for (int i = 0; i < 4; i++) home[i] = new Vector3d(leg[i].upper.offset);
        }
        double back = neck[1].offset.length() + head.offset.length() + n("tuckHead", 8) * s;
        Vector3d f = new Vector3d(home[4].x, 0, home[4].z);
        if (f.lengthSquared() > 1e-6) f.normalize();
        double k = fold[4];
        neck[0].offset.set(home[4]).sub(f.x * back * k, n("tuckDown", 2) * s * k, f.z * back * k);
        for (int i = 0; i < 4; i++) {
            Vector3d o = home[i];
            double ax = Math.abs(o.x), in = Math.max(0.15 * ax, ax - n("tuckLegs", 0.85) * span[i]);
            double kf = fold[i];
            leg[i].upper.offset.set(
                    Math.copySign(KinematicRig.lerp(ax, in, kf), o.x),
                    o.y + 1.5 * s * kf,
                    o.z * (1 - 0.3 * kf));
        }
    }

    private void neck(double dt, double firm) {
        boolean dry = mode == Mode.WALK, dead = mode == Mode.DYING;
        tuckIn(dt);
        if (tuck > 0.5) breathes = Math.max(breathes, 5 * q);
        if (head.alive() && mode == Mode.SWIM && sunk < s && !under) {
            breathes -= dt;
            if (breathes < -5 * q)
                breathes =
                        KinematicRig.lerp(n("breathFrom", 45), n("breathTo", 110), rng.nextDouble())
                                * q;
        }
        boolean air = breathes < 0 && !under;
        double clear = KinematicRig.ease(KinematicRig.clamp((1 - fold[4] - 0.35) / 0.65, 0, 1));
        up.to(
                (dead || under
                                ? 0
                                : peers ? 1 : air ? 0.62 : dry ? lies && !moving ? 0.12 : 0.5 : 0)
                        * clear,
                1.1 / q,
                dt);
        double ly = 0, lp = 0;
        Vector3d at = learn.looksAt();
        if (at == null && hasLook && (peers || dry)) at = look;
        if (at != null && head.alive()) {
            Vector3d o = root.rot.transformInverse(new Vector3d(at).sub(root.pos));
            ly =
                    o.z < 0.2 * half
                            ? Math.copySign(1.5, o.x)
                            : KinematicRig.clamp(
                                    Math.atan2(o.x, Math.max(1, o.z - 0.6 * half)), -1.5, 1.5);
            lp =
                    KinematicRig.clamp(
                            -Math.atan2(
                                    o.y - 10 * s * up.x,
                                    Math.max(6 * s, Math.hypot(o.x, o.z - half))),
                            -0.6,
                            0.7);
        } else if (dry || peers || air) ly = 0.35 * Math.sin(0.23 * time / q);
        else ly = KinematicRig.clamp(turn * q * 4, -0.35, 0.35);
        ly = lookYaw.to(dead ? 0 : ly, 0.8 / q, dt);
        lp = lookPitch.to(dead ? 0 : lp, 0.8 / q, dt);
        double u = up.x,
                sways = deg(1.5) * Math.sin(0.7 * time / q),
                hang = dead ? KinematicRig.ease(died / 3) : 0;
        double
                p1 =
                        KinematicRig.lerp(deg(dry ? 4 : 8), deg(-6), u)
                                + sways * (1 - u)
                                + hang * deg(6),
                p2 = KinematicRig.lerp(deg(dry ? 2 : 4), deg(-38), u) + hang * deg(6);
        double snakes = Math.sin(Math.PI * KinematicRig.clamp(fold[4], 0, 1));
        p1 += deg(5) * snakes;
        double lev = -(p1 + p2) - pitch.x * 0.8;
        double y1 = ly * 0.34,
                y2 = ly * 0.34,
                y3 = ly * 0.3,
                p3 =
                        KinematicRig.lerp(deg(-12), lev, Math.max(u, dry ? 0.8 : 0))
                                + lp * Math.max(u, 0.2)
                                + hang * deg(8)
                                - deg(12) * snakes;
        if (act != null && act.neck > 0) {
            double w = act.neck, a = act.bend[4];
            Vector3d o = root.rot.transformInverse(new Vector3d(act.strike).sub(neck[0].pos));
            double ay = KinematicRig.clamp(Math.atan2(o.x, Math.max(0.1 * s, o.z)), -1.15, 1.15),
                    ap =
                            KinematicRig.clamp(
                                    -Math.atan2(o.y, Math.max(s, Math.hypot(o.x, o.z))),
                                    -0.75,
                                    0.75),
                    side = act.side * deg(act.bend[3]);
            p1 = KinematicRig.lerp(p1, KinematicRig.lerp(deg(act.bend[0]), ap, a), w);
            p2 = KinematicRig.lerp(p2, KinematicRig.lerp(deg(act.bend[1]), 0, a), w);
            p3 = KinematicRig.lerp(p3, KinematicRig.lerp(deg(act.bend[2]), 0, a), w);
            double turned = act.is("snap") ? ay : 0;
            y1 = KinematicRig.lerp(y1, side + 0.8 * turned, w);
            y2 = KinematicRig.lerp(y2, 0.3 * turned, w);
            y3 = KinematicRig.lerp(y3, 0, w);
            firm = KinematicRig.lerp(firm, 20 / q, w);
        }
        if (neck[0].alive()) neck[0].free(p1, y1, 0, firm, dt);
        if (neck[1].alive()) neck[1].free(p2, y2, 0, firm, dt);
        if (head.alive()) head.free(p3, y3, deg(1.2) * Math.sin(0.5 * time / q), firm, dt);
        gape.to(
                deg(
                        dead
                                ? 12
                                : air && breathes < -1.2 * q && breathes > -3.2 * q
                                        ? 15
                                        : 0.8 + 0.8 * Math.sin(0.9 * time / q)),
                3 / q,
                dt);
        if (jaw.alive())
            jaw.free(
                    act != null && act.open > 0 ? Math.max(gape.x, deg(34) * act.open) : gape.x,
                    0,
                    0,
                    firm,
                    dt);
        if (tail.alive())
            tail.free(
                    deg(dry ? 8 : 3) + deg(2) * Math.sin(0.8 * time / q),
                    -KinematicRig.clamp(turn * q * 5, -0.5, 0.5)
                            + deg(7) * Math.sin(0.6 * time / q),
                    0,
                    firm,
                    dt);
        if (!Double.isNaN(sea) && head.alive() && mode == Mode.SWIM && sunk < 2 * s) {
            boolean over = head.pos.y + 3 * s > sea;
            if (over != headOut && taken > 3) {
                headOut = over;
                Vector3d p = head.rot.transform(new Vector3d(0, 0, 8 * s)).add(head.pos);
                shows.at("splash", new Vector3d(p.x, sea, p.z), (over ? 1.2 : 0.9) * q);
                if (over) shows.at("pour", new Vector3d(p.x, sea + 4 * s, p.z), q);
            }
        }
    }

    private Vector3d top() {
        return tops.isEmpty()
                ? new Vector3d(root.pos)
                : root.rot
                        .transform(new Vector3d(tops.get(rng.nextInt(tops.size()))))
                        .add(root.pos);
    }

    private double song = 3;

    private void sings(double dt) {
        boolean out = sunk < s && mode != Mode.DYING && mode != Mode.FALL;
        if (quiet || !out || act != null) {
            song = Math.max(song, 4);
            return;
        }
        if ((song -= dt) > 0) return;
        song = 4 + 9 * rng.nextDouble();
        if (sky == null || !sky.night()) shows.at("birds", top().add(0, 5, 0), 1);
    }

    private double sign;
    private boolean soaked;

    private void signs(double dt) {
        if (Double.isNaN(sea) || mode == Mode.WALK && !wades()) return;
        double land = pos.y - hip + back - sea;
        if (sunk > 2 * s != soaked) {
            soaked = !soaked;
            log.accept(
                    String.format(
                            soaked
                                    ? "the island goes under, its land %.0f over the water now"
                                    : "the island comes up",
                            land));
        }
        if ((sign -= dt) > 0) return;
        boolean goes =
                mode == Mode.SWIM && vy > 0.4 * q && land > -6 * s
                        || mode == Mode.DYING && land > -6 * s;
        sign = (goes ? 0.12 : under ? 0.6 : v > q ? 0.8 : 2.5) * (0.7 + 0.6 * rng.nextDouble());
        if (goes) {
            shows.at(
                    rng.nextInt(3) == 0 ? "splash" : "bubbles",
                    rim(rng.nextDouble() * 6.2832, sea),
                    1.5 * q);
            shows.at("ring", rim(rng.nextDouble() * 6.2832, sea), 1.8 * q);
        } else if (under) {
            if (land > -20 * s) shows.at("bubbles", face(), 1.3 * q);
        } else if (v > 0.5 * q) shows.at("ring", rim((rng.nextDouble() - 0.5) * 1.6, sea), 1.2 * q);
        else if (rng.nextInt(3) == 0) shows.at("ring", rim(rng.nextDouble() * 6.2832, sea), q);
    }

    @Nullable private TurtleStrike act;
    private double actRoll, actPitch, actUp, cuedAt = -9;
    public double stir;
    public boolean stirs, rises, quiet;
    private final Spring lifted = new Spring();

    public double beside(Vector3d at) {
        return (at.x - pos.x) * Math.cos(yaw) - (at.z - pos.z) * Math.sin(yaw);
    }

    public double has(int i) {
        return leg[i].upper.alive() ? 1 : 0;
    }

    public String called(int i) {
        return members.get(i).what();
    }

    public boolean over(Vector3d p) {
        Vector3d o = root.rot.transformInverse(new Vector3d(p).sub(root.pos));
        return Math.hypot(o.x / wide, o.z / half) < 1.04 && o.y > 2 * s;
    }

    private static double along(Vector3d p, Vector3d a, Vector3d b) {
        Vector3d d = new Vector3d(b).sub(a);
        double u =
                KinematicRig.clamp(
                        new Vector3d(p).sub(a).dot(d) / Math.max(1e-9, d.lengthSquared()), 0, 1);
        return p.distance(d.mul(u).add(a));
    }

    private Vector3d level(Vector3d from) {
        return new Vector3d(from).rotateY(yaw).add(pos);
    }

    private double besideFlipper(int i, Vector3d at) {
        Vector3d a = level(mount[i]),
                b = level(new Vector3d(rest[i]).sub(mount[i]).mul(1.25).add(mount[i]));
        a.y = b.y = at.y;
        return along(at, a, b);
    }

    public int flipperFor(Vector3d at) {
        int b = -1;
        double least = 1e9;
        for (int i = 0; i < 4; i++) {
            if (has(i) == 0) continue;
            double d =
                    besideFlipper(i, at) + (i < 2 ? 0 : 6 * s) + (leg[i].lower.alive() ? 0 : 8 * s);
            if (d < least) {
                least = d;
                b = i;
            }
        }
        return b;
    }

    public int footFor(Vector3d at) {
        int b = -1;
        double least = 1e9;
        for (int i = 0; i < 4; i++) {
            if (!leg[i].alive()) continue;
            double d = level(rest[i]).distance(at.x, level(rest[i]).y, at.z) + (i < 2 ? 0 : 5 * s);
            if (d < least) {
                least = d;
                b = i;
            }
        }
        return b;
    }

    public Vector3d tipOf(int i) {
        Limb l = leg[i];
        return l.lower.alive()
                ? l.lower.rot.transform(new Vector3d(l.b)).add(l.lower.pos)
                : l.upper.rot.transform(new Vector3d(l.lower.offset)).add(l.upper.pos);
    }

    public double fromFlipper(int i, Vector3d p) {
        Limb l = leg[i];
        Vector3d e = l.upper.rot.transform(new Vector3d(l.lower.offset)).add(l.upper.pos);
        return Math.max(
                0,
                Math.min(along(p, l.upper.pos, e), l.lower.alive() ? along(p, e, tipOf(i)) : 1e9)
                        - 1.5 * s);
    }

    public double fromNeck(Vector3d p) {
        Vector3d e = head.rot.transform(new Vector3d(0, 0, 8 * s)).add(head.pos);
        return Math.max(
                0, Math.min(along(p, neck[1].pos, head.pos), along(p, head.pos, e)) - 2 * s);
    }

    public double fromShell(Vector3d p) {
        Vector3d o = root.rot.transformInverse(new Vector3d(p).sub(root.pos));
        double r = Math.hypot(o.x / wide, o.z / half),
                out = r <= 1 ? 0 : Math.hypot(o.x, o.z) * (1 - 1 / r);
        return Math.hypot(out, Math.max(0, Math.max(o.y - 10 * s, -o.y - hip)));
    }

    public Vector3d onGround(Vector3d p) {
        double g = water.floor(p.x, p.z, pos.y + 6 * s);
        if (!Double.isNaN(g)) p.y = g;
        return p;
    }

    public void foams(int side) {
        if (!Double.isNaN(sea))
            for (int i = 0; i < 7; i++)
                shows.at("splash", rim(side * (0.6 + 0.33 * i), sea), 2.4 * q);
    }

    private double room() {
        return sea - line - Math.max(bed, deepFloor()) - n("clear", 2.5) * s;
    }

    private double takes() {
        return back - line + 2 * s;
    }

    @Override
    public void atOnce() {
        cuedAt = time;
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (mode == Mode.FALL || mode == Mode.DYING) return "it is " + posture();
        if ((m.name.equals("drown") || m.name.equals("shellroll") || m.name.equals("wallow"))
                && isHomed.getAsBoolean()) return "somebody lives on its back";
        boolean wet = mode == Mode.SWIM;
        return switch (m.name) {
            case "flipper" ->
                    !wet
                            ? "it is ashore; its stamp is for that"
                            : flipperFor(pos) < 0 ? "it has no flipper left" : null;
            case "snap" -> !head.alive() ? "its head is gone" : null;
            case "shellroll" -> !wet ? "it lies on the ground" : null;
            case "drown" ->
                    !wet
                            ? "it is not in the water"
                            : lame()
                                    ? "it cannot swim any more"
                                    : Double.isNaN(bed) || room() < takes()
                                            ? String.format(
                                                    "it needs %.0f blocks of water for that, here"
                                                            + " are %.0f",
                                                    takes() + line + n("clear", 2.5) * s,
                                                    sea - Math.max(bed, deepFloor()))
                                            : null;
            case "stamp" ->
                    wet
                            ? "it is in the water"
                            : lame() || lies || carrying() < 3
                                    ? "it cannot get up on its feet"
                                    : null;
            case "wallow" -> null;
            default -> "it has no such move";
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!ready()
                || act != null
                || Double.isNaN(bed)
                || cannot(m) != null
                || mode == Mode.SWIM && sunk > 2 * s) return false;
        boolean cued = time - cuedAt < 0.5, on = over(at);
        Vector3d then = new Vector3d(moves).mul(0.5 * m.hitFrom * q).add(at);
        switch (m.name) {
            case "flipper":
                return !on
                        && Math.abs(at.y - sea) < 16 * s
                        && besideFlipper(flipperFor(then), then) < m.far * s;
            case "snap":
                {
                    Vector3d o = new Vector3d(then).sub(neck[0].pos);
                    double d = o.length(), a = KinematicRig.wrap(Math.atan2(o.x, o.z) - yaw);
                    return !on
                            && d > 0.35 * stretch
                            && d < stretch + m.far * s
                            && Math.abs(a) < Math.toRadians(m.angle)
                            && Math.abs(o.y) < 0.75 * Math.hypot(o.x, o.z);
                }
            case "shellroll":
                return on || cued || fromShell(at) < 12 * s;
            case "drown":
                return on || cued;
            case "stamp":
                {
                    for (Limb l : leg) if (l.alive() && l.swinging) return false;
                    int i = footFor(then);
                    return !on
                            && i >= 0
                            && level(rest[i]).distance(then.x, level(rest[i]).y, then.z)
                                    < m.far * s;
                }
            default:
                return cued || fromShell(at) < m.far * s;
        }
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        boolean wet = mode == Mode.SWIM;
        return switch (m.name) {
            case "flipper" -> besideFlipper(Math.max(0, flipperFor(at)), at) < 8 * s ? 1.5 : 0.7;
            case "wallow" -> over(at) ? 0.6 : (wet ? flipperFor(at) < 0 : lame()) ? 1.5 : 0.5;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("snap") ? 22 : 16;
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        under = false;
        act = new TurtleStrike(this, m, at, time - cuedAt < 0.5);
        return act;
    }

    @Nullable public Vector3d caller;
    @Nullable public String told;

    @Override
    public String cues() {
        return "wake, swim, circle, float, dive, up, look, breathe, ashore, sea";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        boolean wet = mode == Mode.SWIM;
        switch (what) {
            case "wake":
                if (!wet || sunk > s) return "has to lie at the surface for that";
                halt();
                under = peers = lands = false;
                told = "wake";
                if (by != null) caller = new Vector3d(by);
                return "notices that somebody has landed: its gulls fall silent, then it stirs,"
                        + " rises and looks";
            case "swim":
            case "circle":
                {
                    if (!wet) return "is not in the water; let it go back first (sea)";
                    halt();
                    told = null;
                    under = peers = lies = lands = false;
                    double b = what.equals("circle") ? yaw + 1.2 : yaw,
                            r = what.equals("circle") ? 70 * s : 170;
                    for (int i = 0; i < 24; i++) {
                        double a = b + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12,
                                x = pos.x + Math.sin(a) * r,
                                z = pos.z + Math.cos(a) * r;
                        if (roomy(x, z)) {
                            go(x, Double.NaN, z, 0, 0);
                            return String.format("swims off to %.0f %.0f", x, z);
                        }
                    }
                    return "has no room to swim here";
                }
            case "float":
                halt();
                told = null;
                under = peers = lands = false;
                return wet ? "lies there like an island" : "stands there";
            case "dive":
                if (!wet) return "is not in the water";
                told = null;
                peers = lands = false;
                under = true;
                return String.format(
                        "goes down; there is room for %.0f blocks, its land is out of sight after"
                                + " %.0f",
                        Math.max(0, sea - line - bed - n("clear", 2.5) * s), back - line);
            case "up":
                told = null;
                if (wet && (under || sunk > s)) {
                    under = false;
                    return "comes up";
                }
                lies = false;
                peers = true;
                return "lifts its head";
            case "look":
                told = null;
                if (wet) under = false;
                peers = true;
                if (by != null) {
                    hasLook = true;
                    look.set(by);
                }
                return "lifts its head and looks at you";
            case "breathe":
                if (!wet || sunk > s) return "is not at the surface";
                breathes = -0.01;
                return "comes up with its head for a breath";
            case "ashore":
                if (!wet) return "is ashore already";
                halt();
                under = peers = false;
                told = "ashore";
                looks = false;
                return "looks for a beach to come ashore on";
            case "sea":
                if (wet) return "is in the water already";
                halt();
                lies = false;
                told = "sea";
                return "goes back to the water";
            default:
                return null;
        }
    }

    public boolean obeys() {
        if (told == null) return false;
        if (told.equals("ashore")) {
            if (!scouts(n("scouts", 300))) return true;
            told = null;
            if (beach == null) {
                log.accept("finds no beach here that is wide and gentle enough");
                return false;
            }
            lands = true;
            go(beach[0], Double.NaN, beach[1], 0, 0);
            log.accept(String.format("comes ashore at %.0f %.0f", beach[0], beach[1]));
        } else {
            told = null;
            double[] o = out();
            if (o == null) {
                log.accept("knows no water near here");
                return false;
            }
            lies = false;
            lands = true;
            go(o[0], Double.NaN, o[1], 0, 0);
            log.accept(String.format("goes back to the water at %.0f %.0f", o[0], o[1]));
        }
        return true;
    }
}
