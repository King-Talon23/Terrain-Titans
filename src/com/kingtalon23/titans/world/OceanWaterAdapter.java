package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

public final class OceanWaterAdapter implements TitanBody.Water {
    private static final int FAR = 200;
    private static final Map<Integer, Boolean> water = new HashMap<>();
    private final World w;

    public OceanWaterAdapter(World w) {
        this.w = w;
    }

    @Override
    public double floor(double x, double z, double near) {
        return floor(w, (int) Math.floor(x), (int) Math.floor(z), (int) Math.floor(near));
    }

    @Override
    public double surface(double x, double z, double near) {
        return surface(w, (int) Math.floor(x), (int) Math.floor(z), (int) Math.floor(near));
    }

    @Override
    public boolean soft(double x, double z, double y) {
        String n = ground(w, x, z, y);
        return n != null
                && (n.contains("Sand")
                        || n.contains("Gravel")
                        || n.contains("Mud")
                        || n.contains("Clay")
                        || n.startsWith("Soil_"));
    }

    @Nullable
    public static String ground(World w, double x, double z, double y) {
        int id =
                TitanEngine.worldBlock(
                        w, (int) Math.floor(x), (int) Math.floor(y - 0.5), (int) Math.floor(z));
        return id > 0 ? TitanEngine.blockName(id) : null;
    }

    static boolean water(int fluid) {
        return wet(fluid);
    }

    private static synchronized boolean wet(int fluid) {
        if (fluid <= 0) return false;
        return water.computeIfAbsent(
                fluid,
                i -> {
                    Fluid f = Fluid.getAssetMap().getAsset(i);
                    return f != null && f.getId().contains("Water");
                });
    }

    private static Ref<ChunkStore> section(World w, int x, int y, int z) {
        Ref<ChunkStore> r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        return r == null || !r.isValid() ? null : r;
    }

    public static double floor(World w, int x, int z, int near) {
        BlockSection in = null;
        boolean up = false;
        for (int i = 0, y = near; i <= FAR; i++, y += up ? 1 : -1) {
            if (in == null || (y & 31) == (up ? 0 : 31)) {
                Ref<ChunkStore> r = section(w, x, y, z);
                in =
                        r == null
                                ? null
                                : r.getStore().getComponent(r, BlockSection.getComponentType());
                if (in == null) return Double.NaN;
            }
            int id = in.get(x, y, z);
            boolean solid = TitanEngine.isSolid(id);
            if (solid) {
                String n = TitanEngine.blockName(id);
                solid = !n.startsWith("Wood_") && !n.startsWith("Plant_");
            }
            if (up) {
                if (!solid) return y;
            } else if (solid) {
                if (i > 0) return y + 1;
                up = true;
            }
        }
        return near + (up ? FAR : -FAR);
    }

    public static double surface(World w, int x, int z, int near) {
        FluidSection in = null;
        boolean found = false, first = true;
        for (int i = 0, y = near; i <= FAR; i++, y += found ? 1 : -1) {
            if (first || (y & 31) == (found ? 0 : 31)) {
                Ref<ChunkStore> r = section(w, x, y, z);
                if (r == null) return found ? y : Double.NaN;
                in = r.getStore().getComponent(r, FluidSection.getComponentType());
                first = false;
            }
            boolean is = in != null && wet(in.getFluidId(x, y, z));
            if (found) {
                if (!is) return y;
            } else if (is) {
                if (i > 0) return y + 1;
                found = true;
            } else if (i >= 6) return Double.NaN;
        }
        return near + FAR;
    }
}
