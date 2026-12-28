package com.kingtalon23.titans.physics;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.BlockEntity;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.EntityScaleComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.WorldBlockEditor;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

public final class BlockEntityPool {
    public static final int POOL_CAP = 128;
    private static final int REST_TICKS_TO_BAKE = 45;
    private static final int REST_TICKS_TO_EXPIRE = 180;
    private static final int MAX_CHIP_AGE = 360;
    private static final int MAX_STONE_AGE = 900;

    private static final List<Shard> all = new ArrayList<>();

    private BlockEntityPool() {}

    static final class Shard {
        final World w;
        final String blockTypeKey;
        final int blockId;
        final float scale;
        final boolean bakeOnRest;
        final float density;
        final float friction;
        final float restitution;
        final boolean sprayLayer;
        Ref<EntityStore> entity;
        final Vector3d pos = new Vector3d();
        final Quaterniond rot = new Quaterniond();
        final Vector3d vel = new Vector3d();
        final Vector3d angVel = new Vector3d();
        int joltId = -1;
        int ageTicks;
        int restTicks;
        boolean resting;
        boolean dead;

        Shard(
                World w,
                String blockTypeKey,
                int blockId,
                float scale,
                boolean bakeOnRest,
                float density,
                float friction,
                float restitution,
                boolean sprayLayer) {
            this.w = w;
            this.blockTypeKey = blockTypeKey;
            this.blockId = blockId;
            this.scale = scale;
            this.bakeOnRest = bakeOnRest;
            this.density = density;
            this.friction = friction;
            this.restitution = restitution;
            this.sprayLayer = sprayLayer;
        }
    }

    public static boolean any(World w) {
        for (Shard s : all) if (s.w == w && !s.dead) return true;
        return false;
    }

    public static int count(World w) {
        int n = 0;
        for (Shard s : all) if (s.w == w && !s.dead) n++;
        return n;
    }

    static int recommendedBurstCap(World w, int desired) {
        if (desired <= 1) return desired;
        int active = count(w);
        if (active < 40) return desired;
        if (active < 72) return Math.max(3, desired / 2);
        if (active < 100) return Math.max(2, desired / 4);
        return Math.max(1, desired / 6);
    }

    static List<Shard> activeFor(World w) {
        List<Shard> out = new ArrayList<>();
        for (Shard s : all) if (s.w == w && !s.dead) out.add(s);
        return out;
    }

    public static Shard spawn(
            World w,
            Store<EntityStore> es,
            String blockTypeKey,
            int blockId,
            Vector3d pos,
            Quaterniond rot,
            Vector3d vel,
            Vector3d angVel,
            float scale,
            boolean bakeOnRest) {
        if (w == null || es == null || blockTypeKey == null || blockTypeKey.isEmpty()) return null;
        if (count(w) >= POOL_CAP) evictOne(w, es);

        boolean isWood =
                blockTypeKey.contains("Wood_")
                        || blockTypeKey.contains("Log")
                        || blockTypeKey.contains("Plank");
        boolean isIce = blockTypeKey.contains("Ice");
        float density = isIce ? 0.92f : isWood ? 0.65f : 2.2f;
        float friction = isIce ? 0.14f : isWood ? 0.62f : 0.78f;
        float restitution = isIce ? 0.10f : isWood ? 0.14f : 0.08f;
        boolean sprayLayer = scale < 0.90f;

        Shard s =
                new Shard(
                        w,
                        blockTypeKey,
                        blockId,
                        scale,
                        bakeOnRest,
                        density,
                        friction,
                        restitution,
                        sprayLayer);
        s.pos.set(pos);
        s.rot.set(rot).normalize();
        s.vel.set(vel);
        s.angVel.set(angVel);

        Holder<EntityStore> eh = EntityStore.REGISTRY.newHolder();
        eh.addComponent(
                NetworkId.getComponentType(),
                new NetworkId(es.getExternalData().takeNextNetworkId()));
        BlockEntity be = new BlockEntity(blockTypeKey);
        eh.addComponent(BlockEntity.getComponentType(), be);
        eh.addComponent(
                TransformComponent.getComponentType(),
                new TransformComponent(new Vector3d(s.pos), TitanEngine.toRotation3f(s.rot)));
        if (Math.abs(scale - 1.0f) > 0.01f) {
            eh.addComponent(
                    EntityScaleComponent.getComponentType(), new EntityScaleComponent(scale));
        }
        eh.addComponent(
                BoundingBox.getComponentType(),
                new BoundingBox(Box.centeredCube(new Vector3d(0, 0, 0), Math.max(0.5, scale))));
        eh.ensureComponent(UUIDComponent.getComponentType());
        eh.ensureComponent(EntityStore.REGISTRY.getNonSerializedComponentType());

        s.entity = es.addEntity(eh, AddReason.SPAWN);
        if (s.entity == null || !s.entity.isValid()) return null;
        all.add(s);
        return s;
    }

    public static void writeAndMaintain(World w, Store<EntityStore> es) {
        if (all.isEmpty()) return;
        int active = count(w);
        int restBake = active >= 84 ? 12 : active >= 48 ? 24 : REST_TICKS_TO_BAKE;
        int restExpire = active >= 84 ? 30 : active >= 48 ? 75 : REST_TICKS_TO_EXPIRE;
        int maxStone = active >= 84 ? 240 : active >= 48 ? 480 : MAX_STONE_AGE;
        int maxChip = active >= 84 ? 90 : active >= 48 ? 180 : MAX_CHIP_AGE;
        Iterator<Shard> it = all.iterator();
        while (it.hasNext()) {
            Shard s = it.next();
            if (s.w != w) continue;
            if (s.dead || s.entity == null || !s.entity.isValid() || s.pos.y < -20) {
                destroyShard(s, es);
                it.remove();
                continue;
            }
            s.ageTicks++;
            double speedSq = s.vel.lengthSquared();
            double angSq = s.angVel.lengthSquared();
            if (speedSq < 0.06 && angSq < 0.04) {
                s.restTicks++;
                s.resting = true;
            } else {
                s.restTicks = 0;
                s.resting = false;
            }

            if (s.bakeOnRest && (s.restTicks >= restBake || s.ageTicks >= maxStone)) {
                bakeToWorld(s);
                destroyShard(s, es);
                it.remove();
                continue;
            }
            if (!s.bakeOnRest && (s.restTicks >= restExpire || s.ageTicks >= maxChip)) {
                destroyShard(s, es);
                it.remove();
                continue;
            }

            TransformComponent t = es.getComponent(s.entity, TransformComponent.getComponentType());
            if (t != null) {
                t.setPosition(s.pos);
                t.setRotation(TitanEngine.toRotation3f(s.rot));
            }
        }
    }

    private static void bakeToWorld(Shard s) {
        if (s.blockId <= 0) return;
        int bx = (int) Math.floor(s.pos.x);
        int by = (int) Math.floor(s.pos.y);
        int bz = (int) Math.floor(s.pos.z);
        for (int dy = 0; dy <= 3; dy++) {
            int cy = by + dy;
            if (isAir(s.w, bx, cy, bz) && !isAir(s.w, bx, cy - 1, bz)) {
                WorldBlockEditor.setBlockSilent(s.w, bx, cy, bz, s.blockId);
                JoltPhysicsWorld.markDirty(s.w, bx, cy, bz);
                DebrisSettlementHandler.markRubble(s.w, bx, cy, bz, s.blockId);
                return;
            }
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = bx + d[0], nz = bz + d[1];
            for (int dy = 0; dy <= 2; dy++) {
                int cy = by + dy;
                if (isAir(s.w, nx, cy, nz) && !isAir(s.w, nx, cy - 1, nz)) {
                    WorldBlockEditor.setBlockSilent(s.w, nx, cy, nz, s.blockId);
                    JoltPhysicsWorld.markDirty(s.w, nx, cy, nz);
                    DebrisSettlementHandler.markRubble(s.w, nx, cy, nz, s.blockId);
                    return;
                }
            }
        }
    }

    private static boolean isAir(World w, int x, int y, int z) {
        Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        if (sec == null || !sec.isValid()) return false;
        BlockSection bs = sec.getStore().getComponent(sec, BlockSection.getComponentType());
        return bs != null && bs.get(x, y, z) <= 0;
    }

    private static void evictOne(World w, Store<EntityStore> es) {
        Shard victim = null;
        for (Shard s : all) {
            if (s.w != w || s.dead) continue;
            if (victim == null) {
                victim = s;
                continue;
            }
            int scoreV =
                    (!victim.bakeOnRest ? 1000 : 0) + (victim.resting ? 500 : 0) + victim.ageTicks;
            int scoreS = (!s.bakeOnRest ? 1000 : 0) + (s.resting ? 500 : 0) + s.ageTicks;
            if (scoreS > scoreV) victim = s;
        }
        if (victim != null) {
            if (victim.bakeOnRest && (victim.resting || victim.vel.lengthSquared() < 1.5))
                bakeToWorld(victim);
            destroyShard(victim, es);
            all.remove(victim);
        }
    }

    private static void destroyShard(Shard s, Store<EntityStore> es) {
        s.dead = true;
        if (s.joltId != -1) {
            if (JoltPhysicsWorld.isAvailable()) JoltPhysicsWorld.forWorld(s.w).removeShardBody(s);
            s.joltId = -1;
        }
        if (s.entity != null && s.entity.isValid()) {
            es.removeEntity(s.entity, RemoveReason.REMOVE);
        }
        s.entity = null;
    }

    public static void clear(World w, Store<EntityStore> es) {
        Iterator<Shard> it = all.iterator();
        while (it.hasNext()) {
            Shard s = it.next();
            if (s.w != w) continue;
            destroyShard(s, es);
            it.remove();
        }
    }

    public static void closed(World w) {
        all.removeIf(s -> s.w == w);
    }

    public static void spawnTestShower(
            World w, Store<EntityStore> es, Vector3d center, Consumer<String> reply) {
        String[] types = {
            "Rock_Sandstone", "Rock_Sandstone_Red", "Wood_Oak_Trunk_Full", "Rock_Stone"
        };
        Random rng = new Random(4242L);
        int spawned = 0;
        for (int i = 0; i < 40; i++) {
            String key = types[i % types.length];
            int bid = BlockType.getAssetMap().getIndex(key);
            if (bid <= 0) continue;
            boolean fullStone = i < 24;
            float sc = fullStone ? 1.0f : (0.55f + rng.nextFloat() * 0.25f);
            double ang = (i / 40.0) * Math.PI * 2.0 + rng.nextDouble() * 0.4;
            double rad = 1.5 + rng.nextDouble() * 5.5;
            Vector3d p =
                    new Vector3d(
                            center.x + Math.cos(ang) * rad,
                            center.y + 8.0 + (i % 6) * 2.2,
                            center.z + Math.sin(ang) * rad);
            Quaterniond q =
                    new Quaterniond()
                            .rotationXYZ(
                                    rng.nextDouble() * 6.28,
                                    rng.nextDouble() * 6.28,
                                    rng.nextDouble() * 6.28);
            Vector3d v =
                    new Vector3d(
                            (rng.nextDouble() - 0.5) * 7.0,
                            2.0 + rng.nextDouble() * 4.0,
                            (rng.nextDouble() - 0.5) * 7.0);
            Vector3d av =
                    new Vector3d(
                            (rng.nextDouble() - 0.5) * 6.0,
                            (rng.nextDouble() - 0.5) * 6.0,
                            (rng.nextDouble() - 0.5) * 6.0);
            if (spawn(w, es, key, bid, p, q, v, av, sc, fullStone) != null) spawned++;
        }
        String msg =
                "Spawned " + spawned + " Tier-2 BlockEntity shards | " + ChunkGridBudget.format(w);
        TitanEngine.log("TESTBLOCKENTITY " + msg);
        reply.accept(msg);
    }
}
