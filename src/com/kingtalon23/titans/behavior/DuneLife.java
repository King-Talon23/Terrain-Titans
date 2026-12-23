package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.body.WhaleBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class DuneLife extends TitanBehavior {
    private enum Does {
        NOTHING,
        ROAMS,
        STOPS,
        LIES,
        BREACHES,
        FLEES,
        WARNS,
        HEAVES
    }

    private final TitanMind mind;
    private final WhaleBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    private Does does = Does.NOTHING;
    private double t, until, lastBreach = -1e9, lastFluke, clock, side = 1;
    private int step;

    public DuneLife(TitanMind mind, WhaleBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 97 + 3);
        s = k.scale;
        q = Math.sqrt(s);
    }

    private double n(String key, double d) {
        return SwimmerBody.number(k.shape.kind.id(), key, d);
    }

    private double calm;

    @Override
    public double[] own() {
        return k.ice ? new double[] {k.sleeping() ? 1 : 0, 0, 0, 9} : null;
    }

    @Override
    public void owns(double[] p) {
        if (k.ice && p[0] == 1) k.bedded(p[1] == 1);
    }

    private double v(double a, double b) {
        return KinematicRig.lerp(a, b, rng.nextDouble());
    }

    private void begins(Does d, double seconds, String words) {
        does = d;
        t = 0;
        until = seconds;
        step = 0;
        now = words;
    }

    private boolean ridden() {
        for (TitanMind.Known a : mind.known()) if (a.here() && a.felt) return true;
        return false;
    }

    @Override
    public void stop() {
        does = Does.NOTHING;
        now = "";
    }

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        boolean b = hunt0(move, at, moves, dt);
        if (k.ice) now = WhaleBody.icy(now);
        return b;
    }

    private boolean hunt0(String move, Vector3d at, Vector3d moves, double dt) {
        if (k.asleep()) return true;
        if (k.stranded() || k.lying() && k.cannot(k.moves().get(move)) != null && !sinks())
            return false;
        Vector3d c = k.centre();
        double a = Math.atan2(at.x - c.x, at.z - c.z), far = Math.hypot(at.x - c.x, at.z - c.z);
        k.sprint = true;
        if (move.equals("frostblow")) {
            double[] v = k.ventOff();
            double sn = Math.sin(k.yaw()), cs = Math.cos(k.yaw());
            k.go(at.x - sn * v[0] - cs * v[1], Double.NaN, at.z - cs * v[0] + sn * v[1], 4 * s, 0);
            now = "comes under them, its breath first";
        } else if (move.endsWith("breach")) {
            k.go(at.x + moves.x * 2, Double.NaN, at.z + moves.z * 2, Math.max(0, k.burstsAt()), 0);
            now = "comes at them under the sand";
        } else {
            double on = Math.max(60 * s, -k.flukeAt() + 30 * s);
            if (far < 40 * s) a = k.yaw();
            k.go(at.x + Math.sin(a) * on, Double.NaN, at.z + Math.cos(a) * on, 4 * s, 0);
            now = "swims past them under the sand";
        }
        does = Does.NOTHING;
        return true;
    }

    private boolean sinks() {
        if (k.lying()) {
            k.sinks();
            return true;
        }
        return false;
    }

    @Override
    public void tick(double dt) {
        tick0(dt);
        if (k.ice) now = WhaleBody.icy(now);
    }

    private void tick0(double dt) {
        if (k.ice) {
            boolean alone = true;
            for (TitanMind.Known a : mind.known())
                if (a.here() && a.at.distance(k.centre()) < k.half() + n("alone", 100) * s)
                    alone = false;
            calm =
                    alone && does != Does.FLEES && does != Does.WARNS && k.told == null
                            ? calm + dt
                            : 0;
            if (k.asleep()) {
                now = k.posture();
                return;
            }
            if (calm > n("sleepAfter", 240) * q && k.beds()) {
                calm = 0;
                does = Does.NOTHING;
                now = "settles under the ice and sleeps";
                return;
            }
        }
        t += dt;
        clock += dt;
        k.quiet = true;
        if (!k.ready() || k.water == null) return;
        if (k.told != null) {
            if (k.told.equals("breach") && !k.breaching()
                    || k.told.equals("surface") && !k.lying() && t > 60) k.told = null;
            does = Does.NOTHING;
            now = "does what it was told";
            return;
        }
        if (k.gaveUp != null) {
            k.gaveUp = null;
            if (does == Does.ROAMS || does == Does.HEAVES) t = until = 0;
        }
        if (mind.want.calm() && !mind.ordered()) mind.done(mind.want);
        boolean afraid = mind.want == TitanMind.Want.FLEE || mind.unhurt() < 1.2;
        if (afraid && does != Does.FLEES && does != Does.BREACHES) {
            Vector3d from = null;
            double last = 99;
            for (TitanMind.Known b : mind.known())
                if (b.hurt > -50 && mind.since(b.hurt) < last) {
                    last = mind.since(b.hurt);
                    from = b.at;
                }
            k.sinks();
            k.halt();
            begins(Does.FLEES, v(40, 70) * q, "has had enough and goes away under the sand");
            leaves(from);
        }
        if (mind.want == TitanMind.Want.WARN
                && does != Does.WARNS
                && does != Does.FLEES
                && mind.about != null) {
            k.sinks();
            k.halt();
            begins(Does.WARNS, 0, "circles " + mind.about.name + " under the sand");
        }
        if (k.stranded() && does != Does.HEAVES && does != Does.FLEES) {
            k.sinks();
            k.halt();
            begins(Does.HEAVES, 120 * q, "is stranded and heaves itself towards deep sand");
            deep();
        }
        switch (does) {
            case NOTHING -> chooses();
            case ROAMS -> {
                if (rng.nextDouble() < dt / (n("flukeEvery", 240) * q)
                        && clock - lastFluke > 60 * q) {
                    lastFluke = clock;
                    k.flukes();
                }
                if (!k.hasGoal || t > until) {
                    k.halt();
                    begins(Does.STOPS, v(4, 8) * q, "stops under the sand");
                }
            }
            case STOPS -> {
                if (t < until || k.speed() > 0.2 * q && t < 40 * q) return;
                if (rng.nextDouble() < n("lies%", 0.5) && !ridden()) {
                    String no = k.surfaces();
                    if (no == null) {
                        begins(
                                Does.LIES,
                                v(n("liesFrom", 120), n("liesTo", 300)) * q,
                                "comes up and lies with its back out");
                        return;
                    }
                    now = "does not come up here: " + no;
                }
                chooses();
            }
            case LIES -> {
                if (k.lieNo != null && !k.lying() && t > 2) {
                    k.lieNo = null;
                    chooses();
                    return;
                }
                if (k.isHomed.getAsBoolean()) {
                    t = 0;
                    now = "lies still: somebody lives on its back";
                    return;
                }
                if (t > until) {
                    if (step == 0) {
                        step = 1;
                        t = until - n("warns", 8) * q;
                        k.sing();
                        now = "rumbles: it is about to go down";
                    } else {
                        k.sinks();
                        begins(Does.NOTHING, 0, "goes down under the sand");
                    }
                }
            }
            case BREACHES -> {
                if (!k.breaching() && t > 2) begins(Does.NOTHING, 0, "goes on after its breach");
            }
            case FLEES -> {
                if (t > until) {
                    k.sprint = false;
                    k.halt();
                    begins(Does.NOTHING, 0, "");
                } else if (!k.hasGoal && t < until - 10 * q) leaves(null);
            }
            case WARNS -> warns();
            case HEAVES -> {
                if (!k.stranded()) {
                    k.halt();
                    begins(Does.NOTHING, 0, "is in deep sand again");
                    return;
                }
                if (!k.hasGoal && (t > until || step++ < 3)) {
                    t = 0;
                    deep();
                }
            }
        }
    }

    private void warns() {
        TitanMind.Known a = mind.about;
        if (a == null || mind.want != TitanMind.Want.WARN) {
            begins(Does.NOTHING, 0, "");
            return;
        }
        mind.judge();
        if (mind.want != TitanMind.Want.WARN || mind.decided()) return;
        Vector3d c = k.centre(), at = a.at;
        double far = Math.hypot(at.x - c.x, at.z - c.z);
        if (k.hasGoal && t < 90 * q) {
            if (step == 1 && far < 0.6 * k.half() && t > 3 * q) {
                step = 2;
                mind.warned();
                now = "has passed " + a.name + " under the sand";
            }
            return;
        }
        side = -side;
        double way = far < 60 * s ? k.yaw() : Math.atan2(at.x - c.x, at.z - c.z),
                miss = TitanNatureConfig.warn(k.shape.kind, "miss", 9) * s,
                on = k.half() + 80 * s;
        double x = at.x + Math.sin(way) * on + Math.cos(way) * side * miss,
                z = at.z + Math.cos(way) * on - Math.sin(way) * side * miss;
        if (!k.roomy(x, z)) {
            way += side * 0.8;
            x = at.x + Math.sin(way) * on;
            z = at.z + Math.cos(way) * on;
        }
        k.sprint = false;
        k.go(x, Double.NaN, z, 6 * s, 0);
        t = 0;
        step = 1;
        now = "passes " + a.name + " under the sand";
    }

    private void deep() {
        Vector3d c = k.centre();
        for (int r = 1; r <= 6; r++)
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + r,
                        d = r * 60 * s,
                        x = c.x + Math.sin(a) * d,
                        z = c.z + Math.cos(a) * d;
                if (k.roomy(x, z)) {
                    k.go(x, Double.NaN, z, 10 * s, 0);
                    now =
                            "heaves itself towards deep sand at "
                                    + TitanEngine.formatVector(new Vector3d(x, 0, z));
                    return;
                }
            }
        k.halt();
        now = "is stranded: there is no deep sand anywhere near";
    }

    private void leaves(@Nullable Vector3d from) {
        double b =
                from == null ? k.yaw() : Math.atan2(k.centre().x - from.x, k.centre().z - from.z);
        for (int i = 0; i < 18; i++) {
            double c = b + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 9,
                    r = 350 * s,
                    x = k.centre().x + Math.sin(c) * r,
                    z = k.centre().z + Math.cos(c) * r;
            if (k.roomy(x, z)) {
                k.go(x, Double.NaN, z, 0, 0);
                k.sprint = true;
                return;
            }
        }
    }

    @Nullable
    private Vector3d place(double from, double to) {
        Vector3d best = null, at = k.centre(), home = around.home();
        double most = -1e9, off = home == null ? 0 : Math.hypot(at.x - home.x, at.z - home.z);
        boolean away = home != null && off > n("home", 600) * 0.95;
        for (int i = 0; i < 14; i++) {
            double
                    a =
                            (away ? Math.atan2(home.x - at.x, home.z - at.z) : k.yaw())
                                    + (rng.nextDouble() * 2 - 1) * (i < 8 ? 0.9 : Math.PI),
                    d = v(from, to) * s * (i < 10 ? 1 : 0.6),
                    x = at.x + Math.sin(a) * d,
                    z = at.z + Math.cos(a) * d;
            if (!k.roomy(x, z)
                    || away && Math.hypot(x - home.x, z - home.z) > off - 0.3 * d
                    || !around.may(x, z, n("home", 600) / s)) continue;
            double like =
                    rng.nextDouble()
                            + d / (to * s)
                            - 0.4 * Math.abs(KinematicRig.wrap(a - k.yaw()));
            if (like > most) {
                most = like;
                best = new Vector3d(x, 0, z);
            }
        }
        return best;
    }

    private void chooses() {
        double u = rng.nextDouble(),
                leap =
                        ridden() || clock - lastBreach < n("breachEvery", 900) * q
                                ? 0
                                : n("breach%", 0.08);
        if (u < leap && k.breaches() == null) {
            lastBreach = clock;
            begins(Does.BREACHES, 60 * q, "goes down to breach");
            return;
        }
        Vector3d p = place(200, 500);
        if (p == null) p = place(60, 200);
        if (p == null) {
            begins(Does.STOPS, v(30, 60) * q, "lies under the sand, it has no room to go anywhere");
            k.halt();
            return;
        }
        begins(Does.ROAMS, 400 * q, "travels under the sand to " + TitanEngine.formatVector(p));
        k.sprint = false;
        k.go(p.x, Double.NaN, p.z, 10 * s, 0);
    }
}
