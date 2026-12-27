package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.block.BlockEntity;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealthSection;
import com.hypixel.hytale.server.core.modules.time.TimeResource;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.RubbleBodySimulator;
import com.kingtalon23.titans.shape.TerrainSkin;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

final class WakeSequenceRunner implements TitanPart.Moved {
    static final int CARRY_MAX = 20000;

    private enum Phase {
        THINK,
        SPAWN,
        UP,
        REST
    }

    final World w;
    final SleeperRecord s;
    private final Consumer<String> reply;
    private final int gen = SleepingTitanManager.generation;
    private final long t0 = System.nanoTime();
    private final Vector3d origin;
    private final int initialSurfaceY;
    private volatile Phase phase = Phase.THINK;
    private TitanRiseSequence k;
    private TitanShape g;
    private TitanRiseSequence.Box ground, box;
    private int[] id;
    private short[] turned;
    private final Map<Integer, Integer> filler = new HashMap<>();
    private final List<Integer> extras = new ArrayList<>();
    private List<TitanSpawner.Built> built;
    private final Set<Integer> carried = new HashSet<>();
    private TitanRiseSequence.Solved up;

    private static final class Clod {
        final int tick;
        final List<int[]> cells;
        final Vector3d mid;
        TitanPart part;
        boolean launched;

        Clod(int tick, List<int[]> cells) {
            this.tick = tick;
            this.cells = cells;
            this.mid = new Vector3d();
            for (int[] c : cells) this.mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            this.mid.div(cells.size());
        }
    }

    private final List<Integer> first = new ArrayList<>();
    private int[] order, due;
    private final List<Clod> clods = new ArrayList<>();
    private final List<int[]> cracks = new ArrayList<>();
    private final StringBuilder note = new StringBuilder();
    private String problem;
    private Map<String, long[]> whole;
    private TitanPart root;
    private Map<String, KinematicRig.Bone> bones;
    private final List<TitanPart> limbs = new ArrayList<>();
    private final List<Map.Entry<TitanPart, TitanRiseSequence.Slab>> riding = new ArrayList<>();
    private double t;
    private int next, clodIdx, crack, beat, broken, late, held;
    private TitanEngine.Meter meter;
    private long since;
    private boolean stands, clearing;

    WakeSequenceRunner(World w, SleeperRecord s, Consumer<String> reply) {
        this.w = w;
        this.s = s;
        this.reply = reply;
        origin = new Vector3d(s.ox, s.oy, s.oz);
        initialSurfaceY = s.oy;
    }

    private boolean dead() {
        return gen != SleepingTitanManager.generation;
    }

    private void say(String m) {
        TitanEngine.log("wake " + s.name + ": " + m);
        reply.accept(s.name + ": " + m);
    }

    private void refuse(String why) {
        if (s.natural && !stands && root == null) {
            TitanEngine.log(
                    "wake " + s.name + ": WakeRun fallback (" + why + ") -> NaturalWake.erupt");
            SleepingTitanManager.runs.remove(this);
            s.oy = initialSurfaceY;
            NaturalWake.erupt(w, s, "natural terrain wake (" + why + ")", reply);
            return;
        }
        say("stays asleep: " + why);
        s.busy = false;
        s.stirs = false;
        s.retry =
                SleepingTitanManager.clock
                        + (why.contains("not loaded")
                                        || why.contains("body")
                                        || why.startsWith("failed")
                                ? 300
                                : 9000);
        SleepingTitanManager.runs.remove(this);
    }

    private int wx(int i) {
        return s.wx(ground.x(i), ground.z(i));
    }

    private int wy(int i) {
        return s.oy + ground.y(i);
    }

    private int wz(int i) {
        return s.wz(ground.x(i), ground.z(i));
    }

    private String place(int i) {
        return wx(i) + " " + wy(i) + " " + wz(i);
    }

    boolean covers(int x, int y, int z) {
        if (phase != Phase.UP || box == null) return false;
        int i = box.at(s.mx(x, z), y - s.oy, s.mz(x, z));
        return i >= 0 && box.last[i] >= (int) t;
    }

    void begin() {
        String no = SleepingTitanManager.forbidden(w, s);
        TitanSkin skin = TitanSkin.find(s.skin == null ? null : s.skin.replace("_live", ""));
        if (no == null && TitanSpecies.of(s.type) == null) no = "there is no kind " + s.type;
        if (no == null && skin == null) no = "its skin " + s.skin + " is gone";
        if (no != null) {
            refuse(no);
            return;
        }
        if (s.natural) {
            int[] reach = HillFormation.reach(s.scale);
            s.x0 = -reach[0];
            s.z0 = -reach[1];
            s.nx = reach[0] * 2 + 1;
            s.nz = reach[1] + reach[2] + 1;
            int wide = Math.max(reach[0], Math.max(reach[1], reach[2])) + 4;
            SleepingTitanManager.loaded(
                    w,
                    new int[] {s.ox - wide, Math.max(4, initialSurfaceY - 32), s.oz - wide},
                    new int[] {s.ox + wide, Math.min(250, initialSurfaceY + 24), s.oz + wide},
                    () -> {
                        if (dead()) return;
                        TitanSkin liveSkin =
                                TerrainSkin.fromWorld(
                                        w, skin, s.ox, initialSurfaceY, s.oz, s.scale);
                        int[] raw = new int[s.nx * s.nz];
                        List<Integer> mid = new ArrayList<>();
                        for (int z = 0; z < s.nz; z++)
                            for (int x = 0; x < s.nx; x++) {
                                int wx = s.wx(x + s.x0, z + s.z0), wz = s.wz(x + s.x0, z + s.z0);
                                double h =
                                        TitanEngine.groundTop(
                                                w,
                                                wx,
                                                wz,
                                                initialSurfaceY + 28,
                                                initialSurfaceY - 28);
                                int hi = Double.isNaN(h) ? initialSurfaceY : (int) Math.floor(h);
                                raw[z * s.nx + x] = hi;
                                if (Math.abs(x + s.x0) <= 20 * s.scale
                                        && z + s.z0 >= -18 * s.scale
                                        && z + s.z0 <= 34 * s.scale) mid.add(hi);
                            }
                        Collections.sort(mid);
                        int middle = mid.isEmpty() ? initialSurfaceY : mid.get(mid.size() / 2);
                        CompletableFuture.runAsync(
                                        () -> {
                                            g =
                                                    TitanSpecies.of(s.type)
                                                            .grow()
                                                            .of(liveSkin, s.seed, s.scale, s.cls);
                                            k =
                                                    g.kind.wakes()
                                                            .of(
                                                                    g,
                                                                    s.hill > 0
                                                                            ? s.hill
                                                                            : TitanRiseSequence
                                                                                    .hillHeight);
                                            ground = k.box();
                                        })
                                .whenCompleteAsync(
                                        SafeExecutor.done((r, err) -> {
                                            if (dead()) return;
                                            if (err != null) {
                                                refuse("failed: " + err);
                                                return;
                                            }
                                            s.oy = middle - k.level;
                                            origin.set(s.ox, s.oy, s.oz);
                                            s.base = new int[raw.length];
                                            s.top = new int[raw.length];
                                            for (int i = 0; i < raw.length; i++) {
                                                s.base[i] = raw[i] - s.oy;
                                                s.top[i] = s.base[i] + 1;
                                            }
                                            int n = ground.kind.length;
                                            id = new int[n];
                                            turned = new short[n];
                                            look();
                                        }),
                                        w);
                    });
            return;
        }
        int surfY =
                s.base != null && s.base.length > 0
                        ? s.oy + s.base[s.base.length / 2]
                        : initialSurfaceY;
        TitanSkin liveSkin = TerrainSkin.fromWorld(w, skin, s.ox, surfY, s.oz, s.scale);
        CompletableFuture.runAsync(
                        () -> {
                            g = TitanSpecies.of(s.type).grow().of(liveSkin, s.seed, s.scale, s.cls);
                            k =
                                    g.kind.wakes()
                                            .of(
                                                    g,
                                                    s.hill > 0
                                                            ? s.hill
                                                            : TitanRiseSequence.hillHeight);
                            ground = k.box();
                        })
                .whenCompleteAsync(
                        SafeExecutor.done((r, err) -> {
                            if (dead()) return;
                            if (err != null) {
                                refuse("failed: " + err);
                                return;
                            }
                            int n = ground.kind.length;
                            id = new int[n];
                            turned = new short[n];
                            SleepingTitanManager.loaded(
                                    w,
                                    new int[] {wx(0), wy(0) - SleepingTitanManager.UNDER, wz(0)},
                                    new int[] {wx(n - 1), wy(n - 1), wz(n - 1)},
                                    this::look);
                        }),
                        w);
    }

    private void look() {
        if (dead()) return;
        Map<Integer, Byte> kinds = new HashMap<>();
        int step = ground.nx * 8;
        for (int from = 0; from < id.length; from += step) {
            int a = from, b = Math.min(id.length, from + step);
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(b - a, SleepingTitanManager.readsPerTick),
                    () -> {
                        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                        for (int i = a; i < b; i++) {
                            int x = wx(i), y = wy(i), z = wz(i);
                            if (!eye.at(x, y, z)) {
                                id[i] = -1;
                                ground.kind[i] = 1;
                                continue;
                            }
                            int v = eye.blocks.get(x, y, z);
                            if (v == 0) continue;
                            id[i] = v;
                            ground.kind[i] =
                                    kinds.computeIfAbsent(
                                            v, q -> (byte) (TitanEngine.isSolid(q) ? 1 : 2));
                            turned[i] = (short) eye.blocks.getRotationIndex(x, y, z);
                            int f = eye.blocks.getFiller(x, y, z);
                            if (f != 0) filler.put(i, f);
                            if (eye.extra(x, y, z)) extras.add(i);
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (dead()) return;
                    CompletableFuture.runAsync(this::think)
                            .whenCompleteAsync(
                                    SafeExecutor.done((r, err) -> {
                                        if (dead()) return;
                                        if (err != null) {
                                            StringWriter trace = new StringWriter();
                                            err.printStackTrace(new PrintWriter(trace));
                                            TitanEngine.log(trace.toString());
                                            refuse("failed: " + err);
                                        } else if (problem != null) refuse(problem);
                                        else under();
                                    }),
                                    w);
                });
    }

    private void think() {
        built =
                TitanSpawner.build(
                        g,
                        note,
                        all -> {
                            whole = ActiveTitanStore.cells(all);
                            int was = RestingBedController.hurt(s, all);
                            if (was > 0)
                                note.append(", ")
                                        .append(was)
                                        .append(" blocks of it were lost before it went to sleep");
                            dress(all.get(0));
                        });
        if (problem != null) return;
        Map<String, Set<Long>> cells = new HashMap<>();
        for (TitanSpawner.Built b : built) {
            Set<Long> c = new HashSet<>();
            for (long q : b.cells.keySet()) {
                Byte v = b.src.vox.get(q);
                if (v != null && (v == TitanShape.COVER || v == TitanShape.VINE)) continue;
                int i =
                        b.src.parent == null
                                ? ground.at(TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q))
                                : -1;
                if (i >= 0 && carried.contains(i) && ground.kind[i] == 2) continue;
                c.add(q);
            }
            cells.put(b.src.name, c);
        }
        Set<Long> torso = built.get(0).cells.keySet();
        carried.removeIf(
                i -> !torso.contains(TitanShape.key(ground.x(i), ground.y(i), ground.z(i))));
        Set<Integer> special = new HashSet<>(extras);
        up =
                k.up(
                        (x, z, near) -> {
                            int c = s.col((int) Math.floor(x), (int) Math.floor(z));
                            return c < 0
                                    ? Double.NaN
                                    : ground.top(
                                            x, z, s.base[c] - 1, s.base[c] - (int) (6 * s.scale));
                        },
                        ground,
                        cells,
                        i -> {
                            int c = s.col(ground.x(i), ground.z(i));
                            int lo = c < 0 ? 0 : (s.natural ? s.base[c] - 2 : s.base[c]);
                            int hi = c < 0 ? 0 : (s.natural ? s.base[c] : s.top[c]);
                            return c >= 0
                                    && id[i] > 0
                                    && ground.y(i) >= lo
                                    && ground.y(i) < hi
                                    && !carried.contains(i)
                                    && !special.contains(i)
                                    && !filler.containsKey(i);
                        },
                        SleepingTitanManager.breakAhead,
                        (int) Math.round(SleepingTitanManager.slabs * Math.min(2, s.scale)));
        if (up.plan.problem != null) {
            problem = up.plan.problem;
            return;
        }
        if (k.rough > 0)
            note.append(", the ground has changed or is bad: it gets up the rough way ")
                    .append(k.rough);
        box = up.box;
        schedule();
        if (problem == null) {
            comesOut();
            crackPlan();
        }
    }

    private void schedule() {
        Set<Integer> slab = new HashSet<>();
        for (TitanRiseSequence.Slab b : up.slabs)
            for (int[] c : b.cells) slab.add(ground.at(c[0], c[1], c[2]));
        int[] surfY = new int[ground.nx * ground.nz];
        java.util.Arrays.fill(surfY, Integer.MIN_VALUE);
        for (int i = 0; i < id.length; i++) {
            if (id[i] > 0 && ground.kind[i] == 1) {
                int col = (ground.x(i) - ground.x0) + (ground.z(i) - ground.z0) * ground.nx;
                if (ground.y(i) > surfY[col]) surfY[col] = ground.y(i);
            }
        }
        Map<Integer, Integer> crustDue = new HashMap<>();
        int n = up.plan.frames.length + 60, cap = SleepingTitanManager.blocksPerTick * 9 / 10;
        for (int i = 0; i < id.length; i++) {
            if (id[i] <= 0 || slab.contains(i) || carried.contains(i) || ground.kind[i] != 1)
                continue;
            int at = box.breaks(i, SleepingTitanManager.breakAhead);
            if (at <= 0) continue;
            int col = (ground.x(i) - ground.x0) + (ground.z(i) - ground.z0) * ground.nx;
            if (ground.y(i) >= surfY[col] - 2
                    && TitanEngine.isSolid(id[i])
                    && DebrisSnapshotManager.sort(id[i]) != DebrisSnapshotManager.LEAF) {
                crustDue.put(i, Math.min(at, n - 1));
            }
        }
        Set<Integer> flung = new HashSet<>();
        if (!crustDue.isEmpty()) {
            List<Integer> seeds = new ArrayList<>(crustDue.keySet());
            seeds.sort(java.util.Comparator.comparingInt(crustDue::get));
            Set<Integer> vis = new HashSet<>(crustDue.size() * 2);
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            List<Clod> builtClods = new ArrayList<>();
            for (int seed : seeds) {
                if (!vis.add(seed)) continue;
                int seedAt = crustDue.get(seed), minAt = seedAt;
                int minX = ground.x(seed),
                        maxX = minX,
                        minY = ground.y(seed),
                        maxY = minY,
                        minZ = ground.z(seed),
                        maxZ = minZ;
                List<Integer> idxList = new ArrayList<>();
                ArrayDeque<Integer> qBfs = new ArrayDeque<>();
                qBfs.add(seed);
                while (!qBfs.isEmpty() && idxList.size() < 36) {
                    int cur = qBfs.poll();
                    idxList.add(cur);
                    int cat = crustDue.get(cur);
                    if (cat < minAt) minAt = cat;
                    int cx = ground.x(cur), cy = ground.y(cur), cz = ground.z(cur);
                    for (int[] d : dirs) {
                        int nx = cx + d[0], ny = cy + d[1], nz = cz + d[2];
                        int nb = ground.at(nx, ny, nz);
                        if (nb < 0 || !crustDue.containsKey(nb)) continue;
                        if (Math.abs(crustDue.get(nb) - seedAt) > 18) continue;
                        int nMinX = Math.min(minX, nx), nMaxX = Math.max(maxX, nx);
                        int nMinY = Math.min(minY, ny), nMaxY = Math.max(maxY, ny);
                        int nMinZ = Math.min(minZ, nz), nMaxZ = Math.max(maxZ, nz);
                        if (nMaxX - nMinX > 5 || nMaxY - nMinY > 3 || nMaxZ - nMinZ > 5) continue;
                        if (vis.add(nb)) {
                            minX = nMinX;
                            maxX = nMaxX;
                            minY = nMinY;
                            maxY = nMaxY;
                            minZ = nMinZ;
                            maxZ = nMaxZ;
                            qBfs.add(nb);
                        }
                    }
                }
                if (idxList.size() >= 5) {
                    List<int[]> cells = new ArrayList<>(idxList.size());
                    for (int ci : idxList) {
                        cells.add(new int[] {wx(ci), wy(ci), wz(ci), id[ci]});
                    }
                    builtClods.add(new Clod(Math.max(1, minAt - 2), cells));
                }
            }
            builtClods.sort((a, b) -> {
                double da = Math.hypot(a.mid.x - s.ox, a.mid.z - s.oz);
                double db = Math.hypot(b.mid.x - s.ox, b.mid.z - s.oz);
                return Double.compare(db, da);
            });
            List<Clod> picked = new ArrayList<>();
            for (Clod cl : builtClods) {
                if (picked.size() >= 16) break;
                boolean tooClose = false;
                for (Clod prev : picked) {
                    if (prev.mid.distance(cl.mid) < 6.5 * s.scale) {
                        tooClose = true;
                        break;
                    }
                }
                if (!tooClose) picked.add(cl);
            }
            for (Clod cl : builtClods) {
                if (picked.size() >= 16) break;
                if (!picked.contains(cl)) picked.add(cl);
            }
            picked.sort(java.util.Comparator.comparingInt(a -> a.tick));
            clods.addAll(picked);
            for (Clod cl : clods) {
                for (int[] c : cl.cells) {
                    int ci = ground.at(s.mx(c[0], c[2]), c[1] - s.oy, s.mz(c[0], c[2]));
                    if (ci >= 0) flung.add(ci);
                }
            }
        }
        List<List<Integer>> when = new ArrayList<>();
        for (int i = 0; i < n; i++) when.add(new ArrayList<>());
        for (int i = 0; i < id.length; i++) {
            if (id[i] == 0 || slab.contains(i) || flung.contains(i)) continue;
            int at = carried.contains(i) ? 0 : box.breaks(i, SleepingTitanManager.breakAhead);
            if (at < 0) continue;
            if (id[i] < 0) {
                problem = "the ground at " + place(i) + " is not loaded";
                return;
            }
            if (at == 0) first.add(i);
            else when.get(Math.min(at, n - 1)).add(i);
        }
        for (int i = n - 1; i > 0; i--) {
            List<Integer> l = when.get(i);
            if (l.size() <= cap) continue;
            List<Integer> over = l.subList(cap, l.size());
            (i == 1 ? first : when.get(i - 1)).addAll(over);
            over.clear();
        }
        int sum = 0, j = 0;
        for (List<Integer> l : when) sum += l.size();
        order = new int[sum];
        due = new int[sum];
        for (int i = 0; i < n; i++)
            for (int c : when.get(i)) {
                order[j] = c;
                due[j++] = i;
            }
        first.sort((a, b) -> ground.y(b) - ground.y(a));
    }

    private record Out(int tick, Vector3d at) {}

    private final List<Out> outs = new ArrayList<>();
    private final List<Vector3d> back = new ArrayList<>();

    private void comesOut() {
        double[][] fr = up.plan.frames;
        Vector3d p = new Vector3d();
        for (KinematicRig.Limb l : k.body().limbs()) {
            KinematicRig.Bone b = l.end != null ? l.end : l.lower;
            Vector3d tip = l.end != null ? new Vector3d(0, 0, l.toe) : new Vector3d(l.b);
            for (int f = 0; f < fr.length; f++) {
                TitanRiseSequence.read(fr[f], fr[f], 0, g.parts, k.bones);
                b.rot.transform(p.set(tip)).add(b.pos);
                int c = s.col((int) Math.floor(p.x), (int) Math.floor(p.z));
                if (c < 0 || p.y < s.top[c] + 0.5) continue;
                outs.add(new Out(f, new Vector3d(p.x, s.top[c], p.z)));
                break;
            }
        }
        TitanShape.V j = g.joint(g.parts.get(0));
        Map<Long, Integer> high = new HashMap<>();
        for (long q : built.get(0).cells.keySet())
            high.merge(
                    TitanShape.key(TitanShape.kx(q), 0, TitanShape.kz(q)),
                    TitanShape.ky(q),
                    Math::max);
        for (Map.Entry<Long, Integer> e : high.entrySet())
            back.add(
                    new Vector3d(
                            TitanShape.kx(e.getKey()) + 0.5 - j.x(),
                            e.getValue() + 1 - j.y(),
                            TitanShape.kz(e.getKey()) + 0.5 - j.z()));
    }

    private void crackPlan() {
        k.sleep();
        List<Vector3d> joints = new ArrayList<>();
        for (Map.Entry<String, KinematicRig.Bone> e : k.bones.entrySet())
            if (e.getKey().endsWith("_upper") || e.getKey().equals("head"))
                joints.add(new Vector3d(e.getValue().pos));
        List<Integer> skin = new ArrayList<>();
        int plane = ground.nx * ground.nz;
        for (int c : order)
            if (ground.kind[c] == 1
                    && c + plane < id.length
                    && ground.kind[c + plane] != 1
                    && s.col(ground.x(c), ground.z(c)) >= 0) skin.add(c);
        Collections.shuffle(skin, new Random(s.seed));
        double far = 1;
        List<double[]> d = new ArrayList<>();
        for (int c : skin.subList(0, Math.min(skin.size(), CRACKS))) {
            double best = 1e9;
            for (Vector3d v : joints)
                best = Math.min(best, v.distance(ground.x(c), ground.y(c), ground.z(c)));
            d.add(new double[] {c, best});
            far = Math.max(far, best);
        }
        for (double[] v : d)
            cracks.add(
                    new int[] {
                        (int) v[0],
                        (int)
                                Math.round(
                                        KinematicRig.lerp(
                                                up.plan.stirEnds * 0.3,
                                                up.plan.crackEnds,
                                                v[1] / far))
                    });
        for (Out o : outs)
            for (int c : skin) {
                double q = o.at.distance(ground.x(c), ground.y(c), ground.z(c)) / s.scale;
                if (q < 9)
                    cracks.add(
                            new int[] {
                                c,
                                Math.max(0, (int) Math.round(o.tick - swell() * (1 - 0.8 * q / 9)))
                            });
            }
        cracks.sort((a, b) -> a[1] - b[1]);
    }

    private static final int CRACKS = 2400;

    private double swell() {
        return 1.1 * Math.sqrt(s.scale) * TitanRiseSequence.TPS;
    }

    private void dress(TitanSpawner.Built b) {
        Set<Long> own = new HashSet<>(b.cells.keySet());
        int placed = 0,
                gone = 0,
                back = (4 - s.quarter) % 4,
                ax = Integer.MAX_VALUE,
                bx = Integer.MIN_VALUE,
                az = ax,
                bz = bx;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (long q : own) {
            int x = TitanShape.kx(q),
                    y = TitanShape.ky(q),
                    z = TitanShape.kz(q),
                    c = s.col(x, z),
                    i = ground.at(x, y, z);
            ax = Math.min(ax, x);
            bx = Math.max(bx, x);
            az = Math.min(az, z);
            bz = Math.max(bz, z);
            if (c < 0 || i < 0 || y < (s.natural ? s.base[c] - 2 : s.base[c])) continue;
            placed++;
            if (id[i] > 0) {
                take(b, q, i, back);
                queue.add(i);
                continue;
            }
            if (s.natural) continue;
            gone++;
            Byte v = b.src.vox.get(q);
            if (v == null || v != TitanShape.HEART && !b.src.ball.contains(q)) b.cells.remove(q);
        }
        if (gone > placed * 0.6) note.append(", most of its hill is gone");
        int room = (int) (4 * s.scale), plane = ground.nx * ground.nz, more = 0;
        int[][] step = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        while (!queue.isEmpty()) {
            int i = queue.poll();
            boolean mine = own.contains(TitanShape.key(ground.x(i), ground.y(i), ground.z(i)));
            for (int[] d : step) {
                if (mine && d[1] != 1) continue;
                int x = ground.x(i) + d[0],
                        y = ground.y(i) + d[1],
                        z = ground.z(i) + d[2],
                        o = ground.at(x, y, z),
                        c = s.col(x, z);
                long q = TitanShape.key(x, y, z);
                if (o < 0
                        || c < 0
                        || id[o] <= 0
                        || own.contains(q)
                        || carried.contains(o)
                        || y < s.top[c]
                        || x < ax - room
                        || x > bx + room
                        || z < az - room
                        || z > bz + room) continue;
                if (ground.kind[o] == 2 && !carried.contains(o - plane)) continue;
                if (++more > CARRY_MAX) {
                    note.append(", carries only ")
                            .append(CARRY_MAX)
                            .append(" blocks of what stands on it");
                    return;
                }
                take(b, q, o, back);
                queue.add(o);
            }
        }
        note.append(", mined off its back ")
                .append(gone)
                .append(", built or grown on it ")
                .append(more);
    }

    private void take(TitanSpawner.Built b, long q, int i, int back) {
        b.cells.put(
                q,
                new int[] {
                    id[i],
                    SleeperRecord.turn(turned[i], back),
                    SleeperRecord.turnFiller(filler.getOrDefault(i, 0), back)
                });
        carried.add(i);
    }

    private void under() {
        Map<Long, Integer> low = new HashMap<>();
        for (List<Integer> l :
                List.of(
                        first,
                        new java.util.AbstractList<Integer>() {
                            public Integer get(int i) {
                                return order[i];
                            }

                            public int size() {
                                return order.length;
                            }
                        }))
            for (int i : l)
                if (id[i] > 0)
                    low.merge(TitanShape.key(ground.x(i), 0, ground.z(i)), ground.y(i), Math::min);
        List<Map.Entry<Long, Integer>> all = new ArrayList<>(low.entrySet());
        int[] thin = {0, 0, 0, 0, 0};
        for (int from = 0; from < all.size(); from += 500) {
            List<Map.Entry<Long, Integer>> some =
                    all.subList(from, Math.min(all.size(), from + 500));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(
                            some.size() * SleepingTitanManager.UNDER,
                            SleepingTitanManager.readsPerTick),
                    () -> {
                        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                        for (Map.Entry<Long, Integer> e : some) {
                            int x = TitanShape.kx(e.getKey()),
                                    z = TitanShape.kz(e.getKey()),
                                    a = s.wx(x, z),
                                    b = s.wz(x, z),
                                    y = s.oy + e.getValue();
                            int cx = Math.max(s.x0, Math.min(s.x0 + s.nx - 1, x)),
                                    cz = Math.max(s.z0, Math.min(s.z0 + s.nz - 1, z));
                            y = Math.min(y, s.oy + s.base[s.col(cx, cz)]);
                            if (SleepingTitanManager.solidUnder(eye, a, y, b)
                                    >= SleepingTitanManager.groundLeft) continue;
                            if (y <= SleepingTitanManager.UNDER) thin[4]++;
                            if (thin[0]++ == 0) {
                                thin[1] = a;
                                thin[2] = y;
                                thin[3] = b;
                            }
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (dead()) return;
                    if (thin[0] > SleepingTitanManager.mayBeThin(all.size()) && thin[4] == 0)
                        note.append(", breaks through into what is hollow under it at ")
                                .append(thin[0])
                                .append(" columns");
                    if (thin[4] > SleepingTitanManager.mayBeThin(all.size()))
                        refuse(
                                String.format(
                                        "the ground is too thin, it would dig through: fewer than"
                                                + " %d solid blocks would be left under %d of %d"
                                                + " columns (first at %d %d %d)",
                                        SleepingTitanManager.groundLeft,
                                        thin[0],
                                        all.size(),
                                        thin[1],
                                        thin[2],
                                        thin[3]));
                    else launch();
                });
    }

    private void launch() {
        Set<Integer> kinds = new HashSet<>();
        for (int i : first) kinds.add(id[i]);
        for (int i : order) kinds.add(id[i]);
        String no = SleepingTitanManager.unbreakable(w, kinds);
        if (no != null) {
            refuse(no);
            return;
        }
        meter = TitanEngine.meter();
        phase = Phase.SPAWN;
        say(
                String.format(
                        "%s, %s scale %.2f: worked out in %.1f s (%d tries, ground left under hands"
                            + " and feet at least %.0f%%), %.1f s of motion, %d world blocks break,"
                            + " %d slabs, %d carried%s",
                        g.cls,
                        s.skin,
                        s.scale,
                        (System.nanoTime() - t0) / 1e9,
                        up.tries,
                        up.support * 100,
                        up.plan.frames.length / (double) TitanRiseSequence.TPS,
                        first.size() + order.length,
                        up.slabs.size(),
                        carried.size(),
                        note));
        TitanRiseSequence.read(up.plan.frames[0], up.plan.frames[0], 0, g.parts, k.bones);
        int tint = g.skin.tint != null ? g.skin.tint : TitanEngine.worldTint(w, s.ox, s.oz);
        Store<EntityStore> es = w.getEntityStore().getStore();
        Map<String, TitanPart> made =
                TitanSpawner.assemble(
                        w,
                        es,
                        s.name,
                        g,
                        built,
                        origin,
                        s.rot(),
                        tint,
                        (x, z) -> TitanEngine.worldTint(w, s.wx(x, z), s.wz(x, z)),
                        k.bones,
                        reply,
                        () -> ready(es));
        root = made.get(g.parts.get(0).name);
        if (root == null) {
            meter.close();
            refuse("its body could not be made");
            return;
        }
        limbs.addAll(made.values());
        bones = TitanEngine.giveWalker(root, g);
        if (bones == null) {
            meter.close();
            drop();
            refuse("its body is not whole");
            return;
        }
        root.waking = this;
        since = SleepingTitanManager.clock;
    }

    private void drop() {
        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
            if (TitanEngine.root(p) == root) {
                TitanEngine.removePart(p);
                TitanEngine.parts.remove(p);
            }
        for (Clod cl : clods)
            if (cl.part != null && !cl.launched) {
                TitanEngine.removePart(cl.part);
                TitanEngine.parts.remove(cl.part);
                cl.part = null;
            }
        root.waking = null;
    }

    private void ready(Store<EntityStore> es) {
        if (dead() || root == null || root.waking != this) return;
        stands = true;
        since = SleepingTitanManager.clock;
        for (TitanPart p : limbs) ActiveTitanStore.grown(g, p, whole);
        RestingBedController.lacks(w, root, limbs, s);
        int moved = 0;
        for (int i : extras)
            if (carried.contains(i))
                try {
                    if (move(i)) moved++;
                } catch (RuntimeException e) {
                    TitanEngine.log(
                            "wake "
                                    + s.name
                                    + ": the contents at "
                                    + place(i)
                                    + " could not move: "
                                    + e);
                }
        if (moved > 0)
            TitanEngine.log(
                    "wake " + s.name + ": contents of " + moved + " block(s) moved onto its back");
        int[] left = {1};
        int n = 0;
        Vector3d wakeSpot = new Vector3d(s.ox, s.oy, s.oz);
        for (TitanRiseSequence.Slab b : up.slabs) {
            if (ChunkGridBudget.availableDebrisSlots(w, wakeSpot) <= 0) break;
            List<int[]> cells = new ArrayList<>();
            for (int[] c : b.cells)
                cells.add(new int[] {s.wx(c[0], c[2]), s.oy + c[1], s.wz(c[0], c[2])});
            TitanPart holder = root;
            if (b.holder != null && !b.holder.equals(g.parts.get(0).name)) {
                for (TitanPart lp : limbs)
                    if (lp.name.endsWith("." + b.holder)) {
                        holder = lp;
                        break;
                    }
            }
            left[0]++;
            TitanPart p =
                    BlockReleaseQueue.tear(
                            w,
                            es,
                            s.name + ".slab" + (++n),
                            cells,
                            holder,
                            false,
                            m -> {},
                            done -> {
                                if (--left[0] == 0) clearOut();
                            });
            if (p == null) left[0]--;
            else riding.add(Map.entry(p, b));
        }
        int cn = 0;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        for (Clod cl : clods) {
            if (ChunkGridBudget.availableDebrisSlots(w, wakeSpot) <= 0) break;
            int ax = Integer.MAX_VALUE, ay = ax, az = ax;
            for (int[] c : cl.cells) {
                ax = Math.min(ax, c[0]);
                ay = Math.min(ay, c[1]);
                az = Math.min(az, c[2]);
            }
            List<TitanPart.Cell> map = new ArrayList<>(cl.cells.size());
            for (int[] c : cl.cells) {
                int rot =
                        eye.at(c[0], c[1], c[2])
                                ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                : 0;
                map.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
            }
            if (map.isEmpty()) continue;
            final int fax = ax, faz = az;
            left[0]++;
            TitanPart cp =
                    TitanEngine.createPart(
                            w,
                            es,
                            s.name + ".clod" + (++cn),
                            map,
                            null,
                            null,
                            new Vector3d(cl.mid).sub(ax, ay, az),
                            List.of(),
                            "elite",
                            new Vector3d(cl.mid),
                            new Quaterniond(),
                            null,
                            (x, z) -> TitanEngine.worldTint(w, fax + x, faz + z),
                            m -> {},
                            done -> {
                                if (--left[0] == 0) clearOut();
                            });
            if (cp == null) left[0]--;
            else cl.part = cp;
        }
        if (--left[0] == 0) clearOut();
    }

    private boolean move(int i) {
        int x = wx(i), y = wy(i), z = wz(i);
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        if (!eye.at(x, y, z) || eye.extras == null) return false;
        TitanSpawner.Built b = built.get(0);
        int lx = ground.x(i) - b.min[0], ly = ground.y(i) - b.min[1], lz = ground.z(i) - b.min[2];
        Ref<ChunkStore> to = root.sectionAt(lx, ly, lz);
        BlockComponentSection into =
                to == null
                        ? null
                        : to.getStore().getComponent(to, BlockComponentSection.getComponentType());
        if (into == null || root.blockAt(lx, ly, lz) != id[i]) return false;
        Store<ChunkStore> cs = eye.ref.getStore();
        Holder<ChunkStore> h = BlockEntity.takeBlockEntity(cs, eye.extras, x, y, z);
        if (h == null) return false;
        BlockType type = BlockType.getAssetMap().getAsset(id[i]);
        try {
            BlockEntity.setBlockEntity(
                    cs,
                    to,
                    into,
                    lx,
                    ly,
                    lz,
                    type,
                    SleeperRecord.turn(turned[i], (4 - s.quarter) % 4),
                    h);
            return true;
        } catch (RuntimeException e) {
            BlockEntity.setBlockEntity(cs, eye.ref, eye.extras, x, y, z, type, turned[i], h);
            throw e;
        }
    }

    private void clearOut() {
        if (clearing || dead()) return;
        clearing = true;
        if (s.heave != null) {
            s.heave.stop();
            s.heave = null;
        }
        double[] end = up.plan.frames[up.plan.frames.length - 1];
        Vector3d on = s.world(new Vector3d(end[0], end[1] - g.joint(g.parts.get(0)).y(), end[2])),
                face =
                        s.rot()
                                .mul(new Quaterniond(end[3], end[4], end[5], end[6]))
                                .transform(new Vector3d(0, 0, 1));
        ActiveTitanStore.registerSpawned(
                w, root, s.name, g, s, whole, on, Math.atan2(face.x, face.z));
        SleepingTitanManager.forget(w, s);
        int totalGrids = limbs.size() + riding.size() + clods.size();
        int totalSections = 0;
        for (TitanPart lp : limbs) totalSections += lp.sections.size();
        for (Map.Entry<TitanPart, TitanRiseSequence.Slab> e : riding)
            totalSections += e.getKey().sections.size();
        for (Clod cl : clods) if (cl.part != null) totalSections += cl.part.sections.size();
        long settleMs =
                Math.min(8500L, Math.max(2400L, 1400L + totalSections * 45L + totalGrids * 65L));
        TitanEngine.log(
                "wake "
                        + s.name
                        + ": preloading "
                        + totalGrids
                        + " grids ("
                        + totalSections
                        + " sections) for "
                        + settleMs
                        + " ms before wake");
        Vector3d midAt = new Vector3d(s.ox, s.oy + k.level, s.oz);
        for (int r = 1; r <= 2; r++) {
            final int ri = r;
            CompletableFuture.delayedExecutor(
                            (settleMs * ri) / 3L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .execute(() ->
                            SafeExecutor.on(
                                    w,
                                    () -> {
                                        if (dead() || !w.isAlive() || phase != Phase.SPAWN) return;
                                        Store<EntityStore> es = w.getEntityStore().getStore();
                                        CameraQuakeEffects.thump(
                                                es,
                                                s.name + "_pre" + ri,
                                                g.cls,
                                                "stir",
                                                midAt,
                                                0.35 + 0.15 * ri,
                                                null);
                                        SleepingTitanManager.hear(
                                                es, "stir", midAt, 0.55 + 0.15 * ri);
                                    }));
        }
        List<int[]> slabWorld = new ArrayList<>();
        for (TitanRiseSequence.Slab sl : up.slabs)
            for (int[] c : sl.cells) {
                int gi = ground.at(c[0], c[1], c[2]);
                if (gi >= 0 && id[gi] > 0)
                    slabWorld.add(new int[] {wx(gi), wy(gi), wz(gi), id[gi]});
            }
        for (Clod cl : clods) if (cl.part != null) slabWorld.addAll(cl.cells);
        CompletableFuture.delayedExecutor(settleMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                .execute(() ->
                        SafeExecutor.on(
                                w,
                                () -> {
                                    if (dead() || !w.isAlive()) return;
                                    for (int[] sw : slabWorld)
                                        if (BlockReleaseQueue.set(
                                                w,
                                                sw[0],
                                                sw[1],
                                                sw[2],
                                                sw[3],
                                                0,
                                                0,
                                                0,
                                                BlockReleaseQueue.SILENT)) broken++;
                                    for (int from = 0; from < first.size(); from += 100) {
                                        List<Integer> some =
                                                first.subList(
                                                        from, Math.min(first.size(), from + 100));
                                        TitanEngine.later(
                                                w,
                                                SleepingTitanManager.cost(
                                                        some.size(),
                                                        SleepingTitanManager.blocksPerTick),
                                                () -> {
                                                    for (int i : some)
                                                        if (BlockReleaseQueue.set(
                                                                w,
                                                                wx(i),
                                                                wy(i),
                                                                wz(i),
                                                                id[i],
                                                                0,
                                                                0,
                                                                0,
                                                                BlockReleaseQueue.SILENT
                                                                        | (carried.contains(i)
                                                                                ? 16
                                                                                : 0))) broken++;
                                                });
                                    }
                                    TitanEngine.later(
                                            w,
                                            1,
                                            () -> {
                                                if (dead()) return;
                                                phase = Phase.UP;
                                                Store<EntityStore> es =
                                                        w.getEntityStore().getStore();
                                                int plane = ground.nx * ground.nz,
                                                        emitted = 0,
                                                        step = Math.max(1, first.size() / 16);
                                                for (int idx = 0;
                                                        idx < first.size() && emitted < 14;
                                                        idx += step) {
                                                    int i = first.get(idx);
                                                    if (id[i] <= 0 || ground.kind[i] != 1) continue;
                                                    if (i + plane < id.length
                                                            && ground.kind[i + plane] == 1)
                                                        continue;
                                                    SleepingTitanManager.dust(
                                                            es,
                                                            "tear",
                                                            new Vector3d(
                                                                    wx(i) + 0.5,
                                                                    wy(i) + 0.5,
                                                                    wz(i) + 0.5),
                                                            0.75,
                                                            TitanEngine.blockName(id[i]));
                                                    emitted++;
                                                }
                                            });
                                }));
    }

    @Override
    public void pose(float dt) {
        if (dead()) return;
        if (phase != Phase.UP) {
            root.restRot.rotationY(-TitanEngine.swayYaw).mul(s.rot());
            root.localRot.identity();
            return;
        }
        if (root.dying != null || root.state != TitanPart.State.HOVER) {
            stop(false, "died while getting up");
            return;
        }
        int end = up.plan.frames.length - 1;
        double to = t + Math.min(dt, 0.1) * TitanRiseSequence.TPS;
        if (next < order.length && to > due[next] + SleepingTitanManager.breakAhead) {
            to = Math.max(t, due[next] + SleepingTitanManager.breakAhead);
            held++;
        }
        t = Math.min(to, end);
        int f = (int) t;
        for (TitanPart p : limbs)
            if (p != root && p.state != TitanPart.State.ATTACHED) {
                String n = p.name.substring(p.name.lastIndexOf('.') + 1),
                        side = n.lastIndexOf('_') < 0 ? n : n.substring(0, n.lastIndexOf('_'));
                boolean needed = k.needs(n);
                for (TitanRiseSequence.Plant q : up.plan.plants)
                    if (q.from() > 0 && q.to() >= f && q.bone().startsWith(side)) needed = true;
                if (needed) {
                    stop(true, "lost its " + n + " while getting up");
                    return;
                }
            }
        TitanRiseSequence.read(
                up.plan.frames[f], up.plan.frames[Math.min(f + 1, end)], t - f, g.parts, bones);
        KinematicRig.Bone b = bones.get(g.parts.get(0).name);
        Quaterniond turn = s.rot();
        turn.transform(root.pos.set(b.pos)).add(origin);
        root.restRot.rotationY(-TitanEngine.swayYaw).mul(turn).mul(b.rot);
        root.localRot.identity();
        riding.removeIf(e -> {
            TitanRiseSequence.Slab sl = e.getValue();
            if (f < sl.release) return false;
            double spd = (sl.onShake ? 0.24 : 0.16) * Math.sqrt(s.scale);
            Vector3d out =
                    turn.transform(new Vector3d(sl.out))
                            .mul(spd)
                            .add(0, sl.onShake ? 0.11 : 0.06, 0);
            TitanPart slabPart = e.getKey();
            BlockReleaseQueue.release(
                    slabPart,
                    out,
                    sl.onShake ? 2.6 : 1.5,
                    sl.onShake ? "shaken off" : "slides off");
            if (!sl.cells.isEmpty()) {
                Store<EntityStore> es = w.getEntityStore().getStore();
                int step = Math.max(1, sl.cells.size() / 4);
                for (int ci = 0; ci < sl.cells.size(); ci += step) {
                    int[] c = sl.cells.get(ci);
                    int gi = ground.at(c[0], c[1], c[2]);
                    String mat = gi >= 0 && id[gi] > 0 ? TitanEngine.blockName(id[gi]) : null;
                    SleepingTitanManager.dust(es, "tear", new Vector3d(slabPart.pos), 0.7, mat);
                }
            }
            return true;
        });
        if (t >= end) stop(true, "stands");
    }

    private void stop(boolean walks, String why) {
        phase = Phase.REST;
        for (Map.Entry<TitanPart, TitanRiseSequence.Slab> e : riding)
            BlockReleaseQueue.release(e.getKey(), new Vector3d(), 1, "left over");
        riding.clear();
        root.waking = null;
        if (!walks) {
            root.walker = null;
            next = order.length;
        } else {
            root.bed = bed();
            root.walker.started = false;
            root.walker.halt();
            if (s.woke != null) TitanCombatController.woken(w, root, s.woke);
        }
        say(
                String.format(
                        "%s after %.1f s | %s | %d world blocks gone, %d still to go, latest break"
                            + " %d tick(s) after its time, motion waited %d tick(s) for the ground",
                        why,
                        (System.nanoTime() - t0) / 1e9,
                        meter.close(),
                        broken,
                        order.length - next,
                        late,
                        held));
    }

    private RestingBedController bed() {
        Set<Integer> special = new HashSet<>(extras);
        List<int[]> l = new ArrayList<>();
        List<Integer> all = new ArrayList<>(first);
        for (TitanRiseSequence.Slab b : up.slabs)
            for (int[] c : b.cells) all.add(ground.at(c[0], c[1], c[2]));
        all.sort((a, b) -> ground.y(b) - ground.y(a));
        for (int i : all) keep(l, i, 0, special);
        for (int i = 0; i < order.length; i++) keep(l, order[i], due[i], special);
        return new RestingBedController(w, s, g, up.plan.frames, bones, l);
    }

    private void keep(List<int[]> l, int i, int at, Set<Integer> special) {
        if (i >= 0 && id[i] > 0 && !carried.contains(i) && !special.contains(i))
            l.add(new int[] {wx(i), wy(i), wz(i), id[i], turned[i], filler.getOrDefault(i, 0), at});
    }

    private int shown = -1;

    private Vector3d onHill() {
        if (s.top == null || s.base == null || s.top.length == 0)
            return new Vector3d(s.ox + 0.5, initialSurfaceY + 0.5, s.oz + 0.5);
        for (int n = 0; n < 40; n++) {
            int c = TitanEngine.rng.nextInt(s.top.length);
            if (s.top[c] - s.base[c] >= 3 * s.scale)
                return s.world(
                        new Vector3d(c % s.nx + s.x0 + 0.5, s.top[c] + 0.3, c / s.nx + s.z0 + 0.5));
        }
        return new Vector3d(s.ox + 0.5, initialSurfaceY + 0.5, s.oz + 0.5);
    }

    private void signs(Store<EntityStore> es, int f) {
        for (Out o : outs) {
            if (f == o.tick)
                SleepingTitanManager.effect(
                        es,
                        "burst",
                        s.world(o.at),
                        0.9,
                        s.scale,
                        s.name,
                        s.cls,
                        o.tick == outs.stream().mapToInt(Out::tick).min().orElse(0) ? 1 : 0,
                        root);
        }
    }

    void work() {
        if (dead()) return;
        long a = System.nanoTime();
        Store<EntityStore> es = w.getEntityStore().getStore();
        if (phase == Phase.THINK || phase == Phase.SPAWN) {
            if (SleepingTitanManager.clock % 24 == 0)
                SleepingTitanManager.effect(
                        es,
                        "stir",
                        s.world(new Vector3d(0, k == null ? 0 : k.level, 0)),
                        0.2,
                        s.scale,
                        s.name,
                        s.cls,
                        1,
                        root);
            if (phase == Phase.SPAWN && !clearing && SleepingTitanManager.clock - since > 900) {
                if (stands) clearOut();
                else {
                    meter.close();
                    drop();
                    refuse("its grids did not load within 30 s");
                }
            }
            return;
        }
        int f = (int) t, n = 0, dust = 0, plane = ground.nx * ground.nz;
        while (next < order.length
                && (due[next] <= f || phase == Phase.REST)
                && n < SleepingTitanManager.blocksPerTick) {
            int i = order[next];
            boolean topCell =
                    ground.kind[i] == 1 && (i + plane >= id.length || ground.kind[i + plane] != 1);
            if (phase == Phase.UP) late = Math.max(late, f - due[next]);
            boolean show =
                    dust < SleepingTitanManager.dustPerTick
                            && ground.kind[i] == 1
                            && (topCell || i % 23 == 0);
            if (BlockReleaseQueue.set(
                    w, wx(i), wy(i), wz(i), id[i], 0, 0, 0, show ? 0 : BlockReleaseQueue.SILENT)) {
                broken++;
                if (show) dust++;
            }
            next++;
            n++;
        }
        double q = Math.sqrt(s.scale);
        double surf = root != null && root.walker != null ? root.walker.surface() : Double.NaN;
        while (clodIdx < clods.size() && (clods.get(clodIdx).tick <= f || phase == Phase.REST)) {
            Clod cl = clods.get(clodIdx++);
            cl.launched = true;
            if (cl.part != null && cl.part.state == TitanPart.State.HOVER) {
                Vector3d outDir =
                        root != null
                                ? new Vector3d(cl.mid.x - root.pos.x, 0, cl.mid.z - root.pos.z)
                                : new Vector3d(1, 0, 0);
                if (outDir.lengthSquared() < 1e-3)
                    outDir.set(
                            TitanEngine.rng.nextDouble() - 0.5,
                            0,
                            TitanEngine.rng.nextDouble() - 0.5);
                outDir.normalize();
                Vector3d cv =
                        new Vector3d(
                                outDir.x * (10.0 + TitanEngine.rng.nextDouble() * 10.0) * q
                                        + (TitanEngine.rng.nextDouble() - 0.5) * 8.0 * q,
                                (28.0 + TitanEngine.rng.nextDouble() * 16.0) * q,
                                outDir.z * (10.0 + TitanEngine.rng.nextDouble() * 10.0) * q
                                        + (TitanEngine.rng.nextDouble() - 0.5) * 8.0 * q);
                double flat = Math.hypot(cv.x, cv.z),
                        sp = (2.6 + TitanEngine.rng.nextDouble() * 2.4) / q;
                Vector3d spin =
                        flat < 0.1
                                ? new Vector3d(0.6, 0, 0.6)
                                : new Vector3d(cv.z / flat * sp, 0, -cv.x / flat * sp);
                DebrisPhysicsManager fl = DebrisPhysicsManager.felled(w, cl.part, null, surf);
                if (fl.r != null) fl.r.spray = true;
                RubbleBodySimulator.Body b = fl.body(cl.part);
                if (b != null) {
                    b.v.set(cv);
                    b.w.set(spin);
                }
                SleepingTitanManager.dust(
                        es, "tear", cl.mid, 0.85 * q, TitanEngine.blockName(cl.cells.get(0)[3]));
            } else {
                for (int[] c : cl.cells)
                    if (BlockReleaseQueue.set(
                            w,
                            c[0],
                            c[1],
                            c[2],
                            c[3],
                            0,
                            0,
                            0,
                            dust++ < SleepingTitanManager.dustPerTick
                                    ? 0
                                    : BlockReleaseQueue.SILENT)) broken++;
            }
        }
        while (crack < cracks.size() && cracks.get(crack)[1] <= f) {
            int i = cracks.get(crack++)[0];
            Ref<ChunkStore> sec =
                    w.getChunkStore().getChunkSectionReferenceAtBlock(wx(i), wy(i), wz(i));
            BlockHealthSection h =
                    sec == null || !sec.isValid()
                            ? null
                            : sec.getStore()
                                    .getComponent(sec, BlockHealthSection.getComponentType());
            if (h == null || TitanEngine.worldBlock(w, wx(i), wy(i), wz(i)) != id[i]) continue;
            h.damage(
                    wx(i),
                    wy(i),
                    wz(i),
                    0.45f + (i % 5) * 0.1f,
                    es.getResource(TimeResource.getResourceType()).getNow());
        }
        while (beat < up.plan.beats.size() && up.plan.beats.get(beat).tick() <= f) {
            TitanRiseSequence.Beat b = up.plan.beats.get(beat++);
            if (!b.kind().equals("burst") || outs.isEmpty())
                SleepingTitanManager.effect(
                        es, b.kind(), s.world(b.at()), b.power(), s.scale, s.name, s.cls, 1, root);
        }
        if (phase == Phase.UP && f != shown) {
            shown = f;
            signs(es, f);
        }
        meter.work(System.nanoTime() - a);
        if (phase == Phase.REST && next >= order.length) {
            TitanEngine.log(
                    "wake " + s.name + ": crater finished, " + broken + " world blocks gone");
            SleepingTitanManager.runs.remove(this);
        }
    }
}
