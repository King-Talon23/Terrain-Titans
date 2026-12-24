package com.kingtalon23.titans.physics;

import com.github.stephengold.joltjni.*;
import com.github.stephengold.joltjni.enumerate.*;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;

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

final class JoltPhysicsWorld {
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
    private static final float CONVEX_RAD = 0.015f;

    private static final AtomicBoolean INIT_ATTEMPTED = new AtomicBoolean(false);
    private static volatile boolean AVAILABLE = false;
    private static volatile String INIT_ERROR = null;

    private static final Map<World, JoltPhysicsWorld> WORLDS = new WeakHashMap<>();

    static boolean isAvailable() {
        ensureInit();
        return AVAILABLE;
    }

    static String initError() {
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

    static void markDirty(@Nullable World w, int bx, int by, int bz) {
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

        KinShapeCache(int blockCount, ShapeRefC shapeRef, Vector3d shapeComOffset) {
            this.blockCount = blockCount;
            this.shapeRef = shapeRef;
            this.shapeComOffset = shapeComOffset;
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

    JoltPhysicsWorld() {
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
        settings.setPenetrationSlop(0.006f);
        settings.setBaumgarte(0.25f);
        settings.setNumVelocitySteps(10);
        settings.setNumPositionSteps(3);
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
                    float hx = sx * 0.5f, hy = sy * 0.5f, hz = sz * 0.5f;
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
                occ, nx, ny, nz, b.gridX0(), b.gridY0(), b.gridZ0(), b.com.x, b.com.y, b.com.z);
    }

    private KinShapeCache getOrBuildPartShape(TitanPart p) {
        KinShapeCache cached = kinShapes.get(p);
        int count = p.blocks.size();
        if (cached != null && cached.blockCount == count) return cached;
        if (count == 0) return null;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (TitanPart.Cell c : p.blocks) {
            int x = c.x(), y = c.y(), z = c.z();
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
            if (z < minZ) minZ = z;
            if (z > maxZ) maxZ = z;
        }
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
                            occ, gnx, gny, gnz, minX, minY, minZ, p.pivot.x, p.pivot.y, p.pivot.z);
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
        KinShapeCache cache = new KinShapeCache(count, gs.shapeRef, gs.comOffset);
        kinShapes.put(p, cache);
        return cache;
    }

    void stepWorld(
            List<DebrisPhysicsManager> activeFalls,
            RubbleBodySimulator.Solid terrainSolid,
            List<TitanPart> kinematicParts) {
        tickCount++;
        Set<RubbleBodySimulator.Body> liveBodies =
                Collections.newSetFromMap(new IdentityHashMap<>());
        List<DynEntry> stepped = new ArrayList<>();

        if (dynByBody.isEmpty() && !activeFalls.isEmpty()) {
            for (DebrisPhysicsManager f : activeFalls) {
                RubbleBodySimulator.Body b0 = f.r.bodies.isEmpty() ? null : f.r.bodies.get(0);
                if (b0 != null) {
                    if (!originSet || Math.abs(b0.x.x - ox) > 256 || Math.abs(b0.x.z - oz) > 256) {
                        clearTerrainPatches();
                        ox = Math.floor(b0.x.x);
                        oy = Math.floor(b0.x.y);
                        oz = Math.floor(b0.x.z);
                        originSet = true;
                    }
                    break;
                }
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
                e.touching = false;
                e.hitKinematic = false;
                e.maxCollision = 0;
                e.maxLanded = 0;
                e.hitOther = null;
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

        if (stepped.isEmpty()) {
            clearKinematics();
            return;
        }

        syncTerrain(terrainSolid, stepped);

        syncKinematics(kinematicParts, stepped);

        Vector3d sampleWorld = new Vector3d();
        Vec3 curV = new Vec3(), curW = new Vec3();
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            b.submerged = 0;
            if (e.owner.liquid == null || b.volumeSamples == null || b.volumeSamples.length == 0)
                continue;
            int wetCount = 0;
            for (Vector3d sp : b.volumeSamples) {
                sampleWorld.set(sp);
                b.q.transform(sampleWorld).add(b.x);
                if (e.owner.liquid.at(
                        (int) Math.floor(sampleWorld.x),
                        (int) Math.floor(sampleWorld.y),
                        (int) Math.floor(sampleWorld.z))) {
                    wetCount++;
                }
            }
            if (wetCount == 0) continue;
            double sub = wetCount / (double) b.volumeSamples.length;
            b.submerged = sub;
            double density = b.mass / Math.max(1.0, b.n);
            double buoyAcc = RubbleBodySimulator.G * (1.35 / Math.max(0.35, density)) * sub;
            bi.getLinearVelocity(e.joltId, curV);
            bi.getAngularVelocity(e.joltId, curW);
            float dragLin = (float) Math.pow(0.84, sub);
            float dragAng = (float) Math.pow(0.80, sub);
            float nvx = curV.getX() * dragLin;
            float nvy = (float) ((curV.getY() + buoyAcc * RubbleBodySimulator.DT) * dragLin);
            float nvz = curV.getZ() * dragLin;
            if (density < 1.35 && nvy > 3.5f) nvy = 3.5f;
            bi.activateBody(e.joltId);
            bi.setLinearVelocity(e.joltId, nvx, nvy, nvz);
            bi.setAngularVelocity(
                    e.joltId, curW.getX() * dragAng, curW.getY() * dragAng, curW.getZ() * dragAng);
        }

        ps.update((float) RubbleBodySimulator.DT, 2, tempAlloc, jobSystem);

        RVec3 jPos = new RVec3();
        Quat jRot = new Quat();
        Vec3 jVel = new Vec3();
        Vec3 jAng = new Vec3();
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
            if (velClamped) bi.setLinearVelocity(e.joltId, vx, vy, vz);

            b.q.set(jRot.getX(), jRot.getY(), jRot.getZ(), jRot.getW()).normalize();
            b.q.transform(e.shapeComOffset, tmpOff);
            b.x.set(
                    jPos.xx() + ox - tmpOff.x,
                    jPos.yy() + oy - tmpOff.y,
                    jPos.zz() + oz - tmpOff.z);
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
            if (e.maxLanded >= 2.6 && b.mass >= 8.0 && !activeFalls.isEmpty()) {
                double secForce = (b.mass / 12.0) * e.maxLanded;
                World fw = activeFalls.get(0).w;
                if (fw != null && secForce >= 5.0) {
                    DestructibleTerrain.handleSecondaryImpact(fw, b.hitAt, e.lastVel, secForce);
                }
            }
        }

        for (DebrisPhysicsManager f : activeFalls) {
            RubbleBodySimulator r = f.r;
            r.time += RubbleBodySimulator.DT;
            boolean slow = true;
            for (RubbleBodySimulator.Joint j : r.joints) slow &= j.open;
            double ok = Math.sqrt(r.scale) * (1 + 2 * Math.max(0, r.time / r.limit - 0.7));
            for (RubbleBodySimulator.Body b : r.bodies) {
                DynEntry e = dynByBody.get(b);
                boolean asleep = e != null && !bi.isActive(e.joltId);
                double linSpd = b.v.length();
                double angSpd = b.w.length();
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
    }

    void stepStandalone(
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
            e.touching = false;
            e.hitKinematic = false;
            e.maxCollision = 0;
            e.maxLanded = 0;
            e.hitOther = null;
            stepped.add(e);
        }
        syncTerrain(terrainSolid, stepped);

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

        ps.update((float) RubbleBodySimulator.DT, 2, tempAlloc, jobSystem);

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
            b.v.set(jVel.getX(), jVel.getY(), jVel.getZ());
            b.w.set(jAng.getX(), jAng.getY(), jAng.getZ());
            b.touching = e.touching;
            b.collision = e.maxCollision;
            b.landed = e.maxLanded;
        }
        r.time += RubbleBodySimulator.DT;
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
        cfg.setFriction(0.68f);
        cfg.setRestitution(0.10f);
        cfg.setLinearDamping(0.08f);
        cfg.setAngularDamping(0.14f);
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

    private void syncTerrain(RubbleBodySimulator.Solid solid, List<DynEntry> stepped) {
        Map<Long, int[]> needed = new HashMap<>();
        for (DynEntry e : stepped) {
            RubbleBodySimulator.Body b = e.body;
            int r = (int) Math.ceil(b.radius) + 3;
            int x0 = ((int) Math.floor(b.x.x) - r) >> PATCH_SHIFT;
            int x1 = ((int) Math.floor(b.x.x) + r) >> PATCH_SHIFT;
            int z0 = ((int) Math.floor(b.x.z) - r) >> PATCH_SHIFT;
            int z1 = ((int) Math.floor(b.x.z) + r) >> PATCH_SHIFT;
            int y0 = Math.max(-64, (int) Math.floor(b.x.y) - r - 6);
            int y1 = Math.min(320, (int) Math.floor(b.x.y) + r + 3);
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

    private void syncKinematics(List<TitanPart> kinematicParts, List<DynEntry> stepped) {
        Vector3d tmpOff = new Vector3d();
        for (TitanPart tp : kinematicParts) {
            double kRad = Math.max(2.5, Math.cbrt(tp.blocks.size()) * 1.15);
            boolean near = false;
            for (DynEntry e : stepped) {
                double reach = e.body.radius + kRad + 3.0;
                if (e.body.x.distanceSquared(tp.pos) <= reach * reach) {
                    near = true;
                    break;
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
                tp.previousRot.transform(shape.shapeComOffset, tmpOff);
                BodyCreationSettings cfg =
                        new BodyCreationSettings(
                                shape.shapeRef.getPtr(),
                                tp.previousPos.x - ox + tmpOff.x,
                                tp.previousPos.y - oy + tmpOff.y,
                                tp.previousPos.z - oz + tmpOff.z,
                                (float) tp.previousRot.x,
                                (float) tp.previousRot.y,
                                (float) tp.previousRot.z,
                                (float) tp.previousRot.w,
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
            bi.moveKinematic(ke.joltId, targetPos, targetRot, (float) RubbleBodySimulator.DT);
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

    void close() {
        for (DynEntry e : dynByBody.values()) {
            bi.removeBody(e.joltId);
            bi.destroyBody(e.joltId);
        }
        dynByBody.clear();
        dynById.clear();
        clearKinematics();
        clearTerrainPatches();
        ps.close();
        jobSystem.close();
        tempAlloc.close();
    }
}
