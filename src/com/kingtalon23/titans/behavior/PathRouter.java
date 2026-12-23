package com.kingtalon23.titans.behavior;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class PathRouter {
    private record Node(int x, int z, double cost, double guess) {}

    private final TerrainChart chart;
    private final double g, wide, good, most, sx, sz, gx, gz, reach;
    private final Map<Long, Double> costs = new HashMap<>(), bottoms = new HashMap<>();
    private final Map<Long, Long> from = new HashMap<>();
    private final PriorityQueue<Node> open =
            new PriorityQueue<>((a, b) -> Double.compare(a.guess, b.guess));
    private final double startHigh;
    private long near;
    private double nearest;
    public boolean done, whole;
    public final List<double[]> way = new ArrayList<>();

    public PathRouter(
            TerrainChart chart,
            double sx,
            double sz,
            double gx,
            double gz,
            double g,
            double wide,
            double good,
            double most,
            double reach) {
        this.chart = chart;
        this.sx = sx;
        this.sz = sz;
        this.gx = gx;
        this.gz = gz;
        this.g = g;
        this.wide = wide;
        this.good = good;
        this.most = most;
        this.reach = reach;
        startHigh = high(sx, sz);
        nearest = Math.hypot(gx - sx, gz - sz);
        near = key(0, 0);
        costs.put(near, 0d);
        open.add(new Node(0, 0, 0, nearest));
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private double high(double x, double z) {
        double h = chart.floor(x, z);
        for (int i = 0; i < 12 && h <= most; i++) {
            double a = i * Math.PI / 6, r = wide * (i % 2 == 0 ? 1 : 0.97);
            h =
                    Math.max(
                            h,
                            Math.max(
                                    chart.floor(x + Math.sin(a) * r, z + Math.cos(a) * r),
                                    chart.floor(
                                            x + Math.sin(a) * 0.5 * r, z + Math.cos(a) * 0.5 * r)));
        }
        return h;
    }

    private boolean tight(double x, double z) {
        for (int i = 0; i < 12; i++)
            if (chart.floor(
                            x + Math.sin(i * Math.PI / 6) * 1.5 * wide,
                            z + Math.cos(i * Math.PI / 6) * 1.5 * wide)
                    > most) return true;
        return false;
    }

    public boolean line(double x, double z, double tx, double tz) {
        double d = Math.hypot(tx - x, tz - z);
        for (double f = g; f < d; f += g)
            if (high(x + (tx - x) * f / d, z + (tz - z) * f / d) > most) return false;
        return high(tx, tz) <= most;
    }

    public boolean work(int places) {
        while (!done && places-- > 0 && !chart.busy()) {
            Node n = open.poll();
            if (n == null || costs.size() > 6000) {
                ends(near, false);
                break;
            }
            long k = key(n.x, n.z);
            if (n.cost > costs.get(k) + 1e-9) continue;
            double x = sx + n.x * g, z = sz + n.z * g, d = Math.hypot(gx - x, gz - z);
            if (d < nearest) {
                nearest = d;
                near = k;
            }
            if (d < 1.1 * g) {
                ends(k, true);
                break;
            }
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int a = n.x + dx, b = n.z + dz;
                    double px = sx + a * g, pz = sz + b * g;
                    if (Math.hypot(a, b) * g > reach) continue;
                    long q = key(a, b);
                    Double known = bottoms.get(q);
                    double h = known != null ? known : high(px, pz);
                    if (known == null) {
                        if (h <= good && tight(px, pz)) h = most;
                        bottoms.put(q, h);
                    }
                    if (h > most
                            && !(h < TerrainChart.WALL
                                    && h <= startHigh
                                    && Math.hypot(a, b) * g < wide)) continue;
                    double c =
                            n.cost
                                    + Math.hypot(dx, dz)
                                            * g
                                            * (h <= good
                                                    ? 1
                                                    : 1.4
                                                            + 1.6
                                                                    * Math.min(
                                                                            1,
                                                                            (h - good)
                                                                                    / Math.max(
                                                                                            1,
                                                                                            most
                                                                                                    - good)));
                    if (c >= costs.getOrDefault(q, 1e18)) continue;
                    costs.put(q, c);
                    from.put(q, k);
                    open.add(new Node(a, b, c, c + Math.hypot(gx - px, gz - pz)));
                }
        }
        return done;
    }

    private void ends(long k, boolean all) {
        done = true;
        whole = all;
        if (all) way.add(new double[] {gx, gz});
        for (Long at = k; at != null && at != key(0, 0); at = from.get(at))
            way.add(new double[] {sx + (int) (at >> 32) * g, sz + at.intValue() * g});
        Collections.reverse(way);
    }

    public double misses() {
        return whole ? 0 : nearest;
    }
}
