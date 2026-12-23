package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.body.TurtleBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class TurtleLife extends TitanBehavior {
    private enum Does {
        NOTHING,
        SWIMS,
        FLOATS,
        DIVES,
        LOOKS,
        ASHORE,
        RESTS,
        BACK,
        FLEES,
        NOTICES,
        FIGHTS
    }

    private final TitanMind mind;
    private final TurtleBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    private Does does = Does.NOTHING;
    private double t, until, hurt, rested, puff, noBeach;
    private int step;
    private boolean newcomer = true;
    private double hush;
    private final java.util.Map<Object, Double> aboard = new java.util.HashMap<>(),
            greeted = new java.util.HashMap<>();
    @Nullable private Object who;

    public TurtleLife(TitanMind mind, TurtleBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 97 + 3);
        s = k.scale;
        q = Math.sqrt(s);
    }

    private double n(String key, double d) {
        return SwimmerBody.number("turtle", key, d);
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
        k.peers = k.rises = k.stirs = false;
    }

    private boolean ridden() {
        for (TitanMind.Known a : mind.known()) if (a.here() && a.felt) return true;
        return false;
    }

    @Override
    public void stop() {
        does = Does.NOTHING;
        now = "";
        k.rises = k.stirs = false;
    }

    @Nullable
    private TitanMind.Known known(@Nullable Object id) {
        for (TitanMind.Known a : mind.known()) if (a.id.equals(id)) return a;
        return null;
    }

    @Nullable
    private TitanMind.Known landed(double dt) {
        TitanMind.Known b = null;
        aboard.keySet().removeIf(i -> known(i) == null);
        for (TitanMind.Known a : mind.known()) {
            double was = aboard.getOrDefault(a.id, 0.0),
                    now = a.here() && a.felt ? was + dt : Math.max(0, was - 0.5 * dt);
            aboard.put(a.id, now);
            if (a.felt
                    && now > n("notices", 12)
                    && clock - greeted.getOrDefault(a.id, -1e9) > n("greets", 900)) b = a;
        }
        return b;
    }

    private double clock;

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        clock += dt;
        if (does != Does.FIGHTS) {
            begins(Does.FIGHTS, 1e9, "is angry");
            k.lies = false;
            k.halt();
            k.gaveUp = null;
            k.told = null;
        }
        hush = 30;
        k.quiet = true;
        k.under = false;
        k.hasLook = true;
        k.look.set(at).add(0, 1.4, 0);
        k.peers = !move.equals("snap");
        if (k.over(at) || k.lame()) {
            if (k.hasGoal) k.halt();
            now = k.over(at) ? "wants them off its back" : "cannot get away from them";
            return true;
        }
        double d = Math.hypot(at.x - k.centre().x, at.z - k.centre().z), near = k.half() + 9 * s;
        if (move.isEmpty()) {
            if (k.hasGoal && d < near + 20 * s) k.halt();
            now = "keeps its eyes on them";
            return true;
        }
        if (k.gaveUp != null) {
            k.gaveUp = null;
            return false;
        }
        if (d > near + 130 * s || !k.ashore() && Double.isNaN(k.water.surface(at.x, at.z, at.y)))
            return false;
        if (d < near) {
            if (k.hasGoal) k.halt();
        } else if (!k.hasGoal || Math.hypot(k.goal.x - at.x, k.goal.z - at.z) > 7 * s) {
            k.lands = k.ashore();
            k.go(at.x, Double.NaN, at.z, near - 2 * s, 0);
            k.sprint = true;
        }
        now = "turns on them";
        return true;
    }

    @Override
    public void tick(double dt) {
        t += dt;
        clock += dt;
        hurt -= dt;
        rested += dt;
        noBeach -= dt;
        hush -= dt;
        TitanMind.Known new0 = landed(dt);
        k.quiet = hush > 0;
        k.hasLook = false;
        if (!k.ready() || k.water == null) return;
        if ("wake".equals(k.told)) {
            k.told = null;
            who = null;
            notices("somebody");
        }
        if (k.told != null) {
            does = Does.NOTHING;
            k.obeys();
            now = "does what it was told";
            return;
        }
        if (does == Does.NOTHING && k.lands && k.hasGoal) return;
        if (k.gaveUp != null) {
            k.gaveUp = null;
            k.lands = false;
            if (does == Does.SWIMS || does == Does.ASHORE || does == Does.BACK) t = until = 0;
        }
        if (mind.want.calm() && !mind.ordered()) mind.done(mind.want);
        TitanMind.Known a = mind.about;
        if (k.lame()) {
            mind.timid = 0.1;
            mind.set(TitanMind.Feeling.AFRAID, 0);
            k.under = k.lands = false;
            if (k.hasGoal) k.halt();
            now = k.ashore() ? "lies stranded on its belly" : "drifts, it has nothing to swim with";
            return;
        }
        if (does == Does.FIGHTS) {
            k.halt();
            k.lands = false;
            if (k.ashore()) {
                begins(Does.RESTS, v(10, 20) * q, "calms down");
            } else begins(Does.FLOATS, v(15, 30) * q, "calms down");
        }
        boolean afraid = mind.want == TitanMind.Want.FLEE;
        if (afraid && does != Does.FLEES && does != Does.BACK) {
            k.lies = false;
            hush = 60;
            if (k.ashore()) back("has had enough of this beach");
            else {
                k.lands = false;
                k.halt();
                begins(Does.FLEES, v(28, 45) * q, "blows out its breath to dive away");
                puff = 0;
            }
        } else if (mind.unhurt() < 1.2 && hurt <= 0 && does != Does.FLEES && does != Does.BACK) {
            hurt = 12 * q;
            hush = 45;
            who = null;
            double last = 99;
            for (TitanMind.Known b : mind.known())
                if (b.hurt > -50 && mind.since(b.hurt) < last) {
                    last = mind.since(b.hurt);
                    who = b.id;
                }
            if (!k.ashore() && does != Does.DIVES) {
                k.halt();
                k.lands = false;
                begins(Does.LOOKS, v(7, 11) * q, "looks who has hurt it");
                rested = 0;
            }
        }
        if (new0 != null
                && mind.want != TitanMind.Want.HURT
                && mind.want != TitanMind.Want.OFF
                && mind.unhurt() > 20
                && (does == Does.SWIMS
                        || does == Does.FLOATS
                        || does == Does.LOOKS
                        || does == Does.NOTHING)
                && k.afloat()) {
            who = new0.id;
            notices(new0.name);
        }
        switch (does) {
            case NOTHING -> chooses();
            case SWIMS -> {
                if (!k.hasGoal || t > until) {
                    k.halt();
                    chooses();
                } else glances(a);
            }
            case FLOATS -> {
                if (t > until) chooses();
                else glances(a);
            }
            case LOOKS -> {
                TitanMind.Known b = known(who);
                if (b != null && b.here()) a = b;
                if (a == null || !a.here() || t > until) {
                    who = null;
                    begins(Does.FLOATS, v(8, 16) * q, "lies like an island");
                    rested = 0;
                    return;
                }
                k.peers = true;
                k.hasLook = true;
                k.look.set(a.at).add(0, 1.4, 0);
                now = "looks at " + a.name;
            }
            case NOTICES -> {
                TitanMind.Known b = known(who);
                hush = 20;
                k.quiet = true;
                String name = b == null ? "whoever is there" : b.name;
                if (step == 0) {
                    if (t > 3.5 * q) {
                        step = 1;
                        t = 0;
                        k.stirs = true;
                        now = "shivers, its sand trickles";
                    }
                } else if (step == 1) {
                    if (t > 4.5 * q) {
                        step = 2;
                        t = 0;
                        k.rises = true;
                        now = "rises, the water runs off its rim";
                    }
                } else if (step == 2) {
                    if (t > 2.5 * q) k.stirs = false;
                    if (t > 5 * q) {
                        step = 3;
                        t = 0;
                        until = v(11, 17) * q;
                        now = "lifts its head out of the sea and looks at " + name;
                    }
                } else {
                    k.peers = true;
                    Vector3d at = b != null && b.here() ? b.at : k.caller;
                    if (at != null) {
                        k.hasLook = true;
                        k.look.set(at).add(0, 1.4, 0);
                    }
                    if (t > until || b != null && !b.here() && t > 4 * q) {
                        k.caller = null;
                        rested = 0;
                        begins(
                                Does.FLOATS,
                                v(20, 45) * q,
                                "settles again and lies there with them on it");
                    }
                }
            }
            case FIGHTS -> {}
            case DIVES -> {
                if (step == 0) {
                    if ((puff -= dt) <= 0) {
                        puff = 0.5;
                        k.shows.at("bubbles", k.face(), 1.5 * q);
                    }
                    if (t > (ridden() ? Math.max(5 * q, n("warns", 6.2)) : 1.5 * q)) {
                        step = 1;
                        k.under = true;
                        t = 0;
                        now = "goes down";
                    }
                } else if (step == 1) {
                    if (!k.down() && t < 40 * q) return;
                    step = 2;
                    t = 0;
                    until = v(n("underFrom", 12), n("underTo", 35)) * q;
                    now = "swims along under water";
                    Vector3d p = place(50, 120);
                    if (p != null) k.go(p.x, Double.NaN, p.z, 6 * s, 0);
                } else if (t > until && k.roomy(k.centre().x, k.centre().z) || t > until + 60 * q) {
                    k.under = false;
                    k.halt();
                    begins(Does.FLOATS, v(15, 40) * q, "comes up and lies there");
                }
            }
            case FLEES -> {
                if (step == 0) {
                    if ((puff -= dt) <= 0) {
                        puff = 0.5;
                        k.shows.at("bubbles", k.face(), 1.6 * q);
                    }
                    k.stirs = true;
                    if (t < (ridden() ? n("warns", 6.2) : 0.4)) return;
                    step = 1;
                    k.stirs = false;
                    k.under = true;
                    now = "dives away";
                    leaves(a);
                }
                if (t > until) {
                    k.sprint = false;
                    k.under = false;
                    if (t > until + 10 * q) {
                        k.halt();
                        begins(Does.FLOATS, v(10, 25) * q, "lies there again");
                    }
                } else if (!k.hasGoal && t < until - 10 * q) leaves(a);
            }
            case ASHORE -> {
                if (step == 0) {
                    if (!k.scouts(n("scouts", 300))) return;
                    if (k.beach == null) {
                        noBeach = 400;
                        does = Does.NOTHING;
                        return;
                    }
                    step = 1;
                    until = 400 * q;
                    t = 0;
                    k.lands = true;
                    k.go(k.beach[0], Double.NaN, k.beach[1], 0, 0);
                    now = String.format("swims to the beach at %.0f %.0f", k.beach[0], k.beach[1]);
                } else if (!k.hasGoal || t > until) {
                    k.halt();
                    if (k.ashore()) {
                        begins(
                                Does.RESTS,
                                v(n("basksFrom", 40), n("basksTo", 100)) * q,
                                "rests on the beach");
                        k.lies = true;
                    } else does = Does.NOTHING;
                } else if (k.ashore()) now = "walks up the beach";
            }
            case RESTS -> {
                if (a != null && a.here() && a.far < 90 * s) {
                    k.hasLook = true;
                    k.look.set(a.at).add(0, 1.4, 0);
                }
                if (t > until) back("goes back to the water");
            }
            case BACK -> {
                if (!k.ashore()) {
                    if (t > 8 * q && !k.hasGoal || t > until) {
                        k.lands = false;
                        does = Does.NOTHING;
                    }
                } else if (!k.hasGoal && t > 3 * q) {
                    if (++tries > 3) {
                        tries = 0;
                        k.lies = true;
                        begins(Does.RESTS, v(30, 60) * q, "finds no way back and rests");
                    } else back("looks for a way back to the water");
                }
            }
        }
    }

    private void notices(String name) {
        for (TitanMind.Known b : mind.known()) if (b.felt) greeted.put(b.id, clock);
        k.halt();
        k.lands = k.under = false;
        newcomer = false;
        begins(Does.NOTICES, 99, "goes quiet: it has noticed " + name);
    }

    private int tries;

    private void back(String words) {
        begins(Does.BACK, 400 * q, words);
        k.lies = false;
        double[] o = k.out();
        if (o != null) {
            k.lands = true;
            k.go(o[0], Double.NaN, o[1], 0, 0);
        }
    }

    private void leaves(@Nullable TitanMind.Known a) {
        double b =
                a == null || a.felt
                        ? k.yaw()
                        : Math.atan2(k.centre().x - a.at.x, k.centre().z - a.at.z);
        for (int i = 0; i < 18; i++) {
            double c = b + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 9,
                    r = 130 * s,
                    x = k.centre().x + Math.sin(c) * r,
                    z = k.centre().z + Math.cos(c) * r;
            if (k.roomy(x, z)) {
                k.go(x, Double.NaN, z, 0, 0);
                k.sprint = true;
                return;
            }
        }
    }

    private void glances(@Nullable TitanMind.Known a) {
        if (a == null
                || !a.here()
                || a.felt
                || rested < 50 * q
                || a.far > k.half() + 70 * s
                || mind.ordered()) return;
        if (rng.nextDouble() < 0.02) {
            who = a.id;
            k.halt();
            begins(Does.LOOKS, v(6, 12) * q, "looks at " + a.name);
            rested = 0;
        }
    }

    @Nullable
    private Vector3d place(double from, double to) {
        Vector3d best = null, at = k.centre(), home = around.home();
        double most = -1e9, off = home == null ? 0 : Math.hypot(at.x - home.x, at.z - home.z);
        boolean away = home != null && off > n("home", 260) * 0.95;
        for (int i = 0; i < 14; i++) {
            double
                    a =
                            (away ? Math.atan2(home.x - at.x, home.z - at.z) : k.yaw())
                                    + (rng.nextDouble() * 2 - 1) * (i < 8 ? 1.1 : Math.PI),
                    d = v(from, to) * s * (i < 10 ? 1 : 0.6),
                    x = k.centre().x + Math.sin(a) * d,
                    z = k.centre().z + Math.cos(a) * d;
            if (!k.roomy(x, z)
                    || away && Math.hypot(x - home.x, z - home.z) > off - 0.3 * d
                    || !around.may(x, z, n("home", 260) / s)) continue;
            double like =
                    rng.nextDouble()
                            + d / (to * s)
                            - 0.35 * Math.abs(KinematicRig.wrap(a - k.yaw()))
                            + 0.02 * Math.min(40, k.depth(x, z));
            if (like > most) {
                most = like;
                best = new Vector3d(x, 0, z);
            }
        }
        return best;
    }

    private void chooses() {
        k.lands = false;
        if (k.ashore()) {
            begins(Does.RESTS, v(15, 40) * q, "rests");
            k.lies = true;
            return;
        }
        k.under = false;
        if (newcomer) {
            newcomer = false;
            begins(Does.FLOATS, v(n("newFrom", 180), n("newTo", 300)), "lies like an island");
            k.halt();
            return;
        }
        double u = rng.nextDouble(),
                dive = n("dives%", 0.14) * (ridden() ? 0.35 : 1),
                shore = noBeach > 0 ? 0 : n("ashore%", 0.1);
        if (does != Does.NOTHING && u < dive) {
            begins(Does.DIVES, 0, "blows out its breath");
            k.halt();
            puff = 0;
            return;
        }
        if (does != Does.NOTHING && u < dive + shore) {
            begins(Does.ASHORE, 60, "looks for a beach");
            k.halt();
            return;
        }
        if (does != Does.FLOATS && u > 0.62) {
            begins(
                    Does.FLOATS,
                    v(n("floatsFrom", 25), n("floatsTo", 70)) * q,
                    "lies like an island");
            k.halt();
            return;
        }
        Vector3d p = place(60, 170);
        if (p == null) p = place(20, 60);
        if (p == null) {
            begins(Does.FLOATS, v(20, 40) * q, "lies like an island, it has no room to swim");
            k.halt();
            return;
        }
        begins(Does.SWIMS, 260 * q, "swims slowly to " + TitanEngine.formatVector(p));
        k.sprint = false;
        k.go(p.x, Double.NaN, p.z, 6 * s, 0);
    }
}
