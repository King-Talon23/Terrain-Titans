package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealthSection;
import com.hypixel.hytale.server.core.modules.interaction.BlockHarvestUtils;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.RedwoodWalker;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.RedwoodShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

public final class RedwoodRoots {
    static final class Mark {
        String who;
        double cx, cz, away;
        boolean gone;
        List<int[]> cells = new ArrayList<>();
    }

    private interface Job {
        int work(World w, int left, long t0, double ms, boolean[] done);
    }

    private static final class Den {
        final List<Mark> scars = new ArrayList<>();
        final ArrayDeque<Job> jobs = new ArrayDeque<>();
        final Map<String, double[]> seen = new HashMap<>();
        long now;
        boolean loaded, dirty;
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();
    private static final Set<World> looked = ConcurrentHashMap.newKeySet();

    private static Den den(World w) {
        return dens.computeIfAbsent(w, q -> new Den());
    }

    private static double n(String k, double d) {
        return RedwoodWalker.n(k, d);
    }

    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new TreeSet<>();

    private static int id(String name) {
        return Math.max(0, TitanSpawner.blockId(name, ids, missing));
    }

    static final String DIRT = "Soil_Dirt_Cold",
            ROOTS = "Wood_Redwood_Roots",
            BURNT = "Wood_Burnt_Trunk";

    static void seen(World w, String who, double x, double z, double reach) {
        Den d = den(w);
        d.seen.put(who, new double[] {x, z, reach, d.now});
    }

    static void crater(World w, String who, Vector3d foot, double r, long seed) {
        Den d = den(w);
        load(w, d);
        if (TitanCombatController.nearSpawn(w, foot)
                || PlayerClaimTracker.lives(w, foot.x, foot.z, r + n("fromBases", 12)) != null) {
            TitanEngine.log(
                    "REDWOOD "
                            + who
                            + ": no crater at "
                            + TitanEngine.formatVector(foot)
                            + " (near the spawn or somebody's home)");
            return;
        }
        Mark m = new Mark();
        m.who = who;
        m.cx = foot.x;
        m.cz = foot.z;
        d.scars.add(m);
        d.dirty = true;
        d.jobs.add(digs(m, foot, r, seed));
    }

    public static void clear(World w) {
        Den d = den(w);
        load(w, d);
        int n = 0;
        for (Mark m : d.scars)
            if (!m.gone) {
                m.gone = true;
                d.jobs.add(restores(m, d));
                n++;
            }
        d.scars.clear();
        d.dirty = true;
        if (n > 0) TitanEngine.log("REDWOOD: cleared, " + n + " craters put back");
    }

    public static void tick(World w) {
        Den d = dens.get(w);
        if (d == null) {
            if (!looked.add(w) || !Files.exists(file(w))) return;
            d = den(w);
        }
        d.now++;
        load(w, d);
        if (d.now % 30 == 0)
            for (Mark m : new ArrayList<>(d.scars)) {
                if (m.gone) {
                    d.scars.remove(m);
                    continue;
                }
                double[] s = d.seen.get(m.who);
                boolean near =
                        s != null
                                && d.now - s[3] < 60
                                && Math.hypot(s[0] - m.cx, s[1] - m.cz) < s[2] + 30;
                if (near) {
                    if (m.away > 0) {
                        m.away = 0;
                        d.dirty = true;
                    }
                    continue;
                }
                m.away += 1;
                if (m.away > n("refill", 600)) {
                    m.gone = true;
                    d.jobs.add(restores(m, d));
                    d.dirty = true;
                    TitanEngine.log(
                            String.format(
                                    "REDWOOD %s: the crater at %.0f %.0f has filled in",
                                    m.who, m.cx, m.cz));
                } else if (d.now % 1800 == 0) d.dirty = true;
            }
        long t0 = System.nanoTime();
        int per = (int) n("perTick", 200), done = 0;
        double ms = n("ms", 1.5);
        boolean[] fin = new boolean[1];
        while (!d.jobs.isEmpty() && done < per && (System.nanoTime() - t0) / 1e6 < ms) {
            fin[0] = false;
            done += d.jobs.peek().work(w, per - done, t0, ms, fin);
            if (fin[0]) {
                d.jobs.poll();
                d.dirty = true;
            }
        }
        if (d.dirty && d.now % 60 == 0) {
            d.dirty = false;
            write(w, d);
        }
    }

    private static boolean natural(World w, int x, int y, int z, int id) {
        if (id <= 0) return id == 0;
        if (PlayerClaimTracker.put(w).at(x, y, z, id)) return false;
        String nm = TitanEngine.blockName(id);
        return nm.startsWith("Soil_")
                || nm.startsWith("Rock_")
                || nm.startsWith("Plant_Grass")
                || nm.startsWith("Plant_Flower")
                || nm.startsWith("Plant_Fern")
                || nm.startsWith("Plant_Bush")
                || nm.startsWith("Rubble_");
    }

    private static Job digs(Mark m, Vector3d foot, double r, long seed) {
        Random rng = new Random(seed * 131 + (long) foot.x * 31 + (long) foot.z);
        int R = (int) Math.ceil(r + 3),
                fx = (int) Math.floor(foot.x),
                fz = (int) Math.floor(foot.z);
        double[] rootA = new double[5 + rng.nextInt(3)];
        for (int i = 0; i < rootA.length; i++) rootA[i] = rng.nextDouble() * Math.PI * 2;
        List<int[]> cols = new ArrayList<>();
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++)
                if (x * x + z * z <= R * R) cols.add(new int[] {fx + x, fz + z});
        cols.sort((a, b) ->
                Double.compare(
                        Math.hypot(a[0] - foot.x, a[1] - foot.z),
                        Math.hypot(b[0] - foot.x, b[1] - foot.z)));
        int dirt = id(DIRT), roots = id(ROOTS);
        return new Job() {
            int i;

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                BurrowController.Put made = PlayerClaimTracker.put(w);
                int n = 0;
                while (i < cols.size() && n < left && (System.nanoTime() - t0) / 1e6 < ms) {
                    int[] c = cols.get(i++);
                    int x = c[0], z = c[1];
                    double g = TitanEngine.groundTop(w, x, z, (int) foot.y + 10, (int) foot.y - 12);
                    if (Double.isNaN(g)) continue;
                    int top = (int) g - 1;
                    double dist = Math.hypot(x + 0.5 - foot.x, z + 0.5 - foot.z), u = dist / r;
                    if (u < 1) {
                        int deep =
                                (int)
                                        Math.round(
                                                0.45 * r * (1 - u * u)
                                                        + 0.4 * (rng.nextDouble() - 0.5));
                        double a = Math.atan2(z + 0.5 - foot.z, x + 0.5 - foot.x);
                        boolean root = false;
                        for (double ra : rootA)
                            if (Math.abs(KinematicRig.wrap(a - ra)) * dist < 0.9) root = true;
                        for (int y = top + 2; y > top - deep; y--) {
                            int now = eye.at(x, y, z) ? eye.blocks.get(x, y, z) : -1;
                            if (now < 0 || now == 0 || !natural(w, x, y, z, now)) continue;
                            if (put(
                                    w,
                                    eye,
                                    made,
                                    m,
                                    x,
                                    y,
                                    z,
                                    root && y == top - deep + 1 && u > 0.35 ? roots : 0)) n++;
                        }
                        int floor = top - deep;
                        if (deep > 0
                                && eye.at(x, floor, z)
                                && natural(w, x, floor, z, eye.blocks.get(x, floor, z))
                                && eye.blocks.get(x, floor, z) != 0)
                            if (put(w, eye, made, m, x, floor, z, dirt)) n++;
                    } else if (u < 1 + 2.5 / r) {
                        int high =
                                (int)
                                        Math.round(
                                                2 * (1 - (dist - r) / 2.5)
                                                        + 0.6 * rng.nextDouble());
                        for (int y = top + 1; y <= top + high; y++) {
                            int now = eye.at(x, y, z) ? eye.blocks.get(x, y, z) : -1;
                            if (now != 0
                                    && !(now > 0
                                            && TitanEngine.blockName(now)
                                                    .startsWith("Plant_Grass"))) break;
                            if (put(
                                    w,
                                    eye,
                                    made,
                                    m,
                                    x,
                                    y,
                                    z,
                                    rng.nextDouble() < 0.08 ? roots : dirt)) n++;
                        }
                    }
                }
                if (i >= cols.size()) {
                    fin[0] = true;
                    TitanEngine.log(
                            String.format(
                                    "REDWOOD %s: crater at %.0f %.0f, %d blocks",
                                    m.who, m.cx, m.cz, m.cells.size()));
                }
                return Math.max(1, n);
            }
        };
    }

    private static boolean put(
            World w,
            SleepingTitanManager.Eye eye,
            BurrowController.Put made,
            Mark m,
            int x,
            int y,
            int z,
            int want) {
        if (!eye.at(x, y, z)) return false;
        int now = eye.blocks.get(x, y, z);
        if (now == want
                || eye.blocks.getFiller(x, y, z) != 0
                || eye.extra(x, y, z)
                || now != 0 && made.at(x, y, z, now)) return false;
        int rot = eye.blocks.getRotationIndex(x, y, z);
        if (!BlockReleaseQueue.set(w, x, y, z, now, want, 0, 0, BlockReleaseQueue.SILENT | 8))
            return false;
        m.cells.add(new int[] {x, y, z, now, rot, want, 0});
        return true;
    }

    private static Job restores(Mark m, Den d) {
        return new Job() {
            int i = m.cells.size() - 1, n0;

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                int n = 0;
                while (i >= 0 && n < left && (System.nanoTime() - t0) / 1e6 < ms) {
                    int[] c = m.cells.get(i);
                    if (!eye.at(c[0], c[1], c[2])) {
                        if (++n0 > 200) i--;
                        return Math.max(1, n);
                    }
                    int now = eye.blocks.get(c[0], c[1], c[2]);
                    if (now == c[5]
                            && (now != c[3]
                                    || eye.blocks.getRotationIndex(c[0], c[1], c[2]) != c[4])) {
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                now,
                                c[3],
                                c[4],
                                0,
                                BlockReleaseQueue.SILENT | 8);
                        n++;
                    }
                    i--;
                }
                if (i < 0) {
                    fin[0] = true;
                    d.dirty = true;
                }
                return Math.max(1, n);
            }
        };
    }

    private static final class Saved {
        List<Mark> scars = new ArrayList<>();
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-redwood.json");
    }

    private static void write(World w, Den d) {
        try {
            Saved s = new Saved();
            for (Mark m : d.scars) if (!m.gone) s.scars.add(m);
            Path f = file(w);
            if (s.scars.isEmpty()) {
                Files.deleteIfExists(f);
                return;
            }
            Path t = f.resolveSibling(f.getFileName() + ".new");
            Files.writeString(t, new Gson().toJson(s));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            TitanEngine.log("REDWOOD: could not write " + file(w) + ": " + e);
        }
    }

    private static void load(World w, Den d) {
        if (d.loaded) return;
        d.loaded = true;
        try {
            if (!Files.exists(file(w))) return;
            Saved s = new Gson().fromJson(Files.readString(file(w)), Saved.class);
            if (s == null) return;
            d.scars.addAll(s.scars);
            TitanEngine.log(
                    String.format("REDWOOD: %d craters from before the last stop", d.scars.size()));
        } catch (Exception e) {
            TitanEngine.log("REDWOOD: could not read " + file(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) write(e.getKey(), e.getValue());
    }

    public static final class Live implements RedwoodWalker.Land {
        private final World w;
        private final TitanPart root;
        private final RedwoodWalker k;

        public Live(World w, TitanPart root, RedwoodWalker k) {
            this.w = w;
            this.root = root;
            this.k = k;
        }

        private Store<EntityStore> es() {
            return w.getEntityStore().getStore();
        }

        @Override
        public void uproot(Vector3d foot, double r) {
            Vector3d f = new Vector3d(foot);
            SafeExecutor.on(w, () -> crater(w, root.name, f, r, k.shape.seed));
        }

        @Override
        public void effect(String kind, Vector3d at, double power) {
            Vector3d a = new Vector3d(at);
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.effect(
                                    es(),
                                    kind,
                                    a,
                                    power,
                                    k.scale,
                                    root.name,
                                    root.className,
                                    1,
                                    root));
        }

        @Override
        public void dust(String kind, Vector3d at, double size) {
            Vector3d a = new Vector3d(at);
            SafeExecutor.on(w, () -> SleepingTitanManager.dust(es(), kind, a, size));
        }

        @Override
        public void seen(double x, double z, double reach) {
            SafeExecutor.on(w, () -> RedwoodRoots.seen(w, root.name, x, z, reach));
        }

        @Override
        public boolean fire(Vector3d at, double r) {
            int R = (int) Math.ceil(r),
                    cx = (int) Math.floor(at.x),
                    cz = (int) Math.floor(at.z),
                    cy = (int) Math.floor(at.y);
            for (int x = -R; x <= R; x += 2)
                for (int z = -R; z <= R; z += 2)
                    for (int y = -1; y <= 2; y++)
                        if (burning(w, cx + x, cy + y, cz + z)) return true;
            return false;
        }

        @Override
        public void burns(String part, Vector3d at, double r, double hp) {
            Vector3d a = new Vector3d(at);
            SafeExecutor.on(
                    w,
                    () -> {
                        for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
                            if (p.grid == null
                                    || TitanEngine.root(p) != root
                                    || !p.name.endsWith("." + part)) continue;
                            TitanPartDamageHandler.SelfHit h =
                                    TitanPartDamageHandler.hurtOwn(es(), p, a, r, hp);
                            if (h.touched() > 0)
                                TitanEngine.log(
                                        String.format(
                                                "REDWOOD %s: fire burns its %s, %.0f HP",
                                                root.name, part, h.hp()));
                            blacken(p, a, r);
                        }
                        SleepingTitanManager.effect(
                                es(),
                                "burn",
                                a,
                                0.5,
                                k.scale,
                                root.name,
                                root.className,
                                0.5,
                                root);
                    });
        }

        @Override
        public void scorch(TitanPart p, Vector3i at, double r) {
            Vector3d a =
                    p.rot.transform(new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5).sub(p.pivot))
                            .add(p.pos);
            SafeExecutor.on(
                    w,
                    () -> {
                        blacken(p, a, r);
                        SleepingTitanManager.effect(
                                es(),
                                "burn",
                                a,
                                0.6,
                                k.scale,
                                root.name,
                                root.className,
                                0.5,
                                root);
                    });
        }

        private void blacken(TitanPart p, Vector3d a, double r) {
            if (p.grid == null) return;
            int burnt = id(BURNT);
            if (burnt <= 0) return;
            Vector3d l =
                    new org.joml.Quaterniond(p.rot)
                            .conjugate()
                            .transform(new Vector3d(a).sub(p.pos))
                            .add(p.pivot);
            int R = (int) Math.ceil(r);
            for (int x = -R; x <= R; x++)
                for (int y = -R; y <= R; y++)
                    for (int z = -R; z <= R; z++) {
                        if (x * x + y * y + z * z > r * r) continue;
                        int gx = (int) Math.floor(l.x) + x,
                                gy = (int) Math.floor(l.y) + y,
                                gz = (int) Math.floor(l.z) + z;
                        int now = p.blockAt(gx, gy, gz);
                        if (now <= 0 || !RedwoodShape.bark(TitanEngine.blockName(now))) continue;
                        Ref<ChunkStore> sec = p.sectionAt(gx, gy, gz);
                        if (sec == null) continue;
                        BlockHealthSection h =
                                sec.getStore()
                                        .getComponent(sec, BlockHealthSection.getComponentType());
                        float left = h == null ? 1 : h.getHealth(gx, gy, gz);
                        if (!com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations
                                .setBlock(
                                        p.grid,
                                        sec,
                                        gx,
                                        gy,
                                        gz,
                                        burnt,
                                        com.hypixel.hytale.server.core.asset.type.blocktype.config
                                                .BlockType.getAssetMap()
                                                .getAsset(burnt),
                                        0,
                                        0,
                                        4)) continue;
                        float again = h == null ? 1 : h.getHealth(gx, gy, gz);
                        if (h != null && again > left)
                            h.damage(
                                    gx,
                                    gy,
                                    gz,
                                    again - left,
                                    es().getResource(
                                                    com.hypixel.hytale.server.core.modules.time
                                                            .TimeResource.getResourceType())
                                            .getNow());
                    }
        }

        @Override
        public void plate(TitanPart p, Vector3i at, double r, @Nullable Ref<EntityStore> by) {
            SafeExecutor.on(
                    w,
                    () -> {
                        if (p.grid == null || by == null || !by.isValid()) return;
                        ArrayDeque<int[]> todo = new ArrayDeque<>();
                        Set<Long> seen = new HashSet<>();
                        List<int[]> plate = new ArrayList<>();
                        todo.add(new int[] {at.x, at.y, at.z});
                        seen.add(TitanShape.key(at.x, at.y, at.z));
                        while (!todo.isEmpty() && plate.size() < n("plateMost", 40)) {
                            int[] c = todo.poll();
                            for (int[] d :
                                    new int[][] {
                                        {1, 0, 0},
                                        {-1, 0, 0},
                                        {0, 1, 0},
                                        {0, -1, 0},
                                        {0, 0, 1},
                                        {0, 0, -1}
                                    }) {
                                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                                if (!seen.add(TitanShape.key(x, y, z))
                                        || (x - at.x) * (x - at.x)
                                                        + (y - at.y) * (y - at.y)
                                                        + (z - at.z) * (z - at.z)
                                                > r * r) continue;
                                int id = p.blockAt(x, y, z);
                                if (id <= 0
                                        || !TitanEngine.blockName(id).equals("Wood_Redwood_Trunk")
                                                && !TitanEngine.blockName(id)
                                                        .equals("Wood_Cedar_Trunk")) continue;
                                if (p.isHeart(x, y, z)) continue;
                                plate.add(new int[] {x, y, z});
                                todo.add(new int[] {x, y, z});
                            }
                        }
                        Store<EntityStore> es = es();
                        int n = 0;
                        for (int[] c : plate) {
                            Ref<ChunkStore> sec = p.sectionAt(c[0], c[1], c[2]);
                            if (sec == null) continue;
                            BlockHarvestUtils.performBlockBreak(
                                    by,
                                    null,
                                    new Vector3i(c[0], c[1], c[2]),
                                    n++ == 0 ? 0 : BlockReleaseQueue.SILENT,
                                    sec,
                                    es,
                                    sec.getStore());
                        }
                        if (n > 0) {
                            Vector3d a =
                                    p.rot.transform(
                                                    new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5)
                                                            .sub(p.pivot))
                                            .add(p.pos);
                            SleepingTitanManager.effect(
                                    es,
                                    "plate",
                                    a,
                                    0.6,
                                    k.scale,
                                    root.name,
                                    root.className,
                                    0.5,
                                    root);
                            TitanEngine.log(
                                    String.format(
                                            "REDWOOD %s: a plate of bark comes off its %s, %d"
                                                    + " blocks",
                                            root.name,
                                            p.name.substring(p.name.lastIndexOf('.') + 1),
                                            n));
                        }
                    });
        }
    }

    private static final Map<Integer, Boolean> hot = new ConcurrentHashMap<>();

    static boolean burning(World w, int x, int y, int z) {
        Ref<ChunkStore> r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        FluidSection f =
                r == null || !r.isValid()
                        ? null
                        : r.getStore().getComponent(r, FluidSection.getComponentType());
        int id = f == null ? 0 : f.getFluidId(x, y, z);
        return id > 0
                && hot.computeIfAbsent(
                        id,
                        i -> {
                            Fluid q = Fluid.getAssetMap().getAsset(i);
                            return q != null
                                    && (q.getId().contains("Fire") || q.getId().contains("Lava"));
                        });
    }

    private RedwoodRoots() {}
}
