package com.kingtalon23.titans.core;

import static com.kingtalon23.titans.core.TitanEngine.*;
import static com.kingtalon23.titans.core.TitanPart.*;
import static com.kingtalon23.titans.core.TitanPartDamageHandler.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSettlementHandler;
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
