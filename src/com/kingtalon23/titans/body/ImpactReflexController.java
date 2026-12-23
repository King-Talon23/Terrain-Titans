package com.kingtalon23.titans.body;

import com.kingtalon23.titans.behavior.TitanMind;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class ImpactReflexController {
    private static final class Give {
        double x, v;

        void tick(double w, double dt) {
            for (int i = 0; i < 4; i++) {
                double h = dt / 4;
                v += (-w * w * x - 0.9 * w * v) * h;
                x += v * h;
            }
        }

        void kick(double far, double w) {
            v += far * w / 0.55;
        }
    }

    private final Give p = new Give(),
            y = new Give(),
            r = new Give(),
            down = new Give(),
            hp = new Give(),
            hy = new Give();
    private final Give[] arms = {new Give(), new Give()};
    private final double s, w;
    private double alarm, lookFor;
    @Nullable private Vector3d look;
    public boolean stunned;
    public double curePulse;
    private double stunT;

    ImpactReflexController(double scale) {
        s = scale;
        w = 6.5 / Math.sqrt(scale);
    }

    public void hit(Vector3d way, double high, double side, String part, double strength) {
        double full = Math.toRadians(TitanMind.n("flinch", "degrees", 8)), a = full * strength;
        p.kick(KinematicRig.clamp(way.z * (0.35 + 0.65 * high), -1, 1) * a, w);
        r.kick(-KinematicRig.clamp(way.x * (0.35 + 0.65 * high), -1, 1) * a, w);
        y.kick(-side * way.z * a, w);
        if (part.contains("leg")) down.kick(-0.9 * s * strength, w);
        if (part.contains("arm"))
            arms[part.contains("arm_l") ? 0 : 1].kick(
                    TitanMind.n("flinch", "swing", 0.42) * strength * (way.z < 0 ? 1 : -1), w);
        double h =
                Math.toRadians(TitanMind.n("flinch", "head", 22))
                        * strength
                        * (part.contains("head") ? 1 : 0.4);
        hp.kick(way.z * h, 1.4 * w);
        hy.kick(way.x * h, 1.4 * w);
        alarm = Math.max(alarm, 0.4 + 0.6 * strength);
    }

    public void glance(Vector3d at, double seconds) {
        look = new Vector3d(at);
        lookFor = seconds;
        alarm = 1;
    }

    private final Vector3d thrown = new Vector3d();
    private double at = 9, takes = 1;

    void thrown(Vector3d way, double seconds) {
        thrown.set(way);
        takes = seconds;
        at = 0;
    }

    private static final double[][]
            LEAN = {{0, 0}, {0.28, 1}, {0.62, 0.8}, {1.2, -0.38}, {1.75, 0.1}, {2.2, 0}},
            LAG = {{0, 0}, {0.3, 1}, {0.75, 0.35}, {1.2, -0.4}, {1.8, 0.1}, {2.3, 0}},
            SINK = {{0, 0}, {0.35, 0.1}, {0.8, 1}, {1.35, 0.45}, {2.1, 0}};

    private static double along(double[][] k, double t) {
        for (int i = 1; i < k.length; i++)
            if (t < k[i][0])
                return KinematicRig.lerp(
                        k[i - 1][1],
                        k[i][1],
                        KinematicRig.ease((t - k[i - 1][0]) / (k[i][0] - k[i - 1][0])));
        return 0;
    }

    void tick(double dt, double share) {
        for (Give g : new Give[] {p, y, r, down, arms[0], arms[1]}) g.tick(w, dt);
        hp.tick(1.4 * w, dt);
        hy.tick(1.4 * w, dt);
        alarm = Math.max(0, alarm - dt / (1.6 * Math.sqrt(s)));
        if ((lookFor -= dt) <= 0) look = null;
        double most = Math.toRadians(11);
        pitch = share * KinematicRig.clamp(p.x, -most, most);
        yaw = share * KinematicRig.clamp(y.x, -most, most);
        roll = share * KinematicRig.clamp(r.x, -most, most);
        up = share * KinematicRig.clamp(down.x, -1.5 * s, 0.4 * s);
        headPitch = KinematicRig.clamp(hp.x, -0.5, 0.5);
        headYaw = KinematicRig.clamp(hy.x, -0.5, 0.5);
        at = Math.min(9, at + dt / takes);
        double far = share * Math.toRadians(TitanMind.n("flinch", "thrown", 15)),
                lean = far * along(LEAN, at),
                lag = share * along(LAG, at);
        pitch += thrown.z * lean;
        roll -= thrown.x * lean;
        up -= share * TitanMind.n("flinch", "sinks", 2.2) * s * along(SINK, at);
        headPitch -= 0.34 * thrown.z * lag;
        behind = 0.55 * thrown.z * lag;
        if (stunned) {
            stunT += dt;
            double sway = Math.sin(stunT * 2.4);
            pitch += share * 0.20;
            roll += share * 0.07 * sway;
            up -= share * 2.0 * s;
            headPitch += 0.42;
            headYaw += 0.14 * sway;
        } else {
            stunT = 0;
        }
        if (curePulse > 0) {
            curePulse = Math.max(0, curePulse - dt);
            double wv = Math.sin(curePulse * 14.0);
            pitch -= share * 0.14 * Math.min(1.0, curePulse);
            roll += share * 0.08 * wv * Math.min(1.0, curePulse);
            up += share * 0.8 * s * Math.min(1.0, curePulse);
        }
    }

    private double behind;
    public double pitch, yaw, roll, up, headPitch, headYaw;

    double arm(int i) {
        return KinematicRig.clamp(arms[i].x, -0.7, 0.7) + behind;
    }

    double alarm() {
        return alarm;
    }

    @Nullable
    Vector3d looksAt() {
        return look;
    }
}
