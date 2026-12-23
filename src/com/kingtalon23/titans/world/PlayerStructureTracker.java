package com.kingtalon23.titans.world;

import com.hypixel.hytale.builtin.adventure.farming.FarmingSystems;
import com.hypixel.hytale.builtin.adventure.farming.states.CoopBlock;
import com.hypixel.hytale.builtin.adventure.farming.states.FarmingBlock;
import com.hypixel.hytale.builtin.adventure.farming.states.TilledSoilBlock;
import com.hypixel.hytale.builtin.crafting.component.BenchBlock;
import com.hypixel.hytale.builtin.crafting.component.ProcessingBenchBlock;
import com.hypixel.hytale.builtin.crafting.system.BenchSystems;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.HierarchyScope;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.farming.FarmingData;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.farming.FarmingStageData;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.windows.WindowManager;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.block.BlockModule.BlockStateInfo;
import com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock;
import com.hypixel.hytale.server.core.modules.block.system.ItemContainerSystems;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGrid;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.wake.BurrowController;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class PlayerStructureTracker {
    public static volatile boolean grows;

    @Nullable
    private static TitanPart part(CommandBuffer<ChunkStore> cb, Ref<ChunkStore> section) {
        ChunkGrid g = section.isValid() ? ChunkGrid.getParentChunkGrid(cb, section) : null;
        TitanPart p = g == null ? null : TitanEngine.findPartByGrid(g);
        return p == null || p.entity == null || !p.entity.isValid() ? null : p;
    }

    private static Vector3d world(TitanPart p, CommandBuffer<ChunkStore> cb, BlockStateInfo info) {
        ChunkSection s = cb.getComponent(info.getSectionRef(), ChunkSection.getComponentType());
        int i = info.getIndex(),
                x = ChunkUtil.xFromIndex(i),
                y = ChunkUtil.yFromIndex(i),
                z = ChunkUtil.zFromIndex(i);
        if (s != null) {
            x = ChunkUtil.worldCoordFromLocalCoord(s.getX(), x);
            y = ChunkUtil.worldCoordFromLocalCoord(s.getY(), y);
            z = ChunkUtil.worldCoordFromLocalCoord(s.getZ(), z);
        }
        return p.rot.transform(new Vector3d(x + 0.5, y + 0.5, z + 0.5).sub(p.pivot)).add(p.pos);
    }

    static void gives(World w, TitanPart p, List<ItemStack> items, Vector3d at, String what) {
        if (items.isEmpty()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        Ref<EntityStore> who = p.striker;
        TransformComponent t =
                who != null && who.isValid() && who.getStore() == es
                        ? es.getComponent(who, TransformComponent.getComponentType())
                        : null;
        boolean near =
                t != null
                        && es.getComponent(who, Player.getComponentType()) != null
                        && t.getPosition().distance(at)
                                < BurrowController.rule("living", "gives", 16);
        List<ItemStack> left = new ArrayList<>();
        int n = 0;
        for (ItemStack i : items) {
            if (i == null || i.isEmpty()) continue;
            n += i.getQuantity();
            ItemStack rest = i;
            if (near)
                try {
                    rest = Player.giveItem(i, who, es).getRemainder();
                } catch (RuntimeException e) {
                    TitanEngine.log("KEPT: could not give " + i + ": " + e);
                }
            if (rest != null && !rest.isEmpty()) left.add(rest);
        }
        Vector3d drop = near ? new Vector3d(t.getPosition()).add(0, 1, 0) : at;
        if (!left.isEmpty())
            for (Holder<EntityStore> h :
                    ItemComponent.generateItemDrops(es, left, drop, Rotation3f.IDENTITY))
                if (h != null) es.addEntity(h, AddReason.SPAWN);
        TitanEngine.log(
                String.format(
                        "KEPT %s: %s broke, %d things in it %s%s",
                        p.name,
                        what,
                        n,
                        near
                                ? "went to whoever broke it"
                                : "fell out at " + TitanEngine.formatVector(at),
                        left.isEmpty() || !near
                                ? ""
                                : ", "
                                        + left.size()
                                        + " stacks did not fit and lie at their feet"));
    }

    public static final class Chests extends ItemContainerSystems.OnAddedOrRemoved {
        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull AddReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            SafeExecutor.run(
                    "Kept.Chests",
                    () -> {
                        BlockStateInfo info =
                                cb.getComponent(ref, BlockStateInfo.getComponentType());
                        if (info != null && part(cb, info.getSectionRef()) != null)
                            super.onEntityAdded(ref, why, store, cb);
                    });
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull RemoveReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (why == RemoveReason.UNLOAD) return;
            SafeExecutor.run(
                    "Kept.Chests",
                    () -> {
                        BlockStateInfo info =
                                cb.getComponent(ref, BlockStateInfo.getComponentType());
                        ItemContainerBlock box =
                                cb.getComponent(ref, ItemContainerBlock.getComponentType());
                        TitanPart p =
                                info == null || box == null ? null : part(cb, info.getSectionRef());
                        if (p == null) return;
                        WindowManager.closeAndRemoveAll(box.getWindows());
                        List<ItemStack> items = box.getItemContainer().dropAllItemStacks();
                        Vector3d at = world(p, cb, info);
                        World w = store.getExternalData().getWorld();
                        SafeExecutor.on(w, () -> gives(w, p, items, at, "a chest"));
                    });
        }
    }

    public static final class Benches extends BenchSystems.ProcessingBenchLifecycle {
        public Benches() {
            super(ProcessingBenchBlock.getComponentType(), BenchBlock.getComponentType());
        }

        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull AddReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (grows)
                SafeExecutor.run("Kept.Benches", () -> super.onEntityAdded(ref, why, store, cb));
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull RemoveReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (why == RemoveReason.UNLOAD) return;
            SafeExecutor.run(
                    "Kept.Benches",
                    () -> {
                        ProcessingBenchBlock b =
                                cb.getComponent(ref, ProcessingBenchBlock.getComponentType());
                        BlockStateInfo info =
                                cb.getComponent(ref, BlockStateInfo.getComponentType());
                        TitanPart p =
                                b == null || info == null ? null : part(cb, info.getSectionRef());
                        if (p == null || b.getItemContainer() == null) return;
                        List<ItemStack> items = b.getItemContainer().dropAllItemStacks();
                        b.dropFuelItems(items);
                        Vector3d at = world(p, cb, info);
                        World w = store.getExternalData().getWorld();
                        SafeExecutor.on(w, () -> gives(w, p, items, at, "a furnace"));
                    });
        }
    }

    public static final class Burns extends BenchSystems.ProcessingBenchTick {
        public Burns() {
            super(ProcessingBenchBlock.getComponentType(), BenchBlock.getComponentType());
        }

        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void tick(
                float dt,
                int i,
                @Nonnull ArchetypeChunk<ChunkStore> chunk,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (grows) SafeExecutor.run("Kept.Burns", () -> super.tick(dt, i, chunk, store, cb));
        }
    }

    private static final Map<Integer, Boolean> safe =
            new java.util.concurrent.ConcurrentHashMap<>();

    static boolean safe(int id) {
        return safe.computeIfAbsent(
                id,
                i -> {
                    BlockType t = BlockType.getAssetMap().getAsset(i);
                    FarmingData f = t == null ? null : t.getFarming();
                    if (f == null || f.getStages() == null) return true;
                    for (FarmingStageData[] all : f.getStages().values())
                        if (all != null)
                            for (FarmingStageData s : all) {
                                String n = s == null ? "" : s.getClass().getSimpleName();
                                if (!n.equals("BlockTypeFarmingStageData")
                                        && !n.equals("BlockStateFarmingStageData")) return false;
                            }
                    return true;
                });
    }

    public static final class Planted extends FarmingSystems.OnFarmBlockAdded {
        public Planted() {
            super(BlockStateInfo.getComponentType(), FarmingBlock.getComponentType());
        }

        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull AddReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (!grows) return;
            SafeExecutor.run(
                    "Kept.Planted",
                    () -> {
                        BlockStateInfo info =
                                cb.getComponent(ref, BlockStateInfo.getComponentType());
                        BlockSection b =
                                info == null || !info.getSectionRef().isValid()
                                        ? null
                                        : cb.getComponent(
                                                info.getSectionRef(),
                                                BlockSection.getComponentType());
                        if (b == null || part(cb, info.getSectionRef()) == null) return;
                        int i = info.getIndex();
                        if (safe(
                                b.get(
                                        ChunkUtil.xFromIndex(i),
                                        ChunkUtil.yFromIndex(i),
                                        ChunkUtil.zFromIndex(i))))
                            super.onEntityAdded(ref, why, store, cb);
                    });
        }
    }

    public static final class Tilled extends FarmingSystems.OnSoilAdded {
        public Tilled() {
            super(BlockStateInfo.getComponentType(), TilledSoilBlock.getComponentType());
        }

        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void onEntityAdded(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull AddReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (grows)
                SafeExecutor.run("Kept.Tilled", () -> super.onEntityAdded(ref, why, store, cb));
        }

        @Override
        public void onEntityRemove(
                @Nonnull Ref<ChunkStore> ref,
                @Nonnull RemoveReason why,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {}
    }

    public static final class Grows extends FarmingSystems.Ticking {
        public Grows() {
            super(
                    BlockSection.getComponentType(),
                    ChunkSection.getComponentType(),
                    FarmingBlock.getComponentType(),
                    TilledSoilBlock.getComponentType(),
                    CoopBlock.getComponentType());
        }

        @Nonnull
        @Override
        public HierarchyScope getHierarchyScope() {
            return HierarchyScope.CHILD_ONLY;
        }

        @Override
        public void tick(
                float dt,
                int i,
                @Nonnull ArchetypeChunk<ChunkStore> chunk,
                @Nonnull Store<ChunkStore> store,
                @Nonnull CommandBuffer<ChunkStore> cb) {
            if (grows) SafeExecutor.run("Kept.Grows", () -> super.tick(dt, i, chunk, store, cb));
        }
    }

    private static final Map<World, String> marked = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<World> known =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void marks(World w, @Nullable String root, Consumer<String> reply) {
        if (root == null) {
            marked.remove(w);
            reply.accept("no Titan is marked on the map any more");
            return;
        }
        marked.put(w, root);
        if (known.add(w))
            w.getWorldMapManager()
                    .addMarkerProvider(
                            "titans_home",
                            (world, player, out) -> {
                                String name = marked.get(world);
                                TitanPart p = name == null ? null : TitanEngine.findPart(name);
                                if (p == null || p.grid == null) return;
                                out.addIgnoreViewDistance(
                                        new MapMarkerBuilder(
                                                        "titans_" + name,
                                                        "Home.png",
                                                        new Transform(new Vector3d(p.pos)))
                                                .withCustomName(name)
                                                .withCompassImage("Home.png")
                                                .build());
                            });
        reply.accept(
                root + " is marked on the map and on the compass; the mark goes where it goes");
    }

    private PlayerStructureTracker() {}
}
