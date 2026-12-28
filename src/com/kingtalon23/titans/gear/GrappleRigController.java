package com.kingtalon23.titans.gear;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.builtin.beam.AttachedBeam;
import com.hypixel.hytale.builtin.beam.BeamComponent;
import com.hypixel.hytale.builtin.beam.asset.Beam;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.protocol.VelocityThresholdStyle;
import com.hypixel.hytale.protocol.packets.connection.PongType;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.InteractionChain;
import com.hypixel.hytale.server.core.entity.InteractionManager;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.damage.DamageDataComponent;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerInput;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.interaction.InteractionModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.modules.splitvelocity.VelocityConfig;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.HearingSensor;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SlopeOrientation;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class GrappleRigController {
    public static final String BOOST = "Titan_Gear_Boost", HOLD = "Titan_Gear_Hook";
    private static final String RIG = "Titan_Grapple_Rig", FLIGHT = "Titan_Rig_Flight";
    private static final String HOOK = "Root_Titan_Gear_Hook",
            SLASH = "Root_Titan_Gear_Slash",
            BLADES = "Titan_Blades_";

    private static final class Shot {
        @Nullable TitanPart part;
        final Vector3i cell = new Vector3i();
        final Vector3d local = new Vector3d();
        final Vector3d from = new Vector3d(), anchor = new Vector3d(), moves = new Vector3d();
        double flown, far;
        boolean fast, byCommand;
        volatile boolean over;
        double clear = 99, ahead = 8;
        int guards;
        double hidden, fastest, time, way;
        int ticks, pushes, maxTicks;
        final Ref<?>[] hooks = new Ref<?>[2];
    }

    private static final class Flyer {
        final GrappleCablePhysics cable = new GrappleCablePhysics();
        final Vector3d last = new Vector3d();
        String name = "?";
        Ref<EntityStore> ref;
        World w;
        @Nullable Shot shot;
        int over;
        int held, gone;
        boolean down, known, soft;
        int air, dash;
        @Nullable String flightClip;
        int flightLock, flightHold;
        volatile boolean key;
        float camD = 4.4f, camY = 0f, camP = 0f, camF = 70f;
        float camD0, camY0, camP0, camF0, camD1, camY1, camP1, camF1;
        double camT, camDur;
        boolean press, guard, hadGear, keyWas;
        long hinted = -1000000, bladeHinted = -1000000;
        byte hops;
        boolean jumps;
        @Nullable String busy = "";
        int ground, rest;
        boolean stands;
        int told;
        String asked = "";
        final Vector3d own = new Vector3d();
        int blows, wait;
        boolean heavy;
        final Vector3d pace = new Vector3d();
        @Nullable SlopeOrientation.Pose pose;
        SlopeOrientation.Way way = SlopeOrientation.FLAT;
        int clip, test;
        double testAngle, testFast = Double.NaN;
        int slash, look;
        final Vector3d eye = new Vector3d();
        @Nullable volatile Vector3d wish;
        int wishHold;
        volatile int wishAge = 999;
    }

    private static final class ShiftLock {
        boolean applied;
        int landTicks;
        int activeTicks;
        com.hypixel.hytale.server.core.entity.InteractionChain chain;
    }

    private static final Map<UUID, Flyer> flyers = new ConcurrentHashMap<>();
    private static final Map<UUID, ShiftLock> shiftLocks = new ConcurrentHashMap<>();

    public static boolean hooked(UUID id) {
        Flyer f = flyers.get(id);
        return f != null && f.shot != null && f.shot.fast;
    }

    @Nullable
    public static Vector3d hangsOn(UUID id, TitanPart root) {
        Flyer f = flyers.get(id);
        Shot t = f == null ? null : f.shot;
        return t != null && t.fast && t.part != null && TitanEngine.root(t.part) == root
                ? new Vector3d(t.anchor)
                : null;
    }

    public static boolean shoved(Ref<EntityStore> who, Vector3d v) {
        for (Flyer f : flyers.values())
            if (f.shot != null && f.shot.fast && who.equals(f.ref)) {
                f.cable.v.set(v);
                return true;
            }
        return false;
    }

    public static boolean blades(String item) {
        return item.startsWith(BLADES);
    }

    private record Pose(Vector3d pos, Quaterniond rot) {}

    private static final Map<TitanPart, java.util.ArrayDeque<Pose>> poses =
            new java.util.HashMap<>();

    private static void poses(World w) {
        poses.keySet().removeIf(p -> !TitanEngine.parts.contains(p));
        for (TitanPart p : grids(w)) {
            java.util.ArrayDeque<Pose> l =
                    poses.computeIfAbsent(p, k -> new java.util.ArrayDeque<>());
            l.addLast(new Pose(new Vector3d(p.pos), new Quaterniond(p.rot)));
            while (l.size() > 5) l.pollFirst();
        }
    }

    public static double speed(Ref<EntityStore> who, TitanPart p, Vector3i at) {
        return against(who, p, at).length();
    }

    static Vector3d against(Ref<EntityStore> who, TitanPart p, Vector3i at) {
        for (Flyer f : flyers.values()) {
            if (!who.equals(f.ref)) continue;
            Vector3d v =
                    new Vector3d(
                            f.heavy && f.pace.length() > f.cable.real.length()
                                    ? f.pace
                                    : f.cable.real);
            return v.sub(drifts(p, at));
        }
        return new Vector3d();
    }

    private static Vector3d drifts(TitanPart p, Vector3i at) {
        java.util.ArrayDeque<Pose> l = poses.get(p);
        if (l == null || l.size() < 2) return new Vector3d();
        Vector3d in = new Vector3d(at.x + 0.5, at.y + 0.5, at.z + 0.5).sub(p.pivot);
        Pose a = l.peekFirst(), b = l.peekLast();
        Vector3d moved =
                b.rot.transform(new Vector3d(in))
                        .add(b.pos)
                        .sub(a.rot.transform(new Vector3d(in)).add(a.pos))
                        .mul(30.0 / (l.size() - 1));
        return moved.length() < 60 ? moved : new Vector3d();
    }

    private static SlopeOrientation.Way way(Flyer f, Store<EntityStore> es) {
        if (f.test > 0) return new SlopeOrientation.Way(f.testAngle, f.testFast, true);
        Vector3d v = f.cable.lately(1 / 30.0), look = look(es, f.ref), from = eye(f.last);
        double best = 12;
        int[] hit = new int[3];
        Vector3d with = null;
        for (TitanPart p : grids(f.w)) {
            double d =
                    GrappleCablePhysics.ray(
                            local(p, from),
                            turned(p, look),
                            best,
                            (x, u, z) -> TitanEngine.isSolid(p.blockAt(x, u, z)),
                            hit);
            if (d >= 0 && d < best) {
                best = d;
                with = drifts(p, new Vector3i(hit[0], hit[1], hit[2]));
            }
        }
        return SlopeOrientation.of(
                with == null ? v : v.sub(with), look, GrappleCablePhysics.g("slantFrom"));
    }

    private static void plays(Flyer f, Store<EntityStore> es, String clip) {
        try {
            var pl =
                    es.getComponent(
                            f.ref,
                            com.hypixel.hytale.server.core.entity.entities.Player
                                    .getComponentType());
            ItemStack held =
                    pl.getInventory()
                            .getHotbar()
                            .getItemStack((short) pl.getInventory().getActiveHotbarSlot());
            AnimationUtils.playAnimation(
                    f.ref,
                    AnimationSlot.Action,
                    held.getItem().getPlayerAnimationsId(),
                    clip,
                    true,
                    es);
        } catch (RuntimeException e) {
            TitanEngine.log("CUT: no clip " + clip + " (" + e + ")");
        }
    }

    private static void draws(Ref<EntityStore> who) {
        for (Flyer f : flyers.values())
            if (who.equals(f.ref)) {
                stopFlight(f, who.getStore());
                f.pose = new SlopeOrientation.Pose(way(f, who.getStore()));
                f.clip = f.dash = 0;
                f.guard = false;
                plays(f, who.getStore(), String.format("TitanReady%02d", f.pose.on));
            }
    }

    private static void holds(Flyer f, Store<EntityStore> es) {
        if (f.test > 0 && --f.test == 0) {
            f.test = 1;
            slash(f.ref, true);
            f.test = 0;
        } else if (f.pose != null && f.test == 0) {
            if (!charges(es, f.ref)) {
                f.pose = null;
                f.flightClip = null;
                AnimationUtils.stopAnimation(f.ref, AnimationSlot.Action, true, es);
            } else if (TitanEngine.ticks % 3 == 0
                    && f.pose.follows(
                            way(f, es),
                            3,
                            GrappleCablePhysics.g("slantLeaves"),
                            (int) GrappleCablePhysics.g("slantTicks"),
                            (int) Math.round(30 * GrappleCablePhysics.g("slantEvery")),
                            (int) Math.round(30 * GrappleCablePhysics.g("slantBack"))))
                plays(f, es, String.format("TitanReady%02d", f.pose.on));
        }
        if (f.clip > 1) f.clip--;
        else if (f.clip == 1 && f.slash <= 0 && !charges(es, f.ref)) {
            f.clip = 0;
            f.flightClip = null;
            if (f.pose == null && (f.shot == null || !f.shot.fast))
                AnimationUtils.stopAnimation(f.ref, AnimationSlot.Action, true, es);
        }
    }

    public static void slice(
            Store<EntityStore> es,
            Ref<EntityStore> who,
            double angle,
            double fast,
            java.util.function.Consumer<String> reply) {
        if (!blades(es, who)) {
            reply.accept("take Titan blades in hand first");
            return;
        }
        for (Flyer f : flyers.values())
            if (who.equals(f.ref)) {
                f.testAngle = SlopeOrientation.full(angle);
                f.testFast = fast;
                f.test = 20;
                draws(who);
                reply.accept(
                        String.format(
                                "pose %02d, then clip %02d and a cut at %.0f degrees, %.1f"
                                        + " blocks/s, into what is within reach before you",
                                f.pose.on,
                                SlopeOrientation.sector(f.testAngle),
                                f.testAngle,
                                fast));
                return;
            }
        reply.accept("not yet, try again in a moment");
    }

    static void slash(Ref<EntityStore> who, boolean heavy) {
        for (Flyer f : flyers.values())
            if (who.equals(f.ref)) {
                f.heavy = heavy;
                f.blows = heavy ? 1 : 2;
                f.wait =
                        heavy
                                ? Math.max(
                                        0,
                                        (int) Math.round(30 * GrappleCablePhysics.g("sliceFrom"))
                                                - 1)
                                : 4;
                f.slash = heavy ? 18 : 16;
                f.look = f.slash - f.wait - 1;
                f.pace.set(f.cable.real);
                String how = "";
                if (heavy) {
                    Store<EntityStore> es = who.getStore();
                    f.way = way(f, es);
                    int clip = f.way.sector();
                    how =
                            String.format(
                                    ", %.0f degrees at %.1f blocks/s across the view%s: sector %d,"
                                            + " pose %s, clip %02d",
                                    f.way.angle(),
                                    f.way.speed(),
                                    f.way.moves() ? "" : " (too slow, so flat)",
                                    f.way.sector(),
                                    f.pose == null ? "none" : String.format("%02d", f.pose.on),
                                    clip);
                    if (f.test == 0) f.testFast = Double.NaN;
                    stopFlight(f, es);
                    plays(f, es, String.format("TitanSlice%02d", clip));
                    f.clip = (int) Math.round(30 * GrappleCablePhysics.g("sliceClip"));
                    f.guard = false;
                    f.dash = 0;
                } else if (f.pose != null) f.clip = 1;
                f.pose = null;
                TitanPartDamageHandler.swings.put(who, TitanEngine.ticks);
                TitanEngine.log(
                        String.format(
                                        "CUT %s: %s at %.1f blocks/s",
                                        f.name,
                                        heavy ? "lets go of the charge, both blades" : "swings",
                                        f.pace.length())
                                + how);
            }
    }

    public static final class Strike
            extends com.hypixel.hytale.server.core.modules.interaction.interaction.config
                    .SimpleInstantInteraction {
        public static final com.hypixel.hytale.codec.builder.BuilderCodec<Strike> CODEC =
                com.hypixel.hytale.codec.builder.BuilderCodec.builder(
                                Strike.class,
                                Strike::new,
                                com.hypixel.hytale.server.core.modules.interaction.interaction
                                        .config.SimpleInstantInteraction.CODEC)
                        .append(
                                new com.hypixel.hytale.codec.KeyedCodec<>(
                                        "Heavy", com.hypixel.hytale.codec.Codec.BOOLEAN),
                                (s, v) -> s.heavy = v,
                                s -> s.heavy)
                        .add()
                        .append(
                                new com.hypixel.hytale.codec.KeyedCodec<>(
                                        "Draws", com.hypixel.hytale.codec.Codec.BOOLEAN),
                                (s, v) -> s.draws = v,
                                s -> s.draws)
                        .add()
                        .append(
                                new com.hypixel.hytale.codec.KeyedCodec<>(
                                        "Waits", com.hypixel.hytale.codec.Codec.BOOLEAN),
                                (s, v) -> s.waits = v,
                                s -> s.waits)
                        .add()
                        .build();
        private boolean heavy, draws, waits;

        @Override
        public com.hypixel.hytale.protocol.WaitForDataFrom getWaitForDataFrom() {
            return waits
                    ? com.hypixel.hytale.protocol.WaitForDataFrom.Server
                    : super.getWaitForDataFrom();
        }

        @Override
        protected void firstRun(
                com.hypixel.hytale.protocol.InteractionType type,
                com.hypixel.hytale.server.core.entity.InteractionContext in,
                com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler
                        cool) {
            SafeExecutor.run(
                    "blades",
                    () -> {
                        if (draws) draws(in.getEntity());
                        else slash(in.getEntity(), heavy);
                    });
        }
    }

    private static boolean charges(Store<EntityStore> es, Ref<EntityStore> ref) {
        InteractionManager m =
                es.getComponent(ref, InteractionModule.get().getInteractionManagerComponent());
        if (m != null)
            for (InteractionChain c : m.getChains().values()) {
                RootInteraction r = c.getInitialRootInteraction();
                if (r != null
                        && SLASH.equals(r.getId())
                        && c.getServerState() == InteractionState.NotFinished) return true;
            }
        return false;
    }

    private static final double[][] FAN = {
        {0, 0},
        {-22, 0},
        {22, 0},
        {0, -22},
        {0, 18},
        {-45, 0},
        {45, 0},
        {-30, -25},
        {30, -25},
        {-70, 0},
        {70, 0}
    };

    private static void strokes(Flyer f, Store<EntityStore> es, Vector3d at) {
        Vector3d now = eye(at), was = new Vector3d(f.eye);
        f.eye.set(now);
        if (f.slash <= 0) return;
        f.slash--;
        if (f.wait > 0) {
            f.wait--;
            return;
        }
        double way = was.distance(now),
                reach = GrappleCablePhysics.g(f.heavy ? "heavyReach" : "reach");
        if (way > 2.5) return;
        Vector3d look = look(es, f.ref);
        double yaw = Math.atan2(look.x, look.z),
                pitch = Math.asin(KinematicRig.clamp(look.y, -1, 1));
        List<TitanPart> near = grids(f.w);
        int[] hit = new int[3];
        if (f.slash == f.look
                && GrappleCablePhysics.ray(
                                now,
                                look,
                                reach,
                                (x, u, z) ->
                                        TitanEngine.isSolid(TitanEngine.worldBlock(f.w, x, u, z)),
                                hit)
                        >= 0)
            SleepingTitanManager.touched(es, hit[0], hit[1], hit[2], false, f.ref);
        for (int i = (int) Math.ceil(way / 0.6); i >= 0; i--) {
            Vector3d from = new Vector3d(now).lerp(was, i == 0 ? 0 : Math.min(1, i * 0.6 / way));
            for (double[] a : FAN) {
                double y = yaw + Math.toRadians(a[0]),
                        q = KinematicRig.clamp(pitch + Math.toRadians(a[1]), -1.5, 1.5),
                        best = reach;
                Vector3d dir =
                        new Vector3d(
                                Math.sin(y) * Math.cos(q), Math.sin(q), Math.cos(y) * Math.cos(q));
                double wall =
                        GrappleCablePhysics.ray(
                                from,
                                dir,
                                reach,
                                (x, u, z) ->
                                        TitanEngine.isSolid(TitanEngine.worldBlock(f.w, x, u, z)),
                                hit);
                if (wall >= 0) best = wall;
                TitanPart on = null;
                Vector3i cell = null;
                for (TitanPart p : near) {
                    double d =
                            GrappleCablePhysics.ray(
                                    local(p, from),
                                    turned(p, dir),
                                    best,
                                    (x, u, z) -> TitanEngine.isSolid(p.blockAt(x, u, z)),
                                    hit);
                    if (d >= 0 && d < best) {
                        best = d;
                        on = p;
                        cell = new Vector3i(hit[0], hit[1], hit[2]);
                    }
                }
                if (on == null) continue;
                var pl =
                        es.getComponent(
                                f.ref,
                                com.hypixel.hytale.server.core.entity.entities.Player
                                        .getComponentType());
                TitanEngine.log(
                        String.format(
                                "CUT %s strikes %s, %.1f blocks from the eyes, %d ticks after the"
                                        + " swing began",
                                f.name, on.name, best, (f.heavy ? 18 : 16) - f.slash));
                if (--f.blows <= 0) f.slash = 0;
                else f.wait = 4;
                TitanPartDamageHandler.weaponHit(
                        f.w,
                        f.ref,
                        on,
                        cell,
                        pl.getInventory()
                                .getHotbar()
                                .getItemStack((short) pl.getInventory().getActiveHotbarSlot()),
                        f.heavy ? f.testFast : Double.NaN,
                        f.heavy,
                        f.way);
                return;
            }
        }
    }

    private static Path file;

    public static void load(Path folder) {
        file = folder.resolve("gear.json");
        try (InputStream in = GrappleRigController.class.getResourceAsStream("/titans/gear.json")) {
            if (in == null) {
                TitanEngine.log("gear.json missing from the jar; no cable gear");
                return;
            }
            String own = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            GrappleCablePhysics.read(JsonParser.parseString(own).getAsJsonObject());
            double now = GrappleCablePhysics.g("version"), then = now;
            if (Files.exists(file))
                try {
                    JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                    then = o.has("version") ? o.get("version").getAsDouble() : 1;
                } catch (RuntimeException e) {
                    then = 0;
                }
            else then = 0;
            if (then < now) {
                Files.createDirectories(folder);
                Files.writeString(file, own);
                if (then > 0)
                    TitanEngine.log(
                            "CABLE numbers: gear.json in the data folder was for an older cable and"
                                    + " is replaced");
            }
        } catch (Exception e) {
            TitanEngine.log("gear.json failed to load: " + e);
        }
        TitanEngine.log("CABLE numbers: " + reload());
    }

    static String reload() {
        try {
            GrappleCablePhysics.read(
                    JsonParser.parseString(Files.readString(file)).getAsJsonObject());
            return GrappleCablePhysics.set + " from " + file;
        } catch (Exception e) {
            return "could not read " + file + " (" + e + "), still " + GrappleCablePhysics.set;
        }
    }

    static String change(String name, double value) {
        if (!GrappleCablePhysics.set.containsKey(name))
            return "no such number; there are " + GrappleCablePhysics.set.keySet();
        GrappleCablePhysics.set.put(name, value);
        try {
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            o.addProperty(name, value);
            Files.writeString(
                    file, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o));
            return name + " = " + value;
        } catch (Exception e) {
            return name + " = " + value + ", but it could not be saved: " + e;
        }
    }

    private static void fire(
            Flyer f, Store<EntityStore> es, Vector3d eye, Vector3d dir, boolean byCommand) {
        if (f.shot != null) release(f, es, "hooks shot again");
        Shot s = new Shot();
        s.byCommand = byCommand;
        double range = GrappleCablePhysics.g("range"), best = range;
        int[] hit = new int[3];
        double far =
                GrappleCablePhysics.ray(
                        eye,
                        dir,
                        range,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(f.w, x, y, z)),
                        hit);
        if (far >= 0) {
            s.cell.set(hit[0], hit[1], hit[2]);
            best = far;
        }
        for (TitanPart p : grids(f.w)) {
            double d =
                    GrappleCablePhysics.ray(
                            local(p, eye),
                            turned(p, dir),
                            best,
                            (x, y, z) -> TitanEngine.isSolid(p.blockAt(x, y, z)),
                            hit);
            if (d >= 0 && d < best) {
                best = far = d;
                s.part = p;
                s.cell.set(hit[0], hit[1], hit[2]);
            }
        }
        sound(es, "SFX_Tool_Hookshot_Fire", eye);
        if (far < 0) {
            TitanEngine.log(
                    String.format("CABLE %s: nothing to hook within %.0f blocks", f.name, range));
            return;
        }
        s.anchor.set(eye).fma(far, dir);
        s.local.set(s.part == null ? s.anchor : local(s.part, s.anchor));
        s.from.set(eye).sub(0, 1.6 - GrappleCablePhysics.g("hipUp"), 0);
        s.far = far;
        f.shot = s;
        int id =
                s.part == null
                        ? TitanEngine.worldBlock(f.w, s.cell.x, s.cell.y, s.cell.z)
                        : s.part.blockAt(s.cell.x, s.cell.y, s.cell.z);
        TitanEngine.log(
                String.format(
                        "CABLE %s: hooks out to %s %d,%d,%d %s, %.1f blocks%s",
                        f.name,
                        s.part == null ? "the world" : s.part.name,
                        s.cell.x,
                        s.cell.y,
                        s.cell.z,
                        TitanEngine.blockName(id),
                        far,
                        byCommand ? " (command)" : ""));
        Vector3d way = new Vector3d(dir);
        SafeExecutor.on(f.w, () -> show(f, s, way));
    }

    private static void space(Flyer f, Store<EntityStore> es, String how, boolean counts) {
        boolean air = f.air >= Math.max(1, Math.round(30 * GrappleCablePhysics.g("boostAir")));
        String then =
                !counts
                        ? "ignored, boostKey says otherwise"
                        : !air
                                ? "ignored"
                                : f.busy != null
                                        ? "ignored, " + f.busy
                                        : f.rest > 0
                                                ? String.format(
                                                        "cooldown, %.1f s to go", f.rest / 30.0)
                                                : "boost";
        TitanEngine.log(
                String.format(
                        "CABLE %s: space (%s), %s, %s%s",
                        f.name,
                        how,
                        air ? "in the air" : "on the ground",
                        then,
                        f.shot != null && f.shot.fast ? ", hooked" : ""));
        if (!then.equals("boost")) return;
        burst(f, es, look(es, f.ref), false);
        if (f.pose == null && f.clip <= 0 && f.slash <= 0 && !charges(es, f.ref))
            playFlight(f, es, "RigBoost", 13);
    }

    public static void action(PlayerInputActionEvent.Started e) {
        Ref<EntityStore> ref = e.getPlayerRef();
        PlayerRef p = e.getPlayerRefComponent();
        Flyer f = p == null ? null : flyers.get(p.getUuid());
        if (f == null || ref == null || !ref.isValid() || !ref.equals(f.ref)) return;
        if (gear(ref.getStore(), ref))
            space(f, ref.getStore(), "action", GrappleCablePhysics.g("boostKey") != 2);
    }

    public static void holds(
            com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent e,
            boolean down) {
        Ref<EntityStore> ref = e.getPlayerRef();
        PlayerRef p = e.getPlayerRefComponent();
        Flyer f = p == null ? null : flyers.get(p.getUuid());
        if (f == null || ref == null || !ref.equals(f.ref)) return;
        if (f.key != down)
            TitanEngine.log(
                    "CABLE "
                            + f.name
                            + ": rig key "
                            + (down ? "down" : "up (" + e.getTrigger() + ")"));
        f.key = down;
    }

    private static void playFlight(Flyer f, Store<EntityStore> es, String clip, int lockTicks) {
        try {
            AnimationUtils.playAnimation(f.ref, AnimationSlot.Action, FLIGHT, clip, true, es);
            f.flightClip = clip;
            f.flightLock = lockTicks;
            f.flightHold = lockTicks > 0 ? 0 : 10;
            f.guard = false;
            f.dash = 0;
            TitanEngine.log("CABLE " + f.name + ": flight anim " + clip);
        } catch (RuntimeException e) {
            TitanEngine.log("CABLE: no flight clip " + clip + " (" + e + ")");
        }
    }

    private static void stopFlight(Flyer f, Store<EntityStore> es) {
        if (f.flightClip == null) return;
        f.flightClip = null;
        f.flightLock = 0;
        AnimationUtils.stopAnimation(f.ref, AnimationSlot.Action, true, es);
    }

    private static void flightPose(
            Flyer f, Store<EntityStore> es, boolean hasGear, boolean dead, double dt) {
        if (f.flightLock > 0) f.flightLock--;
        if (f.flightHold > 0) f.flightHold--;
        boolean attacking = f.pose != null || f.clip > 0 || f.slash > 0 || charges(es, f.ref);
        if (attacking) {
            stopFlight(f, es);
            return;
        }
        boolean hooked = f.shot != null && f.shot.fast && !f.cable.hangs;
        boolean airborne = !f.stands && f.air >= 3 && (f.soft || f.flightLock > 0);
        if (!hasGear || dead || f.busy != null || (!hooked && !airborne)) {
            stopFlight(f, es);
            return;
        }
        if (f.flightLock > 0) return;
        Vector3d v = f.cable.lately(dt);
        if (hooked && v.lengthSquared() < 4 && f.cable.v.lengthSquared() > v.lengthSquared())
            v = f.cable.v;
        Vector3d look = look(es, f.ref);
        Vector3d left = SlopeOrientation.left(look);
        double lat = v.dot(left);
        if (hooked) {
            Vector3d mid = new Vector3d(f.last).add(0, 1, 0);
            Vector3d to = new Vector3d(f.shot.anchor).sub(mid);
            if (to.lengthSquared() > 1e-4) lat += 3.0 * to.normalize().dot(left);
        }
        double horiz = Math.hypot(v.x, v.z);
        String cur = f.flightClip, want;
        if ("RigBankLeft".equals(cur) ? lat > 4.5 : lat > 7.5) want = "RigBankLeft";
        else if ("RigBankRight".equals(cur) ? lat < -4.5 : lat < -7.5) want = "RigBankRight";
        else if ("RigFlyUp".equals(cur) ? v.y > 4.5 : v.y > 7.5) want = "RigFlyUp";
        else if ("RigFlyDive".equals(cur) ? v.y < -5.5 : v.y < -9.0) want = "RigFlyDive";
        else if (hooked || horiz > 12.0) want = "RigFlyForward";
        else want = "RigAirDrift";
        if (!want.equals(cur) && (cur == null || f.flightHold <= 0)) playFlight(f, es, want, 0);
    }

    private static void rockets(Flyer f, Store<EntityStore> es) {
        try {
            NetworkId id = es.getComponent(f.ref, NetworkId.getComponentType());
            if (id == null) return;
            var jets = new com.hypixel.hytale.protocol.ModelParticle[2];
            for (int i = 0; i < 2; i++)
                jets[i] =
                        new com.hypixel.hytale.protocol.ModelParticle(
                                "Titan_Rig_Burst",
                                1,
                                null,
                                com.hypixel.hytale.protocol.EntityPart.Self,
                                "Chest",
                                new org.joml.Vector3f(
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
            var packet =
                    new com.hypixel.hytale.protocol.packets.entities.SpawnModelParticles(
                            id.getId(), jets);
            for (PlayerRef p : f.w.getPlayerRefs())
                if (p.getTransform() != null
                        && p.getTransform().getPosition().distance(f.last) < 96)
                    p.getPacketHandler().writeNoCache(packet);
            sound(es, "SFX_Tool_Goblin_Rocket_Boots_Jump", new Vector3d(f.last).add(0, 1, 0));
            var pr = es.getComponent(f.ref, PlayerRef.getComponentType());
            if (pr != null) FlightReplay.markBoost(pr.getUuid());
        } catch (RuntimeException e) {
            TitanEngine.log("CABLE: no flames for the boost (" + e + ")");
        }
    }

    private static final Map<PacketHandler, Boolean> grounded =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static void boots(
            PlayerRef pr, Store<EntityStore> es, Ref<EntityStore> ref, boolean rig) {
        PacketHandler to = pr.getPacketHandler();
        if (to == null || grounded.getOrDefault(to, false) == rig) return;
        grounded.put(to, rig);
        try {
            Map<String, com.hypixel.hytale.protocol.ItemBase> items = new java.util.HashMap<>();
            for (var e :
                    com.hypixel.hytale.server.core.asset.type.item.config.Item.getAssetMap()
                            .getAssetMap()
                            .entrySet()) {
                if (e.getValue().getArmor() == null) continue;
                var q = e.getValue().toPacket();
                if (q.armor == null
                        || q.armor.movementSettings == null
                        || q.armor.movementSettings.extraJumpCount <= 0) continue;
                if (rig) {
                    q = q.clone();
                    q.armor = new com.hypixel.hytale.protocol.ItemArmor(q.armor);
                    q.armor.movementSettings =
                            new com.hypixel.hytale.protocol.ItemMovementSettings();
                }
                items.put(e.getKey(), q);
            }
            if (items.isEmpty()) return;
            var packet = new com.hypixel.hytale.protocol.packets.assets.UpdateItems();
            packet.type = com.hypixel.hytale.protocol.UpdateType.AddOrUpdate;
            packet.items = items;
            to.writeNoCache(packet);
            var worn =
                    es.getComponent(
                            ref,
                            com.hypixel.hytale.server.core.inventory.InventoryComponent.Armor
                                    .getComponentType());
            if (worn != null) worn.markDirty();
            TitanEngine.log(
                    "CABLE "
                            + pr.getUsername()
                            + ": extra jump of "
                            + items.keySet()
                            + (rig ? " off, the rig is worn" : " back on"));
        } catch (RuntimeException e) {
            TitanEngine.log("CABLE: the boots could not be changed (" + e + ")");
        }
    }

    private static final class Looks {
        final com.hypixel.hytale.protocol.PlayerSkin own;
        boolean busy;

        Looks(com.hypixel.hytale.protocol.PlayerSkin own) {
            this.own = new com.hypixel.hytale.protocol.PlayerSkin(own);
        }
    }

    private static final Map<UUID, Looks> looks = new ConcurrentHashMap<>();

    private static void cape(
            PlayerRef pr, Store<EntityStore> es, Ref<EntityStore> ref, boolean rig) {
        Looks l = looks.get(pr.getUuid());
        if (!rig && l == null || l != null && l.busy) return;
        var now = worn(es, ref);
        if (now == null) return;
        boolean bare = now.cape == null && now.overtop == null;
        if (rig && bare) return;
        if (!rig && !bare) {
            looks.remove(pr.getUuid());
            return;
        }
        Looks mine = rig ? new Looks(now) : l;
        if (rig) looks.put(pr.getUuid(), mine);
        mine.busy = true;
        SafeExecutor.on(
                es.getExternalData().getWorld(),
                () -> {
                    mine.busy = false;
                    var is = ref.isValid() && ref.getStore() == es ? worn(es, ref) : null;
                    if (is == null || gear(es, ref) != rig) return;
                    var then = new com.hypixel.hytale.protocol.PlayerSkin(is);
                    if (rig) then.cape = then.overtop = null;
                    else if (is.cape == null && is.overtop == null) {
                        then.cape = mine.own.cape;
                        then.overtop = mine.own.overtop;
                    }
                    es.putComponent(
                            ref,
                            com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent
                                    .getComponentType(),
                            new com.hypixel.hytale.server.core.modules.entity.player
                                    .PlayerSkinComponent(then));
                    if (!rig) looks.remove(pr.getUuid(), mine);
                    TitanEngine.log(
                            "CABLE "
                                    + pr.getUsername()
                                    + ": cape "
                                    + mine.own.cape
                                    + " and overtop "
                                    + mine.own.overtop
                                    + (rig ? " off under the rig" : " back on"));
                });
    }

    @Nullable
    private static com.hypixel.hytale.protocol.PlayerSkin worn(
            Store<EntityStore> es, Ref<EntityStore> ref) {
        var c =
                es.getComponent(
                        ref,
                        com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent
                                .getComponentType());
        return c == null ? null : c.getPlayerSkin();
    }

    private static void burst(Flyer f, Store<EntityStore> es, Vector3d look, boolean byCommand) {
        if (f.rest > 0) {
            TitanEngine.log(
                    String.format("CABLE %s: no burst yet, %.1f s to go", f.name, f.rest / 30.0));
            return;
        }
        f.rest = (int) Math.round(30 * GrappleCablePhysics.g("burstCooldown"));
        boolean on = f.shot != null && f.shot.fast;
        Vector3d before = new Vector3d(f.cable.real);
        if (!on) f.cable.begin();
        f.cable.burst(look);
        f.soft = true;
        f.ground = 0;
        rockets(f, es);
        if (byCommand && f.pose == null && f.clip <= 0 && f.slash <= 0 && !charges(es, f.ref))
            playFlight(f, es, "RigBoost", 13);
        if (!on) letFly(f, es);
        f.told = 6;
        f.asked =
                String.format(
                        "burst%s%s: had %.1f blocks/s %s, looks %s, wants %.1f %s",
                        on ? " on the cables" : " in free flight",
                        byCommand ? " (command)" : "",
                        before.length(),
                        TitanEngine.formatVector(before),
                        TitanEngine.formatVector(look),
                        f.cable.v.length(),
                        TitanEngine.formatVector(f.cable.v));
    }

    private static void release(Flyer f, @Nullable Store<EntityStore> es, String why) {
        Shot s = f.shot;
        if (s == null) return;
        f.shot = null;
        s.over = true;
        if (s.fast && es != null) letFly(f, es);
        TitanEngine.log(
                String.format(
                        "CABLE %s: off, %s; %s after %.1f s, %.1f blocks flown, %d pushes, fastest"
                                + " %.1f, let go at %.1f blocks/s",
                        f.name,
                        why,
                        s.fast ? "pulled" : "never reached its anchor",
                        s.time,
                        s.way,
                        s.pushes,
                        s.fastest,
                        f.cable.real.length()));
        if (f.w != null)
            SafeExecutor.on(
                    f.w,
                    () -> {
                        for (Ref<?> h : s.hooks) remove(h);
                    });
    }

    private static void tick(World w, Store<EntityStore> es, double dt) {
        for (Map.Entry<UUID, Flyer> e : flyers.entrySet()) {
            Flyer f = e.getValue();
            if (f.w == w && (f.ref == null || !f.ref.isValid())) {
                release(f, null, "left the world");
                flyers.remove(e.getKey(), f);
            }
        }
        if (!flyers.isEmpty()) poses(w);
        else poses.clear();
        for (PlayerRef pr : w.getPlayerRefs()) {
            Ref<EntityStore> ref = pr.getReference();
            if (pr.getTransform() == null || ref == null || !ref.isValid() || ref.getStore() != es)
                continue;
            boolean blades = blades(es, ref), gear = gear(es, ref);
            boots(pr, es, ref, gear);
            cape(pr, es, ref, gear);
            Flyer f = flyers.get(pr.getUuid());
            if (f != null && f.w != w) {
                release(f, null, "went to another world");
                flyers.remove(pr.getUuid());
                f = null;
            }
            if (f == null && !blades && !gear) {
                ShiftLock sl = shiftLocks.get(pr.getUuid());
                if (sl != null && sl.applied) clearShiftLock(es, ref, pr, sl);
                continue;
            }
            if (f == null) {
                f = new Flyer();
                f.ref = ref;
                f.w = w;
                flyers.put(pr.getUuid(), f);
            }
            f.ref = ref;
            f.name = pr.getUsername();
            Vector3d at = new Vector3d(pr.getTransform().getPosition());
            if (f.known && at.distance(f.last) > 12) {
                f.cable.forget();
                release(f, null, "teleported");
            }
            f.last.set(at);
            f.known = true;
            Velocity ov = es.getComponent(ref, Velocity.getComponentType());
            if (ov != null && ov.getClientVelocity() != null) f.own.set(ov.getClientVelocity());
            f.cable.seen(at, f.own, dt);
            if (f.told > 0 && --f.told == 0)
                TitanEngine.log(
                        String.format(
                                "CABLE %s: %s; 0.2 s later %.1f %s",
                                f.name,
                                f.asked,
                                f.cable.real.length(),
                                TitanEngine.formatVector(f.cable.real)));
            f.wishAge++;
            if (!blades) {
                f.slash = f.test = 0;
            }
            holds(f, es);
            strokes(f, es, at);
            if (f.rest > 0) f.rest--;
            MovementStatesComponent mc =
                    es.getComponent(ref, MovementStatesComponent.getComponentType());
            MovementStates ms = mc == null ? null : mc.getMovementStates();
            f.stands = ms != null && ms.onGround;
            f.ground =
                    ms != null && (ms.onGround || ms.inFluid || ms.climbing || ms.mounting)
                            ? f.ground + 1
                            : 0;
            if (f.shot == null && f.soft && f.ground > 8) f.soft = false;
            f.air = ms != null && !ms.onGround ? f.air + 1 : 0;
            f.busy =
                    ms == null
                            ? "unknown"
                            : ms.climbing
                                    ? "climbs"
                                    : ms.mantling
                                            ? "pulls itself up"
                                            : ms.inFluid || ms.swimming || ms.swimJumping
                                                    ? "swims"
                                                    : ms.mounting || ms.passenger
                                                            ? "rides"
                                                            : ms.flying
                                                                    ? "flies in creative"
                                                                    : ms.sitting || ms.sleeping
                                                                            ? "rests"
                                                                            : es.getArchetype(ref)
                                                                                            .contains(
                                                                                                    DeathComponent
                                                                                                            .getComponentType())
                                                                                    ? "dead"
                                                                                    : null;
            boolean jumps = ms != null && ms.jumping;
            if (jumps
                    && !f.jumps
                    && gear
                    && f.air >= Math.max(1, Math.round(30 * GrappleCablePhysics.g("boostAir"))))
                space(f, es, "jump state", GrappleCablePhysics.g("boostKey") == 2);
            f.jumps = jumps;
            if (f.dash > 0 && --f.dash == 0)
                AnimationUtils.stopAnimation(ref, AnimationSlot.Action, true, es);

            boolean dead = es.getArchetype(ref).contains(DeathComponent.getComponentType());
            if (gear && !f.hadGear && !blades && !dead)
                remindBlades(pr, f, es, ref, at, false, 30 * 5);
            f.hadGear = gear;
            boolean press = blades && !dead && pressed(es, ref);
            if (press && !f.press && !gear && TitanEngine.ticks - f.hinted > 30 * 60) {
                f.hinted = TitanEngine.ticks;
                com.hypixel.hytale.server.core.util.NotificationUtil.sendNotification(
                        pr.getPacketHandler(),
                        com.hypixel.hytale.server.core.Message.translation("titans.gear.needsRig"));
            }
            f.press = press;
            if (dead) f.key = false;
            if (gear && !blades && !dead && f.key && !f.keyWas)
                remindBlades(pr, f, es, ref, at, true, 30 * 5);
            f.keyWas = f.key;
            if (gear && ms != null && ms.extraJumpsUsed > f.hops)
                TitanEngine.log(
                        "CABLE "
                                + f.name
                                + ": the boots still made their own jump, the player's game did not"
                                + " take the change");
            f.hops = ms == null ? 0 : ms.extraJumpsUsed;
            boolean down = gear && blades && !dead && (press || f.key);
            if (f.shot != null && dead) release(f, null, "died");
            if (f.shot != null && !gear) release(f, es, "the rig is off");
            if (f.shot != null && !blades && !f.shot.byCommand)
                release(f, es, "no Titan blades in hand");
            if (down && !f.down) fire(f, es, eye(at), look(es, ref), false);
            f.held = down && !f.down ? 0 : f.held + 1;
            if (!down && f.down && !dead && gear && f.held < 12 && ++f.gone <= 6) down = true;
            else if (down) {
                if (f.gone > 0)
                    TitanEngine.log(
                            String.format(
                                    "CABLE %s: button flickered for %d tick(s) just after the"
                                            + " press, not counted as letting go",
                                    f.name, f.gone));
                f.gone = 0;
            } else f.gone = 0;
            if (!down && f.down && f.shot != null && !f.shot.byCommand) release(f, es, "let go");
            f.down = down;
            if (f.shot != null) {
                if (f.shot.maxTicks > 0 && f.shot.ticks >= f.shot.maxTicks)
                    release(f, es, "timed slingshot");
                else fly(f, pr, es, at, dt);
            }
            flightPose(f, es, gear, dead, dt);
            FlightReplay.sample(
                    pr,
                    es,
                    ref,
                    f.flightClip,
                    f.shot != null && f.shot.fast ? f.shot.anchor : null);
            PilotSensor.update(
                    w,
                    es,
                    pr,
                    ref,
                    f.cable.real,
                    f.stands,
                    f.shot != null && f.shot.fast,
                    f.shot != null ? f.cable.dist : 0,
                    f.rest <= 0,
                    f.flightClip);
            if (f.camDur > 0) stepCam(f, pr, dt);
            else {
                boolean rigReady = gear && blades && !dead;
                boolean flying = rigReady && (f.shot != null || f.soft || f.dash > 0);
                boolean moving = !f.stands || Math.hypot(f.own.x, f.own.z) > 1.2;
                updateShiftLock(es, ref, pr, rigReady, flying, moving);
            }
            if (f.shot == null
                    && f.flightClip == null
                    && f.camDur <= 0
                    && !f.soft
                    && !blades
                    && !gear
                    && f.rest == 0) flyers.remove(pr.getUuid());
        }
    }

    private static void fly(Flyer f, PlayerRef pr, Store<EntityStore> es, Vector3d at, double dt) {
        Shot s = f.shot;
        s.ticks++;
        s.time += dt;
        if (s.part != null) {
            TitanPart p = s.part;
            if (p.grid == null || p.state == State.SETTLED) {
                release(f, es, p.name + " is gone");
                return;
            }
            if (!TitanEngine.isSolid(p.blockAt(s.cell.x, s.cell.y, s.cell.z))) {
                release(f, es, "its block on " + p.name + " is gone");
                return;
            }
            Vector3d now = p.rot.transform(new Vector3d(s.local).sub(p.pivot)).add(p.pos);
            s.moves.lerp(new Vector3d(now).sub(s.anchor).div(dt), 0.4);
            if (s.moves.length() > 40) s.moves.normalize(40);
            s.anchor.set(now);
        } else {
            int id = TitanEngine.worldBlock(f.w, s.cell.x, s.cell.y, s.cell.z);
            if (id != Integer.MIN_VALUE && !TitanEngine.isSolid(id)) {
                release(f, es, "its block is gone");
                return;
            }
        }
        Vector3d mid = new Vector3d(at).add(0, 1, 0), to = new Vector3d(s.anchor).sub(mid);
        double far = to.length();
        f.over = far > GrappleCablePhysics.g("range") * 1.3 ? f.over + 1 : 0;
        if (f.over > 30 * GrappleCablePhysics.g("tears")
                || far > GrappleCablePhysics.g("range") * 2) {
            sound(es, "SFX_Tool_Hookshot_Break", mid);
            release(f, es, String.format("torn at %.0f blocks", far));
            return;
        }
        if (!s.fast) {
            s.flown += GrappleCablePhysics.g("hookSpeed") * dt;
            if (s.flown >= s.far) {
                s.fast = true;
                f.cable.begin(mid, s.anchor);
                wipe(f, es);
                f.soft = true;
                sound(es, "SFX_Tool_Hookshot_Attach", s.anchor);
                if (f.pose == null
                        && f.clip <= 0
                        && f.slash <= 0
                        && f.flightLock <= 0
                        && !charges(es, f.ref)) playFlight(f, es, "RigHookLaunch", 10);
                try {
                    ParticleUtil.spawnParticleEffect("Titan_Hook_Hit", new Vector3d(s.anchor), es);
                } catch (RuntimeException e) {
                    TitanEngine.log("CABLE: no sparks (" + e + ")");
                }
            }
        }
        place(s, es, to);
        if (!s.fast) return;

        double hide = GrappleCablePhysics.g("hidden");
        if (hide > 0 && s.ticks % 5 == 0) {
            s.hidden =
                    far > 4 && hides(f.w, mid, new Vector3d(to).div(far), far - 1.8)
                            ? s.hidden + 5 * dt
                            : 0;
            if (s.hidden >= hide) {
                release(f, es, "something is in between");
                return;
            }
        }
        double ping = ping(pr);
        if (f.wishHold > 0) {
            f.wishHold--;
            f.wishAge = 0;
        }
        Vector3d keys = f.wishAge < 6 ? f.wish : null;
        if (s.ticks % 3 == 0) {
            double g =
                    TitanEngine.groundTop(
                            f.w,
                            (int) Math.floor(at.x),
                            (int) Math.floor(at.z),
                            (int) Math.floor(at.y + 1),
                            (int) Math.floor(at.y - 12));
            s.clear = Double.isNaN(g) ? 99 : at.y - g;
            s.ahead = far < 1 ? 0 : free(f.w, mid, new Vector3d(to).div(far), Math.min(far, 8));
        }
        f.cable.pull(
                dt,
                mid,
                s.anchor,
                s.moves,
                look(es, f.ref),
                keys,
                f.stands ? 0 : Math.max(0.1, s.clear),
                s.ahead,
                0.05 + ping);
        if (f.cable.guarded) {
            if (s.guards++ % 15 == 0)
                TitanEngine.log(
                        String.format(
                                "CABLE %s: much too fast, %.1f blocks/s where %.1f are wanted: push"
                                        + " cut (own speed reported %s)",
                                f.name,
                                f.cable.real.length(),
                                f.cable.v.length(),
                                TitanEngine.formatVector(f.own)));
            wipe(f, es);
        }
        s.fastest = Math.max(s.fastest, f.cable.real.length());
        s.way += f.cable.real.length() * dt;
        if (GrappleCablePhysics.g("stuck") > 0
                && f.cable.blocked >= GrappleCablePhysics.g("stuck")) {
            release(f, es, "held up by a wall");
            return;
        }
        if (!f.cable.hangs
                && s.ticks % Math.max(1, (int) Math.round(GrappleCablePhysics.g("every"))) == 0) {
            now(f, es, f.cable.send(dt));
            s.pushes++;
        }
        if (s.ticks % 15 == 0)
            TitanEngine.log(
                    String.format(
                            "CABLE %s: %.1f blocks to %s, cable %.1f%s, wants %.1f blocks/s %s, has"
                                + " %.1f %s, own speed reported %s, %.1f over the ground%s, ping"
                                + " %.0f ms, keys %s",
                            f.name,
                            far,
                            s.part == null ? TitanEngine.formatVector(s.anchor) : s.part.name,
                            f.cable.length,
                            f.cable.taut ? " tight" : f.cable.hangs ? " hangs" : " loose",
                            f.cable.v.length(),
                            TitanEngine.formatVector(f.cable.v),
                            f.cable.real.length(),
                            TitanEngine.formatVector(f.cable.real),
                            TitanEngine.formatVector(f.own),
                            s.clear,
                            f.cable.blocked > 0.2 ? ", held up" : "",
                            ping * 1000,
                            keys == null ? "not reported" : TitanEngine.formatVector(keys)));
    }

    private static double free(World w, Vector3d from, Vector3d dir, double far) {
        int[] hit = new int[3];
        double d =
                GrappleCablePhysics.ray(
                        from,
                        dir,
                        far,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                        hit);
        if (d >= 0) far = d;
        for (TitanPart p : grids(w))
            if ((d =
                            GrappleCablePhysics.ray(
                                    local(p, from),
                                    turned(p, dir),
                                    far,
                                    (x, y, z) -> TitanEngine.isSolid(p.blockAt(x, y, z)),
                                    hit))
                    >= 0) far = d;
        return far;
    }

    private static boolean hides(World w, Vector3d from, Vector3d dir, double far) {
        int[] hit = new int[3];
        if (GrappleCablePhysics.ray(
                        from,
                        dir,
                        far,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                        hit)
                >= 0) return true;
        for (TitanPart p : grids(w))
            if (GrappleCablePhysics.ray(
                            local(p, from),
                            turned(p, dir),
                            far,
                            (x, y, z) -> TitanEngine.isSolid(p.blockAt(x, y, z)),
                            hit)
                    >= 0) return true;
        return false;
    }

    private static void now(Flyer f, Store<EntityStore> es, Vector3d v) {
        if (GrappleCablePhysics.g("plain") > 0) {
            own(f, es, v);
            return;
        }
        own(f, es, new Vector3d());
        push(f, es, v, 0.995);
    }

    private static void letFly(Flyer f, Store<EntityStore> es) {
        Vector3d v = f.cable.v;
        own(f, es, new Vector3d(0, v.y, 0));
        push(f, es, new Vector3d(v.x, 0, v.z), GrappleCablePhysics.g("keep"));
    }

    private static void wipe(Flyer f, Store<EntityStore> es) {
        push(f, es, new Vector3d(), 0.5);
    }

    private static void own(Flyer f, Store<EntityStore> es, Vector3d v) {
        Velocity q =
                f.ref == null || !f.ref.isValid()
                        ? null
                        : es.getComponent(f.ref, Velocity.getComponentType());
        if (q != null) q.addInstruction(new Vector3d(v), null, ChangeVelocityType.Set);
    }

    private static void push(Flyer f, Store<EntityStore> es, Vector3d v, double air) {
        if (f.ref == null || !f.ref.isValid()) return;
        Velocity q = es.getComponent(f.ref, Velocity.getComponentType());
        if (q == null) return;
        VelocityConfig c = new VelocityConfig();
        c.setAirResistance((float) air);
        c.setAirResistanceMax((float) air);
        c.setGroundResistance(0.9f);
        c.setGroundResistanceMax(0.82f);
        c.setThreshold(5);
        c.setStyle(VelocityThresholdStyle.Linear);
        q.addInstruction(new Vector3d(v), c, ChangeVelocityType.Set);
    }

    private static boolean gear(Store<EntityStore> es, Ref<EntityStore> ref) {
        var pl =
                es.getComponent(
                        ref,
                        com.hypixel.hytale.server.core.entity.entities.Player.getComponentType());
        if (pl == null
                || pl.getInventory() == null
                || pl.getInventory().getArmor() == null
                || pl.getInventory().getArmor().getCapacity() < 2) return false;
        ItemStack worn = pl.getInventory().getArmor().getItemStack((short) 1);
        return worn != null
                && !ItemStack.isEmpty(worn)
                && worn.getItemId().equals(RIG)
                && !worn.isBroken();
    }

    public static boolean blades(Store<EntityStore> es, Ref<EntityStore> ref) {
        var pl =
                es.getComponent(
                        ref,
                        com.hypixel.hytale.server.core.entity.entities.Player.getComponentType());
        if (pl == null || pl.getInventory() == null) return false;
        ItemStack held =
                pl.getInventory()
                        .getHotbar()
                        .getItemStack((short) pl.getInventory().getActiveHotbarSlot());
        return held != null && !ItemStack.isEmpty(held) && held.getItemId().startsWith(BLADES);
    }

    private static boolean hasBlades(Store<EntityStore> es, Ref<EntityStore> ref) {
        var pl =
                es.getComponent(
                        ref,
                        com.hypixel.hytale.server.core.entity.entities.Player.getComponentType());
        if (pl == null || pl.getInventory() == null) return false;
        var all = pl.getInventory().getCombinedBackpackStorageHotbar();
        if (all == null) return false;
        for (short i = 0, n = all.getCapacity(); i < n; i++) {
            ItemStack st = all.getItemStack(i);
            if (st != null && !ItemStack.isEmpty(st) && st.getItemId().startsWith(BLADES))
                return true;
        }
        return false;
    }

    private static void remindBlades(
            PlayerRef pr,
            Flyer f,
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            Vector3d at,
            boolean failSound,
            int cooldownTicks) {
        if (failSound) sound(es, "SFX_Tool_Hookshot_Break", eye(at));
        if (TitanEngine.ticks - f.bladeHinted <= cooldownTicks) return;
        f.bladeHinted = TitanEngine.ticks;
        String key =
                hasBlades(es, ref) ? "titans.gear.needsBladesHold" : "titans.gear.needsBladesCraft";
        com.hypixel.hytale.server.core.util.NotificationUtil.sendNotification(
                pr.getPacketHandler(), com.hypixel.hytale.server.core.Message.translation(key));
    }

    private static boolean pressed(Store<EntityStore> es, Ref<EntityStore> ref) {
        DamageDataComponent d = es.getComponent(ref, DamageDataComponent.getComponentType());
        if (d == null || d.getCurrentWielding() == null) return false;
        InteractionManager m =
                es.getComponent(ref, InteractionModule.get().getInteractionManagerComponent());
        if (m == null) return false;
        for (InteractionChain c : m.getChains().values()) {
            RootInteraction r = c.getInitialRootInteraction();
            if (r != null
                    && HOOK.equals(r.getId())
                    && c.getServerState() == InteractionState.NotFinished) return true;
        }
        return false;
    }

    private static Vector3d eye(Vector3d feet) {
        return new Vector3d(feet).add(0, 1.6, 0);
    }

    public static Vector3d look(Store<EntityStore> es, Ref<EntityStore> ref) {
        HeadRotation h = es.getComponent(ref, HeadRotation.getComponentType());
        Vector3d d = h == null ? new Vector3d(0, 0, -1) : new Vector3d(h.getDirection());
        return d.lengthSquared() < 1e-9 ? d.set(0, 0, -1) : d.normalize();
    }

    private static double ping(PlayerRef p) {
        try {
            double t =
                    p.getPacketHandler()
                            .getPingInfo(PongType.Tick)
                            .getPingMetricSet()
                            .getAverage(PacketHandler.PingInfo.ONE_SECOND_INDEX);
            return KinematicRig.clamp(
                    PacketHandler.PingInfo.TIME_UNIT.toNanos(Math.round(t)) / 1e9, 0, 0.3);
        } catch (RuntimeException e) {
            return 0.05;
        }
    }

    public static List<TitanPart> grids(World w) {
        List<TitanPart> l = new ArrayList<>();
        if (TitanEngine.world == w)
            for (TitanPart p : TitanEngine.parts)
                if (p.grid != null
                        && p.entity != null
                        && p.state != State.SETTLED
                        && p.state != State.SPAWNING
                        && p.lid == null) l.add(p);
        return l;
    }

    public static Vector3d turned(TitanPart p, Vector3d dir) {
        return new Quaterniond(p.rot).conjugate().transform(new Vector3d(dir));
    }

    public static Vector3d local(TitanPart p, Vector3d at) {
        return turned(p, new Vector3d(at).sub(p.pos)).add(p.pivot);
    }

    private static void show(Flyer f, Shot s, Vector3d dir) {
        Store<EntityStore> es = f.w.getEntityStore().getStore();
        ModelAsset m = ModelAsset.getAssetMap().getAsset("Debug_Chain_Hook");
        int chain =
                Beam.getAssetMap().getIndex(GrappleCablePhysics.g("rope") > 0 ? "Rope" : "Chain");
        for (int i = 0; i < 2 && !s.over && f.ref.isValid(); i++)
            try {
                Holder<EntityStore> h = EntityStore.REGISTRY.newHolder();
                h.addComponent(
                        NetworkId.getComponentType(),
                        new NetworkId(es.getExternalData().takeNextNetworkId()));
                h.addComponent(
                        TransformComponent.getComponentType(),
                        new TransformComponent(spot(s, i, dir), facing(dir)));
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
                                        new org.joml.Vector3f(),
                                        f.ref,
                                        "Belly",
                                        new org.joml.Vector3f(
                                                (float)
                                                        ((i == 0 ? 1 : -1)
                                                                * GrappleCablePhysics.g("hipOut")),
                                                (float) (GrappleCablePhysics.g("hipUp") - 0.859),
                                                (float) GrappleCablePhysics.g("hipFront")))));
                h.ensureComponent(UUIDComponent.getComponentType());
                h.ensureComponent(EntityStore.REGISTRY.getNonSerializedComponentType());
                s.hooks[i] = es.addEntity(h, AddReason.SPAWN);
            } catch (RuntimeException e) {
                TitanEngine.log("CABLE " + f.name + ": the hook could not be shown: " + e);
            }
    }

    @SuppressWarnings("unchecked")
    private static void place(Shot s, Store<EntityStore> es, Vector3d dir) {
        for (int i = 0; i < 2; i++) {
            Ref<EntityStore> h = (Ref<EntityStore>) s.hooks[i];
            TransformComponent t =
                    h == null || !h.isValid()
                            ? null
                            : es.getComponent(h, TransformComponent.getComponentType());
            if (t == null) continue;
            t.setPosition(spot(s, i, dir));
            if (!s.fast) t.setRotation(facing(dir));
        }
    }

    private static Vector3d spot(Shot s, int i, Vector3d dir) {
        Vector3d to = new Vector3d(s.anchor).sub(s.from), side = new Vector3d(-dir.z, 0, dir.x);
        if (side.lengthSquared() < 1e-6) side.set(1, 0, 0);
        side.normalize(i == 0 ? -GrappleCablePhysics.g("side") : GrappleCablePhysics.g("side"));
        return new Vector3d(s.from)
                .fma(s.fast || s.far < 1e-6 ? 1 : Math.min(1, s.flown / s.far), to)
                .add(side);
    }

    private static Rotation3f facing(Vector3d d) {
        return new Rotation3f(
                (float) Math.atan2(d.y, Math.hypot(d.x, d.z)), (float) Math.atan2(-d.x, -d.z), 0f);
    }

    @SuppressWarnings("unchecked")
    private static void remove(@Nullable Ref<?> hook) {
        Ref<EntityStore> h = (Ref<EntityStore>) hook;
        if (h != null && h.isValid()) h.getStore().removeEntity(h, RemoveReason.REMOVE);
    }

    private static void sound(Store<EntityStore> es, String name, Vector3d at) {
        int i = SoundEvent.getAssetMap().getIndexOrDefault(name, -1);
        if (i >= 0) SoundUtil.playSoundEvent3d(i, SoundCategory.SFX, at.x, at.y, at.z, es);
        else TitanEngine.log("CABLE: no sound " + name);
    }

    private static void sendShiftLock(
            Store<EntityStore> es, Ref<EntityStore> ref, PlayerRef pr, ShiftLock sl) {
        var im =
                es.getComponent(
                        ref,
                        com.hypixel.hytale.server.core.modules.interaction.InteractionModule.get()
                                .getInteractionManagerComponent());
        var root =
                com.hypixel.hytale.server.core.modules.interaction.interaction.config
                        .RootInteraction.getAssetMap()
                        .getAsset("Root_Titan_Rig_ThirdPerson_Cam");
        if (im == null || root == null) {
            TitanEngine.log(
                    "SHIFT_LOCK "
                            + pr.getUsername()
                            + ": SKIP (im="
                            + (im != null)
                            + ", root="
                            + (root != null)
                            + ")");
            return;
        }
        if (sl.chain != null) {
            try {
                im.cancelChains(sl.chain);
            } catch (RuntimeException ignored) {
            }
            sl.chain = null;
        }
        var type = com.hypixel.hytale.protocol.InteractionType.EntityStatEffect;
        var ctx =
                com.hypixel.hytale.server.core.entity.InteractionContext.forInteraction(
                        im, ref, type, es);
        var chain = im.initChain(type, ctx, root, false);
        im.queueExecuteChain(chain);
        sl.chain = chain;
        sl.applied = true;
        sl.activeTicks = 0;
        TitanEngine.log("SHIFT_LOCK_3P " + pr.getUsername() + ": ON");
    }

    private static void clearShiftLock(
            Store<EntityStore> es, Ref<EntityStore> ref, PlayerRef pr, ShiftLock sl) {
        if (sl.chain != null) {
            var im =
                    es.getComponent(
                            ref,
                            com.hypixel.hytale.server.core.modules.interaction.InteractionModule
                                    .get()
                                    .getInteractionManagerComponent());
            if (im != null) {
                try {
                    im.cancelChains(sl.chain);
                } catch (RuntimeException ignored) {
                }
            }
            sl.chain = null;
        }
        sl.applied = false;
        sl.activeTicks = 0;
        TitanEngine.log("SHIFT_LOCK_3P " + pr.getUsername() + ": OFF");
    }

    private static void updateShiftLock(
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            PlayerRef pr,
            boolean rigReady,
            boolean flying,
            boolean moving) {
        ShiftLock sl = shiftLocks.computeIfAbsent(pr.getUuid(), k -> new ShiftLock());
        if (!rigReady) {
            sl.landTicks = 0;
            if (sl.applied) clearShiftLock(es, ref, pr, sl);
            return;
        }
        if (flying) {
            sl.landTicks = 0;
            if (!sl.applied || ++sl.activeTicks >= 3300) sendShiftLock(es, ref, pr, sl);
        } else if (sl.applied) {
            if (moving) {
                sl.landTicks = 0;
                if (++sl.activeTicks >= 3300) sendShiftLock(es, ref, pr, sl);
            } else if (++sl.landTicks >= 12) {
                clearShiftLock(es, ref, pr, sl);
            }
        }
    }

    private static void sendCam(
            PlayerRef pr, float dist, float yawOff, float pitchOff, float fov, float lerp) {
        var s = new com.hypixel.hytale.protocol.ServerCameraSettings();
        s.positionLerpSpeed = lerp;
        s.rotationLerpSpeed = lerp;
        s.distance = dist;
        s.isFirstPerson = false;
        s.eyeOffset = true;
        s.positionDistanceOffsetType =
                com.hypixel.hytale.protocol.PositionDistanceOffsetType.DistanceOffsetRaycast;
        s.rotationType = com.hypixel.hytale.protocol.RotationType.AttachedToPlusOffset;
        s.rotationOffset =
                new com.hypixel.hytale.protocol.Direction(
                        (float) Math.toRadians(yawOff), (float) Math.toRadians(pitchOff), 0f);
        if (fov > 0f) s.baseFov = fov;
        pr.getPacketHandler()
                .writeNoCache(
                        new com.hypixel.hytale.protocol.packets.camera.SetServerCamera(
                                com.hypixel.hytale.protocol.ClientCameraView.Custom, true, s));
    }

    private static void stepCam(Flyer f, PlayerRef pr, double dt) {
        f.camT = Math.min(f.camDur, f.camT + dt);
        double u = f.camDur <= 0 ? 1.0 : f.camT / f.camDur;
        float e = (float) (0.5 - 0.5 * Math.cos(Math.PI * u));
        f.camD = f.camD0 + (f.camD1 - f.camD0) * e;
        f.camY = f.camY0 + (f.camY1 - f.camY0) * e;
        f.camP = f.camP0 + (f.camP1 - f.camP0) * e;
        f.camF = f.camF0 + (f.camF1 - f.camF0) * e;
        sendCam(pr, f.camD, f.camY, f.camP, f.camF, 0.25f);
        if (f.camT >= f.camDur) f.camDur = 0;
    }

    public static void command(
            String[] a,
            PlayerRef pr,
            Store<EntityStore> es,
            Ref<EntityStore> ref,
            Consumer<String> reply) {
        String what = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (what.equals("reload")) {
            String s = reload();
            TitanEngine.log("CABLE numbers: " + s);
            reply.accept(s);
            return;
        }
        if (what.equals("set") && a.length == 3) {
            String s;
            try {
                s = change(a[1], Double.parseDouble(a[2]));
            } catch (NumberFormatException e) {
                s = a[2] + " is not a number";
            }
            TitanEngine.log("CABLE numbers: " + s);
            reply.accept(s);
            return;
        }
        Flyer f = flyers.get(pr.getUuid());
        if (what.equals("info")) {
            reply.accept(
                    (f == null
                                    ? "no Grapple Rig and no Titan blades"
                                    : f.shot == null
                                            ? "cables in; falling "
                                                    + (f.soft ? "does not hurt yet" : "hurts")
                                            : String.format(
                                                    "%.1f blocks from the anchor, %.1f blocks/s",
                                                    f.cable.dist, f.cable.real.length()))
                            + "; "
                            + GrappleCablePhysics.set);
            return;
        }
        if (what.equals("steer") && a.length == 3) {
            if (f == null) {
                reply.accept("no Grapple Rig");
                return;
            }
            try {
                double wx = Double.parseDouble(a[1]), wz = Double.parseDouble(a[2]);
                Vector3d v = new Vector3d(wx, 0, wz);
                if (v.length() > 1) v.normalize();
                f.wish = v;
                f.wishAge = 0;
                f.wishHold = 90;
                reply.accept(String.format("steer (%.2f, %.2f)", v.x, v.z));
            } catch (NumberFormatException e) {
                reply.accept("/titan hook steer <x> <z>");
            }
            return;
        }
        if (what.equals("cam")) {
            var pl =
                    es.getComponent(
                            ref,
                            com.hypixel.hytale.server.core.entity.entities.Player
                                    .getComponentType());
            if (a.length >= 2 && a[1].equalsIgnoreCase("off")) {
                if (f != null) f.camDur = 0;
                pr.getPacketHandler()
                        .writeNoCache(
                                new com.hypixel.hytale.protocol.packets.camera.SetServerCamera(
                                        com.hypixel.hytale.protocol.ClientCameraView.Custom,
                                        false,
                                        null));
                if (pl != null && pl.getHudManager() != null)
                    pl.getHudManager().resetVisibleHudComponents(pr);
                reply.accept("camera reset");
                return;
            }
            if (a.length >= 3 && a[1].equalsIgnoreCase("glide")) {
                if (f == null) {
                    f = new Flyer();
                    f.ref = ref;
                    f.w = es.getExternalData().getWorld();
                    flyers.put(pr.getUuid(), f);
                }
                double dur = 3.0;
                float d1 = f.camD, y1 = f.camY, p1 = f.camP, f1 = f.camF;
                try {
                    dur = Math.max(0.1, Double.parseDouble(a[2]));
                } catch (NumberFormatException ignored) {
                }
                if (a.length >= 4)
                    try {
                        d1 = Float.parseFloat(a[3]);
                    } catch (NumberFormatException ignored) {
                    }
                if (a.length >= 5)
                    try {
                        y1 = Float.parseFloat(a[4]);
                    } catch (NumberFormatException ignored) {
                    }
                if (a.length >= 6)
                    try {
                        p1 = Float.parseFloat(a[5]);
                    } catch (NumberFormatException ignored) {
                    }
                if (a.length >= 7)
                    try {
                        f1 = Float.parseFloat(a[6]);
                    } catch (NumberFormatException ignored) {
                    }
                f.camD0 = f.camD;
                f.camY0 = f.camY;
                f.camP0 = f.camP;
                f.camF0 = f.camF;
                f.camD1 = d1;
                f.camY1 = y1;
                f.camP1 = p1;
                f.camF1 = f1;
                f.camT = 0;
                f.camDur = dur;
                if (pl != null && pl.getHudManager() != null)
                    pl.getHudManager().setVisibleHudComponents(pr, java.util.Set.of());
                return;
            }
            float dist = 4.4f, yawOff = 0f, pitchOff = 0f, fov = 70f;
            if (a.length >= 2)
                try {
                    dist = Float.parseFloat(a[1]);
                } catch (NumberFormatException ignored) {
                }
            if (a.length >= 3)
                try {
                    yawOff = Float.parseFloat(a[2]);
                } catch (NumberFormatException ignored) {
                }
            if (a.length >= 4)
                try {
                    pitchOff = Float.parseFloat(a[3]);
                } catch (NumberFormatException ignored) {
                }
            if (a.length >= 5)
                try {
                    fov = Float.parseFloat(a[4]);
                } catch (NumberFormatException ignored) {
                }
            if (f != null) {
                f.camDur = 0;
                f.camD = dist;
                f.camY = yawOff;
                f.camP = pitchOff;
                f.camF = fov;
            }
            sendCam(pr, dist, yawOff, pitchOff, fov, 0.22f);
            if (pl != null && pl.getHudManager() != null)
                pl.getHudManager().setVisibleHudComponents(pr, java.util.Set.of());
            return;
        }
        if (what.equals("release")) {
            if (f == null || f.shot == null) {
                reply.accept("no cables out");
                return;
            }
            release(f, es, "command");
            reply.accept("cables off");
            return;
        }
        boolean burst = what.equals("burst");
        Vector3d to = null;
        double holdSec = 0;
        if (a.length == 3 || a.length == 4)
            try {
                to =
                        new Vector3d(
                                Double.parseDouble(a[0]),
                                Double.parseDouble(a[1]),
                                Double.parseDouble(a[2]));
                if (a.length == 4) holdSec = Double.parseDouble(a[3]);
            } catch (NumberFormatException e) {
                to = null;
            }
        if (!burst && to == null) {
            reply.accept(
                    "/titan hook <x> <y> <z> [holdSec] | release | burst [dx dy dz] | info | reload"
                            + " | set <name> <value>");
            return;
        }
        if (f == null || !gear(es, ref)) {
            reply.accept("wear a Grapple Rig first (Titan_Grapple_Rig, chest slot)");
            return;
        }
        if (burst) {
            Vector3d bdir = look(es, ref);
            if (a.length == 4)
                try {
                    Vector3d custom =
                            new Vector3d(
                                    Double.parseDouble(a[1]),
                                    Double.parseDouble(a[2]),
                                    Double.parseDouble(a[3]));
                    if (custom.lengthSquared() > 1e-4) bdir = custom.normalize();
                } catch (NumberFormatException ignored) {
                }
            burst(f, es, bdir, true);
            reply.accept("burst");
            return;
        }
        Vector3d eye = eye(new Vector3d(pr.getTransform().getPosition())),
                dir = new Vector3d(to).sub(eye);
        if (dir.length() < 0.5) {
            reply.accept("that is right here");
            return;
        }
        fire(f, es, eye, dir.normalize(), true);
        if (f.shot != null && holdSec > 0)
            f.shot.maxTicks = Math.max(1, (int) Math.round(holdSec * 30.0));
        reply.accept(
                f.shot == null
                        ? "nothing to hook that way within "
                                + GrappleCablePhysics.g("range")
                                + " blocks"
                        : String.format(
                                "hooks out, %.1f blocks, to %s",
                                f.shot.far, f.shot.part == null ? "the world" : f.shot.part.name));
    }

    public static final class Tick extends TickingSystem<EntityStore> {
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return Set.of(new SystemDependency<>(Order.AFTER, TitanEngine.Tick.class));
        }

        @Override
        public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
            World w = store.getExternalData().getWorld();
            if (FlightReplay.active(w))
                SafeExecutor.run("replay tick", () -> FlightReplay.tick(w, store));
            if (needed(w, store))
                SafeExecutor.run(
                        "gear tick",
                        () ->
                                GrappleRigController.tick(
                                        w, store, dt > 0 ? Math.min(dt, 0.1) : 1 / 30.0));
        }

        private static boolean needed(World w, Store<EntityStore> es) {
            for (Flyer f : flyers.values()) if (f.w == w) return true;
            for (PlayerRef p : w.getPlayerRefs()) {
                Ref<EntityStore> ref = p.getReference();
                if (p.getTransform() == null
                        || ref == null
                        || !ref.isValid()
                        || ref.getStore() != es) continue;
                ShiftLock sl = shiftLocks.get(p.getUuid());
                if (flyers.containsKey(p.getUuid())
                        || looks.containsKey(p.getUuid())
                        || (sl != null && sl.applied)
                        || grounded.getOrDefault(p.getPacketHandler(), false)
                        || blades(es, ref)
                        || gear(es, ref)) return true;
            }
            return false;
        }
    }

    public static final class Keys extends EntityTickingSystem<EntityStore> {
        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return Set.of(
                    new SystemDependency<>(Order.BEFORE, PlayerSystems.ProcessPlayerInput.class));
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Query.and(PlayerRef.getComponentType(), PlayerInput.getComponentType());
        }

        @Override
        public void tick(
                float dt,
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer) {
            if (flyers.isEmpty()) return;
            PlayerRef p = chunk.getComponent(index, PlayerRef.getComponentType());
            PlayerInput in = chunk.getComponent(index, PlayerInput.getComponentType());
            Flyer f = p == null ? null : flyers.get(p.getUuid());
            if (f == null || in == null) return;
            SafeExecutor.run(
                    "keys",
                    () -> {
                        for (PlayerInput.InputUpdate u : in.getMovementUpdateQueue())
                            if (u instanceof PlayerInput.WishMovement m) {
                                Vector3d v = new Vector3d(m.getX(), 0, m.getZ());
                                if (v.length() > 1) v.normalize();
                                f.wish = v;
                                f.wishAge = 0;
                            }
                    });
        }
    }

    public static final class Soft extends DamageEventSystem {
        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            return DamageModule.get().getFilterDamageGroup();
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Archetype.empty();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull Damage d) {
            if (d.isCancelled() || d.getCause() != DamageCause.FALL) return;
            SafeExecutor.run("Soft", () -> handled(index, chunk, store, buffer, d));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull Damage d) {
            if (d.isCancelled() || d.getCause() != DamageCause.FALL) return;
            PlayerRef p = chunk.getComponent(index, PlayerRef.getComponentType());
            if (p != null && TitanCombatController.softly(p.getUuid())) {
                d.setCancelled(true);
                TitanEngine.log(
                        String.format(
                                "ATTACK: %s was only shown what it does, no falling damage (%.1f)",
                                p.getUsername(), d.getAmount()));
                return;
            }
            Flyer f = p == null ? null : flyers.get(p.getUuid());
            if (f == null || !f.soft) {
                double most = p == null ? 1e9 : TitanCombatController.mostFall(p.getUuid());
                if (most > 1e6) return;
                com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap stats =
                        chunk.getComponent(
                                index,
                                com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap
                                        .getComponentType());
                var health =
                        stats == null
                                ? null
                                : stats.get(
                                        com.hypixel.hytale.server.core.modules.entitystats.asset
                                                .DefaultEntityStatTypes.getHealth());
                float cap = (float) (most * (health == null ? 100 : health.getMax())),
                        full = d.getAmount();
                if (full > cap) d.setAmount(cap);
                TitanEngine.log(
                        String.format(
                                "ATTACK: %s fell after being dropped, damage %.1f of %.1f",
                                p.getUsername(), d.getAmount(), full));
                return;
            }
            d.setCancelled(true);
            TitanEngine.log(
                    String.format("CABLE %s: no falling damage (%.1f)", f.name, d.getAmount()));
        }
    }

    public static final class Swift extends DamageEventSystem {
        @Nullable
        @Override
        public SystemGroup<EntityStore> getGroup() {
            return DamageModule.get().getFilterDamageGroup();
        }

        @Nullable
        @Override
        public Query<EntityStore> getQuery() {
            return Archetype.empty();
        }

        @Override
        public void handle(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull Damage d) {
            if (d.isCancelled()) return;
            if (d.getSource() instanceof Damage.EntitySource e
                    && e.getRef() != null
                    && e.getRef().isValid()
                    && e.getRef().getStore() == store
                    && !TitanEngine.parts.isEmpty())
                SafeExecutor.run(
                        "fight",
                        () -> {
                            PlayerRef who =
                                    store.getComponent(e.getRef(), PlayerRef.getComponentType());
                            if (who != null && who.getTransform() != null)
                                TitanCombatController.noise(
                                        store.getExternalData().getWorld(),
                                        e.getRef(),
                                        new Vector3d(who.getTransform().getPosition()),
                                        HearingSensor.Noise.FIGHT,
                                        false);
                        });
            if (flyers.isEmpty()) return;
            SafeExecutor.run("Swift", () -> handled(index, chunk, store, buffer, d));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull Damage d) {
            if (flyers.isEmpty()
                    || d.isCancelled()
                    || !(d.getSource() instanceof Damage.EntitySource s)
                    || d.getSource() instanceof Damage.ProjectileSource) return;
            for (Flyer f : flyers.values()) {
                if (f.ref == null
                        || !f.ref.equals(s.getRef())
                        || f.ref.getStore() != store
                        || !blades(store, f.ref)) continue;
                double fast = f.cable.real.length(), by = TitanBladeGeometry.factor(fast);
                if (by <= 1) return;
                d.setAmount((float) (d.getAmount() * by));
                TitanEngine.log(
                        String.format(
                                "CUT %s hits a creature at %.1f blocks/s: x%.2f, %.1f damage",
                                f.name, fast, by, d.getAmount()));
                return;
            }
        }
    }

    private GrappleRigController() {}
}
