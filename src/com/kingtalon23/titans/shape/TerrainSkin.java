package com.kingtalon23.titans.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TerrainSkin {
    private TerrainSkin() {}

    public static TitanSkin fromWorld(
            World w, TitanSkin base, int ox, int oy, int oz, double scale) {
        if (w == null || base == null || base.raw == null) return base;
        boolean wasVoid = base.corrupted;
        TitanSkin src =
                wasVoid && base.id.endsWith("_void")
                        ? TitanSkin.ALL.get(base.id.substring(0, base.id.length() - 5))
                        : base;
        if (src == null) src = base;

        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Map<String, Integer> topCounts = new HashMap<>(),
                subCounts = new HashMap<>(),
                rockCounts = new HashMap<>();
        int r = (int) Math.max(10, Math.min(24, Math.round(16 * scale)));
        int yHi = Math.min(315, oy + 32), yLo = Math.max(4, oy - 28);

        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                int x = ox + dx, z = oz + dz;
                int surfY = Integer.MIN_VALUE;
                for (int y = yHi; y >= yLo; y--) {
                    if (!eye.at(x, y, z)) continue;
                    int id = eye.blocks.get(x, y, z);
                    if (id <= 0 || !TitanEngine.isSolid(id)) continue;
                    String name = TitanEngine.blockName(id);
                    if (skipTerrain(name)) continue;
                    surfY = y;
                    topCounts.merge(name, 1, Integer::sum);
                    break;
                }
                if (surfY == Integer.MIN_VALUE) continue;
                for (int d = 1; d <= 12; d++) {
                    int y = surfY - d;
                    if (y < 2 || !eye.at(x, y, z)) continue;
                    int id = eye.blocks.get(x, y, z);
                    if (id <= 0 || !TitanEngine.isSolid(id)) continue;
                    String name = TitanEngine.blockName(id);
                    if (skipTerrain(name)) continue;
                    if (d <= 3) subCounts.merge(name, 1, Integer::sum);
                    else rockCounts.merge(name, 1, Integer::sum);
                }
            }
        }

        if (topCounts.isEmpty() && rockCounts.isEmpty()) return base;

        JsonObject o = src.raw.deepCopy();
        o.remove("coats");
        o.addProperty("id", src.id + "_live");

        if (!topCounts.isEmpty()) {
            JsonObject topObj =
                    o.has("top") && o.get("top").isJsonObject()
                            ? o.getAsJsonObject("top")
                            : new JsonObject();
            topObj.add("blocks", toPairs(topCounts, 5));
            o.add("top", topObj);
        }
        if (!subCounts.isEmpty()) {
            JsonObject subObj =
                    o.has("subsurface") && o.get("subsurface").isJsonObject()
                            ? o.getAsJsonObject("subsurface")
                            : new JsonObject();
            subObj.add("blocks", toPairs(subCounts, 4));
            o.add("subsurface", subObj);
        }
        Map<String, Integer> deep = rockCounts.isEmpty() ? subCounts : rockCounts;
        if (!deep.isEmpty()) {
            JsonObject sideObj =
                    o.has("side") && o.get("side").isJsonObject()
                            ? o.getAsJsonObject("side")
                            : new JsonObject();
            sideObj.add("blocks", toPairs(deep, 5));
            o.add("side", sideObj);

            JsonObject coreObj =
                    o.has("core") && o.get("core").isJsonObject()
                            ? o.getAsJsonObject("core")
                            : new JsonObject();
            coreObj.add("blocks", toPairs(deep, 4));
            o.add("core", coreObj);
        }

        int tint = TitanEngine.worldTint(w, ox, oz);
        if (tint != 0) o.addProperty("tint", String.format("#%06X", tint & 0xFFFFFF));

        TitanSkin sampled = TitanSkin.parse(o);
        sampled.liveTerrain = true;
        TitanSkin out = wasVoid ? TitanSkin.voidCorrupt(sampled) : sampled;
        out.liveTerrain = true;
        return out;
    }

    private static boolean skipTerrain(String name) {
        if (name == null || name.isEmpty()) return true;
        return name.startsWith("Wood_")
                || name.startsWith("Plant_")
                || name.startsWith("Fluid_")
                || name.contains("Leaves")
                || name.contains("Plank")
                || name.contains("Brick")
                || name.contains("Roof")
                || name.contains("Door")
                || name.contains("Chest")
                || name.contains("Fence")
                || name.contains("Wall")
                || name.contains("Torch")
                || name.contains("Lantern")
                || name.contains("Bed")
                || name.startsWith("Titan_Core");
    }

    private static JsonArray toPairs(Map<String, Integer> counts, int maxKinds) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(counts.entrySet());
        list.sort(
                Comparator.comparingInt((Map.Entry<String, Integer> e) -> e.getValue()).reversed());
        JsonArray arr = new JsonArray();
        for (int i = 0; i < Math.min(maxKinds, list.size()); i++) {
            JsonArray pair = new JsonArray();
            pair.add(list.get(i).getKey());
            pair.add(list.get(i).getValue());
            arr.add(pair);
        }
        return arr;
    }

    public static int dressAndCarveLand(
            World w, List<TitanSpawner.Built> built, TitanShape g, Vector3d at, Quaterniond rot) {
        if (built == null
                || built.isEmpty()
                || g.kind.flies()
                || g.kind.swims()
                || g.kind.sands()
                || g.kind.deep()
                || g.kind.winds()) return 0;
        TitanSpawner.Built torso = built.get(0);
        if (torso.map == null || torso.map.isEmpty()) return 0;

        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        Map<Long, Integer> highestLocalY = new HashMap<>();
        for (TitanPart.Cell c : torso.map) {
            long col = ((long) c.x() << 32) | (c.z() & 0xFFFFFFFFL);
            highestLocalY.merge(col, c.y(), Math::max);
        }

        Vector3d tmp = new Vector3d();
        Map<Long, TitanPart.Cell> byLocal = new HashMap<>(torso.map.size() * 2);
        for (TitanPart.Cell c : torso.map) byLocal.put(TitanShape.key(c.x(), c.y(), c.z()), c);

        int carved = 0;
        List<int[]> removedWorld = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : highestLocalY.entrySet()) {
            int lx = (int) (e.getKey() >> 32), lz = (int) (long) e.getKey(), ly = e.getValue();
            int mx = lx + torso.min[0], my = ly + torso.min[1], mz = lz + torso.min[2];
            rot.transform(tmp.set(mx + 0.5, my + 0.5, mz + 0.5)).add(at);
            int wx = (int) Math.floor(tmp.x), wz = (int) Math.floor(tmp.z);
            double top =
                    TitanEngine.groundTop(
                            w, wx, wz, (int) Math.floor(at.y) + 28, (int) Math.floor(at.y) - 24);
            if (Double.isNaN(top)) continue;
            int wy = (int) Math.floor(top) - 1;
            if (wy < 4 || !eye.at(wx, wy, wz)) continue;
            int wid = eye.blocks.get(wx, wy, wz);
            if (wid <= 0 || !TitanEngine.isSolid(wid) || !land.breaks(wx, wy, wz, wid)) continue;
            String wname = TitanEngine.blockName(wid);
            if (skipTerrain(wname)) continue;

            long lk = TitanShape.key(lx, ly, lz);
            TitanPart.Cell cur = byLocal.get(lk);
            if (cur != null && cur.filler() == 0 && !isHeartCell(torso, lx, ly, lz)) {
                byLocal.put(
                        lk,
                        new TitanPart.Cell(
                                lx, ly, lz, wid, eye.blocks.getRotationIndex(wx, wy, wz), 0));
                carved++;
            }
        }
        torso.map = new ArrayList<>(byLocal.values());
        return carved;
    }

    private static boolean isHeartCell(TitanSpawner.Built b, int lx, int ly, int lz) {
        for (var h : b.heart) if (h.x == lx && h.y == ly && h.z == lz) return true;
        return false;
    }
}
