package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.CrawlerBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;
import java.util.function.Predicate;

import javax.annotation.Nullable;

public final class SpiderLife extends TitanBehavior {
    private final TitanMind mind;
    private final CrawlerBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    @Nullable private TitanMind.Want doing;
    private int step, tries;
    private double t, until, stared, calmed, clock;
    @Nullable private Vector3d nest;
    @Nullable private Vector3d after;
    private String way = "-";
    private double huntAt, wentAt = -99, under = -99;
    private boolean backs;

    public SpiderLife(TitanMind mind, CrawlerBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 131 + 11);
        s = k.scale;
        q = Math.sqrt(s);
    }

    @Override
    @Nullable
    public double[] own() {
        return nest == null ? null : new double[] {nest.x, nest.y, nest.z, 9};
    }

    @Override
    public void owns(double[] p) {
        nest = new Vector3d(p[0], p[1], p[2]);
    }

    @Override
    public void stop() {
        way = "-";
        lurks = false;
        if (doing == null) return;
        doing = null;
        k.calm();
        k.creeps = k.freezes = false;
        now = "";
    }

    private double v(double a, double b) {
        return KinematicRig.lerp(a, b, rng.nextDouble());
    }

    private void next(double seconds) {
        step++;
        t = 0;
        until = seconds;
    }

    private void done() {
        mind.done(doing);
        doing = null;
    }

    private boolean hangs() {
        return k.side().equals("roof");
    }

    private void goes(Vector3d p, boolean fast, boolean creeps) {
        k.calm();
        k.go(p.x, p.y, p.z, 0, 0);
        k.sprint = fast;
        k.creeps = creeps;
    }

    private boolean off(double far, double high, boolean fast, Predicate<Vector3d> ok) {
        Vector3d p = k.somewhere(rng, far, high, ok);
        if (p == null) return false;
        goes(p, fast, false);
        now = (fast ? "runs to " : "goes to ") + TitanEngine.formatVector(p);
        return true;
    }

    private boolean near(Vector3d p, double far) {
        Vector3d h = around.home();
        return h == null || Math.hypot(p.x - h.x, p.z - h.z) < far * s + 10;
    }

    private boolean hidden(Vector3d p, Vector3d from) {
        Vector3d a = new Vector3d(p);
        double d = a.distance(k.centre());
        if (d > 2) a.lerp(k.centre(), Math.min(0.5, 2.5 / d));
        return k.between(a, new Vector3d(from).add(0, 1.5, 0));
    }

    @Nullable
    private Vector3d shelter(Vector3d from, double far, double least) {
        Vector3d best = null;
        double worth = -1e9;
        for (int i = 0; i < 5; i++) {
            Vector3d p = k.somewhere(rng, far, 1, x -> near(x, 75) && x.distance(from) > least * s);
            if (p == null) continue;
            double w =
                    0.6 * Math.min(60 * s, p.distance(from))
                            + 0.8 * (p.y - from.y)
                            + (hidden(p, from) ? 35 * s : 0);
            if (w > worth) {
                worth = w;
                best = p;
            }
        }
        return best;
    }

    private void watches(TitanMind.Known a) {
        k.hasLook = true;
        k.look.set(a.at).add(0, 1.4, 0);
    }

    private boolean frozen(double dt) {
        boolean seen = around.watched(k.centre());
        if (seen) {
            stared += dt;
            calmed = v(0.5, 1.3) * q;
        } else if ((calmed -= dt) < 0) stared = Math.max(0, stared - dt);
        k.freezes =
                (seen || calmed > 0)
                        && stared < KinematicRig.lerp(6, 14, mind.temper.patient()) * q;
        return k.freezes;
    }

    @Override
    public void tick(double dt) {
        TitanMind.Known a = mind.about;
        clock += dt;
        way = "-";
        if (doing != mind.want) {
            doing = mind.want;
            step = 0;
            t = 0;
            until = 0;
            tries = 0;
            stared = 0;
            after = null;
            k.halt();
            k.calm();
            k.faceWithin = 30;
            now = doing.word;
        }
        t += dt;
        k.hasLook = k.freezes = false;
        lurks =
                hangs()
                        && mind.temper.bold() > 0.2
                        && mind.get(TitanMind.Feeling.AFRAID) < 0.45
                        && doing != TitanMind.Want.FLEE
                        && doing != TitanMind.Want.OFF;
        if (k.lying()) {
            if (a != null) {
                watches(a);
                now = "drags itself away from " + a.name;
            }
            if (t > 6 * q) done();
            return;
        }
        switch (doing) {
            case WANDER -> {
                if (step == 0) {
                    if (off(45, 0.4, rng.nextDouble() < 0.25, p -> near(p, 60))
                            || off(45, 0, false, p -> true)) {
                        k.creeps = !k.sprint && rng.nextDouble() < 0.5;
                        next(40 * q);
                    } else if (++tries > 3) done();
                } else if (step == 1) {
                    if (!k.hasGoal || t > until) {
                        k.halt();
                        k.listens(6 * q);
                        next(v(2.5, 7) * q);
                        now = "stands and feels about";
                    }
                } else if (t > until) {
                    if (++tries >= 2 + rng.nextInt(3)) done();
                    else step = 0;
                }
            }
            case REST, FUSS -> {
                if (step == 0) {
                    if (doing == TitanMind.Want.FUSS) {
                        next(0);
                        return;
                    }
                    if (nest != null && k.centre().distance(nest) < 16 * s && hangs()) {
                        next(0);
                        return;
                    }
                    if (nest != null && tries++ < 1 && k.legs() >= 6) {
                        goes(nest, false, false);
                        now = "goes back to its place at " + TitanEngine.formatVector(nest);
                        next(60 * q);
                    } else if (tries++ < 4
                            && off(60, 1.6, false, p -> near(p, 60) && p.y > k.centre().y))
                        next(45 * q);
                    else next(0);
                } else if (step == 1) {
                    if (k.hasGoal && t < until) return;
                    k.halt();
                    if (doing == TitanMind.Want.REST && !hangs() && tries < 4) {
                        nest = null;
                        step = 0;
                        t = 0;
                        return;
                    }
                    if (hangs() && nest == null && doing == TitanMind.Want.REST) {
                        nest = k.over(new Vector3d(k.centre()).sub(0, 30 * s, 0));
                        if (nest == null) nest = new Vector3d(k.centre()).add(0, k.high(), 0);
                    }
                    k.rests = true;
                    now = hangs() ? "hangs still" : "sits still";
                    next(
                            doing == TitanMind.Want.FUSS
                                    ? v(4, 8) * q
                                    : v(
                                                    TitanMind.n("rest", "from", 14),
                                                    TitanMind.n("rest", "to", 36))
                                            * 3
                                            * q);
                } else if (t > until) {
                    k.rests = false;
                    done();
                }
            }
            case LOOK -> {
                if (a == null) {
                    done();
                    return;
                }
                if (frozen(dt)) {
                    now = "keeps quite still, " + a.name + " looks at it";
                    return;
                }
                if (stared > 5 * q && mind.temper.bold() < 0.6) {
                    if (!k.hasGoal && k.still()) {
                        Vector3d p = shelter(a.at, 60, 20);
                        if (p != null) {
                            goes(p, true, false);
                            after = null;
                            now = "slips away where " + a.name + " cannot see it";
                        }
                    }
                    if (k.hasGoal) return;
                }
                if (k.hasGoal && after != null && after.distance(a.at) < 9 * s + 3 && t < until)
                    return;
                if (k.hasGoal && after == null) return;
                if (after != null && after.distance(a.at) < 9 * s + 3 && t < until) {
                    watches(a);
                    now = (hangs() ? "hangs over " : "watches ") + a.name;
                    return;
                }
                Vector3d p = mind.temper.bold() < 0.25 ? null : k.over(a.at);
                if (p != null && !near(p, 80)) p = null;
                if (p == null)
                    p =
                            k.somewhere(
                                    rng,
                                    45,
                                    1,
                                    x ->
                                            near(x, 75)
                                                    && x.distance(a.at) > 16 * s
                                                    && x.distance(a.at) < 45 * s
                                                    && x.y > a.at.y + 6 * s);
                after = new Vector3d(a.at);
                t = 0;
                until = v(7, 13) * q;
                if (p == null) {
                    watches(a);
                    now = "watches " + a.name;
                    return;
                }
                goes(p, false, true);
                now = "creeps after " + a.name + " along the " + k.side();
            }
            case SEARCH -> {
                if (step == 0) {
                    Vector3d p = mind.spot(tries++);
                    if (p == null || !near(p, 95)) {
                        done();
                        return;
                    }
                    after = new Vector3d(p);
                    k.halt();
                    k.calm();
                    k.listens(4 * q);
                    next(v(1.2, 2.6) * q);
                    now = "listens to something at " + TitanEngine.formatVector(p);
                } else if (step == 1) {
                    k.hasLook = true;
                    k.look.set(after).add(0, 1, 0);
                    if (t < until) return;
                    Vector3d p = k.over(after), to = after;
                    if (p == null)
                        p = k.somewhere(rng, 45, 0.8, x -> near(x, 80) && x.distance(to) < 35 * s);
                    if (p == null) p = after;
                    goes(p, false, true);
                    next(25 * q);
                    now =
                            "creeps to where it felt something, at "
                                    + TitanEngine.formatVector(after);
                } else if (step == 2) {
                    if (frozen(dt)) {
                        until += dt;
                        return;
                    }
                    if (!k.hasGoal || t > until) {
                        k.halt();
                        k.listens(5 * q);
                        next(v(3, 6) * q);
                        now = "feels about for what it heard";
                    }
                } else if (t > until) {
                    step = 0;
                    t = 0;
                }
            }
            case WARN -> {
                if (a == null) {
                    done();
                    return;
                }
                mind.judge();
                if (mind.want != TitanMind.Want.WARN || mind.decided()) return;
                if (mind.temper.bold() < 0.35 && tries == 0) {
                    if (step == 0) {
                        Vector3d p = shelter(a.at, 60, 25);
                        if (p == null) {
                            tries = 1;
                            return;
                        }
                        goes(p, true, false);
                        now = "draws back from " + a.name;
                        next(8 * q);
                        mind.warned();
                    } else if (!k.hasGoal || t > until) {
                        tries = 1;
                        step = 0;
                        t = 0;
                        k.halt();
                    }
                    return;
                }
                watches(a);
                if (step == 0) {
                    k.rears = false;
                    now = "turns to " + a.name;
                    if (t > 0.9 * q) next(v(2, 3.4) * q);
                } else if (step == 1) {
                    if (!k.rears && t < until) {
                        k.threatens(until);
                        k.shows.at("hiss", k.face(), q);
                        now = "rises against " + a.name;
                    }
                    if (t > until) {
                        mind.warned();
                        k.rears = false;
                        next(v(1, 2) * q);
                    }
                } else if (t > until) {
                    step = 0;
                    t = 0;
                }
            }
            case OFF, HURT -> {
                if (step == 0) {
                    if (!hangs() && off(60, 2, true, p -> p.y > k.centre().y + 5 * s)
                            || off(50, 1, true, p -> true)) {
                        now = "runs up the rock, somebody is on it";
                        next(10 * q);
                    } else if (t > 2) {
                        k.hasLook = a != null;
                        if (a != null) k.look.set(a.at);
                    }
                } else if (!k.hasGoal || t > until) {
                    step = 0;
                    t = 0;
                }
            }
            case FLEE -> {
                if (a == null) {
                    done();
                    return;
                }
                if (step == 0) {
                    Vector3d p = shelter(a.at, 70, 30);
                    if (p == null) {
                        watches(a);
                        if (t > 2) done();
                        return;
                    }
                    goes(p, true, false);
                    next(12 * q);
                    now = "gets away from " + a.name;
                } else if (step == 1) {
                    if (!k.hasGoal || t > until) {
                        k.halt();
                        next(v(4, 9) * q);
                    }
                } else {
                    boolean gone = hidden(k.centre(), a.at);
                    if (gone) k.rests = true;
                    else watches(a);
                    now =
                            gone
                                    ? "sits in the dark where " + a.name + " cannot see it"
                                    : "keeps still and watches " + a.name;
                    if (t > until || !gone && a.at.distance(k.centre()) < 25 * s) {
                        k.rests = false;
                        step = 0;
                        t = 0;
                    }
                }
            }
        }
    }

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        clock += dt;
        doing = null;
        lurks = false;
        boolean fresh = !way.equals(move);
        if (fresh) {
            way = move;
            huntAt = clock;
            wentAt = -99;
            backs = false;
            after = null;
            k.halt();
            k.calm();
        }
        k.creeps = k.freezes = false;
        k.hasLook = false;
        k.faceWithin = 24;
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at);
        double d = feet.distance(k.centre());
        if (!near(at, 120)) {
            if (clock - wentAt > 8 * q) {
                wentAt = clock;
                Vector3d p = nest != null ? nest : around.home();
                if (p != null) goes(p, false, false);
                now = "goes back into its cave";
            }
            return move.isEmpty();
        }
        if (k.lying()) {
            if (d > 14 * s && !move.equals("web")) {
                k.go(at.x, at.y, at.z, 10 * s, 0);
            } else {
                k.halt();
                look(at);
            }
            now = "drags itself on";
            return true;
        }
        if (!move.isEmpty() && k.noWay > huntAt) return false;
        if (!k.hasGoal
                && clock - wentAt > 3 * q
                && clock - huntAt > 3 * q
                && (move.equals("bite") || move.equals("stab"))) return false;
        switch (move) {
            case "bite", "stab" -> {
                Vector3d in = k.frame(feet);
                if (Math.hypot(in.x, in.z) < 6.5 * s && Math.abs(in.y) < 14 * s) under = clock;
                if (clock - under < 2.5 * q && d < 13 * s) {
                    if (!k.hasGoal && clock - wentAt > 0.8 * q) {
                        Vector3d p =
                                k.somewhere(
                                        rng, 24, 0.6, x -> near(x, 110) && x.distance(at) > 14 * s);
                        if (p != null) go(p, true);
                    }
                    if (k.hasGoal) {
                        now = "gets off them to turn on them";
                        return true;
                    }
                }
                if (d < (move.equals("bite") ? 15 : 24) * s) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    now = "turns on them";
                } else {
                    k.sprint = true;
                    if (moved(at, 4) || !k.hasGoal && clock - wentAt > 1) go(at, true);
                    now = "comes for them along the " + k.side();
                }
            }
            case "pounce", "web" -> {
                double close = (move.equals("web") ? 14 : 20) * s,
                        far = (move.equals("web") ? 55 : 55) * s;
                boolean clear =
                        !k.between(new Vector3d(k.centre()), new Vector3d(at).add(0, 1.4, 0));
                if (d > close && d < far && clear) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    now = "takes aim";
                } else if (!k.hasGoal && clock - wentAt > 1.5 * q || clock - wentAt > 7 * q) {
                    Vector3d p =
                            k.somewhere(
                                    rng,
                                    55,
                                    0.6,
                                    x ->
                                            near(x, 90)
                                                    && x.distance(at) > close + 4 * s
                                                    && x.distance(at) < far - 6 * s
                                                    && !hidden(x, at));
                    if (p == null && clear) return false;
                    go(p == null ? at : p, true);
                    now =
                            "looks for a place to "
                                    + (move.equals("web") ? "spin from" : "leap from");
                }
            }
            case "drop" -> {
                if (moved(at, 5) || !k.hasGoal && clock - wentAt > 1.5 * q) {
                    Vector3d p = k.over(new Vector3d(moves).mul(Math.min(2, d / (14 * q))).add(at));
                    if (p == null) return false;
                    go(p, true);
                    after.set(at);
                }
                now = "climbs over them";
            }
            case "shed" -> {
                if (!k.side().equals("floor")
                        && Math.hypot(at.x - k.centre().x, at.z - k.centre().z) < 50 * s) {
                    if (clock - huntAt > 6 * q) return false;
                    if (k.hasGoal) k.halt();
                    look(at);
                    now = "holds on to the rock";
                } else if (!k.hasGoal && clock - wentAt > 1.5 * q) {
                    Vector3d p =
                            k.somewhere(
                                    rng,
                                    55,
                                    2,
                                    x ->
                                            near(x, 90)
                                                    && x.y > at.y + 12 * s
                                                    && Math.hypot(x.x - at.x, x.z - at.z) < 45 * s);
                    if (p == null) return false;
                    go(p, true);
                    now = "climbs the rock";
                }
            }
            case "shake" -> {
                return true;
            }
            default -> {
                if (!k.hasGoal && clock - wentAt > 2 * q) {
                    if (backs && hidden(k.centre(), at) && clock - wentAt < 8 * q) {
                        now = "waits in the dark";
                        look(at);
                        return true;
                    }
                    Vector3d p = shelter(at, 45, 18);
                    if (p == null) {
                        look(at);
                        now = "keeps its front to them";
                        return true;
                    }
                    backs = true;
                    go(p, true);
                    now = "draws back over the " + k.side();
                } else if (!k.hasGoal) look(at);
            }
        }
        return true;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }

    private boolean moved(Vector3d at, double far) {
        return after == null || after.distance(at) > far * s + 2;
    }

    private void go(Vector3d p, boolean fast) {
        wentAt = clock;
        after = new Vector3d(p);
        goes(p, fast, false);
    }
}
