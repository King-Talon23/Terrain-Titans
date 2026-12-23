package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.MammothWalker;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class MammothLife extends TitanBehavior {
    private final TitanMind mind;
    private final MammothWalker k;
    private final Random rng;
    private final double s, q;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public MammothLife(TitanMind mind, MammothWalker k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 157 + 11);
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
            if (a.here() && a.at.distance(k.centre()) < 100 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.lying() ? calm + dt : 0;
        if (calm > TitanMind.n("rest", "from", 14) * q && k.beds()) {
            now = "lies down in the snow and is a hill again";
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
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at);
        double d = Math.hypot(feet.x - k.centre().x, feet.z - k.centre().z);
        if (move.equals("shake") || move.equals("trumpet")) {
            look(feet);
            return true;
        }
        if (k.lying()) {
            k.halt();
            look(feet);
            now = "drags itself round to them";
            return true;
        }
        double near =
                switch (move) {
                            case "grab" -> 30;
                            case "sweep" -> 28;
                            case "stamp" -> 22;
                            case "charge" -> 1e9;
                            default -> 30;
                        }
                        * s;
        if (move.equals("charge")) {
            look(feet);
            if (d < 48 * s && (after == null || clock - wentAt > 2)) {
                wentAt = clock;
                after = new Vector3d(at);
                Vector3d to = new Vector3d(k.centre()).sub(feet);
                to.y = 0;
                if (to.lengthSquared() < 1e-6) to.set(1, 0, 0);
                to.normalize(55 * s).add(feet);
                k.go(to.x, Double.NaN, to.z, 0, 0);
                now = "walks off to get room for a charge";
                return true;
            }
            if (d >= 48 * s) {
                k.halt();
                k.turnsTo(feet);
                now = "lowers its tusks at them";
            }
            return true;
        }
        if (d < near) {
            if (k.hasGoal) k.halt();
            look(feet);
            k.turnsTo(feet);
            now = "turns its trunk on them";
            return true;
        }
        if (after == null || after.distance(at) > 5 * s + 2 || !k.hasGoal && clock - wentAt > 1) {
            wentAt = clock;
            after = new Vector3d(at);
            Vector3d to = new Vector3d(k.centre()).sub(feet);
            to.y = 0;
            if (to.lengthSquared() < 1e-6)
                to.set(rng.nextDouble() - 0.5, 0, rng.nextDouble() - 0.5);
            to.normalize(0.7 * near).add(feet);
            k.go(to.x, Double.NaN, to.z, 0, 0);
            k.sprint = d > 60 * s;
        }
        now = "comes at them";
        return true;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
