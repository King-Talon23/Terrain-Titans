package com.kingtalon23.titans.persistence;

import com.google.gson.Gson;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleeperRecord;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.BlockMarkSet;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Vector3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

public final class ParkedTitanStore {
    static final class Cell {
        int x, y, z, id, rot, filler, i = -1, fluid;
        byte level;
        String part;
    }

    static final class Rec {
        String name;
        double x, y, z, yaw;
        List<Cell> cells = new ArrayList<>();
        Map<String, List<Integer>> gone;
        Map<String, double[]> local;
    }

    static double still = 5, perTick = 500, awake = 60, overlap = 3;
    private static final Map<World, Map<String, Rec>> recs = new ConcurrentHashMap<>();
    private static final Set<String> busy = ConcurrentHashMap.newKeySet();

    static double sleeps(String type) {
        return 300;
    }

    static boolean isle(String type) {
        TitanSpecies k = TitanSpecies.of(type);
        return k == TitanSpecies.TURTLE || k == TitanSpecies.WHALE;
    }

    private static Path dir(World w) {
        return w.getSavePath().resolve("titans-parked");
    }

    private static Path file(World w, String n) {
        return dir(w).resolve(n.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private static void say(String n, String m) {
        TitanEngine.log("PARK " + n + ": " + m);
    }

    @Nullable
    static Rec rec(World w, String name) {
        Map<String, Rec> m = recs.computeIfAbsent(w, q -> new ConcurrentHashMap<>());
        Rec r = m.get(name);
        if (r == null && Files.exists(file(w, name))) {
            try {
                r = new Gson().fromJson(Files.readString(file(w, name)), Rec.class);
                if (r != null) m.put(name, r);
            } catch (Exception e) {
                say(name, "its file could not be read: " + e);
            }
        }
        return r;
    }

    private static void write(World w, Rec r) {
        try {
            Files.createDirectories(dir(w));
            Path f = file(w, r.name), t = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(t, new Gson().toJson(r));
            Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            say(r.name, "its file could not be written: " + e);
        }
    }

    @Nullable
    private static FluidSection fluids(World w, int x, int y, int z) {
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        return sec == null || !sec.isValid()
                ? null
                : sec.getStore().getComponent(sec, FluidSection.getComponentType());
    }

    static void watch(World w, ActiveTitanStore.ActiveTitanRecord r) {
        TitanPart root = r.root;
        boolean lies =
                root != null
                        && r.ready
                        && SleepingTitanManager.clock - r.up > 30 * awake
                        && root.walker != null
                        && root.walker.parks()
                        && root.dying == null
                        && root.waking == null
                        && root.state == TitanPart.State.HOVER
                        && r.whole != null
                        && !busy.contains(r.what.name);
        r.still = lies ? r.still + 15 : 0;
        if (r.still >= 30 * (isle(r.what.type) ? still : 12)) {
            r.still = 0;
            bake(w, root, r);
        }
    }

    public static boolean bakeNow(World w, TitanPart root) {
        ActiveTitanStore.ActiveTitanRecord ar = ActiveTitanStore.rec(w, root);
        if (ar == null
                || !ar.ready
                || root.dying != null
                || root.waking != null
                || root.state != TitanPart.State.HOVER
                || ar.whole == null
                || busy.contains(ar.what.name)) return false;
        ar.still = 0;
        bake(w, root, ar);
        return true;
    }

    private static void bake(World w, TitanPart root, ActiveTitanStore.ActiveTitanRecord ar) {
        String name = ar.what.name;
        TitanShape g = root.walker.shape;
        List<TitanPart> body = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root && (p == root || p.state == TitanPart.State.ATTACHED)) {
                if (!TitanEngine.whole(p)) return;
                body.add(p);
            }
        if (!busy.add(name)) return;
        root.walkerHeld = true;
        Vector3d fwd = root.rot.transform(new Vector3d(0, 0, 1));
        int quarter = Math.floorMod((int) Math.round(Math.atan2(fwd.x, fwd.z) / (Math.PI / 2)), 4);
        root.restRot.rotationY(quarter * Math.PI / 2);
        root.localRot.identity();
        root.rot.set(root.restRot);
        for (TitanPart p : TitanEngine.parts)
            if (p.parent != null && TitanEngine.root(p) == root) {
                p.rot.set(p.parent.rot).mul(p.localRot);
                p.pos.set(p.parent.rot.transform(new Vector3d(p.offset)).add(p.parent.pos));
            }
        Rec r = new Rec();
        r.name = name;
        r.x = root.pos.x;
        r.y = root.pos.y;
        r.z = root.pos.z;
        r.yaw = quarter * Math.PI / 2;
        r.local = new HashMap<>();
        for (TitanPart p : body)
            if (p.parent != null)
                r.local.put(
                        RestingBedController.part(p),
                        new double[] {p.localRot.x, p.localRot.y, p.localRot.z, p.localRot.w});
        Map<Long, Cell> at = new HashMap<>();
        for (TitanPart p : body) {
            String part = RestingBedController.part(p);
            long[] all = ar.whole.get(part);
            int[] min = RestingBedController.min(g, p);
            Vector3d u = p.rot.transform(new Vector3d(0, 1, 0)),
                    f = p.rot.transform(new Vector3d(0, 0, 1));
            int pq =
                    u.y < Math.cos(Math.toRadians(20))
                            ? -1
                            : Math.floorMod(
                                    (int) Math.round(Math.atan2(f.x, f.z) / (Math.PI / 2)), 4);
            for (TitanPart.Cell c : p.blocks) {
                Ref<ChunkStore> sec = p.sectionAt(c.x(), c.y(), c.z());
                BlockSection bs =
                        sec == null
                                ? null
                                : sec.getStore().getComponent(sec, BlockSection.getComponentType());
                if (bs == null) continue;
                int id = bs.get(c.x(), c.y(), c.z()), fil = bs.getFiller(c.x(), c.y(), c.z());
                if (id <= 0 || pq < 0 && fil != 0) continue;
                Vector3d v =
                        p.rot.transform(
                                        new Vector3d(
                                                c.x() + 0.5 - p.pivot.x,
                                                c.y() + 0.5 - p.pivot.y,
                                                c.z() + 0.5 - p.pivot.z))
                                .add(p.pos);
                int x = (int) Math.floor(v.x), y = (int) Math.floor(v.y), z = (int) Math.floor(v.z);
                long k = ((x + (1L << 25)) << 35) | ((long) (y & 0x1FF) << 26) | (z + (1L << 25));
                if (at.containsKey(k)) continue;
                Cell e = new Cell();
                e.x = x;
                e.y = y;
                e.z = z;
                e.id = id;
                e.part = part;
                e.rot =
                        pq < 0
                                ? 0
                                : SleeperRecord.turn(bs.getRotationIndex(c.x(), c.y(), c.z()), pq);
                e.filler = pq < 0 ? 0 : SleeperRecord.turnFiller(fil, pq);
                if (all != null && min != null)
                    e.i =
                            Math.max(
                                    -1,
                                    Arrays.binarySearch(
                                            all,
                                            TitanShape.key(
                                                    c.x() + min[0],
                                                    c.y() + min[1],
                                                    c.z() + min[2])));
                at.put(k, e);
            }
        }
        List<Cell> todo = new ArrayList<>(at.values());
        todo.sort((a, b) -> Integer.compare(a.y, b.y));
        say(
                name,
                "lies still: "
                        + todo.size()
                        + " blocks go into the world, turned "
                        + quarter * 90
                        + " degrees");
        lay(w, root, ar, r, todo, 0);
    }

    private static void lay(
            World w,
            TitanPart root,
            ActiveTitanStore.ActiveTitanRecord ar,
            Rec r,
            List<Cell> todo,
            int from) {
        if (!TitanEngine.parts.contains(root) || root.dying != null) {
            busy.remove(r.name);
            say(r.name, "is gone before it was all land: what was set goes again");
            take(w, r, 0);
            return;
        }
        int i = from, n = 0;
        for (; i < todo.size() && n < perTick; i++) {
            Cell c = todo.get(i);
            if (TitanEngine.worldBlock(w, c.x, c.y, c.z) != 0) continue;
            FluidSection fs = fluids(w, c.x, c.y, c.z);
            if (fs != null) {
                c.fluid = fs.getFluidId(c.x, c.y, c.z);
                c.level = fs.getFluidLevel(c.x, c.y, c.z);
            }
            if (!BlockReleaseQueue.set(
                    w, c.x, c.y, c.z, 0, c.id, c.rot, c.filler, BlockReleaseQueue.SILENT | 8))
                continue;
            r.cells.add(c);
            n++;
        }
        int next = i;
        if (next < todo.size()) {
            TitanEngine.later(w, 1, () -> lay(w, root, ar, r, todo, next));
            return;
        }
        recs.computeIfAbsent(w, q -> new ConcurrentHashMap<>()).put(r.name, r);
        write(w, r);
        ar.parked = true;
        ar.changed = true;
        say(
                r.name,
                r.cells.size()
                        + " blocks are in the world now ("
                        + (todo.size() - r.cells.size())
                        + " places were land already); its grids go");
        CaveLife.after(
                w,
                overlap,
                () -> {
                    busy.remove(r.name);
                    if (!TitanEngine.parts.contains(root) || root.dying != null) {
                        ar.parked = false;
                        ar.changed = true;
                        say(r.name, "was hurt or gone before its grids went: its land goes again");
                        take(w, r, 0);
                        return;
                    }
                    ActiveTitanStore.parked(w, root);
                });
    }

    static void read(World w, String name) {
        Rec r = rec(w, name);
        if (r == null) return;
        Map<String, List<Integer>> gone = new HashMap<>();
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int n = 0;
        for (Cell c : r.cells) {
            if (c.i < 0 || !eye.at(c.x, c.y, c.z) || eye.blocks.get(c.x, c.y, c.z) != 0) continue;
            gone.computeIfAbsent(c.part, q -> new ArrayList<>()).add(c.i);
            n++;
        }
        r.gone = gone.isEmpty() ? null : gone;
        say(name, "wakes: " + n + " of its " + r.cells.size() + " blocks were broken meanwhile");
    }

    static void hurt(World w, SleeperRecord s, Map<String, long[]> whole) {
        Rec r = rec(w, s.name);
        if (r == null || r.gone == null) return;
        Map<String, String> m = s.wounds == null ? new HashMap<>() : new HashMap<>(s.wounds);
        for (Map.Entry<String, List<Integer>> e : r.gone.entrySet()) {
            long[] all = whole.get(e.getKey());
            if (all == null) continue;
            String was = m.get(e.getKey());
            BitSet b =
                    was == null
                            ? new BitSet(all.length)
                            : BitSet.valueOf(
                                    Base64.getDecoder()
                                            .decode(was.substring(was.indexOf(':') + 1)));
            for (int i : e.getValue()) if (i < all.length) b.set(i);
            m.put(
                    e.getKey(),
                    all.length + ":" + Base64.getEncoder().encodeToString(b.toByteArray()));
        }
        s.wounds = m.isEmpty() ? null : m;
    }

    static void lift(World w, String name, Runnable then) {
        CaveLife.after(
                w,
                overlap,
                () -> {
                    Rec r = rec(w, name);
                    if (r != null) take(w, r, 0, then);
                    else then.run();
                });
    }

    private static void take(World w, Rec r, int from) {
        take(w, r, from, new ArrayList<>(), () -> {});
    }

    private static void take(World w, Rec r, int from, Runnable then) {
        take(w, r, from, new ArrayList<>(), then);
    }

    private static void take(World w, Rec r, int from, List<Cell> left, Runnable then) {
        int i = from, n = 0;
        BlockMarkSet hand = PlayerClaimTracker.of(w);
        for (; i < r.cells.size() && n < perTick; i++, n++) {
            Cell c = r.cells.get(r.cells.size() - 1 - i);
            int now = TitanEngine.worldBlock(w, c.x, c.y, c.z);
            if (now == Integer.MIN_VALUE) {
                left.add(c);
                continue;
            }
            if (now != c.id && (now <= 0 || hand.has(c.x, c.y, c.z))) continue;
            BlockReleaseQueue.set(w, c.x, c.y, c.z, now, 0, 0, 0, BlockReleaseQueue.SILENT | 8);
            FluidSection fs = c.fluid > 0 ? fluids(w, c.x, c.y, c.z) : null;
            if (fs != null) fs.setFluid(c.x, c.y, c.z, c.fluid, c.level);
        }
        int next = i;
        if (next < r.cells.size()) {
            TitanEngine.later(w, 1, () -> take(w, r, next, left, then));
            return;
        }
        if (!left.isEmpty()) {
            r.cells = left;
            write(w, r);
            say(r.name, left.size() + " blocks were in unloaded chunks and kept in its park file");
            then.run();
            return;
        }
        Map<String, Rec> m = recs.get(w);
        if (m != null) m.remove(r.name);
        try {
            Files.deleteIfExists(file(w, r.name));
        } catch (Exception e) {
            say(r.name, "its file could not be removed: " + e);
        }
        say(r.name, "its blocks have left the world");
        then.run();
    }

    static void clear(World w, String name) {
        Rec r = rec(w, name);
        if (r != null) take(w, r, 0);
    }

    public static void closed(World w) {
        recs.remove(w);
    }

    private ParkedTitanStore() {}
}
