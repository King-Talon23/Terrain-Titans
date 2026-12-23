package com.kingtalon23.titans.combat;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.behavior.VillageLife;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.OverhangCollapseTracker;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class ThrownBoulder {
    static final class Rider {
        final com.hypixel.hytale.component.Ref<EntityStore> ref;
        final boolean player, froze;
        final Vector3d localOffset;
        final float yaw;
        int animTick;

        Rider(
                com.hypixel.hytale.component.Ref<EntityStore> ref,
                boolean player,
                boolean froze,
                Vector3d localOffset,
                float yaw) {
            this.ref = ref;
            this.player = player;
            this.froze = froze;
            this.localOffset = localOffset;
            this.yaw = yaw;
        }
    }

    public final List<TitanPart> chunks = new ArrayList<>();
    final List<Rider> riders = new ArrayList<>();
    final List<int[]> cells;
    private final List<Vector3d> own = new ArrayList<>();
    private final Vector3d mid = new Vector3d(), shift = new Vector3d();
    private Quaterniond first;
    boolean ready;

    ThrownBoulder(List<int[]> cells) {
        this.cells = cells;
        for (int[] c : cells) mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        mid.div(cells.size());
    }

    static int depth(int x, int z, double radius, double depth, long seed) {
        double q = Math.hypot(x, z) / radius, a = Math.atan2(z, x), p = (seed & 1023) * 0.37;
        q += 0.07 * Math.sin(3 * a + p) + 0.05 * Math.sin(7 * a + 2.1 * p);
        if (q >= 1) return 0;
        double d = depth * (1 - Math.pow(Math.max(0, q), 1.8)),
                rough =
                        0.11
                                * depth
                                * (Math.sin(x * 1.9 + p) * Math.cos(z * 1.6 - p)
                                        + 0.5 * Math.sin((x + z) * 2.7 + p));
        return d < 1.5 ? 0 : (int) Math.max(1, Math.round(d + rough * Math.min(1, d / 3)));
    }

    static int pieces(double scale, int at1) {
        return (int)
                KinematicRig.clamp(
                        Math.round(at1 * Math.cbrt(scale)), Math.min(3, at1), Math.max(5, at1));
    }

    static List<List<int[]>> split(
            List<int[]> cells, int n, int small1, double radius, Random rng) {
        double cx = 0, cy = 0, cz = 0, turn = rng.nextDouble() * 6;
        for (int[] c : cells) {
            cx += c[0];
            cy += c[1];
            cz += c[2];
        }
        cx /= cells.size();
        cy /= cells.size();
        cz /= cells.size();
        List<double[]> seeds = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = turn + (i + 0.5 * rng.nextDouble()) * Math.PI * 2 / n,
                    r = (0.4 + 0.25 * rng.nextDouble()) * radius;
            seeds.add(
                    new double[] {
                        cx + Math.cos(a) * r,
                        cy + (rng.nextDouble() - 0.5) * 0.5 * radius,
                        cz + Math.sin(a) * r
                    });
        }
        while (true) {
            List<List<int[]>> out = new ArrayList<>();
            for (int i = 0; i < seeds.size(); i++) out.add(new ArrayList<>());
            for (int[] c : cells) {
                int best = 0;
                double near = 1e18;
                for (int i = 0; i < seeds.size(); i++) {
                    double[] s = seeds.get(i);
                    double d =
                            (c[0] - s[0]) * (c[0] - s[0])
                                    + (c[1] - s[1]) * (c[1] - s[1])
                                    + (c[2] - s[2]) * (c[2] - s[2]);
                    if (d < near) {
                        near = d;
                        best = i;
                    }
                }
                out.get(best).add(c);
            }
            int small = -1;
            for (int i = 0; i < out.size(); i++)
                if (out.get(i).size() < Math.max(6, cells.size() / (6 * n))) small = i;
            if (small < 0 || seeds.size() == 1) {
                crumbs(out, cells, small1, radius, rng);
                return out;
            }
            seeds.remove(small);
        }
    }

    private static void crumbs(
            List<List<int[]>> out, List<int[]> cells, int want, double radius, Random rng) {
        int big = out.size();
        if (cells.size() < 150) return;
        double r = KinematicRig.clamp(radius * 0.19, 1.2, 2.6);
        for (int tries = 0; out.size() < big + want && tries < 40; tries++) {
            List<int[]> of = out.get(rng.nextInt(big));
            int[] m = of.get(rng.nextInt(of.size()));
            double top = -1e9, x = 0, z = 0;
            for (int[] c : cells) {
                top = Math.max(top, c[1]);
                x += c[0];
                z += c[2];
            }
            if (top - m[1] < 2
                    || Math.hypot(m[0] - x / cells.size(), m[2] - z / cells.size()) < 0.45 * radius)
                continue;
            List<int[]> l = new ArrayList<>();
            for (int[] c : of)
                if (Math.hypot(Math.hypot(c[0] - m[0], c[2] - m[2]), c[1] - m[1]) <= r) l.add(c);
            if (l.size() < 5 || of.size() - l.size() < 40) continue;
            of.removeAll(l);
            out.add(l);
        }
    }

    void pose(TitanAttack a, Vector3d out, Quaterniond rot) {
        a.carry();
        if (first == null) {
            first = new Quaterniond(a.loadRot).conjugate();
            shift.set(mid).sub(a.load);
        }
        rot.set(a.loadRot).mul(first);
        double from = a.move.load.get(1).t(),
                over = Math.min(0.8, a.move.toss.cock - from),
                up = over < 0.05 ? 0 : KinematicRig.ease((a.t - from) / over);
        out.set(shift).mul(1 - up).add(a.load);
    }

    void still(KinematicRig.Bone root) {
        Quaterniond back = new Quaterniond(root.rot).conjugate();
        for (int i = 0; i < chunks.size(); i++) {
            TitanPart p = chunks.get(i);
            p.localRot.set(back);
            back.transform(new Vector3d(own.get(i)).sub(root.pos), p.offset);
        }
    }

    public Vector3d origin(int i) {
        return new Vector3d(own.get(i)).sub(chunks.get(i).pivot).round();
    }

    Vector3d middle() {
        return new Vector3d(mid);
    }

    static ThrownBoulder made(TitanPart p, List<int[]> cells) {
        ThrownBoulder b = new ThrownBoulder(cells);
        b.chunks.add(p);
        b.own.add(new Vector3d(p.pos));
        b.ready = true;
        return b;
    }

    static ThrownBoulder tear(
            World w,
            Store<EntityStore> es,
            String name,
            List<int[]> cells,
            MoveLibrary.Toss how,
            double scale,
            double radius,
            TitanPart root,
            Consumer<ThrownBoulder> done,
            Runnable failed) {
        ThrownBoulder b = new ThrownBoulder(cells);
        List<List<int[]>> parts =
                split(cells, pieces(scale, how.pieces), how.crumbs, radius, TitanEngine.rng);
        int[] left = {parts.size()};
        for (List<int[]> l : parts) {
            TitanPart p =
                    BlockReleaseQueue.tear(
                            w,
                            es,
                            name + (char) ('a' + b.chunks.size()),
                            l,
                            root,
                            false,
                            x -> {},
                            q -> {
                                if (b.chunks.isEmpty() || --left[0] > 0) return;
                                CaveLife.after(
                                        w,
                                        1.35,
                                        () -> {
                                            if (b.chunks.isEmpty()) return;
                                            for (int from = 0; from < cells.size(); from += 3500) {
                                                List<int[]> some =
                                                        cells.subList(
                                                                from,
                                                                Math.min(
                                                                        cells.size(), from + 3500));
                                                TitanEngine.later(
                                                        w,
                                                        1,
                                                        () -> {
                                                            for (int[] c : some)
                                                                BlockReleaseQueue.set(
                                                                        w,
                                                                        c[0],
                                                                        c[1],
                                                                        c[2],
                                                                        c[3],
                                                                        0,
                                                                        0,
                                                                        0,
                                                                        BlockReleaseQueue.SILENT);
                                                        });
                                            }
                                            CaveLife.after(
                                                    w,
                                                    0.35,
                                                    () -> {
                                                        if (b.chunks.isEmpty()) return;
                                                        OverhangCollapseTracker.decayLeaves(
                                                                w, cells);
                                                        b.ready = true;
                                                        done.accept(b);
                                                    });
                                        });
                            });
            if (p == null) {
                for (TitanPart prev : b.chunks) {
                    TitanEngine.removePart(prev);
                    TitanEngine.parts.remove(prev);
                    root.children.remove(prev);
                }
                b.chunks.clear();
                b.own.clear();
                failed.run();
                return b;
            }
            b.chunks.add(p);
            b.own.add(new Vector3d(p.pos));
        }
        return b;
    }

    void captureRiders(World w, Store<EntityStore> es, double radius, TitanPart root) {
        java.util.Map<Long, Integer> topByCol = new java.util.HashMap<>();
        for (int[] c : cells) {
            if (!TitanEngine.isSolid(c[3])) continue;
            long k = TitanShape.key(c[0], 0, c[2]);
            Integer prev = topByCol.get(k);
            if (prev == null || c[1] > prev) topByCol.put(k, c[1]);
        }
        TitanCombatController.beasts(
                es,
                mid,
                radius + 8,
                (ref, pos) -> {
                    if (ref == null || !ref.isValid() || ref.getStore() != es) return;
                    Integer surfaceY = null;
                    int bx = (int) Math.floor(pos.x), bz = (int) Math.floor(pos.z);
                    for (int dx = -1; dx <= 1 && surfaceY == null; dx++)
                        for (int dz = -1; dz <= 1 && surfaceY == null; dz++) {
                            Integer ty = topByCol.get(TitanShape.key(bx + dx, 0, bz + dz));
                            if (ty != null && pos.y >= ty - 2.5 && pos.y <= ty + 4.5) surfaceY = ty;
                        }
                    if (surfaceY == null) return;
                    boolean alreadyFrozen =
                            es.getArchetype(ref)
                                    .contains(
                                            com.hypixel.hytale.server.core.entity.Frozen
                                                    .getComponentType());
                    if (!alreadyFrozen)
                        es.ensureComponent(
                                ref,
                                com.hypixel.hytale.server.core.entity.Frozen.getComponentType());
                    var tr =
                            es.getComponent(
                                    ref,
                                    com.hypixel.hytale.server.core.modules.entity.component
                                            .TransformComponent.getComponentType());
                    float yaw =
                            tr != null
                                    ? tr.getRotation().yaw()
                                    : (float)
                                            Math.atan2(
                                                    -(root.pos.x - pos.x), -(root.pos.z - pos.z));
                    Vector3d stand = new Vector3d(pos.x, surfaceY + 1.08, pos.z).sub(mid);
                    riders.add(new Rider(ref, false, !alreadyFrozen, stand, yaw));
                    VillageLife.playNpcStatus(es, ref, "Petrified");
                    TitanEngine.log(
                            String.format(
                                    "BOULDER %s: creature trapped on lifted ground slab at (%.1f,"
                                            + " %.1f, %.1f)",
                                    root.name, pos.x, surfaceY + 1.08, pos.z));
                });
    }

    void releaseRiders(World w, Store<EntityStore> es, @Nullable Vector3d velocity) {
        if (riders.isEmpty()) return;
        List<Rider> copy = new ArrayList<>(riders);
        riders.clear();
        Vector3d vel = velocity == null ? null : new Vector3d(velocity);
        SafeExecutor.on(
                w,
                () -> {
                    for (Rider r : copy) {
                        if (r.ref == null || !r.ref.isValid() || r.ref.getStore() != es) continue;
                        if (!r.player) {
                            es.tryRemoveComponent(
                                    r.ref,
                                    com.hypixel.hytale.server.core.entity.Frozen
                                            .getComponentType());
                            VillageLife.playNpcStatus(es, r.ref, null);
                        }
                        if (vel != null)
                            CombatMoveSelector.shove(
                                    w,
                                    es,
                                    r.ref,
                                    new Vector3d(
                                            vel.x * 0.45,
                                            Math.max(-28, vel.y * 0.55),
                                            vel.z * 0.45));
                    }
                });
    }

    void hold(TitanAttack a, KinematicRig.Bone root, World w, Store<EntityStore> es) {
        Vector3d at = new Vector3d();
        Quaterniond rot = new Quaterniond(), back = new Quaterniond(root.rot).conjugate();
        pose(a, at, rot);
        for (int i = 0; i < chunks.size(); i++) {
            TitanPart p = chunks.get(i);
            p.localRot.set(back).mul(rot);
            back.transform(
                    rot.transform(new Vector3d(own.get(i)).sub(mid)).add(at).sub(root.pos),
                    p.offset);
        }
        if (!riders.isEmpty()) {
            Vector3d slabAt = new Vector3d(at), titanPos = new Vector3d(root.pos);
            Quaterniond slabRot = new Quaterniond(rot);
            SafeExecutor.on(
                    w,
                    () -> {
                        for (int i = riders.size() - 1; i >= 0; i--) {
                            Rider r = riders.get(i);
                            if (r.ref == null
                                    || !r.ref.isValid()
                                    || r.ref.getStore() != es
                                    || es.getArchetype(r.ref)
                                            .contains(
                                                    com.hypixel.hytale.server.core.modules.entity
                                                            .damage.DeathComponent
                                                            .getComponentType())) {
                                riders.remove(i);
                                continue;
                            }
                            Vector3d wp =
                                    slabRot.transform(new Vector3d(r.localOffset)).add(slabAt);
                            float faceTitan =
                                    (float) Math.atan2(-(titanPos.x - wp.x), -(titanPos.z - wp.z));
                            var bodyRot =
                                    new com.hypixel.hytale.math.vector.Rotation3f(0, faceTitan, 0);
                            var headRot =
                                    new com.hypixel.hytale.math.vector.Rotation3f(
                                            -0.28f, faceTitan, 0);
                            es.putComponent(
                                    r.ref,
                                    com.hypixel.hytale.server.core.modules.entity.teleport.Teleport
                                            .getComponentType(),
                                    com.hypixel.hytale.server.core.modules.entity.teleport.Teleport
                                            .createExact(wp, bodyRot, headRot)
                                            .withoutVelocityReset());
                            if (++r.animTick % 26 == 1) {
                                VillageLife.playNpcStatus(
                                        es,
                                        r.ref,
                                        (r.animTick / 26) % 2 == 0 ? "Flee" : "Petrified");
                            }
                        }
                    });
        }
    }

    boolean whole() {
        return ready
                && !chunks.isEmpty()
                && chunks.stream().allMatch(p -> p.state == TitanPart.State.ATTACHED);
    }

    @Nullable
    Vector3d under(String[] block) {
        TitanPart p = chunks.get(TitanEngine.rng.nextInt(chunks.size()));
        TitanPart.Cell low = null;
        for (int i = 0; i < 6; i++) {
            TitanPart.Cell c = p.blocks.get(TitanEngine.rng.nextInt(p.blocks.size()));
            if (low == null || c.y() < low.y()) low = c;
        }
        if (low == null) return null;
        block[0] = TitanEngine.blockName(low.id());
        return p.rot.transform(new Vector3d(low.x() + 0.5, low.y(), low.z() + 0.5).sub(p.pivot))
                .add(p.pos);
    }
}
