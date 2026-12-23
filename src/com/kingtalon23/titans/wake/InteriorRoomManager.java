package com.kingtalon23.titans.wake;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class InteriorRoomManager {
    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    public final Set<Long> air = new HashSet<>(), thin = new HashSet<>();
    private Set<Long> body, rind;
    private boolean open;
    private int look;
    private final Vector3d was = new Vector3d(), moves = new Vector3d();
    private boolean placed;

    public static boolean open(TitanPart p) {
        InteriorRoomManager r = p.room;
        if (r == null) return false;
        if (--r.look > 0) return r.open;
        r.look = r.open ? 40 : 8;
        boolean now = r.leadsOut(p);
        if (now != r.open)
            TitanEngine.log(
                    "ROOM "
                            + TitanEngine.root(p).name
                            + ": the heart chamber is "
                            + (now ? "open to the outside" : "closed again"));
        return r.open = now;
    }

    private boolean leadsOut(TitanPart p) {
        if (body == null) {
            Set<Long> all = new HashSet<>(), heart = new HashSet<>();
            for (TitanPart.Cell c : p.blocks) all.add(TitanShape.key(c.x(), c.y(), c.z()));
            for (Vector3i c : p.heart) heart.add(TitanShape.key(c.x, c.y, c.z));
            made(all, heart);
        }
        return leadsOut(k -> clear(p, k));
    }

    public void made(Set<Long> all, Set<Long> heart) {
        body = all;
        rind = new HashSet<>();
        for (long k : air)
            for (int[] d : N6) {
                long o = at(k, d);
                if (body.contains(o) && !heart.contains(o)) rind.add(o);
            }
    }

    boolean leadsOut(java.util.function.LongPredicate clear) {
        ArrayDeque<Long> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        for (long k : rind) if (clear.test(k) && seen.add(k)) todo.add(k);
        while (!todo.isEmpty()) {
            long k = todo.poll();
            for (int[] d : N6) {
                long o = at(k, d);
                if (air.contains(o) || seen.contains(o)) continue;
                if (!body.contains(o)) return true;
                if (clear.test(o)) {
                    seen.add(o);
                    todo.add(o);
                }
            }
        }
        return false;
    }

    private static long at(long k, int[] d) {
        return TitanShape.key(
                TitanShape.kx(k) + d[0], TitanShape.ky(k) + d[1], TitanShape.kz(k) + d[2]);
    }

    private static boolean clear(TitanPart p, long k) {
        int x = TitanShape.kx(k),
                y = TitanShape.ky(k),
                z = TitanShape.kz(k),
                id = p.blockAt(x, y, z);
        return (id == 0 || !TitanEngine.isSolid(id))
                && (id != 0
                        || x < 0
                        || y < 0
                        || z < 0
                        || x >= p.cx * 32
                        || y >= p.cy * 32
                        || z >= p.cz * 32
                        || p.sectionAt(x, y, z) != null);
    }

    public static boolean reach(TitanPart p, @Nullable Ref<EntityStore> by) {
        if (p.room == null || by == null || open(p) || p.room.leadsOut(p)) return true;
        if (!by.isValid()) return false;
        PlayerRef who = by.getStore().getComponent(by, PlayerRef.getComponentType());
        return who != null && guests.containsKey(who.getUuid()) && guests.get(who.getUuid()).p == p;
    }

    public static double ownBlow(TitanPart p, int x, int y, int z) {
        return p.room != null && p.room.thin.contains(TitanShape.key(x, y, z))
                ? UndergroundChamber.rules().get("ownBlows").getAsDouble()
                : 1;
    }

    private record Pose(Vector3d pos, Quaterniond rot) {}

    private final ArrayDeque<Pose> poses = new ArrayDeque<>();

    private static final class Guest {
        TitanPart p;
        final Vector3d last = new Vector3d();
        int stuck, wait, safe;
        final ArrayDeque<Long> back = new ArrayDeque<>();
        String name;
    }

    private static final Map<UUID, Guest> guests = new HashMap<>();
    private static final Map<UUID, Long> soft = new HashMap<>();
    private static long tick;

    public static boolean inside(@Nullable PlayerRef p) {
        return p != null && guests.containsKey(p.getUuid());
    }

    public static void clear() {
        guests.clear();
        soft.clear();
    }

    @Nullable
    public static Vector3d exitDirection(@Nullable PlayerRef who, Vector3d playerWorldPos) {
        if (who == null) return null;
        Guest g = guests.get(who.getUuid());
        if (g == null || g.p == null || g.p.room == null) return null;
        TitanPart p = g.p;
        InteriorRoomManager r = p.room;
        if (r.body == null) r.leadsOut(p);
        if (r.rind == null) return null;

        Vector3d loc = new Vector3d(playerWorldPos).sub(p.pos);
        p.rot.transformInverse(loc);
        loc.add(p.pivot);

        ArrayDeque<Long> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        for (long k : r.rind) if (clear(p, k) && seen.add(k)) todo.add(k);
        Vector3d bestExit = null;
        double bestD2 = Double.MAX_VALUE;
        while (!todo.isEmpty()) {
            long k = todo.poll();
            for (int[] d : N6) {
                long o = at(k, d);
                if (r.air.contains(o) || seen.contains(o)) continue;
                if (!r.body.contains(o)) {
                    double ex = TitanShape.kx(o) + 0.5,
                            ey = TitanShape.ky(o) + 0.5,
                            ez = TitanShape.kz(o) + 0.5;
                    double d2 =
                            (ex - loc.x) * (ex - loc.x)
                                    + (ey - loc.y) * (ey - loc.y)
                                    + (ez - loc.z) * (ez - loc.z);
                    if (d2 < bestD2) {
                        bestD2 = d2;
                        bestExit = new Vector3d(ex, ey, ez);
                    }
                    continue;
                }
                if (clear(p, o)) {
                    seen.add(o);
                    todo.add(o);
                }
            }
        }
        if (bestExit == null) return null;
        Vector3d dir = bestExit.sub(loc);
        if (dir.lengthSquared() < 1e-4) return null;
        dir.normalize();
        p.rot.transform(dir);
        return dir.normalize();
    }

    public static void tick(World w, Store<EntityStore> es) {
        tick++;
        List<TitanPart> rooms = new ArrayList<>();
        for (TitanPart p : TitanEngine.parts)
            if (p.room != null
                    && p.grid != null
                    && (p.state == State.HOVER
                            || p.state == State.ATTACHED
                            || p.state == State.FALLING)) {
                rooms.add(p);
                p.room.moves.set(p.pos).sub(p.room.placed ? p.room.was : p.pos);
                p.room.was.set(p.pos);
                p.room.placed = true;
                p.room.poses.addFirst(new Pose(new Vector3d(p.pos), new Quaterniond(p.rot)));
                while (p.room.poses.size() > 8) p.room.poses.pollLast();
            }
        if (rooms.isEmpty() && guests.isEmpty() && soft.isEmpty()) return;
        soft.values().removeIf(t -> t < tick);
        Set<UUID> here = new HashSet<>();
        for (PlayerRef pr : w.getPlayerRefs()) {
            Ref<EntityStore> ref = pr.getReference();
            if (pr.getTransform() == null || ref == null || !ref.isValid() || ref.getStore() != es)
                continue;
            UUID id = pr.getUuid();
            here.add(id);
            Vector3d feet = pr.getTransform().getPosition();
            Guest g = guests.get(id);
            if (g == null) {
                for (TitanPart p : rooms) {
                    if (feet.distanceSquared(p.pos) > 100 * 100) continue;
                    Vector3d v = local(p, feet, 0.9);
                    if (!p.room.air.contains(cell(v)) || !clear(p, cell(v))) continue;
                    g = new Guest();
                    g.p = p;
                    g.last.set(v);
                    g.name = pr.getUsername();
                    guests.put(id, g);
                    TitanEngine.log(
                            "ROOM "
                                    + TitanEngine.root(p).name
                                    + ": "
                                    + g.name
                                    + " is inside the heart chamber");
                    break;
                }
                continue;
            }
            soft.put(id, tick + 90);
            if (g.wait > 0) g.wait--;
            if (!rooms.contains(g.p)) {
                guests.remove(id);
                TitanEngine.log("ROOM: " + g.name + " is out, the body has become world blocks");
                continue;
            }
            Vector3d v = local(g.p, feet, 0.9);
            boolean free = clear(g.p, cell(v)), room = g.p.room.air.contains(cell(v));
            if (!free || !room)
                for (Pose o : g.p.room.poses) {
                    Vector3d u =
                            new Quaterniond(o.rot)
                                    .conjugate()
                                    .transform(new Vector3d(feet).add(0, 0.9, 0).sub(o.pos))
                                    .add(g.p.pivot);
                    if (!clear(g.p, cell(u)) || !g.p.room.air.contains(cell(u))) continue;
                    v = u;
                    free = room = true;
                    break;
                }
            if (free && (room || !through(g.p, g.last, v))) {
                g.stuck = 0;
                g.last.set(v);
                if (!room && !nearRoom(g.p, v)) {
                    guests.remove(id);
                    TitanEngine.log(
                            "ROOM "
                                    + TitanEngine.root(g.p).name
                                    + ": "
                                    + g.name
                                    + " has left the heart chamber");
                }
                continue;
            }
            if (g.wait == 0 && v.distance(g.last) > 8) {
                guests.remove(id);
                TitanEngine.log("ROOM: " + g.name + " is gone from the heart chamber (teleported)");
                continue;
            }
            if (GrappleRigController.hooked(id)) {
                if (free) g.last.set(v);
                g.stuck = 0;
                continue;
            }
            g.stuck++;
            if (g.wait > 0 || free && g.stuck < 2 || !free && g.stuck < 4) continue;
            while (!g.back.isEmpty() && g.back.peekFirst() < tick - 150) g.back.pollFirst();
            g.back.add(tick);
            g.wait = 10;
            g.stuck = 0;
            Vector3d to = g.back.size() > 6 ? null : stand(g.p, g.last);
            String how = "back into the room";
            if (to == null) {
                to = outside(w, g.p);
                how = "down beside the Titan, the room turns too much";
                guests.remove(id);
                soft.put(id, tick + 150);
            }
            if (to == null) {
                TitanEngine.log(
                        "ROOM "
                                + TitanEngine.root(g.p).name
                                + ": nowhere to set "
                                + g.name
                                + " down");
                continue;
            }
            TitanEngine.log(
                    String.format(
                            "ROOM %s: a wall went %s %s, set %s at %s (%d times in 5 s)",
                            TitanEngine.root(g.p).name,
                            free ? "past" : "into",
                            g.name,
                            how,
                            TitanEngine.formatVector(to),
                            g.back.size()));
            Vector3d there = to;
            SafeExecutor.on(
                    w,
                    () -> {
                        if (ref.isValid())
                            es.putComponent(
                                    ref,
                                    Teleport.getComponentType(),
                                    Teleport.createForPlayer(
                                            there, pr.getTransform().getRotation()));
                    });
        }
        guests.keySet().retainAll(here);
        for (TitanPart p : rooms) {
            TitanPart root = TitanEngine.root(p);
            if (root.walker == null) continue;
            boolean has = false;
            for (Guest g : guests.values()) has |= g.p == p;
            if (has != root.walker.carries)
                TitanEngine.log(
                        "ROOM "
                                + root.name
                                + ": "
                                + (has
                                        ? "keeps its body level for who is inside"
                                        : "nobody inside, leans into a run again"));
            root.walker.carries = has;
        }
    }

    private static long cell(Vector3d v) {
        return TitanShape.key((int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z));
    }

    private static Vector3d local(TitanPart p, Vector3d feet, double up) {
        return new Quaterniond(p.rot)
                .conjugate()
                .transform(new Vector3d(feet).add(0, up, 0).sub(p.pos))
                .add(p.pivot);
    }

    private static boolean nearRoom(TitanPart p, Vector3d v) {
        for (int i = 0; i < 125; i++)
            if (p.room.air.contains(
                    TitanShape.key(
                            (int) Math.floor(v.x) + i % 5 - 2,
                            (int) Math.floor(v.y) + i / 5 % 5 - 2,
                            (int) Math.floor(v.z) + i / 25 - 2))) return true;
        return false;
    }

    private static boolean through(TitanPart p, Vector3d a, Vector3d b) {
        int n = (int) Math.ceil(a.distance(b) / 0.25);
        for (int i = 1; i < n; i++)
            if (!clear(p, cell(new Vector3d(a).lerp(b, i / (double) n)))) return true;
        return false;
    }

    @Nullable
    private static Vector3d stand(TitanPart p, Vector3d near) {
        Vector3d best = null;
        double least = 1e9;
        for (long k : p.room.air) {
            Vector3d c =
                    new Vector3d(
                            TitanShape.kx(k) + 0.5, TitanShape.ky(k) + 0.5, TitanShape.kz(k) + 0.5);
            double far = c.distance(near);
            if (far >= least) continue;
            Vector3d mid = p.rot.transform(new Vector3d(c).sub(p.pivot)).add(p.pos),
                    foot = new Vector3d(mid).sub(0, 0.9, 0);
            boolean ok = true, floor = false;
            for (double up : new double[] {0.1, 0.9, 1.7}) ok &= clear(p, cell(local(p, foot, up)));
            for (double down : new double[] {-0.4, -1.2})
                floor |= ok && !clear(p, cell(local(p, foot, down)));
            if (!ok) continue;
            if (!floor) far += 3;
            if (far < least) {
                least = far;
                best = foot;
            }
        }
        return best == null ? null : best.fma(3, p.room.moves);
    }

    @Nullable
    private static Vector3d outside(World w, TitanPart p) {
        TitanPart root = TitanEngine.root(p);
        double s = root.walker != null ? root.walker.scale : 1,
                start = TitanEngine.rng.nextDouble() * Math.PI * 2;
        for (double far = 20 * s; far < 60 * s; far += 8 * s)
            for (int i = 0; i < 12; i++) {
                double a = start + i * Math.PI / 6;
                int x = (int) Math.floor(p.pos.x + Math.sin(a) * far),
                        z = (int) Math.floor(p.pos.z + Math.cos(a) * far);
                double h =
                        TitanEngine.groundTop(
                                w, x, z, (int) (p.pos.y + 10 * s), (int) (p.pos.y - 50 * s));
                if (!Double.isNaN(h)
                        && TitanEngine.worldBlock(w, x, (int) h, z) == 0
                        && TitanEngine.worldBlock(w, x, (int) h + 1, z) == 0)
                    return new Vector3d(x + 0.5, h + 0.05, z + 0.5);
            }
        return null;
    }

    public static final class Safe extends DamageEventSystem {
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
            if (soft.isEmpty() || d.isCancelled()) return;
            SafeExecutor.run("Safe", () -> handled(index, chunk, store, buffer, d));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull Damage d) {
            if (soft.isEmpty() || d.isCancelled()) return;
            PlayerRef p = chunk.getComponent(index, PlayerRef.getComponentType());
            if (p == null || !soft.containsKey(p.getUuid())) return;
            DamageCause c = d.getCause();
            if (c == null || c != DamageCause.FALL && c != DamageCause.SUFFOCATION) return;
            d.setCancelled(true);
            TitanEngine.log(
                    String.format(
                            "ROOM: %s takes no %s damage (%.1f)",
                            p.getUsername(), c.getId(), d.getAmount()));
        }
    }
}
