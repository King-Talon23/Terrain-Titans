package com.kingtalon23.titans.wake;

import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.persistence.ActiveTitanStore;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.world.WildTitanSpawner;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class TitanLairBuilder {
    interface Ground {
        double top(int x, int z);
    }

    public static final class Plan {
        final Map<Long, String> set = new LinkedHashMap<>();
        final Map<Long, Integer> turned = new HashMap<>();
        public Vector3d nest, mouth, middle;
        double floor;
        @Nullable String no;
    }

    public static int reach(double s) {
        return (int) Math.ceil(52 * s + 66);
    }

    static double deep(double s) {
        return 9 + 4 * s + 1.7 * 28 * s + 6;
    }

    public static long key(int x, int y, int z) {
        return (long) (x + (1 << 25)) << 38 | (long) (z + (1 << 25)) << 12 | y & 0xfff;
    }

    public static int kx(long k) {
        return (int) (k >>> 38) - (1 << 25);
    }

    public static int kz(long k) {
        return (int) (k >>> 12 & 0x3ffffff) - (1 << 25);
    }

    public static int ky(long k) {
        return (int) (k & 0xfff);
    }

    static Plan plan(TitanSkin skin, long seed, double s, int cx, int cz, Ground ground) {
        Plan p = new Plan();
        Random r = new Random(seed * 7919 + 3);
        TitanShape.Noise n = new TitanShape.Noise(seed * 31 + 17);
        double rx = 46 * s,
                ry = 28 * s,
                rz = 38 * s,
                turn = r.nextDouble() * Math.PI * 2,
                sin = Math.sin(turn),
                cos = Math.cos(turn),
                low = 1e9;
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) {
                double g = ground.top((int) (cx + x * rx / 2), (int) (cz + z * rx / 2));
                if (Double.isNaN(g)) {
                    p.no = "the ground over it is not known";
                    return p;
                }
                low = Math.min(low, g);
            }
        double cy = low - 9 - 4 * s - ry, floor = Math.floor(cy - 0.62 * ry);
        if (floor < 12) {
            p.no = "the world is not deep enough here";
            return p;
        }
        p.floor = floor;
        p.middle = new Vector3d(cx + 0.5, cy, cz + 0.5);
        double[][] side = new double[3][], post = new double[2][];
        double at = r.nextDouble() * 6.28;
        for (int i = 0; i < side.length; i++) {
            double a = at + i * 2.1 + r.nextDouble() * 0.6, d = 0.85 + 0.1 * r.nextDouble();
            side[i] =
                    new double[] {
                        Math.cos(a) * rx * d,
                        floor - cy + (7 + 12 * r.nextDouble()) * s,
                        Math.sin(a) * rz * d,
                        (13 + 5 * r.nextDouble()) * s
                    };
        }
        for (int i = 0; i < post.length; i++) {
            double a = at + 0.9 + i * 3.0 + r.nextDouble() * 0.5, d = 0.5 + 0.12 * r.nextDouble();
            post[i] =
                    new double[] {
                        Math.cos(a) * rx * d, Math.sin(a) * rz * d, (2.6 + r.nextDouble()) * s
                    };
        }
        int far = (int) Math.ceil(rx + 19 * s), top = (int) Math.ceil(cy + 1.15 * ry);
        java.util.Set<Long> air = new java.util.LinkedHashSet<>();
        for (int x = -far; x <= far; x++)
            for (int z = -far; z <= far; z++) {
                double u = x * cos + z * sin,
                        w = z * cos - x * sin,
                        bump = 1.7 * n.fbm((cx + x) / 9.0, 3.3, (cz + z) / 9.0, 2);
                double flat = Math.hypot(u / rx, w / rz),
                        g = floor + bump + 5 * s * Math.pow(Math.max(0, flat - 0.6) / 0.4, 2);
                for (int y = (int) Math.floor(g) + 1; y <= top; y++) {
                    double v = y + 0.5 - cy,
                            wild = n.fbm((cx + x) / 11.0, y / 9.0, (cz + z) / 11.0, 3);
                    boolean in =
                            Math.sqrt(u * u / rx / rx + v * v / ry / ry + w * w / rz / rz)
                                            + 0.17 * wild
                                    < 1;
                    for (double[] c : side)
                        in |=
                                Math.sqrt(
                                                                (u - c[0]) * (u - c[0])
                                                                        + 1.3
                                                                                * (v - c[1])
                                                                                * (v - c[1])
                                                                        + (w - c[2]) * (w - c[2]))
                                                        / c[3]
                                                + 0.2 * wild
                                        < 1;
                    if (!in) continue;
                    for (double[] c : post)
                        in &=
                                Math.hypot(u - c[0], w - c[1])
                                        > c[2]
                                                * (1 + 1.8 * Math.pow(Math.abs(v / ry), 3))
                                                * (1 + 0.35 * wild);
                    if (in) air.add(key(cx + x, y, cz + z));
                }
            }
        double best = 1e9;
        for (int i = 0; i < 12; i++) {
            double a = r.nextDouble() * 6.28, d = 12 * s * r.nextDouble();
            int x = (int) (cx + Math.cos(a) * d),
                    z = (int) (cz + Math.sin(a) * d),
                    y = roof(air, x, (int) cy, z);
            if (y < cy + 0.4 * ry) continue;
            double rough = 0;
            for (int j = 0; j < 8; j++)
                rough =
                        Math.max(
                                rough,
                                Math.abs(
                                        roof(
                                                        air,
                                                        (int) (x + Math.cos(j * 0.785) * 8 * s),
                                                        (int) cy,
                                                        (int) (z + Math.sin(j * 0.785) * 8 * s))
                                                - y));
            if (rough < best) {
                best = rough;
                p.nest = new Vector3d(x + 0.5, y, z + 0.5);
            }
        }
        if (p.nest == null) {
            p.no = "no place in its roof to hang from";
            return p;
        }
        java.util.Set<Long> hall = new java.util.HashSet<>(air);
        double dir = at + 1.0 + turn,
                bend = (r.nextBoolean() ? 1 : -1) * (0.012 + 0.012 * r.nextDouble()),
                px = cx + 0.5 + Math.cos(dir) * 0.7 * rz,
                pz = cz + 0.5 + Math.sin(dir) * 0.7 * rz,
                py = floor + 1.5;
        boolean out = false;
        for (int i = 0; i < 125 && !out; i++) {
            px += Math.cos(dir);
            pz += Math.sin(dir);
            dir += bend;
            boolean inside =
                    hall.contains(key((int) Math.floor(px), (int) (py + 3), (int) Math.floor(pz)));
            if (!inside) py += 0.62;
            double g = ground.top((int) Math.floor(px), (int) Math.floor(pz)),
                    wide = 3.1 + 0.5 * Math.sin(i * 0.35);
            if (Double.isNaN(g) || Math.hypot(px - cx, pz - cz) > reach(s) - 5) {
                p.no = "its tunnel finds no way out";
                return p;
            }
            out = py >= g - 0.5;
            if (inside) continue;
            for (int x = -5; x <= 5; x++)
                for (int z = -5; z <= 5; z++)
                    for (int y = 0; y <= 6; y++) {
                        int bx = (int) Math.floor(px) + x,
                                bz = (int) Math.floor(pz) + z,
                                by = (int) Math.floor(py) + y;
                        if (Math.sqrt(
                                                Math.pow(bx + 0.5 - px, 2)
                                                        + Math.pow(bz + 0.5 - pz, 2)
                                                        + 1.2 * Math.pow(y + 0.5 - 2, 2))
                                        + 0.6 * n.value(bx / 3.0, by / 3.0, bz / 3.0)
                                < wide) air.add(key(bx, by, bz));
                    }
            p.mouth = new Vector3d(px, g, pz);
        }
        if (!out) {
            p.no = "its tunnel finds no way out";
            return p;
        }
        String large = skin.tip.isEmpty() ? "" : skin.tip.names.get(0);
        for (int i = 0; i < 34; i++) {
            double a = r.nextDouble() * 6.28, d = Math.sqrt(r.nextDouble()) * 0.9;
            int x = (int) Math.floor(cx + Math.cos(a) * d * rx),
                    z = (int) Math.floor(cz + Math.sin(a) * d * rx);
            boolean hangs = i < 22;
            int y = (int) cy;
            if (!air.contains(key(x, y, z))
                    || hangs && Math.hypot(x - p.nest.x, z - p.nest.z) < 15 * s) continue;
            while (air.contains(key(x, hangs ? y + 1 : y - 1, z))) y += hangs ? 1 : -1;
            double len = (hangs ? 5 + 11 * r.nextDouble() : 3 + 5 * r.nextDouble()) * s,
                    rad = (1 + 1.5 * r.nextDouble()) * Math.sqrt(s);
            int way = hangs ? -1 : 1;
            for (int q = 0; q <= len; q++)
                for (int bx = -2; bx <= 2; bx++)
                    for (int bz = -2; bz <= 2; bz++)
                        if (Math.hypot(bx, bz) <= rad * (1 - 0.8 * q / len)) {
                            air.remove(key(x + bx, y + way * q, z + bz));
                            p.set.put(
                                    key(x + bx, y + way * q, z + bz),
                                    skin.core.pick(
                                            0.5
                                                    + 0.5
                                                            * n.value(
                                                                    (x + bx) / 3.0,
                                                                    (y + way * q) / 2.0,
                                                                    (z + bz) / 3.0)));
                        }
            long end = key(x, y + way * ((int) len + 1), z);
            if (!large.isEmpty() && large.contains("Stalactite") && air.contains(end)) {
                p.set.put(end, large);
                p.turned.put(end, hangs ? 8 : 0);
                air.remove(end);
            }
        }
        List<long[]> ground1 = new ArrayList<>(), roofs = new ArrayList<>();
        int[][] six = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (long k : air) {
            int x = kx(k), y = ky(k), z = kz(k);
            for (int[] d : six) {
                long o = key(x + d[0], y + d[1], z + d[2]);
                if (air.contains(o)) continue;
                boolean under = d[1] < 0;
                if (under && hall.contains(k)) ground1.add(new long[] {k});
                if (d[1] > 0 && hall.contains(k)) roofs.add(new long[] {k});
                if (p.set.containsKey(o) || y + d[1] > ground.top(x + d[0], z + d[2]) - 4) continue;
                double u =
                        0.5 + 0.7 * n.fbm((x + d[0]) / 5.0, (y + d[1]) / 4.0, (z + d[2]) / 5.0, 2);
                p.set.put(o, under ? skin.top.pick(u) : skin.side.pick(u));
            }
            p.set.put(k, "");
        }
        String glow =
                "Plant_Crop_Mushroom_Glowing_"
                        + (skin.id.contains("crystal")
                                ? "Violet"
                                : switch (skin.zone) {
                                    case "2" -> "Orange";
                                    case "3" -> "Blue";
                                    case "4" -> "Red";
                                    default -> "Green";
                                });
        for (int i = 0; i < 11 && !ground1.isEmpty(); i++) {
            long k = ground1.get(r.nextInt(ground1.size()))[0];
            for (int j = 0; j < 14; j++) {
                long o = drop(air, kx(k) + r.nextInt(5) - 2, ky(k) + 3, kz(k) + r.nextInt(5) - 2);
                if (o != 0 && j < 4 + r.nextInt(8)) p.set.put(o, glow);
            }
        }
        for (long[] g : ground1)
            if (r.nextDouble() < skin.coverChance
                    && !skin.cover.isEmpty()
                    && "".equals(p.set.get(g[0]))) p.set.put(g[0], skin.cover.pick(r.nextDouble()));
        for (int i = 0; i < 5 && !ground1.isEmpty(); i++) {
            long k = ground1.get(r.nextInt(ground1.size()))[0];
            p.set.put(k, "Deco_Spider_Cocoon");
        }
        for (int i = 0; i < 5 && !roofs.isEmpty(); i++) {
            long k = roofs.get(r.nextInt(roofs.size()))[0];
            int down = 1 + r.nextInt(4);
            if (Math.hypot(kx(k) - p.nest.x, kz(k) - p.nest.z) < 15 * s) continue;
            boolean free = true;
            for (int j = 0; j <= down + 2; j++)
                free &= "".equals(p.set.get(key(kx(k), ky(k) - j, kz(k))));
            if (!free) continue;
            for (int j = 0; j < down; j++)
                p.set.put(key(kx(k), ky(k) - j, kz(k)), "Deco_SpiderWeb_Straight");
            long c = key(kx(k), ky(k) - down, kz(k));
            p.set.put(c, "Deco_Spider_Cocoon");
            p.turned.put(c, 8);
        }
        List<Long> nooks = new ArrayList<>();
        for (long k : air) {
            int walls = 0;
            for (int[] d : six)
                if (!air.contains(key(kx(k) + d[0], ky(k) + d[1], kz(k) + d[2]))) walls++;
            if (walls >= 2) nooks.add(k);
        }
        for (int i = 0; i < 42 && !nooks.isEmpty(); i++) {
            long k = nooks.get(r.nextInt(nooks.size()));
            double big = hall.contains(k) ? 1 + 1.3 * r.nextDouble() : 0.8;
            if (Math.hypot(kx(k) - p.nest.x, kz(k) - p.nest.z) < 12 * s && ky(k) > cy) continue;
            for (int x = -2; x <= 2; x++)
                for (int y = -2; y <= 2; y++)
                    for (int z = -2; z <= 2; z++) {
                        long o = key(kx(k) + x, ky(k) + y, kz(k) + z);
                        if (Math.sqrt(x * x + y * y + z * z) <= big
                                && r.nextDouble() < 0.6
                                && "".equals(p.set.get(o))) p.set.put(o, "Deco_SpiderWeb_Full");
                    }
        }
        return p;
    }

    private static int roof(java.util.Set<Long> air, int x, int y, int z) {
        if (!air.contains(key(x, y, z))) return -999;
        while (air.contains(key(x, y, z))) y++;
        return y;
    }

    private static long drop(java.util.Set<Long> air, int x, int y, int z) {
        if (!air.contains(key(x, y, z))) return 0;
        while (air.contains(key(x, y - 1, z))) y--;
        return key(x, y, z);
    }

    private record Old(int x, int y, int z, int id, int turned, int filler, int now) {}

    private static World lastIn;
    @Nullable private static List<Old> last;
    private static boolean digs;
    private static long since;

    public static void dig(
            World w,
            TitanSkin skin,
            long seed,
            double s,
            int cx,
            int near,
            int cz,
            Consumer<String> no,
            Consumer<Plan> yes) {
        if (digs && System.nanoTime() - since < 180_000_000_000L) {
            no.accept("another lair is being dug");
            return;
        }
        int far = reach(s), gen = SleepingTitanManager.generation;
        if (TitanCombatController.nearSpawn(w, new Vector3d(cx, near, cz))) {
            no.accept("too near the spawn");
            return;
        }
        digs = true;
        since = System.nanoTime();
        Consumer<String> stop =
                m -> {
                    digs = false;
                    no.accept(m);
                };
        SleepingTitanManager.loaded(
                w,
                new int[] {cx - far, Math.max(0, near - 40 - (int) deep(s)), cz - far},
                new int[] {cx + far, Math.min(319, near + 45), cz + far},
                () -> {
                    int side = 2 * far / 4 + 2;
                    double[] high = new double[side * side];
                    for (int b0 = 0; b0 < side; b0++) {
                        int b = b0;
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        side * 40, SleepingTitanManager.readsPerTick),
                                () -> {
                                    for (int a = 0; a < side; a++)
                                        high[b * side + a] =
                                                TitanEngine.groundTop(
                                                        w,
                                                        cx - far + a * 4,
                                                        cz - far + b * 4,
                                                        Math.min(318, near + 44),
                                                        Math.max(1, near - 60));
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                Ground g =
                                        (x, z) -> {
                                            double u = (x - cx + far) / 4.0,
                                                    v = (z - cz + far) / 4.0;
                                            int a = (int) Math.floor(u), b = (int) Math.floor(v);
                                            if (a < 0 || b < 0 || a >= side - 1 || b >= side - 1)
                                                return Double.NaN;
                                            u -= a;
                                            v -= b;
                                            return (high[b * side + a] * (1 - u)
                                                                    + high[b * side + a + 1] * u)
                                                            * (1 - v)
                                                    + (high[(b + 1) * side + a] * (1 - u)
                                                                    + high[(b + 1) * side + a + 1]
                                                                            * u)
                                                            * v;
                                        };
                                CompletableFuture.supplyAsync(
                                                () -> {
                                                    Plan q = null;
                                                    for (int i = 0;
                                                            i < 4 && (q == null || q.no != null);
                                                            i++)
                                                        q =
                                                                plan(
                                                                        skin,
                                                                        seed + i * 7919L,
                                                                        s,
                                                                        cx,
                                                                        cz,
                                                                        g);
                                                    return q;
                                                })
                                        .whenCompleteAsync(
                                                SafeExecutor.done((p, err) -> {
                                                    if (err != null) {
                                                        TitanEngine.log("lair: " + err);
                                                        stop.accept(
                                                                "it could not be worked out: "
                                                                        + err);
                                                    } else if (p.no != null) stop.accept(p.no);
                                                    else if (gen != SleepingTitanManager.generation)
                                                        stop.accept("it was broken off");
                                                    else looks(w, p, gen, stop, yes);
                                                }),
                                                w);
                            });
                });
    }

    private static void looks(World w, Plan p, int gen, Consumer<String> no, Consumer<Plan> yes) {
        List<Map.Entry<Long, String>> all = new ArrayList<>(p.set.entrySet());
        all.sort(
                java.util.Comparator.comparingLong(e ->
                        (long) (kx(e.getKey()) >> 5) << 40
                                ^ (long) (kz(e.getKey()) >> 5) << 16
                                ^ -ky(e.getKey())));
        Map<String, Integer> ids = new HashMap<>();
        java.util.Set<String> missing = new java.util.TreeSet<>();
        List<Old> old = new ArrayList<>(all.size());
        String[] why = {null};
        int[] made = {0};
        WildTitanSpawner.Rules r = WildTitanSpawner.rules;
        Map<Integer, Boolean> art = new HashMap<>(), keeps = new HashMap<>();
        int some = 4000;
        for (int from = 0; from < all.size(); from += some) {
            List<Map.Entry<Long, String>> part =
                    all.subList(from, Math.min(all.size(), from + some));
            TitanEngine.later(
                    w,
                    SleepingTitanManager.cost(4 * part.size(), SleepingTitanManager.readsPerTick),
                    () -> {
                        if (why[0] != null) return;
                        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                        for (Map.Entry<Long, String> e : part) {
                            int x = kx(e.getKey()), y = ky(e.getKey()), z = kz(e.getKey());
                            if (!eye.at(x, y, z)) {
                                why[0] = "the ground is not loaded";
                                return;
                            }
                            int id = eye.blocks.get(x, y, z);
                            FluidSection f =
                                    eye.ref
                                            .getStore()
                                            .getComponent(eye.ref, FluidSection.getComponentType());
                            if (f != null && f.getFluidId(x, y, z) > 0) {
                                why[0] = "wet: water or lava at " + x + " " + y + " " + z;
                                return;
                            }
                            if (id > 0) {
                                if (eye.extra(x, y, z) && WildTitanSpawner.placed(eye, x, y, z)
                                        || eye.full(x, y, z)) {
                                    why[0] =
                                            "built: "
                                                    + TitanEngine.blockName(id)
                                                    + " at "
                                                    + x
                                                    + " "
                                                    + y
                                                    + " "
                                                    + z;
                                    return;
                                }
                                if (art.computeIfAbsent(
                                                id,
                                                i -> {
                                                    String n = TitanEngine.blockName(i);
                                                    return r.built != null
                                                            && !n.startsWith("Plant_")
                                                            && !r.natural.contains(n)
                                                            && r.built.matcher(n).find();
                                                })
                                        && ++made[0] > 6) {
                                    why[0] =
                                            "built: blocks somebody has made, like "
                                                    + TitanEngine.blockName(id)
                                                    + " at "
                                                    + x
                                                    + " "
                                                    + y
                                                    + " "
                                                    + z;
                                    return;
                                }
                                if (keeps.computeIfAbsent(
                                        id,
                                        i ->
                                                SleepingTitanManager.unbreakable(
                                                                w, java.util.Set.of(i))
                                                        != null)) {
                                    why[0] = TitanEngine.blockName(id) + " may not be broken here";
                                    return;
                                }
                            }
                            if (!TitanCombatController.mayChange(w, eye, x, y, z)) {
                                why[0] = "nothing may be changed at " + x + " " + y + " " + z;
                                return;
                            }
                            String n = e.getValue();
                            int now = n.isEmpty() ? 0 : TitanSpawner.blockId(n, ids, missing);
                            if (now < 0) now = 0;
                            if (now != id)
                                old.add(
                                        new Old(
                                                x,
                                                y,
                                                z,
                                                id,
                                                eye.blocks.getRotationIndex(x, y, z),
                                                eye.blocks.getFiller(x, y, z),
                                                now));
                        }
                    });
        }
        TitanEngine.later(
                w,
                1,
                () -> {
                    if (why[0] != null || gen != SleepingTitanManager.generation) {
                        no.accept(why[0] != null ? why[0] : "it was broken off");
                        return;
                    }
                    if (!missing.isEmpty()) TitanEngine.log("lair: the game has no " + missing);
                    last = old;
                    lastIn = w;
                    for (int from = 0; from < old.size(); from += 400) {
                        List<Old> part = old.subList(from, Math.min(old.size(), from + 400));
                        TitanEngine.later(
                                w,
                                SleepingTitanManager.cost(
                                        part.size(), SleepingTitanManager.blocksPerTick),
                                () -> {
                                    for (Old o : part)
                                        BlockReleaseQueue.set(
                                                w,
                                                o.x,
                                                o.y,
                                                o.z,
                                                o.id,
                                                o.now,
                                                o.now == 0
                                                        ? 0
                                                        : p.turned.getOrDefault(
                                                                key(o.x, o.y, o.z), 0),
                                                0,
                                                BlockReleaseQueue.SILENT | 8);
                                });
                    }
                    TitanEngine.later(
                            w,
                            1,
                            () -> {
                                digs = false;
                                yes.accept(p);
                            });
                    TitanEngine.log(
                            String.format(
                                    "lair: digging at %s, %d blocks, its way out at %s",
                                    TitanEngine.formatVector(p.middle),
                                    old.size(),
                                    TitanEngine.formatVector(p.mouth)));
                });
    }

    public static void settle(
            World w,
            Plan p,
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double s,
            String cls,
            String name,
            @Nullable String wild) {
        if (kind.clings() || kind == TitanSpecies.BAT) {
            Vector3d at = new Vector3d(p.nest.x, p.nest.y - 18 * s, p.nest.z);
            ActiveTitanStore.adopt(
                    w,
                    name,
                    kind,
                    skin,
                    seed,
                    s,
                    cls,
                    wild,
                    at,
                    seed % 628 / 100.0,
                    false,
                    new double[] {p.nest.x, p.nest.y, p.nest.z, 9});
        } else {
            Vector3d at = new Vector3d(p.middle.x, p.floor + 1, p.middle.z);
            ActiveTitanStore.adopt(
                    w, name, kind, skin, seed, s, cls, wild, at, seed % 628 / 100.0, false, null);
        }
    }

    public static void command(
            World w, Vector3d at, double yaw, String rest, Consumer<String> reply) {
        String[] a = rest.isEmpty() ? new String[0] : rest.split("\\s+");
        if (a.length > 0 && a[0].equals("undo")) {
            if (last == null || lastIn != w || digs) {
                reply.accept("no lair of this session to take back here");
                return;
            }
            List<Old> l = last;
            last = null;
            for (int i = l.size(); i > 0; i -= 400) {
                List<Old> part = l.subList(Math.max(0, i - 400), i);
                TitanEngine.later(
                        w,
                        SleepingTitanManager.cost(part.size(), SleepingTitanManager.blocksPerTick),
                        () -> {
                            for (Old o : part)
                                BlockReleaseQueue.set(
                                        w,
                                        o.x,
                                        o.y,
                                        o.z,
                                        -1,
                                        o.id,
                                        o.turned,
                                        o.filler,
                                        BlockReleaseQueue.SILENT | 8);
                        });
            }
            TitanEngine.later(
                    w,
                    1,
                    () ->
                            reply.accept(
                                    "the lair is filled in again, "
                                            + l.size()
                                            + " blocks; its spider goes with /titan clear"));
            return;
        }
        TitanSkin skin = TitanSkin.ALL.get(a.length > 0 ? a[0] : "spider_den");
        if (skin == null || skin.tip.isEmpty()) {
            reply.accept(
                    "no cave skin "
                            + a[0]
                            + "; /titan lair"
                            + " [spider_den|sand_cave|ice_cave|ember_cave|crystal_cave] [seed], or"
                            + " undo");
            return;
        }
        long seed;
        try {
            seed = a.length > 1 ? Long.parseLong(a[1]) : 1 + TitanEngine.rng.nextInt(99999);
        } catch (NumberFormatException e) {
            reply.accept("the seed is a number");
            return;
        }
        double s =
                KinematicRig.clamp(
                        TitanHealthConfig.sizes.get("brute").golemScale(),
                        TitanSpawner.MIN_SCALE,
                        TitanSpawner.MAX_SCALE);
        int far = (int) (46 * s + 12),
                x = (int) Math.floor(at.x - Math.sin(yaw) * far),
                z = (int) Math.floor(at.z - Math.cos(yaw) * far);
        reply.accept("digging a lair under " + x + " " + z + ", seed " + seed);
        dig(
                w,
                skin,
                seed,
                s,
                x,
                (int) at.y,
                z,
                m -> reply.accept("refused: " + m),
                p -> {
                    String name = TitanSpecies.SPIDER.id() + ++TitanSpawner.count;
                    settle(w, p, TitanSpecies.SPIDER, skin, seed, s, "brute", name, null);
                    reply.accept(
                            name
                                    + " lives there now; the way in is at "
                                    + TitanEngine.formatVector(p.mouth)
                                    + ", the hall's middle "
                                    + TitanEngine.formatVector(p.middle)
                                    + ", its floor "
                                    + (int) p.floor
                                    + ", it hangs at "
                                    + TitanEngine.formatVector(p.nest));
                });
    }
}
