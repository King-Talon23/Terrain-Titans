package com.kingtalon23.titans.world;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.LynxBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.shape.LynxShape;
import com.kingtalon23.titans.wake.LynxFrost;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class LynxLand implements LynxBody.Land {
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();
    private final World w;
    private final TitanPart root;
    private final LynxBody k;
    private final LynxFrost frost;
    private final List<int[]> dark = new ArrayList<>();
    @javax.annotation.Nullable private TitanPart head;
    private int eye = -1;

    public LynxLand(World w, TitanPart root, LynxBody k) {
        this.w = w;
        this.root = root;
        this.k = k;
        frost = new LynxFrost(w, root, k.ls.seed, k.scale);
    }

    private Store<EntityStore> es() {
        return w.getEntityStore().getStore();
    }

    private static int id(String n) {
        return n.isEmpty() ? 0 : Math.max(0, TitanSpawner.blockId(n, ids, missing));
    }

    @Override
    public void effect(String kind, Vector3d at, double power) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(
                w,
                () ->
                        SleepingTitanManager.effect(
                                es(), kind, a, power, k.scale, root.name, root.className, 1, root));
    }

    @Override
    public void dust(String kind, Vector3d at, double size) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(w, () -> SleepingTitanManager.dust(es(), kind, a, size));
    }

    @Override
    public void burst(Vector3d at, double size) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(w, () -> SleepingTitanManager.sea(w, "snowburst", a, size, a.y));
    }

    @Override
    public void sound(String event, Vector3d at) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(
                w,
                () -> {
                    int i = SoundEvent.getAssetMap().getIndexOrDefault(event, -1);
                    if (i >= 0)
                        SoundUtil.playSoundEvent3d(
                                i,
                                SoundCategory.SFX,
                                a.x,
                                a.y,
                                a.z,
                                1f,
                                (float) KinematicRig.clamp(1 / Math.sqrt(k.scale), 0.55, 1.0),
                                es());
                    else if (missing.add("sound " + event))
                        TitanEngine.log("LYNX: no sound " + event);
                });
    }

    @Override
    public void drift(boolean on) {
        if (!on) {
            frost.unpaint();
            return;
        }
        Vector3d wind = new Vector3d(Math.cos(k.heading), 0, -Math.sin(k.heading)).mul(k.ls.wind);
        frost.paint(wind.x, wind.z);
    }

    @Override
    public void eyes(List<Vector3d> at, boolean lit) {
        List<Vector3d> l = new ArrayList<>();
        for (Vector3d v : at) l.add(new Vector3d(v));
        SafeExecutor.on(
                w,
                () -> {
                    if (head == null)
                        for (TitanPart p : new ArrayList<>(TitanEngine.parts))
                            if (p.grid != null
                                    && TitanEngine.root(p) == root
                                    && LynxBody.part(p.name).equals("head")) head = p;
                    TitanPart p = head;
                    if (p == null) return;
                    if (lit) {
                        if (eye <= 0) return;
                        for (int[] c : dark) set(p, c[0], c[1], c[2], eye);
                        dark.clear();
                        return;
                    }
                    int snow = id(LynxShape.SNOW);
                    if (snow <= 0) return;
                    double r = 1.8 * k.scale;
                    for (Vector3d v : l) {
                        Vector3d g =
                                new Quaterniond(p.rot)
                                        .conjugate()
                                        .transform(new Vector3d(v).sub(p.pos))
                                        .add(p.pivot);
                        int R = (int) Math.ceil(r);
                        for (int x = -R; x <= R; x++)
                            for (int y = -R; y <= R; y++)
                                for (int z = -R; z <= R; z++) {
                                    int gx = (int) Math.floor(g.x) + x,
                                            gy = (int) Math.floor(g.y) + y,
                                            gz = (int) Math.floor(g.z) + z;
                                    int now = p.blockAt(gx, gy, gz);
                                    if (now <= 0) continue;
                                    String name = TitanEngine.blockName(now);
                                    if (name == null || !name.startsWith("Rock_Crystal_")) continue;
                                    if (set(p, gx, gy, gz, snow)) {
                                        eye = now;
                                        dark.add(new int[] {gx, gy, gz});
                                    }
                                }
                    }
                });
    }

    private boolean set(TitanPart p, int gx, int gy, int gz, int id) {
        Ref<ChunkStore> sec = p.sectionAt(gx, gy, gz);
        return sec != null
                && BlockOperations.setBlock(
                        p.grid, sec, gx, gy, gz, id, BlockType.getAssetMap().getAsset(id), 0, 0, 4);
    }
}
