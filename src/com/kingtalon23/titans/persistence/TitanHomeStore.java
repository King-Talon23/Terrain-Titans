package com.kingtalon23.titans.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.block.BlockModule.BlockStateInfo;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGrid;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleeperRecord;
import com.kingtalon23.titans.world.BaseProtectionRules;
import com.kingtalon23.titans.world.BlockMarkSet;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.bson.BsonDocument;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

public final class TitanHomeStore {
    public static final int ROOM = 24;

    public static final class Cell {
        int x, y, z;
        public String b = "";
        int r, f;
        @Nullable public String e;

        Cell() {}

        Cell(long k) {
            x = TitanShape.kx(k);
            y = TitanShape.ky(k);
            z = TitanShape.kz(k);
        }

        long key() {
            return TitanShape.key(x, y, z);
        }
    }

    static final class Home {
        String name, type, skin;
        long seed;
        double scale;
        long saved;
        Map<String, List<Cell>> parts = new TreeMap<>();
        transient Map<String, Set<Long>> touched;
        transient Set<Long> scanned;
        transient Set<String> filling;
        transient long soon = -1, beat;
        transient String last;
    }

    private static final Map<Object, Map<String, Home>> homes = new ConcurrentHashMap<>();

    private static Object k(@Nullable World w) {
        return w == null ? TitanHomeStore.class : w;
    }

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final JsonWriterSettings EXACT =
            JsonWriterSettings.builder().outputMode(JsonMode.EXTENDED).build();
    private static long clock;
    private static final Set<String> lives = ConcurrentHashMap.newKeySet();

    public static boolean lives(String titan) {
        return lives.contains(titan);
    }

    static java.util.function.Function<World, Path> where = w -> w.getSavePath();
    public static java.util.function.ToIntFunction<String> ids =
            n -> BlockType.getAssetMap().getIndex(n);

    private static Path dir(World w) {
        return where.apply(w).resolve("titans-lived");
    }

    private static Path file(World w, String name) {
        return dir(w).resolve(name.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private static String titan(TitanPart root) {
        int i = root.name.lastIndexOf('.');
        return i < 0 ? root.name : root.name.substring(0, i);
    }

    @Nullable
    private static Home read(World w, String name) {
        for (Path f :
                new Path[] {
                    file(w, name),
                    file(w, name).resolveSibling(file(w, name).getFileName() + ".old")
                })
            try {
                if (!Files.exists(f)) continue;
                Home h = GSON.fromJson(Files.readString(f), Home.class);
                if (h == null || h.parts == null) continue;
                if (!f.equals(file(w, name)))
                    TitanEngine.log(
                            "lived " + name + ": its file was damaged; the one before it is used");
                h.last = GSON.toJson(h.parts);
                return h;
            } catch (Exception e) {
                TitanEngine.log("lived " + name + ": could not read " + f + ": " + e);
            }
        return null;
    }

    private static void write(World w, Home h) {
        try {
            Path f = file(w, h.name),
                    t = f.resolveSibling(f.getFileName() + ".new"),
                    old = f.resolveSibling(f.getFileName() + ".old");
            Files.createDirectories(f.getParent());
            h.saved = System.currentTimeMillis();
            Files.writeString(t, GSON.toJson(h));
            if (Files.exists(f)) Files.copy(f, old, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
            h.last = GSON.toJson(h.parts);
        } catch (Exception e) {
            TitanEngine.log("lived " + h.name + ": could not save: " + e);
        }
    }

    private static void delete(World w, String name) {
        try {
            Path f = file(w, name);
            Files.deleteIfExists(f);
            Files.deleteIfExists(f.resolveSibling(f.getFileName() + ".old"));
        } catch (Exception e) {
            TitanEngine.log("lived " + name + ": could not delete its file: " + e);
        }
    }

    @Nullable
    private static Home home(World w, String name) {
        Map<String, Home> m = homes.computeIfAbsent(k(w), q -> new ConcurrentHashMap<>());
        Home h = m.get(name);
        if (h == null && (h = read(w, name)) != null) m.put(name, h);
        if (h != null && h.touched == null) {
            h.touched = new HashMap<>();
            h.scanned = new HashSet<>();
            for (Map.Entry<String, List<Cell>> e : h.parts.entrySet()) {
                Set<Long> s = new HashSet<>();
                for (Cell c : e.getValue()) s.add(c.key());
                h.touched.put(e.getKey(), s);
            }
        }
        return h;
    }

    @Nullable
    private static TitanShape shape(TitanPart root) {
        return root.walker == null ? null : root.walker.shape;
    }

    private static boolean carries(@Nullable TitanShape g) {
        if (g != null) for (TitanShape.Part q : g.parts) if (g.land(q)) return true;
        return false;
    }

    public static boolean carries(TitanPart root) {
        return carries(shape(TitanEngine.root(root)));
    }

    public static void touched(World w, Object grid, Vector3i at) {
        if (!(grid instanceof ChunkGrid g)) return;
        Vector3i t = new Vector3i(at);
        SafeExecutor.on(
                w,
                () -> {
                    TitanPart p = TitanEngine.findPartByGrid(g);
                    if (p == null || p.lid != null) return;
                    TitanPart root = TitanEngine.root(p);
                    if (root.walker != null)
                        root.walker.touched(
                                p.rot.transform(
                                                new Vector3d(t.x + 0.5, t.y + 0.5, t.z + 0.5)
                                                        .sub(p.pivot))
                                        .add(p.pos));
                    TitanShape s = shape(root);
                    if (!carries(s)) return;
                    int[] min = RestingBedController.min(s, p);
                    if (min == null) return;
                    String name = titan(root);
                    Map<String, Home> m =
                            homes.computeIfAbsent(k(w), q -> new ConcurrentHashMap<>());
                    Home h = home(w, name);
                    if (h == null) {
                        h = new Home();
                        h.name = name;
                        h.type = s.kind.id();
                        h.skin = s.skin.id;
                        h.seed = s.seed;
                        h.scale = s.scale;
                        h.touched = new HashMap<>();
                        h.scanned = new HashSet<>();
                        m.put(name, h);
                    }
                    h.touched
                            .computeIfAbsent(RestingBedController.part(p), q -> new HashSet<>())
                            .add(TitanShape.key(t.x + min[0], t.y + min[1], t.z + min[2]));
                    if (h.soon < 0) h.soon = clock + 20;
                });
    }

    private static boolean look(Home h, TitanPart root) {
        return look(h, root, shape(root));
    }

    private static boolean look(Home h, TitanPart root, @Nullable TitanShape s) {
        if (s == null) return false;
        Map<String, List<Cell>> now = new TreeMap<>(h.parts);
        for (TitanPart p : TitanEngine.parts) {
            if (TitanEngine.root(p) != root || !TitanEngine.whole(p)) continue;
            String pn = RestingBedController.part(p);
            Set<Long> keys = h.touched.get(pn);
            int[] min = RestingBedController.min(s, p);
            if (keys == null || min == null || h.filling != null && h.filling.contains(pn))
                continue;
            for (long k : new ArrayList<>(keys)) if (h.scanned.add(k)) more(p, min, k, keys);
            Map<Long, Cell> was = new HashMap<>();
            for (Cell c : h.parts.getOrDefault(pn, List.of())) was.put(c.key(), c);
            List<Cell> l = new ArrayList<>(keys.size());
            for (long k : keys) {
                Cell c = new Cell(k);
                int x = c.x - min[0], y = c.y - min[1], z = c.z - min[2];
                Ref<ChunkStore> sec = p.sectionAt(x, y, z);
                if (sec == null) continue;
                BlockSection bs = sec.getStore().getComponent(sec, BlockSection.getComponentType());
                if (bs == null) continue;
                int id = bs.get(x, y, z);
                if (id != 0) {
                    BlockType bt = BlockType.getAssetMap().getAsset(id);
                    if (bt == null) continue;
                    c.b = bt.getId();
                    c.r = bs.getRotationIndex(x, y, z);
                    c.f = bs.getFiller(x, y, z);
                    c.e = inside(sec, x, y, z);
                    Cell o = was.get(k);
                    if (c.e == null && o != null && o.e != null && o.b.equals(c.b)) {
                        c.e = o.e;
                        TitanEngine.log(
                                "lived "
                                        + h.name
                                        + ": "
                                        + c.b
                                        + " at "
                                        + c.x
                                        + ","
                                        + c.y
                                        + ","
                                        + c.z
                                        + " holds nothing here, but it did: what was in it stays"
                                        + " written down");
                    }
                } else h.scanned.remove(k);
                l.add(c);
            }
            l.sort((a, b) -> Long.compare(a.key(), b.key()));
            now.put(pn, l);
        }
        String json = GSON.toJson(now);
        if (json.equals(h.last)) return false;
        h.parts = now;
        return true;
    }

    private static void more(TitanPart p, int[] min, long k, Set<Long> keys) {
        int x = TitanShape.kx(k) - min[0],
                y = TitanShape.ky(k) - min[1],
                z = TitanShape.kz(k) - min[2];
        Ref<ChunkStore> sec = p.sectionAt(x, y, z);
        BlockSection bs =
                sec == null
                        ? null
                        : sec.getStore().getComponent(sec, BlockSection.getComponentType());
        if (bs == null) return;
        int id = bs.get(x, y, z);
        if (id == 0) return;
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Ref<ChunkStore> s2 = p.sectionAt(x + dx, y + dy, z + dz);
                    BlockSection b2 =
                            s2 == null
                                    ? null
                                    : s2.getStore()
                                            .getComponent(s2, BlockSection.getComponentType());
                    if (b2 != null
                            && b2.get(x + dx, y + dy, z + dz) == id
                            && (b2.getFiller(x + dx, y + dy, z + dz) != 0
                                    || bs.getFiller(x, y, z) != 0))
                        keys.add(TitanShape.key(x + dx + min[0], y + dy + min[1], z + dz + min[2]));
                }
    }

    @Nullable
    private static String inside(Ref<ChunkStore> sec, int x, int y, int z) {
        Store<ChunkStore> st = sec.getStore();
        BlockComponentSection bcs = st.getComponent(sec, BlockComponentSection.getComponentType());
        Ref<ChunkStore> ref =
                bcs == null ? null : bcs.getBlockReference(ChunkUtil.indexBlock(x, y, z));
        if (ref == null || !ref.isValid()) return null;
        try {
            Holder<ChunkStore> held = st.copySerializableEntity(ref);
            BsonDocument d = held == null ? null : ChunkStore.REGISTRY.serialize(held);
            return d == null || d.isEmpty() ? null : d.toJson(EXACT);
        } catch (RuntimeException e) {
            TitanEngine.log(
                    "lived: could not write down what is in " + x + "," + y + "," + z + ": " + e);
            return null;
        }
    }

    public static int lay(World w, SleeperRecord s, List<TitanSpawner.Built> all) {
        int[] n = {0};
        safe("Lived.lay " + s.name, () -> n[0] = laid(w, s, all));
        return n[0];
    }

    public static void safe(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable e) {
            TitanEngine.log("FAULT in " + what + ": " + e);
        }
    }

    private static int laid(World w, SleeperRecord s, List<TitanSpawner.Built> all) {
        Home h;
        synchronized (TitanHomeStore.class) {
            h = home(w, s.name);
        }
        if (h == null) return 0;
        if (!s.type.equals(h.type)
                || !s.skin.equals(h.skin)
                || s.seed != h.seed
                || Math.abs(s.scale - h.scale) > 1e-6) {
            TitanEngine.log(
                    "lived "
                            + s.name
                            + ": what is written down belongs to another body ("
                            + h.type
                            + " "
                            + h.skin
                            + " "
                            + h.seed
                            + "); it is put aside");
            homes.getOrDefault(k(w), Map.of()).remove(s.name);
            try {
                Path f = file(w, s.name);
                if (Files.exists(f))
                    Files.move(
                            f,
                            f.resolveSibling(f.getFileName() + ".other"),
                            StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                TitanEngine.log("lived " + s.name + ": " + e);
            }
            return 0;
        }
        int n = 0;
        Set<String> filling = new HashSet<>(), cannot = new java.util.TreeSet<>();
        for (TitanSpawner.Built b : all) {
            List<Cell> l = h.parts.get(b.src.name);
            if (l == null) continue;
            for (Cell c : l) {
                if (c.b.isEmpty()) {
                    b.cells.remove(c.key());
                    n++;
                    continue;
                }
                int id = ids.applyAsInt(c.b);
                if (id <= 0) {
                    cannot.add(c.b);
                    continue;
                }
                b.cells.put(c.key(), new int[] {id, c.r, c.f});
                n++;
                if (c.e != null) filling.add(b.src.name);
            }
        }
        h.filling = filling;
        if (!cannot.isEmpty())
            TitanEngine.log(
                    "lived "
                            + s.name
                            + ": these blocks are not in the game any more and are left out: "
                            + cannot);
        TitanEngine.log(
                "lived " + s.name + ": " + n + " cells players had changed are laid into its body");
        if (based(w, s.name)) lives.add(s.name);
        return n;
    }

    private static void fill(Home h, TitanPart root) {
        TitanShape s = shape(root);
        if (s == null) return;
        Set<String> here = new HashSet<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root) here.add(RestingBedController.part(p));
        if (h.filling.retainAll(here))
            TitanEngine.log(
                    "lived " + h.name + ": parts it has lost keep what was in them written down");
        for (TitanPart p : TitanEngine.parts) {
            if (TitanEngine.root(p) != root
                    || !h.filling.contains(RestingBedController.part(p))
                    || !TitanEngine.whole(p)) continue;
            int[] min = RestingBedController.min(s, p);
            List<Cell> l = h.parts.get(RestingBedController.part(p));
            h.filling.remove(RestingBedController.part(p));
            if (min == null || l == null) continue;
            int n = 0;
            for (Cell c : l)
                if (c.e != null) {
                    int x = c.x - min[0], y = c.y - min[1], z = c.z - min[2];
                    Ref<ChunkStore> sec = p.sectionAt(x, y, z);
                    if (sec == null) {
                        TitanEngine.log(
                                "lived "
                                        + h.name
                                        + ": "
                                        + c.b
                                        + " at "
                                        + c.x
                                        + ","
                                        + c.y
                                        + ","
                                        + c.z
                                        + " lies outside its grid; what was in it is still written"
                                        + " down");
                        continue;
                    }
                    Store<ChunkStore> st = sec.getStore();
                    int idx = ChunkUtil.indexBlock(x, y, z);
                    try {
                        BlockComponentSection bcs =
                                st.getComponent(sec, BlockComponentSection.getComponentType());
                        Ref<ChunkStore> was = bcs == null ? null : bcs.getBlockReference(idx);
                        if (was != null && was.isValid()) st.removeEntity(was, RemoveReason.REMOVE);
                        Holder<ChunkStore> held =
                                ChunkStore.REGISTRY.deserialize(BsonDocument.parse(c.e));
                        held.putComponent(
                                BlockStateInfo.getComponentType(), new BlockStateInfo(idx, sec));
                        st.addEntity(held, AddReason.LOAD, st.getParent(sec));
                        n++;
                    } catch (RuntimeException e) {
                        TitanEngine.log(
                                "lived "
                                        + h.name
                                        + ": could not put back what was in "
                                        + c.b
                                        + " at "
                                        + c.x
                                        + ","
                                        + c.y
                                        + ","
                                        + c.z
                                        + ": "
                                        + e);
                    }
                }
            TitanEngine.log(
                    "lived "
                            + h.name
                            + ": "
                            + RestingBedController.part(p)
                            + ": what was in "
                            + n
                            + " block(s) is back");
        }
    }

    private static final Map<Object, Long> clocks = new java.util.concurrent.ConcurrentHashMap<>();

    public static void tick(World w) {
        long c = clocks.merge(k(w), 1L, Long::sum);
        if (c % 10 != 0) return;
        Map<String, Home> m = homes.get(k(w));
        if (m == null || m.isEmpty()) return;
        for (Home h : m.values()) {
            TitanPart root = null;
            for (TitanPart p : TitanEngine.parts)
                if (p.parent == null
                        && p.dying == null
                        && p.lid == null
                        && titan(p).equals(h.name)
                        && p.state != TitanPart.State.SETTLED
                        && p.state != TitanPart.State.FALLING) root = p;
            if (root == null) continue;
            if (c % 30 == 0) {
                if (based(w, h.name)) {
                    if (lives.add(h.name))
                        TitanEngine.log(
                                "lived "
                                        + h.name
                                        + ": somebody lives on it now: it stays up, keeps level and"
                                        + " goes calmly");
                } else lives.remove(h.name);
            }
            TitanPart r = root;
            if (h.filling != null && !h.filling.isEmpty()) {
                TitanEngine.later(w, 200, "lived fill", () -> fill(h, r));
                continue;
            }
            if (h.touched == null || h.soon < 0 && c - h.beat < 150) continue;
            h.soon = -1;
            h.beat = c;
            TitanEngine.later(
                    w,
                    50 + 20 * h.touched.values().stream().mapToInt(Set::size).sum() / 10,
                    "lived save",
                    () -> {
                        if (look(h, r)) write(w, h);
                    });
        }
    }

    public static void stop() {
        World w = TitanEngine.world;
        if (w == null) return;
        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
            if (p.parent == null && p.dying == null && p.lid == null)
                safe("Lived.stop", () -> keep(w, p));
    }

    static void away(World w, TitanPart root) {
        safe("Lived.away", () -> keep(w, root));
    }

    private static void keep(World w, TitanPart root) {
        Map<String, Home> m = homes.get(k(w));
        Home h = m == null ? null : m.get(titan(root));
        if (h == null || h.touched == null) return;
        if (look(h, root)) write(w, h);
        m.remove(h.name);
    }

    static void died(World w, TitanPart root) {
        safe("Lived.died", () -> ends(w, root));
    }

    private static void ends(World w, TitanPart root) {
        TitanShape s = shape(root);
        String name = titan(root);
        Map<String, Home> m = homes.get(k(w));
        Home h = m == null ? null : m.get(name);
        if (h != null && h.touched != null && carries(s) && TitanEngine.whole(root)) {
            if (look(h, root)) write(w, h);
        }
        if (s != null && !carries(s)) {
            if (m != null) m.remove(name);
            delete(w, name);
        }
    }

    public static void flush(World w, TitanPart root, TitanShape g) {
        safe(
                "Lived.flush",
                () -> {
                    Map<String, Home> m = homes.get(k(w));
                    Home h = m == null ? null : m.get(titan(root));
                    if (h != null && h.touched != null && look(h, root, g)) write(w, h);
                });
    }

    public static Map<String, Map<Long, Cell>> inside(World w, String name) {
        Map<String, Map<Long, Cell>> out = new HashMap<>();
        Home h;
        synchronized (TitanHomeStore.class) {
            h = home(w, name);
        }
        if (h != null)
            for (Map.Entry<String, List<Cell>> e : h.parts.entrySet())
                for (Cell c : e.getValue())
                    if (c.e != null)
                        out.computeIfAbsent(e.getKey(), q -> new HashMap<>()).put(c.key(), c);
        return out;
    }

    public static void founded(World w, String name) {
        Map<String, Home> m = homes.get(k(w));
        if (m != null) m.remove(name);
        lives.remove(name);
        try {
            Path f = file(w, name);
            if (Files.exists(f))
                Files.move(
                        f,
                        f.resolveSibling(f.getFileName() + ".founded"),
                        StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            TitanEngine.log("lived " + name + ": " + e);
        }
    }

    static boolean based(World w, String name) {
        Home h = home(w, name);
        if (h == null) return false;
        int placed = 0;
        double homely = 0;
        for (List<Cell> l : h.parts.values())
            for (Cell c : l)
                if (!c.b.isEmpty() && c.f == 0) {
                    placed++;
                    homely +=
                            switch (PlayerClaimTracker.kind(c.b)) {
                                case BlockMarkSet.BED -> BaseProtectionRules.n("bed", 3);
                                case BlockMarkSet.BENCH -> BaseProtectionRules.n("bench", 1.5);
                                case BlockMarkSet.CHEST -> BaseProtectionRules.n("chest", 1);
                                case BlockMarkSet.DOOR -> BaseProtectionRules.n("door", 1);
                                default -> 0;
                            };
                }
        return homely >= BaseProtectionRules.n("homely", 3)
                        && placed >= BaseProtectionRules.n("homelyBlocks", 20)
                || placed >= BaseProtectionRules.n("bulk", 250);
    }

    static boolean based(TitanPart root) {
        World w = TitanEngine.world;
        return w != null && based(w, titan(TitanEngine.root(root)));
    }

    static String line(World w, String name) {
        Home h = home(w, name);
        if (h == null) return "nobody has changed anything on it";
        int built = 0, dug = 0, inside = 0;
        for (List<Cell> l : h.parts.values())
            for (Cell c : l) {
                if (c.b.isEmpty()) dug++;
                else built++;
                if (c.e != null) inside++;
            }
        return String.format(
                "players changed %d cells on it (%d built, %d dug out, %d with things in them)%s",
                built + dug, built, dug, inside, based(w, name) ? "; somebody lives there" : "");
    }

    static void clear() {
        homes.clear();
        lives.clear();
    }

    public static void closed(World w) {
        homes.remove(k(w));
        clocks.remove(k(w));
    }

    private static long asked;

    public static boolean clearing(World w, java.util.function.Consumer<String> reply) {
        Set<String> names = new java.util.TreeSet<>(ActiveTitanStore.names(w));
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null && p.lid == null) names.add(titan(p));
        List<String> lived = new ArrayList<>();
        for (String n : names) if (based(w, n)) lived.add(n + " (" + line(w, n) + ")");
        if (lived.isEmpty()) return true;
        long now = System.currentTimeMillis();
        if (now - asked > 30_000) {
            asked = now;
            reply.accept(
                    "not cleared: somebody lives on "
                            + String.join(", ", lived)
                            + ". Say titan clear again within 30 s to clear everything, these"
                            + " too.");
            return false;
        }
        asked = 0;
        for (String n : names)
            try {
                Path f = file(w, n);
                if (Files.exists(f))
                    Files.move(
                            f,
                            f.resolveSibling(f.getFileName() + ".cleared"),
                            StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                TitanEngine.log("lived " + n + ": " + e);
            }
        homes.remove(k(w));
        lives.removeAll(names);
        reply.accept("cleared, homes too: their blocks are kept aside in titans-lived/*.cleared");
        return true;
    }

    static void put(
            World w,
            String name,
            TitanShape g,
            String part,
            long key,
            String block,
            int r,
            int f,
            @Nullable String inside) {
        Map<String, Home> m = homes.computeIfAbsent(k(w), q -> new ConcurrentHashMap<>());
        Home h = home(w, name);
        if (h == null) {
            h = new Home();
            h.name = name;
            h.type = g.kind.id();
            h.skin = g.skin.id;
            h.seed = g.seed;
            h.scale = g.scale;
            h.touched = new HashMap<>();
            h.scanned = new HashSet<>();
            m.put(name, h);
        }
        h.touched.computeIfAbsent(part, q -> new HashSet<>()).add(key);
        List<Cell> l = new ArrayList<>(h.parts.getOrDefault(part, List.of()));
        l.removeIf(c -> c.key() == key);
        Cell c = new Cell(key);
        c.b = block;
        c.r = r;
        c.f = f;
        c.e = inside;
        l.add(c);
        l.sort((a, b) -> Long.compare(a.key(), b.key()));
        h.parts.put(part, l);
    }

    static void store(World w, String name) {
        Map<String, Home> m = homes.get(k(w));
        Home h = m == null ? null : m.remove(name);
        if (h != null) write(w, h);
    }

    @Nullable
    static Set<String> filling(World w, String name) {
        Map<String, Home> m = homes.get(k(w));
        Home h = m == null ? null : m.get(name);
        return h == null ? null : h.filling;
    }

    static String bsonRoundTrip(BsonDocument d) {
        return BsonDocument.parse(d.toJson(EXACT)).toJson(EXACT);
    }

    static String exact(BsonDocument d) {
        return d.toJson(EXACT);
    }

    private TitanHomeStore() {}
}
