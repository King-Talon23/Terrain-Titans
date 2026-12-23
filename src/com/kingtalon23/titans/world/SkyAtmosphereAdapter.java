package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class SkyAtmosphereAdapter implements TitanBody.Sky {
    private final World w;

    public SkyAtmosphereAdapter(World w) {
        this.w = w;
    }

    @Override
    public void column(int x, int z, int from, int to, double[] out) {
        out[0] = out[1] = Double.NaN;
        BlockSection in = null;
        for (int y = from; y >= to; y--) {
            if (y == from || (y & 31) == 31) {
                Ref<ChunkStore> r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                in =
                        r == null || !r.isValid()
                                ? null
                                : r.getStore().getComponent(r, BlockSection.getComponentType());
                if (in == null || in.isSolidAir()) {
                    y = y & ~31;
                    continue;
                }
            }
            int id = in.get(x, y, z);
            if (!TitanEngine.isSolid(id)) continue;
            if (Double.isNaN(out[1])) out[1] = y + 1;
            String n = TitanEngine.blockName(id);
            if (n.startsWith("Wood_") || n.startsWith("Plant_")) continue;
            out[0] = y + 1;
            return;
        }
    }

    private static final java.util.regex.Pattern MADE =
            java.util.regex.Pattern.compile(
                    "Brick|Plank|Cobble|Beam|Roof|Tile|Polished|Smooth|Decorative|Ornate|Pillar|Stairs|Half|Village|Cloth|Furniture|Metal|Glass");

    public static boolean made(String name) {
        return MADE.matcher(name).find();
    }

    private WorldTimeResource time() {
        return w.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
    }

    @Override
    public boolean night() {
        double d = time().getDayProgress();
        return d < 0.2 || d > 0.81;
    }

    @Override
    @Nullable
    public Vector3d light() {
        if (night()) return null;
        Vector3d v = new Vector3d(time().getSunDirection());
        return v.y < -0.05 ? v : null;
    }
}
