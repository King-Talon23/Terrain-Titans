package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.ArchWalker;

import org.joml.Vector3d;

import java.util.Random;

import javax.annotation.Nullable;

public final class ArchLife extends TitanBehavior {
    private final TitanMind mind;
    private final ArchWalker k;
    private final Random rng;
    private final double s;
    private double calm, wentAt = -99, clock;
    private String way = "-";
    @Nullable private Vector3d after;

    public ArchLife(TitanMind mind, ArchWalker k, Around around, long seed) {
        super(mind, k, around, seed);
        this.mind = mind;
        this.k = k;
        rng = new Random(seed * 167 + 3);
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
            if (a.here() && a.at.distance(k.centre()) < 120 * s + 20) alone = false;
        calm = mind.want == TitanMind.Want.REST && alone && !k.asleep() ? calm + dt : 0;
        if (calm > TitanMind.n("rest", "from", 14) * Math.sqrt(s) && k.settles()) {
            calm = 0;
            now = "stands still and sinks back into the ground";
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
        Vector3d feet = new Vector3d(moves).mul(0.5).add(at), c = k.feet();
        double d = Math.hypot(feet.x - c.x, feet.z - c.z);
        switch (move) {
            case "shake" -> {
                now = "rolls its span under them";
                return true;
            }
            case "crush" -> {
                if (d < 4 * s) {
                    if (k.hasGoal) k.halt();
                    now = "stands over them";
                    return true;
                }
                return go(feet, feet, "brings the arch over them");
            }
            case "stomp" -> {
                int sd =
                        Math.hypot(feet.x - k.foot(1).x, feet.z - k.foot(1).z)
                                        < Math.hypot(feet.x - k.foot(-1).x, feet.z - k.foot(-1).z)
                                ? 1
                                : -1;
                Vector3d f = k.foot(sd);
                if (Math.hypot(feet.x - f.x, feet.z - f.z) < 7 * s) {
                    if (k.hasGoal) k.halt();
                    now = "lifts a foot over them";
                    return true;
                }
                Vector3d to = new Vector3d(feet).sub(f.x - c.x, 0, f.z - c.z);
                return go(feet, to, "comes to put a foot by them");
            }
            default -> {
                Vector3d in = k.frame(feet);
                double out = Math.abs(in.x) - k.arch.apart();
                if (out > 3 * s && out < 13 * s && Math.abs(in.z) < 12 * s) {
                    if (k.hasGoal) k.halt();
                    now = "swings a pillar at them";
                    return true;
                }
                Vector3d from = new Vector3d(c).sub(feet);
                from.y = 0;
                if (from.lengthSquared() < 1e-6)
                    from.set(rng.nextDouble() - 0.5, 0, rng.nextDouble() - 0.5);
                from.normalize();
                double want = k.arch.apart() + 8 * s;
                if (Math.abs(d - want) < 4 * s) {
                    Vector3d face = new Vector3d(-from.z, 0, from.x).mul(30 * s).add(c);
                    k.turnsTo(face);
                    now = "turns side-on to them";
                    return true;
                }
                return go(
                        feet,
                        new Vector3d(from).mul(want).add(feet),
                        d < want ? "steps away from them" : "comes at them");
            }
        }
    }

    private boolean go(Vector3d feet, Vector3d to, String what) {
        if (after == null || after.distance(feet) > 5 * s + 2 || !k.hasGoal && clock - wentAt > 1) {
            wentAt = clock;
            after = new Vector3d(feet);
            k.go(to.x, feet.y + 30 * s, to.z, 0, 0);
        }
        now = what;
        return true;
    }
}
