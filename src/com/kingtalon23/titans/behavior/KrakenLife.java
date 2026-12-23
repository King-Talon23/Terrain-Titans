package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.KrakenBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class KrakenLife extends TitanBehavior {
    private final TitanMind mind;
    private final KrakenBody k;
    private final double s;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public KrakenLife(TitanMind mind, KrakenBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        s = k.scale;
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
            if (a.here() && a.at.distance(k.centre()) < 120 * s + 20) alone = false;
        calm = alone && k.mode == KrakenBody.Mode.AWAKE && k.act == null ? calm + dt : 0;
        if (calm > KrakenBody.n("calm", 90) * Math.sqrt(s) && k.settles()) {
            now = "settles back into an atoll";
            calm = 0;
            return;
        }
        if (k.mode != KrakenBody.Mode.AWAKE) {
            now = k.posture();
            return;
        }
        k.aimWith = Double.NaN;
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
        if (k.mode != KrakenBody.Mode.AWAKE) return true;
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at);
        double d = Math.hypot(feet.x - k.centre().x, feet.z - k.centre().z);
        look(feet);
        k.aimWith = k.aimFor(move, feet);
        if (move.equals("ink") || move.equals("whirl")) return true;
        double near =
                switch (move) {
                            case "slam" -> 44;
                            case "smash" -> 32;
                            case "grab" -> 40;
                            case "reef" -> 40;
                            default -> 32;
                        }
                        * s;
        if (d < near) {
            if (k.hasGoal) k.halt();
            k.turnsTo(feet);
            now = "turns its eyes on them";
            return true;
        }
        if (after == null || after.distance(at) > 6 * s + 2 || !k.hasGoal && clock - wentAt > 1) {
            wentAt = clock;
            after = new Vector3d(at);
            Vector3d to = new Vector3d(k.centre()).sub(feet);
            to.y = 0;
            if (to.lengthSquared() < 1e-6) to.set(1, 0, 0);
            to.normalize(0.8 * near).add(feet);
            k.go(to.x, Double.NaN, to.z, 0, 0);
            k.sprint = d > 60 * s;
        }
        now = "swims at them";
        return true;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
