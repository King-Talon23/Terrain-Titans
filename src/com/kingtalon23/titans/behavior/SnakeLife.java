package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class SnakeLife extends TitanBehavior {
    private final TitanMind mind;
    private final SerpentBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    @Nullable private TitanMind.Want doing;
    private int step, tries, seen = -1;
    private double t, until, below, alone;
    private final Vector3d eyes = new Vector3d();

    public SnakeLife(TitanMind mind, SerpentBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 131 + 19);
        s = k.scale;
        q = Math.sqrt(s);
    }

    private boolean ever;

    @Override
    @Nullable
    public double[] own() {
        ever |= k.sleeping();
        return !ever ? null : new double[] {k.sleeping() ? 1 : 0, k.unseen() ? 1 : 0, 0, 9};
    }

    @Override
    public void owns(double[] p) {
        ever = true;
        if (p[0] == 1) k.bedded(p[1] == 1);
    }

    @Override
    public void stop() {
        if (doing == null) return;
        doing = null;
        k.calm();
        now = "";
    }

    private double v(double a, double b) {
        return KinematicRig.lerp(a, b, rng.nextDouble());
    }

    private void next(double seconds) {
        step++;
        t = 0;
        until = seconds;
        seen = -1;
    }

    private void looks(TitanMind.Known a) {
        k.hasLook = true;
        k.look.set(a.at).add(0, 1.4, 0);
    }

    private void looks() {
        int i = (int) (t / (2.8 * q));
        if (i != seen) {
            seen = i;
            eyes.set(around.sight(rng));
        }
        k.hasLook = true;
        k.look.set(eyes);
    }

    private void done() {
        mind.done(doing);
        doing = null;
    }

    @Override
    public void tick(double dt) {
        TitanMind.Known a = mind.about;
        k.free();
        if (doing != mind.want) {
            boolean rests = k.rests && mind.want == TitanMind.Want.REST;
            doing = mind.want;
            step = 0;
            t = 0;
            until = 0;
            tries = 0;
            now = doing.word;
            if (!rests && !k.below()) {
                k.halt();
                k.calm();
            }
        }
        t += dt;
        k.hasLook = false;
        alone += dt;
        for (TitanMind.Known b : mind.known()) if (b.here()) alone = 0;
        if (k.below()) {
            now = k.posture();
            t = 0;
            if (!k.waitsBelow()) below = 0;
            else if ((below += dt) > 8 * q) {
                below = 0;
                k.surfaces();
            }
            return;
        }
        switch (doing) {
            case WANDER, SEARCH -> {
                if (step == 0) {
                    Vector3d p = around.place(rng);
                    if (p == null) {
                        if (t > 4) done();
                        return;
                    }
                    Vector3d d = new Vector3d(p).sub(k.centre());
                    d.y = 0;
                    if (d.length() < 50 * s)
                        p =
                                new Vector3d(k.centre())
                                        .add(
                                                d.lengthSquared() < 1
                                                        ? new Vector3d(
                                                                        Math.sin(k.yaw()),
                                                                        0,
                                                                        Math.cos(k.yaw()))
                                                                .mul(70 * s)
                                                        : d.normalize(70 * s));
                    if (!around.may(p.x, p.z, 260)) {
                        if (++tries > 8) done();
                        return;
                    }
                    k.calm();
                    k.go(p.x, p.y, p.z, 0, 0);
                    next(60 * q);
                    now = "winds its way to " + TitanEngine.formatVector(p);
                } else if (step == 1) {
                    if (!k.hasGoal || t > until) {
                        k.halt();
                        k.rears = v(0.3, 0.5);
                        next(v(4, 9) * q);
                        now = "lifts its head and looks about";
                    }
                } else {
                    looks();
                    if (t > until) {
                        k.rears = 0;
                        done();
                    }
                }
            }
            case REST -> {
                if (step == 0
                        && alone > TitanMind.n("sleep", "after", 120)
                        && TitanMind.n("sleep", "on", 1) != 0
                        && !k.rests
                        && rng.nextDouble() < 0.7
                        && k.beds()) {
                    now = "goes to sleep";
                    return;
                }
                if (step == 0) {
                    if (!k.rests && rng.nextDouble() < 0.3) {
                        k.coil();
                        next(45 * q);
                        now = "coils up";
                    } else step = 1;
                } else if (step == 1) {
                    if (!k.coiling() || t > until) {
                        k.lieDown();
                        next(
                                v(TitanMind.n("rest", "from", 14), TitanMind.n("rest", "to", 36))
                                        * 3
                                        * q);
                        now = "lies still like a ridge of hills";
                    }
                } else if (t > until) done();
            }
            case FUSS -> {
                if (step == 0) {
                    k.rears = 0.4;
                    k.opens(0.9, 1.8 * q);
                    next(v(3, 5) * q);
                    now = "yawns";
                } else {
                    looks();
                    if (t > until) {
                        k.rears = 0;
                        done();
                    }
                }
            }
            case LOOK -> {
                if (a == null) {
                    done();
                    return;
                }
                looks(a);
                k.rears = 0.42;
                now = "watches " + a.name;
            }
            case WARN -> {
                if (a == null) {
                    done();
                    return;
                }
                looks(a);
                mind.judge();
                if (mind.want != TitanMind.Want.WARN || mind.decided()) return;
                if (step == 0) {
                    k.rears = 0.5;
                    now = "turns to " + a.name;
                    if (t > 1.4 * q) next(v(2.6, 4) * q);
                } else if (step == 1) {
                    if (k.rears < 1) {
                        k.rears = 1;
                        now = "rears up against " + a.name;
                    }
                    if (t > 1.2 * q && t - dt <= 1.2 * q) k.opens(1, 1.6 * q);
                    if (t > until) {
                        mind.warned();
                        k.rears = 0.6;
                        next(v(1, 2) * q);
                    }
                } else if (t > until) {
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
                    Vector3d off = new Vector3d(k.centre()).sub(a.at);
                    off.y = 0;
                    if (off.lengthSquared() < 1) off.set(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
                    Vector3d p = new Vector3d(k.centre()).add(off.normalize(190 * s));
                    k.calm();
                    if (rng.nextDouble() < 0.5) {
                        k.dive(p);
                        now = "goes into the ground, away from " + a.name;
                    } else {
                        k.go(p.x, p.y, p.z, 0, 0);
                        k.sprint = true;
                        now = "gets away from " + a.name;
                    }
                    next(22 * q);
                } else if (step == 1) {
                    if (!k.hasGoal || t > until) {
                        k.halt();
                        next(v(3, 6) * q);
                    }
                } else {
                    looks(a);
                    k.rears = 0.45;
                    now = "looks back at " + a.name;
                    if (t > until) {
                        k.rears = 0;
                        step = 0;
                        t = 0;
                    }
                }
            }
            case HURT, OFF -> {}
        }
    }

    private String way = "-";
    private double clock, huntAt, wentAt = -99;

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        clock += dt;
        doing = null;
        k.free();
        if (!way.equals(move)) {
            way = move;
            huntAt = clock;
            wentAt = -99;
            k.rears = 0;
        }
        if (k.below()) {
            if (clock - wentAt > 4 * q) {
                wentAt = clock;
                k.surfaces();
            }
            now = k.posture();
            return true;
        }
        double near = k.off(at),
                d = Math.hypot(at.x - k.centre().x, at.z - k.centre().z),
                side =
                        Math.abs(
                                KinematicRig.wrap(
                                        Math.atan2(at.x - k.centre().x, at.z - k.centre().z)
                                                - k.yaw()));
        k.hasLook = true;
        k.look.set(at).add(0, 1.2, 0);
        if (!around.may(at.x, at.z, 260)) {
            now = "does not follow them";
            k.halt();
            k.rears = 0.6;
            return move.isEmpty();
        }
        switch (move) {
            case "tail", "thrash" -> {
                if (move.equals("thrash") && !k.whole() && near > 9 * s) {
                    if (clock - wentAt > 1.2 * q) {
                        wentAt = clock;
                        k.rears = 0;
                        k.go(at.x, at.y, at.z, 3 * s, 0);
                        k.sprint = near > 40 * s;
                    }
                    now = "drags itself at them";
                    return clock - huntAt < 14 * q;
                }
                if (k.hasGoal) k.halt();
                now = "waits until they are beside it";
                return clock - huntAt < 3 * q && near < 70 * s;
            }
            case "burst" -> {
                if (k.hasGoal) k.halt();
                k.rears = 0.3;
                now = "listens where they stand";
                return clock - huntAt < 5 * q;
            }
            case "bite", "squeeze" -> {
                boolean there = move.equals("bite") ? d < 17 * s && side < 0.9 : d < 60 * s;
                if (there) {
                    if (k.hasGoal) k.halt();
                    k.rears = move.equals("bite") ? 0.8 : 0.3;
                    now = "draws its neck back";
                    return clock - huntAt < 9 * q;
                }
                if (d < 40 * s && side > 0.9) {
                    if (!k.hasGoal && clock - wentAt > 2 * q) {
                        wentAt = clock;
                        double to =
                                k.yaw()
                                        + (KinematicRig.wrap(
                                                                Math.atan2(
                                                                                at.x - k.centre().x,
                                                                                at.z - k.centre().z)
                                                                        - k.yaw())
                                                        > 0
                                                ? 0.9
                                                : -0.9);
                        k.rears = 0;
                        k.go(
                                k.centre().x + Math.sin(to) * 62 * s,
                                k.centre().y,
                                k.centre().z + Math.cos(to) * 62 * s,
                                0,
                                0);
                        k.sprint = true;
                    }
                } else if (clock - wentAt > 1 * q) {
                    wentAt = clock;
                    k.rears = 0;
                    k.go(at.x, at.y, at.z, 8 * s, 0);
                    k.sprint = d > 40 * s;
                }
                now = "winds its way round to them";
                return clock - huntAt < 14 * q;
            }
            default -> {
                if (near > 55 * s && d > 70 * s) {
                    if (clock - wentAt > 1.5 * q) {
                        wentAt = clock;
                        k.rears = 0;
                        k.go(at.x, at.y, at.z, 30 * s, 0);
                        k.sprint = true;
                    }
                    now = "comes after them";
                } else {
                    if (k.hasGoal && d < 34 * s) k.halt();
                    if (!k.hasGoal) k.rears = 0.9;
                    now = "watches them, its head high";
                }
                return true;
            }
        }
    }
}
