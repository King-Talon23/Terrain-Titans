package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.BighornBody;
import com.kingtalon23.titans.combat.MoveLibrary;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class BighornLife extends TitanBehavior {
    private final TitanMind mind;
    private final BighornBody k;
    private final Random rng;
    private final double s, q;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public BighornLife(TitanMind mind, BighornBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 167 + 11);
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
            now = k.g.says("lies down in the mountainside");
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
        if (BighornBody.as(move).equals("shake")) return true;
        if (k.lying()) {
            k.halt();
            look(feet);
            now = "lifts its head to them";
            return true;
        }
        switch (move) {
            case "charge" -> {
                if (d > 70 * s) {
                    go(feet, 50 * s);
                    now = k.g.says("comes nearer along the slope");
                } else if (d < 34 * s) {
                    go(feet, 44 * s);
                    now = "draws back, its head low";
                } else {
                    k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = k.g.says("lowers its curls at them");
                }
            }
            case "cliffbutt" -> {
                if (k.frame(feet).y > -8 * s) {
                    go(feet, 24 * s);
                    now = k.g.says("looks for the edge above them");
                } else if (d > 30 * s) {
                    go(feet, 18 * s);
                    now = k.g.says("goes to the edge above them");
                } else {
                    k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "stands on the edge above them";
                }
            }
            default -> {
                MoveLibrary.Move m = k.moves().get(move);
                if (m != null && m.near > 0) {
                    double mid = 0.5 * (m.near + m.far) * s;
                    if (d > m.far * s || d < m.near * s) {
                        go(feet, mid);
                        now = k.g.says("comes at them, sure-footed");
                    } else {
                        if (k.hasGoal) k.halt();
                        look(feet);
                        k.turnsTo(feet);
                        now = k.g.says("lowers its curls at them");
                    }
                    return true;
                }
                double near = (BighornBody.as(move).equals("hornsweep") ? 22 : 20) * s;
                if (d < near) {
                    if (k.hasGoal) k.halt();
                    look(feet);
                    k.turnsTo(feet);
                    now = "snorts and swings its head at them";
                } else {
                    go(feet, 0.75 * near);
                    now = "comes at them, sure-footed";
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
        to.normalize(keep).add(feet);
        k.go(to.x, Double.NaN, to.z, 0, 0);
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
