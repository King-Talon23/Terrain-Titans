package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.OverhangCollapseTracker.*;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

public final class TerrainImpactHandler {
    public static final int NONE = 0, WOOD = 1, LEAF = 2, BUSH = 3, MADE = 4, LAND = 5;

    static double n(String k, double d) {
        return BurrowController.rule("ram", k, d);
    }

    static int[] skin(
            List<TitanPart.Cell> blocks,
            int most,
            java.util.function.IntPredicate hard,
            java.util.Random rng) {
        int mx = 0, my = 0, mz = 0;
        for (TitanPart.Cell c : blocks) {
            mx = Math.max(mx, c.x());
            my = Math.max(my, c.y());
            mz = Math.max(mz, c.z());
        }
        int X = mx + 3, Y = my + 3, Z = mz + 3;
        java.util.BitSet full = new java.util.BitSet(X * Y * Z);
        for (TitanPart.Cell c : blocks)
            if (c.filler() == 0 && hard.test(c.id()))
                full.set(((c.y() + 1) * Z + c.z() + 1) * X + c.x() + 1);
        int[] out = new int[1024];
        int n = 0;
        for (int i = full.nextSetBit(0); i >= 0; i = full.nextSetBit(i + 1)) {
            if (full.get(i - 1)
                    && full.get(i + 1)
                    && full.get(i - X)
                    && full.get(i + X)
                    && full.get(i - X * Z)
                    && full.get(i + X * Z)) continue;
            if (n == out.length) out = Arrays.copyOf(out, 2 * n);
            out[n++] = i;
        }
        if (n > most) {
            for (int i = 0; i < most; i++) {
                int j = i + rng.nextInt(n - i), t = out[i];
                out[i] = out[j];
                out[j] = t;
            }
            n = most;
        }
        int[] at = new int[3 * n];
        for (int i = 0; i < n; i++) {
            at[3 * i] = out[i] % X - 1;
            at[3 * i + 1] = out[i] / (X * Z) - 1;
            at[3 * i + 2] = out[i] / X % Z - 1;
        }
        return at;
    }

    static List<int[]> bite(
            Vector3d at,
            Vector3d way,
            double r,
            double low,
            FootstepCrushHandler.Land w,
            long seed) {
        TitanShape.Noise rough = new TitanShape.Noise(TitanShape.Noise.mix(seed));
        Vector3d mid = new Vector3d(at).fma(0.35 * r, way);
        List<int[]> out = new ArrayList<>();
        int R = (int) Math.ceil(1.5 * r),
                cx = (int) Math.floor(mid.x),
                cy = (int) Math.floor(mid.y),
                cz = (int) Math.floor(mid.z);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++)
                for (int y = Math.max(cy - R, (int) Math.ceil(low)); y <= cy + R; y++) {
                    double dx = x + 0.5 - mid.x,
                            dy = y + 0.5 - mid.y,
                            dz = z + 0.5 - mid.z,
                            along = dx * way.x + dy * way.y + dz * way.z;
                    double q =
                            Math.sqrt(
                                            Math.max(
                                                    0,
                                                    dx * dx
                                                            + dy * dy
                                                            + dz * dz
                                                            - 0.35 * along * along))
                                    / r;
                    if (q > 1.35 || q > 0.75 + 0.6 * rough.value(x * 0.45, y * 0.45, z * 0.45))
                        continue;
                    int id = w.id(x, y, z);
                    if (id > 0 && w.breaks(x, y, z, id)) out.add(new int[] {x, y, z, id});
                }
        return out;
    }

    private static volatile byte[] sorts = new byte[0];

    public static int sort(int id) {
        if (id <= 0) return NONE;
        byte[] l = sorts;
        if (id >= l.length) sorts = l = Arrays.copyOf(l, Math.max(id + 1, 2 * l.length + 256));
        if (l[id] != 0) return l[id] - 1;
        int s = sort(TitanEngine.blockName(id), TitanEngine.isSolid(id));
        l[id] = (byte) (s + 1);
        return s;
    }

    static int sort(String name, boolean solid) {
        if (name.startsWith("Wood_")
                && (name.contains("Trunk") || name.contains("Branch") || name.contains("Roots")))
            return WOOD;
        if (!name.startsWith("Soil_") && name.contains("Leaves")) return LEAF;
        if (BurrowController.bush(name)) return BUSH;
        return SkyAtmosphereAdapter.made(name)
                ? MADE
                : solid && !name.startsWith("Plant_") ? LAND : NONE;
    }

    private static final class Feel {
        @Nullable volatile int[] skin;
        boolean asked, known;
        final Vector3d pos = new Vector3d();
        final Quaterniond rot = new Quaterniond();
        double far, bend, liftX, liftZ;
    }

    static final Map<TitanPart, Feel> feels = new WeakHashMap<>();

    static final class Meets {
        long cascadeStart;
        int cascadeCount;
        final Map<Long, int[]> wood = new LinkedHashMap<>();
        final List<int[]> soft = new ArrayList<>();

        record HitSpot(Vector3d at, Vector3d by, boolean hard) {}

        final List<HitSpot> madeHits = new ArrayList<>();
        @Nullable Vector3d land;
        final Vector3d landBy = new Vector3d(), woodBy = new Vector3d(), woodAt = new Vector3d();
        boolean landBlow, asked, wallHit;
        @Nullable Object felling;
        @Nullable TitanAttack a;
        int bites;
        double bitAt = -9, pillarAt = -9, knockedAt = -9, colossalAt = -9, heardAt = -9, toldAt;
        final Set<Long> tried = new HashSet<>();
        int trees, leaves, houses, rocks, fell;
        double dearest;

        boolean any() {
            return !wood.isEmpty() || !soft.isEmpty() || !madeHits.isEmpty() || land != null;
        }
    }

    static final Map<TitanPart, Meets> all = new WeakHashMap<>();

    static double now() {
        return TitanEngine.ticks / 30.0;
    }

    static boolean off() {
        return !FootstepCrushHandler.on || n("on", 1) == 0;
    }

    public static void avoid(TitanPart part, double dt) {
        if (part.parent == null || part.sole != null) return;
        TitanPart root = TitanEngine.root(part);
        TitanBody body = root.walker;
        if (body == null || body.rock == null || body.asleep()) return;
        String n = part.name.substring(part.name.lastIndexOf('.') + 1);
        if (n.endsWith("_foot")
                || (n.startsWith("leg_") && (n.endsWith("_lower") || n.endsWith("_upper")))) return;
        Feel f = feels.computeIfAbsent(part, k -> new Feel());
        int[] shell = f.skin;
        if (shell == null) {
            if (!f.asked && !part.blocks.isEmpty()) {
                f.asked = true;
                List<TitanPart.Cell> of = part.blocks;
                long seed = TitanEngine.rng.nextLong();
                CompletableFuture.runAsync(() ->
                                f.skin =
                                        skin(
                                                of,
                                                1200,
                                                TitanEngine::isSolid,
                                                new java.util.Random(seed)))
                        .exceptionally(e -> {
                            f.skin = new int[0];
                            return null;
                        });
            }
            return;
        }
        if (shell.length < 3) return;
        TitanAttack strike = root.fight == null ? null : root.fight.strikes();
        boolean strikingWithPart = strike != null && strike.uses(part.name);
        double best = 0;
        int cost = Integer.MAX_VALUE;
        Vector3d pt = new Vector3d();
        Quaterniond trial = new Quaterniond();
        int step = 3 * Math.max(1, shell.length / 72);
        if (!strikingWithPart) {
            for (int i = 0; i < 5; i++) {
                double angle = (i % 2 == 0 ? -1 : 1) * ((i + 1) / 2) * 0.28;
                trial.set(part.rot).rotateY(angle);
                int hits = 0;
                for (int j = 0; j < shell.length; j += step) {
                    trial.transform(
                                    pt.set(shell[j] + 0.5, shell[j + 1] + 0.5, shell[j + 2] + 0.5)
                                            .sub(part.pivot))
                            .add(part.pos);
                    int x = (int) Math.floor(pt.x),
                            y = (int) Math.floor(pt.y),
                            z = (int) Math.floor(pt.z);
                    if (!body.rock.obstacle(x, y, z)) continue;
                    hits++;
                    double dx = pt.x - part.pos.x, dz = pt.z - part.pos.z;
                    if (i == 0
                            && body.heavyCrusher()
                            && dx * dx + dz * dz > 1
                            && y > body.groundY() + 1
                            && body.rock.at(x, y + 5, z) == 0) body.rock.push(x, y, z, dx, dz);
                }
                if (hits < cost) {
                    cost = hits;
                    best = angle;
                }
                if (cost == 0) break;
            }
        }
        f.bend += KinematicRig.clamp(best - f.bend, -dt * 2.5, dt * 2.5);
        part.rot.rotateY(f.bend);

        double bestX = 0, bestZ = 0;
        if (!strikingWithPart) {
            boolean lowHangingArm = body.upright() && part.name.contains(".arm_");
            int armMargin = lowHangingArm ? 1 : 0;
            int maxGroundY = (int) Math.ceil(body.groundY() + 3.0 * body.scale) + armMargin;
            int baseGroundHits = 0;
            for (int j = 0; j < shell.length; j += step) {
                part.rot
                        .transform(
                                pt.set(shell[j] + 0.5, shell[j + 1] + 0.5, shell[j + 2] + 0.5)
                                        .sub(part.pivot))
                        .add(part.pos);
                int x = (int) Math.floor(pt.x),
                        y = (int) Math.floor(pt.y) - armMargin,
                        z = (int) Math.floor(pt.z);
                if (y <= maxGroundY && body.rock.at(x, y, z) == 1 && body.rock.at(x, y + 2, z) == 0)
                    baseGroundHits++;
            }
            if (baseGroundHits > 0) {
                int bestG = baseGroundHits;
                double[][] candidates = {
                    {-0.22, 0},
                    {0.22, 0},
                    {-0.42, 0},
                    {0.42, 0},
                    {0, -0.22},
                    {0, 0.22},
                    {0, -0.42},
                    {0, 0.42}
                };
                for (double[] cand : candidates) {
                    trial.set(part.rot).rotateX(cand[0]).rotateZ(cand[1]);
                    int gHits = 0;
                    for (int j = 0; j < shell.length; j += step) {
                        trial.transform(
                                        pt.set(
                                                        shell[j] + 0.5,
                                                        shell[j + 1] + 0.5,
                                                        shell[j + 2] + 0.5)
                                                .sub(part.pivot))
                                .add(part.pos);
                        int x = (int) Math.floor(pt.x),
                                y = (int) Math.floor(pt.y) - armMargin,
                                z = (int) Math.floor(pt.z);
                        if (y <= maxGroundY
                                && body.rock.at(x, y, z) == 1
                                && body.rock.at(x, y + 2, z) == 0) gHits++;
                    }
                    if (gHits < bestG) {
                        bestG = gHits;
                        bestX = cand[0];
                        bestZ = cand[1];
                        if (bestG == 0) break;
                    }
                }
            }
        }
        f.liftX += KinematicRig.clamp(bestX - f.liftX, -dt * 3.2, dt * 3.2);
        f.liftZ += KinematicRig.clamp(bestZ - f.liftZ, -dt * 3.2, dt * 3.2);
        if (Math.abs(f.liftX) > 1e-4 || Math.abs(f.liftZ) > 1e-4) {
            part.rot.rotateX(f.liftX).rotateZ(f.liftZ);
        }
    }

    static void tick(World w) {
        if (off()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Vector3d a = new Vector3d(), b = new Vector3d(), v = new Vector3d();
        int budget = (int) n("looks", 2400);
        boolean made = false;
        for (TitanPart p : TitanEngine.parts) {
            TitanPart root = p;
            boolean falls = p.state == TitanPart.State.FALLING;
            if (falls) {
                if (p.grid == null
                        || p.blocks.size() < 60
                        || p.name.startsWith("felled")
                        || p.name.startsWith("snapped")
                        || p.name.startsWith("broken")) continue;
            } else {
                if (p.grid == null
                        || p.state != TitanPart.State.HOVER && p.state != TitanPart.State.ATTACHED)
                    continue;
                root = TitanEngine.root(p);
                if (root.walker == null
                        || root.waking != null
                        || root.walker.asleep()
                        || (root.walker.shape != null
                                && root.walker.shape.kind == TitanSpecies.SLOTH)) continue;
            }
            Feel f = feels.computeIfAbsent(p, k -> new Feel());
            int[] skin = f.skin;
            if (skin == null) {
                if (!f.asked && !made) {
                    f.asked = made = true;
                    List<TitanPart.Cell> of = p.blocks;
                    long seed = TitanEngine.rng.nextLong();
                    CompletableFuture.runAsync(() ->
                                    f.skin =
                                            skin(
                                                    of,
                                                    3000,
                                                    i ->
                                                            DebrisSnapshotManager.sort(i)
                                                                    == DebrisSnapshotManager.ROCK,
                                                    new java.util.Random(seed)))
                            .exceptionally(e -> {
                                TitanEngine.log("RAM: the skin of a part failed: " + e);
                                f.skin = new int[0];
                                return null;
                            });
                }
                continue;
            }
            if (skin.length == 0) continue;
            if (!f.known) {
                f.known = true;
                f.pos.set(p.pos);
                f.rot.set(p.rot);
                for (int i = 0; i + 2 < skin.length; i += 3)
                    f.far =
                            Math.max(
                                    f.far,
                                    p.pivot.distance(
                                            skin[i] + 0.5, skin[i + 1] + 0.5, skin[i + 2] + 0.5));
                continue;
            }
            double
                    dot =
                            f.rot.x * p.rot.x
                                    + f.rot.y * p.rot.y
                                    + f.rot.z * p.rot.z
                                    + f.rot.w * p.rot.w,
                    moved =
                            f.pos.distance(p.pos)
                                    + 2
                                            * Math.sqrt(Math.max(0, 1 - Math.min(1, dot * dot)))
                                            * f.far;
            if (moved < 0.012) continue;
            TitanBody k = falls ? null : root.walker;
            TitanAttack strike = falls || root.fight == null ? null : root.fight.strikes();
            if (moved > 12 || k instanceof SerpentBody && strike == null) {
                f.pos.set(p.pos);
                f.rot.set(p.rot);
                continue;
            }
            double
                    s =
                            k != null
                                    ? k.scale
                                    : KinematicRig.clamp(Math.cbrt(p.blocks.size()) / 16, 0.3, 2.5),
                    q = Math.sqrt(s),
                    lead = n("lead", 6),
                    most = n("leadMost", 2.6) * q;
            boolean uses = strike != null && strike.uses(p.name);
            int looks =
                    (int)
                            KinematicRig.clamp(
                                    n("few", 10) + n("more", 70) * Math.max(1, s) * moved,
                                    10,
                                    (uses ? 120 : 60) * Math.max(1, s));
            Meets m = null;
            for (int i = 0; i < looks && budget-- > 0; i++) {
                int j = 3 * TitanEngine.rng.nextInt(skin.length / 3);
                a.set(skin[j] + 0.5, skin[j + 1] + 0.5, skin[j + 2] + 0.5).sub(p.pivot);
                b.set(a);
                p.rot.transform(a).add(p.pos);
                f.rot.transform(b).add(f.pos);
                v.set(a).sub(b);
                double fast = v.length();
                if (fast < 0.008) continue;
                double u =
                        uses
                                ? (fast > 1.2 ? 1.0 - (i % 3) * 0.45 : 1.0)
                                : 1.0
                                        + Math.min(0.45, (0.30 * q) / Math.max(0.06, fast))
                                                * TitanEngine.rng.nextDouble();
                b.fma(u, v);
                int x = (int) Math.floor(b.x), y = (int) Math.floor(b.y), z = (int) Math.floor(b.z);
                if (!eye.at(x, y, z)) continue;
                int id = eye.blocks.get(x, y, z), sort = sort(id);
                if (sort == NONE) continue;
                if (!falls && sort == MADE) continue;
                String hitName = TitanEngine.blockName(id);
                if (!falls
                        && (hitName.contains("Sandstone")
                                || hitName.contains("Brick")
                                || hitName.contains("Plank"))) continue;
                if (k != null
                        && k.rock != null
                        && BreakMaterial.of(id) == BreakMaterial.ICE
                        && (k.rock.wet(x, y - 1, z) || k.rock.wet(x, y - 2, z))) continue;
                boolean blow = falls || strike != null && (uses || fast > 0.5 * q);
                if (!blow
                        && (hitName.contains("Snow") || BreakMaterial.of(id) == BreakMaterial.SNOW))
                    continue;
                double impactForce =
                        FootstepCrushHandler.impactForce(root, k, root.className, fast * 30.0);
                if (!blow && k.shape != null && k.shape.kind == TitanSpecies.SLOTH) continue;
                if (!blow
                        && (sort == LAND
                                || sort == MADE
                                || (sort == WOOD && !"brute".equals(k.shape.cls)))) {
                    boolean sheer =
                            sort == LAND
                                    && k.rock != null
                                    && k.rock.at(
                                                    x,
                                                    Math.max(
                                                            y + 6,
                                                            (int)
                                                                    Math.ceil(
                                                                            k.groundY()
                                                                                    + k.shape.height
                                                                                    + 4)),
                                                    z)
                                            == 1;
                    if (!GroundPhysics.canBreakOnContact(k.heavyCrusher(), false, sheer)) continue;
                }
                boolean landHit =
                        !falls
                                && blow
                                && sort == LAND
                                && fast
                                        >= n("hard", 0.22)
                                                * q
                                                * BreakMaterial.of(id).speed
                                                / BreakMaterial.STONE.speed
                                && b.y >= k.groundY() - 2.0;
                boolean pillarHit =
                        !falls
                                && impactForce >= 12.0
                                && fast >= n("push", 0.08) * q
                                && b.y >= k.groundY() + 3.0;
                if (sort == LAND && !landHit && !pillarHit) continue;
                if (m == null) m = all.computeIfAbsent(root, r -> new Meets());
                switch (sort) {
                    case WOOD -> {
                        if (!blow && impactForce < 10.0) continue;
                        if (m.wood.size() >= 600) continue;
                        if (m.wood.isEmpty()) m.woodBy.zero();
                        m.wood.putIfAbsent(TitanShape.key(x, y, z), new int[] {x, y, z, id});
                        m.woodBy.add(v.x, 0, v.z);
                        m.woodAt.set(p.pos);
                    }
                    case LEAF, BUSH -> {
                        if ((blow || impactForce >= 1.8) && fast > 0.02 && m.soft.size() < 160)
                            m.soft.add(new int[] {x, y, z, id});
                    }
                    case MADE -> {
                        int cap = blow ? 4 : 2;
                        boolean nearExisting = false;
                        for (int hi = 0; hi < m.madeHits.size(); hi++) {
                            Meets.HitSpot hs = m.madeHits.get(hi);
                            if (hs.at().distanceSquared(b) < 30.0) {
                                if (blow && !hs.hard())
                                    m.madeHits.set(
                                            hi,
                                            new Meets.HitSpot(
                                                    new Vector3d(b), new Vector3d(v), true));
                                nearExisting = true;
                                break;
                            }
                        }
                        if (!nearExisting && m.madeHits.size() < cap)
                            m.madeHits.add(
                                    new Meets.HitSpot(new Vector3d(b), new Vector3d(v), blow));
                    }
                    default -> {
                        boolean wall = uses && landHit && u <= 1 && b.y > k.groundY() + 6 * q;
                        if (m.land == null
                                || landHit && !m.landBlow
                                || wall && (!m.wallHit || b.y > m.land.y)) {
                            m.land = new Vector3d(b);
                            m.landBy.set(v);
                            m.landBlow = landHit;
                            m.wallHit = wall;
                        }
                    }
                }
            }
            f.pos.set(p.pos);
            f.rot.set(p.rot);
            if (m != null && m.any() && !m.asked) {
                m.asked = true;
                TitanPart who = root;
                Meets it = m;
                SafeExecutor.on(
                        w,
                        () -> {
                            it.asked = false;
                            acts(w, who, it, s, strike);
                        });
            }
        }
    }

    public static void clear() {
        hanging.clear();
        leafSweeps.clear();
        all.clear();
        feels.clear();
    }

    private static void acts(World w, TitanPart root, Meets m, double s, @Nullable TitanAttack a) {
        long t0 = System.nanoTime();
        Store<EntityStore> es = w.getEntityStore().getStore();
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        if (!m.soft.isEmpty()) {
            List<int[]> l = new ArrayList<>(m.soft), cleared = new ArrayList<>();
            m.soft.clear();
            int shown = 0;
            boolean spawn = TitanCombatController.nearSpawn(w, at(l.get(0)));
            Set<Long> hit = new HashSet<>();
            for (int[] c : l) {
                if (spawn) break;
                for (int i = 0; i < 7; i++) {
                    int x = c[0] + (i == 1 ? 1 : i == 2 ? -1 : 0),
                            y = c[1] + (i == 3 ? 1 : i == 4 ? -1 : 0),
                            z = c[2] + (i == 5 ? 1 : i == 6 ? -1 : 0);
                    if (!hit.add(TitanShape.key(x, y, z))) continue;
                    int id = i == 0 ? c[3] : land.id(x, y, z);
                    if (i > 0 && sort(id) != LEAF) continue;
                    if (!land.breaks(x, y, z, id)
                            || !BlockReleaseQueue.set(
                                    w, x, y, z, id, 0, 0, 0, BlockReleaseQueue.SILENT)) continue;
                    m.leaves++;
                    cleared.add(new int[] {x, y, z, id});
                    if (shown++ < 3)
                        SleepingTitanManager.dust(
                                es,
                                "leaves",
                                new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                                Math.sqrt(s),
                                TitanEngine.blockName(id));
                }
            }
            if (!cleared.isEmpty()) decayLeaves(w, cleared);
            if (shown > 4 && now() - m.heardAt > 0.6) {
                m.heardAt = now();
                SleepingTitanManager.hear(es, "biteWood", at(l.get(0)), 0.45);
            }
        }
        if (!m.wood.isEmpty() && !BurrowController.felling(m.felling)) {
            List<int[]> l = new ArrayList<>(m.wood.values()), logs = new ArrayList<>();
            m.wood.clear();
            if (!TitanCombatController.nearSpawn(w, at(l.get(0)))) {
                for (int[] c : l)
                    if (DebrisSettlementHandler.lies(w, c[0], c[1], c[2])) logs.add(c);
                l.removeAll(logs);
                for (int[] c : logs)
                    if (land.breaks(c[0], c[1], c[2], c[3]))
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                c[3],
                                0,
                                0,
                                0,
                                m.leaves++ % 9 == 0 ? 0 : BlockReleaseQueue.SILENT);
                Vector3d way =
                        m.woodBy.lengthSquared() < 1e-6 ? null : new Vector3d(m.woodBy).normalize();
                if (!l.isEmpty()) {
                    if ((a != null || s >= 1.35)
                            && now() - m.colossalAt > (a != null ? 0.15 : 0.40)) {
                        for (int ci = 0; ci < l.size(); ci += Math.max(1, l.size() / 4)) {
                            int[] wc = l.get(ci);
                            if (isColossalWood(land, wc[0], wc[1], wc[2])) {
                                m.colossalAt = now();
                                shatterColossalWood(
                                        w,
                                        root,
                                        m,
                                        at(wc),
                                        way,
                                        (a != null ? 8.5 : 6.5) * s,
                                        s,
                                        land);
                                break;
                            }
                        }
                    }
                    m.felling =
                            BurrowController.fells(
                                    w,
                                    root,
                                    s,
                                    l,
                                    new Vector3d(m.woodAt),
                                    way,
                                    (int) n("trees", 12),
                                    t -> m.trees += t);
                }
            }
        }
        if (!m.madeHits.isEmpty()) {
            List<Meets.HitSpot> spots = new ArrayList<>(m.madeHits);
            m.madeHits.clear();
            for (Meets.HitSpot hs : spots) {
                smash(
                        w,
                        root,
                        m,
                        hs.at(),
                        new Vector3d(hs.by()),
                        (n("wide", 2.4) + 1.1 * s) * (hs.hard() ? n("blow", 2.2) : 1),
                        s,
                        hs.hard(),
                        land);
            }
        }
        if (m.land != null) {
            Vector3d at = m.land;
            boolean blow = m.landBlow;
            boolean wall = m.wallHit;
            m.land = null;
            m.landBlow = false;
            m.wallHit = false;
            if (a != m.a) {
                m.a = a;
                m.bites = 0;
            }
            boolean toppled =
                    !wall
                            && now() - m.pillarAt > 0.35
                            && topplePillar(w, root, m, at, new Vector3d(m.landBy), s, land);
            if (!toppled
                    && (blow
                            ? (m.bites < n("bites", 3) && now() - m.bitAt > 0.25)
                            : (now() - m.bitAt > 0.18)))
                bites(w, root, m, at, new Vector3d(m.landBy), s, land, false, wall);
        }
        m.dearest = Math.max(m.dearest, (System.nanoTime() - t0) / 1e6);
        if (now() - m.toldAt > 10 && m.trees + m.houses + m.rocks > 0) {
            m.toldAt = now();
            TitanEngine.log(
                    String.format(
                            "RAM %s: %d trees pushed over, %d leaves and logs brushed off, %d"
                                    + " blocks of houses, %d of rock, %d pieces broke off | dearest"
                                    + " tick %.2f ms",
                            root.name, m.trees, m.leaves, m.houses, m.rocks, m.fell, m.dearest));
            m.trees = m.leaves = m.houses = m.rocks = m.fell = 0;
            m.dearest = 0;
        }
    }

    static Vector3d at(int[] c) {
        return new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
    }

    static void smash(
            World w,
            TitanPart root,
            Meets m,
            Vector3d at,
            Vector3d by,
            double r,
            double s,
            boolean hard,
            FootstepCrushHandler.Live land) {
        if (TitanCombatController.nearSpawn(w, at)) return;
        BurrowController.Put put = PlayerClaimTracker.put(w);
        TitanShape.Noise rough = new TitanShape.Noise(TitanEngine.rng.nextInt());
        List<int[]> l = new ArrayList<>();
        int R = (int) Math.ceil(1.2 * r),
                cx = (int) Math.floor(at.x),
                cy = (int) Math.floor(at.y),
                cz = (int) Math.floor(at.z);
        for (int x = cx - R; x <= cx + R; x++)
            for (int y = cy - R; y <= cy + R; y++)
                for (int z = cz - R; z <= cz + R; z++) {
                    if (at.distance(x + 0.5, y + 0.5, z + 0.5)
                            > r * (0.85 + 0.35 * rough.value(x * 0.6, y * 0.6, z * 0.6))) continue;
                    int id = land.id(x, y, z);
                    if (id > 0
                            && (sort(id) == MADE || put.at(x, y, z, id))
                            && land.breaks(x, y, z, id)) l.add(new int[] {x, y, z, id});
                }
        if (l.isEmpty()) return;
        m.houses += l.size();
        double q = Math.sqrt(s);
        Vector3d v = new Vector3d(by).mul(30 * (hard ? 1.15 : 0.75));
        if (v.lengthSquared() < 9 && hard) {
            v.set(at.x - root.pos.x, 0, at.z - root.pos.z);
            if (v.lengthSquared() < 1e-4) v.set(1, 0, 0);
            v.normalize(16 * q);
        }
        if (v.length() > 32 * q) v.normalize(32 * q);
        v.y = Math.max(v.y, hard ? 4.5 : 2) + 2.5 * q;
        boolean flies = l.size() >= 8 && now() - m.knockedAt > (hard ? 0.06 : 0.25);
        if (flies) m.knockedAt = now();
        breaks(w, root, l, v, s, flies ? (int) n("piece", 420) : 0, m);
        Set<Long> gone = new HashSet<>();
        for (int[] c : l) gone.add(TitanShape.key(c[0], c[1], c[2]));
        Hang.Is is = built(w);
        int maxGroundY =
                root != null && root.walker != null
                        ? (int) Math.floor(root.walker.groundY()) + 8
                        : Integer.MAX_VALUE;
        hanging.add(
                new Loose(
                        w,
                        root,
                        s,
                        new Hang(
                                l,
                                (x, y, z) ->
                                        gone.contains(TitanShape.key(x, y, z))
                                                ? NONE
                                                : is.sort(x, y, z),
                                (int) n("hangs", 28000),
                                maxGroundY)));
    }

    static void chainTree(
            World w,
            TitanPart root,
            String source,
            int x,
            int y,
            int z,
            int id,
            double dx,
            double dz,
            double speed) {
        if (off()
                || root.state != TitanPart.State.HOVER
                || root.walker == null
                || DebrisSnapshotManager.live() >= 12) return;
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        Vector3d hit = new Vector3d(x + 0.5, y + 0.5, z + 0.5);
        if (land.id(x, y, z) != id
                || !land.breaks(x, y, z, id)
                || TitanCombatController.nearSpawn(w, hit)) return;
        Meets m = all.computeIfAbsent(root, r -> new Meets());
        if (TitanEngine.ticks - m.cascadeStart > 600) {
            m.cascadeStart = TitanEngine.ticks;
            m.cascadeCount = 0;
        }
        if (m.cascadeCount >= 12) return;
        m.cascadeCount++;
        BurrowController.fells(
                w,
                root,
                root.walker.scale,
                List.of(new int[] {x, y, z, id}),
                hit,
                new Vector3d(dx, 0, dz),
                1,
                count -> {
                    m.trees += count;
                    TitanEngine.log(
                            "TREE CONTACT "
                                    + source
                                    + " against trunk "
                                    + TitanEngine.formatVector(hit)
                                    + " speed="
                                    + Math.round(speed)
                                    + " felled="
                                    + count);
                });
    }

    public static void press(World w, TitanPart root, int x, int y, int z, double dx, double dz) {
        TitanBody body = root.walker;
        if (off() || body == null || root.state != TitanPart.State.HOVER) return;
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        int id = land.id(x, y, z);
        if (!body.heavyCrusher() && (sort(id) != WOOD || !"brute".equals(body.shape.cls))) return;
        if (!land.breaks(x, y, z, id)) return;
        Vector3d at = new Vector3d(x + 0.5, y + 0.5, z + 0.5);
        if (TitanCombatController.nearSpawn(w, at)) return;
        Meets m = all.computeIfAbsent(root, r -> new Meets());
        if (sort(id) == WOOD) {
            m.wood.putIfAbsent(TitanShape.key(x, y, z), new int[] {x, y, z, id});
            m.woodBy.set(dx, 0, dz);
            m.woodAt.set(at);
            acts(w, root, m, body.scale, null);
        } else if (land.loose(id) && sort(id) == LAND && now() - m.bitAt > 0.18) {
            bites(w, root, m, at, new Vector3d(dx, 0, dz), body.scale, land, true, false);
        }
    }

    private static void bites(
            World w,
            TitanPart root,
            Meets m,
            Vector3d at,
            Vector3d by,
            double s,
            FootstepCrushHandler.Live land,
            boolean walking,
            boolean wall) {
        if (TitanCombatController.nearSpawn(w, at)) return;
        TitanBody k = root.walker;
        Vector3d way = new Vector3d(by).normalize();
        double q = Math.sqrt(s),
                r = n("bite", 3) * Math.pow(s, 0.8) * (k != null && k.hollow() ? 0.6 : 1),
                low = (k == null ? at.y - r : k.groundY() - Math.min(4.0, 1.8 * s));
        Vector3d normal = new Vector3d(root.pos.x - at.x, 0, root.pos.z - at.z);
        if (wall && normal.lengthSquared() > 1) {
            normal.normalize();
            r *= 1.5;
            way.set(normal).negate();
        } else wall = false;
        List<int[]> l = bite(at, way, r, low, land, TitanEngine.rng.nextLong());
        if (wall) l.removeIf(c -> sort(c[3]) != LAND);
        if (!walking) {
            double speed =
                    by.length()
                            * BreakMaterial.STONE.speed
                            / (q * Math.max(0.001, n("hard", 0.22)));
            l.removeIf(c -> sort(c[3]) == LAND && !BreakMaterial.of(c[3]).fails(speed));
        }
        if (walking) l.removeIf(c -> !land.loose(c[3]) || sort(c[3]) != LAND);
        if (l.size() < (walking ? 1 : 8)) return;
        m.bitAt = now();
        m.bites++;
        SleepingTitanManager.effect(
                w.getEntityStore().getStore(),
                "slam",
                new Vector3d(at),
                0.5,
                s,
                root.name,
                root.className,
                0.6,
                root);
        Vector3d v = new Vector3d(way).mul(-3.5 * q);
        v.y = 4 * q;
        if (wall) {
            v.set(normal).mul(16 * q);
            v.y = 7 * q;
            TitanEngine.log(
                    "WALL STRIKE "
                            + root.name
                            + " at "
                            + TitanEngine.formatVector(at)
                            + " blocks="
                            + l.size());
        }
        List<int[]> trees = new ArrayList<>();
        Set<Long> gone = new HashSet<>();
        for (int[] c : l) gone.add(TitanShape.key(c[0], c[1], c[2]));
        for (int[] c : l) {
            int id =
                    gone.contains(TitanShape.key(c[0], c[1] + 1, c[2]))
                            ? 0
                            : land.id(c[0], c[1] + 1, c[2]);
            if (id <= 0) continue;
            if (sort(id) == WOOD) trees.add(new int[] {c[0], c[1] + 1, c[2], id});
            else if (!TitanEngine.isSolid(id) && land.breaks(c[0], c[1] + 1, c[2], id))
                BlockReleaseQueue.set(
                        w, c[0], c[1] + 1, c[2], id, 0, 0, 0, BlockReleaseQueue.SILENT);
        }
        l.removeIf(c -> sort(c[3]) == WOOD && trees.add(c));
        if (l.isEmpty()) return;
        m.rocks += l.size();
        breaks(w, root, l, v, s, (int) (n("rock", 1200) * KinematicRig.clamp(s, 0.6, 1.6)), m);
        toppleAbove(w, root, m, l, gone, way, s, land);
        if (!trees.isEmpty())
            BurrowController.fells(w, root, s, trees, new Vector3d(at), null, 6, t -> m.trees += t);
    }

    private static boolean topplePillar(
            World w,
            TitanPart root,
            Meets m,
            Vector3d at,
            Vector3d by,
            double s,
            FootstepCrushHandler.Live land) {
        if (TitanCombatController.nearSpawn(w, at)
                || DebrisSnapshotManager.live() >= n("falling", 16)) return false;
        int hx = (int) Math.floor(at.x), hy = (int) Math.floor(at.y), hz = (int) Math.floor(at.z);
        long region = TitanShape.key(hx >> 2, hy >> 2, hz >> 2);
        if (m.tried.size() > 128) m.tried.clear();
        if (m.tried.contains(region)) return false;
        int[] start = null;
        for (int dy = 0; dy <= 2 && start == null; dy++)
            for (int dx = -1; dx <= 1 && start == null; dx++)
                for (int dz = -1; dz <= 1 && start == null; dz++) {
                    int x = hx + dx, y = hy + dy, z = hz + dz;
                    if (DebrisSnapshotManager.pending(w, x, y, z)) continue;
                    int id = land.id(x, y, z), o = sort(id);
                    if ((o == LAND || o == MADE) && land.breaks(x, y, z, id))
                        start = new int[] {x, y, z, id};
                }
        if (start == null) return false;
        int cutY = start[1];
        long until = System.nanoTime() + 2_000_000L;
        List<int[]> cells =
                collectAbove(
                        w,
                        start[0],
                        start[1],
                        start[2],
                        cutY,
                        Set.of(),
                        new HashSet<>(),
                        land,
                        until);
        if (cells == null) {
            m.tried.add(region);
            return false;
        }
        return launchTopple(w, root, m, cells, cutY, by, s);
    }

    private static void toppleAbove(
            World w,
            TitanPart root,
            Meets m,
            List<int[]> hole,
            Set<Long> gone,
            Vector3d way,
            double s,
            FootstepCrushHandler.Live land) {
        if (DebrisSnapshotManager.live() >= n("falling", 16)) return;
        int topY = Integer.MIN_VALUE;
        for (int[] c : hole) topY = Math.max(topY, c[1]);
        Set<Long> failed = new HashSet<>();
        long until = System.nanoTime() + 2_000_000L;
        for (int[] c : hole) {
            if (System.nanoTime() > until) return;
            if (c[1] < topY - 2) continue;
            int ax = c[0], ay = c[1] + 1, az = c[2];
            long k = TitanShape.key(ax, ay, az);
            if (gone.contains(k)
                    || failed.contains(k)
                    || DebrisSnapshotManager.pending(w, ax, ay, az)) continue;
            int id = land.id(ax, ay, az), o = sort(id);
            if (o != LAND && o != MADE) continue;
            List<int[]> cells = collectAbove(w, ax, ay, az, ay, gone, failed, land, until);
            if (cells != null && launchTopple(w, root, m, cells, ay, way, s)) return;
        }
    }

    @Nullable
    private static List<int[]> collectAbove(
            World w,
            int sx,
            int sy,
            int sz,
            int cutY,
            Set<Long> gone,
            Set<Long> failed,
            FootstepCrushHandler.Live land,
            long until) {
        int max = (int) n("pillarMax", 4000), wide = (int) n("pillarWide", 28);
        ArrayDeque<Long> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        List<int[]> cells = new ArrayList<>();
        long sk = TitanShape.key(sx, sy, sz);
        seen.add(sk);
        todo.add(sk);
        int minX = sx, maxX = sx, minY = sy, maxY = sy, minZ = sz, maxZ = sz;
        int bMinX = Integer.MAX_VALUE,
                bMaxX = Integer.MIN_VALUE,
                bMinZ = Integer.MAX_VALUE,
                bMaxZ = Integer.MIN_VALUE;
        boolean hasMade = false;
        int steps = 0;
        while (!todo.isEmpty()) {
            if ((++steps & 31) == 0 && System.nanoTime() > until) {
                failed.addAll(seen);
                return null;
            }
            long k = todo.poll();
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            if (DebrisSnapshotManager.pending(w, x, y, z)) {
                failed.addAll(seen);
                return null;
            }
            int id = land.id(x, y, z);
            if (id == Integer.MIN_VALUE) {
                failed.addAll(seen);
                return null;
            }
            int o = sort(id);
            if (o == NONE || o == BUSH) continue;
            if (!land.breaks(x, y, z, id)) {
                failed.addAll(seen);
                return null;
            }
            if (o == MADE) hasMade = true;
            cells.add(new int[] {x, y, z, id});
            if (cells.size() > max) {
                failed.addAll(seen);
                return null;
            }
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
            if (z < minZ) minZ = z;
            if (z > maxZ) maxZ = z;
            if (maxX - minX >= 118 || maxY - minY >= 118 || maxZ - minZ >= 118) {
                failed.addAll(seen);
                return null;
            }
            if (y <= cutY + 1) {
                if (x < bMinX) bMinX = x;
                if (x > bMaxX) bMaxX = x;
                if (z < bMinZ) bMinZ = z;
                if (z > bMaxZ) bMaxZ = z;
            }
            for (int i = 0; i < 27; i++) {
                if (i == 13) continue;
                int nx = x + i % 3 - 1, ny = y + i / 3 % 3 - 1, nz = z + i / 9 - 1;
                if (ny < cutY) continue;
                if (Math.abs(nx - sx) > wide || Math.abs(nz - sz) > wide) {
                    failed.addAll(seen);
                    return null;
                }
                long nk = TitanShape.key(nx, ny, nz);
                if (gone.contains(nk) || failed.contains(nk) || !seen.add(nk)) continue;
                int nid = land.id(nx, ny, nz);
                if (nid == Integer.MIN_VALUE) {
                    failed.addAll(seen);
                    return null;
                }
                int no = sort(nid);
                if (no == LAND || no == MADE || no == WOOD || no == LEAF) todo.add(nk);
            }
        }
        int tall = maxY - cutY + 1;
        if (cells.size() < 10 || tall < 3) return null;
        int baseW = bMaxX >= bMinX ? Math.max(bMaxX - bMinX + 1, bMaxZ - bMinZ + 1) : 1;
        if (!hasMade && cells.size() > 120 && tall < 0.45 * baseW) {
            failed.addAll(seen);
            return null;
        }
        return cells;
    }

    static boolean launchTopple(
            World w, TitanPart root, Meets m, List<int[]> cells, int cutY, Vector3d by, double s) {
        double fx = 0, fz = 0;
        int fn = 0, maxY = cutY;
        for (int[] c : cells) {
            if (c[1] > maxY) maxY = c[1];
            if (c[1] <= cutY + 1) {
                fx += c[0] + 0.5;
                fz += c[2] + 0.5;
                fn++;
            }
        }
        if (fn == 0) {
            for (int[] c : cells) {
                fx += c[0] + 0.5;
                fz += c[2] + 0.5;
            }
            fn = cells.size();
        }
        Vector3d foot = new Vector3d(fx / fn, cutY, fz / fn);
        if (TitanCombatController.nearSpawn(w, foot)) return false;
        Vector3d away = new Vector3d(by.x, 0, by.z);
        if (away.lengthSquared() < 1e-4) away.set(foot.x - root.pos.x, 0, foot.z - root.pos.z);
        if (away.lengthSquared() < 1e-4) away.set(1, 0, 0);
        away.normalize();
        m.pillarAt = now();
        m.rocks += cells.size();
        m.fell++;
        DebrisSnapshotManager.topples(w, root, cells, foot, away, maxY - cutY + 1, s);
        TitanEngine.later(w, 2, () -> decayLeaves(w, cells));
        return true;
    }

    static void breaks(
            World w, TitanPart root, List<int[]> l, Vector3d v, double s, int piece, Meets m) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        List<int[]> fly = new ArrayList<>(), rest = new ArrayList<>();
        Vector3d mid = new Vector3d();
        for (int[] c : l) mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        mid.div(l.size());
        for (int[] c : l) {
            int o = DebrisSnapshotManager.sort(c[3]);
            boolean one =
                    piece > 0
                            && o != DebrisSnapshotManager.LEAF
                            && TitanEngine.isSolid(c[3])
                            && eye.at(c[0], c[1], c[2])
                            && !eye.extra(c[0], c[1], c[2])
                            && eye.blocks.getFiller(c[0], c[1], c[2]) == 0;
            (one ? fly : rest).add(c);
        }
        List<List<int[]>> chunks = new ArrayList<>();
        int maxLive = (int) Math.max(48, n("falling", 16) * 3);
        if (fly.size() >= 6 && DebrisSnapshotManager.live() < maxLive) {
            Map<Long, int[]> byKey = new LinkedHashMap<>(fly.size() * 2);
            for (int[] c : fly) byKey.put(TitanShape.key(c[0], c[1], c[2]), c);
            Set<Long> vis = new HashSet<>(fly.size() * 2);
            List<List<int[]>> comps = new ArrayList<>();
            ArrayDeque<Long> q = new ArrayDeque<>();
            for (Map.Entry<Long, int[]> e : byKey.entrySet()) {
                long start = e.getKey();
                if (!vis.add(start)) continue;
                List<int[]> comp = new ArrayList<>();
                q.add(start);
                while (!q.isEmpty()) {
                    long k = q.poll();
                    comp.add(byKey.get(k));
                    int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                    for (int i = 0; i < 27; i++) {
                        if (i == 13) continue;
                        long nk = TitanShape.key(x + i % 3 - 1, y + i / 3 % 3 - 1, z + i / 9 - 1);
                        if (byKey.containsKey(nk) && vis.add(nk)) q.add(nk);
                    }
                }
                comps.add(comp);
            }
            comps.sort((a, b) -> Integer.compare(b.size(), a.size()));
            int maxChunks = Math.min(6, Math.max(1, maxLive - DebrisSnapshotManager.live()));
            for (List<int[]> comp : comps) {
                if (chunks.size() < maxChunks && comp.size() >= 6) {
                    if (comp.size() <= piece) {
                        chunks.add(comp);
                    } else {
                        int slices =
                                Math.min(
                                        maxChunks - chunks.size(),
                                        Math.max(2, (comp.size() + piece - 1) / piece));
                        int step = (comp.size() + slices - 1) / slices;
                        for (int si = 0; si < slices && si * step < comp.size(); si++) {
                            List<int[]> sub =
                                    new ArrayList<>(
                                            comp.subList(
                                                    si * step,
                                                    Math.min(comp.size(), (si + 1) * step)));
                            if (sub.size() >= 6) chunks.add(sub);
                            else rest.addAll(sub);
                        }
                    }
                } else rest.addAll(comp);
            }
        } else rest.addAll(fly);
        int n = 0, loud = Math.max(1, rest.size() / 6);
        for (int[] c : rest)
            BlockReleaseQueue.set(
                    w,
                    c[0],
                    c[1],
                    c[2],
                    c[3],
                    0,
                    0,
                    0,
                    n++ % loud == 0 ? 0 : BlockReleaseQueue.SILENT);
        if (!l.isEmpty()) TitanEngine.later(w, 2, () -> decayLeaves(w, l));
        for (int i = 0; i < Math.min(8, 1 + l.size() / 14); i++) {
            int[] c = l.get(TitanEngine.rng.nextInt(l.size()));
            SleepingTitanManager.dust(
                    es,
                    i % 2 == 0 ? "tear" : "settle",
                    at(c),
                    Math.sqrt(s),
                    TitanEngine.blockName(c[3]));
        }
        SleepingTitanManager.hear(es, "tear", mid, 0.8);
        for (List<int[]> ch : chunks) {
            m.fell++;
            Vector3d cmid = new Vector3d();
            for (int[] c : ch) cmid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            cmid.div(ch.size());
            Vector3d cv = new Vector3d(v);
            if (chunks.size() > 1) {
                Vector3d out = new Vector3d(cmid).sub(mid);
                if (out.lengthSquared() > 1e-4) cv.fma(2.5, out.normalize());
            }
            double flat = Math.hypot(cv.x, cv.z),
                    t = (0.5 + TitanEngine.rng.nextDouble()) / Math.sqrt(s);
            DebrisSnapshotManager.knocks(
                    w,
                    root,
                    ch,
                    cmid,
                    cv,
                    flat < 0.1
                            ? new Vector3d(
                                    0.25 * (TitanEngine.rng.nextDouble() - 0.5),
                                    0,
                                    0.25 * (TitanEngine.rng.nextDouble() - 0.5))
                            : new Vector3d(cv.z / flat * t, 0, -cv.x / flat * t),
                    s);
        }
    }

    public static void blow(World w, TitanPart root, Vector3d at, double r, double s) {
        if (off() || TitanCombatController.nearSpawn(w, at)) return;
        Meets m = all.computeIfAbsent(root, k -> new Meets());
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        List<int[]> wood = new ArrayList<>();
        List<Vector3d> madeSpots = new ArrayList<>();
        int R = (int) Math.ceil(r),
                H = (int) Math.ceil(Math.max(r, 18 * s)),
                cx = (int) Math.floor(at.x),
                cy = (int) Math.floor(at.y),
                cz = (int) Math.floor(at.z);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                if (Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z) > r) continue;
                boolean gotWoodCol = false;
                for (int y = Math.max(96, cy - R); y <= cy + H; y++) {
                    int id = land.id(x, y, z), o = sort(id);
                    if (o == WOOD && !gotWoodCol) {
                        wood.add(new int[] {x, y, z, id});
                        gotWoodCol = true;
                    } else if (o == MADE && madeSpots.size() < 6) {
                        Vector3d cand = new Vector3d(x + 0.5, y + 0.5, z + 0.5);
                        boolean close = false;
                        for (Vector3d prev : madeSpots)
                            if (prev.distanceSquared(cand) < 64.0) {
                                close = true;
                                break;
                            }
                        if (!close) madeSpots.add(cand);
                    }
                }
            }
        double smashR = Math.min(14.0, 0.48 * r + 2.8 * s);
        for (Vector3d spot : madeSpots) {
            Vector3d v = new Vector3d(spot).sub(at);
            v.y = 0;
            if (v.lengthSquared() > 1e-6) v.normalize(0.45 * Math.sqrt(s));
            m.knockedAt = -9;
            smash(w, root, m, spot, v, smashR, s, true, land);
        }
        if (wood.isEmpty()) return;
        wood.sort((a, b) ->
                Double.compare(
                        Math.hypot(a[0] - at.x, a[2] - at.z),
                        Math.hypot(b[0] - at.x, b[2] - at.z)));
        int colossalChecked = 0;
        for (int i = 0; i < wood.size() && colossalChecked < 4; i += Math.max(1, wood.size() / 6)) {
            int[] wc = wood.get(i);
            colossalChecked++;
            if (isColossalWood(land, wc[0], wc[1], wc[2])) {
                Vector3d out = new Vector3d(wc[0] + 0.5 - at.x, 0, wc[2] + 0.5 - at.z);
                shatterColossalWood(
                        w,
                        root,
                        m,
                        new Vector3d(wc[0] + 0.5, Math.max(wc[1] + 2, at.y + 4 * s), wc[2] + 0.5),
                        out.lengthSquared() > 1e-4 ? out.normalize() : null,
                        Math.min(19.0, 0.72 * r + 3.5 * s),
                        s,
                        land);
                break;
            }
        }
        BurrowController.fells(
                w,
                root,
                s,
                wood,
                new Vector3d(at),
                null,
                (int) n("trees", 12) + 12,
                t -> m.trees += t);
    }

    static final Map<TitanPart, Double> blown = new WeakHashMap<>();

    public static void wind(World w, TitanPart root, Vector3d at, double size, double s) {
        Double was = blown.get(root);
        if (was != null && now() - was < n("gustEvery", 0.5)) return;
        blown.put(root, now());
        gust(w, root, at, n("gustWide", 7) * size * Math.sqrt(s), s);
    }

    static void underfoot(World w, TitanPart root, double s, List<int[]> trees, Vector3d at) {
        if (off()) return;
        List<int[]> wood = new ArrayList<>();
        for (int[] c : trees) if (sort(c[3]) == WOOD) wood.add(c);
        if (wood.isEmpty()) return;
        Meets m = all.computeIfAbsent(root, k -> new Meets());
        BurrowController.fells(w, root, s, wood, new Vector3d(at), null, 4, t -> m.trees += t);
    }

    static void gougeGround(
            World w, TitanPart root, Vector3d at, double r, double depth, double s) {
        gougeGround(w, root, at, r, depth, s, null);
    }

    public static void gougeGround(
            World w,
            TitanPart root,
            Vector3d at,
            double r,
            double depth,
            double s,
            @Nullable Vector3d way) {
        if (off() || TitanCombatController.nearSpawn(w, at)) return;
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        Meets m = all.computeIfAbsent(root, k -> new Meets());
        TitanShape.Noise rough = new TitanShape.Noise(TitanEngine.rng.nextInt());
        List<int[]> torn = new ArrayList<>();
        int R = (int) Math.ceil(r), cx = (int) Math.floor(at.x), cz = (int) Math.floor(at.z);
        int baseY =
                root.walker != null
                        ? (int) Math.floor(root.walker.groundY())
                        : (int) Math.floor(at.y);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double d = Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z) / r;
                if (d > 1.0 + 0.28 * rough.value(x * 0.4, 0, z * 0.4)) continue;
                int top = Integer.MIN_VALUE;
                for (int y = baseY + 8; y >= baseY - 6; y--) {
                    int id = land.id(x, y, z);
                    if (id > 0 && TitanEngine.isSolid(id) && sort(id) != LEAF) {
                        top = y;
                        break;
                    }
                }
                if (top == Integer.MIN_VALUE) continue;
                int dig = Math.max(1, (int) Math.round(depth * Math.max(0.30, 1.0 - d * d)));
                for (int y = top; y > top - dig; y--) {
                    int id = land.id(x, y, z);
                    if (id <= 0 || !land.breaks(x, y, z, id)) continue;
                    int o = sort(id);
                    if (o == LAND || o == MADE || o == BUSH) torn.add(new int[] {x, y, z, id});
                }
            }
        if (torn.size() < 4) return;
        m.rocks += torn.size();
        double q = Math.sqrt(s);
        Vector3d v =
                way != null && way.lengthSquared() > 1e-4
                        ? new Vector3d(way.x, 0, way.z)
                        : new Vector3d(at.x - root.pos.x, 0, at.z - root.pos.z);
        if (v.lengthSquared() < 1e-4) v.set(1, 0, 0);
        v.normalize(14.0 * q);
        v.y = 8.8 * q;
        Store<EntityStore> es = w.getEntityStore().getStore();
        List<int[]> solid = new ArrayList<>(), soft = new ArrayList<>();
        for (int[] c : torn) {
            int o = DebrisSnapshotManager.sort(c[3]);
            if (o != DebrisSnapshotManager.LEAF && TitanEngine.isSolid(c[3])) solid.add(c);
            else soft.add(c);
        }
        for (int[] c : soft)
            BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
        if (solid.size() >= 8 && DebrisSnapshotManager.live() < 56) {
            int clods = Math.min(6, Math.max(2, solid.size() / 40));
            int per = Math.min(110, (solid.size() + clods - 1) / clods);
            for (int ci = 0; ci < clods && ci * per < solid.size(); ci++) {
                int lo = ci * per, hi = Math.min(solid.size(), lo + per);
                List<int[]> sub = new ArrayList<>(solid.subList(lo, hi));
                if (sub.size() < 6) {
                    for (int[] c : sub)
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    continue;
                }
                Vector3d cmid = new Vector3d();
                for (int[] c : sub) cmid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                cmid.div(sub.size());
                Vector3d cv =
                        new Vector3d(v)
                                .add(
                                        (TitanEngine.rng.nextDouble() - 0.5) * 7.5 * q,
                                        (1.5 + TitanEngine.rng.nextDouble() * 4.5) * q,
                                        (TitanEngine.rng.nextDouble() - 0.5) * 7.5 * q);
                double flat = Math.hypot(cv.x, cv.z), t = (0.7 + TitanEngine.rng.nextDouble()) / q;
                m.fell++;
                DebrisSnapshotManager.knocks(
                        w,
                        root,
                        sub,
                        cmid,
                        cv,
                        flat < 0.1
                                ? new Vector3d(0.3, 0, 0.3)
                                : new Vector3d(cv.z / flat * t, 0, -cv.x / flat * t),
                        s);
            }
            for (int i = clods * per; i < solid.size(); i++) {
                int[] c = solid.get(i);
                BlockReleaseQueue.set(
                        w,
                        c[0],
                        c[1],
                        c[2],
                        c[3],
                        0,
                        0,
                        0,
                        i % 10 == 0 ? 0 : BlockReleaseQueue.SILENT);
            }
            for (int i = 0; i < Math.min(4, 1 + solid.size() / 45); i++) {
                int[] c = solid.get(TitanEngine.rng.nextInt(solid.size()));
                SleepingTitanManager.dust(es, "tear", at(c), 1.0 * q, TitanEngine.blockName(c[3]));
            }
        } else {
            breaks(w, root, solid, v, s, (int) (180 * Math.min(1.5, s)), m);
        }
    }

    static void gust(World w, TitanPart root, Vector3d at, double r, double s) {
        if (off() || TitanCombatController.nearSpawn(w, at)) return;
        Meets m = all.computeIfAbsent(root, k -> new Meets());
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        int shown = 0;
        for (int i = 0; i < n("gust", 70); i++) {
            double a = TitanEngine.rng.nextDouble() * 2 * Math.PI,
                    d = r * Math.sqrt(TitanEngine.rng.nextDouble());
            int x = (int) Math.floor(at.x + Math.sin(a) * d),
                    y = (int) Math.floor(at.y + 16 * TitanEngine.rng.nextDouble()),
                    z = (int) Math.floor(at.z + Math.cos(a) * d),
                    id = land.id(x, y, z),
                    o = sort(id);
            if (o == LEAF
                    && land.breaks(x, y, z, id)
                    && BlockReleaseQueue.set(w, x, y, z, id, 0, 0, 0, BlockReleaseQueue.SILENT)) {
                m.leaves++;
                if (shown++ < 4)
                    SleepingTitanManager.dust(
                            es,
                            "leaves",
                            new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                            1.2 * Math.sqrt(s),
                            TitanEngine.blockName(id));
            } else if (o == WOOD && d < 0.7 * r && !BurrowController.felling(m.felling))
                m.felling =
                        BurrowController.fells(
                                w,
                                root,
                                s,
                                new ArrayList<>(List.of(new int[] {x, y, z, id})),
                                new Vector3d(at),
                                null,
                                1,
                                t -> m.trees += t);
        }
    }

    private TerrainImpactHandler() {}
}
