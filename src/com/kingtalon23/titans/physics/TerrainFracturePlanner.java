package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.DestructibleTerrain.*;
import static com.kingtalon23.titans.physics.StructuralMechanicsSolver.*;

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

    public static final int MAX_BFS_CELLS = 760;

    static final int KIND_AIR = 0, KIND_SOFT = 1, KIND_GROUND = 2, KIND_STRUCTURE = 3;
    static final int MODE_BREACH_CHUNK = 0, MODE_GRAVITY_DROP = 1, MODE_PIVOT_TOPPLE = 2;

    interface BlockQuery {
        int kind(int x, int y, int z);

        int id(int x, int y, int z);

        default int maxOverhang(int id) {
            return materialProps(BreakMaterial.of(id)).maxOverhang();
        }
    }

    static List<List<int[]>> findUnsupportedAndCantilever(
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

    static List<List<int[]>> voronoiSplit(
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

        comps.sort((a, b) -> Integer.compare(b.size(), a.size()));
        List<List<int[]>> major = new ArrayList<>();
        List<List<int[]>> minor = new ArrayList<>();
        for (List<int[]> c : comps) {
            if (c.size() >= MIN_HERO_ISLAND_BLOCKS || major.isEmpty()) major.add(c);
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
                                    + (hc[1] - sample[1]) * (hc[1] - sample[1])
                                    + (hc[2] - sample[2]) * (hc[2] - sample[2]);
                    if (d < bestDist) {
                        bestDist = d;
                        bestHost = host;
                    }
                }
            }
            bestHost.addAll(m);
        }
        return splitElongatedSlabs(major);
    }

    static List<List<int[]>> splitElongatedSlabs(List<List<int[]>> chunks) {
        List<List<int[]>> out = new ArrayList<>(chunks.size());
        ArrayDeque<List<int[]>> q = new ArrayDeque<>(chunks);
        while (!q.isEmpty()) {
            List<int[]> c = q.poll();
            if (c.size() < 24 || out.size() + q.size() >= 6) {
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
            if (hi < 7 || (double) hi / lo < 2.8) {
                out.add(c);
                continue;
            }
            int axis = (hi == sx) ? 0 : (hi == sy) ? 1 : 2;
            int mid = (axis == 0 ? (minX + maxX) : axis == 1 ? (minY + maxY) : (minZ + maxZ)) / 2;
            List<int[]> a = new ArrayList<>(), b = new ArrayList<>();
            for (int[] v : c) {
                if (v[axis] <= mid) a.add(v);
                else b.add(v);
            }
            if (a.size() >= MIN_HERO_ISLAND_BLOCKS && b.size() >= MIN_HERO_ISLAND_BLOCKS) {
                q.add(a);
                q.add(b);
            } else {
                out.add(c);
            }
        }
        return out;
    }

    static int classifyIslandMode(int height, int spanX, int spanZ, int blocks) {
        int baseWidth = Math.max(1, Math.min(spanX, spanZ));
        int maxHoriz = Math.max(spanX, spanZ);
        if (height >= 6 && height >= baseWidth * 2 && maxHoriz <= height) return MODE_PIVOT_TOPPLE;
        if (maxHoriz >= height || blocks >= 45) return MODE_GRAVITY_DROP;
        return MODE_BREACH_CHUNK;
    }

    static void computeIslandMotion(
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
                && activeDebrisGrids < MAX_DEBRIS_GRIDS
                && totalActiveGrids < MAX_TOTAL_GRIDS;
    }

    static final Quaterniond[] ORTHO_24 = buildOrtho24();

    static Quaterniond[] buildOrtho24() {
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

    static Quaterniond nearestOrtho(Quaterniond q) {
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
