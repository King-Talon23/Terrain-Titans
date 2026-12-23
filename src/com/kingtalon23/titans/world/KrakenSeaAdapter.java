package com.kingtalon23.titans.world;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.builtin.weather.components.WeatherTracker;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.weather.config.Weather;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.body.KrakenBody;
import com.kingtalon23.titans.combat.CombatMoveSelector;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class KrakenSeaAdapter implements KrakenBody.Waters {
    private final World w;
    private final TitanPart root;
    private final KrakenBody k;
    private final Map<Long, Integer> shut = new HashMap<>();
    private final Map<Long, Integer> now = new HashMap<>();
    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new java.util.TreeSet<>();

    private static int id(String n) {
        return n == null || n.isEmpty() ? 0 : Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    public KrakenSeaAdapter(World w, TitanPart root, KrakenBody k) {
        this.w = w;
        this.root = root;
        this.k = k;
    }

    @Override
    public void eyes(double open) {
        SafeExecutor.on(
                w,
                () -> {
                    TitanPart p = root;
                    int[] min = RestingBedController.min(k.g, p);
                    if (p.grid == null || min == null) return;
                    Map<Long, String> lids = k.g.lids(open);
                    Set<Long> keys = new HashSet<>(lids.keySet());
                    keys.addAll(now.keySet());
                    int n = 0, kept = 0;
                    for (long key : keys) {
                        int x = TitanShape.kx(key) - min[0],
                                y = TitanShape.ky(key) - min[1],
                                z = TitanShape.kz(key) - min[2];
                        long local = TitanShape.key(x, y, z);
                        int has = p.blockAt(x, y, z);
                        Integer was = now.get(local), grown = shut.get(local);
                        if (grown == null) {
                            if (was != null) continue;
                            grown = has;
                            shut.put(local, has);
                        }
                        if (has != (was != null ? was : grown)) {
                            kept++;
                            continue;
                        }
                        String to = lids.get(key);
                        int id = to == null ? grown : id(to);
                        if (id <= 0 || id == has) {
                            if (to == null) now.remove(local);
                            continue;
                        }
                        var sec = p.sectionAt(x, y, z);
                        if (sec == null) continue;
                        if (BlockOperations.setBlock(
                                p.grid,
                                sec,
                                x,
                                y,
                                z,
                                id,
                                BlockType.getAssetMap().getAsset(id),
                                0,
                                0,
                                BlockReleaseQueue.SILENT)) {
                            n++;
                            if (to == null) now.remove(local);
                            else now.put(local, id);
                        }
                    }
                    TitanEngine.log(
                            String.format(
                                    "KRAKEN %s: its eyes %s (%.0f%%): %d blocks%s",
                                    root.name,
                                    open > 0 ? "open" : "shut",
                                    open * 100,
                                    n,
                                    kept > 0 ? ", " + kept + " left as somebody made them" : ""));
                });
    }

    private final Map<Ref<EntityStore>, Double> inked = new HashMap<>();

    @Override
    public void ink(Vector3d at, double r, double seconds) {
        int fog = Weather.getAssetMap().getIndex(KrakenBody.inkFog);
        TitanEngine.log(
                String.format(
                        "KRAKEN %s: ink at %s, %.0f blocks, %.0f s%s",
                        root.name,
                        TitanEngine.formatVector(at),
                        r,
                        seconds,
                        fog < 0
                                ? "; no weather " + KrakenBody.inkFog + " in the game: dust only"
                                : ", fog " + KrakenBody.inkFog));
        double[] left = {seconds};
        CaveLife.after(
                w,
                0,
                new Runnable() {
                    @Override
                    public void run() {
                        if (!w.isAlive()) return;
                        left[0] -= 0.25;
                        Store<EntityStore> es = w.getEntityStore().getStore();
                        double grow = Math.min(1, 0.35 + (seconds - left[0]) / 2.5),
                                rr = r * grow,
                                thin = left[0] < 2 ? left[0] / 2 : 1;
                        for (int i = 0; i < (int) (8 * thin) + 1; i++) {
                            double a = TitanEngine.rng.nextDouble() * 6.283,
                                    d = rr * Math.sqrt(TitanEngine.rng.nextDouble());
                            SleepingTitanManager.dust(
                                    es,
                                    "murk",
                                    new Vector3d(
                                            at.x + Math.sin(a) * d,
                                            k.line
                                                    - 5 * k.scale
                                                    + TitanEngine.rng.nextDouble() * 8 * k.scale,
                                            at.z + Math.cos(a) * d),
                                    2.4 * Math.sqrt(k.scale),
                                    "Soil_Clay_Black");
                        }
                        for (PlayerRef pr : w.getPlayerRefs()) {
                            Ref<EntityStore> ref = pr.getReference();
                            if (pr.getTransform() == null
                                    || ref == null
                                    || !ref.isValid()
                                    || ref.getStore() != es) continue;
                            Vector3d p = pr.getTransform().getPosition();
                            boolean in =
                                    left[0] > 0.5
                                            && Math.hypot(p.x - at.x, p.z - at.z) < rr
                                            && p.y < k.line + 6 * k.scale
                                            && p.y > k.line - 14 * k.scale;
                            WeatherTracker t =
                                    es.getComponent(ref, WeatherTracker.getComponentType());
                            if (t == null || fog < 0) continue;
                            if (in && !inked.containsKey(ref)) {
                                if (t.tryClaimOverride(ref, fog)) {
                                    inked.put(ref, 0.0);
                                    TitanEngine.log(
                                            "KRAKEN "
                                                    + root.name
                                                    + ": "
                                                    + pr.getUsername()
                                                    + " is in its ink");
                                }
                            } else if (!in && inked.containsKey(ref)) {
                                t.releaseOverride(ref);
                                inked.remove(ref);
                            }
                        }
                        if (left[0] > 0) CaveLife.after(w, 0.25, this);
                        else {
                            for (Ref<EntityStore> ref : new ArrayList<>(inked.keySet())) {
                                if (ref.isValid()) {
                                    WeatherTracker t =
                                            es.getComponent(ref, WeatherTracker.getComponentType());
                                    if (t != null) t.releaseOverride(ref);
                                }
                            }
                            inked.clear();
                        }
                    }
                });
    }

    @Override
    public void whirl(Vector3d at, double r, double push, double seconds, double turn) {
        TitanEngine.log(
                String.format(
                        "KRAKEN %s: whirlpool at %s, %.0f blocks, %.1f blocks/s, %.0f s",
                        root.name, TitanEngine.formatVector(at), r, push, seconds));
        double[] left = {seconds};
        Set<Object> told = new HashSet<>();
        CaveLife.after(
                w,
                0,
                new Runnable() {
                    @Override
                    public void run() {
                        if (!w.isAlive() || root.dying != null) return;
                        left[0] -= 0.13;
                        Store<EntityStore> es = w.getEntityStore().getStore();
                        double f = Math.min(1, Math.min((seconds - left[0]) / 1.2, left[0] / 1.5));
                        Vector3d c = new Vector3d(k.pos.x, k.line, k.pos.z);
                        for (PlayerRef pr : w.getPlayerRefs()) {
                            Ref<EntityStore> ref = pr.getReference();
                            if (pr.getTransform() == null
                                    || ref == null
                                    || !ref.isValid()
                                    || ref.getStore() != es
                                    || TitanCombatController.creative(es, ref)) continue;
                            Vector3d p = pr.getTransform().getPosition();
                            Vector3d v = flow(c, p, r, push * f, turn);
                            if (v == null) continue;
                            if (told.add(pr))
                                TitanEngine.log(
                                        String.format(
                                                "KRAKEN %s: the whirlpool takes %s round, %.1f"
                                                        + " blocks/s",
                                                root.name, pr.getUsername(), v.length()));
                            CombatMoveSelector.shove(w, es, ref, v);
                        }
                        es.forEachChunk(
                                BoatComponent.getComponentType(),
                                (chunk, buffer) -> {
                                    for (int i = 0; i < chunk.size(); i++) {
                                        TransformComponent tr =
                                                chunk.getComponent(
                                                        i, TransformComponent.getComponentType());
                                        MountedByComponent by =
                                                chunk.getComponent(
                                                        i, MountedByComponent.getComponentType());
                                        if (tr == null
                                                || by != null && !by.getPassengers().isEmpty())
                                            continue;
                                        Vector3d v = flow(c, tr.getPosition(), r, push * f, turn);
                                        if (v != null)
                                            tr.getPosition().add(v.x * 0.13, 0, v.z * 0.13);
                                    }
                                });
                        if (SleepingTitanManager.clock % 2 == 0)
                            for (int i = 0; i < 10; i++) {
                                double a = TitanEngine.rng.nextDouble() * 6.283,
                                        d = (0.3 + 0.7 * TitanEngine.rng.nextDouble()) * r;
                                SleepingTitanManager.dust(
                                        es,
                                        "swell",
                                        new Vector3d(
                                                c.x + Math.sin(a) * d,
                                                c.y + 0.1,
                                                c.z + Math.cos(a) * d),
                                        1.1 * Math.sqrt(k.scale));
                            }
                        if (left[0] > 0) CaveLife.after(w, 0.13, this);
                    }
                });
    }

    private Vector3d flow(Vector3d c, Vector3d p, double r, double push, double turn) {
        double dx = p.x - c.x, dz = p.z - c.z, d = Math.hypot(dx, dz);
        if (d > r
                || d < 6 * k.scale
                || Math.abs(p.y - c.y) > 5
                || Double.isNaN(
                        OceanWaterAdapter.surface(
                                w,
                                (int) Math.floor(p.x),
                                (int) Math.floor(p.z),
                                (int) Math.floor(p.y) - 1))) return null;
        double v = push * Math.sqrt(1 - d / r) + 1.5;
        return new Vector3d(
                -dz / d * turn * v - dx / d * 0.45 * v,
                -0.15,
                dx / d * turn * v - dz / d * 0.45 * v);
    }

    @Override
    public int reef(Vector3d at, double r, int most) {
        if (TitanCombatController.nearSpawn(w, at)
                || PlayerClaimTracker.lives(w, at.x, at.z, 30 + r) != null
                || !k.open(at.x, at.z)) {
            TitanEngine.log(
                    "KRAKEN "
                            + root.name
                            + ": the reef there is by somebody's home or the spawn: it breaks"
                            + " nothing");
            return 0;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        int n = 0,
                x0 = (int) Math.floor(at.x),
                z0 = (int) Math.floor(at.z),
                low = (int) Math.floor(k.line);
        List<int[]> all = new ArrayList<>();
        for (int x = x0 - (int) r; x <= x0 + r; x++)
            for (int z = z0 - (int) r; z <= z0 + r; z++) {
                if (Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z) > r) continue;
                for (int y = low + 8; y >= low; y--) {
                    int id = TitanEngine.worldBlock(w, x, y, z);
                    if (id <= 0) continue;
                    if (natural(x, y, z, id)) all.add(new int[] {x, y, z, id});
                    break;
                }
            }
        all.sort((a, b) -> b[1] - a[1]);
        for (int[] c : all) {
            if (n >= most) break;
            if (BlockReleaseQueue.set(
                    w,
                    c[0],
                    c[1],
                    c[2],
                    c[3],
                    0,
                    0,
                    0,
                    n % 4 == 0 ? 0 : BlockReleaseQueue.SILENT)) {
                n++;
                if (n % 3 == 0)
                    SleepingTitanManager.dust(
                            es,
                            "crash",
                            new Vector3d(
                                    c[0] + 0.5,
                                    c[1] + 1.5 + 3 * TitanEngine.rng.nextDouble(),
                                    c[2] + 0.5),
                            0.8);
            }
        }
        return n;
    }

    private boolean natural(int x, int y, int z, int id) {
        if (PlayerClaimTracker.put(w).at(x, y, z, id)) return false;
        String n = TitanEngine.blockName(id);
        return n.startsWith("Soil_Sand")
                || n.startsWith("Soil_Gravel")
                || n.startsWith("Rock_")
                || n.startsWith("Plant_Coral")
                || n.startsWith("Plant_Seaweed")
                || n.startsWith("Deco_Coral")
                || n.startsWith("Rubble_")
                || n.startsWith("Plant_Grass");
    }

    @Override
    public void drags(Vector3d grip, Vector3d moves) {
        SafeExecutor.on(
                w,
                () -> {
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    es.forEachChunk(
                            BoatComponent.getComponentType(),
                            (chunk, buffer) -> {
                                for (int i = 0; i < chunk.size(); i++) {
                                    TransformComponent tr =
                                            chunk.getComponent(
                                                    i, TransformComponent.getComponentType());
                                    MountedByComponent by =
                                            chunk.getComponent(
                                                    i, MountedByComponent.getComponentType());
                                    if (tr == null || by != null && !by.getPassengers().isEmpty())
                                        continue;
                                    Vector3d a = tr.getPosition();
                                    if (a.distance(grip) > 6 * k.scale + 2) continue;
                                    a.lerp(grip, 0.35);
                                }
                            });
                });
    }

    @Override
    public void shows(String what, Vector3d at, double size) {
        switch (what) {
            case "pour" -> k.shows.at("splash", at, size);
            case "slam" -> {
                k.shows.at("splash", at, size);
                for (int i = 0; i < 10; i++) {
                    double a = i * Math.PI / 5;
                    k.shows.at(
                            "splash",
                            new Vector3d(at)
                                    .add(Math.sin(a) * 5 * k.scale, 0, Math.cos(a) * 5 * k.scale),
                            0.7 * size);
                }
            }
            case "tremor" -> k.shows.at("ring", at, size);
            case "wakes" -> {
                k.shows.at("bubbles", at, size);
                k.shows.at("splash", at, size);
            }
            default -> k.shows.at(what, at, size);
        }
    }
}
