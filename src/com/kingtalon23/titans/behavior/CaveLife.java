package com.kingtalon23.titans.behavior;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.packets.interface_.UpdateBossBar;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.asset.type.particle.config.ParticleSystem;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.shape.CaveShape;
import com.kingtalon23.titans.shape.CaveSkin;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TitanLairBuilder;
import com.kingtalon23.titans.world.BaseProtectionRules;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.WildTitanSpawner;

import org.joml.Vector3d;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class CaveLife {
    static final String CLS = "colossus";
    static int writesPerTick = 400;
    static double wakeFar = 10;
    static double gagShare = 0.1;
    static final byte ASLEEP = 0, AWAKE = 1, DEAD = 2;

    static final class Col {
        final long[] cells;
        final String[] names;
        final List<Long> grown = new ArrayList<>();
        boolean dead;

        Col(long[] c, String[] n) {
            cells = c;
            names = n;
        }

        long last() {
            return grown.isEmpty() ? cells[cells.length - 1] : grown.get(grown.size() - 1);
        }
    }

    static final class Tooth {
        boolean upper;
        int dy;
        String body;
        final List<Col> cols = new ArrayList<>();
    }

    public static final class Cave {
        String name, skin, world;
        long seed;
        double s;
        int mx, my, mz;
        double face;
        public transient boolean test;
        byte state = ASLEEP;
        float pool = 1, taken;
        final Map<Long, Byte> zone = new HashMap<>();
        final Map<Long, Integer> far = new HashMap<>();
        final List<Tooth> teeth = new ArrayList<>();
        final Set<Long> gum = new HashSet<>(),
                heart = new HashSet<>(),
                body = new HashSet<>(),
                lip = new HashSet<>();
        final List<String> boneNames = new ArrayList<>();
        final List<Set<Long>> bones = new ArrayList<>();
        long[] breath = new long[0];
        double[] teethAt, inside, heartAt, poolAt;
        final Map<Byte, double[]> centre = new HashMap<>();
        final Map<Long, String> temp = new LinkedHashMap<>();
        final Set<Long> gumPut = new HashSet<>(),
                boneGone = new HashSet<>(),
                raised = new HashSet<>();

        Set<Long> hill() {
            return raised;
        }

        final Map<Long, Integer> boneHit = new HashMap<>();
        transient CaveSkin sk;
        final transient Map<Long, Integer> toothOf = new HashMap<>();
        final transient Map<Long, Integer> boneOf = new HashMap<>();
        transient List<long[]> hill;
        int toothCells, toothBroken, gumFar;
        boolean gagged, dirty, wild;
        double time, beatAt, blowAt, quiet, biteFor;
        int ring, breathN;
        boolean in, shutting, opening, biting;
        double[] stones = null;

        double angerAt(Map<Long, Byte> where) {
            return Math.min(
                    1,
                    1
                            - pool
                            + 0.25
                                    * (where.isEmpty()
                                            ? 0
                                            : where.values().stream()
                                                                    .mapToInt(b -> b)
                                                                    .max()
                                                                    .getAsInt()
                                                            >= CaveShape.STOMACH
                                                    ? 1
                                                    : 0));
        }

        String title() {
            return "The Living Cave, Colossus";
        }

        boolean shut() {
            for (Tooth t : teeth)
                for (Col c : t.cols) if (!c.dead && c.grown.size() < t.dy) return false;
            return true;
        }

        boolean open() {
            for (Tooth t : teeth) for (Col c : t.cols) if (!c.grown.isEmpty()) return false;
            return gumPut.isEmpty();
        }
    }

    public static final Map<String, Cave> caves = new LinkedHashMap<>();
    private static final Map<Long, Cave> owner = new HashMap<>();
    private static final Set<World> read =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static Path data;

    public static void load(Path folder) {
        data = folder;
        CaveSkin.loadAll();
        TitanEngine.log("caves: " + CaveSkin.ALL.size() + " skins " + CaveSkin.ALL.keySet());
    }

    public static final class Tick extends TickingSystem<EntityStore> {
        @Override
        public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
            World w = store.getExternalData().getWorld();
            if (!read.contains(w)) {
                read.add(w);
                SafeExecutor.on(w, () -> readAll(w));
                return;
            }
            boolean any = false;
            for (Cave c : caves.values())
                if (c.world.equals(w.getName()) && c.state != DEAD) {
                    any = true;
                    break;
                }
            if (wildDue(w)) SafeExecutor.on(w, () -> wild(w));
            if (!any && queue.isEmpty() && soon.isEmpty()) return;
            SafeExecutor.on(w, () -> work(w, store, dt));
        }
    }

    private record Put(World w, long k, String name, int rot) {}

    private static final java.util.ArrayDeque<Put> queue = new java.util.ArrayDeque<>();
    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new java.util.TreeSet<>();
    private static double dearest, spent;
    private static int dearestN, changes, ticks;
    private static long logged = System.nanoTime();

    static void put(World w, long k, String name, int rot) {
        io.put(w, k, name, rot);
    }

    interface Io {
        int at(World w, int x, int y, int z);

        void put(World w, long k, String name, int rot);

        void push(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who, long k);
    }

    static Io io =
            new Io() {
                public int at(World w, int x, int y, int z) {
                    return blockAt0(w, x, y, z);
                }

                public void put(World w, long k, String name, int rot) {
                    queue.add(new Put(w, k, name, rot));
                }

                public void push(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who, long k) {
                    push0(w, c, who, k);
                }
            };

    private record Soon(World w, long due, Runnable run) {}

    private static final List<Soon> soon = new ArrayList<>();

    public static void after(World w, double sec, Runnable r) {
        soon.add(new Soon(w, System.nanoTime() + (long) (sec * 1e9), r));
    }

    static int id(String n) {
        return n.isEmpty() ? 0 : Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    private static void work(World w, Store<EntityStore> es, float dt) {
        long t0 = System.nanoTime();
        int n = 0;
        while (!queue.isEmpty() && n < writesPerTick) {
            Put p = queue.peek();
            if (p.w != w) break;
            queue.poll();
            int x = TitanLairBuilder.kx(p.k),
                    y = TitanLairBuilder.ky(p.k),
                    z = TitanLairBuilder.kz(p.k),
                    id = id(p.name);
            if (BlockReleaseQueue.set(
                    w, x, y, z, -1, id, id == 0 ? 0 : p.rot, 0, BlockReleaseQueue.SILENT | 8)) n++;
        }
        long now = System.nanoTime();
        List<Soon> due = new ArrayList<>();
        soon.removeIf(q -> q.w == w && q.due <= now && due.add(q));
        for (Soon q : due) q.run.run();
        for (Cave c : caves.values())
            if (c.world.equals(w.getName()) && c.state != DEAD) live(w, es, c, dt);
        double ms = (System.nanoTime() - t0) / 1e6;
        ticks++;
        spent += ms;
        changes += n;
        if (ms > dearest) {
            dearest = ms;
            dearestN = n;
        }
        if (System.nanoTime() - logged > 60e9 && changes > 0) {
            TitanEngine.log(
                    String.format(
                            "CAVE cost: %d changes in %d ticks, %.2f ms in all, dearest tick %.2f"
                                    + " ms (%d changes), %d waiting; budget %d changes a tick",
                            changes, ticks, spent, dearest, dearestN, queue.size(), writesPerTick));
            logged = System.nanoTime();
            dearest = 0;
            spent = 0;
            changes = 0;
            ticks = 0;
        }
    }

    private static void live(World w, Store<EntityStore> es, Cave c, float dt) {
        c.time += dt;
        Map<Ref<EntityStore>, Vector3d> who = new LinkedHashMap<>();
        Map<Long, Byte> where = new HashMap<>();
        for (PlayerRef p : w.getPlayerRefs()) {
            if (p.getTransform() == null || p.getReference() == null || !p.getReference().isValid())
                continue;
            Vector3d at = p.getTransform().getPosition();
            if (at.distance(c.teethAt[0], c.teethAt[1], c.teethAt[2]) > 160 * c.s) continue;
            who.put(p.getReference(), new Vector3d(at));
            Byte z = zoneAt(c, at);
            if (z != null) where.put(key(at), z);
        }
        double anger = c.angerAt(where);
        if (c.state == ASLEEP) {
            if (c.time - c.beatAt > 3.2) {
                c.beatAt = c.time;
                c.in = !c.in;
                breathe(es, c, who);
            }
            if (c.biting) bite(w, es, c, who, dt);
            for (Map.Entry<Ref<EntityStore>, Vector3d> e : who.entrySet()) {
                Integer f = c.far.get(key(e.getValue()));
                if (f == null) f = c.far.get(key(new Vector3d(e.getValue()).add(0, 1, 0)));
                if (f != null
                        && f >= c.gumFar + wakeFar
                        && (c.test || !TitanCombatController.creative(es, e.getKey()))) {
                    wake(w, es, c, "somebody is " + f + " blocks inside");
                    break;
                }
            }
            if (c.time % 60 < dt) c.pool = Math.min(1, c.pool + 0.01f);
            return;
        }
        if (c.shutting && !c.gagged && (int) (c.time * 20) % 3 == 0) {
            if (!stepTeeth(w, c, who, true)) {
                c.shutting = false;
                closeGum(w, c, who);
                TitanEngine.log("CAVE " + c.name + ": shut, " + c.gumPut.size() + " gum blocks");
            }
        }
        if (c.opening && (int) (c.time * 20) % 2 == 0) {
            openGum(w, c);
            if (!stepTeeth(w, c, who, false)) c.opening = false;
        }
        double period = (1.7 - 0.8 * anger);
        if (c.time - c.beatAt > period / 2) {
            c.beatAt = c.time;
            c.in = !c.in;
            breathe(es, c, who);
            if (c.in && !c.shutting && !c.gagged && !c.opening && !c.gumPut.isEmpty()) {
                int g = regrow(w, c, who);
                if (g > 0)
                    TitanEngine.log("CAVE " + c.name + ": " + g + " blocks of its gum grow back");
            }
            walls(w, c, who, who, c.in, 3, 8, 40);
            if (c.in) hill(w, es, c, who, true);
            else hill(w, es, c, who, false);
        }
        if (c.stones != null && c.time >= c.stones[4]) fall(w, es, c, who);
        if (!where.isEmpty() && c.time > c.blowAt) {
            c.blowAt = c.time + 9 - 4.5 * anger + 2 * TitanEngine.rng.nextDouble();
            blow(w, es, c, who, where, null, false);
        }
        bar(w, es, c, who, where);
        if (where.isEmpty()) c.quiet += dt;
        else c.quiet = 0;
        if (c.quiet > 40) sleep(w, es, c, "nobody inside for 40 s");
        if (c.dirty && c.time % 30 < dt) save(c);
    }

    static long key(Vector3d v) {
        return TitanLairBuilder.key(
                (int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z));
    }

    @Nullable
    static Byte zoneAt(Cave c, Vector3d at) {
        Byte z = c.zone.get(key(at));
        return z != null ? z : c.zone.get(key(new Vector3d(at).add(0, 1, 0)));
    }

    static boolean taken(Map<Ref<EntityStore>, Vector3d> who, long k, double room) {
        double x = TitanLairBuilder.kx(k) + 0.5,
                y = TitanLairBuilder.ky(k),
                z = TitanLairBuilder.kz(k) + 0.5;
        for (Vector3d p : who.values())
            if (Math.abs(p.x - x) < 0.8 + room
                    && Math.abs(p.z - z) < 0.8 + room
                    && y > p.y - 1 - room
                    && y < p.y + 1.9 + room) return true;
        return false;
    }

    private static void breathe(
            Store<EntityStore> es, Cave c, Map<Ref<EntityStore>, Vector3d> who) {
        if (ParticleSystem.getAssetMap().getAsset("Goblin_Decorative_Steam") == null) return;
        List<Ref<EntityStore>> to = new ArrayList<>(who.keySet());
        if (to.isEmpty()) return;
        double ox = Math.cos(c.face), oz = Math.sin(c.face);
        for (int i = 0; i < 4; i++) {
            double out = c.in ? -1.5 - i : 1 + 1.3 * i,
                    side = (TitanEngine.rng.nextDouble() - 0.5) * 4 * c.s;
            Vector3d at =
                    new Vector3d(
                            c.teethAt[0] + ox * out - oz * side,
                            c.teethAt[1] + 2 + TitanEngine.rng.nextDouble() * 4 * c.s,
                            c.teethAt[2] + oz * out + ox * side);
            ParticleUtil.spawnParticleEffect(
                    "Goblin_Decorative_Steam",
                    at,
                    (float) (TitanEngine.rng.nextDouble() * 6.28),
                    0f,
                    0f,
                    (float) (2.5 * c.s),
                    null,
                    to,
                    es);
        }
        if (c.state == AWAKE)
            SleepingTitanManager.hear(
                    es,
                    c.in ? "stir" : "blow",
                    new Vector3d(c.heartAt[0], c.heartAt[1], c.heartAt[2]),
                    c.in ? 0.5 : 0.6);
    }

    static void walls(
            World w,
            Cave c,
            Map<Ref<EntityStore>, Vector3d> near,
            Map<Ref<EntityStore>, Vector3d> who,
            boolean in,
            double from,
            double to,
            int most) {
        if (!in) {
            takeBack(w, c, k -> !c.hill().contains(k));
            return;
        }
        String flesh = c.sk.flesh.pick(0.5);
        for (Vector3d p : near.values()) {
            if (zoneAt(c, p) == null) continue;
            int n = 0;
            for (long k : c.breath) {
                double d =
                        Math.sqrt(
                                Math.pow(TitanLairBuilder.kx(k) + 0.5 - p.x, 2)
                                        + Math.pow(TitanLairBuilder.ky(k) + 0.5 - p.y - 1, 2)
                                        + Math.pow(TitanLairBuilder.kz(k) + 0.5 - p.z, 2));
                if (d < from
                        || d > to
                        || (k * 0x9E3779B97F4A7C15L >>> 61) > 3
                        || c.temp.containsKey(k)
                        || taken(who, k, 0.6)) continue;
                c.temp.put(k, flesh);
                owner.put(k, c);
                put(w, k, flesh, 0);
                if (++n >= most) break;
            }
        }
    }

    private static void takeBack(World w, Cave c, java.util.function.LongPredicate which) {
        for (var it = c.temp.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!which.test(e.getKey())) continue;
            put(w, e.getKey(), "", 0);
            owner.remove(e.getKey());
            c.raised.remove(e.getKey());
            it.remove();
        }
    }

    private static void hill(
            World w,
            Store<EntityStore> es,
            Cave c,
            Map<Ref<EntityStore>, Vector3d> who,
            boolean up) {
        if (c.hill == null) c.hill = columns(w, c);
        if (!up) {
            takeBack(w, c, k -> c.hill().contains(k));
            return;
        }
        double[] h = c.centre.get(CaveShape.HALL);
        double r0 = (c.ring++ % 5) * 1.6 * c.s;
        int n = 0;
        for (long[] col : c.hill) {
            double d = Math.hypot(col[0] + 0.5 - h[0], col[1] + 0.5 - h[2]);
            if (d < r0 || d >= r0 + 1.6 * c.s) continue;
            long k = TitanLairBuilder.key((int) col[0], (int) col[2] + 1, (int) col[1]);
            if (taken(who, k, 1.2) || c.temp.containsKey(k)) continue;
            String top =
                    TitanEngine.blockName(blockAt(w, (int) col[0], (int) col[2], (int) col[1]));
            if (top == null
                    || top.isEmpty()
                    || blockAt(w, (int) col[0], (int) col[2] + 1, (int) col[1]) != 0
                    || blockAt(w, (int) col[0], (int) col[2] + 2, (int) col[1]) != 0) continue;
            c.temp.put(k, top);
            c.raised.add(k);
            put(w, k, top, 0);
            n++;
            if (n % 6 == 0)
                SleepingTitanManager.dust(
                        es, "shed", new Vector3d(col[0] + 0.5, col[2] + 1.5, col[1] + 0.5), 0.6);
        }
    }

    private static List<long[]> columns(World w, Cave c) {
        List<long[]> out = new ArrayList<>();
        double[] h = c.centre.get(CaveShape.HALL);
        int R = (int) Math.ceil(8 * c.s);
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                if (Math.hypot(dx, dz) > R) continue;
                int x = (int) Math.floor(h[0]) + dx, z = (int) Math.floor(h[2]) + dz;
                double top = TitanEngine.groundTop(w, x, z, (int) h[1] + 60, (int) h[1] + 3);
                if (!Double.isNaN(top) && top > h[1] + 3)
                    out.add(new long[] {x, z, (long) top - 1});
            }
        TitanEngine.log(
                "CAVE " + c.name + ": " + out.size() + " columns of hill over its hall breathe");
        return out;
    }

    public static int blockAt(World w, int x, int y, int z) {
        return io.at(w, x, y, z);
    }

    static int blockAt0(World w, int x, int y, int z) {
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        var bs =
                sec == null || !sec.isValid()
                        ? null
                        : sec.getStore()
                                .getComponent(
                                        sec,
                                        com.hypixel.hytale.server.core.universe.world.chunk.section
                                                .BlockSection.getComponentType());
        return bs == null ? -1 : bs.get(x, y, z);
    }

    static boolean stepTeeth(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who, boolean shut) {
        boolean moved = false;
        for (Tooth t : c.teeth)
            for (Col col : t.cols) {
                if (shut) {
                    if (col.dead || col.grown.size() >= t.dy) continue;
                    long last = col.last(),
                            next =
                                    TitanLairBuilder.key(
                                            TitanLairBuilder.kx(last),
                                            TitanLairBuilder.ky(last) + (t.upper ? -1 : 1),
                                            TitanLairBuilder.kz(last));
                    if (blockAt(
                                    w,
                                    TitanLairBuilder.kx(next),
                                    TitanLairBuilder.ky(next),
                                    TitanLairBuilder.kz(next))
                            != 0) {
                        col.dead = true;
                        continue;
                    }
                    if (col.grown.isEmpty()
                            && blockAt(
                                            w,
                                            TitanLairBuilder.kx(last),
                                            TitanLairBuilder.ky(last),
                                            TitanLairBuilder.kz(last))
                                    == 0) {
                        col.dead = true;
                        continue;
                    }
                    if (taken(who, next, 0.1)) {
                        io.push(w, c, who, next);
                        continue;
                    }
                    String tip = col.names[col.names.length - 1];
                    put(w, next, tip, tip.contains("Stalactite") && t.upper ? 8 : 0);
                    if (!col.grown.isEmpty() || col.cells.length > 0) put(w, last, t.body, 0);
                    col.grown.add(next);
                    c.toothOf.put(next, c.teeth.indexOf(t));
                    owner.put(next, c);
                    moved = true;
                } else {
                    if (col.grown.isEmpty()) {
                        col.dead = false;
                        continue;
                    }
                    long last = col.grown.remove(col.grown.size() - 1);
                    put(w, last, "", 0);
                    c.toothOf.remove(last);
                    owner.remove(last);
                    String tip = col.names[col.names.length - 1];
                    long now = col.last();
                    if (!col.grown.isEmpty() || c.body.contains(now) && owner.get(now) == c)
                        put(w, now, tip, tip.contains("Stalactite") && t.upper ? 8 : 0);
                    moved = true;
                }
            }
        if (moved) c.dirty = true;
        return moved;
    }

    private static void push0(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who, long k) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        double ox = Math.cos(c.face), oz = Math.sin(c.face);
        for (var e : who.entrySet()) {
            Vector3d p = e.getValue();
            if (Math.abs(p.x - TitanLairBuilder.kx(k) - 0.5) > 1.6
                    || Math.abs(p.z - TitanLairBuilder.kz(k) - 0.5) > 1.6) continue;
            double side = (p.x - c.teethAt[0]) * ox + (p.z - c.teethAt[2]) * oz;
            double v = side >= 0 ? 7 : -7;
            CombatMoveSelector.shove(w, es, e.getKey(), new Vector3d(ox * v, 3, oz * v));
        }
    }

    static void closeGum(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who) {
        String rock = c.sk.rock.pick(0.4);
        for (long k : c.gum) {
            if (c.gumPut.contains(k)
                    || taken(who, k, 0.2)
                    || blockAt(
                                    w,
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k),
                                    TitanLairBuilder.kz(k))
                            != 0) continue;
            c.gumPut.add(k);
            owner.put(k, c);
            put(w, k, rock, 0);
        }
    }

    static int regrow(World w, Cave c, Map<Ref<EntityStore>, Vector3d> who) {
        int layer = -1;
        for (long k : c.gum)
            if (!c.gumPut.contains(k)
                    && blockAt(
                                    w,
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k),
                                    TitanLairBuilder.kz(k))
                            == 0) layer = Math.max(layer, c.far.getOrDefault(k, -1));
        if (layer < 0) return 0;
        String rock = c.sk.rock.pick(0.4);
        int n = 0;
        for (long k : c.gum)
            if (c.far.getOrDefault(k, -1) == layer
                    && !c.gumPut.contains(k)
                    && !taken(who, k, 0.2)
                    && blockAt(
                                    w,
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k),
                                    TitanLairBuilder.kz(k))
                            == 0) {
                c.gumPut.add(k);
                owner.put(k, c);
                put(w, k, rock, 0);
                n++;
            }
        return n;
    }

    static void openGum(World w, Cave c) {
        for (long k : c.gumPut) {
            put(w, k, "", 0);
            owner.remove(k);
        }
        c.gumPut.clear();
    }

    static void startBite(World w, Cave c, String why) {
        if (c.state != ASLEEP || c.biting) return;
        c.biting = true;
        c.biteFor = 0;
        TitanEngine.log("CAVE " + c.name + ": bites (" + why + ")");
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d m = new Vector3d(c.teethAt[0], c.teethAt[1] + 2, c.teethAt[2]);
        CameraQuakeEffects.thump(es, c.name, CLS, "slam", m, 1, null);
        SleepingTitanManager.hear(es, "crash", m, 0.8);
    }

    private static void bite(
            World w, Store<EntityStore> es, Cave c, Map<Ref<EntityStore>, Vector3d> who, float dt) {
        c.biteFor += dt;
        if (c.biteFor < 0.9) {
            stepTeeth(w, c, who, true);
            stepTeeth(w, c, who, true);
        }
        if (c.biteFor >= 0.9 && c.biteFor - dt < 0.9) {
            double ox = Math.cos(c.face), oz = Math.sin(c.face);
            for (var e : who.entrySet()) {
                Vector3d p = e.getValue();
                double side = (p.x - c.teethAt[0]) * ox + (p.z - c.teethAt[2]) * oz,
                        along = Math.abs(-(p.x - c.teethAt[0]) * oz + (p.z - c.teethAt[2]) * ox);
                if (Math.abs(side) < 4 * c.s
                        && along < 8 * c.s
                        && Math.abs(p.y - c.teethAt[1] - 2) < 8)
                    hurt(w, es, e.getKey(), c, "bite", 20, new Vector3d(ox * 12, 5, oz * 12));
            }
        }
        if (c.biteFor > 1.5 && !stepTeeth(w, c, who, false)) {
            c.biting = false;
            TitanEngine.log("CAVE " + c.name + ": open again after its bite");
        }
    }

    static void wake(World w, Store<EntityStore> es, Cave c, String why) {
        if (c.state != ASLEEP) return;
        c.state = AWAKE;
        c.shutting = true;
        c.opening = false;
        c.biting = false;
        c.quiet = 0;
        c.blowAt = c.time + 6;
        c.gagged = false;
        c.dirty = true;
        Vector3d m = new Vector3d(c.teethAt[0], c.teethAt[1] + 2, c.teethAt[2]),
                h = new Vector3d(c.heartAt[0], c.heartAt[1], c.heartAt[2]);
        TitanEngine.log("CAVE " + c.name + ": wakes, " + why);
        CameraQuakeEffects.thump(es, c.name, CLS, "crash", m, 1, null);
        CameraQuakeEffects.thump(es, c.name + "-h", CLS, "heave", h, 1, null);
        SleepingTitanManager.hear(es, "roar", m, 0.55);
        SleepingTitanManager.hear(es, "push", h, 0.6);
        double ox = Math.cos(c.face), oz = Math.sin(c.face);
        for (int i = 0; i < 6; i++) {
            double up = 6 + 3 * i, side = (TitanEngine.rng.nextDouble() - 0.5) * 14 * c.s;
            int x = (int) Math.floor(c.teethAt[0] - ox * up - oz * side),
                    z = (int) Math.floor(c.teethAt[2] - oz * up + ox * side);
            double top = TitanEngine.groundTop(w, x, z, c.my + 70, c.my);
            if (!Double.isNaN(top)) {
                int j = i;
                after(
                        w,
                        0.2 * i + 0.3,
                        () ->
                                SleepingTitanManager.dust(
                                        w.getEntityStore().getStore(),
                                        j % 2 == 0 ? "hops" : "clods",
                                        new Vector3d(x + 0.5, top + 0.3, z + 0.5),
                                        0.7));
            }
        }
        save(c);
    }

    static void sleep(World w, Store<EntityStore> es, Cave c, String why) {
        if (c.state != AWAKE) return;
        c.state = ASLEEP;
        c.shutting = false;
        c.opening = false;
        c.gagged = false;
        c.dirty = true;
        takeBack(w, c, k -> true);
        openGum(w, c);
        for (Tooth t : c.teeth) for (Col col : t.cols) col.dead = false;
        while (stepTeeth(w, c, Map.of(), false)) {}
        hideBar(w, c, why);
        TitanEngine.log("CAVE " + c.name + ": sleeps again, " + why);
        save(c);
    }

    static void gag(World w, Cave c) {
        if (c.gagged || c.state != AWAKE) return;
        c.gagged = true;
        c.shutting = false;
        c.opening = true;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d m = new Vector3d(c.teethAt[0], c.teethAt[1] + 2, c.teethAt[2]);
        CameraQuakeEffects.thump(es, c.name, CLS, "slam", m, 1, null);
        SleepingTitanManager.hear(es, "roar", m, 0.8);
        TitanEngine.log(
                "CAVE "
                        + c.name
                        + ": gags, "
                        + c.toothBroken
                        + " of "
                        + c.toothCells
                        + " tooth blocks broken; its mouth opens");
    }

    static void die(World w, Store<EntityStore> es, Cave c, @Nullable Ref<EntityStore> by) {
        if (c.state == DEAD) return;
        c.state = DEAD;
        c.pool = 0;
        c.dirty = true;
        takeBack(w, c, k -> true);
        openGum(w, c);
        for (Tooth t : c.teeth) for (Col col : t.cols) col.dead = false;
        while (stepTeeth(w, c, Map.of(), false)) {}
        Vector3d h = new Vector3d(c.heartAt[0], c.heartAt[1], c.heartAt[2]);
        int n = 0;
        for (long k : c.heart) {
            put(w, k, "", 0);
            n++;
        }
        String item = TitanHealthConfig.heart(CLS), drop;
        int fy = (int) Math.floor(h.y) - 3;
        while (fy > c.my - 40
                && blockAt(w, (int) Math.floor(h.x), fy - 1, (int) Math.floor(h.z)) == 0) fy--;
        Vector3d on = new Vector3d(Math.floor(h.x) + 0.5, fy + 0.3, Math.floor(h.z) + 0.5);
        try {
            for (Holder<EntityStore> hh :
                    ItemComponent.generateItemDrops(
                            es, List.of(new ItemStack(item, 1)), on, new Rotation3f()))
                if (hh != null) es.addEntity(hh, AddReason.SPAWN);
            drop = "1 " + item + " on the chamber floor at " + TitanEngine.formatVector(on);
        } catch (RuntimeException e) {
            drop = "nothing (" + item + ": " + e + ")";
        }
        Vector3d m = new Vector3d(c.teethAt[0], c.teethAt[1] + 2, c.teethAt[2]);
        for (int i = 0; i < 3; i++) {
            int j = i;
            after(
                    w,
                    1.3 * i,
                    () -> {
                        Store<EntityStore> s2 = w.getEntityStore().getStore();
                        CameraQuakeEffects.thump(
                                s2, c.name + j, CLS, "heave", h, 1 - 0.3 * j, null);
                        SleepingTitanManager.hear(s2, "push", h, 0.5 - 0.05 * j);
                        SleepingTitanManager.dust(s2, "settle", m, 1 - 0.25 * j);
                    });
        }
        if (c.hill != null)
            for (int i = 0; i < c.hill.size(); i += Math.max(1, c.hill.size() / 8)) {
                long[] col = c.hill.get(i);
                after(
                        w,
                        1 + (i % 40) / 20.0,
                        () ->
                                SleepingTitanManager.dust(
                                        w.getEntityStore().getStore(),
                                        "settle",
                                        new Vector3d(col[0] + 0.5, col[2] + 1.2, col[1] + 0.5),
                                        0.6));
            }
        hideBar(w, c, "dead");
        for (long k : c.body) owner.remove(k);
        TitanEngine.log(
                String.format(
                        "CAVE %s dies: %d heart blocks gone, drops %s at %s; it is a plain cave"
                                + " now",
                        c.name, n, drop, TitanEngine.formatVector(h)));
        save(c);
    }

    public static void clear(World w, Consumer<String> reply) {
        List<String> gone = new ArrayList<>();
        for (java.util.Iterator<Cave> it = caves.values().iterator(); it.hasNext(); ) {
            Cave c = it.next();
            if (!c.world.equals(w.getName())) continue;
            if (c.state != DEAD) {
                c.state = DEAD;
                c.pool = 0;
                takeBack(w, c, k -> true);
                openGum(w, c);
                for (Tooth t : c.teeth) for (Col col : t.cols) col.dead = false;
                while (stepTeeth(w, c, Map.of(), false)) {}
                for (long k : c.heart) put(w, k, "", 0);
                hideBar(w, c, "cleared");
            }
            owner.values().removeIf(x -> x == c);
            it.remove();
            try {
                Files.deleteIfExists(dir(w).resolve(c.name + ".bin"));
            } catch (IOException e) {
                TitanEngine.log("CAVE " + c.name + ": its record could not be removed: " + e);
            }
            TitanEngine.log("CAVE " + c.name + " cleared: a plain cave now, its record forgotten");
            gone.add(c.name);
        }
        if (!gone.isEmpty())
            reply.accept("caves cleared (plain caves now, no reward): " + String.join(", ", gone));
    }

    public static void list(World w, Consumer<String> reply) {
        for (Cave c : caves.values())
            if (c.world.equals(w.getName()))
                reply.accept(
                        String.format(
                                "cave %s: skin %s, %s, mouth at %s",
                                c.name,
                                c.skin,
                                new String[] {"asleep", "awake", "dead"}[c.state],
                                c.teethAt == null
                                        ? c.mx + " " + c.my + " " + c.mz
                                        : TitanEngine.formatVector(
                                                new Vector3d(
                                                        c.teethAt[0],
                                                        c.teethAt[1],
                                                        c.teethAt[2]))));
    }

    static final List<String> BLOWS = List.of("swallow", "squeeze", "cough", "stalactites");

    static void blow(
            World w,
            Store<EntityStore> es,
            Cave c,
            Map<Ref<EntityStore>, Vector3d> who,
            Map<Long, Byte> where,
            @Nullable String asked,
            boolean harmless) {
        int deepest = 0;
        for (byte b : where.values()) deepest = Math.max(deepest, b);
        String b = asked;
        if (b == null) {
            double r = TitanEngine.rng.nextDouble();
            b =
                    deepest <= CaveShape.THROAT
                            ? (r < 0.55 ? "cough" : "swallow")
                            : deepest <= CaveShape.GULLET
                                    ? (r < 0.35
                                            ? "squeeze"
                                            : r < 0.7
                                                    ? "stalactites"
                                                    : r < 0.85 ? "swallow" : "cough")
                                    : (r < 0.4 ? "squeeze" : r < 0.75 ? "stalactites" : "swallow");
        }
        Vector3d h = new Vector3d(c.heartAt[0], c.heartAt[1], c.heartAt[2]),
                m = new Vector3d(c.teethAt[0], c.teethAt[1] + 2, c.teethAt[2]);
        double ox = Math.cos(c.face), oz = Math.sin(c.face);
        TitanEngine.log(
                "CAVE "
                        + c.name
                        + ": "
                        + b
                        + (harmless ? " (harmless)" : "")
                        + ", "
                        + where.size()
                        + " inside, deepest "
                        + CaveShape.ZONE[deepest]);
        switch (b) {
            case "swallow" -> {
                CameraQuakeEffects.thump(es, c.name, CLS, "heave", h, 1, null);
                SleepingTitanManager.hear(es, "stir", h, 0.45);
                for (var e : who.entrySet()) {
                    Byte z = zoneAt(c, e.getValue());
                    if (z == null || z >= CaveShape.STOMACH) continue;
                    double[] to =
                            c.centre.get(
                                    z <= CaveShape.THROAT ? CaveShape.HALL : CaveShape.STOMACH);
                    Vector3d v = new Vector3d(to[0] - e.getValue().x, 0, to[2] - e.getValue().z);
                    if (v.length() > 0.1) v.normalize(9);
                    v.y = 2;
                    hurt(w, es, e.getKey(), c, b, harmless ? 0 : 0, v);
                }
            }
            case "squeeze" -> {
                Ref<EntityStore> r = nearest(c, who, CaveShape.HALL);
                if (r == null) return;
                Vector3d p = who.get(r);
                SleepingTitanManager.hear(es, "tear", p, 0.5);
                CameraQuakeEffects.thump(es, c.name, CLS, "push", p, 0.8, null);
                Map<Ref<EntityStore>, Vector3d> one = Map.of(r, p);
                int before = c.temp.size();
                walls(w, c, one, who, true, 1.6, 4.5, 90);
                int got = c.temp.size() - before;
                Byte z = zoneAt(c, p);
                double[] mid = c.centre.get(z == null ? CaveShape.HALL : z);
                Vector3d v = new Vector3d(mid[0] - p.x, 0, mid[2] - p.z);
                if (v.length() > 0.1) v.normalize(6);
                v.y = 3;
                if (got >= 10) hurt(w, es, r, c, b, harmless ? 0 : 14, v);
                after(w, 1.5, () -> takeBack(w, c, k -> !c.hill().contains(k)));
            }
            case "cough" -> {
                CameraQuakeEffects.thump(es, c.name, CLS, "burst", m, 1, null);
                SleepingTitanManager.hear(es, "burst", m, 0.7);
                SleepingTitanManager.hear(es, "blow", h, 0.5);
                for (int i = 0; i < 4; i++)
                    SleepingTitanManager.dust(
                            es,
                            i == 0 ? "erupt" : "hops",
                            new Vector3d(
                                    m.x + ox * (1 + 3 * i), m.y + i * 0.6, m.z + oz * (1 + 3 * i)),
                            1.1 - 0.15 * i);
                for (var e : who.entrySet()) {
                    Byte z = zoneAt(c, e.getValue());
                    if (z == null) continue;
                    double[] to =
                            z <= CaveShape.HALL
                                    ? new double[] {m.x + ox * 20, 0, m.z + oz * 20}
                                    : c.centre.get(CaveShape.HALL);
                    Vector3d v = new Vector3d(to[0] - e.getValue().x, 0, to[2] - e.getValue().z);
                    if (v.length() > 0.1) v.normalize(z <= CaveShape.THROAT ? 16 : 11);
                    v.y = 6;
                    hurt(w, es, e.getKey(), c, b, harmless ? 0 : 6, v);
                }
            }
            case "stalactites" -> {
                Ref<EntityStore> r = nearest(c, who, CaveShape.MOUTH);
                if (r == null) return;
                Vector3d p = who.get(r);
                int x = (int) Math.floor(p.x),
                        z = (int) Math.floor(p.z),
                        y = (int) Math.floor(p.y) + 2,
                        top = -1;
                for (int k = 0; k < 16; k++)
                    if (blockAt(w, x, y + k, z) > 0) {
                        top = y + k;
                        break;
                    }
                if (top < 0) return;
                SleepingTitanManager.dust(
                        es, "shed", new Vector3d(x + 0.5, top - 0.2, z + 0.5), 0.8);
                SleepingTitanManager.hear(es, "shake", new Vector3d(x + 0.5, top, z + 0.5), 0.7);
                c.stones =
                        new double[] {
                            x + 0.5, top, z + 0.5, Math.floor(p.y), c.time + 1.0, harmless ? 1 : 0
                        };
            }
            default -> TitanEngine.log("CAVE " + c.name + ": no blow " + b);
        }
    }

    private static void fall(
            World w, Store<EntityStore> es, Cave c, Map<Ref<EntityStore>, Vector3d> who) {
        double[] s = c.stones;
        c.stones = null;
        Vector3d floor = new Vector3d(s[0], s[3] + 0.3, s[2]);
        SleepingTitanManager.dust(es, "crash", floor, 0.7);
        SleepingTitanManager.hear(es, "tear", floor, 0.8);
        for (var e : who.entrySet()) {
            Vector3d p = e.getValue();
            if (Math.hypot(p.x - s[0], p.z - s[2]) < 1.6 && p.y < s[1])
                hurt(w, es, e.getKey(), c, "stalactite", s[5] > 0 ? 0 : 18, null);
        }
    }

    @Nullable
    private static Ref<EntityStore> nearest(
            Cave c, Map<Ref<EntityStore>, Vector3d> who, byte from) {
        Ref<EntityStore> best = null;
        int bf = -1;
        for (var e : who.entrySet()) {
            Byte z = zoneAt(c, e.getValue());
            Integer f = c.far.get(key(e.getValue()));
            if (z == null || z < from) continue;
            int ff = f == null ? 0 : f;
            if (ff > bf) {
                bf = ff;
                best = e.getKey();
            }
        }
        return best;
    }

    private static void hurt(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> r,
            Cave c,
            String what,
            float n,
            @Nullable Vector3d push) {
        if (c.test || TitanCombatController.creative(es, r)) {
            TitanEngine.log(
                    "CAVE "
                            + c.name
                            + ": "
                            + what
                            + " left out ("
                            + (c.test ? "test" : "creative")
                            + ")");
            return;
        }
        if (push != null) CombatMoveSelector.shove(w, es, r, push);
        if (n > 0)
            SafeExecutor.on(
                    w,
                    () -> {
                        if (r.isValid())
                            DamageSystems.executeDamage(
                                    r, es, new Damage(Damage.NULL_SOURCE, DamageCause.PHYSICAL, n));
                    });
        TitanEngine.log(
                String.format(
                        "CAVE %s: %s, %.0f damage%s",
                        c.name,
                        what,
                        n,
                        push == null
                                ? ""
                                : String.format(
                                        ", pushed %.0f blocks/s", Math.hypot(push.x, push.z))));
    }

    private static final Map<java.util.UUID, String> barOf = new HashMap<>();
    private static final Map<Ref<EntityStore>, Double> swung = new HashMap<>();

    static void hurtHeart(
            World w,
            Store<EntityStore> es,
            Cave c,
            float hp,
            @Nullable Ref<EntityStore> by,
            String with) {
        if (c.state == DEAD) return;
        if (c.state == ASLEEP) wake(w, es, c, "its heart was struck");
        if (by != null) {
            Double t = swung.get(by);
            if (t != null && c.time - t < 0.3) return;
            swung.put(by, c.time);
        }
        float before = c.pool;
        c.pool = Math.max(0, c.pool - hp / TitanHealthConfig.size(CLS).pool());
        c.dirty = true;
        Vector3d h = new Vector3d(c.heartAt[0], c.heartAt[1], c.heartAt[2]);
        SleepingTitanManager.hear(es, "biteCrystal", h, 0.7);
        SleepingTitanManager.dust(es, "crack", h, 0.6);
        TitanEngine.log(
                String.format(
                        "CAVE %s heart: %s, %.1f HP, %.1f%% -> %.1f%%",
                        c.name, with, hp, before * 100, c.pool * 100));
        if (c.pool <= 0) die(w, es, c, by);
    }

    private static void bar(
            World w,
            Store<EntityStore> es,
            Cave c,
            Map<Ref<EntityStore>, Vector3d> who,
            Map<Long, Byte> where) {
        if ((int) (c.time * 20) % 4 != 0) return;
        for (PlayerRef p : w.getPlayerRefs()) {
            Vector3d at = p.getTransform() == null ? null : p.getTransform().getPosition();
            boolean near =
                    at != null
                            && (zoneAt(c, at) != null
                                    || at.distance(c.heartAt[0], c.heartAt[1], c.heartAt[2])
                                            < 90 * c.s);
            String had = barOf.get(p.getUuid());
            Integer id = myId(es, p);
            if (id == null) continue;
            if (near) {
                p.getPacketHandler()
                        .writeNoCache(
                                new UpdateBossBar(
                                        id,
                                        Message.raw(c.title()).getFormattedMessage(),
                                        false,
                                        false,
                                        c.pool));
                if (had == null)
                    TitanEngine.log("CAVE " + c.name + ": boss bar shown to " + p.getUsername());
                barOf.put(p.getUuid(), c.name);
            } else if (c.name.equals(had)) {
                p.getPacketHandler().writeNoCache(new UpdateBossBar(id, null, true, false, null));
                barOf.remove(p.getUuid());
            }
        }
    }

    private static void hideBar(World w, Cave c, String why) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (PlayerRef p : w.getPlayerRefs()) {
            if (!c.name.equals(barOf.get(p.getUuid()))) continue;
            Integer id = myId(es, p);
            if (id != null)
                p.getPacketHandler().writeNoCache(new UpdateBossBar(id, null, true, false, null));
            barOf.remove(p.getUuid());
        }
        TitanEngine.log("CAVE " + c.name + ": boss bar hidden, " + why);
    }

    @Nullable
    private static Integer myId(Store<EntityStore> es, PlayerRef p) {
        Ref<EntityStore> r = p.getReference();
        if (r == null || !r.isValid()) return null;
        NetworkId n = es.getComponent(r, NetworkId.getComponentType());
        return n == null ? null : n.getId();
    }

    @Nullable
    static Cave at(int x, int y, int z) {
        Cave c = owner.get(TitanLairBuilder.key(x, y, z));
        return c == null || c.state == DEAD ? null : c;
    }

    public static final class OnDamage extends EntityEventSystem<EntityStore, DamageBlockEvent> {
        public OnDamage() {
            super(DamageBlockEvent.class);
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Archetype.empty();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull DamageBlockEvent ev) {
            if (ev.isCancelled() || ev.getChunkGrid() != null) return;
            SafeExecutor.run(
                    "CaveDamage",
                    () -> {
                        var t = ev.getTargetBlock();
                        Cave c = at(t.x, t.y, t.z);
                        if (c == null) return;
                        long k = TitanLairBuilder.key(t.x, t.y, t.z);
                        World w = store.getExternalData().getWorld();
                        if (c.heart.contains(k)) {
                            ev.setDamage(0);
                            ev.setCancelled(true);
                            return;
                        }
                        ev.setDamage(
                                ev.getDamage() / TitanHealthConfig.classes.getOrDefault(CLS, 2.6f));
                        if (c.state == ASLEEP && (c.toothOf.containsKey(k) || c.lip.contains(k)))
                            SafeExecutor.on(
                                    w,
                                    () ->
                                            startBite(
                                                    w,
                                                    c,
                                                    "somebody mines its "
                                                            + (c.toothOf.containsKey(k)
                                                                    ? "teeth"
                                                                    : "lip")));
                    });
        }
    }

    public static final class OnBreak extends EntityEventSystem<EntityStore, BreakBlockEvent> {
        public OnBreak() {
            super(BreakBlockEvent.class);
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Archetype.empty();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull BreakBlockEvent ev) {
            if (ev.isCancelled() || ev.getChunkGrid() != null) return;
            SafeExecutor.run(
                    "CaveBreak",
                    () -> {
                        var t = ev.getTargetBlock();
                        Cave c = at(t.x, t.y, t.z);
                        if (c == null) return;
                        long k = TitanLairBuilder.key(t.x, t.y, t.z);
                        World w = store.getExternalData().getWorld();
                        if (c.heart.contains(k)) {
                            ev.setCancelled(true);
                            return;
                        }
                        SafeExecutor.on(w, () -> broken(w, c, k));
                    });
        }
    }

    static void broken(World w, Cave c, long k) {
        c.dirty = true;
        owner.remove(k);
        c.temp.remove(k);
        Integer ti = c.toothOf.remove(k);
        if (ti != null) {
            c.toothBroken++;
            for (Col col : c.teeth.get(ti).cols) {
                if (col.grown.remove(k) || java.util.Arrays.stream(col.cells).anyMatch(v -> v == k))
                    col.dead = true;
            }
            if (c.state == ASLEEP) startBite(w, c, "a tooth broken");
            if (c.state == AWAKE && c.toothBroken >= Math.max(10, gagShare * c.toothCells))
                gag(w, c);
            return;
        }
        if (c.gumPut.remove(k)) return;
        if (c.lip.contains(k) && c.state == ASLEEP) startBite(w, c, "its lip broken");
        Integer bi = c.boneOf.get(k);
        if (bi != null && !c.boneGone.contains((long) bi)) {
            int n = c.boneHit.merge((long) bi, 1, Integer::sum), of = c.bones.get(bi).size();
            if (n >= Math.max(1, of / 2)) {
                c.boneGone.add((long) bi);
                float take = Math.min(0.03f, 0.3f - c.taken);
                if (take > 0) {
                    c.taken += take;
                    c.pool = Math.max(0.001f, c.pool - take);
                }
                Store<EntityStore> es = w.getEntityStore().getStore();
                Vector3d at =
                        new Vector3d(
                                TitanLairBuilder.kx(k) + 0.5,
                                TitanLairBuilder.ky(k) + 0.5,
                                TitanLairBuilder.kz(k) + 0.5);
                SleepingTitanManager.hear(es, "roar", at, 0.7);
                CameraQuakeEffects.thump(es, c.name, CLS, "shake", at, 0.8, null);
                if (c.state == ASLEEP) wake(w, es, c, "its " + c.boneNames.get(bi) + " is broken");
                TitanEngine.log(
                        String.format(
                                "CAVE %s: its %s is broken (%d of %d blocks), the heart loses"
                                        + " %.0f%%, %.0f%% in all of 30%%; heart %.1f%%",
                                c.name,
                                c.boneNames.get(bi),
                                n,
                                of,
                                take * 100,
                                c.taken * 100,
                                c.pool * 100));
            }
        }
    }

    public static final class OnAttack
            extends EntityEventSystem<
                    EntityStore,
                    com.hypixel.hytale.server.core.modules.interaction.event
                            .InteractionChainStartEvent> {
        public OnAttack() {
            super(
                    com.hypixel.hytale.server.core.modules.interaction.event
                            .InteractionChainStartEvent.class);
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Archetype.empty();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull
                        com.hypixel.hytale.server.core.modules.interaction.event
                                        .InteractionChainStartEvent
                                ev) {
            if (ev.isCancelled()
                    || ev.getType() != com.hypixel.hytale.protocol.InteractionType.Primary) return;
            var d = ev.getChain().getChainData();
            if (d == null || d.blockPosition == null || d.chunkGridNetworkId != 0) return;
            Cave c = at(d.blockPosition.x, d.blockPosition.y, d.blockPosition.z);
            if (c == null
                    || !c.heart.contains(
                            TitanLairBuilder.key(
                                    d.blockPosition.x, d.blockPosition.y, d.blockPosition.z)))
                return;
            Ref<EntityStore> r = chunk.getReferenceTo(index);
            SafeExecutor.run(
                    "CaveAttack",
                    () -> {
                        var pl =
                                store.getComponent(
                                        r,
                                        com.hypixel.hytale.server.core.entity.entities.Player
                                                .getComponentType());
                        ItemStack held =
                                pl == null || pl.getInventory() == null
                                        ? null
                                        : pl.getInventory()
                                                .getHotbar()
                                                .getItemStack(
                                                        (short)
                                                                pl.getInventory()
                                                                        .getActiveHotbarSlot());
                        if (held != null && ItemStack.isEmpty(held)) held = null;
                        World w = store.getExternalData().getWorld();
                        if (TitanPartDamageHandler.miningTool(held) != null) {
                            TitanEngine.log(
                                    "CAVE "
                                            + c.name
                                            + " heart: "
                                            + TitanPartDamageHandler.miningTool(held)
                                            + " does nothing, only weapons hurt it");
                            return;
                        }
                        String with = TitanPartDamageHandler.weaponId(held);
                        float hp = TitanHealthConfig.weaponHp(with);
                        SafeExecutor.on(
                                w,
                                () -> hurtHeart(w, w.getEntityStore().getStore(), c, hp, r, with));
                    });
        }
    }

    private static boolean digs;
    private static long since;

    public static void spawn(
            World w,
            Vector3d at,
            double yaw,
            String skin,
            @Nullable Integer seed,
            @Nullable Float scale,
            Consumer<String> reply) {
        if (!read.contains(w)) {
            read.add(w);
            readAll(w);
        }
        CaveSkin sk = CaveSkin.ALL.get(skin);
        if (sk == null) {
            reply.accept("no cave skin " + skin + "; have " + CaveSkin.ALL.keySet());
            return;
        }
        if (digs && System.nanoTime() - since < 180e9) {
            reply.accept("another cave is being dug");
            return;
        }
        long sd = seed != null ? seed : 1 + TitanEngine.rng.nextInt(999999);
        double s = scale != null ? KinematicRig.clamp(scale, 0.8, 1.3) : 1;
        double fx = -Math.sin(yaw), fz = -Math.cos(yaw), face = Math.atan2(-fz, -fx);
        int x0 = (int) Math.floor(at.x + fx * 4),
                y0 = (int) Math.floor(at.y),
                z0 = (int) Math.floor(at.z + fz * 4);
        if (TitanCombatController.nearSpawn(w, new Vector3d(x0, y0, z0))) {
            reply.accept("refused: too near the spawn");
            return;
        }
        reply.accept(
                "looking at the hill ahead for a " + sk.name + ", seed " + sd + ", scale " + s);
        dig(
                w,
                sk,
                sd,
                s,
                x0,
                y0,
                z0,
                face,
                m -> reply.accept("refused: " + m),
                c ->
                        reply.accept(
                                c.name
                                        + " ("
                                        + sk.name
                                        + ") lies in the hill, asleep; its mouth is at "
                                        + (int) c.teethAt[0]
                                        + " "
                                        + (int) c.teethAt[1]
                                        + " "
                                        + (int) c.teethAt[2]));
    }

    static void dig(
            World w,
            CaveSkin sk,
            long sd,
            double s,
            int x0,
            int y0,
            int z0,
            double face,
            Consumer<String> refused,
            Consumer<Cave> yes) {
        dig(w, sk, sd, s, x0, y0, z0, face, false, refused, yes);
    }

    static void dig(
            World w,
            CaveSkin sk,
            long sd,
            double s,
            int x0,
            int y0,
            int z0,
            double face,
            boolean wildFoot,
            Consumer<String> refused,
            Consumer<Cave> yes) {
        if (digs && System.nanoTime() - since < 180e9) {
            refused.accept("another cave is being dug");
            return;
        }
        int R = CaveShape.reach(s);
        digs = true;
        since = System.nanoTime();
        int gen = SleepingTitanManager.generation;
        Consumer<String> no =
                m -> {
                    digs = false;
                    refused.accept(m);
                    TitanEngine.log(
                            "CAVE " + sk.id + " at " + x0 + " " + y0 + " " + z0 + " refused: " + m);
                };
        SleepingTitanManager.loaded(
                w,
                new int[] {x0 - R, Math.max(0, y0 - 40), z0 - R},
                new int[] {x0 + R, Math.min(319, y0 + 80), z0 + R},
                () -> {
                    int side = 2 * R + 1;
                    double[] high = new double[side * side];
                    for (int b0 = 0; b0 < side; b0++) {
                        int b = b0;
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        side * 40, SleepingTitanManager.readsPerTick),
                                () -> {
                                    for (int a = 0; a < side; a++)
                                        high[b * side + a] =
                                                TitanEngine.groundTop(
                                                        w,
                                                        x0 - R + a,
                                                        z0 - R + b,
                                                        Math.min(318, y0 + 79),
                                                        Math.max(1, y0 - 30));
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                CaveShape.Ground g =
                                        (x, z) -> {
                                            int a = x - x0 + R, b = z - z0 + R;
                                            return a < 0 || b < 0 || a >= side || b >= side
                                                    ? Double.NaN
                                                    : high[b * side + a];
                                        };
                                double top0 = g.top(x0, z0);
                                int fy = !wildFoot || Double.isNaN(top0) ? y0 : (int) top0;
                                CompletableFuture.supplyAsync(
                                                () -> CaveShape.fit(sk, sd, s, x0, fy, z0, face, g))
                                        .whenCompleteAsync(
                                                SafeExecutor.done((p, err) -> {
                                                    if (err != null) {
                                                        TitanEngine.log("CAVE plan: " + err);
                                                        no.accept(
                                                                "it could not be worked out: "
                                                                        + err);
                                                    } else if (p.no != null) no.accept(p.no);
                                                    else if (gen != SleepingTitanManager.generation)
                                                        no.accept("it was broken off");
                                                    else checks(w, sk, sd, s, p, no, yes);
                                                }),
                                                w);
                            });
                });
    }

    private static void checks(
            World w,
            CaveSkin sk,
            long seed,
            double s,
            CaveShape.Plan p,
            Consumer<String> no,
            Consumer<Cave> yes) {
        BaseProtectionRules.Ban ban = PlayerClaimTracker.ban(w, TitanSpecies.SPIDER, 1);
        double clear = 40 * s;
        for (double[] at :
                new double[][] {
                    p.teethAt,
                    p.centre.get(CaveShape.HALL),
                    p.centre.get(CaveShape.STOMACH),
                    p.heartAt
                }) {
            if (TitanCombatController.nearSpawn(w, new Vector3d(at[0], at[1], at[2]))) {
                no.accept("part of it would lie too near the spawn");
                return;
            }
            if (ban.house(at[0], at[2]) < clear) {
                no.accept(
                        String.format(
                                "a base is %.0f blocks from its %s; it keeps %.0f away",
                                ban.house(at[0], at[2]),
                                at == p.teethAt ? "mouth" : "body",
                                clear));
                return;
            }
        }
        int i = 0;
        for (long k : p.set.keySet())
            if (i++ % 16 == 0
                    && ban.house(TitanLairBuilder.kx(k), TitanLairBuilder.kz(k)) < 24 * s) {
                no.accept(
                        "a base is too near its body at "
                                + TitanLairBuilder.kx(k)
                                + " "
                                + TitanLairBuilder.kz(k));
                return;
            }
        List<Map.Entry<Long, String>> all = new ArrayList<>(p.set.entrySet());
        all.sort(
                java.util.Comparator.comparingLong(e ->
                        (long) (TitanLairBuilder.kx(e.getKey()) >> 5) << 40
                                ^ (long) (TitanLairBuilder.kz(e.getKey()) >> 5) << 16
                                ^ -TitanLairBuilder.ky(e.getKey())));
        String[] why = {null};
        List<long[]> change = new ArrayList<>(all.size());
        WildTitanSpawner.Rules r = WildTitanSpawner.rules;
        Map<Integer, Boolean> made = new HashMap<>();
        int[] madeN = {0}, seenN = {0};
        int some = 4000;
        for (int from = 0; from < all.size(); from += some) {
            List<Map.Entry<Long, String>> part =
                    all.subList(from, Math.min(all.size(), from + some));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(4 * part.size(), SleepingTitanManager.readsPerTick),
                    () -> {
                        if (why[0] != null) return;
                        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                        for (Map.Entry<Long, String> e : part) {
                            int x = TitanLairBuilder.kx(e.getKey()),
                                    y = TitanLairBuilder.ky(e.getKey()),
                                    z = TitanLairBuilder.kz(e.getKey());
                            if (!eye.at(x, y, z)) {
                                why[0] = "the ground is not loaded";
                                return;
                            }
                            int was = eye.blocks.get(x, y, z);
                            FluidSection f =
                                    eye.ref
                                            .getStore()
                                            .getComponent(eye.ref, FluidSection.getComponentType());
                            if (f != null
                                    && f.getFluidId(x, y, z) > 0
                                    && !p.fluid.containsKey(e.getKey())) {
                                why[0] = "wet: water or lava at " + x + " " + y + " " + z;
                                return;
                            }
                            if (was > 0
                                    && (eye.extra(x, y, z) && WildTitanSpawner.placed(eye, x, y, z)
                                            || eye.full(x, y, z))) {
                                why[0] =
                                        "built: "
                                                + TitanEngine.blockName(was)
                                                + " at "
                                                + x
                                                + " "
                                                + y
                                                + " "
                                                + z;
                                return;
                            }
                            if (was > 0
                                    && SleepingTitanManager.unbreakable(w, Set.of(was)) != null) {
                                why[0] = TitanEngine.blockName(was) + " may not be broken here";
                                return;
                            }
                            if (!TitanCombatController.mayChange(w, eye, x, y, z)) {
                                why[0] = "nothing may be changed at " + x + " " + y + " " + z;
                                return;
                            }
                            if (was > 0
                                    && made.computeIfAbsent(
                                            was,
                                            b0 -> {
                                                String n = TitanEngine.blockName(b0);
                                                return r.built != null
                                                        && !n.startsWith("Plant_")
                                                        && !r.natural.contains(n)
                                                        && r.built.matcher(n).find();
                                            })
                                    && ++madeN[0] > 6) {
                                why[0] =
                                        "built: blocks somebody has made, like "
                                                + TitanEngine.blockName(was)
                                                + " at "
                                                + x
                                                + " "
                                                + y
                                                + " "
                                                + z;
                                return;
                            }
                            if (++seenN[0] % 64 == 1 && r.never != null) {
                                var env =
                                        eye.ref
                                                .getStore()
                                                .getComponent(
                                                        eye.ref,
                                                        com.hypixel.hytale.server.core.universe
                                                                .world.chunk.section
                                                                .EnvironmentSection
                                                                .getComponentType());
                                var en =
                                        env == null
                                                ? null
                                                : com.hypixel.hytale.server.core.asset.type
                                                        .environment.config.Environment
                                                        .getAssetMap()
                                                        .getAsset(env.get(x, y, z));
                                if (en != null
                                        && en.getId() != null
                                        && r.never.matcher(en.getId()).find()) {
                                    why[0] = "this is " + en.getId();
                                    return;
                                }
                            }
                            int now = id(e.getValue());
                            if (now != was)
                                change.add(
                                        new long[] {
                                            e.getKey(), now, p.turned.getOrDefault(e.getKey(), 0)
                                        });
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (why[0] != null) {
                        no.accept(why[0]);
                        return;
                    }
                    if (!missing.isEmpty()) TitanEngine.log("CAVE: the game has no " + missing);
                    Cave c = from(w, sk, seed, s, p);
                    long[] cost = {0};
                    int[] dear = {0};
                    for (int from = 0; from < change.size(); from += 400) {
                        List<long[]> part =
                                change.subList(from, Math.min(change.size(), from + 400));
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        part.size(), SleepingTitanManager.blocksPerTick),
                                () -> {
                                    long t0 = System.nanoTime();
                                    for (long[] o : part)
                                        BlockReleaseQueue.set(
                                                w,
                                                TitanLairBuilder.kx(o[0]),
                                                TitanLairBuilder.ky(o[0]),
                                                TitanLairBuilder.kz(o[0]),
                                                -1,
                                                (int) o[1],
                                                (int) o[2],
                                                0,
                                                BlockReleaseQueue.SILENT | 8);
                                    long d = System.nanoTime() - t0;
                                    cost[0] += d;
                                    if (d / 1000 > dear[0]) dear[0] = (int) (d / 1000);
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                int wet = pool(w, p);
                                int ores = ores(w, c);
                                caves.put(c.name, c);
                                index(c);
                                save(c);
                                digs = false;
                                String line =
                                        String.format(
                                                "CAVE dig %s: %d blocks changed in batches of 400,"
                                                    + " %.1f ms in all, dearest batch %.2f ms; pool"
                                                    + " %d of %s; %d ores near the mouth turned to"
                                                    + " rock; mouth %d %d %d, heart %s",
                                                c.name,
                                                change.size(),
                                                cost[0] / 1e6,
                                                dear[0] / 1000.0,
                                                wet,
                                                sk.pool,
                                                ores,
                                                p.mx,
                                                p.my,
                                                p.mz,
                                                TitanEngine.formatVector(
                                                        new Vector3d(
                                                                p.heartAt[0],
                                                                p.heartAt[1],
                                                                p.heartAt[2])));
                                TitanEngine.log(line);
                                yes.accept(c);
                            });
                });
    }

    private static int pool(World w, CaveShape.Plan p) {
        Fluid f =
                Fluid.getAssetMap()
                        .getAsset(
                                p.fluid.isEmpty()
                                        ? "Poison_Source"
                                        : p.fluid.values().iterator().next());
        if (f == null) {
            TitanEngine.log("CAVE: the game has no fluid " + p.fluid.values().iterator().next());
            return 0;
        }
        int fid = Fluid.getAssetMap().getIndex(f.getId()), n = 0;
        for (long k : p.fluid.keySet()) {
            int x = TitanLairBuilder.kx(k), y = TitanLairBuilder.ky(k), z = TitanLairBuilder.kz(k);
            Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
            FluidSection fs =
                    sec == null || !sec.isValid()
                            ? null
                            : sec.getStore().getComponent(sec, FluidSection.getComponentType());
            if (fs != null && fs.setFluid(x, y, z, fid, (byte) f.getMaxFluidLevel())) n++;
        }
        return n;
    }

    private static int ores(World w, Cave c) {
        int n = 0, R = 14;
        String rock = c.sk.rock.pick(0.3);
        int cx = (int) c.teethAt[0], cy = (int) c.teethAt[1], cz = (int) c.teethAt[2];
        for (int x = cx - R; x <= cx + R; x++)
            for (int y = cy - 6; y <= cy + R; y++)
                for (int z = cz - R; z <= cz + R; z++) {
                    int id = blockAt(w, x, y, z);
                    if (id > 0
                            && OreDistribution.is(id)
                            && !c.body.contains(TitanLairBuilder.key(x, y, z))
                            && BlockReleaseQueue.set(
                                    w, x, y, z, id, id(rock), 0, 0, BlockReleaseQueue.SILENT | 8))
                        n++;
                }
        return n;
    }

    static Cave from(World w, CaveSkin sk, long seed, double s, CaveShape.Plan p) {
        Cave c = new Cave();
        int n = 1;
        while (caves.containsKey("cave" + n)
                || w != null && Files.exists(dir(w).resolve("cave" + n + ".bin"))) n++;
        c.name = "cave" + n;
        c.skin = sk.id;
        c.world = w == null ? "offline" : w.getName();
        c.seed = seed;
        c.s = s;
        c.mx = p.mx;
        c.my = p.my;
        c.mz = p.mz;
        c.face = p.face;
        c.sk = sk;
        c.zone.putAll(p.zone);
        c.far.putAll(p.far);
        c.gumFar = p.gumFar;
        c.gum.addAll(p.gum);
        c.heart.addAll(p.heart);
        c.breath = p.breath.stream().mapToLong(Long::longValue).toArray();
        c.teethAt = p.teethAt;
        c.inside = p.inside;
        c.heartAt = p.heartAt;
        c.poolAt = p.poolAt;
        c.centre.putAll(p.centre);
        for (var e : p.set.entrySet()) if (!e.getValue().isEmpty()) c.body.add(e.getKey());
        for (long g : p.gum)
            for (int dx = -3; dx <= 3; dx++)
                for (int dy = -3; dy <= 3; dy++)
                    for (int dz = -3; dz <= 3; dz++) {
                        long k =
                                TitanLairBuilder.key(
                                        TitanLairBuilder.kx(g) + dx,
                                        TitanLairBuilder.ky(g) + dy,
                                        TitanLairBuilder.kz(g) + dz);
                        if (!p.zone.containsKey(k) && !p.set.containsKey(k)) c.body.add(k);
                    }
        for (CaveShape.Tooth t : p.teeth) {
            Tooth q = new Tooth();
            q.upper = t.upper;
            q.dy = Math.abs(t.dy);
            q.body = sk.tooth.pick(0.3);
            Map<Long, List<long[]>> cols = new LinkedHashMap<>();
            for (long[] cell : t.cells)
                cols.computeIfAbsent(
                                (long) TitanLairBuilder.kx(cell[0]) << 32
                                        | TitanLairBuilder.kz(cell[0]) & 0xffffffffL,
                                k -> new ArrayList<>())
                        .add(cell);
            for (List<long[]> l : cols.values()) {
                l.sort(
                        java.util.Comparator.comparingInt(a ->
                                t.upper ? -TitanLairBuilder.ky(a[0]) : TitanLairBuilder.ky(a[0])));
                long[] cells = new long[l.size()];
                String[] names = new String[l.size()];
                for (int i = 0; i < l.size(); i++) {
                    cells[i] = l.get(i)[0];
                    names[i] = t.names.get((int) l.get(i)[1]);
                }
                q.cols.add(new Col(cells, names));
            }
            c.teeth.add(q);
        }
        for (CaveShape.Bone b : p.bones) {
            c.boneNames.add(b.name());
            c.bones.add(new HashSet<>(b.cells()));
        }
        for (int i = 0; i < p.growths.size(); i++) {
            c.boneNames.add("growth " + (i + 1));
            c.bones.add(new HashSet<>(p.growths.get(i)));
        }
        derive(c);
        return c;
    }

    private static void derive(Cave c) {
        c.toothCells = 0;
        c.toothOf.clear();
        c.boneOf.clear();
        c.lip.clear();
        for (int i = 0; i < c.teeth.size(); i++)
            for (Col col : c.teeth.get(i).cols) {
                for (long k : col.cells) c.toothOf.put(k, i);
                for (long k : col.grown) c.toothOf.put(k, i);
                c.toothCells += col.cells.length;
            }
        for (int i = 0; i < c.bones.size(); i++) for (long k : c.bones.get(i)) c.boneOf.put(k, i);
        double r = 4.5 * c.s;
        for (long k : c.body)
            if (Math.abs(TitanLairBuilder.kx(k) + 0.5 - c.teethAt[0]) < 9 * c.s
                    && Math.abs(TitanLairBuilder.kz(k) + 0.5 - c.teethAt[2]) < 9 * c.s
                    && Math.sqrt(
                                    Math.pow(TitanLairBuilder.kx(k) + 0.5 - c.teethAt[0], 2)
                                            + Math.pow(TitanLairBuilder.ky(k) - c.teethAt[1] - 3, 2)
                                            + Math.pow(
                                                    TitanLairBuilder.kz(k) + 0.5 - c.teethAt[2], 2))
                            < r + 4
                    && !c.gum.contains(k)
                    && !c.toothOf.containsKey(k)
                    && !c.zone.containsKey(k)) c.lip.add(k);
        if (c.sk == null && !CaveSkin.ALL.isEmpty())
            c.sk = CaveSkin.ALL.getOrDefault(c.skin, CaveSkin.ALL.values().iterator().next());
    }

    private static void index(Cave c) {
        if (c.state == DEAD) return;
        for (long k : c.body) owner.put(k, c);
        for (Tooth t : c.teeth) for (Col col : t.cols) for (long k : col.grown) owner.put(k, c);
        for (long k : c.gumPut) owner.put(k, c);
        for (long k : c.temp.keySet()) owner.put(k, c);
    }

    private static Path dir(World w) {
        return w.getSavePath().resolve("titans-caves");
    }

    static void save(Cave c) {
        c.dirty = false;
        World w = null;
        for (World x : read) if (x.getName().equals(c.world)) w = x;
        if (w == null) return;
        write(c, dir(w).resolve(c.name + ".bin"));
    }

    static void write(Cave c, Path f) {
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(c.name + ".tmp");
            try (DataOutputStream o =
                    new DataOutputStream(
                            new java.io.BufferedOutputStream(
                                    new GZIPOutputStream(Files.newOutputStream(tmp))))) {
                o.writeInt(4);
                o.writeUTF(c.name);
                o.writeUTF(c.skin);
                o.writeLong(c.seed);
                o.writeDouble(c.s);
                o.writeInt(c.mx);
                o.writeInt(c.my);
                o.writeInt(c.mz);
                o.writeDouble(c.face);
                o.writeByte(c.state);
                o.writeFloat(c.pool);
                o.writeFloat(c.taken);
                o.writeInt(c.toothBroken);
                o.writeInt(c.gumFar);
                for (double[] a : new double[][] {c.teethAt, c.inside, c.heartAt, c.poolAt})
                    for (double v : a) o.writeDouble(v);
                o.writeInt(c.centre.size());
                for (var e : c.centre.entrySet()) {
                    o.writeByte(e.getKey());
                    for (double v : e.getValue()) o.writeDouble(v);
                }
                o.writeInt(c.zone.size());
                for (var e : c.zone.entrySet()) {
                    o.writeLong(e.getKey());
                    o.writeByte(e.getValue());
                    o.writeInt(c.far.getOrDefault(e.getKey(), 0));
                }
                longs(o, c.body);
                longs(o, c.gum);
                longs(o, c.heart);
                longs(o, c.gumPut);
                longs(o, c.boneGone);
                o.writeInt(c.breath.length);
                for (long k : c.breath) o.writeLong(k);
                o.writeInt(c.teeth.size());
                for (Tooth t : c.teeth) {
                    o.writeBoolean(t.upper);
                    o.writeInt(t.dy);
                    o.writeUTF(t.body);
                    o.writeInt(t.cols.size());
                    for (Col col : t.cols) {
                        o.writeInt(col.cells.length);
                        for (int i = 0; i < col.cells.length; i++) {
                            o.writeLong(col.cells[i]);
                            o.writeUTF(col.names[i]);
                        }
                        o.writeBoolean(col.dead);
                        o.writeInt(col.grown.size());
                        for (long k : col.grown) o.writeLong(k);
                    }
                }
                o.writeInt(c.bones.size());
                for (int i = 0; i < c.bones.size(); i++) {
                    o.writeUTF(c.boneNames.get(i));
                    longs(o, c.bones.get(i));
                    o.writeInt(c.boneHit.getOrDefault((long) i, 0));
                }
                o.writeInt(c.temp.size());
                for (var e : c.temp.entrySet()) {
                    o.writeLong(e.getKey());
                    o.writeUTF(e.getValue());
                }
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            TitanEngine.log("CAVE: could not write " + f + ": " + e);
        }
    }

    private static void longs(DataOutputStream o, Set<Long> s) throws IOException {
        o.writeInt(s.size());
        for (long k : s) o.writeLong(k);
    }

    private static void longs(DataInputStream in, Set<Long> s) throws IOException {
        int n = in.readInt();
        for (int i = 0; i < n; i++) s.add(in.readLong());
    }

    static Cave read(DataInputStream in, String world) throws IOException {
        if (in.readInt() != 4) throw new IOException("not a cave of this version");
        Cave c = new Cave();
        c.world = world;
        c.name = in.readUTF();
        c.skin = in.readUTF();
        c.seed = in.readLong();
        c.s = in.readDouble();
        c.mx = in.readInt();
        c.my = in.readInt();
        c.mz = in.readInt();
        c.face = in.readDouble();
        c.state = in.readByte();
        c.pool = in.readFloat();
        c.taken = in.readFloat();
        c.toothBroken = in.readInt();
        c.gumFar = in.readInt();
        double[][] pts = new double[4][3];
        for (double[] a : pts) for (int i = 0; i < 3; i++) a[i] = in.readDouble();
        c.teethAt = pts[0];
        c.inside = pts[1];
        c.heartAt = pts[2];
        c.poolAt = pts[3];
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
            byte b = in.readByte();
            c.centre.put(b, new double[] {in.readDouble(), in.readDouble(), in.readDouble()});
        }
        n = in.readInt();
        for (int i = 0; i < n; i++) {
            long k = in.readLong();
            c.zone.put(k, in.readByte());
            c.far.put(k, in.readInt());
        }
        longs(in, c.body);
        longs(in, c.gum);
        longs(in, c.heart);
        longs(in, c.gumPut);
        longs(in, c.boneGone);
        n = in.readInt();
        c.breath = new long[n];
        for (int i = 0; i < n; i++) c.breath[i] = in.readLong();
        n = in.readInt();
        for (int i = 0; i < n; i++) {
            Tooth t = new Tooth();
            t.upper = in.readBoolean();
            t.dy = in.readInt();
            t.body = in.readUTF();
            int m = in.readInt();
            for (int j = 0; j < m; j++) {
                int l = in.readInt();
                long[] cells = new long[l];
                String[] names = new String[l];
                for (int q = 0; q < l; q++) {
                    cells[q] = in.readLong();
                    names[q] = in.readUTF();
                }
                Col col = new Col(cells, names);
                col.dead = in.readBoolean();
                int g = in.readInt();
                for (int q = 0; q < g; q++) col.grown.add(in.readLong());
                t.cols.add(col);
            }
            c.teeth.add(t);
        }
        n = in.readInt();
        for (int i = 0; i < n; i++) {
            c.boneNames.add(in.readUTF());
            Set<Long> s = new HashSet<>();
            longs(in, s);
            c.bones.add(s);
            int h = in.readInt();
            if (h > 0) c.boneHit.put((long) i, h);
        }
        n = in.readInt();
        for (int i = 0; i < n; i++) c.temp.put(in.readLong(), in.readUTF());
        c.sk = CaveSkin.ALL.get(c.skin);
        derive(c);
        return c;
    }

    static void readAll(World w) {
        Path d = dir(w);
        if (!Files.isDirectory(d)) return;
        try (var files = Files.list(d)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".bin")).toList()) {
                try (DataInputStream in =
                        new DataInputStream(
                                new java.io.BufferedInputStream(
                                        new GZIPInputStream(Files.newInputStream(f))))) {
                    Cave c = read(in, w.getName());
                    if (caves.containsKey(c.name)) continue;
                    caves.put(c.name, c);
                    index(c);
                    int back = c.temp.size();
                    takeBack(w, c, k -> true);
                    if (c.state == AWAKE) c.quiet = 0;
                    TitanEngine.log(
                            "CAVE "
                                    + c.name
                                    + " read: "
                                    + new String[] {"asleep", "awake", "dead"}[c.state]
                                    + ", heart "
                                    + Math.round(c.pool * 100)
                                    + "%, "
                                    + back
                                    + " passing blocks taken back");
                } catch (IOException | RuntimeException e) {
                    TitanEngine.log("CAVE: could not read " + f + ": " + e);
                }
            }
        } catch (IOException e) {
            TitanEngine.log("CAVE: could not list " + d + ": " + e);
        }
    }

    static double wildSpacing = 1400,
            wildShare = 0.12,
            wildFromSpawn = 500,
            wildRange = 300,
            wildClose = 110;
    private static final Map<World, Long> wildBeat = new java.util.WeakHashMap<>();
    private static final Map<World, Map<Long, String>> wildUsed = new java.util.WeakHashMap<>();
    private static final java.util.regex.Pattern ZONE =
            java.util.regex.Pattern.compile("Zone(\\d)");

    static boolean wildDue(World w) {
        long t = System.nanoTime();
        Long b = wildBeat.get(w);
        if (b != null && t - b < 2_000_000_000L) return false;
        wildBeat.put(w, t);
        return true;
    }

    static void wild(World w) {
        WildTitanSpawner.Rules r = WildTitanSpawner.rules;
        if (!r.on || digs || CaveSkin.ALL.isEmpty() || !PlayerClaimTracker.known(w)) return;
        WildTitanSpawner.Land land = WildTitanSpawner.landOf(w);
        if (land == null) return;
        Map<Long, String> used = usedOf(w);
        long seed = w.getWorldConfig().getSeed();
        for (PlayerRef pr : w.getPlayerRefs()) {
            if (pr.getTransform() == null) continue;
            Vector3d at = pr.getTransform().getPosition();
            for (int cx = (int) Math.floor((at.x - wildRange) / wildSpacing);
                    cx <= Math.floor((at.x + wildRange) / wildSpacing);
                    cx++)
                for (int cz = (int) Math.floor((at.z - wildRange) / wildSpacing);
                        cz <= Math.floor((at.z + wildRange) / wildSpacing);
                        cz++) {
                    long key = (long) cx << 32 | cz & 0xffffffffL;
                    if (used.containsKey(key)) continue;
                    java.util.Random q =
                            new java.util.Random(
                                    seed * 0x9E3779B97F4A7C15L
                                            + cx * 73856093L
                                            + cz * 19349663L
                                            + 911);
                    if (q.nextDouble() >= wildShare) {
                        used.put(key, "-");
                        continue;
                    }
                    int x = (int) Math.floor((cx + 0.2 + 0.6 * q.nextDouble()) * wildSpacing),
                            z = (int) Math.floor((cz + 0.2 + 0.6 * q.nextDouble()) * wildSpacing);
                    double d = Math.hypot(at.x - x, at.z - z);
                    if (d > wildRange || d < wildClose) continue;
                    long sd = 1 + q.nextInt(999998);
                    String why = choose(w, land, r, x, z, sd, key, used);
                    if (why != null) {
                        used.put(key, "refused " + why);
                        writeUsed(w);
                        TitanEngine.log(
                                "CAVE wild "
                                        + cx
                                        + ","
                                        + cz
                                        + " at "
                                        + x
                                        + " "
                                        + z
                                        + ": none, "
                                        + why);
                    }
                    return;
                }
        }
    }

    public static void put(World w, Vector3d at, @Nullable String want, Consumer<String> reply) {
        WildTitanSpawner.Rules r = WildTitanSpawner.rules;
        WildTitanSpawner.Land land = WildTitanSpawner.landOf(w);
        if (land == null) {
            reply.accept("no Titan belongs to the land of this world, or it is not known yet");
            return;
        }
        if (digs) {
            reply.accept("a cave is being dug already");
            return;
        }
        if (want != null && CaveSkin.ALL.get(want) == null) {
            reply.accept("no cave skin " + want);
            return;
        }
        List<double[]> spawns = WildTitanSpawner.spawnsOf(w);
        int px = (int) Math.floor(at.x), pz = (int) Math.floor(at.z);
        reply.accept("looking for a hillside for a cave within 3000 blocks");
        TitanEngine.log(
                "wild put cave"
                        + (want == null ? "" : " " + want)
                        + ": looking from "
                        + TitanEngine.formatVector(at));
        java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> {
                            List<int[]> l = new ArrayList<>();
                            for (int rr = 150; rr <= 3000 && l.size() < 10; rr += 120) {
                                int n = Math.max(6, (int) (2 * Math.PI * rr / 120));
                                for (int i = 0; i < n && l.size() < 10; i++) {
                                    double a = 2 * Math.PI * i / n;
                                    int x = (int) Math.floor(px + Math.cos(a) * rr),
                                            z = (int) Math.floor(pz + Math.sin(a) * rr);
                                    boolean apart = true;
                                    for (int[] o : l) apart &= Math.hypot(o[0] - x, o[1] - z) > 250;
                                    if (!apart) continue;
                                    String text = land.text(x, z);
                                    if (text == null
                                            || r.never != null && r.never.matcher(text).find()
                                            || skinFor(text, want) == null) continue;
                                    boolean far = true;
                                    for (double[] v : spawns)
                                        far &= Math.hypot(v[0] - x, v[1] - z) >= wildFromSpawn;
                                    if (far && hillside(land, r, x, z) != null)
                                        l.add(new int[] {x, z});
                                }
                            }
                            return l;
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((l, err) -> {
                            if (err != null || l.isEmpty()) {
                                String m =
                                        "wild put cave: "
                                                + (err != null
                                                        ? "failed: " + err
                                                        : "no hillside for one within 3000 blocks");
                                TitanEngine.log(m);
                                reply.accept(m.substring(9));
                                return;
                            }
                            putAt(w, land, r, l, 0, want, reply);
                        }),
                        w);
    }

    private static void putAt(
            World w,
            WildTitanSpawner.Land land,
            WildTitanSpawner.Rules r,
            List<int[]> l,
            int i,
            @Nullable String want,
            Consumer<String> reply) {
        if (i >= l.size()) {
            TitanEngine.log("wild put cave: none of the hillsides near would take it");
            reply.accept("put cave: none of the hillsides near would take it");
            return;
        }
        int x = l.get(i)[0], z = l.get(i)[1];
        long key =
                (long) Math.floorDiv(x, (int) wildSpacing) << 32
                        | Math.floorDiv(z, (int) wildSpacing) & 0xffffffffL;
        long sd = 1 + Math.floorMod(x * 73856093L ^ z * 19349663L, 999998L);
        reply.accept("trying " + x + " " + z);
        String why =
                choose(
                        w,
                        land,
                        r,
                        x,
                        z,
                        sd,
                        key,
                        usedOf(w),
                        want,
                        m -> {
                            TitanEngine.log("wild put cave" + m);
                            reply.accept("put cave" + m);
                        },
                        no ->
                                TitanEngine.later(
                                        w, 1, () -> putAt(w, land, r, l, i + 1, want, reply)));
        if (why != null) {
            TitanEngine.log("wild put cave: not at " + x + " " + z + ": " + why);
            reply.accept("not at " + x + " " + z + ": " + why);
            putAt(w, land, r, l, i + 1, want, reply);
        }
    }

    @Nullable
    private static String skinFor(String text, @Nullable String want) {
        var m = ZONE.matcher(text);
        int zone = m.find() ? Integer.parseInt(m.group(1)) : 0;
        String skin =
                want != null
                        ? want
                        : switch (zone) {
                            case 1 ->
                                    text.matches(".*(Woods|Forest|Jungle|Swamp|Fen).*")
                                            ? "cave_mossy"
                                            : "cave_stone";
                            case 2 -> "cave_sandstone";
                            case 3 -> "cave_frost";
                            case 4 -> "cave_volcanic";
                            default -> null;
                        };
        return zone == 0 ? null : skin;
    }

    @Nullable
    private static int[] hillside(
            WildTitanSpawner.Land land, WildTitanSpawner.Rules r, int x, int z) {
        double best = -1;
        int fx = 0, fz = 0;
        double face = 0;
        for (int i = 0; i < 40; i++) {
            double a0 = i * 2.39996, rr = 80 * Math.sqrt(i / 40.0);
            int px = (int) Math.floor(x + Math.cos(a0) * rr),
                    pz = (int) Math.floor(z + Math.sin(a0) * rr);
            double h0 = land.high(px, pz);
            if (Double.isNaN(h0)) continue;
            String t = land.text(px, pz);
            if (t == null || r.never != null && r.never.matcher(t).find()) continue;
            for (int j = 0; j < 16; j++) {
                double a = j * Math.PI / 8, dx = Math.cos(a), dz = Math.sin(a);
                double
                        back =
                                land.high(
                                        (int) Math.floor(px - dx * 6),
                                        (int) Math.floor(pz - dz * 6)),
                        near =
                                land.high(
                                        (int) Math.floor(px + dx * 20),
                                        (int) Math.floor(pz + dz * 20)),
                        far =
                                land.high(
                                        (int) Math.floor(px + dx * 50),
                                        (int) Math.floor(pz + dz * 50));
                if (Double.isNaN(back)
                        || Double.isNaN(near)
                        || Double.isNaN(far)
                        || Math.abs(back - h0) > 3
                        || near - h0 < 16
                        || far - h0 < 24) continue;
                double score = near - h0 + 0.3 * (far - h0);
                if (score > best) {
                    best = score;
                    fx = px;
                    fz = pz;
                    face = Math.atan2(-dz, -dx);
                }
            }
        }
        return best < 0 ? null : new int[] {fx, fz, (int) Math.round(face * 1000)};
    }

    @Nullable
    private static String choose(
            World w,
            WildTitanSpawner.Land land,
            WildTitanSpawner.Rules r,
            int x,
            int z,
            long sd,
            long key,
            Map<Long, String> used) {
        return choose(w, land, r, x, z, sd, key, used, null, null, null);
    }

    @Nullable
    private static String choose(
            World w,
            WildTitanSpawner.Land land,
            WildTitanSpawner.Rules r,
            int x,
            int z,
            long sd,
            long key,
            Map<Long, String> used,
            @Nullable String want,
            @Nullable Consumer<String> put,
            @Nullable Consumer<String> putNo) {
        String text = land.text(x, z);
        if (text == null || r.never != null && r.never.matcher(text).find())
            return "not its land (" + text + ")";
        String skin = skinFor(text, want);
        CaveSkin sk = skin == null ? null : CaveSkin.ALL.get(skin);
        if (sk == null) return "no zone in " + text;
        for (double[] v : WildTitanSpawner.spawnsOf(w))
            if (Math.hypot(v[0] - x, v[1] - z) < wildFromSpawn) return "too near the spawn";
        int[] hs = hillside(land, r, x, z);
        if (hs == null) return "no hillside or cliff steep enough near it";
        int fx = hs[0], fz = hs[1];
        double face = hs[2] / 1000.0;
        if (PlayerClaimTracker.lives(w, fx, fz, 160) != null) return "somebody lives near it";
        String other = SleepingTitanManager.lies(w, fx, fz, 140);
        if (other != null) return other + " lies there already";
        if (TitanCombatController.nearSpawn(w, new Vector3d(fx, 0, fz)))
            return "too near the spawn";
        double s = Math.round(100 * (0.92 + 0.16 * (sd % 1000) / 1000.0)) / 100.0;
        used.put(key, "digging");
        int ffx = fx, ffz = fz;
        double fface = face;
        TitanEngine.log(
                String.format(
                        "CAVE wild: a %s in the hillside at %d %d (%s), seed %d, scale %.2f",
                        sk.id, fx, fz, text, sd, s));
        dig(
                w,
                sk,
                sd,
                s,
                fx,
                (int) land.high(fx, fz) + 1,
                fz,
                face,
                true,
                no -> {
                    used.put(key, "refused " + no);
                    writeUsed(w);
                    if (put != null) {
                        put.accept(": not at " + ffx + " " + ffz + ": " + no);
                        putNo.accept(no);
                    }
                },
                c -> {
                    c.wild = true;
                    used.put(key, "there " + c.name);
                    writeUsed(w);
                    save(c);
                    TitanEngine.log(
                            "CAVE wild: "
                                    + c.name
                                    + " lies asleep at "
                                    + ffx
                                    + " "
                                    + ffz
                                    + ", facing "
                                    + Math.round(Math.toDegrees(fface)));
                    if (put != null)
                        put.accept(
                                " at "
                                        + ffx
                                        + " "
                                        + ((int) land.high(ffx, ffz) + 1)
                                        + " "
                                        + ffz
                                        + " ("
                                        + text
                                        + "), "
                                        + c.name
                                        + ", "
                                        + sk.id);
                });
        return null;
    }

    private static Map<Long, String> usedOf(World w) {
        return wildUsed.computeIfAbsent(
                w,
                k -> {
                    Map<Long, String> m = new HashMap<>();
                    Path f = dir(w).resolve("wild.txt");
                    try {
                        if (Files.exists(f))
                            for (String l : Files.readAllLines(f)) {
                                String[] a = l.split(" ", 3);
                                if (a.length == 3)
                                    m.put(
                                            (long) Integer.parseInt(a[0]) << 32
                                                    | Integer.parseInt(a[1]) & 0xffffffffL,
                                            a[2]);
                            }
                    } catch (IOException | RuntimeException e) {
                        TitanEngine.log("CAVE: could not read " + f + ": " + e);
                    }
                    return m;
                });
    }

    private static void writeUsed(World w) {
        StringBuilder b = new StringBuilder();
        for (var e : usedOf(w).entrySet())
            if (!e.getValue().equals("-") && !e.getValue().equals("digging"))
                b.append((int) (e.getKey() >> 32))
                        .append(' ')
                        .append((int) (long) e.getKey())
                        .append(' ')
                        .append(e.getValue().replace('\n', ' '))
                        .append('\n');
        try {
            Files.createDirectories(dir(w));
            Files.writeString(dir(w).resolve("wild.txt"), b);
        } catch (IOException e) {
            TitanEngine.log("CAVE: could not write wild.txt: " + e);
        }
    }

    public static boolean named(String n) {
        return caves.containsKey(n);
    }

    public static void cue(World w, String name, String what, Consumer<String> reply) {
        Cave c = caves.get(name);
        if (c == null) {
            reply.accept("no cave " + name);
            return;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        switch (what) {
            case "wake", "shut" -> {
                if (c.state == ASLEEP) wake(w, es, c, "/titan do");
                reply.accept(c.name + " is " + new String[] {"asleep", "awake", "dead"}[c.state]);
            }
            case "sleep", "open" -> {
                sleep(w, es, c, "/titan do");
                reply.accept(c.name + " sleeps");
            }
            case "bite" -> {
                startBite(w, c, "/titan do");
                reply.accept(c.biting ? c.name + " bites" : c.name + " only bites when it sleeps");
            }
            case "gag" -> {
                gag(w, c);
                reply.accept(c.name + (c.gagged ? " gags" : " is not awake"));
            }
            case "breathe" -> {
                c.in = true;
                breathe(es, c, players(w));
                hill(w, es, c, players(w), true);
                after(
                        w,
                        1.5,
                        () -> {
                            hill(w, es, c, players(w), false);
                        });
                reply.accept(c.name + " breathes");
            }
            case "die", "kill" -> {
                die(w, es, c, null);
                reply.accept(c.name + " is dead");
            }
            case "info" -> reply.accept(info(c));
            default -> {
                if (BLOWS.contains(what)) attack(w, name, what, reply);
                else
                    reply.accept(
                            "a cave does: wake, sleep, bite, gag, breathe, die, info, "
                                    + String.join(", ", BLOWS));
            }
        }
    }

    public static void attack(World w, String name, String move, Consumer<String> reply) {
        Cave c = caves.get(name);
        if (c == null) {
            reply.accept("no cave " + name);
            return;
        }
        if (!BLOWS.contains(move)) {
            reply.accept("a cave's blows: " + String.join(", ", BLOWS));
            return;
        }
        Map<Ref<EntityStore>, Vector3d> who = players(w);
        Map<Long, Byte> where = new HashMap<>();
        for (Vector3d p : who.values()) {
            Byte z = zoneAt(c, p);
            if (z != null) where.put(key(p), z);
        }
        blow(w, w.getEntityStore().getStore(), c, who, where, move, true);
        reply.accept(c.name + ": " + move + " (harmless)");
    }

    private static Map<Ref<EntityStore>, Vector3d> players(World w) {
        Map<Ref<EntityStore>, Vector3d> m = new LinkedHashMap<>();
        for (PlayerRef p : w.getPlayerRefs())
            if (p.getTransform() != null && p.getReference() != null && p.getReference().isValid())
                m.put(p.getReference(), new Vector3d(p.getTransform().getPosition()));
        return m;
    }

    static String info(Cave c) {
        int grown = 0;
        for (Tooth t : c.teeth) for (Col col : t.cols) grown += col.grown.size();
        return String.format(
                "%s (%s, seed %d, scale %.2f): %s, heart %.0f%% (ribs and growths took %.0f%%),"
                    + " teeth %d, %d blocks grown out, %d of %d tooth blocks broken%s, mouth %d %d"
                    + " %d",
                c.name,
                c.skin,
                c.seed,
                c.s,
                new String[] {"asleep", "awake", "dead"}[c.state],
                c.pool * 100,
                c.taken * 100,
                c.teeth.size(),
                grown,
                c.toothBroken,
                c.toothCells,
                c.gagged ? " (gagged)" : "",
                (int) c.teethAt[0],
                (int) c.teethAt[1],
                (int) c.teethAt[2]);
    }

    private CaveLife() {}
}
