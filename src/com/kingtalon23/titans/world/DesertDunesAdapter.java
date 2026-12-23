package com.kingtalon23.titans.world;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class DesertDunesAdapter implements TitanBody.Water {
    private static final int UP = 60, DOWN = 90, DEEP = 160;
    private static final Pattern SANDY =
            Pattern.compile(
                    "^(Soil_Sand(_White|_Red|_Ashen)?|Soil_Gravel_Sand(_White|_Red)?|Rock_Sandstone(_White|_Red)?)$");
    private static final Pattern LOOSE =
            Pattern.compile("^(Soil_Sand(_White|_Red|_Ashen)?|Soil_Gravel_Sand(_White|_Red)?)$");
    private static final Pattern LIGHT = Pattern.compile("^(Plant_|Deco_Bone|Rubble_)");
    private static final Pattern ICY =
            Pattern.compile("^(Soil_Snow|Rock_Ice|Rock_Ice_Permafrost|Soil_Pebbles_Frozen)$");
    private static final Pattern ICY_LIGHT =
            Pattern.compile(
                    "^(Plant_|Deco_|Rubble_|Rock_Ice_Icicles|Rock_Ice_Stalactite|Rock_Crystal_[A-Za-z]+_(Small|Medium|Large)$|Soil_Snow_Half)");
    private static final Map<Integer, Byte> sort = new ConcurrentHashMap<>(),
            sortIce = new ConcurrentHashMap<>();

    public static byte of(int id) {
        if (id == 0) return 0;
        if (id < 0) return 4;
        return sort.computeIfAbsent(
                id,
                i -> {
                    String n = TitanEngine.blockName(i);
                    return n == null
                            ? 4
                            : LOOSE.matcher(n).matches()
                                    ? (byte) 1
                                    : SANDY.matcher(n).matches()
                                            ? (byte) 2
                                            : LIGHT.matcher(n).find() ? (byte) 3 : (byte) 4;
                });
    }

    static boolean sandy(int id) {
        byte b = of(id);
        return b == 1 || b == 2;
    }

    public static byte of(int id, boolean ice) {
        if (!ice) return of(id);
        if (id == 0) return 0;
        if (id < 0) return 4;
        return sortIce.computeIfAbsent(
                id,
                i -> {
                    String n = TitanEngine.blockName(i);
                    return n == null
                            ? 4
                            : ICY.matcher(n).matches()
                                    ? (byte) 1
                                    : ICY_LIGHT.matcher(n).find() ? (byte) 3 : (byte) 4;
                });
    }

    private final World w;
    private final SleepingTitanManager.Eye eye;
    final boolean ice;

    public DesertDunesAdapter(World w) {
        this(w, false);
    }

    public DesertDunesAdapter(World w, boolean ice) {
        this.w = w;
        this.ice = ice;
        eye = new SleepingTitanManager.Eye(w);
    }

    private int at(int x, int y, int z) {
        return eye.at(x, y, z) ? eye.blocks.get(x, y, z) : Integer.MIN_VALUE;
    }

    public double top(int x, int z, int near, boolean[] sand) {
        for (int y = near + UP; y > near - DOWN; y--) {
            int id = at(x, y, z);
            if (id == Integer.MIN_VALUE) return Double.NaN;
            byte b = of(id, ice);
            if (b == 0 || b == 3) continue;
            sand[0] = b == 1 || b == 2;
            return y + 1;
        }
        return Double.NaN;
    }

    @Override
    public double surface(double x, double z, double near) {
        boolean[] s = new boolean[1];
        double t = top((int) Math.floor(x), (int) Math.floor(z), (int) Math.floor(near), s);
        return s[0] ? t : Double.NaN;
    }

    @Override
    public double floor(double x, double z, double near) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        boolean[] s = new boolean[1];
        double t = top(bx, bz, (int) Math.floor(near), s);
        if (Double.isNaN(t) || !s[0]) return t;
        int open = 0;
        for (int y = (int) t - 1, i = 0; i < DEEP; y--, i++) {
            int id = at(bx, y, bz);
            if (id == Integer.MIN_VALUE) return y + 1;
            byte b = of(id, ice);
            if (b == 0 || b == 3) {
                if (++open >= 14) return y + open;
            } else {
                open = 0;
            }
        }
        return t - DEEP;
    }

    public static final class Flat implements TitanBody.Water {
        public static final double LEVEL = 1000;
        final TitanBody.Water real;
        public double near = Double.NaN;
        private double lx = Double.NaN, lz, ls, lf;

        public Flat(TitanBody.Water real) {
            this.real = real;
        }

        private void look(double x, double z) {
            if (x == lx && z == lz) return;
            lx = x;
            lz = z;
            ls = real.surface(x, z, near);
            lf = Double.isNaN(ls) ? Double.NaN : real.floor(x, z, near);
        }

        @Override
        public double surface(double x, double z, double n) {
            if (Double.isNaN(near)) return Double.NaN;
            look(x, z);
            return Double.isNaN(ls) ? Double.NaN : LEVEL;
        }

        @Override
        public double floor(double x, double z, double n) {
            if (Double.isNaN(near)) return Double.NaN;
            look(x, z);
            return Double.isNaN(ls) || Double.isNaN(lf) ? Double.NaN : LEVEL - (ls - lf);
        }

        @Override
        public boolean soft(double x, double z, double y) {
            return true;
        }
    }

    @Override
    public boolean soft(double x, double z, double y) {
        return true;
    }
}
