package com.kingtalon23.titans.core;

import static com.kingtalon23.titans.core.TitanEngine.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGrid;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.FootContactSolver;
import com.kingtalon23.titans.physics.StructuralJoint;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleeperRecord;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

public final class TitanPart {
    public enum State {
        SPAWNING,
        HOVER,
        ATTACHED,
        FALLING,
        SETTLED
    }

    public enum PartRole {
        TITAN_CORE,
        TITAN_TRANSIENT,
        DEBRIS_HERO,
        DEBRIS_STANDARD
    }

    static PartRole inferRole(String name, @Nullable TitanPart parent, int blockCount) {
        if (parent != null) return PartRole.TITAN_CORE;
        if (name == null) return PartRole.TITAN_CORE;
        if (name.startsWith("dtv2_")
                || name.startsWith("broken")
                || name.startsWith("felled")
                || name.startsWith("kicked")
                || name.startsWith("woke")
                || name.startsWith("snapped")
                || name.startsWith("voidshard")
                || name.startsWith("voidshed")
                || name.startsWith("stone")
                || name.startsWith("scree")
                || name.startsWith("pinlog")
                || name.startsWith("pinslab")) {
            return blockCount >= 24 ? PartRole.DEBRIS_HERO : PartRole.DEBRIS_STANDARD;
        }
        if (name.contains(".slab")
                || name.contains(".clod")
                || name.startsWith("stream")
                || name.startsWith("thrown")) {
            return PartRole.TITAN_TRANSIENT;
        }
        return PartRole.TITAN_CORE;
    }

    public record Cell(int x, int y, int z, int id, int rot, int filler) {
        public Cell(int x, int y, int z, int id) {
            this(x, y, z, id, 0, 0);
        }
    }

    public interface Moved {
        void pose(float dt);
    }

    public FootContactSolver sole;
    public final String name;
    public final TitanPart parent;
    public final Vector3d offset;
    public final Quaterniond localRot = new Quaterniond();
    public final Quaterniond restRot = new Quaterniond();
    public final Vector3d pivot;
    public final List<Cell> blocks;
    public final List<Vector3i> neck;
    public final List<TitanPart> children = new ArrayList<>();
    public String className;
    public boolean corrupted;
    public State state = State.SPAWNING;
    public PartRole role = PartRole.TITAN_CORE;
    @Nullable World ownerWorld;
    public long createdTick;
    public long lastCombatTick = -10000;
    public ChunkGrid grid;
    Ref<ChunkStore> gridRef;
    public final Map<Long, Ref<ChunkStore>> sections = new HashMap<>();
    public int cx = 1, cy = 1, cz = 1;
    public Ref<EntityStore> entity;
    public final Vector3d pos = new Vector3d();
    public final Quaterniond rot = new Quaterniond();
    public final Vector3d previousPos = new Vector3d();
    public final Quaterniond previousRot = new Quaterniond();
    public final java.util.Set<Long> releasing = new java.util.HashSet<>();
    public double poseInterval;
    public double vy;
    public int fallTicks;
    @Nullable public Instant lastHit;
    boolean healing;
    public List<Vector3i> ball = List.of();
    @Nullable public Moved waking;
    boolean stood;
    @Nullable public SleeperRecord lid;
    @Nullable public RestingBedController bed;
    @Nullable public TitanBody walker;
    public boolean walkerHeld;
    @Nullable public Ref<EntityStore> following;
    @Nullable public InteriorRoomManager room;
    public List<Vector3i> heart = List.of();
    List<List<Vector3i>> voidShards = List.of();
    @Nullable public Ref<EntityStore> striker;
    @Nullable public volatile StructuralJoint joint;
    volatile int born = -1, solids;
    boolean loose;
    int carries = -1, tearsAt = -1;
    int tears;
    @Nullable Vector3d hangs;
    public float pool = 1;
    @Nullable Ref<EntityStore> killer;
    @Nullable public TitanCombatController fight;
    @Nullable public DebrisPhysicsManager dying;
    public List<DebrisSnapshotManager.Stand> stands = List.of();
    public boolean marked;

    public boolean isHeart(int x, int y, int z) {
        for (Vector3i c : heart) if (c.x == x && c.y == y && c.z == z) return true;
        return false;
    }

    float poolHp() {
        return TitanHealthConfig.size(className).pool();
    }

    float hpAt(String blockId) {
        return TitanHealthConfig.tableHp(blockId) * multiplier();
    }

    public String settledInfo = "";

    TitanPart(
            String name,
            TitanPart parent,
            Vector3d offset,
            Vector3d pivot,
            List<Cell> blocks,
            List<Vector3i> neck,
            String className) {
        this.name = name;
        this.parent = parent;
        this.offset = offset;
        this.pivot = pivot;
        this.blocks = blocks;
        this.neck = neck;
        this.className = className;
        if (parent != null) parent.children.add(this);
    }

    String gridId() {
        if (grid == null) return "-";
        try {
            return String.valueOf(grid.getNetworkId());
        } catch (RuntimeException e) {
            return "?";
        }
    }

    @Nullable
    public Ref<ChunkStore> sectionAt(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0) return null;
        Ref<ChunkStore> r = sections.get(key(x >> 5, y >> 5, z >> 5));
        return r == null || !r.isValid() ? null : r;
    }

    public int blockAt(int x, int y, int z) {
        Ref<ChunkStore> s = sectionAt(x, y, z);
        if (s == null) return 0;
        BlockSection bs = s.getStore().getComponent(s, BlockSection.getComponentType());
        return bs == null ? 0 : bs.get(x, y, z);
    }

    public float multiplier() {
        return TitanHealthConfig.classes.getOrDefault(className, 1f);
    }

    public static long key(int sx, int sy, int sz) {
        return ((long) sx << 42) | ((long) sy << 21) | sz;
    }
}
