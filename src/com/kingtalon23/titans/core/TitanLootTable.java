package com.kingtalon23.titans.core;

import com.hypixel.hytale.builtin.adventure.stash.StashPlugin;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.block.BlockModule;
import com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;

import java.util.Collection;
import java.util.Set;

public final class TitanLootTable {
    private TitanLootTable() {}

    public static String leave(
            World w,
            String name,
            String block,
            String droplist,
            Set<Long> hollow,
            Collection<Long> heap) {
        int id = BlockType.getAssetMap().getIndex(block);
        if (id <= 0) return "no such block " + block;
        long at = floor(w, hollow);
        if (at == Long.MIN_VALUE) at = top(w, heap);
        if (at == Long.MIN_VALUE) return "no place for its " + block;
        int x = TitanShape.kx(at), y = TitanShape.ky(at), z = TitanShape.kz(at);
        if (!BlockReleaseQueue.set(w, x, y, z, -1, id, 0, 0, 0))
            return "could not put its " + block + " at " + x + "," + y + "," + z;
        TitanEngine.later(w, 2, () -> fill(w, name, x, y, z, droplist, 0));
        return block + " at " + x + "," + y + "," + z;
    }

    private static void fill(
            World w, String name, int x, int y, int z, String droplist, int tries) {
        Ref<ChunkStore> r = BlockModule.getBlockEntity(w, x, y, z);
        ItemContainerBlock c =
                r == null || !r.isValid()
                        ? null
                        : r.getStore().getComponent(r, ItemContainerBlock.getComponentType());
        BlockModule.BlockStateInfo info =
                c == null
                        ? null
                        : r.getStore()
                                .getComponent(r, BlockModule.BlockStateInfo.getComponentType());
        if (c == null || info == null) {
            if (tries < 10)
                TitanEngine.later(w, 2, () -> fill(w, name, x, y, z, droplist, tries + 1));
            else
                TitanEngine.log(
                        "LOOT "
                                + name
                                + ": the chest at "
                                + x
                                + ","
                                + y
                                + ","
                                + z
                                + " has no container; it stays empty");
            return;
        }
        if (!c.getItemContainer().isEmpty()) return;
        c.setDroplist(droplist);
        try {
            var t = StashPlugin.stash(info, c, false);
            int n = 0;
            for (short i = 0; i < c.getItemContainer().getCapacity(); i++)
                if (c.getItemContainer().getItemStack(i) != null
                        && !c.getItemContainer().getItemStack(i).isEmpty()) n++;
            TitanEngine.log(
                    "LOOT "
                            + name
                            + ": the chest at "
                            + x
                            + ","
                            + y
                            + ","
                            + z
                            + " holds "
                            + n
                            + " stacks from "
                            + droplist
                            + (t == null ? " (droplist empty)" : ""));
        } catch (RuntimeException e) {
            TitanEngine.log("LOOT " + name + ": filling the chest failed: " + e);
        }
    }

    private static long floor(World w, Set<Long> hollow) {
        long best = Long.MIN_VALUE;
        int lo = Integer.MAX_VALUE;
        for (long k : hollow) {
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            if (y >= lo
                    || TitanEngine.worldBlock(w, x, y, z) != 0
                    || TitanEngine.worldBlock(w, x, y + 1, z) != 0) continue;
            int under = TitanEngine.worldBlock(w, x, y - 1, z);
            if (under == 0 || under == Integer.MIN_VALUE) continue;
            lo = y;
            best = k;
        }
        return best;
    }

    private static long top(World w, Collection<Long> heap) {
        if (heap.isEmpty()) return Long.MIN_VALUE;
        double mx = 0, mz = 0;
        for (long k : heap) {
            mx += TitanShape.kx(k);
            mz += TitanShape.kz(k);
        }
        mx /= heap.size();
        mz /= heap.size();
        long best = Long.MIN_VALUE;
        double bd = 1e18;
        for (long k : heap) {
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            if (TitanEngine.worldBlock(w, x, y + 1, z) != 0
                    || TitanEngine.worldBlock(w, x, y + 2, z) != 0) continue;
            double d = (x - mx) * (x - mx) + (z - mz) * (z - mz) - 0.5 * y;
            if (d < bd) {
                bd = d;
                best = TitanShape.key(x, y + 1, z);
            }
        }
        return best;
    }
}
