package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.DestructibleTerrain.*;
import static com.kingtalon23.titans.physics.TerrainFracturePlanner.*;

import com.kingtalon23.titans.body.TitanBody;

import javax.annotation.Nullable;

public final class StructuralMechanicsSolver {
    record MaterialProps(
            double compressiveYield,
            double shearStrength,
            int maxOverhang,
            double recoilFactor,
            boolean compactable) {}

    static MaterialProps materialProps(BreakMaterial m) {
        return switch (m) {
            case FOLIAGE -> new MaterialProps(1.0, 2.0, 4, 0.0, false);
            case SNOW -> new MaterialProps(6.0, 5.0, 1, 0.05, true);
            case SAND -> new MaterialProps(8.5, 7.0, 1, 0.08, true);
            case SOIL -> new MaterialProps(10.0, 9.0, 1, 0.10, true);
            case GLASS -> new MaterialProps(4.0, 4.5, 1, 0.05, false);
            case ICE -> new MaterialProps(14.0, 10.5, 2, 0.25, false);
            case BRANCH, PLANK -> new MaterialProps(12.0, 9.5, 4, 0.14, false);
            case TIMBER -> new MaterialProps(15.0, 12.0, 4, 0.18, false);
            case HARDWOOD -> new MaterialProps(18.0, 14.0, 5, 0.22, false);
            case SANDSTONE -> new MaterialProps(18.0, 14.5, 2, 0.42, false);
            case BRICK -> new MaterialProps(21.0, 16.5, 2, 0.48, false);
            case STONE -> new MaterialProps(25.0, 21.0, 2, 0.72, false);
            case GRANITE, BASALT -> new MaterialProps(32.0, 26.0, 2, 0.88, false);
            case METAL -> new MaterialProps(45.0, 36.0, 5, 0.95, false);
        };
    }

    public static double materialDensity(@Nullable TitanBody k) {
        if (k == null || k.shape == null) return 1.0;
        return switch (k.shape.kind.id()) {
            case "sloth" -> 0.22;
            case "bear", "frostbear", "redwood", "mantis", "stag", "hedgehog", "porcupine" -> 0.78;
            case "sandmole", "toad", "magmatoad", "seal", "whale", "kraken" -> 0.92;
            default -> 1.22;
        };
    }

    static double computeForce(int attachedBlocks, double density, double speed) {
        double mass = Math.max(0.15, attachedBlocks / 3500.0) * density;
        return mass * Math.max(0.0, speed);
    }

    static int groundResponse(double force, boolean softSurface) {
        if (force < 7.0) return 0;
        if (force < 20.0) return 1;
        if (force < 55.0) return softSurface ? 2 : 1;
        return force >= 120.0 ? 4 : 3;
    }

    private StructuralMechanicsSolver() {}
}
