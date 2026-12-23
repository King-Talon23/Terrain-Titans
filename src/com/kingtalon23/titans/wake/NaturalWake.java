package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealthSection;
import com.hypixel.hytale.server.core.modules.time.TimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.physics.OverhangCollapseTracker;
import com.kingtalon23.titans.shape.TerrainSkin;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.shape.WhaleShape;
import com.kingtalon23.titans.world.OceanWaterAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

final class NaturalWake {
    private NaturalWake() {}

    static void erupt(World w, SleeperRecord s, String why, Consumer<String> reply) {
        TitanSpecies kind = TitanSpecies.of(s.type);
        TitanSkin base = TitanSkin.find(s.skin);
        if (kind == null || base == null) {
            s.busy = false;
            reply.accept("cannot wake " + s.name + ": missing kind or skin");
            return;
        }
        int gen = SleepingTitanManager.generation;
        int rad = (int) Math.ceil(32 * s.scale);
        SleepingTitanManager.loaded(
                w,
                new int[] {s.ox - rad, Math.max(4, s.oy - 48), s.oz - rad},
                new int[] {s.ox + rad, Math.min(315, s.oy + 48), s.oz + rad},
                () -> {
                    if (gen != SleepingTitanManager.generation || !w.isAlive()) {
                        s.busy = false;
                        return;
                    }
                    TitanSkin liveSkin = TerrainSkin.fromWorld(w, base, s.ox, s.oy, s.oz, s.scale);
                    StringBuilder note = new StringBuilder();
                    Map<String, long[]> whole = new HashMap<>();
                    long t0 = System.nanoTime();
                    CompletableFuture.supplyAsync(
                                    () -> {
                                        TitanShape g =
                                                kind.grow().of(liveSkin, s.seed, s.scale, s.cls);
                                        return Map.entry(
                                                g,
                                                TitanSpawner.build(
                                                        g,
                                                        note,
                                                        all ->
                                                                whole.putAll(
                                                                        ActiveTitanStore.cells(
                                                                                all))));
                                    })
                            .whenCompleteAsync(
                                    SafeExecutor.done((res, err) -> {
                                        if (gen != SleepingTitanManager.generation
                                                || !w.isAlive()) {
                                            s.busy = false;
                                            return;
                                        }
                                        if (err != null) {
                                            s.busy = false;
                                            s.retry = SleepingTitanManager.clock + 300;
                                            TitanEngine.log(
                                                    "natural wake " + s.name + " failed: " + err);
                                            reply.accept(s.name + ": failed: " + err);
                                            return;
                                        }
                                        TitanShape g = res.getKey();
                                        List<TitanSpawner.Built> built = res.getValue();
                                        double yaw = s.quarter * (Math.PI / 2.0);
                                        Quaterniond rot = new Quaterniond().rotationY(yaw);
                                        double gy = s.oy;
                                        double minSurfaceY = s.oy;
                                        if (kind.swims()) {
                                            double floor =
                                                    OceanWaterAdapter.floor(
                                                            w, s.ox, s.oz, s.oy + 4);
                                            double top =
                                                    Double.isNaN(floor)
                                                            ? Double.NaN
                                                            : OceanWaterAdapter.surface(
                                                                    w, s.ox, s.oz, (int) floor + 1);
                                            if (!Double.isNaN(floor)) {
                                                if (kind.floats()) {
                                                    gy =
                                                            !Double.isNaN(top)
                                                                    ? top - g.afloat()
                                                                    : floor
                                                                            - g.keel()
                                                                            + 1.0 * g.scale;
                                                } else {
                                                    gy =
                                                            Double.isNaN(top)
                                                                    ? floor + 2
                                                                    : Math.max(
                                                                            floor + 2 * g.scale,
                                                                            top - g.height - 2);
                                                }
                                                minSurfaceY = !Double.isNaN(top) ? top : floor;
                                            }
                                        } else if (kind.sands() && g instanceof WhaleShape ws) {
                                            gy = s.oy - ws.afloat() - ws.landHigh() - 2;
                                            minSurfaceY = s.oy;
                                        } else {
                                            double top =
                                                    TitanEngine.groundTop(
                                                            w,
                                                            s.ox,
                                                            s.oz,
                                                            Math.min(315, s.oy + 48),
                                                            4);
                                            if (!Double.isNaN(top)) gy = top;
                                            minSurfaceY = gy;
                                            int sampleR =
                                                    Math.max(6, (int) Math.round(12 * g.scale));
                                            for (int dx = -sampleR; dx <= sampleR; dx += 4) {
                                                for (int dz = -sampleR; dz <= sampleR; dz += 4) {
                                                    double sh =
                                                            TitanEngine.groundTop(
                                                                    w,
                                                                    s.ox + dx,
                                                                    s.oz + dz,
                                                                    Math.min(315, (int) gy + 24),
                                                                    Math.max(4, (int) gy - 24));
                                                    if (!Double.isNaN(sh)
                                                            && sh < minSurfaceY
                                                            && gy - sh <= 12) minSurfaceY = sh;
                                                }
                                            }
                                        }
                                        Vector3d feet = new Vector3d(s.ox + 0.5, gy, s.oz + 0.5);
                                        int dressed =
                                                TerrainSkin.dressAndCarveLand(
                                                        w, built, g, feet, rot);

                                        Store<EntityStore> es = w.getEntityStore().getStore();
                                        int tint =
                                                g.skin.tint != null
                                                        ? g.skin.tint
                                                        : TitanEngine.worldTint(w, s.ox, s.oz);
                                        Map<String, KinematicRig.Bone> pose = null;
                                        double[] lies = null;
                                        Vector3d endAt = new Vector3d(feet);
                                        Quaterniond endTurn = new Quaterniond(rot);
                                        if (kind.winds()) {
                                            lies =
                                                    SerpentBody.laid(
                                                            g,
                                                            feet.x,
                                                            feet.z,
                                                            yaw,
                                                            feet.y,
                                                            TitanEngine.land(
                                                                    w,
                                                                    26 * g.scale + 4,
                                                                    26 * g.scale + 8));
                                            if (kind.deep()) lies = SerpentBody.under(g, lies);
                                            else lies = SerpentBody.asleep(g, lies);
                                            pose = SerpentBody.pose(g, lies);
                                            endAt = TitanSpawner.origin(g, pose);
                                            endTurn =
                                                    new Quaterniond(
                                                            pose.get(g.parts.get(0).name).rot);
                                        }

                                        double maxModelY = g.height;
                                        for (TitanSpawner.Built b : built) {
                                            for (long q : b.cells.keySet()) {
                                                maxModelY =
                                                        Math.max(maxModelY, TitanShape.ky(q) + 1);
                                            }
                                        }
                                        double riseDepth;
                                        if (kind.deep()) {
                                            riseDepth = 0.0;
                                        } else if (kind.swims()) {
                                            riseDepth =
                                                    Math.min(
                                                            maxModelY + 2.0,
                                                            Math.max(
                                                                    8.0 * g.scale,
                                                                    maxModelY * 0.75));
                                        } else {
                                            riseDepth =
                                                    Math.max(
                                                            6.0,
                                                            (endAt.y + maxModelY)
                                                                    - minSurfaceY
                                                                    + 2.0);
                                        }
                                        Vector3d startAt =
                                                new Vector3d(endAt.x, endAt.y - riseDepth, endAt.z);

                                        Map<String, TitanSpawner.Built> builtByName =
                                                new HashMap<>();
                                        for (TitanSpawner.Built b : built)
                                            builtByName.put(b.src.name, b);

                                        PlayerRef wokeBy = s.woke;
                                        String name = s.name;
                                        final double[] finalLies = lies;
                                        final Vector3d finalEndAt = endAt;
                                        final Quaterniond finalEndTurn = endTurn;
                                        final double finalRiseDepth = riseDepth;

                                        Map<String, TitanPart> made =
                                                TitanSpawner.assemble(
                                                        w,
                                                        es,
                                                        name,
                                                        g,
                                                        built,
                                                        startAt,
                                                        endTurn,
                                                        tint,
                                                        null,
                                                        pose,
                                                        reply,
                                                        () -> {
                                                            TitanEngine.log(
                                                                    String.format(
                                                                            "natural wake %s (%s,"
                                                                                + " %s): erupted in"
                                                                                + " %d ms, dressed"
                                                                                + " %d blocks,"
                                                                                + " buried=%.1f"
                                                                                + " (%s)",
                                                                            name,
                                                                            kind.id(),
                                                                            liveSkin.id,
                                                                            (System.nanoTime() - t0)
                                                                                    / 1_000_000,
                                                                            dressed,
                                                                            finalRiseDepth,
                                                                            why));
                                                            reply.accept(
                                                                    name
                                                                            + " erupted from the"
                                                                            + " terrain ("
                                                                            + why
                                                                            + ")");
                                                        });
                                        TitanPart root = made.get(g.parts.get(0).name);
                                        Map<String, KinematicRig.Bone> bones =
                                                root == null
                                                        ? null
                                                        : TitanEngine.giveWalker(root, g);
                                        if (root != null && bones != null) {
                                            root.corrupted = base.corrupted;
                                            ActiveTitanStore.registerSpawned(
                                                    w, root, name, g, s, whole, feet, yaw,
                                                    finalLies);
                                            SleepingTitanManager.forget(w, s);

                                            if (riseDepth > 0.5) {
                                                TitanShape.V rootJoint = g.joint(g.parts.get(0));
                                                Vector3d endRootPos =
                                                        finalEndTurn
                                                                .transform(
                                                                        new Vector3d(
                                                                                rootJoint.x(),
                                                                                rootJoint.y(),
                                                                                rootJoint.z()))
                                                                .add(finalEndAt);
                                                Vector3d startRootPos =
                                                        new Vector3d(
                                                                endRootPos.x,
                                                                endRootPos.y - riseDepth,
                                                                endRootPos.z);
                                                root.waking =
                                                        new EruptClimb(
                                                                w,
                                                                root,
                                                                made,
                                                                bones,
                                                                builtByName,
                                                                g,
                                                                name,
                                                                feet,
                                                                startRootPos,
                                                                endRootPos,
                                                                finalEndTurn,
                                                                wokeBy,
                                                                gen);
                                            } else {
                                                SleepingTitanManager.effect(
                                                        es,
                                                        kind.swims() ? "splash" : "erupt",
                                                        new Vector3d(feet),
                                                        0.9,
                                                        g.scale,
                                                        name,
                                                        g.cls,
                                                        1.0,
                                                        root);
                                                if (wokeBy != null)
                                                    TitanCombatController.woken(w, root, wokeBy);
                                            }
                                        } else {
                                            s.busy = false;
                                        }
                                    }),
                                    w);
                });
    }

    private static void crackSurface(World w, Vector3d feet, TitanShape g, int count) {
        if (!w.isAlive() || g.kind.swims() || g.kind.deep()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        var now = es.getResource(TimeResource.getResourceType()).getNow();
        int cx = (int) Math.floor(feet.x),
                cy = (int) Math.floor(feet.y),
                cz = (int) Math.floor(feet.z);
        double rad = Math.max(5.0, 9.0 * g.scale);
        for (int i = 0; i < count; i++) {
            double ang = TitanEngine.rng.nextDouble() * Math.PI * 2.0;
            double r = Math.sqrt(TitanEngine.rng.nextDouble()) * rad;
            int wx = cx + (int) Math.round(Math.cos(ang) * r);
            int wz = cz + (int) Math.round(Math.sin(ang) * r);
            double top = TitanEngine.groundTop(w, wx, wz, cy + 12, Math.max(4, cy - 12));
            if (Double.isNaN(top)) continue;
            int wy = (int) Math.floor(top) - 1;
            Ref<ChunkStore> sec = w.getChunkStore().getChunkSectionReferenceAtBlock(wx, wy, wz);
            BlockHealthSection h =
                    sec == null || !sec.isValid()
                            ? null
                            : sec.getStore()
                                    .getComponent(sec, BlockHealthSection.getComponentType());
            if (h != null) h.damage(wx, wy, wz, 0.55f + TitanEngine.rng.nextFloat() * 0.3f, now);
            if (i % 4 == 0)
                SleepingTitanManager.dust(
                        es,
                        "crack",
                        new Vector3d(wx + 0.5, wy + 1.1, wz + 0.5),
                        Math.sqrt(g.scale));
        }
    }

    private static void tearSurfaceSlabs(
            World w,
            TitanPart root,
            TitanShape g,
            String name,
            Vector3d spot,
            Set<Long> brokenCells,
            int gen,
            int batch,
            double radiusScale) {
        if (!w.isAlive()
                || gen != SleepingTitanManager.generation
                || g.kind.swims()
                || g.kind.deep()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        int cx = (int) Math.floor(spot.x),
                cy = (int) Math.floor(spot.y),
                cz = (int) Math.floor(spot.z);
        double r = Math.max(2.5, 4.5 * g.scale) * radiusScale;
        for (int i = 0; i < 3; i++) {
            double ang = i * (Math.PI * 2.0 / 3.0) + batch * 0.95 + (g.seed % 10) * 0.15;
            int sx = cx + (int) Math.round(Math.cos(ang) * r);
            int sz = cz + (int) Math.round(Math.sin(ang) * r);
            double top = TitanEngine.groundTop(w, sx, sz, cy + 16, Math.max(4, cy - 16));
            if (Double.isNaN(top)) continue;
            int sy = (int) Math.floor(top) - 1;
            List<int[]> slabCells = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy >= -1; dy--) {
                        int wx = sx + dx, wy = sy + dy, wz = sz + dz;
                        if (!eye.at(wx, wy, wz)) continue;
                        int id = eye.blocks.get(wx, wy, wz);
                        if (id > 0 && TitanEngine.isSolid(id) && land.breaks(wx, wy, wz, id)) {
                            slabCells.add(new int[] {wx, wy, wz});
                            brokenCells.add(TitanShape.key(wx, wy, wz));
                        }
                    }
                }
            }
            if (slabCells.size() < 4) continue;
            Vector3d outVel =
                    new Vector3d(
                            Math.cos(ang) * 0.28 * Math.sqrt(g.scale),
                            0.24 + 0.08 * (i % 2),
                            Math.sin(ang) * 0.28 * Math.sqrt(g.scale));
            BlockReleaseQueue.tear(
                    w,
                    es,
                    name + ".erupt" + batch + "_" + i,
                    slabCells,
                    root,
                    true,
                    m -> {},
                    p -> BlockReleaseQueue.release(p, outVel, 1.8, "erupt slab"));
        }
    }

    private static void breakContactBlocks(
            World w,
            Map<String, TitanPart> parts,
            Map<String, TitanSpawner.Built> builtByName,
            TitanShape g,
            Vector3d feet,
            Set<Long> brokenCells,
            int gen) {
        if (!w.isAlive()
                || gen != SleepingTitanManager.generation
                || g.kind.swims()
                || g.kind.deep()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        List<int[]> removed = new ArrayList<>();
        Vector3d tmp = new Vector3d();
        int dustShown = 0;
        int minSafeY = Math.max(6, (int) Math.floor(feet.y) - 3);

        for (Map.Entry<String, TitanPart> e : parts.entrySet()) {
            TitanPart p = e.getValue();
            if (p.state != TitanPart.State.HOVER && p.state != TitanPart.State.ATTACHED) continue;
            TitanSpawner.Built b = builtByName.get(e.getKey());
            if (b == null || b.map == null || b.map.isEmpty()) continue;

            int stride = b.map.size() > 1500 ? 3 : b.map.size() > 400 ? 2 : 1;
            for (int i = 0; i < b.map.size(); i += stride) {
                TitanPart.Cell c = b.map.get(i);
                tmp.set(c.x() + 0.5 - p.pivot.x, c.y() + 0.5 - p.pivot.y, c.z() + 0.5 - p.pivot.z);
                p.rot.transform(tmp).add(p.pos);
                int wx = (int) Math.floor(tmp.x),
                        wy = (int) Math.floor(tmp.y),
                        wz = (int) Math.floor(tmp.z);
                if (wy < minSafeY || wy > 312) continue;

                for (int dy = 0; dy <= 2; dy++) {
                    int cy = wy + dy;
                    long key = TitanShape.key(wx, cy, wz);
                    if (!brokenCells.add(key)) continue;
                    if (!eye.at(wx, cy, wz)) continue;
                    int id = eye.blocks.get(wx, cy, wz);
                    if (id <= 0 || !land.breaks(wx, cy, wz, id)) continue;
                    boolean show = (dustShown < 12 && (i % 4 == 0));
                    if (BlockReleaseQueue.set(
                            w, wx, cy, wz, id, 0, 0, 0, show ? 0 : BlockReleaseQueue.SILENT)) {
                        removed.add(new int[] {wx, cy, wz, id});
                        if (show) dustShown++;
                    }
                }
            }
        }
        if (!removed.isEmpty()) OverhangCollapseTracker.decayLeaves(w, removed);
    }

    private static final class EruptClimb implements TitanPart.Moved {
        private static final double T_CRACK = 0.8;
        private static final double T_FL0 = 0.8, T_FL1 = 2.0;
        private static final double T_FR0 = 1.7, T_FR1 = 2.9;
        private static final double T_HAUL0 = 2.6, T_HAUL1 = 4.6;
        private static final double T_BL0 = 4.0, T_BL1 = 5.0;
        private static final double T_BR0 = 4.6, T_BR1 = 5.6;
        private static final double T_SHAKE0 = 5.6, T_TOTAL = 6.6;

        private final World w;
        private final TitanPart root;
        private final Map<String, TitanPart> parts;
        private final Map<String, TitanSpawner.Built> builtByName;
        private final TitanShape g;
        private final String name;
        private final Vector3d feet, startPos, endPos, backPos;
        private final Quaterniond baseRot;
        private final PlayerRef wokeBy;
        private final int gen;
        private final Set<Long> broken = new HashSet<>();

        private final KinematicRig.Bone rootBone, neckBone, headBone;
        private final List<KinematicRig.Limb> allLimbs;
        private final List<KinematicRig.Limb> frontLimbs = new ArrayList<>();
        private final List<KinematicRig.Limb> backLimbs = new ArrayList<>();
        private final Map<KinematicRig.Limb, Vector3d> standAt = new HashMap<>();
        private final Map<KinematicRig.Limb, Vector3d> plantAt = new HashMap<>();
        private final Map<KinematicRig.Limb, Double> limbT0 = new HashMap<>();
        private final Map<KinematicRig.Limb, Double> limbT1 = new HashMap<>();
        private final Map<KinematicRig.Limb, Boolean> limbBursted = new HashMap<>();
        private final boolean biped;

        private double elapsed = 0.0;
        private int ticks = 0;
        private boolean started = false, finished = false;
        private boolean haulBurst = false, shakeSound = false;

        EruptClimb(
                World w,
                TitanPart root,
                Map<String, TitanPart> parts,
                Map<String, KinematicRig.Bone> bones,
                Map<String, TitanSpawner.Built> builtByName,
                TitanShape g,
                String name,
                Vector3d feet,
                Vector3d startPos,
                Vector3d endPos,
                Quaterniond baseRot,
                PlayerRef wokeBy,
                int gen) {
            this.w = w;
            this.root = root;
            this.parts = parts;
            this.builtByName = builtByName;
            this.g = g;
            this.name = name;
            this.feet = new Vector3d(feet);
            this.startPos = new Vector3d(startPos);
            this.endPos = new Vector3d(endPos);
            this.baseRot = new Quaterniond(baseRot);
            this.wokeBy = wokeBy;
            this.gen = gen;

            Vector3d fwd = baseRot.transform(new Vector3d(0, 0, 1));
            this.backPos = new Vector3d(startPos).sub(new Vector3d(fwd).mul(6.5 * g.scale));

            String pre = root.name.substring(0, root.name.lastIndexOf('.') + 1);
            this.rootBone = bones.get(root.name);
            this.neckBone = bones.get(pre + "neck");
            this.headBone = bones.get(pre + "head");
            this.allLimbs = root.walker != null ? new ArrayList<>(root.walker.limbs()) : List.of();

            if (rootBone != null && !allLimbs.isEmpty()) {
                rootBone.pos.set(endPos);
                rootBone.rot.set(baseRot);
                List<KinematicRig.Limb> supports = new ArrayList<>();
                for (KinematicRig.Limb l : allLimbs) {
                    l.upper.local.identity();
                    l.lower.local.identity();
                    if (l.end != null) l.end.local.identity();
                    l.upper.follow();
                    l.lower.follow();
                    if (l.end != null) l.end.follow();
                    Vector3d foot =
                            l.end != null
                                    ? l.end.rot
                                            .transform(new Vector3d(0, l.soleY, 0))
                                            .add(l.end.pos)
                                    : l.lower.rot.transform(new Vector3d(l.b)).add(l.lower.pos);
                    double gt =
                            TitanEngine.groundTop(
                                    w,
                                    (int) Math.floor(foot.x),
                                    (int) Math.floor(foot.z),
                                    (int) feet.y + 14,
                                    Math.max(4, (int) feet.y - 14));
                    if (!Double.isNaN(gt)) foot.y = gt;
                    standAt.put(l, foot);
                    if (l.support) supports.add(l);
                }

                if (supports.size() == 2) {
                    this.biped = true;
                    frontLimbs.addAll(supports);
                } else {
                    this.biped = false;
                    List<KinematicRig.Limb> pool = supports.isEmpty() ? allLimbs : supports;
                    for (KinematicRig.Limb l : pool) {
                        if (l.upper.offset.z >= -0.01) frontLimbs.add(l);
                        else backLimbs.add(l);
                    }
                    if (frontLimbs.isEmpty() && !pool.isEmpty()) {
                        int mid = Math.max(1, pool.size() / 2);
                        frontLimbs.addAll(pool.subList(0, mid));
                        backLimbs.addAll(pool.subList(mid, pool.size()));
                    }
                }

                for (int i = 0; i < frontLimbs.size(); i++) {
                    KinematicRig.Limb l = frontLimbs.get(i);
                    double t0 = i == 0 ? T_FL0 : T_FR0 + Math.max(0, i - 1) * 0.25;
                    double t1 = i == 0 ? T_FL1 : T_FR1 + Math.max(0, i - 1) * 0.25;
                    limbT0.put(l, t0);
                    limbT1.put(l, t1);
                    limbBursted.put(l, false);
                    Vector3d st = standAt.get(l);
                    Vector3d pl = new Vector3d(st).add(new Vector3d(fwd).mul(3.0 * g.scale));
                    double gt =
                            TitanEngine.groundTop(
                                    w,
                                    (int) Math.floor(pl.x),
                                    (int) Math.floor(pl.z),
                                    (int) feet.y + 14,
                                    Math.max(4, (int) feet.y - 14));
                    if (!Double.isNaN(gt)) pl.y = gt;
                    plantAt.put(l, pl);
                }
                for (int i = 0; i < backLimbs.size(); i++) {
                    KinematicRig.Limb l = backLimbs.get(i);
                    double t0 = i == 0 ? T_BL0 : T_BR0 + Math.max(0, i - 1) * 0.2;
                    double t1 = i == 0 ? T_BL1 : T_BR1 + Math.max(0, i - 1) * 0.2;
                    limbT0.put(l, t0);
                    limbT1.put(l, t1);
                    limbBursted.put(l, false);
                    plantAt.put(l, new Vector3d(standAt.get(l)));
                }
            } else {
                this.biped = false;
            }
        }

        @Override
        public void pose(float dt) {
            if (finished || gen != SleepingTitanManager.generation || root.dying != null) {
                finish(false);
                return;
            }
            if (root.state != TitanPart.State.HOVER) {
                if (started) {
                    finish(false);
                    return;
                }
                root.pos.set(backPos);
                root.restRot.rotationY(-TitanEngine.swayYaw).mul(baseRot);
                root.localRot.identity();
                if (++ticks % 6 == 0) SafeExecutor.on(w, () -> crackSurface(w, feet, g, 14));
                return;
            }
            started = true;
            double stepDt = Math.min(dt, 0.1);
            elapsed += stepDt;
            ticks++;

            double liftProgress = 0.0;
            double fwdProgress = 0.0;
            double pitchRad = 0.0, rollRad = 0.0, yawShake = 0.0;
            double headTuck = 1.0;

            if (elapsed < T_CRACK) {
                liftProgress = 0.0;
                fwdProgress = 0.0;
                if (ticks == 1 || ticks % 5 == 0) {
                    SafeExecutor.on(
                            w,
                            () -> {
                                crackSurface(w, feet, g, 24);
                                SleepingTitanManager.effect(
                                        w.getEntityStore().getStore(),
                                        "stir",
                                        new Vector3d(feet),
                                        0.45,
                                        g.scale,
                                        name,
                                        g.cls,
                                        1.0,
                                        root);
                            });
                }
            } else if (elapsed < T_HAUL0) {
                double u = KinematicRig.clamp((elapsed - T_CRACK) / (T_HAUL0 - T_CRACK), 0.0, 1.0);
                liftProgress = 0.34 * KinematicRig.ease(u);
                fwdProgress = 0.15 * KinematicRig.ease(u);
                double uFL = KinematicRig.clamp((elapsed - T_FL0) / (T_FL1 - T_FL0), 0.0, 1.0);
                double uFR = KinematicRig.clamp((elapsed - T_FR0) / (T_FR1 - T_FR0), 0.0, 1.0);
                rollRad = -0.18 * Math.sin(uFL * Math.PI) + 0.18 * Math.sin(uFR * Math.PI);
                pitchRad = -0.18 * KinematicRig.ease(u);
                headTuck = 1.0;
            } else if (elapsed < T_SHAKE0) {
                double u = KinematicRig.clamp((elapsed - T_HAUL0) / (T_SHAKE0 - T_HAUL0), 0.0, 1.0);
                double uHaul =
                        KinematicRig.clamp((elapsed - T_HAUL0) / (T_HAUL1 - T_HAUL0), 0.0, 1.0);
                double uLevel =
                        KinematicRig.clamp((elapsed - T_BL0) / (T_SHAKE0 - T_BL0), 0.0, 1.0);
                liftProgress = 0.34 + 0.66 * KinematicRig.ease(u);
                fwdProgress = 0.15 + 0.85 * KinematicRig.ease(u);
                double haulPitch = -0.18 - 0.24 * Math.sin(uHaul * Math.PI * 0.85);
                pitchRad = KinematicRig.lerp(haulPitch, 0.0, KinematicRig.ease(uLevel));
                double uBL = KinematicRig.clamp((elapsed - T_BL0) / (T_BL1 - T_BL0), 0.0, 1.0);
                double uBR = KinematicRig.clamp((elapsed - T_BR0) / (T_BR1 - T_BR0), 0.0, 1.0);
                rollRad = -0.12 * Math.sin(uBL * Math.PI) + 0.12 * Math.sin(uBR * Math.PI);
                headTuck =
                        1.0
                                - KinematicRig.ease(
                                        KinematicRig.clamp(
                                                (elapsed - T_BL0) / (T_SHAKE0 - T_BL0), 0.0, 1.0));

                if (!haulBurst && uHaul >= 0.15) {
                    haulBurst = true;
                    SafeExecutor.on(
                            w,
                            () -> {
                                SleepingTitanManager.effect(
                                        w.getEntityStore().getStore(),
                                        g.kind.swims() ? "splash" : "burst",
                                        new Vector3d(feet),
                                        0.95,
                                        g.scale,
                                        name,
                                        g.cls,
                                        1.0,
                                        root);
                                tearSurfaceSlabs(w, root, g, name, feet, broken, gen, 10, 1.0);
                            });
                }
            } else {
                double u =
                        KinematicRig.clamp((elapsed - T_SHAKE0) / (T_TOTAL - T_SHAKE0), 0.0, 1.0);
                double decay = (1.0 - u) * (1.0 - u);
                liftProgress = 1.0;
                fwdProgress = 1.0;
                rollRad = 0.14 * Math.sin(u * Math.PI * 5.0) * decay;
                yawShake = 0.07 * Math.cos(u * Math.PI * 5.0) * decay;
                headTuck = 0.0;
                if (!shakeSound) {
                    shakeSound = true;
                    SafeExecutor.on(
                            w,
                            () -> {
                                breakContactBlocks(w, parts, builtByName, g, feet, broken, gen);
                                SleepingTitanManager.effect(
                                        w.getEntityStore().getStore(),
                                        "shake",
                                        new Vector3d(feet),
                                        0.75,
                                        g.scale,
                                        name,
                                        g.cls,
                                        1.0,
                                        root);
                            });
                }
                if (ticks % 2 == 0 && u < 0.75 && !g.kind.swims()) {
                    SafeExecutor.on(
                            w,
                            () -> {
                                double ang = TitanEngine.rng.nextDouble() * Math.PI * 2.0;
                                double r = (1.5 + TitanEngine.rng.nextDouble() * 4.5) * g.scale;
                                SleepingTitanManager.dust(
                                        w.getEntityStore().getStore(),
                                        "trickle",
                                        new Vector3d(
                                                endPos.x + Math.cos(ang) * r,
                                                endPos.y + 2.0,
                                                endPos.z + Math.sin(ang) * r),
                                        Math.sqrt(g.scale));
                            });
                }
            }

            Vector3d curPos =
                    new Vector3d(
                            KinematicRig.lerp(backPos.x, endPos.x, fwdProgress),
                            KinematicRig.lerp(startPos.y, endPos.y, liftProgress),
                            KinematicRig.lerp(backPos.z, endPos.z, fwdProgress));
            Quaterniond curRot =
                    new Quaterniond(baseRot).rotateY(yawShake).rotateX(pitchRad).rotateZ(rollRad);

            root.pos.set(curPos);
            root.restRot.rotationY(-TitanEngine.swayYaw).mul(curRot);
            root.localRot.identity();

            if (rootBone != null && !allLimbs.isEmpty()) {
                rootBone.pos.set(curPos);
                rootBone.rot.set(curRot);

                for (KinematicRig.Limb l : allLimbs) {
                    if (!limbT0.containsKey(l)) {
                        l.upper.local.identity().rotateX(-0.25 * headTuck);
                        l.lower.local.identity();
                        continue;
                    }
                    double t0 = limbT0.get(l);
                    double t1 = limbT1.get(l);
                    Vector3d shoulderWorld =
                            curRot.transform(new Vector3d(l.upper.offset)).add(curPos);
                    Vector3d curled =
                            new Vector3d(
                                    shoulderWorld.x,
                                    shoulderWorld.y - 0.52 * l.len,
                                    shoulderWorld.z);
                    Vector3d targetPlant = plantAt.get(l);
                    Vector3d targetStand = standAt.get(l);

                    Vector3d footGoal = new Vector3d();
                    if (elapsed <= t0) {
                        footGoal.set(curled);
                    } else if (elapsed < t1) {
                        double u = KinematicRig.clamp((elapsed - t0) / (t1 - t0), 0.0, 1.0);
                        double h = KinematicRig.ease(u);
                        double arcApex =
                                Math.max(targetPlant.y, feet.y) + (biped ? 3.5 : 4.5) * g.scale;
                        double yArc = Math.sin(u * Math.PI);
                        footGoal.set(
                                KinematicRig.lerp(curled.x, targetPlant.x, h),
                                KinematicRig.lerp(curled.y, targetPlant.y, h)
                                        + (arcApex - Math.max(curled.y, targetPlant.y))
                                                * yArc
                                                * 0.85,
                                KinematicRig.lerp(curled.z, targetPlant.z, h));
                        if (!limbBursted.getOrDefault(l, true) && u >= 0.45) {
                            limbBursted.put(l, true);
                            Vector3d burstAt = new Vector3d(targetPlant);
                            int bIdx = allLimbs.indexOf(l) + 1;
                            SafeExecutor.on(
                                    w,
                                    () -> {
                                        SleepingTitanManager.effect(
                                                w.getEntityStore().getStore(),
                                                g.kind.swims() ? "splash" : "burst",
                                                burstAt,
                                                0.8,
                                                g.scale,
                                                name,
                                                g.cls,
                                                0.85,
                                                root);
                                        tearSurfaceSlabs(
                                                w, root, g, name, burstAt, broken, gen, bIdx, 0.7);
                                    });
                        }
                    } else {
                        double settleU =
                                KinematicRig.clamp(
                                        (elapsed - T_BL0) / (T_SHAKE0 - T_BL0), 0.0, 1.0);
                        footGoal.set(targetPlant).lerp(targetStand, KinematicRig.ease(settleU));
                    }

                    l.loose = false;
                    l.swinging = false;
                    l.contact = true;
                    l.reaching = false;
                    l.at.set(footGoal);
                    l.footRot.set(baseRot);
                    l.solve(curRot, 0.0, Math.max(stepDt, 0.05));
                }

                if (neckBone != null)
                    neckBone.local.identity().rotateX(Math.toRadians(22.0 * headTuck));
                if (headBone != null)
                    headBone.local.identity().rotateX(Math.toRadians(18.0 * headTuck));
            }

            if (elapsed >= T_CRACK && elapsed < T_SHAKE0 && ticks % 2 == 0) {
                SafeExecutor.on(
                        w, () -> breakContactBlocks(w, parts, builtByName, g, feet, broken, gen));
            }
            if (elapsed >= T_CRACK && elapsed < T_SHAKE0 && ticks % 3 == 0 && !g.kind.swims()) {
                SafeExecutor.on(
                        w,
                        () -> {
                            double ang = TitanEngine.rng.nextDouble() * Math.PI * 2.0;
                            double r = (2.0 + TitanEngine.rng.nextDouble() * 5.0) * g.scale;
                            SleepingTitanManager.dust(
                                    w.getEntityStore().getStore(),
                                    "trickle",
                                    new Vector3d(
                                            feet.x + Math.cos(ang) * r,
                                            feet.y + 1.5,
                                            feet.z + Math.sin(ang) * r),
                                    Math.sqrt(g.scale));
                        });
            }

            if (elapsed >= T_TOTAL) finish(true);
        }

        private void finish(boolean ok) {
            if (finished) return;
            finished = true;
            root.pos.set(endPos);
            root.restRot.rotationY(-TitanEngine.swayYaw).mul(baseRot);
            root.localRot.identity();
            if (neckBone != null) neckBone.local.identity();
            if (headBone != null) headBone.local.identity();
            root.waking = null;
            if (ok && root.walker != null) {
                root.walker.started = false;
                root.walker.halt();
                if (wokeBy != null)
                    SafeExecutor.on(w, () -> TitanCombatController.woken(w, root, wokeBy));
            }
        }
    }
}
