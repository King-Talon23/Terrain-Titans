package com.kingtalon23.titans.world;

import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

public final class ForestGroveScanner {
    public static final class Tree {
        public final List<int[]> goes = new ArrayList<>();
        public final List<int[]> stump = new ArrayList<>();
        public double x, z;
        public int cut, tall;
        public boolean loose;
        public String why = "";
    }

    private static final int FAR = 18, WOOD = 5400;

    private final FootstepCrushHandler.Land w;
    private final IntPredicate leaf, made;
    private final Set<Long> seen;

    public ForestGroveScanner(
            FootstepCrushHandler.Land w, IntPredicate leaf, IntPredicate made, Set<Long> seen) {
        this.w = w;
        this.leaf = leaf;
        this.made = made;
        this.seen = seen;
    }

    private static long step(long k, int i) {
        return TitanShape.key(
                TitanShape.kx(k) + i % 3 - 1,
                TitanShape.ky(k) + i / 3 % 3 - 1,
                TitanShape.kz(k) + i / 9 - 1);
    }

    private int id(long k) {
        return w.id(TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k));
    }

    private boolean leaf(int id) {
        return id > 0 && leaf.test(id);
    }

    private boolean wood(int id) {
        return id > 0 && w.tree(id) && !leaf.test(id);
    }

    public List<Tree> of(List<int[]> touched, int most) {
        List<Tree> out = new ArrayList<>();
        Search q = new Search(touched);
        while (out.size() < most && !q.done()) {
            Tree t = q.next(Long.MAX_VALUE);
            if (t != null) out.add(t);
        }
        return out;
    }

    public final class Search {
        private final List<int[]> touched;
        private int i;
        private long from;
        private Nearest leaf;
        private Whole whole;

        public Search(List<int[]> touched) {
            this.touched = touched;
        }

        public boolean done() {
            return i >= touched.size();
        }

        public Tree next(long until) {
            while (i < touched.size()) {
                if (whole == null && leaf == null) {
                    int[] c = touched.get(i);
                    from = TitanShape.key(c[0], c[1], c[2]);
                    int id = id(from);
                    if (seen.contains(from) || !wood(id) && !leaf(id)) {
                        i++;
                        continue;
                    }
                    if (wood(id)) whole = new Whole(from, touched);
                    else leaf = new Nearest(from);
                }
                if (leaf != null) {
                    if (!leaf.go(until)) return null;
                    Long trunk = leaf.found;
                    leaf = null;
                    if (trunk == null) {
                        i++;
                        return clump(from);
                    }
                    if (seen.contains(trunk)) {
                        seen.add(from);
                        i++;
                        continue;
                    }
                    whole = new Whole(trunk, touched);
                }
                Tree t = whole.go(until);
                if (t == null) return null;
                whole = null;
                i++;
                return t;
            }
            return null;
        }
    }

    private static boolean late(int n, long until) {
        return until != Long.MAX_VALUE && (n & 15) == 0 && System.nanoTime() > until;
    }

    private final class Nearest {
        private final Map<Long, Integer> far = new HashMap<>();
        private final ArrayDeque<Long> todo = new ArrayDeque<>();
        private int n;
        Long found;

        Nearest(long from) {
            far.put(from, 0);
            todo.add(from);
        }

        boolean go(long until) {
            while (!todo.isEmpty()) {
                if (late(++n, until)) return false;
                long k = todo.poll();
                int d = far.get(k);
                for (int i = 0; i < 27; i++) {
                    long n = step(k, i);
                    if (far.containsKey(n)) continue;
                    int id = id(n);
                    if (wood(id)) {
                        found = n;
                        return true;
                    }
                    if (d < FAR && leaf(id)) {
                        far.put(n, d + 1);
                        todo.add(n);
                    }
                }
            }
            return true;
        }
    }

    private Tree clump(long from) {
        Tree t = new Tree();
        t.loose = true;
        ArrayDeque<Long> todo = new ArrayDeque<>();
        todo.add(from);
        seen.add(from);
        while (!todo.isEmpty() && t.goes.size() < 400) {
            long k = todo.poll();
            t.goes.add(cell(k));
            for (int i = 0; i < 27; i++) {
                long n = step(k, i);
                if (!seen.contains(n) && leaf(id(n))) {
                    seen.add(n);
                    todo.add(n);
                }
            }
        }
        for (int[] c : t.goes)
            if (!w.breaks(c[0], c[1], c[2], c[3])) {
                t.why = "nothing may change there";
                t.goes.clear();
                break;
            }
        return t;
    }

    private int[] cell(long k) {
        return new int[] {TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k), id(k)};
    }

    private final class Whole {
        private final Tree t = new Tree();
        private final Map<Long, Integer> far = new HashMap<>(), other = new HashMap<>();
        private Map<Long, Integer> d;
        private final Set<Long> foreign = new HashSet<>(),
                crown = new HashSet<>(),
                own = new HashSet<>();
        private final List<Long> wood = new ArrayList<>();
        private List<Long> leaves;
        private final ArrayDeque<Long> todo = new ArrayDeque<>();
        private final Map<Integer, List<Long>> layers = new HashMap<>();
        private int stage, n, base, at;
        private final List<int[]> touched;

        Whole(long from, List<int[]> touched) {
            this.touched = touched;
            todo.add(from);
            far.put(from, 0);
        }

        private void struck() {
            t.loose = true;
            Set<Long> got = new HashSet<>();
            for (int[] c : touched)
                for (int dx = -5; dx <= 5; dx++)
                    for (int dy = -5; dy <= 5; dy++)
                        for (int dz = -5; dz <= 5; dz++) {
                            if (dx * dx + dy * dy + dz * dz > 26) continue;
                            long k = TitanShape.key(c[0] + dx, c[1] + dy, c[2] + dz);
                            if (!got.add(k)) continue;
                            int bid = id(k);
                            if ((wood(bid) || leaf(bid) || BurrowController.made(bid))
                                    && w.breaks(c[0] + dx, c[1] + dy, c[2] + dz, bid)) {
                                t.goes.add(new int[] {c[0] + dx, c[1] + dy, c[2] + dz, bid});
                            }
                        }
            seen.addAll(got);
        }

        Tree go(long until) {
            if (stage == 0) {
                while (!todo.isEmpty()) {
                    if (late(++n, until)) return null;
                    long k = todo.poll();
                    wood.add(k);
                    if (wood.size() > WOOD) {
                        struck();
                        return t;
                    }
                    for (int i = 0; i < 27; i++) {
                        long n = step(k, i);
                        if (!far.containsKey(n) && wood(id(n))) {
                            far.put(n, 0);
                            todo.add(n);
                        }
                    }
                }
                own.addAll(wood);
                d = new HashMap<>(far);
                todo.addAll(wood);
                stage = 1;
            }
            if (stage == 1) {
                int minWoodY = Integer.MAX_VALUE;
                for (long wk : wood) minWoodY = Math.min(minWoodY, TitanShape.ky(wk));
                while (!todo.isEmpty()) {
                    if (late(++n, until)) return null;
                    long k = todo.poll();
                    int at = d.get(k);
                    for (int i = 0; i < 27; i++) {
                        long n = step(k, i);
                        if (d.containsKey(n)) continue;
                        int id = id(n);
                        if (leaf(id)
                                || (at < 3
                                        && TitanShape.ky(n) >= minWoodY + 2
                                        && BurrowController.made(id))) {
                            if (at < FAR) {
                                d.put(n, at + 1);
                                crown.add(n);
                                todo.add(n);
                            }
                        } else if (!own.contains(n) && wood(id)) foreign.add(n);
                    }
                }
                for (long k : foreign) {
                    other.put(k, 0);
                    todo.add(k);
                }
                stage = 2;
            }
            if (stage == 2) {
                while (!todo.isEmpty()) {
                    if (late(++n, until)) return null;
                    long k = todo.poll();
                    int at = other.get(k);
                    for (int i = 0; i < 27 && at < FAR; i++) {
                        long n = step(k, i);
                        if (crown.contains(n) && !other.containsKey(n)) {
                            other.put(n, at + 1);
                            todo.add(n);
                        }
                    }
                }
                crown.removeIf(k -> other.getOrDefault(k, 99) < d.get(k));
                seen.addAll(wood);
                seen.addAll(crown);
                if (stands()) return t;
                leaves = new ArrayList<>(crown);
                at = 0;
                stage = 3;
            }
            for (; at < wood.size() + leaves.size(); at++) {
                if (late(at + 1, until) && at > 0) {
                    at++;
                    if (!takes(at - 1)) return t;
                    return null;
                }
                if (!takes(at)) return t;
            }
            int n = 0;
            for (int y = t.cut; y >= base && n == 0; y--)
                for (long k : layers.getOrDefault(y, List.of())) {
                    t.x += TitanShape.kx(k) + 0.5;
                    t.z += TitanShape.kz(k) + 0.5;
                    n++;
                }
            t.x /= n;
            t.z /= n;
            if (t.goes.size() > 1) {
                Map<Long, int[]> byKey = new HashMap<>(t.goes.size() * 2);
                for (int[] c : t.goes) byKey.put(TitanShape.key(c[0], c[1], c[2]), c);
                Set<Long> vis = new HashSet<>(t.goes.size() * 2);
                List<int[]> best = List.of();
                ArrayDeque<Long> q = new ArrayDeque<>();
                for (Map.Entry<Long, int[]> e : byKey.entrySet()) {
                    long start = e.getKey();
                    if (!vis.add(start)) continue;
                    List<int[]> comp = new ArrayList<>();
                    q.add(start);
                    while (!q.isEmpty()) {
                        long k = q.poll();
                        comp.add(byKey.get(k));
                        for (int i = 0; i < 27; i++) {
                            if (i == 13) continue;
                            long nk = step(k, i);
                            if (byKey.containsKey(nk) && vis.add(nk)) q.add(nk);
                        }
                    }
                    if (comp.size() > best.size()) best = comp;
                }
                if (best.size() < t.goes.size()) {
                    t.goes.clear();
                    t.goes.addAll(best);
                }
            }
            t.goes.sort((a, b) -> b[1] - a[1]);
            return t;
        }

        private boolean stands() {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (long k : wood) {
                int y = TitanShape.ky(k);
                low = Math.min(low, y);
                high = Math.max(high, y);
                layers.computeIfAbsent(y, v -> new ArrayList<>()).add(k);
            }
            base = low;
            for (int y = low; y <= Math.min(high, low + 8); y++) {
                boolean in = false;
                for (long k : layers.getOrDefault(y, List.of())) {
                    int n = 0;
                    for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                        if (w.solid(w.id(TitanShape.kx(k) + o[0], y, TitanShape.kz(k) + o[1]))) n++;
                    in |= n >= 2;
                }
                base = y;
                if (!in) break;
            }
            int minX = Integer.MAX_VALUE,
                    maxX = Integer.MIN_VALUE,
                    minZ = Integer.MAX_VALUE,
                    maxZ = Integer.MIN_VALUE;
            for (long k : wood) {
                int x = TitanShape.kx(k), z = TitanShape.kz(k);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
            for (long k : crown) {
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                high = Math.max(high, y);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
            t.tall = high + 1 - base;
            t.cut = base + (t.tall >= 9 ? 2 : 1);
            if (t.tall <= 3 && crown.isEmpty() && wood.size() <= 6) {
                t.loose = true;
                for (long k : wood) {
                    int[] c = cell(k);
                    if (w.breaks(c[0], c[1], c[2], c[3])) t.goes.add(c);
                }
                return true;
            }
            int feet = layers.getOrDefault(base, List.of()).size();
            if (feet > (crown.size() >= 8 ? 650 : 16)
                    || maxX - minX >= 116
                    || high - low >= 116
                    || maxZ - minZ >= 116) {
                struck();
                return true;
            }
            return false;
        }

        private boolean takes(int i) {
            boolean log = i < wood.size();
            int[] c = cell(log ? wood.get(i) : leaves.get(i - wood.size()));
            if (!w.breaks(c[0], c[1], c[2], c[3])) {
                t.why = "nothing may change there";
                t.goes.clear();
                t.stump.clear();
                return false;
            }
            for (int j = 0; j < 6; j++)
                if (made.test(
                        w.id(
                                c[0] + (j == 0 ? 1 : j == 1 ? -1 : 0),
                                c[1] + (j == 2 ? 1 : j == 3 ? -1 : 0),
                                c[2] + (j == 4 ? 1 : j == 5 ? -1 : 0)))) {
                    t.why = "somebody has built there";
                    t.goes.clear();
                    t.stump.clear();
                    return false;
                }
            (log && c[1] < t.cut ? t.stump : t.goes).add(c);
            return true;
        }
    }
}
