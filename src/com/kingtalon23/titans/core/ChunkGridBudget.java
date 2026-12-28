package com.kingtalon23.titans.core;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

public final class ChunkGridBudget {
    static final int HARD_CLIENT_CAP = 32;
    public static final int SAFE_TOTAL_CAP = 30;
    public static final int DEBRIS_TOTAL_CAP = 28;
    static final int LIMB_RESERVE = SAFE_TOTAL_CAP - DEBRIS_TOTAL_CAP;
    static final int MAX_DEBRIS_GRIDS = 12;
    public static final int CLIENT_GRACE_TICKS = 10;
    static final double SAFETY_PAD = 64.0;
    public static final long RESERVATION_TTL_TICKS = 600L;
    private static final long FRACTURE_COOLDOWN_TICKS = 10;
    private static long lastFractureTick = -100;
    private static long nextResId = 1;
    private static long lastMaintainTick = -100;

    public record Viewer(String id, Vector3d pos, double viewRadiusBlocks) {
        boolean covers(double x, double z, double extent) {
            double r = viewRadiusBlocks + Math.max(0.0, extent) + SAFETY_PAD;
            double dx = pos.x - x, dz = pos.z - z;
            return dx * dx + dz * dz <= r * r;
        }
    }

    public static final class Reservation {
        final long id;
        @Nullable final World world;
        final Vector3d pos;
        final double extent;
        public int remaining;
        final String tag;
        long expiresTick;
        boolean released;

        Reservation(
                long id,
                @Nullable World world,
                Vector3d pos,
                double extent,
                int remaining,
                String tag,
                long expiresTick) {
            this.id = id;
            this.world = world;
            this.pos = new Vector3d(pos);
            this.extent = extent;
            this.remaining = remaining;
            this.tag = tag;
            this.expiresTick = expiresTick;
        }
    }

    record RecentRemoval(@Nullable World world, Vector3d pos, long expiresTick) {}

    public record Snapshot(
            int titanParts,
            int transientParts,
            int activeDebris,
            int settlingGrids,
            int pendingRemovals,
            int graceRemovals,
            int reservedGrids) {
        public int total() {
            return titanParts
                    + transientParts
                    + activeDebris
                    + settlingGrids
                    + pendingRemovals
                    + graceRemovals
                    + reservedGrids;
        }

        public int debrisTotal() {
            return activeDebris + settlingGrids;
        }

        public int nonDebrisTotal() {
            return titanParts + transientParts + pendingRemovals + graceRemovals + reservedGrids;
        }
    }

    private static final List<Reservation> reservations = new ArrayList<>();
    private static final List<RecentRemoval> recentRemovals = new ArrayList<>();
    private static long wakeFlushUntilTick = -1;
    private static @Nullable World wakeFlushWorld = null;
    private static final Vector3d wakeFlushPos = new Vector3d();
    private static int wakeFlushNeeded = 0;

    private ChunkGridBudget() {}

    public static void resetAll() {
        lastFractureTick = -100;
        lastMaintainTick = -100;
        reservations.clear();
        recentRemovals.clear();
        wakeFlushUntilTick = -1;
        wakeFlushWorld = null;
        wakeFlushNeeded = 0;
    }

    public static void resetPacing() {
        lastFractureTick = -100;
    }

    public static void recordFractureSplit() {
        lastFractureTick = TitanEngine.ticks;
    }

    public static boolean canStartFractureSplit(World w) {
        return canStartFractureSplit(w, null);
    }

    static boolean canStartFractureSplit(World w, @Nullable Vector3d at) {
        return availableDebrisSlots(w, at) >= 2
                && (TitanEngine.ticks - lastFractureTick) >= FRACTURE_COOLDOWN_TICKS;
    }

    public static void recordRecentRemoval(@Nullable World w, @Nullable Vector3d pos) {
        if (pos == null) return;
        recentRemovals.add(
                new RecentRemoval(w, new Vector3d(pos), TitanEngine.ticks + CLIENT_GRACE_TICKS));
    }

    public static void purgeExpired() {
        long now = TitanEngine.ticks;
        reservations.removeIf(r -> r.released || r.remaining <= 0 || now >= r.expiresTick);
        recentRemovals.removeIf(rr -> now >= rr.expiresTick);
        if (wakeFlushUntilTick >= 0 && now >= wakeFlushUntilTick) {
            wakeFlushUntilTick = -1;
            wakeFlushWorld = null;
            wakeFlushNeeded = 0;
        }
    }

    public static List<Viewer> viewers(World w) {
        List<Viewer> out = new ArrayList<>();
        if (w == null) return out;
        try {
            Store<EntityStore> es = w.getEntityStore().getStore();
            for (PlayerRef p : w.getPlayerRefs()) {
                if (p == null || p.getTransform() == null) continue;
                Ref<EntityStore> ref = p.getReference();
                int radiusChunks = 16;
                if (ref != null && ref.isValid() && ref.getStore() == es) {
                    Player pl = es.getComponent(ref, Player.getComponentType());
                    if (pl != null && pl.getViewRadius() > 0) radiusChunks = pl.getViewRadius();
                }
                double blocks = Math.max(256.0, radiusChunks * 32.0);
                out.add(
                        new Viewer(
                                p.getUsername(),
                                new Vector3d(p.getTransform().getPosition()),
                                blocks));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static Snapshot snapshotForViewer(@Nullable World w, @Nullable Viewer v) {
        purgeExpired();
        int titan = 0, trans = 0, activeDebris = 0, settling = 0;
        for (TitanPart p : TitanEngine.parts) {
            if (w != null && p.ownerWorld != null && p.ownerWorld != w) continue;
            if (p.grid == null && p.state != TitanPart.State.SPAWNING) continue;
            if (v != null && !v.covers(p.pos.x, p.pos.z, 32.0)) continue;
            if (p.state == TitanPart.State.SETTLED) {
                if (p.grid != null) settling++;
                continue;
            }
            if (p.role == TitanPart.PartRole.DEBRIS_HERO
                    || p.role == TitanPart.PartRole.DEBRIS_STANDARD) {
                DebrisPhysicsManager pf = DebrisPhysicsManager.of(p);
                if (pf != null && pf.isSettling()) settling++;
                else activeDebris++;
            } else if (p.role == TitanPart.PartRole.TITAN_TRANSIENT) {
                DebrisPhysicsManager pf = DebrisPhysicsManager.of(p);
                if (pf != null && pf.isSettling()) settling++;
                else trans++;
            } else {
                titan++;
            }
        }
        int removals = TitanEngine.removalCountFor(w, v);
        int grace = 0;
        for (RecentRemoval rr : recentRemovals) {
            if (w != null && rr.world != null && rr.world != w) continue;
            if (v == null || v.covers(rr.pos.x, rr.pos.z, 32.0)) grace++;
        }
        int reserved = 0;
        for (Reservation r : reservations) {
            if (r.released || r.remaining <= 0) continue;
            if (w != null && r.world != null && r.world != w) continue;
            if (v == null || v.covers(r.pos.x, r.pos.z, r.extent)) reserved += r.remaining;
        }
        return new Snapshot(titan, trans, activeDebris, settling, removals, grace, reserved);
    }

    public static Snapshot snapshot(World w) {
        return snapshotAt(w, null, 0.0);
    }

    public static Snapshot snapshotAt(@Nullable World w, @Nullable Vector3d at, double extent) {
        List<Viewer> vs = viewers(w);
        if (vs.isEmpty()) return snapshotForViewer(w, null);
        Snapshot worst = null;
        for (Viewer v : vs) {
            if (at != null && !v.covers(at.x, at.z, extent)) continue;
            Snapshot s = snapshotForViewer(w, v);
            if (worst == null || s.total() > worst.total()) worst = s;
        }
        return worst != null ? worst : new Snapshot(0, 0, 0, 0, 0, 0, 0);
    }

    public static int tier1DebrisCap(World w, @Nullable Vector3d at) {
        if (isWakeFlushActive(w, at)) return 0;
        Snapshot s = snapshotAt(w, at, 24.0);
        int free = Math.max(0, DEBRIS_TOTAL_CAP - s.nonDebrisTotal());
        return Math.min(MAX_DEBRIS_GRIDS, free);
    }

    public static int availableDebrisSlots(World w) {
        return availableDebrisSlots(w, null);
    }

    public static int availableDebrisSlots(World w, @Nullable Vector3d at) {
        if (isWakeFlushActive(w, at)) return 0;
        Snapshot s = snapshotAt(w, at, 24.0);
        int cap = Math.min(MAX_DEBRIS_GRIDS, Math.max(0, DEBRIS_TOTAL_CAP - s.nonDebrisTotal()));
        return Math.max(0, Math.min(DEBRIS_TOTAL_CAP - s.total(), cap - s.debrisTotal()));
    }

    public static int minHeroBlocks(World w, @Nullable Vector3d at) {
        int cap = tier1DebrisCap(w, at);
        if (cap >= 8) return 12;
        if (cap >= 4) return 24;
        return 40;
    }

    public static boolean canSpawnDebrisGrid(World w) {
        return canSpawnDebrisGrid(w, null, TitanPart.PartRole.DEBRIS_STANDARD);
    }

    public static boolean canSpawnDebrisGrid(
            World w, @Nullable Vector3d at, TitanPart.PartRole role) {
        if (isWakeFlushActive(w, at)) return false;
        Snapshot s = snapshotAt(w, at, 24.0);
        if (role == TitanPart.PartRole.DEBRIS_HERO) {
            return s.total() < SAFE_TOTAL_CAP && s.debrisTotal() < MAX_DEBRIS_GRIDS;
        }
        return s.total() < DEBRIS_TOTAL_CAP && s.debrisTotal() < MAX_DEBRIS_GRIDS;
    }

    @Nullable
    public static Reservation tryReserveTitan(
            @Nullable World w, Vector3d pos, double extent, int count, String tag) {
        purgeExpired();
        if (count <= 0) return null;
        Snapshot s = snapshotAt(w, pos, extent);
        if (s.total() + count > SAFE_TOTAL_CAP) return null;
        Reservation r =
                new Reservation(
                        nextResId++,
                        w,
                        pos,
                        extent,
                        count,
                        tag,
                        TitanEngine.ticks + RESERVATION_TTL_TICKS);
        reservations.add(r);
        return r;
    }

    public static void refreshReservation(@Nullable Reservation r) {
        if (r != null && !r.released) r.expiresTick = TitanEngine.ticks + RESERVATION_TTL_TICKS;
    }

    public static void releaseReservation(@Nullable Reservation r) {
        if (r == null) return;
        r.released = true;
        r.remaining = 0;
        reservations.remove(r);
    }

    public static boolean consumeReservation(@Nullable World w, Vector3d pos) {
        purgeExpired();
        for (Reservation r : reservations) {
            if (r.released || r.remaining <= 0) continue;
            if (w != null && r.world != null && r.world != w) continue;
            double rad = Math.max(48.0, r.extent + 48.0);
            if (r.pos.distanceSquared(pos) <= rad * rad) {
                r.remaining--;
                if (r.remaining <= 0) r.released = true;
                return true;
            }
        }
        return false;
    }

    static boolean allowUnreservedPart(@Nullable World w, Vector3d pos, TitanPart.PartRole role) {
        if (role == TitanPart.PartRole.TITAN_CORE) return true;
        Snapshot s = snapshotAt(w, pos, 24.0);
        if (role == TitanPart.PartRole.DEBRIS_HERO || role == TitanPart.PartRole.TITAN_TRANSIENT) {
            return s.total() < SAFE_TOTAL_CAP;
        }
        return s.total() < DEBRIS_TOTAL_CAP;
    }

    public static void requestFlushForWake(World w, Vector3d pos, int neededGrids) {
        wakeFlushWorld = w;
        wakeFlushPos.set(pos);
        wakeFlushNeeded = neededGrids;
        wakeFlushUntilTick = TitanEngine.ticks + 120;
        retireOneDebris(w, true);
    }

    static boolean isWakeFlushActive(@Nullable World w, @Nullable Vector3d at) {
        purgeExpired();
        if (wakeFlushUntilTick < 0) return false;
        if (w != null && wakeFlushWorld != null && wakeFlushWorld != w) return false;
        if (at == null) return true;
        return wakeFlushPos.distanceSquared(at) <= 260.0 * 260.0;
    }

    static void maintain(World w) {
        purgeExpired();
        if (w == null || TitanEngine.ticks - lastMaintainTick < 5) return;
        lastMaintainTick = TitanEngine.ticks;
        boolean hard = isWakeFlushActive(w, null);
        Snapshot s = snapshot(w);
        if (hard && s.total() + wakeFlushNeeded > SAFE_TOTAL_CAP) {
            retireOneDebris(w, true);
            return;
        }
        if (s.total() >= DEBRIS_TOTAL_CAP - 1
                || (s.debrisTotal() > 0 && availableDebrisSlots(w) <= 2)) {
            retireOneDebris(w, s.total() >= SAFE_TOTAL_CAP - 1);
        }
    }

    public static boolean retireOneDebris(World w, boolean urgent) {
        if (DebrisPhysicsManager.retireBestDebris(w, urgent)) return true;
        return false;
    }

    public static String format(World w) {
        Snapshot s = snapshot(w);
        return "grids="
                + s.total()
                + "/"
                + SAFE_TOTAL_CAP
                + " (titan="
                + s.titanParts
                + " trans="
                + s.transientParts
                + " debris="
                + s.activeDebris
                + " settling="
                + s.settlingGrids
                + " removing="
                + s.pendingRemovals
                + " grace="
                + s.graceRemovals
                + " res="
                + s.reservedGrids
                + ")"
                + " tier2="
                + BlockEntityPool.count(w)
                + "/"
                + BlockEntityPool.POOL_CAP;
    }

    public static Snapshot evaluateOffline(
            List<Viewer> viewers,
            List<Vector3d> partPos,
            List<TitanPart.PartRole> partRoles,
            List<Vector3d> removalPos,
            List<Vector3d> gracePos,
            List<Reservation> resList,
            @Nullable Vector3d at,
            double extent) {
        if (viewers.isEmpty()) return new Snapshot(0, 0, 0, 0, 0, 0, 0);
        Snapshot worst = null;
        for (Viewer v : viewers) {
            if (at != null && !v.covers(at.x, at.z, extent)) continue;
            int titan = 0, trans = 0, debris = 0, rem = 0, grace = 0, res = 0;
            for (int i = 0; i < partPos.size(); i++) {
                Vector3d p = partPos.get(i);
                if (!v.covers(p.x, p.z, 32.0)) continue;
                TitanPart.PartRole role = partRoles.get(i);
                if (role == TitanPart.PartRole.DEBRIS_HERO
                        || role == TitanPart.PartRole.DEBRIS_STANDARD) debris++;
                else if (role == TitanPart.PartRole.TITAN_TRANSIENT) trans++;
                else titan++;
            }
            for (Vector3d p : removalPos) if (v.covers(p.x, p.z, 32.0)) rem++;
            for (Vector3d p : gracePos) if (v.covers(p.x, p.z, 32.0)) grace++;
            for (Reservation r : resList)
                if (!r.released && r.remaining > 0 && v.covers(r.pos.x, r.pos.z, r.extent))
                    res += r.remaining;
            Snapshot s = new Snapshot(titan, trans, debris, 0, rem, grace, res);
            if (worst == null || s.total() > worst.total()) worst = s;
        }
        return worst != null ? worst : new Snapshot(0, 0, 0, 0, 0, 0, 0);
    }
}
