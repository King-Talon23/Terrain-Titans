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
import com.kingtalon23.titans.body.RexWalker;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class RexLand implements RexWalker.Land {
    private static final String BONE = "Deco_Bone_Full";
    private static final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private static final Set<String> missing = ConcurrentHashMap.newKeySet();
    private final World w;
    private final TitanPart root;
    private final RexWalker k;

    public RexLand(World w, TitanPart root, RexWalker k) {
        this.w = w;
        this.root = root;
        this.k = k;
    }

    private Store<EntityStore> es() {
        return w.getEntityStore().getStore();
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
                                (float) KinematicRig.clamp(1 / Math.sqrt(k.scale), 0.7, 1.1),
                                es());
                    else if (missing.add("sound " + event))
                        TitanEngine.log("REX: no sound " + event);
                });
    }

    @Override
    public void shed(Vector3d at, double r) {
        Vector3d a = new Vector3d(at);
        SafeExecutor.on(
                w,
                () -> {
                    int bone = Math.max(0, TitanSpawner.blockId(BONE, ids, missing));
                    if (bone <= 0) return;
                    int fell = 0;
                    for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
                        if (p.grid == null || TitanEngine.root(p) != root) continue;
                        Vector3d l =
                                new Quaterniond(p.rot)
                                        .conjugate()
                                        .transform(new Vector3d(a).sub(p.pos))
                                        .add(p.pivot);
                        int R = (int) Math.ceil(r);
                        for (int x = -R; x <= R; x++)
                            for (int y = -R; y <= R; y++)
                                for (int z = -R; z <= R; z++) {
                                    if (x * x + y * y + z * z > r * r) continue;
                                    int gx = (int) Math.floor(l.x) + x,
                                            gy = (int) Math.floor(l.y) + y,
                                            gz = (int) Math.floor(l.z) + z;
                                    int now = p.blockAt(gx, gy, gz);
                                    if (now <= 0 || p.isHeart(gx, gy, gz)) continue;
                                    String name = TitanEngine.blockName(now);
                                    if (name == null
                                            || !(name.startsWith("Soil_")
                                                    || name.equals("Wood_Dry_Roots"))
                                            || TitanEngine.rng.nextDouble() > 0.6) continue;
                                    Ref<ChunkStore> sec = p.sectionAt(gx, gy, gz);
                                    if (sec == null
                                            || !BlockOperations.setBlock(
                                                    p.grid,
                                                    sec,
                                                    gx,
                                                    gy,
                                                    gz,
                                                    bone,
                                                    BlockType.getAssetMap().getAsset(bone),
                                                    0,
                                                    0,
                                                    4)) continue;
                                    if (++fell % 6 == 0)
                                        SleepingTitanManager.dust(
                                                es(),
                                                "trickle",
                                                p.rot.transform(
                                                                new Vector3d(
                                                                                gx + 0.5, gy + 0.5,
                                                                                gz + 0.5)
                                                                        .sub(p.pivot))
                                                        .add(p.pos),
                                                0.6);
                                }
                    }
                    if (fell > 0)
                        TitanEngine.log(
                                "REX "
                                        + root.name
                                        + ": "
                                        + fell
                                        + " blocks of dirt fall off its bones");
                });
    }
}
