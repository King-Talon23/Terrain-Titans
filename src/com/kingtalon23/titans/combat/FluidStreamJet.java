package com.kingtalon23.titans.combat;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.Color;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.modules.entity.hitboxcollision.HitboxCollision;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class FluidStreamJet {
    private record Voxel(int x, int y, int z, float u) {}

    private static final class Active {
        TitanPart part;
        boolean spawning;
        int fluidBlockId;
        BlockType fluidBlockType;
        List<Voxel> arc = List.of();
        BitSet lit = new BitSet();
        double reach, puddleTimer;
    }

    private static final Map<TitanPart, Active> active = new WeakHashMap<>();
    private static final Map<World, List<int[]>> puddles = new WeakHashMap<>();
    private static int streamSeq;

    public static void tick(
            Store<EntityStore> es, World w, TitanPart root, BipedalWalker wk, float dt) {
        if (wk.act != 2 && wk.act != 3) {
            Active old = active.remove(root);
            if (old != null && old.part != null) {
                TitanPart p = old.part;
                SafeExecutor.on(
                        w,
                        () -> {
                            TitanEngine.removePart(p);
                            TitanEngine.parts.remove(p);
                        });
            }
            return;
        }

        Vector3d orig =
                wk.root
                        .rot
                        .transform(new Vector3d(wk.pelvis).add(0, 2.8 * wk.scale, 5.2 * wk.scale))
                        .add(wk.root.pos);
        double gy = wk.groundY();
        double ang = wk.yaw() + wk.actSway;

        Active a = active.computeIfAbsent(root, k -> new Active());
        if (a.part == null && !a.spawning && wk.act == 2 && wk.actT >= 0.15) {
            a.spawning = true;
            int bid = BlockType.getAssetMap().getIndex("Titan_Stream_Fluid");
            if (bid <= 0) bid = BlockType.getAssetMap().getIndex("Glass_Test_Yellow");
            if (bid <= 0) {
                a.spawning = false;
                return;
            }
            a.fluidBlockId = bid;
            a.fluidBlockType = BlockType.getAssetMap().getAsset(bid);

            double s = wk.scale;
            double reach = 16.5 * s;
            double drop = Math.max(8.0, orig.y - gy + 0.5);
            a.reach = reach;

            Map<Long, Float> cellU = new LinkedHashMap<>();
            int minX = 0, minY = 0, minZ = 0;
            int steps = 220;
            for (int i = 0; i <= steps; i++) {
                double u = i / (double) steps;
                double fz = reach * u;
                double fy = 2.6 * s * u * (1.0 - u) - drop * u * u;
                double rad = (0.62 + 0.45 * u * u) * Math.max(1.0, 0.72 * s);
                int rCeil = (int) Math.ceil(rad);
                int cx = 0, cy = (int) Math.floor(fy), cz = (int) Math.floor(fz);
                for (int dx = -rCeil; dx <= rCeil; dx++) {
                    for (int dy = -rCeil; dy <= rCeil; dy++) {
                        for (int dz = -rCeil; dz <= rCeil; dz++) {
                            double px = (cx + dx + 0.5);
                            double py = (cy + dy + 0.5) - fy;
                            double pz = (cz + dz + 0.5) - fz;
                            if (px * px + py * py + pz * pz > rad * rad) continue;
                            int vx = cx + dx, vy = cy + dy, vz = cz + dz;
                            minX = Math.min(minX, vx);
                            minY = Math.min(minY, vy);
                            minZ = Math.min(minZ, vz);
                            long k = TitanShape.key(vx, vy, vz);
                            cellU.putIfAbsent(k, (float) u);
                        }
                    }
                }
            }
            int ox = -minX + 1, oy = -minY + 1, oz = -minZ + 1;
            List<Voxel> vox = new ArrayList<>(cellU.size());
            Set<Long> secs = new HashSet<>();
            List<TitanPart.Cell> seeds = new ArrayList<>();
            for (Map.Entry<Long, Float> e : cellU.entrySet()) {
                int lx = TitanShape.kx(e.getKey()) + ox;
                int ly = TitanShape.ky(e.getKey()) + oy;
                int lz = TitanShape.kz(e.getKey()) + oz;
                vox.add(new Voxel(lx, ly, lz, e.getValue()));
                long sk = TitanShape.key(lx >> 5, ly >> 5, lz >> 5);
                if (secs.add(sk)) seeds.add(new TitanPart.Cell(lx, ly, lz, bid, 0, 0));
            }
            a.arc = vox;
            a.lit = new BitSet(vox.size());
            Vector3d pivot = new Vector3d(ox + 0.5, oy + 0.5, oz + 0.5);
            int finalBid = bid;
            SafeExecutor.on(
                    w,
                    () -> {
                        boolean prevBrief = TitanEngine.brief;
                        TitanEngine.brief = false;
                        TitanEngine.createPart(
                                w,
                                es,
                                "stream" + (++streamSeq) + "_" + root.name,
                                seeds,
                                null,
                                null,
                                pivot,
                                List.of(),
                                "elite",
                                new Vector3d(orig),
                                new Quaterniond().rotationY(ang),
                                0xF4C822,
                                null,
                                msg -> {},
                                q -> {
                                    if (q.entity != null && q.entity.isValid()) {
                                        try {
                                            w.getEntityStore()
                                                    .getStore()
                                                    .tryRemoveComponent(
                                                            q.entity,
                                                            HitboxCollision.getComponentType());
                                        } catch (Exception ignored) {
                                        }
                                    }
                                    for (TitanPart.Cell sc : seeds) {
                                        Ref<ChunkStore> sec = q.sectionAt(sc.x(), sc.y(), sc.z());
                                        if (sec != null)
                                            BlockOperations.setBlock(
                                                    q.grid,
                                                    sec,
                                                    sc.x(),
                                                    sc.y(),
                                                    sc.z(),
                                                    0,
                                                    BlockType.EMPTY,
                                                    0,
                                                    0,
                                                    BlockReleaseQueue.SILENT);
                                    }
                                    if (!active.containsKey(root)) {
                                        TitanEngine.removePart(q);
                                        TitanEngine.parts.remove(q);
                                        return;
                                    }
                                    a.part = q;
                                    a.spawning = false;
                                });
                        TitanEngine.brief = prevBrief;
                    });
        }

        if (a.part == null || a.part.grid == null) return;
        a.part.pos.set(orig);
        a.part.restRot.rotationY(-TitanEngine.swayYaw + ang);

        float uFrom, uTo;
        if (wk.act == 2) {
            if (wk.actT < 1.00) {
                uFrom = 0f;
                uTo = -1f;
            } else {
                uFrom = 0f;
                uTo = (float) Math.min(1.0, (wk.actT - 1.00) / 0.44);
            }
        } else {
            uFrom = (float) Math.min(1.05, wk.actT / 0.34);
            uTo = 1.0f;
        }

        TitanPart qp = a.part;
        List<Voxel> arc = a.arc;
        BitSet lit = a.lit;
        List<int[]> changes = null;
        for (int i = 0; i < arc.size(); i++) {
            Voxel v = arc.get(i);
            boolean want = v.u >= uFrom && v.u <= uTo;
            if (!want && wk.act == 3 && wk.actT >= 0.34 && wk.actT <= 0.52) {
                float d1 = (float) ((wk.actT - 0.34) * 2.2);
                float d2 = (float) ((wk.actT - 0.42) * 2.2);
                if (Math.abs(v.u - d1) < 0.035f || (wk.actT >= 0.42 && Math.abs(v.u - d2) < 0.03f))
                    want = true;
            }
            if (want != lit.get(i)) {
                lit.set(i, want);
                if (changes == null) changes = new ArrayList<>();
                changes.add(new int[] {v.x, v.y, v.z, want ? 1 : 0});
            }
        }
        if (changes != null) {
            List<int[]> batch = changes;
            int bid = a.fluidBlockId;
            BlockType bt = a.fluidBlockType;
            SafeExecutor.on(
                    w,
                    () -> {
                        if (qp.grid == null) return;
                        for (int[] c : batch) {
                            Ref<ChunkStore> sec = qp.sectionAt(c[0], c[1], c[2]);
                            if (sec != null) {
                                BlockOperations.setBlock(
                                        qp.grid,
                                        sec,
                                        c[0],
                                        c[1],
                                        c[2],
                                        c[3] == 1 ? bid : 0,
                                        c[3] == 1 ? bt : BlockType.EMPTY,
                                        0,
                                        0,
                                        BlockReleaseQueue.SILENT);
                            }
                        }
                    });
        }

        if (uTo >= 0.96f && uFrom <= 0.85f) {
            a.puddleTimer += dt;
            if (a.puddleTimer >= 0.14) {
                a.puddleTimer = 0;
                double fx = Math.sin(ang), fz = Math.cos(ang);
                Vector3d hit =
                        new Vector3d(orig.x + fx * a.reach, gy + 0.35, orig.z + fz * a.reach);
                List<Ref<EntityStore>> to = new ArrayList<>();
                for (PlayerRef r : w.getPlayerRefs())
                    if (r.getReference() != null && r.getReference().isValid())
                        to.add(r.getReference());
                if (!to.isEmpty()) {
                    Color amber = new Color((byte) 0xff, (byte) 0xe4, (byte) 0x5c);
                    ParticleUtil.spawnParticleEffect(
                            "Titan_Water_Ring",
                            hit,
                            0f,
                            0f,
                            0f,
                            (float) (2.6 * wk.scale),
                            amber,
                            to,
                            es);
                    ParticleUtil.spawnParticleEffect(
                            "Titan_Stream_Jet",
                            hit,
                            (float) (TitanEngine.rng.nextDouble() * 6.28),
                            0f,
                            0f,
                            (float) (1.5 * wk.scale),
                            amber,
                            to,
                            es);
                }
                int hx = (int) Math.floor(hit.x),
                        hz = (int) Math.floor(hit.z),
                        hy0 = (int) Math.round(gy);
                SafeExecutor.on(w, () -> placePuddle(w, hx, hy0, hz));
            }
        }
    }

    private static void placePuddle(World w, int hx, int hy0, int hz) {
        Fluid f = Fluid.getAssetMap().getAsset("Titan_Urine_Source");
        if (f == null) f = Fluid.getAssetMap().getAsset("Poison_Source");
        if (f == null) return;
        int fid = Fluid.getAssetMap().getIndex(f.getId());
        byte lvl = (byte) Math.max(1, f.getMaxFluidLevel());
        List<int[]> rec = puddles.computeIfAbsent(w, k -> new ArrayList<>());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = hx + dx, z = hz + dz;
                double top = TitanEngine.groundTop(w, x, z, hy0 + 6, hy0 - 8);
                if (Double.isNaN(top)) continue;
                int y = (int) Math.floor(top);
                if (TitanEngine.worldBlock(w, x, y, z) != 0) continue;
                Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                FluidSection fs =
                        sec == null || !sec.isValid()
                                ? null
                                : sec.getStore().getComponent(sec, FluidSection.getComponentType());
                if (fs != null && fs.getFluidId(x, y, z) == 0 && fs.setFluid(x, y, z, fid, lvl)) {
                    rec.add(new int[] {x, y, z});
                }
            }
        }
    }

    public static void clear(World w) {
        for (Active a : active.values()) {
            if (a.part != null) {
                TitanEngine.removePart(a.part);
                TitanEngine.parts.remove(a.part);
            }
        }
        active.clear();
        List<int[]> rec = puddles.remove(w);
        if (rec != null && w.isAlive()) {
            Set<Long> wiped = new HashSet<>();
            for (int[] c : rec) {
                for (int dx = -7; dx <= 7; dx++)
                    for (int dy = -4; dy <= 2; dy++)
                        for (int dz = -7; dz <= 7; dz++) {
                            int x = c[0] + dx, y = c[1] + dy, z = c[2] + dz;
                            if (!wiped.add(TitanShape.key(x, y, z))) continue;
                            Ref<ChunkStore> sec =
                                    w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                            FluidSection fs =
                                    sec == null || !sec.isValid()
                                            ? null
                                            : sec.getStore()
                                                    .getComponent(
                                                            sec, FluidSection.getComponentType());
                            if (fs != null && fs.getFluidId(x, y, z) > 0)
                                fs.setFluid(x, y, z, 0, (byte) 0);
                        }
            }
        }
    }

    private FluidStreamJet() {}
}
