package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class ToadShape extends TitanShape {
    public static final double MIN = 0.9, MAX = 1.2;
    public static final String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};
    public static final String WATER = "Fluid_Water", MUD = "Soil_Mud";
    public static final double ANKLE = 2.2;

    final double girth, headK, eyeK, pondK;
    final double pondX, pondZ, pondRX, pondRZ, pondFloor, pondTop;
    private final double pondTurn, bayX, bayZ, bayRX, bayRZ;
    private final double palmK, reedK, greenK, windX, windZ, towardWater;
    private final String eyeIn, eyeOut;
    static final String[][] EYES = {
        {"Rock_Crystal_Yellow_Block", "Rock_Crystal_Yellow_Block"},
        {"Rock_Crystal_Yellow_Block", "Soil_Clay_Smooth_Yellow"},
        {"Rock_Crystal_Yellow_Block", "Soil_Clay_Yellow"},
        {"Soil_Clay_Yellow", "Soil_Clay_Smooth_Orange"}
    };
    public static final java.util.Set<String> EYE_BLOCKS =
            java.util.Set.of(
                    "Rock_Crystal_Yellow_Block",
                    "Soil_Clay_Smooth_Yellow",
                    "Soil_Clay_Yellow",
                    "Soil_Clay_Smooth_Orange",
                    "Rock_Basalt",
                    "Rock_Sandstone_Red_Cobble");
    private final List<V> eyes = new ArrayList<>(), irises = new ArrayList<>();
    private final Map<String, V[]> bent = new HashMap<>();
    private final V mouth, throat, chest;
    private final List<V> glands = new ArrayList<>();
    private double eyeR;
    private final List<double[]> warts = new ArrayList<>();
    private int wartN;
    private double wartLo, wartHi;
    int water;

    final boolean magma;

    public ToadShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.of("toad"), skin, seed, scale, cls);
    }

    public static ToadShape magma(TitanSkin skin, long seed, double scale, String cls) {
        return new ToadShape(
                TitanSpecies.MAGMATOAD, skin, seed, scale, cls == null ? "brute" : cls);
    }

    private ToadShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale = Math.max(kind == TitanSpecies.MAGMATOAD ? 0.62 : MIN, Math.min(MAX, scale)),
                cls == null ? "colossus" : cls);
        this.magma = kind == TitanSpecies.MAGMATOAD;
        Random r = new Random(seed * 0x5DEECE66DL + 911);
        double g0 = lerp(r, 0.95, 1.08);
        headK = lerp(r, 0.94, 1.08);
        eyeK = lerp(r, 0.9, 1.12);
        double p0 = lerp(r, 0.9, 1.08);
        Random v = new Random(seed * 7919 + 4243);
        girth = g0 * lerp(v, 0.95, 1.05);
        pondK = p0 * lerp(v, 0.86, 1.08);
        double ar = lerp(v, 0.82, 1.18);
        double w = girth, s = scale;
        pondX = lerp(v, -2.5, 2.5);
        pondZ = lerp(v, -3, 2);
        pondRX = 13 * w * pondK * ar;
        pondRZ = 15 * pondK / ar;
        pondFloor = 23;
        pondTop = 24.6;
        pondTurn = lerp(v, -0.35, 0.35);
        if (v.nextDouble() < 0.75) {
            double a = lerp(v, 0.6, 2 * Math.PI - 0.6) + Math.PI / 2;
            double k = lerp(v, 0.5, 0.7);
            bayX = pondX + Math.sin(a) * pondRX * 0.85;
            bayZ = pondZ + Math.cos(a) * pondRZ * 0.85;
            bayRX = pondRX * k;
            bayRZ = pondRZ * k * lerp(v, 0.8, 1.2);
        } else {
            bayX = bayZ = bayRX = bayRZ = 0;
        }
        palmK = lerp(v, 0.55, 1.6);
        reedK = lerp(v, 0.3, 1.0);
        greenK = lerp(v, 1.6, 2.3);
        double wa = v.nextDouble() * 2 * Math.PI;
        windX = Math.sin(wa);
        windZ = Math.cos(wa);
        towardWater = lerp(v, 0.2, 1.0);
        String[] ey = EYES[v.nextInt(EYES.length)];
        eyeIn = ey[0];
        eyeOut = ey[1];
        wartN = (int) Math.round(lerp(v, 35, 95));
        wartLo = lerp(v, 0.9, 1.3);
        wartHi = wartLo + lerp(v, 0.4, 1.0);

        Part body = part("body", null, new V(0, 13, -2), null, 0, 0, 0, 0.5, true);
        body.ell(p(0, 13, -3), 24 * w, 11, 27);
        body.ell(p(0, 19.5, -3), 22 * w, 6.5, 24);
        body.ell(p(0, 11.5, 12), 21 * w, 9.5, 12);
        body.ell(p(0, 7, -2), 21 * w, 6.5, 23);
        for (int d = -1; d <= 1; d += 2) {
            body.ell(p(d * 16 * w, 13, -17), 10, 10, 12);
            V gl = new V(d * 14.5 * w, 22.5, 13);
            glands.add(gl);
            body.ell(gl, 4.2, 2.6, 6);
        }
        Random wr = new Random(seed * 131 + 17);
        for (int i = 0, n = 0; n < wartN && i < 600; i++) {
            double th = wr.nextDouble() * 2 * Math.PI,
                    ph = Math.acos(0.15 + 0.85 * wr.nextDouble());
            V c =
                    new V(
                            24 * w * Math.sin(ph) * Math.cos(th),
                            13 + 11 * Math.cos(ph),
                            -3 + 27 * Math.sin(ph) * Math.sin(th));
            if (c.z() > 15 || pond(c.x(), c.z()) < 1.55) continue;
            double wr0 = lerp(wr, wartLo, wartHi);
            V top = new V(c.x(), Math.max(c.y(), bodyTop(c.x(), c.z())), c.z());
            warts.add(new double[] {top.x(), top.y(), top.z(), wr0});
            n++;
            body.ell(top, wr0, wr0 * 0.8, wr0);
        }
        final double sx = s;
        body.only = (x, y, z) -> !inPond(x / sx, y / sx, z / sx) && !inGut(x / sx, y / sx, z / sx);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            V hip = front ? new V(d * 18 * w, 10, 15) : new V(d * 17 * w, 12, -16);
            V knee = front ? new V(d * 27 * w, 7, 19) : new V(d * 29 * w, 10.5, -5);
            V foot = front ? new V(d * 25 * w, 0, 25) : new V(d * 26 * w, 0, -21);
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up =
                    part(
                            n + "_upper",
                            body,
                            hip,
                            ua,
                            front ? 3.2 : 4.6,
                            1.0,
                            front ? 3.8 : 5.4,
                            0.3,
                            false);
            up.rootLen = 1.0;
            up.rootR = 0.6;
            up.seat = 0.6;
            if (front) up.cap(p(hip.add(ua.mul(1.0))), p(knee), 5.6, 4.6);
            else up.cap(p(hip.add(ua.mul(1.2))), p(knee), 6.6, 4.4);
            Part lo =
                    part(
                            n + "_lower",
                            up,
                            knee,
                            la,
                            front ? 2.6 : 3.4,
                            0.7,
                            front ? 3.0 : 3.8,
                            0.2,
                            false);
            lo.rootLen = 0.6;
            lo.rootR = 0.3;
            lo.seat = 0.4;
            lo.sole = true;
            V ankle = foot.add(new V(0, ANKLE, 0));
            Part ft =
                    part(
                            n + "_foot",
                            lo,
                            ankle,
                            new V(0, 0, 1),
                            front ? 2.0 : 2.2,
                            0.4,
                            front ? 2.2 : 2.4,
                            0.15,
                            false);
            ft.rootLen = 0.4;
            ft.rootR = 0.2;
            ft.seat = 0.3;
            ft.sole = true;
            if (front) {
                lo.cap(p(knee.add(la.mul(0.8))), p(ankle), 4.4, 3.5);
                ft.ell(p(foot.add(new V(0, 1.0, 1.2))), 4.4, 1.3, 4.2);
                for (int t = -1; t <= 1; t++) {
                    V dir = new V(t * 0.55 + d * 0.2, 0, 1).norm();
                    ft.cap(
                            p(foot.add(new V(0, 0.9, 2))),
                            p(foot.add(dir.mul(6.2)).add(new V(0, 0.8, 1.5))),
                            1.2,
                            0.9);
                }
            } else {
                lo.cap(p(knee.add(la.mul(0.8))), p(ankle), 4.0, 2.8);
                ft.ell(p(foot.add(new V(d * 0.6, 1.0, 6.5))), 4.4, 1.3, 8.0);
                for (int t = -1; t <= 1; t++) {
                    V dir = new V(t * 0.45 + d * 0.25, 0, 1).norm();
                    ft.cap(
                            p(foot.add(new V(0, 0.9, 11))),
                            p(foot.add(new V(0, 0.8, 11)).add(dir.mul(5.5))),
                            1.3,
                            0.9);
                }
            }
        }

        V hj = new V(0, 15, 18);
        Part head = part("head", body, hj, new V(0, 0, 1), 7.5, 1.0, 8.5, 0.25, false);
        head.rootLen = 1.0;
        head.rootR = 0.6;
        head.seat = 0.6;
        double hk = headK;
        head.ell(p(0, 19.0, 28), 20 * w * hk, 6.2, 13 * hk);
        head.ell(p(0, 16.8, 35 * hk), 15 * w * hk, 4.2, 7.5 * hk);
        eyeR = 5 * eyeK;
        for (int d = -1; d <= 1; d += 2) {
            V e = new V(d * 12.5 * w * hk, 25.4, 22.5);
            eyes.add(e);
            head.ell(e, eyeR, 5.4 * eyeK, eyeR);
            irises.add(e.add(new V(d * 0.35 * eyeR, 0.2, 0.75 * eyeR)));
            head.cap(
                    e.add(new V(-d * 0.9 * eyeR, 4.3 * eyeK, -0.6 * eyeR)),
                    e.add(new V(d * 0.9 * eyeR, 4.0 * eyeK, -0.3 * eyeR)),
                    1.5 * eyeK,
                    1.3 * eyeK);
        }
        mouth = new V(0, 14.5, 41 * hk);

        Part jaw =
                part("jaw", head, new V(0, 13.6, 18.5), new V(0, 0, 1), 3.4, 1.0, 3.4, 0.15, false);
        jaw.rootLen = 0.8;
        jaw.rootR = 0.4;
        jaw.seat = 0.5;
        jaw.ell(p(0, 12, 28), 19.5 * w * hk, 3.2, 12.5 * hk);
        jaw.ell(p(0, 12.2, 34 * hk), 14.5 * w * hk, 2.6, 7 * hk);

        throat = new V(0, 7.6, 24);
        Part sac =
                part(
                        "throat",
                        jaw,
                        new V(0, 9.6, 20),
                        new V(0, -0.6, 0.8),
                        3.0,
                        0.6,
                        3.2,
                        0.1,
                        false);
        sac.rootLen = 0.6;
        sac.rootR = 0.3;
        sac.seat = 0.4;
        sac.ell(throat, 12 * w, 3.6, 9);
        chest = new V(0, 11, 10);

        proportions =
                String.format(
                        "girth %.2f, head %.2f, eyes %.2f, pond %.2f%s, palms x%.2f, reeds %.2f, %d"
                                + " warts, eyes %s/%s",
                        girth,
                        headK,
                        eyeK,
                        pondK,
                        bayRX > 0 ? " with a bay" : "",
                        palmK,
                        reedK,
                        warts.size(),
                        eyeIn,
                        eyeOut);
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 1.6 * scale;
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(body, (int) Math.ceil(15 * scale), (int) Math.floor(8 * scale));
        body.propQuota = Math.max(2, (int) Math.round(body.propQuota * palmK));
        gut(body);
        fill(body);
        clue(body);
    }

    boolean inPond(double x, double y, double z) {
        return y >= pondFloor && pond(x, z) < 1;
    }

    static boolean inGut(double x, double y, double z) {
        return sq(x / 15) + sq((y - 12) / 6.5) + sq((z + 10) / 16) < 1;
    }

    private void gut(Part body) {
        double s = scale;
        for (int x = (int) Math.floor(-15 * s); x <= 15 * s; x++)
            for (int y = (int) Math.floor(5 * s); y <= 19 * s; y++)
                for (int z = (int) Math.floor(-26 * s); z <= 6 * s; z++) {
                    if (!inGut((x + 0.5) / s, (y + 0.5) / s, (z + 0.5) / s)) continue;
                    long k = key(x, y + yShift, z);
                    if (body.blocks.containsKey(k)) continue;
                    body.blocks.put(k, skin.core.pick(noise.u(x, y, z)));
                    body.vox.put(k, CORE);
                }
    }

    double pond(double x, double z) {
        double c = Math.cos(pondTurn),
                sn = Math.sin(pondTurn),
                dx = x - pondX,
                dz = z - pondZ,
                u = dx * c - dz * sn,
                w = dx * sn + dz * c;
        double d = Math.hypot(u / pondRX, w / pondRZ);
        return bayRX > 0 ? Math.min(d, Math.hypot((x - bayX) / bayRX, (z - bayZ) / bayRZ)) : d;
    }

    private void fill(Part body) {
        double s = scale;
        java.util.Set<Long> any = new java.util.HashSet<>();
        for (Part q : parts) any.addAll(q.blocks.keySet());
        double big = Math.max(pondRX, pondRZ) * 1.5;
        int x0 = (int) Math.floor((pondX - big) * s) - 1,
                x1 = (int) Math.ceil((pondX + big) * s) + 1;
        int z0 = (int) Math.floor((pondZ - big) * s) - 1,
                z1 = (int) Math.ceil((pondZ + big) * s) + 1;
        int y0 = (int) Math.floor(pondFloor * s) + yShift,
                y1 = (int) Math.floor(pondTop * s) + yShift;
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                if (pond((x + 0.5) / s, (z + 0.5) / s) >= 1) continue;
                for (int y = y0; y <= y1; y++) {
                    long k = key(x, y, z);
                    if (any.contains(k)) continue;
                    if (!any.contains(key(x, y - 1, z))
                            && body.blocks.get(key(x, y - 1, z)) == null
                            && y == y0) continue;
                    body.blocks.put(k, magma ? "Rock_Magma_Cooled" : WATER);
                    body.vox.put(k, SUB);
                    water++;
                }
            }
        List<Long> rim = new ArrayList<>();
        String poolBlock = magma ? "Rock_Magma_Cooled" : WATER;
        for (Map.Entry<Long, String> e : body.blocks.entrySet()) {
            if (!e.getValue().equals(poolBlock)) continue;
            long k = e.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            if (!body.blocks.containsKey(key(x + 1, y, z))
                    || !body.blocks.containsKey(key(x - 1, y, z))
                    || !body.blocks.containsKey(key(x, y, z + 1))
                    || !body.blocks.containsKey(key(x, y, z - 1))) rim.add(k);
        }
        for (long k : rim) {
            body.blocks.put(k, magma ? "Rock_Volcanic" : "Soil_Sand_White");
            body.vox.put(k, SIDE);
            water--;
        }
    }

    private void clue(Part t) {
        List<Long> glow = new ArrayList<>(), grown = new ArrayList<>();
        double sx = 0, sy = 0, sz = 0;
        int m = 0;
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            if (!e.getValue().startsWith("Rock_Crystal_")) continue;
            long k = e.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            boolean seen = false;
            for (int[] o :
                    new int[][] {
                        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
                    }) if (!t.vox.containsKey(key(x + o[0], y + o[1], z + o[2]))) seen = true;
            if (!seen) continue;
            (e.getValue().endsWith("_Block") ? glow : grown).add(k);
            if (e.getValue().endsWith("_Block")) {
                sx += x;
                sy += y;
                sz += z;
                m++;
            }
        }
        if (m == 0) return;
        final double cx = sx / m, cy = sy / m, cz = sz / m;
        java.util.Comparator<Long> mid =
                java.util.Comparator.<Long>comparingDouble(
                                k -> sq(kx(k) - cx) + sq(ky(k) - cy) + sq(kz(k) - cz))
                        .thenComparing(k -> k);
        glow.sort(mid);
        grown.sort(mid);
        for (int i = 3; i < glow.size(); i++) {
            t.blocks.put(glow.get(i), skin.belly.pick(0.5));
            t.vox.put(glow.get(i), SIDE);
        }
        for (int i = 2; i < grown.size(); i++) {
            long k = grown.get(i);
            t.blocks.remove(k);
            t.vox.remove(k);
            t.rot.remove(k);
        }
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("under its throat", 0, -1, 0.35),
                new UndergroundChamber.Way("left side of its chest", 1, -0.3, 0.2),
                new UndergroundChamber.Way("right side of its chest", -1, -0.3, 0.2));
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int x, int y, int z, double u) {
        double s = scale, bx = (x + 0.5) / s, by = (y - yShift + 0.5) / s, bz = (z + 0.5) / s;
        String n = q.name;
        if (skin.liveTerrain) {
            if (layer == CORE || layer == SUB) return null;
            if (n.equals("head")) {
                for (int i = 0; i < eyes.size(); i++) {
                    V e = eyes.get(i);
                    double dx = bx - e.x(),
                            dy = by - e.y(),
                            dz = bz - e.z(),
                            dd = sq(dx / eyeR) + sq(dy / (5.4 * eyeK)) + sq(dz / eyeR);
                    if (dd > 1.6) continue;
                    if (dz < -0.35 * eyeR && dy > -1) return null;
                    if (Math.abs(dy - 0.3) < 0.75 * eyeK) return "Rock_Basalt";
                    V ir = irises.get(i);
                    return Math.hypot(bx - ir.x(), bz - ir.z()) < 0.45 * eyeR ? eyeIn : eyeOut;
                }
                if (lip(bx, by, bz)) return "Soil_Mud";
            } else if (n.equals("jaw") && (by > 13.0 || lip(bx, by, bz))) return "Soil_Mud";
            return null;
        }
        if (n.equals("body")) {
            double pd = pond(bx, bz);
            if (pd < 1 && by < pondFloor + 0.5 && by > pondFloor - 3)
                return layer == TOP || layer == SIDE ? MUD : null;
            if (pd < 1.35 && by > pondFloor - 2.5 && (layer == TOP || layer == SIDE))
                return pd < 1.18 ? "Soil_Sand_White" : "Soil_Gravel_Sand";
            for (V g : glands)
                if (sq(bx - g.x()) / 17.6 + sq(by - g.y()) / 6.8 + sq(bz - g.z()) / 36 < 1.25
                        && layer != CORE
                        && layer != SUB) return "Rock_Sandstone_Red";
            if (by < 6.5 && (layer == SIDE || layer == TOP)) return skin.belly.pick(u);
            if ((layer == SIDE || layer == TOP) && wart(bx, by, bz)) return "Rock_Sandstone_Red";
            return null;
        }
        if (n.equals("head")) {
            if (layer == CORE || layer == SUB) return null;
            for (int i = 0; i < eyes.size(); i++) {
                V e = eyes.get(i);
                double dx = bx - e.x(),
                        dy = by - e.y(),
                        dz = bz - e.z(),
                        dd = sq(dx / eyeR) + sq(dy / (5.4 * eyeK)) + sq(dz / eyeR);
                if (dy > 3.0 * eyeK && dd < 2.6) return "Rock_Sandstone_Red_Cobble";
                if (dd > 1.6) continue;
                if (dz < -0.35 * eyeR && dy > -1)
                    return layer == TOP ? "Rock_Sandstone_Red" : "Rock_Sandstone_Red";
                if (Math.abs(dy - 0.3) < 0.75 * eyeK) return "Rock_Basalt";
                V ir = irises.get(i);
                return Math.hypot(bx - ir.x(), bz - ir.z()) < 0.45 * eyeR ? eyeIn : eyeOut;
            }
            if (lip(bx, by, bz)) return "Soil_Mud";
            if ((layer == SIDE || layer == TOP) && wart(bx, by, bz)) return "Rock_Sandstone_Red";
            return null;
        }
        if (n.equals("jaw")) {
            if (layer != SIDE && layer != TOP) return null;
            return by > 13.0 || lip(bx, by, bz) ? "Soil_Mud" : by < 11 ? skin.belly.pick(u) : null;
        }
        if (n.equals("throat"))
            return layer == CORE || layer == SUB
                    ? null
                    : u < 0.65 ? "Rock_Sandstone_White" : "Soil_Sand_White";
        if (n.startsWith("leg_")) {
            if (layer != SIDE && layer != TOP) return null;
            if (n.endsWith("_lower") && by < 2.4) return "Rock_Sandstone_Red";
            if (layer == TOP) return skin.side.pick(u);
            return null;
        }
        return null;
    }

    private boolean wart(double x, double y, double z) {
        for (double[] w : warts)
            if (sq(x - w[0]) + sq(y - w[1]) + sq(z - w[2]) < sq(w[3] + 0.6)) return true;
        return false;
    }

    private boolean lip(double x, double y, double z) {
        double side = Math.abs(x), line = 14.2 + Math.max(0, 31 - z) * 0.85;
        return Math.abs(y - line) < 1.1 && z > 21.5 && z < 31 && side > 9 || y < 14.6 && y > 12.6;
    }

    private static double bodyTop(double x, double z) {
        double q = 1 - sq(x / 22) - sq((z + 3) / 24);
        return q <= 0 ? 0 : 19.5 + 6.5 * Math.sqrt(q);
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        double s = scale, bx = (x + 0.5) / s, bz = (z + 0.5) / s, by = (y - yShift + 0.5) / s;
        if (q.name.equals("body")) {
            double pd = pond(bx, bz);
            if (pd < 1.0) return null;
            if (pd < 1.0 + 0.45 * reedK && by > pondFloor - 2.5)
                return noise.u(x, 77, z) < 0.55
                        ? "Plant_Reeds_Water"
                        : noise.u(x, 78, z) < 0.6 ? "Plant_Reeds_Arid" : "Plant_Grass_Sharp_Tall";
            return pd < greenK ? plant : null;
        }
        if (q.name.equals("head")) return null;
        return null;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        if (!q.name.equals("body")) return false;
        double s = scale, pd = pond((x + 0.5) / s, (z + 0.5) / s), by = (y - yShift + 0.5) / s;
        return pd > 1.15 && pd < 2.5 && by > pondFloor - 3;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    public double[] leans(int[] at) {
        double s = scale,
                dx = pondX * s - (at[0] + 0.5),
                dz = pondZ * s - (at[2] + 0.5),
                l = Math.max(1e-6, Math.hypot(dx, dz));
        double x = towardWater * dx / l + (1 - towardWater) * windX,
                z = towardWater * dz / l + (1 - towardWater) * windZ;
        double u = noise.u(at[0], 9, at[2]) * 6.2832;
        return new double[] {x + 0.3 * Math.sin(u), z + 0.3 * Math.cos(u)};
    }

    private static double sq(double v) {
        return v * v;
    }

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    public List<V> eyes() {
        return irises.stream().map(this::up).toList();
    }

    public List<V> eyeBalls() {
        return eyes.stream().map(this::up).toList();
    }

    public double eyeSize() {
        return 1.7 * eyeR * scale + 1;
    }

    public double halfWide() {
        return 22 * girth * scale;
    }

    public double halfLong() {
        return 26 * scale;
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg);
        return new V[] {up(b[0]), up(b[1]), up(b[2])};
    }

    public V mouth() {
        return up(mouth);
    }

    public V throat() {
        return up(throat);
    }

    V chest() {
        return up(chest);
    }

    public V pond() {
        return up(new V(pondX, pondTop, pondZ));
    }

    double belly() {
        return 1.0 * scale;
    }

    public double back() {
        return 25 * scale;
    }

    @Override
    public int reach() {
        return (int) (50 * scale) + 8;
    }
}
