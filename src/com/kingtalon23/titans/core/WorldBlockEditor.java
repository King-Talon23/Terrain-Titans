package com.kingtalon23.titans.core;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.JoltPhysicsWorld;

public final class WorldBlockEditor {
    private WorldBlockEditor() {}

    public static boolean setBlock(
            World world,
            int x,
            int y,
            int z,
            int expectedId,
            int newId,
            int rotation,
            int filler,
            int flags) {
        boolean updated =
                BlockReleaseQueue.set(world, x, y, z, expectedId, newId, rotation, filler, flags);
        if (updated) JoltPhysicsWorld.markDirty(world, x, y, z);
        return updated;
    }

    public static boolean setBlockSilent(World world, int x, int y, int z, int newId) {
        return setBlock(world, x, y, z, -1, newId, 0, 0, BlockReleaseQueue.SILENT);
    }

    static boolean clearBlockSilent(World world, int x, int y, int z, int expectedId) {
        return setBlock(world, x, y, z, expectedId, 0, 0, 0, BlockReleaseQueue.SILENT);
    }
}
