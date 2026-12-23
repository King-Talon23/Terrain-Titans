package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class SkyStrike extends TitanAttack {
    private final FlyingBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d(), flow = new Vector3d(), flowWay = new Vector3d();
    private double flowed = -99, fade = 1;
    private boolean off;
    private int told;
    public final boolean flies;

    public int side;
    public double pitch, yaw, roll, up, ahead;
    public double bend1, bend2, nods, aside, beak;
    public double near, far, open, other, slap, sweep, tuck;
    public double claws;
    public double gape, lash;
    private double flames;

    public static String base(String name) {
        return switch (name) {
            case "bite" -> "peck";
            case "nip" -> "pick";
            case "wingbuffet" -> "wingslap";
            case "wingblast" -> "gust";
            case "landslam" -> "pounce";
            case "clawstoop" -> "stoop";
            case "shrug" -> "ruffle";
            case "wingbeat", "ashcloud" -> "gust";
            case "grapple" -> "snatch";
            case "shudder" -> "ruffle";
            case "loop" -> "tumble";
            default -> name;
        };
    }

    boolean fire() {
        return is("firebreath") || is("firestrafe");
    }

    public SkyStrike(FlyingBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.middle());
        side = k.beside(at) >= 0 ? 1 : -1;
        flies = with("flies", 0) > 0;
        if (is("wingslap") && k.wing(side) < 0.5) side = -side;
        if (is("pick")) {
            self = () -> target;
        }
    }

    public double with(String name, double d) {
        return move.with(name, d);
    }

    public boolean is(String name) {
        return base(move.name).equals(name);
    }

    public double meets() {
        return (with("at", 3) - t) * q;
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.7 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked) {
            strike.set(target);
            if (t < 0.4 * move.lock && !is("wingslap")) side = k.beside(target) >= 0 ? 1 : -1;
            if (t >= move.lock) locked = true;
        }
        if (is("pick") && t < move.hitTo) strike.set(target);
        double f = KinematicRig.ease(fade), d = Math.PI / 180;
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = -f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        if (!move.neck.isEmpty()) {
            double[] n = KeyframedAttack.sample(move.neck, t);
            bend1 = f * n[0] * d;
            bend2 = f * n[1] * d;
            nods = f * n[2] * d;
            aside = f * n[3] * d * side;
            beak = f * KinematicRig.clamp(n[4], 0, 1);
        }
        if (!move.wings.isEmpty()) {
            double[] w = KeyframedAttack.sample(move.wings, t);
            near = f * w[0] * d;
            far = f * w[1] * d;
            open = f * KinematicRig.clamp(w[2], 0, 1);
            other = f * KinematicRig.clamp(w[3], 0, 1);
            slap = f * KinematicRig.clamp(w[4], 0, 1);
            sweep = f * w[5] * d;
            tuck = f * KinematicRig.clamp(w[6], 0, 1);
        }
        if (!move.legs.isEmpty())
            claws = f * KinematicRig.clamp(KeyframedAttack.sample(move.legs, t)[0], 0, 1);
        if (!move.jaws.isEmpty())
            gape = f * KinematicRig.clamp(KeyframedAttack.sample(move.jaws, t)[0], 0, 1);
        if (!move.tail.isEmpty()) lash = -f * KeyframedAttack.sample(move.tail, t)[4] * d * side;
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "flow" -> {
                    flowed = t;
                    flow.set(k.middle()).y = k.groundY();
                    flowWay.set(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
                    k.shows.at("beat", new Vector3d(k.middle()), 1.2 * q);
                    blows(0.3, 1.3);
                }
                case "hop" -> k.pounces(strike, with("takes", 0.85) * q, with("high", 9) * s);
                case "cry" -> k.shows.at("cry", k.face(), q);
                case "whoosh" -> k.shows.at("beat", new Vector3d(k.middle()), q);
                case "pecks" -> {
                    if (strike.distance(k.beakTip()) < 5 * s)
                        k.shows.at("claw", new Vector3d(k.beakTip()), q);
                }
                case "slaps" -> {
                    for (double u = 0.6; u < 1.05; u += 0.2) {
                        Vector3d p = k.wingAt(side, u);
                        double g = k.land.known(p.x, p.z);
                        if (Math.abs(p.y - g) < 5 * s)
                            k.shows.at("touch", new Vector3d(p.x, g + 0.5, p.z), 0.6 * q);
                    }
                }
                case "rakes" -> {
                    Vector3d p = k.claws();
                    double g = k.land.known(p.x, p.z);
                    if (Math.abs(p.y - g) < 4 * s)
                        k.shows.at("touch", new Vector3d(p.x, g + 0.5, p.z), q);
                }
                case "flame" -> k.shows.at("flamestart", k.beakTip(), q);
                case "sweeps" -> {
                    Vector3d p = k.tailTip();
                    double g = k.land.known(p.x, p.z);
                    if (Math.abs(p.y - g) < 6 * s)
                        k.shows.at("touch", new Vector3d(p.x, g + 0.5, p.z), q);
                    k.shows.at("beat", p, q);
                }
                case "impact" -> {
                    Vector3d p = k.claws();
                    strike.set(p.x, k.groundY(), p.z);
                    event.accept("impact");
                }
                default -> event.accept(what);
            }
        }
        if (!off && flowing() && (puffs -= dt) < 0) {
            puffs = 0.1;
            blows(0.15 + 0.85 * Math.random(), 0.8);
        }
        if (fire() && striking() && (flames -= dt) < 0) {
            flames = 0.09;
            Vector3d m = k.beakTip(), way = k.mouthWay();
            double far = with("fireReach", 30) * s, u = 0.15 + 0.85 * Math.random();
            k.shows.at(
                    "flame",
                    new Vector3d(m)
                            .fma(u * far, way)
                            .add(
                                    (Math.random() - 0.5) * u * 0.4 * far,
                                    (Math.random() - 0.5) * u * 0.3 * far,
                                    (Math.random() - 0.5) * u * 0.4 * far),
                    (0.6 + 1.4 * u) * q);
            if (Math.random() < 0.5)
                k.shows.at("flame", new Vector3d(m).fma(0.08 * far, way), 0.7 * q);
        }
    }

    boolean inFire(Vector3d p) {
        Vector3d m = k.beakTip(), way = k.mouthWay(), d = new Vector3d(p).sub(m);
        double along = d.dot(way), far = with("fireReach", 30) * s;
        if (d.length() < 1.5 * s + 2) return true;
        if (along < -2 || along > far) return false;
        double off = new Vector3d(d).fma(-along, way).length();
        return off < 1.5 * s + Math.max(0, along) * Math.tan(Math.toRadians(with("fireWide", 16)));
    }

    private double puffs;

    private void blows(double share, double size) {
        double far = share * with("flowReach", 55) * s,
                a = k.yaw() + (Math.random() - 0.5) * 1.1,
                x = flow.x + Math.sin(a) * far,
                z = flow.z + Math.cos(a) * far,
                g = k.land.known(x, z);
        if (Math.abs(g - flow.y) < 12 * s) {
            k.shows.at("draft", new Vector3d(x, g + 0.4, z), size * q);
            if (with("ash", 0) > 0)
                k.shows.at(
                        "ashgust", new Vector3d(x, g + 1.5 + 3 * s * Math.random(), z), size * q);
        }
    }

    private boolean flowing() {
        return t - flowed < with("flowFor", 0.75);
    }

    @Override
    public void abort() {
        off = true;
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    public boolean striking() {
        return !off && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (base(move.name)) {
            case "peck", "pick" -> !k.head.alive();
            case "wingslap" -> k.wing(side) < 0.4;
            case "pounce" -> !k.claw(0) && !k.claw(1);
            case "snatch", "stoop" -> k.falls() || !k.claw(0) && !k.claw(1);
            case "tumble" -> k.falls();
            case "firebreath", "firestrafe", "fireball" -> !k.head.alive();
            case "taillash" -> !k.lashes();
            default -> false;
        };
    }

    @Override
    public String with() {
        if (fire()) return "fire";
        if (is("taillash")) return "tail";
        return switch (base(move.name)) {
            case "peck", "pick" -> "beak";
            case "wingslap" -> side > 0 ? "left wing" : "right wing";
            case "gust" -> "wings";
            case "pounce", "stoop", "snatch" -> "claws";
            default -> "body";
        };
    }

    @Override
    public boolean uses(String part) {
        return part.contains(
                is("wingslap")
                        ? "wing"
                        : is("peck") || is("pick") || fire()
                                ? "head"
                                : is("taillash") ? "tail" : "foot");
    }

    @Override
    public double reach(Vector3d p) {
        double more = 3 * s;
        if (fire()) return inFire(p) ? -1e3 : 1e9;
        if (is("taillash")) return k.fromTail(p) + more - 1.5 * s;
        return switch (base(move.name)) {
            case "peck", "pick" -> k.fromBeak(p) + (is("pick") ? 0.5 * s : more - 0.5 * s);
            case "wingslap" -> k.fromWing(side, p) + more - 1.7 * s;
            case "pounce", "stoop", "snatch" -> k.fromClaws(p) + more - s;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        if (fire() || is("fireball")) return k.beakTip();
        if (is("taillash")) return k.tailTip();
        return switch (base(move.name)) {
            case "peck", "pick" -> k.beakTip();
            case "wingslap" -> k.wingAt(side, 1);
            default -> k.claws();
        };
    }

    @Override
    @Nullable
    Vector3d way() {
        if (fire()) {
            Vector3d v = k.mouthWay();
            return new Vector3d(v.x, 0, v.z);
        }
        if (is("taillash")) return null;
        return switch (base(move.name)) {
            case "stoop", "snatch", "peck", "pounce" ->
                    new Vector3d(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
            case "wingslap" ->
                    new Vector3d(
                            Math.cos(k.yaw()) * side + 0.6 * Math.sin(k.yaw()),
                            0,
                            -Math.sin(k.yaw()) * side + 0.6 * Math.cos(k.yaw()));
            default -> null;
        };
    }

    @Override
    public Vector3d from() {
        return is("gust") ? flow : fire() ? from.set(k.beakTip()) : from.set(k.middle());
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return with("shakes", 0) > 0;
    }

    @Override
    public boolean ploughs() {
        return false;
    }

    @Override
    public boolean gouges() {
        return !off && (is("wingslap") || is("taillash") || is("stoop"));
    }

    @Override
    double flows(Vector3d p) {
        if (off || !flowing()) return 0;
        double far = with("flowReach", 55) * s,
                x = p.x - flow.x,
                z = p.z - flow.z,
                d = Math.hypot(x, z),
                on = x * flowWay.x + z * flowWay.z;
        if (d > far || d < 1 || on < 0.72 * d || p.y > flow.y + 26 * s || p.y < flow.y - 14 * s)
            return 0;
        return with("flow", 17)
                * q
                * Math.pow(1 - d / far, 0.5)
                * (1 - 0.6 * (t - flowed) / with("flowFor", 0.75));
    }

    @Override
    boolean grips() {
        return is("snatch") && k.mode == FlyingBody.Mode.AIR;
    }

    @Override
    boolean holds() {
        return !off
                && t < with("drops", 5.4)
                && k.mode == FlyingBody.Mode.AIR
                && (k.claw(0) || k.claw(1))
                && Math.min(k.claws().y - k.floor(), 99) < with("dropHigh", 45) * Math.sqrt(s);
    }

    private double had = -9;

    public boolean has() {
        return t - had < 0.2;
    }

    @Override
    Vector3d grip() {
        had = t;
        return k.claws().sub(0, 1.9, 0);
    }
}
