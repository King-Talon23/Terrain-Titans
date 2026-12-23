package com.kingtalon23.titans.behavior;

import com.kingtalon23.titans.shape.GolemShape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

public final class LedgeNavigator {
    public record Step(GolemShape.Part part, int x, int y, int z) {}

    private static final int[][] N4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int HEADROOM = 3, MIN_RUN = 2, WAYS = 4;
    private static final double PULL = 4.4;

    private final GolemShape g;
    private final double s, hipY;
    private int reach;
    private double slack;
    private GolemShape.Part foot, shin, thigh, torso;
    private int side;
    private final Map<Long, GolemShape.Part> body = new HashMap<>();
    private final Set<Long> blocked = new HashSet<>();
    private final Map<Long, GolemShape.Part> owner = new HashMap<>();
    private final Map<Long, Long> inward = new HashMap<>();
    private final Map<Long, Integer> out = new HashMap<>();

    public LedgeNavigator(GolemShape g, double hipY) {
        this.g = g;
        this.s = g.scale;
        this.hipY = hipY;
    }

    private static long key(int x, int y, int z) {
        return GolemShape.key(x, y, z);
    }

    private GolemShape.Part part(String n) {
        for (GolemShape.Part q : g.parts) if (q.name.equals(n)) return q;
        return null;
    }

    public String build() {
        Random r = new Random(g.seed * 6364136223846793005L + 99);
        int first = r.nextBoolean() ? 1 : -1;
        boolean both = r.nextInt(3) == 0;
        StringBuilder sb = new StringBuilder();
        boolean done = false;
        for (int k = 0; k < 8; k++) {
            if (done && (!both || k > 1)) break;
            int wide = k / 2;
            int baseReach = s < 0.85 ? 1 : s < 1.3 ? 2 : Math.min(3, (int) Math.round(2.0 * s));
            reach = baseReach + Math.min(1, wide);
            slack = 10 * wide;
            side = k % 2 == 0 ? first : -first;
            String sd = side > 0 ? "l" : "r";
            foot = part("leg_" + sd + "_foot");
            shin = foot.parent;
            thigh = shin.parent;
            torso = thigh.parent;
            survey();
            for (int t = 0; t < 4; t++) {
                List<Node> path =
                        find(
                                new GolemShape.Noise(
                                        GolemShape.Noise.mix(
                                                g.seed * 977
                                                        + side * 31L
                                                        + t * 7919L
                                                        + k / 2 * 104729L)),
                                t);
                if (path == null) continue;
                String line = tryCarve(path, r);
                if (line == null) {
                    survey();
                    continue;
                }
                sb.append(sb.isEmpty() ? "" : "; ")
                        .append("leg_")
                        .append(sd)
                        .append(": ")
                        .append(line);
                done = true;
                break;
            }
        }
        return done ? sb.toString() : "no route";
    }

    private void survey() {
        body.clear();
        blocked.clear();
        owner.clear();
        inward.clear();
        out.clear();
        for (GolemShape.Part q : g.parts) {
            if (q == foot || q == shin || q == thigh || q == torso) {
                for (long k : q.vox.keySet()) body.put(k, q);
                continue;
            }
            for (long k : q.vox.keySet())
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++)
                            blocked.add(
                                    key(
                                            GolemShape.kx(k) + dx,
                                            GolemShape.ky(k) + dy,
                                            GolemShape.kz(k) + dz));
        }
        PriorityQueue<long[]> todo =
                new PriorityQueue<>((u, v) ->
                        u[1] != v[1] ? Long.compare(u[1], v[1]) : Long.compare(u[0], v[0]));
        for (long k : body.keySet())
            if (g(k) != GolemShape.NECK && GolemShape.ky(k) < hipY + 12 * s)
                todo.add(new long[] {k, 0});
        int[][] d5 = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
        while (!todo.isEmpty()) {
            long[] e = todo.poll();
            long k = e[0];
            if (e[1] > out.getOrDefault(k, 0)) continue;
            GolemShape.Part q = body.containsKey(k) ? body.get(k) : owner.get(k);
            for (int[] d : d5) {
                int x = GolemShape.kx(k) + d[0],
                        y = GolemShape.ky(k) + d[1],
                        z = GolemShape.kz(k) + d[2],
                        n = (int) e[1] + (d[1] == 0 ? 2 : 1);
                long m = key(x, y, z);
                if (n > 2 * reach + 2
                        || body.containsKey(m)
                        || n >= out.getOrDefault(m, 999)
                        || !allowed(q, x, y, z)) continue;
                out.put(m, n);
                owner.put(m, q);
                inward.put(m, k);
                todo.add(new long[] {m, n});
            }
        }
    }

    private byte g(long k) {
        return body.get(k).vox.get(k);
    }

    private boolean allowed(GolemShape.Part q, int x, int y, int z) {
        if (y < 0 || blocked.contains(key(x, y, z))) return false;
        if (q != torso && side * (x + 0.5) < 1.2 * s) return false;
        if (q == torso && z + 0.5 > 5 * s) return false;
        if (q != torso
                && !below(
                        q,
                        x,
                        y,
                        z,
                        slack + (q == shin ? 45 : q == foot ? 50 : 55),
                        slack + (q == shin ? 70 : q == foot ? 50 : 60))) return false;
        GolemShape.Part c = q == shin ? foot : q == thigh ? shin : q == torso ? thigh : null;
        if (c != null
                && y + 0.5 - g.joint(c).y() <= 0
                && !(q == torso && Math.abs(x + 0.5 - g.joint(c).x()) > 9 * s)) return false;
        return true;
    }

    private boolean below(GolemShape.Part q, int x, int y, int z, double back, double front) {
        GolemShape.V j = g.joint(q);
        double dx = x + 0.5 - j.x(), dy = y + 0.5 - j.y(), dz = z + 0.5 - j.z();
        if (dy > 0) return false;
        if (-dy < q.neckLen + 0.5 && Math.hypot(dx, dz) < q.neckR + 1.5 * Math.min(s, 1.5))
            return false;
        if (-dy > 8 * s) return true;
        double a = Math.toDegrees(Math.atan2(Math.abs(dz) - 0.5, Math.max(0.9, -dy)));
        return a <= (dz < 0 ? back : front);
    }

    private static final class Node {
        final int x, y, z, run;
        final Node prev;
        final double cost, est;
        final long[] rock;

        Node(int x, int y, int z, int run, Node prev, double cost, double est, long[] rock) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.run = run;
            this.prev = prev;
            this.cost = cost;
            this.est = est;
            this.rock = rock;
        }
    }

    private GolemShape.Part partAt(long k) {
        GolemShape.Part q = body.get(k);
        return q != null ? q : owner.get(k);
    }

    private static boolean fixed(byte c) {
        return c == GolemShape.NECK || c == GolemShape.HEART || c == GolemShape.HINT;
    }

    private long[] rock(long k, int max) {
        if (body.containsKey(k)) return fixed(g(k)) ? null : new long[] {k};
        if (out.getOrDefault(k, 999) > 2 * max) return null;
        long[] r = new long[2 * max + 3];
        int n = 0;
        while (!body.containsKey(k)) {
            Long in = inward.get(k);
            if (in == null) return null;
            r[n++] = k;
            k = in;
        }
        r[n++] = k;
        return Arrays.copyOf(r, n);
    }

    private int chips(int x, int y, int z) {
        int n = 0;
        for (int i = 1; i <= HEADROOM; i++) {
            long k = key(x, y + i, z);
            if (blocked.contains(k)) return -1;
            GolemShape.Part q = body.get(k);
            if (q == null) continue;
            if (fixed(g(k))) return -1;
            for (GolemShape.Part c : new GolemShape.Part[] {foot, shin, thigh}) {
                GolemShape.V j = g.joint(c);
                if (Math.abs(y + i + 0.5 - j.y()) < c.neckLen + 2
                        && Math.hypot(x + 0.5 - j.x(), z + 0.5 - j.z()) < c.neckR + 1.2) return -1;
            }
            n++;
        }
        return n;
    }

    private List<Node> find(GolemShape.Noise noise, int attempt) {
        int goal = (int) Math.round(hipY + 6 * s);
        double f = 0.33 / Math.max(1, s * 0.7),
                wild = attempt == 0 ? 2.2 : attempt == 1 ? 1.2 : 0.4;
        PriorityQueue<Node> open =
                new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.est, b.cost + b.est));
        List<Long> starts = new ArrayList<>();
        for (Map.Entry<Long, GolemShape.Part> e : owner.entrySet())
            if (e.getValue() == foot && GolemShape.ky(e.getKey()) == 0) starts.add(e.getKey());
        starts.sort(null);
        for (long k : starts) {
            int x = GolemShape.kx(k), z = GolemShape.kz(k);
            long[] r = rock(k, reach);
            if (r == null || chips(x, 0, z) != 0) continue;
            open.add(
                    new Node(
                            x,
                            0,
                            z,
                            1,
                            null,
                            1.5 * noise.fbm(x * f, 5, z * f, 2) + 1.5,
                            goal * PULL,
                            r));
        }
        Map<Long, Integer> seen = new HashMap<>();
        int budget = (int) (80000 * Math.max(1, s));
        while (!open.isEmpty() && budget-- > 0) {
            Node n = open.poll();
            long nk = key(n.x, n.y, n.z);
            if (seen.merge(nk * 4 + Math.min(n.run, 3), 1, Integer::sum) > WAYS) continue;
            if (n.y >= goal
                    && n.run >= MIN_RUN
                    && partAt(nk) == torso
                    && n.z + 0.5 < g.joint(torso).z() - 2 * s
                    && Math.abs(n.x + 0.5) < 6 * s) {
                List<Node> path = new ArrayList<>();
                for (Node p = n; p != null; p = p.prev) path.add(p);
                Collections.reverse(path);
                return path;
            }
            for (int[] d : N4)
                for (int up = 0; up <= 1; up++) {
                    if (up == 1 && n.run < MIN_RUN) continue;
                    int x = n.x + d[0], y = n.y + up, z = n.z + d[1];
                    if (n.prev != null && n.prev.x == x && n.prev.z == z) continue;
                    int run = up == 1 ? 1 : Math.min(n.run + 1, 9);
                    long k = key(x, y, z);
                    if (y > goal || seen.getOrDefault(k * 4 + Math.min(run, 3), 0) >= WAYS)
                        continue;
                    long[] r = rock(k, reach);
                    if (r == null) continue;
                    int c = chips(x, y, z);
                    if (c < 0 || c > 1 + s || clash(n, x, y, z, r)) continue;
                    double cost =
                            n.cost
                                    + 1
                                    + wild * (0.5 + 0.5 * noise.fbm(x * f, y * f, z * f, 2))
                                    + 0.25 * (r.length - 1)
                                    + 1.2 * c
                                    + (r.length == 1 ? 0.3 : 0)
                                    + (up == 1 && n.run < 3 ? 0.7 : 0)
                                    + (run > 5 ? 0.6 : 0);
                    open.add(new Node(x, y, z, run, n, cost, (goal - y) * PULL, r));
                }
        }
        return null;
    }

    private static boolean clash(Node n, int x, int y, int z, long[] rock) {
        for (Node p = n; p != null; p = p.prev) {
            if (p.x == x && p.z == z && Math.abs(p.y - y) <= HEADROOM) return true;
            for (long k : rock)
                if (GolemShape.kx(k) == p.x && GolemShape.kz(k) == p.z) {
                    int d = GolemShape.ky(k) - p.y;
                    if (d >= 1 && d <= HEADROOM) return true;
                }
            for (long k : p.rock)
                if (GolemShape.kx(k) == x && GolemShape.kz(k) == z) {
                    int d = GolemShape.ky(k) - y;
                    if (d >= 1 && d <= HEADROOM) return true;
                }
        }
        return false;
    }

    private String tryCarve(List<Node> path, Random r) {
        GolemShape.Part[] legs = {foot, shin, thigh, torso};
        List<Map<Long, Byte>> before = new ArrayList<>();
        for (GolemShape.Part q : legs) before.add(new HashMap<>(q.vox));
        Set<Long> air = new HashSet<>(g.clear);
        int from = g.route.size();
        String line = carve(path, r);
        for (GolemShape.Part q : legs)
            if (GolemShape.largest(q.vox.keySet()).size() != q.vox.size())
                q.vox.keySet().retainAll(GolemShape.largest(q.vox.keySet()));
        boolean ok = true;
        for (Step t : g.route.subList(from, g.route.size()))
            ok &= t.part().vox.containsKey(key(t.x(), t.y(), t.z()));
        for (int i = 0; i < legs.length; i++)
            for (long k : before.get(i).keySet()) {
                byte c = before.get(i).get(k);
                if (fixed(c) && !legs[i].vox.containsKey(k)) ok = false;
            }
        if (ok) return line;
        for (int i = 0; i < legs.length; i++) legs[i].vox = before.get(i);
        g.clear.clear();
        g.clear.addAll(air);
        g.route.subList(from, g.route.size()).clear();
        return null;
    }

    private String carve(List<Node> path, Random r) {
        for (Node n : path) {
            for (int i = 1; i <= HEADROOM; i++) {
                long a = key(n.x, n.y + i, n.z);
                g.clear.add(a);
                GolemShape.Part q = body.get(a);
                if (q != null) {
                    q.vox.remove(a);
                    body.remove(a);
                }
            }
        }
        for (Node n : path) {
            GolemShape.Part q = partAt(key(n.x, n.y, n.z));
            for (long k : n.rock) grow(q, k);
            g.route.add(new Step(q, n.x, n.y, n.z));
        }
        int ledges = 0, cells = 0, min = 999;
        for (int i = 0; i < path.size(); ) {
            int e = i;
            while (e < path.size() && path.get(e).y == path.get(i).y) e++;
            GolemShape.Part q = partAt(key(path.get(i).x, path.get(i).y, path.get(i).z));
            boolean rest =
                    e < path.size() && partAt(key(path.get(e).x, path.get(e).y, path.get(e).z)) != q
                            || i > 0
                                    && partAt(
                                                    key(
                                                            path.get(i - 1).x,
                                                            path.get(i - 1).y,
                                                            path.get(i - 1).z))
                                            != q
                            || e == path.size();
            double sizeK = Math.max(0.35, s * 0.72);
            int baseWant = q == torso ? (rest ? 8 : 6) : (rest ? 4 : 3);
            int want =
                    Math.max(2, (int) Math.round(baseWant * sizeK * (0.85 + 0.3 * r.nextDouble())));
            if (q != torso && s < 0.85) want = Math.min(want, 3);
            Set<Long> top = new HashSet<>();
            List<Long> edge = new ArrayList<>();
            for (int k = i; k < e; k++) {
                Node n = path.get(k);
                top.add(key(n.x, n.y, n.z));
                edge.add(key(n.x, n.y, n.z));
            }
            int maxReach = q == torso ? reach + 1 : reach;
            for (int guard = 0; top.size() < want && !edge.isEmpty() && guard < 400; guard++) {
                long k = edge.get(r.nextInt(Math.min(edge.size(), 4)));
                List<Long> opts = new ArrayList<>();
                for (int[] d : N4) {
                    long m =
                            key(GolemShape.kx(k) + d[0], GolemShape.ky(k), GolemShape.kz(k) + d[1]);
                    if (!top.contains(m) && fits(q, m)) opts.add(m);
                }
                if (opts.isEmpty()) {
                    edge.remove(k);
                    continue;
                }
                long m = opts.get(r.nextInt(opts.size()));
                if (!body.containsKey(m)) {
                    long[] c = rock(m, maxReach);
                    for (long v : c) grow(q, v);
                }
                top.add(m);
                edge.add(m);
            }
            List<Long> sorted = new ArrayList<>(top);
            sorted.sort(null);
            int lip = q == torso ? (2 + r.nextInt(3) + (int) s) : (s < 0.85 ? 0 : 1);
            for (long k : sorted) {
                int x = GolemShape.kx(k), y = GolemShape.ky(k), z = GolemShape.kz(k);
                if (r.nextDouble() < (q == torso ? 0.6 : 0.35)) under(q, key(x, y - 1, z));
                if (q == torso && r.nextDouble() < 0.25 * s) under(q, key(x, y - 2, z));
                int[] d = N4[r.nextInt(4)];
                long l = key(x + d[0], y - 1, z + d[1]);
                if (lip > 0 && !top.contains(key(x + d[0], y, z + d[1])) && under(q, l)) lip--;
            }
            ledges++;
            cells += top.size();
            min = Math.min(min, top.size());
            i = e;
        }
        Node a = path.get(0), b = path.get(path.size() - 1);
        return String.format(
                "%d ledges, %d route cells, ledge size %.1f cells on average (min %d), from"
                        + " %d,%d,%d to the back at %d,%d,%d",
                ledges, path.size(), (double) cells / ledges, min, a.x, a.y, a.z, b.x, b.y, b.z);
    }

    private void grow(GolemShape.Part q, long k) {
        if (!body.containsKey(k)) {
            q.vox.put(k, GolemShape.CORE);
            body.put(k, q);
        }
    }

    private boolean fits(GolemShape.Part q, long m) {
        int x = GolemShape.kx(m), y = GolemShape.ky(m), z = GolemShape.kz(m);
        for (int i = 1; i <= 2; i++)
            if (body.containsKey(key(x, y + i, z)) || blocked.contains(key(x, y + i, z)))
                return false;
        if (body.containsKey(m)) return body.get(m) == q && g(m) != GolemShape.NECK;
        if (owner.get(m) != q || g.clear.contains(m)) return false;
        long[] r = rock(m, q == torso ? reach + 1 : reach);
        if (r == null) return false;
        for (long c : r) if (g.clear.contains(c)) return false;
        return true;
    }

    private boolean under(GolemShape.Part q, long m) {
        if (body.containsKey(m) || owner.get(m) != q || g.clear.contains(m)) return false;
        long[] r = rock(m, reach);
        if (r == null) return false;
        for (long c : r) if (g.clear.contains(c)) return false;
        for (long c : r) grow(q, c);
        return true;
    }

    @Override
    public String toString() {
        return "Ledges " + Arrays.asList(foot, shin, thigh);
    }
}
