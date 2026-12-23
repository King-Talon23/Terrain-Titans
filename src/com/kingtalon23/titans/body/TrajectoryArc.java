package com.kingtalon23.titans.body;

import org.joml.Vector3d;

public final class TrajectoryArc {
    private static final int KEEP = 20, SPAN = 4;
    private final Vector3d[] was = new Vector3d[KEEP];
    private int n;
    public double seen;

    public void add(Vector3d p) {
        if (n > 0 && was[(n - 1) % KEEP].distance(p) > 8) n = 0;
        was[n++ % KEEP] = new Vector3d(p);
    }

    private Vector3d back(int ticks) {
        return was[Math.floorMod(n - 1 - Math.min(ticks, Math.min(n, KEEP) - 1), KEEP)];
    }

    private Vector3d pace(int ago) {
        return new Vector3d(back(ago)).sub(back(ago + SPAN)).div(SPAN);
    }

    double speed() {
        return n == 0 ? 0 : 30 * pace(0).length();
    }

    public double nears(Vector3d p) {
        return n == 0 ? 0 : 30 * pace(0).dot(new Vector3d(p).sub(back(0)).normalize());
    }

    public Vector3d ahead(double seconds, double late, double most) {
        if (n == 0) return new Vector3d();
        int ago = (int) Math.min(Math.round(30 * late), KEEP - 1 - 2 * SPAN);
        Vector3d p = new Vector3d(back(ago)),
                v = pace(ago).mul(30),
                old = pace(ago + SPAN).mul(30),
                axis = new Vector3d(old).cross(v);
        if (n < ago + 2 * SPAN + 1) axis.set(0);
        double fast = v.length(),
                turn = axis.length() < 1e-3 || fast < 1 ? 0 : Math.min(3, old.angle(v) * 30 / SPAN),
                left = seconds + ago / 30.0;
        if (fast > most) v.mul(most / fast);
        if (turn > 0) axis.normalize();
        for (double dt; left > 1e-6; left -= dt) {
            dt = Math.min(0.05, left);
            p.fma(dt, v);
            if (turn > 0) v.rotateAxis(turn * dt, axis.x, axis.y, axis.z);
        }
        return p;
    }
}
