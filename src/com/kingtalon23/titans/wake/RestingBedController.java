package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.block.BlockEntity;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

public final class RestingBedController implements TitanPart.Moved {
    static final List<RestingBedController> runs = new CopyOnWriteArrayList<>();

    private enum Phase {
        LIES,
        SINKS,
        RISES,
        FILLS,
        TURNS
    }

    final World w;
    final SleeperRecord s;
    private final TitanShape g;
    private final double[][] frames;
    private final Map<String, KinematicRig.Bone> bones;
    private final Vector3d origin;
    private final int[] x, y, z, id, filler, due;
    private final short[] turned;
    private int open;
    @Nullable public Vector3d stand;
    public double yaw, ground;

    private Phase phase = Phase.LIES;
    private TitanPart root;
    private double[] from;
    private int start, gen;
    private double u, t;
    private boolean anyway;
    private int filled, changed, held;
    @Nullable private PlayerRef by;
    private java.time.Instant hitBefore;
    @Nullable private volatile Map<String, long[]> whole;
    private final Map<String, String> wounds = new HashMap<>();
    private final List<String> lost = new ArrayList<>();
    private final List<int[]> back = new ArrayList<>();
    private int step, missing, waits;

    RestingBedController(
            World w,
            SleeperRecord s,
            TitanShape g,
            double[][] frames,
            Map<String, KinematicRig.Bone> bones,
            List<int[]> cells) {
        this.w = w;
        this.s = s;
        this.g = g;
        this.frames = frames;
        this.bones = bones;
        origin = new Vector3d(s.ox, s.oy, s.oz);
        int n = cells.size();
        x = new int[n];
        y = new int[n];
        z = new int[n];
        id = new int[n];
        filler = new int[n];
        due = new int[n];
        turned = new short[n];
        for (int i = 0; i < n; i++) {
            int[] c = cells.get(i);
            x[i] = c[0];
            y[i] = c[1];
            z[i] = c[2];
            id[i] = c[3];
            turned[i] = (short) c[4];
            filler[i] = c[5];
            due[i] = c[6];
        }
        open = n;
    }

    public RestingBedController with(Map<String, KinematicRig.Bone> bones) {
        RestingBedController b = new RestingBedController(this, bones);
        return b;
    }

    private RestingBedController(RestingBedController o, Map<String, KinematicRig.Bone> bones) {
        w = o.w;
        s = o.s;
        g = o.g;
        frames = o.frames;
        this.bones = bones;
        origin = o.origin;
        x = o.x;
        y = o.y;
        z = o.z;
        id = o.id;
        filler = o.filler;
        due = o.due;
        turned = o.turned;
        open = due.length;
        stand = o.stand;
        yaw = o.yaw;
        ground = o.ground;
        whole = o.whole;
    }

    boolean busy() {
        return phase != Phase.LIES;
    }

    public void stands(TitanBody k) {
        if (stand == null) {
            stand = new Vector3d(k.centre());
            yaw = k.yaw();
            ground = k.groundY();
        }
    }

    public void begin(TitanPart root, boolean anyway) {
        this.root = root;
        this.anyway = anyway;
        gen = SleepingTitanManager.generation;
        by = null;
        hitBefore = root.lastHit;
        filled = changed = held = step = missing = waits = 0;
        u = 0;
        wounds.clear();
        lost.clear();
        back.clear();
        Quaterniond un = s.rot().invert();
        from = frames[frames.length - 1].clone();
        Vector3d p = un.transform(new Vector3d(root.pos).sub(origin));
        Quaterniond r = new Quaterniond(un).mul(root.rot);
        from[0] = p.x;
        from[1] = p.y;
        from[2] = p.z;
        int i = 3;
        for (TitanShape.Part q : g.parts) {
            Quaterniond v = q.parent == null ? r : new Quaterniond(bones.get(q.name).local);
            from[i] = v.x;
            from[i + 1] = v.y;
            from[i + 2] = v.z;
            from[i + 3] = v.w;
            i += 4;
        }
        start = nearest(frames, from, s.scale);
        t = start;
        root.waking = this;
        phase = Phase.SINKS;
        runs.add(this);
        say(
                String.format(
                        "lies down and digs itself in, from %.1f of %.1f s of the way it got up, %d"
                                + " blocks to come back",
                        start / (double) TitanRiseSequence.TPS,
                        (frames.length - 1) / (double) TitanRiseSequence.TPS,
                        x.length));
        if (whole == null)
            CompletableFuture.runAsync(() -> whole = cells(g, s))
                    .whenComplete((v, e) -> {
                        if (e != null) TitanEngine.log("sleep " + s.name + ": failed: " + e);
                    });
    }

    static int nearest(double[][] frames, double[] pose, double scale) {
        Vector3d up =
                new Quaterniond(pose[3], pose[4], pose[5], pose[6])
                        .transform(new Vector3d(0, 1, 0));
        double best = 1e9;
        int at = frames.length - 1;
        for (int f = frames.length - 1; f >= 0; f--) {
            double[] v = frames[f];
            double d =
                    Math.abs(v[1] - pose[1]) / (6 * scale)
                            + up.angle(
                                    new Quaterniond(v[3], v[4], v[5], v[6])
                                            .transform(new Vector3d(0, 1, 0)))
                            + 0.5 * Math.hypot(v[0] - pose[0], v[2] - pose[2]) / (10 * scale);
            if (d < best - 1e-3) {
                best = d;
                at = f;
            }
        }
        return best < 1e9 && frames.length - 1 - at < TitanRiseSequence.TPS / 2
                ? frames.length - 1
                : at;
    }

    private static Map<String, long[]> cells(TitanShape g, SleeperRecord s) {
        Map<String, long[]> m = new HashMap<>();
        TitanSpawner.build(
                g,
                new StringBuilder(),
                all -> {
                    for (TitanSpawner.Built b : all) m.put(b.src.name, sorted(b));
                });
        return m;
    }

    private static long[] sorted(TitanSpawner.Built b) {
        long[] k = b.cells.keySet().stream().mapToLong(Long::longValue).toArray();
        Arrays.sort(k);
        return k;
    }

    public static int hurt(SleeperRecord s, List<TitanSpawner.Built> all) {
        if (s.wounds == null) return 0;
        int n = 0;
        for (TitanSpawner.Built b : all) {
            String v = s.wounds.get(b.src.name);
            if (v == null) continue;
            int cut = v.indexOf(':');
            long[] k = sorted(b);
            if (Integer.parseInt(v.substring(0, cut)) != k.length) {
                TitanEngine.log(
                        "wake "
                                + s.name
                                + ": its "
                                + b.src.name
                                + " grows differently now, so its wounds there are gone");
                continue;
            }
            BitSet gone = BitSet.valueOf(Base64.getDecoder().decode(v.substring(cut + 1)));
            for (int i = gone.nextSetBit(0); i >= 0 && i < k.length; i = gone.nextSetBit(i + 1))
                if (b.cells.remove(k[i]) != null) n++;
        }
        return n;
    }

    public static String part(TitanPart p) {
        return p.name.substring(p.name.lastIndexOf('.') + 1);
    }

    @Nullable
    public static int[] min(@Nullable TitanShape g, TitanPart p) {
        if (g != null)
            for (TitanShape.Part q : g.parts)
                if (q.name.equals(part(p))) {
                    TitanShape.V j = g.joint(q);
                    return new int[] {
                        (int) Math.round(j.x() - p.pivot.x),
                        (int) Math.round(j.y() - p.pivot.y),
                        (int) Math.round(j.z() - p.pivot.z)
                    };
                }
        return null;
    }

    public static void lacks(World w, TitanPart root, List<TitanPart> limbs, SleeperRecord s) {
        for (TitanPart p : limbs) if (!p.heart.isEmpty()) p.pool = s.pool;
        if (s.lost != null)
            for (int i = limbs.size() - 1; i >= 0; i--) {
                TitanPart p = limbs.get(i);
                if (p == root || !List.of(s.lost).contains(part(p))) continue;
                p.state = TitanPart.State.SETTLED;
                p.settledInfo = "lost before";
                TitanEngine.removePart(p);
                TitanEngine.parts.remove(p);
                limbs.remove(i);
                if (p.parent != null) {
                    p.parent.children.remove(p);
                    TitanEngine.dropBall(w, p);
                }
            }
    }

    private void say(String m) {
        TitanEngine.log("sleep " + s.name + ": " + m);
    }

    private boolean dead() {
        return gen != SleepingTitanManager.generation;
    }

    @Override
    public void pose(float dt) {
        if (dead()) return;
        if (root.dying != null || root.state != TitanPart.State.HOVER) {
            leave("died while digging itself in");
            root.walker = null;
            return;
        }
        double q = Math.sqrt(s.scale);
        if (phase == Phase.SINKS && u >= 1 && SleepingTitanManager.clock % 10 == 0 && !anyway)
            disturbed();
        if (u < 1)
            u =
                    Math.min(
                            1,
                            u
                                    + dt
                                            / ((frames.length - 1 - start
                                                                    < 1.5
                                                                            * TitanRiseSequence.TPS
                                                                            * q
                                                            ? 1.4
                                                            : 4)
                                                    * q));
        else if (phase == Phase.SINKS) {
            t =
                    Math.max(
                            0,
                            t
                                    - Math.min(dt, 0.1)
                                            * TitanRiseSequence.TPS
                                            * TitanMind.n("sleep", "speed", 0.85));
            if (t <= 0) phase = Phase.FILLS;
        } else if (phase == Phase.RISES) {
            double to = t + Math.min(dt, 0.1) * TitanRiseSequence.TPS;
            if (open < due.length && to > due[open] + SleepingTitanManager.breakAhead) {
                to = Math.max(t, due[open] + SleepingTitanManager.breakAhead);
                held++;
            }
            t = Math.min(to, start);
        }
        int f = (int) t;
        if (u < 1)
            TitanRiseSequence.read(from, frames[start], KinematicRig.ease(u), g.parts, bones);
        else
            TitanRiseSequence.read(
                    frames[f], frames[Math.min(f + 1, frames.length - 1)], t - f, g.parts, bones);
        KinematicRig.Bone b = bones.get(g.parts.get(0).name);
        Quaterniond turn = s.rot();
        turn.transform(root.pos.set(b.pos)).add(origin);
        root.restRot.rotationY(-TitanEngine.swayYaw).mul(turn).mul(b.rot);
        root.localRot.identity();
        if (phase == Phase.RISES && t >= start) {
            leave("is up again");
            root.walker.started = false;
            root.walker.halt();
            if (by != null) TitanCombatController.woken(w, root, by);
        }
    }

    private void leave(String why) {
        say(why + (held > 0 ? ", waited " + held + " ticks for the ground" : ""));
        root.waking = null;
        phase = Phase.LIES;
        runs.remove(this);
    }

    private void disturbed() {
        Store<EntityStore> es = w.getEntityStore().getStore();
        boolean hit = root.lastHit != null && !root.lastHit.equals(hitBefore);
        double best = hit ? 1e9 : SleepingTitanManager.breaksOut(s) + 12 * s.scale;
        PlayerRef who = null;
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> r = p.getReference();
            if (p.getTransform() == null
                    || r == null
                    || !r.isValid()
                    || r.getStore() != es
                    || !hit && TitanCombatController.creative(es, r)
                    || es.getArchetype(r).contains(DeathComponent.getComponentType())) continue;
            double d = p.getTransform().getPosition().distance(root.pos);
            if (d < best) {
                best = d;
                who = p;
            }
        }
        if (who == null && !hit) return;
        by = who;
        phase = Phase.RISES;
        say(
                (hit ? "is hit" : who.getUsername() + " came near")
                        + " while it digs itself in, gets up again");
    }

    void work() {
        if (dead()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        double size = Math.sqrt(s.scale);
        int n = 0, last = -1;
        if (phase == Phase.RISES)
            while (open < due.length
                    && due[open] <= t
                    && n++ < SleepingTitanManager.blocksPerTick) {
                int i = open++;
                BlockReleaseQueue.set(
                        w,
                        x[i],
                        y[i],
                        z[i],
                        id[i],
                        0,
                        0,
                        0,
                        n % 60 == 0 ? 0 : BlockReleaseQueue.SILENT);
            }
        else if (u >= 1)
            while (open > 0 && due[open - 1] >= t && n++ < SleepingTitanManager.blocksPerTick) {
                int i = --open, now = TitanEngine.worldBlock(w, x[i], y[i], z[i]);
                if (now == Integer.MIN_VALUE && waits++ < 300) {
                    open++;
                    break;
                }
                if (now != 0 && (now == Integer.MIN_VALUE || TitanEngine.isSolid(now))) {
                    changed++;
                    continue;
                }
                if (BlockReleaseQueue.set(
                        w,
                        x[i],
                        y[i],
                        z[i],
                        -1,
                        id[i],
                        turned[i],
                        filler[i],
                        BlockReleaseQueue.SILENT | 8)) {
                    filled++;
                    last = i;
                }
            }
        if (phase != Phase.LIES && u >= 1 && SleepingTitanManager.clock % 24 == 0)
            SleepingTitanManager.effect(
                    es, "stir", new Vector3d(root.pos), 0.35, s.scale, s.name, s.cls, 1, root);
        if (phase == Phase.FILLS && open == 0 && whole != null) {
            phase = Phase.TURNS;
            looks();
        }
    }

    private void looks() {
        Map<String, TitanPart> have = new HashMap<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root
                    && p.grid != null
                    && (p == root || p.state == TitanPart.State.ATTACHED))
                have.put(p.name.substring(p.name.lastIndexOf('.') + 1), p);
        for (TitanShape.Part q : g.parts) {
            TitanPart p = have.get(q.name);
            boolean hangs = p != null;
            for (TitanPart v = p; v != null && hangs; v = v.parent)
                hangs = v == root || v.state == TitanPart.State.ATTACHED;
            if (!hangs) {
                lost.add(q.name);
                continue;
            }
            long[] all = whole.get(q.name);
            int[] min = min(g, p);
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(all.length, SleepingTitanManager.readsPerTick),
                    () -> {
                        BitSet gone = new BitSet(all.length);
                        for (int i = 0; i < all.length; i++)
                            if (p.blockAt(
                                            TitanShape.kx(all[i]) - min[0],
                                            TitanShape.ky(all[i]) - min[1],
                                            TitanShape.kz(all[i]) - min[2])
                                    == 0) gone.set(i);
                        if (!gone.isEmpty()) {
                            wounds.put(
                                    q.name,
                                    all.length
                                            + ":"
                                            + Base64.getEncoder()
                                                    .encodeToString(gone.toByteArray()));
                            missing += gone.cardinality();
                        }
                        if (p == root)
                            for (TitanPart.Cell c : p.blocks) {
                                int v = p.blockAt(c.x(), c.y(), c.z()),
                                        a = c.x() + min[0],
                                        b = c.y() + min[1],
                                        d = c.z() + min[2],
                                        col = s.col(a, d);
                                if (v != 0 && col >= 0 && b >= s.base[col])
                                    back.add(
                                            new int[] {
                                                s.wx(a, d),
                                                s.oy + b,
                                                s.wz(a, d),
                                                v,
                                                SleeperRecord.turn(c.rot(), s.quarter),
                                                SleeperRecord.turnFiller(c.filler(), s.quarter),
                                                c.x(),
                                                c.y(),
                                                c.z()
                                            });
                            }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (dead()) return;
                    back.sort((a, b) -> a[1] - b[1]);
                    for (int i = 0; i < back.size(); i += 100) {
                        List<int[]> some = back.subList(i, Math.min(back.size(), i + 100));
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        some.size(), SleepingTitanManager.blocksPerTick),
                                () -> {
                                    for (int[] c : some) put(c);
                                });
                    }
                    TitanEngine.later(w, 1, this::sleeps);
                });
    }

    private void put(int[] c) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        if (!eye.at(c[0], c[1], c[2]) || eye.full(c[0], c[1], c[2])) return;
        BlockReleaseQueue.set(
                w, c[0], c[1], c[2], -1, c[3], c[4], c[5], BlockReleaseQueue.SILENT | 8);
        step++;
        Ref<ChunkStore> sec = root.sectionAt(c[6], c[7], c[8]);
        BlockComponentSection in =
                sec == null
                        ? null
                        : sec.getStore()
                                .getComponent(sec, BlockComponentSection.getComponentType());
        if (in == null
                || !in.hasBlockComponents(
                        com.hypixel.hytale.math.util.ChunkUtil.indexBlock(c[6], c[7], c[8]))
                || eye.blocks.get(c[0], c[1], c[2]) != c[3]
                || eye.extras == null) return;
        Store<ChunkStore> cs = sec.getStore();
        Holder<ChunkStore> h = BlockEntity.takeBlockEntity(cs, in, c[6], c[7], c[8]);
        if (h == null) return;
        try {
            BlockEntity.setBlockEntity(
                    cs,
                    eye.ref,
                    eye.extras,
                    c[0],
                    c[1],
                    c[2],
                    BlockType.getAssetMap().getAsset(c[3]),
                    c[4],
                    h);
        } catch (RuntimeException e) {
            TitanEngine.log(
                    "sleep "
                            + s.name
                            + ": the contents at "
                            + c[0]
                            + " "
                            + c[1]
                            + " "
                            + c[2]
                            + " are lost: "
                            + e);
        }
    }

    private void sleeps() {
        if (dead()) return;
        if (root.dying != null || root.state != TitanPart.State.HOVER) {
            leave("died in its bed");
            return;
        }
        s.wounds = wounds.isEmpty() ? null : new HashMap<>(wounds);
        s.lost = lost.isEmpty() ? null : lost.toArray(new String[0]);
        s.pool = 1;
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root && !p.heart.isEmpty()) s.pool = p.pool;
        runs.remove(this);
        phase = Phase.LIES;
        if (root.fight != null) root.fight.stop();
        List<TitanPart> all = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts)
            if (TitanEngine.root(p) == root
                    && p.state != TitanPart.State.FALLING
                    && p.state != TitanPart.State.SETTLED) all.add(p);
        for (int i = all.size() - 1; i >= 0; i--) {
            TitanEngine.removePart(all.get(i));
            TitanEngine.parts.remove(all.get(i));
        }
        root.waking = null;
        root.bed = null;
        SleepingTitanManager.lies(w, s);
        ActiveTitanStore.gone(root);
        SleepingTitanManager.effect(
                w.getEntityStore().getStore(),
                "thud",
                s.world(new Vector3d(0, g.joint(g.parts.get(0)).y(), 0)),
                0.5,
                s.scale,
                s.name,
                s.cls,
                1,
                null);
        say(
                String.format(
                        "is a hill again: %d blocks of ground back, %d places taken by something"
                                + " else, %d blocks of its back, %d blocks missing from its body%s,"
                                + " heart %.0f%%",
                        filled,
                        changed,
                        step,
                        missing,
                        lost.isEmpty() ? "" : ", without " + lost,
                        s.pool * 100));
    }
}
