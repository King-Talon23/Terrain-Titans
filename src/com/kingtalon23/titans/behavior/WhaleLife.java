package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.body.WhaleBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class WhaleLife extends TitanBehavior {
    private enum Does {
        NOTHING,
        SWIMS,
        FLOATS,
        DIVES,
        BREACHES,
        FLEES
    }

    private final TitanMind mind;
    private final WhaleBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    private Does does = Does.NOTHING;
    private double t, until, lastBreach = -1e9, clock;
    private int step;
    private boolean newcomer = true;

    public WhaleLife(TitanMind mind, WhaleBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 89 + 5);
        s = k.scale;
        q = Math.sqrt(s);
    }

    private double n(String key, double d) {
        return SwimmerBody.number("whale", key, d);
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

    private boolean near() {
        for (TitanMind.Known a : mind.known())
            if (a.here() && (a.felt || a.far < k.half() + 60 * s)) return true;
        return false;
    }

    @Override
    public void stop() {
        does = Does.NOTHING;
        now = "";
    }

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        if (does != Does.FLEES) {
            begins(Does.FLEES, v(40, 70) * q, "swims away from whoever hurts it");
            k.halt();
            leaves(at);
        }
        return true;
    }

    @Override
    public void tick(double dt) {
        t += dt;
        clock += dt;
        k.quiet = mind.unhurt() < 30;
        if (!k.ready() || (!k.airs && k.water == null)) return;
        if (k.told != null) {
            if (k.told.equals("breach") && !k.breaching() || k.told.equals("dive") && !k.under)
                k.told = null;
            does = Does.NOTHING;
            now = "does what it was told";
            return;
        }
        if (k.gaveUp != null) {
            k.gaveUp = null;
            if (does == Does.SWIMS) t = until = 0;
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
            k.halt();
            begins(Does.FLEES, v(40, 70) * q, "has had enough and swims away");
            leaves(from);
        }
        switch (does) {
            case NOTHING -> chooses();
            case SWIMS -> {
                if (!k.hasGoal || t > until) {
                    k.halt();
                    chooses();
                }
            }
            case FLOATS -> {
                if (t > until) chooses();
            }
            case DIVES -> {
                if (k.isHomed.getAsBoolean()) {
                    k.under = false;
                    begins(Does.FLOATS, v(20, 40) * q, "stays up: somebody lives on its back");
                    return;
                }
                if (step == 0) {
                    if (t > (ridden() ? n("warns", 8) : 2) * q) {
                        step = 1;
                        t = 0;
                        k.flukes();
                        now = "lifts its fluke and goes down";
                    }
                } else if (step == 1) {
                    if (t > 2 * q) k.under = true;
                    if (!k.down() && t < 50 * q) return;
                    step = 2;
                    t = 0;
                    until = v(n("underFrom", 20), n("underTo", 60)) * q;
                    now = "swims along under water";
                    Vector3d p = place(150, 400);
                    if (p != null) k.go(p.x, Double.NaN, p.z, 10 * s, 0);
                } else if (t > until && k.roomy(k.centre().x, k.centre().z) || t > until + 60 * q) {
                    k.under = false;
                    k.halt();
                    k.blow();
                    begins(Does.FLOATS, v(20, 50) * q, "comes up and blows");
                }
            }
            case BREACHES -> {
                if (!k.breaching() && t > 2)
                    begins(Does.FLOATS, v(30, 60) * q, "lies there after its breach");
            }
            case FLEES -> {
                if (t > until) {
                    k.sprint = false;
                    k.halt();
                    begins(Does.FLOATS, v(20, 40) * q, "lies there again");
                } else if (!k.hasGoal && t < until - 10 * q) leaves(null);
            }
        }
    }

    private void leaves(@Nullable Vector3d from) {
        double b =
                from == null || ridden()
                        ? k.yaw()
                        : Math.atan2(k.centre().x - from.x, k.centre().z - from.z);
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
                            - 0.4 * Math.abs(KinematicRig.wrap(a - k.yaw()))
                            + 0.01 * Math.min(60, k.depth(x, z));
            if (like > most) {
                most = like;
                best = new Vector3d(x, 0, z);
            }
        }
        return best;
    }

    private void chooses() {
        k.under = false;
        if (newcomer) {
            newcomer = false;
            if (!k.airs) {
                begins(Does.FLOATS, v(n("newFrom", 180), n("newTo", 300)), "lies like an island");
                k.halt();
                return;
            }
        }
        boolean lives = k.isHomed.getAsBoolean();
        double u = rng.nextDouble(),
                dive = lives || k.airs ? 0 : n("dives%", 0.16) * (ridden() ? 0.35 : 1),
                leap =
                        lives || k.airs || near() || clock - lastBreach < n("breachEvery", 900) * q
                                ? 0
                                : n("breach%", 0.08);
        if (u < leap && k.breaches() == null) {
            lastBreach = clock;
            begins(Does.BREACHES, 60 * q, "goes down to breach");
            return;
        }
        if (does != Does.NOTHING && u < leap + dive) {
            begins(Does.DIVES, 0, "blows out its breath before it dives");
            k.halt();
            k.blow();
            return;
        }
        if (u < leap + dive + n("sings%", 0.12)) k.sing();
        if (!k.airs && does != Does.FLOATS && u > 0.6) {
            begins(
                    Does.FLOATS,
                    v(n("floatsFrom", 40), n("floatsTo", 120)) * q,
                    "lies like an island");
            k.halt();
            return;
        }
        Vector3d p = place(200, 500);
        if (p == null) p = place(60, 200);
        if (p == null) {
            begins(Does.FLOATS, v(30, 60) * q, "lies like an island, it has no room to swim");
            k.halt();
            return;
        }
        begins(Does.SWIMS, 400 * q, "swims slowly to " + TitanEngine.formatVector(p));
        k.sprint = false;
        k.go(p.x, Double.NaN, p.z, 10 * s, 0);
    }
}
