package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.ToadBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.ToadShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

public final class ToadLand implements ToadBody.Land {
    private static final String MOSS = "Rock_Stone_Mossy",
            SAND = "Soil_Sand",
            TONGUE = "Plant_Coral_Block_Pink";
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();
    private static final Set<ToadLand> all = ConcurrentHashMap.newKeySet();
    private final World w;
    private final TitanPart root;
    private final ToadBody k;
    private final Map<Long, Integer> mossed = new HashMap<>();
    @Nullable private TitanPart head;
    private final Set<Long> tongue = new HashSet<>();
    private long moved;

    public ToadLand(World w, TitanPart root, ToadBody k) {
        this.w = w;
        this.root = root;
        this.k = k;
        all.add(this);
    }

    private Store<EntityStore> es() {
        return w.getEntityStore().getStore();
    }

    private static int id(String n) {
        return n.isEmpty() ? 0 : Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    @Override
    public void effect(String kind, Vector3d at, double power) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(
                w,
                () ->
                        SleepingTitanManager.effect(
                                es(), kind, a, power, k.scale, root.name, root.className, 1, root));
    }

    @Override
    public void dust(String kind, Vector3d at, double size) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(w, () -> SleepingTitanManager.dust(es(), kind, a, size));
    }

    @Override
    public void splash(Vector3d at, double size) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "splash", a, size, a.y));
    }

    @Override
    public void sound(String event, Vector3d at) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(
                w,
                () -> {
                    int i = SoundEvent.getAssetMap().getIndexOrDefault(event, -1);
                    if (i >= 0)
                        SoundUtil.playSoundEvent3d(
                                i,
                                SoundCategory.SFX,
                                a.x,
                                a.y,
                                a.z,
                                1f,
                                (float) KinematicRig.clamp(1 / Math.sqrt(k.scale), 0.5, 1.0),
                                es());
                    else if (missing.add("sound " + event))
                        TitanEngine.log("TOAD: no sound " + event);
                });
    }

    @Override
    public void eyes(boolean lit) {
        List<Vector3d> balls = k.eyeBalls();
        double r = k.g.eyeSize();
        SafeExecutor.on(
                w,
                () -> {
                    if (head == null)
                        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
                            if (p.grid != null
                                    && TitanEngine.root(p) == root
                                    && ToadBody.part(p.name).equals("head")) head = p;
                    TitanPart p = head;
                    if (p == null) return;
                    if (lit) {
                        for (Map.Entry<Long, Integer> e : mossed.entrySet()) {
                            long q = e.getKey() & ~(1L << 62);
                            set(
                                    (e.getKey() & 1L << 62) != 0 ? root : p,
                                    TitanShape.kx(q),
                                    TitanShape.ky(q),
                                    TitanShape.kz(q),
                                    e.getValue());
                        }
                        mossed.clear();
                        return;
                    }
                    int moss = id(MOSS);
                    if (moss <= 0) return;
                    int sand = id(SAND);
                    if (sand > 0)
                        for (TitanPart.Cell c : p.blocks) {
                            if (c.id() <= 0
                                    || c.id() == sand
                                    || k.asleepUp(
                                                    new Vector3d(
                                                                    c.x() + 0.5,
                                                                    c.y() + 0.5,
                                                                    c.z() + 0.5)
                                                            .sub(p.pivot))
                                            < -2.5) continue;
                            long key = TitanShape.key(c.x(), c.y(), c.z());
                            if (mossed.containsKey(key)) continue;
                            int now = p.blockAt(c.x(), c.y(), c.z());
                            if (now <= 0 || now == sand) continue;
                            if (set(p, c.x(), c.y(), c.z(), sand)) mossed.put(key, now);
                        }
                    int mud = id(ToadShape.MUD);
                    if (sand > 0 && mud > 0)
                        for (TitanPart.Cell c : root.blocks) {
                            if (c.id() != mud
                                    || k.asleepBodyUp(
                                                    new Vector3d(
                                                                    c.x() + 0.5,
                                                                    c.y() + 0.5,
                                                                    c.z() + 0.5)
                                                            .sub(root.pivot))
                                            < -1.5) continue;
                            if (root.blockAt(c.x() + 1, c.y(), c.z()) != 0
                                    && root.blockAt(c.x() - 1, c.y(), c.z()) != 0
                                    && root.blockAt(c.x(), c.y(), c.z() + 1) != 0
                                    && root.blockAt(c.x(), c.y(), c.z() - 1) != 0) continue;
                            long key = TitanShape.key(c.x(), c.y(), c.z()) | 1L << 62;
                            if (mossed.containsKey(key) || root.blockAt(c.x(), c.y(), c.z()) != mud)
                                continue;
                            if (set(root, c.x(), c.y(), c.z(), sand)) mossed.put(key, mud);
                        }
                    for (Vector3d v : balls) {
                        Vector3d g =
                                new Quaterniond(p.rot)
                                        .conjugate()
                                        .transform(new Vector3d(v).sub(p.pos))
                                        .add(p.pivot);
                        int R = (int) Math.ceil(r);
                        for (int x = -R; x <= R; x++)
                            for (int y = -R; y <= R; y++)
                                for (int z = -R; z <= R; z++) {
                                    if (x * x + y * y + z * z > r * r) continue;
                                    int gx = (int) Math.floor(g.x) + x,
                                            gy = (int) Math.floor(g.y) + y,
                                            gz = (int) Math.floor(g.z) + z;
                                    long key = TitanShape.key(gx, gy, gz);
                                    if (mossed.containsKey(key)) continue;
                                    int now = p.blockAt(gx, gy, gz);
                                    if (now <= 0) continue;
                                    String name = TitanEngine.blockName(now);
                                    if (name == null || !ToadShape.EYE_BLOCKS.contains(name))
                                        continue;
                                    if (set(p, gx, gy, gz, moss)) mossed.put(key, now);
                                }
                    }
                });
    }

    private boolean set(TitanPart p, int gx, int gy, int gz, int id) {
        Ref<ChunkStore> sec = p.sectionAt(gx, gy, gz);
        return sec != null
                && BlockOperations.setBlock(
                        p.grid, sec, gx, gy, gz, id, BlockType.getAssetMap().getAsset(id), 0, 0, 4);
    }

    @Override
    public void tongue(@Nullable Vector3d from, @Nullable Vector3d to, double thick) {
        Set<Long> want = new HashSet<>();
        if (from != null && to != null) {
            double len = from.distance(to), pad = 2.5;
            Vector3d d = new Vector3d(to).sub(from).div(Math.max(1e-6, len));
            double r = Math.max(0.5, thick / 2);
            int R = (int) Math.ceil(r);
            for (double u = 0.8; u <= len - pad; u += 0.5) {
                Vector3d c = new Vector3d(d).mul(u).add(from);
                int cx = (int) Math.floor(c.x),
                        cy = (int) Math.floor(c.y),
                        cz = (int) Math.floor(c.z);
                for (int x = -R; x <= R; x++)
                    for (int y = -R; y <= R; y++)
                        for (int z = -R; z <= R; z++) {
                            Vector3d cell =
                                    new Vector3d(cx + x + 0.5, cy + y + 0.5, cz + z + 0.5).sub(c);
                            double along = cell.dot(d);
                            if (cell.lengthSquared() - along * along > r * r + 0.15) continue;
                            want.add(TitanShape.key(cx + x, cy + y, cz + z));
                        }
            }
        }
        moved = TitanEngine.ticks;
        Set<Long> add = new HashSet<>(want);
        add.removeAll(tongue);
        Set<Long> take = new HashSet<>(tongue);
        take.removeAll(want);
        if (add.isEmpty() && take.isEmpty()) return;
        tongue.removeAll(take);
        SafeExecutor.on(
                w,
                () -> {
                    int pink = id(TONGUE);
                    if (pink <= 0) return;
                    for (long c : take) {
                        int x = TitanShape.kx(c), y = TitanShape.ky(c), z = TitanShape.kz(c);
                        if (TitanEngine.worldBlock(w, x, y, z) == pink)
                            BlockReleaseQueue.set(
                                    w, x, y, z, pink, 0, 0, 0, BlockReleaseQueue.SILENT);
                    }
                    if (add.isEmpty()) return;
                    List<Vector3d> people = new ArrayList<>();
                    for (PlayerRef pr : w.getPlayerRefs())
                        if (pr.getTransform() != null)
                            people.add(new Vector3d(pr.getTransform().getPosition()));
                    SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                    for (long c : add) {
                        int x = TitanShape.kx(c), y = TitanShape.ky(c), z = TitanShape.kz(c);
                        boolean someone = false;
                        for (Vector3d p : people)
                            if (Math.abs(p.x - x - 0.5) < 1.3
                                    && Math.abs(p.z - z - 0.5) < 1.3
                                    && y + 0.5 > p.y - 0.8
                                    && y + 0.5 < p.y + 2.6) someone = true;
                        if (someone
                                || TitanEngine.worldBlock(w, x, y, z) != 0
                                || !TitanCombatController.mayChange(w, eye, x, y, z)) continue;
                        BlockReleaseQueue.set(w, x, y, z, 0, pink, 0, 0, BlockReleaseQueue.SILENT);
                        tongue.add(c);
                    }
                });
        long at = moved;
        CaveLife.after(
                w,
                1.0,
                () -> {
                    if (moved == at && !tongue.isEmpty()) {
                        TitanEngine.log(
                                "TOAD " + root.name + ": its tongue was left out; taken back");
                        tongue(null, null, 0);
                    }
                });
    }

    public static void clear() {
        for (ToadLand l : all) if (!l.tongue.isEmpty()) l.tongue(null, null, 0);
        all.clear();
    }
}
