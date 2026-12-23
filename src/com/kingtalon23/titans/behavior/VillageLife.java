package com.kingtalon23.titans.behavior;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.Frozen;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.entities.NPCEntity;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class VillageLife {
    enum Role {
        GUARD,
        FLEE,
        WIFE,
        HUSBAND,
        TRAPPED,
        STROLL
    }

    enum Stage {
        IDLE,
        ALERT,
        RUN_TO_SPOUSE,
        KISS,
        FLEEING,
        STAND_GUARD,
        COWER,
        STROLLING,
        SCARED
    }

    private static final double KISS_DURATION = 4.20;

    private static final class Actor {
        final Ref<EntityStore> ref;
        Role role;
        Stage stage = Stage.IDLE;
        final Vector3d pos = new Vector3d();
        @Nullable Vector3d patrolA, patrolB;
        boolean toB = true, isGuardRole;
        @Nullable String[] activityAnims;
        int activityIdx;
        float restYaw, restPitch;
        boolean stationaryActivity;
        @Nullable Ref<EntityStore> partner;
        double timer, animCooldown, watchTimer, speed = 5.2;
        float yaw;
        String currentMove = "", currentStatus = "", currentAction = "";
        boolean spawnedByCmd;

        Actor(Ref<EntityStore> ref, Role role, Vector3d pos, float yaw, boolean spawnedByCmd) {
            this.ref = ref;
            this.role = role;
            this.pos.set(pos);
            this.yaw = yaw;
            this.spawnedByCmd = spawnedByCmd;
        }
    }

    private static final Map<Ref<EntityStore>, Actor> actors = new HashMap<>();
    private static final Map<Ref<EntityStore>, Double> struckUntil = new HashMap<>();
    @Nullable private static World actorWorld;
    private static double scanTimer;
    private static double clock;
    @Nullable private static Vector3d forcedThreat;
    private static double forcedUntil;

    static float yawToward(double dx, double dz) {
        return (float) Math.atan2(-dx, -dz);
    }

    private static double fwdX(float hytaleYaw) {
        return -Math.sin(hytaleYaw);
    }

    private static double fwdZ(float hytaleYaw) {
        return -Math.cos(hytaleYaw);
    }

    public static void playNpcStatus(
            Store<EntityStore> es, Ref<EntityStore> ref, @Nullable String anim) {
        if (ref == null || !ref.isValid() || ref.getStore() != es) return;
        NPCComponent npc = es.getComponent(ref, NPCComponent.getComponentType());
        if (anim == null || anim.isEmpty()) {
            if (npc != null) npc.playAnimation(ref, AnimationSlot.Status, null, es);
            else AnimationUtils.stopAnimation(ref, AnimationSlot.Status, true, es);
            return;
        }
        String chosen = resolveStatusAnim(es, ref, anim);
        if (chosen == null) return;
        if (npc != null) npc.playAnimation(ref, AnimationSlot.Status, chosen, es);
        else AnimationUtils.playAnimation(ref, AnimationSlot.Status, chosen, true, es);
    }

    @Nullable
    private static String resolveStatusAnim(
            Store<EntityStore> es, Ref<EntityStore> ref, String want) {
        ModelComponent mc = es.getComponent(ref, ModelComponent.getComponentType());
        Model m = mc != null ? mc.getModel() : null;
        if (m == null || m.getAnimationSetMap() == null) return want;
        Map<String, ?> map = m.getAnimationSetMap();
        if (map.containsKey(want)) return want;
        for (String fb : new String[] {"Alerted", "Wave", "Idle"}) {
            if (map.containsKey(fb)) return fb;
        }
        return null;
    }

    public static void hit(Ref<EntityStore> ref) {
        struckUntil.put(ref, clock + 4.5);
        Actor a = actors.get(ref);
        if (a != null) {
            a.currentMove = "";
            a.currentStatus = "";
            a.currentAction = "";
        }
    }

    public static boolean active() {
        return !actors.isEmpty();
    }

    public static boolean livesIn(World w) {
        return actorWorld == w && !actors.isEmpty();
    }

    public static void clear() {
        actors.clear();
        struckUntil.clear();
        actorWorld = null;
        forcedThreat = null;
        forcedUntil = 0;
    }

    @Nullable
    private static TitanPart nearestThreat(World w, Vector3d near, double maxDist) {
        TitanPart best = null;
        double bestD = maxDist;
        for (TitanPart p : TitanEngine.parts) {
            if (p.parent != null
                    || p.grid == null
                    || p.grid.getWorld() != w
                    || p.state != TitanPart.State.HOVER
                    || p.dying != null
                    || p.walker == null
                    || p.walker.asleep()) continue;
            if ("peaceful".equals(TitanNatureConfig.of(p))) continue;
            double d = Math.hypot(p.pos.x - near.x, p.pos.z - near.z);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    public static void tick(World w, Store<EntityStore> es, double dt) {
        clock += dt;
        struckUntil
                .entrySet()
                .removeIf(e -> e.getValue() < clock || e.getKey() == null || !e.getKey().isValid());

        if ((scanTimer -= dt) <= 0) {
            scanTimer = 0.35;
            discoverNaturalKweebecs(w, es);
        }
        if (actors.isEmpty()) return;

        Iterator<Map.Entry<Ref<EntityStore>, Actor>> it = actors.entrySet().iterator();
        while (it.hasNext()) {
            Actor a = it.next().getValue();
            if (a.ref == null || !a.ref.isValid()) {
                it.remove();
                continue;
            }
            if (a.ref.getStore() != es) continue;
            if (es.getArchetype(a.ref).contains(DeathComponent.getComponentType())) {
                it.remove();
                continue;
            }
            if (ridingBoulder(a.ref) || struckUntil.containsKey(a.ref)) continue;

            TransformComponent tr = es.getComponent(a.ref, TransformComponent.getComponentType());
            if (tr != null) a.pos.set(tr.getPosition());

            TitanPart titan = nearestThreat(w, a.pos, 230);
            Vector3d threat =
                    titan != null
                            ? new Vector3d(titan.pos.x, a.pos.y, titan.pos.z)
                            : (clock < forcedUntil && forcedThreat != null
                                    ? new Vector3d(forcedThreat.x, a.pos.y, forcedThreat.z)
                                    : null);
            if (threat == null && a.role != Role.STROLL) {
                if (!a.spawnedByCmd) {
                    es.tryRemoveComponent(a.ref, Frozen.getComponentType());
                    stopAnims(es, a);
                    it.remove();
                }
                continue;
            }
            if (threat == null) threat = new Vector3d(a.pos.x, a.pos.y, a.pos.z + 50);

            es.ensureComponent(a.ref, Frozen.getComponentType());
            stepActor(w, es, a, threat, titan, dt);
        }
    }

    private static boolean ridingBoulder(Ref<EntityStore> ref) {
        for (TitanPart p : TitanEngine.parts) {
            if (p.parent == null && p.fight != null && p.fight.hasSlabRider(ref)) return true;
        }
        return false;
    }

    private static void discoverNaturalKweebecs(World w, Store<EntityStore> es) {
        List<TitanPart> threats = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts) {
            if (p.parent == null
                    && p.grid != null
                    && p.grid.getWorld() == w
                    && p.state == TitanPart.State.HOVER
                    && p.dying == null
                    && p.walker != null
                    && !p.walker.asleep()) {
                if (!"peaceful".equals(TitanNatureConfig.of(p))) threats.add(p);
            }
        }
        if (threats.isEmpty()) return;

        for (TitanPart t : threats) {
            List<Ref<EntityStore>> guards = new ArrayList<>(), civs = new ArrayList<>();
            for (Ref<EntityStore> e :
                    new ArrayList<>(TargetUtil.getAllEntitiesInSphere(t.pos, 175, es))) {
                if (e == null
                        || !e.isValid()
                        || e.getStore() != es
                        || actors.containsKey(e)
                        || es.getComponent(e, NPCEntity.getComponentType()) == null) continue;
                if (es.getArchetype(e).contains(DeathComponent.getComponentType())) continue;
                String tag = kweebecTag(es, e);
                if (tag == null) continue;
                TransformComponent tr = es.getComponent(e, TransformComponent.getComponentType());
                if (tr == null) continue;
                actorWorld = w;
                Vector3d p = new Vector3d(tr.getPosition());
                float yw = tr.getRotation().yaw();
                boolean isGuard = tag.contains("razorleaf") || tag.contains("guard");
                Actor a = new Actor(e, isGuard ? Role.GUARD : Role.FLEE, p, yw, false);
                a.speed = 4.9 + (Math.abs(e.hashCode()) % 13) * 0.1;
                a.stage = isGuard ? Stage.STAND_GUARD : Stage.ALERT;
                a.timer = isGuard ? 0 : 0.30 + (Math.abs(e.hashCode()) % 10) * 0.08;
                actors.put(e, a);
                if (isGuard) guards.add(e);
                else civs.add(e);
            }
            boolean hasCouple = actors.values().stream().anyMatch(x -> x.role == Role.WIFE);
            if (!hasCouple && !guards.isEmpty() && !civs.isEmpty()) {
                for (Ref<EntityStore> gRef : guards) {
                    Actor g = actors.get(gRef);
                    Actor bestWife = null;
                    double bestD = 13.0;
                    for (Ref<EntityStore> cRef : civs) {
                        Actor c = actors.get(cRef);
                        if (kweebecTag(es, cRef) != null
                                && kweebecTag(es, cRef).contains("seedling")) continue;
                        double d = c.pos.distance(g.pos);
                        if (d < bestD) {
                            bestD = d;
                            bestWife = c;
                        }
                    }
                    if (bestWife != null) {
                        g.role = Role.HUSBAND;
                        g.partner = bestWife.ref;
                        g.stage = Stage.STAND_GUARD;
                        bestWife.role = Role.WIFE;
                        bestWife.partner = g.ref;
                        bestWife.stage = Stage.RUN_TO_SPOUSE;
                        break;
                    }
                }
            }
        }
    }

    @Nullable
    private static String kweebecTag(Store<EntityStore> es, Ref<EntityStore> e) {
        NPCComponent npc = es.getComponent(e, NPCComponent.getComponentType());
        if (npc != null
                && npc.getRoleName() != null
                && npc.getRoleName().toLowerCase(Locale.ROOT).contains("kweebec"))
            return npc.getRoleName().toLowerCase(Locale.ROOT);
        ModelComponent mc = es.getComponent(e, ModelComponent.getComponentType());
        if (mc != null
                && mc.getModel() != null
                && mc.getModel().getModelAssetId() != null
                && mc.getModel().getModelAssetId().toLowerCase(Locale.ROOT).contains("kweebec"))
            return mc.getModel().getModelAssetId().toLowerCase(Locale.ROOT);
        return null;
    }

    private static void stepActor(
            World w,
            Store<EntityStore> es,
            Actor a,
            Vector3d threat,
            @Nullable TitanPart titan,
            double dt) {
        a.timer -= dt;
        a.animCooldown -= dt;
        a.watchTimer -= dt;
        float toTitan = yawToward(threat.x - a.pos.x, threat.z - a.pos.z);
        float awayTitan = yawToward(a.pos.x - threat.x, a.pos.z - threat.z);

        switch (a.role) {
            case GUARD -> {
                a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 8));
                snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.24f, a.yaw, 0f);
                setMoveAnim(es, a, "Crouch");
                holdSpearGuard(es, a);
            }
            case TRAPPED -> {
                a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 8));
                snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.34f, a.yaw, 0f);
                setMoveAnim(es, a, "Idle");
                if (a.animCooldown <= 0) {
                    double d = Math.hypot(threat.x - a.pos.x, threat.z - a.pos.z);
                    setStatusAnim(es, a, d < 55 ? "Petrified" : "Scared", true);
                    a.animCooldown = 2.0;
                }
            }
            case HUSBAND -> {
                Actor wife = a.partner != null ? actors.get(a.partner) : null;
                double wifeDist =
                        wife != null ? Math.hypot(wife.pos.x - a.pos.x, wife.pos.z - a.pos.z) : 999;
                if (wife != null
                        && ((wife.stage == Stage.RUN_TO_SPOUSE && wifeDist < 3.0)
                                || wife.stage == Stage.KISS)) {
                    clearSpearGuard(es, a);
                    float toWife = yawToward(wife.pos.x - a.pos.x, wife.pos.z - a.pos.z);
                    a.yaw = lerpAngle(a.yaw, toWife, (float) Math.min(1, dt * 9));
                    setMoveAnim(es, a, "Idle");
                    if (wife.stage == Stage.KISS) {
                        double phase = KISS_DURATION - wife.timer;
                        boolean kissing = phase >= 1.15 && phase <= 3.10;
                        float pitch = kissing ? 0.12f : 0.04f;
                        float roll = kissing ? 0.08f : 0f;
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, pitch, a.yaw, roll);
                        String want = phase < 3.10 ? "Feed" : "Console";
                        if (!want.equals(a.currentStatus) || a.animCooldown <= 0) {
                            setStatusAnim(es, a, want, true);
                            a.animCooldown = 1.9;
                        }
                        a.watchTimer = 1.25;
                    } else {
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, 0.04f, a.yaw, 0f);
                        setStatusAnim(es, a, "Feed", false);
                    }
                } else if (a.watchTimer > 0 && wife != null) {
                    clearSpearGuard(es, a);
                    float toWife = yawToward(wife.pos.x - a.pos.x, wife.pos.z - a.pos.z);
                    a.yaw = lerpAngle(a.yaw, toWife, (float) Math.min(1, dt * 8));
                    snapGroundAndTurn(w, es, a, a.pos, a.yaw, 0.0f, a.yaw, 0f);
                    setMoveAnim(es, a, "Idle");
                    setStatusAnim(es, a, "Wave", false);
                } else {
                    a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 6.5));
                    snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.24f, a.yaw, 0f);
                    setMoveAnim(es, a, "Crouch");
                    holdSpearGuard(es, a);
                }
            }
            case WIFE -> {
                Actor husb = a.partner != null ? actors.get(a.partner) : null;
                if (a.stage == Stage.IDLE || a.stage == Stage.ALERT) {
                    if (a.timer <= 0) {
                        a.stage = Stage.RUN_TO_SPOUSE;
                        a.animCooldown = 0;
                    } else {
                        float look =
                                husb != null
                                        ? yawToward(husb.pos.x - a.pos.x, husb.pos.z - a.pos.z)
                                        : toTitan;
                        a.yaw = lerpAngle(a.yaw, look, (float) Math.min(1, dt * 8));
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.10f, a.yaw, 0f);
                        setMoveAnim(es, a, "Idle");
                        setStatusAnim(es, a, "Alerted", false);
                        return;
                    }
                }
                if (a.stage == Stage.RUN_TO_SPOUSE) {
                    if (husb == null) {
                        a.stage = Stage.FLEEING;
                        return;
                    }
                    double dx = husb.pos.x - a.pos.x,
                            dz = husb.pos.z - a.pos.z,
                            d = Math.hypot(dx, dz);
                    if (d <= 0.88) {
                        a.stage = Stage.KISS;
                        a.timer = KISS_DURATION;
                        a.animCooldown = 0;
                        husb.animCooldown = 0;
                    } else {
                        float dir = yawToward(dx, dz);
                        a.yaw = lerpAngle(a.yaw, dir, (float) Math.min(1, dt * 11));
                        moveAlongGround(w, es, a, dir, 3.6, dt, 0.0f, dir);
                        setMoveAnim(es, a, "Run");
                        setStatusAnim(es, a, d < 2.2 ? "Feed" : "Flee", false);
                    }
                } else if (a.stage == Stage.KISS) {
                    if (husb != null) {
                        float toHusb = yawToward(husb.pos.x - a.pos.x, husb.pos.z - a.pos.z);
                        a.yaw = lerpAngle(a.yaw, toHusb, (float) Math.min(1, dt * 12));
                        double phase = KISS_DURATION - a.timer;
                        double gap = phase < 1.15 ? 0.86 : (phase <= 3.10 ? 0.78 : 0.92);
                        Vector3d kissSpot =
                                new Vector3d(
                                        husb.pos.x - fwdX(toHusb) * gap,
                                        husb.pos.y,
                                        husb.pos.z - fwdZ(toHusb) * gap);
                        boolean kissing = phase >= 1.15 && phase <= 3.10;
                        float pitch = kissing ? -0.10f : -0.03f;
                        float roll = kissing ? -0.08f : 0f;
                        snapGroundAndTurn(w, es, a, kissSpot, a.yaw, pitch, a.yaw, roll);
                        setMoveAnim(es, a, "Idle");
                        String want = phase < 3.10 ? "Feed" : "Console";
                        if (!want.equals(a.currentStatus) || a.animCooldown <= 0) {
                            setStatusAnim(es, a, want, true);
                            a.animCooldown = 1.9;
                        }
                    }
                    if (a.timer <= 0) {
                        a.stage = Stage.FLEEING;
                        a.timer = 1.45;
                        a.animCooldown = 0;
                    }
                } else {
                    a.yaw = lerpAngle(a.yaw, awayTitan, (float) Math.min(1, dt * 7.5));
                    float headYaw =
                            (a.timer > 0 && husb != null)
                                    ? yawToward(husb.pos.x - a.pos.x, husb.pos.z - a.pos.z)
                                    : a.yaw;
                    moveAlongGround(w, es, a, a.yaw, 4.9, dt, 0.0f, headYaw);
                    setMoveAnim(es, a, "Run");
                    if (a.animCooldown <= 0) {
                        setStatusAnim(es, a, "Flee", true);
                        a.animCooldown = 1.8;
                    }
                }
            }
            case STROLL -> {
                if (a.stage == Stage.STROLLING) {
                    if (a.stationaryActivity
                            && a.activityAnims != null
                            && a.activityAnims.length > 0) {
                        a.yaw = lerpAngle(a.yaw, a.restYaw, (float) Math.min(1, dt * 8));
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, a.restPitch, a.yaw, 0f);
                        setMoveAnim(es, a, "Idle");
                        if (a.animCooldown <= 0) {
                            String anim = a.activityAnims[a.activityIdx % a.activityAnims.length];
                            a.activityIdx++;
                            setStatusAnim(es, a, anim, true);
                            a.animCooldown = 2.0 + (Math.abs(a.ref.hashCode()) % 5) * 0.22;
                        }
                    } else if (a.patrolA != null && a.patrolB != null) {
                        if (a.timer > 0 && a.activityAnims != null && a.activityAnims.length > 0) {
                            a.yaw = lerpAngle(a.yaw, a.restYaw, (float) Math.min(1, dt * 8));
                            snapGroundAndTurn(w, es, a, a.pos, a.yaw, a.restPitch, a.yaw, 0f);
                            setMoveAnim(es, a, "Idle");
                            if (a.animCooldown <= 0) {
                                String anim =
                                        a.activityAnims[a.activityIdx % a.activityAnims.length];
                                a.activityIdx++;
                                setStatusAnim(es, a, anim, true);
                                a.animCooldown = 1.65;
                            }
                        } else {
                            Vector3d tgt = a.toB ? a.patrolB : a.patrolA;
                            double dx = tgt.x - a.pos.x,
                                    dz = tgt.z - a.pos.z,
                                    d = Math.hypot(dx, dz);
                            if (d < 0.65) {
                                a.toB = !a.toB;
                                if (a.activityAnims != null && a.activityAnims.length > 0) {
                                    a.timer = 2.6;
                                    a.animCooldown = 0;
                                }
                                tgt = a.toB ? a.patrolB : a.patrolA;
                                dx = tgt.x - a.pos.x;
                                dz = tgt.z - a.pos.z;
                            }
                            float dir = yawToward(dx, dz);
                            a.yaw = lerpAngle(a.yaw, dir, (float) Math.min(1, dt * 8));
                            moveAlongGround(w, es, a, a.yaw, a.speed, dt, 0.0f, a.yaw);
                            setMoveAnim(es, a, a.speed > 2.3 ? "Run" : "Walk");
                            setStatusAnim(es, a, null, false);
                        }
                    }
                } else if (a.stage == Stage.ALERT) {
                    a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 9));
                    snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.14f, a.yaw, 0f);
                    setMoveAnim(es, a, "Idle");
                    if (a.animCooldown <= 0) {
                        setStatusAnim(es, a, "Alerted", true);
                        a.animCooldown = 2.2;
                    }
                } else {
                    if (a.isGuardRole) {
                        a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 9));
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.24f, a.yaw, 0f);
                        setMoveAnim(es, a, "Crouch");
                        holdSpearGuard(es, a);
                    } else if (a.timer > 0) {
                        a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 9));
                        snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.24f, a.yaw, 0f);
                        setMoveAnim(es, a, "Idle");
                        if (a.animCooldown <= 0) {
                            setStatusAnim(es, a, "Scared", true);
                            a.animCooldown = 1.4;
                        }
                    } else {
                        float steer = openLaneAngle(w, a.pos, awayTitan);
                        a.yaw = lerpAngle(a.yaw, steer, (float) Math.min(1, dt * 8));
                        moveAlongGround(w, es, a, a.yaw, 4.8, dt, 0.0f, a.yaw);
                        setMoveAnim(es, a, "Run");
                        if (a.animCooldown <= 0) {
                            setStatusAnim(es, a, "Flee", true);
                            a.animCooldown = 1.8;
                        }
                    }
                }
            }
            case FLEE -> {
                if (a.stage == Stage.IDLE || a.stage == Stage.ALERT) {
                    a.yaw = lerpAngle(a.yaw, toTitan, (float) Math.min(1, dt * 8));
                    snapGroundAndTurn(w, es, a, a.pos, a.yaw, -0.26f, a.yaw, 0f);
                    setMoveAnim(es, a, "Idle");
                    if (a.animCooldown <= 0) {
                        setStatusAnim(es, a, "Scared", true);
                        a.animCooldown = 1.4;
                    }
                    if (a.timer <= 0) {
                        a.stage = Stage.FLEEING;
                        a.animCooldown = 0;
                    }
                } else {
                    float steer = openLaneAngle(w, a.pos, awayTitan);
                    a.yaw = lerpAngle(a.yaw, steer, (float) Math.min(1, dt * 8));
                    moveAlongGround(w, es, a, a.yaw, a.speed, dt, 0.0f, a.yaw);
                    setMoveAnim(es, a, "Run");
                    if (a.animCooldown <= 0) {
                        setStatusAnim(es, a, "Flee", true);
                        a.animCooldown = 1.8 + (Math.abs(a.ref.hashCode()) % 5) * 0.15;
                    }
                }
            }
        }
    }

    private static boolean passable(int id) {
        if (!TitanEngine.isSolid(id)) return true;
        String n = TitanEngine.blockName(id);
        return !n.startsWith("Soil_") && (n.startsWith("Plant_") || n.contains("Leaves"));
    }

    private static float openLaneAngle(World w, Vector3d pos, float wantYaw) {
        float[] offsets = {0f, 0.36f, -0.36f, 0.75f, -0.75f, 1.15f, -1.15f};
        for (float off : offsets) {
            float yw = wantYaw + off;
            double tx = pos.x + fwdX(yw) * 2.2, tz = pos.z + fwdZ(yw) * 2.2;
            double gy = walkTop(w, tx, tz, pos.y);
            if (!Double.isNaN(gy) && Math.abs(gy - pos.y) <= 1.6) {
                int headBlock =
                        TitanEngine.worldBlock(
                                w,
                                (int) Math.floor(tx),
                                (int) Math.floor(gy + 1.1),
                                (int) Math.floor(tz));
                if (passable(headBlock)) return yw;
            }
        }
        return wantYaw;
    }

    private static double walkTop(World w, double x, double z, double nearY) {
        int bx = (int) Math.floor(x),
                bz = (int) Math.floor(z),
                from = (int) Math.floor(nearY + 3),
                to = (int) Math.floor(nearY - 5);
        for (int y = from; y >= to; y--) {
            int id = TitanEngine.worldBlock(w, bx, y, bz);
            if (passable(id)) continue;
            int above1 = TitanEngine.worldBlock(w, bx, y + 1, bz),
                    above2 = TitanEngine.worldBlock(w, bx, y + 2, bz);
            if (passable(above1) && passable(above2)) return y + 1.0;
        }
        return Double.NaN;
    }

    private static void moveAlongGround(
            World w,
            Store<EntityStore> es,
            Actor a,
            float moveYaw,
            double speed,
            double dt,
            float headPitch,
            float headYaw) {
        double nx = a.pos.x + fwdX(moveYaw) * speed * dt;
        double nz = a.pos.z + fwdZ(moveYaw) * speed * dt;
        double gy = walkTop(w, nx, nz, a.pos.y);
        if (!Double.isNaN(gy) && Math.abs(gy - a.pos.y) <= 1.8) {
            a.pos.set(nx, gy, nz);
        }
        Rotation3f bodyRot = new Rotation3f(0, a.yaw, 0);
        Rotation3f headRot = new Rotation3f(headPitch, headYaw, 0);
        es.putComponent(
                a.ref,
                Teleport.getComponentType(),
                Teleport.createExact(a.pos, bodyRot, headRot).withoutVelocityReset());
    }

    private static void snapGroundAndTurn(
            World w,
            Store<EntityStore> es,
            Actor a,
            Vector3d targetPos,
            float bodyYaw,
            float headPitch,
            float headYaw,
            float headRoll) {
        double gy = walkTop(w, targetPos.x, targetPos.z, a.pos.y);
        a.pos.set(targetPos.x, Double.isNaN(gy) ? a.pos.y : gy, targetPos.z);
        es.putComponent(
                a.ref,
                Teleport.getComponentType(),
                Teleport.createExact(
                                a.pos,
                                new Rotation3f(0, bodyYaw, 0),
                                new Rotation3f(headPitch, headYaw, headRoll))
                        .withoutVelocityReset());
    }

    private static void setMoveAnim(Store<EntityStore> es, Actor a, String anim) {
        if (anim.equals(a.currentMove)) return;
        a.currentMove = anim;
        AnimationUtils.playAnimation(a.ref, AnimationSlot.Movement, anim, true, es);
    }

    private static void setStatusAnim(
            Store<EntityStore> es, Actor a, @Nullable String anim, boolean forceRestart) {
        String key = anim == null ? "" : anim;
        if (!forceRestart && key.equals(a.currentStatus)) return;
        a.currentStatus = key;
        playNpcStatus(es, a.ref, anim);
    }

    private static void holdSpearGuard(Store<EntityStore> es, Actor a) {
        if (a.ref == null || !a.ref.isValid() || a.ref.getStore() != es) return;
        if ("Guard".equals(a.currentAction)) return;
        setStatusAnim(es, a, null, false);
        a.currentAction = "Guard";
        AnimationUtils.playAnimation(
                a.ref, AnimationSlot.Action, "Kweebec_Spear", "Guard", true, es);
    }

    private static void clearSpearGuard(Store<EntityStore> es, Actor a) {
        if (a.currentAction.isEmpty()) return;
        a.currentAction = "";
        AnimationUtils.stopAnimation(a.ref, AnimationSlot.Action, es);
    }

    private static void stopAnims(Store<EntityStore> es, Actor a) {
        playNpcStatus(es, a.ref, null);
        AnimationUtils.stopAnimation(a.ref, AnimationSlot.Action, es);
        AnimationUtils.stopAnimation(a.ref, AnimationSlot.Movement, es);
        a.currentMove = "";
        a.currentStatus = "";
        a.currentAction = "";
    }

    private static float lerpAngle(float from, float to, float t) {
        double diff = KinematicRig.wrap(to - from);
        return (float) (from + diff * t);
    }

    @Nullable
    private static Ref<EntityStore> spawnKweebec(
            World w,
            Store<EntityStore> es,
            String roleName,
            double x,
            double nearY,
            double z,
            float yaw) {
        int idx = NPCPlugin.get().getBuilderManager().getIndex(roleName);
        if (idx < 0) idx = NPCPlugin.get().getBuilderManager().getIndex("Kweebec_Sapling");
        if (idx < 0) return null;
        double gy = walkTop(w, x, z, nearY);
        if (Double.isNaN(gy))
            gy =
                    TitanEngine.groundTop(
                            w,
                            (int) Math.floor(x),
                            (int) Math.floor(z),
                            (int) nearY + 12,
                            (int) nearY - 12);
        if (Double.isNaN(gy)) gy = nearY;
        Vector3d at = new Vector3d(x, gy, z);
        var pair = NPCPlugin.get().spawnEntity(es, idx, at, new Rotation3f(0, yaw, 0), null, null);
        return pair == null ? null : pair.first();
    }

    public static void command(
            World w,
            Store<EntityStore> es,
            Vector3d playerPos,
            String rawArgs,
            Consumer<String> reply) {
        String[] args = rawArgs.trim().isEmpty() ? new String[0] : rawArgs.trim().split("\\s+");
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            reply.accept(
                    "usage: /titan village cast <cx> <cz> <tx> <tz> | kiss [delaySec] | flee | trap"
                            + " <x> <z> | clear");
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "clear" -> {
                int removed = 0;
                for (Actor a : new ArrayList<>(actors.values())) {
                    if (a.ref != null && a.ref.isValid() && a.ref.getStore() == es) {
                        if (a.spawnedByCmd) {
                            es.removeEntity(a.ref, RemoveReason.REMOVE);
                            removed++;
                        } else {
                            es.tryRemoveComponent(a.ref, Frozen.getComponentType());
                            stopAnims(es, a);
                        }
                    }
                }
                clear();
                reply.accept("cleared " + removed + " village cast Kweebecs");
            }
            case "cast" -> {
                if (args.length < 5) {
                    reply.accept("usage: /titan village cast <cx> <cz> <tx> <tz>");
                    return;
                }
                actorWorld = w;
                double cx = Double.parseDouble(args[1]), cz = Double.parseDouble(args[2]);
                double tx = Double.parseDouble(args[3]), tz = Double.parseDouble(args[4]);
                double baseY = playerPos.y;
                forcedThreat = new Vector3d(tx, baseY, tz);
                forcedUntil = clock + 150;

                double dx = tx - cx, dz = tz - cz, len = Math.max(1e-3, Math.hypot(dx, dz));
                double fx = dx / len, fz = dz / len;
                double rx = -fz, rz = fx;
                float faceTitan = yawToward(fx, fz);
                float awayTitan = yawToward(-fx, -fz);

                int guardsMade = 0, civsMade = 0;
                double[] guardOffsets = {-6.5, -3.2, 0.0, 3.2, 6.5};
                for (int i = 0; i < guardOffsets.length; i++) {
                    double lat = guardOffsets[i], fwd = 22.0 + (i % 2 == 0 ? 0.8 : -0.6);
                    double gx = cx + fx * fwd + rx * lat, gz = cz + fz * fwd + rz * lat;
                    Ref<EntityStore> ref =
                            spawnKweebec(w, es, "Kweebec_Razorleaf", gx, baseY, gz, faceTitan);
                    if (ref != null) {
                        TransformComponent tr =
                                es.getComponent(ref, TransformComponent.getComponentType());
                        Vector3d p =
                                tr != null
                                        ? new Vector3d(tr.getPosition())
                                        : new Vector3d(gx, baseY, gz);
                        Actor g = new Actor(ref, Role.GUARD, p, faceTitan, true);
                        g.stage = Stage.STAND_GUARD;
                        actors.put(ref, g);
                        guardsMade++;
                    }
                }

                double hx = cx + fx * 17.0 + rx * 1.0, hz = cz + fz * 17.0 + rz * 1.0;
                double wx = cx + fx * 12.6 + rx * 1.0, wz = cz + fz * 12.6 + rz * 1.0;
                Ref<EntityStore> hRef =
                        spawnKweebec(w, es, "Kweebec_Razorleaf", hx, baseY, hz, faceTitan);
                Ref<EntityStore> wRef =
                        spawnKweebec(w, es, "Kweebec_Sapling_Pink", wx, baseY, wz, faceTitan);
                if (hRef != null && wRef != null) {
                    Vector3d hp =
                            new Vector3d(
                                    es.getComponent(hRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Vector3d wp =
                            new Vector3d(
                                    es.getComponent(wRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor husb = new Actor(hRef, Role.HUSBAND, hp, faceTitan, true);
                    Actor wife = new Actor(wRef, Role.WIFE, wp, faceTitan, true);
                    husb.partner = wRef;
                    husb.stage = Stage.STAND_GUARD;
                    wife.partner = hRef;
                    wife.stage = Stage.ALERT;
                    wife.timer = 1.0;
                    actors.put(hRef, husb);
                    actors.put(wRef, wife);
                    guardsMade++;
                    civsMade++;
                }

                String[] civRoles = {
                    "Kweebec_Sapling", "Kweebec_Sapling_Orange", "Kweebec_Sapling_Pink",
                            "Kweebec_Seedling",
                    "Kweebec_Sproutling", "Kweebec_Elder", "Kweebec_Sapling", "Kweebec_Seedling",
                    "Kweebec_Sproutling", "Kweebec_Sapling_Orange", "Kweebec_Sapling_Pink",
                            "Kweebec_Sapling",
                    "Kweebec_Seedling", "Kweebec_Sproutling", "Kweebec_Sapling_Green",
                            "Kweebec_Sapling_Yellow"
                };
                double[][] civSpots = {
                    {21.5, -2.2}, {20.2, 2.4}, {19.0, -4.8}, {18.0, 4.6},
                    {16.2, -1.8}, {15.0, 2.8}, {13.8, -5.2}, {12.5, 4.4},
                    {10.5, -1.2}, {9.5, 3.2}, {8.0, -4.5}, {6.2, 1.8},
                    {4.5, -2.8}, {2.0, 4.2}, {0.5, -1.5}, {-2.5, 2.4}
                };
                for (int i = 0; i < civRoles.length; i++) {
                    double fwd = civSpots[i][0], lat = civSpots[i][1];
                    double vx = cx + fx * fwd + rx * lat, vz = cz + fz * fwd + rz * lat;
                    Ref<EntityStore> ref =
                            spawnKweebec(w, es, civRoles[i], vx, baseY, vz, awayTitan);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor c = new Actor(ref, Role.FLEE, vp, faceTitan, true);
                        c.stage = Stage.ALERT;
                        c.timer = 0.25 + (i % 7) * 0.24;
                        c.speed = 4.8 + (i % 5) * 0.25;
                        actors.put(ref, c);
                        civsMade++;
                    }
                }

                double[][] trapSpots = {{25.0, -1.6}, {24.2, 1.8}, {23.4, -0.3}};
                String[] trapRoles = {
                    "Kweebec_Sapling", "Kweebec_Sapling_Orange", "Kweebec_Sproutling"
                };
                for (int i = 0; i < trapSpots.length; i++) {
                    double vx = cx + fx * trapSpots[i][0] + rx * trapSpots[i][1],
                            vz = cz + fz * trapSpots[i][0] + rz * trapSpots[i][1];
                    Ref<EntityStore> ref =
                            spawnKweebec(w, es, trapRoles[i], vx, baseY, vz, faceTitan);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor trp = new Actor(ref, Role.TRAPPED, vp, faceTitan, true);
                        trp.stage = Stage.COWER;
                        actors.put(ref, trp);
                        civsMade++;
                    }
                }
                reply.accept(
                        String.format(
                                "spawned Kweebec village cast: %d Razorleaf guards, %d villagers"
                                        + " (including goodbye couple + 3 plaza trapped Kweebecs)",
                                guardsMade, civsMade));
            }
            case "kiss" -> {
                double delay = args.length >= 2 ? Double.parseDouble(args[1]) : 0.85;
                int n = 0;
                for (Actor a : actors.values()) {
                    if (a.role == Role.WIFE) {
                        Actor h = a.partner != null ? actors.get(a.partner) : null;
                        if (h != null) {
                            Vector3d thr =
                                    forcedThreat != null
                                            ? forcedThreat
                                            : new Vector3d(h.pos.x, h.pos.y, h.pos.z + 40);
                            double dx = thr.x - h.pos.x,
                                    dz = thr.z - h.pos.z,
                                    len = Math.max(1e-3, Math.hypot(dx, dz));
                            double wx = h.pos.x - (dx / len) * 4.4, wz = h.pos.z - (dz / len) * 4.4;
                            float faceHusb = yawToward(dx, dz);
                            float faceThr = yawToward(dx, dz);
                            a.yaw = faceHusb;
                            snapGroundAndTurn(
                                    w,
                                    es,
                                    a,
                                    new Vector3d(wx, h.pos.y, wz),
                                    faceHusb,
                                    -0.08f,
                                    faceHusb,
                                    0f);
                            a.stage = Stage.ALERT;
                            a.timer = delay;
                            a.animCooldown = 0;
                            h.yaw = faceThr;
                            snapGroundAndTurn(w, es, h, h.pos, faceThr, -0.24f, faceThr, 0f);
                            h.stage = Stage.STAND_GUARD;
                            h.watchTimer = 0;
                            h.animCooldown = 0;
                            n++;
                        }
                    }
                }
                reply.accept(
                        "cued "
                                + n
                                + " Kweebec spouse farewell embrace & kiss(es) in "
                                + delay
                                + " s");
            }
            case "trap" -> {
                if (args.length < 3) {
                    reply.accept("usage: /titan village trap <x> <z> [role]");
                    return;
                }
                actorWorld = w;
                double x = Double.parseDouble(args[1]), z = Double.parseDouble(args[2]);
                String role = args.length >= 4 ? args[3] : "Kweebec_Sapling_Orange";
                float yaw =
                        forcedThreat != null
                                ? yawToward(forcedThreat.x - x, forcedThreat.z - z)
                                : (float) Math.PI;
                Ref<EntityStore> ref = spawnKweebec(w, es, role, x, playerPos.y, z, yaw);
                if (ref != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(ref, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor trp = new Actor(ref, Role.TRAPPED, vp, yaw, true);
                    trp.stage = Stage.COWER;
                    actors.put(ref, trp);
                    reply.accept(
                            String.format(
                                    "spawned trapped Kweebec (%s) at (%.1f, %.1f, %.1f)",
                                    role, vp.x, vp.y, vp.z));
                }
            }
            case "flee" -> {
                for (Actor a : actors.values())
                    if (a.role == Role.FLEE) {
                        a.stage = Stage.FLEEING;
                        a.animCooldown = 0;
                    }
                reply.accept(
                        "all civilian Kweebecs fleeing now while Razorleaf guards hold the line");
            }
            case "farm" -> {
                if (args.length < 3) {
                    reply.accept("usage: /titan village farm <cx> <cz>");
                    return;
                }
                actorWorld = w;
                double cx = Double.parseDouble(args[1]), cz = Double.parseDouble(args[2]);
                double baseY = playerPos.y;
                forcedThreat = new Vector3d(cx, baseY, cz + 60);
                forcedUntil = clock + 120;
                int made = 0;
                Object[][] tenders = {
                    {
                        "Kweebec_Sapling_Orange",
                        cx + 0.5,
                        cz - 4.5,
                        cx + 0.5,
                        cz - 2.5,
                        yawToward(-1, 0.1),
                        0.38f,
                        2.2
                    },
                    {
                        "Kweebec_Sapling_Green",
                        cx + 1.5,
                        cz - 1.5,
                        cx + 1.5,
                        cz + 0.5,
                        yawToward(-1, 0.1),
                        0.38f,
                        2.8
                    },
                };
                for (Object[] f : tenders) {
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) f[0],
                                    (double) f[1],
                                    baseY,
                                    (double) f[2],
                                    (float) f[5]);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, (float) f[5], true);
                        a.stage = Stage.STROLLING;
                        a.patrolA = new Vector3d((double) f[1], vp.y, (double) f[2]);
                        a.patrolB = new Vector3d((double) f[3], vp.y, (double) f[4]);
                        a.speed = 1.45;
                        a.restYaw = (float) f[5];
                        a.restPitch = (float) f[6];
                        a.activityAnims = new String[] {"Interact", "Feed", "Crouch", "Pet"};
                        a.timer = (double) f[7];
                        actors.put(ref, a);
                        made++;
                    }
                }
                Ref<EntityStore> walker =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling_Yellow",
                                cx + 4.5,
                                baseY,
                                cz - 7.0,
                                yawToward(0, 1));
                if (walker != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(walker, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(walker, Role.STROLL, vp, yawToward(0, 1), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 4.5, vp.y, cz - 7.0);
                    a.patrolB = new Vector3d(cx + 4.5, vp.y, cz + 2.5);
                    a.speed = 1.70;
                    a.restYaw = yawToward(-1, 0.2);
                    a.activityAnims = new String[] {"Wave", "Happy"};
                    a.timer = 0;
                    actors.put(walker, a);
                    made++;
                }
                Ref<EntityStore> greeter =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling_Pink",
                                cx + 4.5,
                                baseY,
                                cz + 4.0,
                                yawToward(0, -1));
                if (greeter != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(greeter, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(greeter, Role.STROLL, vp, yawToward(0, -1), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(0, -1);
                    a.activityAnims = new String[] {"Wave", "Happy", "Cheer"};
                    actors.put(greeter, a);
                    made++;
                }
                Ref<EntityStore> kid =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Seedling",
                                cx + 4.5,
                                baseY,
                                cz + 2.0,
                                yawToward(0, -1));
                if (kid != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(kid, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(kid, Role.STROLL, vp, yawToward(0, -1), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 4.5, vp.y, cz + 2.0);
                    a.patrolB = new Vector3d(cx + 4.5, vp.y, cz - 5.0);
                    a.speed = 2.60;
                    actors.put(kid, a);
                    made++;
                }
                Ref<EntityStore> sprout =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sproutling",
                                cx - 1.5,
                                baseY,
                                cz + 5.5,
                                yawToward(1, -0.3));
                if (sprout != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(sprout, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(sprout, Role.STROLL, vp, yawToward(1, -0.3), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(1, -0.3);
                    a.activityAnims = new String[] {"DanceRain", "Celebrate", "Happy"};
                    actors.put(sprout, a);
                    made++;
                }
                reply.accept(
                        "spawned "
                                + made
                                + " heightmap-verified Kweebec farmers (zero guards) at ("
                                + cx
                                + ", "
                                + cz
                                + ")");
            }
            case "market" -> {
                if (args.length < 3) {
                    reply.accept("usage: /titan village market <cx> <cz>");
                    return;
                }
                actorWorld = w;
                double cx = Double.parseDouble(args[1]), cz = Double.parseDouble(args[2]);
                double baseY = playerPos.y;
                forcedThreat = new Vector3d(cx, baseY, cz + 60);
                forcedUntil = clock + 120;
                int made = 0;
                Ref<EntityStore> elder =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Elder",
                                cx - 0.5,
                                baseY,
                                cz - 0.5,
                                yawToward(0, -1));
                if (elder != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(elder, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(elder, Role.STROLL, vp, yawToward(0, -1), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(0, -1);
                    a.activityAnims = new String[] {"Sit", "Happy", "Wave"};
                    actors.put(elder, a);
                    made++;
                }
                Object[][] tableChat = {
                    {
                        "Kweebec_Sapling_Pink",
                        cx + 1.5,
                        cz + 2.5,
                        cx - 1.5,
                        cz + 3.5,
                        new String[] {"Wave", "Happy", "Cheer"}
                    },
                    {
                        "Kweebec_Sapling_Yellow",
                        cx - 1.5,
                        cz + 3.5,
                        cx + 1.5,
                        cz + 2.5,
                        new String[] {"Happy", "Wave", "Console"}
                    },
                };
                for (Object[] pr : tableChat) {
                    float yw =
                            yawToward(
                                    (double) pr[3] - (double) pr[1],
                                    (double) pr[4] - (double) pr[2]);
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) pr[0],
                                    (double) pr[1],
                                    baseY,
                                    (double) pr[2],
                                    yw);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, yw, true);
                        a.stage = Stage.STROLLING;
                        a.stationaryActivity = true;
                        a.restYaw = yw;
                        a.activityAnims = (String[]) pr[5];
                        actors.put(ref, a);
                        made++;
                    }
                }
                Ref<EntityStore> w1 =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling_Orange",
                                cx - 3.5,
                                baseY,
                                cz + 0.5,
                                yawToward(1, 0));
                if (w1 != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(w1, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(w1, Role.STROLL, vp, yawToward(1, 0), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx - 3.5, vp.y, cz + 0.5);
                    a.patrolB = new Vector3d(cx + 5.5, vp.y, cz + 0.5);
                    a.speed = 1.55;
                    actors.put(w1, a);
                    made++;
                }
                Ref<EntityStore> w2 =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling_Green",
                                cx + 4.5,
                                baseY,
                                cz - 3.0,
                                yawToward(-1, 0));
                if (w2 != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(w2, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(w2, Role.STROLL, vp, yawToward(-1, 0), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 4.5, vp.y, cz - 3.0);
                    a.patrolB = new Vector3d(cx - 3.5, vp.y, cz - 3.0);
                    a.speed = 1.45;
                    actors.put(w2, a);
                    made++;
                }
                Ref<EntityStore> sp =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sproutling",
                                cx + 3.5,
                                baseY,
                                cz - 1.0,
                                yawToward(-1, 0.3));
                if (sp != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(sp, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(sp, Role.STROLL, vp, yawToward(-1, 0.3), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(-1, 0.3);
                    a.activityAnims = new String[] {"DanceRain", "Celebrate", "Happy"};
                    actors.put(sp, a);
                    made++;
                }
                Ref<EntityStore> sd =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Seedling",
                                cx + 5.0,
                                baseY,
                                cz - 2.0,
                                yawToward(-0.6, 1));
                if (sd != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(sd, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(sd, Role.STROLL, vp, yawToward(-0.6, 1), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 5.0, vp.y, cz - 2.0);
                    a.patrolB = new Vector3d(cx + 2.0, vp.y, cz + 1.5);
                    a.speed = 2.45;
                    actors.put(sd, a);
                    made++;
                }
                reply.accept(
                        "spawned "
                                + made
                                + " heightmap-verified courtyard Kweebecs around ("
                                + cx
                                + ", "
                                + cz
                                + ")");
            }
            case "plaza" -> {
                if (args.length < 3) {
                    reply.accept("usage: /titan village plaza <cx> <cz>");
                    return;
                }
                actorWorld = w;
                double cx = Double.parseDouble(args[1]), cz = Double.parseDouble(args[2]);
                double baseY = playerPos.y;
                forcedThreat = new Vector3d(cx, baseY, cz + 140);
                forcedUntil = clock + 120;
                int made = 0;
                Object[][] chat = {
                    {
                        "Kweebec_Sapling_Pink",
                        cx - 2.6,
                        cz - 0.8,
                        cx - 1.3,
                        cz - 0.6,
                        new String[] {"Wave", "Happy", "Console"}
                    },
                    {
                        "Kweebec_Sapling_Yellow",
                        cx - 1.3,
                        cz - 0.6,
                        cx - 2.6,
                        cz - 0.8,
                        new String[] {"Happy", "Wave", "Cheer"}
                    },
                };
                for (Object[] pr : chat) {
                    float yw =
                            yawToward(
                                    (double) pr[3] - (double) pr[1],
                                    (double) pr[4] - (double) pr[2]);
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) pr[0],
                                    (double) pr[1],
                                    baseY,
                                    (double) pr[2],
                                    yw);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, yw, true);
                        a.stage = Stage.STROLLING;
                        a.stationaryActivity = true;
                        a.restYaw = yw;
                        a.activityAnims = (String[]) pr[5];
                        actors.put(ref, a);
                        made++;
                    }
                }
                Ref<EntityStore> st =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling_Orange",
                                cx + 2.8,
                                baseY,
                                cz - 1.8,
                                yawToward(-1, 0.3));
                if (st != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(st, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(st, Role.STROLL, vp, yawToward(-1, 0.3), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 2.8, vp.y, cz - 1.8);
                    a.patrolB = new Vector3d(cx - 1.2, vp.y, cz + 0.6);
                    a.speed = 1.55;
                    actors.put(st, a);
                    made++;
                }
                Ref<EntityStore> sp =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sproutling",
                                cx + 1.4,
                                baseY,
                                cz + 0.4,
                                yawToward(-0.6, -1));
                if (sp != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(sp, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(sp, Role.STROLL, vp, yawToward(-0.6, -1), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(-0.6, -1);
                    a.activityAnims = new String[] {"DanceRain", "Celebrate", "Happy"};
                    actors.put(sp, a);
                    made++;
                }
                Object[][] gds = {
                    {"Kweebec_Razorleaf", cx - 1.6, cz + 2.8, cx + 1.6, cz + 2.8},
                    {"Kweebec_Razorleaf", cx + 1.6, cz + 2.8, cx - 1.6, cz + 2.8},
                };
                for (Object[] gd : gds) {
                    float yw =
                            yawToward(
                                    (double) gd[3] - (double) gd[1],
                                    (double) gd[4] - (double) gd[2]);
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) gd[0],
                                    (double) gd[1],
                                    baseY,
                                    (double) gd[2],
                                    yw);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, yw, true);
                        a.stage = Stage.STROLLING;
                        a.stationaryActivity = true;
                        a.isGuardRole = true;
                        a.restYaw = yw;
                        a.activityAnims = new String[] {"InspectWeapon", "LookAround", "FixHat"};
                        actors.put(ref, a);
                        made++;
                    }
                }
                reply.accept(
                        "spawned "
                                + made
                                + " choreographed plaza Kweebecs around ("
                                + cx
                                + ", "
                                + cz
                                + ")");
            }
            case "stroll", "life" -> {
                if (args.length < 3) {
                    reply.accept("usage: /titan village life <cx> <cz>");
                    return;
                }
                actorWorld = w;
                double cx = Double.parseDouble(args[1]), cz = Double.parseDouble(args[2]);
                double baseY = playerPos.y;
                forcedThreat = new Vector3d(cx, baseY, cz + 60);
                forcedUntil = clock + 120;
                int made = 0;

                Object[][] farmers = {
                    {
                        "Kweebec_Sapling_Green",
                        cx - 3.4,
                        cz - 1.8,
                        cx - 3.4,
                        cz + 0.6,
                        yawToward(1, 0),
                        0.32f
                    },
                    {
                        "Kweebec_Sapling_Orange",
                        cx - 1.5,
                        cz + 0.8,
                        cx - 1.5,
                        cz - 1.6,
                        yawToward(-1, 0),
                        0.32f
                    },
                };
                for (Object[] f : farmers) {
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) f[0],
                                    (double) f[1],
                                    baseY,
                                    (double) f[2],
                                    (float) f[5]);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, (float) f[5], true);
                        a.stage = Stage.STROLLING;
                        a.patrolA = new Vector3d((double) f[1], vp.y, (double) f[2]);
                        a.patrolB = new Vector3d((double) f[3], vp.y, (double) f[4]);
                        a.speed = 1.35;
                        a.restYaw = (float) f[5];
                        a.restPitch = (float) f[6];
                        a.activityAnims = new String[] {"Interact", "Crouch", "Feed", "Pet"};
                        a.timer = 2.8;
                        actors.put(ref, a);
                        made++;
                    }
                }

                double f1x = cx + 2.4, f1z = cz - 1.6, f2x = cx + 3.6, f2z = cz - 1.2;
                float y12 = yawToward(f2x - f1x, f2z - f1z), y21 = yawToward(f1x - f2x, f1z - f2z);
                Object[][] chatters = {
                    {
                        "Kweebec_Sapling_Pink",
                        f1x,
                        f1z,
                        y12,
                        new String[] {"Wave", "Happy", "Console", "Cheer"}
                    },
                    {
                        "Kweebec_Sapling_Yellow",
                        f2x,
                        f2z,
                        y21,
                        new String[] {"Happy", "Wave", "Cheer", "Console"}
                    },
                };
                for (Object[] ch : chatters) {
                    Ref<EntityStore> ref =
                            spawnKweebec(
                                    w,
                                    es,
                                    (String) ch[0],
                                    (double) ch[1],
                                    baseY,
                                    (double) ch[2],
                                    (float) ch[3]);
                    if (ref != null) {
                        Vector3d vp =
                                new Vector3d(
                                        es.getComponent(ref, TransformComponent.getComponentType())
                                                .getPosition());
                        Actor a = new Actor(ref, Role.STROLL, vp, (float) ch[3], true);
                        a.stage = Stage.STROLLING;
                        a.stationaryActivity = true;
                        a.restYaw = (float) ch[3];
                        a.activityAnims = (String[]) ch[4];
                        actors.put(ref, a);
                        made++;
                    }
                }

                Ref<EntityStore> sitRef =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sapling",
                                cx + 3.0,
                                baseY,
                                cz + 2.2,
                                yawToward(-1, -0.5));
                if (sitRef != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(sitRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(sitRef, Role.STROLL, vp, yawToward(-1, -0.5), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(-1, -0.5);
                    a.activityAnims = new String[] {"Sit", "Rest", "Yawn", "LookAround"};
                    actors.put(sitRef, a);
                    made++;
                }

                Ref<EntityStore> playRef =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Sproutling",
                                cx + 0.6,
                                baseY,
                                cz - 3.6,
                                yawToward(0, 1));
                if (playRef != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(playRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(playRef, Role.STROLL, vp, yawToward(0, 1), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.restYaw = yawToward(0, 1);
                    a.activityAnims = new String[] {"DanceRain", "Happy", "Celebrate", "Jump"};
                    actors.put(playRef, a);
                    made++;
                }
                Ref<EntityStore> kidRef =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Seedling",
                                cx - 0.6,
                                baseY,
                                cz - 4.2,
                                yawToward(1, 0.5));
                if (kidRef != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(kidRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(kidRef, Role.STROLL, vp, yawToward(1, 0.5), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx - 0.6, vp.y, cz - 4.2);
                    a.patrolB = new Vector3d(cx + 1.8, vp.y, cz - 2.6);
                    a.speed = 2.45;
                    actors.put(kidRef, a);
                    made++;
                }

                Ref<EntityStore> elderRef =
                        spawnKweebec(
                                w, es, "Kweebec_Elder", cx + 0.2, baseY, cz - 6.0, yawToward(0, 1));
                if (elderRef != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(elderRef, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(elderRef, Role.STROLL, vp, yawToward(0, 1), true);
                    a.stage = Stage.STROLLING;
                    a.patrolA = new Vector3d(cx + 0.2, vp.y, cz - 6.0);
                    a.patrolB = new Vector3d(cx + 0.6, vp.y, cz + 4.5);
                    a.speed = 1.35;
                    actors.put(elderRef, a);
                    made++;
                }
                Ref<EntityStore> g1Ref =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Razorleaf",
                                cx - 2.6,
                                baseY,
                                cz + 5.8,
                                yawToward(0.3, 1));
                if (g1Ref != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(g1Ref, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(g1Ref, Role.STROLL, vp, yawToward(0.3, 1), true);
                    a.stage = Stage.STROLLING;
                    a.stationaryActivity = true;
                    a.isGuardRole = true;
                    a.restYaw = yawToward(0.3, 1);
                    a.activityAnims = new String[] {"InspectWeapon", "LookAround", "FixHat"};
                    actors.put(g1Ref, a);
                    made++;
                }
                Ref<EntityStore> g2Ref =
                        spawnKweebec(
                                w,
                                es,
                                "Kweebec_Razorleaf",
                                cx + 2.8,
                                baseY,
                                cz + 5.2,
                                yawToward(-1, 0));
                if (g2Ref != null) {
                    Vector3d vp =
                            new Vector3d(
                                    es.getComponent(g2Ref, TransformComponent.getComponentType())
                                            .getPosition());
                    Actor a = new Actor(g2Ref, Role.STROLL, vp, yawToward(-1, 0), true);
                    a.stage = Stage.STROLLING;
                    a.isGuardRole = true;
                    a.patrolA = new Vector3d(cx + 2.8, vp.y, cz + 5.2);
                    a.patrolB = new Vector3d(cx - 1.0, vp.y, cz + 5.2);
                    a.speed = 1.40;
                    actors.put(g2Ref, a);
                    made++;
                }
                reply.accept(
                        "spawned "
                                + made
                                + " real NPC Kweebecs living daily village life (farming, chatting,"
                                + " sitting, playing, patrolling) around ("
                                + cx
                                + ", "
                                + cz
                                + ")");
            }
            case "alert", "scare" -> {
                if (args.length >= 3) {
                    forcedThreat =
                            new Vector3d(
                                    Double.parseDouble(args[1]),
                                    playerPos.y,
                                    Double.parseDouble(args[2]));
                    forcedUntil = clock + 120;
                }
                Stage st = sub.equals("alert") ? Stage.ALERT : Stage.SCARED;
                for (Actor a : actors.values())
                    if (a.role == Role.STROLL) {
                        a.stage = st;
                        a.animCooldown = 0;
                        a.timer = st == Stage.SCARED ? 0.65 : 0;
                    }
                reply.accept("set strolling Kweebecs to " + st);
            }
            default -> reply.accept("unknown /titan village subcommand: " + sub);
        }
    }

    private VillageLife() {}
}
