package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.TitanShape;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

public final class StructuralMechanicsSolver {
    public static final int MIN_TOPPLE_BLOCKS = 4;
    public static final int MAX_TOPPLE_BLOCKS = 700;
    public static final int FAIL_RESIST = 0,
            FAIL_OVERTURN = 1,
            FAIL_BREACH = 2,
            FAIL_SHATTER_TOPPLE = 3;
    private static final double[] LEAD_FRACS = {0.33, 0.66, 1.0};

    public record FailureDecision(
            int mode,
            double tipOmega,
            double pushSpeed,
            double leverArm,
            double overturningRatio) {}

    public static FailureDecision evaluateStructureFailure(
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
        boolean thinOrHollow = fill < 0.55 || depth <= 2.5;
        double localShearNeeded =
                thinOrHollow
                        ? props.shearStrength() * (0.24 + 0.08 * Math.min(2.5, effWall))
                        : props.shearStrength() * (0.34 + 0.14 * Math.min(4.0, effWall));
        double peakForce = Math.hypot(lateralForce, verticalForce);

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

    public static int countFoundationPiers(Set<Long> baseFootprintXZ) {
        if (baseFootprintXZ == null || baseFootprintXZ.isEmpty()) return 0;
        Set<Long> visited = new HashSet<>(baseFootprintXZ.size() * 2);
        ArrayDeque<Long> q = new ArrayDeque<>();
        int piers = 0;
        for (long start : baseFootprintXZ) {
            if (!visited.add(start)) continue;
            piers++;
            q.add(start);
            while (!q.isEmpty()) {
                long cur = q.poll();
                int cx = TitanShape.kx(cur), cz = TitanShape.kz(cur);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        long nk = TitanShape.key(cx + dx, 0, cz + dz);
                        if (baseFootprintXZ.contains(nk) && visited.add(nk)) q.add(nk);
                    }
                }
            }
        }
        return piers;
    }

    public static boolean shouldPancakeCrush(
            int compSize,
            int baseArea,
            double baseDepth,
            double baseWidth,
            double impactForce,
            MaterialProps props,
            FailureDecision fd) {
        if (fd.mode() != FAIL_BREACH) return false;
        double fill =
                Math.min(
                        1.0,
                        Math.max(1, baseArea)
                                / Math.max(
                                        1.0, Math.max(1.0, baseDepth) * Math.max(1.0, baseWidth)));
        int maxBlocks = fill < 0.65 ? MAX_TOPPLE_BLOCKS : 200;
        double shearFactor = fill < 0.65 ? 0.40 : 0.45;
        return compSize <= maxBlocks && impactForce >= props.shearStrength() * shearFactor;
    }

    public static boolean shouldBreakThinIce(
            int iceThickness, boolean waterOrAirBelow, double footForce) {
        return waterOrAirBelow
                && iceThickness >= 1
                && iceThickness <= 3
                && footForce >= 4.0 * iceThickness;
    }

    public static boolean shouldCollapseCaveRoof(
            int crustThickness, int cavernDepthBelow, double footForce) {
        return footForce >= 10.0
                && crustThickness >= 1
                && crustThickness <= 2
                && cavernDepthBelow >= 4;
    }

    public static int[] findDisplacementRim(
            int x,
            int y,
            int z,
            double cx,
            double cz,
            double rad,
            TerrainFracturePlanner.BlockQuery q) {
        double ox = (x + 0.5) - cx, oz = (z + 0.5) - cz;
        double len = Math.hypot(ox, oz);
        if (len < 1e-4) {
            ox = 1.0;
            oz = 0.0;
        } else {
            ox /= len;
            oz /= len;
        }
        double px = -oz, pz = ox;
        double[] dists = {rad + 0.85, rad + 1.65, rad + 2.45};
        int[] lats = {0, 1, -1};
        for (double d : dists) {
            for (int lat : lats) {
                int rx = (int) Math.floor(cx + ox * d + px * lat);
                int rz = (int) Math.floor(cz + oz * d + pz * lat);
                if (rx == x && rz == z) continue;
                for (int ry = y + 2; ry >= y - 2; ry--) {
                    if (q.kind(rx, ry, rz) == TerrainFracturePlanner.KIND_AIR
                            && q.kind(rx, ry - 1, rz) != TerrainFracturePlanner.KIND_AIR) {
                        return new int[] {rx, ry, rz};
                    }
                }
            }
        }
        return null;
    }

    public static int probeThinCaveRoofThickness(
            int x, int topY, int z, TerrainFracturePlanner.BlockQuery q, double footForce) {
        int k0 = q.kind(x, topY, z);
        if (footForce < 10.0
                || (k0 != TerrainFracturePlanner.KIND_GROUND
                        && k0 != TerrainFracturePlanner.KIND_STRUCTURE)) return 0;
        int crust = 1;
        int k1 = q.kind(x, topY - 1, z);
        if (k1 == TerrainFracturePlanner.KIND_GROUND
                || k1 == TerrainFracturePlanner.KIND_STRUCTURE) {
            crust = 2;
            int k2 = q.kind(x, topY - 2, z);
            if (k2 == TerrainFracturePlanner.KIND_GROUND
                    || k2 == TerrainFracturePlanner.KIND_STRUCTURE) return 0;
        }
        int cavern = 0;
        for (int c = 0; c < 4; c++) {
            if (q.kind(x, topY - crust - c, z) == TerrainFracturePlanner.KIND_AIR) cavern++;
            else break;
        }
        return shouldCollapseCaveRoof(crust, cavern, footForce) ? crust : 0;
    }

    public record MaterialProps(
            double compressiveYield,
            double shearStrength,
            int maxOverhang,
            double recoilFactor,
            boolean compactable) {}

    public static MaterialProps materialProps(BreakMaterial m) {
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
