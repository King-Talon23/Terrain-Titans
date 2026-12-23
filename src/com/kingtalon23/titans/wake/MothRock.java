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
import com.kingtalon23.titans.shape.MothShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class MothRock {
    private static final double MS = 0.25;
    static final String ASH = "Soil_Ash", SLATE = "Rock_Slate";
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();

    private static int id(String n) {
        return Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    record Cell(int x, int y, int z, String block, String part, Object ref) {}

    static Map<Cell, String> plan(List<Cell> cells, double scale, long seed) {
        Map<Cell, String> out = new HashMap<>();
        Set<Long> own = new HashSet<>();
        Map<Long, Cell> top = new HashMap<>();
        for (Cell c : cells) {
            own.add(TitanShape.key(c.x(), c.y(), c.z()));
            long k = TitanShape.key(c.x(), 0, c.z());
            Cell t = top.get(k);
            if (t == null || c.y() > t.y()) top.put(k, c);
        }
        TitanShape.Noise nz = new TitanShape.Noise(seed * 31 + 7);
        double q = Math.sqrt(scale);
        int R = (int) Math.ceil(7 * q);
        Map<Long, Double> edge = new HashMap<>();
        for (long k : top.keySet()) {
            int x = TitanShape.kx(k), z = TitanShape.kz(k);
            double best = R + 1;
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d < best && !top.containsKey(TitanShape.key(x + dx, 0, z + dz))) best = d;
                }
            edge.put(k, best);
        }
        for (Cell c : cells) {
            String b = c.block();
            if (b.startsWith("Plant_") || b.startsWith("Rubble_")) continue;
            boolean open = false;
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, -1}})
                open |= !own.contains(TitanShape.key(c.x() + d[0], c.y() + d[1], c.z() + d[2]));
            if (!open) continue;
            if (b.startsWith("Rock_Crystal_") || b.equals(MothShape.EYE) || b.contains("Cracked")) {
                out.put(c, SLATE);
                continue;
            }
            if (b.startsWith("Wood_")) continue;
            long k = TitanShape.key(c.x(), 0, c.z());
            Cell t = top.get(k);
            if (c.y() < t.y() - 3) continue;
            String p = t.part();
            boolean gap =
                    !(p.startsWith("wing_")
                            || p.equals("body")
                            || p.equals("head")
                            || p.startsWith("antenna_"));
            double w = (1.6 + 3.6 * (0.5 + 0.5 * nz.fbm(c.x() / 8.0, 3, c.z() / 8.0, 2))) * q;
            if (gap || edge.get(k) <= w) out.put(c, ASH);
        }
        return out;
    }

    static List<int[]> drift(
            List<Cell> cells,
            java.util.function.IntBinaryOperator ground,
            double scale,
            long seed) {
        Map<Long, Integer> top = new HashMap<>();
        for (Cell c : cells) top.merge(TitanShape.key(c.x(), 0, c.z()), c.y(), Math::max);
        TitanShape.Noise nz = new TitanShape.Noise(seed * 31 + 11);
        double q = Math.sqrt(scale);
        int R = (int) Math.ceil(10 * q);
        Map<Long, Double> pile = new HashMap<>();
        for (Map.Entry<Long, Integer> e : top.entrySet()) {
            int mx = TitanShape.kx(e.getKey()), mz = TitanShape.kz(e.getKey());
            double t = e.getValue() - 0.5;
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d > R) continue;
                    int x = mx + dx, z = mz + dz;
                    double k = 0.55 + 0.45 * (0.5 + 0.5 * nz.fbm(x / 9.0, 1, z / 9.0, 2)),
                            h = t - k * d;
                    pile.merge(TitanShape.key(x, 0, z), h, Math::max);
                }
        }
        List<int[]> out = new ArrayList<>();
        for (Map.Entry<Long, Double> e : pile.entrySet()) {
            int x = TitanShape.kx(e.getKey()), z = TitanShape.kz(e.getKey());
            Integer own = top.get(e.getKey());
            double h = e.getValue();
            if (own != null) {
                if (h >= own + 1 && nz.u(x, 5, z) < 0.35) out.add(new int[] {x, own + 1, z});
                continue;
            }
            int g = ground.applyAsInt(x, z);
            for (int y = g + 1; y <= (int) Math.floor(h); y++) out.add(new int[] {x, y, z});
        }
        return out;
    }

    private final World w;
    private final TitanPart root;
    private final String who;
    private final long seed;
    private final double scale;
    private final List<TitanPart> on = new ArrayList<>();
    private final List<int[]> done = new ArrayList<>();
    private int gen;

    public MothRock(World w, TitanPart root, long seed, double scale) {
        this.w = w;
        this.root = root;
        this.who = root.name;
        this.seed = seed;
        this.scale = scale;
        titan = who.lastIndexOf('.') < 0 ? who : who.substring(0, who.lastIndexOf('.'));
    }

    public void paint() {
        SafeExecutor.on(
                w,
                () -> {
                    int g = ++gen;
                    if (!done.isEmpty() || root.dying != null) return;
                    List<int[]> todo = cells();
                    if (!todo.isEmpty())
                        TitanEngine.log(
                                "MOTH "
                                        + who
                                        + ": asleep, ash drifts over "
                                        + todo.size()
                                        + " blocks of it");
                    step(g, todo, 0, false);
                    if (!piles.isEmpty()) {
                        TitanEngine.log(
                                "MOTH "
                                        + who
                                        + ": "
                                        + piles.size()
                                        + " blocks of ash drift against it");
                        VolcanoCrust.lay(w, titan, piles);
                    }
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
                                "MOTH "
                                        + who
                                        + ": awake, "
                                        + back.size()
                                        + " blocks of it as they were");
                    step(g, back, 0, true);
                    VolcanoCrust.lift(w, titan);
                });
    }

    private List<int[]> piles = new ArrayList<>();
    private String titan = "";

    private List<int[]> cells() {
        on.clear();
        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
            if (p.grid != null && TitanEngine.root(p) == root) on.add(p);
        List<Cell> all = new ArrayList<>();
        Vector3d v = new Vector3d();
        for (int i = 0; i < on.size(); i++) {
            TitanPart p = on.get(i);
            String part = p.name.substring(p.name.lastIndexOf('.') + 1);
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
                all.add(
                        new Cell(
                                (int) Math.floor(v.x),
                                (int) Math.floor(v.y),
                                (int) Math.floor(v.z),
                                n,
                                part,
                                new int[] {i, c.x(), c.y(), c.z(), 0, c.rot(), 0}));
            }
        }
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int hi = Integer.MIN_VALUE;
        for (Cell c : all) hi = Math.max(hi, c.y());
        final int from = hi + 2;
        Map<Long, Integer> known = new HashMap<>();
        piles =
                drift(
                        all,
                        (x, z) ->
                                known.computeIfAbsent(
                                        TitanShape.key(x, 0, z),
                                        k -> {
                                            for (int y = from; y > from - 60; y--) {
                                                if (!eye.at(x, y, z)) return Integer.MAX_VALUE / 2;
                                                int id = eye.blocks.get(x, y, z);
                                                if (id > 0 && TitanEngine.isSolid(id)) return y;
                                            }
                                            return Integer.MAX_VALUE / 2;
                                        }),
                        scale,
                        seed);
        List<int[]> todo = new ArrayList<>();
        for (Map.Entry<Cell, String> e : plan(all, scale, seed).entrySet()) {
            int[] c = (int[]) e.getKey().ref();
            c[6] = id(e.getValue());
            if (c[6] > 0) todo.add(c);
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
