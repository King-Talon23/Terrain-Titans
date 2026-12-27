package com.kingtalon23.titans.command;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.arguments.system.FlagArg;
import com.hypixel.hytale.server.core.command.system.arguments.system.OptionalArg;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.behavior.VillageLife;
import com.kingtalon23.titans.body.SlopeOrientation;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.PerformanceProfiler;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.core.TitanTamingManager;
import com.kingtalon23.titans.core.TitanTestArenaBuilder;
import com.kingtalon23.titans.gear.FlightReplay;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.BlockEntityPool;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TitanLairBuilder;
import com.kingtalon23.titans.world.PlayerStructureTracker;
import com.kingtalon23.titans.world.WildTitanSpawner;

import java.util.function.Consumer;

import javax.annotation.Nonnull;

public class TitanCommand extends AbstractCommandCollection {
    public TitanCommand() {
        super("titan", "Terrain Titans");
        addSubCommand(
                new Simple("testlimb", "spawn a test titan: stone body + arm with a grass neck"));
        addSubCommand(
                new Simple(
                        "testtimber",
                        "release a marked timber beam at your position for a physics comparison"));
        addSubCommand(
                new Simple(
                        "testcrownwater",
                        "release a steeply pitched timber beam into water (crown-first entry)"));
        addSubCommand(
                new Simple(
                        "testhightimber", "release the same timber beam seventeen blocks higher"));
        addSubCommand(new Simple("teststone", "release the same beam in stone at your position"));
        addSubCommand(
                new Simple("testhighstone", "release the same stone beam seventeen blocks higher"));
        addSubCommand(
                new Simple(
                        "testbridge",
                        "build a 12-block simply-supported wooden plank bridge for load testing"));
        addSubCommand(
                new Simple(
                        "testice",
                        "build a 2-layer vs 1-layer ice sheet over water for Phase 5 ice testing"));
        addSubCommand(
                new Simple(
                        "testarcticbay",
                        "stage clean deep-water FluidSection Arctic bay for thin-ice wading"
                                + " showcase"));
        addSubCommand(
                new Simple(
                        "testarcticbayice",
                        "cap staged FluidSection Arctic bay with unbroken 1-block Rock_Ice sheet"));
        addSubCommand(
                new Simple(
                        "cleanprairie",
                        "restore spotless green prairie arena with zero item drops"));
        addSubCommand(
                new Simple(
                        "stagebridge",
                        "carve sunken rocky ravine beneath outer bridge spans at player position"));
        addSubCommand(
                new Simple(
                        "testpit",
                        "collapse the ground directly under one planted foot of the nearest"
                                + " Titan"));
        addSubCommand(
                new Simple(
                        "testwall",
                        "build a 5-thick strong stone wall beside a 1-thick weakened wall"));
        addSubCommand(
                new Simple(
                        "testtrees",
                        "build shallow-bank vs deeply-rooted trees and a scree boulder slope"));
        addSubCommand(
                new Simple(
                        "testpin",
                        "release an off-center log at tusk height and drop a stone slab onto a"
                                + " planted foot"));
        addSubCommand(
                new Simple(
                        "testblockentity",
                        "M0 spike: drop 40 tumbling 3D Jolt BlockEntity rubble shards using 0"
                                + " ChunkGrids"));
        addSubCommand(
                new Simple(
                        "testmetrics", "report recent server tick durations and the debris queue"));
        addSubCommand(new Simple("info", "every part's state, blocks and position"));
        addSubCommand(new Simple("clear", "remove every titan part"));
        addSubCommand(new Sway());
        addSubCommand(new ClassCmd());
        addSubCommand(new Hp());
        addSubCommand(new Hit());
        addSubCommand(new Swing());
        addSubCommand(new SliceCmd());
        addSubCommand(new Hold());
        addSubCommand(new Wear());
        addSubCommand(new Cut());
        addSubCommand(new Lift());
        addSubCommand(new Simple("skins", "list the biome skins"));
        addSubCommand(new GolemCmd(false));
        addSubCommand(new GolemCmd(true));
        addSubCommand(new SpawnCmd());
        addSubCommand(new WakeCmd());
        addSubCommand(new Pose());
        addSubCommand(new Kill());
        addSubCommand(new Walk());
        addSubCommand(new Do());
        addSubCommand(
                new Order("follow", "a golem walks after you and stops about 25 blocks away"));
        addSubCommand(new Order("stop", "a golem stops walking or following"));
        addSubCommand(new Shake());
        addSubCommand(new Reel());
        addSubCommand(new Costs());
        addSubCommand(new Crush());
        addSubCommand(new Living());
        addSubCommand(new Hook());
        addSubCommand(new ReplayCmd());
        addSubCommand(new WildCmd());
        addSubCommand(new LairCmd());
        addSubCommand(new Sprint());
        addSubCommand(new FightCmd());
        addSubCommand(new MindCmd());
        addSubCommand(new Attack());
        addSubCommand(new Skill());
        addSubCommand(new Heal());
        addSubCommand(new VillageCmd());
        addSubCommand(new TameCmd());
    }

    static Consumer<String> reply(CommandContext ctx) {
        return s -> ctx.sendMessage(Message.raw("[Terrain Titans] " + s));
    }

    static final class Simple extends AbstractPlayerCommand {
        private final String name;

        Simple(String name, String desc) {
            super(name, desc);
            this.name = name;
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd " + name);
                        switch (name) {
                            case "testlimb" ->
                                    TitanTestArenaBuilder.testLimb(world, store, ref, reply(ctx));
                            case "testblockentity" -> {
                                var tr =
                                        store.getComponent(
                                                ref,
                                                com.hypixel.hytale.server.core.modules.entity
                                                        .component.TransformComponent
                                                        .getComponentType());
                                org.joml.Vector3d at =
                                        tr != null
                                                ? new org.joml.Vector3d(tr.getPosition())
                                                : new org.joml.Vector3d(-760, 121, 115);
                                BlockEntityPool.spawnTestShower(world, store, at, reply(ctx));
                            }
                            case "testmetrics" -> {
                                var metric = world.getBufferedTickLengthMetricSet();
                                long[] values =
                                        java.util.Arrays.stream(metric.getAllValues())
                                                .filter(v -> v > 0)
                                                .sorted()
                                                .toArray();
                                if (values.length > 0)
                                    TitanEngine.log(
                                            "PHYSICS TIMING samples="
                                                    + values.length
                                                    + " p50ns="
                                                    + values[(values.length - 1) / 2]
                                                    + " p95ns="
                                                    + values[
                                                            (int) Math.ceil(values.length * 0.95)
                                                                    - 1]
                                                    + " maxns="
                                                    + values[values.length - 1]
                                                    + " budgetns="
                                                    + world.getTickStepNanos()
                                                    + " "
                                                    + ChunkGridBudget.format(world));
                            }
                            case "testtimber", "testhightimber", "teststone", "testhighstone" ->
                                    TitanTestArenaBuilder.testBeam(
                                            world,
                                            store,
                                            ref,
                                            name.endsWith("stone"),
                                            name.contains("high") ? 17 : 0,
                                            reply(ctx));
                            case "testcrownwater" ->
                                    TitanTestArenaBuilder.testBeam(
                                            world, store, ref, false, 5, 1.18, reply(ctx));
                            case "testbridge" ->
                                    TitanTestArenaBuilder.testBridge(world, store, ref, reply(ctx));
                            case "testice" ->
                                    TitanTestArenaBuilder.testIce(world, store, ref, reply(ctx));
                            case "testarcticbay" ->
                                    TitanTestArenaBuilder.testArcticBay(world, false, reply(ctx));
                            case "testarcticbayice" ->
                                    TitanTestArenaBuilder.testArcticBay(world, true, reply(ctx));
                            case "cleanprairie" ->
                                    TitanTestArenaBuilder.cleanPrairie(world, store, reply(ctx));
                            case "stagebridge" ->
                                    TitanTestArenaBuilder.stageBridgeRavine(
                                            world, store, ref, reply(ctx));
                            case "testpit" ->
                                    TitanTestArenaBuilder.testPit(world, store, ref, reply(ctx));
                            case "testwall" ->
                                    TitanTestArenaBuilder.testWall(world, store, ref, reply(ctx));
                            case "testtrees" ->
                                    TitanTestArenaBuilder.testTrees(world, store, ref, reply(ctx));
                            case "testpin" ->
                                    TitanTestArenaBuilder.testPin(world, store, ref, reply(ctx));
                            case "info" -> {
                                TitanEngine.info(reply(ctx));
                                CaveLife.list(world, reply(ctx));
                            }
                            case "skins" -> {
                                for (TitanSkin s : TitanSkin.ALL.values())
                                    reply(ctx)
                                            .accept(
                                                    s.id
                                                            + ": "
                                                            + s.name
                                                            + " ["
                                                            + s.biome
                                                            + "], "
                                                            + s.props.names.size()
                                                            + " prop prefabs");
                                if (TitanSkin.ALL.isEmpty())
                                    reply(ctx).accept("no skins loaded, see the log");
                            }
                            case "status" -> TitanPartDamageHandler.healStatus(store, reply(ctx));
                            default -> {
                                if (TitanHomeStore.clearing(world, reply(ctx))) {
                                    TitanEngine.clear(reply(ctx));
                                    CaveLife.clear(world, reply(ctx));
                                }
                            }
                        }
                    });
        }
    }

    static final class Heal extends AbstractCommandCollection {
        Heal() {
            super("heal", "Titan healing");
            addSubCommand(
                    new Simple(
                            "status", "per Titan: seconds since the last hit and damaged blocks"));
        }
    }

    static final class SpawnCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> type =
                withRequiredArg("kind", "which Titan: " + TitanSpecies.names(), ArgTypes.STRING);
        private final RequiredArg<String> skin =
                withRequiredArg("skin", "biome skin, see /titan skins", ArgTypes.STRING);
        private final OptionalArg<Integer> seed =
                withOptionalArg(
                        "seed", "same seed = same Titan (default: random)", ArgTypes.INTEGER);
        private final OptionalArg<Float> scale =
                withOptionalArg(
                        "scale", "size, 1 = class titan; wins over --class", ArgTypes.FLOAT);
        private final OptionalArg<String> cls =
                withOptionalArg(
                        "class",
                        "brute, titan, colossus or primordial (default: by size)",
                        ArgTypes.STRING);
        private final FlagArg voidFlag =
                withFlagArg("void", "spawn a Void-corrupted always-hostile variant");
        private final FlagArg forceFlag =
                withFlagArg("force", "bypass 32-ChunkGrid budget guard (testing only)");

        SpawnCmd() {
            super("spawn", "any Titan, ahead of you, facing you");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            if (type.get(ctx).equalsIgnoreCase("cave")) {
                org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
                double yaw = player.getTransform().getRotation().yaw();
                String sk = skin.get(ctx);
                Integer sd = seed.provided(ctx) ? seed.get(ctx) : null;
                Float sc = scale.provided(ctx) ? scale.get(ctx) : null;
                SafeExecutor.on(
                        world, () -> CaveLife.spawn(world, at, yaw, sk, sd, sc, reply(ctx)));
                return;
            }
            TitanSpecies kind = TitanSpecies.of(type.get(ctx).toLowerCase(java.util.Locale.ROOT));
            if (kind == null) {
                reply(ctx).accept("no Titan " + type.get(ctx) + "; have " + TitanSpecies.names());
                return;
            }
            String sk = skin.get(ctx);
            if (Boolean.TRUE.equals(voidFlag.get(ctx))
                    && !sk.toLowerCase(java.util.Locale.ROOT).endsWith("_void")) sk = sk + "_void";
            grow(
                    ctx,
                    store,
                    ref,
                    world,
                    kind,
                    sk,
                    seed.provided(ctx) ? seed.get(ctx) : null,
                    scale.provided(ctx) ? scale.get(ctx) : null,
                    cls.provided(ctx) ? cls.get(ctx) : null,
                    false,
                    Boolean.TRUE.equals(forceFlag.get(ctx)));
        }
    }

    private static void grow(
            CommandContext ctx,
            Store<EntityStore> store,
            Ref<EntityStore> ref,
            World world,
            TitanSpecies kind,
            String k,
            @javax.annotation.Nullable Integer seed,
            @javax.annotation.Nullable Float scale,
            @javax.annotation.Nullable String cls,
            boolean asleep) {
        grow(ctx, store, ref, world, kind, k, seed, scale, cls, asleep, false);
    }

    private static void grow(
            CommandContext ctx,
            Store<EntityStore> store,
            Ref<EntityStore> ref,
            World world,
            TitanSpecies kind,
            String k,
            @javax.annotation.Nullable Integer seed,
            @javax.annotation.Nullable Float scale,
            @javax.annotation.Nullable String cls,
            boolean asleep,
            boolean force) {
        int sd = seed != null ? seed : 1 + TitanEngine.rng.nextInt(999999);
        String cl = cls != null ? cls.toLowerCase(java.util.Locale.ROOT) : null;
        if (cl != null && !TitanHealthConfig.sizes.containsKey(cl)) {
            reply(ctx).accept("no class " + cl + "; have " + TitanHealthConfig.sizes.keySet());
            return;
        }
        double want = cl == null ? kind.usual() : TitanHealthConfig.sizes.get(cl).golemScale();
        if (want <= 0 && scale == null) {
            reply(ctx)
                    .accept(
                            "no "
                                    + (kind == TitanSpecies.GOLEM ? "Golem" : kind.title())
                                    + " is as small as "
                                    + cl
                                    + "; the smallest is brute");
            return;
        }
        double sc = scale != null ? Math.round(scale * 1000) / 1000.0 : Math.min(want, kind.most());
        SafeExecutor.on(
                world,
                () -> {
                    TitanEngine.log(
                            "cmd "
                                    + (asleep ? "bury " : "grow ")
                                    + kind.id()
                                    + " "
                                    + k
                                    + " seed="
                                    + sd
                                    + " scale="
                                    + sc
                                    + " class="
                                    + (cl == null ? "by height" : cl));
                    if (asleep) {
                        SleepingTitanManager.bury(
                                world, store, ref, kind, k, sd, sc, cl, reply(ctx));
                    } else {
                        int needed = kind.estimatedGridCount();
                        var tc =
                                store.getComponent(
                                        ref,
                                        com.hypixel.hytale.server.core.modules.entity.component
                                                .TransformComponent.getComponentType());
                        org.joml.Vector3d at =
                                tc != null
                                        ? new org.joml.Vector3d(tc.getPosition())
                                        : new org.joml.Vector3d();
                        if (!force) {
                            ChunkGridBudget.Reservation res =
                                    ChunkGridBudget.tryReserveTitan(
                                            world, at, 32.0 * sc, needed, kind.id());
                            if (res == null) {
                                reply(ctx)
                                        .accept(
                                                "cannot spawn "
                                                        + kind.id()
                                                        + " ("
                                                        + needed
                                                        + " grids): "
                                                        + ChunkGridBudget.format(world)
                                                        + " (use --force to override)");
                                return;
                            }
                            TitanSpawner.spawn(
                                    world,
                                    store,
                                    ref,
                                    kind,
                                    k,
                                    sd,
                                    sc,
                                    cl,
                                    m -> {
                                        ChunkGridBudget.releaseReservation(res);
                                        reply(ctx).accept(m);
                                    });
                        } else {
                            TitanSpawner.spawn(world, store, ref, kind, k, sd, sc, cl, reply(ctx));
                        }
                    }
                });
    }

    static final class GolemCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> skin =
                withRequiredArg("skin", "biome skin, see /titan skins", ArgTypes.STRING);
        private final OptionalArg<Integer> seed =
                withOptionalArg(
                        "seed", "same seed = same golem (default: random)", ArgTypes.INTEGER);
        private final OptionalArg<Float> scale =
                withOptionalArg(
                        "scale",
                        "size, 1 = about 50 blocks tall; wins over --class",
                        ArgTypes.FLOAT);
        private final OptionalArg<String> cls =
                withOptionalArg(
                        "class",
                        "brute, titan, colossus or primordial (default: by height)",
                        ArgTypes.STRING);
        private final OptionalArg<String> type =
                withOptionalArg(
                        "type",
                        "which Titan: " + TitanSpecies.names() + " (default: golem)",
                        ArgTypes.STRING);
        private final FlagArg voidFlag =
                withFlagArg("void", "spawn a Void-corrupted always-hostile variant");
        private final boolean asleep;

        GolemCmd(boolean asleep) {
            super(
                    asleep ? "bury" : "golem",
                    asleep
                            ? "put a sleeping Golem's hill in the world ahead of you"
                            : "grow a Mountain Golem 30 blocks ahead, facing you");
            this.asleep = asleep;
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String rawK = skin.get(ctx);
            String k =
                    Boolean.TRUE.equals(voidFlag.get(ctx))
                                    && !rawK.toLowerCase(java.util.Locale.ROOT).endsWith("_void")
                            ? rawK + "_void"
                            : rawK;
            if (asleep && type.provided(ctx) && type.get(ctx).equalsIgnoreCase("cave")) {
                org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
                double yaw = player.getTransform().getRotation().yaw();
                Integer sd = seed.provided(ctx) ? seed.get(ctx) : null;
                Float sc = scale.provided(ctx) ? scale.get(ctx) : null;
                SafeExecutor.on(world, () -> CaveLife.spawn(world, at, yaw, k, sd, sc, reply(ctx)));
                return;
            }
            TitanSpecies kind =
                    type.provided(ctx)
                            ? TitanSpecies.of(type.get(ctx).toLowerCase(java.util.Locale.ROOT))
                            : TitanSpecies.GOLEM;
            if (kind == null) {
                reply(ctx).accept("no Titan " + type.get(ctx) + "; have " + TitanSpecies.names());
                return;
            }
            grow(
                    ctx,
                    store,
                    ref,
                    world,
                    kind,
                    k,
                    seed.provided(ctx) ? seed.get(ctx) : null,
                    scale.provided(ctx) ? scale.get(ctx) : null,
                    cls.provided(ctx) ? cls.get(ctx) : null,
                    asleep);
        }
    }

    static final class WakeCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg(
                        "root", "a sleeping golem, like golem1 (see /titan info)", ArgTypes.STRING);

        WakeCmd() {
            super("wake", "wake a buried golem, or a snake that sleeps as a ridge");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd wake " + r);
                        SleepingTitanManager.wakeCmd(world, r, reply(ctx));
                    });
        }
    }

    static final class Pose extends AbstractPlayerCommand {
        private final RequiredArg<String> part =
                withRequiredArg("part", "part name, like golem1.arm_l_upper", ArgTypes.STRING);
        private final RequiredArg<Float> pitch =
                withRequiredArg(
                        "pitch", "degrees about x (limbs swing forward/back)", ArgTypes.FLOAT);
        private final RequiredArg<Float> yaw =
                withRequiredArg("yaw", "degrees about y", ArgTypes.FLOAT);
        private final RequiredArg<Float> roll =
                withRequiredArg("roll", "degrees about z (limbs out to the side)", ArgTypes.FLOAT);

        Pose() {
            super("pose", "rotate a joint; everything below it follows");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String p = part.get(ctx);
            float a = pitch.get(ctx), b = yaw.get(ctx), c = roll.get(ctx);
            SafeExecutor.on(world, () -> TitanEngine.pose(p, a, b, c, reply(ctx)));
        }
    }

    static final class Sway extends AbstractPlayerCommand {
        private final RequiredArg<Float> deg =
                withRequiredArg(
                        "degPerTick",
                        "yaw rocking speed, degrees per tick (0 = stop)",
                        ArgTypes.FLOAT);

        Sway() {
            super("sway", "rock the root part(s) on yaw, +-25 degrees");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            float d = deg.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.swayRate = Math.toRadians(d);
                        TitanEngine.log(String.format("cmd sway %.2f deg/tick", d));
                        reply(ctx).accept(String.format("sway %.2f deg/tick", d));
                    });
        }
    }

    static final class ClassCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> cls =
                withRequiredArg(
                        "class", "elite | brute | titan | colossus | primordial", ArgTypes.STRING);

        ClassCmd() {
            super("class", "set every Titan's size class (HP multiplier and core blocks)");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String c = cls.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd class " + c);
                        TitanEngine.setClass(c, reply(ctx));
                    });
        }
    }

    static final class Hp extends AbstractPlayerCommand {
        private final RequiredArg<String> part =
                withRequiredArg("part", "part name (body, arm, liftN)", ArgTypes.STRING);
        private final RequiredArg<Integer> x =
                withRequiredArg("lx", "grid-local x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> y =
                withRequiredArg("ly", "grid-local y", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z =
                withRequiredArg("lz", "grid-local z", ArgTypes.INTEGER);

        Hp() {
            super("hp", "print a part block's HP");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String p = part.get(ctx);
            int a = x.get(ctx), b = y.get(ctx), c = z.get(ctx);
            SafeExecutor.on(world, () -> TitanPartDamageHandler.hp(p, a, b, c, reply(ctx)));
        }
    }

    static final class Hit extends AbstractPlayerCommand {
        private final RequiredArg<String> part =
                withRequiredArg("part", "part name", ArgTypes.STRING);
        private final RequiredArg<Integer> x =
                withRequiredArg("lx", "grid-local x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> y =
                withRequiredArg("ly", "grid-local y", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z =
                withRequiredArg("lz", "grid-local z", ArgTypes.INTEGER);
        private final RequiredArg<Float> dmg =
                withRequiredArg("damage", "damage in titan HP", ArgTypes.FLOAT);

        Hit() {
            super("hit", "damage a part block through the player block-damage path");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String p = part.get(ctx);
            int a = x.get(ctx), b = y.get(ctx), c = z.get(ctx);
            float d = dmg.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd hit " + p + " " + a + " " + b + " " + c + " " + d);
                        TitanPartDamageHandler.hit(store, ref, p, a, b, c, d, reply(ctx));
                    });
        }
    }

    static final class SliceCmd extends AbstractPlayerCommand {
        private final RequiredArg<Float> angle =
                withRequiredArg(
                        "angle",
                        "0 = to your left, 90 = up, 180 = right, 270 = down",
                        ArgTypes.FLOAT);

        SliceCmd() {
            super(
                    "slice",
                    "Titan blades in hand: pose, clip and cut of a charged slice at this angle, as"
                            + " if moving that way: /titan slice <angle> [blocks/s, else 10]");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            double a = angle.get(ctx), v = 10;
            String[] w = ctx.getInputString().trim().split("\\s+");
            if (w.length > 3)
                try {
                    v = Double.parseDouble(w[w.length - 1]);
                } catch (NumberFormatException e) {
                    reply(ctx).accept("/titan slice <angle> [blocks/s]");
                    return;
                }
            double fast = v;
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd slice " + a + " " + fast);
                        GrappleRigController.slice(store, ref, a, fast, reply(ctx));
                    });
        }
    }

    static final class Swing extends AbstractPlayerCommand {
        private final RequiredArg<String> part =
                withRequiredArg("part", "part name", ArgTypes.STRING);
        private final RequiredArg<Integer> x =
                withRequiredArg("lx", "grid-local x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> y =
                withRequiredArg("ly", "grid-local y", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z =
                withRequiredArg("lz", "grid-local z", ArgTypes.INTEGER);
        private final RequiredArg<String> item =
                withRequiredArg("item", "item id held for the hit", ArgTypes.STRING);
        private final RequiredArg<Integer> times =
                withRequiredArg("times", "number of hits", ArgTypes.INTEGER);
        private final OptionalArg<Float> speed =
                withOptionalArg(
                        "speed",
                        "Titan blades: as if flying past at this many blocks/s",
                        ArgTypes.FLOAT);
        private final OptionalArg<Integer> heavy =
                withOptionalArg(
                        "heavy",
                        "Titan blades: 1 = the charged slice, an arc across your view; --speed"
                                + " makes it longer and harder",
                        ArgTypes.INTEGER);
        private final OptionalArg<Float> angle =
                withOptionalArg(
                        "angle",
                        "with --heavy=1: how the slice lies, 0 = to your left, 90 = up, 180 ="
                                + " right, 270 = down",
                        ArgTypes.FLOAT);

        Swing() {
            super("swing", "hit a part block with a real item through the player path");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String p = part.get(ctx), it = item.get(ctx);
            int a = x.get(ctx), b = y.get(ctx), c = z.get(ctx), n = times.get(ctx);
            double v = speed.provided(ctx) ? speed.get(ctx) : Double.NaN;
            boolean big = heavy.provided(ctx) && heavy.get(ctx) > 0;
            SlopeOrientation.Way way =
                    angle.provided(ctx)
                            ? new SlopeOrientation.Way(
                                    SlopeOrientation.full(angle.get(ctx)),
                                    Double.isNaN(v) ? 0 : v,
                                    true)
                            : SlopeOrientation.FLAT;
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log(
                                "cmd swing "
                                        + p
                                        + " "
                                        + a
                                        + " "
                                        + b
                                        + " "
                                        + c
                                        + " "
                                        + it
                                        + " "
                                        + n);
                        TitanPartDamageHandler.swing(
                                store, ref, p, a, b, c, it, n, v, big, way, reply(ctx));
                    });
        }
    }

    static final class Wear extends AbstractPlayerCommand {
        Wear() {
            super(
                    "wear",
                    "test helper: put armor on (<item>) or take it off (off head|chest|hands|legs);"
                            + " the old piece comes back");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim();
            int i = in.toLowerCase(java.util.Locale.ROOT).indexOf("wear");
            String[] a = i < 0 ? new String[0] : in.substring(i + 4).trim().split("\\s+");
            SafeExecutor.on(
                    world,
                    () -> {
                        var pl =
                                store.getComponent(
                                        ref,
                                        com.hypixel.hytale.server.core.entity.entities.Player
                                                .getComponentType());
                        if (pl == null
                                || pl.getInventory() == null
                                || pl.getInventory().getArmor() == null) {
                            reply(ctx).accept("no inventory");
                            return;
                        }
                        boolean off = a.length == 2 && a[0].equalsIgnoreCase("off");
                        short slot = -1;
                        com.hypixel.hytale.server.core.inventory.ItemStack put = null;
                        if (off)
                            slot =
                                    (short)
                                            java.util.List.of("head", "chest", "hands", "legs")
                                                    .indexOf(
                                                            a[1].toLowerCase(
                                                                    java.util.Locale.ROOT));
                        else if (a.length == 1 && !a[0].isEmpty()) {
                            var item =
                                    com.hypixel.hytale.server.core.asset.type.item.config.Item
                                            .getAssetMap()
                                            .getAsset(a[0]);
                            if (item == null || item.getArmor() == null) {
                                reply(ctx)
                                        .accept(
                                                a[0]
                                                        + (item == null
                                                                ? " does not exist"
                                                                : " is no armor"));
                                return;
                            }
                            slot = (short) item.getArmor().getArmorSlot().ordinal();
                            put = new com.hypixel.hytale.server.core.inventory.ItemStack(a[0], 1);
                        }
                        var worn = pl.getInventory().getArmor();
                        if (slot < 0 || slot >= worn.getCapacity()) {
                            reply(ctx).accept("/titan wear <item> | off <head|chest|hands|legs>");
                            return;
                        }
                        var old = worn.getItemStack(slot);
                        if (old != null
                                && com.hypixel.hytale.server.core.inventory.ItemStack.isEmpty(old))
                            old = null;
                        if (old == null && off) {
                            reply(ctx).accept("nothing worn there");
                            return;
                        }
                        if (off) worn.removeItemStackFromSlot(slot, false);
                        else worn.setItemStackForSlot(slot, put, false);
                        var left =
                                old == null
                                        ? null
                                        : com.hypixel.hytale.server.core.entity.entities.Player
                                                .giveItem(old, ref, store)
                                                .getRemainder();
                        if (left != null
                                && !com.hypixel.hytale.server.core.inventory.ItemStack.isEmpty(
                                        left)) {
                            worn.setItemStackForSlot(slot, old, false);
                            reply(ctx)
                                    .accept(
                                            "no room in the inventory for "
                                                    + old.getItemId()
                                                    + ", it stays on");
                            return;
                        }
                        String m =
                                (off
                                                ? "took off "
                                                : "wears "
                                                        + a[0]
                                                        + (old == null ? "" : ", took off "))
                                        + (old == null
                                                ? ""
                                                : old.getItemId() + " (back in the inventory)");
                        TitanEngine.log("wear: " + m);
                        reply(ctx).accept(m);
                    });
        }
    }

    static final class Hold extends AbstractPlayerCommand {
        private static com.hypixel.hytale.server.core.inventory.ItemStack saved;
        private static short savedSlot = -1;
        private final RequiredArg<String> item =
                withRequiredArg("item", "item id, or restore", ArgTypes.STRING);

        Hold() {
            super(
                    "hold",
                    "test helper: put an item in the active hotbar slot, or restore the original");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String it = item.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        com.hypixel.hytale.server.core.entity.entities.Player pl =
                                store.getComponent(
                                        ref,
                                        com.hypixel.hytale.server.core.entity.entities.Player
                                                .getComponentType());
                        if (pl == null || pl.getInventory() == null) {
                            reply(ctx).accept("no inventory");
                            return;
                        }
                        var inv = pl.getInventory();
                        var bar = inv.getHotbar();
                        if (it.equals("restore")) {
                            if (savedSlot < 0) {
                                reply(ctx).accept("nothing to restore");
                                return;
                            }
                            bar.setItemStackForSlot(savedSlot, saved, false);
                            reply(ctx)
                                    .accept(
                                            "restored slot "
                                                    + savedSlot
                                                    + " to "
                                                    + (saved == null
                                                            ? "empty"
                                                            : saved.getItemId()));
                            TitanEngine.log("hold restore slot " + savedSlot);
                            savedSlot = -1;
                            saved = null;
                            return;
                        }
                        short slot = (short) inv.getActiveHotbarSlot();
                        if (savedSlot < 0) {
                            saved = bar.getItemStack(slot);
                            savedSlot = slot;
                        }
                        bar.setItemStackForSlot(
                                slot,
                                new com.hypixel.hytale.server.core.inventory.ItemStack(it, 1),
                                false);
                        TitanEngine.log(
                                "hold "
                                        + it
                                        + " in slot "
                                        + slot
                                        + " (saved "
                                        + (saved == null ? "empty" : saved.getItemId())
                                        + ")");
                        reply(ctx).accept("holding " + it + " in slot " + slot);
                    });
        }
    }

    static final class Kill extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg(
                        "root",
                        "a Titan's root part, like golem1.torso (or golem1)",
                        ArgTypes.STRING);

        Kill() {
            super("kill", "kill a Titan as if its heart broke: every joint lets go");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd kill " + r);
                        TitanEngine.killCmd(r, reply(ctx));
                    });
        }
    }

    static final class Sprint extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<Integer> x = withRequiredArg("x", "world x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z = withRequiredArg("z", "world z", ArgTypes.INTEGER);

        Sprint() {
            super("sprint", "a golem runs to a place");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            int a = x.get(ctx), b = z.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanPart p = TitanEngine.findRoot(r, reply(ctx));
                        if (p == null
                                || p.walker != null
                                        && p.walker.minded()
                                        && TitanEngine.thinker(r, reply(ctx)) == null) return;
                        TitanEngine.walkCmd(r, a + 0.5, b + 0.5, null, reply(ctx));
                        if (p.walker != null) p.walker.sprint = true;
                    });
        }
    }

    static final class FightCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<String> on =
                withRequiredArg("on", "on, off, auto or test", ArgTypes.STRING);

        FightCmd() {
            super(
                    "fight",
                    "on: goes after players in survival whatever it feels; off: hurts nobody; auto:"
                            + " as it feels; test: as on, after creative players too, and it hurts"
                            + " nobody");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx), o = on.get(ctx);
            if (o.equalsIgnoreCase("auto")) {
                SafeExecutor.on(
                        world,
                        () -> {
                            TitanPart p = TitanEngine.fighter(r, reply(ctx));
                            if (p != null) TitanCombatController.auto(world, p, reply(ctx));
                        });
                return;
            }
            if (o.equalsIgnoreCase("test")) {
                SafeExecutor.on(
                        world,
                        () -> {
                            CaveLife.Cave c = CaveLife.caves.get(r);
                            if (c != null) {
                                c.test = true;
                                TitanEngine.log("FIGHT " + r + " test");
                                reply(ctx)
                                        .accept(
                                                r
                                                        + ": a test now: a creative player inside"
                                                        + " wakes it, and nothing of it hurts"
                                                        + " anybody (fight on/off ends it)");
                                return;
                            }
                            TitanPart p = TitanEngine.fighter(r, reply(ctx));
                            if (p == null) return;
                            TitanCombatController.brain(world, p, true, m -> {});
                            TitanCombatController.of(world, p).test = true;
                            TitanEngine.log("FIGHT " + p.name + " test");
                            reply(ctx)
                                    .accept(
                                            p.name
                                                    + " fights everybody within "
                                                    + (int) MoveLibrary.rule("brain", "range", 80)
                                                    + " blocks, creative too, as a test: every"
                                                    + " blow, push and chill on a player is left"
                                                    + " out (grabs still lift and carry); fight"
                                                    + " on/off ends it");
                        });
                return;
            }
            if (!o.equalsIgnoreCase("on")
                    && !o.equalsIgnoreCase("off")
                    && !o.equalsIgnoreCase("auto")) {
                reply(ctx).accept("say on, off, auto or test");
                return;
            }
            {
                CaveLife.Cave c = CaveLife.caves.get(r);
                if (c != null) {
                    c.test = false;
                    reply(ctx).accept(r + ": no test any more");
                    return;
                }
            }
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanPart p = TitanEngine.fighter(r, reply(ctx));
                        if (p != null)
                            TitanCombatController.brain(
                                    world, p, o.equalsIgnoreCase("on"), reply(ctx));
                    });
        }
    }

    static final class MindCmd extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<String> what;
        private final RequiredArg<Float> to;

        MindCmd() {
            super(
                    "mind",
                    "what a golem feels and wants; on lets it live its own life again after a"
                            + " command; a feeling and a number sets that");
            what = null;
            to = null;
            addUsageVariant(new MindCmd("on or off", false));
            addUsageVariant(new MindCmd("set a feeling", true));
        }

        private MindCmd(String description, boolean number) {
            super(description);
            what =
                    withRequiredArg(
                            "what",
                            "on, off, hide, up, sleep, curious, wary, angry, afraid or tired",
                            ArgTypes.STRING);
            to = number ? withRequiredArg("to", "0-1", ArgTypes.FLOAT) : null;
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx), q = what == null ? null : what.get(ctx);
            Float x = to == null ? null : to.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanPart p = TitanEngine.thinker(r, reply(ctx));
                        if (p != null) TitanCombatController.mind(world, p, q, x, reply(ctx));
                    });
        }
    }

    static final class Skill extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<Float> to;

        Skill() {
            super(
                    "skill",
                    "how well a golem gets on without the limbs it has lost; a number 0-1 sets it");
            to = null;
            addUsageVariant(
                    new Skill("set how well a golem gets on without the limbs it has lost"));
        }

        private Skill(String description) {
            super(description);
            to =
                    withRequiredArg(
                            "skill", "0 = just lost it, 1 = as good as it gets", ArgTypes.FLOAT);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            Float k = to == null ? null : to.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanPart p = TitanEngine.fighter(r, reply(ctx));
                        if (p == null) return;
                        if (k != null && !p.walker.learn.set(k)) {
                            reply(ctx)
                                    .accept(
                                            p.name
                                                    + " has not lost anything, so there is nothing"
                                                    + " to learn");
                            return;
                        }
                        String s = p.name + ": " + p.walker.learn.status();
                        TitanEngine.log("SKILL " + s);
                        reply(ctx).accept(s);
                    });
        }
    }

    static final class Attack extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<String> move =
                withRequiredArg(
                        "move",
                        "slam, sweep, throw or shake; or made up: fist, swipe, stump, stomp, kick,"
                            + " headbutt, drop, roll, rock, buck, slap. A stingray: sting,"
                            + " wingbeat, rush, ambush, thrash, buck, rollover, rub. A vulture:"
                            + " peck, wingslap, gust, pounce, stoop, snatch, ruffle, pick, tumble."
                            + " A snake: burst, bite, tail, squeeze, thrash. A worm: burst, breach,"
                            + " bite, tail, thrash. A turtle: flipper, snap, wallow, shellroll,"
                            + " drown; ashore stamp, snap, wallow",
                        ArgTypes.STRING);
        private final RequiredArg<String> style;
        private final OptionalArg<Integer> tx =
                withOptionalArg("x", "optional world target x", ArgTypes.INTEGER);
        private final OptionalArg<Integer> ty =
                withOptionalArg("y", "optional world target y", ArgTypes.INTEGER);
        private final OptionalArg<Integer> tz =
                withOptionalArg("z", "optional world target z", ArgTypes.INTEGER);

        Attack() {
            super(
                    "attack",
                    "a golem does one attack at the nearest player (or --x --z), without damage");
            style = null;
            addUsageVariant(
                    new Attack(
                            "a golem throws in this way at the nearest player (or --x --z), without"
                                    + " damage"));
        }

        private Attack(String description) {
            super(description);
            style =
                    withRequiredArg(
                            "style",
                            "after throw: heave, shove, overarm, sidearm, scoop or drop",
                            ArgTypes.STRING);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx),
                    m =
                            (move.get(ctx) + (style == null ? "" : "." + style.get(ctx)))
                                    .toLowerCase(java.util.Locale.ROOT);
            double spotY = ty.provided(ctx) ? (ty.get(ctx) + 0.5) : Double.NaN;
            org.joml.Vector3d spot =
                    tx.provided(ctx) && tz.provided(ctx)
                            ? new org.joml.Vector3d(tx.get(ctx) + 0.5, spotY, tz.get(ctx) + 0.5)
                            : null;
            if (CaveLife.named(r)) {
                SafeExecutor.on(world, () -> CaveLife.attack(world, r, m, reply(ctx)));
                return;
            }
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log(
                                "cmd attack "
                                        + r
                                        + " "
                                        + m
                                        + (spot == null
                                                ? ""
                                                : " @" + (int) spot.x + "," + (int) spot.z));
                        TitanPart p = TitanEngine.fighter(r, reply(ctx));
                        if (p != null) TitanCombatController.attack(world, p, m, spot, reply(ctx));
                    });
        }
    }

    static final class Reel extends AbstractPlayerCommand {
        private final RequiredArg<String> name =
                withRequiredArg("name", "the Titan", ArgTypes.STRING);

        Reel() {
            super("reel", "pushes it a step away from you, as a really big blow would; harmless");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String n = name.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd reel " + n);
                        TitanCombatController.reelCmd(
                                n,
                                new org.joml.Vector3d(player.getTransform().getPosition()),
                                reply(ctx));
                    });
        }
    }

    static final class Costs extends AbstractPlayerCommand {
        Costs() {
            super(
                    "cost",
                    "what the Titans cost the server since the last time, in milliseconds per tick;"
                            + " then counts anew");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            SafeExecutor.on(
                    world,
                    () -> {
                        String s = PerformanceProfiler.line();
                        TitanEngine.log("COST " + s);
                        PerformanceProfiler.reset();
                        reply(ctx).accept(s);
                    });
        }
    }

    static final class Shake extends AbstractPlayerCommand {
        private final RequiredArg<Integer> percent =
                withRequiredArg("percent", "0 (never) to 100", ArgTypes.INTEGER);

        Shake() {
            super("shake", "how much Titans shake your own camera, 0 to 100");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            int to = percent.get(ctx);
            SafeExecutor.run(
                    "command", () -> CameraQuakeEffects.set(player.getUuid(), to, reply(ctx)));
        }
    }

    static final class LairCmd extends AbstractPlayerCommand {
        LairCmd() {
            super(
                    "lair",
                    "digs the lair of a Cave Spider under the ground ahead of you, with the spider"
                            + " in it: [cave skin] [seed]; undo fills the last one in");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim().toLowerCase(java.util.Locale.ROOT);
            int i = in.indexOf("lair");
            String rest = i < 0 ? "" : in.substring(i + 4).trim();
            org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
            double yaw = player.getTransform().getRotation().yaw();
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd lair " + rest);
                        TitanLairBuilder.command(world, at, yaw, rest, reply(ctx));
                    });
        }
    }

    static final class WildCmd extends AbstractPlayerCommand {
        WildCmd() {
            super(
                    "wild",
                    "Titans nobody has put there: lists the places near you; or on, off (this"
                            + " world), again, again all, built (on, off, now), reload; put <kind>"
                            + " [skin]: one at the nearest land for it, for testing");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim().toLowerCase(java.util.Locale.ROOT);
            int i = in.indexOf("wild");
            String rest = i < 0 ? "" : in.substring(i + 4).trim().replaceAll("\\s+", " ");
            org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd wild " + rest);
                        WildTitanSpawner.command(world, at, rest, reply(ctx));
                    });
        }
    }

    static final class Hook extends AbstractPlayerCommand {
        Hook() {
            super(
                    "hook",
                    "the cable gear without hands: <x> <y> <z>, release, burst, info, reload, set"
                            + " <name> <value>");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim();
            int i = in.toLowerCase(java.util.Locale.ROOT).indexOf("hook");
            String rest = i < 0 ? "" : in.substring(i + 4).trim();
            String[] a = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd hook " + rest);
                        GrappleRigController.command(a, player, store, ref, reply(ctx));
                    });
        }
    }

    static final class ReplayCmd extends AbstractPlayerCommand {
        ReplayCmd() {
            super("replay", "record and replay real player flight for Bezier Machinima cameras");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim();
            int i = in.toLowerCase(java.util.Locale.ROOT).indexOf("replay");
            String rest = i < 0 ? "" : in.substring(i + 6).trim();
            String[] a = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd replay " + rest);
                        FlightReplay.command(a, player, store, ref, world, reply(ctx));
                    });
        }
    }

    static final class Crush extends AbstractPlayerCommand {
        private final RequiredArg<String> now =
                withRequiredArg("on", "on or off, for the whole server", ArgTypes.STRING);

        Crush() {
            super("crunch", "whether the steps of the biggest Titans really break the ground");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String s = now.get(ctx).toLowerCase(java.util.Locale.ROOT);
            if (!s.equals("on") && !s.equals("off")) {
                reply(ctx).accept("on or off");
                return;
            }
            SafeExecutor.on(world, () -> FootstepCrushHandler.set(s.equals("on"), reply(ctx)));
        }
    }

    static final class Living extends AbstractPlayerCommand {
        private final RequiredArg<String> what =
                withRequiredArg(
                        "what",
                        "grow (furnaces and crops on Titans) or mark (a Titan on the map and the"
                                + " compass)",
                        ArgTypes.STRING);
        private final RequiredArg<String> how =
                withRequiredArg(
                        "how",
                        "grow: on or off; mark: a Titan like turtle1, or off",
                        ArgTypes.STRING);

        Living() {
            super("living", "test: what players keep on a Titan");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String w = what.get(ctx).toLowerCase(java.util.Locale.ROOT), h = how.get(ctx);
            switch (w) {
                case "grow" -> {
                    PlayerStructureTracker.grows = h.equalsIgnoreCase("on");
                    reply(ctx)
                            .accept(
                                    PlayerStructureTracker.grows
                                            ? "furnaces burn and crops grow on Titans now (only"
                                                    + " what is placed from now on)"
                                            : "furnaces and crops on Titans stand still again");
                }
                case "mark" ->
                        SafeExecutor.on(
                                world,
                                () -> {
                                    if (h.equalsIgnoreCase("off")) {
                                        PlayerStructureTracker.marks(world, null, reply(ctx));
                                        return;
                                    }
                                    TitanPart p = TitanEngine.findRoot(h, reply(ctx));
                                    if (p != null)
                                        PlayerStructureTracker.marks(world, p.name, reply(ctx));
                                });
                default -> reply(ctx).accept("grow or mark");
            }
        }
    }

    static final class Walk extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final RequiredArg<Integer> x = withRequiredArg("x", "world x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z = withRequiredArg("z", "world z", ArgTypes.INTEGER);
        private final OptionalArg<Integer> y =
                withOptionalArg(
                        "y",
                        "world y, for what swims or flies (default: along the bottom; a flyer lands"
                                + " there)",
                        ArgTypes.INTEGER);

        Walk() {
            super("walk", "a Titan walks, swims or flies to a place");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            int a = x.get(ctx), b = z.get(ctx);
            double h = y.provided(ctx) ? y.get(ctx) : Double.NaN;
            SafeExecutor.on(
                    world, () -> TitanEngine.walkCmd(r, a + 0.5, h, b + 0.5, null, reply(ctx)));
        }
    }

    static final class Do extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a Titan, like vulture1", ArgTypes.STRING);
        private final RequiredArg<String> what =
                withRequiredArg(
                        "what",
                        "vulture: fly, pass, swoop, land, hop, preen, sun, shake, threat, sleep,"
                            + " live; turtle: wake, swim, circle, float, dive, up, look, breathe,"
                            + " ashore, sea, live; or anything wrong, then it says what it can",
                        ArgTypes.STRING);

        Do() {
            super("do", "a Titan does one thing now, for filming");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx), w = what.get(ctx).toLowerCase(java.util.Locale.ROOT);
            if (CaveLife.named(r)) {
                SafeExecutor.on(world, () -> CaveLife.cue(world, r, w, reply(ctx)));
                return;
            }
            if (w.equals("wake")) {
                var out = reply(ctx);
                SafeExecutor.on(
                        world,
                        () -> {
                            if (ActiveTitanStore.rouse(world, r))
                                out.accept(r + " is land: it wakes, its land breaks loose");
                            else {
                                var t =
                                        store.getComponent(
                                                ref,
                                                com.hypixel.hytale.server.core.modules.entity
                                                        .component.TransformComponent
                                                        .getComponentType());
                                TitanEngine.cue(r, w, new org.joml.Vector3d(t.getPosition()), out);
                            }
                        });
                return;
            }
            SafeExecutor.on(
                    world,
                    () -> {
                        var t =
                                store.getComponent(
                                        ref,
                                        com.hypixel.hytale.server.core.modules.entity.component
                                                .TransformComponent.getComponentType());
                        TitanEngine.cue(r, w, new org.joml.Vector3d(t.getPosition()), reply(ctx));
                    });
        }
    }

    static final class Order extends AbstractPlayerCommand {
        private final RequiredArg<String> root =
                withRequiredArg("root", "a golem, like golem1", ArgTypes.STRING);
        private final boolean follow;

        Order(String name, String desc) {
            super(name, desc);
            follow = name.equals("follow");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String r = root.get(ctx);
            SafeExecutor.on(
                    world,
                    () ->
                            TitanEngine.walkCmd(
                                    r, Double.NaN, Double.NaN, follow ? ref : null, reply(ctx)));
        }
    }

    static final class Cut extends AbstractPlayerCommand {
        private final RequiredArg<String> part =
                withRequiredArg("part", "part name", ArgTypes.STRING);

        Cut() {
            super("cut", "break every neck block of a part (player break path)");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String p = part.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd cut " + p);
                        TitanPartDamageHandler.cut(store, ref, p, reply(ctx));
                    });
        }
    }

    static final class Lift extends AbstractPlayerCommand {
        private final RequiredArg<Integer> x1 = withRequiredArg("x1", "world x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> y1 = withRequiredArg("y1", "world y", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z1 = withRequiredArg("z1", "world z", ArgTypes.INTEGER);
        private final RequiredArg<Integer> x2 = withRequiredArg("x2", "world x", ArgTypes.INTEGER);
        private final RequiredArg<Integer> y2 = withRequiredArg("y2", "world y", ArgTypes.INTEGER);
        private final RequiredArg<Integer> z2 = withRequiredArg("z2", "world z", ArgTypes.INTEGER);

        Lift() {
            super(
                    "lift",
                    "copy a world box into a new titan part in place and clear it from the world");
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            int a = x1.get(ctx),
                    b = y1.get(ctx),
                    c = z1.get(ctx),
                    d = x2.get(ctx),
                    e = y2.get(ctx),
                    f = z2.get(ctx);
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log(
                                "cmd lift " + a + " " + b + " " + c + " " + d + " " + e + " " + f);
                        TitanEngine.lift(world, store, a, b, c, d, e, f, reply(ctx));
                    });
        }
    }

    static final class VillageCmd extends AbstractPlayerCommand {
        VillageCmd() {
            super(
                    "village",
                    "Kweebec village reaction & cast: cast <cx> <cz> <tx> <tz> | kiss [delay] |"
                            + " flee | trap <x> <z> | clear");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim();
            int i = in.toLowerCase(java.util.Locale.ROOT).indexOf("village");
            String rest = i < 0 ? "" : in.substring(i + 7).trim();
            org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd village " + rest);
                        VillageLife.command(world, store, at, rest, reply(ctx));
                    });
        }
    }

    static final class TameCmd extends AbstractPlayerCommand {
        TameCmd() {
            super(
                    "tame",
                    "Taming, Void Curing & Building: offer | marker | cure | sever | park | home |"
                            + " hearth | bonds");
            setAllowsExtraArguments(true);
        }

        @Override
        protected void execute(
                @Nonnull CommandContext ctx,
                @Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> ref,
                @Nonnull PlayerRef player,
                @Nonnull World world) {
            String in = ctx.getInputString().trim();
            int i = in.toLowerCase(java.util.Locale.ROOT).indexOf("tame");
            String rest = i < 0 ? "" : in.substring(i + 4).trim();
            String[] tok = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            String sub = tok.length == 0 ? "bonds" : tok[0].toLowerCase(java.util.Locale.ROOT);
            String arg1 = tok.length > 1 ? tok[1] : null;
            org.joml.Vector3d at = new org.joml.Vector3d(player.getTransform().getPosition());
            SafeExecutor.on(
                    world,
                    () -> {
                        TitanEngine.log("cmd tame " + rest);
                        TitanPart near = null;
                        double best = Double.POSITIVE_INFINITY;
                        for (TitanPart p : TitanEngine.parts) {
                            if (p.parent != null || p.walker == null || p.dying != null) continue;
                            if (arg1 != null
                                    && (sub.equals("park")
                                            || sub.equals("home")
                                            || sub.equals("hearth")
                                            || sub.equals("marker"))
                                    && !TitanTamingManager.titanId(p).equalsIgnoreCase(arg1))
                                continue;
                            double d = p.pos.distance(at);
                            if (d < best) {
                                best = d;
                                near = p;
                            }
                        }
                        switch (sub) {
                            case "offer" -> {
                                String item = arg1 != null ? arg1 : "Ingredient_Crystal_White";
                                reply(ctx)
                                        .accept(
                                                TitanTamingManager.offer(
                                                        world, near, player, item));
                            }
                            case "marker" ->
                                    reply(ctx)
                                            .accept(
                                                    TitanTamingManager.signalMarker(
                                                            world, player, at, arg1));
                            case "sever" -> {
                                if (near == null || !near.corrupted) {
                                    reply(ctx).accept("No Void-corrupted Titan nearby.");
                                    return;
                                }
                                TitanTamingManager.onVoidNodeBroken(world, near, at, player);
                                reply(ctx)
                                        .accept(
                                                TitanTamingManager.titanId(near)
                                                        + ": outer Void node severed ("
                                                        + TitanTamingManager.voidNodesRemaining(
                                                                near)
                                                        + " remaining).");
                            }
                            case "cure" -> {
                                String crystal =
                                        arg1 != null ? arg1 : "Titan_Purifying_Crystal_Primordial";
                                boolean[] consumed = {false};
                                reply(ctx)
                                        .accept(
                                                TitanTamingManager.tryCure(
                                                        world, near, player, crystal, consumed));
                            }
                            case "park" ->
                                    reply(ctx)
                                            .accept(
                                                    TitanTamingManager.requestPark(
                                                            world, near, player));
                            case "home" ->
                                    reply(ctx)
                                            .accept(
                                                    TitanTamingManager.setHome(
                                                            world, near, player, at));
                            case "hearth" ->
                                    reply(ctx)
                                            .accept(
                                                    TitanTamingManager.markHearth(
                                                            world, near, player, at));
                            case "release" ->
                                    reply(ctx)
                                            .accept(
                                                    TitanTamingManager.releaseBond(
                                                            world, player.getUuid(), arg1));
                            case "bonds" -> {
                                var list = TitanTamingManager.bondsOf(world, player.getUuid());
                                if (list.isEmpty()) {
                                    reply(ctx)
                                            .accept(
                                                    "No permanently bonded Titans yet (caps: 1"
                                                            + " Primordial, 1 Colossus, 2 Titan, 3"
                                                            + " Brute, 3 Elite).");
                                    return;
                                }
                                StringBuilder sb =
                                        new StringBuilder(
                                                "Bonded Titans (" + list.size() + "/10): ");
                                for (int k = 0; k < list.size(); k++) {
                                    TitanTamingManager.Bond b = list.get(k);
                                    if (k > 0) sb.append(", ");
                                    sb.append(b.titan)
                                            .append(" [")
                                            .append(b.type)
                                            .append("/")
                                            .append(b.cls)
                                            .append(b.livedIn ? ", Hearth" : "")
                                            .append("]");
                                }
                                reply(ctx).accept(sb.toString());
                            }
                            default ->
                                    reply(ctx)
                                            .accept(
                                                    "Usage: /titan tame"
                                                        + " <offer|marker|cure|sever|park|home|hearth|bonds>");
                        }
                    });
        }
    }
}
