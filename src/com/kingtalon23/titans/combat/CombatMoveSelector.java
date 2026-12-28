package com.kingtalon23.titans.combat;

import static com.kingtalon23.titans.combat.TitanCombatController.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.VelocityThresholdStyle;
import com.hypixel.hytale.server.core.entity.knockback.KnockbackComponent;
import com.hypixel.hytale.server.core.modules.splitvelocity.VelocityConfig;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

public final class CombatMoveSelector {
    static final List<Ring> rings = new java.util.concurrent.CopyOnWriteArrayList<>();

    public record Option(String name, double weight, Runnable start) {}

    public record Foe(
            @Nullable PlayerRef who,
            @Nullable Ref<EntityStore> ref,
            Vector3d pos,
            boolean creative,
            boolean onGround,
            int loud) {
        String name() {
            return who != null ? who.getUsername() : ref == null ? "a guess" : "a creature";
        }

        Object id() {
            return who != null ? who : ref;
        }

        Foe at(Vector3d p) {
            return new Foe(who, ref, p, creative, onGround, loud);
        }

        static Foe guess(Vector3d at) {
            return new Foe(null, null, at, false, true, 0);
        }
    }

    static final class Ring {
        TitanCombatController f;
        Vector3d at;
        double r, speed, far;
        boolean hurts;
        final Set<Object> hit = new HashSet<>();
    }

    public record QueuedOrder(String move, @Nullable Vector3d atSpot) {}

    static Vector3d heavy(String cls, Vector3d v, double square) {
        double
                by =
                        MoveLibrary.of("push", cls, 1)
                                * KinematicRig.lerp(
                                        MoveLibrary.of("push", "graze", 0.6),
                                        1.15,
                                        KinematicRig.clamp(square, 0, 1)),
                flat = Math.hypot(v.x, v.z),
                most = MoveLibrary.of("push", "most", 38);
        double k = flat < 1e-6 ? 1 : Math.min(by, Math.max(1, most / flat));
        return v.set(
                v.x * k,
                Math.min(v.y * Math.sqrt(Math.max(1, by)), MoveLibrary.of("push", "mostUp", 13)),
                v.z * k);
    }

    static double knock(String move) {
        return MoveLibrary.of("knockback", move, 14);
    }

    static Vector3d away(Vector3d who, Vector3d from, double speed) {
        Vector3d v = new Vector3d(who.x - from.x, 0, who.z - from.z);
        if (v.lengthSquared() < 0.01) {
            double a = TitanEngine.rng.nextDouble() * Math.PI * 2;
            v.set(Math.cos(a), 0, Math.sin(a));
        }
        return v.normalize(speed);
    }

    public static void shove(World w, Store<EntityStore> es, Ref<EntityStore> who, Vector3d v) {
        if (GrappleRigController.shoved(who, v)) return;
        SafeExecutor.on(
                w,
                () -> {
                    if (!who.isValid()) return;
                    KnockbackComponent q =
                            es.ensureAndGetComponent(who, KnockbackComponent.getComponentType());
                    q.setVelocity(new Vector3d(v));
                    q.setVelocityType(ChangeVelocityType.Set);
                    q.setVelocityConfig(slows);
                    q.setDuration(0);
                    q.setTimer(0);
                });
    }

    private static final VelocityConfig slows = new VelocityConfig();

    static {
        slows.setAirResistance(0.96f);
        slows.setAirResistanceMax(0);
        slows.setGroundResistance(0.82f);
        slows.setGroundResistanceMax(0);
        slows.setThreshold(1);
        slows.setStyle(VelocityThresholdStyle.Linear);
    }

    public static double toSegment(Vector3d p, Vector3d a, Vector3d b) {
        Vector3d d = new Vector3d(b).sub(a);
        double u =
                KinematicRig.clamp(
                        new Vector3d(p).sub(a).dot(d) / Math.max(1e-9, d.lengthSquared()), 0, 1);
        return p.distance(d.mul(u).add(a));
    }

    public static void waves(World w, Store<EntityStore> es, double dt) {
        SilkWebTrap.tick(w, dt);
        EmberProjectile.tick(w, dt);
        WaterSwellWave.tick(w, es, dt);
        for (int i = rings.size() - 1; i >= 0; i--) {
            Ring r = rings.get(i);
            if (r.f.w != w) continue;
            double from = r.r;
            r.r += r.speed * dt;
            if (r.r > r.far) {
                rings.remove(i);
                continue;
            }
            for (Foe f :
                    SleepingTitanManager.clock % 3 == 0
                            ? r.f.anybody(es, r.at, r.r + 3)
                            : r.f.foes(es)) {
                double d = Math.hypot(f.pos.x - r.at.x, f.pos.z - r.at.z);
                if (d < from - (f.who == null ? 3 * r.speed * dt : 0) - 0.6
                        || d > r.r + 0.3
                        || r.hit.contains(f.id())
                        || Math.abs(f.pos.y - r.at.y) > 7 * r.f.s
                        || r.f.on(f) != null) continue;
                r.hit.add(f.id());
                if (f.who != null && !f.onGround)
                    TitanEngine.log(
                            "HIT "
                                    + f.who.getUsername()
                                    + " jumps over the shockwave of "
                                    + r.f.root.name);
                else
                    r.f.hurt(
                            es,
                            f,
                            "wave",
                            away(f.pos, r.at, knock("wave")).add(0, 8, 0),
                            r.hurts || f.who == null);
            }
            if (SleepingTitanManager.clock % 2 != 0) continue;
            int n = (int) KinematicRig.clamp(r.r * 0.9, 10, 36);
            double turn = TitanEngine.rng.nextDouble() * 6,
                    size = Math.sqrt(r.f.s) * (1 - 0.5 * r.r / r.far);
            List<Vector3d> at = new ArrayList<>();
            for (int q = 0; q < n; q++) {
                double a = turn + q * Math.PI * 2 / n,
                        x = r.at.x + Math.cos(a) * r.r,
                        z = r.at.z + Math.sin(a) * r.r,
                        y =
                                TitanEngine.groundTop(
                                        w,
                                        (int) Math.floor(x),
                                        (int) Math.floor(z),
                                        (int) (r.at.y + 6),
                                        (int) (r.at.y - 6));
                if (!Double.isNaN(y)) at.add(new Vector3d(x, y, z));
            }
            SafeExecutor.on(
                    w,
                    () -> {
                        for (Vector3d v : at) SleepingTitanManager.dust(es, "wave", v, size);
                    });
        }
    }

    private CombatMoveSelector() {}
}
