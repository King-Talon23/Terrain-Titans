package com.kingtalon23.titans.core;

import static com.kingtalon23.titans.core.TitanPart.*;
import static com.kingtalon23.titans.core.TitanPartDamageHandler.*;
import static com.kingtalon23.titans.core.TitanTestArenaBuilder.*;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.BlockMaterial;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealthSection;
import com.hypixel.hytale.server.core.modules.entity.chunkgrid.ChunkGridAttachment;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.hitboxcollision.HitboxCollision;
import com.hypixel.hytale.server.core.modules.entity.hitboxcollision.HitboxCollisionConfig;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.interaction.BlockHarvestUtils;
import com.hypixel.hytale.server.core.modules.time.TimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockChunk;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.WorldChunk;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGrid;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGridBounds;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EmptyCubicChunkLoader;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.universe.world.worldgen.provider.VoidWorldGenProvider;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.VillageLife;
import com.kingtalon23.titans.body.ArchWalker;
import com.kingtalon23.titans.body.BearBody;
import com.kingtalon23.titans.body.BighornBody;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KrakenBody;
import com.kingtalon23.titans.body.LynxBody;
import com.kingtalon23.titans.body.MammothWalker;
import com.kingtalon23.titans.body.MantisBody;
import com.kingtalon23.titans.body.RedwoodWalker;
import com.kingtalon23.titans.body.RexWalker;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.body.ToadBody;
import com.kingtalon23.titans.body.WhaleBody;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.EmberProjectile;
import com.kingtalon23.titans.combat.FluidStreamJet;
import com.kingtalon23.titans.combat.ProjectileManager;
import com.kingtalon23.titans.combat.SilkWebTrap;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.persistence.ParkedTitanStore;
import com.kingtalon23.titans.persistence.RidingStateStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSettlementHandler;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.DeckLoadSolver;
import com.kingtalon23.titans.physics.DestructibleTerrain;
import com.kingtalon23.titans.physics.FootContactSolver;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.physics.LooseVoxelSplitter;
import com.kingtalon23.titans.physics.OverhangCollapseTracker;
import com.kingtalon23.titans.physics.StructuralJoint;
import com.kingtalon23.titans.physics.TerrainImpactHandler;
import com.kingtalon23.titans.physics.TitanCollision;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.DuneWake;
import com.kingtalon23.titans.wake.GlacierIce;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.MothRock;
import com.kingtalon23.titans.wake.RedwoodRoots;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TunnelNetwork;
import com.kingtalon23.titans.wake.UndergroundChamber;
import com.kingtalon23.titans.wake.VolcanoCrust;
import com.kingtalon23.titans.wake.VultureRock;
import com.kingtalon23.titans.world.ArchLand;
import com.kingtalon23.titans.world.BearLand;
import com.kingtalon23.titans.world.BighornLand;
import com.kingtalon23.titans.world.DesertDunesAdapter;
import com.kingtalon23.titans.world.HollowsEventManager;
import com.kingtalon23.titans.world.KrakenSeaAdapter;
import com.kingtalon23.titans.world.LynxLand;
import com.kingtalon23.titans.world.MammothLand;
import com.kingtalon23.titans.world.MantisLand;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.RexLand;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;
import com.kingtalon23.titans.world.StoneTerrainAdapter;
import com.kingtalon23.titans.world.TitanFounderPlanner;
import com.kingtalon23.titans.world.ToadLand;
import com.kingtalon23.titans.world.WildTitanSpawner;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class TitanEngine {
    static final HytaleLogger LOG = HytaleLogger.forEnclosingClass();
    public static final int SECTION_FLAGS = 4;
    static final int MAX_CHUNKS = 4;
    static final double SWAY_LIMIT = Math.toRadians(25);
    static final int LIFT_MAX_BLOCKS = 60000;

    public static volatile World world;
    public static final List<TitanPart> parts = new ArrayList<>();
    public static volatile double swayRate;
    public static double swayYaw;
    public static long ticks;
    static int liftCount;
    public static final Random rng = new Random();

    static ChunkGrid pendingGrid;
    static Vector3i pendingPos;
    static float pendingHp = -1f;
    static boolean pendingSeen;

    public static void log(String msg) {
        LOG.atInfo().log("[Titans] %s", msg);
    }

    public static String formatVector(Vector3d v) {
        return String.format("(%.2f, %.2f, %.2f)", v.x, v.y, v.z);
    }

    public static String blockName(int id) {
        BlockType t = BlockType.getAssetMap().getAsset(id);
        return t == null ? "?(" + id + ")" : t.getId();
    }

    @Nullable
    public static TitanPart findPart(String name) {
        for (TitanPart p : parts) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    @Nullable
    public static TitanPart findPartByGrid(ChunkGrid g) {
        if (g == null) return null;
        for (TitanPart p : parts) if (p.grid == g) return p;
        return null;
    }

    public static Rotation3f toRotation3f(Quaterniond q) {
        Vector3d e = q.getEulerAnglesYXZ(new Vector3d());
        return new Rotation3f((float) e.x, (float) e.y, (float) e.z);
    }

    public static void lift(
            @Nonnull World w,
            @Nonnull Store<EntityStore> es,
            int x1,
            int y1,
            int z1,
            int x2,
            int y2,
            int z2,
            @Nonnull Consumer<String> reply) {
        int ax = Math.min(x1, x2), ay = Math.min(y1, y2), az = Math.min(z1, z2);
        int bx = Math.max(x1, x2), by = Math.max(y1, y2), bz = Math.max(z1, z2);
        int lim = MAX_CHUNKS * 32;
        if (bx - ax + 1 > lim || by - ay + 1 > lim || bz - az + 1 > lim) {
            reply.accept("box too large: max " + lim + " per axis");
            return;
        }
        ChunkStore main = w.getChunkStore();
        List<Cell> cells = new ArrayList<>();
        int unloaded = 0;
        for (int x = ax; x <= bx; x++)
            for (int y = ay; y <= by; y++)
                for (int z = az; z <= bz; z++) {
                    Ref<ChunkStore> sec = main.getChunkSectionReferenceAtBlock(x, y, z);
                    if (sec == null || !sec.isValid()) {
                        unloaded++;
                        continue;
                    }
                    BlockSection bs =
                            sec.getStore().getComponent(sec, BlockSection.getComponentType());
                    if (bs == null) {
                        unloaded++;
                        continue;
                    }
                    int id = bs.get(x, y, z);
                    if (id == 0) continue;
                    cells.add(
                            new Cell(
                                    x - ax,
                                    y - ay,
                                    z - az,
                                    id,
                                    bs.getRotationIndex(x, y, z),
                                    bs.getFiller(x, y, z)));
                    if (cells.size() > LIFT_MAX_BLOCKS) {
                        reply.accept(
                                "more than " + LIFT_MAX_BLOCKS + " blocks; pick a smaller box");
                        return;
                    }
                }
        if (cells.isEmpty()) {
            reply.accept(
                    "no blocks in that box"
                            + (unloaded > 0 ? " (" + unloaded + " cells unloaded)" : ""));
            return;
        }
        String nm = "lift" + (++liftCount);
        log(
                String.format(
                        "lift %s: box %d,%d,%d .. %d,%d,%d -> %d blocks (%d cells unloaded,"
                                + " skipped)",
                        nm, ax, ay, az, bx, by, bz, cells.size(), unloaded));
        createPart(
                w,
                es,
                nm,
                cells,
                null,
                null,
                new Vector3d(0, 0, 0),
                List.of(),
                TitanHealthConfig.className,
                new Vector3d(ax, ay, az),
                null,
                null,
                (x, z) -> worldTint(w, ax + x, az + z),
                reply,
                p -> {
                    int removed = 0, changed = 0;
                    for (Cell c : cells) {
                        int x = c.x() + ax, y = c.y() + ay, z = c.z() + az;
                        Ref<ChunkStore> sec = main.getChunkSectionReferenceAtBlock(x, y, z);
                        if (sec == null || !sec.isValid()) continue;
                        BlockSection bs =
                                sec.getStore().getComponent(sec, BlockSection.getComponentType());
                        if (bs == null) continue;
                        int now = bs.get(x, y, z);
                        if (now == 0) continue;
                        if (now != c.id()) {
                            changed++;
                            continue;
                        }
                        if (BlockOperations.setBlock(
                                main, sec, x, y, z, 0, BlockType.EMPTY, 0, 0, 0)) removed++;
                    }
                    String msg =
                            nm
                                    + " woke up: "
                                    + cells.size()
                                    + " blocks copied into grid "
                                    + p.gridId()
                                    + ", "
                                    + removed
                                    + " removed from the world"
                                    + (changed > 0
                                            ? ", " + changed + " changed meanwhile and left"
                                            : "");
                    log("lift " + msg);
                    reply.accept(msg);
                });
    }

    static void createPart(
            World w,
            Store<EntityStore> es,
            String name,
            List<Cell> blockMap,
            @Nullable TitanPart parent,
            @Nullable Vector3d jointOffset,
            Vector3d pivot,
            List<Vector3i> neck,
            String className,
            @Nullable Vector3d worldPos,
            Consumer<String> reply,
            Consumer<TitanPart> then) {
        createPart(
                w,
                es,
                name,
                blockMap,
                parent,
                jointOffset,
                pivot,
                neck,
                className,
                worldPos,
                null,
                null,
                null,
                reply,
                then);
    }

    static final int GRASS = 0xFF5B9E28;

    public static int worldTint(World w, int x, int z) {
        Ref<ChunkStore> col =
                w.getChunkStore().getChunkReference(ChunkUtil.indexChunkFromBlock(x, z));
        BlockChunk bc =
                col == null || !col.isValid()
                        ? null
                        : col.getStore().getComponent(col, BlockChunk.getComponentType());
        int t = bc == null ? 0 : bc.getTint(x, z);
        return (t & 0xFFFFFF) == 0 ? GRASS : 0xFF000000 | t;
    }

    @SuppressWarnings("removal")
    @Nullable
    public static TitanPart createPart(
            World w,
            Store<EntityStore> es,
            String name,
            List<Cell> blockMap,
            @Nullable TitanPart parent,
            @Nullable Vector3d jointOffset,
            Vector3d pivot,
            List<Vector3i> neck,
            String className,
            @Nullable Vector3d worldPos,
            @Nullable Quaterniond rootRot,
            @Nullable Integer tint,
            @Nullable IntBinaryOperator tintAt,
            Consumer<String> reply,
            Consumer<TitanPart> then) {
        return createPart(
                w,
                es,
                name,
                blockMap,
                parent,
                jointOffset,
                pivot,
                neck,
                className,
                worldPos,
                rootRot,
                tint,
                tintAt,
                0,
                reply,
                then);
    }

    @SuppressWarnings("removal")
    @Nullable
    static TitanPart createPart(
            World w,
            Store<EntityStore> es,
            String name,
            List<Cell> blockMap,
            @Nullable TitanPart parent,
            @Nullable Vector3d jointOffset,
            Vector3d pivot,
            List<Vector3i> neck,
            String className,
            @Nullable Vector3d worldPos,
            @Nullable Quaterniond rootRot,
            @Nullable Integer tint,
            @Nullable IntBinaryOperator tintAt,
            int up,
            Consumer<String> reply,
            Consumer<TitanPart> then) {
        int mx = 0, my = 0, mz = 0;
        for (Cell c : blockMap) {
            if (c.x() < 0 || c.y() < 0 || c.z() < 0) {
                reply.accept(name + ": negative grid-local cell " + c);
                return null;
            }
            mx = Math.max(mx, c.x());
            my = Math.max(my, c.y());
            mz = Math.max(mz, c.z());
        }
        int cx = (mx >> 5) + 1,
                cy = Math.min(MAX_CHUNKS, Math.max((my >> 5) + 1, ((my + up) >> 5) + 1)),
                cz = (mz >> 5) + 1;
        if (cx > MAX_CHUNKS || cy > MAX_CHUNKS || cz > MAX_CHUNKS) {
            reply.accept(
                    name + ": block map exceeds 4x4x4 chunks (" + cx + "x" + cy + "x" + cz + ")");
            return null;
        }
        world = w;
        PartRole role = inferRole(name, parent, blockMap.size());
        Vector3d spawnPos =
                parent == null
                        ? (worldPos == null ? new Vector3d() : worldPos)
                        : new Vector3d(parent.pos);
        if (role == PartRole.TITAN_CORE) {
            ChunkGridBudget.consumeReservation(w, spawnPos);
        } else if (!ChunkGridBudget.allowUnreservedPart(w, spawnPos, role)) {
            log(
                    "BUDGET REFUSED createPart "
                            + name
                            + " ("
                            + role
                            + ") at "
                            + formatVector(spawnPos)
                            + ": "
                            + ChunkGridBudget.format(w));
            return null;
        }
        TitanPart p =
                new TitanPart(
                        name,
                        parent,
                        jointOffset == null ? new Vector3d() : new Vector3d(jointOffset),
                        new Vector3d(pivot),
                        blockMap,
                        neck,
                        className);
        p.role = role;
        p.ownerWorld = w;
        p.createdTick = ticks;
        p.cx = cx;
        p.cy = cy;
        p.cz = cz;
        if (parent == null) {
            p.pos.set(worldPos == null ? new Vector3d() : worldPos);
            if (rootRot != null) p.restRot.set(rootRot);
            p.rot.set(p.restRot);
        } else {
            p.rot.set(parent.rot).mul(p.localRot);
            p.pos.set(parent.rot.transform(new Vector3d(p.offset)).add(parent.pos));
        }
        parts.add(p);

        ChunkGrid g = new ChunkGrid(w, new ChunkGridBounds(cx, cy, cz));
        g.setLoader(EmptyCubicChunkLoader.INSTANCE);
        int colour =
                tint != null
                        ? tint
                        : worldTint(w, (int) Math.floor(p.pos.x), (int) Math.floor(p.pos.z));
        g.setGenerator(new VoidWorldGenProvider.VoidWorldGen(colour, 0));
        Store<ChunkStore> cs = w.getChunkStore().getStore();
        Holder<ChunkStore> gh = ChunkStore.REGISTRY.newHolder();
        gh.addComponent(ChunkGrid.getComponentType(), g);
        Ref<ChunkStore> gr = cs.addEntity(gh, AddReason.SPAWN);
        if (gr == null) {
            parts.remove(p);
            if (parent != null) parent.children.remove(p);
            reply.accept(name + ": could not add grid");
            log(name + ": addEntity(grid) returned null");
            return null;
        }
        p.grid = g;
        p.gridRef = gr;

        Map<Long, int[]> occupied = new HashMap<>();
        for (Cell c : blockMap)
            occupied.putIfAbsent(
                    key(c.x() >> 5, c.y() >> 5, c.z() >> 5),
                    new int[] {c.x() >> 5, c.y() >> 5, c.z() >> 5});
        if (up > 0) {
            Map<Long, Integer> top = new HashMap<>();
            for (Cell c : blockMap) top.merge(key(c.x() >> 5, 0, c.z() >> 5), c.y(), Math::max);
            for (Map.Entry<Long, Integer> e : top.entrySet()) {
                int sx = (int) (e.getKey() >> 42), sz = (int) (e.getKey() & 0x1FFFFF);
                for (int sy = (e.getValue() >> 5) + 1;
                        sy <= Math.min(cy - 1, (e.getValue() + up) >> 5);
                        sy++) occupied.putIfAbsent(key(sx, sy, sz), new int[] {sx, sy, sz});
            }
        }
        if (occupied.isEmpty()) occupied.put(key(0, 0, 0), new int[] {0, 0, 0});
        log(
                String.format(
                        "%s: grid added networkId=%s bounds=%dx%dx%d chunks, %d blocks, loading %d"
                                + " section(s)",
                        name, p.gridId(), cx, cy, cz, blockMap.size(), occupied.size()));
        Map<Long, CompletableFuture<Ref<ChunkStore>>> futures = new HashMap<>();
        for (Map.Entry<Long, int[]> e : occupied.entrySet()) {
            int[] s = e.getValue();
            futures.put(
                    e.getKey(), g.getChunkSectionReferenceAsync(s[0], s[1], s[2], SECTION_FLAGS));
        }
        boolean soon = brief;
        CompletableFuture.allOf(futures.values().toArray(new CompletableFuture[0]))
                .whenCompleteAsync(
                        SafeExecutor.done((ignored, err) -> {
                            if (!parts.contains(p) || p.grid != g) {
                                log(name + ": sections arrived after clear");
                                return;
                            }
                            for (Map.Entry<Long, CompletableFuture<Ref<ChunkStore>>> e :
                                    futures.entrySet()) {
                                Ref<ChunkStore> sec =
                                        e.getValue().isCompletedExceptionally()
                                                ? null
                                                : e.getValue().getNow(null);
                                if (sec == null || !sec.isValid()) {
                                    log(
                                            name
                                                    + ": section load failed"
                                                    + (err != null ? ": " + err : ""));
                                    reply.accept(name + ": section load failed, see log");
                                    removePart(p);
                                    parts.remove(p);
                                    if (parent != null) parent.children.remove(p);
                                    return;
                                }
                                p.sections.put(e.getKey(), sec);
                            }
                            int[] placed = {0};
                            for (int from = 0; from < blockMap.size(); from += FILL_STEP) {
                                List<Cell> some =
                                        blockMap.subList(
                                                from, Math.min(blockMap.size(), from + FILL_STEP));
                                later(
                                        w,
                                        some.size(),
                                        soon,
                                        () -> {
                                            if (p.grid != g) return;
                                            for (Cell c : some) {
                                                Ref<ChunkStore> sec =
                                                        p.sectionAt(c.x(), c.y(), c.z());
                                                BlockSection bs =
                                                        sec == null
                                                                ? null
                                                                : sec.getStore()
                                                                        .getComponent(
                                                                                sec,
                                                                                BlockSection
                                                                                        .getComponentType());
                                                if (bs != null
                                                        && bs.set(
                                                                c.x(),
                                                                c.y(),
                                                                c.z(),
                                                                c.id(),
                                                                c.rot(),
                                                                c.filler())) placed[0]++;
                                            }
                                        });
                            }
                            later(
                                    w,
                                    500,
                                    soon,
                                    () -> {
                                        if (!parts.contains(p) || p.grid != g) {
                                            log(name + ": removed before it was filled");
                                            return;
                                        }
                                        int n = placed[0];
                                        for (Map.Entry<Long, Ref<ChunkStore>> e :
                                                p.sections.entrySet()) {
                                            Ref<ChunkStore> sec = e.getValue();
                                            Store<ChunkStore> st = sec.getStore();
                                            BlockSection bs =
                                                    st.getComponent(
                                                            sec, BlockSection.getComponentType());
                                            if (bs != null) bs.invalidate();
                                            ChunkSection meta =
                                                    st.getComponent(
                                                            sec, ChunkSection.getComponentType());
                                            if (meta != null) meta.addKeepLoaded();
                                            st.ensureComponent(
                                                    sec, BlockComponentSection.getComponentType());
                                            st.ensureComponent(
                                                    sec, BlockHealthSection.getComponentType());
                                            int[] s = occupied.get(e.getKey());
                                            w.getChunkLighting()
                                                    .invalidateLightInChunkSection(
                                                            g, s[0], s[1], s[2]);
                                        }
                                        if (tintAt != null)
                                            for (int x = 0; x < p.cx; x++)
                                                for (int z = 0; z < p.cz; z++) {
                                                    Ref<ChunkStore> sec = null;
                                                    for (int y = 0; y < p.cy && sec == null; y++)
                                                        sec = p.sections.get(key(x, y, z));
                                                    ChunkSection meta =
                                                            sec == null
                                                                    ? null
                                                                    : sec.getStore()
                                                                            .getComponent(
                                                                                    sec,
                                                                                    ChunkSection
                                                                                            .getComponentType());
                                                    Ref<ChunkStore> col =
                                                            meta == null
                                                                    ? null
                                                                    : meta
                                                                            .getChunkColumnReference();
                                                    if (col == null || !col.isValid()) continue;
                                                    BlockChunk bc =
                                                            col.getStore()
                                                                    .getComponent(
                                                                            col,
                                                                            BlockChunk
                                                                                    .getComponentType());
                                                    WorldChunk wc =
                                                            col.getStore()
                                                                    .getComponent(
                                                                            col,
                                                                            WorldChunk
                                                                                    .getComponentType());
                                                    if (bc != null && wc != null)
                                                        for (int i = 0; i < 32; i++)
                                                            for (int j = 0; j < 32; j++)
                                                                bc.setTint(
                                                                        wc,
                                                                        i,
                                                                        j,
                                                                        tintAt.applyAsInt(
                                                                                x * 32 + i,
                                                                                z * 32 + j));
                                                }
                                        if (!parts.contains(p)) {
                                            if (p.gridRef != null && p.gridRef.isValid()) {
                                                p.gridRef
                                                        .getStore()
                                                        .removeEntity(
                                                                p.gridRef, RemoveReason.REMOVE);
                                            }
                                            p.grid = null;
                                            p.gridRef = null;
                                            return;
                                        }
                                        keepTicking(p, "spawn");

                                        Holder<EntityStore> eh = EntityStore.REGISTRY.newHolder();
                                        eh.addComponent(
                                                NetworkId.getComponentType(),
                                                new NetworkId(
                                                        es.getExternalData().takeNextNetworkId()));
                                        eh.addComponent(
                                                TransformComponent.getComponentType(),
                                                new TransformComponent(
                                                        new Vector3d(p.pos), toRotation3f(p.rot)));
                                        double maxR = 0;
                                        for (Cell c : blockMap) {
                                            double dx = (c.x() + 0.5) - p.pivot.x,
                                                    dy = (c.y() + 0.5) - p.pivot.y,
                                                    dz = (c.z() + 0.5) - p.pivot.z;
                                            double r2 = dx * dx + dy * dy + dz * dz;
                                            if (r2 > maxR) maxR = r2;
                                        }
                                        double visExtent = Math.max(24.0, 2.0 * Math.sqrt(maxR));
                                        eh.addComponent(
                                                com.hypixel.hytale.server.core.modules.entity
                                                        .component.BoundingBox.getComponentType(),
                                                new com.hypixel.hytale.server.core.modules.entity
                                                        .component.BoundingBox(
                                                        com.hypixel.hytale.math.shape.Box
                                                                .centeredCube(
                                                                        new Vector3d(0, 0, 0),
                                                                        visExtent)));
                                        eh.addComponent(
                                                ChunkGridAttachment.getComponentType(),
                                                ChunkGridAttachment.dev_createChunkGridAttachment(
                                                        gr, new Vector3d(p.pivot)));
                                        int hb =
                                                HitboxCollisionConfig.getAssetMap()
                                                        .getIndex("ChunkGridCollision");
                                        HitboxCollisionConfig cfg =
                                                hb < 0
                                                        ? null
                                                        : HitboxCollisionConfig.getAssetMap()
                                                                .getAsset(hb);
                                        if (cfg != null)
                                            eh.addComponent(
                                                    HitboxCollision.getComponentType(),
                                                    new HitboxCollision(cfg));
                                        eh.ensureComponent(UUIDComponent.getComponentType());
                                        eh.ensureComponent(
                                                EntityStore.REGISTRY
                                                        .getNonSerializedComponentType());
                                        p.entity = es.addEntity(eh, AddReason.SPAWN);
                                        p.state = parent == null ? State.HOVER : State.ATTACHED;
                                        NetworkId eid =
                                                p.entity == null
                                                        ? null
                                                        : es.getComponent(
                                                                p.entity,
                                                                NetworkId.getComponentType());
                                        StringBuilder nk = new StringBuilder();
                                        if (neck.size() > 12)
                                            nk.append(neck.size()).append(" cells");
                                        else
                                            for (Vector3i c : neck)
                                                nk.append(' ')
                                                        .append(c.x)
                                                        .append(',')
                                                        .append(c.y)
                                                        .append(',')
                                                        .append(c.z);
                                        String msg =
                                                name
                                                        + ": grid networkId="
                                                        + p.gridId()
                                                        + " entity="
                                                        + p.entity
                                                        + " entityNetworkId="
                                                        + (eid == null ? "?" : eid.getId())
                                                        + " blocks="
                                                        + n
                                                        + " sections="
                                                        + p.sections.size()
                                                        + " class="
                                                        + className
                                                        + (tintAt != null
                                                                ? " tint=per column"
                                                                : String.format(
                                                                        " tint=#%06x",
                                                                        colour & 0xFFFFFF))
                                                        + " pos="
                                                        + formatVector(p.pos)
                                                        + " pivot="
                                                        + formatVector(p.pivot)
                                                        + (parent == null
                                                                ? " (root)"
                                                                : " parent="
                                                                        + parent.name
                                                                        + " joint="
                                                                        + formatVector(p.offset)
                                                                        + " neck=["
                                                                        + nk.toString().trim()
                                                                        + "]");
                                        log("spawn " + msg);
                                        reply.accept(msg);
                                        then.accept(p);
                                    });
                        }),
                        w);
        return p;
    }

    private record Job(World w, int cost, Runnable run, boolean brief, String what) {}

    private static final ArrayDeque<Job> jobs = new ArrayDeque<>();
    static final int FILL_STEP = 4000;
    public static int fillPerTick = 15000;

    public static void later(World w, int cost, Runnable run) {
        jobs.add(new Job(w, cost, run, brief, ""));
    }

    public static void later(World w, int cost, String what, Runnable run) {
        jobs.add(new Job(w, cost, run, brief, what));
    }

    private static void later(World w, int cost, boolean soon, Runnable run) {
        jobs.add(new Job(w, cost, run, soon, ""));
    }

    public static boolean brief;
    private static final double BRIEF_MS = 6;
    public static long made;

    public static final class Meter {
        private final long from = System.nanoTime();
        private long last, gap, work, worst, most;
        private int ticks;
        private String now = "", dear = "";

        void tick() {
            long n = System.nanoTime();
            if (last != 0) gap = Math.max(gap, n - last);
            last = n;
            ticks++;
            if (work > worst) {
                worst = work;
                dear = now;
            }
            work = most = 0;
            now = "";
        }

        public void work(long nanos) {
            work(nanos, "");
        }

        public void work(long nanos, String what) {
            work += nanos;
            if (nanos > most) {
                most = nanos;
                now = what;
            }
        }

        public String close() {
            meters.remove(this);
            return String.format(
                    "%d ticks in %.1f s, longest time between two ticks %.0f ms (33 is normal),"
                            + " most own work in one tick %.1f ms%s",
                    ticks,
                    (System.nanoTime() - from) / 1e9,
                    gap / 1e6,
                    Math.max(worst, work) / 1e6,
                    (work > worst ? now : dear).isEmpty()
                            ? ""
                            : " (" + (work > worst ? now : dear) + ")");
        }
    }

    private static final List<Meter> meters = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static Meter meter() {
        Meter m = new Meter();
        meters.add(m);
        return m;
    }

    static void runJobs(World w) {
        long t0 = System.nanoTime(), dearest = 0;
        String dear = "";
        for (int spent = 0; !jobs.isEmpty() && jobs.peek().w == w && spent < fillPerTick; ) {
            if (jobs.peek().brief
                    && (spent > 0 && System.nanoTime() - t0 > BRIEF_MS * 1e6
                            || t0 - made < 25_000_000)) break;
            Job j = jobs.poll();
            spent += j.cost;
            long t1 = System.nanoTime();
            try {
                j.run.run();
            } catch (RuntimeException e) {
                log("job failed: " + e);
            }
            long t2 = System.nanoTime() - t1;
            if (t2 > dearest) {
                dearest = t2;
                dear = j.what;
            }
        }
        for (Meter m : meters) m.work(System.nanoTime() - t0, dear);
    }

    static void keepTicking(TitanPart p, String why) {
        var nonTicking = ChunkStore.REGISTRY.getNonTickingComponentType();
        for (Ref<ChunkStore> sec : p.sections.values()) {
            if (sec == null || !sec.isValid()) continue;
            Store<ChunkStore> cs = sec.getStore();
            ChunkSection meta = cs.getComponent(sec, ChunkSection.getComponentType());
            if (meta != null) {
                meta.resetActiveTimer();
                meta.resetKeepAlive();
            }
            if (cs.getArchetype(sec).contains(nonTicking)) {
                cs.tryRemoveComponent(sec, nonTicking);
                log(p.name + " " + why + ": section was NonTicking; ticking again");
            }
            Ref<ChunkStore> col = meta == null ? null : meta.getChunkColumnReference();
            if (col != null && col.isValid() && cs.getArchetype(col).contains(nonTicking)) {
                cs.tryRemoveComponent(col, nonTicking);
                log(p.name + " " + why + ": column was NonTicking; ticking again");
            }
        }
    }

    static int countBlocks(TitanPart p) {
        int n = 0;
        for (Cell c : p.blocks) if (p.blockAt(c.x(), c.y(), c.z()) != 0) n++;
        return n;
    }

    public static boolean whole(TitanPart p) {
        if (p.entity == null
                || !p.entity.isValid()
                || p.gridRef == null
                || !p.gridRef.isValid()
                || p.sections.isEmpty()) return false;
        for (Ref<ChunkStore> s : p.sections.values()) if (s == null || !s.isValid()) return false;
        return true;
    }

    private static final Map<Long, Long> asked = new HashMap<>();

    static void holdWorld(World w, TitanPart p) {
        double r = Math.max(p.cx, Math.max(p.cy, p.cz)) * 16 + 16;
        TitanBody k = root(p).walker;
        holdWorld(w, p.pos, r, k != null && k.shape.kind.far());
        if (k instanceof FlyingBody f && p.parent == null && f.flies())
            holdWorld(w, f.ahead(3), 48 + 0.5 * f.span, true);
    }

    private static void holdWorld(World w, Vector3d at, double r, boolean alive) {
        ChunkStore main = w.getChunkStore();
        var still = ChunkStore.REGISTRY.getNonTickingComponentType();
        List<Ref<ChunkStore>> wakes = alive ? new ArrayList<>() : List.of();
        for (int x = ChunkUtil.chunkCoordinate(at.x - r);
                x <= ChunkUtil.chunkCoordinate(at.x + r);
                x++)
            for (int z = ChunkUtil.chunkCoordinate(at.z - r);
                    z <= ChunkUtil.chunkCoordinate(at.z + r);
                    z++)
                for (int y = ChunkUtil.chunkCoordinate(at.y - r);
                        y <= ChunkUtil.chunkCoordinate(at.y + r);
                        y++) {
                    Ref<ChunkStore> sec = main.getChunkSectionReference(x, y, z);
                    if (sec == null || !sec.isValid()) {
                        long k =
                                ((long) (x & 0x1FFFFF) << 42)
                                        | ((long) (y & 0x1FFFFF) << 21)
                                        | (z & 0x1FFFFF);
                        if (ticks - asked.getOrDefault(k, -1000L) < 200) continue;
                        if (asked.size() > 20000) asked.clear();
                        asked.put(k, ticks);
                        int a = x, b = y, c = z;
                        SafeExecutor.on(
                                w,
                                () -> {
                                    try {
                                        main.getChunkSectionReferenceAsync(a, b, c, SECTION_FLAGS);
                                    } catch (RuntimeException e) {
                                    }
                                });
                        continue;
                    }
                    ChunkSection meta =
                            sec.getStore().getComponent(sec, ChunkSection.getComponentType());
                    if (meta == null) continue;
                    meta.resetKeepAlive();
                    meta.resetActiveTimer();
                    if (alive && sec.getStore().getArchetype(sec).contains(still)) wakes.add(sec);
                    Ref<ChunkStore> col = meta.getChunkColumnReference();
                    WorldChunk wc =
                            col == null || !col.isValid()
                                    ? null
                                    : col.getStore()
                                            .getComponent(col, WorldChunk.getComponentType());
                    if (wc != null) wc.resetKeepAlive();
                }
        if (!wakes.isEmpty())
            SafeExecutor.on(
                    w,
                    () -> {
                        for (Ref<ChunkStore> sec : wakes)
                            if (sec.isValid() && sec.getStore().getArchetype(sec).contains(still))
                                sec.getStore().tryRemoveComponent(sec, still);
                    });
    }

    public static void enliven(World w, int[] a, int[] b) {
        var still = ChunkStore.REGISTRY.getNonTickingComponentType();
        for (int x = a[0] >> 5; x <= b[0] >> 5; x++)
            for (int y = a[1] >> 5; y <= b[1] >> 5; y++)
                for (int z = a[2] >> 5; z <= b[2] >> 5; z++) {
                    Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReference(x, y, z);
                    if (sec == null || !sec.isValid()) continue;
                    ChunkSection meta =
                            sec.getStore().getComponent(sec, ChunkSection.getComponentType());
                    if (meta != null) {
                        meta.resetKeepAlive();
                        meta.resetActiveTimer();
                    }
                    if (sec.getStore().getArchetype(sec).contains(still))
                        sec.getStore().tryRemoveComponent(sec, still);
                }
    }

    static void lose(World w, TitanPart p) {
        TitanPart r = root(p);
        boolean standing =
                p.state == State.HOVER || p.state == State.ATTACHED && cutFrom(p) == null;
        TitanPart top = standing ? r : cutFrom(p) == null ? p : cutFrom(p);
        List<TitanPart> gone = new ArrayList<>();
        for (TitanPart q : parts) {
            if (root(q) != r || q.state == State.SETTLED || q.state == State.SPAWNING) continue;
            TitanPart c = cutFrom(q);
            if (standing ? c == null : c == top) gone.add(q);
        }
        for (TitanPart q : gone) {
            DebrisPhysicsManager.forget(q);
            q.state = State.SETTLED;
            q.settledInfo = "lost, its grid was unloaded";
        }
        log(
                "LOST: "
                        + p.name
                        + "'s grid was unloaded by the server; "
                        + gone.size()
                        + " part(s) of "
                        + top.name
                        + " taken away, no blocks cut or placed");
        SafeExecutor.on(
                w,
                () -> {
                    for (TitanPart q : gone) if (q.grid != null) removePart(q);
                    if (!standing) return;
                    if (r.fight != null) r.fight.stop();
                    parts.removeAll(gone);
                    if (r.dying == null) ActiveTitanStore.lost(w, r);
                });
    }

    @Nullable
    private static TitanPart cutFrom(TitanPart p) {
        for (TitanPart q = p; q != null; q = q.parent) if (q.state == State.FALLING) return q;
        return null;
    }

    public static boolean groundReady(World w, TitanPart p) {
        for (int d : new int[] {0, 24}) {
            Ref<ChunkStore> s =
                    w.getChunkStore()
                            .getChunkSectionReferenceAtBlock(
                                    (int) Math.floor(p.pos.x),
                                    (int) Math.floor(p.pos.y) - d,
                                    (int) Math.floor(p.pos.z));
            if (s == null || !s.isValid()) return false;
        }
        return true;
    }

    private static long counted;

    static void broke(TitanPart p, int x, int y, int z) {
        p.marked = true;
        World active = world;
        if (active != null && (p.state == State.ATTACHED || p.state == State.HOVER))
            later(
                    active,
                    1,
                    () -> {
                        if (parts.contains(p)
                                && (p.state == State.ATTACHED || p.state == State.HOVER)
                                && p.blockAt(x, y, z) == 0)
                            LooseVoxelSplitter.afterBreak(active, p, x, y, z);
                    });
        if (p.parent != null) p.loose = true;
        for (TitanPart q : parts)
            if (q.parent == p && q.joint != null && q.joint.near(true, x, y, z)) q.loose = true;
    }

    private static void joins(TitanPart p) {
        StructuralJoint j =
                new StructuralJoint(
                        p.neck, p.ball, p.pivot, new Vector3d(p.offset).add(p.parent.pivot));
        p.joint = j;
        List<Cell> limb = List.copyOf(p.blocks), body = List.copyOf(p.parent.blocks);
        java.util.concurrent.CompletableFuture.runAsync(
                        () -> {
                            java.util.Set<Long> a = rock(limb), b = rock(body);
                            p.solids = a.size();
                            p.parent.solids = b.size();
                            p.born =
                                    j.count(
                                                    (x, y, z) ->
                                                            a.contains(TitanShape.key(x, y, z)),
                                                    Math.max(1, a.size() / 2),
                                                    (x, y, z) ->
                                                            b.contains(TitanShape.key(x, y, z)),
                                                    mainOf(b.size()),
                                                    9999)
                                            .carry();
                            p.carries = p.born;
                            if (p.born < 2)
                                log(
                                        "JOINT "
                                                + p.name
                                                + ": only "
                                                + p.born
                                                + " way(s) lead through its neck, "
                                                + p.neck.size()
                                                + " neck blocks");
                        })
                .exceptionally(e -> {
                    log("JOINT " + p.name + ": " + e);
                    return null;
                });
    }

    private static java.util.Set<Long> rock(List<Cell> l) {
        java.util.Set<Long> s = new java.util.HashSet<>();
        java.util.Map<Integer, Boolean> solid = new java.util.HashMap<>();
        for (Cell c : l)
            if (solid.computeIfAbsent(c.id(), TitanEngine::isSolid))
                s.add(TitanShape.key(c.x(), c.y(), c.z()));
        return s;
    }

    private static int mainOf(int solids) {
        return Math.max(1, Math.min(3000, solids / 4));
    }

    @Nullable
    static StructuralJoint.Found count(TitanPart p, int enough) {
        if (p.joint == null || p.born < 0 || !whole(p) || !whole(p.parent)) return null;
        java.util.Map<Integer, Boolean> solid = new java.util.HashMap<>();
        StructuralJoint.Solid
                a = (x, y, z) -> solid.computeIfAbsent(p.blockAt(x, y, z), TitanEngine::isSolid),
                b =
                        (x, y, z) ->
                                solid.computeIfAbsent(
                                        p.parent.blockAt(x, y, z), TitanEngine::isSolid);
        StructuralJoint.Found f =
                p.joint.count(a, Math.max(1, p.solids / 2), b, mainOf(p.parent.solids), enough);
        if (f.piece() == 0) return f;
        int left = 0;
        for (Cell c : p.blocks) if (a.at(c.x(), c.y(), c.z())) left++;
        return p.joint.count(a, Math.max(1, left / 2), b, mainOf(p.parent.solids), enough);
    }

    static int holds(TitanPart p) {
        return Math.max(
                (int) TitanHealthConfig.tear("least", 1),
                (int) Math.floor(TitanHealthConfig.tear("share", 0.12) * p.born));
    }

    private static void hangs(World w, TitanPart p) {
        if (p.joint == null) {
            if (whole(p) && whole(p.parent)) joins(p);
            return;
        }
        if (!p.loose || p.born <= 0 || ticks < counted) return;
        long from = System.nanoTime();
        int holds = holds(p);
        StructuralJoint.Found f = count(p, holds + 1);
        if (f == null) return;
        p.loose = false;
        counted = ticks + 4;
        double took = (System.nanoTime() - from) / 1e6;
        if (took > 5) log(String.format("JOINT %s: %.1f ms to count", p.name, took));
        p.carries = f.carry();
        if (f.carry() == 0) {
            if (f.piece() > 0)
                sever(
                        p,
                        "cut through: its neck only holds "
                                + f.piece()
                                + " blocks, the rest hung on them");
            else
                sever(
                        p,
                        "nothing joins it to "
                                + p.parent.name
                                + " any more, "
                                + neckLeft(p)
                                + " of "
                                + p.neck.size()
                                + " neck blocks are still there");
            return;
        }
        if (f.carry() > holds
                || f.carry() >= p.born
                || !p.heart.isEmpty()
                || TitanHealthConfig.tear("share", 0.12) <= 0) return;
        p.tearsAt = f.carry();
        tears(w, p);
    }

    private static void tears(World w, TitanPart p) {
        int ticks = Math.max(1, (int) Math.round(30 * TitanHealthConfig.tear("seconds", 0.5)));
        if (p.tears++ == 0) {
            p.hangs = new Vector3d();
            for (Cell c : p.blocks) p.hangs.add(c.x(), c.y(), c.z());
            p.hangs.div(Math.max(1, p.blocks.size())).add(0.5, 0.5, 0.5).sub(p.pivot);
            var pl =
                    p.striker == null || !p.striker.isValid()
                            ? null
                            : p.striker
                                    .getStore()
                                    .getComponent(p.striker, PlayerRef.getComponentType());
            log(
                    String.format(
                            "TEAR %s: carried by %d of %d, gives way%s",
                            p.name,
                            p.tearsAt,
                            p.born,
                            pl == null ? "" : ", last struck by " + pl.getUsername()));
        }
        if (p.tears > ticks) {
            p.tears = 0;
            p.carries = p.tearsAt;
            sever(p, "torn off, too little was left to carry it");
            return;
        }
        if (p.tears % 5 == 1) {
            Vector3i c = p.neck.get(rng.nextInt(p.neck.size()));
            Vector3d at = place(p, c);
            double size = Math.sqrt(Math.max(0.3, Math.cbrt(p.blocks.size()) / 12));
            int n = p.tears / 5;
            SafeExecutor.on(
                    w, () -> SleepingTitanManager.tear(w.getEntityStore().getStore(), at, size, n));
        }
    }

    private static void sags(TitanPart p) {
        double u = Math.min(1, p.tears / Math.max(1, 30 * TitanHealthConfig.tear("seconds", 0.5))),
                by = Math.toRadians(TitanHealthConfig.tear("sag", 5)) * u * u;
        Vector3d way = p.rot.transform(new Vector3d(p.hangs)),
                axis = new Vector3d(way).cross(0, -1, 0);
        if (axis.length() < 0.25 * way.length()) {
            p.parent.rot.transform(axis.set(0, 0, p.offset.x > 0 ? 1 : -1));
            by *= 0.6;
        }
        axis.normalize();
        p.rot.premul(new Quaterniond().rotationAxis(by, axis.x, axis.y, axis.z));
    }

    private static boolean gone(TitanPart p, List<Vector3i> cells) {
        for (Vector3i c : cells)
            if (p.sectionAt(c.x, c.y, c.z) == null || p.blockAt(c.x, c.y, c.z) != 0) return false;
        return true;
    }

    static int neckLeft(TitanPart p) {
        int n = 0;
        for (Vector3i c : p.neck) if (p.sectionAt(c.x, c.y, c.z) == null) return -1;
        for (Vector3i c : p.neck) if (p.blockAt(c.x, c.y, c.z) != 0) n++;
        return n;
    }

    static String heartLine(TitanPart p) {
        return String.format("%.0f / %.0f HP (%s)", p.pool * p.poolHp(), p.poolHp(), p.className);
    }

    static void hurtHeart(
            Store<EntityStore> es,
            TitanPart p,
            float hp,
            @Nullable Ref<EntityStore> by,
            String what) {
        if (p.pool <= 0 || root(p).dying != null) return;
        if (!what.startsWith("/titan") && !InteriorRoomManager.reach(p, by)) {
            log("HEART " + p.name + ": " + what + " does nothing, its chamber is still closed");
            return;
        }
        if (!what.startsWith("/titan") && root(p).walker != null && root(p).walker.heartShut()) {
            log("HEART " + p.name + ": " + what + " does nothing, its ribs are whole");
            return;
        }
        markHit(p, es);
        if (by != null) root(p).killer = by;
        TitanBossBar.hit(p, by);
        String before = heartLine(p);
        p.pool = Math.max(0, p.pool - hp / p.poolHp());
        if (p.pool < 1e-4f) p.pool = 0;
        log(
                String.format(
                        "HEART %s: %s, %.1f HP | %s -> %s",
                        p.name, what, hp, before, heartLine(p)));
        if (p.pool > 0) showHeart(p, es.getResource(TimeResource.getResourceType()).getNow());
        keepTicking(p, "heart");
    }

    static void showHeart(TitanPart p, Instant now) {
        float want = Math.max(0.02f, p.pool);
        for (Vector3i c : p.heart) {
            if (p.isHeart(c.x + 1, c.y, c.z)
                    && p.isHeart(c.x - 1, c.y, c.z)
                    && p.isHeart(c.x, c.y + 1, c.z)
                    && p.isHeart(c.x, c.y - 1, c.z)
                    && p.isHeart(c.x, c.y, c.z + 1)
                    && p.isHeart(c.x, c.y, c.z - 1)) continue;
            Ref<ChunkStore> sec = p.sectionAt(c.x, c.y, c.z);
            BlockHealthSection h =
                    sec == null
                            ? null
                            : sec.getStore()
                                    .getComponent(sec, BlockHealthSection.getComponentType());
            if (h == null || p.blockAt(c.x, c.y, c.z) == 0) continue;
            float is = h.getHealth(c.x, c.y, c.z);
            if (is < want - 1e-4f) {
                h.clearHealth(ChunkUtil.indexBlock(c.x, c.y, c.z));
                is = 1;
            }
            if (is > want + 1e-4f) h.damage(c.x, c.y, c.z, is - want, now);
        }
    }

    static void shatter(Store<EntityStore> es, TitanPart p, @Nullable Ref<EntityStore> killer) {
        int n = 0;
        for (Vector3i c : p.heart) {
            Ref<ChunkStore> sec = p.sectionAt(c.x, c.y, c.z);
            if (sec == null || p.blockAt(c.x, c.y, c.z) == 0) continue;
            if (BlockOperations.setBlock(
                    p.grid,
                    sec,
                    c.x,
                    c.y,
                    c.z,
                    0,
                    BlockType.EMPTY,
                    0,
                    0,
                    n % Math.max(1, p.heart.size() / 30) == 0 ? 0 : BlockReleaseQueue.SILENT)) n++;
        }
        if (p.room != null) {
            int out = 0;
            for (long k : p.room.thin) {
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                Ref<ChunkStore> sec = p.sectionAt(x, y, z);
                if (sec != null
                        && p.blockAt(x, y, z) != 0
                        && BlockOperations.setBlock(
                                p.grid,
                                sec,
                                x,
                                y,
                                z,
                                0,
                                BlockType.EMPTY,
                                0,
                                0,
                                out % 12 == 0 ? 0 : BlockReleaseQueue.SILENT)) out++;
            }
            log(
                    "ROOM "
                            + root(p).name
                            + ": the burst blows "
                            + out
                            + " blocks out of the thin wall");
        }
        Vector3d mid = new Vector3d();
        for (Vector3i c : p.heart) mid.add(c.x + 0.5, c.y + 0.5, c.z + 0.5);
        p.rot.transform(mid.div(p.heart.size()).sub(p.pivot)).add(p.pos);
        TransformComponent t =
                killer != null && killer.isValid() && killer.getStore() == es
                        ? es.getComponent(killer, TransformComponent.getComponentType())
                        : null;
        Vector3d at =
                t != null && t.getPosition().distance(mid) < 60
                        ? new Vector3d(t.getPosition()).add(0, 1, 0)
                        : mid;
        TitanHealthConfig.Size s = TitanHealthConfig.size(p.className);
        String drop = "nothing";
        try {
            String dropId = p.corrupted ? "Ingredient_Crystal_Void" : s.drop();
            List<ItemStack> items = new ArrayList<>();
            if (s.block() != null && !s.block().isEmpty()) items.add(new ItemStack(s.block(), 1));
            for (int left = s.drops(); left > 0; left -= 5)
                items.add(new ItemStack(dropId, Math.min(5, left)));
            List<ItemStack> overflow = new ArrayList<>();
            var pl =
                    killer != null && killer.isValid() && killer.getStore() == es
                            ? es.getComponent(
                                    killer,
                                    com.hypixel.hytale.server.core.entity.entities.Player
                                            .getComponentType())
                            : null;
            for (ItemStack it : items) {
                if (it == null || it.isEmpty()) continue;
                if (pl != null) {
                    var tx = pl.getInventory().getCombinedHotbarFirst().addItemStack(it);
                    ItemStack rem = tx == null ? it : tx.getRemainder();
                    if (rem != null && !rem.isEmpty()) overflow.add(rem);
                } else {
                    overflow.add(it);
                }
            }
            if (!overflow.isEmpty()) {
                for (Holder<EntityStore> h :
                        ItemComponent.generateItemDrops(es, overflow, at, new Rotation3f()))
                    if (h != null) es.addEntity(h, AddReason.SPAWN);
            }
            drop =
                    "1 "
                            + s.block()
                            + (s.drops() > 0 ? " + " + s.drops() + " " + dropId : "")
                            + (pl != null ? " (to killer bag)" : " (dropped)");
        } catch (RuntimeException e) {
            drop = "nothing (" + e + ")";
        }
        log(
                String.format(
                        "HEART %s shatters: %d core blocks, drops %s at %s",
                        p.name, n, drop, formatVector(at)));
    }

    static void dropOre(
            Store<EntityStore> es,
            TitanPart p,
            int x,
            int y,
            int z,
            BlockType bt,
            @Nullable Vector3d miner,
            boolean creative,
            @Nullable Ref<EntityStore> who) {
        if (p.grid != null && p.blockAt(x, y, z) != 0) {
            log("ORE " + p.name + ": " + bt.getId() + " is still there, no drop");
            return;
        }
        String what = "nothing (creative)";
        Vector3d at =
                p.rot.transform(new Vector3d(x + 0.5, y + 0.5, z + 0.5).sub(p.pivot)).add(p.pos);
        if (miner != null && miner.distance(at) < 12)
            at.lerp(
                    new Vector3d(miner).add(0, 1, 0),
                    Math.min(0.7, 1.3 / Math.max(0.1, miner.distance(at))));
        if (!creative)
            try {
                var g = bt.getGathering();
                var b = g == null ? null : g.getBreaking();
                List<ItemStack> items =
                        BlockHarvestUtils.getDrops(
                                bt,
                                b == null ? 1 : Math.max(1, b.getQuantity()),
                                b == null ? null : b.getItemId(),
                                b == null ? null : b.getDropListId());
                List<ItemStack> left = new ArrayList<>();
                boolean bag =
                        who != null
                                && who.isValid()
                                && who.getStore() == es
                                && es.getComponent(
                                                who,
                                                com.hypixel.hytale.server.core.entity.entities
                                                        .Player.getComponentType())
                                        != null
                                && miner != null
                                && miner.distance(at) < 16;
                for (ItemStack i : items) {
                    if (i == null || i.isEmpty()) continue;
                    ItemStack rest = i;
                    if (bag)
                        try {
                            rest =
                                    com.hypixel.hytale.server.core.entity.entities.Player.giveItem(
                                                    i, who, es)
                                            .getRemainder();
                        } catch (RuntimeException e) {
                            log("DROP " + p.name + ": could not give " + i + ": " + e);
                        }
                    if (rest != null && !rest.isEmpty()) left.add(rest);
                }
                if (!left.isEmpty()) {
                    if (bag) at = new Vector3d(miner).add(0, 1, 0);
                    for (Holder<EntityStore> h :
                            ItemComponent.generateItemDrops(es, left, at, new Rotation3f()))
                        if (h != null) es.addEntity(h, AddReason.SPAWN);
                }
                StringBuilder s = new StringBuilder();
                for (ItemStack i : items)
                    s.append(s.isEmpty() ? "" : ", ")
                            .append(i.getQuantity())
                            .append(' ')
                            .append(i.getItemId());
                what =
                        s.toString()
                                + (bag
                                        ? left.isEmpty()
                                                ? " into the bag"
                                                : ", "
                                                        + left.size()
                                                        + " stack(s) did not fit and lie at their"
                                                        + " feet"
                                        : "");
            } catch (RuntimeException e) {
                what = "nothing (" + e + ")";
            }
        log(
                "ORE "
                        + p.name
                        + " "
                        + x
                        + ","
                        + y
                        + ","
                        + z
                        + ": "
                        + bt.getId()
                        + " mined, drops "
                        + what
                        + " at "
                        + formatVector(at));
    }

    static int heartLeft(TitanPart p) {
        int n = 0;
        for (Vector3i c : p.heart) {
            if (p.sectionAt(c.x, c.y, c.z) == null) return -1;
            if (p.blockAt(c.x, c.y, c.z) != 0) n++;
        }
        return n;
    }

    public static boolean isSolid(int id) {
        if (id <= 0) return false;
        BlockType t = BlockType.getAssetMap().getAsset(id);
        return t != null && !t.isUnknown() && t.getMaterial() == BlockMaterial.Solid;
    }

    public static int worldBlock(World w, int x, int y, int z) {
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        if (sec == null || !sec.isValid()) return Integer.MIN_VALUE;
        BlockSection bs = sec.getStore().getComponent(sec, BlockSection.getComponentType());
        return bs == null ? Integer.MIN_VALUE : bs.get(x, y, z);
    }

    public static final class Tick extends TickingSystem<EntityStore> {
        @Override
        public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
            World here = store.getExternalData().getWorld();
            if (SafeExecutor.quiet(here)) return;
            SafeExecutor.run(
                    "tick",
                    () -> {
                        ticked(dt, store, here);
                        if (nothing(here)) SafeExecutor.rest(here);
                    });
        }

        private static boolean nothing(World w) {
            if (w == world && (!parts.isEmpty() || !meters.isEmpty())
                    || BlockEntityPool.any(w)
                    || !slices.isEmpty()
                    || VillageLife.active()
                    || FootstepCrushHandler.busy(w)
                    || BurrowController.busy(w)
                    || DebrisPhysicsManager.crumbles(w)
                    || SleepingTitanManager.busy(w)
                    || ActiveTitanStore.busy(w)) return false;
            for (Job j : jobs) if (j.w == w) return false;
            return true;
        }

        private static void closed(World w) {
            log(
                    "world "
                            + w.getName()
                            + " is closed: "
                            + parts.size()
                            + " part(s) that were in it are forgotten here");
            parts.clear();
            slices.clear();
            DebrisPhysicsManager.clear();
            BlockEntityPool.closed(w);
            DestructibleTerrain.closed(w);
            TitanCollision.closed(w);
            SilkWebTrap.closed(w);
            EmberProjectile.closed(w);
            ParkedTitanStore.closed(w);
            TitanHomeStore.closed(w);
            TitanCombatController.clear();
            VillageLife.clear();
            meters.clear();
            asked.clear();
            ActiveTitanStore.closed(w);
            world = null;
        }

        private void ticked(float dt, Store<EntityStore> store, World here) {
            if (world != null && world != here && !world.isAlive()) closed(world);
            if (!jobs.isEmpty()) jobs.removeIf(j -> j.w != here && !j.w.isAlive());
            if (!jobs.isEmpty() && jobs.peek().w == here)
                SafeExecutor.on(here, () -> runJobs(here));
            SleepingTitanManager.tick(here, store, dt);
            ActiveTitanStore.tick(here);
            ActiveTitanStore.watchdogTick(here);
            ChunkGridBudget.maintain(here);
            WildTitanSpawner.tick(here);
            TitanHomeStore.safe("Hollows.tick", () -> HollowsEventManager.tick(here, store));
            TitanHomeStore.safe(
                    "Tame.tick",
                    () -> {
                        TitanTamingManager.tick(here);
                        TitanTamingManager.tickAnim(here, dt);
                    });
            PlayerClaimTracker.tick(here);
            TitanHomeStore.safe("Lived.tick", () -> TitanHomeStore.tick(here));
            TitanHomeStore.safe("Aboard.tick", () -> RidingStateStore.tick(here));
            TitanHomeStore.safe("GlacierIce.tick", () -> GlacierIce.tick(here));
            TitanHomeStore.safe("RedwoodRoots.tick", () -> RedwoodRoots.tick(here));
            TitanHomeStore.safe("VolcanoCrust.tick", () -> VolcanoCrust.tick(here));
            TitanHomeStore.safe("Shots.tick", () -> ProjectileManager.tick(here));
            TitanHomeStore.safe("DuneWake.tick", () -> DuneWake.tick(here));
            TitanHomeStore.safe("Founder.tick", () -> TitanFounderPlanner.tick(here));
            if (here == world || VillageLife.livesIn(here))
                SafeExecutor.on(
                        here,
                        () ->
                                TitanHomeStore.safe(
                                        "VillageLife.tick",
                                        () ->
                                                VillageLife.tick(
                                                        here,
                                                        here.getEntityStore().getStore(),
                                                        dt)));
            if (FootstepCrushHandler.busy(here))
                SafeExecutor.on(here, () -> FootstepCrushHandler.work(here));
            if (BurrowController.busy(here))
                SafeExecutor.on(here, () -> BurrowController.work(here));
            if (here == world && DebrisSnapshotManager.any())
                SafeExecutor.on(here, () -> DebrisSnapshotManager.tick(here));
            if (OverhangCollapseTracker.busy(here))
                SafeExecutor.on(here, () -> OverhangCollapseTracker.work(here));
            if (removing()) SafeExecutor.on(here, TitanEngine::drainRemovals);
            if (DebrisPhysicsManager.crumbles(here))
                SafeExecutor.on(here, () -> DebrisPhysicsManager.crumble(here));
            if (!slices.isEmpty()) SafeExecutor.on(here, () -> sliced(here));
            World w = world;
            if (here == w) for (Meter m : meters) m.tick();
            if (w == null || parts.isEmpty() || store != w.getEntityStore().getStore()) {
                if (BlockEntityPool.any(here)) {
                    DebrisPhysicsManager.tickAll(here, store);
                    BlockEntityPool.writeAndMaintain(here, store);
                }
                return;
            }
            ticks++;
            if (ticks % 6 == 0) SafeExecutor.on(w, () -> DeckLoadSolver.tick(w));
            for (TitanPart p : parts)
                if (p.state == State.ATTACHED || p.state == State.HOVER) {
                    p.previousPos.set(p.pos);
                    p.previousRot.set(p.rot);
                    p.poseInterval = dt;
                }
            long at = System.nanoTime();
            for (TitanPart p : parts)
                if ((p.entity != null || p.state == State.SPAWNING)
                        && (ticks + p.name.length()) % 10 == 0) holdWorld(w, p);
            for (TitanPart p : parts)
                if (p.state != State.SETTLED && p.state != State.SPAWNING && !whole(p)) lose(w, p);
            for (TitanPart p : parts) {
                if (p.state == State.SETTLED || p.state == State.SPAWNING) continue;
                boolean nonTicking = false;
                for (Ref<ChunkStore> sec : p.sections.values()) {
                    if (sec == null || !sec.isValid()) continue;
                    ChunkSection meta =
                            sec.getStore().getComponent(sec, ChunkSection.getComponentType());
                    if (meta != null) {
                        meta.resetActiveTimer();
                        meta.resetKeepAlive();
                    }
                    if (ticks % 20 == 0
                            && sec.getStore()
                                    .getArchetype(sec)
                                    .contains(ChunkStore.REGISTRY.getNonTickingComponentType()))
                        nonTicking = true;
                }
                if (nonTicking) SafeExecutor.on(w, () -> keepTicking(p, "watchdog"));
            }
            at = PerformanceProfiler.lap("keeping it loaded", at);
            for (TitanPart p : parts) {
                if (p.state != State.ATTACHED
                        || p.parent == null
                        || p.neck.isEmpty()
                        || p.sections.isEmpty()
                        || root(p).dying != null) continue;
                if (gone(p, p.neck)) {
                    p.carries = 0;
                    sever(p, "last neck block gone");
                } else if (p.tears > 0) tears(w, p);
                else hangs(w, p);
            }
            for (TitanPart p : parts)
                if (p.parent == null
                        && p.walker != null
                        && p.dying == null
                        && p.waking == null
                        && p.state == State.HOVER
                        && p.walker.mortal() != null) {
                    kill(p, p.walker.mortal());
                    break;
                }
            for (TitanPart p : parts)
                if (!p.heart.isEmpty()
                        && (p.state == State.HOVER || p.state == State.ATTACHED)
                        && root(p).dying == null
                        && (p.pool <= 0 || gone(p, p.heart))) kill(root(p), "heart destroyed");
            at = PerformanceProfiler.lap("joints and heart", at);
            for (TitanPart p : new ArrayList<>(parts))
                if (p.waking != null) p.waking.pose(dt);
                else if (p.walker != null && p.state == State.HOVER) walkTick(store, w, p, dt);
            at = PerformanceProfiler.lap("mind, fight and body", at);
            for (TitanPart p : parts) {
                switch (p.state) {
                    case HOVER -> {
                        double rate = swayRate;
                        if (rate != 0 && p.parent == null && p.waking == null) {
                            if (p.walker != null) p.walkerHeld = true;
                            if (parts.indexOf(p) == firstRoot()) {
                                swayYaw += rate;
                                if (Math.abs(swayYaw) >= SWAY_LIMIT) {
                                    swayYaw = Math.copySign(SWAY_LIMIT, swayYaw);
                                    swayRate = -rate;
                                }
                            }
                        }
                        if (p.parent == null)
                            p.rot.rotationY(swayYaw).mul(p.restRot).mul(p.localRot);
                    }
                    case ATTACHED -> {
                        TitanPart par = p.parent;
                        p.rot.set(par.rot).mul(p.localRot);
                        if (p.tears > 0) sags(p);
                        p.pos.set(par.rot.transform(new Vector3d(p.offset)).add(par.pos));
                        TerrainImpactHandler.avoid(p, dt);
                        if (p.sole != null) p.sole.finish();
                    }
                    default -> {}
                }
            }
            at = PerformanceProfiler.lap("placing the parts", at);
            DestructibleTerrain.tick(w);
            TitanCollision.tick(w);
            at = PerformanceProfiler.lap("what its limbs run into", at);
            DebrisPhysicsManager.tickAll(w, store);
            for (TitanPart p : parts) {
                if (p.state == State.HOVER
                        || p.state == State.ATTACHED
                        || p.state == State.FALLING) {
                    write(store, p);
                }
            }
            BlockEntityPool.writeAndMaintain(w, store);
            CombatMoveSelector.waves(w, store, dt);
            at = PerformanceProfiler.lap("falling parts and waves", at);
            InteriorRoomManager.tick(w, store);
            healTick(store, dt);
            TitanBossBar.tick(w, store);
            PerformanceProfiler.lap("chamber, healing, bars", at);
            int up = 0;
            for (TitanPart p : parts)
                if (p.walker != null && p.state == State.HOVER && p.dying == null) up++;
            PerformanceProfiler.end(up);
        }

        private static int firstRoot() {
            for (int i = 0; i < parts.size(); i++) if (parts.get(i).state == State.HOVER) return i;
            return -1;
        }
    }

    @Nullable
    public static Map<String, KinematicRig.Bone> giveWalker(TitanPart root, TitanShape g) {
        Map<String, KinematicRig.Bone> bones = new HashMap<>();
        String pre = root.name.substring(0, root.name.lastIndexOf('.') + 1);
        for (TitanPart p : parts) {
            if (root(p) != root) continue;
            State up = p.parent == null ? State.HOVER : State.ATTACHED;
            bones.put(
                    p.name,
                    new KinematicRig.Bone(
                            p.name,
                            p.parent == null ? null : bones.get(p.parent.name),
                            p.offset,
                            p.localRot,
                            () -> p.state == up));
        }
        for (TitanShape.Part q : g.parts)
            if (!q.spare && !bones.containsKey(pre + q.name)) {
                log(root.name + ": " + q.name + " is missing, so it will not walk");
                return null;
            }
        TitanBody k = g.kind.live().of(g, n -> bones.get(pre + n), g.seed);
        k.log = s -> log("walk " + root.name + ": " + s);
        k.learn.say = (kind, text) -> log(kind + " " + root.name + ": " + text);
        root.walker = k;
        String titan =
                root.name.lastIndexOf('.') < 0
                        ? root.name
                        : root.name.substring(0, root.name.lastIndexOf('.'));
        k.isHomed =
                () ->
                        TitanHomeStore.lives(titan)
                                || (root.grid != null
                                        && TitanTamingManager.isLivedIn(
                                                root.grid.getWorld(), root));
        World w = root.grid.getWorld();
        k.water =
                k.shape.kind.sands()
                        ? new DesertDunesAdapter(w, k.shape.kind.ices())
                        : new OceanWaterAdapter(w);
        if (k instanceof WhaleBody wh && wh.ice) {
            var said = wh.log;
            wh.log = m -> said.accept(WhaleBody.icy(m));
        }
        if (k instanceof WhaleBody wh && wh.sand) {
            boolean ice = wh.ice;
            wh.sandy =
                    new WhaleBody.Sand() {
                        @Override
                        public void head(double x, double z, double yaw, double near, boolean on) {
                            DuneWake.head(w, titan, x, z, yaw, near, on, ice);
                        }

                        @Override
                        public int dig(double[] req) {
                            return DuneWake.dig(w, titan, req, ice);
                        }

                        @Override
                        public void bed(double[] req) {
                            if (ice) GlacierIce.bed(w, titan, req);
                        }

                        @Override
                        public void unbed() {
                            if (ice) GlacierIce.unbed(w, titan);
                        }

                        @Override
                        public void slabs(double[] req) {
                            if (ice) GlacierIce.slabs(w, titan, req);
                        }

                        @Override
                        public void seen(double x, double z, double reach) {
                            if (ice) GlacierIce.seen(w, titan, x, z, reach);
                        }
                    };
        }
        k.sky = new SkyAtmosphereAdapter(w);
        k.rock = new StoneTerrainAdapter(w, root);
        for (TitanShape.Part q : g.parts)
            if (q.sole) {
                KinematicRig.Bone bone = bones.get(pre + q.name);
                if (bone == null || bone.parent == null) continue;
                for (TitanPart p : parts)
                    if (p.name.equals(bone.name) && root(p) == root) {
                        bone.sole = p.sole = new FootContactSolver(p, k.rock);
                        break;
                    }
            }
        k.shows =
                (kind, at, size) ->
                        SafeExecutor.on(
                                w,
                                () -> {
                                    SleepingTitanManager.sea(
                                            w,
                                            kind.equals("cry") && k.shape.kind == TitanSpecies.MOTH
                                                    ? "mothcry"
                                                    : kind,
                                            at,
                                            size,
                                            k.low(at));
                                    if (kind.equals("draft")
                                            || kind.equals("touch")
                                                    && size > 0.8 * Math.sqrt(k.scale))
                                        TerrainImpactHandler.wind(w, root, at, size, k.scale);
                                });
        k.digs = new BurrowController.Live(w, root, k);
        k.onSlapImpact =
                () ->
                        SafeExecutor.on(
                                w,
                                () ->
                                        SleepingTitanManager.effect(
                                                w.getEntityStore().getStore(),
                                                "thud",
                                                new Vector3d(root.pos.x, k.groundY(), root.pos.z),
                                                0.7,
                                                k.scale,
                                                root.name,
                                                root.className,
                                                1,
                                                root));
        k.crush =
                () ->
                        k.shape.kind != TitanSpecies.SLOTH
                                && DebrisSettlementHandler.crush(w, k, root.name, root.className);
        k.clear =
                (x, z, r, low) ->
                        k.shape.kind != TitanSpecies.SLOTH
                                && DebrisSettlementHandler.clear(
                                        w, k, root.name, root.className, x, z, r, low);
        k.onFell =
                () ->
                        SafeExecutor.on(
                                w,
                                () -> {
                                    Vector3d at = new Vector3d(root.pos.x, k.groundY(), root.pos.z);
                                    Store<EntityStore> es = w.getEntityStore().getStore();
                                    SleepingTitanManager.effect(
                                            es,
                                            "crash",
                                            at,
                                            0.8,
                                            k.scale,
                                            root.name,
                                            root.className,
                                            1,
                                            root);
                                    DestructibleTerrain.footstep(
                                            w,
                                            root,
                                            null,
                                            new Vector3d(k.middle().x, at.y, k.middle().z),
                                            1.5);
                                    for (int i = 0; i < 14; i++) {
                                        double a = i * Math.PI / 7;
                                        SleepingTitanManager.dust(
                                                es,
                                                "crash",
                                                new Vector3d(
                                                        at.x + Math.cos(a) * 17 * k.scale,
                                                        at.y + 0.3,
                                                        at.z + Math.sin(a) * 17 * k.scale),
                                                0.8 * Math.sqrt(k.scale));
                                    }
                                });
        k.onGroundImpact =
                (drop, at) -> {
                    if (drop >= 8.0) SafeExecutor.on(w, () -> cliffImpact(w, root, k, drop, at));
                };
        k.onFootLanded = (l, run) -> SafeExecutor.on(w, () -> footfall(w, root, l, run));
        if (k instanceof MammothWalker mw) mw.land = new MammothLand(w, root, mw);
        if (k instanceof KrakenBody kr) kr.waters = new KrakenSeaAdapter(w, root, kr);
        if (k instanceof FlyingBody fl && fl.cones) {
            fl.crusts = cells -> SafeExecutor.on(w, () -> VolcanoCrust.lay(w, titan, cells));
            fl.uncrusts = () -> SafeExecutor.on(w, () -> VolcanoCrust.lift(w, titan));
        }
        if (k instanceof RedwoodWalker rw) rw.land = new RedwoodRoots.Live(w, root, rw);
        if (k instanceof FlyingBody fl && fl.rocks && fl.shape.kind == TitanSpecies.MOTH) {
            MothRock mr = new MothRock(w, root, fl.shape.seed, fl.scale);
            fl.paints = mr::paint;
            fl.unpaints = mr::unpaint;
        } else if (k instanceof FlyingBody fl && fl.rocks) {
            VultureRock vr = new VultureRock(w, root);
            fl.paints = vr::paint;
            fl.unpaints = vr::unpaint;
        }
        if (k instanceof RexWalker rx) rx.land = new RexLand(w, root, rx);
        if (k instanceof ArchWalker ar) ar.land = new ArchLand(w, root, ar);
        if (k instanceof BighornBody bh) bh.land = new BighornLand(w, root, bh);
        if (k instanceof ToadBody td) td.land = new ToadLand(w, root, td);
        if (k instanceof BearBody br) br.land = new BearLand(w, root, br);
        if (k instanceof LynxBody lx) lx.land = new LynxLand(w, root, lx);
        if (k instanceof MantisBody mt) mt.land = new MantisLand(w, root, mt);
        Map<String, KinematicRig.Bone> byShape = new HashMap<>();
        for (TitanShape.Part q : g.parts)
            if (bones.containsKey(pre + q.name)) byShape.put(q.name, bones.get(pre + q.name));
        return byShape;
    }

    private static void footfall(World w, TitanPart root, KinematicRig.Limb l, double run) {
        if (root.dying != null || root.walker == null || !l.alive()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        double s = root.walker.scale;
        if (root.walker.shape.kind == TitanSpecies.SLOTH) return;
        DestructibleTerrain.footstep(w, root, l, l.at, run);
        if (run >= 3.0) {
            TerrainImpactHandler.blow(w, root, new Vector3d(l.at), 13.5 * s, s);
            if (root.fight != null) root.fight.stompImpact(new Vector3d(l.at));
            SleepingTitanManager.effect(
                    es, "crash", new Vector3d(l.at), 0.95, s, root.name, root.className, 1, root);
            for (int i = 0; i < 12; i++) {
                double ang = i * (Math.PI / 6);
                SleepingTitanManager.dust(
                        es,
                        "settle",
                        new Vector3d(
                                l.at.x + Math.cos(ang) * 6.5 * s,
                                l.at.y + 0.6,
                                l.at.z + Math.sin(ang) * 6.5 * s),
                        1.5 * Math.sqrt(s));
            }
        }
        if (root.walker.hollow()) {
            SleepingTitanManager.effect(
                    es,
                    "claw",
                    new Vector3d(l.at),
                    0.15,
                    s,
                    root.name,
                    root.className,
                    1,
                    root,
                    root.walker.yaw(),
                    new double[] {l.half, l.toe, l.heel});
            return;
        }
        SleepingTitanManager.effect(
                es,
                run > 0.5 ? "sprint" : "step",
                new Vector3d(l.at),
                run > 0.5 ? 0.7 : 0.4,
                s,
                root.name,
                root.className,
                1,
                root,
                root.walker.yaw(),
                l.end != null
                        ? new double[] {l.half, l.toe, l.heel}
                        : new double[] {3.5 * s, 3.5 * s, -3.5 * s});
        List<TitanPart> own = new ArrayList<>();
        for (TitanPart p : parts)
            if (p.parent != null && p.state == State.ATTACHED && root(p) == root) own.add(p);
        for (int i = 0; i < Math.round(1 + s) && !own.isEmpty(); i++)
            SleepingTitanManager.dust(
                    es,
                    "trickle",
                    new Vector3d(own.get(rng.nextInt(own.size())).pos),
                    0.5 * Math.sqrt(s));
    }

    static void walkTick(Store<EntityStore> es, World w, TitanPart p, float dt) {
        if (p.dying != null) {
            if (p.fight != null) p.fight.stop();
            p.fight = null;
            p.following = null;
            if (!p.dying.lives() || p.walker == null) {
                p.walker = null;
                return;
            }
        }
        if (p.walkerHeld || swayRate != 0) return;
        for (TitanPart q : parts)
            if (q.state == State.SPAWNING
                    && root(q) == p
                    && (p.fight == null || !p.fight.carries(q))) return;
        TitanBody k = p.walker;
        if (!k.started) {
            k.root.pos.set(p.pos);
            k.root.rot.set(p.rot);
            p.localRot.identity();
        }
        boolean sees = k.head.alive();
        if (p.following != null && !sees) {
            p.following = null;
            k.halt();
            log("walk " + p.name + ": it cannot see any more and loses the player it followed");
        }
        if (p.following != null) {
            TransformComponent t =
                    p.following.isValid() && p.following.getStore() == es
                            ? es.getComponent(p.following, TransformComponent.getComponentType())
                            : null;
            if (t == null) {
                p.following = null;
                k.halt();
                log("walk " + p.name + ": the player it followed is gone, stopping");
            } else
                k.go(
                        t.getPosition().x,
                        t.getPosition().y,
                        t.getPosition().z,
                        k.follows(),
                        k.followSlack());
        }
        k.hasLook = false;
        if (TitanMind.on() && k.minded() && p.fight == null && p.dying == null)
            TitanCombatController.of(w, p);
        if (sees && (p.fight == null || !p.fight.lives()) && (p.following != null || !k.hasGoal)) {
            double best = 96 * Math.max(1, k.scale);
            for (PlayerRef r : w.getPlayerRefs()) {
                if (r.getTransform() == null) continue;
                Vector3d at = r.getTransform().getPosition();
                double d = at.distance(p.pos);
                if (d < best) {
                    best = d;
                    k.hasLook = true;
                    k.look.set(at.x, at.y + 1.6, at.z);
                }
            }
        }
        long at = System.nanoTime();
        k.ban =
                p.fight == null || p.fight.told()
                        ? null
                        : PlayerClaimTracker.ban(w, k.shape.kind, k.scale, p);
        if (p.fight != null) p.fight.tick(es, dt);
        at = PerformanceProfiler.lap("of that mind and fight", at);
        if (k.held) return;
        double up = k.climbs() * k.scale + 4, down = Math.max(up + 4, 64 * k.scale + 48);
        float effDt = (float) (dt * k.recoilDtFactor(dt));
        k.moves(effDt, land(w, k, up, down));
        PerformanceProfiler.lap("of that body", at);
        p.pos.set(k.root.pos);
        p.restRot.rotationY(-swayYaw).mul(k.root.rot);
        if (k.upright() && !p.stood)
            SafeExecutor.on(
                    w,
                    () -> {
                        if (p.walker == k)
                            for (KinematicRig.Limb l : k.limbs())
                                if (l.end != null && l.alive() && (!l.swinging || l.contact))
                                    DestructibleTerrain.footstep(w, p, l, l.at, 0);
                    });
        p.stood = k.upright();
        if (k instanceof BipedalWalker wk) FluidStreamJet.tick(es, w, p, wk, dt);
        if (p.bed != null) p.bed.stands(k);
        if (p.fight != null) p.fight.hold(es);
    }

    private static void cliffImpact(
            World w, TitanPart root, TitanBody k, double drop, Vector3d at) {
        if (root.state == State.FALLING || root.state == State.SETTLED) return;
        log(
                String.format(
                        "CLIFF-IMPACT %s: fell %.1f blocks, landed at %s",
                        root.name, drop, formatVector(at)));
        Store<EntityStore> es = w.getEntityStore().getStore();
        double power = KinematicRig.clamp(drop / 18.0, 0.5, 2.2);
        SleepingTitanManager.effect(
                es, "crash", at, power, k.scale, root.name, root.className, 1, root);
        DestructibleTerrain.footstep(w, root, null, new Vector3d(at.x, at.y, at.z), power * 2.0);
        TerrainImpactHandler.blow(
                w,
                root,
                new Vector3d(at),
                Math.min(14 * k.scale, (6 + drop * 0.25) * k.scale),
                k.scale);
        int ring = (int) Math.min(18, 8 + drop * 0.3);
        for (int i = 0; i < ring; i++) {
            double a = i * Math.PI * 2 / ring;
            SleepingTitanManager.dust(
                    es,
                    "crash",
                    new Vector3d(
                            at.x + Math.cos(a) * 14 * k.scale,
                            at.y + 0.4,
                            at.z + Math.sin(a) * 14 * k.scale),
                    0.7 * power * Math.sqrt(k.scale));
        }
        if (drop > 25.0) {
            List<TitanPart> limbs = new ArrayList<>();
            for (TitanPart c : root.children)
                if (c.state == State.ATTACHED
                        && !c.name.endsWith(".head")
                        && !c.name.endsWith(".neck")) limbs.add(c);
            if (!limbs.isEmpty()) {
                TitanPart victim =
                        limbs.stream()
                                .min(
                                        java.util.Comparator.comparingDouble(
                                                c -> c.pos.distanceSquared(at)))
                                .orElseThrow();
                TitanEngine.log(
                        String.format(
                                "CLIFF IMPACT %s: %.1f block drop cracked off %s",
                                root.name, drop, victim.name));
                DebrisPhysicsManager.cut(w, victim, true);
            }
        }
    }

    public static KinematicRig.Ground land(World w, double up, double down) {
        return land(w, null, up, down);
    }

    static KinematicRig.Ground land(World w, @Nullable TitanBody k, double up, double down) {
        java.util.Map<Long, Integer> mouths = TunnelNetwork.mouths(w);
        return (x, z, near) -> {
            double top =
                    walkableGroundTop(
                            w,
                            k,
                            (int) Math.floor(x),
                            (int) Math.floor(z),
                            near,
                            (int) Math.ceil(near + up),
                            (int) Math.floor(near - down));
            return TunnelNetwork.over(mouths, top, x, z, near, up, down);
        };
    }

    static double walkableGroundTop(
            World w, @Nullable TitanBody k, int x, int z, double near, int from, int to) {
        BlockSection in = null;
        boolean skipTallStructures = k != null && k.started && k.structureCrusher();
        int baseFloorY = (int) Math.floor(near);
        for (int y = from; y >= to; y--) {
            if (in == null || (y & 31) == 31) {
                Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                in =
                        sec == null || !sec.isValid()
                                ? null
                                : sec.getStore().getComponent(sec, BlockSection.getComponentType());
                if (in == null) return Double.NaN;
            }
            if (DestructibleTerrain.isPending(w, x, y, z)) continue;
            int id = in.get(x, y, z);
            if (!isSolid(id)) continue;
            String n = blockName(id);
            if (n.startsWith("Wood_") || n.startsWith("Plant_")) continue;
            if (k != null
                    && k.started
                    && k.structureCrusher()
                    && (n.startsWith("Rock_Ice") || n.startsWith("Ice_"))
                    && k.rock != null
                    && (k.rock.wet(x, y - 1, z) || k.rock.wet(x, y - 2, z))
                    && ((y + 1) > k.groundY() + 0.35
                            || DestructibleTerrain.hasRecentIceBreakNear(w, x, z, 22.0))) {
                continue;
            }
            if (skipTallStructures
                    && (y + 1) > near + 2.25
                    && DestructibleTerrain.isStandingStructureWall(id, y, baseFloorY)) {
                continue;
            }
            return y + 1;
        }
        return Double.NaN;
    }

    public static double groundTop(World w, int x, int z, int from, int to) {
        BlockSection in = null;
        for (int y = from; y >= to; y--) {
            if (in == null || (y & 31) == 31) {
                Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                in =
                        sec == null || !sec.isValid()
                                ? null
                                : sec.getStore().getComponent(sec, BlockSection.getComponentType());
                if (in == null) return Double.NaN;
            }
            int id = in.get(x, y, z);
            if (!isSolid(id)) continue;
            String n = blockName(id);
            if (n.startsWith("Wood_") || n.startsWith("Plant_")) continue;
            return y + 1;
        }
        return Double.NaN;
    }

    @Nullable
    public static TitanPart findRoot(String name, Consumer<String> reply) {
        TitanPart p = findPart(name);
        if (p == null)
            for (TitanPart q : parts)
                if (q.parent == null
                        && q.name.toLowerCase(java.util.Locale.ROOT)
                                .startsWith(name.toLowerCase(java.util.Locale.ROOT) + ".")) {
                    p = q;
                    break;
                }
        if (p == null) {
            reply.accept("no such Titan; /titan info lists them");
            return null;
        }
        if (p.parent != null) {
            reply.accept(p.name + " is a limb; its root is " + root(p).name);
            return null;
        }
        return p;
    }

    @Nullable
    public static TitanPart fighter(String name, Consumer<String> reply) {
        TitanPart p = thinker(name, reply);
        if (p != null && !p.walker.fights()) {
            reply.accept(
                    "a "
                            + p.walker.shape.kind.title()
                            + " cannot fight yet; it lives, walks and follows");
            return null;
        }
        return p;
    }

    public static void cue(String name, String what, Vector3d by, Consumer<String> reply) {
        TitanPart p = findRoot(name, reply);
        if (p == null) return;
        if (p.waking != null || p.walker == null || p.dying != null || p.state != State.HOVER) {
            reply.accept(p.name + " cannot do that now");
            return;
        }
        if (p.walker.cues().isEmpty()) {
            reply.accept(
                    "a "
                            + p.walker.shape.kind.title()
                            + " does nothing on cue but walk, follow, stop and attack");
            return;
        }
        if (p.walkerHeld || swayRate != 0) {
            swayRate = 0;
            p.walkerHeld = false;
            p.walker.started = false;
        }
        p.following = null;
        if (!p.walker.started) {
            reply.accept(p.name + " is not up yet, try again");
            return;
        }
        boolean minds = TitanMind.on() && p.walker.minded();
        if (what.equals("live")) {
            if (minds) TitanCombatController.of(p.grid.getWorld(), p).free(true);
            reply.accept(p.name + " does as it likes again");
            return;
        }
        if (minds) TitanCombatController.of(p.grid.getWorld(), p).cued(p.walker.cueHolds());
        String said = p.walker.cue(what, by);
        String msg = said == null ? "it can: " + p.walker.cues() + ", live" : p.name + " " + said;
        log("cmd do " + what + ": " + msg);
        reply.accept(msg);
    }

    @Nullable
    public static TitanPart thinker(String name, Consumer<String> reply) {
        TitanPart p = findRoot(name, reply);
        if (p == null) return null;
        if (p.waking != null || p.walker == null || p.dying != null || p.state != State.HOVER) {
            reply.accept(
                    p.name
                            + (p.waking != null
                                    ? " is still getting up"
                                    : p.dying != null
                                            ? " is dead"
                                            : " cannot fight (only a whole golem can)"));
            return null;
        }
        if (!p.walker.minded()) {
            reply.accept(
                    "a "
                            + p.walker.shape.kind.title()
                            + " has no mind and no attacks yet; it walks, follows and stops");
            return null;
        }
        if (p.walkerHeld || swayRate != 0) {
            swayRate = 0;
            p.walkerHeld = false;
            p.walker.started = false;
        }
        return p;
    }

    public static void walkCmd(
            String name,
            double x,
            double z,
            @Nullable Ref<EntityStore> player,
            Consumer<String> reply) {
        walkCmd(name, x, Double.NaN, z, player, reply);
    }

    public static void walkCmd(
            String name,
            double x,
            double y,
            double z,
            @Nullable Ref<EntityStore> player,
            Consumer<String> reply) {
        TitanPart p = findRoot(name, reply);
        if (p == null) return;
        if (p.waking != null) {
            reply.accept(p.name + " is still getting up");
            return;
        }
        if (p.walker == null || p.dying != null || p.state != State.HOVER) {
            reply.accept(
                    p.name
                            + (p.walker == null
                                    ? " cannot walk (only a whole golem can)"
                                    : " is dead"));
            return;
        }
        if (p.walkerHeld || swayRate != 0) {
            swayRate = 0;
            p.walkerHeld = false;
            p.walker.started = false;
        }
        p.following = player;
        p.walker.ban = null;
        if (TitanMind.on() && p.walker.minded())
            TitanCombatController.of(p.grid.getWorld(), p)
                    .orders(player == null && !Double.isNaN(x));
        String msg;
        if (player != null)
            msg = p.name + " follows you and stops " + p.walker.follows() + " blocks away";
        else if (Double.isNaN(x)) {
            p.walker.stops();
            msg = p.name + " stops";
        } else {
            p.walker.go(x, Double.isNaN(y) ? p.walker.usual(p.pos.y) : y, z, 0, 0);
            msg =
                    String.format(
                            "%s walks to %.0f, %.0f (%.0f blocks)",
                            p.name, x, z, Math.hypot(x - p.pos.x, z - p.pos.z));
        }
        log("cmd " + msg);
        reply.accept(msg);
    }

    static void write(Store<EntityStore> store, TitanPart p) {
        Ref<EntityStore> e = p.entity;
        if (e == null || !e.isValid()) return;
        TransformComponent t = store.getComponent(e, TransformComponent.getComponentType());
        if (t == null) return;
        t.setPosition(new Vector3d(p.pos));
        t.setRotation(toRotation3f(p.rot));
    }

    public static void pose(
            String part, float pitch, float yaw, float roll, Consumer<String> reply) {
        TitanPart p = findPart(part);
        if (p == null) {
            reply.accept("no such part; /titan info lists them");
            return;
        }
        if (p.state != State.ATTACHED && p.state != State.HOVER) {
            reply.accept(
                    p.name + " is " + p.state + "; only a standing Titan's joints can be posed");
            return;
        }
        if (root(p).waking != null) {
            reply.accept(p.name + " is getting up; pose it afterwards");
            return;
        }
        if (root(p).walker != null) root(p).walkerHeld = true;
        p.localRot.rotationYXZ(Math.toRadians(yaw), Math.toRadians(pitch), Math.toRadians(roll));
        String msg =
                String.format(
                                "pose %s: pitch %.1f yaw %.1f roll %.1f (%s)",
                                p.name,
                                pitch,
                                yaw,
                                roll,
                                p.parent == null ? "root" : "joint on " + p.parent.name)
                        + (root(p).walkerHeld
                                ? "; its own movement is off until /titan walk, follow or stop"
                                : "");
        log(msg);
        reply.accept(msg);
    }

    static void kill(TitanPart root, String why) {
        World w = world;
        if (w == null) return;
        if (root.fight != null) root.fight.stop();
        root.dying = DebrisPhysicsManager.die(w, root);
        if (!TitanFounderPlanner.takes(w, root, root.dying))
            SafeExecutor.on(w, () -> ActiveTitanStore.died(w, root));
        for (TitanPart p : parts)
            if (root(p) == root && !p.heart.isEmpty()) {
                root.dying.owe(TitanHealthConfig.heart(root.className), root.killer);
                break;
            }
        log("DEATH: " + root.name + " (" + why + ")");
        for (TitanPart p : parts)
            if (root(p) == root && !p.heart.isEmpty()) {
                p.pool = 0;
                SafeExecutor.on(w, () -> shatter(w.getEntityStore().getStore(), p, root.killer));
            }
    }

    public static void killCmd(String name, Consumer<String> reply) {
        TitanPart p = findRoot(name, reply);
        if (p == null) return;
        if (p.dying != null || p.state != State.HOVER) {
            reply.accept(
                    p.name + " is " + (p.dying != null ? "already dead" : String.valueOf(p.state)));
            return;
        }
        kill(p, "/titan kill");
        reply.accept(p.name + " dies");
    }

    public static void dropBall(World w, TitanPart p) {
        if (p.parent != null) p.parent.marked = true;
        for (Vector3i c : p.ball) {
            Ref<ChunkStore> sec = p.grid == null ? null : p.sectionAt(c.x, c.y, c.z);
            if (sec != null && p.blockAt(c.x, c.y, c.z) != 0)
                BlockOperations.setBlock(p.grid, sec, c.x, c.y, c.z, 0, BlockType.EMPTY, 0, 0, 0);
        }
    }

    public static DebrisPhysicsManager sever(TitanPart p, String why) {
        World w = world;
        DebrisPhysicsManager f = DebrisPhysicsManager.cut(w, p, !p.neck.isEmpty());
        if (!p.ball.isEmpty()) SafeExecutor.on(w, () -> dropBall(w, p));
        var by =
                p.striker == null || !p.striker.isValid()
                        ? null
                        : p.striker
                                .getStore()
                                .getComponent(p.striker, PlayerRef.getComponentType());
        log(
                String.format(
                        "SEVER: %s detached from %s (carried %s of %s: %s%s) at %s, blocks=%d",
                        p.name,
                        p.parent == null ? "nothing, it is the root" : p.parent.name,
                        p.carries < 0 ? "?" : p.carries,
                        p.born < 0 ? "?" : p.born,
                        why,
                        by == null ? "" : ", last struck by " + by.getUsername(),
                        formatVector(p.pos),
                        countBlocks(p)));
        return f;
    }

    public static void removePart(TitanPart p) {
        if (p.sole != null) {
            p.sole.report();
            p.sole = null;
        }
        Ref<EntityStore> e = p.entity;
        Ref<ChunkStore> gr = p.gridRef;
        String gid = p.gridId();
        World pw = p.ownerWorld != null ? p.ownerWorld : world;
        Vector3d pos = new Vector3d(p.pos);
        p.entity = null;
        p.sections.clear();
        if ((e == null || !e.isValid()) && (gr == null || !gr.isValid())) {
            log(
                    "COULD NOT REMOVE "
                            + p.name
                            + ": neither its entity nor its grid is valid (not loaded?), networkId "
                            + gid);
        } else {
            boolean dup = false;
            for (Removal ex : removals) {
                if ((e != null && e.equals(ex.e())) || (gr != null && gr.equals(ex.gr()))) {
                    dup = true;
                    break;
                }
            }
            if (!dup) removals.add(new Removal(pw, pos, p.name, e, gr, gid));
        }
        p.grid = null;
        p.gridRef = null;
        if (p.role != PartRole.TITAN_CORE && p.state == State.SETTLED) {
            parts.remove(p);
            if (p.parent != null) p.parent.children.remove(p);
        }
        drainRemovals();
    }

    private record Removal(
            @Nullable World world,
            Vector3d pos,
            String name,
            @Nullable Ref<EntityStore> e,
            @Nullable Ref<ChunkStore> gr,
            String gid) {}

    private static final java.util.ArrayDeque<Removal> removals = new java.util.ArrayDeque<>();
    private static long lastRemoval;
    private static final long REMOVAL_GAP_NS = 165_000_000L;

    static void drainRemovals() {
        long now = System.nanoTime();
        if (removals.isEmpty() || now - lastRemoval < REMOVAL_GAP_NS) return;
        Removal r = removals.peek();
        if (r.e() != null && r.e().isValid()) {
            if (!r.e().getStore().isInThread()) return;
        } else if (r.gr() != null && r.gr().isValid() && !r.gr().getStore().isInThread()) return;
        removals.remove();
        lastRemoval = now;
        if (r.e() != null && r.e().isValid())
            r.e().getStore().removeEntity(r.e(), RemoveReason.REMOVE);
        else if (r.gr() != null && r.gr().isValid())
            r.gr().getStore().removeEntity(r.gr(), RemoveReason.REMOVE);
        ChunkGridBudget.recordRecentRemoval(r.world(), r.pos());
        log(
                "removed "
                        + r.name()
                        + " entity="
                        + r.e()
                        + " grid="
                        + r.gr()
                        + " (networkId "
                        + r.gid()
                        + ")"
                        + (removals.isEmpty() ? "" : ", " + removals.size() + " more waiting"));
    }

    static int removalCount() {
        return removals.size();
    }

    static int removalCountFor(@Nullable World w, @Nullable ChunkGridBudget.Viewer v) {
        if (v == null && w == null) return removals.size();
        int n = 0;
        for (Removal r : removals) {
            if (w != null && r.world() != null && r.world() != w) continue;
            if (v == null || v.covers(r.pos().x, r.pos().z, 32.0)) n++;
        }
        return n;
    }

    static boolean removing() {
        return !removals.isEmpty();
    }

    public static void clear(Consumer<String> reply) {
        int n = 0;
        for (int i = parts.size() - 1; i >= 0; i--) {
            TitanPart p = parts.get(i);
            if (p.entity != null || p.gridRef != null) {
                removePart(p);
                n++;
            }
        }
        parts.clear();
        asked.clear();
        DebrisPhysicsManager.clear();
        DestructibleTerrain.clearAll();
        TitanCombatController.clear();
        InteriorRoomManager.clear();
        if (world != null) {
            TitanBossBar.clear(world);
            GlacierIce.clear(world);
            RedwoodRoots.clear(world);
            VolcanoCrust.clear(world);
            ProjectileManager.clear();
            FluidStreamJet.clear(world);
            Store<EntityStore> es = world.getEntityStore().getStore();
            if (es.isInThread()) {
                BlockEntityPool.clear(world, es);
                java.util.Set<Ref<EntityStore>> queuedEntities = new java.util.HashSet<>();
                for (Removal rm : removals) if (rm.e() != null) queuedEntities.add(rm.e());
                java.util.Set<Ref<EntityStore>> swept = new java.util.HashSet<>();
                List<Vector3d> centers = new ArrayList<>();
                centers.add(new Vector3d(-760, 121, 115));
                centers.add(new Vector3d(1188, 114, -1475));
                for (PlayerRef pr : world.getPlayerRefs()) {
                    if (pr.getTransform() != null)
                        centers.add(new Vector3d(pr.getTransform().getPosition()));
                }
                for (Vector3d c : centers) {
                    for (Ref<EntityStore> e :
                            new ArrayList<>(
                                    com.hypixel.hytale.server.core.util.TargetUtil
                                            .getAllEntitiesInSphere(c, 240, es))) {
                        if (e == null || !e.isValid() || !swept.add(e)) continue;
                        if (es.getComponent(e, PlayerRef.getComponentType()) != null) continue;
                        if (es.getComponent(e, ItemComponent.getComponentType()) != null) {
                            es.removeEntity(e, RemoveReason.REMOVE);
                        } else if (es.getComponent(e, ChunkGridAttachment.getComponentType())
                                        != null
                                && !queuedEntities.contains(e)) {
                            removals.add(
                                    new Removal(
                                            world,
                                            new Vector3d(),
                                            "orphan_grid",
                                            e,
                                            null,
                                            "orphan"));
                        }
                    }
                }
                drainRemovals();
            }
        }
        jobs.clear();
        meters.clear();
        SleepingTitanManager.stopAll();
        ActiveTitanStore.clear();
        TerrainImpactHandler.clear();
        TitanCollision.clear();
        swayRate = 0;
        swayYaw = 0;
        reply.accept("cleared " + n + " part(s)");
    }

    public static void setClass(String cls, Consumer<String> reply) {
        if (!TitanHealthConfig.setClass(cls)) {
            reply.accept("unknown class " + cls + "; use " + TitanHealthConfig.classes.keySet());
            return;
        }
        int
                core =
                        BlockType.getAssetMap()
                                .getIndex(
                                        TitanHealthConfig.size(TitanHealthConfig.className)
                                                .block()),
                voidCore = BlockType.getAssetMap().getIndex("Rock_Crystal_Void_Block"),
                swapped = 0;
        for (TitanPart p : parts) {
            p.className = TitanHealthConfig.className;
            int targetCore = p.corrupted && voidCore > 0 ? voidCore : core;
            if (targetCore > 0) swapped += swapCore(p, targetCore);
            if (!p.heart.isEmpty() && p.pool > 0) {
                if (p.pool < 1 && p.entity != null && p.entity.isValid())
                    showHeart(
                            p,
                            p.entity
                                    .getStore()
                                    .getResource(TimeResource.getResourceType())
                                    .getNow());
                reply.accept(p.name + ": heart " + heartLine(p));
            }
        }
        String msg =
                "class "
                        + TitanHealthConfig.className
                        + " x"
                        + TitanHealthConfig.multiplier()
                        + " on "
                        + parts.size()
                        + " existing parts, "
                        + swapped
                        + " core blocks changed (new Golems take the class of their size unless"
                        + " --class says otherwise)";
        log(msg);
        reply.accept(msg);
    }

    private static int swapCore(TitanPart p, int id) {
        if (p.grid == null) return 0;
        java.util.Set<Integer> cores = new java.util.HashSet<>();
        for (TitanHealthConfig.Size s : TitanHealthConfig.sizes.values())
            cores.add(BlockType.getAssetMap().getIndex(s.block()));
        cores.remove(id);
        for (Cell c : p.blocks) {
            String n = blockName(p.blockAt(c.x(), c.y(), c.z()));
            if (!n.startsWith("Rock_Crystal_")) continue;
            String to =
                    UndergroundChamber.crystal(p.className, n.substring(n.lastIndexOf('_') + 1));
            int nid = n.equals(to) ? 0 : BlockType.getAssetMap().getIndex(to);
            if (nid > 0)
                BlockOperations.setBlock(
                        p.grid,
                        p.sectionAt(c.x(), c.y(), c.z()),
                        c.x(),
                        c.y(),
                        c.z(),
                        nid,
                        BlockType.getAssetMap().getAsset(nid),
                        c.rot(),
                        0,
                        4);
        }
        int n = 0;
        for (Cell c : p.blocks) {
            if (!cores.contains(p.blockAt(c.x(), c.y(), c.z()))) continue;
            Ref<ChunkStore> sec = p.sectionAt(c.x(), c.y(), c.z());
            BlockHealthSection h =
                    sec.getStore().getComponent(sec, BlockHealthSection.getComponentType());
            float left = h == null ? 1 : h.getHealth(c.x(), c.y(), c.z());
            if (!BlockOperations.setBlock(
                    p.grid,
                    sec,
                    c.x(),
                    c.y(),
                    c.z(),
                    id,
                    BlockType.getAssetMap().getAsset(id),
                    0,
                    0,
                    4)) continue;
            n++;
            float now = h == null ? 1 : h.getHealth(c.x(), c.y(), c.z());
            if (now > left)
                h.damage(
                        c.x(),
                        c.y(),
                        c.z(),
                        now - left,
                        p.entity == null
                                ? Instant.now()
                                : p.entity
                                        .getStore()
                                        .getResource(TimeResource.getResourceType())
                                        .getNow());
        }
        return n;
    }

    public static void info(Consumer<String> reply) {
        SleepingTitanManager.info(reply);
        ActiveTitanStore.info(reply);
        if (parts.isEmpty()) {
            reply.accept("no titan; /titan golem, /titan testlimb or /titan lift");
            return;
        }
        reply.accept(
                "default class "
                        + TitanHealthConfig.className
                        + ", sway "
                        + String.format("%.2f", Math.toDegrees(swayRate))
                        + " deg/tick");
        for (TitanPart p : parts) {
            String st =
                    switch (p.state) {
                        case ATTACHED ->
                                "attached to "
                                        + p.parent.name
                                        + (p.parent.state == State.FALLING
                                                ? " (falling with it)"
                                                : "");
                        case HOVER ->
                                p.dying != null
                                        ? "dying"
                                        : p.waking != null
                                                ? "waking up"
                                                : p.walker == null
                                                        ? "hovering (root)"
                                                        : "root, "
                                                                + (p.walkerHeld
                                                                        ? "held in its pose"
                                                                        : p.walker.status()
                                                                                + (p.fight == null
                                                                                        ? ""
                                                                                        : ", "
                                                                                                + p
                                                                                                        .fight
                                                                                                        .status()));
                        case FALLING -> {
                            DebrisPhysicsManager f = DebrisPhysicsManager.of(p);
                            yield f == null ? "falling" : f.status(p);
                        }
                        case SETTLED -> "settled: " + p.settledInfo;
                        default -> "spawning";
                    };
            Vector3d eu = p.rot.getEulerAnglesYXZ(new Vector3d());
            boolean live = p.state != State.SETTLED;
            String s =
                    String.format(
                            "%s: %s | gridId=%s class=%s blocks=%d/%d neck=%d/%d pos=%s rot(deg)"
                                    + " yaw=%.1f pitch=%.1f roll=%.1f",
                            p.name,
                            st,
                            p.gridId(),
                            p.className,
                            live ? countBlocks(p) : 0,
                            p.blocks.size(),
                            live ? neckLeft(p) : 0,
                            p.neck.size(),
                            formatVector(p.pos),
                            Math.toDegrees(eu.y),
                            Math.toDegrees(eu.x),
                            Math.toDegrees(eu.z));
            log("info " + s);
            reply.accept(s);
            String ore = live ? OreDistribution.left(p) : "";
            if (!ore.isEmpty()) {
                log("info " + p.name + " ore left: " + ore);
                reply.accept("  ore left: " + ore);
            }
        }
    }

    public static TitanPart root(TitanPart p) {
        while (p.parent != null) p = p.parent;
        return p;
    }

    private TitanEngine() {}
}
