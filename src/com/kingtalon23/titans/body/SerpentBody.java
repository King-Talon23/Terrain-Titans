package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.SnakeLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.SnakeStrike;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.CentipedeShape;
import com.kingtalon23.titans.shape.SerpentineShape;
import com.kingtalon23.titans.shape.SnakeShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.world.BaseProtectionRules;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public class SerpentBody extends TitanBody {
    final SerpentineShape g;
    final double s, q;
    private final int n;
    private final Vector3d[] as, at;
    private final double[] len, rise, sunk, sinkV, wait, list;
    private final Quaterniond[] own, turn;
    private final Bone[] seg, jaws;
    @Nullable private final Bone tongue;
    @Nullable private final Bone[][] legs;
    private final Vector3d tongueIn = new Vector3d();
    private final int heart;
    private final double[] back;
    private final Vector3d rootOff;
    private final List<Member> members = new ArrayList<>();
    final Random rng;
    private static final int FREE = 6;

    private final double step;
    private final double[] tx = new double[512],
            tz = new double[512],
            low = new double[512],
            off = new double[512],
            over = new double[512],
            side = new double[512],
            over0 = new double[512];
    private int count;
    private final Vector3d tip = new Vector3d();
    private double gone;
    private double dropVelocity, dropStart;
    private double tipLow, tipOff, tipOver, tipOver0, tipSide, landAhead, sideAhead, overAhead;
    private final Spring lift = new Spring(), tilt = new Spring();
    private double heading, base, phase, swing = 1, way;
    public double v;
    private double time, steer, nextSteer, blocked, nextOver, nextDust;
    private final Spring pace = new Spring();

    public boolean rests;
    public double rears;
    private boolean coils;
    private double coiled;
    private int round = 1;
    private boolean held;
    private double cleared, trailed, stirs;
    @Nullable private Vector3d[] felled;
    private int fells;
    private double flicks = 3, flick = 9;

    private enum Sleep {
        NO,
        BEDS,
        SLEEPS,
        WAVE,
        RISES,
        LOOKS
    }

    private Sleep sleep = Sleep.NO;
    private double slept, stir, stirTo, stirred, gap;
    private int hill, lifted, cleans = -1;
    private boolean bedded, fresh;
    private final Vector3d who = new Vector3d();
    private boolean knows;
    private final double[] soils, offs;
    private final double[] lifts;

    enum Under {
        NO,
        GOES,
        IS,
        COMES
    }

    Under under = Under.NO;
    double from;
    private double coasts;
    boolean stays;
    private boolean burst;
    @Nullable Vector3d exit;
    @Nullable Vector3d roam;
    boolean arches;
    private double bowTo = -1e9, hush;
    private boolean shut;
    private double bored, belly, shift, nextOld;
    private double trod = -1e9;
    @Nullable private double[] old;

    private record Bore(
            boolean fills,
            double way,
            Vector3d at,
            Vector3d dir,
            double sill,
            double grows,
            double length,
            double land) {}

    private final java.util.ArrayDeque<Bore> bores = new java.util.ArrayDeque<>();
    private final Spring up = new Spring(),
            aside = new Spring(),
            nod = new Spring(),
            gape = new Spring();
    private double mouth, mouthFor, hold, stares;

    @Nullable private SnakeStrike act;
    private Ground land = (x, z, y) -> Double.NaN;
    @Nullable private Vector3d ring;
    private int ringFrom;
    private double ringRound, tight = 1;
    private static final double RING = 19.5;
    private final double[] wave = new double[3];
    private final Spring writhe = new Spring();
    private double writhes;
    private int parts = -1;
    private double longNow;
    private boolean dying;
    private double died, dyingFor;

    public SerpentBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "head");
        g = (SerpentineShape) shape;
        s = scale;
        q = Math.sqrt(s);
        step = s;
        TitanShape.V[] m = g.spine();
        n = m.length;
        heart = g.heart;
        as = new Vector3d[n];
        at = new Vector3d[n];
        len = new double[n];
        rise = new double[n];
        sunk = new double[n];
        sinkV = new double[n];
        wait = new double[n];
        list = new double[n];
        lifts = new double[n];
        soils = new double[n];
        offs = new double[n];
        own = new Quaterniond[n];
        turn = new Quaterniond[n];
        for (int i = 0; i < n; i++) {
            as[i] = v(m[i]);
            at[i] = new Vector3d();
            rise[i] = as[i].y;
        }
        for (int i = 0; i < n - 1; i++) {
            len[i] = as[i].distance(as[i + 1]);
            own[i] = frame(new Vector3d(as[i]).sub(as[i + 1]), 0).conjugate();
            turn[i] = new Quaterniond();
        }
        back = new double[(int) (g.longest() / step) + 1];
        for (int i = 0, j = 0; i < back.length; i++) {
            double d = i * step, sum = 0;
            j = 0;
            while (j < n - 2 && sum + len[j] < d) sum += len[j++];
            back[i] =
                    Math.min(
                            g.crest() * s,
                            0.96
                                    * KinematicRig.lerp(
                                            g.back(j),
                                            g.back(j + 1),
                                            KinematicRig.clamp((d - sum) / len[j], 0, 1))
                                    * (1
                                            - KinematicRig.ease(
                                                    KinematicRig.clamp(
                                                            (d - sum) / len[j]
                                                                    - (j < n - 2 ? 9 : 0),
                                                            0,
                                                            1))));
        }
        seg = new Bone[g.names.length];
        for (int i = 0; i < seg.length; i++) seg[i] = bone.apply(g.names[i]);
        jaws = new Bone[g.jaws().size()];
        for (int i = 0; i < jaws.length; i++) jaws[i] = bone.apply(g.jaws().get(i).name());
        tongue = bone.apply("tongue");
        Bone[][] lg = null;
        if (shape instanceof CentipedeShape) {
            boolean hasLegs = false;
            for (TitanShape.Part p : g.parts)
                if (p.name.equals("leg_l0")) {
                    hasLegs = true;
                    break;
                }
            if (hasLegs) {
                lg = new Bone[CentipedeShape.SEGS][2];
                for (int i = 0; i < CentipedeShape.SEGS; i++) {
                    lg[i][0] = bone.apply("leg_l" + i);
                    lg[i][1] = bone.apply("leg_r" + i);
                }
            }
        }
        legs = lg;
        for (TitanShape.Part p : g.parts)
            if (p.name.equals("tongue")) tongueIn.set(v(g.joint(p).sub(g.joint(p.parent))));
        rootOff = v(g.joint(g.parts.get(0))).sub(as[heart + 2]);
        rng = new Random(seed * 41 + 13);
        Bone[] neck = new Bone[heart], tail = new Bone[seg.length - 1 - heart];
        for (int i = 0; i < neck.length; i++) neck[i] = seg[heart - 1 - i];
        for (int i = 0; i < tail.length; i++) tail[i] = seg[heart + 1 + i];
        members.add(new Member("tail", tail, null, 0, false, true));
        members.add(new Member("front", neck, null, 0, false, true));
        members.add(new Member("jaw", jaws, null, 0, false, true));
        learn = new CombatLearning(this, seed);
    }

    private static Vector3d v(TitanShape.V p) {
        return new Vector3d(p.x(), p.y(), p.z());
    }

    private static Quaterniond frame(Vector3d dir, double lean) {
        Vector3d z = new Vector3d(dir).normalize(), x = new Vector3d(0, 1, 0).cross(z);
        if (x.lengthSquared() < 1e-6) x.set(1, 0, 0);
        x.normalize();
        Quaterniond r =
                new Quaterniond().setFromNormalized(new Matrix3d(x, new Vector3d(z).cross(x), z));
        return lean == 0 ? r : r.rotateZ(lean);
    }

    @Override
    public double yaw() {
        return heading;
    }

    @Override
    public Vector3d centre() {
        return tip;
    }

    @Override
    public Vector3d middle() {
        return root.pos;
    }

    @Override
    public Vector3d face() {
        return new Vector3d(at[0]);
    }

    @Override
    public Vector3d hips() {
        return new Vector3d(at[last()]);
    }

    @Override
    public double groundY() {
        return tipLow + tipOff + tipOver;
    }

    @Override
    public double low(Vector3d a) {
        return a.y;
    }

    @Override
    public double speed() {
        return v;
    }

    @Override
    public double climbs() {
        return 26;
    }

    @Override
    public double usual(double y) {
        return Double.NaN;
    }

    @Override
    public double follows() {
        return 14 + 20 * s;
    }

    @Override
    public double followSlack() {
        return 10 * s;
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
        return "bite";
    }

    @Override
    public double off(Vector3d a) {
        double d = 1e9;
        for (int i = first(); i <= last(); i++)
            d = Math.min(d, Math.hypot(a.x - at[i].x, a.z - at[i].z));
        return d;
    }

    @Override
    public double effort() {
        return v / (8 * q);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new SnakeLife(mind, this, around, seed);
    }

    @Override
    public boolean canSubmerge() {
        if (!started) return false;
        for (int i = first(); i <= last(); i++) if (offs[i] < -0.25 * g.back(i)) return true;
        return false;
    }

    private int near(double x, double y, double z) {
        int best = first();
        double d = 1e18;
        for (int i = first(); i <= last(); i++) {
            double e = at[i].distanceSquared(x, y, z);
            if (e < d) {
                d = e;
                best = i;
            }
        }
        return best;
    }

    @Override
    public double soil(Vector3d a) {
        int i = near(a.x, a.y, a.z);
        return offs[i] < -0.25 * g.back(i) ? soils[i] : Double.NaN;
    }

    @Override
    public boolean occupiesBlock(double x, double y, double z) {
        int i = near(x, y, z);
        for (int j = Math.max(first(), i - 1); j < Math.min(last(), i + 1); j++) {
            Vector3d a = at[j], b = at[j + 1];
            double dx = b.x - a.x,
                    dy = b.y - a.y,
                    dz = b.z - a.z,
                    u =
                            KinematicRig.clamp(
                                    ((x - a.x) * dx + (y - a.y) * dy + (z - a.z) * dz)
                                            / Math.max(1e-6, dx * dx + dy * dy + dz * dz),
                                    0,
                                    1);
            double h = KinematicRig.lerp(g.back(j), g.back(j + 1), u),
                    px = x - a.x - dx * u,
                    py = y - a.y - dy * u,
                    pz = z - a.z - dz * u,
                    flat = (px * px + pz * pz) / (g.broad() * g.broad() * h * h),
                    up = py / (0.5 * h);
            if (flat + up * up < 1) return true;
        }
        return false;
    }

    @Override
    public boolean hidden() {
        return under == Under.IS;
    }

    @Override
    public boolean ready() {
        return started && v < 0.3 && under == Under.NO && !rests && act == null && writhes <= 0;
    }

    @Override
    public boolean standing() {
        return ready();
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
        for (Bone b : seg) if (!b.alive()) return false;
        return head.alive();
    }

    @Override
    public Fall falls(Member lost) {
        return new Fall(false, false, "thrashes");
    }

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        return switch (m.name) {
            case "bite" -> !head.alive() ? "it has no head" : null;
            case "burst", "breach" -> !head.alive() ? "it has no head to come up with" : null;
            case "squeeze" ->
                    !head.alive()
                            ? "it does not see round what"
                            : last() < heart + 4 ? "it is too short for that" : null;
            case "tail" -> last() - pivot() < 3 ? "it has no tail left" : null;
            default -> null;
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d a) {
        sleep = Sleep.NO;
        halt();
        calm();
        held = false;
        hasLook = false;
        ring = null;
        tight = 1;
        return act = new SnakeStrike(this, m, a);
    }

    @Override
    public boolean fits(MoveLibrary.Move m, Vector3d a, Vector3d moves) {
        boolean rises = m.name.equals("burst") || m.name.equals("breach");
        if (!started
                || act != null
                || under != Under.NO && !(rises && lurksBelow())
                || writhes > 0
                || dying
                || cannot(m) != null) return false;
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(a);
        double fast = moves.length();
        switch (m.name) {
            case "bite":
                {
                    Vector3d b = at[FREE], bb = at[FREE + 1];
                    double d = Math.hypot(then.x - b.x, then.z - b.z) / s,
                            w =
                                    Math.abs(
                                            KinematicRig.wrap(
                                                    Math.atan2(then.x - b.x, then.z - b.z)
                                                            - Math.atan2(b.x - bb.x, b.z - bb.z)));
                    return d > m.near
                            && d < m.far - 14 * w * w
                            && Math.toDegrees(w) < m.angle
                            && v < 13 * q
                            && Math.abs(then.y - (b.y - rise[FREE])) < 22 * s;
                }
            case "tail":
                {
                    int p = pivot();
                    double d = Math.hypot(then.x - at[p].x, then.z - at[p].z),
                            w = Math.abs(swings(then));
                    return v < 10 * q
                            && d > m.near * s
                            && d < 0.96 * tail() + 3 * s
                            && Math.toDegrees(w) < m.angle
                            && Math.toDegrees(w) > 8
                            && Math.abs(then.y - at[p].y + rise[p]) < 14 * s
                            && near(then, p, last()) > 4 * s;
                }
            case "squeeze":
                {
                    double d = Math.hypot(then.x - tip.x, then.z - tip.z) / s;
                    if (d < m.near || d > m.far || fast > 5 || coasts > 0) return false;
                    for (int i = 0; i < 8; i++) {
                        double h =
                                land.top(
                                        a.x + Math.sin(i * Math.PI / 4) * RING * s,
                                        a.z + Math.cos(i * Math.PI / 4) * RING * s,
                                        a.y + 4);
                        if (Double.isNaN(h) || Math.abs(h - a.y) > 9 * s) return false;
                    }
                    return true;
                }
            case "burst":
            case "breach":
                {
                    double d = Math.hypot(then.x - tip.x, then.z - tip.z) / s,
                            h = land.top(a.x, a.z, a.y + 2);
                    return d < m.far
                            && fast < 7
                            && coasts <= 0
                            && !Double.isNaN(h)
                            && Math.abs(h - a.y) < 5;
                }
            case "thrash":
                return near(then, first(), last()) < m.far * s || near(a, first(), last()) < 11 * s;
            default:
                return false;
        }
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d a) {
        double d = off(a) / s;
        return switch (m.name) {
            case "bite" -> 1.5;
            case "tail" -> near(a, pivot(), last()) < 45 * s ? 1.8 : 0.4;
            case "squeeze" -> d > 10 ? 1 : 0.5;
            case "burst" -> d > 45 ? 1.8 : 0.6;
            case "thrash" -> d < 13 ? whole() ? 0.8 : 1.5 : head.alive() ? 0.02 : 0.6;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return m.name.equals("tail") || m.name.equals("thrash") ? 5 : 11;
    }

    public int first() {
        if (head.alive()) return 0;
        int i = 0;
        while (i < heart && !seg[i].alive()) i++;
        return i + 1;
    }

    public int last() {
        int i = heart;
        while (i + 1 < seg.length && seg[i + 1].alive()) i++;
        return i + 2;
    }

    public int pivot() {
        return Math.max(heart + 2, last() - 7);
    }

    private double tail() {
        double d = 0;
        for (int i = pivot(); i < last(); i++) d += len[i];
        return d;
    }

    private double swings(Vector3d a) {
        Vector3d p = at[pivot()], e = at[last()];
        return KinematicRig.wrap(
                Math.atan2(a.x - p.x, a.z - p.z) - Math.atan2(e.x - p.x, e.z - p.z));
    }

    public int tailBeside(Vector3d a) {
        return swings(a) >= 0 ? 1 : -1;
    }

    public int beside(Vector3d a) {
        return (a.x - tip.x) * Math.cos(heading) - (a.z - tip.z) * Math.sin(heading) >= 0 ? 1 : -1;
    }

    public double near(Vector3d p, int from, int to) {
        double d = 1e9;
        for (int i = from; i < to; i++)
            d = Math.min(d, CombatMoveSelector.toSegment(p, at[i], at[i + 1]));
        return d;
    }

    public Vector3d closest(Vector3d p) {
        Vector3d b = at[first()];
        for (int i = first(); i <= last(); i++)
            if (at[i].distanceSquared(p) < b.distanceSquared(p)) b = at[i];
        return new Vector3d(b);
    }

    public void rings(Vector3d round1, int side) {
        ring = new Vector3d(round1);
        round = side;
        ringRound = 0;
        ringFrom = count;
        tight = 1;
    }

    public void ringAt(Vector3d a) {
        if (ring != null) ring.set(a);
    }

    public double ringed() {
        return ringRound;
    }

    public void burstsAt(Vector3d a) {
        if (under == Under.COMES) return;
        stays = false;
        a = outside(a);
        exit = new Vector3d(a);
        super.makesFor(a.x, a.y, a.z, 0, 0);
    }

    public boolean bursting() {
        return under == Under.COMES;
    }

    public boolean breaks() {
        return under != Under.COMES && under != Under.GOES && under != Under.IS
                || under == Under.COMES && tipOff > -7 * s;
    }

    public void surfaces() {
        if (under == Under.NO || under == Under.COMES) return;
        stays = false;
        exit = outside(ahead(60));
        super.makesFor(exit.x, exit.y, exit.z, 0, 0);
    }

    public void letsGo() {
        ring = null;
    }

    private boolean strikesUp() {
        return act != null && act.rises() && !act.aborted();
    }

    public boolean holds() {
        return hush > 0;
    }

    double tipLand() {
        return tipLow;
    }

    boolean reaches(Vector3d a, boolean strikes) {
        return Math.abs(Math.hypot(a.x - tip.x, a.z - tip.z) - runUp(strikes) * s)
                        < (strikes ? 5 : 7) * s
                && Math.abs(KinematicRig.wrap(Math.atan2(a.x - tip.x, a.z - tip.z) - heading))
                        < (strikes || sleep == Sleep.RISES ? 0.45 : 0.3);
    }

    Vector3d tip() {
        return tip;
    }

    double way() {
        return heading;
    }

    public void gives() {}

    @Override
    public boolean dies() {
        if (!started) return false;
        sleep = Sleep.NO;
        if (act != null) {
            act.abort();
            act = null;
        }
        ring = null;
        calm();
        super.halt();
        coasts = 0;
        dying = true;
        died = dyingFor = 0;
        if (under != Under.NO) surfaces();
        shows.at("hiss", face(), 1.6 * q);
        log.accept("dies");
        return true;
    }

    public static double[] asleep(TitanShape shape, double[] lies) {
        double[] o = lies.clone();
        double s = shape.scale, d = 0;
        for (int i = 0; i < o.length / 3; i++) {
            if (i > 0)
                d +=
                        Math.hypot(lies[3 * i] - lies[3 * i - 3], lies[3 * i + 2] - lies[3 * i - 1])
                                / s;
            double x = 66 - d;
            o[3 * i + 1] +=
                    5 * s * KinematicRig.bump(x / 20) - 36 * s * KinematicRig.ease((x - 7) / 54);
        }
        return o;
    }

    public static double[] under(TitanShape shape, double[] lies) {
        double[] o = lies.clone();
        for (int i = 1; i < o.length; i += 3)
            o[i] -= ((SerpentineShape) shape).deep() * shape.scale;
        return o;
    }

    private void ends(double dt) {
        if ((dyingFor += dt) > 25) died = 99;
        if (under != Under.NO || coasts > 0 && died == 0 && dyingFor < 20) return;
        died += dt;
        rears = died < 1.3 * q ? 1 : 0;
        if (died < 2.8 * q) writhes = Math.max(writhes, 0.1);
        opens(1, 0.5);
        if (died > 2.9 * q && !rests) {
            rests = true;
            for (int i = 0; i < n; i++) wait[i] = 0.06 * i * q;
            shows.at("cloud", new Vector3d(at[1]), 1.6 * q);
        }
    }

    @Override
    public boolean dead() {
        return died > 5.6 * q;
    }

    @Override
    public TitanAttack start(ImprovisedAttacks.Plan p, Vector3d a) {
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
    public String posture() {
        if (sleep != Sleep.NO)
            return switch (sleep) {
                case BEDS -> "going to sleep, its head into the ground";
                case SLEEPS -> stir > 0.1 ? "asleep, but it stirs" : "asleep, a ridge of hills";
                case WAVE -> "waking, hill after hill";
                case RISES ->
                        under == Under.COMES
                                ? "breaking out of the ground"
                                : "coming, under the ground";
                default -> "up, its head high";
            };
        if (under != Under.NO)
            return switch (under) {
                case GOES -> "going under";
                case IS -> "under the ground";
                default -> "coming out";
            };
        return coils
                ? coiling() ? "coiling up" : "coiled up"
                : rests
                        ? "lying like hills"
                        : v > 11 * q
                                ? "racing"
                                : v > 0.5 ? "crawling" : up.x > 0.6 ? "reared up" : "lying";
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %.0f blocks long, %s",
                posture(), v, longNow > 0 ? longNow : g.longest(), learn.status());
    }

    public Vector3d[] joints() {
        return at;
    }

    @Override
    @Nullable
    public double[] posed() {
        if (!started) return null;
        double[] o = new double[3 * n];
        for (int i = 0; i < n; i++) {
            o[3 * i] = Math.round(at[i].x * 100) / 100.0;
            o[3 * i + 1] = Math.round((at[i].y + sunk[i]) * 100) / 100.0;
            o[3 * i + 2] = Math.round(at[i].z * 100) / 100.0;
        }
        return o;
    }

    private static double land(Ground ground, double x, double z, double near, double s) {
        double h = ground.top(x, z, near);
        for (int i = 1; i < 5 && Double.isNaN(h); i++) h = ground.top(x, z, near - i * 48 * s);
        return h;
    }

    public static double[] laid(
            TitanShape shape, double x, double z, double yaw, double near, Ground ground) {
        SerpentineShape g = (SerpentineShape) shape;
        TitanShape.V[] m = g.spine();
        double s = g.scale, d = 0, y = near;
        double[] o = new double[3 * m.length];
        Random r = new Random(g.seed * 17 + 3);
        double turn = r.nextBoolean() ? 1 : -1, late = r.nextDouble() * 1.5, px = x, pz = z;
        for (int i = 0; i < m.length; i++) {
            if (i > 0) {
                double l = m[i - 1].sub(m[i]).len(),
                        h =
                                yaw
                                        + turn
                                                * 0.5
                                                * Math.sin(late + (d + l / 2) / (12.5 * s))
                                                * Math.min(1, d / (25 * s));
                px -= Math.sin(h) * l;
                pz -= Math.cos(h) * l;
                d += l;
            }
            double h = land(ground, px, pz, y, s);
            if (!Double.isNaN(h)) y = h;
            o[3 * i] = px;
            o[3 * i + 1] = y + m[i].y();
            o[3 * i + 2] = pz;
        }
        return o;
    }

    public static double[] extent(double[] lies) {
        double[] o = {0, 0, 1e9, -1e9, 0};
        int n = lies.length / 3;
        for (int i = 0; i < n; i++) {
            o[0] += lies[3 * i] / n;
            o[1] += lies[3 * i + 2] / n;
            o[2] = Math.min(o[2], lies[3 * i + 1]);
            o[3] = Math.max(o[3], lies[3 * i + 1]);
        }
        for (int i = 0; i < n; i++)
            o[4] = Math.max(o[4], Math.hypot(lies[3 * i] - o[0], lies[3 * i + 2] - o[1]));
        return o;
    }

    public static double lives(double scale) {
        return 420 * Math.max(1, scale);
    }

    public static Map<String, Bone> pose(TitanShape shape, double[] lies) {
        SerpentineShape g = (SerpentineShape) shape;
        Map<String, Bone> all = new LinkedHashMap<>();
        for (TitanShape.Part p : g.parts) {
            TitanShape.V j = g.joint(p), o = p.parent == null ? null : j.sub(g.joint(p.parent));
            all.put(
                    p.name,
                    new Bone(
                            p.name,
                            p.parent == null ? null : all.get(p.parent.name),
                            o == null ? new Vector3d() : v(o),
                            new Quaterniond(),
                            () -> true));
        }
        SerpentBody k = (SerpentBody) g.kind.live().of(shape, all::get, g.seed);
        for (int i = 0; i < k.n; i++) k.at[i].set(lies[3 * i], lies[3 * i + 1], lies[3 * i + 2]);
        for (int i = 1; i < k.n; i++) {
            Vector3d d = new Vector3d(k.at[i]).sub(k.at[i - 1]);
            k.at[i]
                    .set(k.at[i - 1])
                    .add(
                            d.lengthSquared() < 1e-6
                                    ? new Vector3d(0, 0, -k.len[i - 1])
                                    : d.normalize(k.len[i - 1]));
        }
        k.bones();
        return all;
    }

    private void begins(Ground ground) {
        Quaterniond[] r = new Quaterniond[n];
        r[heart + 1] = new Quaterniond(root.rot);
        for (int i = heart - 1; i >= 0; i--) {
            if (seg[i].alive()) seg[i].follow();
            r[i + 1] = new Quaterniond(seg[i].alive() ? seg[i].rot : r[i + 2]);
        }
        for (int i = heart + 1; i < seg.length; i++) {
            if (seg[i].alive()) seg[i].follow();
            r[i + 1] = new Quaterniond(seg[i].alive() ? seg[i].rot : r[i]);
        }
        r[0] =
                head.alive()
                        ? new Quaterniond(head.parent.rot).mul(head.local)
                        : new Quaterniond(r[1]);
        at[heart + 2].set(root.pos).sub(root.rot.transform(new Vector3d(rootOff)));
        for (int i = heart + 1; i >= 0; i--)
            at[i].set(r[i].transform(new Vector3d(as[i]).sub(as[i + 1]))).add(at[i + 1]);
        for (int i = heart + 3; i < n; i++)
            at[i].set(r[i - 1].transform(new Vector3d(as[i]).sub(as[i - 1]))).add(at[i - 1]);
        count = 0;
        List<Vector3d> p = new ArrayList<>();
        Vector3d end = new Vector3d(at[n - 1]).sub(at[n - 2]);
        end.y = 0;
        end.normalize(30 * s);
        p.add(new Vector3d(at[n - 1]).sub(0, rise[n - 1], 0).add(end));
        for (int i = n - 1; i >= 0; i--) p.add(new Vector3d(at[i]).sub(0, rise[i], 0));
        Vector3d last = null;
        double left = 0;
        for (int i = 0; i + 1 < p.size(); i++) {
            Vector3d a = p.get(Math.max(0, i - 1)),
                    b = p.get(i),
                    c = p.get(i + 1),
                    d = p.get(Math.min(p.size() - 1, i + 2));
            int m = (int) Math.ceil(b.distance(c) / step * 4);
            for (int j = 0; j < m; j++) {
                double u = j / (double) m;
                Vector3d x = new Vector3d();
                for (int e = 0; e < 3; e++)
                    x.setComponent(
                            e,
                            0.5
                                    * (2 * b.get(e)
                                            + (c.get(e) - a.get(e)) * u
                                            + (2 * a.get(e)
                                                            - 5 * b.get(e)
                                                            + 4 * c.get(e)
                                                            - d.get(e))
                                                    * u
                                                    * u
                                            + (3 * b.get(e) - a.get(e) - 3 * c.get(e) + d.get(e))
                                                    * u
                                                    * u
                                                    * u));
                if (last != null) left += Math.hypot(x.x - last.x, x.z - last.z);
                if (last == null || left >= step) {
                    left = last == null ? 0 : left - step;
                    put(x.x, x.z, x.y, 0, 0, 0);
                }
                last = x;
            }
        }
        Vector3d f = p.get(p.size() - 1);
        tip.set(f.x, 0, f.z);
        gone = 0;
        heading = base = Math.atan2(at[0].x - at[1].x, at[0].z - at[1].z);
        phase = 0;
        double[] h = new double[count];
        double y = f.y;
        for (int i = count - 1; i >= 0; i--) {
            double t = land(ground, tx[i], tz[i], low[i] < y - 12 * s ? y : low[i], s);
            for (int k = 0; k < 12 && t - low[i] > 12 * s; k++) {
                double u = land(ground, tx[i], tz[i], t + 1, s);
                if (!(u > t + 0.5)) break;
                t = u;
            }
            if (!Double.isNaN(t)) y = t;
            h[i] = y;
        }
        int w = (int) Math.round(5 * s / step) + 1;
        for (int i = 0; i < count; i++) {
            double sum = 0, all = 0;
            for (int j = -w; j <= w; j++) {
                int k = i + j < 0 || i + j >= count ? i : i + j;
                double e = w + 1 - Math.abs(j);
                sum += e * h[k];
                all += e;
            }
            double land = sum / all, d = low[i] - land;
            low[i] = land;
            if (d < -9 * s) off[i] = d;
            else over[i] = over0[i] = d;
        }
        tipLow = landAhead = low[count - 1];
        tipOff = off[count - 1];
        tipOver = overAhead = over[count - 1];
        tipSide = sideAhead = 0;
        lift.set(tipLow);
        tilt.set(0);
        under = tipOff < -15 * s ? Under.IS : Under.NO;
        stays = under == Under.IS;
        from = way - 62 * s;
        burst = false;
        v = 0;
        pace.set(0);
        up.set(0);
        aside.set(0);
        nod.set(0);
        gape.set(0);
        swing = 0;
        coils = false;
        started = true;
        trod = -1e9;
        bored = way;
        belly = tipLow + tipOff;
        bores.clear();
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        boolean moved = !hasGoal || Math.hypot(goal.x - x, goal.z - z) > 0.01;
        super.makesFor(x, y, z, keep, extra);
        held = false;
        sleep = Sleep.NO;
        if (moved) {
            wakes();
            coils = false;
            blocked = 0;
            if (under != Under.NO) {
                stays = false;
                exit = new Vector3d(x, y, z);
            }
        }
    }

    private void wakes() {
        held = false;
        if (!rests) return;
        rests = false;
        for (int i = 0; i < n; i++) wait[i] = 0.16 * i * q;
        shows.at("dig", new Vector3d(at[1].x, tipLow + 0.4, at[1].z), q);
    }

    @Override
    public void stops() {
        if (sleeping()) return;
        sleep = Sleep.NO;
        calm();
        halt();
        coasts = 0;
        held = true;
    }

    public void free() {
        held = false;
    }

    public void calm() {
        if (sleep != Sleep.NO) return;
        wakes();
        rears = 0;
        coils = false;
        mouthFor = 0;
        hold = 0;
        stares = 0;
    }

    public void lieDown() {
        held = false;
        super.halt();
        rears = 0;
        coils = false;
        if (!rests) {
            rests = true;
            for (int i = 0; i < n; i++) wait[i] = 0.1 * i * q;
        }
    }

    public void coil() {
        calm();
        super.halt();
        coils = true;
        coiled = 0;
        round = rng.nextBoolean() ? 1 : -1;
        BaseProtectionRules.Base b = ban == null ? null : ban.nearest(tip.x, tip.z);
        if (b != null && ban.far(tip.x, tip.z) < 60 * s)
            round = KinematicRig.wrap(Math.atan2(b.x() - tip.x, b.z() - tip.z) - base) > 0 ? -1 : 1;
    }

    public boolean coiling() {
        return coils && coiled < g.longest() * 0.98;
    }

    public void opens(double wide, double seconds) {
        mouth = wide;
        mouthFor = seconds;
    }

    public void dive(@Nullable Vector3d to) {
        sleep = Sleep.NO;
        calm();
        if (to != null) to = outside(to);
        exit = to == null ? null : new Vector3d(to);
        stays = to == null;
        if (under == Under.NO) {
            under = Under.GOES;
            from = way;
            burst = false;
        }
        if (to != null) super.makesFor(to.x, to.y, to.z, 0, 0);
        else super.halt();
    }

    public boolean below() {
        return under != Under.NO;
    }

    @Override
    public void stays() {
        if (under == Under.NO) {
            calm();
            halt();
        }
    }

    @Override
    public double nearly() {
        return 20 * s;
    }

    @Override
    public boolean going() {
        return hasGoal || under != Under.NO && !stays;
    }

    @Override
    public void leavesFor(Vector3d p) {
        calm();
        super.leavesFor(p);
    }

    @Override
    public void turnsTo(Vector3d a) {
        if (under != Under.NO) return;
        rears = Math.max(rears, 0.42);
        look.set(a).add(0, 1.4, 0);
        hold = stares = 8 * q;
    }

    @Override
    public void warnsFrom(Vector3d a) {
        if (under != Under.NO) return;
        turnsTo(a);
        rears = 1;
        opens(1, 2 * q);
        shows.at("hiss", head.pos, q);
    }

    @Override
    public void eases() {
        if (under == Under.NO) calm();
    }

    @Override
    public String cues() {
        return "up, look, coil, ridge, yawn, run, dive, under, out, sleep, wake";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        sprint = false;
        held = false;
        if (what.equals("wake")) {
            if (!sleeping()) return "is not asleep";
            rouse(by);
            return "wakes, hill after hill";
        }
        if (what.equals("sleep"))
            return asleep()
                    ? "is asleep already"
                    : beds()
                            ? "goes to sleep here, its head in the ground"
                            : "cannot lie down to sleep here: "
                                    + (under != Under.NO
                                            ? "it is in the ground"
                                            : act != null ? "it strikes" : "there is water");
        if (asleep()) {
            if (under != Under.NO && !what.equals("out")) return "is asleep; \"wake\" wakes it";
            sleep = Sleep.NO;
            wakes();
        }
        if (under != Under.NO && !List.of("out", "dive", "under").contains(what))
            return List.of("up", "look", "coil", "ridge", "yawn", "run").contains(what)
                    ? "is under the ground; \"out\" brings it up"
                    : null;
        switch (what) {
            case "up":
            case "look":
                {
                    calm();
                    halt();
                    rears = what.equals("up") ? 1 : 0.42;
                    hold = 12 * q;
                    if (by != null) {
                        look.set(by);
                        stares = hold;
                    }
                    return what.equals("up") ? "rears up" : "lifts its head and looks";
                }
            case "coil":
                coil();
                return "coils up";
            case "ridge":
                lieDown();
                return "lies down among the hills";
            case "yawn":
                wakes();
                opens(1, 2.2 * q);
                return "opens its jaw";
            case "run":
                calm();
                if (!hasGoal) {
                    Vector3d to = ahead(160);
                    go(to.x, to.y, to.z, 0, 0);
                }
                sprint = true;
                return "races ahead";
            case "dive":
                {
                    Vector3d to = ahead(150);
                    dive(to);
                    return "dives into the ground and comes out again near "
                            + TitanEngine.formatVector(to);
                }
            case "under":
                dive((Vector3d) null);
                return "goes under the ground and stays there";
            case "out":
                {
                    if (under == Under.NO) return "is not under the ground";
                    Vector3d to = by == null ? ahead(70) : new Vector3d(tip).sub(by);
                    if (by != null) {
                        to.y = 0;
                        if (to.lengthSquared() < 1) to.set(0, 0, 1);
                        to.normalize(40 * s).add(by);
                    }
                    stays = false;
                    exit = to;
                    super.makesFor(to.x, to.y, to.z, 0, 0);
                    return "comes out of the ground near " + TitanEngine.formatVector(to);
                }
            default:
                return null;
        }
    }

    public Vector3d ahead(double far) {
        return new Vector3d(
                tip.x + Math.sin(base) * far * s, tip.y, tip.z + Math.cos(base) * far * s);
    }

    @Override
    public boolean asleep() {
        return sleep != Sleep.NO || bedded;
    }

    @Override
    public boolean sleeping() {
        return sleep == Sleep.SLEEPS || sleep == Sleep.BEDS || bedded;
    }

    public boolean unseen() {
        return fresh;
    }

    public void bedded(boolean first) {
        bedded = true;
        fresh = first;
    }

    public boolean waitsBelow() {
        return under == Under.IS && stays && sleep == Sleep.NO && v < 0.05;
    }

    public boolean beds() {
        if (!started
                || dying
                || act != null
                || under != Under.NO
                || asleep()
                || water != null && !Double.isNaN(water.surface(tip.x, tip.z, tipLow + 1)))
            return false;
        calm();
        super.halt();
        coasts = 0;
        under = Under.GOES;
        from = way;
        burst = false;
        stays = true;
        exit = null;
        sleep = Sleep.BEDS;
        slept = 0;
        return true;
    }

    @Override
    public void stirs(double more) {
        stirTo = KinematicRig.clamp(more, 0, 1);
    }

    @Override
    public void rouse(@Nullable Vector3d at) {
        if (at != null) {
            who.set(at);
            knows = true;
        }
        if (!sleeping() || bedded) return;
        if (at == null) knows = false;
        sleep = Sleep.WAVE;
        slept = 0;
        rests = false;
        stirTo = 0;
        coasts = 0;
        hill = last();
        while (hill > first() && !deep(hill - 1)) hill--;
        gap = KinematicRig.clamp(3.4 * q / Math.max(1, last() - hill), 0.06 * q, 0.34 * q);
        for (int i = 0; i < n; i++) wait[i] = i < hill ? 0 : Math.max(0, last() - i) * gap;
        lifted = last() + 1;
        log.accept(
                "wakes: "
                        + (last() - hill + 1)
                        + " hills lift, one every "
                        + String.format("%.2f", gap)
                        + " s");
    }

    private boolean deep(int i) {
        double y = at[i].y + sunk[i] - rise[i], h = land.top(at[i].x, at[i].z, y + 12 * s);
        return !Double.isNaN(h) && y < h - 9 * s;
    }

    private Vector3d foot(int i) {
        double y = at[i].y + sunk[i] - rise[i], h = land.top(at[i].x, at[i].z, y + 4 * s);
        return new Vector3d(at[i].x, Double.isNaN(h) ? y : h, at[i].z);
    }

    private double along(int i) {
        int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
        return Math.atan2(at[a].x - at[b].x, at[a].z - at[b].z);
    }

    private void sleeps(double dt) {
        if (bedded) {
            bedded = false;
            if (under == Under.IS) {
                sleep = Sleep.SLEEPS;
                rests = true;
                java.util.Arrays.fill(wait, 0);
                for (int i = 0; i < n; i++) sunk[i] = low(i);
                if (fresh) {
                    cleans = 2 * n - 2;
                    boresBed();
                }
            } else beds();
        }
        if (cleans >= 0) {
            int i = cleans / 2, j = Math.min(n - 1, i + cleans % 2);
            if (!deep(i))
                digs.clears(
                        new Vector3d(at[i]).lerp(at[j], 0.5).sub(0, rise[i] - sunk[i], 0),
                        Math.max(2 * s, 0.8 * g.back(i)),
                        g.back(i));
            if (--cleans < 0) fresh = false;
        }
        if (sleep != Sleep.WAVE) for (int i = 0; i < n; i++) lifts[i] *= Math.exp(-3 / q * dt);
        stir +=
                KinematicRig.clamp(
                        (sleep == Sleep.SLEEPS ? stirTo : 0) - stir, -0.5 * dt / q, 0.5 * dt / q);
        slept += dt;
        switch (sleep) {
            case BEDS -> {
                if (under == Under.IS && v < 0.05) {
                    lieDown();
                    sleep = Sleep.SLEEPS;
                    slept = 0;
                    log.accept("sleeps");
                }
            }
            case SLEEPS -> {
                if (stir > 0.05 && (stirred -= dt) <= 0) {
                    stirred = (2.4 - 1.3 * stir) * q;
                    int best = -1;
                    double most = 0;
                    for (int i = first(); i <= last(); i++) {
                        double c = crest(i);
                        if (c > most && !deep(i)) {
                            most = c;
                            best = i;
                        }
                    }
                    if (best >= 0)
                        digs.lifts(foot(best), along(best), 0.75 * g.back(best), 0.15 + 0.3 * stir);
                }
            }
            case WAVE -> {
                for (int i = hill; i <= last(); i++)
                    lifts[i] =
                            2.3 * s * KinematicRig.bump((slept - (last() - i) * gap) / (1.5 * q));
                while (lifted > hill && slept >= (last() - lifted + 1) * gap) {
                    lifted--;
                    digs.lifts(
                            foot(lifted),
                            along(lifted),
                            0.8 * g.back(lifted),
                            0.4 + 0.6 * (last() - lifted) / Math.max(1.0, last() - hill));
                }
                if (slept > (last() - hill) * gap + 0.7 * q) {
                    sleep = Sleep.RISES;
                    slept = 0;
                    nextExit = 0;
                }
            }
            case RISES -> {
                double d = (way - from) / s;
                if (under == Under.IS && (nextExit -= dt) <= 0) {
                    nextExit = 0.3;
                    double to = exit == null ? 0 : Math.hypot(exit.x - tip.x, exit.z - tip.z);
                    if (exit == null || to < 33 * s || chosen.distance(who) > 18 * s + 6) {
                        chosen.set(who);
                        burstsAt(comesOut());
                    }
                }
                if (under == Under.COMES && d > 44) {
                    rears = 1;
                    hold = 0;
                }
                if (under == Under.COMES && d > 58 && mouthFor <= 0 && gape.x < 0.1) {
                    opens(1, 1.9 * q);
                    shows.at("hiss", face(), 1.6 * q);
                }
                if (slept > 40 * q) sleep = Sleep.NO;
            }
            case LOOKS -> {
                rears = 1;
                if (knows) {
                    look.set(who).add(0, 1.4, 0);
                    hasLook = true;
                }
                if (slept > 2.6 * q) {
                    sleep = Sleep.NO;
                    hold = 4 * q;
                    stares = knows ? hold : 0;
                }
            }
            default -> {}
        }
    }

    private double nextExit;
    private final Vector3d chosen = new Vector3d();

    private double crest(int i) {
        double a = Math.sin(time * 1.5 / q + i * 0.6);
        return a > 0 ? a * a : 0;
    }

    private double low(int i) {
        return 3.9 * s * (i < 2 ? 1.08 : 1) - 1.5 * s * stir * crest(i);
    }

    private Vector3d comesOut() {
        if (!knows) return ahead(75);
        Vector3d best = null;
        double least = 1e9;
        for (int r = 0; r < 4; r++)
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12,
                        far = (46 + 16 * r) * s,
                        x = who.x + Math.sin(a) * far,
                        z = who.z + Math.cos(a) * far,
                        in = a + Math.PI;
                double d = Math.hypot(x - tip.x, z - tip.z),
                        to = Math.atan2(x - tip.x, z - tip.z),
                        off = Math.abs(KinematicRig.wrap(to - heading)),
                        miss = Math.abs(KinematicRig.wrap(in - to));
                double cost =
                        0.5 * d / s
                                + 22 * miss
                                + 26 * Math.max(0, off - 0.3)
                                + 11 * r
                                + (d < 58 * s ? 3 * (58 - d / s) : 0);
                if (cost >= least) continue;
                double h = land.top(x, z, who.y + 8 * s);
                if (Double.isNaN(h)
                        || Math.abs(h - who.y) > 22 * s
                        || water != null && !Double.isNaN(water.surface(x, z, h + 1))) continue;
                least = cost;
                best = new Vector3d(x + Math.sin(to) * 11 * s, h, z + Math.cos(to) * 11 * s);
            }
        return best == null ? ahead(75) : best;
    }

    @Override
    void tick(double dt, Ground ground) {
        time += dt;
        tickFor = dt;
        if (!started) {
            begins(ground);
            java.util.Arrays.fill(lay, null);
            java.util.Arrays.fill(links, null);
        }
        learn.tick(dt);
        reflex.tick(dt, 1);
        land = ground;
        if (hold > 0 && (hold -= dt) <= 0) rears = 0;
        int now = 0;
        for (Bone b : seg) if (b.alive()) now++;
        if (head.alive()) now++;
        if (parts >= 0 && now < parts && !dying && sleep != Sleep.NO) {
            if (sleeping()) rouse(null);
        } else if (parts >= 0 && now < parts && !dying) {
            writhes = 2.2 * q;
            wakes();
            rears = 0;
            if (act != null) act.abort();
            log.accept(
                    "has lost "
                            + (parts - now)
                            + " pieces and throws itself about, "
                            + now
                            + " left");
        }
        if (now != parts) {
            longNow = 0;
            for (int i = 0; i < last(); i++) longNow += len[i];
        }
        parts = now;
        if (dying) ends(dt);
        if (act != null) {
            act.tick(dt);
            if (act.done) {
                act = null;
                ring = null;
            }
        }
        writhes -= dt;
        writhe.to(writhes > 0 ? 1 : 0, (writhes > 0 ? 5 : 2.5) / q, dt);
        double[] w0 = act == null ? null : act.wave();
        wave[0] = (w0 == null ? 0 : w0[0]) + Math.toRadians(30) * writhe.x;
        wave[1] = (w0 == null ? 0 : w0[1]) + 3.5 * s * writhe.x;
        wave[2] = (w0 == null ? 0 : w0[2]) + 4 * s * writhe.x;
        if (stares > 0) {
            stares -= dt;
            hasLook = true;
        }
        sleeps(dt);
        double priorY = tipLow;
        travels(dt, ground);
        if (under == Under.NO && !rests && act == null && !dying) {
            double floor = ground.top(tip.x, tip.z, priorY);
            if (g.kind != TitanSpecies.CENTIPEDE && water != null && Double.isFinite(floor)) {
                double surface = water.surface(tip.x, tip.z, floor + 1);
                if (Double.isFinite(surface)) floor = Math.max(floor, surface - 8 * s);
            }
            if (Double.isFinite(floor) && (dropVelocity < 0 || priorY - floor > 5 * s)) {
                if (dropVelocity == 0) dropStart = priorY;
                dropVelocity -= GroundPhysics.GRAVITY * dt;
                tipLow = Math.max(floor, priorY + dropVelocity * dt);
                if (tipLow == floor) {
                    dropVelocity = 0;
                    if (dropStart - floor > 4)
                        onGroundImpact.accept(dropStart - floor, new Vector3d(tip.x, floor, tip.z));
                }
                lift.set(tipLow);
                tip.y = groundY();
                if (count > 0 && gone < 1e-6) low[count - 1] = tipLow;
            }
        } else dropVelocity = 0;
        draws();
        crossing(dt);
        for (int i = 0; i < n; i++) {
            if ((wait[i] -= dt) > 0) continue;
            double to = rests ? low(i) : 0,
                    w = (rests ? stir > 0.05 ? 2.6 : 1.1 : sleep == Sleep.WAVE ? 3.4 : 2.2) / q,
                    e = Math.exp(-w * dt),
                    d = sunk[i] - to,
                    t = (sinkV[i] + w * d) * dt;
            sunk[i] = to + (d + t) * e;
            sinkV[i] = (sinkV[i] - w * t) * e;
        }
        settle(dt);
        dust(dt);
        if (mouthFor > 0) mouthFor -= dt;
        double open = Math.max(mouthFor > 0 ? mouth : 0, act == null ? 0 : act.jaws);
        gape.to(open, (act != null ? 24 : open > gape.x ? 7 : 5) / q, dt);
        bones();
    }

    private void travels(double dt, Ground ground) {
        double want = 0, far = hasGoal ? Math.hypot(goal.x - tip.x, goal.z - tip.z) : 0;
        if (hasGoal) {
            boolean there = far < (stopAt > 0 ? stopAt + (moving ? 0 : slack) : 5 * s);
            if (there && under == Under.NO) {
                moving = false;
                if (stopAt <= 0) {
                    hasGoal = false;
                    sprint = false;
                }
            } else {
                moving = true;
                want =
                        Math.min(
                                sprint && far > 25 * s ? 17 * speedScale() : 7.5 * speedScale(),
                                Math.sqrt(2 * 5 * Math.max(0.2, far - stopAt)));
            }
        } else moving = false;
        if (coiling()) want = Math.max(want, 8.5 * q);
        if (under != Under.NO) {
            double deep = (way - from) / s;
            if (under == Under.GOES && deep > 62) under = Under.IS;
            boolean all = under == Under.IS && deep > g.longest() / s + 62;
            if (under == Under.IS
                    && deep > 74
                    && !stays
                    && exit != null
                    && (hush > 0 || reaches(exit, strikesUp()))) {
                if (hush < stillFor()) hush += dt;
                else {
                    under = Under.COMES;
                    from = way;
                    burst = shut = false;
                    hush = 0;
                    arches = bows();
                }
            } else if (under == Under.COMES && sleep == Sleep.RISES && deep > 72) {
                under = Under.NO;
                exit = null;
                super.halt();
                coasts = 0;
                swing = 0;
                sleep = Sleep.LOOKS;
                slept = 0;
                log.accept("is up");
            } else if (under == Under.COMES && arches && deep > over()) {
                under = Under.IS;
                from = way - 62 * s;
                bowTo = way + longNow;
                arches = false;
                if (exit == null) stays = true;
                exit = null;
                super.halt();
            } else if (under == Under.COMES && deep > over()) {
                under = Under.NO;
                exit = null;
                super.halt();
                coasts = Math.max(20 * s, g.longest() - 70 * s);
                swing = 0;
            }
            want =
                    under == Under.IS && stays && roam != null
                            ? 14 * q
                            : under == Under.IS && stays && (all || sleep != Sleep.NO && deep > 66)
                                    ? 0
                                    : under == Under.COMES
                                            ? sleep == Sleep.RISES && deep > 50
                                                    ? Math.max(2, 17 - 0.75 * (deep - 50)) * q
                                                    : comes(deep) * q
                                            : all
                                                    ? 25 * q
                                                    : sleep == Sleep.RISES
                                                            ? 24 * q
                                                            : strikesUp() ? 21 * q : 14 * q;
        }
        if (under == Under.IS && sleep == Sleep.NO && !dying)
            want *=
                    KinematicRig.clamp(
                            1.25 - digs.behind() / ((strikesUp() ? 140 : 50) * s), 0.35, 1);
        if (blocked > 0 && hasGoal && under == Under.NO) want = Math.min(want, 2.5 * q);
        if (coasts > 0 && under == Under.NO)
            want = Math.max(want, Math.min(10 * q, 0.6 * coasts / s + 1));
        if (up.x > 0.3 && under == Under.NO) want = Math.min(want, 2.5 * q);
        if (act != null && under == Under.NO && !act.rises())
            want =
                    ring != null && act.tight() == 1 && !act.striking() && act.t < 0.1
                            ? 15 * q
                            : act.ahead();
        if ((writhes > 0 || dying && coasts <= 0) && under == Under.NO) want = 0;
        if (want > 0 && sunk[1] > 1.2 * s) want = 0;
        want *= KinematicRig.clamp(learn.speed(), 0.5, 1);
        if (held && act == null) want = 0;
        if (hush > 0) want = 0;
        pace.to(
                want,
                (act != null && under == Under.NO ? 7 : held ? 5 : want > pace.x ? 1.5 : 2.2)
                        * inertiaScale(),
                dt);
        v = want == 0 && pace.x < 0.05 ? 0 : Math.max(0, pace.x);
        double go = v * dt;
        if (coasts > 0) coasts -= go;
        if (v > 0.2 && under == Under.NO && !coils && (nextSteer -= dt) <= 0) {
            nextSteer = 0.3;
            steers(ground);
        }
        if (coils) coiled += go;
        while (go > 1e-9) {
            double d = Math.min(go, Math.max(1e-6, step - gone)), k = d / s;
            go -= d;
            if (under == Under.IS && way >= nextOld) {
                nextOld = way + 6 * s;
                Vector3d to = exit != null ? exit : roam;
                old =
                        to == null
                                        || Math.hypot(to.x - tip.x, to.z - tip.z)
                                                < (strikesUp()
                                                                ? Math.max(60, 1.5 * oldFrom())
                                                                : oldFrom())
                                                        * s
                                        || sleep != Sleep.NO
                                        || strikesUp() && !listens()
                                ? null
                                : digs.old(
                                        new Vector3d(tip.x, tipLow + tipOff, tip.z),
                                        heading,
                                        Math.atan2(to.x - tip.x, to.z - tip.z));
            } else if (under != Under.IS) {
                old = null;
                nextOld = 0;
            }
            turns(d);
            double dx = Math.sin(heading) * d, dz = Math.cos(heading) * d;
            if (under == Under.NO && rock != null) {
                double rad = Math.max(2.5, g.broad() * 0.45 * s);
                GroundPhysics.WallResult mv =
                        GroundPhysics.resolveHorizontal(
                                tip,
                                dx,
                                dz,
                                heading,
                                rad,
                                rad,
                                tipLow,
                                Math.max(2.5, 4.0 * s),
                                Math.max(6.0, g.crest() * s),
                                heavyCrusher(),
                                rock,
                                clear);
                dx = mv.dx();
                dz = mv.dz();
                if (mv.blocked() && dx * dx + dz * dz > 1e-6) heading = Math.atan2(dx, dz);
            }
            if (under == Under.NO) {
                d = Math.hypot(dx, dz);
                if (d < 1e-8) break;
                k = d / s;
            }
            tip.x += dx;
            tip.z += dz;
            gone += d;
            way += d;
            phase += d;
            double was = tipLow, steep = under != Under.NO ? 0.7 * d : 3.2 * d;
            tipLow = KinematicRig.clamp(lift.to(landAhead, 0.34, k), was - steep, was + steep);
            if (tipLow != lift.x) {
                lift.x = tipLow;
                lift.v = (tipLow - was) / k;
            }
            tipSide = tilt.to(sideAhead, 0.2, k);
            tipOver += KinematicRig.clamp(overAhead - tipOver, -0.9 * d, 0.9 * d);
            double to =
                    under == Under.IS && old != null
                            ? KinematicRig.clamp(old[1] - tipLow + g.deep() * s, -8 * s, 8 * s)
                            : 0;
            shift += KinematicRig.clamp(to - shift, -0.3 * d, 0.3 * d);
            tipOff = depth() + (under == Under.NO ? 0 : shift);
            if (gone >= step - 1e-6) {
                put(tip.x, tip.z, tipLow, tipOff, tipOver, tipSide);
                gone = 0;
                feels(ground);
            }
        }
        if (v < 0.05 && under == Under.NO && tipOff > 0) tipOff = Math.max(0, tipOff - 4 * s * dt);
        tip.y = groundY();
    }

    private final int[] past = {0};
    private double aims = 1e9, aimsAt = -1e9;
    private boolean aimed;

    private double round(double want, double far) {
        if (ban == null || ban.none()) return want;
        if (way - aimsAt > 2 * s || Math.abs(KinematicRig.wrap(want - aims)) > 0.05 || !aimed) {
            aimsAt = way;
            aims = want;
            aimed = true;
            turned = ban.turn(tip.x, tip.z, want, Math.min(far + 15 * s, 110 * s), past);
        }
        return turned;
    }

    private double turned;
    private final int[] past2 = {0};

    @Override
    public boolean steers() {
        return true;
    }

    private void turns(double d) {
        double amount = v > 11 * q ? 0.45 : 0.7, before = base;
        if (ring != null) {
            double x = tip.x - ring.x,
                    z = tip.z - ring.z,
                    r = Math.hypot(x, z) / s,
                    b = Math.atan2(x, z);
            base =
                    KinematicRig.wrap(
                            b
                                    + round
                                            * (Math.PI / 2
                                                    + 1.25
                                                            * KinematicRig.clamp(
                                                                    (r - RING) / 12, -1, 1)));
            amount = 0;
            swing = 0;
            if (r < 1.3 * RING) {
                if (ringRound == 0) ringFrom = count;
                ringRound += d / (RING * s);
            }
        } else if (coils) {
            base = KinematicRig.wrap(base + round * d / (19.5 * s));
            amount = 0;
        } else if (stays && roam != null && under == Under.IS) {
            double
                    w =
                            KinematicRig.wrap(
                                    round(
                                                    old != null
                                                            ? old[0]
                                                            : Math.atan2(
                                                                    roam.x - tip.x, roam.z - tip.z),
                                                    Math.hypot(roam.x - tip.x, roam.z - tip.z))
                                            - base),
                    near = Math.hypot(roam.x - tip.x, roam.z - tip.z);
            if (near < 30 * s && Math.abs(w) > 0.9 || near < 6 * s) roam = null;
            else
                base =
                        KinematicRig.wrap(
                                base
                                        + KinematicRig.clamp(
                                                w * d / (9 * s), -d / (25 * s), d / (25 * s)));
            amount *= 0.5;
        } else if (hasGoal) {
            double
                    w =
                            KinematicRig.wrap(
                                    round(
                                                    (old != null
                                                                    ? old[0]
                                                                    : Math.atan2(
                                                                            goal.x - tip.x,
                                                                            goal.z - tip.z))
                                                            + (under == Under.NO ? steer : 0),
                                                    Math.hypot(goal.x - tip.x, goal.z - tip.z))
                                            - base),
                    near = Math.hypot(goal.x - tip.x, goal.z - tip.z);
            boolean late =
                    under == Under.IS
                            ? near < (strikesUp() ? 46 : sleep == Sleep.RISES ? 54 : 80) * s
                                    && Math.abs(w) > 0.3
                            : near < 30 * s && Math.abs(w) > 0.9;
            double round =
                    under != Under.NO && (strikesUp() || sleep == Sleep.RISES) ? 17 * s : 25 * s;
            if (!late)
                base =
                        KinematicRig.wrap(
                                base + KinematicRig.clamp(w * d / (9 * s), -d / round, d / round));
            amount *=
                    (1 - 0.65 * KinematicRig.clamp(Math.abs(w) / 0.9, 0, 1))
                            * KinematicRig.clamp(near / (40 * s), 0.15, 1);
            if (under != Under.NO) amount *= 0.15;
        }
        if (ban != null && !ban.none() && ring == null && !coils) {
            double w =
                    KinematicRig.wrap(
                            ban.keep(
                                            tip.x,
                                            tip.z,
                                            heading,
                                            ban.turn(tip.x, tip.z, base, 60 * s, past2),
                                            44 * s)
                                    - base);
            if (Math.abs(w) > 1e-6) {
                base =
                        KinematicRig.wrap(
                                before
                                        + KinematicRig.clamp(
                                                KinematicRig.wrap(base + w - before),
                                                -d / (17 * s),
                                                d / (17 * s)));
                amount *= 0.3;
            }
        }
        swing += KinematicRig.clamp(amount - swing, -d / (45 * s), d / (45 * s));
        double
                turn =
                        KinematicRig.wrap(
                                base + swing * Math.sin(phase * 2 * Math.PI / (80 * s)) - heading),
                hard = d / (16.5 * s);
        heading = KinematicRig.wrap(heading + KinematicRig.clamp(turn, -hard, hard));
    }

    private void feels(Ground ground) {
        double a = tip.x + Math.sin(heading) * 5 * s,
                b = tip.z + Math.cos(heading) * 5 * s,
                cs = Math.cos(heading) * 4.5 * s,
                sn = Math.sin(heading) * 4.5 * s;
        double c = land(ground, a, b, landAhead, s),
                l = ground.top(a + cs, b - sn, landAhead),
                r = ground.top(a - cs, b + sn, landAhead);
        if (g.kind != TitanSpecies.CENTIPEDE
                && water != null
                && under == Under.NO
                && !Double.isNaN(c)) {
            double w = water.surface(a, b, c + 1);
            if (!Double.isNaN(w) && w - c > 8 * s) c = l = r = w - 8 * s;
        }
        if (Double.isNaN(c)) c = Double.isNaN(l) ? r : l;
        sideAhead = 0;
        if (!Double.isNaN(c)) {
            if (Double.isNaN(l) || Math.abs(l - c) > 9 * s) l = c;
            if (Double.isNaN(r) || Math.abs(r - c) > 9 * s) r = c;
            landAhead = under == Under.NO ? Math.max(c, Math.max(l, r)) : 0.5 * c + 0.25 * (l + r);
            sideAhead = KinematicRig.clamp(Math.atan2(l - r, 9 * s), -0.4, 0.4);
        }
        overAhead = under == Under.NO ? crosses(a, b, count - gap()) : 0;
    }

    private int gap() {
        return (int) (34 * s / step);
    }

    private double crosses(double x, double z, int upTo) {
        double most = 0;
        for (int i = Math.max(0, count - (int) ((longNow > 0 ? longNow : g.longest()) / step));
                i < upTo;
                i += 2) {
            double a = tx[i] - x, b = tz[i] - z, d = a * a + b * b;
            if (d < 441 * s * s && off[i] > -12 * s)
                most =
                        Math.max(
                                most,
                                (thick(count - i) + Math.min(0, off[i]))
                                        * KinematicRig.ease(
                                                KinematicRig.clamp(
                                                        (21 * s - Math.sqrt(d)) / (12 * s), 0, 1)));
        }
        return most;
    }

    private double thick(int behind) {
        return back[Math.max(0, Math.min(behind, back.length - 1))];
    }

    private double depth() {
        double d = (way - from) / s, deep = g.deep() * s;
        return switch (under) {
            case NO -> tipOff * 0.97;
            case GOES -> s * goes(d);
            case IS -> -deep;
            case COMES -> s * rises(d);
        };
    }

    private void steers(Ground ground) {
        if (!hasGoal) {
            steer = 0;
            return;
        }
        double to = Math.atan2(goal.x - tip.x, goal.z - tip.z),
                best = 1e9,
                pick = 0,
                far = Math.hypot(goal.x - tip.x, goal.z - tip.z);
        boolean free = false;
        for (int i = 0; i < 9; i++) {
            double w = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 0.33,
                    y = tipLow,
                    cost = 0.5 * Math.abs(w) + 0.25 * Math.abs(w - steer);
            for (int k = 1; k <= 3; k++) {
                double d = 15 * s * k;
                if (d > far + 5 * s) break;
                double x = tip.x + Math.sin(to + w) * d,
                        z = tip.z + Math.cos(to + w) * d,
                        h = ground.top(x, z, y);
                if (Double.isNaN(h)) {
                    cost += 6.0 / k;
                    continue;
                }
                double steep = Math.abs(h - y) / (15 * s);
                cost +=
                        (steep > 0.95
                                        ? 5.0
                                        : 0.5 * steep * steep
                                                + 0.1 * crosses(x, z, count - gap()) / s)
                                / k;
                y = h;
            }
            if (cost < 4) free = true;
            if (cost < best) {
                best = cost;
                pick = w;
            }
        }
        steer = KinematicRig.lerp(steer, pick, 0.6);
        blocked = free ? 0 : blocked + 0.3;
        if (blocked > 1.5 && far > 90 * s && stopAt <= 0) {
            log.accept(
                    "finds no way over the land to "
                            + TitanEngine.formatVector(goal)
                            + " and goes under it");
            dive(new Vector3d(goal));
        } else if (blocked > 5) {
            log.accept("finds no way on to " + TitanEngine.formatVector(goal));
            halt();
            blocked = 0;
        }
    }

    private void put(double x, double z, double land, double deep, double above, double lean) {
        if (count == tx.length) {
            int keep = (int) Math.min(count - 1, (g.longest() + 60 * s) / step), cut = count - keep;
            for (double[] a : new double[][] {tx, tz, low, off, over, side, over0})
                System.arraycopy(a, cut, a, 0, keep);
            count = keep;
            ringFrom = Math.max(0, ringFrom - cut);
        }
        tx[count] = x;
        tz[count] = z;
        low[count] = land;
        off[count] = deep;
        over[count] = over0[count] = above;
        side[count] = lean;
        count++;
    }

    private void draws() {
        double to = act == null || ring == null ? tight : act.tight();
        if (to >= tight || ring == null) return;
        double by = to / tight;
        tight = to;
        int run = (int) (14 * s / step);
        for (int i = Math.max(0, ringFrom - run); i < count; i++) {
            double f =
                    KinematicRig.lerp(
                            1,
                            by,
                            KinematicRig.ease(
                                    KinematicRig.clamp((i - ringFrom + run) / (double) run, 0, 1)));
            tx[i] = ring.x + (tx[i] - ring.x) * f;
            tz[i] = ring.z + (tz[i] - ring.z) * f;
        }
        tip.x = ring.x + (tip.x - ring.x) * by;
        tip.z = ring.z + (tip.z - ring.z) * by;
    }

    private void crossing(double dt) {
        boolean looks = (nextOver -= dt) <= 0;
        if (looks) nextOver = 0.2;
        int first = Math.max(0, count - (int) ((g.longest() + 4 * s) / step)), gap = gap();
        for (int i = first; i < count; i++) {
            if (off[i] > 0 && under != Under.COMES && way > bowTo)
                off[i] = Math.max(0, off[i] - 4 * s * dt);
            if (Math.abs(over[i]) < 0.02) continue;
            if (looks) over0[i] = off[i] < -4 * s ? 0 : crosses(tx[i], tz[i], i - gap);
            over[i] += KinematicRig.clamp(over0[i] - over[i], -6 * s * dt, 6 * s * dt);
        }
        if (v < 0.05) {
            if (looks) tipOver0 = crosses(tip.x, tip.z, count - gap);
            tipOver += KinematicRig.clamp(tipOver0 - tipOver, -6 * s * dt, 6 * s * dt);
            overAhead = tipOver;
        } else tipOver0 = tipOver;
    }

    private void lay(double behind, int i) {
        double k = (behind - gone) / step, x, y, z;
        int a = count - 1;
        if (k < 0) {
            double u = gone <= 0 ? 0 : behind / gone;
            soils[i] = KinematicRig.lerp(tipLow, low[a], u);
            offs[i] = KinematicRig.lerp(tipOff, off[a], u);
            x = KinematicRig.lerp(tip.x, tx[a], u);
            z = KinematicRig.lerp(tip.z, tz[a], u);
            y = KinematicRig.lerp(tipLow + tipOff + tipOver, low[a] + off[a] + over[a], u);
            list[i] = KinematicRig.lerp(tipSide, side[a], u);
        } else {
            int j = Math.max(1, a - (int) k);
            double u = a - (int) k < 1 ? 1 : k - (int) k;
            soils[i] = KinematicRig.lerp(low[j], low[j - 1], u);
            offs[i] = KinematicRig.lerp(off[j], off[j - 1], u);
            x = KinematicRig.lerp(tx[j], tx[j - 1], u);
            z = KinematicRig.lerp(tz[j], tz[j - 1], u);
            y =
                    KinematicRig.lerp(
                            low[j] + off[j] + over[j], low[j - 1] + off[j - 1] + over[j - 1], u);
            list[i] = KinematicRig.lerp(side[j], side[j - 1], u);
        }
        y += lifts[i];
        double ripple =
                under == Under.NO
                        ? 0.16 * s * Math.sin(time * 0.9 / q - i * 0.9)
                                + Math.min(1, v / (6 * q))
                                        * 0.22
                                        * s
                                        * Math.sin(way / (6 * s) + i * 1.9)
                        : 0;
        if (wave[0] != 0 || wave[1] != 0 || wave[2] != 0) {
            int j = (int) KinematicRig.clamp(a - k, 1, a);
            double dx = tx[j] - tx[j - 1],
                    dz = tz[j] - tz[j - 1],
                    l = Math.max(1e-6, Math.hypot(dx, dz)),
                    p = time * 6.2 / q - i * 1.05,
                    out = wave[2] * Math.sin(p);
            x += dz / l * out;
            z -= dx / l * out;
            y += wave[1] * (0.5 + 0.5 * Math.sin(p + 1.2));
            list[i] += wave[0] * Math.sin(p + 0.6);
        }
        at[i].set(x, y + rise[i] - sunk[i] + ripple * (i == 0 || rests ? 0.5 : 1), z);
    }

    private static final double[][] LOOK = {{0, 34, 24, 8, 0, 0}, {-4, 58, 80, 72, 48, 18}};
    private static final double[] SHARE = {1, 0.86, 0.66, 0.45, 0.25, 0.1};
    private final double[][] free = new double[FREE][2];

    private void settle(double dt) {
        double back = 0;
        lay(0, 0);
        for (int i = 1; i < n; i++) {
            double l = len[i - 1];
            double near = back + 0.2 * l, far = near;
            while (far < back + 3 * l) {
                near = far;
                far += 0.1 * l;
                lay(far, i);
                if (at[i].distance(at[i - 1]) >= l) break;
            }
            for (int k = 0; k < 6; k++) {
                back = 0.5 * (near + far);
                lay(back, i);
                if (at[i].distance(at[i - 1]) < l) near = back;
                else far = back;
            }
            back = 0.5 * (near + far);
            lay(back, i);
            Vector3d d = new Vector3d(at[i]).sub(at[i - 1]);
            at[i].set(at[i - 1]).add(d.normalize(l));
        }
        double lively = under == Under.NO && !rests ? v > 0.5 ? 0.12 : 0.17 : 0,
                to = Math.max(rears, lively);
        up.to(to, (to > up.x ? 1.5 : 1.0) / q, dt);
        double r = up.x;
        Vector3d b = at[FREE], bb = at[FREE + 1];
        double turn = 0, high = 0;
        if (hasLook && act == null && under == Under.NO && !rests && !moving) {
            turn =
                    KinematicRig.clamp(
                                    KinematicRig.wrap(
                                            Math.atan2(look.x - b.x, look.z - b.z)
                                                    - Math.atan2(b.x - bb.x, b.z - bb.z)),
                                    -2.1,
                                    2.1)
                            * KinematicRig.clamp(0.35 + r, 0, 1);
            high =
                    KinematicRig.clamp(
                            Math.atan2(
                                    look.y - at[0].y,
                                    Math.max(
                                            8 * s, Math.hypot(look.x - at[0].x, look.z - at[0].z))),
                            -0.7,
                            0.5);
        }
        aside.to(turn, 2.0 / q, dt);
        nod.to(high, 2.4 / q, dt);
        for (int j = 0; j < FREE; j++) {
            Vector3d d = new Vector3d(at[j]).sub(at[j + 1]);
            free[j][0] = Math.atan2(d.x, d.z);
            free[j][1] = Math.asin(KinematicRig.clamp(d.y / d.length(), -1, 1));
        }
        for (int j = FREE - 1; j >= 0; j--) {
            double a = KinematicRig.ease(r / 0.42),
                    c = KinematicRig.ease((r - 0.42) / 0.58),
                    w = j < 4 ? a : c,
                    sway = 0.5 + 0.5 * r;
            double steep =
                    Math.toRadians(KinematicRig.lerp(LOOK[0][j], LOOK[1][j], c))
                            + (j == 0 ? 0.65 * nod.x : j == 1 ? 0.35 * nod.x : 0)
                            + 0.03 * sway * Math.sin(time * 1.15 / q + j * 0.7);
            double
                    yaw =
                            free[j][0]
                                    + aside.x * SHARE[j]
                                    + w
                                            * (0.16 * r * Math.sin(j * 1.5)
                                                    + 0.06
                                                            * sway
                                                            * Math.sin(time * 0.83 / q - j * 0.5)),
                    pitch = KinematicRig.lerp(free[j][1], steep, w);
            at[j].set(
                            Math.sin(yaw) * Math.cos(pitch),
                            Math.sin(pitch),
                            Math.cos(yaw) * Math.cos(pitch))
                    .mul(len[j])
                    .add(at[j + 1]);
            list[j] *= 1 - w;
        }
        if (act != null) {
            double w = act.front();
            if (w > 0) reaches(w);
            if (!act.move.tail.isEmpty()) lashes();
        }
    }

    private final Vector3d[] line = new Vector3d[49];

    private void reaches(double w) {
        Vector3d b = at[FREE],
                strike = act.head(b),
                d = new Vector3d(act.strike).sub(b),
                out = new Vector3d(b).sub(at[FREE + 1]).normalize();
        double yaw = Math.atan2(d.x, d.z), pitch = act.pitch(), all = 0;
        Vector3d
                nose =
                        new Vector3d(
                                Math.sin(yaw) * Math.cos(pitch),
                                Math.sin(pitch),
                                Math.cos(yaw) * Math.cos(pitch)),
                neck = new Vector3d(nose).mul(-len[0]).add(strike);
        for (int i = 1; i < FREE; i++) all += len[i];
        Vector3d to = new Vector3d(neck).sub(b);
        double far = to.length();
        if (far > 0.97 * all) neck.set(b).add(to.mul(0.97 * all / far));
        out.add(0, act.lifts(), 0).normalize();
        double lo = 0.05 * all, hi = 1.6 * all;
        for (int k = 0; k < 11; k++) {
            double h = 0.5 * (lo + hi);
            if (bow(b, out, neck, nose, h) > all) hi = h;
            else lo = h;
        }
        double long1 = bow(b, out, neck, nose, lo), gone = 0, want = 0;
        Vector3d[] dir = new Vector3d[FREE];
        Vector3d c = new Vector3d(b);
        int i = 1;
        for (int j = FREE - 1; j >= 1; j--) {
            want += len[j] * long1 / all;
            double l = line[i].distance(line[i - 1]);
            while (i < line.length - 1 && gone + l < want) {
                gone += l;
                i++;
                l = line[i].distance(line[i - 1]);
            }
            Vector3d e =
                    new Vector3d(line[i - 1])
                            .lerp(
                                    line[i],
                                    l < 1e-9 ? 1 : KinematicRig.clamp((want - gone) / l, 0, 1));
            dir[j] = new Vector3d(e).sub(c);
            c = e;
            if (dir[j].lengthSquared() < 1e-6) dir[j].set(nose);
            else dir[j].normalize();
        }
        dir[0] = nose;
        Vector3d[] was = new Vector3d[FREE];
        for (int j = 0; j < FREE; j++) was[j] = new Vector3d(at[j]).sub(at[j + 1]).normalize();
        for (int j = FREE - 1; j >= 0; j--) {
            Vector3d e = was[j].lerp(dir[j], w);
            if (e.lengthSquared() < 1e-4) e.set(dir[j]);
            e.normalize();
            if (links[j] != null) toward(links[j], e, 18 / q * tickFor);
            at[j].set(e.normalize(len[j])).add(at[j + 1]);
            over(j, at[j + 1]);
            list[j] *= 1 - w;
        }
    }

    private final Vector3d[] links = new Vector3d[FREE];
    private final double[] twist = new double[FREE];
    private final Quaterniond[] lay = new Quaterniond[FREE];
    private double tickFor = 1 / 30.0;

    private static void toward(Vector3d was, Vector3d to, double most) {
        double a = was.angle(to);
        if (a <= most || a < 1e-6) return;
        Vector3d axis = new Vector3d(was).cross(to);
        if (axis.lengthSquared() < 1e-9) axis.set(was.z, 0, -was.x);
        if (axis.lengthSquared() < 1e-9) axis.set(1, 0, 0);
        axis.normalize();
        to.set(was).rotateAxis(most, axis.x, axis.y, axis.z);
    }

    private double bow(Vector3d a, Vector3d out, Vector3d b, Vector3d in, double h) {
        Vector3d p = new Vector3d(out).mul(h).add(a), r = new Vector3d(in).mul(-h).add(b);
        double l = 0;
        for (int i = 0; i < line.length; i++) {
            double u = i / (line.length - 1.0), m = 1 - u;
            line[i] =
                    new Vector3d(a)
                            .mul(m * m * m)
                            .add(new Vector3d(p).mul(3 * m * m * u))
                            .add(new Vector3d(r).mul(3 * m * u * u))
                            .add(new Vector3d(b).mul(u * u * u));
            if (i > 0) l += line[i].distance(line[i - 1]);
        }
        return l;
    }

    private void over(int j, Vector3d on) {
        double h = land.top(at[j].x, at[j].z, at[j].y + 6 * s);
        if (Double.isNaN(h) || at[j].y >= h + 0.94 * rise[j]) return;
        double l = at[j].distance(on);
        at[j].y = h + 0.94 * rise[j];
        at[j].sub(on).normalize(l).add(on);
    }

    private void lashes() {
        int p = pivot(), e = last();
        Vector3d[] d = new Vector3d[n];
        for (int k = p; k < n - 1; k++) d[k] = new Vector3d(at[k + 1]).sub(at[k]);
        double round = swings(act.strike);
        if (round * act.side < -1.2) round += 2 * Math.PI * act.side;
        for (int k = p; k < n - 1; k++) {
            double[] a = act.tail(0.035 * (k - p));
            double share = Math.min(1, (k - p + 1) / 3.0);
            at[k + 1]
                    .set(d[k].rotateY((round * a[0] + a[1]) * share))
                    .add(at[k])
                    .add(0, a[2] * share * len[k] / (12 * s) * 0.4, 0);
            at[k + 1].sub(at[k]).normalize(len[k]).add(at[k]);
            over(k + 1, at[k]);
        }
    }

    private void bones() {
        Vector3d x = null, on = new Vector3d(at[FREE]).sub(at[FREE + 1]);
        on.y = 0;
        on.normalize();
        if (act != null) {
            Vector3d d = new Vector3d(act.strike).sub(at[FREE]);
            d.y = 0;
            if (d.lengthSquared() > 1) on.lerp(d.normalize(), 0.5 * Math.min(1, act.front() * 2));
        }
        Vector3d[] head1 = null;
        if (up.x > 0.3 && (act == null || act.front() <= 0)) {
            head1 = new Vector3d[FREE];
            for (int i = 0; i < FREE; i++) {
                Vector3d z = new Vector3d(at[i]).sub(at[i + 1]).normalize(),
                        a = i == 0 ? new Vector3d(0, 1, 0).cross(z) : new Vector3d(head1[i - 1]);
                a.sub(new Vector3d(z).mul(a.dot(z)));
                if (a.lengthSquared() < 1e-4) {
                    head1 = null;
                    break;
                }
                head1[i] = a.normalize();
            }
        }
        if (head1 == null) java.util.Arrays.fill(twist, 0);
        for (int i = n - 2; i >= 0; i--) {
            Vector3d z = new Vector3d(at[i]).sub(at[i + 1]).normalize();
            double level = KinematicRig.clamp((Math.hypot(z.x, z.z) - 0.1) / 0.4, 0, 1);
            Vector3d y = new Vector3d(0, 1, 0).cross(z);
            if (y.lengthSquared() > 1e-9) y.normalize();
            else level = 0;
            if (x == null) x = level > 0 ? y : new Vector3d(1, 0, 0);
            else {
                x = new Vector3d(x).sub(new Vector3d(z).mul(x.dot(z)));
                if (x.lengthSquared() < 1e-6) x.set(y);
                else x.normalize();
                if (i < FREE && act != null && act.front() > 0 && z.y > 0.36 && z.dot(on) < 0)
                    y.negate();
                if (i < FREE && head1 != null && x.lengthSquared() > 0.5) {
                    twist[i] +=
                            KinematicRig.wrap(
                                    Math.atan2(
                                                    new Vector3d(x).cross(head1[i]).dot(z),
                                                    x.dot(head1[i]))
                                            - twist[i]);
                    x.rotateAxis(
                            twist[i] / (i + 1) * KinematicRig.ease((up.x - 0.3) / 0.3),
                            z.x,
                            z.y,
                            z.z);
                }
                if (i < FREE && head1 != null && i > 0)
                    level *= 1 - KinematicRig.ease((up.x - 0.3) / 0.3);
                x.lerp(y, level);
                if (x.lengthSquared() < 1e-6) x.set(y);
            }
            x.sub(new Vector3d(z).mul(x.dot(z))).normalize();
            Quaterniond r =
                    new Quaterniond()
                            .setFromNormalized(new Matrix3d(x, new Vector3d(z).cross(x), z))
                            .rotateZ(0.5 * (list[i] + list[i + 1]));
            if (i < FREE) {
                if (lay[i] != null && under == Under.NO) {
                    double a = 2 * Math.acos(Math.min(1, Math.abs(lay[i].dot(r)))),
                            most = 14 / q * tickFor;
                    if (a > most) r = new Quaterniond(lay[i]).slerp(r, most / a);
                }
                lay[i] = new Quaterniond(r);
                links[i] = z;
            }
            turn[i].set(r).mul(own[i]);
        }
        root.rot.set(turn[heart + 1]);
        root.pos.set(root.rot.transform(new Vector3d(rootOff)).add(at[heart + 2]));
        for (int i = heart - 1; i >= 0; i--) joint(seg[i], turn[i + 1], turn[i + 2]);
        joint(head, turn[0], turn[1]);
        for (int i = 0; i < jaws.length; i++) {
            SerpentineShape.Jaw j = g.jaws().get(i);
            double a = Math.toRadians(j.to());
            jaws[i].local
                    .identity()
                    .rotateAxis(
                            Math.toRadians(j.wide()) * KinematicRig.clamp(gape.x, 0, 1.2)
                                    + (rests
                                            ? 0
                                            : Math.toRadians(1.2)
                                                    * (0.5
                                                            + 0.5
                                                                    * Math.sin(
                                                                            time * 1.4 / q
                                                                                    + 1.7 * i))),
                            -Math.sin(a),
                            Math.cos(a),
                            0);
            jaws[i].follow();
        }
        licks();
        for (int i = heart + 1; i < seg.length; i++) joint(seg[i], turn[i + 1], turn[i]);
        if (legs != null) {
            double stride = rests ? 0 : KinematicRig.clamp(v / (3.5 * q), 0, 1.35);
            for (int i = 0; i < legs.length; i++) {
                for (int side = 0; side < 2; side++) {
                    Bone lb = legs[i][side];
                    if (lb == null || !lb.alive()) continue;
                    int d = side == 0 ? 1 : -1;
                    double ph = phase * 0.45 - i * 0.95 + (side == 1 ? Math.PI : 0);
                    double swingY = Math.toRadians(24) * stride * Math.sin(ph);
                    double liftZ = Math.toRadians(15) * stride * Math.max(0, Math.cos(ph)) * d;
                    lb.local.identity().rotateY(swingY).rotateZ(liftZ);
                    lb.follow();
                }
            }
        }
    }

    private void licks() {
        if (tongue == null || !tongue.alive()) return;
        boolean quiet = under == Under.NO && act == null && !dying && writhes <= 0 && gape.x < 0.3;
        if (quiet && (flicks -= tickFor) <= 0) {
            flick = 0;
            flicks =
                    (hasLook || rears > 0.2
                                    ? 1.4 + 2.2 * rng.nextDouble()
                                    : rests ? 14 + 16 * rng.nextDouble() : 3 + 5 * rng.nextDouble())
                            * q;
        }
        flick += tickFor / q;
        double out =
                quiet || flick < 0.3
                        ? KinematicRig.ease(KinematicRig.clamp(flick / 0.16, 0, 1))
                                * KinematicRig.ease(KinematicRig.clamp((0.95 - flick) / 0.2, 0, 1))
                        : 0;
        tongue.offset.set(tongueIn).add(0, 0.3 * s * out, SnakeShape.TONGUE * s * out);
        tongue.local
                .identity()
                .rotateX(
                        out
                                * (Math.toRadians(6)
                                        + Math.toRadians(15)
                                                * Math.sin(flick * 2 * Math.PI / 0.26)));
        tongue.follow();
    }

    private static void joint(Bone b, Quaterniond is, Quaterniond parent) {
        b.local.set(parent).conjugate().mul(is).normalize();
        b.follow();
    }

    private void dust(double dt) {
        double d = (way - from) / s, sn = Math.sin(heading), cs = Math.cos(heading);
        if (under == Under.COMES && !burst && d < out()) {
            if ((stirs -= dt) <= 0) {
                stirs = 0.13;
                digs.stirs(
                        strikesUp() && exit != null
                                ? new Vector3d(exit)
                                : over(sn, cs, Math.max(0, out() + 4 - d) * s),
                        KinematicRig.clamp(d / out(), 0, 1));
            }
        }
        if (!burst && (under == Under.GOES && d > 16 || under == Under.COMES && d >= out())) {
            burst = true;
            digs.opens(
                    over(sn, cs, (under == Under.GOES ? 7 : 4) * s), heading, under == Under.COMES);
        }
        if (under == Under.COMES
                && arches
                && burst
                && !shut
                && d > 0.6 * over()
                && tipOff < 3 * s) {
            shut = true;
            digs.opens(over(sn, cs, 5 * s), heading, false);
        }
        bores();
        if (v > 0.5
                && (under == Under.IS
                        || under == Under.GOES && d > 34
                        || under == Under.COMES && d < 0.45 * out())
                && way - trailed > BurrowController.rule(g.kind.id(), "every", 3.5) * s) {
            trailed = way;
            digs.passes(new Vector3d(tip.x, tipLow, tip.z), heading);
        }
        if ((under == Under.NO
                        || under == Under.COMES
                                && burst
                                && d > out() + 7
                                && !(arches && tipOff < 0))
                && v > 0.2
                && way - cleared > 3 * s) {
            cleared = way;
            digs.clears(
                    new Vector3d(tip.x + sn * 7 * s, tipLow + tipOff + tipOver, tip.z + cs * 7 * s),
                    10.5 * g.girth() * s,
                    13 * g.girth() * s);
        }
        if (under == Under.NO && (act != null || writhes > 0 || coils || up.x > 0.3)) {
            if (felled == null) {
                felled = new Vector3d[n];
                for (int i = 0; i < n; i++) felled[i] = new Vector3d(at[i]);
            }
            for (int k = 0; k < 3; k++) {
                int i = fells++ % n;
                if (i < first() || i > last() || felled[i].distance(at[i]) < 3 * s) continue;
                felled[i].set(at[i]);
                digs.clears(
                        new Vector3d(at[i].x, at[i].y - rise[i], at[i].z),
                        Math.max(2 * s, 0.8 * g.back(i)),
                        g.back(i));
            }
        } else felled = null;
        if ((nextDust -= dt) > 0 || v < 0.5) return;
        nextDust = 0.2;
        int first = Math.max(1, count - (int) (g.longest() / step));
        for (int i = first; i < count; i++)
            if ((off[i] < -6 * s) != (off[i - 1] < -6 * s)) {
                double x = tx[i] - tx[i - 1],
                        z = tz[i] - tz[i - 1],
                        l = Math.max(1e-6, Math.hypot(x, z)),
                        out =
                                (rng.nextBoolean() ? 1 : -1)
                                        * (8 * g.girth() + 4 * rng.nextDouble())
                                        * s;
                shows.at(
                        "dig",
                        new Vector3d(tx[i] + z / l * out, low[i] + 0.6, tz[i] - x / l * out),
                        1.6 * q);
            }
        if (under == Under.NO && v > 5 * q) {
            int i = first + rng.nextInt(Math.max(1, count - first));
            double a = rng.nextDouble() * 6.28;
            shows.at(
                    "silt",
                    new Vector3d(
                            tx[i] + Math.sin(a) * 8 * s, low[i] + 0.3, tz[i] + Math.cos(a) * 8 * s),
                    q);
        }
    }

    double gone() {
        return (way - from) / s;
    }

    double goes(double d) {
        return 5 * KinematicRig.bump(d / 20) - g.deep() * KinematicRig.ease((d - 7) / 54);
    }

    private double sill(double d) {
        double here = Math.min(0, under == Under.COMES ? rises(d) : goes(d)), best = here;
        for (int e = -40; e <= 40; e++)
            best =
                    Math.max(
                            best,
                            Math.min(0, under == Under.COMES ? rises(d + e) : goes(d + e))
                                    - 0.8 * Math.abs(e));
        return Math.min(s * (best - here), raised());
    }

    private double raised() {
        double h = s * BurrowController.rule(g.kind.id(), "boreHigh", 11);
        return Math.min(Math.max(0.55 * h, h - 7), h - 4);
    }

    private void bores() {
        if (BurrowController.rule(g.kind.id(), "bore", 0) <= 0) return;
        double l = way - bored, y = tipLow + tipOff, every = 1.5;
        if (l > 20 * s + 8) {
            bored = way;
            belly = y;
        } else if (l >= every) {
            boolean starts = under == Under.COMES && bored <= from;
            if (under != Under.NO
                    && (tipOff < -s || under == Under.COMES && tipOff < 2 * s && trod < y - 0.7)) {
                double
                        sill =
                                Math.max(
                                        sill((way - from) / s),
                                        Math.min(raised(), trod - 0.8 * l - y)),
                        rise = (y - belly) / l;
                if (under == Under.COMES && !starts && trod > -1e8)
                    sill = Math.min(sill, trod + 1.5 * l - y);
                if (trod < -1e8) digs.starts();
                double grows =
                        trod < -1e8
                                ? 0
                                : KinematicRig.clamp(
                                                (y + sill - trod) / l,
                                                Math.min(rise, -0.9),
                                                Math.max(rise, 0.9))
                                        - rise;
                trod = y + sill;
                if (starts)
                    for (int i = count - 1; i > 1; i--) {
                        double far = Math.hypot(tip.x - tx[i], tip.z - tz[i]),
                                here = low[i] + off[i],
                                more = trod - 0.8 * far - here;
                        if (far > 60 * s || off[i] > -s || more <= 0.2 && far > l + step) break;
                        double x = tx[i] - tx[i - 1],
                                z = tz[i] - tz[i - 1],
                                m = Math.max(1e-6, Math.hypot(x, z)),
                                up =
                                        KinematicRig.clamp(
                                                (here - low[i - 1] - off[i - 1]) / m, -1.5, 1.5);
                        if (more > 0.2)
                            bores.add(
                                    new Bore(
                                            true,
                                            way,
                                            new Vector3d(tx[i], here, tz[i]),
                                            new Vector3d(x / m, up, z / m),
                                            more,
                                            0.8 - up,
                                            step,
                                            low[i]));
                    }
                bores.add(
                        new Bore(
                                false,
                                way,
                                new Vector3d(tip.x, y, tip.z),
                                new Vector3d(
                                        Math.sin(heading),
                                        KinematicRig.clamp(rise, -2.2, 2.2),
                                        Math.cos(heading)),
                                sill,
                                grows,
                                l,
                                tipLow));
            } else trod = -1e9;
            bored = way;
            belly = y;
        }
        while (!bores.isEmpty() && way - bores.peek().way >= 4 * s) {
            Bore b = bores.poll();
            if (b.fills) digs.fills(b.at, b.dir, b.sill, b.grows, b.length, b.land);
            else digs.bores(b.at, b.dir, b.sill, b.grows, b.length, b.land);
        }
    }

    private void boresBed() {
        if (BurrowController.rule(g.kind.id(), "bore", 0) <= 0) return;
        int first = Math.max(1, count - (int) (g.longest() / step)),
                in = -1,
                every = (int) Math.max(1, Math.round(1.5 / step));
        for (int i = first; i < count && in < 0; i++) if (off[i] < -8 * s) in = i;
        if (in < 0) return;
        digs.mouth(
                new Vector3d(tx[in], low[in], tz[in]),
                Math.atan2(tx[in] - tx[in - 1], tz[in] - tz[in - 1]));
        for (int i = Math.max(first + every, in - (int) (12 * s / step)); i < count; i += every) {
            if (off[i] > -s) continue;
            int j = i - every;
            double x = tx[i] - tx[j],
                    z = tz[i] - tz[j],
                    l = Math.max(0.1, Math.hypot(x, z)),
                    best = off[i];
            for (int e = first; e < count; e++)
                best = Math.max(best, Math.min(0, off[e]) - 0.8 * Math.abs(e - i) * step);
            double sill = Math.min(best - off[i], raised());
            double here = low[i] + off[i],
                    rise = (here - low[j] - off[j]) / l,
                    grows =
                            trod < -1e8
                                    ? 0
                                    : KinematicRig.clamp(
                                                    (here + sill - trod) / l,
                                                    Math.min(rise, -0.9),
                                                    Math.max(rise, 0.9))
                                            - rise;
            trod = here + sill;
            digs.bores(
                    new Vector3d(tx[i], low[i] + off[i], tz[i]),
                    new Vector3d(
                            x / l,
                            KinematicRig.clamp((low[i] + off[i] - low[j] - off[j]) / l, -1.7, 1.7),
                            z / l),
                    sill,
                    grows,
                    l,
                    low[i]);
        }
    }

    double rises(double d) {
        return -36 + 51 * KinematicRig.ease(d / 56) - 15 * KinematicRig.ease((d - 50) / 42);
    }

    double out() {
        return 27;
    }

    double comes(double d) {
        return 17;
    }

    boolean lurksBelow() {
        return false;
    }

    double oldFrom() {
        return 100;
    }

    public double jowl() {
        return 3.5;
    }

    double over() {
        return 92;
    }

    double stillFor() {
        return 0;
    }

    boolean bows() {
        return false;
    }

    double runUp(boolean strikes) {
        return strikes ? 36 : 42;
    }

    private Vector3d over(double sn, double cs, double far) {
        double x = tip.x + sn * far, z = tip.z + cs * far, h = land.top(x, z, tipLow);
        return new Vector3d(x, Double.isNaN(h) ? tipLow : h, z);
    }
}
