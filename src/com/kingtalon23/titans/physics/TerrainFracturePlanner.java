package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TerrainFracturePlanner {
    public static final int MIN_HERO_ISLAND_BLOCKS = 12;
    public static final int MAX_BFS_CELLS = 2400;
    public static final int KIND_AIR = 0, KIND_SOFT = 1, KIND_GROUND = 2, KIND_STRUCTURE = 3;
    public static final int MODE_BREACH_CHUNK = 0, MODE_GRAVITY_DROP = 1, MODE_PIVOT_TOPPLE = 2;

    public interface BlockQuery {
        int kind(int x, int y, int z);

        int id(int x, int y, int z);

        default int maxOverhang(int id) {
            return StructuralMechanicsSolver.materialProps(BreakMaterial.of(id)).maxOverhang();
        }
    }

    public static List<List<int[]>> findUnsupportedAndCantilever(
            List<int[]> brokenSeam, BlockQuery q, int maxGroundY) {
        Set<Long> brokenSet = new HashSet<>();
        for (int[] c : brokenSeam) brokenSet.add(TitanShape.key(c[0], c[1], c[2]));
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

        Map<Long, int[]> local = new HashMap<>();
        ArrayDeque<int[]> expand = new ArrayDeque<>();
        for (int[] seed : brokenSeam) {
            for (int[] d : dirs) {
                int nx = seed[0] + d[0], ny = seed[1] + d[1], nz = seed[2] + d[2];
                long nk = TitanShape.key(nx, ny, nz);
                if (brokenSet.contains(nk) || local.containsKey(nk)) continue;
                if (q.kind(nx, ny, nz) != KIND_STRUCTURE) continue;
                int[] cell = new int[] {nx, ny, nz, q.id(nx, ny, nz)};
                local.put(nk, cell);
                expand.add(cell);
            }
        }
        while (!expand.isEmpty() && local.size() < MAX_BFS_CELLS) {
            int[] cur = expand.poll();
            for (int[] d : dirs) {
                int ax = cur[0] + d[0], ay = cur[1] + d[1], az = cur[2] + d[2];
                long ak = TitanShape.key(ax, ay, az);
                if (brokenSet.contains(ak) || local.containsKey(ak)) continue;
                if (q.kind(ax, ay, az) != KIND_STRUCTURE) continue;
                int[] cell = new int[] {ax, ay, az, q.id(ax, ay, az)};
                local.put(ak, cell);
                expand.add(cell);
                if (local.size() >= MAX_BFS_CELLS) break;
            }
        }
        if (local.isEmpty()) return List.of();

        Map<Long, Integer> dist = new HashMap<>(local.size() * 2);
        ArrayDeque<long[]> pq = new ArrayDeque<>();
        for (Map.Entry<Long, int[]> e : local.entrySet()) {
            long k = e.getKey();
            int[] c = e.getValue();
            boolean grounded = false;
            for (int[] d : dirs) {
                int ax = c[0] + d[0], ay = c[1] + d[1], az = c[2] + d[2];
                int ak = q.kind(ax, ay, az);
                if (ak == KIND_GROUND && ay <= maxGroundY) {
                    grounded = true;
                    break;
                }
                if (ak == KIND_STRUCTURE
                        && ay <= maxGroundY + 3
                        && !brokenSet.contains(TitanShape.key(ax, ay, az))
                        && !local.containsKey(TitanShape.key(ax, ay, az))) {
                    grounded = true;
                    break;
                }
            }
            if (grounded) {
                dist.put(k, 0);
                pq.add(new long[] {k, 0});
            }
        }

        while (!pq.isEmpty()) {
            long[] cur = pq.poll();
            long ck = cur[0];
            int cd = (int) cur[1];
            if (cd > dist.getOrDefault(ck, Integer.MAX_VALUE)) continue;
            int[] c = local.get(ck);
            for (int[] d : dirs) {
                if (d[1] < 0) continue;
                int ax = c[0] + d[0], ay = c[1] + d[1], az = c[2] + d[2];
                long ak = TitanShape.key(ax, ay, az);
                int[] nb = local.get(ak);
                if (nb == null) continue;
                int step = (d[1] == 0) ? 1 : 0;
                int nd = cd + step;
                if (nd > q.maxOverhang(nb[3])) continue;
                if (nd < dist.getOrDefault(ak, Integer.MAX_VALUE)) {
                    dist.put(ak, nd);
                    if (step == 0) pq.addFirst(new long[] {ak, nd});
                    else pq.addLast(new long[] {ak, nd});
                }
            }
        }

        Map<Long, int[]> failed = new HashMap<>();
        for (Map.Entry<Long, int[]> e : local.entrySet()) {
            if (!dist.containsKey(e.getKey())) failed.put(e.getKey(), e.getValue());
        }
        int[][] horiz4 = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
        boolean pruned = true;
        for (int pass = 0; pass < 3 && pruned; pass++) {
            pruned = false;
            List<Long> drop = new ArrayList<>();
            for (Map.Entry<Long, int[]> e : local.entrySet()) {
                long k = e.getKey();
                if (failed.containsKey(k)) continue;
                int[] c = e.getValue();
                if (c[1] <= maxGroundY + 2) continue;
                int hNb = 0, allNb = 0;
                for (int[] d : horiz4) {
                    long nk = TitanShape.key(c[0] + d[0], c[1], c[2] + d[2]);
                    if ((local.containsKey(nk) && !failed.containsKey(nk))
                            || (!local.containsKey(nk)
                                    && !brokenSet.contains(nk)
                                    && q.kind(c[0] + d[0], c[1], c[2] + d[2]) == KIND_STRUCTURE))
                        hNb++;
                }
                for (int[] d : dirs) {
                    long nk = TitanShape.key(c[0] + d[0], c[1] + d[1], c[2] + d[2]);
                    if ((local.containsKey(nk) && !failed.containsKey(nk))
                            || (!local.containsKey(nk)
                                    && !brokenSet.contains(nk)
                                    && q.kind(c[0] + d[0], c[1] + d[1], c[2] + d[2])
                                            == KIND_STRUCTURE)) allNb++;
                }
                long upK = TitanShape.key(c[0], c[1] + 1, c[2]);
                boolean hasAbove =
                        (local.containsKey(upK) && !failed.containsKey(upK))
                                || (!local.containsKey(upK)
                                        && !brokenSet.contains(upK)
                                        && q.kind(c[0], c[1] + 1, c[2]) == KIND_STRUCTURE);
                if (hNb == 0 && !hasAbove && c[1] > maxGroundY + 5) drop.add(k);
            }
            for (long k : drop) {
                failed.put(k, local.get(k));
                pruned = true;
            }
        }
        if (failed.isEmpty()) return List.of();

        List<List<int[]>> islands = new ArrayList<>();
        Set<Long> seen = new HashSet<>(failed.size() * 2);
        for (Map.Entry<Long, int[]> e : failed.entrySet()) {
            if (!seen.add(e.getKey())) continue;
            List<int[]> comp = new ArrayList<>();
            ArrayDeque<int[]> q2 = new ArrayDeque<>();
            q2.add(e.getValue());
            while (!q2.isEmpty()) {
                int[] cur = q2.poll();
                comp.add(cur);
                for (int[] d : dirs) {
                    long nk = TitanShape.key(cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]);
                    int[] nb = failed.get(nk);
                    if (nb != null && seen.add(nk)) q2.add(nb);
                }
            }
            islands.add(comp);
        }
        return islands;
    }

    static List<List<int[]>> extractConnectedComponents(List<int[]> island) {
        if (island.size() <= 1) return island.isEmpty() ? List.of() : List.of(island);
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        Map<Long, int[]> map = new HashMap<>(island.size() * 2);
        for (int[] c : island) map.put(TitanShape.key(c[0], c[1], c[2]), c);
        Set<Long> seen = new HashSet<>(island.size() * 2);
        List<List<int[]>> comps = new ArrayList<>();
        for (int[] start : island) {
            long sk = TitanShape.key(start[0], start[1], start[2]);
            if (!seen.add(sk)) continue;
            List<int[]> comp = new ArrayList<>();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(start);
            while (!q.isEmpty()) {
                int[] cur = q.poll();
                comp.add(cur);
                for (int[] d : dirs) {
                    long nk = TitanShape.key(cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]);
                    int[] nb = map.get(nk);
                    if (nb != null && seen.add(nk)) q.add(nb);
                }
            }
            comps.add(comp);
        }
        return comps;
    }

    public static List<List<int[]>> voronoiSplit(
            List<int[]> island, Vector3d impactPoint, int targetChunks, long seed) {
        List<List<int[]>> baseComps = extractConnectedComponents(island);
        if (baseComps.size() > 1) {
            List<List<int[]>> out = new ArrayList<>();
            int perComp = Math.max(1, targetChunks / baseComps.size());
            for (List<int[]> sub : baseComps)
                out.addAll(voronoiSplitConnected(sub, impactPoint, perComp, seed ^ sub.size()));
            return out;
        }
        return voronoiSplitConnected(island, impactPoint, targetChunks, seed);
    }

    private static List<List<int[]>> voronoiSplitConnected(
            List<int[]> island, Vector3d impactPoint, int targetChunks, long seed) {
        if (island.size() < 28 || targetChunks <= 1) return splitElongatedSlabs(List.of(island));
        int k = Math.max(2, Math.min(6, targetChunks));
        java.util.Random rng = new java.util.Random(seed);

        List<int[]> seeds = new ArrayList<>(k);
        int[] first = island.get(0);
        double bestD = 1e18;
        for (int[] c : island) {
            double d = impactPoint.distanceSquared(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            if (d < bestD) {
                bestD = d;
                first = c;
            }
        }
        seeds.add(first);
        while (seeds.size() < k) {
            int[] far = null;
            double farD = -1;
            for (int[] c : island) {
                double minS = 1e18;
                for (int[] s : seeds) {
                    double d =
                            (c[0] - s[0]) * (c[0] - s[0])
                                    + (c[1] - s[1]) * (c[1] - s[1])
                                    + (c[2] - s[2]) * (c[2] - s[2]);
                    if (d < minS) minS = d;
                }
                double jitter = minS * (0.85 + 0.3 * rng.nextDouble());
                if (jitter > farD) {
                    farD = jitter;
                    far = c;
                }
            }
            if (far == null) break;
            seeds.add(far);
        }

        List<List<int[]>> buckets = new ArrayList<>(seeds.size());
        for (int i = 0; i < seeds.size(); i++) buckets.add(new ArrayList<>());
        for (int[] c : island) {
            int bestIdx = 0;
            double bestScore = 1e18;
            for (int i = 0; i < seeds.size(); i++) {
                int[] s = seeds.get(i);
                double d =
                        Math.sqrt(
                                (c[0] - s[0]) * (c[0] - s[0])
                                        + (c[1] - s[1]) * (c[1] - s[1])
                                        + (c[2] - s[2]) * (c[2] - s[2]));
                double jag =
                        0.85
                                * Math.sin(c[0] * 1.13 + i * 2.1)
                                * Math.cos(c[1] * 0.97 - c[2] * 1.07);
                if (d + jag < bestScore) {
                    bestScore = d + jag;
                    bestIdx = i;
                }
            }
            buckets.get(bestIdx).add(c);
        }

        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        List<List<int[]>> comps = new ArrayList<>();
        for (List<int[]> bucket : buckets) {
            if (bucket.isEmpty()) continue;
            Map<Long, int[]> map = new HashMap<>(bucket.size() * 2);
            for (int[] c : bucket) map.put(TitanShape.key(c[0], c[1], c[2]), c);
            Set<Long> seen = new HashSet<>(bucket.size() * 2);
            for (int[] start : bucket) {
                long sk = TitanShape.key(start[0], start[1], start[2]);
                if (!seen.add(sk)) continue;
                List<int[]> comp = new ArrayList<>();
                ArrayDeque<int[]> q = new ArrayDeque<>();
                q.add(start);
                while (!q.isEmpty()) {
                    int[] cur = q.poll();
                    comp.add(cur);
                    for (int[] d : dirs) {
                        long nk = TitanShape.key(cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]);
                        int[] nb = map.get(nk);
                        if (nb != null && seen.add(nk)) q.add(nb);
                    }
                }
                comps.add(comp);
            }
        }

        return mergeSkinnyOrSmallFragments(splitElongatedSlabs(mergeSkinnyOrSmallFragments(comps)));
    }

    public static List<List<int[]>> splitIceFloes(
            List<int[]> iceBlocks, Vector3d impactPoint, int targetFloes, long seed) {
        if (iceBlocks.size() < 12 || targetFloes <= 1) return List.of(iceBlocks);
        int k = Math.max(2, Math.min(5, targetFloes));
        java.util.Random rng = new java.util.Random(seed);
        List<int[]> seeds = new ArrayList<>(k);
        int[] first = iceBlocks.get(0);
        double bestD = 1e18;
        for (int[] c : iceBlocks) {
            double d = impactPoint.distanceSquared(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            if (d < bestD) {
                bestD = d;
                first = c;
            }
        }
        seeds.add(first);
        while (seeds.size() < k) {
            int[] far = null;
            double farD = -1;
            for (int[] c : iceBlocks) {
                double minS = 1e18;
                for (int[] s : seeds) {
                    double d = (c[0] - s[0]) * (c[0] - s[0]) + (c[2] - s[2]) * (c[2] - s[2]);
                    if (d < minS) minS = d;
                }
                double jitter = minS * (0.85 + 0.3 * rng.nextDouble());
                if (jitter > farD) {
                    farD = jitter;
                    far = c;
                }
            }
            if (far == null) break;
            seeds.add(far);
        }
        List<List<int[]>> buckets = new ArrayList<>(seeds.size());
        for (int i = 0; i < seeds.size(); i++) buckets.add(new ArrayList<>());
        for (int[] c : iceBlocks) {
            int bestIdx = 0;
            double bestScore = 1e18;
            for (int i = 0; i < seeds.size(); i++) {
                int[] s = seeds.get(i);
                double d = Math.hypot(c[0] - s[0], c[2] - s[2]);
                double jag =
                        0.65 * Math.sin(c[0] * 1.19 + i * 1.9) * Math.cos(c[2] * 1.09 - i * 0.7);
                if (d + jag < bestScore) {
                    bestScore = d + jag;
                    bestIdx = i;
                }
            }
            buckets.get(bestIdx).add(c);
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        List<List<int[]>> comps = new ArrayList<>();
        for (List<int[]> bucket : buckets) {
            if (bucket.isEmpty()) continue;
            Map<Long, int[]> map = new HashMap<>(bucket.size() * 2);
            for (int[] c : bucket) map.put(TitanShape.key(c[0], c[1], c[2]), c);
            Set<Long> seen = new HashSet<>(bucket.size() * 2);
            for (int[] start : bucket) {
                long sk = TitanShape.key(start[0], start[1], start[2]);
                if (!seen.add(sk)) continue;
                List<int[]> comp = new ArrayList<>();
                ArrayDeque<int[]> q = new ArrayDeque<>();
                q.add(start);
                while (!q.isEmpty()) {
                    int[] cur = q.poll();
                    comp.add(cur);
                    for (int[] d : dirs) {
                        long nk = TitanShape.key(cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]);
                        int[] nb = map.get(nk);
                        if (nb != null && seen.add(nk)) q.add(nb);
                    }
                }
                comps.add(comp);
            }
        }
        if (comps.size() <= 1) return comps;
        comps.sort((a, b) -> Integer.compare(b.size(), a.size()));
        List<List<int[]>> major = new ArrayList<>();
        List<List<int[]>> minor = new ArrayList<>();
        int minPlate = Math.max(6, iceBlocks.size() / (k * 2 + 1));
        for (List<int[]> c : comps) {
            int minX = Integer.MAX_VALUE, minZ = minX, maxX = Integer.MIN_VALUE, maxZ = maxX;
            for (int[] v : c) {
                minX = Math.min(minX, v[0]);
                maxX = Math.max(maxX, v[0]);
                minZ = Math.min(minZ, v[2]);
                maxZ = Math.max(maxZ, v[2]);
            }
            int spanX = maxX - minX + 1, spanZ = maxZ - minZ + 1;
            boolean compactPlate = c.size() >= minPlate && spanX >= 2 && spanZ >= 2;
            if (compactPlate || major.isEmpty()) major.add(new ArrayList<>(c));
            else minor.add(c);
        }
        for (List<int[]> m : minor) {
            int[] sample = m.get(0);
            List<int[]> bestHost = major.get(0);
            double bestDist = 1e18;
            for (List<int[]> host : major) {
                for (int[] hc : host) {
                    double d =
                            (hc[0] - sample[0]) * (hc[0] - sample[0])
                                    + (hc[2] - sample[2]) * (hc[2] - sample[2]);
                    if (d < bestDist) {
                        bestDist = d;
                        bestHost = host;
                    }
                }
            }
            bestHost.addAll(m);
        }
        return major;
    }

    public static List<int[]> raftIceFloeTo3D(List<int[]> flatFloe) {
        int n = flatFloe.size();
        if (n < 8) return flatFloe;
        double cx = 0, cz = 0;
        int baseY = Integer.MAX_VALUE;
        Set<Long> origXZ = new HashSet<>(n * 2);
        for (int[] c : flatFloe) {
            cx += c[0];
            cz += c[2];
            if (c[1] < baseY) baseY = c[1];
            origXZ.add(TitanShape.key(c[0], 0, c[2]));
        }
        cx /= n;
        cz /= n;
        int targetBase = Math.max(9, (int) Math.ceil(n * 0.54));
        int seedX = (int) Math.round(cx), seedZ = (int) Math.round(cz);
        double bestSeedD = 1e18;
        for (int[] c : flatFloe) {
            double d = (c[0] - cx) * (c[0] - cx) + (c[2] - cz) * (c[2] - cz);
            if (d < bestSeedD) {
                bestSeedD = d;
                seedX = c[0];
                seedZ = c[2];
            }
        }
        final double fcx = cx, fcz = cz;
        java.util.PriorityQueue<int[]> pq =
                new java.util.PriorityQueue<>(
                        java.util.Comparator.comparingDouble(a -> {
                            double dist = Math.hypot(a[0] - fcx, a[1] - fcz);
                            double jag = 0.40 * Math.sin(a[0] * 1.31 + a[1] * 0.89);
                            double penalty =
                                    origXZ.contains(TitanShape.key(a[0], 0, a[1])) ? 0.0 : 1.75;
                            return dist + jag + penalty;
                        }));
        Set<Long> visitedXZ = new HashSet<>(targetBase * 4);
        List<int[]> baseCols = new ArrayList<>(targetBase);
        visitedXZ.add(TitanShape.key(seedX, 0, seedZ));
        pq.add(new int[] {seedX, seedZ});
        int[][] dirs4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!pq.isEmpty() && baseCols.size() < targetBase) {
            int[] cur = pq.poll();
            baseCols.add(cur);
            for (int[] d : dirs4) {
                int nx = cur[0] + d[0], nz = cur[1] + d[1];
                if (visitedXZ.add(TitanShape.key(nx, 0, nz))) pq.add(new int[] {nx, nz});
            }
        }
        List<int[]> out = new ArrayList<>(n);
        int bCount = baseCols.size();
        for (int i = 0; i < n; i++) {
            int layer = i / bCount;
            int[] col = baseCols.get(i % bCount);
            out.add(new int[] {col[0], baseY + layer, col[1], flatFloe.get(i)[3]});
        }
        return out;
    }

    public static boolean isSkinnySliver(List<int[]> comp) {
        if (comp.size() < MIN_HERO_ISLAND_BLOCKS) return true;
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX;
        int maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        Set<Long> keys = new HashSet<>(comp.size() * 2);
        for (int[] c : comp) {
            minX = Math.min(minX, c[0]);
            maxX = Math.max(maxX, c[0]);
            minY = Math.min(minY, c[1]);
            maxY = Math.max(maxY, c[1]);
            minZ = Math.min(minZ, c[2]);
            maxZ = Math.max(maxZ, c[2]);
            keys.add(TitanShape.key(c[0], c[1], c[2]));
        }
        int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        int thinAxes = (sx == 1 ? 1 : 0) + (sy == 1 ? 1 : 0) + (sz == 1 ? 1 : 0);
        if (thinAxes >= 2) return true;
        int minSpan = Math.min(sx, Math.min(sy, sz));
        int maxSpan = Math.max(sx, Math.max(sy, sz));
        int midSpan = sx + sy + sz - minSpan - maxSpan;
        if (minSpan == 1 && maxSpan >= 5 && midSpan <= 2) return true;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int bulkyVoxels = 0;
        for (int[] c : comp) {
            int adj = 0;
            for (int[] d : dirs)
                if (keys.contains(TitanShape.key(c[0] + d[0], c[1] + d[1], c[2] + d[2]))) adj++;
            if (adj >= 3) bulkyVoxels++;
        }
        return bulkyVoxels < comp.size() * 0.45;
    }

    static boolean areSixAdjacent(List<int[]> a, List<int[]> b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        Set<Long> setB = new HashSet<>(b.size() * 2);
        for (int[] v : b) setB.add(TitanShape.key(v[0], v[1], v[2]));
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] u : a) {
            for (int[] d : dirs) {
                if (setB.contains(TitanShape.key(u[0] + d[0], u[1] + d[1], u[2] + d[2])))
                    return true;
            }
        }
        return false;
    }

    public static List<List<int[]>> mergeSkinnyOrSmallFragments(List<List<int[]>> comps) {
        if (comps.size() <= 1) return comps;
        comps.sort((a, b) -> Integer.compare(b.size(), a.size()));
        List<List<int[]>> major = new ArrayList<>();
        List<List<int[]>> minor = new ArrayList<>();
        for (List<int[]> c : comps) {
            if ((!isSkinnySliver(c) && c.size() >= MIN_HERO_ISLAND_BLOCKS) || major.isEmpty())
                major.add(new ArrayList<>(c));
            else minor.add(c);
        }
        List<List<int[]>> unmerged = new ArrayList<>();
        for (List<int[]> m : minor) {
            int[] sample = m.get(0);
            List<int[]> bestHost = null;
            double bestDist = 1e18;
            for (List<int[]> host : major) {
                if (!areSixAdjacent(m, host)) continue;
                for (int[] hc : host) {
                    double d =
                            (hc[0] - sample[0]) * (hc[0] - sample[0])
                                    + (hc[1] - sample[1]) * (hc[1] - sample[1])
                                    + (hc[2] - sample[2]) * (hc[2] - sample[2]);
                    if (d < bestDist) {
                        bestDist = d;
                        bestHost = host;
                    }
                }
            }
            if (bestHost != null) bestHost.addAll(m);
            else unmerged.add(m);
        }
        major.addAll(unmerged);
        return major;
    }

    static List<List<int[]>> splitElongatedSlabs(List<List<int[]>> chunks) {
        int cap = chunks.size() >= 5 ? 10 : Math.max(4, chunks.size() + 1);
        List<List<int[]>> out = new ArrayList<>(chunks.size());
        ArrayDeque<List<int[]>> q = new ArrayDeque<>(chunks);
        while (!q.isEmpty()) {
            List<int[]> c = q.poll();
            if (c.size() < 24 || out.size() + q.size() >= cap) {
                out.add(c);
                continue;
            }
            int minX = Integer.MAX_VALUE, minY = minX, minZ = minX;
            int maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
            for (int[] v : c) {
                if (v[0] < minX) minX = v[0];
                if (v[1] < minY) minY = v[1];
                if (v[2] < minZ) minZ = v[2];
                if (v[0] > maxX) maxX = v[0];
                if (v[1] > maxY) maxY = v[1];
                if (v[2] > maxZ) maxZ = v[2];
            }
            int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
            int hi = Math.max(sx, Math.max(sy, sz));
            int lo = Math.max(1, Math.min(sx, Math.min(sy, sz)));
            if (c.size() <= 92 && (hi < 7 || (double) hi / lo < 2.75)) {
                out.add(c);
                continue;
            }
            int axis = (hi == sx) ? 0 : (hi == sy) ? 1 : 2;
            int mid = (axis == 0 ? (minX + maxX) : axis == 1 ? (minY + maxY) : (minZ + maxZ)) / 2;
            List<int[]> a = new ArrayList<>(), b = new ArrayList<>();
            for (int[] v : c) {
                int jag =
                        (int)
                                Math.round(
                                        0.65
                                                * Math.sin(
                                                        v[(axis + 1) % 3] * 1.37
                                                                + v[(axis + 2) % 3] * 0.91));
                if (v[axis] <= mid + jag) a.add(v);
                else b.add(v);
            }
            if (a.size() >= MIN_HERO_ISLAND_BLOCKS && b.size() >= MIN_HERO_ISLAND_BLOCKS) {
                q.addAll(extractConnectedComponents(a));
                q.addAll(extractConnectedComponents(b));
            } else {
                out.add(c);
            }
        }
        return out;
    }

    public static int classifyIslandMode(int height, int spanX, int spanZ, int blocks) {
        int baseWidth = Math.max(1, Math.min(spanX, spanZ));
        int maxHoriz = Math.max(spanX, spanZ);
        if (height >= 6 && height >= baseWidth * 2 && maxHoriz <= height) return MODE_PIVOT_TOPPLE;
        if (maxHoriz >= height || blocks >= 45) return MODE_GRAVITY_DROP;
        return MODE_BREACH_CHUNK;
    }

    public static void computeIslandMotion(
            int mode, Vector3d away, Vector3d titanVel, Vector3d outVel, Vector3d outSpin) {
        Vector3d dir = new Vector3d(away.x, 0, away.z);
        if (dir.lengthSquared() < 1e-6) dir.set(titanVel.x, 0, titanVel.z);
        if (dir.lengthSquared() < 1e-6) dir.set(1, 0, 0);
        dir.normalize();
        double speed = Math.min(14.0, Math.hypot(titanVel.x, titanVel.z));
        if (mode == MODE_PIVOT_TOPPLE) {
            outVel.set(dir).mul(1.4 + speed * 0.14);
            outVel.y = 0.15;
            outSpin.set(dir.z, 0, -dir.x).mul(KinematicRig.clamp(1.15 + speed * 0.06, 1.05, 1.85));
        } else if (mode == MODE_GRAVITY_DROP) {
            outVel.set(titanVel.x * 0.18, -0.8, titanVel.z * 0.18);
            outSpin.set(dir.z, 0, -dir.x).mul(0.28);
        } else {
            outVel.set(dir).mul(2.8 + speed * 0.45);
            outVel.y = 1.2 + Math.min(2.0, speed * 0.15);
            outSpin.set(dir.z, 0.25, -dir.x).mul(0.95);
        }
    }

    static boolean admitHeroDebris(int islandBlocks, int activeDebrisGrids, int totalActiveGrids) {
        return islandBlocks >= MIN_HERO_ISLAND_BLOCKS
                && activeDebrisGrids < DestructibleTerrain.MAX_DEBRIS_GRIDS
                && totalActiveGrids < DestructibleTerrain.MAX_TOTAL_GRIDS;
    }

    private static final Quaterniond[] ORTHO_24 = buildOrtho24();

    private static Quaterniond[] buildOrtho24() {
        List<Quaterniond> list = new ArrayList<>(24);
        int[][] axes = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        Matrix3d m = new Matrix3d();
        for (int[] x : axes) {
            for (int[] y : axes) {
                if (x[0] * y[0] + x[1] * y[1] + x[2] * y[2] != 0) continue;
                int zx = x[1] * y[2] - x[2] * y[1];
                int zy = x[2] * y[0] - x[0] * y[2];
                int zz = x[0] * y[1] - x[1] * y[0];
                m.set(x[0], x[1], x[2], y[0], y[1], y[2], zx, zy, zz);
                list.add(new Quaterniond().setFromNormalized(m).normalize());
            }
        }
        return list.toArray(new Quaterniond[0]);
    }

    public static Quaterniond nearestOrtho(Quaterniond q) {
        Quaterniond best = ORTHO_24[0];
        double bestDot = -1;
        for (Quaterniond cand : ORTHO_24) {
            double d = Math.abs(q.x * cand.x + q.y * cand.y + q.z * cand.z + q.w * cand.w);
            if (d > bestDot) {
                bestDot = d;
                best = cand;
            }
        }
        Quaterniond out = new Quaterniond(best);
        if (q.x * out.x + q.y * out.y + q.z * out.z + q.w * out.w < 0) out.mul(-1);
        return out;
    }

    private TerrainFracturePlanner() {}
}
