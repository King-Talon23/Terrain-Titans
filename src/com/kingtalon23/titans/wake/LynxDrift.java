package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.shape.TitanShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class LynxDrift {
    private LynxDrift() {}

    static List<int[]> drift(
            Map<Long, Integer> top,
            java.util.Set<Long> bare,
            java.util.function.IntBinaryOperator ground,
            double windX,
            double windZ,
            double scale,
            long seed) {
        TitanShape.Noise nz = new TitanShape.Noise(seed * 53 + 7);
        double q = Math.sqrt(scale),
                wl = Math.hypot(windX, windZ),
                wx = windX / wl,
                wz = windZ / wl;
        int R = (int) Math.ceil(22 * q);
        Map<Long, Double> pile = new HashMap<>();
        for (Map.Entry<Long, Integer> e : top.entrySet()) {
            int mx = TitanShape.kx(e.getKey()), mz = TitanShape.kz(e.getKey());
            double t = e.getValue() + 0.4;
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d > R) continue;
                    double side = (dx * wx + dz * wz) / Math.max(d, 1e-6);
                    int x = mx + dx, z = mz + dz;
                    double k = side > 0 ? 0.42 + 0.3 * (1 - side) : 0.72 + 0.9 * -side;
                    k *= 0.85 + 0.3 * (0.5 + 0.5 * nz.fbm(x / 7.0, 1, z / 7.0, 2));
                    pile.merge(TitanShape.key(x, 0, z), t - k * d, Math::max);
                }
        }
        List<int[]> out = new ArrayList<>();
        for (Map.Entry<Long, Double> e : pile.entrySet()) {
            int x = TitanShape.kx(e.getKey()), z = TitanShape.kz(e.getKey());
            Integer own = top.get(e.getKey());
            if (own != null) {
                if (!bare.contains(e.getKey()) && nz.u(x, 3, z) < 0.45)
                    out.add(new int[] {x, own + 1, z});
                continue;
            }
            int g = ground.applyAsInt(x, z);
            for (int y = g + 1; y <= (int) Math.floor(e.getValue()); y++)
                out.add(new int[] {x, y, z});
        }
        return out;
    }
}
