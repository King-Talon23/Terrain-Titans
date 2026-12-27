package com.kingtalon23.titans.core;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;

public final class ChunkGridBudget {
    static final int HARD_CLIENT_CAP = 32;
    public static final int SAFE_TOTAL_CAP = 28;
    static final int MAX_DEBRIS_GRIDS = 10;
    private static final long FRACTURE_COOLDOWN_TICKS = 10;
    private static long lastFractureTick = -100;

    private ChunkGridBudget() {}

    public static void resetPacing() {
        lastFractureTick = -100;
    }

    public static void recordFractureSplit() {
        lastFractureTick = TitanEngine.ticks;
    }

    public static boolean canStartFractureSplit(World w) {
        return availableDebrisSlots(w) >= 2
                && (TitanEngine.ticks - lastFractureTick) >= FRACTURE_COOLDOWN_TICKS;
    }

    public record Snapshot(
            int titanParts, int activeDebris, int settlingGrids, int pendingRemovals) {
        public int total() {
            return titanParts + activeDebris + settlingGrids + pendingRemovals;
        }

        int debrisTotal() {
            return activeDebris + settlingGrids;
        }
    }

    public static Snapshot snapshot(World w) {
        int titan = 0, activeDebris = 0, settling = 0;
        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null && p.state != TitanPart.State.SPAWNING) continue;
            if (p.state == TitanPart.State.SETTLED) {
                if (p.grid != null) settling++;
                continue;
            }
            if (p.state == TitanPart.State.FALLING) {
                DebrisPhysicsManager pf = DebrisPhysicsManager.of(p);
                if (pf != null && pf.isSettling()) settling++;
                else activeDebris++;
            } else if (p.state == TitanPart.State.SPAWNING) {
                if (p.name.startsWith("dtv2_")
                        || p.name.startsWith("broken")
                        || p.name.startsWith("felled")
                        || p.name.startsWith("kicked")) {
                    activeDebris++;
                } else {
                    titan++;
                }
            } else {
                titan++;
            }
        }
        int removals = TitanEngine.removalCount();
        return new Snapshot(titan, activeDebris, settling, removals);
    }

    public static boolean canSpawnDebrisGrid(World w) {
        Snapshot s = snapshot(w);
        return s.total() < SAFE_TOTAL_CAP && s.debrisTotal() < MAX_DEBRIS_GRIDS;
    }

    static int availableDebrisSlots(World w) {
        Snapshot s = snapshot(w);
        return Math.max(
                0, Math.min(SAFE_TOTAL_CAP - s.total(), MAX_DEBRIS_GRIDS - s.debrisTotal()));
    }

    public static String format(World w) {
        Snapshot s = snapshot(w);
        return "grids="
                + s.total()
                + "/"
                + SAFE_TOTAL_CAP
                + " (titan="
                + s.titanParts
                + " debris="
                + s.activeDebris
                + " settling="
                + s.settlingGrids
                + " removing="
                + s.pendingRemovals
                + ")"
                + " tier2="
                + BlockEntityPool.count(w)
                + "/"
                + BlockEntityPool.POOL_CAP;
    }
}
