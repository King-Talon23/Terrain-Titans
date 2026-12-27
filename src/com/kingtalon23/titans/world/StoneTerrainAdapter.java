package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.physics.DestructibleTerrain;
import com.kingtalon23.titans.physics.TerrainImpactHandler;
import com.kingtalon23.titans.shape.TitanShape;

import java.util.HashMap;
import java.util.Map;

public final class StoneTerrainAdapter implements TitanBody.Rock {
    private final World w;
    private final Map<Integer, Boolean> holds = new HashMap<>();
    private long tick = -1, last = Long.MIN_VALUE;
    private final Map<Long, BlockSection> known = new HashMap<>();
    private BlockSection in;
    private final Map<Long, FluidSection> fluids = new HashMap<>();
    private final TitanPart owner;
    private long nextPush;

    public StoneTerrainAdapter(World w) {
        this(w, null);
    }

    public StoneTerrainAdapter(World w, TitanPart owner) {
        this.w = w;
        this.owner = owner;
    }

    @Override
    public boolean canPushTree() {
        return owner != null
                && owner.walker != null
                && (owner.walker.heavyCrusher() || "brute".equals(owner.walker.shape.cls));
    }

    @Override
    public boolean obstacle(int x, int y, int z) {
        if (DestructibleTerrain.isPending(w, x, y, z)) return false;
        int state = at(x, y, z);
        if (state == 1
                && owner != null
                && owner.walker != null
                && owner.walker.heavyCrusher()
                && in != null) {
            String nm = TitanEngine.blockName(in.get(x, y, z));
            if ((nm.startsWith("Rock_Ice") || nm.startsWith("Ice_"))
                    && (wet(x, y - 1, z) || wet(x, y - 2, z))) {
                return false;
            }
        }
        return state == 1
                || state == 0
                        && in != null
                        && TerrainImpactHandler.sort(in.get(x, y, z)) == TerrainImpactHandler.WOOD;
    }

    @Override
    public void push(int x, int y, int z, double dx, double dz) {
        if (owner == null || TitanEngine.ticks < nextPush) return;
        nextPush = TitanEngine.ticks + 1;
        SafeExecutor.on(
                w,
                () -> {
                    if (!DestructibleTerrain.pushObstacle(w, owner, x, y, z, dx, dz)) {
                        TerrainImpactHandler.press(w, owner, x, y, z, dx, dz);
                    }
                });
    }

    @Override
    public boolean wet(int x, int y, int z) {
        if (tick != TitanEngine.ticks) {
            tick = TitanEngine.ticks;
            known.clear();
            fluids.clear();
            last = Long.MIN_VALUE;
        }
        long k = TitanShape.key(x >> 5, y >> 5, z >> 5);
        FluidSection f = fluids.get(k);
        if (f == null && !fluids.containsKey(k)) {
            Ref<ChunkStore> r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
            f =
                    r == null || !r.isValid()
                            ? null
                            : r.getStore().getComponent(r, FluidSection.getComponentType());
            fluids.put(k, f);
        }
        return f != null && f.getFluidId(x, y, z) > 0;
    }

    @Override
    public boolean hot(int x, int y, int z) {
        if (!wet(x, y, z)) return false;
        FluidSection f = fluids.get(TitanShape.key(x >> 5, y >> 5, z >> 5));
        return f != null && !OceanWaterAdapter.water(f.getFluidId(x, y, z));
    }

    @Override
    public int at(int x, int y, int z) {
        if (DestructibleTerrain.isPending(w, x, y, z)) return 0;
        if (tick != TitanEngine.ticks) {
            tick = TitanEngine.ticks;
            known.clear();
            fluids.clear();
            last = Long.MIN_VALUE;
        }
        long k = TitanShape.key(x >> 5, y >> 5, z >> 5);
        if (k != last) {
            last = k;
            in = known.get(k);
            if (in == null && !known.containsKey(k)) {
                Ref<ChunkStore> r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                in =
                        r == null || !r.isValid()
                                ? null
                                : r.getStore().getComponent(r, BlockSection.getComponentType());
                known.put(k, in);
            }
        }
        if (in == null) return -1;
        int id = in.get(x, y, z);
        return id > 0
                        && holds.computeIfAbsent(
                                id,
                                i -> {
                                    if (!TitanEngine.isSolid(i)) return false;
                                    String n = TitanEngine.blockName(i);
                                    return !n.startsWith("Wood_") && !n.startsWith("Plant_");
                                })
                ? 1
                : 0;
    }
}
