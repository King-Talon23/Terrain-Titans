package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.DebrisPhysicsManager.*;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DebrisSettlementHandler {
    public record Green(TitanPart p, TitanPart.Cell c, Map<Long, int[]> where) {}

    static final class Crumble {
        final World w;
        final String name;
        final List<int[]> left = new ArrayList<>();
        final double size;
        int t = -28;

        Crumble(World w, String name, List<RubbleBodySimulator.Cell> way, double scale) {
            this.w = w;
            this.name = name;
            size = Math.sqrt(scale);
            for (RubbleBodySimulator.Cell c : way) left.add(new int[] {c.x, c.y, c.z, 100});
        }

        boolean tick(Store<EntityStore> es) {
            t++;
            if (t < 0) return false;
            if (left.isEmpty()) return true;
            boolean starts = t == 0 || t == 14 || t == 26;
            if (starts) {
                for (int[] c : left) c[3] = t == 0 ? 75 : t == 14 ? 45 : 18;
                FootstepCrushHandler.crack(w, left);
                int[] c = left.get(0);
                SleepingTitanManager.effect(
                        es,
                        "shake",
                        new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                        0.1,
                        0.5,
                        name,
                        "brute",
                        0,
                        null);
            }
            if (t < 36) {
                if (t % 4 == 0) {
                    int[] c = left.get(TitanEngine.rng.nextInt(left.size()));
                    SleepingTitanManager.dust(
                            es,
                            "pebbles",
                            new Vector3d(c[0] + 0.5, c[1], c[2] + 0.5),
                            0.5,
                            block(c));
                }
                return false;
            }
            if (t % 4 != 0) return false;
            for (int i = 0; i < 2 && !left.isEmpty(); i++) {
                int[] c = left.remove(0);
                int id = TitanEngine.worldBlock(w, c[0], c[1], c[2]);
                if (id <= 0 || OreDistribution.is(id)) continue;
                String of = block(c);
                if (!BlockReleaseQueue.set(w, c[0], c[1], c[2], id, 0, 0, 0, 0)) continue;
                JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                Map<Long, Integer> all = rubble.get(w);
                if (all != null) all.remove(TitanShape.key(c[0], c[1], c[2]));
                SleepingTitanManager.dust(
                        es, "tear", new Vector3d(c[0] + 0.5, c[1] + 0.3, c[2] + 0.5), 0.7, of);
            }
            if (left.isEmpty()) TitanEngine.log("SETTLE: " + name + ": the way out is open");
            return left.isEmpty();
        }

        String block(int[] c) {
            int id = TitanEngine.worldBlock(w, c[0], c[1], c[2]);
            return id <= 0 ? null : TitanEngine.blockName(id);
        }
    }

    public record Leaf(TitanPart p, TitanPart.Cell c, boolean leaf) {}

    static List<TitanPart.Cell> pruneSkinnyTwigs(List<TitanPart.Cell> piece) {
        if (piece.size() < 8) return List.of();
        Set<Long> solidKeys = new HashSet<>(piece.size() * 2);
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX;
        int maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        for (TitanPart.Cell c : piece) {
            if (TitanEngine.isSolid(c.id()) && !leafy(c.id())) {
                solidKeys.add(TitanShape.key(c.x(), c.y(), c.z()));
                minX = Math.min(minX, c.x());
                maxX = Math.max(maxX, c.x());
                minY = Math.min(minY, c.y());
                maxY = Math.max(maxY, c.y());
                minZ = Math.min(minZ, c.z());
                maxZ = Math.max(maxZ, c.z());
            }
        }
        int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        int thinAxes = (sx == 1 ? 1 : 0) + (sy == 1 ? 1 : 0) + (sz == 1 ? 1 : 0);
        if (thinAxes >= 2) return List.of();
        int minSpan = Math.min(sx, Math.min(sy, sz));
        int maxSpan = Math.max(sx, Math.max(sy, sz));
        int midSpan = sx + sy + sz - minSpan - maxSpan;
        if (minSpan == 1 && maxSpan >= 5 && midSpan <= 2) return List.of();
        List<TitanPart.Cell> out = new ArrayList<>(piece.size());
        for (TitanPart.Cell c : piece) {
            if (leafy(c.id()) || !TitanEngine.isSolid(c.id())) continue;
            int adj = 0;
            for (int[] d : FACES) {
                if (solidKeys.contains(TitanShape.key(c.x() + d[0], c.y() + d[1], c.z() + d[2])))
                    adj++;
            }
            if (adj >= 3) out.add(c);
        }
        return out.size() >= 8 ? out : List.of();
    }

    public static List<List<TitanPart.Cell>> connectedComponents(List<TitanPart.Cell> list) {
        Map<Long, TitanPart.Cell> byKey = new HashMap<>(list.size() * 2);
        for (TitanPart.Cell c : list) byKey.put(TitanShape.key(c.x(), c.y(), c.z()), c);
        Set<Long> seen = new HashSet<>(list.size() * 2);
        List<List<TitanPart.Cell>> out = new ArrayList<>();
        java.util.ArrayDeque<TitanPart.Cell> q = new java.util.ArrayDeque<>();
        for (TitanPart.Cell start : list) {
            long sk = TitanShape.key(start.x(), start.y(), start.z());
            if (!seen.add(sk)) continue;
            List<TitanPart.Cell> comp = new ArrayList<>();
            q.add(start);
            while (!q.isEmpty()) {
                TitanPart.Cell cur = q.poll();
                comp.add(cur);
                for (int[] d : FACES) {
                    long nk = TitanShape.key(cur.x() + d[0], cur.y() + d[1], cur.z() + d[2]);
                    TitanPart.Cell nb = byKey.get(nk);
                    if (nb != null && seen.add(nk)) q.add(nb);
                }
            }
            out.add(comp);
        }
        return out;
    }

    public static List<List<TitanPart.Cell>> shatterPieces(
            List<TitanPart.Cell> left,
            List<TitanPart.Cell> right,
            Vector3d strike,
            boolean brittle,
            boolean hardImpact) {
        List<List<TitanPart.Cell>> comps = new ArrayList<>();
        comps.addAll(connectedComponents(left));
        comps.addAll(connectedComponents(right));
        if (!brittle || !hardImpact || comps.size() > 3) return comps;
        comps.sort((a, b) -> Integer.compare(b.size(), a.size()));
        List<List<TitanPart.Cell>> extras = new ArrayList<>();
        for (int targetSize : new int[] {1, 3}) {
            List<TitanPart.Cell> hostComp = comps.get(0);
            if (hostComp.size() < targetSize + 6) break;
            List<TitanPart.Cell> peeled = peelConnected(hostComp, strike, targetSize);
            if (peeled != null) extras.add(peeled);
        }
        comps.addAll(extras);
        return comps;
    }

    static List<TitanPart.Cell> peelConnected(
            List<TitanPart.Cell> hostComp, Vector3d strike, int targetSize) {
        List<TitanPart.Cell> ordered = new ArrayList<>(hostComp);
        ordered.sort(
                java.util.Comparator.comparingDouble(
                        c -> strike.distanceSquared(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5)));
        Map<Long, TitanPart.Cell> byKey = new HashMap<>(hostComp.size() * 2);
        for (TitanPart.Cell c : hostComp) byKey.put(TitanShape.key(c.x(), c.y(), c.z()), c);
        for (int attempt = 0; attempt < Math.min(6, ordered.size()); attempt++) {
            TitanPart.Cell seed = ordered.get(attempt);
            List<TitanPart.Cell> picked = new ArrayList<>(targetSize);
            Set<Long> pickedKeys = new HashSet<>();
            java.util.ArrayDeque<TitanPart.Cell> q = new java.util.ArrayDeque<>();
            long sk = TitanShape.key(seed.x(), seed.y(), seed.z());
            pickedKeys.add(sk);
            q.add(seed);
            while (!q.isEmpty() && picked.size() < targetSize) {
                TitanPart.Cell cur = q.poll();
                picked.add(cur);
                if (picked.size() >= targetSize) break;
                for (int[] d : FACES) {
                    long nk = TitanShape.key(cur.x() + d[0], cur.y() + d[1], cur.z() + d[2]);
                    TitanPart.Cell nb = byKey.get(nk);
                    if (nb != null && pickedKeys.add(nk)) q.add(nb);
                }
            }
            if (picked.size() != targetSize) continue;
            Set<Long> exclude = new HashSet<>(picked.size() * 2);
            for (TitanPart.Cell c : picked) exclude.add(TitanShape.key(c.x(), c.y(), c.z()));
            List<TitanPart.Cell> rem = new ArrayList<>(hostComp.size() - picked.size());
            for (TitanPart.Cell c : hostComp)
                if (!exclude.contains(TitanShape.key(c.x(), c.y(), c.z()))) rem.add(c);
            if (connectedComponents(rem).size() == 1) {
                hostComp.clear();
                hostComp.addAll(rem);
                return picked;
            }
        }
        return null;
    }

    static final int[][] FACES = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    static boolean structural(TitanPart.Cell c) {
        int s = DebrisSnapshotManager.sort(c.id());
        return c.filler() == 0
                && (s == DebrisSnapshotManager.WOOD || s == DebrisSnapshotManager.ROCK);
    }

    public static boolean lies(World w, int x, int y, int z) {
        Map<Long, Integer> all = rubble.get(w);
        return all != null && all.containsKey(TitanShape.key(x, y, z));
    }

    public static void markRubble(World w, int x, int y, int z, int id) {
        rubble.computeIfAbsent(w, k -> new HashMap<>()).put(TitanShape.key(x, y, z), id);
    }

    public static List<List<long[]>> findUnsupportedDebris(
            Set<Long> rubbleKeys,
            List<int[]> removed,
            java.util.function.Predicate<long[]> solidWorld) {
        Set<Long> gone = new HashSet<>(removed.size() * 2);
        for (int[] c : removed) gone.add(TitanShape.key(c[0], c[1], c[2]));
        Set<Long> seeds = new HashSet<>();
        for (int[] c : removed) {
            long above = TitanShape.key(c[0], c[1] + 1, c[2]);
            if (rubbleKeys.contains(above) && !gone.contains(above)) seeds.add(above);
        }
        if (seeds.isEmpty()) return List.of();
        Set<Long> visited = new HashSet<>();
        List<List<long[]>> unsupported = new ArrayList<>();
        for (long seed : seeds) {
            if (!visited.add(seed)) continue;
            List<long[]> comp = new ArrayList<>();
            Set<Long> compKeys = new HashSet<>();
            java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
            q.add(seed);
            compKeys.add(seed);
            while (!q.isEmpty() && comp.size() < 64) {
                long k = q.poll();
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                comp.add(new long[] {x, y, z, k});
                for (int[] d : FACES) {
                    long nk = TitanShape.key(x + d[0], y + d[1], z + d[2]);
                    if (rubbleKeys.contains(nk) && !gone.contains(nk) && visited.add(nk)) {
                        compKeys.add(nk);
                        q.add(nk);
                    }
                }
            }
            boolean hasSupport = false;
            for (long[] cell : comp) {
                long belowKey = TitanShape.key((int) cell[0], (int) cell[1] - 1, (int) cell[2]);
                if (compKeys.contains(belowKey) || gone.contains(belowKey)) continue;
                if (solidWorld.test(new long[] {cell[0], cell[1] - 1, cell[2]})) {
                    hasSupport = true;
                    break;
                }
            }
            if (!hasSupport) unsupported.add(comp);
        }
        return unsupported;
    }

    static void wakeSupported(World w, List<int[]> removed) {
        if (removed == null || removed.isEmpty()) return;
        Map<Long, Integer> allRubble = rubble.get(w);
        if (allRubble == null || allRubble.isEmpty()) return;
        List<List<long[]>> comps =
                findUnsupportedDebris(
                        allRubble.keySet(),
                        removed,
                        pos -> {
                            int id =
                                    TitanEngine.worldBlock(
                                            w, (int) pos[0], (int) pos[1], (int) pos[2]);
                            return id > 0 && TitanEngine.isSolid(id);
                        });
        if (comps.isEmpty()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (List<long[]> comp : comps) {
            if (!DebrisSnapshotManager.admitDebris(1)) break;
            List<int[]> worldCells = new ArrayList<>(comp.size());
            int ax = Integer.MAX_VALUE, ay = ax, az = ax;
            for (long[] c : comp) {
                int x = (int) c[0], y = (int) c[1], z = (int) c[2];
                int cur = TitanEngine.worldBlock(w, x, y, z);
                if (cur <= 0 || !TitanEngine.isSolid(cur)) continue;
                allRubble.remove(c[3]);
                worldCells.add(new int[] {x, y, z, cur});
                ax = Math.min(ax, x);
                ay = Math.min(ay, y);
                az = Math.min(az, z);
            }
            if (worldCells.isEmpty()) continue;
            List<TitanPart.Cell> map = new ArrayList<>(worldCells.size());
            Vector3d mid = new Vector3d();
            for (int[] c : worldCells) {
                map.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3]));
                mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            }
            mid.div(worldCells.size());
            String label = "woke" + (++fractures);
            TitanEngine.createPart(
                    w,
                    es,
                    label,
                    map,
                    null,
                    null,
                    new Vector3d(mid).sub(ax, ay, az),
                    List.of(),
                    "elite",
                    mid,
                    new Quaterniond(),
                    null,
                    null,
                    m -> {},
                    q -> {
                        q.pos.set(mid);
                        q.rot.identity();
                        for (int[] c : worldCells) {
                            BlockReleaseQueue.set(
                                    w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                            JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                        }
                        DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, q, null);
                        RubbleBodySimulator.Body b = f.body(q);
                        if (b != null) b.v.set(0, -1.5, 0);
                        TitanEngine.log(
                                "DEBRIS WAKE "
                                        + label
                                        + " blocks="
                                        + worldCells.size()
                                        + " at="
                                        + TitanEngine.formatVector(mid));
                    });
        }
    }

    static void press(World w, int[] c, java.util.Set<Long> going, Map<Long, Integer> all) {
        for (int y = c[1] - 1; y > c[1] - 24; y--) {
            int id = TitanEngine.worldBlock(w, c[0], y, c[2]);
            if (id <= 0 || going.contains(TitanShape.key(c[0], y, c[2])) || OreDistribution.is(id))
                continue;
            String n = TitanEngine.blockName(id);
            if (!n.startsWith("Rock_") && !n.startsWith("Soil_")
                    || SleepingTitanManager.unbreakable(w, java.util.Set.of(id)) != null) continue;
            if (!BlockReleaseQueue.set(w, c[0], y, c[2], id, c[3], 0, 0, BlockReleaseQueue.SILENT))
                continue;
            BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
            JoltPhysicsWorld.markDirty(w, c[0], y, c[2]);
            JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
            all.computeIfPresent(TitanShape.key(c[0], y, c[2]), (k, v) -> c[3]);
            return;
        }
    }

    public static boolean crush(World w, TitanBody k, String who, String cls) {
        Map<Long, Integer> all = rubble.get(w);
        if (all == null) return false;
        return smash(w, k, who, cls, all, inWay(all, k), "in its way");
    }

    public static boolean clear(
            World w,
            TitanBody k,
            String who,
            String cls,
            double x,
            double z,
            double r,
            double low) {
        Map<Long, Integer> all = rubble.get(w);
        return all != null
                && smash(
                        w,
                        k,
                        who,
                        cls,
                        all,
                        over(all, x, z, r, low, k.scale),
                        "where it has to stand");
    }

    static List<int[]> over(
            Map<Long, Integer> all, double x, double z, double r, double low, double s) {
        List<int[]> hit = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : all.entrySet()) {
            int a = TitanShape.kx(e.getKey()),
                    b = TitanShape.ky(e.getKey()),
                    c = TitanShape.kz(e.getKey());
            if (b + 1 > low && b < low + 40 * s && Math.hypot(a + 0.5 - x, c + 0.5 - z) < r)
                hit.add(new int[] {a, b, c, e.getValue()});
        }
        hit.sort(java.util.Comparator.comparingInt(c -> -c[1]));
        int most = (int) Math.ceil(260 * s * s);
        return hit.size() > most ? new ArrayList<>(hit.subList(0, most)) : hit;
    }

    static boolean smash(
            World w,
            TitanBody k,
            String who,
            String cls,
            Map<Long, Integer> all,
            List<int[]> hit,
            String why) {
        if (hit.isEmpty()) return false;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Map<Long, int[]> byKey = new HashMap<>(hit.size() * 2);
        for (int[] c : hit) {
            int cur = TitanEngine.worldBlock(w, c[0], c[1], c[2]);
            if (cur > 0 && TitanEngine.isSolid(cur)) {
                byKey.put(TitanShape.key(c[0], c[1], c[2]), new int[] {c[0], c[1], c[2], cur});
            } else {
                all.remove(TitanShape.key(c[0], c[1], c[2]));
            }
        }
        if (byKey.isEmpty()) return false;
        Set<Long> seen = new HashSet<>(byKey.size() * 2);
        List<List<int[]>> clusters = new ArrayList<>();
        java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
        for (long start : byKey.keySet()) {
            if (!seen.add(start)) continue;
            List<int[]> comp = new ArrayList<>();
            q.add(start);
            while (!q.isEmpty() && comp.size() < 96) {
                long cur = q.poll();
                int[] cell = byKey.get(cur);
                comp.add(cell);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            long nk = TitanShape.key(cell[0] + dx, cell[1] + dy, cell[2] + dz);
                            if (byKey.containsKey(nk) && seen.add(nk)) q.add(nk);
                        }
            }
            clusters.add(comp);
        }
        clusters.sort((a, b) -> Integer.compare(b.size(), a.size()));
        TitanEngine.log(
                "walk "
                        + who
                        + ": kicks/displaces "
                        + byKey.size()
                        + " blocks of settled rubble ("
                        + clusters.size()
                        + " clusters) "
                        + why);
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int launched = 0;
        for (List<int[]> comp : clusters) {
            for (int[] c : comp) all.remove(TitanShape.key(c[0], c[1], c[2]));
            if (comp.size() >= 4 && launched < 4 && DebrisSnapshotManager.admitDebris(1)) {
                int ax = Integer.MAX_VALUE, ay = ax, az = ax;
                Vector3d mid = new Vector3d();
                for (int[] c : comp) {
                    ax = Math.min(ax, c[0]);
                    ay = Math.min(ay, c[1]);
                    az = Math.min(az, c[2]);
                    mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                }
                mid.div(comp.size());
                List<TitanPart.Cell> map = new ArrayList<>(comp.size());
                for (int[] c : comp)
                    map.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3]));
                Vector3d out = new Vector3d(mid.x - k.centre().x, 0, mid.z - k.centre().z);
                if (out.lengthSquared() < 1e-4) out.set(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
                else out.normalize();
                Vector3d kickV = new Vector3d(out.x * 4.6, 2.2, out.z * 4.6);
                Vector3d kickW =
                        new Vector3d(
                                out.z * 1.6,
                                (TitanEngine.rng.nextDouble() - 0.5) * 1.2,
                                -out.x * 1.6);
                String label = "kicked" + (++fractures);
                TitanEngine.createPart(
                        w,
                        es,
                        label,
                        map,
                        null,
                        null,
                        new Vector3d(mid).sub(ax, ay, az),
                        List.of(),
                        "elite",
                        mid,
                        new Quaterniond(),
                        null,
                        null,
                        m -> {},
                        p -> {
                            p.pos.set(mid);
                            p.rot.identity();
                            for (int[] c : comp) {
                                BlockReleaseQueue.set(
                                        w,
                                        c[0],
                                        c[1],
                                        c[2],
                                        c[3],
                                        0,
                                        0,
                                        0,
                                        BlockReleaseQueue.SILENT);
                                JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                            }
                            DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, p, null);
                            RubbleBodySimulator.Body b = f.body(p);
                            if (b != null) {
                                b.v.set(kickV);
                                b.w.set(kickW);
                            }
                        });
                launched++;
            } else {
                for (int[] c : comp) {
                    if (OreDistribution.is(c[3])) {
                        press(w, c, seen, all);
                    } else {
                        DestructibleTerrain.displaceBlockToRimPublic(
                                w,
                                eye,
                                c[0],
                                c[1],
                                c[2],
                                c[3],
                                k.centre().x,
                                k.centre().z,
                                Math.max(3.0, 5.0 * k.scale));
                    }
                }
            }
        }
        return true;
    }

    static List<int[]> inWay(Map<Long, Integer> all, TitanBody k) {
        boolean lying = k.lying();
        double yaw = k.hasGoal ? k.straight() : k.yaw(),
                sn = Math.sin(yaw),
                cs = Math.cos(yaw),
                s = k.scale,
                low = k.groundY() + (lying ? 0.45 : 0.7) * k.climbs() * s;
        List<int[]> hit = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : all.entrySet()) {
            int x = TitanShape.kx(e.getKey()),
                    y = TitanShape.ky(e.getKey()),
                    z = TitanShape.kz(e.getKey());
            if (y + 1 <= low || y > low + 40 * s) continue;
            double dx = x + 0.5 - k.centre().x,
                    dz = z + 0.5 - k.centre().z,
                    side = dx * cs - dz * sn,
                    ahead = dx * sn + dz * cs;
            if (Math.abs(side) < (lying ? 18 : 14) * s
                    && ahead > (lying ? 12 : -6) * s
                    && ahead < (lying ? 58 : 28) * s) hit.add(new int[] {x, y, z, e.getValue()});
        }
        hit.sort(java.util.Comparator.comparingInt(c -> -c[1]));
        int most = (int) Math.ceil(35 * s * s);
        return hit.size() > most ? new ArrayList<>(hit.subList(0, most)) : hit;
    }

    static int upright(Quaterniond q) {
        if (q.transform(new Vector3d(0, 1, 0)).y < Math.cos(Math.toRadians(20))) return -1;
        Vector3d f = q.transform(new Vector3d(0, 0, 1));
        return Math.floorMod((int) Math.round(Math.atan2(f.x, f.z) / (Math.PI / 2)), 4);
    }

    private DebrisSettlementHandler() {}
}
