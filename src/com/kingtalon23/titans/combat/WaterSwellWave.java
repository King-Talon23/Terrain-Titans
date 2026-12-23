package com.kingtalon23.titans.combat;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.OceanWaterAdapter;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

final class WaterSwellWave {
    private static final int WAYS = 48;
    private static final List<WaterSwellWave> all = new ArrayList<>();
    private static final List<Adrift> adrift = new ArrayList<>();

    private static final class Adrift {
        World w;
        Ref<EntityStore> boat;
        final Vector3d v = new Vector3d();
    }

    private World w;
    private TitanPart root;
    private String name;
    private final Vector3d at = new Vector3d();
    private double r, speed, far, push, size, wait, t;
    private boolean pushes;
    private final boolean[] ends = new boolean[WAYS];
    private final Set<Object> told = new HashSet<>();

    static void start(
            World w,
            TitanPart root,
            Vector3d at,
            double from,
            double speed,
            double far,
            double push,
            double size,
            boolean pushes) {
        WaterSwellWave a = new WaterSwellWave();
        a.w = w;
        a.root = root;
        a.name = root.name;
        a.at.set(at);
        a.r = from;
        a.speed = speed;
        a.far = far;
        a.push = push;
        a.size = size;
        a.pushes = pushes;
        all.add(a);
        TitanEngine.log(
                String.format(
                        "SWELL %s: a wave runs out from %s, %.0f blocks far at %.0f blocks/s",
                        a.name, TitanEngine.formatVector(at), far, speed));
    }

    static void clear() {
        all.clear();
        adrift.clear();
    }

    static void tick(World w, Store<EntityStore> es, double dt) {
        for (Iterator<WaterSwellWave> i = all.iterator(); i.hasNext(); ) {
            WaterSwellWave a = i.next();
            if (a.w == w && a.runs(es, dt)) i.remove();
        }
        if (!adrift.isEmpty()) SafeExecutor.on(w, () -> drifts(w, es, dt));
    }

    private boolean open(double x, double z) {
        return !Double.isNaN(
                OceanWaterAdapter.surface(
                        w, (int) Math.floor(x), (int) Math.floor(z), (int) Math.floor(at.y) - 1));
    }

    private int way(double x, double z) {
        return Math.floorMod(
                (int) Math.floor((Math.atan2(x - at.x, z - at.z) / (2 * Math.PI)) * WAYS), WAYS);
    }

    private boolean runs(Store<EntityStore> es, double dt) {
        t += dt;
        r += speed * dt;
        if (r > far) return true;
        double v = push * Math.pow(1 - r / far, 0.6);
        if ((wait -= dt) <= 0) {
            wait = 0.13;
            if (pushes)
                for (PlayerRef p : w.getPlayerRefs()) {
                    Ref<EntityStore> ref = p.getReference();
                    if (p.getTransform() == null
                            || ref == null
                            || !ref.isValid()
                            || ref.getStore() != es
                            || TitanCombatController.creative(es, ref)) continue;
                    Vector3d a = p.getTransform().getPosition();
                    double d = Math.hypot(a.x - at.x, a.z - at.z);
                    if (Math.abs(d - r) > 2.6
                            || d < 1
                            || Math.abs(a.y - at.y) > 5
                            || ends[way(a.x, a.z)]
                            || !open(a.x, a.z)
                            || CameraQuakeEffects.ridden(root, a) != null) continue;
                    if (told.add(p))
                        TitanEngine.log(
                                String.format(
                                        "SWELL %s: takes %s along, %.1f blocks/s, %.0f blocks from"
                                                + " where it began",
                                        name, p.getUsername(), v, d));
                    CombatMoveSelector.shove(
                            w,
                            es,
                            ref,
                            new Vector3d((a.x - at.x) / d * v, 0.22 * v, (a.z - at.z) / d * v));
                }
            SafeExecutor.on(w, () -> boats(es, v));
        }
        if (SleepingTitanManager.clock % 2 != 0) return false;
        int n = (int) KinematicRig.clamp(r * 0.55, 12, 44);
        double turn = TitanEngine.rng.nextDouble() * 6;
        List<Vector3d> crest = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = turn + i * Math.PI * 2 / n,
                    x = at.x + Math.sin(a) * r,
                    z = at.z + Math.cos(a) * r;
            int k = way(x, z);
            if (ends[k]) continue;
            if (!open(x, z)) {
                ends[k] = true;
                continue;
            }
            crest.add(new Vector3d(x, at.y + 0.1, z));
        }
        double big = size * (1 - 0.6 * r / far);
        SafeExecutor.on(
                w,
                () -> {
                    for (Vector3d c : crest) SleepingTitanManager.dust(es, "swell", c, big);
                });
        return false;
    }

    private void boats(Store<EntityStore> es, double v) {
        es.forEachChunk(
                BoatComponent.getComponentType(),
                (chunk, buffer) -> {
                    for (int i = 0; i < chunk.size(); i++) {
                        TransformComponent tr =
                                chunk.getComponent(i, TransformComponent.getComponentType());
                        if (tr == null) continue;
                        Vector3d a = tr.getPosition();
                        double d = Math.hypot(a.x - at.x, a.z - at.z);
                        if (Math.abs(d - r) > 3
                                || d < 1
                                || Math.abs(a.y - at.y) > 4
                                || ends[way(a.x, a.z)]) continue;
                        MountedByComponent by =
                                chunk.getComponent(i, MountedByComponent.getComponentType());
                        boolean empty = by == null || by.getPassengers().isEmpty();
                        Ref<EntityStore> ref = chunk.getReferenceTo(i);
                        if (told.add(ref))
                            TitanEngine.log(
                                    String.format(
                                            "SWELL %s: %s boat at %s is taken along, %.1f blocks/s",
                                            name,
                                            empty ? "an empty" : "a manned",
                                            TitanEngine.formatVector(a),
                                            v));
                        if (!empty) continue;
                        Adrift b = null;
                        for (Adrift o : adrift) if (o.boat == ref) b = o;
                        if (b == null) {
                            b = new Adrift();
                            b.w = w;
                            b.boat = ref;
                            adrift.add(b);
                        }
                        b.v.set((a.x - at.x) / d * v, 0, (a.z - at.z) / d * v);
                    }
                });
    }

    private static void drifts(World w, Store<EntityStore> es, double dt) {
        for (Iterator<Adrift> i = adrift.iterator(); i.hasNext(); ) {
            Adrift b = i.next();
            if (b.w != w) continue;
            TransformComponent tr =
                    b.boat.isValid() && b.boat.getStore() == es
                            ? es.getComponent(b.boat, TransformComponent.getComponentType())
                            : null;
            MountedByComponent by =
                    tr == null
                            ? null
                            : es.getComponent(b.boat, MountedByComponent.getComponentType());
            b.v.mul(Math.exp(-1.1 * dt));
            if (tr == null || b.v.length() < 0.4 || by != null && !by.getPassengers().isEmpty()) {
                i.remove();
                continue;
            }
            Vector3d a = tr.getPosition(), to = new Vector3d(b.v).normalize(1.6).add(a);
            int y = (int) Math.floor(a.y + 0.3);
            if (Double.isNaN(
                            OceanWaterAdapter.surface(
                                    w, (int) Math.floor(to.x), (int) Math.floor(to.z), y))
                    || TitanEngine.isSolid(
                            TitanEngine.worldBlock(
                                    w, (int) Math.floor(to.x), y, (int) Math.floor(to.z)))) {
                i.remove();
                continue;
            }
            a.add(b.v.x * dt, 0, b.v.z * dt);
        }
    }
}
