package com.kingtalon23.titans.body;

import static com.kingtalon23.titans.body.BipedalWalker.*;

import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

public final class BipedalFallRecovery {
    public record Hull(Bone bone, double[][] pts, @Nullable Limb limb) {}

    static final class Roll {
        int dir, phase;
        double start, total, t, still;
        Vector3d at;
        boolean rocks, home;
    }

    public static final class Spot {
        public double x, y = Double.NaN, z, rough;
        public Quaterniond rot;
    }

    public record Beyond(Ground world, double up, BooleanSupplier isStarted) implements Ground {
        @Override
        public double top(double x, double z, double near) {
            double y = world.top(x, z, near);
            for (int i = 0; i < 10 && Double.isNaN(y); i++) y = world.top(x, z, near -= up);
            if (!isStarted.getAsBoolean()) {
                for (int i = 0; i < 10 && y - near >= up; i++) y = world.top(x, z, near = y);
            }
            return y;
        }
    }

    private BipedalFallRecovery() {}
}
