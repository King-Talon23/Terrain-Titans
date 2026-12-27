package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.SpiderLife;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.KinematicRig.Spring;
import com.kingtalon23.titans.combat.ImprovisedAttacks;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.SpiderStrike;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.SpiderShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.RockSurfaceSampler;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

public final class CrawlerBody extends TitanBody {
    enum Mode {
        CRAWL,
        FALL,
        LIE,
        LEAP,
        BACK
    }

    private final class Leg {
        final int pair, side, set;
        final Bone upper, lower;
        @Nullable final Bone foot;
        final Limb limb;
        final Member member;
        final Vector3d a, b, c, hinge, home;
        final double l1, l2, l3, later;
        final Vector3d at = new Vector3d(), face = new Vector3d(0, 1, 0);
        final Vector3d from = new Vector3d(),
                to = new Vector3d(),
                aim = new Vector3d(),
                face0 = new Vector3d(),
                face1 = new Vector3d(0, 1, 0);
        final Vector3d shin = new Vector3d(), bend = new Vector3d();
        double t, takes, lift, wait, stretch;
        boolean set2, swings, holds, own;
        final Spring ox = new Spring(), oy = new Spring(), oz = new Spring();
        int round = Integer.MIN_VALUE;

        Leg(int pair, int side, SpiderShape g, Function<String, Bone> bone) {
            this.pair = pair;
            this.side = side;
            set = (pair + (side > 0 ? 0 : 1)) % 2;
            String n = SpiderShape.leg(pair, side);
            upper = bone.apply(n + "_upper");
            lower = bone.apply(n + "_lower");
            Bone f = null;
            for (TitanShape.Part q : g.parts)
                if (q.name.equals(n + "_foot")) f = bone.apply(n + "_foot");
            foot = f;
            TitanShape.V[] p = g.bent(n);
            TitanShape.V m = g.middle();
            a = v(p[1].sub(p[0]));
            if (foot != null) {
                b = v(p[2].sub(p[1]));
                c = v(p[3].sub(p[2]));
                l1 = a.length();
                l2 = b.length();
                l3 = c.length();
            } else {
                b = v(p[3].sub(p[1]));
                c = new Vector3d();
                l1 = a.length();
                l2 = b.length();
                l3 = 0;
            }
            Vector3d d = new Vector3d(a).add(b).normalize(), up = new Vector3d(0, 1, 0);
            hinge = up.sub(new Vector3d(d).mul(up.dot(d))).cross(d).normalize();
            home = v(p[3].sub(m));
            later = 0.5 * set + 0.045 * (g.pairs - 1 - pair);
            limb =
                    foot != null
                            ? new Limb(
                                    upper,
                                    lower,
                                    foot,
                                    v(p[3].sub(p[2])),
                                    -l3,
                                    -1.2 * s,
                                    1.2 * s,
                                    1.2 * s)
                            : new Limb(
                                    upper,
                                    lower,
                                    null,
                                    new Vector3d(b),
                                    0,
                                    -1.2 * s,
                                    1.2 * s,
                                    1.2 * s);
            limb.support = true;
            member =
                    new Member(
                            (side > 0 ? "left " : "right ")
                                    + new String[] {"front", "second", "third", "back"}[pair]
                                    + " leg",
                            foot != null
                                    ? new Bone[] {upper, lower, foot}
                                    : new Bone[] {upper, lower},
                            limb,
                            side,
                            true,
                            false);
        }

        boolean alive() {
            return foot != null ? foot.alive() : lower.alive();
        }

        double u() {
            return takes <= 0 ? 1 : Math.min(1, t / takes);
        }
    }

    final int pairs;

    private static Vector3d v(TitanShape.V p) {
        return new Vector3d(p.x(), p.y(), p.z());
    }

    private final double s, q, high;
    private final Leg[] legs;
    private final Bone front;
    @Nullable private final Bone[] fangs;
    private final double rearTop;
    private final double rearHigh, rearFar;
    private final Spring lift = new Spring();
    private double fold, side2;
    private final Vector3d neck;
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
    private double time, v, spin, phase, felt, floor0, heading;
    private final Spring pace = new Spring(),
            tucked = new Spring(),
            reared = new Spring(),
            squash = new Spring(),
            lean = new Spring(),
            list = new Spring(),
            sag = new Spring(),
            lag = new Spring(),
            jaw = new Spring(),
            bob = new Spring(),
            dip = new Spring();

    @Nullable private PathTrail trail;
    private List<Vector3d> way = List.of();
    private int on;
    private double next, stuckFor, gone, tried;
    private final Vector3d planned = new Vector3d(1e9, 0, 0), mark = new Vector3d();
    private boolean runs;
    private double burst;
    private String does = "";
    private double doing, feels, nextFeel, clinging;
    @Nullable private Leg feeler;
    private double feltFor;
    private int taps;
    public boolean rests, rears;
    public boolean creeps, freezes;
    @Nullable private SpiderStrike act;
    public double noWay = -99;

    double clock() {
        return time;
    }

    public CrawlerBody(TitanShape shape, Function<String, Bone> bone, long seed) {
        super(shape, bone, "front");
        SpiderShape g = (SpiderShape) shape;
        pairs = g.pairs;
        legs = new Leg[2 * pairs];
        s = scale;
        q = Math.sqrt(s);
        high = g.middle().y();
        front = bone.apply("front");
        boolean hasFangs = false;
        for (TitanShape.Part q : g.parts) if (q.name.equals("fang_l")) hasFangs = true;
        fangs = hasFangs ? new Bone[] {bone.apply("fang_l"), bone.apply("fang_r")} : null;
        TitanShape.Part f = g.parts.get(1);
        TitanShape.V rear = g.rear(), waist = g.joint(f);
        rearHigh = rear.y();
        rearFar = waist.sub(rear).len();
        rearRest = v(rear.sub(g.joint(g.parts.get(0))));
        double[] tops =
                g.parts.get(0).blocks.keySet().stream()
                        .filter(b ->
                                Math.abs(TitanShape.kz(b) + 0.5 - rear.z()) < 5 * s
                                        && Math.abs(TitanShape.kx(b) + 0.5) < 4 * s)
                        .mapToDouble(b -> TitanShape.ky(b) + 1 - rear.y())
                        .sorted()
                        .toArray();
        rearTop = tops.length == 0 ? 0.6 * rearHigh : tops[(int) (0.9 * (tops.length - 1))];
        neck = v(g.joint(f).sub(g.middle()));
        for (int i = 0; i < pairs; i++)
            for (int d = 0; d < 2; d++) {
                Leg l = new Leg(i, d == 0 ? 1 : -1, g, bone);
                legs[2 * i + d] = l;
                members.add(l.member);
                limbs.add(l.limb);
            }
        if (fangs != null)
            for (int d = 0; d < 2; d++)
                members.add(
                        new Member(
                                (d == 0 ? "left" : "right") + " fang",
                                new Bone[] {fangs[d]},
                                null,
                                d == 0 ? 1 : -1,
                                false,
                                true));
        rng = new Random(seed * 37 + 5);
        learn = new CombatLearning(this, seed);
        nextFeel = 2;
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
        return front.rot.transform(new Vector3d(0, 0, 9 * s)).add(head.alive() ? pos : root.pos);
    }

    @Override
    public Vector3d hips() {
        return root.rot.transform(new Vector3d(0, 2 * s, -16 * s)).add(root.pos);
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
        return 12 + 16 * s;
    }

    @Override
    public double followSlack() {
        return 6;
    }

    @Override
    public double sees() {
        return 300;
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
    public boolean hunts() {
        return true;
    }

    @Override
    public double farsighted() {
        return 0.6;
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
        return v / (12 * q);
    }

    @Override
    public TitanBehavior life(TitanMind mind, TitanBehavior.Around around, long seed) {
        return new SpiderLife(mind, this, around, seed);
    }

    @Override
    public boolean ready() {
        return started
                && (mode == Mode.CRAWL || mode == Mode.LIE)
                && act == null
                && still()
                && !rears
                && feeler == null;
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
        return mode == Mode.LIE || mode == Mode.BACK;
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
    @Nullable
    public String mortal() {
        return started && !front.alive() && mode == Mode.LIE ? "cut through at the waist" : null;
    }

    @Override
    public boolean whole() {
        for (Member m : members) for (Bone b : m.bones()) if (!b.alive()) return false;
        return head.alive();
    }

    @Override
    public Fall falls(Member lost) {
        return new Fall(
                false,
                false,
                !front.alive()
                        ? "falls apart at the waist"
                        : alive() < least()
                                ? "cannot hold on any more"
                                : "shifts its weight to the other legs");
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
    public String posture() {
        return switch (mode) {
            case FALL -> dying ? "dying" : "falling";
            case LEAP -> "leaping";
            case BACK -> dying ? "dying" : "lying on its back";
            case LIE -> v > 0.5 ? "dragging itself" : "lying";
            default ->
                    (rests
                                    ? "hanging still"
                                    : rears
                                            ? "reared up"
                                            : v > 13 * q
                                                    ? "running"
                                                    : v > 0.5
                                                            ? "walking"
                                                            : trail != null
                                                                    ? "looking for a way"
                                                                    : "standing")
                            + " on the "
                            + side();
        };
    }

    @Override
    public String stance() {
        return posture();
    }

    @Override
    public String status() {
        return String.format(
                "%s, %.1f blocks/s, %d of %d legs on rock, %s",
                posture(), v, holding(), legs.length, learn.status());
    }

    public String side() {
        return up.y > 0.6 ? "floor" : up.y < -0.6 ? "roof" : "wall";
    }

    Vector3d up() {
        return new Vector3d(up);
    }

    Mode mode() {
        return mode;
    }

    public boolean still() {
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
        return up.y > 0.4
                ? 0
                : up.y < -0.5 ? Math.max(4, 2 * pairs - 2) : Math.max(3, 2 * pairs - 3);
    }

    double[][] feet() {
        double[][] o = new double[legs.length][];
        for (int i = 0; i < o.length; i++) {
            Leg l = legs[i];
            Vector3d tip =
                    l.foot != null
                            ? l.foot.rot.transform(new Vector3d(l.c)).add(l.foot.pos)
                            : l.lower.rot.transform(new Vector3d(l.b)).add(l.lower.pos);
            o[i] =
                    new double[] {
                        tip.x,
                        tip.y,
                        tip.z,
                        l.swings ? 1 : 0,
                        l.holds ? 1 : 0,
                        l.stretch,
                        l.at.distance(tip),
                        l.own ? 1 : 0
                    };
        }
        return o;
    }

    String folds() {
        return String.format("%.2f %.2f", fold, side2);
    }

    Vector3d deckUp() {
        return new Vector3d(up);
    }

    String leg(String bone) {
        for (Leg l : legs)
            if (bone.startsWith(SpiderShape.leg(l.pair, l.side)))
                return String.format(
                        "%s, stretch %.2f, %s",
                        l.swings
                                ? String.format("swings %.2f of %.2f s", l.t, l.takes)
                                : l.own ? "free" : "stands",
                        l.stretch,
                        TitanEngine.formatVector(
                                body.transformInverse(new Vector3d(l.at).sub(pos))));
        return "";
    }

    @Override
    void makesFor(double x, double y, double z, double keep, double extra) {
        if (Double.isNaN(y)) {
            y = pos.y - high;
            if (rocks != null) {
                Vector3d at = new Vector3d(), f = new Vector3d(), from = new Vector3d(x, pos.y, z);
                boolean roof = up.y < -0.5, in = rocks.solid(from);
                for (int i = 0; i < 2; i++, roof = !roof) {
                    if (in) {
                        from.y = pos.y + (roof ? -1 : 1) * 40 * Math.max(1, s);
                        if (rocks.solid(from)) continue;
                    }
                    if (rocks.meets(from, new Vector3d(x, from.y + (roof ? 90 : -90), z), at, f)) {
                        y = at.y;
                        break;
                    }
                }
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
        shows.at("hiss", face(), q);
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

    public void listens(double seconds) {
        nextFeel = 0;
        feels = seconds;
    }

    public void threatens(double seconds) {
        rests = false;
        rears = true;
        doing = seconds;
    }

    @Override
    public String cues() {
        return "up, down, hang, rest, feel, threat, letgo, fall, run";
    }

    @Override
    @Nullable
    public String cue(String what, Vector3d by) {
        sprint = false;
        switch (what) {
            case "up":
            case "hang":
            case "down":
                {
                    boolean roof = !what.equals("down");
                    Vector3d to = overhead(roof);
                    if (to == null)
                        return roof ? "finds no roof above it" : "finds no floor below it";
                    calm();
                    halt();
                    go(to.x, to.y, to.z, 0, 0);
                    then = what.equals("hang") ? "rest" : "";
                    return (roof ? "climbs to the roof at " : "climbs down to the floor at ")
                            + TitanEngine.formatVector(to)
                            + (what.equals("hang") ? " and hangs still there" : "");
                }
            case "rest":
                halt();
                calm();
                rests = true;
                return "draws its legs in and keeps still on the " + side();
            case "feel":
                halt();
                calm();
                nextFeel = 0;
                feels = 8 * q;
                return "feels its way ahead with its front legs";
            case "threat":
                halt();
                calm();
                rears = true;
                doing = 6 * q;
                if (by != null) {
                    hasLook = true;
                    look.set(by);
                }
                return "rises against somebody";
            case "fall":
                if (up.y > 0.4)
                    return "stands on the floor: only from a roof or a wall does it fall on its"
                            + " back";
                halt();
                calm();
                lets("loses its hold", true);
                return "loses its hold and falls on its back";
            case "letgo":
                if (up.y > 0.4) return "stands on the floor already";
                halt();
                calm();
                lets("lets go", false);
                return "lets go and drops";
            case "run":
                sprint = true;
                calm();
                if (!hasGoal) {
                    Vector3d p = somewhere(rng, 60, 0);
                    if (p != null) {
                        go(p.x, p.y, p.z, 0, 0);
                        sprint = true;
                    }
                }
                return "runs";
            default:
                return null;
        }
    }

    private String then = "";

    @Nullable
    private Vector3d overhead(boolean roof) {
        if (rocks == null) return null;
        Vector3d best = null, at = new Vector3d(), f = new Vector3d();
        double worth = -1e9;
        for (int i = 0; i < 25; i++) {
            double a = i * 2.4, o = i == 0 ? 0 : 0.15 + 0.035 * i, y = roof ? 1 : -1;
            Vector3d d = new Vector3d(Math.sin(a) * o, y, Math.cos(a) * o).normalize(110);
            if (!rocks.meets(pos, new Vector3d(pos).add(d), at, f) || f.y * y > -0.5 || damp(at, f))
                continue;
            double w =
                    -0.6 * Math.hypot(at.x - pos.x, at.z - pos.z)
                            - 0.15 * Math.abs(at.y - pos.y)
                            - (Math.abs(at.y - pos.y) < 0.7 * high ? 60 : 0)
                            - 45 * crooked(at, f);
            if (w > worth) {
                worth = w;
                best = new Vector3d(at);
            }
        }
        return best;
    }

    private double crooked(Vector3d at, Vector3d f) {
        Vector3d out = new Vector3d();
        return rocks.feel(new Vector3d(f).mul(high).add(at), f, out) < 0.01 || out.length() < 1e-5
                ? 1
                : KinematicRig.clamp(2.5 * (1 - out.normalize().dot(f)), 0, 1);
    }

    @Nullable
    Vector3d somewhere(Random r, double far, double high) {
        return somewhere(r, far, high, p -> true);
    }

    @Nullable
    public Vector3d somewhere(
            Random r, double far, double high, java.util.function.Predicate<Vector3d> ok) {
        if (rocks == null) return null;
        Vector3d best = null, at = new Vector3d(), f = new Vector3d();
        double worth = -1e9;
        for (int i = 0; i < 18; i++) {
            Vector3d d = new Vector3d(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
            if (d.lengthSquared() < 1e-6) continue;
            d.normalize(far * Math.max(0.7, s));
            if (!rocks.meets(pos, new Vector3d(pos).add(d), at, f)
                    || at.distance(pos) < 14 * s
                    || alive() < (f.y < -0.5 ? 6 : f.y < 0.4 ? 5 : 0)
                    || damp(at, f)
                    || !ok.test(at)) continue;
            double w =
                    r.nextDouble()
                            + high * (at.y - pos.y) / (20 * s)
                            + 0.6 * KinematicRig.clamp(at.distance(pos) / (30 * s), 0, 1)
                            - (high > 0 ? 2 * crooked(at, f) : 0);
            if (w > worth) {
                worth = w;
                best = new Vector3d(at);
            }
        }
        return best;
    }

    private boolean damp(Vector3d at, Vector3d f) {
        return rocks.wet(new Vector3d(f).mul(0.6).add(at))
                || rocks.wet(new Vector3d(f).mul(0.7 * high).add(at))
                || f.y > -0.5 && rocks.wet(new Vector3d(f).mul(high).add(at).sub(0, 0.6 * high, 0));
    }

    public boolean between(Vector3d a, Vector3d b) {
        return rocks == null || rocks.meets(a, b, new Vector3d(), new Vector3d());
    }

    @Nullable
    public Vector3d over(Vector3d feet) {
        if (rocks == null || alive() < 6) return null;
        Vector3d best = null, at = new Vector3d(), f = new Vector3d();
        double worth = 1e9;
        for (int i = 0; i < 9; i++) {
            double a = i * 2.4, r = i == 0 ? 0 : (1.5 + 0.8 * i) * s;
            Vector3d p = new Vector3d(feet).add(Math.sin(a) * r, 1.5, Math.cos(a) * r);
            if (rocks.solid(p)
                    || !rocks.meets(p, new Vector3d(p).add(0, 90, 0), at, f)
                    || f.y > -0.5
                    || at.y - feet.y < 2.6 * high
                    || damp(at, f)) continue;
            double w = r + 14 * s * crooked(at, f);
            if (w < worth) {
                worth = w;
                best = new Vector3d(at);
            }
        }
        return best;
    }

    void retells(String then) {
        this.then = then;
    }

    @Override
    void tick(double dt, Ground ground) {
        if (rock == null) return;
        if (rocks == null) rocks = new RockSurfaceSampler(rock, 20 * s, 2.1 * high);
        time += dt;
        if (time - floor0 > 12) {
            floor0 = time;
            rocks.forget();
        }
        if (!started) begins();
        if (!front.alive()) {
            apart(dt);
            return;
        }
        learn.tick(dt);
        reflex.tick(dt, 1);
        was.set(pos);
        if (act != null) {
            act.tick(dt);
            if (act.done) {
                act = null;
                for (Leg l : legs) if (l.own) l.wait = 0;
            }
        }
        if (dying) died += dt;
        switch (mode) {
            case FALL -> drops(dt);
            case LEAP -> leaps(dt);
            case BACK -> onBack(dt);
            default -> {
                if (dying) goesDown(dt);
                if (mode != Mode.BACK) {
                    travels(dt);
                    crawls(dt);
                }
            }
        }
        double f = 1 - Math.exp(-10 * dt);
        moves.lerp(new Vector3d(pos).sub(was).div(dt), f);
        stands(dt);
        poses(dt);
    }

    private void begins() {
        Quaterniond r =
                front.alive()
                        ? new Quaterniond(root.rot).mul(front.local)
                        : new Quaterniond(root.rot);
        body.set(r);
        pos.set(root.rot.transform(new Vector3d(front.offset)).add(root.pos))
                .sub(r.transform(new Vector3d(neck)));
        r.transform(up.set(0, 1, 0));
        r.transform(ahead.set(0, 0, 1));
        Vector3d out = new Vector3d();
        double near = rocks.height(rocks.feel(pos, up, out));
        if (near > 1.7 * high) {
            if (rocks.feel(pos, null, out) > 0.01 && out.length() > 1e-4) {
                Vector3d n = new Vector3d(out).normalize();
                if (rocks.height(rocks.feel(pos, n, out)) < 1.5 * high) {
                    turnTo(n, 1);
                    log.accept("has hold of the " + side());
                }
            }
        }
        mode = Mode.CRAWL;
        v = spin = 0;
        falls.zero();
        pace.set(0);
        felt = high;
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
                        if (stopAt <= 0) {
                            arrives();
                        } else next = 4;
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
        boolean isRoot = shape.kind == TitanSpecies.DEEPROOT;
        burst -= dt;
        if (isRoot) runs = true;
        else if (burst <= 0) {
            runs = !runs;
            burst =
                    (runs
                                    ? 0.9 + 1.7 * rng.nextDouble()
                                    : 0.25 + 0.75 * rng.nextDouble() * rng.nextDouble() * 1.6)
                            * q;
        }
        boolean goes =
                dir != null && (runs || sprint) && !freezes && !rocks.blind && !learn.stumbling();
        double n = alive(),
                able = (n >= 8 ? 1 : 0.35 + 0.65 * n / 8) * learn.speed() * (isRoot ? 0.58 : 1.0);
        if (goes)
            want =
                    mode == Mode.LIE
                            ? n < 2 ? 0 : (runs ? 2.8 : 0) * speedScale()
                            : (sprint && n >= 8 ? 21 : creeps ? 5 : 12.5) * speedScale() * able;
        double turn = 0;
        if (dir != null) {
            turn = Math.atan2(new Vector3d(ahead).cross(dir).dot(up), ahead.dot(dir));
            want *= KinematicRig.clamp(1.15 - 0.55 * Math.abs(turn), 0.12, 1);
        } else if (act != null) {
            if (!act.locked && !act.aborted() && (mode == Mode.CRAWL || mode == Mode.LIE)) {
                Vector3d d = frame(act.target);
                if (Math.hypot(d.x, d.z) > 3 * s) turn = Math.atan2(d.x, d.z);
            }
        } else if (hasLook
                && !rests
                && !hasGoal
                && (mode == Mode.CRAWL || mode == Mode.LIE && n >= 1)) {
            Vector3d d = new Vector3d(look).sub(pos);
            d.sub(new Vector3d(up).mul(d.dot(up)));
            if (d.length() > 4 * s) {
                double a =
                        Math.atan2(new Vector3d(ahead).cross(d).dot(up), ahead.dot(d.normalize()));
                if (Math.abs(a) > (faces ? 0.08 : Math.toRadians(faceWithin))) {
                    turn = a;
                    faces = runs || Math.abs(a) > 1;
                } else faces = false;
                if (!faces) turn = 0;
            }
        }
        want *= lets();
        pace.to(want, (want > pace.x ? 13 : 17) * inertiaScale(), dt);
        v = Math.max(0, pace.x);
        if (v < 0.05 && want == 0) v = 0;
        double most = 2.1 * inertiaScale() * able;
        spinTo.to(
                (mode == Mode.LIE ? act != null ? 0.7 : runs ? 0.4 : 0 : 1)
                        * KinematicRig.clamp(turn * 6 * inertiaScale(), -most, most)
                        * (dir != null && !goes ? 0.35 : 1)
                        * lets(),
                9 * inertiaScale(),
                dt);
        spin = spinTo.x;
        if (dir != null) drive.set(dir);
        else drive.set(ahead);
    }

    private final Spring spinTo = new Spring();
    private final Vector3d drive = new Vector3d(0, 0, 1);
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
        return KinematicRig.clamp((19 * s - worst) / (6 * s), 0.2, 1);
    }

    private void arrives() {
        hasGoal = false;
        moving = false;
        way = List.of();
        trail = null;
        planned.set(1e9, 0, 0);
        tried = 0;
        if (then.equals("rest")) {
            rests = true;
        }
        then = "";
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
            double a = Math.acos(KinematicRig.clamp(up.dot(out), -1, 1)), k = a * (5 + 0.5 * v / q);
            tips = Math.min(tips + 14 / s * dt, Math.min(k, 3.4) / q);
            if (a > 1e-4) turnTo(out, Math.min(1, tips * dt / a));
        }
        boolean bare = h > 1.75 * high && f < 0.02;
        boolean few = alive() < least(), none = up.y < 0.4 && holding() < 2;
        if (bare || few || none) {
            if ((clinging += dt) > (bare ? 0.15 : few ? 0.4 : 1.2)) {
                lets(
                        bare ? "has nothing under its feet" : "has too few legs left to hold on",
                        few && !bare && up.y < 0);
                return;
            }
        } else clinging = 0;
        int left = 0, right = 0;
        for (Leg l : legs)
            if (l.alive()) {
                if (l.side > 0) left++;
                else right++;
            }
        boolean lies = up.y > 0.4 && (left < 2 || right < 2);
        tilts = !lies ? 0 : left < right ? -0.2 : right < left ? 0.2 : 0;
        if (lies != (mode == Mode.LIE)) {
            mode = lies ? Mode.LIE : Mode.CRAWL;
            log.accept(
                    lies
                            ? "cannot stand on what it has left and lies on its belly"
                            : "is on its legs again");
            if (lies) halt();
        }
        double want =
                high * (lies ? 0.5 : 1 - 0.36 * tucked.x + 0.16 * reared.x)
                        + squash.x
                        + (lies ? 0 : lift.x);
        double by = KinematicRig.clamp((want - h) * 9 / q, -22 * q, 22 * q) * dt;
        pos.add(new Vector3d(up).mul(by));
        felt = h;
    }

    private double tilts, fallStartY;

    void lets(String why, boolean back) {
        if (mode == Mode.FALL) return;
        flat = back;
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

    private double tips, rights;

    private void drops(double dt) {
        v = 0;
        falls.y = Math.max(falls.y - 30 * dt, -55);
        Vector3d step = new Vector3d(falls).mul(dt), at = new Vector3d(), f = new Vector3d();
        double low = (flat ? 0.8 : 0.62) * high;
        if (rocks.meets(pos, new Vector3d(pos).add(step).add(0, -low, 0), at, f) && f.y > 0.5) {
            double hard = KinematicRig.clamp(-falls.y / 30, 0, 1.4);
            double drop = Math.max(0, fallStartY - (at.y + low));
            pos.add(step.x, 0, step.z);
            pos.y = Math.max(at.y + low, pos.y + step.y);
            if (flat) {
                turnTo(new Vector3d(0, -1, 0), 1);
                mode = Mode.BACK;
                onBack = rolls = 0;
                backFor = (alive() > 4 ? 6 : 9) * q;
                falls.zero();
                flat = false;
                log.accept(String.format("lands on its back, %.0f blocks/s", hard * 30));
                if (hard > 0.2) onFell.run();
                if (drop > 6.0) onGroundImpact.accept(drop, new Vector3d(at));
                return;
            }
            mode = Mode.CRAWL;
            squash.x = 0;
            squash.v = 0;
            squash.set(0.62 * high - high);
            falls.zero();
            felt = low;
            if (up.y < 0.3) {
                turnTo(new Vector3d(0, 1, 0), 1);
            }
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
            double more = 9 * q - falls.dot(out);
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
        Vector3d to = new Vector3d(0, flat ? -1 : 1, 0);
        double left = up.angle(to);
        rights = Math.min(rights + 22 / s * dt, Math.min(4.6 / q, 5 * left / q + 0.1));
        if (left > 1e-3) turnTo(to, Math.min(1, rights * dt / left));
        if (!rocks.known(pos)) pos.sub(step);
    }

    private boolean flat;
    private double onBack, backFor, rolls;

    private void onBack(double dt) {
        v = 0;
        spin = 0;
        onBack += dt;
        Vector3d at = new Vector3d(), f = new Vector3d();
        boolean over = !dying && onBack > backFor || dying && up.y > -0.99;
        double was = KinematicRig.ease(rolls);
        if (over) {
            rolls = Math.min(1, rolls + dt / (1.1 * q));
            double a = Math.PI * (KinematicRig.ease(rolls) - was);
            up.rotateAxis(a, ahead.x, ahead.y, ahead.z).normalize();
            ahead.sub(new Vector3d(up).mul(ahead.dot(up))).normalize();
        }
        double k = dying ? 1 - KinematicRig.ease(rolls) : KinematicRig.ease(rolls),
                want = (0.8 + 0.2 * k + (over ? 0.55 * Math.sin(Math.PI * rolls) : 0)) * high;
        if (dying && !over) want = 0.8 * high;
        if (rocks.meets(
                new Vector3d(pos).add(0, 0.3 * high, 0),
                new Vector3d(pos).sub(0, 2.2 * high, 0),
                at,
                f)) pos.y += KinematicRig.clamp((at.y + want - pos.y) * 8 / q, -18, 12 * q) * dt;
        else {
            mode = Mode.FALL;
            flat = !over;
            rights = 0;
            falls.zero();
            return;
        }
        if (rolls >= 1) {
            rolls = 0;
            if (dying) {
                up.set(0, -1, 0);
                ahead.y = 0;
                ahead.normalize();
                onBack = 0;
                return;
            }
            up.set(0, 1, 0);
            ahead.y = 0;
            ahead.normalize();
            mode = Mode.CRAWL;
            felt = high;
            squash.set(0);
            for (Leg l : legs) {
                l.own = true;
                own(l);
                l.holds = false;
                l.wait = 0.05 * rng.nextInt(5);
            }
            log.accept("has turned itself over again");
        }
    }

    private final Vector3d leap0 = new Vector3d(),
            leap1 = new Vector3d(),
            leapUp = new Vector3d(),
            bump = new Vector3d();
    private double leapT, leapFor, leapHigh;

    private boolean roomy(Vector3d p, double r) {
        if (rocks.solid(p)) return false;
        for (int i = 0; i < 6; i++) {
            Vector3d o = new Vector3d(p);
            o.setComponent(i % 3, o.get(i % 3) + (i < 3 ? r : -r));
            if (rocks.solid(o)) return false;
        }
        return true;
    }

    private boolean plans(Vector3d feet, boolean past) {
        Vector3d chest = new Vector3d(feet).add(0, 0.9, 0), at = new Vector3d(), f = new Vector3d();
        if (past) {
            Vector3d d = new Vector3d(chest).sub(pos);
            if (d.length() < 3 * s) return false;
            d.normalize();
            if (Math.abs(d.y) < 0.3) d.y += 0.22;
            if (!rocks.meets(chest, new Vector3d(chest).add(d.mul(50 * s)), at, f)) return false;
        } else if (!rocks.meets(chest, new Vector3d(chest).sub(0, 5, 0), at, f)) return false;
        if (alive() < (f.y < -0.5 ? 6 : 5)) return false;
        Vector3d to = new Vector3d(f).mul(high).add(at);
        double far = to.distance(pos);
        if (far < 12 * s || far > 85 * s || damp(at, f) || !roomy(to, 0.5 * high)) return false;
        bump.set(up).add(f).add(0, 1, 0);
        if (bump.length() < 0.2) bump.set(0, 1, 0);
        bump.normalize();
        leapHigh = 0.1 * far + 2 * s;
        for (int i = 1; i < 10; i++)
            if (!roomy(
                    new Vector3d(pos)
                            .lerp(to, i / 10.0)
                            .add(new Vector3d(bump).mul(leapHigh * 4 * i / 10.0 * (1 - i / 10.0))),
                    0.45 * high)) return false;
        leap0.set(pos);
        leap1.set(to);
        leapUp.set(f);
        leapFor = KinematicRig.clamp(far / (38 * q), 0.4 * q, 1.5 * q);
        return true;
    }

    public boolean leaps(Vector3d feet) {
        if (rocks == null || mode != Mode.CRAWL) return false;
        boolean past = rng.nextDouble() < (up.y > 0.4 ? 0.6 : 0.25);
        if (!plans(feet, past) && !plans(feet, !past)) return false;
        halt();
        calm();
        mode = Mode.LEAP;
        leapT = 0;
        for (Leg l : legs) {
            l.swings = l.holds = false;
            l.own = true;
            own(l);
        }
        log.accept(
                String.format(
                        "leaps %.0f blocks to the %s",
                        leap0.distance(leap1),
                        leapUp.y > 0.6 ? "floor" : leapUp.y < -0.6 ? "roof" : "wall"));
        return true;
    }

    private void leaps(double dt) {
        double left = leapFor - leapT;
        leapT += dt;
        v = 0;
        spin = 0;
        double u = Math.min(1, leapT / leapFor);
        Vector3d to =
                new Vector3d(leap0)
                        .lerp(leap1, u)
                        .add(new Vector3d(bump).mul(leapHigh * 4 * u * (1 - u)));
        if (rocks.solid(to)) {
            falls.set(0, 0, 0);
            mode = Mode.FALL;
            flat = false;
            rights = 0;
            return;
        }
        pos.set(to);
        turnTo(leapUp, Math.min(1, dt / Math.max(dt, 0.9 * left)));
        if (u < 1) return;
        mode = Mode.CRAWL;
        felt = high;
        squash.x = 0;
        squash.v = -14 * s;
        falls.zero();
        for (Leg l : legs) {
            l.own = false;
            l.holds = false;
            l.wait = 0;
        }
        shows.at("touch", new Vector3d(pos).sub(new Vector3d(up).mul(0.9 * high)), 0.8 * q);
    }

    public boolean flies() {
        return mode == Mode.FALL || mode == Mode.LEAP;
    }

    public double high() {
        return high;
    }

    public int legs() {
        return alive();
    }

    public Vector3d ahead() {
        return new Vector3d(ahead);
    }

    public Vector3d frame(Vector3d at) {
        Vector3d d = new Vector3d(at).sub(pos), left = new Vector3d(up).cross(ahead);
        return new Vector3d(d.dot(left), d.dot(up), d.dot(ahead));
    }

    private Vector3d world(Vector3d in) {
        return new Vector3d(up)
                .cross(ahead)
                .mul(in.x)
                .add(new Vector3d(up).mul(in.y))
                .add(new Vector3d(ahead).mul(in.z))
                .add(pos);
    }

    public double beside(Vector3d at) {
        return frame(at).x;
    }

    public int striker(int side) {
        for (int p = 0; p < 2; p++)
            for (int i = 0; i < legs.length; i++)
                if (legs[i].pair == p && legs[i].side == side && legs[i].alive()) return i;
        return -1;
    }

    public boolean whole(int i) {
        return i >= 0 && legs[i].alive();
    }

    public String name(int i) {
        return SpiderShape.leg(legs[i].pair, legs[i].side);
    }

    public Vector3d foot(int i) {
        return new Vector3d(legs[i].at);
    }

    public Vector3d home(int i) {
        return new Vector3d(legs[i].home);
    }

    public Vector3d ankle(int i) {
        return new Vector3d(legs[i].foot != null ? legs[i].foot.pos : legs[i].lower.pos);
    }

    public Vector3d tip(int i) {
        return legs[i].foot != null
                ? legs[i].foot.rot.transform(new Vector3d(legs[i].c)).add(legs[i].foot.pos)
                : legs[i].lower.rot.transform(new Vector3d(legs[i].b)).add(legs[i].lower.pos);
    }

    public Vector3d mouth() {
        return front.rot
                .transform(new Vector3d(0, -2.5 * s, 8.5 * s).sub(new Vector3d(neck).mul(0)))
                .add(front.pos)
                .sub(front.rot.transform(new Vector3d(neck)));
    }

    public List<Integer> standing8() {
        List<Integer> l = new ArrayList<>();
        for (int i : new int[] {0, 5, 1, 4, 2, 7, 3, 6}) if (legs[i].alive()) l.add(i);
        if (l.isEmpty()) l.add(0);
        return l;
    }

    @Nullable
    public Vector3d sticks(int i, Vector3d to) {
        Vector3d tip = tip(i),
                d = new Vector3d(to).sub(ankle(i)),
                at = new Vector3d(),
                f = new Vector3d();
        if (d.lengthSquared() < 1e-6) return null;
        d.normalize();
        if (!rocks.meets(
                new Vector3d(tip).sub(new Vector3d(d).mul(4 * s)),
                new Vector3d(tip).add(new Vector3d(d).mul(4 * s + 1)),
                at,
                f)) return null;
        return at.add(d.mul(0.9 * s));
    }

    public void dropsOn(Vector3d feet, double most) {
        double fall = Math.sqrt(2 * Math.max(1, pos.y - feet.y - 0.6 * high) / 30),
                x = feet.x - pos.x,
                z = feet.z - pos.z,
                d = Math.hypot(x, z),
                speed = Math.min(most, d / Math.max(0.2, fall));
        halt();
        calm();
        lets("drops on them", false);
        falls.set(d < 1e-3 ? 0 : x / d * speed, -2, d < 1e-3 ? 0 : z / d * speed);
    }

    private static final Set<String> HANGS = Set.of("drop", "shed"),
            LYING = Set.of("bite", "web", "shake");

    @Override
    @Nullable
    public String cannot(MoveLibrary.Move m) {
        if (dying || !front.alive()) return "it is dying";
        if (mode == Mode.FALL || mode == Mode.LEAP || mode == Mode.BACK)
            return "it is " + posture();
        if (mode == Mode.LIE && !LYING.contains(m.name)) return "it cannot stand any more";
        return switch (m.name) {
            case "stab" -> striker(1) < 0 && striker(-1) < 0 ? "it has no front legs" : null;
            case "pounce" -> alive() < 6 ? "it has not enough legs to leap" : null;
            case "drop", "shed" -> alive() < 6 ? "it cannot hang from a roof any more" : null;
            case "bite" ->
                    (fangs == null ? front.alive() : fangs[0].alive() || fangs[1].alive())
                            ? null
                            : "it has no fangs";
            case "web", "shake" -> null;
            default -> "it has no such move";
        };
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
        Vector3d then = new Vector3d(moves).mul(0.5 * Math.min(1.5, m.hitFrom * q)).add(at),
                chest = new Vector3d(then).add(0, 1.2, 0),
                in = frame(then),
                eye = new Vector3d(up).mul(0.5 * high).add(pos);
        double flat1 = Math.hypot(in.x, in.z) / s,
                far = in.length() / s,
                off = Math.toDegrees(Math.abs(Math.atan2(in.x, in.z)));
        boolean before =
                off < (mode == Mode.LIE ? 1.2 : 1) * m.angle && flat1 > m.near && flat1 < m.far;
        switch (m.name) {
            case "bite":
                return v < 9 * q
                        && before
                        && in.y > -16 * s
                        && in.y < 3 * s
                        && !between(mouth(), chest);
            case "stab":
                return v < 9 * q
                        && before
                        && in.y > -26 * s
                        && in.y < 10 * s
                        && striker(in.x >= 0 ? 1 : -1) >= 0
                        && !between(eye, chest);
            case "web":
                return v < 6 * q
                        && off < m.angle
                        && far > m.near
                        && far < m.far
                        && !between(eye, chest);
            case "pounce":
                return v < 6 * q
                        && off < m.angle
                        && far > m.near
                        && far < m.far
                        && !rocks.wet(chest)
                        && !between(eye, chest)
                        && (plans(then, false) || plans(then, true));
            case "drop":
                {
                    double deep = pos.y - at.y, t = Math.sqrt(2 * Math.max(1, deep) / 30) + 0.8 * q;
                    if (up.y > -0.6
                            || v > 4 * q
                            || deep < 2 * high
                            || deep > 95
                            || rocks.wet(chest)) return false;
                    return Math.hypot(
                                            at.x + 0.5 * moves.x * t - pos.x,
                                            at.z + 0.5 * moves.z * t - pos.z)
                                    < m.far * s
                            && !between(pos, chest);
                }
            case "shed":
                {
                    if (up.y > 0.35
                            || v > 6 * q
                            || Math.hypot(at.x - pos.x, at.z - pos.z) > m.far * s) return false;
                    Vector3d p = new Vector3d(), f = new Vector3d();
                    return rocks.meets(
                                    new Vector3d(at).add(0, 1.5, 0),
                                    new Vector3d(at).add(0, 75, 0),
                                    p,
                                    f)
                            && f.y < -0.5
                            && p.y - at.y > 6;
                }
            default:
                return false;
        }
    }

    final Vector3d webbed = new Vector3d();
    double webbedTill = -99;

    @Override
    public void caught(Vector3d at, double seconds) {
        webbed.set(at);
        webbedTill = time + seconds;
    }

    @Override
    public String lurking() {
        return "drop";
    }

    @Override
    public double suits(MoveLibrary.Move m, Vector3d at) {
        Vector3d in = frame(at);
        double d = Math.hypot(in.x, in.z) / s, l = in.length() / s;
        boolean caught = time < webbedTill && webbed.distance(at) < 6 * s + 3,
                hangs = up.y < -0.5,
                high1 = up.y < 0.4;
        return switch (m.name) {
            case "bite" -> l < 24 ? 1.6 : high1 ? 0.2 : 0.6;
            case "stab" -> (l < 36 ? 1.5 : high1 ? 0.25 : 0.7) * (caught ? 2 : 1);
            case "web" -> caught ? 0.1 : l < 14 ? 0.3 : 1;
            case "pounce" -> (l < 16 ? 0.4 : 1.2) * (caught ? 1.8 : 1);
            case "drop" -> hangs ? 2 : high1 ? 1 : 0.5;
            case "shed" -> hangs ? 1 : high1 ? 0.6 : 0.15;
            default -> 1;
        };
    }

    @Override
    public double patience(MoveLibrary.Move m) {
        return switch (m.name) {
            case "drop" -> 24;
            case "shed" -> 18;
            case "pounce", "web" -> 12;
            default -> 10;
        };
    }

    @Override
    public TitanAttack start(MoveLibrary.Move m, Vector3d at) {
        halt();
        calm();
        feeler = null;
        hasLook = false;
        return act = new SpiderStrike(this, m, at);
    }

    private boolean dying;
    private double died;

    @Override
    public boolean dies() {
        if (!started || !front.alive() || rocks == null) return false;
        if (act != null) {
            act.abort();
            act = null;
        }
        halt();
        calm();
        feeler = null;
        dying = true;
        died = 0;
        flat = true;
        shows.at("dies", face(), 1.3 * q);
        log.accept("dies on the " + side());
        if (mode == Mode.BACK) {
            rolls = 0;
            onBack = 0;
            if (up.y > -0.5) up.set(0, -1, 0);
        } else if (mode != Mode.FALL) {
            if (up.y < 0.4 || mode == Mode.LEAP) {
                mode = Mode.CRAWL;
                lets("lets go", true);
            } else threatens(0.8 * q);
        }
        return true;
    }

    private void goesDown(double dt) {
        if (died < 0.75 * q) return;
        mode = Mode.BACK;
        rolls = 0;
        onBack = 0;
        rears = false;
        for (Leg l : legs) {
            l.swings = l.holds = false;
            l.own = true;
            own(l);
        }
    }

    @Override
    public boolean dead() {
        return died > 20 || mode == Mode.BACK && up.y < -0.9 && onBack > 2.6 * q;
    }

    private double shrink() {
        return 1 - 0.46 * tucked.x;
    }

    private boolean place(
            Leg l, Vector3d p, Vector3d n, Vector3d fwd, double wide, Vector3d to, Vector3d face) {
        Vector3d left = new Vector3d(n).cross(fwd).normalize(),
                hip = new Vector3d(p).add(new Vector3d(n).mul(0.15 * high));
        double reach = 0.97 * (l.l1 + l.l2 + l.l3);
        l.wait = 0;
        for (double h : new double[] {0.75, 1.9})
            for (double k : new double[] {1, 0.8, 0.62, 1.12}) {
                double r = wide * k * shrink();
                Vector3d out =
                        new Vector3d(left)
                                .mul(l.home.x * r)
                                .add(
                                        new Vector3d(fwd)
                                                .mul(
                                                        l.home.z * r
                                                                + (l.pair == 0
                                                                        ? 1.2 * s * (1 - tucked.x)
                                                                        : 0)));
                Vector3d over = new Vector3d(p).add(out).add(new Vector3d(n).mul(h * high)),
                        low = new Vector3d(over).sub(new Vector3d(n).mul((h + 2.15) * high)),
                        in =
                                new Vector3d(p)
                                        .sub(new Vector3d(n).mul(2.0 * high))
                                        .add(new Vector3d(out).mul(0.12));
                if (rocks.meets(hip, over, to, face)
                        || rocks.meets(over, low, to, face)
                        || rocks.meets(low, in, to, face))
                    if (new Vector3d(to).sub(p).dot(out) > 0.42 * out.lengthSquared() / k
                            && to.distance(new Vector3d(p).add(new Vector3d(out).normalize(3 * s)))
                                    < reach) return true;
            }
        l.wait = 0.2;
        return false;
    }

    private void lifts(Leg l, double seconds, Vector3d p, Vector3d n, Vector3d fwd) {
        if (!place(l, p, n, fwd, 1, l.to, l.face1)) {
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
        l.lift = (l.pair == 0 ? 4.6 : 3.2) * s + 0.12 * l.from.distance(l.to);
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
        tucked.to(rests ? 1 : 0, (rests ? 2.2 : 5) / q, dt);
        if (rears && (doing -= dt) <= 0 && doing > -1) rears = false;
        reared.to(rears && mode == Mode.CRAWL ? 1 : 0, (rears ? 6 : 4) / q, dt);
        squash.to(0, 5.5 / q, dt);
        if (mode != Mode.CRAWL && mode != Mode.LIE) {
            sprawls(dt);
            return;
        }
        double fast = Math.hypot(v, 0) + Math.abs(spin) * 14 * s;
        boolean walks = fast > 0.8 * q;
        double stride = 14 * s,
                share = KinematicRig.lerp(0.36, 0.46, KinematicRig.clamp(fast / (21 * q), 0, 1)),
                cycle = Math.max(stride / Math.max(fast, 1e-3), 0.52 * q);
        if (walks) phase += dt / Math.min(cycle, 1.6 * q);
        int[] up4 = new int[2];
        int air = 0;
        for (Leg l : legs)
            if (l.alive() && l.swings) {
                up4[l.set]++;
                air++;
            }
        double takes = KinematicRig.clamp(share * Math.min(cycle, 1.6 * q), 0.22 * q, 0.36 * q);
        for (Leg l : legs) {
            if (!l.alive()) continue;
            if (l.wait > 0) l.wait -= dt;
            if (rears && l.holds && (l.pair == 0 || l.pair == 1 && reared.x > 0.35)) {
                l.holds = false;
                l.own = true;
                own(l);
            }
            boolean claimed = act != null && act.claims(index(l));
            if (claimed && !l.own) {
                l.holds = l.swings = false;
                l.own = true;
                own(l);
            }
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
                            n = new Vector3d(),
                            f =
                                    new Vector3d(ahead)
                                            .rotateAxis(
                                                    KinematicRig.clamp(
                                                            spin * 0.5 * cycle, -0.5, 0.5),
                                                    up.x,
                                                    up.y,
                                                    up.z);
                    if (place(l, p, up, f, 1, n, l.face1)) l.aim.set(n);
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
                        onFootLanded.accept(l.limb, v > 14 * q ? 1.0 : 0.2);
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
                boolean busy = l == feeler || rears && l.pair < 2;
                if (claimed) {
                    if (act.pin != null && index(l) == act.leg()) {
                        l.at.set(act.pin);
                        own(l);
                    } else {
                        Vector3d w = body.transformInverse(world(act.foot(index(l))).sub(pos));
                        double firm = act.striking() ? 60 : 22 / q;
                        body.transform(
                                        l.at.set(
                                                l.ox.to(w.x, firm, dt),
                                                l.oy.to(w.y, firm, dt),
                                                l.oz.to(w.z, firm, dt)))
                                .add(pos);
                    }
                    l.face.lerp(up, 1 - Math.exp(-5 * dt)).normalize();
                    l.wait = 0;
                    l.limb.at.set(l.at);
                    l.limb.swinging = true;
                    l.limb.contact = false;
                    continue;
                }
                if (!busy && l.wait <= 0) {
                    l.wait = 0.25;
                    lifts(l, 0.22 * q, pos, up, ahead);
                    if (!l.swings) {
                        l.own = true;
                    }
                }
                if (l.own && !l.swings) {
                    Vector3d w =
                            busy
                                    ? busy(l)
                                    : new Vector3d(
                                            l.home.x * 0.9, l.home.y + 0.5 * high, l.home.z * 0.9);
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
                    if (turn && (up4[1 - l.set] <= 2 || lost) || lost && l.wait <= 0 && air < 5) {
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
                            up4[l.set]++;
                            air++;
                        }
                    }
                } else if (l.wait <= 0
                        && (lost
                                || air < (rests ? 2 : 3)
                                        && up4[1 - l.set] == 0
                                        && strays(l, left))) {
                    lifts(
                            l,
                            (rests ? 0.42 : 0.24) * q * (0.9 + 0.3 * rng.nextDouble()),
                            pos,
                            up,
                            ahead);
                    if (l.swings) {
                        up4[l.set]++;
                        air++;
                        for (Leg o : legs)
                            if (o != l)
                                o.wait =
                                        Math.max(
                                                o.wait,
                                                (rests ? 0.2 : 0.07)
                                                        * q
                                                        * (0.7 + 0.6 * rng.nextDouble()));
                    }
                }
            }
            l.limb.at.set(l.at);
            l.limb.swinging = l.swings || l.own;
            l.limb.contact = l.holds;
        }
        feels(dt, walks);
    }

    private int index(Leg l) {
        return 2 * l.pair + (l.side > 0 ? 0 : 1);
    }

    private double landedAt = -9;

    private boolean under(Leg l) {
        Vector3d d = front.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos));
        double r = Math.hypot(l.home.x, l.home.z);
        return (d.x * l.home.x + d.z * l.home.z) / r < 0.2 * r * shrink();
    }

    private void round(Leg l, double share) {
        Vector3d d = front.rot.transformInverse(new Vector3d(l.at).sub(l.upper.pos));
        double r = Math.hypot(l.home.x, l.home.z),
                need = 0.55 * r * shrink(),
                o = Math.hypot(d.x, d.z);
        if (o < need)
            l.at.add(
                    front.rot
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

    private void feels(double dt, boolean walks) {
        feels -= dt;
        if (feeler != null) {
            feltFor -= dt;
            if (feltFor <= 0 || walks || rests || rears || act != null || !feeler.alive()) {
                Leg l = feeler;
                feeler = null;
                l.wait = 0;
                nextFeel = (feels > 0 ? 0.25 : 1.2 + 4 * rng.nextDouble()) * q;
            }
            return;
        }
        if (walks || rests || rears || act != null || mode != Mode.CRAWL) {
            nextFeel = Math.max(nextFeel, 0.5 * q);
            return;
        }
        if ((nextFeel -= dt) > 0 || anySwing()) return;
        Leg l = legs[rng.nextInt(2)];
        if (!l.alive() || !l.holds) {
            nextFeel = 0.4;
            return;
        }
        feeler = l;
        l.holds = false;
        l.own = true;
        own(l);
        l.wait = 0;
        feltFor = (1.3 + 1.5 * rng.nextDouble()) * q;
        taps = rng.nextInt(1000);
    }

    private Vector3d busy(Leg l) {
        double t = time / q, d = l.side;
        if (rears) {
            double w = Math.sin(2.1 * t + d * 0.6 + l.pair);
            return l.pair == 0
                    ? new Vector3d(
                            d * (11 + 1.6 * w) * s,
                            (20 + 2.2 * Math.sin(3.3 * t + d)) * s,
                            (15 + 1.5 * w) * s)
                    : new Vector3d(
                            d * (22 + 1.2 * w) * s,
                            (13 + 2 * Math.sin(2.7 * t + 2 + d)) * s,
                            (9 + w) * s);
        }
        double tap = Math.max(0, Math.sin(5.2 * t + taps)), sweep = Math.sin(1.9 * t + taps);
        return new Vector3d(
                d * (7.5 + 5 * sweep) * s,
                -high + (7.5 - 7 * tap * tap) * s,
                (24 + 2.5 * Math.cos(2.7 * t + taps)) * s);
    }

    private void sprawls(double dt) {
        if (mode == Mode.BACK) {
            double close = dying ? Math.max(0.36, 0.62 - 0.16 * onBack / q) : 0.62,
                    kicks = dying ? Math.exp(-1.3 * onBack / q) : 1;
            for (Leg l : legs)
                if (l.alive()) {
                    l.own = true;
                    double p = 5.5 * time / q + l.pair * 1.7 + l.side * 0.9,
                            w = kicks * Math.sin(p),
                            u = kicks * Math.cos(1.3 * p);
                    body.transform(
                                    l.at.set(
                                            l.ox.to(l.home.x * (close + 0.16 * w), 7 / q, dt),
                                            l.oy.to(
                                                    -high * (dying ? 0.95 : 1.15) + 3.5 * s * u,
                                                    7 / q,
                                                    dt),
                                            l.oz.to(l.home.z * close + 4 * s * u, 7 / q, dt)))
                            .add(pos);
                    l.face.lerp(up, 0.2).normalize();
                    l.limb.at.set(l.at);
                    l.limb.swinging = true;
                    l.limb.contact = false;
                }
            return;
        }
        if (mode == Mode.LEAP) {
            double u = Math.min(1, leapT / leapFor);
            for (Leg l : legs)
                if (l.alive()) {
                    l.own = true;
                    boolean fore = l.pair < 2;
                    body.transform(
                                    l.at.set(
                                            l.ox.to(l.home.x * (fore ? 0.85 : 0.75), 12 / q, dt),
                                            l.oy.to(
                                                    fore
                                                            ? KinematicRig.lerp(0.1, -0.75, u)
                                                                    * high
                                                            : KinematicRig.lerp(-0.9, -0.5, u)
                                                                    * high,
                                                    12 / q,
                                                    dt),
                                            l.oz.to(
                                                    l.home.z + (fore ? 5 : -7 * (1 - 0.5 * u)) * s,
                                                    12 / q,
                                                    dt)))
                            .add(pos);
                    l.face.lerp(up, 0.2).normalize();
                    l.limb.at.set(l.at);
                    l.limb.swinging = true;
                    l.limb.contact = false;
                }
            return;
        }
        for (Leg l : legs)
            if (l.alive()) {
                l.own = true;
                double w = Math.sin(9 * time / q + l.pair * 1.3 + l.side);
                body.transform(
                                l.at.set(
                                        l.ox.to(l.home.x * (1.02 + 0.05 * w), 8 / q, dt),
                                        l.oy.to((2 + 1.5 * w) * s - 0.2 * high, 8 / q, dt),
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
        double push = (along - lastAlong) / dt;
        lastAlong = along;
        lean.to(KinematicRig.clamp(-push / (60 * q) * 0.13, -0.13, 0.13), 9 / q, dt);
        list.to(KinematicRig.clamp(-spin * 0.05 * q, -0.1, 0.1), 7 / q, dt);
        double steps = v > 0.8 * q ? 1 : 0;
        bob.to(steps, 6 / q, dt);
        double hop = bob.x * 0.32 * s * Math.sin(4 * Math.PI * phase),
                rock = bob.x * 0.022 * Math.sin(2 * Math.PI * phase + 0.6);
        double breath = (0.35 + 0.65 * (1 - tucked.x)) * Math.sin(1.7 * t);
        body.setFromNormalized(new Matrix3d(left, up, ahead)).normalize();
        double ay = act == null ? 0 : act.yaw,
                ap = act == null ? 0 : act.pitch,
                ar = act == null ? 0 : act.roll;
        tipped.to(tilts, 4 / q, dt);
        body.rotateYXZ(
                learn.yaw + reflex.yaw + ay,
                ap
                        + lean.x
                        + learn.pitch
                        + reflex.pitch
                        - 0.5 * reared.x
                        + 0.03 * reared.x * Math.sin(2.1 * t),
                list.x + rock + ar + tipped.x + learn.roll + reflex.roll);
        double drop = hop + 0.09 * s * breath + learn.up + reflex.up + (act == null ? 0 : act.up);
        Vector3d at =
                new Vector3d(up)
                        .mul(drop)
                        .add(new Vector3d(left).mul(learn.side + (act == null ? 0 : act.aside)))
                        .add(new Vector3d(ahead).mul(act == null ? 0 : act.ahead))
                        .add(pos);
        Vector3d down = body.transformInverse(new Vector3d(0, -1, 0));
        if (mode == Mode.CRAWL && rocks != null) {
            Vector3d mid = root.rot.transform(new Vector3d(rearRest)).add(root.pos),
                    n = root.rot.transform(new Vector3d(0, 1, 0)),
                    out = new Vector3d();
            double f = rocks.feel(mid, n, out),
                    e =
                            KinematicRig.clamp(
                                            rearHigh * (1 - 0.3 * tucked.x)
                                                    - Math.max(
                                                            0.85 * rocks.below,
                                                            Math.min(
                                                                    rocks.height(f),
                                                                    rocks.nearest
                                                                            + 0.3 * rearHigh)),
                                            -0.6 * rearHigh,
                                            rearHigh)
                                    / rearFar;
            if (out.length() > 1e-5) out.normalize();
            else out.zero();
            double gain = 4.5 / q * dt * (e > 0 ? 1.6 : 1);
            fold =
                    KinematicRig.clamp(
                            fold - gain * e * out.dot(n) - 0.6 * fold * dt / q, -1.35, 0.75);
            double same = out.dot(up);
            lift.to(
                    same < 0.5
                            ? 0
                            : KinematicRig.clamp(e * rearFar - 0.12 * rearHigh, 0, 0.7 * rearHigh)
                                    * Math.min(1, (same - 0.5) * 2.5),
                    5 / q,
                    dt);
            side2 =
                    KinematicRig.clamp(
                            side2
                                    + gain * e * out.dot(root.rot.transform(new Vector3d(1, 0, 0)))
                                    - 1.2 * side2 * dt / q,
                            -0.5,
                            0.5);
        } else if (mode == Mode.BACK) {
            Vector3d mid = root.rot.transform(new Vector3d(rearRest)).add(root.pos),
                    a = new Vector3d(),
                    b = new Vector3d();
            if (rocks.meets(mid, new Vector3d(mid).sub(0, 4 * rearHigh, 0), a, b))
                fold =
                        KinematicRig.clamp(
                                fold
                                        + 4
                                                / q
                                                * dt
                                                * KinematicRig.clamp(
                                                        (rearTop - mid.y + a.y) / rearFar, -1, 1)
                                                * -up.y,
                                -0.6,
                                0.4);
            side2 *= 1 - 2 * dt;
        } else {
            fold *= 1 - 2 * dt;
            side2 *= 1 - 2 * dt;
        }
        sag.to(
                fold
                        - 0.08 * down.y
                        + KinematicRig.clamp(-push / (60 * q) * 0.12, -0.12, 0.12)
                        - 0.32 * reared.x
                        + 0.05 * tucked.x,
                6 / q,
                dt);
        lag.to(
                side2
                        + KinematicRig.clamp(-spin * 0.16 * q + 0.1 * down.x, -0.34, 0.34)
                        + bob.x * 0.045 * Math.sin(2 * Math.PI * phase),
                5.5 / q,
                dt);
        Quaterniond waist = new Quaterniond().rotationYXZ(lag.x, sag.x + 0.018 * breath, 0);
        root.rot.set(body).mul(new Quaterniond(waist).conjugate()).normalize();
        Vector3d joint = body.transform(new Vector3d(neck)).add(at);
        root.pos.set(joint).sub(root.rot.transform(new Vector3d(front.offset)));
        front.local.set(waist);
        front.follow();
        jaw.to(
                act != null ? act.jaws : reared.x > 0.3 ? 1 : feeler != null ? 0.25 : 0,
                (act != null ? 22 : 9) / q,
                dt);
        if (fangs != null)
            for (int i = 0; i < 2; i++)
                if (fangs[i].alive()) {
                    double d = i == 0 ? 1 : -1;
                    fangs[i].local.rotationYXZ(
                            d * 0.3 * jaw.x,
                            -0.55 * jaw.x - 0.05 * (1 + Math.sin(2.3 * t + i)) * (1 - tucked.x),
                            d * 0.12 * jaw.x);
                    fangs[i].follow();
                }
        Vector3d h = front.rot.transform(new Vector3d(0, 0, 1));
        if (Math.hypot(h.x, h.z) > 0.3) heading = Math.atan2(h.x, h.z);
        for (Leg l : legs) if (l.upper.alive()) bends(l, dt);
    }

    private final Spring tipped = new Spring();
    private double lastAlong;
    private final Vector3d rearRest;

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

    private void bends(Leg l, double dt) {
        front.rot.transform(l.upper.offset, l.upper.pos).add(front.pos);
        Vector3d hip = l.upper.pos,
                n = front.rot.transform(new Vector3d(0, 1, 0)),
                out = new Vector3d(l.at).sub(hip);
        double far = out.length(),
                most = 0.995 * (l.l1 + l.l2),
                least = Math.abs(l.l1 - l.l2) * 1.05 + 0.3;
        out.sub(new Vector3d(n).mul(out.dot(n)));
        Vector3d rest = front.rot.transform(new Vector3d(l.home.x, 0, l.home.z)).normalize();
        double o = out.length(), k = KinematicRig.clamp(o / (4 * s), 0, 1);
        out.mul(k / Math.max(1e-6, o)).add(new Vector3d(rest).mul(1.001 - k)).normalize();
        double above =
                KinematicRig.clamp((new Vector3d(l.at).sub(hip).dot(n) + 4 * s) / (12 * s), 0, 1);
        Vector3d t =
                new Vector3d(n)
                        .mul(0.9 - 1.1 * above)
                        .add(new Vector3d(l.face).mul(0.35))
                        .sub(new Vector3d(out).mul(1.05 - 1.0 * tucked.x - 0.15 * above));
        if (l.own && (rears && l.pair < 2 || l == feeler))
            t.set(out).mul(-0.75).add(new Vector3d(n).mul(rears ? -0.15 : 0.75));
        t.normalize();
        Vector3d own = front.rot.transformInverse(new Vector3d(t));
        if (l.shin.lengthSquared() < 0.1) l.shin.set(own);
        else turns(l.shin, own, 7 / q * dt);
        front.rot.transform(t.set(l.shin));
        Vector3d ankle = new Vector3d(t).mul(l.l3).add(l.at),
                home = new Vector3d(hip).sub(l.at).normalize();
        if (ankle.distance(hip) > most) {
            double lo = 0, hi = 1, wide = Math.acos(KinematicRig.clamp(t.dot(home), -1, 1));
            Vector3d d = new Vector3d();
            for (int i = 0; i < 9; i++) {
                double m = 0.5 * (lo + hi);
                turns(d.set(t), home, m * wide);
                if (ankle.set(d).mul(l.l3).add(l.at).distance(hip) > most) lo = m;
                else hi = m;
            }
            turns(ankle.set(t), home, hi * wide);
            ankle.mul(l.l3).add(l.at);
        }
        l.stretch = Math.max(0, far - l.l3) / (l.l1 + l.l2);
        Vector3d d = new Vector3d(ankle).sub(hip);
        double r = KinematicRig.clamp(d.length(), least, most);
        if (d.lengthSquared() < 1e-9) d.set(out);
        d.normalize();
        double over =
                mode == Mode.BACK || mode == Mode.FALL && flat
                        ? KinematicRig.clamp((0.2 - up.y) / 0.6, 0, 1)
                        : 0;
        Vector3d pole =
                new Vector3d(n).mul(1 - 1.35 * over).add(new Vector3d(out).mul(0.35 + 0.65 * over));
        pole.sub(new Vector3d(d).mul(pole.dot(d)));
        if (l.bend.lengthSquared() > 0.1) {
            front.rot.transform(l.bend);
            Vector3d old = new Vector3d(l.bend).sub(new Vector3d(d).mul(l.bend.dot(d)));
            if (pole.length() < 0.35) pole.lerp(old, 1 - pole.length() / 0.35);
        }
        pole.normalize();
        if (l.bend.lengthSquared() > 0.1) {
            Vector3d old = new Vector3d(l.bend).sub(new Vector3d(d).mul(l.bend.dot(d)));
            if (old.length() > 0.05) {
                old.normalize();
                turns(old, pole, 9 / q * dt);
                pole.set(old);
            }
        }
        l.bend.set(front.rot.transformInverse(new Vector3d(pole)));
        double c = KinematicRig.clamp((l.l1 * l.l1 + r * r - l.l2 * l.l2) / (2 * l.l1 * r), -1, 1),
                sn = Math.sqrt(1 - c * c);
        Vector3d knee = new Vector3d(d).mul(l.l1 * c).add(new Vector3d(pole).mul(l.l1 * sn)),
                shin = new Vector3d(d).mul(r).sub(knee).normalize(),
                hinge = new Vector3d(pole).cross(d).normalize();
        Quaterniond ru = turn(l.a, l.hinge, new Vector3d(knee).normalize(), hinge),
                rl = turn(l.b, l.hinge, shin, hinge);
        double most2 = (l.holds ? 22 : act != null && act.claims(index(l)) ? 26 : 14) / q * dt;
        bends(l.upper, new Quaterniond(front.rot).conjugate().mul(ru).normalize(), most2, l.set2);
        l.upper.follow();
        if (!l.lower.alive()) return;
        bends(l.lower, new Quaterniond(l.upper.rot).conjugate().mul(rl).normalize(), most2, l.set2);
        l.lower.follow();
        if (l.foot == null || !l.foot.alive()) {
            l.set2 = true;
            return;
        }
        Vector3d toe = new Vector3d(l.at).sub(l.foot.pos).normalize();
        bends(
                l.foot,
                new Quaterniond(l.lower.rot)
                        .conjugate()
                        .mul(turn(l.c, l.hinge, toe, hinge))
                        .normalize(),
                most2,
                l.set2);
        l.foot.follow();
        l.set2 = true;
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

    private void apart(double dt) {
        Vector3d at = new Vector3d(), f = new Vector3d();
        double r = 7.5 * s;
        falls.y = Math.max(falls.y - 30 * dt, -55);
        if (rocks.meets(root.pos, new Vector3d(root.pos).add(0, falls.y * dt - r, 0), at, f)) {
            if (falls.y < -6) onFell.run();
            falls.y = 0;
            root.pos.y = at.y + r;
            mode = Mode.LIE;
        } else {
            root.pos.y += falls.y * dt;
            mode = Mode.FALL;
        }
        v = 0;
        pos.set(root.pos);
    }
}
