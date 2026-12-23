package com.kingtalon23.titans.combat;

import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class EmberProjectile {
    private static final List<EmberProjectile> all = new ArrayList<>();
    private static final double GRAVITY = 30;

    private final World w;
    private final Object owner;
    private final Vector3d at, v;
    private final double size, last;
    private final Consumer<Vector3d> lands;
    private final boolean frost;
    private double t, trail;

    private EmberProjectile(
            World w,
            Object owner,
            Vector3d from,
            Vector3d to,
            double speed,
            double size,
            boolean frost,
            Consumer<Vector3d> lands) {
        this.w = w;
        this.owner = owner;
        this.size = size;
        this.frost = frost;
        this.lands = lands;
        at = new Vector3d(from);
        double far = Math.hypot(to.x - from.x, to.z - from.z),
                time = Math.max(0.35, far / Math.max(1, speed));
        v =
                new Vector3d(
                        (to.x - from.x) / time,
                        (to.y - from.y) / time + 0.5 * GRAVITY * time,
                        (to.z - from.z) / time);
        last = time + 3;
    }

    static void fly(
            World w,
            Object owner,
            Vector3d from,
            Vector3d to,
            double speed,
            double size,
            Consumer<Vector3d> lands) {
        all.add(new EmberProjectile(w, owner, from, to, speed, size, false, lands));
    }

    static void flyFrost(
            World w,
            Object owner,
            Vector3d from,
            Vector3d to,
            double speed,
            double size,
            Consumer<Vector3d> lands) {
        all.add(new EmberProjectile(w, owner, from, to, speed, size, true, lands));
    }

    static void tick(World w, double dt) {
        for (int i = all.size() - 1; i >= 0; i--) {
            EmberProjectile e = all.get(i);
            if (e.w != w) continue;
            if (e.goes(dt)) all.remove(i);
        }
    }

    private boolean goes(double dt) {
        t += dt;
        double step = v.length() * dt;
        int n = Math.max(1, (int) Math.ceil(step / 0.7));
        for (int i = 0; i < n; i++) {
            v.y -= GRAVITY * dt / n;
            at.fma(dt / n, v);
            int x = (int) Math.floor(at.x), y = (int) Math.floor(at.y), z = (int) Math.floor(at.z);
            int id = TitanEngine.worldBlock(w, x, y, z);
            if (id == Integer.MIN_VALUE || t > last) return true;
            if (t > 0.15 && TitanEngine.isSolid(id) && !SleepingTitanManager.inBody(w, x, y, z)) {
                bursts();
                return true;
            }
        }
        if ((trail -= dt) <= 0) {
            trail = 0.05;
            if (frost)
                SleepingTitanManager.dust(
                        w.getEntityStore().getStore(),
                        "tear",
                        new Vector3d(at),
                        0.75 * size,
                        "Rock_Crystal_Cyan_Block");
            else SleepingTitanManager.sea(w, "fireball", new Vector3d(at), size, at.y);
        }
        return false;
    }

    private void bursts() {
        Vector3d p = new Vector3d(at).sub(new Vector3d(v).normalize(0.8));
        if (frost)
            SleepingTitanManager.dust(
                    w.getEntityStore().getStore(), "tear", p, 1.5 * size, "Rock_Ice");
        else SleepingTitanManager.sea(w, "fireburst", p, 1.3 * size, p.y);
        lands.accept(p);
    }

    static void drop(Object owner) {
        all.removeIf(e -> e.owner == owner);
    }

    static void clear() {
        all.clear();
    }

    public static void closed(World w) {
        all.removeIf(e -> e.w == w);
    }
}
