package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class SeaLife extends TitanBehavior {
    private final TitanMind mind;
    private final SwimmerBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    @Nullable private TitanMind.Want doing;
    @Nullable private Object with;
    private int step, legs, round = 1, spot;
    private double t, until, deep, dash, peace;
    private boolean low;
    private final Vector3d goal = new Vector3d();

    public SeaLife(TitanMind mind, SwimmerBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 151 + 11);
        s = k.scale;
        q = Math.sqrt(s);
    }

    private double n(String key, double d) {
        return SwimmerBody.number(k.shape.kind.id(), key, d);
    }

    private double v(double from, double to) {
        return KinematicRig.lerp(from, to, rng.nextDouble());
    }

    private void next(double seconds) {
        step++;
        t = 0;
        until = seconds;
    }

    private double far(Vector3d to) {
        return Math.hypot(to.x - k.centre().x, to.z - k.centre().z);
    }

    private double still, keeps;
    private final java.util.List<double[]> bad = new java.util.ArrayList<>();
    private double clock;

    @Override
    public void stop() {
        doing = null;
        still = 0;
        with = null;
        now = "";
        up();
        k.drifts = false;
    }

    private void up() {
        k.bury = k.showy = false;
        k.threat = 0;
    }

    private void swim(Vector3d to, double y, boolean fast) {
        goal.set(to.x, y, to.z);
        k.drifts = true;
        k.go(to.x, y, to.z, 0, 0);
        k.sprint = fast;
        until = 8 * q + far(to) / (fast ? 5 : 2.5) / q;
        t = 0;
    }

    private boolean there(double within) {
        return !k.hasGoal || t > until || far(goal) < within * s + 0.6 * k.speed();
    }

    @Nullable
    private Vector3d place(double from, double to, double wide, double high, boolean bed) {
        Vector3d best = null;
        double most = -1e9, c = k.centre().x, e = k.centre().z;
        for (int i = 0; i < 18; i++) {
            double shorter = i < 9 ? 1 : 0.55,
                    a = k.yaw() + (rng.nextDouble() * 2 - 1) * (i < 9 ? wide : Math.PI),
                    d = v(from, to) * s * shorter,
                    x = c + Math.sin(a) * d,
                    z = e + Math.cos(a) * d;
            double f = k.bottom(x, z);
            if (f >= TerrainChart.WALL || !around.may(x, z, n("home", 250) / s)) continue;
            boolean no = false;
            for (double[] b : bad) no |= Math.hypot(b[0] - x, b[1] - z) < 30 * s;
            if (no) continue;
            double y = Double.isNaN(high) ? f + k.belly() : high;
            if (Double.isNaN(high)
                    ? k.depth(x, z) < k.height() + 5 * s || !k.roomy(x, z, f + 3.5 * s)
                    : !k.roomy(x, z, high - k.belly() - 2)) continue;
            boolean straight =
                    k.open(x, z, Double.isNaN(high) ? Math.max(k.centre().y, y + 5 * s) : high);
            if (!straight && i < 12) continue;
            if (bed && !soft(x, z, f)) continue;
            if (Double.isNaN(high) && crowded(x, z)) continue;
            double like =
                    rng.nextDouble()
                            - (straight ? 0 : 2)
                            + (bed ? 0.05 * Math.min(20, k.depth(x, z)) : d / (to * s))
                            + (k.roomy(
                                            x,
                                            z,
                                            Double.isNaN(high) ? f + 5 * s : high - k.belly() - 2,
                                            1.4)
                                    ? 0.8
                                    : 0)
                            - 0.25 * Math.abs(KinematicRig.wrap(a - k.yaw()));
            if (like > most) {
                most = like;
                best = new Vector3d(x, y, z);
            }
        }
        return best;
    }

    private boolean crowded(double x, double z) {
        if (mind.ordered()) return false;
        double r = 1.6 * (n("peels", 20) * s + 6);
        for (TitanMind.Known a : mind.known())
            if (a.here() && Math.hypot(a.at.x - x, a.at.z - z) < r) return true;
        return false;
    }

    private boolean soft(double x, double z, double f) {
        return k.water != null && k.water.soft(x, z, f);
    }

    @Nullable
    private Vector3d round(Vector3d at, double r, double high) {
        double b = Math.atan2(k.centre().x - at.x, k.centre().z - at.z);
        for (int turned = 0; turned < 2; turned++, round = -round)
            for (double f : new double[] {1, 1.35, 0.75, 1.8, 2.4, 3.2})
                for (double on : new double[] {0.75, 0.45, 1.1}) {
                    double x = at.x + Math.sin(b + round * on) * r * f * s,
                            z = at.z + Math.cos(b + round * on) * r * f * s;
                    if (k.depth(x, z) > k.height() + 2 * s
                            && k.roomy(x, z, high - k.belly() - 2)
                            && k.open(x, z, high)) return new Vector3d(x, high, z);
                }
        return null;
    }

    @Nullable
    private Vector3d away(Vector3d from, double blocks) {
        Vector3d best = null;
        double most = -1e9, c = Math.atan2(k.centre().x - from.x, k.centre().z - from.z);
        for (int i = 0; i < 16; i++) {
            double a = c + (rng.nextDouble() * 2 - 1) * (i < 8 ? 0.9 : 2.2),
                    d = blocks * s * v(0.6, 1),
                    x = k.centre().x + Math.sin(a) * d,
                    z = k.centre().z + Math.cos(a) * d,
                    y = k.centre().y;
            if (k.bottom(x, z) >= TerrainChart.WALL
                    || !k.roomy(x, z, k.surface() - k.height() - 4)
                    || !k.open(x, z, k.high())) continue;
            double like =
                    Math.hypot(x - from.x, z - from.z) / s
                            - 12 * Math.abs(KinematicRig.wrap(a - k.yaw()));
            if (like > most) {
                most = like;
                best = new Vector3d(x, y, z);
            }
        }
        return best;
    }

    private double level(Vector3d at) {
        double f = k.bottom(at.x, at.z) + k.belly() + 4 * s, y = levels(at);
        return f < TerrainChart.WALL && y < f ? Math.min(k.high(), f) : y;
    }

    private double levels(Vector3d at) {
        return at.y < k.surface() - 3 ? Math.min(k.skims(2), at.y + 1) : k.skims(2.5);
    }

    @Nullable
    private TitanMind.Known near(double blocks) {
        TitanMind.Known best = null;
        for (TitanMind.Known a : mind.known())
            if (a.here() && a.far < blocks && (best == null || a.far < best.far)) best = a;
        return best;
    }

    private void dashes(Vector3d from, String why) {
        up();
        dash = 3.5 * q;
        doing = null;
        Vector3d p = away(from, 45);
        if (p == null) p = place(20, 60, Math.PI, k.skims(3), false);
        if (p != null) swim(p, v(0, 1) < 0.5 ? k.skims(3) : p.y, true);
        now = why;
    }

    private String hunted = "";
    private int leg;
    private double lurked;

    private boolean inWater(Vector3d at) {
        return at.y < k.surface() + 1 && k.depth(at.x, at.z) > 2;
    }

    @Override
    public boolean hunt(String move, Vector3d feet, Vector3d moves, double dt) {
        t += dt;
        clock += dt;
        doing = null;
        keeps = still = dash = 0;
        if (!move.equals(hunted)) {
            hunted = move;
            leg = 0;
            up();
            until = 0;
        }
        if (k.mode == SwimmerBody.Mode.BEACHED
                || k.mode == SwimmerBody.Mode.FALL
                || k.mode == SwimmerBody.Mode.SPIRAL
                || Double.isNaN(k.surface())) {
            now = "cannot get at them";
            return k.mode == SwimmerBody.Mode.BEACHED && move.equals("thrash");
        }
        Vector3d at = new Vector3d(feet).add(0, 1, 0),
                to = new Vector3d(at.x - k.centre().x, 0, at.z - k.centre().z);
        double d = Math.max(1, to.length()), h = level(at);
        to.div(d);
        if (k.down()) {
            int way = move.equals("sting") ? -1 : 1;
            if (!k.hasGoal && d > 12 * s)
                k.go(
                        k.centre().x + way * to.x * 16 * s,
                        Double.NaN,
                        k.centre().z + way * to.z * 16 * s,
                        0,
                        0);
            now = way < 0 ? "turns its tail to them" : "drags itself towards them";
            return true;
        }
        boolean next = leg == 0 || there(8);
        if ((move.isEmpty() || move.equals("sting") || move.equals("wingbeat"))
                && d > (leg == 9 ? 36 : 52) * s) {
            if (leg != 9 || t > 2.5 * q || there(8)) {
                Vector3d p =
                        k.roomy(at.x, at.z, h - k.belly() - 2) && k.open(at.x, at.z, h)
                                ? new Vector3d(at.x, h, at.z)
                                : round(at, 20, h);
                if (p == null) return move.isEmpty();
                swim(p, p.y, true);
                leg = 9;
            }
            now = "comes after them";
            return true;
        }
        if (leg == 9) {
            leg = 0;
            next = true;
        }
        switch (move) {
            case "" -> {
                k.threat = 0.5;
                now = "circles them";
                if (next) {
                    Vector3d p = round(at, n("circles", 27) + 5, h);
                    if (p == null) p = away(at, 40);
                    if (p != null) {
                        swim(p, p.y, false);
                        leg = 1;
                    }
                }
                return true;
            }
            case "sting" -> {
                k.threat = 1;
                now = "swims past them, its tail up";
                if (!next) return true;
                Vector3d p = null;
                if (leg % 2 == 1 || d < 13 * s) {
                    p = away(at, 34);
                    if (p != null) {
                        swim(p, p.y, false);
                        leg = 2;
                        return true;
                    }
                }
                double[][] ways = {
                    {0, at.y + k.belly() + 5 * s},
                    {0.55, h},
                    {-0.55, h},
                    {0, at.y - (k.height() - k.belly()) - 7 * s},
                    {0.9, h},
                    {-0.9, h}
                };
                for (double[] w : ways) {
                    double x = at.x + to.x * 24 * s + to.z * w[0] * k.span(),
                            z = at.z + to.z * 24 * s - to.x * w[0] * k.span();
                    if (w[1] > k.high() + s
                            || !k.roomy(x, z, w[1] - k.belly() - 2)
                            || !k.open(x, z, w[1])) continue;
                    p = new Vector3d(x, w[1], z);
                    break;
                }
                if (p == null) p = round(at, 17, h);
                if (p == null) return false;
                swim(p, p.y, false);
                leg = 1;
                return true;
            }
            case "wingbeat" -> {
                now = "comes round beside them";
                if (next) {
                    Vector3d p = round(at, 26, h);
                    if (p == null) return false;
                    swim(p, p.y, false);
                    leg = 1;
                }
                return true;
            }
            case "rush" -> {
                if (!inWater(at)
                        || !k.roomy(at.x, at.z, Math.min(k.high(), at.y + 3 * s) - k.belly(), 0.8))
                    return false;
                if (leg < 2 && d > 38 * s && k.open(at.x, at.z, h)) {
                    leg = 2;
                    swim(new Vector3d(at).fma(20 * s, to), h, false);
                } else if (leg == 2) {
                    if (d < 27 * s || t > until) {
                        leg = 0;
                        until = 0;
                    } else {
                        goal.set(at.x + to.x * 20 * s, h, at.z + to.z * 20 * s);
                        k.drifts = true;
                        k.go(goal.x, h, goal.z, 0, 0);
                    }
                } else if (next) {
                    Vector3d p = away(at, 60);
                    if (p == null) p = round(at, 46, h);
                    if (p == null) return false;
                    swim(p, h, false);
                    leg = 1;
                }
                now = leg == 2 ? "turns on them" : "takes a run at them";
                return true;
            }
            case "ambush" -> {
                now = "lies in wait";
                if (k.hidden()) {
                    k.bury = true;
                    return true;
                }
                if (leg == 0) {
                    Vector3d p = place(12, 60, Math.PI, Double.NaN, true);
                    if (p == null) return false;
                    swim(p, Double.NaN, true);
                    leg = 1;
                } else if (leg == 1) {
                    if (there(3)) {
                        k.drifts = false;
                        k.halt();
                        leg = 2;
                        t = 0;
                    } else if (far(goal) < 25 * s) {
                        k.drifts = false;
                        k.sprint = false;
                    }
                } else {
                    k.bury = k.mode == SwimmerBody.Mode.LIE;
                    if (t > 40 * q) return false;
                }
                now = leg == 1 ? "swims off to lie down somewhere" : now;
                return true;
            }
            case "thrash" -> {
                now = "lies there";
                k.halt();
                return k.mode == SwimmerBody.Mode.LIE || k.mode == SwimmerBody.Mode.SETTLE;
            }
            default -> {
                now = "wants to get rid of them";
                if (next) {
                    Vector3d p =
                            place(30, 65, 1.9, move.equals("buck") ? k.skims(4) : k.high(), false);
                    if (p == null) return false;
                    swim(p, p.y, true);
                    leg = 1;
                }
                return true;
            }
        }
    }

    private void lame(double dt) {
        up();
        doing = null;
        hunted = "";
        if (k.mode == SwimmerBody.Mode.SPIRAL) {
            now = "cannot stay up";
            return;
        }
        if (mind.want.calm()) mind.done(mind.want);
        TitanMind.Known a = near(60 * s);
        if (!k.hasGoal && t > until) {
            double
                    b =
                            a == null
                                    ? rng.nextDouble() * 2 * Math.PI
                                    : Math.atan2(k.centre().x - a.at.x, k.centre().z - a.at.z)
                                            + 0.8 * (rng.nextDouble() - 0.5),
                    far = v(8, 18) * s,
                    x = k.centre().x + Math.sin(b) * far,
                    z = k.centre().z + Math.cos(b) * far;
            if (k.bottom(x, z) < TerrainChart.WALL) k.go(x, Double.NaN, z, 0, 0);
            t = 0;
            until = (a == null ? v(20, 45) : v(8, 14)) * q;
        }
        now =
                k.hasGoal
                        ? a == null
                                ? "drags itself along the bottom"
                                : "drags itself away from " + a.name
                        : "lies there and cannot swim";
    }

    @Override
    public void tick(double dt) {
        hunted = "";
        lurks = false;
        t += dt;
        peace += dt;
        clock += dt;
        keeps -= dt;
        still -= dt;
        bad.removeIf(b -> b[2] < clock);
        if (k.mode == SwimmerBody.Mode.BEACHED
                || k.mode == SwimmerBody.Mode.FALL
                || Double.isNaN(k.surface())) {
            up();
            now = "wants back into the water";
            doing = null;
            return;
        }
        if (k.down()) {
            lame(dt);
            return;
        }
        if (k.escapes()) {
            now = "swims off into deep water";
            return;
        }
        TitanMind.Known close = near(n("peels", 20) * s + 6), a = mind.about;
        boolean hurt = mind.unhurt() < 0.6;
        if (dash > 0) {
            dash -= dt;
            if (k.hasGoal) return;
            dash = 0;
        }
        if (hurt && peace > 5 * q && !(doing == TitanMind.Want.FLEE && step == 1 && k.hasGoal)) {
            peace = 0;
            TitanMind.Known by = near(1e9);
            dashes(by == null ? k.face() : by.at, "shies away from a blow");
            return;
        }
        boolean ordered = mind.ordered();
        if (k.gaveUp != null) {
            bad.add(new double[] {k.gaveUp.x, k.gaveUp.z, clock + 240});
            k.gaveUp = null;
            if (mind.want.calm() && !ordered) {
                up();
                k.halt();
                k.drifts = false;
                still = v(10, 20) * q;
                doing = null;
                mind.done(mind.want);
                keeps = still + 30 * q;
            }
        }
        if (still > 0
                && mind.want.calm()
                && !ordered
                && !(close != null && k.mode == SwimmerBody.Mode.LIE)) {
            now = "stays where it is for a while";
            return;
        }
        still = 0;
        if (k.hidden() || k.bury && k.mode == SwimmerBody.Mode.LIE) {
            if (close != null
                    && !ordered
                    && mind.mayHurt
                    && !close.creative
                    && !hurt
                    && mind.temper.bold() > n("lurks", 0.5)
                    && (lurked += dt) < 9 * q) {
                lurks = true;
                now = "lies in wait for " + close.name;
                return;
            }
            if (close == null) lurked = 0;
            if (close != null && !ordered) {
                if (doing == TitanMind.Want.REST || doing == TitanMind.Want.FUSS) mind.done(doing);
                dashes(close.at, "peels off the bottom because of " + close.name);
                peace = 0;
                return;
            }
            if (doing != null
                    && !(ordered && mind.want != doing)
                    && mind.want != TitanMind.Want.OFF
                    && mind.want != TitanMind.Want.FLEE
                    && mind.want != TitanMind.Want.HURT
                    && (doing == TitanMind.Want.REST || doing == TitanMind.Want.FLEE)
                    && (t < until || ordered)) {
                now =
                        a == null || !a.here()
                                ? "lies under the sand"
                                : "lies under the sand and watches " + a.name;
                if (doing == TitanMind.Want.FLEE || mind.want == doing) return;
                if (mind.want == TitanMind.Want.LOOK
                        || mind.want == TitanMind.Want.WARN
                        || mind.want == TitanMind.Want.SEARCH) {
                    if (mind.want == TitanMind.Want.WARN) mind.judge();
                    return;
                }
                return;
            }
        }
        Object who = a == null ? null : a.id;
        TitanMind.Want wants =
                keeps > 0 && mind.want.calm() && !ordered ? TitanMind.Want.WANDER : mind.want;
        if (doing != wants || who != with) {
            doing = wants;
            with = who;
            step = 0;
            t = 0;
            until = 0;
            spot = 0;
            legs = 0;
            up();
            now = doing.word;
        }
        Vector3d at = a == null ? null : new Vector3d(a.at).add(0, 1, 0);
        switch (doing) {
            case WANDER -> wander();
            case REST -> rest(dt, "");
            case FUSS -> fuss();
            case LOOK -> {
                if (at == null) {
                    mind.done(TitanMind.Want.LOOK);
                    return;
                }
                if (step == 0 || there(9)) {
                    if (step > 0 && legs++ > 9) {
                        mind.done(TitanMind.Want.LOOK);
                        return;
                    }
                    Vector3d p = round(at, n("circles", 27), level(at));
                    if (p == null) {
                        wander();
                        now = "keeps an eye on " + a.name;
                        return;
                    }
                    k.showy = rng.nextDouble() < 0.5;
                    swim(p, p.y, false);
                    step = 1;
                }
                now = "circles " + a.name;
            }
            case SEARCH -> {
                if (step == 0 || there(10)) {
                    Vector3d p = mind.spot(spot++),
                            g = p == null || far(p) > 150 * s ? null : round(p, 12, level(p));
                    if (g == null || spot > 3) {
                        mind.done(TitanMind.Want.SEARCH);
                        return;
                    }
                    swim(g, g.y, false);
                    step = 1;
                    now = a == null ? "looks what that was" : "looks for " + a.name;
                }
            }
            case WARN, HURT -> warn(a, at);
            case FLEE -> {
                if (at == null) {
                    mind.done(TitanMind.Want.FLEE);
                    return;
                }
                if (step == 0) {
                    Vector3d p = away(at, 85);
                    if (p == null) p = place(25, 70, Math.PI, k.high(), false);
                    if (p == null) {
                        k.halt();
                        return;
                    }
                    swim(p, Double.NaN, true);
                    step = 1;
                    now = "gets away from " + a.name;
                } else if (step == 1) {
                    if (there(12)) {
                        if (a.here() && a.far < 45 * s && legs++ < 4) step = 0;
                        else {
                            step = 2;
                            legs = 0;
                        }
                    }
                } else rest(dt, "hides from " + a.name);
            }
            case OFF -> {
                if (step == 0 || there(14)) {
                    Vector3d p = place(30, 60, 1.9, k.skims(1.6), false);
                    if (p != null) {
                        k.showy = true;
                        swim(p, p.y, true);
                        step = 1;
                    }
                }
                now = "wants to get rid of " + (a == null ? "somebody" : a.name);
            }
        }
    }

    private void wander() {
        if (step > 0 && !there(11)) return;
        if (step == 0) {
            legs = 2 + rng.nextInt(3);
            low = rng.nextDouble() > n("shallow", 0.78);
            deep = v(n("skimFrom", 2), n("skimTo", 4));
        } else if (--legs <= 0) {
            if (doing == TitanMind.Want.WANDER) mind.done(TitanMind.Want.WANDER);
            step = 0;
            return;
        }
        Vector3d p = place(40, 95, 1.5, low ? Double.NaN : k.skims(deep), false);
        if (p == null) {
            low = !low;
            p = place(40, 95, 1.5, low ? Double.NaN : k.skims(deep), false);
        }
        if (p == null) {
            low = false;
            p = place(15, 45, Math.PI, k.high(), false);
        }
        if (p == null) {
            if (!k.hasGoal && step > 0 && doing == TitanMind.Want.WANDER)
                mind.done(TitanMind.Want.WANDER);
            step = 1;
            t = 0;
            until = 4;
            legs = 0;
            now = "has no room to swim here";
            return;
        }
        k.showy = !low && rng.nextDouble() < n("showsOff", 0.45);
        swim(p, low ? Double.NaN : k.skims(deep), false);
        step = 1;
        now =
                (low ? "follows the bottom to " : "swims along under the surface to ")
                        + TitanEngine.formatVector(p);
    }

    private double lie;

    private void rest(double dt, String why) {
        int at = why.isEmpty() ? step : step - 2;
        if (at == 0) {
            Vector3d p = place(8, 75, Math.PI, Double.NaN, true);
            if (p == null) p = place(8, 60, Math.PI, Double.NaN, false);
            if (p == null) {
                if (why.isEmpty()) {
                    off(TitanMind.Want.REST);
                } else mind.done(TitanMind.Want.FLEE);
                return;
            }
            swim(p, Double.NaN, false);
            step++;
            now = why.isEmpty() ? "looks for sand to lie under" : why;
        } else if (at == 1) {
            if (there(3)) {
                k.drifts = false;
                k.halt();
                step++;
                t = 0;
                until = 40 * q;
            } else if (far(goal) < 25 * s) k.drifts = false;
        } else if (at == 2) {
            now = why.isEmpty() ? "settles on the bottom" : why;
            if (k.mode == SwimmerBody.Mode.LIE) {
                k.bury = true;
                step++;
                t = 0;
                until = lie = v(n("hidesFrom", 35), n("hidesTo", 90)) * q;
            } else if (t > until) {
                step = 0;
                mind.done(doing);
            }
        } else {
            k.bury = true;
            if (t > until && !mind.ordered()) {
                up();
                if (why.isEmpty()) mind.done(TitanMind.Want.REST);
                else {
                    mind.done(TitanMind.Want.FLEE);
                    mind.set(TitanMind.Feeling.AFRAID, 0);
                }
                doing = null;
            }
        }
    }

    private void off(TitanMind.Want w) {
        up();
        mind.done(w);
        keeps = 25 * q;
        doing = null;
    }

    private void fuss() {
        if (step == 0) {
            low = rng.nextDouble() < 0.4;
            if (low) {
                Vector3d p = place(10, 60, Math.PI, Double.NaN, true);
                if (p == null) low = false;
                else {
                    swim(p, Double.NaN, false);
                    step = 1;
                    now = "goes down to feed";
                    return;
                }
            }
            round = rng.nextBoolean() ? 1 : -1;
            legs = 4 + rng.nextInt(3);
            step = 10;
            boolean room = false;
            for (int i = 0; i < 6 && !room; i++) {
                if (i % 2 == 1) round = -round;
                double on = (i / 2) * 14 * s, sn = Math.sin(k.yaw()), cs = Math.cos(k.yaw());
                spin.set(
                        k.centre().x + sn * on + cs * round * 20 * s,
                        0,
                        k.centre().z + cs * on - sn * round * 20 * s);
                room = true;
                for (int j = 0; j < 8 && room; j++)
                    room =
                            k.roomy(
                                    spin.x + Math.sin(j * Math.PI / 4) * 20 * s,
                                    spin.z + Math.cos(j * Math.PI / 4) * 20 * s,
                                    k.skims(2) - k.belly() - 2);
            }
            if (!room) {
                off(TitanMind.Want.FUSS);
                return;
            }
            k.showy = true;
            until = 0;
            now = "turns on a wing";
        }
        if (step == 10) {
            if (until > 0 && !there(8)) return;
            double b = Math.atan2(k.centre().x - spin.x, k.centre().z - spin.z) + round * 1.15;
            Vector3d p =
                    new Vector3d(
                            spin.x + Math.sin(b) * 20 * s,
                            k.skims(2),
                            spin.z + Math.cos(b) * 20 * s);
            if (legs-- <= 0 || !k.roomy(p.x, p.z, p.y - k.belly() - 2)) {
                k.showy = false;
                mind.done(TitanMind.Want.FUSS);
                doing = null;
                return;
            }
            swim(p, p.y, false);
        } else if (step == 1) {
            if (far(goal) < 25 * s) k.drifts = false;
            if (there(3)) {
                k.halt();
                next(25 * q);
            }
        } else if (step == 2) {
            if (k.mode == SwimmerBody.Mode.LIE) {
                next(v(6, 11) * q);
                spot = 0;
                now = "feeds on the bottom";
            } else if (t > until) {
                mind.done(TitanMind.Want.FUSS);
                doing = null;
            }
        } else if (step == 3) {
            if (t > spot * 0.9) {
                spot++;
                Vector3d p = k.face();
                k.shows.at(
                        "silt",
                        new Vector3d(p.x + v(-5, 5) * s, k.groundY() + 1, p.z + v(-3, 2) * s),
                        0.8 * q);
            }
            if (t > until) {
                mind.done(TitanMind.Want.FUSS);
                doing = null;
            }
        }
    }

    private final Vector3d spin = new Vector3d();

    private void warn(@Nullable TitanMind.Known a, @Nullable Vector3d at) {
        if (a == null || at == null) {
            mind.done(TitanMind.Want.WARN);
            return;
        }
        mind.judge();
        if (mind.want != TitanMind.Want.WARN && mind.want != TitanMind.Want.HURT || mind.decided())
            return;
        k.threat = 1;
        if (step > 0 && !there(9)) return;
        boolean past = step % 3 == 2;
        double h = level(at);
        Vector3d p = null;
        if (past) {
            Vector3d to = new Vector3d(at.x - k.centre().x, 0, at.z - k.centre().z);
            double d = Math.max(1, to.length());
            to.div(d);
            p =
                    new Vector3d(
                            at.x + to.x * 30 * s + to.z * round * 14 * s,
                            h,
                            at.z + to.z * 30 * s - to.x * round * 14 * s);
            if (!k.roomy(p.x, p.z, h - k.belly() - 2) || !k.open(p.x, p.z, h)) p = null;
            else now = "shoots past " + a.name;
        }
        boolean shoots = p != null;
        if (p == null) {
            p = round(at, n("warns", 22), h);
            now = "lifts its tail at " + a.name;
        }
        if (p == null) {
            mind.warned();
            wander();
            k.threat = 1;
            return;
        }
        k.showy = true;
        swim(p, p.y, shoots);
        if (step > 0) mind.warned();
        step++;
    }
}
