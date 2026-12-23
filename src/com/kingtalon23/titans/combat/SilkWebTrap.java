package com.kingtalon23.titans.combat;

import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class SilkWebTrap {
    private static final List<SilkWebTrap> all = new ArrayList<>();
    private static final String WEB = "Deco_SpiderWeb_Full";

    private record Knot(int x, int y, int z, double until) {}

    private final World w;
    private final Vector3d from, to;
    private final double speed, far, size;
    private final java.util.function.Consumer<Vector3d> lands;
    private final List<Knot> knots = new ArrayList<>(), old = new ArrayList<>();
    private double t, flown;
    private boolean there;

    private SilkWebTrap(
            World w,
            Vector3d from,
            Vector3d to,
            double scale,
            java.util.function.Consumer<Vector3d> lands) {
        this.w = w;
        this.from = new Vector3d(from);
        this.to = new Vector3d(to);
        this.lands = lands;
        size = rule("wide", 2.6) * (0.6 + 0.4 * Math.sqrt(scale));
        speed = rule("speed", 38) * Math.sqrt(scale);
        far = Math.max(0.1, from.distance(to));
    }

    private static double rule(String name, double d) {
        return MoveLibrary.rule("web", name, d);
    }

    static void spits(
            World w,
            Vector3d from,
            Vector3d to,
            double scale,
            java.util.function.Consumer<Vector3d> lands) {
        all.add(new SilkWebTrap(w, from, to, scale, lands));
    }

    static void tick(World w, double dt) {
        for (int i = all.size() - 1; i >= 0; i--) {
            SilkWebTrap a = all.get(i);
            if (a.w != w) continue;
            a.goes(dt);
            if (a.there && a.knots.isEmpty()) all.remove(i);
        }
    }

    private void goes(double dt) {
        t += dt;
        List<int[]> in = new ArrayList<>();
        if (!there) {
            double was = flown;
            flown = Math.min(far, flown + speed * dt);
            for (double d = was; d <= flown && !there; d += 0.5) {
                double u = d / far;
                Vector3d p = new Vector3d(from).lerp(to, u).add(0, 0.28 * far * u * (1 - u), 0);
                int x = (int) Math.floor(p.x), y = (int) Math.floor(p.y), z = (int) Math.floor(p.z);
                if (TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z))
                        && !SleepingTitanManager.inBody(w, x, y, z)
                        && d > 3) {
                    bursts(p);
                    break;
                }
                if (knots.stream().noneMatch(k -> k.x == x && k.y == y && k.z == z)) {
                    in.add(new int[] {x, y, z});
                    knots.add(new Knot(x, y, z, t + 0.7));
                }
            }
            if (!there && flown >= far) bursts(to);
        }
        old.clear();
        for (Knot k : knots) if (k.until <= t) old.add(k);
        knots.removeAll(old);
        puts(in);
        takes(old);
    }

    private void bursts(Vector3d at) {
        there = true;
        List<int[]> in = new ArrayList<>();
        int r = (int) Math.ceil(size),
                cx = (int) Math.floor(at.x),
                cy = (int) Math.floor(at.y),
                cz = (int) Math.floor(at.z);
        double stays =
                KinematicRig.lerp(
                        rule("staysFrom", 28), rule("staysTo", 45), TitanEngine.rng.nextDouble());
        for (int x = -r; x <= r; x++)
            for (int y = -1; y <= r; y++)
                for (int z = -r; z <= r; z++) {
                    double d = Math.sqrt(x * x + 1.6 * y * y + z * z) / size;
                    if (d > 1 || TitanEngine.rng.nextDouble() > 1.15 - 0.85 * d) continue;
                    in.add(new int[] {cx + x, cy + y, cz + z});
                    knots.add(
                            new Knot(
                                    cx + x,
                                    cy + y,
                                    cz + z,
                                    t
                                            + stays
                                                    * (0.75 + 0.25 * TitanEngine.rng.nextDouble())
                                                    * (1.1 - 0.3 * d)));
                }
        puts(in);
        SleepingTitanManager.sea(w, "web", new Vector3d(at), 1, at.y);
        lands.accept(new Vector3d(at));
    }

    private void puts(List<int[]> in) {
        int id = BlockType.getAssetMap().getIndex(WEB);
        if (id <= 0 || in.isEmpty()) return;
        SafeExecutor.on(
                w,
                () -> {
                    SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                    for (int[] c : in)
                        if (TitanEngine.worldBlock(w, c[0], c[1], c[2]) == 0
                                && TitanCombatController.mayChange(w, eye, c[0], c[1], c[2]))
                            BlockReleaseQueue.set(
                                    w, c[0], c[1], c[2], 0, id, 0, 0, BlockReleaseQueue.SILENT);
                });
    }

    private void takes(List<Knot> out) {
        if (out.isEmpty()) return;
        List<Knot> l = new ArrayList<>(out);
        SafeExecutor.on(
                w,
                () -> {
                    int id = BlockType.getAssetMap().getIndex(WEB);
                    for (Knot k : l)
                        if (id > 0)
                            BlockReleaseQueue.set(
                                    w, k.x, k.y, k.z, id, 0, 0, 0, BlockReleaseQueue.SILENT);
                });
    }

    static void clear() {
        for (SilkWebTrap a : all) a.takes(a.knots);
        all.clear();
    }

    public static void closed(World w) {
        all.removeIf(a -> a.w == w);
    }
}
