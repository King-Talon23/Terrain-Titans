package com.kingtalon23.titans.physics;

import com.github.stephengold.joltjni.*;
import com.github.stephengold.joltjni.enumerate.*;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.annotation.Nullable;

public final class JoltPhysicsWorld {
    private static final int LAYER_TERRAIN = 0;
    private static final int LAYER_DEBRIS = 1;
    private static final int LAYER_KINEMATIC = 2;
    private static final int LAYER_SPRAY = 3;
    private static final int NUM_OBJ_LAYERS = 4;
    private static final int BP_NON_MOVING = 0;
    private static final int BP_MOVING = 1;
    private static final int NUM_BP_LAYERS = 2;

    private static final int PATCH_SHIFT = 3;
    private static final int PATCH_SIZE = 1 << PATCH_SHIFT;
    private static final float CONVEX_RAD = 0.008f;

    private static final AtomicBoolean INIT_ATTEMPTED = new AtomicBoolean(false);
    private static volatile boolean AVAILABLE = false;
    private static volatile String INIT_ERROR = null;

    private static final Map<World, JoltPhysicsWorld> WORLDS = new WeakHashMap<>();

    public static boolean isAvailable() {
        ensureInit();
        return AVAILABLE;
    }

    public static String initError() {
        return INIT_ERROR;
    }

    static synchronized void ensureInit() {
        if (!INIT_ATTEMPTED.compareAndSet(false, true)) return;
        try {
            Path dllDir = Path.of(System.getProperty("java.io.tmpdir"), "titans-jolt-8.0.0");
            Files.createDirectories(dllDir);
            Path dllPath = dllDir.resolve("joltjni.dll");
            String resourcePath = "/windows/x86-64/com/github/stephengold/joltjni.dll";

            boolean extracted = false;
            try (InputStream in = JoltPhysicsWorld.class.getResourceAsStream(resourcePath)) {
                if (in != null) {
                    byte[] bytes = in.readAllBytes();
                    if (!Files.exists(dllPath) || Files.size(dllPath) != bytes.length) {
                        Files.write(dllPath, bytes);
                    }
                    extracted = true;
                }
            }
            if (!extracted) {
                Path fallbackJar = Path.of("libs", "jolt-jni-Windows64-8.0.0-ReleaseSp.jar");
                if (Files.exists(fallbackJar)) {
                    try (ZipFile zf = new ZipFile(fallbackJar.toFile())) {
                        ZipEntry e =
                                zf.getEntry("windows/x86-64/com/github/stephengold/joltjni.dll");
                        if (e != null) {
                            if (!Files.exists(dllPath) || Files.size(dllPath) != e.getSize()) {
                                try (InputStream zin = zf.getInputStream(e)) {
                                    Files.copy(zin, dllPath, StandardCopyOption.REPLACE_EXISTING);
                                }
                            }
                            extracted = true;
                        }
                    }
                }
            }
            if (!extracted && !Files.exists(dllPath)) {
                INIT_ERROR = "joltjni.dll not found in plugin jar or libs/";
                return;
            }
            System.load(dllPath.toAbsolutePath().toString());
            JoltPhysicsObject.startCleaner();
            Jolt.registerDefaultAllocator();
            Jolt.installDefaultAssertCallback();
            Jolt.installDefaultTraceCallback();
            Jolt.newFactory();
            Jolt.registerTypes();
            AVAILABLE = true;
            try {
                TitanEngine.log(
                        "Jolt Physics 8.0.0 native engine loaded: "
                                + Jolt.getConfigurationString());
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
            INIT_ERROR = t.getClass().getSimpleName() + ": " + t.getMessage();
            try {
                TitanEngine.log("Jolt Physics init failed: " + INIT_ERROR);
            } catch (Throwable ignored) {
            }
        }
    }

    static synchronized JoltPhysicsWorld forWorld(World w) {
        return WORLDS.computeIfAbsent(w, k -> new JoltPhysicsWorld());
    }

    static synchronized void clearAll() {
        for (JoltPhysicsWorld jw : WORLDS.values()) jw.close();
        WORLDS.clear();
    }

    public static void markDirty(@Nullable World w, int bx, int by, int bz) {
        if (w == null) return;
        JoltPhysicsWorld jw;
        synchronized (JoltPhysicsWorld.class) {
            jw = WORLDS.get(w);
        }
        if (jw != null) {
            int px = bx >> PATCH_SHIFT, pz = bz >> PATCH_SHIFT;
            jw.dirtyPatches.add(patchKey(px, pz));
        }
    }

    private static long patchKey(int px, int pz) {
        return ((long) px << 32) | (pz & 0xFFFFFFFFL);
    }

    private final PhysicsSystem ps;
    private final TempAllocatorMalloc tempAlloc;
    private final JobSystemThreadPool jobSystem;
    private final BodyInterface bi;
    private final ObjectLayerPairFilterTable objFilter;
    private final BroadPhaseLayerInterfaceTable bpMap;
    private final ObjectVsBroadPhaseLayerFilterTable objVsBp;
    private final ContactRecorder contactListener;

    private boolean originSet = false;
    private double ox = 0, oy = 0, oz = 0;
    private long tickCount = 0;

    static final class DynEntry {
        final RubbleBodySimulator.Body body;
        final RubbleBodySimulator owner;
        final int joltId;
        final ShapeRefC shapeRef;
        final Vector3d shapeComOffset;
        final boolean spray;
        final Vector3d lastPos = new Vector3d();
        final Vector3d lastVel = new Vector3d();
        final Vector3d lastAng = new Vector3d();
        volatile boolean touching;
        volatile boolean touchingTerrain;
        volatile boolean hitKinematic;
        volatile double maxCollision;
        volatile double maxLanded;
        final Vector3d hitAt = new Vector3d();
        volatile String hitOther;

        DynEntry(
                RubbleBodySimulator.Body body,
                RubbleBodySimulator owner,
                int joltId,
                ShapeRefC shapeRef,
                Vector3d shapeComOffset,
                boolean spray) {
            this.body = body;
            this.owner = owner;
            this.joltId = joltId;
            this.shapeRef = shapeRef;
            this.shapeComOffset = shapeComOffset;
            this.spray = spray;
        }
    }

    private static final class KinShapeCache {
        final int blockCount;
        final ShapeRefC shapeRef;
        final Vector3d shapeComOffset;
        final double boundingRadius;

        KinShapeCache(
                int blockCount,
                ShapeRefC shapeRef,
                Vector3d shapeComOffset,
                double boundingRadius) {
            this.blockCount = blockCount;
            this.shapeRef = shapeRef;
            this.shapeComOffset = shapeComOffset;
            this.boundingRadius = boundingRadius;
        }
    }

    private static final class KinEntry {
        final TitanPart part;
        final int joltId;
        final KinShapeCache shape;
        long lastSeenTick;

        KinEntry(TitanPart part, int joltId, KinShapeCache shape, long tick) {
            this.part = part;
            this.joltId = joltId;
            this.shape = shape;
            this.lastSeenTick = tick;
        }
    }

    private static final class TerrainPatch {
        final int px, pz;
        int minY, maxY;
        int joltId;
        @Nullable ShapeRefC shapeRef;
        long lastUsedTick;

        TerrainPatch(
                int px,
                int pz,
                int minY,
                int maxY,
                int joltId,
                @Nullable ShapeRefC shapeRef,
                long tick) {
            this.px = px;
            this.pz = pz;
            this.minY = minY;
            this.maxY = maxY;
            this.joltId = joltId;
            this.shapeRef = shapeRef;
            this.lastUsedTick = tick;
        }
    }

    private final IdentityHashMap<RubbleBodySimulator.Body, DynEntry> dynByBody =
            new IdentityHashMap<>();
    private final ConcurrentHashMap<Integer, DynEntry> dynById = new ConcurrentHashMap<>();
    private final IdentityHashMap<TitanPart, KinEntry> kinByPart = new IdentityHashMap<>();
    private final WeakHashMap<TitanPart, KinShapeCache> kinShapes = new WeakHashMap<>();
    private final Map<Long, TerrainPatch> patches = new HashMap<>();
    private final Set<Long> dirtyPatches = ConcurrentHashMap.newKeySet();

    private final class ContactRecorder extends CustomContactListener {
        @Override
        public void onContactAdded(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
            record(body1Va, body2Va, manifoldVa);
        }

        @Override
        public void onContactPersisted(
                long body1Va, long body2Va, long manifoldVa, long settingsVa) {
            record(body1Va, body2Va, manifoldVa);
        }

        private void record(long body1Va, long body2Va, long manifoldVa) {
            com.github.stephengold.joltjni.Body b1 =
                    new com.github.stephengold.joltjni.Body(body1Va);
            com.github.stephengold.joltjni.Body b2 =
                    new com.github.stephengold.joltjni.Body(body2Va);
            int id1 = b1.getId(), id2 = b2.getId();
            DynEntry e1 = dynById.get(id1);
            DynEntry e2 = dynById.get(id2);
            if (e1 == null && e2 == null) return;

            ContactManifold m = new ContactManifold(manifoldVa);
            Vec3 n = m.getWorldSpaceNormal();
            Vec3 v1 = b1.getLinearVelocity();
            Vec3 v2 = b2.getLinearVelocity();
            double relN =
                    Math.abs(
                            (v2.getX() - v1.getX()) * n.getX()
                                    + (v2.getY() - v1.getY()) * n.getY()
                                    + (v2.getZ() - v1.getZ()) * n.getZ());
            RVec3 base = m.getBaseOffset();
            double hx = base.xx() + ox, hy = base.yy() + oy, hz = base.zz() + oz;

            int l1 = b1.getObjectLayer(), l2 = b2.getObjectLayer();
            if (e1 != null) applyContact(e1, l2, e2, relN, hx, hy, hz);
            if (e2 != null) applyContact(e2, l1, e1, relN, hx, hy, hz);
        }

        private void applyContact(
                DynEntry e,
                int otherLayer,
                @Nullable DynEntry other,
                double relN,
                double hx,
                double hy,
                double hz) {
            e.touching = true;
            if (otherLayer == LAYER_TERRAIN) e.touchingTerrain = true;
            if (otherLayer == LAYER_KINEMATIC) e.hitKinematic = true;
            if (relN > e.maxCollision) {
                e.maxCollision = relN;
                synchronized (e.hitAt) {
                    e.hitAt.set(hx, hy, hz);
                }
                e.hitOther =
                        other != null
                                ? other.body.name
                                : (otherLayer == LAYER_KINEMATIC ? "titan" : "ground");
            }
            if (otherLayer == LAYER_TERRAIN && relN > e.maxLanded) {
                e.maxLanded = relN;
            }
        }
    }

    public JoltPhysicsWorld() {
        ensureInit();
        if (!AVAILABLE)
            throw new IllegalStateException(
                    "Jolt Physics native engine unavailable: " + INIT_ERROR);
        objFilter = new ObjectLayerPairFilterTable(NUM_OBJ_LAYERS);
        objFilter.enableCollision(LAYER_DEBRIS, LAYER_TERRAIN);
        objFilter.enableCollision(LAYER_DEBRIS, LAYER_DEBRIS);
        objFilter.enableCollision(LAYER_DEBRIS, LAYER_KINEMATIC);
        objFilter.enableCollision(LAYER_SPRAY, LAYER_TERRAIN);
        objFilter.enableCollision(LAYER_SPRAY, LAYER_KINEMATIC);

        bpMap = new BroadPhaseLayerInterfaceTable(NUM_OBJ_LAYERS, NUM_BP_LAYERS);
        bpMap.mapObjectToBroadPhaseLayer(LAYER_TERRAIN, BP_NON_MOVING);
        bpMap.mapObjectToBroadPhaseLayer(LAYER_DEBRIS, BP_MOVING);
        bpMap.mapObjectToBroadPhaseLayer(LAYER_KINEMATIC, BP_MOVING);
        bpMap.mapObjectToBroadPhaseLayer(LAYER_SPRAY, BP_MOVING);

        objVsBp =
                new ObjectVsBroadPhaseLayerFilterTable(
                        bpMap, NUM_BP_LAYERS, objFilter, NUM_OBJ_LAYERS);

        ps = new PhysicsSystem();
        ps.init(4096, 0, 8192, 8192, bpMap, objVsBp, objFilter);
        ps.setGravity(0f, (float) -RubbleBodySimulator.G, 0f);

        PhysicsSettings settings = ps.getPhysicsSettings();
        settings.setPenetrationSlop(0.005f);
        settings.setBaumgarte(0.35f);
        settings.setSpeculativeContactDistance(0.18f);
        settings.setLinearCastThreshold(0.25f);
        settings.setLinearCastMaxPenetration(0.05f);
        settings.setMaxPenetrationDistance(0.5f);
        settings.setNumVelocitySteps(12);
        settings.setNumPositionSteps(4);
        settings.setAllowSleeping(true);
        settings.setTimeBeforeSleep(2.2f);
        ps.setPhysicsSettings(settings);

        contactListener = new ContactRecorder();
        ps.setContactListener(contactListener);

        tempAlloc = new TempAllocatorMalloc();
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        jobSystem =
                new JobSystemThreadPool(Jolt.cMaxPhysicsJobs, Jolt.cMaxPhysicsBarriers, threads);
        bi = ps.getBodyInterface();
    }

    private static final class GreedyShape {
        final ShapeRefC shapeRef;
        final Vector3d comOffset;

        GreedyShape(ShapeRefC shapeRef, Vector3d comOffset) {
            this.shapeRef = shapeRef;
            this.comOffset = comOffset;
        }
    }

    private static GreedyShape buildGreedyCompound(
            boolean[] occ,
            int nx,
            int ny,
            int nz,
            double baseX,
            double baseY,
            double baseZ,
            double comX,
            double comY,
            double comZ) {
        return buildGreedyCompound(occ, nx, ny, nz, baseX, baseY, baseZ, comX, comY, comZ, 0.0f);
    }

    private static GreedyShape buildGreedyCompound(
            boolean[] occ,
            int nx,
            int ny,
            int nz,
            double baseX,
            double baseY,
            double baseZ,
            double comX,
            double comY,
            double comZ,
            float skinPad) {
        boolean[] used = new boolean[occ.length];
        StaticCompoundShapeSettings comp = new StaticCompoundShapeSettings();
        int boxCount = 0;
        for (int y = 0; y < ny; y++) {
            for (int z = 0; z < nz; z++) {
                for (int x = 0; x < nx; x++) {
                    int idx = (y * nz + z) * nx + x;
                    if (!occ[idx] || used[idx]) continue;

                    int sx = 1;
                    while (x + sx < nx) {
                        int i2 = (y * nz + z) * nx + (x + sx);
                        if (!occ[i2] || used[i2]) break;
                        sx++;
                    }
                    int sz = 1;
                    outerZ:
                    while (z + sz < nz) {
                        for (int dx = 0; dx < sx; dx++) {
                            int i2 = (y * nz + (z + sz)) * nx + (x + dx);
                            if (!occ[i2] || used[i2]) break outerZ;
                        }
                        sz++;
                    }
                    int sy = 1;
                    outerY:
                    while (y + sy < ny) {
                        for (int dz = 0; dz < sz; dz++) {
                            for (int dx = 0; dx < sx; dx++) {
                                int i2 = ((y + sy) * nz + (z + dz)) * nx + (x + dx);
                                if (!occ[i2] || used[i2]) break outerY;
                            }
                        }
                        sy++;
                    }
                    for (int dy = 0; dy < sy; dy++)
                        for (int dz = 0; dz < sz; dz++)
                            for (int dx = 0; dx < sx; dx++)
                                used[((y + dy) * nz + (z + dz)) * nx + (x + dx)] = true;

                    float cx = (float) (baseX + x + sx * 0.5 - comX);
                    float cy = (float) (baseY + y + sy * 0.5 - comY);
                    float cz = (float) (baseZ + z + sz * 0.5 - comZ);
                    float hx = sx * 0.5f + skinPad,
                            hy = sy * 0.5f + skinPad,
                            hz = sz * 0.5f + skinPad;
                    float cr = Math.min(CONVEX_RAD, Math.min(hx, Math.min(hy, hz)) * 0.25f);
                    comp.addShape(cx, cy, cz, new BoxShapeSettings(hx, hy, hz, cr));
                    boxCount++;
                }
            }
        }
        if (boxCount == 0) {
            comp.addShape(0f, 0f, 0f, new BoxShapeSettings(0.5f, 0.5f, 0.5f, CONVEX_RAD));
        }
        ShapeResult res = comp.create();
        ShapeRefC ref = res.get();
        return new GreedyShape(ref, new Vector3d());
    }

    private static GreedyShape buildBodyShape(RubbleBodySimulator.Body b) {
        int nx = b.gridNx(), ny = b.gridNy(), nz = b.gridNz();
        int[] cell = b.gridCells();
        boolean[] occ = new boolean[cell.length];
        for (int i = 0; i < cell.length; i++) occ[i] = cell[i] != 0;
        return buildGreedyCompound(
                occ,
                nx,
                ny,
                nz,
                b.gridX0(),
                b.gridY0(),
                b.gridZ0(),
                b.com.x,
                b.com.y,
                b.com.z,
                0.04f);
    }

    private KinShapeCache getOrBuildPartShape(TitanPart p) {
        KinShapeCache cached = kinShapes.get(p);
        int count = p.blocks.size();
        if (cached != null && cached.blockCount == count) return cached;
        if (count == 0) return null;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        double maxDistSq = 0;
        for (TitanPart.Cell c : p.blocks) {
            int x = c.x(), y = c.y(), z = c.z();
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
            if (z < minZ) minZ = z;
            if (z > maxZ) maxZ = z;
            double dx = x + 0.5 - p.pivot.x, dy = y + 0.5 - p.pivot.y, dz = z + 0.5 - p.pivot.z;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > maxDistSq) maxDistSq = d2;
        }
        double boundingRadius = Math.sqrt(maxDistSq) + 1.0;
        int nx = maxX - minX + 1, ny = maxY - minY + 1, nz = maxZ - minZ + 1;
        int stride = (long) nx * ny * nz > 120_000L ? 2 : 1;
        int gnx = (nx + stride - 1) / stride,
                gny = (ny + stride - 1) / stride,
                gnz = (nz + stride - 1) / stride;
        boolean[] occ = new boolean[gnx * gny * gnz];
        for (TitanPart.Cell c : p.blocks) {
            int gx = (c.x() - minX) / stride;
            int gy = (c.y() - minY) / stride;
            int gz = (c.z() - minZ) / stride;
            occ[(gy * gnz + gz) * gnx + gx] = true;
        }
        GreedyShape gs;
        if (stride == 1) {
            gs =
                    buildGreedyCompound(
                            occ, gnx, gny, gnz, minX, minY, minZ, p.pivot.x, p.pivot.y, p.pivot.z,
                            0.04f);
        } else {
            StaticCompoundShapeSettings comp = new StaticCompoundShapeSettings();
            boolean[] used = new boolean[occ.length];
            int boxCount = 0;
            for (int y = 0; y < gny; y++) {
                for (int z = 0; z < gnz; z++) {
                    for (int x = 0; x < gnx; x++) {
                        int idx = (y * gnz + z) * gnx + x;
                        if (!occ[idx] || used[idx]) continue;
                        int sx = 1;
                        while (x + sx < gnx
                                && occ[(y * gnz + z) * gnx + x + sx]
                                && !used[(y * gnz + z) * gnx + x + sx]) sx++;
                        int sz = 1;
                        outerZ:
                        while (z + sz < gnz) {
                            for (int dx = 0; dx < sx; dx++) {
                                int i2 = (y * gnz + z + sz) * gnx + x + dx;
                                if (!occ[i2] || used[i2]) break outerZ;
                            }
                            sz++;
                        }
                        int sy = 1;
                        outerY:
                        while (y + sy < gny) {
                            for (int dz = 0; dz < sz; dz++)
                                for (int dx = 0; dx < sx; dx++) {
                                    int i2 = ((y + sy) * gnz + z + dz) * gnx + x + dx;
                                    if (!occ[i2] || used[i2]) break outerY;
                                }
                            sy++;
                        }
                        for (int dy = 0; dy < sy; dy++)
                            for (int dz = 0; dz < sz; dz++)
                                for (int dx = 0; dx < sx; dx++)
                                    used[((y + dy) * gnz + z + dz) * gnx + x + dx] = true;
                        float cx = (float) (minX + (x + sx * 0.5) * stride - p.pivot.x);
                        float cy = (float) (minY + (y + sy * 0.5) * stride - p.pivot.y);
                        float cz = (float) (minZ + (z + sz * 0.5) * stride - p.pivot.z);
                        comp.addShape(
                                cx,
                                cy,
                                cz,
                                new BoxShapeSettings(
                                        sx * stride * 0.5f,
                                        sy * stride * 0.5f,
                                        sz * stride * 0.5f,
                                        CONVEX_RAD));
                        boxCount++;
                    }
                }
            }
            if (boxCount == 0)
                comp.addShape(0f, 0f, 0f, new BoxShapeSettings(0.5f, 0.5f, 0.5f, CONVEX_RAD));
            ShapeResult res = comp.create();
            ShapeRefC ref = res.get();
            gs = new GreedyShape(ref, new Vector3d());
        }
        KinShapeCache cache = new KinShapeCache(count, gs.shapeRef, gs.comOffset, boundingRadius);
        kinShapes.put(p, cache);
        return cache;
    }

    private final Map<Integer, ShapeRefC> shardBoxShapes = new HashMap<>();
    private final Map<BlockEntityPool.Shard, Integer> shardIds = new IdentityHashMap<>();

    void removeShardBody(BlockEntityPool.Shard s) {
        Integer id = shardIds.remove(s);
        if (id != null && id >= 0) {
            bi.removeBody(id);
            bi.destroyBody(id);
        }
        s.joltId = -1;
    }

    private ShapeRefC getShardBoxShape(float scale) {
        int key = Math.max(4, Math.round(scale * 20f));
        return shardBoxShapes.computeIfAbsent(
                key,
                k -> {
                    float half = (k / 20f) * 0.5f;
                    BoxShapeSettings bss =
                            new BoxShapeSettings(half, half, half, Math.min(0.03f, half * 0.1f));
                    ShapeResult res = bss.create();
                    return res.get();
                });
    }

    private int createShardBody(BlockEntityPool.Shard s) {
        ShapeRefC shape = getShardBoxShape(s.scale);
        int layer = s.sprayLayer ? LAYER_SPRAY : LAYER_DEBRIS;
        BodyCreationSettings cfg =
                new BodyCreationSettings(
                        shape.getPtr(),
                        s.pos.x - ox,
                        s.pos.y - oy,
                        s.pos.z - oz,
                        (float) s.rot.x,
                        (float) s.rot.y,
                        (float) s.rot.z,
                        (float) s.rot.w,
                        EMotionType.Dynamic,
                        layer);
        cfg.setFriction(s.friction);
        cfg.setRestitution(s.restitution);
        cfg.setLinearDamping(0.12f);
        cfg.setAngularDamping(0.22f);
        cfg.setMaxLinearVelocity(26.0f);
        cfg.setMaxAngularVelocity(12.0f);
        cfg.setMotionQuality(EMotionQuality.LinearCast);
        cfg.setOverrideMassProperties(EOverrideMassProperties.CalculateInertia);
        float mass = Math.max(0.25f, s.scale * s.scale * s.scale * s.density);
        cfg.getMassPropertiesOverride().setMass(mass);
        int id = bi.createAndAddBody(cfg, EActivation.Activate);
        bi.setLinearVelocity(id, (float) s.vel.x, (float) s.vel.y, (float) s.vel.z);
        bi.setAngularVelocity(id, (float) s.angVel.x, (float) s.angVel.y, (float) s.angVel.z);
        s.joltId = id;
        shardIds.put(s, id);
        return id;
    }

    void stepWorld(
            List<DebrisPhysicsManager> activeFalls,
            RubbleBodySimulator.Solid terrainSolid,
            List<TitanPart> kinematicParts) {
        stepWorld(activeFalls, List.of(), terrainSolid, kinematicParts);
    }

    void stepWorld(
            List<DebrisPhysicsManager> activeFalls,
            List<BlockEntityPool.Shard> shards,
            RubbleBodySimulator.Solid terrainSolid,
            List<TitanPart> kinematicParts) {
        tickCount++;
        Set<RubbleBodySimulator.Body> liveBodies =
                Collections.newSetFromMap(new IdentityHashMap<>());
        List<DynEntry> stepped = new ArrayList<>();
        List<BlockEntityPool.Shard> steppedShards = new ArrayList<>();

        if (dynByBody.isEmpty()
                && shardIds.isEmpty()
                && (!activeFalls.isEmpty() || !shards.isEmpty())) {
            Vector3d anchor = null;
            for (DebrisPhysicsManager f : activeFalls) {
                RubbleBodySimulator.Body b0 = f.r.bodies.isEmpty() ? null : f.r.bodies.get(0);
                if (b0 != null) {
                    anchor = b0.x;
                    break;
                }
            }
            if (anchor == null && !shards.isEmpty()) anchor = shards.get(0).pos;
            if (anchor != null
                    && (!originSet
                            || Math.abs(anchor.x - ox) > 256
                            || Math.abs(anchor.z - oz) > 256)) {
                clearTerrainPatches();
                ox = Math.floor(anchor.x);
                oy = Math.floor(anchor.y);
                oz = Math.floor(anchor.z);
                originSet = true;
            }
        }

        Vector3d tmpOff = new Vector3d();
        for (DebrisPhysicsManager f : activeFalls) {
            RubbleBodySimulator r = f.r;
            for (RubbleBodySimulator.Body b : r.bodies) {
                liveBodies.add(b);
                DynEntry e = dynByBody.get(b);
                if (e == null || e.spray != r.spray) {
                    if (e != null) removeDynEntry(e);
                    e = createDynBody(b, r);
                } else {
                    boolean velChanged =
                            b.v.distanceSquared(e.lastVel) > 1e-4
                                    || b.w.distanceSquared(e.lastAng) > 1e-4;
                    boolean posChanged = b.x.distanceSquared(e.lastPos) > 0.04;
                    if (posChanged) {
                        b.q.transform(e.shapeComOffset, tmpOff);
                        bi.setPositionAndRotation(
                                e.joltId,
                                b.x.x - ox + tmpOff.x,
                                b.x.y - oy + tmpOff.y,
                                b.x.z - oz + tmpOff.z,
                                (float) b.q.x,
                                (float) b.q.y,
                                (float) b.q.z,
                                (float) b.q.w,
                                EActivation.Activate);
                    }
                    if (velChanged) {
                        bi.setLinearVelocity(e.joltId, (float) b.v.x, (float) b.v.y, (float) b.v.z);
                        bi.setAngularVelocity(
                                e.joltId, (float) b.w.x, (float) b.w.y, (float) b.w.z);
                        bi.activateBody(e.joltId);
                    }
                }
                stepped.add(e);
            }
        }

        List<DynEntry> toRemove = null;
        for (DynEntry e : dynByBody.values()) {
            if (!liveBodies.contains(e.body)) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(e);
            }
        }
        if (toRemove != null) for (DynEntry e : toRemove) removeDynEntry(e);

        for (BlockEntityPool.Shard s : shards) {
            if (s.dead) continue;
            if (s.joltId < 0) createShardBody(s);
            steppedShards.add(s);
        }

        if (stepped.isEmpty() && steppedShards.isEmpty()) {
            clearKinematics();
            return;
        }

        syncTerrain(terrainSolid, stepped, steppedShards);

        syncKinematics(kinematicParts, stepped, steppedShards);

        applyBuoyancy(stepped);
        applyShardBuoyancy(steppedShards);

        for (DynEntry e : stepped) {
            e.touching = false;
            e.touchingTerrain = false;
            e.hitKinematic = false;
            e.maxCollision = 0;
            e.maxLanded = 0;
            e.hitOther = null;
        }

        ps.update((float) RubbleBodySimulator.DT, 4, tempAlloc, jobSystem);

        RVec3 jPos = new RVec3();
        Quat jRot = new Quat();
        Vec3 jVel = new Vec3();
        Vec3 jAng = new Vec3();
        Vector3d preVel = new Vector3d();
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            bi.getPositionAndRotation(e.joltId, jPos, jRot);
            bi.getLinearVelocity(e.joltId, jVel);
            bi.getAngularVelocity(e.joltId, jAng);

            float vx = jVel.getX(), vy = jVel.getY(), vz = jVel.getZ();
            boolean velClamped = false;
            if (vy > 9.5f) {
                vy = 9.5f;
                velClamped = true;
            }
            float h2 = vx * vx + vz * vz;
            if (h2 > 18.0f * 18.0f) {
                float s = 18.0f / (float) Math.sqrt(h2);
                vx *= s;
                vz *= s;
                velClamped = true;
            }
            preVel.set(e.lastVel);
            b.q.set(jRot.getX(), jRot.getY(), jRot.getZ(), jRot.getW()).normalize();
            b.q.transform(e.shapeComOffset, tmpOff);
            b.x.set(
                    jPos.xx() + ox - tmpOff.x,
                    jPos.yy() + oy - tmpOff.y,
                    jPos.zz() + oz - tmpOff.z);

            float[] vxyz = {vx, vy, vz};
            boolean surfaceIceFloe =
                    e.owner.liquid != null
                            && !Double.isNaN(e.owner.surface)
                            && (b.mass / Math.max(1.0, b.n)) < 0.75;
            if (surfaceIceFloe) {
                if (vxyz[1] > 1.15f) {
                    vxyz[1] = 1.15f;
                    vy = 1.15f;
                    velClamped = true;
                }
                double maxFloeY = e.owner.surface + 0.65;
                if (b.x.y > maxFloeY) {
                    b.x.y = maxFloeY;
                    b.q.transform(e.shapeComOffset, tmpOff);
                    bi.setPositionAndRotation(
                            e.joltId,
                            b.x.x - ox + tmpOff.x,
                            b.x.y - oy + tmpOff.y,
                            b.x.z - oz + tmpOff.z,
                            (float) b.q.x,
                            (float) b.q.y,
                            (float) b.q.z,
                            (float) b.q.w,
                            EActivation.Activate);
                    velClamped = true;
                }
            }
            if (rescuePinchedFloorBody(e, terrainSolid, tmpOff, vxyz)) {
                vx = vxyz[0];
                vy = vxyz[1];
                vz = vxyz[2];
                velClamped = true;
            }
            if (depenetrateFromKinematics(e, terrainSolid, tmpOff, vxyz)) {
                if (surfaceIceFloe && vxyz[1] > 0.85f) vxyz[1] = 0.85f;
                vx = vxyz[0];
                vy = vxyz[1];
                vz = vxyz[2];
                velClamped = true;
            }
            if (velClamped) bi.setLinearVelocity(e.joltId, vx, vy, vz);

            b.v.set(vx, vy, vz);
            b.w.set(jAng.getX(), jAng.getY(), jAng.getZ());
            e.lastPos.set(b.x);
            e.lastVel.set(b.v);
            e.lastAng.set(b.w);

            b.hit = b.collision;
            b.collision = e.maxCollision;
            b.landed = e.maxLanded;
            b.touching = e.touching;
            b.hitOther = e.hitOther;
            if (e.maxCollision > 0)
                synchronized (e.hitAt) {
                    b.hitAt.set(e.hitAt);
                }

            if (e.hitKinematic) {
                b.quiet = 0;
                e.owner.calm = 0;
                e.owner.limit = Math.max(e.owner.limit, e.owner.time + 2.5);
            }
            if (e.maxLanded >= 4.2 && b.mass >= 16.0 && !activeFalls.isEmpty()) {
                double secForce = (b.mass / 12.0) * e.maxLanded;
                World fw = activeFalls.get(0).w;
                if (fw != null && secForce >= 10.0) {
                    DestructibleTerrain.handleSecondaryImpact(fw, b.hitAt, preVel, secForce);
                }
            }
        }

        for (BlockEntityPool.Shard s : steppedShards) {
            if (s.joltId < 0) continue;
            bi.getPositionAndRotation(s.joltId, jPos, jRot);
            bi.getLinearVelocity(s.joltId, jVel);
            bi.getAngularVelocity(s.joltId, jAng);
            s.pos.set(jPos.xx() + ox, jPos.yy() + oy, jPos.zz() + oz);
            s.rot.set(jRot.getX(), jRot.getY(), jRot.getZ(), jRot.getW()).normalize();
            s.vel.set(jVel.getX(), jVel.getY(), jVel.getZ());
            s.angVel.set(jAng.getX(), jAng.getY(), jAng.getZ());
        }

        for (DebrisPhysicsManager f : activeFalls) {
            updateRestState(f.r);
        }
    }

    public static double sampleVoxelSubmergence(
            RubbleBodySimulator.Solid liquid, double sx, double sy, double sz) {
        int bx = (int) Math.floor(sx), by = (int) Math.floor(sy), bz = (int) Math.floor(sz);
        double lo = sy - 0.5, hi = sy + 0.5, wetOverlap = 0.0;
        if (lo < by && liquid.at(bx, by - 1, bz)) {
            wetOverlap += Math.min(hi, by) - lo;
        }
        if (liquid.at(bx, by, bz)) {
            wetOverlap += Math.min(hi, by + 1.0) - Math.max(lo, by);
        }
        if (hi > by + 1.0 && liquid.at(bx, by + 1, bz)) {
            wetOverlap += hi - Math.max(lo, by + 1.0);
        }
        return KinematicRig.clamp(wetOverlap, 0.0, 1.0);
    }

    private void applyShardBuoyancy(List<BlockEntityPool.Shard> shards) {
        if (shards.isEmpty()) return;
        Vec3 curV = new Vec3(), curW = new Vec3();
        for (BlockEntityPool.Shard s : shards) {
            if (s.dead || s.joltId < 0 || s.w == null || s.density >= 1.0f) continue;
            RubbleBodySimulator.Solid liq =
                    (x, y, z) -> {
                        var sec = s.w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                        if (sec == null || !sec.isValid()) return false;
                        var fs =
                                sec.getStore()
                                        .getComponent(
                                                sec,
                                                com.hypixel.hytale.server.core.universe.world.chunk
                                                        .section.FluidSection.getComponentType());
                        return fs != null && fs.getFluidId(x, y, z) != 0;
                    };
            double sub = sampleVoxelSubmergence(liq, s.pos.x, s.pos.y, s.pos.z);
            if (sub <= 1e-4) continue;
            bi.getLinearVelocity(s.joltId, curV);
            bi.getAngularVelocity(s.joltId, curW);
            double buoyAccel = 22.0 * sub * (1.05 / Math.max(0.45, s.density));
            float nvx = (float) (curV.getX() * (1.0 - 0.14 * sub));
            float nvy =
                    (float)
                            ((curV.getY() + buoyAccel * RubbleBodySimulator.DT)
                                    * (1.0 - 0.22 * sub));
            float nvz = (float) (curV.getZ() * (1.0 - 0.14 * sub));
            bi.setLinearVelocity(s.joltId, new Vec3(nvx, Math.min(4.5f, nvy), nvz));
            float angDrag = (float) (1.0 - 0.25 * sub);
            bi.setAngularVelocity(
                    s.joltId,
                    new Vec3(curW.getX() * angDrag, curW.getY() * angDrag, curW.getZ() * angDrag));
        }
    }

    private void applyBuoyancy(List<DynEntry> stepped) {
        Vector3d sampleWorld = new Vector3d();
        Vec3 curV = new Vec3(), curW = new Vec3();
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            b.submerged = 0;
            if (e.owner.liquid == null || b.volumeSamples == null || b.volumeSamples.length == 0)
                continue;
            double wetSum = 0.0;
            for (Vector3d sp : b.volumeSamples) {
                sampleWorld.set(sp);
                b.q.transform(sampleWorld).add(b.x);
                wetSum +=
                        sampleVoxelSubmergence(
                                e.owner.liquid, sampleWorld.x, sampleWorld.y, sampleWorld.z);
            }
            double density = b.mass / Math.max(1.0, b.n);
            if (density < 0.75) {
                Vector3d up = b.q.transform(new Vector3d(0, 1, 0));
                double sign = up.y >= -0.05 ? 1.0 : -1.0;
                if (up.y * sign < 0.94) {
                    Vector3d targetUp = new Vector3d(0, sign, 0);
                    Quaterniond rightQ = new Quaterniond().rotationTo(up, targetUp);
                    b.q.premul(new Quaterniond().slerp(rightQ, 0.55)).normalize();
                    Vector3d offNow = b.q.transform(new Vector3d(e.shapeComOffset));
                    bi.setPositionAndRotation(
                            e.joltId,
                            b.x.x - ox + offNow.x,
                            b.x.y - oy + offNow.y,
                            b.x.z - oz + offNow.z,
                            (float) b.q.x,
                            (float) b.q.y,
                            (float) b.q.z,
                            (float) b.q.w,
                            EActivation.Activate);
                }
            }
            if (wetSum <= 1e-4) continue;
            double sub = wetSum / b.volumeSamples.length;
            b.submerged = sub;
            boolean buoyant = density < 1.55;
            boolean waterBelow =
                    buoyant
                            && e.owner.liquid.at(
                                    (int) Math.floor(b.x.x),
                                    (int) Math.floor(b.x.y - 0.85),
                                    (int) Math.floor(b.x.z));
            if (buoyant && (!bi.isActive(e.joltId) || waterBelow)) bi.activateBody(e.joltId);
            if (!buoyant && !bi.isActive(e.joltId)) continue;
            double buoyAcc = RubbleBodySimulator.G * (1.55 / Math.max(0.35, density)) * sub;
            if (buoyant && (!e.touchingTerrain || waterBelow) && sub > 0.03 && sub < 0.97) {
                buoyAcc += Math.sin(tickCount * 0.16 + (e.joltId & 31)) * 1.45;
            }
            bi.getLinearVelocity(e.joltId, curV);
            bi.getAngularVelocity(e.joltId, curW);
            float dragLinXZ = (float) Math.pow(0.94, sub);
            float dragLinY = (float) Math.pow(0.84, sub);
            float dragAng = (float) Math.pow(0.84, sub);
            float nvx = curV.getX() * dragLinXZ;
            float nvy = (float) ((curV.getY() + buoyAcc * RubbleBodySimulator.DT) * dragLinY);
            float nvz = curV.getZ() * dragLinXZ;
            if (buoyant && nvy > 3.5f) nvy = 3.5f;
            if (buoyant || curV.lengthSq() > 0.002f) {
                bi.setLinearVelocity(e.joltId, nvx, nvy, nvz);
            }
            if (buoyant || curW.lengthSq() > 0.002f) {
                float wx = curW.getX(), wy = curW.getY(), wz = curW.getZ();
                if (buoyant && (sub >= 0.04 || (density < 0.75 && waterBelow))) {
                    Vector3d up = b.q.transform(new Vector3d(0, 1, 0));
                    double sign = up.y >= -0.05 ? 1.0 : -1.0;
                    double align = up.y * sign;
                    if (density < 0.75 && align < 0.94) {
                        Vector3d targetUp = new Vector3d(0, sign, 0);
                        Quaterniond rightQ = new Quaterniond().rotationTo(up, targetUp);
                        b.q.premul(new Quaterniond().slerp(rightQ, 0.55)).normalize();
                        Vector3d offNow = b.q.transform(new Vector3d(e.shapeComOffset));
                        bi.setPositionAndRotation(
                                e.joltId,
                                b.x.x - ox + offNow.x,
                                b.x.y - oy + offNow.y,
                                b.x.z - oz + offNow.z,
                                (float) b.q.x,
                                (float) b.q.y,
                                (float) b.q.z,
                                (float) b.q.w,
                                EActivation.Activate);
                        wx *= 0.30f;
                        wz *= 0.30f;
                    } else if (align < 0.96) {
                        double gain = align < 0.75 ? 4.8 : 3.4;
                        double rx = -up.z * sign, rz = up.x * sign;
                        if (rx * rx + rz * rz < 1e-4) rx = 0.35;
                        wx = (float) (wx * 0.58 + rx * gain);
                        wz = (float) (wz * 0.58 + rz * gain);
                    } else {
                        wx *= 0.65f;
                        wz *= 0.65f;
                    }
                    wy *= dragAng;
                } else {
                    wx *= dragAng;
                    wy *= dragAng;
                    wz *= dragAng;
                }
                bi.setAngularVelocity(e.joltId, wx, wy, wz);
            }
        }
    }

    private void updateRestState(RubbleBodySimulator r) {
        r.time += RubbleBodySimulator.DT;
        boolean slow = true;
        for (RubbleBodySimulator.Joint j : r.joints) slow &= j.open;
        for (RubbleBodySimulator.Body b : r.bodies) {
            DynEntry e = dynByBody.get(b);
            boolean asleep = e != null && !bi.isActive(e.joltId);
            double density = b.mass / Math.max(1.0, b.n);
            Vector3d up = b.q.transform(new Vector3d(0, 1, 0));
            boolean edgeTiltedFloe = density < 1.55 && b.submerged >= 0.05 && Math.abs(up.y) < 0.82;
            if (edgeTiltedFloe && e != null && asleep) {
                bi.activateBody(e.joltId);
                asleep = false;
            }
            boolean waterBelow =
                    density < 1.55
                            && r.liquid != null
                            && r.liquid.at(
                                    (int) Math.floor(b.x.x),
                                    (int) Math.floor(b.x.y - 0.85),
                                    (int) Math.floor(b.x.z));
            boolean buoyantFloat =
                    (b.submerged > 0
                                    && density < 1.55
                                    && (waterBelow || e == null || !e.touchingTerrain))
                            || edgeTiltedFloe;
            if (buoyantFloat) {
                if (e != null && asleep) bi.activateBody(e.joltId);
                b.touching = false;
                b.quiet = 0;
                slow = false;
                continue;
            }
            double linSpd = b.v.length();
            double angSpd = b.w.length();
            double absUp = Math.abs(up.y);
            boolean precariouslyTilted =
                    e != null
                            && b.submerged < 0.05
                            && b.touching
                            && absUp < 0.86
                            && linSpd < 0.55
                            && angSpd < 0.45
                            && r.time < 9.0;
            if (precariouslyTilted) {
                if (asleep) {
                    bi.activateBody(e.joltId);
                    asleep = false;
                }
                double targetSign = up.y >= 0 ? 1.0 : -1.0;
                double rx = -up.z * targetSign;
                double rz = up.x * targetSign;
                double rLen = Math.hypot(rx, rz);
                if (rLen < 1e-4) {
                    rx = 1.0;
                    rz = 0.0;
                    rLen = 1.0;
                }
                Vec3 curW = new Vec3();
                bi.getAngularVelocity(e.joltId, curW);
                float gain = absUp < 0.35 ? 3.2f : 1.85f;
                bi.setAngularVelocity(
                        e.joltId,
                        curW.getX() + (float) (rx / rLen) * gain * (float) RubbleBodySimulator.DT,
                        curW.getY(),
                        curW.getZ() + (float) (rz / rLen) * gain * (float) RubbleBodySimulator.DT);
                b.quiet = 0;
                slow = false;
                continue;
            }
            boolean still =
                    (asleep || (b.touching && linSpd < 0.18 && angSpd < 0.10)) && r.time >= 0.4;
            if (asleep) b.touching = true;
            b.quiet = still ? b.quiet + 1 : 0;
            slow &= still;
        }
        r.calm =
                slow
                        ? r.calm + RubbleBodySimulator.DT
                        : Math.max(0, r.calm - 2 * RubbleBodySimulator.DT);
    }

    public void stepStandalone(
            RubbleBodySimulator r,
            RubbleBodySimulator.Solid terrainSolid,
            List<RubbleBodySimulator.Kinematic> testKinematics) {
        tickCount++;
        if (!originSet && !r.bodies.isEmpty()) {
            RubbleBodySimulator.Body b0 = r.bodies.get(0);
            ox = Math.floor(b0.x.x);
            oy = Math.floor(b0.x.y);
            oz = Math.floor(b0.x.z);
            originSet = true;
        }
        List<DynEntry> stepped = new ArrayList<>();
        Vector3d tmpOff = new Vector3d();
        for (RubbleBodySimulator.Body b : r.bodies) {
            DynEntry e = dynByBody.get(b);
            if (e == null) e = createDynBody(b, r);
            stepped.add(e);
        }
        syncTerrain(terrainSolid, stepped, List.of());
        applyBuoyancy(stepped);
        for (DynEntry e : stepped) {
            e.touching = false;
            e.touchingTerrain = false;
            e.hitKinematic = false;
            e.maxCollision = 0;
            e.maxLanded = 0;
            e.hitOther = null;
        }

        List<Integer> tmpKins = new ArrayList<>();
        for (RubbleBodySimulator.Kinematic kp : testKinematics) {
            int rad = (int) Math.ceil(kp.radius);
            int minX = -rad, maxX = rad, minY = -rad, maxY = rad, minZ = -rad, maxZ = rad;
            int nx = maxX - minX + 1, ny = maxY - minY + 1, nz = maxZ - minZ + 1;
            boolean[] occ = new boolean[nx * ny * nz];
            for (int y = minY; y <= maxY; y++)
                for (int z = minZ; z <= maxZ; z++)
                    for (int x = minX; x <= maxX; x++)
                        if (kp.localSolid.at(
                                x + (int) Math.floor(kp.pivot.x),
                                y + (int) Math.floor(kp.pivot.y),
                                z + (int) Math.floor(kp.pivot.z)))
                            occ[((y - minY) * nz + (z - minZ)) * nx + (x - minX)] = true;
            GreedyShape gs =
                    buildGreedyCompound(
                            occ,
                            nx,
                            ny,
                            nz,
                            minX + Math.floor(kp.pivot.x),
                            minY + Math.floor(kp.pivot.y),
                            minZ + Math.floor(kp.pivot.z),
                            kp.pivot.x,
                            kp.pivot.y,
                            kp.pivot.z);
            kp.rot.transform(gs.comOffset, tmpOff);
            BodyCreationSettings cfg =
                    new BodyCreationSettings(
                            gs.shapeRef.getPtr(),
                            kp.pos.x - ox + tmpOff.x,
                            kp.pos.y - oy + tmpOff.y,
                            kp.pos.z - oz + tmpOff.z,
                            (float) kp.rot.x,
                            (float) kp.rot.y,
                            (float) kp.rot.z,
                            (float) kp.rot.w,
                            EMotionType.Kinematic,
                            LAYER_KINEMATIC);
            cfg.setFriction(0.75f);
            int kid = bi.createAndAddBody(cfg, EActivation.Activate);
            bi.setLinearVelocity(kid, (float) kp.vel.x, (float) kp.vel.y, (float) kp.vel.z);
            bi.setAngularVelocity(
                    kid, (float) kp.angVel.x, (float) kp.angVel.y, (float) kp.angVel.z);
            tmpKins.add(kid);
        }

        ps.update((float) RubbleBodySimulator.DT, 4, tempAlloc, jobSystem);

        for (int kid : tmpKins) {
            bi.removeBody(kid);
            bi.destroyBody(kid);
        }

        RVec3 jPos = new RVec3();
        Quat jRot = new Quat();
        Vec3 jVel = new Vec3();
        Vec3 jAng = new Vec3();
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            bi.getPositionAndRotation(e.joltId, jPos, jRot);
            bi.getLinearVelocity(e.joltId, jVel);
            bi.getAngularVelocity(e.joltId, jAng);
            b.q.set(jRot.getX(), jRot.getY(), jRot.getZ(), jRot.getW()).normalize();
            b.q.transform(e.shapeComOffset, tmpOff);
            b.x.set(
                    jPos.xx() + ox - tmpOff.x,
                    jPos.yy() + oy - tmpOff.y,
                    jPos.zz() + oz - tmpOff.z);
            float[] vxyz = {jVel.getX(), jVel.getY(), jVel.getZ()};
            if (rescuePinchedFloorBody(e, terrainSolid, tmpOff, vxyz)) {
                bi.setLinearVelocity(e.joltId, vxyz[0], vxyz[1], vxyz[2]);
            }
            b.v.set(vxyz[0], vxyz[1], vxyz[2]);
            b.w.set(jAng.getX(), jAng.getY(), jAng.getZ());
            b.touching = e.touching;
            b.collision = e.maxCollision;
            b.landed = e.maxLanded;
        }
        updateRestState(r);
    }

    private boolean rescuePinchedFloorBody(
            DynEntry e,
            @Nullable RubbleBodySimulator.Solid terrainSolid,
            Vector3d tmpOff,
            float[] vxyz) {
        RubbleBodySimulator.Body b = e.body;
        if (terrainSolid == null || (e.owner.liquid != null && b.submerged >= 0.25)) return false;
        double[][] skin = b.skinPoints();
        if (skin == null || skin.length == 0) return false;
        Vector3d localDown = b.q.transformInverse(new Vector3d(0.0, -1.0, 0.0));
        Vector3d cornerDrop =
                b.q.transform(
                        new Vector3d(
                                localDown.x >= 0 ? 0.48 : -0.48,
                                localDown.y >= 0 ? 0.48 : -0.48,
                                localDown.z >= 0 ? 0.48 : -0.48));
        double maxLift = 0.0;
        for (int si = 0; si < skin.length; si++) {
            double[] sp = skin[si];
            for (int mode = 0; mode < 2; mode++) {
                tmpOff.set(sp[0], sp[1], sp[2]);
                b.q.transform(tmpOff).add(b.x);
                if (mode == 1) tmpOff.add(cornerDrop);
                int sx = (int) Math.floor(tmpOff.x),
                        sy = (int) Math.floor(tmpOff.y),
                        sz = (int) Math.floor(tmpOff.z);
                if (!terrainSolid.at(sx, sy, sz)) continue;
                int topY = sy;
                while (topY < sy + 4 && terrainSolid.at(sx, topY + 1, sz)) topY++;
                if (terrainSolid.at(sx, topY + 1, sz)) continue;
                double vertExit = (topY + 1.0) - tmpOff.y;
                boolean isFloorTop = (topY == sy) && (b.x.y >= topY + 0.30);
                double minExit = vertExit;
                if (!isFloorTop) {
                    if (!terrainSolid.at(sx + 1, sy, sz))
                        minExit = Math.min(minExit, (sx + 1.0) - tmpOff.x);
                    if (!terrainSolid.at(sx - 1, sy, sz))
                        minExit = Math.min(minExit, tmpOff.x - sx);
                    if (!terrainSolid.at(sx, sy, sz + 1))
                        minExit = Math.min(minExit, (sz + 1.0) - tmpOff.z);
                    if (!terrainSolid.at(sx, sy, sz - 1))
                        minExit = Math.min(minExit, tmpOff.z - sz);
                }
                if ((isFloorTop || minExit >= vertExit - 1e-4)
                        && vertExit > maxLift
                        && vertExit <= 4.5) {
                    maxLift = vertExit;
                }
            }
        }
        if (maxLift <= 0.03) return false;
        double lift = Math.min(3.8, maxLift + 0.03);
        b.x.y += lift;
        if (vxyz[1] < 0.0f) vxyz[1] = 0.0f;
        if (e.hitKinematic) {
            if (vxyz[1] < 0.35f) vxyz[1] = 0.35f;
            double kx = 1.0, kz = 0.0;
            if (!kinByPart.isEmpty()) {
                TitanPart nearestKin = null;
                double bestD2 = 1e18;
                for (KinEntry ke : kinByPart.values()) {
                    double d2 = ke.part.pos.distanceSquared(b.x);
                    if (d2 < bestD2) {
                        bestD2 = d2;
                        nearestKin = ke.part;
                    }
                }
                if (nearestKin != null) {
                    TitanPart kr = TitanEngine.root(nearestKin);
                    kx = b.x.x - nearestKin.pos.x;
                    kz = b.x.z - nearestKin.pos.z;
                    double kLen = Math.hypot(kx, kz);
                    if (kLen < 0.25 && kr.walker != null) {
                        kx = Math.sin(kr.walker.yaw());
                        kz = Math.cos(kr.walker.yaw());
                        kLen = 1.0;
                    }
                    if (kLen > 1e-4) {
                        kx /= kLen;
                        kz /= kLen;
                    }
                }
            }
            b.x.x += kx * 0.36;
            b.x.z += kz * 0.36;
            float along = (float) (vxyz[0] * kx + vxyz[2] * kz);
            if (along < 5.2f) {
                float boost = 5.2f - along;
                vxyz[0] += (float) (kx * boost);
                vxyz[2] += (float) (kz * boost);
            }
        }
        b.q.transform(e.shapeComOffset, tmpOff);
        bi.setPositionAndRotation(
                e.joltId,
                b.x.x - ox + tmpOff.x,
                b.x.y - oy + tmpOff.y,
                b.x.z - oz + tmpOff.z,
                (float) b.q.x,
                (float) b.q.y,
                (float) b.q.z,
                (float) b.q.w,
                EActivation.Activate);
        return true;
    }

    private boolean depenetrateFromKinematics(
            DynEntry e,
            @Nullable RubbleBodySimulator.Solid terrainSolid,
            Vector3d tmpOff,
            float[] vxyz) {
        if (kinByPart.isEmpty()) return false;
        RubbleBodySimulator.Body b = e.body;
        double[][] skin = b.skinPoints();
        if (skin == null || skin.length == 0) return false;
        Vector3d pLoc = new Vector3d();
        Quaterniond pInv = new Quaterniond();
        boolean moved = false;
        for (KinEntry ke : kinByPart.values()) {
            TitanPart kp = ke.part;
            if (kp.grid == null || kp.blocks.isEmpty()) continue;
            double reach = b.radius + ke.shape.boundingRadius + 0.8;
            if (b.x.distanceSquared(kp.pos) > reach * reach) continue;
            pInv.set(kp.rot).conjugate();
            int hits = 0;
            double sumX = 0, sumZ = 0;
            for (int si = 0; si < skin.length; si++) {
                double[] sp = skin[si];
                tmpOff.set(sp[0], sp[1], sp[2]);
                b.q.transform(tmpOff).add(b.x);
                pLoc.set(tmpOff).sub(kp.pos);
                pInv.transform(pLoc).add(kp.pivot);
                int lx = (int) Math.floor(pLoc.x),
                        ly = (int) Math.floor(pLoc.y),
                        lz = (int) Math.floor(pLoc.z);
                if (kp.blockAt(lx, ly, lz) > 0) {
                    hits++;
                    sumX += tmpOff.x;
                    sumZ += tmpOff.z;
                }
            }
            if (hits == 0) continue;
            TitanPart kr = TitanEngine.root(kp);
            double dx = b.x.x - kp.pos.x;
            double dz = b.x.z - kp.pos.z;
            double len = Math.hypot(dx, dz);
            if (len < 0.35) {
                double cx = sumX / hits, cz = sumZ / hits;
                dx = b.x.x - cx;
                dz = b.x.z - cz;
                len = Math.hypot(dx, dz);
            }
            if (len < 0.25 && kr.walker != null) {
                double fX = Math.sin(kr.walker.yaw()), fZ = Math.cos(kr.walker.yaw());
                double side = (b.x.x - kr.pos.x) * (-fZ) + (b.x.z - kr.pos.z) * fX;
                double sgn = side >= 0 ? 1.0 : -1.0;
                dx = fX * 0.35 + (-fZ) * sgn * 0.94;
                dz = fZ * 0.35 + fX * sgn * 0.94;
                len = Math.hypot(dx, dz);
            }
            if (len > 1e-4) {
                dx /= len;
                dz /= len;
            } else {
                dx = 1.0;
                dz = 0.0;
            }
            boolean floe = e.owner.liquid != null && (b.mass / Math.max(1.0, b.n)) < 0.75;
            double push =
                    floe ? Math.min(3.4, 1.15 + hits * 0.24) : Math.min(3.2, 0.85 + hits * 0.22);
            b.x.x += dx * push;
            b.x.z += dz * push;
            if (floe && !Double.isNaN(e.owner.surface) && b.x.y > e.owner.surface + 0.65) {
                b.x.y = e.owner.surface + 0.65;
            }
            if (terrainSolid != null && (e.owner.liquid == null || b.submerged < 0.25)) {
                rescuePinchedFloorBody(e, terrainSolid, tmpOff, vxyz);
            }
            float along = (float) (vxyz[0] * dx + vxyz[2] * dz);
            float minOut = floe ? 7.8f : 6.2f;
            if (along < minOut) {
                float boost = minOut - along;
                vxyz[0] += (float) (dx * boost);
                vxyz[2] += (float) (dz * boost);
            }
            if (!floe && (e.owner.liquid == null || b.submerged < 0.15)) {
                if (vxyz[1] < 0.65f) vxyz[1] = 0.65f;
            }
            e.hitKinematic = true;
            e.hitOther = "titan";
            moved = true;
        }
        if (moved) {
            b.q.transform(e.shapeComOffset, tmpOff);
            bi.setPositionAndRotation(
                    e.joltId,
                    b.x.x - ox + tmpOff.x,
                    b.x.y - oy + tmpOff.y,
                    b.x.z - oz + tmpOff.z,
                    (float) b.q.x,
                    (float) b.q.y,
                    (float) b.q.z,
                    (float) b.q.w,
                    EActivation.Activate);
        }
        return moved;
    }

    private DynEntry createDynBody(RubbleBodySimulator.Body b, RubbleBodySimulator owner) {
        GreedyShape gs = buildBodyShape(b);
        Vector3d off = new Vector3d();
        b.q.transform(gs.comOffset, off);
        int layer = owner.spray ? LAYER_SPRAY : LAYER_DEBRIS;
        BodyCreationSettings cfg =
                new BodyCreationSettings(
                        gs.shapeRef.getPtr(),
                        b.x.x - ox + off.x,
                        b.x.y - oy + off.y,
                        b.x.z - oz + off.z,
                        (float) b.q.x,
                        (float) b.q.y,
                        (float) b.q.z,
                        (float) b.q.w,
                        EMotionType.Dynamic,
                        layer);
        double density = b.mass / Math.max(1.0, b.n);
        boolean isIce = density < 0.75;
        boolean isWood = !isIce && density < 1.55;
        cfg.setFriction(isIce ? 0.14f : isWood ? 0.62f : 0.78f);
        cfg.setRestitution(isIce ? 0.10f : isWood ? 0.14f : 0.08f);
        cfg.setLinearDamping(isIce ? 0.08f : isWood ? 0.10f : 0.12f);
        cfg.setAngularDamping(isIce ? 0.14f : isWood ? 0.18f : 0.22f);
        cfg.setMaxLinearVelocity(22.0f);
        cfg.setMaxAngularVelocity(7.5f);
        cfg.setMotionQuality(EMotionQuality.LinearCast);
        cfg.setOverrideMassProperties(EOverrideMassProperties.CalculateInertia);
        cfg.getMassPropertiesOverride().setMass((float) Math.max(1.0, b.mass));

        int id = bi.createAndAddBody(cfg, EActivation.Activate);
        bi.setLinearVelocity(id, (float) b.v.x, (float) b.v.y, (float) b.v.z);
        bi.setAngularVelocity(id, (float) b.w.x, (float) b.w.y, (float) b.w.z);

        DynEntry entry = new DynEntry(b, owner, id, gs.shapeRef, gs.comOffset, owner.spray);
        entry.lastPos.set(b.x);
        entry.lastVel.set(b.v);
        entry.lastAng.set(b.w);
        dynByBody.put(b, entry);
        dynById.put(id, entry);
        return entry;
    }

    private void removeDynEntry(DynEntry e) {
        dynByBody.remove(e.body);
        dynById.remove(e.joltId);
        bi.removeBody(e.joltId);
        bi.destroyBody(e.joltId);
    }

    private void syncTerrain(
            RubbleBodySimulator.Solid solid,
            List<DynEntry> stepped,
            List<BlockEntityPool.Shard> shards) {
        Map<Long, int[]> needed = new HashMap<>();
        double dt = RubbleBodySimulator.DT;
        double gravDrop = 0.5 * RubbleBodySimulator.G * dt * dt;
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            double nxPos = b.x.x + b.v.x * dt;
            double nyPos = b.x.y + b.v.y * dt - gravDrop;
            double nzPos = b.x.z + b.v.z * dt;
            int r = (int) Math.ceil(b.radius) + 4;
            int x0 = ((int) Math.floor(Math.min(b.x.x, nxPos)) - r) >> PATCH_SHIFT;
            int x1 = ((int) Math.floor(Math.max(b.x.x, nxPos)) + r) >> PATCH_SHIFT;
            int z0 = ((int) Math.floor(Math.min(b.x.z, nzPos)) - r) >> PATCH_SHIFT;
            int z1 = ((int) Math.floor(Math.max(b.x.z, nzPos)) + r) >> PATCH_SHIFT;
            int rawY0 = (int) Math.floor(Math.min(b.x.y, nyPos)) - r - 8;
            int rawY1 = (int) Math.floor(Math.max(b.x.y, nyPos)) + r + 4;
            int y0 = Math.max(-64, (rawY0 & ~15) - 16);
            int y1 = Math.min(320, ((rawY1 + 15) & ~15) + 16);
            for (int px = x0; px <= x1; px++) {
                for (int pz = z0; pz <= z1; pz++) {
                    long k = patchKey(px, pz);
                    int[] range = needed.get(k);
                    if (range == null) needed.put(k, new int[] {px, pz, y0, y1});
                    else {
                        if (y0 < range[2]) range[2] = y0;
                        if (y1 > range[3]) range[3] = y1;
                    }
                }
            }
        }
        for (BlockEntityPool.Shard s : shards) {
            double nxPos = s.pos.x + s.vel.x * dt;
            double nyPos = s.pos.y + s.vel.y * dt - gravDrop;
            double nzPos = s.pos.z + s.vel.z * dt;
            int r = 3;
            int x0 = ((int) Math.floor(Math.min(s.pos.x, nxPos)) - r) >> PATCH_SHIFT;
            int x1 = ((int) Math.floor(Math.max(s.pos.x, nxPos)) + r) >> PATCH_SHIFT;
            int z0 = ((int) Math.floor(Math.min(s.pos.z, nzPos)) - r) >> PATCH_SHIFT;
            int z1 = ((int) Math.floor(Math.max(s.pos.z, nzPos)) + r) >> PATCH_SHIFT;
            int rawY0 = (int) Math.floor(Math.min(s.pos.y, nyPos)) - 8;
            int rawY1 = (int) Math.floor(Math.max(s.pos.y, nyPos)) + 4;
            int y0 = Math.max(-64, (rawY0 & ~15) - 16);
            int y1 = Math.min(320, ((rawY1 + 15) & ~15) + 16);
            for (int px = x0; px <= x1; px++) {
                for (int pz = z0; pz <= z1; pz++) {
                    long k = patchKey(px, pz);
                    int[] range = needed.get(k);
                    if (range == null) needed.put(k, new int[] {px, pz, y0, y1});
                    else {
                        if (y0 < range[2]) range[2] = y0;
                        if (y1 > range[3]) range[3] = y1;
                    }
                }
            }
        }

        boolean anyDirtyRebuilt = false;
        for (Map.Entry<Long, int[]> me : needed.entrySet()) {
            long k = me.getKey();
            int[] rg = me.getValue();
            int px = rg[0], pz = rg[1], y0 = rg[2], y1 = rg[3];
            TerrainPatch existing = patches.get(k);
            boolean dirty = dirtyPatches.remove(k);
            if (existing != null && !dirty && y0 >= existing.minY && y1 <= existing.maxY) {
                existing.lastUsedTick = tickCount;
                continue;
            }
            if (dirty) anyDirtyRebuilt = true;
            if (existing != null) {
                y0 = Math.min(y0, existing.minY);
                y1 = Math.max(y1, existing.maxY);
                if (existing.joltId >= 0) {
                    bi.removeBody(existing.joltId);
                    bi.destroyBody(existing.joltId);
                }
            }
            int bx0 = px << PATCH_SHIFT, bz0 = pz << PATCH_SHIFT;
            int ny = y1 - y0 + 1;
            boolean[] occ = new boolean[PATCH_SIZE * ny * PATCH_SIZE];
            boolean any = false;
            for (int y = 0; y < ny; y++) {
                int wy = y0 + y;
                for (int z = 0; z < PATCH_SIZE; z++) {
                    int wz = bz0 + z;
                    for (int x = 0; x < PATCH_SIZE; x++) {
                        if (solid.at(bx0 + x, wy, wz)) {
                            occ[(y * PATCH_SIZE + z) * PATCH_SIZE + x] = true;
                            any = true;
                        }
                    }
                }
            }
            int jid = -1;
            ShapeRefC ref = null;
            if (any) {
                GreedyShape gs =
                        buildGreedyCompound(
                                occ, PATCH_SIZE, ny, PATCH_SIZE, bx0, y0, bz0, bx0, y0, bz0);
                ref = gs.shapeRef;
                BodyCreationSettings cfg =
                        new BodyCreationSettings(
                                ref.getPtr(),
                                bx0 - ox + gs.comOffset.x,
                                y0 - oy + gs.comOffset.y,
                                bz0 - oz + gs.comOffset.z,
                                0f,
                                0f,
                                0f,
                                1f,
                                EMotionType.Static,
                                LAYER_TERRAIN);
                cfg.setFriction(0.72f);
                cfg.setRestitution(0.08f);
                jid = bi.createAndAddBody(cfg, EActivation.DontActivate);
            }
            patches.put(k, new TerrainPatch(px, pz, y0, y1, jid, ref, tickCount));
        }
        if (anyDirtyRebuilt) {
            for (DynEntry e : stepped) bi.activateBody(e.joltId);
            for (BlockEntityPool.Shard s : shards) if (s.joltId >= 0) bi.activateBody(s.joltId);
        }

        if (tickCount % 30 == 0 && patches.size() > 64) {
            Iterator<TerrainPatch> it = patches.values().iterator();
            while (it.hasNext()) {
                TerrainPatch tp = it.next();
                if (tickCount - tp.lastUsedTick > 120) {
                    if (tp.joltId >= 0) {
                        bi.removeBody(tp.joltId);
                        bi.destroyBody(tp.joltId);
                    }
                    it.remove();
                }
            }
        }
    }

    private void syncKinematics(
            List<TitanPart> kinematicParts,
            List<DynEntry> stepped,
            List<BlockEntityPool.Shard> shards) {
        Vector3d tmpOff = new Vector3d();
        for (TitanPart tp : kinematicParts) {
            KinShapeCache cached = kinShapes.get(tp);
            double kRad =
                    cached != null
                            ? cached.boundingRadius
                            : Math.max(6.0, Math.cbrt(tp.blocks.size()) * 2.5);
            boolean near = false;
            for (DynEntry e : stepped) {
                double reach = e.body.radius + kRad + 3.5;
                if (e.body.x.distanceSquared(tp.pos) <= reach * reach) {
                    near = true;
                    bi.activateBody(e.joltId);
                }
            }
            for (BlockEntityPool.Shard s : shards) {
                if (s.joltId < 0) continue;
                double reach = kRad + 4.0;
                if (s.pos.distanceSquared(tp.pos) <= reach * reach) {
                    near = true;
                    bi.activateBody(s.joltId);
                }
            }
            if (!near) continue;

            KinShapeCache shape = getOrBuildPartShape(tp);
            if (shape == null) continue;

            KinEntry ke = kinByPart.get(tp);
            if (ke != null && ke.shape != shape) {
                bi.removeBody(ke.joltId);
                bi.destroyBody(ke.joltId);
                kinByPart.remove(tp);
                ke = null;
            }
            if (ke == null) {
                boolean prevValid = tp.previousPos.distanceSquared(tp.pos) < 64.0;
                Vector3d startPos = prevValid ? tp.previousPos : tp.pos;
                Quaterniond startRot = prevValid ? tp.previousRot : tp.rot;
                startRot.transform(shape.shapeComOffset, tmpOff);
                BodyCreationSettings cfg =
                        new BodyCreationSettings(
                                shape.shapeRef.getPtr(),
                                startPos.x - ox + tmpOff.x,
                                startPos.y - oy + tmpOff.y,
                                startPos.z - oz + tmpOff.z,
                                (float) startRot.x,
                                (float) startRot.y,
                                (float) startRot.z,
                                (float) startRot.w,
                                EMotionType.Kinematic,
                                LAYER_KINEMATIC);
                cfg.setFriction(0.75f);
                cfg.setRestitution(0.05f);
                cfg.setAllowSleeping(false);
                int jid = bi.createAndAddBody(cfg, EActivation.Activate);
                ke = new KinEntry(tp, jid, shape, tickCount);
                kinByPart.put(tp, ke);
            }
            ke.lastSeenTick = tickCount;
            tp.rot.transform(shape.shapeComOffset, tmpOff);
            RVec3 targetPos =
                    new RVec3(
                            tp.pos.x - ox + tmpOff.x,
                            tp.pos.y - oy + tmpOff.y,
                            tp.pos.z - oz + tmpOff.z);
            Quat targetRot =
                    new Quat(
                            (float) tp.rot.x, (float) tp.rot.y, (float) tp.rot.z, (float) tp.rot.w);
            float kinDt =
                    tp.poseInterval > 0.005
                            ? (float) Math.min(0.1, tp.poseInterval)
                            : (float) RubbleBodySimulator.DT;
            bi.moveKinematic(ke.joltId, targetPos, targetRot, kinDt);
        }

        Iterator<KinEntry> it = kinByPart.values().iterator();
        while (it.hasNext()) {
            KinEntry ke = it.next();
            if (ke.lastSeenTick != tickCount) {
                bi.removeBody(ke.joltId);
                bi.destroyBody(ke.joltId);
                it.remove();
            }
        }
    }

    private void clearKinematics() {
        for (KinEntry ke : kinByPart.values()) {
            bi.removeBody(ke.joltId);
            bi.destroyBody(ke.joltId);
        }
        kinByPart.clear();
    }

    private void clearTerrainPatches() {
        for (TerrainPatch tp : patches.values()) {
            if (tp.joltId >= 0) {
                bi.removeBody(tp.joltId);
                bi.destroyBody(tp.joltId);
            }
        }
        patches.clear();
        dirtyPatches.clear();
    }

    public void close() {
        for (DynEntry e : dynByBody.values()) {
            bi.removeBody(e.joltId);
            bi.destroyBody(e.joltId);
        }
        dynByBody.clear();
        dynById.clear();
        for (Integer id : shardIds.values())
            if (id != null && id >= 0) {
                bi.removeBody(id);
                bi.destroyBody(id);
            }
        shardIds.clear();
        clearKinematics();
        clearTerrainPatches();
        ps.close();
        jobSystem.close();
        tempAlloc.close();
    }
}
