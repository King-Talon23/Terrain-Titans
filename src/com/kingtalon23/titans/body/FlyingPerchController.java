package com.kingtalon23.titans.body;

import static com.kingtalon23.titans.body.FlyingBody.*;

import com.kingtalon23.titans.body.KinematicRig.Ground;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class FlyingPerchController {
    public static final class Land {
        private static final int N = 128;
        @Nullable Sky sky;
        private final float[] cover = new float[N * N];
        private final double[] col = new double[2];
        private final int[] xs = new int[N * N], zs = new int[N * N];
        private final float[] top = new float[N * N];
        private final double[] when = new double[N * N];
        private Ground world;
        private double time, y;
        private int looked;
        static final double CELL = 5;

        Land() {
            java.util.Arrays.fill(when, -1e9);
        }

        void tick(Ground w, Vector3d at, double dt) {
            world = w;
            time += dt;
            looked = 0;
            y = at.y;
        }

        private double look(double x, double z, double near) {
            double f = world.top(x, z, near);
            for (int i = 1; i <= 4 && Double.isNaN(f); i++) f = world.top(x, z, near - i * 60);
            return f;
        }

        double exact(Ground w, double x, double z, double near) {
            return w.top(x, z, near);
        }

        public double top(double x, double z, double near) {
            int cx = (int) Math.floor(x / CELL),
                    cz = (int) Math.floor(z / CELL),
                    i = Math.floorMod(cx, N) * N + Math.floorMod(cz, N);
            boolean here = xs[i] == cx && zs[i] == cz && when[i] > -1e8;
            if (here && (time - when[i] < (Float.isNaN(top[i]) ? 2 : 25) || looked >= 6))
                return top[i];
            if (looked >= 24) return Double.NaN;
            looked++;
            xs[i] = cx;
            zs[i] = cz;
            when[i] = time + (cx * 7 + cz * 13 & 7);
            double nr = Double.isNaN(near) ? y : near,
                    x0 = (cx + 0.5) * CELL,
                    z0 = (cz + 0.5) * CELL;
            if (sky != null) {
                sky.column(
                        (int) Math.floor(x0),
                        (int) Math.floor(z0),
                        (int) Math.ceil(nr) + 70,
                        (int) Math.floor(nr) - 300,
                        col);
                top[i] = (float) col[0];
                cover[i] = (float) col[1];
            } else {
                top[i] = (float) look(x0, z0, nr);
                cover[i] = top[i];
            }
            return top[i];
        }

        private int at(double x, double z) {
            int cx = (int) Math.floor(x / CELL),
                    cz = (int) Math.floor(z / CELL),
                    i = Math.floorMod(cx, N) * N + Math.floorMod(cz, N);
            return xs[i] == cx && zs[i] == cz && when[i] > -1e8 ? i : -1;
        }

        double up(double x, double z, double near) {
            double f = top(x, z, near);
            int i = at(x, z);
            return i < 0 ? f : cover[i];
        }

        public double known(double x, double z) {
            int i = at(x, z);
            return i < 0 ? Double.NaN : top[i];
        }

        public double cover(double x, double z) {
            int i = at(x, z);
            return i < 0 ? Double.NaN : cover[i];
        }
    }

    private FlyingPerchController() {}
}
