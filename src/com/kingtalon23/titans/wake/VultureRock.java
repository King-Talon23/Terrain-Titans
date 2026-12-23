package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class VultureRock {
    private static final double MS = 0.25;
    private static final String[] BANDS = {
        "Rock_Sandstone",
        "Rock_Sandstone",
        "Rock_Sandstone",
        "Rock_Sandstone_Red",
        "Rock_Sandstone_Red",
        "Rock_Sandstone_Red",
        "Rock_Sandstone",
        "Rock_Sandstone_White",
        "Rock_Sandstone_White",
        "Rock_Sandstone_Red",
        "Rock_Sandstone_Red",
        "Rock_Sandstone"
    };
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();

    private static int id(String n) {
        return Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    private final World w;
    private final TitanPart root;
    private final String who;
    private final List<TitanPart> on = new ArrayList<>();
    private final List<int[]> done = new ArrayList<>();
    private int gen;

    public VultureRock(World w, TitanPart root) {
        this.w = w;
        this.root = root;
        this.who = root.name;
    }

    public void paint() {
        SafeExecutor.on(
                w,
                () -> {
                    int g = ++gen;
                    if (!done.isEmpty() || root.dying != null) return;
                    List<int[]> todo = plan();
                    if (!todo.isEmpty())
                        TitanEngine.log(
                                "VULTURE "
                                        + who
                                        + ": asleep, "
                                        + todo.size()
                                        + " blocks of it turn to the mesa's rock");
                    step(g, todo, 0, false);
                });
    }

    public void unpaint() {
        SafeExecutor.on(
                w,
                () -> {
                    int g = ++gen;
                    List<int[]> back = new ArrayList<>(done);
                    done.clear();
                    if (!back.isEmpty())
                        TitanEngine.log(
                                "VULTURE "
                                        + who
                                        + ": awake, "
                                        + back.size()
                                        + " blocks of it as they were");
                    step(g, back, 0, true);
                });
    }

    private List<int[]> plan() {
        on.clear();
        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
            if (p.grid != null && TitanEngine.root(p) == root) on.add(p);
        List<int[]> cells = new ArrayList<>();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        double far = 0;
        Vector3d v = new Vector3d();
        for (int i = 0; i < on.size(); i++) {
            TitanPart p = on.get(i);
            Set<Long> own = new HashSet<>();
            Set<Integer> multi = new HashSet<>();
            for (TitanPart.Cell c : p.blocks) {
                own.add(TitanShape.key(c.x(), c.y(), c.z()));
                if (c.filler() != 0) multi.add(c.id());
            }
            for (TitanPart.Cell c : p.blocks) {
                if (c.filler() != 0 || multi.contains(c.id()) || p.isHeart(c.x(), c.y(), c.z()))
                    continue;
                boolean out = false;
                for (int[] d :
                        new int[][] {
                            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                        })
                    out |= !own.contains(TitanShape.key(c.x() + d[0], c.y() + d[1], c.z() + d[2]));
                if (!out) continue;
                String n = TitanEngine.blockName(c.id());
                if (n.startsWith("Plant_")) continue;
                p.rot.transform(
                                v.set(
                                        c.x() + 0.5 - p.pivot.x,
                                        c.y() + 0.5 - p.pivot.y,
                                        c.z() + 0.5 - p.pivot.z))
                        .add(p.pos);
                int y = (int) Math.floor(v.y);
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                far = Math.max(far, Math.hypot(v.x - root.pos.x, v.z - root.pos.z));
                cells.add(new int[] {i, c.x(), c.y(), c.z(), 0, c.rot(), y});
            }
        }
        if (cells.isEmpty()) return cells;
        int[] band = bands(lo, hi, far);
        for (int[] c : cells) c[6] = band[c[6] - lo];
        return cells;
    }

    private int[] bands(int lo, int hi, double far) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int[] out = new int[hi - lo + 1];
        int known = -1;
        for (int y = lo; y <= hi; y++) {
            Map<Integer, Integer> votes = new HashMap<>();
            for (int k = 0; k < 64; k++) {
                double a = k * 2.39996, r = far + 4 + 40 * ((k * 0.618034) % 1);
                int x = (int) Math.floor(root.pos.x + Math.cos(a) * r),
                        z = (int) Math.floor(root.pos.z + Math.sin(a) * r);
                if (!eye.at(x, y, z)) continue;
                int b = eye.blocks.get(x, y, z);
                if (b <= 0 || eye.blocks.getFiller(x, y, z) != 0) continue;
                String n = TitanEngine.blockName(b);
                if (!(n.startsWith("Rock_") || n.startsWith("Soil_"))
                        || n.startsWith("Rock_Crystal")
                        || n.startsWith("Rock_Gem")
                        || n.contains("Grass")) continue;
                votes.merge(b, 1, Integer::sum);
            }
            int best = 0, most = 0;
            for (var e : votes.entrySet())
                if (e.getValue() > most) {
                    most = e.getValue();
                    best = e.getKey();
                }
            out[y - lo] = most >= 2 ? best : 0;
            if (most >= 2) known = y;
        }
        for (int y = lo; y <= hi; y++)
            if (out[y - lo] == 0) out[y - lo] = id(BANDS[Math.floorMod(y, BANDS.length)]);
        TitanEngine.log(
                "VULTURE "
                        + who
                        + ": the slopes round it known up to y "
                        + known
                        + " of "
                        + lo
                        + " to "
                        + hi);
        return out;
    }

    private void step(int g, List<int[]> l, int from, boolean back) {
        if (g != gen) return;
        long t0 = System.nanoTime();
        int i = from;
        for (; i < l.size() && (System.nanoTime() - t0) / 1e6 < MS; i++) {
            int[] c = l.get(i);
            if (c[0] >= on.size()) continue;
            TitanPart p = on.get(c[0]);
            if (p.grid == null || root.dying != null) continue;
            Ref<ChunkStore> sec = p.sectionAt(c[1], c[2], c[3]);
            if (sec == null) continue;
            int now = p.blockAt(c[1], c[2], c[3]);
            if (back) {
                if (now == c[6] && c[4] > 0)
                    BlockOperations.setBlock(
                            p.grid,
                            sec,
                            c[1],
                            c[2],
                            c[3],
                            c[4],
                            BlockType.getAssetMap().getAsset(c[4]),
                            c[5],
                            0,
                            4);
                continue;
            }
            if (now <= 0 || now == c[6] || c[6] <= 0) continue;
            c[4] = now;
            if (BlockOperations.setBlock(
                    p.grid,
                    sec,
                    c[1],
                    c[2],
                    c[3],
                    c[6],
                    BlockType.getAssetMap().getAsset(c[6]),
                    0,
                    0,
                    4)) done.add(c);
        }
        if (i < l.size()) {
            int n = i;
            TitanEngine.later(w, 1, () -> step(g, l, n, back));
        }
    }
}
