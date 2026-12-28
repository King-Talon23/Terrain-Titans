package com.kingtalon23.titans.core;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.prefab.PrefabStore;
import com.hypixel.hytale.server.core.prefab.selection.standard.BlockSelection;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.GroundPhysics;
import com.kingtalon23.titans.shape.SerpentineShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.shape.WhaleShape;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.UndergroundChamber;
import com.kingtalon23.titans.world.DesertDunesAdapter;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.StoneTerrainAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;

public final class TitanSpawner {
    public static final int GRID = TitanEngine.MAX_CHUNKS * 32;
    public static final double MIN_SCALE = 0.6, MAX_SCALE = 3.0;
    static final int DISTANCE = 30;
    public static int count;

    record Prop(String path, List<int[]> cells, int minY, int unknown) {
        int size() {
            int most = 0;
            for (int i = 0; i < 3; i++) {
                int lo = 1 << 20, hi = -lo;
                for (int[] c : cells) {
                    lo = Math.min(lo, c[i]);
                    hi = Math.max(hi, c[i]);
                }
                most = Math.max(most, hi - lo + 1);
            }
            return most;
        }
    }

    public static final class Built {
        public TitanShape.Part src;
        public final Map<Long, int[]> cells = new HashMap<>();
        public int[] min;
        public List<TitanPart.Cell> map;
        List<Vector3i> neck;
        final List<Vector3i> ball = new ArrayList<>();
        final List<long[]> things = new ArrayList<>();
        List<DebrisSnapshotManager.Stand> stands = List.of();
        public final List<Vector3i> heart = new ArrayList<>();
        final List<List<Long>> rawShards = new ArrayList<>();
        final List<List<Vector3i>> voidShards = new ArrayList<>();
        int body, cover, propsPlaced, propsSkipped, propBlocks, trimmed;
    }

    private static final Map<String, Prop> PROPS = new HashMap<>();

    private static Prop prop(String path) {
        if (PROPS.containsKey(path)) return PROPS.get(path);
        Prop p = null;
        try {
            BlockSelection sel = PrefabStore.get().getAssetPrefab(path);
            List<int[]> cells = new ArrayList<>();
            int[] unknown = {0};
            sel.forEachBlock((x, y, z, h) -> {
                int id = h.blockId();
                if (id == BlockType.EMPTY_ID) return;
                BlockType t = BlockType.getAssetMap().getAsset(id);
                if (t == null || t.isUnknown()) {
                    unknown[0]++;
                    return;
                }
                if (t.getId() != null && t.getId().startsWith("Block_Spawner")) return;
                cells.add(new int[] {x, y, z, id, h.rotation(), h.filler()});
            });
            cells.sort((a, b) ->
                    a[1] != b[1] ? a[1] - b[1] : a[0] != b[0] ? a[0] - b[0] : a[2] - b[2]);
            if (cells.isEmpty()) TitanEngine.log("prop " + path + ": no usable blocks");
            else p = new Prop(path, cells, cells.get(0)[1], unknown[0]);
            if (unknown[0] > 0)
                TitanEngine.log(
                        "prop "
                                + path
                                + ": skipped "
                                + unknown[0]
                                + " block(s) with unknown names");
        } catch (RuntimeException e) {
            TitanEngine.log("prop " + path + " failed to load: " + e);
        }
        PROPS.put(path, p);
        return p;
    }

    private static Prop turned(Prop p, @javax.annotation.Nullable double[] to) {
        if (to == null) return p;
        double[] top = new double[3], foot = new double[3];
        int high = p.cells.get(p.cells.size() - 1)[1];
        for (int[] c : p.cells) {
            double[] v = c[1] == p.minY ? foot : c[1] > high - 3 ? top : null;
            if (v != null) {
                v[0] += c[0];
                v[1] += c[2];
                v[2]++;
            }
        }
        double lx = top[0] / Math.max(1, top[2]) - foot[0] / foot[2],
                lz = top[1] / Math.max(1, top[2]) - foot[1] / foot[2];
        if (Math.hypot(lx, lz) < 1) {
            lx = 1;
            lz = 0;
        }
        int best = turns(lx, lz, to);
        if (best == 0) return p;
        var by = com.hypixel.hytale.server.core.prefab.PrefabRotation.VALUES[best];
        List<int[]> cells = new ArrayList<>(p.cells.size());
        for (int[] c : p.cells)
            cells.add(
                    new int[] {
                        by.getX(c[0], c[2]),
                        c[1],
                        by.getZ(c[0], c[2]),
                        c[3],
                        by.getRotation(c[4]),
                        c[5] == 0 ? 0 : by.getFiller(c[5])
                    });
        return new Prop(p.path, cells, p.minY, p.unknown);
    }

    static int turns(double lx, double lz, double[] to) {
        int best = 0;
        double most = -1e9;
        for (int i = 0; i < 4; i++) {
            var r = com.hypixel.hytale.server.core.prefab.PrefabRotation.VALUES[i];
            int a = (int) Math.round(lx * 100), b = (int) Math.round(lz * 100);
            double d = r.getX(a, b) * to[0] + r.getZ(a, b) * to[1];
            if (d > most + 1e-6) {
                most = d;
                best = i;
            }
        }
        return best;
    }

    private static boolean place(
            Built b,
            Prop p,
            int bury,
            int[] spot,
            Set<Long> solid,
            Set<Long> clear,
            double support) {
        int ground = p.minY + bury;
        double sx = 0, sz = 0;
        int n = 0;
        for (int[] c : p.cells)
            if (c[1] == ground) {
                sx += c[0];
                sz += c[2];
                n++;
            }
        if (n == 0) return false;
        int ox = spot[0] - (int) Math.round(sx / n),
                oy = spot[1] + 1 - ground,
                oz = spot[2] - (int) Math.round(sz / n);
        int above = 0, blocked = 0, held = 0;
        Set<Integer> split = new HashSet<>(), multi = new HashSet<>();
        for (int[] c : p.cells) if (c[5] != 0) multi.add(c[3]);
        for (int[] c : p.cells) {
            int x = c[0] + ox, y = c[1] + oy, z = c[2] + oz;
            if (clear.contains(TitanShape.key(x, y, z))) return false;
            boolean hit = solid.contains(TitanShape.key(x, y, z));
            if (hit && multi.contains(c[3])) split.add(c[3]);
            if (c[1] < ground) continue;
            above++;
            if (hit) blocked++;
            if (c[1] == ground)
                for (int d = 1; d <= 3; d++)
                    if (solid.contains(TitanShape.key(x, y - d, z))) {
                        held++;
                        break;
                    }
        }
        if (above == 0 || blocked > above * 0.3 || held < n * support) return false;
        List<Long> thing = new ArrayList<>();
        thing.add((long) spot[1] + 1);
        for (int[] c : p.cells) {
            long k = TitanShape.key(c[0] + ox, c[1] + oy, c[2] + oz);
            if (split.contains(c[3]) || solid.contains(k)) continue;
            b.cells.put(k, new int[] {c[3], c[4], c[5]});
            solid.add(k);
            b.propBlocks++;
            if (c[1] >= ground) thing.add(k);
        }
        b.things.add(thing.stream().mapToLong(Long::longValue).toArray());
        return true;
    }

    static java.util.function.ToIntFunction<String> index =
            s -> BlockType.getAssetMap().getIndex(s);

    public static int blockId(String name, Map<String, Integer> ids, Set<String> missing) {
        return ids.computeIfAbsent(
                name,
                s -> {
                    int i = index.applyAsInt(s);
                    if (i <= BlockType.UNKNOWN_ID) {
                        missing.add(s);
                        return -1;
                    }
                    return i;
                });
    }

    public static List<Built> build(TitanShape g, StringBuilder note) {
        return build(g, note, b -> {});
    }

    public static synchronized List<Built> build(
            TitanShape g, StringBuilder note, Consumer<List<Built>> before) {
        TitanSkin skin = g.skin;
        Map<String, Integer> ids = new HashMap<>();
        if (blockId(g.core, ids, new HashSet<>()) <= 0) {
            ids.put(g.core, index.applyAsInt("Rock_Crystal_Red_Block"));
            note.append(", no block ").append(g.core).append(": the core is red crystal");
        }
        Set<String> missing = new TreeSet<>(), unreadable = new TreeSet<>();
        int fallback = -1;
        for (String s : skin.core.names) {
            fallback = blockId(s, ids, missing);
            if (fallback > 0) break;
        }
        if (fallback <= 0)
            throw new IllegalStateException("skin " + skin.id + " has no valid core block");
        List<Built> out = new ArrayList<>();
        Set<Long> solid = new HashSet<>();
        for (TitanShape.Part q : g.parts) {
            Built b = new Built();
            b.src = q;
            for (Map.Entry<Long, String> e : q.blocks.entrySet()) {
                Byte had = q.vox.get(e.getKey());
                byte layer = had == null ? TitanShape.COVER : had;
                boolean cover = layer == TitanShape.COVER || layer == TitanShape.VINE;
                int id = blockId(e.getValue(), ids, missing);
                if (id <= 0) {
                    if (cover) continue;
                    id = fallback;
                }
                b.cells.put(e.getKey(), new int[] {id, q.rot.getOrDefault(e.getKey(), 0), 0});
                if (cover) b.cover++;
                else {
                    b.body++;
                    solid.add(e.getKey());
                }
            }
            out.add(b);
        }
        for (Built b : out) {
            TitanShape.Part q = b.src;
            Random r = new Random(g.seed * 104729 + q.name.hashCode());
            List<int[]> spots = new ArrayList<>(q.spots);
            if (q.parent == null && !skin.signature.isEmpty() && g.signs())
                signature(b, g, skin, r, spots, solid, note);
            int want = q.propQuota;
            for (int[] s : spots) {
                if (want <= 0 || skin.props.isEmpty()) break;
                boolean ok = false;
                for (int t = 0; t < 4 && !ok; t++) {
                    String path = skin.props.pick(r.nextDouble());
                    Prop p = prop(path);
                    if (p == null) {
                        unreadable.add(path);
                        continue;
                    }
                    if (q.tallest > 0 && p.size() > q.tallest) continue;
                    ok =
                            place(
                                    b,
                                    turned(p, g.leans(s)),
                                    (int) skin.prefab("props", path)[0],
                                    s,
                                    solid,
                                    g.clear,
                                    0.6);
                }
                if (ok) {
                    b.propsPlaced++;
                    want--;
                } else b.propsSkipped++;
            }
        }
        if (skin.corrupted) growVoidShards(g, out, ids, missing, note);
        before.accept(out);
        for (Built b : out) finish(b);
        if (!missing.isEmpty()) note.append(", missing blocks ").append(missing);
        if (!unreadable.isEmpty()) note.append(", unreadable prefabs ").append(unreadable);
        return out;
    }

    private static void signature(
            Built b,
            TitanShape g,
            TitanSkin skin,
            Random r,
            List<int[]> spots,
            Set<Long> solid,
            StringBuilder note) {
        TitanSkin.Pick pick = new TitanSkin.Pick();
        for (int i = 0; i < skin.signature.names.size(); i++) {
            String s = skin.signature.names.get(i);
            if (g.scale >= skin.prefab("signature", s)[1])
                pick.add(
                        s,
                        skin.signature.cum.get(i) - (i == 0 ? 0 : skin.signature.cum.get(i - 1)));
        }
        String path = pick.pick(r.nextDouble());
        Prop p = path == null ? null : prop(path);
        if (p == null) {
            note.append(", no signature prop");
            return;
        }
        List<int[]> high = new ArrayList<>(spots);
        high.sort((u, v) -> v[1] - u[1]);
        boolean ok = false;
        int[] own = g.landmark();
        if (own != null) {
            high = List.of(own);
            spots.removeIf(v -> v[0] == own[0] && v[2] == own[2]);
        }
        for (double support = own != null ? 0.5 : 0.7; support >= 0.3 && !ok; support -= 0.2)
            for (int[] s : high)
                if (place(
                        b,
                        p,
                        (int) skin.prefab("signature", path)[0],
                        s,
                        solid,
                        g.clear,
                        support)) {
                    ok = true;
                    if (own == null) spots.remove(s);
                    break;
                }
        note.append(", signature ")
                .append(path.substring(path.lastIndexOf('/') + 1))
                .append(ok ? "" : " (no room)");
        if (ok) b.propsPlaced++;
        else b.propsSkipped++;
    }

    private static void finish(Built b) {
        int[] body = TitanShape.bounds(b.src);
        int[] lo = new int[3],
                hi = new int[3],
                min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        for (int i = 0; i < 3; i++) {
            int spare = Math.max(0, GRID - (body[i + 3] - body[i] + 1));
            lo[i] = body[i] - (i == 1 ? Math.min(spare, 8) : spare / 2);
            hi[i] = lo[i] + GRID - 1;
        }
        List<Long> keep = new ArrayList<>(b.cells.size());
        for (long k : b.cells.keySet()) {
            int[] c = {TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k)};
            boolean in = true;
            for (int i = 0; i < 3; i++) if (c[i] < lo[i] || c[i] > hi[i]) in = false;
            if (!in) {
                b.trimmed++;
                continue;
            }
            for (int i = 0; i < 3; i++) min[i] = Math.min(min[i], c[i]);
            keep.add(k);
        }
        if (b.trimmed > 0) b.cells.keySet().retainAll(new HashSet<>(keep));
        if (b.cells.size() > 1) {
            Set<Long> vis = new HashSet<>(b.cells.size() * 2);
            List<Long> best = List.of();
            java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
            for (Long start : b.cells.keySet()) {
                if (!vis.add(start)) continue;
                List<Long> comp = new ArrayList<>();
                q.add(start);
                while (!q.isEmpty()) {
                    long k = q.poll();
                    comp.add(k);
                    int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dy = -1; dy <= 1; dy++)
                            for (int dz = -1; dz <= 1; dz++) {
                                if (dx == 0 && dy == 0 && dz == 0) continue;
                                long nk = TitanShape.key(x + dx, y + dy, z + dz);
                                if (b.cells.containsKey(nk) && vis.add(nk)) q.add(nk);
                            }
                }
                if (comp.size() > best.size()) best = comp;
            }
            if (best.size() < b.cells.size()) {
                b.cells.keySet().retainAll(new HashSet<>(best));
                keep = best;
            }
        }
        b.min = min;
        b.map = new ArrayList<>(keep.size());
        for (long k : keep) {
            int[] v = b.cells.get(k);
            Vector3i c = local(b, k);
            b.map.add(new TitanPart.Cell(c.x, c.y, c.z, v[0], v[1], v[2]));
        }
        if (!b.things.isEmpty()) {
            b.stands = new ArrayList<>();
            for (long[] t : b.things) {
                List<int[]> l = new ArrayList<>();
                for (int i = 1; i < t.length; i++) {
                    int[] v = b.cells.get(t[i]);
                    if (v != null) {
                        Vector3i c = local(b, t[i]);
                        l.add(new int[] {c.x, c.y, c.z, v[0], v[1], v[2]});
                    }
                }
                b.stands.addAll(
                        DebrisSnapshotManager.stands(
                                l, (int) t[0] - b.min[1], DebrisSnapshotManager::sort));
            }
        }
        b.neck = new ArrayList<>();
        for (long k : b.src.neck) if (b.cells.containsKey(k)) b.neck.add(local(b, k));
        for (long k : b.src.ball) if (b.cells.containsKey(k)) b.ball.add(local(b, k));
        for (Map.Entry<Long, Byte> e : b.src.vox.entrySet())
            if (e.getValue() == TitanShape.HEART && b.cells.containsKey(e.getKey()))
                b.heart.add(local(b, e.getKey()));
        for (List<Long> raw : b.rawShards) {
            List<Vector3i> loc = new ArrayList<>(raw.size());
            for (long k : raw) if (b.cells.containsKey(k)) loc.add(local(b, k));
            if (!loc.isEmpty()) b.voidShards.add(loc);
        }
    }

    private static void growVoidShards(
            TitanShape g,
            List<Built> out,
            Map<String, Integer> ids,
            Set<String> missing,
            StringBuilder note) {
        int voidId = blockId("Rock_Crystal_Void_Block", ids, missing);
        int purpleId = blockId("Rock_Crystal_Purple_Block", ids, missing);
        int basaltId = blockId("Rock_Basalt", ids, missing);
        int cobbleId = blockId("Rock_Basalt_Cobble", ids, missing);
        int crystalLargeId = blockId("Rock_Crystal_Void_Large", ids, missing);
        int crystalMedId = blockId("Rock_Crystal_Void_Medium", ids, missing);
        if (voidId <= 0) voidId = purpleId;
        if (purpleId <= 0) purpleId = voidId;
        if (voidId <= 0) return;

        String cls = g.cls == null ? "titan" : g.cls.toLowerCase(java.util.Locale.ROOT);
        int target =
                switch (cls) {
                    case "elite" -> 3;
                    case "brute" -> 5;
                    case "titan" -> 7;
                    case "colossus" -> 10;
                    case "primordial" -> 14;
                    default -> 6;
                };

        List<Built> hosts = new ArrayList<>();
        for (Built b : out) {
            if (b.cells.size() < 45) continue;
            String n = b.src.name.toLowerCase(java.util.Locale.ROOT);
            if (b.src.parent == null
                    || n.contains("torso")
                    || n.contains("body")
                    || n.contains("shell")
                    || n.contains("upper")
                    || n.contains("arm")
                    || n.contains("shoulder")
                    || n.contains("back")
                    || n.contains("tail")) {
                hosts.add(b);
            }
        }
        if (hosts.isEmpty() && !out.isEmpty()) hosts.add(out.get(0));
        if (hosts.isEmpty()) return;

        Random r = new Random(g.seed * 0x9E3779B97F4A7C15L ^ 0x517CC1B727220A95L);
        int spikeLen = Math.max(5, Math.min(8, (int) Math.round(6.8 * g.scale)));
        double minSep = Math.max(5.5, 7.2 * g.scale);
        int placed = 0;

        List<Built> plan = new ArrayList<>(target);
        List<double[]> preferredDirs = new ArrayList<>(target);
        Built root = hosts.get(0);
        double[][] rootSlots = {
            {-0.82, 0.56, 0.15},
            {0.82, 0.56, 0.15},
            {0.0, 0.32, 0.88},
            {0.0, 0.65, -0.72},
            {-0.72, 0.28, 0.55},
            {0.72, 0.28, 0.55},
            {-0.65, 0.25, -0.68},
            {0.65, 0.25, -0.68}
        };
        int rootShare = Math.min(rootSlots.length, Math.max(3, (target + 1) / 2));
        for (int i = 0; i < rootShare && plan.size() < target; i++) {
            plan.add(root);
            preferredDirs.add(rootSlots[i]);
        }
        int hi = hosts.size() > 1 ? 1 : 0;
        while (plan.size() < target) {
            Built h = hosts.get(hi);
            plan.add(h);
            String hn = h.src.name.toLowerCase(java.util.Locale.ROOT);
            double sideSign =
                    hn.contains("left") || hn.contains("_l")
                            ? -1.0
                            : (hn.contains("right") || hn.contains("_r")
                                    ? 1.0
                                    : (plan.size() % 2 == 0 ? 1.0 : -1.0));
            preferredDirs.add(new double[] {sideSign * 0.85, 0.38, 0.28});
            if (hosts.size() > 1) {
                hi++;
                if (hi >= hosts.size()) hi = 1;
            }
        }

        Map<Built, List<int[]>> anchors = new HashMap<>();
        for (int slotIdx = 0; slotIdx < plan.size(); slotIdx++) {
            Built b = plan.get(slotIdx);
            double[] pref = preferredDirs.get(slotIdx);
            if (b.cells.isEmpty()) continue;
            double cx = 0, cy = 0, cz = 0;
            for (long k : b.cells.keySet()) {
                cx += TitanShape.kx(k);
                cy += TitanShape.ky(k);
                cz += TitanShape.kz(k);
            }
            cx /= b.cells.size();
            cy /= b.cells.size();
            cz /= b.cells.size();

            int[] bounds = TitanShape.bounds(b.src);
            int yFloor = bounds[1] + (int) Math.ceil((bounds[4] - bounds[1]) * 0.30);
            List<int[]> surface = new ArrayList<>();
            for (long k : b.cells.keySet()) {
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                if (y < yFloor) continue;
                if (b.src.neck.contains(k)) continue;
                boolean exposed =
                        !b.cells.containsKey(TitanShape.key(x + 1, y, z))
                                || !b.cells.containsKey(TitanShape.key(x - 1, y, z))
                                || !b.cells.containsKey(TitanShape.key(x, y + 1, z))
                                || !b.cells.containsKey(TitanShape.key(x, y, z + 1))
                                || !b.cells.containsKey(TitanShape.key(x, y, z - 1));
                if (exposed) surface.add(new int[] {x, y, z});
            }
            if (surface.isEmpty()) continue;

            List<int[]> prev = anchors.computeIfAbsent(b, k -> new ArrayList<>());
            int[] chosen = null;
            double bestScore = -1e9;
            for (int[] cand : surface) {
                boolean tooClose = false;
                for (int[] p : prev) {
                    if (Math.hypot(Math.hypot(cand[0] - p[0], cand[1] - p[1]), cand[2] - p[2])
                            < minSep) {
                        tooClose = true;
                        break;
                    }
                }
                if (tooClose) continue;
                double dx = cand[0] - cx, dy = cand[1] - cy, dz = cand[2] - cz;
                double dlen = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dlen < 1e-3) continue;
                double align = (dx * pref[0] + dy * pref[1] + dz * pref[2]) / dlen;
                double score = align * 10.0 + dlen * 0.15;
                if (score > bestScore) {
                    bestScore = score;
                    chosen = cand;
                }
            }
            if (chosen == null) chosen = surface.get(r.nextInt(surface.size()));
            prev.add(chosen);

            double nx = chosen[0] - cx, ny = chosen[1] - cy, nz = chosen[2] - cz;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-3) {
                nx = pref[0];
                ny = pref[1];
                nz = pref[2];
            } else {
                nx /= len;
                ny /= len;
                nz /= len;
            }
            nx = nx * 0.55 + pref[0] * 0.45;
            ny = Math.max(0.28, ny * 0.55 + pref[1] * 0.45);
            nz = nz * 0.55 + pref[2] * 0.45;
            double nlen = Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= nlen;
            ny /= nlen;
            nz /= nlen;

            if (basaltId > 0) {
                int craterR = Math.max(3, (int) Math.round(3.8 * g.scale));
                for (int dx = -craterR; dx <= craterR; dx++)
                    for (int dy = -craterR; dy <= craterR; dy++)
                        for (int dz = -craterR; dz <= craterR; dz++) {
                            double d2 = dx * dx + dy * dy + dz * dz;
                            if (d2 > craterR * craterR + 0.5) continue;
                            long bk =
                                    TitanShape.key(chosen[0] + dx, chosen[1] + dy, chosen[2] + dz);
                            if (!b.cells.containsKey(bk) || b.src.neck.contains(bk)) continue;
                            String nm = TitanEngine.blockName(b.cells.get(bk)[0]);
                            if (nm != null
                                    && (nm.startsWith("Titan_Core")
                                            || nm.equals(UndergroundChamber.CAGE_BLOCK))) continue;
                            if (d2 <= (craterR - 0.8) * (craterR - 0.8) || r.nextDouble() < 0.65) {
                                b.cells.put(
                                        bk,
                                        new int[] {
                                            (r.nextDouble() < 0.65 || cobbleId <= 0)
                                                    ? basaltId
                                                    : cobbleId,
                                            0,
                                            0
                                        });
                            }
                        }
                int tendrils = 5;
                int tLen = Math.max(7, (int) Math.round(10.0 * g.scale));
                for (int ti = 0; ti < tendrils; ti++) {
                    double ang = (Math.PI * 2.0 * ti / tendrils) + r.nextDouble() * 0.5;
                    double tx0 = Math.cos(ang),
                            ty0 = (r.nextDouble() - 0.45) * 0.85,
                            tz0 = Math.sin(ang);
                    double dot = tx0 * nx + ty0 * ny + tz0 * nz;
                    tx0 -= dot * nx;
                    ty0 -= dot * ny;
                    tz0 -= dot * nz;
                    double tl = Math.sqrt(tx0 * tx0 + ty0 * ty0 + tz0 * tz0);
                    if (tl < 1e-3) continue;
                    tx0 /= tl;
                    ty0 /= tl;
                    tz0 /= tl;
                    for (int s = 1; s <= tLen; s++) {
                        int nwx =
                                (int)
                                        Math.round(
                                                chosen[0] + tx0 * s + (r.nextDouble() - 0.5) * 0.6);
                        int nwy =
                                (int)
                                        Math.round(
                                                chosen[1] + ty0 * s + (r.nextDouble() - 0.5) * 0.6);
                        int nwz =
                                (int)
                                        Math.round(
                                                chosen[2] + tz0 * s + (r.nextDouble() - 0.5) * 0.6);
                        for (int snap = 0; snap <= 3; snap++) {
                            int off = snap == 0 ? 0 : (snap % 2 == 1 ? (snap + 1) / 2 : -snap / 2);
                            int qx = nwx + (int) Math.round(nx * off),
                                    qy = nwy + (int) Math.round(ny * off),
                                    qz = nwz + (int) Math.round(nz * off);
                            long qk = TitanShape.key(qx, qy, qz);
                            if (b.cells.containsKey(qk) && !b.src.neck.contains(qk)) {
                                String nm = TitanEngine.blockName(b.cells.get(qk)[0]);
                                if (nm == null
                                        || (!nm.startsWith("Titan_Core")
                                                && !nm.equals(UndergroundChamber.CAGE_BLOCK))) {
                                    b.cells.put(
                                            qk,
                                            new int[] {
                                                (r.nextDouble() < 0.7 || cobbleId <= 0)
                                                        ? basaltId
                                                        : cobbleId,
                                                0,
                                                0
                                            });
                                }
                                break;
                            }
                        }
                    }
                }
            }

            List<Long> shardCells = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            double ux = Math.abs(ny) < 0.9 ? -nz : 1, uy = 0, uz = Math.abs(ny) < 0.9 ? nx : 0;
            double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
            ux /= ul;
            uz /= ul;
            double vxB = ny * uz - nz * uy, vyB = nz * ux - nx * uz, vzB = nx * uy - ny * ux;

            for (int prong = 0; prong < 3; prong++) {
                double pnx = nx, pny = ny, pnz = nz;
                int pLen = spikeLen;
                double baseRad = 1.95;
                if (prong > 0) {
                    double pang = (prong == 1 ? 0.5 : 3.6) + r.nextDouble() * 0.5;
                    double tilt = 0.36;
                    pnx = nx + tilt * (Math.cos(pang) * ux + Math.sin(pang) * vxB);
                    pny = ny + tilt * (Math.cos(pang) * uy + Math.sin(pang) * vyB);
                    pnz = nz + tilt * (Math.cos(pang) * uz + Math.sin(pang) * vzB);
                    double pl = Math.sqrt(pnx * pnx + pny * pny + pnz * pnz);
                    pnx /= pl;
                    pny /= pl;
                    pnz /= pl;
                    pLen = Math.max(3, (int) Math.round(spikeLen * 0.62));
                    baseRad = 1.20;
                }
                for (int step = 0; step <= pLen; step++) {
                    double t = (double) step / Math.max(1, pLen);
                    double sx = chosen[0] + pnx * step,
                            sy = chosen[1] + pny * step,
                            sz = chosen[2] + pnz * step;
                    double rad = baseRad * (1.0 - 0.66 * t);
                    int ir = (int) Math.ceil(rad);
                    for (int dx = -ir; dx <= ir; dx++)
                        for (int dy = -ir; dy <= ir; dy++)
                            for (int dz = -ir; dz <= ir; dz++) {
                                if (dx * dx + dy * dy + dz * dz > rad * rad + 0.15) continue;
                                int qx = (int) Math.round(sx) + dx,
                                        qy = (int) Math.round(sy) + dy,
                                        qz = (int) Math.round(sz) + dz;
                                long vk = TitanShape.key(qx, qy, qz);
                                if (step == 0 && prong == 0 && b.cells.containsKey(vk)) continue;
                                if (seen.add(vk)) {
                                    int cid =
                                            (t < 0.38 && dx * dx + dy * dy + dz * dz <= 1)
                                                            || t > 0.76
                                                    ? purpleId
                                                    : voidId;
                                    b.cells.put(vk, new int[] {cid, 0, 0});
                                    shardCells.add(vk);
                                }
                            }
                }
                if (pny > 0.35 && (crystalLargeId > 0 || crystalMedId > 0)) {
                    int tx = (int) Math.round(chosen[0] + pnx * (pLen + 1));
                    int ty = (int) Math.round(chosen[1] + pny * (pLen + 1));
                    int tz = (int) Math.round(chosen[2] + pnz * (pLen + 1));
                    long tk = TitanShape.key(tx, ty, tz);
                    if (!b.cells.containsKey(tk)) {
                        b.cells.put(
                                tk,
                                new int[] {
                                    (prong == 0 && crystalLargeId > 0)
                                            ? crystalLargeId
                                            : (crystalMedId > 0 ? crystalMedId : crystalLargeId),
                                    0,
                                    0
                                });
                        shardCells.add(tk);
                    }
                }
            }
            if (!shardCells.isEmpty()) {
                b.rawShards.add(shardCells);
                placed++;
            }
        }
        note.append(", voidShards ").append(placed).append("/").append(target);
    }

    private static Vector3i local(Built b, long k) {
        return new Vector3i(
                TitanShape.kx(k) - b.min[0],
                TitanShape.ky(k) - b.min[1],
                TitanShape.kz(k) - b.min[2]);
    }

    private static Integer ground(World w, int x, int z, int fromY) {
        for (int y = fromY + 40; y >= fromY - 64; y--) {
            int id = TitanEngine.worldBlock(w, x, y, z);
            if (!TitanEngine.isSolid(id)) continue;
            String n = TitanEngine.blockName(id);
            if (n.startsWith("Wood_") || n.startsWith("Plant_")) continue;
            return y + 1;
        }
        return null;
    }

    public static void spawn(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanSpecies kind,
            String skinId,
            long seed,
            double scale,
            String cls,
            Consumer<String> reply) {
        spawn(w, es, player, kind, skinId, seed, scale, cls, false, reply);
    }

    static void spawn(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanSpecies kind,
            String skinId,
            long seed,
            double scale,
            String cls,
            boolean buries,
            Consumer<String> reply) {
        TitanSkin skin = TitanSkin.find(skinId);
        if (skin == null) {
            reply.accept(
                    "no skin "
                            + skinId
                            + "; have "
                            + TitanSkin.ALL.keySet()
                            + " (add _void or --void for Void-corrupted)");
            return;
        }
        if (!(scale >= MIN_SCALE && scale <= MAX_SCALE)) {
            reply.accept(
                    String.format(
                            "scale must be %.1f to %.1f (one 128-block grid per part)",
                            MIN_SCALE, MAX_SCALE));
            return;
        }
        if (scale > kind.most()) {
            reply.accept(
                    String.format(
                            "the largest %s is scale %.2f: every part of it must fit in one grid",
                            kind.title(), kind.most()));
            return;
        }
        TransformComponent pt = es.getComponent(player, TransformComponent.getComponentType());
        if (pt == null) {
            reply.accept("no player transform");
            return;
        }
        Vector3d at = new Vector3d(pt.getPosition());
        double yaw = pt.getRotation().yaw();
        boolean bed = buries && (kind.winds() && !kind.deep() || kind.hides());
        String name = kind.id() + (++count);
        long t0 = System.nanoTime();
        reply.accept(
                String.format(
                        "growing %s: skin %s, seed %d, scale %.2f", name, skin.id, seed, scale));
        StringBuilder note = new StringBuilder();
        Map<String, long[]> whole = new HashMap<>();
        CompletableFuture.supplyAsync(
                        () -> {
                            TitanShape g = kind.grow().of(skin, seed, scale, cls);
                            return Map.entry(
                                    g,
                                    build(
                                            g,
                                            note,
                                            all -> whole.putAll(ActiveTitanStore.cells(all))));
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((res, err) -> {
                            if (err != null) {
                                TitanEngine.log(name + " failed: " + err);
                                reply.accept(name + " failed: " + err);
                                return;
                            }
                            TitanShape g = res.getKey();
                            Quaterniond rot = new Quaterniond().rotationY(yaw);
                            boolean feet = g.parts.stream().anyMatch(q -> q.sole);
                            double
                                    away =
                                            kind.floats() || kind.sands()
                                                    ? g.reach() + 15
                                                    : kind.winds() || feet && kind.wakes() != null
                                                            ? DISTANCE
                                                            : DISTANCE + 0.5 * g.reach(),
                                    tx = at.x - Math.sin(yaw) * away,
                                    tz = at.z - Math.cos(yaw) * away;
                            double face = yaw;
                            if (bed) {
                                double half =
                                        g instanceof SerpentineShape wd ? 0.5 * wd.longest() : 0;
                                away = SleepingTitanManager.stirsAt(cls) + 25 * scale;
                                face = yaw + Math.PI / 2;
                                tx = at.x - Math.sin(yaw) * away + Math.sin(face) * half;
                                tz = at.z - Math.cos(yaw) * away + Math.cos(face) * half;
                            }
                            if (kind.floats()) {
                                Vector3d free = null;
                                for (double far = away; far < away + 100 && free == null; far += 20)
                                    for (double side : new double[] {0, 0.3, -0.3, 0.6, -0.6}) {
                                        double x = at.x - Math.sin(yaw + side) * far,
                                                z = at.z - Math.cos(yaw + side) * far;
                                        if (deep(w, g, x, at.y, z)) {
                                            free = new Vector3d(x, 0, z);
                                            break;
                                        }
                                    }
                                if (free != null) {
                                    tx = free.x;
                                    tz = free.z;
                                    face = Math.atan2(at.x - tx, at.z - tz);
                                    rot.identity().rotateY(face);
                                } else
                                    reply.accept(
                                            String.format(
                                                    "no water ahead of you that is %.0f deep all"
                                                        + " round under it: it starts standing on"
                                                        + " the ground",
                                                    g.afloat() + 2 * g.scale));
                            }
                            Integer gy =
                                    feet
                                            ? null
                                            : kind.winds()
                                                    ? ground(
                                                            w,
                                                            (int) Math.floor(tx),
                                                            (int) Math.floor(tz),
                                                            (int) Math.floor(at.y))
                                                    : kind.sands()
                                                            ? inSand(
                                                                    w,
                                                                    (WhaleShape) g,
                                                                    tx,
                                                                    at.y,
                                                                    tz,
                                                                    rot,
                                                                    reply)
                                                            : inWater(w, g, tx, at.y, tz);
                            for (TitanShape.Part q : g.parts) {
                                if (!q.sole) continue;
                                TitanShape.V j = g.joint(q);
                                Vector3d f =
                                        rot.transform(new Vector3d(j.x(), 0, j.z() + 2 * scale));
                                Integer y =
                                        ground(
                                                w,
                                                (int) Math.floor(tx + f.x),
                                                (int) Math.floor(tz + f.z),
                                                (int) Math.floor(at.y));
                                if (y != null)
                                    gy = gy == null ? y : Integer.valueOf(Math.max(gy, y));
                            }
                            if (kind.clings()) {
                                Vector3d free = room(w, at, yaw, scale);
                                if (free == null) {
                                    reply.accept(
                                            String.format(
                                                    "refused: no room for it ahead of you; it needs"
                                                        + " a free space about %.0f blocks wide and"
                                                        + " %.0f high",
                                                    30 * scale, 24 * scale));
                                    return;
                                }
                                tx = free.x;
                                tz = free.z;
                                gy = (int) free.y;
                            }
                            if (gy == null) {
                                gy = (int) Math.floor(at.y);
                                reply.accept("no loaded ground there; using your own height");
                            }
                            if (feet
                                    && !bed
                                    && !kind.clings()
                                    && !kind.floats()
                                    && !kind.winds()
                                    && !kind.sands())
                                gy =
                                        GroundPhysics.settle(
                                                TitanEngine.land(w, 12, 24),
                                                res.getValue(),
                                                tx,
                                                gy,
                                                tz,
                                                rot);
                            create(
                                    w,
                                    es,
                                    name,
                                    g,
                                    res.getValue(),
                                    whole,
                                    new Vector3d(tx, gy, tz),
                                    rot,
                                    face,
                                    bed,
                                    note.toString(),
                                    (System.nanoTime() - t0) / 1_000_000,
                                    reply);
                        }),
                        w);
    }

    private static Vector3d room(World w, Vector3d at, double yaw, double scale) {
        StoneTerrainAdapter rock = new StoneTerrainAdapter(w);
        for (double far = 34 * scale + 6; far >= 12 * scale; far -= 2)
            for (double turn : new double[] {0, 0.3, -0.3, 0.6, -0.6}) {
                double x = at.x - Math.sin(yaw + turn) * far, z = at.z - Math.cos(yaw + turn) * far;
                int bx = (int) Math.floor(x),
                        bz = (int) Math.floor(z),
                        y = (int) Math.floor(at.y + 2),
                        low = y - (int) (30 + 20 * scale);
                for (int up = 0; up < 10 + 10 * scale && rock.at(bx, y, bz) == 1; up++) y++;
                if (rock.at(bx, y, bz) != 0) continue;
                while (y > low && rock.at(bx, y - 1, bz) == 0) y--;
                if (rock.at(bx, y - 1, bz) != 1) continue;
                boolean free = true;
                for (int a = 0; a < 12 && free; a++)
                    for (double h : new double[] {7, 12, 18})
                        for (double r : new double[] {6, 12})
                            if (rock.at(
                                            (int)
                                                    Math.floor(
                                                            x
                                                                    + Math.sin(a * Math.PI / 6)
                                                                            * r
                                                                            * scale),
                                            (int) (y + h * scale),
                                            (int)
                                                    Math.floor(
                                                            z
                                                                    + Math.cos(a * Math.PI / 6)
                                                                            * r
                                                                            * scale))
                                    != 0) free = false;
                if (free) return new Vector3d(x, y, z);
            }
        return null;
    }

    private static boolean deep(World w, TitanShape g, double x, double y, double z) {
        for (int i = 0; i < 17; i++) {
            double a = i * Math.PI / 4, r = i == 16 ? 0 : (i < 8 ? 0.4 : 0.8) * g.reach();
            int bx = (int) Math.floor(x + Math.sin(a) * r),
                    bz = (int) Math.floor(z + Math.cos(a) * r);
            double floor = OceanWaterAdapter.floor(w, bx, bz, (int) Math.floor(y) + 2),
                    top =
                            Double.isNaN(floor)
                                    ? floor
                                    : OceanWaterAdapter.surface(w, bx, bz, (int) floor + 1);
            if (!(top - floor > g.afloat() + 2 * g.scale)) return false;
        }
        return true;
    }

    private static Integer inSand(
            World w,
            WhaleShape g,
            double x,
            double y,
            double z,
            Quaterniond rot,
            Consumer<String> reply) {
        DesertDunesAdapter d = new DesertDunesAdapter(w, g.kind.ices());
        double low = 1e9, rock = -1e9;
        boolean[] sand = new boolean[1];
        for (int i = 0; i <= 12; i++)
            for (int c = -1; c <= 1; c++) {
                Vector3d o =
                        rot.transform(
                                new Vector3d(
                                        c * 0.8 * g.broad(),
                                        0,
                                        g.tailEnd() + i * (g.front() - g.tailEnd()) / 12));
                sand[0] = false;
                double t =
                        d.top(
                                (int) Math.floor(x + o.x),
                                (int) Math.floor(z + o.z),
                                (int) Math.floor(y),
                                sand);
                if (Double.isNaN(t)) continue;
                if (sand[0]) low = Math.min(low, t);
                else rock = Math.max(rock, t);
            }
        if (low > 1e8 && rock < -1e8) return null;
        if (low > 1e8) {
            reply.accept(
                    "there is no "
                            + (g.kind.ices() ? "ice" : "sand")
                            + " there: it lies stranded on the rock");
            return (int) Math.round(rock - g.keel());
        }
        return (int)
                Math.floor(
                        low
                                - g.afloat()
                                - g.landHigh()
                                - SwimmerBody.number(g.kind.id(), "hide", 3));
    }

    private static Integer inWater(World w, TitanShape g, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        double floor = OceanWaterAdapter.floor(w, bx, bz, (int) Math.floor(y) + 2),
                top =
                        Double.isNaN(floor)
                                ? floor
                                : OceanWaterAdapter.surface(w, bx, bz, (int) floor + 1);
        if (Double.isNaN(floor)) return null;
        if (g.kind.floats()) {
            double deep = top - floor, draws = g.afloat() - g.keel();
            return (int)
                    Math.round(
                            Double.isNaN(top) || deep < draws + 2 * g.scale
                                    ? floor - g.keel() + 2.2 * g.scale
                                    : top - g.afloat());
        }
        double low = floor + 4 * g.scale, high = top - g.height - 2;
        return (int)
                Math.ceil(
                        Double.isNaN(top) || high < floor
                                ? floor
                                : Math.max(
                                        Math.min(low, high), Math.min(high, y - g.height / 2.0)));
    }

    private static void create(
            World w,
            Store<EntityStore> es,
            String name,
            TitanShape g,
            List<Built> built,
            Map<String, long[]> whole,
            Vector3d feet,
            Quaterniond rot,
            double yaw,
            boolean bed,
            String note,
            long ms,
            Consumer<String> reply) {
        TitanEngine.log(
                String.format(
                        "golem %s: skin=%s seed=%d scale=%.2f class=%s height=%d core=%s feet=%s,"
                                + " grown in %d ms (not on the world thread) | %s",
                        name,
                        g.skin.id,
                        g.seed,
                        g.scale,
                        g.cls,
                        g.height,
                        coreLine(g),
                        TitanEngine.formatVector(feet),
                        ms,
                        g.proportions
                                + (g.variety.isEmpty()
                                        ? ""
                                        : "; "
                                                + (g.skin.coatName.isEmpty()
                                                        ? ""
                                                        : g.skin.coatName + " coat; ")
                                                + g.variety)));
        TitanEngine.log("golem " + name + " climb: " + g.climb);
        TitanEngine.log("golem " + name + " treasure: " + g.treasure);
        int tint =
                g.skin.tint != null
                        ? g.skin.tint
                        : TitanEngine.worldTint(
                                w, (int) Math.floor(feet.x), (int) Math.floor(feet.z));
        TitanEngine.Meter meter = TitanEngine.meter();
        Map<String, KinematicRig.Bone> pose = null;
        double[] lies = null;
        Vector3d at = feet;
        Quaterniond turn = rot;
        if (g.kind.winds()) {
            lies =
                    SerpentBody.laid(
                            g,
                            feet.x,
                            feet.z,
                            yaw,
                            feet.y,
                            TitanEngine.land(w, 26 * g.scale + 4, 26 * g.scale + 8));
            if (bed) lies = SerpentBody.asleep(g, lies);
            else if (g.kind.deep()) lies = SerpentBody.under(g, lies);
            pose = SerpentBody.pose(g, lies);
            turn = new Quaterniond(pose.get(g.parts.get(0).name).rot);
            at = origin(g, pose);
        }
        TitanEngine.brief = g.kind.wakes() == null;
        Map<String, TitanPart> made =
                assemble(
                        w,
                        es,
                        name,
                        g,
                        built,
                        at,
                        turn,
                        tint,
                        null,
                        pose,
                        reply,
                        () -> {
                            String m =
                                    name
                                            + (g.kind.deep()
                                                    ? " lies in the rock under there"
                                                    : " is standing")
                                            + ": every part spawned | "
                                            + meter.close();
                            TitanEngine.log("golem " + m);
                            reply.accept(m);
                        });
        if (TitanEngine.brief) {
            TitanEngine.brief = false;
            TitanEngine.made = System.nanoTime();
        }
        TitanPart root = made.get(g.parts.get(0).name);
        if (root != null && TitanEngine.giveWalker(root, g) != null) {
            if (bed) root.walker.bedded(true);
            ActiveTitanStore.registerSpawned(w, root, name, g, null, whole, feet, yaw, lies);
        }
        int blocks = 0, placed = 0, skipped = 0, trimmed = 0, sections = 0;
        for (Built b : built) {
            blocks += b.map.size();
            placed += b.propsPlaced;
            skipped += b.propsSkipped;
            trimmed += b.trimmed;
            sections +=
                    (int)
                            b.map.stream()
                                    .mapToLong(
                                            c -> TitanPart.key(c.x() >> 5, c.y() >> 5, c.z() >> 5))
                                    .distinct()
                                    .count();
        }
        String sum =
                String.format(
                        "%s: %s, %d blocks tall, core %s, skin %s, seed %d, scale %.2f, %d parts,"
                            + " %d blocks in %d sections, props placed %d, skipped %d, trimmed %d"
                            + " cells, feet at %s%s",
                        name,
                        g.cls,
                        g.height,
                        coreLine(g),
                        g.skin.id,
                        g.seed,
                        g.scale,
                        made.size(),
                        blocks,
                        sections,
                        placed,
                        skipped,
                        trimmed,
                        TitanEngine.formatVector(feet),
                        note);
        TitanEngine.log("golem " + sum);
        reply.accept(sum);
    }

    public static Vector3d origin(TitanShape g, Map<String, KinematicRig.Bone> pose) {
        TitanShape.V j = g.joint(g.parts.get(0));
        KinematicRig.Bone r = pose.get(g.parts.get(0).name);
        return new Vector3d(r.pos).sub(r.rot.transform(new Vector3d(j.x(), j.y(), j.z())));
    }

    static String coreLine(TitanShape g) {
        int want = TitanHealthConfig.size(g.cls).core(), n = g.heartSize;
        return n
                + "x"
                + n
                + "x"
                + n
                + " "
                + g.core
                + (n < want ? " (no room for " + want + ")" : "");
    }

    public static Map<String, TitanPart> assemble(
            World w,
            Store<EntityStore> es,
            String name,
            TitanShape g,
            List<Built> built,
            Vector3d at,
            Quaterniond rot,
            int tint,
            IntBinaryOperator torsoTint,
            Map<String, KinematicRig.Bone> pose,
            Consumer<String> reply,
            Runnable ready) {
        Map<String, TitanPart> made = new LinkedHashMap<>();
        int[] left = {built.size()};
        long t0 = System.nanoTime();
        for (Built b : built) {
            TitanShape.Part q = b.src;
            TitanShape.V j = g.joint(q);
            Vector3d pivot = new Vector3d(j.x() - b.min[0], j.y() - b.min[1], j.z() - b.min[2]),
                    offset = null,
                    pos = null;
            TitanPart parent = q.parent == null ? null : made.get(q.parent.name);
            if (q.parent != null && parent == null) {
                TitanEngine.log(name + "." + q.name + ": its parent is missing, not spawned");
                if (--left[0] == 0) ready.run();
                continue;
            }
            if (parent == null) pos = rot.transform(new Vector3d(j.x(), j.y(), j.z())).add(at);
            else {
                TitanShape.V pj = g.joint(q.parent);
                offset = new Vector3d(j.x() - pj.x(), j.y() - pj.y(), j.z() - pj.z());
            }
            int mx = 0, my = 0, mz = 0;
            for (TitanPart.Cell c : b.map) {
                mx = Math.max(mx, c.x());
                my = Math.max(my, c.y());
                mz = Math.max(mz, c.z());
            }
            TitanEngine.log(
                    String.format(
                            "golem %s.%s: %d blocks (%s; props %d blocks), size %dx%dx%d, grid"
                                    + " %dx%dx%d chunks, neck %d cells, props placed %d skipped %d,"
                                    + " trimmed %d",
                            name,
                            q.name,
                            b.map.size(),
                            TitanShape.layers(q),
                            b.propBlocks,
                            mx + 1,
                            my + 1,
                            mz + 1,
                            (mx >> 5) + 1,
                            (my >> 5) + 1,
                            (mz >> 5) + 1,
                            b.neck.size(),
                            b.propsPlaced,
                            b.propsSkipped,
                            b.trimmed));
            IntBinaryOperator tintAt =
                    parent == null && torsoTint != null
                            ? (x, z) -> torsoTint.applyAsInt(x + b.min[0], z + b.min[2])
                            : null;
            TitanPart p =
                    TitanEngine.createPart(
                            w,
                            es,
                            name + "." + q.name,
                            b.map,
                            parent,
                            offset,
                            pivot,
                            b.neck,
                            g.cls,
                            pos,
                            rot,
                            tint,
                            tintAt,
                            g.land(q) ? TitanHomeStore.ROOM : 0,
                            s -> {
                                if (s.contains("failed")
                                        || s.contains("could not")
                                        || s.contains("exceeds")) reply.accept(s);
                            },
                            done -> {
                                if (--left[0] == 0) ready.run();
                            });
            if (p == null) {
                if (--left[0] == 0) ready.run();
                continue;
            }
            if (pose != null && parent != null) {
                p.localRot.set(pose.get(q.name).local);
                p.rot.set(parent.rot).mul(p.localRot);
                p.pos.set(parent.rot.transform(new Vector3d(p.offset)).add(parent.pos));
            }
            p.corrupted = g.skin.corrupted;
            p.heart = b.heart;
            p.voidShards = b.voidShards;
            p.ball = b.ball;
            p.stands = b.stands;
            if (g.room != null && g.room.part == b.src) {
                p.room = new InteriorRoomManager();
                for (long k : g.room.air) {
                    Vector3i c = local(b, k);
                    p.room.air.add(TitanShape.key(c.x, c.y, c.z));
                }
                for (long k : g.room.thin) {
                    Vector3i c = local(b, k);
                    p.room.thin.add(TitanShape.key(c.x, c.y, c.z));
                }
                TitanEngine.log(p.name + ": " + g.room);
            }
            if (!b.heart.isEmpty())
                TitanEngine.log(
                        p.name
                                + ": heart of "
                                + b.heart.size()
                                + " "
                                + g.core
                                + ", first cell "
                                + b.heart.get(0).x
                                + ","
                                + b.heart.get(0).y
                                + ","
                                + b.heart.get(0).z);
            made.put(q.name, p);
        }
        TitanEngine.log(
                String.format(
                        "golem %s: grids made in %.1f ms", name, (System.nanoTime() - t0) / 1e6));
        return made;
    }

    private TitanSpawner() {}
}
