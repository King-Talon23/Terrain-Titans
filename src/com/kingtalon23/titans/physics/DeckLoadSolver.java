package com.kingtalon23.titans.physics;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.*;

public final class DeckLoadSolver {
    public record Reaction(double left, double right, double moment) {}

    public static Reaction beam(double weight, int left, int right) {
        if (left < 0 && right < 0) return new Reaction(0, 0, Double.POSITIVE_INFINITY);
        if (left < 0) return new Reaction(0, weight, weight * right);
        if (right < 0) return new Reaction(weight, 0, weight * left);
        if (left + right == 0) return new Reaction(weight / 2, weight / 2, 0);
        return new Reaction(
                weight * right / (left + right),
                weight * left / (left + right),
                weight * left * right / (left + right));
    }

    private record Damage(int id, double value, long tick) {}

    private static final Map<World, Map<Long, Damage>> wear = new WeakHashMap<>();
    private static final Map<TitanPart, Long> lastLog = new WeakHashMap<>();

    private static int span(FootstepCrushHandler.Live land, int x, int y, int z, int dx, int dz) {
        for (int i = 0; i <= 16; i++, x += dx, z += dz) {
            int id = land.id(x, y, z);
            if (id == Integer.MIN_VALUE) return -2;
            if (id <= 0 || BreakMaterial.of(id) != BreakMaterial.PLANK) return -1;
            int below = land.id(x, y - 1, z);
            if (below == Integer.MIN_VALUE) return -2;
            if (land.solid(below)) return i;
        }
        return -2;
    }

    private static Reaction along(
            FootstepCrushHandler.Live land, int x, int y, int z, int dx, int dz, double pressure) {
        int a = span(land, x, y, z, dx, dz), b = span(land, x, y, z, -dx, -dz);
        return a == -2 || b == -2 ? null : beam(pressure, a, b);
    }

    public static void tick(World w) {
        if (!FootstepCrushHandler.on) return;
        var damage = wear.computeIfAbsent(w, key -> new HashMap<>());
        if (TitanEngine.ticks % 300 == 0)
            damage.values().removeIf(d -> TitanEngine.ticks - d.tick > 3600);
        var land = new FootstepCrushHandler.Live(w);
        for (var root : new ArrayList<>(TitanEngine.parts)) {
            TitanBody body = root.walker;
            if (body == null
                    || root.state != TitanPart.State.HOVER
                    || TitanCombatController.nearSpawn(w, root.pos)) continue;
            var legs = body.supports();
            int count = 0;
            for (var leg : legs) if (leg.contact && leg.alive()) count++;
            for (var leg : legs)
                if (leg.contact && leg.alive()) {
                    int cx = (int) Math.floor(leg.at.x),
                            cz = (int) Math.floor(leg.at.z),
                            y = (int) Math.floor(leg.at.y);
                    if (land.id(cx, y, cz) == 0) y--;
                    int r = Math.min(2, Math.max(0, (int) Math.floor(leg.half * 0.85)));
                    double area = Math.max(1, 2 * leg.half * (leg.toe - leg.heel));
                    double pressure = root.blocks.size() / (Math.max(1, count) * area);
                    List<int[]> cracks = new ArrayList<>(), broken = new ArrayList<>();
                    Reaction peakGov = null;
                    double peakStress = 0, peakLoad = 0;
                    int peakX = cx, peakZ = cz;
                    for (int dx = -r; dx <= r; dx++)
                        for (int dz = -r; dz <= r; dz++) {
                            int x = cx + dx, z = cz + dz;
                            int id = land.id(x, y, z);
                            if (id <= 0
                                    || BreakMaterial.of(id) != BreakMaterial.PLANK
                                    || land.solid(land.id(x, y - 1, z))) continue;
                            if (!land.breaks(x, y, z, id)) continue;
                            Reaction across = along(land, x, y, z, 1, 0, pressure),
                                    lengthwise = along(land, x, y, z, 0, 1, pressure);
                            if (across == null || lengthwise == null) continue;
                            Reaction gov = across.moment <= lengthwise.moment ? across : lengthwise;
                            double stress = Math.min(3, gov.moment / BreakMaterial.PLANK.energy());
                            if (stress > peakStress) {
                                peakStress = stress;
                                peakGov = gov;
                                peakX = x;
                                peakZ = z;
                            }
                            if (stress <= 0.65) continue;
                            long key = TitanShape.key(x, y, z);
                            Damage old = damage.get(key);
                            double load =
                                    (old != null && old.id == id ? old.value : 0)
                                            + 0.22 * (stress - 0.65);
                            if (load > peakLoad) peakLoad = load;
                            damage.put(key, new Damage(id, load, TitanEngine.ticks));
                            if (load < 1) cracks.add(new int[] {x, y, z, (int) (100 * (1 - load))});
                            else {
                                broken.add(new int[] {x, y, z, id});
                                damage.remove(key);
                            }
                        }
                    if (!cracks.isEmpty()) FootstepCrushHandler.crack(w, cracks);
                    if (peakGov != null
                            && TitanEngine.ticks - lastLog.getOrDefault(root, -100L) >= 18) {
                        lastLog.put(root, TitanEngine.ticks);
                        TitanEngine.log(
                                String.format(
                                        "DECK LOAD %s at %d,%d,%d left=%.1f right=%.1f moment=%.1f"
                                                + " stress=%.2f wear=%.2f pressure=%.1f",
                                        root.name,
                                        peakX,
                                        y,
                                        peakZ,
                                        peakGov.left,
                                        peakGov.right,
                                        peakGov.moment,
                                        peakStress,
                                        peakLoad,
                                        pressure));
                    }
                    if (!broken.isEmpty()) {
                        DebrisSnapshotManager.knocks(
                                w,
                                root,
                                broken,
                                new Vector3d(cx + .5, y + .5, cz + .5),
                                new Vector3d(0, -2.5, 0),
                                new Vector3d(),
                                body.scale);
                        DebrisSettlementHandler.wakeSupported(w, broken);
                        TitanEngine.log(
                                String.format(
                                        "DECK FAILURE %s at %d,%d,%d broken=%d left=%.1f right=%.1f"
                                                + " moment=%.1f pressure=%.1f",
                                        root.name,
                                        peakX,
                                        y,
                                        peakZ,
                                        broken.size(),
                                        peakGov != null ? peakGov.left : 0,
                                        peakGov != null ? peakGov.right : 0,
                                        peakGov != null ? peakGov.moment : 0,
                                        pressure));
                    }
                }
        }
    }
}
