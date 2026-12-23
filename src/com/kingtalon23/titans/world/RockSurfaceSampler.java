package com.kingtalon23.titans.world;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.util.Arrays;

public final class RockSurfaceSampler {
    private static final int SIZE = 1 << 15;
    private final TitanBody.Rock rock;
    public final int cell;
    public final double reach;
    private final long[] keys = new long[SIZE];
    private final byte[] share = new byte[SIZE];
    private int held;
    private final double[] table = new double[33];
    private final double high;
    public double nearest, below;
    public boolean blind;
    public boolean wades;

    public RockSurfaceSampler(TitanBody.Rock rock, double reach, double high) {
        this.rock = rock;
        this.reach = reach;
        this.high = high;
        cell = (int) Math.max(1, Math.round(reach / 6));
        Arrays.fill(keys, Long.MIN_VALUE);
        Vector3d up = new Vector3d(0, 1, 0), out = new Vector3d();
        for (int i = 0; i < table.length; i++) {
            double y = i * high / (table.length - 1);
            table[i] =
                    0.5
                            * (feel(new Vector3d(0.3 * cell, y, 0.1 * cell), up, out, true)
                                    + feel(
                                            new Vector3d(0.3 * cell, y + 0.5 * cell, 0.1 * cell),
                                            up,
                                            out,
                                            true));
        }
        for (int i = 1; i < table.length; i++) table[i] = Math.min(table[i], table[i - 1] - 1e-9);
    }

    public void forget() {
        Arrays.fill(keys, Long.MIN_VALUE);
        held = 0;
        damp.clear();
    }

    private final java.util.HashMap<Long, Boolean> damp = new java.util.HashMap<>();

    public boolean wet(int x, int y, int z) {
        if (damp.size() > 60000) damp.clear();
        return damp.computeIfAbsent(
                TitanShape.key(x, y, z),
                k -> {
                    for (int b = 0; b < cell; b++)
                        if (wetAt(x * cell + cell / 2, y * cell + b, z * cell + cell / 2))
                            return true;
                    return false;
                });
    }

    public boolean wet(Vector3d p) {
        return wetAt((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
    }

    private boolean wetAt(int x, int y, int z) {
        return wades ? rock.hot(x, y, z) : rock.wet(x, y, z);
    }

    public boolean sea(int x, int y, int z) {
        return rock.wet(x, y, z) && !rock.hot(x, y, z);
    }

    public double at(int x, int y, int z) {
        long k = TitanShape.key(x, y, z);
        int i = (int) (TitanShape.Noise.mix(k) & SIZE - 1);
        while (keys[i] != Long.MIN_VALUE) {
            if (keys[i] == k) return share[i] < 0 ? -1 : share[i] / 8.0;
            i = i + 1 & SIZE - 1;
        }
        if (held > SIZE / 2) {
            forget();
            i = (int) (TitanShape.Noise.mix(k) & SIZE - 1);
        }
        int n = 0, all = 0, step = Math.max(1, cell / 3);
        boolean no = false;
        for (int a = step / 2; a < cell && !no; a += step)
            for (int b = step / 2; b < cell && !no; b += step)
                for (int c = step / 2; c < cell; c += step) {
                    int r = rock.at(x * cell + a, y * cell + b, z * cell + c);
                    if (r < 0) {
                        no = true;
                        break;
                    }
                    n += r;
                    all++;
                }
        keys[i] = k;
        share[i] = (byte) (no ? -1 : n == 0 ? 0 : Math.max(1, Math.round(8.0 * n / all)));
        held++;
        return share[i] < 0 ? -1 : share[i] / 8.0;
    }

    public int cell(double v) {
        return (int) Math.floor(v / cell);
    }

    public double feel(Vector3d p, Vector3d up, Vector3d away) {
        return feel(p, up, away, false);
    }

    private double feel(Vector3d p, Vector3d up, Vector3d away, boolean flat) {
        int x0 = cell(p.x - reach),
                x1 = cell(p.x + reach),
                y0 = cell(p.y - reach),
                y1 = cell(p.y + reach),
                z0 = cell(p.z - reach),
                z1 = cell(p.z + reach),
                dark = 0,
                seen = 0;
        nearest = below = reach;
        double sum = 0, all = 0, mx = 0, my = 0, mz = 0, r2 = reach * reach;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    double dx = (x + 0.5) * cell - p.x,
                            dy = (y + 0.5) * cell - p.y,
                            dz = (z + 0.5) * cell - p.z,
                            d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 >= r2) continue;
                    double w = 1 - d2 / r2, d = Math.sqrt(d2) + 1e-6;
                    w *= w;
                    if (up != null) {
                        double c = -(dx * up.x + dy * up.y + dz * up.z) / Math.max(d, 0.5 * cell),
                                g = KinematicRig.clamp((c + 0.6) / 0.7, 0, 1);
                        if (g <= 0) continue;
                        w *= g * g * (3 - 2 * g);
                    }
                    all += w;
                    seen++;
                    double f = flat ? y < 0 ? 1 : 0 : at(x, y, z);
                    if (f < 0) {
                        dark++;
                        continue;
                    }
                    if (f == 0) continue;
                    if (f > 0.4) {
                        nearest = Math.min(nearest, d - 0.5 * cell);
                        if (up != null && -(dx * up.x + dy * up.y + dz * up.z) > 0.6 * d)
                            below = Math.min(below, d - 0.5 * cell);
                    }
                    f *= w;
                    sum += f;
                    f /= d;
                    mx -= dx * f;
                    my -= dy * f;
                    mz -= dz * f;
                }
        away.set(mx, my, mz);
        if (!flat) blind = dark > 0.15 * seen;
        return all == 0 ? 0 : sum / all;
    }

    public double height(double felt) {
        if (felt >= table[0]) return 0;
        for (int i = 1; i < table.length; i++)
            if (felt > table[i])
                return (i - (felt - table[i]) / (table[i - 1] - table[i]))
                        * high
                        / (table.length - 1);
        return high;
    }

    public boolean meets(Vector3d from, Vector3d to, Vector3d at, Vector3d face) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        int x = (int) Math.floor(from.x),
                y = (int) Math.floor(from.y),
                z = (int) Math.floor(from.z),
                sx = dx > 0 ? 1 : -1,
                sy = dy > 0 ? 1 : -1,
                sz = dz > 0 ? 1 : -1;
        double ix = dx == 0 ? 1e18 : Math.abs(1 / dx),
                iy = dy == 0 ? 1e18 : Math.abs(1 / dy),
                iz = dz == 0 ? 1e18 : Math.abs(1 / dz);
        double tx = dx == 0 ? 1e18 : (dx > 0 ? x + 1 - from.x : from.x - x) * ix,
                ty = dy == 0 ? 1e18 : (dy > 0 ? y + 1 - from.y : from.y - y) * iy,
                tz = dz == 0 ? 1e18 : (dz > 0 ? z + 1 - from.z : from.z - z) * iz;
        boolean in = rock.at(x, y, z) == 1;
        for (int i = 0; i < 400; i++) {
            double t;
            int axis;
            if (tx < ty && tx < tz) {
                t = tx;
                tx += ix;
                x += sx;
                axis = 0;
            } else if (ty < tz) {
                t = ty;
                ty += iy;
                y += sy;
                axis = 1;
            } else {
                t = tz;
                tz += iz;
                z += sz;
                axis = 2;
            }
            if (t > 1) return false;
            boolean solid = rock.at(x, y, z) == 1;
            if (in) {
                in = solid;
                continue;
            }
            if (!solid) continue;
            at.set(from.x + dx * t, from.y + dy * t, from.z + dz * t);
            face.set(axis == 0 ? -sx : 0, axis == 1 ? -sy : 0, axis == 2 ? -sz : 0);
            return true;
        }
        return false;
    }

    public boolean solid(Vector3d p) {
        return rock.at((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)) == 1;
    }

    public boolean known(Vector3d p) {
        return rock.at((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)) >= 0;
    }
}
