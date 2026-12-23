package com.kingtalon23.titans.core;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.UpdateBossBar;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.InteriorRoomManager;

import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

final class TitanBossBar {
    private static final double RANGE = 80;
    private static final int EVERY = 4;

    private static final class Shown {
        int id;
        TitanPart heart;
        float at;
        String name;
    }

    private static final Map<UUID, Shown> shown = new HashMap<>();
    private static final Map<UUID, TitanPart> struck = new HashMap<>();
    private static final Set<TitanPart> open =
            java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<TitanPart, List<Vector3i>> rind = new WeakHashMap<>();
    private static int clock;

    static void hit(TitanPart heart, @Nullable Ref<EntityStore> by) {
        if (by == null || !by.isValid()) return;
        PlayerRef p = by.getStore().getComponent(by, PlayerRef.getComponentType());
        if (p != null) struck.put(p.getUuid(), heart);
    }

    static void tick(World w, Store<EntityStore> es) {
        if (clock++ % EVERY != 0) return;
        List<TitanPart> hearts = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts) {
            if (p.heart.isEmpty()
                    || p.state != TitanPart.State.HOVER && p.state != TitanPart.State.ATTACHED)
                continue;
            TitanPart root = TitanEngine.root(p);
            if (root.dying != null || p.pool <= 0) continue;
            if (root.healing && p.pool >= 1) {
                if (open.remove(p))
                    TitanEngine.log("BOSSBAR " + root.name + ": left alone and healed");
                continue;
            }
            if (open.contains(p) && !bare(p)) {
                open.remove(p);
                TitanEngine.log("BOSSBAR " + root.name + ": rock covers the heart again");
            }
            if (!open.contains(p) && bare(p)) {
                open.add(p);
                TitanEngine.log("BOSSBAR " + root.name + ": the heart is uncovered");
            }
            if (open.contains(p)) hearts.add(p);
        }
        if (hearts.isEmpty() && shown.isEmpty()) return;
        Set<UUID> here = new HashSet<>();
        for (PlayerRef p : w.getPlayerRefs()) {
            if (p.getTransform() == null) continue;
            here.add(p.getUuid());
            Shown s = shown.get(p.getUuid());
            TitanPart best = null;
            double least = 1e9;
            for (TitanPart h : hearts) {
                double far = p.getTransform().getPosition().distance(h.pos) / Math.max(1, scale(h)),
                        rank = h == struck.get(p.getUuid()) ? -1 : far;
                if (far < RANGE + (s != null && s.heart == h ? 8 : 0) && rank < least) {
                    least = rank;
                    best = h;
                }
            }
            if (s != null && s.heart != best) {
                hide(
                        p,
                        s,
                        best == null
                                ? "too far away, healed or dead"
                                : "another one counts more now");
                s = null;
            }
            if (best == null) continue;
            String name = title(best);
            if (s == null) {
                Integer id = id(es, best);
                if (id == null) continue;
                s = new Shown();
                s.id = id;
                s.heart = best;
                s.at = best.pool;
                s.name = name;
                shown.put(p.getUuid(), s);
                send(p, s, "show");
            } else if (Math.abs(s.at - best.pool) > 0.0015f
                    || best.pool >= 1 && s.at < 1
                    || !name.equals(s.name)) {
                s.at = best.pool;
                s.name = name;
                send(p, s, "update");
            }
        }
        shown.keySet().retainAll(here);
    }

    static void clear(World w) {
        for (PlayerRef p : w.getPlayerRefs()) {
            Shown s = shown.get(p.getUuid());
            if (s != null) hide(p, s, "the Titans are gone");
        }
        shown.clear();
        struck.clear();
        open.clear();
    }

    private static void send(PlayerRef p, Shown s, String what) {
        p.getPacketHandler()
                .writeNoCache(
                        new UpdateBossBar(
                                s.id,
                                Message.raw(s.name).getFormattedMessage(),
                                false,
                                false,
                                s.at));
        TitanEngine.log(
                String.format(
                        "BOSSBAR %s %s: %s at %.1f%%", what, p.getUsername(), s.name, s.at * 100));
    }

    private static void hide(PlayerRef p, Shown s, String why) {
        shown.remove(p.getUuid());
        p.getPacketHandler().writeNoCache(new UpdateBossBar(s.id, null, true, false, null));
        TitanEngine.log("BOSSBAR hide " + p.getUsername() + ": " + s.name + ", " + why);
    }

    private static boolean bare(TitanPart p) {
        if (p.room != null) return InteriorRoomManager.open(p);
        List<Vector3i> l =
                rind.computeIfAbsent(
                        p,
                        q -> {
                            Set<Long> rock = new HashSet<>(), seen = new HashSet<>();
                            for (TitanPart.Cell c : q.blocks)
                                rock.add(TitanShape.key(c.x(), c.y(), c.z()));
                            List<Vector3i> out = new ArrayList<>();
                            for (Vector3i c : q.heart)
                                for (int[] d :
                                        new int[][] {
                                            {1, 0, 0},
                                            {-1, 0, 0},
                                            {0, 1, 0},
                                            {0, -1, 0},
                                            {0, 0, 1},
                                            {0, 0, -1}
                                        }) {
                                    Vector3i v = new Vector3i(c.x + d[0], c.y + d[1], c.z + d[2]);
                                    long k = TitanShape.key(v.x, v.y, v.z);
                                    if (!q.isHeart(v.x, v.y, v.z)
                                            && rock.contains(k)
                                            && seen.add(k)) out.add(v);
                                }
                            return out;
                        });
        for (Vector3i v : l)
            if (p.sectionAt(v.x, v.y, v.z) != null && p.blockAt(v.x, v.y, v.z) == 0) return true;
        return false;
    }

    private static double scale(TitanPart p) {
        TitanPart r = TitanEngine.root(p);
        return r.walker != null ? r.walker.scale : 1;
    }

    private static String title(TitanPart p) {
        TitanPart r = TitanEngine.root(p);
        String c =
                r.className.isEmpty()
                        ? ""
                        : Character.toUpperCase(r.className.charAt(0)) + r.className.substring(1);
        String prefix = r.corrupted ? "Void " : "";
        return prefix
                + (r.walker != null ? r.walker.shape.kind.title() : "Titan")
                + (c.isEmpty() || c.equals("Titan") && r.walker == null ? "" : ", " + c);
    }

    @Nullable
    private static Integer id(Store<EntityStore> es, TitanPart p) {
        NetworkId n =
                p.entity == null || !p.entity.isValid() || p.entity.getStore() != es
                        ? null
                        : es.getComponent(p.entity, NetworkId.getComponentType());
        if (n != null) return n.getId();
        try {
            return p.grid == null ? null : p.grid.getNetworkId();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
