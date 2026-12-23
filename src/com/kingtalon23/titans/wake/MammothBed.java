package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.shape.MammothShape;
import com.kingtalon23.titans.shape.TitanShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MammothBed {
    public static final Map<String, double[]> POSE = new LinkedHashMap<>();

    static {
        for (String l : MammothShape.LEGS) {
            boolean f = l.endsWith("1");
            POSE.put(l + "_upper", new double[] {f ? 84 : -80, 0, 0});
            POSE.put(l + "_lower", new double[] {f ? -158 : 150, 0, 0});
        }
        POSE.put("body", new double[] {6, 0, 0});
        POSE.put("head", new double[] {40, 0, 0});
        POSE.put("tusk_l", new double[] {-40, 20, 130});
        POSE.put("tusk_r", new double[] {-40, -20, -130});
        POSE.put("trunk1", new double[] {-145, 0, 0});
        POSE.put("trunk2", new double[] {6, 0, 0});
        POSE.put("trunk3", new double[] {10, 0, 0});
        POSE.put("trunk4", new double[] {14, 0, 70});
    }

    public static org.joml.Quaterniond turn(double[] d) {
        return new org.joml.Quaterniond()
                .rotateY(Math.toRadians(d[1]))
                .rotateX(Math.toRadians(d[0]))
                .rotateZ(Math.toRadians(d[2]));
    }

    public static final double SINK = 5;
    public static final double DRIFT = 5.5, OUT = 8;

    public interface Ground {
        int top(int x, int z);
    }

    public record Bed(Set<Long> dig, Map<Long, String> snow) {}

    public static Bed bed(
            Set<Long> cells, Set<Long> face, Set<Long> clear, Ground g, double scale, long seed) {
        Set<Long> dig = new HashSet<>();
        Map<Long, int[]> foot = new HashMap<>();
        for (long k : cells) {
            long c = col(TitanShape.kx(k), TitanShape.kz(k));
            int y = TitanShape.ky(k);
            foot.merge(
                    c,
                    new int[] {y, y},
                    (a, b) -> new int[] {Math.min(a[0], b[0]), Math.max(a[1], b[1])});
        }
        for (Map.Entry<Long, int[]> e : foot.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), top = g.top(x, z);
            for (int y = e.getValue()[0]; y <= Math.min(top, e.getValue()[1]); y++)
                dig.add(TitanShape.key(x, y, z));
        }
        int R = (int) Math.ceil(OUT * scale);
        double cx = 0, cz = 0;
        for (long c : foot.keySet()) {
            cx += (int) (c >> 32);
            cz += (int) (long) c;
        }
        cx /= Math.max(1, foot.size());
        cz /= Math.max(1, foot.size());
        Map<Long, Integer> far = new HashMap<>();
        java.util.ArrayDeque<long[]> q = new java.util.ArrayDeque<>();
        for (long c : foot.keySet()) {
            int x = (int) (c >> 32), z = (int) (long) c;
            for (int[] d : N4) {
                long n = col(x + d[0], z + d[1]);
                if (!foot.containsKey(n) && far.putIfAbsent(n, 1) == null) q.add(new long[] {n, 1});
            }
        }
        while (!q.isEmpty()) {
            long[] o = q.poll();
            if (o[1] >= R) continue;
            int x = (int) (o[0] >> 32), z = (int) o[0];
            for (int[] d : N4) {
                long n = col(x + d[0], z + d[1]);
                if (!foot.containsKey(n) && far.putIfAbsent(n, (int) o[1] + 1) == null)
                    q.add(new long[] {n, o[1] + 1});
            }
        }
        TitanShape.Noise nz = new TitanShape.Noise(seed * 13 + 5);
        double ph = nz.u(1, 2, 3) * 6.28;
        Map<Long, Double> sky = new HashMap<>();
        for (Map.Entry<Long, Integer> e : far.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            double a = Math.atan2(z - cz, x - cx), t = e.getValue() / (double) R;
            double lobe =
                    0.55
                            + 0.45
                                    * Math.max(
                                            0,
                                            Math.cos(
                                                    16 * a
                                                            + ph
                                                            + 1.5
                                                                    * nz.fbm(
                                                                            x * 0.15, 0, z * 0.15,
                                                                            2)));
            sky.put(
                    e.getKey(),
                    g.top(x, z)
                            + DRIFT
                                    * scale
                                    * Math.pow(Math.max(0, 1 - t), 1.25)
                                    * (t < 0.3 ? 1 : lobe)
                                    * (0.85 + 0.3 * nz.u(x, 7, z)));
        }
        Map<Long, Integer> head = new HashMap<>();
        Set<Long> near = new HashSet<>();
        for (long k : face)
            head.merge(col(TitanShape.kx(k), TitanShape.kz(k)), TitanShape.ky(k), Math::max);
        int M = (int) Math.ceil(6 * scale);
        for (Map.Entry<Long, Integer> e : head.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            for (int dx = -M; dx <= M; dx++)
                for (int dz = -M; dz <= M; dz++) {
                    double v =
                            e.getValue()
                                    + 1.6
                                    - 1.3 * Math.hypot(dx, dz)
                                    + 0.6 * nz.fbm((x + dx) * 0.3, 11, (z + dz) * 0.3, 2);
                    sky.merge(col(x + dx, z + dz), v, Math::max);
                    near.add(col(x + dx, z + dz));
                }
        }
        Map<Long, Double> arch = new HashMap<>();
        int A = (int) Math.ceil(4 * scale);
        for (long k : clear) {
            int x = TitanShape.kx(k), z = TitanShape.kz(k);
            if (TitanShape.ky(k) > g.top(x, z) + 2)
                for (int dx = -A; dx <= A; dx++)
                    for (int dz = -A; dz <= A; dz++)
                        arch.merge(
                                col(x + dx, z + dz),
                                Math.hypot(dx, dz) < 1.5
                                        ? 0
                                        : 0.6 + 0.9 * (Math.hypot(dx, dz) - 1.5),
                                Math::min);
        }
        Map<Long, String> snow = new HashMap<>();
        for (Map.Entry<Long, Double> e : sky.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), top = g.top(x, z);
            double h = e.getValue() - top;
            Double cap = arch.get(e.getKey());
            if (cap != null && !head.containsKey(e.getKey())) {
                boolean side = false;
                int xx = (int) (e.getKey() >> 32), zz = (int) (long) e.getKey();
                for (int dx = -2; dx <= 2 && !side; dx++)
                    for (int dz = -2; dz <= 2 && !side; dz++)
                        side = head.containsKey(col(xx + dx, zz + dz));
                h = Math.min(h, side ? cap + 6 : cap);
            }
            fill(snow, cells, x, top, z, h);
        }
        List<Long> up = new ArrayList<>(cells);
        up.removeAll(clear);
        up.sort(Comparator.comparingInt(TitanShape::ky));
        for (long k : up)
            for (int[] d : N4) {
                int x = TitanShape.kx(k) + d[0], y = TitanShape.ky(k), z = TitanShape.kz(k) + d[1];
                long n = TitanShape.key(x, y, z), b = TitanShape.key(x, y - 1, z);
                if (cells.contains(n)
                        || snow.containsKey(n)
                        || arch.containsKey(col(x, z))
                        || y <= g.top(x, z)) continue;
                if (cells.contains(b) || snow.containsKey(b) || y - 1 <= g.top(x, z))
                    snow.put(n, "Soil_Snow");
            }
        for (long k : face)
            for (int[] d : N5) {
                long n =
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]);
                if (!cells.contains(n)
                        && !snow.containsKey(n)
                        && TitanShape.ky(n) > g.top(TitanShape.kx(n), TitanShape.kz(n)))
                    snow.put(n, "Soil_Snow");
            }
        return new Bed(dig, snow);
    }

    private static void fill(
            Map<Long, String> snow, Set<Long> cells, int x, int top, int z, double h) {
        int whole = (int) Math.floor(h);
        for (int i = 1; i <= whole; i++) {
            long k = TitanShape.key(x, top + i, z);
            if (!cells.contains(k)) snow.put(k, "Soil_Snow");
        }
        if (h - whole >= 0.4) {
            long k = TitanShape.key(x, top + whole + 1, z);
            if (!cells.contains(k)) snow.put(k, "Soil_Snow_Half");
        }
    }

    private static final int[][] N4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] N5 = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    private static long col(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }
}
