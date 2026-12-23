package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.world.DesertDunesAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Vector3d;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public final class DuneWake {
    static final class Col {
        int x, z, low, top;
        int[] id, rot;
        int[] put, putRot;
        boolean ice;
        long back;
        String who;
        transient boolean going;
    }

    private static final class Track {
        double x = Double.NaN, z, yaw, near;
        boolean on, ice;
        long seen;
        int sunk, back, left, cut;
        double ms, worst;
        int ticks, most;
        long from;
        long told;
        final List<String> why = new ArrayList<>();
    }

    private static final class Dig {
        final String who;
        final double[] req;
        int state = 1, count;
        final ArrayDeque<int[]> cols = new ArrayDeque<>(), cells = new ArrayDeque<>();
        boolean scanned, ice;
        String why = "";
        final List<int[]> dug = new ArrayList<>();

        Dig(String who, double[] req) {
            this.who = who;
            this.req = req;
        }
    }

    private static final class Den {
        final Map<Long, Col> cols = new LinkedHashMap<>();
        final ArrayDeque<Object[]> jobs = new ArrayDeque<>();
        final Map<String, Track> tracks = new HashMap<>();
        final Map<String, Dig> digs = new HashMap<>();
        long now;
        boolean loaded, dirty;
        final Random rng = new Random(7);
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();
    private static final java.util.Set<World> looked = ConcurrentHashMap.newKeySet();

    private static Den den(World w) {
        return dens.computeIfAbsent(w, q -> new Den());
    }

    private static double n(String key, double d) {
        return SwimmerBody.number("dune", key, d);
    }

    private static double n(boolean ice, String key, double d) {
        return SwimmerBody.number(ice ? "glacier" : "dune", key, d);
    }

    private static long key(int x, int z) {
        return (long) x << 32 ^ z & 0xffffffffL;
    }

    static void head(World w, String who, double x, double z, double yaw, double near, boolean on) {
        head(w, who, x, z, yaw, near, on, false);
    }

    public static void head(
            World w,
            String who,
            double x,
            double z,
            double yaw,
            double near,
            boolean on,
            boolean ice) {
        Den d = den(w);
        Track t =
                d.tracks.computeIfAbsent(
                        who,
                        q -> {
                            Track a = new Track();
                            a.from = System.nanoTime();
                            return a;
                        });
        t.ice = ice;
        if (on && !Double.isNaN(t.x) && t.on) {
            double dx = x - t.x,
                    dz = z - t.z,
                    len = Math.hypot(dx, dz),
                    half = Math.floor(n(ice, "wakeWide", 5) / 2);
            if (len < 20)
                for (double f = 0; f <= len; f += 0.5) {
                    double px = t.x + dx * f / Math.max(1e-9, len),
                            pz = t.z + dz * f / Math.max(1e-9, len),
                            cs = Math.cos(yaw),
                            sn = Math.sin(yaw);
                    for (double c = -half; c <= half; c++) {
                        int bx = (int) Math.floor(px + cs * c), bz = (int) Math.floor(pz - sn * c);
                        long k = key(bx, bz);
                        if (!d.cols.containsKey(k) && d.cols.size() < 4000) {
                            Col c0 = new Col();
                            c0.x = bx;
                            c0.z = bz;
                            c0.who = who;
                            c0.ice = ice;
                            c0.going = true;
                            d.cols.put(k, c0);
                            d.jobs.add(new Object[] {"sink", c0, near});
                        }
                    }
                }
        }
        t.x = x;
        t.z = z;
        t.yaw = yaw;
        t.near = near;
        t.on = on;
        t.seen = d.now;
    }

    static int dig(World w, String who, double[] req) {
        return dig(w, who, req, false);
    }

    public static int dig(World w, String who, double[] req, boolean ice) {
        Den d = den(w);
        String k = who + "/" + (int) req[0] + "/" + (int) req[1];
        Dig g = d.digs.get(k);
        if (g == null) {
            g = new Dig(who, req.clone());
            g.ice = ice;
            d.digs.put(k, g);
            plan(g);
        }
        return g.state;
    }

    public static String sand(String kind) {
        return switch (kind) {
            case "splash", "blow" -> "puffs";
            case "ring" -> "stir";
            case "pour" -> "step";
            case "song" -> "dunesong";
            case "bubbles", "birds" -> "";
            default -> kind;
        };
    }

    public static String ice(String kind) {
        return switch (kind) {
            case "splash" -> "icebits";
            case "blow" -> "breath";
            case "ring" -> "stir";
            case "pour" -> "shed";
            case "song" -> "icesong";
            case "bubbles", "birds" -> "";
            case "puffs" -> "icebits";
            default -> kind;
        };
    }

    public static void tick(World w) {
        Den d = dens.get(w);
        if (d == null) {
            if (!looked.add(w) || !Files.exists(file(w))) return;
            d = den(w);
        }
        d.now++;
        if (!d.loaded) {
            d.loaded = true;
            load(w, d);
        }
        int looked = 0;
        for (Col c : d.cols.values()) {
            if (++looked > 64) break;
            if (!c.going && c.back <= d.now) {
                c.going = true;
                d.jobs.add(new Object[] {"back", c});
            }
        }
        long t0 = System.nanoTime();
        int per = (int) n("wakePerTick", 260), done = 0;
        double ms = n("wakeMs", 2);
        while (!d.jobs.isEmpty() && done < per && (System.nanoTime() - t0) / 1e6 < ms) {
            Object[] j = d.jobs.poll();
            done +=
                    j[0].equals("sink")
                            ? sink(w, d, (Col) j[1], (double) j[2])
                            : back(w, d, (Col) j[1]);
        }
        for (Dig g : d.digs.values())
            if (g.state == 1 && done < per && (System.nanoTime() - t0) / 1e6 < ms)
                done += work(w, d, g, per - done, t0, ms);
        double took = (System.nanoTime() - t0) / 1e6;
        for (Track t : d.tracks.values())
            if (d.now - t.seen < 2) {
                t.ms += took;
                t.worst = Math.max(t.worst, took);
                t.most = Math.max(t.most, done);
                t.ticks++;
            }
        if (d.dirty && d.now % 60 == 0) {
            d.dirty = false;
            write(w, d);
        }
        for (Iterator<Map.Entry<String, Track>> it = d.tracks.entrySet().iterator();
                it.hasNext(); ) {
            Map.Entry<String, Track> e = it.next();
            Track t = e.getValue();
            if (t.on && d.now - t.seen < 2 && d.now % 60 == 0 && !Double.isNaN(t.x))
                SafeExecutor.on(
                        w,
                        () ->
                                SleepingTitanManager.sea(
                                        w,
                                        "stir",
                                        new Vector3d(t.x, t.near + 1, t.z),
                                        2.2,
                                        t.near - 4));
            boolean gone = d.now - t.seen > 200;
            if (t.ticks > 0 && (d.now - t.told > 1800 || gone)) tell(e.getKey(), t, d.now);
            if (gone) it.remove();
        }
        if (d.now % 600 == 0) d.digs.values().removeIf(g -> g.state != 1);
    }

    private static void tell(String who, Track t, long now) {
        double secs = Math.max(0.001, (System.nanoTime() - t.from) / 1e9);
        TitanEngine.log(
                String.format(
                        "WAKE %s: %d columns sunk, %d put back, %d left as they were%s; %d blocks"
                            + " dug | %.1f ms in %d ticks, at most %.2f ms and %d blocks in one |"
                            + " %.0f blocks a second",
                        who,
                        t.sunk,
                        t.back,
                        t.left,
                        t.why.isEmpty() ? "" : " (" + String.join(", ", t.why) + ")",
                        t.cut,
                        t.ms,
                        t.ticks,
                        t.worst,
                        t.most,
                        (2.0 * (t.sunk + t.back) + t.cut) / secs));
        t.sunk = t.back = t.left = t.cut = t.ticks = t.most = 0;
        t.ms = t.worst = 0;
        t.why.clear();
        t.told = now;
        t.from = System.nanoTime();
    }

    private static void why(Den d, String who, String why) {
        Track t = d.tracks.get(who);
        if (t != null) {
            t.left++;
            if (!t.why.contains(why) && t.why.size() < 4) t.why.add(why);
        }
    }

    private static int sink(World w, Den d, Col c, double near) {
        if (c.ice) return heave(w, d, c, near);
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        boolean[] sand = new boolean[1];
        double top = new DesertDunesAdapter(w).top(c.x, c.z, (int) Math.floor(near), sand);
        int deep = (int) n("wakeDeep", 2);
        String no = null;
        if (Double.isNaN(top)) no = "not loaded";
        else if (PlayerClaimTracker.lives(w, c.x, c.z, n("wakeKeeps", 12)) != null)
            no = "somebody lives there";
        int g = (int) top - 1, hi = g;
        if (no == null) {
            for (int y = g - deep + 1; y <= g && no == null; y++)
                if (!eye.at(c.x, y, c.z) || DesertDunesAdapter.of(eye.blocks.get(c.x, y, c.z)) != 1)
                    no = "not loose sand";
            while (no == null && hi < g + 7) {
                if (!eye.at(c.x, hi + 1, c.z)) {
                    no = "not loaded";
                    break;
                }
                byte b = DesertDunesAdapter.of(eye.blocks.get(c.x, hi + 1, c.z));
                if (b == 0) break;
                if (b != 3) {
                    no = "something hangs over it";
                    break;
                }
                hi++;
            }
            if (no == null && hi >= g + 7) no = "too much stands on it";
        }
        int low = g - deep + 1;
        if (no == null) {
            BurrowController.Put made = PlayerClaimTracker.put(w);
            c.id = new int[hi - low + 1];
            c.rot = new int[hi - low + 1];
            for (int y = low; y <= hi && no == null; y++) {
                eye.at(c.x, y, c.z);
                int id = eye.blocks.get(c.x, y, c.z);
                c.id[y - low] = id;
                c.rot[y - low] = eye.blocks.getRotationIndex(c.x, y, c.z);
                if (eye.blocks.getFiller(c.x, y, c.z) != 0
                        || eye.extra(c.x, y, c.z)
                        || made.at(c.x, y, c.z, id))
                    no = "somebody's or a part of something bigger";
                if (y > g)
                    for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                        if (eye.at(c.x + o[0], y, c.z + o[1])
                                && eye.blocks.getFiller(c.x + o[0], y, c.z + o[1]) != 0)
                            no = "beside a part of something bigger";
            }
        }
        if (no != null) {
            d.cols.remove(key(c.x, c.z));
            why(d, c.who, no);
            return 1;
        }
        c.low = low;
        c.top = hi;
        int n = 0;
        for (int y = hi; y >= low; y--) {
            int want = y + deep <= hi ? c.id[y + deep - low] : 0,
                    rot = y + deep <= hi ? c.rot[y + deep - low] : 0;
            if (want == c.id[y - low] && rot == c.rot[y - low]) continue;
            BlockReleaseQueue.set(
                    w, c.x, y, c.z, c.id[y - low], want, rot, 0, BlockReleaseQueue.SILENT | 8);
            n++;
        }
        double keep = KinematicRig.lerp(n("wakeFrom", 25), n("wakeTo", 35), d.rng.nextDouble());
        c.back = d.now + (long) (keep * 30);
        c.going = false;
        d.dirty = true;
        Track t = d.tracks.get(c.who);
        if (t != null) {
            t.sunk++;
            if (d.rng.nextInt(10) < 3) {
                double y = c.top - deep + 1;
                SafeExecutor.on(
                        w,
                        () ->
                                SleepingTitanManager.sea(
                                        w,
                                        "puffs",
                                        new Vector3d(c.x + 0.5, y, c.z + 0.5),
                                        1.2,
                                        y - 3));
            }
        }
        return Math.max(1, n);
    }

    private static int heave(World w, Den d, Col c, double near) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        boolean[] icy = new boolean[1];
        double top = new DesertDunesAdapter(w, true).top(c.x, c.z, (int) Math.floor(near), icy);
        int deep = (int) n(true, "wakeDeep", 2);
        String no = null;
        if (Double.isNaN(top)) no = "not loaded";
        else if (!icy[0]) no = "not ice";
        else if (PlayerClaimTracker.lives(w, c.x, c.z, n(true, "wakeKeeps", 12)) != null)
            no = "somebody lives there";
        int g = (int) top - 1, low = g - deep + 1, hi = g + deep;
        if (no == null) {
            BurrowController.Put made = PlayerClaimTracker.put(w);
            c.id = new int[hi - low + 1];
            c.rot = new int[hi - low + 1];
            for (int y = low; y <= hi && no == null; y++) {
                if (!eye.at(c.x, y, c.z)) {
                    no = "not loaded";
                    break;
                }
                int id = eye.blocks.get(c.x, y, c.z);
                c.id[y - low] = id;
                c.rot[y - low] = eye.blocks.getRotationIndex(c.x, y, c.z);
                byte b = DesertDunesAdapter.of(id, true);
                if (y <= g ? b != 1 : b != 0) no = y <= g ? "not ice" : "something stands on it";
                else if (eye.blocks.getFiller(c.x, y, c.z) != 0
                        || eye.extra(c.x, y, c.z)
                        || made.at(c.x, y, c.z, id))
                    no = "somebody's or a part of something bigger";
            }
        }
        if (no != null) {
            d.cols.remove(key(c.x, c.z));
            why(d, c.who, no);
            return 1;
        }
        c.low = low;
        c.top = hi;
        c.put = new int[c.id.length];
        c.putRot = new int[c.id.length];
        for (int y = low; y <= hi; y++) {
            int from = y - deep >= low ? y - deep : y;
            c.put[y - low] = c.id[from - low];
            c.putRot[y - low] = c.rot[from - low];
        }
        liftTo(w, c, g + 1, hi + 1);
        int n = 0;
        for (int y = hi; y >= low; y--) {
            if (c.put[y - low] == c.id[y - low] && c.putRot[y - low] == c.rot[y - low]) continue;
            BlockReleaseQueue.set(
                    w,
                    c.x,
                    y,
                    c.z,
                    c.id[y - low],
                    c.put[y - low],
                    c.putRot[y - low],
                    0,
                    BlockReleaseQueue.SILENT | 8);
            n++;
        }
        double keep =
                KinematicRig.lerp(
                        n(true, "wakeFrom", 25), n(true, "wakeTo", 35), d.rng.nextDouble());
        c.back = d.now + (long) (keep * 30);
        c.going = false;
        d.dirty = true;
        Track t = d.tracks.get(c.who);
        if (t != null) {
            t.sunk++;
            if (d.rng.nextInt(10) < 3) {
                double y = hi + 1;
                SafeExecutor.on(
                        w,
                        () ->
                                SleepingTitanManager.sea(
                                        w,
                                        "icebits",
                                        new Vector3d(c.x + 0.5, y, c.z + 0.5),
                                        1.2,
                                        y - 3));
            }
        }
        return Math.max(1, n);
    }

    private static void liftTo(World w, Col c, int from, int to) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (PlayerRef pr : w.getPlayerRefs()) {
            Ref<EntityStore> ref = pr.getReference();
            if (ref == null || !ref.isValid() || ref.getStore() != es || pr.getTransform() == null)
                continue;
            Vector3d p = pr.getTransform().getPosition();
            if (p.x + 0.3 < c.x
                    || p.x - 0.3 > c.x + 1
                    || p.z + 0.3 < c.z
                    || p.z - 0.3 > c.z + 1
                    || p.y < from - 0.5
                    || p.y > to + 1.5
                    || p.y >= to) continue;
            es.putComponent(
                    ref,
                    Teleport.getComponentType(),
                    Teleport.createForPlayer(
                            new Vector3d(p.x, to + 0.05, p.z), pr.getTransform().getRotation()));
        }
    }

    private static int back(World w, Den d, Col c) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int deep = c.id.length > 0 ? Math.min(c.id.length, (int) n(c.ice, "wakeDeep", 2)) : 0;
        for (int y = c.low; y <= c.top; y++)
            if (!eye.at(c.x, y, c.z)) {
                c.going = false;
                c.back = d.now + 150;
                return 1;
            }
        if (!c.ice) lift(w, c);
        int n = 0;
        for (int y = c.low; y <= c.top; y++) {
            int
                    set =
                            c.put != null
                                    ? c.put[y - c.low]
                                    : y + deep <= c.top ? c.id[y + deep - c.low] : 0,
                    now = eye.blocks.get(c.x, y, c.z);
            if (now != set
                    || now == c.id[y - c.low]
                            && eye.blocks.getRotationIndex(c.x, y, c.z) == c.rot[y - c.low])
                continue;
            BlockReleaseQueue.set(
                    w,
                    c.x,
                    y,
                    c.z,
                    now,
                    c.id[y - c.low],
                    c.rot[y - c.low],
                    0,
                    BlockReleaseQueue.SILENT | 8);
            n++;
        }
        d.cols.remove(key(c.x, c.z));
        d.dirty = true;
        Track t = d.tracks.get(c.who);
        if (t != null) t.back++;
        return Math.max(1, n);
    }

    private static void lift(World w, Col c) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        for (PlayerRef pr : w.getPlayerRefs()) {
            Ref<EntityStore> ref = pr.getReference();
            if (ref == null || !ref.isValid() || ref.getStore() != es || pr.getTransform() == null)
                continue;
            Vector3d p = pr.getTransform().getPosition();
            if (p.x + 0.3 < c.x
                    || p.x - 0.3 > c.x + 1
                    || p.z + 0.3 < c.z
                    || p.z - 0.3 > c.z + 1
                    || p.y < c.low - 0.5
                    || p.y > c.top + 1.5) continue;
            int ground = c.low + 1;
            for (int y = c.low; y <= c.top; y++)
                if (DesertDunesAdapter.of(c.id[y - c.low]) != 3 && c.id[y - c.low] != 0)
                    ground = y + 1;
            if (p.y >= ground) continue;
            es.putComponent(
                    ref,
                    Teleport.getComponentType(),
                    Teleport.createForPlayer(
                            new Vector3d(p.x, ground + 0.05, p.z),
                            pr.getTransform().getRotation()));
            TitanEngine.log(
                    "WAKE "
                            + c.who
                            + ": lifts "
                            + pr.getUsername()
                            + " out of the sand that comes back");
        }
    }

    private static void plan(Dig g) {
        double[] r = g.req;
        if (r[0] == 2) {
            double R = r[4];
            for (int x = (int) Math.floor(r[2] - R); x <= r[2] + R; x++)
                for (int z = (int) Math.floor(r[3] - R); z <= r[3] + R; z++) {
                    double f = Math.hypot(x + 0.5 - r[2], z + 0.5 - r[3]) / R;
                    if (f < 1) g.cols.add(new int[] {x, z, (int) Math.round(r[5] * (1 - f * f))});
                }
            return;
        }
        double px = r[2], pz = r[3], yaw = r[4], sn = Math.sin(yaw), cs = Math.cos(yaw), rim = r[6];
        int m = (int) r[7];
        double a0 = r[8], a1 = r[8 + 2 * (m - 1)], most = 0;
        for (int i = 0; i < m; i++) most = Math.max(most, r[9 + 2 * i]);
        double reach = Math.max(Math.abs(a0), Math.abs(a1)) + most + 2;
        for (int x = (int) Math.floor(px - reach); x <= px + reach; x++)
            for (int z = (int) Math.floor(pz - reach); z <= pz + reach; z++) {
                double dx = x + 0.5 - px,
                        dz = z + 0.5 - pz,
                        a = dx * sn + dz * cs,
                        l = dx * cs - dz * sn;
                double hi = Math.max(a0, a1) + 2, lo = Math.min(a0, a1) - 2;
                if (a > hi || a < lo) continue;
                double wide = 0;
                for (int i = 0; i + 1 < m; i++) {
                    double b0 = r[8 + 2 * i], b1 = r[10 + 2 * i];
                    if ((a - b0) * (a - b1) <= 0) {
                        double u = (a - b0) / (b1 - b0 == 0 ? 1 : b1 - b0);
                        wide = KinematicRig.lerp(r[9 + 2 * i], r[11 + 2 * i], u);
                    }
                }
                boolean end = a > hi - rim || a < lo + rim;
                if (Math.abs(l) <= wide + 2 && (end || Math.abs(l) >= wide - rim))
                    g.cols.add(new int[] {x, z, (int) Math.round(r[5])});
            }
    }

    private static int work(World w, Den d, Dig g, int left, long t0, double ms) {
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int done = 0, reads = 0;
        double near = g.req[0] == 1 ? g.req[5] : Double.NaN;
        DesertDunesAdapter dunes = new DesertDunesAdapter(w, g.ice);
        while (!g.scanned
                && !g.cols.isEmpty()
                && reads < 3000
                && (System.nanoTime() - t0) / 1e6 < ms) {
            int[] c = g.cols.poll();
            reads += 20;
            if (PlayerClaimTracker.lives(w, c[0], c[1], n(g.ice, "wakeKeeps", 12)) != null) {
                if (g.req[0] == 1) {
                    refuse(d, g, "somebody lives there");
                    return done;
                }
                continue;
            }
            boolean[] s = new boolean[1];
            double top =
                    dunes.top(
                            c[0],
                            c[1],
                            (int)
                                    Math.floor(
                                            Double.isNaN(near)
                                                    ? g.req[0] == 2 ? groundNear(w, c[0], c[1]) : 0
                                                    : near),
                            s);
            if (Double.isNaN(top)) {
                if (g.req[0] == 1) {
                    refuse(d, g, "not loaded");
                    return done;
                }
                continue;
            }
            int from = g.req[0] == 1 ? c[2] : (int) top - c[2];
            for (int y = (int) top + 6; y >= from; y--) {
                if (!eye.at(c[0], y, c[1])) continue;
                int id = eye.blocks.get(c[0], y, c[1]);
                byte b = DesertDunesAdapter.of(id, g.ice);
                if (b == 0) continue;
                if (b == 4
                        || eye.extra(c[0], y, c[1])
                        || eye.blocks.getFiller(c[0], y, c[1]) != 0) {
                    if (g.req[0] == 1) {
                        refuse(d, g, "rock or something built stands there");
                        return done;
                    }
                    break;
                }
                g.cells.add(
                        new int[] {c[0], y, c[1], id, eye.blocks.getRotationIndex(c[0], y, c[1])});
            }
            if (g.req[0] == 1 && g.cells.size() > n(g.ice, "troughMost", 30000)) {
                refuse(
                        d,
                        g,
                        "too much "
                                + (g.ice ? "ice" : "sand")
                                + ": more than "
                                + (int) n(g.ice, "troughMost", 30000)
                                + " blocks");
                return done;
            }
        }
        if (!g.scanned && g.cols.isEmpty()) {
            g.scanned = true;
            g.count = g.cells.size();
            TitanEngine.log(
                    String.format(
                            "WAKE %s: digs %s, %d blocks",
                            g.who,
                            g.req[0] == 1 ? "the trough it comes up in" : "the hole it leaves",
                            g.count));
        }
        if (!g.scanned) return done;
        while (!g.cells.isEmpty() && done < left && (System.nanoTime() - t0) / 1e6 < ms) {
            int[] c = g.cells.poll();
            if (BlockReleaseQueue.set(
                    w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT | 8)) {
                done++;
                if (g.ice) g.dug.add(c);
            }
        }
        Track t = d.tracks.get(g.who);
        if (t != null) t.cut += done;
        if (g.cells.isEmpty()) {
            g.state = 2;
            if (g.ice && !g.dug.isEmpty()) {
                GlacierIce.dug(w, g.who, g.dug);
                g.dug.clear();
            }
        }
        return Math.max(1, done);
    }

    private static double groundNear(World w, int x, int z) {
        for (Track t : den(w).tracks.values()) if (!Double.isNaN(t.x)) return t.near;
        return 100;
    }

    private static void refuse(Den d, Dig g, String why) {
        g.state = -1;
        g.why = why;
        g.cells.clear();
        g.cols.clear();
        TitanEngine.log("WAKE " + g.who + ": does not dig there: " + why);
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-wake.json");
    }

    private static void write(World w, Den d) {
        try {
            List<Col> down = new ArrayList<>();
            for (Col c : d.cols.values()) if (c.id != null) down.add(c);
            Path f = file(w);
            if (down.isEmpty()) {
                Files.deleteIfExists(f);
                return;
            }
            Path t = f.resolveSibling(f.getFileName() + ".new");
            Files.writeString(t, new Gson().toJson(down));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            TitanEngine.log("WAKE: could not write " + file(w) + ": " + e);
        }
    }

    private static void load(World w, Den d) {
        try {
            if (!Files.exists(file(w))) return;
            Col[] all = new Gson().fromJson(Files.readString(file(w)), Col[].class);
            if (all == null) return;
            for (Col c : all) {
                c.going = true;
                d.cols.put(key(c.x, c.z), c);
                d.jobs.add(new Object[] {"back", c});
            }
            TitanEngine.log(
                    "WAKE: "
                            + all.length
                            + " columns of sand left down before the last stop are put back");
        } catch (Exception e) {
            TitanEngine.log("WAKE: could not read " + file(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) write(e.getKey(), e.getValue());
    }

    private DuneWake() {}
}
