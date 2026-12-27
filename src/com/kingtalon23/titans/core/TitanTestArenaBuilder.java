package com.kingtalon23.titans.core;

import static com.kingtalon23.titans.core.TitanEngine.*;
import static com.kingtalon23.titans.core.TitanPart.*;
import static com.kingtalon23.titans.core.TitanPartDamageHandler.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSettlementHandler;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.physics.JoltPhysicsWorld;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.StoneTerrainAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nonnull;

public final class TitanTestArenaBuilder {
    public static void testBeam(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            boolean stone,
            int height,
            Consumer<String> reply) {
        testBeam(w, es, player, stone, height, 0.23, reply);
    }

    public static void testBeam(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            boolean stone,
            int height,
            double tiltRad,
            Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        String type = stone ? "Rock_Stone" : "Wood_Beech_Trunk_Full";
        int id = BlockType.getAssetMap().getIndex(type);
        if (id <= 0) {
            reply.accept("Missing material " + type);
            return;
        }
        var blocks = new ArrayList<Cell>();
        for (int x = 0; x < 9; x++)
            for (int y = 0; y < 2; y++)
                for (int z = 0; z < 2; z++) blocks.add(new Cell(x, y, z, id));
        String label = "testbeam" + ticks;
        var pos = new Vector3d(transform.getPosition()).add(0, 1 + height, 2);
        createPart(
                w,
                es,
                label,
                blocks,
                null,
                null,
                new Vector3d(4.5, 1, 1),
                List.of(),
                "elite",
                pos,
                new Quaterniond().rotateZ(tiltRad),
                null,
                null,
                reply,
                p -> {
                    DebrisPhysicsManager.felled(w, p, null);
                    log(
                            "BEAM RELEASE "
                                    + label
                                    + " material="
                                    + type
                                    + " blocks=36 tilt="
                                    + Math.round(Math.toDegrees(tiltRad))
                                    + " center="
                                    + formatVector(pos));
                });
    }

    public static void testIce(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        int ice = BlockType.getAssetMap().getIndex("Rock_Ice_Permafrost");
        if (ice <= 0) ice = BlockType.getAssetMap().getIndex("Rock_Ice");
        if (ice <= 0) {
            reply.accept("Missing ice block");
            return;
        }
        int cx = (int) Math.floor(transform.getPosition().x),
                cz = (int) Math.floor(transform.getPosition().z);
        StoneTerrainAdapter probe = new StoneTerrainAdapter(w);
        int wy = 114;
        for (int y = 122; y >= 95; y--)
            if (probe.wet(cx, y, cz)) {
                wy = y;
                break;
            }
        for (int x = cx - 24; x <= cx + 24; x++)
            for (int z = cz - 12; z <= cz + 12; z++) {
                for (int y = wy + 1; y <= wy + 8; y++)
                    BlockReleaseQueue.set(w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                BlockReleaseQueue.set(w, x, wy, z, -1, ice, 0, 0, BlockReleaseQueue.SILENT);
                if (x <= cx)
                    BlockReleaseQueue.set(w, x, wy - 1, z, -1, ice, 0, 0, BlockReleaseQueue.SILENT);
            }
        log(
                "ICE SHEET READY center="
                        + cx
                        + ","
                        + wy
                        + ","
                        + cz
                        + " size=49x25 wetBelow="
                        + probe.wet(cx + 8, wy - 1, cz)
                        + " west=2-layer east=1-layer material="
                        + blockName(ice));
        reply.accept("Ice sheet 49x25 built at " + cx + "," + wy + "," + cz);
    }

    public static void testArcticBay(World w, boolean placeIceSheet, Consumer<String> reply) {
        int iceId = BlockType.getAssetMap().getIndex("Rock_Ice");
        int snowId = BlockType.getAssetMap().getIndex("Soil_Snow");
        int gravelId = BlockType.getAssetMap().getIndex("Soil_Gravel");
        Fluid waterFluid = Fluid.getAssetMap().getAsset("Water_Source");
        if (waterFluid == null) {
            for (int i = 1; i < 64; i++) {
                Fluid cand = Fluid.getAssetMap().getAsset(i);
                if (cand != null && cand.getId() != null && cand.getId().contains("Water")) {
                    waterFluid = cand;
                    break;
                }
            }
        }
        if (iceId <= 0 || snowId <= 0 || gravelId <= 0 || waterFluid == null) {
            reply.accept("Missing Arctic bay block/fluid assets");
            return;
        }
        int fid = Fluid.getAssetMap().getIndex(waterFluid.getId());
        byte maxLvl = (byte) waterFluid.getMaxFluidLevel();
        final int gx = 1188;
        if (placeIceSheet) {
            int placed = 0;
            for (int z = -1506; z <= -1408; z++) {
                for (int x = gx - 92; x <= gx + 92; x++) {
                    Ref<ChunkStore> sec =
                            w.getChunkStore().getChunkSectionReferenceAtBlock(x, 113, z);
                    FluidSection fs =
                            sec == null || !sec.isValid()
                                    ? null
                                    : sec.getStore()
                                            .getComponent(sec, FluidSection.getComponentType());
                    if (fs != null && fs.getFluidId(x, 113, z) > 0) {
                        BlockReleaseQueue.set(
                                w, x, 114, z, -1, iceId, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, x, 114, z);
                        placed++;
                    }
                }
            }
            log("ARCTIC BAY ICE READY blocks=" + placed);
            reply.accept("Arctic bay ice placed: " + placed);
            return;
        }
        int fluidCells = 0, fluidPresent = 0, snowCells = 0;
        for (int z = -1590; z <= -1406; z++) {
            for (int x = gx - 98; x <= gx + 98; x++) {
                double dx = x - gx;
                double bayCurve = 0.0028 * dx * dx;
                double shoreEdgeZ =
                        -1501.0
                                + bayCurve
                                + 1.8 * Math.sin(dx * 0.085)
                                + 1.1 * Math.cos(dx * 0.16 + 0.6);
                double maxBayWidth = 76.0 + 5.5 * Math.sin(z * 0.07) + 3.2 * Math.cos(z * 0.13);
                boolean inSnowBank = z <= shoreEdgeZ || Math.abs(dx) > maxBayWidth;
                double topD = groundTop(w, x, z, 196, 100);
                int topY = Double.isNaN(topD) ? 109 : (int) Math.floor(topD) - 1;
                if (inSnowBank) {
                    double distInland =
                            z <= shoreEdgeZ ? (shoreEdgeZ - z) : (Math.abs(dx) - maxBayWidth);
                    boolean gentleApproach =
                            Math.abs(dx) <= 60.0 && z <= shoreEdgeZ && distInland <= 44.0;
                    boolean treeBuffer = Math.abs(dx) <= 88.0 && distInland <= 72.0;
                    if (gentleApproach || topY <= 116) {
                        int targetY =
                                distInland < 26.0
                                        ? 114
                                        : (distInland < 34.0
                                                ? 115
                                                : Math.min(Math.max(115, topY), 117));
                        for (int y = targetY + 1; y <= Math.max(196, topY + 6); y++) {
                            BlockReleaseQueue.set(
                                    w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                            clearFluidAt(w, x, y, z);
                            JoltPhysicsWorld.markDirty(w, x, y, z);
                        }
                        for (int y = 109; y <= targetY; y++) {
                            clearFluidAt(w, x, y, z);
                            BlockReleaseQueue.set(
                                    w, x, y, z, -1, snowId, 0, 0, BlockReleaseQueue.SILENT);
                            JoltPhysicsWorld.markDirty(w, x, y, z);
                            snowCells++;
                        }
                    } else {
                        int hillsideTop = 114;
                        for (int y = 114; y <= Math.max(196, topY + 6); y++) {
                            Ref<ChunkStore> sec =
                                    w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                            BlockSection bs =
                                    sec == null || !sec.isValid()
                                            ? null
                                            : sec.getStore()
                                                    .getComponent(
                                                            sec, BlockSection.getComponentType());
                            if (bs == null) continue;
                            int bid = bs.get(x, y, z);
                            if (bid <= 0) continue;
                            String bn = blockName(bid);
                            boolean isTerrain =
                                    (bn.startsWith("Rock_") || bn.startsWith("Soil_"))
                                            && !bn.contains("Ice")
                                            && !bn.contains("Crystal")
                                            && !bn.contains("Brick")
                                            && !bn.contains("Cobble")
                                            && !bn.contains("Leaves")
                                            && !bn.contains("Branch")
                                            && y <= hillsideTop + 6;
                            if (isTerrain) {
                                hillsideTop = y;
                            } else if (treeBuffer) {
                                BlockReleaseQueue.set(
                                        w, x, y, z, bid, 0, 0, 0, BlockReleaseQueue.SILENT);
                                JoltPhysicsWorld.markDirty(w, x, y, z);
                            }
                        }
                        int capSnowY = Math.min(Math.max(topY, hillsideTop), 140);
                        for (int y = 113; y <= capSnowY; y++) {
                            Ref<ChunkStore> sec =
                                    w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                            BlockSection bs =
                                    sec == null || !sec.isValid()
                                            ? null
                                            : sec.getStore()
                                                    .getComponent(
                                                            sec, BlockSection.getComponentType());
                            if (bs == null) continue;
                            int bid = bs.get(x, y, z);
                            if (bid <= 0) {
                                if (y <= hillsideTop) {
                                    BlockReleaseQueue.set(
                                            w, x, y, z, 0, snowId, 0, 0, BlockReleaseQueue.SILENT);
                                    JoltPhysicsWorld.markDirty(w, x, y, z);
                                    snowCells++;
                                }
                                continue;
                            }
                            String bn = blockName(bid);
                            if (bn.contains("Dirt")
                                    || bn.contains("Gravel")
                                    || bn.contains("Shale")
                                    || bn.contains("Mud")
                                    || bn.contains("Stone")
                                    || bn.contains("Rock")
                                    || bn.contains("Brick")
                                    || bn.contains("Cobble")) {
                                BlockReleaseQueue.set(
                                        w, x, y, z, bid, snowId, 0, 0, BlockReleaseQueue.SILENT);
                                snowCells++;
                            }
                        }
                    }
                } else {
                    double distOffshore = z - shoreEdgeZ;
                    int targetBed = distOffshore < 2.0 ? 108 : distOffshore < 5.0 ? 105 : 103;
                    for (int y = targetBed + 1; y <= Math.max(196, topY + 6); y++) {
                        BlockReleaseQueue.set(w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                        if (y >= 114) clearFluidAt(w, x, y, z);
                        JoltPhysicsWorld.markDirty(w, x, y, z);
                    }
                    BlockReleaseQueue.set(
                            w, x, targetBed - 1, z, -1, gravelId, 0, 0, BlockReleaseQueue.SILENT);
                    BlockReleaseQueue.set(
                            w, x, targetBed, z, -1, gravelId, 0, 0, BlockReleaseQueue.SILENT);
                    clearFluidAt(w, x, targetBed, z);
                    JoltPhysicsWorld.markDirty(w, x, targetBed, z);
                    for (int y = targetBed + 1; y <= 113; y++) {
                        Ref<ChunkStore> sec =
                                w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                        if (sec != null && sec.isValid()) {
                            FluidSection fs =
                                    sec.getStore()
                                            .getComponent(sec, FluidSection.getComponentType());
                            if (fs != null) {
                                if (fs.getFluidId(x, y, z) == fid)
                                    fs.setFluid(x, y, z, 0, (byte) 0);
                                if (fs.setFluid(x, y, z, fid, maxLvl)) fluidCells++;
                                if (fs.getFluidId(x, y, z) == fid) fluidPresent++;
                                ChunkSection cs =
                                        sec.getStore()
                                                .getComponent(sec, ChunkSection.getComponentType());
                                BlockSection bs =
                                        sec.getStore()
                                                .getComponent(sec, BlockSection.getComponentType());
                                if (cs != null && bs != null)
                                    BlockOperations.updateBlockArea(
                                            w.getChunkStore(), cs, bs, x, y, z);
                            }
                        }
                    }
                }
            }
        }
        java.util.Set<Long> skyAll = new java.util.HashSet<>(),
                skyAnchored = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> skyBfs = new java.util.ArrayDeque<>();
        for (int z = -1576; z <= -1485; z++) {
            for (int x = gx - 102; x <= gx + 102; x++) {
                for (int y = 134; y <= 212; y++) {
                    Ref<ChunkStore> sec =
                            w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                    BlockSection bs =
                            sec == null || !sec.isValid()
                                    ? null
                                    : sec.getStore()
                                            .getComponent(sec, BlockSection.getComponentType());
                    if (bs == null || bs.get(x, y, z) <= 0) continue;
                    long k = TitanShape.key(x, y, z);
                    skyAll.add(k);
                    if (y == 134 && skyAnchored.add(k)) skyBfs.add(new int[] {x, y, z});
                }
            }
        }
        int[][] dirs6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!skyBfs.isEmpty()) {
            int[] cur = skyBfs.poll();
            for (int[] d : dirs6) {
                int nx = cur[0] + d[0], ny = cur[1] + d[1], nz = cur[2] + d[2];
                long nk = TitanShape.key(nx, ny, nz);
                if (skyAll.contains(nk) && skyAnchored.add(nk)) skyBfs.add(new int[] {nx, ny, nz});
            }
        }
        int skyOrphans = 0;
        for (long k : skyAll) {
            if (!skyAnchored.contains(k)) {
                int ox = TitanShape.kx(k), oy = TitanShape.ky(k), oz = TitanShape.kz(k);
                BlockReleaseQueue.set(w, ox, oy, oz, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                JoltPhysicsWorld.markDirty(w, ox, oy, oz);
                skyOrphans++;
            }
        }
        log(
                "ARCTIC BAY STAGE READY fluid="
                        + waterFluid.getId()
                        + " fluidCells="
                        + fluidCells
                        + " fluidPresent="
                        + fluidPresent
                        + " snowCells="
                        + snowCells
                        + " skyOrphansCleared="
                        + skyOrphans);
        reply.accept("Arctic bay staged: fluidCells=" + fluidCells + " snowCells=" + snowCells);
    }

    public static void cleanPrairie(World w, Store<EntityStore> es, Consumer<String> reply) {
        clear(s -> {});
        BlockEntityPool.clear(w, es);
        List<Ref<EntityStore>> stray = new ArrayList<>();
        es.forEachChunk(
                com.hypixel.hytale.component.query.Query.and(TransformComponent.getComponentType()),
                (chunk, buf) -> {
                    for (int i = 0; i < chunk.size(); i++) {
                        Ref<EntityStore> ref = chunk.getReferenceTo(i);
                        if (ref == null || !ref.isValid()) continue;
                        if (es.getComponent(
                                                ref,
                                                com.hypixel.hytale.server.core.entity.entities
                                                        .BlockEntity.getComponentType())
                                        == null
                                && es.getComponent(
                                                ref,
                                                com.hypixel.hytale.server.core.modules.entity.item
                                                        .ItemComponent.getComponentType())
                                        == null) continue;
                        TransformComponent tc =
                                chunk.getComponent(i, TransformComponent.getComponentType());
                        if (tc == null) continue;
                        Vector3d p = tc.getPosition();
                        if (p.x >= -845 && p.x <= -635 && p.z >= 60 && p.z <= 165) stray.add(ref);
                    }
                });
        for (Ref<EntityStore> ref : stray) {
            if (ref.isValid()) es.removeEntity(ref, RemoveReason.REMOVE);
        }
        int grassId = BlockType.getAssetMap().getIndex("Soil_Grass_Full");
        int dirtId = BlockType.getAssetMap().getIndex("Soil_Dirt");
        if (grassId <= 0 || dirtId <= 0) {
            reply.accept("Missing grass/dirt block ids");
            return;
        }
        int soilGrassId = BlockType.getAssetMap().getIndex("Soil_Grass");
        int mossId = BlockType.getAssetMap().getIndex("Rock_Stone_Mossy");
        int plantId = BlockType.getAssetMap().getIndex("Plant_Grass");
        int tallPlantId = BlockType.getAssetMap().getIndex("Plant_Grass_Sharp_Tall");
        final int gy = 121;
        int cleared = 0, resurfaced = 0;
        StoneTerrainAdapter probe = new StoneTerrainAdapter(w);
        for (int z = 54; z <= 174; z++) {
            for (int x = -858; x <= -626; x++) {
                if (probe.wet(x, 120, z) || probe.wet(x, 119, z) || probe.wet(x, 118, z)) continue;
                boolean coreArena = x >= -838 && x <= -646 && z >= 66 && z <= 160;
                boolean marginZone = x >= -854 && x <= -630 && z >= 56 && z <= 170;
                if (coreArena) {
                    for (int y = gy + 1; y <= 184; y++) {
                        Ref<ChunkStore> sec =
                                w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                        BlockSection bs =
                                sec == null || !sec.isValid()
                                        ? null
                                        : sec.getStore()
                                                .getComponent(sec, BlockSection.getComponentType());
                        if (bs != null && bs.get(x, y, z) > 0) {
                            BlockReleaseQueue.set(
                                    w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                            JoltPhysicsWorld.markDirty(w, x, y, z);
                            cleared++;
                        }
                    }
                    for (int y = 115; y < gy; y++) {
                        BlockReleaseQueue.set(
                                w, x, y, z, -1, dirtId, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, x, y, z);
                    }
                    int h = Math.floorMod(x * 73856093 ^ z * 19349663, 100);
                    int top = grassId;
                    if (h < 7 && soilGrassId > 0) top = soilGrassId;
                    else if (h < 10 && mossId > 0) top = mossId;
                    BlockReleaseQueue.set(w, x, gy, z, -1, top, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, x, gy, z);
                    if ((z < 92 || z > 138) && top != mossId && top != dirtId) {
                        int p = Math.floorMod(x * 83492791 ^ z * 2971215, 100);
                        int plant = p < 9 ? plantId : p < 12 ? tallPlantId : 0;
                        if (plant > 0)
                            BlockReleaseQueue.set(
                                    w, x, gy + 1, z, -1, plant, 0, 0, BlockReleaseQueue.SILENT);
                    }
                    resurfaced++;
                } else if (marginZone) {
                    int naturalTop = gy;
                    for (int y = 140; y >= 112; y--) {
                        Ref<ChunkStore> sec =
                                w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                        BlockSection bs =
                                sec == null || !sec.isValid()
                                        ? null
                                        : sec.getStore()
                                                .getComponent(sec, BlockSection.getComponentType());
                        if (bs == null) continue;
                        int bid = bs.get(x, y, z);
                        if (bid <= 0) continue;
                        String bn = blockName(bid);
                        if ((bn.startsWith("Soil_Grass")
                                        || bn.startsWith("Soil_Dirt")
                                        || bn.startsWith("Rock_Stone"))
                                && !bn.contains("Sandstone")
                                && !bn.contains("Brick")) {
                            naturalTop = y;
                            break;
                        }
                    }
                    double dEdge =
                            Math.max(
                                    0,
                                    Math.max(
                                            Math.max(-838 - x, x - (-646)),
                                            Math.max(66 - z, z - 160)));
                    double blend = KinematicRig.clamp(dEdge / 16.0, 0.0, 1.0);
                    int targetY = (int) Math.round(KinematicRig.lerp(gy, naturalTop, blend));
                    for (int y = targetY + 1; y <= 184; y++) {
                        Ref<ChunkStore> sec =
                                w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                        BlockSection bs =
                                sec == null || !sec.isValid()
                                        ? null
                                        : sec.getStore()
                                                .getComponent(sec, BlockSection.getComponentType());
                        if (bs != null && bs.get(x, y, z) > 0) {
                            BlockReleaseQueue.set(
                                    w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                            JoltPhysicsWorld.markDirty(w, x, y, z);
                            cleared++;
                        }
                    }
                    for (int y = Math.min(naturalTop, targetY); y < targetY; y++) {
                        BlockReleaseQueue.set(
                                w, x, y, z, -1, dirtId, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, x, y, z);
                    }
                    BlockReleaseQueue.set(
                            w, x, targetY, z, -1, grassId, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, x, targetY, z);
                    resurfaced++;
                }
            }
        }
        FootstepCrushHandler.trodden.remove(w);
        log("CLEAN PRAIRIE READY cleared=" + cleared + " resurfaced=" + resurfaced);
        reply.accept("Clean prairie ready: cleared=" + cleared + " resurfaced=" + resurfaced);
    }

    public static void stageBridgeRavine(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var tr = es.getComponent(player, TransformComponent.getComponentType());
        if (tr == null) {
            reply.accept("No player transform");
            return;
        }
        int bx = (int) Math.floor(tr.getPosition().x), bz = (int) Math.floor(tr.getPosition().z);
        int gy0 = 121;
        int gravelId = BlockType.getAssetMap().getIndex("Soil_Gravel");
        int stoneId = BlockType.getAssetMap().getIndex("Rock_Stone");
        if (gravelId <= 0 || stoneId <= 0) {
            reply.accept("Missing gravel/stone");
            return;
        }
        int carved = 0;
        for (int dx = -10; dx <= 15; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                int x = bx + dx, z = bz + dz;
                if (Math.abs(dz) >= 3 && Math.abs(dz) <= 10) {
                    int depth =
                            (Math.abs(dz) >= 4 && Math.abs(dz) <= 9 && dx >= -7 && dx <= 12)
                                    ? 3
                                    : 2;
                    for (int y = gy0 - depth + 1; y <= gy0; y++) {
                        BlockReleaseQueue.set(w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, x, y, z);
                        carved++;
                    }
                    BlockReleaseQueue.set(
                            w, x, gy0 - depth, z, -1, gravelId, 0, 0, BlockReleaseQueue.SILENT);
                    BlockReleaseQueue.set(
                            w, x, gy0 - depth - 1, z, -1, stoneId, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, x, gy0 - depth, z);
                } else if (Math.abs(dz) == 2 && dx >= -6 && dx <= 10) {
                    BlockReleaseQueue.set(
                            w, x, gy0, z, -1, stoneId, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, x, gy0, z);
                }
            }
        }
        log("BRIDGE RAVINE READY at " + bx + "," + gy0 + "," + bz + " carved=" + carved);
        reply.accept("Bridge ravine carved: " + carved);
    }

    static void clearFluidAt(World w, int x, int y, int z) {
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        if (sec == null || !sec.isValid()) return;
        FluidSection fs = sec.getStore().getComponent(sec, FluidSection.getComponentType());
        if (fs != null && fs.getFluidId(x, y, z) > 0) {
            fs.setFluid(x, y, z, 0, (byte) 0);
            ChunkSection cs = sec.getStore().getComponent(sec, ChunkSection.getComponentType());
            BlockSection bs = sec.getStore().getComponent(sec, BlockSection.getComponentType());
            if (cs != null && bs != null)
                BlockOperations.updateBlockArea(w.getChunkStore(), cs, bs, x, y, z);
        }
    }

    public static void testBridge(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        int plank = BlockType.getAssetMap().getIndex("Wood_Redwood_Planks");
        if (plank <= 0) plank = BlockType.getAssetMap().getIndex("Wood_Darkwood_Planks");
        int stone = BlockType.getAssetMap().getIndex("Rock_Stone");
        if (plank <= 0 || stone <= 0) {
            reply.accept("Missing plank or stone block");
            return;
        }
        int cx = (int) Math.floor(transform.getPosition().x),
                cz = (int) Math.floor(transform.getPosition().z);
        double top =
                groundTop(
                        w,
                        cx,
                        cz,
                        (int) transform.getPosition().y + 10,
                        (int) transform.getPosition().y - 30);
        int gy =
                Double.isNaN(top)
                        ? (int) Math.floor(transform.getPosition().y) - 1
                        : (int) Math.floor(top);
        for (int x = cx - 9; x <= cx + 10; x++)
            for (int z = cz - 4; z <= cz + 4; z++) {
                for (int y = gy + 1; y <= gy + 12; y++)
                    BlockReleaseQueue.set(w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                boolean span = x >= cx - 5 && x <= cx + 6;
                boolean deck = x >= cx - 6 && x <= cx + 7;
                if (span) {
                    for (int y = gy - 6; y < gy; y++)
                        BlockReleaseQueue.set(w, x, y, z, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
                    BlockReleaseQueue.set(
                            w, x, gy - 7, z, -1, stone, 0, 0, BlockReleaseQueue.SILENT);
                } else {
                    for (int y = gy - 6; y <= gy; y++)
                        BlockReleaseQueue.set(
                                w, x, y, z, -1, stone, 0, 0, BlockReleaseQueue.SILENT);
                }
                if (deck)
                    BlockReleaseQueue.set(w, x, gy, z, -1, plank, 0, 0, BlockReleaseQueue.SILENT);
            }
        for (int dx = 0; dx <= 1; dx++)
            for (int dz = 0; dz <= 1; dz++) {
                int rx = cx + dx, ry = gy + 1, rz = cz + dz;
                BlockReleaseQueue.set(w, rx, ry, rz, -1, stone, 0, 0, BlockReleaseQueue.SILENT);
                DebrisSettlementHandler.markRubble(w, rx, ry, rz, stone);
            }
        log(
                "BRIDGE READY center="
                        + cx
                        + ","
                        + gy
                        + ","
                        + cz
                        + " span=12 width=9 rubble=4 material="
                        + blockName(plank));
        reply.accept("Test bridge built at " + cx + "," + gy + "," + cz);
    }

    public static void testPit(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        Vector3d at = new Vector3d(transform.getPosition());
        TitanPart best = null;
        double bestD = 1e9;
        for (TitanPart p : parts)
            if (p.parent == null && p.walker != null && p.state == State.HOVER) {
                double d = p.pos.distance(at);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
        if (best == null) {
            reply.accept("No active Titan nearby");
            return;
        }
        var legs = best.walker.supports();
        KinematicRig.Limb target = null;
        for (var l : legs)
            if (l.alive() && l.contact) {
                target = l;
                break;
            }
        if (target == null) {
            reply.accept("No planted foot found on " + best.name);
            return;
        }
        int fx = (int) Math.floor(target.at.x),
                fy = (int) Math.floor(target.at.y),
                fz = (int) Math.floor(target.at.z);
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int y = fy; y >= fy - 5; y--)
                    BlockReleaseQueue.set(
                            w, fx + dx, y, fz + dz, -1, 0, 0, 0, BlockReleaseQueue.SILENT);
        log("PIT COLLAPSE " + best.name + " under foot at=" + fx + "," + fy + "," + fz);
        reply.accept("Collapsed pit under " + best.name + " foot at " + fx + "," + fy + "," + fz);
    }

    public static void testWall(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        int stone = BlockType.getAssetMap().getIndex("Rock_Stone");
        int sandstone = BlockType.getAssetMap().getIndex("Rock_Sandstone");
        if (stone <= 0) {
            reply.accept("Missing Rock_Stone");
            return;
        }
        if (sandstone <= 0) sandstone = stone;
        int cx = (int) Math.floor(transform.getPosition().x),
                cz = (int) Math.floor(transform.getPosition().z);
        double top =
                groundTop(
                        w,
                        cx,
                        cz,
                        (int) transform.getPosition().y + 10,
                        (int) transform.getPosition().y - 30);
        int gy =
                Double.isNaN(top)
                        ? (int) Math.floor(transform.getPosition().y) - 1
                        : (int) Math.floor(top);
        for (int x = cx; x <= cx + 4; x++)
            for (int z = cz - 12; z <= cz - 2; z++)
                for (int y = gy + 1; y <= gy + 14; y++)
                    BlockReleaseQueue.set(w, x, y, z, -1, stone, 0, 0, BlockReleaseQueue.SILENT);
        for (int z = cz + 2; z <= cz + 12; z++)
            for (int y = gy + 1; y <= gy + 14; y++)
                BlockReleaseQueue.set(w, cx, y, z, -1, sandstone, 0, 0, BlockReleaseQueue.SILENT);
        log("TEST WALL READY center=" + cx + "," + gy + "," + cz + " strong=5x11x14 weak=1x11x14");
        reply.accept("Test walls built at " + cx + "," + gy + "," + cz);
    }

    public static void testTrees(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        int trunk = BlockType.getAssetMap().getIndex("Wood_Beech_Trunk_Full");
        if (trunk <= 0) trunk = BlockType.getAssetMap().getIndex("Wood_Oak_Trunk");
        int leaves = BlockType.getAssetMap().getIndex("Plant_Leaves_Beech");
        if (leaves <= 0) leaves = BlockType.getAssetMap().getIndex("Plant_Leaves_Oak");
        int stone = BlockType.getAssetMap().getIndex("Rock_Stone");
        int dirt = BlockType.getAssetMap().getIndex("Soil_Dirt");
        if (trunk <= 0 || stone <= 0) {
            reply.accept("Missing wood/stone blocks");
            return;
        }
        if (dirt <= 0) dirt = stone;
        int cx = (int) Math.floor(transform.getPosition().x),
                cz = (int) Math.floor(transform.getPosition().z);
        double top =
                groundTop(
                        w,
                        cx,
                        cz,
                        (int) transform.getPosition().y + 10,
                        (int) transform.getPosition().y - 30);
        int gy =
                Double.isNaN(top)
                        ? (int) Math.floor(transform.getPosition().y) - 1
                        : (int) Math.floor(top);
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                if (dx * dx + dz * dz <= 5) {
                    BlockReleaseQueue.set(
                            w,
                            cx + dx,
                            gy + 1,
                            cz - 8 + dz,
                            -1,
                            dirt,
                            0,
                            0,
                            BlockReleaseQueue.SILENT);
                    BlockReleaseQueue.set(
                            w,
                            cx + dx,
                            gy + 2,
                            cz - 8 + dz,
                            -1,
                            dirt,
                            0,
                            0,
                            BlockReleaseQueue.SILENT);
                }
        for (int y = gy + 3; y <= gy + 14; y++)
            BlockReleaseQueue.set(w, cx, y, cz - 8, -1, trunk, 0, 0, BlockReleaseQueue.SILENT);
        if (leaves > 0)
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++)
                    for (int dy = 11; dy <= 15; dy++)
                        if (dx * dx + dz * dz + (dy - 13) * (dy - 13) <= 10
                                && !(dx == 0 && dz == 0 && dy <= 14))
                            BlockReleaseQueue.set(
                                    w,
                                    cx + dx,
                                    gy + dy,
                                    cz - 8 + dz,
                                    -1,
                                    leaves,
                                    0,
                                    0,
                                    BlockReleaseQueue.SILENT);
        for (int dx = -1; dx <= 2; dx++)
            for (int dz = -1; dz <= 2; dz++)
                for (int y = gy - 2; y <= gy + 1; y++)
                    BlockReleaseQueue.set(
                            w, cx + dx, y, cz + 8 + dz, -1, stone, 0, 0, BlockReleaseQueue.SILENT);
        for (int dx = 0; dx <= 1; dx++)
            for (int dz = 0; dz <= 1; dz++)
                for (int y = gy - 1; y <= gy + 15; y++)
                    BlockReleaseQueue.set(
                            w, cx + dx, y, cz + 8 + dz, -1, trunk, 0, 0, BlockReleaseQueue.SILENT);
        if (leaves > 0)
            for (int dx = -3; dx <= 4; dx++)
                for (int dz = -3; dz <= 4; dz++)
                    for (int dy = 12; dy <= 16; dy++)
                        if ((dx - 0.5) * (dx - 0.5)
                                                + (dz - 0.5) * (dz - 0.5)
                                                + (dy - 14) * (dy - 14)
                                        <= 12
                                && !(dx >= 0 && dx <= 1 && dz >= 0 && dz <= 1 && dy <= 15))
                            BlockReleaseQueue.set(
                                    w,
                                    cx + dx,
                                    gy + dy,
                                    cz + 8 + dz,
                                    -1,
                                    leaves,
                                    0,
                                    0,
                                    BlockReleaseQueue.SILENT);
        for (int s = 0; s <= 9; s++)
            for (int z = cz - 3; z <= cz + 3; z++)
                for (int y = gy + 1; y <= gy + 1 + s; y++)
                    BlockReleaseQueue.set(
                            w,
                            cx + 10 + s,
                            y,
                            z,
                            -1,
                            (s + z) % 2 == 0 ? stone : dirt,
                            0,
                            0,
                            BlockReleaseQueue.SILENT);
        var boulder = new ArrayList<Cell>();
        for (int x = 0; x < 3; x++)
            for (int y = 0; y < 3; y++)
                for (int z = 0; z < 3; z++) boulder.add(new Cell(x, y, z, stone));
        Vector3d bPos = new Vector3d(cx + 18.5, gy + 12.5, cz);
        createPart(
                w,
                es,
                "scree" + ticks,
                boulder,
                null,
                null,
                new Vector3d(1.5, 1.5, 1.5),
                List.of(),
                "elite",
                bPos,
                new Quaterniond().rotateZ(0.35),
                null,
                null,
                reply,
                p -> {
                    DebrisPhysicsManager.felled(w, p, null);
                    log("SCREE BOULDER RELEASE at=" + formatVector(bPos) + " blocks=27");
                });
        log("TEST TREES+SCREE READY center=" + cx + "," + gy + "," + cz);
        reply.accept("Test trees + scree built at " + cx + "," + gy + "," + cz);
    }

    public static void testPin(
            World w, Store<EntityStore> es, Ref<EntityStore> player, Consumer<String> reply) {
        var transform = es.getComponent(player, TransformComponent.getComponentType());
        if (transform == null) return;
        int trunk = BlockType.getAssetMap().getIndex("Wood_Beech_Trunk_Full");
        if (trunk <= 0) trunk = BlockType.getAssetMap().getIndex("Wood_Oak_Trunk");
        int stone = BlockType.getAssetMap().getIndex("Rock_Stone");
        if (trunk <= 0 || stone <= 0) {
            reply.accept("Missing wood/stone blocks");
            return;
        }
        Vector3d at = new Vector3d(transform.getPosition());
        TitanPart best = null;
        double bestD = Double.MAX_VALUE;
        for (TitanPart p : parts)
            if (p.parent == null && p.walker != null && p.state == State.HOVER) {
                double d = p.pos.distance(at);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
        int cx = best != null ? (int) Math.floor(best.pos.x) : (int) Math.floor(at.x);
        int cz = best != null ? (int) Math.floor(best.pos.z) : (int) Math.floor(at.z);
        double top = groundTop(w, cx, cz, (int) at.y + 15, (int) at.y - 30);
        int gy = Double.isNaN(top) ? (int) Math.floor(at.y) - 1 : (int) Math.floor(top);
        var logCells = new ArrayList<Cell>();
        for (int x = 0; x < 2; x++)
            for (int y = 0; y < 2; y++)
                for (int z = 0; z < 9; z++) logCells.add(new Cell(x, y, z, trunk));
        Vector3d logPos = new Vector3d(cx + 15.0, gy + 3.0, cz + 2.5);
        createPart(
                w,
                es,
                "pinlog" + ticks,
                logCells,
                null,
                null,
                new Vector3d(1, 1, 4.5),
                List.of(),
                "elite",
                logPos,
                new Quaterniond().rotateY(0.18),
                null,
                null,
                reply,
                p -> {
                    DebrisPhysicsManager.felled(w, p, null);
                    log("PIN LOG RELEASE at=" + formatVector(logPos) + " blocks=36");
                });
        var slabCells = new ArrayList<Cell>();
        for (int x = 0; x < 3; x++)
            for (int y = 0; y < 2; y++)
                for (int z = 0; z < 3; z++) slabCells.add(new Cell(x, y, z, stone));
        Vector3d footAt = new Vector3d(cx + 5.0, gy + 6.0, cz + 3.0);
        if (best != null && best.walker != null) {
            for (var l : best.walker.supports())
                if (l.alive() && l.contact) {
                    footAt.set(l.at.x, l.at.y + 5.5, l.at.z);
                    break;
                }
        }
        createPart(
                w,
                es,
                "pinslab" + ticks,
                slabCells,
                null,
                null,
                new Vector3d(1.5, 1.0, 1.5),
                List.of(),
                "elite",
                footAt,
                new Quaterniond(),
                null,
                null,
                reply,
                p -> {
                    DebrisPhysicsManager.felled(w, p, null);
                    log("PIN SLAB RELEASE at=" + formatVector(footAt) + " blocks=18");
                });
        reply.accept("Pinning log + foot slab released");
    }

    public static void testLimb(
            @Nonnull World w,
            @Nonnull Store<EntityStore> es,
            @Nonnull Ref<EntityStore> player,
            @Nonnull Consumer<String> reply) {
        if (!parts.isEmpty()) clear(s -> log("testlimb: cleared previous titans: " + s));
        int stone = BlockType.getAssetMap().getIndex("Rock_Stone");
        int basalt = BlockType.getAssetMap().getIndex("Rock_Basalt");
        int grass = BlockType.getAssetMap().getIndex("Soil_Grass");
        if (stone < 0 || basalt < 0 || grass < 0) {
            reply.accept(
                    "block ids missing: stone=" + stone + " basalt=" + basalt + " grass=" + grass);
            return;
        }
        TransformComponent pt = es.getComponent(player, TransformComponent.getComponentType());
        if (pt == null) {
            reply.accept("no player transform");
            return;
        }
        float yaw = pt.getRotation().yaw();
        Vector3d bodyPos =
                new Vector3d(pt.getPosition())
                        .add(-Math.sin(yaw) * 8.0, 4.0 + 2.5, -Math.cos(yaw) * 8.0);

        List<Cell> body = new ArrayList<>();
        for (int x = 0; x < 5; x++)
            for (int y = 0; y < 5; y++)
                for (int z = 0; z < 5; z++) body.add(new Cell(x, y, z, stone));
        List<Cell> arm = new ArrayList<>();
        List<Vector3i> neck = new ArrayList<>();
        for (int x = 0; x < 2; x++)
            for (int z = 0; z < 2; z++)
                for (int y = 0; y < 7; y++) {
                    arm.add(new Cell(x, y, z, y == 6 ? grass : y == 3 ? basalt : stone));
                    if (y == 6) neck.add(new Vector3i(x, y, z));
                }
        log("testlimb: body at " + formatVector(bodyPos) + " class=" + TitanHealthConfig.className);
        createPart(
                w,
                es,
                "body",
                body,
                null,
                null,
                new Vector3d(2.5, 2.5, 2.5),
                List.of(),
                TitanHealthConfig.className,
                bodyPos,
                reply,
                b ->
                        createPart(
                                w,
                                es,
                                "arm",
                                arm,
                                b,
                                new Vector3d(2.5 + 1.0, 2.5, 0.5),
                                new Vector3d(1.0, 7.0, 1.0),
                                neck,
                                TitanHealthConfig.className,
                                null,
                                reply,
                                a -> reply.accept("testlimb ready: body + arm")));
    }

    private TitanTestArenaBuilder() {}
}
