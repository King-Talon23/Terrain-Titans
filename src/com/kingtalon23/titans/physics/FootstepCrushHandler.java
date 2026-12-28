package com.kingtalon23.titans.physics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.packets.world.BlockDamageCmd;
import com.hypixel.hytale.protocol.packets.world.UpdateBlockDamages;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.StoneTerrainAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

public final class FootstepCrushHandler {
    private static final Map<String, Double> depth = new HashMap<>(),
            cracked = new HashMap<>(),
            rules = new HashMap<>();
    static boolean on = true;

    public static void load() {
        try (InputStream in =
                FootstepCrushHandler.class.getResourceAsStream("/titans/effects.json")) {
            JsonObject o =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject()
                            .getAsJsonObject("crunch");
            depth.clear();
            cracked.clear();
            rules.clear();
            for (var e : o.getAsJsonObject("depth").entrySet())
                depth.put(e.getKey(), e.getValue().getAsDouble());
            if (o.has("cracks"))
                for (var e : o.getAsJsonObject("cracks").entrySet())
                    cracked.put(e.getKey(), e.getValue().getAsDouble());
            for (var e : o.entrySet())
                if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber())
                    rules.put(e.getKey(), e.getValue().getAsDouble());
            on = rule("on", 1) != 0;
        } catch (Exception e) {
            TitanEngine.log(
                    "effects.json has no usable \"crunch\" (" + e + "): steps break nothing");
            on = false;
        }
    }

    static double rule(String k, double d) {
        return rules.getOrDefault(k, d);
    }

    static double depth(String cls) {
        return on ? depth.getOrDefault(cls, 0.0) : 0;
    }

    static double materialDensity(TitanBody k) {
        if (k == null || k.shape == null) return 1.0;
        return switch (k.shape.kind.id()) {
            case "sloth" -> 0.22;
            case "bear", "frostbear", "redwood", "mantis", "stag", "hedgehog", "porcupine" -> 0.78;
            case "sandmole", "toad", "magmatoad", "seal", "whale", "kraken" -> 0.92;
            default -> 1.22;
        };
    }

    static int attachedBlocks(@Nullable TitanPart root) {
        if (root == null) return 0;
        int total = 0;
        for (TitanPart p : TitanEngine.parts) {
            if ((p.state == TitanPart.State.ATTACHED || p.state == TitanPart.State.HOVER)
                    && TitanEngine.root(p) == root) {
                total += p.blocks.size();
            }
        }
        return total;
    }

    static double impactForce(
            @Nullable TitanPart root, TitanBody k, String cls, double impactSpeed) {
        if (k == null) return 0;
        int blocks = attachedBlocks(root);
        double vol = blocks > 0 ? (blocks / 3500.0) : Math.pow(Math.max(0.3, k.scale), 3.0);
        double mass = vol * materialDensity(k);
        return mass * Math.max(0.0, impactSpeed);
    }

    public interface Land {
        int id(int x, int y, int z);

        boolean solid(int id);

        boolean tree(int id);

        boolean breaks(int x, int y, int z, int id);

        boolean loose(int id);
    }

    public record Sole(Vector3d at, Quaterniond rot, double half, double heel, double toe) {
        private Vector3d front() {
            Vector3d f = rot.transform(new Vector3d(0, 0, 1));
            f.y = 0;
            return f.normalize();
        }

        public double off(double x, double z) {
            double dx = x - at.x, dz = z - at.z;
            if (half <= 0) return Math.hypot(dx, dz) - toe;
            Vector3d f = front();
            double along = dx * f.x + dz * f.z,
                    side = Math.abs(dx * f.z - dz * f.x),
                    r = 0.45 * half;
            double a = Math.max(heel + r - along, along - toe + r), b = side - half + r;
            return (a <= 0 || b <= 0 ? Math.max(a, b) : Math.hypot(a, b)) - r;
        }

        double along(double x, double z) {
            if (half <= 0) return 0.5;
            Vector3d f = front();
            return KinematicRig.clamp(
                    ((x - at.x) * f.x + (z - at.z) * f.z - heel) / (toe - heel), 0, 1);
        }

        public double height(double x, double z) {
            Vector3d n = rot.transform(new Vector3d(0, 1, 0));
            return at.y - ((x - at.x) * n.x + (z - at.z) * n.z) / Math.max(0.5, n.y);
        }
    }

    public static final class Print {
        Sole sole;
        public int sinks;
        public String why = "";
        public final List<int[]> under = new ArrayList<>(),
                rim = new ArrayList<>(),
                pushed = new ArrayList<>(),
                cracked = new ArrayList<>(),
                touched = new ArrayList<>();
        public final Map<Long, Integer> floor = new HashMap<>();
    }

    public static final class Trodden {
        public final Map<Long, Integer> floor = new HashMap<>();
        public final Set<Long> rim = new HashSet<>();

        public void add(Print p) {
            if (floor.size() > 300000) {
                floor.clear();
                rim.clear();
            }
            floor.putAll(p.floor);
            for (List<int[]> l : List.of(p.rim, p.pushed))
                for (int[] c : l) rim.add(TitanShape.key(c[0], 0, c[2]));
        }
    }

    static Print plan(
            Sole s,
            int deep,
            double scale,
            Land w,
            Trodden old,
            List<Sole> others,
            boolean chest,
            long seed) {
        Print p = new Print();
        p.sole = s;
        int rim = (int) rule("rim", 3),
                leave = (int) rule("leave", 4),
                R =
                        (int)
                                Math.ceil(
                                        (s.half <= 0
                                                        ? s.toe
                                                        : Math.hypot(
                                                                s.half, Math.max(-s.heel, s.toe)))
                                                + rim
                                                + 1);
        int cx = (int) Math.floor(s.at.x),
                cz = (int) Math.floor(s.at.z),
                over = (int) Math.ceil(rule("crushes", 5) * scale);
        List<int[]> cols = new ArrayList<>(), ring = new ArrayList<>();
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double q = s.off(x + 0.5, z + 0.5);
                boolean mine = false;
                if (chest) for (Sole o : others) mine |= o.off(x + 0.5, z + 0.5) < 1.5;
                if (mine) continue;
                if (q < 0.35) cols.add(new int[] {x, z});
                else if (q < rim + 0.35) ring.add(new int[] {x, z});
            }
        int d = deep;
        for (int[] c : cols) {
            double h = s.height(c[0] + 0.5, c[1] + 0.5);
            Integer was = old.floor.get(TitanShape.key(c[0], 0, c[1]));
            while (d > 0 && was != null && Math.round(h - d) < was) {
                d--;
                p.why = "trodden before";
            }
            for (; d > 0; d--) {
                int low = (int) Math.round(h - d);
                boolean ok = true, any = false;
                for (int y = low; y < h + 1; y++) {
                    int id = w.id(c[0], y, c[1]);
                    if (id == Integer.MIN_VALUE) {
                        p.why = "not loaded";
                        return p;
                    }
                    if (id != 0) {
                        any = true;
                        ok &= w.breaks(c[0], y, c[1], id);
                    }
                }
                if (!any) break;
                if (!ok) {
                    p.why = "protected";
                    continue;
                }
                for (int y = low - 1; y >= low - leave && ok; y--)
                    ok = w.solid(w.id(c[0], y, c[1]));
                if (ok) break;
                p.why = "thin ground";
            }
        }
        p.sinks = d;
        if (d == 0 && !p.why.equals("trodden before")) return p;
        TitanShape.Noise noise = new TitanShape.Noise(TitanShape.Noise.mix(seed));
        Set<Long> trunks = new HashSet<>();
        for (int[] c : cols) {
            int low = (int) Math.round(s.height(c[0] + 0.5, c[1] + 0.5) - d);
            boolean ground = false;
            for (int y = low + over; y >= low; y--) {
                int id = w.id(c[0], y, c[1]);
                if (id == 0 || id == Integer.MIN_VALUE || !w.breaks(c[0], y, c[1], id)) continue;
                p.under.add(new int[] {c[0], y, c[1], id});
                if (w.tree(id)) trunks.add(TitanShape.key(c[0], y, c[1]));
                ground |= w.solid(id);
            }
            if (ground && d > 0) p.floor.put(TitanShape.key(c[0], 0, c[1]), low);
        }
        fell(p, trunks, w);
        Map<int[], Double> when = new IdentityHashMap<>();
        for (int[] c : p.under)
            when.put(
                    c,
                    s.along(c[0] + 0.5, c[2] + 0.5)
                            + 0.35 * noise.u(c[0], c[1], c[2])
                            - 0.02 * (c[1] - s.at.y));
        p.under.sort((a, b) -> Double.compare(when.get(a), when.get(b)));
        if (d == 0) return p;
        for (int[] c : ring) {
            double x = c[0] + 0.5,
                    z = c[1] + 0.5,
                    q = s.off(x, z),
                    u = noise.u(c[0], 1, c[1]),
                    wild =
                            KinematicRig.clamp(
                                    0.5 + 1.1 * noise.value(x * 0.28, 7.3, z * 0.28), 0, 1);
            boolean mine = false;
            for (Sole o : others) mine |= o.off(x, z) < 1;
            if (mine || q > 1.2 + (rim - 0.9) * wild + 0.5 * u) continue;
            int h = (int) Math.round(s.height(x, z)), top = Integer.MIN_VALUE;
            for (int y = h + 2; y >= h - 3; y--) {
                int id = w.id(c[0], y, c[1]);
                if (id == Integer.MIN_VALUE) break;
                if (w.solid(id)) {
                    top = y;
                    break;
                }
            }
            if (top == Integer.MIN_VALUE) continue;
            long k = TitanShape.key(c[0], 0, c[1]);
            int id = w.id(c[0], top, c[1]), up = w.id(c[0], top + 1, c[1]);
            boolean once = !old.rim.contains(k) && !old.floor.containsKey(k),
                    firm = w.breaks(c[0], top, c[1], id);
            boolean plant =
                    up != 0 && !w.solid(up) && !w.tree(up) && w.breaks(c[0], top + 1, c[1], up);
            for (int y = top - 1; y >= top - leave && firm; y--)
                firm = w.solid(w.id(c[0], y, c[1]));
            if (once
                    && firm
                    && (up == 0 || plant)
                    && q < 0.5 + 2.3 * wild * wild + 0.5 * u
                    && u < 0.35 + 0.6 * wild) {
                if (plant) p.rim.add(new int[] {c[0], top + 1, c[1], up});
                p.rim.add(new int[] {c[0], top, c[1], id});
            } else if (once
                    && firm
                    && (up == 0 || plant)
                    && q < 2.7
                    && u < 0.45
                    && w.loose(id)
                    && w.breaks(c[0], top + 1, c[1], id))
                p.pushed.add(new int[] {c[0], top + 1, c[1], id});
            else
                p.cracked.add(
                        new int[] {
                            c[0], top, c[1], (int) KinematicRig.clamp(18 + 22 * q + 25 * u, 10, 90)
                        });
        }
        return p;
    }

    public static Print cracks(Sole s, double much, Land w) {
        Print p = new Print();
        p.sole = s;
        int
                R =
                        (int)
                                Math.ceil(
                                        (s.half <= 0
                                                        ? s.toe
                                                        : Math.hypot(
                                                                s.half, Math.max(-s.heel, s.toe)))
                                                + 2),
                cx = (int) Math.floor(s.at.x),
                cz = (int) Math.floor(s.at.z);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double q = s.off(x + 0.5, z + 0.5),
                        u = ((x * 73856093) ^ (z * 19349663)) >>> 8 & 1023;
                u /= 1023;
                if (q > 1.6 || u > much * (q < 0.3 ? 1 : 0.55)) continue;
                int h = (int) Math.round(s.height(x + 0.5, z + 0.5));
                for (int y = h + 1; y >= h - 2; y--) {
                    int id = w.id(x, y, z);
                    if (id == Integer.MIN_VALUE) break;
                    if (w.solid(id)) {
                        if (w.breaks(x, y, z, id))
                            p.cracked.add(
                                    new int[] {x, y, z, (int) (25 + 30 * Math.max(0, q) + 30 * u)});
                        break;
                    }
                }
            }
        return p;
    }

    static void fell(Print p, Set<Long> trunks, Land w) {
        if (trunks.isEmpty()) return;
        ArrayDeque<Long> todo = new ArrayDeque<>(trunks);
        Set<Long> seen = new HashSet<>(trunks);
        int low = Integer.MAX_VALUE, most = (int) rule("treeBlocks", 900);
        for (int[] c : p.under) seen.add(TitanShape.key(c[0], c[1], c[2]));
        for (long k : trunks) low = Math.min(low, TitanShape.ky(k));
        while (!todo.isEmpty() && most > 0) {
            long k = todo.poll();
            for (int i = 0; i < 27 && most > 0; i++) {
                int x = TitanShape.kx(k) + i % 3 - 1,
                        y = TitanShape.ky(k) + i / 3 % 3 - 1,
                        z = TitanShape.kz(k) + i / 9 - 1;
                long n = TitanShape.key(x, y, z);
                if (y <= low || !seen.add(n)) continue;
                int id = w.id(x, y, z);
                if (id <= 0 || !w.tree(id) || !w.breaks(x, y, z, id)) continue;
                p.under.add(new int[] {x, y, z, id});
                todo.add(n);
                most--;
            }
        }
    }

    static final class Press {
        final Print p;
        final int ticks;
        int t, done;
        private double sunk;

        Press(Print p, double scale, double run) {
            this.p = p;
            ticks =
                    Math.max(
                            3,
                            (int)
                                    Math.round(
                                            rule("seconds", 0.2)
                                                    * 30
                                                    * Math.sqrt(scale)
                                                    * (1 - 0.4 * run)));
        }

        List<int[]> next() {
            t++;
            int to = (int) Math.ceil(p.under.size() * Math.min(1, (double) t / ticks));
            List<int[]> l = p.under.subList(done, Math.max(done, to));
            done = Math.max(done, to);
            return l;
        }

        boolean half() {
            return t == (ticks + 1) / 2;
        }

        double sink() {
            double to = p.sinks * KinematicRig.ease(Math.min(1, (t - 1.0) / ticks)), by = to - sunk;
            sunk = to;
            return by;
        }

        boolean over() {
            return t > ticks;
        }
    }

    static Sole sole(KinematicRig.Limb l, double s) {
        Vector3d at = new Vector3d(l.swinging ? l.target() : l.at);
        return l.end == null
                ? new Sole(at, new Quaterniond(), 0, 0, 3.2 * s)
                : new Sole(
                        at,
                        l.swinging ? l.lands() : new Quaterniond(l.footRot),
                        l.half,
                        l.heel,
                        l.toe);
    }

    static int deep(String cls, double run) {
        return (int) Math.round(depth(cls) * (1 + (rule("sprint", 1.5) - 1) * run));
    }

    public static final Map<World, Trodden> trodden = new WeakHashMap<>();
    private static final List<Job> jobs = new ArrayList<>();

    private record Job(
            World w,
            Press press,
            @Nullable KinematicRig.Limb limb,
            String who,
            double scale,
            double[] ms) {}

    private record Crack(World w, double until, int[] sec, short[] at) {}

    private static final List<Crack> cracks = new ArrayList<>();

    static void step(
            World w, TitanPart root, @Nullable KinematicRig.Limb l, Vector3d at, double run) {
        TitanBody k = root.walker;
        if (k == null || TitanCombatController.nearSpawn(w, at)) return;
        {
            Live iceCheck = new Live(w);
            StoneTerrainAdapter wetCheck = new StoneTerrainAdapter(w);
            int cx0 = (int) Math.floor(at.x),
                    cy0 = (int) Math.floor(at.y),
                    cz0 = (int) Math.floor(at.z);
            for (int dy = -2; dy <= 1; dy++) {
                if (wetCheck.wet(cx0, cy0 + dy, cz0)) return;
                int bid = iceCheck.id(cx0, cy0 + dy, cz0);
                if (bid > 0) {
                    String bn = TitanEngine.blockName(bid);
                    if (bn.startsWith("Rock_Ice")
                            || bn.startsWith("Ice_")
                            || (bn.startsWith("Soil_Snow")
                                    && (wetCheck.wet(cx0, cy0 + dy - 1, cz0)
                                            || wetCheck.wet(cx0 + 2, cy0 + dy - 1, cz0)
                                            || wetCheck.wet(cx0 - 2, cy0 + dy - 1, cz0)
                                            || wetCheck.wet(cx0, cy0 + dy - 1, cz0 + 2)
                                            || wetCheck.wet(cx0, cy0 + dy - 1, cz0 - 2)))) {
                        return;
                    }
                }
            }
        }
        if (k.hollow() && l != null) {
            if (on) crack(w, cracks(sole(l, k.scale), rule("claws", 0.22), new Live(w)));
            return;
        }
        double stepSpeed = Math.max(k.speed(), run * 4.2 + (l == null ? 6.5 : 0.0));
        double force = impactForce(root, k, root.className, stepSpeed);
        int maxDepth = Math.max(1, l == null ? 2 : deep(root.className, run));
        int effDepth =
                force < 24.0 ? 0 : Math.min(maxDepth, force >= 120.0 ? 3 : force >= 65.0 ? 2 : 1);
        TitanEngine.log(
                String.format(
                        "FORCE %s: blocks=%d density=%.2f speed=%.2f -> force=%.2f depth=%d",
                        root.name,
                        attachedBlocks(root),
                        materialDensity(k),
                        stepSpeed,
                        force,
                        effDepth));
        if (effDepth <= 0) {
            if (on && force >= 8.0) {
                double much =
                        Math.min(
                                0.65,
                                Math.max(
                                        cracked.getOrDefault(root.className, 0.20),
                                        (force - 6.0) * 0.03));
                crack(
                        w,
                        cracks(
                                l == null
                                        ? new Sole(
                                                new Vector3d(at),
                                                new Quaterniond(),
                                                0,
                                                0,
                                                rule("chest", 8) * k.scale)
                                        : sole(l, k.scale),
                                much,
                                new Live(w)));
            }
            return;
        }
        long t0 = System.nanoTime();
        double s = k.scale;
        Sole sole =
                l == null
                        ? new Sole(new Vector3d(at), new Quaterniond(), 0, 0, rule("chest", 8) * s)
                        : sole(l, s);
        List<Sole> others = new ArrayList<>();
        for (KinematicRig.Limb o : k.limbs()) if (o != l && o.alive()) others.add(sole(o, s));
        Trodden old = trodden.computeIfAbsent(w, q -> new Trodden());
        Print p =
                plan(
                        sole,
                        effDepth,
                        s,
                        new Live(w),
                        old,
                        others,
                        l == null,
                        TitanEngine.rng.nextLong());
        if (root.fight != null && l != null) root.fight.underfoot(sole, p.sinks);
        if (p.under.isEmpty() && p.rim.isEmpty()) {
            if (!p.why.isEmpty()) TitanEngine.log("CRUNCH " + root.name + ": nothing, " + p.why);
            return;
        }
        old.add(p);
        Live land = new Live(w);
        List<int[]> trees = new ArrayList<>();
        if (TerrainImpactHandler.n("on", 1) != 0)
            p.under.removeIf(c -> land.tree(c[3]) && trees.add(c));
        if (!trees.isEmpty()) TerrainImpactHandler.underfoot(w, root, s, trees, at);
        if (l != null) l.gives(p.sinks);
        crack(w, p);
        jobs.add(
                new Job(
                        w,
                        new Press(p, s, run),
                        l,
                        root.name,
                        s,
                        new double[] {(System.nanoTime() - t0) / 1e6, 0}));
    }

    public static boolean busy(World w) {
        for (Job j : jobs) if (j.w == w) return true;
        for (Crack c : cracks) if (c.w == w) return true;
        return false;
    }

    public static void work(World w) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (Job j : new ArrayList<>(jobs)) {
            if (j.w != w) continue;
            long t0 = System.nanoTime();
            Press q = j.press;
            Print p = q.p;
            int burst = Math.max(1, p.under.size() / (int) Math.max(1, rule("bursts", 14))),
                    n = q.done;
            for (int[] c : q.next())
                BlockReleaseQueue.set(
                        w,
                        c[0],
                        c[1],
                        c[2],
                        c[3],
                        0,
                        0,
                        0,
                        n++ % burst == 0 ? 0 : BlockReleaseQueue.SILENT);
            if (q.half()) {
                n = 0;
                for (int[] c : p.rim)
                    BlockReleaseQueue.set(
                            w,
                            c[0],
                            c[1],
                            c[2],
                            c[3],
                            0,
                            0,
                            0,
                            n++ % 5 == 0 ? 0 : BlockReleaseQueue.SILENT);
                for (int[] c : p.pushed)
                    if (!someone(w, c))
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], 0, c[3], 0, 0, BlockReleaseQueue.SILENT);
            }
            double by = q.sink();
            if (j.limb != null) j.limb.sink(by);
            j.ms[1] = Math.max(j.ms[1], (System.nanoTime() - t0) / 1e6);
            if (!q.over()) continue;
            if (j.limb != null) j.limb.sunk();
            jobs.remove(j);
            TitanEngine.log(
                    String.format(
                            "CRUNCH %s: %d blocks under its %s, sinks %d%s, rim %d broken %d pushed"
                                    + " up %d cracked | planned in %.1f ms, worst tick %.1f ms, %d"
                                    + " ticks",
                            j.who,
                            p.under.size(),
                            j.limb == null
                                    ? "chest"
                                    : j.limb.end != null ? j.limb.end.name : j.limb.lower.name,
                            p.sinks,
                            p.why.isEmpty() ? "" : " (" + p.why + ")",
                            p.rim.size(),
                            p.pushed.size(),
                            p.cracked.size(),
                            j.ms[0],
                            j.ms[1],
                            q.t));
        }
        for (Crack c : new ArrayList<>(cracks))
            if (c.w == w && now() > c.until) {
                cracks.remove(c);
                show(w, c.sec, c.at, null);
            }
    }

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    public static boolean someone(World w, int[] c) {
        for (PlayerRef p : w.getPlayerRefs()) {
            if (p.getTransform() == null) continue;
            Vector3d v = p.getTransform().getPosition();
            if (Math.abs(v.x - c[0] - 0.5) < 0.9
                    && Math.abs(v.z - c[2] - 0.5) < 0.9
                    && c[1] + 1 > v.y
                    && c[1] < v.y + 1.9) return true;
        }
        return false;
    }

    private static boolean isIce(int id) {
        return id > 0 && BreakMaterial.of(id) == BreakMaterial.ICE;
    }

    public static boolean iceYields(double load, int thickness) {
        return load > thickness * thickness;
    }

    private static boolean iceStep(World w, TitanPart root, Sole sole, double run) {
        if (root != null && root.walker != null) return false;
        TitanBody k = root.walker;
        Live land = new Live(w);
        int cx = (int) Math.floor(sole.at.x), cz = (int) Math.floor(sole.at.z);
        int y = (int) Math.floor(sole.at.y);
        for (int probe = 0; probe < 4 && !isIce(land.id(cx, y, cz)); probe++) y--;
        if (!isIce(land.id(cx, y, cz))) return false;
        int supports = 0;
        for (KinematicRig.Limb leg : k.limbs()) if (leg.contact && leg.alive()) supports++;
        double load =
                Math.pow(k.scale, 3)
                        * (k.heavyCrusher() || k.scale >= 0.72 ? 12 : 4)
                        * (1 + Math.min(2, run) * 0.2)
                        / Math.max(1, supports);
        int baseR = (int) Math.ceil(Math.max(sole.half, Math.max(-sole.heel, sole.toe)));
        int crackR = Math.min(10, baseR + 4);
        int breakR = Math.min(7, baseR + 2);
        List<int[]> plate = new ArrayList<>(), crackedIce = new ArrayList<>();
        java.util.Set<Long> visited = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        queue.add(new int[] {cx, cz});
        while (!queue.isEmpty()) {
            int[] pos = queue.remove();
            int x = pos[0], z = pos[1];
            double dist = Math.hypot(x - cx, z - cz);
            double jag = 0.65 * Math.sin(x * 1.3 + z * 0.9);
            if (dist > crackR + jag || !visited.add(TitanShape.key(x, y, z))) continue;
            int depth = 0;
            while (depth < 5 && isIce(land.id(x, y - depth, z))) depth++;
            if (depth == 0
                    || depth == 5
                    || land.id(x, y - depth, z) > 0
                    || k.rock == null
                    || !k.rock.wet(x, y - depth, z)
                    || k.rock.hot(x, y - depth, z)) continue;
            boolean clear = true;
            for (int j = 0; j < depth; j++) clear &= land.breaks(x, y - j, z, land.id(x, y - j, z));
            if (!clear) continue;
            int dmg = dist <= baseR + 1 ? 25 : 55;
            crackedIce.add(new int[] {x, y, z, dmg});
            if (dist <= breakR + jag && iceYields(load, depth))
                for (int j = 0; j < depth; j++)
                    plate.add(new int[] {x, y - j, z, land.id(x, y - j, z)});
            queue.add(new int[] {x + 1, z});
            queue.add(new int[] {x - 1, z});
            queue.add(new int[] {x, z + 1});
            queue.add(new int[] {x, z - 1});
        }
        if (crackedIce.isEmpty()) return false;
        crack(w, crackedIce);
        if (plate.size() >= 4) {
            @SuppressWarnings("unchecked")
            List<int[]>[] quadrants =
                    new List[] {
                        new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()
                    };
            for (int[] c : plate) {
                double dx = c[0] - cx, dz = c[2] - cz;
                quadrants[(dx >= 0 ? 1 : 0) | (dz >= 0 ? 2 : 0)].add(c);
            }
            var es = w.getEntityStore().getStore();
            Vector3d hitCenter = new Vector3d(cx + 0.5, y + 0.5, cz + 0.5);
            SleepingTitanManager.hear(es, "snap", hitCenter, 1.0);
            SleepingTitanManager.sea(w, "splash", hitCenter, 1.15, y);
            SleepingTitanManager.dust(es, "tear", hitCenter, 0.25, "Rock_Ice_Permafrost");
            int floes = 0;
            for (List<int[]> floe : quadrants) {
                if (floe.size() < 4 || floes >= 2) {
                    for (int[] c : floe)
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    continue;
                }
                Vector3d mid = new Vector3d();
                for (int[] c : floe) mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                mid.div(floe.size());
                Vector3d out = new Vector3d(mid.x - hitCenter.x, 0, mid.z - hitCenter.z);
                if (out.lengthSquared() < 0.01) out.set(1, 0, 0);
                else out.normalize();
                Vector3d vel = new Vector3d(out.x * 1.35, -0.35, out.z * 1.35);
                Vector3d spin = new Vector3d(0, (TitanEngine.rng.nextDouble() - 0.5) * 0.4, 0);
                DebrisSnapshotManager.knocks(w, root, floe, mid, vel, spin, k.scale);
                floes++;
            }
            TitanEngine.log(
                    "ICE SHATTER "
                            + root.name
                            + " cells="
                            + plate.size()
                            + " floes="
                            + floes
                            + " at="
                            + TitanEngine.formatVector(hitCenter));
        }
        return true;
    }

    private static void crack(World w, Print p) {
        crack(w, p.cracked);
    }

    public static void crack(World w, java.util.Collection<int[]> cracked) {
        Map<Long, List<int[]>> by = new HashMap<>();
        for (int[] c : cracked)
            by.computeIfAbsent(
                            TitanShape.key(c[0] >> 5, c[1] >> 5, c[2] >> 5), k -> new ArrayList<>())
                    .add(c);
        for (Map.Entry<Long, List<int[]>> e : by.entrySet()) {
            List<int[]> l = e.getValue();
            short[] at = new short[l.size()];
            float[] left = new float[at.length];
            for (int i = 0; i < at.length; i++) {
                int[] c = l.get(i);
                at[i] = (short) ChunkUtil.indexBlock(c[0], c[1], c[2]);
                left[i] = c[3] / 100f;
            }
            int[] sec = {
                TitanShape.kx(e.getKey()), TitanShape.ky(e.getKey()), TitanShape.kz(e.getKey())
            };
            show(w, sec, at, left);
            cracks.add(new Crack(w, now() + rule("crackSeconds", 12), sec, at));
        }
    }

    private static void show(World w, int[] sec, short[] at, @Nullable float[] left) {
        double far = rule("crackRange", 96);
        UpdateBlockDamages packet = null;
        for (PlayerRef p : w.getPlayerRefs()) {
            if (p.getTransform() == null
                    || p.getReference() == null
                    || !p.getReference().isValid()
                    || !p.getChunkTracker().isLoaded(w.getChunkStore(), sec[0], sec[1], sec[2]))
                continue;
            if (left != null
                    && p.getTransform()
                                    .getPosition()
                                    .distance(sec[0] * 32 + 16, sec[1] * 32 + 16, sec[2] * 32 + 16)
                            > far) continue;
            if (packet == null) {
                BlockDamageCmd[] c = new BlockDamageCmd[at.length];
                for (int i = 0; i < c.length; i++)
                    c[i] =
                            new BlockDamageCmd(
                                    at[i],
                                    left == null ? 1 : left[i],
                                    left == null ? 1 : left[i] - 1);
                packet =
                        new UpdateBlockDamages(
                                w.getChunkStore().getNetworkId(), sec[0], sec[1], sec[2], c);
            }
            p.getPacketHandler().writeNoCache(packet);
        }
    }

    public static final class Live implements Land {
        private static final Map<Integer, Integer> sorts =
                new java.util.concurrent.ConcurrentHashMap<>();
        private final World w;
        private final SleepingTitanManager.Eye eye;
        private final Map<Integer, Boolean> may = new HashMap<>();

        public Live(World w) {
            this.w = w;
            eye = new SleepingTitanManager.Eye(w);
        }

        public void forget() {
            eye.forget();
        }

        private static int sort(int id) {
            return sorts.computeIfAbsent(
                    id,
                    i -> {
                        String n = TitanEngine.blockName(i);
                        boolean
                                wood =
                                        n.startsWith("Wood_")
                                                && (n.contains("Trunk")
                                                        || n.contains("Branch")
                                                        || n.contains("Roots")),
                                plant = n.startsWith("Plant_");
                        return (TitanEngine.isSolid(i) && !plant && !wood ? 1 : 0)
                                | (wood || plant && n.contains("Leaves") ? 2 : 0)
                                | (n.startsWith("Soil_")
                                                || n.startsWith("Rock_")
                                                        && !n.startsWith("Rock_Gem")
                                                        && !n.contains("Crystal")
                                                        && !n.contains("Brick")
                                        ? 4
                                        : 0);
                    });
        }

        @Override
        public int id(int x, int y, int z) {
            return eye.at(x, y, z) ? eye.blocks.get(x, y, z) : Integer.MIN_VALUE;
        }

        @Override
        public boolean solid(int id) {
            return id > 0 && (sort(id) & 1) != 0;
        }

        @Override
        public boolean tree(int id) {
            return id > 0 && (sort(id) & 2) != 0;
        }

        @Override
        public boolean loose(int id) {
            return id > 0 && (sort(id) & 4) != 0;
        }

        @Override
        public boolean breaks(int x, int y, int z, int id) {
            return id > 0
                    && !OreDistribution.is(id)
                    && may.computeIfAbsent(
                            id, i -> SleepingTitanManager.unbreakable(w, Set.of(i)) == null)
                    && TitanCombatController.mayChange(w, eye, x, y, z);
        }
    }

    private static Path file;

    public static void settings(Path folder) {
        file = folder.resolve("crunch.json");
        try {
            if (Files.exists(file))
                on =
                        JsonParser.parseString(Files.readString(file))
                                .getAsJsonObject()
                                .get("on")
                                .getAsBoolean();
        } catch (Exception e) {
            TitanEngine.log("could not read " + file + ": " + e);
        }
    }

    public static void set(boolean now, Consumer<String> reply) {
        on = now;
        String saved = "";
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{\"on\": " + now + "}");
        } catch (Exception e) {
            saved = ", but it could not be saved: " + e;
        }
        reply.accept(
                "the steps of Titans "
                        + (now ? "break" : "no longer break")
                        + " the ground"
                        + saved);
    }

    private FootstepCrushHandler() {}
}
