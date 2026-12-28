package com.kingtalon23.titans.core;

import static com.kingtalon23.titans.core.TitanEngine.*;
import static com.kingtalon23.titans.core.TitanPart.*;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemTool;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemToolSpec;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealth;
import com.hypixel.hytale.server.core.modules.blockhealth.BlockHealthSection;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.interaction.BlockHarvestUtils;
import com.hypixel.hytale.server.core.modules.time.TimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.behavior.HearingSensor;
import com.kingtalon23.titans.body.SlopeOrientation;
import com.kingtalon23.titans.combat.ProjectileManager;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.gear.GrappleCablePhysics;
import com.kingtalon23.titans.gear.GrappleRigController;
import com.kingtalon23.titans.gear.TitanBladeGeometry;
import com.kingtalon23.titans.persistence.TitanHomeStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.StructuralJoint;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.wake.InteriorRoomManager;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.wake.UndergroundChamber;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class TitanPartDamageHandler {
    static final long VANILLA_HEAL_DELAY_S = 5;
    static final float VANILLA_HEAL_PER_S = 0.1f;
    private static Field healthField;
    private static boolean healthFieldTried;

    public record SelfHit(int broken, int touched, double hp, int neck) {}

    public static SelfHit hurtOwn(
            Store<EntityStore> es, TitanPart p, Vector3d at, double radius, double hp) {
        Vector3d v =
                new Quaterniond(p.rot)
                        .conjugate()
                        .transform(new Vector3d(at).sub(p.pos))
                        .add(p.pivot);
        Instant now = es.getResource(TimeResource.getResourceType()).getNow();
        int broken = 0,
                touched = 0,
                neck = p.neck.isEmpty() ? -1 : neckLeft(p),
                R = (int) Math.ceil(radius),
                vx = (int) Math.floor(v.x),
                vy = (int) Math.floor(v.y),
                vz = (int) Math.floor(v.z);
        double took = 0;
        Map<TitanPart, int[]> may = new HashMap<>();
        for (TitanPart q : parts)
            if ((q == p || q.parent == p) && q.joint != null && q.state == State.ATTACHED) {
                StructuralJoint.Found f = count(q, 60);
                if (f != null)
                    may.put(q, new int[] {Math.min(f.carry() / 2, f.carry() - holds(q) - 1)});
            }
        for (int x = vx - R; x <= vx + R; x++)
            for (int y = vy - R; y <= vy + R; y++)
                for (int z = vz - R; z <= vz + R; z++) {
                    double q = v.distance(x + 0.5, y + 0.5, z + 0.5) / radius;
                    if (q >= 1 || p.isHeart(x, y, z)) continue;
                    Ref<ChunkStore> sec = p.sectionAt(x, y, z);
                    int id = sec == null ? 0 : p.blockAt(x, y, z);
                    if (OreDistribution.is(id)
                            || blockName(id).startsWith("Rock_Crystal_")
                                    && InteriorRoomManager.ownBlow(p, x, y, z) == 1) continue;
                    BlockHealthSection h =
                            id == 0
                                    ? null
                                    : sec.getStore()
                                            .getComponent(
                                                    sec, BlockHealthSection.getComponentType());
                    if (h == null) continue;
                    float eff = p.hpAt(blockName(id)),
                            before = h.getHealth(x, y, z),
                            part =
                                    (float)
                                            (hp
                                                    * InteriorRoomManager.ownBlow(p, x, y, z)
                                                    * p.multiplier()
                                                    * (1 - 0.65 * q * q)
                                                    / eff);
                    if (before - part <= 0.02f) {
                        boolean stays = false;
                        for (Map.Entry<TitanPart, int[]> e : may.entrySet())
                            stays |=
                                    e.getKey().joint.tight(e.getKey() != p, x, y, z)
                                            && e.getValue()[0] <= 0;
                        if (stays) part = before - 0.05f;
                        else
                            for (Map.Entry<TitanPart, int[]> e : may.entrySet())
                                if (e.getKey().joint.tight(e.getKey() != p, x, y, z))
                                    e.getValue()[0]--;
                    }
                    if (part <= 0) continue;
                    float left = h.damage(x, y, z, part, now);
                    took += Math.min(before, part) * eff;
                    touched++;
                    if (BlockHealth.isDestroyed(left)
                            && BlockOperations.setBlock(
                                    p.grid,
                                    sec,
                                    x,
                                    y,
                                    z,
                                    0,
                                    BlockType.EMPTY,
                                    0,
                                    0,
                                    broken % 4 == 0 ? 0 : BlockReleaseQueue.SILENT)) {
                        broken++;
                        broke(p, x, y, z);
                    }
                    ChunkSection meta =
                            sec.getStore().getComponent(sec, ChunkSection.getComponentType());
                    if (meta != null) meta.markNeedsSaving();
                }
        if (touched > 0) {
            markHit(p, es);
            keepTicking(p, "self hit");
        }
        return new SelfHit(broken, touched, took, neck < 0 ? -1 : neckLeft(p));
    }

    static void markHit(TitanPart p, Store<EntityStore> es) {
        TitanPart r = root(p);
        r.lastHit = es.getResource(TimeResource.getResourceType()).getNow();
        r.healing = false;
    }

    @SuppressWarnings("unchecked")
    static Map<Short, BlockHealth> damaged(Ref<ChunkStore> sec) {
        if (sec == null || !sec.isValid()) return Map.of();
        BlockHealthSection h =
                sec.getStore().getComponent(sec, BlockHealthSection.getComponentType());
        if (h == null || h.isEmpty()) return Map.of();
        if (!healthFieldTried) {
            healthFieldTried = true;
            try {
                healthField = BlockHealthSection.class.getDeclaredField("health");
                healthField.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                healthField = null;
                log(
                        "HEAL: no access to BlockHealthSection.health ("
                                + e
                                + "); Titan blocks keep the vanilla 5 s delay");
            }
        }
        if (healthField == null) return Map.of();
        try {
            Map<Short, BlockHealth> m = (Map<Short, BlockHealth>) healthField.get(h);
            return m == null ? Map.of() : m;
        } catch (IllegalAccessException e) {
            return Map.of();
        }
    }

    static int damagedCount(TitanPart root) {
        int n = 0;
        for (TitanPart p : parts)
            if (root(p) == root)
                for (Ref<ChunkStore> sec : p.sections.values()) n += damaged(sec).size();
        return n;
    }

    static void healTick(Store<EntityStore> es, float dt) {
        Instant now = es.getResource(TimeResource.getResourceType()).getNow();
        boolean ownRate = Math.abs(TitanHealthConfig.healPerSecond - VANILLA_HEAL_PER_S) > 1e-4;
        for (TitanPart r : parts) {
            if (r.parent != null || r.lastHit == null || r.dying != null) continue;
            Instant healAt =
                    r.lastHit.plusMillis((long) (TitanHealthConfig.healDelaySeconds * 1000));
            boolean combat = now.isBefore(healAt);
            Instant stamp = ownRate ? now : healAt.minusSeconds(VANILLA_HEAL_DELAY_S);
            if (!combat && !r.healing) {
                r.healing = true;
                for (TitanPart p : parts)
                    if (root(p) == r && p.pool < 1)
                        log(p.name + ": heart heals from " + heartLine(p));
                log(r.name + " out of combat, healing " + damagedCount(r) + " damaged blocks");
            }
            for (TitanPart p : parts) {
                if (p.sections.isEmpty() || root(p) != r) continue;
                if (!combat && p.pool > 0)
                    p.pool = Math.min(1, p.pool + TitanHealthConfig.healPerSecond * dt);
                for (Ref<ChunkStore> sec : p.sections.values()) {
                    Map<Short, BlockHealth> m = damaged(sec);
                    if (m.isEmpty()) continue;
                    for (BlockHealth b : m.values()) b.setLastDamageGameTime(stamp);
                    if (ownRate && !combat)
                        sec.getStore()
                                .getComponent(sec, BlockHealthSection.getComponentType())
                                .tickRegeneration(now, dt, 0L, TitanHealthConfig.healPerSecond);
                }
            }
        }
    }

    public static void healStatus(Store<EntityStore> es, Consumer<String> reply) {
        Instant now = es.getResource(TimeResource.getResourceType()).getNow();
        int n = 0;
        for (TitanPart r : parts) {
            if (r.parent != null) continue;
            n++;
            String s;
            if (r.dying != null) s = r.name + ": dead";
            else if (r.lastHit == null)
                s = r.name + ": never hit, " + damagedCount(r) + " damaged blocks";
            else {
                double since = Duration.between(r.lastHit, now).toMillis() / 1000.0;
                s =
                        String.format(
                                "%s: last hit %.1f s ago, %d damaged blocks, %s",
                                r.name,
                                since,
                                damagedCount(r),
                                since < TitanHealthConfig.healDelaySeconds
                                        ? String.format(
                                                "healing starts in %.1f s",
                                                TitanHealthConfig.healDelaySeconds - since)
                                        : "out of combat (heals "
                                                + TitanHealthConfig.healPerSecond
                                                + "/s)");
            }
            log("heal status " + s);
            reply.accept(s);
        }
        if (n == 0) reply.accept("no titan");
    }

    static Ref<ChunkStore> target(TitanPart p, int lx, int ly, int lz, Consumer<String> reply) {
        if (p == null) {
            reply.accept("no such part; /titan info lists them");
            return null;
        }
        if (p.grid == null || p.sections.isEmpty()) {
            reply.accept(p.name + " is " + p.state + " and has no grid");
            return null;
        }
        Ref<ChunkStore> sec = p.sectionAt(lx, ly, lz);
        if (sec == null) {
            reply.accept(lx + "," + ly + "," + lz + " is outside " + p.name + "'s loaded sections");
            return null;
        }
        keepTicking(p, "cmd");
        return sec;
    }

    static String hpLine(TitanPart p, Ref<ChunkStore> sec, int lx, int ly, int lz) {
        Store<ChunkStore> cs = sec.getStore();
        int id = cs.getComponent(sec, BlockSection.getComponentType()).get(lx, ly, lz);
        if (id == 0) return p.name + " " + lx + "," + ly + "," + lz + ": air";
        String bid = blockName(id);
        BlockHealthSection h = cs.getComponent(sec, BlockHealthSection.getComponentType());
        float frac = h == null ? 1f : h.getHealth(lx, ly, lz);
        if (p.isHeart(lx, ly, lz))
            return String.format(
                    "%s %d,%d,%d %s: heart, shared health %s, cracks at %.3f",
                    p.name, lx, ly, lz, bid, heartLine(p), frac);
        float eff = p.hpAt(bid);
        return String.format(
                "%s %d,%d,%d %s: HP %.1f / %.1f (table %.0f x %s %.2f), health %.3f",
                p.name,
                lx,
                ly,
                lz,
                bid,
                frac * eff,
                eff,
                TitanHealthConfig.tableHp(bid),
                p.className,
                p.multiplier(),
                frac);
    }

    public static void hp(String part, int lx, int ly, int lz, Consumer<String> reply) {
        TitanPart p = findPart(part);
        Ref<ChunkStore> sec = target(p, lx, ly, lz, reply);
        if (sec == null) return;
        String s = hpLine(p, sec, lx, ly, lz);
        log("hp " + s);
        reply.accept(s);
    }

    public static void hit(
            Store<EntityStore> es,
            Ref<EntityStore> player,
            String part,
            int lx,
            int ly,
            int lz,
            float hpDamage,
            Consumer<String> reply) {
        TitanPart p = findPart(part);
        Ref<ChunkStore> sec = target(p, lx, ly, lz, reply);
        if (sec == null) return;
        Store<ChunkStore> cs = sec.getStore();
        BlockSection bs = cs.getComponent(sec, BlockSection.getComponentType());
        int id = bs.get(lx, ly, lz);
        if (id == 0) {
            reply.accept("no block at " + lx + "," + ly + "," + lz + " on " + p.name);
            return;
        }
        if (p.isHeart(lx, ly, lz)) {
            String was = heartLine(p);
            hurtHeart(es, p, hpDamage, player, "/titan hit");
            reply.accept(p.name + " heart: " + was + " -> " + heartLine(p));
            return;
        }
        markHit(p, es);
        TitanCombatController.felt(p, lx, ly, lz, player);
        String before = hpLine(p, sec, lx, ly, lz);
        Vector3i pos = new Vector3i(lx, ly, lz);
        pendingGrid = p.grid;
        pendingPos = new Vector3i(pos);
        pendingHp = hpDamage;
        pendingSeen = false;
        boolean broke;
        String path = "performBlockDamage";
        try {
            broke =
                    BlockHarvestUtils.performBlockDamage(
                            player, null, pos, null, null, null, false, 1.0f, 0, false, sec, es,
                            cs);
        } finally {
            pendingGrid = null;
            pendingPos = null;
            pendingHp = -1f;
        }
        if (!pendingSeen) {
            BlockHealthSection h = cs.getComponent(sec, BlockHealthSection.getComponentType());
            float frac = hpDamage / p.hpAt(blockName(id));
            float left =
                    h.damage(
                            lx,
                            ly,
                            lz,
                            frac,
                            es.getResource(TimeResource.getResourceType()).getNow());
            ChunkSection meta = cs.getComponent(sec, ChunkSection.getComponentType());
            if (meta != null) meta.markNeedsSaving();
            broke = BlockHealth.isDestroyed(left);
            if (broke) BlockHarvestUtils.performBlockBreak(player, null, pos, 0, sec, es, cs);
            path = "direct BlockHealthSection.damage (no DamageBlockEvent fired)";
        }
        String after = bs.get(lx, ly, lz) == 0 ? "destroyed" : hpLine(p, sec, lx, ly, lz);
        String msg =
                String.format(
                        "hit %.1f HP via %s | before: %s | after: %s | broke=%s",
                        hpDamage, path, before, after, broke);
        log(msg);
        reply.accept(msg);
    }

    public static void cut(
            Store<EntityStore> es, Ref<EntityStore> player, String part, Consumer<String> reply) {
        TitanPart p = findPart(part);
        if (p == null) {
            List<TitanPart> l = new ArrayList<>();
            for (TitanPart q : parts) if (q.name.endsWith("." + part)) l.add(q);
            if (l.size() == 1) p = l.get(0);
            else {
                String m =
                        l.isEmpty()
                                ? "no such part " + part
                                : "which one? "
                                        + String.join(", ", l.stream().map(q -> q.name).toList());
                log("cut: " + m);
                reply.accept(m);
                return;
            }
        }
        if (p.neck.isEmpty()) {
            reply.accept(p.name + " has no neck");
            return;
        }
        int n = 0;
        for (Vector3i c : p.neck) {
            Ref<ChunkStore> sec = target(p, c.x, c.y, c.z, reply);
            if (sec == null) return;
            if (p.blockAt(c.x, c.y, c.z) == 0) continue;
            BlockHarvestUtils.performBlockBreak(
                    player, null, new Vector3i(c), 0, sec, es, sec.getStore());
            n++;
        }
        String msg =
                "cut "
                        + p.name
                        + ": broke "
                        + n
                        + " neck block(s), "
                        + neckLeft(p)
                        + " left (sever happens on the next tick)";
        log(msg);
        reply.accept(msg);
    }

    public static final class OnDamage extends EntityEventSystem<EntityStore, DamageBlockEvent> {
        public OnDamage() {
            super(DamageBlockEvent.class);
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
                @Nonnull DamageBlockEvent ev) {
            SafeExecutor.run("OnDamage", () -> handled(index, chunk, store, buffer, ev));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull DamageBlockEvent ev) {
            TitanPart p = findPartByGrid(ev.getChunkGrid());
            if (p == null && !ev.isCancelled())
                SleepingTitanManager.touched(
                        store,
                        ev.getTargetBlock().x,
                        ev.getTargetBlock().y,
                        ev.getTargetBlock().z,
                        false,
                        chunk.getReferenceTo(index));
            if (p == null && !ev.isCancelled())
                TitanCombatController.noise(
                        store.getExternalData().getWorld(),
                        chunk.getReferenceTo(index),
                        new Vector3d(
                                ev.getTargetBlock().x + 0.5,
                                ev.getTargetBlock().y + 0.5,
                                ev.getTargetBlock().z + 0.5),
                        HearingSensor.Noise.DIG,
                        false);
            if (p == null || ev.isCancelled()) return;
            if (p.lid != null) {
                ev.setDamage(0);
                ev.setCancelled(true);
                SleepingTitanManager.touched(store, p.lid, false, chunk.getReferenceTo(index));
                return;
            }
            String bid = ev.getBlockType() == null ? null : ev.getBlockType().getId();
            float vanilla = ev.getDamage();
            Vector3i t = ev.getTargetBlock();
            String tool = miningTool(ev.getItemInHand());
            if (tool != null && p.isHeart(t.x, t.y, t.z)) {
                ev.setDamage(0);
                ev.setCancelled(true);
                log("HEART " + p.name + ": " + tool + " does nothing, only weapons hurt it");
                return;
            }
            boolean heart = p.isHeart(t.x, t.y, t.z);
            boolean ours =
                    pendingHp >= 0 && pendingGrid == ev.getChunkGrid() && t.equals(pendingPos);
            Long swung = swings.get(chunk.getReferenceTo(index));
            if (tool == null
                    && !ours
                    && !swinging
                    && swung != null
                    && ticks - swung <= SWING_TICKS) {
                ev.setDamage(0);
                ev.setCancelled(true);
                return;
            }
            TitanCombatController.felt(p, t.x, t.y, t.z, chunk.getReferenceTo(index));
            if (tool == null && !ours && OreDistribution.is(p.blockAt(t.x, t.y, t.z))) {
                ev.setDamage(0);
                ev.setCancelled(true);
                return;
            }
            if (heart) {
                ev.setDamage(0);
                ev.setCancelled(true);
                float hp = TitanHealthConfig.weaponHp(weaponId(ev.getItemInHand()));
                Ref<EntityStore> by = chunk.getReferenceTo(index);
                String with = weaponId(ev.getItemInHand());
                SafeExecutor.on(
                        store.getExternalData().getWorld(),
                        () -> hurtHeart(store, p, hp, by, with));
                return;
            }
            markHit(p, store);
            float eff = p.hpAt(bid);
            if (tool != null
                    && !(pendingHp >= 0
                            && pendingGrid == ev.getChunkGrid()
                            && t.equals(pendingPos))) {
                log(
                        String.format(
                                "mine %s %d,%d,%d %s with %s: vanilla %.4f health (Titan HP not"
                                        + " used)",
                                p.name, t.x, t.y, t.z, bid, tool, vanilla));
                return;
            }
            float hpDmg;
            if (pendingHp >= 0 && pendingGrid == ev.getChunkGrid() && t.equals(pendingPos)) {
                hpDmg = pendingHp;
                pendingSeen = true;
            } else hpDmg = TitanHealthConfig.weaponHp(weaponId(ev.getItemInHand()));
            float frac = hpDmg / eff;
            ev.setDamage(frac);
            float health = ev.getCurrentDamage();
            log(
                    String.format(
                            "damage %s %d,%d,%d %s: vanilla %.3f -> %.1f HP of %.1f (%s x%.2f) ="
                                    + " %.4f health; HP %.1f -> %.1f",
                            p.name,
                            t.x,
                            t.y,
                            t.z,
                            bid,
                            vanilla,
                            hpDmg,
                            eff,
                            p.className,
                            p.multiplier(),
                            frac,
                            health * eff,
                            Math.max(0, health - frac) * eff));
        }
    }

    public static String miningTool(ItemStack stack) {
        if (stack == null) return null;
        try {
            Item it = stack.getItem();
            if (it == null || it.getTool() == null) return null;
            ItemToolSpec[] specs = it.getTool().getSpecs();
            return specs == null || specs.length == 0 ? null : stack.getItemId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static final int SWING_TICKS = 20;
    public static final Map<Ref<EntityStore>, Long> swings = new HashMap<>();
    private static boolean swinging;

    public static String weaponId(@Nullable ItemStack stack) {
        try {
            return stack != null && stack.getItem() != null && stack.getItem().getWeapon() != null
                    ? stack.getItemId()
                    : "hand";
        } catch (RuntimeException e) {
            return "hand";
        }
    }

    static void weaponHit(
            World w, Ref<EntityStore> player, TitanPart p, Vector3i pos, ItemStack item) {
        weaponHit(w, player, p, pos, item, Double.NaN, false, SlopeOrientation.FLAT);
    }

    public static void weaponHit(
            World w,
            Ref<EntityStore> player,
            TitanPart p,
            Vector3i pos,
            ItemStack item,
            double speed,
            boolean heavy,
            SlopeOrientation.Way way) {
        if (p.lid != null) {
            SafeExecutor.on(
                    w,
                    () -> {
                        if (player.isValid())
                            SleepingTitanManager.touched(player.getStore(), p.lid, false, player);
                    });
            return;
        }
        String weapon = weaponId(item),
                itemId =
                        item == null || weapon.equals(item.getItemId())
                                ? weapon
                                : item.getItemId() + " (as a bare hand)";
        float table = TitanHealthConfig.weaponHp(weapon);
        swings.keySet().removeIf(r -> !r.isValid());
        swings.put(player, ticks);
        Vector3i at = new Vector3i(pos);
        int deep = TitanHealthConfig.cuts(weapon);
        SafeExecutor.on(
                w,
                () -> {
                    Ref<ChunkStore> sec = target(p, at.x, at.y, at.z, s -> log("weapon hit: " + s));
                    if (sec == null || p.blockAt(at.x, at.y, at.z) == 0) return;
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    double
                            fast =
                                    !GrappleRigController.blades(weapon)
                                            ? Double.NaN
                                            : Double.isNaN(speed)
                                                    ? GrappleRigController.speed(player, p, at)
                                                    : speed,
                            more = TitanBladeGeometry.factor(fast);
                    float hp = (float) (table * more);
                    if (heavy && GrappleRigController.blades(weapon)) {
                        slice(
                                w,
                                es,
                                player,
                                p,
                                at,
                                weapon,
                                itemId,
                                (float) (hp * GrappleCablePhysics.g("heavyDamage")),
                                deep + (int) GrappleCablePhysics.g("heavyDeeper"),
                                fast,
                                more,
                                way);
                        return;
                    }
                    TitanCombatController.felt(p, at.x, at.y, at.z, player, hp * Math.max(1, deep));
                    if (deep <= 1) {
                        strike(w, es, player, p, at, hp, itemId, false);
                        return;
                    }
                    Vector3i face = struckFace(es, player, p, at);
                    List<Vector3i> line = TitanBladeGeometry.line(at, face, deep, kinds(p, at));
                    int[] n = new int[4];
                    String struck = blockName(p.blockAt(at.x, at.y, at.z));
                    for (int i = 0; i < line.size(); i++)
                        n[
                                strike(
                                        w,
                                        es,
                                        player,
                                        p,
                                        line.get(i),
                                        hp,
                                        itemId,
                                        i > 0 || GrappleRigController.blades(weapon))]++;
                    if (GrappleRigController.blades(weapon))
                        bites(
                                es,
                                player,
                                p,
                                at,
                                struck,
                                "Sword_Swing_Vertical",
                                GrappleCablePhysics.g("hitKick"),
                                fast,
                                more,
                                false);
                    log(
                            String.format(
                                    "CUT %s into %s through its %s face: %d of %d blocks deep, %d"
                                        + " damaged, %d broken, %d ore left alone, at %.1f blocks/s"
                                        + " x%.2f%s",
                                    itemId,
                                    p.name,
                                    face.x != 0
                                            ? face.x > 0 ? "+x" : "-x"
                                            : face.y != 0
                                                    ? face.y > 0 ? "+y" : "-y"
                                                    : face.z > 0 ? "+z" : "-z",
                                    line.size(),
                                    deep,
                                    n[1],
                                    n[2],
                                    n[0],
                                    Double.isNaN(fast) ? 0 : fast,
                                    more,
                                    n[3] > 0
                                            ? ", the heart once"
                                            : line.size() < deep ? ", then a gap" : ""));
                });
    }

    public static void fireHit(
            World w, Ref<EntityStore> by, TitanPart p, Vector3i pos, String with) {
        if (p.lid != null) return;
        Vector3i at = new Vector3i(pos);
        float hp = TitanHealthConfig.weaponHp(with);
        SafeExecutor.on(
                w,
                () -> {
                    if (target(p, at.x, at.y, at.z, s -> log("fire hit: " + s)) == null
                            || p.blockAt(at.x, at.y, at.z) == 0) return;
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    TitanCombatController.felt(p, at.x, at.y, at.z, by, hp);
                    strike(w, es, by, p, at, hp, with, false);
                });
    }

    private static int strike(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanPart p,
            Vector3i at,
            float hp,
            String itemId,
            boolean quiet) {
        Ref<ChunkStore> sec = p.sectionAt(at.x, at.y, at.z);
        if (sec == null) return 0;
        Store<ChunkStore> cs = sec.getStore();
        int id = p.blockAt(at.x, at.y, at.z);
        BlockHealthSection h = cs.getComponent(sec, BlockHealthSection.getComponentType());
        if (p.isHeart(at.x, at.y, at.z)) {
            hurtHeart(es, p, hp, player, itemId);
            return 3;
        }
        markHit(p, es);
        p.striker = player;
        if (OreDistribution.is(id)) {
            if (!slicing)
                log(
                        "weapon "
                                + itemId
                                + " hit "
                                + p.name
                                + " on "
                                + blockName(id)
                                + ": glances off, ore takes a pickaxe");
            return 0;
        }
        float eff = p.hpAt(blockName(id));
        TitanPart top = root(p);
        if (top.walker != null) {
            double g = top.walker.armorMultiplier(place(p, at), p == top);
            if (g != 1) {
                log(String.format("guard %s: takes %.2f of the blow", top.name, g));
                hp *= (float) g;
            }
        }
        if (top.walker != null) {
            double g = top.walker.weaponDamageMultiplier(itemId, blockName(id));
            if (g != 1) {
                log(
                        String.format(
                                "weak %s: %s on %s hits %.2f times as hard",
                                top.name, itemId, blockName(id), g));
                hp *= (float) g;
            }
        }
        float before = h.getHealth(at.x, at.y, at.z);
        float left =
                h.damage(
                        at.x,
                        at.y,
                        at.z,
                        hp / eff,
                        es.getResource(TimeResource.getResourceType()).getNow());
        ChunkSection meta = cs.getComponent(sec, ChunkSection.getComponentType());
        if (meta != null) meta.markNeedsSaving();
        boolean broke = BlockHealth.isDestroyed(left);
        if (broke)
            BlockHarvestUtils.performBlockBreak(
                    player,
                    null,
                    new Vector3i(at),
                    quiet ? BlockReleaseQueue.SILENT : 0,
                    sec,
                    es,
                    cs);
        if (top.walker != null)
            top.walker.onPartStruck(p, new Vector3i(at), blockName(id), itemId, broke, player);
        if (slicing) return broke ? 2 : 1;
        keepTicking(p, "weapon");
        log(
                String.format(
                        "weapon %s hit %s %d,%d,%d %s: %.1f HP of %.1f (%s x%.2f); HP %.1f ->"
                                + " %.1f%s",
                        itemId,
                        p.name,
                        at.x,
                        at.y,
                        at.z,
                        blockName(id),
                        hp,
                        eff,
                        p.className,
                        p.multiplier(),
                        before * eff,
                        Math.max(0, left) * eff,
                        broke ? " BROKEN" : ""));
        return broke ? 2 : 1;
    }

    private static void bites(
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanPart p,
            Vector3i at,
            String struck,
            String shake,
            double kick,
            double fast,
            double more,
            boolean big) {
        TransformComponent t =
                player.isValid()
                        ? es.getComponent(player, TransformComponent.getComponentType())
                        : null;
        PlayerRef who = t == null ? null : es.getComponent(player, PlayerRef.getComponentType());
        if (who == null) return;
        SleepingTitanManager.bite(
                es,
                who.getUsername(),
                place(p, at),
                new Vector3d(t.getPosition()).add(0, 1.4, 0),
                struck,
                big || p.blockAt(at.x, at.y, at.z) == 0,
                more,
                fast >= GrappleCablePhysics.g("hitFast"),
                big);
        CameraQuakeEffects.kick(who, shake, kick);
    }

    private static java.util.function.Function<Vector3i, TitanBladeGeometry.Kind> kinds(
            TitanPart p, @Nullable Vector3i struck) {
        return v -> {
            if (p.isHeart(v.x, v.y, v.z)) return TitanBladeGeometry.Kind.HEART;
            int id = p.blockAt(v.x, v.y, v.z);
            if (id == 0 || !v.equals(struck) && !isSolid(id)) return TitanBladeGeometry.Kind.AIR;
            BlockType bt = BlockType.getAssetMap().getAsset(id);
            if (bt != null && UndergroundChamber.CAGE_BLOCK.equals(bt.getId()))
                return TitanBladeGeometry.Kind.CAGE;
            return OreDistribution.is(id)
                    ? TitanBladeGeometry.Kind.ORE
                    : TitanBladeGeometry.Kind.ROCK;
        };
    }

    private record Cut(TitanPart p, List<Vector3i> cells) {}

    private static final class Slice {
        World w;
        Ref<EntityStore> player;
        String itemId, name, how;
        float hp;
        double fast, more;
        int want;
        List<Cut> cuts;
        int puffs, done, tick, ticks, broken, hurt, ore, over;
        boolean heart;
        long worst, sum;
        final java.util.Map<TitanPart, Integer> on = new java.util.LinkedHashMap<>();
    }

    static final List<Slice> slices = new ArrayList<>();
    static boolean slicing;

    static Vector3d place(TitanPart p, Vector3i c) {
        return p.rot.transform(new Vector3d(c.x + 0.5, c.y + 0.5, c.z + 0.5).sub(p.pivot))
                .add(p.pos);
    }

    private static void slice(
            World w,
            Store<EntityStore> es,
            Ref<EntityStore> player,
            TitanPart p,
            Vector3i at,
            String weapon,
            String itemId,
            float hp,
            int deep,
            double fast,
            double more,
            SlopeOrientation.Way way) {
        long from = System.nanoTime();
        Vector3i face = struckFace(es, player, p, at);
        var head =
                player.isValid()
                        ? es.getComponent(
                                player,
                                com.hypixel.hytale.server.core.modules.entity.component.HeadRotation
                                        .getComponentType())
                        : null;
        Vector3d look = head == null ? new Vector3d(0, 0, 1) : new Vector3d(head.getDirection()),
                along = SlopeOrientation.dir(way.angle(), look),
                aside = SlopeOrientation.dir(way.angle() - 90, look);
        Quaterniond back = new Quaterniond(p.rot).conjugate();
        back.transform(along);
        back.transform(aside);
        back.transform(look);
        TransformComponent t =
                player.isValid()
                        ? es.getComponent(player, TransformComponent.getComponentType())
                        : null;
        Vector3d eyes = t == null ? place(p, at) : new Vector3d(t.getPosition()).add(0, 1.6, 0);
        int gap = (int) GrappleCablePhysics.g("sliceGap"),
                rise = (int) GrappleCablePhysics.g("sliceRise");
        List<Cut> cuts = new ArrayList<>();
        int n = 0;
        for (Vector3i f : List.of(TitanBladeGeometry.across(face, along, look), face)) {
            Vector3d flat = new Vector3d(look).cross(along).cross(f.x, f.y, f.z);
            if (flat.dot(along) < 0) flat.negate();
            if (!way.moves() || flat.length() < 0.3)
                flat.set(along).setComponent(f.x != 0 ? 0 : f.y != 0 ? 1 : 2, 0);
            if (flat.length() < 0.3)
                flat.set(look).setComponent(f.x != 0 ? 0 : f.y != 0 ? 1 : 2, 0);
            TitanBladeGeometry.Lay l =
                    new TitanBladeGeometry.Lay(f, flat, way.moves() ? 0.06 : 0.2);
            int beside = l.side(aside),
                    all =
                            n =
                                    l.steps(
                                            TitanHealthConfig.slices(weapon)
                                                    * TitanBladeGeometry.longer(
                                                            fast,
                                                            GrappleCablePhysics.g("sliceLonger"),
                                                            GrappleCablePhysics.g("sliceLongAt")));
            double reach = TitanBladeGeometry.reach(eyes.distance(place(p, at)), n * l.per, deep);
            java.util.function.IntUnaryOperator arc = i -> TitanBladeGeometry.arc(i, all, deep);
            run(
                    cuts,
                    p,
                    l,
                    at,
                    beside,
                    -1,
                    -1,
                    (n - 1) / 2,
                    arc,
                    gap,
                    rise,
                    eyes,
                    reach,
                    way.moves());
            java.util.Collections.reverse(cuts);
            run(
                    cuts,
                    p,
                    l,
                    at,
                    beside,
                    0,
                    1,
                    n - (n - 1) / 2,
                    arc,
                    gap,
                    rise,
                    eyes,
                    reach,
                    way.moves());
            if (!cuts.isEmpty()) break;
        }
        if (cuts.isEmpty()) return;
        Slice s = new Slice();
        s.w = w;
        s.player = player;
        s.itemId = itemId;
        s.name = root(p).name;
        s.hp = hp;
        s.fast = fast;
        s.more = more;
        s.want = n;
        s.cuts = cuts;
        s.how =
                way.moves()
                        ? String.format(
                                "at %.0f degrees (sector %d, %.1f blocks/s across the view)",
                                way.angle(), way.sector(), way.speed())
                        : "flat across the view";
        s.ticks =
                Math.max(
                        1,
                        (int)
                                Math.round(
                                        30
                                                * (GrappleCablePhysics.g("sliceTo")
                                                        - GrappleCablePhysics.g("sliceFrom"))));
        int all = 0;
        for (Cut c : cuts) all += c.cells.size();
        TitanCombatController.felt(p, at.x, at.y, at.z, player, hp * all);
        SleepingTitanManager.crack(es, place(p, at));
        bites(
                es,
                player,
                p,
                at,
                blockName(p.blockAt(at.x, at.y, at.z)),
                "Battleaxe_Downstrike",
                GrappleCablePhysics.g("sliceKick"),
                fast,
                more,
                true);
        s.worst = System.nanoTime() - from;
        slices.add(s);
    }

    private static void run(
            List<Cut> out,
            TitanPart p,
            TitanBladeGeometry.Lay l,
            Vector3i at,
            int beside,
            int first,
            int way,
            int count,
            java.util.function.IntUnaryOperator arc,
            int gap,
            int rise,
            Vector3d eyes,
            double reach,
            boolean exact) {
        TitanBladeGeometry.Sweep s =
                new TitanBladeGeometry.Sweep(
                        l, at, beside, first, way, gap, rise, kinds(p, first == 0 ? at : null));
        TitanPart on = p;
        for (int i = 0; i < count; i++) {
            if (s.finds() < 0) {
                Vector3d next = place(on, s.at()),
                        to =
                                on.rot.transform(
                                        new Vector3d()
                                                .setComponent(s.l.a, s.l.sign * s.way)
                                                .setComponent(s.l.b, s.l.slope * s.way)
                                                .normalize());
                Vector3d up = on.rot.transform(new Vector3d(s.l.face.x, s.l.face.y, s.l.face.z)),
                        side = on.rot.transform(new Vector3d().setComponent(s.l.b, s.beside));
                int near = Integer.MAX_VALUE;
                TitanPart over = null;
                TitanBladeGeometry.Sweep goes = null;
                for (TitanPart q : parts) {
                    if (q == on
                            || q.grid == null
                            || q.lid != null
                            || root(q) != root(p)
                            || q.state != State.ATTACHED && q.state != State.HOVER) continue;
                    Quaterniond back = new Quaterniond(q.rot).conjugate();
                    Vector3d c = back.transform(new Vector3d(next).sub(q.pos)).add(q.pivot),
                            u = back.transform(new Vector3d(up));
                    int axis =
                            Math.abs(u.x) > Math.abs(u.y)
                                    ? Math.abs(u.x) > Math.abs(u.z) ? 0 : 2
                                    : Math.abs(u.y) > Math.abs(u.z) ? 1 : 2;
                    TitanBladeGeometry.Lay m =
                            new TitanBladeGeometry.Lay(
                                    new Vector3i().setComponent(axis, u.get(axis) < 0 ? -1 : 1),
                                    back.transform(new Vector3d(to)),
                                    exact ? 0.06 : 0.2);
                    TitanBladeGeometry.Sweep x =
                            new TitanBladeGeometry.Sweep(
                                    m,
                                    new Vector3i(
                                            (int) Math.floor(c.x),
                                            (int) Math.floor(c.y),
                                            (int) Math.floor(c.z)),
                                    m.side(back.transform(new Vector3d(side))),
                                    0,
                                    1,
                                    gap,
                                    rise,
                                    kinds(q, null));
                    int d = x.finds();
                    if (d >= 0 && d < near) {
                        near = d;
                        over = q;
                        goes = x;
                    }
                }
                if (over != null) {
                    on = over;
                    s = goes;
                }
            }
            TitanPart q = on;
            List<Vector3i> cells =
                    s.step(
                            arc.applyAsInt(first + way * i),
                            c -> eyes.distance(place(q, c)) <= reach);
            if (!cells.isEmpty()) out.add(new Cut(q, cells));
        }
    }

    static void sliced(World w) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        long from = System.nanoTime(), most = (long) (GrappleCablePhysics.g("sliceBudget") * 1e6);
        for (int i = slices.size() - 1; i >= 0; i--) {
            Slice s = slices.get(i);
            if (s.w != w) continue;
            long mine = System.nanoTime();
            int to =
                    Math.min(
                            s.cuts.size(),
                            (int) Math.ceil(s.cuts.size() * ++s.tick / (double) s.ticks));
            java.util.Set<TitanPart> touched = new java.util.HashSet<>();
            slicing = true;
            try {
                while (s.done < to) {
                    if (System.nanoTime() - from > most) {
                        s.over++;
                        break;
                    }
                    Cut c = s.cuts.get(s.done);
                    boolean loud = s.done % 2 == 0;
                    s.done++;
                    if (c.p.grid == null || c.p.state == State.SETTLED) continue;
                    String of = null;
                    Vector3i top = c.cells.get(0);
                    for (Vector3i v : c.cells) {
                        int id = c.p.blockAt(v.x, v.y, v.z);
                        if (id == 0) continue;
                        if (c.p.isHeart(v.x, v.y, v.z)) {
                            if (!s.heart) {
                                s.heart = true;
                                hurtHeart(es, c.p, s.hp, s.player, s.itemId);
                            }
                            continue;
                        }
                        if (of == null) of = blockName(id);
                        int r = strike(w, es, s.player, c.p, v, s.hp, s.itemId, true);
                        if (r == 2) s.broken++;
                        else if (r == 1) s.hurt++;
                        else s.ore++;
                        s.on.merge(c.p, 1, Integer::sum);
                        touched.add(c.p);
                    }
                    if (loud && of != null)
                        SleepingTitanManager.chips(
                                es,
                                "slice",
                                place(c.p, top),
                                1,
                                of,
                                s.done * 4 / Math.max(1, s.cuts.size()) == 1 && s.puffs == 0
                                        ? s.puffs++
                                        : s.done * 4 / Math.max(1, s.cuts.size()) == 3
                                                        && s.puffs <= 1
                                                ? s.puffs++
                                                : 9);
                }
            } catch (RuntimeException e) {
                log("SLICE stopped: " + e);
                s.done = s.cuts.size();
            } finally {
                slicing = false;
            }
            for (TitanPart p : touched) keepTicking(p, "slice");
            long took = System.nanoTime() - mine;
            s.worst = Math.max(s.worst, took);
            s.sum += took;
            if (s.done < s.cuts.size()) continue;
            slices.remove(i);
            StringBuilder b = new StringBuilder();
            s.on.forEach((p, n) ->
                    b.append(b.isEmpty() ? "" : ", ")
                            .append(n)
                            .append(" in ")
                            .append(p.name)
                            .append(p.neck.isEmpty() ? "" : " (" + neckLeft(p) + " neck left)"));
            log(
                    String.format(
                            "SLICE %s %s: %d of %d steps long, %.0f HP on each block, at %.1f"
                                    + " blocks/s x%.2f: %d blocks broken, %d damaged, %d ore left"
                                    + " alone%s; %s | %d ticks, worst %.2f ms, all %.2f ms%s",
                            s.itemId,
                            s.how,
                            s.cuts.size(),
                            s.want,
                            s.hp,
                            Double.isNaN(s.fast) ? 0 : s.fast,
                            s.more,
                            s.broken,
                            s.hurt,
                            s.ore,
                            s.heart ? ", the heart once" : "",
                            b,
                            s.tick,
                            s.worst / 1e6,
                            s.sum / 1e6,
                            s.over > 0 ? ", " + s.over + " ticks cut short" : ""));
        }
    }

    private static Vector3i struckFace(
            Store<EntityStore> es, Ref<EntityStore> player, TitanPart p, Vector3i at) {
        TransformComponent t =
                player.isValid()
                        ? es.getComponent(player, TransformComponent.getComponentType())
                        : null;
        var head =
                player.isValid()
                        ? es.getComponent(
                                player,
                                com.hypixel.hytale.server.core.modules.entity.component.HeadRotation
                                        .getComponentType())
                        : null;
        Vector3d
                eye =
                        t == null
                                ? new Vector3d(p.pos).add(0, 1e3, 0)
                                : new Vector3d(t.getPosition()).add(0, 1.6, 0),
                look = head == null ? new Vector3d() : new Vector3d(head.getDirection());
        Quaterniond back = new Quaterniond(p.rot).conjugate();
        back.transform(eye.sub(p.pos)).add(p.pivot);
        back.transform(look);
        return TitanBladeGeometry.face(eye, look, at, v -> !isSolid(p.blockAt(v.x, v.y, v.z)));
    }

    public static void swing(
            Store<EntityStore> es,
            Ref<EntityStore> player,
            String part,
            int lx,
            int ly,
            int lz,
            String itemId,
            int times,
            double speed,
            boolean heavy,
            SlopeOrientation.Way way,
            Consumer<String> reply) {
        TitanPart p = findPart(part);
        Ref<ChunkStore> sec = target(p, lx, ly, lz, reply);
        if (sec == null) return;
        Store<ChunkStore> cs = sec.getStore();
        BlockSection bs = cs.getComponent(sec, BlockSection.getComponentType());
        int id = bs.get(lx, ly, lz);
        if (id == 0) {
            reply.accept("no block at " + lx + "," + ly + "," + lz + " on " + p.name);
            return;
        }
        ItemStack stack;
        try {
            stack = new ItemStack(itemId);
            if (stack.getItem() == null) throw new IllegalArgumentException();
        } catch (RuntimeException e) {
            reply.accept("unknown item " + itemId);
            return;
        }
        ItemTool tool = stack.getItem().getTool();
        String before = hpLine(p, sec, lx, ly, lz);
        Vector3i pos = new Vector3i(lx, ly, lz);
        if (miningTool(stack) == null) {
            log(
                    String.format(
                            "swing %s x%d on %s %d,%d,%d: before: %s",
                            itemId, times, p.name, lx, ly, lz, before));
            for (int i = 0; i < times; i++)
                weaponHit(
                        es.getExternalData().getWorld(), player, p, pos, stack, speed, heavy, way);
            SafeExecutor.on(
                    es.getExternalData().getWorld(),
                    () -> {
                        String now =
                                p.grid == null
                                        ? "its grid is gone"
                                        : bs.get(lx, ly, lz) == 0
                                                ? "destroyed"
                                                : hpLine(p, sec, lx, ly, lz);
                        String m =
                                String.format(
                                        "swing %s x%d on %s %d,%d,%d (weapon/hand -> Titan HP):"
                                                + " after: %s",
                                        itemId, times, p.name, lx, ly, lz, now);
                        log(m);
                        reply.accept(m);
                    });
            return;
        }
        int n = 0;
        boolean broke = false;
        swinging = true;
        try {
            for (; n < times && !broke; n++)
                broke =
                        BlockHarvestUtils.performBlockDamage(
                                player, null, pos, stack, tool, null, false, 1.0f, 0, false, sec,
                                es, cs);
        } finally {
            swinging = false;
        }
        String after = bs.get(lx, ly, lz) == 0 ? "destroyed" : hpLine(p, sec, lx, ly, lz);
        String msg =
                String.format(
                        "swing %s x%d on %s %d,%d,%d (%s): before: %s | after: %s | broke=%s",
                        itemId,
                        n,
                        p.name,
                        lx,
                        ly,
                        lz,
                        miningTool(stack) != null
                                ? "tool -> vanilla mining"
                                : "weapon/hand -> Titan HP",
                        before,
                        after,
                        broke);
        log(msg);
        reply.accept(msg);
    }

    public static final class OnAttack
            extends EntityEventSystem<
                    EntityStore,
                    com.hypixel.hytale.server.core.modules.interaction.event
                            .InteractionChainStartEvent> {
        public OnAttack() {
            super(
                    com.hypixel.hytale.server.core.modules.interaction.event
                            .InteractionChainStartEvent.class);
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
                @Nonnull
                        com.hypixel.hytale.server.core.modules.interaction.event
                                        .InteractionChainStartEvent
                                ev) {
            if (ev.isCancelled()
                    || ev.getType() != com.hypixel.hytale.protocol.InteractionType.Primary) return;
            SafeExecutor.run("OnAttack", () -> handled(index, chunk, store, buffer, ev));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull
                        com.hypixel.hytale.server.core.modules.interaction.event
                                        .InteractionChainStartEvent
                                ev) {
            if (ev.isCancelled()
                    || ev.getType() != com.hypixel.hytale.protocol.InteractionType.Primary) return;
            com.hypixel.hytale.protocol.InteractionChainData d = ev.getChain().getChainData();
            if (GrappleRigController.blades(store, chunk.getReferenceTo(index))) return;
            if (d == null || d.blockPosition == null || d.chunkGridNetworkId == 0) {
                World fw = world;
                if (fw != null && fw == store.getExternalData().getWorld())
                    ProjectileManager.flame(
                            fw,
                            store,
                            chunk.getReferenceTo(index),
                            ProjectileManager.held(store, chunk.getReferenceTo(index)));
            }
            if (d == null || d.blockPosition == null) return;
            if (d.chunkGridNetworkId == 0) {
                SleepingTitanManager.touched(
                        store,
                        d.blockPosition.x,
                        d.blockPosition.y,
                        d.blockPosition.z,
                        false,
                        chunk.getReferenceTo(index));
                return;
            }
            TitanPart hit = null;
            for (TitanPart p : parts) {
                if (p.grid == null || p.state == State.SETTLED) continue;
                try {
                    if (p.grid.getNetworkId() == d.chunkGridNetworkId) {
                        hit = p;
                        break;
                    }
                } catch (RuntimeException e) {
                }
            }
            if (hit == null) return;
            Ref<EntityStore> player = chunk.getReferenceTo(index);
            com.hypixel.hytale.server.core.entity.entities.Player pl =
                    store.getComponent(
                            player,
                            com.hypixel.hytale.server.core.entity.entities.Player
                                    .getComponentType());
            ItemStack held = null;
            if (pl != null && pl.getInventory() != null) {
                var inv = pl.getInventory();
                held = inv.getHotbar().getItemStack((short) inv.getActiveHotbarSlot());
                if (held != null && ItemStack.isEmpty(held)) held = null;
            }
            if (miningTool(held) != null) return;
            World w = world;
            if (w != null)
                weaponHit(
                        w,
                        player,
                        hit,
                        new Vector3i(d.blockPosition.x, d.blockPosition.y, d.blockPosition.z),
                        held);
        }
    }

    public static final class OnBreak extends EntityEventSystem<EntityStore, BreakBlockEvent> {
        public OnBreak() {
            super(BreakBlockEvent.class);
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
                @Nonnull BreakBlockEvent ev) {
            SafeExecutor.run("OnBreak", () -> handled(index, chunk, store, buffer, ev));
        }

        private void handled(
                int index,
                @Nonnull ArchetypeChunk<EntityStore> chunk,
                @Nonnull Store<EntityStore> store,
                @Nonnull CommandBuffer<EntityStore> buffer,
                @Nonnull BreakBlockEvent ev) {
            TitanPart p = findPartByGrid(ev.getChunkGrid());
            if (p == null && !ev.isCancelled())
                SleepingTitanManager.touched(
                        store,
                        ev.getTargetBlock().x,
                        ev.getTargetBlock().y,
                        ev.getTargetBlock().z,
                        true,
                        chunk.getReferenceTo(index));
            if (p == null && !ev.isCancelled())
                TitanCombatController.noise(
                        store.getExternalData().getWorld(),
                        chunk.getReferenceTo(index),
                        new Vector3d(
                                ev.getTargetBlock().x + 0.5,
                                ev.getTargetBlock().y + 0.5,
                                ev.getTargetBlock().z + 0.5));
            if (p == null) return;
            if (p.lid != null) {
                ev.setCancelled(true);
                SleepingTitanManager.touched(store, p.lid, true, chunk.getReferenceTo(index));
                return;
            }
            Vector3i t = ev.getTargetBlock();
            String tool = miningTool(ev.getItemInHand());
            if (p.isHeart(t.x, t.y, t.z)) {
                ev.setCancelled(true);
                return;
            }
            if (!ev.isCancelled() && !slicing) {
                markHit(p, store);
                TitanCombatController.felt(p, t.x, t.y, t.z, chunk.getReferenceTo(index));
            }
            if (!ev.isCancelled()) {
                p.striker = chunk.getReferenceTo(index);
                broke(p, t.x, t.y, t.z);
            }
            boolean isNeck = false;
            if (!slicing)
                for (Vector3i c : p.neck) if (c.x == t.x && c.y == t.y && c.z == t.z) isNeck = true;
            if (!slicing)
                log(
                        "break "
                                + p.name
                                + " "
                                + t.x
                                + ","
                                + t.y
                                + ","
                                + t.z
                                + " "
                                + (ev.getBlockType() == null ? "?" : ev.getBlockType().getId())
                                + (isNeck
                                        ? " (NECK, " + Math.max(0, neckLeft(p) - 1) + " left)"
                                        : "")
                                + " cancelled="
                                + ev.isCancelled());
            World w = world;
            if (w != null && !slicing) SafeExecutor.on(w, () -> keepTicking(p, "break"));
            BlockType bt = ev.getBlockType();
            if (w != null
                    && bt != null
                    && !ev.isCancelled()
                    && (tool != null && OreDistribution.is(p.blockAt(t.x, t.y, t.z))
                            || bt.getId().startsWith("Rock_Crystal_")
                            || TitanHomeStore.carries(root(p)))) {
                var by =
                        store.getComponent(
                                chunk.getReferenceTo(index),
                                com.hypixel.hytale.server.core.entity.entities.Player
                                        .getComponentType());
                TransformComponent at =
                        store.getComponent(
                                chunk.getReferenceTo(index), TransformComponent.getComponentType());
                boolean free =
                        by != null
                                && by.getGameMode() == com.hypixel.hytale.protocol.GameMode.Creative
                                && !swinging;
                Vector3d from = at == null ? null : new Vector3d(at.getPosition());
                int x = t.x, y = t.y, z = t.z;
                Ref<EntityStore> who = chunk.getReferenceTo(index);
                SafeExecutor.on(w, () -> dropOre(store, p, x, y, z, bt, from, free, who));
            }
        }
    }

    private TitanPartDamageHandler() {}
}
