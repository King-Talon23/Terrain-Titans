package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.MammothWalker;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.MammothBed;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class MammothLand implements MammothWalker.Land {

    private record Put(World w, int x, int y, int z, int expect, String name) {}

    private static final Map<World, ArrayDeque<Put>> queues =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new java.util.TreeSet<>();
    private static final Set<World> pumping = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static int perTick = 220;

    private static int id(String n) {
        return n.isEmpty() ? 0 : Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    private static void put(World w, int x, int y, int z, int expect, String name) {
        queues.computeIfAbsent(w, q -> new ArrayDeque<>()).add(new Put(w, x, y, z, expect, name));
        pump(w);
    }

    private static void pump(World w) {
        if (!pumping.add(w)) return;
        ArrayDeque<Put> queue = queues.get(w);

        CaveLife.after(
                w,
                0,
                new Runnable() {
                    @Override
                    public void run() {
                        int n = 0;
                        while (!queue.isEmpty() && n < perTick) {
                            Put p = queue.poll();
                            if (!p.w.isAlive()) continue;
                            int now = CaveLife.blockAt(p.w, p.x, p.y, p.z);
                            if (now < 0 || p.expect >= 0 && now != p.expect) continue;
                            BlockReleaseQueue.set(
                                    p.w,
                                    p.x,
                                    p.y,
                                    p.z,
                                    p.expect,
                                    id(p.name),
                                    0,
                                    0,
                                    BlockReleaseQueue.SILENT | 8);
                            n++;
                        }
                        if (queue.isEmpty() || !w.isAlive()) {
                            pumping.remove(w);
                            if (!w.isAlive()) queues.remove(w);
                        } else CaveLife.after(w, 0, this);
                    }
                });
    }

    private static boolean natural(World w, int x, int y, int z, int id) {
        if (id <= 0) return id == 0;
        if (PlayerClaimTracker.put(w).at(x, y, z, id)) return false;
        String n = TitanEngine.blockName(id);
        return n.startsWith("Soil_")
                || n.startsWith("Rock_")
                || n.startsWith("Plant_Grass")
                || n.startsWith("Plant_Flower")
                || n.startsWith("Plant_Bush")
                || n.startsWith("Rubble_");
    }

    private final World w;
    private final TitanPart root;
    private final MammothWalker k;
    private final List<long[]> dug = new ArrayList<>();
    private final List<Long> drift = new ArrayList<>();
    private int gen;

    public MammothLand(World w, TitanPart root, MammothWalker k) {
        this.w = w;
        this.root = root;
        this.k = k;
    }

    @Override
    public void lies(
            Set<Long> body,
            Set<Long> face,
            Set<Long> clear,
            double scale,
            long seed,
            boolean fresh) {
        int my = ++gen;
        SafeExecutor.on(
                w,
                () -> {
                    if (my != gen) return;
                    if (!fresh && load()) {
                        TitanEngine.log(
                                String.format(
                                        "MAMMOTH %s: lies in the bed it had (from its record): %d"
                                                + " blocks of trough, %d of snow",
                                        root.name, dug.size(), drift.size()));
                        return;
                    }
                    Vector3d c = k.centre();
                    if (TitanCombatController.nearSpawn(w, c)
                            || PlayerClaimTracker.lives(w, c.x, c.z, 40 * scale) != null) {
                        TitanEngine.log(
                                "MAMMOTH "
                                        + root.name
                                        + ": lies down without a bed (too near the spawn or"
                                        + " somebody's home)");
                        return;
                    }
                    long t0 = System.nanoTime();
                    int x0 = Integer.MAX_VALUE,
                            x1 = Integer.MIN_VALUE,
                            z0 = Integer.MAX_VALUE,
                            z1 = Integer.MIN_VALUE,
                            y0 = Integer.MAX_VALUE,
                            y1 = Integer.MIN_VALUE;
                    for (long q : body) {
                        int x = TitanShape.kx(q), y = TitanShape.ky(q), z = TitanShape.kz(q);
                        x0 = Math.min(x0, x);
                        x1 = Math.max(x1, x);
                        z0 = Math.min(z0, z);
                        z1 = Math.max(z1, z);
                        y0 = Math.min(y0, y);
                        y1 = Math.max(y1, y);
                    }
                    int m = (int) Math.ceil((MammothBed.OUT + 2) * scale) + 2,
                            from = y1 + 8,
                            to = y0 - 30;
                    Map<Long, Integer> tops = new HashMap<>();
                    for (int x = x0 - m; x <= x1 + m; x++)
                        for (int z = z0 - m; z <= z1 + m; z++) {
                            double t = TitanEngine.groundTop(w, x, z, from, to);
                            tops.put(
                                    TitanShape.key(x, 0, z),
                                    Double.isNaN(t) ? Integer.MIN_VALUE : (int) t - 1);
                        }
                    double read = (System.nanoTime() - t0) / 1e6;
                    int fallback = (int) Math.floor(k.groundY()) - 1;
                    CompletableFuture.supplyAsync(() ->
                                    MammothBed.bed(
                                            body,
                                            face,
                                            clear,
                                            (x, z) -> {
                                                Integer t = tops.get(TitanShape.key(x, 0, z));
                                                return t == null || t == Integer.MIN_VALUE
                                                        ? fallback
                                                        : t;
                                            },
                                            scale,
                                            seed))
                            .thenAccept(bed ->
                                    SafeExecutor.on(
                                            w,
                                            () -> {
                                                if (my != gen) return;
                                                int d = 0, sn = 0;
                                                if (!fresh) {
                                                    for (long q : bed.dig()) {
                                                        int x = TitanShape.kx(q),
                                                                y = TitanShape.ky(q),
                                                                z = TitanShape.kz(q);
                                                        if (CaveLife.blockAt(w, x, y, z) == 0) {
                                                            dug.add(
                                                                    new long[] {
                                                                        q,
                                                                        id(
                                                                                body.contains(
                                                                                                        TitanShape
                                                                                                                .key(
                                                                                                                        x,
                                                                                                                        y
                                                                                                                                + 1,
                                                                                                                        z))
                                                                                                && bed.dig()
                                                                                                        .contains(
                                                                                                                TitanShape
                                                                                                                        .key(
                                                                                                                                x,
                                                                                                                                y
                                                                                                                                        + 1,
                                                                                                                                z))
                                                                                        ? "Soil_Dirt_Cold"
                                                                                        : "Soil_Snow")
                                                                    });
                                                            d++;
                                                        }
                                                    }
                                                    for (long q : bed.snow().keySet()) {
                                                        int id =
                                                                CaveLife.blockAt(
                                                                        w,
                                                                        TitanShape.kx(q),
                                                                        TitanShape.ky(q),
                                                                        TitanShape.kz(q));
                                                        if (id > 0
                                                                && TitanEngine.blockName(id)
                                                                        .startsWith("Soil_Snow")) {
                                                            drift.add(q);
                                                            sn++;
                                                        }
                                                    }
                                                    save();
                                                    TitanEngine.log(
                                                            String.format(
                                                                    "MAMMOTH %s: lies in the bed it"
                                                                        + " had (no record:"
                                                                        + " re-planned): %d blocks"
                                                                        + " of trough, %d of snow"
                                                                        + " found",
                                                                    root.name, d, sn));
                                                    return;
                                                }
                                                List<Long> digs = new ArrayList<>(bed.dig());
                                                digs.sort((a, b) ->
                                                        Integer.compare(
                                                                TitanShape.ky(b),
                                                                TitanShape.ky(a)));
                                                for (long q : digs) {
                                                    int x = TitanShape.kx(q),
                                                            y = TitanShape.ky(q),
                                                            z = TitanShape.kz(q),
                                                            id = CaveLife.blockAt(w, x, y, z);
                                                    if (id <= 0
                                                            || !natural(w, x, y, z, id)
                                                            || TitanCombatController.nearSpawn(
                                                                    w, new Vector3d(x, y, z)))
                                                        continue;
                                                    dug.add(new long[] {q, id});
                                                    put(w, x, y, z, id, "");
                                                    d++;
                                                }
                                                List<Map.Entry<Long, String>> snows =
                                                        new ArrayList<>(bed.snow().entrySet());
                                                snows.sort((a, b) ->
                                                        Integer.compare(
                                                                TitanShape.ky(a.getKey()),
                                                                TitanShape.ky(b.getKey())));
                                                for (var e : snows) {
                                                    long q = e.getKey();
                                                    int x = TitanShape.kx(q),
                                                            y = TitanShape.ky(q),
                                                            z = TitanShape.kz(q);
                                                    if (body.contains(q)
                                                            || TitanCombatController.nearSpawn(
                                                                    w, new Vector3d(x, y, z)))
                                                        continue;
                                                    int id = CaveLife.blockAt(w, x, y, z);
                                                    if (id != 0
                                                            && !(id > 0
                                                                    && TitanEngine.blockName(id)
                                                                            .startsWith(
                                                                                    "Plant_Grass")))
                                                        continue;
                                                    drift.add(q);
                                                    put(w, x, y, z, id, e.getValue());
                                                    sn++;
                                                }
                                                save();
                                                TitanEngine.log(
                                                        String.format(
                                                                "MAMMOTH %s: lies in its bed: %d"
                                                                    + " blocks dug, %d of snow laid"
                                                                    + " (ground read in %.1f ms on"
                                                                    + " the world thread, planned"
                                                                    + " off it)",
                                                                root.name, d, sn, read));
                                            }));
                });
    }

    @Override
    public void rises() {
        gen++;
        SafeExecutor.on(
                w,
                () -> {
                    if (dug.isEmpty() && drift.isEmpty()) return;
                    List<Long> snow = new ArrayList<>(drift);
                    snow.sort((a, b) -> Integer.compare(TitanShape.ky(b), TitanShape.ky(a)));
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    int i = 0;
                    for (long q : snow) {
                        int x = TitanShape.kx(q), y = TitanShape.ky(q), z = TitanShape.kz(q);
                        int id = CaveLife.blockAt(w, x, y, z);
                        if (id > 0 && TitanEngine.blockName(id).startsWith("Soil_Snow"))
                            put(w, x, y, z, id, "");
                        if (i++ % 97 == 0)
                            SleepingTitanManager.dust(
                                    es,
                                    "crash",
                                    new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                                    0.8 * Math.sqrt(k.scale),
                                    "Soil_Snow");
                    }
                    for (int j = dug.size() - 1; j >= 0; j--) {
                        long[] d = dug.get(j);
                        put(
                                w,
                                TitanShape.kx(d[0]),
                                TitanShape.ky(d[0]),
                                TitanShape.kz(d[0]),
                                0,
                                TitanEngine.blockName((int) d[1]));
                    }
                    TitanEngine.log(
                            String.format(
                                    "MAMMOTH %s: gets up: %d blocks of its bed's snow go, %d of"
                                            + " ground go back",
                                    root.name, drift.size(), dug.size()));
                    drift.clear();
                    dug.clear();
                    unsave();
                });
    }

    private java.nio.file.Path record() {
        return w.getSavePath().resolve("titans-mammoth").resolve(root.name + ".bin");
    }

    private void save() {
        java.nio.file.Path f = record();
        try {
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Path tmp = f.resolveSibling(root.name + ".tmp");
            try (java.io.DataOutputStream o =
                    new java.io.DataOutputStream(
                            new java.io.BufferedOutputStream(
                                    new java.util.zip.GZIPOutputStream(
                                            java.nio.file.Files.newOutputStream(tmp))))) {
                o.writeInt(2);
                Vector3d c = k.centre();
                o.writeDouble(c.x);
                o.writeDouble(c.z);
                Map<Integer, Integer> names = new HashMap<>();
                List<String> list = new ArrayList<>();
                for (long[] d : dug)
                    names.computeIfAbsent(
                            (int) d[1],
                            i -> {
                                list.add(TitanEngine.blockName(i));
                                return list.size() - 1;
                            });
                o.writeInt(list.size());
                for (String n : list) o.writeUTF(n);
                o.writeInt(dug.size());
                for (long[] d : dug) {
                    o.writeLong(d[0]);
                    o.writeInt(names.get((int) d[1]));
                }
                o.writeInt(drift.size());
                for (long q : drift) o.writeLong(q);
            }
            java.nio.file.Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.io.IOException e) {
            TitanEngine.log("MAMMOTH " + root.name + ": could not write its bed's record: " + e);
        }
    }

    private boolean load() {
        java.nio.file.Path f = record();
        if (!java.nio.file.Files.exists(f)) return false;
        try (java.io.DataInputStream in =
                new java.io.DataInputStream(
                        new java.io.BufferedInputStream(
                                new java.util.zip.GZIPInputStream(
                                        java.nio.file.Files.newInputStream(f))))) {
            if (in.readInt() != 2) return false;
            Vector3d c = k.centre();
            double x = in.readDouble(), z = in.readDouble();
            if (Math.hypot(c.x - x, c.z - z) > 6 * k.scale) {
                TitanEngine.log(
                        String.format(
                                "MAMMOTH %s: the bed record is for another place (%.0f %.0f), not"
                                        + " used",
                                root.name, x, z));
                return false;
            }
            int[] id = new int[in.readInt()];
            for (int i = 0; i < id.length; i++) id[i] = id(in.readUTF());
            List<long[]> d = new ArrayList<>();
            for (int i = in.readInt(); i > 0; i--) {
                long q = in.readLong();
                int n = id[in.readInt()];
                if (n > 0) d.add(new long[] {q, n});
            }
            List<Long> s = new ArrayList<>();
            for (int i = in.readInt(); i > 0; i--) s.add(in.readLong());
            dug.clear();
            dug.addAll(d);
            drift.clear();
            drift.addAll(s);
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            TitanEngine.log("MAMMOTH " + root.name + ": could not read its bed's record: " + e);
            return false;
        }
    }

    private void unsave() {
        try {
            java.nio.file.Files.deleteIfExists(record());
        } catch (java.io.IOException e) {
            TitanEngine.log("MAMMOTH " + root.name + ": could not remove its bed's record: " + e);
        }
    }

    private static final double STEP = 0.12;

    private final class Slug {
        double x, z, dx, dz, mass, run;
        int y;
        boolean done;
    }

    @Override
    public void avalanche(Vector3d from, double yaw, double size, boolean hurts) {
        SafeExecutor.on(
                w,
                () -> {
                    double s = k.scale, R = 16 * s;
                    if (TitanCombatController.nearSpawn(w, from)) return;
                    int y0 = (int) Math.floor(from.y);
                    double bestA = yaw, bestDrop = -1e9;
                    for (int i = 0; i < 24; i++) {
                        double a = i * Math.PI / 12,
                                far = 2.2 * R,
                                t =
                                        TitanEngine.groundTop(
                                                w,
                                                (int) Math.floor(from.x + Math.sin(a) * far),
                                                (int) Math.floor(from.z + Math.cos(a) * far),
                                                y0 + 30,
                                                y0 - 60);
                        if (Double.isNaN(t)) continue;
                        double drop = from.y - t + 2 * Math.cos(KinematicRig.wrap(a - yaw));
                        if (drop > bestDrop) {
                            bestDrop = drop;
                            bestA = a;
                        }
                    }
                    double dx = Math.sin(bestA),
                            dz = Math.cos(bestA),
                            wide = 9 * s * size,
                            ox = dz,
                            oz = -dx;
                    List<Slug> front = new ArrayList<>();
                    int n = (int) Math.max(5, Math.round(wide / 1.6));
                    for (int i = 0; i < n; i++) {
                        double u = (i + 0.5) / n - 0.5;
                        Slug g = new Slug();
                        g.x = from.x + dx * R + ox * u * 2 * wide;
                        g.z = from.z + dz * R + oz * u * 2 * wide;
                        g.dx = dx;
                        g.dz = dz;
                        double t =
                                TitanEngine.groundTop(
                                        w,
                                        (int) Math.floor(g.x),
                                        (int) Math.floor(g.z),
                                        y0 + 20,
                                        y0 - 40);
                        if (Double.isNaN(t)) continue;
                        g.y = (int) t;
                        g.mass =
                                (14 + 10 * Math.cos(u * Math.PI))
                                        * s
                                        * size
                                        * (bestDrop > 4 ? 1 : 0.45);
                        front.add(g);
                    }
                    TitanEngine.log(
                            String.format(
                                    "MAMMOTH %s: shakes the snow off: an avalanche of %d tongues"
                                            + " %.0f wide goes %s (%.0f blocks down within %.0f)",
                                    root.name,
                                    front.size(),
                                    2 * wide,
                                    compass(bestA),
                                    Math.max(0, bestDrop),
                                    2.2 * R));
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    CameraQuakeEffects.thump(
                            es,
                            root.name + "-snow",
                            root.className,
                            "rumble",
                            new Vector3d(from),
                            1,
                            null);
                    List<Long> laid = new ArrayList<>();
                    Set<Ref<EntityStore>> hit = new HashSet<>();
                    CaveLife.after(
                            w,
                            STEP,
                            new Runnable() {
                                int steps;

                                @Override
                                public void run() {
                                    if (!w.isAlive()) return;
                                    boolean any = false;
                                    steps++;
                                    Store<EntityStore> st = w.getEntityStore().getStore();
                                    for (Slug g : front) {
                                        if (g.done) continue;
                                        double bx = 0, bz = 0;
                                        int by = Integer.MAX_VALUE;
                                        for (int j = -1; j <= 1; j++) {
                                            double a = Math.atan2(g.dx, g.dz) + j * 0.45,
                                                    nx = g.x + Math.sin(a) * 1.5,
                                                    nz = g.z + Math.cos(a) * 1.5;
                                            double t =
                                                    TitanEngine.groundTop(
                                                            w,
                                                            (int) Math.floor(nx),
                                                            (int) Math.floor(nz),
                                                            g.y + 3,
                                                            g.y - 12);
                                            if (Double.isNaN(t) || t > g.y + 1) continue;
                                            int ty = (int) t;
                                            if (ty < by || ty == by && j == 0) {
                                                by = ty;
                                                bx = nx;
                                                bz = nz;
                                            }
                                        }
                                        Vector3d at = new Vector3d(bx, by, bz);
                                        if (by == Integer.MAX_VALUE
                                                || PlayerClaimTracker.lives(w, bx, bz, 14 * k.scale)
                                                        != null
                                                || TitanCombatController.nearSpawn(w, at)) {
                                            settle(g, laid);
                                            continue;
                                        }
                                        double drop = g.y - by,
                                                ddx = bx - g.x,
                                                ddz = bz - g.z,
                                                l = Math.hypot(ddx, ddz);
                                        g.dx = 0.7 * g.dx + 0.3 * ddx / l;
                                        g.dz = 0.7 * g.dz + 0.3 * ddz / l;
                                        double gl = Math.hypot(g.dx, g.dz);
                                        g.dx /= gl;
                                        g.dz /= gl;
                                        g.x = bx;
                                        g.z = bz;
                                        g.y = by;
                                        g.run += l;
                                        double lay = drop >= 1 ? 0.15 : 1.1;
                                        bury(
                                                g,
                                                (int) Math.floor(bx),
                                                by,
                                                (int) Math.floor(bz),
                                                lay,
                                                laid);
                                        if (steps % 3 == 0)
                                            SleepingTitanManager.dust(
                                                    st,
                                                    "crash",
                                                    new Vector3d(bx, by + 0.6, bz),
                                                    0.9 * Math.sqrt(k.scale),
                                                    "Soil_Snow");
                                        if (hurts)
                                            for (PlayerRef p : w.getPlayerRefs()) {
                                                Ref<EntityStore> r = p.getReference();
                                                if (r == null
                                                        || !r.isValid()
                                                        || p.getTransform() == null
                                                        || hit.contains(r)) continue;
                                                Vector3d pp = p.getTransform().getPosition();
                                                if (Math.hypot(pp.x - bx, pp.z - bz) > 2.6
                                                        || Math.abs(pp.y - by) > 4) continue;
                                                hit.add(r);
                                                if (TitanCombatController.creative(st, r)) continue;
                                                CombatMoveSelector.shove(
                                                        w,
                                                        st,
                                                        r,
                                                        new Vector3d(g.dx * 14, 5, g.dz * 14));
                                                float dmg =
                                                        (float)
                                                                MoveLibrary.of(
                                                                        "damage", "avalanche", 22);
                                                DamageSystems.executeDamage(
                                                        r,
                                                        st,
                                                        new Damage(
                                                                Damage.NULL_SOURCE,
                                                                DamageCause.PHYSICAL,
                                                                dmg));
                                                TitanEngine.log(
                                                        String.format(
                                                                "MAMMOTH %s: the avalanche takes %s"
                                                                        + " along, %.0f damage",
                                                                root.name, p.getUsername(), dmg));
                                            }
                                        if (g.mass <= 0 || g.run > 70 * k.scale * size)
                                            settle(g, laid);
                                        else any = true;
                                    }
                                    if (any && steps < 400) CaveLife.after(w, STEP, this);
                                    else {
                                        TitanEngine.log(
                                                String.format(
                                                        "MAMMOTH %s: the avalanche comes to rest:"
                                                            + " %d blocks of snow laid; they melt"
                                                            + " in %.0f s",
                                                        root.name, laid.size(), melt));
                                        CaveLife.after(w, melt, () -> melts(laid));
                                    }
                                }
                            });
                });
    }

    static double melt = 420;

    private static String compass(double a) {
        String[] c = {
            "south", "south-east", "east", "north-east", "north", "north-west", "west", "south-west"
        };
        return c[(int) Math.floorMod(Math.round(a / (Math.PI / 4)), 8)];
    }

    private void bury(Slug g, int x, int top, int z, double lay, List<Long> laid) {
        int over = CaveLife.blockAt(w, x, top, z);
        if (over > 0
                && natural(w, x, top, z, over)
                && TitanEngine.blockName(over).startsWith("Plant_")) {
            put(w, x, top, z, over, "Soil_Snow");
            laid.add(TitanShape.key(x, top, z));
            g.mass -= 0.4;
        }
        if (lay <= 0.5 || g.mass <= 0) return;
        if (over != 0 && !(over > 0 && TitanEngine.blockName(over).startsWith("Plant_"))) return;
        int y = over == 0 ? top : top + 1;
        if (CaveLife.blockAt(w, x, y, z) != 0) return;
        put(w, x, y, z, 0, g.mass > 3 ? "Soil_Snow" : "Soil_Snow_Half");
        laid.add(TitanShape.key(x, y, z));
        g.mass -= 1;
    }

    private void settle(Slug g, List<Long> laid) {
        if (g.done) return;
        g.done = true;
        int x = (int) Math.floor(g.x), z = (int) Math.floor(g.z);
        for (int i = 0; i < Math.min(3, (int) g.mass / 2) && g.y < Integer.MAX_VALUE; i++) {
            int y = g.y + i;
            if (CaveLife.blockAt(w, x, y, z) != 0) break;
            put(w, x, y, z, 0, "Soil_Snow");
            laid.add(TitanShape.key(x, y, z));
        }
    }

    private void melts(List<Long> laid) {
        List<Long> all = new ArrayList<>(laid);
        all.sort((a, b) -> Integer.compare(TitanShape.ky(b), TitanShape.ky(a)));
        int n = 0;
        for (long q : all) {
            int x = TitanShape.kx(q),
                    y = TitanShape.ky(q),
                    z = TitanShape.kz(q),
                    id = CaveLife.blockAt(w, x, y, z);
            if (id > 0 && TitanEngine.blockName(id).startsWith("Soil_Snow")) {
                put(w, x, y, z, id, "");
                n++;
            }
        }
        TitanEngine.log(
                String.format("MAMMOTH %s: %d blocks of avalanche snow melt", root.name, n));
    }
}
