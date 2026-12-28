package com.kingtalon23.titans.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.persistence.ParkedTitanStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.HollowsEventManager;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

public final class TitanTamingManager {
    private TitanTamingManager() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final double PACT_THRESHOLD = 50.0;
    private static final double MARKER_RANGE = 300.0;
    private static final List<String> TIERS =
            List.of("elite", "brute", "titan", "colossus", "primordial");
    private static final Map<String, Integer> BOND_CAP =
            Map.of(
                    "elite", 3,
                    "brute", 3,
                    "titan", 2,
                    "colossus", 1,
                    "primordial", 1);

    public static final class Bond {
        public String titan;
        String ownerUuid;
        String ownerName;
        public String cls;
        public String type;
        @Nullable Double homeX, homeY, homeZ;
        public boolean livedIn;
        @Nullable Double hearthX, hearthY, hearthZ;
        long bondedAt;
    }

    static final class Shard {
        final TitanPart part;
        final List<Vector3i> cells;
        final Set<Long> intact = new java.util.HashSet<>();
        final Set<Long> roots = new HashSet<>();
        boolean severed;

        Shard(TitanPart part, List<Vector3i> cells) {
            this.part = part;
            this.cells = cells;
            for (Vector3i c : cells) intact.add(TitanShape.key(c.x, c.y, c.z));
            if (part != null && part.blocks != null) {
                Set<Long> body = new HashSet<>(part.blocks.size());
                for (TitanPart.Cell bc : part.blocks) {
                    long bk = TitanShape.key(bc.x(), bc.y(), bc.z());
                    if (!intact.contains(bk)) body.add(bk);
                }
                int[][] dirs = {
                    {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                };
                for (Vector3i c : cells) {
                    for (int[] d : dirs) {
                        if (body.contains(TitanShape.key(c.x + d[0], c.y + d[1], c.z + d[2]))) {
                            roots.add(TitanShape.key(c.x, c.y, c.z));
                            break;
                        }
                    }
                }
            }
            if (roots.isEmpty() && !cells.isEmpty()) {
                Vector3i c = cells.get(0);
                roots.add(TitanShape.key(c.x, c.y, c.z));
            }
        }

        Vector3d worldCenter() {
            if (cells.isEmpty() || part == null) return new Vector3d();
            double x = 0, y = 0, z = 0;
            for (Vector3i c : cells) {
                x += c.x;
                y += c.y;
                z += c.z;
            }
            double n = cells.size();
            return part.rot
                    .transform(
                            new Vector3d(
                                    x / n + 0.5 - part.pivot.x,
                                    y / n + 0.5 - part.pivot.y,
                                    z / n + 0.5 - part.pivot.z))
                    .add(part.pos);
        }
    }

    static final class CureAnim {
        static final class Target {
            final TitanPart part;
            final int blockIdx;
            final TitanPart.Cell cell;
            final double dist;
            final boolean isHeart;
            final boolean scar;
            int stage;

            Target(
                    TitanPart part,
                    int blockIdx,
                    TitanPart.Cell cell,
                    double dist,
                    boolean isHeart,
                    boolean scar) {
                this.part = part;
                this.blockIdx = blockIdx;
                this.cell = cell;
                this.dist = dist;
                this.isHeart = isHeart;
                this.scar = scar;
            }
        }

        final World world;
        final TitanPart root;
        final PlayerRef who;
        final String cls;
        final Vector3d heartWorld;
        final List<Target> targets;
        final double maxDist;
        final int whiteId, nativeId, heartId, voidId;
        double t;
        double nextDust, nextShed;
        int shedCount;
        boolean done;

        CureAnim(
                World world,
                TitanPart root,
                PlayerRef who,
                String cls,
                Vector3d heartWorld,
                List<Target> targets,
                double maxDist,
                int whiteId,
                int nativeId,
                int heartId,
                int voidId) {
            this.world = world;
            this.root = root;
            this.who = who;
            this.cls = cls;
            this.heartWorld = heartWorld;
            this.targets = targets;
            this.maxDist = Math.max(8.0, maxDist);
            this.whiteId = whiteId;
            this.nativeId = nativeId;
            this.heartId = heartId;
            this.voidId = voidId;
        }
    }

    static final class State {
        UUID pactOwner;
        String pactOwnerName;
        double favor;
        long lastInteractTick;
        @Nullable Vector3d marker;
        long markerTick;
        @Nullable List<Shard> shards;
        long stunUntilTick;
        double nextStunParticle;
        @Nullable CureAnim cureAnim;
        boolean livedIn;
        @Nullable Vector3d hearthLocal;
    }

    private static final Map<World, Map<String, Bond>> bondsByWorld = new ConcurrentHashMap<>();
    private static final Map<String, State> liveState = new ConcurrentHashMap<>();

    public static String titanId(TitanPart root) {
        if (root == null || root.name == null) return "";
        int dot = root.name.indexOf('.');
        return dot < 0 ? root.name : root.name.substring(0, dot);
    }

    static State state(TitanPart root) {
        return liveState.computeIfAbsent(titanId(root), k -> new State());
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-bonds.json");
    }

    private static Map<String, Bond> bonds(World w) {
        return bondsByWorld.computeIfAbsent(
                w,
                world -> {
                    Map<String, Bond> m = new ConcurrentHashMap<>();
                    Path f = file(world);
                    if (Files.exists(f)) {
                        try {
                            Bond[] arr = GSON.fromJson(Files.readString(f), Bond[].class);
                            if (arr != null)
                                for (Bond b : arr)
                                    if (b != null && b.titan != null) m.put(b.titan, b);
                            TitanEngine.log(
                                    "TAME: loaded "
                                            + m.size()
                                            + " permanent bond(s) for "
                                            + world.getName());
                        } catch (Exception e) {
                            TitanEngine.log("TAME: failed reading " + f + ": " + e);
                        }
                    }
                    return m;
                });
    }

    private static void save(World w) {
        try {
            Map<String, Bond> m = bonds(w);
            Path dst = file(w), tmp = dst.resolveSibling(dst.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(m.values().toArray(new Bond[0])));
            Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            TitanEngine.log("TAME: failed saving bonds: " + e);
        }
    }

    @Nullable
    static Bond bondOf(World w, TitanPart root) {
        return root == null ? null : bonds(w).get(titanId(root));
    }

    public static boolean isBonded(World w, String titanName) {
        if (w == null || titanName == null) return false;
        Bond b = bonds(w).get(titanName);
        return b != null && b.ownerUuid != null && !b.ownerUuid.isEmpty();
    }

    public static boolean isBondedTo(World w, TitanPart root, UUID player) {
        Bond b = bondOf(w, root);
        return b != null && player != null && player.toString().equals(b.ownerUuid);
    }

    public static boolean isCooperativeWith(World w, TitanPart root, UUID player) {
        if (isBondedTo(w, root, player)) return true;
        State st = liveState.get(titanId(root));
        return st != null
                && st.favor >= PACT_THRESHOLD
                && player != null
                && player.equals(st.pactOwner);
    }

    static boolean isLivedIn(World w, TitanPart root) {
        if (root == null) return false;
        String id = titanId(root);
        if (TitanHomeStore.lives(id)) return true;
        Bond b = bonds(w).get(id);
        if (b != null && b.livedIn) return true;
        State st = liveState.get(id);
        return st != null && st.livedIn;
    }

    static int tierRank(String cls) {
        if (cls == null) return 0;
        int idx = TIERS.indexOf(cls.toLowerCase(Locale.ROOT));
        return idx < 0 ? 0 : idx;
    }

    static int capFor(String cls) {
        return BOND_CAP.getOrDefault(cls == null ? "elite" : cls.toLowerCase(Locale.ROOT), 1);
    }

    static int countBonds(World w, UUID owner, String cls) {
        String key = owner.toString();
        String c = cls == null ? "elite" : cls.toLowerCase(Locale.ROOT);
        int n = 0;
        for (Bond b : bonds(w).values()) {
            if (key.equals(b.ownerUuid) && c.equalsIgnoreCase(b.cls)) n++;
        }
        return n;
    }

    public static List<Bond> bondsOf(World w, UUID owner) {
        String key = owner.toString();
        List<Bond> out = new ArrayList<>();
        for (Bond b : bonds(w).values()) if (key.equals(b.ownerUuid)) out.add(b);
        return out;
    }

    public static String releaseBond(World w, UUID owner, @Nullable String titanName) {
        if (titanName == null || titanName.isBlank())
            return "Usage: /titan tame release <titanName>";
        Map<String, Bond> m = bonds(w);
        Bond b = m.get(titanName);
        if (b == null) {
            for (var e : m.entrySet())
                if (e.getKey().equalsIgnoreCase(titanName)) {
                    b = e.getValue();
                    titanName = e.getKey();
                    break;
                }
        }
        if (b == null) return "No bonded Titan named " + titanName + ".";
        if (!owner.toString().equals(b.ownerUuid))
            return titanName + " is bonded to " + b.ownerName + ", not you.";
        m.remove(titanName);
        save(w);
        TitanEngine.log("TAME " + titanName + ": permanent bond released by " + b.ownerName);
        return "Released permanent bond with " + titanName + " (" + b.cls + ").";
    }

    static boolean isMineralOffering(String itemId) {
        if (itemId == null || itemId.isEmpty()) return false;
        String u = itemId.toLowerCase(Locale.ROOT);
        return u.contains("ore_")
                || u.contains("crystal_")
                || u.contains("ingot_")
                || u.contains("bar_")
                || u.contains("gem_")
                || u.contains("rock_")
                || u.contains("stone");
    }

    public static String offer(World w, TitanPart root, PlayerRef who, String itemId) {
        if (root == null || root.parent != null || root.walker == null)
            return "no live Titan found";
        if (root.corrupted)
            return titanId(root)
                    + " is Void-corrupted and ignores offerings — cleanse its heart with a"
                    + " Purifying Crystal in Orbis.";
        Bond existing = bondOf(w, root);
        if (existing != null) {
            if (who.getUuid().toString().equals(existing.ownerUuid)) {
                root.pool = Math.min(1f, root.pool + 0.08f);
                SleepingTitanManager.hear(w.getEntityStore().getStore(), "stir", root.pos, 0.45);
                return titanId(root) + " absorbs the mineral offering and heals its scars.";
            }
            return titanId(root) + " is already permanently bonded to " + existing.ownerName + ".";
        }
        if (!isMineralOffering(itemId)) return "Offer a biome ore, crystal shard, or stone.";

        TitanMind.Temper temper =
                root.fight != null && root.fight.mind != null ? root.fight.mind.temper : null;
        double mult = 1.0;
        if (temper != null) {
            if (temper.patient() > 0.65) mult += 0.25;
            if (temper.spiteful() > 0.65) mult -= 0.25;
            if (temper.bold() < 0.35) mult -= 0.15;
            if (root.pool < 0.85f) mult += 0.30;
        }
        double gain = Math.max(12.0, 26.0 * mult);
        State st = state(root);
        if (st.pactOwner != null
                && !st.pactOwner.equals(who.getUuid())
                && st.favor >= PACT_THRESHOLD) {
            return titanId(root) + " currently has a temporary pact with " + st.pactOwnerName + ".";
        }
        st.pactOwner = who.getUuid();
        st.pactOwnerName = who.getUsername();
        boolean wasCoop = st.favor >= PACT_THRESHOLD;
        st.favor = Math.min(100.0, st.favor + gain);
        st.lastInteractTick = SleepingTitanManager.clock;
        root.pool = Math.min(1f, root.pool + 0.04f);
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.hear(es, "stir", root.pos, 0.5);
        SleepingTitanManager.dust(es, "tear", new Vector3d(root.pos).add(0, 6, 0), 1.0, null);
        if (!wasCoop && st.favor >= PACT_THRESHOLD) {
            TitanEngine.log(
                    "TAME "
                            + titanId(root)
                            + ": temporary cooperative pact formed with "
                            + who.getUsername());
            return titanId(root)
                    + " absorbs your offering with a low rumble and enters a temporary cooperative"
                    + " pact.";
        }
        return st.favor >= PACT_THRESHOLD
                ? titanId(root) + " accepts your offering and remains cooperative."
                : titanId(root)
                        + " tilts its head and absorbs the mineral offering, warming to you.";
    }

    static void aid(World w, TitanPart root, PlayerRef who, double amount, String reason) {
        if (root == null || root.corrupted || who == null) return;
        State st = state(root);
        if (st.pactOwner == null || st.pactOwner.equals(who.getUuid())) {
            st.pactOwner = who.getUuid();
            st.pactOwnerName = who.getUsername();
            st.favor = Math.min(100.0, st.favor + amount);
            st.lastInteractTick = SleepingTitanManager.clock;
            TitanEngine.log(
                    "TAME "
                            + titanId(root)
                            + ": physical aid ("
                            + reason
                            + ") from "
                            + who.getUsername()
                            + " -> favor "
                            + String.format(Locale.ROOT, "%.0f", st.favor));
        }
    }

    public static void onAttackedBy(World w, TitanPart root, @Nullable UUID attacker) {
        if (root == null || attacker == null) return;
        if (isBondedTo(w, root, attacker)) return;
        State st = liveState.get(titanId(root));
        if (st != null && attacker.equals(st.pactOwner) && st.favor > 0) {
            st.favor = 0;
            st.pactOwner = null;
            st.marker = null;
            TitanEngine.log("TAME " + titanId(root) + ": temporary pact broken by attack");
        }
    }

    public static String signalMarker(
            World w, PlayerRef who, Vector3d at, @Nullable String onlyTitan) {
        int steered = 0;
        for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
            if (p.parent != null || p.walker == null || p.dying != null || p.waking != null)
                continue;
            if (onlyTitan != null && !titanId(p).equalsIgnoreCase(onlyTitan)) continue;
            if (!isCooperativeWith(w, p, who.getUuid())) continue;
            if (p.pos.distance(at) > MARKER_RANGE) continue;
            State st = state(p);
            st.marker = new Vector3d(at);
            st.markerTick = SleepingTitanManager.clock;
            st.lastInteractTick = SleepingTitanManager.clock;
            p.walker.go(at.x, at.y, at.z, 10, 0);
            SleepingTitanManager.hear(w.getEntityStore().getStore(), "stir", p.pos, 0.55);
            steered++;
        }
        return steered == 0
                ? "No cooperative or bonded Titan within " + (int) MARKER_RANGE + " blocks."
                : "Signaled "
                        + steered
                        + " Titan(s) toward marker at "
                        + (int) at.x
                        + ", "
                        + (int) at.z
                        + ".";
    }

    public static boolean isStunned(TitanPart root) {
        if (root == null) return false;
        State st = liveState.get(titanId(root));
        return st != null && st.stunUntilTick > SleepingTitanManager.clock;
    }

    public static boolean isCuring(TitanPart root) {
        if (root == null) return false;
        State st = liveState.get(titanId(root));
        return st != null && st.cureAnim != null && !st.cureAnim.done;
    }

    static List<Shard> shardsOf(TitanPart root) {
        if (root == null || !root.corrupted) return List.of();
        State st = state(root);
        if (st.shards == null) {
            List<Shard> list = new ArrayList<>();
            for (TitanPart p : TitanEngine.parts) {
                if (TitanEngine.root(p) != root || p.voidShards == null || p.voidShards.isEmpty())
                    continue;
                for (List<Vector3i> cells : p.voidShards) {
                    if (!cells.isEmpty()) list.add(new Shard(p, cells));
                }
            }
            st.shards = list;
        }
        return st.shards;
    }

    public static void tickVoidBeacons(
            World w, Store<EntityStore> es, TitanPart root, double scale) {
        if (root == null || !root.corrupted) return;
        List<Shard> list = shardsOf(root);
        if (list.isEmpty()) return;
        int idx = (int) ((SleepingTitanManager.clock / 6) % list.size());
        Shard sh = list.get(idx);
        if (sh.severed || sh.cells.isEmpty() || sh.part == null) return;
        Vector3i tip = sh.cells.get(sh.cells.size() - 1);
        Vector3d wp =
                sh.part
                        .rot
                        .transform(
                                new Vector3d(
                                        tip.x + 0.5 - sh.part.pivot.x,
                                        tip.y + 0.5 - sh.part.pivot.y,
                                        tip.z + 0.5 - sh.part.pivot.z))
                        .add(sh.part.pos);
        SleepingTitanManager.dust(es, "voidMotes", wp, Math.max(0.8, Math.sqrt(scale)));
    }

    public static int voidNodesRemaining(TitanPart root) {
        if (root == null || !root.corrupted) return 0;
        int left = 0;
        for (Shard sh : shardsOf(root)) if (!sh.severed) left++;
        return left;
    }

    private static boolean isHeartCell(TitanPart root, int x, int y, int z) {
        if (root.heart == null) return false;
        for (Vector3i h : root.heart) if (h.x == x && h.y == y && h.z == z) return true;
        return false;
    }

    private static void detachShardCells(
            World w, Store<EntityStore> es, TitanPart part, Set<Long> dropKeys) {
        if (part == null || part.grid == null || part.blocks == null || dropKeys.isEmpty()) return;
        List<TitanPart.Cell> detached = new ArrayList<>(dropKeys.size());
        for (TitanPart.Cell c : part.blocks) {
            if (dropKeys.contains(TitanShape.key(c.x(), c.y(), c.z()))) detached.add(c);
        }
        for (long dk : dropKeys) {
            int dx = TitanShape.kx(dk), dy = TitanShape.ky(dk), dz = TitanShape.kz(dk);
            Ref<ChunkStore> sec = part.sectionAt(dx, dy, dz);
            if (sec != null)
                BlockOperations.setBlock(
                        part.grid,
                        sec,
                        dx,
                        dy,
                        dz,
                        0,
                        BlockType.EMPTY,
                        0,
                        0,
                        BlockReleaseQueue.SILENT);
        }
        part.blocks.removeIf(c -> dropKeys.contains(TitanShape.key(c.x(), c.y(), c.z())));
        part.marked = true;
        if (detached.size() < 2) return;

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        double cx = 0, cy = 0, cz = 0;
        for (TitanPart.Cell c : detached) {
            if (c.x() < minX) minX = c.x();
            if (c.y() < minY) minY = c.y();
            if (c.z() < minZ) minZ = c.z();
            cx += c.x() + 0.5;
            cy += c.y() + 0.5;
            cz += c.z() + 0.5;
        }
        cx /= detached.size();
        cy /= detached.size();
        cz /= detached.size();
        List<TitanPart.Cell> shifted = new ArrayList<>(detached.size());
        for (TitanPart.Cell c : detached) {
            shifted.add(
                    new TitanPart.Cell(
                            c.x() - minX, c.y() - minY, c.z() - minZ, c.id(), c.rot(), c.filler()));
        }
        Vector3d pivot = new Vector3d(cx - minX, cy - minY, cz - minZ);
        Vector3d worldCenter =
                part.rot
                        .transform(
                                new Vector3d(
                                        cx - part.pivot.x, cy - part.pivot.y, cz - part.pivot.z))
                        .add(part.pos);
        boolean useTier1 =
                detached.size() >= Math.max(4, ChunkGridBudget.minHeroBlocks(w, worldCenter))
                        && ChunkGridBudget.canSpawnDebrisGrid(
                                w, worldCenter, TitanPart.PartRole.DEBRIS_STANDARD);
        if (!useTier1) {
            int spawned = 0;
            for (TitanPart.Cell c : detached) {
                if (spawned >= 16) break;
                String bKey = TitanEngine.blockName(c.id());
                if (bKey == null || bKey.isEmpty()) continue;
                Vector3d l = new Vector3d(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(part.pivot);
                Vector3d wp = part.rot.transform(new Vector3d(l)).add(part.pos);
                Vector3d vel =
                        new Vector3d(
                                (TitanEngine.rng.nextDouble() - 0.5) * 3.0,
                                1.5 + TitanEngine.rng.nextDouble() * 1.5,
                                (TitanEngine.rng.nextDouble() - 0.5) * 3.0);
                Vector3d spin =
                        new Vector3d(
                                (TitanEngine.rng.nextDouble() - 0.5) * 6.0,
                                (TitanEngine.rng.nextDouble() - 0.5) * 6.0,
                                (TitanEngine.rng.nextDouble() - 0.5) * 6.0);
                BlockEntityPool.spawn(
                        w,
                        es,
                        bKey,
                        c.id(),
                        wp,
                        new org.joml.Quaterniond(part.rot),
                        vel,
                        spin,
                        0.92f,
                        false);
                spawned++;
            }
            return;
        }
        TitanEngine.createPart(
                w,
                es,
                "voidshard" + SleepingTitanManager.clock + "_" + TitanEngine.rng.nextInt(999),
                shifted,
                null,
                null,
                pivot,
                List.of(),
                "elite",
                worldCenter,
                new org.joml.Quaterniond(part.rot),
                null,
                null,
                s -> {},
                dropped -> DebrisPhysicsManager.felled(w, dropped, null));
    }

    public static void onVoidBlockBroken(
            World w,
            TitanPart root,
            TitanPart part,
            Vector3i cell,
            Vector3d worldAt,
            @Nullable PlayerRef who) {
        if (root == null || !root.corrupted || part == null) return;
        long ck = TitanShape.key(cell.x, cell.y, cell.z);
        for (Shard sh : shardsOf(root)) {
            if (sh.severed || sh.part != part) continue;
            if (sh.intact.remove(ck)) {
                Set<Long> connected = new HashSet<>(sh.intact.size());
                ArrayDeque<Long> q = new ArrayDeque<>();
                for (long rk : sh.roots) {
                    if (sh.intact.contains(rk) && connected.add(rk)) q.add(rk);
                }
                int[][] dirs = {
                    {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                };
                while (!q.isEmpty()) {
                    long cur = q.poll();
                    int x = TitanShape.kx(cur), y = TitanShape.ky(cur), z = TitanShape.kz(cur);
                    for (int[] d : dirs) {
                        long nk = TitanShape.key(x + d[0], y + d[1], z + d[2]);
                        if (sh.intact.contains(nk) && connected.add(nk)) q.add(nk);
                    }
                }
                if (connected.size() < sh.intact.size()) {
                    Set<Long> dropKeys = new HashSet<>();
                    for (long k : sh.intact) if (!connected.contains(k)) dropKeys.add(k);
                    sh.intact.retainAll(connected);
                    detachShardCells(w, w.getEntityStore().getStore(), part, dropKeys);
                }
                if (sh.intact.size() <= sh.cells.size() / 2) {
                    severShard(w, root, sh, who);
                } else {
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    SleepingTitanManager.hear(es, "snap", worldAt, 0.7);
                    SleepingTitanManager.dust(es, "tear", worldAt, 1.0, "Rock_Crystal_Void_Block");
                }
                return;
            }
        }
    }

    public static void onVoidNodeBroken(
            World w, TitanPart root, Vector3d at, @Nullable PlayerRef who) {
        if (root == null || !root.corrupted) return;
        Shard best = null;
        double bestD = Double.MAX_VALUE;
        for (Shard sh : shardsOf(root)) {
            if (sh.severed) continue;
            double d = sh.worldCenter().distance(at);
            if (d < bestD) {
                bestD = d;
                best = sh;
            }
        }
        if (best != null) severShard(w, root, best, who);
    }

    private static void severShard(World w, TitanPart root, Shard sh, @Nullable PlayerRef who) {
        if (sh.severed) return;
        sh.severed = true;
        Vector3d wc = sh.worldCenter();
        TitanPart p = sh.part;
        Store<EntityStore> es = w.getEntityStore().getStore();

        if (p != null && !sh.intact.isEmpty()) {
            Set<Long> rem = new HashSet<>(sh.intact);
            sh.intact.clear();
            detachShardCells(w, es, p, rem);
        }

        SleepingTitanManager.hear(es, "snap", wc, 1.0);
        SleepingTitanManager.dust(es, "tear", wc, 1.8, "Rock_Crystal_Void_Block");
        if (root.walker != null) {
            Vector3d away = new Vector3d(root.pos).sub(wc);
            if (away.lengthSquared() < 1e-4) away.set(0, 0, 1);
            else away.normalize();
            root.walker.reflex.hit(away, 0.7, 0.0, p != null ? p.name : root.name, 0.85);
        }
        if (root.fight != null && root.fight.mind != null && who != null) {
            root.fight.mind.hit(who.getUuid(), 0.35, false);
        }

        int left = voidNodesRemaining(root);
        TitanEngine.log(
                "CURE "
                        + titanId(root)
                        + ": protruding Void Shard chopped off ("
                        + left
                        + " remaining)");

        if (left == 0) {
            State st = state(root);
            st.stunUntilTick = SleepingTitanManager.clock + 30L * 60L;
            if (root.walker != null) {
                root.walker.halt();
                root.walker.reflex.stunned = true;
            }
            SleepingTitanManager.hear(es, "roar", root.pos, 1.0);
            SleepingTitanManager.dust(
                    es,
                    "tear",
                    new Vector3d(root.pos).add(0, 8, 0),
                    2.2,
                    "Rock_Crystal_White_Block");
            TitanEngine.log(
                    "STUN "
                            + titanId(root)
                            + ": all Void Shards chopped off — STUNNED for 60 seconds!");
            for (PlayerRef pr : w.getPlayerRefs()) {
                if (pr.getTransform() != null
                        && pr.getTransform().getPosition().distance(root.pos) < 120) {
                    pr.sendMessage(
                            com.hypixel.hytale.server.core.Message.raw(
                                    "[Terrain Titans] All Void Shards shattered! "
                                            + titanId(root)
                                            + " collapses, STUNNED for 60 seconds — purify its"
                                            + " heart now!"));
                }
            }
        }
    }

    @Nullable
    static String crystalTier(String itemId) {
        if (itemId == null || !itemId.startsWith("Titan_Purifying_Crystal_")) return null;
        String t = itemId.substring("Titan_Purifying_Crystal_".length()).toLowerCase(Locale.ROOT);
        return TIERS.contains(t) ? t : null;
    }

    public static String tryCure(
            World w, TitanPart root, PlayerRef who, String crystalItemId, boolean[] consumed) {
        consumed[0] = false;
        if (root == null || root.parent != null || root.walker == null)
            return "no live Titan found";
        String id = titanId(root);
        if (!root.corrupted) return id + " is not Void-corrupted.";
        if (isCuring(root)) return id + " is already undergoing purification!";

        String cTier = crystalTier(crystalItemId);
        if (cTier == null)
            return "Requires a class-matched Purifying Crystal (Titan_Purifying_Crystal_<Class>).";

        Store<EntityStore> es = w.getEntityStore().getStore();
        if (HollowsEventManager.isHollows(w, es)) {
            SleepingTitanManager.hear(es, "roar", root.pos, 1.0);
            SleepingTitanManager.dust(es, "tear", root.pos, 1.8, "Rock_Crystal_Void_Block");
            if (root.fight != null && root.fight.mind != null)
                root.fight.mind.hit(who.getUuid(), 0.9, false);
            TitanEngine.log(
                    "CURE " + id + ": fizzled safely in Guttering Hollows (crystal preserved)");
            return "The Purifying Crystal fizzles harmlessly — Void Titans native to the Guttering"
                    + " Hollows cannot be cured! "
                    + id
                    + " enrages!";
        }

        String tCls = root.className == null ? "titan" : root.className.toLowerCase(Locale.ROOT);
        if (tierRank(cTier) < tierRank(tCls)) {
            return "A " + cTier + " Purifying Crystal is too weak for a " + tCls + " Titan.";
        }

        int cur = countBonds(w, who.getUuid(), tCls);
        int cap = capFor(tCls);
        if (cur >= cap) {
            return "You already hold the maximum " + cap + " bonded " + tCls + " Titan(s).";
        }

        int nodes = voidNodesRemaining(root);
        if (nodes > 0) {
            return id
                    + " still has "
                    + nodes
                    + " protruding Void Shard(s) anchoring its corruption — chop them off first!";
        }

        consumed[0] = true;
        startCureAnim(w, root, who, tCls);
        return id
                + "'s heart ignites with purifying light — Void corruption is shedding across its"
                + " body!";
    }

    private static void startCureAnim(World w, TitanPart root, PlayerRef who, String tCls) {
        int whiteId = BlockType.getAssetMap().getIndex("Rock_Crystal_White_Block");
        int nativeId = BlockType.getAssetMap().getIndex("Rock_Stone");
        int heartId = BlockType.getAssetMap().getIndex("Rock_Crystal_Cyan_Block");
        int voidId = BlockType.getAssetMap().getIndex("Rock_Crystal_Void_Block");
        if (heartId <= 0) heartId = whiteId;

        Vector3d heartW = new Vector3d(root.pos);
        if (root.heart != null && !root.heart.isEmpty()) {
            double hx = 0, hy = 0, hz = 0;
            for (Vector3i h : root.heart) {
                hx += h.x;
                hy += h.y;
                hz += h.z;
            }
            double n = root.heart.size();
            heartW =
                    root.rot
                            .transform(
                                    new Vector3d(
                                            hx / n + 0.5 - root.pivot.x,
                                            hy / n + 0.5 - root.pivot.y,
                                            hz / n + 0.5 - root.pivot.z))
                            .add(root.pos);
        }

        List<CureAnim.Target> targets = new ArrayList<>();
        double maxDist = 0;
        for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
            if (TitanEngine.root(p) != root || p.grid == null || p.blocks == null) continue;
            for (int idx = 0; idx < p.blocks.size(); idx++) {
                TitanPart.Cell c = p.blocks.get(idx);
                String nm = TitanEngine.blockName(c.id());
                boolean isHeart = p == root && isHeartCell(root, c.x(), c.y(), c.z());
                if (!isHeart && !nm.contains("Void") && !nm.equals("Rock_Crystal_Purple_Block"))
                    continue;
                Vector3d cw =
                        p.rot.transform(
                                        new Vector3d(
                                                c.x() + 0.5 - p.pivot.x,
                                                c.y() + 0.5 - p.pivot.y,
                                                c.z() + 0.5 - p.pivot.z))
                                .add(p.pos);
                double d = cw.distance(heartW);
                if (d > maxDist) maxDist = d;
                boolean scar = (c.x() * 7 + c.y() * 13 + c.z() * 5) % 7 == 0;
                targets.add(new CureAnim.Target(p, idx, c, d, isHeart, scar));
            }
        }
        targets.sort(java.util.Comparator.comparingDouble(a -> a.dist));

        State st = state(root);
        st.cureAnim =
                new CureAnim(
                        w, root, who, tCls, heartW, targets, maxDist, whiteId, nativeId, heartId,
                        voidId);
        if (root.walker != null) {
            root.walker.halt();
            root.walker.reflex.stunned = false;
            root.walker.reflex.curePulse = 4.2;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.hear(es, "roar", heartW, 1.0);
        SleepingTitanManager.dust(es, "tear", heartW, 2.4, "Rock_Crystal_White_Block");
        TitanEngine.log(
                "CURE "
                        + titanId(root)
                        + ": started 4.5s animated purification wave ("
                        + targets.size()
                        + " blocks, radius="
                        + String.format(Locale.ROOT, "%.1f", maxDist)
                        + ")");
    }

    static void tickAnim(World w, double dt) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (TitanPart root : new ArrayList<>(TitanEngine.parts)) {
            if (root.parent != null
                    || root.walker == null
                    || root.dying != null
                    || root.grid == null
                    || root.grid.getWorld() != w) continue;
            State st = liveState.get(titanId(root));
            if (st == null) continue;

            if (st.stunUntilTick > 0) {
                if (SleepingTitanManager.clock < st.stunUntilTick && st.cureAnim == null) {
                    root.walker.halt();
                    root.walker.reflex.stunned = true;
                    if ((st.nextStunParticle -= dt) <= 0) {
                        st.nextStunParticle = 0.45;
                        Vector3d heartPos = new Vector3d(root.pos).add(0, 9 * root.walker.scale, 0);
                        if (root.heart != null && !root.heart.isEmpty()) {
                            double hx = 0, hy = 0, hz = 0;
                            for (Vector3i h : root.heart) {
                                hx += h.x;
                                hy += h.y;
                                hz += h.z;
                            }
                            double n = root.heart.size();
                            heartPos =
                                    root.rot
                                            .transform(
                                                    new Vector3d(
                                                            hx / n + 0.5 - root.pivot.x,
                                                            hy / n + 0.5 - root.pivot.y,
                                                            hz / n + 0.5 - root.pivot.z))
                                            .add(root.pos);
                        }
                        SleepingTitanManager.dust(
                                es, "tear", heartPos, 1.6, "Rock_Crystal_Cyan_Block");
                    }
                } else if (SleepingTitanManager.clock >= st.stunUntilTick && st.cureAnim == null) {
                    st.stunUntilTick = 0;
                    root.walker.reflex.stunned = false;
                    TitanEngine.log("STUN " + titanId(root) + ": 60s stun expired");
                }
            }

            CureAnim anim = st.cureAnim;
            if (anim != null && !anim.done) {
                root.walker.halt();
                anim.t += dt;
                double waveFrac = KinematicRig.clamp((anim.t - 0.65) / 3.0, 0.0, 1.0);
                double waveR = waveFrac * (anim.maxDist + 5.0);
                double band = 3.8;

                int updated = 0;
                Vector3d lastWavePos = null;
                for (CureAnim.Target tg : anim.targets) {
                    if (tg.stage == 2) continue;
                    TitanPart p = tg.part;
                    if (p.grid == null || p.blocks == null || tg.blockIdx >= p.blocks.size()) {
                        tg.stage = 2;
                        continue;
                    }
                    if (tg.stage == 0 && (tg.isHeart || (anim.t >= 0.65 && tg.dist <= waveR))) {
                        int flashId = tg.isHeart && anim.heartId > 0 ? anim.heartId : anim.whiteId;
                        Ref<ChunkStore> sec = p.sectionAt(tg.cell.x(), tg.cell.y(), tg.cell.z());
                        BlockType bt =
                                flashId > 0 ? BlockType.getAssetMap().getAsset(flashId) : null;
                        if (sec != null && bt != null) {
                            BlockOperations.setBlock(
                                    p.grid,
                                    sec,
                                    tg.cell.x(),
                                    tg.cell.y(),
                                    tg.cell.z(),
                                    flashId,
                                    bt,
                                    tg.cell.rot(),
                                    tg.cell.filler(),
                                    BlockReleaseQueue.SILENT);
                            p.marked = true;
                            updated++;
                        }
                        tg.stage = 1;
                        if (lastWavePos == null && !tg.isHeart) {
                            lastWavePos =
                                    p.rot.transform(
                                                    new Vector3d(
                                                            tg.cell.x() + 0.5 - p.pivot.x,
                                                            tg.cell.y() + 0.5 - p.pivot.y,
                                                            tg.cell.z() + 0.5 - p.pivot.z))
                                            .add(p.pos);
                        }
                    }
                    if (tg.stage == 1 && (anim.t >= 3.85 || tg.dist <= waveR - band)) {
                        int repl =
                                tg.isHeart && anim.heartId > 0
                                        ? anim.heartId
                                        : (tg.scar && anim.whiteId > 0
                                                ? anim.whiteId
                                                : anim.nativeId);
                        Ref<ChunkStore> sec = p.sectionAt(tg.cell.x(), tg.cell.y(), tg.cell.z());
                        BlockType bt =
                                repl > 0 ? BlockType.getAssetMap().getAsset(repl) : BlockType.EMPTY;
                        if (sec != null && bt != null) {
                            BlockOperations.setBlock(
                                    p.grid,
                                    sec,
                                    tg.cell.x(),
                                    tg.cell.y(),
                                    tg.cell.z(),
                                    repl,
                                    bt,
                                    tg.cell.rot(),
                                    tg.cell.filler(),
                                    BlockReleaseQueue.SILENT);
                            p.blocks.set(
                                    tg.blockIdx,
                                    new TitanPart.Cell(
                                            tg.cell.x(),
                                            tg.cell.y(),
                                            tg.cell.z(),
                                            repl,
                                            tg.cell.rot(),
                                            tg.cell.filler()));
                            p.marked = true;
                            anim.shedCount++;
                        }
                        tg.stage = 2;
                    }
                }

                if (lastWavePos != null && (anim.nextDust -= dt) <= 0) {
                    anim.nextDust = 0.14;
                    SleepingTitanManager.dust(
                            es, "tear", lastWavePos, 1.5, "Rock_Crystal_White_Block");
                    SleepingTitanManager.hear(es, "snap", lastWavePos, 0.55);
                }
                if (lastWavePos != null
                        && anim.voidId > 0
                        && anim.t >= 0.8
                        && anim.t <= 3.5
                        && (anim.nextShed -= dt) <= 0) {
                    anim.nextShed = 0.48;
                    List<TitanPart.Cell> shed =
                            List.of(
                                    new TitanPart.Cell(0, 0, 0, anim.voidId),
                                            new TitanPart.Cell(1, 0, 0, anim.voidId),
                                    new TitanPart.Cell(0, 1, 0, anim.voidId),
                                            new TitanPart.Cell(1, 1, 0, anim.voidId));
                    TitanEngine.createPart(
                            w,
                            es,
                            "voidshed"
                                    + SleepingTitanManager.clock
                                    + "_"
                                    + TitanEngine.rng.nextInt(999),
                            shed,
                            null,
                            null,
                            new Vector3d(1, 1, 0.5),
                            List.of(),
                            "elite",
                            new Vector3d(lastWavePos),
                            new org.joml.Quaterniond()
                                    .rotateXYZ(
                                            TitanEngine.rng.nextDouble(),
                                            TitanEngine.rng.nextDouble(),
                                            TitanEngine.rng.nextDouble()),
                            null,
                            null,
                            s -> {},
                            dropped -> DebrisPhysicsManager.felled(w, dropped, null));
                }

                if (anim.t >= 4.2) {
                    anim.done = true;
                    st.cureAnim = null;
                    st.stunUntilTick = 0;
                    for (TitanPart p : TitanEngine.parts)
                        if (TitanEngine.root(p) == root) p.corrupted = false;
                    root.corrupted = false;
                    root.pool = Math.max(root.pool, 0.65f);
                    root.walker.reflex.stunned = false;
                    if (root.fight != null && root.fight.mind != null) {
                        root.fight.mind.forced = false;
                        root.fight.mind.mild = true;
                        root.fight.mind.set(TitanMind.Feeling.ANGRY, 0);
                        root.fight.mind.set(TitanMind.Feeling.AFRAID, 0);
                        root.fight.mind.set(TitanMind.Feeling.WARY, 0);
                        root.fight.mind.told(TitanMind.Want.WANDER, 10);
                    }
                    String id = titanId(root);
                    Bond b = new Bond();
                    b.titan = id;
                    b.ownerUuid = anim.who.getUuid().toString();
                    b.ownerName = anim.who.getUsername();
                    b.cls = anim.cls;
                    b.type = root.walker.shape.kind.id();
                    b.bondedAt = System.currentTimeMillis();
                    bonds(w).put(id, b);
                    save(w);

                    SleepingTitanManager.hear(es, "stir", root.pos, 0.9);
                    SleepingTitanManager.dust(
                            es,
                            "tear",
                            new Vector3d(root.pos).add(0, 10, 0),
                            2.4,
                            "Rock_Crystal_White_Block");
                    TitanEngine.log(
                            "CURE "
                                    + id
                                    + " ("
                                    + anim.cls
                                    + "): animated purification complete ("
                                    + anim.shedCount
                                    + " blocks purified) — permanently bonded to "
                                    + anim.who.getUsername());
                    anim.who.sendMessage(
                            com.hypixel.hytale.server.core.Message.raw(
                                    "[Terrain Titans] "
                                            + id
                                            + " awakens cleansed and is permanently bonded to "
                                            + anim.who.getUsername()
                                            + "!"));
                }
            }
        }
    }

    public static String requestPark(World w, TitanPart root, PlayerRef who) {
        if (root == null || root.parent != null || root.walker == null)
            return "no live Titan found";
        if (!isCooperativeWith(w, root, who.getUuid()))
            return titanId(root) + " is not cooperative or bonded to you.";
        root.walker.halt();
        boolean ok = ParkedTitanStore.bakeNow(w, root);
        return ok
                ? titanId(root)
                        + " settles into real world blocks (Park-to-Build ready). Wake it anytime"
                        + " to lift your build."
                : titanId(root) + " is halting — give it a moment to settle before parking.";
    }

    public static String setHome(World w, TitanPart root, PlayerRef who, Vector3d anchor) {
        Bond b = bondOf(w, root);
        if (b == null || !who.getUuid().toString().equals(b.ownerUuid))
            return titanId(root) + " is not bonded to you.";
        b.homeX = anchor.x;
        b.homeY = anchor.y;
        b.homeZ = anchor.z;
        save(w);
        return "Home anchor set for "
                + b.titan
                + " at "
                + (int) anchor.x
                + ", "
                + (int) anchor.y
                + ", "
                + (int) anchor.z
                + ".";
    }

    public static String markHearth(World w, TitanPart root, PlayerRef who, Vector3d at) {
        if (root == null || root.parent != null) return "no live Titan found";
        String id = titanId(root);
        State st = state(root);
        st.livedIn = true;
        st.hearthLocal = new Vector3d(at).sub(root.pos);
        Bond b = bonds(w).get(id);
        if (b != null) {
            b.livedIn = true;
            b.hearthX = at.x;
            b.hearthY = at.y;
            b.hearthZ = at.z;
            save(w);
        }
        TitanEngine.log(
                "HEARTH "
                        + id
                        + ": marked lived-in by "
                        + who.getUsername()
                        + " (safe motion + respawn beacon active)");
        return id
                + " is now marked lived-in (Titan Hearth active — stabilized motion, build"
                + " protected, tracking beacon locked).";
    }

    static void tick(World w) {
        if (SleepingTitanManager.clock % 30 != 0) return;
        for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
            if (p.parent != null || p.walker == null || p.dying != null || p.waking != null)
                continue;
            String id = titanId(p);
            Bond b = bonds(w).get(id);
            State st = liveState.get(id);

            if (b != null) {
                if (p.pool < 1f && !p.walker.moving) {
                    p.pool = Math.min(1f, p.pool + 0.002f);
                }
            }
            if (b == null && st != null && st.favor > 0) {
                double decay = p.walker.moving ? 0.45 : 0.18;
                if (SleepingTitanManager.clock - st.lastInteractTick > 30 * 45) {
                    boolean wasCoop = st.favor >= PACT_THRESHOLD;
                    st.favor = Math.max(0, st.favor - decay);
                    if (wasCoop && st.favor < PACT_THRESHOLD) {
                        st.marker = null;
                        SleepingTitanManager.hear(
                                w.getEntityStore().getStore(), "stir", p.pos, 0.35);
                        TitanEngine.log("TAME " + id + ": temporary pact expired peacefully");
                    }
                }
            }
            if (st != null
                    && st.marker != null
                    && (p.pos.distance(st.marker) < 18.0
                            || SleepingTitanManager.clock - st.markerTick > 30 * 120)) {
                st.marker = null;
            }
        }
    }
}
