package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class SandwichShape extends TitanShape {
    public static final double MAX = 1.6;
    public static final double HALF_W = 12.0;
    public static final double HALF_H = 16.5;
    public static final double HALF_T = 6.8;
    static final double MID_Y = HALF_H + 4.5;

    public SandwichShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.SANDWICH, skin, seed, scale, cls == null ? "titan" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 9071);
        double w = HALF_W * lerp(r, 0.96, 1.04);
        double h = HALF_H * lerp(r, 0.96, 1.04);
        double t = HALF_T * lerp(r, 0.96, 1.04);
        proportions = String.format("sandwich %.0fx%.0fx%.0f", 2 * w * s, 2 * h * s, 2 * t * s);

        Part body = part("body", null, new V(0, MID_Y, 0), null, 0, 0, 0, 0.35, true);
        body.sole = true;
        body.prims.add(
                Prim.form(
                        new V(0, MID_Y * s, 0),
                        new V((w + 5.2) * s, (h + 5.2) * s, (t + 1.2) * s),
                        (bx, by, bz) -> {
                            double x = bx / s, y = (by / s) - MID_Y, z = bz / s;
                            double az = Math.abs(z);
                            double ruff = 0.0;
                            if (az < 2.9) {
                                double wave =
                                        1.35 * Math.sin(x * 0.48 + y * 0.38 + z * 1.4)
                                                + 0.65 * Math.cos(x * 0.8 - y * 0.65);
                                ruff = (az > 1.7 ? 2.5 : az > 0.5 ? 2.1 : 1.9) + wave;
                            }
                            double ew = w + ruff, eh = h + ruff * 0.82;
                            double qx = Math.max(0, Math.abs(x) - (ew - 3.2));
                            double qy = Math.max(0, Math.abs(y) - (eh - 3.2));
                            double edge2d = Math.hypot(qx, qy) - 3.2;
                            double dz = az - t;
                            double box = Math.max(edge2d, dz);
                            if (edge2d > 0 && dz > 0) box = Math.hypot(edge2d, dz);
                            return box * s;
                        }));

        Part glasses =
                part(
                        "glasses",
                        body,
                        new V(0, MID_Y + 6.2, HALF_T),
                        new V(0, 0, 1),
                        0,
                        0,
                        0,
                        0.2,
                        false);
        glasses.rootLen = 0.0;
        glasses.rootR = 0.0;
        glasses.seat = 0.0;
        glasses.prims.add(
                Prim.form(
                        new V(0, (MID_Y + 6.2) * s, (HALF_T + 1.8) * s),
                        new V(12.5 * s, 5.2 * s, 2.6 * s),
                        (bx, by, bz) -> {
                            double x = bx / s, y = (by / s) - (MID_Y + 6.2), fz = (bz / s) - HALF_T;
                            return glassesSDF(x, y, fz) * s;
                        }));

        body.holds = "back";
        glasses.holds = "head";
        grow(body, (int) Math.ceil((MID_Y + h + 4.5) * s), (int) Math.floor((MID_Y - h - 4.5) * s));
        stripSurfaceGems(body);
    }

    private void stripSurfaceGems(Part body) {
        List<Long> drop = new ArrayList<>();
        List<Long> repaint = new ArrayList<>();
        for (Map.Entry<Long, String> e : body.blocks.entrySet()) {
            long k = e.getKey();
            Byte v = body.vox.get(k);
            if (v != null && (v == HINT || v == VINE || v == COVER)) {
                drop.add(k);
                continue;
            }
            String blk = e.getValue();
            if (blk != null && blk.startsWith("Rock_Crystal_")) {
                int x = kx(k), y = ky(k), z = kz(k);
                boolean exposed = false;
                for (int[] o :
                        new int[][] {
                            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                        }) {
                    if (!body.vox.containsKey(key(x + o[0], y + o[1], z + o[2]))) {
                        exposed = true;
                        break;
                    }
                }
                if (exposed) repaint.add(k);
            }
        }
        for (long k : drop) {
            body.blocks.remove(k);
            body.vox.remove(k);
            body.rot.remove(k);
        }
        for (long k : repaint) {
            body.blocks.put(k, "Rock_Sandstone");
            body.vox.put(k, SIDE);
        }
    }

    private static double glassesSDF(double x, double y, double fz) {
        if (fz < 0.2 || fz > 3.5 || Math.abs(y) > 5.0 || Math.abs(x) > 12.2) return 9.0;
        double lx = (Math.abs(x) - 4.8) / 4.4;
        double ly = y / 3.6;
        double rim = (Math.hypot(lx, ly) - 1.0) * 3.8;
        double bridge = Math.max(Math.abs(x) - 1.8, Math.abs(y - 0.3) - 1.1);
        double arm = Math.max(Math.abs(Math.abs(x) - 10.2) - 1.6, Math.abs(y - 0.4) - 0.9);
        double shape2d = Math.min(rim, Math.min(bridge, arm));
        boolean inLens = Math.hypot((Math.abs(x) - 4.8) / 2.85, y / 2.2) < 1.0;
        double front = inLens ? 2.15 : 3.05;
        double back = 0.65;
        return Math.max(shape2d, Math.max(fz - front, back - fz));
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("front filling seam", 0, 0, 1),
                new UndergroundChamber.Way("back filling seam", 0, 0, -1),
                new UndergroundChamber.Way("crust side", 1, 0, 0));
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        if (q.name.equals("glasses")) {
            double s = scale;
            double x = (bx + 0.5) / s;
            double y = (by - yShift + 0.5) / s - (MID_Y + 6.2);
            return paintGlasses(x, y);
        }
        if (layer == CORE) return null;
        double s = scale;
        double x = (bx + 0.5) / s;
        double y = (by - yShift + 0.5) / s - MID_Y;
        double z = (bz + 0.5) / s;
        double az = Math.abs(z);

        if (y <= -HALF_H + 1.5 && Math.abs(x) <= 9.8 && z >= 2.8 && z <= 6.8) {
            String stamp = paintKerpStamp(x, z);
            if (stamp != null) return stamp;
        }

        if (az < 2.8) {
            if (z >= 1.7) return u < 0.65 ? "Soil_Grass" : "Rock_Stone_Mossy";
            if (z >= 0.5) return u < 0.7 ? "Rock_Sandstone_Red" : "Soil_Sand_Red";
            if (z >= -0.7) return u < 0.65 ? "Soil_Sand" : "Rock_Sandstone";
            if (z >= -2.0) return u < 0.6 ? "Soil_Mud_Dry" : "Soil_Dirt_Dry";
            return u < 0.65 ? "Soil_Grass" : "Rock_Stone_Mossy";
        }

        boolean crust = Math.abs(x) > HALF_W - 2.2 || Math.abs(y) > HALF_H - 2.2;
        if (crust) {
            return u < 0.55 ? "Soil_Clay_Orange" : u < 0.85 ? "Rock_Sandstone_Red" : "Soil_Mud_Dry";
        }
        return u < 0.5 ? "Rock_Sandstone_White" : u < 0.85 ? "Rock_Sandstone" : "Soil_Sand";
    }

    private static final String[] KERP_FONT = {
        "#..#.####.###..###.", "#.#..#....#..#.#..#", "##...###..###..###.", "#.#..####.#..#.#..."
    };

    @Nullable
    private static String paintKerpStamp(double x, double z) {
        int col = (int) Math.floor(9.5 - x);
        int row = (int) Math.floor(z - 2.8);
        if (row < 0 || row >= KERP_FONT.length || col < 0 || col >= KERP_FONT[row].length())
            return null;
        return KERP_FONT[row].charAt(col) == '#' ? "Rock_Basalt" : null;
    }

    private static String paintGlasses(double x, double y) {
        double lx = (Math.abs(x) - 4.8) / 2.85;
        double ly = y / 2.2;
        if (Math.hypot(lx, ly) < 1.0) {
            if (Math.hypot(Math.abs(x) - 4.8 - 1.1, y - 0.9) < 0.85) return "Rock_Marble";
            return "Rock_Basalt";
        }
        return "Rock_Marble";
    }
}
