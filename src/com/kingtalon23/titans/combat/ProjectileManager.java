package com.kingtalon23.titans.combat;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.projectile.event.ProjectileLaunchEvent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.RedwoodWalker;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPartDamageHandler;
import com.kingtalon23.titans.gear.GrappleCablePhysics;
import com.kingtalon23.titans.gear.GrappleRigController;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class ProjectileManager {
    private static final class Shot {
        final Ref<EntityStore> ref, by;
        final String with;
        final long born;
        @Nullable Vector3d last;

        Shot(Ref<EntityStore> ref, Ref<EntityStore> by, String with, long born) {
            this.ref = ref;
            this.by = by;
            this.with = with;
            this.born = born;
        }
    }

    private static final List<Shot> flying = new ArrayList<>();
    private static final int MOST = 64, LIFE = 400;

    private static List<TitanPart> minding(World w) {
        List<TitanPart> l = new ArrayList<>();
        for (TitanPart p : GrappleRigController.grids(w)) {
            TitanPart top = TitanEngine.root(p);
            if (top.walker != null && top.walker.feelsFire()) l.add(p);
        }
        return l;
    }

    static boolean fire(@Nullable String s) {
        return s != null && RedwoodWalker.FIRE.matcher(s).find();
    }

    @Nullable
    public static String held(Store<EntityStore> es, Ref<EntityStore> who) {
        Player pl = es.getComponent(who, Player.getComponentType());
        if (pl == null || pl.getInventory() == null) return null;
        ItemStack st =
                pl.getInventory()
                        .getHotbar()
                        .getItemStack((short) pl.getInventory().getActiveHotbarSlot());
        return st == null || ItemStack.isEmpty(st) ? null : st.getItemId();
    }

    public static final class OnLaunch
            extends EntityEventSystem<EntityStore, ProjectileLaunchEvent> {
        public OnLaunch() {
            super(ProjectileLaunchEvent.class);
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
                @Nonnull ProjectileLaunchEvent ev) {
            if (TitanEngine.parts.isEmpty()) return;
            SafeExecutor.run(
                    "Shots.launch",
                    () -> {
                        World w = store.getExternalData().getWorld();
                        if (TitanEngine.world != w || minding(w).isEmpty()) return;
                        Ref<EntityStore> by = chunk.getReferenceTo(index),
                                shot = ev.getProjectileRef();
                        if (shot == null || !shot.isValid()) return;
                        String item = held(store, by), model = null;
                        ModelComponent m =
                                store.getComponent(shot, ModelComponent.getComponentType());
                        if (m != null && m.getModel() != null)
                            model = m.getModel().getModelAssetId();
                        String with = fire(item) ? item : fire(model) ? model : null;
                        if (with == null) return;
                        Long swung = TitanPartDamageHandler.swings.get(by);
                        if (swung != null
                                && TitanEngine.ticks - swung <= TitanPartDamageHandler.SWING_TICKS)
                            return;
                        if (flying.size() >= MOST) flying.remove(0);
                        flying.add(new Shot(shot, by, with, TitanEngine.ticks));
                    });
        }
    }

    public static void tick(World w) {
        if (flying.isEmpty()) return;
        if (TitanEngine.world != w) {
            flying.clear();
            return;
        }
        List<TitanPart> near = minding(w);
        if (near.isEmpty()) {
            flying.clear();
            return;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        int[] hit = new int[3];
        for (Iterator<Shot> it = flying.iterator(); it.hasNext(); ) {
            Shot s = it.next();
            if (TitanEngine.ticks - s.born > LIFE) {
                it.remove();
                continue;
            }
            Vector3d now = null;
            if (s.ref.isValid()) {
                TransformComponent t =
                        es.getComponent(s.ref, TransformComponent.getComponentType());
                if (t != null) now = new Vector3d(t.getPosition());
            }
            if (now == null) {
                if (s.last != null) burst(w, near, s, s.last);
                it.remove();
                continue;
            }
            if (s.last != null) {
                Vector3d d = new Vector3d(now).sub(s.last);
                double far = d.length();
                if (far > 1e-6) {
                    d.div(far);
                    for (TitanPart p : near) {
                        if (GrappleCablePhysics.ray(
                                        GrappleRigController.local(p, s.last),
                                        GrappleRigController.turned(p, d),
                                        far + 0.5,
                                        (x, y, z) -> TitanEngine.isSolid(p.blockAt(x, y, z)),
                                        hit)
                                >= 0) {
                            land(
                                    w,
                                    p,
                                    new Vector3i(hit[0], hit[1], hit[2]),
                                    s.by,
                                    s.with,
                                    "flies into");
                            it.remove();
                            now = null;
                            break;
                        }
                    }
                    if (now == null) continue;
                }
            }
            s.last = now;
        }
    }

    private static void burst(World w, List<TitanPart> near, Shot s, Vector3d at) {
        double blast = RedwoodWalker.n("blast", 2.5), best = blast * blast;
        TitanPart on = null;
        Vector3i cell = null;
        for (TitanPart p : near) {
            Vector3d l = GrappleRigController.local(p, at);
            int r = (int) Math.ceil(blast),
                    cx = (int) Math.floor(l.x),
                    cy = (int) Math.floor(l.y),
                    cz = (int) Math.floor(l.z);
            for (int x = cx - r; x <= cx + r; x++)
                for (int y = cy - r; y <= cy + r; y++)
                    for (int z = cz - r; z <= cz + r; z++) {
                        double dx = x + 0.5 - l.x,
                                dy = y + 0.5 - l.y,
                                dz = z + 0.5 - l.z,
                                q = dx * dx + dy * dy + dz * dz;
                        if (q < best && TitanEngine.isSolid(p.blockAt(x, y, z))) {
                            best = q;
                            on = p;
                            cell = new Vector3i(x, y, z);
                        }
                    }
        }
        if (on != null) land(w, on, cell, s.by, s.with, "bursts by");
    }

    private static void land(
            World w, TitanPart p, Vector3i cell, Ref<EntityStore> by, String with, String how) {
        TitanEngine.log(
                String.format(
                        "FIRE %s %s %s at %d,%d,%d", with, how, p.name, cell.x, cell.y, cell.z));
        TitanPartDamageHandler.fireHit(w, by, p, cell, with);
    }

    public static void flame(
            World w, Store<EntityStore> es, Ref<EntityStore> by, @Nullable String item) {
        if (item == null || !RedwoodWalker.FLAME.matcher(item).find()) return;
        List<TitanPart> near = minding(w);
        if (near.isEmpty()) return;
        TransformComponent t = es.getComponent(by, TransformComponent.getComponentType());
        if (t == null) return;
        Vector3d eye = new Vector3d(t.getPosition()).add(0, ModelComponent.getEyeHeight(by, es), 0),
                look = GrappleRigController.look(es, by);
        double reach = RedwoodWalker.n("flameReach", 7), best = reach;
        int[] hit = new int[3];
        double wall =
                GrappleCablePhysics.ray(
                        eye,
                        look,
                        reach,
                        (x, y, z) -> TitanEngine.isSolid(TitanEngine.worldBlock(w, x, y, z)),
                        hit);
        if (wall >= 0) best = wall;
        TitanPart on = null;
        Vector3i cell = null;
        for (TitanPart p : near) {
            double d =
                    GrappleCablePhysics.ray(
                            GrappleRigController.local(p, eye),
                            GrappleRigController.turned(p, look),
                            best,
                            (x, y, z) -> TitanEngine.isSolid(p.blockAt(x, y, z)),
                            hit);
            if (d >= 0 && d < best) {
                best = d;
                on = p;
                cell = new Vector3i(hit[0], hit[1], hit[2]);
            }
        }
        if (on != null) land(w, on, cell, by, item, "burns");
    }

    public static void clear() {
        flying.clear();
    }

    private ProjectileManager() {}
}
