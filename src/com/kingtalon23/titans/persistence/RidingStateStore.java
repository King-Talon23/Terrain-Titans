package com.kingtalon23.titans.persistence;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.RestingBedController;
import com.kingtalon23.titans.world.BlockMarkSet;
import com.kingtalon23.titans.world.OceanWaterAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.TitanFounderPlanner;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class RidingStateStore {
    static final class Spot {
        String titan, part;
        double x, y, z;
        float yaw;
    }

    static final class Rec {
        @Nullable Spot stood, bed;
    }

    private static final class Here {
        final Map<String, Rec> all = new ConcurrentHashMap<>();
        boolean read, dirty;
        final Set<UUID> in = new HashSet<>(), dead = new HashSet<>();
        final Map<UUID, int[]> coming = new HashMap<>();
        final Map<UUID, Vector3d> hold = new HashMap<>();
        final Map<UUID, Integer> risen = new HashMap<>();
        final Map<Ref<EntityStore>, Spot> beasts = new HashMap<>();
    }

    private static final Map<World, Here> heres = new ConcurrentHashMap<>();
    private static long clock;

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-aboard.json");
    }

    private static Here here(World w) {
        Here h = heres.computeIfAbsent(w, q -> new Here());
        if (!h.read) {
            h.read = true;
            try {
                if (Files.exists(file(w))) {
                    Map<String, Rec> m =
                            new Gson()
                                    .fromJson(
                                            Files.readString(file(w)),
                                            new TypeToken<Map<String, Rec>>() {}.getType());
                    if (m != null) h.all.putAll(m);
                }
            } catch (Exception e) {
                TitanEngine.log("could not read " + file(w) + ": " + e);
            }
        }
        return h;
    }

    private static void save(World w, Here h) {
        h.dirty = false;
        try {
            Path f = file(w), t = f.resolveSibling(f.getFileName() + ".new");
            Files.writeString(t, new Gson().toJson(h.all));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            TitanEngine.log("could not save " + file(w) + ": " + e);
        }
    }

    static final String WORLD = "@world";

    public static void founded(World w, String titan, TitanFounderPlanner.Plan plan) {
        Here h = here(w);
        int n = 0;
        for (Rec r : h.all.values()) {
            if (r.stood != null && titan.equals(r.stood.titan)) r.stood = null;
            if (r.bed != null && titan.equals(r.bed.titan)) {
                Vector3d at =
                        TitanFounderPlanner.where(
                                plan, r.bed.part, r.bed.x, r.bed.y + 0.5, r.bed.z);
                if (at == null) {
                    r.bed = null;
                    continue;
                }
                r.bed.titan = WORLD;
                r.bed.part = "";
                r.bed.x = at.x;
                r.bed.y = Math.floor(at.y);
                r.bed.z = at.z;
                n++;
            }
        }
        h.all.values().removeIf(r -> r.stood == null && r.bed == null);
        save(w, h);
        if (n > 0) TitanEngine.log("ABOARD: " + n + " bed(s) on " + titan + " are world beds now");
    }

    public static void stop() {
        for (Map.Entry<World, Here> e : heres.entrySet())
            if (e.getValue().dirty) save(e.getKey(), e.getValue());
    }

    private static String titan(TitanPart root) {
        int i = root.name.lastIndexOf('.');
        return i < 0 ? root.name : root.name.substring(0, i);
    }

    @Nullable
    private static TitanShape shape(TitanPart root) {
        return root.walker == null ? null : root.walker.shape;
    }

    private static List<TitanPart> islands() {
        List<TitanPart> l = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null
                    && p.lid == null
                    && p.dying == null
                    && p.state == TitanPart.State.HOVER
                    && TitanHomeStore.carries(p)
                    && TitanEngine.whole(p)) l.add(p);
        return l;
    }

    private static Vector3d local(TitanPart p, Vector3d at) {
        return new Quaterniond(p.rot)
                .conjugate()
                .transform(new Vector3d(at).sub(p.pos))
                .add(p.pivot);
    }

    @Nullable
    private static Spot on(TitanPart root, Vector3d at, float yaw) {
        TitanShape g = shape(root);
        if (g == null || root.pos.distance(at) > g.reach() + 40) return null;
        for (TitanPart p : TitanEngine.parts) {
            if (TitanEngine.root(p) != root || !TitanEngine.whole(p)) continue;
            Vector3d l = local(p, at);
            int x = (int) Math.floor(l.x), z = (int) Math.floor(l.z);
            if (p.blockAt(x, (int) Math.floor(l.y - 0.1), z) == 0
                    && p.blockAt(x, (int) Math.floor(l.y - 1.1), z) == 0) continue;
            int[] min = RestingBedController.min(g, p);
            if (min == null) continue;
            Spot s = new Spot();
            s.titan = titan(root);
            s.part = RestingBedController.part(p);
            s.x = l.x + min[0];
            s.y = l.y + min[1];
            s.z = l.z + min[2];
            s.yaw = (float) (yaw - yaw(p));
            return s;
        }
        return null;
    }

    private static double yaw(TitanPart p) {
        return p.rot.getEulerAnglesYXZ(new Vector3d()).y;
    }

    @Nullable
    private static Vector3d world(Spot s) {
        if (WORLD.equals(s.titan)) return new Vector3d(s.x, s.y, s.z);
        for (TitanPart p : TitanEngine.parts) {
            if (!TitanEngine.whole(p) || !RestingBedController.part(p).equals(s.part)) continue;
            TitanPart root = TitanEngine.root(p);
            if (root.lid != null || root.dying != null || !titan(root).equals(s.titan)) continue;
            int[] min = RestingBedController.min(shape(root), p);
            if (min == null) continue;
            return p.rot.transform(
                            new Vector3d(s.x - min[0], s.y - min[1], s.z - min[2]).sub(p.pivot))
                    .add(p.pos);
        }
        return null;
    }

    @Nullable
    private static TitanPart partOf(Spot s) {
        for (TitanPart p : TitanEngine.parts)
            if (RestingBedController.part(p).equals(s.part)
                    && titan(TitanEngine.root(p)).equals(s.titan)
                    && TitanEngine.whole(p)) return p;
        return null;
    }

    private static boolean known(World w, String titan) {
        if (ActiveTitanStore.names(w).contains(titan)) return true;
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null && titan(p).equals(titan)) return true;
        return false;
    }

    private static String title(String titan) {
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null && titan(p).equals(titan)) {
                TitanShape g = shape(p);
                if (g != null) return g.kind.title();
            }
        return titan;
    }

    private static void move(Store<EntityStore> es, Ref<EntityStore> ref, Vector3d to, float yaw) {
        es.putComponent(
                ref,
                Teleport.getComponentType(),
                Teleport.createForPlayer(to, new Rotation3f(0, yaw, 0)));
    }

    public static void tick(World w) {
        if (++clock % 10 != 0) return;
        Here h = here(w);
        List<TitanPart> isles = islands();
        Store<EntityStore> es = w.getEntityStore().getStore();
        if (isles.isEmpty() && h.all.isEmpty()) {
            h.in.clear();
            for (PlayerRef pr : w.getPlayerRefs()) h.in.add(pr.getUuid());
            return;
        }
        Set<UUID> now = new HashSet<>();
        for (PlayerRef pr : w.getPlayerRefs()) {
            Ref<EntityStore> ref = pr.getReference();
            if (ref == null || !ref.isValid() || ref.getStore() != es || pr.getTransform() == null)
                continue;
            UUID id = pr.getUuid();
            String key = id.toString();
            now.add(id);
            Rec r = h.all.get(key);
            Vector3d at = new Vector3d(pr.getTransform().getPosition());
            float look = pr.getTransform().getRotation().y();
            boolean dead = es.getArchetype(ref).contains(DeathComponent.getComponentType());
            if (!h.in.contains(id) && r != null && r.stood != null) {
                h.coming.put(id, new int[] {0});
                h.hold.put(id, at);
            }
            if (dead) {
                if (h.dead.add(id) && r != null && r.stood != null) {
                    r.stood = null;
                    h.dirty = true;
                }
                h.coming.remove(id);
                h.hold.remove(id);
                continue;
            }
            if (h.dead.remove(id) && r != null && r.bed != null) h.risen.put(id, 0);
            Integer risen = h.risen.get(id);
            if (risen != null) {
                risen(w, es, h, pr, ref, r, risen);
                continue;
            }
            int[] waited = h.coming.get(id);
            if (waited != null) {
                coming(w, es, h, pr, ref, r, waited, look);
                continue;
            }
            Spot s = null;
            for (TitanPart root : isles) if ((s = on(root, at, look)) != null) break;
            Rec q = r == null ? new Rec() : r;
            if (s == null
                    ? q.stood != null
                    : q.stood == null
                            || !s.titan.equals(q.stood.titan)
                            || !s.part.equals(q.stood.part)
                            || Math.abs(s.x - q.stood.x)
                                            + Math.abs(s.y - q.stood.y)
                                            + Math.abs(s.z - q.stood.z)
                                    > 2) {
                q.stood = s;
                h.dirty = true;
                if (r == null && s != null) h.all.put(key, q);
                if (q.stood == null && q.bed == null) h.all.remove(key);
            }
        }
        boolean left = false;
        for (UUID id : h.in)
            if (!now.contains(id)) {
                left = true;
                h.coming.remove(id);
                h.hold.remove(id);
                h.risen.remove(id);
                h.dead.remove(id);
            }
        h.in.clear();
        h.in.addAll(now);
        if (h.dirty && (left || clock % 300 == 0)) save(w, h);
        if (clock % 20 == 0) beasts(w, es, h, isles);
    }

    private static void coming(
            World w,
            Store<EntityStore> es,
            Here h,
            PlayerRef pr,
            Ref<EntityStore> ref,
            Rec r,
            int[] waited,
            float look) {
        Spot s = r == null ? null : r.stood;
        Vector3d to = s == null ? null : world(s);
        if (to != null) {
            TitanPart p = partOf(s);
            move(es, ref, to.add(0, 0.1, 0), (float) (s.yaw + (p == null ? 0 : yaw(p))));
            pr.sendMessage(Message.raw("You are back on " + title(s.titan) + "."));
            TitanEngine.log(
                    "ABOARD "
                            + pr.getUsername()
                            + ": back on "
                            + s.titan
                            + "."
                            + s.part
                            + " at "
                            + TitanEngine.formatVector(to));
            h.coming.remove(pr.getUuid());
            h.hold.remove(pr.getUuid());
            return;
        }
        waited[0] += 10;
        if (s == null || !known(w, s.titan) || waited[0] > 30 * 90) {
            if (s != null) {
                pr.sendMessage(
                        Message.raw(
                                known(w, s.titan)
                                        ? title(s.titan)
                                                + " did not come back in time; you are where you"
                                                + " left."
                                        : "The Titan you were on is gone."));
                r.stood = null;
                h.dirty = true;
            }
            h.coming.remove(pr.getUuid());
            h.hold.remove(pr.getUuid());
            return;
        }
        Vector3d hold = h.hold.get(pr.getUuid());
        if (hold != null && pr.getTransform().getPosition().distance(hold) > 0.5)
            move(es, ref, hold, look);
        if (waited[0] == 10)
            pr.sendMessage(Message.raw(title(s.titan) + " is coming back; hold on."));
    }

    private static void risen(
            World w,
            Store<EntityStore> es,
            Here h,
            PlayerRef pr,
            Ref<EntityStore> ref,
            Rec r,
            int ticks) {
        if (ticks < 20) {
            h.risen.put(pr.getUuid(), ticks + 10);
            return;
        }
        h.risen.remove(pr.getUuid());
        Spot b = r.bed;
        Vector3d to = world(b);
        TitanPart p = WORLD.equals(b.titan) ? null : partOf(b);
        if (WORLD.equals(b.titan)) {
            if (TitanEngine.worldBlock(
                            w, (int) Math.floor(b.x), (int) Math.floor(b.y), (int) Math.floor(b.z))
                    == 0) {
                pr.sendMessage(Message.raw("Your bed is gone."));
                r.bed = null;
                h.dirty = true;
                save(w, h);
                return;
            }
            move(es, ref, to.add(0, 0.6, 0), b.yaw);
            return;
        }
        if (to == null || p == null) {
            pr.sendMessage(
                    Message.raw("Your bed is on " + title(b.titan) + ", which is not here."));
            return;
        }
        int[] min = RestingBedController.min(shape(TitanEngine.root(p)), p);
        if (min != null
                && p.blockAt(
                                (int) Math.floor(b.x) - min[0],
                                (int) Math.floor(b.y) - min[1],
                                (int) Math.floor(b.z) - min[2])
                        == 0) {
            pr.sendMessage(Message.raw("Your bed on " + title(b.titan) + " is gone."));
            r.bed = null;
            h.dirty = true;
            save(w, h);
            return;
        }
        move(es, ref, to.add(0, 0.6, 0), (float) (b.yaw + yaw(p)));
        TitanEngine.log(
                "ABOARD "
                        + pr.getUsername()
                        + ": up beside their bed on "
                        + b.titan
                        + " at "
                        + TitanEngine.formatVector(to));
    }

    public static final class Beds extends EntityEventSystem<EntityStore, UseBlockEvent.Pre> {
        public Beds() {
            super(UseBlockEvent.Pre.class);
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
                @Nonnull UseBlockEvent.Pre ev) {
            World w = store.getExternalData().getWorld();
            if (ev.isCancelled()
                    || ev.getChunkGrid() == w.getChunkStore()
                    || ev.getBlockType() == null
                    || PlayerClaimTracker.kind(
                                    com.hypixel.hytale.server.core.asset.type.blocktype.config
                                            .BlockType.getAssetMap()
                                            .getIndex(ev.getBlockType().getId()))
                            != BlockMarkSet.BED) return;
            TitanPart p = TitanEngine.findPartByGrid(ev.getChunkGrid());
            if (p == null) return;
            ev.setCancelled(true);
            Ref<EntityStore> who = chunk.getReferenceTo(index);
            PlayerRef pr = store.getComponent(who, PlayerRef.getComponentType());
            if (pr == null) return;
            org.joml.Vector3i t = new org.joml.Vector3i(ev.getTargetBlock());
            SafeExecutor.on(
                    w,
                    () -> {
                        TitanPart root = TitanEngine.root(p);
                        int[] min = RestingBedController.min(shape(root), p);
                        if (min == null || !TitanHomeStore.carries(root)) {
                            pr.sendMessage(
                                    Message.raw(
                                            "A bed on a Titan that moves like this cannot be slept"
                                                    + " in."));
                            return;
                        }
                        Here h = here(w);
                        Rec r = h.all.computeIfAbsent(pr.getUuid().toString(), q -> new Rec());
                        Spot s = new Spot();
                        s.titan = titan(root);
                        s.part = RestingBedController.part(p);
                        s.x = t.x + 0.5 + min[0];
                        s.y = t.y + min[1];
                        s.z = t.z + 0.5 + min[2];
                        s.yaw =
                                pr.getTransform() == null
                                        ? 0
                                        : (float) (pr.getTransform().getRotation().y() - yaw(p));
                        r.bed = s;
                        save(w, h);
                        pr.sendMessage(
                                Message.raw(
                                        "Respawn point set: this bed on "
                                                + title(s.titan)
                                                + ". You will wake beside it; nobody can lie in a"
                                                + " bed on a Titan."));
                        TitanEngine.log(
                                "ABOARD "
                                        + pr.getUsername()
                                        + ": bed on "
                                        + s.titan
                                        + "."
                                        + s.part
                                        + " at "
                                        + t.x
                                        + ","
                                        + t.y
                                        + ","
                                        + t.z);
                    });
        }
    }

    private static void beasts(World w, Store<EntityStore> es, Here h, List<TitanPart> isles) {
        Set<Ref<EntityStore>> seen = new HashSet<>();
        for (TitanPart root : isles) {
            TitanShape g = shape(root);
            if (g == null) continue;
            TitanCombatController.beasts(
                    es,
                    root.pos,
                    g.reach() + 20,
                    (e, at) -> {
                        seen.add(e);
                        Spot s = on(root, at, 0);
                        if (s != null) {
                            h.beasts.put(e, s);
                            return;
                        }
                        Spot was = h.beasts.get(e);
                        if (was == null) return;
                        Vector3d there = world(was);
                        if (there == null || at.y > there.y - 2.5) {
                            if (there == null || at.distance(there) > 6) h.beasts.remove(e);
                            return;
                        }
                        h.beasts.remove(e);
                        Vector3d to = shore(w, at, root);
                        if (to == null) {
                            TitanEngine.log(
                                    "ABOARD: an animal fell through "
                                            + was.titan
                                            + " at "
                                            + TitanEngine.formatVector(at)
                                            + "; no dry land near");
                            return;
                        }
                        es.putComponent(
                                e,
                                Teleport.getComponentType(),
                                Teleport.createExact(to, new Rotation3f(0, 0, 0)));
                        TitanEngine.log(
                                "ABOARD: an animal fell through "
                                        + was.titan
                                        + " at "
                                        + TitanEngine.formatVector(at)
                                        + ", set down on the shore at "
                                        + TitanEngine.formatVector(to));
                    });
        }
        h.beasts.keySet().removeIf(e -> !e.isValid() || !seen.contains(e));
    }

    @Nullable
    private static Vector3d shore(World w, Vector3d at, TitanPart root) {
        TitanShape g = shape(root);
        double from = g == null ? 8 : Math.max(8, g.reach() * 0.6);
        for (double d = from; d <= from + 128; d += 4)
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                int x = (int) Math.floor(root.pos.x + Math.cos(a) * d),
                        z = (int) Math.floor(root.pos.z + Math.sin(a) * d);
                double f = OceanWaterAdapter.floor(w, x, z, (int) Math.floor(at.y) + 30);
                if (Double.isNaN(f) || f < at.y - 40) continue;
                if (!Double.isNaN(OceanWaterAdapter.surface(w, x, z, (int) f))) continue;
                if (TitanEngine.worldBlock(w, x, (int) f, z) != 0
                        || TitanEngine.worldBlock(w, x, (int) f + 1, z) != 0) continue;
                return new Vector3d(x + 0.5, f + 0.05, z + 0.5);
            }
        return null;
    }

    static String line(World w, UUID id) {
        Rec r = here(w).all.get(id.toString());
        return r == null
                ? "not on a Titan"
                : (r.stood == null ? "not on a Titan" : "on " + r.stood.titan + "." + r.stood.part)
                        + (r.bed == null ? "" : ", bed on " + r.bed.titan);
    }

    private RidingStateStore() {}
}
