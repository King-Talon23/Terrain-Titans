package com.kingtalon23.titans.world;

import com.google.gson.Gson;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.modules.block.BlockModule.BlockStateInfo;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.behavior.TitanNatureConfig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.persistence.RidingStateStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleeperRecord;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.bson.BsonDocument;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.nio.file.AtomicMoveNotSupportedException;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import javax.annotation.Nullable;

public final class TitanFounderPlanner {
    static final class At {
        double x, y, z, qx, qy, qz, qw;
    }

    public static final class Plan {
        SleeperRecord what;
        Map<String, At> parts = new HashMap<>();
        int stage;
        transient boolean running;
    }

    private static final Map<World, Map<String, Plan>> plans = new ConcurrentHashMap<>();
    private static final Set<World> looked = ConcurrentHashMap.newKeySet();
    private static final int SAVED = 3 * 30 * 12;

    private static Path dir(World w) {
        return w.getSavePath().resolve("titans-founder");
    }

    private static Path file(World w, String name) {
        return dir(w).resolve(name.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private static String titan(TitanPart root) {
        int i = root.name.lastIndexOf('.');
        return i < 0 ? root.name : root.name.substring(0, i);
    }

    private static void say(String name, String m) {
        TitanEngine.log("ISLAND " + name + ": " + m);
    }

    private static void write(World w, Plan p) {
        try {
            Path f = file(w, p.what.name), t = f.resolveSibling(f.getFileName() + ".new");
            Files.createDirectories(f.getParent());
            Files.writeString(t, new Gson().toJson(p));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            say(p.what.name, "could not write its plan: " + e);
        }
    }

    public static boolean pending(World w, String name) {
        Map<String, Plan> m = plans.get(w);
        return m != null && m.containsKey(name) || Files.exists(file(w, name));
    }

    public static boolean takes(World w, TitanPart root, DebrisPhysicsManager f) {
        if (f == null
                || !f.lives()
                || root.walker == null
                || !root.walker.floatsDead()
                || !TitanHomeStore.carries(root)) return false;
        ActiveTitanStore.ActiveTitanRecord r = ActiveTitanStore.rec(w, root);
        if (r == null || r.whole == null) return false;
        SleeperRecord s = r.what;
        Map<String, long[]> whole = r.whole;
        TitanShape g = root.walker.shape;
        f.instead =
                () -> TitanHomeStore.safe("Founder.start", () -> start(w, root, f, s, whole, g));
        say(titan(root), "dies afloat: it will stay as an island");
        return true;
    }

    private static void start(
            World w,
            TitanPart root,
            DebrisPhysicsManager f,
            SleeperRecord s,
            Map<String, long[]> whole,
            TitanShape g) {
        if (g == null) {
            say(s.name, "has no body any more; it falls as rubble");
            f.instead = null;
            f.rubble();
            return;
        }
        Vector3d fwd = root.rot.transform(new Vector3d(0, 0, 1));
        int quarter = Math.floorMod((int) Math.round(Math.atan2(fwd.x, fwd.z) / (Math.PI / 2)), 4);
        root.rot.rotationY(quarter * Math.PI / 2);
        for (TitanPart p : TitanEngine.parts)
            if (p.parent != null && TitanEngine.root(p) == root) {
                p.rot.set(p.parent.rot).mul(p.localRot);
                p.pos.set(p.parent.rot.transform(new Vector3d(p.offset)).add(p.parent.pos));
            }
        TitanHomeStore.flush(w, root, g);
        SleeperRecord now = copy(s);
        Map<String, String> wounds = new HashMap<>();
        List<String> lost = new ArrayList<>();
        Map<String, TitanPart> have = new HashMap<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root
                    && TitanEngine.whole(p)
                    && (p == root
                            || p.state == TitanPart.State.ATTACHED
                            || p.state == TitanPart.State.FALLING))
                have.put(RestingBedController.part(p), p);
        for (String n : whole.keySet()) if (!have.containsKey(n)) lost.add(n);
        Plan plan = new Plan();
        plan.what = now;
        for (Map.Entry<String, TitanPart> e : have.entrySet()) {
            TitanPart p = e.getValue();
            TitanShape.V j = null;
            for (TitanShape.Part q : g.parts) if (q.name.equals(e.getKey())) j = g.joint(q);
            if (j == null) continue;
            At a = new At();
            Quaterniond q = p == root ? root.rot : new Quaterniond(p.rot);
            a.x = p.pos.x;
            a.y = p.pos.y;
            a.z = p.pos.z;
            a.qx = q.x;
            a.qy = q.y;
            a.qz = q.z;
            a.qw = q.w;
            plan.parts.put(e.getKey(), a);
            long[] all = whole.get(e.getKey());
            int[] min = RestingBedController.min(g, p);
            if (all == null || min == null) continue;
            String name = e.getKey();
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(all.length, SleepingTitanManager.readsPerTick),
                    "reading what it lost",
                    () -> {
                        BitSet gone = new BitSet(all.length);
                        for (int i = 0; i < all.length; i++)
                            if (p.blockAt(
                                            TitanShape.kx(all[i]) - min[0],
                                            TitanShape.ky(all[i]) - min[1],
                                            TitanShape.kz(all[i]) - min[2])
                                    == 0) gone.set(i);
                        if (!gone.isEmpty())
                            wounds.put(
                                    name,
                                    all.length
                                            + ":"
                                            + Base64.getEncoder()
                                                    .encodeToString(gone.toByteArray()));
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    now.wounds = wounds.isEmpty() ? null : wounds;
                    lost.sort(null);
                    now.lost = lost.isEmpty() ? null : lost.toArray(new String[0]);
                    write(w, plan);
                    plans.computeIfAbsent(w, q -> new ConcurrentHashMap<>()).put(s.name, plan);
                    ActiveTitanStore.died(w, root);
                    say(
                            s.name,
                            "its plan is written: "
                                    + plan.parts.size()
                                    + " parts, "
                                    + (now.lost == null ? 0 : now.lost.length)
                                    + " lost, turned "
                                    + quarter * 90
                                    + " degrees");
                    run(w, plan, root, f);
                });
    }

    private static SleeperRecord copy(SleeperRecord s) {
        Gson g = new Gson();
        return g.fromJson(g.toJson(s), SleeperRecord.class);
    }

    record Put(int x, int y, int z, int id, int rot, int filler) {}

    record In(int x, int y, int z, String block, String what) {}

    static void place(
            Plan plan,
            TitanShape g,
            List<TitanSpawner.Built> all,
            Map<String, Map<Long, TitanHomeStore.Cell>> inside,
            List<Put> puts,
            List<In> ins,
            int[] a,
            int[] b) {
        Set<String> gone = plan.what.lost == null ? Set.of() : Set.of(plan.what.lost);
        for (TitanSpawner.Built bt : all) {
            At at = plan.parts.get(bt.src.name);
            if (at == null || gone.contains(bt.src.name)) continue;
            Quaterniond q = new Quaterniond(at.qx, at.qy, at.qz, at.qw);
            Vector3d up = q.transform(new Vector3d(0, 1, 0)),
                    fwd = q.transform(new Vector3d(0, 0, 1));
            int quarter =
                    up.y < Math.cos(Math.toRadians(20))
                            ? -1
                            : Math.floorMod(
                                    (int) Math.round(Math.atan2(fwd.x, fwd.z) / (Math.PI / 2)), 4);
            TitanShape.V j = g.joint(bt.src);
            Map<Long, TitanHomeStore.Cell> here = inside.getOrDefault(bt.src.name, Map.of());
            for (Map.Entry<Long, int[]> e : bt.cells.entrySet()) {
                long k = e.getKey();
                Vector3d v =
                        q.transform(
                                        new Vector3d(
                                                TitanShape.kx(k) + 0.5 - j.x(),
                                                TitanShape.ky(k) + 0.5 - j.y(),
                                                TitanShape.kz(k) + 0.5 - j.z()))
                                .add(at.x, at.y, at.z);
                int x = (int) Math.floor(v.x), y = (int) Math.floor(v.y), z = (int) Math.floor(v.z);
                int[] c = e.getValue();
                puts.add(
                        new Put(
                                x,
                                y,
                                z,
                                c[0],
                                quarter < 0 ? 0 : SleeperRecord.turn(c[1], quarter),
                                quarter < 0 ? 0 : SleeperRecord.turnFiller(c[2], quarter)));
                int[] p = {x, y, z};
                for (int i = 0; i < 3; i++) {
                    a[i] = Math.min(a[i], p[i]);
                    b[i] = Math.max(b[i], p[i]);
                }
                TitanHomeStore.Cell in = here.get(k);
                if (in != null && in.e != null) ins.add(new In(x, y, z, in.b, in.e));
            }
        }
    }

    private static void run(
            World w, Plan plan, @Nullable TitanPart root, @Nullable DebrisPhysicsManager f) {
        if (plan.running) return;
        plan.running = true;
        SleeperRecord s = plan.what;
        TitanSpecies kind = TitanSpecies.of(s.type);
        TitanSkin skin = TitanSkin.find(s.skin);
        if (kind == null || skin == null) {
            say(
                    s.name,
                    "cannot be laid down: no "
                            + (kind == null ? "kind " + s.type : "skin " + s.skin)
                            + "; the plan stays");
            return;
        }
        List<Put> puts = new ArrayList<>();
        List<In> ins = new ArrayList<>();
        int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE},
                b = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        CompletableFuture.runAsync(
                        () -> {
                            TitanShape g = kind.grow().of(skin, s.seed, s.scale, s.cls);
                            List<TitanSpawner.Built> all = new ArrayList<>();
                            TitanSpawner.build(
                                    g,
                                    new StringBuilder(),
                                    l -> {
                                        RestingBedController.hurt(s, l);
                                        TitanHomeStore.lay(w, s, l);
                                        all.addAll(l);
                                    });
                            place(plan, g, all, TitanHomeStore.inside(w, s.name), puts, ins, a, b);
                            puts.sort((u, v) -> Integer.compare(u.y, v.y));
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((x, err) -> {
                            if (err != null) {
                                plan.running = false;
                                say(
                                        s.name,
                                        "could not be worked out ("
                                                + err
                                                + "); the plan stays for the next start");
                                return;
                            }
                            say(
                                    s.name,
                                    puts.size()
                                            + " blocks and "
                                            + ins.size()
                                            + " with things in them to set, from "
                                            + Arrays.toString(a)
                                            + " to "
                                            + Arrays.toString(b));
                            SleepingTitanManager.loaded(
                                    w, a, b, () -> lay(w, plan, puts, ins, root, f, a, b));
                        }),
                        w);
    }

    private static final class Laying {
        final World w;
        final Plan plan;
        final List<Put> puts;
        final List<In> ins;
        @Nullable final TitanPart root;
        @Nullable final DebrisPhysicsManager f;
        final int[] a, b;
        int i, set, there, taken, wait = -1, stalled, ticks, most;
        double ms, worst;
        final long from = System.nanoTime();

        Laying(
                World w,
                Plan plan,
                List<Put> puts,
                List<In> ins,
                @Nullable TitanPart root,
                @Nullable DebrisPhysicsManager f,
                int[] a,
                int[] b) {
            this.w = w;
            this.plan = plan;
            this.puts = puts;
            this.ins = ins;
            this.root = root;
            this.f = f;
            this.a = a;
            this.b = b;
        }

        boolean step() {
            String name = plan.what.name;
            if (wait >= 0) {
                if (--wait > 0) return false;
                done(w, plan, root, f);
                return true;
            }
            if (plan.stage == 0) {
                long t0 = System.nanoTime();
                int per = (int) TitanNatureConfig.island("perTick", 260), n = 0;
                double budget = TitanNatureConfig.island("ms", 2);
                while (i < puts.size() && n < per && (System.nanoTime() - t0) / 1e6 < budget) {
                    Put c = puts.get(i);
                    int now = TitanEngine.worldBlock(w, c.x, c.y, c.z);
                    if (now == Integer.MIN_VALUE && stalled > 1800) {
                        say(
                                name,
                                "the world at "
                                        + c.x
                                        + ","
                                        + c.y
                                        + ","
                                        + c.z
                                        + " never came: that block is left out");
                        stalled = 0;
                        i++;
                        taken++;
                        continue;
                    }
                    if (now == Integer.MIN_VALUE) {
                        if (++stalled % 300 == 1) {
                            say(
                                    name,
                                    "waits for the world at "
                                            + c.x
                                            + ","
                                            + c.y
                                            + ","
                                            + c.z
                                            + " to be loaded");
                            SleepingTitanManager.loaded(
                                    w,
                                    new int[] {c.x - 32, a[1], c.z - 32},
                                    new int[] {c.x + 32, b[1], c.z + 32},
                                    () -> {});
                        }
                        break;
                    }
                    i++;
                    stalled = 0;
                    if (now == c.id) {
                        there++;
                        continue;
                    }
                    if (now != 0) {
                        taken++;
                        continue;
                    }
                    if (BlockReleaseQueue.set(
                            w,
                            c.x,
                            c.y,
                            c.z,
                            0,
                            c.id,
                            c.rot,
                            c.filler,
                            BlockReleaseQueue.SILENT | 8)) {
                        set++;
                        n++;
                    } else taken++;
                }
                double t = (System.nanoTime() - t0) / 1e6;
                ms += t;
                worst = Math.max(worst, t);
                most = Math.max(most, n);
                ticks++;
                if (i < puts.size()) return false;
                double secs = (System.nanoTime() - from) / 1e9;
                TitanEngine.log(
                        String.format(
                                "FOUND %s: %d blocks set, %d were there already, %d places the"
                                    + " world had taken | %.1f ms in %d ticks, at most %.2f ms and"
                                    + " %d blocks in one | %.0f blocks set a second, %.0f s in all",
                                name,
                                set,
                                there,
                                taken,
                                ms,
                                ticks,
                                worst,
                                most,
                                set / Math.max(0.001, secs),
                                secs));
                plan.stage = 1;
                write(w, plan);
                return false;
            }
            if (plan.stage == 1) {
                int put = 0;
                for (In c : ins) if (contents(w, c)) put++;
                say(name, "what was in " + put + " of " + ins.size() + " blocks is back in them");
                plan.stage = 2;
                write(w, plan);
            }
            wait = SAVED;
            return false;
        }
    }

    private static final List<Laying> laying = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static void lay(
            World w,
            Plan plan,
            List<Put> puts,
            List<In> ins,
            @Nullable TitanPart root,
            @Nullable DebrisPhysicsManager f,
            int[] a,
            int[] b) {
        say(
                plan.what.name,
                "is laid down at "
                        + (int) TitanNatureConfig.island("perTick", 260)
                        + " blocks a tick at most: about "
                        + Math.round(puts.size() / TitanNatureConfig.island("perTick", 260) / 30)
                        + " s");
        laying.add(new Laying(w, plan, puts, ins, root, f, a, b));
    }

    private static boolean contents(World w, In c) {
        int id = TitanHomeStore.ids.applyAsInt(c.block);
        if (id <= 0 || TitanEngine.worldBlock(w, c.x, c.y, c.z) != id) {
            say(
                    "-",
                    c.block
                            + " at "
                            + c.x
                            + ","
                            + c.y
                            + ","
                            + c.z
                            + " is not there; what was in it is kept in the plan file");
            return false;
        }
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(c.x, c.y, c.z);
        if (sec == null || !sec.isValid()) return false;
        Store<ChunkStore> st = sec.getStore();
        int idx = ChunkUtil.indexBlock(c.x, c.y, c.z);
        try {
            BlockComponentSection bcs =
                    st.getComponent(sec, BlockComponentSection.getComponentType());
            Ref<ChunkStore> was = bcs == null ? null : bcs.getBlockReference(idx);
            if (was != null && was.isValid()) st.removeEntity(was, RemoveReason.REMOVE);
            Holder<ChunkStore> held = ChunkStore.REGISTRY.deserialize(BsonDocument.parse(c.what));
            held.putComponent(BlockStateInfo.getComponentType(), new BlockStateInfo(idx, sec));
            st.addEntity(held, AddReason.LOAD, st.getParent(sec));
            return true;
        } catch (RuntimeException e) {
            say(
                    "-",
                    "could not put back what was in "
                            + c.block
                            + " at "
                            + c.x
                            + ","
                            + c.y
                            + ","
                            + c.z
                            + ": "
                            + e);
            return false;
        }
    }

    private static void done(
            World w, Plan plan, @Nullable TitanPart root, @Nullable DebrisPhysicsManager f) {
        String name = plan.what.name;
        if (root != null) {
            List<TitanPart> gone = new ArrayList<>();
            for (TitanPart p : TitanEngine.parts) if (TitanEngine.root(p) == root) gone.add(p);
            for (int i = gone.size() - 1; i >= 0; i--) {
                TitanPart p = gone.get(i);
                p.state = TitanPart.State.SETTLED;
                p.settledInfo = "an island now";
                TitanEngine.removePart(p);
                TitanEngine.parts.remove(p);
            }
        }
        if (f != null) f.founded();
        RidingStateStore.founded(w, name, plan);
        TitanHomeStore.founded(w, name);
        try {
            Path p = file(w, name);
            Files.move(
                    p,
                    p.resolveSibling(p.getFileName() + ".done"),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            say(name, "its plan could not be put aside: " + e);
        }
        Map<String, Plan> m = plans.get(w);
        if (m != null) m.remove(name);
        say(name, "is an island of world blocks now");
    }

    @Nullable
    public static Vector3d where(Plan plan, String part, double mx, double my, double mz) {
        At at = plan.parts.get(part);
        TitanSpecies kind = TitanSpecies.of(plan.what.type);
        TitanSkin skin = TitanSkin.find(plan.what.skin);
        if (at == null || kind == null || skin == null) return null;
        TitanShape g =
                shapes.computeIfAbsent(
                        plan.what.name,
                        q -> kind.grow().of(skin, plan.what.seed, plan.what.scale, plan.what.cls));
        for (TitanShape.Part sp : g.parts)
            if (sp.name.equals(part)) {
                TitanShape.V j = g.joint(sp);
                return new Quaterniond(at.qx, at.qy, at.qz, at.qw)
                        .transform(new Vector3d(mx - j.x(), my - j.y(), mz - j.z()))
                        .add(at.x, at.y, at.z);
            }
        return null;
    }

    private static final Map<String, TitanShape> shapes = new ConcurrentHashMap<>();

    public static void tick(World w) {
        for (Laying l : laying)
            if (l.w == w) {
                boolean end;
                try {
                    end = l.step();
                } catch (RuntimeException e) {
                    say(
                            l.plan.what.name,
                            "FAULT while laying it down: "
                                    + e
                                    + "; the plan stays for the next start");
                    end = true;
                }
                if (end) laying.remove(l);
            }
        if (!looked.add(w)) return;
        try (Stream<Path> l = Files.exists(dir(w)) ? Files.list(dir(w)) : Stream.empty()) {
            for (Path p : l.filter(q -> q.toString().endsWith(".json")).toList()) {
                Plan plan = new Gson().fromJson(Files.readString(p), Plan.class);
                if (plan == null || plan.what == null) continue;
                plans.computeIfAbsent(w, q -> new ConcurrentHashMap<>()).put(plan.what.name, plan);
                say(plan.what.name, "its plan from before is carried on, from stage " + plan.stage);
                run(w, plan, null, null);
            }
        } catch (Exception e) {
            TitanEngine.log("ISLAND: could not read " + dir(w) + ": " + e);
        }
    }

    private TitanFounderPlanner() {}
}
