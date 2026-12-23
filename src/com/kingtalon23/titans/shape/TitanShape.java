package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.behavior.LedgeNavigator;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

public abstract class TitanShape {
    public static final byte TOP = 1,
            SIDE = 2,
            SUB = 3,
            CORE = 4,
            NECK = 5,
            ACCENT = 6,
            COVER = 7,
            HEART = 8,
            VINE = 9,
            HINT = 10,
            ORE = 11;
    private static final int O = 1 << 19;

    public record V(double x, double y, double z) {
        V add(V o) {
            return new V(x + o.x, y + o.y, z + o.z);
        }

        public V sub(V o) {
            return new V(x - o.x, y - o.y, z - o.z);
        }

        V mul(double k) {
            return new V(x * k, y * k, z * k);
        }

        double dot(V o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public double len() {
            return Math.sqrt(dot(this));
        }

        V norm() {
            double l = len();
            return l == 0 ? new V(0, -1, 0) : mul(1 / l);
        }
    }

    interface Form {
        double dist(double x, double y, double z);
    }

    interface Cells {
        boolean has(double x, double y, double z);
    }

    static final class Prim {
        final boolean ell;
        final V a, b, r;
        final double ra, rb;
        @Nullable Form form;

        private Prim(boolean ell, V a, V b, V r, double ra, double rb) {
            this.ell = ell;
            this.a = a;
            this.b = b;
            this.r = r;
            this.ra = ra;
            this.rb = rb;
        }

        static Prim ell(V c, double rx, double ry, double rz) {
            return new Prim(true, c, c, new V(rx, ry, rz), 0, 0);
        }

        static Prim cap(V a, V b, double ra, double rb) {
            return new Prim(false, a, b, null, ra, rb);
        }

        static Prim form(V c, V half, Form f) {
            Prim p = new Prim(true, c, c, half, 0, 0);
            p.form = f;
            return p;
        }

        double dist(double x, double y, double z) {
            if (form != null) return form.dist(x, y, z);
            if (ell) {
                double qx = (x - a.x) / r.x, qy = (y - a.y) / r.y, qz = (z - a.z) / r.z;
                return (Math.sqrt(qx * qx + qy * qy + qz * qz) - 1)
                        * Math.min(r.x, Math.min(r.y, r.z));
            }
            V d = b.sub(a);
            double l2 = d.dot(d);
            double t = l2 == 0 ? 0 : ((x - a.x) * d.x + (y - a.y) * d.y + (z - a.z) * d.z) / l2;
            t = Math.max(0, Math.min(1, t));
            double px = a.x + t * d.x - x, py = a.y + t * d.y - y, pz = a.z + t * d.z - z;
            return Math.sqrt(px * px + py * py + pz * pz) - (ra + (rb - ra) * t);
        }

        double maxR() {
            return ell ? Math.max(r.x, Math.max(r.y, r.z)) : Math.max(ra, rb);
        }
    }

    public static final class Noise {
        final long seed;

        public Noise(long seed) {
            this.seed = seed;
        }

        public static long mix(long h) {
            h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
            h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
            return h ^ (h >>> 31);
        }

        public double u(int x, int y, int z) {
            return (mix(
                                    seed
                                            + x * 0x9E3779B97F4A7C15L
                                            + y * 0xC2B2AE3D27D4EB4FL
                                            + z * 0x165667B19E3779F9L)
                            >>> 11)
                    * 0x1.0p-53;
        }

        private static double s(double t) {
            return t * t * t * (t * (t * 6 - 15) + 10);
        }

        public double value(double x, double y, double z) {
            int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
            double fx = s(x - ix), fy = s(y - iy), fz = s(z - iz);
            double v = 0;
            for (int i = 0; i < 8; i++) {
                int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
                double w =
                        (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
                v += w * u(ix + dx, iy + dy, iz + dz);
            }
            return v * 2 - 1;
        }

        public double fbm(double x, double y, double z, int oct) {
            double v = 0, a = 1, n = 0;
            for (int i = 0; i < oct; i++) {
                v += a * value(x + i * 17.3, y - i * 9.1, z + i * 31.7);
                n += a;
                a *= 0.5;
                x *= 2;
                y *= 2;
                z *= 2;
            }
            return Math.max(-1, Math.min(1, v / n * 1.6));
        }
    }

    public static final class Part {
        public final String name;
        public final Part parent;
        final V joint, axis;
        public final double neckR, neckLen, gapR, noise;
        final boolean props;
        final List<Prim> prims = new ArrayList<>();
        final List<Part> kids = new ArrayList<>();
        public Map<Long, Byte> vox = new HashMap<>();
        public final Set<Long> neck = new HashSet<>();
        public final Map<Long, String> blocks = new HashMap<>();
        public final Map<Long, Integer> rot = new HashMap<>();
        int vines;
        public final Set<Long> ball = new HashSet<>();
        double rootLen = 3, rootR = 1.6;
        double seat = 2;
        boolean viny;
        double deep = 1e9;
        double neckWide;
        @Nullable Cells only;
        public int tallest;
        public boolean spare;
        public boolean sole;
        String holds;
        public final List<int[]> spots = new ArrayList<>();
        public int propQuota, body, cover, accent, removedIslands;

        final double s;

        Part(
                String name,
                Part parent,
                double s,
                V joint,
                V axis,
                double neckR,
                double neckLen,
                double gapR,
                double noise,
                boolean props) {
            this.s = s;
            this.name = name;
            this.parent = parent;
            this.joint = joint;
            this.axis = axis == null ? null : axis.norm();
            this.neckR = neckR;
            this.neckLen = neckLen;
            this.gapR = gapR;
            this.noise = noise;
            this.props = props;
            if (parent != null) parent.kids.add(this);
        }

        Part ell(V c, double rx, double ry, double rz) {
            prims.add(Prim.ell(c.mul(s), rx * s, ry * s, rz * s));
            return this;
        }

        Part cap(V a, V b, double ra, double rb) {
            prims.add(Prim.cap(a.mul(s), b.mul(s), ra * s, rb * s));
            return this;
        }
    }

    public static long key(int x, int y, int z) {
        return ((long) (x + O) << 40) | ((long) (y + O) << 20) | (z + O);
    }

    public static int kx(long k) {
        return (int) (k >> 40) - O;
    }

    public static int ky(long k) {
        return (int) ((k >> 20) & 0xFFFFF) - O;
    }

    public static int kz(long k) {
        return (int) (k & 0xFFFFF) - O;
    }

    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    public final long seed;
    public final double scale;
    public final TitanSkin skin;
    public final Noise noise;
    public final List<Part> parts = new ArrayList<>();
    public String proportions = "", climb = "no route";
    public String variety = "";
    public final Set<Long> clear = new HashSet<>();
    public final List<LedgeNavigator.Step> route = new ArrayList<>();

    public String core;
    String zone;
    boolean underground;
    public String treasure = "none";
    public String cls;
    @Nullable public UndergroundChamber room;
    public int heartSize, height;
    private final boolean classByHeight;
    public final TitanSpecies kind;

    TitanShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        this.kind = kind;
        this.cls = cls;
        classByHeight = cls == null;
        this.zone = skin.zone;
        this.skin = skin.coat(seed);
        this.seed = seed;
        this.scale = scale;
        this.noise = new Noise(Noise.mix(seed * 31 + 7));
    }

    void planned() {}

    public List<UndergroundChamber.Way> ways() {
        return UndergroundChamber.WAYS;
    }

    public boolean marksThin() {
        return true;
    }

    private static double tint(Random r) {
        return (r.nextDouble() - 0.5) * 0.4;
    }

    public double afloat() {
        return Double.NaN;
    }

    public double keel() {
        return 0;
    }

    public int reach() {
        return (int) (20 * scale) + 8;
    }

    @Nullable
    String paint(Part q, byte layer, int x, int y, int z, double u) {
        return null;
    }

    @Nullable
    public int[] landmark() {
        return null;
    }

    public boolean signs() {
        return true;
    }

    @Nullable
    public double[] leans(int[] spot) {
        return null;
    }

    boolean stands(Part q, int x, int y, int z) {
        return true;
    }

    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        return plant;
    }

    boolean plain(Part q, int x, int y, int z) {
        return false;
    }

    String ledges() {
        return "no route";
    }

    final void grow(Part torso, int yFrom, int yTo) {
        double s = scale;
        for (Part q : parts)
            if (q.parent != null) {
                q.prims.add(
                        Prim.cap(
                                q.joint.add(q.axis.mul(q.neckLen)),
                                q.joint.add(q.axis.mul(q.neckLen + q.rootLen * s)),
                                q.neckR + (q.rootR - 0.4) * s,
                                q.neckR + q.rootR * s));
                q.parent.prims.add(
                        Prim.ell(
                                q.joint.sub(q.axis.mul(2 * s)),
                                q.neckR + q.seat * s,
                                q.neckR + q.seat * s,
                                q.neckR + q.seat * s));
            }
        for (Part q : parts) voxelize(q);
        for (Part q : parts)
            if (q.parent != null)
                for (Long k : q.vox.keySet()) {
                    q.parent.vox.remove(k);
                    q.parent.neck.remove(k);
                    q.parent.ball.remove(k);
                }
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (Part q : parts)
            for (long k : q.vox.keySet()) {
                low = Math.min(low, ky(k));
                high = Math.max(high, ky(k));
            }
        height = high - low + 1;
        if (classByHeight) cls = TitanHealthConfig.classFor(height);
        int minY = Integer.MAX_VALUE;
        for (Part q : parts) {
            q.removedIslands = keepMain(q);
            for (long k : q.vox.keySet()) minY = Math.min(minY, ky(k));
        }
        if (minY != 0) shiftY(-minY);
        climb = ledges();
        room =
                UndergroundChamber.plan(
                        this,
                        torso,
                        yFrom + yShift,
                        yTo + yShift,
                        TitanHealthConfig.size(cls).core());
        planned();
        if (room == null)
            heart(torso, yFrom + yShift, yTo + yShift, TitanHealthConfig.size(cls).core());
        Set<Long> all = new HashSet<>();
        for (Part q : parts) all.addAll(q.vox.keySet());
        for (Part q : parts) dress(q, all);
        core =
                skin != null && skin.corrupted
                        ? "Rock_Crystal_Void_Block"
                        : TitanHealthConfig.size(this.cls).block();
        for (Part q : parts)
            for (Map.Entry<Long, Byte> e : q.vox.entrySet())
                if (e.getValue() == HEART || e.getValue() == HINT) q.blocks.put(e.getKey(), core);
        if (room != null) room.carve();
        treasure =
                (room == null ? "no heart chamber, no room for one" : room.toString())
                        + " | "
                        + OreDistribution.lay(this);
    }

    static double lerp(Random r, double a, double b) {
        return a + (b - a) * r.nextDouble();
    }

    Part part(
            String name,
            Part parent,
            V joint,
            V axis,
            double neckR,
            double neckLen,
            double gapR,
            double noiseAmp,
            boolean props) {
        double s = scale;
        Part q =
                new Part(
                        name,
                        parent,
                        s,
                        joint.mul(s),
                        axis,
                        Math.max(1.5, neckR * s),
                        Math.max(1, neckLen * s),
                        gapR * s,
                        noiseAmp * s,
                        props);
        parts.add(q);
        return q;
    }

    static V p(double x, double y, double z) {
        return new V(x, y, z);
    }

    static V p(V v) {
        return v;
    }

    private void shiftY(int dy) {
        for (int i = 0; i < parts.size(); i++) {
            Part q = parts.get(i);
            Map<Long, Byte> m = new HashMap<>(q.vox.size() * 2);
            for (Map.Entry<Long, Byte> e : q.vox.entrySet())
                m.put(key(kx(e.getKey()), ky(e.getKey()) + dy, kz(e.getKey())), e.getValue());
            q.vox = m;
            List<Long> n = new ArrayList<>(q.neck);
            q.neck.clear();
            for (long k : n) q.neck.add(key(kx(k), ky(k) + dy, kz(k)));
            n = new ArrayList<>(q.ball);
            q.ball.clear();
            for (long k : n) q.ball.add(key(kx(k), ky(k) + dy, kz(k)));
        }
        yShift = dy;
    }

    public int yShift;

    public V joint(Part q) {
        return new V(q.joint.x, q.joint.y + yShift, q.joint.z);
    }

    public boolean land(Part q) {
        return false;
    }

    private void voxelize(Part q) {
        double f = 1 / (6.0 * scale),
                amp = q.noise * skin.noise,
                step = skin.terrace * scale,
                td = step > 0 && q.parent == null ? skin.terraceDepth * Math.min(scale, 2) : 0;
        double lx = 1e9, ly = 1e9, lz = 1e9, hx = -1e9, hy = -1e9, hz = -1e9, pad = amp + td + 1.5;
        for (Prim m : q.prims)
            for (V c : new V[] {m.a, m.b}) {
                double rx = (m.ell ? m.r.x : m.maxR()) + pad,
                        ry = (m.ell ? m.r.y : m.maxR()) + pad,
                        rz = (m.ell ? m.r.z : m.maxR()) + pad;
                lx = Math.min(lx, c.x - rx);
                hx = Math.max(hx, c.x + rx);
                ly = Math.min(ly, c.y - ry);
                hy = Math.max(hy, c.y + ry);
                lz = Math.min(lz, c.z - rz);
                hz = Math.max(hz, c.z + rz);
            }
        Prim rootCap = q.parent == null ? null : q.prims.get(q.prims.size() - 1);
        for (int x = (int) Math.floor(lx); x <= hx; x++)
            for (int y = (int) Math.floor(ly); y <= hy; y++)
                for (int z = (int) Math.floor(lz); z <= hz; z++) {
                    if (q.sole && y < 0) continue;
                    double px = x + 0.5, py = y + 0.5, pz = z + 0.5;
                    boolean inNeck = false, inBall = false;
                    if (q.parent != null) {
                        double dx = px - q.joint.x, dy = py - q.joint.y, dz = pz - q.joint.z;
                        double t = dx * q.axis.x + dy * q.axis.y + dz * q.axis.z;
                        if (t < q.neckLen) {
                            double rad =
                                    Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - t * t));
                            if (q.neckWide > 0)
                                rad = Math.abs(dz) > q.neckWide ? 1e9 : Math.abs(dy);
                            if (rad > q.neckR
                                    || t < -q.deep
                                    || (t < 0 && rad * rad + t * t > q.neckR * q.neckR)) continue;
                            inNeck = true;
                            inBall = t < 0;
                        }
                    }
                    if (!inNeck) {
                        if (q.only != null && !q.only.has(px, py, pz)) continue;
                        double d = 1e9;
                        for (Prim m : q.prims) d = Math.min(d, m.dist(px, py, pz));
                        if (d > pad) continue;
                        if (rootCap == null || rootCap.dist(px, py, pz) > -0.5) {
                            d += amp * noise.fbm(px * f, py * f, pz * f, 3);
                            if (td > 0) {
                                double yy =
                                        (py
                                                        + 1.6
                                                                * scale
                                                                * noise.fbm(
                                                                        px * f * 0.6 + 40,
                                                                        3.3,
                                                                        pz * f * 0.6,
                                                                        2))
                                                / step;
                                d += td * (1 - (yy - Math.floor(yy)) * 2);
                            }
                        }
                        if (d >= 0) continue;
                    }
                    boolean cut = false;
                    for (Part c : q.kids) {
                        double dx = px - c.joint.x, dy = py - c.joint.y, dz = pz - c.joint.z;
                        double t = dx * c.axis.x + dy * c.axis.y + dz * c.axis.z;
                        if (t >= 0
                                && Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - t * t))
                                        < c.gapR) {
                            cut = true;
                            break;
                        }
                    }
                    if (cut) continue;
                    long k = key(x, y, z);
                    q.vox.put(k, inNeck ? NECK : CORE);
                    if (inBall) q.ball.add(k);
                    else if (inNeck) q.neck.add(k);
                }
    }

    private void heart(Part torso, int yFrom, int yTo, int want) {
        for (int n = want; n >= 1; n--)
            if (heart(torso, yFrom, yTo, n, n / 2)) {
                heartSize = n;
                return;
            }
    }

    private boolean heart(Part torso, int yFrom, int yTo, int n, int half) {
        int depth = (int) Math.round(3.5 * scale);
        for (int deeper = 0; deeper <= 6; deeper++)
            for (int y = yFrom; y >= yTo; y--) {
                int z0 = Integer.MAX_VALUE;
                for (int z = (int) (-30 * scale); z < 30 * scale; z++)
                    if (torso.vox.containsKey(key(0, y, z))) {
                        z0 = z;
                        break;
                    }
                if (z0 == Integer.MAX_VALUE) continue;
                int zc = z0 + depth + half + deeper;
                boolean closed = true;
                int m = n + 2;
                for (int i = 0; i < m * m * m && closed; i++)
                    closed =
                            torso.vox.containsKey(
                                    key(
                                            i % m - half - 1,
                                            y + i / m % m - half - 1,
                                            zc + i / m / m - half - 1));
                if (!closed) continue;
                for (int i = 0; i < n * n * n; i++)
                    torso.vox.put(
                            key(i % n - half, y + i / n % n - half, zc + i / n / n - half), HEART);
                hints(torso, y, half);
                return true;
            }
        return false;
    }

    private void hints(Part torso, int y, int half) {
        Random r = new Random(seed * 4099 + 17);
        int some = scale > 1.2 ? 4 : 3, reach = (int) Math.round(3 * scale) + half;
        List<int[]> used = new ArrayList<>();
        for (int dir = -1; dir <= 1; dir += 2)
            for (int i = 0, tries = 0; i < (dir > 0 ? some : some - 1) && tries < 80; tries++) {
                int x = r.nextInt(2 * reach + 1) - reach,
                        yy = y + r.nextInt(2 * reach + 1) - reach,
                        z = (int) (30 * scale) * dir;
                while (z * dir > -30 * scale && !torso.vox.containsKey(key(x, yy, z))) z -= dir;
                boolean far =
                        torso.vox.getOrDefault(key(x, yy, z), NECK) == CORE && (x != 0 || dir < 0);
                for (Part q : parts)
                    if (q.vox.containsKey(key(x, yy, z + dir))
                            || q.vox.containsKey(key(x, yy, z + 2 * dir))) far = false;
                if (plain(torso, x, yy, z)) far = false;
                for (int[] u : used)
                    if (Math.abs(u[0] - x) + Math.abs(u[1] - yy) < 3 * Math.max(1, scale)
                            && u[2] == dir) far = false;
                if (!far) continue;
                used.add(new int[] {x, yy, dir});
                torso.vox.put(key(x, yy, z), HINT);
                torso.vox.put(key(x, yy, z + dir), HINT);
                i++;
            }
    }

    private void vines(Part q, Set<Long> all, List<Long> cells) {
        int s = q.joint.x > 0 ? 1 : -1, rot = s > 0 ? 1 : 3;
        double f = 1 / Math.max(1, scale);
        for (long k : cells) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (q.vox.get(k) == NECK
                    || q.vox.containsKey(key(x + s, y, z))
                    || clear.contains(key(x + s, y, z))) continue;
            if (0.5 + 0.5 * noise.fbm(z * 0.35 * f + 70, y * 0.09 * f, s * 9.5, 2)
                    < skin.vineCoverage) vine(q, all, x + s, y, z, rot);
        }
    }

    private boolean vine(Part q, Set<Long> all, int x, int y, int z, int rot) {
        long k = key(x, y, z);
        if (!all.add(k)) return false;
        q.vox.put(k, VINE);
        q.blocks.put(k, skin.vine);
        q.rot.put(k, rot);
        q.vines++;
        return true;
    }

    public static Set<Long> largest(Set<Long> cells) {
        Set<Long> left = new HashSet<>(cells), best = new HashSet<>();
        while (left.size() > 0 && best.size() < cells.size() - best.size()
                || best.isEmpty() && !left.isEmpty()) {
            long start = left.iterator().next();
            Set<Long> c = new HashSet<>();
            ArrayDeque<Long> st = new ArrayDeque<>();
            st.push(start);
            left.remove(start);
            while (!st.isEmpty()) {
                long k = st.pop();
                c.add(k);
                int x = kx(k), y = ky(k), z = kz(k);
                for (int[] d : N6) {
                    long n = key(x + d[0], y + d[1], z + d[2]);
                    if (left.remove(n)) st.push(n);
                }
            }
            if (c.size() > best.size()) best = c;
        }
        return best;
    }

    private static int keepMain(Part q) {
        Set<Long> main = largest(q.vox.keySet());
        int removed = q.vox.size() - main.size();
        if (removed > 0) {
            q.vox.keySet().retainAll(main);
            q.neck.retainAll(main);
            q.ball.retainAll(main);
        }
        return removed;
    }

    private boolean in(Part q, int x, int y, int z) {
        return q.vox.containsKey(key(x, y, z));
    }

    private void dress(Part q, Set<Long> all) {
        Random r = new Random(seed * 7919 + q.name.hashCode());
        List<Long> cells = new ArrayList<>(q.vox.keySet());
        cells.sort(null);
        List<Long> tops = new ArrayList<>();
        for (long k : cells) {
            if (q.vox.get(k) == NECK || q.vox.get(k) == HEART || q.vox.get(k) == HINT) continue;
            int x = kx(k), y = ky(k), z = kz(k);
            byte code = CORE;
            boolean openUp = !in(q, x, y + 1, z);
            if (openUp && !in(q, x, y + 2, z) && !in(q, x, y + 3, z) && ledge(q, x, y, z) >= 5) {
                code = TOP;
                tops.add(k);
            } else if (openUp
                    || !in(q, x + 1, y, z)
                    || !in(q, x - 1, y, z)
                    || !in(q, x, y, z + 1)
                    || !in(q, x, y, z - 1)
                    || !in(q, x, y - 1, z)) code = SIDE;
            else
                for (int i = 2; i <= skin.subDepth + 1; i++)
                    if (!in(q, x, y + i, z)) {
                        code = SUB;
                        break;
                    }
            q.vox.put(k, code);
        }
        double vol = q.vox.size() / Math.pow(scale, 3);
        int veins = skin.accent.isEmpty() ? 0 : (int) Math.round(skin.veins * vol / 6000.0);
        if (veins == 0 && vol > 700 && skin.veins > 0) veins = 1;
        for (int v = 0; v < veins; v++) {
            String block = skin.accent.pick(r.nextDouble());
            long st = cells.get(r.nextInt(cells.size()));
            double x = kx(st) + 0.5, y = ky(st) + 0.5, z = kz(st) + 0.5;
            V d = new V(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).norm();
            double rad = skin.accentRadius * lerp(r, 0.8, 1.35) * Math.max(1, scale * 0.8);
            int steps = (int) (lerp(r, 10, 26) * scale / 0.8);
            for (int i = 0; i < steps; i++) {
                for (int ax = (int) Math.floor(x - rad); ax <= x + rad; ax++)
                    for (int ay = (int) Math.floor(y - rad); ay <= y + rad; ay++)
                        for (int az = (int) Math.floor(z - rad); az <= z + rad; az++) {
                            double ex = ax + 0.5 - x, ey = ay + 0.5 - y, ez = az + 0.5 - z;
                            long k = key(ax, ay, az);
                            if (ex * ex + ey * ey + ez * ez <= rad * rad
                                    && q.vox.containsKey(k)
                                    && q.vox.get(k) != NECK
                                    && q.vox.get(k) != HEART
                                    && q.vox.get(k) != HINT
                                    && q.vox.get(k) != ACCENT
                                    && !plain(q, ax, ay, az)) {
                                q.vox.put(k, ACCENT);
                                q.blocks.put(k, block);
                                q.accent++;
                            }
                        }
                d =
                        d.add(new V(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).mul(0.35))
                                .norm();
                x += d.x * 0.8;
                y += d.y * 0.8;
                z += d.z * 0.8;
            }
        }
        Random tr = new Random(seed * 0x9E3779B97F4A7C15L + 0x7A1L);
        final double tTop = tint(tr), tSide = tint(tr), tSub = tint(tr), tCore = tint(tr);
        double f = 0.14 / Math.max(1, scale * 0.7);
        for (long k : cells) {
            byte c = q.vox.get(k);
            if (c == ACCENT || c == HEART || c == HINT) continue;
            int x = kx(k), y = ky(k), z = kz(k);
            double u = 0.5 + 0.5 * noise.fbm(x * f + 11, y * f * 0.5, z * f - 7, 2);
            String b = paint(q, c, x, y, z, u);
            if (b == null)
                b =
                        switch (c) {
                            case TOP ->
                                    skin.top.pick(
                                            0.5 + 0.5 * noise.fbm(x * f, 50, z * f, 2) + tTop);
                            case SIDE -> {
                                if (skin.strata <= 0) yield skin.side.pick(u + tSide);
                                double band =
                                        (y + 2.2 * noise.fbm(x * 0.07, 9.5, z * 0.07, 2))
                                                / (skin.strata * Math.max(1, scale * 0.75));
                                yield skin.side.pick(
                                        noise.u((int) Math.floor(band), 777, 0) + tSide);
                            }
                            case SUB -> skin.sub.pick(u + tSub);
                            case NECK -> skin.neck.pick(u);
                            default -> skin.core.pick(u + tCore);
                        };
            if (b == null) b = skin.core.pick(u);
            q.blocks.put(k, b);
        }
        q.body = cells.size();
        if (skin.vine != null && q.viny) vines(q, all, cells);
        if (!skin.cover.isEmpty() && skin.coverChance > 0)
            for (long k : tops) {
                int x = kx(k), y = ky(k), z = kz(k);
                long up = key(x, y + 1, z);
                if (q.vox.get(k) != TOP || all.contains(up) || clear.contains(up)) continue;
                double clump = 0.5 + 0.5 * noise.fbm(x * 0.2 + 300, y * 0.2, z * 0.2, 2);
                if (noise.u(x, y + 9000, z) >= skin.coverChance * (0.3 + 1.4 * clump)) continue;
                String plant = grows(q, x, y, z, skin.cover.pick(noise.u(x + 5000, y, z)));
                if (plant == null) continue;
                q.blocks.put(up, plant);
                q.vox.put(up, COVER);
                all.add(up);
                q.cover++;
            }
        if (!q.props) return;
        List<long[]> cand = new ArrayList<>();
        for (long k : tops) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (q.vox.get(k) != TOP || clear.contains(key(x, y + 1, z)) || !stands(q, x, y, z))
                continue;
            boolean flat = true;
            for (int dx = -1; dx <= 1 && flat; dx++)
                for (int dz = -1; dz <= 1 && flat; dz++) {
                    boolean ok = false;
                    for (int dy = -1; dy <= 1; dy++)
                        if (bodyAt(q, x + dx, y + dy, z + dz)
                                && !bodyAt(q, x + dx, y + dy + 1, z + dz)) ok = true;
                    flat = ok;
                }
            for (int i = 2; i <= 5 && flat; i++) if (all.contains(key(x, y + i, z))) flat = false;
            if (flat) cand.add(new long[] {k, Double.doubleToLongBits(noise.u(x, y, z + 4000))});
        }
        cand.sort((a, b) ->
                Double.compare(Double.longBitsToDouble(a[1]), Double.longBitsToDouble(b[1])));
        q.propQuota = (int) Math.round(skin.propsPer100 * tops.size() / 100.0 / Math.max(1, scale));
        double sp = skin.propSpacing;
        if (q.parent == null && !cand.isEmpty()) {
            long best =
                    cand.stream()
                            .max((a, b) ->
                                    Integer.compare(
                                            ky(a[0]) * 100 - Math.abs(kx(a[0])),
                                            ky(b[0]) * 100 - Math.abs(kx(b[0]))))
                            .get()[0];
            q.spots.add(new int[] {kx(best), ky(best), kz(best)});
        }
        for (long[] c : cand) {
            int x = kx(c[0]), y = ky(c[0]), z = kz(c[0]);
            boolean far = true;
            for (int[] s : q.spots)
                if (Math.hypot(Math.hypot(s[0] - x, s[1] - y), s[2] - z) < sp) {
                    far = false;
                    break;
                }
            if (far) q.spots.add(new int[] {x, y, z});
        }
    }

    private int ledge(Part q, int x, int y, int z) {
        int n = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -1; dy <= 1; dy++)
                    if (bodyAt(q, x + dx, y + dy, z + dz)
                            && !bodyAt(q, x + dx, y + dy + 1, z + dz)) {
                        n++;
                        break;
                    }
            }
        return n;
    }

    private boolean bodyAt(Part q, int x, int y, int z) {
        Byte b = q.vox.get(key(x, y, z));
        return b != null && b != COVER && b != VINE;
    }

    public static int[] bounds(Part q) {
        int[] b = {
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MIN_VALUE,
            Integer.MIN_VALUE,
            Integer.MIN_VALUE
        };
        for (long k : q.vox.keySet()) {
            int[] c = {kx(k), ky(k), kz(k)};
            for (int i = 0; i < 3; i++) {
                b[i] = Math.min(b[i], c[i]);
                b[i + 3] = Math.max(b[i + 3], c[i]);
            }
        }
        return b;
    }

    public static String layers(Part q) {
        int[] n = new int[12];
        for (byte c : q.vox.values()) n[c]++;
        return String.format(
                "top %d, side %d, sub %d, core %d, neck %d, accent %d, cover %d, heart %d, hints"
                        + " %d, vines %d, ore %d",
                n[TOP], n[SIDE], n[SUB], n[CORE], n[NECK], n[ACCENT], n[COVER], n[HEART], n[HINT],
                n[VINE], n[ORE]);
    }

    @Override
    public String toString() {
        return getClass().getSimpleName()
                + " seed="
                + seed
                + " scale="
                + scale
                + " "
                + proportions
                + " "
                + Arrays.toString(parts.stream().map(q -> q.name).toArray());
    }
}
