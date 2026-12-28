package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.modules.block.BlockModule;
import com.hypixel.hytale.server.core.modules.interaction.components.PlacedByInteractionComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.wake.BurrowController;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class PlayerClaimTracker {
    static final int MADE = 1, CROP = 2, TILLED = 4;

    private static final Pattern MAN =
            Pattern.compile(
                    "Bench|Chest|Torch|Lantern|Lamp|Door|Fence|_Wall|Ladder|_Bed(_|$)|Crate|Barrel|_Rail|_Sign|Campfire|_Farm|Teleporter|Scarecrow|Coop");
    private static final Map<Integer, Integer> sorts = new ConcurrentHashMap<>();

    static int sort(int id) {
        return id <= 0 ? 0 : sorts.computeIfAbsent(id, i -> sort(TitanEngine.blockName(i)));
    }

    static int sort(String n) {
        boolean plant = n.startsWith("Plant_");
        return (SkyAtmosphereAdapter.made(n)
                                || !plant && MAN.matcher(n).find() && !WildTitanSpawner.grows(n)
                        ? MADE
                        : 0)
                | (n.contains("Tilled") ? TILLED : 0)
                | (n.contains("Plant_Crop_") || n.contains("Plant_Sapling") ? CROP : 0);
    }

    private static final Map<Integer, Byte> kinds = new ConcurrentHashMap<>();

    public static byte kind(int id) {
        return id <= 0
                ? BlockMarkSet.WALL
                : kinds.computeIfAbsent(id, i -> kind(TitanEngine.blockName(i)));
    }

    private static final Pattern LITTLE =
            Pattern.compile(
                    "Torch|Lantern|Lamp|Candle|Brazier|Fence|_Gate|^Rail|_Sign|^Plant_|Tilled|Scarecrow|_Pot(_|$)|Ladder");

    public static byte kind(String n) {
        if (n.startsWith("Bench_")) return BlockMarkSet.BENCH;
        if (n.contains("_Chest")) return BlockMarkSet.CHEST;
        if (n.endsWith("_Bed") || n.contains("_Bed_")) return BlockMarkSet.BED;
        if (n.endsWith("_Door") || n.contains("_Door_")) return BlockMarkSet.DOOR;
        return LITTLE.matcher(n).find() ? BlockMarkSet.LITTLE : BlockMarkSet.WALL;
    }

    private static final class Den {
        final BlockMarkSet placed = new BlockMarkSet(), old = new BlockMarkSet();
        final BaseProtectionRules bases = new BaseProtectionRules(placed, old);
        CompletableFuture<?> work, write;
        long saved, worked, was;
        double aged;
        final java.util.Queue<com.hypixel.hytale.component.Ref<ChunkStore>> notes =
                new java.util.concurrent.ConcurrentLinkedQueue<>();
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();

    private static Path dir(World w) {
        return w.getSavePath().resolve("titans-built");
    }

    private static Den den(World w) {
        Den d = dens.get(w);
        return d != null
                ? d
                : dens.computeIfAbsent(
                        w,
                        k -> {
                            Den n = new Den();
                            long t = System.nanoTime();
                            for (String b : n.placed.load(dir(w)))
                                TitanEngine.log("built: " + w.getName() + ": " + b);
                            String bad = n.bases.read(dir(w));
                            if (bad != null) TitanEngine.log("built: " + w.getName() + ": " + bad);
                            if (!n.placed.none())
                                TitanEngine.log(
                                        String.format(
                                                "built: %s: %d blocks placed by players in %d"
                                                        + " chunks, read in %.1f ms",
                                                w.getName(),
                                                n.placed.size(),
                                                n.placed.columns(),
                                                (System.nanoTime() - t) / 1e6));
                            return n;
                        });
    }

    public static BlockMarkSet of(World w) {
        return den(w).placed;
    }

    public static void forget(World w, int x, int y, int z) {
        Den d = dens.get(w);
        if (d != null) {
            d.placed.remove(x, y, z);
            d.old.remove(x, y, z);
            d.bases.unclaimBed(x, y, z);
        }
    }

    static void claimBed(World w, int x, int y, int z) {
        den(w).bases.claimBed(x, y, z);
    }

    static boolean in(World w, int cx, int cz) {
        return of(w).in(cx, cz);
    }

    public static BurrowController.Put put(World w) {
        BlockMarkSet m = of(w);
        return (x, y, z, id) -> id > 0 && (m.has(x, y, z) || (sort(id) & (MADE | CROP)) != 0);
    }

    private static final BaseProtectionRules.Ban NONE =
            new BaseProtectionRules.Ban(java.util.List.of(), 0, 0, 0);

    public static BaseProtectionRules.Ban ban(World w, TitanSpecies k, double scale) {
        return BaseProtectionRules.n("on", 1) == 0 || off
                ? NONE
                : den(w).bases
                        .ban(
                                BaseProtectionRules.berth(k, scale),
                                BaseProtectionRules.of(k, "round", 3, scale));
    }

    public static BaseProtectionRules.Ban ban(
            World w, TitanSpecies k, double scale, TitanPart self) {
        return ban(w, k, scale);
    }

    private static final Map<String, BaseProtectionRules.Ban> moving =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Nullable
    public static BaseProtectionRules.Base lives(World w, double x, double z, double near) {
        if (off) return null;
        for (BaseProtectionRules.Base b : den(w).bases.all()) if (b.far(x, z) < near) return b;
        return null;
    }

    public static boolean known(World w) {
        return den(w).bases.known();
    }

    private static boolean off;
    private static Path file;

    public static void settings(Path folder) {
        file = folder.resolve("bases.json");
        try {
            if (java.nio.file.Files.exists(file))
                off =
                        !com.google.gson.JsonParser.parseString(
                                        java.nio.file.Files.readString(file))
                                .getAsJsonObject()
                                .get("on")
                                .getAsBoolean();
        } catch (Exception e) {
            TitanEngine.log("could not read " + file + ": " + e);
        }
    }

    public static void tick(World w) {
        Den d = den(w);
        long t = System.nanoTime();
        if (d.was != 0) d.bases.clock += Math.min(2, (t - d.was) / 1e9);
        d.was = t;
        d.bases.stands =
                BaseProtectionRules.n("stands", 0) > 0
                        ? BaseProtectionRules.n("stands", 0)
                        : Math.max(
                                60,
                                w.getDaytimeDurationSeconds() + w.getNighttimeDurationSeconds());
        notes(w, d);
        if ((d.work == null || d.work.isDone())
                && (d.worked == 0 || t - d.worked > BaseProtectionRules.n("every", 5) * 1e9)
                && d.bases.due()) {
            d.worked = t;
            java.util.List<BaseProtectionRules.Base> was = d.bases.standing();
            d.work =
                    CompletableFuture.runAsync(() -> {
                        long t0 = System.nanoTime();
                        try {
                            d.bases.work();
                        } catch (RuntimeException e) {
                            TitanEngine.log(
                                    "bases: " + w.getName() + ": could not be worked out: " + e);
                            return;
                        }
                        java.util.List<BaseProtectionRules.Base> is = d.bases.standing();
                        if (!is.toString().equals(was.toString())) {
                            StringBuilder b = new StringBuilder();
                            for (int i = 0; i < Math.min(8, is.size()); i++)
                                b.append(i == 0 ? ": " : "; ").append(is.get(i));
                            TitanEngine.log(
                                    String.format(
                                            "bases: %s: %d that Titans keep off, worked out in %.1f"
                                                    + " ms%s%s",
                                            w.getName(),
                                            is.size(),
                                            (System.nanoTime() - t0) / 1e6,
                                            b,
                                            is.size() > 8 ? " ..." : ""));
                        }
                    });
        }
        if (d.saved != 0 && t - d.saved < 5_000_000_000L) return;
        if (d.saved == 0)
            dens.keySet()
                    .removeIf(q -> {
                        if (q.isAlive()) return false;
                        write(q, dens.get(q), true);
                        return true;
                    });
        d.saved = t;
        boolean late = d.bases.clock - d.aged > 120;
        if ((d.placed.dirty()
                        || d.bases.bedsDirty()
                        || late && (!d.placed.none() || d.bases.hasClaimedBeds()))
                && (d.write == null || d.write.isDone()))
            d.write = CompletableFuture.runAsync(() -> write(w, d, late));
    }

    private static void write(World w, @Nullable Den d, boolean all) {
        if (d == null
                || (d.placed.none()
                        && !d.placed.dirty()
                        && !d.bases.hasClaimedBeds()
                        && !d.bases.bedsDirty())) return;
        try {
            if (d.placed.dirty()) d.placed.save(dir(w));
            d.bases.save(dir(w));
            d.aged = d.bases.clock;
        } catch (Exception e) {
            TitanEngine.log("built: could not save " + dir(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) write(e.getKey(), e.getValue(), true);
    }

    @Nullable private static volatile java.util.Set<java.util.UUID> people;
    private static boolean asked;

    private static void notes(World w, Den d) {
        if (d.notes.isEmpty()) return;
        if (people == null) {
            if (!asked) {
                asked = true;
                CompletableFuture.runAsync(() -> {
                    java.util.Set<java.util.UUID> l = ConcurrentHashMap.newKeySet();
                    try {
                        l.addAll(
                                com.hypixel.hytale.server.core.universe.Universe.get()
                                        .getPlayerStorage()
                                        .getPlayers());
                    } catch (Exception e) {
                        TitanEngine.log("built: could not read who has played here: " + e);
                    }
                    people = l;
                });
            }
            return;
        }
        for (com.hypixel.hytale.server.core.universe.PlayerRef p : w.getPlayerRefs())
            people.add(p.getUuid());
        Vector3i at = new Vector3i();
        for (int i = 0; i < 100; i++) {
            com.hypixel.hytale.component.Ref<ChunkStore> r = d.notes.poll();
            if (r == null) return;
            if (!r.isValid()) continue;
            PlacedByInteractionComponent by =
                    r.getStore().getComponent(r, PlacedByInteractionComponent.getComponentType());
            BlockModule.BlockStateInfo in =
                    r.getStore().getComponent(r, BlockModule.BlockStateInfo.getComponentType());
            if (by == null
                    || in == null
                    || by.getWhoPlacedUuid() == null
                    || !people.contains(by.getWhoPlacedUuid())
                    || !in.fillWorldPos(r.getStore(), at)
                    || d.placed.has(at.x, at.y, at.z)) continue;
            int id = TitanEngine.worldBlock(w, at.x, at.y, at.z);
            if (id > 0) d.old.add(at.x, at.y, at.z, kind(id));
        }
    }

    public static final class Noted
            extends com.hypixel.hytale.component.system.RefSystem<ChunkStore> {
        @Nullable
        @Override
        public Query<ChunkStore> getQuery() {
            return PlacedByInteractionComponent.getComponentType();
        }

        @Override
        public void onEntityAdded(
                @Nonnull com.hypixel.hytale.component.Ref<ChunkStore> r,
                @Nonnull com.hypixel.hytale.component.AddReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> buffer) {
            if (why == com.hypixel.hytale.component.AddReason.LOAD)
                den(store.getExternalData().getWorld()).notes.add(r);
        }

        @Override
        public void onEntityRemove(
                @Nonnull com.hypixel.hytale.component.Ref<ChunkStore> r,
                @Nonnull com.hypixel.hytale.component.RemoveReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> buffer) {}
    }

    static void command(
            World w, Vector3d at, String arg, java.util.function.Consumer<String> reply) {
        Den d = den(w);
        switch (arg) {
            case "on", "off" -> {
                off = arg.equals("off");
                String no = "";
                try {
                    java.nio.file.Files.createDirectories(file.getParent());
                    java.nio.file.Files.writeString(file, "{\"on\": " + !off + "}");
                } catch (Exception e) {
                    no = ", but it could not be saved: " + e;
                }
                reply.accept(
                        "Titans "
                                + (off
                                        ? "go wherever they like, also where somebody lives"
                                        : "keep off where somebody lives")
                                + no);
            }
            case "now" -> {
                d.bases.settle();
                d.worked = 0;
                reply.accept("everything built here counts as old enough from now on");
            }
            default -> reply.accept(tells(w, d, at));
        }
    }

    private static String tells(World w, Den d, Vector3d at) {
        StringBuilder b =
                new StringBuilder(
                        String.format(
                                "%d blocks placed by players in %d chunks, %d more that the game"
                                        + " has noted from before",
                                d.placed.size(), d.placed.columns(), d.old.size()));
        java.util.List<BaseProtectionRules.Base> all = new java.util.ArrayList<>(d.bases.all()),
                stand = d.bases.standing();
        all.sort(java.util.Comparator.comparingDouble(q -> q.far(at.x, at.z)));
        b.append(
                String.format(
                        "; %d places where somebody lives, %d of them have stood longer than %.0f"
                                + " s%s",
                        all.size(),
                        stand.size(),
                        d.bases.stands,
                        off ? " (off: no Titan minds them)" : ""));
        for (int i = 0; i < Math.min(4, all.size()); i++) {
            BaseProtectionRules.Base q = all.get(i);
            boolean old = false;
            for (BaseProtectionRules.Base o : stand) old |= o.meets(q);
            b.append(
                    String.format(
                            "; %.0f blocks from you: %s%s",
                            Math.max(0, q.far(at.x, at.z)), q, old ? "" : ", too new to count"));
        }
        return b.toString();
    }

    public static final class OnPlace extends EntityEventSystem<EntityStore, PlaceBlockEvent> {
        public OnPlace() {
            super(PlaceBlockEvent.class);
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
                @Nonnull PlaceBlockEvent ev) {
            World w = store.getExternalData().getWorld();
            if (!ev.isCancelled() && ev.getChunkGrid() != w.getChunkStore())
                TitanHomeStore.touched(w, ev.getChunkGrid(), ev.getTargetBlock());
            if (ev.isCancelled() || ev.getChunkGrid() != w.getChunkStore()) return;
            Vector3i a = new Vector3i(ev.getTargetBlock());
            BlockMarkSet m = of(w);
            boolean first = m.add(a.x, a.y, a.z, BlockMarkSet.WALL);
            later(
                    w,
                    () -> {
                        Vector3i b = ev.getTargetBlock();
                        if (first
                                && (ev.isCancelled()
                                        || !b.equals(a)
                                        || TitanEngine.worldBlock(w, a.x, a.y, a.z) == 0))
                            m.remove(a.x, a.y, a.z);
                        int id = ev.isCancelled() ? 0 : TitanEngine.worldBlock(w, b.x, b.y, b.z);
                        if (id > 0) m.add(b.x, b.y, b.z, kind(id));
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
            World w = store.getExternalData().getWorld();
            if (!ev.isCancelled() && ev.getChunkGrid() != w.getChunkStore())
                TitanHomeStore.touched(w, ev.getChunkGrid(), ev.getTargetBlock());
            if (ev.isCancelled() || ev.getChunkGrid() != w.getChunkStore()) return;
            Vector3i a = new Vector3i(ev.getTargetBlock());
            if (of(w).has(a.x, a.y, a.z) || den(w).bases.hasClaimedBedAt(a.x, a.y, a.z))
                later(
                        w,
                        () -> {
                            if (TitanEngine.worldBlock(w, a.x, a.y, a.z) == 0)
                                forget(w, a.x, a.y, a.z);
                        });
        }
    }

    public static final class ClaimBed extends EntityEventSystem<EntityStore, UseBlockEvent.Pre> {
        public ClaimBed() {
            super(UseBlockEvent.Pre.class);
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
                @Nonnull UseBlockEvent.Pre ev) {
            World w = store.getExternalData().getWorld();
            if (ev.isCancelled()
                    || ev.getChunkGrid() != w.getChunkStore()
                    || ev.getBlockType() == null) return;
            if (kind(ev.getBlockType().getId()) != BlockMarkSet.BED) return;
            Vector3i a = new Vector3i(ev.getTargetBlock());
            later(
                    w,
                    () -> {
                        if (ev.isCancelled()) return;
                        int id = TitanEngine.worldBlock(w, a.x, a.y, a.z);
                        if (id > 0 && kind(id) == BlockMarkSet.BED) {
                            claimBed(w, a.x, a.y, a.z);
                            TitanEngine.log(
                                    "BED CLAIMED at "
                                            + a.x
                                            + " "
                                            + a.y
                                            + " "
                                            + a.z
                                            + " (will repel Titans >= 150b after 1 full day)");
                        }
                    });
        }
    }

    private static void later(World w, Runnable r) {
        try {
            w.execute(r);
        } catch (RuntimeException e) {
        }
    }

    private PlayerClaimTracker() {}
}
