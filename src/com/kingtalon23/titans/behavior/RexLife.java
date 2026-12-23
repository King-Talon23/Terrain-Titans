package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.RexWalker;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class RexLife extends TitanBehavior {
    private final TitanMind mind;
    private final RexWalker k;
    private final Random rng;
    private final double s;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public RexLife(TitanMind mind, RexWalker k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 163 + 5);
        s = k.scale;
    }

    @Override
    @Nullable
    public double[] own() {
        return new double[] {k.sleeping() ? 1 : 0, 0, 0, 9};
    }

    @Override
    public void owns(double[] p) {
        if (p[0] == 1) k.bedded(false);
    }

    @Override
    public void stop() {
        way = "-";
        super.stop();
    }

    @Override
    public void tick(double dt) {
        clock += dt;
        way = "-";
        boolean alone = true;
        for (TitanMind.Known a : mind.known())
            if (a.here() && a.at.distance(k.centre()) < 100 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.asleep() ? calm + dt : 0;
        if (calm > TitanMind.n("rest", "from", 14) * Math.sqrt(s) && k.digsIn()) {
            calm = 0;
            now = "lies down and digs itself into the dirt";
            return;
        }
        if (k.asleep()) {
            now = k.posture();
            return;
        }
        super.tick(dt);
    }

    @Override
    public boolean hunt(String move, Vector3d at, Vector3d moves, double dt) {
        clock += dt;
        if (!way.equals(move)) {
            way = move;
            after = null;
            k.halt();
        }
        if (k.asleep()) return true;
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at), c = k.centre();
        double d = Math.hypot(feet.x - c.x, feet.z - c.z);
        Vector3d from = new Vector3d(c).sub(feet);
        from.y = 0;
        if (from.lengthSquared() < 1e-6)
            from.set(rng.nextDouble() - 0.5, 0, rng.nextDouble() - 0.5);
        from.normalize();
        switch (move) {
            case "roar" -> {
                look(feet);
                k.turnsTo(feet);
                now = "turns its skull to them";
                return true;
            }
            case "tailsweep" -> {
                if (d >= 18 * s && d <= 46 * s) {
                    if (k.hasGoal) k.halt();
                    double b = (rng.nextBoolean() ? 1 : -1) * 0.7;
                    Vector3d face =
                            new Vector3d(
                                            from.x * Math.cos(b) - from.z * Math.sin(b),
                                            0,
                                            from.x * Math.sin(b) + from.z * Math.cos(b))
                                    .mul(30 * s)
                                    .add(c);
                    k.turnsTo(face);
                    now = "turns its back on them";
                    return true;
                }
                return go(feet, from, 34 * s, d);
            }
            case "stomp" -> {
                if (d < 10 * s) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "lifts a foot over them";
                    return true;
                }
                return go(feet, from, 6 * s, d);
            }
            default -> {
                if (d >= 33 * s && d <= 38 * s) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "lowers its skull at them";
                    return true;
                }
                return go(feet, from, 35.5 * s, d);
            }
        }
    }

    private boolean go(Vector3d feet, Vector3d from, double far, double d) {
        if (after == null || after.distance(feet) > 5 * s + 2 || !k.hasGoal && clock - wentAt > 1) {
            wentAt = clock;
            after = new Vector3d(feet);
            Vector3d to = new Vector3d(from).mul(far).add(feet);
            k.go(to.x, feet.y + 22 * s, to.z, 0, 0);
        }
        now = d < far ? "steps back from them" : "comes at them by the sound";
        return true;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
