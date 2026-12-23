package com.kingtalon23.titans.physics;

import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

public final class StructuralJoint {
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    public record Found(int carry, int piece, int all) {}

    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    private static final int FREE = -1, SOURCE = -2, SINK = -3;

    private final Set<Long> bridge = new HashSet<>();
    private final int cx, cy, cz;
    private final double inner;
    private final int r, n, n2, n3;
    private final int dx, dy, dz;
    final int radius;
    int born = -1;

    public StructuralJoint(List<Vector3i> neck, List<Vector3i> ball, Vector3d at, Vector3d to) {
        double far = 1;
        for (List<Vector3i> l : List.of(neck, ball))
            for (Vector3i c : l) {
                bridge.add(TitanShape.key(c.x, c.y, c.z));
                far = Math.max(far, at.distance(c.x + 0.5, c.y + 0.5, c.z + 0.5));
            }
        inner = far + 2;
        radius = r = (int) Math.ceil(inner + 1);
        n = 2 * r + 1;
        n2 = n * n;
        n3 = n2 * n;
        cx = (int) Math.floor(at.x);
        cy = (int) Math.floor(at.y);
        cz = (int) Math.floor(at.z);
        dx = (int) Math.round(to.x - at.x);
        dy = (int) Math.round(to.y - at.y);
        dz = (int) Math.round(to.z - at.z);
    }

    public boolean near(boolean parent, int x, int y, int z) {
        if (parent) {
            x -= dx;
            y -= dy;
            z -= dz;
        }
        return Math.abs(x - cx) <= r && Math.abs(y - cy) <= r && Math.abs(z - cz) <= r;
    }

    public boolean tight(boolean parent, int x, int y, int z) {
        if (parent) {
            x -= dx;
            y -= dy;
            z -= dz;
        }
        return Math.hypot(Math.hypot(x - cx, y - cy), z - cz) < inner - 0.5;
    }

    public Found count(Solid limb, int half, Solid body, int main, int enough) {
        boolean[] solid = new boolean[2 * n3],
                from = new boolean[n3],
                to = new boolean[n3],
                join = new boolean[n3];
        for (int i = 0; i < n3; i++) {
            int x = cx - r + i % n, y = cy - r + i / n % n, z = cz - r + i / n2;
            solid[i] = body.at(x + dx, y + dy, z + dz);
            solid[n3 + i] = limb.at(x, y, z);
            join[i] = solid[n3 + i] && bridge.contains(TitanShape.key(x, y, z));
        }
        int[] piece = {0};
        boolean
                a =
                        ends(
                                solid,
                                0,
                                from,
                                join,
                                (x, y, z) -> body.at(x + dx, y + dy, z + dz),
                                main,
                                null),
                b = ends(solid, n3, to, join, limb, half, piece);
        if (!a || !b) return new Found(0, b ? 0 : piece[0], half * 2);
        return new Found(flow(solid, from, to, join, enough), 0, half * 2);
    }

    private boolean ends(
            boolean[] solid,
            int off,
            boolean[] out,
            boolean[] join,
            Solid all,
            int enough,
            @Nullable int[] best) {
        byte[] seen = new byte[n3];
        boolean any = false;
        for (int pass = 0; pass < 2 && !any; pass++)
            for (int i = 0; i < n3; i++) {
                if (!solid[off + i] || off > 0 && join[i] || pass == 0 && far(i) < inner) continue;
                if (seen[i] == 0) {
                    Set<Long> got = new HashSet<>();
                    boolean main =
                            flood(
                                    all,
                                    cx - r + i % n,
                                    cy - r + i / n % n,
                                    cz - r + i / n2,
                                    enough,
                                    got);
                    if (best != null && !main) best[0] = Math.max(best[0], got.size());
                    for (long k : got) {
                        int j = index(TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k));
                        if (j >= 0) seen[j] = (byte) (main ? 1 : 2);
                    }
                    if (main)
                        for (int j = 0; j < n3; j++)
                            if (seen[j] == 0
                                    && solid[off + j]
                                    && far(j) >= inner - 0.01
                                    && beside(seen, j)) seen[j] = 1;
                }
                if (seen[i] == 1) {
                    out[i] = true;
                    any = true;
                }
            }
        return any;
    }

    private boolean beside(byte[] seen, int i) {
        for (int d = 0; d < 6; d++) {
            int j = step(i, d);
            if (j >= 0 && seen[j] == 1) return true;
        }
        return false;
    }

    private double far(int i) {
        double x = i % n - r, y = i / n % n - r, z = i / n2 - r;
        return Math.sqrt(x * x + y * y + z * z);
    }

    private int index(int x, int y, int z) {
        x += r - cx;
        y += r - cy;
        z += r - cz;
        return x < 0 || y < 0 || z < 0 || x >= n || y >= n || z >= n ? -1 : x + y * n + z * n2;
    }

    private int step(int i, int d) {
        int x = i % n + N6[d][0], y = i / n % n + N6[d][1], z = i / n2 + N6[d][2];
        return x < 0 || y < 0 || z < 0 || x >= n || y >= n || z >= n ? -1 : x + y * n + z * n2;
    }

    private static boolean flood(Solid all, int x, int y, int z, int enough, Set<Long> got) {
        long[] todo = new long[1024];
        int head = 0, tail = 0;
        got.add(todo[tail++] = TitanShape.key(x, y, z));
        while (head < tail) {
            if (got.size() >= enough) return true;
            long k = todo[head++];
            for (int[] d : N6) {
                int a = TitanShape.kx(k) + d[0],
                        b = TitanShape.ky(k) + d[1],
                        c = TitanShape.kz(k) + d[2];
                long q = TitanShape.key(a, b, c);
                if (!all.at(a, b, c) || !got.add(q)) continue;
                if (tail == todo.length) todo = Arrays.copyOf(todo, 2 * tail);
                todo[tail++] = q;
            }
        }
        return got.size() >= enough;
    }

    private int flow(boolean[] solid, boolean[] from, boolean[] to, boolean[] join, int enough) {
        int all = 2 * n3, found = 0;
        int[] next = new int[all],
                prev = new int[all],
                came = new int[2 * all],
                queue = new int[2 * all];
        Arrays.fill(next, FREE);
        Arrays.fill(prev, FREE);
        while (found < enough) {
            Arrays.fill(came, FREE);
            int head = 0, tail = 0, end = -1;
            for (int i = 0; i < n3; i++)
                if (from[i] && prev[i] != SOURCE) {
                    came[2 * i] = SOURCE;
                    queue[tail++] = 2 * i;
                }
            while (head < tail && end < 0) {
                int st = queue[head++], v = st >> 1;
                boolean used = next[v] != FREE;
                if ((st & 1) == 0) {
                    int go = !used ? st + 1 : prev[v] >= 0 ? 2 * prev[v] + 1 : -1;
                    if (go >= 0 && came[go] == FREE) {
                        came[go] = st;
                        queue[tail++] = go;
                    }
                    continue;
                }
                if (v >= n3 && to[v - n3] && next[v] != SINK) {
                    end = st;
                    break;
                }
                if (used && came[st - 1] == FREE) {
                    came[st - 1] = st;
                    queue[tail++] = st - 1;
                }
                boolean limb = v >= n3;
                int c = limb ? v - n3 : v;
                for (int d = 0; d < 6; d++) {
                    int j = step(c, d);
                    if (j < 0) continue;
                    if (solid[(limb ? n3 : 0) + j]) {
                        int w = (limb ? n3 : 0) + j;
                        if (next[v] != w && came[2 * w] == FREE) {
                            came[2 * w] = st;
                            queue[tail++] = 2 * w;
                        }
                    }
                    if (!limb && join[j]) {
                        int w = n3 + j;
                        if (next[v] != w && came[2 * w] == FREE) {
                            came[2 * w] = st;
                            queue[tail++] = 2 * w;
                        }
                    }
                }
            }
            if (end < 0) return found;
            found++;
            int[] on = new int[tail + 1];
            int len = 0;
            for (int st = end; st != SOURCE; st = came[st]) on[len++] = st;
            for (int i = len - 1; i > 0; i--) {
                int a = on[i], b = on[i - 1];
                if ((a & 1) == 0 && (b & 1) == 1 && a >> 1 != b >> 1) {
                    next[b >> 1] = FREE;
                    prev[a >> 1] = FREE;
                }
            }
            prev[on[len - 1] >> 1] = SOURCE;
            for (int i = len - 1; i > 0; i--) {
                int a = on[i], b = on[i - 1];
                if ((a & 1) == 1 && (b & 1) == 0 && a >> 1 != b >> 1) {
                    next[a >> 1] = b >> 1;
                    prev[b >> 1] = a >> 1;
                }
            }
            next[end >> 1] = SINK;
        }
        return found;
    }
}
