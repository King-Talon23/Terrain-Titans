package com.kingtalon23.titans.body;

import org.joml.Vector3d;

public final class SlopeOrientation {
    static final int CLIPS = 16;

    public record Way(double angle, double speed, boolean moves) {
        public int sector() {
            return SlopeOrientation.sector(angle);
        }
    }

    public static final Way FLAT = new Way(0, 0, false);

    public static Vector3d left(Vector3d look) {
        Vector3d l = new Vector3d(look.z, 0, -look.x);
        return l.lengthSquared() < 1e-6 ? l.set(1, 0, 0) : l.normalize();
    }

    public static Vector3d dir(double angle, Vector3d look) {
        Vector3d left = left(look), up = new Vector3d(look).normalize().cross(left);
        return left.mul(Math.cos(Math.toRadians(angle))).fma(Math.sin(Math.toRadians(angle)), up);
    }

    public static Way of(Vector3d v, Vector3d look, double from) {
        Vector3d left = left(look), up = new Vector3d(look).normalize().cross(left);
        double x = v.dot(left), y = v.dot(up), fast = Math.hypot(x, y);
        return fast < from
                ? new Way(0, fast, false)
                : new Way(full(Math.toDegrees(Math.atan2(y, x))), fast, true);
    }

    public static double full(double angle) {
        double a = angle % 360;
        return a < 0 ? a + 360 : a;
    }

    public static int sector(double angle) {
        return (int) Math.round(full(angle) / 22.5) % CLIPS;
    }

    static double apart(double a, double b) {
        double d = Math.abs(full(a) - full(b));
        return Math.min(d, 360 - d);
    }

    public static final class Pose {
        public int on;
        private int away, slow, since;

        public Pose(Way now) {
            on = now.moves ? near(now.angle) : 0;
        }

        private static int near(double angle) {
            return (int) Math.round(full(angle) / 45) % 8 * 2;
        }

        public boolean follows(Way now, int ticks, double leaves, int lasts, int every, int back) {
            since += ticks;
            int to = on;
            if (now.moves) {
                slow = 0;
                away = apart(now.angle, on * 22.5) > 22.5 + leaves ? away + ticks : 0;
                if (away >= lasts) to = near(now.angle);
            } else {
                away = 0;
                if ((slow += ticks) >= back) to = 0;
            }
            if (to == on || since < every) return false;
            on = to;
            since = away = 0;
            return true;
        }
    }

    private SlopeOrientation() {}
}
