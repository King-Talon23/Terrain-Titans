package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.annotation.Nullable;

public final class BearShape extends TitanShape implements QuadrupedShape {
    public static final double MIN = 0.85, MAX = 1.25;
    static final String[][] BARK = {
        {
            "Wood_Oak_Trunk_Full",
            "Wood_Oak_Trunk",
            "Wood_Oak_Roots",
            "Plant_Sapling_Oak",
            "Wood_Dry_Trunk_Full"
        },
        {
            "Wood_Birch_Trunk_Full",
            "Wood_Birch_Trunk",
            "Wood_Birch_Roots",
            "Plant_Sapling_Birch",
            "Wood_Beech_Trunk_Full"
        },
        {
            "Wood_Ash_Trunk_Full",
            "Wood_Ash_Trunk",
            "Wood_Ash_Roots",
            "Plant_Sapling_Ash",
            "Wood_Dry_Trunk_Full"
        }
    };
    static final String[] BARK_NAME = {"oak", "birch", "ash"};
    static final String[] SHELF = {
        "Plant_Crop_Mushroom_Shelve_Brown",
        "Plant_Crop_Mushroom_Shelve_Yellow",
        "Plant_Crop_Mushroom_Shelve_Green"
    };
    static final String CLAW = "Wood_Gnarled_Roots",
            NOSE = "Wood_Burnt_Trunk_Full",
            MOUTH = "Wood_Burnt_Trunk_Full",
            DIRT = "Soil_Dirt",
            MOSS = "Plant_Moss_Block_Green",
            MOSS_DARK = "Plant_Moss_Block_Green_Dark",
            MOSS_STONE = "Rock_Stone_Mossy";
    static final String EYE = "Rock_Crystal_Yellow_Block";

    final double S, bodyY, girth, lenK, mossK, z0, hollowR, hollowD;
    final int bark, shelf;
    final String bark0, wood, roots, scarWood;
    private final double mossAt;
    private final int scarSide;
    private final double scarZ, scarY, scarTilt;
    private final boolean scarred;
    private final Map<String, V[]> bent = new HashMap<>();
    private final List<V> eyes = new ArrayList<>();
    private final List<double[]> strands = new ArrayList<>(), clods = new ArrayList<>();
    private final V hc, muzzle;
    int shelves, stubs, saplings;

    public BearShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.of("bear"), skin, seed, scale, cls);
    }

    public static BearShape hedgehog(TitanSkin skin, long seed, double scale, String cls) {
        return new BearShape(TitanSpecies.of("hedgehog"), skin, seed, scale, cls);
    }

    public static BearShape sandmole(TitanSkin skin, long seed, double scale, String cls) {
        return new BearShape(TitanSpecies.of("sandmole"), skin, seed, scale, cls);
    }

    public static BearShape porcupine(TitanSkin skin, long seed, double scale, String cls) {
        return new BearShape(TitanSpecies.of("porcupine"), skin, seed, scale, cls);
    }

    public static BearShape frostbear(TitanSkin skin, long seed, double scale, String cls) {
        return new BearShape(TitanSpecies.of("frostbear"), skin, seed, scale, cls);
    }

    private BearShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale * sized(seed))),
                cls == null ? "brute" : cls);
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 1031);
        bark = r.nextInt(BARK.length);
        bark0 = BARK[bark][0];
        wood = BARK[bark][1];
        roots = BARK[bark][2];
        scarWood = BARK[bark][4];
        boolean isHedge = kind.id().equals("hedgehog"),
                isPorc = kind.id().equals("porcupine"),
                isMole = kind.id().equals("sandmole"),
                isFrost = kind.id().equals("frostbear");
        double g0 = lerp(r, 0.94, 1.08), l0 = lerp(r, 0.92, 1.1);
        girth = g0 * (isHedge ? 1.24 : isPorc ? 0.96 : isMole ? 1.28 : isFrost ? 1.12 : 1.0);
        lenK = l0 * (isHedge ? 0.72 : isPorc ? 0.84 : isMole ? 0.94 : 1.0);
        mossK = lerp(r, 0.15, 0.95);
        mossAt = r.nextDouble() * 1000;
        shelf = r.nextInt(SHELF.length);
        scarred = r.nextDouble() < 0.7;
        scarSide = r.nextBoolean() ? 1 : -1;
        scarZ = lerp(r, -8, 3) * lenK;
        scarY = lerp(r, 1, 4);
        scarTilt = lerp(r, -0.5, 0.5);
        double g = girth;
        bodyY = isMole ? 9.4 : isHedge ? 10.6 : isPorc ? 10.4 : 12;
        z0 = -18 * lenK;
        hollowR = 3.1 * g;
        hollowD = lerp(r, 4.2, 5.2);

        Part body = part("body", null, new V(0, bodyY, 0), null, 0, 0, 0, 0.15, true);
        body.cap(p(0, bodyY - 0.8, z0 - 2), p(0, bodyY, z0 + 8), 4.9 * g, 5.8 * g);
        body.cap(p(0, bodyY, z0 + 7), p(0, bodyY, 6), 5.8 * g, 6.0 * g);
        body.ell(p(0, bodyY - 2.6, -1.5 * lenK), 5.3 * g, 4.6, 10.5 * lenK);
        if (isHedge) {
            body.ell(p(0, bodyY + 2.4, -1.0 * lenK), 7.4 * g, 6.8, 11.2 * lenK);
            for (int i = 0; i < 6; i++)
                for (int side = -2; side <= 2; side++) {
                    double bz = -11.5 * lenK + i * 4.4 * lenK;
                    double ang = side * 0.42;
                    double sx0 = Math.sin(ang) * 5.8 * g, sy0 = bodyY + 2.6 + Math.cos(ang) * 5.2;
                    double len = 7.6 - Math.abs(side) * 0.9 + (i % 2) * 1.4;
                    body.cap(
                            p(sx0, sy0, bz),
                            p(sx0 + Math.sin(ang) * len, sy0 + Math.cos(ang) * len, bz - 2.4),
                            1.75,
                            0.72);
                }
        } else if (isPorc) {
            for (int i = 0; i < 6; i++)
                for (int side = -2; side <= 2; side++) {
                    double bz = -13.5 * lenK + i * 4.5 * lenK;
                    double ang = side * 0.48;
                    double sx0 = Math.sin(ang) * 4.2 * g, sy0 = bodyY + 3.2 + Math.cos(ang) * 3.2;
                    double fan = 11.5 + (5 - i) * 1.1 - Math.abs(side) * 1.2;
                    body.cap(
                            p(sx0, sy0, bz),
                            p(
                                    sx0 + Math.sin(ang) * fan * 0.85,
                                    sy0 + Math.cos(ang) * fan * 0.88,
                                    bz - fan * 0.72),
                            1.55,
                            0.52);
                }
        } else if (isFrost) {
            body.ell(p(0, bodyY + 5.8, 2.5), 5.6 * g, 4.4, 7.8);
            for (int i = 0; i < 5; i++)
                body.cap(
                        p(0, bodyY + 5.5, -11 * lenK + i * 4.8),
                        p(0, bodyY + 12.2 - i * 0.4, -13.5 * lenK + i * 4.8),
                        2.0,
                        0.6);
        } else if (isMole) {
            body.ell(p(0, bodyY + 1.4, 1.5), 7.8 * g, 4.4, 12.5 * lenK);
            for (int i = 0; i < 5; i++) {
                double bz = -10.5 * lenK + i * 5.2 * lenK;
                body.ell(p(0, bodyY + 4.4, bz), 6.2 * g, 1.8, 2.2);
            }
        }
        body.ell(p(0, bodyY + 0.9, -1.0 * lenK), 4.6 * g, 5.8 * g, 11.0 * lenK);
        body.ell(p(0, bodyY + 1.0, 4.5), 4.7 * g, 4.8, 6.5);
        body.ell(p(0, bodyY - 0.6, 8.5), 6.0 * g, 5.6, 5.0);
        for (int d = -1; d <= 1; d += 2)
            body.ell(p(d * 2.6 * g, bodyY - 0.8, -8.2 * lenK), 3.2, 5.2, 4.6);
        int nStub = r.nextDouble() < 0.75 ? 1 + r.nextInt(2) : 0;
        for (int i = 0; i < nStub; i++) {
            double a = lerp(r, -1.0, 1.0),
                    z = lerp(r, -10, 2) * lenK,
                    x = Math.sin(a) * 5.4 * g,
                    y = bodyY + Math.cos(a) * 5.4 * g;
            V from = new V(x * 0.8, y - 0.6, z),
                    to =
                            from.add(
                                    new V(
                                            Math.sin(a) * 3.2 + lerp(r, -0.8, 0.8),
                                            Math.cos(a) * 3.0 + 0.5,
                                            lerp(r, -2.2, 2.2)));
        }
        final double sx = S;
        body.only =
                (x, y, z) ->
                        !(z / sx < z0 + jag(x / sx, y / sx)
                                || hollow(x / sx, y / sx, z / sx)
                                || throat(x / sx, y / sx, z / sx));

        V shoulder = new V(0, bodyY - 0.4, 11.4), hj = new V(0, bodyY + 0.4, 16);
        Part nk = part("neck", body, shoulder, hj.sub(shoulder).norm(), 4.6, 0.8, 4.0, 0.15, false);
        nk.rootLen = 1.2;
        nk.rootR = 1.0;
        nk.seat = 1.0;
        nk.cap(p(0, bodyY + 0.2, 12.0), p(0, bodyY + 0.4, 16.2), 4.6 * g, 4.3 * g);
        int nr = 26;
        for (int i = 0; i < nr; i++) {
            double a = i * 2 * Math.PI / nr + lerp(r, -0.12, 0.12),
                    cr = 4.6 * g,
                    len = lerp(r, 3.4, 6.6),
                    up = Math.cos(a);
            if (up > 0.35) len = 0.8 + (len - 3.4) * 0.25;
            else if (up > -0.2) len *= 0.8;
            V at =
                    new V(
                            Math.sin(a) * cr,
                            bodyY + 0.6 + Math.cos(a) * cr,
                            12.0 + lerp(r, -0.4, 0.4));
            V dir = new V(Math.sin(a), Math.cos(a), -lerp(r, 0.08, 0.25)).norm();
            V
                    mid =
                            at.add(dir.mul(len * 0.55))
                                    .add(new V(lerp(r, -0.4, 0.4), lerp(r, -0.4, 0.4), 0)),
                    end =
                            at.add(dir.mul(len))
                                    .add(
                                            new V(
                                                    lerp(r, -0.6, 0.6),
                                                    lerp(r, -0.6, 0.6),
                                                    lerp(r, -0.5, 0.3)));
            double r0 = lerp(r, 0.9, 1.25);
            body.cap(p(at), p(mid), r0, r0 * 0.8);
            body.cap(p(mid), p(end), r0 * 0.8, 0.5);
            strands.add(new double[] {at.x(), at.y(), at.z(), mid.x(), mid.y(), mid.z(), r0});
            strands.add(
                    new double[] {mid.x(), mid.y(), mid.z(), end.x(), end.y(), end.z(), r0 * 0.8});
            if (i % 2 == 0 && up < 0.35) {
                V c = at.add(dir.mul(lerp(r, 1.0, 2.2))).add(new V(0, 0, -0.3));
                double cr2 = lerp(r, 1.3, 2.0);
                body.ell(p(c), cr2, cr2, 1.2);
                clods.add(new double[] {c.x(), c.y(), c.z(), cr2});
            } else if (i % 2 == 0) {
                lerp(r, 1.0, 2.2);
                lerp(r, 1.3, 2.0);
            }
        }
        body.ell(p(0, bodyY + 0.6, 12.4), 5.2 * g, 5.2 * g, 1.3);

        hc = new V(0, bodyY + (isMole ? -0.8 : 0.9), isHedge ? 16.4 : isPorc ? 17.8 : 20.2);
        Part head = part("head", nk, hj, new V(0, 0, 1), 3.8, 0.8, 3.4, 0.15, false);
        head.rootLen = 1.0;
        head.rootR = 0.8;
        head.seat = 1.0;
        if (isMole) {
            head.ell(hc, 4.4, 3.6, 4.8);
            head.cap(p(hc.add(new V(0, -0.4, 2.2))), p(hc.add(new V(0, -1.2, 10.6))), 3.1, 0.85);
            muzzle = hc.add(new V(0, -1.2, 11.2));
            for (int d = -1; d <= 1; d += 2) eyes.add(hc.add(new V(d * 2.2, 0.6, 3.2)));
        } else if (isHedge || isPorc) {
            head.ell(hc, 3.8, 3.4, 3.8);
            head.cap(p(hc.add(new V(0, -0.8, 2.0))), p(hc.add(new V(0, -1.5, 6.4))), 2.3, 1.15);
            head.ell(p(hc.add(new V(0, -1.3, 6.7))), 1.2, 1.0, 0.9);
            muzzle = hc.add(new V(0, -1.4, 7.2));
            for (int d = -1; d <= 1; d += 2) {
                head.ell(p(hc.add(new V(d * 3.0, 3.1, -0.8))), 1.2, 1.2, 0.8);
                eyes.add(hc.add(new V(d * 2.2, 0.8, 3.0)));
            }
        } else {
            head.ell(hc, 4.5, 4.2, 4.6);
            head.ell(p(hc.add(new V(0, 1.4, 1.2))), 3.9, 2.8, 3.4);
            head.cap(p(hc.add(new V(0, -0.9, 2.5))), p(hc.add(new V(0, -1.6, 8.4))), 2.7, 2.1);
            head.ell(p(hc.add(new V(0, -1.2, 8.7))), 1.6, 1.3, 1.1);
            muzzle = hc.add(new V(0, -1.4, 9.4));
            for (int d = -1; d <= 1; d += 2) {
                head.ell(p(hc.add(new V(d * 3.5, 3.9, -1.0))), 1.6, 1.6, 1.0);
                head.ell(p(hc.add(new V(d * 2.8, -1.1, 0.6))), 2.2, 2.4, 2.6);
                eyes.add(hc.add(new V(d * 2.4, 1.0, 3.9)));
            }
        }
        Part jaw =
                part(
                        "jaw",
                        head,
                        hc.add(new V(0, -2.6, 1.2)),
                        new V(0, -0.15, 1).norm(),
                        1.8,
                        0.6,
                        1.6,
                        0.1,
                        false);
        jaw.rootLen = 0.6;
        jaw.rootR = 0.4;
        jaw.seat = 0.6;
        jaw.cap(
                p(hc.add(new V(0, -3.0, 2.4))),
                p(hc.add(new V(0, -3.4, (isHedge || isPorc) ? 5.6 : 7.6))),
                1.8,
                1.2);

        for (int i = 0; i < 4; i++) {
            String n = LEGS[i];
            int d = i % 2 == 0 ? 1 : -1;
            boolean front = i < 2;
            V hip =
                    isMole
                            ? (front
                                    ? new V(d * 5.4 * g, bodyY - 1.4, 5.8)
                                    : new V(d * 4.4 * g, bodyY - 1.6, -6.4 * lenK))
                            : (front
                                    ? new V(d * 2.6 * g, bodyY - 4.4, 7.2)
                                    : new V(d * 2.5 * g, bodyY - 4.6, -6.6 * lenK));
            V knee =
                    isMole
                            ? (front
                                    ? new V(d * 6.0 * g, 4.2, 6.8)
                                    : new V(d * 5.0 * g, 4.2, -5.0 * lenK))
                            : (front
                                    ? new V(d * 3.4 * g, 4.6, 8.4)
                                    : new V(d * 3.3 * g, 5.0, -4.8 * lenK));
            V foot =
                    isMole
                            ? (front
                                    ? new V(d * 6.2 * g, 0, 7.8)
                                    : new V(d * 5.2 * g, 0, -7.2 * lenK))
                            : (front
                                    ? new V(d * 3.6 * g, 0, 9.4)
                                    : new V(d * 3.5 * g, 0, -7.6 * lenK));
            bent.put(n, new V[] {hip, knee, foot});
            V ua = knee.sub(hip).norm(), la = foot.sub(knee).norm();
            Part up = part(n + "_upper", body, hip, ua, 2.8, 1.0, 3.2, 0.12, false);
            up.rootLen = 1.2;
            up.rootR = 0.6;
            up.seat = 0.6;
            up.cap(p(hip.add(ua.mul(1.0))), p(knee), 3.0, 2.8);
            Part lo = part(n + "_lower", up, knee, la, 2.3, 0.8, 2.6, 0.1, false);
            lo.rootLen = 0.8;
            lo.rootR = 0.4;
            lo.seat = 0.5;
            lo.sole = true;
            lo.ell(p(knee), 3.0, 3.0, 3.0);
            lo.cap(p(knee.add(la.mul(1.0))), p(foot.add(new V(0, 1.8, 0))), 2.8, 2.6);
            if (isMole && front) {
                lo.ell(p(foot.add(new V(d * 0.6, 1.3, 1.4))), 3.4, 1.5, 3.6);
                for (int t = -1; t <= 1; t++) {
                    V c0 = foot.add(new V(d * 0.6 + t * 1.4, 1.0, 4.2)),
                            c1 = c0.add(new V(t * 0.25, -0.7, 2.0));
                    lo.cap(p(c0), p(c1), 0.75, 0.4);
                }
            } else {
                lo.ell(p(foot.add(new V(0, 1.2, front ? 1.3 : 1.0))), 3.0, 1.4, front ? 3.4 : 3.9);
                for (int t = -1; t <= 1; t++) {
                    V c0 = foot.add(new V(t * 1.3, 0.9, front ? 4.2 : 4.4)),
                            c1 = c0.add(new V(t * 0.2, -0.6, 1.6));
                    lo.cap(p(c0), p(c1), 0.6, 0.5);
                }
            }
        }

        for (Part q : parts)
            if (q.parent != null)
                q.only =
                        (x, y, z) ->
                                !(z / sx < z0 + jag(x / sx, y / sx)
                                        || hollow(x / sx, y / sx, z / sx));
        final double trunkR = 5.6 * g;
        for (Part q : parts)
            if (q.name.startsWith("leg_") && q.name.endsWith("_upper"))
                q.only =
                        (x, y, z) ->
                                !(z / sx < z0 + jag(x / sx, y / sx)
                                        || hollow(x / sx, y / sx, z / sx)
                                        || sq(x / sx) + sq(y / sx - bodyY) < trunkR * trunkR
                                                && z / sx < 10.5);
        proportions =
                String.format(
                        "size %.2f, %s bark, girth %.2f, length %.2f, moss %.2f, %s shelves, %s",
                        sized(seed),
                        BARK_NAME[bark],
                        girth,
                        lenK,
                        mossK,
                        SHELF[shelf].substring(SHELF[shelf].lastIndexOf('_') + 1).toLowerCase(),
                        scarred
                                ? "a scar on its " + (scarSide > 0 ? "left" : "right") + " flank"
                                : "no scar");
        for (Part q : parts) if (q.parent != null && q.parent.parent == null) q.deep = 1.8 * scale;
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(body, (int) Math.ceil((bodyY + 2) * scale), (int) Math.floor((bodyY - 3) * scale));
        if (skin.liveTerrain) {
            paintEyesAndAccents();
        } else {
            paint();
            shelves(new Random(seed * 271 + 5));
            saplings(new Random(seed * 433 + 9));
        }
    }

    private void saplings(Random r) {
        Part body = parts.get(0);
        double u = r.nextDouble();
        int want = u < 0.2 ? 0 : u < 0.7 ? 1 : 2;
        List<Long> at = new ArrayList<>();
        for (var e : body.vox.entrySet()) if (e.getValue() == COVER) at.add(e.getKey());
        at.sort(null);
        java.util.Collections.shuffle(at, r);
        List<Long> put = new ArrayList<>();
        for (long k : at) {
            if (put.size() >= want) break;
            boolean far = true;
            for (long o : put) if (Math.hypot(kx(o) - kx(k), kz(o) - kz(k)) < 6 * S) far = false;
            if (!far || ky(k) < (bodyY + 3) * S + yShift) continue;
            body.blocks.put(k, BARK[bark][3]);
            put.add(k);
            saplings++;
        }
    }

    static double sized(long seed) {
        return 0.9 + 0.22 * new Random(seed * 6151 + 29).nextDouble();
    }

    private double jag(double x, double y) {
        double a = Math.atan2(x, y - bodyY);
        return 0.9 + 0.9 * Math.sin(a * 3 + girth * 7) + 0.5 * Math.sin(a * 7 + lenK * 5);
    }

    boolean throatNear(double x, double y, double z) {
        return sq(x) + sq(y - bodyY + 0.4) + sq(z - 11.4) < sq(7.0 * girth);
    }

    boolean throat(double x, double y, double z) {
        return z > 8.5 && y < bodyY - 0.9 && Math.abs(x) < 6.0 * girth;
    }

    boolean hollow(double x, double y, double z) {
        if (z > z0 + hollowD) return false;
        double k = (z - z0) / hollowD, rr = hollowR * (1 - 0.35 * k * k);
        return sq(x) + sq((y - bodyY - 1.6) / 1.05) < rr * rr;
    }

    private void paintEyesAndAccents() {
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals(UndergroundChamber.CAGE_BLOCK)
                        || b.equals("Rock_Crystal_Void_Block")
                        || b.startsWith("Plant_")) continue;
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                if (q.name.equals("head")) {
                    for (V ey : eyes)
                        if (Math.abs(x - ey.x()) < 0.75
                                && Math.abs(y - ey.y()) < 0.6
                                && Math.abs(z - ey.z()) < 1.4) e.setValue(EYE);
                    if (z > hc.z() + 7.9) e.setValue(NOSE);
                } else if (q.name.equals("jaw") && y > hc.y() - 2.7) {
                    e.setValue(MOUTH);
                } else if (q.name.startsWith("leg_")
                        && q.name.endsWith("_lower")
                        && y < 2.6
                        && claw(q, x, y, z)) {
                    e.setValue(CLAW);
                }
            }
    }

    private void paint() {
        String id = kind.id();
        if (!id.equals("bear")) {
            paintVariant(id);
            return;
        }
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals(UndergroundChamber.CAGE_BLOCK)
                        || b.equals("Rock_Crystal_Void_Block")
                        || b.startsWith("Plant_")) continue;
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                Byte layer = q.vox.get(k);
                boolean out = layer != null && (layer == TOP || layer == SIDE || layer == NECK);
                String n;
                if (!out)
                    n =
                            q.name.equals("neck")
                                            || q.name.equals("head") && z < 17.8
                                            || q.name.endsWith("1_upper")
                                            || q.name.equals("body")
                                                    && z > 5.5
                                                    && throatNear(x, y, z)
                                    ? DIRT
                                    : layer != null && layer == SUB ? bark0 : wood;
                else if (q.name.equals("body")) n = bodyAt(x, y, z);
                else if (q.name.equals("neck"))
                    n =
                            z < 16.8
                                    ? DIRT
                                    : y < bodyY - 0.5 || z < 17.0
                                            ? (StagShape.hash(kx(k) * 13 + ky(k) * 7 + kz(k)) < 0.5
                                                    ? DIRT
                                                    : roots)
                                            : bark0;
                else if (q.name.equals("head")) {
                    n = z < 17.8 ? DIRT : bark0;
                    for (V ey : eyes)
                        if (Math.abs(x - ey.x()) < 0.75
                                && Math.abs(y - ey.y()) < 0.6
                                && Math.abs(z - ey.z()) < 1.4) n = EYE;
                    if (z > hc.z() + 7.9) n = NOSE;
                    else if (z >= 17.8
                            && y > hc.y() + 2.2
                            && z < hc.z() + 1.5
                            && StagShape.hash(kx(k) * 13 + kz(k) * 7) < 0.4) n = roots;
                } else if (q.name.equals("jaw")) n = y > hc.y() - 2.7 ? MOUTH : bark0;
                else if (q.name.startsWith("leg_"))
                    n =
                            y < 2.6
                                    ? (q.name.endsWith("_lower") && claw(q, x, y, z) ? CLAW : roots)
                                    : bark0;
                else n = bark0;
                e.setValue(n);
            }
    }

    private void paintVariant(String id) {
        for (Part q : parts)
            for (var e : q.blocks.entrySet()) {
                long k = e.getKey();
                String b = e.getValue();
                if (b.startsWith("Titan_Core")
                        || b.equals(UndergroundChamber.CAGE_BLOCK)
                        || b.equals("Rock_Crystal_Void_Block")) continue;
                double x = (kx(k) + 0.5) / S, y = (ky(k) - yShift + 0.5) / S, z = (kz(k) + 0.5) / S;
                double h = StagShape.hash(kx(k) * 19 + ky(k) * 11 + kz(k) * 7);
                String n;
                if (id.equals("hedgehog")) {
                    double rOut = Math.hypot(x, y - (bodyY + 2.4));
                    n =
                            rOut > 10.6
                                    ? (h < 0.4
                                            ? "Rock_Crystal_Yellow_Block"
                                            : "Plant_Moss_Block_Green")
                                    : (y > bodyY + 2.0 || rOut > 7.4)
                                            ? (h < 0.65
                                                    ? "Plant_Moss_Block_Green_Dark"
                                                    : "Plant_Moss_Block_Green")
                                            : (h < 0.5 ? "Rock_Sandstone" : "Soil_Sand");
                } else if (id.equals("porcupine")) {
                    n =
                            y > bodyY + 6.8
                                    ? (h < 0.55 ? "Rock_Crystal_Cyan_Block" : "Rock_Ice")
                                    : y > bodyY + 3.2
                                            ? "Rock_Ice"
                                            : (h < 0.55 ? "Soil_Snow" : "Rock_Ice_Permafrost");
                } else if (id.equals("frostbear")) {
                    n =
                            y > bodyY + 6.5
                                    ? (h < 0.4 ? "Rock_Crystal_Cyan_Block" : "Rock_Ice")
                                    : (h < 0.5
                                            ? "Soil_Snow"
                                            : h < 0.8 ? "Rock_Ice_Permafrost" : "Rock_Ice");
                } else {
                    n =
                            (q.name.endsWith("_lower") && y < 5.2)
                                    ? "Rock_Basalt"
                                    : y > bodyY + 3.2
                                            ? (h < 0.55 ? "Rock_Sandstone_Red" : "Soil_Sand_Red")
                                            : (h < 0.55 ? "Rock_Sandstone" : "Soil_Sand");
                }
                if (q.name.equals("head")) {
                    for (V ey : eyes)
                        if (Math.abs(x - ey.x()) < 0.85
                                && Math.abs(y - ey.y()) < 0.65
                                && Math.abs(z - ey.z()) < 1.5)
                            n =
                                    id.equals("porcupine") || id.equals("frostbear")
                                            ? "Rock_Crystal_Cyan_Block"
                                            : "Rock_Crystal_Yellow_Block";
                    if (z > hc.z() + 7.8)
                        n = id.equals("sandmole") ? "Rock_Sandstone_Red" : "Rock_Basalt";
                } else if (q.name.startsWith("leg_")
                        && q.name.endsWith("_lower")
                        && y < 2.6
                        && claw(q, x, y, z)) {
                    n =
                            id.equals("porcupine") || id.equals("frostbear")
                                    ? "Rock_Ice"
                                    : "Rock_Basalt";
                }
                e.setValue(n);
            }
    }

    private String bodyAt(double x, double y, double z) {
        if (z > 5.5
                && sq(x) + sq(y - bodyY + 0.4) < sq(7.0 * girth)
                && (z > 11.2 || throatNear(x, y, z))) return DIRT;
        if (strand(x, y, z)) return roots;
        if (clod(x, y, z) || z > 11.2 && sq(x) + sq(y - bodyY - 0.6) < sq(5.4 * girth))
            return StagShape.hash((int) Math.floor(x * 2) * 31 + (int) Math.floor(y * 2)) < 0.55
                    ? DIRT
                    : roots;
        if (z < z0 + hollowD + 1.2 && sq(x) + sq(y - bodyY - 1.6) < sq(hollowR + 1.1)) {
            return y < bodyY + 1.6 - hollowR + 1.2
                    ? (StagShape.hash((int) (x * 3) * 7 + (int) (z * 3)) < 0.5 ? MOSS_STONE : MOSS)
                    : wood;
        }
        if (scarred && scar(x, y, z)) return scarWood;
        if (moss(x, y, z)) return mossy(x, z) > 1.1 ? MOSS_DARK : MOSS;
        return bark0;
    }

    private boolean moss(double x, double y, double z) {
        return y > bodyY + 1.5 && mossy(x, z) > 1.05 - 1.25 * mossK;
    }

    private double mossy(double x, double z) {
        return Math.sin(x / 4.0 + mossAt) * Math.cos(z / 6.5 + mossAt * 0.7)
                + 0.55 * Math.sin((x + z) / 3.6 + mossAt * 1.3);
    }

    private boolean scar(double x, double y, double z) {
        if (x * scarSide < 3) return false;
        for (int i = -1; i <= 1; i++) {
            double zz = z - scarZ - (y - bodyY - scarY) * scarTilt - i * 1.7,
                    yy = y - bodyY - scarY;
            if (Math.abs(zz) < 0.55 && Math.abs(yy) < 4.2 - Math.abs(i) * 0.8) return true;
        }
        return false;
    }

    private boolean strand(double x, double y, double z) {
        for (double[] s : strands) {
            double ax = s[3] - s[0],
                    ay = s[4] - s[1],
                    az = s[5] - s[2],
                    l2 = ax * ax + ay * ay + az * az;
            double t =
                    Math.max(
                            0,
                            Math.min(
                                    1, ((x - s[0]) * ax + (y - s[1]) * ay + (z - s[2]) * az) / l2));
            if (sq(x - s[0] - t * ax) + sq(y - s[1] - t * ay) + sq(z - s[2] - t * az)
                    < sq(s[6] + 0.4)) return true;
        }
        return false;
    }

    private boolean clod(double x, double y, double z) {
        for (double[] c : clods)
            if (sq(x - c[0]) + sq(y - c[1]) + sq(z - c[2]) < sq(c[3] + 0.5)) return true;
        return false;
    }

    private boolean claw(Part q, double x, double y, double z) {
        V f = bent.get(q.name.substring(0, q.name.length() - 6))[2];
        return z - f.z() > 3.6;
    }

    private void shelves(Random r) {
        Part body = parts.get(0);
        int clusters = (int) Math.round(lerp(r, 0, 3.6));
        for (int c = 0; c < clusters; c++) {
            int side = r.nextBoolean() ? 1 : -1;
            double z = lerp(r, z0 + 2, 4) * S, y = (bodyY + lerp(r, -2.5, 2.5)) * S + yShift;
            int n = 2 + r.nextInt(3);
            for (int i = 0; i < n; i++) {
                int zz = (int) Math.floor(z + lerp(r, -1.5, 1.5)),
                        yy = (int) Math.floor(y + i * 1.4);
                int x = side * (int) Math.ceil(10 * S);
                while (x * side > 0 && !body.blocks.containsKey(key(x, yy, zz))) x -= side;
                if (x * side <= 0) continue;
                String b = body.blocks.get(key(x, yy, zz));
                if (b == null || !b.startsWith("Wood_")) continue;
                long k = key(x + side, yy, zz);
                boolean free = true;
                for (Part q : parts) if (q.blocks.containsKey(k)) free = false;
                if (!free) continue;
                body.blocks.put(k, SHELF[shelf]);
                body.vox.put(k, VINE);
                body.rot.put(k, side > 0 ? 1 : 3);
                shelves++;
            }
        }
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("left side of its chest", 1, -0.1, 0.25),
                new UndergroundChamber.Way("right side of its chest", -1, -0.1, 0.25));
    }

    @Override
    @Nullable
    String grows(Part q, int x, int y, int z, String plant) {
        if (q.parent != null && !q.name.equals("neck")) return null;
        double bx = (x + 0.5) / S, by = (y - yShift + 0.5) / S, bz = (z + 0.5) / S;
        if (!moss(bx, by, bz) || bz < z0 + hollowD + 1.5 && by < bodyY + hollowR + 1.5) return null;
        return plant;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return false;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    private static double sq(double v) {
        return v * v;
    }

    private V up(V v) {
        return new V(v.x() * scale, v.y() * scale + yShift, v.z() * scale);
    }

    @Override
    public List<V> eyes() {
        return eyes.stream().map(this::up).toList();
    }

    @Override
    public V[] bent(String leg) {
        V[] b = bent.get(leg);
        return new V[] {up(b[0]), up(b[1]), up(b[2])};
    }

    @Override
    public V muzzle() {
        return up(muzzle);
    }

    @Override
    public V hornFront(int side) {
        V f = bent.get(side > 0 ? "leg_l1" : "leg_r1")[2];
        return up(f.add(new V(0, 1, 5)));
    }

    @Override
    public V hornMid(int side) {
        V f = bent.get(side > 0 ? "leg_l1" : "leg_r1")[2];
        return up(f.add(new V(0, 1.2, 1.3)));
    }

    @Override
    public String hornPart(int side) {
        return side > 0 ? "leg_l1_lower" : "leg_r1_lower";
    }

    @Override
    public double belly() {
        return (bodyY - 6) * scale;
    }

    @Override
    public double back() {
        return (bodyY + 6.5) * scale;
    }

    @Override
    public double halfL() {
        return 13 * lenK;
    }

    @Override
    public double halfW() {
        return 5.8 * girth;
    }

    public String rootsBlock() {
        return roots;
    }

    V hollowMouth() {
        return up(new V(0, bodyY + 1.6, z0));
    }

    public double sleepDrop() {
        return (bodyY + 0.9 + 5.8 * girth - 8.8) * scale;
    }

    @Override
    public int reach() {
        return (int) (40 * scale) + 6;
    }
}
