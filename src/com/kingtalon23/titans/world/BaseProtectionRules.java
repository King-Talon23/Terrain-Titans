package com.kingtalon23.titans.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import org.joml.Vector3d;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.annotation.Nullable;

public final class BaseProtectionRules {

    static JsonObject rules = new JsonObject();

    public static void load() {
        try (InputStream in = BaseProtectionRules.class.getResourceAsStream("/titans/bases.json")) {
            if (in == null) {
                TitanEngine.log("bases.json missing from the jar; built-in numbers");
                return;
            }
            rules =
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                            .getAsJsonObject();
        } catch (Exception e) {
            TitanEngine.log("bases.json failed to load (" + e + "); built-in numbers");
        }
    }

    public static double n(String key, double d) {
        return rules.has(key) ? MoveLibrary.num(rules.get(key)) : d;
    }

    static double n(String group, String key, double d) {
        return rules.has(group) ? MoveLibrary.num(rules.getAsJsonObject(group), key, d) : d;
    }

    public static double of(TitanSpecies k, String key, double d, double scale) {
        JsonObject o = rules.has("kinds") ? rules.getAsJsonObject("kinds") : null;
        return scale
                * (o == null || !o.has(k.id())
                        ? d
                        : MoveLibrary.num(o.getAsJsonObject(k.id()), key, d));
    }

    public static double berth(TitanSpecies k, double scale) {
        return Math.max(150.0, of(k, "berth", 150, scale) + n("margin", 4));
    }

    static class Eight {
        static final double[] X = new double[8], Z = new double[8];

        static {
            for (int i = 0; i < 8; i++) {
                X[i] = Math.round(1e9 * Math.cos(i * Math.PI / 4)) / 1e9;
                Z[i] = Math.round(1e9 * Math.sin(i * Math.PI / 4)) / 1e9;
            }
        }

        final double[] h;

        Eight(double[] h) {
            this.h = h;
        }

        double far(double x, double z) {
            double d = -1e9;
            for (int i = 0; i < 8; i++) d = Math.max(d, x * X[i] + z * Z[i] - h[i]);
            return d;
        }

        Eight wider(double by) {
            double[] n = h.clone();
            for (int i = 0; i < 8; i++) n[i] += by;
            return new Eight(n);
        }

        boolean meets(Eight o) {
            for (int i = 0; i < 8; i++) if (h[i] < -o.h[i + 4 & 7]) return false;
            return true;
        }

        Eight with(Eight o) {
            double[] n = new double[8];
            for (int i = 0; i < 8; i++) n[i] = Math.max(h[i], o.h[i]);
            return new Eight(n);
        }

        double narrow() {
            double d = 1e9;
            for (int i = 0; i < 4; i++) d = Math.min(d, h[i] + h[i + 4]);
            return d;
        }

        double[] corner(int i) {
            int j = i + 1 & 7;
            double det = X[i] * Z[j] - X[j] * Z[i];
            return new double[] {
                (h[i] * Z[j] - h[j] * Z[i]) / det, (X[i] * h[j] - X[j] * h[i]) / det
            };
        }

        double area() {
            double a = 0;
            double[] p = corner(7);
            for (int i = 0; i < 8; i++) {
                double[] q = corner(i);
                a += p[0] * q[1] - q[0] * p[1];
                p = q;
            }
            return Math.abs(a) / 2;
        }

        @Nullable
        double[] cut(double ax, double az, double bx, double bz) {
            double in = 0, out = 1;
            for (int i = 0; i < 8; i++) {
                double p = ax * X[i] + az * Z[i] - h[i], q = bx * X[i] + bz * Z[i] - h[i];
                if (p >= 0 && q >= 0) return null;
                if (p > 0) in = Math.max(in, p / (p - q));
                else if (q > 0) out = Math.min(out, p / (p - q));
                if (in >= out) return null;
            }
            return new double[] {in, out};
        }
    }

    public static final class Base extends Eight {
        int blocks, low = 999, high = -1;
        String why = "";

        Base(double[] h) {
            super(h);
        }

        public double x() {
            return (h[0] - h[4]) / 2;
        }

        public double z() {
            return (h[2] - h[6]) / 2;
        }

        @Override
        public String toString() {
            return String.format(
                    "%d blocks round %.0f %.0f, %.0f by %.0f: %s",
                    blocks, x(), z(), h[0] + h[4], h[2] + h[6], why);
        }
    }

    static final int TILE = 8;

    private static final class Tile {
        final int x, z;
        int blocks, floor, low = 999, high = -1, levels;
        double homely;
        double since;

        Tile(int x, int z) {
            this.x = x;
            this.z = z;
        }

        boolean core() {
            return homely > 0 || levels >= n("levels", 3) || floor >= n("floorLeast", 48);
        }
    }

    private final Map<Long, Tile[]> tiles = new HashMap<>();
    private final Map<Long, Double> ages = new HashMap<>();
    private final Map<Long, Double> claimedBeds = new ConcurrentHashMap<>();
    private volatile boolean bedsDirty, bedsChanged;
    public volatile double clock;
    final BlockMarkSet placed, old;
    private volatile List<Base> all = List.of();
    private volatile List<Base> stand = List.of();
    private volatile int version;
    private double next = 1e18;
    private boolean ever;
    public volatile double stands = 2880;

    public BaseProtectionRules(BlockMarkSet placed, BlockMarkSet old) {
        this.placed = placed;
        this.old = old;
    }

    public void claimBed(int x, int y, int z) {
        if (claimedBeds.putIfAbsent(TitanShape.key(x, y, z), clock) == null) {
            bedsDirty = true;
            bedsChanged = true;
        }
    }

    public void unclaimBed(int x, int y, int z) {
        if (claimedBeds.remove(TitanShape.key(x, y, z)) != null) {
            bedsDirty = true;
            bedsChanged = true;
        }
    }

    boolean hasClaimedBeds() {
        return !claimedBeds.isEmpty();
    }

    boolean bedsDirty() {
        return bedsDirty;
    }

    boolean hasClaimedBedAt(int x, int y, int z) {
        return claimedBeds.containsKey(TitanShape.key(x, y, z));
    }

    boolean due() {
        return !ever || bedsChanged || clock >= next;
    }

    boolean known() {
        return version > 0;
    }

    List<Base> all() {
        return all;
    }

    public List<Base> standing() {
        return stand;
    }

    public synchronized void work() {
        bedsChanged = false;
        ever = true;
        double now = clock, n = 1e18;
        List<Base> allBeds = new ArrayList<>(), activeBeds = new ArrayList<>();
        for (Map.Entry<Long, Double> e : claimedBeds.entrySet()) {
            long k = e.getKey();
            double since = e.getValue();
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            double[] h = new double[8];
            for (int i = 0; i < 8; i++)
                h[i] =
                        (x + 0.5) * Eight.X[i]
                                + (z + 0.5) * Eight.Z[i]
                                + 0.5 * (Math.abs(Eight.X[i]) + Math.abs(Eight.Z[i]));
            Base b = new Base(h);
            b.blocks = 1;
            b.low = y;
            b.high = y;
            b.why = "claimed bed";
            allBeds.add(b);
            if (now - since >= stands) activeBeds.add(b);
            else n = Math.min(n, since + stands);
        }
        all = List.copyOf(allBeds);
        stand = List.copyOf(activeBeds);
        next = n;
        version++;
    }

    synchronized void settle() {
        for (Map.Entry<Long, Double> e : ages.entrySet())
            e.setValue(Math.min(e.getValue(), clock - stands));
        for (Map.Entry<Long, Double> e : claimedBeds.entrySet())
            e.setValue(Math.min(e.getValue(), clock - stands));
        bedsDirty = true;
        bedsChanged = true;
        next = clock;
    }

    private int[] cells(long column) {
        int[] a = placed.cells(column), b = old.cells(column);
        if (b.length == 0) return a;
        LongOpenHashSet have = new LongOpenHashSet(a.length * 2);
        for (int c : a) have.add(c & 0xfffff);
        int[] l = Arrays.copyOf(a, a.length + b.length);
        int n = a.length;
        for (int c : b) if (have.add(c & 0xfffff)) l[n++] = c;
        return n == l.length ? l : Arrays.copyOf(l, n);
    }

    private static double homely(int kind) {
        return switch (kind) {
            case BlockMarkSet.BED -> n("bed", 3);
            case BlockMarkSet.BENCH -> n("bench", 1.5);
            case BlockMarkSet.CHEST -> n("chest", 1);
            case BlockMarkSet.DOOR -> n("door", 1);
            default -> 0;
        };
    }

    private void tiles(long column) {
        int cx = (int) (column >> 32), cz = (int) column;
        Tile[] t = new Tile[16];
        long[] level = new long[16 * 6], floor = new long[16];
        for (int c : cells(column)) {
            int kind = c >> 20 & 7, x = c & 31, z = c >> 5 & 31, y = c >> 10 & 1023;
            if (kind == BlockMarkSet.LITTLE) continue;
            int i = x >> 3 | z >> 3 << 2;
            if (t[i] == null) t[i] = new Tile((cx << 2) + (x >> 3), (cz << 2) + (z >> 3));
            t[i].blocks++;
            t[i].homely += homely(kind);
            t[i].low = Math.min(t[i].low, y);
            t[i].high = Math.max(t[i].high, y);
            if (y < 384) level[i * 6 + (y >> 6)] |= 1L << (y & 63);
            floor[i] |= 1L << (x & 7 | (z & 7) << 3);
        }
        boolean any = false;
        for (int i = 0; i < 16; i++) {
            long k = BlockMarkSet.key((cx << 2) + (i & 3), (cz << 2) + (i >> 2));
            if (t[i] == null || t[i].blocks < n("tileLeast", 3) && t[i].homely == 0) {
                t[i] = null;
                ages.remove(k);
                continue;
            }
            any = true;
            for (int j = 0; j < 6; j++) t[i].levels += Long.bitCount(level[i * 6 + j]);
            t[i].floor = Long.bitCount(floor[i]);
            boolean was = old.all().contains(column) && noted(column, i);
            t[i].since = was ? -1e15 : ages.computeIfAbsent(k, q -> clock);
        }
        if (any) tiles.put(column, t);
        else tiles.remove(column);
    }

    private boolean noted(long column, int tile) {
        for (int c : old.cells(column))
            if ((c & 31) >> 3 == (tile & 3)
                    && (c >> 5 & 31) >> 3 == tile >> 2
                    && c >> 20 != BlockMarkSet.LITTLE) return true;
        return false;
    }

    private List<Base> cluster(boolean old) {
        double now = clock;
        Map<Long, Tile> use = new HashMap<>();
        for (Tile[] t : tiles.values())
            for (Tile a : t)
                if (a != null && (!old || now - a.since >= stands))
                    use.put(BlockMarkSet.key(a.x, a.z), a);
        List<Base> out = new ArrayList<>();
        Set<Long> done = new java.util.HashSet<>();
        for (Map.Entry<Long, Tile> e : use.entrySet()) {
            if (!e.getValue().core() || !done.add(e.getKey())) continue;
            List<Tile> l = new ArrayList<>();
            ArrayDeque<Tile> todo = new ArrayDeque<>();
            todo.add(e.getValue());
            while (!todo.isEmpty()) {
                Tile a = todo.poll();
                l.add(a);
                if (!a.core()) continue;
                for (int dx = -2; dx <= 2; dx++)
                    for (int dz = -2; dz <= 2; dz++) {
                        long k = BlockMarkSet.key(a.x + dx, a.z + dz);
                        Tile b = use.get(k);
                        if (b == null
                                || !b.core() && Math.max(Math.abs(dx), Math.abs(dz)) > 1
                                || !done.add(k)) continue;
                        todo.add(b);
                    }
            }
            Base b = judge(l);
            if (b != null) out.add(b);
        }
        return List.copyOf(out);
    }

    @Nullable
    private Base judge(List<Tile> l) {
        int blocks = 0;
        double homely = 0, noted = 0;
        boolean before = false;
        for (Tile t : l) {
            blocks += t.blocks;
            homely += t.homely;
        }
        for (Tile t : l)
            if (old.all().contains(BlockMarkSet.key(t.x >> 2, t.z >> 2)))
                for (int c : old.cells(BlockMarkSet.key(t.x >> 2, t.z >> 2)))
                    if ((c & 31) >> 3 == (t.x & 3)
                            && (c >> 5 & 31) >> 3 == (t.z & 3)
                            && c >> 20 != BlockMarkSet.LITTLE) {
                        noted += homely(c >> 20 & 7);
                        before = true;
                    }
        boolean lived = noted >= n("noted", 4);
        if (!lived && blocks < Math.min(n("homelyBlocks", 20), n("roomBlocks", 60))) return null;
        Map<Long, List<Tile>> by = new HashMap<>();
        for (Tile t : l)
            by.computeIfAbsent(BlockMarkSet.key(t.x >> 2, t.z >> 2), k -> new ArrayList<>()).add(t);
        double[] h = new double[8];
        Arrays.fill(h, -1e9);
        Base b = new Base(h);
        LongOpenHashSet has = new LongOpenHashSet(blocks * 2), floor = new LongOpenHashSet();
        long[] cell = new long[blocks];
        int n = 0;
        for (Map.Entry<Long, List<Tile>> e : by.entrySet()) {
            int in = 0;
            for (Tile t : e.getValue()) in |= 1 << (t.x & 3 | (t.z & 3) << 2);
            int cx = (int) (e.getKey() >> 32) << 5, cz = (int) (long) e.getKey() << 5;
            for (int c : cells(e.getKey())) {
                int x = c & 31, z = c >> 5 & 31, y = c >> 10 & 1023;
                if (c >> 20 == BlockMarkSet.LITTLE || (in >> (x >> 3 | z >> 3 << 2) & 1) == 0)
                    continue;
                x += cx;
                z += cz;
                for (int i = 0; i < 8; i++)
                    h[i] =
                            Math.max(
                                    h[i],
                                    (x + 0.5) * Eight.X[i]
                                            + (z + 0.5) * Eight.Z[i]
                                            + 0.5 * (Math.abs(Eight.X[i]) + Math.abs(Eight.Z[i])));
                b.low = Math.min(b.low, y);
                b.high = Math.max(b.high, y);
                long k = TitanShape.key(x, y, z);
                if (n < cell.length) cell[n++] = k;
                has.add(k);
                floor.add(TitanShape.key(x, 0, z));
            }
        }
        if (n == 0) return null;
        b.blocks = n;
        if (before) for (int i = 0; i < 8; i++) h[i] += n("notedWide", 10);
        if (lived) {
            b.why = String.format("from before: beds, benches and chests worth %.1f", noted);
            return b;
        }
        if (homely >= n("homely", 3) && n >= n("homelyBlocks", 20)) {
            b.why = String.format("beds, benches, chests and doors worth %.1f", homely);
            return b;
        }
        if (n >= n("roomBlocks", 60)) {
            int r = rooms(cell, n, has, (int) n("rooms", 8));
            if (r >= n("rooms", 8)) {
                b.why = "it has rooms";
                return b;
            }
        }
        if (n >= n("bulk", 250)
                && b.narrow() >= n("bulkNarrow", 10)
                && floor.size() >= n("bulkFill", 0.25) * b.area()) {
            b.why = "so many blocks in one place";
            return b;
        }
        return null;
    }

    private static int rooms(long[] cell, int n, LongOpenHashSet has, int most) {
        int got = 0, wide = (int) n("roomWide", 12), skip = Math.max(1, n / 40000);
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int i = 0; i < n && got < most; i += skip) {
            int x = TitanShape.kx(cell[i]), y = TitanShape.ky(cell[i]), z = TitanShape.kz(cell[i]);
            if (has.contains(TitanShape.key(x, y - 1, z))
                    || has.contains(TitanShape.key(x, y - 2, z))
                    || !seen.add(TitanShape.key(x, 0, z))) continue;
            int walls = 0;
            for (int d = 0; d < 4; d++)
                for (int k = 1; k <= wide; k++)
                    if (has.contains(
                            TitanShape.key(
                                    x + (d == 0 ? k : d == 1 ? -k : 0),
                                    y - 2,
                                    z + (d == 2 ? k : d == 3 ? -k : 0)))) {
                        walls++;
                        break;
                    }
            if (walls >= 3) got++;
        }
        return got;
    }

    synchronized void save(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path f = dir.resolve("ages"), t = dir.resolve("ages.new");
        try (DataOutputStream o =
                new DataOutputStream(
                        new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(t))))) {
            o.writeInt(2);
            o.writeDouble(clock);
            o.writeInt(ages.size());
            for (Map.Entry<Long, Double> e : ages.entrySet()) {
                o.writeLong(e.getKey());
                o.writeDouble(e.getValue());
            }
            o.writeInt(claimedBeds.size());
            for (Map.Entry<Long, Double> e : claimedBeds.entrySet()) {
                o.writeLong(e.getKey());
                o.writeDouble(e.getValue());
            }
        }
        bedsDirty = false;
        Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
    }

    @Nullable
    synchronized String read(Path dir) {
        Path f = dir.resolve("ages");
        if (!Files.exists(f)) return null;
        try (DataInputStream i =
                new DataInputStream(
                        new BufferedInputStream(new GZIPInputStream(Files.newInputStream(f))))) {
            int ver = i.readInt();
            if (ver != 1 && ver != 2) throw new IOException("not one of these files");
            clock = i.readDouble();
            for (int n = i.readInt(); n > 0; n--) ages.put(i.readLong(), i.readDouble());
            if (ver >= 2) {
                for (int n = i.readInt(); n > 0; n--) claimedBeds.put(i.readLong(), i.readDouble());
                bedsChanged = true;
            }
            return null;
        } catch (Exception e) {
            clock = Math.max(clock, 1e6);
            return "ages: " + e + "; what stands there counts as new";
        }
    }

    private final Map<Integer, Ban> bans = new ConcurrentHashMap<>();

    public Ban ban(double berth, double round) {
        int k = (int) Math.round(berth * 2) << 12 | (int) Math.round(round * 2);
        Ban b = bans.get(k);
        int v = version;
        if (b == null || b.version != v)
            bans.put(k, b = new Ban(stand, k / 4096 / 2.0, (k & 4095) / 2.0, v));
        return b;
    }

    public static final class Ban {
        final List<Base> bases;
        final List<Eight> zones = new ArrayList<>();
        public final double berth, round;
        private final int version;

        Ban(List<Base> bases, double berth, double round, int version) {
            this.bases = bases;
            this.berth = berth;
            this.round = round;
            this.version = version;
            for (Base b : bases) {
                Eight z = b.wider(berth);
                for (boolean more = true; more; ) {
                    more = false;
                    for (int i = 0; i < zones.size(); i++)
                        if (zones.get(i).meets(z.wider(2 * round + 2))) {
                            z = z.with(zones.remove(i));
                            more = true;
                            break;
                        }
                }
                zones.add(z);
            }
        }

        public boolean none() {
            return zones.isEmpty();
        }

        public double far(double x, double z) {
            double d = 1e9;
            for (Eight e : zones) d = Math.min(d, e.far(x, z));
            return d;
        }

        public double house(double x, double z) {
            double d = 1e9;
            for (Base b : bases) d = Math.min(d, b.far(x, z));
            return d;
        }

        @Nullable
        public Base nearest(double x, double z) {
            Base n = null;
            for (Base b : bases) if (n == null || b.far(x, z) < n.far(x, z)) n = b;
            return n;
        }

        public boolean free(double ax, double az, double bx, double bz, double beside) {
            for (Eight e : zones)
                if ((beside == 0 ? e : e.wider(beside)).cut(ax, az, bx, bz) != null) return false;
            return true;
        }

        public double[] out(double x, double z, double more) {
            for (int n = 0; n < 4; n++) {
                Eight in = null;
                for (Eight e : zones)
                    if (e.far(x, z) < more && (in == null || e.far(x, z) < in.far(x, z))) in = e;
                if (in == null) break;
                int side = 0;
                double least = -1e9;
                for (int i = 0; i < 8; i++) {
                    double d = x * Eight.X[i] + z * Eight.Z[i] - in.h[i];
                    if (d > least) {
                        least = d;
                        side = i;
                    }
                }
                x += Eight.X[side] * (more + 0.01 - least);
                z += Eight.Z[side] * (more + 0.01 - least);
            }
            return new double[] {x, z};
        }

        @Nullable
        public double[] way(double px, double pz, double gx, double gz) {
            if (zones.isEmpty()) return null;
            boolean moved = false;
            if (far(px, pz) < 0) return out(px, pz, round + 3);
            for (Eight e : zones) {
                if (e.far(gx, gz) >= 0) continue;
                double[] c = e.wider(1).cut(gx, gz, px, pz);
                double u = c == null ? 0 : c[1], x = gx + (px - gx) * u, z = gz + (pz - gz) * u;
                gx = x;
                gz = z;
                moved = true;
            }
            if (far(gx, gz) < 0) {
                double[] o = out(gx, gz, 1);
                gx = o[0];
                gz = o[1];
            }
            if (free(px, pz, gx, gz, 0)) return moved ? new double[] {gx, gz} : null;
            double[] v = round(px, pz, gx, gz);
            return v != null ? v : new double[] {px, pz};
        }

        @Nullable
        public double[] edge(double px, double pz, double gx, double gz, double more) {
            if (far(gx, gz) >= more) return null;
            for (Eight e : zones) {
                if (e.far(gx, gz) >= more) continue;
                double[] c = e.wider(more).cut(gx, gz, px, pz);
                double u = c == null ? 0 : c[1];
                gx += (px - gx) * u;
                gz += (pz - gz) * u;
            }
            return out(gx, gz, more);
        }

        private static final double TRIES = Math.PI / 24;

        public double turn(double px, double pz, double want, double far, int[] was) {
            if (zones.isEmpty()) return want;
            if (far(px, pz) < 0) {
                double[] o = out(px, pz, round + 3);
                double w = Math.atan2(o[0] - px, o[1] - pz), off = KinematicRig.wrap(want - w);
                return Math.abs(off) < 1.1 ? want : KinematicRig.wrap(w + Math.signum(off) * 1.1);
            }
            double room = Math.min(round, Math.max(0, far(px, pz) - 0.5));
            if (free(px, pz, px + Math.sin(want) * far, pz + Math.cos(want) * far, room)) {
                was[0] = 0;
                return want;
            }
            for (int i = 1; i <= 24; i++)
                for (int k = 0; k < 2; k++) {
                    int side = was[0] == 0 ? k == 0 ? 1 : -1 : k == 0 ? was[0] : -was[0];
                    if (was[0] != 0 && side != was[0] && i < 15) continue;
                    double a = want + side * i * TRIES;
                    if (free(px, pz, px + Math.sin(a) * far, pz + Math.cos(a) * far, room)) {
                        was[0] = side;
                        return KinematicRig.wrap(a);
                    }
                }
            return Math.atan2(out(px, pz, 1e4)[0] - px, out(px, pz, 1e4)[1] - pz);
        }

        public double keep(double px, double pz, double yaw, double want, double ahead) {
            if (zones.isEmpty()
                    || far(px, pz) < 0
                    || free(px, pz, px + Math.sin(yaw) * ahead, pz + Math.cos(yaw) * ahead, 0))
                return want;
            for (int i = 1; i <= 24; i++)
                for (int k = -1; k <= 1; k += 2) {
                    double a = yaw + k * i * TRIES;
                    if (free(px, pz, px + Math.sin(a) * ahead, pz + Math.cos(a) * ahead, 0))
                        return KinematicRig.wrap(yaw + k * Math.min(3, i * TRIES + 0.35));
                }
            return want;
        }

        @Nullable
        private double[] round(double px, double pz, double gx, double gz) {
            List<Eight> in = new ArrayList<>();
            List<double[]> at = new ArrayList<>();
            at.add(new double[] {px, pz});
            at.add(new double[] {gx, gz});
            Eight first = first(px, pz, gx, gz);
            if (first == null) return null;
            corners(first, in, at);
            for (int tries = 0; tries < 6; tries++) {
                double[] d = new double[at.size()];
                int[] from = new int[at.size()];
                boolean[] done = new boolean[at.size()];
                Arrays.fill(d, 1e18);
                d[0] = 0;
                Eight more = null;
                while (true) {
                    int i = -1;
                    for (int j = 0; j < d.length; j++)
                        if (!done[j] && d[j] < 1e17 && (i < 0 || d[j] < d[i])) i = j;
                    if (i < 0 || i == 1) break;
                    done[i] = true;
                    double[] a = at.get(i);
                    for (int j = 1; j < d.length; j++) {
                        if (done[j]) continue;
                        double[] b = at.get(j);
                        double w = d[i] + Math.hypot(a[0] - b[0], a[1] - b[1]);
                        if (w >= d[j]) continue;
                        Eight e = first(a[0], a[1], b[0], b[1]);
                        if (e == null) {
                            d[j] = w;
                            from[j] = i;
                        } else if (more == null && !in.contains(e)) more = e;
                    }
                }
                if (more != null && in.size() < 6) {
                    corners(more, in, at);
                    continue;
                }
                if (d[1] > 1e17) return null;
                int j = 1;
                while (from[j] != 0) j = from[j];
                return at.get(j);
            }
            return null;
        }

        @Nullable
        private Eight first(double ax, double az, double bx, double bz) {
            Eight f = null;
            double u = 2;
            for (Eight e : zones) {
                double[] c = e.cut(ax, az, bx, bz);
                if (c != null && c[0] < u) {
                    u = c[0];
                    f = e;
                }
            }
            return f;
        }

        private void corners(Eight e, List<Eight> in, List<double[]> at) {
            in.add(e);
            Eight w = e.wider(round + 1);
            for (int i = 0; i < 8; i++) {
                double[] c = w.corner(i);
                if (far(c[0], c[1]) >= 0) at.add(c);
            }
        }

        @Nullable
        Vector3d way(Vector3d p, Vector3d g) {
            double[] a = way(p.x, p.z, g.x, g.z);
            return a == null ? null : new Vector3d(a[0], g.y, a[1]);
        }
    }
}
