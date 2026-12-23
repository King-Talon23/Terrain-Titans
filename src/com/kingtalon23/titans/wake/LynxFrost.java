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
import com.kingtalon23.titans.shape.LynxShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class LynxFrost {
    private static final double MS = 0.25;
    static final String[] SNOW = {"Soil_Snow"};
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();

    private static int id(String n) {
        return Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    private final World w;
    private final TitanPart root;
    private final String who, titan;
    private final long seed;
    private final double scale;
    private final List<TitanPart> on = new ArrayList<>();
    private final List<int[]> done = new ArrayList<>();
    private int gen;

    public LynxFrost(World w, TitanPart root, long seed, double scale) {
        this.w = w;
        this.root = root;
        this.who = root.name;
        this.seed = seed;
        this.scale = scale;
        titan = who.lastIndexOf('.') < 0 ? who : who.substring(0, who.lastIndexOf('.'));
    }

    public void paint(double windX, double windZ) {
        SafeExecutor.on(
                w,
                () -> {
                    int g = ++gen;
                    if (!done.isEmpty() || root.dying != null) return;
                    List<int[]> piles = new ArrayList<>();
                    List<int[]> todo = cells(windX, windZ, piles);
                    if (!piles.isEmpty()) {
                        TitanEngine.log(
                                "LYNX "
                                        + who
                                        + ": "
                                        + piles.size()
                                        + " blocks of snow drift against it");
                        VolcanoCrust.lay(w, titan, piles, SNOW);
                    }
                    if (!todo.isEmpty())
                        TitanEngine.log(
                                "LYNX "
                                        + who
                                        + ": asleep, "
                                        + todo.size()
                                        + " blocks of it frost over");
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
                                "LYNX "
                                        + who
                                        + ": awake, "
                                        + back.size()
                                        + " blocks of it as they were");
                    step(g, back, 0, true);
                    VolcanoCrust.lift(w, titan);
                });
    }

    private static final int[][] OPEN = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, -1}};

    private List<int[]> cells(double windX, double windZ, List<int[]> piles) {
        on.clear();
        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
            if (p.grid != null && TitanEngine.root(p) == root) on.add(p);
        Map<Long, int[]> own = new HashMap<>();
        Map<Long, String> block = new HashMap<>(), part = new HashMap<>();
        Vector3d v = new Vector3d();
        for (int i = 0; i < on.size(); i++) {
            TitanPart p = on.get(i);
            String pn = p.name.substring(p.name.lastIndexOf('.') + 1);
            Set<Integer> multi = new HashSet<>();
            for (TitanPart.Cell c : p.blocks) if (c.filler() != 0) multi.add(c.id());
            for (TitanPart.Cell c : p.blocks) {
                if (c.filler() != 0 || multi.contains(c.id()) || p.isHeart(c.x(), c.y(), c.z()))
                    continue;
                String n = TitanEngine.blockName(c.id());
                if (n == null) continue;
                p.rot.transform(
                                v.set(
                                        c.x() + 0.5 - p.pivot.x,
                                        c.y() + 0.5 - p.pivot.y,
                                        c.z() + 0.5 - p.pivot.z))
                        .add(p.pos);
                long k =
                        TitanShape.key(
                                (int) Math.floor(v.x),
                                (int) Math.floor(v.y),
                                (int) Math.floor(v.z));
                if (own.putIfAbsent(k, new int[] {i, c.x(), c.y(), c.z(), 0, c.rot(), 0}) == null) {
                    block.put(k, n);
                    part.put(k, pn);
                }
            }
        }
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Map<Long, Integer> top = new HashMap<>();
        for (long k : own.keySet())
            top.merge(
                    TitanShape.key(TitanShape.kx(k), 0, TitanShape.kz(k)),
                    TitanShape.ky(k),
                    Math::max);
        Set<Long> bare = new HashSet<>();
        for (Map.Entry<Long, Integer> t : top.entrySet()) {
            long k =
                    TitanShape.key(
                            TitanShape.kx(t.getKey()), t.getValue(), TitanShape.kz(t.getKey()));
            if (LynxShape.DARK.equals(block.get(k)) && "head".equals(part.get(k)))
                bare.add(t.getKey());
        }
        int hi = Integer.MIN_VALUE;
        for (int y : top.values()) hi = Math.max(hi, y);
        final int from = hi + 2;
        Map<Long, Integer> known = new HashMap<>();
        java.util.function.IntBinaryOperator ground =
                (x, z) ->
                        known.computeIfAbsent(
                                TitanShape.key(x, 0, z),
                                kk -> {
                                    for (int y = from; y > from - 60; y--) {
                                        if (!eye.at(x, y, z)) return Integer.MAX_VALUE / 2;
                                        int id = eye.blocks.get(x, y, z);
                                        if (id > 0 && TitanEngine.isSolid(id)) return y;
                                    }
                                    return Integer.MAX_VALUE / 2;
                                });
        Set<Long> snow = new HashSet<>();
        for (int[] c : LynxDrift.drift(top, bare, ground, windX, windZ, scale, seed)) {
            if (c[1] > 4000 || own.containsKey(TitanShape.key(c[0], c[1], c[2]))) continue;
            piles.add(c);
            snow.add(TitanShape.key(c[0], c[1], c[2]));
        }
        int frost = id("Soil_Snow");
        List<int[]> todo = new ArrayList<>();
        if (frost <= 0) return todo;
        for (Map.Entry<Long, int[]> e : own.entrySet()) {
            long k = e.getKey();
            String n = block.get(k);
            if (n.equals("Soil_Snow") || n.startsWith("Plant_") || n.startsWith("Rock_Crystal_"))
                continue;
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            long col = TitanShape.key(x, 0, z);
            if (bare.contains(col) && top.get(col) - y < 4) continue;
            boolean open = false;
            for (int[] d : OPEN) {
                long nb = TitanShape.key(x + d[0], y + d[1], z + d[2]);
                if (own.containsKey(nb) || snow.contains(nb)) continue;
                if (eye.at(x + d[0], y + d[1], z + d[2])
                        && eye.blocks.get(x + d[0], y + d[1], z + d[2]) == 0) {
                    open = true;
                    break;
                }
            }
            if (open) {
                int[] c = e.getValue();
                c[6] = frost;
                todo.add(c);
            }
        }
        return todo;
    }

    private void step(int g, List<int[]> l, int from, boolean back) {
        if (g != gen) return;
        long t0 = System.nanoTime();
        int i = from;
        for (; i < l.size() && (System.nanoTime() - t0) / 1e6 < MS; i++) {
            int[] c = l.get(i);
            if (c[0] >= on.size()) continue;
            TitanPart p = on.get(c[0]);
            if (p.grid == null || root.dying != null && !back) continue;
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
            if (now <= 0 || now == c[6]) continue;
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
