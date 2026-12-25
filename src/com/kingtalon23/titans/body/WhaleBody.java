package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.DuneLife;
import com.kingtalon23.titans.behavior.PathRouter;
import com.kingtalon23.titans.behavior.TerrainChart;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.WhaleLife;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.DuneStrike;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.WhaleShape;
import com.kingtalon23.titans.wake.DuneWake;
import com.kingtalon23.titans.world.DesertDunesAdapter;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class WhaleBody extends TitanBody {
    private final double s, q, hip, line, wide, front, tail, middle, half, rise;
    private final Bone[] fore, aft;
    private final double[] foreGap, aftGap;
    private final Bone jaw, finL, finR;
    private final double[] finRest = new double[6];
    private final Vector3d vent, nose;
    private final List<Member> members = new ArrayList<>();
    private final Random rng;
    private final TerrainChart chart;

    private final Vector3d pos = new Vector3d();
    private double yaw, v, turn, time, sea = Double.NaN, vy, sunk, phase;
    private final Spring pitch = new Spring(),
            roll = new Spring(),
            fluke = new Spring(),
            gape = new Spring();
    private final Spring[] yawAt, nodAt;
    public boolean under;
    public boolean quiet;
    @Nullable public Vector3d gaveUp;
    @Nullable public String told;
    private double breach = -1, breachBase, flukeUp = -1, blows = -1, song = -1, deepest, lean = 1;

    public interface Sand {
        void head(double x, double z, double yaw, double near, boolean on);

        int dig(double[] req);

        default void bed(double[] req) {}

        default void unbed() {}

        default void slabs(double[] req) {}

        default void seen(double x, double z, double reach) {}
    }

    public final boolean sand, ice, airs;
    private final String nums;
    @Nullable public Sand sandy;
    @Nullable private final DesertDunesAdapter.Flat flat;
    @Nullable DuneStrike act;
    private double[][] outline = new double[0][];
    private int lie, digs;
    @Nullable private double[] lieAsk;
    @Nullable public String lieNo;
    private boolean stranded, lowSand;
    private double spread = 1e9, hideRoom;

    public WhaleBody(TitanShape g, Function<String, Bone> bone, long seed) {
        super(g, bone, "head");
        WhaleShape w = (WhaleShape) g;
        s = scale;
        q = Math.sqrt(s);
        rng = new Random(seed * 71 + 13);
        sand = g.kind.sands();
        ice = g.kind.ices();
        airs = g.kind == TitanSpecies.SKYWHALE;
        nums = g.kind.id();
        TitanShape.V mid = g.joint(g.parts.get(0));
        hip = mid.y() - w.keel();
        line = w.line();
        wide = w.broad();
        front = w.front() - mid.z();
        tail = w.tailEnd() - mid.z();
        middle = (front + tail) / 2;
        half = (front - tail) / 2;
        rise = w.landHigh();
        fore = new Bone[] {bone.apply("back_1"), bone.apply("head")};
        aft =
                new Bone[] {
                    bone.apply("back_3"),
                    bone.apply("back_4"),
                    bone.apply("stock"),
                    bone.apply("fluke")
                };
        foreGap = new double[fore.length];
        aftGap = new double[aft.length];
        for (int i = 0; i < fore.length; i++) foreGap[i] = Math.abs(fore[i].offset.z);
        for (int i = 0; i < aft.length; i++) aftGap[i] = Math.abs(aft[i].offset.z);
        yawAt = new Spring[fore.length + aft.length];
        nodAt = new Spring[yawAt.length];
        for (int i = 0; i < yawAt.length; i++) {
            yawAt[i] = new Spring();
            nodAt[i] = new Spring();
        }
        jaw = bone.apply("jaw");
        finL = bone.apply("flipper_l");
        finR = bone.apply("flipper_r");
        TitanShape.Part b1 = null;
        for (TitanShape.Part p : g.parts) if (p.name.equals("back_1")) b1 = p;
        TitanShape.V j = g.joint(b1), t = w.blowhole();
        vent = new Vector3d(t.x() - j.x(), t.y() - j.y(), t.z() - j.z());
        TitanShape.Part hp = null;
        for (TitanShape.Part p : g.parts) if (p.name.equals("head")) hp = p;
        TitanShape.V hj = g.joint(hp);
        nose = new Vector3d(0, w.afloat() - hj.y(), w.front() - 6 * s - hj.z());
        ventA = t.z() - mid.z();
        ventL = t.x() - mid.x();
        members.add(new Member("left flipper", new Bone[] {finL}, null, 1, false, false));
        members.add(new Member("right flipper", new Bone[] {finR}, null, -1, false, false));
        members.add(new Member("fluke", new Bone[] {aft[3]}, null, 0, false, false));
        members.add(new Member("jaw", new Bone[] {jaw}, null, 0, false, false));
        learn = new CombatLearning(this, seed);
        chart = new TerrainChart(8);
        phase = rng.nextDouble();
        flat =
                sand
                        ? new DesertDunesAdapter.Flat(
                                new TitanBody.Water() {
                                    @Override
                                    public double floor(double x, double z, double near) {
                                        return water == null ? Double.NaN : water.floor(x, z, near);
                                    }

                                    @Override
                                    public double surface(double x, double z, double near) {
                                        return water == null
                                                ? Double.NaN
                                                : water.surface(x, z, near);
                                    }

                                    @Override
                                    public boolean soft(double x, double z, double y) {
                                        return true;
                                    }
                                })
                        : null;
        if (sand) {
            double[][] o = w.outline(24);
            outline = new double[o.length][];
            for (int i = 0; i < o.length; i++)
                outline[i] = new double[] {o[i][0] - mid.z(), o[i][1]};
        }
    }

    private double n(String key, double d) {
        return SwimmerBody.number(nums, key, d);
    }

    private double hide() {
        return n("hide", 3);
    }

    private double buried() {
        return rise + hide();
    }

    private double level() {
        return sand ? DesertDunesAdapter.Flat.LEVEL : sea;
    }

    private static double deg(double d) {
        return Math.toRadians(d);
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
    public void stops() {
        super.stops();
        under = false;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double nearly() {
        return 40 * s;
    }

    @Override
    public void turnsTo(Vector3d a) {
        hasLook = true;
        look.set(a);
    }

    @Override
    public boolean mild() {
        return true;
    }

    @Override
    public boolean fights() {
        return sand;
    }

    @Override
    public boolean hunts() {
        return sand;
    }

    @Override
    public String lurking() {
        return "";
    }

    @Override
    public double sees() {
        return n("sees", 300);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return sand
                ? new DuneLife(mind, this, around, seed)
                : new WhaleLife(mind, this, around, seed);
    }

    @Override
    public double follows() {
        return half + 30 * s;
    }

    @Override
    public double followSlack() {
        return 30;
    }

    @Override
    public boolean ready() {
        return started && died < 0;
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
        return along(middle, 0, pos.y);
    }

    @Override
    public Vector3d face() {
        return head.alive() ? new Vector3d(head.pos) : along(front - 20 * s, 0, pos.y);
    }

    @Override
    public Vector3d hips() {
        return new Vector3d(aft[2].pos);
    }

    @Override
    public double groundY() {
        return pos.y - hip;
    }

    @Override
    public double low(Vector3d at) {
        return Double.isNaN(bed) ? groundY() : bed;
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
        return 0;
    }

    @Override
    public double surface() {
        return sea;
    }

    @Override
    public String posture() {
        String p = posture0();
        return ice ? icy(p) : p;
    }

    public static String icy(String p) {
        return p == null
                ? null
                : p.replaceAll("\\bdunes\\b", "ice ridges")
                        .replaceAll("\\bdune\\b", "ice ridge")
                        .replaceAll("\\bsand\\b", "ice");
    }

    private String posture0() {
        if (ice && sleep) return "asleep under the ice";
        if (ice && rising >= 0) return "breaking out of the ice";
        if (sand)
            return died >= 0
                    ? "dying"
                    : stranded
                            ? "stranded"
                            : breach >= 0
                                    ? "breaching"
                                    : act != null
                                            ? "striking"
                                            : lie == 1
                                                    ? "digging itself a trough"
                                                    : lie == 2
                                                            ? sunk < 2 * s
                                                                    ? "lying with its back out"
                                                                    : "coming up"
                                                            : sunk > rise
                                                                    ? moving
                                                                            ? "swimming under the"
                                                                                    + " sand"
                                                                            : "lying under the sand"
                                                                    : "coming up";
        if (airs)
            return died >= 0
                    ? "dying"
                    : breach >= 0 ? "breaching" : moving ? "soaring" : "drifting";
        return died >= 0
                ? "dying"
                : breach >= 0
                        ? "breaching"
                        : sunk > 2 * s ? "under water" : moving ? "swimming" : "afloat";
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        String p = status0();
        return ice ? icy(p) : p;
    }

    private String status0() {
        return String.format(
                        "%s, %.1f blocks/s, %.0f under, %s",
                        posture(),
                        v,
                        sunk,
                        Double.isNaN(sea)
                                ? sand ? "no sand found" : "no water found"
                                : String.format(
                                        sand
                                                ? "%.0f blocks of sand or rock under its belly"
                                                : "%.0f blocks of water under its belly",
                                        float0() - bed))
                + (isHomed.getAsBoolean() ? ", somebody lives on its back: it holds still" : "");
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
        return new Fall(false, false, "swims on without its " + lost.what());
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (!sand) return "it does not strike at anybody";
        if (died >= 0) return "it is dying";
        if (stranded) return "it is stranded";
        if (isHomed.getAsBoolean()) return "somebody lives on its back";
        if (breach >= 0 || lie != 0) return "it is " + posture();
        return switch (m.name) {
            case "flukeslam", "iceslam" -> !aft[3].alive() ? "its fluke is gone" : null;
            case "frostblow" ->
                    !fore[0].alive() ? "its back is broken where its breath comes out" : null;
            case "sandbreach", "icebreach" ->
                    !head.alive()
                            ? "its head is gone"
                            : spread > n("breachSpread", 8)
                                    ? String.format(
                                            "the dunes over it are %.0f blocks high, it bursts up"
                                                    + " only where they are under %.0f",
                                            spread, n("breachSpread", 8))
                                    : null;
            default -> "it has no such move";
        };
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d at, Vector3d moves) {
        if (!sand || !started || act != null || Double.isNaN(sea) || cannot(m) != null)
            return false;
        Vector3d then = new Vector3d(moves).mul(0.5 * m.hitFrom * q).add(at);
        double dx = then.x - pos.x,
                dz = then.z - pos.z,
                sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                a = dx * sn + dz * cs,
                l = dx * cs - dz * sn;
        if (Math.abs(then.y - sea) > 30 * s) return false;
        return switch (m.name) {
            case "flukeslam", "iceslam" ->
                    a > tail - m.far * s
                            && a < tail + n("slamFrom", 90) * s
                            && Math.abs(l) < (n("slamWide", 40) + m.far) * s;
            case "frostblow" -> Math.hypot(a - ventA, l - ventL) < m.far * s;
            case "sandbreach", "icebreach" ->
                    Math.hypot(a - (front - n("burstAt", 45) * s), l) < m.far * s;
            default -> false;
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        if (!sand) throw new IllegalStateException("it has no moves");
        halt();
        act = new DuneStrike(this, m, at);
        return act;
    }

    public double burstsAt() {
        return front - n("burstAt", 45) * s;
    }

    public double flukeAt() {
        return tail + n("slamFrom", 90) * s / 2;
    }

    public double fromFluke(Vector3d p) {
        Vector3d l = aft[3].rot.transformInverse(new Vector3d(p).sub(aft[3].pos));
        double dx = Math.max(0, Math.abs(l.x) - 70 * s),
                dz = Math.max(0, Math.max(l.z - 8 * s, -72 * s - l.z)),
                dy = Math.max(0, Math.abs(l.y) - 10 * s);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public Vector3d flukeTip() {
        return aft[3].rot.transform(new Vector3d(0, 0, -32 * s)).add(aft[3].pos);
    }

    public double fromFront(Vector3d p) {
        Vector3d a = fore[1].pos, b = snout(), ab = new Vector3d(b).sub(a);
        double u =
                KinematicRig.clamp(
                        new Vector3d(p).sub(a).dot(ab) / Math.max(1e-9, ab.lengthSquared()), 0, 1);
        return Math.max(0, new Vector3d(a).fma(u, ab).distance(p) - 0.55 * wide);
    }

    public boolean flukeAlive() {
        return aft[3].alive();
    }

    public Vector3d snout() {
        return fore[1].rot.transform(new Vector3d(nose)).add(fore[1].pos);
    }

    public void show(String kind, Vector3d at, double size) {
        String k = ice ? DuneWake.ice(kind) : sand ? DuneWake.sand(kind) : kind;
        if (!k.isEmpty()) shows.at(k, at, size);
    }

    public void hole(Vector3d at, double radius, double depth) {
        if (sandy != null) sandy.dig(new double[] {2, ++digs, at.x, at.z, radius, depth});
    }

    public boolean stranded() {
        return stranded;
    }

    boolean level(double most) {
        return !stranded && !lowSand && spread <= most;
    }

    double spread() {
        return spread;
    }

    public boolean lying() {
        return lie == 2;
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

    public double half() {
        return half;
    }

    boolean afloat() {
        return sunk < s && breach < 0;
    }

    public boolean down() {
        return under && sunk > 0.9 * deepest;
    }

    public boolean breaching() {
        return breach >= 0;
    }

    public double depth(double x, double z) {
        return airs ? 80 * s : chart.deep(x, z);
    }

    private double float0() {
        return sea - line;
    }

    double landAbove() {
        return rise - sunk;
    }

    private Vector3d along(double ahead, double left, double y) {
        double sn = Math.sin(yaw), cs = Math.cos(yaw);
        return new Vector3d(pos.x + sn * ahead + cs * left, y, pos.z + cs * ahead - sn * left);
    }

    boolean over(Vector3d p) {
        double dx = p.x - pos.x,
                dz = p.z - pos.z,
                sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                a = dx * sn + dz * cs,
                l = dx * cs - dz * sn;
        return a > tail + 60 * s && a < front && Math.abs(l) < wide + 4 && p.y > float0() + 2;
    }

    Vector3d blowhole() {
        return fore[0].rot.transform(new Vector3d(vent)).add(fore[0].pos);
    }

    @Override
    void tick(double dt, Ground world) {
        if (!started) takeOver();
        boolean lives = isHomed.getAsBoolean();
        if (lives && ((sand ? lie != 2 : under) || breach >= 0 || flukeUp >= 0)) {
            if (!sand) under = false;
            if (breach >= 0) breach = 30;
            flukeUp = -1;
            if (!sand || lie == 2)
                log.accept("stays up and holds still: somebody lives on its back");
        }
        time += dt;
        learn.tick(dt);
        reflex.tick(dt, 1);
        if (!airs && water == null) return;
        senses(dt);
        if (Double.isNaN(bed) || Double.isNaN(sea)) {
            pose(dt, lives);
            return;
        }
        if (hasGoal) {
            double d = Math.hypot(goal.x - pos.x, goal.z - pos.z);
            moving = moving ? d > stopAt + 2 * s : d > stopAt + slack + 4 * s;
            if (!moving && slack == 0) {
                log.accept(String.format("is there, %.0f blocks off", d));
                super.halt();
            }
        }
        dt1 = dt;
        if (act != null) {
            if (died >= 0 && !act.aborted()) act.abort();
            act.tick(dt);
            if (act.done) act = null;
        }
        if (sand && died < 0) lies();
        if (ice && died < 0) ices(dt);
        if (died >= 0) floating(dt);
        else swim(dt, lives);
        pos.x += Math.sin(yaw) * v * dt;
        pos.z += Math.cos(yaw) * v * dt;
        yaw = KinematicRig.wrap(yaw + turn * dt);
        pose(dt, lives);
        signs(dt);
        if (sandy != null && !Double.isNaN(sea)) {
            Vector3d h = along(front - n("wakeAt", 25) * s, 0, sea);
            sandy.head(
                    h.x,
                    h.z,
                    yaw,
                    sea,
                    died < 0
                            && !stranded
                            && lie == 0
                            && breach < 0
                            && sunk > rise
                            && v > 0.25 * q
                            && !(ice && (sleep || rising >= 0)));
        }
        if (ice && sandy != null && !sleep) sandy.seen(pos.x, pos.z, half + wide);
    }

    private void takeOver() {
        started = true;
        pos.set(root.pos);
        Vector3d a = root.rot.transform(new Vector3d(0, 0, 1)),
                e = root.rot.getEulerAnglesYXZ(new Vector3d());
        yaw = Math.atan2(a.x, a.z);
        pitch.set(e.x);
        roll.set(e.z);
        v = vy = turn = 0;
        for (Bone b : fore) b.read();
        for (Bone b : aft) b.read();
        for (int i = 0; i < fore.length; i++) {
            yawAt[i].set(fore[i].yaw.x);
            nodAt[i].set(fore[i].pitch.x);
        }
        for (int i = 0; i < aft.length; i++) {
            yawAt[fore.length + i].set(aft[i].yaw.x);
            nodAt[fore.length + i].set(aft[i].pitch.x);
        }
        finL.read();
        finR.read();
        jaw.read();
        jawRest = jaw.pitch.x;
        finRest[0] = finL.pitch.x;
        finRest[1] = finL.yaw.x;
        finRest[2] = finL.roll.x;
        finRest[3] = finR.pitch.x;
        finRest[4] = finR.yaw.x;
        finRest[5] = finR.roll.x;
        bed = Double.NaN;
        blows = (20 + 40 * rng.nextDouble()) * q;
        song = (30 + 60 * rng.nextDouble()) * q;
        if (sand) {
            under = true;
            sunk = buried();
        }
    }

    private record Spot(double h, double when) {}

    private final Map<Long, Spot> land = new HashMap<>();
    private int looked;

    private double land(double x, double z) {
        long cx = (long) Math.floor(x / 6),
                cz = (long) Math.floor(z / 6),
                k = cx << 32 ^ cz & 0xffffffffL;
        Spot c = land.get(k);
        if (c != null && (time - c.when < 15 || looked > 60)) return c.h;
        if (looked > 160) return Double.NaN;
        looked++;
        double h = water.floor(cx * 6 + 3, cz * 6 + 3, Double.isNaN(sea) ? pos.y : sea);
        if (land.size() > 9000) land.clear();
        land.put(k, new Spot(h, time + (cx * 5 + cz * 11 & 3)));
        return h;
    }

    private double bed = Double.NaN, probe;

    private void senses(double dt) {
        if (airs) {
            if (Double.isNaN(sea)) sea = Math.max(pos.y + line, 145);
            bed = sea - 80 * s;
            return;
        }
        if (sand) {
            sands(dt);
            return;
        }
        looked = 0;
        if ((probe -= dt) > 0 && !Double.isNaN(bed)) return;
        probe = 0.15;
        double up = Double.NaN, near = Double.isNaN(sea) ? pos.y + line - hip - 1 : sea - 1.5;
        for (int i = 0; i < 7 && Double.isNaN(up); i++) {
            Vector3d p = along(middle + (i - 3) * half / 4, 0, 0);
            up = water.surface(p.x, p.z, near);
        }
        if (Double.isNaN(up)) up = water.surface(pos.x, pos.z, pos.y);
        sea = up;
        chart.bars(ban, pos.x, pos.z, wide);
        if (!Double.isNaN(sea)) chart.tick(water, sea, 0.15);
        double h = -1e9;
        int n = 0;
        for (int i = 0; i <= 8; i++)
            for (int c = -1; c <= 1; c++) {
                double a = tail + 40 * s + i * (front - tail - 60 * s) / 8, l = c * 0.7 * wide;
                Vector3d p = along(a, l, 0);
                double g = land(p.x, p.z);
                if (Double.isNaN(g)) continue;
                n++;
                h = Math.max(h, g - (c == 0 ? 0 : 6 * s));
            }
        if (n >= 9) bed = h;
    }

    private final Map<Long, Spot> tops = new HashMap<>();

    private double top(double x, double z, double near, double[] rock) {
        long cx = (long) Math.floor(x / 4),
                cz = (long) Math.floor(z / 4),
                k = cx << 32 ^ cz & 0xffffffffL;
        Spot c = tops.get(k);
        double h;
        if (c != null && (time - c.when < 4 || looked > 60)) h = c.h;
        else if (looked > 160) return Double.NaN;
        else {
            looked++;
            h = water.surface(cx * 4 + 2, cz * 4 + 2, near);
            if (Double.isNaN(h)) {
                double g = water.floor(cx * 4 + 2, cz * 4 + 2, near);
                h = Double.isNaN(g) ? Double.NaN : -1e6 - g;
            }
            if (tops.size() > 9000) tops.clear();
            tops.put(k, new Spot(h, time + (cx * 5 + cz * 11 & 3) * 0.5));
        }
        if (h < -1e5) {
            rock[0] = Math.max(rock[0], -1e6 - h);
            return Double.NaN;
        }
        return h;
    }

    private void sands(double dt) {
        looked = 0;
        if ((probe -= dt) > 0 && !Double.isNaN(bed)) return;
        probe = 0.15;
        double near = !Double.isNaN(sea) ? sea - 1 : pos.y - hip + line + sunk;
        double lo = 1e9, hi = -1e9, h = -1e9;
        double[] rock = {-1e9};
        int n = 0, all = 0, floors = 0;
        for (int i = 0; i <= 8; i++)
            for (int c = -1; c <= 1; c++) {
                double a = tail + 30 * s + i * (front + Math.max(0, v) * 4 * q - tail - 30 * s) / 8,
                        l = c * 0.8 * wide;
                Vector3d p = along(a, l, 0);
                all++;
                double u = top(p.x, p.z, near, rock);
                if (!Double.isNaN(u)) {
                    n++;
                    lo = Math.min(lo, u);
                    hi = Math.max(hi, u);
                }
                double g = land(p.x, p.z);
                if (!Double.isNaN(g)) {
                    floors++;
                    if (!Double.isNaN(u)) h = Math.max(h, g - (c == 0 ? 0 : 6 * s));
                }
            }
        if (floors < 9) return;
        boolean was = stranded;
        if (n == 0 && rock[0] > -1e8) {
            stranded = true;
            sea = rock[0] + line;
            bed = rock[0];
            spread = 1e9;
        } else if (n > 0) {
            if (lie != 0 && !Double.isNaN(sea)) lo = Math.min(lo, sea);
            sea =
                    Double.isNaN(sea) || lo < sea
                            ? lo
                            : sea + (lo - sea) * (1 - Math.exp(-0.4 * 0.15));
            spread = n < (all * 2) / 3 ? 1e9 : hi - lo;
            bed = n >= all / 3 ? h : Math.max(h, rock[0]);
            hideRoom = sea - line - bed - n("clear", 3) * s;
            lowSand = hideRoom < buried() - 1;
            stranded = n < all / 3 || hideRoom < 0.4 * buried();
        } else return;
        if (stranded != was)
            log.accept(
                    stranded
                            ? String.format(
                                    "is stranded: %s",
                                    n == 0
                                            ? "there is rock under it, no sand"
                                            : String.format(
                                                    "the sand is only %.0f blocks deep over the"
                                                            + " rock or the caves here",
                                                    hideRoom + line))
                            : "is in deep sand again");
        flat.near = sea;
        chart.bars(ban, pos.x, pos.z, wide);
        chart.tick(flat, DesertDunesAdapter.Flat.LEVEL, 0.15);
    }

    private double worst(double x, double z, double a, double more) {
        if (airs) return bed;
        double sn = Math.sin(a), cs = Math.cos(a), h = chart.floor(x, z);
        for (int i = 0; i <= 6; i++)
            for (int c = -1; c <= 1; c++) {
                double f = middle + (i - 3) * half * more / 3, l = c * 0.8 * wide * more;
                h = Math.max(h, chart.floor(x + sn * f + cs * l, z + cs * f - sn * l));
            }
        return h;
    }

    double draws() {
        return line + n("clear", 3) * s + (sand ? buried() : 0);
    }

    public boolean roomy(double x, double z) {
        if (airs) return true;
        double most = level() - draws();
        if (chart.floor(x, z) > most) return false;
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6, r = (i % 2 == 0 ? 1.05 : 0.55) * half;
            if (chart.floor(x + Math.sin(a) * r, z + Math.cos(a) * r) > most) return false;
        }
        return true;
    }

    private final Vector3d aim = new Vector3d();
    @Nullable private PathRouter route;
    @Nullable private List<double[]> via;
    private int leg0, seeks;
    private double stuck, best = 1e9, asked = -9;

    private boolean steers(double d) {
        aim.set(goal);
        if (route != null) {
            if (!route.work(8)) return true;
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
        } else if (via == null && time - asked > 3 * q && d > 30 * s) {
            asked = time;
            double most = level() - draws() - 1;
            if (!line(pos.x, pos.z, goal.x, goal.z, most) && seeks++ < 3)
                route =
                        new PathRouter(
                                chart,
                                pos.x,
                                pos.z,
                                goal.x,
                                goal.z,
                                16,
                                wide * 1.2,
                                most - 4 * s,
                                most,
                                560);
        }
        if (via == null || via.isEmpty()) return true;
        while (leg0 < via.size() - 1
                && Math.hypot(via.get(leg0)[0] - pos.x, via.get(leg0)[1] - pos.z) < 40 * s) leg0++;
        double[] p = via.get(leg0);
        if (leg0 == via.size() - 1 && Math.hypot(p[0] - pos.x, p[1] - pos.z) < 30 * s) {
            if (d < 40 * s) {
                via = null;
                return true;
            }
            return false;
        }
        aim.set(p[0], 0, p[1]);
        return true;
    }

    private boolean line(double x, double z, double tx, double tz, double most) {
        if (airs) return true;
        double d = Math.hypot(tx - x, tz - z),
                sx = (tx - x) / Math.max(1, d),
                sz = (tz - z) / Math.max(1, d);
        for (double f = 0; f <= d + front; f += 12)
            for (int c = -1; c <= 1; c++)
                if (chart.floor(x + sx * f + sz * c * wide, z + sz * f - sx * c * wide) > most)
                    return false;
        return true;
    }

    private double room() {
        return Math.max(0, float0() - bed - n("clear", 3) * s);
    }

    private void swim(double dt, boolean lives) {
        double d = Math.hypot(goal.x - pos.x, goal.z - pos.z),
                cruise = n("cruise", 2.2) * speedScale(),
                want = 0,
                off = 0,
                most = deg(n(sprint ? "turnFast" : "turn", 1.2)) * inertiaScale();
        if (moving && breach < 0) {
            if (!steers(d)) {
                log.accept(String.format("is as near as it gets, %.0f blocks off", d));
                gaveUp = new Vector3d(goal);
                halt();
            } else {
                off = KinematicRig.wrap(Math.atan2(aim.x - pos.x, aim.z - pos.z) - yaw);
                want =
                        (sprint ? n("cruiseFast", 3.5) * q : cruise)
                                * KinematicRig.clamp((d - stopAt) / (30 * s), 0.3, 1)
                                * (0.25 + 0.75 * KinematicRig.ease(1.3 - Math.abs(off) / 1.2));
                double run = v * 12 + 20 * s,
                        high =
                                worst(
                                        pos.x + Math.sin(yaw) * run,
                                        pos.z + Math.cos(yaw) * run,
                                        yaw,
                                        1),
                        here = worst(pos.x, pos.z, yaw, 1);
                if (!stranded && high > level() - draws() && high > here + 0.5) {
                    want = Math.min(want, 0.1 * cruise);
                    if (Math.abs(off) < 0.2) stuck += dt;
                }
                if (d < best - 4 * s) {
                    best = d;
                    stuck = 0;
                } else if (Math.abs(off) < 0.6 && (stuck += dt) > n("gives", 90) * q) {
                    log.accept(
                            String.format(
                                    "does not get any nearer than %.0f blocks and gives up", d));
                    gaveUp = new Vector3d(goal);
                    halt();
                }
            }
        }
        double period = n("stroke", 9) * q * (sprint ? 0.75 : 1);
        if (want > 0.1 || v > 0.3 * cruise || breach >= 0) phase += dt / period;
        else phase += 0.25 * dt / period;
        if (phase >= 1) phase -= 1;
        double kick = Math.max(0, Math.sin(2 * Math.PI * phase)),
                push =
                        (finL.alive() || finR.alive() ? 1 : 0.8)
                                * (aft[3].alive() ? 1 : 0.35)
                                * learn.speed();
        if (breach >= 0)
            want = Math.max(want, n("breachSpeed", 3) * q * KinematicRig.bump(breach / 13));
        if (stranded) want *= n("strandedSpeed", 0.15);
        if (lie != 0 || act != null && act.ahead == 0) want = 0;
        if (act != null) want = Math.max(want, act.ahead * q);
        double top = want * push * (0.85 + 0.3 * kick);
        double accel = airs ? 0.9 : (top > v ? 0.25 : 0.15);
        v += (top - v) * (1 - Math.exp(-accel * dt / q));
        double to = breach >= 0 ? 0 : KinematicRig.clamp(0.5 * off / q, -most, most);
        turn += (to - turn) * (1 - Math.exp(-0.3 * dt / q));
        double room = room(), old = sunk;
        deepest = Math.min(sand ? buried() : rise + n("under", 6) * s, room);
        if (lives && !sand) under = false;
        double aims = under ? deepest : 0, rate = n("sinks", 1.6) * q;
        if (sand)
            aims = lie == 2 || lives && lie != 0 ? 0 : deepest - (act != null ? act.up * s : 0);
        if (breach >= 0) aims = breaches(dt);
        if (flukeUp >= 0 && (flukeUp += dt / q) > n("flukeFor", 9)) flukeUp = -1;
        boolean fast = breach >= 0 || act != null || ice && rising >= 0 && risen;
        double sinks =
                KinematicRig.clamp(
                        (act != null ? 1.2 : 0.35) * (aims - sunk) / q,
                        -rate * (fast ? 6 : 1),
                        rate * (fast ? 4 : 1));
        vy += (sinks - vy) * (1 - Math.exp(-(fast ? 2.5 : 0.6) * dt / q));
        sunk = Math.min(Math.max(room, 0), sunk + vy * dt);
        if (breach < 0) {
            sunk = Math.max(0, sunk);
            if (sunk == 0 && vy < 0) vy = 0;
        }
        double bob =
                sunk > s || sand
                        ? 0
                        : n("bob", 1.2)
                                * s
                                * Math.sin(2 * Math.PI * (phase - 0.12))
                                * (0.35 + 0.65 * Math.min(1, v / Math.max(0.1, cruise)));
        pos.y = float0() + hip - sunk + bob;
        double tips =
                KinematicRig.clamp((sunk - old) / dt / Math.max(v, 3 * q), -1, 1)
                        * deg(n("dives", 6));
        if (flukeUp >= 0)
            tips =
                    Math.max(
                            tips,
                            deg(n("dives", 6)) * KinematicRig.bump(flukeUp / n("flukeFor", 9)));
        if (act != null) tips = deg(act.pitch);
        if (breach < 0) {
            double drive = 0.25 + 0.75 * Math.min(1, v / Math.max(0.1, cruise));
            double swimPitch = deg(airs ? 4.8 : 2.6) * drive * Math.sin(2 * Math.PI * phase);
            double bank =
                    -KinematicRig.clamp(turn / Math.max(1e-6, most), -1, 1)
                            * deg(n("leans", airs ? 11.0 : 4.5));
            pitch.to(
                    lives ? 0 : tips + swimPitch + rears(),
                    (act != null || rears() != 0 ? 3 : 1.5) / q,
                    dt);
            roll.to(
                    lives ? 0 : deg(airs ? 1.8 : 0.8) * Math.sin(0.35 * time / q) + bank,
                    1.1 / q,
                    dt);
        }
    }

    @Nullable
    public String breaches() {
        if (isHomed.getAsBoolean()) return "somebody lives on its back";
        if (breach >= 0 || died >= 0 || act != null || lie != 0) return "it is busy";
        if (sand && (stranded || spread > n("breachSpread", 8)))
            return stranded
                    ? "it is stranded"
                    : spread > 1e8
                            ? "there is rock under part of it"
                            : String.format(
                                    "the dunes over it are %.0f blocks high, it breaches only where"
                                            + " they are under %.0f",
                                    spread, n("breachSpread", 8));
        if (Double.isNaN(sea) || room() < n("breachRoom", 24) * s)
            return String.format(
                    "too shallow here: %.0f blocks of water under its belly, it needs %.0f",
                    Double.isNaN(sea) ? 0 : room(), n("breachRoom", 24) * s);
        breach = 0;
        breachBase = sunk;
        under = false;
        lean = rng.nextBoolean() ? 1 : -1;
        splashed = false;
        log.accept("goes down to breach");
        return null;
    }

    private boolean splashed;

    private double breaches(double dt) {
        breach += dt / q;
        double t = breach,
                room = Math.min(room(), n("breachRoom", 24) * s),
                up = n("breachUp", 30) * s,
                nose = deg(n("breachPitch", 24)),
                side = deg(n("breachRoll", 35));
        double aims, p, r;
        if (t < 6) {
            aims = room;
            p = deg(4) * KinematicRig.ease(t / 3);
            r = 0;
        } else if (t < 11) {
            double u = KinematicRig.ease((t - 6) / 4);
            aims = KinematicRig.lerp(room, -up, u);
            p = KinematicRig.lerp(deg(4), -nose, u);
            r = lean * side * 0.3 * KinematicRig.ease((t - 9) / 2);
        } else if (t < 14) {
            double u = KinematicRig.ease((t - 11) / 2.4);
            aims = KinematicRig.lerp(-up, 0.35 * room, u);
            p = KinematicRig.lerp(-nose, deg(2), u);
            r = lean * side * KinematicRig.lerp(0.3, 1, u);
        } else {
            double u = KinematicRig.ease((t - 14) / 9);
            aims = KinematicRig.lerp(0.35 * room, sand ? deepest : 0, u);
            p = KinematicRig.lerp(deg(2), 0, u);
            r = lean * side * (1 - u);
        }
        if (sand && t > 8.2 && t - dt / q <= 8.2)
            hole(along(front - 40 * s, 0, sea), n("holeR", 18) * s, n("holeDeep", 5));
        if (t > 12.8 && !splashed) {
            splashed = true;
            crashes();
            if (sand)
                hole(
                        along(middle, lean * 0.5 * wide, sea),
                        n("holeR", 18) * s * 1.3,
                        n("holeDeep", 5));
        }
        if (t > 11 && t < 14 && rng.nextDouble() < 20 * dt)
            show(
                    "pour",
                    along(
                            middle + (rng.nextDouble() - 0.5) * 2 * half,
                            (rng.nextBoolean() ? 1 : -1) * wide,
                            sea + 6 * s),
                    1.6 * q);
        pitch.to(p, 1.6 / q, dt);
        roll.to(r, 1.4 / q, dt);
        if (t > 24) {
            breach = -1;
            log.accept("has breached and swims on");
        }
        return aims;
    }

    private void crashes() {
        show("crash", along(middle, 0, sea), 3 * q);
        for (int i = 0; i < 16; i++) {
            double a = tail + 30 * s + i * (front - tail - 40 * s) / 15;
            for (int c = -1; c <= 1; c += 2) {
                show("splash", along(a, c * (wide + 6 * s), sea), 3 * q);
                if (i % 3 == 0) show("ring", along(a, c * (wide + 12 * s), sea), 2.4 * q);
            }
        }
        pours = 12 * q;
    }

    private double died = -1, afloat, settles = Double.NaN, yaw6, breath;

    @Override
    public boolean dies() {
        if (!started || Double.isNaN(bed) || Double.isNaN(sea)) return false;
        halt();
        under = false;
        breach = flukeUp = -1;
        died = 0;
        lean = roll.x >= 0 ? 1 : -1;
        afloat = float0() + hip;
        if (ice) {
            sleep = false;
            rising = -1;
            if (sandy != null) sandy.unbed();
        }
        if (sand) {
            if (act != null) {
                act.abort();
                act = null;
            }
            if (stranded) afloat = pos.y + sunk;
            else if (lie == 0 && spread <= n("flatMost", 4) && sandy != null) {
                died = -1;
                v = 0;
                surfaces();
                died = 0;
            }
            log.accept(
                    String.format(
                            "dies, %.0f blocks under the sand; it comes up and lies there as a"
                                    + " ridge",
                            sunk));
            return true;
        }
        log.accept(String.format("dies, %.0f blocks over the bottom", float0() - bed));
        return true;
    }

    @Override
    public boolean dead() {
        return died > 19
                && Math.abs(roll.x) < 0.01
                && Math.abs(pitch.x) < 0.01
                && Math.abs(pos.y - afloat) < 0.05;
    }

    @Override
    public boolean floatsDead() {
        return true;
    }

    private void floating(double dt) {
        died += dt / q;
        double t = died, calm = KinematicRig.ease((t - 6) / 9);
        v *= Math.exp(-0.5 * dt / q);
        turn *= Math.exp(-0.8 * dt / q);
        vy = 0;
        sunk += (0 - sunk) * (1 - Math.exp(-0.5 * dt / q));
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
        double rock = (1 - calm) * Math.sin(t * 0.7) * (sand ? 0.15 : 1);
        pos.y =
                afloat
                        - sunk * (1 - KinematicRig.ease(t / 8))
                        - 0.25 * s * KinematicRig.ease(t / 3) * (1 - calm)
                        + 0.3 * s * rock * KinematicRig.ease(t / 2);
        if (t > 16) {
            sunk = 0;
            pos.y += (afloat - pos.y) * (1 - Math.exp(-3 * dt));
        }
        roll.to(
                t > 18
                        ? 0
                        : lean * deg(sand ? 1.5 : 6) * KinematicRig.ease(t / 3) * (1 - calm)
                                + deg(2) * rock,
                0.6 / q,
                dt);
        pitch.to(t > 18 ? 0 : deg(2) * KinematicRig.ease(t / 2) * (1 - calm), 0.8 / q, dt);
        if (t > 18) {
            roll.x *= Math.exp(-3 * dt);
            pitch.x *= Math.exp(-3 * dt);
        }
        if ((breath -= dt) <= 0 && t < 8) {
            breath = 0.6;
            show("bubbles", face(), 1.6 * q);
        }
    }

    private void pose(double dt, boolean lives) {
        double still = died >= 0 ? 1 - KinematicRig.ease(died / 4) : 1;
        root.rot.rotationYXZ(
                yaw + reflex.yaw * 0.2, pitch.x + 0.2 * learn.pitch, roll.x + 0.2 * learn.roll);
        root.pos.set(pos);
        double most = Math.max(0.05, deg(n("turn", 2.0)) / q),
                kappa = KinematicRig.clamp(turn / Math.max(v, 0.6 * q), -0.007 / s, 0.007 / s),
                bend = deg(n("bendYaw", 7.5)) * still;
        double nod = deg(n("nod", 4.5)) * still, w = 2.2 / q;
        double drive = 0.35 + 0.65 * Math.min(1, v / Math.max(0.1, n("cruise", 2.2) * q));
        if (lives) {
            bend = 0;
            nod = 0;
        }
        double[] foreAmp = {0.55, 0.85};
        double[] foreLead = {0.10, 0.22};
        for (int i = 0; i < fore.length; i++) {
            double y = KinematicRig.clamp(kappa * foreGap[i], -bend, bend);
            double p = nod * foreAmp[i] * drive * Math.sin(2 * Math.PI * (phase + foreLead[i]));
            fore[i].free(nodAt[i].to(p, w, dt), yawAt[i].to(y, w, dt), 0, 30, dt);
        }
        double[] aftAmp = {0.75, 1.35, 2.35, 1.0};
        double[] aftLag = {0.12, 0.24, 0.36, 0.54};
        for (int i = 0; i < aft.length; i++) {
            boolean isFluke = i == aft.length - 1;
            double y = KinematicRig.clamp(-kappa * aftGap[i], -bend, bend);
            double p = -nod * aftAmp[i] * drive * Math.sin(2 * Math.PI * (phase - aftLag[i]));
            if (isFluke) {
                double up =
                        flukeUp >= 0
                                ? deg(n("flukeUp", 34))
                                        * KinematicRig.bump(flukeUp / n("flukeFor", 9))
                                : 0;
                y =
                        KinematicRig.clamp(
                                        -kappa * aftGap[i],
                                        -deg(n("bendYaw", 7.5)),
                                        deg(n("bendYaw", 7.5)))
                                * still;
                p =
                        deg(n("fluke", 26))
                                        * still
                                        * drive
                                        * -Math.sin(2 * Math.PI * (phase - aftLag[i]))
                                + up;
            }
            if (act != null) p += deg(act.tail[i]);
            aft[i].free(
                    nodAt[fore.length + i].to(p, act != null ? 2.8 / q : w, dt),
                    yawAt[fore.length + i].to(y, w, dt),
                    0,
                    30,
                    dt);
        }
        double t = KinematicRig.clamp(turn / most, -1, 1) * still;
        double finSweep = Math.sin(2 * Math.PI * (phase - 0.16)) * drive * still;
        double finFeather = Math.cos(2 * Math.PI * (phase - 0.16)) * drive * still;
        double finRoll = deg(airs ? 15.0 : 11.0) * finSweep;
        double finPitch = deg(airs ? 8.5 : 6.0) * finFeather;
        double finYaw = deg(airs ? 6.0 : 4.5) * finSweep;
        double finW = 1.8 / q;
        finL.free(
                finRest[0] + deg(7) * t + finPitch,
                finRest[1] - finYaw,
                finRest[2] + deg(10) * t * still + finRoll,
                finW,
                dt);
        finR.free(
                finRest[3] - deg(7) * t + finPitch,
                finRest[4] + finYaw,
                finRest[5] + deg(10) * t * still - finRoll,
                finW,
                dt);
        jaw.free(
                gape.to(singing > 0 ? deg(4.5) : deg(0.8) * Math.max(0, finSweep), 1.0 / q, dt)
                        + jawRest,
                0,
                0,
                30,
                dt);
    }

    private double jawRest;

    private double sign, pours, singing, birds;
    private boolean soaked;

    private void signs(double dt) {
        if (Double.isNaN(sea)) return;
        double land = landAbove();
        if (sunk > 2 * s != soaked) {
            soaked = !soaked;
            if (!soaked) {
                pours = 8 * q;
                blows = Math.min(blows, 1.5 * q);
            }
            log.accept(
                    String.format(
                            soaked
                                    ? sand
                                            ? "goes under the sand, its land %.0f over it now"
                                            : "the island goes under, its land %.0f over the water"
                                                    + " now"
                                    : sand
                                            ? "its back comes up out of the sand"
                                            : "the island comes up",
                            land));
        }
        if (pours > 0) {
            pours -= dt;
            if (rng.nextDouble() < 12 * dt)
                show(
                        "pour",
                        along(
                                middle + (rng.nextDouble() - 0.5) * 1.6 * half,
                                (rng.nextBoolean() ? 1 : -1) * (wide + 2),
                                sea + 2),
                        1.5 * q);
        }
        if (flukeUp >= 0 && rng.nextDouble() < 14 * dt) {
            Vector3d f =
                    aft[3].rot
                            .transform(
                                    new Vector3d(
                                            (rng.nextDouble() - 0.5) * 70 * s,
                                            0,
                                            -(20 + 30 * rng.nextDouble()) * s))
                            .add(aft[3].pos);
            if (f.y > sea + 1) show("pour", f, 1.4 * q);
        }
        if (died < 0) {
            if (!soaked && breach < 0 && (blows -= dt) <= 0) {
                Vector3d b = blowhole();
                if (b.y > sea) {
                    show("blow", b, 1.6 * q);
                    if (++puffs < 3) blows = 0.9 * q;
                    else {
                        puffs = 0;
                        blows =
                                KinematicRig.lerp(
                                                n("blowFrom", 40),
                                                n("blowTo", 120),
                                                rng.nextDouble())
                                        * q;
                    }
                } else blows = 5 * q;
            }
            if ((song -= dt) <= 0) {
                if (!quiet || soaked) {
                    singing = 6 * q;
                    show("song", face(), 1.6 * q);
                    log.accept("sings");
                }
                song = KinematicRig.lerp(n("songFrom", 60), n("songTo", 200), rng.nextDouble()) * q;
            }
            if (singing > 0) {
                singing -= dt;
                if (rng.nextDouble() < 3 * dt) show("bubbles", face(), 1.5 * q);
            }
            if (!quiet && !soaked && (birds -= dt) <= 0) {
                birds = 5 + 10 * rng.nextDouble();
                if (sky == null || !sky.night())
                    show(
                            "birds",
                            along(middle + (rng.nextDouble() - 0.5) * half, 0, sea + rise + 6),
                            1);
            }
        }
        if ((sign -= dt) > 0) return;
        boolean goes = vy > 0.4 * q && land > -6 * s;
        sign = (goes ? 0.15 : under ? 0.7 : v > q ? 0.8 : 2.5) * (0.7 + 0.6 * rng.nextDouble());
        if (goes) {
            show(
                    "splash",
                    along(
                            middle + (rng.nextDouble() - 0.5) * 2 * half,
                            (rng.nextBoolean() ? 1 : -1) * wide,
                            sea),
                    1.8 * q);
            show(
                    "ring",
                    along(
                            middle + (rng.nextDouble() - 0.5) * 2 * half,
                            (rng.nextBoolean() ? 1 : -1) * wide,
                            sea),
                    2 * q);
        } else if (under) {
            if (land > -20 * s) show("bubbles", face(), 1.4 * q);
        } else if (v > 0.5 * q) show("ring", along(front + 4 * s, 0, sea), 1.6 * q);
        else if (rng.nextInt(3) == 0)
            show(
                    "ring",
                    along(
                            middle + (rng.nextDouble() - 0.5) * 2 * half,
                            (rng.nextBoolean() ? 1 : -1) * (wide + 3),
                            sea),
                    1.2 * q);
    }

    private int puffs;

    public void blow() {
        blows = 0;
        puffs = 0;
    }

    public void sing() {
        song = 0;
    }

    public void flukes() {
        if (isHomed.getAsBoolean() || died >= 0) return;
        if (!sand) {
            flukeUp = 0;
            return;
        }
        MoveLibrary.Move m = moves().get("flukeup");
        if (m == null
                || act != null
                || breach >= 0
                || lie != 0
                || stranded
                || spread > n("breachSpread", 8)) return;
        act = new DuneStrike(this, m, flukeTip());
    }

    boolean fluking() {
        return flukeUp >= 0 || act != null && act.is("flukeup");
    }

    @Nullable
    public String surfaces() {
        if (!sand) return "it is no Dune Whale";
        if (died >= 0 || breach >= 0 || act != null) return "it is " + posture();
        if (lie != 0) return lie == 1 ? "it digs its trough already" : "it lies up already";
        if (stranded) return "it is stranded";
        if (spread > n("flatMost", 4))
            return spread > 1e8
                    ? "there is rock under part of it"
                    : String.format(
                            "the dunes over it are %.0f blocks high; it comes up only where they"
                                    + " are under %.0f",
                            spread, n("flatMost", 4));
        if (v > 0.2 * q) return "it is still going";
        if (sandy == null) return "nothing digs for it here";
        halt();
        double[] r = new double[8 + 2 * outline.length];
        r[0] = 1;
        r[1] = ++digs;
        r[2] = pos.x;
        r[3] = pos.z;
        r[4] = yaw;
        r[5] = sea;
        r[6] = n("rim", 10) * s;
        r[7] = outline.length;
        for (int i = 0; i < outline.length; i++) {
            r[8 + 2 * i] = outline[i][0];
            r[9 + 2 * i] = outline[i][1];
        }
        lieAsk = r;
        lie = 1;
        lieNo = null;
        log.accept(
                String.format(
                        "digs the rim of a trough to come up in, at the level of the sand, %.0f",
                        sea));
        return null;
    }

    public void sinks() {
        wantsUp = false;
        if (lie == 2 && isHomed.getAsBoolean()) return;
        if (lie != 0) {
            lie = 0;
            lieAsk = null;
            log.accept("goes down under the sand again");
        }
    }

    private boolean wantsUp;

    private void lies() {
        if (wantsUp && lie == 0 && v < 0.2 * q && act == null && breach < 0) {
            wantsUp = false;
            String no = surfaces();
            if (no != null) {
                lieNo = no;
                log.accept("does not come up: " + no);
            }
        }
        if (lie == 1) {
            v *= Math.exp(-dt1);
            turn *= Math.exp(-dt1);
        }
        if (lie != 1 || lieAsk == null || sandy == null) return;
        int r = sandy.dig(lieAsk);
        if (r == 2) {
            lie = 2;
            blows = 8 * q;
            log.accept("comes up in its trough");
        } else if (r < 0) {
            lie = 0;
            lieAsk = null;
            lieNo = "it could not dig its trough there";
            log.accept(lieNo);
        }
    }

    private double dt1;

    @Override
    public String cues() {
        return ice
                ? "swim, float, surface, dive, blow, sing, fluke, breach, sleep, wake"
                : sand
                        ? "swim, float, surface, dive, blow, sing, fluke, breach"
                        : "swim, float, dive, up, blow, sing, fluke, breach";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        String r = cue0(what, by);
        return ice ? icy(r) : r;
    }

    @Nullable
    private String cue0(String what, Vector3d by) {
        if (ice)
            switch (what) {
                case "sleep":
                    return sleep
                            ? "is asleep already"
                            : beds()
                                    ? "settles under the ice and sleeps; the ice heaves into a"
                                            + " ridge over its back"
                                    : "cannot sleep now: it is " + posture();
                case "wake":
                    if (!sleep) return "is awake already";
                    rouse(by);
                    return "wakes: the ice shakes, and it breaks out";
                default:
                    if (sleep || rising >= 0) return "is " + posture() + ": wake it first";
                    break;
            }
        if (sand)
            switch (what) {
                case "surface", "up":
                    {
                        told = "surface";
                        String no = surfaces();
                        if (no != null && no.equals("it is still going")) {
                            halt();
                            wantsUp = true;
                            return "stops, and comes up once it is still";
                        }
                        return no == null
                                ? "digs a trough and comes up in it"
                                : "does not come up: " + no;
                    }
                case "dive":
                    told = null;
                    if (lie == 0) return "is under the sand already";
                    sinks();
                    return "goes down under the sand";
                case "float":
                    halt();
                    told = null;
                    return "stops where it is";
                case "blow":
                    if (lie != 2) return "is under the sand";
                    blow();
                    return "blows out its breath";
                case "fluke":
                    {
                        flukes();
                        return act != null && act.is("flukeup")
                                ? "lifts its fluke out of the sand"
                                : "cannot lift its fluke here: "
                                        + (stranded
                                                ? "it is stranded"
                                                : act != null || lie != 0
                                                        ? "it is " + posture()
                                                        : String.format(
                                                                "the dunes over it are %.0f blocks"
                                                                        + " high",
                                                                spread));
                    }
                default:
                    break;
            }
        switch (what) {
            case "swim":
                {
                    halt();
                    told = null;
                    under = false;
                    for (int i = 0; i < 24; i++) {
                        double a = yaw + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12,
                                r = 300 * s,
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
                under = false;
                return "lies there like an island";
            case "dive":
                if (isHomed.getAsBoolean()) return "somebody lives on its back: it stays up";
                told = "dive";
                flukes();
                under = true;
                return String.format(
                        "lifts its fluke and goes down; there is room for %.0f blocks, its land is"
                                + " out of sight after %.0f",
                        room(), rise);
            case "up":
                told = null;
                if (under || sunk > s) {
                    under = false;
                    return "comes up";
                }
                return "is up already";
            case "blow":
                if (sunk > 2 * s) return "is not at the surface";
                blow();
                return "blows out its breath";
            case "sing":
                sing();
                return "sings";
            case "fluke":
                if (isHomed.getAsBoolean()) return "somebody lives on its back: it holds still";
                flukes();
                return "lifts its fluke";
            case "breach":
                {
                    told = "breach";
                    String no = breaches();
                    return no == null ? "goes down to breach" : "cannot breach: " + no;
                }
            default:
                return null;
        }
    }

    private final double ventA, ventL;
    private boolean sleep, bedAsked, risen;
    private double rising = -1, riseAt, breathes = 5;

    public Vector3d frostAt() {
        return lie == 2 || sunk < rise
                ? blowhole()
                : along(ventA, ventL, Double.isNaN(sea) ? pos.y : sea + 0.5);
    }

    private boolean inCrack(Vector3d p) {
        if (Double.isNaN(sea)) return false;
        Vector3d c = along(ventA, ventL, sea);
        return Math.hypot(p.x - c.x, p.z - c.z) < n("crackR", 8) * s + 1.5
                && Math.abs(p.y - sea) < 14 * s;
    }

    @Override
    public boolean asleep() {
        return ice && (sleep || rising >= 0);
    }

    public double[] ventOff() {
        return new double[] {ventA, ventL};
    }

    @Override
    public boolean sleeping() {
        return ice && sleep;
    }

    @Override
    public boolean wakesNear() {
        return !ice;
    }

    @Override
    public double bears(Vector3d at) {
        return ice && inCrack(at) ? n("crackWakes", 3) : Double.POSITIVE_INFINITY;
    }

    @Override
    public boolean feels(Vector3d at) {
        return ice && sleep && inCrack(at);
    }

    @Override
    public boolean wakesAt(Vector3d at) {
        if (!ice || !sleep || Double.isNaN(sea)) return false;
        double dx = at.x - pos.x,
                dz = at.z - pos.z,
                sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                a = dx * sn + dz * cs,
                l = dx * cs - dz * sn;
        return a > tail * 0.55 - 6
                && a < front
                && Math.abs(l - ventL * 0.6) < n("ridgeFelt", 24) * s
                && Math.abs(at.y - sea) < 16;
    }

    @Override
    public void bedded(boolean first) {
        if (!ice || sleep) return;
        sleep = true;
        bedAsked = false;
        rising = -1;
        wantsUp = false;
        lie = 0;
        lieAsk = null;
        under = true;
        super.halt();
        if (act != null) {
            act.abort();
            act = null;
        }
    }

    public boolean beds() {
        if (!ice
                || sleep
                || died >= 0
                || rising >= 0
                || breach >= 0
                || act != null
                || stranded
                || isHomed.getAsBoolean()) return false;
        if (lie != 0) {
            sinks();
            return false;
        }
        if (sunk < 0.9 * deepest || Double.isNaN(sea)) return false;
        bedded(false);
        log.accept("settles under the ice and sleeps");
        return true;
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (!ice || !sleep) return;
        sleep = false;
        rising = 0;
        risen = false;
        if (sandy != null) sandy.unbed();
        log.accept("wakes: the ice over it shakes, its ridge splits");
    }

    private void ices(double dt) {
        if (sleep) {
            v *= Math.exp(-dt);
            turn *= Math.exp(-dt);
            if (!bedAsked
                    && sandy != null
                    && !Double.isNaN(sea)
                    && !stranded
                    && sunk > 0.9 * deepest) {
                bedAsked = true;
                sandy.bed(
                        new double[] {
                            pos.x, pos.z, yaw, sea, front, tail, ventA, ventL, wide, s, shape.seed
                        });
            }
            if ((breathes -= dt) <= 0) {
                breathes =
                        KinematicRig.lerp(n("breathFrom", 14), n("breathTo", 26), rng.nextDouble())
                                * q;
                show("breath", along(ventA, ventL, Double.isNaN(sea) ? pos.y : sea + 0.5), 1.4 * q);
            }
            return;
        }
        if (rising < 0) return;
        double t0 = rising;
        rising += dt / q;
        double t = rising, shakes = n("shakes", 2);
        v *= Math.exp(-2 * dt);
        turn *= Math.exp(-2 * dt);
        if (t < shakes) {
            if (rng.nextDouble() < 5 * dt)
                show(
                        "icequake",
                        along(
                                KinematicRig.lerp(tail * 0.5, front, rng.nextDouble()),
                                ventL * 0.6,
                                Double.isNaN(sea) ? pos.y : sea),
                        2.2 * q);
            return;
        }
        if (t0 < shakes) {
            Vector3d h = along(front - n("burstAt", 45) * s, 0, Double.isNaN(sea) ? pos.y : sea);
            double r = n("holeR", 18) * s;
            hole(h, r, n("holeDeep", 5));
            if (sandy != null) sandy.slabs(new double[] {h.x, h.z, r, sea, shape.seed + digs});
            show("icebreak", h, 3 * q);
            String no = surfaces();
            if (no != null) {
                log.accept("breaks out: " + icy(no) + ", so it breaches");
                rising = -1;
                breaches();
            } else log.accept("breaks out of the ice, head first");
            return;
        }
        if (!risen && lie == 2) {
            risen = true;
            riseAt = t;
            show("icebreak", along(front - 30 * s, 0, sea), 2.6 * q);
            crashes();
        }
        if (risen && t > riseAt + n("rears", 8)) {
            rising = -1;
            log.accept("lies with its back out of the ice");
        }
        if (!risen && (lie == 0 || t > 60)) rising = -1;
    }

    private double rears() {
        return ice && rising >= 0 && risen
                ? -deg(n("breakPitch", 18)) * KinematicRig.bump((rising - riseAt) / n("rears", 8))
                : 0;
    }
}
