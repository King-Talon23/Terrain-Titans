package com.kingtalon23.titans.physics;

import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LooseVoxelSplitter {
    private static final int[][] FACES = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    private static int sequence;

    public static void afterBreak(World world, TitanPart source, int x, int y, int z) {
        Map<Long, TitanPart.Cell> authored = new HashMap<>();
        for (var cell : source.blocks)
            authored.put(TitanShape.key(cell.x(), cell.y(), cell.z()), cell);
        Set<Long> checked = new HashSet<>();
        for (int[] face : FACES) {
            int cx = x + face[0], cy = y + face[1], cz = z + face[2];
            var start = authored.get(TitanShape.key(cx, cy, cz));
            if (start == null
                    || checked.contains(TitanShape.key(cx, cy, cz))
                    || source.blockAt(cx, cy, cz) != start.id()) continue;
            var island = component(source, start, authored);
            for (var c : island) checked.add(TitanShape.key(c.x(), c.y(), c.z()));
            if (!island.isEmpty()) release(world, source, island, authored);
        }
    }

    private static Set<TitanPart.Cell> component(
            TitanPart p, TitanPart.Cell start, Map<Long, TitanPart.Cell> authored) {
        Set<TitanPart.Cell> found = new java.util.LinkedHashSet<>();
        ArrayDeque<TitanPart.Cell> todo = new ArrayDeque<>();
        if (p.state != TitanPart.State.ATTACHED && p.state != TitanPart.State.HOVER)
            return Set.of();
        found.add(start);
        todo.add(start);
        while (!todo.isEmpty()) {
            var c = todo.remove();
            int x = c.x(), y = c.y(), z = c.z();
            if (p.isHeart(x, y, z) || c.filler() != 0 || p.blockAt(x, y, z) != c.id())
                return Set.of();
            if (p.neck.isEmpty() && p.pivot.distanceSquared(x + 0.5, y + 0.5, z + 0.5) <= 4)
                return Set.of();
            for (var n : p.neck) if (n.x == x && n.y == y && n.z == z) return Set.of();
            for (var child : p.children)
                if (child.joint != null && child.joint.near(true, x, y, z)) return Set.of();
            for (int[] d : FACES) {
                int a = x + d[0], b = y + d[1], e = z + d[2];
                if (a < 0 || b < 0 || e < 0 || a >= 32 * p.cx || b >= 32 * p.cy || e >= 32 * p.cz)
                    continue;
                var neighbor = authored.get(TitanShape.key(a, b, e));
                if (p.sectionAt(a, b, e) == null && neighbor != null) return Set.of();
                int id = p.blockAt(a, b, e);
                if (id == 0) continue;
                if (neighbor == null || neighbor.id() != id) return Set.of();
                if (found.add(neighbor)) todo.add(neighbor);
            }
        }
        return found.size() >= p.blocks.size() / 2 ? Set.of() : found;
    }

    private static void release(
            World world,
            TitanPart p,
            Set<TitanPart.Cell> island,
            Map<Long, TitanPart.Cell> authored) {
        var c = island.iterator().next();
        Set<Long> keys = new HashSet<>();
        for (var cell : island) keys.add(TitanShape.key(cell.x(), cell.y(), cell.z()));
        if (!java.util.Collections.disjoint(keys, p.releasing)) return;
        p.releasing.addAll(keys);
        Vector3d local = new Vector3d(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(p.pivot);
        Vector3d center = p.rot.transform(new Vector3d(local)).add(p.pos);
        boolean useTier1 =
                island.size() >= Math.max(6, ChunkGridBudget.minHeroBlocks(world, center))
                        && ChunkGridBudget.canSpawnDebrisGrid(
                                world, center, TitanPart.PartRole.DEBRIS_STANDARD);
        if (!useTier1) {
            p.releasing.removeAll(keys);
            if (!TitanEngine.parts.contains(p) || !transfer(p, island)) return;
            var es = world.getEntityStore().getStore();
            int spawned = 0;
            for (var cell : island) {
                if (spawned >= 16) break;
                String bKey = TitanEngine.blockName(cell.id());
                if (bKey == null || bKey.isEmpty()) continue;
                Vector3d l =
                        new Vector3d(cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5).sub(p.pivot);
                Vector3d wp = p.rot.transform(new Vector3d(l)).add(p.pos);
                Vector3d vel =
                        new Vector3d(
                                (TitanEngine.rng.nextDouble() - 0.5) * 2.5,
                                1.2 + TitanEngine.rng.nextDouble() * 1.5,
                                (TitanEngine.rng.nextDouble() - 0.5) * 2.5);
                Vector3d spin =
                        new Vector3d(
                                (TitanEngine.rng.nextDouble() - 0.5) * 5.0,
                                (TitanEngine.rng.nextDouble() - 0.5) * 5.0,
                                (TitanEngine.rng.nextDouble() - 0.5) * 5.0);
                BlockEntityPool.spawn(
                        world,
                        es,
                        bKey,
                        cell.id(),
                        wp,
                        new Quaterniond(p.rot),
                        vel,
                        spin,
                        0.92f,
                        false);
                spawned++;
            }
            TitanEngine.log(
                    "VOXEL TIER2 RELEASE source="
                            + p.name
                            + " blocks="
                            + island.size()
                            + " shards="
                            + spawned
                            + " at="
                            + TitanEngine.formatVector(center));
            return;
        }
        Vector3d pivot = new Vector3d(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
        String name = "chip" + (++sequence) + "_" + p.name;
        var made =
                TitanEngine.createPart(
                        world,
                        world.getEntityStore().getStore(),
                        name,
                        List.copyOf(island),
                        null,
                        null,
                        pivot,
                        List.of(),
                        "elite",
                        center,
                        new Quaterniond(p.rot),
                        null,
                        null,
                        msg -> {
                            if (msg.contains("failed")) p.releasing.removeAll(keys);
                        },
                        chip -> {
                            p.releasing.removeAll(keys);
                            if (!TitanEngine.parts.contains(p)
                                    || !component(p, c, authored).equals(island)
                                    || island.stream()
                                            .anyMatch(cell ->
                                                    chip.blockAt(cell.x(), cell.y(), cell.z())
                                                            != cell.id())
                                    || !transfer(p, island)) {
                                TitanEngine.removePart(chip);
                                return;
                            }
                            chip.pos.set(p.rot.transform(new Vector3d(local))).add(p.pos);
                            chip.rot.set(p.rot);
                            DebrisPhysicsManager fall =
                                    DebrisPhysicsManager.felled(world, chip, null);
                            fall.attachmentSource = p;
                            var body = fall.body(chip);
                            if (body != null && p.poseInterval > 0) {
                                Vector3d offset = new Vector3d(body.com).sub(p.pivot);
                                Vector3d previous =
                                        p.previousRot
                                                .transform(new Vector3d(offset))
                                                .add(p.previousPos);
                                body.v.set(body.x).sub(previous).div(p.poseInterval);
                                Quaterniond delta =
                                        new Quaterniond(p.rot)
                                                .mul(new Quaterniond(p.previousRot).conjugate())
                                                .normalize();
                                if (delta.w < 0) delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
                                double sin =
                                        Math.sqrt(
                                                delta.x * delta.x
                                                        + delta.y * delta.y
                                                        + delta.z * delta.z);
                                if (sin > 1e-8)
                                    body.w
                                            .set(delta.x, delta.y, delta.z)
                                            .mul(
                                                    2
                                                            * Math.atan2(sin, delta.w)
                                                            / (sin * p.poseInterval));
                            }
                            TitanEngine.log(
                                    "VOXEL RELEASE "
                                            + name
                                            + " source="
                                            + c.x()
                                            + ","
                                            + c.y()
                                            + ","
                                            + c.z()
                                            + " blocks="
                                            + island.size()
                                            + " at="
                                            + TitanEngine.formatVector(chip.pos)
                                            + " v="
                                            + (body == null
                                                    ? "unknown"
                                                    : TitanEngine.formatVector(body.v)));
                        });
        if (made == null) p.releasing.removeAll(keys);
    }

    private static boolean transfer(TitanPart p, Set<TitanPart.Cell> island) {
        var removed = new ArrayList<TitanPart.Cell>();
        for (var c : island) {
            if (DebrisSnapshotManager.splinter(p, c)) {
                removed.add(c);
                continue;
            }
            for (var old : removed)
                BlockOperations.setBlock(
                        p.grid,
                        p.sectionAt(old.x(), old.y(), old.z()),
                        old.x(),
                        old.y(),
                        old.z(),
                        old.id(),
                        BlockType.getAssetMap().getAsset(old.id()),
                        old.rot(),
                        old.filler(),
                        BlockReleaseQueue.SILENT);
            return false;
        }
        return true;
    }
}
