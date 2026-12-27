package com.kingtalon23.titans.persistence;

import com.google.gson.Gson;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.core.TitanTamingManager;
import com.kingtalon23.titans.shape.SerpentineShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleeperRecord;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;
import com.kingtalon23.titans.world.TitanFounderPlanner;
import com.kingtalon23.titans.world.WildTitanSpawner;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

public final class ActiveTitanStore {
    public static final class ActiveTitanRecord {
        public SleeperRecord what;
        double x, y, z, yaw;
        int will;
        boolean homed;
        double homeX, homeZ;
        double[] own;
        double[] lies;
        boolean aloft;
        double reach;
        transient long away = -1, saw, blocked;
        transient RestingBedController bed;
        transient TitanPart root;
        public transient Map<String, long[]> whole;
        transient boolean coming, ready, changed;
        boolean parked;
        long rouseAt;
        transient boolean rouse;
        transient long still, up;
        transient long evictedUntil;
    }

    private static final class WorldTitanRegistry {
        final List<ActiveTitanRecord> all = new CopyOnWriteArrayList<>();
        boolean read;
        long wait, beat;
    }

    public static boolean busy(World w) {
        WorldTitanRegistry d = dens.get(w);
        return d == null || !d.read || !d.all.isEmpty();
    }

    public static void closed(World w) {
        dens.remove(w);
    }

    private static final Map<World, WorldTitanRegistry> dens = new ConcurrentHashMap<>();

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-awake.json");
    }

    private static void logRecord(ActiveTitanRecord r, String m) {
        TitanEngine.log("awake " + r.what.name + ": " + m);
    }

    private static void loadWorld(World w, WorldTitanRegistry d) {
        try {
            if (!Files.exists(file(w))) return;
            ActiveTitanRecord[] all =
                    new Gson().fromJson(Files.readString(file(w)), ActiveTitanRecord[].class);
            Set<String> have = new HashSet<>();
            if (all != null)
                for (ActiveTitanRecord r : all) {
                    if (r == null || r.what == null || r.what.name == null) continue;
                    if (SleepingTitanManager.sleeps(w, r.what.name)) {
                        logRecord(r, "it is asleep by now, so it is not put up as well");
                        continue;
                    }
                    if (!have.add(r.what.name)) continue;
                    d.all.add(r);
                    try {
                        TitanSpawner.count =
                                Math.max(
                                        TitanSpawner.count,
                                        Integer.parseInt(r.what.name.replaceAll("\\D", "")));
                    } catch (NumberFormatException e) {
                    }
                }
            TitanEngine.log(
                    w.getName()
                            + ": "
                            + d.all.size()
                            + " Titan(s) were up when it closed; they come back when somebody is"
                            + " here");
        } catch (Exception e) {
            TitanEngine.log("could not read " + file(w) + ": " + e);
        }
    }

    private static void saveWorld(World w, WorldTitanRegistry d) {
        for (ActiveTitanRecord r : d.all) r.changed = false;
        try {
            if (d.all.isEmpty()) {
                Files.deleteIfExists(file(w));
                return;
            }
            Path t = file(w).resolveSibling("titans-awake.json.new");
            Files.writeString(t, new Gson().toJson(d.all.toArray(new ActiveTitanRecord[0])));
            Files.move(t, file(w), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            TitanEngine.log("could not save " + file(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, WorldTitanRegistry> e : dens.entrySet())
            if (!e.getValue().all.isEmpty()) {
                for (ActiveTitanRecord r : e.getValue().all) syncTransform(r);
                saveWorld(e.getKey(), e.getValue());
            }
    }

    public static Map<String, long[]> cells(List<TitanSpawner.Built> all) {
        Map<String, long[]> m = new HashMap<>();
        for (TitanSpawner.Built b : all) {
            long[] k = b.cells.keySet().stream().mapToLong(Long::longValue).toArray();
            Arrays.sort(k);
            m.put(b.src.name, k);
        }
        return m;
    }

    public static void registerSpawned(
            World w,
            TitanPart root,
            String name,
            TitanShape g,
            @Nullable SleeperRecord before,
            @Nullable Map<String, long[]> whole,
            Vector3d feet,
            double yaw) {
        registerSpawned(w, root, name, g, before, whole, feet, yaw, null);
    }

    public static void registerSpawned(
            World w,
            TitanPart root,
            String name,
            TitanShape g,
            @Nullable SleeperRecord before,
            @Nullable Map<String, long[]> whole,
            Vector3d feet,
            double yaw,
            @Nullable double[] lies) {
        if (whole == null) return;
        ActiveTitanRecord r = new ActiveTitanRecord();
        SleeperRecord s = r.what = new SleeperRecord();
        s.name = name;
        s.type = g.kind.id();
        s.skin = g.skin.id;
        s.cls = g.cls;
        s.seed = g.seed;
        s.scale = g.scale;
        if (before != null) {
            s.wild = before.wild;
            s.wounds = before.wounds;
            s.lost = before.lost;
            s.pool = before.pool;
        }
        r.x = feet.x;
        r.y = feet.y;
        r.z = feet.z;
        r.yaw = yaw;
        r.homed = true;
        r.homeX = feet.x;
        r.homeZ = feet.z;
        r.lies = lies;
        r.root = root;
        r.whole = whole;
        r.ready = true;
        WorldTitanRegistry d = dens.computeIfAbsent(w, q -> new WorldTitanRegistry());
        if (!d.read) {
            d.read = true;
            loadWorld(w, d);
        }
        d.all.removeIf(q -> q.what.name.equals(name));
        d.all.add(r);
        mark(root);
        saveWorld(w, d);
    }

    private static void mark(TitanPart root) {
        for (TitanPart p : TitanEngine.parts) if (TitanEngine.root(p) == root) p.marked = true;
    }

    public static void adopt(
            World w,
            String name,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            String cls,
            String wild,
            Vector3d at,
            double yaw,
            boolean aloft) {
        adopt(w, name, kind, skin, seed, scale, cls, wild, at, yaw, aloft, null);
    }

    public static void adopt(
            World w,
            String name,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            String cls,
            String wild,
            Vector3d at,
            double yaw,
            boolean aloft,
            double[] own) {
        adopt(w, name, kind, skin, seed, scale, cls, wild, at, yaw, aloft, own, null);
    }

    static void adopt(
            World w,
            String name,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            String cls,
            String wild,
            Vector3d at,
            double yaw,
            boolean aloft,
            double[] own,
            @Nullable double[] lies) {
        ActiveTitanRecord r = new ActiveTitanRecord();
        SleeperRecord s = r.what = new SleeperRecord();
        s.name = name;
        s.type = kind.id();
        s.skin = skin.id;
        s.cls = cls;
        s.seed = seed;
        s.scale = scale;
        s.wild = wild;
        r.x = at.x;
        r.y = at.y;
        r.z = at.z;
        r.yaw = yaw;
        r.aloft = aloft;
        r.homed = true;
        r.homeX = at.x;
        r.homeZ = at.z;
        r.away = SleepingTitanManager.clock;
        r.own = own;
        r.lies = lies;
        WorldTitanRegistry d = dens.get(w);
        d.all.add(r);
        saveWorld(w, d);
    }

    static List<String> names(World w) {
        WorldTitanRegistry d = dens.get(w);
        List<String> l = new ArrayList<>();
        if (d != null) for (ActiveTitanRecord r : d.all) l.add(r.what.name);
        return l;
    }

    @Nullable
    public static ActiveTitanRecord rec(World w, TitanPart root) {
        WorldTitanRegistry d = dens.get(w);
        if (d != null) for (ActiveTitanRecord r : d.all) if (r.root == root) return r;
        return null;
    }

    public static boolean knows(World w) {
        WorldTitanRegistry d = dens.get(w);
        return d != null && d.read;
    }

    public static boolean has(World w, String name) {
        WorldTitanRegistry d = dens.get(w);
        if (d != null) for (ActiveTitanRecord r : d.all) if (r.what.name.equals(name)) return true;
        return false;
    }

    public static void died(World w, TitanPart root) {
        WorldTitanRegistry d = dens.get(w);
        if (d != null)
            for (ActiveTitanRecord r : d.all)
                if (r.root == root) WildTitanSpawner.gone(w, r.what.wild, "killed");
        TitanHomeStore.died(w, root);
        gone(root);
    }

    public static void gone(TitanPart root) {
        for (Map.Entry<World, WorldTitanRegistry> e : dens.entrySet())
            if (e.getValue().all.removeIf(r -> r.root == root)) saveWorld(e.getKey(), e.getValue());
    }

    public static void clear() {
        for (Map.Entry<World, WorldTitanRegistry> e : dens.entrySet()) {
            for (ActiveTitanRecord r : e.getValue().all) {
                if (r.parked) ParkedTitanStore.clear(e.getKey(), r.what.name);
            }
            for (ActiveTitanRecord r : e.getValue().all)
                WildTitanSpawner.gone(e.getKey(), r.what.wild, "cleared");
            e.getValue().all.clear();
            saveWorld(e.getKey(), e.getValue());
        }
    }

    private static void syncTransform(ActiveTitanRecord r) {
        TitanPart p = r.root;
        if (p == null
                || !r.ready
                || p.waking != null
                || p.dying != null
                || p.state != TitanPart.State.HOVER
                || p.walker == null
                || !p.walker.started) return;
        Vector3d c = p.walker.centre();
        double y = p.walker.groundY(), yaw = p.walker.yaw();
        if (!Double.isFinite(c.x + c.z + y + yaw)) return;
        if (Math.hypot(c.x - r.x, c.z - r.z) > 0.5
                || Math.abs(y - r.y) > 0.5
                || Math.abs(KinematicRig.wrap(yaw - r.yaw)) > 0.1) {
            r.x = c.x;
            r.y = y;
            r.z = c.z;
            r.yaw = yaw;
            r.changed = true;
        }
        double[] lies = p.walker.posed();
        if (lies != null && !same(lies, r.lies)) {
            r.lies = lies;
            r.changed = true;
        }
        if (p.walker.aloft() != r.aloft) {
            r.aloft = !r.aloft;
            r.changed = true;
        }
        int will = p.fight == null ? 0 : p.fight.brain ? 1 : p.fight.tame ? -1 : 0;
        if (will != r.will) {
            r.will = will;
            r.changed = true;
        }
        double[] own = p.fight == null ? null : p.fight.own();
        if (own != null && !Arrays.equals(own, r.own)) {
            r.own = own;
            r.changed = true;
        }
    }

    private static boolean same(double[] a, @Nullable double[] b) {
        if (b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 1) return false;
        return true;
    }

    private static void wounds(World w, ActiveTitanRecord r, boolean atOnce) {
        TitanPart root = r.root;
        if (root == null || !r.ready || root.dying != null || root.state != TitanPart.State.HOVER)
            return;
        Map<String, TitanPart> have = new HashMap<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root) {
                if (p.state == TitanPart.State.SPAWNING) return;
                boolean hangs = p == root;
                for (TitanPart v = p;
                        v != root && v.state == TitanPart.State.ATTACHED;
                        v = v.parent) if (v.parent == root) hangs = true;
                if (hangs) have.put(RestingBedController.part(p), p);
            }
        List<String> off = new ArrayList<>();
        for (String n : r.whole.keySet()) if (!have.containsKey(n)) off.add(n);
        off.sort(null);
        String[] lost = off.isEmpty() ? null : off.toArray(new String[0]);
        if (!Arrays.equals(lost, r.what.lost)) {
            r.what.lost = lost;
            r.changed = true;
        }
        for (TitanPart p : have.values())
            if (!p.heart.isEmpty() && Math.abs(p.pool - r.what.pool) > 0.005) {
                r.what.pool = p.pool;
                r.changed = true;
            }
        for (TitanPart p : have.values())
            if (p.marked && TitanEngine.whole(p)) {
                p.marked = false;
                long[] all = r.whole.get(RestingBedController.part(p));
                if (all == null) continue;
                Runnable looks =
                        () -> {
                            if (r.root != root || root.dying != null || !TitanEngine.whole(p))
                                return;
                            BitSet gone = new BitSet(all.length);
                            int[] min =
                                    RestingBedController.min(
                                            root.walker == null ? null : root.walker.shape, p);
                            if (min == null) return;
                            for (int i = 0; i < all.length; i++)
                                if (p.blockAt(
                                                TitanShape.kx(all[i]) - min[0],
                                                TitanShape.ky(all[i]) - min[1],
                                                TitanShape.kz(all[i]) - min[2])
                                        == 0) gone.set(i);
                            Map<String, String> m =
                                    r.what.wounds == null
                                            ? new HashMap<>()
                                            : new HashMap<>(r.what.wounds);
                            String
                                    now =
                                            gone.isEmpty()
                                                    ? null
                                                    : all.length
                                                            + ":"
                                                            + Base64.getEncoder()
                                                                    .encodeToString(
                                                                            gone.toByteArray()),
                                    was =
                                            now == null
                                                    ? m.remove(RestingBedController.part(p))
                                                    : m.put(RestingBedController.part(p), now);
                            if (!java.util.Objects.equals(now, was)) {
                                r.what.wounds = m.isEmpty() ? null : m;
                                r.changed = true;
                            }
                        };
                if (atOnce) {
                    looks.run();
                    continue;
                }
                TitanEngine.later(
                        w,
                        SleepingTitanManager.cost(all.length, SleepingTitanManager.readsPerTick),
                        looks);
                return;
            }
    }

    public static void tick(World w) {
        if (!dens.containsKey(w)) dens.keySet().removeIf(q -> !q.isAlive());
        WorldTitanRegistry d = dens.computeIfAbsent(w, q -> new WorldTitanRegistry());
        if (++d.beat % 15 != 0) return;
        SafeExecutor.on(
                w,
                () -> {
                    if (!d.read) {
                        if (!SleepingTitanManager.knows(w)) return;
                        d.read = true;
                        loadWorld(w, d);
                        d.wait = SleepingTitanManager.clock + 60;
                    }
                    boolean all = d.beat % 90 == 0, change = false;
                    List<Near> near = d.all.isEmpty() ? List.of() : near(w);
                    List<ActiveTitanRecord> ordered = new ArrayList<>(d.all);
                    if (!near.isEmpty()) {
                        ordered.sort(
                                java.util.Comparator.comparingDouble(r ->
                                        near.stream()
                                                .mapToDouble(n -> n.dist(r.x, r.y, r.z))
                                                .min()
                                                .orElse(1e9)));
                    }
                    for (ActiveTitanRecord r : ordered) {
                        if (r.root == null) {
                            if (r.parked && ParkedTitanStore.rec(w, r.what.name) == null) {
                                r.parked = r.rouse = false;
                                logRecord(
                                        r,
                                        "was saved as land, but its land is not there (the server"
                                                + " stopped while it was awake): it comes back as"
                                                + " itself");
                            }
                            if (SleepingTitanManager.clock < r.evictedUntil && !r.rouse) continue;
                            if (r.parked && !r.rouse) {
                                boolean by = false;
                                if (r.rouseAt == Long.MAX_VALUE)
                                    for (Near n : near)
                                        by |=
                                                Math.hypot(n.at.x - r.x, n.at.z - r.z)
                                                        < SleepingTitanManager.breaksOut(r.what)
                                                                + r.reach;
                                if (SleepingTitanManager.clock < r.rouseAt && !by) continue;
                                TitanSpecies rk = TitanSpecies.of(r.what.type);
                                int need = rk != null ? rk.estimatedGridCount(r.what.lost) : 14;
                                if (TitanTamingManager.isBonded(w, r.what.name)
                                        && ChunkGridBudget.snapshotAt(
                                                                        w,
                                                                        new Vector3d(r.x, r.y, r.z),
                                                                        32.0 * r.what.scale)
                                                                .total()
                                                        + need
                                                > ChunkGridBudget.SAFE_TOTAL_CAP) {
                                    continue;
                                }
                                r.rouse = true;
                            }
                            if (!r.coming
                                    && !r.ready
                                    && SleepingTitanManager.clock > d.wait
                                    && (TitanEngine.parts.isEmpty() || TitanEngine.world == w)
                                    && comes(r, near)) {
                                TitanSpecies rk = TitanSpecies.of(r.what.type);
                                int need = rk != null ? rk.estimatedGridCount(r.what.lost) : 14;
                                Vector3d spot = new Vector3d(r.x, r.y, r.z);
                                ChunkGridBudget.Snapshot snap =
                                        ChunkGridBudget.snapshotAt(w, spot, 32.0 * r.what.scale);
                                if (snap.total() + need > ChunkGridBudget.SAFE_TOTAL_CAP) {
                                    if (snap.nonDebrisTotal() + need
                                            <= ChunkGridBudget.SAFE_TOTAL_CAP) {
                                        ChunkGridBudget.requestFlushForWake(w, spot, need);
                                    } else if (r.rouse
                                            || TitanTamingManager.isBonded(w, r.what.name)) {
                                        tryEvictFor(w, spot, need, false);
                                    }
                                    continue;
                                }
                                d.wait = SleepingTitanManager.clock + 30;
                                if (r.parked) ParkedTitanStore.read(w, r.what.name);
                                back(w, d, r);
                            }
                            continue;
                        }
                        if (leaves(r, near)) {
                            away(
                                    w,
                                    r,
                                    near.isEmpty()
                                            ? "nobody is in this world"
                                            : String.format(
                                                    "nobody is near enough any more for the world"
                                                        + " to stay there (it lives up to %.0f"
                                                        + " blocks round a player, the nearest is"
                                                        + " %.0f off)",
                                                    wide(r, near).stream()
                                                            .mapToDouble(Near::range)
                                                            .max()
                                                            .orElse(0),
                                                    near.stream()
                                                            .mapToDouble(n -> n.dist(r.x, r.y, r.z))
                                                            .min()
                                                            .orElse(-1)));
                            change = true;
                            continue;
                        }
                        if (r.root.following != null && r.root.walker != null) {
                            ChunkGridBudget.Snapshot snap =
                                    ChunkGridBudget.snapshotAt(w, r.root.pos, 32.0 * r.what.scale);
                            if (snap.total() >= ChunkGridBudget.SAFE_TOTAL_CAP) {
                                if (!tryEvictFor(w, r.root.pos, 12, false)) {
                                    r.root.following = null;
                                    r.root.walker.halt();
                                    logRecord(
                                            r,
                                            "halts at the 32-grid boundary (park another Titan to"
                                                    + " bring them closer)");
                                }
                            }
                        }
                        watched(r, near);
                        if (all) syncTransform(r);
                        ParkedTitanStore.watch(w, r);
                        wounds(w, r, false);
                        change |= r.changed;
                    }
                    if (change) saveWorld(w, d);
                });
    }

    public static void watchdogTick(World w) {
        WorldTitanRegistry d = dens.get(w);
        if (d == null || d.all.size() < 2) return;
        for (ChunkGridBudget.Viewer v : ChunkGridBudget.viewers(w)) {
            ChunkGridBudget.Snapshot s = ChunkGridBudget.snapshotForViewer(w, v);
            if (s.total() > ChunkGridBudget.SAFE_TOTAL_CAP) {
                if (s.debrisTotal() > 0) {
                    ChunkGridBudget.retireOneDebris(w, true);
                } else {
                    tryEvictFor(w, v.pos(), s.total() - ChunkGridBudget.SAFE_TOTAL_CAP + 2, true);
                }
                return;
            }
        }
    }

    static boolean isProtectedFromEviction(World w, ActiveTitanRecord r, boolean emergency) {
        if (r.root == null || r.parked || r.root.waking != null || r.root.dying != null)
            return true;
        if (TitanEngine.ticks - r.root.lastCombatTick < 900) return true;
        if (!emergency && TitanEngine.ticks - r.root.createdTick < 1350) return true;
        if (r.root.fight != null && r.root.fight.busy()) return true;
        if (r.root.following != null && !emergency) return true;
        return false;
    }

    public static boolean tryEvictFor(
            World w, Vector3d newcomerPos, int neededGrids, boolean emergency) {
        WorldTitanRegistry d = dens.get(w);
        if (d == null) return false;
        List<ChunkGridBudget.Viewer> viewers = ChunkGridBudget.viewers(w);
        double newcomerMinDist =
                viewers.stream().mapToDouble(v -> v.pos().distance(newcomerPos)).min().orElse(0.0);
        ActiveTitanRecord victim = null;
        double bestScore = -1e18;
        for (ActiveTitanRecord r : d.all) {
            if (r.root == null || isProtectedFromEviction(w, r, emergency)) continue;
            double vDist =
                    viewers.stream()
                            .mapToDouble(v -> v.pos().distance(r.root.pos))
                            .min()
                            .orElse(999.0);
            if (!emergency
                    && vDist < newcomerMinDist + 48.0
                    && !TitanTamingManager.isBonded(w, r.what.name)) continue;
            double score = vDist + (TitanTamingManager.isBonded(w, r.what.name) ? 100.0 : 0.0);
            if (score > bestScore) {
                bestScore = score;
                victim = r;
            }
        }
        if (victim == null) return false;
        victim.evictedUntil = SleepingTitanManager.clock + 900;
        if (!emergency && ParkedTitanStore.bakeNow(w, victim.root)) {
            logRecord(victim, "auto-parked into 0-grid terrain to preserve 32-grid client budget");
            return true;
        }
        away(w, victim, "budget eviction to stay within 32-ChunkGrid client cap");
        saveWorld(w, d);
        return true;
    }

    public record Near(Vector3d at, Vector3d look, double range) {
        double dist(double x, double y, double z) {
            return at.distance(x, y, z);
        }

        public boolean sees(double x, double y, double z) {
            Vector3d d = new Vector3d(x, y, z).sub(at);
            return d.lengthSquared() < 1 || d.angle(look) < 1.0;
        }
    }

    public static List<Near> near(World w) {
        List<Near> l = new ArrayList<>();
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> e = p.getReference();
            if (e == null || !e.isValid() || e.getStore() != es || p.getTransform() == null)
                continue;
            Player q = es.getComponent(e, Player.getComponentType());
            HeadRotation h = es.getComponent(e, HeadRotation.getComponentType());
            int chunks =
                    p.getChunkTracker() == null ? 8 : p.getChunkTracker().getMaxHotLoadedRadius();
            if (q != null) chunks = Math.min(chunks, q.getViewRadius());
            l.add(
                    new Near(
                            new Vector3d(p.getTransform().getPosition()),
                            h == null ? new Vector3d(0, 0, 1) : new Vector3d(h.getDirection()),
                            32.0 * chunks));
        }
        return l;
    }

    private static List<Near> wide(ActiveTitanRecord r, List<Near> near) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        if (k == null || !k.far()) return near;
        double range =
                k.winds()
                        ? SerpentBody.lives(r.what.scale)
                        : FlyingBody.lives(r.what.type, r.what.scale);
        List<Near> l = new ArrayList<>();
        for (Near n : near) l.add(new Near(n.at, n.look, range));
        return l;
    }

    private static boolean asleep(ActiveTitanRecord r) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        return k != null && k.winds() && r.own != null && r.own.length == 4 && r.own[0] == 1;
    }

    private static boolean flies(ActiveTitanRecord r) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        return k != null && k.flies();
    }

    private static void watched(ActiveTitanRecord r, List<Near> near) {
        if (!(r.root.walker instanceof FlyingBody f)) return;
        Near by = null;
        for (Near n : near)
            if (by == null
                    || n.dist(f.pos.x, f.pos.y, f.pos.z) < by.dist(f.pos.x, f.pos.y, f.pos.z))
                by = n;
        f.seen(
                by == null ? null : by.at,
                FlyingBody.lives(r.what.type, r.what.scale) - edge(r.what.scale) - 1.1 * f.span);
    }

    @Nullable
    static double[] comesIn(ActiveTitanRecord r, List<Near> near) {
        double far = far(r), need = edge(r.what.scale) + 14;
        if (spare(near, r.x, r.y, r.z, far) >= need) return new double[] {r.x, r.y, r.z, 0};
        double land = FlyingBody.number(r.what.type, "home", 250);
        for (Near n : near) {
            if (Math.hypot(n.at.x - r.homeX, n.at.z - r.homeZ) > land + 100 || !r.homed) continue;
            double a = Math.atan2(r.x - n.at.x, r.z - n.at.z),
                    d =
                            Math.min(
                                    Math.hypot(r.x - n.at.x, r.z - n.at.z),
                                    n.range - far - need - 60 - 60 * r.what.scale),
                    y =
                            KinematicRig.clamp(
                                    r.aloft ? r.y : r.y + 70 * r.what.scale,
                                    n.at.y + 40,
                                    n.at.y + 110);
            double[] to = null;
            for (int i = 0; i < 9; i++) {
                double b = a + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 0.35,
                        x = n.at.x + Math.sin(b) * d,
                        z = n.at.z + Math.cos(b) * d;
                if (to == null) to = new double[] {x, y, z, 1};
                if (Math.hypot(x - r.homeX, z - r.homeZ) > land + 120 || n.sees(x, y, z)) continue;
                to = new double[] {x, y, z, 1};
                break;
            }
            return to;
        }
        return null;
    }

    static double spare(List<Near> near, double x, double y, double z, double far) {
        double m = -1e9;
        for (Near n : near) m = Math.max(m, n.range - n.dist(x, y, z) - far);
        return m;
    }

    private static double fits(ActiveTitanRecord r, List<Near> near) {
        if (r.lies == null) return spare(near, r.x, r.y, r.z, far(r));
        double least = 1e9;
        for (int i = 0; i + 2 < r.lies.length; i += 3)
            least = Math.min(least, spare(near, r.lies[i], r.lies[i + 1], r.lies[i + 2], 0));
        return least;
    }

    private static double edge(double scale) {
        return 12 + 12 * scale;
    }

    private static double far(ActiveTitanRecord r) {
        return Math.max(r.reach, base(r));
    }

    private static double base(ActiveTitanRecord r) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        return (floats(r)
                        ? 75
                        : swims(r)
                                ? 45
                                : k == TitanSpecies.VULTURE
                                        ? 65
                                        : k != null && k.winds() ? 225 : 55)
                * r.what.scale;
    }

    private static boolean floats(ActiveTitanRecord r) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        return k != null && k.floats();
    }

    private static boolean swims(ActiveTitanRecord r) {
        TitanSpecies k = TitanSpecies.of(r.what.type);
        return k != null && k.swims();
    }

    private static boolean leaves(ActiveTitanRecord r, List<Near> near) {
        TitanPart root = r.root;
        if (root == null
                || !r.ready
                || root.dying != null
                || root.waking != null
                || root.state != TitanPart.State.HOVER) return false;
        near = wide(r, near);
        double least = 1e9;
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root && (p == root || p.state == TitanPart.State.ATTACHED)) {
                least = Math.min(least, spare(near, p.pos.x, p.pos.y, p.pos.z, 0));
                double d = p.pos.distance(root.pos);
                if (d > r.reach) {
                    r.reach = d;
                    r.changed = true;
                }
            }
        return least < edge(r.what.scale);
    }

    static boolean comes(ActiveTitanRecord r, List<Near> near) {
        near = wide(r, near);
        if (flies(r)) {
            double[] in = comesIn(r, near);
            if (in == null) return false;
            if (in[3] > 0) {
                logRecord(
                        r,
                        String.format(
                                "somebody is back on its land: it comes in from %.0f %.0f %.0f, not"
                                        + " from %.0f %.0f %.0f",
                                in[0], in[1], in[2], r.x, r.y, r.z));
                r.x = in[0];
                r.y = in[1];
                r.z = in[2];
                r.aloft = true;
                r.yaw = Math.atan2(r.homeX - r.x, r.homeZ - r.z);
                return true;
            }
        }
        if (fits(r, near) < 2 * edge(r.what.scale) + 14) {
            r.saw = 0;
            return false;
        }
        double least = 1e9;
        boolean seen = false;
        for (Near n : near) {
            least = Math.min(least, n.dist(r.x, r.y, r.z));
            seen |= n.sees(r.x, r.y + 8 * r.what.scale, r.z);
        }
        if (asleep(r) && r.lies != null)
            for (Near n : near)
                for (int i = 0; i + 2 < r.lies.length; i += 3)
                    least = Math.min(least, n.dist(r.lies[i], r.lies[i + 1], r.lies[i + 2]));
        TitanSpecies rk = TitanSpecies.of(r.what.type);
        if (rk == null) return false;
        if (least < 16 * r.what.scale + 3 && (rk.wakes() != null || asleep(r))) {
            if (SleepingTitanManager.clock - r.blocked > 900) {
                r.blocked = SleepingTitanManager.clock;
                logRecord(r, "somebody stands where it stood, so it stays away for now");
            }
            return false;
        }
        if (r.away < 0 || !seen) return true;
        if (r.saw == 0) r.saw = SleepingTitanManager.clock;
        return SleepingTitanManager.clock - r.saw > 150;
    }

    private static void away(World w, ActiveTitanRecord r, String why) {
        TitanPart root = r.root;
        boolean all = true;
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root && (p == root || p.state == TitanPart.State.ATTACHED))
                all &= TitanEngine.whole(p);
        syncTransform(r);
        if (all) wounds(w, r, true);
        if (root.fight != null) {
            Vector3d h = root.fight.home();
            r.homed = true;
            r.homeX = h.x;
            r.homeZ = h.z;
            root.fight.stop();
        }
        r.bed = root.bed;
        TitanHomeStore.away(w, root);
        List<TitanPart> gone = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root
                    && p.state != TitanPart.State.FALLING
                    && p.state != TitanPart.State.SETTLED) gone.add(p);
        for (int i = gone.size() - 1; i >= 0; i--) {
            TitanEngine.removePart(gone.get(i));
            TitanEngine.parts.remove(gone.get(i));
        }
        forget(r);
        logRecord(
                r,
                String.format(
                        "put away at %s: %s; it comes back when somebody is there again%s%s, heart"
                                + " %.0f%%",
                        TitanEngine.formatVector(new Vector3d(r.x, r.y, r.z)),
                        why,
                        r.what.wounds == null ? "" : " | wounds in " + r.what.wounds.keySet(),
                        r.what.lost == null ? "" : " | without " + List.of(r.what.lost),
                        100 * r.what.pool));
    }

    static void parked(World w, TitanPart root) {
        WorldTitanRegistry d = dens.get(w);
        if (d != null)
            for (ActiveTitanRecord r : d.all)
                if (r.root == root) {
                    boolean floats = ParkedTitanStore.isle(r.what.type);
                    r.parked = true;
                    r.rouse = false;
                    r.rouseAt =
                            floats
                                    ? SleepingTitanManager.clock
                                            + (long)
                                                    (30
                                                            * (ParkedTitanStore.sleeps(r.what.type)
                                                                    * (0.6
                                                                            + 0.8
                                                                                    * TitanEngine
                                                                                            .rng
                                                                                            .nextDouble())))
                                    : Long.MAX_VALUE;
                    away(
                            w,
                            r,
                            floats
                                    ? "it lies still: it is land now, for "
                                            + (r.rouseAt - SleepingTitanManager.clock) / 30
                                            + " s at most"
                                    : "it sleeps: it is land now, until somebody comes within "
                                            + Math.round(
                                                    SleepingTitanManager.breaksOut(r.what)
                                                            + r.reach)
                                            + " blocks");
                    saveWorld(w, d);
                }
    }

    public static boolean rouse(World w, String name) {
        WorldTitanRegistry d = dens.get(w);
        if (d != null)
            for (ActiveTitanRecord r : d.all)
                if (r.parked && r.root == null && r.what.name.equals(name)) {
                    r.rouse = true;
                    d.wait = 0;
                    return true;
                }
        return false;
    }

    private static void forget(ActiveTitanRecord r) {
        r.root = null;
        r.whole = null;
        r.ready = r.coming = false;
        r.away = SleepingTitanManager.clock;
        r.saw = 0;
    }

    public static void lost(World w, TitanPart root) {
        for (Map.Entry<World, WorldTitanRegistry> e : dens.entrySet())
            for (ActiveTitanRecord r : e.getValue().all)
                if (r.root == root) {
                    if (root.fight != null) {
                        Vector3d h = root.fight.home();
                        r.homed = true;
                        r.homeX = h.x;
                        r.homeZ = h.z;
                    }
                    r.bed = root.bed;
                    forget(r);
                    saveWorld(e.getKey(), e.getValue());
                    logRecord(
                            r,
                            "its record is kept; it comes back when somebody is near "
                                    + TitanEngine.formatVector(new Vector3d(r.x, r.y, r.z)));
                }
    }

    public static void info(java.util.function.Consumer<String> reply) {
        for (Map.Entry<World, WorldTitanRegistry> e : dens.entrySet())
            for (ActiveTitanRecord r : e.getValue().all)
                if (r.root == null)
                    reply.accept(
                            String.format(
                                    "%s: away, %s scale %.2f seed %d in %s at %.0f %.0f %.0f; comes"
                                            + " back when somebody is near there",
                                    r.what.name,
                                    r.what.skin,
                                    r.what.scale,
                                    r.what.seed,
                                    e.getKey().getName(),
                                    r.x,
                                    r.y,
                                    r.z));
    }

    private static void back(World w, WorldTitanRegistry d, ActiveTitanRecord r) {
        SleeperRecord s = r.what;
        if (TitanFounderPlanner.pending(w, s.name)) {
            logRecord(r, "died afloat and is an island now; it does not come back");
            d.all.remove(r);
            saveWorld(w, d);
            return;
        }
        TitanSpecies kind = TitanSpecies.of(s.type);
        TitanSkin skin = TitanSkin.find(s.skin);
        if (kind == null || skin == null) {
            logRecord(
                    r,
                    "cannot come back: there is no "
                            + (kind == null ? "kind " + s.type : "skin " + s.skin));
            return;
        }
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null
                    && p.name.startsWith(s.name + ".")
                    && p.state != TitanPart.State.SETTLED) {
                logRecord(r, "is here already");
                return;
            }
        int needed = kind.estimatedGridCount(s.lost);
        ChunkGridBudget.Reservation resToken =
                ChunkGridBudget.tryReserveTitan(
                        w, new Vector3d(r.x, r.y, r.z), 32.0 * s.scale, needed, s.name);
        if (resToken == null) {
            logRecord(
                    r,
                    "deferred streaming back ("
                            + ChunkGridBudget.format(w)
                            + ", needs "
                            + needed
                            + ")");
            return;
        }
        r.coming = true;
        int gen = SleepingTitanManager.generation;
        long t0 = System.nanoTime();
        StringBuilder note = new StringBuilder();
        Map<String, long[]> whole = new HashMap<>();
        CompletableFuture.supplyAsync(
                        () -> {
                            TitanShape g = kind.grow().of(skin, s.seed, s.scale, s.cls);
                            return Map.entry(
                                    g,
                                    TitanSpawner.build(
                                            g,
                                            note,
                                            all -> {
                                                whole.putAll(cells(all));
                                                if (r.parked) ParkedTitanStore.hurt(w, s, whole);
                                                RestingBedController.hurt(s, all);
                                                TitanHomeStore.lay(w, s, all);
                                            }));
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((res, err) -> {
                            if (gen != SleepingTitanManager.generation || !d.all.contains(r)) {
                                r.coming = false;
                                ChunkGridBudget.releaseReservation(resToken);
                                return;
                            }
                            if (err != null) {
                                r.coming = false;
                                ChunkGridBudget.releaseReservation(resToken);
                                logRecord(r, "could not be grown again: " + err);
                                return;
                            }
                            ChunkGridBudget.refreshReservation(resToken);
                            boolean swims = swims(r),
                                    beds =
                                            r.bed != null
                                                    && r.bed.stand != null
                                                    && r.away >= 0
                                                    && SleepingTitanManager.clock - r.away
                                                            > 30
                                                                    * TitanMind.n(
                                                                            "sleep", "after", 120)
                                                    && TitanMind.n("sleep", "on", 1) != 0;
                            if (beds
                                    && spare(
                                                    near(w),
                                                    r.bed.stand.x,
                                                    r.bed.ground,
                                                    r.bed.stand.z,
                                                    far(r))
                                            > edge(s.scale)) {
                                r.x = r.bed.stand.x;
                                r.y = r.bed.ground;
                                r.z = r.bed.stand.z;
                                r.yaw = r.bed.yaw;
                            }
                            int far = res.getKey().reach() + (swims && r.away >= 0 ? STRAYS : 0),
                                    x = (int) Math.floor(r.x),
                                    y = (int) Math.floor(r.y),
                                    z = (int) Math.floor(r.z);
                            boolean sands = kind.sands();
                            int[]
                                    a =
                                            {
                                                x - far,
                                                y - (swims || sands ? 70 : r.aloft ? 150 : 40),
                                                z - far
                                            },
                                    b =
                                            {
                                                x + far,
                                                y
                                                        + (swims
                                                                ? 70
                                                                : sands
                                                                        ? 110
                                                                        : 50
                                                                                + (flies(r)
                                                                                        ? far / 2
                                                                                        : 0)),
                                                z + far
                                            };
                            if (r.lies != null) {
                                double[] e = SerpentBody.extent(r.lies);
                                int wide = (int) e[4] + 24;
                                a =
                                        new int[] {
                                            (int) e[0] - wide, (int) e[2] - 40, (int) e[1] - wide
                                        };
                                b =
                                        new int[] {
                                            (int) e[0] + wide, (int) e[3] + 50, (int) e[1] + wide
                                        };
                            } else if (kind.winds()) {
                                int wide = (int) (225 * s.scale);
                                a = new int[] {x - wide, y - 60, z - wide};
                                b = new int[] {x + wide, y + 60, z + wide};
                            }
                            int[] from = a, to = b;
                            SleepingTitanManager.loaded(
                                    w,
                                    a,
                                    b,
                                    () -> {
                                        if (gen != SleepingTitanManager.generation
                                                || !d.all.contains(r)) {
                                            r.coming = false;
                                            ChunkGridBudget.releaseReservation(resToken);
                                            return;
                                        }
                                        r.whole = whole;
                                        if (flies(r))
                                            TitanEngine.enliven(
                                                    w,
                                                    new int[] {x - far, y - 60, z - far},
                                                    new int[] {x + far, y + 50 + far / 2, z + far});
                                        else if (kind.winds() || kind.floats() || kind.sands())
                                            TitanEngine.enliven(w, from, to);
                                        put(w, r, res.getKey(), res.getValue(), gen, t0);
                                    });
                        }),
                        w);
    }

    private static final int STRAYS = 60;

    @javax.annotation.Nullable
    private static Vector3d strays(World w, ActiveTitanRecord r, TitanShape g) {
        List<Near> near = near(w);
        double s = r.what.scale, wide = 0.9 * g.reach(), best = -1e9;
        Vector3d to = null;
        for (int i = 0; i < 60; i++) {
            double a = TitanEngine.rng.nextDouble() * 6.2832,
                    d = i == 0 ? 0 : STRAYS * Math.sqrt(TitanEngine.rng.nextDouble()),
                    x = r.x + Math.sin(a) * d,
                    z = r.z + Math.cos(a) * d;
            double
                    f =
                            OceanWaterAdapter.floor(
                                    w,
                                    (int) Math.floor(x),
                                    (int) Math.floor(z),
                                    (int) Math.floor(r.y) + 2),
                    top =
                            Double.isNaN(f)
                                    ? f
                                    : OceanWaterAdapter.surface(
                                            w,
                                            (int) Math.floor(x),
                                            (int) Math.floor(z),
                                            (int) f + 1);
            if (Double.isNaN(top)) {
                if (i == 0 && g.kind.floats()) return null;
                continue;
            }
            for (int j = 0; j < 16 && f < 1e8; j++) {
                double b = j * Math.PI / 8,
                        o = j % 2 == 0 ? wide : 0.5 * wide,
                        h =
                                OceanWaterAdapter.floor(
                                        w,
                                        (int) Math.floor(x + Math.sin(b) * o),
                                        (int) Math.floor(z + Math.cos(b) * o),
                                        (int) f + 2);
                f = Double.isNaN(h) ? 1e9 : Math.max(f, h);
            }
            boolean floats = g.kind.floats();
            double over = top - f - (floats ? g.afloat() : g.height),
                    y = floats ? top - g.afloat() : f + 3 * s;
            if (i == 0 && floats && top - f < g.afloat()) return null;
            if (over < (floats ? 2 : 6) * s || spare(near, x, y, z, far(r)) < edge(s) + 2) continue;
            double least = 1e9;
            boolean seen = false;
            for (Near n : near) {
                least = Math.min(least, n.dist(x, y, z));
                seen |= n.sees(x, y, z);
            }
            double like =
                    (seen ? 0 : 60)
                            + Math.min(50, over)
                            + 0.4 * Math.min(150, least)
                            - 0.3 * d
                            - (least < 60 + 30 * s ? 80 : 0);
            if (like > best) {
                best = like;
                to = new Vector3d(x, y, z);
            }
        }
        return to;
    }

    @SuppressWarnings("unchecked")
    private static void put(
            World w,
            ActiveTitanRecord r,
            TitanShape g,
            List<TitanSpawner.Built> built,
            int gen,
            long t0) {
        boolean beds =
                r.bed != null
                        && r.bed.stand != null
                        && Math.hypot(r.bed.stand.x - r.x, r.bed.stand.z - r.z) < 0.5
                        && r.away >= 0;
        if (!r.parked && r.away >= 0 && fits(r, wide(r, near(w))) < edge(r.what.scale)) {
            r.coming = false;
            r.saw = 0;
            return;
        }
        Vector3d deep = !r.parked && r.away >= 0 && swims(r) ? strays(w, r, g) : null;
        if (deep != null) {
            r.x = deep.x;
            r.y = deep.y;
            r.z = deep.z;
        }
        if (!r.parked && r.away >= 0 && swims(r)) {
            Near by = null;
            for (Near n : near(w))
                if (by == null || n.dist(r.x, r.y, r.z) < by.dist(r.x, r.y, r.z)) by = n;
            if (by != null) {
                double a = Math.atan2(r.x - by.at.x, r.z - by.at.z), l = a + 1.35, m = a - 1.35;
                r.yaw =
                        KinematicRig.wrap(
                                Math.abs(KinematicRig.wrap(l - r.yaw))
                                                < Math.abs(KinematicRig.wrap(m - r.yaw))
                                        ? l
                                        : m);
            }
        }
        Map<String, KinematicRig.Bone>[] bones = new Map[1];
        SleeperRecord s = r.what;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Quaterniond rot = new Quaterniond().rotationY(r.yaw);
        double y = Double.NaN;
        for (TitanShape.Part q : g.parts)
            if (q.sole) {
                TitanShape.V j = g.joint(q);
                Vector3d f = rot.transform(new Vector3d(j.x(), 0, j.z() + 2 * s.scale));
                double v =
                        floor(
                                w,
                                (int) Math.floor(r.x + f.x),
                                (int) Math.floor(r.z + f.z),
                                (int) Math.floor(r.y),
                                s.scale);
                if (!Double.isNaN(v)) y = Double.isNaN(y) ? v : Math.max(y, v);
            }
        if (g.kind.clings()) y = r.y;
        else if (g.kind.sands()) y = r.y;
        else if (r.aloft) {
            double[] c = new double[2];
            new SkyAtmosphereAdapter(w)
                    .column(
                            (int) Math.floor(r.x),
                            (int) Math.floor(r.z),
                            (int) Math.ceil(r.y) + 40,
                            (int) Math.floor(r.y) - 150,
                            c);
            y = Double.isNaN(c[1]) ? r.y : Math.max(r.y, c[1] + 25 * s.scale);
        }
        Vector3d feet = new Vector3d(r.x, Double.isNaN(y) ? r.y : y, r.z);
        int tint =
                g.skin.tint != null
                        ? g.skin.tint
                        : TitanEngine.worldTint(w, (int) Math.floor(r.x), (int) Math.floor(r.z));
        List<TitanPart> limbs = new ArrayList<>();
        TitanPart[] root = {null};
        TitanEngine.brief = r.away >= 0;
        Map<String, KinematicRig.Bone> pose = null;
        Vector3d at = feet;
        ParkedTitanStore.Rec pk = r.parked ? ParkedTitanStore.rec(w, s.name) : null;
        if (pk != null) {
            rot = new Quaterniond().rotationY(pk.yaw);
            TitanShape.V j = g.joint(g.parts.get(0));
            at =
                    new Vector3d(pk.x, pk.y, pk.z)
                            .sub(rot.transform(new Vector3d(j.x(), j.y(), j.z())));
        }
        if (pk != null && pk.local != null && !g.kind.winds()) {
            pose = new HashMap<>();
            for (TitanShape.Part q : g.parts) {
                double[] l = pk.local.get(q.name);
                pose.put(
                        q.name,
                        new KinematicRig.Bone(
                                q.name,
                                null,
                                new Vector3d(),
                                l == null
                                        ? new Quaterniond()
                                        : new Quaterniond(l[0], l[1], l[2], l[3]),
                                () -> true));
            }
        }
        if (g.kind.winds()) {
            if (r.lies == null || r.lies.length != 3 * ((SerpentineShape) g).spine().length)
                r.lies =
                        SerpentBody.laid(
                                g,
                                r.x,
                                r.z,
                                r.yaw,
                                r.y,
                                TitanEngine.land(w, 26 * s.scale + 4, 26 * s.scale + 8));
            if (s.wild != null)
                tint = TitanEngine.worldTint(w, (int) Math.floor(r.x), (int) Math.floor(r.z));
            pose = SerpentBody.pose(g, r.lies);
            rot = new Quaterniond(pose.get(g.parts.get(0).name).rot);
            at = TitanSpawner.origin(g, pose);
        }
        Map<String, TitanPart> made =
                TitanSpawner.assemble(
                        w,
                        es,
                        s.name,
                        g,
                        built,
                        at,
                        rot,
                        tint,
                        null,
                        pose,
                        m -> {},
                        () -> {
                            if (gen != SleepingTitanManager.generation
                                    || root[0] == null
                                    || !TitanEngine.parts.contains(root[0])) return;
                            RestingBedController.lacks(w, root[0], limbs, s);
                            if (r.homed)
                                TitanCombatController.of(w, root[0])
                                        .home()
                                        .set(r.homeX, 0, r.homeZ);
                            if (r.own != null && r.own.length == 4)
                                TitanCombatController.of(w, root[0]).owns(r.own);
                            if (r.will != 0)
                                TitanCombatController.brain(w, root[0], r.will > 0, m -> {});
                            if (r.bed != null && bones[0] != null) {
                                root[0].bed = r.bed.with(bones[0]);
                                if (beds) TitanCombatController.of(w, root[0]).tired();
                                r.bed = null;
                            }
                            r.ready = true;
                            r.away = -1;
                            if (r.parked) {
                                r.rouse = false;
                                r.up = SleepingTitanManager.clock;
                                TitanPart me = root[0];
                                ParkedTitanStore.lift(
                                        w,
                                        s.name,
                                        () -> {
                                            r.parked = false;
                                            r.changed = true;
                                            if (me.walker != null) {
                                                me.walker.released();
                                                if (ParkedTitanStore.isle(s.type))
                                                    me.walker.cue("wake", null);
                                            }
                                        });
                            }
                            logRecord(
                                    r,
                                    String.format(
                                            "is back "
                                                    + (deep != null
                                                            ? "near where it was"
                                                            : beds
                                                                    ? "at its bed"
                                                                    : r.aloft
                                                                            ? "in the air"
                                                                            : "where it stood")
                                                    + ", at %s, after %.1f s: %s scale %.2f%s%s,"
                                                    + " heart %.0f%%",
                                            TitanEngine.formatVector(feet),
                                            (System.nanoTime() - t0) / 1e9,
                                            s.skin,
                                            s.scale,
                                            s.wounds == null
                                                    ? ""
                                                    : ", wounds in " + s.wounds.keySet(),
                                            s.lost == null ? "" : ", without " + List.of(s.lost),
                                            100 * s.pool));
                        });
        if (TitanEngine.brief) {
            TitanEngine.brief = false;
            TitanEngine.made = System.nanoTime();
        }
        root[0] = made.get(g.parts.get(0).name);
        if (root[0] == null || made.size() < g.parts.size()) {
            logRecord(r, "its body could not be made; its record is kept");
            for (TitanPart p : made.values()) {
                TitanEngine.removePart(p);
                TitanEngine.parts.remove(p);
            }
            root[0] = null;
            r.coming = false;
            return;
        }
        limbs.addAll(made.values());
        for (TitanPart p : limbs) grown(g, p, r.whole);
        bones[0] = TitanEngine.giveWalker(root[0], g);
        if (r.parked && root[0].walker != null) {
            root[0].walker.unparks();
            for (TitanPart p : limbs)
                if (p.parent != null) {
                    p.rot.set(p.parent.rot).mul(p.localRot);
                    p.pos.set(p.parent.rot.transform(new Vector3d(p.offset)).add(p.parent.pos));
                }
        }
        r.root = root[0];
    }

    public static void grown(TitanShape g, TitanPart p, Map<String, long[]> whole) {
        long[] all = whole == null ? null : whole.get(RestingBedController.part(p));
        int[] min = p.room == null || all == null ? null : RestingBedController.min(g, p);
        if (min == null) return;
        Set<Long> body = new HashSet<>(), heart = new HashSet<>();
        for (long k : all)
            body.add(
                    TitanShape.key(
                            TitanShape.kx(k) - min[0],
                            TitanShape.ky(k) - min[1],
                            TitanShape.kz(k) - min[2]));
        for (TitanPart.Cell c : p.blocks) body.add(TitanShape.key(c.x(), c.y(), c.z()));
        for (Vector3i c : p.heart) heart.add(TitanShape.key(c.x, c.y, c.z));
        p.room.made(body, heart);
    }

    private static double floor(World w, int x, int z, int y, double scale) {
        int from = y + 2 + (int) Math.ceil(4 * scale), top = from + 48;
        while (from < top && TitanEngine.isSolid(TitanEngine.worldBlock(w, x, from, z))) from++;
        return TitanEngine.groundTop(w, x, z, from, y - 40);
    }

    private ActiveTitanStore() {}
}
