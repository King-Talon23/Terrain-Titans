package com.kingtalon23.titans.gear;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hypixel.hytale.builtin.beam.AttachedBeam;
import com.hypixel.hytale.builtin.beam.BeamComponent;
import com.hypixel.hytale.builtin.beam.asset.Beam;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.EntityPart;
import com.hypixel.hytale.protocol.ModelParticle;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.PlayerSkin;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.protocol.packets.entities.SpawnModelParticles;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ActiveAnimationComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.TitanEngine;

import org.joml.Vector3d;
import org.joml.Vector3f;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class FlightReplay {
    private static final String FLIGHT_ANIM_SET = "Titan_Rig_Flight";
    private static final int MAX_FRAMES = 30 * 60;
    private static final Gson GSON = new GsonBuilder().create();

    static final class Frame {
        double x, y, z;
        float by, hy, hp;
        @Nullable String anim;
        @Nullable String move;
        @Nullable double[] hook;
        boolean boost;
    }

    static final class Recording {
        String name;
        int hz = 30;
        List<Frame> frames = new ArrayList<>();
    }

    private static final class ActiveRec {
        final Recording rec = new Recording();
        boolean boostNext;
    }

    private static final class Playback {
        final World w;
        final Recording rec;
        final boolean loop;
        Ref<EntityStore> actor;
        final Ref<?>[] hooks = new Ref<?>[2];
        int idx;
        @Nullable String curAnim;
        @Nullable String curMove;
        boolean hooked;

        Playback(World w, Recording rec, boolean loop, Ref<EntityStore> actor) {
            this.w = w;
            this.rec = rec;
            this.loop = loop;
            this.actor = actor;
        }
    }

    private static Path dir;
    private static final Map<UUID, ActiveRec> recording = new ConcurrentHashMap<>();
    private static final Map<World, Playback> playing = new ConcurrentHashMap<>();

    public static void load(Path dataFolder) {
        dir = dataFolder.resolve("replays");
    }

    static boolean active(World w) {
        return !recording.isEmpty() || playing.containsKey(w);
    }

    static void markBoost(UUID who) {
        ActiveRec r = recording.get(who);
        if (r != null) r.boostNext = true;
    }

    static void sample(
            PlayerRef pr,
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            @Nullable String flightClip,
            @Nullable Vector3d hookAnchor) {
        ActiveRec r = recording.get(pr.getUuid());
        if (r == null) return;
        if (r.rec.frames.size() >= MAX_FRAMES) {
            save(pr.getUuid(), s -> TitanEngine.log("REPLAY auto-stop: " + s));
            return;
        }
        TransformComponent tr = es.getComponent(ref, TransformComponent.getComponentType());
        HeadRotation hr = es.getComponent(ref, HeadRotation.getComponentType());
        if (tr == null) return;
        Frame f = new Frame();
        Vector3d p = tr.getPosition();
        f.x = p.x;
        f.y = p.y;
        f.z = p.z;
        f.by = tr.getRotation().yaw();
        if (hr != null) {
            f.hy = hr.getRotation().yaw();
            f.hp = hr.getRotation().pitch();
        } else {
            f.hy = f.by;
        }
        f.anim = flightClip;
        f.move = sampleMove(es, ref, p, f.by, r.rec.frames);
        if (hookAnchor != null) f.hook = new double[] {hookAnchor.x, hookAnchor.y, hookAnchor.z};
        f.boost = r.boostNext;
        r.boostNext = false;
        r.rec.frames.add(f);
    }

    private static String sampleMove(
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            Vector3d p,
            float bodyYaw,
            List<Frame> prev) {
        MovementStatesComponent mc =
                es.getComponent(ref, MovementStatesComponent.getComponentType());
        MovementStates ms = mc == null ? null : mc.getMovementStates();
        double hSpd = 0, dy = 0;
        boolean backward = false;
        if (!prev.isEmpty()) {
            Frame last = prev.get(prev.size() - 1);
            double dx = p.x - last.x, dz = p.z - last.z;
            dy = p.y - last.y;
            hSpd = Math.hypot(dx, dz);
            if (hSpd > 0.03) {
                double fx = -Math.sin(bodyYaw), fz = -Math.cos(bodyYaw);
                backward = (dx * fx + dz * fz) < -0.02;
            }
        }
        if (ms != null) {
            if (ms.swimming) return hSpd > 0.14 ? "SwimFast" : (hSpd > 0.03 ? "Swim" : "SwimIdle");
            if (!ms.onGround)
                return (ms.jumping || dy > 0.06) ? (hSpd > 0.16 ? "JumpSprint" : "Jump") : "Fall";
            boolean crouch = ms.crouching || ms.forcedCrouching;
            if (crouch)
                return (ms.walking || ms.running || hSpd > 0.04)
                        ? (backward ? "CrouchWalkBackward" : "CrouchWalk")
                        : "Crouch";
            if (ms.sprinting || hSpd > 0.21) return backward ? "RunBackward" : "Sprint";
            if (ms.running || hSpd > 0.13) return backward ? "RunBackward" : "Run";
            if (ms.walking || hSpd > 0.04) return backward ? "WalkBackward" : "Walk";
            return "Idle";
        }
        if (dy > 0.08) return "Jump";
        if (dy < -0.12) return "Fall";
        if (hSpd > 0.21) return backward ? "RunBackward" : "Sprint";
        if (hSpd > 0.13) return backward ? "RunBackward" : "Run";
        if (hSpd > 0.04) return backward ? "WalkBackward" : "Walk";
        return "Idle";
    }

    static void tick(World w, Store<EntityStore> es) {
        Playback pb = playing.get(w);
        if (pb == null) return;
        if (pb.actor == null || !pb.actor.isValid()) {
            stopPlayback(w, es);
            return;
        }
        if (pb.idx >= pb.rec.frames.size()) {
            if (pb.loop && !pb.rec.frames.isEmpty()) pb.idx = 0;
            else {
                stopPlayback(w, es);
                return;
            }
        }
        Frame prevF = pb.idx > 0 ? pb.rec.frames.get(pb.idx - 1) : null;
        Frame f = pb.rec.frames.get(pb.idx++);
        TransformComponent tr = es.getComponent(pb.actor, TransformComponent.getComponentType());
        if (tr != null) {
            tr.setPosition(new Vector3d(f.x, f.y, f.z));
            tr.setRotation(new Rotation3f(0f, f.by, 0f));
        }
        HeadRotation hr = es.getComponent(pb.actor, HeadRotation.getComponentType());
        if (hr != null) hr.setRotation(new Rotation3f(f.hp, f.hy, 0f));

        String wantMove = f.move;
        if (wantMove == null) {
            double hSpd = prevF == null ? 0 : Math.hypot(f.x - prevF.x, f.z - prevF.z);
            double dy = prevF == null ? 0 : f.y - prevF.y;
            if (dy > 0.08) wantMove = "Jump";
            else if (dy < -0.12) wantMove = "Fall";
            else if (hSpd > 0.21) wantMove = "Sprint";
            else if (hSpd > 0.13) wantMove = "Run";
            else if (hSpd > 0.04) wantMove = "Walk";
            else wantMove = "Idle";
        }
        if (f.anim == null) {
            if (!wantMove.equals(pb.curMove)) {
                try {
                    AnimationUtils.playAnimation(
                            pb.actor, AnimationSlot.Movement, wantMove, true, es);
                } catch (RuntimeException ignored) {
                }
                pb.curMove = wantMove;
            }
        } else if (pb.curMove != null) {
            try {
                AnimationUtils.stopAnimation(pb.actor, AnimationSlot.Movement, true, es);
            } catch (RuntimeException ignored) {
            }
            pb.curMove = null;
        }

        if (f.anim != null && !f.anim.equals(pb.curAnim)) {
            try {
                AnimationUtils.playAnimation(
                        pb.actor, AnimationSlot.Action, FLIGHT_ANIM_SET, f.anim, true, es);
            } catch (RuntimeException ignored) {
            }
            pb.curAnim = f.anim;
        } else if (f.anim == null && pb.curAnim != null) {
            try {
                AnimationUtils.stopAnimation(pb.actor, AnimationSlot.Action, true, es);
            } catch (RuntimeException ignored) {
            }
            pb.curAnim = null;
        }

        if (f.hook != null) {
            Vector3d anchor = new Vector3d(f.hook[0], f.hook[1], f.hook[2]);
            Vector3d from = new Vector3d(f.x, f.y + GrappleCablePhysics.g("hipUp"), f.z);
            Vector3d dir = new Vector3d(anchor).sub(from);
            if (dir.lengthSquared() > 1e-4) dir.normalize();
            else dir.set(0, 0, -1);
            if (!pb.hooked) {
                spawnHooks(pb, es, anchor, dir);
                pb.hooked = true;
            } else {
                updateHooks(pb, es, anchor, dir);
            }
        } else if (pb.hooked) {
            clearHooks(pb);
            pb.hooked = false;
        }

        if (f.boost) spawnBoost(pb.w, es, pb.actor, new Vector3d(f.x, f.y, f.z));
    }

    public static void command(
            String[] a,
            PlayerRef pr,
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            World w,
            Consumer<String> reply) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "rec", "record" -> {
                String name = clean(a.length >= 2 ? a[1] : "take1");
                ActiveRec r = new ActiveRec();
                r.rec.name = name;
                recording.put(pr.getUuid(), r);
                reply.accept("recording '" + name + "' at 30 Hz; run /titan replay stop when done");
            }
            case "stop" -> save(pr.getUuid(), reply);
            case "play" -> {
                if (a.length < 2) {
                    reply.accept("/titan replay play <name> [loop]");
                    return;
                }
                String name = clean(a[1]);
                boolean loop = a.length >= 3 && a[2].equalsIgnoreCase("loop");
                play(name, loop, pr, es, ref, w, reply);
            }
            case "clear" -> {
                stopPlayback(w, es);
                reply.accept("replay actor cleared");
            }
            case "list" -> {
                if (dir == null || !Files.isDirectory(dir)) {
                    reply.accept("no replays saved yet");
                    return;
                }
                try (var s = Files.list(dir)) {
                    List<String> names =
                            s.filter(p -> p.toString().endsWith(".json"))
                                    .map(p -> p.getFileName().toString().replace(".json", ""))
                                    .sorted()
                                    .toList();
                    reply.accept(
                            names.isEmpty()
                                    ? "no replays saved yet"
                                    : "replays: " + String.join(", ", names));
                } catch (Exception e) {
                    reply.accept("list failed: " + e);
                }
            }
            case "scout" -> scout(a, w, reply);
            default ->
                    reply.accept(
                            "/titan replay rec <name> | stop | play <name> [loop] | clear | list |"
                                    + " scout <x0,y0,z0;x1,y1,z1;...> [radius]");
        }
    }

    private static void scout(String[] a, World w, Consumer<String> reply) {
        if (a.length < 2) {
            reply.accept("/titan replay scout <x0,y0,z0;x1,y1,z1;...> [radius]");
            return;
        }
        int rad = 1;
        int end = a.length;
        if (a.length >= 3 && !a[a.length - 1].contains(",") && !a[a.length - 1].contains(";")) {
            try {
                rad = Math.max(0, Math.min(4, Integer.parseInt(a[a.length - 1])));
                end = a.length - 1;
            } catch (NumberFormatException ignored) {
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < end; i++) sb.append(a[i]);
        String[] ptsRaw = sb.toString().replace(" ", "").split(";");
        List<Vector3d> pts = new ArrayList<>();
        for (String p : ptsRaw) {
            String[] c = p.split(",");
            if (c.length != 3) continue;
            try {
                pts.add(
                        new Vector3d(
                                Double.parseDouble(c[0]),
                                Double.parseDouble(c[1]),
                                Double.parseDouble(c[2])));
            } catch (NumberFormatException ignored) {
            }
        }
        if (pts.size() < 2) {
            reply.accept("need at least 2 waypoints (x,y,z;x,y,z)");
            return;
        }
        double totalDist = 0;
        int hits = 0;
        String firstHit = null;
        for (int s = 0; s < pts.size() - 1; s++) {
            Vector3d p0 = pts.get(s), p1 = pts.get(s + 1);
            double d = p0.distance(p1);
            totalDist += d;
            int steps = Math.max(1, (int) Math.ceil(d));
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                int cx = (int) Math.floor(p0.x + (p1.x - p0.x) * t);
                int cy = (int) Math.floor(p0.y + (p1.y - p0.y) * t);
                int cz = (int) Math.floor(p0.z + (p1.z - p0.z) * t);
                boolean hitHere = false;
                for (int dx = -rad; dx <= rad && !hitHere; dx++)
                    for (int dy = -rad; dy <= rad && !hitHere; dy++)
                        for (int dz = -rad; dz <= rad && !hitHere; dz++) {
                            int id = TitanEngine.worldBlock(w, cx + dx, cy + dy, cz + dz);
                            if (TitanEngine.isSolid(id)) {
                                hitHere = true;
                                hits++;
                                if (firstHit == null) {
                                    int safeY = cy + dy;
                                    while (safeY < cy + 40
                                            && TitanEngine.isSolid(
                                                    TitanEngine.worldBlock(
                                                            w, cx + dx, safeY, cz + dz))) safeY++;
                                    firstHit =
                                            String.format(
                                                    "seg %d->%d at (%d,%d,%d) %s (clear Y>=%d)",
                                                    s + 1,
                                                    s + 2,
                                                    cx + dx,
                                                    cy + dy,
                                                    cz + dz,
                                                    TitanEngine.blockName(id),
                                                    safeY + rad);
                                }
                            }
                        }
            }
        }
        String msg =
                hits == 0
                        ? String.format(
                                "SCOUT CLEAR: 0 collisions across %.1f blocks (rad=%d)",
                                totalDist, rad)
                        : String.format(
                                "SCOUT BLOCKED: %d collision sample(s) across %.1f blocks (rad=%d);"
                                        + " first: %s",
                                hits, totalDist, rad, firstHit);
        TitanEngine.log(msg);
        reply.accept(msg);
    }

    private static void save(UUID who, Consumer<String> reply) {
        ActiveRec r = recording.remove(who);
        if (r == null) {
            reply.accept("not recording");
            return;
        }
        if (r.rec.frames.isEmpty()) {
            reply.accept("0 frames recorded");
            return;
        }
        try {
            Files.createDirectories(dir);
            Path out = dir.resolve(r.rec.name + ".json");
            Files.writeString(out, GSON.toJson(r.rec));
            String msg =
                    String.format(
                            "REPLAY saved '%s' (%d frames, %.2fs) to %s",
                            r.rec.name,
                            r.rec.frames.size(),
                            r.rec.frames.size() / 30.0,
                            out.getFileName());
            TitanEngine.log(msg);
            reply.accept(msg);
        } catch (Exception e) {
            reply.accept("save failed: " + e);
        }
    }

    private static void play(
            String name,
            boolean loop,
            PlayerRef pr,
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            World w,
            Consumer<String> reply) {
        if (dir == null) {
            reply.accept("replays folder not ready");
            return;
        }
        Path in = dir.resolve(name + ".json");
        if (!Files.exists(in)) {
            reply.accept("no replay named '" + name + "'");
            return;
        }
        Recording rec;
        try {
            rec = GSON.fromJson(Files.readString(in), Recording.class);
        } catch (Exception e) {
            reply.accept("read failed: " + e);
            return;
        }
        if (rec == null || rec.frames == null || rec.frames.isEmpty()) {
            reply.accept("replay is empty");
            return;
        }
        stopPlayback(w, es);
        Frame f0 = rec.frames.get(0);
        Holder<EntityStore> h = EntityStore.REGISTRY.newHolder();
        h.addComponent(
                NetworkId.getComponentType(),
                new NetworkId(es.getExternalData().takeNextNetworkId()));
        h.addComponent(
                TransformComponent.getComponentType(),
                new TransformComponent(
                        new Vector3d(f0.x, f0.y, f0.z), new Rotation3f(0f, f0.by, 0f)));
        h.addComponent(
                HeadRotation.getComponentType(),
                new HeadRotation(new Rotation3f(f0.hp, f0.hy, 0f)));
        ModelComponent mc = es.getComponent(ref, ModelComponent.getComponentType());
        if (mc != null)
            h.addComponent(ModelComponent.getComponentType(), new ModelComponent(mc.getModel()));
        else {
            ModelAsset ma = ModelAsset.getAssetMap().getAsset("Player");
            if (ma != null)
                h.addComponent(
                        ModelComponent.getComponentType(),
                        new ModelComponent(Model.createUnitScaleModel(ma)));
        }
        PlayerSkinComponent sk = es.getComponent(ref, PlayerSkinComponent.getComponentType());
        if (sk != null && sk.getPlayerSkin() != null) {
            PlayerSkin copy = new PlayerSkin(sk.getPlayerSkin());
            copy.cape = null;
            copy.overtop = null;
            h.addComponent(PlayerSkinComponent.getComponentType(), new PlayerSkinComponent(copy));
        }
        InventoryComponent.Armor armor =
                es.getComponent(ref, InventoryComponent.Armor.getComponentType());
        if (armor != null)
            h.addComponent(
                    InventoryComponent.Armor.getComponentType(),
                    (InventoryComponent.Armor) armor.clone());
        InventoryComponent.Hotbar hotbar =
                es.getComponent(ref, InventoryComponent.Hotbar.getComponentType());
        if (hotbar != null)
            h.addComponent(
                    InventoryComponent.Hotbar.getComponentType(),
                    (InventoryComponent.Hotbar) hotbar.clone());
        h.addComponent(ActiveAnimationComponent.getComponentType(), new ActiveAnimationComponent());
        h.ensureComponent(UUIDComponent.getComponentType());
        h.ensureComponent(EntityStore.REGISTRY.getNonSerializedComponentType());
        Ref<EntityStore> actor = es.addEntity(h, AddReason.SPAWN);
        playing.put(w, new Playback(w, rec, loop, actor));
        String msg =
                String.format(
                        "REPLAY playing '%s' (%.2fs%s)",
                        name, rec.frames.size() / 30.0, loop ? ", looping" : "");
        TitanEngine.log(msg);
        reply.accept(msg);
    }

    private static void stopPlayback(World w, Store<EntityStore> es) {
        Playback pb = playing.remove(w);
        if (pb == null) return;
        clearHooks(pb);
        if (pb.actor != null && pb.actor.isValid()) es.removeEntity(pb.actor, RemoveReason.REMOVE);
    }

    private static void spawnHooks(
            Playback pb, Store<EntityStore> es, Vector3d anchor, Vector3d dir) {
        ModelAsset m = ModelAsset.getAssetMap().getAsset("Debug_Chain_Hook");
        int chain =
                Beam.getAssetMap().getIndex(GrappleCablePhysics.g("rope") > 0 ? "Rope" : "Chain");
        for (int i = 0; i < 2; i++)
            try {
                Holder<EntityStore> h = EntityStore.REGISTRY.newHolder();
                h.addComponent(
                        NetworkId.getComponentType(),
                        new NetworkId(es.getExternalData().takeNextNetworkId()));
                h.addComponent(
                        TransformComponent.getComponentType(),
                        new TransformComponent(hookSpot(anchor, dir, i), facing(dir)));
                if (m != null)
                    h.addComponent(
                            ModelComponent.getComponentType(),
                            new ModelComponent(Model.createUnitScaleModel(m)));
                h.addComponent(
                        BeamComponent.getComponentType(),
                        new BeamComponent(
                                AttachedBeam.toEntity(
                                        chain,
                                        (float) GrappleCablePhysics.g("cableSize"),
                                        (float) GrappleCablePhysics.g("cableNear"),
                                        null,
                                        new Vector3f(),
                                        pb.actor,
                                        "Belly",
                                        new Vector3f(
                                                (float)
                                                        ((i == 0 ? 1 : -1)
                                                                * GrappleCablePhysics.g("hipOut")),
                                                (float) (GrappleCablePhysics.g("hipUp") - 0.859),
                                                (float) GrappleCablePhysics.g("hipFront")))));
                h.ensureComponent(UUIDComponent.getComponentType());
                h.ensureComponent(EntityStore.REGISTRY.getNonSerializedComponentType());
                pb.hooks[i] = es.addEntity(h, AddReason.SPAWN);
            } catch (RuntimeException e) {
                TitanEngine.log("REPLAY hook spawn failed: " + e);
            }
    }

    @SuppressWarnings("unchecked")
    private static void updateHooks(
            Playback pb, Store<EntityStore> es, Vector3d anchor, Vector3d dir) {
        for (int i = 0; i < 2; i++) {
            Ref<EntityStore> h = (Ref<EntityStore>) pb.hooks[i];
            TransformComponent t =
                    h == null || !h.isValid()
                            ? null
                            : es.getComponent(h, TransformComponent.getComponentType());
            if (t != null) t.setPosition(hookSpot(anchor, dir, i));
        }
    }

    @SuppressWarnings("unchecked")
    private static void clearHooks(Playback pb) {
        for (int i = 0; i < 2; i++) {
            Ref<EntityStore> h = (Ref<EntityStore>) pb.hooks[i];
            pb.hooks[i] = null;
            if (h != null && h.isValid()) h.getStore().removeEntity(h, RemoveReason.REMOVE);
        }
    }

    private static Vector3d hookSpot(Vector3d anchor, Vector3d dir, int i) {
        Vector3d side = new Vector3d(-dir.z, 0, dir.x);
        if (side.lengthSquared() < 1e-6) side.set(1, 0, 0);
        side.normalize(i == 0 ? -GrappleCablePhysics.g("side") : GrappleCablePhysics.g("side"));
        return new Vector3d(anchor).add(side);
    }

    private static Rotation3f facing(Vector3d d) {
        return new Rotation3f(
                (float) Math.atan2(d.y, Math.hypot(d.x, d.z)), (float) Math.atan2(-d.x, -d.z), 0f);
    }

    private static void spawnBoost(
            World w, Store<EntityStore> es, Ref<EntityStore> actor, Vector3d at) {
        try {
            NetworkId id = es.getComponent(actor, NetworkId.getComponentType());
            if (id == null) return;
            var jets = new ModelParticle[2];
            for (int i = 0; i < 2; i++)
                jets[i] =
                        new ModelParticle(
                                "Titan_Rig_Burst",
                                1,
                                null,
                                EntityPart.Self,
                                "Chest",
                                new Vector3f(
                                        (float)
                                                ((i == 0 ? 1 : -1)
                                                        * GrappleCablePhysics.g("nozzleOut")),
                                        (float) (GrappleCablePhysics.g("nozzleUp") - 1.062),
                                        (float) (0.047 - GrappleCablePhysics.g("nozzleBack"))),
                                new com.hypixel.hytale.protocol.Direction(
                                        0,
                                        (float) Math.toRadians(GrappleCablePhysics.g("nozzleTilt")),
                                        0),
                                false,
                                false);
            var packet = new SpawnModelParticles(id.getId(), jets);
            for (PlayerRef p : w.getPlayerRefs())
                if (p.getTransform() != null && p.getTransform().getPosition().distance(at) < 96)
                    p.getPacketHandler().writeNoCache(packet);
            int sfx =
                    SoundEvent.getAssetMap()
                            .getIndexOrDefault("SFX_Tool_Goblin_Rocket_Boots_Jump", -1);
            if (sfx >= 0)
                SoundUtil.playSoundEvent3d(sfx, SoundCategory.SFX, at.x, at.y + 1, at.z, es);
        } catch (RuntimeException ignored) {
        }
    }

    private static String clean(String raw) {
        String s = raw.replaceAll("[^a-zA-Z0-9_-]", "");
        return s.isEmpty() ? "take1" : s;
    }
}
