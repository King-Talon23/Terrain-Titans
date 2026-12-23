package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.body.BighornBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BighornLand implements BighornBody.Land {
    private static final String DARK = "Rock_Stone";
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();
    private final World w;
    private final TitanPart root;
    private final BighornBody k;
    private final List<int[]> dark = new ArrayList<>();
    @javax.annotation.Nullable private TitanPart head;
    private int eye = -1;

    public BighornLand(World w, TitanPart root, BighornBody k) {
        this.w = w;
        this.root = root;
        this.k = k;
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
                                (float) KinematicRig.clamp(1 / Math.sqrt(k.scale), 0.55, 1.0),
                                es());
                    else if (missing.add("sound " + event))
                        TitanEngine.log("BIGHORN: no sound " + event);
                });
    }

    private int logs;

    @Override
    public void shed(List<Vector3d> tips, String wood) {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d v : tips) l.add(new Vector3d(v));
        SafeExecutor.on(
                w,
                () -> {
                    int log = id(wood);
                    if (log <= 0) return;
                    double s = k.scale;
                    int made = 0;
                    for (Vector3d at : l) {
                        if (TitanCombatController.nearSpawn(w, at)
                                || PlayerClaimTracker.lives(w, at.x, at.z, 12 * s) != null)
                            continue;
                        int
                                len =
                                        2
                                                + (int)
                                                        Math.round(
                                                                (1
                                                                                + 2
                                                                                        * TitanEngine
                                                                                                .rng
                                                                                                .nextDouble())
                                                                        * Math.sqrt(s)),
                                thick = s > 1.2 ? 2 : 1;
                        List<TitanPart.Cell> map = new ArrayList<>();
                        for (int j = 0; j < len; j++)
                            for (int u = 0; u < thick; u++)
                                for (int v = 0; v < thick; v++)
                                    map.add(new TitanPart.Cell(1 + u, j, 1 + v, log, 0, 0));
                        int ox = (int) Math.floor(at.x),
                                oy = (int) Math.floor(at.y) - len / 2,
                                oz = (int) Math.floor(at.z);
                        Vector3d pivot = new Vector3d(1 + thick / 2.0, len / 2.0, 1 + thick / 2.0),
                                mid = new Vector3d(pivot).add(ox, oy, oz);
                        Quaterniond back = new Quaterniond(root.rot).conjugate();
                        String name =
                                root.name.substring(0, root.name.lastIndexOf('.') + 1)
                                        + "log"
                                        + ++logs;
                        Vector3d out = new Vector3d(mid).sub(root.pos);
                        out.y = 0;
                        if (out.lengthSquared() < 1e-6) out.set(1, 0, 0);
                        Vector3d speed =
                                out.normalize(0.08 + 0.06 * TitanEngine.rng.nextDouble())
                                        .add(0, 0.05, 0);
                        TitanPart p =
                                TitanEngine.createPart(
                                        w,
                                        es(),
                                        name,
                                        map,
                                        root,
                                        back.transform(new Vector3d(mid).sub(root.pos)),
                                        pivot,
                                        List.of(),
                                        root.className,
                                        null,
                                        null,
                                        null,
                                        (x, z) -> TitanEngine.worldTint(w, ox + x, oz + z),
                                        q -> {},
                                        done -> drops(done, speed, 0));
                        if (p == null) continue;
                        p.localRot.set(back);
                        p.rot.identity();
                        p.pos.set(mid);
                        made++;
                    }
                    TitanEngine.log(
                            "BIGHORN " + root.name + ": " + made + " logs break off its antlers");
                });
    }

    private void drops(TitanPart p, Vector3d speed, int tries) {
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (p.state == TitanPart.State.ATTACHED) {
                        BlockReleaseQueue.release(
                                p,
                                speed,
                                160 + 120 * TitanEngine.rng.nextDouble(),
                                "shed off its antlers");
                        return;
                    }
                    if (p.state == TitanPart.State.SPAWNING && tries < 60) {
                        drops(p, speed, tries + 1);
                        return;
                    }
                    TitanEngine.log(
                            "BIGHORN " + root.name + ": a log could not be made (" + p.state + ")");
                });
    }

    @Override
    public void eyes(List<Vector3d> at, boolean lit) {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d v : at) l.add(new Vector3d(v));
        SafeExecutor.on(
                w,
                () -> {
                    if (head == null)
                        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
                            if (p.grid != null
                                    && TitanEngine.root(p) == root
                                    && BighornBody.part(p.name).equals("head")) head = p;
                    TitanPart p = head;
                    if (p == null) return;
                    if (lit) {
                        if (eye <= 0) return;
                        for (int[] c : dark) set(p, c[0], c[1], c[2], eye);
                        dark.clear();
                        return;
                    }
                    int stone = id(DARK);
                    if (stone <= 0) return;
                    double r = 1.8 * k.scale;
                    for (Vector3d v : l) {
                        Vector3d g =
                                new Quaterniond(p.rot)
                                        .conjugate()
                                        .transform(new Vector3d(v).sub(p.pos))
                                        .add(p.pivot);
                        int R = (int) Math.ceil(r);
                        for (int x = -R; x <= R; x++)
                            for (int y = -R; y <= R; y++)
                                for (int z = -R; z <= R; z++) {
                                    int gx = (int) Math.floor(g.x) + x,
                                            gy = (int) Math.floor(g.y) + y,
                                            gz = (int) Math.floor(g.z) + z;
                                    int now = p.blockAt(gx, gy, gz);
                                    if (now <= 0) continue;
                                    String name = TitanEngine.blockName(now);
                                    if (name == null || !name.startsWith("Rock_Crystal_")) continue;
                                    if (set(p, gx, gy, gz, stone)) {
                                        eye = now;
                                        dark.add(new int[] {gx, gy, gz});
                                    }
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

    private record Put(World w, int x, int y, int z, int expect, String name) {}

    private static final Map<World, ArrayDeque<Put>> queues = new ConcurrentHashMap<>();
    private static final Set<World> pumping = ConcurrentHashMap.newKeySet();
    static int perTick = 200;

    private static void put(World w, int x, int y, int z, int expect, String name) {
        queues.computeIfAbsent(w, q -> new ArrayDeque<>()).add(new Put(w, x, y, z, expect, name));
        pump(w);
    }

    private static void pump(World w) {
        if (!pumping.add(w)) return;
        ArrayDeque<Put> queue = queues.get(w);
        CaveLife.after(
                w,
                0,
                new Runnable() {
                    @Override
                    public void run() {
                        int n = 0;
                        while (!queue.isEmpty() && n < perTick) {
                            Put p = queue.poll();
                            if (!p.w.isAlive()) continue;
                            int now = CaveLife.blockAt(p.w, p.x, p.y, p.z);
                            if (now < 0 || p.expect >= 0 && now != p.expect) continue;
                            BlockReleaseQueue.set(
                                    p.w,
                                    p.x,
                                    p.y,
                                    p.z,
                                    p.expect,
                                    id(p.name),
                                    0,
                                    0,
                                    BlockReleaseQueue.SILENT | 8);
                            n++;
                        }
                        if (queue.isEmpty() || !w.isAlive()) {
                            pumping.remove(w);
                            if (!w.isAlive()) queues.remove(w);
                        } else CaveLife.after(w, 0, this);
                    }
                });
    }

    private static boolean natural(World w, int x, int y, int z, int id) {
        if (id <= 0) return id == 0;
        if (PlayerClaimTracker.put(w).at(x, y, z, id)) return false;
        String n = TitanEngine.blockName(id);
        return n != null
                && (n.startsWith("Soil_")
                        || n.startsWith("Rock_")
                        || n.startsWith("Plant_Grass")
                        || n.startsWith("Plant_Flower")
                        || n.startsWith("Plant_Bush")
                        || n.startsWith("Rubble_"));
    }

    private static final double STEP = 0.1;
    private static final String[] PILE = {"Rock_Stone_Cobble", "Soil_Gravel", "Rock_Stone"};

    private final class Tongue {
        double x, z, dx, dz, mass, run;
        int y;
        boolean done;
    }

    @Override
    public void landslide(Vector3d from, double yaw, double size) {
        SafeExecutor.on(
                w,
                () -> {
                    double s = k.scale;
                    if (TitanCombatController.nearSpawn(w, from)
                            || PlayerClaimTracker.lives(w, from.x, from.z, 20 * s) != null) {
                        TitanEngine.log(
                                "BIGHORN "
                                        + root.name
                                        + ": no landslide here: somebody lives near");
                        return;
                    }
                    List<Long> laid = new ArrayList<>();
                    double dx = Math.sin(yaw),
                            dz = Math.cos(yaw),
                            ox = dz,
                            oz = -dx,
                            wide = BighornBody.n("slideWide", 6) * s * size;
                    int y0 = (int) Math.floor(from.y), broke = 0;
                    for (double a = 0; a <= 4 * s; a += 1)
                        for (double b = -wide * 0.6; b <= wide * 0.6; b += 1) {
                            int x = (int) Math.floor(from.x + dx * (2 + a) + ox * b),
                                    z = (int) Math.floor(from.z + dz * (2 + a) + oz * b);
                            for (int y = y0 + 1; y >= y0 - 3 * s; y--) {
                                int id = CaveLife.blockAt(w, x, y, z);
                                if (id <= 0 || !natural(w, x, y, z, id)) continue;
                                put(w, x, y, z, id, "");
                                broke++;
                            }
                        }
                    List<Tongue> front = new ArrayList<>();
                    int n = (int) Math.max(4, Math.round(2 * wide / 1.8));
                    for (int i = 0; i < n; i++) {
                        double u = (i + 0.5) / n - 0.5;
                        Tongue g = new Tongue();
                        g.x = from.x + dx * (3 + 4 * s) + ox * u * 2 * wide;
                        g.z = from.z + dz * (3 + 4 * s) + oz * u * 2 * wide;
                        g.dx = dx;
                        g.dz = dz;
                        double t =
                                TitanEngine.groundTop(
                                        w,
                                        (int) Math.floor(g.x),
                                        (int) Math.floor(g.z),
                                        y0 + 4,
                                        y0 - (int) (60 * s));
                        if (Double.isNaN(t)) continue;
                        g.y = (int) t;
                        g.mass = (6 + 5 * Math.cos(u * Math.PI)) * s * size;
                        front.add(g);
                    }
                    TitanEngine.log(
                            String.format(
                                    "BIGHORN %s: butts the edge: %d blocks break away, a landslide"
                                            + " of %d tongues %.0f wide goes down",
                                    root.name, broke, front.size(), 2 * wide));
                    Store<EntityStore> es = es();
                    CameraQuakeEffects.thump(
                            es,
                            root.name + "-slide",
                            root.className,
                            "rumble",
                            new Vector3d(from),
                            1,
                            null);
                    Set<Ref<EntityStore>> hit = new HashSet<>();
                    CaveLife.after(
                            w,
                            STEP,
                            new Runnable() {
                                int steps;

                                @Override
                                public void run() {
                                    if (!w.isAlive()) return;
                                    boolean any = false;
                                    steps++;
                                    Store<EntityStore> st = w.getEntityStore().getStore();
                                    for (Tongue g : front) {
                                        if (g.done) continue;
                                        double bx = 0, bz = 0;
                                        int by = Integer.MAX_VALUE;
                                        for (int j = -1; j <= 1; j++) {
                                            double a = Math.atan2(g.dx, g.dz) + j * 0.45,
                                                    nx = g.x + Math.sin(a) * 1.5,
                                                    nz = g.z + Math.cos(a) * 1.5;
                                            double t =
                                                    TitanEngine.groundTop(
                                                            w,
                                                            (int) Math.floor(nx),
                                                            (int) Math.floor(nz),
                                                            g.y + 3,
                                                            g.y - 16);
                                            if (Double.isNaN(t) || t > g.y + 1) continue;
                                            int ty = (int) t;
                                            if (ty < by || ty == by && j == 0) {
                                                by = ty;
                                                bx = nx;
                                                bz = nz;
                                            }
                                        }
                                        Vector3d at = new Vector3d(bx, by, bz);
                                        if (by == Integer.MAX_VALUE
                                                || PlayerClaimTracker.lives(w, bx, bz, 14 * s)
                                                        != null
                                                || TitanCombatController.nearSpawn(w, at)) {
                                            settle(g, laid);
                                            continue;
                                        }
                                        double drop = g.y - by,
                                                ddx = bx - g.x,
                                                ddz = bz - g.z,
                                                l = Math.max(1e-6, Math.hypot(ddx, ddz));
                                        g.dx = 0.7 * g.dx + 0.3 * ddx / l;
                                        g.dz = 0.7 * g.dz + 0.3 * ddz / l;
                                        double gl = Math.hypot(g.dx, g.dz);
                                        g.dx /= gl;
                                        g.dz /= gl;
                                        g.x = bx;
                                        g.z = bz;
                                        g.y = by;
                                        g.run += l;
                                        if (drop < 1) g.mass -= 0.8;
                                        if (steps % 2 == 0)
                                            SleepingTitanManager.dust(
                                                    st,
                                                    "crash",
                                                    new Vector3d(bx, by + 0.6, bz),
                                                    0.9 * Math.sqrt(s),
                                                    "Rock_Stone");
                                        if (steps % 4 == 0 && drop >= 1) {
                                            int x = (int) Math.floor(bx),
                                                    z = (int) Math.floor(bz),
                                                    over = CaveLife.blockAt(w, x, by, z);
                                            if (over == 0) {
                                                put(w, x, by, z, 0, "Rubble_Stone");
                                                laid.add(TitanShape.key(x, by, z));
                                            }
                                        }
                                        for (PlayerRef p : w.getPlayerRefs()) {
                                            Ref<EntityStore> r = p.getReference();
                                            if (r == null
                                                    || !r.isValid()
                                                    || p.getTransform() == null
                                                    || hit.contains(r)) continue;
                                            Vector3d pp = p.getTransform().getPosition();
                                            if (Math.hypot(pp.x - bx, pp.z - bz) > 2.8
                                                    || Math.abs(pp.y - by) > 4) continue;
                                            hit.add(r);
                                            if (TitanCombatController.creative(st, r)) continue;
                                            CombatMoveSelector.shove(
                                                    w,
                                                    st,
                                                    r,
                                                    new Vector3d(g.dx * 12, 6, g.dz * 12));
                                            float dmg =
                                                    (float)
                                                            MoveLibrary.of(
                                                                    "damage", "landslide", 26);
                                            DamageSystems.executeDamage(
                                                    r,
                                                    st,
                                                    new Damage(
                                                            Damage.NULL_SOURCE,
                                                            DamageCause.PHYSICAL,
                                                            dmg));
                                            TitanEngine.log(
                                                    String.format(
                                                            "BIGHORN %s: the landslide takes %s"
                                                                    + " along, %.0f damage",
                                                            root.name, p.getUsername(), dmg));
                                        }
                                        if (g.mass <= 0 || g.run > 60 * s * size) settle(g, laid);
                                        else any = true;
                                    }
                                    if (any && steps < 400) CaveLife.after(w, STEP, this);
                                    else {
                                        double clears = BighornBody.n("slideClears", 900);
                                        TitanEngine.log(
                                                String.format(
                                                        "BIGHORN %s: the landslide comes to rest:"
                                                                + " %d blocks of rubble laid%s",
                                                        root.name,
                                                        laid.size(),
                                                        clears > 0
                                                                ? String.format(
                                                                        ", settling away in %.0f s",
                                                                        clears)
                                                                : ""));
                                        if (clears > 0)
                                            CaveLife.after(w, clears, () -> clear(laid));
                                    }
                                }
                            });
                });
    }

    private void settle(Tongue g, List<Long> laid) {
        if (g.done) return;
        g.done = true;
        int x = (int) Math.floor(g.x), z = (int) Math.floor(g.z);
        for (int i = 0; i < Math.min(2, (int) (g.mass / 2) + 1) && g.y < Integer.MAX_VALUE; i++) {
            int y = g.y + i;
            if (CaveLife.blockAt(w, x, y, z) != 0) break;
            put(w, x, y, z, 0, PILE[(x * 7 + z * 13 + i) & 1]);
            laid.add(TitanShape.key(x, y, z));
        }
        if (CaveLife.blockAt(w, x + 1, g.y, z) == 0) {
            put(w, x + 1, g.y, z, 0, "Rubble_Stone");
            laid.add(TitanShape.key(x + 1, g.y, z));
        }
    }

    private void clear(List<Long> laid) {
        int n = 0;
        for (long q : laid) {
            int x = TitanShape.kx(q),
                    y = TitanShape.ky(q),
                    z = TitanShape.kz(q),
                    id = CaveLife.blockAt(w, x, y, z);
            String nm = id > 0 ? TitanEngine.blockName(id) : null;
            if (nm != null
                    && (nm.equals("Rubble_Stone") || nm.equals(PILE[0]) || nm.equals(PILE[1]))) {
                put(w, x, y, z, id, "");
                n++;
            }
        }
        TitanEngine.log(
                String.format(
                        "BIGHORN %s: %d blocks of landslide rubble settle away", root.name, n));
    }
}
