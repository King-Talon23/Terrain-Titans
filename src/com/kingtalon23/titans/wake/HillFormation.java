package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;

import org.joml.Vector3d;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class HillFormation {
    final TitanRiseSequence w;
    final int x0, z0, nx, nz;
    final int[] base;
    final int[] top;
    final Map<Long, String> fill = new HashMap<>();
    final Map<Long, String> cover = new HashMap<>();

    public static int[] reach(double s) {
        return new int[] {
            (int) Math.ceil(44 * s), (int) Math.ceil(38 * s), (int) Math.ceil(46 * s)
        };
    }

    HillFormation(TitanRiseSequence w, int x0, int z0, int nx, int nz, int[] base, Set<Long> own) {
        this.w = w;
        this.x0 = x0;
        this.z0 = z0;
        this.nx = nx;
        this.nz = nz;
        this.base = base;
        TitanShape g = w.g;
        double s = w.s;
        TitanShape.Noise no = g.noise;
        double[] f = new double[nx * nz];
        for (int i = 0; i < f.length; i++) f[i] = base[i];
        int[] body = new int[nx * nz];
        java.util.Arrays.fill(body, Integer.MIN_VALUE);
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet()) {
            if (e.getValue() == TitanShape.COVER) continue;
            int i = at(TitanShape.kx(e.getKey()), TitanShape.kz(e.getKey()));
            if (i >= 0) body[i] = Math.max(body[i], TitanShape.ky(e.getKey()) + 1);
        }
        for (int i = 0; i < f.length; i++)
            if (body[i] > base[i]) f[i] = Math.max(f[i], body[i] - 1.5);
        w.sleep();
        Vector3d v = new Vector3d();
        for (TitanShape.Part q : g.parts) {
            if (q.parent == null) continue;
            Bone b = w.bones.get(q.name);
            TitanShape.V j = g.joint(q);
            for (Map.Entry<Long, Byte> e : q.vox.entrySet()) {
                long c = e.getKey();
                b.rot.transform(
                                v.set(
                                        TitanShape.kx(c) + 0.5 - j.x(),
                                        TitanShape.ky(c) + 0.5 - j.y(),
                                        TitanShape.kz(c) + 0.5 - j.z()))
                        .add(b.pos);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int i = at((int) Math.floor(v.x) + dx, (int) Math.floor(v.z) + dz);
                        if (i >= 0) f[i] = Math.max(f[i], Math.ceil(v.y + 0.5) + 1);
                    }
            }
        }
        double[] slope = new double[f.length], foot = new double[f.length];
        for (int z = 0; z < nz; z++)
            for (int x = 0; x < nx; x++) {
                double n = 0.5 + 0.5 * no.fbm((x + x0) * 0.09 / s, 71.5, (z + z0) * 0.09 / s, 3);
                slope[z * nx + x] = 1.0 + 2.2 * n * n;
            }
        spread(f, slope, 1);
        for (int i = 0; i < f.length; i++) foot[i] = Math.min(f[i], base[i] + 3.2 * s);
        double[] gentle = new double[f.length];
        for (int i = 0; i < f.length; i++) gentle[i] = 0.35 + 0.25 * slope[i];
        spread(foot, gentle, 1);
        top = new int[f.length];
        for (int z = 0; z < nz; z++)
            for (int x = 0; x < nx; x++) {
                int i = z * nx + x;
                double h = Math.max(f[i], foot[i]) - base[i];
                if (h <= 0.4) {
                    top[i] = base[i];
                    continue;
                }
                double rough =
                        1.5
                                * Math.sqrt(s)
                                * no.fbm((x + x0) * 0.16 / s, 12.5, (z + z0) * 0.16 / s, 2)
                                * Math.min(1, h / (4 * s));
                top[i] = base[i] + Math.max(0, (int) Math.round(h + Math.max(0, rough)));
            }
        for (int z = 1; z < nz - 1; z++)
            for (int x = 1; x < nx - 1; x++) {
                int i = z * nx + x,
                        hi =
                                Math.max(
                                        Math.max(top[i - 1], top[i + 1]),
                                        Math.max(top[i - nx], top[i + nx])),
                        lo =
                                Math.min(
                                        Math.min(top[i - 1], top[i + 1]),
                                        Math.min(top[i - nx], top[i + nx]));
                if (top[i] > hi && top[i] > base[i])
                    top[i] = Math.max(base[i], Math.max(hi, need(i, body)));
                if (top[i] < lo) top[i] = lo;
            }
        dress(own, no);
    }

    private int need(int i, int[] body) {
        return body[i] == Integer.MIN_VALUE ? Integer.MIN_VALUE : body[i] - 1;
    }

    int at(int x, int z) {
        x -= x0;
        z -= z0;
        return x < 0 || z < 0 || x >= nx || z >= nz ? -1 : z * nx + x;
    }

    private void spread(double[] f, double[] slope, double k) {
        for (int pass = 0; pass < 3; pass++) {
            for (int z = 0; z < nz; z++)
                for (int x = 0; x < nx; x++) {
                    pull(f, slope, x, z, -1, 0, k);
                    pull(f, slope, x, z, 0, -1, k);
                    pull(f, slope, x, z, -1, -1, k * 1.414);
                    pull(f, slope, x, z, 1, -1, k * 1.414);
                }
            for (int z = nz - 1; z >= 0; z--)
                for (int x = nx - 1; x >= 0; x--) {
                    pull(f, slope, x, z, 1, 0, k);
                    pull(f, slope, x, z, 0, 1, k);
                    pull(f, slope, x, z, 1, 1, k * 1.414);
                    pull(f, slope, x, z, -1, 1, k * 1.414);
                }
        }
    }

    private void pull(double[] f, double[] slope, int x, int z, int dx, int dz, double k) {
        int a = x + dx, b = z + dz;
        if (a < 0 || b < 0 || a >= nx || b >= nz) return;
        int i = z * nx + x;
        f[i] = Math.max(f[i], f[b * nx + a] - slope[i] * k);
    }

    private void dress(Collection<Long> own, TitanShape.Noise no) {
        TitanSkin skin = w.g.skin;
        double s = w.s, p = 0.14 / Math.max(1, s * 0.7);
        for (int z = 0; z < nz; z++)
            for (int x = 0; x < nx; x++) {
                int i = z * nx + x, n = 0, mx = x + x0, mz = z + z0;
                if (top[i] <= base[i]) continue;
                int low = top[i];
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int a = x + dx, b = z + dz;
                        if (a < 0 || b < 0 || a >= nx || b >= nz) continue;
                        low = Math.min(low, top[b * nx + a]);
                        if (Math.abs(top[b * nx + a] - top[i]) <= 1) n++;
                    }
                boolean flat = n >= 6;
                for (int y = base[i]; y < top[i]; y++) {
                    long c = TitanShape.key(mx, y, mz);
                    if (own.contains(c)) continue;
                    int deep = top[i] - 1 - y;
                    double u = 0.5 + 0.5 * no.fbm(mx * p + 11, y * p * 0.5, mz * p - 7, 2);
                    String b;
                    if (deep == 0 && flat)
                        b = skin.top.pick(0.5 + 0.5 * no.fbm(mx * p, 50, mz * p, 2));
                    else if (flat && deep <= skin.subDepth) b = skin.sub.pick(u);
                    else if (y >= low - 1 && !skin.side.isEmpty()) {
                        double band =
                                (y + 2.2 * no.fbm(mx * 0.07, 9.5, mz * 0.07, 2))
                                        / (Math.max(1, skin.strata) * Math.max(1, s * 0.75));
                        b =
                                skin.strata <= 0
                                        ? skin.side.pick(u)
                                        : skin.side.pick(no.u((int) Math.floor(band), 777, 0));
                    } else b = deep <= 3 * s ? skin.sub.pick(u) : skin.core.pick(u);
                    fill.put(c, b == null ? skin.core.pick(u) : b);
                }
                long up = TitanShape.key(mx, top[i], mz);
                if (!flat
                        || own.contains(up)
                        || own.contains(TitanShape.key(mx, top[i] - 1, mz))
                        || skin.cover.isEmpty()) continue;
                double clump = 0.5 + 0.5 * no.fbm(mx * 0.2 + 300, 4, mz * 0.2, 2);
                if (no.u(mx, 9000, mz) < skin.coverChance * (0.3 + 1.4 * clump))
                    cover.put(up, skin.cover.pick(no.u(mx + 5000, 3, mz)));
            }
    }
}
