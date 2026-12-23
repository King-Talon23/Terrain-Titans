package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

public class TitanBehavior {
    public interface Around {
        @Nullable
        Vector3d place(Random r);

        Vector3d sight(Random r);

        boolean gesture(String name, Vector3d at);

        @Nullable
        default Vector3d home() {
            return null;
        }

        default boolean may(double x, double z, double home) {
            return true;
        }

        default boolean watched(Vector3d at) {
            return false;
        }
    }

    private final TitanMind mind;
    private final TitanBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    @Nullable private TitanMind.Want doing;
    @Nullable private Object with;
    private int step, spot, rounds;
    private double t, until, eyes;
    private final Vector3d goal = new Vector3d(), seen = new Vector3d();
    private boolean gazes;
    boolean ordered;
    private String warnedWith = "";
    private int round = 1;

    @Nullable
    public double[] own() {
        return null;
    }

    public void owns(double[] place) {}

    public String now = "";

    public TitanBehavior(TitanMind mind, TitanBody k, Around around, long seed) {
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 131 + 7);
        s = k.scale;
        q = Math.sqrt(s);
    }

    public void stop() {
        if (doing == null) return;
        doing = null;
        with = null;
        k.low = k.leanIn = 0;
        now = "";
    }

    private double v(double from, double to) {
        return KinematicRig.lerp(from, to, rng.nextDouble());
    }

    private void next(double seconds) {
        step++;
        t = 0;
        until = seconds;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at);
    }

    private void looks(double dt, double from, double to) {
        if ((eyes -= dt) <= 0) {
            eyes = v(from, to);
            gazes = true;
            Vector3d was = new Vector3d(seen).sub(k.head.pos), now = new Vector3d();
            TitanMind.Known who = null;
            for (TitanMind.Known k : mind.known()) if (k.here() && rng.nextDouble() < 0.22) who = k;
            if (who != null && k.head.alive()) {
                seen.set(who.at).add(0, 1.4, 0);
                gazes = true;
                look(seen);
                return;
            }
            for (int i = 0; i < 5; i++) {
                seen.set(around.sight(rng));
                if (was.lengthSquared() < 1
                        || now.set(seen).sub(k.head.pos).lengthSquared() > 1
                                && now.angle(was) > 0.35) break;
            }
        }
        if (gazes) look(seen);
    }

    private void turn(Vector3d to) {
        k.faceWithin = 14;
        k.sprint = false;
        k.go(to.x, to.y, to.z, Math.hypot(to.x - k.centre().x, to.z - k.centre().z) + 8 * s, 0);
    }

    private double off(Vector3d to) {
        return Math.abs(
                Math.toDegrees(
                        KinematicRig.wrap(
                                Math.atan2(to.x - k.centre().x, to.z - k.centre().z) - k.yaw())));
    }

    private double far(Vector3d to) {
        return Math.hypot(to.x - k.centre().x, to.z - k.centre().z);
    }

    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        return false;
    }

    public boolean lurks;

    public void tick(double dt) {
        Object who = mind.about == null ? null : mind.about.id;
        if (doing != mind.want || who != with) {
            boolean same = doing == mind.want;
            doing = mind.want;
            with = who;
            step = same && doing == TitanMind.Want.LOOK ? 1 : 0;
            t = 0;
            spot = 0;
            eyes = 0;
            gazes = false;
            k.leanIn = 0;
            k.low = 0;
            k.faceWithin = 35;
            k.halt();
            now = doing.word;
        }
        t += dt;
        k.hasLook = false;
        TitanMind.Known a = mind.about;
        Vector3d at = a == null ? null : new Vector3d(a.at).add(0, 1.4, 0);
        switch (doing) {
            case WANDER -> {
                if (step == 0) {
                    Vector3d p = around.place(rng);
                    if (p == null) {
                        step = 2;
                        t = 0;
                        until = v(5, 9) * q;
                        k.halt();
                        now = "looks about, nowhere to go";
                        return;
                    }
                    goal.set(p);
                    k.sprint = false;
                    k.go(p.x, p.y, p.z, 2 * s, 0);
                    next(10 + far(p) / Math.max(1, s) * 0.6);
                    now = "walks to " + TitanEngine.formatVector(p);
                    eyes = v(2, 5);
                } else if (step == 1) {
                    if ((eyes -= dt) <= 0) {
                        gazes = !gazes;
                        eyes = gazes ? v(1, 2.2) : v(3, 7);
                        if (gazes) seen.set(around.sight(rng));
                    }
                    if (gazes) look(seen);
                    if (far(goal) < 5 * s || !k.hasGoal || t > until) {
                        k.halt();
                        next(v(4, 9) * q);
                        now = "looks about";
                        eyes = 0;
                    }
                } else {
                    looks(dt, 1.4, 3.2);
                    if (t > until) {
                        mind.done(TitanMind.Want.WANDER);
                        doing = null;
                    }
                }
            }
            case REST -> {
                if (step == 0) {
                    next(v(TitanMind.n("rest", "from", 14), TitanMind.n("rest", "to", 36)) * q);
                    now = "rests";
                }
                k.low = t < until - 2.5 * q ? 1 : 0;
                looks(dt, 2.4, 4);
                if (t > until) {
                    mind.done(TitanMind.Want.REST);
                    doing = null;
                }
            }
            case FUSS -> {
                if (step == 0) {
                    k.plant();
                    looks(dt, 1.5, 3);
                    String g = List.of("hand", "shrug", "dust", "scratch").get(rng.nextInt(4));
                    if (around.gesture(g, ahead(16))) {
                        next(0);
                        now = "fusses: " + g;
                    } else if (t > 5 * q) {
                        mind.done(TitanMind.Want.FUSS);
                        k.halt();
                        doing = null;
                    }
                } else {
                    mind.done(TitanMind.Want.FUSS);
                    doing = null;
                }
            }
            case LOOK -> {
                if (at == null) {
                    mind.done(TitanMind.Want.LOOK);
                    return;
                }
                look(at);
                if (t > 0.9 * q) turn(at);
                k.leanIn = t > 2.5 * q && !k.moving && a.far < 60 * s ? 5 : 0;
                now = "looks at " + a.name;
            }
            case SEARCH -> {
                if (step == 0) {
                    Vector3d p = mind.spot(spot++);
                    if (p == null || far(p) > 130 * s) {
                        mind.done(TitanMind.Want.SEARCH);
                        k.halt();
                        return;
                    }
                    goal.set(p);
                    next(6 * q + (a == null ? 0 : far(p) / 5));
                    now =
                            (a == null ? "turns to a noise at " : "looks for " + a.name + " at ")
                                    + TitanEngine.formatVector(p);
                } else if (step == 1) {
                    look(new Vector3d(goal).add(0, 1, 0));
                    if (a == null) turn(goal);
                    else {
                        k.faceWithin = 22;
                        k.go(goal.x, goal.y, goal.z, 12 * s, 0);
                    }
                    if (t > until
                            || t > 1.2 * q && (a == null ? off(goal) < 20 : far(goal) < 15 * s)) {
                        k.halt();
                        eyes = 0;
                        next(v(2.5, 4.5) * q);
                        now = "looks about for " + (a == null ? "what it heard" : a.name);
                    }
                } else {
                    looks(dt, 0.8, 1.7);
                    if (t > until) {
                        step = 0;
                        t = 0;
                    }
                }
            }
            case WARN -> {
                if (at == null) {
                    mind.done(TitanMind.Want.WARN);
                    return;
                }
                look(at);
                mind.judge();
                if (mind.want != TitanMind.Want.WARN || mind.decided()) return;
                if (step == 0) {
                    turn(at);
                    now = "turns to " + a.name;
                    if (off(at) < 24 && t > 0.4 * q || t > 3 * q) {
                        next(0);
                        spot = 0;
                    }
                } else if (step == 1) {
                    k.plant();
                    now = "watches " + a.name;
                    if (mind.patienceLeft() < 2.2 * q) return;
                    String w =
                            a.warned == 0
                                    ? mind.temper.bold() > 0.6 ? "step" : "rise"
                                    : a.warned == 1
                                            ? warnedWith.equals("stomp") || rng.nextDouble() < 0.5
                                                    ? "step"
                                                    : "stomp"
                                            : "slam";
                    List<String> all =
                            new java.util.ArrayList<>(List.of(w, "slam", "stomp", "step", "rise"));
                    all.removeIf(warnedWith::equals);
                    if (t > 2.5 * q) all.add(warnedWith.isEmpty() ? "rise" : "shrug");
                    if (a.warned < 2 && !w.equals("slam")) {
                        all.remove("slam");
                        all.add("slam");
                    }
                    for (String g : all)
                        if (warns(g, a)) {
                            mind.warned();
                            warnedWith = g;
                            return;
                        }
                    if (t > 5 * q) next(0);
                } else if (step == 2) {
                    turn(at);
                    k.leanIn = 4;
                    now = "watches " + a.name;
                    if (t > until) {
                        next(v(1.1, 1.9) * q);
                        round = rng.nextDouble() < 0.75 ? round : -round;
                        around(a);
                    }
                } else if (step == 3) {
                    now = "prowls round " + a.name;
                    if (t > until || !k.hasGoal) {
                        k.halt();
                        step = 0;
                        t = 0;
                    }
                } else {
                    if (t > until || !k.hasGoal || far(a.at) < 13 * s) {
                        k.halt();
                        step = 1;
                        next(v(0.5, 0.9) * q);
                    }
                }
            }
            case FLEE -> {
                if (at == null) {
                    mind.done(TitanMind.Want.FLEE);
                    return;
                }
                if (step == 0) {
                    double b = Math.atan2(k.centre().x - at.x, k.centre().z - at.z) + v(-0.5, 0.5);
                    goal.set(
                            k.centre().x + Math.sin(b) * 45 * s,
                            k.groundY(),
                            k.centre().z + Math.cos(b) * 45 * s);
                    k.go(goal.x, goal.y, goal.z, 0, 0);
                    k.sprint = true;
                    next(12 * q);
                    now = "gets away from " + a.name;
                } else if (step == 1) {
                    if (far(goal) < 6 * s || !k.hasGoal || t > until) {
                        k.halt();
                        next(v(3, 5) * q);
                    }
                } else {
                    look(at);
                    turn(at);
                    now = "looks back at " + a.name;
                    if (t > until) {
                        step = 0;
                        t = 0;
                    }
                }
            }
            case HURT, OFF -> {}
        }
    }

    private void around(TitanMind.Known a) {
        double b = Math.atan2(k.centre().x - a.at.x, k.centre().z - a.at.z) + round * v(0.35, 0.6),
                d = Math.max(15 * s, far(a.at) - v(0, 2) * s);
        if (far(a.at) > mind.line()) d = Math.max(d, mind.line() + s);
        goal.set(a.at.x + Math.sin(b) * d, k.groundY(), a.at.z + Math.cos(b) * d);
        k.sprint = false;
        k.faceWithin = 35;
        k.go(goal.x, goal.y, goal.z, 0, 0);
    }

    private boolean warns(String what, TitanMind.Known a) {
        double d = far(a.at), to = Math.atan2(a.at.x - k.centre().x, a.at.z - k.centre().z);
        switch (what) {
            case "step" -> {
                double to0 = Math.max(13 * s, d - 7 * s);
                if (d > mind.line()) to0 = Math.max(to0, mind.line() + 1.5 * s);
                if (d - to0 < 2.5 * s) return false;
                k.sprint = false;
                k.faceWithin = 20;
                k.go(a.at.x, a.at.y, a.at.z, to0, 0);
                step = 3;
                next(2.6 * q);
                now = "comes a step nearer to " + a.name;
                return true;
            }
            case "slam", "stomp" -> {
                boolean slam = what.equals("slam");
                int first = rng.nextBoolean() ? 1 : -1;
                for (int i = 0; i < 18; i++) {
                    double out = slam ? (17.5 + 2.5 * (i / 6)) * s : (6 + 1.5 * (i / 6)) * s,
                            b =
                                    k.yaw()
                                            + (i % 2 == 0 ? first : -first)
                                                    * Math.toRadians(
                                                            i % 6 < 2 ? 14 : i % 6 < 4 ? 27 : 42);
                    Vector3d p =
                            new Vector3d(
                                    k.centre().x + Math.sin(b) * out,
                                    k.groundY(),
                                    k.centre().z + Math.cos(b) * out);
                    if (Math.hypot(p.x - a.at.x, p.z - a.at.z) < (slam ? 7 : 5) * s + 2) continue;
                    if (around.gesture(what, p)) {
                        step = 1;
                        next(v(0.5, 1.1) * q);
                        now = (slam ? "strikes" : "stamps on") + " the ground beside " + a.name;
                        return true;
                    }
                }
                return false;
            }
            default -> {
                if (!around.gesture(what, a.at)) return false;
                step = 1;
                next(v(0.5, 1.1) * q);
                now =
                        what.equals("rise")
                                ? "rises against " + a.name
                                : "shakes itself at " + a.name;
                return true;
            }
        }
    }

    private Vector3d ahead(double blocks) {
        double y = k.yaw();
        return new Vector3d(
                k.centre().x + Math.sin(y) * blocks,
                k.groundY(),
                k.centre().z + Math.cos(y) * blocks);
    }
}
