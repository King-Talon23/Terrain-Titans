package com.kingtalon23.titans.combat;

import static com.kingtalon23.titans.combat.CombatMoveSelector.*;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.asset.type.environment.config.Environment;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.EnvironmentSection;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.CaveLife;
import com.kingtalon23.titans.behavior.CombatLearning;
import com.kingtalon23.titans.behavior.HearingSensor;
import com.kingtalon23.titans.behavior.HuntDirective;
import com.kingtalon23.titans.behavior.LedgeNavigator;
import com.kingtalon23.titans.behavior.SensorySystem;
import com.kingtalon23.titans.behavior.TitanBehavior;
import com.kingtalon23.titans.behavior.TitanMind;
import com.kingtalon23.titans.behavior.TitanNatureConfig;
import com.kingtalon23.titans.behavior.VillageLife;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.body.TrajectoryArc;
import com.kingtalon23.titans.body.WhaleBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanTamingManager;
import com.kingtalon23.titans.gear.GrappleCablePhysics;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.DebrisPhysicsManager;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.physics.OverhangCollapseTracker;
import com.kingtalon23.titans.physics.TerrainImpactHandler;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.TunnelNetwork;
import com.kingtalon23.titans.world.BaseBoundaryGuard;
import com.kingtalon23.titans.world.BaseProtectionRules;
import com.kingtalon23.titans.world.ForestGroveScanner;
import com.kingtalon23.titans.world.HollowsEventManager;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.ToadLand;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class TitanCombatController {

    final World w;
    final TitanPart root;
    private final TitanBody k;
    final double s, strong;
    public boolean brain, tame;
    public boolean test;
    public final TitanMind mind;
    private final CombatTactics tactics;
    private boolean met;
    @Nullable private Vector3d there;
    private final TitanBehavior life;
    @Nullable private final HearingSensor ears;
    private final Set<PlayerRef> aloft = new HashSet<>();
    @Nullable private final HuntDirective hunt;
    private boolean obeys, walksFor;
    private double ordered;
    private boolean quiet;
    private TitanAttack action;

    @Nullable
    public TitanAttack strikes() {
        TitanAttack a = action;
        return a != null && !a.aborted() && a.striking() ? a : null;
    }

    private boolean hurts;
    @Nullable private TitanEngine.Meter meter;
    private String last = "";
    private boolean twice;
    private final Map<String, Double> ready = new HashMap<>();
    private final Set<Object> hit = new HashSet<>();
    private final Map<PlayerRef, Double> riding = new HashMap<>();
    private double time, pause, shakeAgain, digWait;
    private double corePulseCd, corePulseCharge;
    @Nullable private ThrownBoulder slab;
    private int stumbles;
    private final Vector3d speed = new Vector3d();
    @Nullable private Vector3d seen;
    private double[] wide = new double[2];
    private final Vector3d aim = new Vector3d();
    private String waiting;
    private double waitingFor;
    @Nullable private Vector3d waitAt;
    @Nullable private Vector3d playAt;
    @Nullable private Consumer<String> waitReply;

    private final java.util.ArrayDeque<QueuedOrder> orderQueue = new java.util.ArrayDeque<>();
    private static int slabs;
    private boolean made;
    private double nothing;
    private double after;
    private double looked;
    private final KinematicRig.Ground ground;
    private final SensorySystem senses;
    private boolean blind, knows;
    @Nullable private Vector3d lastSeen;
    @Nullable private SensorySystem.Clue clue;
    @Nullable private SensorySystem.Clue told;
    private double feelUntil, sense;
    private final Map<PlayerRef, Vector3d> onIt = new HashMap<>();

    private final Map<PlayerRef, TrajectoryArc> arcs = new HashMap<>();
    @Nullable private Object offWho;
    private int offStage;
    private double offAt = -99, offNext, offWalks;
    private boolean onGuest;
    private double guestLies;

    final BaseBoundaryGuard edge;

    private TitanCombatController(World w, TitanPart root) {
        this.w = w;
        this.root = root;
        k = root.walker;
        s = k.scale;
        strong = MoveLibrary.rule("class", root.className, 1);
        mind = new TitanMind(s, k.shape.seed);
        mind.log = t -> TitanEngine.log("MIND " + root.name + ": " + t);
        mind.words = k::mood;
        mind.idles = k::idles;
        life = k.life(mind, around(), k.shape.seed);
        if (!k.fights()) {
            mind.mayHurt = false;
            mind.shy = true;
        }
        tactics = new CombatTactics(mind, k.shape.seed, s);
        if (k.hunts()) {
            mind.shy = true;
            mind.timid = KinematicRig.clamp(1.25 - 1.5 * mind.temper.bold(), 0.1, 1.2);
        }
        ears = k.listens() ? new HearingSensor(k.scale, k.shape.seed) : null;
        if (root.corrupted) {
            mind.mild = false;
            mind.shy = false;
            mind.forced = true;
        } else if (TitanNatureConfig.peaceful(root)) {
            mind.mild = true;
            mind.preys = false;
        } else {
            mind.mild = k.mild();
        }
        if (ears != null && (root.corrupted || !TitanNatureConfig.peaceful(root))) {
            mind.preys = true;
            mind.shy = false;
        }
        hunt = k.hunts() ? new HuntDirective(k, life, mind, tactics, k.shape.seed) : null;
        home.set(root.pos);
        senses = new SensorySystem(s, new java.util.Random(TitanEngine.rng.nextLong()));
        edge =
                new BaseBoundaryGuard(
                        k,
                        k.shape.seed,
                        t -> TitanEngine.log("BASE " + root.name + ": " + t),
                        this::awayFrom,
                        at -> {
                            if (k.hunts()) return;
                            gesture("rise", at);
                            SafeExecutor.on(
                                    w,
                                    () ->
                                            SleepingTitanManager.effect(
                                                    w.getEntityStore().getStore(),
                                                    "roar",
                                                    new Vector3d(root.pos),
                                                    0.5,
                                                    s,
                                                    root.name,
                                                    root.className,
                                                    1,
                                                    root));
                        });
        java.util.Map<Long, Integer> mouths = TunnelNetwork.mouths(w);
        ground =
                (x, z, near) -> {
                    double up = k.climbs() * s + 4, down = up + 4;
                    return TunnelNetwork.over(
                            mouths,
                            TitanEngine.groundTop(
                                    w,
                                    (int) Math.floor(x),
                                    (int) Math.floor(z),
                                    (int) Math.ceil(near + up),
                                    (int) Math.floor(near - down)),
                            x,
                            z,
                            near,
                            up,
                            down);
                };
        k.onBumped =
                () ->
                        SafeExecutor.on(
                                w,
                                () ->
                                        SleepingTitanManager.effect(
                                                w.getEntityStore().getStore(),
                                                "thud",
                                                new Vector3d(root.pos),
                                                0.6,
                                                s,
                                                root.name,
                                                root.className,
                                                0.7,
                                                root));
    }

    public static boolean near(World w, double x, double z, double far) {
        for (TitanPart p : TitanEngine.parts)
            if (p.fight != null
                    && p.fight.w == w
                    && p.fight.action != null
                    && !p.fight.quiet
                    && Math.hypot(p.pos.x - x, p.pos.z - z) < far) return true;
        return false;
    }

    public static TitanCombatController of(World w, TitanPart root) {
        if (root.fight == null) root.fight = new TitanCombatController(w, root);
        return root.fight;
    }

    public static void clear() {
        rings.clear();
        SilkWebTrap.clear();
        WaterSwellWave.clear();
        EmberProjectile.clear();
        ToadLand.clear();
    }

    static void attack(World w, TitanPart root, String move, Consumer<String> reply) {
        attack(w, root, move, null, reply);
    }

    @Nullable
    private String asCue(String mv) {
        if (mv.startsWith("cue:")) return mv.substring(4);
        for (String c : k.cues().split(",")) if (c.trim().equalsIgnoreCase(mv)) return c.trim();
        return null;
    }

    public static void attack(
            World w,
            TitanPart root,
            String move,
            @Nullable Vector3d atSpot,
            Consumer<String> reply) {
        TitanCombatController f = of(w, root);
        if (!f.k.fights()) {
            reply.accept(
                    root.name + " does not strike yet; on cue (/titan do) it can: " + f.k.cues());
            return;
        }
        if (move.equals("clear") || move.equals("stop")) {
            f.orderQueue.clear();
            if (f.waiting != null) f.notStarted("cleared");
            reply.accept(root.name + ": cleared attack queue");
            return;
        }
        if (move.contains(",") || move.contains("+")) {
            String[] seq = move.split("[,+]");
            for (int i = 1; i < seq.length; i++) {
                String sub = seq[i].trim();
                if (!sub.isEmpty())
                    f.orderQueue.addLast(
                            new QueuedOrder(sub, atSpot == null ? null : new Vector3d(atSpot)));
            }
            move = seq[0].trim();
        }
        if ((f.action != null && !f.quiet) || f.waiting != null) {
            f.orderQueue.addLast(
                    new QueuedOrder(move, atSpot == null ? null : new Vector3d(atSpot)));
            f.ordered = f.time + 45;
            TitanEngine.log(
                    "FIGHT "
                            + root.name
                            + ": queued "
                            + move
                            + (atSpot == null
                                    ? ""
                                    : " at (" + (int) atSpot.x + "," + (int) atSpot.z + ")")
                            + " (queue="
                            + f.orderQueue.size()
                            + ")");
            reply.accept(root.name + ": queued " + move + " (queue=" + f.orderQueue.size() + ")");
            return;
        }
        String cue = f.asCue(move);
        if (cue != null) {
            f.cued(f.k.cueHolds());
            String said = f.k.cue(cue, atSpot != null ? atSpot : new Vector3d(root.pos));
            TitanEngine.log("FIGHT " + root.name + ": cue " + cue + " -> " + said);
            reply.accept(root.name + " cue " + cue + ": " + said);
            return;
        }
        f.waitAt = atSpot;
        if (move.equals("throw")) move = f.style();
        boolean made = f.k.madeUp().contains(move);
        if (!made && !f.k.moves().containsKey(move)) {
            reply.accept(
                    "unknown attack "
                            + move
                            + "; there is "
                            + f.k.moves().keySet()
                            + " and, made up from what it has left, any of "
                            + f.k.madeUp());
            return;
        }
        if (f.action != null && f.quiet) f.action.abort();
        String no =
                made || f.k.hunts() && move.equals("thrash") && !Double.isNaN(f.k.surface())
                        ? null
                        : f.k.cannot(f.k.moves().get(move));
        if (no != null) {
            TitanEngine.log("FIGHT " + root.name + ": " + move + " not started, " + no);
            reply.accept(root.name + " cannot " + move + ": " + no);
            return;
        }
        f.ordered = f.time + 45;
        f.life.stop();
        f.waitReply = reply;
        f.waiting = move;
        f.made = made;
        f.waitingFor =
                made
                        ? 45
                        : f.k.hunts()
                                ? move.equals("ambush")
                                        ? 150
                                        : Double.isNaN(f.k.surface()) ? 100 : 60
                                : 12;
        f.k.halt();
        root.following = null;
        reply.accept(
                root.name
                        + ": "
                        + move
                        + (atSpot != null
                                ? " at (" + (int) atSpot.x + "," + (int) atSpot.z + ")"
                                : f.k.head.alive()
                                        ? " at the nearest player, harmless"
                                        : " wherever it thinks somebody is (it cannot see),"
                                                + " harmless")
                        + (f.orderQueue.isEmpty()
                                ? ""
                                : " (+" + f.orderQueue.size() + " chained)"));
    }

    private String style() {
        Foe t =
                waitAt != null
                        ? Foe.guess(
                                new Vector3d(
                                        waitAt.x,
                                        Double.isNaN(waitAt.y) ? k.groundY() : waitAt.y,
                                        waitAt.z))
                        : target(foes(w.getEntityStore().getStore()), true, 9e9);
        double
                d =
                        t == null
                                ? 40
                                : Math.hypot(t.pos().x - k.centre().x, t.pos().z - k.centre().z)
                                        / s,
                best = 1e9;
        String pick = "throw.heave";
        for (MoveLibrary.Move m : k.moves().values()) {
            if (m.toss == null || k.cannot(m) != null) continue;
            double off =
                    Math.max(0, Math.max(m.near - d, d - m.far))
                            + 5 * TitanEngine.rng.nextDouble()
                            + (m.name.equals(last) ? 6 : 0);
            if (off < best) {
                best = off;
                pick = m.name;
            }
        }
        return pick;
    }

    public static void brain(World w, TitanPart root, boolean on, Consumer<String> reply) {
        TitanCombatController f = of(w, root);
        f.brain = on;
        f.tame = !on;
        f.test = false;
        f.mind.forced = on;
        f.mind.mayHurt = on;
        f.pause = 1.5;
        f.obeys = f.walksFor = false;
        f.ordered = 0;
        if (!on) f.mind.set(TitanMind.Feeling.ANGRY, 0);
        if (on) root.following = null;
        else {
            f.k.halt();
            f.k.faceWithin = 35;
        }
        TitanEngine.log("FIGHT " + root.name + " " + (on ? "on" : "off"));
        reply.accept(
                root.name
                        + (on
                                ? " fights players in survival within "
                                        + (int) MoveLibrary.rule("brain", "range", 80)
                                        + " blocks"
                                : " hurts nobody any more; it still looks and warns"));
    }

    public static void auto(World w, TitanPart root, Consumer<String> reply) {
        TitanCombatController f = of(w, root);
        f.brain = f.tame = f.mind.forced = f.test = false;
        f.mind.mayHurt = true;
        f.free(true);
        TitanEngine.log("FIGHT " + root.name + " as it feels");
        reply.accept(root.name + " fights when it feels like it");
    }

    public static void mind(
            World w,
            TitanPart root,
            @Nullable String what,
            @Nullable Float to,
            Consumer<String> reply) {
        TitanCombatController f = of(w, root);
        if (what != null) {
            if (what.equalsIgnoreCase("sleep")) {
                if (root.walker.shape.kind.winds()) {
                    f.free(true);
                    String m = root.name + " " + root.walker.cue("sleep", null);
                    reply.accept(m);
                    return;
                }
                if (root.bed == null) {
                    reply.accept(
                            root.name
                                    + " has no bed: only one that came out of the ground goes back"
                                    + " into it");
                    return;
                }
                f.free(true);
                f.sleepy = true;
                f.toBed = false;
                f.mind.soothe();
                reply.accept(
                        root.name
                                + " goes back to its bed now and digs itself in, whoever is near");
                return;
            }
            if (what.equalsIgnoreCase("hide")
                    || what.equalsIgnoreCase("rest")
                    || what.equalsIgnoreCase("up")) {
                boolean up = what.equalsIgnoreCase("up");
                f.free(true);
                f.mind.told(
                        up ? TitanMind.Want.WANDER : TitanMind.Want.REST,
                        up ? 30 : to != null && to > 1 ? to : 600);
                reply.accept(
                        root.name
                                + (up
                                        ? " gets up and goes about"
                                        : " looks for a place to lie down and stays there for ten"
                                                + " minutes, whoever is near, unless somebody hurts"
                                                + " it or /titan mind "
                                                + root.name.substring(0, root.name.indexOf('.'))
                                                + " up"));
                return;
            }
            if (what.equalsIgnoreCase("on") || what.equalsIgnoreCase("off"))
                f.free(what.equalsIgnoreCase("on"));
            else
                try {
                    f.mind.set(
                            TitanMind.Feeling.valueOf(what.toUpperCase(java.util.Locale.ROOT)),
                            to == null ? 1 : to);
                } catch (IllegalArgumentException e) {
                    reply.accept(
                            "say on, off, hide, up, sleep or one of curious, wary, angry, afraid,"
                                    + " tired");
                    return;
                }
        }
        String m = root.name + " " + f.mindStatus();
        TitanEngine.log("MIND " + m);
        reply.accept(m);
    }

    public String status() {
        return (brain
                        ? "fighting"
                        : tame
                                ? "peaceful"
                                : lives()
                                        ? "lives: "
                                                + (life.now.isEmpty()
                                                        ? k.mood(mind.want)
                                                        : life.now)
                                        : "under orders")
                + (k.head.alive() ? "" : ", blind")
                + (action == null
                        ? ""
                        : ", " + action.move.name + String.format(" at %.1f s", action.t))
                + (slab == null ? "" : ", holds a boulder");
    }

    public void tick(Store<EntityStore> es, double dt) {
        time += dt;
        pause -= dt;
        if (k.held) return;
        if (!thrown.isEmpty()) thrown.removeIf(java.util.function.BooleanSupplier::getAsBoolean);
        if (stumbles != k.learn.stumbles) {
            stumbles = k.learn.stumbles;
            mind.lostLimb();
            stumble(es);
        }
        if (walksFor && !k.hasGoal) {
            walksFor = false;
            ordered = time + 20;
        }
        if (k.asleep()) {
            slumbers(es, dt);
            return;
        }
        if (TitanTamingManager.isStunned(root) || TitanTamingManager.isCuring(root)) {
            if (action != null) action.abort();
            k.halt();
            return;
        }
        if (wokeBy != null) {
            PlayerRef by = wokeBy;
            wokeBy = null;
            if (by.getReference() != null
                    && by.getReference().isValid()
                    && by.getReference().getStore() == es
                    && (test || !creative(es, by.getReference()))) woken(w, root, by);
        }
        boolean lives = lives();
        if (action == null && waiting == null && !brain && !lives && k.head.alive() && !blind)
            return;
        List<Foe> all = foes(es);
        eyes(all, dt);
        carries(all, dt);
        swings(all);
        if (onGuest) liesOn(all, dt);
        if (lives) feels(es, all, dt);
        boolean fights =
                !sleepy
                        && (brain
                                || (root.corrupted && HollowsEventManager.isFinalHunt(w))
                                || lives && mind.want == TitanMind.Want.HURT);
        boolean angry =
                brain || mind.want == TitanMind.Want.HURT || mind.want == TitanMind.Want.SEARCH;
        if (!angry) tactics.rests();
        mind.striking = action != null && hurts && !quiet && !action.aborted();
        if (action == null && waiting == null && !fights && !lives) return;
        if (action != null) {
            if (quiet
                    && !action.aborted()
                    && mind.breaksOff(
                            action.move.name, fights && !edge.busy(), startled, inFight)) {
                TitanEngine.log("MIND " + root.name + ": breaks off its " + action.move.name);
                action.abort();
            }
            startled = false;
            play(es, all, dt);
            return;
        }
        startled = false;
        k.brisk = 1;
        if (k.learn.stumbling()) return;
        if (fetching != null) {
            fetches(all, dt);
            return;
        }
        if (!k.fights()) {
            if (lives) life.tick(dt);
            return;
        }
        if (k.ban != null && waiting == null && !k.ban.none()) {
            boolean hollows = root.corrupted && HollowsEventManager.isFinalHunt(w);
            Foe prey =
                    !fights
                            ? null
                            : (brain || hollows)
                                    ? nearest(
                                            all,
                                            false,
                                            hollows
                                                    ? 9999
                                                    : MoveLibrary.rule("brain", "range", 80)
                                                            * Math.max(1, s))
                                    : known(all, mind.about);
            boolean
                    in =
                            prey != null
                                    && (sheltered(prey)
                                            || k.ban.far(prey.pos().x, prey.pos().z) < 0),
                    shot = false;
            for (Foe f : all) {
                TitanMind.Known a = f.creative() ? null : mind.known(f.who());
                if (a != null
                        && mind.since(a.hurt) < 0.5
                        && k.ban.far(f.pos().x, f.pos().z) < 0
                        && touch(f) == TitanMind.Touch.NONE) {
                    prey = f;
                    in = shot = true;
                }
            }
            if (prey != null && !in && edge.shut()) {
                edge.open();
                nothing = 0;
            }
            if (in) {
                nothing = 0;
                if (prey.who() != null) mind.leaves(prey.who());
                mind.soothe();
                fights = false;
            }
            if (edge.tick(in ? prey.pos() : null, shot, dt)) {
                life.stop();
                if (hunt != null) hunt.stop();
                life.now = edge.now();
                return;
            }
        } else if (edge.busy()) edge.stop();
        if (hunt != null) {
            hunts(es, all, dt, fights);
            return;
        }
        if (waiting != null || fights) stands(dt);
        if (waiting != null) {
            Foe t =
                    waitAt != null
                            ? Foe.guess(
                                    new Vector3d(
                                            waitAt.x,
                                            Double.isNaN(waitAt.y) ? k.groundY() : waitAt.y,
                                            waitAt.z))
                            : target(all, true, 9e9);
            if (made) {
                waitMade(all, t, dt);
                return;
            }
            if (t == null || (waitingFor -= dt) < 0) {
                waitAt = null;
                notStarted(t == null ? "nobody here" : "it does not stand still: " + k.stance());
                return;
            }
            k.plant();
            if (k.standing() || (k instanceof BipedalWalker wk && wk.readyToStrike())) {
                String m = waiting;
                Vector3d spot = waitAt;
                waiting = null;
                waitAt = null;
                started(m);
                playAt = spot;
                start(k.moves().get(m), t, false);
            }
            return;
        }
        if (reachesForWound()) return;
        if (root.corrupted && SleepingTitanManager.clock % 6 == 0) {
            SafeExecutor.on(w, () -> TitanTamingManager.tickVoidBeacons(w, es, root, s));
        }
        if (!fights) {
            if (!getsOff(all, dt) && !goesToBed(all, dt) && !feints(all)) life.tick(dt);
            return;
        }
        life.stop();
        if (blind) {
            feel(all);
            return;
        }
        boolean hollowsHunt = root.corrupted && HollowsEventManager.isFinalHunt(w);
        double range = hollowsHunt ? 9999 : MoveLibrary.rule("brain", "range", 80) * Math.max(1, s);
        Foe t = brain || hollowsHunt ? null : known(all, mind.about);
        if (t == null && (brain || hollowsHunt))
            t =
                    nearest(
                            all,
                            false,
                            after > time || hollowsHunt
                                    ? MoveLibrary.rule("brain", "keeps", 2) * range
                                    : range);
        if (t == null) {
            if (k.hasGoal) k.halt();
            return;
        }
        if (t.pos().distance(k.centre().x, k.groundY(), k.centre().z) < range) after = time + 30;
        double d = Math.hypot(t.pos().x - k.centre().x, t.pos().z - k.centre().z);
        Foe rider = null;
        for (Foe f : all)
            if (!f.creative() && on(f) != null) {
                if (riding.merge(f.who(), dt, Double::sum)
                        > MoveLibrary.rule("brain", "riderSeconds", 1.5)) rider = f;
            } else riding.remove(f.who());
        tickCorePulse(es, all, dt);
        k.faceWithin = 22;
        k.brisk =
                KinematicRig.lerp(
                        1.2,
                        TitanMind.n("fight", "turnsAngry", 1.7),
                        mind.get(TitanMind.Feeling.ANGRY));
        k.hasLook = true;
        k.look.set(t.pos()).add(0, 1.4, 0);
        k.low = pause > 0.6 && d < 34 * s ? 0.8 * tactics.heavy : 0;
        if (pause > 0) {
            if (d > 34 * s && tactics.heavy < 0.5) {
                nothing = 0;
                come(t, d);
            }
            return;
        }
        TitanMind.Touch how = touch(t);
        if (how == TitanMind.Touch.ON || how == TitanMind.Touch.IN) {
            rids(t, how, dt);
            return;
        }
        if (how == TitanMind.Touch.TIED && offWalks > time) return;
        think(t, d, rider);
    }

    @Nullable private PlayerRef wokeBy;
    private final Map<Object, Double> perched = new HashMap<>();
    private double listens;
    private boolean restless;

    private void slumbers(Store<EntityStore> es, double dt) {
        life.now = k.posture();
        if ((listens -= dt) > 0) return;
        listens = 0.33;
        if (!k.sleeping()) {
            if (wokeBy != null
                    && wokeBy.getTransform() != null
                    && wokeBy.getReference() != null
                    && wokeBy.getReference().isValid()
                    && wokeBy.getReference().getStore() == es)
                k.rouse(new Vector3d(wokeBy.getTransform().getPosition()));
            return;
        }
        if (waiting != null || brain) {
            wakes(null, "it is told to fight");
            return;
        }
        SleepingTitanManager.Nearby n =
                SleepingTitanManager.nearest(w, es, k, root.className, mind.temper);
        if (k.ban != null && !k.open(k.centre().x, k.centre().z)) {
            k.stirs(0);
            return;
        }
        if (!k.wakesNear()) {
            for (Foe f : foes(es)) {
                if (!f.creative()) {
                    String why = k.wakesAt(f.pos(), on(f) != null);
                    if (why != null) {
                        wakes(f.who(), f.name() + " " + why);
                        return;
                    }
                }
                if (f.creative() || on(f) == null && !k.feels(f.pos())) {
                    perched.remove(f.who());
                    continue;
                }
                double may = k.bears(f.pos());
                if (may <= 0) {
                    wakes(f.who(), f.name() + " climbed on it");
                    return;
                }
                if (perched.merge(f.who(), 0.33, Double::sum) > may) {
                    wakes(
                            f.who(),
                            String.format(
                                    "%s stood %.0f seconds where it feels them", f.name(), may));
                    return;
                }
                if (Double.isInfinite(may)) perched.remove(f.who());
            }
        } else if (n.who() != null && n.far() < n.wakes()) {
            wakes(
                    n.who(),
                    String.format(
                            "%s came near (stirs at %.0f, wakes at %.0f blocks)",
                            n.who().getUsername(), n.stirs(), n.wakes()));
            return;
        }
        boolean now = n.who() != null && n.far() < n.stirs() * (restless ? 1.1 : 1);
        if (now != restless) {
            restless = now;
            TitanEngine.log(
                    "sleep "
                            + root.name
                            + ": "
                            + (now
                                    ? "stirs, " + n.who().getUsername() + " is near"
                                    : "settles again, nobody near"));
        }
        k.stirs(
                now
                        ? Math.max(
                                0.15,
                                1 - (n.far() - n.wakes()) / Math.max(1, n.stirs() - n.wakes()))
                        : 0);
    }

    public void wakes(@Nullable PlayerRef who, String why) {
        if (!k.sleeping()) return;
        Vector3d at = null;
        if (who == null) {
            double best = 400;
            for (PlayerRef r : w.getPlayerRefs())
                if (r.getTransform() != null && k.off(r.getTransform().getPosition()) < best) {
                    best = k.off(r.getTransform().getPosition());
                    who = r;
                }
        }
        if (who != null && who.getTransform() != null)
            at = new Vector3d(who.getTransform().getPosition());
        wokeBy = who;
        restless = false;
        TitanEngine.log(
                "sleep "
                        + root.name
                        + ": wakes, "
                        + why
                        + (at == null ? "" : ", at " + TitanEngine.formatVector(at)));
        k.rouse(at);
        Vector3d c = k.erupts();
        if (c != null) SafeExecutor.on(w, () -> erupts(c));
    }

    private final Map<Object, Vector3d[]> ways = new HashMap<>();

    private Vector3d moves(Foe f, double dt) {
        if (f.who() == null) return new Vector3d();
        Vector3d[] a =
                ways.computeIfAbsent(
                        f.who(), q -> new Vector3d[] {new Vector3d(f.pos()), new Vector3d()});
        if (a[0].distance(f.pos()) > 5) a[1].zero();
        else a[1].lerp(new Vector3d(f.pos()).sub(a[0]).div(dt), 0.15);
        a[0].set(f.pos());
        return a[1];
    }

    private void hunts(Store<EntityStore> es, List<Foe> all, double dt, boolean fights) {
        ways.keySet().removeIf(p -> all.stream().noneMatch(f -> f.who() == p));
        if (waiting != null) {
            Foe t =
                    waitAt != null
                            ? Foe.guess(
                                    new Vector3d(
                                            waitAt.x,
                                            Double.isNaN(waitAt.y) ? k.groundY() : waitAt.y,
                                            waitAt.z))
                            : target(all, true, 9e9);
            MoveLibrary.Move m = k.moves().get(waiting);
            if (t == null || m == null || (waitingFor -= dt) < 0) {
                waitAt = null;
                notStarted(
                        t == null
                                ? "nobody here"
                                : "it never got the chance: "
                                        + life.now
                                        + ", "
                                        + (m != null && k.cannot(m) != null
                                                ? k.cannot(m)
                                                : k.stance()));
                return;
            }
            boolean explicitAirOrder =
                    waitAt != null
                            && k instanceof FlyingBody fl
                            && fl.flies()
                            && !fl.leaving()
                            && m.with("flies", 0) > 0
                            && k.cannot(m) == null
                            && (fl.centre().y - t.pos().y) > 10 * s
                            && Math.hypot(t.pos().x - fl.centre().x, t.pos().z - fl.centre().z)
                                    > 16 * s;
            if (explicitAirOrder || hunt.told(m, t.pos(), moves(t, dt), dt)) {
                Vector3d spot = waitAt;
                waiting = null;
                waitAt = null;
                started(m.name);
                playAt = spot;
                start(m, t, false);
            }
            return;
        }
        if (!fights) {
            hunt.stop();
            if (getsRid(all, dt) || feints(all)) return;
            life.tick(dt);
            MoveLibrary.Move m = k.moves().get(k.lurking());
            Foe t =
                    life.lurks && m != null
                            ? nearest(
                                    all,
                                    false,
                                    1.5 * MoveLibrary.rule("brain", "range", 80) * Math.max(1, s))
                            : null;
            if (t != null && k.fits(m, t.pos(), moves(t, dt))) {
                mind.set(
                        TitanMind.Feeling.ANGRY, Math.max(0.62, mind.get(TitanMind.Feeling.ANGRY)));
                TitanEngine.log(
                        "MIND "
                                + root.name
                                + ": "
                                + t.name()
                                + " has come near enough to where it lies");
                start(m, t, true);
            }
            return;
        }
        if (blind) {
            clue = senses.best(time);
            Vector3d at = clue == null ? null : clue.place();
            if (at == null) {
                hunt.stop();
                life.tick(dt);
                return;
            }
            if (told == null || told.kind != clue.kind || clue.since - told.since > 2) {
                told = clue;
                TitanEngine.log(
                        String.format(
                                "BLIND %s: %s, %.1f s ago, at %s%s",
                                root.name,
                                clue.kind.what,
                                clue.age(time),
                                TitanEngine.formatVector(at),
                                truth(all, at)));
            }
            MoveLibrary.Move m =
                    pause > 0
                            ? null
                            : hunt.wants(
                                    at,
                                    new Vector3d(),
                                    clue.body,
                                    false,
                                    false,
                                    last,
                                    n -> ready.getOrDefault(n, 0.0) <= time,
                                    dt);
            if (m != null) {
                start(m, Foe.guess(at), true);
                senses.used(clue);
            } else if (hunt.next == null && !clue.body) life.hunt("", at, new Vector3d(), dt);
            return;
        }
        Foe t = brain ? null : known(all, mind.about);
        if (t == null && brain)
            t =
                    nearest(
                            all,
                            false,
                            MoveLibrary.rule("brain", "keeps", 2)
                                    * MoveLibrary.rule("brain", "range", 80)
                                    * Math.max(1, s));
        if (t == null) {
            hunt.stop();
            life.tick(dt);
            return;
        }
        TitanMind.Touch how = touch(t);
        Vector3d v = moves(t, dt);
        if (ears != null && !brain && how == TitanMind.Touch.NONE) {
            Foe g = feels(t);
            if (g == null) {
                hunt.stop();
                life.tick(dt);
                return;
            }
            if (ears.quiet(t.who(), time) > 0.6) v = new Vector3d();
            t = g;
            if (ears.quiet(t.who(), time) > HearingSensor.doubts()) {
                hunt.stop();
                life.hunt("", t.pos(), v, dt);
                return;
            }
        }
        if (pause > 0) {
            hunt.stop();
            life.hunt("", t.pos(), v, dt);
            return;
        }
        MoveLibrary.Move m =
                hunt.wants(
                        t.pos(),
                        v,
                        how == TitanMind.Touch.ON || how == TitanMind.Touch.IN,
                        how == TitanMind.Touch.TIED,
                        false,
                        last,
                        n -> ready.getOrDefault(n, 0.0) <= time,
                        dt);
        if (m != null) start(m, t, true);
        else if (hunt.next == null) life.hunt("", t.pos(), v, dt);
    }

    @Nullable
    private Foe feels(Foe t) {
        Vector3d g = t.who() == null ? null : ears.guess(t.who(), time);
        if (g == null) return null;
        double h = ground.top(g.x, g.z, g.y + 1);
        if (!Double.isNaN(h) && Math.abs(h - g.y) < 24 * s) g.y = h;
        return t.at(g);
    }

    private boolean getsRid(List<Foe> all, double dt) {
        if (mind.want != TitanMind.Want.OFF || mind.about == null) return false;
        Foe t = null;
        for (Foe f : all) if (f.who() == mind.about.id) t = f;
        TitanMind.Touch how = t == null ? TitanMind.Touch.NONE : touch(t);
        if (how == TitanMind.Touch.NONE) return false;
        if (t.who() != offWho || time - offAt > 20) {
            offWho = t.who();
            offStage = 0;
            offNext = time + 3 * Math.sqrt(s);
        }
        offAt = time;
        if (offNext > time || pause > 0 || t.creative() && offStage > 1) return false;
        MoveLibrary.Move m =
                hunt.wants(
                        t.pos(),
                        moves(t, dt),
                        how != TitanMind.Touch.TIED,
                        how == TitanMind.Touch.TIED,
                        true,
                        last,
                        n -> ready.getOrDefault(n, 0.0) <= time,
                        dt);
        if (m == null) return hunt.next != null;
        offStage++;
        offNext =
                time
                        + TitanMind.n("off", "between", 1.4)
                                * 2.5
                                * Math.sqrt(s)
                                * KinematicRig.lerp(0.7, 1.4, mind.temper.patient());
        TitanEngine.log(
                String.format(
                        "OFF %s: %s is %s, %s (angry %.2f)",
                        root.name,
                        t.name(),
                        how == TitanMind.Touch.TIED ? "tied to it" : "on it",
                        m.name,
                        mind.get(TitanMind.Feeling.ANGRY)));
        start(m, t, false);
        return true;
    }

    private void current(Store<EntityStore> es, List<Foe> all, TitanAttack a, double dt) {
        if (!hurts || (flowWait -= dt) > 0) return;
        flowWait = 0.13;
        for (Foe f : all) {
            if (f.creative() || f.pos().y > k.surface() + 0.5 || touch(f) != TitanMind.Touch.NONE)
                continue;
            double v = a.flows(new Vector3d(f.pos()).add(0, 0.9, 0));
            if (v < 1) continue;
            Vector3d way = away(f.pos(), a.from(), v);
            if (drifted.add(f.who()))
                TitanEngine.log(
                        String.format(
                                "ATTACK %s: what its %s sets in motion takes %s along, %.1f"
                                        + " blocks/s",
                                root.name, a.move.name, f.name(), v));
            shove(w, es, f.ref(), way.add(0, a.move.with("lift", 0.12) * v, 0));
        }
    }

    private final Set<PlayerRef> drifted = new HashSet<>();
    private double flowWait;

    private void rubs(Store<EntityStore> es, List<Foe> all, double dt) {
        if ((shakeAgain -= dt) > 0) return;
        shakeAgain = 0.9;
        for (Foe f : all) {
            if (InteriorRoomManager.inside(f.who())) {
                Vector3d out = InteriorRoomManager.exitDirection(f.who(), f.pos());
                if (out == null) out = away(f.pos(), k.middle(), 1);
                Vector3d shoveVec =
                        new Vector3d(out)
                                .mul(Math.max(14.0, knock(action.move.name) * 0.9))
                                .add(0, 4.5, 0);
                hurt(es, f, "shake_inside", shoveVec, hurts);
            } else if (on(f) != null) {
                hurt(
                        es,
                        f,
                        action.move.name,
                        away(f.pos(), k.centre(), knock(action.move.name)),
                        hurts);
            }
        }
    }

    private TitanMind.Touch touch(Foe f) {
        if (f.who() == null) return TitanMind.Touch.NONE;
        if (InteriorRoomManager.inside(f.who()) && f.pos().distance(k.middle()) < 25 * s)
            return TitanMind.Touch.IN;
        double[] c = carried.get(f.who());
        if (c == null || c[0] < TitanMind.n("off", "carried", 1)) return TitanMind.Touch.NONE;
        return on(f) != null
                ? TitanMind.Touch.ON
                : hangs(f) ? TitanMind.Touch.TIED : TitanMind.Touch.NONE;
    }

    private boolean hangs(Foe f) {
        return !f.onGround() && GrappleRigController.hangsOn(f.who().getUuid(), root) != null;
    }

    private final Map<PlayerRef, double[]> carried = new HashMap<>();

    private void carries(List<Foe> all, double dt) {
        for (Foe f : all) {
            boolean now = f.who() != null && (on(f) != null || hangs(f));
            double[] c =
                    now
                            ? carried.computeIfAbsent(f.who(), q -> new double[2])
                            : carried.get(f.who());
            if (c == null) continue;
            if (now) {
                c[0] += dt;
                c[1] = 0;
            } else if ((c[1] += dt) > 0.8) carried.remove(f.who());
        }
        if (!carried.isEmpty())
            carried.keySet().removeIf(p -> all.stream().noneMatch(f -> f.who() == p));
    }

    @Nullable
    TitanPart on(Foe f) {
        TitanPart p = CameraQuakeEffects.ridden(root, f.pos());
        if (p == null) return null;
        for (int i = 0; i < 5; i++)
            for (double down : new double[] {0.1, 0.7})
                if (TitanEngine.isSolid(
                        TitanEngine.worldBlock(
                                w,
                                (int) Math.floor(f.pos().x + (i == 1 ? 0.3 : i == 2 ? -0.3 : 0)),
                                (int) Math.floor(f.pos().y - down),
                                (int) Math.floor(f.pos().z + (i == 3 ? 0.3 : i == 4 ? -0.3 : 0)))))
                    return null;
        return p;
    }

    private void swings(List<Foe> all) {
        for (Foe f : all) {
            boolean now =
                    f.who() != null
                            && GrappleRigController.hooked(f.who().getUuid())
                            && !f.onGround();
            TrajectoryArc a =
                    now
                            ? arcs.computeIfAbsent(f.who(), q -> new TrajectoryArc())
                            : arcs.get(f.who());
            if (a == null) continue;
            if (now) a.seen = time;
            if (time - a.seen > 1.2 || f.onGround() && time - a.seen > 0.2) arcs.remove(f.who());
            else a.add(f.pos());
        }
        if (!arcs.isEmpty()) arcs.keySet().removeIf(p -> all.stream().noneMatch(f -> f.who() == p));
    }

    private Vector3d meets(Foe t, double seconds) {
        TrajectoryArc a = t.who() == null ? null : arcs.get(t.who());
        return (a == null
                        ? new Vector3d(t.pos())
                        : a.ahead(
                                seconds,
                                TitanMind.n("air", "late", 0.25),
                                TitanMind.n("air", "most", 3.5)))
                .add(0, 0.9, 0);
    }

    private void watches(Foe t) {
        if (t.pos().distance(k.head.pos) > 5 * s) {
            k.hasLook = true;
            k.look.set(t.pos()).add(0, 1, 0);
        } else k.hasLook = false;
    }

    @Nullable
    private record Grip(TitanPart on, Vector3d in, ImprovisedAttacks.Slap with) {}

    @Nullable
    private Grip grip(Foe t, TitanMind.Touch how) {
        TitanPart on = how == TitanMind.Touch.IN ? null : on(t);
        if (how == TitanMind.Touch.IN)
            for (TitanPart p : TitanEngine.parts)
                if (p.room != null && TitanEngine.root(p) == root) on = p;
        if (on == null) return null;
        Vector3d in =
                on.rot.transformInverse(
                        new Vector3d(t.pos())
                                .add(0, how == TitanMind.Touch.IN ? 1.5 : 0.5, 0)
                                .sub(on.pos));
        if (how == TitanMind.Touch.IN) {
            in.x *= 0.5;
            in.z = TitanMind.n("off", "chest", 7.5) * s;
        }
        Vector3d at = spot(on, in);
        if (at == null) return null;
        ImprovisedAttacks.Slap best = null;
        for (ImprovisedAttacks.Slap q : k.slaps(at, on.name, TitanEngine.rng))
            if (q.on() != null && q.on().end == null && q.on().upper.name.equals(on.name)) continue;
            else if (best == null
                    || q.plan().limb().upper.pos.distance(at)
                            < best.plan().limb().upper.pos.distance(at)) best = q;
        return best == null ? null : new Grip(on, in, best);
    }

    private void hand(
            Foe t,
            TitanMind.Touch how,
            Grip g,
            ImprovisedAttacks.Slap with,
            boolean gentle,
            boolean hurts) {
        if (with.plan().name().equals("slap"))
            with.plan().move().lock =
                    TitanMind.n("off", "locks", 0.55) * with.plan().move().strikeTo;
        start(with.plan(), t, hurts, with);
        TitanAttack a = action;
        if (a == null) return;
        Vector3d in = new Vector3d(g.in), at = new Vector3d(a.target);
        PlayerRef who = t.who();
        a.self =
                () -> {
                    if (how == TitanMind.Touch.ON
                            && !a.locked
                            && who != null
                            && who.getTransform() != null
                            && g.on.grid != null) {
                        Vector3d now =
                                g.on.rot.transformInverse(
                                        new Vector3d(who.getTransform().getPosition())
                                                .add(0, 0.5, 0)
                                                .sub(g.on.pos));
                        if (now.distance(in) < 3 * s) in.set(now);
                    }
                    Vector3d v = spot(g.on, in);
                    return v == null ? at : at.set(v);
                };
        a.outward.set(with.outward());
        a.on = with.on();
        if (gentle) quiet = true;
    }

    private void gesture(String name, Vector3d at) {
        MoveLibrary.Move m = MoveLibrary.gestures.get(name);
        if (m == null || !k.standing() || k.cannot(m) != null) return;
        hit.clear();
        digWait = shakeAgain = 0;
        wide = new double[2];
        speed.set(0);
        seen = null;
        hurts = false;
        quiet = true;
        last = name;
        action = k.start(m, at);
        action.event = this::event;
    }

    private boolean getsOff(List<Foe> all, double dt) {
        if (mind.want != TitanMind.Want.OFF || mind.about == null) return false;
        Foe t = null;
        for (Foe f : all) if (f.who() == mind.about.id) t = f;
        if (t == null) return false;
        if (blind) {
            clue = senses.best(time);
            if (clue == null || !clue.body || pause > 0) return false;
            life.stop();
            feel(all);
            return true;
        }
        TitanMind.Touch how = touch(t);
        if (how == TitanMind.Touch.NONE) {
            life.stop();
            life.now = "looks after them";
            if (offWalks <= time) {
                watches(t);
                if (k.hasGoal) k.halt();
            }
            return true;
        }
        if (t.who() != offWho || time - offAt > 20) {
            offWho = t.who();
            offStage = 0;
            offNext = 0;
        }
        offAt = time;
        life.stop();
        life.now =
                "somebody is "
                        + (how == TitanMind.Touch.IN
                                ? "inside it"
                                : how == TitanMind.Touch.ON ? "on it" : "pulling at it");
        if (offWalks > time) return true;
        k.faceWithin = 35;
        k.low = 0;
        k.brisk = 1.2;
        k.sprint = false;
        watches(t);
        if (k.hasGoal) k.halt();
        if (offNext > time || pause > 0) return true;
        if (!k.ready()) {
            k.plant();
            return true;
        }
        offNext =
                time
                        + TitanMind.n("off", "between", 1.4)
                                * Math.sqrt(s)
                                * KinematicRig.lerp(0.7, 1.4, mind.temper.patient());
        int stage = offStage++;
        Foe f = t;
        boolean hurts = mind.mayHurt && !t.creative();
        String did = null;
        if (stage == 0) {
            if (how == TitanMind.Touch.IN) {
                Grip g = grip(t, how);
                if (g != null) {
                    hand(f, how, g, ImprovisedAttacks.touch(g.with), true, false);
                    did = "lays a hand on its chest";
                }
            }
            if (did == null) {
                k.reflex.glance(new Vector3d(t.pos()), 1.5);
                if (how == TitanMind.Touch.ON) gesture("peer", t.pos());
                did = "looks for them";
            }
        } else if (t.creative()) {
            Grip g = how == TitanMind.Touch.ON && stage < 3 ? grip(t, how) : null;
            if (g == null) return true;
            hand(f, how, g, ImprovisedAttacks.brush(g.with), true, false);
            did = "wipes at them";
        } else if (how == TitanMind.Touch.TIED) {
            if (stage % 3 == 1 && !k.air("shield", meets(t, 0.4), TitanEngine.rng).isEmpty()) {
                start(k.air("shield", meets(t, 0.4), TitanEngine.rng).get(0), f, false, null);
                quiet = true;
                did = "holds a palm against them";
            } else if (stage % 3 != 0 && shakes(f, hurts)) did = "shakes itself";
            else if (stepsAway(t)) did = "goes away from them";
        } else {
            Grip g = grip(t, how);
            if (how == TitanMind.Touch.IN && g != null && stage % 4 != 2 && stage % 4 != 0) {
                hand(f, how, g, g.with, false, false);
                did = "claws at its own chest";
            } else if (how == TitanMind.Touch.IN && stage % 4 == 0 && throwsDown(f))
                did = "throws itself on its front";
            else if (how == TitanMind.Touch.ON
                    && g != null
                    && stage % (g.with.on() == null ? 3 : 2) != 0) {
                hand(f, how, g, ImprovisedAttacks.brush(g.with), true, hurts);
                did = "wipes at them";
            }
            if (did == null && shakes(f, hurts)) did = "shakes itself";
            if (did == null && how == TitanMind.Touch.ON && g != null) {
                hand(f, how, g, ImprovisedAttacks.brush(g.with), true, hurts);
                did = "wipes at them";
            }
            if (did == null) {
                ImprovisedAttacks.Plan p = body(t);
                if (p != null) {
                    start(p, f, hurts, null);
                    did = p.name() + "s";
                } else if (stepsAway(t)) did = "walks about with them";
            }
        }
        if (did != null)
            TitanEngine.log(
                    String.format(
                            "OFF %s: %s is %s, it %s (angry %.2f)",
                            root.name,
                            t.name(),
                            how == TitanMind.Touch.IN
                                    ? "inside it"
                                    : how == TitanMind.Touch.ON ? "on it" : "tied to it",
                            did,
                            mind.get(TitanMind.Feeling.ANGRY)));
        return true;
    }

    private boolean shakes(Foe t, boolean hurts) {
        MoveLibrary.Move m = k.moves().get("shake");
        if (m == null || k.cannot(m) != null || ready.getOrDefault("shake", 0.0) > time)
            return false;
        start(m, t, hurts);
        if (action != null && mind.want != TitanMind.Want.HURT) quiet = true;
        return action != null;
    }

    private boolean stepsAway(Foe t) {
        Vector3d way = away(k.centre(), t.pos(), 20 * s);
        double x = k.centre().x + way.x,
                z = k.centre().z + way.z,
                y = ground.top(x, z, k.groundY());
        if (Double.isNaN(y) || Math.abs(y - k.groundY()) > 6 * s || !k.open(x, z)) return false;
        offWalks = time + TitanMind.n("off", "walks", 4) * Math.sqrt(s);
        k.faceWithin = 60;
        k.go(x, y, z, 0, 0);
        return true;
    }

    private boolean throwsDown(Foe t) {
        ImprovisedAttacks.Plan p = k.dive(TitanEngine.rng);
        if (p == null) return false;
        Vector3d at =
                new Vector3d(
                        k.centre().x + Math.sin(k.yaw()) * 24 * s,
                        k.groundY(),
                        k.centre().z + Math.cos(k.yaw()) * 24 * s);
        start(p, Foe.guess(at), mind.mayHurt, null);
        onGuest = action != null;
        guestLies = 0;
        return onGuest;
    }

    private void liesOn(List<Foe> all, double dt) {
        if (!k.lying()) {
            if (action == null) onGuest = false;
            return;
        }
        guestLies += dt;
        boolean in = false;
        for (Foe f : all) in |= f.who() != null && touch(f) == TitanMind.Touch.IN;
        if (in && guestLies < TitanMind.n("off", "lies", 2.2)) {
            k.lies(1);
            return;
        }
        TitanEngine.log(
                "OFF "
                        + root.name
                        + ": "
                        + (in
                                ? "they are still inside, it gets up again"
                                : "nobody inside any more, gets up"));
        k.lies(0.5);
        onGuest = false;
    }

    @Nullable
    private ImprovisedAttacks.Plan body(Foe t) {
        List<ImprovisedAttacks.Plan> l = k.plans(t.pos(), true, ground, TitanEngine.rng);
        if (l.isEmpty()) return null;
        return onto(ImprovisedAttacks.pick(l, last, TitanEngine.rng), t.pos());
    }

    private ImprovisedAttacks.Plan onto(ImprovisedAttacks.Plan p, Vector3d at) {
        if (!p.name().equals("roll")) return p;
        double left =
                (at.x - k.middle().x) * Math.cos(k.yaw())
                        - (at.z - k.middle().z) * Math.sin(k.yaw());
        return new ImprovisedAttacks.Plan(
                p.name(), p.move(), null, false, left > 0 ? -1 : 1, p.weight());
    }

    private void rids(Foe t, TitanMind.Touch how, double dt) {
        watches(t);
        k.low = 0;
        if (offWalks > time) return;
        if (k.hasGoal) k.halt();
        if ((looked -= dt) > 0) {
            if (!k.ready()) k.plant();
            return;
        }
        looked = 0.25;
        if (!k.ready()) {
            k.plant();
            return;
        }
        List<Option> o = new ArrayList<>();
        Grip g = grip(t, how);
        if (g != null)
            o.add(
                    new Option(
                            "slap",
                            g.with.on() == null ? 3 : 1.5,
                            () -> hand(t, how, g, g.with, false, true)));
        MoveLibrary.Move m = k.moves().get("shake");
        if (m != null && k.cannot(m) == null && ready.getOrDefault("shake", 0.0) <= time)
            o.add(new Option("shake", 2, () -> start(m, t, true)));
        if (how == TitanMind.Touch.IN && k.dive(TitanEngine.rng) != null)
            o.add(new Option("drop", 1, () -> throwsDown(t)));
        for (ImprovisedAttacks.Plan p : k.plans(t.pos(), true, ground, TitanEngine.rng))
            if (how == TitanMind.Touch.ON || !p.name().equals("roll"))
                o.add(
                        new Option(
                                p.name(),
                                p.weight(),
                                () -> start(onto(p, t.pos()), t, true, null)));
        if (o.isEmpty()) {
            if ((nothing += 0.25) > 2 && stepsAway(t)) nothing = 0;
            return;
        }
        nothing = 0;
        double sum = 0;
        for (Option q : o) sum += q.name().equals(last) ? 0.15 * q.weight() : q.weight();
        double pick = TitanEngine.rng.nextDouble() * sum;
        for (Option q : o)
            if ((pick -= q.name().equals(last) ? 0.15 * q.weight() : q.weight()) <= 0) {
                q.start().run();
                break;
            }
        if (action != null)
            TitanEngine.log(
                    String.format(
                            "OFF %s: angry, %s is %s: %s",
                            root.name,
                            t.name(),
                            how == TitanMind.Touch.IN ? "inside it" : "on it",
                            action.move.name));
    }

    private double alone, bedTime, bedFar;
    private boolean toBed, sleepy;

    private boolean goesToBed(List<Foe> all, double dt) {
        RestingBedController b = root.bed;
        if (b == null
                || b.stand == null
                || !sleepy && (TitanMind.n("sleep", "on", 1) == 0 || !lives())) return false;
        double near = 1e9, q = Math.sqrt(s);
        for (Foe f : all)
            near = Math.min(near, Math.hypot(f.pos().x - k.centre().x, f.pos().z - k.centre().z));
        if (!sleepy && near < TitanMind.n("sleep", "alone", 100)) {
            alone = 0;
            if (toBed) {
                toBed = false;
                k.halt();
                TitanEngine.log("MIND " + root.name + ": somebody is here again, stays awake");
            }
            return false;
        }
        if (!sleepy && (alone += dt) < TitanMind.n("sleep", "after", 120)) return false;
        if (!toBed) {
            toBed = true;
            bedTime = 0;
            bedFar = Math.hypot(b.stand.x - k.centre().x, b.stand.z - k.centre().z);
            life.stop();
            k.halt();
            TitanEngine.log(
                    String.format(
                            "MIND %s: %s, goes to sleep %.0f blocks from here",
                            root.name,
                            sleepy ? "ordered" : "everybody has been gone for a while",
                            Math.hypot(b.stand.x - k.centre().x, b.stand.z - k.centre().z)));
        }
        if ((bedTime += dt) > TitanMind.n("sleep", "tries", 240) + 1.5 * bedFar) {
            TitanEngine.log(
                    "MIND "
                            + root.name
                            + ": does not get to its bed ("
                            + k.notReady()
                            + "), stays awake for now");
            toBed = sleepy = false;
            alone = -600;
            k.halt();
            return false;
        }
        life.now = "goes to sleep";
        k.sprint = false;
        k.brisk = 1;
        k.low = k.leanIn = 0;
        double far = Math.hypot(b.stand.x - k.centre().x, b.stand.z - k.centre().z),
                off = Math.abs(Math.toDegrees(KinematicRig.wrap(b.yaw - k.yaw())));
        if (bedTime < 5 * q) {
            double a = k.yaw() + 1.1 * Math.sin(bedTime / q * 1.6);
            k.hasLook = true;
            k.look.set(
                    k.centre().x + Math.sin(a) * 40 * s,
                    k.head.pos.y - 4 * s,
                    k.centre().z + Math.cos(a) * 40 * s);
            return true;
        }
        k.hasLook = false;
        double within = (k.lying() ? 5 : 1.5) * s;
        if (far > within) {
            k.faceWithin = 22;
            k.go(b.stand.x, b.stand.y, b.stand.z, 0, 0);
            return true;
        }
        if (off > (k.lying() ? 30 : 9)) {
            k.faceWithin = 6;
            k.go(
                    k.centre().x + Math.sin(b.yaw) * 60 * s,
                    k.groundY(),
                    k.centre().z + Math.cos(b.yaw) * 60 * s,
                    70 * s,
                    0);
            return true;
        }
        if (k.hasGoal) k.halt();
        if (!k.ready()) {
            k.plant();
            return true;
        }
        life.stop();
        b.begin(root, sleepy);
        toBed = sleepy = false;
        alone = 0;
        return true;
    }

    private final Vector3d home = new Vector3d();

    public Vector3d home() {
        return home;
    }

    @Nullable
    public double[] own() {
        return life.own();
    }

    public void owns(double[] place) {
        life.owns(place);
    }

    public void tired() {
        alone = 1e6;
    }

    private double senseWait, lazy, hole, holeAt = -99, touched = -99;
    private boolean startled, far, openHeart, inFight;
    @Nullable private TitanPart holeOn;
    private final Vector3d holeIn = new Vector3d();
    private final Map<PlayerRef, Vector3d> before = new HashMap<>();

    public boolean busy() {
        return action != null || waiting != null;
    }

    public boolean told() {
        return obeys || walksFor || time < ordered || root.following != null || waiting != null;
    }

    private double blow() {
        return BaseProtectionRules.of(k.shape.kind, "blow", 16, s);
    }

    private boolean sheltered(Foe f) {
        BaseProtectionRules.Ban b = k.ban;
        if (b == null || b.none() || touch(f) != TitanMind.Touch.NONE) return false;
        double far = b.far(f.pos().x, f.pos().z);
        return far < 0
                && (k.hunts()
                        || nothing > 4
                        || edge.busy()
                        || edge.shut()
                        || b.house(f.pos().x, f.pos().z) < blow());
    }

    private boolean spares(Foe t) {
        if (touch(t) != TitanMind.Touch.NONE || !BaseBoundaryGuard.spares(k, t.pos())) return false;
        pause = Math.max(pause, 1);
        return true;
    }

    private double runsTo(Vector3d at, double far) {
        return k.ban == null || k.ban.none()
                ? far
                : Math.min(far, Math.max(6, k.ban.house(at.x, at.z) - 2));
    }

    @Nullable
    private Vector3d awayFrom(double far) {
        Vector3d c = k.centre();
        BaseProtectionRules.Base b = k.ban == null ? null : k.ban.nearest(c.x, c.z);
        if (b == null) return null;
        double from = Math.atan2(c.x - b.x(), c.z - b.z());
        for (int i = 0; i < 27; i++) {
            double
                    a =
                            from
                                    + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 0.14
                                    + 0.06 * TitanEngine.rng.nextDouble(),
                    d = far * (i < 18 ? 1 : 0.6),
                    x = c.x + Math.sin(a) * d,
                    z = c.z + Math.cos(a) * d;
            if (!k.open(x, z)) continue;
            if (!Double.isNaN(k.surface())) {
                if (Double.isNaN(
                        OceanWaterAdapter.surface(
                                w,
                                (int) Math.floor(x),
                                (int) Math.floor(z),
                                (int) Math.floor(k.surface()) - 1))) continue;
                return new Vector3d(x, k.surface(), z);
            }
            double y =
                    TitanEngine.groundTop(
                            w,
                            (int) Math.floor(x),
                            (int) Math.floor(z),
                            (int) k.groundY() + 40,
                            (int) k.groundY() - 40);
            if (Double.isNaN(y) && !k.hunts()) continue;
            return new Vector3d(x, Double.isNaN(y) ? k.groundY() : y, z);
        }
        return null;
    }

    public boolean lives() {
        return TitanMind.on()
                && !obeys
                && !walksFor
                && time >= ordered
                && root.following == null
                && waiting == null;
    }

    public void orders(boolean done) {
        life.stop();
        if (action != null && quiet) action.abort();
        if (done) walksFor = true;
        else obeys = true;
    }

    public void cued(double seconds) {
        life.stop();
        obeys = walksFor = false;
        ordered = time + seconds;
    }

    public void free(boolean on) {
        obeys = !on;
        walksFor = false;
        ordered = 0;
        if (!on) {
            life.stop();
            k.halt();
        }
    }

    String mindStatus() {
        return (lives()
                        ? life.now.isEmpty() ? "" : life.now + " | "
                        : "does not live, it is under orders | ")
                + mind.status()
                + (tactics.status().isEmpty() ? "" : " | " + tactics.status());
    }

    private static boolean dead(Foe f) {
        return f.ref()
                .getStore()
                .getArchetype(f.ref())
                .contains(
                        com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent
                                .getComponentType());
    }

    @Nullable
    private static Foe known(List<Foe> all, @Nullable TitanMind.Known a) {
        if (a != null) for (Foe f : all) if (f.who() == a.id && !f.creative()) return f;
        return null;
    }

    private void feels(Store<EntityStore> es, List<Foe> all, double dt) {
        boolean hollowsHunt = root.corrupted && HollowsEventManager.isFinalHunt(w);
        lazy += dt;
        if (!hollowsHunt && far && lazy < TitanMind.n("think", "farEvery", 1)) return;
        double passed = lazy;
        lazy = 0;
        if ((senseWait -= passed) <= 0) {
            double span = TitanMind.n("think", "every", 0.25) - senseWait, near = 1e9;
            senseWait = TitanMind.n("think", "every", 0.25);
            Vector3d eye = new Vector3d(k.head.pos),
                    ahead = k.head.alive() ? k.head.rot.transform(new Vector3d(0, 0, 1)) : null;
            List<TitanMind.Sight> l = new ArrayList<>();
            for (Foe f : all) {
                double d = k.off(f.pos());
                near = Math.min(near, d);
                if (dead(f)) {
                    if (mind.known(f.who()) != null) {
                        mind.gone(f.who());
                        mind.avenged();
                    }
                    continue;
                }
                Vector3d was = before.put(f.who(), new Vector3d(f.pos()));
                double v =
                        was == null || was.distance(f.pos()) > 30
                                ? 0
                                : was.distance(f.pos()) / Math.max(0.05, span);
                Vector3d hook = GrappleRigController.hangsOn(f.who().getUuid(), root);
                TitanMind.Touch how = touch(f);
                boolean on = how == TitanMind.Touch.ON || how == TitanMind.Touch.IN,
                        low = sneaks(es, f.ref());
                TitanMind.Known a = mind.known(f.who());
                boolean knows = a != null && a.here(), seen = false;
                if (hollowsHunt && !f.creative()) {
                    seen = true;
                } else {
                    double range =
                            Math.sqrt(s)
                                    * (low
                                            ? TitanMind.n("sight", "sneaks", 28)
                                            : v > 1
                                                    ? TitanMind.n("sight", "walks", 110)
                                                    : TitanMind.n("sight", "stands", 80))
                                    * (knows ? 1.3 : 1)
                                    * k.farsighted();
                    if (ahead != null && !on && d < range && !InteriorRoomManager.inside(f.who())) {
                        Vector3d to = new Vector3d(f.pos()).add(0, 1.3, 0).sub(eye);
                        double len = to.length();
                        to.div(Math.max(1e-6, len));
                        double beside =
                                Math.toDegrees(
                                        Math.abs(
                                                KinematicRig.wrap(
                                                        Math.atan2(to.x, to.z)
                                                                - Math.atan2(ahead.x, ahead.z))));
                        seen =
                                beside
                                                < 0.5
                                                        * (!Double.isNaN(k.sees())
                                                                ? k.sees()
                                                                : knows
                                                                        ? TitanMind.n(
                                                                                "sight",
                                                                                "knownCone",
                                                                                160)
                                                                        : TitanMind.n(
                                                                                "sight", "cone",
                                                                                110))
                                        && GrappleCablePhysics.ray(
                                                        eye,
                                                        to,
                                                        len - 0.5,
                                                        (x, y, z) ->
                                                                TitanEngine.isSolid(
                                                                        TitanEngine.worldBlock(
                                                                                w, x, y, z)),
                                                        new int[3])
                                                < 0;
                    }
                }
                if (ears != null) {
                    boolean air = !f.onGround() && !on, landed = !air && aloft.remove(f.who());
                    if (air) aloft.add(f.who());
                    HearingSensor.Noise what =
                            on
                                            || InteriorRoomManager.inside(f.who())
                                            || GrappleRigController.hooked(f.who().getUuid())
                                                    && !f.onGround()
                                    ? null
                                    : HearingSensor.of(f.loud(), v, f.onGround(), landed);
                    double still = ears.quiet(f.who(), time);
                    if (what != null && ears.feels(f.who(), what, f.pos(), d, time) && still > 6)
                        TitanEngine.log(
                                String.format(
                                        "EARS %s: feels %s of %s, %.0f blocks away",
                                        root.name, what.word, f.name(), d));
                    seen = ears.quiet(f.who(), time) < Math.max(0.3, 1.2 * span);
                }
                if (ears == null
                        && !seen
                        && !on
                        && !knows
                        && f.loud() > 0
                        && f.onGround()
                        && d
                                < (f.loud() == 2
                                                ? TitanMind.n("hearing", "runs", 34)
                                                : TitanMind.n("hearing", "walks", 13))
                                        * Math.sqrt(s)
                                        * k.hears()
                        && TitanEngine.rng.nextDouble() < span * 0.8)
                    hears(f.who(), "steps", f.pos(), d);
                Vector3d feels = hook != null && ahead == null ? hook : f.pos();
                l.add(
                        new TitanMind.Sight(
                                f.who(),
                                f.name(),
                                new Vector3d(feels),
                                feels == hook
                                        ? Math.hypot(hook.x - k.centre().x, hook.z - k.centre().z)
                                        : d,
                                seen,
                                on,
                                v,
                                low,
                                armed(es, f.ref()),
                                f.creative(),
                                how));
            }
            before.keySet().removeIf(p -> all.stream().noneMatch(f -> f.who() == p));
            if (ears != null) aloft.removeIf(p -> all.stream().noneMatch(f -> f.who() == p));
            for (TitanMind.Known a : new ArrayList<>(mind.known()))
                if (all.stream().noneMatch(f -> f.who() == a.id)) {
                    mind.gone(a.id);
                    if (ears != null) ears.gone(a.id);
                }
            mind.me.set(k.centre());
            mind.sense(span, l);
            far = near > TitanMind.n("think", "far", 160) * Math.max(1, s);
            boolean open = false;
            for (TitanPart p : TitanEngine.parts)
                if (p.room != null && TitanEngine.root(p) == root)
                    open |= InteriorRoomManager.open(p);
            if (open && !openHeart) mind.heartOpen();
            openHeart = open;
        }
        mind.think(passed, k.effort());
    }

    private void hears(@Nullable PlayerRef who, String what, Vector3d at, double d) {
        double a = TitanEngine.rng.nextDouble() * Math.PI * 2,
                off = 0.15 * d * TitanEngine.rng.nextDouble();
        Vector3d about = new Vector3d(at.x + Math.cos(a) * off, at.y + 1, at.z + Math.sin(a) * off);
        TitanMind.Known b = who == null ? null : mind.known(who);
        if (b != null && b.here()) return;
        mind.heard(who, what, about);
        if (action == null && mind.want != TitanMind.Want.HURT) k.reflex.glance(about, 1.4);
    }

    public static void noise(World w, Ref<EntityStore> by, Vector3d at) {
        noise(w, by, at, HearingSensor.Noise.DIG, true);
    }

    public static void noise(
            World w, Ref<EntityStore> by, Vector3d at, HearingSensor.Noise what, boolean all) {
        PlayerRef who =
                by.isValid() ? by.getStore().getComponent(by, PlayerRef.getComponentType()) : null;
        for (TitanPart p : TitanEngine.parts) {
            TitanCombatController f = p.fight;
            if (f == null || f.w != w || !f.lives()) continue;
            if (f.k.asleep() && f.k.ban != null && !f.k.open(f.k.centre().x, f.k.centre().z))
                continue;
            if (f.ears != null) {
                if (who != null) {
                    double far = f.k.off(at);
                    boolean new1 = f.ears.quiet(who, f.time) > 6;
                    if (f.ears.feels(who, what, at, far, f.time) && new1)
                        TitanEngine.log(
                                String.format(
                                        "EARS %s: feels %s of %s, %.0f blocks away",
                                        f.root.name, what.word, who.getUsername(), far));
                }
                continue;
            }
            if (f.k.asleep() && f.k.wakesAt(at)) {
                f.wakes(
                        who,
                        (who != null ? who.getUsername() : "something") + " broke the ice over it");
                continue;
            }
            if (!all) continue;
            double d = at.distance(f.k.centre().x, f.k.groundY(), f.k.centre().z);
            if (d < TitanMind.n("hearing", "digs", 45) * Math.sqrt(f.s) * f.k.hears())
                f.hears(who, "digging", at, d);
        }
    }

    @Nullable
    private static MovementStates moves(Store<EntityStore> es, Ref<EntityStore> r) {
        MovementStatesComponent m = es.getComponent(r, MovementStatesComponent.getComponentType());
        return m == null ? null : m.getMovementStates();
    }

    public static boolean sneaks(Store<EntityStore> es, Ref<EntityStore> r) {
        MovementStates v = moves(es, r);
        return v != null && (v.crouching || v.forcedCrouching);
    }

    public static boolean runs(Store<EntityStore> es, Ref<EntityStore> r) {
        MovementStates v = moves(es, r);
        return v != null && (v.running || v.sprinting);
    }

    public static boolean creative(Store<EntityStore> es, Ref<EntityStore> r) {
        Player q = es.getComponent(r, Player.getComponentType());
        return q == null || q.getGameMode() == GameMode.Creative;
    }

    private static boolean armed(Store<EntityStore> es, Ref<EntityStore> r) {
        Player q = es.getComponent(r, Player.getComponentType());
        if (q == null || q.getInventory() == null) return false;
        return !TitanPartDamageHandler.weaponId(
                        q.getInventory()
                                .getHotbar()
                                .getItemStack((short) q.getInventory().getActiveHotbarSlot()))
                .equals("hand");
    }

    private static void struck(
            TitanPart p, int x, int y, int z, @Nullable Ref<EntityStore> by, double hp) {
        TitanPart root = TitanEngine.root(p);
        World w = TitanEngine.world;
        if (root.walker == null
                || !root.walker.minded()
                || root.dying != null
                || root.waking != null
                || w == null
                || !TitanMind.on()) return;
        TitanCombatController f = of(w, root);
        if (f.k.asleep()) {
            f.wakes(
                    by == null || !by.isValid()
                            ? null
                            : by.getStore().getComponent(by, PlayerRef.getComponentType()),
                    "it was hit");
            return;
        }
        Vector3d at = new Vector3d(x + 0.5, y + 0.5, z + 0.5).sub(p.pivot), here = f.spot(p, at);
        if (here == null) return;
        PlayerRef who =
                by == null || !by.isValid()
                        ? null
                        : by.getStore().getComponent(by, PlayerRef.getComponentType());
        Vector3d from =
                who == null || who.getTransform() == null
                        ? null
                        : new Vector3d(who.getTransform().getPosition()).add(0, 1.4, 0);
        double strength =
                KinematicRig.clamp(
                        hp / (TitanMind.n("flinch", "full", 250) * f.s * f.s * root.multiplier()),
                        0,
                        1);
        Vector3d way =
                from != null && from.distance(here) > 0.3
                        ? new Vector3d(here).sub(from)
                        : new Vector3d(f.k.middle()).sub(here);
        if (way.lengthSquared() < 1e-6) way.set(0, 0, 1);
        if (f.lives() || f.brain) f.reels(new Vector3d(way).normalize(), hp);
        root.walker.root.rot.transformInverse(way.normalize());
        Vector3d in = root.walker.root.rot.transformInverse(new Vector3d(here).sub(f.k.middle()));
        root.walker.reflex.hit(
                way,
                KinematicRig.clamp(in.y / (18 * f.s), -1, 1),
                KinematicRig.clamp(in.x / (10 * f.s), -1, 1),
                p.name,
                strength);
        if (!f.lives() && !f.brain) return;
        TitanMind.Known a = who == null ? null : f.mind.known(who);
        if (from != null && (a == null || !a.here())) {
            if (root.walker.head.alive()) root.walker.reflex.glance(from, 1.8);
            if (a == null) f.mind.heard(null, "where a blow came from", from);
        }
        if (who != null && from != null && from.distance(here) < TitanMind.n("angry", "near", 14))
            f.mind.touched(
                    who,
                    who.getUsername(),
                    here,
                    Math.hypot(here.x - f.k.centre().x, here.z - f.k.centre().z));
        if (f.ears != null
                && who != null
                && from != null
                && from.distance(here) < TitanMind.n("angry", "near", 14))
            f.ears.feels(
                    who, HearingSensor.Noise.FIGHT, who.getTransform().getPosition(), 0, f.time);
        if (who != null && root.grid != null) {
            if (TitanTamingManager.isBondedTo(root.grid.getWorld(), root, who.getUuid())) return;
            TitanTamingManager.onAttackedBy(root.grid.getWorld(), root, who.getUuid());
            if (root.corrupted && p.grid != null) {
                org.joml.Vector3i hitCell =
                        new org.joml.Vector3i(
                                (int) Math.floor(at.x),
                                (int) Math.floor(at.y),
                                (int) Math.floor(at.z));
                TitanTamingManager.onVoidBlockBroken(
                        root.grid.getWorld(), root, p, hitCell, here, who);
            }
        }
        f.mind.hit(who, strength, by != null && by.isValid() && creative(by.getStore(), by));
        if (strength > 0.5) f.startled = true;
        if (f.holeOn != p || f.time - f.holeAt > 6) f.hole = 0;
        f.hole += hp;
        f.holeOn = p;
        f.holeAt = f.time;
        f.holeIn.set(at);
    }

    private double reeled = -99;

    private void reels(Vector3d way, double hp) {
        double much = hp / (TitanMind.n("flinch", "full", 250) * s * s * root.multiplier()),
                flat = Math.hypot(way.x, way.z),
                far = TitanMind.n("flinch", "stepBlocks", 4.5) * s;
        if (much < TitanMind.n("flinch", "steps", 8)
                || flat < 0.3
                || action != null
                || time - reeled < TitanMind.n("flinch", "stepAgain", 4) * Math.sqrt(s)) return;
        Vector3d to = new Vector3d(way.x / flat, 0, way.z / flat);
        for (double u : new double[] {0.6, 1.2, 2}) {
            double y =
                    ground.top(
                            k.centre().x + to.x * far * u,
                            k.centre().z + to.z * far * u,
                            k.groundY());
            if (Double.isNaN(y) || Math.abs(y - k.groundY()) > 3.5 * s) return;
        }
        double takes = k.reels(to, far);
        if (takes <= 0) return;
        reeled = time;
        pause = Math.max(pause, takes);
        TitanEngine.log(
                String.format(
                        "REEL %s: a blow of %.0f HP, %.0f times what makes it flinch, pushes it"
                                + " %.1f blocks back in %.1f s",
                        root.name, hp, much, far, takes));
    }

    public static void reelCmd(
            String name, Vector3d from, java.util.function.Consumer<String> reply) {
        TitanPart p = TitanEngine.fighter(name, reply);
        if (p == null) return;
        TitanCombatController f = of(TitanEngine.world, p);
        double was = f.reeled;
        f.reeled = -99;
        f.reels(new Vector3d(f.k.middle()).sub(from).normalize(), 1e9);
        boolean did = f.reeled != -99;
        if (!did) f.reeled = was;
        reply.accept(
                p.name
                        + (did
                                ? " steps back"
                                : " does not: it is busy with a move, walks fast, lies, has lost a"
                                        + " leg, the blow came from straight above or below, or the"
                                        + " ground behind it is too steep"));
    }

    private boolean reachesForWound() {
        if (holeOn == null
                || hole < TitanMind.n("wound", "hp", 260) * s * root.multiplier()
                || time - holeAt > 8
                || time - touched < TitanMind.n("wound", "again", 12)
                || !k.ready()
                || brain && pause <= 0) return false;
        TitanPart on = holeOn;
        Vector3d in = new Vector3d(holeIn);
        double deep = Math.hypot(in.x, in.z);
        if (on == root && deep > 0.1 && deep < 7.5 * s) {
            in.x *= 7.5 * s / deep;
            in.z *= 7.5 * s / deep;
        }
        Vector3d at = spot(on, in);
        hole = 0;
        if (at == null) return false;
        List<ImprovisedAttacks.Slap> l = k.slaps(at, on.name, TitanEngine.rng);
        if (l.isEmpty()) return false;
        ImprovisedAttacks.Slap g = ImprovisedAttacks.touch(l.get(0));
        touched = time;
        inFight = brain || mind.want == TitanMind.Want.HURT;
        quiet = true;
        hurts = false;
        hit.clear();
        digWait = shakeAgain = 0;
        action = k.start(g.plan(), at);
        action.self =
                () -> {
                    Vector3d v = spot(on, in);
                    return v == null ? at : v;
                };
        action.outward.set(g.outward());
        action.on = g.on();
        action.event = this::event;
        TitanEngine.log(
                "MIND "
                        + root.name
                        + ": its "
                        + action.with()
                        + " goes to the hole in its "
                        + on.name);
        return true;
    }

    private TitanBehavior.Around around() {
        return new TitanBehavior.Around() {
            @Override
            public Vector3d home() {
                return home;
            }

            @Override
            public Vector3d place(java.util.Random r) {
                double from = TitanMind.n("wander", "from", 16) * s,
                        to = TitanMind.n("wander", "to", 42) * s,
                        most = TitanMind.n("wander", "home", 60) * s,
                        best = 0;
                Vector3d pick = null;
                for (int i = 0; i < 12; i++) {
                    double a = r.nextDouble() * Math.PI * 2,
                            d = KinematicRig.lerp(from, to, r.nextDouble()),
                            x = k.centre().x + Math.sin(a) * d,
                            z = k.centre().z + Math.cos(a) * d;
                    if (Math.hypot(x - home.x, z - home.z) > most
                            || !k.open(x, z)
                            || mind.bothers(x, z)) continue;
                    double y = ground.top(x, z, k.groundY());
                    if (Double.isNaN(y)) continue;
                    double rough = 0;
                    for (int j = 0; j < 4; j++) {
                        double h =
                                ground.top(
                                        x + (j < 2 ? 6 : -6) * s, z + (j % 2 == 0 ? 6 : -6) * s, y);
                        rough = Math.max(rough, Double.isNaN(h) ? 99 : Math.abs(h - y));
                    }
                    if (rough > 6 * s) continue;
                    boolean crowded = false;
                    for (TitanPart p : TitanEngine.parts)
                        crowded |=
                                p.parent == null
                                        && p != root
                                        && p.grid != null
                                        && Math.hypot(p.pos.x - x, p.pos.z - z) < 45 * s;
                    if (crowded) continue;
                    double like =
                            1
                                    + 0.5 * Math.max(0, y - k.groundY()) / s
                                    + r.nextDouble()
                                    - 0.1 * rough / s;
                    if (like > best) {
                        best = like;
                        pick = new Vector3d(x, y, z);
                    }
                }
                return pick;
            }

            @Override
            public boolean may(double x, double z, double most) {
                if (!k.open(x, z)) return false;
                double far = Math.hypot(x - home.x, z - home.z);
                if (far > most * s
                                && far
                                        > Math.hypot(k.centre().x - home.x, k.centre().z - home.z)
                                                - 12 * s
                        || mind.bothers(x, z)) return false;
                for (TitanPart p : TitanEngine.parts)
                    if (p.parent == null
                            && p != root
                            && p.grid != null
                            && Math.hypot(p.pos.x - x, p.pos.z - z) < 45 * s) return false;
                return true;
            }

            private double again;
            private boolean looked;

            @Override
            public boolean watched(Vector3d at) {
                if (time < again) return looked;
                again = time + 0.3;
                looked = false;
                Store<EntityStore> es = w.getEntityStore().getStore();
                for (PlayerRef p : w.getPlayerRefs()) {
                    Ref<EntityStore> e = p.getReference();
                    if (e == null
                            || !e.isValid()
                            || e.getStore() != es
                            || p.getTransform() == null
                            || creative(es, e)) continue;
                    HeadRotation h = es.getComponent(e, HeadRotation.getComponentType());
                    Vector3d eye = new Vector3d(p.getTransform().getPosition()).add(0, 1.6, 0),
                            to = new Vector3d(at).sub(eye);
                    double d = to.length();
                    if (h == null
                            || d < 1
                            || d > 70
                            || to.div(d).angle(new Vector3d(h.getDirection())) > 0.6) continue;
                    if (GrappleCablePhysics.ray(
                                    eye,
                                    to,
                                    d - 1,
                                    (x, y, z) ->
                                            TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                                    new int[3])
                            < 0) return looked = true;
                }
                return false;
            }

            @Override
            public Vector3d sight(java.util.Random r) {
                for (TitanPart p : TitanEngine.parts)
                    if (p.parent == null
                            && p != root
                            && p.walker != null
                            && p.pos.distance(root.pos) < 120 * s
                            && r.nextDouble() < 0.4) return new Vector3d(p.walker.head.pos);
                for (TitanMind.Known a : mind.known())
                    if (a.here() && r.nextDouble() < 0.5) return new Vector3d(a.at).add(0, 1.4, 0);
                double a = k.yaw() + (r.nextDouble() * 2 - 1) * 1.15,
                        d = (14 + 50 * r.nextDouble()) * s,
                        x = k.centre().x + Math.sin(a) * d,
                        z = k.centre().z + Math.cos(a) * d,
                        y = ground.top(x, z, k.groundY());
                return new Vector3d(
                        x,
                        (Double.isNaN(y) ? k.groundY() : y) + (r.nextDouble() < 0.3 ? 40 * s : 3),
                        z);
            }

            @Override
            public boolean gesture(String name, Vector3d at) {
                if ((name.equals("stomp") || name.equals("slam"))
                        && k.ban != null
                        && k.ban.house(at.x, at.z) < blow()) return false;
                if (name.equals("stomp")) {
                    if (!k.standing() || action != null) return false;
                    for (ImprovisedAttacks.Plan p : k.plans(at, false, ground, TitanEngine.rng))
                        if (p.name().equals("stomp")) {
                            start(p, Foe.guess(new Vector3d(at)), false, null);
                            quiet = true;
                            return true;
                        }
                    return false;
                }
                MoveLibrary.Move m =
                        name.equals("slam") ? k.moves().get(name) : MoveLibrary.gestures.get(name);
                if (m == null || !k.standing() || k.cannot(m) != null || action != null)
                    return false;
                hit.clear();
                digWait = shakeAgain = 0;
                wide = new double[2];
                speed.set(0);
                seen = null;
                hurts = false;
                quiet = true;
                last = name;
                action = k.start(m, at);
                action.event = TitanCombatController.this::event;
                return true;
            }
        };
    }

    public static void woken(World w, TitanPart root, PlayerRef who) {
        if (!TitanMind.on()
                || root.walker == null
                || !root.walker.minded()
                || who.getTransform() == null) return;
        TitanCombatController f = of(w, root);
        Vector3d at = new Vector3d(who.getTransform().getPosition());
        f.mind.sense(
                0.1,
                List.of(
                        new TitanMind.Sight(
                                who,
                                who.getUsername(),
                                at,
                                Math.hypot(at.x - root.pos.x, at.z - root.pos.z),
                                false,
                                true,
                                0,
                                false,
                                false,
                                false)));
        TitanMind.Temper t = f.mind.temper;
        if (root.corrupted) {
            f.mind.forced = true;
            f.mind.set(TitanMind.Feeling.WARY, 0.9);
            f.mind.set(TitanMind.Feeling.ANGRY, 0.92);
            TitanEngine.log(
                    "MIND "
                            + root.name
                            + ": Void-corrupted Titan woken by "
                            + who.getUsername()
                            + ", hunts immediately | "
                            + t);
        } else if (TitanNatureConfig.peaceful(root)) {
            f.mind.set(TitanMind.Feeling.WARY, 0.45);
            TitanEngine.log(
                    "MIND "
                            + root.name
                            + ": neutral Titan woken by "
                            + who.getUsername()
                            + ", stays calm unless attacked | "
                            + t);
        } else {
            boolean fierce =
                    0.5 * t.bold() + 0.5 * t.spiteful() + 0.2 * (0.5 - t.patient())
                            > TitanMind.n("woken", "fierce", 0.5);
            f.mind.set(TitanMind.Feeling.WARY, TitanMind.n("woken", "wary", 0.7));
            if (fierce) f.mind.set(TitanMind.Feeling.ANGRY, TitanMind.n("woken", "angry", 0.62));
            TitanEngine.log(
                    "MIND "
                            + root.name
                            + ": awake because of "
                            + who.getUsername()
                            + ", "
                            + (fierce ? "goes straight at them" : "warns them first")
                            + " | "
                            + t);
        }
    }

    private double still;
    private final Vector3d stood = new Vector3d();
    private double stoodYaw;
    private boolean freed;

    private void stands(double dt) {
        Vector3d c = k.centre();
        boolean gets =
                Math.hypot(c.x - stood.x, c.z - stood.z) > 2 * s
                        || Math.abs(KinematicRig.wrap(k.yaw() - stoodYaw)) > Math.toRadians(15);
        if (k.ready() || gets || k.rights()) {
            if (gets || still == 0 || !k.ready()) {
                stood.set(c);
                stoodYaw = k.yaw();
            }
            if (k.ready()) freed = false;
            still = 0;
            return;
        }
        if ((still += dt) < 5 * Math.sqrt(Math.max(1, s))) return;
        still = 0;
        TitanEngine.log(
                "STUCK "
                        + root.name
                        + ": not ready to strike for "
                        + (freed ? "another " : "")
                        + "5 s: "
                        + k.notReady()
                        + (freed ? "; starts afresh from the pose it is in" : "; lets go of that"));
        k.recover(freed);
        freed = !freed;
    }

    private void tickCorePulse(Store<EntityStore> es, List<Foe> all, double dt) {
        if (corePulseCd > 0) {
            corePulseCd -= dt;
            return;
        }
        Vector3d center = k.middle();
        double reach = 12.5 * Math.max(0.85, s);
        Foe insideTarget = null;
        for (Foe f : all) {
            if (f.creative() || f.who() == null) continue;
            if (InteriorRoomManager.inside(f.who())) {
                insideTarget = f;
                break;
            }
            if (on(f) != null && f.pos().distance(center) <= reach && insideTarget == null)
                insideTarget = f;
        }
        if (corePulseCharge > 0) {
            corePulseCharge -= dt;
            if (insideTarget != null) {
                Vector3d out =
                        InteriorRoomManager.exitDirection(insideTarget.who(), insideTarget.pos());
                if (out == null) out = away(insideTarget.pos(), center, 1);
                double cy = Math.cos(k.yaw()), sy = Math.sin(k.yaw());
                double fwd = out.x * sy + out.z * cy, right = out.x * cy - out.z * sy;
                k.reflex.pitch += (fwd * 0.42 - k.reflex.pitch) * Math.min(1, 6 * dt);
                k.reflex.roll += (-right * 0.42 - k.reflex.roll) * Math.min(1, 6 * dt);
                if (SleepingTitanManager.clock % 3 == 0) {
                    Vector3d cuePos = new Vector3d(insideTarget.pos()).fma(2.2, out).add(0, 1.0, 0);
                    SafeExecutor.on(w, () -> SleepingTitanManager.dust(es, "dust", cuePos, 0.85));
                }
            }
            if (corePulseCharge <= 0) {
                corePulseCd = 3.8 * Math.sqrt(Math.max(0.7, s));
                if (insideTarget != null && action == null && k.ready()) shakes(insideTarget, true);
                SafeExecutor.on(
                        w,
                        () ->
                                SleepingTitanManager.effect(
                                        es,
                                        "shake",
                                        new Vector3d(center),
                                        0.9,
                                        s,
                                        root.name,
                                        root.className,
                                        1.0,
                                        root));
                for (Foe f : all) {
                    if (f.creative() || f.who() == null) continue;
                    boolean inside = InteriorRoomManager.inside(f.who());
                    double dist = f.pos().distance(center);
                    if (!inside && dist > reach) continue;
                    Vector3d out =
                            inside ? InteriorRoomManager.exitDirection(f.who(), f.pos()) : null;
                    if (out == null) out = away(f.pos(), center, 1);
                    Vector3d push =
                            new Vector3d(out)
                                    .mul(20.0 * Math.sqrt(Math.max(0.8, s)))
                                    .add(0, 6.5, 0);
                    hurt(es, f, "shake_inside", push, true);
                    TitanEngine.log(
                            String.format(
                                    "CORE SHAKE-OUT %s: dumped %s toward exit (%.2f, %.2f, %.2f)"
                                            + " (%.1f blocks)",
                                    root.name, f.name(), out.x, out.y, out.z, dist));
                }
            }
        } else if (insideTarget != null) {
            corePulseCharge = 0.95;
            SafeExecutor.on(
                    w,
                    () ->
                            SleepingTitanManager.effect(
                                    es,
                                    "roar",
                                    new Vector3d(center),
                                    0.65,
                                    s,
                                    root.name,
                                    root.className,
                                    1.0,
                                    root));
        }
    }

    private boolean think(Foe t, double d, @Nullable Foe rider) {
        if ((looked -= 1 / 30.0) > 0) {
            if (!k.ready() && !k.hasGoal) k.plant();
            return true;
        }
        looked = 0.14;
        k.waited = nothing;
        List<Option> o = options(t, d, rider);
        if (o.isEmpty()) {
            come(t, d);
            return nothing < 6;
        }
        double sum = 0;
        for (Option q : o) sum += q.weight();
        if (rider == null && mind.get(TitanMind.Feeling.ANGRY) <= 0.4 && tactics.waits(sum, 0.14)) {
            double was = nothing;
            come(t, d);
            nothing = was;
            return true;
        }
        nothing = 0;
        if (!k.ready()) {
            k.halt();
            k.plant();
            return true;
        }
        double pick = TitanEngine.rng.nextDouble() * sum;
        for (Option q : o)
            if ((pick -= q.weight()) <= 0) {
                q.start().run();
                return true;
            }
        return true;
    }

    private void come(Foe t, double d) {
        boolean run = !blind && (k.sprint ? d > 30 * s : d > 42 * s);
        if (k.ready()) nothing += 0.25;
        k.go(
                t.pos().x,
                t.pos().y,
                t.pos().z,
                ImprovisedAttacks.comes(k.comes(), nothing) * s,
                ImprovisedAttacks.slack(nothing) * s);
        k.sprint = run;
    }

    private List<Option> options(Foe t, double d, @Nullable Foe rider) {
        List<Option> o = new ArrayList<>();
        double off =
                Math.abs(
                        Math.toDegrees(
                                KinematicRig.wrap(
                                        Math.atan2(
                                                        t.pos().x - k.centre().x,
                                                        t.pos().z - k.centre().z)
                                                - k.yaw())));
        double high = t.pos().y - k.groundY();
        boolean air = t.who() != null && arcs.containsKey(t.who()), over = air && high > 8 * s;
        if (air) {
            TrajectoryArc arc = arcs.get(t.who());
            for (ImprovisedAttacks.Plan p :
                    k.air("swat", meets(t, 1.1 * Math.sqrt(s)), TitanEngine.rng)) {
                o.add(
                        new Option(
                                "swat",
                                TitanMind.n("air", "swat", 5)
                                        * tactics.likes("swat")
                                        * (last.equals("swat") ? 0.6 : 1),
                                () -> start(p, t, true, null)));
                break;
            }
            if (!last.equals("shield") && arc.nears(k.middle()) > 4)
                for (ImprovisedAttacks.Plan p : k.air("shield", meets(t, 0.4), TitanEngine.rng)) {
                    o.add(
                            new Option(
                                    "shield",
                                    TitanMind.n("air", "shield", 1.2) * (openHeart ? 3 : 1),
                                    () -> start(p, t, true, null)));
                    break;
                }
            MoveLibrary.Move m = k.moves().get("shake");
            if (touch(t) == TitanMind.Touch.TIED
                    && m != null
                    && !last.equals("shake")
                    && k.cannot(m) == null
                    && ready.getOrDefault("shake", 0.0) <= time)
                o.add(
                        new Option(
                                "shake",
                                TitanMind.n("air", "shake", 1.2),
                                () -> start(m, t, true)));
            if (touch(t) == TitanMind.Touch.TIED && !last.equals("step"))
                o.add(
                        new Option(
                                "step",
                                TitanMind.n("air", "step", 0.6),
                                () -> {
                                    if (stepsAway(t)) {
                                        last = "step";
                                        TitanEngine.log(
                                                "OFF "
                                                        + root.name
                                                        + ": takes the anchor of "
                                                        + t.name()
                                                        + " away with it");
                                    }
                                }));
        }
        for (MoveLibrary.Move m : k.moves().values()) {
            boolean again = m.name.equals(last);
            if (again && (m.toss == null || m.toss.two || twice)
                    || ready.getOrDefault(m.name, 0.0) > time
                    || k.cannot(m) != null) continue;
            if (m.name.equals("shake")) {
                if (rider != null) o.add(new Option(m.name, 6, () -> start(m, rider, true)));
                continue;
            }
            if (d < m.near * s * 0.8 || d > m.far * s || off > m.angle) continue;
            if (m.with("tree", 0) > 0 && wood(m) == null) continue;
            double up = t.pos().y - k.groundY(),
                    like =
                            m.weight
                                    * tactics.likes(m.name)
                                    * (again ? 0.4 : 1)
                                    * (m.toss != null && up > 12 * s
                                            ? m.name.endsWith("overarm") ? 4 : 0.2
                                            : 1);
            if (over && m.toss == null) like *= 0.15;
            o.add(new Option(m.name, like, () -> start(m, t, true)));
        }
        boolean whole = k.whole();
        if (rider != null && whole && !o.isEmpty()) return o;
        List<ImprovisedAttacks.Plan> plans =
                new ArrayList<>(
                        rider != null
                                ? k.plans(rider.pos(), true, ground, TitanEngine.rng)
                                : List.of());
        plans.addAll(k.plans(t.pos(), false, ground, TitanEngine.rng));
        for (ImprovisedAttacks.Plan p : plans) {
            double like =
                    p.weight()
                            * tactics.likes(p.name())
                            * (p.name().equals(last) ? 0.15 : 1)
                            * (whole ? MoveLibrary.rule("improvised", "share", 0.35) : 1);
            if (over) like *= 0.15;
            if (p.name().equals("roll") && plans.size() > 1)
                like *= KinematicRig.lerp(0.4, 1.4, k.learn.skill());
            o.add(new Option(p.name(), like, () -> start(p, t, true, null)));
        }
        return o;
    }

    private void stumble(Store<EntityStore> es) {
        if (action != null && !action.aborted()) {
            TitanEngine.log(
                    "ATTACK " + root.name + ": " + action.move.name + " broken off, it stumbles");
            action.abort();
            dropSlab();
        }
        pause = Math.max(pause, 1);
        TitanPart off = null;
        for (TitanPart p : TitanEngine.parts)
            if (p.state == TitanPart.State.FALLING
                    && p.grid != null
                    && p.grid.getWorld() == w
                    && p.pos.distance(root.pos) < 45 * s
                    && (off == null
                            || p.pos.distanceSquared(root.pos) < off.pos.distanceSquared(root.pos)))
                off = p;
        if (off != null && k.head.alive()) k.reflex.glance(new Vector3d(off.pos), 2.2);
        for (Foe f : foes(es)) {
            TitanPart on = on(f);
            if (on != null && !onLedge(on, f.pos()))
                push(
                        es,
                        f,
                        away(f.pos(), root.pos, CombatLearning.n("stumble.jolt", 9)).add(0, 6, 0));
        }
    }

    private void start(MoveLibrary.Move m, Foe t, boolean hurts) {
        if (m.with("tree", 0) > 0 && grove == null) {
            fetch(m, t, hurts);
            return;
        }
        Vector3d g = grove;
        grove = null;
        if (hurts && spares(t)) return;
        if (m.usesArm() && k.learn.wrongArm()) {
            pause = 1.5 * Math.sqrt(s);
            return;
        }
        wide = feint != null ? feint : m.usesArm() ? k.learn.miss() : new double[2];
        quiet = false;
        begins(m.name, t, hurts);
        this.hurts = hurts;
        twice = m.name.equals(last);
        last = m.name;
        drifted.clear();
        ready.put(m.name, time + m.cooldown * Math.sqrt(s));
        hit.clear();
        digWait = shakeAgain = 0;
        aim(t);
        action = k.start(m, aim);
        if (g != null) action.gripAt = g;
        if (m.toss != null) {
            action.waitAt = m.load.get(1).t() - 0.02;
            handWas.set(0);
            handWay.set(0);
            action.steep = TitanEngine.rng.nextDouble();
            action.turns =
                    MoveLibrary.rule("slab", "turnLeast", 0.5)
                            + TitanEngine.rng.nextDouble()
                                    * Math.max(
                                            0,
                                            m.toss.turns
                                                    - MoveLibrary.rule("slab", "turnLeast", 0.5));
            action.skew = (TitanEngine.rng.nextDouble() - 0.5) * 1.2;
            speed.set(0);
            seen = null;
        }
        action.event = this::event;
        meter = TitanEngine.meter();
        TitanEngine.log(
                String.format(
                        "ATTACK %s: %s with its %s at %s, %.0f blocks away%s",
                        root.name,
                        m.name,
                        action.with(),
                        t.name(),
                        Math.hypot(t.pos().x - k.centre().x, t.pos().z - k.centre().z),
                        hurts ? "" : ", harmless"));
    }

    private void start(
            ImprovisedAttacks.Plan p, Foe t, boolean hurts, @Nullable ImprovisedAttacks.Slap slap) {
        KinematicRig.Limb l = p.limb();
        if (hurts && slap == null && spares(t)) return;
        if (l != null && l.end == null && !p.stump() && k.learn.wrongArm()) {
            pause = 1.5 * Math.sqrt(s);
            return;
        }
        wide = l != null && slap == null ? k.learn.miss() : new double[2];
        quiet = false;
        begins(p.name(), t, hurts && slap == null);
        this.hurts = hurts;
        twice = p.name().equals(last);
        last = p.name();
        hit.clear();
        digWait = shakeAgain = 0;
        speed.set(0);
        seen = null;
        aim(t);
        action = k.start(p, aim);
        if (slap != null) {
            SensorySystem.Clue c = clue;
            Vector3d at = new Vector3d(t.pos());
            action.self = c == null ? () -> at : c::place;
            action.outward.set(slap.outward());
            action.on = slap.on();
        }
        action.event = this::event;
        meter = TitanEngine.meter();
        TitanEngine.log(
                String.format(
                        "ATTACK %s: %s (made up) with its %s at %s, %.0f blocks away, %s%s%s",
                        root.name,
                        p.name(),
                        action.with(),
                        t.name(),
                        Math.hypot(t.pos().x - k.centre().x, t.pos().z - k.centre().z),
                        k.posture(),
                        without(),
                        hurts ? "" : ", harmless"));
    }

    private String without() {
        StringBuilder b = new StringBuilder();
        for (TitanBody.Member m : k.members())
            for (KinematicRig.Bone x : m.bones())
                if (!x.alive()) {
                    b.append(b.isEmpty() ? " without " : ", ")
                            .append(x == m.bones()[0] ? "its " : "the end of its ")
                            .append(m.what());
                    break;
                }
        if (!k.head.alive()) b.append(b.isEmpty() ? " without " : ", ").append("its head");
        return b.toString();
    }

    private void waitMade(List<Foe> all, @Nullable Foe t, double dt) {
        if (t == null || (waitingFor -= dt) < 0) {
            notStarted(
                    t == null
                            ? "nobody here"
                            : "it never got the chance: " + k.stance() + without());
            k.halt();
            return;
        }
        if (!k.ready()) {
            if (!k.hasGoal) k.plant();
            return;
        }
        if ((looked -= dt) > 0) return;
        looked = 0.25;
        if (waiting.equals("swat") || waiting.equals("shield")) {
            List<ImprovisedAttacks.Plan> l = k.air(waiting, meets(t, 1), TitanEngine.rng);
            if (l.isEmpty()) come(t, 0);
            else {
                started(waiting);
                waiting = null;
                k.halt();
                start(l.get(0), t, false, null);
            }
            return;
        }
        if ((waiting.equals("slap") || waiting.equals("brush")) && !blind) {
            TitanMind.Touch how = touch(t);
            Grip g = how == TitanMind.Touch.ON || how == TitanMind.Touch.IN ? grip(t, how) : null;
            if (g != null) {
                boolean wipe = waiting.equals("brush");
                started(waiting);
                waiting = null;
                hand(t, how, g, wipe ? ImprovisedAttacks.brush(g.with) : g.with, false, false);
            }
            return;
        }
        if (waiting.equals("slap")) {
            List<ImprovisedAttacks.Slap> l =
                    clue == null || !clue.body
                            ? List.of()
                            : k.slaps(t.pos(), clue.on, TitanEngine.rng);
            if (!l.isEmpty()) {
                started(waiting);
                waiting = null;
                start(l.get(0).plan(), t, false, l.get(0));
            }
            return;
        }
        boolean on = waiting.equals("rock") || waiting.equals("buck") || on(t) != null;
        k.waited = nothing;
        for (ImprovisedAttacks.Plan p : k.plans(t.pos(), on, ground, TitanEngine.rng))
            if (p.name().equals(waiting)) {
                started(waiting);
                waiting = null;
                nothing = 0;
                k.halt();
                start(p, t, false, null);
                return;
            }
        k.faceWithin = 22;
        come(t, 0);
    }

    @Nullable
    private Foe target(List<Foe> all, boolean creativeToo, double range) {
        if (k.head.alive()) return nearest(all, creativeToo, range);
        clue = senses.best(time);
        Vector3d p = clue == null ? null : clue.place();
        if (p != null) return Foe.guess(p);
        if (guess == null || time > guessUntil) {
            guess = senses.anywhere(k.centre(), k.groundY());
            guessUntil = time + 15;
        }
        return Foe.guess(new Vector3d(guess));
    }

    @Nullable private Vector3d guess;
    private double guessUntil;

    private void eyes(List<Foe> all, double dt) {
        boolean was = blind;
        blind = !k.head.alive();
        if (blind != was || !knows) {
            if (blind) {
                if (knows) senses.drop(SensorySystem.Kind.SEEN);
                if (lastSeen != null) {
                    Vector3d at = lastSeen;
                    senses.add(SensorySystem.Kind.SEEN, false, time, skill(), () -> at);
                }
                k.halt();
                k.hasLook = false;
                TitanEngine.log(
                        "BLIND "
                                + root.name
                                + ": its head is gone, from now on it only knows what it feels and"
                                + " hears"
                                + (lastSeen == null
                                        ? ""
                                        : "; last saw somebody at "
                                                + TitanEngine.formatVector(lastSeen)));
            } else if (was) {
                senses.clear();
                pause = Math.max(pause, 2.5 * Math.sqrt(s));
                TitanEngine.log(
                        "BLIND " + root.name + ": its head is back, it sees again in a moment");
            }
            knows = true;
            clue = told = null;
            lastSeen = null;
        }
        if (!blind) {
            Foe f = nearest(all, false, MoveLibrary.rule("brain", "range", 80) * Math.max(1, s));
            lastSeen = f == null ? null : new Vector3d(f.pos());
            return;
        }
        if ((sense -= dt) > 0) return;
        sense = 0.4;
        for (Foe f : all) {
            if (f.creative()) continue;
            TitanPart on = on(f);
            if (on != null) {
                Vector3d at = on.rot.transformInverse(new Vector3d(f.pos()).sub(on.pos)),
                        before = onIt.put(f.who(), at);
                if (f.loud() > 0 && before != null && before.distance(at) > 0.35)
                    senses.add(
                            SensorySystem.Kind.WEIGHT,
                            true,
                            on.name,
                            time,
                            skill(),
                            () -> spot(on, at));
                continue;
            }
            onIt.remove(f.who());
            double far = Math.hypot(f.pos().x - k.centre().x, f.pos().z - k.centre().z);
            if (f.loud() == 0
                    || !f.onGround() && f.loud() < 2
                    || far > (f.loud() == 2 ? 12 : 5) * s + 4
                    || TitanEngine.rng.nextDouble() > KinematicRig.lerp(0.5, 0.95, skill()))
                continue;
            Vector3d at = new Vector3d(f.pos());
            senses.add(SensorySystem.Kind.STEPS, false, time, skill(), () -> at);
        }
    }

    private double skill() {
        return k.learn.missing() ? k.learn.skill() : 1;
    }

    @Nullable
    private Vector3d spot(TitanPart p, Vector3d local) {
        if (p.grid == null
                || p.state != TitanPart.State.ATTACHED && p.state != TitanPart.State.HOVER
                || TitanEngine.root(p) != root) return null;
        return p.rot.transform(new Vector3d(local)).add(p.pos);
    }

    public static void felt(TitanPart p, int x, int y, int z, @Nullable Ref<EntityStore> by) {
        felt(p, x, y, z, by, 15);
    }

    public static void felt(
            TitanPart p, int x, int y, int z, @Nullable Ref<EntityStore> by, double hp) {
        if (TitanNatureConfig.shrugs(p, x, y, z, hp)) return;
        struck(p, x, y, z, by, hp);
        TitanPart root = TitanEngine.root(p);
        World w = TitanEngine.world;
        if (root.walker == null || root.walker.head.alive() || root.dying != null || w == null)
            return;
        TitanCombatController f = of(w, root);
        Vector3d at = new Vector3d(x + 0.5, y + 0.5, z + 0.5).sub(p.pivot), here = f.spot(p, at);
        if (here == null) return;
        f.senses.add(SensorySystem.Kind.HIT, true, p.name, f.time, f.skill(), () -> f.spot(p, at));
        PlayerRef who =
                by == null || !by.isValid()
                        ? null
                        : by.getStore().getComponent(by, PlayerRef.getComponentType());
        if (who == null || who.getTransform() == null) return;
        Vector3d way = new Vector3d(who.getTransform().getPosition()).sub(here);
        if (way.length() < 9) return;
        double a = Math.atan2(way.x, way.z) + (TitanEngine.rng.nextDouble() - 0.5) * 0.6,
                far = (18 + 20 * TitanEngine.rng.nextDouble()) * f.s;
        Vector3d from =
                new Vector3d(
                        f.k.centre().x + Math.sin(a) * far,
                        f.k.groundY(),
                        f.k.centre().z + Math.cos(a) * far);
        f.senses.add(SensorySystem.Kind.SHOT, false, f.time, f.skill(), () -> from);
    }

    private void feel(List<Foe> all) {
        k.faceWithin = 22;
        if (pause > 0) return;
        clue = senses.best(time);
        Vector3d at = clue == null ? null : clue.place();
        if (at != null) {
            if (told == null || told.kind != clue.kind || clue.since - told.since > 2) {
                told = clue;
                feelUntil = nothing = 0;
                TitanEngine.log(
                        String.format(
                                "BLIND %s: %s, %.1f s ago, %.0f%% sure, at %s%s",
                                root.name,
                                clue.kind.what,
                                clue.age(time),
                                100 * clue.sure(time),
                                TitanEngine.formatVector(at),
                                truth(all, at)));
            }
            SensorySystem.Clue c = clue;
            if (c.body) {
                onItself(at);
                return;
            }
            if (!think(Foe.guess(at), Math.hypot(at.x - k.centre().x, at.z - k.centre().z), null))
                senses.drop(c);
            else if (action != null) senses.used(c);
            return;
        }
        if (feelUntil > time) return;
        if (!k.ready()) {
            k.halt();
            k.plant();
            return;
        }
        double q = TitanEngine.rng.nextDouble();
        Vector3d any = senses.anywhere(k.centre(), k.groundY());
        String what;
        if (q < 0.25) {
            k.halt();
            feelUntil = time + 1.5 + 1.5 * TitanEngine.rng.nextDouble();
            what = "stops and listens";
        } else if (q < 0.5) {
            k.go(any.x, any.y, any.z, 8 * s, 3 * s);
            feelUntil = time + (3 + 2 * TitanEngine.rng.nextDouble()) * Math.sqrt(s);
            what = "turns and feels its way to " + TitanEngine.formatVector(any);
        } else {
            looked = nothing = 0;
            think(Foe.guess(any), Math.hypot(any.x - k.centre().x, any.z - k.centre().z), null);
            if (action == null) {
                feelUntil = time + 2 * Math.sqrt(s);
                what = "feels its way to " + TitanEngine.formatVector(any);
            } else what = "swings wide at " + TitanEngine.formatVector(any);
        }
        TitanEngine.log("BLIND " + root.name + ": no clue, " + what + truth(all, any));
    }

    private static String truth(List<Foe> all, Vector3d at) {
        double d = 1e9;
        for (Foe f : all) d = Math.min(d, f.pos().distance(at));
        return all.isEmpty()
                ? ", nobody is here"
                : String.format(" (the nearest player is really %.1f blocks from there)", d);
    }

    private void onItself(Vector3d at) {
        if (!k.ready()) {
            k.halt();
            k.plant();
            return;
        }
        Foe t = Foe.guess(at);
        SensorySystem.Clue c = clue;
        List<ImprovisedAttacks.Slap> slaps = k.slaps(at, clue.on, TitanEngine.rng);
        List<ImprovisedAttacks.Plan> body = k.plans(at, true, ground, TitanEngine.rng);
        if (!slaps.isEmpty()
                && (body.isEmpty()
                        || !last.equals("slap")
                        || TitanEngine.rng.nextDouble() < 0.75)) {
            ImprovisedAttacks.Slap p = slaps.get(0);
            for (ImprovisedAttacks.Slap q : slaps)
                if (q.plan().limb().upper.pos.distance(at) < p.plan().limb().upper.pos.distance(at))
                    p = q;
            start(p.plan(), t, true, p);
        } else if (!body.isEmpty()) {
            ImprovisedAttacks.Plan p = ImprovisedAttacks.pick(body, last, TitanEngine.rng);
            double left =
                    (at.x - k.middle().x) * Math.cos(k.yaw())
                            - (at.z - k.middle().z) * Math.sin(k.yaw());
            if (p.name().equals("roll"))
                p =
                        new ImprovisedAttacks.Plan(
                                p.name(), p.move(), null, false, left > 0 ? -1 : 1, p.weight());
            start(p, t, true, null);
        }
        if (action != null) senses.used(c);
    }

    private void selfHit(Store<EntityStore> es, TitanAttack a) {
        if (MoveLibrary.rule("selfDamage", "on", 1) == 0) return;
        double r = MoveLibrary.rule("selfDamage", "radius", 3.2) * Math.max(0.7, s),
                hp =
                        MoveLibrary.rule("selfDamage", "hp", 90)
                                * (blind ? 1 : TitanMind.n("off", "self", 0.6));
        Vector3d at = new Vector3d(a.strike);
        for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
            if (p.grid == null
                    || TitanEngine.root(p) != root
                    || p.state != TitanPart.State.ATTACHED && p.state != TitanPart.State.HOVER)
                continue;
            if (a.uses(p.name)) continue;
            TitanPartDamageHandler.SelfHit h = TitanPartDamageHandler.hurtOwn(es, p, at, r, hp);
            if (h.touched() > 0)
                TitanEngine.log(
                        String.format(
                                "SELFHIT %s: %d blocks broken, %d damaged, %.0f HP taken at %s,"
                                        + " went by: %s%s",
                                p.name,
                                h.broken(),
                                h.touched() - h.broken(),
                                h.hp(),
                                TitanEngine.formatVector(at),
                                !blind ? "its eyes" : clue == null ? "nothing" : clue.kind.what,
                                h.neck() < 0 ? "" : ", " + h.neck() + " neck blocks left"));
        }
    }

    private void begins(String name, Foe t, boolean hurts) {
        met = false;
        there = null;
        if (!hurts) return;
        mind.blow();
        if (tactics.rages()
                && TitanEngine.rng.nextDouble() < TitanMind.n("fight", "turns", 0.3)
                && mind.turns())
            TitanEngine.log("MIND " + root.name + ": turns on " + mind.about.name);
        double[] wild = tactics.starts(name, t.who());
        if (wild != null && !k.learn.stumbling()) {
            wide = new double[] {wide[0] + wild[0], wide[1] + wild[1]};
            if (tactics.late()) {
                Vector3d v = before.get(t.who());
                if (v != null) there = new Vector3d(v);
            }
        }
        double[] lead = tactics.lead(t.who());
        if (lead != null && wild == null) {
            wide = new double[] {wide[0] + lead[0], wide[1] + lead[1]};
            TitanEngine.log(
                    String.format(
                            "MIND %s: knows which way %s goes, strikes %.0f blocks beside and %.0f"
                                    + " behind them",
                            root.name, t.name(), lead[0], lead[1]));
        }
    }

    @Nullable private double[] feint;
    private final Map<Object, Double> feinted = new HashMap<>();

    private boolean feints(List<Foe> all) {
        TitanMind.Known a = mind.about;
        if (mind.want != TitanMind.Want.WARN
                || a == null
                || a.warned < 1
                || mind.decided()
                || !mind.mayHurt) return false;
        if (!TitanNatureConfig.of(k.shape.kind).equals("warns")
                || time - feinted.getOrDefault(a.id, -1e9)
                        < TitanNatureConfig.warn(k.shape.kind, "again", 40)) return false;
        Foe t = null;
        for (Foe f : all) if (f.who() == a.id) t = f;
        if (t == null || on(t) != null) return false;
        double side = TitanEngine.rng.nextBoolean() ? 1 : -1,
                miss = TitanNatureConfig.warn(k.shape.kind, "miss", 8) * s;
        double y = k.yaw(),
                x = t.pos().x + side * miss * Math.cos(y),
                z = t.pos().z - side * miss * Math.sin(y);
        Vector3d at = new Vector3d(x, t.pos().y, z), still = new Vector3d();
        for (String name : TitanNatureConfig.feints(k.shape.kind)) {
            MoveLibrary.Move m = k.moves().get(name);
            if (m == null || k.cannot(m) != null || k.rider(m) != 0 || !k.fits(m, at, still))
                continue;
            feinted.put(a.id, time);
            feint = new double[] {side * miss, 0};
            try {
                start(m, t, false);
            } finally {
                feint = null;
            }
            if (action == null) return false;
            mind.warned();
            life.stop();
            life.now = "strikes past " + a.name + " on purpose: a warning";
            TitanEngine.log(
                    String.format(
                            "WARN %s: %s past %s on purpose, %.0f blocks beside them",
                            root.name, name, a.name, miss));
            return true;
        }
        return false;
    }

    private void aim(Foe t) {
        double y = k.yaw();
        if (there != null) {
            aim.set(there);
            return;
        }
        aim.set(
                t.pos().x + wide[0] * Math.cos(y) + wide[1] * Math.sin(y),
                t.pos().y,
                t.pos().z - wide[0] * Math.sin(y) + wide[1] * Math.cos(y));
    }

    private void play(Store<EntityStore> es, List<Foe> all, double dt) {
        TitanAttack a = action;
        if (a.done) {
            if (!a.aborted()) k.learn.did("swing", wide[0] == 0 && wide[1] == 0);
            finish();
            return;
        }
        if (!orderQueue.isEmpty()
                && !a.aborted()
                && a.t >= a.move.with("chain", a.move.end)
                && (a.toss == null || a.released)) {
            a.handoff();
            finish();
            return;
        }
        if (!a.aborted() && a.lost(slab != null)) {
            TitanEngine.log(
                    "ATTACK " + root.name + ": " + a.move.name + " broken off, it lost a limb");
            a.abort();
            dropSlab();
            pause = 3 * Math.sqrt(s);
        }
        if (held != null) carries(es, all, a, dt);
        if (a.aborted()) return;
        Foe t =
                playAt != null
                        ? Foe.guess(
                                new Vector3d(
                                        playAt.x,
                                        Double.isNaN(playAt.y) ? k.groundY() : playAt.y,
                                        playAt.z))
                        : blind || quiet
                                ? null
                                : hurts && !brain && known(all, mind.about) != null
                                        ? known(all, mind.about)
                                        : nearest(all, !hurts, 9e9);
        if (ears != null
                && t != null
                && hurts
                && !brain
                && lives()
                && (!a.locked || a.secret())
                && touch(t) == TitanMind.Touch.NONE) {
            double still = ears.quiet(t.who(), time);
            t = a.secret() && still > HearingSensor.doubts() ? null : feels(t);
            if (t == null) {
                TitanEngine.log(
                        String.format(
                                "EARS %s: has felt nothing of them for %.1f s, breaks off its %s",
                                root.name, still, a.move.name));
                a.abort();
                return;
            }
        }
        if (t != null
                && hurts
                && !quiet
                && !a.locked
                && !a.striking()
                && k.ban != null
                && sheltered(t)) {
            TitanEngine.log(
                    "ATTACK "
                            + root.name
                            + ": "
                            + a.move.name
                            + " broken off, "
                            + t.name()
                            + " is where somebody lives");
            a.abort();
            dropSlab();
            return;
        }
        if (t != null) {
            if (hurts) tactics.sees(a.locked, a.striking(), t.pos());
            aim(t);
            if (a.toss != null && !a.planned) {
                if (seen != null && seen.distance(t.pos()) < 3)
                    speed.lerp(new Vector3d(t.pos()).sub(seen).mul(1 / dt), 0.12);
                seen = new Vector3d(t.pos());
                double far = Math.hypot(aim.x - k.centre().x, aim.z - k.centre().z),
                        fly = Math.min(2.5, far / (28 * Math.sqrt(s)) + 0.4),
                        ahead = MoveLibrary.rule("slab", "leadShare", 0.7) * fly;
                a.target
                        .set(aim)
                        .add(
                                KinematicRig.clamp(speed.x * ahead, -14, 14),
                                0,
                                KinematicRig.clamp(speed.z * ahead, -14, 14));
            } else if (a.air) {
                if (!a.locked)
                    a.target
                            .set(meets(t, a.left()))
                            .add(wide[0] * Math.cos(k.yaw()), 0, -wide[0] * Math.sin(k.yaw()));
            } else if (!a.locked) a.target.set(aim);
        }
        if (a.waitAt < 9 && a.t >= a.waitAt - 1e-6 && (digWait += dt) > 5) {
            TitanEngine.log("ATTACK " + root.name + ": the ground did not come loose");
            a.abort();
            dropSlab();
            return;
        }
        if (hunt != null) current(es, all, a, dt);
        if (!a.striking()) return;
        if (a.grinds()) rubs(es, all, dt);
        boolean made = a.move.made, slap = a.self != null;
        if (a.shakes()) shakeOff(es, all, dt);
        if (a.ploughs()) {
            if (SleepingTitanManager.clock % 2 == 0) flatten();
        }
        if (a.gouges() && SleepingTitanManager.clock % 2 == 0) {
            Vector3d at = new Vector3d(a.tip());
            Vector3d dir = a.way() != null ? new Vector3d(a.way()) : null;
            SafeExecutor.on(
                    w,
                    () -> {
                        if (at.y <= k.groundY() + 3.5 * s)
                            TerrainImpactHandler.gougeGround(
                                    w,
                                    root,
                                    new Vector3d(at.x, k.groundY(), at.z),
                                    5.2 * s,
                                    3.6 * s,
                                    s,
                                    dir);
                    });
        }
        if (!quiet && !slap)
            for (Foe f : beasts(es, a.tip(), 65 * s)) {
                double off = a.reach(new Vector3d(f.pos()).add(0, 0.6, 0)),
                        wideBy = MoveLibrary.rule("hit", "armRadius", 4.5) * s + 1.5;
                if (off > wideBy || hit.contains(f.id()) || on(f) != null && !a.riders()) continue;
                hit.add(f.id());
                Vector3d way = a.way();
                if (way == null || way.lengthSquared() < 1e-4) way = away(f.pos(), a.from(), 1);
                else way = new Vector3d(way);
                hurt(
                        es,
                        f,
                        a.move.name,
                        heavy(
                                root.className,
                                way.normalize(knock(a.move.name)).add(0, 10.5, 0),
                                1 - off / wideBy),
                        true);
            }
        for (Foe f : all) {
            double off = a.reach(new Vector3d(f.pos()).add(0, 0.9, 0)),
                    wideBy =
                            (a.air
                                                    ? TitanMind.n("air", "radius", 3.4)
                                                    : slap && !blind
                                                            ? TitanMind.n("off", "radius", 4.2)
                                                            : MoveLibrary.rule(
                                                                    "hit", "armRadius", 5.6))
                                            * s
                                    + 0.8;
            if (hit.contains(f.who()) || off > wideBy) continue;
            if (on(f) != null && !slap && !a.riders()) continue;
            hit.add(f.who());
            if (a.move.name.equals("brush")) {
                TitanPart on = on(f);
                boolean holds = on != null && onLedge(on, f.pos()),
                        not = !hurts || f.creative() || InteriorRoomManager.inside(f.who());
                TitanEngine.log(
                        "OFF "
                                + root.name
                                + ": wipes over "
                                + f.who().getUsername()
                                + (holds
                                        ? ", who holds on to a ledge"
                                        : not
                                                ? " (left out: "
                                                        + (f.creative() ? "creative" : "harmless")
                                                        + ")"
                                                : ", who is pushed off"));
                if (!holds && !not) {
                    Vector3d dir = a.outward.mul(1, 0, 1, new Vector3d());
                    if (dir.lengthSquared() < 1e-4) dir = away(f.pos(), root.pos, 1);
                    push(es, f, dir.normalize(knock("brush")).add(0, 4, 0));
                }
                continue;
            }
            if (a.grips() && held == null && seizes(f)) {
                hurt(es, f, a.move.name, null, hurts);
                continue;
            }
            Vector3d way = a.way();
            if (way == null || way.lengthSquared() < 1e-4) way = away(f.pos(), a.from(), 1);
            hurt(
                    es,
                    f,
                    a.move.name,
                    heavy(
                            root.className,
                            way.normalize(knock(a.move.name))
                                    .add(
                                            0,
                                            !made
                                                    ? 9
                                                    : a.move.name.equals("kick")
                                                                    || a.move.name.equals("roll")
                                                            ? 11
                                                            : 8,
                                            0),
                            1 - off / wideBy),
                    hurts);
        }
    }

    @Nullable private PlayerRef held;
    private double heldFor, heldHurt;
    private boolean heldSoft;
    private final Vector3d grip = new Vector3d(), gripMoves = new Vector3d();
    private static final Map<java.util.UUID, Long> soft =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<java.util.UUID, Long> dropped =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static double mostFall(java.util.UUID id) {
        Long t = dropped.remove(id);
        return t == null || TitanEngine.ticks > t ? 1e9 : TitanMind.n("air", "dropHurts", 0.6);
    }

    public static boolean softly(java.util.UUID id) {
        Long t = soft.get(id);
        if (t == null) return false;
        if (TitanEngine.ticks < t) return true;
        soft.remove(id);
        return false;
    }

    private boolean seizes(Foe f) {
        if (f.creative()
                || f.who() == null
                || InteriorRoomManager.inside(f.who())
                || GrappleRigController.hooked(f.who().getUuid())) return false;
        held = f.who();
        heldFor = 0;
        heldSoft = !hurts;
        grip.set(action.grip());
        gripMoves.zero();
        TitanEngine.log(
                "ATTACK "
                        + root.name
                        + ": has "
                        + f.name()
                        + " in its claws, "
                        + Math.round(f.pos().distance(grip))
                        + " blocks from its grip"
                        + (heldSoft ? ", harmless: they will come down softly" : ""));
        return true;
    }

    private void carries(Store<EntityStore> es, List<Foe> all, TitanAttack a, double dt) {
        Foe f = null;
        for (Foe g : all) if (g.who() == held) f = g;
        heldFor += dt;
        Vector3d now = a.grip();
        gripMoves.lerp(new Vector3d(now).sub(grip).div(dt), 0.5);
        grip.set(now);
        String why =
                f == null
                        ? "they are gone"
                        : dead(f)
                                ? "they are dead"
                                : f.creative()
                                        ? "they are in creative now"
                                        : GrappleRigController.hooked(held.getUuid())
                                                ? "their cable pulls them out"
                                                : a.aborted() || !a.holds()
                                                        ? "lets go"
                                                        : mind.unhurt() < heldFor - 0.15
                                                                        && !a.firm()
                                                                ? "it hurts"
                                                                : f.pos().distance(now)
                                                                                > 9 * s
                                                                                        + 8
                                                                                        + (heldFor
                                                                                                        < 1.5
                                                                                                ? 24
                                                                                                        * s
                                                                                                : 0)
                                                                        ? "they slipped out"
                                                                        : null;
        if (why != null) {
            letsGo(why);
            return;
        }
        Vector3d v = new Vector3d(now).sub(f.pos()).mul(6).add(gripMoves);
        if (heldFor < 0.8) v.y = Math.max(v.y, 9);
        if (v.length() > 60) v.normalize(60);
        speeds(es, f.ref(), v);
    }

    private void letsGo(String why) {
        PlayerRef p = held;
        held = null;
        Ref<EntityStore> r = p.getReference();
        if (r == null || !r.isValid() || r.getStore().getExternalData().getWorld() != w) {
            TitanEngine.log("ATTACK " + root.name + ": lets go of " + p.getUsername() + ": " + why);
            return;
        }
        if (why.equals("lets go") && action != null && !action.aborted())
            dropped.put(p.getUuid(), TitanEngine.ticks + 30L * 8);
        if (heldSoft) soft.put(p.getUuid(), TitanEngine.ticks + 30L * 12);
        Vector3d at = p.getTransform() == null ? grip : p.getTransform().getPosition();
        double g =
                TitanEngine.groundTop(
                        w,
                        (int) Math.floor(at.x),
                        (int) Math.floor(at.z),
                        (int) at.y + 1,
                        (int) at.y - 60);
        TitanEngine.log(
                String.format(
                        "ATTACK %s: lets go of %s after %.1f s, %.0f blocks over the ground: %s",
                        root.name, p.getUsername(), heldFor, at.y - g, why));
        if (!why.startsWith("their cable"))
            speeds(
                    r.getStore(),
                    r,
                    new Vector3d(
                            gripMoves.x * 0.5, Math.min(2, gripMoves.y * 0.3), gripMoves.z * 0.5));
    }

    private static void speeds(Store<EntityStore> es, Ref<EntityStore> who, Vector3d v) {
        com.hypixel.hytale.server.core.modules.physics.component.Velocity q =
                es.getComponent(
                        who,
                        com.hypixel.hytale.server.core.modules.physics.component.Velocity
                                .getComponentType());
        if (q != null) q.addInstruction(v, null, ChangeVelocityType.Set);
    }

    private void flatten() {
        if (MoveLibrary.rule("crater", "on", 1) == 0) return;
        Vector3d face = k.face(),
                hips = k.hips(),
                at = new Vector3d(hips).lerp(face, TitanEngine.rng.nextDouble());
        int r = (int) Math.ceil(7 * s),
                x0 = (int) Math.floor(at.x),
                z0 = (int) Math.floor(at.z),
                g0 = (int) k.groundY();
        if (nearSpawn(w, at)) return;
        SafeExecutor.on(
                w,
                () -> {
                    SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                    int n = 0;
                    for (int i = 0; i < 60 && n < 25; i++) {
                        int x = x0 - r + TitanEngine.rng.nextInt(2 * r + 1),
                                z = z0 - r + TitanEngine.rng.nextInt(2 * r + 1);
                        double g = TitanEngine.groundTop(w, x, z, g0 + 5, g0 - 6);
                        if (Double.isNaN(g)) continue;
                        for (int y = (int) g; y < (int) g + 2; y++) {
                            int id = TitanEngine.worldBlock(w, x, y, z);
                            if (id <= 0
                                    || !TitanEngine.blockName(id).startsWith("Plant_")
                                    || !mayChange(w, eye, x, y, z, id)) continue;
                            BlockReleaseQueue.set(
                                    w,
                                    x,
                                    y,
                                    z,
                                    id,
                                    0,
                                    0,
                                    0,
                                    n++ % 8 == 0 ? 0 : BlockReleaseQueue.SILENT);
                        }
                    }
                });
    }

    private boolean popOrderQueue() {
        while (!orderQueue.isEmpty()) {
            QueuedOrder next = orderQueue.pollFirst();
            String mv = next.move();
            Vector3d spot = next.atSpot();
            ordered = time + 45;
            String cue = asCue(mv);
            if (cue != null) {
                cued(k.cueHolds());
                String said = k.cue(cue, spot != null ? spot : new Vector3d(root.pos));
                TitanEngine.log("FIGHT " + root.name + ": chained cue " + cue + " -> " + said);
                return true;
            }
            if (mv.equals("throw")) {
                waitAt = spot;
                mv = style();
            }
            if (k.moves().containsKey(mv) && k.cannot(k.moves().get(mv)) == null) {
                Foe t =
                        spot != null
                                ? Foe.guess(
                                        new Vector3d(
                                                spot.x,
                                                Double.isNaN(spot.y) ? k.groundY() : spot.y,
                                                spot.z))
                                : target(foes(w.getEntityStore().getStore()), true, 9e9);
                if (t != null) {
                    playAt = spot;
                    pause = 0;
                    TitanEngine.log("FIGHT " + root.name + ": seamless chain -> " + mv);
                    start(k.moves().get(mv), t, false);
                    return true;
                }
            }
            waitAt = spot;
            waiting = mv;
            made = k.madeUp().contains(mv);
            waitingFor = 15;
            return true;
        }
        return false;
    }

    private void finish() {
        dropSlab();
        ticks();
        if (action != null && (action.move.name.equals("roll") || action.move.name.equals("drop")))
            pause =
                    Math.max(
                            pause,
                            MoveLibrary.rule("improvised", "restAfterRoll", 3) * Math.sqrt(s));
        if (held != null) letsGo("it is over");
        boolean was = quiet;
        action = null;
        playAt = null;
        quiet = false;
        k.faceWithin = brain ? 22 : 35;
        if (!was && popOrderQueue()) return;
        if (was) return;
        int gone = 0;
        for (KinematicRig.Limb l : k.limbs()) if (!l.alive()) gone++;
        Vector3d to = new Vector3d(aim).sub(k.centre());
        boolean still =
                brain || mind.want == TitanMind.Want.HURT || mind.want == TitanMind.Want.SEARCH;
        double wait =
                hurts && !still
                        ? 0
                        : hurts
                                ? tactics.ends(met, Math.atan2(to.x, to.z), 1 - k.learn.skill())
                                : MoveLibrary.rule("brain", "pauseFrom", 0.85);
        pause = Math.max(pause, wait * 0.55 * (1 - 0.12 * gone));
        there = null;
        if (hurts && last.equals("swat") && !met)
            for (PlayerRef p : arcs.keySet())
                if (mind.about == null || mind.about.id == p)
                    if (p.getTransform() != null)
                        k.reflex.glance(new Vector3d(p.getTransform().getPosition()), 1.2);
        if (hurts && still)
            TitanEngine.log(
                    String.format(
                            "MIND %s: waits %.1f s: %s (%s)",
                            root.name, pause, tactics.reason, met ? "hit" : "missed"));
    }

    private void ticks() {
        if (meter != null)
            TitanEngine.log("TICKS " + root.name + ", " + last + ": " + meter.close());
        meter = null;
    }

    private void notStarted(String why) {
        TitanEngine.log("FIGHT " + root.name + ": " + waiting + " not started, " + why);
        if (waitReply != null)
            waitReply.accept(root.name + ": " + waiting + " not started, " + why);
        waiting = null;
        waitReply = null;
    }

    private void started(String move) {
        if (waitReply != null) waitReply.accept(root.name + ": " + move + " now");
        waitReply = null;
    }

    public void stop() {
        EmberProjectile.drop(root);
        if (held != null) letsGo("it is dead or taken away");
        dropSlab();
        ticks();
        if (action != null && !action.aborted()) action.abort();
        action = null;
        brain = false;
        waiting = null;
        life.stop();
    }

    private void event(String what) {
        TitanAttack a = action;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d fist = new Vector3d(a.tip()), strike = new Vector3d(a.strike);
        boolean hurts = this.hurts;
        switch (what) {
            case "tell" ->
                    SafeExecutor.on(
                            w,
                            () ->
                                    SleepingTitanManager.effect(
                                            es,
                                            "roar",
                                            new Vector3d(root.pos),
                                            0.4,
                                            s,
                                            root.name,
                                            root.className,
                                            1,
                                            root));
            case "slap" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                SleepingTitanManager.effect(
                                        es,
                                        "slam",
                                        strike,
                                        0.35,
                                        s,
                                        root.name,
                                        root.className,
                                        0.5,
                                        root);
                                selfHit(es, a);
                            });
            case "roll", "rock" ->
                    SafeExecutor.on(
                            w,
                            () ->
                                    SleepingTitanManager.effect(
                                            es,
                                            "shake",
                                            new Vector3d(root.pos),
                                            0.5,
                                            s,
                                            root.name,
                                            root.className,
                                            0.8,
                                            root));
            case "impact" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a.move.made) {
                                    SleepingTitanManager.effect(
                                            es,
                                            "slam",
                                            new Vector3d(a.lands()),
                                            0.6,
                                            s,
                                            root.name,
                                            root.className,
                                            0.8,
                                            root);
                                    return;
                                }
                                SleepingTitanManager.effect(
                                        es,
                                        "slam",
                                        strike,
                                        1,
                                        s,
                                        root.name,
                                        root.className,
                                        1,
                                        root);
                                crater(strike);
                                Ring r = new Ring();
                                r.f = this;
                                r.at = strike;
                                r.r = 4 * s;
                                r.speed = MoveLibrary.rule("wave", "speed", 24) * Math.sqrt(s);
                                r.far = runsTo(strike, MoveLibrary.rule("wave", "reach", 30) * s);
                                r.hurts = hurts;
                                rings.add(r);
                            });
            case "swell", "belly" -> {
                double sea = k.surface();
                boolean all = what.equals("belly");
                Vector3d at = all ? new Vector3d(k.centre()) : fist;
                if (!Double.isNaN(sea)) {
                    at.y = sea;
                    double q = Math.sqrt(s), from = all ? a.move.with("from", 30) * s : 3 * s;
                    for (int i = 0; i < (all ? 14 : 6); i++) {
                        double b = i * Math.PI / (all ? 7 : 3);
                        k.shows.at(
                                "splash",
                                new Vector3d(at).add(Math.sin(b) * from, 0, Math.cos(b) * from),
                                3.2 * q);
                    }
                    WaterSwellWave.start(
                            w,
                            root,
                            at,
                            from,
                            a.move.with("swellSpeed", 15) * q,
                            runsTo(at, from + a.move.with("swellReach", 60) * s),
                            a.move.with("swell", 13),
                            1.2 * q,
                            hurts);
                } else {
                    at.y = k.groundY();
                    Ring r = new Ring();
                    r.f = this;
                    r.at = at;
                    r.r = a.move.with("from", 30) * s;
                    r.speed = MoveLibrary.rule("wave", "speed", 24) * Math.sqrt(s);
                    r.far = runsTo(at, r.r + 0.8 * MoveLibrary.rule("wave", "reach", 30) * s);
                    r.hurts = hurts;
                    SafeExecutor.on(
                            w,
                            () -> {
                                SleepingTitanManager.effect(
                                        es, "slam", at, 0.9, s, root.name, root.className, 1, root);
                                rings.add(r);
                            });
                }
            }
            case "drag" ->
                    SafeExecutor.on(
                            w,
                            () ->
                                    SleepingTitanManager.effect(
                                            es,
                                            "thud",
                                            fist,
                                            0.6,
                                            s,
                                            root.name,
                                            root.className,
                                            1,
                                            root));
            case "dig" -> SafeExecutor.on(w, () -> dig(es, a));
            case "heave" ->
                    SafeExecutor.on(
                            w,
                            () ->
                                    SleepingTitanManager.effect(
                                            es,
                                            "thud",
                                            strike,
                                            0.7,
                                            s,
                                            root.name,
                                            root.className,
                                            0.6,
                                            root));
            case "release" -> throwIt();
            case "trickle" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                for (int i = 0; i < 5 + 4 * s; i++) {
                                    double b = TitanEngine.rng.nextDouble() * Math.PI * 2,
                                            r = (3 + 7 * TitanEngine.rng.nextDouble()) * s;
                                    SleepingTitanManager.dust(
                                            es,
                                            "trickle",
                                            new Vector3d(
                                                    root.pos.x + Math.cos(b) * r,
                                                    k.middle().y
                                                            + (TitanEngine.rng.nextDouble() * 14
                                                                            - 2)
                                                                    * s,
                                                    root.pos.z + Math.sin(b) * r),
                                            Math.sqrt(s));
                                }
                            });
            case "rumble" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                SleepingTitanManager.effect(
                                        es,
                                        "shake",
                                        new Vector3d(root.pos),
                                        0.5,
                                        s,
                                        root.name,
                                        root.className,
                                        1,
                                        root);
                                for (KinematicRig.Limb l : k.supports())
                                    SleepingTitanManager.dust(es, "step", new Vector3d(l.at), s);
                            });
            case "shake" ->
                    SafeExecutor.on(
                            w,
                            () ->
                                    SleepingTitanManager.effect(
                                            es,
                                            "roar",
                                            new Vector3d(root.pos),
                                            0.6,
                                            s,
                                            root.name,
                                            root.className,
                                            1,
                                            root));
            case "web" ->
                    SilkWebTrap.spits(
                            w,
                            fist,
                            strike.add(0, 0.5, 0),
                            s,
                            at -> {
                                for (Foe f : foes(w.getEntityStore().getStore()))
                                    if (f.pos().distance(at)
                                            < MoveLibrary.rule("web", "wide", 2.6) * Math.sqrt(s)
                                                    + 2) {
                                        k.caught(f.pos(), 7);
                                        TitanEngine.log(
                                                "ATTACK "
                                                        + root.name
                                                        + ": "
                                                        + f.name()
                                                        + " is caught in its web");
                                    }
                            });
            case "crumble" -> SafeExecutor.on(w, () -> crumbles(es, strike));
            case "thump" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                SleepingTitanManager.effect(
                                        es,
                                        "shake",
                                        new Vector3d(root.pos),
                                        0.4,
                                        s,
                                        root.name,
                                        root.className,
                                        0.6,
                                        root);
                                for (Vector3d v : spots)
                                    SleepingTitanManager.dust(es, "shed", v, Math.sqrt(s));
                            });
            case "loosen" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a == action && !a.aborted()) loosens(es, a.move.name, hurts);
                            });
            case "frost" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a == action && !a.aborted()) frosts(es, a, hurts);
                            });
            case "spit" -> {
                Vector3d from = new Vector3d(a.tip()), to = new Vector3d(a.strike).add(0, 0.6, 0);
                String move = a.move.name;
                double q = Math.sqrt(s), r = a.move.with("burst", 3.5) * q + 1.5;
                SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "spit", from, q, from.y));
                EmberProjectile.fly(
                        w,
                        root,
                        from,
                        to,
                        a.move.with("speed", 55) * q,
                        1.6 * q,
                        at -> blasts(at, r, move, hurts));
            }
            case "crownrain" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a == action && !a.aborted()) rains(es, a.move, hurts);
                            });
            case "embers" -> {
                if (k instanceof FlyingBody fl && a == action && !a.aborted())
                    emberShower(fl, a, hurts);
            }
            case "quills" -> {
                if (a == action && !a.aborted()) {
                    Vector3d c = k.centre().add(0, 4 * s, 0);
                    double q = Math.sqrt(s), r = 3.5 * q + 1.5;
                    for (int qi = 0; qi < 10; qi++) {
                        double ang =
                                qi * (Math.PI * 2 / 10.0) + TitanEngine.rng.nextDouble() * 0.25;
                        double dist = (16 + TitanEngine.rng.nextDouble() * 10) * s;
                        Vector3d to =
                                new Vector3d(
                                        c.x + Math.cos(ang) * dist,
                                        k.groundY() + 0.5,
                                        c.z + Math.sin(ang) * dist);
                        EmberProjectile.flyFrost(
                                w,
                                root,
                                new Vector3d(c),
                                to,
                                28 * q,
                                0.95 * q,
                                at -> blasts(at, r, "quill_barrage", hurts));
                    }
                }
            }
            case "ashcloud" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a == action && !a.aborted()) ashCloud(es, a, hurts);
                            });
            case "snowspray" ->
                    SafeExecutor.on(
                            w,
                            () -> {
                                if (a == action && !a.aborted() && a instanceof LynxStrike ls)
                                    snowSpray(es, ls, hurts);
                            });
            default -> {}
        }
    }

    private void emberShower(FlyingBody fl, TitanAttack a, boolean hurts) {
        double q = Math.sqrt(s),
                wide = a.move.with("wide", 14) * s,
                r = a.move.with("burst", 3) * q + 1;
        String move = a.move.name;
        Vector3d c = new Vector3d(a.strike);
        for (int i = 0, n = (int) a.move.with("pieces", 6); i < n; i++) {
            Vector3d from =
                    fl.wingAt(i % 2 == 0 ? 1 : -1, 0.3 + 0.6 * TitanEngine.rng.nextDouble());
            double an = TitanEngine.rng.nextDouble() * Math.PI * 2,
                    d = wide * Math.sqrt(TitanEngine.rng.nextDouble());
            Vector3d to = new Vector3d(c.x + Math.cos(an) * d, c.y + 0.5, c.z + Math.sin(an) * d);
            if (nearSpawn(w, to)) continue;
            SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "emberfall", from, q, from.y));
            EmberProjectile.fly(
                    w,
                    root,
                    from,
                    to,
                    a.move.with("speed", 26) * q,
                    0.9 * q,
                    at -> blasts(at, r, move, hurts));
        }
    }

    private void ashCloud(Store<EntityStore> es, TitanAttack a, boolean hurts) {
        double q = Math.sqrt(s),
                r = a.move.with("cloudR", 16) * s + 2,
                ahead = a.move.with("cloudAhead", 18) * s,
                high = a.move.with("cloudHigh", 12) * s;
        double yw = k.yaw();
        Vector3d c = new Vector3d(k.middle()).add(Math.sin(yw) * ahead, 0, Math.cos(yw) * ahead);
        c.y = k.groundY();
        for (int i = 0; i < 10; i++) {
            double an = i * 2.39996, d = r * Math.sqrt((i + 0.5) / 10);
            Vector3d p =
                    new Vector3d(
                            c.x + Math.cos(an) * d,
                            c.y + 1 + TitanEngine.rng.nextDouble() * high * 0.6,
                            c.z + Math.sin(an) * d);
            SleepingTitanManager.sea(w, "ashcloud", p, 1.6 * q, c.y);
        }
        if (!hurts) return;
        com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect slow =
                com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
                        .getAssetMap()
                        .getAsset("Slow");
        double secs = a.move.with("slowFor", 5);
        int n = 0;
        for (Foe f : foes(es)) {
            if (f.creative()
                    || test
                    || f.ref() == null
                    || InteriorRoomManager.inside(f.who())
                    || f.pos().y > c.y + high + 2
                    || f.pos().y < c.y - 4
                    || Math.hypot(f.pos().x - c.x, f.pos().z - c.z) > r) continue;
            var fx =
                    es.getComponent(
                            f.ref(),
                            com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
                                    .getComponentType());
            if (fx != null && slow != null)
                fx.addEffect(
                        f.ref(),
                        slow,
                        (float) secs,
                        com.hypixel.hytale.server.core.asset.type.entityeffect.config
                                .OverlapBehavior.OVERWRITE,
                        es);
            Ref<EntityStore> who = f.ref();
            for (int j = 0; j < (int) Math.ceil(secs / 0.5); j++)
                CaveLife.after(
                        w,
                        0.5 * j,
                        () -> {
                            if (!who.isValid()) return;
                            var t =
                                    es.getComponent(
                                            who,
                                            com.hypixel.hytale.server.core.modules.entity.component
                                                    .TransformComponent.getComponentType());
                            if (t == null) return;
                            Vector3d p = new Vector3d(t.getPosition());
                            SleepingTitanManager.sea(
                                    w, "blinded", new Vector3d(p.x, p.y + 1.6, p.z), 1, p.y);
                        });
            n++;
        }
        if (slow == null)
            TitanEngine.log("ATTACK " + root.name + ": no Slow effect in the game's assets");
        if (n > 0)
            TitanEngine.log(
                    String.format("ATTACK %s: its ash cloud blinds and slows %d", root.name, n));
    }

    private void snowSpray(Store<EntityStore> es, LynxStrike a, boolean hurts) {
        double q = Math.sqrt(s),
                r = a.move.with("sprayR", 9) * s + 2,
                high = a.move.with("sprayHigh", 10) * s;
        Vector3d c = a.spray(), h = k.hips();
        for (int i = 0; i < 8; i++) {
            double u = (i + 0.5) / 8;
            Vector3d p = new Vector3d(h).lerp(c, u).add(0, (1 - u) * 3 * s + 1, 0);
            SleepingTitanManager.sea(w, "snowspray", p, (0.8 + u) * q, c.y);
        }
        for (int i = 0; i < 6; i++) {
            double an = i * 2.39996, d = r * Math.sqrt((i + 0.5) / 6);
            SleepingTitanManager.sea(
                    w,
                    "snowspray",
                    new Vector3d(
                            c.x + Math.cos(an) * d,
                            c.y + 1 + TitanEngine.rng.nextDouble() * high * 0.5,
                            c.z + Math.sin(an) * d),
                    1.4 * q,
                    c.y);
        }
        if (!hurts) return;
        com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect slow =
                com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
                        .getAssetMap()
                        .getAsset("Slow");
        double secs = a.move.with("slowFor", 5);
        int n = 0;
        for (Foe f : foes(es)) {
            if (f.creative()
                    || test
                    || f.ref() == null
                    || InteriorRoomManager.inside(f.who())
                    || f.pos().y > c.y + high + 2
                    || f.pos().y < c.y - 4
                    || Math.hypot(f.pos().x - c.x, f.pos().z - c.z) > r) continue;
            var fx =
                    es.getComponent(
                            f.ref(),
                            com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
                                    .getComponentType());
            if (fx != null && slow != null)
                fx.addEffect(
                        f.ref(),
                        slow,
                        (float) secs,
                        com.hypixel.hytale.server.core.asset.type.entityeffect.config
                                .OverlapBehavior.OVERWRITE,
                        es);
            Ref<EntityStore> who = f.ref();
            for (int j = 0; j < (int) Math.ceil(secs / 0.5); j++)
                CaveLife.after(
                        w,
                        0.5 * j,
                        () -> {
                            if (!who.isValid()) return;
                            var t =
                                    es.getComponent(
                                            who,
                                            com.hypixel.hytale.server.core.modules.entity.component
                                                    .TransformComponent.getComponentType());
                            if (t == null) return;
                            Vector3d p = new Vector3d(t.getPosition());
                            SleepingTitanManager.sea(
                                    w, "snowblind", new Vector3d(p.x, p.y + 1.6, p.z), 1, p.y);
                        });
            n++;
        }
        if (slow == null)
            TitanEngine.log("ATTACK " + root.name + ": no Slow effect in the game's assets");
        if (n > 0)
            TitanEngine.log(
                    String.format("ATTACK %s: its kicked snow blinds and slows %d", root.name, n));
    }

    private void blasts(Vector3d at, double r, String what, boolean hurts) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        Set<Object> done = new HashSet<>();
        for (Foe f : anybody(es, at, r + 2))
            if (f.pos().distance(at) < r + 0.5 && done.add(f.id()))
                hurt(es, f, what, away(f.pos(), at, knock(what)).add(0, 6, 0), hurts);
    }

    private void erupts(Vector3d c) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        boolean may = !tame && mind.mayHurt;
        double q = Math.sqrt(s), r = MoveLibrary.rule("eruption", "reach", 9) * s;
        Set<Object> done = new HashSet<>();
        int n = 0;
        for (Foe f : anybody(es, c, r + 40 * s)) {
            boolean near =
                    Math.hypot(f.pos().x - c.x, f.pos().z - c.z) < r && f.pos().y > c.y - 12 * s;
            if (!near && on(f) == null || !done.add(f.id())) continue;
            hurt(
                    es,
                    f,
                    "eruption",
                    away(f.pos(), c, knock("eruption"))
                            .add(0, MoveLibrary.rule("eruption", "up", 14), 0),
                    may);
            n++;
        }
        int bombs = (int) MoveLibrary.rule("eruption", "bombs", 7);
        double br = MoveLibrary.rule("eruption", "bombBurst", 2.6) * q + 1.5;
        for (int i = 0; i < bombs; i++) {
            double a = TitanEngine.rng.nextDouble() * Math.PI * 2,
                    d =
                            KinematicRig.lerp(
                                            MoveLibrary.rule("eruption", "bombsFrom", 16),
                                            MoveLibrary.rule("eruption", "bombsTo", 45),
                                            TitanEngine.rng.nextDouble())
                                    * s;
            double x = c.x + Math.sin(a) * d,
                    z = c.z + Math.cos(a) * d,
                    g =
                            TitanEngine.groundTop(
                                    w,
                                    (int) Math.floor(x),
                                    (int) Math.floor(z),
                                    (int) c.y + 10,
                                    (int) (c.y - 120 * s));
            if (Double.isNaN(g)) continue;
            EmberProjectile.fly(
                    w,
                    root,
                    new Vector3d(c).add(0, 2 * s, 0),
                    new Vector3d(x, g + 0.5, z),
                    MoveLibrary.rule("eruption", "bombSpeed", 22) * q,
                    1.4 * q,
                    at -> blasts(at, br, "lavabomb", may));
        }
        TitanEngine.log(
                String.format(
                        "ATTACK %s: its crater erupts: %d thrown off it, %d burning rocks",
                        root.name, n, bombs));
    }

    private final List<Vector3d> spots = new ArrayList<>();
    private final List<ThrownBoulder> loose = new ArrayList<>();

    private double roof(double x, double from, double z, int far) {
        for (int y = (int) Math.floor(from); y < from + far; y++) {
            int id = TitanEngine.worldBlock(w, (int) Math.floor(x), y, (int) Math.floor(z));
            if (id == Integer.MIN_VALUE) return Double.NaN;
            if (TitanEngine.isSolid(id)) return y;
        }
        return Double.NaN;
    }

    private void crumbles(Store<EntityStore> es, Vector3d at) {
        spots.clear();
        double wide = MoveLibrary.rule("shed", "wide", 2.4) * s,
                apart = MoveLibrary.rule("shed", "spread", 9) * s,
                turn = TitanEngine.rng.nextDouble() * 6;
        int want = (int) MoveLibrary.rule("shed", "pieces", 4);
        for (int i = 0; i < 14 && spots.size() < want; i++) {
            double a = turn + i * 2.4,
                    r = i == 0 ? 0 : apart * (0.55 + 0.12 * i),
                    x = at.x + Math.cos(a) * r,
                    z = at.z + Math.sin(a) * r,
                    y = roof(x, at.y + 3, z, 75);
            if (Double.isNaN(y) || y - at.y < 6) continue;
            Vector3d p = new Vector3d(x, y, z);
            if (k.supports().stream().anyMatch(l -> l.at.distance(p) < wide + 2.5 * s + 1)
                    || spots.stream().anyMatch(v -> Math.hypot(v.x - x, v.z - z) < 2.6 * wide + 1))
                continue;
            spots.add(p);
            for (int j = 0; j < 3; j++)
                SleepingTitanManager.dust(
                        es,
                        "shed",
                        new Vector3d(p)
                                .add(
                                        (TitanEngine.rng.nextDouble() - 0.5) * 2 * wide,
                                        -0.3,
                                        (TitanEngine.rng.nextDouble() - 0.5) * 2 * wide),
                        Math.sqrt(s));
        }
        if (spots.isEmpty())
            TitanEngine.log(
                    "ATTACK "
                            + root.name
                            + ": nothing hangs over that place that it could shake loose");
    }

    @Nullable
    private List<int[]> spike(SleepingTitanManager.Eye eye, Vector3d at, double wide, double deep) {
        List<int[]> out = new ArrayList<>();
        int R = (int) Math.ceil(wide * 1.15),
                cx = (int) Math.floor(at.x),
                cz = (int) Math.floor(at.z);
        long seed = TitanEngine.rng.nextInt(1024);
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                int n = ThrownBoulder.depth(x, z, wide, deep, seed);
                double low =
                        n == 0
                                ? Double.NaN
                                : roof(cx + x + 0.5, at.y - 3, cz + z + 0.5, (int) (6 + deep));
                if (Double.isNaN(low)) continue;
                for (int y = (int) low; y < low + n + 3; y++) {
                    int id = TitanEngine.worldBlock(w, cx + x, y, cz + z);
                    if (k.rock != null && k.rock.wet(cx + x, y, cz + z)) return null;
                    if (y >= low + n) {
                        if (!TitanEngine.isSolid(id) && x * x + z * z <= 1) return null;
                        continue;
                    }
                    if (id <= 0) break;
                    if (!mayChange(w, eye, cx + x, y, cz + z, id)) return null;
                    out.add(new int[] {cx + x, y, cz + z, id});
                }
            }
        return out;
    }

    private void loosens(Store<EntityStore> es, String move, boolean hurts) {
        double wide = Math.max(1.5, MoveLibrary.rule("shed", "wide", 2.4) * s),
                deep = Math.max(3, MoveLibrary.rule("shed", "deep", 5) * s);
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        MoveLibrary.Toss how = new MoveLibrary.Toss();
        how.pieces = 1;
        how.radius = wide;
        int n = 0;
        for (Vector3d at : spots) {
            if (nearSpawn(w, at)) continue;
            double r = wide * (0.75 + 0.5 * TitanEngine.rng.nextDouble());
            List<int[]> cells =
                    spike(eye, at, r, deep * (0.8 + 0.5 * TitanEngine.rng.nextDouble()));
            if (cells == null || cells.size() < 8) continue;
            ThrownBoulder[] b = new ThrownBoulder[1];
            b[0] =
                    ThrownBoulder.tear(
                            w,
                            es,
                            root.name.substring(0, root.name.lastIndexOf('.') + 1)
                                    + "slab"
                                    + ++slabs,
                            cells,
                            how,
                            s,
                            r,
                            root,
                            done -> {
                                loose.remove(done);
                                if (done.whole()) falls(done, r, move, hurts);
                            },
                            () -> loose.remove(b[0]));
            if (!b[0].chunks.isEmpty()) {
                loose.add(b[0]);
                n++;
            }
        }
        spots.clear();
        TitanEngine.log("ATTACK " + root.name + ": shakes " + n + " piece(s) of the roof loose");
    }

    @Nullable private MoveLibrary.Move fetching;
    @Nullable private PlayerRef fetchFor;
    private boolean fetchHurts;
    private double fetchLeft, woodsAt = -1e9;
    @Nullable private Vector3d grove, fetchAt, woodsNear;
    private final Set<Long> badWood = new HashSet<>();

    private static long woodKey(Vector3d v) {
        return TitanShape.key((int) Math.floor(v.x), 0, (int) Math.floor(v.z));
    }

    @Nullable
    private Vector3d wood(MoveLibrary.Move m) {
        if (time - woodsAt < 1.5) return woodsNear;
        woodsAt = time;
        woodsNear = null;
        Vector3d c = k.centre();
        double y0 = k.groundY(),
                want = m.radius * s,
                reach = m.with("treeFind", 18) * s,
                best = 1e9,
                y = k.yaw();
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        BurrowController.Put made = PlayerClaimTracker.put(w);
        int R = (int) Math.ceil(reach), cx = (int) Math.floor(c.x), cz = (int) Math.floor(c.z);
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double dx = cx + x + 0.5 - c.x, dz = cz + z + 0.5 - c.z, d = Math.hypot(dx, dz);
                if (d > reach || d < 0.4 * want) continue;
                double g = TitanEngine.groundTop(w, cx + x, cz + z, (int) y0 + 12, (int) y0 - 12);
                if (Double.isNaN(g)) continue;
                for (int u = (int) g; u < g + 3; u++) {
                    if (!eye.at(cx + x, u, cz + z)) break;
                    int id = eye.blocks.get(cx + x, u, cz + z);
                    if (id <= 0
                            || !TitanEngine.blockName(id).startsWith("Wood_")
                            || !TitanEngine.blockName(id).contains("Trunk")) continue;
                    Vector3d at = new Vector3d(cx + x + 0.5, u, cz + z + 0.5);
                    double turn = Math.abs(KinematicRig.wrap(Math.atan2(dx, dz) - y)),
                            cost = Math.abs(d - want) + turn * want * 0.5;
                    if (cost < best
                            && !badWood.contains(woodKey(at))
                            && !made.at(cx + x, u, cz + z, id)
                            && mayChange(w, eye, cx + x, u, cz + z, id)
                            && PlayerClaimTracker.lives(
                                            w,
                                            at.x,
                                            at.z,
                                            MoveLibrary.rule("crater", "fromBases", 16))
                                    == null
                            && !nearSpawn(w, at)) {
                        best = cost;
                        woodsNear = at;
                    }
                    break;
                }
            }
        return woodsNear;
    }

    private void fetch(MoveLibrary.Move m, Foe t, boolean hurts) {
        woodsAt = -1e9;
        Vector3d g = wood(m);
        if (g == null) {
            TitanEngine.log("ATTACK " + root.name + ": no tree in reach for " + m.name);
            ready.put(m.name, time + 4);
            return;
        }
        fetching = m;
        fetchFor = t.who();
        fetchHurts = hurts;
        fetchAt = g;
        fetchLeft = m.with("treeSeconds", 8) * Math.sqrt(s);
        life.now = "goes to a tree";
        TitanEngine.log(
                String.format(
                        "ATTACK %s: picks a tree for %s at %.0f %.0f %.0f, %.1f blocks away",
                        root.name,
                        m.name,
                        g.x,
                        g.y,
                        g.z,
                        Math.hypot(g.x - k.centre().x, g.z - k.centre().z)));
    }

    private void fetches(List<Foe> all, double dt) {
        MoveLibrary.Move m = fetching;
        Foe t = null;
        for (Foe f : all) if (f.who() != null && f.who() == fetchFor) t = f;
        Vector3d g = fetchAt, c = k.centre();
        if (m == null || g == null || t == null || !k.fights() || (fetchLeft -= dt) < 0) {
            TitanEngine.log(
                    "ATTACK "
                            + root.name
                            + ": gives up going to its tree"
                            + (t == null
                                    ? ", nobody left"
                                    : fetchLeft < 0 ? ", it took too long" : ""));
            if (g != null && fetchLeft < 0) badWood.add(woodKey(g));
            fetching = null;
            fetchAt = null;
            k.halt();
            if (m != null) ready.put(m.name, time + 4);
            return;
        }
        double want = m.radius * s,
                d = Math.hypot(g.x - c.x, g.z - c.z),
                off =
                        Math.abs(
                                Math.toDegrees(
                                        KinematicRig.wrap(
                                                Math.atan2(g.x - c.x, g.z - c.z) - k.yaw())));
        double lo = m.with("treeNear", 0.75) * want, hi = m.with("treeFar", 1.05) * want;
        k.hasLook = true;
        k.look.set(g).add(0, 2, 0);
        if (d > hi) {
            k.sprint = false;
            k.go(g.x, g.y, g.z, want, 0);
            return;
        }
        if (d < lo) {
            double q = (want - d) / Math.max(1e-3, d);
            k.sprint = false;
            k.go(c.x - (g.x - c.x) * q, g.y, c.z - (g.z - c.z) * q, 0, 0);
            return;
        }
        if (off > m.with("treeAngle", 18)) {
            k.turnsTo(g);
            return;
        }
        if (!k.standing()) {
            k.plant();
            return;
        }
        fetching = null;
        fetchAt = null;
        grove = g;
        start(m, t, fetchHurts);
        grove = null;
    }

    @Nullable
    private List<int[]> tree(Vector3d at, double reach, int most) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        BurrowController.Put made = PlayerClaimTracker.put(w);
        List<int[]> touched = new ArrayList<>();
        int R = (int) Math.ceil(reach), cx = (int) Math.floor(at.x), cz = (int) Math.floor(at.z);
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                if (x * x + z * z > R * R) continue;
                double g =
                        TitanEngine.groundTop(w, cx + x, cz + z, (int) at.y + 12, (int) at.y - 12);
                if (Double.isNaN(g)) continue;
                for (int y = (int) g; y < g + 3; y++) {
                    if (!eye.at(cx + x, y, cz + z)) break;
                    int id = eye.blocks.get(cx + x, y, cz + z);
                    if (id > 0
                            && TitanEngine.blockName(id).startsWith("Wood_")
                            && TitanEngine.blockName(id).contains("Trunk")) {
                        touched.add(new int[] {cx + x, y + 1, cz + z});
                        break;
                    }
                }
            }
        touched.sort((p, q) ->
                Double.compare(
                        Math.hypot(p[0] - at.x, p[2] - at.z),
                        Math.hypot(q[0] - at.x, q[2] - at.z)));
        if (touched.isEmpty()) return new ArrayList<>();
        ForestGroveScanner g =
                new ForestGroveScanner(
                        new FootstepCrushHandler.Live(w),
                        BurrowController::leaf,
                        i -> false,
                        new HashSet<>());
        for (ForestGroveScanner.Tree tr : g.of(touched, 4)) {
            if (tr.loose
                    || tr.goes.size() > most
                    || PlayerClaimTracker.lives(
                                    w, tr.x, tr.z, MoveLibrary.rule("crater", "fromBases", 16))
                            != null
                    || nearSpawn(w, new Vector3d(tr.x, at.y, tr.z))) continue;
            boolean ok = true;
            for (int[] c : tr.goes)
                if (made.at(c[0], c[1], c[2], c[3]) || !mayChange(w, eye, c[0], c[1], c[2], c[3])) {
                    ok = false;
                    break;
                }
            if (ok) {
                TitanEngine.log(
                        String.format(
                                "ATTACK %s: tears up a tree of %d blocks at %.0f %.0f",
                                root.name, tr.goes.size(), tr.x, tr.z));
                return tr.goes;
            }
        }
        return null;
    }

    private void rains(Store<EntityStore> es, MoveLibrary.Move m, boolean hurts) {
        Vector3d crown = new Vector3d(k.head.pos);
        int n = (int) m.with("pieces", 6);
        double wide = m.with("wide", 12) * s;
        int log = TitanSpawner.blockId("Wood_Redwood_Trunk", rainIds, rainMissing),
                leaves = TitanSpawner.blockId("Plant_Leaves_Redwood", rainIds, rainMissing);
        if (log <= 0) return;
        for (int i = 0; i < 10; i++)
            SleepingTitanManager.dust(
                    es,
                    "needles",
                    new Vector3d(crown)
                            .add(
                                    (TitanEngine.rng.nextDouble() - 0.5) * wide,
                                    (TitanEngine.rng.nextDouble() - 0.7) * 12 * s,
                                    (TitanEngine.rng.nextDouble() - 0.5) * wide),
                    Math.sqrt(s));
        SleepingTitanManager.effect(es, "creak", crown, 0.8, s, root.name, root.className, 1, root);
        int made = 0;
        for (int i = 0; i < n; i++) {
            double a = TitanEngine.rng.nextDouble() * Math.PI * 2,
                    d = wide * (0.25 + 0.75 * Math.sqrt(TitanEngine.rng.nextDouble()));
            Vector3d at =
                    new Vector3d(
                            crown.x + Math.cos(a) * d,
                            crown.y - (4 + 14 * TitanEngine.rng.nextDouble()) * s,
                            crown.z + Math.sin(a) * d);
            if (nearSpawn(w, at)) continue;
            int len = 2 + (int) Math.round((1 + 3 * TitanEngine.rng.nextDouble()) * Math.sqrt(s)),
                    thick = s > 1.2 ? 2 : 1;
            boolean lying = TitanEngine.rng.nextBoolean();
            List<TitanPart.Cell> cells = new ArrayList<>();
            for (int j = 0; j < len; j++)
                for (int u = 0; u < thick; u++)
                    for (int v = 0; v < thick; v++)
                        cells.add(
                                lying
                                        ? new TitanPart.Cell(j, 1 + u, 1 + v, log, 0, 0)
                                        : new TitanPart.Cell(1 + u, j, 1 + v, log, 0, 0));
            for (int j = 0; j < 2 + len / 2; j++) {
                int e = TitanEngine.rng.nextInt(len);
                cells.add(
                        lying
                                ? new TitanPart.Cell(
                                        e,
                                        1 + thick,
                                        1 + TitanEngine.rng.nextInt(thick),
                                        leaves,
                                        0,
                                        0)
                                : new TitanPart.Cell(
                                        0, e, 1 + TitanEngine.rng.nextInt(thick), leaves, 0, 0));
            }
            Map<Long, TitanPart.Cell> one = new java.util.LinkedHashMap<>();
            for (TitanPart.Cell c : cells) one.putIfAbsent(TitanShape.key(c.x(), c.y(), c.z()), c);
            List<TitanPart.Cell> map = new ArrayList<>(one.values());
            int ox = (int) Math.floor(at.x),
                    oy = (int) Math.floor(at.y),
                    oz = (int) Math.floor(at.z);
            double mx = 0, my = 0, mz = 0;
            for (TitanPart.Cell c : map) {
                mx += c.x() + 0.5;
                my += c.y() + 0.5;
                mz += c.z() + 0.5;
            }
            Vector3d pivot = new Vector3d(mx, my, mz).div(map.size()),
                    mid = new Vector3d(pivot).add(ox, oy, oz);
            org.joml.Quaterniond back = new org.joml.Quaterniond(root.rot).conjugate();
            String name =
                    root.name.substring(0, root.name.lastIndexOf('.') + 1) + "bough" + ++slabs;
            double r = Math.max(1.5, 0.5 * len);
            List<int[]> world = new ArrayList<>();
            for (TitanPart.Cell c : map)
                world.add(new int[] {ox + c.x(), oy + c.y(), oz + c.z(), c.id()});
            TitanPart p =
                    TitanEngine.createPart(
                            w,
                            es,
                            name,
                            map,
                            root,
                            back.transform(new Vector3d(mid).sub(root.pos)),
                            pivot,
                            List.of(),
                            root.className,
                            null,
                            null,
                            null,
                            (x, z) -> TitanEngine.worldTint(w, ox + x, oz + z),
                            q -> {},
                            done -> lets(done, world, r, m.name, hurts, 0));
            if (p == null) continue;
            p.localRot.set(back);
            p.rot.identity();
            p.pos.set(mid);
            made++;
        }
        TitanEngine.log(
                "ATTACK " + root.name + ": shakes its crown, " + made + " pieces come down");
    }

    private void lets(
            TitanPart p, List<int[]> world, double r, String move, boolean hurts, int tries) {
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (p.state == TitanPart.State.ATTACHED) {
                        falls(ThrownBoulder.made(p, world), r, move, hurts);
                        return;
                    }
                    if (p.state == TitanPart.State.SPAWNING && tries < 60) {
                        lets(p, world, r, move, hurts, tries + 1);
                        return;
                    }
                    TitanEngine.log(
                            "ATTACK "
                                    + root.name
                                    + ": a bough of its crown could not be made ("
                                    + p.state
                                    + ")");
                });
    }

    private static final Map<String, Integer> rainIds =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Set<String> rainMissing =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private void falls(ThrownBoulder b, double r, String move, boolean hurts) {
        double turn = TitanEngine.rng.nextDouble() * 6, spin = 0.5 * TitanEngine.rng.nextDouble();
        DebrisPhysicsManager f =
                DebrisPhysicsManager.thrown(
                        w,
                        b,
                        s,
                        new Vector3d(Math.cos(turn), -1, Math.sin(turn)),
                        new Vector3d(Math.sin(turn) * spin, 0, -Math.cos(turn) * spin),
                        MoveLibrary.rule("shed", "gravity", 34));
        Set<Object> done = new HashSet<>();
        Store<EntityStore> es = w.getEntityStore().getStore();
        f.struck =
                at -> {
                    SleepingTitanManager.effect(
                            es, "thud", at, 0.6, s, root.name, root.className, 0.35, null);
                    for (Foe q : anybody(es, at, r + 2))
                        if (q.pos().distance(at) < r + 2 && done.add(q.id()))
                            hurt(es, q, move, away(q.pos(), at, knock(move)).add(0, 3, 0), hurts);
                };
        f.tick(es);
    }

    private static boolean mayChange(
            World w, SleepingTitanManager.Eye eye, int x, int y, int z, int id) {
        return SleepingTitanManager.unbreakable(w, Set.of(id)) == null
                && mayChange(w, eye, x, y, z);
    }

    public static boolean mayChange(World w, SleepingTitanManager.Eye eye, int x, int y, int z) {
        if (!eye.at(x, y, z) || SleepingTitanManager.inBody(w, x, y, z)) return false;
        EnvironmentSection env =
                eye.ref.getStore().getComponent(eye.ref, EnvironmentSection.getComponentType());
        Environment e = env == null ? null : Environment.getAssetMap().getAsset(env.get(x, y, z));
        return e == null || e.isBlockModificationAllowed();
    }

    public static boolean nearSpawn(World w, Vector3d at) {
        try {
            var p = w.getWorldConfig().getSpawnProvider();
            return p != null
                    && p.isWithinSpawnDistance(
                            new Vector3d(at), MoveLibrary.rule("crater", "fromSpawn", 64));
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static int earthTop(
            World w, SleepingTitanManager.Eye eye, int x, int z, int from, int to) {
        for (int y = from; y >= to; y--) {
            int id = TitanEngine.worldBlock(w, x, y, z);
            if (!TitanEngine.isSolid(id)) continue;
            String n = TitanEngine.blockName(id);
            if (!(n.startsWith("Soil_")
                    || n.startsWith("Rock_")
                    || n.startsWith("Ore_")
                    || n.startsWith("Rubble_"))) continue;
            if (SleepingTitanManager.solidUnder(eye, x, y, z) < 3) continue;
            int adj = 0;
            if (TitanEngine.isSolid(TitanEngine.worldBlock(w, x + 1, y - 2, z))) adj++;
            if (TitanEngine.isSolid(TitanEngine.worldBlock(w, x - 1, y - 2, z))) adj++;
            if (TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y - 2, z + 1))) adj++;
            if (TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y - 2, z - 1))) adj++;
            if (adj >= 2) return y;
        }
        return Integer.MIN_VALUE;
    }

    @Nullable
    private List<int[]> bowl(Vector3d at, double radius, double depth) {
        if (nearSpawn(w, at)) return null;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        List<int[]> out = new ArrayList<>();
        int R = (int) Math.ceil(radius),
                cx = (int) Math.floor(at.x),
                cz = (int) Math.floor(at.z),
                up = (int) Math.ceil(6 * s);
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double q =
                        Math.hypot(x, z) / radius
                                + 0.12 * Math.sin(x * 1.7 + cz) * Math.cos(z * 1.3 + cx);
                if (q >= 1) continue;
                int top =
                        earthTop(
                                w,
                                eye,
                                cx + x,
                                cz + z,
                                (int) (at.y + 6 + 4 * s),
                                (int) (at.y - 6 - 6 * s));
                if (top == Integer.MIN_VALUE) continue;
                int low = top - (int) Math.round(depth * (1 - q * q)) + 1;
                if (low > top || SleepingTitanManager.solidUnder(eye, cx + x, low, cz + z) < 3)
                    continue;
                int airGap = 0;
                for (int y = low; y <= top + up; y++) {
                    int id = TitanEngine.worldBlock(w, cx + x, y, cz + z);
                    if (id <= 0) {
                        if (y > top && ++airGap > 6) break;
                        continue;
                    }
                    airGap = 0;
                    if (!mayChange(w, eye, cx + x, y, cz + z, id)) return null;
                    out.add(new int[] {cx + x, y, cz + z, id});
                }
            }
        return out;
    }

    public void stompImpact(Vector3d at) {
        SafeExecutor.on(w, () -> crater(at));
    }

    private void crater(Vector3d at) {
        if (MoveLibrary.rule("crater", "on", 1) == 0) return;
        double r =
                Math.min(
                        Math.max(MoveLibrary.rule("crater", "most", 8), 8.0 * s),
                        MoveLibrary.rule("crater", "radius", 4.5) * s * 1.45);
        TerrainImpactHandler.blow(w, root, at, r + 3 + 2.0 * s, s);
        List<int[]> b = bowl(at, r, Math.min(8, 3.6 * s));
        if (b == null) {
            TitanEngine.log("ATTACK " + root.name + ": no crater, the ground is protected");
            return;
        }
        b.sort((p, q) -> q[1] - p[1]);
        if (b.size() >= 40 && DebrisSnapshotManager.live() < 24) {
            List<int[]> eject = new ArrayList<>();
            for (int i = 0; i < Math.min(180, b.size() / 4); i++) eject.add(b.get(i));
            if (eject.size() >= 12) {
                Vector3d mid = new Vector3d();
                for (int[] c : eject) mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                mid.div(eject.size());
                Vector3d out = new Vector3d(mid.x - at.x, 0, mid.z - at.z);
                if (out.lengthSquared() < 1e-4)
                    out.set(
                            TitanEngine.rng.nextDouble() - 0.5,
                            0,
                            TitanEngine.rng.nextDouble() - 0.5);
                out.normalize(10.0 * Math.sqrt(s)).add(0, 12.0 * Math.sqrt(s), 0);
                DebrisSnapshotManager.knocks(
                        w, root, eject, mid, out, new Vector3d(0.6, 0.2, -0.5), s);
                b = b.subList(eject.size(), b.size());
            }
        }
        for (int from = 0; from < b.size(); from += 200) {
            List<int[]> some = b.subList(from, Math.min(b.size(), from + 200));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(some.size(), SleepingTitanManager.blocksPerTick),
                    () -> {
                        for (int i = 0; i < some.size(); i++) {
                            int[] c = some.get(i);
                            BlockReleaseQueue.set(
                                    w,
                                    c[0],
                                    c[1],
                                    c[2],
                                    c[3],
                                    0,
                                    0,
                                    0,
                                    i % 12 == 0 ? 0 : BlockReleaseQueue.SILENT);
                        }
                    });
        }
        final List<int[]> decayList = b;
        TitanEngine.later(w, 2, () -> OverhangCollapseTracker.decayLeaves(w, decayList));
        TitanEngine.log(
                "ATTACK "
                        + root.name
                        + ": crater of "
                        + b.size()
                        + " blocks, radius "
                        + Math.round(r));
    }

    @Nullable
    private List<int[]> rock(Vector3d at, double radius, double depth) {
        if (nearSpawn(w, at)) return null;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        List<int[]> out = new ArrayList<>();
        int R = (int) Math.ceil(radius * 1.15),
                cx = (int) Math.floor(at.x),
                cz = (int) Math.floor(at.z),
                tall = (int) Math.ceil(16 * s);
        long seed = TitanEngine.rng.nextInt(1024);
        for (int x = -R; x <= R && out.size() < 32000; x++)
            for (int z = -R; z <= R && out.size() < 32000; z++) {
                int deep = ThrownBoulder.depth(x, z, radius, depth, seed);
                if (deep == 0) continue;
                int top =
                        earthTop(
                                w,
                                eye,
                                cx + x,
                                cz + z,
                                (int) (at.y + 8 + 6 * s),
                                (int) (at.y - 8 - 8 * s));
                if (top == Integer.MIN_VALUE) continue;
                int low = top - deep + 1;
                while (low <= top && SleepingTitanManager.solidUnder(eye, cx + x, low, cz + z) < 5)
                    low++;
                if (low > top) continue;
                int airGap = 0;
                for (int y = low; y <= top + tall; y++) {
                    int id = TitanEngine.worldBlock(w, cx + x, y, cz + z);
                    if (id <= 0) {
                        if (y > top && ++airGap > 4) break;
                        continue;
                    }
                    airGap = 0;
                    if (!mayChange(w, eye, cx + x, y, cz + z, id)) return null;
                    out.add(new int[] {cx + x, y, cz + z, id});
                }
            }
        if (out.size() < 12) return out;
        Map<Long, int[]> byKey = new HashMap<>(out.size() * 2);
        for (int[] c : out) byKey.put(TitanShape.key(c[0], c[1], c[2]), c);
        Set<Long> visited = new HashSet<>(out.size() * 2);
        List<int[]> best = List.of();
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] seedCell : out) {
            long sk = TitanShape.key(seedCell[0], seedCell[1], seedCell[2]);
            if (!visited.add(sk)) continue;
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            List<int[]> comp = new ArrayList<>();
            q.add(seedCell);
            while (!q.isEmpty()) {
                int[] cur = q.poll();
                comp.add(cur);
                for (int[] d : dirs) {
                    long nk = TitanShape.key(cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]);
                    int[] nb = byKey.get(nk);
                    if (nb != null && visited.add(nk)) q.add(nb);
                }
            }
            if (comp.size() > best.size()) best = comp;
        }
        return best;
    }

    private void dig(Store<EntityStore> es, TitanAttack a) {
        if (a != action || a.aborted()) return;
        Vector3d at = new Vector3d(a.strike);
        double r = a.size;
        boolean tree = a.move.with("tree", 0) > 0;
        if (tree && a.gripAt != null) {
            Vector3d h = a.hands();
            double off = Math.hypot(h.x - a.gripAt.x, h.z - a.gripAt.z),
                    most = a.move.with("treeGrip", 3) * s + 1.5;
            if (off > most) {
                TitanEngine.log(
                        String.format(
                                "ATTACK %s: its hands came down %.1f blocks from the tree (at most"
                                        + " %.1f): it lets the tree be",
                                root.name, off, most));
                badWood.add(woodKey(a.gripAt));
                a.abort();
                return;
            }
            at.set(a.gripAt);
        }
        List<int[]> b =
                tree
                        ? tree(
                                at,
                                a.gripAt != null
                                        ? a.move.with("treeGrip", 3) * s + 1.5
                                        : a.move.with("treeReach", 9) * s + 2,
                                (int) a.move.with("treeMost", 900))
                        : rock(at, r, a.toss.depth * r / a.toss.radius);
        if (tree && a.gripAt != null && (b == null || b.size() < 12))
            badWood.add(woodKey(a.gripAt));
        SleepingTitanManager.effect(
                es, tree ? "uproot" : "slam", at, 0.25, s, root.name, root.className, 0.35, root);
        if (b == null || b.size() < 12) {
            TitanEngine.log(
                    "ATTACK "
                            + root.name
                            + ": nothing to "
                            + (tree ? "tear up" : "throw")
                            + " here"
                            + (b == null ? ", the ground is protected" : ""));
            a.abort();
            return;
        }
        slab =
                ThrownBoulder.tear(
                        w,
                        es,
                        root.name.substring(0, root.name.lastIndexOf('.') + 1) + "slab" + ++slabs,
                        b,
                        a.toss,
                        s,
                        r,
                        root,
                        done -> {
                            if (a == action && !a.aborted()) a.waitAt = 9e9;
                            else {
                                if (slab == done) slab = null;
                                dropBoulder(done);
                            }
                        },
                        a::abort);
        if (slab.chunks.isEmpty()) {
            slab = null;
            return;
        }
        if (!tree) slab.captureRiders(w, es, r, root);
        TitanEngine.log(
                "ATTACK "
                        + root.name
                        + ": tears "
                        + b.size()
                        + " blocks out of the ground in "
                        + slab.chunks.size()
                        + " chunks");
    }

    public boolean carries(TitanPart p) {
        return slab != null && slab.chunks.contains(p)
                || loose.stream().anyMatch(b -> b.chunks.contains(p));
    }

    public boolean hasSlabRider(Ref<EntityStore> ref) {
        return slab != null && slab.riders.stream().anyMatch(r -> r.ref.equals(ref));
    }

    public void hold(Store<EntityStore> es) {
        for (ThrownBoulder b : loose) b.still(k.root);
        TitanAttack a = action;
        if (slab != null && !slab.ready) {
            slab.still(k.root);
            return;
        }
        if (slab == null || a == null || a.aborted() || !a.carrying()) return;
        if (!slab.whole()) {
            dropSlab();
            a.abort();
            return;
        }
        slab.hold(a, k.root, w, es);
        Vector3d hands = new Vector3d(a.hands());
        if (handWas.lengthSquared() > 0) handWay.set(hands).sub(handWas).mul(30);
        handWas.set(hands);
        double up = a.t - a.move.load.get(1).t();
        if (up < 0.05 || SleepingTitanManager.clock % 8 != 0) return;
        ThrownBoulder b = slab;
        SafeExecutor.on(
                w,
                () -> {
                    String[] of = new String[1];
                    Vector3d at =
                            b.chunks.stream().anyMatch(p -> p.grid == null) ? null : b.under(of);
                    if (at != null)
                        SleepingTitanManager.dust(es, "shed", at, 0.55 * Math.sqrt(s), of[0]);
                });
    }

    private void throwIt() {
        ThrownBoulder p = slab;
        TitanAttack a = action;
        slab = null;
        if (p == null || !p.whole()) return;
        Vector3d v = new Vector3d(a.launch), to = new Vector3d(a.landing);
        MoveLibrary.Toss how = a.toss;
        String style = how.style, move = a.move.name;
        double wide = a.size;
        Store<EntityStore> es = w.getEntityStore().getStore();
        p.releaseRiders(w, es, v);
        double hand = handWay.length(), off = hand < 1e-6 ? 180 : Math.toDegrees(handWay.angle(v));
        TitanEngine.log(
                String.format(
                        "RELEASE %s: %s, hands %.1f blocks/s, rock %.1f blocks/s, %.1f degrees"
                            + " between them, leaves %.0f degrees %s, about %.1f s in the air%s",
                        root.name,
                        style,
                        hand,
                        v.length(),
                        off,
                        Math.abs(Math.toDegrees(Math.asin(v.y / v.length()))),
                        v.y < 0 ? "down" : "up",
                        a.fly,
                        a.shortOf ? ", too far for it: falls short" : ""));
        DebrisPhysicsManager f =
                how.loose
                        ? DebrisPhysicsManager.sprayed(w, p, s, v, how.gravity)
                        : DebrisPhysicsManager.thrown(
                                w, p, s, v, new Vector3d(a.spin), how.gravity);
        f.r.fastest = 160;
        f.skips = how.skips;
        int gone = f.ticks();
        boolean hurts = this.hurts;
        Set<Object> done = new HashSet<>();
        f.struck =
                at -> {
                    TitanEngine.log(
                            String.format(
                                    "ATTACK %s: it comes down at %s after %.1f s in the air, %.1f"
                                            + " blocks from where it was aimed%s",
                                    root.name,
                                    TitanEngine.formatVector(at),
                                    (f.ticks() - gone) / 30.0,
                                    Math.hypot(at.x - to.x, at.z - to.z),
                                    how.loose ? "" : ", in " + p.chunks.size() + " pieces"));
                    double big =
                            KinematicRig.clamp(how.radius / 7.2, 0.4, 1) * (how.loose ? 0.6 : 1);
                    SleepingTitanManager.effect(
                            es,
                            how.loose ? "thud" : how.radius > 5 ? "crash" : "slam",
                            at,
                            0.9 * big,
                            s,
                            root.name,
                            root.className,
                            big,
                            null);
                    String[] of = new String[1];
                    for (int i = 0; i < (10 + 8 * s) * big; i++) {
                        Vector3d q =
                                p.chunks.stream().anyMatch(c -> c.grid == null)
                                        ? null
                                        : p.under(of);
                        if (q != null)
                            SleepingTitanManager.dust(
                                    es, "settle", q, 1.3 * Math.sqrt(s) * big, of[0]);
                    }
                    TerrainImpactHandler.blow(
                            w, root, at, (how.loose ? 0.5 : 1.65) * wide + 4.5, s);
                    if ("drop".equals(style) || how.radius >= 7) crater(at);
                    double r =
                            MoveLibrary.rule("slab", "splash", 9) * Math.sqrt(s) * (0.4 + 0.6 * big)
                                    + 1;
                    for (Foe q : anybody(es, at, r))
                        if (q.pos().distance(at) < r && done.add(q.id()))
                            hurt(
                                    es,
                                    q,
                                    move,
                                    away(q.pos(), at, knock(move)).add(0, 8 * big, 0),
                                    hurts || q.who() == null);
                };
        f.tick(es);
    }

    private final Vector3d handWay = new Vector3d(), handWas = new Vector3d();

    private void dropSlab() {
        ThrownBoulder p = slab;
        if (p != null && !p.ready) return;
        slab = null;
        dropBoulder(p);
    }

    private void dropBoulder(@Nullable ThrownBoulder p) {
        if (p != null) p.releaseRiders(w, w.getEntityStore().getStore(), null);
        if (p == null || p.chunks.stream().noneMatch(c -> c.state == TitanPart.State.ATTACHED))
            return;
        p.chunks.removeIf(c -> c.state != TitanPart.State.ATTACHED);
        TitanEngine.log("ATTACK " + root.name + ": the boulder slips out of its hands");
        double y = k.yaw(), v = 8 * Math.sqrt(s);
        DebrisPhysicsManager.thrown(
                w,
                p,
                s,
                new Vector3d(Math.sin(y) * v, 0, Math.cos(y) * v),
                new Vector3d(Math.cos(y), 0, -Math.sin(y)).mul(0.8 / Math.sqrt(s)),
                MoveLibrary.rule("slab", "gravity", 48));
    }

    private void shakeOff(Store<EntityStore> es, List<Foe> all, double dt) {
        if ((shakeAgain -= dt) > 0) return;
        shakeAgain = 0.45;
        for (Foe f : all) {
            TitanPart on = on(f);
            if (on == null || InteriorRoomManager.inside(f.who())) continue;
            if (onLedge(on, f.pos())) {
                if (hit.add(f.who()))
                    TitanEngine.log(
                            "ATTACK "
                                    + root.name
                                    + ": "
                                    + f.who().getUsername()
                                    + " holds on to a ledge");
                continue;
            }
            if (hunt != null
                    && action.move.with("turns", 0) == 0
                    && Math.abs(
                                    k.root.rot.transformInverse(
                                                    new Vector3d(f.pos()).sub(k.root.pos))
                                            .x)
                            < 5 * s + 1
                    && sneaks(es, f.ref())) {
                if (hit.add(f.who()))
                    TitanEngine.log(
                            "ATTACK "
                                    + root.name
                                    + ": "
                                    + f.who().getUsername()
                                    + " crouches on the middle of its back and holds on");
                continue;
            }
            push(es, f, away(f.pos(), root.pos, knock("shake")).add(0, 7, 0));
            TitanEngine.log(
                    "ATTACK "
                            + root.name
                            + ": "
                            + f.who().getUsername()
                            + " is shaken off "
                            + on.name
                            + (f.creative() ? " (left out: creative)" : ""));
        }
    }

    private boolean onLedge(TitanPart p, Vector3d feet) {
        String n = p.name.substring(p.name.lastIndexOf('.') + 1);
        for (LedgeNavigator.Step t : k.shape.route) {
            if (!t.part().name.equals(n)) continue;
            TitanShape.V j = k.shape.joint(t.part());
            Vector3d c =
                    p.rot.transform(
                                    new Vector3d(
                                            t.x() + 0.5 - j.x(),
                                            t.y() + 1 - j.y(),
                                            t.z() + 0.5 - j.z()))
                            .add(p.pos);
            if (Math.abs(c.y - feet.y) < 0.9 && Math.hypot(c.x - feet.x, c.z - feet.z) < 1.1)
                return true;
        }
        return false;
    }

    private void frosts(Store<EntityStore> es, TitanAttack a, boolean hurts) {
        if (!hurts || !(k instanceof WhaleBody wh)) return;
        com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect chill =
                com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
                        .getAssetMap()
                        .getAsset("Ability_Frost_Chill");
        if (chill == null) {
            TitanEngine.log("ATTACK " + root.name + ": no frost chill effect in the game's assets");
            return;
        }
        Vector3d c = wh.frostAt();
        double r = a.move.with("frostR", 20) * s + 2, high = a.move.with("frostHigh", 10) * s;
        int n = 0;
        for (Foe f : foes(es)) {
            if (f.creative()
                    || test
                    || f.ref() == null
                    || InteriorRoomManager.inside(f.who())
                    || Math.abs(f.pos().y - c.y) > high
                    || Math.hypot(f.pos().x - c.x, f.pos().z - c.z) > r) continue;
            var fx =
                    es.getComponent(
                            f.ref(),
                            com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
                                    .getComponentType());
            if (fx == null) continue;
            fx.addEffect(
                    f.ref(),
                    chill,
                    (float) a.move.with("chillFor", 4),
                    com.hypixel.hytale.server.core.asset.type.entityeffect.config.OverlapBehavior
                            .OVERWRITE,
                    es);
            n++;
        }
        if (n > 0) TitanEngine.log(String.format("ATTACK %s: its frost chills %d", root.name, n));
    }

    List<Foe> foes(Store<EntityStore> es) {
        List<Foe> l = new ArrayList<>();
        for (PlayerRef p : w.getPlayerRefs()) {
            Ref<EntityStore> r = p.getReference();
            if (p.getTransform() == null || r == null || !r.isValid() || r.getStore() != es)
                continue;
            Player q = es.getComponent(r, Player.getComponentType());
            MovementStatesComponent m =
                    es.getComponent(r, MovementStatesComponent.getComponentType());
            MovementStates v = m == null ? null : m.getMovementStates();
            int loud =
                    v == null || v.crouching || v.forcedCrouching
                            ? 0
                            : v.running || v.sprinting || v.jumping || v.rolling || v.sliding
                                    ? 2
                                    : v.walking || v.climbing || v.mantling ? 1 : 0;
            boolean friendly = TitanTamingManager.isCooperativeWith(w, root, p.getUuid());
            l.add(
                    new Foe(
                            p,
                            r,
                            new Vector3d(p.getTransform().getPosition()),
                            friendly
                                    || (!test
                                            && (q == null || q.getGameMode() == GameMode.Creative)),
                            v == null || v.onGround,
                            loud));
        }
        return l;
    }

    private static List<Foe> beasts(Store<EntityStore> es, Vector3d at, double r) {
        List<Foe> l = new ArrayList<>();
        beasts(es, at, r, (e, p) -> l.add(new Foe(null, e, p, false, true, 0)));
        return l;
    }

    public static void beasts(
            Store<EntityStore> es,
            Vector3d at,
            double r,
            java.util.function.BiConsumer<Ref<EntityStore>, Vector3d> each) {
        if (MoveLibrary.rule("creatures", "on", 1) == 0) return;
        for (Ref<EntityStore> e :
                new ArrayList<>(
                        com.hypixel.hytale.server.core.util.TargetUtil.getAllEntitiesInSphere(
                                at, r, es))) {
            if (e == null
                    || !e.isValid()
                    || es.getComponent(
                                    e,
                                    com.hypixel.hytale.server.npc.entities.NPCEntity
                                            .getComponentType())
                            == null
                    || es.getComponent(e, Player.getComponentType()) != null
                    || es.getArchetype(e)
                            .contains(
                                    com.hypixel.hytale.server.core.modules.entity.damage
                                            .DeathComponent.getComponentType())) continue;
            com.hypixel.hytale.server.core.modules.entity.component.TransformComponent t =
                    es.getComponent(
                            e,
                            com.hypixel.hytale.server.core.modules.entity.component
                                    .TransformComponent.getComponentType());
            if (t != null) each.accept(e, new Vector3d(t.getPosition()));
        }
    }

    List<Foe> anybody(Store<EntityStore> es, Vector3d at, double r) {
        List<Foe> l = beasts(es, at, r);
        l.addAll(foes(es));
        return l;
    }

    @Nullable
    private Foe nearest(List<Foe> all, boolean creativeToo, double range) {
        Foe best = null;
        for (Foe f : all) {
            if (f.creative() && !creativeToo) continue;
            double d = f.pos().distance(k.centre().x, k.groundY(), k.centre().z);
            if (d < range) {
                range = d;
                best = f;
            }
        }
        return best;
    }

    void hurt(Store<EntityStore> es, Foe f, String what, @Nullable Vector3d push, boolean hurts) {
        float n = (float) (MoveLibrary.of("damage", what, 15) * strong);
        if (f.who() == null) {
            if (!hurts || f.ref() == null) return;
            TitanEngine.log(
                    String.format(
                            "HIT a creature by the %s of %s: %.0f damage", what, root.name, n));
            VillageLife.hit(f.ref());
            final float dmg =
                    (s >= 1.5 && !"wave".equals(what))
                            ? Math.max(n, 999f)
                            : ("wave".equals(what) && VillageLife.active() ? 0f : n);
            SafeExecutor.on(
                    w,
                    () -> {
                        if (!f.ref().isValid()) return;
                        es.tryRemoveComponent(
                                f.ref(),
                                com.hypixel.hytale.server.core.entity.Frozen.getComponentType());
                        if (push != null) shove(w, es, f.ref(), push);
                        if (dmg > 0f)
                            DamageSystems.executeDamage(
                                    f.ref(),
                                    es,
                                    new Damage(Damage.NULL_SOURCE, DamageCause.PHYSICAL, dmg));
                    });
            burns(es, f.ref(), what);
            return;
        }
        boolean interior = "shake_inside".equals(what);
        boolean not =
                test
                        || !hurts
                        || f.creative()
                        || (!interior && InteriorRoomManager.inside(f.who()));
        if (blind && f.pos().distance(k.centre().x, k.groundY(), k.centre().z) < 60 * s) {
            Vector3d at = new Vector3d(f.pos());
            senses.add(SensorySystem.Kind.LANDED, false, time, skill(), () -> at);
        }
        TitanEngine.log(
                String.format(
                        "HIT %s by the %s of %s: %.0f damage%s",
                        f.who().getUsername(),
                        what,
                        root.name,
                        n,
                        !not
                                ? ""
                                : test
                                        ? " left out (test)"
                                        : f.creative()
                                                ? " left out (creative)"
                                                : hurts
                                                        ? " left out (inside its chest)"
                                                        : " left out (harmless)"));
        if (not) return;
        mind.landed();
        met = true;
        if (push != null) push(es, f, push);
        SafeExecutor.on(
                w,
                () -> {
                    if (f.ref().isValid())
                        DamageSystems.executeDamage(
                                f.ref(),
                                es,
                                new Damage(Damage.NULL_SOURCE, DamageCause.PHYSICAL, n));
                });
        burns(es, f.ref(), what);
    }

    private void burns(Store<EntityStore> es, @Nullable Ref<EntityStore> who, String what) {
        double fr = MoveLibrary.of("burns", what, 0);
        if (fr <= 0 || who == null) return;
        SafeExecutor.on(
                w,
                () -> {
                    if (!who.isValid()) return;
                    com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
                            burn =
                                    com.hypixel.hytale.server.core.asset.type.entityeffect.config
                                            .EntityEffect.getAssetMap()
                                            .getAsset("Burn");
                    if (burn == null) {
                        TitanEngine.log(
                                "ATTACK " + root.name + ": no Burn effect in the game's assets");
                        return;
                    }
                    var fx =
                            es.getComponent(
                                    who,
                                    com.hypixel.hytale.server.core.entity.effect
                                            .EffectControllerComponent.getComponentType());
                    if (fx != null)
                        fx.addEffect(
                                who,
                                burn,
                                (float) fr,
                                com.hypixel.hytale.server.core.asset.type.entityeffect.config
                                        .OverlapBehavior.OVERWRITE,
                                es);
                });
    }

    public void underfoot(FootstepCrushHandler.Sole sole, double deep) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        boolean hurtPlayers = !tame && (brain || lives());
        for (Foe f : anybody(es, sole.at(), 12 * s + 4)) {
            if (f.who() != null && !hurtPlayers) continue;
            double h = sole.height(f.pos().x, f.pos().z);
            if (sole.off(f.pos().x, f.pos().z) > 0.3
                    || f.pos().y > h + 2.5 * s
                    || f.pos().y < h - deep - 2
                    || on(f) != null) continue;
            if (hunt != null && action != null && !hit.add(f.id())) continue;
            hurt(
                    es,
                    f,
                    "stomp",
                    heavy(
                            root.className,
                            away(f.pos(), sole.at(), knock("stomp")).add(0, 8, 0),
                            0.5),
                    true);
        }
    }

    private void push(Store<EntityStore> es, Foe f, Vector3d v) {
        if (f.creative() || test && f.who() != null) return;
        shove(w, es, f.ref(), v);
        Vector3d at = new Vector3d(f.pos());
        double then = time + 1;
        thrown.add(() -> {
            if (time < then) return false;
            if (f.who().getTransform() != null) {
                Vector3d p = f.who().getTransform().getPosition();
                TitanEngine.log(
                        String.format(
                                "KNOCK %s: pushed at %.1f blocks/s, %.1f up; a second later %.1f"
                                        + " blocks away",
                                f.who().getUsername(),
                                Math.hypot(v.x, v.z),
                                v.y,
                                Math.hypot(p.x - at.x, p.z - at.z)));
            }
            return true;
        });
    }

    private final List<java.util.function.BooleanSupplier> thrown = new ArrayList<>();
}
