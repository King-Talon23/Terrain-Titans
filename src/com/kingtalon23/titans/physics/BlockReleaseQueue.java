package com.kingtalon23.titans.physics;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

public final class BlockReleaseQueue {
    public static final int SILENT = 4;

    public static TitanPart tear(
            World w,
            Store<EntityStore> es,
            String name,
            Collection<int[]> cells,
            TitanPart holder,
            boolean clear,
            Consumer<String> reply,
            Consumer<TitanPart> then) {
        int ax = Integer.MAX_VALUE, ay = Integer.MAX_VALUE, az = Integer.MAX_VALUE;
        List<int[]> got = new ArrayList<>();
        double sx = 0, sy = 0, sz = 0;
        for (int[] c : cells) {
            Ref<ChunkStore> sec =
                    w.getChunkStore().getChunkSectionReferenceAtBlock(c[0], c[1], c[2]);
            BlockSection bs =
                    sec == null || !sec.isValid()
                            ? null
                            : sec.getStore().getComponent(sec, BlockSection.getComponentType());
            int id = bs == null ? 0 : bs.get(c[0], c[1], c[2]);
            if (id == 0) continue;
            got.add(
                    new int[] {
                        c[0],
                        c[1],
                        c[2],
                        id,
                        bs.getRotationIndex(c[0], c[1], c[2]),
                        bs.getFiller(c[0], c[1], c[2])
                    });
            ax = Math.min(ax, c[0]);
            ay = Math.min(ay, c[1]);
            az = Math.min(az, c[2]);
            sx += c[0] + 0.5;
            sy += c[1] + 0.5;
            sz += c[2] + 0.5;
        }
        if (got.isEmpty()) return null;
        int n = got.size(), ox = ax, oy = ay, oz = az;
        List<TitanPart.Cell> map = new ArrayList<>(n);
        for (int[] c : got)
            map.add(new TitanPart.Cell(c[0] - ox, c[1] - oy, c[2] - oz, c[3], c[4], c[5]));
        Vector3d mid = new Vector3d(sx / n, sy / n, sz / n);
        Quaterniond back = new Quaterniond(holder.rot).conjugate();
        Vector3d offset = back.transform(new Vector3d(mid).sub(holder.pos));
        TitanPart p =
                TitanEngine.createPart(
                        w,
                        es,
                        name,
                        map,
                        holder,
                        offset,
                        new Vector3d(mid).sub(ox, oy, oz),
                        List.of(),
                        holder.className,
                        null,
                        null,
                        null,
                        (x, z) -> TitanEngine.worldTint(w, ox + x, oz + z),
                        reply,
                        done -> {
                            java.util.concurrent.CompletableFuture.delayedExecutor(
                                            clear ? 500 : 1,
                                            java.util.concurrent.TimeUnit.MILLISECONDS)
                                    .execute(() ->
                                            SafeExecutor.on(
                                                    w,
                                                    () -> {
                                                        if (!w.isAlive()) return;
                                                        if (clear)
                                                            for (int[] c : got)
                                                                set(
                                                                        w, c[0], c[1], c[2], c[3],
                                                                        0, 0, 0, SILENT);
                                                        then.accept(done);
                                                    }));
                        });
        if (p == null) return null;
        p.localRot.set(back);
        p.rot.identity();
        p.pos.set(mid);
        return p;
    }

    public static void release(TitanPart p, Vector3d speed, double tumbleDegrees, String why) {
        if (p.state != TitanPart.State.ATTACHED) return;
        RubbleBodySimulator.Body b = TitanEngine.sever(p, why).body(p);
        if (b == null) return;
        b.v.set(speed).mul(30);
        double l = Math.hypot(speed.x, speed.z);
        if (l > 1e-3) b.w.set(speed.z / l, 0, -speed.x / l).mul(Math.toRadians(tumbleDegrees) * 30);
    }

    public static boolean set(
            World w, int x, int y, int z, int expect, int id, int rot, int filler, int flags) {
        ChunkStore main = w.getChunkStore();
        Ref<ChunkStore> sec = main.getChunkSectionReferenceAtBlock(x, y, z);
        BlockSection bs =
                sec == null || !sec.isValid()
                        ? null
                        : sec.getStore().getComponent(sec, BlockSection.getComponentType());
        if (bs == null) return false;
        int now = bs.get(x, y, z);
        if (expect >= 0 && now != expect || now == id && bs.getRotationIndex(x, y, z) == rot)
            return false;
        BlockType t = id == 0 ? BlockType.EMPTY : BlockType.getAssetMap().getAsset(id);
        if (t == null || !BlockOperations.setBlock(main, sec, x, y, z, id, t, rot, filler, flags))
            return false;
        if (id == 0) PlayerClaimTracker.forget(w, x, y, z);
        return true;
    }

    private BlockReleaseQueue() {}
}
