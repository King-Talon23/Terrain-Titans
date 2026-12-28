package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.Color;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.environment.config.Environment;
import com.hypixel.hytale.server.core.asset.type.gameplay.WorldConfig;
import com.hypixel.hytale.server.core.asset.type.particle.config.ParticleSystem;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.EnvironmentSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.shape.TerrainSkin;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class SleepingTitanManager {
    static double bigRange = 400,
            standSeconds = 6,
            spawnRadius = 64,
            maxUneven = 8,
            maxHill = 19,
            particleRange = 220;
    static int groundLeft = 6;
    public static int hitsToWake = 3,
            blocksPerTick = 1500,
            readsPerTick = 150000,
            breakAhead = 5,
            slabs = 10,
            dustPerTick = 14;

    private record Puff(String name, float size) {}

    private static final Map<String, String> sounds = new HashMap<>();
    private static final Map<String, Double> closeUp = new HashMap<>();
    private static final Map<String, List<Puff>> particles = new HashMap<>();
    private static final Set<String> unknown = ConcurrentHashMap.newKeySet();

    public static void load() {
        try (InputStream in = SleepingTitanManager.class.getResourceAsStream("/titans/wake.json")) {
            if (in == null) {
                TitanEngine.log("wake.json missing from the jar; using built-in defaults");
                return;
            }
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            TitanRiseSequence.hillHeight =
                    KinematicRig.clamp(num(o, "hillHeight", TitanRiseSequence.hillHeight), 6, 20);
            TitanRiseSequence.seconds =
                    KinematicRig.clamp(num(o, "seconds", TitanRiseSequence.seconds), 4, 40);
            standSeconds = num(o, "standSeconds", standSeconds);
            hitsToWake = (int) num(o, "hits", hitsToWake);
            blocksPerTick = (int) Math.max(50, num(o, "blocksPerTick", blocksPerTick));
            readsPerTick = (int) Math.max(1000, num(o, "readsPerTick", readsPerTick));
            TitanEngine.fillPerTick =
                    (int) Math.max(1000, num(o, "fillPerTick", TitanEngine.fillPerTick));
            breakAhead = (int) KinematicRig.clamp(num(o, "breakAhead", breakAhead), 1, 30);
            slabs = (int) num(o, "slabs", slabs);
            dustPerTick = (int) num(o, "dustPerTick", dustPerTick);
            if (o.has("near")) {
                JsonObject q = o.getAsJsonObject("near");
                nearOn = num(q, "on", 1);
                nearSneaks = Math.max(0.05, num(q, "sneaks", nearSneaks));
                nearRuns = Math.max(0.05, num(q, "runs", nearRuns));
                nearVary = KinematicRig.clamp(num(q, "vary", nearVary), 0, 0.9);
                for (String c : List.copyOf(near.keySet()))
                    if (q.has(c))
                        near.put(
                                c,
                                new double[] {
                                    MoveLibrary.num(q.getAsJsonArray(c).get(0)),
                                    MoveLibrary.num(q.getAsJsonArray(c).get(1))
                                });
            }
            spawnRadius = num(o, "spawnRadius", spawnRadius);
            maxUneven = num(o, "maxUneven", maxUneven);
            closeUp.clear();
            if (o.has("closeUp"))
                for (var e : o.getAsJsonObject("closeUp").entrySet())
                    closeUp.put(e.getKey(), MoveLibrary.num(e.getValue()));
            groundLeft = (int) KinematicRig.clamp(num(o, "groundLeft", groundLeft), 0, UNDER);
            particleRange = num(o, "particleRange", particleRange);
            bigRange = num(o, "bigRange", bigRange);
            maxHill =
                    KinematicRig.clamp(
                            num(o, "maxHill", maxHill), TitanRiseSequence.hillHeight, 20);
            particleRange = num(o, "particleRange", particleRange);
            names(o, "sounds", sounds);
            if (o.has("particles"))
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("particles").entrySet()) {
                    List<Puff> l = new ArrayList<>();
                    for (JsonElement q : e.getValue().getAsJsonArray())
                        l.add(
                                new Puff(
                                        q.getAsJsonObject().get("name").getAsString(),
                                        (float) num(q.getAsJsonObject(), "size", 1)));
                    particles.put(e.getKey(), l);
                }
            TitanEngine.log(
                    "wake: "
                            + TitanRiseSequence.seconds
                            + " s at scale 1, "
                            + blocksPerTick
                            + " world blocks/tick, stand "
                            + standSeconds
                            + " s or "
                            + hitsToWake
                            + " hits, not within "
                            + spawnRadius
                            + " of spawn");
        } catch (Exception e) {
            TitanEngine.log("wake.json failed to load (" + e + "); using built-in defaults");
        }
    }

    private static double num(JsonObject o, String k, double d) {
        return MoveLibrary.num(o, k, d);
    }

    private static void names(JsonObject o, String k, Map<String, String> into) {
        if (o.has(k))
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(k).entrySet())
                into.put(e.getKey(), e.getValue().getAsString());
    }

    private static final class Nest {
        final List<SleeperRecord> all = new CopyOnWriteArrayList<>();
        volatile boolean loaded, known;
        long beat, ticks;
    }

    private static final Map<World, Nest> nests = new ConcurrentHashMap<>();
    static final List<WakeSequenceRunner> runs = new CopyOnWriteArrayList<>();
    public static volatile int generation;
    public static long clock;

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-asleep.json");
    }

    private static void read(World w, Nest n) {
        try {
            if (!Files.exists(file(w))) return;
            SleeperRecord[] all =
                    new Gson().fromJson(Files.readString(file(w)), SleeperRecord[].class);
            if (all != null)
                for (SleeperRecord s : all) {
                    n.all.add(s);
                    try {
                        TitanSpawner.count =
                                Math.max(
                                        TitanSpawner.count,
                                        Integer.parseInt(s.name.replaceAll("\\D", "")));
                    } catch (NumberFormatException e) {
                    }
                }
            TitanEngine.log(w.getName() + ": " + n.all.size() + " sleeping Titan(s) loaded");
        } catch (Exception e) {
            TitanEngine.log("could not read " + file(w) + ": " + e);
        }
    }

    private static void save(World w, Nest n) {
        try {
            Path dst = file(w), tmp = dst.resolveSibling(dst.getFileName() + ".tmp");
            Files.writeString(tmp, new Gson().toJson(n.all.toArray(new SleeperRecord[0])));
            Files.move(tmp, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            TitanEngine.log("could not save " + file(w) + ": " + e);
        }
    }

    static void lies(World w, SleeperRecord s) {
        Nest n = nests.computeIfAbsent(w, q -> new Nest());
        s.busy = s.stirs = false;
        s.hits = 0;
        s.woke = null;
        s.retry = clock + 60;
        s.stood = new java.util.WeakHashMap<>();
        if (!n.all.contains(s)) n.all.add(s);
        save(w, n);
    }

    public static double breaksOut(SleeperRecord s) {
        return near.getOrDefault(s.cls == null ? "titan" : s.cls, near.get("titan"))[1];
    }

    public static boolean knows(World w) {
        Nest n = nests.get(w);
        return n != null && n.known;
    }

    public static boolean sleeps(World w, String name) {
        Nest n = nests.get(w);
        if (n != null) for (SleeperRecord s : n.all) if (s.name.equals(name)) return true;
        return false;
    }

    @Nullable
    public static String lies(World w, double x, double z, double far) {
        Nest n = nests.get(w);
        if (n != null)
            for (SleeperRecord s : n.all)
                if (Math.hypot(s.ox - x, s.oz - z) < far + 46 * s.scale) return s.name;
        return null;
    }

    static void forget(World w, SleeperRecord s) {
        Nest n = nests.get(w);
        if (n != null && n.all.remove(s)) save(w, n);
    }

    public static final class Eye {
        final ChunkStore store;
        private int sx = Integer.MIN_VALUE, sy, sz;
        public Ref<ChunkStore> ref;
        public BlockSection blocks;
        public BlockComponentSection extras;

        public Eye(World w) {
            store = w.getChunkStore();
        }

        public void forget() {
            sx = Integer.MIN_VALUE;
        }

        public boolean at(int x, int y, int z) {
            if (sx != x >> 5 || sy != y >> 5 || sz != z >> 5) {
                sx = x >> 5;
                sy = y >> 5;
                sz = z >> 5;
                ref = store.getChunkSectionReferenceAtBlock(x, y, z);
                boolean ok = ref != null && ref.isValid();
                blocks =
                        ok
                                ? ref.getStore().getComponent(ref, BlockSection.getComponentType())
                                : null;
                extras =
                        ok
                                ? ref.getStore()
                                        .getComponent(ref, BlockComponentSection.getComponentType())
                                : null;
            }
            return blocks != null;
        }

        public boolean extra(int x, int y, int z) {
            return extras != null && extras.hasBlockComponents(ChunkUtil.indexBlock(x, y, z));
        }

        public boolean full(int x, int y, int z) {
            if (!at(x, y, z) || !extra(x, y, z)) return false;
            int i = ChunkUtil.indexBlock(x, y, z);
            Ref<ChunkStore> r = extras.getBlockReference(i);
            Holder<ChunkStore> h = r == null ? extras.getBlockHolder(i) : null;
            ItemContainerBlock c =
                    r != null && r.isValid()
                            ? r.getStore().getComponent(r, ItemContainerBlock.getComponentType())
                            : h != null
                                    ? h.getComponent(ItemContainerBlock.getComponentType())
                                    : null;
            return c != null && c.getItemContainer() != null && !c.getItemContainer().isEmpty();
        }
    }

    public static void loaded(World w, int[] a, int[] b, Runnable then) {
        List<CompletableFuture<?>> all = new ArrayList<>();
        for (int x = Math.min(a[0], b[0]) >> 5; x <= Math.max(a[0], b[0]) >> 5; x++)
            for (int y = Math.min(a[1], b[1]) >> 5; y <= Math.max(a[1], b[1]) >> 5; y++)
                for (int z = Math.min(a[2], b[2]) >> 5; z <= Math.max(a[2], b[2]) >> 5; z++)
                    try {
                        all.add(
                                w.getChunkStore()
                                        .getChunkSectionReferenceAsync(
                                                x, y, z, TitanEngine.SECTION_FLAGS));
                    } catch (RuntimeException e) {
                    }
        CompletableFuture.allOf(all.toArray(new CompletableFuture[0]))
                .orTimeout(10, TimeUnit.SECONDS)
                .whenCompleteAsync(
                        SafeExecutor.done((r, e) -> {
                            if (e != null)
                                TitanEngine.log(
                                        "wake loaded: timed out waiting for "
                                                + all.size()
                                                + " chunk sections ("
                                                + e
                                                + ")");
                            then.run();
                        }),
                        w);
    }

    static String forbidden(World w, SleeperRecord s) {
        double far = spawnRadius + 45 * s.scale;
        try {
            var p = w.getWorldConfig().getSpawnProvider();
            if (p != null && p.isWithinSpawnDistance(new Vector3d(s.ox, s.oy, s.oz), far))
                return String.format("too close to the world spawn (needs %.0f blocks)", far);
        } catch (RuntimeException e) {
            TitanEngine.log("spawn distance could not be checked: " + e);
        }
        if (!w.getGameplayConfig().getWorldConfig().isBlockPlacementAllowed())
            return "this world does not allow placing blocks";
        TitanSpecies kNew = TitanSpecies.of(s.type);
        int gNew = kNew != null ? kNew.estimatedGridCount(s.lost) : 14;
        Nest nest = nests.get(w);
        if (nest != null) {
            for (SleeperRecord other : nest.all) {
                if (other == s || other.name.equals(s.name)) continue;
                TitanSpecies kOther = TitanSpecies.of(other.type);
                int gOther = kOther != null ? kOther.estimatedGridCount(other.lost) : 14;
                if (gNew + gOther > ChunkGridBudget.DEBRIS_TOTAL_CAP) {
                    double dist = Math.hypot(other.ox - s.ox, other.oz - s.oz);
                    if (dist < 260.0) {
                        return String.format(
                                "too close (%.0f blocks) to heavy sleeper %s (%d+%d > %d grids;"
                                        + " needs 260 blocks)",
                                dist, other.name, gNew, gOther, ChunkGridBudget.DEBRIS_TOTAL_CAP);
                    }
                }
            }
        }
        Eye eye = new Eye(w);
        if (s.natural || s.base == null) {
            if (eye.at(s.ox, s.oy, s.oz)) {
                EnvironmentSection env =
                        eye.ref
                                .getStore()
                                .getComponent(eye.ref, EnvironmentSection.getComponentType());
                Environment e =
                        env == null
                                ? null
                                : Environment.getAssetMap().getAsset(env.get(s.ox, s.oy, s.oz));
                if (e != null && !e.isBlockModificationAllowed())
                    return "blocks are protected at "
                            + s.ox
                            + " "
                            + s.oy
                            + " "
                            + s.oz
                            + " ("
                            + e.getId()
                            + ")";
            }
            return null;
        }
        for (int z = 0; z < s.nz; z += 4)
            for (int x = 0; x < s.nx; x += 4) {
                int a = s.wx(x + s.x0, z + s.z0),
                        b = s.wz(x + s.x0, z + s.z0),
                        top = s.oy + s.base[z * s.nx + x];
                for (int d : new int[] {1, (int) (12 * s.scale)}) {
                    int y = top - d;
                    if (!eye.at(a, y, b))
                        return "the ground at " + a + " " + y + " " + b + " is not loaded";
                    EnvironmentSection env =
                            eye.ref
                                    .getStore()
                                    .getComponent(eye.ref, EnvironmentSection.getComponentType());
                    Environment e =
                            env == null
                                    ? null
                                    : Environment.getAssetMap().getAsset(env.get(a, y, b));
                    if (e != null && !e.isBlockModificationAllowed())
                        return "blocks are protected at "
                                + a
                                + " "
                                + y
                                + " "
                                + b
                                + " ("
                                + e.getId()
                                + ")";
                }
            }
        return null;
    }

    static final int UNDER = 12;

    public static int solidUnder(Eye eye, int x, int y, int z) {
        int n = 0;
        for (int i = 1; i <= UNDER; i++)
            if (eye.at(x, y - i, z) && TitanEngine.isSolid(eye.blocks.get(x, y - i, z))) n++;
        return n;
    }

    static int mayBeThin(int columns) {
        return Math.max(4, columns / 300);
    }

    static int mayBeHollow(int columns) {
        return Math.max(4, columns / 8);
    }

    public static String unbreakable(World w, Set<Integer> ids) {
        WorldConfig c = w.getGameplayConfig().getWorldConfig();
        for (int id : ids) {
            BlockType t = BlockType.getAssetMap().getAsset(id);
            if (t != null && !c.isBlockBreakingAllowed(t))
                return "this world does not allow breaking " + t.getId();
        }
        return null;
    }

    public static int cost(int units, int perTick) {
        return Math.max(1, (int) Math.ceil((double) units * TitanEngine.fillPerTick / perTick));
    }

    public static void bury(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanSpecies kind,
            String skinId,
            long seed,
            double scale,
            String cls,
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
        if (!(scale >= kind.least() && scale <= kind.most())) {
            reply.accept(
                    String.format(
                            "scale must be %.2f to %.2f for %s",
                            kind.least(), kind.most(), kind.id()));
            return;
        }
        TransformComponent pt = es.getComponent(player, TransformComponent.getComponentType());
        if (pt == null) {
            reply.accept("no player transform");
            return;
        }
        int quarter = Math.floorMod((int) Math.round(pt.getRotation().yaw() / (Math.PI / 2)), 4);
        int away = (int) Math.round(24 * Math.min(1.5, scale)) + 10;
        Vector3d at = new Vector3d(pt.getPosition()),
                front =
                        new org.joml.Quaterniond()
                                .rotateY(quarter * Math.PI / 2)
                                .transform(new Vector3d(0, 0, 1));
        int ox = (int) Math.floor(at.x - front.x * away),
                oz = (int) Math.floor(at.z - front.z * away);
        int py = (int) Math.floor(at.y);
        double top = TitanEngine.groundTop(w, ox, oz, Math.min(315, py + 48), 4);
        int oy = Double.isNaN(top) ? py : (int) Math.floor(top);
        String name = kind.id() + (++TitanSpawner.count);
        if (kind.wakes() != null) {
            TitanSkin liveSkin = TerrainSkin.fromWorld(w, skin, ox, oy, oz, scale);
            lay(
                    w,
                    kind,
                    liveSkin,
                    seed,
                    scale,
                    cls,
                    name,
                    quarter,
                    ox,
                    oz,
                    oy,
                    null,
                    m -> reply.accept(name + ": " + m));
            return;
        }
        layNatural(
                w,
                kind,
                skin,
                seed,
                scale,
                cls,
                name,
                quarter,
                ox,
                oy,
                oz,
                null,
                m -> reply.accept(name + ": " + m));
    }

    public static void layNatural(
            World w,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            @Nullable String cls,
            String name,
            int quarter,
            int ox,
            int oy,
            int oz,
            @Nullable String wild,
            Consumer<String> reply) {
        SleeperRecord s = new SleeperRecord();
        s.natural = true;
        s.name = name;
        s.type = kind.id();
        s.skin = skin.id;
        s.seed = seed;
        s.scale = scale;
        s.cls = cls != null ? cls : TitanHealthConfig.classFor(48 * scale);
        s.quarter = Math.floorMod(quarter, 4);
        s.wild = wild;
        s.ox = ox;
        s.oy = oy;
        s.oz = oz;
        String no = forbidden(w, s);
        if (no != null) {
            TitanEngine.log("bury " + name + ": refused: " + no);
            reply.accept("refused: " + no);
            return;
        }
        Nest nest = nests.computeIfAbsent(w, q -> new Nest());
        nest.all.add(s);
        save(w, nest);
        String msg =
                String.format(
                        "asleep invisibly in the natural terrain at %d %d %d (%s %s, scale %.2f, 0"
                            + " blocks altered). Wake with /titan wake %s or by approaching/mining",
                        s.ox, s.oy, s.oz, s.cls, kind.id(), s.scale, s.name);
        TitanEngine.log("bury " + name + ": " + msg);
        reply.accept(msg);
    }

    static void lay(
            World w,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            String cls,
            String name,
            int quarter,
            int ox,
            int oz,
            int py,
            @Nullable String wild,
            Consumer<String> reply) {
        int[] reach = HillFormation.reach(scale);
        int wide = Math.max(reach[0], Math.max(reach[1], reach[2])) + 1, side = 2 * wide + 1;
        SleeperRecord s = new SleeperRecord();
        s.name = name;
        s.type = kind.id();
        s.skin = skin.id.replace("_live", "");
        s.seed = seed;
        s.scale = scale;
        s.quarter = quarter;
        s.wild = wild;
        s.ox = ox;
        s.oz = oz;
        int up = (int) (25 + 15 * scale), deep = (int) (34 * scale) + UNDER, gen = generation;
        s.x0 = -reach[0];
        s.z0 = -reach[1];
        s.nx = reach[0] * 2 + 1;
        s.nz = reach[1] + reach[2] + 1;
        Consumer<String> say =
                m -> {
                    TitanEngine.log("bury " + s.name + ": " + m);
                    reply.accept(m);
                };
        say.accept(
                String.format("making a hill: skin %s, seed %d, scale %.2f", skin.id, seed, scale));
        long t0 = System.nanoTime();
        CompletableFuture.supplyAsync(() ->
                        kind.wakes()
                                .of(
                                        kind.grow().of(skin, seed, scale, cls),
                                        TitanRiseSequence.hillHeight))
                .whenCompleteAsync(
                        SafeExecutor.done((k, err) -> {
                            if (err != null) {
                                say.accept("failed: " + err);
                                return;
                            }
                            s.cls = k.g.cls;
                            int[] all = new int[side * side];
                            loaded(
                                    w,
                                    new int[] {ox - wide, py - up - deep - 3 * UNDER, oz - wide},
                                    new int[] {ox + wide, py + up + (int) (20 * scale), oz + wide},
                                    () -> {
                                        for (int z = 0; z < side; z++) {
                                            int row = z;
                                            TitanEngine.later(
                                                    w,
                                                    cost(side * up, readsPerTick),
                                                    () -> {
                                                        for (int x = 0; x < side; x++) {
                                                            double h =
                                                                    TitanEngine.groundTop(
                                                                            w,
                                                                            ox - wide + x,
                                                                            oz - wide + row,
                                                                            py + up,
                                                                            py - up);
                                                            all[row * side + x] =
                                                                    Double.isNaN(h)
                                                                            ? Integer.MIN_VALUE
                                                                            : (int) h;
                                                        }
                                                    });
                                        }
                                        TitanEngine.later(
                                                w,
                                                1,
                                                () ->
                                                        turns(
                                                                w,
                                                                s,
                                                                k.g,
                                                                all,
                                                                wide,
                                                                quarter,
                                                                0,
                                                                up,
                                                                gen,
                                                                t0,
                                                                new String[1],
                                                                say));
                                    });
                        }),
                        w);
    }

    private static void turns(
            World w,
            SleeperRecord s,
            TitanShape g,
            int[] all,
            int wide,
            int quarter,
            int i,
            int up,
            int gen,
            long t0,
            String[] first,
            Consumer<String> say) {
        if (gen != generation) return;
        if (i == 4) {
            say.accept("refused: " + first[0]);
            return;
        }
        s.quarter = (quarter + new int[] {0, 1, 3, 2}[i]) % 4;
        Consumer<String> no =
                why -> {
                    if (first[0] == null) first[0] = why;
                    if (i < 3)
                        TitanEngine.log(
                                "bury "
                                        + s.name
                                        + ": not facing "
                                        + s.quarter * 90
                                        + " degrees: "
                                        + why);
                    turns(w, s, g, all, wide, quarter, i + 1, up, gen, t0, first, say);
                };
        int[] raw = new int[s.nx * s.nz];
        for (int z = 0; z < s.nz; z++)
            for (int x = 0; x < s.nx; x++)
                raw[z * s.nx + x] =
                        all[
                                (s.wz(x + s.x0, z + s.z0) - s.oz + wide) * (2 * wide + 1)
                                        + s.wx(x + s.x0, z + s.z0)
                                        - s.ox
                                        + wide];
        int[] middle = {0};
        String why = even(s, raw, up, middle);
        if (why != null) {
            no.accept(why);
            return;
        }
        double[] hill = {TitanRiseSequence.hillHeight};
        dig(
                w,
                s,
                raw,
                hill,
                no,
                () -> {
                    String[] bad = {null};
                    CompletableFuture.supplyAsync(
                                    () -> {
                                        TitanRiseSequence k = g.kind.wakes().of(g, hill[0]);
                                        int oy = middle[0] - k.level;
                                        bad[0] =
                                                k.plan(
                                                                (x, z, near) -> {
                                                                    int c =
                                                                            s.col(
                                                                                    (int)
                                                                                            Math
                                                                                                    .floor(
                                                                                                            x),
                                                                                    (int)
                                                                                            Math
                                                                                                    .floor(
                                                                                                            z));
                                                                    return c < 0
                                                                            ? Double.NaN
                                                                            : raw[c] - oy;
                                                                })
                                                        .problem;
                                        return k;
                                    })
                            .whenCompleteAsync(
                                    SafeExecutor.done((k, err) -> {
                                        if (err != null) {
                                            say.accept("failed: " + err);
                                            return;
                                        }
                                        if (gen != generation) return;
                                        if (bad[0] != null) {
                                            no.accept("it could not get up again here: " + bad[0]);
                                            return;
                                        }
                                        if (hill[0] > TitanRiseSequence.hillHeight)
                                            say.accept(
                                                    String.format(
                                                            "the ground is thin here, so it lies"
                                                                + " shallower under a higher hill"
                                                                + " (%.0f instead of %.0f)",
                                                            hill[0] * s.scale,
                                                            TitanRiseSequence.hillHeight
                                                                    * s.scale));
                                        settleIn(w, s, k, hill[0], raw, middle[0], gen, t0, say);
                                    }),
                                    w);
                });
    }

    private static void dig(
            World w,
            SleeperRecord s,
            int[] raw,
            double[] hill,
            Consumer<String> no,
            Runnable then) {
        TitanSpecies.Digs digs = TitanSpecies.of(s.type).digs();
        List<double[]> tries = new ArrayList<>();
        for (double h = TitanRiseSequence.hillHeight; h < maxHill + 2.9; h += 3)
            tries.add(new double[] {Math.min(h, maxHill), 0, 0});
        int[] n = {0, Integer.MAX_VALUE};
        for (int z = 0; z < s.nz; z += 2) {
            int row = z;
            TitanEngine.later(
                    w,
                    cost(s.nx / 2 * (int) (40 * s.scale + UNDER), readsPerTick),
                    () -> {
                        Eye eye = new Eye(w);
                        for (int x = 0; x < s.nx; x += 2) {
                            int mx = x + s.x0, mz = row + s.z0, top = raw[row * s.nx + x];
                            if (top == Integer.MIN_VALUE
                                    || digs.at(mx / s.scale, mz / s.scale, 13) == 0) continue;
                            n[0]++;
                            int a = s.wx(mx, mz), b = s.wz(mx, mz);
                            for (double[] t : tries) {
                                int y =
                                        top
                                                - (int)
                                                        Math.ceil(
                                                                digs.at(
                                                                                mx / s.scale,
                                                                                mz / s.scale,
                                                                                t[0])
                                                                        * s.scale);
                                if (solidUnder(eye, a, y, b) >= groundLeft) continue;
                                t[1]++;
                                boolean floor = false;
                                for (int i = UNDER + 1; i <= 4 * UNDER && !floor; i++)
                                    floor =
                                            y - i >= 0
                                                    && eye.at(a, y - i, b)
                                                    && TitanEngine.isSolid(
                                                            eye.blocks.get(a, y - i, b));
                                if (!floor || y <= UNDER) t[2]++;
                            }
                            if (digs.at(mx / s.scale, mz / s.scale, 13) < 30) continue;
                            int d = 0, gap = 0;
                            while (d < 200 && gap < UNDER && eye.at(a, top - 1 - d, b))
                                gap =
                                        TitanEngine.isSolid(eye.blocks.get(a, top - 1 - d++, b))
                                                ? 0
                                                : gap + 1;
                            n[1] = Math.min(n[1], d - gap);
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    for (double[] t : tries)
                        if (t[1] <= mayBeThin(n[0])) {
                            hill[0] = t[0];
                            then.run();
                            return;
                        }
                    double[] best = null;
                    for (double[] t : tries)
                        if (t[2] <= mayBeThin(n[0])
                                && t[1] <= mayBeHollow(n[0])
                                && (best == null || t[1] < best[1])) best = t;
                    if (best != null) {
                        TitanEngine.log(
                                String.format(
                                        "bury %s: there is a hollow under %.0f of %d places"
                                                + " (%.0f%%), it may open into that",
                                        s.name, best[1], n[0], 100 * best[1] / n[0]));
                        hill[0] = best[0];
                        then.run();
                        return;
                    }
                    double needs = (46 - maxHill) * s.scale + groundLeft;
                    double[] t = tries.get(0);
                    for (double[] o : tries) if (o[1] < t[1]) t = o;
                    if (n[1] >= needs) {
                        no.accept(
                                t[2] > mayBeThin(n[0])
                                        ? String.format(
                                                "under %.0f%% of it there would be nothing left but"
                                                    + " the void. Choose a place further from the"
                                                    + " edge",
                                                100 * t[2] / n[0])
                                        : String.format(
                                                "there are caves under %.0f%% of it close to the"
                                                        + " hole it leaves, %.0f%% is the most",
                                                100 * t[1] / n[0],
                                                100.0 * mayBeHollow(n[0]) / n[0]));
                        return;
                    }
                    double fits = Math.floor((n[1] - groundLeft) / (46 - maxHill) * 10) / 10;
                    no.accept(
                            String.format(
                                    "the ground is only %d blocks thick at its thinnest and it"
                                            + " needs about %.0f, or it would dig through. %s",
                                    n[1],
                                    needs,
                                    fits >= TitanSpawner.MIN_SCALE && fits < s.scale
                                            ? String.format("Scale %.1f may fit", fits)
                                            : "Choose thicker ground"));
                });
    }

    @Nullable
    private static String even(SleeperRecord s, int[] raw, int up, int[] middle) {
        List<Integer> mid = new ArrayList<>();
        for (int z = 0; z < s.nz; z++)
            for (int x = 0; x < s.nx; x++) {
                int h = raw[z * s.nx + x], mx = x + s.x0, mz = z + s.z0;
                if (h == Integer.MIN_VALUE)
                    return "no ground within "
                            + up
                            + " blocks of that height at "
                            + s.wx(mx, mz)
                            + " "
                            + s.wz(mx, mz);
                if (Math.abs(mx) <= 20 * s.scale && mz >= -18 * s.scale && mz <= 34 * s.scale)
                    mid.add(h);
            }
        Collections.sort(mid);
        int uneven = mid.get((int) (mid.size() * 0.95)) - mid.get((int) (mid.size() * 0.05));
        middle[0] = mid.get(mid.size() / 2);
        return uneven > maxUneven * s.scale
                ? String.format(
                        "the ground rises and falls %d blocks here, %.0f is the most",
                        uneven, maxUneven * s.scale)
                : null;
    }

    private static void settleIn(
            World w,
            SleeperRecord s,
            TitanRiseSequence k,
            double hill,
            int[] raw,
            int middle,
            int gen,
            long t0,
            Consumer<String> say) {
        s.hill = hill;
        s.oy = middle - k.level;
        s.base = new int[raw.length];
        for (int i = 0; i < raw.length; i++) s.base[i] = raw[i] - s.oy;
        String no = forbidden(w, s);
        if (no != null) {
            say.accept("refused: " + no);
            return;
        }
        StringBuilder note = new StringBuilder();
        CompletableFuture.supplyAsync(() -> hill(s, k, note))
                .whenCompleteAsync(
                        SafeExecutor.done((put, err) -> {
                            if (err != null) {
                                say.accept("failed: " + err);
                                return;
                            }
                            if (gen != generation) return;
                            Eye eye = new Eye(w);
                            for (int[] c : put)
                                if (eye.full(c[0], c[1], c[2])) {
                                    say.accept(
                                            "refused: there is a container with items at "
                                                    + c[0]
                                                    + " "
                                                    + c[1]
                                                    + " "
                                                    + c[2]);
                                    return;
                                }
                            int[] n = {0};
                            for (int from = 0; from < put.size(); from += 100) {
                                List<int[]> some =
                                        put.subList(from, Math.min(put.size(), from + 100));
                                TitanEngine.later(
                                        w,
                                        cost(some.size(), blocksPerTick),
                                        () -> {
                                            for (int[] c : some)
                                                if (BlockReleaseQueue.set(
                                                        w,
                                                        c[0],
                                                        c[1],
                                                        c[2],
                                                        -1,
                                                        c[3],
                                                        c[4],
                                                        c[5],
                                                        BlockReleaseQueue.SILENT | 8)) n[0]++;
                                        });
                            }
                            TitanEngine.later(
                                    w,
                                    1,
                                    () -> {
                                        Nest nest = nests.computeIfAbsent(w, q -> new Nest());
                                        nest.all.add(s);
                                        save(w, nest);
                                        say.accept(
                                                String.format(
                                                        "asleep under a hill at %d %d %d (%s, %d"
                                                            + " blocks tall when it stands), %d of"
                                                            + " %d blocks placed, %.1f s%s. Wake it"
                                                            + " with /titan wake %s, or stand on"
                                                            + " it, mine it or hit it",
                                                        s.ox,
                                                        s.oy + k.crest,
                                                        s.oz,
                                                        s.cls,
                                                        k.g.height,
                                                        n[0],
                                                        put.size(),
                                                        (System.nanoTime() - t0) / 1e9,
                                                        note,
                                                        s.name));
                                    });
                        }),
                        w);
    }

    private static List<int[]> hill(SleeperRecord s, TitanRiseSequence k, StringBuilder note) {
        Map<Long, int[]> own = TitanSpawner.build(k.g, note).get(0).cells;
        Set<Long> in = new HashSet<>(own.keySet());
        if (k.g.room != null) in.addAll(k.g.room.air);
        HillFormation h = new HillFormation(k, s.x0, s.z0, s.nx, s.nz, s.base, in);
        s.top = h.top;
        Map<String, Integer> ids = new HashMap<>();
        Set<String> missing = new HashSet<>();
        int rock = -1;
        for (String n : k.g.skin.core.names) {
            rock = TitanSpawner.blockId(n, ids, missing);
            if (rock > 0) break;
        }
        List<int[]> put = new ArrayList<>();
        for (Map.Entry<Long, int[]> e : own.entrySet()) {
            int x = TitanShape.kx(e.getKey()),
                    y = TitanShape.ky(e.getKey()),
                    z = TitanShape.kz(e.getKey()),
                    c = s.col(x, z);
            if (c < 0 || y < s.base[c]) continue;
            int[] v = e.getValue();
            put.add(
                    new int[] {
                        s.wx(x, z),
                        s.oy + y,
                        s.wz(x, z),
                        v[0],
                        SleeperRecord.turn(v[1], s.quarter),
                        SleeperRecord.turnFiller(v[2], s.quarter)
                    });
        }
        for (Map<Long, String> m : List.of(h.fill, h.cover))
            for (Map.Entry<Long, String> e : m.entrySet()) {
                int id = TitanSpawner.blockId(e.getValue(), ids, missing),
                        x = TitanShape.kx(e.getKey()),
                        z = TitanShape.kz(e.getKey());
                if (id <= 0) {
                    if (m == h.cover) continue;
                    id = rock;
                }
                put.add(
                        new int[] {
                            s.wx(x, z), s.oy + TitanShape.ky(e.getKey()), s.wz(x, z), id, 0, 0
                        });
            }
        put.sort((p, q) -> p[1] - q[1]);
        return put;
    }

    public static int wakeAllVoid(World w, String why) {
        Nest n = nests.get(w);
        if (n == null) return 0;
        int wokeCount = 0;
        for (SleeperRecord s : n.all) {
            if (s.skin == null || !s.skin.endsWith("_void") || s.busy) continue;
            s.retry = 0;
            s.woke = null;
            wake(w, s, why, m -> TitanEngine.log("HOLLOWS wake " + s.name + ": " + m));
            wokeCount++;
        }
        return wokeCount;
    }

    public static void wakeCmd(World w, String name, Consumer<String> reply) {
        Nest n = nests.get(w);
        if (n != null)
            for (SleeperRecord s : n.all)
                if (s.name.equalsIgnoreCase(name)) {
                    if (s.busy) {
                        reply.accept(s.name + " is already waking up");
                        return;
                    }
                    s.retry = 0;
                    s.woke = null;
                    wake(w, s, "/titan wake", reply);
                    return;
                }
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null
                    && p.walker != null
                    && p.walker.sleeping()
                    && (p.name.equalsIgnoreCase(name)
                            || p.name.toLowerCase(java.util.Locale.ROOT)
                                    .startsWith(name.toLowerCase(java.util.Locale.ROOT) + "."))) {
                TitanCombatController.of(w, p).wakes(null, "/titan wake");
                reply.accept(p.name + " wakes");
                return;
            }
        reply.accept("nothing called " + name + " sleeps in this world; /titan info lists them");
    }

    private static void wake(World w, SleeperRecord s, String why, Consumer<String> reply) {
        if (s.busy || clock < s.retry) return;
        TitanSpecies kind = TitanSpecies.of(s.type);
        int needed = kind != null ? kind.estimatedGridCount(s.lost) : 14;
        Vector3d pos = new Vector3d(s.ox, s.oy, s.oz);
        ChunkGridBudget.Reservation res =
                ChunkGridBudget.tryReserveTitan(w, pos, 32.0 * s.scale, needed, s.name);
        if (res == null) {
            ChunkGridBudget.Snapshot snap = ChunkGridBudget.snapshotAt(w, pos, 32.0 * s.scale);
            if (snap.nonDebrisTotal() + needed <= ChunkGridBudget.SAFE_TOTAL_CAP) {
                ChunkGridBudget.requestFlushForWake(w, pos, needed);
                s.retry = clock + 45;
                TitanEngine.log(
                        "wake "
                                + s.name
                                + " deferred 1.5s for pre-wake debris flush ("
                                + ChunkGridBudget.format(w)
                                + ")");
                return;
            }
            if (ActiveTitanStore.tryEvictFor(w, pos, needed, false)) {
                s.retry = clock + 90;
                TitanEngine.log(
                        "wake "
                                + s.name
                                + " deferred 3s while idle Titan parks ("
                                + ChunkGridBudget.format(w)
                                + ")");
                return;
            }
            s.retry = clock + 150;
            String msg =
                    s.name
                            + " stays asleep (32-grid budget full: "
                            + ChunkGridBudget.format(w)
                            + ", needs "
                            + needed
                            + ")";
            TitanEngine.log("wake " + msg);
            reply.accept(msg);
            return;
        }
        s.busy = true;
        s.hits = 0;
        s.stirs = false;
        if (kind != null && kind.wakes() == null) {
            TitanEngine.log("wake " + s.name + " (natural " + kind.id() + "): " + why);
            NaturalWake.erupt(
                    w,
                    s,
                    why,
                    m -> {
                        ChunkGridBudget.releaseReservation(res);
                        reply.accept(m);
                    });
            return;
        }
        WakeSequenceRunner r =
                new WakeSequenceRunner(
                        w,
                        s,
                        m -> {
                            ChunkGridBudget.releaseReservation(res);
                            reply.accept(m);
                        });
        runs.add(r);
        TitanEngine.log("wake " + s.name + ": " + why);
        r.begin();
    }

    public static void touched(
            Store<EntityStore> es, SleeperRecord s, boolean mined, Ref<EntityStore> by) {
        if (s.busy || !by.isValid() || TitanCombatController.creative(es, by)) return;
        World w = es.getExternalData().getWorld();
        PlayerRef who = es.getComponent(by, PlayerRef.getComponentType());
        SafeExecutor.on(
                w,
                () -> {
                    if (!s.busy) s.woke = who;
                    wake(w, s, mined ? "mined" : "hit", m -> {});
                });
    }

    public static void touched(
            Store<EntityStore> es, int x, int y, int z, boolean mined, Ref<EntityStore> by) {
        World w = es.getExternalData().getWorld();
        Nest n = nests.get(w);
        if (n == null || n.all.isEmpty() || !by.isValid() || TitanCombatController.creative(es, by))
            return;
        PlayerRef who = es.getComponent(by, PlayerRef.getComponentType());
        for (SleeperRecord s : n.all) {
            if (s.busy) continue;
            if (s.natural || s.base == null || s.top == null) {
                if (Math.hypot(x - s.ox, z - s.oz) > 18 * s.scale
                        || Math.abs(y - s.oy) > 24 * s.scale) continue;
            } else {
                int c = s.col(s.mx(x, z), s.mz(x, z));
                if (c < 0
                        || s.top[c] <= s.base[c]
                        || y < s.oy + s.base[c] - 2
                        || y > s.oy + s.top[c] + 24) continue;
            }
            if (!mined) {
                if (clock - s.lastHit < 8) continue;
                s.lastHit = clock;
                if (++s.hits < hitsToWake) continue;
            }
            SafeExecutor.on(
                    w,
                    () -> {
                        if (!s.busy) s.woke = who;
                        wake(w, s, mined ? "mined" : "hit", m -> {});
                    });
        }
    }

    private static void stoodOn(World w, Store<EntityStore> es, Nest n, double seconds) {
        for (PlayerRef r : w.getPlayerRefs()) {
            Ref<EntityStore> at = r.getReference();
            if (r.getTransform() == null
                    || at == null
                    || !at.isValid()
                    || at.getStore() != es
                    || TitanCombatController.creative(es, at)
                    || es.getArchetype(at)
                            .contains(
                                    com.hypixel.hytale.server.core.modules.entity.damage
                                            .DeathComponent.getComponentType())) continue;
            Vector3d p = r.getTransform().getPosition();
            int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
            for (SleeperRecord s : n.all) {
                TitanSpecies sk = TitanSpecies.of(s.type);
                if (sk != null && PlayerClaimTracker.ban(w, sk, s.scale).far(s.ox, s.oz) < 0)
                    continue;
                boolean on;
                if (s.natural || s.base == null || s.top == null) {
                    on =
                            !s.busy
                                    && Math.hypot(p.x - s.ox, p.z - s.oz) <= 16 * s.scale
                                    && Math.abs(p.y - s.oy) <= 18 * s.scale
                                    && TitanEngine.isSolid(
                                            TitanEngine.worldBlock(
                                                    w, x, (int) Math.floor(p.y - 0.2), z));
                } else {
                    int c = s.col(s.mx(x, z), s.mz(x, z));
                    on =
                            !s.busy
                                    && c >= 0
                                    && s.top[c] - s.base[c] >= 4 * s.scale
                                    && p.y > s.oy + s.top[c] - 2
                                    && p.y < s.oy + s.top[c] + 24
                                    && TitanEngine.isSolid(
                                            TitanEngine.worldBlock(
                                                    w, x, (int) Math.floor(p.y - 0.2), z));
                }
                double t = on ? s.stood.getOrDefault(r, 0.0) + seconds : 0;
                if (t >= standSeconds) {
                    t = 0;
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (!s.busy) s.woke = r;
                                wake(w, s, "a player stood on it", m -> {});
                            });
                }
                s.stood.put(r, t);
            }
        }
    }

    private static void nears(World w, Store<EntityStore> es, Nest n) {
        if (nearOn == 0) return;
        for (SleeperRecord s : n.all) {
            if (s.busy || clock < s.retry) continue;
            TitanSpecies sk = TitanSpecies.of(s.type);
            if (sk == null) continue;
            if (PlayerClaimTracker.ban(w, sk, s.scale).far(s.ox, s.oz) < 0) continue;
            boolean nat = s.natural || s.base == null || s.top == null;
            if (s.edge == null) {
                List<double[]> l = new ArrayList<>();
                if (nat) {
                    double rad = 14 * s.scale;
                    for (int i = 0; i < 16; i++) {
                        double a = i * Math.PI / 8.0;
                        l.add(
                                new double[] {
                                    s.ox + 0.5 + Math.cos(a) * rad, s.oz + 0.5 + Math.sin(a) * rad
                                });
                    }
                } else {
                    for (int z = 0; z < s.nz; z++)
                        for (int x = 0; x < s.nx; x++) {
                            int c = z * s.nx + x;
                            if (s.top[c] <= s.base[c] || (x + z) % 3 != 0) continue;
                            boolean rim =
                                    x == 0
                                            || z == 0
                                            || x == s.nx - 1
                                            || z == s.nz - 1
                                            || s.top[c - 1] <= s.base[c - 1]
                                            || s.top[c + 1] <= s.base[c + 1]
                                            || s.top[c - s.nx] <= s.base[c - s.nx]
                                            || s.top[c + s.nx] <= s.base[c + s.nx];
                            if (rim)
                                l.add(
                                        new double[] {
                                            s.wx(x + s.x0, z + s.z0) + 0.5,
                                            s.wz(x + s.x0, z + s.z0) + 0.5
                                        });
                        }
                }
                s.edge = l.toArray(new double[0][]);
                TitanMind.Temper t = new TitanMind(s.scale, s.seed).temper;
                s.light =
                        KinematicRig.lerp(
                                1 - nearVary,
                                1 + nearVary,
                                KinematicRig.clamp(0.5 + 0.6 * (t.restless() - t.patient()), 0, 1));
            }
            double[] far = near.getOrDefault(s.cls == null ? "titan" : s.cls, near.get("titan"));
            double best = 1e9;
            PlayerRef who = null;
            boolean loud = TitanCombatController.near(w, s.ox, s.oz, far[0] + 40 * s.scale);
            for (PlayerRef r : w.getPlayerRefs()) {
                Ref<EntityStore> at = r.getReference();
                if (r.getTransform() == null || at == null || !at.isValid() || at.getStore() != es)
                    continue;
                Vector3d p = r.getTransform().getPosition();
                if (Math.hypot(p.x - s.ox, p.z - s.oz)
                        > far[0] * nearRuns * (1 + nearVary) + 110 * s.scale) continue;
                if (TitanCombatController.creative(es, at)
                        || es.getArchetype(at)
                                .contains(
                                        com.hypixel.hytale.server.core.modules.entity.damage
                                                .DeathComponent.getComponentType())) continue;
                double d, up;
                if (nat) {
                    double horiz = Math.hypot(p.x - (s.ox + 0.5), p.z - (s.oz + 0.5));
                    d = Math.max(0, horiz - 14 * s.scale);
                    up = p.y - s.oy;
                } else {
                    int a = (int) Math.floor(p.x),
                            b = (int) Math.floor(p.z),
                            c = s.col(s.mx(a, b), s.mz(a, b));
                    d = c >= 0 && s.top[c] > s.base[c] ? 0 : 1e9;
                    for (double[] e : s.edge) d = Math.min(d, Math.hypot(e[0] - p.x, e[1] - p.z));
                    up = c >= 0 ? p.y - s.oy - s.top[c] : p.y - s.oy - s.base[0];
                }
                d = Math.hypot(d, Math.max(0, up > 0 ? up - 6 * s.scale : -up - 30 * s.scale));
                d /=
                        s.light
                                * (TitanCombatController.sneaks(es, at) && !loud
                                        ? nearSneaks
                                        : loud
                                                        || TitanCombatController.runs(es, at)
                                                        || GrappleRigController.hooked(r.getUuid())
                                                ? nearRuns
                                                : 1);
                if (d < best) {
                    best = d;
                    who = r;
                }
            }
            if (who == null || best > far[0]) {
                if (s.stirs && best > far[0] * 1.1) {
                    s.stirs = false;
                    TitanEngine.log("sleep " + s.name + ": settles again, nobody near");
                }
                continue;
            }
            String lines =
                    String.format(
                            "stirs at %.0f, breaks out at %.0f blocks, sleeps x%.2f",
                            far[0] * s.light, far[1] * s.light, s.light);
            if (best <= far[1]) {
                PlayerRef by = who;
                SafeExecutor.on(
                        w,
                        () -> {
                            if (!s.busy) s.woke = by;
                            wake(w, s, by.getUsername() + " came near (" + lines + ")", m -> {});
                        });
                continue;
            }
            if (nat) continue;
            double more = 1 - (best - far[1]) / Math.max(1, far[0] - far[1]);
            s.more = more;
            if (!s.stirs) {
                s.stirs = true;
                TitanEngine.log(
                        "sleep "
                                + s.name
                                + ": stirs, "
                                + who.getUsername()
                                + " is near ("
                                + lines
                                + ")");
            }
        }
    }

    public record Nearby(@Nullable PlayerRef who, double far, double stirs, double wakes) {}

    public static Nearby nearest(
            World w, Store<EntityStore> es, TitanBody k, String cls, TitanMind.Temper t) {
        double
                light =
                        KinematicRig.lerp(
                                1 - nearVary,
                                1 + nearVary,
                                KinematicRig.clamp(0.5 + 0.6 * (t.restless() - t.patient()), 0, 1)),
                best = 1e9;
        double[] far = near.getOrDefault(cls == null ? "titan" : cls, near.get("titan"));
        PlayerRef who = null;
        if (nearOn != 0)
            for (PlayerRef r : w.getPlayerRefs()) {
                Ref<EntityStore> at = r.getReference();
                if (r.getTransform() == null || at == null || !at.isValid() || at.getStore() != es)
                    continue;
                Vector3d p = r.getTransform().getPosition();
                if (TitanCombatController.creative(es, at)
                        || es.getArchetype(at)
                                .contains(
                                        com.hypixel.hytale.server.core.modules.entity.damage
                                                .DeathComponent.getComponentType())) continue;
                double d =
                        Math.hypot(
                                        Math.max(0, k.off(p) - 9 * k.scale),
                                        Math.max(0, Math.abs(p.y - k.middle().y) - 30 * k.scale))
                                / (light
                                        * (TitanCombatController.sneaks(es, at)
                                                ? nearSneaks
                                                : TitanCombatController.runs(es, at)
                                                                || GrappleRigController.hooked(
                                                                        r.getUuid())
                                                        ? nearRuns
                                                        : 1));
                if (d < best) {
                    best = d;
                    who = r;
                }
            }
        return new Nearby(who, best, far[0], far[1]);
    }

    public static double stirsAt(String cls) {
        return near.getOrDefault(cls == null ? "titan" : cls, near.get("titan"))[0]
                * (1 + nearVary);
    }

    private static double nearOn = 1, nearSneaks = 0.5, nearRuns = 1.5, nearVary = 0.3;
    private static final Map<String, double[]> near =
            new HashMap<>(
                    Map.of(
                            "elite",
                            new double[] {18, 10},
                            "brute",
                            new double[] {28, 16},
                            "titan",
                            new double[] {45, 25},
                            "colossus",
                            new double[] {70, 40},
                            "primordial",
                            new double[] {110, 60}));

    public static boolean busy(World w) {
        Nest n = nests.get(w);
        if (n == null || !n.known || !n.all.isEmpty()) return true;
        for (WakeSequenceRunner r : runs) if (r.w == w) return true;
        for (RestingBedController b : RestingBedController.runs) if (b.w == w) return true;
        for (Sent s : sent.values()) if (s.w == w) return true;
        return false;
    }

    public static void tick(World w, Store<EntityStore> es, float dt) {
        if (!nests.containsKey(w)) nests.keySet().removeIf(q -> !q.isAlive());
        Nest n = nests.computeIfAbsent(w, q -> new Nest());
        n.beat++;
        n.ticks = Math.max(n.ticks + 1, clock - 30);
        clock = Math.max(clock, n.ticks);
        tell(w);
        if (!n.loaded) {
            n.loaded = true;
            SafeExecutor.on(
                    w,
                    () -> {
                        read(w, n);
                        n.known = true;
                    });
        }
        if (!n.all.isEmpty() && n.beat % 10 == 0) {
            stoodOn(w, es, n, 10 * dt);
            nears(w, es, n);
        }
        for (WakeSequenceRunner r : runs) if (r.w == w) SafeExecutor.on(w, r::work);
        for (SleeperRecord s : n.all)
            if (s.heave != null) s.heave.tick(es, dt, s.busy ? 1 : s.stirs ? s.more : -1);
        for (RestingBedController b : RestingBedController.runs)
            if (b.w == w) SafeExecutor.on(w, b::work);
    }

    public static boolean inBody(World w, int x, int y, int z) {
        for (WakeSequenceRunner r : runs) if (r.w == w && r.covers(x, y, z)) return true;
        return false;
    }

    public static void stopAll() {
        generation++;
        for (WakeSequenceRunner r : runs) r.s.busy = false;
        for (Nest n : nests.values())
            for (SleeperRecord s : n.all) {
                s.heave = null;
                s.stirs = false;
            }
        runs.clear();
        RestingBedController.runs.clear();
    }

    public static void info(Consumer<String> reply) {
        for (Map.Entry<World, Nest> e : nests.entrySet())
            for (SleeperRecord s : e.getValue().all) {
                String m =
                        String.format(
                                "%s: %s, %s scale %.2f seed %d in %s at %d %d %d",
                                s.name,
                                s.busy ? "about to wake" : "asleep",
                                s.skin,
                                s.scale,
                                s.seed,
                                e.getKey().getName(),
                                s.ox,
                                s.oy,
                                s.oz);
                TitanEngine.log("info " + m);
                reply.accept(m);
            }
    }

    private static void missing(String what) {
        if (unknown.add(what)) TitanEngine.log("wake.json: no " + what + ", left out");
    }

    @Nullable
    private static String under(World w, Vector3d at) {
        int x = (int) Math.floor(at.x), y = (int) Math.floor(at.y + 1), z = (int) Math.floor(at.z);
        for (int i = 0; i < 8; i++) {
            int id = TitanEngine.worldBlock(w, x, y - i, z);
            if (id > 0 && TitanEngine.isSolid(id)) return TitanEngine.blockName(id);
        }
        return null;
    }

    private static final class Sent {
        World w;
        Vector3d at;
        long from;
        final Map<String, float[]> what = new java.util.TreeMap<>();
        final Map<String, Double> who = new java.util.TreeMap<>();
    }

    private static final Map<String, Sent> sent = new java.util.LinkedHashMap<>();

    private static Sent note(World w, String kind, Vector3d at) {
        return sent.computeIfAbsent(
                w.getName() + "/" + kind,
                k -> {
                    Sent s = new Sent();
                    s.w = w;
                    s.at = new Vector3d(at);
                    s.from = clock;
                    return s;
                });
    }

    private static void tell(World w) {
        sent.entrySet()
                .removeIf(e -> {
                    Sent s = e.getValue();
                    if (s.w != w || clock - s.from < 30) return false;
                    StringBuilder l =
                            new StringBuilder(
                                    "DUST "
                                            + e.getKey().substring(e.getKey().lastIndexOf('/') + 1)
                                            + " at "
                                            + TitanEngine.formatVector(s.at)
                                            + ": ");
                    if (s.who.isEmpty()) l.append("nobody near enough");
                    else {
                        s.what.forEach((n, c) ->
                                l.append(
                                        String.format(
                                                "%.0f x %s (size %.1f-%.1f), ",
                                                c[0], n, c[1], c[2])));
                        l.append("sent to");
                        s.who.forEach((n, d) -> l.append(String.format(" %s (%.0f blocks)", n, d)));
                    }
                    TitanEngine.log(l.toString());
                    return true;
                });
    }

    private static final java.util.regex.Pattern GREY =
            java.util.regex.Pattern.compile(
                    "^Block_(?:(Break|Land|Land_Hard|Hit)_(Dirt|Dust|Stone|Clay|Grass_Earth|Sand)|Land_Sand_Hard)$");
    private static final java.util.Set<String> AMBIENT_DUST =
            java.util.Set.of(
                    "stir", "bulge", "trickle", "step", "sprint", "thud", "burst", "slam", "crash",
                    "push", "shake", "roar", "clods", "heave", "erupt", "hops", "puffs", "wave",
                    "shed", "pebbles", "claw", "tremble", "crack");

    public static void dust(Store<EntityStore> es, String kind, Vector3d at, double size) {
        dust(es, kind, at, size, null);
    }

    public static void dust(
            Store<EntityStore> es, String kind, Vector3d at, double size, @Nullable String of) {
        dust(es, kind, at, size, of, 0);
    }

    private static void dust(
            Store<EntityStore> es,
            String kind,
            Vector3d at,
            double size,
            @Nullable String of,
            double from) {
        if (AMBIENT_DUST.contains(kind)) return;
        List<Puff> all = particles.get(kind);
        if (all == null) return;
        World w = es.getExternalData().getWorld();
        Sent log =
                kind.equals("claw") || kind.equals("step") || kind.equals("sprint")
                        ? null
                        : note(w, kind, at);
        List<Ref<EntityStore>> near = new ArrayList<>(), far = new ArrayList<>();
        for (PlayerRef p : w.getPlayerRefs()) {
            if (p.getTransform() == null || p.getReference() == null || !p.getReference().isValid())
                continue;
            double d = p.getTransform().getPosition().distance(at);
            if (d < from) continue;
            if (d < particleRange) near.add(p.getReference());
            if (d < bigRange) {
                far.add(p.getReference());
                if (log != null) log.who.merge(p.getUsername(), d, Math::min);
            }
        }
        if (far.isEmpty()) return;
        CameraQuakeEffects.Ground g = null;
        for (Puff q : all) {
            Puff p = q;
            Color color = null;
            if (q.name.charAt(0) == '@') {
                if (g == null)
                    g =
                            CameraQuakeEffects.ground(
                                    of != null ? of : under(es.getExternalData().getWorld(), at));
                p =
                        new Puff(
                                q.name.equals("@land")
                                        ? g.land()
                                        : q.name.equals("@dust")
                                                ? "Titan_Dust"
                                                : q.name.equals("@big")
                                                        ? "Titan_Dust_Big"
                                                        : q.name.equals("@clods")
                                                                ? g.bits()
                                                                                .matches(
                                                                                        "Block_Break_(Stone|Crystal|Dust)")
                                                                        ? "Titan_Stones"
                                                                        : "Titan_Earth"
                                                                : g.bits(),
                                q.size);
            }
            if (q.name.equals("@dust")
                    || q.name.equals("@big")
                    || q.name.equals("@clods")
                    || GREY.matcher(p.name).find()) {
                if (g == null) g = CameraQuakeEffects.ground(of != null ? of : under(w, at));
                color =
                        new Color(
                                (byte) (g.color() >> 16),
                                (byte) (g.color() >> 8),
                                (byte) g.color());
            }
            if (p.name.contains("Leaves")) color = leaf(of);
            else if (WOOD.matcher(p.name).find() || of != null && of.startsWith("Wood_"))
                color = wood(of);
            if (ParticleSystem.getAssetMap().getAsset(p.name) == null) {
                missing("particle " + p.name);
                continue;
            }
            if (ParticleSystem.getAssetMap().getAsset("Titan_Far_" + p.name) != null)
                p = new Puff("Titan_Far_" + p.name, p.size);
            List<Ref<EntityStore>> to = p.name.equals("Titan_Dust_Big") ? far : near;
            if (to.isEmpty()) continue;
            if (log != null) {
                float z = (float) (p.size * size);
                float[] c = log.what.computeIfAbsent(p.name, k -> new float[] {0, z, z});
                c[0]++;
                c[1] = Math.min(c[1], z);
                c[2] = Math.max(c[2], z);
            }
            ParticleUtil.spawnParticleEffect(
                    p.name,
                    at,
                    (float) (TitanEngine.rng.nextDouble() * Math.PI * 2),
                    0f,
                    0f,
                    (float) (p.size * size),
                    color,
                    to,
                    es);
        }
    }

    private static final java.util.regex.Pattern WOOD =
            java.util.regex.Pattern.compile("^Block_(?:Break|Land|Land_Hard|Hit)_Wood$");

    private static Color wood(@Nullable String block) {
        BlockType t =
                block != null && block.startsWith("Wood_")
                        ? BlockType.getAssetMap().getAsset(block)
                        : null;
        Color c =
                t == null
                        ? null
                        : t.getParticleColor() != null
                                ? t.getParticleColor()
                                : t.getTextureComputedColor();
        int r = 0x7d, g = 0x5c, b = 0x3a;
        return c == null
                ? new Color((byte) r, (byte) g, (byte) b)
                : new Color(
                        (byte) (((c.red & 255) + 2 * r) / 3),
                        (byte) (((c.green & 255) + 2 * g) / 3),
                        (byte) (((c.blue & 255) + 2 * b) / 3));
    }

    private static Color leaf(@Nullable String block) {
        BlockType t =
                block != null && (block.contains("Leaves") || block.contains("Seaweed"))
                        ? BlockType.getAssetMap().getAsset(block)
                        : null;
        Color c =
                t == null
                        ? null
                        : t.getParticleColor() != null
                                ? t.getParticleColor()
                                : t.getTextureComputedColor();
        return c != null ? c : new Color((byte) 0x5c, (byte) 0x97, (byte) 0x24);
    }

    public static void sea(World w, String kind, Vector3d at, double size, double bottom) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        String of = null;
        if (java.util.Set.of(
                        "silt", "murk", "peel", "cloud", "pour", "dig", "stab", "touch", "draft")
                .contains(kind)) {
            double f =
                    OceanWaterAdapter.floor(
                            w,
                            (int) Math.floor(at.x),
                            (int) Math.floor(at.z),
                            (int) Math.floor(bottom) + 2);
            of = Double.isNaN(f) ? null : OceanWaterAdapter.ground(w, at.x, at.z, f);
        }
        if (kind.equals("drain")) of = "Plant_Seaweed_Wet_Stack";
        if (sounds.containsKey(kind))
            sound(es, kind, at, kind.equals("birds") ? 1 : 0.6 / Math.sqrt(Math.max(0.5, size)));
        dust(es, kind, at, size, of);
    }

    public static void crack(Store<EntityStore> es, Vector3d at) {
        sound(es, "slice", at, 1.15);
    }

    public static void hear(Store<EntityStore> es, String kind, Vector3d at, double pitch) {
        sound(es, kind, at, pitch);
    }

    private static void sound(Store<EntityStore> es, String kind, Vector3d at, double pitch) {
        String snd = sounds.get(kind);
        int i = snd == null ? -1 : SoundEvent.getAssetMap().getIndexOrDefault(snd, -1);
        if (i < 0) missing("sound " + snd);
        else
            SoundUtil.playSoundEvent3d(
                    i,
                    SoundCategory.SFX,
                    at.x,
                    at.y,
                    at.z,
                    1f,
                    (float) (pitch * (0.93 + 0.14 * TitanEngine.rng.nextDouble())),
                    es);
    }

    public static void tear(Store<EntityStore> es, Vector3d at, double size, int n) {
        sound(es, "tear", at, n == 0 ? 0.6 : 0.75);
        for (int i = 0; i < 2; i++)
            chips(
                    es,
                    "tear",
                    new Vector3d(at)
                            .add(
                                    (TitanEngine.rng.nextDouble() - 0.5) * 3 * size,
                                    0,
                                    (TitanEngine.rng.nextDouble() - 0.5) * 3 * size),
                    size,
                    null,
                    n == 0 ? i : 9);
    }

    private static int side;

    public static void chips(
            Store<EntityStore> es,
            String kind,
            Vector3d at,
            double size,
            @Nullable String of,
            int burst) {
        double near = closeUp.getOrDefault("within", 12d),
                most = closeUp.getOrDefault("size", 0.5),
                aside = closeUp.getOrDefault("aside", 1.3);
        if (burst == 0 || burst == 1)
            for (PlayerRef p : es.getExternalData().getWorld().getPlayerRefs()) {
                if (p.getTransform() == null
                        || p.getReference() == null
                        || !p.getReference().isValid()) continue;
                Vector3d to = new Vector3d(at).sub(p.getTransform().getPosition()).sub(0, 1.6, 0);
                if (to.length() > near) continue;
                Vector3d off = new Vector3d(to.z, 0, -to.x);
                if (off.lengthSquared() < 1e-4) off.set(1, 0, 0);
                off.normalize(burst == 0 ? aside : -aside).add(0, -0.4, 0);
                String name =
                        small(
                                CameraQuakeEffects.ground(
                                                of != null
                                                        ? of
                                                        : under(
                                                                es.getExternalData().getWorld(),
                                                                at))
                                        .bits());
                if (ParticleSystem.getAssetMap().getAsset(name) == null) {
                    missing("particle " + name);
                    continue;
                }
                ParticleUtil.spawnParticleEffect(
                        name,
                        off.add(at),
                        (float) (TitanEngine.rng.nextDouble() * Math.PI * 2),
                        0f,
                        0f,
                        (float) Math.min(most, 0.4 * size),
                        name.contains("Leaves") ? leaf(of) : null,
                        List.of(p.getReference()),
                        es);
            }
        dust(es, kind, at, size, of, near);
    }

    private static String small(String bits) {
        return bits.equals("Block_Break_Clay")
                ? "Block_Hit_Dust"
                : bits.equals("Block_Break_Grass_Earth")
                        ? "Block_Hit_Dirt"
                        : bits.startsWith("Block_Break_Leaves")
                                ? "Block_Break_Leaves_Light"
                                : bits.replace("Block_Break_", "Block_Hit_");
    }

    private static final Map<String, Long> bitten = new java.util.HashMap<>();

    public static void bite(
            Store<EntityStore> es,
            String who,
            Vector3d at,
            Vector3d eye,
            String block,
            boolean broke,
            double more,
            boolean fast,
            boolean alone) {
        String kind =
                block.contains("Crystal") || block.contains("Ice") || block.startsWith("Titan_Core")
                        ? "biteCrystal"
                        : block.startsWith("Soil_") || block.startsWith("Plant_")
                                ? "biteEarth"
                                : block.startsWith("Wood_") ? "biteWood" : "biteRock";
        if (bitten.size() > 512) bitten.clear();
        long now = System.nanoTime();
        if (!alone && now - bitten.getOrDefault(who + kind, 0L) > 60e6) {
            bitten.put(who + kind, now);
            sound(es, kind, at, broke ? 0.78 : 0.88);
        }
        if (fast && now - bitten.getOrDefault(who + "fast", 0L) > 60e6) {
            bitten.put(who + "fast", now);
            sound(es, "biteFast", at, 1.3);
        }
        Vector3d back = new Vector3d(eye).sub(at);
        double far = back.length(), big = (broke ? 1.4 : 1) * (0.75 + 0.25 * more);
        if (far > 1e-3) back.div(far);
        else back.set(0, 1, 0);
        for (int i = 0; i < (broke || fast ? 3 : 2); i++)
            chips(
                    es,
                    "bite",
                    new Vector3d(at).fma(Math.min(0.6 + 0.6 * i, Math.max(0.6, far - 1.5)), back),
                    big * (1 - 0.25 * i),
                    block,
                    i == 0 ? alone ? 9 : side++ & 1 : 9);
    }

    public static void effect(
            Store<EntityStore> es,
            String kind,
            Vector3d at,
            double power,
            double scale,
            String who,
            String cls,
            double share,
            @Nullable TitanPart body) {
        effect(
                es,
                kind,
                at,
                power,
                scale,
                who,
                cls,
                share,
                body,
                0,
                new double[] {6 * scale, 6 * scale, -6 * scale});
    }

    public static void effect(
            Store<EntityStore> es,
            String kind,
            Vector3d at,
            double power,
            double scale,
            String who,
            String cls,
            double share,
            @Nullable TitanPart body,
            double yaw,
            double[] sole) {
        try {
            String snd = sounds.get(kind);
            if (snd != null) {
                int i = SoundEvent.getAssetMap().getIndexOrDefault(snd, -1);
                if (i < 0) missing("sound " + snd);
                else if (kind.equals("step") || kind.equals("sprint"))
                    SoundUtil.playSoundEvent3d(
                            i,
                            SoundCategory.SFX,
                            at.x,
                            at.y,
                            at.z,
                            (float) KinematicRig.clamp(0.6 * Math.sqrt(scale), 0.2, 1),
                            (float) KinematicRig.clamp(1 / Math.sqrt(scale), 0.6, 1.3),
                            es);
                else SoundUtil.playSoundEvent3d(i, SoundCategory.SFX, at.x, at.y, at.z, es);
            }
            CameraQuakeEffects.thump(es, who, cls, kind, at, share, body);
        } catch (RuntimeException e) {
            missing("working effect '" + kind + "' (" + e + ")");
        }
    }

    private SleepingTitanManager() {}
}
