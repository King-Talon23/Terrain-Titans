package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.DestructibleTerrain.*;
import static com.kingtalon23.titans.physics.TerrainFracturePlanner.*;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;

import javax.annotation.Nullable;

public final class StructuralMechanicsSolver {
    public static final int MIN_TOPPLE_BLOCKS = 4;

    public static final int MAX_TOPPLE_BLOCKS = 340;

    static final int FAIL_RESIST = 0, FAIL_OVERTURN = 1, FAIL_BREACH = 2, FAIL_SHATTER_TOPPLE = 3;

    record FailureDecision(
            int mode,
            double tipOmega,
            double pushSpeed,
            double leverArm,
            double overturningRatio) {}

    static FailureDecision evaluateStructureFailure(
            int totalBlocks,
            int baseArea,
            double baseDepthAlongImpact,
            double baseWidthPerp,
            int height,
            double leverArm,
            double lateralForce,
            double verticalForce,
            MaterialProps props,
            double matDensity,
            boolean isWideAnchored) {
        double effLever = Math.max(0.75, leverArm);
        double depth = Math.max(1.0, baseDepthAlongImpact);
        double width = Math.max(1.0, baseWidthPerp);
        double fill = Math.min(1.0, Math.max(1, baseArea) / Math.max(1.0, depth * width));
        double effBaseDepth = Math.max(0.85, depth * Math.sqrt(fill));

        double structMass = Math.max(1.0, totalBlocks) * Math.max(0.4, matDensity);
        double tauGravity = structMass * 0.42 * (effBaseDepth * 0.5);
        double tauBond = Math.max(1, baseArea) * effBaseDepth * props.shearStrength() * 0.16;
        double tauResist = Math.max(2.0, tauGravity + tauBond);
        double tauApplied = lateralForce * effLever;
        double ratio = tauApplied / tauResist;

        double effWall = Math.max(1.0, depth * fill * fill);
        double localShearNeeded = props.shearStrength() * (0.34 + 0.14 * Math.min(4.0, effWall));
        double peakForce = Math.max(lateralForce, verticalForce);

        if (isWideAnchored || totalBlocks > MAX_TOPPLE_BLOCKS) {
            if (peakForce < localShearNeeded) {
                return new FailureDecision(FAIL_RESIST, 0, 0, effLever, ratio);
            }
            return new FailureDecision(FAIL_BREACH, 0, 0, effLever, ratio);
        }

        boolean lateralDominant = lateralForce >= verticalForce * 0.65 && lateralForce > 0.5;
        if (lateralDominant && ratio >= 1.0 && depth <= 5.0 && height >= 2) {
            double tipOmega =
                    KinematicRig.clamp(
                            Math.sqrt(ratio) * (2.2 / Math.sqrt(Math.max(1.0, height * 0.45))),
                            0.9,
                            4.2);
            double pushSpeed = KinematicRig.clamp(Math.sqrt(ratio) * 1.25, 0.8, 5.0);
            if (ratio >= 4.2 && totalBlocks >= 60 && props.shearStrength() >= 6.0) {
                return new FailureDecision(
                        FAIL_SHATTER_TOPPLE, tipOmega, pushSpeed, effLever, ratio);
            }
            return new FailureDecision(FAIL_OVERTURN, tipOmega, pushSpeed, effLever, ratio);
        }

        if (peakForce >= localShearNeeded) {
            return new FailureDecision(FAIL_BREACH, 0, 0, effLever, ratio);
        }
        return new FailureDecision(FAIL_RESIST, 0, 0, effLever, ratio);
    }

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
