package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.WormBody;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.wake.BurrowController;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class WormLife extends TitanBehavior {
    private final TitanMind mind;
    private final WormBody k;
    private final Around around;
    private final Random rng;
    private final double s, q;
    @Nullable private TitanMind.Want doing;
    private int step, tries;
    private double t, until;

    public WormLife(TitanMind mind, WormBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        this.around = around;
        rng = new Random(seed * 131 + 23);
        s = k.scale;
        q = Math.sqrt(s);
    }

    @Override
    public void stop() {
        doing = null;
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

    private void swims(Vector3d p) {
        k.lies = false;
        k.dive((Vector3d) null);
        k.heads(p);
    }

    private double hums, heads, lifts;

    private void listens(double dt) {
        if (k.swimming()) return;
        if ((hums -= dt) <= 0) {
            hums = v(1.3, 2.1) * q;
            k.hums();
        }
    }

    private void lies(double dt, @Nullable Vector3d to) {
        if (k.v >= 1) {
            now = "pulls itself out of the ground";
            return;
        }
        boolean ridden = false;
        for (TitanMind.Known a : mind.known()) ridden |= a.felt;
        if (k.rested(ridden)) {
            now = "goes back into the ground";
            swims(k.ahead(90));
            return;
        }
        now = "lies on the land";
        if ((lifts -= dt) > 0) return;
        lifts = v(3.5, 6) * q;
        if (to != null) k.cue("look", to);
        else k.cue(rng.nextBoolean() ? "look" : "yawn", k.ahead(40));
    }

    @Override
    public void tick(double dt) {
        TitanMind.Known a = mind.about;
        k.free();
        k.hasLook = false;
        if (doing != mind.want) {
            doing = mind.want;
            step = 0;
            t = 0;
            until = 0;
            tries = 0;
            now = doing.word;
        }
        t += dt;
        if (!k.below()) {
            lies(dt, a != null && a.here() ? a.at : null);
            return;
        }
        if (k.bursting()) {
            now = k.posture();
            return;
        }
        switch (doing) {
            case LOOK, WARN -> {
                if (a == null || !around.may(a.at.x, a.at.z, 260)) {
                    listens(dt);
                    now = "listens";
                    if (t > 12 * q) done();
                    return;
                }
                double far = Math.hypot(a.at.x - k.centre().x, a.at.z - k.centre().z);
                if (far > 45 * s) {
                    now = "turns towards the noise";
                    if ((heads -= dt) <= 0 || !k.swimming()) {
                        heads = 1.5 * q;
                        swims(a.at);
                    }
                } else {
                    now = "lies under them and listens";
                    listens(dt);
                    if (doing == TitanMind.Want.WARN && t > 4 * q && !k.swimming()) {
                        t = 0;
                        mind.warned();
                    }
                }
                if (doing == TitanMind.Want.WARN) mind.judge();
            }
            case SEARCH -> {
                if (step % 2 == 0) {
                    Vector3d p = mind.spot(step / 2);
                    if (p == null || !around.may(p.x, p.z, 260)) {
                        done();
                        return;
                    }
                    swims(p);
                    next(14 * q);
                    now =
                            step < 2
                                    ? "goes to where it felt them last"
                                    : "looks for them further on";
                } else if (k.swimming() && t < until) {
                    hums = 0;
                } else if (!k.swimming() && until > 13 * q) {
                    t = 0;
                    until = v(4, 6.5) * q;
                    now = "keeps still and listens";
                } else {
                    listens(dt);
                    if (t > until) step++;
                }
            }
            case WANDER, FUSS, FLEE -> {
                if (step == 0) {
                    Vector3d p = around.place(rng);
                    if (doing == TitanMind.Want.FLEE && a != null) {
                        Vector3d off = new Vector3d(k.centre()).sub(a.at);
                        off.y = 0;
                        if (off.lengthSquared() < 1) off.set(1, 0, 0);
                        p = off.normalize(160 * s).add(k.centre());
                    }
                    if (p == null) {
                        if (t > 4) done();
                        return;
                    }
                    Vector3d d = new Vector3d(p).sub(k.centre());
                    d.y = 0;
                    if (d.length() < 70 * s)
                        p =
                                new Vector3d(k.centre())
                                        .add(
                                                d.lengthSquared() < 1
                                                        ? new Vector3d(
                                                                        Math.sin(k.yaw()),
                                                                        0,
                                                                        Math.cos(k.yaw()))
                                                                .mul(90 * s)
                                                        : d.normalize(90 * s));
                    if (!around.may(p.x, p.z, 260)) {
                        if (++tries > 8) done();
                        return;
                    }
                    swims(p);
                    next(40 * q);
                    now = "swims through the rock to " + TitanEngine.formatVector(p);
                } else if (step == 1) {
                    if (k.swimming() && t < until) return;
                    if (doing == TitanMind.Want.WANDER
                            && rng.nextDouble() < BurrowController.rule("worm", "bows", 0.35)) {
                        k.breach(k.ahead(45));
                        next(30 * q);
                        now = "comes up";
                    } else {
                        next(v(3, 8) * q);
                        now = "lies still in the rock";
                    }
                } else if (t > until || now.equals("comes up") && t > 12 * q && !k.swimming())
                    done();
            }
            case REST -> {
                if (step == 0) {
                    next(v(TitanMind.n("rest", "from", 14), TitanMind.n("rest", "to", 36)) * 2 * q);
                    now = "lies still in the rock";
                } else if (t > until) done();
            }
            case HURT, OFF -> {}
        }
    }

    private String way = "-";
    private double clock, huntAt;

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        clock += dt;
        doing = null;
        k.free();
        if (!way.equals(move)) {
            way = move;
            huntAt = clock;
        }
        if (!around.may(at.x, at.z, 260)) {
            now = "does not follow them";
            return move.isEmpty();
        }
        boolean rises = move.equals("burst") || move.equals("breach");
        if (!k.below()) {
            if (move.isEmpty() || rises && k.rested(false)) lies(dt, at);
            else now = "lies on the land, they are near";
            return move.isEmpty() || clock - huntAt < (rises ? 3 : 6) * q;
        }
        if (k.bursting()) {
            now = k.posture();
            return true;
        }
        double far = Math.hypot(at.x - k.centre().x, at.z - k.centre().z);
        if (far > 60 * s) {
            now = "comes nearer under the ground";
            if ((heads -= dt) <= 0 || !k.swimming()) {
                heads = 1.5 * q;
                swims(at);
            }
        } else {
            now = "lies under them and listens";
            listens(dt);
        }
        return move.isEmpty() || rises && clock - huntAt < 14 * q;
    }
}
