package com.kingtalon23.titans.world;

import com.hypixel.hytale.builtin.portals.resources.PortalWorld;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.portalworld.PortalType;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public final class HollowsEventManager {
    private static final double FINAL_HUNT_SECONDS = 300.0;
    private static final TitanSpecies[] POOL = {
        TitanSpecies.GOLEM,
        TitanSpecies.BEAR,
        TitanSpecies.BIGHORN,
        TitanSpecies.REX,
        TitanSpecies.STAG,
        TitanSpecies.MANTIS,
        TitanSpecies.SPIDER,
        TitanSpecies.LYNX,
        TitanSpecies.TOAD,
        TitanSpecies.CRAB,
        TitanSpecies.TORTOISE,
        TitanSpecies.MAMMOTH
    };
    private static final String[] SKINS = {"star_reach", "boreal", "mesa", "jungle", "tundra"};

    private static final class State {
        int targetCount;
        int placed;
        int attempts;
        boolean spawning;
        boolean finalHunt;
        long nextTick;
        final List<int[]> spots = new ArrayList<>();
        final Random rng = new Random(TitanEngine.rng.nextLong());
    }

    private static final Map<World, State> states = new ConcurrentHashMap<>();

    public static boolean isHollows(World w, Store<EntityStore> es) {
        if (w == null || !w.isAlive() || es == null) return false;
        try {
            PortalWorld pw = es.getResource(PortalWorld.getResourceType());
            if (pw == null || !pw.exists()) return false;
            PortalType pt = pw.getPortalType();
            if (pt == null) return false;
            String id = pt.getId();
            String inst = pt.getInstanceId();
            return (id != null && id.equalsIgnoreCase("Goblin_Breach"))
                    || (inst != null && inst.contains("Portals_Goblins"));
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isFinalHunt(World w) {
        State st = states.get(w);
        return st != null && st.finalHunt;
    }

    public static void tick(World w, Store<EntityStore> es) {
        if (SleepingTitanManager.clock % 30 != 0) return;
        states.keySet().removeIf(world -> !world.isAlive());
        if (!isHollows(w, es)) return;

        State st =
                states.computeIfAbsent(
                        w,
                        k -> {
                            State s = new State();
                            s.targetCount = 1 + s.rng.nextInt(2);
                            TitanEngine.log(
                                    "HOLLOWS "
                                            + w.getName()
                                            + ": detected Guttering Hollows; planning "
                                            + s.targetCount
                                            + " sleeping Void Titan(s)");
                            return s;
                        });

        if (st.placed < st.targetCount
                && !st.spawning
                && st.attempts < 16
                && SleepingTitanManager.clock >= st.nextTick) {
            List<PlayerRef> players = new ArrayList<>(w.getPlayerRefs());
            if (!players.isEmpty()) {
                trySpawnOne(w, es, st, players.get(0));
            }
        }

        try {
            PortalWorld pw = es.getResource(PortalWorld.getResourceType());
            if (pw != null && pw.exists() && pw.hasTimeLimit() && pw.isTimeLimitActive()) {
                double rem = pw.getRemainingSeconds(w);
                if (rem <= FINAL_HUNT_SECONDS && rem > 0) {
                    if (!st.finalHunt) {
                        st.finalHunt = true;
                        int wokeSleepers =
                                SleepingTitanManager.wakeAllVoid(
                                        w, "5 minutes left in The Guttering Hollows");
                        int wokeBedded = 0;
                        for (TitanPart p : TitanEngine.parts) {
                            if (p.parent == null
                                    && p.corrupted
                                    && p.fight != null
                                    && p.grid != null
                                    && p.grid.getWorld() == w
                                    && p.walker != null
                                    && p.walker.asleep()) {
                                p.fight.wakes(null, "5 minutes left in The Guttering Hollows");
                                wokeBedded++;
                            }
                        }
                        TitanEngine.log(
                                String.format(
                                        "HOLLOWS %s: <= 5 min left (%.0fs)! Auto-woke %d sleeping +"
                                                + " %d bedded Void Titan(s); map-wide hunt active.",
                                        w.getName(), rem, wokeSleepers, wokeBedded));
                        for (PlayerRef pr : w.getPlayerRefs()) {
                            pr.sendMessage(
                                    Message.raw(
                                            "The Void surges — the Titans of the Guttering Hollows"
                                                    + " have awakened and are hunting you!"));
                            if (pr.getTransform() != null) {
                                Vector3d at = new Vector3d(pr.getTransform().getPosition());
                                SleepingTitanManager.effect(
                                        es, "roar", at, 0.85, 1.2, "hollows", "titan", 1.0, null);
                            }
                        }
                    } else {
                        SleepingTitanManager.wakeAllVoid(
                                w, "final 5-minute hunt in The Guttering Hollows");
                    }
                }
            }
        } catch (Throwable t) {
            TitanEngine.log("HOLLOWS timer check error: " + t);
        }
    }

    private static void trySpawnOne(World w, Store<EntityStore> es, State st, PlayerRef anchor) {
        st.attempts++;
        Vector3d origin = null;
        try {
            PortalWorld pw = es.getResource(PortalWorld.getResourceType());
            Transform sp = pw == null ? null : pw.getSpawnPoint();
            if (sp != null) origin = new Vector3d(sp.getPosition());
        } catch (Throwable ignored) {
        }
        if (origin == null && anchor.getTransform() != null)
            origin = new Vector3d(anchor.getTransform().getPosition());
        if (origin == null) return;

        int ox = 0, oz = 0, py = (int) Math.floor(origin.y);
        boolean found = false;
        for (int tries = 0; tries < 24; tries++) {
            double ang = st.rng.nextDouble() * Math.PI * 2;
            double dist = 85 + st.rng.nextDouble() * 110;
            int cx = (int) Math.floor(origin.x + Math.cos(ang) * dist);
            int cz = (int) Math.floor(origin.z + Math.sin(ang) * dist);
            boolean far = true;
            for (int[] prev : st.spots)
                if (Math.hypot(prev[0] - cx, prev[1] - cz) < 80) {
                    far = false;
                    break;
                }
            if (!far) continue;
            double top = TitanEngine.groundTop(w, cx, cz, py + 48, py - 48);
            if (Double.isNaN(top)) continue;
            ox = cx;
            oz = cz;
            py = (int) Math.floor(top);
            found = true;
            break;
        }
        if (!found) {
            st.nextTick = SleepingTitanManager.clock + 90;
            return;
        }

        TitanSpecies kind = POOL[st.rng.nextInt(POOL.length)];
        TitanSkin base = null;
        for (int i = 0; i < SKINS.length && base == null; i++) {
            base = TitanSkin.ALL.get(SKINS[(st.rng.nextInt(SKINS.length) + i) % SKINS.length]);
        }
        if (base == null && !TitanSkin.ALL.isEmpty())
            base = TitanSkin.ALL.values().iterator().next();
        if (base == null) return;
        TitanSkin voidSkin = TitanSkin.voidCorrupt(base);

        long seed = 1 + st.rng.nextInt(999999);
        double scale =
                KinematicRig.clamp(0.72 + st.rng.nextDouble() * 0.23, kind.least(), kind.most());
        String cls = scale >= 0.88 ? "titan" : "brute";
        int quarter = st.rng.nextInt(4);
        String name = "void_" + kind.id() + (++TitanSpawner.count);
        final int fx = ox, fz = oz;
        st.spawning = true;
        TitanEngine.log(
                String.format(
                        "HOLLOWS %s: hiding %s (%s, %s, scale %.2f) invisibly at (%d, %d, %d)",
                        w.getName(), name, kind.id(), voidSkin.id, scale, fx, py, fz));
        SleepingTitanManager.layNatural(
                w,
                kind,
                voidSkin,
                seed,
                scale,
                cls,
                name,
                quarter,
                fx,
                py,
                fz,
                "hollows",
                msg -> {
                    st.spawning = false;
                    if (msg.startsWith("refused:") || msg.startsWith("failed:")) {
                        TitanEngine.log("HOLLOWS " + name + " retry later: " + msg);
                        st.nextTick = SleepingTitanManager.clock + 60;
                    } else {
                        st.placed++;
                        st.spots.add(new int[] {fx, fz});
                        st.nextTick = SleepingTitanManager.clock + 40;
                        TitanEngine.log(
                                "HOLLOWS "
                                        + name
                                        + " ready ("
                                        + st.placed
                                        + "/"
                                        + st.targetCount
                                        + "): "
                                        + msg);
                    }
                });
    }

    private HollowsEventManager() {}
}
