package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.DebrisSettlementHandler.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.ThrownBoulder;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanLootTable;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleeperRecord;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.StoneTerrainAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class DebrisPhysicsManager {
    private List<Leaf> leaves;
    private int leafEvery;
    private int splitStarted, lastBlow = -10;
    private int pendingShards;
    private final Map<Long, Double> damage = new HashMap<>();
    private final List<TitanPart> preparing = new ArrayList<>();

    static final List<DebrisPhysicsManager> all = new ArrayList<>();

    final World w;
    final String name;
    private final Map<TitanPart, RubbleBodySimulator.Body> bodies = new LinkedHashMap<>();
    private final Map<RubbleBodySimulator.Body, List<TitanPart.Cell>> cells =
            new IdentityHashMap<>();
    private final Map<RubbleBodySimulator.Body, Integer> loud = new IdentityHashMap<>();
    private final Map<RubbleBodySimulator.Body, Integer> titanFlinchTick = new IdentityHashMap<>();
    private final List<TitanPart> members = new ArrayList<>();
    public RubbleBodySimulator r;
    @Nullable private RubbleBodySimulator.Death death;
    @Nullable private TitanBody last;
    @Nullable private Runnable then;
    @Nullable public Runnable instead;

    public boolean lives() {
        return last != null;
    }

    private boolean running, settling;
    private int ticks, waited, hold, alignTicks;
    private final Map<RubbleBodySimulator.Body, Quaterniond> alignTargets = new IdentityHashMap<>();
    private String held;
    private TitanEngine.Meter meter = TitanEngine.meter();

    private DebrisPhysicsManager(World w, String name) {
        this.w = w;
        this.name = name;
    }

    @Nullable
    public static DebrisPhysicsManager of(TitanPart p) {
        for (DebrisPhysicsManager f : all) if (f.members.contains(p)) return f;
        return null;
    }

    @Nullable
    public RubbleBodySimulator.Body body(TitanPart p) {
        return bodies.get(p);
    }

    public static DebrisPhysicsManager cut(World w, TitanPart top, boolean limb) {
        TitanPart root = TitanEngine.root(top);
        DebrisPhysicsManager f = new DebrisPhysicsManager(w, top.name);
        f.members.add(top);
        for (int i = 0; i < f.members.size(); i++)
            for (TitanPart c : f.members.get(i).children)
                if (c.state == State.ATTACHED) f.members.add(c);
        Map<TitanPart, List<TitanPart.Cell>> got = new LinkedHashMap<>();
        int n = 0;
        for (TitanPart p : f.members) {
            got.put(p, solid(p));
            n += got.get(p).size();
        }
        f.r =
                new RubbleBodySimulator(
                        root.walker != null
                                ? root.walker.scale
                                : KinematicRig.clamp(Math.cbrt(n) / 16, 0.3, 2.5));
        if (root.walker != null) f.r.surface = root.walker.surface();
        for (TitanPart p : f.members) if (!got.get(p).isEmpty()) f.make(p, got.get(p));
        f.begin();
        RubbleBodySimulator.Body b = f.bodies.get(top);
        if (limb && b != null) {
            Vector3d out = new Vector3d(b.x).sub(root == top ? top.pos : root.pos);
            out.y = 0;
            if (out.lengthSquared() < 0.01) {
                double a = TitanEngine.rng.nextDouble() * Math.PI * 2;
                out.set(Math.cos(a), 0, Math.sin(a));
            }
            RubbleBodySimulator.severed(f.r, b, out.normalize());
        }
        all.add(f);
        return f;
    }

    @Nullable
    public static DebrisPhysicsManager thrown(
            World w, ThrownBoulder rock, double scale, Vector3d v, Vector3d spin, double gravity) {
        DebrisPhysicsManager f = new DebrisPhysicsManager(w, rock.chunks.get(0).name);
        f.members.addAll(rock.chunks);
        f.rockGravity = gravity;
        f.r = new RubbleBodySimulator(scale);
        List<int[]> all = new ArrayList<>();
        TitanPart one = null;
        for (int i = 0; i < rock.chunks.size(); i++) {
            TitanPart p = rock.chunks.get(i);
            List<TitanPart.Cell> l = solid(p);
            if (l.isEmpty()) continue;
            f.make(p, l);
            Vector3d o = rock.origin(i);
            f.origin.put(p, o);
            for (TitanPart.Cell c : l)
                all.add(new int[] {c.x() + (int) o.x, c.y() + (int) o.y, c.z() + (int) o.z});
            if (one == null) one = p;
        }
        f.begin();
        if (one != null) {
            f.whole = new RubbleBodySimulator.Body("rock", all, scale);
            f.whole.place(new Vector3d(one.pivot).add(f.origin.get(one)), one.pos, one.rot);
            f.whole.v.set(v);
            f.whole.w.set(spin);
            f.r.keep(List.of(f.whole));
        }
        DebrisPhysicsManager.all.add(f);
        return f;
    }

    public static DebrisPhysicsManager sprayed(
            World w, ThrownBoulder rock, double scale, Vector3d v, double gravity) {
        DebrisPhysicsManager f = new DebrisPhysicsManager(w, rock.chunks.get(0).name);
        f.members.addAll(rock.chunks);
        f.rockGravity = gravity;
        f.r = new RubbleBodySimulator(scale);
        for (TitanPart p : rock.chunks) {
            List<TitanPart.Cell> l = solid(p);
            if (!l.isEmpty()) f.make(p, l);
        }
        f.begin();
        f.rock = true;
        f.r.spray(v, TitanEngine.rng);
        f.lumps = new java.util.HashSet<>(f.r.bodies);
        DebrisPhysicsManager.all.add(f);
        return f;
    }

    public static DebrisPhysicsManager felled(World w, TitanPart p, @Nullable TitanPart host) {
        return felled(
                w,
                p,
                host,
                host != null && host.walker != null ? host.walker.surface() : Double.NaN);
    }

    public static DebrisPhysicsManager felled(
            World w, TitanPart p, @Nullable TitanPart host, double surface) {
        DebrisPhysicsManager f = new DebrisPhysicsManager(w, p.name);
        f.members.add(p);
        f.felled = true;
        f.host = host;
        List<TitanPart.Cell> l = new ArrayList<>();
        for (TitanPart.Cell c : p.blocks) {
            int s =
                    c.filler() != 0 || p.blockAt(c.x(), c.y(), c.z()) != c.id()
                            ? DebrisSnapshotManager.LOW
                            : DebrisSnapshotManager.sort(c.id());
            if (s == DebrisSnapshotManager.WOOD || s == DebrisSnapshotManager.ROCK) l.add(c);
        }
        f.r = new RubbleBodySimulator(KinematicRig.clamp(Math.cbrt(l.size()) / 8, 0.5, 1.5));
        f.r.surface = surface;
        StoneTerrainAdapter nearby = new StoneTerrainAdapter(w);
        f.r.liquid = (x, y, z) -> nearby.wet(x, y, z) && !nearby.hot(x, y, z);
        if (!l.isEmpty()) f.make(p, l);
        f.begin();
        all.add(f);
        return f;
    }

    private boolean felled, leans;
    @Nullable private TitanPart host;

    boolean felled() {
        return felled;
    }

    public boolean isSettling() {
        return settling;
    }

    @Nullable TitanPart attachmentSource;
    private final List<TitanPart> movingSupports = new ArrayList<>();
    private final Vector3d localContact = new Vector3d();

    private TitanPart supportAt(int x, int y, int z) {
        for (TitanPart part : movingSupports) {
            part.rot
                    .transformInverse(localContact.set(x + 0.5, y + 0.5, z + 0.5).sub(part.pos))
                    .add(part.pivot);
            if (part.blockAt(
                            (int) Math.floor(localContact.x),
                            (int) Math.floor(localContact.y),
                            (int) Math.floor(localContact.z))
                    > 0) return part;
        }
        return null;
    }

    private boolean stands(int x, int y, int z) {
        int id = block(x, y, z);
        if (stops(id)) return true;
        if (!felled) return false;
        if (attachmentSource != null && supportAt(x, y, z) != null) return leans = true;
        if (id > 0) {
            Map<Long, Integer> old = rubble.get(w);
            if (old != null && TitanEngine.isSolid(id) && old.containsKey(TitanShape.key(x, y, z)))
                return true;
        }
        if (host == null
                || host.state != State.HOVER
                || host.walker == null
                || !host.walker.occupiesBlock(x + 0.5, y + 0.5, z + 0.5)) return false;
        return leans = true;
    }

    private boolean kept(List<RubbleBodySimulator.Cell> heap) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int step = Math.max(1, heap.size() / 8);
        for (int i = 0; i < heap.size(); i++) {
            RubbleBodySimulator.Cell c = heap.get(i);
            if (!TitanCombatController.mayChange(w, eye, c.x, c.y, c.z)) return true;
            if (i % step == 0 && TitanCombatController.nearSpawn(w, new Vector3d(c.x, c.y, c.z)))
                return true;
        }
        return false;
    }

    private void splinters(String why) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : bodies.entrySet()) {
            List<TitanPart.Cell> c = cells.get(e.getValue());
            for (int i = 0; i < Math.min(14, 2 + c.size() / 8); i++) {
                TitanPart.Cell q = c.get(TitanEngine.rng.nextInt(c.size()));
                int s = DebrisSnapshotManager.sort(q.id());
                SleepingTitanManager.dust(
                        es,
                        s == DebrisSnapshotManager.LEAF
                                ? "leaves"
                                : s == DebrisSnapshotManager.WOOD ? "splinters" : "tear",
                        at(e.getKey(), q),
                        1,
                        TitanEngine.blockName(q.id()));
            }
            SleepingTitanManager.hear(es, "snap", new Vector3d(e.getValue().x), 1.1);
        }
        takeAway(why);
    }

    static int log(int rot, Quaterniond q) {
        Vector3d a =
                q.transform(
                        com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple
                                .get(rot)
                                .rotatedVector(new Vector3d(0, 1, 0)));
        double x = Math.abs(a.x), y = Math.abs(a.y), z = Math.abs(a.z);
        if (y >= x && y >= z) return 0;
        var none = com.hypixel.hytale.server.core.asset.type.blocktype.config.Rotation.None;
        var turn = com.hypixel.hytale.server.core.asset.type.blocktype.config.Rotation.Ninety;
        return com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple.index(
                z >= x ? none : turn, turn, none);
    }

    private double rockGravity;
    @Nullable private Set<RubbleBodySimulator.Body> lumps;
    public int skips;
    private double skipped;
    private RubbleBodySimulator.Body whole;
    private final Map<TitanPart, Vector3d> origin = new IdentityHashMap<>();

    public static DebrisPhysicsManager die(World w, TitanPart root) {
        DebrisPhysicsManager f = new DebrisPhysicsManager(w, root.name);
        if (root.walker != null
                && !root.walkerHeld
                && TitanEngine.swayRate == 0
                && root.walker.dies()) f.last = root.walker;
        double scale = root.walker != null ? root.walker.scale : 0,
                sea = root.walker != null ? root.walker.surface() : Double.NaN;
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root
                    && (p.state == State.HOVER || p.state == State.ATTACHED)) f.members.add(p);
        Map<TitanPart, List<TitanPart.Cell>> got = new LinkedHashMap<>();
        for (TitanPart p : f.members) {
            if (p.blocks.size() <= SLICE) {
                TitanEngine.later(
                        w,
                        p.blocks.size() / 2,
                        "reading its blocks",
                        () -> {
                            if (TitanEngine.whole(p)) got.put(p, solid(p));
                        });
                continue;
            }
            Set<Long> not = new HashSet<>();
            List<TitanPart.Cell> out = new ArrayList<>(p.blocks.size());
            Map<Integer, Boolean> ok = new HashMap<>();
            TitanEngine.later(
                    w,
                    1,
                    "reading its blocks",
                    () -> {
                        not.addAll(hollows(p));
                        got.put(p, out);
                    });
            for (int from = 0; from < p.blocks.size(); from += SLICE) {
                int a = from;
                TitanEngine.later(
                        w,
                        SLICE / 2,
                        "reading its blocks",
                        () -> {
                            if (TitanEngine.whole(p))
                                solid(p, a, Math.min(p.blocks.size(), a + SLICE), not, ok, out);
                        });
            }
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    int n = got.values().stream().mapToInt(List::size).sum();
                    f.r =
                            new RubbleBodySimulator(
                                    scale > 0
                                            ? scale
                                            : KinematicRig.clamp(Math.cbrt(n) / 34, 0.3, 2.5));
                    f.r.surface = sea;
                    CompletableFuture.runAsync(
                                    () -> {
                                        for (Map.Entry<TitanPart, List<TitanPart.Cell>> e :
                                                got.entrySet())
                                            if (!e.getValue().isEmpty())
                                                f.make(e.getKey(), e.getValue());
                                    })
                            .whenCompleteAsync(
                                    SafeExecutor.done((x, err) -> {
                                        if (!all.contains(f)) return;
                                        if (err != null) {
                                            TitanEngine.log(
                                                    "DEATH: "
                                                            + f.name
                                                            + " could not be worked out ("
                                                            + err
                                                            + "); taken away");
                                            f.takeAway("failed");
                                            return;
                                        }
                                        f.then =
                                                () -> {
                                                    f.begin();
                                                    RubbleBodySimulator.Body b =
                                                            f.bodies.get(root) != null
                                                                    ? f.bodies.get(root)
                                                                    : f.r.bodies.isEmpty()
                                                                            ? null
                                                                            : f.r.bodies.get(0);
                                                    if (b == null) {
                                                        f.takeAway("no blocks left");
                                                        return;
                                                    }
                                                    f.death = new RubbleBodySimulator.Death(f.r, b);
                                                    if (TitanEngine.rng.nextBoolean())
                                                        f.death.turns = -1;
                                                    f.death.lies = f.lay;
                                                };
                                        if (f.last == null) {
                                            f.then.run();
                                            f.then = null;
                                        }
                                    }),
                                    w);
                });
        all.add(f);
        return f;
    }

    private static List<TitanPart.Cell> solid(TitanPart p) {
        List<TitanPart.Cell> out = new ArrayList<>(p.blocks.size());
        solid(p, 0, p.blocks.size(), hollows(p), new HashMap<>(), out);
        return out;
    }

    static final int SLICE = 6000;

    private static Set<Long> hollows(TitanPart p) {
        Set<Long> not = new HashSet<>();
        for (Vector3i c : p.ball) not.add(TitanShape.key(c.x, c.y, c.z));
        if (p.pool <= 0) for (Vector3i c : p.heart) not.add(TitanShape.key(c.x, c.y, c.z));
        return not;
    }

    private static void solid(
            TitanPart p,
            int from,
            int to,
            Set<Long> not,
            Map<Integer, Boolean> ok,
            List<TitanPart.Cell> out) {
        for (int i0 = from; i0 < to; i0++) {
            TitanPart.Cell c = p.blocks.get(i0);
            if (c.filler() != 0 || not.contains(TitanShape.key(c.x(), c.y(), c.z()))) continue;
            int id = p.blockAt(c.x(), c.y(), c.z());
            if (id != 0 && ok.computeIfAbsent(id, i -> TitanEngine.isSolid(i) && !leafy(i)))
                out.add(id == c.id() ? c : new TitanPart.Cell(c.x(), c.y(), c.z(), id, c.rot(), 0));
        }
    }

    static boolean leafy(int id) {
        String n = TitanEngine.blockName(id);
        return !n.startsWith("Soil_") && n.contains("Leaves");
    }

    private static List<TitanPart.Cell> grown(TitanPart p) {
        List<TitanPart.Cell> out = new ArrayList<>();
        Map<Integer, Boolean> ok = new HashMap<>();
        for (TitanPart.Cell c : p.blocks)
            if (c.filler() == 0
                    && ok.computeIfAbsent(
                            c.id(),
                            i ->
                                    (TitanEngine.blockName(i).startsWith("Plant_")
                                                    || TitanEngine.blockName(i).startsWith("Deco_"))
                                            && !TitanEngine.isSolid(i)
                                            && !leafy(i))) out.add(c);
        out.sort(java.util.Comparator.comparingInt(TitanPart.Cell::y));
        return out;
    }

    private List<Green> green = List.of();

    private List<Green> greens(List<RubbleBodySimulator.Cell> heap) {
        Map<RubbleBodySimulator.Body, TitanPart> part = new IdentityHashMap<>();
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : new ArrayList<>(bodies.entrySet()))
            part.put(e.getValue(), e.getKey());
        Map<RubbleBodySimulator.Body, Map<Long, int[]>> where = new IdentityHashMap<>();
        for (RubbleBodySimulator.Cell c : heap) {
            TitanPart.Cell of = cells.get(c.b).get(c.of);
            where.computeIfAbsent(c.b, k -> new HashMap<>())
                    .putIfAbsent(TitanShape.key(of.x(), of.y(), of.z()), new int[] {c.x, c.y, c.z});
        }
        List<Green> out = new ArrayList<>();
        for (Map.Entry<RubbleBodySimulator.Body, Map<Long, int[]>> e : where.entrySet()) {
            TitanPart p = part.get(e.getKey());
            if (p != null && !rock)
                for (TitanPart.Cell c : grown(p)) out.add(new Green(p, c, e.getValue()));
        }
        return out;
    }

    private int plants(List<Green> some, int[] left) {
        int n = 0;
        for (Green e : some) {
            {
                TitanPart p = e.p();
                TitanPart.Cell c = e.c();
                if (p.sectionAt(c.x(), c.y(), c.z()) != null && p.blockAt(c.x(), c.y(), c.z()) == 0)
                    continue;
                int[] on = e.where().get(TitanShape.key(c.x(), c.y() - 1, c.z()));
                if (on == null
                        || TitanEngine.worldBlock(w, on[0], on[1], on[2]) == 0
                        || TitanEngine.worldBlock(w, on[0], on[1] + 1, on[2]) != 0
                        || !BlockReleaseQueue.set(
                                w,
                                on[0],
                                on[1] + 1,
                                on[2],
                                0,
                                c.id(),
                                SleeperRecord.turn(c.rot(), 0),
                                0,
                                BlockReleaseQueue.SILENT)) {
                    left[0]++;
                    continue;
                }
                e.where()
                        .putIfAbsent(
                                TitanShape.key(c.x(), c.y(), c.z()),
                                new int[] {on[0], on[1] + 1, on[2]});
                rubble.computeIfAbsent(w, k -> new HashMap<>())
                        .put(TitanShape.key(on[0], on[1] + 1, on[2]), c.id());
                n++;
            }
        }
        return n;
    }

    private void make(TitanPart p, List<TitanPart.Cell> l) {
        List<int[]> c = new ArrayList<>(l.size());
        for (TitanPart.Cell q : l) c.add(new int[] {q.x(), q.y(), q.z()});
        double[] masses = felled ? new double[l.size()] : null;
        if (felled)
            for (int i = 0; i < l.size(); i++)
                masses[i] = BreakMaterial.of(l.get(i).id()).relativeDensity();
        RubbleBodySimulator.Body b =
                new RubbleBodySimulator.Body(
                        p.name.substring(p.name.lastIndexOf('.') + 1), c, r.scale, masses);
        bodies.put(p, b);
        cells.put(b, l);
        r.bodies.add(b);
        if (felled
                && l.stream()
                        .anyMatch(q ->
                                DebrisSnapshotManager.sort(q.id()) == DebrisSnapshotManager.WOOD))
            b.support = new double[l.size()];
    }

    private void begin() {
        if (rockGravity > 0) r.gravity = rockGravity;
        for (TitanPart p : new ArrayList<>(members)) {
            if (p.state != State.HOVER && p.state != State.ATTACHED) {
                drop(p);
                members.remove(p);
                continue;
            }
            p.state = State.FALLING;
            p.fallTicks = 0;
            p.vy = 0;
            RubbleBodySimulator.Body b = bodies.get(p);
            if (b != null) b.place(p.pivot, p.pos, p.rot);
        }
        for (TitanPart p : members) {
            TitanPart a = p.parent;
            while (a != null && !bodies.containsKey(a) && members.contains(a)) a = a.parent;
            if (bodies.get(p) != null && a != null && bodies.get(a) != null)
                r.joints.add(
                        new RubbleBodySimulator.Joint(
                                bodies.get(a),
                                bodies.get(p),
                                p.pos,
                                RubbleBodySimulator.limits(bodies.get(p).name)));
        }
        running = true;
    }

    private void drop(TitanPart p) {
        RubbleBodySimulator.Body b = bodies.remove(p);
        if (b == null) return;
        List<RubbleBodySimulator.Body> left = new ArrayList<>(r.bodies);
        left.remove(b);
        r.joints.removeIf(j -> j.a == b || j.b == b);
        r.keep(left);
    }

    public static void forget(TitanPart p) {
        DebrisPhysicsManager f = of(p);
        if (f != null && f.r != null) f.drop(p);
    }

    public Consumer<Vector3d> struck;

    private int generation;
    @Nullable TitanPart treeRoot;
    private boolean struckTree;

    private void brushTrunks(TitanPart p, RubbleBodySimulator.Body b) {
        if (struckTree
                || treeRoot == null
                || treeRoot.state != State.HOVER
                || ticks < 3
                || ticks > 65) return;
        List<TitanPart.Cell> list = cells.get(b);
        int stride = Math.max(1, (list.size() + 191) / 192);
        Vector3d point = new Vector3d(), velocity = new Vector3d(), arm = new Vector3d();
        for (int i = ticks % stride; i < list.size(); i += stride) {
            TitanPart.Cell c = list.get(i);
            if (DebrisSnapshotManager.sort(c.id()) != DebrisSnapshotManager.WOOD) continue;
            p.rot.transform(point.set(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(p.pivot))
                    .add(p.pos);
            velocity.set(b.w).cross(arm.set(point).sub(b.x)).add(b.v);
            double speed = Math.hypot(velocity.x, velocity.z);
            if (speed < 7) continue;
            point.fma(0.42 / speed, velocity);
            int x = (int) Math.floor(point.x),
                    y = (int) Math.floor(point.y),
                    z = (int) Math.floor(point.z);
            int id = block(x, y, z);
            if (id <= 0
                    || TerrainImpactHandler.sort(id) != TerrainImpactHandler.WOOD
                    || !TitanEngine.blockName(id).contains("Trunk")) continue;
            struckTree = true;
            double dx = velocity.x / speed, dz = velocity.z / speed;
            SafeExecutor.on(
                    w,
                    () ->
                            TerrainImpactHandler.chainTree(
                                    w, treeRoot, p.name, x, y, z, id, dx, dz, speed));
            b.v.mul(0.78);
            b.w.mul(0.78);
            if (speed > b.hit) {
                b.hit = speed;
                b.hitOther = "standing-trunk";
                b.hitAt.set(point);
            }
            break;
        }
    }

    public static void tickAll(World w, Store<EntityStore> es) {
        boolean useJolt = JoltPhysicsWorld.isAvailable();
        if (useJolt) {
            List<DebrisPhysicsManager> joltFalls = new ArrayList<>();
            for (DebrisPhysicsManager f : all) {
                if (f.w == w) f.r.joltStepped = false;
                if (f.w == w
                        && f.running
                        && !f.settling
                        && f.whole == null
                        && f.death == null
                        && f.r.joints.isEmpty()
                        && f.attachmentSource == null
                        && !f.r.bodies.isEmpty()) {
                    boolean ready = true;
                    for (TitanPart p : f.bodies.keySet())
                        if (!TitanEngine.groundReady(w, p) && f.waited < 300) {
                            ready = false;
                            break;
                        }
                    if (ready) {
                        joltFalls.add(f);
                        f.r.joltStepped = true;
                    }
                }
            }
            List<BlockEntityPool.Shard> shards = BlockEntityPool.activeFor(w);
            if (!joltFalls.isEmpty() || !shards.isEmpty()) {
                List<TitanPart> kinParts = new ArrayList<>();
                for (TitanPart tp : TitanEngine.parts) {
                    if (tp.grid == null
                            || (tp.state != State.ATTACHED && tp.state != State.HOVER)
                            || tp.blocks.isEmpty()) continue;
                    TitanPart tr = TitanEngine.root(tp);
                    if (tr.walker == null
                            || tr.walker.asleep()
                            || (tr.walker.shape != null
                                    && tr.walker.shape.kind == TitanSpecies.SLOTH)) continue;
                    if (tr.walker instanceof FlyingBody && (tr.pos.y - tr.previousPos.y) > 0.02)
                        continue;
                    kinParts.add(tp);
                }
                final long[] cachedKey = {Long.MIN_VALUE};
                final BlockSection[] cachedSec = {null};
                RubbleBodySimulator.Solid worldSolid =
                        (x, y, z) -> {
                            if (DestructibleTerrain.isPending(w, x, y, z)) return false;
                            long k = TitanShape.key(x >> 5, y >> 5, z >> 5);
                            if (k != cachedKey[0]) {
                                cachedKey[0] = k;
                                Ref<ChunkStore> sec =
                                        w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                                cachedSec[0] =
                                        sec == null || !sec.isValid()
                                                ? null
                                                : sec.getStore()
                                                        .getComponent(
                                                                sec,
                                                                BlockSection.getComponentType());
                            }
                            int id =
                                    cachedSec[0] == null
                                            ? Integer.MIN_VALUE
                                            : cachedSec[0].get(x, y, z);
                            return id == Integer.MIN_VALUE || stops(id);
                        };
                JoltPhysicsWorld.forWorld(w).stepWorld(joltFalls, shards, worldSolid, kinParts);
            }
        } else {
            List<DebrisPhysicsManager> debris = new ArrayList<>();
            for (DebrisPhysicsManager f : all)
                if (f.w == w && f.felled && f.running && !f.settling && f.bodies.size() == 1) {
                    RubbleBodySimulator.Body a = f.r.bodies.get(0);
                    for (DebrisPhysicsManager other : debris) f.r.collide(a, other.r.bodies.get(0));
                    debris.add(f);
                }
        }
        for (DebrisPhysicsManager f : new ArrayList<>(all))
            if (f.w == w) {
                long t0 = System.nanoTime();
                f.tick(es);
                f.meter.work(System.nanoTime() - t0, "its pieces moving");
            }
    }

    public static boolean crumbles(World w) {
        for (Crumble c : crumbles) if (c.w == w) return true;
        return false;
    }

    public static void crumble(World w) {
        crumbles.removeIf(c -> !c.w.isAlive() || c.w == w && c.tick(w.getEntityStore().getStore()));
    }

    public static boolean retireBestDebris(World w, boolean urgent) {
        if (forceSettleOldest(w, urgent)) return true;
        if (crumbleSmallestShard(w, urgent ? 48 : 36)) return true;
        if (urgent && evictOldestFloe(w, null)) return true;
        return false;
    }

    void demoteToTier2(String reason) {
        if (bodies.isEmpty()) {
            takeAway(reason);
            return;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d tmp = new Vector3d();
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e :
                new ArrayList<>(bodies.entrySet())) {
            TitanPart p = e.getKey();
            RubbleBodySimulator.Body b = e.getValue();
            if (p.role == TitanPart.PartRole.TITAN_CORE) continue;
            List<TitanPart.Cell> mat = new ArrayList<>();
            for (TitanPart.Cell c : p.blocks) if (c.filler() == 0 && c.id() > 0) mat.add(c);
            if (!mat.isEmpty()) {
                int maxShards = BlockEntityPool.recommendedBurstCap(w, Math.min(18, mat.size()));
                int stride = Math.max(1, mat.size() / Math.max(1, maxShards));
                int spawned = 0;
                for (int i = 0; i < mat.size() && spawned < maxShards; i += stride) {
                    TitanPart.Cell c = mat.get(i);
                    String key = TitanEngine.blockName(c.id());
                    if (key == null || key.isEmpty()) continue;
                    tmp.set(
                            c.x() + 0.5 - p.pivot.x,
                            c.y() + 0.5 - p.pivot.y,
                            c.z() + 0.5 - p.pivot.z);
                    p.rot.transform(tmp).add(p.pos);
                    Vector3d outV =
                            new Vector3d(
                                    b.v.x * 0.7 + (TitanEngine.rng.nextDouble() - 0.5) * 2.2,
                                    Math.max(0.6, b.v.y * 0.5 + 1.1),
                                    b.v.z * 0.7 + (TitanEngine.rng.nextDouble() - 0.5) * 2.2);
                    Vector3d spin =
                            new Vector3d(
                                    (TitanEngine.rng.nextDouble() - 0.5) * 5.0,
                                    (TitanEngine.rng.nextDouble() - 0.5) * 5.0,
                                    (TitanEngine.rng.nextDouble() - 0.5) * 5.0);
                    boolean fullStone = spawned < 14;
                    float sc = fullStone ? 1.0f : (0.65f + TitanEngine.rng.nextFloat() * 0.25f);
                    BlockEntityPool.spawn(
                            w,
                            es,
                            key,
                            c.id(),
                            tmp,
                            new Quaterniond(p.rot),
                            outV,
                            spin,
                            sc,
                            fullStone);
                    spawned++;
                }
                SleepingTitanManager.dust(
                        es, "tear", p.pos, 0.7, TitanEngine.blockName(mat.get(0).id()));
            }
            p.state = State.SETTLED;
            p.settledInfo = "demoted to Tier-2 (" + reason + ")";
            TitanEngine.removePart(p);
            bodies.remove(p);
        }
        all.remove(this);
        meter.close();
    }

    static boolean crumbleSmallestShard(World w, int maxBlocks) {
        DebrisPhysicsManager best = null;
        int bestBlocks = maxBlocks;
        for (DebrisPhysicsManager f : new ArrayList<>(all)) {
            if (f.w != w || !f.felled || f.settling || f.bodies.isEmpty() || f.death != null)
                continue;
            if (f.r.afloat() || f.floatingWood() || !Double.isNaN(f.r.surface)) continue;
            boolean hasCore = false;
            int n = 0;
            for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : f.bodies.entrySet()) {
                if (e.getKey().role == TitanPart.PartRole.TITAN_CORE) {
                    hasCore = true;
                    break;
                }
                n += e.getValue().n;
            }
            if (hasCore) continue;
            if (n < bestBlocks) {
                bestBlocks = n;
                best = f;
            }
        }
        if (best == null) return false;
        best.settling = true;
        DebrisPhysicsManager victim = best;
        SafeExecutor.on(w, () -> victim.demoteToTier2("grid-pool Tier-2 demotion"));
        return true;
    }

    static boolean forceSettleOldest(World w) {
        return forceSettleOldest(w, false);
    }

    static boolean forceSettleOldest(World w, boolean urgent) {
        DebrisPhysicsManager best = null;
        double bestScore = -1e18;
        for (DebrisPhysicsManager f : new ArrayList<>(all)) {
            if (f.w != w || !f.felled || f.settling || f.bodies.isEmpty() || f.death != null)
                continue;
            if (!urgent && f.nearActiveTitan()) continue;
            ChunkGridBudget.Snapshot gb =
                    !f.r.bodies.isEmpty()
                            ? ChunkGridBudget.snapshotAt(w, f.r.bodies.get(0).x, 24.0)
                            : ChunkGridBudget.snapshot(w);
            int minAgeTicks =
                    urgent ? 30 : (gb.total() >= ChunkGridBudget.DEBRIS_TOTAL_CAP - 1 ? 60 : 450);
            if (f.ticks < minAgeTicks) continue;
            if (f.r.afloat()
                    || f.floatingWood()
                    || (f.name != null
                            && f.name.startsWith("dtv2_crust_")
                            && !Double.isNaN(f.r.surface))
                    || (!Double.isNaN(f.r.surface) && f.ticks < 240)) continue;
            double speed = 0;
            boolean grounded = true, flat = true;
            for (RubbleBodySimulator.Body b : f.bodies.values()) {
                speed = Math.max(speed, b.v.length());
                Vector3d up = b.q.transform(new Vector3d(0, 1, 0));
                grounded &= b.touching;
                flat &= Math.abs(up.y) > 0.94;
            }
            if (!grounded || speed > (flat ? 0.8 : 0.35)) continue;
            double score = f.ticks - speed * 12.0 + (flat ? 40.0 : 0.0);
            if (score > bestScore) {
                bestScore = score;
                best = f;
            }
        }
        if (best == null) return false;
        best.settling = true;
        DebrisPhysicsManager victim = best;
        SafeExecutor.on(w, victim::settle);
        return true;
    }

    static boolean evictOldestFloe(World w, @Nullable Vector3d near) {
        DebrisPhysicsManager best = null;
        double bestScore = -1e18;
        for (DebrisPhysicsManager f : new ArrayList<>(all)) {
            if (f.w != w
                    || !f.felled
                    || f.settling
                    || f.bodies.isEmpty()
                    || f.name == null
                    || !f.name.startsWith("dtv2_crust_")
                    || f.ticks < 60) continue;
            double dist = 0;
            if (near != null && !f.r.bodies.isEmpty()) dist = f.r.bodies.get(0).x.distance(near);
            double score = f.ticks * 1.5 + dist;
            if (score > bestScore) {
                bestScore = score;
                best = f;
            }
        }
        if (best == null) return false;
        best.settling = true;
        DebrisPhysicsManager victim = best;
        SafeExecutor.on(w, () -> victim.demoteToTier2("buoyant ice floe Tier-2 rotation"));
        return true;
    }

    public static void clear() {
        all.clear();
        crumbles.clear();
        JoltPhysicsWorld.clearAll();
    }

    private long at = Long.MIN_VALUE;
    private BlockSection section;
    private static final Map<Integer, Boolean> hard =
            new java.util.concurrent.ConcurrentHashMap<>();

    static boolean stops(int id) {
        return id > 0
                && hard.computeIfAbsent(
                        id,
                        i -> {
                            String n = TitanEngine.blockName(i);
                            return TitanEngine.isSolid(i)
                                    && !n.startsWith("Plant_")
                                    && !(n.startsWith("Wood_")
                                            && (n.contains("Trunk")
                                                    || n.contains("Branch")
                                                    || n.contains("Roots")));
                        });
    }

    private int block(int x, int y, int z) {
        long k = TitanShape.key(x >> 5, y >> 5, z >> 5);
        if (k != at) {
            at = k;
            Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
            section =
                    sec == null || !sec.isValid()
                            ? null
                            : sec.getStore().getComponent(sec, BlockSection.getComponentType());
        }
        return section == null ? Integer.MIN_VALUE : section.get(x, y, z);
    }

    private boolean lay;

    public int ticks() {
        return ticks;
    }

    public void tick(Store<EntityStore> es) {
        ticks++;
        if (splitStarted > 0 && ticks - splitStarted > 180) {
            splitStarted = 0;
            SafeExecutor.on(w, this::cancelSplit);
            return;
        }
        if (hold > 0 && --hold == 0) {
            takeAway(held);
            return;
        }
        if (last != null && then != null && instead != null && (last.dead() || ticks > 2400)) {
            Runnable i = instead;
            instead = null;
            last = null;
            SafeExecutor.on(w, i);
            return;
        }
        if (last != null && then != null && (last.dead() || ticks > 2400)) {
            Runnable t = then;
            last = null;
            then = null;
            lay = true;
            SafeExecutor.on(w, t);
        }
        if (!running || settling || death != null && ticks < 11 * Math.sqrt(r.scale)) return;
        at = Long.MIN_VALUE;
        for (TitanPart p : bodies.keySet())
            if (!TitanEngine.groundReady(w, p) && waited < 300) {
                waited++;
                return;
            }
        if (!r.joltStepped) {
            if (death != null) death.tick();
            else RubbleBodySimulator.letGo(r);
            r.kinematics.clear();
            if (whole == null) {
                Vector3d kVel = new Vector3d(), kAng = new Vector3d();
                Quaterniond dq = new Quaterniond();
                for (TitanPart tp : TitanEngine.parts) {
                    if (tp.grid == null
                            || (tp.state != State.ATTACHED && tp.state != State.HOVER)
                            || tp.blocks.isEmpty()) continue;
                    TitanPart tr = TitanEngine.root(tp);
                    if (tr.walker == null
                            || tr.walker.asleep()
                            || (tr.walker.shape != null
                                    && tr.walker.shape.kind == TitanSpecies.SLOTH)) continue;
                    double kRad = Math.max(2.5, Math.cbrt(tp.blocks.size()) * 1.15);
                    boolean nearAny = false;
                    for (RubbleBodySimulator.Body b : bodies.values()) {
                        double reach = b.radius + kRad + 2.0;
                        if (b.x.distanceSquared(tp.pos) <= reach * reach) {
                            nearAny = true;
                            break;
                        }
                    }
                    if (!nearAny) continue;
                    double dt = tp.poseInterval > 1e-4 ? tp.poseInterval : 1.0 / 30.0;
                    kVel.set(tp.pos).sub(tp.previousPos).div(dt);
                    dq.set(tp.rot).mul(new Quaterniond(tp.previousRot).conjugate()).normalize();
                    double ang = 2.0 * Math.acos(Math.max(-1.0, Math.min(1.0, Math.abs(dq.w))));
                    double sinHalf = Math.sqrt(Math.max(0, 1.0 - dq.w * dq.w));
                    if (sinHalf > 1e-5 && ang > 1e-5) {
                        double s = (dq.w < 0 ? -ang : ang) / (sinHalf * dt);
                        kAng.set(dq.x * s, dq.y * s, dq.z * s);
                    } else kAng.zero();
                    final TitanPart partRef = tp;
                    r.kinematics.add(
                            new RubbleBodySimulator.Kinematic(
                                    tp.pos,
                                    tp.rot,
                                    kVel,
                                    kAng,
                                    tp.pivot,
                                    kRad,
                                    (lx, ly, lz) -> partRef.blockAt(lx, ly, lz) > 0));
                }
            }
            leans = false;
            if (attachmentSource != null) {
                movingSupports.clear();
                TitanPart root = TitanEngine.root(attachmentSource);
                for (TitanPart part : TitanEngine.parts)
                    if ((part.state == State.HOVER || part.state == State.ATTACHED)
                            && TitanEngine.root(part) == root) movingSupports.add(part);
                r.movingGround =
                        (x, y, z, v) -> {
                            TitanPart support = supportAt(x, y, z);
                            if (support == null || support.poseInterval <= 0) return;
                            support.previousRot
                                    .transform(localContact.sub(support.pivot))
                                    .add(support.previousPos);
                            v.set(x + 0.5, y + 0.5, z + 0.5)
                                    .sub(localContact)
                                    .div(support.poseInterval);
                        };
            }
            r.tick(this::stands);
        } else {
            leans = false;
        }
        if (name.startsWith("testbeam") && ticks % 30 == 0 && !r.bodies.isEmpty()) {
            var beam = r.bodies.get(0);
            TitanEngine.log(
                    "BEAM MOTION "
                            + name
                            + " center="
                            + TitanEngine.formatVector(beam.x)
                            + " speed="
                            + Math.round(beam.v.length() * 100) / 100.0
                            + " submerged="
                            + Math.round(beam.submerged * 100) / 100.0
                            + " pitch="
                            + Math.round(beam.rise()));
        }
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e :
                new ArrayList<>(bodies.entrySet())) {
            TitanPart p = e.getKey();
            RubbleBodySimulator.Body b = e.getValue();
            if (whole != null) b = whole;
            p.fallTicks++;
            p.vy = b.v.y / 30;
            p.rot.set(b.q);
            p.pos.set(b.world(whole != null ? new Vector3d(p.pivot).add(origin.get(p)) : p.pivot));
            if (treeRoot != null) brushTrunks(p, b);
            if (felled && b.support != null && b.touching && crushBranch(p, b)) return;
            if ("titan".equals(b.hitOther)
                    && b.mass >= 12.0
                    && b.hit >= 3.5
                    && b.v.length() >= 5.0
                    && ticks > titanFlinchTick.getOrDefault(b, -99) + 45) {
                titanFlinchTick.put(b, ticks);
                staggerStruckTitan(b);
            }
            boolean titanCrush = "titan".equals(b.hitOther) && b.hit >= 0.8;
            if (felled
                    && ticks > 2
                    && generation < 3
                    && b.n >= 10
                    && (b.hit >= 4.5 || titanCrush)
                    && fracture(p, b)) return;
            if (b.x.y < -48) {
                TitanEngine.log("FALL: " + p.name + " fell out of the world");
                drop(p);
                p.state = State.SETTLED;
                p.settledInfo = "fell out of the world";
                SafeExecutor.on(w, () -> TitanEngine.removePart(p));
                continue;
            }
            if (lumps != null) {
                if (lumps.contains(b) && (b.landed > 4 || b.landed > 0 && r.time > 1)) {
                    lumps.remove(b);
                    if (struck != null) {
                        Consumer<Vector3d> c = struck;
                        Vector3d there = new Vector3d(b.hitAt);
                        SafeExecutor.on(w, () -> c.accept(there));
                    }
                    if (lumps.size() <= bodies.size() / 2) r.spray = false;
                }
            } else if (b.hit > 4 && struck != null) {
                Consumer<Vector3d> c = struck;
                struck = null;
                Vector3d there = new Vector3d(b.hitAt);
                SafeExecutor.on(w, () -> c.accept(there));
            }
            if (whole == null && b.hit > 10 && b.n > 60 && ticks > loud.getOrDefault(b, -99) + 12) {
                loud.put(b, ticks);
                double power = KinematicRig.clamp(b.hit / 40 * Math.cbrt(b.n) / 16, 0.15, 1);
                Vector3d at = new Vector3d(b.hitAt);
                double share =
                        KinematicRig.clamp(b.hit / 20, 0, 1)
                                * Math.min(
                                        1, Math.cbrt(b.n / (3000 * r.scale * r.scale * r.scale)));
                SafeExecutor.on(
                        w,
                        () ->
                                SleepingTitanManager.effect(
                                        es,
                                        death != null && power > 0.5
                                                ? "crash"
                                                : power > 0.4 ? "slam" : "thud",
                                        at,
                                        power,
                                        r.scale,
                                        name,
                                        p.className,
                                        share,
                                        null));
            }
        }
        if (whole != null
                && skips > 0
                && whole.touching
                && Math.hypot(whole.v.x, whole.v.z) > 12 * Math.sqrt(r.scale)) {
            skips--;
            skipped = r.time;
            whole.v.y = Math.max(whole.v.y, 0.28 * Math.hypot(whole.v.x, whole.v.z));
            Vector3d at = new Vector3d(whole.hitAt);
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.effect(
                                    es,
                                    "slam",
                                    at,
                                    0.5,
                                    r.scale,
                                    name,
                                    members.get(0).className,
                                    0.5,
                                    null));
            TitanEngine.log(
                    "FALL: " + name + " skims off the ground at " + TitanEngine.formatVector(at));
        } else if (whole != null
                && whole.touching
                && r.time > skipped + 0.15
                && (whole.hit > 4 || r.time > 1)) {
            for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : bodies.entrySet())
                e.getValue().place(e.getKey().pivot, e.getKey().pos, e.getKey().rot);
            r.burst(whole, new ArrayList<>(bodies.values()), whole.hitAt, TitanEngine.rng);
            whole = null;
            rock = true;
        }
        for (TitanPart p : members)
            if (!bodies.containsKey(p) && p.state == State.FALLING) {
                p.state = State.SETTLED;
                p.settledInfo = "no solid blocks left";
                SafeExecutor.on(w, () -> TitanEngine.removePart(p));
            }
        if (bodies.isEmpty()) {
            SafeExecutor.on(w, () -> handOver(null));
            all.remove(this);
            meter.close();
            return;
        }
        if (rock && ticks % 3 == 0) aside(es);
        if (r.wet()) sinks();
        if (whole == null) shed(es, r.time > 0.5 * Math.sqrt(r.scale));
        if (leans) {
            if (attachmentSource != null) {
                r.limit = Math.max(r.limit, r.time + 1);
                return;
            }
            if (ticks > 600) {
                settling = true;
                SafeExecutor.on(w, () -> splinters("still lay on the body it came from"));
                return;
            }
            r.limit = Math.max(r.limit, r.time + 1);
            return;
        }
        boolean buoyantIceFloe =
                name != null && name.startsWith("dtv2_crust_") && !Double.isNaN(r.surface);
        boolean flatEnoughToBake = true;
        if (!r.bodies.isEmpty()) {
            Vector3d up = r.bodies.get(0).q.transform(new Vector3d(0, 1, 0));
            flatEnoughToBake = Math.abs(up.y) > 0.94;
        }
        ChunkGridBudget.Snapshot gb = ChunkGridBudget.snapshot(w);
        boolean holdSmooth3dPose =
                felled
                        && death == null
                        && ticks < 600
                        && !r.bodies.isEmpty()
                        && (!flatEnoughToBake || ticks < 150)
                        && ChunkGridBudget.availableDebrisSlots(w) > 2
                        && (gb.activeDebris() < 4
                                || gb.total() < ChunkGridBudget.DEBRIS_TOTAL_CAP - 1);
        if (whole == null
                && !buoyantIceFloe
                && !holdSmooth3dPose
                && !r.afloat()
                && !floatingWood()
                && !nearActiveTitan()
                && ((death == null || death.done()) && r.atRest() || r.tooLong())) {
            settling = true;
            SafeExecutor.on(w, this::settle);
        }
    }

    private boolean nearActiveTitan() {
        if (death != null || ticks > 540) return false;
        for (TitanPart tp : TitanEngine.parts) {
            if (tp.grid == null
                    || (tp.state != State.ATTACHED && tp.state != State.HOVER)
                    || tp.blocks.size() < 6) continue;
            TitanPart tr = TitanEngine.root(tp);
            if (tr.walker == null || tr.walker.asleep() || tr.dying != null) continue;
            boolean activeGoal = tr.walker.hasGoal || tr.walker.moving;
            if (!activeGoal
                    && tr.walker.speed() < 0.25
                    && tp.pos.distanceSquared(tp.previousPos) < 1e-4) continue;
            double kRad = Math.max(2.5, Math.cbrt(tp.blocks.size()) * 1.15);
            double straddleR = activeGoal ? 25.0 * Math.max(0.75, tr.walker.scale) : 0.0;
            for (RubbleBodySimulator.Body b : r.bodies) {
                double reach = b.radius + kRad + 3.5;
                if (b.x.distanceSquared(tp.pos) <= reach * reach) return true;
                if (activeGoal) {
                    double dx = b.x.x - tr.pos.x, dz = b.x.z - tr.pos.z;
                    if (dx * dx + dz * dz <= (straddleR + b.radius) * (straddleR + b.radius))
                        return true;
                }
            }
        }
        return false;
    }

    private void staggerStruckTitan(RubbleBodySimulator.Body b) {
        if (b.v.length() < 5.0) return;
        TitanPart hitPart = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (TitanPart tp : TitanEngine.parts) {
            if (tp.grid == null
                    || (tp.state != State.ATTACHED && tp.state != State.HOVER)
                    || tp.blocks.size() < 4) continue;
            String pn = tp.name.toLowerCase();
            if (pn.contains("foot")
                    || pn.contains("toe")
                    || pn.contains("claw")
                    || pn.contains("ankle")
                    || pn.contains("lower")) continue;
            TitanPart tr = TitanEngine.root(tp);
            if (tr.walker == null || tr.walker.asleep() || tr.dying != null) continue;
            String trBase = tr.name.substring(0, Math.max(0, tr.name.lastIndexOf('.')));
            if (name != null && !trBase.isEmpty() && name.endsWith("_" + trBase)) continue;
            if (b.hitAt.y < tr.walker.groundY() + Math.max(3.5, 4.5 * tr.walker.scale)) continue;
            double reach = Math.max(4.0, Math.cbrt(tp.blocks.size()) * 1.35) + b.radius + 2.5;
            double d2 = tp.pos.distanceSquared(b.hitAt);
            if (d2 <= reach * reach && d2 < bestDistSq) {
                bestDistSq = d2;
                hitPart = tp;
            }
        }
        if (hitPart == null) return;
        TitanPart hitRoot = TitanEngine.root(hitPart);
        TitanBody k = hitRoot.walker;
        if (k == null) return;
        Vector3d pushDir = new Vector3d(b.v);
        if (pushDir.lengthSquared() < 1.0) pushDir.set(hitPart.pos).sub(b.x);
        if (pushDir.lengthSquared() < 1e-6) pushDir.set(0, -1, 0);
        pushDir.normalize();
        Vector3d localWay = hitRoot.rot.transformInverse(new Vector3d(pushDir));
        if (localWay.lengthSquared() > 1e-6) localWay.normalize();
        Vector3d localHit = hitRoot.rot.transformInverse(new Vector3d(b.hitAt).sub(hitRoot.pos));
        double high =
                KinematicRig.clamp(
                        (b.hitAt.y - k.groundY()) / Math.max(4.0, 14.0 * k.scale) * 2.0 - 1.0,
                        -1.0,
                        1.0);
        double side = KinematicRig.clamp(localHit.x / Math.max(1.5, 4.0 * k.scale), -1.0, 1.0);
        if (name.contains("clash_chip") || k instanceof FlyingBody) return;
        String hitRootBase = hitRoot.name.substring(0, Math.max(0, hitRoot.name.indexOf('.')));
        if (b.mass < 160.0
                || b.v.y > -4.0
                || hitPart.name.contains("leg")
                || hitPart.name.contains("foot")
                || hitPart.name.contains("trunk")
                || hitPart.name.contains("tusk")
                || hitPart.name.contains("tail")
                || (!hitRootBase.isEmpty() && name.endsWith("_" + hitRootBase))) return;
        double strength =
                KinematicRig.clamp(
                        (b.mass * b.hit) / (600.0 * Math.max(0.5, k.scale * k.scale)), 0.08, 0.20);
        k.reflex.hit(localWay, high, side, hitPart.name, strength);
        k.applyRecoil(new Vector3d(pushDir.x, 0, pushDir.z), strength * 0.25);
        TitanEngine.log(
                "DEBRIS STAGGER "
                        + name
                        + " -> "
                        + hitRoot.name
                        + " part="
                        + hitPart.name
                        + " mass="
                        + Math.round(b.mass)
                        + " hit="
                        + String.format("%.1f", b.hit)
                        + " str="
                        + String.format("%.2f", strength));
    }

    private boolean floatingWood() {
        for (RubbleBodySimulator.Body b : r.bodies) {
            if (b.submerged > 0 && b.mass / Math.max(1.0, b.n) < 1.55) {
                if (!b.touching) return true;
                int bx = (int) Math.floor(b.x.x);
                int by = (int) Math.floor(b.x.y - Math.max(0.5, b.width * 0.5) - 1.0);
                int bz = (int) Math.floor(b.x.z);
                if (!stops(block(bx, by, bz)) && !stops(block(bx, by - 1, bz))) return true;
            }
        }
        return false;
    }

    private final Set<RubbleBodySimulator.Body> down =
            java.util.Collections.newSetFromMap(new IdentityHashMap<>());

    private void sinks() {
        double q = Math.sqrt(r.scale);
        for (RubbleBodySimulator.Body b : r.bodies)
            if (b.touching && b.n > 60 && down.add(b)) {
                Vector3d a = new Vector3d(b.hitAt.lengthSquared() > 0 ? b.hitAt : b.x);
                double size = q * KinematicRig.clamp(Math.cbrt(b.n) / 14, 0.5, 2), low = a.y;
                SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "peel", a, size, low));
            }
        if (ticks % 9 != 0 || r.bodies.isEmpty() || r.time > r.limit) return;
        RubbleBodySimulator.Body b = r.bodies.get(TitanEngine.rng.nextInt(r.bodies.size()));
        Vector3d a = new Vector3d(b.x);
        if (!b.touching && a.y < r.surface - 1.5 && b.v.y < -0.5)
            SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "bubbles", a, q, a.y));
    }

    private boolean rock;

    private void aside(Store<EntityStore> es) {
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> ref = p.getReference();
            if (p.getTransform() == null || ref == null || !ref.isValid() || ref.getStore() != es)
                continue;
            Vector3d at = p.getTransform().getPosition();
            for (RubbleBodySimulator.Body b : r.bodies) {
                double x = at.x - b.x.x,
                        z = at.z - b.x.z,
                        far = Math.hypot(x, z),
                        v = 7 + 0.4 * b.v.length();
                if (far > b.radius + 1.2
                        || at.y > b.x.y + 0.5 * b.radius
                        || at.y < b.x.y - b.radius - 3) continue;
                if (far < 0.2) {
                    x = -b.push.x;
                    z = -b.push.z;
                    far = Math.max(0.2, Math.hypot(x, z));
                }
                Vector3d push = new Vector3d(x / far * v, 2.5, z / far * v);
                CombatMoveSelector.shove(w, es, ref, push);
                break;
            }
        }
        for (RubbleBodySimulator.Body b : r.bodies)
            TitanCombatController.beasts(
                    es,
                    b.x,
                    b.radius + 3.5,
                    (ref, at) -> {
                        double x = at.x - b.x.x,
                                z = at.z - b.x.z,
                                far = Math.hypot(x, z),
                                v = 7 + 0.4 * b.v.length();
                        if (far > b.radius + 1.2
                                || at.y > b.x.y + 0.5 * b.radius
                                || at.y < b.x.y - b.radius - 3) return;
                        if (far < 0.2) {
                            x = -b.push.x;
                            z = -b.push.z;
                            far = Math.max(0.2, Math.hypot(x, z));
                        }
                        CombatMoveSelector.shove(
                                w, es, ref, new Vector3d(x / far * v, 2.5, z / far * v));
                    });
    }

    private Map<PlayerRef, Vector3d> out(Set<Long> heap, boolean placed) {
        Map<PlayerRef, Vector3d> moved = new IdentityHashMap<>();
        Store<EntityStore> es = w.getEntityStore().getStore();
        at = Long.MIN_VALUE;
        RubbleBodySimulator.Solid world =
                (x, y, z) -> {
                    int id = block(x, y, z);
                    return id == Integer.MIN_VALUE
                            || id != 0 && TitanEngine.isSolid(id) && !plant(id);
                };
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> ref = p.getReference();
            if (p.getTransform() == null || ref == null || !ref.isValid() || ref.getStore() != es)
                continue;
            Vector3d v = p.getTransform().getPosition();
            int x = (int) Math.floor(v.x),
                    y = (int) Math.floor(v.y + 0.2),
                    z = (int) Math.floor(v.z);
            if (!near(heap, x, y, z)) continue;
            int[] to =
                    RubbleBodySimulator.refuge(
                            placed
                                    ? world
                                    : (a, b, c) ->
                                            heap.contains(TitanShape.key(a, b, c))
                                                    || world.at(a, b, c),
                            hollow,
                            v);
            boolean in = near(hollow, x, y, z);
            if (to == null || to.length > 0 && !placed) {
                if (!placed)
                    TitanEngine.log(
                            "SETTLE: "
                                    + name
                                    + ": "
                                    + p.getUsername()
                                    + " stays "
                                    + (in ? "in the heart chamber" : "where they are")
                                    + " at "
                                    + TitanEngine.formatVector(v));
                continue;
            }
            boolean stuck = to.length == 0;
            if (stuck) to = RubbleBodySimulator.beside(heap, world, x, y, z);
            if (to == null) {
                TitanEngine.log(
                        "SETTLE: " + name + ": no room beside the heap for " + p.getUsername());
                continue;
            }
            Vector3d there = new Vector3d(to[0] + 0.5, to[1] + 0.05, to[2] + 0.5);
            TitanEngine.log(
                    "SETTLE: "
                            + name
                            + ": "
                            + p.getUsername()
                            + " has blocks in them at "
                            + TitanEngine.formatVector(v)
                            + (stuck
                                    ? " and no hollow near: set down beside the heap at "
                                    : in ? ": moved inside the heart chamber to " : ": moved to ")
                            + TitanEngine.formatVector(there));
            es.putComponent(
                    ref,
                    Teleport.getComponentType(),
                    Teleport.createForPlayer(there, p.getTransform().getRotation()));
            moved.put(p, there);
        }
        return moved;
    }

    private static boolean near(Set<Long> cells, int x, int y, int z) {
        if (!cells.isEmpty())
            for (int a = -2; a <= 2; a++)
                for (int b = -2; b <= 3; b++)
                    for (int c = -2; c <= 2; c++)
                        if (cells.contains(TitanShape.key(x + a, y + b, z + c))) return true;
        return false;
    }

    private List<RubbleBodySimulator.Cell> stones = List.of();
    @Nullable private RubbleBodySimulator.Solid land;

    private void pockets(List<RubbleBodySimulator.Cell> heap, Set<Long> filled) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        at = Long.MIN_VALUE;
        RubbleBodySimulator.Solid world =
                (x, y, z) -> {
                    int id = block(x, y, z);
                    return id == Integer.MIN_VALUE
                            || id != 0 && TitanEngine.isSolid(id) && !plant(id);
                };
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> ref = p.getReference();
            if (p.getTransform() == null
                    || ref == null
                    || !ref.isValid()
                    || ref.getStore() != es
                    || land == null) continue;
            Vector3d v = p.getTransform().getPosition();
            int x = (int) Math.floor(v.x),
                    y = (int) Math.floor(v.y + 0.2),
                    z = (int) Math.floor(v.z);
            if (!near(filled, x, y, z) || near(hollow, x, y, z)) continue;
            Set<Long> own = RubbleBodySimulator.pocket(world, x, y, z, 1500);
            if (own.size() >= 1500 || own.isEmpty()) continue;
            CompletableFuture.supplyAsync(
                            () -> {
                                List<RubbleBodySimulator.Cell> way = new ArrayList<>();
                                int dug =
                                        RubbleBodySimulator.wayOut(
                                                new ArrayList<>(heap),
                                                new HashSet<>(own),
                                                land,
                                                Set.of(),
                                                Set.of(),
                                                way);
                                return dug < 0 ? null : way;
                            })
                    .whenCompleteAsync(
                            SafeExecutor.done((way, err) -> {
                                TitanEngine.log(
                                        "SETTLE: "
                                                + name
                                                + ": "
                                                + p.getUsername()
                                                + " is shut in a hollow of "
                                                + own.size()
                                                + " blocks"
                                                + (way == null
                                                        ? " and no way leads out of it"
                                                        : ", "
                                                                + way.size()
                                                                + " blocks of it crumble"));
                                if (way != null && !way.isEmpty())
                                    crumbles.add(new Crumble(w, name, way, r.scale));
                            }),
                            w);
        }
    }

    private static final List<Crumble> crumbles = new ArrayList<>();

    private void shed(Store<EntityStore> es, boolean now) {
        if (!now) return;
        if (leaves == null) {
            leaves = new ArrayList<>();
            Map<Integer, Boolean> is = new HashMap<>();
            for (TitanPart p : members)
                if (p.state == State.FALLING)
                    for (TitanPart.Cell c : p.blocks) {
                        if (is.computeIfAbsent(c.id(), DebrisPhysicsManager::leafy))
                            leaves.add(new Leaf(p, c, true));
                    }
            java.util.Collections.shuffle(leaves, TitanEngine.rng);
            leafEvery = Math.max(10, (int) (leaves.size() / (75 * Math.sqrt(r.scale))));
        }
        drop(es, leafEvery, 5);
    }

    private void drop(Store<EntityStore> es, int n, int puffs) {
        if (leaves == null || leaves.isEmpty()) return;
        List<Leaf> some =
                new ArrayList<>(leaves.subList(Math.max(0, leaves.size() - n), leaves.size()));
        leaves.subList(leaves.size() - some.size(), leaves.size()).clear();
        SafeExecutor.on(
                w,
                () -> {
                    int shown = 0;
                    for (Leaf l : some) {
                        if (l.p().blockAt(l.c().x(), l.c().y(), l.c().z()) == 0) continue;
                        Ref<ChunkStore> sec = l.p().sectionAt(l.c().x(), l.c().y(), l.c().z());
                        BlockSection b =
                                sec == null
                                        ? null
                                        : sec.getStore()
                                                .getComponent(sec, BlockSection.getComponentType());
                        if (b == null) continue;
                        b.set(l.c().x(), l.c().y(), l.c().z(), 0, 0, 0);
                        if (l.leaf() && shown++ < puffs)
                            SleepingTitanManager.dust(
                                    es,
                                    "leaves",
                                    at(l.p(), l.c()),
                                    Math.sqrt(r.scale),
                                    TitanEngine.blockName(l.c().id()));
                    }
                });
    }

    private static Vector3d at(TitanPart p, TitanPart.Cell c) {
        return p.rot.transform(new Vector3d(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(p.pivot))
                .add(p.pos);
    }

    private void cloud(Store<EntityStore> es) {
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : bodies.entrySet()) {
            List<TitanPart.Cell> c = cells.get(e.getValue());
            if (c == null || c.isEmpty()) continue;
            double wide = Math.cbrt(c.size());
            int n = (int) KinematicRig.clamp(wide * 1.2, 3, 30);
            for (int i = 0; i < n; i++) {
                TitanPart.Cell q = c.get(TitanEngine.rng.nextInt(c.size()));
                if (felled && DebrisSnapshotManager.sort(q.id()) == DebrisSnapshotManager.LEAF) {
                    SleepingTitanManager.dust(
                            es, "leaves", at(e.getKey(), q), 1, TitanEngine.blockName(q.id()));
                    continue;
                }
                SleepingTitanManager.dust(
                        es,
                        "settle",
                        at(e.getKey(), q),
                        KinematicRig.clamp(wide / 9, 0.6, 3) * (felled ? 0.6 : 1),
                        TitanEngine.blockName(q.id()));
            }
        }
    }

    public String status(TitanPart p) {
        return !running
                ? "dying"
                : settling
                        ? "turning into world blocks"
                        : String.format(
                                "falling %.2f blocks/tick for %d ticks", -p.vy, p.fallTicks);
    }

    public void rubble() {
        Runnable t = then;
        then = null;
        lay = true;
        if (t != null) SafeExecutor.on(w, t);
    }

    public void founded() {
        handOver(null);
        all.remove(this);
        TitanEngine.log("TICKS " + name + ": " + meter.close());
    }

    static int fractures;
    private boolean pruning;
    private final Map<Long, Integer> woodColumns = new HashMap<>();
    private TitanPart.Cell stem;
    private int tallest;

    private boolean crushBranch(TitanPart p, RubbleBodySimulator.Body b) {
        if (pruning) return true;
        List<TitanPart.Cell> wood = cells.get(b);
        if (stem == null)
            for (TitanPart.Cell c : wood) {
                if (DebrisSnapshotManager.sort(c.id()) != DebrisSnapshotManager.WOOD) continue;
                int h = woodColumns.merge(TitanShape.key(c.x(), 0, c.z()), 1, Integer::sum);
                if (h > tallest) {
                    tallest = h;
                    stem = c;
                }
            }
        if (stem == null || tallest < 3) return false;
        List<TitanPart.Cell> failed = new ArrayList<>();
        for (int i = 0; i < b.support.length; i++) {
            if (b.support[i] <= 0) continue;
            TitanPart.Cell c = wood.get(i);
            if (DebrisSnapshotManager.sort(c.id()) != DebrisSnapshotManager.WOOD) continue;
            double reach = Math.hypot(c.x() - stem.x(), c.z() - stem.z());
            int height = woodColumns.get(TitanShape.key(c.x(), 0, c.z()));
            boolean twig = BreakMaterial.of(c.id()) == BreakMaterial.BRANCH;
            if (reach < 1 || !twig && (reach < 1.5 || height * 2 >= tallest)) continue;
            int section = twig ? 1 : Math.max(1, height / 2);
            if (BreakMaterial.bends(b.support[i], reach, section)) failed.add(c);
        }
        if (failed.isEmpty()) return false;
        pruning = true;
        SafeExecutor.on(
                w,
                () -> {
                    try {
                        if (!all.contains(this)
                                || p.grid == null
                                || p.state != State.FALLING
                                || bodies.get(p) != b) return;
                        List<TitanPart.Cell> left = new ArrayList<>(wood);
                        for (TitanPart.Cell c : failed)
                            if (DebrisSnapshotManager.splinter(p, c)) left.remove(c);
                        if (left.size() == wood.size() || left.isEmpty()) return;
                        r.bodies.remove(b);
                        cells.remove(b);
                        make(p, left);
                        RubbleBodySimulator.Body next = bodies.get(p);
                        next.place(p.pivot, p.pos, p.rot);
                        next.w.set(b.w);
                        next.v.set(b.w).cross(new Vector3d(next.x).sub(b.x)).add(b.v);
                        r.changedSupport();
                        TitanEngine.log(
                                "BRANCH CRUSH "
                                        + p.name
                                        + " lost="
                                        + (wood.size() - left.size())
                                        + " wood="
                                        + left.size());
                        SleepingTitanManager.dust(
                                w.getEntityStore().getStore(),
                                "splinters",
                                at(p, failed.get(0)),
                                0.65,
                                TitanEngine.blockName(failed.get(0).id()));
                    } finally {
                        pruning = false;
                    }
                });
        return true;
    }

    private boolean fracture(TitanPart p, RubbleBodySimulator.Body b) {
        if (ticks < 10 || p.name.contains("clash_chip") || p.name.contains("dtv2_crust"))
            return false;
        boolean byTitan = "titan".equals(b.hitOther);
        boolean groundedUnderfoot =
                byTitan
                        && p.blocks.size() <= 36
                        && (b.touching || b.hit >= 2.2)
                        && b.v.length() < 4.0
                        && ticks >= 18;
        boolean hardLateSlam = !byTitan && ticks >= 24 && p.blocks.size() <= 32 && b.hit >= 7.5;
        if (groundedUnderfoot || hardLateSlam) {
            List<TitanPart.Cell> mat = cells.get(b);
            if (mat == null || mat.isEmpty()) return false;
            settling = true;
            Store<EntityStore> es = w.getEntityStore().getStore();
            SafeExecutor.on(
                    w,
                    () -> {
                        int maxShards =
                                BlockEntityPool.recommendedBurstCap(w, Math.min(24, mat.size()));
                        int stride = Math.max(1, mat.size() / Math.max(1, maxShards));
                        int spawned = 0;
                        Vector3d tmp = new Vector3d();
                        for (int i = 0; i < mat.size() && spawned < maxShards; i += stride) {
                            TitanPart.Cell c = mat.get(i);
                            String key = TitanEngine.blockName(c.id());
                            if (key == null || key.isEmpty()) continue;
                            tmp.set(
                                    c.x() + 0.5 - p.pivot.x,
                                    c.y() + 0.5 - p.pivot.y,
                                    c.z() + 0.5 - p.pivot.z);
                            p.rot.transform(tmp).add(p.pos);
                            Vector3d outV = new Vector3d(tmp).sub(b.hitAt != null ? b.hitAt : b.x);
                            outV.y = 0;
                            if (outV.lengthSquared() > 1e-4)
                                outV.normalize().mul(3.4 + TitanEngine.rng.nextDouble() * 3.8);
                            outV.add(
                                    b.v.x * 0.45,
                                    Math.max(1.2, Math.abs(b.v.y) * 0.30 + 1.6),
                                    b.v.z * 0.45);
                            Vector3d spin =
                                    new Vector3d(
                                            (TitanEngine.rng.nextDouble() - 0.5) * 7.0,
                                            (TitanEngine.rng.nextDouble() - 0.5) * 7.0,
                                            (TitanEngine.rng.nextDouble() - 0.5) * 7.0);
                            boolean fullStone = spawned < 12;
                            float sc =
                                    fullStone
                                            ? 1.0f
                                            : (0.60f + TitanEngine.rng.nextFloat() * 0.25f);
                            BlockEntityPool.spawn(
                                    w,
                                    es,
                                    key,
                                    c.id(),
                                    tmp,
                                    new Quaterniond(p.rot),
                                    outV,
                                    spin,
                                    sc,
                                    fullStone);
                            spawned++;
                        }
                        SleepingTitanManager.dust(
                                es, "tear", p.pos, 0.85, TitanEngine.blockName(mat.get(0).id()));
                        p.state = State.SETTLED;
                        p.settledInfo = "shattered into Tier-2 rubble";
                        TitanEngine.removePart(p);
                        bodies.remove(p);
                        all.remove(this);
                        meter.close();
                    });
            return true;
        }
        if (ticks < 18
                || p.name.startsWith("brokenF")
                || (p.name.startsWith("dtv2_") && p.blocks.size() < 75)) return false;
        if (!ChunkGridBudget.canStartFractureSplit(w)) return false;
        List<TitanPart.Cell> material = cells.get(b);
        Vector3d strike = b.q.transformInverse(new Vector3d(b.hitAt).sub(b.x)).add(b.com);
        double energy = 0, weight = 0, woodWeight = 0;
        for (TitanPart.Cell c : material) {
            double d = strike.distanceSquared(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
            double w = 1 / ((1 + d) * (1 + d));
            energy += w * BreakMaterial.of(c.id()).energy();
            if (DebrisSnapshotManager.sort(c.id()) == DebrisSnapshotManager.WOOD) woodWeight += w;
            weight += w;
        }
        if (weight <= 0) return false;
        long site =
                TitanShape.key(
                        (int) Math.floor(strike.x),
                        (int) Math.floor(strike.y),
                        (int) Math.floor(strike.z));
        double crushBonus = byTitan ? (b.touching ? 28.0 : 14.0) + b.hit * 6.5 : 0.0;
        double incident = 0.5 * b.hit * b.hit + crushBonus, localStrength = energy / weight;
        double fatigue = damage.getOrDefault(site, 0.0);
        if (incident >= localStrength * 0.25 && ticks - lastBlow > 3) {
            lastBlow = ticks;
            damage.put(site, Math.min(localStrength * 0.55, fatigue + 0.12 * incident));
        }
        if (incident + fatigue < localStrength) return false;
        boolean wood = woodWeight > weight * 0.5;
        Vector3d normal = b.q.transform(new Vector3d(b.axis));
        double cut =
                KinematicRig.clamp(
                        normal.dot(new Vector3d(b.hitAt).sub(b.x)) * 0.5,
                        -b.length * 0.18,
                        b.length * 0.18);
        List<TitanPart.Cell> left = new ArrayList<>(), right = new ArrayList<>();
        Vector3d local = new Vector3d();
        for (TitanPart.Cell c : p.blocks) {
            if (p.blockAt(c.x(), c.y(), c.z()) != c.id()) continue;
            local.set(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5).sub(b.com);
            double seam =
                    (wood ? 0.42 : 0.71)
                            * (Math.sin(c.x() * 1.63 + c.y() * 0.7)
                                    + Math.sin(c.z() * 1.51 - c.y() * 0.46));
            (local.dot(b.axis) < cut + seam ? left : right).add(c);
        }
        Map<Long, BreakMaterial> side = new HashMap<>();
        int other = 0, bonds = 0;
        double resistance = 0;
        for (TitanPart.Cell c : left)
            if (structural(c))
                side.put(TitanShape.key(c.x(), c.y(), c.z()), BreakMaterial.of(c.id()));
        if (side.isEmpty()) return false;
        for (TitanPart.Cell c : right)
            if (structural(c)) {
                other++;
                for (int[] d : FACES) {
                    BreakMaterial a =
                            side.get(TitanShape.key(c.x() + d[0], c.y() + d[1], c.z() + d[2]));
                    if (a == null) continue;
                    bonds++;
                    resistance += Math.min(a.energy(), BreakMaterial.of(c.id()).energy());
                }
            }
        if (other == 0 || bonds == 0 || (incident + fatigue) * bonds < resistance) return false;
        boolean hardBrittle = !wood && (incident + fatigue) >= localStrength * 1.35;
        List<List<TitanPart.Cell>> pieces = shatterPieces(left, right, strike, !wood, hardBrittle);
        {
            List<List<TitanPart.Cell>> cleaned = new ArrayList<>(pieces.size());
            for (List<TitanPart.Cell> pc : pieces) {
                List<TitanPart.Cell> solidPiece = pruneSkinnyTwigs(pc);
                if (solidPiece.size() >= 6) cleaned.add(solidPiece);
            }
            if (cleaned.size() >= 2) pieces = cleaned;
            else return false;
        }
        if (p.name.contains("clash_chip")) return false;
        int nearby = DestructibleTerrain.countNearbyGrids(w, b.hitAt);
        if (nearby + pieces.size() - 1 >= DestructibleTerrain.MAX_TOTAL_GRIDS - 3) {
            return false;
        }
        if (!DebrisSnapshotManager.admitDebris(pieces.size())) {
            return false;
        }
        double remain =
                Math.max(
                        0.15,
                        1.0
                                - resistance
                                        / Math.max(1.0, (incident + fatigue) * Math.max(1, bonds)));
        double speedScale = Math.sqrt(remain);
        List<List<TitanPart.Cell>> finalPieces = pieces;
        settling = true;
        SafeExecutor.on(
                w,
                () -> {
                    if (!all.contains(this) || p.state != State.FALLING || p.grid == null) return;
                    int n1 = 0, nSmall = 0, nLarge = 0;
                    StringBuilder sizes = new StringBuilder();
                    for (List<TitanPart.Cell> pc : finalPieces) {
                        if (sizes.length() > 0) sizes.append('+');
                        sizes.append(pc.size());
                        if (pc.size() == 1) n1++;
                        else if (pc.size() <= 5) nSmall++;
                        else nLarge++;
                    }
                    TitanEngine.log(
                            "FRACTURE "
                                    + p.name
                                    + " impact="
                                    + Math.round(b.hit)
                                    + " pieces="
                                    + finalPieces.size()
                                    + " sizes="
                                    + sizes
                                    + " single="
                                    + n1
                                    + " small="
                                    + nSmall
                                    + " large="
                                    + nLarge
                                    + " remain="
                                    + Math.round(remain * 100)
                                    + "% against="
                                    + (b.hitOther == null ? "ground" : b.hitOther)
                                    + " at="
                                    + TitanEngine.formatVector(b.hitAt));
                    var store = w.getEntityStore().getStore();
                    int chips = Math.min(9, 2 + (int) (b.hit / 8));
                    for (int i = 0; i < chips; i++) {
                        TitanPart.Cell c = material.get(i * material.size() / chips);
                        Vector3d point = at(p, c);
                        point.fma(cut - normal.dot(new Vector3d(point).sub(b.x)), normal);
                        SleepingTitanManager.dust(
                                store,
                                wood ? "splinters" : "tear",
                                point,
                                0.82,
                                TitanEngine.blockName(c.id()));
                    }
                    splitStarted = ticks;
                    pendingShards = finalPieces.size();
                    for (int i = 0; i < finalPieces.size(); i++) {
                        List<TitanPart.Cell> pc = finalPieces.get(i);
                        Vector3d cAvg = new Vector3d();
                        for (TitanPart.Cell c : pc) cAvg.add(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
                        cAvg.div(pc.size()).sub(b.com);
                        Vector3d out = b.q.transform(new Vector3d(cAvg));
                        if (out.lengthSquared() < 1e-4)
                            out.set(i % 2 == 0 ? normal : new Vector3d(normal).negate());
                        else out.normalize();
                        shard(p, b, pc, out, speedScale);
                    }
                });
        return true;
    }

    private void cancelSplit() {
        for (TitanPart shard : preparing)
            if (TitanEngine.parts.contains(shard)) {
                shard.state = State.SETTLED;
                TitanEngine.removePart(shard);
                TitanEngine.parts.remove(shard);
            }
        preparing.clear();
        splitStarted = pendingShards = 0;
        settling = false;
    }

    private void shard(
            TitanPart p,
            RubbleBodySimulator.Body source,
            List<TitanPart.Cell> map,
            Vector3d outward,
            double speedScale) {
        ChunkGridBudget.recordFractureSplit();
        Vector3d pos = new Vector3d(p.pos).fma(0.08, outward);
        TitanPart staged =
                TitanEngine.createPart(
                        w,
                        w.getEntityStore().getStore(),
                        "brokenF" + (++fractures) + "_" + p.name,
                        map,
                        null,
                        null,
                        p.pivot,
                        List.of(),
                        "elite",
                        pos,
                        new Quaterniond(p.rot),
                        null,
                        null,
                        TitanEngine::log,
                        q -> {
                            if (!all.contains(this)
                                    || splitStarted == 0
                                    || map.stream()
                                            .anyMatch(c ->
                                                    q.blockAt(c.x(), c.y(), c.z()) != c.id())) {
                                cancelSplit();
                                return;
                            }
                            if (--pendingShards > 0) return;
                            for (TitanPart ready : preparing) {
                                DebrisPhysicsManager next = felled(w, ready, host, r.surface);
                                next.generation = generation + 1;
                                RubbleBodySimulator.Body child = next.body(ready);
                                if (child == null) return;
                                Vector3d arm = new Vector3d(child.x).sub(source.x);
                                child.v.set(source.w).cross(arm).add(source.v).mul(speedScale);
                                child.w.set(source.w).mul(speedScale);
                            }
                            preparing.clear();
                            splitStarted = 0;
                            held = "fractured on impact";
                            hold = 1;
                        });
        if (staged != null) preparing.add(staged);
    }

    private void takeAway(String why) {
        all.remove(this);
        if (!owed.isEmpty()) SafeExecutor.on(w, () -> handOver(null));
        TitanEngine.log(
                "TICKS "
                        + name
                        + (settling ? ", turning into blocks: " : ", falling: ")
                        + meter.close());
        for (TitanPart p : members)
            if (p.state != State.SETTLED) {
                p.state = State.SETTLED;
                p.settledInfo = why;
                if (p.grid != null) TitanEngine.removePart(p);
            }
    }

    private void settle() {
        Store<EntityStore> es = w.getEntityStore().getStore();
        drop(es, 1 << 30, 30);
        cloud(es);
        List<RubbleBodySimulator.Body> lying = new ArrayList<>(r.bodies);
        double steep = 0;
        if (stem != null && tallest >= 5 && lying.size() == 1) {
            double tilt =
                    Math.asin(
                            Math.min(
                                    1,
                                    Math.abs(lying.get(0).q.transform(new Vector3d(0, 1, 0)).y)));
            TitanEngine.log(
                    "STEM REST "
                            + name
                            + " height="
                            + tallest
                            + " angle="
                            + Math.round(Math.toDegrees(tilt)));
        }
        for (RubbleBodySimulator.Body b : lying) if (b.isLong()) steep = Math.max(steep, b.rise());
        TitanEngine.log(
                String.format(
                        "REST: %s, %d piece(s) lie still after %.1f s, steepest long piece %.0f"
                                + " degrees%s",
                        name, lying.size(), r.time, steep, r.tooLong() ? " (took too long)" : ""));
        TitanEngine.log("TICKS " + name + ", falling: " + meter.close());
        meter = TitanEngine.meter();
        int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE},
                b = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        Map<Long, int[]> columns = new HashMap<>();
        CompletableFuture.supplyAsync(
                        () -> {
                            List<List<RubbleBodySimulator.Cell>> l = new ArrayList<>();
                            for (RubbleBodySimulator.Body o : lying)
                                l.add(
                                        (felled || o.n <= 400)
                                                ? RubbleBodySimulator.debrisCells(o)
                                                : RubbleBodySimulator.cells(o));
                            for (List<RubbleBodySimulator.Cell> q : l)
                                for (RubbleBodySimulator.Cell c : q) {
                                    int[] v = {c.x, c.y, c.z};
                                    for (int i = 0; i < 3; i++) {
                                        a[i] = Math.min(a[i], v[i]);
                                        b[i] = Math.max(b[i], v[i]);
                                    }
                                    int[] y =
                                            columns.computeIfAbsent(
                                                    TitanShape.key(c.x, 0, c.z),
                                                    k -> new int[] {c.x, c.z, c.y, c.y});
                                    y[2] = Math.min(y[2], c.y);
                                    y[3] = Math.max(y[3], c.y);
                                }
                            return l;
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((l, err) -> {
                            if (!all.contains(this)) return;
                            if (err != null) {
                                TitanEngine.log("SETTLE: " + name + " failed: " + err);
                                takeAway("failed");
                                return;
                            }
                            if (columns.isEmpty()) {
                                takeAway("no blocks left");
                                return;
                            }
                            a[1] -= RubbleBodySimulator.BELOW;
                            SleepingTitanManager.loaded(
                                    w,
                                    a,
                                    b,
                                    () -> {
                                        if (all.contains(this))
                                            read(l, new ArrayList<>(columns.values()));
                                    });
                        }),
                        w);
    }

    private void read(List<List<RubbleBodySimulator.Cell>> l, List<int[]> columns) {
        Set<Long> full = new HashSet<>();
        for (int from = 0; from < columns.size(); from += 200) {
            List<int[]> some = columns.subList(from, Math.min(columns.size(), from + 200));
            int units = 0;
            for (int[] c : some) units += c[3] - c[2] + 32;
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(units, SleepingTitanManager.readsPerTick),
                    "reading the ground",
                    () -> {
                        at = Long.MIN_VALUE;
                        for (int[] c : some)
                            for (int y = c[3] + (felled ? 8 : 0);
                                    y >= c[2] - RubbleBodySimulator.BELOW;
                                    y--) {
                                int id = block(c[0], y, c[1]);
                                if (!(id != 0 && (id == Integer.MIN_VALUE || !plant(id))
                                        || y >= c[2]
                                                && SleepingTitanManager.inBody(w, c[0], y, c[1])))
                                    continue;
                                full.add(TitanShape.key(c[0], y, c[1]));
                                if (y < c[2]) break;
                            }
                    });
        }
        int[] lost = new int[2];
        TitanEngine.later(
                w,
                1,
                () ->
                        CompletableFuture.supplyAsync(
                                        () -> {
                                            RubbleBodySimulator.Solid g =
                                                    (x, y, z) ->
                                                            full.contains(TitanShape.key(x, y, z));
                                            land = g;
                                            if (felled)
                                                for (var group : l) {
                                                    int rise = 0;
                                                    while (rise < 8) {
                                                        boolean blocked = false;
                                                        for (var cell : group)
                                                            if (g.at(
                                                                    cell.x,
                                                                    cell.y + rise,
                                                                    cell.z)) {
                                                                blocked = true;
                                                                break;
                                                            }
                                                        if (!blocked) break;
                                                        rise++;
                                                    }
                                                    for (var cell : group) cell.y += rise;
                                                }
                                            List<RubbleBodySimulator.Cell> heap =
                                                    RubbleBodySimulator.heap(l, g, lost);
                                            for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e :
                                                    bodies.entrySet())
                                                if (e.getKey().room != null)
                                                    room(heap, e.getKey(), e.getValue(), g);
                                            keepOre(heap);
                                            all0 = new ArrayList<>(heap);
                                            all0.addAll(stones);
                                            all0.sort(java.util.Comparator.comparingInt(c -> c.y));
                                            filled0 = new HashSet<>();
                                            for (RubbleBodySimulator.Cell c : all0)
                                                filled0.add(c.key());
                                            try {
                                                green = greens(all0);
                                            } catch (RuntimeException e) {
                                                TitanEngine.log(
                                                        "SETTLE: "
                                                                + name
                                                                + ": its plants could not be worked"
                                                                + " out: "
                                                                + e);
                                            }
                                            return heap;
                                        })
                                .whenCompleteAsync(
                                        SafeExecutor.done((heap, err) -> {
                                            if (!all.contains(this)) return;
                                            if (err != null) {
                                                TitanEngine.log(
                                                        "SETTLE: " + name + " failed: " + err);
                                                takeAway("failed");
                                                return;
                                            }
                                            place(lost);
                                        }),
                                        w));
    }

    private final List<String> owed = new ArrayList<>();
    @Nullable private Ref<EntityStore> killer;
    private final Vector3d died = new Vector3d();

    public void owe(String item, @Nullable Ref<EntityStore> by) {
        owed.add(item);
        killer = by;
        died.set(members.isEmpty() ? new Vector3d() : members.get(0).pos);
    }

    private void handOver(@Nullable Set<Long> heap) {
        if (owed.isEmpty()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d at = null;
        String where = "in its chamber";
        if (heap != null) {
            Vector3d mid = new Vector3d();
            for (long q : hollow) mid.add(TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q));
            if (!hollow.isEmpty()) mid.div(hollow.size());
            double best = 1e9;
            for (long q : hollow) {
                int x = TitanShape.kx(q), y = TitanShape.ky(q), z = TitanShape.kz(q);
                double d = mid.distance(x, y, z);
                if (d < best
                        && !heap.contains(q)
                        && heap.contains(TitanShape.key(x, y - 1, z))
                        && TitanEngine.worldBlock(w, x, y, z) == 0
                        && TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y - 1, z))) {
                    best = d;
                    at = new Vector3d(x + 0.5, y + 0.3, z + 0.5);
                }
            }
            if (at == null) {
                long top = Long.MIN_VALUE;
                int high = Integer.MIN_VALUE;
                for (long q : heap)
                    if (TitanShape.ky(q) > high) {
                        high = TitanShape.ky(q);
                        top = q;
                    }
                if (top != Long.MIN_VALUE) {
                    at =
                            new Vector3d(
                                    TitanShape.kx(top) + 0.5, high + 1.3, TitanShape.kz(top) + 0.5);
                    where = "on top of the heap";
                }
            }
        }
        if (at == null) {
            com.hypixel.hytale.server.core.modules.entity.component.TransformComponent t =
                    killer != null && killer.isValid() && killer.getStore() == es
                            ? es.getComponent(
                                    killer,
                                    com.hypixel.hytale.server.core.modules.entity.component
                                            .TransformComponent.getComponentType())
                            : null;
            double h =
                    TitanEngine.groundTop(
                            w,
                            (int) Math.floor(died.x),
                            (int) Math.floor(died.z),
                            (int) died.y + 40,
                            (int) died.y - 120);
            if (t != null) {
                at = new Vector3d(t.getPosition()).add(0, 1, 0);
                where = "beside whoever killed it";
            } else {
                at = Double.isNaN(h) ? new Vector3d(died) : new Vector3d(died.x, h + 0.5, died.z);
                where = "where it died";
            }
        }
        for (String item : new ArrayList<>(owed))
            try {
                for (var d :
                        com.hypixel.hytale.server.core.modules.entity.item.ItemComponent
                                .generateItemDrops(
                                        es,
                                        List.of(
                                                new com.hypixel.hytale.server.core.inventory
                                                        .ItemStack(item, 1)),
                                        at,
                                        new com.hypixel.hytale.math.vector.Rotation3f()))
                    if (d != null) es.addEntity(d, com.hypixel.hytale.component.AddReason.SPAWN);
                owed.remove(item);
                TitanEngine.log(
                        "HEART "
                                + name
                                + ": 1 "
                                + item
                                + " lies "
                                + where
                                + " at "
                                + TitanEngine.formatVector(at));
            } catch (RuntimeException e) {
                TitanEngine.log(
                        "HEART " + name + ": " + item + " could not be dropped (" + e + ")");
            }
    }

    private final Set<Long> hollow = new HashSet<>();
    private boolean looted;

    private void room(
            List<RubbleBodySimulator.Cell> heap,
            TitanPart p,
            RubbleBodySimulator.Body b,
            RubbleBodySimulator.Solid g) {
        List<int[]> at = new ArrayList<>();
        for (TitanPart.Cell c : cells.get(b)) at.add(new int[] {c.x(), c.y(), c.z()});
        Set<Long> air = new HashSet<>(p.room.air);
        for (Vector3i c : p.heart) air.add(TitanShape.key(c.x, c.y, c.z));
        hollow.addAll(RubbleBodySimulator.hollow(heap, b, air, at));
        Set<Long> ore = new HashSet<>();
        for (RubbleBodySimulator.Cell c : heap)
            if (OreDistribution.is(cells.get(c.b).get(c.of).id())) ore.add(c.key());
        List<RubbleBodySimulator.Cell> way = new ArrayList<>();
        int size = hollow.size(),
                dug =
                        RubbleBodySimulator.wayOut(
                                heap,
                                hollow,
                                g,
                                ore,
                                RubbleBodySimulator.where(heap, b, p.room.thin, at),
                                way);
        way.removeIf(c -> OreDistribution.is(cells.get(c.b).get(c.of).id()));
        stones = way;
        TitanEngine.log(
                "SETTLE: "
                        + name
                        + ": the heart chamber is still "
                        + size
                        + " blocks of air ("
                        + p.room.air.size()
                        + " in life), "
                        + (dug < 0
                                ? "no way in on foot"
                                : dug == 0
                                        ? "open by itself"
                                        : "opens once " + dug + " blocks have crumbled"));
    }

    private void keepOre(List<RubbleBodySimulator.Cell> heap) {
        Map<RubbleBodySimulator.Body, java.util.Set<Integer>> ore = new IdentityHashMap<>();
        for (Map.Entry<RubbleBodySimulator.Body, List<TitanPart.Cell>> e : cells.entrySet()) {
            java.util.Set<Integer> s = new java.util.TreeSet<>();
            for (int i = 0; i < e.getValue().size(); i++)
                if (OreDistribution.is(e.getValue().get(i).id())) s.add(i);
            if (!s.isEmpty() && bodies.containsValue(e.getKey())) ore.put(e.getKey(), s);
        }
        int all = ore.values().stream().mapToInt(java.util.Set::size).sum();
        if (all > 0)
            TitanEngine.log(
                    "SETTLE: " + name + ": " + all + " ore and gems in the pieces that fell");
        for (Map.Entry<RubbleBodySimulator.Body, java.util.Set<Integer>> e : ore.entrySet()) {
            List<int[]> at = new ArrayList<>();
            for (TitanPart.Cell c : cells.get(e.getKey())) at.add(new int[] {c.x(), c.y(), c.z()});
            int no = RubbleBodySimulator.keep(heap, e.getKey(), at, e.getValue(), ore, hollow);
            if (no > 0) TitanEngine.log("SETTLE: " + name + ": no place for " + no + " ore blocks");
        }
    }

    private List<RubbleBodySimulator.Cell> all0 = List.of();
    private Set<Long> filled0 = Set.of();
    private static final Map<Integer, Boolean> plants =
            new java.util.concurrent.ConcurrentHashMap<>();

    static boolean plant(int id) {
        return plants.computeIfAbsent(id, i -> TitanEngine.blockName(i).startsWith("Plant_"));
    }

    private void place(int[] lost) {
        List<RubbleBodySimulator.Cell> heap = all0;
        if (kept(heap)) {
            splinters("no block may stay where it lies");
            return;
        }
        Map<RubbleBodySimulator.Body, TitanPart> part = new IdentityHashMap<>();
        Map<RubbleBodySimulator.Body, Integer> quarter = new IdentityHashMap<>();
        for (Map.Entry<TitanPart, RubbleBodySimulator.Body> e : bodies.entrySet()) {
            part.put(e.getValue(), e.getKey());
            quarter.put(e.getValue(), upright(e.getValue().q));
        }
        int[] n = new int[3];
        SafeExecutor.on(w, () -> cloud(w.getEntityStore().getStore()));
        Set<Long> filled = filled0;
        Map<PlayerRef, Vector3d> moved = new IdentityHashMap<>();
        List<int[]> rock = new ArrayList<>(), ore = new ArrayList<>();
        int[] kept = new int[1];
        TitanEngine.later(w, 1, () -> moved.putAll(out(filled, false)));
        for (int from = 0; from < heap.size(); from += 200) {
            List<RubbleBodySimulator.Cell> some =
                    heap.subList(from, Math.min(heap.size(), from + 200));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(some.size(), SleepingTitanManager.blocksPerTick),
                    "placing its blocks",
                    () -> {
                        List<Vector3d> people = new ArrayList<>();
                        for (PlayerRef p : w.getPlayerRefs())
                            if (p.getTransform() != null)
                                people.add(
                                        new Vector3d(
                                                moved.getOrDefault(
                                                        p, p.getTransform().getPosition())));
                        for (RubbleBodySimulator.Cell c : some) {
                            TitanPart.Cell of = cells.get(c.b).get(c.of);
                            TitanPart p = part.get(c.b);
                            if (p != null
                                    && p.sectionAt(of.x(), of.y(), of.z()) != null
                                    && p.blockAt(of.x(), of.y(), of.z()) == 0) {
                                n[2]++;
                                continue;
                            }
                            boolean someone = false;
                            for (Vector3d v : people)
                                someone |=
                                        Math.abs(v.x - c.x - 0.5) < 0.85
                                                && Math.abs(v.z - c.z - 0.5) < 0.85
                                                && c.y + 1 > v.y
                                                && c.y < v.y + 1.9;
                            int now = TitanEngine.worldBlock(w, c.x, c.y, c.z);
                            if (host != null && host.state == State.HOVER && host.walker != null)
                                someone |=
                                        host.walker.occupiesBlock(c.x + 0.5, c.y + 0.5, c.z + 0.5);
                            if (someone || now != 0 && (now == Integer.MIN_VALUE || !plant(now))) {
                                boolean relocated = false;
                                if (now != Integer.MIN_VALUE) {
                                    for (int rad = 1; rad <= 3 && !relocated; rad++) {
                                        for (int dy = 0; dy <= 2 && !relocated; dy++) {
                                            for (int dx = -rad; dx <= rad && !relocated; dx++) {
                                                for (int dz = -rad; dz <= rad && !relocated; dz++) {
                                                    if (Math.max(Math.abs(dx), Math.abs(dz)) != rad
                                                            && dy == 0) continue;
                                                    int nx = c.x + dx, ny = c.y + dy, nz = c.z + dz;
                                                    int cur = TitanEngine.worldBlock(w, nx, ny, nz);
                                                    if (cur != 0 && !plant(cur)) continue;
                                                    int below =
                                                            TitanEngine.worldBlock(
                                                                    w, nx, ny - 1, nz);
                                                    if (below <= 0 || !TitanEngine.isSolid(below))
                                                        continue;
                                                    boolean hitSomeone = false;
                                                    for (Vector3d v : people)
                                                        hitSomeone |=
                                                                Math.abs(v.x - nx - 0.5) < 0.85
                                                                        && Math.abs(v.z - nz - 0.5)
                                                                                < 0.85
                                                                        && ny + 1 > v.y
                                                                        && ny < v.y + 1.9;
                                                    if (host != null
                                                            && host.state == State.HOVER
                                                            && host.walker != null)
                                                        hitSomeone |=
                                                                host.walker.occupiesBlock(
                                                                        nx + 0.5, ny + 0.5,
                                                                        nz + 0.5);
                                                    if (hitSomeone) continue;
                                                    c.x = nx;
                                                    c.y = ny;
                                                    c.z = nz;
                                                    relocated = true;
                                                }
                                            }
                                        }
                                    }
                                }
                                if (!relocated) {
                                    n[1]++;
                                    if (OreDistribution.is(of.id()))
                                        ore.add(new int[] {c.x, c.y, c.z, of.id()});
                                    continue;
                                }
                            }
                            int q = quarter.get(c.b);
                            boolean put =
                                    BlockReleaseQueue.set(
                                            w,
                                            c.x,
                                            c.y,
                                            c.z,
                                            -1,
                                            of.id(),
                                            felled
                                                            && DebrisSnapshotManager.sort(of.id())
                                                                    == DebrisSnapshotManager.WOOD
                                                    ? log(of.rot(), c.b.q)
                                                    : q < 0 ? 0 : SleeperRecord.turn(of.rot(), q),
                                            0,
                                            BlockReleaseQueue.SILENT);
                            n[put ? 0 : 1]++;
                            if (OreDistribution.is(of.id())) {
                                if (put) kept[0]++;
                                else ore.add(new int[] {c.x, c.y, c.z, of.id()});
                            } else if (put) rock.add(new int[] {c.x, c.y, c.z, of.id()});
                            if (put) {
                                rubble.computeIfAbsent(w, k -> new HashMap<>())
                                        .put(c.key(), of.id());
                                JoltPhysicsWorld.markDirty(w, c.x, c.y, c.z);
                            }
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    for (int[] c : ore) {
                        int[] to = null;
                        double best = 1e18;
                        for (int[] o : rock) {
                            double x = o[0] - c[0],
                                    y = o[1] - c[1],
                                    z = o[2] - c[2],
                                    d = x * x + y * y + z * z;
                            if (d < best) {
                                best = d;
                                to = o;
                            }
                        }
                        if (to == null
                                || !BlockReleaseQueue.set(
                                        w,
                                        to[0],
                                        to[1],
                                        to[2],
                                        to[3],
                                        c[3],
                                        0,
                                        0,
                                        BlockReleaseQueue.SILENT)) {
                            TitanEngine.log(
                                    "SETTLE: "
                                            + name
                                            + ": "
                                            + TitanEngine.blockName(c[3])
                                            + " found no place");
                            continue;
                        }
                        rock.remove(to);
                        kept[0]++;
                        rubble.computeIfAbsent(w, k -> new HashMap<>())
                                .put(TitanShape.key(to[0], to[1], to[2]), c[3]);
                        JoltPhysicsWorld.markDirty(w, to[0], to[1], to[2]);
                    }
                });
        int[] bare = new int[1], stand = new int[1];
        for (int from = 0; from < green.size(); from += 300) {
            List<Green> some = green.subList(from, Math.min(green.size(), from + 300));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(some.size(), SleepingTitanManager.blocksPerTick),
                    "setting its plants",
                    () -> stand[0] += plants(some, bare));
        }
        TitanEngine.later(
                w,
                1,
                "the last of its heap",
                () -> {
                    if (stand[0] + bare[0] > 0)
                        TitanEngine.log(
                                "SETTLE: "
                                        + name
                                        + ": "
                                        + stand[0]
                                        + " bushes and small corals stand on it again, "
                                        + bare[0]
                                        + " had no place");
                    String how =
                            String.format(
                                    "%d blocks placed, %d left out, %d mined off before, %d"
                                        + " overlapping or in the ground, %d without ground, %d ore"
                                        + " and gems kept",
                                    n[0], n[1], n[2], lost[0], lost[1], kept[0]);
                    TitanEngine.log("SETTLE: " + name + " -> world blocks: " + how);
                    out(filled, true);
                    if (!stones.isEmpty()) crumbles.add(new Crumble(w, name, stones, r.scale));
                    pockets(heap, filled);
                    handOver(filled);
                    for (TitanPart p : members)
                        if (p.parent == null
                                && p.walker != null
                                && p.walker.loot() != null
                                && !looted) {
                            looted = true;
                            String[] l = p.walker.loot();
                            TitanEngine.log(
                                    "LOOT "
                                            + name
                                            + ": "
                                            + TitanLootTable.leave(
                                                    w, name, l[0], l[1], hollow, filled));
                        }
                    held = "settled: " + how;
                    hold = (int) KinematicRig.clamp(5 + n[0] / 1500.0, 6, 15);
                    for (TitanPart p : members)
                        if (p.state == State.FALLING) p.pos.add(0.015, -0.02, 0.015);
                });
    }

    static final Map<World, Map<Long, Integer>> rubble = new java.util.WeakHashMap<>();
}
