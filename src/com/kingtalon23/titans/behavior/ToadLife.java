package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.ToadBody;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class ToadLife extends TitanBehavior {
    private final TitanMind mind;
    private final ToadBody k;
    private final Random rng;
    private final double s, q;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public ToadLife(TitanMind mind, ToadBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 173 + 13);
        s = k.scale;
        q = Math.sqrt(s);
    }

    @Override
    @Nullable
    public double[] own() {
        return new double[] {k.sleeping() ? 1 : 0, 0, 0, 9};
    }

    @Override
    public void owns(double[] p) {
        if (p[0] == 1) k.bedded(p[1] == 1);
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
            if (a.here() && a.at.distance(k.centre()) < 110 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.lying() ? calm + dt : 0;
        if (calm > TitanMind.n("rest", "from", 14) * q && k.beds()) {
            now = "settles into the sand";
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
        if (k.asleep() || k.leapT >= 0) return true;
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at);
        double d = Math.hypot(feet.x - k.centre().x, feet.z - k.centre().z);
        if (move.equals("shake")) return true;
        if (k.lying()) {
            k.halt();
            look(feet);
            now = "lifts its head to them";
            return true;
        }
        switch (move) {
            case "tongue" -> {
                if (d > 62 * s) {
                    go(feet, 48 * s);
                    now = "crawls nearer, its eyes on them";
                } else if (d < 26 * s) {
                    go(feet, 36 * s);
                    now = "backs off a little";
                } else {
                    k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "fixes them with its eyes";
                }
            }
            case "leap" -> {
                if (d > 58 * s) {
                    go(feet, 48 * s);
                    now = "crawls nearer";
                } else if (d < 36 * s) {
                    go(feet, 46 * s);
                    now = "draws back to leap";
                } else {
                    k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "crouches, its eyes on them";
                }
            }
            case "flop" -> {
                if (k.under(feet) > 4 * s) {
                    go(feet, 0);
                    now = "crawls at them";
                } else {
                    k.halt();
                    look(feet);
                    now = "rears over them";
                }
            }
            default -> {
                double near = 28 * s;
                if (d < near) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "swells its throat at them";
                } else {
                    go(feet, 0.75 * near);
                    now = "crawls at them";
                }
            }
        }
        return true;
    }

    private void go(Vector3d feet, double keep) {
        if (after != null
                && after.distance(feet) <= 5 * s + 2
                && (k.hasGoal || clock - wentAt <= 1)) return;
        wentAt = clock;
        after = new Vector3d(feet);
        Vector3d to = new Vector3d(k.centre()).sub(feet);
        to.y = 0;
        if (to.lengthSquared() < 1e-6) to.set(rng.nextDouble() - 0.5, 0, rng.nextDouble() - 0.5);
        if (keep > 0) to.normalize(keep).add(feet);
        else to.set(feet);
        k.go(to.x, Double.NaN, to.z, 0, 0);
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
