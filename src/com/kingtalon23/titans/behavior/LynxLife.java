package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.LynxBody;
import com.kingtalon23.titans.combat.MoveLibrary;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class LynxLife extends TitanBehavior {
    private final TitanMind mind;
    private final LynxBody k;
    private final Random rng;
    private final double s, q;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public LynxLife(TitanMind mind, LynxBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 181 + 13);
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
        k.stalks(false);
        super.stop();
    }

    @Override
    public void tick(double dt) {
        clock += dt;
        way = "-";
        k.stalks(false);
        boolean alone = true;
        for (TitanMind.Known a : mind.known())
            if (a.here() && a.at.distance(k.centre()) < 100 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.lying() ? calm + dt : 0;
        if (calm > TitanMind.n("rest", "from", 14) * q && k.beds()) {
            now = "lies down flat; the snow drifts over it";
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
        if (move.equals("shake")) {
            k.stalks(false);
            return true;
        }
        if (k.lying()) {
            k.halt();
            look(feet);
            now = "lifts its head to them";
            return true;
        }
        MoveLibrary.Move m = k.moves().get(move);
        if (move.equals("kick")) {
            k.stalks(false);
            Vector3d f = k.frame(feet);
            if (f.z < -2 * s && Math.abs(f.x) < 0.6 * Math.abs(f.z)) {
                if (k.hasGoal) k.halt();
                now = "turns its back to them";
            } else {
                Vector3d to = new Vector3d(k.centre()).sub(feet);
                to.y = 0;
                if (to.lengthSquared() < 1e-6) to.set(k.ahead());
                to.normalize(-18 * s).add(feet);
                go(to, 0);
                now = "slinks past them";
            }
            return true;
        }
        if (m != null && m.near > 0) {
            double mid = 0.5 * (m.near + m.far) * s;
            if (d > m.far * s || d < m.near * s) {
                k.stalks(d > m.far * s);
                go(feet, mid);
                now = d > m.far * s ? "stalks them, crouched low" : "backs off from them, low";
            } else {
                k.stalks(true);
                if (k.hasGoal) k.halt();
                look(feet);
                k.turnsTo(feet);
                now = "crouches, its eyes on them";
            }
            return true;
        }
        double near = (m == null ? 22 : Math.max(12, 0.8 * m.far)) * s;
        if (d < near) {
            k.stalks(false);
            if (k.hasGoal) k.halt();
            look(feet);
            k.turnsTo(feet);
            now = "snarls, ears flat";
        } else {
            k.stalks(d > 2 * near);
            go(feet, 0.7 * near);
            now = d > 2 * near ? "stalks them, crouched low" : "slinks at them";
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
