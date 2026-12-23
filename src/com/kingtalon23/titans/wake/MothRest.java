package com.kingtalon23.titans.wake;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.core.TitanEngine;

import javax.annotation.Nullable;

final class MothRest {
    private MothRest() {}

    private static final int STEP = 3, UP = 30, DOWN = 24;

    @Nullable
    static double[] pick(World w, int x0, double y0, int z0, double s) {
        int R = (int) Math.round(28 * s), n = 2 * (R / STEP) + 1, base = (int) Math.floor(y0);
        double[][] h = new double[n][n];
        boolean[][] slate = new boolean[n][n];
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int x = x0 + (i - n / 2) * STEP, z = z0 + (j - n / 2) * STEP;
                h[i][j] = Double.NaN;
                for (int y = base + UP; y >= base - DOWN; y--) {
                    if (!eye.at(x, y, z)) break;
                    int id = eye.blocks.get(x, y, z);
                    if (id <= 0 || !TitanEngine.isSolid(id)) continue;
                    String nm = TitanEngine.blockName(id);
                    if (nm == null
                            || nm.startsWith("Plant_")
                            || nm.startsWith("Wood_")
                            || nm.startsWith("Rubble_")) continue;
                    h[i][j] = y;
                    slate[i][j] =
                            nm.startsWith("Rock_Slate")
                                    || nm.startsWith("Rock_Basalt")
                                    || nm.startsWith("Rock_Volcanic");
                    break;
                }
            }
        int c = n / 2;
        if (Double.isNaN(h[c][c])) return null;
        double span = 50 * s,
                body = 0.3 * span / STEP,
                ring0 = 0.4 * span / STEP,
                ring1 = 0.8 * span / STEP;
        double best = 0;
        int bi = -1, bj = -1;
        boolean bcol = false;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                double g = h[i][j];
                if (Double.isNaN(g)) continue;
                boolean ok = true;
                double lo = g, hi = g, tall = 0, rock = 0;
                int r1 = (int) Math.ceil(ring1);
                for (int a = -r1; a <= r1 && ok; a++)
                    for (int b = -r1; b <= r1; b++) {
                        int u = i + a, v = j + b;
                        double d = Math.hypot(a, b);
                        if (d > ring1) continue;
                        if (u < 0 || v < 0 || u >= n || v >= n || Double.isNaN(h[u][v])) {
                            if (d <= body) {
                                ok = false;
                                break;
                            }
                            continue;
                        }
                        double e = h[u][v] - g;
                        if (d <= body) {
                            if (e > 4 || e < -6) {
                                ok = false;
                                break;
                            }
                            lo = Math.min(lo, h[u][v]);
                            hi = Math.max(hi, h[u][v]);
                        } else if (d >= ring0 && e >= 5) {
                            tall++;
                            if (slate[u][v]) rock++;
                        }
                    }
                if (!ok) continue;
                double slope = (hi - lo) / (2 * body * STEP);
                double score =
                        1.0 * Math.min(tall, 12)
                                + 0.5 * Math.min(rock, 12)
                                + (slope > 0.12 && slope < 0.7 ? 6 * slope : 0)
                                - 0.02 * Math.hypot(i - c, j - c);
                if (score > best) {
                    best = score;
                    bi = i;
                    bj = j;
                    bcol = tall >= 2;
                }
            }
        if (bi < 0 || best < 1.5) return null;
        TitanEngine.log(
                String.format(
                        "MOTH: a resting place %d blocks off (%s, score %.1f)",
                        (int) Math.round(Math.hypot(bi - c, bj - c) * STEP),
                        bcol ? "beside a column of rock" : "on a slope",
                        best));
        return new double[] {
            x0 + (bi - c) * STEP, y0 + (h[bi][bj] - h[c][c]), z0 + (bj - c) * STEP, bcol ? 1 : 0
        };
    }
}
