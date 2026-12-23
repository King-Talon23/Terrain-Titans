package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.SkyStrike;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class SkyLife extends TitanBehavior {
    private final TitanMind mind;
    private final FlyingBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    private final TerritoryScout scout;
    @Nullable private TitanMind.Want doing;
    @Nullable private Object with;
    private int step, legs;
    private double t,
            until,
            clock,
            still,
            sits,
            guards,
            passed = -99,
            cried = -99,
            woke = -99,
            dark;
    @Nullable private TerritoryScout.Spot nest, perch;
    private boolean asleep;
    @Nullable private TitanMind.Known watched;
    private FlyingBody.Mode was;

    public SkyLife(TitanMind mind, FlyingBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 151 + 11);
        s = k.s;
        q = k.q;
        scout = k.scout;
        Vector3d h = around.home();
        if (h != null) scout.home.set(h);
        was = k.mode;
    }

    private double n(String key, double d) {
        return k.n(key, d);
    }

    private double v(double from, double to) {
        return KinematicRig.lerp(from, to, rng.nextDouble());
    }

    private void next(double seconds) {
        step++;
        t = 0;
        until = seconds;
    }

    private boolean grounded() {
        return k.mode == FlyingBody.Mode.GROUND;
    }

    @Override
    public void stop() {
        doing = null;
        with = null;
        now = "";
        k.stares = false;
        if (asleep) wakes("told to");
        k.threat = false;
    }

    private void circles(double x, double z, double up, double r) {
        k.circle(x, scout.high(x, z, r) + k.stand + up * s, z, r, 0);
    }

    private void thermal() {
        double r = n("circle", 50) * s * v(0.8, 1.35),
                most = Math.max(10, n("home", 250) - r),
                x = scout.home.x,
                z = scout.home.z;
        for (int i = 0; i < 12; i++) {
            double a = rng.nextDouble() * 6.3,
                    d = Math.min(most, 40 + 150 * s) * Math.sqrt(rng.nextDouble()),
                    X = scout.home.x + Math.sin(a) * d,
                    Z = scout.home.z + Math.cos(a) * d;
            if (Math.hypot(X - k.pos.x, Z - k.pos.z) < 1.2 * r && i < 9
                    || !k.within(X, Z, r)
                    || !around.may(X, Z, n("home", 250) / s)) continue;
            x = X;
            z = Z;
            break;
        }
        circles(x, z, n("height", 48) * v(0.8, 1.3), r);
        now =
                "glides to where the air rises, at "
                        + TitanEngine.formatVector(new Vector3d(x, k.round.y, z));
    }

    private void plays() {
        double a = k.yaw() + (rng.nextBoolean() ? 1 : -1) * v(0.3, 1.2), far = 75 * s;
        Vector3d low = new Vector3d(k.pos.x + Math.sin(a) * far, 0, k.pos.z + Math.cos(a) * far);
        if (Math.hypot(low.x - scout.home.x, low.z - scout.home.z) > n("home", 250)
                || !k.within(low.x, low.z, far)) {
            a = Math.atan2(scout.home.x - k.pos.x, scout.home.z - k.pos.z);
            low.set(k.pos.x + Math.sin(a) * far, 0, k.pos.z + Math.cos(a) * far);
        }
        k.over(low, a, 10 * s, far, 80 * s, 1.25);
        now = "drops down over the land and pulls up again";
    }

    private boolean free(TerritoryScout.Spot p) {
        for (TitanMind.Known a : mind.known())
            if (a.here()
                    && Math.hypot(a.at.x - p.x(), a.at.z - p.z()) < 40 * s
                    && Math.abs(a.at.y - p.y()) < 25 * s) return false;
        return k.within(p.x(), p.z(), 60 * s) && around.may(p.x(), p.z(), n("home", 250) / s);
    }

    private boolean lands(boolean toNest) {
        TerritoryScout.Spot p =
                toNest && nest != null && free(nest)
                        ? nest
                        : scout.best(k.pos.x, k.pos.z, 200 * s + 60, 0.06, this::free);
        if (p == null) return false;
        perch = p;
        k.land(p.x(), p.z());
        now =
                p == nest
                        ? "comes home to its edge"
                        : Double.isNaN(p.edge())
                                ? "comes down to a place it likes"
                                : "comes down to an edge";
        return true;
    }

    private void cries(double size) {
        if (clock - cried < 4 * q) return;
        cried = clock;
        k.shows.at("cry", k.face(), size * q);
    }

    private void stare(Vector3d at) {
        k.hasLook = true;
        k.stares = true;
        k.look.set(at.x, at.y + 1.4, at.z);
    }

    private void passes(TitanMind.Known a, double high) {
        Vector3d l = k.light();
        double way =
                l != null && Math.hypot(l.x, l.z) > 0.15
                        ? Math.atan2(l.x, l.z)
                        : Math.atan2(a.at.x - k.pos.x, a.at.z - k.pos.z);
        k.over(a.at, way, high, 95 * s, 85 * s, 1.15);
        passed = clock;
    }

    private void wakes(String why) {
        asleep = false;
        woke = clock;
        k.wakes();
        mindful("wakes: " + why);
    }

    private void mindful(String what) {
        mind.log.accept(what);
    }

    private boolean sleeps(double dt) {
        if (k.stills()) return cone(dt);
        boolean night = k.night();
        dark = night ? dark + dt : 0;
        if (!asleep && k.busy == FlyingBody.Busy.SLEEP) {
            if (night) asleep = true;
            else k.wakes();
        }
        if (asleep) {
            String why =
                    !night
                            ? "it is day"
                            : intruder() != null
                                    ? "somebody is at its place"
                                    : mind.unhurt() < 2
                                            ? "somebody hurts it"
                                            : !mind.want.calm()
                                                    ? mind.why
                                                    : !grounded() ? "it is in the air" : null;
            if (why == null) {
                now = "sleeps, its head under its wing";
                if (k.busy != FlyingBody.Busy.SLEEP) k.does(FlyingBody.Busy.SLEEP);
                return true;
            }
            wakes(why);
            if (!night) {
                k.does(FlyingBody.Busy.SHAKE);
                still = 6 * q;
            }
            return false;
        }
        if (dark < 8 || !mind.want.calm() || clock - woke < 25 || mind.ordered()) return false;
        if (!grounded()) {
            if (k.mode == FlyingBody.Mode.LAND || k.mode == FlyingBody.Mode.LEAP) return true;
            if (t > until || k.round == null && !k.passing()) {
                t = 0;
                until = 15;
                if (!lands(true)) {
                    now = "finds no place to sleep, and circles";
                    if (k.round == null) thermal();
                } else now = "flies home to sleep";
            }
            return true;
        }
        if (perch == null && nest != null && free(nest)) {
            if (Math.hypot(nest.x() - k.pos.x, nest.z() - k.pos.z) > 20 * s) {
                lands(true);
                now = "flies home to sleep";
                return true;
            }
        }
        if (k.busy != FlyingBody.Busy.NONE || !k.standsStill()) return true;
        k.halt();
        k.does(FlyingBody.Busy.SLEEP);
        asleep = true;
        mindful("goes to sleep");
        return true;
    }

    @Nullable
    private TitanMind.Known intruder() {
        if (nest == null) return null;
        for (TitanMind.Known a : mind.known())
            if (a.here()
                    && Math.hypot(a.at.x - nest.x(), a.at.z - nest.z()) < n("guards", 38) * s + 5
                    && a.at.y > nest.y() - 14 * s - 4) return a;
        return null;
    }

    @Override
    public void tick(double dt) {
        if (!k.started) return;
        Vector3d h = around.home();
        if (h != null) scout.home.set(h);
        t += dt;
        clock += dt;
        still -= dt;
        guards -= dt;
        scout.tick(dt);
        k.stares = false;
        if (nest == null && clock > 45 && scout.spots.size() > 4
                || nest != null
                        && clock % 30 < dt
                        && !grounded()
                        && scout.spoilt(nest.x(), nest.z())) {
            TerritoryScout.Spot p =
                    scout.best(scout.home.x, scout.home.z, 170 * s + 30, 0.04, x -> true);
            if (p != null) {
                nest = p;
                mindful(
                        String.format(
                                "calls the place at %.0f %.0f %.0f its own", p.x(), p.y(), p.z()));
            }
        }
        if (was != k.mode) {
            if (grounded()) {
                sits =
                        v(n("sitsFrom", 60), n("sitsTo", 130))
                                * (0.7 + 0.6 * (1 - mind.temper.restless()));
                step = 0;
                t = 0;
                until = v(1.5, 3) * q;
            }
            was = k.mode;
        }
        if (k.mode == FlyingBody.Mode.FALL) {
            now = "falls";
            doing = null;
            return;
        }
        if (sleeps(dt)) {
            doing = null;
            return;
        }
        TitanMind.Known a = mind.about, in = mind.ordered() ? null : intruder();
        TitanMind.Want w = mind.want;
        if (in != null && w != TitanMind.Want.OFF && w != TitanMind.Want.FLEE) {
            if (guards < -45 || post == null || post != in.id) {
                mindful(in.name + " is at its place");
                post = in.id;
                stage = 0;
                swoops = 0;
                held = 0;
                cried = -99;
                cries(1.2);
            }
            guards = 6;
            a = in;
            w = TitanMind.Want.WARN;
        }
        Object who = a == null ? null : a.id;
        if (doing != w || who != with && !w.calm()) {
            doing = w;
            with = who;
            step = 0;
            t = 0;
            until = 0;
            legs = 0;
            k.threat = false;
            if (in == null) now = k.mood(w);
        }
        if (k.mode == FlyingBody.Mode.LEAP
                || k.mode == FlyingBody.Mode.LAND && (w.calm() || k.close())) {
            if (a != null && !w.calm() && k.mode == FlyingBody.Mode.LEAP) stare(a.at);
            return;
        }
        if (k.lame()) {
            lame(a);
            return;
        }
        switch (w) {
            case WANDER, REST, FUSS -> {
                if (grounded()) sits(dt, w);
                else soars(w);
            }
            case LOOK -> looks(a, dt);
            case SEARCH -> {
                Vector3d p = mind.spot(0);
                if (p == null) {
                    mind.done(TitanMind.Want.SEARCH);
                    return;
                }
                if (grounded()) {
                    stare(p);
                    if (t > 5 * q) mind.done(TitanMind.Want.SEARCH);
                    now = "listens";
                    return;
                }
                if (step == 0) {
                    circles(p.x, p.z, 32, n("circle", 50) * 0.8 * s);
                    next(22 * q);
                    now = a == null ? "looks what that was" : "looks for " + a.name;
                }
                stare(p);
                if (t > until) mind.done(TitanMind.Want.SEARCH);
            }
            case WARN, HURT -> {
                if (in != null) defends(in, dt);
                else warns(a);
            }
            case FLEE -> {
                if (a == null) {
                    mind.done(TitanMind.Want.FLEE);
                    return;
                }
                if (step == 0) {
                    double b = Math.atan2(k.pos.x - a.at.x, k.pos.z - a.at.z) + v(-0.5, 0.5),
                            d = 130 * s;
                    Vector3d p =
                            new Vector3d(k.pos.x + Math.sin(b) * d, 0, k.pos.z + Math.cos(b) * d);
                    if (Math.hypot(p.x - scout.home.x, p.z - scout.home.z) > n("home", 250))
                        p.set(scout.home.x * 2 - a.at.x, 0, scout.home.z * 2 - a.at.z)
                                .sub(scout.home.x, 0, scout.home.z)
                                .normalize(n("home", 250) * 0.7)
                                .add(scout.home.x, 0, scout.home.z);
                    circles(p.x, p.z, n("height", 48) * 1.5, n("circle", 50) * s);
                    cries(1.2);
                    next(40 * q);
                    now = "gets away from " + a.name;
                } else if (t > until) {
                    mind.done(TitanMind.Want.FLEE);
                    mind.set(TitanMind.Feeling.AFRAID, 0);
                }
            }
            case OFF -> {
                if (grounded()) {
                    if (step == 0) {
                        k.halt();
                        k.does(FlyingBody.Busy.SHAKE);
                        cries(1);
                        next(2.2 * q);
                        now = "shakes itself";
                    } else if (t > until) {
                        if (!k.leaving())
                            circles(k.pos.x, k.pos.z, n("height", 48), n("circle", 50) * s);
                        now = "goes up with " + (a == null ? "somebody" : a.name) + " on it";
                    }
                } else {
                    if (step == 0 || t > until) {
                        legs++;
                        if (Math.hypot(k.pos.x - scout.home.x, k.pos.z - scout.home.z)
                                > 0.55 * n("home", 250))
                            legs =
                                    KinematicRig.wrap(
                                                            Math.atan2(
                                                                            scout.home.x - k.pos.x,
                                                                            scout.home.z - k.pos.z)
                                                                    - k.yaw())
                                                    > 0
                                            ? 2
                                            : 1;
                        double b = k.yaw() + (legs % 2 == 0 ? 1 : -1) * Math.PI / 2,
                                r = n("tightest", 34) * s;
                        k.circle(
                                k.pos.x + Math.sin(b) * r,
                                k.pos.y,
                                k.pos.z + Math.cos(b) * r,
                                r,
                                legs % 2 == 0 ? 1 : -1);
                        step = 1;
                        t = 0;
                        until = v(5, 8) * q;
                    }
                    k.wild = 1;
                    now =
                            "throws itself from side to side to get rid of "
                                    + (a == null ? "somebody" : a.name);
                }
            }
            default -> {}
        }
    }

    private void soars(TitanMind.Want w) {
        if (k.passing()) {
            if (now.length() < 8) now = "comes low over the land";
            return;
        }
        TitanMind.Known by = null;
        for (TitanMind.Known a : mind.known())
            if (a.here() && (by == null || a.far < by.far)) by = a;
        if (w == TitanMind.Want.WANDER
                && by != null
                && t > until
                && clock - passed > 2.2 * n("passesAgain", 70)
                && rng.nextDouble() < 0.6
                && Math.hypot(by.at.x - scout.home.x, by.at.z - scout.home.z) < n("home", 250)) {
            passes(by, n("passes", 4) * s);
            now = "comes over " + by.name + ", its shadow first";
            return;
        }
        if (w == TitanMind.Want.REST) {
            if (t > until) {
                t = 0;
                until = 12;
                if (!lands(rng.nextDouble() < 0.55)) {
                    now = "looks for a place to sit";
                    if (k.round == null) thermal();
                }
            }
            return;
        }
        if (w == TitanMind.Want.FUSS) {
            if (step == 0) {
                plays();
                step = 1;
                return;
            }
            mind.done(TitanMind.Want.FUSS);
            thermal();
            t = 0;
            until = v(25, 45) * q;
            doing = null;
            return;
        }
        if (t > until || k.round == null) {
            if (step > 0 && ++legs > 1) {
                mind.done(TitanMind.Want.WANDER);
                legs = 0;
            }
            step = 1;
            thermal();
            t = 0;
            until = n("rounds", 45) * v(0.7, 1.4);
        } else if (t > 12 * q) now = "circles on the warm air";
    }

    private void sits(double dt, TitanMind.Want w) {
        sits -= dt;
        if (watched != null && watched.here()) stare(watched.at);
        if (k.busy != FlyingBody.Busy.NONE || k.leaving() || !k.standsStill() && !k.hasGoal) return;
        if (still > 0) {
            now = "looks about";
            return;
        }
        if (w == TitanMind.Want.REST && sits < 5 && mind.get(TitanMind.Feeling.TIRED) > 0.4)
            sits = 5;
        if (sits < 0) {
            mind.done(TitanMind.Want.REST);
            mind.done(w);
            perch = null;
            thermal();
            now = "opens its wings and goes up";
            return;
        }
        if (k.hasGoal || t < until) return;
        t = 0;
        until = v(2, 5) * q;
        double x = rng.nextDouble();
        watched = null;
        if (step++ == 0 && perch != null && !Double.isNaN(perch.edge())) {
            k.faces(perch.edge());
            now = "sits on its edge and looks round";
            until = v(5, 9) * q;
            return;
        }
        if (w == TitanMind.Want.FUSS) mind.done(TitanMind.Want.FUSS);
        if (x < 0.22) {
            now = "cleans its feathers";
            k.does(FlyingBody.Busy.PREEN);
        } else if (x < 0.34 && step > 2 && k.light() != null) {
            now = "warms itself in the sun";
            Vector3d l = k.light();
            k.faces(Math.atan2(l.x, l.z));
            k.does(FlyingBody.Busy.SUN);
        } else if (x < 0.41) {
            now = "shakes itself";
            k.does(FlyingBody.Busy.SHAKE);
        } else if (x < 0.5) {
            now = "hops on";
            for (int i = 0; i < 6; i++) {
                double a = k.yaw() + v(-0.8, 0.8), d = v(6, 12) * s;
                if (scout.look(k.pos.x + Math.sin(a) * d, k.pos.z + Math.cos(a) * d) != null
                        && k.hop(a, d)) break;
            }
        } else if (x < 0.62) {
            for (int i = 0; i < 8; i++) {
                double a = k.yaw() + v(-1.2, 1.2), d = v(10, 24) * s;
                Vector3d to = new Vector3d(k.pos.x + Math.sin(a) * d, 0, k.pos.z + Math.cos(a) * d);
                if (scout.look(to.x, to.z) == null
                        || Math.abs(k.land.known(to.x, to.z) - k.groundY()) > 6 * s) continue;
                now = "walks a little";
                k.strolls(to.x, to.z);
                break;
            }
        } else {
            now = "sits and looks round";
            until = v(5, 11) * q;
            for (TitanMind.Known a : mind.known())
                if (a.here() && rng.nextDouble() < 0.6) {
                    watched = a;
                    now = "sits and follows " + a.name + " with its eyes";
                }
            if (perch != null && !Double.isNaN(perch.edge()) && rng.nextBoolean())
                k.faces(perch.edge() + v(-0.5, 0.5));
        }
    }

    private void looks(@Nullable TitanMind.Known a, double dt) {
        if (a == null) {
            mind.done(TitanMind.Want.LOOK);
            return;
        }
        stare(a.at);
        if (grounded()) {
            now = "watches " + a.name;
            if (k.busy == FlyingBody.Busy.PREEN || k.busy == FlyingBody.Busy.SUN)
                k.busy = FlyingBody.Busy.NONE;
            if (t > 3 * q
                    && k.busy == FlyingBody.Busy.NONE
                    && !k.leaving()
                    && Math.abs(KinematicRig.wrap(k.to(a.at) - k.yaw())) > 1.1) k.faces(k.to(a.at));
            if (step == 0) {
                next(v(7, 14) * q * KinematicRig.lerp(1.3, 0.7, mind.temper.bold()));
                return;
            }
            if (t > until && !k.leaving() && clock - passed > n("passesAgain", 70)) {
                circles(a.at.x, a.at.z, 40, n("circle", 50) * s);
                now = "goes up to have a look at " + a.name;
                step = 0;
            }
            return;
        }
        if (k.passing()) {
            now = "comes over " + a.name + ", its shadow first";
            return;
        }
        if (step == 0) {
            circles(a.at.x, a.at.z, 40, n("circle", 50) * s);
            next(v(12, 20) * q);
            now = "circles over " + a.name;
            return;
        }
        if (k.round != null && Math.hypot(k.round.x - a.at.x, k.round.z - a.at.z) > 20 * s) {
            k.round.x = a.at.x;
            k.round.z = a.at.z;
        }
        if (step == 1 && t > until) {
            if (clock - passed
                    > n("passesAgain", 70) * KinematicRig.lerp(1.4, 0.6, mind.temper.bold())) {
                passes(a, n("passes", 4) * s);
                now = "comes over " + a.name + ", its shadow first";
                next(0);
            } else next(0);
        } else if (step == 2) {
            circles(a.at.x, a.at.z, 46, n("circle", 50) * 1.15 * s);
            next(v(14, 25) * q);
            now = "circles over " + a.name;
        } else if (step == 3 && t > until) {
            mind.done(TitanMind.Want.LOOK);
            a.novel = Math.min(a.novel, 0.1);
            thermal();
            doing = null;
        }
    }

    private void warns(@Nullable TitanMind.Known a) {
        if (a == null) {
            mind.done(TitanMind.Want.WARN);
            return;
        }
        boolean mine = guards > 0;
        if (!mine) {
            mind.judge();
            if (mind.want != TitanMind.Want.WARN && mind.want != TitanMind.Want.HURT
                    || mind.decided()) {
                k.threat = false;
                return;
            }
        }
        stare(a.at);
        if (grounded()) {
            if (k.leaving()) return;
            double d = Math.hypot(a.at.x - k.pos.x, a.at.z - k.pos.z);
            if (step == 0) {
                k.busy = FlyingBody.Busy.NONE;
                k.halt();
                k.faces(k.to(a.at));
                next(0);
                now = "turns to " + a.name;
            } else if (step == 1) {
                if (Math.abs(KinematicRig.wrap(k.to(a.at) - k.yaw())) < 0.4 || t > 3.5 * q) {
                    k.threat = true;
                    cries(0.9);
                    mind.warned();
                    next(v(3, 5) * q * KinematicRig.lerp(0.8, 1.6, mind.temper.bold()));
                    now = "spreads its wings against " + a.name;
                }
            } else if (t > until || d < 11 * s) {
                k.threat = false;
                if (step < 4
                        && d > 20 * s
                        && mind.temper.bold() > 0.45
                        && k.hop(k.to(a.at), 6 * s)) {
                    step = 1;
                    legs++;
                    if (legs > 2) step = 4;
                    t = 0;
                    now = "hops at " + a.name;
                    return;
                }
                circles(a.at.x, a.at.z, 24, n("circle", 50) * 0.8 * s);
                now = "goes up because of " + a.name;
                step = 0;
            }
            return;
        }
        if (step == 9 && k.mode == FlyingBody.Mode.LAND) return;
        if (k.passing()) {
            if (Math.hypot(a.at.x - k.pos.x, a.at.z - k.pos.z) < 45 * s) cries(1);
            return;
        }
        if (step == 0 && legs >= 3 && mind.unhurt() > 15) {
            legs = -rng.nextInt(2);
            TerritoryScout.Spot p = scout.best(a.at.x, a.at.z, 130 * s + 20, 0.4, this::free);
            if (p == null || !free(p))
                p = scout.best(a.at.x, a.at.z, 150 * s + 40, 0.1, this::free);
            if (p != null) {
                perch = p;
                k.land(p.x(), p.z());
                now = "comes down across from " + a.name;
                step = 9;
                t = 0;
                until = 1;
                return;
            }
        }
        if (step == 0) {
            circles(a.at.x, a.at.z, 24, n("circle", 50) * 0.8 * s);
            next(v(6, 11) * q);
            now = "circles low over " + a.name + " and calls";
            cries(1);
            return;
        }
        if (k.round != null) {
            k.round.x = a.at.x;
            k.round.z = a.at.z;
        }
        if (t > until) {
            if (step == 1) {
                k.comes(a.at, n("passesWary", -3) * s, 60 * s, 1.15);
                passed = clock;
                mind.warned();
                next(0);
                legs++;
                now = "comes low over " + a.name;
            } else step = 0;
        }
    }

    private double calm;

    private boolean cone(double dt) {
        if (k.sleeping()) {
            now =
                    k.rocks
                            ? "sleeps upright on its edge, a spire of rock"
                            : "sleeps, a volcano; smoke rises from its crater";
            calm = 0;
            return true;
        }
        if (k.asleep()) {
            now =
                    k.rocks
                            ? "wakes: it lifts its head and opens its wings"
                            : "wakes: its crater erupts and it unfolds";
            return true;
        }
        boolean alone = true;
        for (TitanMind.Known a : mind.known())
            if (a.here() && a.at.distance(k.centre()) < n("restsFrom", 120) * s + 20) alone = false;
        calm = mind.want.calm() && alone && !mind.ordered() && mind.unhurt() >= 2 ? calm + dt : 0;
        if (calm < n("restsAfter", 45) * q) return false;
        double far = Math.hypot(scout.home.x - k.pos.x, scout.home.z - k.pos.z);
        if (!grounded()) {
            if (k.mode == FlyingBody.Mode.AIR) {
                k.land(scout.home.x, scout.home.z);
                now = k.rocks ? "flies home to its edge" : "flies home to its cone";
            }
            return true;
        }
        if (far > n("homeNear", 20) * s) {
            if (k.mode == FlyingBody.Mode.GROUND
                    && k.busy == FlyingBody.Busy.NONE
                    && !k.leaving()) {
                k.soar();
                now = "goes up to fly home";
            }
            return true;
        }
        if (k.busy == FlyingBody.Busy.NONE && k.standsStill() && k.folds())
            now =
                    k.rocks
                            ? "sits up on its edge at home, a spire of rock"
                            : "folds itself into a cone at home";
        return true;
    }

    @Override
    @Nullable
    public double[] own() {
        if (k.stills()) return new double[] {k.sleeping() ? 1 : 0, 0, 0, 9};
        return nest == null
                ? null
                : new double[] {
                    nest.x(), nest.y(), nest.z(), Double.isNaN(nest.edge()) ? 9 : nest.edge()
                };
    }

    @Override
    public void owns(double[] p) {
        if (k.stills()) {
            if (p[0] == 1) k.bedded(p[1] == 1);
            return;
        }
        nest = new TerritoryScout.Spot(p[0], p[1], p[2], 30, p[3] > 8 ? Double.NaN : p[3]);
        mindful(
                String.format(
                        "remembers the place at %.0f %.0f %.0f as its own", p[0], p[1], p[2]));
    }

    @Nullable private Object post;
    private int stage, swoops, tries;
    private double held, holds;

    private void stage(int to, double seconds) {
        stage = to;
        held = 0;
        holds = seconds;
    }

    private double pace() {
        return q
                * KinematicRig.clamp(
                        1 + 0.6 * (mind.temper.patient() - mind.temper.bold()), 0.6, 1.5)
                * v(0.85, 1.2);
    }

    private int dives() {
        double b = mind.temper.bold();
        return b > 0.68 ? 1 : b < 0.3 ? 3 : 2;
    }

    private void defends(TitanMind.Known a, double dt) {
        held += dt;
        stare(a.at);
        if (k.mode == FlyingBody.Mode.LAND) return;
        double d = Math.hypot(a.at.x - k.pos.x, a.at.z - k.pos.z), bold = mind.temper.bold();
        boolean up = !grounded();
        switch (stage) {
            case 0 -> {
                if (up) {
                    stage(1, 0);
                    return;
                }
                if (k.leaving()) return;
                if (held <= dt * 1.5 || holds == 0) {
                    k.busy = FlyingBody.Busy.NONE;
                    k.halt();
                    k.faces(k.to(a.at));
                    holds = 3.2 * pace();
                    now = "turns to " + a.name;
                }
                if (held > 0.9 * q) {
                    if (!k.threat) cries(1);
                    k.threat = true;
                    now = "spreads itself over its place against " + a.name;
                }
                if (held > holds) {
                    if (bold > 0.6 && d > 15 * s && d < 45 * s) stage(3, 2.5 * pace());
                    else {
                        k.threat = false;
                        stage(1, 0);
                    }
                }
            }
            case 1 -> {
                if (held < holds) {
                    if (up && k.round == null && !k.passing())
                        circles(a.at.x, a.at.z, 24, n("circle", 50) * 0.8 * s);
                    return;
                }
                if (!up) {
                    k.threat = false;
                    if (!k.leaving()) {
                        circles(a.at.x, a.at.z, 24, n("circle", 50) * 0.8 * s);
                        now = "goes up because of " + a.name;
                    }
                    return;
                }
                if (k.passing()) {
                    if (!k.lined()) k.passMoves(a.at.x, a.at.z);
                    if (d < 55 * s) cries(1);
                    return;
                }
                if (swoops >= dives()) {
                    tries = 0;
                    stage(2, 0);
                    return;
                }
                swoops++;
                boolean last = swoops >= dives();
                k.comes(
                        a.at,
                        (last ? n("passesWary", -3) : swoops == 1 ? 6 : 1.5) * s,
                        60 * s,
                        last ? 1.35 : 1.2);
                passed = clock;
                mind.warned();
                now =
                        (last ? "comes at " : "comes low over ")
                                + a.name
                                + (last ? ", close over their head" : "");
                mindful(now);
            }
            case 2 -> {
                if (!up) {
                    stage(3, 5 * pace());
                    return;
                }
                if (held < holds || k.pos.y - k.stand - k.floor() < 32 * s && held < 9 * q) {
                    if (k.round == null && !k.passing())
                        circles(a.at.x, a.at.z, 36, n("circle", 50) * 1.1 * s);
                    return;
                }
                TerritoryScout.Spot p =
                        scout.best(
                                a.at.x,
                                a.at.z,
                                70 * s + 20,
                                0.6,
                                x ->
                                        Math.hypot(x.x() - a.at.x, x.z() - a.at.z) > 18 * s + 2
                                                && Math.abs(x.y() - a.at.y) < 16 * s + 4
                                                && k.within(x.x(), x.z(), 40 * s)
                                                && around.may(x.x(), x.z(), n("home", 250) / s));
                if (p == null || tries++ > 2) {
                    if (tries > 3 || ++tries > 3) {
                        mindful("finds nowhere to stand across from " + a.name);
                        stage(4, 0);
                    } else {
                        holds = held + 3;
                        if (k.round == null) circles(a.at.x, a.at.z, 24, n("circle", 50) * 0.8 * s);
                    }
                    return;
                }
                perch = p;
                k.land(p.x(), p.z());
                now = "comes down across from " + a.name;
                mindful(now);
            }
            case 3 -> {
                if (up) {
                    stage(4, 0);
                    return;
                }
                if (k.leaving()) return;
                if (!k.threat) {
                    k.busy = FlyingBody.Busy.NONE;
                    k.faces(k.to(a.at));
                    if (Math.abs(KinematicRig.wrap(k.to(a.at) - k.yaw())) < 0.5 || held > 2.5 * q) {
                        k.threat = true;
                        cried = -99;
                        cries(1.1);
                        mind.warned();
                        now = "stands across from " + a.name + " and spreads itself";
                        mindful(now);
                    }
                }
                if (held > holds) {
                    if (bold > 0.4 && swoops < 9 && d > 22 * s && k.hop(k.to(a.at), 7 * s)) {
                        swoops = 9;
                        k.threat = false;
                        stage(3, 2 * pace());
                        now = "hops at " + a.name;
                        return;
                    }
                    stage(4, 0);
                }
            }
            default -> {
                swoops = 0;
                if (mind.enough(a, "they stay at its place")) {
                    stage(1, 6 * pace());
                    return;
                }
                k.threat = false;
                stage(1, v(8, 16) * pace());
                now = "keeps " + a.name + " in its eye";
            }
        }
    }

    private String hunted = "";
    private int leg;
    private double barred = -99;
    private final Vector3d bars = new Vector3d();

    @Override
    public boolean hunt(String move, Vector3d feet, Vector3d moves, double dt) {
        if (!k.started) return true;
        t += dt;
        clock += dt;
        doing = null;
        was = k.mode;
        scout.tick(dt);
        if (asleep || k.busy == FlyingBody.Busy.SLEEP) wakes("it fights");
        if (intruder() != null) mind.goesOn();
        stare(feet);
        if (!move.equals(hunted)) {
            hunted = move;
            leg = 0;
            t = 0;
            until = 0;
        }
        if (k.falls() || k.mode == FlyingBody.Mode.LEAP) {
            now = "has other worries";
            return true;
        }
        double x = feet.x - k.pos.x,
                z = feet.z - k.pos.z,
                d = Math.hypot(x, z),
                way = Math.atan2(x, z);
        boolean up = !grounded(), can = k.mayFly();
        if (move.isEmpty()) return up ? rounds(feet) : faces(feet, d, can);
        String b = SkyStrike.base(move);
        if (b.equals("tumble")) {
            now = "goes up to turn over with them";
            if (!up) {
                if (!can) return false;
                if (!k.leaving())
                    circles(k.pos.x, k.pos.z, n("height", 48) * 1.65, n("circle", 50) * s);
                return true;
            }
            if (leg == 0 || k.round == null) {
                leg = 1;
                circles(k.pos.x, k.pos.z, n("height", 48) * 1.65, n("circle", 50) * s);
            }
            return true;
        }
        if (k.stands(move)) {
            if (up) {
                if (b.equals("ruffle") || b.equals("pick")) return false;
                now = "comes down to them";
                if (k.mode == FlyingBody.Mode.LAND
                        && (k.close()
                                || perch == null
                                || Math.hypot(perch.x() - feet.x, perch.z() - feet.z) < 50 * s))
                    return true;
                if (k.mode == FlyingBody.Mode.LAND) leg = 0;
                if (leg > 0 && t < until) {
                    if (leg == 1) rounds(feet);
                    return true;
                }
                TerritoryScout.Spot p =
                        scout.best(
                                feet.x,
                                feet.z,
                                55 * s + 15,
                                0.5,
                                q ->
                                        Math.hypot(q.x() - feet.x, q.z() - feet.z) > 12 * s
                                                && Math.abs(q.y() - feet.y) < 14 * s + 2
                                                && k.within(q.x(), q.z(), 40 * s));
                if (p == null && ordered && k.mayFly()) {
                    double dx = k.pos.x - feet.x,
                            dz = k.pos.z - feet.z,
                            dd = Math.max(1e-6, Math.hypot(dx, dz)),
                            r = 28 * s;
                    k.land(feet.x + dx / dd * r, feet.z + dz / dd * r);
                    leg = 1;
                    t = 0;
                    until = 30;
                    now = "comes down to them, as it is told";
                    return true;
                }
                if (p == null) {
                    if (leg++ > 2) return false;
                    t = 0;
                    until = 3;
                    rounds(feet);
                    return true;
                }
                perch = p;
                k.land(p.x(), p.z());
                leg = 1;
                t = 0;
                until = 30;
                return true;
            }
            k.threat = false;
            if (b.equals("ruffle") || b.equals("pick")) {
                now = "wants them off";
                if (k.hasGoal) k.halt();
                return true;
            }
            return nears(move, feet, d, way);
        }
        if (!up) {
            if (!can) return false;
            now = "goes up to come down on them";
            if (!k.leaving()) circles(feet.x, feet.z, n("height", 48), n("circle", 50) * s);
            return true;
        }
        if (k.mode == FlyingBody.Mode.LAND && k.close()) return true;
        now = b.equals("snatch") ? "comes for them with its claws open" : "comes to dive at them";
        if (leg > 0 && k.passing()) {
            k.passMoves(feet.x, feet.z);
            return true;
        }
        if (clock < barred && Math.hypot(feet.x - bars.x, feet.z - bars.z) < 25 * s) return false;
        if (leg++ > 1) {
            now = "finds no way down to them";
            barred = clock + 60;
            bars.set(feet);
            return false;
        }
        k.comes(feet, 30 * s, 20 * s, 1.1);
        return true;
    }

    private boolean nears(String move, Vector3d feet, double d, double way) {
        MoveLibrary.Move m = k.moves().get(move);
        if (m == null || d > 75 * s) return false;
        double mid = KinematicRig.lerp(m.near, m.far, 0.6) * s,
                off = Math.abs(KinematicRig.wrap(way - k.yaw()));
        String b = SkyStrike.base(move);
        now =
                b.equals("taillash")
                        ? "turns its tail to them"
                        : b.equals("wingslap")
                                ? "turns its side to them"
                                : d > m.far * s ? "comes at them" : "has them before it";
        if (k.busy != FlyingBody.Busy.NONE) return true;
        if (d < m.near * s) {
            if (k.standsStill() && !k.hasGoal)
                for (int i = 0; i < 6; i++) {
                    double a = way + Math.PI + (i + 1) / 2 * 0.5 * (i % 2 == 0 ? 1 : -1);
                    if (k.hop(a, 14 * s)) return true;
                }
            return true;
        }
        if (d > m.far * s * 0.95) {
            if (off < 0.5
                    && k.standsStill()
                    && d - mid > 9 * s
                    && rng.nextDouble() < 0.5
                    && k.hop(way, Math.min(15 * s, d - mid))) {
                k.halt();
                return true;
            }
            if (!k.hasGoal || Math.hypot(k.goal.x - feet.x, k.goal.z - feet.z) > mid + 8 * s)
                k.strolls(feet.x - Math.sin(way) * 0.8 * mid, feet.z - Math.cos(way) * 0.8 * mid);
            return true;
        }
        if (k.hasGoal && d < mid) k.halt();
        if (k.hasGoal) return true;
        double to =
                b.equals("wingslap")
                        ? way - (KinematicRig.wrap(way - k.yaw()) >= 0 ? 1 : -1) * Math.PI / 2
                        : b.equals("taillash")
                                ? way
                                        + Math.PI
                                        - (KinematicRig.wrap(way - k.yaw()) >= 0 ? 1 : -1) * 0.5
                                : way;
        if (Math.abs(KinematicRig.wrap(to - k.yaw())) > 0.15) k.faces(to);
        return true;
    }

    private boolean faces(Vector3d feet, double d, boolean can) {
        now = "spreads itself against them";
        k.threat = true;
        if (can && d > 60 * s && !k.leaving()) {
            k.threat = false;
            circles(feet.x, feet.z, 34, n("circle", 50) * 0.9 * s);
            now = "goes up because of them";
        } else if (Math.abs(KinematicRig.wrap(k.to(feet) - k.yaw())) > 0.5 && !k.hasGoal)
            k.faces(k.to(feet));
        if (rng.nextDouble() < 0.004) cries(1);
        return true;
    }

    private boolean rounds(Vector3d feet) {
        if (k.mode == FlyingBody.Mode.LAND) return true;
        now = "circles over them";
        if (k.passing() && !k.lined()) return true;
        if (k.round == null && !k.passing()
                || k.round != null && Math.hypot(k.round.x - feet.x, k.round.z - feet.z) > 45 * s)
            circles(feet.x, feet.z, 38, n("circle", 50) * 0.95 * s);
        if (rng.nextDouble() < 0.003) cries(1);
        return true;
    }

    private void lame(@Nullable TitanMind.Known a) {
        if (mind.want.calm()) {
            sits = 1e6;
            sits(0, mind.want);
            return;
        }
        if (a == null) {
            mind.done(mind.want);
            return;
        }
        stare(a.at);
        now = "cannot fly, and keeps its eyes on " + a.name;
        double d = Math.hypot(a.at.x - k.pos.x, a.at.z - k.pos.z);
        if (d < 45 * s && !k.hasGoal && k.busy == FlyingBody.Busy.NONE && t > 3 * q) {
            t = 0;
            for (int i = 0; i < 8; i++) {
                double b = Math.atan2(k.pos.x - a.at.x, k.pos.z - a.at.z) + v(-0.9, 0.9),
                        x = k.pos.x + Math.sin(b) * 25 * s,
                        z = k.pos.z + Math.cos(b) * 25 * s;
                if (Math.abs(k.land.known(x, z) - k.groundY()) < 12 * s) {
                    k.strolls(x, z);
                    now = "gets away from " + a.name + " on foot";
                    break;
                }
            }
        }
        if (t > 12 * q) {
            t = 0;
            k.faces(k.to(a.at));
            k.threat = !k.threat;
        }
        mind.judge();
    }
}
