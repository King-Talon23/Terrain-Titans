package com.kingtalon23.titans.body;

import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.RockSurfaceSampler;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

final class PathTrail {
    private static final int[][] STEPS = new int[26][];

    static {
        int n = 0;
        for (int i = 0; i < 27; i++)
            if (i != 13) STEPS[n++] = new int[] {i % 3 - 1, i / 3 % 3 - 1, i / 9 - 1};
    }

    private record Node(long key, double cost, double guess) {}

    private final RockSurfaceSampler r;
    private final Vector3d goal;
    private final double body;
    private final double near, c;
    private final int most;
    private final PriorityQueue<Node> open =
            new PriorityQueue<>((a, b) -> Double.compare(a.guess, b.guess));
    private final Map<Long, Double> cost = new HashMap<>(), off = new HashMap<>();
    private final Map<Long, int[]> under = new HashMap<>();
    private final Map<Long, Long> from = new HashMap<>();
    private final Map<Long, Boolean> shut = new HashMap<>();
    private boolean soaked;
    private long best;
    private double least = 1e18;
    private int looked, since;
    boolean done, arrives;

    PathTrail(
            RockSurfaceSampler r,
            Vector3d start,
            Vector3d goal,
            double near,
            double high,
            int most) {
        this.r = r;
        this.goal = new Vector3d(goal);
        this.near = near;
        this.most = most;
        c = r.cell;
        body = Math.max(2, high / c);
        int x = r.cell(start.x), y = r.cell(start.y), z = r.cell(start.z);
        long at = TitanShape.key(x, y, z);
        double d0 = 1e18;
        for (int b = 0; b <= Math.ceil(body) + 1 && !soaked; b++) {
            if (r.at(x, y - b, z) > 0) break;
            soaked = r.wet(x, y - b, z);
        }
        for (int a = -2; a <= 2; a++)
            for (int b = -2; b <= 2; b++)
                for (int e = -2; e <= 2; e++) {
                    double d = a * a + b * b + e * e;
                    if (d < d0 && cling(x + a, y + b, z + e) >= 0) {
                        d0 = d;
                        at = TitanShape.key(x + a, y + b, z + e);
                    }
                }
        cost.put(at, 0.0);
        open.add(new Node(at, 0, 0));
        best = at;
    }

    private Vector3d middle(long k) {
        return new Vector3d(
                (TitanShape.kx(k) + 0.5) * c,
                (TitanShape.ky(k) + 0.5) * c,
                (TitanShape.kz(k) + 0.5) * c);
    }

    private double cling(int x, int y, int z) {
        Double known = off.get(TitanShape.key(x, y, z));
        if (known != null) return known;
        double v = measure(x, y, z);
        off.put(TitanShape.key(x, y, z), v);
        return v;
    }

    private boolean lost(long a, long b) {
        int[] p = under.get(a), q = under.get(b);
        return p != null
                && q != null
                && p[0] * q[0] + p[1] * q[1] + p[2] * q[2]
                        < -0.5
                                * Math.sqrt(
                                        (p[0] * p[0] + p[1] * p[1] + p[2] * p[2])
                                                * (q[0] * q[0] + q[1] * q[1] + q[2] * q[2]));
    }

    private double measure(int x, int y, int z) {
        int[] side = null;
        if (r.at(x, y, z) != 0) return -1;
        double nearest = 1e9, roomy = 0.55 * body, far = 1.45 * body;
        for (int[] d : STEPS) {
            double l = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            for (int i = 1; i * l <= far && i * l < nearest; i++) {
                double f = r.at(x + d[0] * i, y + d[1] * i, z + d[2] * i);
                if (f < 0) return -1;
                if (f > 0.3) {
                    nearest = i * l - 0.5;
                    side = d;
                    break;
                }
            }
            if (nearest < roomy) return -1;
        }
        if (nearest > far) return -1;
        under.put(TitanShape.key(x, y, z), side);
        double wet = 0;
        for (int b = 0; b <= Math.ceil(body) + 1; b++) {
            if (r.at(x, y - b, z) > 0) break;
            if (r.wet(x, y - b, z)) {
                if (!soaked) return -1;
                wet = 2;
                break;
            }
        }
        return Math.abs(nearest - 0.92 * body) + wet;
    }

    void look(int places, long nanos) {
        long until = System.nanoTime() + nanos;
        while (!done && places-- > 0 && ((places & 3) != 0 || System.nanoTime() < until)) {
            Node n = open.poll();
            if (n == null || ++looked > most) {
                done = true;
                return;
            }
            if (shut.putIfAbsent(n.key, true) != null) {
                places++;
                looked--;
                continue;
            }
            double left = middle(n.key).distance(goal);
            if (left < least) {
                least = left;
                best = n.key;
                since = looked;
            }
            if (least < 1.1 * body * c && looked - since > 400) {
                done = arrives = true;
                return;
            }
            if (left <= near) {
                done = arrives = true;
                return;
            }
            int x = TitanShape.kx(n.key), y = TitanShape.ky(n.key), z = TitanShape.kz(n.key);
            for (int[] d : STEPS) {
                long k = TitanShape.key(x + d[0], y + d[1], z + d[2]);
                if (shut.containsKey(k)) continue;
                double o = cling(x + d[0], y + d[1], z + d[2]);
                if (o < 0 || lost(n.key, k)) continue;
                double to =
                        n.cost
                                + c
                                        * Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
                                        * (1 + 0.25 * o);
                if (to >= cost.getOrDefault(k, 1e18)) continue;
                cost.put(k, to);
                from.put(k, n.key);
                open.add(new Node(k, to, to + 1.5 * middle(k).distance(goal)));
            }
        }
    }

    double left() {
        return least;
    }

    int looked() {
        return looked;
    }

    List<Vector3d> way() {
        List<Vector3d> l = new ArrayList<>();
        for (Long k = best; k != null; k = from.get(k)) l.add(0, middle(k));
        for (int pass = 0; pass < 3; pass++)
            for (int i = 1; i + 1 < l.size(); i++)
                l.get(i).mul(2).add(l.get(i - 1)).add(l.get(i + 1)).mul(0.25);
        return l;
    }
}
