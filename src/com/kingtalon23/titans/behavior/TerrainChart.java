package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.world.BaseProtectionRules;

import java.util.Arrays;

public final class TerrainChart {
    public static final double WALL = 1e6;
    private static final int N = 128, MOST = 260;
    private final double cell;
    private final int[] xs = new int[N * N], zs = new int[N * N];
    private final float[] bottom = new float[N * N], top = new float[N * N];
    private final double[] when = new double[N * N];
    public TitanBody.Water water;
    @javax.annotation.Nullable BaseProtectionRules.Ban ban;
    private double deep;

    public void bars(
            @javax.annotation.Nullable BaseProtectionRules.Ban b, double x, double z, double half) {
        ban = b == null || b.none() || b.far(x, z) < 0 ? null : b;
        deep = -1.2 * half;
    }

    private double time, sea = Double.NaN;
    private int looked;

    public TerrainChart(double cell) {
        this.cell = cell;
        Arrays.fill(when, -1e9);
    }

    public void tick(TitanBody.Water w, double surface, double dt) {
        if (!Double.isNaN(sea) && Math.abs(sea - surface) > 3) Arrays.fill(when, -1e9);
        water = w;
        sea = surface;
        time += dt;
        looked = 0;
    }

    public void forget() {
        Arrays.fill(when, -1e9);
    }

    boolean busy() {
        return looked >= MOST;
    }

    private int cell(double x, double z) {
        int cx = (int) Math.floor(x / cell),
                cz = (int) Math.floor(z / cell),
                i = (cx & N - 1) * N + (cz & N - 1);
        boolean here = xs[i] == cx && zs[i] == cz && when[i] > -1e8;
        if (here && (time - when[i] < 20 || looked >= MOST)) return i;
        if (looked >= 4 * MOST) return -1;
        looked++;
        double mx = (cx + 0.5) * cell,
                mz = (cz + 0.5) * cell,
                up = water.surface(mx, mz, sea - 1.5),
                f = Double.isNaN(up) ? Double.NaN : water.floor(mx, mz, up - 1);
        xs[i] = cx;
        zs[i] = cz;
        when[i] = time + (cx * 7 + cz * 13 & 7);
        bottom[i] = (float) (Double.isNaN(f) || f >= up ? WALL : f);
        top[i] = (float) (Double.isNaN(up) ? -WALL : up);
        return i;
    }

    public double floor(double x, double z) {
        if (ban != null && ban.far(x, z) < deep) return WALL;
        int i = cell(x, z);
        return i < 0 ? WALL : bottom[i];
    }

    double surface(double x, double z) {
        int i = cell(x, z);
        return i < 0 ? -WALL : top[i];
    }

    public double deep(double x, double z) {
        int i = cell(x, z);
        return i < 0 || bottom[i] >= WALL ? 0 : top[i] - bottom[i];
    }
}
