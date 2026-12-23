package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.ScuttlerBody;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class CrabLife extends TitanBehavior {
    private final TitanMind mind;
    private final ScuttlerBody k;
    private final Random rng;
    private final double s, q;
    private double clock, calm, wentAt = -99, seaAt = -99;
    private String way = "-";
    @Nullable private Vector3d after;

    public CrabLife(TitanMind mind, ScuttlerBody k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 151 + 3);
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
            if (a.here() && a.at.distance(k.centre()) < 90 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.lying() ? calm + dt : 0;
        if (calm == 0) seaAt = -99;
        if (k.ship && calm > TitanMind.n("rest", "from", 14) * q && !k.asleep() && !k.inSea()) {
            if (clock - seaAt > 6) {
                seaAt = clock;
                Vector3d p = k.seaward(160 * s);
                if (p != null) {
                    k.go(p.x, p.y, p.z, 0, 0);
                    k.sprint = false;
                } else seaAt = 1e9;
            }
            if (seaAt < 1e9) {
                now = "goes back into the sea";
                return;
            }
        }
        if (calm > TitanMind.n("rest", "from", 14) * q && k.beds()) {
            now =
                    k.ship
                            ? "settles and sleeps, a wreck again"
                            : "draws itself up and sleeps, a mushroom rock again";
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
            k.calm();
        }
        if (k.asleep()) return true;
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at);
        double d = Math.hypot(feet.x - k.centre().x, feet.z - k.centre().z);
        if (!move.isEmpty() && k.noWay > clock - 3 && k.noWay > wentAt) return false;
        double near =
                switch (move) {
                            case "pinch" -> 26;
                            case "snap" -> 24;
                            case "sweep" -> 22;
                            case "threat" -> 45;
                            case "broadside" -> 50;
                            case "ram" -> 40;
                            case "shake", "hunker" -> 1e9;
                            default -> 30;
                        }
                        * s;
        if (move.equals("shake") || move.equals("hunker")) return true;
        if (k.lying()) {
            k.halt();
            look(feet);
            now = "drags itself round to them";
            return true;
        }
        if (d < near) {
            if (k.hasGoal) k.halt();
            look(feet);
            now =
                    move.equals("threat")
                            ? "raises its claws at them"
                            : move.equals("broadside")
                                    ? "turns its guns on them"
                                    : move.equals("ram")
                                            ? "turns its bow on them"
                                            : "turns its claws on them";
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
            k.sprint = d > 40 * s;
        }
        now = k.ship ? "comes at them bow first" : "comes at them side first";
        return true;
    }

    private void look(Vector3d at) {
        k.hasLook = true;
        k.look.set(at).add(0, 1, 0);
    }
}
