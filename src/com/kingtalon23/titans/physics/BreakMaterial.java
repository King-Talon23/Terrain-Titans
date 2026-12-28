package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.core.TitanEngine;

public enum BreakMaterial {
    FOLIAGE(2),
    GLASS(5),
    SNOW(6),
    BRANCH(8),
    SAND(9),
    SOIL(11),
    ICE(12),
    TIMBER(14),
    PLANK(13),
    HARDWOOD(17),
    SANDSTONE(16),
    BRICK(19),
    STONE(23),
    GRANITE(28),
    BASALT(30),
    METAL(36);

    final double speed;

    BreakMaterial(double speed) {
        this.speed = speed;
    }

    double energy() {
        return 0.5 * speed * speed;
    }

    public double relativeDensity() {
        return switch (this) {
            case FOLIAGE -> 0.12;
            case SNOW -> 0.45;
            case BRANCH, PLANK -> 0.8;
            case TIMBER -> 1;
            case ICE -> 0.52;
            case HARDWOOD -> 1.4;
            case SOIL, SAND -> 2.4;
            case BRICK, SANDSTONE -> 3.2;
            case GLASS, STONE, GRANITE -> 4;
            case BASALT -> 4.5;
            case METAL -> 8;
        };
    }

    public boolean fails(double approach) {
        return approach >= speed;
    }

    public static boolean bends(double load, double reach, int section) {
        return load * Math.max(1, reach) > 9 * Math.pow(section, 1.5);
    }

    private static final java.util.Map<Integer, BreakMaterial> cache =
            new java.util.concurrent.ConcurrentHashMap<>();

    static BreakMaterial of(int id) {
        return cache.computeIfAbsent(id, i -> classify(TitanEngine.blockName(i)));
    }

    public static BreakMaterial classify(String id) {
        String n = id.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("leaves") || n.startsWith("plant_")) return FOLIAGE;
        if (n.contains("glass")) return GLASS;
        if (n.startsWith("wood_")) {
            if (n.contains("branch") || n.contains("twig")) return BRANCH;
            if (n.contains("plank")) return PLANK;
            if (n.contains("oak") || n.contains("ebony")) return HARDWOOD;
            return TIMBER;
        }
        if (n.contains("brick")) return BRICK;
        if (n.contains("sandstone")) return SANDSTONE;
        if (n.contains("granite")) return GRANITE;
        if (n.contains("basalt")) return BASALT;
        if (n.contains("metal") || n.startsWith("ore_")) return METAL;
        if (n.contains("snow")) return SNOW;
        if (n.startsWith("ice") || n.contains("_ice")) return ICE;
        if (n.startsWith("soil_")) return n.contains("sand") || n.contains("gravel") ? SAND : SOIL;
        return STONE;
    }
}
