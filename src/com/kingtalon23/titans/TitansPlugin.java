package com.kingtalon23.titans;

import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.TitanNatureConfig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.ProjectileManager;
import com.kingtalon23.titans.command.TitanCommand;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.gear.FlightReplay;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.gear.PilotSensor;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.persistence.RidingStateStore;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.DuneWake;
import com.kingtalon23.titans.wake.GlacierIce;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.RedwoodRoots;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TunnelNetwork;
import com.kingtalon23.titans.wake.VolcanoCrust;
import com.kingtalon23.titans.world.BaseProtectionRules;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.PlayerStructureTracker;
import com.kingtalon23.titans.world.WildTitanSpawner;

import java.nio.file.Path;

import javax.annotation.Nonnull;

public class TitansPlugin extends JavaPlugin {
    public TitansPlugin(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        Path dataDir = getDataDirectory();
        loadConfigurations(dataDir);
        registerCodecs();
        registerSystems();
        registerInputHandlers();
        registerCommands();
        TitanEngine.log(
                "loaded; /titan"
                    + " golem|bury|wake|walk|sprint|fight|attack|shake|reel|cost|mind|crunch|hook|wild|skill|follow|stop|skins|pose|kill|heal"
                    + " status|testlimb|lift|sway|hit|hp|class|cut|info|clear");
    }

    @Override
    protected void shutdown() {
        SafeExecutor.run(
                "shutdown",
                () -> {
                    PilotSensor.stop();
                    TitanHomeStore.stop();
                    ActiveTitanStore.stop();
                    WildTitanSpawner.stop();
                    TunnelNetwork.stop();
                    RidingStateStore.stop();
                    DuneWake.stop();
                    GlacierIce.stop();
                    RedwoodRoots.stop();
                    VolcanoCrust.stop();
                });
        PlayerClaimTracker.stop();
    }

    private void loadConfigurations(Path dataDir) {
        TitanHealthConfig.load();
        TitanSkin.loadAll();
        for (TitanSpecies species : TitanSpecies.all()) {
            species.load().run();
        }
        SleepingTitanManager.load();
        CameraQuakeEffects.load();
        FootstepCrushHandler.load();
        BurrowController.load();
        FootstepCrushHandler.settings(dataDir);
        GrappleRigController.load(dataDir);
        FlightReplay.load(dataDir);
        PilotSensor.start();
        MoveLibrary.load();
        CombatLearning.load();
        TitanMind.load();
        BaseProtectionRules.load();
        TitanNatureConfig.load();
        PlayerClaimTracker.settings(dataDir);
        WildTitanSpawner.load(dataDir);
        CameraQuakeEffects.settings(dataDir);
        CaveLife.load(dataDir);
    }

    private void registerCodecs() {
        getCodecRegistry(Interaction.CODEC)
                .register(
                        "Titan_Gear_Strike",
                        GrappleRigController.Strike.class,
                        GrappleRigController.Strike.CODEC);
    }

    private void registerSystems() {
        var entities = getEntityStoreRegistry();
        entities.registerSystem(new TitanEngine.Tick());
        entities.registerSystem(new TitanPartDamageHandler.OnDamage());
        entities.registerSystem(new TitanPartDamageHandler.OnBreak());
        entities.registerSystem(new TitanPartDamageHandler.OnAttack());
        entities.registerSystem(new PlayerClaimTracker.OnPlace());
        entities.registerSystem(new PlayerClaimTracker.OnBreak());
        entities.registerSystem(new PlayerClaimTracker.ClaimBed());
        entities.registerSystem(new RidingStateStore.Beds());
        entities.registerSystem(new ProjectileManager.OnLaunch());
        entities.registerSystem(new InteriorRoomManager.Safe());
        entities.registerSystem(new GrappleRigController.Tick());
        entities.registerSystem(new GrappleRigController.Keys());
        entities.registerSystem(new GrappleRigController.Soft());
        entities.registerSystem(new GrappleRigController.Swift());
        entities.registerSystem(new CaveLife.Tick());
        entities.registerSystem(new CaveLife.OnDamage());
        entities.registerSystem(new CaveLife.OnBreak());
        entities.registerSystem(new CaveLife.OnAttack());

        var chunks = getChunkStoreRegistry();
        chunks.registerSystem(new PlayerClaimTracker.Noted());
        chunks.registerSystem(new PlayerStructureTracker.Chests());
        chunks.registerSystem(new PlayerStructureTracker.Benches());
        chunks.registerSystem(new PlayerStructureTracker.Burns());
        chunks.registerSystem(new PlayerStructureTracker.Planted());
        chunks.registerSystem(new PlayerStructureTracker.Tilled());
        chunks.registerSystem(new PlayerStructureTracker.Grows());
    }

    private void registerInputHandlers() {
        var events = getEventRegistry();
        events.register(
                PlayerInputActionEvent.Started.class,
                GrappleRigController.BOOST,
                event -> SafeExecutor.run("key", () -> GrappleRigController.action(event)));
        events.register(
                PlayerInputActionEvent.Started.class,
                GrappleRigController.HOLD,
                event -> SafeExecutor.run("key", () -> GrappleRigController.holds(event, true)));
        events.register(
                PlayerInputActionEvent.Completed.class,
                GrappleRigController.HOLD,
                event -> SafeExecutor.run("key", () -> GrappleRigController.holds(event, false)));
        events.register(
                PlayerInputActionEvent.Canceled.class,
                GrappleRigController.HOLD,
                event -> SafeExecutor.run("key", () -> GrappleRigController.holds(event, false)));
    }

    private void registerCommands() {
        getCommandRegistry().registerCommand(new TitanCommand());
    }
}
